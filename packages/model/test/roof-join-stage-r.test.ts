/**
 * Stage R: a wing's gable stated as two planes whose ridge ends on another gable's side is joined into it as ONE roof
 * (`joinRoofSystems`): the wing's planes run on over the main slope to two VALLEYS, the main slope is cut away under
 * the wing, the wing's ridge runs to where it meets the main roof, and a ROOF assembly under the main roof's id holds
 * them. Every house here is invented (a main body 8 × 12 m, ridge along Z at 35°, a wing to its east or west) except
 * the last case, the delivered Bakopy model.
 */
import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'
import {
  assignRoofAssemblies,
  createEmptyModel,
  groupRoofPlanes,
  joinRoofSystems,
  parseModel,
  ROOF_ASSEMBLY_CATALOGUE,
  ROOF_JOIN_PROPERTY,
  roofPlaneTopAt,
  serializeModel,
  validateModel,
  type CanonicalBuildingModel,
  type RoofEdge,
  type RoofPlane,
  type Wall,
} from '../src/index.js'

const PITCH = 35
const TAN = Math.tan((PITCH * Math.PI) / 180)
const EAVE = 3
const r6 = (v: number): number => Math.round(v * 1e6) / 1e6

const wall = (id: string, a: [number, number], b: [number, number], topProfile?: Wall['topProfile']): Wall => ({ id, levelId: 'lvl-0', kind: 'EXTERIOR', start: { x: a[0], z: a[1] }, end: { x: b[0], z: b[1] }, thickness: 0.3, height: 7, baseOffset: 0, ...(topProfile ? { topProfile } : {}) })

/**
 * A wing gable over `rect`, ridge along X, as two planes and their edges (as the analyzer states one that stops at the
 * party line): eaves at `eave`, pitch `pitch`.
 */
function wingPlanes(rect: { x0: number; x1: number; z0: number; z1: number }, eave: number, pitch = PITCH, party: 'MIN' | 'MAX' = 'MIN'): { planes: RoofPlane[]; edges: RoofEdge[] } {
  const tan = Math.tan((pitch * Math.PI) / 180)
  const zr = (rect.z0 + rect.z1) / 2
  const ridgeY = r6(eave + (zr - rect.z0) * tan)
  const low: RoofPlane = { id: 'roof-wing-plane-low', levelId: 'lvl-0', boundary: [{ x: rect.x0, z: rect.z0 }, { x: rect.x0, z: zr }, { x: rect.x1, z: zr }, { x: rect.x1, z: rect.z0 }], datum: { x: rect.x0, y: eave, z: rect.z0 }, downslope: { x: 0, z: -1 }, pitchDeg: pitch, thickness: 0.28, materialId: 'mat-roof' }
  const high: RoofPlane = { id: 'roof-wing-plane-high', levelId: 'lvl-0', boundary: [{ x: rect.x0, z: zr }, { x: rect.x0, z: rect.z1 }, { x: rect.x1, z: rect.z1 }, { x: rect.x1, z: zr }], datum: { x: rect.x0, y: eave, z: rect.z1 }, downslope: { x: 0, z: 1 }, pitchDeg: pitch, thickness: 0.28, materialId: 'mat-roof' }
  const free = party === 'MIN' ? rect.x1 : rect.x0
  const edges: RoofEdge[] = [
    { id: 'roof-wing-ridge', kind: 'RIDGE', planeIds: [low.id, high.id], start: { x: rect.x0, y: ridgeY, z: zr }, end: { x: rect.x1, y: ridgeY, z: zr } },
    { id: 'roof-wing-eave-low', kind: 'EAVE', planeIds: [low.id], start: { x: rect.x0, y: eave, z: rect.z0 }, end: { x: rect.x1, y: eave, z: rect.z0 } },
    { id: 'roof-wing-eave-high', kind: 'EAVE', planeIds: [high.id], start: { x: rect.x0, y: eave, z: rect.z1 }, end: { x: rect.x1, y: eave, z: rect.z1 } },
    { id: 'roof-wing-verge-low', kind: 'VERGE', planeIds: [low.id], start: { x: free, y: eave, z: rect.z0 }, end: { x: free, y: ridgeY, z: zr } },
    { id: 'roof-wing-verge-high', kind: 'VERGE', planeIds: [high.id], start: { x: free, y: ridgeY, z: zr }, end: { x: free, y: eave, z: rect.z1 } },
  ]
  return { planes: [low, high], edges }
}

/** The main gable over x 0..8, z 0..12 (ridge along Z at x = 4, 2.8 m above the eaves), and a wing gable beside it. */
function house(wingRect: { x0: number; x1: number; z0: number; z1: number }, wingEave = EAVE, opts: { overhang?: number; party?: 'MIN' | 'MAX'; wingPitch?: number } = {}): CanonicalBuildingModel {
  const m = createEmptyModel('stage-r', 'stage R invented house')
  const w = wingPlanes(wingRect, wingEave, opts.wingPitch ?? PITCH, opts.party ?? 'MIN')
  const follows = { kind: 'FOLLOW_ROOF' as const, roofId: 'roof-main' }
  const wing = { kind: 'FOLLOW_ROOF_PLANES' as const, planeIds: w.planes.map((p) => p.id) }
  return {
    ...m,
    building: { id: 'bld', name: 'invented' },
    levels: [{ id: 'lvl-0', buildingId: 'bld', index: 0, elevation: 0, height: 7, name: 'Ground' }],
    materials: [{ id: 'mat-roof', name: 'Roof covering', color: '#333333' }],
    // the main body's two eave walls and the wing's gable wall (no corners: none of them meet)
    walls: [wall('main-w1', [8, 0], [8, 12], follows), wall('main-w3', [0, 12], [0, 0], follows), ...(opts.party === 'MAX' ? [wall('wing-w3', [wingRect.x0, wingRect.z1], [wingRect.x0, wingRect.z0], wing)] : [wall('wing-w1', [wingRect.x1, wingRect.z0], [wingRect.x1, wingRect.z1], wing)])],
    roofs: [{ id: 'roof-main', levelId: 'lvl-0', kind: 'GABLE', footprint: { minX: 0, maxX: 8, minZ: 0, maxZ: 12 }, eaveOffset: EAVE, pitchDeg: PITCH, ridgeAxis: 'Z', overhang: opts.overhang ?? 0, thickness: 0.28, materialId: 'mat-roof', assembly: structuredClone(ROOF_ASSEMBLY_CATALOGUE.RAFTER_TILED) as never }],
    roofPlanes: w.planes,
    roofEdges: w.edges,
  }
}

const plane = (m: CanonicalBuildingModel, id: string): RoofPlane => m.roofPlanes.find((p) => p.id === id) as RoofPlane
const mainRidgeY = EAVE + 4 * TAN

describe('stage R: a wing that runs into the main roof is one roof with it', () => {
  it('a ridge level with the main ridge: two valleys from the eave corners to the main ridge, one ROOF under the main id', () => {
    // wing 8 m wide (its ridge rises 4·tan as the main one does): level ridges
    const base = house({ x0: 8, x1: 14, z0: 2, z1: 10 })
    expect(validateModel(base).ok).toBe(true)
    const out = joinRoofSystems(base)
    expect(out.refused).toEqual([])
    expect(out.joined).toHaveLength(1)
    const m = out.model
    expect(validateModel(m).ok).toBe(true)
    expect(m.roofs.map((r) => r.id)).toEqual([])
    const roof = m.assemblies.find((a) => a.id === 'roof-main')
    expect(roof?.kind).toBe('ROOF')
    if (roof?.kind !== 'ROOF') return
    expect(roof.classification).toBe('INTERSECTING')
    expect([...roof.planeIds].sort()).toEqual(['roof-main-plane-high-0', 'roof-main-plane-high-1', 'roof-main-plane-low', 'roof-wing-plane-high', 'roof-wing-plane-low'])
    // the legacy roof's module goes with it, with the valley lining it never stated
    expect(roof.module?.module).toBe('RAFTER_TILED')
    expect(roof.module?.valley?.kind).toBe('FLASHING')
    const valleys = m.roofEdges.filter((e) => e.kind === 'VALLEY')
    expect(valleys).toHaveLength(2)
    // each valley runs from a wing eave corner on the main eave line to the point on the main ridge
    for (const v of valleys) {
      const ends = [v.start, v.end].sort((a, b) => a.y - b.y)
      expect(ends[0].x).toBeCloseTo(8, 6)
      expect(ends[0].y).toBeCloseTo(EAVE, 6)
      expect(ends[1].x).toBeCloseTo(4, 5)
      expect(ends[1].z).toBeCloseTo(6, 5)
      expect(ends[1].y).toBeCloseTo(mainRidgeY, 5)
    }
    // the wing's ridge runs on to the main ridge
    const ridge = m.roofEdges.find((e) => e.kind === 'RIDGE' && e.planeIds.includes('roof-wing-plane-low')) as RoofEdge
    expect(Math.min(ridge.start.x, ridge.end.x)).toBeCloseTo(4, 5)
    // the walls that followed either roof follow the joined planes
    for (const w of m.walls) expect(w.topProfile).toEqual({ kind: 'FOLLOW_ROOF_PLANES', planeIds: roof.planeIds })
    // outside the cut the main slopes are the legacy gable's surface
    expect(roofPlaneTopAt(plane(m, 'roof-main-plane-low'), 2, 6)).toBeCloseTo(EAVE + 2 * TAN, 9)
    expect(roofPlaneTopAt(plane(m, 'roof-main-plane-high-0'), 7, 1)).toBeCloseTo(EAVE + 1 * TAN, 9)
    // idempotent: a joined roof is never taken apart again
    expect(serializeModel(joinRoofSystems(m).model)).toBe(serializeModel(m))
  })

  it('a lower ridge: the valleys meet on the main slope under its ridge; the slope is one plane with a notch', () => {
    // wing 5 m wide: its ridge 2.5·tan over the eaves, under the main ridge
    const m = joinRoofSystems(house({ x0: 8, x1: 13, z0: 3, z1: 8 })).model
    expect(validateModel(m).ok).toBe(true)
    const valleys = m.roofEdges.filter((e) => e.kind === 'VALLEY')
    expect(valleys).toHaveLength(2)
    const apex = [valleys[0].start, valleys[0].end].sort((a, b) => b.y - a.y)[0]
    expect(apex.x).toBeGreaterThan(4.01)
    expect(apex.x).toBeLessThan(8)
    expect(apex.x).toBeCloseTo(8 - 2.5, 5)
    expect(m.roofPlanes.map((p) => p.id).sort()).toEqual(['roof-main-plane-high', 'roof-main-plane-low', 'roof-wing-plane-high', 'roof-wing-plane-low'])
    // the notched plane holds the apex on its outline; the main ridge is one edge
    expect(plane(m, 'roof-main-plane-high').boundary.some((q) => Math.abs(q.x - apex.x) < 1e-6 && Math.abs(q.z - apex.z) < 1e-6)).toBe(true)
    expect(m.roofEdges.filter((e) => e.kind === 'RIDGE' && e.planeIds.every((id) => id.startsWith('roof-main')))).toHaveLength(1)
  })

  it('on the other side: a wing to the west joins the low slope the same way', () => {
    const base = house({ x0: -6, x1: 0, z0: 2, z1: 10 }, EAVE, { party: 'MAX' })
    const m = joinRoofSystems(base).model
    expect(validateModel(m).ok).toBe(true)
    expect(m.roofPlanes.map((p) => p.id).sort()).toEqual(['roof-main-plane-high', 'roof-main-plane-low-0', 'roof-main-plane-low-1', 'roof-wing-plane-high', 'roof-wing-plane-low'])
    const valleys = m.roofEdges.filter((e) => e.kind === 'VALLEY')
    expect(valleys).toHaveLength(2)
    for (const v of valleys) expect(Math.max(v.start.x, v.end.x)).toBeCloseTo(4, 5)
  })

  it('eaves read a few centimetres off the main eaves are level with them (named), and the junction still closes', () => {
    const out = joinRoofSystems(house({ x0: 8, x1: 14, z0: 2, z1: 10 }, EAVE + 0.03))
    expect(out.joined).toHaveLength(1)
    expect(out.joined[0].adjustments.join(' ')).toMatch(/eaveY/)
    expect(validateModel(out.model).ok).toBe(true)
  })

  it('a reader who SAW the wing stop against the main roof keeps them apart; a projecting eave is named and kept whole', () => {
    const base = house({ x0: 8, x1: 14, z0: 2, z1: 10 })
    const stopped = { ...base, constraints: [{ id: 'roof-join-stop', kind: 'NOTE' as const, targetIds: ['roof-wing-plane-low', 'roof-wing-plane-high', 'roof-main'], property: ROOF_JOIN_PROPERTY, note: 'STOP: a wall rises between them' }] }
    const kept = joinRoofSystems(stopped)
    expect(kept.joined).toEqual([])
    expect(kept.model.roofs.map((r) => r.id)).toEqual(['roof-main'])
    const over = joinRoofSystems(house({ x0: 8, x1: 14, z0: 2, z1: 10 }, EAVE, { overhang: 0.4 }))
    expect(over.joined).toEqual([])
    expect(over.refused[0].why).toMatch(/project/)
    expect(over.model.roofs).toHaveLength(1)
  })

  it('a model with nothing to join is returned as it is (the same object)', () => {
    const base = house({ x0: 8, x1: 14, z0: 2, z1: 10 })
    const alone = { ...base, roofPlanes: [], roofEdges: [] }
    expect(joinRoofSystems(alone).model).toBe(alone)
    const apart = house({ x0: 9, x1: 15, z0: 2, z1: 10 }) // a metre clear of the main body: no party line
    expect(joinRoofSystems(apart).joined).toEqual([])
  })

  it('the roof module is given to a roof of planes, with its valleys lined', () => {
    const joined = joinRoofSystems(house({ x0: 8, x1: 14, z0: 2, z1: 10 })).model
    const bare = { ...joined, assemblies: joined.assemblies.map((a) => (a.kind === 'ROOF' ? { ...a, module: undefined } : a)) }
    const out = assignRoofAssemblies(bare as CanonicalBuildingModel)
    expect(out.assembled).toEqual(['roof-main'])
    const roof = out.model.assemblies.find((a) => a.id === 'roof-main')
    expect(roof?.kind === 'ROOF' && roof.module?.valley?.lap).toBe(0.15)
    expect(validateModel(out.model).ok).toBe(true)
  })

  it('planes the model already joins by creases are one roof (a gable of two planes standing alone)', () => {
    const base = house({ x0: 8, x1: 14, z0: 2, z1: 10 })
    const twoGables = { ...base, roofs: [], walls: base.walls.filter((w) => w.id.startsWith('wing')) }
    const out = groupRoofPlanes(twoGables)
    expect(out.grouped).toEqual(['roof-wing'])
    const roof = out.model.assemblies.find((a) => a.id === 'roof-wing')
    expect(roof?.kind === 'ROOF' && roof.classification).toBe('GABLE')
    expect(groupRoofPlanes(out.model).grouped).toEqual([])
  })

  it('Bakopy G2E (APK 1381): the wing that stopped at the party line runs into the main roof; the two ridges meet', () => {
    const sealed = parseModel(readFileSync(new URL('../../candidates/src/owner-v3610/bakopy-g2e-v3610.model.json', import.meta.url), 'utf8'))
    expect(sealed.roofPlanes.map((p) => p.id).sort()).toEqual(['roof-attached-0-plane-high', 'roof-attached-0-plane-low'])
    const out = joinRoofSystems(sealed)
    expect(out.refused).toEqual([])
    expect(out.joined.map((j) => [j.roofId, j.wings, j.valleys])).toEqual([['roof-main', ['roof-attached-0'], 2]])
    const m = out.model
    expect(validateModel(m).ok).toBe(true)
    const valleys = m.roofEdges.filter((e) => e.kind === 'VALLEY')
    // both valleys end where the two ridges meet: on the main ridge over x = 4.34
    for (const v of valleys) expect([v.start, v.end].sort((a, b) => b.y - a.y)[0].x).toBeCloseTo(8.689249 / 2, 4)
    const roof = m.assemblies.find((a) => a.id === 'roof-main')
    expect(roof?.kind === 'ROOF' && roof.chimneyIds.length).toBe(2)
  })
})
