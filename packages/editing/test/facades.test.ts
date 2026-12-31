/** 1435: what lies in one plane is painted as one, and a part of it can be set off in a shape of its own. */
import { compileBuilding, flushWith, sidePlane, type Side, type Triangle } from '@buildapp/geometry'
import { loadModel, serializeModel, type CanonicalBuildingModel } from '@buildapp/model'
import { describe, expect, it } from 'vitest'
import { facadeAt, facadeOf, lightScene, paintTarget, scopesOf, wornBy, zoneAt, type Facade } from '../src/facades.js'
import { performEdit } from '../src/perform.js'
import type { Edit } from '../src/protocol.js'
import { HOUSES } from './support/houses.js'

type Model = CanonicalBuildingModel
const SIDES: Side[] = ['OUTER', 'INNER', 'START', 'END']
const areaOf = (t: Triangle): number => {
  const [ux, uy, uz, vx, vy, vz] = [t.b.x - t.a.x, t.b.y - t.a.y, t.b.z - t.a.z, t.c.x - t.a.x, t.c.y - t.a.y, t.c.z - t.a.z]
  return Math.hypot(uy * vz - uz * vy, uz * vx - ux * vz, ux * vy - uy * vx) / 2
}
const facades = (m: Model): Facade[] => {
  const out: Facade[] = []
  for (const w of m.walls) for (const side of SIDES) {
    if (out.some((f) => f.pieces.some((p) => p.id === w.id && p.side === side))) continue
    const f = facadeOf(m, w.id, side)
    if (f) out.push(f)
  }
  return out
}
const seen = (f: Facade): string[] => {
  const all = new Map<string, number>()
  for (const p of f.pieces) for (const [id, a] of p.worn) all.set(id ?? '-', (all.get(id ?? '-') ?? 0) + a)
  return [...all].filter(([, a]) => a > 0.01).map(([id]) => id).sort()
}
const set = (m: Model, target: string, values: Record<string, string | number>, serial = 1): Model => {
  const r = performEdit(m, { type: 'SET', target, values } as Edit, serial)
  if (!r.ok) throw new Error(JSON.stringify(r.refusal))
  return r.model
}
const demo = HOUSES.find((h) => h.key.startsWith('marcowki'))!.model
const side = (m: Model): Facade => facadeOf(m, 'ring-main-1-w1', 'OUTER')!

describe('a facade is one surface', () => {
  it.each(HOUSES.map((h) => [h.key, h.model] as const))('%s: painted, it is of one material and nothing else has changed', (_, m) => {
    const all = facades(m).filter((f) => f.box.a1 - f.box.a0 > 1)
    expect(all.length).toBeGreaterThan(3)
    for (const f of all.slice(0, 5)) {
      const after = set(m, f.wallId, { colour: '#123456', finish: 'STONE', scope: `PLANE:${f.plane.way.x}:${f.plane.way.z}` })
      const g0 = facadeOf(after, f.wallId, f.side)!
      expect(seen(g0), JSON.stringify([f.wallId, f.side, g0.pieces.map((p) => [p.id, p.side, [...p.worn]])])).toHaveLength(1)
      const paint = after.materials.find((x) => x.color === '#123456')!
      expect(paint.finishClass).toBe('STONE')
      for (const g of facades(m)) {
        if (g.wallId === f.wallId && g.side === f.side) continue
        const now = facadeOf(after, g.wallId, g.side)!
        expect(seen(now), `${f.wallId} ${f.side} -> ${g.wallId} ${g.side}`).not.toContain(paint.id)
        expect(wornBy(now)).toBe(wornBy(g))
      }
      // colour only, and the file reads back
      expect(compileBuilding(after).diagnostics.filter((d) => d.severity === 'ERROR').length).toBeLessThanOrEqual(compileBuilding(m).diagnostics.filter((d) => d.severity === 'ERROR').length)
      expect(loadModel(serializeModel(after)).ok).toBe(true)
    }
  })

  it('takes the band over a pillar and the frame beside a wall, but not the edge of the roof or the front of a frame', () => {
    const pillar = facadeAt(demo, { x: 12, y: 1.2, z: 0 })!
    expect(pillar.pieces.map((p) => p.id).sort()).toEqual(['balcony-front-1', 'return-front-0-1', 'roof-attached-0:beam'])
    expect(paintTarget(demo, { x: 11, y: 2.9, z: 0 })!.target).toBe(paintTarget(demo, { x: 12, y: 1.2, z: 0 })!.target)
    expect(side(demo).pieces.map((p) => p.id)).toContain('roof-main:gable-frame-min-z')
    expect(side(demo).pieces.map((p) => p.id)).not.toContain('roof-main')
    expect(paintTarget(demo, { x: 0.1, y: 2, z: 0 })).toBeNull()
  })

  it('goes on being one when it is painted again, and gives way to a look a thing gets of its own', () => {
    const scope = scopesOf(side(demo))[0]
    const once = set(demo, 'ring-main-1-w1', { colour: '#aa0000', scope })
    const twice = set(once, 'ring-main-0-w1-0', { colour: '#00aa00', scope }, 2)
    expect(twice.sideFinishes!.length).toBe(once.sideFinishes!.length)
    expect(seen(side(twice))).toHaveLength(1)
    const own = set(twice, 'balcony-front-1', { colour: '#0000aa' }, 3)
    expect(own.sideFinishes!.some((s) => s.hostId === 'balcony-front-1')).toBe(false)
  })

  it('reaches the whole side of the house, and the whole house', () => {
    const f = side(demo)
    const wide = set(demo, f.wallId, { colour: '#aa0000', scope: scopesOf(f)[1] })
    const paint = wide.materials.find((x) => x.color === '#aa0000')!.id
    for (const g of facades(wide)) expect(seen(g).includes(paint), `${g.wallId} ${g.side}`).toBe(g.plane.way.x * f.plane.way.x + g.plane.way.z * f.plane.way.z > 0.99)
    const all = set(demo, f.wallId, { colour: '#aa0000', scope: 'ALL' })
    for (const g of facades(all)) expect(seen(g)).toEqual([all.materials.find((x) => x.color === '#aa0000')!.id])
  })
})

describe('a part of a facade', () => {
  const at = { x: 7.9, y: 3.4, z: 6 }
  const made = (shape: string): { m: Model; id: string } => {
    const r = performEdit(demo, { type: 'ADD', what: 'FACADE_ZONE', host: 'ring-main-1-w1', at, values: { zoneShape: shape, colour: '#aa0000', finish: 'STONE' } }, 1)
    if (!r.ok) throw new Error(JSON.stringify(r.refusal))
    return { m: r.model, id: r.select! }
  }
  const worn = (m: Model): number => {
    const id = m.materials.find((x) => x.color === '#aa0000')!.id
    const plane = sidePlane(m, 'ring-main-1-w1', 'OUTER')!
    return lightScene(m).meshes.filter((x) => x.materialId === id).flatMap((x) => x.triangles.filter((t) => flushWith(plane, t))).reduce((s, t) => s + areaOf(t), 0)
  }

  it.each(['RECT', 'ARCH', 'TRIANGLE', 'SLANT', 'OVAL', 'BAND', 'COLUMN'])('%s: lies where the finger was, over every wall in the plane, and is found there', (shape) => {
    const { m, id } = made(shape)
    expect(zoneAt(m, at)?.id).toBe(id)
    expect(worn(m)).toBeGreaterThan(0.8)
    if (shape === 'BAND') expect(new Set(lightScene(m).meshes.filter((x) => x.materialId === m.surfaceRegions.find((r) => r.id === id)!.materialId).map((x) => x.objectId)).size).toBeGreaterThan(2)
    // no solid is opened by it
    const open = (x: Model): string[] => compileBuilding(x).diagnostics.filter((d) => d.severity === 'ERROR').map((d) => d.code)
    expect(open(m)).toEqual(open(demo))
    expect(loadModel(serializeModel(m)).ok).toBe(true)
    const gone = performEdit(m, { type: 'REMOVE', target: id }, 2)
    expect(gone.ok && gone.model.surfaceRegions).toEqual(demo.surfaceRegions)
  })

  it('is moved, sized and given another shape over the whole surface, and stays when the wall under it is painted, pushed or cut', () => {
    const { m, id } = made('RECT')
    const region = (x: Model) => x.surfaceRegions.find((r) => r.id === id)!
    const moved = set(m, id, { offset: 0, sill: 0 }, 2)
    expect(region(moved).rect.b0).toBeLessThan(-2)
    expect(set(moved, id, { height: 5 }, 3)).toBeTruthy()
    expect(region(set(m, id, { zoneShape: 'ARCH' }, 2)).outline!.length).toBeGreaterThan(10)
    const painted = set(m, 'ring-main-1-w1', { colour: '#00aa00', scope: scopesOf(side(m))[0] }, 2)
    expect(worn(painted)).toBeCloseTo(worn(m), 3)
    const cut = performEdit(m, { type: 'SPLIT', target: 'ring-main-1-w1', at: { x: 7.9, y: 3.4, z: 9 } }, 2)
    expect(cut.ok).toBe(true)
    if (cut.ok) expect(worn(cut.model)).toBeCloseTo(worn(m), 2)
  })
})
