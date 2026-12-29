/** Placing things exactly: what they line up with, and numbers typed to the millimetre. */
import { describe, expect, it } from 'vitest'
import { VOCABULARY, type EditSheet } from '../src/index.js'
import { editorOf, performEdit } from '../src/perform.js'
import { alongOf, dotOf, lineOfWall, pointAt } from '../src/plan.js'
import { HOUSE_EDITORS } from '../src/registry.js'
import { HOUSES, type House } from './support/houses.js'

function sheetsOf(h: House): EditSheet[] {
  const { model } = h
  return [...model.walls, ...model.windows, ...model.doors, ...model.surfaceRegions].flatMap((o) => {
    const editor = editorOf(model, o.id)
    const sheet = editor && HOUSE_EDITORS.includes(editor) ? editor.sheet(model, o.id) : null
    return sheet ? [sheet] : []
  })
}

describe.each(HOUSES.map((h) => [h.key, h] as const))('placing in %s', (_, house) => {
  const sheets = sheetsOf(house)

  it('has every number of a handle to type, and guides beside the same snaps', () => {
    let guides = 0
    for (const s of sheets) {
      const keys = new Set(s.params.map((p) => p.key))
      for (const { a, turns } of s.handles.flatMap((h) => h.axes.map((x) => ({ a: x, turns: h.shape === 'TURN' })))) {
        // a corner or an edge of a window's own shape is pulled, not typed
        if (s.kind !== 'WINDOW' || !/^(corner|edge)[1-8]/.test(a.param)) expect(keys, `${s.target} ${a.param}`).toContain(a.param)
        // an angle stops at round ones, which no line in the house shows
        if (turns) continue
        expect(a.guides?.map((g) => g.value)).toEqual(a.snaps)
        const own = a.guides ?? []
        guides += own.length
        expect(own.length).toBeLessThanOrEqual(8)
        expect(new Set(own.map((g) => g.value)).size).toBe(own.length)
        for (const g of own) {
          expect(VOCABULARY.guides).toContain(g.code)
          expect(g.value).toBeGreaterThanOrEqual(a.min - 1e-6)
          expect(g.value).toBeLessThanOrEqual(a.max + 1e-6)
        }
        const value = (s.params.find((p) => p.key === a.param)?.value ?? 0) as number
        const away = own.map((g) => Math.abs(g.value - value))
        // nearest first; what stands on another storey gives way a little
        for (let i = 1; i < away.length; i++) expect(away[i]).toBeGreaterThanOrEqual(away[i - 1] - 0.14)
      }
    }
    expect(guides).toBeGreaterThan(sheets.length)
  })

  it('measures as a tape does: the number is the length of its line', () => {
    let seen = 0
    for (const s of sheets) for (const p of s.params) {
      if (!p.key.startsWith('distance')) continue
      seen++
      const [a, b] = p.line!
      expect(Math.abs(Math.hypot(a.x - b.x, a.y - b.y, a.z - b.z) - (p.value as number)), `${s.target} ${p.key}`).toBeLessThan(0.0021)
    }
    expect(seen).toBeGreaterThan(20)
  })

  it('puts a typed distance to the millimetre, on no guide and no step', () => {
    let done = 0
    const wrong: string[] = []
    for (const s of sheets) for (const p of s.params) {
      if (!p.key.startsWith('distance') || p.max! - p.min! < 0.02) continue
      const v = Math.round((p.min! + (p.max! - p.min!) * 0.377) * 1000) / 1000
      const r = performEdit(house.model, { type: 'SET', target: s.target, values: { [p.key]: v } }, 1)
      if (!r.ok) {
        // a partition or a wall standing by itself cannot stop at a door on its way
        if (s.kind !== 'PARTITION' && !(s.kind === 'WALL' && s.actions.some((x) => x.code === 'REMOVE')) && r.refusal.code !== 'NOTHING_CHANGED') wrong.push(`${s.target} ${p.key} ${v}: ${JSON.stringify(r.refusal)}`)
        continue
      }
      const now = editorOf(r.model, s.target)!.sheet(r.model, s.target)!.params.find((x) => x.key === p.key)
      done++
      // moved away from the opening beside it, it may stand nearer to the next one
      if (now?.value !== v && !(p.key === 'distanceOpening' && (now?.value as number) < v)) wrong.push(`${s.target} ${p.key} ${p.value} to ${v}: ${now?.value}`)
    }
    expect(wrong).toEqual([])
    expect(done).toBeGreaterThan(10)
  })

  it('stands in line with what its guide names', () => {
    const { model } = house
    for (const s of sheets) {
      const a = s.handles.find((h) => h.key === 'move')?.axes.find((x) => x.param === 'offset')
      if (!a?.guides || (s.kind !== 'WINDOW' && s.kind !== 'DOOR')) continue
      for (const g of a.guides) {
        const other = model.openings.find((o) => o.id === g.target)
        if (!other || (g.code !== 'OPENING_EDGE' && g.code !== 'CENTRE')) continue
        const own = model.openings.find((o) => o.id === [...model.windows, ...model.doors].find((f) => f.id === s.target)!.openingId)!
        const line = lineOfWall(model.walls.find((w) => w.id === own.wallId)!)
        const wall = model.walls.find((w) => w.id === other.wallId)!
        const marks = (from: number, width: number): number[] => (g.code === 'CENTRE' ? [from + width / 2] : [from, from + width])
        const theirs = marks(other.offset, other.width).map((t) => alongOf(line, pointAt(lineOfWall(wall), t, 0)))
        const across = Math.abs(dotOf(line.u, lineOfWall(wall).u)) < 0.5
        if (!across) expect(Math.min(...marks(g.value, own.width).flatMap((x) => theirs.map((t) => Math.abs(x - t)))), `${s.target} ${JSON.stringify(g)}`).toBeLessThan(0.0011)
      }
    }
  })
})
