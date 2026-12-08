/**
 * Stage H6 — the feature classes the second house showed and the analyzer could not build: a gable frame drawn only on
 * the elevations (ADR-H6-1), a free-standing slat screen (ADR-H6-2), an opening that runs past the joint of two collinear
 * walls or a few centimetres past its wall's end on an update (ADR-H6-3), and a door's leaf material (ADR-H6-4).
 * Controlled fixtures only: no house of the evaluation set is named.
 */
import { describe, expect, it } from 'vitest'
import { applyCommands } from '@buildapp/commands'
import type { BuildingCommand } from '@buildapp/commands'
import { roofGeometry } from '@buildapp/geometry'
import { createEmptyModel, validateModel } from '@buildapp/model'
import type { CanonicalBuildingModel } from '@buildapp/model'
import { collinearJunctionShift, executeCorrections, facesAnotherBody, GABLE_FRAME_DEPTH_ASSUMED_M, keepSmallerInside, modelRevision } from '../src/consult/correct/execute.js'
import type { BindPicture, BindView, CorrectionProposal } from '../src/consult/correct/execute.js'
import { CAPABILITIES, DESCRIBE_OPERATIONS, operationsPrompt } from '../src/consult/correct/registry.js'
import { MODEL_DESCRIBE_SYSTEM } from '../src/consult/loop.js'
import { applyPalette, measurePalette } from '../src/appearance/palette.js'

const MPP = 0.025
const ZERO = 400
const W = 500
const H = 420
const raster = (): BindPicture['raster'] => ({ width: W, height: H, data: new Uint8ClampedArray(W * H * 4).fill(200) })
const row = (y: number): number => Math.round(ZERO - y / MPP)
// FRONT (z = 0) seen from outside: x = -1.25 at column 0, rising to the right
const FRONT_A0 = -1.25
const fCol = (x: number): number => Math.round((x - FRONT_A0) / MPP)
// LEFT (x = 0) seen from outside: z = 9 at column 0, falling to the right
const LEFT_A0 = 9
const lCol = (z: number): number => Math.round((LEFT_A0 - z) / MPP)
const front: BindPicture = { n: 2, frameId: 'frame-front', projection: 'ORTHOGRAPHIC_ELEVATION', transform: { x0: 0, y0: 0, scale: 1 }, raster: raster(), sourceByteHash: 'a'.repeat(64) }
const left: BindPicture = { n: 3, frameId: 'frame-left', projection: 'ORTHOGRAPHIC_ELEVATION', transform: { x0: 0, y0: 0, scale: 1 }, raster: raster(), sourceByteHash: 'b'.repeat(64) }
const frontView: BindView = { side: 'FRONT', frameId: 'frame-front', projection: { mpp: MPP, alongAtPx0: FRONT_A0, alongSign: 1, zeroRow: ZERO }, heights: true, roofAnchored: true, origin: 'ANALYZER', alongErrorM: 0.03, heightErrorM: 0.05 }
const leftView: BindView = { side: 'LEFT', frameId: 'frame-left', projection: { mpp: MPP, alongAtPx0: LEFT_A0, alongSign: -1, zeroRow: ZERO }, heights: true, roofAnchored: true, origin: 'ANALYZER', alongErrorM: 0.03, heightErrorM: 0.05 }

const house = (extra: BuildingCommand[] = []): CanonicalBuildingModel => {
  const r = applyCommands(createEmptyModel('m-h6', 'h6'), [
    { type: 'createBuilding', id: 'b', name: 'controlled' },
    { type: 'createLevel', id: 'l0', name: 'Ground', index: 0, elevation: 0, height: 2.8 },
    { type: 'createWallRing', id: 'g', levelId: 'l0', polygon: [{ x: 0, z: 0 }, { x: 10, z: 0 }, { x: 10, z: 8 }, { x: 0, z: 8 }], thickness: 0.3, height: 2.8, baseOffset: 0, kind: 'EXTERIOR', cornerOwnership: 'ALTERNATE' },
    { type: 'createRoof', id: 'roof', levelId: 'l0', kind: 'GABLE', footprint: { minX: 0, maxX: 10, minZ: 0, maxZ: 8 }, eaveOffset: 2.8, pitchDeg: 35, ridgeAxis: 'Z', overhang: 0, thickness: 0.25 },
    ...extra,
  ] as BuildingCommand[])
  if (r.failedAt !== undefined) throw new Error(`fixture: ${JSON.stringify(r.results[r.failedAt])}`)
  return r.model
}
const propose = (m: CanonicalBuildingModel, p: Partial<CorrectionProposal> & { operation: string }): CorrectionProposal => ({ proposalId: p.proposalId ?? 'p-h6', baseRevision: modelRevision(m), targetId: p.targetId ?? 'FRONT', origin: 'CONTROL', uncertainty: 'LOW', ...p } as CorrectionProposal)
const run = (m: CanonicalBuildingModel, ps: CorrectionProposal[]) => executeCorrections({ model: m, views: [frontView, leftView], pictures: [front, left], proposals: ps })

describe('H6 (ADR-H6-1): ADD_GABLE_FRAME — a frame the elevation draws round a gable, one plate in front of it', () => {
  const ridge = (m: CanonicalBuildingModel): number => roofGeometry(m.roofs[0], m.levels[0]).topAt(5, 4)
  const frame = (m: CanonicalBuildingModel, apexAt: number, patch: Record<string, unknown> = {}) => {
    const band = 0.5 / Math.cos((35 * Math.PI) / 180)
    return propose(m, { proposalId: 'gf-1', operation: 'ADD_GABLE_FRAME', targetId: 'roof', patch: { picture: 2, box: { x0: fCol(-0.1), x1: fCol(10.1), y0: row(apexAt), y1: row(0) }, innerBox: { x0: fCol(0.45), x1: fCol(9.55), y0: row(apexAt - band), y1: row(0) }, material: 'DARK_RENDER', ...patch } })
  }
  it('legs to the ground, a band along the rakes, its top on the drawn apex, standing proud of the gable wall by a named assumption', () => {
    const m = house()
    const apex = ridge(m) + 0.05
    const out = run(m, [frame(m, apex)])
    expect(out.records[0].status, out.records[0].why).toBe('COMMITTED')
    const p = out.model.wallPanels.find((w) => w.role === 'GABLE_FRAME')
    expect(p?.id).toBe('roof:gable-frame-min-z')
    expect(p?.hostId).toBe('roof')
    // in front of the front wall's face (z = 0), its outer face at -depth, across the roof's width as drawn
    expect(p?.start.z).toBeCloseTo(-GABLE_FRAME_DEPTH_ASSUMED_M, 6)
    expect(p?.thickness).toBeCloseTo(GABLE_FRAME_DEPTH_ASSUMED_M, 6)
    expect(Math.min(p?.start.x ?? 0, p?.end.x ?? 0)).toBeCloseTo(-0.1, 1)
    expect(p?.evidence?.properties?.thickness).toBe('ASSUMED')
    // the legs stand on the ground; the band's underside is above the walls' head in the middle
    const bottom = p?.bottom ?? []
    expect(bottom[0].y).toBeCloseTo(0, 6)
    expect(bottom[bottom.length - 1].y).toBeCloseTo(0, 6)
    expect(Math.max(...bottom.map((b) => b.y))).toBeGreaterThan(5)
    expect(Math.max(...(p?.top ?? []).map((t) => t.y))).toBeCloseTo(apex, 1)
    expect(validateModel(out.model).ok).toBe(true)
    // nothing else of the house moved
    expect(out.model.walls).toEqual(m.walls)
    expect(out.model.roofs).toEqual(m.roofs)
  })
  it('under a roof that overhangs the gable, the frame keeps below the roof\'s underside: the two never intersect (live run 2 rolled it back)', () => {
    const r = applyCommands(createEmptyModel('m-h6o', 'h6o'), [
      { type: 'createBuilding', id: 'b', name: 'controlled' },
      { type: 'createLevel', id: 'l0', name: 'Ground', index: 0, elevation: 0, height: 2.8 },
      { type: 'createWallRing', id: 'g', levelId: 'l0', polygon: [{ x: 0, z: 0 }, { x: 10, z: 0 }, { x: 10, z: 8 }, { x: 0, z: 8 }], thickness: 0.3, height: 2.8, baseOffset: 0, kind: 'EXTERIOR', cornerOwnership: 'ALTERNATE' },
      { type: 'createRoof', id: 'roof', levelId: 'l0', kind: 'GABLE', footprint: { minX: 0, maxX: 10, minZ: 0, maxZ: 8 }, eaveOffset: 2.8, pitchDeg: 35, ridgeAxis: 'Z', overhang: 0.3, thickness: 0.25 },
    ] as BuildingCommand[])
    const m = r.model
    const g = roofGeometry(m.roofs[0], m.levels[0])
    const out = run(m, [frame(m, g.topAt(5, 4))])
    expect(out.records[0].status, out.records[0].why).toBe('COMMITTED')
    const p = out.model.wallPanels.find((w) => w.role === 'GABLE_FRAME')
    for (const t of p?.top ?? []) expect(t.y).toBeLessThanOrEqual(g.undersideAt(Math.min(Math.max(p?.start.x ?? 0, -0.29) + t.u, 10.29), -0.1) + 1e-6)
  })
  it('counter-trial: an apex far below the ridge, a second frame on the same gable, a frame on the eaves side, are refused by name', () => {
    const m = house()
    expect(run(m, [frame(m, ridge(m) - 1.5)]).records[0].code).toBe('APEX_NOT_THE_RIDGE')
    const once = run(m, [frame(m, ridge(m))]).model
    expect(run(once, [frame(once, ridge(once))]).records[0].status).toBe('DUPLICATE')
    // the LEFT side is the eaves side of a ridge along Z: no gable faces it
    const side = propose(m, { proposalId: 'gf-2', operation: 'ADD_GABLE_FRAME', targetId: 'roof', patch: { picture: 3, box: { x0: lCol(8), x1: lCol(0), y0: row(3), y1: row(0) }, innerBox: { x0: lCol(7.5), x1: lCol(0.5), y0: row(2.5), y1: row(0) } } })
    expect(run(m, [side]).records[0].code).toBe('NOT_A_GABLE_END')
  })
})

describe('H6 (ADR-H6-2): ADD_SLAT_SCREEN — upright slats standing free, from two registered elevations', () => {
  const screen = (m: CanonicalBuildingModel, z: [number, number], x: [number, number], patch: Record<string, unknown> = {}) => propose(m, { proposalId: `sc-${z.join('-')}-${x.join('-')}`, operation: 'ADD_SLAT_SCREEN', targetId: 'LEFT', patch: { picture: 3, box: { x0: lCol(z[1]), x1: lCol(z[0]), y0: row(2.0), y1: row(0) }, depthPicture: 2, depthBox: { x0: fCol(x[0]), x1: fCol(x[1]), y0: row(2.0), y1: row(0) }, material: 'TIMBER', slats: 10, ...patch } })
  it('ten slats a metre beside the left wall: upright members restated as what they are, one FACADE assembly, sections named assumptions', () => {
    const m = house()
    const out = run(m, [screen(m, [2, 5], [-1.05, -0.95])])
    expect(out.records[0].status, out.records[0].why).toBe('COMMITTED')
    const a = out.model.assemblies.find((x) => x.kind === 'FACADE')
    expect(a?.kind).toBe('FACADE')
    if (a?.kind !== 'FACADE') return
    expect(a.side).toBe('LEFT')
    const slats = out.model.linearSolids.filter((s) => a.memberIds.includes(s.id))
    expect(slats.length).toBe(10)
    for (const s of slats) {
      expect(s.role).toBe('DECORATIVE')
      expect(s.end.y - s.start.y).toBeCloseTo(2.0, 2)
      expect(s.evidence?.properties?.width).toBe('ASSUMED')
    }
    expect(Math.min(...slats.map((s) => s.start.z))).toBeGreaterThan(1.99)
    expect(Math.max(...slats.map((s) => s.start.z))).toBeLessThan(5.01)
    expect(validateModel(out.model).ok).toBe(true)
  })
  it('an end-on place taking in the face line of a wall stands in that line (it closes the recess in the facade\'s line)', () => {
    const m = house()
    const out = run(m, [screen(m, [-3, -1], [-0.15, 0.1])])
    expect(out.records[0].status, out.records[0].why).toBe('COMMITTED')
    expect(Number((out.records[0].bound?.values as Record<string, number> | undefined)?.plane)).toBeCloseTo(0, 6)
  })
  it('counter-trial: a screen whose line lies inside the house, one from a parallel side, one too short, are refused by name', () => {
    const m = house()
    expect(run(m, [screen(m, [2, 5], [3, 3.1])]).records[0].code).toBe('INSIDE_BUILDING')
    const rightView: BindView = { ...frontView, side: 'RIGHT' }
    const parallel = executeCorrections({ model: m, views: [rightView, leftView], pictures: [front, left], proposals: [screen(m, [2, 5], [-1.05, -0.95])] })
    expect(parallel.records[0].code).toBe('DEPTH_NOT_ACROSS')
    expect(run(m, [screen(m, [2, 2.2], [-1.05, -0.95])]).records[0].code).toBe('OUT_OF_RANGE')
  })
})

describe('H6 (ADR-H6-3): an opening past the joint of two collinear walls is shifted back whole; a corner is never such a joint', () => {
  const twoBodies = (): CanonicalBuildingModel => house([{ type: 'createWallRing', id: 'k', levelId: 'l0', polygon: [{ x: 0, z: 8 }, { x: 4, z: 8 }, { x: 4, z: 12 }, { x: 0, z: 12 }], thickness: 0.3, height: 2.8, baseOffset: 0, kind: 'EXTERIOR', cornerOwnership: 'ALTERNATE' }] as BuildingCommand[])
  it('a little past the joint on the left wall line: moved into the wall that holds most of it, its width kept', () => {
    const m = twoBodies()
    const s = collinearJunctionShift(m, 'LEFT', 7.95, 8.75, 0)
    expect(s).toBeDefined()
    expect(s?.wallId.startsWith('k-')).toBe(true)
    expect((s?.toM[1] ?? 0) - (s?.toM[0] ?? 0)).toBeCloseTo(0.8, 6)
    expect(s?.toM[0]).toBeGreaterThanOrEqual(8)
  })
  it('counter-trial: 0.4 m past the joint (and moved further than the plan-keep rule), or past a corner (no collinear wall beyond), is not shifted', () => {
    const m = twoBodies()
    expect(collinearJunctionShift(m, 'LEFT', 7.6, 8.5, 0)).toBeUndefined()
    expect(collinearJunctionShift(m, 'FRONT', 9.5, 10.2, 0)).toBeUndefined()
  })
})

describe('H6 (ADR-H6-4): SET_MODULE — a door\'s leaf material, and a single TURN sash on a door is the leaf\'s own', () => {
  const withDoor = (): CanonicalBuildingModel => house([{ type: 'cutOpening', id: 'D', wallId: 'g-w0', kind: 'DOOR', offset: 4, sill: 0, width: 1.0, height: 2.1 }, { type: 'placeDoor', id: 'D-leaf', openingId: 'D' }] as BuildingCommand[])
  const box = { x0: fCol(4), x1: fCol(5), y0: row(2.1), y1: row(0) }
  it('a dark leaf is put in the dark finish material (defined when the model lacks it)', () => {
    const m = withDoor()
    const out = run(m, [propose(m, { proposalId: 'lm-1', operation: 'SET_MODULE', targetId: 'D', patch: { picture: 2, box, module: 'ENTRANCE_DOOR', leafMaterial: 'DARK_RENDER' } })])
    expect(out.records[0].status, out.records[0].why).toBe('COMMITTED')
    expect(out.model.doors.find((d) => d.id === 'D-leaf')?.materialId).toBe('mat-render-dark')
    expect(out.model.materials.some((x) => x.id === 'mat-render-dark')).toBe(true)
  })
  // Stage L1 (executor 1.18.0): the invariant is that a door LEAF never carries two sashes. It was held by refusing the
  // statement; now the opening is cut again as it stands and filled with a window unit that carries the module (the
  // 1.13.0 family rule extended to a module both families take, stated with more than one pane).
  it('a BALCONY_DOOR stated with one TURN sash on a door is kept, the sash not restated; with two sashes the door becomes a window unit, never a two-sash leaf', () => {
    const m = withDoor()
    const one = run(m, [propose(m, { proposalId: 'lm-2', operation: 'SET_MODULE', targetId: 'D', patch: { picture: 2, box, module: 'BALCONY_DOOR', sashes: ['TURN'] } })])
    expect(one.records[0].status, one.records[0].why).toBe('COMMITTED')
    expect(JSON.stringify(one.records[0])).toMatch(/not restated/)
    const two = run(m, [propose(m, { proposalId: 'lm-3', operation: 'SET_MODULE', targetId: 'D', patch: { picture: 2, box, module: 'BALCONY_DOOR', sashes: ['TURN', 'FIXED'] } })])
    expect(two.records[0].status, two.records[0].why).toBe('COMMITTED')
    expect(two.model.doors.some((d) => d.openingId === 'D' && (d.module?.sashes?.length ?? 0) >= 2)).toBe(false)
    expect(two.model.doors.some((d) => d.openingId === 'D')).toBe(false)
    const unit = two.model.windows.find((w) => w.openingId === 'D')
    expect(unit?.module).toEqual({ type: 'BALCONY_DOOR', sashes: [{ operation: 'TURN' }, { operation: 'FIXED' }] })
  })
  it('counter-trial: a leaf material on a window is refused', () => {
    const m = house([{ type: 'cutOpening', id: 'A', wallId: 'g-w0', kind: 'WINDOW', offset: 2, sill: 0.9, width: 1.2, height: 1.2 }, { type: 'placeWindow', id: 'A-unit', openingId: 'A' }] as BuildingCommand[])
    const out = run(m, [propose(m, { proposalId: 'lm-4', operation: 'SET_MODULE', targetId: 'A', patch: { picture: 2, box, module: 'WINDOW_FIXED', leafMaterial: 'DARK_RENDER' } })])
    expect(out.records[0].code).toBe('MODULE_INVALID')
    // a FULL glass leaf on a window unit is what it already is (kept); a STRIP on a window stays refused
    const full = run(m, [propose(m, { proposalId: 'lm-5', operation: 'SET_MODULE', targetId: 'A', patch: { picture: 2, box, module: 'WINDOW_FIXED', leafGlazing: 'FULL' } })])
    expect(full.records[0].status, full.records[0].why).toBe('COMMITTED')
    const strip = run(m, [propose(m, { proposalId: 'lm-6', operation: 'SET_MODULE', targetId: 'A', patch: { picture: 2, box, module: 'WINDOW_FIXED', leafGlazing: 'STRIP' } })])
    expect(strip.records[0].code).toBe('MODULE_INVALID')
  })
})

describe('H6: the new operations are offered to the description, from the registry', () => {
  it('ADD_SLAT_SCREEN and ADD_GABLE_FRAME are describing operations with prompts', () => {
    expect(DESCRIBE_OPERATIONS).toContain('ADD_SLAT_SCREEN')
    expect(DESCRIBE_OPERATIONS).toContain('ADD_GABLE_FRAME')
    // after the roof stage: the reader states the roof form where two roofs meet
    expect(DESCRIBE_OPERATIONS).toContain('SET_ROOF_JOIN')
    expect(MODEL_DESCRIBE_SYSTEM).toContain('SET_ROOF_JOIN —')
    expect(operationsPrompt(DESCRIBE_OPERATIONS)).toContain(CAPABILITIES.ADD_GABLE_FRAME.prompt)
    expect(MODEL_DESCRIBE_SYSTEM).toContain('ADD_SLAT_SCREEN')
  })
})

describe('H6 (ADR-H6-5): the palette is measured on every elevation read, a pixel for the smallest zone it lies in', () => {
  // two readings: on the first the timber zone is in shadow (dark), on the second in light; the roof is blue-grey with a chimney drawn over it
  const paint = (timber: [number, number, number]) => {
    const r = { width: 100, height: 100, data: new Uint8ClampedArray(100 * 100 * 4) }
    for (let y = 0; y < 100; y++) for (let x = 0; x < 100; x++) {
      const k = (y * 100 + x) * 4
      const c: [number, number, number] = y < 40 ? (x >= 40 && x < 50 && y < 20 ? [90, 90, 92] : [98, 117, 135]) : x < 50 ? timber : [102, 119, 135]
      r.data.set([...c, 255], k)
    }
    return r
  }
  const sketch = { walls: [{ id: 'w', class: 'DARK_RENDER', polygon: [[0, 40], [100, 40], [100, 100], [0, 100]] }, { id: 't', class: 'TIMBER', polygon: [[0, 40], [50, 40], [50, 100], [0, 100]] }], roofs: [{ id: 'r', polygon: [[0, 0], [100, 0], [100, 40], [0, 40]] }], openings: [], elements: [{ id: 'c', kind: 'CHIMNEY', polygon: [[40, 0], [50, 0], [50, 20], [40, 20]] }] } as unknown as Parameters<typeof measurePalette>[0][number]['sketch']
  it('the shadowed reading alone gives a dark timber; with the lit one the median follows the larger evidence; roof and chimney measured apart', () => {
    const shade = measurePalette([{ sketch, raster: paint([110, 80, 60]), sourceByteHash: 'a'.repeat(64) }])
    const both = measurePalette([{ sketch, raster: paint([110, 80, 60]), sourceByteHash: 'a'.repeat(64) }, { sketch, raster: paint([185, 156, 111]), sourceByteHash: 'b'.repeat(64) }, { sketch, raster: paint([185, 156, 111]), sourceByteHash: 'c'.repeat(64) }])
    expect(shade.find((p) => p.class === 'TIMBER')?.hex).toBe('#6e503c')
    expect(both.find((p) => p.class === 'TIMBER')?.hex).toBe('#b99c6f')
    expect(both.find((p) => p.class === 'TIMBER')?.pictures).toBe(3)
    // the dark render does not take the timber drawn inside it; the roof does not take the chimney drawn over it
    expect(both.find((p) => p.class === 'DARK_RENDER')?.hex).toBe('#667787')
    expect(both.find((p) => p.class === 'ROOF')?.hex).toBe('#627587')
    expect(both.find((p) => p.class === 'CHIMNEY')?.hex).toBe('#5a5a5c')
  })
  it('the colours go on the model materials of those classes only; a sliver changes nothing', () => {
    const m = house()
    const withRoof = { ...m, materials: [...m.materials.filter((x) => x.id !== 'mat-roof'), { id: 'mat-roof', name: 'Roof covering', color: '#5a5550' }] }
    const out = applyPalette(withRoof, [{ class: 'ROOF', hex: '#627587', samples: 5000, pictures: 4 }, { class: 'TIMBER', hex: '#b99c6f', samples: 50, pictures: 1 }])
    expect(out.model.materials.find((x) => x.id === 'mat-roof')?.color).toBe('#627587')
    expect(out.applied.map((a) => a.materialId)).toEqual(['mat-roof'])
    expect(out.model.walls).toEqual(withRoof.walls)
  })
})

describe('H6 (ADR-H6-6): a later finish zone keeps a smaller region of another finish lying wholly inside it', () => {
  const region = (id: string, materialId: string, a0: number, a1: number, b0: number, b1: number) => ({ id, hostId: 'g-w0', face: 'OUTER' as const, materialId, rect: { a0, a1, b0, b1 }, outline: [{ a: a0, b: b0 }, { a: a1, b: b0 }, { a: a1, b: b1 }, { a: a0, b: b1 }] })
  it('the strip stays under the whole-wall zone; a region the zone only partly covers, or of the same finish, goes', () => {
    const m = house()
    const before = { ...m, surfaceRegions: [region('strip', 'mat-timber', 4, 4.4, 0, 2.3), region('half', 'mat-timber', 8, 11, 0, 2), region('same', 'mat-render-dark', 1, 2, 0, 1)] } as CanonicalBuildingModel
    const after = { ...m, surfaceRegions: [region('wall', 'mat-render-dark', 0, 10, 0, 2.8)] } as CanonicalBuildingModel
    expect(keepSmallerInside(before, after).surfaceRegions.map((r) => r.id).sort()).toEqual(['strip', 'wall'])
    // nothing to keep: the model is returned as it is
    expect(keepSmallerInside(after, after)).toBe(after)
  })
})

describe('H6 (ADR-H6-7): an opening in the face another body stands against is on no side', () => {
  it('the doorway in the shared face is not offered to an elevation; an opening of the same wall outside the other body is', () => {
    // a wing x 10..14, z 2..6 against the main body's right wall (x = 10): a doorway at z 3..4 and a window at z 6.5..7.5
    const m = house([
      { type: 'createWallRing', id: 'k', levelId: 'l0', polygon: [{ x: 10, z: 2 }, { x: 14, z: 2 }, { x: 14, z: 6 }, { x: 10, z: 6 }], thickness: 0.3, height: 2.8, baseOffset: 0, kind: 'EXTERIOR', cornerOwnership: 'ALTERNATE' },
      { type: 'cutOpening', id: 'S', wallId: 'g-w1', kind: 'DOOR', offset: 3, sill: 0, width: 1, height: 2.1 },
      { type: 'cutOpening', id: 'V', wallId: 'g-w1', kind: 'WINDOW', offset: 6.5, sill: 0.9, width: 1, height: 1.2 },
    ] as BuildingCommand[])
    const w = m.walls.find((x) => x.id === 'g-w1')
    expect(w).toBeDefined()
    if (!w) return
    expect(facesAnotherBody(m, w, m.openings.find((o) => o.id === 'S') as never)).toBe(true)
    expect(facesAnotherBody(m, w, m.openings.find((o) => o.id === 'V') as never)).toBe(false)
  })
})

describe('H6: a pergola whose inner edge is read a little inside its host wall stands against that wall', () => {
  const pergola = (m: CanonicalBuildingModel, depth: [number, number]) => propose(m, { proposalId: `pg6-${depth.join('-')}`, operation: 'ADD_PERGOLA', patch: { picture: 2, box: { x0: fCol(2), x1: fCol(6), y0: row(2.6), y1: row(0) }, depthPicture: 3, depthBox: { x0: lCol(depth[1]), x1: lCol(depth[0]), y0: row(2.6), y1: row(0) }, material: 'TIMBER' } })
  it('read 0.3 m inside the front wall: built against it (live run 3 refused it as standing inside the house)', () => {
    const m = house()
    const out = run(m, [pergola(m, [-2.5, 0.3])])
    expect(out.records[0].status, out.records[0].why).toBe('COMMITTED')
    const a = out.model.assemblies.find((x) => x.kind === 'PERGOLA')
    expect(a?.hostIds).toEqual(['g-w0'])
  })
  it('counter-trial: a frame whose plan another wall of the house crosses well inside is still refused', () => {
    const m = house([{ type: 'createWallRing', id: 'k', levelId: 'l0', polygon: [{ x: 3, z: -3 }, { x: 5, z: -3 }, { x: 5, z: -0.01 }, { x: 3, z: -0.01 }], thickness: 0.3, height: 2.8, baseOffset: 0, kind: 'EXTERIOR', cornerOwnership: 'ALTERNATE' }] as BuildingCommand[])
    expect(run(m, [pergola(m, [-2.5, 0])]).records[0].status).not.toBe('COMMITTED')
  })
})
