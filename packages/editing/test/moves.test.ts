/** 1435, OWNER: "chcę mieć możliwość ruchu wszystkiego w każdą stronę". */
import { serializeModel, type CanonicalBuildingModel } from '@buildapp/model'
import { afterAll, describe, expect, it } from 'vitest'
import { mkdtempSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { floorOf, reachOf } from '../src/floors.js'
import { HouseEditorEngine } from '../src/engine.js'
import { performEdit } from '../src/perform.js'
import type { EditSheet } from '../src/protocol.js'
import { HOUSES } from './support/houses.js'

const root = mkdtempSync(join(tmpdir(), 'moves-'))
afterAll(() => rmSync(root, { recursive: true, force: true }))

const KINDS = ['WALL', 'PARTITION', 'ROOM', 'BALCONY', 'TERRACE', 'PLATFORM', 'RAILING']
const BY = 0.2
const MOST = 5

/** The numbers of a model without who said them and without the dust below a tenth of a millimetre. */
const plain = (m: CanonicalBuildingModel): unknown => JSON.parse(serializeModel(m), (k, v) => (k === 'evidence' ? undefined : typeof v === 'number' ? Math.round(v * 1e4) / 1e4 + 0 : v))

describe('a balcony', () => {
  it('goes out from its wall by its front, with its railing, and back', () => {
    for (const h of HOUSES) for (const b of h.model.balconies) {
      const engine = new HouseEditorEngine('test')
      engine.handle({ id: 1, op: 'OPEN', model: h.path, work: join(root, `b-${h.key}-${b.id}`) })
      const sheet = (engine.handle({ id: 2, op: 'INSPECT', target: b.id }) as { sheet: EditSheet }).sheet
      const out = sheet.handles.find((x) => x.shape === 'MOVE')!.axes.filter((a) => /^edge/.test(a.param))
      if (out.length === 0) continue
      const a = out[0]
      const way = { x: a.axis.x, z: a.axis.z }
      const before = floorOf(h.model, b.id)!
      const value = sheet.params.find((p) => p.key === a.param)!.value as number
      const done = performEdit(h.model, { type: 'SET', target: b.id, values: { [a.param]: value + 0.5 } }, 1)
      if (!done.ok) throw new Error(`${h.key} ${b.id} ${done.refusal.code}`)
      const after = floorOf(done.model, b.id)!
      expect(reachOf(after.outline, way) - reachOf(before.outline, way)).toBeCloseTo(0.5, 3)
      expect(reachOf(after.outline, { x: -way.x, z: -way.z })).toBeCloseTo(reachOf(before.outline, { x: -way.x, z: -way.z }), 6)
      expect(JSON.stringify(done.model.walls.map((w) => [w.start, w.end]))).toBe(JSON.stringify(h.model.walls.map((w) => [w.start, w.end])))
      const far = (m: CanonicalBuildingModel): number => Math.max(...m.railings.filter((r) => r.hostId === b.id).flatMap((r) => r.path ?? [r.start, r.end]).map((p) => p.x * way.x + p.z * way.z))
      if (h.model.railings.some((r) => r.hostId === b.id)) expect(far(done.model) - far(h.model)).toBeCloseTo(0.5, 3)
    }
  })
})

describe('everything goes where it can', () => {
  const total = new Map<string, { of: number; level: number; ways: number; went: number; back: number; held: string[] }>()
  it.each(HOUSES.map((h) => [h.key, h] as const))('%s', (_, h) => {
    const engine = new HouseEditorEngine('test')
    expect(engine.handle({ id: 1, op: 'OPEN', model: h.path, work: join(root, h.key) }).ok).toBe(true)
    const ids = [...h.model.walls, ...h.model.rooms, ...h.model.balconies, ...h.model.terraces, ...h.model.platforms, ...h.model.railings].map((o) => o.id)
    const seen = new Map<string, number>()
    for (const id of ids) {
      const r = engine.handle({ id: 2, op: 'INSPECT', target: id }) as { sheet?: EditSheet | null }
      const sheet = r.sheet
      if (!sheet || !KINDS.includes(sheet.kind)) continue
      const t = total.get(sheet.kind) ?? { of: 0, level: 0, ways: 0, went: 0, back: 0, held: [] }
      total.set(sheet.kind, t)
      // some of each kind: all of them were gone through when this was written, and take minutes
      const nth = (seen.get(sheet.kind) ?? 0) + 1
      seen.set(sheet.kind, nth)
      if (nth > MOST) continue
      t.of++
      const axes = sheet.handles.filter((x) => x.shape === 'MOVE').flatMap((x) => x.axes).filter((a) => a.perMetre !== 0 && a.max - a.min > 0.02)
      if (axes.some((a) => Math.abs(a.axis.y) < 0.5)) t.level++
      for (const a of axes) for (const way of [1, -1]) {
        const now = sheet.params.find((p) => p.key === a.param)?.value
        const from = typeof now === 'number' ? now : 0
        const to = Math.max(a.min, Math.min(a.max, from + way * BY))
        if (Math.abs(to - from) < 0.02) continue
        t.ways++
        const done = performEdit(h.model, { type: 'SET', target: id, values: { [a.param]: to } }, 1)
        if (!done.ok) { t.held.push(`${a.param}: ${done.refusal.code}`); continue }
        t.went++
        // as far back as it went it is the house it was
        const back = performEdit(done.model, { type: 'SET', target: id, values: { [a.param]: /^(slide|across|push)$/.test(a.param) || sheet.kind === 'ROOM' ? from - to : from } }, 2)
        if (back.ok && alike(back.model, h.model)) t.back++
      }
    }
  }, 60_000)

  it('and says what holds the rest', () => {
    for (const [kind, t] of total) console.log(kind, `${t.level}/${t.of} go somewhere level; ${t.went}/${t.ways} ways taken, ${t.back} back as it was`, JSON.stringify(t.held.reduce<Record<string, number>>((n, c) => ({ ...n, [c]: (n[c] ?? 0) + 1 }), {})))
    // a railing round a corner and the front of a dormer keep to what they stand on
    for (const [kind, least] of [['PARTITION', 0.95], ['ROOM', 0.95], ['BALCONY', 1], ['TERRACE', 1], ['WALL', 0.6], ['RAILING', 0.3]] as const) {
      const t = total.get(kind)!
      expect(t.level / t.of, kind).toBeGreaterThanOrEqual(least)
      expect(t.went / t.ways, kind).toBeGreaterThan(0.6)
    }
    for (const kind of ['BALCONY', 'RAILING']) expect(total.get(kind)!.back, kind).toBe(total.get(kind)!.went)
  })
})

/** The same house: a railing that had run on past a wall is cut again at its face, a few centimetres from where it was drawn. */
function alike(a: CanonicalBuildingModel, b: CanonicalBuildingModel): boolean {
  const rest = (m: CanonicalBuildingModel): string => { const p = plain(m) as { railings: object[] }; return JSON.stringify({ ...p, railings: p.railings.map((r) => ({ ...r, start: 0, end: 0, path: 0 })) }) }
  const line = (r: CanonicalBuildingModel['railings'][number]) => r.path ?? [r.start, r.end]
  return rest(a) === rest(b) && a.railings.every((r, i) => {
    const [p, q] = [line(r), line(b.railings[i])]
    return p.length === q.length && p.every((x, k) => Math.hypot(x.x - q[k].x, x.z - q[k].z) < 0.05)
  })
}

describe('the list of changes', () => {
  it('tells of a wall that has gone along itself', () => {
    let slid = 0
    for (const h of HOUSES) {
      const engine = new HouseEditorEngine('test')
      engine.handle({ id: 1, op: 'OPEN', model: h.path, work: join(root, `c-${h.key}`) })
      for (const w of h.model.walls.filter((x) => x.kind === 'INTERIOR')) {
        const sheet = (engine.handle({ id: 2, op: 'INSPECT', target: w.id }) as { sheet: EditSheet }).sheet
        if (!sheet.handles.flatMap((x) => x.axes).some((a) => a.param === 'slide' && (a.max ?? 0) >= BY)) continue
        if (!engine.handle({ id: 3, op: 'APPLY', edit: { type: 'SET', target: sheet.target, values: { slide: BY } } }).ok) continue
        const told = (engine.handle({ id: 4, op: 'CHANGES' }) as { changes: { changes: Array<{ target: string; moved?: number }> } }).changes.changes
        expect(told.find((c) => c.target === w.id)?.moved, `${h.key} ${w.id}`).toBeCloseTo(BY, 2)
        engine.handle({ id: 5, op: 'UNDO' })
        if (++slid % 3 === 0) break
      }
    }
    expect(slid).toBeGreaterThan(2)
  })
})
