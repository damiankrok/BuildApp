/** A floor outside the house in any shape (1438, OWNER: every side by itself, turned, joined to the next surface). */
import { describe, expect, it } from 'vitest'
import { floorEdge, polygonArea, validateModel, type CanonicalBuildingModel, type Vec2 } from '@buildapp/model'
import { compileBuilding } from '@buildapp/geometry'
import { performEdit } from '../src/index.js'
import { edgesOf, floorOf, seamsOf } from '../src/floors.js'
import { joinsOf, shapeControls } from '../src/floor-shape.js'
import { HOUSES } from './roofs-support.js'

const floors = HOUSES.flatMap(({ key, model }) => [...model.balconies, ...model.terraces, ...model.platforms.filter((p) => !p.slope)].map((o) => ({ key, model, id: o.id })))
const set = (m: CanonicalBuildingModel, id: string, values: Record<string, number | string>): CanonicalBuildingModel => {
  const r = performEdit(m, { type: 'SET', target: id, values }, 1)
  if (!r.ok) throw new Error(`${id} ${JSON.stringify(values)}: ${r.refusal.code} ${r.refusal.target ?? ''}`)
  const v = validateModel(r.model)
  if (!v.ok) throw new Error(v.issues.map((i) => i.message).join('; '))
  return r.model
}
/** How far a point is from the nearest edge of an outline. */
const off = (p: Vec2, o: readonly Vec2[]): number => Math.min(...o.map((a, i) => {
  const b = o[(i + 1) % o.length]
  const L2 = (b.x - a.x) ** 2 + (b.z - a.z) ** 2
  const t = Math.max(0, Math.min(1, ((p.x - a.x) * (b.x - a.x) + (p.z - a.z) * (b.z - a.z)) / L2))
  return Math.hypot(p.x - a.x - (b.x - a.x) * t, p.z - a.z - (b.z - a.z) * t)
}))
const railsKeep = (m: CanonicalBuildingModel, id: string): void => {
  const f = floorOf(m, id)!
  for (const r of m.railings.filter((x) => x.hostId === id)) for (const p of r.path ?? [r.start, r.end]) expect(off(p, floorEdge(f.o)), `${id} ${r.id}`).toBeLessThan(0.16)
}

describe('a floor in any shape', () => {
  it('each free corner goes by itself, and the railing with it', () => {
    let went = 0
    for (const { key, model, id } of floors) {
      const f = floorOf(model, id)!
      for (const n of shapeControls(model, f).numbers.filter((x) => /^corner/.test(x.key))) for (const to of [Math.min(n.hi, 0.6), Math.max(n.lo, -0.6)]) {
        if (Math.abs(to) < 0.1) continue
        const m = set(model, id, { [n.key]: to })
        const i = Number(/\d+/.exec(n.key)![0]) - 1
        const now = floorOf(m, id)!.outline
        expect(Math.hypot(now[i].x - f.outline[i].x, now[i].z - f.outline[i].z), `${key} ${id} ${n.key}`).toBeCloseTo(Math.abs(to), 3)
        now.forEach((p, k) => { if (k !== i) expect(Math.hypot(p.x - f.outline[k].x, p.z - f.outline[k].z)).toBeLessThan(1e-6) })
        railsKeep(m, id)
        went++
      }
    }
    expect(went).toBeGreaterThan(60)
  }, 120_000)

  it('turns where it stands, stays at its wall, and comes back', () => {
    const turned: string[] = []
    const held: string[] = []
    for (const { key, model, id } of floors) {
      const f = floorOf(model, id)!
      const n = shapeControls(model, f).numbers.find((x) => x.key === 'rotation')
      if (!n) { held.push(`${key}/${id}`); continue }
      const to = [Math.min(n.hi, 15), Math.max(n.lo, -15)].sort((a, b) => Math.abs(b) - Math.abs(a))[0]
      if (Math.abs(to) < 3) { held.push(`${key}/${id}~`); continue }
      const r = performEdit(model, { type: 'SET', target: id, values: { rotation: to } }, 1)
      if (!r.ok) { expect(r.refusal.code, `${key}/${id}`).toBe('HOLDS_OTHERS'); held.push(`${key}/${id}!`); continue }
      const now = floorOf(r.model, id)!
      const wall = edgesOf(model, f, true).find((e) => !e.free)
      if (wall) expect(edgesOf(r.model, now, true).some((e) => !e.free && Math.abs((e.a.x - wall.a.x) * wall.out.x + (e.a.z - wall.a.z) * wall.out.z) < 1e-3), `${key} ${id} at its wall`).toBe(true)
      expect(shapeControls(r.model, now).numbers.find((x) => x.key === 'rotation')!.value).toBeCloseTo(to, 0)
      railsKeep(r.model, id)
      const back = floorOf(set(r.model, id, { rotation: n.value }), id)!.outline
      expect(Math.abs(polygonArea(back) - polygonArea(f.outline)), `${key} ${id} back`).toBeLessThan(0.05 * polygonArea(f.outline))
      turned.push(`${key}/${id}`)
    }
    console.log(`turned ${turned.length}, held ${held.length}: ${held.join(' ')}`)
    expect(turned.length).toBeGreaterThan(7)
  }, 120_000)

  it('its corners grow round, are railed round, and are sharp again', () => {
    let round = 0
    for (const { key, model, id } of floors) {
      const n = shapeControls(model, floorOf(model, id)!).numbers.find((x) => x.key === 'rounding')
      if (!n || n.hi < 0.6) continue
      const r = performEdit(model, { type: 'SET', target: id, values: { rounding: 0.6 } }, 1)
      if (!r.ok) throw new Error(`${key} ${id} ${r.refusal.code}`)
      const o = floorOf(r.model, id)!
      expect(floorEdge(o.o).length, `${key} ${id}`).toBeGreaterThan(o.outline.length + 3)
      expect(compileBuilding(r.model).meshes.some((x) => x.objectId === id && x.triangles.length > 20)).toBe(true)
      railsKeep(r.model, id)
      expect(floorEdge(floorOf(set(r.model, id, { rounding: 0 }), id)!.o)).toEqual(floorEdge(floorOf(model, id)!.o))
      round++
    }
    expect(round).toBeGreaterThan(7)
  }, 120_000)

  it('drawn out of its nook it has sides, corners and a turn of its own', () => {
    let nooks = 0
    for (const { key, model, id } of floors) {
      const f = floorOf(model, id)!
      const free = edgesOf(model, f).filter((e) => e.free)
      if (free.length !== 1 || f.outline.length !== 4) continue
      const out = free[0].out
      const side = out.z < 0 ? 'edgeMinZ' : out.z > 0 ? 'edgeMaxZ' : out.x < 0 ? 'edgeMinX' : 'edgeMaxX'
      const now = performEdit(model, { type: 'SET', target: id, values: { [side]: 2.6 } }, 1)
      if (!now.ok) continue
      nooks++
      const keys = shapeControls(now.model, floorOf(now.model, id)!).numbers.filter((n) => n.hi - n.lo > 0.5).map((n) => n.key)
      expect(keys.filter((k) => /^corner/.test(k)).length, `${key} ${id} ${keys}`).toBeGreaterThanOrEqual(4)
      expect(keys.filter((k) => /^edge/.test(k)).length, `${key} ${id} ${keys}`).toBe(2)
      expect(keys).toContain('rotation')
      // one side shorter, the other longer
      const [a, b] = keys.filter((k) => /^edge\d/.test(k))
      const m = set(now.model, id, { [a]: -0.5, [b]: 0.4 })
      expect(floorOf(m, id)!.outline.length).toBeGreaterThan(5)
      railsKeep(m, id)
      const t = set(now.model, id, { rotation: 12 })
      railsKeep(t, id)
      expect(polygonArea(floorOf(t, id)!.outline)).toBeGreaterThan(0.75 * polygonArea(floorOf(now.model, id)!.outline))
    }
    expect(nooks).toBeGreaterThan(0)
  }, 120_000)

  it('is carried on to the surface beside it, open where they meet', () => {
    const kinds: Record<string, number> = {}
    const pairs = floors.flatMap(({ key, model, id }) => {
      const f = floorOf(model, id)!
      const w = model.walls.find((x) => x.kind === 'EXTERIOR' && edgesOf(model, f).some((e) => !e.free && off(x.start, [e.a, e.b]) < 12 && Math.abs((x.start.x - e.a.x) * e.out.x + (x.start.z - e.a.z) * e.out.z) < 0.05 && Math.abs((x.end.x - e.a.x) * e.out.x + (x.end.z - e.a.z) * e.out.z) < 0.05))
      if (!w) return [{ key, model, id }]
      const what = model.balconies.some((x) => x.id === id) ? 'BALCONY' : 'TERRACE'
      const more = [0.1, 0.3, 0.5, 0.7, 0.9].flatMap((t) => {
        const r = performEdit(model, { type: 'ADD', what, host: w.id, at: { x: w.start.x + (w.end.x - w.start.x) * t, y: f.top + 0.5, z: w.start.z + (w.end.z - w.start.z) * t }, values: { width: 1.2, elevation: f.top } }, 1)
        return r.ok && r.select ? [{ key, model: r.model, id: r.select }] : []
      })
      return [{ key, model, id }, ...more]
    })
    for (const { key, model, id } of pairs) for (const j of joinsOf(model, floorOf(model, id)!)) {
      const r = performEdit(model, { type: 'SET', target: id, values: { joint: j.kind } }, 1)
      if (!r.ok) { kinds[`${j.kind} ${r.refusal.code}`] = (kinds[`${j.kind} ${r.refusal.code}`] ?? 0) + 1; continue }
      const now = floorOf(r.model, id)!
      if (j.kind !== 'WALL') {
        const seam = seamsOf(r.model, now).find((s) => s.id === j.id)
        expect(seam, `${key} ${id} ${j.kind}`).toBeDefined()
        const mid = { x: (seam!.a.x + seam!.b.x) / 2, z: (seam!.a.z + seam!.b.z) / 2 }
        for (const x of r.model.railings.filter((q) => q.hostId === id || q.hostId === j.id)) { const l = x.path ?? [x.start, x.end]; for (let i = 0; i + 1 < l.length; i++) expect(off(mid, [l[i], l[i + 1]]), `${key} ${id} open`).toBeGreaterThan(0.12) }
      }
      kinds[j.kind] = (kinds[j.kind] ?? 0) + 1
    }
    console.log(JSON.stringify(kinds))
    expect(Object.values(kinds).reduce((a, b) => a + b, 0)).toBeGreaterThan(3)
  }, 120_000)

  it('is carried on to a flat roof, and to a wall across from it', () => {
    let tried = 0
    for (const { key, model } of HOUSES) {
      const roof = model.roofs.find((r) => r.kind === 'FLAT')
      if (!roof) continue
      // the wall of the higher part that goes on past the end of the low roof
      const { minX, maxZ } = roof.footprint
      const side = model.walls.find((w) => w.kind === 'EXTERIOR' && Math.abs(w.start.x - w.end.x) < 0.01 && Math.abs(w.start.x - minX) < 0.3 && Math.max(w.start.z, w.end.z) > maxZ + 3.5)
      if (!side) continue
      const top = model.levels.find((l) => l.id === roof.levelId)!.elevation + roof.eaveOffset
      for (const [what, y, joint] of [['BALCONY', top, 'ROOF'], ['TERRACE', 0.1, 'WALL']] as const) {
        const made = performEdit(model, { type: 'ADD', what, host: side.id, at: { x: side.start.x, y: y + 0.5, z: maxZ + 2.4 }, values: { width: 2, elevation: y } } as never, 1)
        if (!made.ok || !made.select) throw new Error(`${key} ${what} ${JSON.stringify(made)}`.slice(0, 300))
        const f = floorOf(made.model, made.select)!
        expect(joinsOf(made.model, f).map((j) => j.kind), `${key} ${what}`).toContain(joint)
        const r = performEdit(made.model, { type: 'SET', target: made.select, values: { joint } }, 2)
        if (!r.ok) throw new Error(`${key} ${joint} ${JSON.stringify(r.refusal)}`)
        const now = floorOf(r.model, made.select)!
        expect(Math.min(...now.outline.map((p) => p.z))).toBeLessThan(Math.min(...f.outline.map((p) => p.z)) - 0.5)
        if (joint === 'ROOF') expect(seamsOf(r.model, now).some((q) => q.id === roof.id)).toBe(true)
        tried++
      }
    }
    expect(tried).toBeGreaterThan(1)
  }, 60_000)
})
