/** v1423: the joints of whatever stands in a roof — its sheet metal is there, whole and clear of every opening, wherever a dormer is put. */
import { describe, expect, it } from 'vitest'
import { roofPlaneTopAt, type RoofPlane, type Vec2 } from '@buildapp/model'
import { compileBuilding, type Triangle } from '@buildapp/geometry'
import { manifoldReport } from '@buildapp/verification'
import { performEdit } from '../src/perform.js'
import { HOUSES, type Model } from './roofs-support.js'

const showcase = HOUSES.find((h) => h.model.roofs.some((r) => r.kind === 'GABLE' && r.assembly))!.model
const main = showcase.roofs.find((r) => r.kind === 'GABLE')!
const f = main.footprint
const at = (x: number, z: number): Vec2 => ({ x: f.minX + (f.maxX - f.minX) * x, z: f.minZ + (f.maxZ - f.minZ) * z })

/** Each type on both slopes, at both ends, narrow and wide, close to a stack. */
const PLACES: Array<[string, string, Vec2, Record<string, number>]> = [
  ['gable, right front', 'GABLE', at(0.76, 0.15), {}],
  ['gable, left back, wide', 'GABLE', at(0.28, 0.8), { width: 3 }],
  ['gable, narrow, by the stack', 'GABLE', at(0.66, 0.72), { width: 1.4 }],
  ['shed, right back', 'SHED', at(0.8, 0.84), {}],
  ['flat, left front', 'FLAT', at(0.22, 0.14), {}],
]

const add = (m: Model, type: string, p: Vec2, values: Record<string, number>): Model => {
  const r = performEdit(m, { type: 'ADD', what: 'DORMER', host: main.id, at: { ...p, y: 0 }, values: { roofShape: type, ...values } } as never, 900)
  if (!r.ok) throw new Error(JSON.stringify(r.refusal))
  return r.model
}

/** Heights at which the vertical line through [p] meets the triangles that face up. */
const topsAt = (tris: readonly Triangle[], p: Vec2): number[] => tris.flatMap((t) => {
  const d = (t.b.x - t.a.x) * (t.c.z - t.a.z) - (t.c.x - t.a.x) * (t.b.z - t.a.z)
  if (d > -1e-9) return [] // facing down, or on edge
  const u = ((p.x - t.a.x) * (t.c.z - t.a.z) - (t.c.x - t.a.x) * (p.z - t.a.z)) / d
  const v = ((t.b.x - t.a.x) * (p.z - t.a.z) - (p.x - t.a.x) * (t.b.z - t.a.z)) / d
  return u >= -1e-9 && v >= -1e-9 && u + v <= 1 + 1e-9 ? [t.a.y + (t.b.y - t.a.y) * u + (t.c.y - t.a.y) * v] : []
})

const partOf = (m: Model, part: string): Triangle[] => compileBuilding(m).meshes.filter((x) => x.part === part).flatMap((x) => x.triangles)

describe.each(PLACES)('a dormer in a slope: %s', (_, type, place, values) => {
  const m = add(showcase, type, place, values)
  const d = m.assemblies.find((a) => a.kind === 'DORMER')!
  if (d.kind !== 'DORMER') throw new Error('no dormer')
  const host = m.roofPlanes.find((p) => p.id === d.hostPlaneIds[0]) as RoofPlane
  const sheet = partOf(m, 'ROOF_FLASHING')
  const ring = d.footprintOnRoof
  const centre = { x: ring.reduce((s, p) => s + p.x, 0) / ring.length, z: ring.reduce((s, p) => s + p.z, 0) / ring.length }
  const cos = Math.cos((host.pitchDeg * Math.PI) / 180)
  const over = (p: Vec2): number[] => topsAt(sheet, p).map((y) => (y - roofPlaneTopAt(host, p.x, p.z)) * cos)

  it('its cheeks and its front have sheet lying on the tiles beside them, all along', () => {
    const fall = (p: Vec2): number => p.x * host.downslope.x + p.z * host.downslope.z
    const lowest = Math.max(...ring.map(fall))
    let sides = 0
    ring.forEach((a, i) => {
      const b = ring[(i + 1) % ring.length]
      const L = Math.hypot(b.x - a.x, b.z - a.z)
      const along = { x: (b.x - a.x) / L, z: (b.z - a.z) / L }
      const level = Math.abs(along.x * host.downslope.x + along.z * host.downslope.z)
      const front = level < 1e-3 && Math.abs(fall(a) - lowest) < 1e-3
      if (!front && level < 1 - 1e-3) return
      sides++
      let n = { x: -along.z, z: along.x }
      if ((centre.x - a.x) * n.x + (centre.z - a.z) * n.z > 0) n = { x: -n.x, z: -n.z }
      for (let k = 1; k < 10; k++) {
        const p = { x: a.x + (b.x - a.x) * (k / 10) + n.x * 0.06, z: a.z + (b.z - a.z) * (k / 10) + n.z * 0.06 }
        expect(over(p).some((o) => o > 0.07 && o < 0.12), `${front ? 'front' : 'cheek'} at ${k}/10: ${over(p)}`).toBe(true)
      }
    })
    expect(sides).toBe(3)
  })

  it('a sheet lies in every valley, on both its slopes, up to the crease', () => {
    const own = new Set(d.localRoofAssemblyId ? m.assemblies.flatMap((a) => (a.id === d.localRoofAssemblyId && a.kind === 'ROOF' ? a.planeIds : [])) : [])
    const valleys = m.roofEdges.filter((e) => e.kind === 'VALLEY' && e.planeIds.some((id) => own.has(id)))
    expect(valleys.length).toBeGreaterThan(0)
    for (const e of valleys) for (const k of [0.1, 0.5, 0.9]) {
      const L = Math.hypot(e.end.x - e.start.x, e.end.z - e.start.z)
      const n = { x: -(e.end.z - e.start.z) / L, z: (e.end.x - e.start.x) / L }
      const c = { x: e.start.x + (e.end.x - e.start.x) * k, z: e.start.z + (e.end.z - e.start.z) * k }
      for (const s of [-0.04, 0.04]) {
        const p = { x: c.x + n.x * s, z: c.z + n.z * s }
        const surface = Math.max(roofPlaneTopAt(host, p.x, p.z), ...m.roofPlanes.filter((q) => own.has(q.id) && e.planeIds.includes(q.id)).map((q) => roofPlaneTopAt(q, p.x, p.z)))
        expect(topsAt(sheet, p).some((y) => y > surface + 0.01 && y < surface + 0.12), `valley ${e.id} at ${k} ${s}`).toBe(true)
      }
    }
  })

  it('every piece of sheet is a closed solid facing outward', () => {
    expect(manifoldReport(sheet)).toMatchObject({ boundaryEdges: 0 }) // solids of it may touch along an edge
  })

  it('no rafter, trimmer or batten crosses an opening of the roof', () => {
    const wood = [...partOf(m, 'ROOF_RAFTER'), ...partOf(m, 'ROOF_BATTEN')]
    for (const o of m.roofOpenings.filter((x) => x.kind === 'ROOFLIGHT')) for (const kx of [0.2, 0.5, 0.8]) for (const kz of [0.2, 0.5, 0.8]) {
      const p = { x: o.footprint.minX + (o.footprint.maxX - o.footprint.minX) * kx, z: o.footprint.minZ + (o.footprint.maxZ - o.footprint.minZ) * kz }
      expect(topsAt(wood, p), `${o.id} at ${kx} ${kz}`).toEqual([])
    }
  })
})

describe('what else stands in a roof', () => {
  it('every stack has its strip of sheet round it, on a roof stated whole and as planes', () => {
    for (const m of [showcase, add(showcase, 'GABLE', at(0.76, 0.15), {})]) {
      const sheet = partOf(m, 'ROOF_FLASHING')
      expect(m.chimneys.length).toBeGreaterThan(0)
      for (const c of m.chimneys) {
        const r = c.footprint
        const [cx, cz] = [(r.minX + r.maxX) / 2, (r.minZ + r.maxZ) / 2]
        for (const p of [{ x: r.minX - 0.05, z: cz }, { x: r.maxX + 0.05, z: cz }, { x: cx, z: r.minZ - 0.05 }, { x: cx, z: r.maxZ + 0.05 }]) expect(topsAt(sheet, p).length, `${c.id} at ${p.x} ${p.z}`).toBeGreaterThan(0)
      }
    }
  })
})
