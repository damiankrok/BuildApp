import { describe, expect, it } from 'vitest'
import { VOCABULARY } from '../src/index.js'
import { performEdit } from '../src/perform.js'
import { EDITORS } from '../src/registry.js'
import { HOUSES, objectsOf, sheetOf, type Model } from './roofs-support.js'

const KINDS = ['ROOF', 'DORMER', 'ROOFLIGHT', 'CHIMNEY', 'TERRACE', 'PLATFORM', 'BALCONY', 'STEPS', 'RAILING', 'TIMBER_FRAME', 'COLUMN', 'BEAM', 'STAIR', 'GABLE_FRAME']
const TAPED = ['DORMER', 'ROOFLIGHT', 'CHIMNEY', 'TIMBER_FRAME', 'COLUMN']
/** The house with two columns on its plot, or under its balcony. */
const withColumns = (m: Model): Model => {
  const at = { x: Math.max(...m.walls.map((w) => w.start.x)) + 3.02, y: 0, z: m.walls[0].start.z + 0.1 }
  let out = m
  for (const [i, dz] of [0, 2.4].entries()) { const r = performEdit(out, { type: 'ADD', what: 'COLUMN', at: { ...at, z: at.z + dz } }, 90 + i); if (r.ok) out = r.model }
  return out
}

describe.each(HOUSES.map((h) => [h.key, withColumns(h.model)] as const))('placing what stands over and round %s', (_, model) => {
  const ids = [...model.roofs, ...model.roofPlanes, ...model.assemblies, ...model.rooflights, ...model.chimneys, ...model.terraces, ...model.platforms, ...model.balconies, ...model.stepRuns, ...model.railings, ...model.stairs, ...model.wallPanels, ...model.linearSolids].map((o) => o.id).filter((id) => EDITORS.some((e) => e.takes(model, id)))
  const sheets = objectsOf(model, KINDS, ids).flatMap((id) => sheetOf(model, id) ?? [])

  it('every number of a handle can be typed; guides name what they line up with', () => {
    let guides = 0
    for (const s of sheets) {
      const keys = new Set(s.params.map((p) => p.key))
      for (const a of s.handles.flatMap((h) => h.axes)) {
        expect(keys, `${s.target} ${a.param}`).toContain(a.param)
        expect(a.guides?.map((g) => g.value)).toEqual(a.snaps)
        for (const g of a.guides ?? []) {
          guides++
          expect(VOCABULARY.guides).toContain(g.code)
          expect(g.value).toBeGreaterThanOrEqual(a.min - 1e-3)
          expect(g.value).toBeLessThanOrEqual(a.max + 1e-3)
          expect(g.target, `${s.target} is in line with itself`).not.toBe(s.target)
        }
      }
    }
    expect(guides).toBeGreaterThan(20)
  })

  it('a distance is the length of its tape, and typed it is so to the millimetre', () => {
    const wrong: string[] = []
    let done = 0
    for (const s of sheets) for (const p of s.params) {
      if (!p.key.startsWith('distance')) continue
      const [a, b] = p.line!
      if (p.value !== 0 && Math.abs(Math.hypot(a.x - b.x, a.y - b.y, a.z - b.z) - (p.value as number)) > 0.0021) wrong.push(`${s.target} ${p.key}: ${p.value}, its line is another length`)
      if (p.max! - p.min! < 0.05) continue
      const near = (p.value as number) + (p.max! - (p.value as number) > (p.value as number) - p.min! ? Math.min(0.123, p.max! - (p.value as number)) : -Math.min(0.123, (p.value as number) - p.min!))
      const v = Math.round(near * 1000) / 1000
      const r = performEdit(model, { type: 'SET', target: s.target, values: { [p.key]: v } }, 1)
      if (!r.ok) { wrong.push(`${s.target} ${p.key} ${p.value} to ${v} in ${p.min}…${p.max}: ${JSON.stringify(r.refusal)}`); continue }
      done++
      const now = sheetOf(r.model, s.target)?.params.find((x) => x.key === p.key)?.value as number
      // moved off a stack it was let into, that stack is the nearest thing now
      if (!(Math.abs(now - v) < 0.0015) && !(now < v && ['ROOFLIGHT', 'CHIMNEY'].includes(s.kind))) wrong.push(`${s.target} ${p.key} ${p.value} to ${v}: ${now}`)
    }
    expect(wrong).toEqual([])
    if (sheets.some((s) => TAPED.includes(s.kind))) expect(done).toBeGreaterThan(0)
  })
})
