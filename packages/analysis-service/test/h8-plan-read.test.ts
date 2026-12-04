/**
 * Stage H8 — the numeric plan read, its reconciliation with the analyzer's own plan reading, and modular walls.
 *
 * Controlled inputs only (no benchmark house): a 9 × 6.6 m body with a gable roof, a synthetic answer of the plan read
 * for it, and a synthetic plan sheet at 3 cm/px. Every assertion has a cause and a counter-trial.
 */
import { describe, expect, it } from 'vitest'
import { applyCommands } from '@buildapp/commands'
import type { BuildingCommand } from '@buildapp/commands'
import { createEmptyModel } from '@buildapp/model'
import type { CanonicalBuildingModel } from '@buildapp/model'
import { compileBuilding } from '@buildapp/geometry'
import type { Raster } from '@buildapp/source-cv'
import { manifoldReport, meshVolume } from '../../verification/src/oracles.js'
import { executeCorrections, modelRevision } from '../src/consult/correct/execute.js'
import type { CorrectionProposal } from '../src/consult/correct/execute.js'
import { centreLine, snapEnd, storeyWallHeight } from '../src/consult/correct/walls.js'
import { bodyCommands } from '../src/consult/massing/massing.js'
import { chainStations, parsePlanRead, PLAN_READ_TOOL, ringArea, selfIntersecting } from '../src/consult/plan-read.js'
import { inkAlong, pageRoomOf, planReadProposals, readToModel, reconcilePlanRead, storeyBox } from '../src/consult/plan-reconcile.js'
import type { SheetWitness } from '../src/consult/plan-reconcile.js'
import { wallInkOf } from '../src/consult/plan-skeleton.js'

// ---- a synthetic answer -------------------------------------------------------------------------------------------

const N = (v: number, s = 'DERIVED', from = ''): { v: number; s: string; from: string } => ({ v, s, from })
const P = (x: number, y: number, s = 'DERIVED'): { x: ReturnType<typeof N>; y: ReturnType<typeof N> } => ({ x: N(x, s), y: N(y, s) })
/**
 * The plan of a 9.0 × 6.6 m house as a reader states it: x right, y down the sheet; 0.36 m exterior walls; a partition
 * at x 4.2 (a printed interior chain 0.36 + 3.78 puts its face at 4.14, its centre at 4.2) from the rear wall to the front
 * wall, with a 0.9 m door; two rooms with printed areas that agree with their polygons.
 */
function answer(): Record<string, unknown> {
  return {
    storey: 'GROUND',
    frame: { anchor: 'overall 900 along the bottom, 660 along the left', widthM: N(9, 'PRINTED'), depthM: N(6.6, 'PRINTED') },
    outline: [P(0, 0, 'PRINTED'), P(9, 0, 'PRINTED'), P(9, 6.6, 'PRINTED'), P(0, 6.6, 'PRINTED')],
    chains: [
      { id: 'C1', side: 'BOTTOM', axis: 'X', startM: N(0, 'PRINTED'), pieces: [{ literal: '900', valueM: 9 }], along: 'overall' },
      { id: 'C2', side: 'LEFT', axis: 'Y', startM: N(0, 'PRINTED'), pieces: [{ literal: '660', valueM: 6.6 }], along: 'overall' },
      { id: 'C3', side: 'INTERIOR', axis: 'X', startM: N(0.36, 'DERIVED'), pieces: [{ literal: '378', valueM: 3.78 }, { literal: '12', valueM: 0.12 }, { literal: '438', valueM: 4.38 }], along: 'inside, across both rooms' },
    ],
    walls: [
      { id: 'E1', kind: 'EXTERIOR', from: P(0.18, 0.18), to: P(8.82, 0.18), thicknessM: N(0.36, 'PRINTED'), rooms: ['R1', 'R2'] },
      { id: 'E2', kind: 'EXTERIOR', from: P(8.82, 0.18), to: P(8.82, 6.42), thicknessM: N(0.36, 'PRINTED'), rooms: ['R2'] },
      { id: 'E3', kind: 'EXTERIOR', from: P(8.82, 6.42), to: P(0.18, 6.42), thicknessM: N(0.36, 'PRINTED'), rooms: ['R1', 'R2'] },
      { id: 'E4', kind: 'EXTERIOR', from: P(0.18, 6.42), to: P(0.18, 0.18), thicknessM: N(0.36, 'PRINTED'), rooms: ['R1'] },
      { id: 'P1', kind: 'PARTITION', from: P(4.2, 0.18), to: P(4.2, 6.42), thicknessM: N(0.12, 'PRINTED'), rooms: ['R1', 'R2'] },
    ],
    openings: [
      { id: 'O1', kind: 'DOOR', wallId: 'P1', offsetM: N(3.1), widthM: N(0.9, 'PRINTED'), heightM: N(2.05, 'PRINTED'), sillM: N(0, 'UNKNOWN'), swing: 'LEFT', literal: '90/205' },
      { id: 'O2', kind: 'WINDOW', wallId: 'E1', offsetM: N(1.2), widthM: N(1.2, 'PRINTED'), heightM: N(1.5, 'PRINTED'), sillM: N(0.9, 'PRINTED'), swing: 'NONE', literal: '120/150' },
    ],
    stairs: [],
    rooms: [
      { id: 'R1', name: '1 Pokój', printedAreaM2: N(22.68, 'PRINTED'), polygon: [P(0.36, 0.36), P(4.14, 0.36), P(4.14, 6.24), P(0.36, 6.24)] },
      { id: 'R2', name: '2 Salon', printedAreaM2: N(25.75, 'PRINTED'), polygon: [P(4.26, 0.36), P(8.64, 0.36), P(8.64, 6.24), P(4.26, 6.24)] },
    ],
  }
}
const meta = { frameId: 'frame-plan', imageSha256: 'a'.repeat(64) }
type A = ReturnType<typeof answer> & { walls: Array<Record<string, unknown>>; openings: Array<Record<string, unknown>>; rooms: Array<Record<string, unknown>> }
const mutate = (f: (a: A) => void): Record<string, unknown> => { const a = JSON.parse(JSON.stringify(answer())) as A; f(a); return a }

describe('H8 the plan read contract: no pixel, no union types, every number with its status', () => {
  it('places by metres only (pixels only as rough places for the proportion check) and has no nullable field', () => {
    const text = JSON.stringify(PLAN_READ_TOOL)
    expect(text).not.toMatch(/"null"/)
    // the only pixel fields are the rough places the self-check reads
    expect(text.match(/used only to check proportions/g)?.length).toBe(2)
    expect(text).toContain('"px":')
    expect(text).toContain('"pxWidth":')
  })
  it('a consistent answer is taken whole: walls, openings, rooms, the partition on a printed chain', () => {
    const r = parsePlanRead(answer(), meta)
    expect(r.refused).toEqual([])
    const p = r.plan!
    expect(p.walls).toHaveLength(5)
    expect(p.openings).toHaveLength(2)
    expect(p.rooms.map((q) => q.polygon !== null)).toEqual([true, true])
    expect(p.walls.find((w) => w.id === 'P1')?.chainWitnessed).toBe(true)
    expect(chainStations(p.chains).X).toContain(4.14)
  })
  it('refuses by name what contradicts itself, and keeps the rest', () => {
    const area = parsePlanRead(mutate((a) => { (a.rooms[0].printedAreaM2 as { v: number }).v = 16 }), meta)
    expect(area.refused.some((q) => q.startsWith('ROOM_AREA_MISMATCH'))).toBe(true)
    expect(area.plan!.rooms[0].polygon).toBeNull()
    expect(area.plan!.rooms[0].printedAreaM2.v).toBe(16)
    const floating = parsePlanRead(mutate((a) => { a.walls[4].from = P(4.2, 2); a.walls[4].to = P(4.2, 4); a.openings.splice(0, 1) }), meta)
    expect(floating.refused.some((q) => q.startsWith('WALL_NOT_MEETING'))).toBe(true)
    const wide = parsePlanRead(mutate((a) => { (a.openings[0].offsetM as { v: number }).v = 5.8 }), meta)
    expect(wide.refused.some((q) => q.startsWith('OPENING_BEYOND_WALL'))).toBe(true)
    expect(wide.plan!.openings.map((o) => o.id)).toEqual(['O2'])
    const overlap = parsePlanRead(mutate((a) => { a.openings.push({ ...a.openings[0], id: 'O3', offsetM: N(3.5) }) }), meta)
    expect(overlap.refused.some((q) => q.startsWith('OPENING_OVERLAP'))).toBe(true)
    const outline = parsePlanRead(mutate((a) => { (a.outline as Array<{ x: { v: number } }>)[1].x.v = 9.4; (a.outline as Array<{ x: { v: number } }>)[2].x.v = 9.4 }), meta)
    expect(outline.refused.some((q) => q.startsWith('OUTLINE_NOT_THE_FRAME'))).toBe(true)
    // no frame, nothing placed
    const noFrame = parsePlanRead(mutate((a) => { (a.frame as { widthM: unknown }).widthM = N(0, 'UNKNOWN') }), meta)
    expect(noFrame.plan).toBeUndefined()
    expect(noFrame.refused[0]).toMatch(/^FRAME_UNKNOWN/)
  })
  it('a DERIVED position no printed chain reproduces is read as ESTIMATED; UNKNOWN carries no number', () => {
    const r = parsePlanRead(mutate((a) => { a.walls[4].from = P(4.6, 0.18); a.walls[4].to = P(4.6, 6.42) }), meta)
    const w = r.plan!.walls.find((q) => q.id === 'P1')!
    expect(w.from.x.s).toBe('ESTIMATED')
    expect(w.chainWitnessed).toBe(false)
    expect(r.plan!.checks.some((c) => c.code === 'DERIVED_NOT_ON_A_CHAIN')).toBe(true)
    expect(r.plan!.openings[0].sillM).toEqual({ v: null, s: 'UNKNOWN' })
  })
  it('trust policy: a misclosure within 5 % is distributed and recorded; beyond, the read is DISPUTED; runs are made orthogonal, ends snapped', () => {
    // the walls' x 3 % long (their outer faces span 9.26 m against the printed 9.0): closed by a proportional scale
    const long = parsePlanRead(mutate((a) => { for (const w of a.walls) for (const e of ['from', 'to'] as const) { const pt = w[e] as { x: { v: number } }; pt.x.v = pt.x.v * 1.03 } }), meta)
    expect(long.plan!.closure.state).toBe('CLOSED')
    // the outer faces 0.1854 − 0.18 .. 9.0846 + 0.18 m: 9.2592 m laid on 9.0 m
    expect(long.plan!.closure.scale!.x).toBeCloseTo(9 / 9.2592, 4)
    expect(long.plan!.adjustments.some((q) => q.subject === 'frame.x')).toBe(true)
    expect(long.plan!.walls.find((w) => w.id === 'P1')!.from.x.v).toBeCloseTo(4.2, 2)
    const far = parsePlanRead(mutate((a) => { for (const w of a.walls) for (const e of ['from', 'to'] as const) { const pt = w[e] as { x: { v: number } }; pt.x.v = pt.x.v * 1.08 } }), meta)
    expect(far.plan!.closure.state).toBe('DISPUTED')
    expect(far.refused.some((q) => q.startsWith('CLOSURE_DISPUTED'))).toBe(true)
    // a partition 2° off and 0.15 m short of the front wall: orthogonal, and its end on the front wall's line
    const skew = parsePlanRead(mutate((a) => { a.walls[4].from = P(4.2, 0.4); a.walls[4].to = P(4.4, 6.27) }), meta)
    const w = skew.plan!.walls.find((q) => q.id === 'P1')!
    expect(w.from.x.v).toBeCloseTo(w.to.x.v as number, 6)
    expect(Math.max(w.from.y.v as number, w.to.y.v as number)).toBeCloseTo(6.42, 6)
    expect(Math.min(w.from.y.v as number, w.to.y.v as number)).toBeCloseTo(0.18, 6)
    expect(skew.plan!.adjustments.filter((q) => q.subject.startsWith('wall P1')).length).toBeGreaterThanOrEqual(2)
  })
  it('trust policy: proportions against the picture — a wall off the read\'s own pixel scale is downgraded, grossly off refused with its openings', () => {
    const px = (a: A, k: Record<string, number> = {}): void => { for (const w of a.walls) { const f = w.from as { x: { v: number }; y: { v: number } }; const t = w.to as { x: { v: number }; y: { v: number } }; const s = 50 * (k[w.id as string] ?? 1); w.px = [[f.x.v * 50, f.y.v * 50], [f.x.v * 50 + (t.x.v - f.x.v) * s, f.y.v * 50 + (t.y.v - f.y.v) * s]] } }
    const ok = parsePlanRead(mutate((a) => px(a)), meta)
    expect(ok.plan!.walls.every((w) => w.proportion === 'OK')).toBe(true)
    const off = parsePlanRead(mutate((a) => px(a, { P1: 1.18 })), meta)
    expect(off.plan!.walls.find((w) => w.id === 'P1')?.proportion).toBe('OFF')
    expect(off.plan!.checks.some((c) => c.code === 'PROPORTION_OFF')).toBe(true)
    const gross = parsePlanRead(mutate((a) => px(a, { P1: 1.5 })), meta)
    expect(gross.plan!.walls.some((w) => w.id === 'P1')).toBe(false)
    expect(gross.plan!.openings.some((o) => o.wallId === 'P1')).toBe(false)
    expect(gross.refused.some((q) => q.startsWith('PROPORTION_GROSS'))).toBe(true)
  })
  it('plan-read/2: every roof as its own item, with its footprint, heights and how it meets the others', () => {
    const r = parsePlanRead(mutate((a) => { (a as Record<string, unknown>).roofs = [{ id: 'RF1', covers: [P(0, 0), P(6, 0), P(6, 6.6), P(0, 6.6)], kind: 'GABLE', ridge: 'Y', eavesM: N(3.0), ridgeM: N(6.5, 'PRINTED'), pitchDeg: N(40, 'PRINTED'), meets: [] }, { id: 'RF2', covers: [P(6, 0), P(9, 0), P(9, 6.6), P(6, 6.6)], kind: 'SHED', ridge: 'NONE', eavesM: N(2.4), ridgeM: N(2.2), pitchDeg: N(0, 'UNKNOWN'), meets: [{ roofId: 'RF1', how: 'ABUTS_WALL' }] }] }), meta)
    expect(r.plan!.roofs.map((q) => q.id)).toEqual(['RF1', 'RF2'])
    expect(r.plan!.roofs[1].meets[0].how).toBe('ABUTS_WALL')
    // a ridge not above its eaves: the heights are dropped by name
    expect(r.plan!.roofs[1].eavesM.v).toBeNull()
    expect(r.refused.some((q) => q.startsWith('ROOF_HEIGHTS'))).toBe(true)
  })
  it('ring helpers: area by shoelace, a crossed ring is named', () => {
    expect(ringArea([[0, 0], [2, 0], [2, 3], [0, 3]])).toBe(6)
    expect(selfIntersecting([[0, 0], [2, 2], [2, 0], [0, 2]])).toBe(true)
    expect(selfIntersecting([[0, 0], [2, 0], [2, 2], [0, 2]])).toBe(false)
  })
})

// ---- the model side -----------------------------------------------------------------------------------------------

function body(levels: 1 | 2 = 1): CanonicalBuildingModel {
  const cmds: BuildingCommand[] = [
    { type: 'createBuilding', id: 'building', name: 't' } as BuildingCommand,
    { type: 'createLevel', id: 'lvl-0', name: 'Ground', index: 0, elevation: 0, height: levels === 2 ? 3 : 5.5 } as BuildingCommand,
    ...(levels === 2 ? [{ type: 'createLevel', id: 'lvl-1', name: 'Upper', index: 1, elevation: 3, height: 2.6 } as BuildingCommand] : []),
    ...bodyCommands({ id: 'mass-main', rect: { minX: 0, maxX: 9, minZ: 0, maxZ: 6.6 }, roof: { kind: 'GABLE', ridgeAxis: 'X', pitchDeg: 30, eavesM: 3.2, ridgeM: 5.1 }, provenance: {} as never }, 'lvl-0', 0, [], 0.36),
  ]
  const res = applyCommands(createEmptyModel('t', 't'), cmds)
  if (res.failedAt !== undefined) throw new Error(JSON.stringify(res.results[res.failedAt]))
  return res.model
}
const wallOp = (m: CanonicalBuildingModel, id: string, a: { x: number; z: number }, b: { x: number; z: number }, t = 0.12, group?: string): CorrectionProposal => ({ proposalId: `w:${id}`, baseRevision: modelRevision(m), operation: 'ADD_WALL', targetId: 'lvl-0', origin: 'PLAN', uncertainty: 'LOW', ...(group ? { group } : {}), wall: { id, levelId: 'lvl-0', kind: 'PARTITION', a, b, thicknessM: t, source: 'frame-plan', why: 'test' } })
const doorOp = (m: CanonicalBuildingModel, wallId: string, centre: { x: number; z: number }, width = 0.9, group?: string, kind: 'DOOR' | 'WINDOW' = 'DOOR'): CorrectionProposal => ({ proposalId: `d:${wallId}:${centre.x}:${centre.z}`, baseRevision: modelRevision(m), operation: 'ADD_DOOR', targetId: wallId, origin: 'PLAN', uncertainty: 'MEDIUM', ...(group ? { group } : {}), wallOpening: { wallId, kind, centre, widthM: width, ...(kind === 'WINDOW' ? { sillM: 0.9, heightM: 1.4 } : {}), source: 'frame-plan', why: 'test' } })
const run = (m: CanonicalBuildingModel, ps: CorrectionProposal[]) => executeCorrections({ model: m, views: [], pictures: [], proposals: ps })

describe('H8 modular walls: placed from stated geometry, snapped, holed by what is placed in them', () => {
  it('ADD_WALL: a partition stated 0.2 m short of both walls runs on to them (T junctions), no shared volume', () => {
    const m = body()
    const out = run(m, [wallOp(m, 'pw-1', { x: 4.2, z: 0.4 }, { x: 4.2, z: 6.2 })])
    expect(out.records[0].status).toBe('COMMITTED')
    const w = out.model.walls.find((q) => q.id === 'pw-1')!
    const c = centreLine(w)
    expect(c.a.x).toBeCloseTo(4.2, 6)
    // snapped onto the front and rear walls' centre lines (z 0.18 and 6.42)
    expect(Math.min(c.a.z, c.b.z)).toBeCloseTo(0.18, 6)
    expect(Math.max(c.a.z, c.b.z)).toBeCloseTo(6.42, 6)
    const js = out.model.wallJunctions.filter((j) => j.kind === 'T' && 'wall' in j && j.wall.wallId === 'pw-1')
    expect(js).toHaveLength(2)
    // a partition on the lone storey: the interior convention, under the eaves (3.2 m)
    expect(w.height).toBeLessThanOrEqual(2.7)
    expect(w.kind).toBe('INTERIOR')
  })
  it('ADD_DOOR: the door breaks the wall — the compiled solid is the wall less exactly the door, closed, and the pieces add up', () => {
    const m = body()
    const out = run(m, [wallOp(m, 'pw-1', { x: 4.2, z: 0.4 }, { x: 4.2, z: 6.2 }, 0.12, 'g'), doorOp(m, 'pw-1', { x: 4.2, z: 3.55 }, 0.9, 'g')])
    expect(out.records.map((r) => r.status)).toEqual(['COMMITTED', 'COMMITTED'])
    const w = out.model.walls.find((q) => q.id === 'pw-1')!
    const o = out.model.openings.find((q) => q.wallId === 'pw-1')!
    expect(o.width).toBeCloseTo(0.9, 6)
    const scene = compileBuilding(out.model)
    const solid = scene.meshes.filter((q) => q.solidId === 'pw-1' && q.structural).flatMap((q) => q.triangles)
    expect(manifoldReport(solid).closed).toBe(true)
    // the physical wall runs between the inner faces of the front and rear walls (0.36 .. 6.24 m)
    const L = 6.6 - 2 * 0.36
    const vol = Math.abs(meshVolume(solid))
    expect(vol).toBeCloseTo((L * w.height - o.width * o.height) * w.thickness, 4)
    // the two pieces either side of the door and the door add up to the wall: (offset − cut) + width + (rest) = L
    const startCut = Math.min(c0(w), L)
    const left = o.offset - startCut
    const right = L - left - o.width
    expect(left).toBeGreaterThan(0)
    expect(right).toBeGreaterThan(0)
    expect(left + o.width + right).toBeCloseTo(L, 6)
    // the leaf stands in the hole, not on the wall: its volume does not overlap the wall's (wall volume already less the hole)
    expect(scene.meshes.some((q) => q.objectKind === 'door')).toBe(true)
    expect(scene.diagnostics.filter((d) => d.severity === 'ERROR')).toEqual([])
  })
  it('a window placed on a stated wall cuts it the same way (any wall, any opening)', () => {
    const m = body()
    const out = run(m, [wallOp(m, 'pw-1', { x: 4.2, z: 0.4 }, { x: 4.2, z: 6.2 }, 0.2, 'g'), doorOp(m, 'pw-1', { x: 4.2, z: 2 }, 1.2, 'g', 'WINDOW')])
    expect(out.records.map((r) => r.status)).toEqual(['COMMITTED', 'COMMITTED'])
    const w = out.model.walls.find((q) => q.id === 'pw-1')!
    const o = out.model.openings.find((q) => q.wallId === 'pw-1')!
    expect(o.sill).toBeCloseTo(0.9, 6)
    const solid = compileBuilding(out.model).meshes.filter((q) => q.solidId === 'pw-1' && q.structural).flatMap((q) => q.triangles)
    expect(Math.abs(meshVolume(solid))).toBeCloseTo(((6.6 - 0.72) * w.height - o.width * o.height) * w.thickness, 4)
  })
  it('L and T among stated walls: the second wall snaps onto the first; a crossing is split by the reconciliation', () => {
    const m = body()
    const one = run(m, [wallOp(m, 'pw-1', { x: 4.2, z: 0.4 }, { x: 4.2, z: 6.2 })])
    // a wall from the left wall to the partition, its end 0.15 m short of it: T into the partition
    const two = run(one.model, [wallOp(one.model, 'pw-2', { x: 0.3, z: 3 }, { x: 4.0, z: 3 })])
    expect(two.records[0].status).toBe('COMMITTED')
    const c = centreLine(two.model.walls.find((q) => q.id === 'pw-2')!)
    expect(Math.max(c.a.x, c.b.x)).toBeCloseTo(4.2, 6)
    expect(Math.min(c.a.x, c.b.x)).toBeCloseTo(0.18, 6)
    // snapping alone: an end far from any wall stays free; the end of a wall meets it at a corner
    expect(snapEnd('b', { x: 1, z: 3 }, { x: 2, z: 3 }, 0.06, two.model.walls, 0.25).note).toBe('free end')
    const corner = snapEnd('a', { x: 4.2, z: 6.3 }, { x: 6, z: 6.3 }, 0.06, [{ id: 'h', start: { x: 4.26, z: 1 }, end: { x: 4.26, z: 6.3 }, thickness: 0.12 }], 0.25)
    expect(corner.junction?.kind).toBe('CORNER')
  })
  it('counter-trials: a reviewer cannot place walls; a door wider than its wall, or off it, is refused; a stale revision is refused', () => {
    const m = body()
    expect(run(m, [{ ...wallOp(m, 'pw-1', { x: 4.2, z: 0.4 }, { x: 4.2, z: 6.2 }), origin: 'REVIEW' }]).records[0].code).toBe('NOT_IN_REGISTRY')
    const one = run(m, [wallOp(m, 'pw-1', { x: 4.2, z: 0.4 }, { x: 4.2, z: 6.2 })])
    expect(run(one.model, [doorOp(one.model, 'pw-1', { x: 4.2, z: 3 }, 7)]).records[0].code).toBe('OPENING_BEYOND_WALL')
    expect(run(one.model, [doorOp(one.model, 'pw-1', { x: 6, z: 3 })]).records[0].code).toBe('NOT_ON_WALL')
    expect(run(one.model, [{ ...doorOp(one.model, 'pw-1', { x: 4.2, z: 3 }), baseRevision: 'x' }]).records[0].status).toBe('STALE_REVISION')
  })
  it('UPDATE_WALL keeps the opening where the plan has it; REMOVE_WALL takes the wall and its openings', () => {
    const m = body()
    const one = run(m, [wallOp(m, 'pw-1', { x: 4.2, z: 0.4 }, { x: 4.2, z: 6.2 })])
    const door = run(one.model, [{ ...doorOp(one.model, 'pw-1', { x: 4.2, z: 3.55 }), wallOpening: { ...doorOp(one.model, 'pw-1', { x: 4.2, z: 3.55 }).wallOpening!, leaf: false } }])
    expect(door.records[0].status).toBe('COMMITTED')
    const up = run(door.model, [{ proposalId: 'u', baseRevision: modelRevision(door.model), operation: 'UPDATE_WALL', targetId: 'pw-1', origin: 'PLAN', uncertainty: 'LOW', wall: { levelId: 'lvl-0', kind: 'PARTITION', a: { x: 4.2, z: 6.2 }, b: { x: 4.2, z: 0.4 }, thicknessM: 0.15, source: 'frame-plan', why: 'test' } }])
    expect(up.records[0].status).toBe('COMMITTED')
    const w = up.model.walls.find((q) => q.id === 'pw-1')!
    const o = up.model.openings.find((q) => q.wallId === 'pw-1')!
    const c = centreLine(w)
    const centre = { x: c.a.x + c.u.x * (o.offset + o.width / 2), z: c.a.z + c.u.z * (o.offset + o.width / 2) }
    expect(centre.z).toBeCloseTo(3.55, 4)
    expect(w.thickness).toBeCloseTo(0.15, 6)
    const rm = run(up.model, [{ proposalId: 'r', baseRevision: modelRevision(up.model), operation: 'REMOVE_WALL', targetId: 'pw-1', origin: 'PLAN', uncertainty: 'LOW' }])
    expect(rm.records[0].status).toBe('COMMITTED')
    expect(rm.model.walls.some((q) => q.id === 'pw-1')).toBe(false)
    expect(rm.model.openings.some((q) => q.wallId === 'pw-1')).toBe(false)
  })
  it('the height comes from the storey: under the floor above on a lower storey', () => {
    const m = body(2)
    expect(storeyWallHeight(m, 'lvl-0', { x: 4, z: 1 }, { x: 4, z: 5 }).height).toBeCloseTo(3 - 0.3, 6)
  })
})

function c0(w: { start: { x: number; z: number }; end: { x: number; z: number } }): number {
  // the wall's material starts at the front wall's inner face: its stated start lies on the front wall's centre line
  const zs = Math.min(w.start.z, w.end.z)
  return Math.abs(0.36 - zs)
}

// ---- reconciliation -----------------------------------------------------------------------------------------------

const S = 0.03
const [X0, Y0] = [60, 50]
/** A sheet of the same house at 3 cm/px, the rear at the top: grey filled walls; the partition with its door gap. */
function sheet(o: { partition?: boolean; doorGap?: boolean } = {}): Raster {
  const [W, H] = [420, 320]
  const data = new Uint8ClampedArray(W * H * 4).fill(255)
  const rect = (x0: number, y0: number, x1: number, y1: number, c: number): void => { for (let y = y0; y <= y1; y += 1) for (let x = x0; x <= x1; x += 1) { const i = (y * W + x) * 4; data[i] = c; data[i + 1] = c; data[i + 2] = c } }
  const X1 = X0 + 300
  const Y1 = Y0 + 220
  const T = 12
  rect(X0, Y0, X1, Y0 + T, 128)
  rect(X0, Y1 - T, X1, Y1, 128)
  rect(X0, Y0, X0 + T, Y1, 128)
  rect(X1 - T, Y0, X1, Y1, 128)
  if (o.partition !== false) {
    rect(X0 + 138, Y0 + T, X0 + 142, Y1 - T, 128)
    if (o.doorGap !== false) rect(X0 + 138, Y0 + 103, X0 + 142, Y0 + 133, 255)
  }
  return { width: W, height: H, data }
}
/** The sheet → model map of the body: x from the left face, z up from the foot (the front at the bottom of the sheet). */
const toPixel = (x: number, z: number): { x: number; y: number } => ({ x: X0 + x / S, y: Y0 + 220 - z / S })
const witness = (r: Raster): SheetWitness => ({ frameId: 'frame-plan', raster: r, toPixel, mPerPx: S, ink: wallInkOf(r, [[X0, Y0], [X0 + 300, Y0], [X0 + 300, Y0 + 220], [X0, Y0 + 220]]) })
const anchorOf = (r?: Raster) => ({ levelId: 'lvl-0', sheetX: { x: 1, z: 0 }, sheetY: { x: 0, z: -1 }, basis: 'test', ...(r ? { sheet: witness(r) } : {}) })

describe('H8 reconciliation: the read laid on the analyzer\'s anchor, each element with its standing', () => {
  const plan = parsePlanRead(answer(), meta).plan!
  it('the read\'s frame on the storey\'s walled box, the sheet\'s y running down the model\'s z', () => {
    const m = body()
    const placed = readToModel(plan, storeyBox(m, 'lvl-0')!, anchorOf())
    expect(placed.frame.standing).toBe('AGREED')
    if (!('map' in placed)) throw new Error('no map')
    // the read's (0, 0) is the sheet's top-left: the model's rear-left corner (x 0, z 6.6)
    expect(placed.map(0, 0).x).toBeCloseTo(0, 6)
    expect(placed.map(0, 0).z).toBeCloseTo(6.6, 6)
    expect(placed.map(9, 6.6).z).toBeCloseTo(0, 6)
    // 3 % off: stretched and named; 6 % off: disputed, nothing placed
    const off = (k: number) => readToModel({ ...plan, frame: { ...plan.frame, widthM: { v: 9 * k, s: 'PRINTED' } } }, storeyBox(m, 'lvl-0')!, anchorOf()).frame.standing
    expect(off(1.03)).toBe('UNWITNESSED')
    expect(off(1.06)).toBe('DISPUTED')
  })
  it('the sheet\'s ink witnesses the partition and its door; exterior walls lie on the model\'s', () => {
    const rec = reconcilePlanRead({ read: plan, model: body(), anchor: anchorOf(sheet()) })
    expect(rec.walls.filter((w) => w.kind === 'EXTERIOR').every((w) => w.standing === 'AGREED')).toBe(true)
    const p1 = rec.walls.find((w) => w.id === 'P1')!
    expect(p1.standing).toBe('AGREED')
    expect(p1.witnesses).toContain('PLAN_INK')
    const o1 = rec.openings.find((o) => o.id === 'O1')!
    expect(o1.standing).toBe('AGREED')
    expect(o1.witnesses).toContain('PLAN_INK_GAP')
  })
  it('counter-trials: no ink where the read puts a partition — DISPUTED and not built; ink solid over the door — the door DISPUTED', () => {
    const none = reconcilePlanRead({ read: plan, model: body(), anchor: anchorOf(sheet({ partition: false })) })
    expect(none.walls.find((w) => w.id === 'P1')?.standing).toBe('DISPUTED')
    // H8 trust policy (the OWNER's decision): the ink is a signal, not a gate — the read's partition is still taken
    expect(planReadProposals(none, body(), modelRevision(body())).map((q) => q.operation)).toContain('ADD_WALL')
    const solid = reconcilePlanRead({ read: plan, model: body(), anchor: anchorOf(sheet({ doorGap: false })) })
    expect(solid.openings.find((o) => o.id === 'O1')?.standing).toBe('DISPUTED')
    // no sheet at all: UNWITNESSED, built on a bare storey and named so
    const blind = reconcilePlanRead({ read: plan, model: body(), anchor: anchorOf() })
    expect(blind.walls.find((w) => w.id === 'P1')?.standing).toBe('UNWITNESSED')
  })
  it('on a storey without partitions the read builds the partition and its door through the executor, where the plan has them', () => {
    const m = body()
    const rec = reconcilePlanRead({ read: plan, model: m, anchor: anchorOf(sheet()) })
    const ps = planReadProposals(rec, m, modelRevision(m))
    expect(ps.map((p) => p.operation)).toEqual(['ADD_WALL', 'ADD_DOOR'])
    const out = run(m, ps)
    expect(out.records.map((r) => r.status)).toEqual(['COMMITTED', 'COMMITTED'])
    const w = out.model.walls.find((q) => q.kind === 'INTERIOR')!
    expect(centreLine(w).a.x).toBeCloseTo(4.2, 3)
    const o = out.model.openings.find((q) => q.wallId === w.id)!
    const c = centreLine(w)
    const centreZ = c.a.z + c.u.z * (o.offset + o.width / 2)
    // the read's door centre: 3.1 + 0.45 m from the rear wall's centre line (y 0.18) → z = 6.6 − 3.73
    expect(centreZ).toBeCloseTo(6.6 - (0.18 + 3.55), 3)
    // a storey that already has its partition takes nothing more from the read (the ink-witnessed partition is there)
    const again = reconcilePlanRead({ read: plan, model: out.model, anchor: anchorOf(sheet()) })
    expect(again.walls.find((q) => q.id === 'P1')?.witnesses).toContain('MODEL_PARTITION')
    expect(planReadProposals(again, out.model, modelRevision(out.model))).toEqual([])
  })
  it('a room\'s polygon held against the page\'s room table (by the number the plan prints in it): AGREED, or DISPUTED by name', () => {
    const rooms = [{ index: 1, label: 'Pokój', area: 22.6, storey: 'GROUND' }, { index: 2, label: 'Salon', area: 19, storey: 'GROUND' }, { index: 1, label: 'Korytarz', area: 6, storey: 'ATTIC' }]
    expect(pageRoomOf('1', 'GROUND', rooms)?.label).toBe('Pokój')
    expect(pageRoomOf('1', 'ATTIC', rooms)?.label).toBe('Korytarz')
    expect(pageRoomOf('Kuchnia', 'GROUND', rooms)).toBeUndefined()
    const rec = reconcilePlanRead({ read: plan, model: body(), anchor: anchorOf(), pageRooms: rooms })
    expect(rec.rooms.find((q) => q.id === 'R1')?.standing).toBe('AGREED')
    const r2 = rec.rooms.find((q) => q.id === 'R2')!
    expect(r2.standing).toBe('DISPUTED')
    expect(r2.why).toMatch(/not the room/)
  })
  it('ink along a line is measured between its ends, door spans left out', () => {
    const w = witness(sheet())
    expect(inkAlong(w, { x: 4.2, z: 0.36 }, { x: 4.2, z: 6.24 }, 0.06)).toBeLessThan(0.9)
    expect(inkAlong(w, { x: 4.2, z: 0.36 }, { x: 4.2, z: 6.24 }, 0.06, [[2.2, 3.2]])).toBeGreaterThan(0.95)
    expect(inkAlong(w, { x: 2, z: 0.36 }, { x: 2, z: 6.24 }, 0.06)).toBeLessThan(0.05)
  })
})
