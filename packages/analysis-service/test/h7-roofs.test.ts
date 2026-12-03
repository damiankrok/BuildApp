/**
 * Stage H7 — difficult roofs through the API: a dormer stated on any model (ADD_DORMER, registry 1.16.0), one roof with
 * it. Controlled fixtures only: no house of the evaluation set is named.
 */
import { describe, expect, it } from 'vitest'
import { applyCommands } from '@buildapp/commands'
import type { BuildingCommand } from '@buildapp/commands'
import { compileBuilding } from '@buildapp/geometry'
import { createEmptyModel, restateLegacyGable, validateModel } from '@buildapp/model'
import type { CanonicalBuildingModel } from '@buildapp/model'
import { executeCorrections, modelRevision } from '../src/consult/correct/execute.js'
import type { BindPicture, BindView, CorrectionProposal } from '../src/consult/correct/execute.js'
import { CAPABILITIES, CORRECTION_REGISTRY_VERSION, DESCRIBE_OPERATIONS } from '../src/consult/correct/registry.js'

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
    { type: 'createRoof', id: 'roof', levelId: 'l0', kind: 'GABLE', footprint: { minX: 0, maxX: 10, minZ: 0, maxZ: 8 }, eaveOffset: EAVE, pitchDeg: PITCH, ridgeAxis: 'X', overhang: 0, thickness: 0.25 },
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
  it('registry 1.16.0; ADD_DORMER is a describing operation with picture, box, dormerType, front and glazed', () => {
    expect(CORRECTION_REGISTRY_VERSION).toBe('1.16.0')
    expect(DESCRIBE_OPERATIONS).toContain('ADD_DORMER')
    expect(CAPABILITIES.ADD_DORMER.params).toEqual(['picture', 'box', 'dormerType', 'front', 'glazed', 'eavesY', 'ridgeLineY'])
    expect(CAPABILITIES.ADD_DORMER.prompt).toMatch(/NOT a roof window/)
  })
})
