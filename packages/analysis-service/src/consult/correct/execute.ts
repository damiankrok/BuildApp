/**
 * v3.54.16 — the one executor of supported corrections, on the model that stands.
 *
 *   validate (registry, revision, numbers) → bind (source picture → registration → host wall / level / roof) →
 *   source gate (the proposal against the ORIGINAL picture; the model's element as the other hypothesis) →
 *   apply on a copy (`@buildapp/commands`, or the appearance consumer for a finish) → dependents restated in the same
 *   transaction → compile → measure (the built element back in the source picture; every object outside the
 *   transaction's dependency set byte for byte the same) → commit, or roll back with the reason.
 *
 * Independent proposals are independent transactions: a good chimney stays when a window proposal beside it is
 * refused. Proposals that share a `group` are one transaction and stand or fall together. Nothing here re-runs the
 * analyzer: the model that stands is edited by the same commands the analyzer emits, so its ids, rooms, relations,
 * materials and every element the patch is not about are carried over unchanged — and that is measured, not assumed.
 *
 * v3.54.16 audit fixes (executor 1.1.0):
 *  - A2: an opening hypothesis is its full shape (a raked head's two ends) and its exact kind (WINDOW, DOOR,
 *    GLAZED_DOOR, GARAGE_DOOR). Place and size are judged by the polygon gate; a change of kind on the same shape by the
 *    separate fill measure; the built opening is measured by its head ends and its kind, not by its bounding box alone.
 *  - A3: a printed value witnesses a parameter only as a bound observation — its role matches the property, it is
 *    anchored to a source frame with a byte hash, it is on the picture the proposal names, and in a model of several
 *    bodies it names the same body as the proposal. A number that merely equals the proposed one is not a witness;
 *    two equal numbers on different bodies are ambiguous, never mutual confirmation.
 *
 * v3.54.17 R3 (executor 1.4.0):
 *  - an opening removed or re-cut takes its own relationships with it (an alignment with an opening round the corner);
 *  - a stack's depth without a second view is read on the parametric roofs too (a massing/LOCAL model has no roof
 *    planes: every stack stood mid-depth, one drawn behind the ridge in front of it); a stack whose plan footprint
 *    overlaps one standing is that stack seen again (DUPLICATE), whatever view it was read from;
 *  - the eaves overhang read on a gable view is capped at the reach that clears other bodies' roofs and walls (an
 *    annex's parapet) — named with both values, never built into them.
 */
import type { BuildStructure } from '../structure.js'
import { applyCommands } from '@buildapp/commands'
import type { BuildingCommand } from '@buildapp/commands'
import { FINISH_EDGE_PROPERTY, compileBuilding, geometryClosureAudit, roofGeometry } from '@buildapp/geometry'
import { MODULE_CATALOG, ROOF_ASSEMBLY_CATALOGUE, ROOF_ASSEMBLY_MIN_PITCH_DEG, ROOF_VALLEY_FLASHING, TERRACE_COVER_DEFAULT, bandBeamOf, layoutDormer, moduleProblems, physicalCore, resolveWallTopology, restateLegacyGable, roofPlaneTopAt, serializeModel, validateModel } from '@buildapp/model'
import { ROOF_FEATURE_BOUNDS } from '@buildapp/reconstruction'
import type { CanonicalBuildingModel, Module, Opening, Wall } from '@buildapp/model'
import { sha256Hex, stableJson } from '@buildapp/source-common'
import type { Raster } from '@buildapp/source-package'
import { applyAppearance, CLASS_MATERIAL, usableGeometryFingerprint } from '../../appearance/consumer.js'
import { APPEARANCE_OBSERVATION_SCHEMA, APPEARANCE_OBSERVATION_VERSION } from '../../appearance/contract.js'
import type { AppearanceObservation } from '../../appearance/contract.js'
import { CAPABILITIES, CORRECTION_REGISTRY_VERSION, isPatchOperation } from './registry.js'
import type { PatchFields, PatchOperation } from './registry.js'
import { compareFill, compareHypotheses, HYPOTHESIS_Z_MARGIN, iou, isRaked, supportOf, supportOfPolygon, SOURCE_GATE_VERSION, SUPPORT_Z_MIN } from './source-gate.js'
import type { Box, FillVerdict, HypothesisVerdict, Shape } from './source-gate.js'
import { resolveWitness, WITNESS_RESOLVER_VERSION } from './resolve.js'
import { clearPartitionsForFront } from './dormer-clearance.js'
import { bindBuildMassing, bindSetOutline, bindSetRoof, MAX_OVERHANG_M } from '../massing/ops.js'
import type { MassingObservations } from '../massing/ops.js'
import { bindBuildInterior } from './interior.js'
import { bindAddDoor, bindAddWall, bindRemoveWall, bindUpdateWall, isWallOperation } from './walls.js'
import type { WallOpeningStatement, WallStatement } from './walls.js'
import { bindSetRoofJoin } from './roof-join-op.js'
import type { InteriorObservation } from './interior.js'

export const CORRECTION_EXECUTOR_VERSION = '1.18.0' as const

export type Side = 'FRONT' | 'RIGHT' | 'REAR' | 'LEFT'
export const SIDES: readonly Side[] = ['FRONT', 'RIGHT', 'REAR', 'LEFT']
export type Projection = { mpp: number; mppV?: number; alongAtPx0: number; alongSign: 1 | -1; zeroRow: number }
/** A registration the binder may place through: the analyzer's own (facadeAlignment.views) or one a transaction assigned. */
export type BindView = {
  side: Side
  frameId: string
  projection: Projection
  /** Heights low on the walls (sills, heads) may be read through it. */
  heights: boolean
  /** v3.54.16: the vertical is anchored at the apex on the ridge datum — heights near the roof (a stack's top) are read even where low ones were refused. */
  roofAnchored?: boolean
  /** v3.54.17 R3: SKETCH — registered from the provider's sketch of that elevation (its wall ends against the plan's side, its
   *  ground row behind whatever stands in front of the house), accepted only when the model's eaves land on the sketch's. */
  origin: 'ANALYZER' | 'ASSIGNED' | 'SKETCH'
  alongErrorM: number
  heightErrorM: number
}
/** A source picture as the reviewer saw it: its frame, the downscale to that frame, the frame's raster. */
export type BindPicture = { n: number; frameId: string; projection: string; transform: { x0: number; y0: number; scale: number }; raster: Raster; sourceByteHash: string }
/** A printed value someone other than the proposer read (the analyzer's metric evidence or the independent metric read). */
export type PrintedWitness = {
  valueM: number
  unit: 'm' | 'deg'
  frameId: string
  by: 'ANALYZER' | 'METRIC_READ'
  literal?: string
  /** v3.54.16 audit A3: what the printed mark marks (FLOOR, EAVES, CEILING, RIDGE, CHIMNEY, ROOF_PITCH …); absent = unknown. */
  role?: string
  /** The body or element the mark belongs to, as the source names it (absent = not named). */
  host?: string
  /** The datum the level is measured from (the reader's reference: FINISHED_LEVEL, STRUCTURAL_LEVEL, TERRAIN, UNKNOWN). */
  datum?: string
  /** v3.54.17: where the mark is printed, in its frame's pixels (the text box): what puts it on a body. */
  box?: Box
  /** The source variant the mark was read on. */
  sourceByteHash?: string
  observationId?: string
}

export type CorrectionProposal = {
  proposalId: string
  baseRevision: string
  operation: string
  targetId: string
  defectId?: string
  group?: string
  patch?: PatchFields
  /** Coordinates already in this frame's pixels (a sketch read on the original elevation), instead of a numbered picture. */
  frameId?: string
  uncertainty?: 'LOW' | 'MEDIUM' | 'HIGH'
  justification?: string
  /** METRIC (v3.54.17 R3): made by the analyzer from the independent metric read's printed dimensions. */
  /** v3.54.19 ADD_PLAN_OPENING: a gap the plan draws in a wall (its span along the side, metres of the model) with the kind, sill and height one metric reading of that side's elevation gives for the same stretch. */
  planOpening?: { side: Side; a0: number; a1: number; kind: OpeningPatchKindExact; sillM: number; heightM: number; gapId: string; frameId: string; share: number }
  /** Stage H8 ADD_WALL / UPDATE_WALL: the wall stated by its centre line in the model's frame (`walls.ts`). */
  wall?: WallStatement
  /** Stage H8 ADD_DOOR: an opening stated by its centre in the plan, on a wall that stands (`walls.ts`). */
  wallOpening?: WallOpeningStatement
  /** PLAN (v3.54.19): made by the analyzer from the plan skeleton (BUILD_INTERIOR, ADD_PLAN_OPENING); H8: from the reconciled numeric plan read (the wall operations). */
  /** LOCAL (stage L1): made by the analyzer's own deterministic describer from the source pictures (`describe/local-describer.ts`). */
  origin: 'REVIEW' | 'SKETCH' | 'CONTROL' | 'METRIC' | 'PLAN' | 'STRUCTURE' | 'LOCAL'
}

export type PatchStatus = 'COMMITTED' | 'REJECTED_BY_SOURCE' | 'NEEDS_EVIDENCE' | 'UNSUPPORTED_OPERATION' | 'INVALID' | 'STALE_REVISION' | 'DUPLICATE' | 'HELD' | 'ROLLED_BACK' | 'GROUP_ROLLED_BACK' | 'DEFERRED_ROOF_FEATURE' | 'NO_EFFECT'

export type PatchRecord = {
  proposalId: string
  defectId?: string
  group?: string
  operation: string
  targetId: string
  origin: CorrectionProposal['origin']
  status: PatchStatus
  code?: string
  why: string
  txId?: string
  /** What the patch was bound to: the source frame and its pixels, the side, the host, the ids it creates or changes. */
  bound?: { frameId: string; side?: Side; box?: Box; hostId?: string; ids: string[]; /** v3.54.18: openings that gave way to this one, each with its own support z on the picture. */ displaced?: Record<string, number | null>; depth?: 'SECOND_VIEW' | 'ROOF_MEET_LINE' | 'DISPLAY_ASSUMPTION'; values?: Record<string, number> ; /** v3.54.19: the head of a door or gate cut to the top of its wall (it was drawn a little above the wall top the model has) */ headCut?: { fromM: number; toM: number; wallId: string }; /** v3.54.19: the opening cut back to the end of the wall that holds most of it */ endClip?: { fromM: [number, number]; toM: [number, number]; wallId: string } }
  source?: { frameId: string; sourceByteHash: string; crop?: Box }
  gate?: { winner: HypothesisVerdict['winner']; proposedZ: number | null; currentZ?: number | null; nullBoxes: number; /** 1.3.0: the band the z was read against (absent: JOINT). */ nullMode?: 'JOINT' | 'CLAIMS_ROBUST' | 'DISPLACED'; /** v3.54.18: the picture did not decide this element; it follows the adopted reading of its facade (never source-verified). */ adopted?: true; /** v3.54.18: the opening's span is the plan's and this reading's alike; only ASSUMED properties were replaced. */ crossWitness?: 'PLAN_SPAN'; why: string; /** 1.1.0: BOX, POLYGON (a raked head on either side) or FILL (a change of kind on the same shape). */ measure?: 'BOX' | 'POLYGON' | 'FILL' | 'REGION'; fill?: Pick<FillVerdict, 'observed' | 'features'> }
  measure?: { builtBox?: Box; iouWithProposal?: number; builtSupportZ?: number | null; headErrorPx?: number; builtKind?: string; sourceVerified: boolean | null; why: string }
  commands?: BuildingCommand[]
  /** v3.54.17: how a printed witness was bound to the target (its observation, the body both stand on, the datum). */
  witness?: WitnessResolution
  /** v3.54.17: the body/roof hypothesis a massing patch built (bodies, provenance, missing anchors, dependants). */
  massing?: Record<string, unknown>
}
export type WitnessResolution = { observationId?: string; frameId: string; bodyId?: string; alongM?: number; targetBodyIds?: string[]; datum: string; resolver: string; why: string }

export type TransactionRecord = { txId: string; patches: string[]; group?: string; decision: 'COMMITTED' | 'ROLLED_BACK' | 'REFUSED'; why: string; changed: string[]; allowed: string[]; collateral: string[]; closureBefore: number; closureAfter?: number; revisionBefore: string; revisionAfter?: string }

export type CorrectionOutcome = {
  registry: string
  executor: string
  gate: string
  baseRevision: string
  revision: string
  model: CanonicalBuildingModel
  records: PatchRecord[]
  transactions: TransactionRecord[]
  views: BindView[]
}

export const modelRevision = (m: CanonicalBuildingModel): string => sha256Hex(serializeModel(m)).slice(0, 12)

// ---------------------------------------------------------------------------------------------------------------
// geometry of sides, walls and pictures
// ---------------------------------------------------------------------------------------------------------------

const r6 = (v: number): number => Math.round(v * 1e6) / 1e6
const alongAxis = (s: Side): 'x' | 'z' => (s === 'FRONT' || s === 'REAR' ? 'x' : 'z')
/** The side's outward direction along the other axis (FRONT at the lowest z, as the analyzer's frames place it). */
const outward = (s: Side): 1 | -1 => (s === 'REAR' || s === 'RIGHT' ? 1 : -1)
export const sideOfFacade = (f: string): Side | undefined => (f === 'FRONT' ? 'FRONT' : f === 'REAR' ? 'REAR' : f === 'EAST' || f === 'RIGHT' ? 'RIGHT' : f === 'WEST' || f === 'LEFT' ? 'LEFT' : undefined)
const facadeOfSide = (s: Side): 'FRONT' | 'REAR' | 'EAST' | 'WEST' => (s === 'RIGHT' ? 'EAST' : s === 'LEFT' ? 'WEST' : s)

const wallLen = (w: Wall): number => Math.hypot(w.end.x - w.start.x, w.end.z - w.start.z)
const parallelTo = (w: Wall, s: Side): boolean => {
  const L = wallLen(w)
  if (L < 0.05) return false
  const d = alongAxis(s) === 'x' ? Math.abs(w.end.z - w.start.z) : Math.abs(w.end.x - w.start.x)
  return d / L < 0.05
}
const exteriorWalls = (m: CanonicalBuildingModel): Wall[] => m.walls.filter((w) => w.kind === 'EXTERIOR')
const centre = (m: CanonicalBuildingModel): { x: number; z: number } => {
  const ws = exteriorWalls(m)
  const xs = ws.flatMap((w) => [w.start.x, w.end.x])
  const zs = ws.flatMap((w) => [w.start.z, w.end.z])
  return { x: (Math.min(...xs) + Math.max(...xs)) / 2, z: (Math.min(...zs) + Math.max(...zs)) / 2 }
}
/** The side an exterior wall faces, from its orientation and where it stands against the building's middle. */
export function sideOfWall(m: CanonicalBuildingModel, w: Wall): Side | undefined {
  const c = centre(m)
  const mid = { x: (w.start.x + w.end.x) / 2, z: (w.start.z + w.end.z) / 2 }
  if (parallelTo(w, 'FRONT')) return mid.z < c.z ? 'FRONT' : 'REAR'
  if (parallelTo(w, 'LEFT')) return mid.x < c.x ? 'LEFT' : 'RIGHT'
  return undefined
}
/** The walled range of a side along its axis. */
export function sideRange(m: CanonicalBuildingModel, s: Side): { lo: number; hi: number } | undefined {
  const ws = exteriorWalls(m).filter((w) => sideOfWall(m, w) === s)
  if (ws.length === 0) return undefined
  const a = alongAxis(s)
  const vs = ws.flatMap((w) => [w.start[a], w.end[a]])
  return { lo: Math.min(...vs), hi: Math.max(...vs) }
}
/**
 * v3.60.0 (executor 1.13.0): the range, along a side's axis, of everything that stands in the house's OUTLINE as that
 * side's elevation draws it: the exterior walls of every side and the wall panels (the legs of a gable frame, a screen,
 * a return beside an entrance). An elevation draws the house's silhouette; `sideRange` is only the walls that face it.
 */
export function silhouetteRange(m: CanonicalBuildingModel, s: Side): { lo: number; hi: number } | undefined {
  const a = alongAxis(s)
  const vs = [...exteriorWalls(m).flatMap((w) => [w.start[a], w.end[a]]), ...m.wallPanels.flatMap((q) => [q.start[a], q.end[a]])]
  return vs.length === 0 ? undefined : { lo: Math.min(...vs), hi: Math.max(...vs) }
}
export const levelOf = (m: CanonicalBuildingModel, id: string): { elevation: number; height: number } => m.levels.find((l) => l.id === id) ?? { elevation: 0, height: 3 }

const pxOf = (p: Projection, along: number): number => (along - p.alongAtPx0) / (p.alongSign * p.mpp)
const alongOf = (p: Projection, px: number): number => p.alongAtPx0 + p.alongSign * p.mpp * px
const yOf = (p: Projection, py: number): number => (p.zeroRow - py) * (p.mppV ?? p.mpp)
const pyOf = (p: Projection, y: number): number => p.zeroRow - y / (p.mppV ?? p.mpp)
export const tolPxOf = (v: BindView): number => Math.max(2, Math.min(8, Math.ceil(Math.max(v.alongErrorM, 0.03) / v.projection.mpp)))

/** Where along its side an opening of the model is, and how high. */
export function openingSpan(m: CanonicalBuildingModel, o: Opening): { side: Side; a0: number; a1: number; y0: number; y1: number; wall: Wall } | undefined {
  const w = m.walls.find((x) => x.id === o.wallId)
  if (!w || w.kind !== 'EXTERIOR') return undefined
  const side = sideOfWall(m, w)
  if (!side) return undefined
  const L = wallLen(w)
  const ax = alongAxis(side)
  const at = (u: number): number => w.start[ax] + ((w.end[ax] - w.start[ax]) * u) / L
  const base = levelOf(m, w.levelId).elevation + w.baseOffset
  const p = [at(o.offset), at(o.offset + o.width)]
  if (facesAnotherBody(m, w, o)) return undefined
  return { side, a0: Math.min(...p), a1: Math.max(...p), y0: base + o.sill, y1: base + o.sill + o.height, wall: w }
}
/**
 * H6 (ADR-H6-7): an opening in the stretch of an exterior wall that another body of the same storey stands against (the
 * doorway between the main body and a wing, cut in the face they share) is not seen from outside: no elevation draws it,
 * so it is on no side. On the second house an elevation's reading of the wing's gable glazing was bound to such a
 * doorway in the party face (stage H5 moved the doorway out onto the gable; stage H6 run 2 left the glazing undecided).
 */
export function facesAnotherBody(m: CanonicalBuildingModel, w: Wall, o: Opening): boolean {
  const L = wallLen(w)
  if (!(L > 0)) return false
  const ux = (w.end.x - w.start.x) / L
  const uz = (w.end.z - w.start.z) / L
  const u = o.offset + o.width / 2
  // just outside the wall's face, at the opening's middle (outward normal: up × u)
  const x = w.start.x + ux * u + uz * 0.15
  const z = w.start.z + uz * u - ux * 0.15
  return m.wallRings.some((r) => {
    if (r.levelId !== w.levelId || r.wallIds.includes(w.id)) return false
    const poly = r.wallIds.map((id) => m.walls.find((q) => q.id === id)).filter((q): q is Wall => !!q && q.kind === 'EXTERIOR').map((q) => q.start)
    if (poly.length < 3) return false
    let c = false
    for (let i = 0, j = poly.length - 1; i < poly.length; j = i++) if (poly[i].z > z !== poly[j].z > z && x < ((poly[j].x - poly[i].x) * (z - poly[i].z)) / (poly[j].z - poly[i].z) + poly[i].x) c = !c
    return c
  })
}
const boxOfSpan = (v: BindView, s: { a0: number; a1: number; y0: number; y1: number }): Box => {
  const xs = [pxOf(v.projection, s.a0), pxOf(v.projection, s.a1)]
  return { x0: Math.min(...xs), x1: Math.max(...xs), y0: pyOf(v.projection, s.y1), y1: pyOf(v.projection, s.y0) }
}
/** v3.54.16: the model's EXTERIOR openings on one side, in metres along the side's axis and up (interior doors never). */
/**
 * v3.54.18 R2 — the gaps a LOCAL model traced on the PLAN, kept as evidence when its body is replaced. The place of an
 * opening along its wall is read from one drawing (the plan), the elevation reading draws it on another: where the two
 * give the same span, they are two drawings agreeing — whichever body stands. Only gaps whose place came from the plan
 * are taken; the assumed sill and height of such an opening are no evidence and are not carried.
 */
export type PlanGap = { id: string; side: Side; a0: number; a1: number; storeyLo: number; storeyHi: number }
export function planGapsOf(m: CanonicalBuildingModel): PlanGap[] {
  const out: PlanGap[] = []
  const fromPlan = (v: string | undefined): boolean => v === 'SOURCE_DERIVED' || v === 'SOURCE_EXACT'
  for (const o of m.openings) {
    const ev = (o as { evidence?: { properties?: Record<string, string> } }).evidence?.properties
    if (!ev || !fromPlan(ev.offset) || !fromPlan(ev.width)) continue
    const sp = openingSpan(m, o)
    if (!sp || sp.wall.kind !== 'EXTERIOR') continue
    const level = m.levels.find((l) => l.id === sp.wall.levelId)
    if (!level) continue
    out.push({ id: o.id, side: sp.side, a0: r6(sp.a0), a1: r6(sp.a1), storeyLo: level.elevation, storeyHi: level.elevation + level.height })
  }
  return out
}

export function sideOpeningSpans(m: CanonicalBuildingModel, side: Side): Array<{ id: string; a0: number; a1: number; b0: number; b1: number }> {
  return m.openings.flatMap((o) => {
    const s = openingSpan(m, o)
    return s && s.side === side ? [{ id: o.id, a0: s.a0, a1: s.a1, b0: s.y0, b1: s.y1 }] : []
  })
}
/** The model's openings drawn on one view, as boxes in its frame pixels. */
export function openingBoxes(m: CanonicalBuildingModel, v: BindView): Array<{ id: string; box: Box }> {
  return m.openings.flatMap((o) => {
    const s = openingSpan(m, o)
    return s && s.side === v.side ? [{ id: o.id, box: boxOfSpan(v, s) }] : []
  })
}
/** v3.54.18: the share of the longer span an update must share with the model's plan-traced opening to be the same opening. */
export const PLAN_SPAN_AGREE = 0.7
/** v3.54.19: a door's or gate's head may be cut to its wall's top when it overshoots by at most this share of its own height. */
export const HEAD_CUT_MAX_SHARE = 0.25
/** v3.54.19: an opening running past the end of a wall is kept in that wall when at least this share of its width lies in it. */
export const END_CLIP_MIN_SHARE = 0.85
/** H5 (ADR-H5-2): the share of an absorbed opening's own area that must lie within the new shape (tolerance included). */
export const ABSORB_MIN_INSIDE_SHARE = 0.6
/** H5 (ADR-H5-4): how far (m) an elevation sketch's ends may stand from a plan-placed opening's and still be read as the same opening placed by the plan. */
export const PLAN_ALONG_KEEP_M = 0.4
/** H5 (ADR-H5-4): the provenance of an offset or a width that the plan (its gap or its print) gave. */
export const PLAN_PLACED_STATUSES: readonly string[] = ['SOURCE_EXACT', 'SOURCE_CORROBORATED', 'SOURCE_DERIVED']
export type OpeningPatchKindExact = 'WINDOW' | 'DOOR' | 'GLAZED_DOOR' | 'GARAGE_DOOR'
/** A2: the exact kind of a model opening, from its fill (a glazed leaf, a garage door), never WINDOW / not-WINDOW. */
export function kindOfOpening(m: CanonicalBuildingModel, id: string): OpeningPatchKindExact | undefined {
  if (m.windows.some((w) => w.openingId === id)) return 'WINDOW'
  const d = m.doors.find((x) => x.openingId === id)
  if (!d) return undefined
  const panels = (d as { assembly?: { panels: Array<{ kind: string; glazing?: string }> } }).assembly?.panels ?? []
  if ((d as { usage?: string }).usage === 'GARAGE' || (panels.length > 0 && panels.every((p) => p.kind === 'PANEL'))) return 'GARAGE_DOOR'
  if (panels.some((p) => p.kind === 'LEAF' && p.glazing === 'FULL')) return 'GLAZED_DOOR'
  return 'DOOR'
}
/** A2: a model opening on one view as its shape: its box and, for a raked head, the head's two ends in the frame. */
export function shapeOfOpening(m: CanonicalBuildingModel, o: Opening, v: BindView): Shape | undefined {
  const s = openingSpan(m, o)
  if (!s || s.side !== v.side) return undefined
  const box = boxOfSpan(v, s)
  if (o.head?.kind !== 'RAKED') return box
  const ax = alongAxis(s.side)
  const L = wallLen(s.wall)
  const nearAlong = s.wall.start[ax] + ((s.wall.end[ax] - s.wall.start[ax]) * o.offset) / L
  const base = levelOf(m, s.wall.levelId).elevation + s.wall.baseOffset
  const yNear = pyOf(v.projection, base + o.sill + o.height)
  const yFar = pyOf(v.projection, base + o.sill + o.head.heightFar)
  const nearIsLeft = Math.abs(pxOf(v.projection, nearAlong) - box.x0) <= Math.abs(pxOf(v.projection, nearAlong) - box.x1)
  const headLeftY = nearIsLeft ? yNear : yFar
  const headRightY = nearIsLeft ? yFar : yNear
  return { ...box, y0: Math.min(headLeftY, headRightY), headLeftY, headRightY }
}
/** Two opening shapes are the same geometry: one box (overlap ≥ 0.9) and, when raked, the same head ends within tol. */
const sameShape = (a: Shape, b: Shape): boolean => {
  if (iou(a, b) < 0.9 || isRaked(a) !== isRaked(b)) return false
  if (!isRaked(a)) return true
  const tol = Math.max(2, 0.04 * (a.y1 - a.y0))
  return Math.abs((a.headLeftY as number) - (b.headLeftY as number)) <= tol && Math.abs((a.headRightY as number) - (b.headRightY as number)) <= tol
}
const headError = (a: Shape, b: Shape): number => (isRaked(a) && isRaked(b) ? Math.max(Math.abs((a.headLeftY as number) - (b.headLeftY as number)), Math.abs((a.headRightY as number) - (b.headRightY as number))) : isRaked(a) || isRaked(b) ? Infinity : Math.max(Math.abs(a.y0 - b.y0), 0))

/** The side's wall area in the view's pixels: its walled range across, ground floor to the lowest wall top up. */
export const facadePx = (m: CanonicalBuildingModel, v: BindView): { x0: number; x1: number; y0?: number; y1?: number } => {
  const r = sideRange(m, v.side)
  if (!r) return { x0: 0, x1: 0 }
  const xs = [pxOf(v.projection, r.lo), pxOf(v.projection, r.hi)]
  const ws = exteriorWalls(m).filter((w) => sideOfWall(m, w) === v.side)
  const floor = Math.min(...ws.map((w) => levelOf(m, w.levelId).elevation + w.baseOffset))
  const top = Math.min(...ws.map((w) => levelOf(m, w.levelId).elevation + w.baseOffset + w.height))
  return { x0: Math.min(...xs), x1: Math.max(...xs), ...(v.heights && Number.isFinite(floor) && Number.isFinite(top) ? { y0: pyOf(v.projection, top), y1: pyOf(v.projection, floor) } : {}) }
}

// ---------------------------------------------------------------------------------------------------------------
// objects and their digests: what a transaction changed
// ---------------------------------------------------------------------------------------------------------------

export function objectDigests(m: CanonicalBuildingModel): Map<string, string> {
  const out = new Map<string, string>()
  for (const [k, v] of Object.entries(m as unknown as Record<string, unknown>)) {
    if (Array.isArray(v)) for (const o of v as Array<{ id?: string }>) out.set(`${k}:${o.id ?? stableJson(o, 0).slice(0, 40)}`, sha256Hex(stableJson(o, 0)))
    else out.set(k, sha256Hex(stableJson(v ?? null, 0)))
  }
  return out
}
const changedKeys = (a: Map<string, string>, b: Map<string, string>): string[] => [...new Set([...a.keys(), ...b.keys()])].filter((k) => a.get(k) !== b.get(k)).sort()

// ---------------------------------------------------------------------------------------------------------------
// binding: one proposal → commands (or an appearance observation), the ids it may change, what to measure
// ---------------------------------------------------------------------------------------------------------------

export type Expect =
  | { kind: 'OPENING'; id: string; view: BindView; box: Box; shape: Shape; levelId: string; openingKind: OpeningPatchKindExact; fillChangeFrom?: OpeningPatchKindExact; adopted?: true }
  | { kind: 'REMOVED'; id: string; adopted?: true }
  | { kind: 'CHIMNEY'; id: string; view: BindView; box: Box }
  | { kind: 'FINISH'; hosts: string[] }
  | { kind: 'PARAM'; targetId: string; property: string; value: number }
  | { kind: 'VIEW'; view: BindView }
  /** v3.54.17: the body and roof operations measure their own effect on the compiled candidate (massing/ops.ts). */
  | { kind: 'CUSTOM'; measure: (working: CanonicalBuildingModel, before: CanonicalBuildingModel, pictures: readonly BindPicture[]) => { failure?: string; measure: NonNullable<PatchRecord['measure']> } }

export type Bound = { commands: BuildingCommand[]; appearance?: { obs: AppearanceObservation; projection: Projection }; allowed: string[]; expect: Expect; record: Pick<PatchRecord, 'bound' | 'source' | 'gate' | 'witness' | 'massing'>; /** v3.54.17: registrations the patch made (by the plan), kept with it. */ views?: BindView[]; /** v3.54.17: one edit of several objects at once (a moved ring), validated as a whole after the commands. */ transform?: (m: CanonicalBuildingModel) => CanonicalBuildingModel; /** v3.58.0 SET_FINISH: the elements an edge of the finish follows (ALIGN constraints on the regions it makes). */ alignTo?: string[] }
export type Refusal = { status: PatchStatus; code: string; why: string; record?: Pick<PatchRecord, 'bound' | 'source' | 'gate' | 'massing'> }

/** v3.54.17 R3: a registered plan sheet (pixels → world metres), for a printed dimension's line. */
export type BindPlan = { frameId: string; toWorld: (px: number, py: number) => { x: number; z: number } }
/** v3.54.17 R3: facts the publisher's page states in words (not printed on a drawing): the roof's pitch. */
export type PageFacts = { roofPitchDeg?: number; /** v3.54.19: the building's height the page states (ground to ridge, metres) */ buildingHeightM?: number; /** v3.54.20: the agreed structure the body builder takes (structure.ts) */ structure?: BuildStructure }
export type Ctx = { model: CanonicalBuildingModel; views: BindView[]; pictures: readonly BindPicture[]; witnesses: readonly PrintedWitness[]; planGaps?: readonly PlanGap[]; massing?: MassingObservations; /** v3.54.19: the plan skeleton in the model's frame (BUILD_INTERIOR). */ interior?: InteriorObservation; plans?: readonly BindPlan[]; facts?: PageFacts; claims?: FacadeClaims; adopted?: ReadonlySet<string> }
/** v3.54.18 (gate 1.3.0): per source frame, every opening box the reading of that picture draws (frame pixels) — the places it does NOT call plain wall. */
export type FacadeClaims = ReadonlyMap<string, readonly Box[]>

const short = (s: string): string => sha256Hex(s).slice(0, 6)
/**
 * v3.54.19: the id of an element a proposal creates follows the proposal's OWN name, without the suffix a re-application
 * adds to it (`@<revision>` when the committed proposals are laid on a rebuilt base, `@p2` on a later pass). The same
 * source observation then builds the same element id on every base: a fate recorded at the first application still names
 * the element of the delivered model (until now it named an id the rebuild had replaced), and a reviewer's reference to
 * an element survives a rebuild. Where that id is already taken in the model, the full name is hashed as before.
 */
const stableShort = (proposalId: string, taken: (id: string) => boolean, prefix: string): string => {
  const base = short(proposalId.replace(/(@[A-Za-z0-9]+)+$/, ''))
  return taken(`${prefix}${base}`) ? short(proposalId) : base
}

export function pictureOf(ctx: Ctx, p: CorrectionProposal, n: number | undefined): BindPicture | undefined {
  if (p.frameId) return ctx.pictures.find((x) => x.frameId === p.frameId)
  return n === undefined ? undefined : ctx.pictures.find((x) => x.n === n)
}
const toFrame = (pic: BindPicture, p: CorrectionProposal, b: Box): Box => (p.frameId ? b : { x0: pic.transform.x0 + b.x0 / pic.transform.scale, y0: pic.transform.y0 + b.y0 / pic.transform.scale, x1: pic.transform.x0 + b.x1 / pic.transform.scale, y1: pic.transform.y0 + b.y1 / pic.transform.scale })
export const toFrameY = (pic: BindPicture, p: CorrectionProposal, y: number): number => (p.frameId ? y : pic.transform.y0 + y / pic.transform.scale)
export const toFrameX = (pic: BindPicture, p: CorrectionProposal, x: number): number => (p.frameId ? x : pic.transform.x0 + x / pic.transform.scale)
const finiteBox = (b: Box | undefined): b is Box => !!b && [b.x0, b.y0, b.x1, b.y1].every((v) => typeof v === 'number' && Number.isFinite(v)) && b.x1 > b.x0 && b.y1 > b.y0
const inPicture = (pic: BindPicture, b: Box): boolean => b.x0 >= -2 && b.y0 >= -2 && b.x1 <= pic.raster.width + 2 && b.y1 <= pic.raster.height + 2

export function viewOf(ctx: Ctx, pic: BindPicture): BindView | undefined {
  // a transaction's own registration first; then the analyzer's when its vertical passed the analyzer's own check; then
  // the sketch's (checked by the eaves); the analyzer's without heights last (it failed its own vertical check)
  return preferredView(ctx.views, pic.frameId)
}
/** v3.54.17 R3: the registration a frame is placed through, by rank (optionally on one side only). */
export function preferredView(views: readonly BindView[], frameId: string, side?: Side): BindView | undefined {
  const of = views.filter((v) => v.frameId === frameId && (!side || v.side === side))
  return of.find((v) => v.origin === 'ASSIGNED') ?? of.find((v) => v.origin === 'ANALYZER' && v.heights) ?? of.find((v) => v.origin === 'SKETCH') ?? of[0]
}

/** A source elevation picture and the registration that places it, or why the proposal cannot be placed through it. */
function elevationOf(ctx: Ctx, p: CorrectionProposal, n: number | undefined, need: 'HEIGHTS' | 'ROOF' | 'ALONG'): { pic: BindPicture; view: BindView } | Refusal {
  const pic = pictureOf(ctx, p, n)
  if (!pic) return { status: 'INVALID', code: 'NOT_A_SOURCE_PICTURE', why: `picture ${String(n ?? p.frameId)} is not one of the source pictures shown: a correction is placed from a source elevation, never from the model's own views` }
  if (pic.projection !== 'ORTHOGRAPHIC_ELEVATION') return { status: 'INVALID', code: 'NOT_ORTHOGRAPHIC', why: `picture ${pic.n} is not an orthographic elevation (${pic.projection}): its pixels are not a facade's metres` }
  const view = viewOf(ctx, pic)
  if (!view) return { status: 'NEEDS_EVIDENCE', code: 'VIEW_NOT_REGISTERED', why: `the analyzer did not register picture ${pic.n} (${pic.frameId}) to a side; an ASSIGN_VIEW in the same group can register it` }
  if (need === 'HEIGHTS' && !view.heights) return { status: 'NEEDS_EVIDENCE', code: 'VIEW_WITHOUT_HEIGHTS', why: `picture ${pic.n} is registered without heights low on the ${view.side.toLowerCase()} side's walls (its ground misses the terrain datum): a sill and a head cannot be read from it` }
  if (need === 'ROOF' && !view.heights && !view.roofAnchored) return { status: 'NEEDS_EVIDENCE', code: 'VIEW_WITHOUT_HEIGHTS', why: `picture ${pic.n} has no height datum on the ${view.side.toLowerCase()} side (neither the ground nor the ridge): a stack's top cannot be read from it` }
  return { pic, view }
}

/** The exterior wall on `side` that the along range and height range fall on: the outermost one that holds them. */
/**
 * v3.54.19 R2: the top of a wall where an opening can still be cut. A wall that follows a pitched roof carries the
 * ridge's height as its own; on the roof's eaves side it really ends at the roof's underside (the eaves line less the
 * roof's slab along the vertical). Every other wall ends at its own height.
 */
export function cuttableTopM(m: CanonicalBuildingModel, w: Wall, /** v3.54.21: the stretch of the wall the opening takes, along the wall's own axis in plan (metres) */ a0?: number, a1?: number): number {
  const nominal = levelOf(m, w.levelId).elevation + w.baseOffset + w.height
  if (w.topProfile?.kind === 'FOLLOW_ROOF_PLANES') {
    // v3.54.21: a wall under the planes of a roof system ends at the underside of the planes over it — read over the
    // opening's own stretch (a wall under a cross gable is higher there than along its eaves), inside its thickness
    const ids = new Set(w.topProfile.planeIds)
    const planes = m.roofPlanes.filter((q) => ids.has(q.id))
    const alongX = Math.abs(w.end.x - w.start.x) >= Math.abs(w.end.z - w.start.z)
    const [lo, hi] = alongX ? [Math.min(w.start.x, w.end.x), Math.max(w.start.x, w.end.x)] : [Math.min(w.start.z, w.end.z), Math.max(w.start.z, w.end.z)]
    const [s0, s1] = [Math.max(lo, a0 ?? lo), Math.min(hi, a1 ?? hi)]
    const len = Math.hypot(w.end.x - w.start.x, w.end.z - w.start.z)
    if (planes.length === 0 || !(len > 0) || !(s1 > s0)) return nominal
    const n = { x: -(w.end.z - w.start.z) / len, z: (w.end.x - w.start.x) / len }
    let low = Infinity
    for (let k = 0; k <= 16; k += 1) {
      const at = s0 + ((s1 - s0) * k) / 16
      // the compiler cuts an opening only where its head clears the top at BOTH faces: sampled at the outer face (the ring's
      // line, a hair inside) and at the inner one, on either side of the line (one side lies outside every plane) — the
      // middle of the wall overstated the top of an eaves wall by half its thickness × the pitch
      for (const [sign, c] of [[1, 1e-4], [1, w.thickness - 1e-4], [-1, 1e-4], [-1, w.thickness - 1e-4]] as const) {
        const q = alongX ? { x: at, z: w.start.z + sign * n.z * c } : { x: w.start.x + sign * n.x * c, z: at }
        for (const pl of planes) {
          let inside = false
          for (let i = 0, j = pl.boundary.length - 1; i < pl.boundary.length; j = i, i += 1) { const [u, v] = [pl.boundary[i], pl.boundary[j]]; if (u.z > q.z !== v.z > q.z && q.x < ((v.x - u.x) * (q.z - u.z)) / (v.z - u.z) + u.x) inside = !inside }
          if (!inside) continue
          const top = pl.datum.y - Math.tan((pl.pitchDeg * Math.PI) / 180) * ((q.x - pl.datum.x) * pl.downslope.x + (q.z - pl.datum.z) * pl.downslope.z)
          low = Math.min(low, top - pl.thickness / Math.cos((pl.pitchDeg * Math.PI) / 180))
        }
      }
    }
    return Number.isFinite(low) ? Math.min(nominal, low) : nominal
  }
  if (w.topProfile?.kind !== 'FOLLOW_ROOF') return nominal
  const roofId = w.topProfile.roofId
  const roof = m.roofs.find((r) => r.id === roofId)
  if (!roof || !(roof.pitchDeg > 0) || roof.kind !== 'GABLE') return nominal
  const alongX = Math.abs(w.end.x - w.start.x) >= Math.abs(w.end.z - w.start.z)
  if ((roof.ridgeAxis === 'X') !== alongX) return nominal
  return Math.min(nominal, levelOf(m, roof.levelId).elevation + roof.eaveOffset - (roof.thickness ?? 0) / Math.cos((roof.pitchDeg * Math.PI) / 180))
}

/**
 * H6 (ADR-H6-6): a finish zone laid over a wall face replaces the regions it covers there — except a SMALLER region of
 * another finish lying wholly inside it, which stays (the paint rule of the finish consumer: larger first, a smaller one
 * inside wins). Stage H5's second look stated a timber strip between two gable windows (kept); the third stated the
 * whole gable as dark render, and its zone wiped the strip it did not mention. A region the new zones only partly cover,
 * or one of the same finish, is replaced as before.
 */
export function keepSmallerInside(before: CanonicalBuildingModel, after: CanonicalBuildingModel): CanonicalBuildingModel {
  const ids = new Set(after.surfaceRegions.map((r) => r.id))
  const added = after.surfaceRegions.filter((r) => !before.surfaceRegions.some((q) => q.id === r.id))
  const area = (r: (typeof added)[number]): number => (r.rect.a1 - r.rect.a0) * (r.rect.b1 - r.rect.b0)
  const kept = before.surfaceRegions.filter((r) => !ids.has(r.id) && added.some((n) => n.hostId === r.hostId && n.face === r.face && n.materialId !== r.materialId && area(r) < area(n) && r.rect.a0 >= n.rect.a0 - 0.05 && r.rect.a1 <= n.rect.a1 + 0.05 && r.rect.b0 >= n.rect.b0 - 0.05 && r.rect.b1 <= n.rect.b1 + 0.05))
  if (kept.length === 0) return after
  return { ...after, surfaceRegions: [...after.surfaceRegions, ...kept].sort((x, y) => (x.id < y.id ? -1 : 1)) }
}

/** H6 (ADR-H6-3): how far (m) an opening may run past a joint of two collinear walls and be shifted back whole into the wall holding most of it. */
export const JUNCTION_SHIFT_MAX_M = 0.25
/**
 * H6 (ADR-H6-3): an opening whose interval straddles the JOINT of two exterior walls of one side that stand on one line
 * (same face line, end to end — the place where the analyzer split one straight wall between two bodies, not a corner of
 * the source) is shifted back whole into the wall that holds most of it, when it runs past the joint by at most
 * JUNCTION_SHIFT_MAX_M and that wall holds its whole width. Its width is the source's; only where it stands moves, by
 * less than the plan-keep rule allows (PLAN_ALONG_KEEP_M), and it keeps out of the wall's junction zones (an interior wall
 * meeting the joint consumes its end). A corner (no collinear wall beyond the end) is never such a joint.
 */
export function collinearJunctionShift(m: CanonicalBuildingModel, side: Side, a0: number, a1: number, y0: number): { toM: [number, number]; wallId: string } | undefined {
  const ax = alongAxis(side)
  const perp = ax === 'x' ? 'z' : 'x'
  const onSide = exteriorWalls(m).filter((w) => {
    if (sideOfWall(m, w) !== side || Math.abs(w.start[perp] - w.end[perp]) > 1e-6) return false
    const base = levelOf(m, w.levelId).elevation + w.baseOffset
    return y0 >= base - 0.05 && y0 < base + w.height - 0.1
  })
  const span = (w: Wall): [number, number] => [Math.min(w.start[ax], w.end[ax]), Math.max(w.start[ax], w.end[ax])]
  const topology = resolveWallTopology(m)
  for (const w of onSide) {
    const [lo, hi] = span(w)
    for (const v of onSide) {
      if (v === w || Math.abs(v.start[perp] - w.start[perp]) > 0.01 || Math.abs(v.thickness - w.thickness) > 0.02) continue
      const [vlo, vhi] = span(v)
      // the joint: w ends where v begins (either way round), and the opening straddles it
      const joint = Math.abs(hi - vlo) <= 0.03 ? hi : Math.abs(lo - vhi) <= 0.03 ? lo : undefined
      if (joint === undefined || !(a0 < joint - 0.02 && a1 > joint + 0.02)) continue
      const inW = Math.min(a1, hi) - Math.max(a0, lo)
      const inV = Math.min(a1, vhi) - Math.max(a0, vlo)
      if (inW < inV) continue
      const width = a1 - a0
      const over = joint === hi ? a1 - hi : lo - a0
      // the wall's material left free by its junctions (an interior wall meeting it at the joint consumes its end)
      const ext = topology.extents.get(w.id)
      const core = ext ? physicalCore(ext) : { a0: 0, a1: Math.hypot(w.end.x - w.start.x, w.end.z - w.start.z) }
      const dir = w.end[ax] >= w.start[ax] ? 1 : -1
      const ends = [w.start[ax] + dir * core.a0, w.start[ax] + dir * core.a1]
      const cLo = Math.min(...ends) + 0.02
      const cHi = Math.max(...ends) - 0.02
      if (over > JUNCTION_SHIFT_MAX_M || width > cHi - cLo) continue
      const to: [number, number] = joint === hi ? [r6(cHi - width), r6(cHi)] : [r6(cLo), r6(cLo + width)]
      // never moved further than the plan-keep rule would hold an opening to its place
      if (Math.abs(to[0] - a0) > PLAN_ALONG_KEEP_M) continue
      return { toM: to, wallId: w.id }
    }
  }
  return undefined
}

function hostWall(m: CanonicalBuildingModel, side: Side, a0: number, a1: number, y0: number, y1: number): Wall | undefined {
  const ax = alongAxis(side)
  const perp = ax === 'x' ? 'z' : 'x'
  const fits = exteriorWalls(m).filter((w) => {
    if (sideOfWall(m, w) !== side) return false
    const lo = Math.min(w.start[ax], w.end[ax])
    const hi = Math.max(w.start[ax], w.end[ax])
    if (a0 < lo - 0.02 || a1 > hi + 0.02) return false
    const base = levelOf(m, w.levelId).elevation + w.baseOffset
    return y0 >= base - 0.05 && y0 < base + w.height - 0.1 && y1 <= base + w.height + 0.05
  })
  fits.sort((p, q) => outward(side) * ((q.start[perp] + q.end[perp]) / 2 - (p.start[perp] + p.end[perp]) / 2))
  return fits[0]
}

function fillCommands(m: CanonicalBuildingModel, id: string, kind: 'WINDOW' | 'DOOR' | 'GLAZED_DOOR' | 'GARAGE_DOOR', fillId: string, hostT: number): BuildingCommand[] {
  // v3.54.18: where the model holds no unit to copy from (the first opening of a body built without LOCAL), the fill takes
  // the palette's material of its kind when the model defines it — glass in a window, a leaf in a door
  const has = (mid: string): string | undefined => (m.materials.some((x) => x.id === mid) ? mid : undefined)
  if (kind === 'WINDOW') {
    const like = m.windows.find((w) => w.frameDepth <= hostT) ?? m.windows[0]
    const mat = like?.materialId ?? has('mat-glass')
    return [{ type: 'placeWindow', id: fillId, openingId: id, ...(like ? { frameWidth: like.frameWidth, frameDepth: Math.min(like.frameDepth, hostT * 0.9), frameInset: Math.min(like.frameInset, Math.max(0, hostT - like.frameDepth)), glassThickness: like.glassThickness } : {}), ...(mat ? { materialId: mat } : {}) } as BuildingCommand]
  }
  const like = m.doors.find((d) => d.frameDepth <= hostT) ?? m.doors[0]
  const frame = like ? { frameWidth: like.frameWidth, frameDepth: Math.min(like.frameDepth, hostT * 0.9), frameInset: Math.min(like.frameInset, Math.max(0, hostT - like.frameDepth)), leafThickness: like.leafThickness } : {}
  const glass = m.windows.find((w) => w.materialId)?.materialId ?? has('mat-glass')
  const solid = m.doors.find((d) => d.materialId && d.materialId !== glass && (d as { usage?: string }).usage !== 'GARAGE')?.materialId ?? has('mat-timber')
  const gate = m.doors.find((d) => (d as { usage?: string }).usage === 'GARAGE' && d.materialId)?.materialId ?? has('mat-gate') ?? like?.materialId
  if (kind === 'GARAGE_DOOR') return [{ type: 'placeDoor', id: fillId, openingId: id, ...frame, assembly: { panels: [{ kind: 'PANEL', fraction: 1 }], mullionWidth: 0.04 }, usage: 'GARAGE', ...(gate ? { materialId: gate } : {}) } as BuildingCommand]
  if (kind === 'GLAZED_DOOR') return [{ type: 'placeDoor', id: fillId, openingId: id, ...frame, assembly: { panels: [{ kind: 'LEAF', fraction: 1, hinge: 'LEFT', glazing: 'FULL' }], mullionWidth: 0.04 }, ...(glass ? { materialId: glass } : like?.materialId ? { materialId: like.materialId } : {}) } as BuildingCommand]
  return [{ type: 'placeDoor', id: fillId, openingId: id, ...frame, ...(solid ? { materialId: solid } : like?.materialId ? { materialId: like.materialId } : {}) } as BuildingCommand]
}

function bindOpening(ctx: Ctx, p: CorrectionProposal): Bound | Refusal {
  const m = ctx.model
  const f = p.patch ?? {}
  const existing = p.operation === 'ADD_OPENING' ? undefined : m.openings.find((o) => o.id === p.targetId)
  if (p.operation !== 'ADD_OPENING' && !existing) return { status: 'INVALID', code: 'UNKNOWN_TARGET', why: `${p.targetId} is not an opening of revision ${modelRevision(m)}` }
  const ofExisting = existing ? openingSpan(m, existing) : undefined
  if (p.operation === 'REMOVE_OPENING') {
    const target = existing as Opening
    if (!ofExisting) return { status: 'INVALID', code: 'HOST_NOT_ON_A_SIDE', why: `${target.id} is not on an exterior side the views show` }
    const pic = pictureOf(ctx, p, f.picture)
    const view = pic ? viewOf(ctx, pic) : ctx.views.find((v) => v.side === ofExisting.side && v.heights)
    if (!view || view.side !== ofExisting.side) return { status: 'NEEDS_EVIDENCE', code: 'NO_VIEW_OF_THAT_SIDE', why: `no registered elevation of the ${ofExisting.side.toLowerCase()} side to hold ${target.id} against` }
    const src = ctx.pictures.find((x) => x.frameId === view.frameId) as BindPicture
    const box = boxOfSpan(view, ofExisting)
    const others = openingBoxes(m, view).filter((o) => o.id !== target.id).map((o) => o.box)
    const claimed = ctx.claims?.get(view.frameId)
    const s = supportOf(src.raster, box, facadePx(m, view), [box, ...others], tolPxOf(view), undefined, claimed ? [box, ...claimed] : undefined)
    const gate = { winner: (s.z === null ? 'UNDECIDED' : s.z < 1 ? 'PROPOSED' : s.supported ? 'CURRENT' : 'UNDECIDED') as HypothesisVerdict['winner'], proposedZ: null, currentZ: s.z, nullBoxes: s.null.n, ...(s.null.mode ? { nullMode: s.null.mode } : {}), why: s.z === null ? 'too few free places on the band to judge' : s.z < 1 ? `the source draws nothing distinct where ${target.id} stands (z ${s.z} < 1)` : s.supported ? `the source draws an opening where ${target.id} stands (z ${s.z}): it is not removed` : `the source is not clear at ${target.id} (z ${s.z})` }
    const record = { bound: { frameId: view.frameId, side: view.side, box, hostId: target.wallId, ids: [target.id] }, source: { frameId: src.frameId, sourceByteHash: src.sourceByteHash, crop: box }, gate }
    // v3.54.18: on an adopted facade an opening the picture does not decide follows the reading; one the picture seems to
    // support is removed only when the reading explains those edges by something else it draws there (a finish boundary)
    const adopt = p.origin === 'SKETCH' && f.adopt === true && (ctx.adopted?.has(view.frameId) ?? false)
    const followsReading = adopt && (gate.winner === 'UNDECIDED' || (gate.winner === 'CURRENT' && typeof f.explained === 'string' && f.explained.length > 0))
    if (followsReading) (gate as { adopted?: true; why: string }).adopted = true
    if (followsReading) gate.why = `${gate.why} — the facade's reading is adopted (most of its openings supported by the picture, none refuted)${gate.winner === 'CURRENT' ? `, and it explains these edges: ${f.explained}` : ''}: the opening it does not draw goes, NOT source-verified`
    if (gate.winner === 'CURRENT' && !followsReading) return { status: 'REJECTED_BY_SOURCE', code: 'SOURCE_SHOWS_OPENING', why: gate.why, record }
    if (gate.winner === 'UNDECIDED' && !followsReading) return { status: 'NEEDS_EVIDENCE', code: 'SOURCE_UNDECIDED', why: gate.why, record }
    const fills = [...m.windows.filter((w) => w.openingId === target.id).map((w) => `windows:${w.id}`), ...m.doors.filter((d) => d.openingId === target.id).map((d) => `doors:${d.id}`)]
    // the cascade takes the opening's own relationships with it (an alignment with an opening round the corner is about
    // the removed opening, not about the other one)
    const rels = m.relationships.filter((r) => r.from === target.id || r.to === target.id).map((r) => `relationships:${r.id}`)
    return { commands: [{ type: 'removeFeature', targetId: target.id, cascade: true }], allowed: [`openings:${target.id}`, ...fills, ...rels], expect: { kind: 'REMOVED', id: target.id, ...(followsReading ? { adopted: true as const } : {}) }, record }
  }
  if (!finiteBox(f.box)) return { status: 'INVALID', code: 'NO_BOX', why: `${p.operation} states the opening's box in a source picture (x0 < x1, y0 < y1); this one does not` }
  const currentKind = existing ? kindOfOpening(m, existing.id) : undefined
  const kind = f.kind ?? currentKind
  if (!kind) return { status: 'INVALID', code: 'NO_KIND', why: 'ADD_OPENING names the kind (WINDOW, DOOR, GLAZED_DOOR, GARAGE_DOOR)' }
  const at = elevationOf(ctx, p, f.picture, 'HEIGHTS')
  if ('status' in at) return at
  const { pic, view } = at
  let box = toFrame(pic, p, f.box)
  if (!inPicture(pic, box)) return { status: 'INVALID', code: 'OUT_OF_PICTURE', why: `the box lies outside picture ${pic.n}` }
  if (existing && ofExisting && ofExisting.side !== view.side) return { status: 'NEEDS_EVIDENCE', code: 'OTHER_SIDE', why: `${existing.id} is on the ${ofExisting.side.toLowerCase()} side; picture ${pic.n} is registered as the ${view.side.toLowerCase()} side: moving an opening to another side is not an update` }
  const pr = view.projection
  const xs = [alongOf(pr, box.x0), alongOf(pr, box.x1)]
  let a0 = r6(Math.min(...xs))
  let a1 = r6(Math.max(...xs))
  const y0 = r6(yOf(pr, box.y1))
  let y1 = r6(yOf(pr, box.y0))
  // H5 (ADR-H5-4; independent Marcówki test: three ground-floor openings moved 0.20–0.26 m off the plan by elevation
  // sketches): along its wall, an opening the PLAN placed (offset and width read from the plan or its print) outranks an
  // elevation sketch's reading of the same opening. The sketch's update keeps the plan's interval where both its ends lie
  // within PLAN_ALONG_KEEP_M of the plan's — what the sketch adds (sill, head, kind) is applied; the shift is named.
  // A larger disagreement is not this case (the plan's gap may be another opening) and is judged as before.
  let planKept: { fromM: [number, number]; toM: [number, number] } | undefined
  if (existing && p.origin === 'SKETCH') {
    const sp = openingSpan(m, existing)
    const ev = existing.evidence
    const read = (k: string): boolean => PLAN_PLACED_STATUSES.includes(String(ev?.properties?.[k]))
    if (sp && sp.side === view.side && read('offset') && read('width') && Math.abs(sp.a0 - a0) <= PLAN_ALONG_KEEP_M && Math.abs(sp.a1 - a1) <= PLAN_ALONG_KEEP_M && Math.max(Math.abs(sp.a0 - a0), Math.abs(sp.a1 - a1)) > 0.02) {
      planKept = { fromM: [a0, a1], toM: [r6(sp.a0), r6(sp.a1)] }
      ;[a0, a1] = planKept.toM
      const px = [pxOf(pr, a0), pxOf(pr, a1)]
      box = { ...box, x0: Math.min(...px), x1: Math.max(...px) }
    }
  }
  // v3.54.19: an opening that lies almost wholly in one wall and runs a few centimetres past its END (the line between two
  // bodies is where the outline's step was traced, the opening where the elevation's registration put it) had no host
  // wall and was refused whole — a garage lost its gate over 5 cm. It is kept in the wall that holds at least
  // `END_CLIP_MIN_SHARE` of it, cut back to that wall's end; less than that is two walls' business and is refused as before.
  let endClip: { fromM: [number, number]; toM: [number, number]; wallId: string; /** H6: shifted, not cut — the end it ran past is a joint of two collinear walls */ shift?: true } | undefined
  // H6 (ADR-H6-3): the same for an UPDATE of an opening the model has. On the second house the rear terrace glazing ran
  // 3 cm past its wall's end at the inner corner and the left garage door straddled the joint where the analyzer split one
  // straight wall line between two bodies; both updates were refused whole as NO_HOST_WALL (stage H5 "no host wall").
  if (!hostWall(m, view.side, a0, a1, y0, Math.min(y1, y0 + 0.3))) {
    const junction = collinearJunctionShift(m, view.side, a0, a1, y0)
    if (junction) {
      endClip = { fromM: [a0, a1], toM: junction.toM, wallId: junction.wallId, shift: true }
      ;[a0, a1] = endClip.toM
      const px = [pxOf(pr, a0), pxOf(pr, a1)]
      box = { ...box, x0: Math.min(...px), x1: Math.max(...px) }
    }
  }
  if (!endClip && !hostWall(m, view.side, a0, a1, y0, Math.min(y1, y0 + 0.3))) {
    const ax = alongAxis(view.side)
    const cands = exteriorWalls(m).flatMap((w) => {
      if (sideOfWall(m, w) !== view.side) return []
      const lo = Math.min(w.start[ax], w.end[ax]) + 0.03
      const hi = Math.max(w.start[ax], w.end[ax]) - 0.03
      const base = levelOf(m, w.levelId).elevation + w.baseOffset
      if (!(y0 >= base - 0.05 && y0 < base + w.height - 0.1)) return []
      const share = (Math.min(a1, hi) - Math.max(a0, lo)) / (a1 - a0)
      return share >= END_CLIP_MIN_SHARE && share < 1 ? [{ w, lo, hi, share }] : []
    }).sort((p, q) => q.share - p.share)
    if (cands.length > 0) {
      const c = cands[0]
      endClip = { fromM: [a0, a1], toM: [r6(Math.max(a0, c.lo)), r6(Math.min(a1, c.hi))], wallId: c.w.id }
      ;[a0, a1] = endClip.toM
      const px = [pxOf(pr, a0), pxOf(pr, a1)]
      box = { ...box, x0: Math.min(...px), x1: Math.max(...px) }
    }
  }
  // v3.54.19: a door or a gate whose drawn head stands a little ABOVE the top of the only wall it can stand in (the wall's
  // top was read at the fascia, a lower bound; the gate is drawn up to the eaves) was refused whole as NO_HOST_WALL — the
  // garage lost its gate over a few centimetres. Its head is cut to the wall's top, named in the record; a box that
  // overshoots by more than a quarter of its own height is not this case and is refused as before.
  let headCut: { fromM: number; toM: number; wallId: string } | undefined
  // R2: the same under a pitched roof's eaves, for a window too — the wall there ends at the roof's underside, lower
  // than the height the wall carries (a row of windows drawn up to the soffit was refused whole as OPENING_NOT_CUT).
  if (!existing) {
    const door = kind === 'DOOR' || kind === 'GLAZED_DOOR' || kind === 'GARAGE_DOOR'
    const lower = exteriorWalls(m).filter((w) => { if (sideOfWall(m, w) !== view.side) return false; const ax = alongAxis(view.side); const lo = Math.min(w.start[ax], w.end[ax]); const hi = Math.max(w.start[ax], w.end[ax]); const base = levelOf(m, w.levelId).elevation + w.baseOffset; return a0 >= lo - 0.02 && a1 <= hi + 0.02 && y0 >= base - 0.05 && y0 < base + w.height - 0.1 })
    const underRoof = lower.length > 0 && lower.every((w) => cuttableTopM(m, w, a0, a1) < levelOf(m, w.levelId).elevation + w.baseOffset + w.height - 1e-6)
    const top = lower.length > 0 && (underRoof || (door && !hostWall(m, view.side, a0, a1, y0, y1))) ? Math.max(...lower.map((w) => cuttableTopM(m, w, a0, a1))) : undefined
    if (top !== undefined && y1 > top - 0.03 && y1 - top <= HEAD_CUT_MAX_SHARE * (y1 - y0) && top - 0.03 - y0 >= (door ? 1.6 : 0.4)) {
      headCut = { fromM: y1, toM: r6(top - 0.03), wallId: lower.sort((p, q) => cuttableTopM(m, q, a0, a1) - cuttableTopM(m, p, a0, a1))[0].id }
      y1 = headCut.toM
      box = { ...box, y0: pyOf(pr, y1) }
    }
  }
  if (!(a1 - a0 >= 0.2) || !(y1 - y0 >= 0.25)) return { status: 'INVALID', code: 'TOO_SMALL', why: `the box is ${(a1 - a0).toFixed(2)} × ${(y1 - y0).toFixed(2)} m at the registration: not an opening` }
  const host = hostWall(m, view.side, a0, a1, y0, y1)
  if (!host) return { status: 'INVALID', code: 'NO_HOST_WALL', why: `no exterior wall of the ${view.side.toLowerCase()} side holds ${a0.toFixed(2)}..${a1.toFixed(2)} m along it from ${y0.toFixed(2)} to ${y1.toFixed(2)} m` }
  // v3.54.17 R3: an update may absorb other openings of the same wall that its new shape covers (the source's one
  // opening is several in the model): each must exist, stand on the host wall, and lie within the new shape along it
  const absorbed: Opening[] = []
  const absorbedOutside: string[] = []
  for (const aid of f.absorbs ?? []) {
    if (!existing) return { status: 'INVALID', code: 'ABSORB_WITHOUT_TARGET', why: 'only an update of an opening the model has absorbs others' }
    const o = m.openings.find((x) => x.id === aid)
    if (!o || o.id === existing.id) return { status: 'INVALID', code: 'UNKNOWN_TARGET', why: `${aid} is not another opening of this revision` }
    const sp = openingSpan(m, o)
    if (!sp || o.wallId !== host.id) return { status: 'INVALID', code: 'ABSORB_OTHER_WALL', why: `${aid} does not stand on ${host.id}, the wall the new shape is cut in` }
    const tolA = Math.max(0.15, 3 * view.alongErrorM)
    // H5 (ADR-H5-2): an opening MOSTLY within the new shape is the same source opening the model drew at a wrong size —
    // the model's guessed strip window (2.80 × 0.70 m, its height a misread print) under a gable glazing the elevation
    // draws 2.6 × 4.4 m was refused because it stood 0.27 m past the glazing's edge, and the glazing was lost with it.
    // Absorbed when at least ABSORB_MIN_INSIDE_SHARE of its own area lies inside the new shape; the part outside is
    // named in the record. Less than that is another opening the source shows beside this one, refused as before.
    const inside = Math.max(0, Math.min(sp.a1, a1 + tolA) - Math.max(sp.a0, a0 - tolA)) * Math.max(0, Math.min(sp.y1, y1 + tolA) - Math.max(sp.y0, y0 - tolA))
    const own = Math.max(1e-9, (sp.a1 - sp.a0) * (sp.y1 - sp.y0))
    const whollyIn = !(sp.a0 < a0 - tolA || sp.a1 > a1 + tolA || sp.y0 < y0 - tolA || sp.y1 > y1 + tolA)
    if (!whollyIn && inside / own < ABSORB_MIN_INSIDE_SHARE) return { status: 'INVALID', code: 'ABSORB_OUTSIDE_SHAPE', why: `${aid} stands ${sp.a0.toFixed(2)}..${sp.a1.toFixed(2)} m along, ${sp.y0.toFixed(2)}..${sp.y1.toFixed(2)} m high: ${Math.round((100 * inside) / own)} % of it within the new shape ${a0.toFixed(2)}..${a1.toFixed(2)} × ${y0.toFixed(2)}..${y1.toFixed(2)} m (under ${Math.round(100 * ABSORB_MIN_INSIDE_SHARE)} %)` }
    if (!whollyIn) absorbedOutside.push(`${aid}: ${Math.round((100 * inside) / own)} % of it within the new shape (it stood ${sp.a0.toFixed(2)}..${sp.a1.toFixed(2)} × ${sp.y0.toFixed(2)}..${sp.y1.toFixed(2)} m)`)
    absorbed.push(o)
  }
  // v3.54.18: openings of the host wall the new shape overlaps and the proposing reading does not draw (named by it).
  // One already gone (its own removal was kept earlier in this run) is simply no longer in the way.
  const displaced: Opening[] = []
  for (const did of f.displaces ?? []) {
    const o = m.openings.find((x) => x.id === did)
    if (!o || o.id === existing?.id || absorbed.some((x) => x.id === o.id) || o.wallId !== host.id) continue
    const sp = openingSpan(m, o)
    if (!sp || Math.min(sp.a1, a1) - Math.max(sp.a0, a0) <= 0.01 || Math.min(sp.y1, y1) - Math.max(sp.y0, y0) <= 0.01) continue
    displaced.push(o)
  }
  // the source gate: the proposal and the model's element (for an update) against the original picture
  const others = openingBoxes(m, view).filter((o) => o.id !== existing?.id && !absorbed.some((x) => x.id === o.id) && !displaced.some((x) => x.id === o.id))
  const duplicate = others.find((o) => iou(o.box, box) > 0.3)
  if (duplicate) return { status: 'DUPLICATE', code: 'OPENING_ALREADY_THERE', why: `${duplicate.id} already stands there (overlap ${iou(duplicate.box, box).toFixed(2)}): an opening is updated, never doubled` }
  // A2: both hypotheses as full shapes (a raked head's two ends), and the kinds as their own measure
  const proposedShape: Shape = typeof f.headLeftY === 'number' && typeof f.headRightY === 'number' ? { ...box, headLeftY: toFrameY(pic, p, f.headLeftY), headRightY: toFrameY(pic, p, f.headRightY), y0: Math.min(box.y0, toFrameY(pic, p, f.headLeftY), toFrameY(pic, p, f.headRightY)) } : box
  const currentShape = existing ? shapeOfOpening(m, existing, view) : undefined
  let g: HypothesisVerdict
  // v3.54.18: the openings the reading of THIS picture draws — where the joint band is too thin, the band is its plain wall
  const claimed = ctx.claims?.get(pic.frameId)
  let fillFrom: OpeningPatchKindExact | undefined
  let fillRecord: Pick<FillVerdict, 'observed' | 'features'> | undefined
  if (existing && currentShape && sameShape(proposedShape, currentShape)) {
    if (currentKind === kind || !currentKind) return { status: 'NO_EFFECT', code: 'ALREADY_AS_PROPOSED', why: `${existing.id} already stands with this shape and kind (${kind}) on picture ${pic.n}`, record: { bound: { frameId: view.frameId, side: view.side, box, ids: [existing.id] }, source: { frameId: pic.frameId, sourceByteHash: pic.sourceByteHash, crop: box } } }
    // the same shape, another kind: the position test cannot decide it — the fill of the opening does, or nothing does
    const fv = compareFill(pic.raster, proposedShape, kind as OpeningPatchKindExact, currentKind)
    fillFrom = currentKind
    fillRecord = { observed: fv.observed, features: fv.features }
    const sup = supportOf(pic.raster, proposedShape, facadePx(m, view), [proposedShape, ...others.map((o) => o.box)], tolPxOf(view), undefined, claimed ? [proposedShape, ...claimed] : undefined)
    g = { winner: fv.winner, proposed: sup, why: fv.why }
  } else g = compareHypotheses(pic.raster, proposedShape, currentShape, facadePx(m, view), others.map((o) => o.box), tolPxOf(view), claimed)
  const gate = { winner: g.winner, proposedZ: g.proposed.z, ...(g.current ? { currentZ: g.current.z } : {}), nullBoxes: g.proposed.null.n, ...(g.proposed.null.mode ? { nullMode: g.proposed.null.mode } : {}), why: g.why, measure: fillRecord ? ('FILL' as const) : (g.measure ?? 'BOX'), ...(fillRecord ? { fill: fillRecord } : {}) }
  const id = existing?.id ?? `op-fix-${view.side.toLowerCase()}-${stableShort(p.proposalId, (q) => m.openings.some((o) => o.id === q), `op-fix-${view.side.toLowerCase()}-`)}`
  const L = wallLen(host)
  const ax = alongAxis(view.side)
  const dir = (host.end[ax] - host.start[ax]) / L
  const u0 = r6(Math.min((a0 - host.start[ax]) * dir, (a1 - host.start[ax]) * dir))
  const width = r6(a1 - a0)
  const base = levelOf(m, host.levelId).elevation + host.baseOffset
  const sill = r6(Math.max(0, y0 - base))
  let height = r6(y1 - base - sill)
  let head: { kind: 'RAKED'; heightFar: number } | undefined
  if (typeof f.headLeftY === 'number' && typeof f.headRightY === 'number') {
    const hl = yOf(pr, toFrameY(pic, p, f.headLeftY)) - base - sill
    const hr = yOf(pr, toFrameY(pic, p, f.headRightY)) - base - sill
    // the near edge (u0) is the picture's left column when the wall runs with the picture, else its right
    const leftIsNear = (alongOf(pr, box.x0) - host.start[ax]) * dir <= (alongOf(pr, box.x1) - host.start[ax]) * dir
    const near = leftIsNear ? hl : hr
    const far = leftIsNear ? hr : hl
    if (near > 0.3 && far > 0.3 && Math.abs(near - far) > 0.05) {
      height = r6(near)
      head = { kind: 'RAKED', heightFar: r6(far) }
    }
  }
  const record = { bound: { frameId: view.frameId, side: view.side, box, hostId: host.id, ids: [id], values: { offset: u0, width, sill, height }, ...(headCut ? { headCut } : {}), ...(endClip ? { endClip } : {}), ...(absorbedOutside.length > 0 ? { absorbedOutside } : {}), ...(planKept ? { planKept } : {}) }, source: { frameId: pic.frameId, sourceByteHash: pic.sourceByteHash, crop: box }, gate }
  // v3.54.18 — PER-PROPERTY ARBITRATION. LOCAL's openings say what each of their properties rests on: the place along the
  // wall is a gap traced on the PLAN, the sill and height mostly ASSUMED ("no callout read, not read on an elevation").
  // When an update keeps the plan's span (the elevation reading draws the same opening where the plan has its gap — two
  // drawings, two readers) and changes only what the model ASSUMED, the model's shape has no evidence to be beaten by a
  // margin: the picture must only not refute the proposal (z at or above the "nothing distinct" bound) — and where the
  // picture itself supports the proposal (z ≥ 2), a still higher score of the ASSUMED box does not keep it: a taller box
  // that happens to end on other drawn edges (a spandrel panel, a cladding joint) is not thereby read. The printed or
  // elevation-read properties of an opening never fall under this rule.
  const evp = (existing as { evidence?: { properties?: Record<string, string> } } | undefined)?.evidence?.properties
  const fromPlan = (v: string | undefined): boolean => v === 'SOURCE_DERIVED' || v === 'SOURCE_EXACT'
  const spanShare = existing && ofExisting ? (Math.min(a1, ofExisting.a1) - Math.max(a0, ofExisting.a0)) / Math.max(a1 - a0, ofExisting.a1 - ofExisting.a0) : 0
  // v3.54.18 R2 — the same rule where the body was REPLACED: the proposal adds an opening on a wall that has none there, and
  // the replaced LOCAL model had traced a gap of that span on the plan (same side, same storey, ≥ 70 % of the longer span
  // shared — a wall-wide gap witnesses nothing). The picture must not refute it. Never source-verified.
  const yMid = (y0 + y1) / 2
  const gapHit = !existing && ctx.planGaps ? ctx.planGaps.filter((w) => w.side === view.side && yMid >= w.storeyLo && yMid <= w.storeyHi).map((w) => ({ w, share: (Math.min(a1, w.a1) - Math.max(a0, w.a0)) / Math.max(a1 - a0, w.a1 - w.a0) })).sort((x, z) => z.share - x.share)[0] : undefined
  // v3.54.19 — NO EVIDENCE IS NOT EVIDENCE OF ABSENCE. The gate reads contrast: a glazing stands out of its wall, a door
  // leaf drawn in the wall's own tone, or in the shade of a porch, does not — the picture then "supports the plain wall"
  // (z near or below zero) however plainly the door is drawn. For a DOOR, GLAZED_DOOR or GARAGE_DOOR the elevation
  // reading draws where the PLAN leaves a gap of that span in that wall, the contrast score is therefore not asked: two
  // drawings, read by two readers, put an opening there. A window still needs the picture not to refute it (z ≥ 1).
  const doorKind = kind === 'DOOR' || kind === 'GLAZED_DOOR' || kind === 'GARAGE_DOOR'
  const gapAgrees = !fillRecord && !existing && !!gapHit && gapHit.share >= PLAN_SPAN_AGREE
  const gapWitness = gapAgrees && ((g.winner === 'UNDECIDED' && g.proposed.z !== null && g.proposed.z >= SUPPORT_Z_MIN - HYPOTHESIS_Z_MARGIN) || (doorKind && (g.winner === 'UNDECIDED' || g.winner === 'CURRENT')))
  const spanWitness = (g.winner === 'UNDECIDED' || (g.winner === 'CURRENT' && g.proposed.supported === true)) && !fillRecord && !!existing && !!evp && fromPlan(evp.offset) && fromPlan(evp.width) && evp.sill === 'ASSUMED' && evp.height === 'ASSUMED' && spanShare >= PLAN_SPAN_AGREE && g.proposed.z !== null && g.proposed.z >= SUPPORT_Z_MIN - HYPOTHESIS_Z_MARGIN
  const crossWitness = spanWitness || gapWitness
  if (gapWitness && gapHit) {
    ;(gate as { crossWitness?: string }).crossWitness = 'PLAN_GAP'
    gate.why = `${g.why} — but the plan shows a gap of this span on this side (${gapHit.w.id}${gapHit.w.id.startsWith('plan-') ? ', read on the plan sheet in its wall colour' : ' of the LOCAL model whose body was replaced'}: ${gapHit.w.a0.toFixed(2)}..${gapHit.w.a1.toFixed(2)} m, ${Math.round(gapHit.share * 100)} % shared with this elevation reading): two drawings give the same opening${g.winner === 'CURRENT' || g.proposed.z === null || g.proposed.z < SUPPORT_Z_MIN - HYPOTHESIS_Z_MARGIN ? `; the picture's contrast (z ${g.proposed.z}) is not asked of a ${String(kind).toLowerCase().replace('_', ' ')}, whose leaf need not stand out of its wall` : `, and the picture does not refute it (z ${g.proposed.z})`}`
  }
  if (spanWitness) {
    ;(gate as { crossWitness?: string }).crossWitness = 'PLAN_SPAN'
    gate.why = `${g.why} — but the model's ${existing?.id} keeps its place from the plan (a traced gap; ${Math.round(spanShare * 100)} % of the span shared with this elevation reading) and its sill and height were ASSUMED, never read: the reading replaces the assumption, and the picture does not refute it (z ${g.proposed.z})`
  }
  if (g.winner === 'CURRENT' && !crossWitness) return { status: 'REJECTED_BY_SOURCE', code: fillRecord ? 'MODEL_FILL_BETTER_SUPPORTED' : existing ? 'MODEL_BETTER_SUPPORTED' : 'SOURCE_SHOWS_NO_OPENING', why: g.why, record }
  const followsReading = g.winner === 'UNDECIDED' && !crossWitness && !fillRecord && p.origin === 'SKETCH' && f.adopt === true && (ctx.adopted?.has(pic.frameId) ?? false)
  if (followsReading) {
    ;(gate as { adopted?: true }).adopted = true
    gate.why = `${g.why} — the facade's reading is adopted (most of its openings supported by the picture, none refuted): this element follows it, NOT source-verified`
  }
  if (g.winner === 'UNDECIDED' && !followsReading && !crossWitness) return { status: 'NEEDS_EVIDENCE', code: fillRecord ? 'FILL_UNDECIDED' : 'SOURCE_UNDECIDED', why: g.why, record }
  // v3.54.18: each opening in the way is held against the picture on its own. One the picture supports as a distinct
  // element, most of which lies OUTSIDE the new shape, is another real opening: the proposal is refused, by name.
  const displacedZ: Record<string, number | null> = {}
  for (const o of displaced) {
    const sp = openingSpan(m, o) as NonNullable<ReturnType<typeof openingSpan>>
    const dbox = boxOfSpan(view, sp)
    const ds = supportOf(pic.raster, dbox, facadePx(m, view), [dbox, box, ...others.map((q) => q.box)], tolPxOf(view), undefined, claimed ? [dbox, ...claimed] : undefined)
    displacedZ[o.id] = ds.z
    const inter = Math.max(0, Math.min(dbox.x1, box.x1) - Math.max(dbox.x0, box.x0)) * Math.max(0, Math.min(dbox.y1, box.y1) - Math.max(dbox.y0, box.y0))
    const inside = inter / Math.max(1e-9, (dbox.x1 - dbox.x0) * (dbox.y1 - dbox.y0))
    if (ds.supported === true && inside < 0.5) return { status: 'NEEDS_EVIDENCE', code: 'DISPLACES_SUPPORTED_OPENING', why: `the new shape overlaps ${o.id}, which the source draws as an element of its own (z ${ds.z}) and which lies mostly outside the new shape (${Math.round(inside * 100)} % inside): two openings the picture supports cannot share that stretch — neither is chosen`, record }
  }
  if (displaced.length > 0) (record.bound as { displaced?: Record<string, number | null> }).displaced = displacedZ
  if (u0 < -0.01 || u0 + width > L + 0.01) return { status: 'INVALID', code: 'HOST_TOO_SHORT', why: `${host.id} is ${L.toFixed(2)} m long; the opening would run ${u0.toFixed(2)}..${(u0 + width).toFixed(2)} m along it`, record }
  const oldFills = existing ? [...m.windows.filter((w) => w.openingId === existing.id).map((w) => ({ coll: 'windows', id: w.id })), ...m.doors.filter((d) => d.openingId === existing.id).map((d) => ({ coll: 'doors', id: d.id }))] : []
  // H5 (ADR-H5-5): a door leaf takes a level head only (the model's rule); a glazed opening the source draws up under a
  // raked head — a gable glazing read as a GLAZED_WALL or a glazed door — was refused whole (FILL_PROFILE_UNSUPPORTED) and
  // the glazing lost. It is cut as drawn and glazed with a window unit; a door within it is its module's business
  // (SET_MODULE: a balcony door with a transom). The kind the reading named is kept in the record.
  const rakedGlazing = head !== undefined && (kind === 'GLAZED_DOOR' || kind === 'DOOR')
  if (rakedGlazing) (record.bound as { rakedFill?: string }).rakedFill = `${kind} under a raked head: glazed with a window unit`
  const fillKind = rakedGlazing ? 'WINDOW' : kind
  const fillId = oldFills[0] && ((oldFills[0].coll === 'windows') === (fillKind === 'WINDOW')) ? oldFills[0].id : `${id}-${fillKind === 'WINDOW' ? 'unit' : 'leaf'}`
  const commands: BuildingCommand[] = [
    ...absorbed.map((o) => ({ type: 'removeFeature' as const, targetId: o.id, cascade: true })),
    ...displaced.map((o) => ({ type: 'removeFeature' as const, targetId: o.id, cascade: true })),
    ...(existing ? [{ type: 'removeFeature' as const, targetId: existing.id, cascade: true }] : []),
    { type: 'cutOpening', id, wallId: host.id, kind: fillKind === 'WINDOW' ? 'WINDOW' : 'DOOR', offset: Math.max(0, u0), sill, width, height, ...(head ? { head } : {}) },
    ...fillCommands(m, id, fillKind, fillId, host.thickness),
  ]
  // the re-cut opening's own relationships (an alignment LOCAL drew with an opening round the corner) go with the old cut
  const gone = [...(existing ? [existing.id] : []), ...absorbed.map((o) => o.id), ...displaced.map((o) => o.id)]
  const oldRels = m.relationships.filter((r) => gone.includes(r.from) || gone.includes(r.to)).map((r) => `relationships:${r.id}`)
  const absorbedKeys = [...absorbed, ...displaced].flatMap((o) => [`openings:${o.id}`, ...m.windows.filter((w) => w.openingId === o.id).map((w) => `windows:${w.id}`), ...m.doors.filter((d) => d.openingId === o.id).map((d) => `doors:${d.id}`)])
  return { commands, allowed: [`openings:${id}`, ...oldFills.map((x) => `${x.coll}:${x.id}`), `${fillKind === 'WINDOW' ? 'windows' : 'doors'}:${fillId}`, ...oldRels, ...absorbedKeys], expect: { kind: 'OPENING', id, view, box, shape: head ? proposedShape : box, levelId: host.levelId, openingKind: fillKind as OpeningPatchKindExact, ...(fillFrom ? { fillChangeFrom: fillFrom } : {}), ...(followsReading ? { adopted: true as const } : {}) }, record }
}

/**
 * v3.54.19 — ADD_PLAN_OPENING: an opening where the ground-floor PLAN leaves a gap in an exterior wall and the model has
 * none. The span along the wall is the plan's (read on the sheet, deterministic); the kind, sill and height are what one
 * metric reading of that side's elevation gives for the same stretch (`facade-metric.ts`), checked for plausibility. Two
 * drawings and two readers put an opening there; nothing is located in the elevation's pixels, so the contrast gate is
 * not asked and the opening is never source-verified. A head above its wall is cut to the wall (as for any door).
 */
/**
 * v3.55.2 SET_MODULE (registry 1.7.0): the joinery module a window, door or rooflight is, as the source shows it. The
 * module is the catalogue's (`model/modules.ts`); its sizes stay the opening's. Refused when the element is not one of
 * this revision, the source location is not given, or the module does not fit its element (host, one sash per pane).
 */
function bindSetModule(ctx: Ctx, p: CorrectionProposal): Bound | Refusal {
  const m = ctx.model
  const f = p.patch ?? {}
  if (!f.module) return { status: 'INVALID', code: 'MISSING_FIELD', why: 'SET_MODULE names no module' }
  if (f.picture === undefined || !f.box) return { status: 'NEEDS_EVIDENCE', code: 'NO_SOURCE_LOCATION', why: 'SET_MODULE must say where the source shows the element (picture and box)' }
  // an opening of the index names the element that fills it
  const target = m.windows.find((w) => w.openingId === p.targetId)?.id ?? m.doors.find((d) => d.openingId === p.targetId)?.id ?? p.targetId
  p = { ...p, targetId: target }
  const win = m.windows.find((w) => w.id === p.targetId)
  const door = m.doors.find((d) => d.id === p.targetId)
  const light = m.rooflights.find((r) => r.id === p.targetId)
  const host = win ? 'WINDOW' : door ? 'DOOR' : light ? 'ROOFLIGHT' : undefined
  if (!host) return { status: 'INVALID', code: 'UNKNOWN_TARGET', why: `${p.targetId} is not a window, door or rooflight of this revision` }
  const module: Module = {
    type: f.module,
    ...(f.sashes && f.sashes.length > 0 ? { sashes: f.sashes.map((operation) => ({ operation, ...(f.hinge && (operation === 'TURN' || operation === 'TURN_TILT') ? { hinge: f.hinge } : {}) })) } : {}),
    ...(f.rooflight ? { rooflight: f.rooflight } : {}),
    ...(typeof f.sections === 'number' ? { sections: f.sections } : {}),
    ...(f.transoms && f.transoms.length > 0 ? { transoms: f.transoms.map((t) => ({ pane: t.pane, height: t.height })) } : {}),
  }
  // v3.60.0 (executor 1.13.0): THE MODULE DECIDES THE UNIT'S FAMILY. The catalogue makes a lift-and-slide door a WINDOW
  // unit (large panes, one sliding over a fixed one); the analyzer fills a floor-height glazed opening with a DOOR. A
  // reader who states what the source shows — a two-pane sliding unit — named the catalogue's module and was refused
  // ("cannot fill a door"). Where the module is a window's and the element is a door (never a garage door), the opening
  // is cut again as it stands — same wall, place and size — and filled with a window unit that carries the module.
  // Stage L1 (executor 1.18.0): the same for a module both families take (a balcony door) stated with more than one pane —
  // two sashes or a bar: one door leaf cannot carry them, a window unit can (it was refused as "two sashes on a door")
  const manyPanes = (f.sashes?.length ?? 0) >= 2 || (f.mullions?.length ?? 0) >= 1
  const asWindow = door && (door as { usage?: string }).usage !== 'GARAGE' && MODULE_CATALOG[f.module].hosts.includes('WINDOW') && (!MODULE_CATALOG[f.module].hosts.includes('DOOR') || manyPanes) ? door : undefined
  if (asWindow) {
    const op = m.openings.find((o) => o.id === asWindow.openingId)
    const wall = op ? m.walls.find((w) => w.id === op.wallId) : undefined
    if (!op || !wall) return { status: 'INVALID', code: 'UNKNOWN_TARGET', why: `${asWindow.id} fills no opening of a wall of this revision` }
    const stated = f.mullions && f.mullions.length > 0 ? [...f.mullions].sort((a, b) => a - b) : undefined
    if (stated && stated.some((x, i) => x <= 0 || x >= 1 || (i > 0 && x - stated[i - 1] < 0.05))) return { status: 'INVALID', code: 'MODULE_INVALID', why: 'mullions must be fractions of the width, strictly inside it and apart' }
    // the bars' places: as stated; where only the sashes are named, the panes are equal (an assumption, named in the record)
    const nSash = module.sashes?.length ?? 1
    const bars = stated ?? (nSash > 1 ? Array.from({ length: nSash - 1 }, (_, i) => r6((i + 1) / nSash)) : undefined)
    const problemsW = moduleProblems(module, 'WINDOW', bars ? bars.length + 1 : 1)
    if (problemsW.length > 0) return { status: 'INVALID', code: 'MODULE_INVALID', why: problemsW.join('; ') }
    const unitId = `${op.id}-unit`
    const head = (op as { head?: unknown }).head
    const commandsW: BuildingCommand[] = [
      { type: 'removeFeature', targetId: op.id, cascade: true },
      { type: 'cutOpening', id: op.id, wallId: wall.id, kind: 'WINDOW', offset: op.offset, sill: op.sill, width: op.width, height: op.height, ...(head ? { head } : {}) } as BuildingCommand,
      ...fillCommands(m, op.id, 'WINDOW', unitId, wall.thickness),
    ]
    const transformW = (x: CanonicalBuildingModel): CanonicalBuildingModel => ({
      ...x,
      windows: x.windows.map((w) => {
        if (w.id !== unitId) return w
        const { operations: _ops, ...rest } = w
        return bars ? { ...rest, module, mullions: bars, divisions: bars.length + 1 } : { ...rest, module }
      }),
    })
    const measureW = (working: CanonicalBuildingModel): { failure?: string; measure: NonNullable<PatchRecord['measure']> } => {
      const unit = working.windows.find((w) => w.id === unitId)
      const again = working.openings.find((o) => o.id === op.id)
      if (!unit || JSON.stringify(unit.module) !== JSON.stringify(module)) return { failure: `${unitId} does not carry the module`, measure: { sourceVerified: false, why: 'the module is not on the unit' } }
      if (working.doors.some((d) => d.openingId === op.id)) return { failure: `${op.id} is still filled by a door`, measure: { sourceVerified: false, why: 'the door was not replaced' } }
      if (!again || again.wallId !== op.wallId || Math.abs(again.offset - op.offset) > 1e-6 || Math.abs(again.width - op.width) > 1e-6 || Math.abs(again.height - op.height) > 1e-6 || Math.abs(again.sill - op.sill) > 1e-6) return { failure: `${op.id} was not cut again where it stood`, measure: { sourceVerified: false, why: 'the opening moved' } }
      return { measure: { builtKind: module.type, sourceVerified: null, why: `${op.id} is filled by ${unitId}, a ${module.type}${module.sashes ? ` (${module.sashes.map((q) => q.operation).join(', ')})` : ''}, in place of the door ${asWindow.id}: the module is a window's in the catalogue; the opening stands where it stood${!stated && bars ? '; the bars\' places are not stated — the panes are equal (assumed)' : ''}; read from the source by the consultant, not measured by the analyzer` } }
    }
    const rels = m.relationships.filter((r) => r.from === op.id || r.to === op.id || r.from === asWindow.id || r.to === asWindow.id).map((r) => `relationships:${r.id}`)
    const picW = pictureOf(ctx, p, f.picture)
    return { commands: commandsW, transform: transformW, allowed: [`openings:${op.id}`, `doors:${asWindow.id}`, `windows:${unitId}`, ...rels], expect: { kind: 'CUSTOM', measure: measureW }, record: { bound: { frameId: picW?.frameId ?? p.frameId ?? '', box: f.box, ids: [op.id] }, ...(picW ? { source: { frameId: picW.frameId, sourceByteHash: picW.sourceByteHash, crop: f.box } } : {}) } }
  }
  // the bars the source draws: the window's own mullions (its geometry of panes), restated with the module
  const mullions = win && f.mullions && f.mullions.length > 0 ? [...f.mullions].sort((a, b) => a - b) : undefined
  if (mullions && mullions.some((x, i) => x <= 0 || x >= 1 || (i > 0 && x - mullions[i - 1] < 0.05))) return { status: 'INVALID', code: 'MODULE_INVALID', why: 'mullions must be fractions of the width, strictly inside it and apart' }
  // H6 (ADR-H6-4): a FULL glass leaf named on a window unit (a glazed door the model fills with a window) is what the unit already is: not restated; any other leaf on a window is refused
  if (f.leafGlazing && !door && !(win && f.leafGlazing === 'FULL')) return { status: 'INVALID', code: 'MODULE_INVALID', why: 'leafGlazing names a door\'s leaf' }
  if (f.leafMaterial && !door) return { status: 'INVALID', code: 'MODULE_INVALID', why: 'leafMaterial names a door\'s leaf' }
  // H6 (ADR-H6-4): a single-leaf door the reader called a TURN sash is the leaf's own operation, already the door's: the
  // redundant sash is dropped and the module kept (stage H5 refused the whole statement for it). Two or more sashes on a
  // door, or another operation, are still refused.
  let droppedSash: string | undefined
  if (door && module.sashes && module.sashes.length === 1 && (module.sashes[0].operation === 'TURN') && MODULE_CATALOG[module.type].hosts.includes('DOOR')) {
    droppedSash = `the one TURN sash named on the door ${door.id} is its leaf's own operation: not restated`
    delete (module as { sashes?: unknown }).sashes
  }
  const panes = win ? (mullions ? mullions.length + 1 : win.mullions ? win.mullions.length + 1 : win.divisions) : undefined
  const problems = moduleProblems(module, host, panes)
  if (problems.length > 0) return { status: 'INVALID', code: 'MODULE_INVALID', why: problems.join('; ') }
  const coll = win ? 'windows' : door ? 'doors' : 'rooflights'
  // H6 (ADR-H6-4): what the leaf is made of, as the picture shows it (a dark leaf, a timber leaf): the finish class's
  // material of the model (measured on the source where it was); a fully glazed leaf keeps the glazing
  const leaf = door && f.leafMaterial && f.leafGlazing !== 'FULL' ? CLASS_MATERIAL[f.leafMaterial] : undefined
  const leafNew = leaf && !m.materials.some((x) => x.id === leaf.id) ? leaf : undefined
  // a door whose leaf the source shows glazed: one leaf across the whole opening (a light beside it was the leaf's own)
  const leafHinge = door?.assembly?.panels.find((q) => q.kind === 'LEAF')
  const assembly = door && f.leafGlazing ? { panels: [{ kind: 'LEAF' as const, fraction: 1, hinge: leafHinge && leafHinge.kind === 'LEAF' ? leafHinge.hinge : door.hingeSide, glazing: f.leafGlazing }], mullionWidth: door.assembly?.mullionWidth ?? 0.04 } : undefined
  const transform = (x: CanonicalBuildingModel): CanonicalBuildingModel =>
    win
      ? {
          ...x,
          windows: x.windows.map((w) => {
            if (w.id !== p.targetId) return w
            if (!mullions) return { ...w, module }
            // new panes: the module's sashes say how each opens; the older per-pane operations no longer match them
            const { operations: _ops, ...rest } = w
            return { ...rest, module, mullions, divisions: mullions.length + 1 }
          }),
        }
      : door
        ? { ...x, doors: x.doors.map((d) => (d.id === p.targetId ? { ...d, module, ...(assembly ? { assembly } : {}), ...(leaf ? { materialId: leaf.id } : {}) } : d)) }
        : { ...x, rooflights: x.rooflights.map((r) => (r.id === p.targetId ? { ...r, module } : r)) }
  const measure = (working: CanonicalBuildingModel): { failure?: string; measure: NonNullable<PatchRecord['measure']> } => {
    const el = [...working.windows, ...working.doors, ...working.rooflights].find((e) => e.id === p.targetId)
    if (!el || JSON.stringify(el.module) !== JSON.stringify(module)) return { failure: `${p.targetId} does not carry the module`, measure: { sourceVerified: false, why: 'the module is not on the element' } }
    if (leaf && (el as { materialId?: string }).materialId !== leaf.id) return { failure: `${p.targetId}'s leaf is not in ${leaf.id}`, measure: { sourceVerified: false, why: 'the leaf material is not on the door' } }
    return { measure: { builtKind: module.type, sourceVerified: null, why: `${p.targetId} is a ${module.type}${module.sashes ? ` (${module.sashes.map((s) => s.operation).join(', ')})` : ''}${leaf ? `, its leaf in ${leaf.id}` : ''}${droppedSash ? `; ${droppedSash}` : ''}; read from the source by the consultant, not measured by the analyzer` } }
  }
  const pic = pictureOf(ctx, p, f.picture)
  return {
    commands: leafNew ? [{ type: 'defineMaterial', id: leafNew.id, name: leafNew.name, color: leafNew.color } as BuildingCommand] : [],
    transform,
    allowed: [`${coll}:${p.targetId}`, ...(leafNew ? [`materials:${leafNew.id}`] : [])],
    expect: { kind: 'CUSTOM', measure },
    record: { bound: { frameId: pic?.frameId ?? p.frameId ?? '', box: f.box, ids: [p.targetId] }, ...(pic ? { source: { frameId: pic.frameId, sourceByteHash: pic.sourceByteHash, crop: f.box } } : {}) },
  }
}

/**
 * v3.55.3 SET_LINING (registry 1.8.0): a balcony's soffit or a gable frame's inner faces clad in a finish class the
 * elevations cannot show (a perspective does). The class's material is the appearance consumer's own; it is added to
 * the model when the model lacks it.
 */
function bindSetLining(ctx: Ctx, p: CorrectionProposal): Bound | Refusal {
  const m = ctx.model
  const f = p.patch ?? {}
  if (!f.material) return { status: 'INVALID', code: 'MISSING_FIELD', why: 'SET_LINING names no material' }
  if (f.picture === undefined || !f.box) return { status: 'NEEDS_EVIDENCE', code: 'NO_SOURCE_LOCATION', why: 'SET_LINING must say where a picture shows the lining (picture and box)' }
  const mat = CLASS_MATERIAL[f.material]
  if (!mat) return { status: 'INVALID', code: 'UNKNOWN_FINISH', why: `${f.material} has no material` }
  const balcony = m.balconies.find((b) => b.id === p.targetId)
  const panel = m.wallPanels.find((w) => w.id === p.targetId && w.role === 'GABLE_FRAME')
  // v3.55.5 (registry 1.10.0): a flat roof's edge band (its underside: a canopy's soffit) and one face of a wall (a
  // recess's return, a panel beside a glazing) — the face named OUTER or INNER, the whole face clad
  const roof = m.roofs.find((r) => r.id === p.targetId && r.edgeMembers?.fascia)
  // 1439: a deep band is a beam of its own by then (`detachRoofBands`); the roof it was read on still names it
  const beam = roof ? undefined : (bandBeamOf(m, p.targetId) ?? m.linearSolids.find((s) => s.id === p.targetId && s.role === 'BEAM'))
  const wall = m.walls.find((w) => w.id === p.targetId)
  if (!balcony && !panel && !roof && !beam && !wall) return { status: 'INVALID', code: 'UNKNOWN_TARGET', why: `${p.targetId} is not a balcony, a gable frame, a roof with an edge band or a wall of this revision` }
  if (wall && f.face !== 'OUTER' && f.face !== 'INNER') return { status: 'INVALID', code: 'MISSING_FIELD', why: 'SET_LINING on a wall names its face (OUTER or INNER)' }
  const regionId = wall ? `lining-${wall.id}-${String(f.face).toLowerCase()}` : ''
  const withMaterial = (x: CanonicalBuildingModel): CanonicalBuildingModel => (x.materials.some((q) => q.id === mat.id) ? x : { ...x, materials: [...x.materials, { id: mat.id, name: mat.name, color: mat.color }].sort((a, b) => (a.id < b.id ? -1 : 1)) })
  const transform = (x: CanonicalBuildingModel): CanonicalBuildingModel => {
    const y = withMaterial(x)
    if (balcony) return { ...y, balconies: y.balconies.map((b) => (b.id === p.targetId ? { ...b, soffitMaterialId: mat.id } : b)) }
    if (panel) return { ...y, wallPanels: y.wallPanels.map((w) => (w.id === p.targetId ? { ...w, liningMaterialId: mat.id } : w)) }
    if (roof) return { ...y, roofs: y.roofs.map((r) => (r.id === p.targetId && r.edgeMembers?.fascia ? { ...r, edgeMembers: { ...r.edgeMembers, fascia: { ...r.edgeMembers.fascia, soffitMaterialId: mat.id } } } : r)) }
    if (beam) return { ...y, linearSolids: y.linearSolids.map((s) => (s.id === beam.id ? { ...s, soffitMaterialId: mat.id } : s)) }
    const w = wall as Wall
    const L = r6(Math.hypot(w.end.x - w.start.x, w.end.z - w.start.z))
    const region = { id: regionId, hostId: w.id, face: f.face as 'OUTER' | 'INNER', rect: { a0: 0, a1: L, b0: 0, b1: r6(w.height) }, materialId: mat.id }
    return { ...y, surfaceRegions: [...y.surfaceRegions.filter((q) => q.id !== regionId), region].sort((a, b) => (a.id < b.id ? -1 : 1)) }
  }
  const measure = (working: CanonicalBuildingModel): { failure?: string; measure: NonNullable<PatchRecord['measure']> } => {
    const got = balcony
      ? working.balconies.find((b) => b.id === p.targetId)?.soffitMaterialId
      : panel
        ? working.wallPanels.find((w) => w.id === p.targetId)?.liningMaterialId
        : roof
          ? working.roofs.find((r) => r.id === p.targetId)?.edgeMembers?.fascia?.soffitMaterialId
          : beam
          ? working.linearSolids.find((s) => s.id === beam.id)?.soffitMaterialId
          : working.surfaceRegions.find((q) => q.id === regionId)?.materialId
    const what = balcony || roof || beam ? 'underside' : panel ? 'inner faces' : `${String(f.face).toLowerCase()} face`
    return got === mat.id ? { measure: { builtKind: f.material, sourceVerified: null, why: `${p.targetId}'s ${what} in ${mat.id}, read from a picture by the consultant` } } : { failure: 'the lining is not on the element', measure: { sourceVerified: false, why: 'not applied' } }
  }
  const pic = pictureOf(ctx, p, f.picture)
  return {
    commands: [],
    transform,
    allowed: [balcony ? `balconies:${p.targetId}` : panel ? `wallPanels:${p.targetId}` : roof ? `roofs:${p.targetId}` : beam ? `linearSolids:${beam.id}` : `surfaceRegions:${regionId}`, `materials:${mat.id}`],
    expect: { kind: 'CUSTOM', measure },
    record: { bound: { frameId: pic?.frameId ?? p.frameId ?? '', box: f.box, ids: [p.targetId] }, ...(pic ? { source: { frameId: pic.frameId, sourceByteHash: pic.sourceByteHash, crop: f.box } } : {}) },
  }
}

/**
 * v3.60.0 SET_ROOF_MODULE (registry 1.12.0; OWNER: "API powie, że tu jest lukarna, a dach wie, że ma łaty, krokwie"):
 * how a pitched roof is built and which of its edges are finished, as a picture shows it. The module's members and
 * their sizes are the catalogue's (`ROOF_ASSEMBLY_CATALOGUE`) and the compiler lays them; the reader states only the
 * module and whether sheet metal closes the verge and the ridge. A flat roof, or one thinner than its rafters, refuses.
 */
function bindSetRoofModule(ctx: Ctx, p: CorrectionProposal): Bound | Refusal {
  const m = ctx.model
  const f = p.patch ?? {}
  const roof = m.roofs.find((x) => x.id === p.targetId)
  // Stage R (executor 1.14.0): a roof of planes — named by its id or by one of its planes — takes the module as one roof
  const planes = roof ? undefined : m.assemblies.find((a) => a.kind === 'ROOF' && (a.id === p.targetId || a.planeIds.includes(p.targetId)))
  if (!roof && !(planes && planes.kind === 'ROOF')) return { status: 'INVALID', code: 'UNKNOWN_TARGET', why: `${p.targetId} is not a roof of this revision` }
  if (f.picture === undefined || !f.box) return { status: 'NEEDS_EVIDENCE', code: 'NO_SOURCE_LOCATION', why: 'SET_ROOF_MODULE must say where a picture shows the roof (picture and box)' }
  if (!roof) return bindPlaneRoofModule(ctx, p, (planes as { id: string }).id)
  if (!f.roofModule) return { status: 'INVALID', code: 'MISSING_FIELD', why: 'SET_ROOF_MODULE names no module' }
  const spec = ROOF_ASSEMBLY_CATALOGUE[f.roofModule]
  if (!spec) return { status: 'INVALID', code: 'UNKNOWN_MODULE', why: `${f.roofModule} is not a roof module of the catalogue` }
  if (roof.kind === 'FLAT' || roof.pitchDeg < ROOF_ASSEMBLY_MIN_PITCH_DEG) return { status: 'INVALID', code: 'NOT_PITCHED', why: `${roof.id} is not a pitched roof (${roof.kind}, ${roof.pitchDeg}°): a tiled module is not for it` }
  if (roof.thickness < spec.rafter.depth) return { status: 'INVALID', code: 'OUT_OF_RANGE', why: `${roof.id} is ${roof.thickness} m deep, less than the module's ${spec.rafter.depth} m rafters` }
  const verge = f.verge ?? (roof.assembly ? (roof.assembly.verge ? 'FLASHING' : 'NONE') : 'FLASHING')
  const ridge = f.ridge ?? (roof.assembly ? (roof.assembly.ridge ? 'CAPPING' : 'NONE') : 'CAPPING')
  const assembly = {
    module: spec.module,
    rafter: { ...spec.rafter },
    batten: { ...spec.batten },
    covering: { ...spec.covering },
    ...(verge === 'FLASHING' ? { verge: { ...spec.verge } } : {}),
    ...(ridge === 'CAPPING' ? { ridge: { ...spec.ridge } } : {}),
  }
  const transform = (x: CanonicalBuildingModel): CanonicalBuildingModel => ({ ...x, roofs: x.roofs.map((q) => (q.id === roof.id ? { ...q, assembly } : q)) })
  const measure = (working: CanonicalBuildingModel): { failure?: string; measure: NonNullable<PatchRecord['measure']> } => {
    const got = working.roofs.find((q) => q.id === roof.id)?.assembly
    const ok = got && got.module === spec.module && !!got.verge === (verge === 'FLASHING') && !!got.ridge === (ridge === 'CAPPING')
    return ok ? { measure: { builtKind: spec.module, sourceVerified: null, why: `${roof.id}: ${spec.module}, verge ${verge}, ridge ${ridge}, read from a picture by the consultant` } } : { failure: 'the roof does not carry the module that was set', measure: { sourceVerified: false, why: 'not applied' } }
  }
  const pic = pictureOf(ctx, p, f.picture)
  return {
    commands: [],
    transform,
    allowed: [`roofs:${roof.id}`],
    expect: { kind: 'CUSTOM', measure },
    record: { bound: { frameId: pic?.frameId ?? p.frameId ?? '', box: f.box, ids: [p.targetId] }, ...(pic ? { source: { frameId: pic.frameId, sourceByteHash: pic.sourceByteHash, crop: f.box } } : {}) },
  }
}

/** Stage R: SET_ROOF_MODULE on a roof of planes (a ROOF assembly): the module, with a valley lining where the roof has valleys. */
function bindPlaneRoofModule(ctx: Ctx, p: CorrectionProposal, roofId: string): Bound | Refusal {
  const m = ctx.model
  const f = p.patch ?? {}
  const roof = m.assemblies.find((a) => a.kind === 'ROOF' && a.id === roofId)
  if (!roof || roof.kind !== 'ROOF') return { status: 'INVALID', code: 'UNKNOWN_TARGET', why: `${roofId} is not a roof of this revision` }
  if (!f.roofModule) return { status: 'INVALID', code: 'MISSING_FIELD', why: 'SET_ROOF_MODULE names no module' }
  const spec = ROOF_ASSEMBLY_CATALOGUE[f.roofModule]
  if (!spec) return { status: 'INVALID', code: 'UNKNOWN_MODULE', why: `${f.roofModule} is not a roof module of the catalogue` }
  const planes = m.roofPlanes.filter((x) => roof.planeIds.includes(x.id))
  if (planes.some((x) => x.pitchDeg < ROOF_ASSEMBLY_MIN_PITCH_DEG)) return { status: 'INVALID', code: 'NOT_PITCHED', why: `${roof.id} has a plane flatter than ${ROOF_ASSEMBLY_MIN_PITCH_DEG}°: a tiled module is not for it` }
  if (planes.some((x) => x.thickness < spec.rafter.depth)) return { status: 'INVALID', code: 'OUT_OF_RANGE', why: `${roof.id} has a plane thinner than the module's ${spec.rafter.depth} m rafters` }
  const verge = f.verge ?? (roof.module ? (roof.module.verge ? 'FLASHING' : 'NONE') : 'FLASHING')
  const ridge = f.ridge ?? (roof.module ? (roof.module.ridge ? 'CAPPING' : 'NONE') : 'CAPPING')
  const valleys = m.roofEdges.some((e) => e.kind === 'VALLEY' && roof.edgeIds.includes(e.id))
  const module = { module: spec.module, rafter: { ...spec.rafter }, batten: { ...spec.batten }, covering: { ...spec.covering }, ...(verge === 'FLASHING' ? { verge: { ...spec.verge } } : {}), ...(ridge === 'CAPPING' ? { ridge: { ...spec.ridge } } : {}), ...(valleys ? { valley: roof.module?.valley ?? { ...ROOF_VALLEY_FLASHING } } : {}) }
  const transform = (x: CanonicalBuildingModel): CanonicalBuildingModel => ({ ...x, assemblies: x.assemblies.map((q) => (q.id === roof.id && q.kind === 'ROOF' ? { ...q, module } : q)) })
  const measure = (working: CanonicalBuildingModel): { failure?: string; measure: NonNullable<PatchRecord['measure']> } => {
    const got = working.assemblies.find((q) => q.id === roof.id)
    const mod = got && got.kind === 'ROOF' ? got.module : undefined
    const ok = mod && mod.module === spec.module && !!mod.verge === (verge === 'FLASHING') && !!mod.ridge === (ridge === 'CAPPING')
    return ok ? { measure: { builtKind: spec.module, sourceVerified: null, why: `${roof.id} (a roof of ${planes.length} planes): ${spec.module}, verge ${verge}, ridge ${ridge}, read from a picture by the consultant` } } : { failure: 'the roof does not carry the module that was set', measure: { sourceVerified: false, why: 'not applied' } }
  }
  const pic = pictureOf(ctx, p, f.picture)
  return { commands: [], transform, allowed: [`assemblies:${roof.id}`], expect: { kind: 'CUSTOM', measure }, record: { bound: { frameId: pic?.frameId ?? p.frameId ?? '', box: f.box, ids: [p.targetId] }, ...(pic ? { source: { frameId: pic.frameId, sourceByteHash: pic.sourceByteHash, crop: f.box } } : {}) } }
}

/**
 * v3.55.4 SET_TERRACE (registry 1.9.0; OWNER: "API podaje wymiar i współrzędne tarasu, analizator modułowo tworzy
 * wszystko"): a terrace's surface, the size of its covering's pieces and its depth from its host wall. The covering
 * itself is the module the compiler lays piece by piece (`Terrace.cover`); a size not stated keeps the catalogue's.
 * The depth moves the edge opposite the host wall of a rectangular, axis-aligned terrace; any other shape refuses it.
 */
function bindSetTerrace(ctx: Ctx, p: CorrectionProposal): Bound | Refusal {
  const m = ctx.model
  const f = p.patch ?? {}
  const t = m.terraces.find((x) => x.id === p.targetId)
  if (!t) return { status: 'INVALID', code: 'UNKNOWN_TARGET', why: `${p.targetId} is not a terrace of this revision` }
  if (f.picture === undefined || !f.box) return { status: 'NEEDS_EVIDENCE', code: 'NO_SOURCE_LOCATION', why: 'SET_TERRACE must say where a picture shows the terrace (picture and box)' }
  if (!f.surface && f.pieceWidth === undefined && f.pieceLength === undefined && f.depth === undefined) return { status: 'INVALID', code: 'MISSING_FIELD', why: 'SET_TERRACE states nothing to set' }
  for (const [k, v, lo, hi] of [['pieceWidth', f.pieceWidth, 0.05, 1.2], ['pieceLength', f.pieceLength, 0.1, 6], ['depth', f.depth, 0.5, 12]] as const) {
    if (v !== undefined && !(v >= lo && v <= hi)) return { status: 'INVALID', code: 'OUT_OF_RANGE', why: `${k} ${v} m is outside ${lo}..${hi} m` }
  }
  let polygon = t.polygon
  if (f.depth !== undefined) {
    const xs = t.polygon.map((q) => q.x)
    const zs = t.polygon.map((q) => q.z)
    const [x0, x1, z0, z1] = [Math.min(...xs), Math.max(...xs), Math.min(...zs), Math.max(...zs)]
    const rect = t.polygon.length === 4 && t.polygon.every((q) => (Math.abs(q.x - x0) < 1e-6 || Math.abs(q.x - x1) < 1e-6) && (Math.abs(q.z - z0) < 1e-6 || Math.abs(q.z - z1) < 1e-6))
    const host = m.walls.find((w) => w.id === t.hostWallIds?.[0])
    if (!rect || !host) return { status: 'INVALID', code: 'NOT_RECTANGULAR', why: `${t.id} is not a rectangle against one stated wall: its depth cannot be set` }
    const d = f.depth
    if (Math.abs(host.start.z - host.end.z) < 1e-6) {
      const near = Math.abs(z0 - host.start.z) <= Math.abs(z1 - host.start.z) ? z0 : z1
      const far = near === z0 ? r6(z0 + d) : r6(z1 - d)
      polygon = t.polygon.map((q) => (Math.abs(q.z - near) < 1e-6 ? q : { x: q.x, z: far }))
    } else if (Math.abs(host.start.x - host.end.x) < 1e-6) {
      const near = Math.abs(x0 - host.start.x) <= Math.abs(x1 - host.start.x) ? x0 : x1
      const far = near === x0 ? r6(x0 + d) : r6(x1 - d)
      polygon = t.polygon.map((q) => (Math.abs(q.x - near) < 1e-6 ? q : { x: far, z: q.z }))
    } else return { status: 'INVALID', code: 'NOT_RECTANGULAR', why: `${t.id}'s wall is not on a plan axis` }
  }
  const surface = f.surface ?? t.surface
  const kind = surface === 'DECK' ? 'BOARDS' : surface === 'PAVED' ? 'SLABS' : undefined
  const base = kind ? { ...TERRACE_COVER_DEFAULT[kind], along: t.cover?.along ?? 'X' } : undefined
  const cover = base ? { ...base, ...(t.cover && t.cover.kind === kind ? t.cover : {}), ...(f.pieceWidth !== undefined ? { width: r6(f.pieceWidth) } : {}), ...(f.pieceLength !== undefined ? { length: r6(f.pieceLength) } : {}) } : undefined
  const transform = (x: CanonicalBuildingModel): CanonicalBuildingModel => ({ ...x, terraces: x.terraces.map((q) => (q.id === t.id ? { ...q, surface, polygon, ...(cover ? { cover: { ...cover, kind: cover.kind } } : {}) } : q)) })
  const measure = (working: CanonicalBuildingModel): { failure?: string; measure: NonNullable<PatchRecord['measure']> } => {
    const got = working.terraces.find((q) => q.id === t.id)
    const ok = got && got.surface === surface && (!cover || (got.cover?.width === cover.width && got.cover?.length === cover.length))
    return ok ? { measure: { builtKind: surface, sourceVerified: null, why: `${t.id}: ${surface}${cover ? `, ${cover.kind} ${cover.width}×${cover.length} m` : ''}${f.depth !== undefined ? `, ${f.depth} m deep` : ''}, read from a picture by the consultant` } } : { failure: 'the terrace does not carry what was set', measure: { sourceVerified: false, why: 'not applied' } }
  }
  const pic = pictureOf(ctx, p, f.picture)
  return {
    commands: [],
    transform,
    allowed: [`terraces:${t.id}`],
    expect: { kind: 'CUSTOM', measure },
    record: { bound: { frameId: pic?.frameId ?? p.frameId ?? '', box: f.box, ids: [p.targetId] }, ...(pic ? { source: { frameId: pic.frameId, sourceByteHash: pic.sourceByteHash, crop: f.box } } : {}) },
  }
}

/**
 * H5 ADD_PERGOLA (registry 1.13.0, ADR-H5-3; OWNER: "ani drewnianej konstrukcji nie ma"): an open frame of members the
 * source shows in front of a wall — posts, a beam along its outer edge, a ledger on the wall and the beams between — that
 * the model lacked: the sketch reader named no PERGOLA, the reviewer reported it twice as UNSUPPORTED PERGOLA, while the
 * model package already holds pergola assemblies of linear solids. Built from TWO registered orthographic elevations:
 * `picture`/`box` face-on (its run along that side and the top of its beams) and `depthPicture`/`depthBox` an adjacent
 * side's elevation (how far it stands out). Its plan rectangle is the two pictures' own metres, never a size the reader
 * estimated. What no elevation states — the members' sections and the spacing of the beams between — is named a display
 * assumption on the elements (`PERGOLA_*`), and the posts' count is the reader's (two, one at each end, when not given).
 */
export const PERGOLA_POST_M = 0.14
export const PERGOLA_BEAM_HEIGHT_M = 0.22
export const PERGOLA_BEAM_WIDTH_M = 0.08
export const PERGOLA_RAFTER_SPACING_M = 0.6
/** H5: how far (m) a frame's end may be read past the face of a wall across its run and still be put on that face. */
export const PERGOLA_END_SNAP_M = 0.6
function bindAddPergola(ctx: Ctx, p: CorrectionProposal): Bound | Refusal {
  const m = ctx.model
  const f = p.patch ?? {}
  if (!finiteBox(f.box) || (f.depthPicture === undefined && !f.depthFrameId) || !finiteBox(f.depthBox)) return { status: 'NEEDS_EVIDENCE', code: 'NO_SOURCE_LOCATION', why: 'ADD_PERGOLA states the frame in an elevation that shows it face-on (picture, box) and in the elevation of an adjacent side that shows its depth (depthPicture, depthBox)' }
  const at = elevationOf(ctx, p, f.picture, 'HEIGHTS')
  if ('status' in at) return at
  // the depth's picture: by its number (a reviewer), or by its frame (the elevation reader's pairing, pergola-pairs.ts)
  const depthP = { ...p, frameId: f.depthFrameId }
  const second = elevationOf(ctx, depthP, f.depthPicture, 'ALONG')
  if ('status' in second) return second
  const { pic, view } = at
  const ax = alongAxis(view.side)
  if (alongAxis(second.view.side) === ax) return { status: 'INVALID', code: 'DEPTH_NOT_ACROSS', why: `picture ${second.pic.n} shows the ${second.view.side.toLowerCase()} side, parallel to the ${view.side.toLowerCase()} side: it cannot show the frame's depth` }
  const bx = ax === 'x' ? 'z' : 'x'
  const box = toFrame(pic, p, f.box)
  const box2 = toFrame(second.pic, depthP, f.depthBox as Box)
  if (!inPicture(pic, box) || !inPicture(second.pic, box2)) return { status: 'INVALID', code: 'OUT_OF_PICTURE', why: 'a box lies outside its picture' }
  const as = [alongOf(view.projection, box.x0), alongOf(view.projection, box.x1)]
  const cs = [alongOf(second.view.projection, box2.x0), alongOf(second.view.projection, box2.x1)]
  let [a0, a1] = [r6(Math.min(...as)), r6(Math.max(...as))]
  const [c0, c1] = [r6(Math.min(...cs)), r6(Math.max(...cs))]
  const ground = [...m.levels].sort((x, y) => x.elevation - y.elevation)[0]
  if (!ground) return { status: 'INVALID', code: 'NO_LEVEL', why: 'the model has no level' }
  // a frame between two bodies (the inner corner of an L) ends at the face of the wall across its run: an end read within
  // PERGOLA_END_SNAP_M of such a wall is put on its face (the first live pergola stood 0.29 m into the main body's wall and
  // was rolled back whole); a wall crossing further inside is the house, refused below as INSIDE_BUILDING
  const across = exteriorWalls(m).filter((w) => Math.abs(w.start[ax] - w.end[ax]) < 1e-6).filter((w) => {
    const lo = Math.min(w.start[bx], w.end[bx])
    const hi = Math.max(w.start[bx], w.end[bx])
    return (Math.min(hi, c1) - Math.max(lo, c0)) / (c1 - c0) >= 0.5 && w.start[ax] > a0 - 0.05 && w.start[ax] < a1 + 0.05
  })
  const snapped: string[] = []
  for (const w of across) {
    const at = w.start[ax]
    if (at - a0 <= PERGOLA_END_SNAP_M && at - a0 < a1 - at) { snapped.push(`${w.id}: start ${a0.toFixed(2)} → ${at.toFixed(2)} m`); a0 = r6(at) }
    else if (a1 - at <= PERGOLA_END_SNAP_M) { snapped.push(`${w.id}: end ${a1.toFixed(2)} → ${at.toFixed(2)} m`); a1 = r6(at) }
    else return { status: 'INVALID', code: 'INSIDE_BUILDING', why: `${w.id} crosses the frame's run at ${at.toFixed(2)} m (${a0.toFixed(2)}..${a1.toFixed(2)}): it would stand inside the house` }
  }
  const yTop = r6(yOf(view.projection, box.y0))
  const rise = yTop - ground.elevation
  if (!(a1 - a0 >= 1 && a1 - a0 <= 15)) return { status: 'INVALID', code: 'OUT_OF_RANGE', why: `the frame runs ${(a1 - a0).toFixed(2)} m along the ${view.side.toLowerCase()} side: not a pergola (1..15 m)` }
  if (!(c1 - c0 >= 0.8 && c1 - c0 <= 8)) return { status: 'INVALID', code: 'OUT_OF_RANGE', why: `the frame stands ${(c1 - c0).toFixed(2)} m deep on picture ${second.pic.n}: not a pergola (0.8..8 m)` }
  if (!(rise >= 2 && rise <= 4.5)) return { status: 'INVALID', code: 'OUT_OF_RANGE', why: `the top of its beams lands ${rise.toFixed(2)} m above the ground floor: not a pergola (2..4.5 m)` }
  // the edge against the house is the one away from the face-on side; the posts stand on the far edge
  const out = outward(view.side)
  const near = out > 0 ? c0 : c1
  const far = out > 0 ? c1 : c0
  const walls = exteriorWalls(m).filter((w) => Math.abs(w.start[bx] - w.end[bx]) < 1e-6)
  const overlap = (w: Wall): number => Math.max(0, Math.min(Math.max(w.start[ax], w.end[ax]), a1) - Math.max(Math.min(w.start[ax], w.end[ax]), a0)) / (a1 - a0)
  const host = walls.filter((w) => overlap(w) >= 0.5 && Math.abs(w.start[bx] - near) <= w.thickness + 0.4).sort((u, v) => Math.abs(u.start[bx] - near) - Math.abs(v.start[bx] - near))[0]
  if (!host) return { status: 'INVALID', code: 'NOT_AGAINST_HOUSE', why: `no exterior wall along ${a0.toFixed(2)}..${a1.toFixed(2)} m stands at its inner edge (${near.toFixed(2)} m): a frame seen face-on from the ${view.side.toLowerCase()} side and ${(c1 - c0).toFixed(2)} m deep does not meet the house there` }
  // H6: the host wall is where the inner edge is snapped (the ledger lies on its face): an inner edge read up to the host's
  // thickness and 0.4 m past that face is the host's line, never a wall 'inside' the frame (live run 3 lost the garden pergola so)
  const inside = walls.find((w) => overlap(w) > 0.2 && Math.abs(w.start[bx] - host.start[bx]) > 0.05 && w.start[bx] - c0 > 0.2 && c1 - w.start[bx] > 0.2)
  if (inside) return { status: 'INVALID', code: 'INSIDE_BUILDING', why: `${inside.id} runs through the frame's plan (${c0.toFixed(2)}..${c1.toFixed(2)} m): it would stand inside the house` }
  // one frame seen again (the other orientation of the same pair, a second reader) is that frame: a pergola whose posts
  // stand within this rectangle is not doubled
  const lo = { u: a0, c: c0 }
  const hi = { u: a1, c: c1 }
  const clash = m.assemblies.find((x) => x.kind === 'PERGOLA' && x.postIds.some((pid) => { const q = m.linearSolids.find((s2) => s2.id === pid); return !!q && q.start[ax] >= lo.u - 0.3 && q.start[ax] <= hi.u + 0.3 && q.start[bx] >= lo.c - 0.3 && q.start[bx] <= hi.c + 0.3 }))
  if (clash) return { status: 'DUPLICATE', code: 'PERGOLA_ALREADY_THERE', why: `${clash.id} already stands there: a pergola is not doubled` }
  const id = `pergola-${view.side.toLowerCase()}-${stableShort(p.proposalId, (q) => m.assemblies.some((x) => x.id === q), `pergola-${view.side.toLowerCase()}-`)}`
  // what its members are is the reader's word; unstated, the model's facade-member material (named, not read)
  const cls = f.material ?? (m.materials.some((x) => x.id === 'mat-member') ? undefined : 'TIMBER')
  const matId = cls === undefined ? 'mat-member' : cls === 'DARK_RENDER' ? 'mat-render-dark' : cls === 'LIGHT_RENDER' ? 'mat-wall' : 'mat-timber'
  const matDef = cls ? CLASS_MATERIAL[cls as keyof typeof CLASS_MATERIAL] : undefined
  const newMaterial = !m.materials.some((x) => x.id === matId)
  const commands: BuildingCommand[] = []
  if (newMaterial) commands.push({ type: 'defineMaterial', id: matId, name: matDef?.name ?? 'Timber', color: matDef?.color ?? '#8a6a4f' })
  const assumed = (what: string) => ({ status: 'ASSUMED' as const, interpretation: `${what} of the pergola read from pictures ${pic.n} and ${second.pic.n}; its section is a display assumption`, properties: { width: 'ASSUMED' as const, depth: 'ASSUMED' as const } })
  const P3 = (u: number, c: number, y: number) => (ax === 'x' ? { x: r6(u), y: r6(y), z: r6(c) } : { x: r6(c), y: r6(y), z: r6(u) })
  const P2 = (u: number, c: number) => (ax === 'x' ? { x: r6(u), z: r6(c) } : { x: r6(c), z: r6(u) })
  const postC = far - out * (PERGOLA_POST_M / 2)
  const nPosts = Math.max(2, Math.min(8, Math.round(f.posts ?? 2)))
  const postIds: string[] = []
  for (let k = 0; k < nPosts; k += 1) {
    const u = a0 + PERGOLA_POST_M / 2 + ((a1 - a0 - PERGOLA_POST_M) * k) / (nPosts - 1)
    const pid = `${id}-post-${k}`
    postIds.push(pid)
    commands.push({ type: 'createColumn', id: pid, levelId: ground.id, role: 'PERGOLA_POST', base: P2(u, postC), baseOffset: 0, height: r6(rise - PERGOLA_BEAM_HEIGHT_M), width: PERGOLA_POST_M, depth: PERGOLA_POST_M, materialId: matId, evidence: { status: 'SOURCE_DERIVED', interpretation: `a post of the pergola: its place along the side from picture ${pic.n}, the frame's outer edge from picture ${second.pic.n}${f.posts === undefined ? '; two posts, one at each end (no count stated)' : `; ${nPosts} posts as the picture shows`}`, properties: { width: 'ASSUMED', depth: 'ASSUMED' } } })
  }
  const yBeam = r6(ground.elevation + rise - PERGOLA_BEAM_HEIGHT_M / 2)
  const beamId = `${id}-beam`
  const ledgerId = `${id}-ledger`
  // the ledger lies against the host wall's face (the ring line is the outer face): the inner edge read on the picture
  // is snapped to it — within the wall's thickness and 0.4 m, which is how the host was found
  const ledgerC = host.start[bx] + out * (PERGOLA_BEAM_WIDTH_M / 2)
  commands.push({ type: 'createBeam', id: beamId, levelId: ground.id, role: 'PERGOLA_BEAM', start: P3(a0, postC, yBeam), end: P3(a1, postC, yBeam), width: PERGOLA_BEAM_HEIGHT_M, depth: PERGOLA_BEAM_WIDTH_M, materialId: matId, evidence: assumed('the outer beam') })
  commands.push({ type: 'createBeam', id: ledgerId, levelId: ground.id, role: 'PERGOLA_BEAM', start: P3(a0, ledgerC, yBeam), end: P3(a1, ledgerC, yBeam), width: PERGOLA_BEAM_HEIGHT_M, depth: PERGOLA_BEAM_WIDTH_M, hostId: host.id, materialId: matId, evidence: assumed('the ledger on the wall') })
  // the beams between lie ON the outer beam and the ledger, from one to the other
  const rafterIds: string[] = []
  const nR = Math.max(2, Math.floor((a1 - a0 - PERGOLA_BEAM_WIDTH_M) / PERGOLA_RAFTER_SPACING_M) + 1)
  const rH = r6(PERGOLA_BEAM_HEIGHT_M * 0.7)
  const yR = r6(ground.elevation + rise + rH / 2)
  for (let k = 0; k < nR; k += 1) {
    const u = a0 + PERGOLA_BEAM_WIDTH_M / 2 + ((a1 - a0 - PERGOLA_BEAM_WIDTH_M) * k) / (nR - 1)
    const rid = `${id}-rafter-${k}`
    rafterIds.push(rid)
    commands.push({ type: 'createBeam', id: rid, levelId: ground.id, role: 'PERGOLA_BEAM', start: P3(u, ledgerC - out * (PERGOLA_BEAM_WIDTH_M / 2), yR), end: P3(u, postC + out * (PERGOLA_POST_M / 2), yR), width: rH, depth: r6(PERGOLA_BEAM_WIDTH_M * 0.6), materialId: matId, evidence: { ...assumed('a beam between'), interpretation: `a beam between of the pergola read from pictures ${pic.n} and ${second.pic.n}; laid every ${PERGOLA_RAFTER_SPACING_M} m and its section are display assumptions (not read)` } })
  }
  commands.push({ type: 'createAssembly', assembly: { id, kind: 'PERGOLA', hostIds: [host.id], quality: 'PARTIAL', missing: ["the members' sections and the spacing of the beams between are display assumptions"], postIds, primaryBeamIds: [beamId, ledgerId], secondaryBeamIds: rafterIds, coverage: 'OPEN', evidence: { status: 'SOURCE_DERIVED', interpretation: `a pergola seen face-on on picture ${pic.n} (${view.side.toLowerCase()} side) and end-on on picture ${second.pic.n} (${second.view.side.toLowerCase()} side), against ${host.id}` } } } as BuildingCommand)
  const all = [...postIds, beamId, ledgerId, ...rafterIds]
  const measure = (working: CanonicalBuildingModel): { failure?: string; measure: NonNullable<PatchRecord['measure']> } => {
    const a = working.assemblies.find((x) => x.id === id)
    const got = all.filter((k) => working.linearSolids.some((q) => q.id === k)).length
    return a && got === all.length ? { measure: { builtKind: 'PERGOLA', sourceVerified: null, why: `${id}: ${nPosts} posts, a beam, a ledger on ${host.id} and ${nR} beams between, ${(a1 - a0).toFixed(2)} × ${(c1 - c0).toFixed(2)} m, its beams' top ${rise.toFixed(2)} m above the floor — read by the consultant from two registered elevations` } } : { failure: 'the pergola was not built whole', measure: { sourceVerified: false, why: 'not applied' } }
  }
  return {
    commands,
    allowed: [`assemblies:${id}`, ...all.map((k) => `linearSolids:${k}`), ...(newMaterial ? [`materials:${matId}`] : [])],
    expect: { kind: 'CUSTOM', measure },
    record: { bound: { frameId: view.frameId, side: view.side, box, hostId: host.id, ids: [id], values: { a0, a1, c0, c1, top: yTop }, ...(snapped.length > 0 ? { snapped } : {}) }, source: { frameId: pic.frameId, sourceByteHash: pic.sourceByteHash, crop: box } },
  }
}

/**
 * H6 ADD_SLAT_SCREEN (registry 1.14.0, ADR-H6-2; OWNER on the second house: "sprawdź, czego brakuje"): a screen of
 * vertical slats standing free beside the house — closing the side of an entrance recess, screening a terrace. Stage H5's
 * reader named it in words ("a slatted timber screen between posts closing the side of the entrance recess") and, with
 * no operation for it, stated it as a PERGOLA: posts and beams overhead where the source draws upright slats. Built from
 * two registered orthographic elevations: `picture`/`box` face-on (its run along that side, the slats' top and foot) and
 * `depthPicture`/`depthBox` the adjacent side's elevation, where it is seen end-on (where across it stands). A screen
 * whose end-on place takes in the face line of an exterior wall parallel to it stands IN that line (it closes the recess
 * in the facade's line). The slats' count is the reader's (`slats`, counted on the face-on picture); unstated, a slat
 * every SLAT_SCREEN_SPACING_M — an assumption named on every member, as are the sections.
 */
export const SLAT_SCREEN_SLAT_WIDTH_M = 0.05
export const SLAT_SCREEN_SLAT_DEPTH_M = 0.08
export const SLAT_SCREEN_SPACING_M = 0.15
export const SLAT_SCREEN_POST_M = 0.12
/** H6: how far (m) the end-on place may lie from a parallel wall's face line and the screen still stand in that line. */
export const SLAT_SCREEN_LINE_SNAP_M = 0.3
function bindAddSlatScreen(ctx: Ctx, p: CorrectionProposal): Bound | Refusal {
  const m = ctx.model
  const f = p.patch ?? {}
  if (!finiteBox(f.box) || f.depthPicture === undefined || !finiteBox(f.depthBox)) return { status: 'NEEDS_EVIDENCE', code: 'NO_SOURCE_LOCATION', why: 'ADD_SLAT_SCREEN states the screen in an elevation that shows it face-on (picture, box) and in the elevation of an adjacent side where it is seen end-on (depthPicture, depthBox)' }
  const at = elevationOf(ctx, p, f.picture, 'HEIGHTS')
  if ('status' in at) return at
  const second = elevationOf(ctx, p, f.depthPicture, 'ALONG')
  if ('status' in second) return second
  const { pic, view } = at
  const ax = alongAxis(view.side)
  if (alongAxis(second.view.side) === ax) return { status: 'INVALID', code: 'DEPTH_NOT_ACROSS', why: `picture ${second.pic.n} shows the ${second.view.side.toLowerCase()} side, parallel to the ${view.side.toLowerCase()} side: it cannot show where across the screen stands` }
  const bx = ax === 'x' ? 'z' : 'x'
  const box = toFrame(pic, p, f.box)
  const box2 = toFrame(second.pic, p, f.depthBox as Box)
  if (!inPicture(pic, box) || !inPicture(second.pic, box2)) return { status: 'INVALID', code: 'OUT_OF_PICTURE', why: 'a box lies outside its picture' }
  const as = [alongOf(view.projection, box.x0), alongOf(view.projection, box.x1)]
  const cs = [alongOf(second.view.projection, box2.x0), alongOf(second.view.projection, box2.x1)]
  const [a0, a1] = [r6(Math.min(...as)), r6(Math.max(...as))]
  const [c0, c1] = [r6(Math.min(...cs)), r6(Math.max(...cs))]
  const ground = [...m.levels].sort((x, y) => x.elevation - y.elevation)[0]
  if (!ground) return { status: 'INVALID', code: 'NO_LEVEL', why: 'the model has no level' }
  const yTop = r6(yOf(view.projection, box.y0))
  const yFoot = r6(Math.max(ground.elevation, yOf(view.projection, box.y1)))
  if (!(a1 - a0 >= 0.4 && a1 - a0 <= 12)) return { status: 'INVALID', code: 'OUT_OF_RANGE', why: `the screen runs ${(a1 - a0).toFixed(2)} m along the ${view.side.toLowerCase()} side: not a slat screen (0.4..12 m)` }
  if (!(yTop - yFoot >= 0.8 && yTop - ground.elevation <= 4.5)) return { status: 'INVALID', code: 'OUT_OF_RANGE', why: `its slats stand from ${yFoot.toFixed(2)} to ${yTop.toFixed(2)} m: not a slat screen (at least 0.8 m tall, its top at most 4.5 m above the ground floor)` }
  if (!(c1 - c0 <= 1.5)) return { status: 'INVALID', code: 'OUT_OF_RANGE', why: `seen end-on on picture ${second.pic.n} it takes ${(c1 - c0).toFixed(2)} m across: a screen is thin (at most 1.5 m read across, a slat's depth built)` }
  // the plane: in the face line of a parallel exterior wall the end-on place takes in; otherwise the place's middle
  const parallel = exteriorWalls(m).filter((w) => Math.abs(w.start[bx] - w.end[bx]) < 1e-6)
  const line = parallel.map((w) => w.start[bx]).filter((v) => v >= c0 - SLAT_SCREEN_LINE_SNAP_M && v <= c1 + SLAT_SCREEN_LINE_SNAP_M).sort((u, v) => Math.abs(u - (c0 + c1) / 2) - Math.abs(v - (c0 + c1) / 2))[0]
  const plane = r6(line ?? (c0 + c1) / 2)
  // it stands outside the house: no ring holds a point of its line
  const rings = m.wallRings.map((r) => r.wallIds.map((id) => m.walls.find((w) => w.id === id)).filter((w): w is Wall => !!w).map((w) => w.start))
  const insideRing = (x: number, z: number): boolean => rings.some((poly) => {
    let c = false
    for (let i = 0, j = poly.length - 1; i < poly.length; j = i++) if (poly[i].z > z !== poly[j].z > z && x < ((poly[j].x - poly[i].x) * (z - poly[i].z)) / (poly[j].z - poly[i].z) + poly[i].x) c = !c
    return c
  })
  const P2 = (u: number, c: number) => (ax === 'x' ? { x: r6(u), z: r6(c) } : { x: r6(c), z: r6(u) })
  const out = outward(view.side)
  const probe = plane - out * (SLAT_SCREEN_SLAT_DEPTH_M / 2)
  const samples = [0.1, 0.3, 0.5, 0.7, 0.9].map((k) => P2(a0 + (a1 - a0) * k, probe))
  if (samples.some((q) => insideRing(q.x, q.z))) return { status: 'INVALID', code: 'INSIDE_BUILDING', why: `the screen's line at ${plane.toFixed(2)} m, ${a0.toFixed(2)}..${a1.toFixed(2)} m along, lies inside the house` }
  const near = parallel.concat(exteriorWalls(m)).some((w) => {
    const lo = Math.min(w.start[ax], w.end[ax]) - 3
    const hi = Math.max(w.start[ax], w.end[ax]) + 3
    const clo = Math.min(w.start[bx], w.end[bx]) - 3
    const chi = Math.max(w.start[bx], w.end[bx]) + 3
    return a1 > lo && a0 < hi && plane > clo && plane < chi
  })
  if (!near) return { status: 'INVALID', code: 'NOT_AT_HOUSE', why: 'no exterior wall stands within 3 m of the screen' }
  const clash = m.assemblies.find((x) => x.kind === 'FACADE' && x.memberIds.some((mid) => { const q = m.linearSolids.find((s2) => s2.id === mid); return !!q && q.start[ax] >= a0 - 0.2 && q.start[ax] <= a1 + 0.2 && Math.abs(q.start[bx] - plane) <= 0.3 }))
  if (clash) return { status: 'DUPLICATE', code: 'SCREEN_ALREADY_THERE', why: `${clash.id} already stands there: a screen is not doubled` }
  const id = `screen-${view.side.toLowerCase()}-${stableShort(p.proposalId, (q) => m.assemblies.some((x) => x.id === q), `screen-${view.side.toLowerCase()}-`)}`
  const cls = f.material ?? 'TIMBER'
  const matDef = CLASS_MATERIAL[cls]
  if (!matDef) return { status: 'INVALID', code: 'UNKNOWN_MATERIAL', why: `${cls} is no finish class` }
  const matId = matDef.id
  const newMaterial = !m.materials.some((x) => x.id === matId)
  const nPosts = Math.max(0, Math.min(4, Math.round(f.posts ?? 0)))
  const inner0 = a0 + (nPosts >= 1 ? SLAT_SCREEN_POST_M : 0)
  const inner1 = a1 - (nPosts >= 2 ? SLAT_SCREEN_POST_M : 0)
  const counted = typeof f.slats === 'number' && f.slats >= 2 && f.slats <= 80
  const nSlats = counted ? Math.round(f.slats as number) : Math.max(2, Math.floor((inner1 - inner0 - SLAT_SCREEN_SLAT_WIDTH_M) / SLAT_SCREEN_SPACING_M) + 1)
  if ((inner1 - inner0) / nSlats < SLAT_SCREEN_SLAT_WIDTH_M * 1.2) return { status: 'INVALID', code: 'OUT_OF_RANGE', why: `${nSlats} slats of ${SLAT_SCREEN_SLAT_WIDTH_M} m do not fit apart in ${(inner1 - inner0).toFixed(2)} m` }
  const c = r6(plane - out * (SLAT_SCREEN_SLAT_DEPTH_M / 2))
  const commands: BuildingCommand[] = []
  if (newMaterial) commands.push({ type: 'defineMaterial', id: matId, name: matDef.name, color: matDef.color })
  const memberIds: string[] = []
  const slatIds: string[] = []
  const sizeWhy = 'its section is a display assumption'
  for (let k = 0; k < nPosts && k < 2; k += 1) {
    const u = k === 0 ? a0 + SLAT_SCREEN_POST_M / 2 : a1 - SLAT_SCREEN_POST_M / 2
    const pid = `${id}-post-${k}`
    memberIds.push(pid)
    commands.push({ type: 'createColumn', id: pid, levelId: ground.id, role: 'POST', base: P2(u, c), baseOffset: r6(yFoot - ground.elevation), height: r6(yTop - yFoot), width: SLAT_SCREEN_POST_M, depth: SLAT_SCREEN_POST_M, materialId: matId, evidence: { status: 'SOURCE_DERIVED', interpretation: `a post at an end of the slat screen: its place from pictures ${pic.n} and ${second.pic.n}; ${sizeWhy}`, properties: { width: 'ASSUMED', depth: 'ASSUMED' } } } as BuildingCommand)
  }
  for (let k = 0; k < nSlats; k += 1) {
    const u = nSlats === 1 ? (inner0 + inner1) / 2 : inner0 + SLAT_SCREEN_SLAT_WIDTH_M / 2 + ((inner1 - inner0 - SLAT_SCREEN_SLAT_WIDTH_M) * k) / (nSlats - 1)
    const sid = `${id}-slat-${k}`
    memberIds.push(sid)
    slatIds.push(sid)
    commands.push({ type: 'createColumn', id: sid, levelId: ground.id, role: 'POST', base: P2(u, c), baseOffset: r6(yFoot - ground.elevation), height: r6(yTop - yFoot), width: ax === 'x' ? SLAT_SCREEN_SLAT_WIDTH_M : SLAT_SCREEN_SLAT_DEPTH_M, depth: ax === 'x' ? SLAT_SCREEN_SLAT_DEPTH_M : SLAT_SCREEN_SLAT_WIDTH_M, materialId: matId, evidence: { status: counted ? 'SOURCE_DERIVED' : 'ASSUMED', interpretation: `a slat of the screen read from pictures ${pic.n} and ${second.pic.n}; ${counted ? `${nSlats} slats as the picture shows` : `one every ${SLAT_SCREEN_SPACING_M} m (no count stated: assumed)`}; ${sizeWhy}`, properties: { width: 'ASSUMED', depth: 'ASSUMED' } } } as BuildingCommand)
  }
  const host = parallel.filter((w) => {
    const lo = Math.min(w.start[ax], w.end[ax])
    const hi = Math.max(w.start[ax], w.end[ax])
    return Math.min(hi, a1) - Math.max(lo, a0) > -3
  }).sort((u, v) => Math.abs(u.start[bx] - plane) - Math.abs(v.start[bx] - plane))[0] ?? exteriorWalls(m)[0]
  if (!host) return { status: 'INVALID', code: 'NOT_AT_HOUSE', why: 'the model has no exterior wall' }
  commands.push({ type: 'createAssembly', assembly: { id, name: 'Slat screen', kind: 'FACADE', side: view.side, wallIds: [host.id], openingIds: [], memberIds, regionIds: [], hostIds: [host.id], quality: 'PARTIAL', missing: ["the slats' and posts' sections are display assumptions"], evidence: { status: 'SOURCE_DERIVED', interpretation: `a screen of vertical slats seen face-on on picture ${pic.n} (${view.side.toLowerCase()} side) and end-on on picture ${second.pic.n} (${second.view.side.toLowerCase()} side)${line !== undefined ? ', standing in the face line of the wall beside it' : ''}` } } } as BuildingCommand)
  // a slat is no post of the structure: the members are restated as what they are (a column command lays them upright)
  const transform = (x: CanonicalBuildingModel): CanonicalBuildingModel => ({ ...x, linearSolids: x.linearSolids.map((q) => (slatIds.includes(q.id) ? { ...q, role: 'DECORATIVE' as const } : q)) })
  const measure = (working: CanonicalBuildingModel): { failure?: string; measure: NonNullable<PatchRecord['measure']> } => {
    const a = working.assemblies.find((x) => x.id === id)
    const got = memberIds.filter((k) => working.linearSolids.some((q) => q.id === k)).length
    return a && got === memberIds.length ? { measure: { builtKind: 'SLAT_SCREEN', sourceVerified: null, why: `${id}: ${nSlats} slats${nPosts > 0 ? ` and ${Math.min(nPosts, 2)} post(s)` : ''}, ${(a1 - a0).toFixed(2)} m along the ${view.side.toLowerCase()} side at ${plane.toFixed(2)} m, ${yFoot.toFixed(2)}..${yTop.toFixed(2)} m high — read by the consultant from two registered elevations` } } : { failure: 'the screen was not built whole', measure: { sourceVerified: false, why: 'not applied' } }
  }
  return {
    commands,
    transform,
    allowed: [`assemblies:${id}`, ...memberIds.map((k) => `linearSolids:${k}`), ...(newMaterial ? [`materials:${matId}`] : [])],
    expect: { kind: 'CUSTOM', measure },
    record: { bound: { frameId: view.frameId, side: view.side, box, hostId: host.id, ids: [id], values: { a0, a1, plane, top: yTop, foot: yFoot } }, source: { frameId: pic.frameId, sourceByteHash: pic.sourceByteHash, crop: box } },
  }
}

/**
 * H6 ADD_GABLE_FRAME (registry 1.14.0, ADR-H6-1): the thick frame edging a gable end — its legs down to the ground and
 * its band along the rakes, one plate standing proud of the gable — that the source draws and the model lacks. The first
 * showcase house got its frames from the plan (returns at the eaves, `unifyGableFrames`); the second house draws them
 * only on its elevations and renderings, and no reader was asked about them (stage H6 difference list). Stated on the
 * elevation that shows the gable face-on: `box` (the frame's outer outline: x0..x1 its legs' outer edges, y0 its apex,
 * y1 the legs' foot) and `innerBox` (what it frames: x0..x1 the legs' inner edges, y0 the band's inner apex). Its depth
 * proud of the wall is read end-on from an adjacent elevation when given (`depthPicture`/`depthBox`), else a display
 * assumption named on the panel. Its top follows the roof's pitch from the drawn apex; it stands in front of the
 * outermost wall face of that side under the roof, across the roof's whole width — a leg where no wall stands (beside a
 * recess) is the post that holds the roof's corner.
 */
export const GABLE_FRAME_DEPTH_ASSUMED_M = 0.25
function bindAddGableFrame(ctx: Ctx, p: CorrectionProposal): Bound | Refusal {
  const m = ctx.model
  const f = p.patch ?? {}
  if (!finiteBox(f.box) || !finiteBox(f.innerBox)) return { status: 'NEEDS_EVIDENCE', code: 'NO_SOURCE_LOCATION', why: "ADD_GABLE_FRAME states the frame's outer outline (box) and what it frames (innerBox) in the elevation that shows the gable face-on" }
  const at = elevationOf(ctx, p, f.picture, 'HEIGHTS')
  if ('status' in at) return at
  const { pic, view } = at
  const box = toFrame(pic, p, f.box)
  const inner = toFrame(pic, p, f.innerBox as Box)
  if (!inPicture(pic, box) || !inPicture(pic, inner)) return { status: 'INVALID', code: 'OUT_OF_PICTURE', why: 'a box lies outside its picture' }
  const ax = alongAxis(view.side)
  const ridgeAxis = ax === 'x' ? 'Z' : 'X'
  const end = view.side === 'FRONT' ? 'MIN_Z' : view.side === 'REAR' ? 'MAX_Z' : view.side === 'LEFT' ? 'MIN_X' : 'MAX_X'
  const pr = view.projection
  const us = [alongOf(pr, box.x0), alongOf(pr, box.x1)]
  const is = [alongOf(pr, inner.x0), alongOf(pr, inner.x1)]
  const [u0, u1] = [r6(Math.min(...us)), r6(Math.max(...us))]
  const [i0, i1] = [r6(Math.min(...is)), r6(Math.max(...is))]
  // the gable that faces this side and spans the frame: a GABLE roof of the model, or two roof planes meeting at a ridge
  // (a wing's roof stated as planes) — read only; the roof is not changed
  type Gable = { id: string; levelId: string; pitchDeg: number; cr: [number, number]; ridgeC: number; ridgeTop: number; covers: (x: number, z: number) => boolean; underside: (x: number, z: number) => number; edge: number }
  const gables: Gable[] = []
  for (const r of m.roofs) {
    if (r.kind !== 'GABLE' || r.ridgeAxis !== ridgeAxis) continue
    const g = roofGeometry(r, levelOf(m, r.levelId) as never)
    const cr: [number, number] = ax === 'x' ? [g.covered.minX, g.covered.maxX] : [g.covered.minZ, g.covered.maxZ]
    const ridgeC = (cr[0] + cr[1]) / 2
    const ridgeTop = ax === 'x' ? g.topAt(ridgeC, (g.covered.minZ + g.covered.maxZ) / 2) : g.topAt((g.covered.minX + g.covered.maxX) / 2, ridgeC)
    const edge = end === 'MIN_Z' ? g.covered.minZ : end === 'MAX_Z' ? g.covered.maxZ : end === 'MIN_X' ? g.covered.minX : g.covered.maxX
    gables.push({ id: r.id, levelId: r.levelId, pitchDeg: r.pitchDeg, cr, ridgeC, ridgeTop, covers: (x, z) => g.covers(x, z), underside: (x, z) => g.undersideAt(x, z), edge })
  }
  // two planes whose downslopes run along the side, away from each other, meeting at a ridge: a gable stated in planes
  const bxx = ax === 'x' ? 'z' : 'x'
  const along = (v: { x: number; z: number }): number => (ax === 'x' ? v.x : v.z)
  const planesAcross = m.roofPlanes.filter((q) => Math.abs(along(q.downslope)) > 0.99)
  for (const a of planesAcross) {
    for (const b of planesAcross) {
      if (a.id >= b.id || along(a.downslope) * along(b.downslope) > 0 || Math.abs(a.pitchDeg - b.pitchDeg) > 1) continue
      const span = (q: (typeof m.roofPlanes)[number]): [number, number] => [Math.min(...q.boundary.map((v) => along(v))), Math.max(...q.boundary.map((v) => along(v)))]
      const [a0s, a1s] = span(a)
      const [b0s, b1s] = span(b)
      const ridgeC = Math.abs(a1s - b0s) < 0.05 ? a1s : Math.abs(b1s - a0s) < 0.05 ? b1s : undefined
      if (ridgeC === undefined) continue
      const topOf = (q: (typeof m.roofPlanes)[number], x: number, z: number): number => q.datum.y - Math.tan((q.pitchDeg * Math.PI) / 180) * ((x - q.datum.x) * q.downslope.x + (z - q.datum.z) * q.downslope.z)
      const perpVals = [...a.boundary, ...b.boundary].map((v) => v[bxx])
      const edge = outward(view.side) > 0 ? Math.max(...perpVals) : Math.min(...perpVals)
      const mid = (Math.min(...perpVals) + Math.max(...perpVals)) / 2
      const ridgeTop = ax === 'x' ? topOf(a, ridgeC, mid) : topOf(a, mid, ridgeC)
      const inside = (q: (typeof m.roofPlanes)[number], x: number, z: number): boolean => {
        let c = false
        const poly = q.boundary
        for (let i = 0, j = poly.length - 1; i < poly.length; j = i++) if (poly[i].z > z !== poly[j].z > z && x < ((poly[j].x - poly[i].x) * (z - poly[i].z)) / (poly[j].z - poly[i].z) + poly[i].x) c = !c
        return c
      }
      gables.push({
        id: a.id,
        levelId: a.levelId,
        pitchDeg: a.pitchDeg,
        cr: [Math.min(a0s, b0s), Math.max(a1s, b1s)],
        ridgeC,
        ridgeTop,
        covers: (x, z) => inside(a, x, z) || inside(b, x, z),
        underside: (x, z) => Math.min(...[a, b].map((q) => topOf(q, x, z) - q.thickness / Math.cos((q.pitchDeg * Math.PI) / 180))),
        edge,
      })
    }
  }
  const overlapOf = (gb: Gable): number => Math.min(gb.cr[1], u1) - Math.max(gb.cr[0], u0)
  const namedPlane = m.roofPlanes.find((q) => q.id === p.targetId)
  const pool = gables.filter((gb) => !p.targetId || ![...m.roofs.map((r) => r.id), ...m.roofPlanes.map((q) => q.id)].includes(p.targetId) || gb.id === p.targetId || (namedPlane !== undefined && gables.some((x) => x === gb) && gb.id.startsWith(namedPlane.id.replace(/-(low|high)$/, ''))))
  const roofG = pool.filter((gb) => overlapOf(gb) >= 0.7 * (gb.cr[1] - gb.cr[0])).sort((a, b) => overlapOf(b) - overlapOf(a))[0]
  const named = m.roofs.find((r) => r.id === p.targetId)
  if (!roofG) return { status: 'INVALID', code: 'NOT_A_GABLE_END', why: `no gable roof of the model shows its gable to the ${view.side.toLowerCase()} side across ${u0.toFixed(2)}..${u1.toFixed(2)} m${named ? ` (${named.id} is ${named.kind}${named.ridgeAxis ? `, its ridge along ${named.ridgeAxis}` : ''})` : ''}` }
  const roof = { r: { id: roofG.id, levelId: roofG.levelId, pitchDeg: roofG.pitchDeg }, cr: roofG.cr }
  const level = levelOf(m, roof.r.levelId)
  const [cr0, cr1] = roof.cr
  if (u0 < cr0 - 0.6 || u1 > cr1 + 0.6) return { status: 'INVALID', code: 'OUT_OF_RANGE', why: `the frame ${u0.toFixed(2)}..${u1.toFixed(2)} m runs past the roof's width ${cr0.toFixed(2)}..${cr1.toFixed(2)} m by more than 0.6 m` }
  const legL = i0 - u0
  const legR = u1 - i1
  const pitch = (roof.r.pitchDeg * Math.PI) / 180
  const apex = r6(yOf(pr, box.y0))
  const innerApex = yOf(pr, inner.y0)
  const band = r6((apex - innerApex) * Math.cos(pitch))
  const foot = yOf(pr, box.y1)
  if (!(legL >= 0.08 && legL <= 1.5 && legR >= 0.08 && legR <= 1.5)) return { status: 'INVALID', code: 'OUT_OF_RANGE', why: `legs ${legL.toFixed(2)} and ${legR.toFixed(2)} m wide: not a frame's legs (0.08..1.5 m)` }
  if (!(band >= 0.08 && band <= 1.5)) return { status: 'INVALID', code: 'OUT_OF_RANGE', why: `a band ${band.toFixed(2)} m wide across the rake: not a frame's band (0.08..1.5 m)` }
  const ridgeC = roofG.ridgeC
  const ridgeTop = roofG.ridgeTop
  if (Math.abs(apex - ridgeTop) > 0.6) return { status: 'INVALID', code: 'APEX_NOT_THE_RIDGE', why: `the frame's apex lands ${apex.toFixed(2)} m above the floor, the roof's ridge ${ridgeTop.toFixed(2)} m: not this roof's gable (tolerance 0.6 m)` }
  if (Math.abs(foot - level.elevation) > 0.6) return { status: 'INVALID', code: 'LEGS_NOT_TO_GROUND', why: `the legs end ${foot.toFixed(2)} m above the floor: a frame's legs stand on the ground (tolerance 0.6 m)` }
  const dupe = m.wallPanels.find((w) => w.role === 'GABLE_FRAME' && (w.hostId === roof.r.id || w.id.startsWith(`${roof.r.id}:`)) && w.id.endsWith(end.toLowerCase().replace('_', '-')))
  if (dupe) return { status: 'DUPLICATE', code: 'FRAME_ALREADY_THERE', why: `${dupe.id} already frames that gable` }
  // the plane: the outermost wall face of this side under the frame, the plate standing proud of it
  const bx = ax === 'x' ? 'z' : 'x'
  const out = outward(view.side)
  const faces = exteriorWalls(m).filter((w) => sideOfWall(m, w) === view.side && Math.abs(w.start[bx] - w.end[bx]) < 1e-6 && Math.min(Math.max(w.start[ax], w.end[ax]), u1) - Math.max(Math.min(w.start[ax], w.end[ax]), u0) > 0.5).map((w) => w.start[bx])
  if (faces.length === 0) return { status: 'INVALID', code: 'NO_GABLE_WALL', why: `no wall of the ${view.side.toLowerCase()} side stands under the frame` }
  const face = out > 0 ? Math.max(...faces) : Math.min(...faces)
  let depth = GABLE_FRAME_DEPTH_ASSUMED_M
  let depthRead = false
  if (f.depthPicture !== undefined && finiteBox(f.depthBox)) {
    const second = elevationOf(ctx, p, f.depthPicture, 'ALONG')
    if (!('status' in second) && alongAxis(second.view.side) !== ax) {
      const b2 = toFrame(second.pic, p, f.depthBox)
      const cs = [alongOf(second.view.projection, b2.x0), alongOf(second.view.projection, b2.x1)]
      const d = Math.max(...cs.map((cc) => out * (cc - face)))
      if (d >= 0.05 && d <= 1.0) { depth = r6(d); depthRead = true }
    }
  }
  const outer = face + out * depth
  // the panel's own frame: u from its start along the outer face line with the outward normal up × u pointing away
  const reversed = end === 'MAX_Z' || end === 'MIN_X'
  const L = u1 - u0
  const worldOf = (u: number): number => (reversed ? u1 - u : u0 + u)
  const P2 = (u: number) => (ax === 'x' ? { x: r6(worldOf(u)), z: r6(outer) } : { x: r6(outer), z: r6(worldOf(u)) })
  // its top: the drawn apex along the roof's pitch — kept under the roof's underside where the roof covers the plate
  // (an overhang over the frame: the roof's verge covers its band, the two never intersect)
  const pt = (u: number, c: number): [number, number] => (ax === 'x' ? [worldOf(u), c] : [c, worldOf(u)])
  const top = (u: number): number => {
    const drawn = apex - Math.abs(worldOf(u) - ridgeC) * Math.tan(pitch)
    const under = [outer - out * 0.01, face + out * 0.01, (outer + face) / 2].map((c) => pt(u, c)).filter(([x, z]) => roofG.covers(x, z)).map(([x, z]) => roofG.underside(x, z) - 0.005)
    return under.length > 0 ? Math.min(drawn, ...under) : drawn
  }
  const bandBottom = (u: number): number => top(u) - band / Math.cos(pitch)
  const startLeg = reversed ? legR : legL
  const endLeg = reversed ? legL : legR
  const legFoot = r6(Math.max(level.elevation, Math.min(foot, level.elevation + 0.05)))
  const eps = 0.002
  const bu = new Set<number>([0, startLeg, startLeg + eps, L - endLeg - eps, L - endLeg, L])
  const apexU = reversed ? u1 - ridgeC : ridgeC - u0
  if (apexU > startLeg + eps && apexU < L - endLeg - eps) bu.add(apexU)
  const bottom = [...bu].sort((a, b) => a - b).map((u) => ({ u: r6(u), y: r6(u <= startLeg + eps / 2 || u >= L - endLeg - eps / 2 ? legFoot : bandBottom(u)) }))
  const topProfile = [...new Set([0, startLeg, Math.min(Math.max(apexU, 0), L), L - endLeg, L])].sort((a, b) => a - b).map((u) => ({ u: r6(u), y: r6(top(u)) }))
  if (bottom.some((b) => b.y >= top(b.u) - 0.02)) return { status: 'INVALID', code: 'OUT_OF_RANGE', why: 'the band would close the frame: its inner edge meets its top' }
  const cls = f.material ?? 'DARK_RENDER'
  const matDef = CLASS_MATERIAL[cls]
  if (!matDef) return { status: 'INVALID', code: 'UNKNOWN_MATERIAL', why: `${cls} is no finish class` }
  const newMaterial = !m.materials.some((x) => x.id === matDef.id)
  const id = `${roof.r.id}:gable-frame-${end.toLowerCase().replace('_', '-')}`
  if (m.wallPanels.some((w) => w.id === id)) return { status: 'DUPLICATE', code: 'FRAME_ALREADY_THERE', why: `${id} already stands` }
  const commands: BuildingCommand[] = []
  if (newMaterial) commands.push({ type: 'defineMaterial', id: matDef.id, name: matDef.name, color: matDef.color })
  commands.push({ type: 'createWallPanel', id, levelId: roof.r.levelId, role: 'GABLE_FRAME', start: P2(0), end: P2(L), thickness: depth, bottom, top: topProfile, hostId: roof.r.id, materialId: matDef.id, name: 'Gable frame', evidence: { status: 'SOURCE_DERIVED', interpretation: `a gable frame drawn on picture ${pic.n} (${view.side.toLowerCase()} side): legs ${legL.toFixed(2)} / ${legR.toFixed(2)} m, band ${band.toFixed(2)} m, apex ${apex.toFixed(2)} m, its top along the roof's ${roof.r.pitchDeg}° pitch; ${depthRead ? `${depth.toFixed(2)} m proud of the wall, read end-on` : `${depth} m proud of the wall: a display assumption (no end-on reading)`}`, properties: { thickness: depthRead ? 'SOURCE_DERIVED' : 'ASSUMED' } } } as BuildingCommand)
  const measure = (working: CanonicalBuildingModel): { failure?: string; measure: NonNullable<PatchRecord['measure']> } => (working.wallPanels.some((w) => w.id === id) ? { measure: { builtKind: 'GABLE_FRAME', sourceVerified: null, why: `${id}: a frame ${L.toFixed(2)} m across the ${view.side.toLowerCase()} gable of ${roof.r.id}, legs ${legL.toFixed(2)} / ${legR.toFixed(2)} m to the ground, band ${band.toFixed(2)} m, ${depth.toFixed(2)} m proud${depthRead ? '' : ' (assumed)'} — read by the consultant from picture ${pic.n}` } } : { failure: 'the frame was not built', measure: { sourceVerified: false, why: 'not applied' } })
  return {
    commands,
    allowed: [`wallPanels:${id}`, ...(newMaterial ? [`materials:${matDef.id}`] : [])],
    expect: { kind: 'CUSTOM', measure },
    record: { bound: { frameId: view.frameId, side: view.side, box, hostId: roof.r.id, ids: [id], values: { u0, u1, legL: r6(legL), legR: r6(legR), band, apex, depth } }, source: { frameId: pic.frameId, sourceByteHash: pic.sourceByteHash, crop: box } },
  }
}

function bindPlanOpening(ctx: Ctx, p: CorrectionProposal): Bound | Refusal {
  const m = ctx.model
  const f = p.planOpening
  if (!f) return { status: 'INVALID', code: 'NO_PLAN_OPENING', why: 'ADD_PLAN_OPENING states the plan gap and the reading it follows; this one does not' }
  if (!(ctx.planGaps ?? []).some((g) => g.id === f.gapId && g.side === f.side && Math.abs(g.a0 - f.a0) < 0.02 && Math.abs(g.a1 - f.a1) < 0.02)) return { status: 'NEEDS_EVIDENCE', code: 'NO_PLAN_GAP', why: `${f.gapId} is not a gap the plan draws on the ${f.side.toLowerCase()} side of this model` }
  const taken = sideOpeningSpans(m, f.side).find((o) => (Math.min(o.a1, f.a1) - Math.max(o.a0, f.a0)) / Math.max(o.a1 - o.a0, f.a1 - f.a0) >= 0.4 && o.b0 < f.sillM + f.heightM && o.b1 > f.sillM)
  if (taken) return { status: 'DUPLICATE', code: 'OPENING_ALREADY_THERE', why: `${taken.id} already stands in that stretch of the ${f.side.toLowerCase()} side` }
  const level = [...m.levels].sort((a, b) => a.elevation - b.elevation)[0]
  const y0 = r6((level?.elevation ?? 0) + Math.max(0, f.sillM))
  let y1 = r6(y0 + f.heightM)
  let host = hostWall(m, f.side, f.a0, f.a1, y0, y1)
  {
    const lower = exteriorWalls(m).filter((w) => { if (sideOfWall(m, w) !== f.side) return false; const ax = alongAxis(f.side); const lo = Math.min(w.start[ax], w.end[ax]); const hi = Math.max(w.start[ax], w.end[ax]); const base = levelOf(m, w.levelId).elevation + w.baseOffset; return f.a0 >= lo - 0.02 && f.a1 <= hi + 0.02 && y0 >= base - 0.05 && y0 < base + w.height - 0.1 })
    const underRoof = lower.length > 0 && lower.every((w) => cuttableTopM(m, w, f.a0, f.a1) < levelOf(m, w.levelId).elevation + w.baseOffset + w.height - 1e-6)
    const top = lower.length > 0 && (underRoof || !host) ? Math.max(...lower.map((w) => cuttableTopM(m, w, f.a0, f.a1))) : undefined
    if (top !== undefined && y1 > top - 0.03 && y1 - top <= HEAD_CUT_MAX_SHARE * (y1 - y0) && top - 0.03 - y0 >= (f.kind === 'WINDOW' ? 0.4 : 1.6)) {
      y1 = r6(top - 0.03)
      host = hostWall(m, f.side, f.a0, f.a1, y0, y1)
    }
  }
  if (!host) return { status: 'INVALID', code: 'NO_HOST_WALL', why: `no exterior wall of the ${f.side.toLowerCase()} side holds ${f.a0.toFixed(2)}..${f.a1.toFixed(2)} m along it from ${y0.toFixed(2)} to ${y1.toFixed(2)} m` }
  const ax = alongAxis(f.side)
  const L = Math.hypot(host.end.x - host.start.x, host.end.z - host.start.z)
  const uOf = (a: number): number => ((a - host.start[ax]) / (host.end[ax] - host.start[ax])) * L
  const u0 = r6(Math.max(0.05, Math.min(uOf(f.a0), uOf(f.a1))))
  const width = r6(Math.min(Math.abs(uOf(f.a1) - uOf(f.a0)), L - 0.05 - u0))
  if (!(width >= 0.3)) return { status: 'INVALID', code: 'TOO_SMALL', why: `the gap leaves ${width.toFixed(2)} m on ${host.id}` }
  const base = levelOf(m, host.levelId).elevation + host.baseOffset
  const sill = r6(y0 - base)
  const height = r6(y1 - y0)
  const id = `op-plan-${f.side.toLowerCase()}-${stableShort(p.proposalId, (q) => m.openings.some((o) => o.id === q), `op-plan-${f.side.toLowerCase()}-`)}`
  const fillId = `${id}-${f.kind === 'WINDOW' ? 'unit' : 'leaf'}`
  const evidence = { status: 'SOURCE_DERIVED', source: f.frameId, interpretation: `a gap the ground-floor plan draws in this wall (${f.gapId}: ${f.a0.toFixed(2)}..${f.a1.toFixed(2)} m), where the model had no opening; its kind, sill and height follow one metric reading of this side's elevation (${f.frameId}, ${Math.round(f.share * 100)} % of the span shared): not located in the elevation's pixels, not source-verified`, properties: { offset: 'SOURCE_DERIVED', width: 'SOURCE_DERIVED', sill: 'VISUAL_INFERRED', height: 'VISUAL_INFERRED' } }
  // an opening of the model in the way: one that itself stands on a gap of the plan is another real opening (refused, by
  // name); one that covers NO gap of the plan stands where the plan draws wall — the plan and this reading agree against
  // it, and it gives way (removed in the same transaction, named in the record)
  const shareOf = (a0: number, a1: number, b0: number, b1: number): number => (Math.min(a1, b1) - Math.max(a0, b0)) / Math.max(a1 - a0, b1 - b0, 1e-6)
  const inWay = m.openings.filter((o) => o.wallId === host.id).map((o) => ({ o, sp: openingSpan(m, o) })).filter((q): q is { o: Opening; sp: NonNullable<ReturnType<typeof openingSpan>> } => !!q.sp && Math.min(q.sp.a1, f.a1 + 0.05) - Math.max(q.sp.a0, f.a0 - 0.05) > 0.01 && Math.min(q.sp.y1, y1) - Math.max(q.sp.y0, y0) > 0.01)
  const backed = inWay.find((q) => (ctx.planGaps ?? []).some((g) => g.side === f.side && shareOf(g.a0, g.a1, q.sp.a0, q.sp.a1) >= 0.4))
  if (backed) return { status: 'NEEDS_EVIDENCE', code: 'OVERLAPS_PLAN_BACKED_OPENING', why: `${backed.o.id} overlaps this stretch and itself stands on a gap of the plan: two openings the plan draws cannot share a stretch — neither is moved` }
  const displaced = inWay.map((q) => q.o)
  const commands = [
    ...displaced.map((o) => ({ type: 'removeFeature' as const, targetId: o.id, cascade: true })),
    { type: 'cutOpening', id, wallId: host.id, kind: f.kind === 'WINDOW' ? 'WINDOW' : 'DOOR', offset: u0, sill, width, height, evidence },
    ...fillCommands(m, id, f.kind as 'WINDOW' | 'DOOR' | 'GLAZED_DOOR' | 'GARAGE_DOOR', fillId, host.thickness),
  ] as BuildingCommand[]
  const goneKeys = displaced.flatMap((o) => [`openings:${o.id}`, ...m.windows.filter((w) => w.openingId === o.id).map((w) => `windows:${w.id}`), ...m.doors.filter((d) => d.openingId === o.id).map((d) => `doors:${d.id}`), ...m.relationships.filter((r) => r.from === o.id || r.to === o.id).map((r) => `relationships:${r.id}`)])
  const measure = (working: CanonicalBuildingModel): { failure?: string; measure: { sourceVerified: boolean | null; why: string } } => {
    if (!working.openings.some((o) => o.id === id)) return { failure: `${id} was not cut`, measure: { sourceVerified: false, why: 'the opening is not in the candidate' } }
    return { measure: { sourceVerified: null, why: `${id} (${f.kind}) cut in ${host.id} at the plan's gap ${f.a0.toFixed(2)}..${f.a1.toFixed(2)} m, sill ${sill.toFixed(2)} m, ${height.toFixed(2)} m high by the elevation's metric reading; two drawings, not source-verified` } }
  }
  return { commands, allowed: [`openings:${id}`, `${f.kind === 'WINDOW' ? 'windows' : 'doors'}:${fillId}`, ...goneKeys], expect: { kind: 'CUSTOM', measure }, record: { bound: { frameId: f.frameId, side: f.side, hostId: host.id, ids: [id], ...(displaced.length > 0 ? { displaced: Object.fromEntries(displaced.map((o) => [o.id, null])) } : {}), values: { offset: u0, width, sill, height } } } }
}

/** Where a stack meets the roof, across the side: the roof planes' height along the line at `along`. */
function roofMeet(m: CanonicalBuildingModel, side: Side, along: number, yMeet: number): { c: number; how: 'ROOF_MEET_LINE' | 'DISPLAY_ASSUMPTION' } {
  const ax = alongAxis(side)
  const perp = ax === 'x' ? 'z' : 'x'
  const ws = exteriorWalls(m)
  const vs = ws.flatMap((w) => [w.start[perp], w.end[perp]])
  const lo = Math.min(...vs)
  const hi = Math.max(...vs)
  const inside = (pt: { x: number; z: number }, poly: ReadonlyArray<{ x: number; z: number }>): boolean => {
    let ins = false
    for (let i = 0, j = poly.length - 1; i < poly.length; j = i++) if ((poly[i].z > pt.z) !== (poly[j].z > pt.z) && pt.x < ((poly[j].x - poly[i].x) * (pt.z - poly[i].z)) / (poly[j].z - poly[i].z) + poly[i].x) ins = !ins
    return ins
  }
  const roofGeoms = m.roofs.flatMap((r) => { const l = m.levels.find((x) => x.id === r.levelId); return l && r.kind !== 'FLAT' ? [roofGeometry(r, l)] : [] })
  const top = (c: number): number => {
    const pt = ax === 'x' ? { x: along, z: c } : { x: c, z: along }
    let best = -Infinity
    for (const pl of m.roofPlanes ?? []) {
      if (!inside(pt, pl.boundary)) continue
      const d = (pt.x - pl.datum.x) * pl.downslope.x + (pt.z - pl.datum.z) * pl.downslope.z
      best = Math.max(best, pl.datum.y - Math.tan((pl.pitchDeg * Math.PI) / 180) * d)
    }
    // v3.54.17 R3: the parametric roofs too (a massing or LOCAL model has no roof planes: without them every stack stood
    // at the middle of the walls' depth, a FAR stack in front of the ridge it is drawn behind)
    for (const g of roofGeoms) if (g.covers(pt.x, pt.z)) best = Math.max(best, g.topAt(pt.x, pt.z))
    return best
  }
  const N = 80
  const samples = Array.from({ length: N + 1 }, (_, i) => lo + ((hi - lo) * i) / N).map((c) => ({ c, h: top(c) })).filter((s) => Number.isFinite(s.h))
  if (samples.length === 0) return { c: (lo + hi) / 2, how: 'DISPLAY_ASSUMPTION' }
  const peak = samples.reduce((a, s) => (s.h > a.h ? s : a))
  if (yMeet >= peak.h - 0.05) return { c: peak.c, how: 'ROOF_MEET_LINE' }
  // the first place from this side where the roof reaches the meet line
  const ordered = outward(side) < 0 ? samples : [...samples].reverse()
  const hit = ordered.find((s) => s.h >= yMeet)
  return hit ? { c: hit.c, how: 'ROOF_MEET_LINE' } : { c: peak.c, how: 'DISPLAY_ASSUMPTION' }
}

/** The gap kept between a chimney's face and a wall's inner face (metres). */
export const CHIMNEY_WALL_CLEAR_M = 0.05
/**
 * A footprint slid along one axis until it stands inside the ring of exterior walls its centre is over (the walls' outer
 * faces in by their thickness and `CHIMNEY_WALL_CLEAR_M`). Left as it is when its centre is over no ring, or when it does
 * not fit between the two walls.
 */
export function clearOfWalls(m: CanonicalBuildingModel, f: { minX: number; maxX: number; minZ: number; maxZ: number }, slide: 'x' | 'z'): { minX: number; maxX: number; minZ: number; maxZ: number } {
  const [cx, cz] = [(f.minX + f.maxX) / 2, (f.minZ + f.maxZ) / 2]
  for (const ring of m.wallRings) {
    const walls = m.walls.filter((w) => ring.wallIds.includes(w.id) && w.kind === 'EXTERIOR')
    if (walls.length < 3) continue
    const xs = walls.flatMap((w) => [w.start.x, w.end.x])
    const zs = walls.flatMap((w) => [w.start.z, w.end.z])
    const t = Math.max(...walls.map((w) => w.thickness)) + CHIMNEY_WALL_CLEAR_M
    const [x0, x1, z0, z1] = [Math.min(...xs), Math.max(...xs), Math.min(...zs), Math.max(...zs)]
    // the centre over this ring, counting the wall's own thickness (a stack at the wall line belongs to this body)
    if (cx < x0 - 1e-6 || cx > x1 + 1e-6 || cz < z0 - 1e-6 || cz > z1 + 1e-6) continue
    const [lo, hi] = slide === 'x' ? [x0 + t, x1 - t] : [z0 + t, z1 - t]
    const [a, b] = slide === 'x' ? [f.minX, f.maxX] : [f.minZ, f.maxZ]
    if (b - a > hi - lo) return f
    const d = a < lo ? lo - a : b > hi ? hi - b : 0
    if (d === 0) return f
    return slide === 'x' ? { ...f, minX: r6(f.minX + d), maxX: r6(f.maxX + d) } : { ...f, minZ: r6(f.minZ + d), maxZ: r6(f.maxZ + d) }
  }
  return f
}

function bindChimney(ctx: Ctx, p: CorrectionProposal): Bound | Refusal {
  const m = ctx.model
  const f = p.patch ?? {}
  const existing = p.operation === 'UPDATE_CHIMNEY' ? m.chimneys.find((c) => c.id === p.targetId) : undefined
  if (p.operation === 'UPDATE_CHIMNEY' && !existing) return { status: 'INVALID', code: 'UNKNOWN_TARGET', why: `${p.targetId} is not a chimney of this revision` }
  if (!finiteBox(f.box)) return { status: 'INVALID', code: 'NO_BOX', why: 'a chimney proposal states the stack\'s box in a source elevation' }
  const at = elevationOf(ctx, p, f.picture, 'ROOF')
  if ('status' in at) return at
  const { pic, view } = at
  const box = toFrame(pic, p, f.box)
  if (!inPicture(pic, box)) return { status: 'INVALID', code: 'OUT_OF_PICTURE', why: `the box lies outside picture ${pic.n}` }
  const pr = view.projection
  const xs = [alongOf(pr, box.x0), alongOf(pr, box.x1)]
  const a0 = r6(Math.min(...xs))
  const a1 = r6(Math.max(...xs))
  const yTop = r6(yOf(pr, box.y0))
  const yMeet = r6(yOf(pr, box.y1))
  const wallTops = exteriorWalls(m).map((w) => levelOf(m, w.levelId).elevation + w.baseOffset + (w.topProfile ? 0 : w.height))
  const eaves = Math.max(...wallTops.filter((v) => Number.isFinite(v)), 0)
  if (!(a1 - a0 >= 0.2 && a1 - a0 <= 2.5)) return { status: 'INVALID', code: 'NOT_A_STACK', why: `the box is ${(a1 - a0).toFixed(2)} m wide at the registration: not a chimney stack` }
  if (!(yTop > eaves + 0.2)) return { status: 'INVALID', code: 'NOT_ABOVE_ROOF', why: `its top lands at ${yTop.toFixed(2)} m, not above the walls' tops (${eaves.toFixed(2)} m): not a stack above the roof` }
  // the other axis: a second elevation at right angles, else the roof's own planes where the stack meets them
  const ax = alongAxis(view.side)
  let c0: number
  let c1: number
  let depth: 'SECOND_VIEW' | 'ROOF_MEET_LINE' | 'DISPLAY_ASSUMPTION'
  const second = f.depthPicture !== undefined && finiteBox(f.depthBox) ? elevationOf(ctx, { ...p, frameId: undefined }, f.depthPicture, 'ALONG') : undefined
  if (second && !('status' in second) && alongAxis(second.view.side) !== ax) {
    const b2 = toFrame(second.pic, p, f.depthBox as Box)
    const cs = [alongOf(second.view.projection, b2.x0), alongOf(second.view.projection, b2.x1)]
    c0 = Math.min(...cs)
    c1 = Math.max(...cs)
    depth = 'SECOND_VIEW'
  } else {
    const meet = roofMeet(m, view.side, (a0 + a1) / 2, yMeet)
    const d = a1 - a0
    // the stack's face seen in this elevation stands where it meets the roof; its depth is taken equal to its width
    c0 = meet.c - (outward(view.side) < 0 ? 0 : d)
    c1 = c0 + d
    if (yMeet >= yTop - 0.05) {
      c0 = meet.c - d / 2
      c1 = meet.c + d / 2
    }
    depth = meet.how
  }
  const footprint0 = ax === 'x' ? { minX: a0, maxX: a1, minZ: r6(c0), maxZ: r6(c1) } : { minX: r6(c0), maxX: r6(c1), minZ: a0, maxZ: a1 }
  // v3.54.20: a stack stands INSIDE the walls of the body it rises from. Its depth from one elevation is where it meets
  // the roof — near the eaves that is the wall's own plane, and a stack coplanar with a wall face was rolled back whole
  // (COPLANAR_DUPLICATE: two houses lost every chimney). It is slid, along the axis this elevation does not show, just
  // inside that wall; its position along the elevation is the drawn one and is not moved.
  const depthFit = clearOfWalls(m, footprint0, ax === 'x' ? 'z' : 'x')
  // An automatic cap includes its overhang. Permit a local estimate to
  // trim a projecting edge by at most a quarter of the width, inside the source box.
  const inside = p.origin === 'LOCAL' ? clearOfWalls(m, depthFit, ax) : depthFit
  const shift = Math.hypot(inside.minX - depthFit.minX, inside.minZ - depthFit.minZ)
  const footprint = shift > 0 && shift <= 0.25 * (a1 - a0) && a1 - a0 - shift >= 0.2
    ? ax === 'x'
      ? { ...inside, minX: Math.max(depthFit.minX, inside.minX), maxX: Math.min(depthFit.maxX, inside.maxX) }
      : { ...inside, minZ: Math.max(depthFit.minZ, inside.minZ), maxZ: Math.min(depthFit.maxZ, inside.maxZ) }
    : depthFit
  // one stack seen from two sides is one stack: along this side's axis, a chimney already standing over most of the same
  // stretch is that stack (its depth from one view is not known well enough to tell two stacks apart behind each other)
  if (p.origin === 'LOCAL' && !existing) {
    const x = (footprint.minX + footprint.maxX) / 2
    const z = (footprint.minZ + footprint.maxZ) / 2
    const overRoof = m.roofs.some(({ footprint: r }) => x > r.minX && x < r.maxX && z > r.minZ && z < r.maxZ) ||
      m.roofPlanes.some(({ boundary }) => {
        let inside = false
        for (let i = 0, j = boundary.length - 1; i < boundary.length; j = i++) {
          const a = boundary[i], b = boundary[j]
          if ((a.z > z) !== (b.z > z) && x < (b.x - a.x) * (z - a.z) / (b.z - a.z) + a.x) inside = !inside
        }
        return inside
      })
    if (!overRoof) return { status: 'INVALID', code: 'NOT_ON_THE_SLOPE', why: 'the two readings would place a stack outside every roof' }
  }
  const alongOfChimney = (c: { footprint: { minX: number; maxX: number; minZ: number; maxZ: number } }): [number, number] => (ax === 'x' ? [c.footprint.minX, c.footprint.maxX] : [c.footprint.minZ, c.footprint.maxZ])
  const clash = m.chimneys.find((c) => {
    if (c.id === existing?.id) return false
    const [c0a, c1a] = alongOfChimney(c)
    if (Math.min(c1a, a1) - Math.max(c0a, a0) > 0.5 * Math.min(c1a - c0a, a1 - a0)) return true
    // whatever the axis: a stack whose plan footprint overlaps one standing is that stack seen again (two stacks do not
    // share masonry), not a second one to build into it
    return Math.min(c.footprint.maxX, footprint.maxX) > Math.max(c.footprint.minX, footprint.minX) && Math.min(c.footprint.maxZ, footprint.maxZ) > Math.max(c.footprint.minZ, footprint.minZ)
  })
  if (clash) return { status: 'DUPLICATE', code: 'CHIMNEY_ALREADY_THERE', why: `${clash.id} already stands there: a chimney is updated, never doubled` }
  const others = openingBoxes(m, view).map((o) => o.box)
  const currentBox = existing ? (() => {
    const xs2 = ax === 'x' ? [existing.footprint.minX, existing.footprint.maxX] : [existing.footprint.minZ, existing.footprint.maxZ]
    const lv = levelOf(m, existing.levelId).elevation + existing.baseOffset
    return boxOfSpan(view, { a0: xs2[0], a1: xs2[1], y0: Math.max(lv, eaves), y1: lv + existing.height })
  })() : undefined
  const fp = facadePx(m, view)
  let g = compareHypotheses(pic.raster, box, currentBox, { x0: Math.min(box.x0, fp.x0), x1: Math.max(box.x1, fp.x1) }, others, tolPxOf(view))
  // The end elevation can show a full stack while only a thin cap clears
  // the ridge on the long side. Require the same top and reproject the built
  // stack against the stronger witness, with the usual source thresholds.
  let witness = { view, box, pic }
  if (g.winner !== 'PROPOSED' && p.origin === 'LOCAL' && !existing && second && !('status' in second) &&
      depth === 'SECOND_VIEW' && finiteBox(f.depthBox) && (second.view.heights || second.view.roofAnchored)) {
    const b = toFrame(second.pic, p, f.depthBox)
    if (inPicture(second.pic, b) && b.y1 - b.y0 > box.y1 - box.y0 &&
        Math.abs(yOf(second.view.projection, b.y0) - yTop) <= 0.25) {
      const facade = facadePx(m, second.view)
      const other = compareHypotheses(second.pic.raster, b, undefined, { x0: Math.min(b.x0, facade.x0), x1: Math.max(b.x1, facade.x1) },
        openingBoxes(m, second.view).map(o => o.box), tolPxOf(second.view))
      if (other.winner === 'PROPOSED') {
        witness = { view: second.view, box: b, pic: second.pic }
        g = { ...other, why: 'confirmed on the perpendicular view: ' + other.why }
      }
    }
  }
  const top = witness.view === view ? yTop : r6(yOf(witness.view.projection, witness.box.y0))
  const gate = { winner: g.winner, proposedZ: g.proposed.z, ...(g.current ? { currentZ: g.current.z } : {}), nullBoxes: g.proposed.null.n, why: g.why }
  const ground = m.levels.slice().sort((x, y) => x.elevation - y.elevation)[0]
  const id = existing?.id ?? `chimney-fix-${view.side.toLowerCase()}-${stableShort(p.proposalId, (q) => m.chimneys.some((o) => o.id === q), `chimney-fix-${view.side.toLowerCase()}-`)}`
  const record = { bound: { frameId: view.frameId, side: view.side, box, ids: [id], depth, values: { a0, a1, top, meet: yMeet, ...(footprint !== depthFit ? { clearanceTrimM: r6(shift) } : {}) } }, source: { frameId: witness.pic.frameId, sourceByteHash: witness.pic.sourceByteHash, crop: witness.box }, gate }
  if (g.winner === 'CURRENT') return { status: 'REJECTED_BY_SOURCE', code: existing ? 'MODEL_BETTER_SUPPORTED' : 'SOURCE_SHOWS_NO_STACK', why: g.why, record }
  if (g.winner === 'UNDECIDED') return { status: 'NEEDS_EVIDENCE', code: 'SOURCE_UNDECIDED', why: g.why, record }
  const material = existing?.materialId ?? m.chimneys.find((c) => c.materialId)?.materialId ?? m.materials.find((x) => /chimney|brick/i.test(`${x.id} ${x.name}`))?.id
  const commands: BuildingCommand[] = [
    ...(existing ? [{ type: 'removeFeature' as const, targetId: existing.id, cascade: true }] : []),
    { type: 'placeChimney', id, levelId: ground?.id ?? 'lvl-0', footprint, baseOffset: 0, height: r6(top - (ground?.elevation ?? 0)), ...(material ? { materialId: material } : {}) },
  ]
  return { commands, allowed: [`chimneys:${id}`, ...(existing ? m.roofOpenings.filter((o) => (o as { throughId?: string }).throughId === existing.id).map((o) => `roofOpenings:${o.id}`) : [])], expect: { kind: 'CHIMNEY', id, view: witness.view, box: witness.box }, record }
}
function bindFinish(ctx: Ctx, p: CorrectionProposal): Bound | Refusal {
  const f = p.patch ?? {}
  if (!finiteBox(f.box) || !f.material) return { status: 'INVALID', code: 'NO_BOX', why: 'SET_FINISH states the area (box) and its material' }
  const at = elevationOf(ctx, p, f.picture, 'HEIGHTS')
  if ('status' in at) return at
  const { pic, view } = at
  const box = toFrame(pic, p, f.box)
  if (!inPicture(pic, box)) return { status: 'INVALID', code: 'OUT_OF_PICTURE', why: `the box lies outside picture ${pic.n}` }
  const obs: AppearanceObservation = {
    schema: APPEARANCE_OBSERVATION_SCHEMA,
    schemaVersion: APPEARANCE_OBSERVATION_VERSION,
    observationId: `finish-${short(p.proposalId)}`,
    facade: facadeOfSide(view.side),
    source: { sourceByteHash: pic.sourceByteHash, imageSha256: pic.sourceByteHash, imageWidth: pic.raster.width, imageHeight: pic.raster.height, sourceWidth: pic.raster.width, sourceHeight: pic.raster.height },
    toSource: [[1, 0, 0], [0, 1, 0]],
    toSourceWhy: 'a box in the original elevation\'s own frame pixels',
    toSourceResidualPx: 0,
    regions: [{ regionId: `finish-${short(p.proposalId)}-r`, class: f.material, outline: p.frameId && f.outline && f.outline.length >= 3 && f.outline.every((q) => Number.isFinite(q[0]) && Number.isFinite(q[1])) ? f.outline : [[box.x0, box.y0], [box.x1, box.y0], [box.x1, box.y1], [box.x0, box.y1]], visibility: 'VISIBLE', uncertaintyPx: Math.max(2, tolPxOf(view)) }],
    producer: { kind: p.origin === 'SKETCH' ? 'API_CONTOUR_READING' : 'MANUAL_DIAGNOSTIC', version: CORRECTION_EXECUTOR_VERSION },
  } as AppearanceObservation
  const hosts = exteriorWalls(ctx.model).filter((w) => sideOfWall(ctx.model, w) === view.side).map((w) => w.id)
  // v3.58.0: a stated relation names elements the model holds — an opening or a balcony — or the proposal is refused whole
  const alignTo = [...new Set(f.alignTo ?? [])]
  const unknown = alignTo.filter((id) => !ctx.model.openings.some((o) => o.id === id) && !ctx.model.balconies.some((b) => b.id === id))
  if (unknown.length > 0) return { status: 'INVALID', code: 'UNKNOWN_TARGET', why: `alignTo names ${unknown.join(', ')}, which is not an opening or a balcony of the model` }
  return { commands: [], appearance: { obs, projection: view.projection }, ...(alignTo.length > 0 ? { alignTo } : {}), allowed: ['surfaceRegions:*', 'materials:*', ...(alignTo.length > 0 ? ['constraints:*'] : [])], expect: { kind: 'FINISH', hosts }, record: { bound: { frameId: view.frameId, side: view.side, box, ids: hosts }, source: { frameId: pic.frameId, sourceByteHash: pic.sourceByteHash, crop: box } } }
}

/** A3: which printed roles state each property (a ceiling mark is never a floor, a ridge never a wall top). */
export const WITNESS_ROLES: Record<NonNullable<PatchFields['property']>, readonly string[]> = { LEVEL_ELEVATION: ['FLOOR'], WALL_HEIGHT: ['EAVES', 'CEILING'], CHIMNEY_HEIGHT: ['CHIMNEY'], ROOF_PITCH: ['ROOF_PITCH'] }

/**
 * A3: the one printed observation that witnesses `v` for this property, or why there is none: the role must state
 * the property; the mark must be anchored (a frame and its source byte hash); when the proposal names its picture, the
 * mark must be on that picture's frame; in a model of more than one body the mark and the proposal must name the same
 * body; and two candidates that remain on different bodies or pictures are ambiguous — neither is chosen.
 */
function bindWitness(ctx: Ctx, f: PatchFields, v: number, targetId: string): { witness: PrintedWitness; resolution: WitnessResolution } | Refusal {
  const prop = f.property as NonNullable<PatchFields['property']>
  const unit = prop === 'ROOF_PITCH' ? 'deg' : 'm'
  const tol = unit === 'deg' ? 0.5 : 0.005
  const sameValue = ctx.witnesses.filter((w) => w.unit === unit && Math.abs(w.valueM - v) <= tol)
  if (sameValue.length === 0) return { status: 'NEEDS_EVIDENCE', code: 'NO_INDEPENDENT_WITNESS', why: `${v} ${unit} is not among the printed values the analyzer or the independent metric read hold: the proposer's own reading is not a second witness` }
  const roles = WITNESS_ROLES[prop]
  const roled = sameValue.filter((w) => w.role !== undefined && roles.includes(w.role))
  if (roled.length === 0) return { status: 'NEEDS_EVIDENCE', code: 'WITNESS_ROLE_MISMATCH', why: `${v} ${unit} is printed (${sameValue.map((w) => `${w.literal ?? w.valueM} on ${w.frameId}${w.role ? ` as ${w.role}` : ', role unknown'}`).join('; ').slice(0, 240)}) but not as a ${roles.join(' / ')} mark: an equal number is not a witness of ${prop}` }
  const anchored = roled.filter((w) => !!w.frameId && !!w.sourceByteHash)
  if (anchored.length === 0) return { status: 'NEEDS_EVIDENCE', code: 'WITNESS_NOT_ANCHORED', why: `the ${roles.join(' / ')} mark ${v} ${unit} has no source frame and byte hash: it cannot be traced to a picture` }
  let cand = anchored
  if (f.sourcePicture !== undefined) {
    const pic = ctx.pictures.find((x) => x.n === f.sourcePicture)
    cand = pic ? anchored.filter((w) => w.frameId === pic.frameId) : []
    if (cand.length === 0) return { status: 'NEEDS_EVIDENCE', code: 'WITNESS_NOT_ON_PICTURE', why: `the proposal reads ${v} ${unit} on picture ${f.sourcePicture}${pic ? ` (${pic.frameId})` : ', which is not a source picture of this check'}; the matching mark is on ${anchored.map((w) => w.frameId).join(', ')}` }
  }
  // v3.54.17: the witness and the target must stand on the same body of the model, by place, never by name
  const res = resolveWitness(ctx.model, ctx.views, targetId, prop, cand)
  if (!res.ok) return { status: 'NEEDS_EVIDENCE', code: res.code, why: res.why }
  return { witness: res.witness, resolution: { observationId: res.witness.observationId, frameId: res.witness.frameId, ...(res.located ? { bodyId: res.located.bodyId, alongM: res.located.alongM } : {}), ...(res.targetBodyIds ? { targetBodyIds: res.targetBodyIds } : {}), datum: res.datum, resolver: WITNESS_RESOLVER_VERSION, why: res.why } }
}

function bindParameter(ctx: Ctx, p: CorrectionProposal): Bound | Refusal {
  const m = ctx.model
  const f = p.patch ?? {}
  if (!f.property || typeof f.value !== 'number' || !Number.isFinite(f.value) || !f.unit) return { status: 'INVALID', code: 'NO_VALUE', why: 'SET_PARAMETER states property, value and unit as printed' }
  const k = f.unit === 'cm' ? 0.01 : f.unit === 'mm' ? 0.001 : 1
  const v = f.value * k
  if (f.property === 'ROOF_PITCH' ? f.unit !== 'deg' : f.unit === 'deg') return { status: 'INVALID', code: 'WRONG_UNIT', why: `${f.property} in ${f.unit}: a pitch is in degrees, a level or height in m, cm or mm` }
  if (f.literal !== undefined) {
    const num = Number((f.literal.match(/[-+±]?\d+(?:[.,]\d+)?/)?.[0] ?? 'NaN').replace(',', '.').replace('±', ''))
    if (!Number.isFinite(num) || Math.abs(num - f.value) > 1e-6) return { status: 'INVALID', code: 'LITERAL_MISMATCH', why: `the literal "${f.literal}" does not state the value ${f.value}` }
  }
  // A3: a witness is a bound observation someone other than the proposer read — the same value is only one condition
  const bw = bindWitness(ctx, f, v, p.targetId)
  if ('status' in bw) return bw
  const witness = bw.witness
  const allowed: string[] = []
  const commands: BuildingCommand[] = []
  const source = { frameId: witness.frameId, sourceByteHash: witness.sourceByteHash as string }
  if (f.property === 'LEVEL_ELEVATION') {
    const lv = m.levels.find((l) => l.id === p.targetId)
    if (!lv) return { status: 'INVALID', code: 'UNKNOWN_TARGET', why: `${p.targetId} is not a level` }
    const below = m.levels.filter((l) => l.elevation < lv.elevation).sort((a, b) => b.elevation - a.elevation)[0]
    if (below && !(v > below.elevation + 1.8)) return { status: 'INVALID', code: 'IMPOSSIBLE_STOREY', why: `${v} m would leave ${(v - below.elevation).toFixed(2)} m over ${below.id}` }
    commands.push({ type: 'setProperty', targetId: lv.id, property: 'elevation', value: r6(v) })
    allowed.push(`levels:${lv.id}`)
    if (below) {
      // dependents: the storey below now reaches the new floor; its walls of the old full height follow it
      commands.push({ type: 'setProperty', targetId: below.id, property: 'height', value: r6(v - below.elevation) })
      allowed.push(`levels:${below.id}`)
      for (const w of m.walls.filter((x) => x.levelId === below.id && !x.topProfile && Math.abs(x.baseOffset + x.height - below.height) < 0.002)) {
        commands.push({ type: 'setProperty', targetId: w.id, property: 'height', value: r6(v - below.elevation - w.baseOffset) })
        allowed.push(`walls:${w.id}`)
      }
    }
    return { commands, allowed, expect: { kind: 'PARAM', targetId: lv.id, property: 'elevation', value: r6(v) }, record: { witness: bw.resolution, bound: { frameId: witness.frameId, ids: allowed.map((a) => a.split(':')[1]), values: { valueM: r6(v) } }, source } }
  }
  if (f.property === 'WALL_HEIGHT' || f.property === 'CHIMNEY_HEIGHT') {
    const obj = f.property === 'WALL_HEIGHT' ? m.walls.find((w) => w.id === p.targetId) : m.chimneys.find((c) => c.id === p.targetId)
    if (!obj) return { status: 'INVALID', code: 'UNKNOWN_TARGET', why: `${p.targetId} is not a ${f.property === 'WALL_HEIGHT' ? 'wall' : 'chimney'}` }
    if (f.property === 'WALL_HEIGHT' && (obj as Wall).topProfile) return { status: 'UNSUPPORTED_OPERATION', code: 'TOP_FOLLOWS_ROOF', why: `${obj.id}'s top follows the roof: its height is the roof's, not a parameter of the wall` }
    const base = levelOf(m, obj.levelId).elevation + obj.baseOffset
    const h = r6(v - base)
    if (!(h > 0.3)) return { status: 'INVALID', code: 'IMPOSSIBLE_HEIGHT', why: `the printed level ${v} m is ${h} m above ${obj.id}'s base` }
    const coll = f.property === 'WALL_HEIGHT' ? 'walls' : 'chimneys'
    return { commands: [{ type: 'setProperty', targetId: obj.id, property: 'height', value: h }], allowed: [`${coll}:${obj.id}`], expect: { kind: 'PARAM', targetId: obj.id, property: 'height', value: h }, record: { witness: bw.resolution, bound: { frameId: witness.frameId, ids: [obj.id], values: { valueM: r6(v), height: h } }, source } }
  }
  const roof = m.roofs.find((r) => r.id === p.targetId)
  if (!roof) return { status: 'UNSUPPORTED_OPERATION', code: m.roofPlanes.some((r) => r.id === p.targetId) ? 'PLANE_ROOF_PITCH' : 'UNKNOWN_TARGET', why: m.roofPlanes.some((r) => r.id === p.targetId) ? `${p.targetId} is a roof plane: its pitch follows from the planes meeting at the ridge; a single plane is not re-pitched in this version` : `${p.targetId} is not a roof` }
  return { commands: [{ type: 'setProperty', targetId: roof.id, property: 'pitchDeg', value: r6(v) }], allowed: [`roofs:${roof.id}`], expect: { kind: 'PARAM', targetId: roof.id, property: 'pitchDeg', value: r6(v) }, record: { witness: bw.resolution, bound: { frameId: witness.frameId, ids: [roof.id], values: { pitchDeg: r6(v) } }, source } }
}

/**
 * v3.54.17 R3: the height of the eaves seen on `side` — where the main pitched roof over that side's walls begins (the
 * lowest edge of its slopes, the same height at a gable end's corners). Before R3 this was the tallest wall on the side,
 * which on a gable-walled storey is the gable's top: a single-storey house with a 5.9 m gable wall then "had" its eaves at
 * 5.9 m and every registration of its true 2.8 m eaves was refused as the other axis. Flat roofs only: the walls' tops.
 */
export function sideEavesM(m: CanonicalBuildingModel, side: Side, range?: { lo: number; hi: number }): number {
  const r = range ?? sideRange(m, side)
  const ax = alongAxis(side)
  const pitched = m.roofs.filter((x) => x.kind !== 'FLAT' && x.pitchDeg > 0)
  const over = pitched.map((x) => {
    const f = x.footprint
    const [lo, hi] = ax === 'x' ? [f.minX, f.maxX] : [f.minZ, f.maxZ]
    const share = r ? Math.max(0, Math.min(hi, r.hi) - Math.max(lo, r.lo)) : hi - lo
    return { x, share, area: (f.maxX - f.minX) * (f.maxZ - f.minZ) }
  }).filter((o) => o.share > 0).sort((a, b) => b.share - a.share || b.area - a.area)[0]
  const walls = exteriorWalls(m).filter((w) => sideOfWall(m, w) === side)
  const overEaves = over ? levelOf(m, over.x.levelId).elevation + over.x.eaveOffset : undefined
  // executor 1.9.0 (v3.54.21): walls that die into the planes of a roof system carry no top of their own (the ring stands
  // to the highest ridge and is cut by the planes) — read as a wall height they put the "eaves" at the ridge, and every
  // elevation then failed to register on a body whose roofs meet. The eaves seen on this side are the eaves of the plane
  // that drains to it over most of its run; on a gable-end side, of the largest plane that ends there.
  if (walls.some((w) => w.topProfile?.kind === 'FOLLOW_ROOF_PLANES')) {
    const out = side === 'FRONT' ? { x: 0, z: -1 } : side === 'REAR' ? { x: 0, z: 1 } : side === 'LEFT' ? { x: -1, z: 0 } : { x: 1, z: 0 }
    const followed = new Set(walls.flatMap((w) => (w.topProfile?.kind === 'FOLLOW_ROOF_PLANES' ? w.topProfile.planeIds : [])))
    const run = (pl: CanonicalBuildingModel['roofPlanes'][number]): number => { const q = pl.boundary.map((v) => (ax === 'x' ? v.x : v.z)); return r ? Math.max(0, Math.min(Math.max(...q), r.hi) - Math.max(Math.min(...q), r.lo)) : Math.max(...q) - Math.min(...q) }
    const areaOf = (pl: CanonicalBuildingModel['roofPlanes'][number]): number => Math.abs(pl.boundary.reduce((t, a, i) => { const b = pl.boundary[(i + 1) % pl.boundary.length]; return t + a.x * b.z - b.x * a.z }, 0)) / 2
    const cands = m.roofPlanes.filter((pl) => followed.has(pl.id) && pl.pitchDeg > 0 && run(pl) > 0)
    const facing = cands.filter((pl) => pl.downslope.x * out.x + pl.downslope.z * out.z > 0.7)
    const pick = [...(facing.length > 0 ? facing : cands)].sort((a, b) => run(b) - run(a) || areaOf(b) - areaOf(a) || a.id.localeCompare(b.id))[0]
    // (a parametric roof — a garage or wing roofed apart — and the planes are ranked by ONE rule: the longest run over
    // the range, then the larger area; a small separate roof no longer stands for the side of a house roofed in planes)
    if (pick && (!over || run(pick) > over.share + 1e-6 || (Math.abs(run(pick) - over.share) <= 1e-6 && areaOf(pick) >= over.area))) return pick.datum.y
  }
  if (overEaves !== undefined) return overEaves
  return Math.max(...walls.map((w) => { const lv = levelOf(m, w.levelId); return lv.elevation + w.baseOffset + (w.topProfile ? lv.height : w.height) }))
}

/** v3.54.17 R3: the pitched roof over `side`'s walls (the most of its run, then the largest) — the main roof seen there. */
export function sideRoof(m: CanonicalBuildingModel, side: Side, range?: { lo: number; hi: number }): CanonicalBuildingModel['roofs'][number] | undefined {
  const r = range ?? sideRange(m, side)
  const ax = alongAxis(side)
  return m.roofs.filter((x) => x.kind !== 'FLAT' && x.pitchDeg > 0).map((x) => {
    const f = x.footprint
    const [lo, hi] = ax === 'x' ? [f.minX, f.maxX] : [f.minZ, f.maxZ]
    return { x, share: r ? Math.max(0, Math.min(hi, r.hi) - Math.max(lo, r.lo)) : hi - lo, area: (f.maxX - f.minX) * (f.maxZ - f.minZ) }
  }).filter((o) => o.share > 0).sort((a, b) => b.share - a.share || b.area - a.area)[0]?.x
}

/**
 * v3.54.18 — ADD_ROOF_WINDOW: a window in the plane of a slope (a skylight), read on the elevation that sees that slope
 * face-on. Before v3.54.18 such a window had no consumer: the sketch's opening "drawn on the roof and on no wall" was
 * skipped by name, so a house with seven roof windows had none. The box is placed up the slope by plain geometry — a
 * point h above the eaves lies h / tan(pitch) in from the eaves line — on the pitched roof over that stretch, and judged
 * against the ORIGINAL picture on the roof's own band (a framed element on the covering), with the reading's other
 * elements out of the band. Refused by name: a gable-side view (the slope is seen edge-on there), a view without heights,
 * a box that is not on the slope (below the eaves, past the ridge), another roof opening already there.
 */
function bindRoofWindow(ctx: Ctx, p: CorrectionProposal): Bound | Refusal {
  const m = ctx.model
  const f = p.patch ?? {}
  if (!finiteBox(f.box)) return { status: 'INVALID', code: 'NO_BOX', why: 'ADD_ROOF_WINDOW states the window\'s box in a source picture (x0 < x1, y0 < y1)' }
  const at = elevationOf(ctx, p, f.picture, 'ALONG')
  if ('status' in at) return at
  const { pic, view } = at
  const box = toFrame(pic, p, f.box)
  if (!inPicture(pic, box)) return { status: 'INVALID', code: 'OUT_OF_PICTURE', why: `the box lies outside picture ${pic.n}` }
  const pr = view.projection
  const xs = [alongOf(pr, box.x0), alongOf(pr, box.x1)]
  const a0 = r6(Math.min(...xs))
  const a1 = r6(Math.max(...xs))
  // stage H7: a view without a vertical datum places the window between the roof's own rows (eavesY, ridgeLineY)
  const direct = view.heights || view.roofAnchored === true
  if (!direct && (typeof f.eavesY !== 'number' || typeof f.ridgeLineY !== 'number')) return { status: 'NEEDS_EVIDENCE', code: 'VIEW_WITHOUT_HEIGHTS', why: `picture ${pic.n} has no height datum on the ${view.side.toLowerCase()} side (its ground misses the terrain datum): state eavesY and ridgeLineY, the rows of the roof's eaves line and ridge in that picture, and the window is placed between them` }
  let h0 = direct ? yOf(pr, box.y1) : Number.NaN
  let h1 = direct ? yOf(pr, box.y0) : Number.NaN
  const ax = alongAxis(view.side)
  const legacy0 = sideRoof(m, view.side, { lo: a0, hi: a1 })
  // v3.54.21: a slope stated as a roof PLANE (a hip, or a roof of a roof system) hosts a roof window as a parametric
  // gable does — the plane that falls towards this side over the box's stretch. Until now only a parametric gable did:
  // a house whose roofs were joined in valleys, or hipped, lost every roof window it had.
  const plane0 = slopePlane(m, view.side, { lo: a0, hi: a1 })
  // where both a roof apart and a plane run over the box's stretch, the host is the one whose heights hold the box
  // (between its eaves and its top); no kind of roof has priority over the other
  const holds = (eaves: number, top: number): boolean => h0 >= eaves - 0.15 && h1 <= top + 0.05
  const legacyHolds = legacy0 ? holds(levelOf(m, legacy0.levelId).elevation + legacy0.eaveOffset, levelOf(m, legacy0.levelId).elevation + legacy0.eaveOffset + Math.tan((legacy0.pitchDeg * Math.PI) / 180) * ((legacy0.ridgeAxis === 'X' ? legacy0.footprint.maxZ - legacy0.footprint.minZ : legacy0.footprint.maxX - legacy0.footprint.minX) / 2)) : false
  const planeHolds = plane0 ? holds(plane0.datum.y, Math.max(...plane0.boundary.map((v) => plane0.datum.y - Math.tan((plane0.pitchDeg * Math.PI) / 180) * ((v.x - plane0.datum.x) * plane0.downslope.x + (v.z - plane0.datum.z) * plane0.downslope.z)))) : false
  const legacy = legacy0 && (!plane0 || legacyHolds || !planeHolds) ? legacy0 : undefined
  const plane = legacy ? undefined : plane0
  if (!legacy && !plane) return { status: 'NEEDS_EVIDENCE', code: 'NO_PITCHED_ROOF', why: `the model has no pitched roof over ${a0.toFixed(2)}..${a1.toFixed(2)} m of the ${view.side.toLowerCase()} side` }
  if (legacy && (legacy.ridgeAxis === 'X') !== (ax === 'x')) return { status: 'NEEDS_EVIDENCE', code: 'SLOPE_SEEN_EDGE_ON', why: `${legacy.id}'s ridge runs across the ${view.side.toLowerCase()} side (a gable end): its slopes are seen edge-on there, and a window in a slope is placed from the elevation that sees the slope face-on` }
  // one host, however the roof is stated: its eaves line and height, its pitch, its depth in plan and its run along the side
  const roof = legacy
    ? { id: legacy.id, coll: 'roofs' as const, pitchDeg: legacy.pitchDeg, eaves: levelOf(m, legacy.levelId).elevation + legacy.eaveOffset, footprint: legacy.footprint, half: (ax === 'x' ? legacy.footprint.maxZ - legacy.footprint.minZ : legacy.footprint.maxX - legacy.footprint.minX) / 2, boundary: undefined as ReadonlyArray<{ x: number; z: number }> | undefined }
    : (() => { const q = plane as NonNullable<typeof plane>; const xs = q.boundary.map((v) => v.x); const zs = q.boundary.map((v) => v.z); const footprint = { minX: Math.min(...xs), maxX: Math.max(...xs), minZ: Math.min(...zs), maxZ: Math.max(...zs) }; return { id: q.id, coll: 'roofPlanes' as const, pitchDeg: q.pitchDeg, eaves: q.datum.y, footprint, half: ax === 'x' ? footprint.maxZ - footprint.minZ : footprint.maxX - footprint.minX, boundary: q.boundary as ReadonlyArray<{ x: number; z: number }> } })()
  const eaves = roof.eaves
  const tan = Math.tan((roof.pitchDeg * Math.PI) / 180)
  const fp = roof.footprint
  const half = roof.half
  if (!direct) {
    const heightOf = roofHeightOf(view, pic, p, f, eaves, eaves + half * tan)
    if (typeof heightOf !== "function") return heightOf
    h0 = heightOf(box.y1)
    h1 = heightOf(box.y0)
  }
  const t0 = r6((h0 - eaves) / tan)
  const t1 = r6((h1 - eaves) / tan)
  const [lo, hi] = ax === 'x' ? [fp.minX, fp.maxX] : [fp.minZ, fp.maxZ]
  const record = { bound: { frameId: view.frameId, side: view.side, box, hostId: roof.id, ids: [] as string[], values: { alongFrom: a0, alongTo: a1, aboveEavesFrom: r6(h0 - eaves), aboveEavesTo: r6(h1 - eaves), inFromEavesFrom: t0, inFromEavesTo: t1 } }, source: { frameId: pic.frameId, sourceByteHash: pic.sourceByteHash, crop: box } }
  if (!(a1 - a0 >= 0.3) || !(t1 - t0 >= 0.2) || t0 < -0.15 || t1 > half - 0.05 || a0 < lo - 0.05 || a1 > hi + 0.05) return { status: 'INVALID', code: 'NOT_ON_THE_SLOPE', why: `the box runs ${a0.toFixed(2)}..${a1.toFixed(2)} m along and ${(h0 - eaves).toFixed(2)}..${(h1 - eaves).toFixed(2)} m above the eaves of ${roof.id} (${t0.toFixed(2)}..${t1.toFixed(2)} m in from the eaves at ${roof.pitchDeg}°; the slope is ${half.toFixed(2)} m deep, ${lo.toFixed(2)}..${hi.toFixed(2)} m along): not a window on that slope`, record }
  const u0 = Math.max(0, t0)
  const near = view.side === 'FRONT' || view.side === 'LEFT'
  const [p0, p1] = ax === 'x' ? (near ? [fp.minZ + u0, fp.minZ + t1] : [fp.maxZ - t1, fp.maxZ - u0]) : near ? [fp.minX + u0, fp.minX + t1] : [fp.maxX - t1, fp.maxX - u0]
  const footprint = ax === 'x' ? { minX: a0, maxX: a1, minZ: r6(p0), maxZ: r6(p1) } : { minX: r6(p0), maxX: r6(p1), minZ: a0, maxZ: a1 }
  // on a plane the window must lie on the plane itself (a slope cut by a valley is not its bounding rectangle)
  if (roof.boundary) {
    const poly = roof.boundary
    const inside = (x: number, z: number): boolean => { let c = false; for (let i = 0, j = poly.length - 1; i < poly.length; j = i, i += 1) if (poly[i].z > z !== poly[j].z > z && x < ((poly[j].x - poly[i].x) * (z - poly[i].z)) / (poly[j].z - poly[i].z) + poly[i].x) c = !c; return c }
    const e = 0.03
    if (![[footprint.minX + e, footprint.minZ + e], [footprint.maxX - e, footprint.minZ + e], [footprint.maxX - e, footprint.maxZ - e], [footprint.minX + e, footprint.maxZ - e]].every(([x, z]) => inside(x, z))) return { status: 'INVALID', code: 'NOT_ON_THE_SLOPE', why: `the box does not lie wholly on ${roof.id} (the slope is cut there by a hip or a valley)`, record }
  }
  const clash = m.roofOpenings.find((o) => { const q = (o as { footprint?: { minX: number; maxX: number; minZ: number; maxZ: number } }).footprint; return !!q && Math.min(q.maxX, footprint.maxX) - Math.max(q.minX, footprint.minX) > 0.02 && Math.min(q.maxZ, footprint.maxZ) - Math.max(q.minZ, footprint.minZ) > 0.02 })
  if (clash) return { status: 'DUPLICATE', code: 'ROOF_OPENING_ALREADY_THERE', why: `${clash.id} already stands on that part of ${roof.id}: a roof opening is never doubled`, record }
  // the source gate on the roof's own band: the slope's rows (eaves to ridge) across the roof's run on this side
  const band = { x0: Math.min(pxOf(pr, lo), pxOf(pr, hi)), x1: Math.max(pxOf(pr, lo), pxOf(pr, hi)), y0: pyOf(pr, eaves + half * tan), y1: pyOf(pr, eaves) }
  const claimed = ctx.claims?.get(pic.frameId) ?? []
  const sup = supportOf(pic.raster, box, band, [box, ...claimed], tolPxOf(view), false, [box, ...claimed])
  const gate = { winner: (sup.z === null ? 'UNDECIDED' : sup.supported ? 'PROPOSED' : sup.z < SUPPORT_Z_MIN - HYPOTHESIS_Z_MARGIN ? 'CURRENT' : 'UNDECIDED') as HypothesisVerdict['winner'], proposedZ: sup.z, nullBoxes: sup.null.n, ...(sup.null.mode ? { nullMode: sup.null.mode } : {}), why: sup.z === null ? 'too few same-size places on the roof band to judge' : sup.supported ? `the source draws a framed element on the slope in the proposed box (z ${sup.z})` : `the source draws nothing distinct enough on the slope there (z ${sup.z})`, measure: 'BOX' as const }
  const id = `rw-fix-${view.side.toLowerCase()}-${stableShort(p.proposalId, (q) => m.roofOpenings.some((o) => o.id === q) || m.rooflights.some((o) => o.id === q), `rw-fix-${view.side.toLowerCase()}-`)}`
  const rec = { ...record, bound: { ...record.bound, ids: [id] }, gate }
  if (gate.winner === 'CURRENT') return { status: 'REJECTED_BY_SOURCE', code: 'SOURCE_SHOWS_NO_ROOF_WINDOW', why: gate.why, record: rec }
  if (gate.winner === 'UNDECIDED') return { status: 'NEEDS_EVIDENCE', code: 'SOURCE_UNDECIDED', why: gate.why, record: rec }
  const measure = (working: CanonicalBuildingModel): { failure?: string; measure: NonNullable<PatchRecord['measure']> } => {
    const built = working.roofOpenings.find((o) => o.id === id)
    const lit = working.rooflights.some((l) => (l as { roofOpeningId?: string }).roofOpeningId === id)
    return { ...(built && lit ? {} : { failure: `${id} was not built with its light on ${roof.id}` }), measure: { sourceVerified: built && lit ? true : null, builtSupportZ: sup.z, why: built && lit ? `${id} (ROOFLIGHT) cut in ${roof.id} ${t0.toFixed(2)}..${t1.toFixed(2)} m in from the eaves, with its light; the box is supported by the source (z ${sup.z})` : `${id} is not in the candidate` } }
  }
  return { commands: [{ type: 'cutRoofOpening', id, roofId: roof.id, kind: 'ROOFLIGHT', footprint }, { type: 'placeRooflight', id: `${id}-light`, roofOpeningId: id }] as BuildingCommand[], allowed: [`roofOpenings:${id}`, `rooflights:${id}-light`, `${roof.coll}:${roof.id}`], expect: { kind: 'CUSTOM', measure }, record: rec }
}

/** Stage H7: the most the main roof's rise drawn between the reader's two rows may differ from the model's (a ratio). */
export const ROOF_ROWS_RISE_RATIO = 1.33
/** Stage H7: the most a dormer's stated eaves are lifted to clear the slope at its front (m); more is not that slope's dormer. */
export const DORMER_EAVE_LIFT_MAX_M = 0.6

/**
 * Stage H7: the height of a row of an elevation for an element ON the roof (a dormer, a roof window). Through the view's
 * own vertical where it has one (the ground datum, or the apex on the ridge datum). Where it has none — the ground row
 * missed the terrain datum, the commonest refusal of a roof window in live runs — the roof is its own datum: the reader
 * names the rows of the main roof's eaves line and ridge in that picture (`eavesY`, `ridgeLineY`) and the element is
 * placed between the model's eaves and top of that slope by the share of the rise it stands at. The two rows must draw a
 * rise the registration's own scale agrees with (within `ROOF_ROWS_RISE_RATIO`): rows of another roof, or of a drawing
 * at another scale, are refused, never stretched.
 */
function roofHeightOf(view: BindView, pic: BindPicture, p: CorrectionProposal, f: PatchFields & { eavesY?: number }, eaves: number, top: number, preferRows = false): ((py: number) => number) | Refusal {
  const rowsGiven = typeof f.eavesY === 'number' && typeof f.ridgeLineY === 'number' && Number.isFinite(f.eavesY) && Number.isFinite(f.ridgeLineY)
  if ((view.heights || view.roofAnchored) && !(preferRows && rowsGiven)) return (py) => yOf(view.projection, py)
  if (typeof f.eavesY !== 'number' || typeof f.ridgeLineY !== 'number' || !Number.isFinite(f.eavesY) || !Number.isFinite(f.ridgeLineY)) return { status: 'NEEDS_EVIDENCE', code: 'VIEW_WITHOUT_HEIGHTS', why: `picture ${pic.n} has no height datum on the ${view.side.toLowerCase()} side (its ground misses the terrain datum): state eavesY and ridgeLineY, the rows of the main roof's eaves line and ridge in that picture, and the roof element is placed between them` }
  const e = toFrameY(pic, p, f.eavesY)
  const r = toFrameY(pic, p, f.ridgeLineY)
  if (!(e - r > 4)) return { status: 'INVALID', code: 'ROOF_ROWS_INVALID', why: `the eaves row (${f.eavesY}) must stand below the ridge row (${f.ridgeLineY})` }
  const rise = top - eaves
  const drawn = (e - r) * (view.projection.mppV ?? view.projection.mpp)
  // B3: rows the analyzer's own reader traced as this side's drawn roof lines (origin LOCAL, a dormer placed by share) are
  // the roof of this side by construction; a model's slope that rises otherwise is the model's error, not the rows'
  const ownLines = preferRows && p.origin === 'LOCAL'
  if (!(rise > 0.3) || (!ownLines && (drawn / rise > ROOF_ROWS_RISE_RATIO || rise / drawn > ROOF_ROWS_RISE_RATIO))) return { status: 'REJECTED_BY_SOURCE', code: 'ROOF_ROWS_DISAGREE', why: `the rows draw a rise of ${drawn.toFixed(2)} m at the registration's scale, the model's slope rises ${rise.toFixed(2)} m: not the rows of this roof` }
  return (py) => eaves + ((e - py) / (e - r)) * rise
}

/**
 * Stage H7 — ADD_DORMER (registry 1.16.0): a dormer stated on the elevation of the side it faces, built on ANY model.
 *
 * Until now a dormer had one consumer, the drawings' solver's rebuild (`ROOF_FEATURE`): a model whose body was built from
 * a read (massing) — the commonest path on a house the plan reader cannot segment — refused every dormer a reviewer
 * proposed (ROOF_FEATURE_NEEDS_LOCAL_REBUILD), and the description pass had no operation for one at all. Here the box is
 * placed through the elevation's registration like a roof window: its run along the side, its own eaves (y1) and apex
 * (y0) heights. The host is the slope falling towards that side over the box's run; a legacy gable is first restated as
 * its two planes, one roof (`restateLegacyGable`: the same surfaces), because the model cuts a dormer only in a plane.
 * The model's own rule then lays it out (`layoutDormer` through `createDormer`): the hole in the slope, the front wall,
 * the cheeks, its roof dying into the slope along valleys; the host roof's assembly holds the dormer and its cut, so the
 * roof stays ONE roof and its module trims round the hole. The front stands where `front` says — FLUSH directly behind
 * the facade wall under it, SET_BACK up the slope by the same convention as the drawings' path (its bounds are shared:
 * `ROOF_FEATURE_BOUNDS`) — and a glazed front gets a window by the same convention. Refused by name: a gable end seen
 * from the side (no slope faces it), a view without heights, a box off the slope, narrower than 0.8 m or wider than 60 %
 * of the eaves (that is a wing or a storey), an own pitch outside 12–70°, a hole that leaves the slope or meets another
 * roof opening, a source that shows nothing distinct there. Its metres come from a picture through a registration:
 * visual, not a quantity.
 */
function bindAddDormer(ctx: Ctx, p: CorrectionProposal): Bound | Refusal {
  const m = ctx.model
  const f = p.patch ?? {}
  const B = ROOF_FEATURE_BOUNDS
  // stage H7: the structure read's wall dormer on a body built from a read — the read's own shares of the side and of the
  // main rise (analyzer-made, never offered to a reviewer); no picture to place it through and none to gate it against
  const read = p.origin === 'STRUCTURE' && f.dormerShares ? f.dormerShares : undefined
  if (!read && !finiteBox(f.box)) return { status: 'INVALID', code: 'NO_BOX', why: 'ADD_DORMER states the dormer\'s box in a source elevation (x0 < x1, y0 < y1)' }
  if (f.dormerType !== 'GABLE' && f.dormerType !== 'EYEBROW' && f.dormerType !== 'SHED' && f.dormerType !== 'FLAT') return { status: 'INVALID', code: 'MISSING_FIELD', why: 'ADD_DORMER states its own roof (dormerType GABLE, SHED or FLAT)' }
  if (f.front !== 'FLUSH' && f.front !== 'SET_BACK') return { status: 'INVALID', code: 'MISSING_FIELD', why: 'ADD_DORMER states where its front stands (front FLUSH or SET_BACK)' }
  let placed: { pic: BindPicture; view: BindView; box: Box; pr: Projection } | undefined
  let side: Side
  let a0: number
  let a1: number
  if (read) {
    if (!(SIDES as readonly string[]).includes(p.targetId)) return { status: 'INVALID', code: 'UNKNOWN_TARGET', why: `${p.targetId} is not a side` }
    side = p.targetId as Side
    const sr = sideRange(m, side)
    if (!sr) return { status: 'NEEDS_EVIDENCE', code: 'NO_SIDE', why: `the model has no walls on the ${side.toLowerCase()} side` }
    // shares run from the side's left end as seen from outside (FRONT and RIGHT: the low coordinate)
    const at = (s: number): number => (side === 'FRONT' || side === 'RIGHT' ? sr.lo + s * (sr.hi - sr.lo) : sr.hi - s * (sr.hi - sr.lo))
    a0 = r6(Math.min(at(read.from), at(read.to)))
    a1 = r6(Math.max(at(read.from), at(read.to)))
  } else {
    const at = elevationOf(ctx, p, f.picture, 'ALONG')
    if ('status' in at) return at
    const box = toFrame(at.pic, p, f.box as Box)
    if (!inPicture(at.pic, box)) return { status: 'INVALID', code: 'OUT_OF_PICTURE', why: `the box lies outside picture ${at.pic.n}` }
    placed = { pic: at.pic, view: at.view, box, pr: at.view.projection }
    side = at.view.side
    a0 = r6(Math.min(alongOf(placed.pr, box.x0), alongOf(placed.pr, box.x1)))
    a1 = r6(Math.max(alongOf(placed.pr, box.x0), alongOf(placed.pr, box.x1)))
  }
  const ax = alongAxis(side)
  const record = { bound: { frameId: placed?.view.frameId ?? '', side, ...(placed ? { box: placed.box } : {}), ids: [] as string[], values: { alongFrom: a0, alongTo: a1 } as Record<string, number> }, ...(placed ? { source: { frameId: placed.pic.frameId, sourceByteHash: placed.pic.sourceByteHash, crop: placed.box } } : {}) }
  // the host: a slope stated as a plane, or a legacy gable restated as its two planes (the same surfaces, one roof)
  const range = { lo: a0, hi: a1 }
  let base = m
  let restated: string | undefined
  let plane = slopePlane(m, side, range)
  const legacy = sideRoof(m, side, range)
  const planeRun = (q: typeof plane): number => (q ? Math.max(0, Math.min(Math.max(...q.boundary.map((v) => (ax === 'x' ? v.x : v.z))), a1) - Math.max(Math.min(...q.boundary.map((v) => (ax === 'x' ? v.x : v.z))), a0)) : 0)
  if (legacy && legacy.kind === 'GABLE' && legacy.pitchDeg > 0 && planeRun(plane) < a1 - a0 - 0.05) {
    const legacyRun = Math.max(0, Math.min(ax === 'x' ? legacy.footprint.maxX : legacy.footprint.maxZ, a1) - Math.max(ax === 'x' ? legacy.footprint.minX : legacy.footprint.minZ, a0))
    if (legacyRun > planeRun(plane)) {
      if ((legacy.ridgeAxis === 'X') !== (ax === 'x')) return { status: 'NEEDS_EVIDENCE', code: 'SLOPE_SEEN_EDGE_ON', why: `${legacy.id}'s ridge runs across the ${side.toLowerCase()} side (a gable end): no slope faces that side, and a dormer stands in a slope seen face-on`, record }
      const r = restateLegacyGable(m, legacy.id)
      if ('why' in r) return { status: 'UNSUPPORTED_OPERATION', code: 'REPRESENTATION_LIMIT', why: `${legacy.id} cannot carry a dormer: the model cuts a dormer only in a roof plane, and the gable cannot be restated as its planes — ${r.why}`, record }
      base = r.model
      restated = legacy.id
      plane = slopePlane(base, side, range)
    }
  }
  if (!plane) return { status: 'NEEDS_EVIDENCE', code: 'NO_PITCHED_ROOF', why: `the model has no pitched slope falling towards the ${side.toLowerCase()} side over ${a0.toFixed(2)}..${a1.toFixed(2)} m`, record }
  const host = plane
  const d = host.downslope
  const out = side === 'FRONT' ? { x: 0, z: -1 } : side === 'REAR' ? { x: 0, z: 1 } : side === 'LEFT' ? { x: -1, z: 0 } : { x: 1, z: 0 }
  const sgn = ax === 'x' ? out.z : out.x
  const acrossOf = (v: { x: number; z: number }): number => (ax === 'x' ? v.z : v.x)
  const alongV = (v: { x: number; z: number }): number => (ax === 'x' ? v.x : v.z)
  // the slope's eaves edge (its outermost line towards the side), its run along the side there and its top
  const edge = sgn < 0 ? Math.min(...host.boundary.map(acrossOf)) : Math.max(...host.boundary.map(acrossOf))
  const onEdge = host.boundary.filter((v) => Math.abs(acrossOf(v) - edge) < 1e-3).map(alongV)
  const [e0, e1] = onEdge.length >= 2 ? [Math.min(...onEdge), Math.max(...onEdge)] : [Math.min(...host.boundary.map(alongV)), Math.max(...host.boundary.map(alongV))]
  const hostEaveY = host.datum.y
  const hostTop = Math.max(...host.boundary.map((v) => roofPlaneTopAt(host, v.x, v.z)))
  const tanH = Math.tan((host.pitchDeg * Math.PI) / 180)
  let eaveY: number
  let topY: number
  if (placed) {
    // B3: a dormer whose reader names the main roof's drawn rows is placed between them by its share of the drawn rise
    // (the registry's own reading of eavesY / ridgeLineY), even on a view with heights: the model's eaves can stand a
    // metre off the drawn line on a body registered by its ridge, and a height through the view then misses the slope
    const heightOf = roofHeightOf(placed.view, placed.pic, p, f, hostEaveY, hostTop, true)
    if (typeof heightOf !== 'function') return { ...heightOf, record }
    eaveY = r6(heightOf(placed.box.y1))
    topY = r6(heightOf(placed.box.y0))
  } else {
    // the read's shares of the main rise, on this slope's own eaves and top
    eaveY = r6(hostEaveY + (read?.eave ?? 0) * (hostTop - hostEaveY))
    topY = r6(hostEaveY + (read?.ridge ?? 0) * (hostTop - hostEaveY))
  }
  record.bound.values = { ...record.bound.values, eaveY, topY }
  const adjustments: string[] = []
  if (a1 - a0 < B.minWidthM) return { status: 'INVALID', code: 'OUT_OF_RANGE', why: `${(a1 - a0).toFixed(2)} m wide: narrower than ${B.minWidthM} m is a stack or a vent, not a dormer`, record }
  if (a1 - a0 > B.maxEaveShare * (e1 - e0)) return { status: 'INVALID', code: 'OUT_OF_RANGE', why: `${(a1 - a0).toFixed(2)} m wide on eaves of ${(e1 - e0).toFixed(2)} m: more than ${B.maxEaveShare * 100} % of the eaves is a wing or another storey (a body), not a dormer`, record }
  if (a0 < e0 + B.endMarginM || a1 > e1 - B.endMarginM) {
    const w = a1 - a0
    const n0 = Math.min(Math.max(a0, e0 + B.endMarginM), e1 - B.endMarginM - w)
    if (Math.abs(n0 - a0) > 0.5) return { status: 'INVALID', code: 'NOT_ON_THE_SLOPE', why: `it would stand ${a0.toFixed(2)}..${a1.toFixed(2)} m along eaves that run ${e0.toFixed(2)}..${e1.toFixed(2)} m: off the slope's end`, record }
    adjustments.push(`moved ${(n0 - a0).toFixed(2)} m along the eaves to keep ${B.endMarginM} m from the slope's end`)
    a0 = r6(n0)
    a1 = r6(n0 + w)
  }
  if (!(eaveY > hostEaveY + 0.1) || !(topY > eaveY + (f.dormerType === 'FLAT' ? -1 : 0.05))) return { status: 'INVALID', code: 'NOT_ON_THE_SLOPE', why: `its own eaves at ${eaveY.toFixed(2)} m and top at ${topY.toFixed(2)} m do not stand on the slope of ${host.id} (eaves ${hostEaveY.toFixed(2)} m, top ${hostTop.toFixed(2)} m): y1 is the dormer's OWN eaves, above the main eaves`, record }
  let ridgeY: number | undefined
  const crowned = f.dormerType === 'GABLE' || f.dormerType === 'EYEBROW'
  if (crowned) {
    ridgeY = topY
    if (ridgeY > hostTop - B.ridgeClearM) {
      adjustments.push(`its ridge lowered ${(ridgeY - (hostTop - B.ridgeClearM)).toFixed(2)} m to stay ${B.ridgeClearM} m under the roof's`)
      ridgeY = r6(hostTop - B.ridgeClearM)
    }
    const pitch = (Math.atan((ridgeY - eaveY) / ((a1 - a0) / 2)) * 180) / Math.PI
    if (pitch < B.pitchDeg[0] || pitch > B.pitchDeg[1]) return { status: 'INVALID', code: 'OUT_OF_RANGE', why: `its own slopes would pitch ${pitch.toFixed(0)}°: outside ${B.pitchDeg[0]}–${B.pitchDeg[1]}°, the box does not describe a gable dormer (y0 its apex, y1 its own eaves)`, record }
  }
  const shedPitchDeg = f.dormerType === 'SHED' ? r6(Math.max(6, host.pitchDeg - 22)) : undefined
  // the front face: directly behind the facade wall under the slope (FLUSH), or up the slope by convention (SET_BACK)
  const facade = m.walls.filter((w) => w.kind === 'EXTERIOR' && Math.abs(acrossOf(w.start) - acrossOf(w.end)) < 1e-3 && Math.min(Math.max(alongV(w.start), alongV(w.end)), a1) - Math.max(Math.min(alongV(w.start), alongV(w.end)), a0) > 0.2 && (acrossOf(w.start) - edge) * -sgn >= -0.05 && (acrossOf(w.start) - edge) * -sgn < 1.5)
  const wall = [...facade].sort((x, y) => (acrossOf(y.start) - acrossOf(x.start)) * sgn)[0]
  // a wall is stated by its outer-face line (its body runs inward by its thickness)
  const face = wall ? acrossOf(wall.start) : edge
  const faceInset = (edge - face) * sgn
  const wallBack = (wall?.thickness ?? B.wallThicknessM) + B.flushInsetM
  let back = Math.max(B.flushInsetM, faceInset + wallBack)
  if (f.front === 'FLUSH') adjustments.push(`its front stands ${wallBack.toFixed(2)} m behind the facade's outer face (directly behind ${wall ? wall.id : 'the slope\'s edge'}): the model keeps two walls out of one place`)
  else back = Math.max(faceInset + wallBack, faceInset + B.minSetBackM, (eaveY - B.setBackFaceM - hostEaveY) / tanH)
  const across = r6(edge - sgn * back)
  const front = ax === 'x' ? { start: { x: a0, z: across }, end: { x: a1, z: across } } : { start: { x: across, z: a0 }, end: { x: across, z: a1 } }
  // a dormer's own eaves stand above the slope at its front (that is what makes it a dormer): eaves read up to
  // `DORMER_EAVE_LIFT_MAX_M` too low to clear it — an estimate, or the slope built a little higher than drawn — are lifted
  // to clear it, named; more than that is not this slope's dormer
  const frontTop = roofPlaneTopAt(host, front.start.x, front.start.z)
  const dropOf = (e: number): number => (crowned && ridgeY !== undefined ? B.roofThicknessM / Math.cos(Math.atan((ridgeY - e) / ((a1 - a0) / 2) * (f.dormerType === 'EYEBROW' ? 11 / 6 : 1))) : B.roofThicknessM)
  let lift = 0
  for (let k = 0; k < 3; k += 1) { const need = frontTop + dropOf(eaveY + lift) + 0.05 - eaveY; if (need > lift) lift = need }
  if (lift > 0) {
    if (lift > DORMER_EAVE_LIFT_MAX_M) return { status: 'INVALID', code: 'LAYOUT_REFUSED', why: `its eaves at ${eaveY.toFixed(2)} m stand ${lift.toFixed(2)} m too low to clear ${host.id} at its front (the slope stands at ${frontTop.toFixed(2)} m there): not a dormer of this slope`, record }
    const lifted = r6(eaveY + lift)
    if (crowned && ridgeY !== undefined && (Math.atan((ridgeY - lifted) / ((a1 - a0) / 2)) * 180) / Math.PI < B.pitchDeg[0]) return { status: 'INVALID', code: 'LAYOUT_REFUSED', why: `its eaves lifted to clear the slope at its front (${lifted.toFixed(2)} m) would leave its own slopes under ${B.pitchDeg[0]}°`, record }
    adjustments.push(`its eaves lifted ${lift.toFixed(2)} m (${eaveY.toFixed(2)} → ${lifted.toFixed(2)} m) to clear the slope at its front`)
    eaveY = lifted
  }
  const laid = layoutDormer({ type: f.dormerType, host, front, eaveY, ...(ridgeY !== undefined ? { ridgeY } : {}), ...(shedPitchDeg !== undefined ? { shedPitchDeg } : {}), wallThickness: B.wallThicknessM, roofThickness: B.roofThicknessM, frontOverhang: B.frontOverhangM })
  if (!laid.ok) return { status: 'INVALID', code: 'LAYOUT_REFUSED', why: `the model's dormer rule refuses it on ${host.id}: ${laid.reason}`, record }
  const L = laid.layout
  const insidePoly = (q: { x: number; z: number }, poly: ReadonlyArray<{ x: number; z: number }>): boolean => { let c = false; for (let i = 0, j = poly.length - 1; i < poly.length; j = i, i += 1) if (poly[i].z > q.z !== poly[j].z > q.z && q.x < ((poly[j].x - poly[i].x) * (q.z - poly[i].z)) / (poly[j].z - poly[i].z) + poly[i].x) c = !c; return c }
  const shrink = (q: { x: number; z: number }): { x: number; z: number } => { const cx = L.cutOutline.reduce((s, v) => s + v.x, 0) / L.cutOutline.length; const cz = L.cutOutline.reduce((s, v) => s + v.z, 0) / L.cutOutline.length; return { x: q.x + (cx - q.x) * 1e-3, z: q.z + (cz - q.z) * 1e-3 } }
  if (L.cutOutline.some((q) => !insidePoly(shrink(q), host.boundary))) return { status: 'INVALID', code: 'NOT_ON_THE_SLOPE', why: `the hole it cuts leaves ${host.id} (it reaches past the ridge, a hip or a valley)`, record }
  const cb = { minX: Math.min(...L.cutOutline.map((q) => q.x)), maxX: Math.max(...L.cutOutline.map((q) => q.x)), minZ: Math.min(...L.cutOutline.map((q) => q.z)), maxZ: Math.max(...L.cutOutline.map((q) => q.z)) }
  const hits = (q: { minX: number; maxX: number; minZ: number; maxZ: number }): boolean => Math.min(q.maxX, cb.maxX) - Math.max(q.minX, cb.minX) > 0.02 && Math.min(q.maxZ, cb.maxZ) - Math.max(q.minZ, cb.minZ) > 0.02
  // a stack may rise through the dormer's own roof (a penetration the roof module trims round), never through its front wall or a cheek
  const throughWall = (q: { minX: number; maxX: number; minZ: number; maxZ: number }): boolean => [L.frontWall, ...L.cheeks].some((w) => { const t = w.thickness; const xs = [w.start.x, w.end.x]; const zs = [w.start.z, w.end.z]; return Math.min(q.maxX, Math.max(...xs) + t) - Math.max(q.minX, Math.min(...xs) - t) > 0 && Math.min(q.maxZ, Math.max(...zs) + t) - Math.max(q.minZ, Math.min(...zs) - t) > 0 })
  const clash = [...base.roofOpenings.filter((o) => o.roofId === host.id && hits(o.footprint)).map((o) => o.id), ...base.chimneys.filter((c) => hits(c.footprint) && throughWall(c.footprint)).map((c) => c.id)]
  if (clash.length > 0) return { status: 'DUPLICATE', code: 'ROOF_OPENING_ALREADY_THERE', why: `${clash.join(', ')} already stand${clash.length === 1 ? 's' : ''} where the dormer would cut ${host.id}: two readings of one place, neither set aside here`, record }
  // the source gate on the roof's own band, as for a roof window: the source draws something distinct in the box (B3: the
  // band between the drawn rows the reader named, where it named them)
  const rowsBand = placed && typeof f.eavesY === 'number' && typeof f.ridgeLineY === 'number' ? { y0: toFrameY(placed.pic, p, f.ridgeLineY), y1: toFrameY(placed.pic, p, f.eavesY) } : undefined
  // B3: where the reader names the main eaves row, what is held against the band is the dormer's FRONT as drawn — its
  // cheeks from its own eaves down to the main eaves line, a wall standing in the slope. The box from its apex to its own
  // eaves is mostly its own small roof (a triangle in a rectangle): its border draws no edge a box could find, and a
  // gable dormer the picture draws plainly scored as nothing (stage B2: every local dormer refused).
  const frontBox: Box | undefined = placed && rowsBand && rowsBand.y1 - placed.box.y1 >= 4 ? { x0: placed.box.x0, x1: placed.box.x1, y0: placed.box.y1, y1: rowsBand.y1 } : undefined
  const claimsOf = (extra: Box[]): Box[] => (placed ? [placed.box, ...extra, ...(ctx.claims?.get(placed.pic.frameId) ?? [])] : extra)
  const bandX = placed ? { x0: Math.min(pxOf(placed.pr, e0), pxOf(placed.pr, e1)), x1: Math.max(pxOf(placed.pr, e0), pxOf(placed.pr, e1)) } : { x0: 0, x1: 0 }
  const supBox = placed ? supportOf(placed.pic.raster, placed.box, { ...bandX, ...(rowsBand ?? { y0: pyOf(placed.pr, hostTop), y1: pyOf(placed.pr, hostEaveY) }) }, claimsOf(frontBox ? [frontBox] : []), tolPxOf(placed.view), false, claimsOf(frontBox ? [frontBox] : [])) : undefined
  // the front's own rows only: the band over them is the slope beside the dormer, never the sky a hip leaves at the ridge
  const supFront = placed && frontBox ? supportOf(placed.pic.raster, frontBox, { ...bandX, y0: frontBox.y0, y1: frontBox.y1 }, claimsOf([frontBox]), tolPxOf(placed.view), false, claimsOf([frontBox])) : undefined
  const better = supFront && supFront.z !== null && (supBox?.z === null || supBox === undefined || supFront.z > supBox.z) ? supFront : supBox
  // A glazed triangular front has no horizontal top edge. Test its actual
  // two slopes against the same shape elsewhere in the registered roof band.
  const crown = (() => {
    if (!placed || !rowsBand || f.dormerType !== 'GABLE' || p.origin !== 'LOCAL' || better?.supported) return
    const { x0, x1, y0, y1 } = placed.box
    const poly: [number, number][] = [[x0, y1], [(x0 + x1) / 2, y0], [x1, y1]]
    if (frontBox && f.front === 'FLUSH') {
      poly.unshift([x0, frontBox.y1])
      poly.push([x1, frontBox.y1])
    }
    return supportOfPolygon(placed.pic.raster, poly, { ...bandX, ...rowsBand }, claimsOf(frontBox ? [frontBox] : []), tolPxOf(placed.view))
  })()
  const sup = (crown?.supported ? crown : better) ?? { z: 0, supported: true, null: { n: 0, mode: undefined as "JOINT" | "CLAIMS_ROBUST" | "DISPLACED" | undefined } }
  const gate = !placed ? { winner: 'PROPOSED' as HypothesisVerdict['winner'], proposedZ: null, nullBoxes: 0, why: 'stated by the structure read (its own shares of the side and of the rise): no picture to hold it against', measure: 'BOX' as const } : { winner: (sup.z === null ? 'UNDECIDED' : sup.supported ? 'PROPOSED' : sup.z < SUPPORT_Z_MIN - HYPOTHESIS_Z_MARGIN ? 'CURRENT' : 'UNDECIDED') as HypothesisVerdict['winner'], proposedZ: sup.z, nullBoxes: sup.null.n, ...(sup.null.mode ? { nullMode: sup.null.mode } : {}), why: sup.z === null ? 'too few same-size places on the roof band to judge' : sup.supported ? `the source draws an element of its own on the slope in the proposed box (z ${sup.z})` : `the source draws nothing distinct enough on the slope there (z ${sup.z})`, measure: crown?.supported ? 'POLYGON' as const : 'BOX' as const }
  const id = `dormer-${side.toLowerCase()}-${stableShort(p.proposalId, (q) => base.assemblies.some((a) => a.id === q), `dormer-${side.toLowerCase()}-`)}`
  const rec = { ...record, bound: { ...record.bound, hostId: host.id, ids: [id], values: { ...record.bound.values, alongFrom: a0, alongTo: a1, ...(ridgeY !== undefined ? { ridgeY } : {}), frontAcross: across } }, gate }
  if (gate.winner === 'CURRENT') return { status: 'REJECTED_BY_SOURCE', code: 'SOURCE_SHOWS_NO_DORMER', why: gate.why, record: rec }
  if (gate.winner === 'UNDECIDED') return { status: 'NEEDS_EVIDENCE', code: 'SOURCE_UNDECIDED', why: gate.why, record: rec }
  // a window by convention where the front shows glazing and the wall under the dormer's roof holds one
  let window: { width: number; height: number; sillAboveRoof: number } | undefined
  if (f.glazed) {
    const W = L.width
    const width = r6(Math.min(W - 0.5, Math.max(0.6, W * 0.6)))
    const offset = (W - width) / 2
    const headroom = Math.min(L.frontUndersideAt(offset), L.frontUndersideAt(offset + width)) - L.frontWall.baseY
    const height = r6(Math.min(1.6, headroom - L.hostDropAtFront - 0.3 - 0.12))
    if (width >= 0.5 && offset > 0.06 && height >= 0.45) window = { width, height, sillAboveRoof: 0.3 }
    else adjustments.push('no window placed: the front wall under its roof is too small to hold one by convention')
  }
  const hostRoof = base.assemblies.find((a) => a.kind === 'ROOF' && a.planeIds.includes(host.id))
  const whyBuilt = `${placed ? 'read from a picture by the consultant' : 'stated by the structure read'}: a ${f.dormerType.toLowerCase()} dormer${f.front === 'FLUSH' ? ' whose front continues the facade' : ' set back on the slope'} on ${host.id}, ${a0.toFixed(2)}..${a1.toFixed(2)} m along the ${side.toLowerCase()} side, its eaves at ${eaveY.toFixed(2)} m${ridgeY !== undefined ? `, its ridge at ${ridgeY.toFixed(2)} m` : ''} (${placed ? `through the registration of picture ${placed.pic.n}` : 'by the read’s own shares of the side and of the rise'}: a visual approximation, not a quantity)${restated ? `; ${restated} restated as its two planes, one roof, to carry it` : ''}${adjustments.length > 0 ? `; ${adjustments.join('; ')}` : ''}`
  const cmd = { type: 'createDormer', id, evidence: { status: 'VISUAL_INFERRED', interpretation: whyBuilt }, hostPlaneId: host.id, ...(hostRoof ? { hostRoofAssemblyId: hostRoof.id } : {}), dormerType: f.dormerType, front, eaveY, ...(ridgeY !== undefined ? { ridgeY } : {}), ...(shedPitchDeg !== undefined ? { shedPitchDeg } : {}), wallThickness: B.wallThicknessM, roofThickness: B.roofThicknessM, frontOverhang: B.frontOverhangM, ...(host.materialId ? { roofMaterialId: host.materialId } : {}), ...(wall?.materialId ? { wallMaterialId: wall.materialId } : {}), ...(window ? { window } : {}) } as unknown as BuildingCommand
  let failed: string | undefined
  const transform = (x: CanonicalBuildingModel): CanonicalBuildingModel => {
    let y = x
    if (restated) {
      const r = restateLegacyGable(y, restated)
      if ('why' in r) { failed = r.why; return x }
      y = r.model
    }
    // B3: the attic's partitions that run into the front (or along it) stop at it — the room ends at the dormer's front
    const cleared = clearPartitionsForFront(y, host.levelId, { start: L.frontWall.start, end: L.frontWall.end, thickness: L.frontWall.thickness }, host.downslope)
    if ('why' in cleared) { failed = cleared.why; return x }
    y = cleared.model
    clearanceNotes = cleared.notes
    const res = applyCommands(y, [cmd])
    if (res.failedAt !== undefined) { failed = ((res.results[res.failedAt] as { errors?: Array<{ message: string }> }).errors ?? []).map((e) => e.message).join('; '); return x }
    return res.model
  }
  let clearanceNotes: string[] = []
  const measure = (working: CanonicalBuildingModel): { failure?: string; measure: NonNullable<PatchRecord['measure']> } => {
    const why = clearanceNotes.length > 0 ? `${whyBuilt}; ${clearanceNotes.join('; ')}` : whyBuilt
    const built = working.assemblies.find((a) => a.id === id && a.kind === 'DORMER')
    const held = working.assemblies.some((a) => a.kind === 'ROOF' && a.dormerIds.includes(id))
    return built && (held || !hostRoof) ? { measure: { sourceVerified: true, builtSupportZ: sup.z, why } } : { failure: failed ? `the model refused the dormer: ${failed}` : `${id} was not built${built ? ' into its roof' : ''}`, measure: { sourceVerified: null, why: 'not applied' } }
  }
  return { commands: [], transform, allowed: ['roofs:*', 'roofPlanes:*', 'roofEdges:*', 'roofOpenings:*', 'assemblies:*', 'walls:*', 'wallPanels:*', 'openings:*', 'windows:*', 'relationships:*', 'wallJunctions:*'], expect: { kind: 'CUSTOM', measure }, record: rec }
}

/** v3.54.21: the roof PLANE that falls towards `side` over a stretch of it (the slope an elevation of that side sees face-on), the largest share first. */
export function slopePlane(m: CanonicalBuildingModel, side: Side, range: { lo: number; hi: number }): CanonicalBuildingModel['roofPlanes'][number] | undefined {
  const ax = alongAxis(side)
  const towards = side === 'FRONT' ? { x: 0, z: -1 } : side === 'REAR' ? { x: 0, z: 1 } : side === 'LEFT' ? { x: -1, z: 0 } : { x: 1, z: 0 }
  return m.roofPlanes.filter((q) => q.pitchDeg > 0 && q.downslope.x * towards.x + q.downslope.z * towards.z > 0.9).map((q) => {
    const vs = q.boundary.map((v) => (ax === 'x' ? v.x : v.z))
    return { q, share: Math.max(0, Math.min(Math.max(...vs), range.hi) - Math.max(Math.min(...vs), range.lo)) }
  }).filter((o) => o.share > 0).sort((a, b) => b.share - a.share || a.q.id.localeCompare(b.q.id))[0]?.q
}

/** v3.54.17 R3: the most the two ends of one drawn roof may differ in overhang before it is not read as one overhang. */
export const OVERHANG_END_SPREAD_M = 0.4
/** A difference from the model's overhang below this is the drawing's resolution, not a correction. */
export const OVERHANG_MIN_CHANGE_M = 0.1

/**
 * SET_ROOF_OVERHANG: how far the roof stands past the walls, read on a source elevation through its registration — the
 * drawn roof's two ends against the drawn walls' two outer corners. Before R3 every roof the analyzer built or set had no
 * overhang at all (createRoof overhang 0): the eaves and verges ended flush with the walls, where the drawings show the
 * roof standing out. Both ends are read; each must be ≥ 0 (a drawn roof narrower than its walls is not an overhang) and
 * ≤ MAX_OVERHANG_M, and they must agree within OVERHANG_END_SPREAD_M; the walls must land on the side's walls at that
 * registration (the drawing's walls are the model's). The roof takes their mean (one overhang per roof in the model).
 */
function bindOverhang(ctx: Ctx, p: CorrectionProposal): Bound | Refusal {
  const m = ctx.model
  const f = p.patch ?? {}
  const roof = m.roofs.find((r) => r.id === p.targetId)
  if (!roof) return { status: 'INVALID', code: 'UNKNOWN_TARGET', why: `${p.targetId} is not a roof of this revision` }
  const xs = [f.roofLeftX, f.roofRightX, f.wallLeftX, f.wallRightX]
  if (!xs.every((v) => typeof v === 'number' && Number.isFinite(v))) return { status: 'INVALID', code: 'NO_ANCHORS', why: 'SET_ROOF_OVERHANG states roofLeftX, roofRightX, wallLeftX and wallRightX' }
  const at = elevationOf(ctx, p, f.picture, 'ALONG')
  if ('status' in at) return at
  const { pic, view } = at
  const [rl, rr, wl, wr] = (xs as number[]).map((x) => toFrameX(pic, p, x))
  if (!(rr > rl && wr > wl)) return { status: 'INVALID', code: 'NO_ANCHORS', why: 'the roof\'s and the walls\' ends are not left before right' }
  const pr = view.projection
  const range = sideRange(m, view.side)
  if (!range) return { status: 'INVALID', code: 'NO_SUCH_SIDE', why: `the model has no exterior wall on the ${view.side.toLowerCase()} side` }
  const wa = [alongOf(pr, wl), alongOf(pr, wr)].sort((a, b) => a - b)
  const tolWall = Math.max(0.15, 3 * view.alongErrorM)
  if (Math.abs(wa[0] - range.lo) > tolWall || Math.abs(wa[1] - range.hi) > tolWall) return { status: 'REJECTED_BY_SOURCE', code: 'WALLS_NOT_THE_SIDE', why: `at this registration the drawn walls stand ${wa[0].toFixed(2)}..${wa[1].toFixed(2)} m along the ${view.side.toLowerCase()} side, the model's ${range.lo.toFixed(2)}..${range.hi.toFixed(2)} m (tolerance ${tolWall.toFixed(2)} m): the overhang would be measured from other walls` }
  const left = (wl - rl) * pr.mpp
  const right = (rr - wr) * pr.mpp
  const record = { bound: { frameId: pic.frameId, ids: [roof.id], values: { leftM: r6(left), rightM: r6(right) } }, source: { frameId: pic.frameId, sourceByteHash: pic.sourceByteHash } }
  // a drawn end a pixel or two inside the wall corner is the drawing's line width, not a negative overhang
  const noise = Math.max(0.03, 2 * pr.mpp)
  if (left < -noise || right < -noise) return { status: 'REJECTED_BY_SOURCE', code: 'ROOF_NARROWER_THAN_WALLS', why: `the drawn roof ends ${left.toFixed(2)} / ${right.toFixed(2)} m past the walls: narrower than the walls is not an overhang`, record }
  if (Math.max(left, right) > MAX_OVERHANG_M) return { status: 'NEEDS_EVIDENCE', code: 'IMPLAUSIBLE_OVERHANG', why: `the drawn roof stands ${left.toFixed(2)} / ${right.toFixed(2)} m past the walls; more than ${MAX_OVERHANG_M} m is a canopy or another body's roof, not this roof's overhang`, record }
  const cm = (v: number): number => Math.round(Math.max(0, v) * 100) / 100
  const ax = alongAxis(view.side)
  const ridgeAx = roof.ridgeAxis === 'Z' ? 'z' : 'x'
  const f0 = roof.footprint
  const [fLo, fHi] = ax === 'x' ? [f0.minX, f0.maxX] : [f0.minZ, f0.maxZ]
  if (roof.kind !== 'FLAT' && ax === ridgeAx) {
    // an eaves-side elevation: the roof's two ends past the walls are its VERGES, read end by end (they may differ). The
    // roof is lengthened along its ridge to them (its eaves, ridge and slopes are unchanged by a longer ridge); the
    // all-round overhang already in the model counts towards them.
    const tolEnd = Math.max(0.15, 3 * view.alongErrorM)
    if (fLo > range.lo + tolEnd) return { status: 'NEEDS_EVIDENCE', code: 'ROOF_NOT_AT_SIDE_ENDS', why: `${roof.id} does not reach the ${view.side.toLowerCase()} side's ends (${fLo.toFixed(2)}..${fHi.toFixed(2)} vs ${range.lo.toFixed(2)}..${range.hi.toFixed(2)} m): its verges are not the drawn roof's ends`, record }
    if (fHi < range.hi - tolEnd) return { status: 'NEEDS_EVIDENCE', code: 'ROOF_NOT_AT_SIDE_ENDS', why: `${roof.id} does not reach the ${view.side.toLowerCase()} side's ends (${fLo.toFixed(2)}..${fHi.toFixed(2)} vs ${range.lo.toFixed(2)}..${range.hi.toFixed(2)} m): its verges are not the drawn roof's ends`, record }
    // which drawn end is the low end of the axis: the registration's own sign
    const [vLo, vHi] = pr.alongSign > 0 ? [left, right] : [right, left]
    const lo = r6(range.lo - Math.max(0, cm(vLo) - roof.overhang))
    const hi = r6(range.hi + Math.max(0, cm(vHi) - roof.overhang))
    if (Math.abs(lo - fLo) < OVERHANG_MIN_CHANGE_M && Math.abs(hi - fHi) < OVERHANG_MIN_CHANGE_M) return { status: 'NO_EFFECT', code: 'OVERHANG_AGREES', why: `the drawn verges ${cm(vLo).toFixed(2)} / ${cm(vHi).toFixed(2)} m and the model's agree within ${OVERHANG_MIN_CHANGE_M} m`, record }
    const footprint = ax === 'x' ? { ...f0, minX: lo, maxX: hi } : { ...f0, minZ: lo, maxZ: hi }
    const measure = (working: CanonicalBuildingModel): { failure?: string; measure: NonNullable<PatchRecord['measure']> } => {
      const r = working.roofs.find((x) => x.id === roof.id)
      const got = r ? (ax === 'x' ? [r.footprint.minX, r.footprint.maxX] : [r.footprint.minZ, r.footprint.maxZ]) : undefined
      const ok = !!got && Math.abs(got[0] - lo) < 0.005 && Math.abs(got[1] - hi) < 0.005
      return { ...(ok ? {} : { failure: `${roof.id}'s ends are not at ${lo}..${hi}` }), measure: { sourceVerified: null, why: `verges ${cm(vLo).toFixed(2)} / ${cm(vHi).toFixed(2)} m past the ${view.side.toLowerCase()} side's walls: ${roof.id} runs ${lo.toFixed(2)}..${hi.toFixed(2)} m along its ridge` } }
    }
    return { commands: [{ type: 'resizeFeature', targetId: roof.id, footprint }], allowed: [`roofs:${roof.id}`], expect: { kind: 'CUSTOM', measure }, record: { ...record, bound: { ...record.bound, values: { ...record.bound.values, vergeLowM: cm(vLo), vergeHighM: cm(vHi), footprintLo: lo, footprintHi: hi } } } }
  }
  // a gable-end elevation (or a flat roof): the two ends past the walls are the EAVES overhang, one value for the roof
  if (Math.abs(left - right) > OVERHANG_END_SPREAD_M) return { status: 'NEEDS_EVIDENCE', code: 'ASYMMETRIC_OVERHANG', why: `the two eaves stand ${left.toFixed(2)} and ${right.toFixed(2)} m past the walls: more than ${OVERHANG_END_SPREAD_M} m apart, not one overhang (named, not averaged)`, record }
  const v = cm((left + right) / 2)
  if (Math.abs(v - roof.overhang) < OVERHANG_MIN_CHANGE_M) return { status: 'NO_EFFECT', code: 'OVERHANG_AGREES', why: `the drawing's ${v.toFixed(2)} m and the model's ${roof.overhang.toFixed(2)} m agree within ${OVERHANG_MIN_CHANGE_M} m`, record }
  // the overhang is all round: verges a lengthened ridge already gives keep their reach (the ridge shortened by the change)
  const cmds: BuildingCommand[] = [{ type: 'setProperty', targetId: roof.id, property: 'overhang', value: v }]
  if (roof.kind !== 'FLAT') {
    const rr0 = sideRange(m, ridgeAx === 'x' ? 'FRONT' : 'RIGHT')
    const [gLo, gHi] = ridgeAx === 'x' ? [f0.minX, f0.maxX] : [f0.minZ, f0.maxZ]
    if (rr0 && (gLo < rr0.lo - 1e-6 || gHi > rr0.hi + 1e-6)) {
      const lo = r6(Math.min(rr0.lo, gLo + (v - roof.overhang)))
      const hi = r6(Math.max(rr0.hi, gHi - (v - roof.overhang)))
      cmds.push({ type: 'resizeFeature', targetId: roof.id, footprint: ridgeAx === 'x' ? { ...f0, minX: lo, maxX: hi } : { ...f0, minZ: lo, maxZ: hi } })
    }
  }
  // the overhang is all round in the model: where another body's roof stands under a side's reach (a lower annex against
  // the eaves), the eaves' underside must pass over it — the overhang is capped at the reach that clears it (named), never
  // built into it. (A plate trimmed back on one side is not used: the walls following the roof then cut into it.)
  const levelFull = (id: string) => m.levels.find((l) => l.id === id) as CanonicalBuildingModel['levels'][number]
  const main = roofGeometry({ ...roof, overhang: v }, levelFull(roof.levelId))
  const E = 0.02
  const sides = ['minX', 'maxX', 'minZ', 'maxZ'] as const
  const strip = (k: (typeof sides)[number]): { minX: number; maxX: number; minZ: number; maxZ: number } => k === 'minX' ? { minX: f0.minX - v, maxX: f0.minX - E, minZ: f0.minZ - v, maxZ: f0.maxZ + v } : k === 'maxX' ? { minX: f0.maxX + E, maxX: f0.maxX + v, minZ: f0.minZ - v, maxZ: f0.maxZ + v } : k === 'minZ' ? { minX: f0.minX - v, maxX: f0.maxX + v, minZ: f0.minZ - v, maxZ: f0.minZ - E } : { minX: f0.minX - v, maxX: f0.maxX + v, minZ: f0.maxZ + E, maxZ: f0.maxZ + v }
  const dist = (k: (typeof sides)[number], x: number, z: number): number => (k === 'minX' ? f0.minX - x : k === 'maxX' ? x - f0.maxX : k === 'minZ' ? f0.minZ - z : z - f0.maxZ)
  let cap = v
  const blockers: string[] = []
  for (const o of m.roofs.filter((r) => r.id !== roof.id)) {
    const og = roofGeometry(o, levelFull(o.levelId))
    for (const k of sides) {
      const st = strip(k)
      const ix = { minX: Math.max(st.minX, og.covered.minX), maxX: Math.min(st.maxX, og.covered.maxX), minZ: Math.max(st.minZ, og.covered.minZ), maxZ: Math.min(st.maxZ, og.covered.maxZ) }
      if (!(ix.maxX - ix.minX > E && ix.maxZ - ix.minZ > E)) continue
      for (let i = 0; i <= 6; i += 1) for (let j = 0; j <= 6; j += 1) {
        const x = ix.minX + ((ix.maxX - ix.minX) * i) / 6
        const z = ix.minZ + ((ix.maxZ - ix.minZ) * j) / 6
        if (!main.covers(x, z) || !og.covers(x, z)) continue
        if (main.undersideAt(x, z) >= og.topAt(x, z) + E) continue
        // this point of the reach meets the other roof: the overhang stops short of it
        const d = dist(k, x, z)
        if (d < cap) {
          cap = Math.max(0, d - E)
          if (!blockers.includes(o.id)) blockers.push(o.id)
        }
      }
    }
  }
  // and the walls of other bodies standing in that reach (an annex's parapet): their tops are fixed heights
  for (const w of exteriorWalls(m)) {
    if (w.topProfile?.kind === 'FOLLOW_ROOF' && w.topProfile.roofId === roof.id) continue
    const wl = levelFull(w.levelId)
    if (!wl) continue
    const topY = wl.elevation + w.baseOffset + (w.topProfile?.kind === 'POLYLINE' ? Math.max(...w.topProfile.points.map((q) => q.height)) : w.height)
    const dx = w.end.x - w.start.x
    const dz = w.end.z - w.start.z
    const len = Math.hypot(dx, dz)
    if (len < 1e-6) continue
    const nx = -dz / len
    const nz = dx / len
    for (let i = 0; i <= 10; i += 1) for (const off of [-w.thickness, 0, w.thickness]) {
      const x = w.start.x + (dx * i) / 10 + nx * off
      const z = w.start.z + (dz * i) / 10 + nz * off
      for (const k of sides) {
        const d = dist(k, x, z)
        if (!(d > E && d <= v) || !main.covers(x, z)) continue
        if (main.undersideAt(x, z) >= topY + E) continue
        if (d < cap) {
          cap = Math.max(0, d - E)
          if (!blockers.includes(w.id)) blockers.push(w.id)
        }
      }
    }
  }
  const vc = cm(Math.min(v, cap))
  if (blockers.length > 0 && Math.abs(vc - roof.overhang) < OVERHANG_MIN_CHANGE_M) return { status: 'NEEDS_EVIDENCE', code: 'OVERHANG_BLOCKED', why: `the drawn ${v.toFixed(2)} m eaves overhang would run into ${blockers.join(', ')}; the most that clears it (${vc.toFixed(2)} m) is no change from the model's ${roof.overhang.toFixed(2)} m (one overhang all round in the model: named, not built)`, record: { ...record, bound: { ...record.bound, values: { ...record.bound.values, overhangM: v, clearsM: vc } } } }
  if (vc !== v) {
    cmds[0] = { type: 'setProperty', targetId: roof.id, property: 'overhang', value: vc }
    if (cmds[1] && cmds[1].type === 'resizeFeature') {
      const rr0 = sideRange(m, ridgeAx === 'x' ? 'FRONT' : 'RIGHT')
      const [gLo, gHi] = ridgeAx === 'x' ? [f0.minX, f0.maxX] : [f0.minZ, f0.maxZ]
      if (rr0) {
        const lo = r6(Math.min(rr0.lo, gLo + (vc - roof.overhang)))
        const hi = r6(Math.max(rr0.hi, gHi - (vc - roof.overhang)))
        cmds[1] = { type: 'resizeFeature', targetId: roof.id, footprint: ridgeAx === 'x' ? { ...f0, minX: lo, maxX: hi } : { ...f0, minZ: lo, maxZ: hi } }
      }
    }
  }
  return { commands: cmds, allowed: [`roofs:${roof.id}`], expect: { kind: 'PARAM', targetId: roof.id, property: 'overhang', value: vc }, record: { ...record, bound: { ...record.bound, values: { ...record.bound.values, overhangM: vc, ...(vc !== v ? { drawnOverhangM: v } : {}) } } } }
}

/** The sketch's anchors of one elevation, in that elevation's frame pixels (the provider's typed contours). */
export type SketchAnchors = { frameId: string; side: Side; wallLeftX: number; wallRightX: number; groundY: number; eavesY: number; /** the drawn roof's top row (its ridge or apex) */ ridgeY?: number }

/**
 * v3.54.17 R3: a source elevation registered from the provider's sketch of it — the same ASSIGN_VIEW binder, checks and
 * refusals as a reviewer's (mirror gate, axis by the eaves), labelled SKETCH. The sketch's ground row is drawn behind what
 * stands in front of the house (pots, bins, furniture hide the drawn ground in the original, which is what fails the
 * analyzer's own vertical check), and its wall ends span the side the plan measures; the vertical is the horizontal scale
 * (isotropic drawing). The model's eaves must land on the sketch's eaves row or nothing is registered.
 */
export function registerFromSketch(ctx: Ctx, a: SketchAnchors): { view: BindView; why: string; /** the model's openings drawn through it, against the picture (z; null: none to test) */ support: number | null } | Refusal {
  const first = registerFromSketchOn(ctx, a)
  if (!('status' in first) || first.code !== 'AXIS_MISMATCH') return first
  // v3.60.0: THE SIDE'S SILHOUETTE. The scale was taken from the side's own walls only. An elevation draws everything
  // that stands in the house's outline — a gable frame's legs, a return wall — and a reading that gives the drawn
  // wall ends gives THOSE ends: on four live runs of one page the same elevation failed with eaves and ridge both ~14 %
  // too high, one scale error, the drawn ends 2 m further apart than the side's walls. Where the walls' own length
  // fails, the registration is tried at the silhouette's length; it stands only if the model's eaves (or its ridge)
  // then land on the drawn rows — the same test as ever, at the other length.
  const [own, sil] = [sideRange(ctx.model, a.side), silhouetteRange(ctx.model, a.side)]
  if (!own || !sil || sil.hi - sil.lo - (own.hi - own.lo) < SILHOUETTE_MIN_EXTRA_M) return first
  const second = registerFromSketchOn(ctx, a, sil)
  if ('status' in second) return first
  return { ...second, why: `${second.why}; registered at the side's SILHOUETTE (${(sil.hi - sil.lo).toFixed(2)} m: its walls and what stands in their outline) — at the walls' own ${(own.hi - own.lo).toFixed(2)} m it did not: ${first.why}`.slice(0, 700) }
}
/** A silhouette no longer than the side's walls by this much is the walls. */
export const SILHOUETTE_MIN_EXTRA_M = 0.2
function registerFromSketchOn(ctx: Ctx, a: SketchAnchors, range?: { lo: number; hi: number }): { view: BindView; why: string; support: number | null } | Refusal {
  const p: CorrectionProposal = { proposalId: `sketch-view:${a.frameId}`, baseRevision: modelRevision(ctx.model), operation: 'ASSIGN_VIEW', targetId: a.side, frameId: a.frameId, patch: { side: a.side, wallLeftX: a.wallLeftX, wallRightX: a.wallRightX, groundY: a.groundY, eavesY: a.eavesY }, origin: 'SKETCH', uncertainty: 'MEDIUM', justification: 'the sketch of this elevation: wall ends, ground row and eaves row' }
  const b = bindView(ctx, p, range)
  if (!('status' in b)) return { view: { ...b.view, origin: 'SKETCH' }, why: `${b.why}; model eaves on the sketch's eaves row (${String(b.record.bound?.values?.eavesRowModel)} vs ${String(b.record.bound?.values?.eavesRowDrawn)})`, support: b.record.gate?.proposedZ ?? null }
  // an overhang hides the top of the walls under its soffit and fascia: the drawn walls then stop below the model's eaves.
  // The ridge is hidden by nothing — the registration stands when the model's ridge lands on the drawn roof's top instead
  if (b.code !== 'AXIS_MISMATCH' || a.ridgeY === undefined) return b
  const ridgeM = sideRidgeM(ctx.model, a.side)
  if (ridgeM === undefined) return b
  const noEaves = bindView(ctx, { ...p, patch: { ...p.patch, eavesY: undefined } }, range)
  if ('status' in noEaves) return noEaves
  const got = pyOf(noEaves.view.projection, ridgeM)
  const tol = Math.max(3, 0.05 * Math.abs(a.groundY - a.ridgeY))
  if (Math.abs(got - a.ridgeY) > tol) return { ...b, why: `${b.why}; nor does the model's ridge at ${ridgeM.toFixed(2)} m (row ${got.toFixed(0)}) land on the drawn roof's top (row ${a.ridgeY.toFixed(0)}, tolerance ${tol.toFixed(0)} px)` }
  return { support: noEaves.record.gate?.proposedZ ?? null, view: { ...noEaves.view, origin: 'SKETCH' }, why: `${noEaves.why}; the model's ridge on the drawn roof's top (row ${got.toFixed(0)} vs ${a.ridgeY.toFixed(0)}) — its eaves row was not (an overhang hides the walls' top): ${b.why}`.slice(0, 600) }
}

/** v3.54.17 R3: the top of the main pitched roof over `side` (its ridge, the slope's top surface), above ±0.00. */
export function sideRidgeM(m: CanonicalBuildingModel, side: Side): number | undefined {
  const r = sideRoof(m, side)
  if (!r) {
    // executor 1.8.0: a house roofed in planes alone (a hip): the planes' highest point is its ridge
    const ys = m.roofPlanes.flatMap((pl) => pl.boundary.map((v) => pl.datum.y - Math.tan((pl.pitchDeg * Math.PI) / 180) * ((v.x - pl.datum.x) * pl.downslope.x + (v.z - pl.datum.z) * pl.downslope.z)))
    return ys.length > 0 ? Math.max(...ys) : undefined
  }
  if (r.kind !== 'GABLE') return undefined
  const f = r.footprint
  const half = (r.ridgeAxis === 'Z' ? f.maxX - f.minX : f.maxZ - f.minZ) / 2
  return levelOf(m, r.levelId).elevation + r.eaveOffset + half * Math.tan((r.pitchDeg * Math.PI) / 180)
}

/** ASSIGN_VIEW: a registration of a source elevation for one side, checked against the side's walls before it is used. */
function bindView(ctx: Ctx, p: CorrectionProposal, rangeOverride?: { lo: number; hi: number }): { view: BindView; record: Pick<PatchRecord, 'bound' | 'source' | 'gate'>; why: string } | Refusal {
  const m = ctx.model
  const f = p.patch ?? {}
  const pic = pictureOf(ctx, p, f.picture)
  if (!pic || pic.projection !== 'ORTHOGRAPHIC_ELEVATION') return { status: 'INVALID', code: 'NOT_AN_ELEVATION', why: `picture ${String(f.picture)} is not a source orthographic elevation` }
  const side = f.side
  if (!side || typeof f.wallLeftX !== 'number' || typeof f.wallRightX !== 'number' || typeof f.groundY !== 'number' || !(f.wallRightX > f.wallLeftX)) return { status: 'INVALID', code: 'NO_ANCHORS', why: 'ASSIGN_VIEW states side, wallLeftX < wallRightX and groundY' }
  const range = rangeOverride ?? sideRange(m, side)
  if (!range) return { status: 'INVALID', code: 'NO_SUCH_SIDE', why: `the model has no exterior wall on the ${side.toLowerCase()} side` }
  const left = toFrameX(pic, p, f.wallLeftX)
  const right = toFrameX(pic, p, f.wallRightX)
  const ground = toFrameY(pic, p, f.groundY)
  const mpp = (range.hi - range.lo) / (right - left)
  const natural: 1 | -1 = side === 'FRONT' || side === 'RIGHT' ? 1 : -1
  const sign = (f.mirrored ? -natural : natural) as 1 | -1
  const projection: Projection = { mpp: r6(mpp), alongSign: sign, alongAtPx0: r6(sign > 0 ? range.lo - mpp * left : range.hi + mpp * left), zeroRow: r6(ground) }
  // the axis: the drawn height of the walls at this scale against the model's — a wrong side has the wrong width
  const tops = exteriorWalls(m).filter((w) => sideOfWall(m, w) === side && !w.topProfile).map((w) => levelOf(m, w.levelId).elevation + w.baseOffset + w.height)
  const view: BindView = { side, frameId: pic.frameId, projection, heights: true, origin: 'ASSIGNED', alongErrorM: Math.max(0.03, 3 * mpp), heightErrorM: 0.3 }
  const record: Pick<PatchRecord, 'source'> & { bound: NonNullable<PatchRecord['bound']> } = { bound: { frameId: pic.frameId, side, ids: [pic.frameId], values: { mpp: r6(mpp), alongAtPx0: projection.alongAtPx0, zeroRow: projection.zeroRow } }, source: { frameId: pic.frameId, sourceByteHash: pic.sourceByteHash } }
  if (!(left >= -2 && right <= pic.raster.width + 2 && ground <= pic.raster.height + 2 && ground > 0)) return { status: 'INVALID', code: 'OUT_OF_PICTURE', why: 'the anchors lie outside the picture', record }
  const held = ctx.views.find((v) => v.frameId === pic.frameId)
  // the mirror and the side: the model's own openings on that side, drawn through this registration and through its mirror,
  // against the picture — the orientation the source supports better is the one that may be assigned
  // v3.54.18: a drawing is called mirrored only on evidence — the mirror must itself be SUPPORTED by the picture (mean
  // z ≥ 2 over the side's openings), not merely score a little less badly. The openings this test draws are the MODEL's,
  // and on a side LOCAL filled with phantoms both orientations score as noise (Medulin: −0.14 against 0.98, Alberto:
  // 0.67 against 1.80): a registration was then refused by the very errors the reading had come to correct.
  const probe = (pr: Projection): number | null => {
    const v2 = { ...view, projection: pr }
    const boxes = openingBoxes(m, v2).map((o) => o.box).filter((b) => b.x0 >= 0 && b.x1 <= pic.raster.width && b.y0 >= 0 && b.y1 <= pic.raster.height)
    if (boxes.length === 0) return null
    const zs = boxes.map((b) => supportOf(pic.raster, b, { x0: left, x1: right }, boxes, tolPxOf(v2)).z).filter((z): z is number => z !== null)
    return zs.length > 0 ? zs.reduce((a, z) => a + z, 0) / zs.length : null
  }
  const asDeclared = probe(projection)
  const flipped: Projection = { ...projection, alongSign: (-sign) as 1 | -1, alongAtPx0: r6(-sign > 0 ? range.lo - mpp * left : range.hi + mpp * left) }
  const asMirror = probe(flipped)
  const gate = { winner: (asDeclared === null || asMirror === null ? 'UNDECIDED' : asDeclared - asMirror >= 1 ? 'PROPOSED' : asMirror - asDeclared >= 1 && asMirror >= SUPPORT_Z_MIN ? 'CURRENT' : 'UNDECIDED') as HypothesisVerdict['winner'], proposedZ: asDeclared, currentZ: asMirror, nullBoxes: 0, why: asDeclared === null ? 'the model has no opening on that side to test the orientation with' : `the side's openings drawn through the declared orientation score z ${asDeclared?.toFixed(2)}, through its mirror z ${asMirror?.toFixed(2)}` }
  if (gate.winner === 'CURRENT') return { status: 'REJECTED_BY_SOURCE', code: 'MIRROR_CONTRADICTED', why: `the picture supports the other orientation: ${gate.why}`, record: { ...record, gate } }
  if (tops.length > 0 && view.heights) {
    const drawnTop = pyOf(projection, Math.max(...tops))
    if (drawnTop < 0) return { status: 'REJECTED_BY_SOURCE', code: 'AXIS_MISMATCH', why: `at the scale the ${side.toLowerCase()} side's ${(range.hi - range.lo).toFixed(2)} m gives this picture, its walls would rise above the picture: the drawing is not that side`, record: { ...record, gate } }
  }
  // the axis, measured: at the scale this side's walled length gives the picture, the model's eaves (the side walls'
  // storey top) must land on the eaves row the proposal names — a drawing of the other axis has the other length
  if (typeof f.eavesY === 'number') {
    const eavesM = sideEavesM(m, side, range)
    const want = toFrameY(pic, p, f.eavesY)
    const got = pyOf(projection, eavesM)
    const tol = Math.max(3, 0.05 * Math.abs(ground - want))
    record.bound.values = { ...record.bound.values, eavesRowModel: r6(got), eavesRowDrawn: r6(want) }
    if (Math.abs(got - want) > tol) return { status: 'REJECTED_BY_SOURCE', code: 'AXIS_MISMATCH', why: `at ${mpp.toFixed(5)} m/px (the ${side.toLowerCase()} side's ${(range.hi - range.lo).toFixed(2)} m across the drawn walls) the model's eaves at ${eavesM.toFixed(2)} m land on row ${got.toFixed(0)}, the drawing's on row ${want.toFixed(0)} (tolerance ${tol.toFixed(0)} px): the picture is not that side at that scale`, record: { ...record, gate } }
  }
  // v3.54.17 R3: the analyzer's registration outranks another side only when its own vertical check passed — one whose
  // ground missed the terrain datum (heights: false) is the registration that failed, not a contrary witness
  if (held && held.side !== side && held.origin === 'ANALYZER' && held.heights && gate.winner !== 'PROPOSED') return { status: 'NEEDS_EVIDENCE', code: 'VIEW_CONFLICT', why: `the analyzer registered picture ${pic.n} as the ${held.side.toLowerCase()} side; the source does not show the proposed side better (${gate.why})`, record: { ...record, gate } }
  return { view, record: { ...record, gate }, why: `picture ${pic.n} registered as the ${side.toLowerCase()} side at ${mpp.toFixed(5)} m/px${f.mirrored ? ', mirrored' : ''}; ${gate.why}` }
}

// ---------------------------------------------------------------------------------------------------------------
// the executor
// ---------------------------------------------------------------------------------------------------------------

export type ExecuteInput = {
  model: CanonicalBuildingModel
  views: readonly BindView[]
  pictures: readonly BindPicture[]
  proposals: readonly CorrectionProposal[]
  witnesses?: readonly PrintedWitness[]
  /** Proposal ids already given in this session (a repeated proposal is not applied twice). */
  seen?: Set<string>
  /** v3.54.17: the plan outline and the elevation silhouettes BUILD_MASSING reads. */
  massing?: MassingObservations
  /**
   * v3.54.17 R2: ids an element index listed for an earlier revision and that no longer exist (an opening rebuilt under
   * another id, a wall renamed by a migration), with the revision that last held them: a proposal naming one is refused
   * as STALE_TARGET, not as a made-up id.
   */
  retiredIds?: ReadonlyMap<string, string>
  /**
   * v3.54.17 R3: registrations that are a function of the model (the sketch's, checked by the model's eaves): derived again
   * on the working model before each transaction, so a roof committed earlier in the same run registers the views the
   * openings and stacks after it are placed through. `held` are the other registrations at that moment.
   */
  derivedViews?: (model: CanonicalBuildingModel, held: readonly BindView[]) => BindView[]
  /** v3.54.18: what each source picture's reading draws as openings (the gate's fallback band is that reading's plain wall). */
  claims?: FacadeClaims
  /** v3.54.18 R2: plan gaps of a LOCAL body that was replaced — a second drawing's witness for an added opening. */
  planGaps?: readonly PlanGap[]
  /** v3.54.18: the frames whose reading the run adopted as a whole facade (supported on most openings, refuted on none). */
  adopted?: ReadonlySet<string>
  /** v3.54.17 R3: the run's registered plan sheets (SET_OUTLINE from a printed dimension). */
  plans?: readonly BindPlan[]
  /** v3.54.17 R3: facts of the project page (SET_ROOF reads the stated pitch). */
  facts?: PageFacts
  /** v3.54.19: the plan skeleton in the model's frame — what BUILD_INTERIOR builds from. */
  interior?: InteriorObservation
}

/** v3.54.17 R2: the operations whose targetId must name an element of the model (the element index's ids). */
const LISTED_TARGET_OPS = new Set(['SET_ROOF_JOIN', 'SET_ROOF_MODULE', 'SET_TERRACE', 'SET_LINING', 'SET_MODULE', 'UPDATE_OPENING', 'REMOVE_OPENING', 'UPDATE_CHIMNEY', 'SET_PARAMETER', 'SET_ROOF', 'SET_OUTLINE', 'SET_ROOF_OVERHANG'])
/** Any element of the model by its id (collections the operations edit, and the wall rings a body is named by). */
export function elementExists(m: CanonicalBuildingModel, id: string): boolean {
  // Stage R: a roof of planes (a ROOF assembly) is named by its id, as the roof it is
  const colls = [m.levels, m.walls, m.wallRings, m.openings, m.roofs, m.roofPlanes, m.chimneys, m.roofOpenings, m.windows, m.doors, m.rooflights, m.balconies, m.wallPanels, m.terraces, m.assemblies.filter((a) => a.kind === 'ROOF')] as ReadonlyArray<ReadonlyArray<{ id: string }>>
  return colls.some((c) => c.some((x) => x.id === id))
}

/** Compile diagnostics that mean "this opening was not cut": the model holds it, every viewer shows a solid wall. */
const UNCUT_CODES: ReadonlySet<string> = new Set(['OPENING_ABOVE_WALL_TOP', 'OPENING_OPEN_END_UNSUPPORTED'])

const closureErrors = (model: CanonicalBuildingModel): { n: number; scene?: ReturnType<typeof compileBuilding>; failed?: string; named?: string[]; uncut?: string[] } => {
  try {
    const scene = compileBuilding(model)
    const c = geometryClosureAudit(model, scene)
    const errs = c.findings.filter((x) => x.scope === 'EXTERIOR' && x.severity === 'ERROR')
    // v3.54.18 (executor 1.6.0): an opening the compiler refuses to cut stands in the model and in no viewer
    const uncut = scene.diagnostics.filter((d) => d.severity === 'ERROR' && UNCUT_CODES.has(d.code) && d.objectId).map((d) => d.objectId as string)
    return { n: errs.length, scene, named: errs.map((x) => { return `${x.code} ${x.objects.join('+')}` }), uncut }
  } catch (e) {
    return { n: Number.POSITIVE_INFINITY, failed: (e as Error).message.slice(0, 200) }
  }
}

export function executeCorrections(input: ExecuteInput): CorrectionOutcome {
  const seen = input.seen ?? new Set<string>()
  const baseRevision = modelRevision(input.model)
  let model = input.model
  let views: BindView[] = [...input.views]
  const records: PatchRecord[] = []
  const transactions: TransactionRecord[] = []
  const rec = (p: CorrectionProposal, status: PatchStatus, code: string | undefined, why: string, extra: Partial<PatchRecord> = {}): PatchRecord => {
    const r: PatchRecord = { proposalId: p.proposalId, ...(p.defectId ? { defectId: p.defectId } : {}), ...(p.group ? { group: p.group } : {}), operation: p.operation, targetId: p.targetId, origin: p.origin, status, ...(code ? { code } : {}), why, ...extra }
    records.push(r)
    return r
  }
  // 1. validation that needs no model: the registry, the revision, repeats, uncertainty
  const admitted: CorrectionProposal[] = []
  for (const p of input.proposals) {
    if (seen.has(p.proposalId)) {
      rec(p, 'DUPLICATE', 'DUPLICATE_PROPOSAL_ID', 'this proposal id was already given: a repeated proposal is not applied twice')
      continue
    }
    seen.add(p.proposalId)
    // v3.54.19: BUILD_INTERIOR is the analyzer's own operation (origin PLAN): never offered to a reviewer, so not in the registry
    if (!isPatchOperation(p.operation) && !((p.operation === 'BUILD_INTERIOR' || p.operation === 'ADD_PLAN_OPENING' || isWallOperation(p.operation)) && p.origin === 'PLAN')) {
      rec(p, 'UNSUPPORTED_OPERATION', 'NOT_IN_REGISTRY', `${p.operation} is not an operation of registry ${CORRECTION_REGISTRY_VERSION}: the analyzer cannot execute it; the defect stays open and named`)
      continue
    }
    if (p.operation === 'ROOF_FEATURE') {
      rec(p, 'DEFERRED_ROOF_FEATURE', undefined, `handed to ${CAPABILITIES.ROOF_FEATURE.consumer}`)
      continue
    }
    if (p.baseRevision !== baseRevision) {
      rec(p, 'STALE_REVISION', 'STALE_REVISION', `names revision ${p.baseRevision}; the model is at ${baseRevision}: a proposal about another revision is never applied silently`)
      continue
    }
    if (p.uncertainty === 'HIGH') {
      rec(p, 'HELD', 'HIGH_UNCERTAINTY', 'HIGH uncertainty: kept as a hypothesis, not applied')
      continue
    }
    // v3.54.17 R2: a listed operation names an element of THIS revision; one that is gone is stale, one never listed is unknown
    if (LISTED_TARGET_OPS.has(p.operation) && !elementExists(input.model, p.targetId)) {
      const was = input.retiredIds?.get(p.targetId)
      if (was) rec(p, 'INVALID', 'STALE_TARGET', `${p.targetId} was an element of revision ${was}; revision ${baseRevision} no longer has it (rebuilt or renamed): name an element of this revision's index`)
      else rec(p, 'INVALID', 'UNKNOWN_TARGET', `${p.targetId} is not an element of revision ${baseRevision}: a targetId names an id of the element index, never a made-up one`)
      continue
    }
    admitted.push(p)
  }
  // 2. transactions: each proposal alone, or every proposal of one group together (a view first, then what it places)
  const txs = new Map<string, CorrectionProposal[]>()
  for (const p of admitted) {
    const key = p.group ? `group:${p.group}` : `alone:${p.proposalId}`
    txs.set(key, [...(txs.get(key) ?? []), p])
  }
  let n = 0
  for (const [key, members] of txs) {
    n += 1
    const txId = `tx${n}`
    const ordered = [...members].sort((a, b) => Number(b.operation === 'ASSIGN_VIEW') - Number(a.operation === 'ASSIGN_VIEW'))
    const before = closureErrors(model)
    const digestsBefore = objectDigests(model)
    let working = model
    const heldNow = input.derivedViews ? views.filter((v) => v.origin !== 'SKETCH') : views
    let workingViews = input.derivedViews ? [...heldNow, ...input.derivedViews(model, heldNow)] : views
    const pending: Array<{ p: CorrectionProposal; bound?: Bound; view?: BindView; extra: Partial<PatchRecord> }> = []
    let refusal: { p: CorrectionProposal; r: Refusal } | undefined
    // v3.60.0 (executor 1.13.0): ONE FACADE READING IS ONE OBSERVATION. The finish consumer partitions a wall face among
    // the zones of one observation and replaces what the face carried; finishes stated one zone per proposal were each an
    // observation of their own, so on one wall the last zone replaced the others. The SET_FINISH members of one
    // transaction that are read on the same picture are now consumed together: each member is applied as the zones of
    // every earlier member of that picture plus its own, on the model without what those earlier members laid.
    const facade = new Map<string, { regions: AppearanceObservation['regions']; added: Set<string>; removed: CanonicalBuildingModel['surfaceRegions'] }>()
    for (const p of ordered) {
      const ctx: Ctx = { model: working, views: workingViews, pictures: input.pictures, witnesses: input.witnesses ?? [], ...(input.planGaps ? { planGaps: input.planGaps } : {}), ...(input.massing ? { massing: input.massing } : {}), ...(input.interior ? { interior: input.interior } : {}), ...(input.plans ? { plans: input.plans } : {}), ...(input.facts ? { facts: input.facts } : {}), ...(input.claims ? { claims: input.claims } : {}), ...(input.adopted ? { adopted: input.adopted } : {}) }
      if (p.operation === 'ASSIGN_VIEW') {
        const b = bindView(ctx, p)
        if ('status' in b) {
          refusal = { p, r: b }
          break
        }
        workingViews = [...workingViews.filter((v) => v.frameId !== b.view.frameId || v.origin !== 'ASSIGNED'), b.view]
        pending.push({ p, view: b.view, extra: { ...b.record, txId } })
        continue
      }
      const op = p.operation as PatchOperation
      const b = (p.operation as string) === 'ADD_WALL' ? bindAddWall(ctx, p) : (p.operation as string) === 'UPDATE_WALL' ? bindUpdateWall(ctx, p) : (p.operation as string) === 'REMOVE_WALL' ? bindRemoveWall(ctx, p) : (p.operation as string) === 'ADD_DOOR' ? bindAddDoor(ctx, p) : (p.operation as string) === 'BUILD_INTERIOR' ? bindBuildInterior(ctx, p) : (p.operation as string) === 'ADD_PLAN_OPENING' ? bindPlanOpening(ctx, p) : op === 'SET_FINISH' ? bindFinish(ctx, p) : op === 'SET_PARAMETER' ? bindParameter(ctx, p) : op === 'ADD_CHIMNEY' || op === 'UPDATE_CHIMNEY' ? bindChimney(ctx, p) : op === 'BUILD_MASSING' ? bindBuildMassing(ctx, p) : op === 'SET_ROOF' ? bindSetRoof(ctx, p) : op === 'SET_OUTLINE' ? bindSetOutline(ctx, p) : op === 'SET_ROOF_OVERHANG' ? bindOverhang(ctx, p) : op === 'ADD_ROOF_WINDOW' ? bindRoofWindow(ctx, p) : op === 'SET_MODULE' ? bindSetModule(ctx, p) : op === 'SET_LINING' ? bindSetLining(ctx, p) : op === 'SET_TERRACE' ? bindSetTerrace(ctx, p) : op === 'SET_ROOF_MODULE' ? bindSetRoofModule(ctx, p) : op === 'ADD_PERGOLA' ? bindAddPergola(ctx, p) : op === 'ADD_SLAT_SCREEN' ? bindAddSlatScreen(ctx, p) : op === 'ADD_GABLE_FRAME' ? bindAddGableFrame(ctx, p) : op === 'SET_ROOF_JOIN' ? bindSetRoofJoin(ctx, p) : op === 'ADD_DORMER' ? bindAddDormer(ctx, p) : bindOpening(ctx, p)
      if ('status' in b) {
        refusal = { p, r: b }
        break
      }
      // apply on the working copy now, so a later member of the group binds against it
      if (b.appearance) {
        try {
          const had = new Set(working.surfaceRegions.map((r) => r.id))
          const fk = `${b.appearance.obs.facade}:${b.appearance.obs.source.sourceByteHash}`
          const acc = facade.get(fk) ?? { regions: [], added: new Set<string>(), removed: [] }
          // the model without what this picture's earlier zones laid (and with what they replaced): the zones are laid again, together
          const without: CanonicalBuildingModel = acc.regions.length === 0 ? working : { ...working, surfaceRegions: [...working.surfaceRegions.filter((r) => !acc.added.has(r.id)), ...acc.removed].sort((x, y) => (x.id < y.id ? -1 : 1)) }
          acc.regions = [...acc.regions, ...b.appearance.obs.regions]
          working = applyAppearance(without, [{ ...b.appearance.obs, regions: acc.regions } as AppearanceObservation], () => b.appearance?.projection, p.origin === 'SKETCH' ? { keepExisting: true } : {}).model
          working = keepSmallerInside(without, working)
          acc.added = new Set(working.surfaceRegions.filter((r) => !without.surfaceRegions.some((q) => q.id === r.id)).map((r) => r.id))
          acc.removed = without.surfaceRegions.filter((r) => !working.surfaceRegions.some((q) => q.id === r.id))
          facade.set(fk, acc)
          // v3.58.0: the relation the proposal states, kept with the regions it made (the delivery rules read it)
          const made = working.surfaceRegions.filter((r) => !had.has(r.id))
          if (b.alignTo && b.alignTo.length > 0 && made.length > 0) {
            const stated = made.flatMap((r) => (b.alignTo ?? []).map((id) => ({ id: `align-${r.id}-${id}`.slice(0, 120), kind: 'ALIGN' as const, targetIds: [r.id, id], property: FINISH_EDGE_PROPERTY, note: `stated by ${p.proposalId}: an edge of this finish follows this element's line` })))
            const v = validateModel({ ...working, constraints: [...working.constraints.filter((c) => !stated.some((q) => q.id === c.id)), ...stated] })
            if (v.ok && v.model) working = v.model
          }
        } catch (e) {
          refusal = { p, r: { status: 'ROLLED_BACK', code: 'CONSUMER_FAILED', why: (e as Error).message.slice(0, 300), record: b.record } }
          break
        }
      }
      if (b.commands.length > 0) {
        const res = applyCommands(working, b.commands)
        if (res.failedAt !== undefined) {
          const fail = res.results[res.failedAt] as { errors?: Array<{ code: string; message: string }> }
          refusal = { p, r: { status: 'ROLLED_BACK', code: 'COMMAND_REFUSED', why: `the model refused ${b.commands[res.failedAt].type}: ${(fail.errors ?? []).map((e) => `[${e.code}] ${e.message}`).join('; ').slice(0, 300)}`, record: b.record } }
          break
        }
        working = res.model
      }
      if (b.transform) {
        const v = validateModel(b.transform(working))
        if (!v.ok || !v.model) {
          refusal = { p, r: { status: 'ROLLED_BACK', code: 'COMMAND_REFUSED', why: `the model refused the edit: ${v.issues.filter((i) => i.severity === 'ERROR').map((i) => `[${i.code}] ${i.message}`).join('; ').slice(0, 300)}`, record: b.record } }
          break
        }
        working = v.model
      }
      if (b.views) workingViews = [...workingViews.filter((v) => !b.views?.some((q) => q.frameId === v.frameId)), ...b.views]
      pending.push({ p, bound: b, extra: { ...b.record, commands: b.commands, txId } })
    }
    const tx: TransactionRecord = { txId, patches: members.map((m) => m.proposalId), ...(key.startsWith('group:') ? { group: key.slice(6) } : {}), decision: 'REFUSED', why: '', changed: [], allowed: [], collateral: [], closureBefore: before.n, revisionBefore: modelRevision(model) }
    transactions.push(tx)
    if (refusal) {
      rec(refusal.p, refusal.r.status, refusal.r.code, refusal.r.why, { ...(refusal.r.record ?? {}), txId })
      for (const q of members.filter((x) => x !== refusal?.p)) rec(q, 'GROUP_ROLLED_BACK', 'GROUP_MEMBER_REFUSED', `its group ${q.group ?? ''} stands or falls together, and ${refusal.p.proposalId} was refused (${refusal.r.code})`, { txId })
      tx.why = `${refusal.p.proposalId}: ${refusal.r.code} — ${refusal.r.why}`.slice(0, 400)
      continue
    }
    // 3. compile and measure: the transaction's own effect, and nothing outside its dependency set
    const after = closureErrors(working)
    const digestsAfter = objectDigests(working)
    const changed = changedKeys(digestsBefore, digestsAfter)
    const allowed = pending.flatMap((x) => x.bound?.allowed ?? [])
    const ok = (k: string): boolean => allowed.includes(k) || allowed.some((a) => a.endsWith('*') && k.startsWith(a.slice(0, -1)))
    const collateral = changed.filter((k) => !ok(k))
    tx.changed = changed
    tx.allowed = allowed
    tx.collateral = collateral
    tx.closureAfter = after.n
    const measures = new Map<string, PatchRecord['measure']>()
    let failure: string | undefined
    if (after.failed) failure = `the candidate does not compile: ${after.failed}`
    else if (after.n > before.n) failure = `the candidate has ${after.n - before.n} more exterior joint error(s) than the model before: ${(after.named ?? []).filter((x) => !(before.named ?? []).includes(x)).slice(0, 4).join('; ')}`
    else if ((after.uncut ?? []).some((id) => !(before.uncut ?? []).includes(id))) failure = `OPENING_NOT_CUT: the candidate leaves ${(after.uncut ?? []).filter((id) => !(before.uncut ?? []).includes(id)).slice(0, 6).join(', ')} uncut by the compiler (above the top of its wall, or run through a skewed end): an opening no viewer shows is not a correction`
    else if (collateral.length > 0) failure = `the transaction changed ${collateral.slice(0, 6).join(', ')}, which it is not about`
    for (const x of pending) {
      if (failure || !x.bound) continue
      const e = x.bound.expect
      if (e.kind === 'OPENING') {
        const o = working.openings.find((q) => q.id === e.id)
        const s = o ? openingSpan(working, o) : undefined
        const builtShape = o ? shapeOfOpening(working, o, e.view) : undefined
        const built = s ? boxOfSpan(e.view, s) : undefined
        const pic = input.pictures.find((q) => q.frameId === e.view.frameId)
        const ov = built ? iou(built, e.box) : 0
        const others = openingBoxes(working, e.view).filter((q) => q.id !== e.id).map((q) => q.box)
        // A2: the built SHAPE (head ends) back in the source, and the built KIND — not the bounding box alone
        const claimedHere = input.claims?.get(e.view.frameId)
        const sup = builtShape && pic ? supportOf(pic.raster, builtShape, facadePx(working, e.view), [builtShape, ...others], tolPxOf(e.view), undefined, claimedHere ? [builtShape, ...claimedHere] : undefined) : undefined
        const builtKind = o ? kindOfOpening(working, o.id) : undefined
        const fillOk = e.fillChangeFrom && builtShape && pic ? compareFill(pic.raster, builtShape, e.openingKind, e.fillChangeFrom).winner === 'PROPOSED' : true
        const hErr = builtShape ? headError(builtShape, e.shape) : Infinity
        const hTol = Math.max(3, 0.05 * (e.box.y1 - e.box.y0))
        const verified = e.adopted ? false : sup ? (sup.supported === null ? null : sup.supported && fillOk) : null
        measures.set(x.p.proposalId, { ...(built ? { builtBox: built } : {}), iouWithProposal: Math.round(ov * 1000) / 1000, builtSupportZ: sup?.z ?? null, ...(Number.isFinite(hErr) ? { headErrorPx: Math.round(hErr * 10) / 10 } : {}), ...(builtKind ? { builtKind } : {}), sourceVerified: verified, why: built ? `built ${e.id} (${builtKind ?? '?'}) on ${s?.wall.id} drawn back into the source: overlap ${ov.toFixed(2)} with the proposal${isRaked(e.shape) ? `, head ends within ${Number.isFinite(hErr) ? hErr.toFixed(1) : '∞'} px` : ''}, support z ${sup?.z ?? '—'}${e.fillChangeFrom ? `; fill ${fillOk ? 'shows' : 'does not show'} a ${e.openingKind}` : ''}` : `${e.id} is not in the candidate` })
        if (!built || ov < 0.85) failure = `${e.id} was not built where the proposal binds it (overlap ${ov.toFixed(2)})`
        else if (s && s.wall.levelId !== e.levelId) failure = `${e.id} was built on another storey`
        else if (isRaked(e.shape) && !(hErr <= hTol)) failure = `${e.id}'s head was not built as proposed (its ends are ${Number.isFinite(hErr) ? hErr.toFixed(1) : 'not'} px off, tolerance ${hTol.toFixed(1)})`
        else if (builtKind !== e.openingKind) failure = `${e.id} was built as ${builtKind ?? 'nothing'}, not ${e.openingKind}`
      } else if (e.kind === 'REMOVED') {
        if (working.openings.some((q) => q.id === e.id)) failure = `${e.id} is still in the candidate`
        measures.set(x.p.proposalId, { sourceVerified: e.adopted ? false : true, why: `${e.id} and its fill removed${e.adopted ? ' (the adopted reading of the facade; the picture alone did not decide it)' : ''}` })
      } else if (e.kind === 'CHIMNEY') {
        const c = working.chimneys.find((q) => q.id === e.id)
        const ax = alongAxis(e.view.side)
        const built = c ? boxOfSpan(e.view, { a0: ax === 'x' ? c.footprint.minX : c.footprint.minZ, a1: ax === 'x' ? c.footprint.maxX : c.footprint.maxZ, y0: yOf(e.view.projection, e.box.y1), y1: levelOf(working, c.levelId).elevation + c.baseOffset + c.height }) : undefined
        const ov = built ? iou(built, e.box) : 0
        const pic = input.pictures.find((q) => q.frameId === e.view.frameId)
        const sup = built && pic ? supportOf(pic.raster, built, { x0: Math.min(built.x0, facadePx(working, e.view).x0), x1: Math.max(built.x1, facadePx(working, e.view).x1) }, [built, ...openingBoxes(working, e.view).map((q) => q.box)], tolPxOf(e.view)) : undefined
        measures.set(x.p.proposalId, { ...(built ? { builtBox: built } : {}), iouWithProposal: Math.round(ov * 1000) / 1000, builtSupportZ: sup?.z ?? null, sourceVerified: sup ? sup.supported : null, why: built ? `built ${e.id} drawn back into the source: overlap ${ov.toFixed(2)}, support z ${sup?.z ?? '—'}` : `${e.id} is not in the candidate` })
        if (!built || ov < 0.85) failure = `${e.id} was not built where the proposal binds it (overlap ${ov.toFixed(2)})`
      } else if (e.kind === 'FINISH') {
        const same = usableGeometryFingerprint(working) === usableGeometryFingerprint(model)
        const added = working.surfaceRegions.filter((r) => !model.surfaceRegions.some((q) => q.id === r.id)).length
        measures.set(x.p.proposalId, { sourceVerified: null, why: `${added} region(s) added; usable geometry ${same ? 'unchanged' : 'CHANGED'}; the finish class, its boundary and its surface are not measured in the picture (a reviewer's agreement closes it only as CLOSED_REVIEW_ONLY)` })
        if (!same) failure = 'a finish changed the usable geometry'
        else if (added === 0 && stableJson(working.surfaceRegions, 0) === stableJson(model.surfaceRegions, 0)) failure = 'NO_EFFECT: the finish consumer added no region (the area falls on no wall face the side shows)'
      } else if (e.kind === 'CUSTOM') {
        const r = e.measure(working, model, input.pictures)
        measures.set(x.p.proposalId, r.measure)
        if (r.failure) failure = r.failure
      } else if (e.kind === 'PARAM') {
        const hit = Object.values(working as unknown as Record<string, unknown>).flatMap((v) => (Array.isArray(v) ? (v as Array<Record<string, unknown>>) : [])).find((o) => o.id === e.targetId)
        const got = hit?.[e.property]
        measures.set(x.p.proposalId, { sourceVerified: true, why: `${e.targetId}.${e.property} = ${String(got)} (printed value witnessed)` })
        if (typeof got !== 'number' || Math.abs(got - e.value) > 1e-6) failure = `${e.targetId}.${e.property} is ${String(got)}, not ${e.value}`
      }
    }
    if (failure) {
      const noEffect = failure.startsWith('NO_EFFECT')
      tx.decision = 'ROLLED_BACK'
      tx.why = failure
      for (const x of pending) rec(x.p, noEffect ? 'NO_EFFECT' : 'ROLLED_BACK', noEffect ? 'NO_EFFECT' : 'MEASURE_FAILED', failure, { ...x.extra, ...(measures.get(x.p.proposalId) ? { measure: measures.get(x.p.proposalId) } : {}) })
      continue
    }
    tx.decision = 'COMMITTED'
    model = working
    views = workingViews
    tx.revisionAfter = modelRevision(model)
    tx.why = `${pending.length} patch(es) applied; ${changed.length} object(s) changed, all inside the transaction's dependency set; exterior joint errors ${before.n} → ${after.n}`
    for (const x of pending) rec(x.p, 'COMMITTED', undefined, x.view ? 'registration assigned' : 'applied, compiled and measured', { ...x.extra, ...(measures.get(x.p.proposalId) ? { measure: measures.get(x.p.proposalId) } : {}) })
  }
  return { registry: CORRECTION_REGISTRY_VERSION, executor: CORRECTION_EXECUTOR_VERSION, gate: SOURCE_GATE_VERSION, baseRevision, revision: modelRevision(model), model, records, transactions, views }
}

/** The analyzer's own registrations of a run, as the binder reads them. */
export function viewsOfRun(views: ReadonlyArray<{ facade: string; frameId: string; registration?: string; heights: boolean; alongErrorM: number; heightErrorM: number; projection: { mpp: number; alongAtPx0: number; alongSign: 1 | -1; zeroRow: number } }>): BindView[] {
  return views.flatMap((v) => {
    const side = sideOfFacade(v.facade)
    // SILHOUETTE: one scale with the apex on the ridge datum (frame.ts) — the roof's heights hold where the ground's were refused
    return side ? [{ side, frameId: v.frameId, projection: { ...v.projection }, heights: v.heights, ...(v.registration === 'SILHOUETTE' || v.registration === 'BODY_OUTLINE' ? { roofAnchored: true } : {}), origin: 'ANALYZER' as const, alongErrorM: v.alongErrorM, heightErrorM: v.heightErrorM }] : []
  })
}

/** v3.54.17 R3: the projection helpers the chimney fusion of two perpendicular sketches reads through (`chimney-fusion.ts`). */
export { alongAxis, alongOf, outward, yOf }
