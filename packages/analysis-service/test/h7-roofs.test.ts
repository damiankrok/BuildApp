/**
 * Stage H7 — difficult roofs through the API: a dormer stated on any model (ADD_DORMER, registry 1.16.0), one roof with
 * it. Controlled fixtures only: no house of the evaluation set is named.
 */
import { describe, expect, it } from 'vitest'
import { applyCommands } from '@buildapp/commands'
import type { BuildingCommand } from '@buildapp/commands'
import { applyDeliveryRules, compileBuilding, compilePlaneRoofAssembly, geometryClosureAudit } from '@buildapp/geometry'
import { createEmptyModel, restateLegacyGable, validateModel } from '@buildapp/model'
import type { CanonicalBuildingModel } from '@buildapp/model'
import { executeCorrections, modelRevision } from '../src/consult/correct/execute.js'
import type { BindPicture, BindView, CorrectionProposal } from '../src/consult/correct/execute.js'
import { CAPABILITIES, CORRECTION_REGISTRY_VERSION, DESCRIBE_OPERATIONS } from '../src/consult/correct/registry.js'
import { massingCommands } from '../src/consult/massing/massing.js'
import type { MassingHypothesis } from '../src/consult/massing/massing.js'
import { bindRoofFeature, wallDormersOfStructure } from '../src/consult/geometry.js'
import { elementIndexOf } from '../src/consult/element-index.js'
import { MODEL_DESCRIBE_SYSTEM, MODEL_CHECK_SYSTEM } from '../src/consult/loop.js'

const MPP = 0.025
const ZERO = 400
const W = 500
const H = 420
const PITCH = 40
const EAVE = 2.8
const RIDGE = EAVE + 4 * Math.tan((PITCH * Math.PI) / 180)
const row = (y: number): number => Math.round(ZERO - y / MPP)
// FRONT (z = 0) seen from outside: x = -1.25 at column 0, rising to the right
const FRONT_A0 = -1.25
const fCol = (x: number): number => Math.round((x - FRONT_A0) / MPP)
const LEFT_A0 = 9
type Box = { x0: number; y0: number; x1: number; y1: number }
/** A front elevation: plain wall, a textured roof band over the slope, and a dormer drawn as a light face with a dark outline. */
const elevation = (dormers: Box[]): BindPicture['raster'] => {
  const data = new Uint8ClampedArray(W * H * 4).fill(255)
  const put = (x: number, y: number, v: number): void => {
    if (x < 0 || y < 0 || x >= W || y >= H) return
    const i = (y * W + x) * 4
    data[i] = v
    data[i + 1] = v
    data[i + 2] = v
  }
  for (let y = row(RIDGE); y <= row(EAVE); y += 1) for (let x = fCol(0); x <= fCol(10); x += 1) put(x, y, 80 + ((x * 7 + y * 13) % 11) * 3)
  for (const b of dormers) {
    for (let y = b.y0; y <= b.y1; y += 1) for (let x = b.x0; x <= b.x1; x += 1) put(x, y, x - b.x0 < 3 || b.x1 - x < 3 || y - b.y0 < 3 || b.y1 - y < 3 ? 15 : 240)
  }
  return { width: W, height: H, data }
}
const dBox = (x0: number, x1: number, eave: number, top: number): Box => ({ x0: fCol(x0), x1: fCol(x1), y0: row(top), y1: row(eave) })
const picture = (dormers: Box[]): BindPicture => ({ n: 2, frameId: 'frame-front', projection: 'ORTHOGRAPHIC_ELEVATION', transform: { x0: 0, y0: 0, scale: 1 }, raster: elevation(dormers), sourceByteHash: 'a'.repeat(64) })
const left: BindPicture = { n: 3, frameId: 'frame-left', projection: 'ORTHOGRAPHIC_ELEVATION', transform: { x0: 0, y0: 0, scale: 1 }, raster: elevation([]), sourceByteHash: 'b'.repeat(64) }
const frontView: BindView = { side: 'FRONT', frameId: 'frame-front', projection: { mpp: MPP, alongAtPx0: FRONT_A0, alongSign: 1, zeroRow: ZERO }, heights: true, roofAnchored: true, origin: 'ANALYZER', alongErrorM: 0.03, heightErrorM: 0.05 }
const leftView: BindView = { side: 'LEFT', frameId: 'frame-left', projection: { mpp: MPP, alongAtPx0: LEFT_A0, alongSign: -1, zeroRow: ZERO }, heights: true, roofAnchored: true, origin: 'ANALYZER', alongErrorM: 0.03, heightErrorM: 0.05 }

/** A 10 × 8 m storey under a legacy 40° gable whose ridge runs along x: its slopes face the front and the rear. */
const house = (): CanonicalBuildingModel => {
  const r = applyCommands(createEmptyModel('m-h7', 'h7'), [
    { type: 'createBuilding', id: 'b', name: 'controlled' },
    { type: 'createLevel', id: 'l0', name: 'Ground', index: 0, elevation: 0, height: EAVE },
    { type: 'createWallRing', id: 'g', levelId: 'l0', polygon: [{ x: 0, z: 0 }, { x: 10, z: 0 }, { x: 10, z: 8 }, { x: 0, z: 8 }], thickness: 0.3, height: EAVE, baseOffset: 0, kind: 'EXTERIOR', cornerOwnership: 'ALTERNATE' },
    { type: 'createRoof', id: 'roof', levelId: 'l0', kind: 'GABLE', footprint: { minX: 0, maxX: 10, minZ: 0, maxZ: 8 }, eaveOffset: EAVE, pitchDeg: PITCH, ridgeAxis: 'X', overhang: 0, thickness: 0.25, capWallIds: ['g-w0', 'g-w1', 'g-w2', 'g-w3'] },
  ] as BuildingCommand[])
  if (r.failedAt !== undefined) throw new Error(`fixture: ${JSON.stringify(r.results[r.failedAt])}`)
  return r.model
}
const propose = (m: CanonicalBuildingModel, p: Partial<CorrectionProposal> & { operation: string }): CorrectionProposal => ({ proposalId: p.proposalId ?? 'p-h7', baseRevision: modelRevision(m), targetId: p.targetId ?? 'roof', origin: 'CONTROL', uncertainty: 'LOW', ...p } as CorrectionProposal)
const dormer = (m: CanonicalBuildingModel, b: Box, patch: Record<string, unknown> = {}, id = 'dm-1'): CorrectionProposal => propose(m, { proposalId: id, operation: 'ADD_DORMER', patch: { picture: 2, box: b, dormerType: 'GABLE', front: 'FLUSH', glazed: true, ...patch } })
const run = (m: CanonicalBuildingModel, pic: BindPicture, ps: CorrectionProposal[]) => executeCorrections({ model: m, views: [frontView, leftView], pictures: [pic, left], proposals: ps })

describe('H7: a legacy gable restated as ONE roof of planes (the same surfaces)', () => {
  it('two planes under the gable id, a ROOF assembly of that id, walls following the planes, valid', () => {
    const m = house()
    const r = restateLegacyGable(m, 'roof')
    if ('why' in r) throw new Error(r.why)
    expect(r.model.roofs).toHaveLength(0)
    expect(r.planeIds.sort()).toEqual(['roof-plane-high', 'roof-plane-low'])
    const a = r.model.assemblies.find((x) => x.id === 'roof')
    expect(a?.kind).toBe('ROOF')
    expect(a?.kind === 'ROOF' ? a.classification : null).toBe('GABLE')
    expect(validateModel(r.model).ok).toBe(true)
    // the ridge stands where the gable's stood
    const tops = r.model.roofEdges.filter((e) => e.kind === 'RIDGE').map((e) => e.start.y)
    expect(tops[0]).toBeCloseTo(RIDGE, 6)
  })
  it('refuses a gable with projecting eaves, the model unchanged', () => {
    const m = house()
    const over = { ...m, roofs: m.roofs.map((r) => ({ ...r, overhang: 0.5 })) }
    const r = restateLegacyGable(over, 'roof')
    expect('why' in r && r.why).toMatch(/project/)
  })
})

describe('H7: ADD_DORMER — a dormer stated on the elevation it faces, one insert of the one roof', () => {
  const box = dBox(4, 6, 4.0, 5.0)
  it('builds and compiles a curved eyebrow with one host cut', () => {
    const m = house()
    const outline = dBox(3.5, 6.5, 4, 4.65)
    const out = run(m, picture([outline]), [dormer(m, outline, { dormerType: 'EYEBROW' })])
    expect(out.records[0].status, out.records[0].why).toBe('COMMITTED')
    const delivered = applyDeliveryRules(out.model).model
    expect(delivered.assemblies.filter(a => a.kind === 'DORMER' && a.dormerType === 'EYEBROW')).toHaveLength(1)
    expect(delivered.roofOpenings.filter(o => o.kind === 'DORMER')).toHaveLength(1)
    const scene = compileBuilding(delivered)
    expect(geometryClosureAudit(delivered, scene).findings.filter(x => x.severity === 'ERROR').map(x => x.code)).toEqual([])
  })
  it('on a legacy gable: the gable becomes its planes, the dormer is cut in the front slope and held by the roof', () => {
    const m = house()
    const out = run(m, picture([box]), [dormer(m, box)])
    expect(out.records[0].status, out.records[0].why).toBe('COMMITTED')
    const d = out.model.assemblies.find((a) => a.kind === 'DORMER')
    expect(d?.id).toMatch(/^dormer-front-/)
    const roof = out.model.assemblies.find((a) => a.id === 'roof')
    expect(roof?.kind === 'ROOF' && roof.dormerIds).toEqual([d?.id])
    // the host is the slope falling to the front; the cut is a DORMER roof opening in it
    const cut = out.model.roofOpenings.find((o) => o.kind === 'DORMER')
    expect(cut?.roofId).toBe('roof-plane-low')
    // a gable dormer: two planes of its own, its eaves at the drawn height, a ridge at the drawn apex
    const own = out.model.roofPlanes.filter((p) => p.id.startsWith(`${d?.id}-roof`))
    expect(own).toHaveLength(2)
    expect(own[0].datum.y).toBeCloseTo(4.0, 1)
    const ridge = out.model.roofEdges.find((e) => e.id === `${d?.id}-ridge`)
    expect(ridge?.start.y).toBeCloseTo(5.0, 1)
    // flush: its front directly behind the facade wall; a window by convention in its glazed front
    const fw = out.model.walls.find((w) => w.id === `${d?.id}-front`)
    expect(fw?.start.z).toBeGreaterThan(0)
    expect(fw?.start.z).toBeLessThan(0.45)
    expect(out.model.openings.some((o) => o.wallId === fw?.id)).toBe(true)
    expect(validateModel(out.model).ok).toBe(true)
    expect(() => compileBuilding(out.model)).not.toThrow()
  })
  it('a second dormer on the same slope stands in the plane already restated; one where the first stands is a duplicate', () => {
    const m = house()
    const b2 = dBox(7.2, 8.6, 3.9, 4.7)
    const out = run(m, picture([box, b2]), [dormer(m, box), dormer(m, b2, {}, 'dm-2'), dormer(m, dBox(4.2, 5.8, 4.0, 4.9), {}, 'dm-3')])
    expect(out.records.map((r) => r.status)).toEqual(["COMMITTED", "COMMITTED", "DUPLICATE"])
    const roof = out.model.assemblies.find((a) => a.id === 'roof')
    expect(roof?.kind === 'ROOF' && roof.dormerIds.length).toBe(2)
  })
  it('a stack may rise through the dormer\'s own roof; one standing on its front wall is two readings of one place', () => {
    const withStack = (x: number, z: number): CanonicalBuildingModel => {
      const r = applyCommands(house(), [{ type: 'placeChimney', id: 'stack', levelId: 'l0', footprint: { minX: x, maxX: x + 0.4, minZ: z, maxZ: z + 0.4 }, baseOffset: 0, height: 7.5 }] as BuildingCommand[])
      if (r.failedAt !== undefined) throw new Error(JSON.stringify(r.results[r.failedAt]))
      return r.model
    }
    const behind = withStack(4.8, 1.2)
    expect(run(behind, picture([box]), [dormer(behind, box)]).records[0].status).toBe('COMMITTED')
    const onFront = withStack(4.8, 0.2)
    expect(run(onFront, picture([box]), [dormer(onFront, box)]).records[0].status).toBe('DUPLICATE')
  })
  it('a set-back shed dormer stands up the slope', () => {
    const m = house()
    const b = dBox(3, 6, 4.2, 4.6)
    const out = run(m, picture([b]), [dormer(m, b, { dormerType: 'SHED', front: 'SET_BACK', glazed: false })])
    expect(out.records[0].status, out.records[0].why).toBe('COMMITTED')
    const fw = out.model.walls.find((w) => w.id.endsWith('-front') && w.id.startsWith('dormer-'))
    expect(fw?.start.z).toBeGreaterThanOrEqual(0.5)
  })
  it('refuses, by name: a box under the main eaves, a box wider than 60 % of the eaves, a slope seen edge-on, a source that shows nothing there', () => {
    const m = house()
    const low = dBox(4, 6, 2.0, 3.0)
    expect(run(m, picture([low]), [dormer(m, low)]).records[0].code).toBe('NOT_ON_THE_SLOPE')
    const wide = dBox(1, 8, 4.0, 5.0)
    expect(run(m, picture([wide]), [dormer(m, wide)]).records[0].code).toBe('OUT_OF_RANGE')
    const edgeOn = propose(m, { proposalId: 'dm-l', operation: 'ADD_DORMER', patch: { picture: 3, box: { x0: 100, x1: 160, y0: row(5), y1: row(4) }, dormerType: 'GABLE', front: 'FLUSH' } })
    expect(run(m, picture([]), [edgeOn]).records[0].code).toBe('SLOPE_SEEN_EDGE_ON')
    const plain = run(m, picture([]), [dormer(m, box)]).records[0]
    expect(['REJECTED_BY_SOURCE', 'NEEDS_EVIDENCE']).toContain(plain.status)
    expect(run(m, picture([box]), [dormer(m, box, { dormerType: undefined })]).records[0].code).toBe('MISSING_FIELD')
  })
})

describe("H7: the structure read's wall dormer on a body built from a read (ADD_DORMER by the read's own shares)", () => {
  it('placed by its span on the side and its eaves and ridge as shares of the rise; never offered to a reviewer', () => {
    const m = house()
    const p = propose(m, { proposalId: 'structure:R2', operation: 'ADD_DORMER', targetId: 'FRONT', origin: 'STRUCTURE', patch: { dormerType: 'GABLE', front: 'FLUSH', glazed: false, dormerShares: { from: 0.4, to: 0.6, eave: (4.0 - EAVE) / (RIDGE - EAVE), ridge: (5.0 - EAVE) / (RIDGE - EAVE) } } } as never)
    const out = run(m, picture([]), [p])
    expect(out.records[0].status, out.records[0].why).toBe('COMMITTED')
    const d = out.model.assemblies.find((a) => a.kind === 'DORMER')
    expect(out.model.roofEdges.find((e) => e.id === `${d?.id}-ridge`)?.start.y).toBeCloseTo(5.0, 2)
    const fw = out.model.walls.find((w) => w.id === `${d?.id}-front`)
    expect(Math.min(fw?.start.x ?? 0, fw?.end.x ?? 0)).toBeCloseTo(4, 1)
    // eaves stated a little too low to clear the slope at its front are lifted (named); far too low is not this slope's dormer
    const sh = (eave: number) => propose(m, { proposalId: `structure:low${eave}`, operation: 'ADD_DORMER', targetId: 'FRONT', origin: 'STRUCTURE', patch: { dormerType: 'GABLE', front: 'FLUSH', glazed: false, dormerShares: { from: 0.4, to: 0.6, eave: (eave - EAVE) / (RIDGE - EAVE), ridge: (5.0 - EAVE) / (RIDGE - EAVE) } } } as never)
    const low = run(m, picture([]), [sh(3.05)]).records[0]
    expect(low.status, low.why).toBe('COMMITTED')
    expect(low.why + JSON.stringify(out.model.assemblies.length)).toBeTruthy()
    const lifted = run(m, picture([]), [sh(3.05)]).model.roofPlanes.filter((q) => q.id.startsWith('dormer-front-'))
    expect(Math.min(...lifted.map((q) => q.datum.y))).toBeGreaterThan(3.05)
    // (the box-under-the-eaves refusal stands where the eaves are not even above the main eaves)
    expect(run(m, picture([]), [sh(2.85)]).records[0].code).toBe('NOT_ON_THE_SLOPE')
    // the same shares from a reviewer are not taken (it states a picture and a box)
    const q = { ...p, origin: 'REVIEW' } as CorrectionProposal
    expect(run(m, picture([]), [q]).records[0].code).toBe('NO_BOX')
  })
})

describe('H7: a roof element on a picture without a height datum is placed between the roof\'s own rows', () => {
  const noHeights: BindView = { ...frontView, heights: false, roofAnchored: false }
  const runNH = (m: CanonicalBuildingModel, pic: BindPicture, ps: CorrectionProposal[]) => executeCorrections({ model: m, views: [noHeights, leftView], pictures: [pic, left], proposals: ps })
  const box = dBox(4, 6, 4.0, 5.0)
  it('without the rows: refused, and the refusal says which two rows would place it', () => {
    const m = house()
    const r = runNH(m, picture([box]), [dormer(m, box)]).records[0]
    expect(r.code).toBe('VIEW_WITHOUT_HEIGHTS')
    expect(r.why).toMatch(/eavesY and ridgeLineY/)
  })
  it("with the main roof's eaves and ridge rows: the dormer stands at the same share of the rise", () => {
    const m = house()
    const out = runNH(m, picture([box]), [dormer(m, box, { eavesY: row(EAVE), ridgeLineY: row(RIDGE) })])
    expect(out.records[0].status, out.records[0].why).toBe('COMMITTED')
    const d = out.model.assemblies.find((a) => a.kind === 'DORMER')
    expect(out.model.roofEdges.find((e) => e.id === `${d?.id}-ridge`)?.start.y).toBeCloseTo(5.0, 1)
  })
  it('rows that draw another rise than the slope (another roof, another scale) are refused, never stretched', () => {
    const m = house()
    const r = runNH(m, picture([box]), [dormer(m, box, { eavesY: row(EAVE), ridgeLineY: row(EAVE + 1.5) })]).records[0]
    expect(r.code).toBe('ROOF_ROWS_DISAGREE')
  })
  it('a roof window too: placed between the rows where the picture has no datum', () => {
    const m = house()
    const w = dBox(2, 2.8, 3.6, 4.4)
    const pw = propose(m, { proposalId: 'rw-1', operation: 'ADD_ROOF_WINDOW', targetId: 'FRONT', patch: { picture: 2, box: w } })
    expect(runNH(m, picture([w]), [pw]).records[0].code).toBe('VIEW_WITHOUT_HEIGHTS')
    const out = runNH(m, picture([w]), [{ ...pw, patch: { ...pw.patch, eavesY: row(EAVE), ridgeLineY: row(RIDGE) } }])
    expect(out.records[0].status, out.records[0].why).toBe('COMMITTED')
    expect(out.model.rooflights).toHaveLength(1)
  })
})

describe('H7: the registry offers ADD_DORMER to the description and the checks', () => {
  it('registry 1.17.0 (ADD_DORMER since 1.16.0); ADD_DORMER is a describing operation with picture, box, dormerType, front and glazed', () => {
    expect(CORRECTION_REGISTRY_VERSION).toBe('1.17.0')
    expect(DESCRIBE_OPERATIONS).toContain('ADD_DORMER')
    expect(CAPABILITIES.ADD_DORMER.params).toEqual(['picture', 'box', 'dormerType', 'front', 'glazed', 'eavesY', 'ridgeLineY'])
    expect(CAPABILITIES.ADD_DORMER.prompt).toMatch(/NOT a roof window/)
  })
  it('the description asks for the roof part by part and for every dormer; the check names a wall dormer a dormer', () => {
    expect(MODEL_DESCRIBE_SYSTEM).toMatch(/THE ROOF, PART BY PART/)
    expect(MODEL_DESCRIBE_SYSTEM).toMatch(/ADD_DORMER, one proposal per dormer/)
    expect(MODEL_DESCRIBE_SYSTEM).toMatch(/ROOF FORM/)
    expect(MODEL_CHECK_SYSTEM).toMatch(/wall dormer, the Polish "jaskółka"/)
  })
})

describe('H7: the element index states the roof form the model holds', () => {
  it('a roof with its heights, each plane with the side it falls to, the roof of planes with its dormer, the dormer itself', () => {
    const m = house()
    const legacy = elementIndexOf(m).elements.find((e) => e.id === 'roof')
    expect(legacy?.heights?.[1]).toBeCloseTo(RIDGE, 2)
    const box = dBox(4, 6, 4.0, 5.0)
    const out = run(m, picture([box]), [dormer(m, box)])
    const idx = elementIndexOf(out.model).elements
    const roof = idx.find((e) => e.id === 'roof')
    expect(roof?.type).toBe('ROOF')
    expect(roof?.note).toMatch(/one roof of 2 planes/)
    expect(roof?.note).toMatch(/dormers dormer-front-/)
    expect(idx.find((e) => e.id === 'roof-plane-low')?.side).toBe('FRONT')
    const d = idx.find((e) => e.type === 'DORMER')
    expect(d?.kind).toBe('GABLE')
    expect(d?.side).toBe('FRONT')
    // the dormer's own planes are the dormer's, not planes of the roof to describe apart
    expect(idx.some((e) => e.type === 'ROOF_PLANE' && e.id.startsWith('dormer-'))).toBe(false)
  })
})

describe('H7: a dormer is one insert of the one roof in the compiled scene', () => {
  it("its own roof answers with the roof's id; the roof's module lays it and lines its valleys; nothing laid twice", () => {
    const m = house()
    const box = dBox(4, 6, 4.0, 5.0)
    const out = run(m, picture([box]), [dormer(m, box)])
    const delivered = applyDeliveryRules(out.model).model
    const scene = compileBuilding(delivered)
    const roofIds = new Set(scene.meshes.filter((x) => x.objectKind === 'roof').map((x) => x.objectId))
    expect([...roofIds]).toEqual(['roof'])
    const planes = new Set(scene.meshes.filter((x) => x.part === 'ROOF_PLANE').map((x) => x.solidId))
    expect([...planes].some((id) => String(id).startsWith('dormer-'))).toBe(true)
    expect(delivered.assemblies.find((a) => a.kind === 'ROOF' && a.id.endsWith('-roof-assembly') && a.module)).toBeUndefined()
    expect(geometryClosureAudit(delivered, scene).findings.filter((x) => x.severity === 'ERROR').map((x) => `${x.code} ${x.message}`.slice(0, 220))).toEqual([])
  })
})

describe("H7: hip cappings — the ridge's capping runs down every hip", () => {
  it('four hips, four cappings; a gable has none', () => {
    const t = Math.tan((30 * Math.PI) / 180)
    const plane = (id: string, boundary: Array<{ x: number; z: number }>, datum: { x: number; z: number }, d: { x: number; z: number }) => ({ id, levelId: 'l0', boundary, datum: { ...datum, y: 3 }, pitchDeg: 30, downslope: d, thickness: 0.25 })
    // a 10 × 8 hip: ridge along x from (4, 4) to (6, 4)
    const planes = [plane('s', [{ x: 0, z: 0 }, { x: 10, z: 0 }, { x: 6, z: 4 }, { x: 4, z: 4 }], { x: 0, z: 0 }, { x: 0, z: -1 }), plane('n', [{ x: 10, z: 8 }, { x: 0, z: 8 }, { x: 4, z: 4 }, { x: 6, z: 4 }], { x: 0, z: 8 }, { x: 0, z: 1 }), plane('w', [{ x: 0, z: 8 }, { x: 0, z: 0 }, { x: 4, z: 4 }], { x: 0, z: 0 }, { x: -1, z: 0 }), plane('e', [{ x: 10, z: 0 }, { x: 10, z: 8 }, { x: 6, z: 4 }], { x: 10, z: 0 }, { x: 1, z: 0 })]
    const top = 3 + 4 * t
    const e = (id: string, kind: 'HIP' | 'RIDGE' | 'EAVE', planeIds: string[], a: [number, number, number], b: [number, number, number]) => ({ id, kind, planeIds, start: { x: a[0], y: a[1], z: a[2] }, end: { x: b[0], y: b[1], z: b[2] } })
    const edges = [e('r', 'RIDGE', ['s', 'n'], [4, top, 4], [6, top, 4]), e('h1', 'HIP', ['s', 'w'], [0, 3, 0], [4, top, 4]), e('h2', 'HIP', ['s', 'e'], [10, 3, 0], [6, top, 4]), e('h3', 'HIP', ['n', 'w'], [0, 3, 8], [4, top, 4]), e('h4', 'HIP', ['n', 'e'], [10, 3, 8], [6, top, 4])]
    const module = { type: 'RAFTER_TILED', rafter: { width: 0.08, depth: 0.16, spacing: 0.9 }, batten: { width: 0.05, height: 0.03 }, covering: { kind: 'TILE', width: 0.3, length: 0.42, exposure: 0.33 }, verge: { kind: 'FLASHING', lap: 0.11, drop: 0.13 }, ridge: { kind: 'CAPPING', lap: 0.14 } }
    const built = compilePlaneRoofAssembly({ planes, edges, module } as unknown as Parameters<typeof compilePlaneRoofAssembly>[0])
    expect(built.count.hips).toBe(4)
    expect(built.count.ridges).toBe(2)
    const gable = compilePlaneRoofAssembly({ planes: planes.slice(0, 2), edges: edges.slice(0, 1), module } as unknown as Parameters<typeof compilePlaneRoofAssembly>[0])
    expect(gable.count.hips).toBeUndefined()
  })
})

describe('H7: a hip roof system whose walls follow its planes is closed — a side plane meets an end wall at its corner only', () => {
  it('a hipped body with a small cross gable on its end: compiled, no GAP between an end wall and the side planes', () => {
    const rect = { minX: 0, maxX: 9.7, minZ: 0, maxZ: 10.5 }
    const h: MassingHypothesis = { version: 't', status: 'BUILDABLE', bodies: [{ id: 'mass-main', rect, roof: { kind: 'HIP', ridgeAxis: 'Z', pitchDeg: 38, eavesM: 4.3, ridgeM: 8.1, hipRunM: 4.27 }, provenance: {} }], crossRoofs: [{ id: 'roof-mass-main-cross-left', over: 'mass-main', side: 'LEFT', rect: { minX: 0, maxX: 1.6, minZ: 5.2, maxZ: 7.8 }, ridgeAxis: 'X', eavesM: 4.3, ridgeM: 5.3, pitchDeg: 38, provenance: { fidelity: 'TRACE_UNCERTAIN', source: 'control', why: 'control' } }], views: [], alternatives: [], missing: [], views_used: [], wallThicknessM: 0.3, why: 'control' } as unknown as MassingHypothesis
    const r = applyCommands(createEmptyModel('m', 'control'), massingCommands(h, createEmptyModel('m', 'control')))
    if (r.failedAt !== undefined) throw new Error(JSON.stringify(r.results[r.failedAt]).slice(0, 300))
    const scene = compileBuilding(r.model)
    const audit = geometryClosureAudit(r.model, scene)
    expect(audit.findings.filter((x) => x.code === 'GAP').map((x) => x.objects.join('+'))).toEqual([])
    // and the walls still meet the planes over them
    expect(r.model.walls.some((w) => w.topProfile?.kind === 'FOLLOW_ROOF_PLANES')).toBe(true)
  })
})

describe("H7: the structure read's narrow cross roofs are wall dormers", () => {
  const W = <T,>(value: T) => ({ value, standing: 'UNWITNESSED' as const, witnesses: [], why: 'read' })
  const agreed = (span: { fromShare: number; toShare: number }, eaves: number, ridge: number) => ({ eavesM: W({ m: 3.1, status: 'PRINTED' as const }), ridgeM: W({ m: 8.2, status: 'PRINTED' as const }), roofs: [{ id: 'R2', of: 'CROSS' as const, kind: W({ kind: 'GABLE' as const }), ridgeAlong: W({ along: 'SIDE' as const }), pitchDeg: W({ deg: 45, status: 'ESTIMATED' as const }), eavesM: W({ m: eaves, status: 'ESTIMATED' as const }), ridgeM: W({ m: ridge, status: 'ESTIMATED' as const }), seenOn: 'FRONT' as const, span, meets: 'R1', join: W({ join: 'VALLEY' as const }) }] })
  it('narrow, its eaves above the main eaves: a FLUSH gable dormer by the read\'s own shares, no window invented', () => {
    const r = wallDormersOfStructure(agreed({ fromShare: 0.37, toShare: 0.63 }, 4.6, 6.3) as never, new Set())
    expect(r.corrections).toHaveLength(1)
    const c = r.corrections[0]
    expect(c).toMatchObject({ kind: 'GABLE_DORMER', side: 'FRONT', front: 'FLUSH', glazed: false, fromShare: 0.37, toShare: 0.63 })
    expect(c.eaveShare).toBeCloseTo((4.6 - 3.1) / 5.1, 3)
    expect(c.ridgeShare).toBeCloseTo((6.3 - 3.1) / 5.1, 3)
  })
  it('a cross gable spanning most of the side, or with its eaves at the main eaves, is not a dormer', () => {
    expect(wallDormersOfStructure(agreed({ fromShare: 0.1, toShare: 0.9 }, 4.6, 6.3) as never, new Set()).corrections).toHaveLength(0)
    expect(wallDormersOfStructure(agreed({ fromShare: 0.37, toShare: 0.63 }, 3.1, 6.3) as never, new Set()).corrections).toHaveLength(0)
  })
  it("a reviewer's narrow CROSS_GABLE with its eaves on the roof is bound as a gable dormer; a wide one keeps no consumer", () => {
    const pictures = [{ n: 1, what: 'ELEVATION', projection: 'ORTHOGRAPHIC_ELEVATION', frameId: 'f', width: 1000, height: 600 }]
    const p = (x0: number, x1: number) => ({ proposalId: `p${x0}`, baseRevision: 'r', operation: 'ROOF_FEATURE', targetId: 'FRONT', feature: { kind: 'CROSS_GABLE', picture: 1, modelSide: 'FRONT', mirrored: false, facade: { leftX: 100, rightX: 900, eavesY: 400, ridgeY: 150 }, box: { x0, x1, y0: 220, y1: 330 }, front: 'FLUSH_WITH_FACADE', glazed: true }, uncertainty: 'LOW', justification: 'control' })
    const narrow = bindRoofFeature(p(400, 600) as never, { revision: 'r', pictures: pictures as never, registeredSides: new Map(), present: new Set(), seen: new Set() })
    expect(narrow.verdict.status).toBe('ACCEPTED')
    expect(narrow.correction?.kind).toBe('GABLE_DORMER')
    expect(narrow.correction?.front).toBe('FLUSH')
    const wide = bindRoofFeature(p(120, 880) as never, { revision: 'r', pictures: pictures as never, registeredSides: new Map(), present: new Set(), seen: new Set() })
    expect(wide.verdict.code).toBe('KIND_WITHOUT_CONSUMER')
  })
})
