import { describe, expect, it } from 'vitest'
import { compileBuilding } from '@buildapp/geometry'
import { stackCorners, validateModel, type CanonicalBuildingModel } from '@buildapp/model'
import { editorOf } from '../src/perform.js'
import { performEdit } from '../src/index.js'
import { HOUSES } from './roofs-support.js'

const set = (m: CanonicalBuildingModel, id: string, values: Record<string, number>): CanonicalBuildingModel | string => {
  const r = performEdit(m, { type: 'SET', target: id, values }, 1)
  if (!r.ok) return r.refusal.code
  const v = validateModel(r.model)
  expect(v.ok, v.ok ? '' : `${id} ${JSON.stringify(values)} ${v.issues[0].message}`).toBe(true)
  const bad = compileBuilding(r.model).diagnostics.filter((d) => d.severity === 'ERROR')
  expect(bad, `${id} ${JSON.stringify(values)}`).toEqual(compileBuilding(m).diagnostics.filter((d) => d.severity === 'ERROR'))
  return r.model
}
const sheet = (m: CanonicalBuildingModel, id: string) => editorOf(m, id)!.sheet(m, id)!
const range = (m: CanonicalBuildingModel, id: string, key: string): [number, number] => { const p = sheet(m, id).params.find((x) => x.key === key); return [p?.min ?? 0, p?.max ?? 0] }
const mid = (r: { minX: number; maxX: number; minZ: number; maxZ: number }): number[] => [r.minX, r.maxX, r.minZ, r.maxZ].map((v) => Math.round(v * 1e3) / 1e3)

/** The first house in which this kind can be put, with it in it. */
function put(what: string): { m: CanonicalBuildingModel; id: string }[] {
  return HOUSES.flatMap(({ model }) => {
    const xs = model.walls.filter((w) => w.kind === 'EXTERIOR').flatMap((w) => [w.start.x, w.end.x]), zs = model.walls.filter((w) => w.kind === 'EXTERIOR').flatMap((w) => [w.start.z, w.end.z])
    const at = { x: Math.max(...xs) + 6, y: 0, z: (Math.min(...zs) + Math.max(...zs)) / 2 }
    const r = performEdit(model, { type: 'ADD', what, at, values: {} } as never, 1)
    return r.ok && r.select ? [{ m: r.model, id: r.select }] : []
  }).slice(0, 2)
}

describe('every side by itself, and a turn', () => {
  it('of a chimney', () => {
    let sides = 0, turns = 0
    for (const { key, model } of HOUSES) for (const c of model.chimneys) {
      for (const k of ['edgeMinX', 'edgeMaxX', 'edgeMinZ', 'edgeMaxZ'] as const) {
        const [lo, hi] = range(model, c.id, k)
        const to = hi > 0.15 ? 0.15 : lo < -0.05 ? -0.05 : 0
        if (to === 0) continue
        const m = set(model, c.id, { [k]: to })
        expect(typeof m, `${key} ${c.id} ${k} ${to} ${typeof m === 'string' ? m : ''}`).toBe('object')
        if (typeof m === 'string') continue
        const [a, b] = [mid(c.footprint), mid(m.chimneys.find((x) => x.id === c.id)!.footprint)]
        // that side went, and no other
        expect(a.map((v, i) => Math.abs(v - b[i]) > 1e-3)).toEqual(['edgeMinX', 'edgeMaxX', 'edgeMinZ', 'edgeMaxZ'].map((x) => x === k))
        sides++
      }
      const [lo, hi] = range(model, c.id, 'rotation')
      if (hi - lo < 30) continue
      const m = set(model, c.id, { rotation: hi > 25 ? 25 : -25 })
      expect(typeof m, `${key} ${c.id} ${typeof m === 'string' ? m : ''}`).toBe('object')
      if (typeof m === 'string') continue
      turns++
      const now = m.chimneys.find((x) => x.id === c.id)!
      const q = stackCorners(now)
      expect(Math.hypot(q[1].x - q[0].x, q[1].z - q[0].z)).toBeCloseTo(c.footprint.maxX - c.footprint.minX, 3)
      // the roof closes round it: four corners of its hole are roof again
      if (m.roofOpenings.some((o) => o.throughId === c.id)) expect(compileBuilding(m).meshes.filter((x) => x.solidId?.startsWith(`${c.id}:beside`)).length, `${key} ${c.id}`).toBe(4)
      const back = set(m, c.id, { rotation: 0 })
      expect(typeof back).toBe('object')
      if (typeof back === 'string') continue
      // as large as it was, and where it was unless it had to step aside from a stair
      const again = mid(back.chimneys.find((x) => x.id === c.id)!.footprint)
      const was = mid(c.footprint)
      const beside = model.stairs.some((s) => Math.min(c.footprint.maxX - s.footprint.minX, s.footprint.maxX - c.footprint.minX, c.footprint.maxZ - s.footprint.minZ, s.footprint.maxZ - c.footprint.minZ) > -0.15)
      expect(again[1] - again[0]).toBeCloseTo(was[1] - was[0], 2)
      expect(again[3] - again[2]).toBeCloseTo(was[3] - was[2], 2)
      if (!beside) expect(again).toEqual(was)
      else expect(Math.max(...again.map((v, i) => Math.abs(v - was[i])))).toBeLessThan(0.35)
    }
    console.log('chimneys', { sides, turns })
    expect(sides).toBeGreaterThan(20)
    expect(turns).toBeGreaterThan(3)
  }, 110_000)

  it('of a rooflight and a dormer', () => {
    const count: Record<string, number> = {}
    for (const { key, model } of HOUSES) {
      const lights = model.rooflights.slice(0, 2).map((r) => ({ id: r.id, box: (m: CanonicalBuildingModel) => mid(m.roofOpenings.find((o) => o.id === r.roofOpeningId)!.footprint) }))
      const dormers = model.assemblies.flatMap((a) => (a.kind === 'DORMER' ? [a.wallIds[0]] : [])).slice(0, 2).map((id) => ({ id, box: (m: CanonicalBuildingModel) => { const w = m.walls.find((x) => x.id === id)!; return [w.start.x, w.start.z, w.end.x, w.end.z].map((v) => Math.round(v * 1e3) / 1e3) } }))
      for (const { id, box } of [...lights, ...dormers]) for (const k of ['offsetStart', 'offsetEnd', 'offsetTop', 'offsetBottom']) {
        const [lo, hi] = range(model, id, k)
        const to = hi > 0.1 ? 0.1 : lo < -0.1 ? -0.1 : 0
        if (to === 0) continue
        const m = set(model, id, { [k]: to })
        expect(typeof m, `${key} ${id} ${k} ${typeof m === 'string' ? m : ''}`).toBe('object')
        if (typeof m === 'string') continue
        const [a, b] = [box(model), box(m)]
        expect(a.filter((v, i) => Math.abs(v - b[i]) > 1e-3).length, `${key} ${id} ${k} ${a} ${b}`).toBe(1)
        count[k] = (count[k] ?? 0) + 1
      }
    }
    console.log(count)
    for (const k of ['offsetStart', 'offsetEnd', 'offsetTop', 'offsetBottom']) expect(count[k] ?? 0, k).toBeGreaterThan(2)
  }, 110_000)

  it('of a timber frame, which comes off its wall', () => {
    let turns = 0, off = 0
    const own = HOUSES.flatMap(({ model }) => model.assemblies.flatMap((a) => (a.kind === 'PERGOLA' ? [{ m: model, id: a.id }] : [])))
    for (const { m, id } of [...own, ...put('PERGOLA'), ...put('TIMBER_FRAME')]) {
      let now = m
      if (sheet(m, id).params.some((p) => p.key === 'push')) {
        const done = set(m, id, { push: 1.5 })
        if (typeof done === 'string') { console.log(id, done); continue }
        now = done
        off++
        const a = now.assemblies.find((x) => x.id === id)
        expect(a && a.kind === 'PERGOLA' && a.hostIds).toEqual([])
      }
      const [lo, hi] = range(now, id, 'rotation')
      if (hi < 20 && lo > -20) continue
      const t = set(now, id, { rotation: hi >= 20 ? 20 : -20 })
      expect(typeof t, `${id} ${typeof t === 'string' ? t : ''}`).toBe('object')
      if (typeof t === 'string') continue
      turns++
      const s = sheet(t, id)
      expect(s.params.find((p) => p.key === 'rotation')?.value).toBeCloseTo(hi >= 20 ? 20 : -20, 1)
      expect(s.handles.filter((h) => h.shape === 'SIDE').length).toBe(4)
      const longer = set(t, id, { edgeMaxX: (s.params.find((p) => p.key === 'edgeMaxX')!.value as number) + 0.3 })
      expect(typeof longer, `${id} ${typeof longer === 'string' ? longer : ''}`).toBe('object')
    }
    console.log({ turns, off })
    expect(turns).toBeGreaterThan(2)
  }, 110_000)
})
