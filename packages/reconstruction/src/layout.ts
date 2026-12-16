/**
 * Inferring a building's composition from its plans.
 *
 * This is the stage that decides WHAT THE BUILDING IS before anything decides
 * how big it is. It reads every floor plan the package carries, decomposes
 * each into the masses its own walls enclose, registers the storeys onto one
 * another, and reports the result as a mass graph: which bodies there are,
 * which storeys each one reaches, how they meet, which faces are outside, and
 * which pockets are recesses rather than rooms.
 *
 * Three things about it are deliberate.
 *
 * **The storeys are registered to each other, not assumed to match.** An
 * upper-storey plan is usually dimensioned only where it differs from the one
 * below, so its own chains cannot be trusted to state its size. Instead it is
 * ALIGNED onto the storey below by matching wall axes, choosing among a small,
 * explicit set of candidate targets — this body, that body, the whole
 * building — and scoring each by how much of the drawn wall lands on drawn
 * wall. The candidates and the margin between them are both reported, because
 * a narrow margin is the difference between "the upstairs is over the house"
 * and "the upstairs is over the garage".
 *
 * **A mass is a region stacked through the storeys that cover it.** Which is
 * what stops a single-storey garage from acquiring a first floor: no upper
 * region lands on it, so its storey span ends where the evidence does.
 *
 * **The dimensioned extent and the walled envelope are different things.** The
 * strip a depth chain measures beyond the last wall is a ZONE — an entrance
 * platform, a terrace, the ground under an eave — and it is recorded as one,
 * because it is the reason the overall depth exceeds the walled depth, and
 * because building it as a room is exactly the failure this stage exists to
 * stop.
 *
 * Nothing here knows the name of any project and nothing here carries a
 * dimension of any real building.
 */
import { round6, slugify, stableId } from '@buildapp/source-common'
import type { Checkpoint } from '@buildapp/source-common'
import type { PixelRect } from '@buildapp/source-common'
import { adaptiveInkMask, inkChannel, runLengthBands } from '@buildapp/source-cv'
import type { Band, Mask, Raster } from '@buildapp/source-cv'
import type { SourceCoordinateFrame, SourceObservationGraph } from '@buildapp/source-observations'
import type { CoordinateRegistration, DimensionChain, MetricEvidence, MetricEvidenceSet } from '@buildapp/source-metrics'
import { bodyWallThickness, houseWallThickness, minBodySpanM } from './exterior-walls.js'
import type { WallThicknessReading } from './exterior-walls.js'
import { DEFAULT_MIN_CELL_M, bandWallThickness, decomposePlan, joinOpenSeams, planBodies, planExtent, recutSlivers, walledFirstRegions, wallClusterExtent } from './plan-decomposition.js'
import type { EndSpanDecision, ExtentProvenance, ExtentRefutation, PlanExtent } from './plan-decomposition.js'
import { wallWitness } from './plan-extent.js'
import { readCornerPost, readEaveOutline } from './eave-outline.js'
import type { EaveOutlineReading } from './eave-outline.js'
import type { WallWitness } from './plan-extent.js'
import type { GridLine, PlanCallout, PlanDecomposition, PlanRegion } from './plan-decomposition.js'
import type { ExtentSideStatement } from './boundary-completion.js'
import { rectangleRing, ringArea } from './structural-layout.js'
import type {
  AlternativeGroup,
  AttachmentRelation,
  FacadePlaneHypothesis,
  FootprintRegionHypothesis,
  LayoutConflict,
  LayoutGap,
  LayoutQuantity,
  LayoutTrace,
  MassHypothesis,
  PlanRing,
  PlanSide,
  RecessHypothesis,
  StoreyLayoutHypothesis,
} from './structural-layout.js'

export const LAYOUT_INFERENCE_NAME = 'structural-layout'
// 1.1.0 (005L): storeys are registered by wall correspondence and stacked per walled region (the storey-support relation).
// 1.2.0 (005Q): a strip between the walled envelope and the extent that is the building's own exterior wall is named as
// an unresolved outer face (`wallStripsOf`): no recess, return or terrace is read in it, and the body cut on the wall's
// inner face is not MEASURED across it.
// 1.3.0 (LINK-F1): the base plan takes one scale for both axes unless its anchors prove the sheet stretched beyond their
// pixel uncertainty (`sheetScale`); its chain ladders pin a line only with a printed statement that agrees with the longer
// statements to within its pixel uncertainty (two tick localisations, the ticks' miss of the lines, the print's rounding); a span summed over a
// DERIVED segment pins nothing; a statement it contradicts is kept as a rejected anchor with its residual.
// 1.4.0 (EXTERIOR-COMPLETE E7): the gate rule reads a garage's wall behind a lining of cupboards, a doorway through it,
// a wide mouth's jambs off the ink; a shut garage's edges bound largest-first tiling.
// 1.5.0 (EXTERIOR-COMPLETE E12): a recess mouth with returns and wall ink at both jambs puts grid lines on the jambs'
// inner faces where no line lies within a wall's thickness (`jambLines`): the recess's sides follow its drawn returns,
// not the nearest dimension tick.
// 1.6.0 (EXTERIOR-COMPLETE E12): the boundary lines are read with every known opening-callout ring's outline and
// interior taken out, never where the ink is wall-thick (`withoutCalloutRingInk`): a ring is not a post.
export const LAYOUT_INFERENCE_VERSION = '1.6.0'

/** Where a storey sits relative to the others. Ground is the datum; the rest are counted off it. */
export const STOREY_RANK: Record<string, number> = { BASEMENT: -1, GROUND: 0, UPPER: 1, ATTIC: 2, ROOF: 3 }

/**
 * The storey a plan frame is read as. An unlabelled plan is the ground floor's only when no plan in view is
 * labelled GROUND (post-implementation Council A). An adapter that makes no claim for a fragment it cannot
 * place (an upper floor at an unseen index) says "I do not know", and reading that plan as the ground floor
 * beside the real one turned a two-body house into a one-body house without a word.
 */
export const planStoreyOf = (frame: SourceCoordinateFrame, groundLabelled = false): string =>
  frame.roles.storey === 'UNKNOWN' || frame.roles.storey === 'NOT_APPLICABLE' ? (groundLabelled ? 'UNKNOWN' : 'GROUND') : frame.roles.storey

/** Does any of these plan frames say, in so many words, that it is the ground floor? */
export const groundLabelledAmong = (frames: readonly SourceCoordinateFrame[]): boolean => frames.some((f) => f.roles.storey === 'GROUND')

export type PlanBandOptions = { minThickness?: number; maxThickness?: number; minLength?: number }

/** One floor plan, read. */
export type PlanReading = {
  frame: SourceCoordinateFrame
  storey: string
  registration: CoordinateRegistration | undefined
  mask: Mask
  bands: Band[]
  wallPx: number
  extent: PixelRect
  extentWeak: boolean
  extentWhy: string
  /** 005B: chains refused as the building's extent (interior, not spanning the walls), when any were. */
  extentRefused?: string[]
  /** 005B: where each axis of the frame came from. */
  extentProvenance?: { x: ExtentProvenance; y: ExtentProvenance }
  /** 005I: the framing chains' short end segments, kept or trimmed, and the sides the walls contradicted. */
  extentEndSpans?: EndSpanDecision[]
  extentRefutations?: ExtentRefutation[]
  decomposition: PlanDecomposition
}

/**
 * The map from one plan's pixels onto another's.
 *
 * One scale for both axes, because a published drawing is scaled uniformly and
 * fitting two scales to a sheet is fitting its scanner rather than its
 * building.
 */
export type PlanAlignment = {
  scale: number
  offsetX: number
  offsetY: number
  /** The region of the base plan this alignment maps the other plan's walls onto. */
  targetId: string
  targetRect: PixelRect
  /** Where this alignment actually puts the other plan's walls, in the base plan's pixels. */
  placedRect: PixelRect
  /** Fraction of the other plan's wall length that lands on a wall of the base plan. */
  agreement: number
  /** 005L: the long wall the two plans share under this placement, 2·shared / (this plan's + the base's): what decides. */
  shares: number
  /** True when both offsets come from the two plans' own dimension chains rather than from an assumption about how storeys stack. */
  stated: boolean
  /**
   * 005L (council D5L-1): what the placement's scale rests on — both plans' chains and offsets (STATED), the scale both
   * plans print (PRINTED_SCALE), the plan's rectangle fitted to a target (FITTED), facade walls paired on both axes
   * (WALL_PAIRS), or the assumption that the two sheets share one pixel scale (SAME_PIXEL_SCALE).
   */
  basis: 'STATED' | 'PRINTED_SCALE' | 'FITTED' | 'WALL_PAIRS' | 'SAME_PIXEL_SCALE'
  score: number
  why: string
}

export type StructuralLayoutOptions = {
  slug: string
  sourcePackageId: string
  sourcePackageHash: string
  graph: SourceObservationGraph
  metrics: MetricEvidenceSet
  /** Decoded pixels for a frame, or undefined where the bytes could not be decoded here. */
  raster: (frame: SourceCoordinateFrame) => Raster | undefined
  /** Restrict to these frames: a mutation test removes a drawing this way. */
  frameFilter?: (frame: SourceCoordinateFrame) => boolean
  bands?: PlanBandOptions
  /**
   * One named reading of the base plan, chosen by the plan resolver (005A)
   * when today's reading stops. Absent, the pass is exactly what it was.
   */
  plan?: PlanReadingChoice
  /** Per-frame pixel work the resolver shares between its readings; never changes an answer. */
  sheetCache?: Map<string, PlanSheet>
  /** Told at each plan copy read, for progress and cancellation. Write-only. */
  checkpoint?: Checkpoint
  /** 005K, experimental: the boundary's drawn-gap rule (`PlanDecompositionOptions.drawnGapRule`). OFF unless asked for. */
  drawnGapRule?: 'OFF' | 'ON'
  /** v3.54.3: sides of a plan sheet a validated correction classified as closed by glazing (`PlanDecompositionOptions.closeGlazedEnds`), per plan frame. */
  glazedEnds?: ReadonlyArray<{ frameId: string; side: 'TOP' | 'BOTTOM' | 'LEFT' | 'RIGHT' }>
  /** 005Y-N2: diagnostics only — told about each region the base plan is weighed in. Write-only. */
  debug?: (line: string) => void
}

/** The ink, wall bands and wall thickness of one plan copy: a function of its pixels alone. */
export type PlanSheet = { mask: Mask; bands: Band[]; wallPx: number; decompositions: Map<string, PlanDecomposition>; /** 005B: the building's walls from pixels only, which no chain or extent drew. */ witness: WallWitness | null }

/**
 * How the resolver asks for the base plan to be read. Each field is one axis
 * of the search; its first value is today's behaviour.
 */
export type PlanReadingChoice = {
  /** The copy of its storey's plan to read; the storey's other copies are not tried. */
  frameId: string
  /** Where the building is on the sheet: the widest read chains (today), the largest cluster of wall ink, or (005B) the wall witness. */
  extent: 'CHAIN_RECT' | 'WALL_MASS_CLUSTER' | 'WALL_WITNESS'
  /** How built cells become bodies: largest rectangle first (today), or walled rectangle first. */
  merge: 'LARGEST_FIRST' | 'WALLED_FIRST'
  /** Where a body's side sits when only a wall band, no chain, marks it: on the band's axis (today), or on its outer face. */
  faces: 'AS_GRIDDED' | 'OUTER_FACE'
  /** Weak chains discarded on a second reading. Snap the surviving pier axes to visible wall faces. */
  usePierFaces?: boolean
  /** A wide gap in front of a space walled on every other side: the mouth of a pocket (today), or an opening in the wall. */
  mouths: 'AS_DECIDED' | 'SHUT'
  /** Chain statements this reading re-read at another scale: a span resting on one is DERIVED, never MEASURED. */
  rereadEvidenceIds: ReadonlySet<string>
  /** The base plan's printed scale was replaced, so the other storeys are aligned by fit, not by the ratio of printed scales. */
  alignByFitOnly: boolean
}

/**
 * The layout pass's own options, and nothing else its caller carries (005L council C5L-1). The structural pass is
 * handed the publisher's figures to CHECK the layout against; the layout itself never sees them, whatever a caller
 * spreads into its options: every key it may read is named here.
 */
export const LAYOUT_OPTION_KEYS = ['slug', 'sourcePackageId', 'sourcePackageHash', 'graph', 'metrics', 'raster', 'frameFilter', 'bands', 'plan', 'sheetCache', 'checkpoint', 'drawnGapRule', 'glazedEnds', 'debug'] as const satisfies ReadonlyArray<keyof StructuralLayoutOptions>
export function layoutOptionsOnly(options: StructuralLayoutOptions): StructuralLayoutOptions {
  const out: Record<string, unknown> = {}
  for (const key of LAYOUT_OPTION_KEYS) if (options[key] !== undefined) out[key] = options[key]
  return out as StructuralLayoutOptions
}

/** What `inferStructuralLayout` works out before any of it is sealed into a set. */
export type StructuralLayoutDraft = {
  plans: PlanReading[]
  base: PlanReading | undefined
  /** Metres per pixel on the base plan, the pixel that maps to the world origin, and the chains' own ladder along each axis. */
  frame: WorldFrame | undefined
  alignments: Map<string, PlanAlignment>
  storeys: StoreyLayoutHypothesis[]
  footprintRegions: FootprintRegionHypothesis[]
  masses: MassHypothesis[]
  attachments: AttachmentRelation[]
  facadePlanes: FacadePlaneHypothesis[]
  recesses: RecessHypothesis[]
  alternatives: AlternativeGroup[]
  conflicts: LayoutConflict[]
  unresolved: LayoutGap[]
  traces: LayoutTrace[]
  /** Plan frames the pass looked at and could not read. */
  skippedPlans: SkippedPlan[]
  /**
   * 005L: for every plan of another storey, how it was registered and what each of its walled regions stands on —
   * the record the storey spans and the per-storey footprints were decided from. Diagnostic: it is not sealed into
   * the layout set, whose storeys, masses and footprint regions carry the decision itself.
   */
  storeyRegistrations: StoreyRegistration[]
  /**
   * N7-COUNCIL-FIX-02 (B-1/B-2): the exterior wall thickness the bodies were gated with and are to be built with —
   * the house's, read off its outer faces (or an estimate, said so), and each base-storey body whose own outer faces
   * are drawn otherwise, by footprint region id. Absent when there is no base plan to read it from.
   */
  wallThickness?: { house: WallThicknessReading; bodies: Record<string, WallThicknessReading> }
  /** N7-COUNCIL-FIX-03 (C-1): bodies cut on the wall the storeys above stop at (`splitAtUpperSeams`). */
  seamSplits?: SeamSplit[]
  /** v3.53.4: the eaves line of the base plan and the bodies cut on it, when it changed how the plan is cut (`taken`) — or, v3.53.5, when it left the walls' cut and says a body stands beside the roof it outlines (`beyond`). */
  roofExtent?: RoofExtent
}

/**
 * v3.53.4 — the bodies of a single-storey plan cut on its eaves line (`eave-outline.ts`) rather than on its walls.
 *
 * Walls cut a plan into rooms; a body is what one roof covers. Where the plan draws its eaves line closed around the
 * building, the roofed footprint is that line taken in to the walls, and its maximal rectangles are the roofs' own
 * rectangles: the largest is the main body, and what another reaches past it — along that body's whole width, on one
 * side — is a wing under the same eaves. A part of a rectangle no wall encloses (a porch cut out of a corner) is
 * inside its body: the roof is over it, and the corner reader (`corner-recess.ts`) builds it open.
 *
 * v3.53.5 — the eaves may outline part of the house. A walled body wholly beyond the roofed footprint (`beyond`: a
 * block beside the house under a roof of its own, a pier in the eaves' projection) is left exactly as the walls cut it
 * and takes no part in the cut of the bodies under the roof; it used to unread the outline for all of them.
 */
export type RoofExtent = {
  frameId: string
  /** What the reader found; `bodies` only when it is CLOSED and the cut is taken. */
  state: EaveOutlineReading['state']
  overhangM?: number
  /** In the layout's metres, with the region each was cut as: the main body first, then each wing with the side of the main body it stands against. */
  bodies: Array<{
    role: 'MAIN' | 'WING'
    regionId: string
    x0: number
    z0: number
    x1: number
    z1: number
    against?: 'X0' | 'X1' | 'Z0' | 'Z1'
    /** The body's walled rectangle on the plan's sheet, in pixels. */
    rectPx: PixelRect
    /** A wing: the whole rectangle the eaves enclose past the main body — its roof's — where `rectPx` is the part of it that is walled. */
    roofedPx?: PixelRect
    /** A wing: the ends of that rectangle no wall stands on (a porch under the roof), each with the posts the plan draws at its outer corners. */
    open?: Array<{ rectPx: PixelRect; postsPx: PixelRect[]; why: string }>
  }>
  /**
   * v3.53.5: the walled bodies that lie wholly beyond the roofed footprint — beside this roof, not under it. Each keeps
   * the walls' own cut; `eavesDrawnThrough` says the plan draws this roof's eaves line across the body, which puts the
   * body's own roof below those eaves. What roof it has is for the readers of its roof to say.
   */
  beyond?: Array<{ regionId: string; rectPx: PixelRect; eavesDrawnThrough: boolean }>
  /** Why the eaves cut was taken, or why the walls' cut stands. */
  taken: boolean
  why: string
}

/** A body cut on the eaves is walled at least this share of its area (the rest is a porch or a terrace under the roof). */
export const EAVES_BODY_BUILT_SHARE = 0.5
/** An end of a wing is open where at most this share of its outer faces is drawn as wall (a post is not a wall). */
export const EAVES_OPEN_WALL_SHARE = 0.1
/** … and it is closed off from the house: at least this share of the line across the wing, and of its side of the main body, is closed. */
export const EAVES_OPEN_BACK_SHARE = 0.9
/** The shortest open end read as one, and the shortest walled wing left beside it, in metres. */
export const EAVES_OPEN_MIN_M = 1.2
/** A side of the roofed footprint lies on a line of the plan's grid within this many metres, or the cut is not taken. */
export const EAVES_GRID_SNAP_M = 0.35

/**
 * The built regions of a plan re-cut on its eaves line. Returns the regions to build from (the given ones when the cut
 * is not taken) and the record. Pixels of the plan's own grid only.
 */
export function bodiesUnderTheEaves(base: PlanReading, built: readonly PlanRegion[], raster: Raster, mppX: number, mppY: number, toWorld: (rect: PixelRect) => { x0: number; z0: number; x1: number; z1: number }): { regions: PlanRegion[]; extent: RoofExtent; reading: EaveOutlineReading; pockets: BayPocket[] } {
  const reading = readEaveOutline(raster, built.map((r) => r.rect), mppX, mppY)
  const stands = (why: string): { regions: PlanRegion[]; extent: RoofExtent; reading: EaveOutlineReading; pockets: BayPocket[] } => ({ regions: [...built], reading, pockets: [], extent: { frameId: base.frame.id, state: reading.state, ...(reading.overhangM !== undefined ? { overhangM: reading.overhangM } : {}), bodies: [], taken: false, why } })
  if (reading.state !== 'CLOSED' || !reading.roofedRects || !base.registration) return stands(reading.why)
  // v3.53.5: the bodies beyond the roofed footprint keep the walls' cut; the eaves cut is made of the others
  const beyondOf = new Map((reading.beyond ?? []).map((b) => [built[b.body].id, b]))
  const beside = built.filter((r) => beyondOf.has(r.id))
  const under = built.filter((r) => !beyondOf.has(r.id))
  const d = base.decomposition
  const lx = d.linesX.map((l) => l.px)
  const ly = d.linesY.map((l) => l.px)
  const snap = (lines: readonly number[], v: number, mpp: number): number | undefined => {
    const near = [...lines].sort((a, b) => Math.abs(a - v) - Math.abs(b - v))[0]
    return near !== undefined && Math.abs(near - v) * mpp <= EAVES_GRID_SNAP_M ? near : undefined
  }
  const rects: PixelRect[] = []
  for (const r of reading.roofedRects) {
    const s = { x0: snap(lx, r.x0, mppX), x1: snap(lx, r.x1, mppX), y0: snap(ly, r.y0, mppY), y1: snap(ly, r.y1, mppY) }
    if (s.x0 === undefined || s.x1 === undefined || s.y0 === undefined || s.y1 === undefined || s.x1 <= s.x0 || s.y1 <= s.y0) return stands(`${reading.why}; a side of the roofed footprint lies on no line of the plan's grid within ${EAVES_GRID_SNAP_M} m: the walls' cut stands`)
    const rect = { x0: s.x0, y0: s.y0, x1: s.x1, y1: s.y1 }
    if (!rects.some((o) => o.x0 === rect.x0 && o.x1 === rect.x1 && o.y0 === rect.y0 && o.y1 === rect.y1)) rects.push(rect)
  }
  const area = (r: PixelRect): number => (r.x1 - r.x0) * (r.y1 - r.y0)
  rects.sort((a, b) => area(b) - area(a) || a.x0 - b.x0 || a.y0 - b.y0)
  const main = rects[0]
  type Body = { rect: PixelRect; role: 'MAIN' | 'WING'; against?: 'X0' | 'X1' | 'Z0' | 'Z1'; roofed?: PixelRect; open?: Array<{ rectPx: PixelRect; postsPx: PixelRect[]; why: string }> }
  const bodies: Body[] = [{ rect: main, role: 'MAIN' }]
  for (const r of rects.slice(1)) {
    const withinX = r.x0 >= main.x0 && r.x1 <= main.x1
    const withinY = r.y0 >= main.y0 && r.y1 <= main.y1
    if (withinX && withinY) continue
    // a wing reaches past the main body on a side, over part of that side: anything else is not two rectangles
    if (withinX === withinY) return stands(`${reading.why}; a rectangle of the roofed footprint reaches past the largest on two adjacent sides: not a body and its wings, and the walls' cut stands`)
    if (withinX) {
      if (r.y0 < main.y0) bodies.push({ rect: { x0: r.x0, x1: r.x1, y0: r.y0, y1: main.y0 }, role: 'WING', against: 'Z0' })
      if (r.y1 > main.y1) bodies.push({ rect: { x0: r.x0, x1: r.x1, y0: main.y1, y1: r.y1 }, role: 'WING', against: 'Z1' })
    } else {
      if (r.x0 < main.x0) bodies.push({ rect: { x0: r.x0, x1: main.x0, y0: r.y0, y1: r.y1 }, role: 'WING', against: 'X0' })
      if (r.x1 > main.x1) bodies.push({ rect: { x0: main.x1, x1: r.x1, y0: r.y0, y1: r.y1 }, role: 'WING', against: 'X1' })
    }
  }
  const overlap = (a: PixelRect, b: PixelRect): number => Math.max(0, Math.min(a.x1, b.x1) - Math.max(a.x0, b.x0)) * Math.max(0, Math.min(a.y1, b.y1) - Math.max(a.y0, b.y0))
  for (let i = 1; i < bodies.length; i += 1) for (let j = i + 1; j < bodies.length; j += 1) if (overlap(bodies[i].rect, bodies[j].rect) > 0) return stands(`${reading.why}; two wings of the roofed footprint overlap: the walls' cut stands`)
  // A wing's end that no wall stands on — nothing drawn as wall on its outer faces, walled off from the rest of the wing
  // and closed against the main body — is under the wing's roof and outside its walls: a porch. The wing's body is the
  // rest; the roof keeps the whole rectangle, and the posts the plan draws at the open end's outer corners carry it.
  const cellCentreIn = (c: { rect: PixelRect }, r: PixelRect): boolean => {
    const cx = (c.rect.x0 + c.rect.x1) / 2
    const cy = (c.rect.y0 + c.rect.y1) / 2
    return cx > r.x0 && cx < r.x1 && cy > r.y0 && cy < r.y1
  }
  for (const b of bodies) {
    if (b.role !== 'WING' || !b.against) continue
    const alongX = b.against === 'Z0' || b.against === 'Z1'
    const mpp = alongX ? mppX : mppY
    const cells = d.cells.filter((c) => cellCentreIn(c, b.rect))
    // edges of a cell: 0 top (y0), 1 right (x1), 2 bottom (y1), 3 left (x0)
    const [farEdge, contactEdge, lowEdge, highEdge] = b.against === 'Z1' ? [2, 0, 3, 1] : b.against === 'Z0' ? [0, 2, 3, 1] : b.against === 'X1' ? [1, 3, 0, 2] : [3, 1, 0, 2]
    const lo = (r: PixelRect): number => (alongX ? r.x0 : r.y0)
    const hi = (r: PixelRect): number => (alongX ? r.x1 : r.y1)
    const farAt = b.against === 'Z1' ? b.rect.y1 : b.against === 'Z0' ? b.rect.y0 : b.against === 'X1' ? b.rect.x1 : b.rect.x0
    const contactAt = b.against === 'Z1' ? b.rect.y0 : b.against === 'Z0' ? b.rect.y1 : b.against === 'X1' ? b.rect.x0 : b.rect.x1
    const acrossOf = (r: PixelRect, edge: number): number => (edge === 0 ? r.y0 : edge === 2 ? r.y1 : edge === 1 ? r.x1 : r.x0)
    const lengthOf = (r: PixelRect, edge: number): number => (edge % 2 === 0 ? r.x1 - r.x0 : r.y1 - r.y0)
    // the share of a line that is wall / closed, over the cells whose `edge` lies on it within `from..to` along the wing
    const share = (edge: number, at: number, from: number, to: number, what: 'wall' | 'closure'): number => {
      let length = 0
      let got = 0
      for (const c of cells) {
        if (Math.abs(acrossOf(c.rect, edge) - at) > 1) continue
        if (edge === farEdge || edge === contactEdge) { if (lo(c.rect) < from - 1 || hi(c.rect) > to + 1) continue }
        const l = lengthOf(c.rect, edge)
        length += l
        got += l * c.edges[edge][what]
      }
      return length > 0 ? got / length : 0
    }
    const stations = [...new Set(cells.flatMap((c) => [lo(c.rect), hi(c.rect)]))].sort((p, q) => p - q)
    const [w0, w1] = [stations[0], stations[stations.length - 1]]
    const open: Array<{ rectPx: PixelRect; postsPx: PixelRect[]; why: string }> = []
    let [body0, body1] = [w0, w1]
    for (const end of ['LOW', 'HIGH'] as const) {
      const inner = end === 'LOW' ? stations.slice(1, -1) : stations.slice(1, -1).reverse()
      let cut: number | undefined
      let unwalled = false
      // what the walls' own reading left unbuilt at the end of the wing is unwalled already
      for (const g of inner) {
        const [from, to] = end === 'LOW' ? [w0, g] : [g, w1]
        if (cells.some((c) => lo(c.rect) >= from - 1 && hi(c.rect) <= to + 1 && c.classification === 'BUILT')) break
        if ((to - from) * mpp >= EAVES_OPEN_MIN_M) {
          cut = g
          unwalled = true
        }
      }
      // … and so is an end the walls' reading closed on line work alone
      for (const g of unwalled ? [] : inner) {
        const [from, to] = end === 'LOW' ? [w0, g] : [g, w1]
        if (share(farEdge, farAt, from, to, 'wall') > EAVES_OPEN_WALL_SHARE) break
        if ((to - from) * mpp < EAVES_OPEN_MIN_M) continue
        // the line across the wing at g: the high edge of the cells ending there (or the low edge of those starting there)
        const back = Math.max(share(highEdge, g, w0, w1, 'wall'), share(lowEdge, g, w0, w1, 'wall'))
        if (back >= EAVES_OPEN_BACK_SHARE && share(contactEdge, contactAt, from, to, 'closure') >= EAVES_OPEN_BACK_SHARE) cut = g
      }
      if (cut === undefined) continue
      const endAt = end === 'LOW' ? w0 : w1
      if (!unwalled && share(end === 'LOW' ? lowEdge : highEdge, endAt, w0, w1, 'wall') > EAVES_OPEN_WALL_SHARE) continue
      const [from, to] = end === 'LOW' ? [w0, cut] : [cut, w1]
      const rectPx: PixelRect = alongX ? { x0: from, x1: to, y0: b.rect.y0, y1: b.rect.y1 } : { x0: b.rect.x0, x1: b.rect.x1, y0: from, y1: to }
      // the outer corner: the wing's end on its far face
      const corner = alongX ? { x: endAt, y: farAt } : { x: farAt, y: endAt }
      const inward = alongX ? { dx: end === 'LOW' ? 1 : -1, dy: farAt === b.rect.y1 ? -1 : 1 } : { dx: farAt === b.rect.x1 ? -1 : 1, dy: end === 'LOW' ? 1 : -1 }
      const post = readCornerPost(raster, corner, inward, mppX, mppY)
      open.push({ rectPx, postsPx: post ? [post] : [], why: `${unwalled ? `the ${end.toLowerCase()} ${((to - from) * mpp).toFixed(2)} m of the wing is not walled (the plan's own reading builds nothing there)` : `the ${end.toLowerCase()} ${((to - from) * mpp).toFixed(2)} m of the wing carries no wall on its outer faces, a wall across the wing closes it off and the main body is closed behind it`}: under the roof, outside the walls${post ? `, with the post the plan draws at its outer corner (${((post.x1 - post.x0) * mppX).toFixed(2)} × ${((post.y1 - post.y0) * mppY).toFixed(2)} m)` : ''}` })
      if (end === 'LOW') body0 = cut
      else body1 = cut
    }
    if (open.length === 0) continue
    if ((body1 - body0) * mpp < EAVES_OPEN_MIN_M) return stands(`${reading.why}; a wing under the eaves is open from end to end — a roof on posts, not a body: the walls' cut stands`)
    b.roofed = b.rect
    b.open = open
    b.rect = alongX ? { ...b.rect, x0: body0, x1: body1 } : { ...b.rect, y0: body0, y1: body1 }
  }
  // the cut is the plan's own when it is the walls' cut already
  const same = (a: PixelRect, b: PixelRect): boolean => Math.abs(a.x0 - b.x0) <= 1 && Math.abs(a.x1 - b.x1) <= 1 && Math.abs(a.y0 - b.y0) <= 1 && Math.abs(a.y1 - b.y1) <= 1
  // (one body, and nothing to say of its roof; with wings the cut is the same and the record still says what their roofs cover)
  // (v3.53.5: the bodies beside the eaves are the walls' cut either way, and what the plan says of them is kept)
  if (bodies.length === 1 && under.length === 1 && same(under[0].rect, bodies[0].rect)) {
    const kept = stands(`${reading.why}; the walls' cut is the eaves' cut already`)
    return beside.length > 0 ? { ...kept, extent: { ...kept.extent, beyond: beside.map((r) => ({ regionId: r.id, rectPx: r.rect, eavesDrawnThrough: beyondOf.get(r.id)?.eavesDrawnThrough === true })) } } : kept
  }
  // a rectangle cut on the eaves does not reach into a body that stands beside them
  for (const b of bodies) for (const r of beside) if (overlap(b.roofed ?? b.rect, r.rect) > 0.02 * area(r.rect)) return stands(`${reading.why}; a rectangle of the roofed footprint reaches into a body that lies beyond it: the walls' cut stands`)
  // every cell the walls' cut built under the eaves lies under them, and each body cut on them is mostly walled
  const builtCells = d.cells.filter((c) => under.some((r) => r.cells.some((x) => x.ix === c.ix && x.iy === c.iy)))
  if (builtCells.some((c) => !bodies.some((b) => cellCentreIn(c, b.roofed ?? b.rect)))) return stands(`${reading.why}; a walled cell of the plan lies outside the roofed footprint's rectangles: the walls' cut stands`)
  for (const b of bodies) {
    const share = builtCells.filter((c) => cellCentreIn(c, b.rect)).reduce((a, c) => a + area(c.rect), 0) / Math.max(1, area(b.rect))
    if (share < EAVES_BODY_BUILT_SHARE) return stands(`${reading.why}; only ${Math.round(share * 100)}% of the ${b.role === 'MAIN' ? 'largest rectangle' : 'wing'} under the eaves is walled — a roof on posts, not a body: the walls' cut stands`)
  }
  const reg = base.registration
  const toMetric = (rect: PixelRect): PlanRegion['metric'] => {
    const u0 = (rect.x0 - reg.originPx.x) * reg.metresPerPixelX
    const u1 = (rect.x1 - reg.originPx.x) * reg.metresPerPixelX
    const v0 = (rect.y0 - reg.originPx.y) * reg.metresPerPixelY
    const v1 = (rect.y1 - reg.originPx.y) * reg.metresPerPixelY
    return { x0: round6(Math.min(u0, u1)), z0: round6(Math.min(v0, v1)), x1: round6(Math.max(u0, u1)), z1: round6(Math.max(v0, v1)) }
  }
  // What the walls' own reading left unbuilt inside the main rectangle, on one face of it and clear of its corners, is
  // a recess in that face — an entrance set back under the roof. The body keeps its rectangle and the recess is cut out
  // of it, as it is out of a body whose front reaches the walls' face in strips (`pocketRecesses`). Unbuilt at a corner,
  // it is a covered corner, which the corner reader builds.
  const mainRect = bodies[0].rect
  const recessCells = new Set<string>()
  const pocketRects: Array<{ side: PlanSide; rect: PixelRect }> = []
  {
    const open = d.cells.filter((c) => cellCentreIn(c, mainRect) && c.classification !== 'BUILT')
    const seen = new Set<string>()
    for (const start of open) {
      if (seen.has(`${start.ix}:${start.iy}`)) continue
      const group = [start]
      seen.add(`${start.ix}:${start.iy}`)
      for (let i = 0; i < group.length; i += 1) {
        for (const n of open) {
          if (seen.has(`${n.ix}:${n.iy}`) || Math.abs(n.ix - group[i].ix) + Math.abs(n.iy - group[i].iy) !== 1) continue
          seen.add(`${n.ix}:${n.iy}`)
          group.push(n)
        }
      }
      const rect = { x0: Math.min(...group.map((c) => c.rect.x0)), y0: Math.min(...group.map((c) => c.rect.y0)), x1: Math.max(...group.map((c) => c.rect.x1)), y1: Math.max(...group.map((c) => c.rect.y1)) }
      if (Math.abs(group.reduce((a, c) => a + area(c.rect), 0) - area(rect)) > 0.01 * area(rect)) continue
      const sides: PlanSide[] = [...(Math.abs(rect.y0 - mainRect.y0) <= 1 ? ['MIN_Z' as const] : []), ...(Math.abs(rect.y1 - mainRect.y1) <= 1 ? ['MAX_Z' as const] : []), ...(Math.abs(rect.x0 - mainRect.x0) <= 1 ? ['MIN_X' as const] : []), ...(Math.abs(rect.x1 - mainRect.x1) <= 1 ? ['MAX_X' as const] : [])]
      if (sides.length !== 1) continue
      pocketRects.push({ side: sides[0], rect })
      for (const c of group) recessCells.add(`${c.ix}:${c.iy}`)
    }
  }
  const usedIds = new Set<string>(beside.map((r) => r.id))
  const besideCells = new Set(beside.flatMap((r) => r.cells.map((x) => `${x.ix}:${x.iy}`)))
  const cut: PlanRegion[] = bodies.map((b) => {
    const cells = d.cells.filter((c) => cellCentreIn(c, b.rect) && !besideCells.has(`${c.ix}:${c.iy}`) && !(b.role === 'MAIN' && recessCells.has(`${c.ix}:${c.iy}`))).map((c) => ({ ix: c.ix, iy: c.iy })).sort((p, q) => p.iy - q.iy || p.ix - q.ix)
    // the id of the walled region it mostly is, so a body keeps its name where the cut only grows it
    const parent = [...under].sort((p, q) => overlap(q.rect, b.rect) - overlap(p.rect, b.rect) || p.id.localeCompare(q.id))[0]
    const id = parent && overlap(parent.rect, b.rect) > 0 && !usedIds.has(parent.id) ? parent.id : `region-built-${cells[0]?.ix ?? 0}-${cells[0]?.iy ?? 0}-eaves`
    usedIds.add(id)
    const walled = under.filter((o) => overlap(o.rect, b.rect) > 0)
    return {
      id,
      classification: 'BUILT' as const,
      rect: { x0: round6(b.rect.x0), y0: round6(b.rect.y0), x1: round6(b.rect.x1), y1: round6(b.rect.y1) },
      metric: toMetric(b.rect),
      cells,
      confidence: round6(Math.min(...walled.map((o) => o.confidence), 0.9)),
      why: b.role === 'MAIN' ? `the largest rectangle under the eaves line the plan draws (${walled.length} walled region${walled.length === 1 ? '' : 's'} of it): one roof, one body` : `what the eaves line encloses past the main body's ${b.against === 'Z0' || b.against === 'Z1' ? 'face across z' : 'face across x'}: a wing under the same eaves`,
    }
  })
  const regions: PlanRegion[] = [...cut, ...beside]
  return {
    regions,
    reading,
    pockets: pocketRects.map((q) => ({ bodyRegionId: regions[0].id, side: q.side, rect: q.rect, why: `a part of the main body's rectangle under the eaves that its walls leave unbuilt, ${(((q.side === 'MIN_X' || q.side === 'MAX_X' ? q.rect.x1 - q.rect.x0 : q.rect.y1 - q.rect.y0) * (q.side === 'MIN_X' || q.side === 'MAX_X' ? mppX : mppY))).toFixed(2)} m deep, on one face and clear of its corners: a recess in that face, under the roof` })),
    extent: {
      frameId: base.frame.id,
      state: 'CLOSED',
      overhangM: reading.overhangM as number,
      bodies: bodies.map((b, i) => ({ role: b.role, regionId: regions[i].id, ...toWorld(b.rect), ...(b.against ? { against: b.against } : {}), rectPx: b.rect, ...(b.roofed ? { roofedPx: b.roofed } : {}), ...(b.open ? { open: b.open } : {}) })),
      ...(beside.length > 0 ? { beyond: beside.map((r) => ({ regionId: r.id, rectPx: r.rect, eavesDrawnThrough: beyondOf.get(r.id)?.eavesDrawnThrough === true })) } : {}),
      taken: true,
      why: `${reading.why}: the plan is cut on it into ${bodies.length === 1 ? 'one body' : `a main body and ${bodies.length - 1} wing${bodies.length === 2 ? '' : 's'}`} where its walls cut ${beside.length > 0 ? 'that part of it' : 'it'} into ${under.length}${bodies.some((b) => b.open) ? `; ${bodies.reduce((a, b) => a + (b.open?.length ?? 0), 0)} end of a wing is open under the roof` : ''}${beside.length > 0 ? `; ${beside.length} bod${beside.length === 1 ? 'y stands' : 'ies stand'} beside it as the walls cut ${beside.length === 1 ? 'it' : 'them'}` : ''}`,
    },
  }
}

/** The convention for an exterior wall when a plan gives nothing to read (= `CONVENTIONS.wallThickness`). */
const CONVENTION_WALL_M = 0.38

/**
 * 005L: how one walled region of another storey's plan stands on one body of the plan below, once registered.
 *
 * Two questions the old single scalar folded into one. Registration says where the plan sits; support says which
 * body carries each of its walled regions. A 30 m² upper floor over a 100 m² house covers 30 % of the house and is
 * carried by it entirely; a one-storey garage under the corner of a registered plan's bounding box carries nothing.
 */
export type StoreySupportRelation = {
  upperStoreyId: string
  upperFrameId: string
  upperRegionId: string
  lowerMassId: string
  /** The placement it was measured under: target, scale and offsets. */
  alignmentId: string
  intersectionM2: number
  /** intersection / the upper region's area: how much of the region this body carries. */
  upperSupportedShare: number
  /** intersection / the body's area: how much of the body the region covers. Never the criterion on its own. */
  lowerCoveredShare: number
  /** The overlap's extent along x and z, in metres. */
  overlapM: { x: number; z: number }
  /** How much of the plan's wall landed on wall under this placement. */
  wallAgreement: number
  /**
   * SUPPORTS: the region stands on the body over at least a room's span along both axes. INCIDENTAL: they overlap,
   * but by less than that — a wall's thickness, a registration's jitter, an eave — which carries nothing. NONE.
   */
  supportStatus: 'SUPPORTS' | 'INCIDENTAL' | 'NONE'
  evidenceIds: string[]
  why: string
}

/** 005L: one walled region of another storey's plan, as the support relation weighed it. */
export type UpperRegionRecord = {
  regionId: string
  /** In its own plan's pixels. */
  pixelRect: PixelRect
  /** Registered onto the plan below, in world metres. */
  bounds: { x0: number; z0: number; x1: number; z1: number }
  areaM2: number
  /** Share of its own perimeter drawn as wall. */
  wallFraction: number
  /** Share of its own perimeter drawn as wall of a storey's thickness (005L council A5L-8). */
  storeyWallFraction: number
  /** False when it is no storey's body: line work round it, or narrower than two walls and a room. */
  body: boolean
  /** Area standing on no body below, after the bodies that carry or touch it. */
  unsupportedM2: number
  overhang: 'NONE' | 'WITHIN_TOLERANCE' | 'BEYOND_TOLERANCE' | 'UNSUPPORTED' | 'NOT_A_BODY'
  why: string
}

/** 005L: one plan of another storey: its registration, its walled regions and what each stands on. */
export type StoreyRegistration = {
  frameId: string
  storeyId: string
  storeyIndex: number
  declaredRole: string
  /** How many distinct placements were weighed, and the chosen one. */
  candidates: number
  chosen?: { targetId: string; scale: number; offsetX: number; offsetY: number; agreement: number; score: number; stated: boolean }
  /** The best placement that stands the storey on other bodies, or on the same ones materially differently. */
  rival?: { targetId: string; scale: number; offsetX: number; offsetY: number; score: number; masses: string[] }
  margin?: number
  /** How finely the walls tell two placements apart; a rival nearer than this is a tie (005L council A5L-7). */
  resolution?: number
  /**
   * What the chosen placement's scale rests on, and — where that is the assumption that the two sheets share one pixel
   * scale — whether a placement on other evidence (a printed scale, facade wall pairs) agrees with it (council D5L-1).
   */
  scaleBasis?: { basis: PlanAlignment['basis']; corroborated: boolean; why: string }
  /** Where both plans print a scale and the best fit is at another: whether the printed scale stood (005L council A5L-1). */
  printedScale?: { k: number; sharesAgainstFit: number; bodyInsideBelow: boolean; outcome: 'HELD' | 'REFUTED' }
  /**
   * A reading the drawings state (both plans' chains, or the scale both print), kept against a placement the walls fit
   * better: the fit it was held against and whether that fit stands the storey elsewhere (005L council A5L-11).
   */
  held?: { by: 'STATEMENT' | 'PRINTED_SCALE'; over: { targetId: string; scale: number; offsetX: number; offsetY: number; score: number; masses: string[] }; standsElsewhere: boolean }
  decision: 'STACKED' | 'AMBIGUOUS' | 'NOT_REGISTERED' | 'NO_SUPPORT'
  regions: UpperRegionRecord[]
  relations: StoreySupportRelation[]
  why: string
}

const DEFAULT_BANDS: Required<PlanBandOptions> = { minThickness: 6, maxThickness: 40, minLength: 24 }

/**
 * How much of a region's perimeter must be drawn as wall for it to be a body.
 *
 * Low, because a real building's perimeter includes glazing, doors and garage
 * openings, and a house with a fully glazed garden wall is still a house. High
 * enough that a rectangle of paving with a kerb round it is not.
 */
const MIN_MASS_WALL_FRACTION = 0.35

/**
 * The narrowest a walled body can be (`minBodySpanM`, `exterior-walls.ts`): two of its own walls and a little room
 * between them. A strip narrower than this is the thickness of a wall, a step between two outer faces, or a pier —
 * ring walls on it would meet each other before they met anything else. N7-COUNCIL-FIX-02 (B-2): measured with the
 * same exterior wall the emitter builds the body with, not with the plan's drawn-band median.
 */

const quantity = (value: number, low: number, high: number, unit: LayoutQuantity['unit'], basis: LayoutQuantity['basis'], evidenceIds: string[], why: string): LayoutQuantity => ({
  value: round6(value),
  low: round6(low),
  high: round6(high),
  unit,
  basis,
  evidenceIds,
  why,
})

// ---------------------------------------------------------------------------
// 1. reading the plans
// ---------------------------------------------------------------------------

/**
 * Every floor plan in the package, decomposed.
 *
 * One frame per storey: the largest dimensioned copy, because a bigger raster
 * of the same drawing carries the same lines at more pixels and a dimensioned
 * copy carries the chains that turn them into metres.
 */
/** A plan frame the pass looked at and did not read, and why. */
export type SkippedPlan = { frameId: string; code: 'NOT_DECODABLE' | 'NO_EXTENT' | 'STOREY_UNKNOWN'; longBands?: number; why: string }

export function readPlans(options: StructuralLayoutOptions): { plans: PlanReading[]; unresolved: LayoutGap[]; skipped: SkippedPlan[] } {
  const keep = options.frameFilter
  const bandOptions = { ...DEFAULT_BANDS, ...options.bands }
  const unresolved: LayoutGap[] = []
  const skipped: SkippedPlan[] = []
  const byStorey = new Map<string, SourceCoordinateFrame[]>()
  const planFrames = options.graph.coordinateFrames.filter((f) => f.roles.projection === 'ORTHOGRAPHIC_PLAN' && f.roles.document === 'FLOOR_PLAN' && (!keep || keep(f)))
  const groundLabelled = groundLabelledAmong(planFrames)
  for (const frame of planFrames) {
    const storey = planStoreyOf(frame, groundLabelled)
    if (storey === 'UNKNOWN') {
      const why = 'no storey is claimed for it and another plan is labelled the ground floor: which floor it draws cannot be told, so it is not read'
      skipped.push({ frameId: frame.id, code: 'STOREY_UNKNOWN', why })
      unresolved.push({ id: stableId('gap', 'plan-storey', { frameId: frame.id }), what: 'which storey an unlabelled floor plan draws', reason: why, status: 'MISSING', frameIds: [frame.id] })
      continue
    }
    if (!(storey in STOREY_RANK)) continue
    byStorey.set(storey, [...(byStorey.get(storey) ?? []), frame])
  }

  const plans: PlanReading[] = []
  const choice = options.plan
  for (const [storey, frames] of [...byStorey].sort((a, b) => STOREY_RANK[a[0]] - STOREY_RANK[b[0]])) {
    const chosen = choice ? frames.find((f) => f.id === choice.frameId) : undefined
    const ordered = chosen
      ? [chosen]
      : [...frames].sort((a, b) => {
          const dimensioned = (f: SourceCoordinateFrame): number => (f.roles.annotation === 'DIMENSIONED' ? 1 : 0)
          return dimensioned(b) - dimensioned(a) || b.size.width * b.size.height - a.size.width * a.size.height || a.id.localeCompare(b.id)
        })
    let read = false
    for (const frame of ordered) {
      options.checkpoint?.tick({ subphase: { id: 'PLAN_READ', label: `reading the ${storey.toLowerCase()} plan` } })
      const sheet = planSheet(frame, options, bandOptions)
      if (!sheet) {
        skipped.push({ frameId: frame.id, code: 'NOT_DECODABLE', why: 'its bytes could not be decoded here' })
        continue
      }
      const { mask, bands, wallPx } = sheet
      const chains = options.metrics.chains.filter((c) => c.frameId === frame.id)
      const cluster = chosen === frame && choice?.extent === 'WALL_MASS_CLUSTER' ? wallClusterExtent(mask, wallPx) : undefined
      const witnessed = chosen === frame && choice?.extent === 'WALL_WITNESS' && sheet.witness ? sheet.witness : undefined
      const extent: PlanExtent | null = cluster
        ? { rect: cluster.rect, weak: false, why: cluster.why }
        : witnessed
          ? { rect: witnessed.rect, weak: true, why: `the wall witness: ${witnessed.why}`, provenance: { x: 'WALL_GEOMETRY_EXTENT', y: 'WALL_GEOMETRY_EXTENT' } }
          : planExtent(chains, bands, wallPx, sheet.witness, options.metrics.dimensionObservations?.filter((o) => o.frameId === frame.id))
      if (!extent) {
        const longBands = bands.filter((b) => b.length >= wallPx * 2.5).length
        skipped.push({ frameId: frame.id, code: 'NO_EXTENT', longBands, why: `no dimension chain on it read a value and its ${longBands} long wall band${longBands === 1 ? '' : 's'} do not run along both axes` })
        continue
      }
      const registration =
        options.metrics.coordinateRegistrations.find((r) => r.frameId === frame.id && r.plane === 'PLAN_XZ') ??
        // A plan with no chains of its own has no scale of its own either. It
        // is still worth decomposing — the shape of its walls is what the
        // storey registration matches on — so it borrows a unit scale and is
        // never allowed to state a metre.
        placeholderRegistration(frame)
      // The decomposition is a function of the pixels, the extent and the scale; the
      // resolver asks for the same one under several merges and faces.
      const shutMouths = chosen === frame && choice?.mouths === 'SHUT'
      const glazed = (options.glazedEnds ?? []).filter((g) => g.frameId === frame.id).map((g) => g.side)
      const key = `${extent.rect.x0},${extent.rect.y0},${extent.rect.x1},${extent.rect.y1}|${registration.metresPerPixelX},${registration.metresPerPixelY}${shutMouths ? '|mouths-shut' : ''}${glazed.length > 0 ? `|glazed-${[...glazed].sort().join('-')}` : ''}`
      const decomposition = sheet.decompositions.get(key) ?? decomposePlan(mask, chains, bands, registration, extent.rect, { callouts: planCallouts(options.metrics, frame.id), calloutRings: planCalloutRings(options.metrics, frame.id), sheetWallPx: wallPx, exteriorTicks: exteriorTicksOf(chains, extent.roles), extentSides: extentSidesOf(chains, extent, wallPx), checkpoint: options.checkpoint, ...(shutMouths ? { shutPocketMouths: true } : {}), ...(options.drawnGapRule === 'ON' ? { drawnGapRule: 'ON' as const } : {}), ...(glazed.length > 0 ? { closeGlazedEnds: glazed } : {}) })
      sheet.decompositions.set(key, decomposition)
      plans.push({
        frame,
        storey,
        registration: options.metrics.coordinateRegistrations.find((r) => r.frameId === frame.id && r.plane === 'PLAN_XZ'),
        mask,
        bands,
        wallPx,
        extent: extent.rect,
        extentWeak: extent.weak,
        extentWhy: extent.why,
        ...(extent.refused && extent.refused.length > 0 ? { extentRefused: extent.refused } : {}),
        ...(extent.provenance ? { extentProvenance: extent.provenance } : {}),
        ...(extent.endSpans && extent.endSpans.length > 0 ? { extentEndSpans: extent.endSpans } : {}),
        ...(extent.refutations && extent.refutations.length > 0 ? { extentRefutations: extent.refutations } : {}),
        decomposition,
      })
      read = true
      break
    }
    if (!read) {
      unresolved.push({
        id: stableId('gap', `plan-${storey.toLowerCase()}`, { storey }),
        what: `a decomposable plan of the ${storey.toLowerCase()} storey`,
        reason: 'none of this storey’s plans could be decoded, or none carried a chain or a wall to frame it with',
        status: 'MISSING',
        frameIds: frames.map((f) => f.id),
      })
    }
  }
  return { plans, unresolved, skipped }
}

/**
 * The ink mask, wall bands and wall thickness of one plan copy, from its
 * pixels alone — computed once per frame when a cache is supplied.
 *
 * Two band passes. The first is deliberately permissive and exists only to
 * measure the thickness this drawing draws a wall at; the second looks for
 * walls AT that thickness. A fixed window cannot do both jobs — it is either
 * wide enough to find a wall on a small raster, in which case it also finds
 * every hatch and leader line on a large one, or narrow enough to reject those
 * and blind to half the walls on the small one.
 */
/** A survey band this share of the longest one's length or more runs the length of the building. */
const RUNNING_WALL_SHARE = 0.8
/** The second pass keeps bands from this share of the measured wall thickness (a thin partition) … */
const WALL_WINDOW_MIN_SHARE = 0.45
/** … up to this multiple of it (an outer wall drawn about twice a partition) … */
const WALL_WINDOW_MAX_SHARE = 1.9
/** … and no band shorter than this multiple of it (a hatch stroke or a door jamb is not a wall). */
const WALL_WINDOW_MIN_LENGTH_SHARE = 1.6
/** Floors in pixels, so that a tiny raster still has a window to look through. */
const WALL_WINDOW_MIN_THICKNESS_PX = 3
const WALL_WINDOW_MIN_MAX_PX = 6
const WALL_WINDOW_MIN_LENGTH_PX = 8

type SurveyBand = { length: number; thickness: number }

/**
 * The thickness and length window the second band pass looks through, from the first pass's survey. It is centred on
 * the measured wall thickness `wallPx`, and widened to hold every wall that runs the length of the building
 * (`RUNNING_WALL_SHARE`): where a sheet's partitions outnumber its outer walls the typical thickness is a partition's,
 * and an outer wall a hair over `WALL_WINDOW_MAX_SHARE` of it (A01: 22 px against 11) would drop out of the second pass —
 * its side of the house then stood on the next line inside. Only long bands widen the window: a short thick blot
 * (a chimney, a column) does not.
 */
export function wallBandWindow(survey: readonly SurveyBand[], wallPx: number, maxThicknessPx: number): Required<Pick<PlanBandOptions, 'minThickness' | 'maxThickness' | 'minLength'>> {
  const longest = Math.max(0, ...survey.map((b) => b.length))
  const runningWallPx = Math.max(0, ...survey.filter((b) => b.length >= longest * RUNNING_WALL_SHARE).map((b) => b.thickness))
  return {
    minThickness: Math.max(WALL_WINDOW_MIN_THICKNESS_PX, Math.round(wallPx * WALL_WINDOW_MIN_SHARE)),
    maxThickness: Math.min(maxThicknessPx, Math.max(WALL_WINDOW_MIN_MAX_PX, Math.round(wallPx * WALL_WINDOW_MAX_SHARE), Math.ceil(runningWallPx) + 1)),
    minLength: Math.max(WALL_WINDOW_MIN_LENGTH_PX, Math.round(wallPx * WALL_WINDOW_MIN_LENGTH_SHARE)),
  }
}

/**
 * B1 (A1 #3): the second pass's window from the sheet's OWN thickness distribution, not from multiples fixed on the
 * first house read: the length-weighted 5 % and 95 % quantiles of the bands that run three walls or more, widened by
 * a tenth, and never narrower than the measured wall or the running wall. It is used only where the fixed window has
 * already failed (`v2/approximate-plan.ts`, SHEET_WINDOW): replayed in place of the fixed window on every house, it
 * improved two holdout plans and broke two development ones (stage B1 report), so it does not replace it.
 */
export function sheetWallWindow(survey: readonly SurveyBand[], wallPx: number, maxThicknessPx: number): Required<Pick<PlanBandOptions, 'minThickness' | 'maxThickness' | 'minLength'>> {
  const long = survey.filter((b) => b.length >= 3 * wallPx).map((b) => ({ t: b.thickness, w: b.length })).sort((a, b) => a.t - b.t)
  const total = long.reduce((a, b) => a + b.w, 0)
  if (!(total > 0)) return wallBandWindow(survey, wallPx, maxThicknessPx)
  const quantile = (f: number): number => {
    let run = 0
    for (const e of long) {
      run += e.w
      if (run >= f * total) return e.t
    }
    return long[long.length - 1].t
  }
  const longest = Math.max(0, ...survey.map((b) => b.length))
  const runningWallPx = Math.max(0, ...survey.filter((b) => b.length >= longest * RUNNING_WALL_SHARE).map((b) => b.thickness))
  return {
    minThickness: Math.max(WALL_WINDOW_MIN_THICKNESS_PX, Math.floor(Math.min(quantile(0.05), wallPx) * 0.9)),
    maxThickness: Math.min(maxThicknessPx, Math.max(WALL_WINDOW_MIN_MAX_PX, Math.ceil(Math.max(quantile(0.95), wallPx) * 1.1), Math.ceil(runningWallPx) + 1)),
    minLength: Math.max(WALL_WINDOW_MIN_LENGTH_PX, Math.round(wallPx * WALL_WINDOW_MIN_LENGTH_SHARE)),
  }
}

export function planSheet(frame: SourceCoordinateFrame, options: StructuralLayoutOptions, bandOptions: Required<PlanBandOptions> = { ...DEFAULT_BANDS, ...options.bands }, window: 'FIXED' | 'SHEET' = 'FIXED'): PlanSheet | undefined {
  const cached = window === 'FIXED' ? options.sheetCache?.get(frame.id) : undefined
  if (cached) return cached
  const raster = options.raster(frame)
  if (!raster) return undefined
  const mask = adaptiveInkMask(inkChannel(raster), {})
  const survey = runLengthBands(mask, bandOptions)
  const wallPx = bandWallThickness(survey, DEFAULT_BANDS.minThickness * 2)
  const bands = runLengthBands(mask, (window === 'SHEET' ? sheetWallWindow : wallBandWindow)(survey, wallPx, bandOptions.maxThickness))
  const sheet: PlanSheet = { mask, bands, wallPx, decompositions: new Map(), witness: wallWitness(bands, wallPx, mask) }
  if (window === 'FIXED') options.sheetCache?.set(frame.id, sheet)
  return sheet
}

/**
 * The ticks of a plan's exterior dimension chains, read or not (005C): where the drawing says a facade's face is,
 * whatever its labels read. Horizontal chains tick x positions, vertical ones y positions.
 */
export function exteriorTicksOf(chains: readonly DimensionChain[], roles: PlanExtent['roles']): { x: number[]; y: number[] } {
  const exterior = new Set((roles ?? []).filter((r) => r.role === 'EXTERIOR').map((r) => r.chainId))
  const x = new Set<number>()
  const y = new Set<number>()
  for (const c of chains) {
    if (!exterior.has(c.id)) continue
    for (const t of c.ticksPx) (c.axis === 'HORIZONTAL' ? x : y).add(t)
  }
  return { x: [...x].sort((a, b) => a - b), y: [...y].sort((a, b) => a - b) }
}

/**
 * 005F (pre-review C): the sides of the plan's extent its exterior dimension chains state. A side is SUPPORTED when an
 * exterior chain that covers the wall witness ends on it within a wall, on a mark not rejected; STRONG when two such
 * chains on lines more than one wall apart end within a wall of each other, or one of them is closed by its own
 * readings alone (no value restated or chosen by a scale). A side the extent took from the walls themselves is stated by
 * nothing. Chain geometry decides where a side is; printed values only whether one chain alone is strong.
 */
export function extentSidesOf(chains: readonly DimensionChain[], extent: PlanExtent, wallPx: number): ExtentSideStatement[] {
  const roles = new Map((extent.roles ?? []).map((r) => [r.chainId, r]))
  const E = extent.rect
  const sides: Array<{ side: ExtentSideStatement['side']; axis: 'HORIZONTAL' | 'VERTICAL'; at: number; low: boolean; provenance?: string }> = [
    { side: 'W', axis: 'HORIZONTAL', at: E.x0, low: true, provenance: extent.provenance?.x },
    { side: 'E', axis: 'HORIZONTAL', at: E.x1, low: false, provenance: extent.provenance?.x },
    { side: 'N', axis: 'VERTICAL', at: E.y0, low: true, provenance: extent.provenance?.y },
    { side: 'S', axis: 'VERTICAL', at: E.y1, low: false, provenance: extent.provenance?.y },
  ]
  const out: ExtentSideStatement[] = []
  for (const d of sides) {
    if (d.provenance === 'WALL_GEOMETRY_EXTENT') continue
    const stating = chains.filter((c) => {
      if (c.axis !== d.axis) return false
      const role = roles.get(c.id)
      if (!role || role.role !== 'EXTERIOR' || !role.coversWitness) return false
      const i = d.low ? 0 : c.ticksPx.length - 1
      if (Math.abs(c.ticksPx[i] - d.at) > wallPx) return false
      return c.marks?.length === c.ticksPx.length ? c.marks[i].class !== 'REJECTED' : true
    })
    if (stating.length === 0) continue
    // two chains on lines more than a wall apart whose ends agree within a wall (contract B1, C5F-9)
    const endOf = (c: DimensionChain): number => c.ticksPx[d.low ? 0 : c.ticksPx.length - 1]
    const twoLines = stating.some((a, i) => stating.slice(i + 1).some((b) => Math.abs(a.baselinePx - b.baselinePx) > wallPx && Math.abs(endOf(a) - endOf(b)) <= wallPx))
    // one chain is strong when its own readings close it: at least two READ segments and none restated from a scale
    // (DERIVED) or chosen by one (CHAIN_CORRECTED) — post-review D5F-5
    const readAndCloses = stating.some((c) => c.closes && c.segments.filter((g) => g.origin === 'READ').length >= 2 && c.segments.every((g) => g.origin === 'READ'))
    out.push({ side: d.side, atPx: round6(d.at), strength: twoLines || readAndCloses ? 'STRONG' : 'SUPPORTED', chainIds: stating.map((c) => c.id).sort() })
  }
  return out
}

/** The opening callouts printed on one plan, as the decomposition weighs them: where each sits and every width it might say. */
/** EXTERIOR-COMPLETE: the plan's opening-callout rings (a circle split by its bar), read or not, by centre and radius. */
export function planCalloutRings(metrics: MetricEvidenceSet, frameId: string): Array<{ at: { x: number; y: number }; radiusPx: number }> {
  return (metrics.calloutRings ?? [])
    .filter((r) => r.frameId === frameId && r.finders.includes('OPENING'))
    .map((r) => ({ at: { x: r.centrePx.x, y: r.centrePx.y }, radiusPx: r.radiusPx }))
    .sort((a, b) => a.at.y - b.at.y || a.at.x - b.at.x)
}

export function planCallouts(metrics: MetricEvidenceSet, frameId: string): PlanCallout[] {
  return metrics.evidence
    .filter((e) => e.kind === 'OPENING_CALLOUT' && e.frameId === frameId && e.textBox !== undefined)
    .map((e) => {
      const box = e.textBox as PixelRect
      const widths = [{ value: e.value, confidence: e.confidence }, ...e.alternatives.filter((a) => a.why.startsWith('width')).map((a) => ({ value: a.value, confidence: a.confidence }))]
      const seen = new Set<number>()
      return {
        id: e.id,
        at: { x: round6((box.x0 + box.x1) / 2), y: round6((box.y0 + box.y1) / 2) },
        widthsCm: widths.filter((w) => (seen.has(w.value) ? false : (seen.add(w.value), true))),
      }
    })
    .sort((a, b) => a.id.localeCompare(b.id))
}

/** A unit-scale registration for a plan that states no scale: enough to decompose with, never enough to measure with. */
function placeholderRegistration(frame: SourceCoordinateFrame): CoordinateRegistration {
  return {
    id: `reg-unscaled-${frame.id}`,
    frameId: frame.id,
    assetId: frame.assetId,
    variantByteHash: frame.variantByteHash,
    plane: 'PLAN_XZ',
    metresPerPixelX: 1,
    metresPerPixelY: 1,
    anisotropy: 1,
    originPx: { x: 0, y: 0 },
    flipX: false,
    flipY: false,
    anchors: [],
    rejected: [],
    residual: { rmsM: 0, maxM: 0, rmsPx: 0 },
    confidence: 0,
    provenance: { extractor: 'DERIVED', name: LAYOUT_INFERENCE_NAME, detail: 'this plan states no scale; its pixels are kept as pixels' },
  }
}

/**
 * Which plan the building's coordinates come from.
 *
 * The one with a real registration, a walled envelope, the most wall drawn on
 * it and a frame its own chains agree with. In practice that is the ground
 * floor of a dimensioned set, and it is chosen on those properties rather than
 * on its storey so that a package which dimensions only its upper floor is
 * measured off the drawing that states something.
 */
export function chooseBasePlan(plans: readonly PlanReading[]): PlanReading | undefined {
  const score = (p: PlanReading): number =>
    (p.registration ? 2 : 0) +
    (p.decomposition.envelope ? 2 : 0) +
    (p.extentWeak ? 0 : 1) +
    Math.min(1.5, p.bands.reduce((a, b) => a + b.length, 0) / 2000) +
    (p.storey === 'GROUND' ? 0.75 : 0) -
    (p.registration ? p.registration.residual.rmsM * 2 : 0)
  return [...plans].sort((a, b) => score(b) - score(a) || a.frame.id.localeCompare(b.frame.id))[0]
}

// ---------------------------------------------------------------------------
// 2. registering one storey onto another
// ---------------------------------------------------------------------------

const centre = (r: PixelRect): { x: number; y: number } => ({ x: (r.x0 + r.x1) / 2, y: (r.y0 + r.y1) / 2 })
const width = (r: PixelRect): number => r.x1 - r.x0
const height = (r: PixelRect): number => r.y1 - r.y0

/**
 * A strip of an outline frame: a body whose narrow side is under a quarter of the widest body's (005C
 * post-review). The largest-first cut of a stepped outline leaves them along a face; an upper storey registered
 * onto one, or a strip taken for the main body, puts the house on its porch.
 */
const STRIP_SHARE = 0.25
function stripsOf<T>(items: readonly T[], rectOf: (item: T) => { w: number; h: number }): Set<T> {
  const widest = Math.max(0, ...items.map((i) => Math.min(rectOf(i).w, rectOf(i).h)))
  return new Set(items.filter((i) => Math.min(rectOf(i).w, rectOf(i).h) < widest * STRIP_SHARE))
}

/** Candidate targets on the base plan: each of its masses (on an outline frame, none of its strips), and the whole building. */
export function alignmentTargets(base: PlanReading): Array<{ id: string; rect: PixelRect }> {
  const out: Array<{ id: string; rect: PixelRect }> = []
  const built = base.decomposition.regions.filter((r) => r.classification === 'BUILT')
  const strips = base.decomposition.envelope?.outline ? stripsOf(built, (r) => ({ w: (r.rect.x1 - r.rect.x0) * (base.registration?.metresPerPixelX ?? 1), h: (r.rect.y1 - r.rect.y0) * (base.registration?.metresPerPixelY ?? 1) })) : new Set<PlanRegion>()
  for (const region of built) if (!strips.has(region)) out.push({ id: region.id, rect: region.rect })
  if (base.decomposition.envelope) out.push({ id: 'envelope', rect: base.decomposition.envelope.rect })
  // 005F: a room the boundary completed against the house (`boundary-completion.ts`) widens the envelope, and an
  // upper storey over the house is then no longer the envelope's shape. The house without its attached rooms is the
  // other reading, named as such: which of the two the upper plan stands on is the walls' question, as for any target.
  const tolerance = base.wallPx
  const attached = (base.decomposition.boundary?.completions ?? []).filter((p) => p.decision === 'ACCEPTED' && p.kind === 'ATTACHED_ROOM').map((p) => p.rect)
  const inside = (r: PixelRect, c: PixelRect): boolean => r.x0 >= c.x0 - tolerance && r.x1 <= c.x1 + tolerance && r.y0 >= c.y0 - tolerance && r.y1 <= c.y1 + tolerance
  const house = built.filter((r) => !attached.some((c) => inside(r.rect, c)))
  if (base.decomposition.envelope && attached.length > 0 && house.length > 0 && house.length < built.length) {
    out.push({
      id: 'envelope-without-attached',
      rect: { x0: Math.min(...house.map((r) => r.rect.x0)), y0: Math.min(...house.map((r) => r.rect.y0)), x1: Math.max(...house.map((r) => r.rect.x1)), y1: Math.max(...house.map((r) => r.rect.y1)) },
    })
  }
  return out
}

/**
 * 005L: a facade wall is a long one. A band at least this share of the longest band along its axis can be one of a
 * storey's outer walls; the strokes of a title block, a logo or a stair annotation cannot, and pairing them would
 * scale the plan by the size of a letter.
 */
const FACADE_WALL_SHARE = 0.25
/** How many of the outermost facade walls at each end of an axis are tried: an eave line, a terrace edge or a roof outline may lie outside the wall itself. */
const OUTER_WALLS_PER_END = 4
/** Two walls closer than this many wall thicknesses are not a span a storey's scale can be read from. */
const MIN_WALL_PAIR_SPAN_WALLS = 4
/** The most two plans of one building are drawn apart in scale: further is a pairing of unrelated walls. */
const MAX_WALL_PAIR_SCALE = 3
/** A placement both drawings state stands unless the best fit shares more than this many times as much wall (005L). */
const STATED_HOLDS_SHARE = 0.5
/** How many offsets along each axis a placement at the plan below's own scale tries: the ones landing the most wall. */
const SAME_SCALE_OFFSETS_PER_AXIS = 6
/**
 * How far the scale one pair of walls fixes along x may differ from the one a pair fixes along z and still be one
 * drawing's scale: a wall's axis is read to a pixel or two across a span of hundreds.
 */
const WALL_PAIR_SCALE_AGREEMENT = 0.02

/**
 * How much of `other`'s wall, along one axis, lands on `base`'s wall under `px · scale + offset` (005L): the length of
 * wall the two plans share once placed, in `base`'s pixels.
 *
 * Wall on wall, not axis on axis: a band counts for the stretch of it that lies ON the nearest base band within
 * `tolerance` of its mapped axis, never for lying anywhere on that band's line. And once: a stretch of base wall is
 * landed on at most once, however many of this plan's walls are mapped onto it. Matching axes alone, or counting a
 * base wall again for every wall squeezed onto it, lets a plan shrunk onto the busiest strip of the plan below agree
 * with walls it never touches.
 *
 * The stretch counted is what lies on the base band itself, never past its ends: the tolerance decides which band a
 * wall is on, not how long that band is. Counted out to the band's ends plus the tolerance, a plan stretched past the
 * walls below gains up to two tolerances per wall it overruns, and a stretch can outscore the placement on which both
 * plans' walls coincide (council follow-up, the ground plan of a house measured from its upper storey).
 */
function matchedLength(other: readonly Band[], base: readonly Band[], scale: number, offsetAcross: number, offsetAlong: number, tolerance: number): number {
  const landed = new Map<number, Array<[number, number]>>()
  for (const band of other) {
    const at = band.axisPx * scale + offsetAcross
    const vertical = band.axis === 'VERTICAL'
    const s0 = (vertical ? band.bounds.y0 : band.bounds.x0) * scale + offsetAlong
    const s1 = (vertical ? band.bounds.y1 : band.bounds.x1) * scale + offsetAlong
    if (s1 <= s0) continue
    let nearest = Infinity
    let on: Array<{ index: number; lo: number; hi: number }> = []
    base.forEach((b, index) => {
      const d = Math.abs(b.axisPx - at)
      if (d > tolerance) return
      if (Math.min(s1, (vertical ? b.bounds.y1 : b.bounds.x1) + tolerance) <= Math.max(s0, (vertical ? b.bounds.y0 : b.bounds.x0) - tolerance)) return
      const lo = Math.max(s0, vertical ? b.bounds.y0 : b.bounds.x0)
      const hi = Math.min(s1, vertical ? b.bounds.y1 : b.bounds.x1)
      // collinear pieces of one wall are equally near; a parallel wall further off is not this one
      if (d < nearest - 0.5) {
        nearest = d
        on = [{ index, lo, hi }]
      } else if (d <= nearest + 0.5) on.push({ index, lo, hi })
    })
    for (const o of on) if (o.hi > o.lo) landed.set(o.index, [...(landed.get(o.index) ?? []), [o.lo, o.hi]])
  }
  let covered = 0
  for (const pieces of landed.values()) {
    pieces.sort((a, b) => a[0] - b[0] || a[1] - b[1])
    let [lo, hi] = pieces[0]
    for (const [a, b] of pieces.slice(1)) {
      if (a > hi) {
        covered += hi - lo
        lo = a
        hi = b
      } else hi = Math.max(hi, b)
    }
    covered += hi - lo
  }
  return covered
}

/**
 * The positions of a plan's facade walls along one axis: its facade-length bands, the few outermost at each end, a
 * wall apart — and the lines its own decomposition already took for its outer walls (`extra`: the envelope's sides
 * and the largest walled region's), because a facade drawn mostly in glass is a row of short stubs and no band of it
 * is long.
 */
export function outerWallAxes(bands: readonly Band[], wallPx: number, extra: readonly number[] = []): { lows: number[]; highs: number[] } {
  if (bands.length === 0 && extra.length === 0) return { lows: [], highs: [] }
  const longest = Math.max(0, ...bands.map((b) => b.length))
  const positions = bands
    .filter((b) => b.length >= longest * FACADE_WALL_SHARE)
    .map((b) => b.axisPx)
    .sort((a, b) => a - b)
  const distinct: number[] = []
  for (const p of positions) if (distinct.length === 0 || p - distinct[distinct.length - 1] > wallPx) distinct.push(p)
  const lows = distinct.slice(0, OUTER_WALLS_PER_END)
  const highs = distinct.slice(-OUTER_WALLS_PER_END)
  // a line of the decomposition joins the end it lies nearer, unless a band already stands within a wall of it
  const mid = distinct.length > 0 ? (distinct[0] + distinct[distinct.length - 1]) / 2 : extra.reduce((a, b) => a + b, 0) / Math.max(1, extra.length)
  for (const e of [...extra].sort((a, b) => a - b)) {
    const list = e <= mid ? lows : highs
    if (!list.some((p) => Math.abs(p - e) <= wallPx)) list.push(e)
  }
  return { lows: lows.sort((a, b) => a - b), highs: highs.sort((a, b) => a - b) }
}

/** The length of `other`'s bands whose axis lands within `tolerance` of a base band's axis: a cheap first sort of offsets, never a score. */
function axisMatch(other: readonly Band[], base: readonly Band[], scale: number, offset: number, tolerance: number): number {
  let matched = 0
  for (const band of other) if (base.some((b) => Math.abs(b.axisPx - (band.axisPx * scale + offset)) <= tolerance)) matched += band.length
  return matched
}

/** A plan's largest walled region, by its rectangle's area. */
const largestBuilt = (plan: PlanReading): PlanRegion | undefined =>
  [...plan.decomposition.regions.filter((r) => r.classification === 'BUILT')].sort((a, b) => width(b.rect) * height(b.rect) - width(a.rect) * height(a.rect) || a.id.localeCompare(b.id))[0]

/**
 * Align one plan's walls onto another's, choosing among a bounded set of
 * targets and scoring each by how much wall lands on wall.
 *
 * Deliberately a discrete search over a handful of named hypotheses rather
 * than a continuous fit, because the question is discrete: an upper storey
 * sits over THIS body or over THAT one, and a least-squares fit asked to
 * decide between them will happily return the average of the two, which is a
 * building that exists nowhere.
 */
export function alignPlans(base: PlanReading, other: PlanReading, options: { maxAnisotropy?: number; coverageWeight?: number; statedBonus?: number; useStated?: boolean; wallPairs?: boolean } = {}): PlanAlignmentReading {
  const maxAnisotropy = options.maxAnisotropy ?? 1.15
  const coverageWeight = options.coverageWeight ?? 0.15
  const statedBonus = options.statedBonus ?? 0.03
  const source = other.decomposition.envelope?.rect ?? other.extent
  const envelope = base.decomposition.envelope?.rect ?? base.extent
  const considered: PlanAlignment[] = []
  if (width(source) <= 0 || height(source) <= 0) return { best: undefined, considered }

  // Only the bands inside each plan's own frame: a sheet carries a logo and a
  // title block drawn as heavily as a wall, and matching one plan's logo onto
  // another's is a correspondence with nothing behind it.
  const within = (b: Band, rect: PixelRect): boolean =>
    b.axis === 'VERTICAL' ? b.axisPx >= rect.x0 && b.axisPx <= rect.x1 : b.axisPx >= rect.y0 && b.axisPx <= rect.y1
  const longEnough = (b: Band, wall: number): boolean => b.length >= wall * 2.5
  const baseAxes = {
    VERTICAL: base.bands.filter((b) => b.axis === 'VERTICAL' && longEnough(b, base.wallPx) && within(b, base.extent)),
    HORIZONTAL: base.bands.filter((b) => b.axis === 'HORIZONTAL' && longEnough(b, base.wallPx) && within(b, base.extent)),
  }
  const otherAxes = {
    VERTICAL: other.bands.filter((b) => b.axis === 'VERTICAL' && longEnough(b, other.wallPx) && within(b, other.extent)),
    HORIZONTAL: other.bands.filter((b) => b.axis === 'HORIZONTAL' && longEnough(b, other.wallPx) && within(b, other.extent)),
  }
  const totalLength = [...otherAxes.VERTICAL, ...otherAxes.HORIZONTAL].reduce((a, b) => a + b.length, 0)
  if (totalLength === 0) return { best: undefined, considered }
  const tolerance = Math.max(3, base.wallPx / 2)
  // 005L: the walls a placement is judged by. A plan's long walls are its structure; its short bands are as likely
  // the ticks of a rafter line, the strokes of a logo, a hatched step or a heavy piece of furniture, and they are in
  // both plans in different places. Judged on everything, a placement is rewarded or penalised for that ink as much
  // as for the walls — and the more of a plan is noise, the more the judgement leans on how far it is scaled.
  const major = (bands: readonly Band[]): Band[] => {
    const longest = Math.max(0, ...bands.map((b) => b.length))
    return bands.filter((b) => b.length >= longest * FACADE_WALL_SHARE)
  }
  const baseMajor = { VERTICAL: major(baseAxes.VERTICAL), HORIZONTAL: major(baseAxes.HORIZONTAL) }
  const otherMajor = { VERTICAL: major(otherAxes.VERTICAL), HORIZONTAL: major(otherAxes.HORIZONTAL) }
  const baseMajorLength = [...baseMajor.VERTICAL, ...baseMajor.HORIZONTAL].reduce((a, b) => a + b.length, 0)
  const otherMajorLength = [...otherMajor.VERTICAL, ...otherMajor.HORIZONTAL].reduce((a, b) => a + b.length, 0)

  // The scales worth trying, and nothing between them. Each one is a
  // STATEMENT about the two drawings rather than a parameter to be tuned:
  // either the two plans state their own scales, in which case the ratio of
  // those is the scale and there is nothing to search, or one plan states
  // none and the only way in is to assume it covers some part of the plan
  // below exactly.
  const stated =
    options.useStated !== false && base.registration && other.registration
      ? {
          k: (other.registration.metresPerPixelX / base.registration.metresPerPixelX + other.registration.metresPerPixelY / base.registration.metresPerPixelY) / 2,
          anisotropy:
            Math.max(other.registration.metresPerPixelX / base.registration.metresPerPixelX, other.registration.metresPerPixelY / base.registration.metresPerPixelY) /
            Math.max(1e-9, Math.min(other.registration.metresPerPixelX / base.registration.metresPerPixelX, other.registration.metresPerPixelY / base.registration.metresPerPixelY)),
        }
      : undefined

  /** One placement of this plan on the base plan, weighed: how much wall lands on wall, and how much of the building below it covers. */
  const candidate = (scale: number, offsetX: number, offsetY: number, target: { id: string; rect: PixelRect }, isStated: boolean, how: string, basis: PlanAlignment['basis'], claimed: PixelRect = source): PlanAlignment => {
    const shared = matchedLength(otherAxes.VERTICAL, baseAxes.VERTICAL, scale, offsetX, offsetY, tolerance) + matchedLength(otherAxes.HORIZONTAL, baseAxes.HORIZONTAL, scale, offsetY, offsetX, tolerance)
    const agreement = round6(Math.min(1, shared / Math.max(1e-9, scale) / totalLength))
    // Wall on wall, from both sides (005L): the long wall the two plans share once this one is placed, against the long
    // wall both of them draw — 2·shared / (this plan's, placed, + the plan below's), all in the plan below's pixels.
    // Neither side alone can choose a scale. As a share of this plan's wall it rises as the plan shrinks, until a plan
    // squeezed into the densest strip below lands all of its little wall on wall; as a share of the plan below's it
    // rises as the plan is stretched across walls it does not draw. Over both, a placement gains only by sharing wall.
    const sharedMajor = matchedLength(otherMajor.VERTICAL, baseMajor.VERTICAL, scale, offsetX, offsetY, tolerance) + matchedLength(otherMajor.HORIZONTAL, baseMajor.HORIZONTAL, scale, offsetY, offsetX, tolerance)
    const shares = round6((2 * sharedMajor) / Math.max(1e-9, scale * otherMajorLength + baseMajorLength))
    // §20's simple-explanation prior, as a small thumb on the scale and
    // not more: an upper storey usually covers most of the storey below,
    // so where two targets explain the walls equally well the larger is
    // the likelier reading. It must never outweigh the walls themselves.
    // The rectangle this placement claims for the storey: the plan's envelope for a fitted placement, the four walls
    // it pairs for a placement by the walls (005L) — not the envelope, which on a sheet with a mark beside the plan is
    // the plan and the mark together.
    const placed: PixelRect = { x0: claimed.x0 * scale + offsetX, y0: claimed.y0 * scale + offsetY, x1: claimed.x1 * scale + offsetX, y1: claimed.y1 * scale + offsetY }
    // Covering all of the storey below is the likeliest reading; covering
    // TWICE it is not a simpler explanation but a wrong one, so the prior
    // has to fall away past a full covering rather than keep climbing.
    const ratio = (width(placed) * height(placed)) / Math.max(1, width(envelope) * height(envelope))
    const coverage = round6(ratio <= 1 ? Math.max(0, ratio) : Math.max(0, 2 - ratio))
    // Where the storey sits is stated by its own chains or guessed from
    // how storeys usually stack, and the two must not be weighed as if
    // they were the same kind of thing. The bonus is small enough that
    // any real difference in how the walls line up still decides.
    return {
      scale: round6(scale),
      offsetX: round6(offsetX),
      offsetY: round6(offsetY),
      targetId: target.id,
      targetRect: target.rect,
      placedRect: { x0: round6(placed.x0), y0: round6(placed.y0), x1: round6(placed.x1), y1: round6(placed.y1) },
      agreement,
      shares,
      stated: isStated,
      basis,
      score: round6(shares + coverageWeight * coverage + (isStated ? statedBonus : 0)),
      why: `${Math.round(agreement * 100)}% of this plan's wall lands on wall and the two plans share ${Math.round(shares * 100)}% of their long walls ${how}, covering ${Math.round(coverage * 100)}% of the building below`,
    }
  }

  for (const target of alignmentTargets(base)) {
    const sx = width(target.rect) / width(source)
    const sy = height(target.rect) / height(source)
    const fitted = Math.max(sx, sy) / Math.max(1e-9, Math.min(sx, sy))
    const scales: Array<{ k: number; why: string; stated: boolean }> = []
    if (stated && stated.anisotropy <= maxAnisotropy) scales.push({ k: stated.k, why: 'the scale both plans print on their own chains', stated: true })
    if (Number.isFinite(fitted) && fitted <= maxAnisotropy) scales.push({ k: (sx + sy) / 2, why: `the scale that makes this plan the size of ${target.id}`, stated: false })
    for (const { k: scale, why: scaleWhy, stated: scaleStated } of scales) {
      if (!Number.isFinite(scale) || scale <= 0) continue
      // An upper storey does not have to be concentric with the one below. It
      // steps back from one wall and stays flush with the other, so the
      // offsets worth trying are the ones that put a face of this plan on a
      // face of the target — plus the centre, for the case where it is inset
      // all round. Nine of them, discrete, each one a claim about which walls
      // continue up.
      const sc = centre(source)
      const tc = centre(target.rect)
      const offsetsX = [
        { v: target.rect.x0 - source.x0 * scale, stated: false, why: 'flush at its min x face' },
        { v: target.rect.x1 - source.x1 * scale, stated: false, why: 'flush at its max x face' },
        { v: tc.x - sc.x * scale, stated: false, why: 'centred across x' },
      ]
      const offsetsY = [
        { v: target.rect.y0 - source.y0 * scale, stated: false, why: 'flush at its min z face' },
        { v: target.rect.y1 - source.y1 * scale, stated: false, why: 'flush at its max z face' },
        { v: tc.y - sc.y * scale, stated: false, why: 'centred across z' },
      ]
      // And where the two plans' OWN CHAINS put this storey. A plan that
      // prints the whole building's depth and then breaks it where its own
      // walls start has said, in its own numbers, how far in it sits — and
      // that is the one candidate here which is a reading of the drawings
      // rather than an assumption about how storeys usually stack.
      if (base.registration && other.registration) {
        const px = (v: number, axis: 'x' | 'y'): number => {
          const mpp = axis === 'x' ? other.registration!.metresPerPixelX : other.registration!.metresPerPixelY
          const baseMpp = axis === 'x' ? base.registration!.metresPerPixelX : base.registration!.metresPerPixelY
          const origin = axis === 'x' ? other.registration!.originPx.x : other.registration!.originPx.y
          const baseOrigin = axis === 'x' ? base.registration!.originPx.x : base.registration!.originPx.y
          return baseOrigin + ((v - origin) * mpp) / baseMpp
        }
        // 005L: two chains' zeros are one line of the building only when both chains measure the whole building
        // along that axis. A plan that dimensions only its own walls starts its chain at its own face, and taking
        // that for the face below is the assumption that the storey is flush there, not a reading of where it is.
        const whole = (axis: 'x' | 'y'): boolean => {
          const span = (p: PlanReading): number => (axis === 'x' ? width(p.extent) * p.registration!.metresPerPixelX : height(p.extent) * p.registration!.metresPerPixelY)
          const wallM = base.wallPx * (axis === 'x' ? base.registration!.metresPerPixelX : base.registration!.metresPerPixelY)
          return Math.abs(span(other) - span(base)) <= Math.max(wallM, 0.01 * span(base))
        }
        if (whole('x')) offsetsX.push({ v: px(source.x0, 'x') - source.x0 * scale, stated: true, why: 'where its own chains put it along x' })
        if (whole('y')) offsetsY.push({ v: px(source.y0, 'y') - source.y0 * scale, stated: true, why: 'where its own chains put it along z' })
      }
      for (const ox of offsetsX) {
        for (const oy of offsetsY) {
          // 005L: a statement is the scale AND both offsets from the plans' own chains; chain offsets at a fitted scale state nothing
          const isStated = scaleStated && ox.stated && oy.stated
          considered.push(candidate(scale, ox.v, oy.v, target, isStated, `at ${scaleWhy} (${scale.toFixed(3)}), ${ox.why} and ${oy.why} of ${target.id}`, isStated ? 'STATED' : scaleStated ? 'PRINTED_SCALE' : 'FITTED'))
        }
      }
    }
  }

  // 005L: the walls themselves. A plan that prints no chain of its own has no scale of its own, and the rectangle
  // fitted above is then the one thing the alignment rests on — and on a sheet whose plan shares the paper with a
  // roof outline, an eave line or a publisher's mark, that rectangle is the plan and the mark together, and no target
  // is its shape. So the plan's facade-length walls are matched to the plan below's directly: a pair of them along x
  // and a pair along z that continue up fix a scale on each axis, and where the two scales agree — one drawing is
  // scaled uniformly — the four walls fix the placement. Each hypothesis is named by the walls it pairs and weighed
  // exactly as the fitted ones are. One axis alone is no hypothesis: some pair of walls along one axis lines up with
  // some pair below at almost any scale, and the walls across it then decide nothing.
  // the lines each plan's decomposition took for its outer walls: its envelope's sides, its largest walled region's
  const linesOf = (plan: PlanReading, axis: 'VERTICAL' | 'HORIZONTAL'): number[] => {
    const rects = [plan.decomposition.envelope?.rect, largestBuilt(plan)?.rect].filter((r): r is PixelRect => r !== undefined)
    return rects.flatMap((r) => (axis === 'VERTICAL' ? [r.x0, r.x1] : [r.y0, r.y1]))
  }
  const frameOf = (axis: 'VERTICAL' | 'HORIZONTAL'): [number, number] => {
    const o = outerWallAxes(otherAxes[axis], other.wallPx, linesOf(other, axis))
    const all = [...o.lows, ...o.highs]
    return all.length > 0 ? [Math.min(...all), Math.max(...all)] : axis === 'VERTICAL' ? [source.x0, source.x1] : [source.y0, source.y1]
  }
  const otherFrame: PixelRect = { x0: frameOf('VERTICAL')[0], x1: frameOf('VERTICAL')[1], y0: frameOf('HORIZONTAL')[0], y1: frameOf('HORIZONTAL')[1] }
  if (options.wallPairs !== false) {
    const targetWalls = { id: 'walls', rect: envelope }
    const spans = (axis: 'VERTICAL' | 'HORIZONTAL'): Array<{ k: number; offset: number; from: number; to: number; why: string }> => {
      const b = outerWallAxes(baseAxes[axis], base.wallPx, linesOf(base, axis))
      const o = outerWallAxes(otherAxes[axis], other.wallPx, linesOf(other, axis))
      const out: Array<{ k: number; offset: number; from: number; to: number; why: string }> = []
      for (const bl of b.lows) for (const bh of b.highs) {
        if (bh - bl < MIN_WALL_PAIR_SPAN_WALLS * base.wallPx) continue
        for (const ol of o.lows) for (const oh of o.highs) {
          if (oh - ol < MIN_WALL_PAIR_SPAN_WALLS * other.wallPx) continue
          const k = (bh - bl) / (oh - ol)
          if (!(k >= 1 / MAX_WALL_PAIR_SCALE && k <= MAX_WALL_PAIR_SCALE)) continue
          out.push({ k, offset: bl - ol * k, from: ol, to: oh, why: `${Math.round(ol)}–${Math.round(oh)} px onto ${Math.round(bl)}–${Math.round(bh)} px` })
        }
      }
      return out
    }
    // And at the plan below's own scale (005L): sheets of one project are routinely exported at one scale, and a
    // plan that prints no scale of its own may simply be drawn at the one below's. A hypothesis like the others, never
    // a default: its offsets are the ones that put one of its outer walls on one of the plan below's on each axis, the
    // few that land the most wall on wall, and it is kept only if the walls agree.
    const sameScale = (axis: 'VERTICAL' | 'HORIZONTAL'): Array<{ offset: number; why: string }> => {
      const b = outerWallAxes(baseAxes[axis], base.wallPx, linesOf(base, axis))
      const o = outerWallAxes(otherAxes[axis], other.wallPx, linesOf(other, axis))
      const scored: Array<{ offset: number; matched: number; why: string }> = []
      for (const bp of [...new Set([...b.lows, ...b.highs])])
        for (const op of [...new Set([...o.lows, ...o.highs])]) {
          const offset = bp - op
          if (scored.some((x) => Math.abs(x.offset - offset) <= tolerance / 2)) continue
          scored.push({ offset, matched: axisMatch(otherAxes[axis], baseAxes[axis], 1, offset, tolerance), why: `${Math.round(op)} px onto ${Math.round(bp)} px` })
        }
      return scored.sort((p, q) => q.matched - p.matched || p.offset - q.offset).slice(0, SAME_SCALE_OFFSETS_PER_AXIS)
    }
    for (const x of sameScale('VERTICAL'))
      for (const z of sameScale('HORIZONTAL')) considered.push(candidate(1, x.offset, z.offset, targetWalls, false, `at the plan below's own scale (1.000), with one of its outer walls on one below along x (${x.why}) and along z (${z.why})`, 'SAME_PIXEL_SCALE', otherFrame))
    const alongX = spans('VERTICAL')
    const alongZ = spans('HORIZONTAL')
    const seen = new Set<string>()
    for (const x of alongX) {
      for (const z of alongZ) {
        if (Math.max(x.k, z.k) / Math.min(x.k, z.k) > 1 + WALL_PAIR_SCALE_AGREEMENT) continue
        const scale = (x.k + z.k) / 2
        // the four walls, each kept where it was paired: the common scale moves each pair's far wall by its share of the disagreement
        const key = `${scale.toFixed(3)}:${Math.round(x.offset / tolerance)}:${Math.round(z.offset / tolerance)}`
        if (seen.has(key)) continue
        seen.add(key)
        considered.push(candidate(scale, x.offset, z.offset, targetWalls, false, `with two of its facade walls along x on two below (${x.why}) and two along z on two below (${z.why}), at the scale they agree on (${scale.toFixed(3)})`, 'WALL_PAIRS', { x0: x.from, y0: z.from, x1: x.to, y1: z.to }))
      }
    }
  }
  // A total order on what a placement IS, never on the order it was found in (005L): two placements that tie on score
  // are ordered by their own numbers, so enumerating targets, walls or offsets differently cannot change which leads.
  considered.sort((a, b) => b.score - a.score || a.targetId.localeCompare(b.targetId) || a.scale - b.scale || a.offsetX - b.offsetX || a.offsetY - b.offsetY || Number(b.stated) - Number(a.stated) || a.why.localeCompare(b.why))
  // Two candidates that put the plan in the same place are one candidate,
  // however differently they were arrived at: a square plan is flush with
  // both its side walls and centred between them at once, and reporting that
  // as three readings of the building would turn agreement into ambiguity.
  const seen = new Set<string>()
  const distinct = considered.filter((c) => {
    const key = `${c.scale.toFixed(3)}:${Math.round(c.offsetX / tolerance)}:${Math.round(c.offsetY / tolerance)}`
    if (seen.has(key)) return false
    seen.add(key)
    return true
  })
  // 005L: where both drawings state the placement — each plan's own chains fix its scale, and where it starts on both
  // axes — that is a reading, and the walls do not overrule it by fitting better somewhere else: an upper storey set
  // back from the rear wall has a rear wall of its own that lands on nothing below, and the placement that slides it
  // onto the rear wall below fits the walls better and is wrong. What can refute a statement is a misread scale, and
  // a misread scale shows twice: the placement shares far less wall than the best fit (under half), AND it puts the
  // plan's walled body where the building below is not. A storey set in from every wall shares no wall at all and
  // still stands wholly over the building, and there the statement stands.
  const stated0 = distinct.find((c) => c.stated)
  const body = largestBuilt(other)?.rect
  // N8-02A: this plan's outline — the frame of its outer facade walls, the ones a placement by the walls pairs — placed,
  // on all four sides within a wall of a body below
  const outline = otherFrame
  const bodiesBelow = alignmentTargets(base).map((t) => t.rect)
  const band = Math.max(tolerance, base.wallPx)
  const outlineOn = (c: PlanAlignment): boolean =>
    bodiesBelow.some((t) => Math.abs(outline.x0 * c.scale + c.offsetX - t.x0) <= band && Math.abs(outline.x1 * c.scale + c.offsetX - t.x1) <= band && Math.abs(outline.y0 * c.scale + c.offsetY - t.y0) <= band && Math.abs(outline.y1 * c.scale + c.offsetY - t.y1) <= band)
  const insideBelow = (c: PlanAlignment): boolean =>
    body !== undefined && body.x0 * c.scale + c.offsetX >= envelope.x0 - tolerance && body.x1 * c.scale + c.offsetX <= envelope.x1 + tolerance && body.y0 * c.scale + c.offsetY >= envelope.y0 - tolerance && body.y1 * c.scale + c.offsetY <= envelope.y1 + tolerance
  // How finely the walls can tell two placements apart (005L council A5L-7): a wall's ends are read to a pixel, so a
  // pixel at each end of every long wall of this plan moves what it shares by that much, and a pixel on two sides of
  // the rectangle a placement claims moves its coverage. Two placements nearer than this are not decided by the walls.
  const resolutionOf = (c: PlanAlignment): number =>
    round6((2 * (otherMajor.VERTICAL.length + otherMajor.HORIZONTAL.length)) / Math.max(1e-9, c.scale * otherMajorLength + baseMajorLength) + coverageWeight * (1 / Math.max(1, width(envelope)) + 1 / Math.max(1, height(envelope))))
  if (stated0 && distinct[0] !== stated0 && (stated0.shares >= STATED_HOLDS_SHARE * distinct[0].shares || insideBelow(stated0))) {
    return { best: stated0, considered: [stated0, ...distinct.filter((c) => c !== stated0)], resolution: resolutionOf(stated0), held: { by: 'STATEMENT', over: distinct[0] } }
  }
  // N8-02A: a placement that lays this plan's whole outline on the outer faces of one body below, on all four sides,
  // is a reading of the walls that matter — the storey stands exactly on that body. A fit that lands more wall by
  // shrinking or stretching the plan onto inner walls is the wrong reading the walls favour, and refutes the outline
  // only as it would refute a statement: by sharing at least twice the wall.
  const outlined = (r: PlanAlignmentReading): PlanAlignmentReading => {
    const best = r.best
    if (!best || r.held || outlineOn(best)) return r
    const o0 = distinct.find(outlineOn)
    if (!o0 || o0.shares < STATED_HOLDS_SHARE * best.shares) return r
    return { ...r, best: o0, considered: [o0, ...r.considered.filter((c) => c !== o0)], resolution: resolutionOf(o0), outline: { over: best, coincident: distinct.filter(outlineOn) } }
  }
  // 005L (council A5L-1): the scale both plans print, where their offsets are not stated (a plan whose chains measure
  // only its own walls says how large it is, not where it stands). A placement at another scale is the claim that a
  // printed scale is misread, and the walls must show it. They do when the best placement at the printed scale shares
  // under half the wall the best fit shares, OR puts the plan's walled body where the building below is not: an upper
  // plan read 1.4× too coarse is a storey larger than the house. Where neither holds, the printed scale stands: the fit
  // that stretches an inset storey until its outer walls land on the outer walls below is the wrong reading, and it is
  // the one that shares the most wall.
  const atPrinted = stated && stated.anisotropy <= maxAnisotropy ? distinct.filter((c) => Math.abs(c.scale / stated.k - 1) <= WALL_PAIR_SCALE_AGREEMENT) : []
  const printed0 = atPrinted[0]
  if (stated && printed0 && distinct[0] !== printed0 && Math.abs(distinct[0].scale / stated.k - 1) > WALL_PAIR_SCALE_AGREEMENT) {
    const shareHolds = printed0.shares >= STATED_HOLDS_SHARE * distinct[0].shares
    const inside = insideBelow(printed0)
    const printedScale = { k: round6(stated.k), placement: printed0, sharesAgainstFit: round6(printed0.shares / Math.max(1e-9, distinct[0].shares)), bodyInsideBelow: inside }
    if (shareHolds && inside) {
      return { best: printed0, considered: [printed0, ...distinct.filter((c) => c !== printed0)], resolution: resolutionOf(printed0), held: { by: 'PRINTED_SCALE', over: distinct[0] }, printedScale: { ...printedScale, outcome: 'HELD' } }
    }
    return outlined({ best: distinct[0], considered: distinct, resolution: resolutionOf(distinct[0]), printedScale: { ...printedScale, outcome: 'REFUTED' } })
  }
  return outlined({ best: distinct[0], considered: distinct, resolution: distinct[0] ? resolutionOf(distinct[0]) : 0 })
}

/** What `alignPlans` found beside its ranking: how finely the walls tell placements apart, and what a held reading was held against (005L). */
export type PlanAlignmentReading = {
  best: PlanAlignment | undefined
  considered: PlanAlignment[]
  resolution?: number
  /** A placement the drawings state (both offsets and the scale, or the printed scale alone) chosen over a better fit. */
  held?: { by: 'STATEMENT' | 'PRINTED_SCALE'; over: PlanAlignment }
  /** Where both plans print a scale and the best fit is at another: whether the printed scale stood, and on what. */
  printedScale?: { k: number; placement: PlanAlignment; sharesAgainstFit: number; bodyInsideBelow: boolean; outcome: 'HELD' | 'REFUTED' }
  /** N8-02A: a placement laying the plan's whole outline on a body below, chosen over a fit that shares more wall elsewhere. */
  outline?: { over: PlanAlignment; coincident: PlanAlignment[] }
}

// ---------------------------------------------------------------------------
// 3. the layout
// ---------------------------------------------------------------------------

/** Rank the storeys the plans show, lowest first, keeping the ground floor at zero. */
function storeyIndices(plans: readonly PlanReading[]): Map<string, number> {
  const present = [...new Set(plans.map((p) => p.storey))].sort((a, b) => STOREY_RANK[a] - STOREY_RANK[b])
  const hasGround = present.includes('GROUND')
  const out = new Map<string, number>()
  // `-0` is a real value in JavaScript and it is not the storey index zero.
  let running = hasGround && present.indexOf('GROUND') > 0 ? -present.indexOf('GROUND') : 0
  for (const storey of present) {
    out.set(storey, running)
    running += 1
  }
  return out
}

const overlap1d = (a0: number, a1: number, b0: number, b1: number): number => Math.max(0, Math.min(a1, b1) - Math.max(a0, b0))

/** How much two pixel rectangles are the same rectangle: intersection over union, 0..1. */
const rectIoU = (a: PixelRect, b: PixelRect): number => {
  const w = Math.max(0, Math.min(a.x1, b.x1) - Math.max(a.x0, b.x0))
  const h = Math.max(0, Math.min(a.y1, b.y1) - Math.max(a.y0, b.y0))
  const inter = w * h
  const union = Math.max(0, a.x1 - a.x0) * Math.max(0, a.y1 - a.y0) + Math.max(0, b.x1 - b.x0) * Math.max(0, b.y1 - b.y0) - inter
  return union <= 0 ? 0 : inter / union
}

const rectOverlapArea = (a: PlanRing, b: PlanRing): number => {
  const ab = ringBoundsOf(a)
  const bb = ringBoundsOf(b)
  return overlap1d(ab.x0, ab.x1, bb.x0, bb.x1) * overlap1d(ab.z0, ab.z1, bb.z0, bb.z1)
}

const ringBoundsOf = (ring: PlanRing): { x0: number; z0: number; x1: number; z1: number } => {
  const xs = ring.points.map((p) => p.x)
  const zs = ring.points.map((p) => p.z)
  return { x0: Math.min(...xs), z0: Math.min(...zs), x1: Math.max(...xs), z1: Math.max(...zs) }
}

export type WorldFrame = {
  metresPerPixelX: number
  metresPerPixelY: number
  originPx: { x: number; y: number }
  /** Pixels to metres along each axis, through the chains where the chains state a span. */
  x?: (px: number) => number
  z?: (px: number) => number
  /** LINK-F1: the two ladders themselves, with every statement they weighed (pinned or rejected, and the residual). */
  ladders?: { x: AxisLadder; z: AxisLadder }
}

/**
 * Metres along one axis of a plan, taken from the CHAINS and not from the scale.
 *
 * A registration's metres-per-pixel is a fit over every anchor on the sheet,
 * so it carries the average of all their errors: a span the draughtsman wrote
 * 960 on comes back as 9.596 and every dimension downstream inherits the
 * rounding. But the grid lines the decomposition cut the plan on ARE the
 * chains' own tick marks, so where a chain states the span between two of
 * them, that statement is the answer, exactly, and the scale is needed only
 * between lines no chain measured.
 *
 * The result is a ladder: a metric value for every grid line, built by walking
 * along it and adding the chain's own centimetres wherever they are stated.
 */
/** LINK-F1: a tick and a grid line are each located to half a pixel, so one end of a stated span may miss by a pixel. */
export const LADDER_TICK_PX = 1
/** LINK-F1: a printed dimension is a whole centimetre: half a centimetre of rounding per printed number. */
export const LADDER_PRINT_ROUNDING_M = 0.005
/**
 * LINK-F1: one sheet, one scale — unless the sheet itself proves otherwise. The registration fits each pixel axis on its
 * own anchors, so an axis measured only by short spans states an "anisotropy" that is its pixel rounding: two 30 px
 * anchors locate a scale to ±7 %, and 1 % between the axes is no evidence that the sheet was stretched. The axes keep
 * their own scales only where they differ by more than both axes' uncertainty together — two tick localisations
 * (`LADDER_TICK_PX` each) over each axis's longest anchor; otherwise the sheet takes one scale, each axis weighted by
 * how well it is measured (an axis measured by nothing takes the other's).
 */
export function sheetScale(registration: Pick<CoordinateRegistration, 'metresPerPixelX' | 'metresPerPixelY' | 'anchors'>): { mppX: number; mppY: number; isotropic: boolean; why: string } {
  const longest = (axis: 'X' | 'Y'): number => Math.max(0, ...registration.anchors.filter((a) => a.axis === axis).map((a) => a.pixelSpan))
  const lx = longest('X')
  const ly = longest('Y')
  const x = registration.metresPerPixelX
  const y = registration.metresPerPixelY
  if (!(lx > 0) || !(ly > 0)) return { mppX: x, mppY: y, isotropic: x === y, why: 'one axis is measured; the registration already gives the sheet one scale' }
  const sx = (2 * LADDER_TICK_PX) / lx
  const sy = (2 * LADDER_TICK_PX) / ly
  const apart = Math.abs(x / y - 1)
  const allowed = Math.hypot(sx, sy)
  if (apart > allowed) return { mppX: x, mppY: y, isotropic: false, why: `the axes differ by ${(apart * 100).toFixed(2)} %, beyond the ${(allowed * 100).toFixed(2)} % their longest anchors (${lx} and ${ly} px) can locate: the sheet is scaled per axis` }
  const wx = 1 / (sx * sx)
  const wy = 1 / (sy * sy)
  const one = round6((x * wx + y * wy) / (wx + wy))
  return { mppX: one, mppY: one, isotropic: true, why: `the axes differ by ${(apart * 100).toFixed(2)} %, within the ${(allowed * 100).toFixed(2)} % their longest anchors (${lx} and ${ly} px) can locate: one scale, ${one} m/px` }
}

export type AxisSpan = {
  metres: number
  /** N7-FIX-04: the stating chain's ticks land within a pixel of both lines. */
  landed: boolean
  evidenceIds: string[]
  chainIds: string[]
  stated: boolean
  agreed: number
  why: string
  /** LINK-F1: how far the stating chain's ticks miss the two lines, in pixels (0 where nothing states the span). */
  offPx?: number
  /** LINK-F1: how many of the stating segments carry a printed number, and how many are DERIVED (the chain's scale times their pixels). */
  printed?: number
  derived?: number
}

/**
 * LINK-F1: one chain statement the ladder weighed, and what it did with it. A statement that pins its lines is an anchor
 * of the shared frame; one that would move a line by more than its own pixel uncertainty is a measurement in conflict
 * with the stronger anchors and is kept here, with its residual, instead of bending the frame.
 */
export type LadderAnchor = {
  fromPx: number
  toPx: number
  metres: number
  /** The stated metres minus what the frame already fixed predicts for the same two lines, in pixels of the frame. */
  residualPx: number
  /** What the statement may miss by and still pin: two tick localisations, its ticks' miss of the lines, the print's rounding. */
  allowedPx: number
  /** LINK-F1B: how far the statement's ticks miss the two lines, in pixels: a line pinned by it is that much less certain. */
  offPx: number
  disposition: 'PINNED' | 'REJECTED_RESIDUAL' | 'NOT_PRINTED'
  chainIds: string[]
  evidenceIds: string[]
}

export type AxisLadder = {
  at: (px: number) => number
  span: (fromPx: number, toPx: number) => AxisSpan
  /** LINK-F1: every statement the ladder weighed, pinned or rejected, with its residual. */
  anchors: LadderAnchor[]
  /**
   * LINK-F1B: the ladder as an invertible map (no snapping; `map(line) === at(line)`), present only when the metres rise
   * strictly along the lines — a ladder that does not is no map, and its sheet keeps the linear frame.
   */
  map?: (px: number) => number
  px?: (metres: number) => number
}

export function axisLadder(
  lines: readonly GridLine[],
  chains: readonly DimensionChain[],
  evidence: readonly MetricEvidence[],
  axis: 'X' | 'Y',
  mpp: number,
  originPx: number,
  tolerancePx: number,
  /**
   * v3.54.2 pilot: present when the sheet's scale was measured on something other than these chains (a registration on
   * the drawing's own overall dimensions, CONSULTANT_VALIDATED): the share of a span that scale may be off by.
   */
  independentScale?: { shareUncertainty: number },
): AxisLadder {
  const alongAxis = chains.filter((c) => (c.axis === 'HORIZONTAL') === (axis === 'X'))
  const byId = new Map(evidence.map((e) => [e.id, e]))
  // A segment's value is whatever the EVIDENCE it cites says, not whatever the
  // chain cached when it was solved. A reading corrected, doubted or removed
  // downstream has to reach the building, and a chain that answers from its
  // own memory is a chain that has stopped reading its sources.
  const valueOf = (segment: DimensionChain['segments'][number]): number | undefined => {
    if (segment.evidenceId !== undefined) {
      const cited = byId.get(segment.evidenceId)
      if (cited && (cited.unit === 'cm' || cited.unit === 'mm' || cited.unit === 'm')) {
        const cm = cited.unit === 'cm' ? cited.value : cited.unit === 'mm' ? cited.value / 10 : cited.value * 100
        return cm > 0 ? cm : undefined
      }
    }
    return segment.valueCm
  }

  /** Every chain that states the span between two pixel positions, with the centimetres it states. */
  // LINK-F1: a DERIVED segment prints nothing — its value is the chain's own scale times its pixels — so it carries the
  // span's pixels, not a statement about them (the registration does not take it as an anchor either).
  const isPrinted = (segment: DimensionChain['segments'][number]): boolean => {
    if (segment.origin === 'DERIVED') return false
    const cited = segment.evidenceId !== undefined ? byId.get(segment.evidenceId) : undefined
    return cited?.origin !== 'DERIVED'
  }
  type Statement = { cm: number; chainId: string; evidenceIds: string[]; offPx: number; overall: boolean; printed: number; derived: number }
  const statements = (fromPx: number, toPx: number): Statement[] => {
    const out: Statement[] = []
    for (const chain of alongAxis) {
      const segments = [...chain.segments].sort((a, b) => a.fromPx - b.fromPx)
      // N7-FIX-04: the tick NEAREST each end, not the first within tolerance: a 0.15 m set-back puts two ticks within
      // half a wall of one face, and the first of them stated the house 0.15 m short
      let first = -1
      for (let i = 0; i < segments.length; i += 1) if (Math.abs(segments[i].fromPx - fromPx) <= tolerancePx && (first < 0 || Math.abs(segments[i].fromPx - fromPx) < Math.abs(segments[first].fromPx - fromPx))) first = i
      if (first < 0) continue
      let total = 0
      let printed = 0
      let derived = 0
      const ids: string[] = []
      for (let i = first; i < segments.length; i += 1) {
        const value = valueOf(segments[i])
        if (value === undefined) break
        total += value
        if (isPrinted(segments[i])) printed += 1
        else derived += 1
        if (segments[i].evidenceId !== undefined) ids.push(segments[i].evidenceId as string)
        const next = segments[i + 1]
        const nearer = next !== undefined && Math.abs(next.fromPx - segments[i].toPx) <= tolerancePx && Math.abs(next.toPx - toPx) < Math.abs(segments[i].toPx - toPx) && valueOf(next) !== undefined
        if (Math.abs(segments[i].toPx - toPx) <= tolerancePx && !nearer) {
          const offPx = round6(Math.abs(segments[first].fromPx - fromPx) + Math.abs(segments[i].toPx - toPx))
          out.push({ cm: round6(total), chainId: chain.id, evidenceIds: ids, offPx, overall: segments.length === 1 && segments[0].origin === 'READ' && offPx < 1, printed, derived })
          break
        }
        if (segments[i].toPx > toPx + tolerancePx) break
        if (i + 1 < segments.length && Math.abs(segments[i + 1].fromPx - segments[i].toPx) > tolerancePx) break
      }
    }
    return out
  }

  const span = (fromPx: number, toPx: number): AxisSpan => {
    const said = statements(Math.min(fromPx, toPx), Math.max(fromPx, toPx))
    const pixels = round6(Math.abs(toPx - fromPx) * mpp)
    if (said.length === 0) {
      return { metres: pixels, landed: false, evidenceIds: [], chainIds: [], stated: false, agreed: 0, why: `${Math.round(Math.abs(toPx - fromPx))} px at the sheet's own scale of ${mpp} m/px; no chain measures this span` }
    }
    // N7-FIX-04: a chain of one printed number, read, whose ticks land ON the two lines (an overall dimension) states their
    // span before a sum of segments that ends off them — a detail chain whose 0.15 m end segment was never drawn, or
    // whose last tick is 1.5 px off the face and whose last segment the chain arithmetic filled in. Otherwise the count
    // of read segments decides, as before (a detail chain landing on a wall's inner face does not overrule the overall
    // dimension of the outer faces: that is the wall strip's question, 005Q).
    const best = [...said].sort((a, b) => Number(b.overall && !said.every((x) => x.overall)) - Number(a.overall && !said.every((x) => x.overall)) || b.evidenceIds.length - a.evidenceIds.length || a.chainId.localeCompare(b.chainId))[0]
    const agreed = said.filter((x) => Math.abs(x.cm - best.cm) <= 2).length
    return {
      metres: round6(best.cm / 100),
      landed: best.offPx < 1,
      offPx: best.offPx,
      printed: best.printed,
      derived: best.derived,
      evidenceIds: [...new Set(said.flatMap((x) => x.evidenceIds))].sort(),
      chainIds: said.map((x) => x.chainId).sort(),
      stated: true,
      agreed,
      why:
        agreed > 1
          ? `${agreed} dimension chains agree that this span is ${round6(best.cm)} cm`
          : `a dimension chain states this span as ${round6(best.cm)} cm${said.length > 1 ? `, against ${said.length - 1} that state it differently` : ''}`,
    }
  }

  // Positions along the axis, taken from the chains where the chains speak and
  // from the sheet's scale where they do not.
  //
  // Not accumulated line by line, which would throw away every statement that
  // spans more than one gap: a chain saying the building is 1185 cm across is
  // an exact statement about two lines eleven lines apart, and adding up the
  // eleven scaled gaps between them gets 1204.7 and loses it. So the stated
  // spans are applied LONGEST FIRST — the overall dimension pins the ends, the
  // dimensions inside it pin the breaks, and only the lines nothing measures
  // are left to the scale, interpolated between their fixed neighbours.
  //
  // LINK-F1: and each statement pins only what it can say. The bodies are placed through this ladder, while the v2
  // solver maps the same sheet's walls, gaps, openings, stairs and partitions through its linear scale: a statement that
  // bends the ladder puts the bodies off everything read inside them (0.10–0.17 m on the sealed houses, where a chain's
  // DERIVED fill-ins or a tick on the wrong line pinned it). A statement pins its lines when it agrees with
  // what the longer statements already fixed to within its own pixel uncertainty: a pixel at each end for locating a
  // tick and a grid line, the pixels its ticks miss the lines by (the statement is about its ticks: where they are not
  // on the lines, the lines it implies are that much less certain), and half a centimetre for each printed number. A
  // longer statement it contradicts by more is the stronger one; it is kept as a rejected anchor with its residual
  // (a conflict of measure — every line stays where the drawing has it). A span whose sum includes a DERIVED segment
  // (nothing printed; the chain's own scale times its pixels) is not a statement of that span and pins nothing.
  const metric: number[] = lines.map((l) => round6((l.px - lines[0]?.px) * mpp))
  const fixed = new Array<boolean>(lines.length).fill(false)
  const claims: Array<{ i: number; j: number; metres: number; length: number; landed: boolean; offPx: number; printed: number; derived: number; chainIds: string[]; evidenceIds: string[] }> = []
  for (let i = 0; i < lines.length; i += 1) {
    for (let j = i + 1; j < lines.length; j += 1) {
      const said = span(lines[i].px, lines[j].px)
      if (said.stated) claims.push({ i, j, metres: said.metres, length: lines[j].px - lines[i].px, landed: said.landed, offPx: said.offPx ?? 0, printed: said.printed ?? 0, derived: said.derived ?? 0, chainIds: said.chainIds, evidenceIds: said.evidenceIds })
    }
  }
  claims.sort((a, b) => b.length - a.length || a.i - b.i || a.j - b.j)
  /** Where the lines fixed so far put line k: itself, between its fixed neighbours, or beyond them at the sheet's scale. */
  const predicted = (k: number): number | undefined => {
    if (fixed[k]) return metric[k]
    let before = -1
    let after = -1
    for (let q = k - 1; q >= 0; q -= 1) if (fixed[q]) { before = q; break }
    for (let q = k + 1; q < lines.length; q += 1) if (fixed[q]) { after = q; break }
    if (before >= 0 && after >= 0) return metric[before] + ((lines[k].px - lines[before].px) / Math.max(1e-9, lines[after].px - lines[before].px)) * (metric[after] - metric[before])
    if (before >= 0) return metric[before] + (lines[k].px - lines[before].px) * mpp
    if (after >= 0) return metric[after] - (lines[after].px - lines[k].px) * mpp
    return undefined
  }
  const anchors: LadderAnchor[] = []
  for (const given of claims) {
    if (fixed[given.i] && fixed[given.j]) continue
    // N7-FIX-04: a statement whose ticks end a pixel or more off its lines (a detail chain whose last tick misses the
    // face, its last segment filled in by the chain arithmetic) does not place a line that a statement LANDING on it
    // places from a line already fixed: the landed one is applied in its stead
    let claim = given
    if (!given.landed && fixed[given.i] !== fixed[given.j]) {
      const k = fixed[given.i] ? given.j : given.i
      const instead = claims.find((c) => c.landed && ((c.i === k && fixed[c.j]) || (c.j === k && fixed[c.i])))
      if (instead) claim = instead
    }
    const allowedPx = round6(2 * LADDER_TICK_PX + claim.offPx + (LADDER_PRINT_ROUNDING_M * claim.printed) / mpp)
    const pi = predicted(claim.i)
    const pj = predicted(claim.j)
    const residualPx = pi !== undefined && pj !== undefined ? round6((claim.metres - (pj - pi)) / mpp) : round6(claim.metres / mpp - claim.length)
    const record = (disposition: LadderAnchor['disposition']): void => {
      anchors.push({ fromPx: lines[claim.i].px, toPx: lines[claim.j].px, metres: claim.metres, residualPx, allowedPx, offPx: round6(claim.offPx), disposition, chainIds: claim.chainIds, evidenceIds: claim.evidenceIds })
    }
    if (claim.derived > 0) { record('NOT_PRINTED'); continue }
    // The first (longest) statement sets the scale, as it always has: nothing is fixed yet for it to disagree with, and
    // the sheet's fitted scale is a fit over these same chains (a misread overall is the registration's outlier).
    if (pi !== undefined && pj !== undefined && Math.abs(residualPx) > allowedPx) { record('REJECTED_RESIDUAL'); continue }
    // v3.54.2 pilot: that holds only where the scale WAS fitted on these chains. A registration measured independently of
    // them fixes the scale before any of them speaks, so the first statement must agree with it as every later one must
    // agree with what is fixed — within its own pixel uncertainty and the registration's. A chain whose values were solved
    // at the page vote's scale the registration replaced then pins nothing, and the axis keeps the registration's scale.
    if ((pi === undefined || pj === undefined) && independentScale && Math.abs(residualPx) > allowedPx + claim.length * independentScale.shareUncertainty) { record('REJECTED_RESIDUAL'); continue }
    record('PINNED')
    if (!fixed[claim.i] && !fixed[claim.j]) {
      metric[claim.i] = round6(pi ?? metric[claim.i])
      fixed[claim.i] = true
      metric[claim.j] = round6(metric[claim.i] + claim.metres)
      fixed[claim.j] = true
    } else if (fixed[claim.i]) {
      metric[claim.j] = round6(metric[claim.i] + claim.metres)
      fixed[claim.j] = true
    } else {
      metric[claim.i] = round6(metric[claim.j] - claim.metres)
      fixed[claim.i] = true
    }
  }
  // Everything nothing measured: proportional to pixels between the nearest
  // fixed lines either side, and at the sheet's scale beyond the last of them.
  for (let i = 0; i < lines.length; i += 1) {
    if (fixed[i]) continue
    const p = predicted(i)
    if (p !== undefined) metric[i] = round6(p)
  }
  let zeroAt = 0
  for (let i = 0; i < lines.length; i += 1) if (Math.abs(lines[i].px - originPx) < Math.abs(lines[zeroAt].px - originPx)) zeroAt = i
  const offset = lines.length > 0 ? metric[zeroAt] - (lines[zeroAt].px - originPx) * mpp : 0
  for (let i = 0; i < metric.length; i += 1) metric[i] = round6(metric[i] - offset)

  const at = (px: number): number => {
    if (lines.length === 0) return round6((px - originPx) * mpp)
    for (let i = 0; i < lines.length; i += 1) if (Math.abs(lines[i].px - px) < 0.5) return metric[i]
    if (px < lines[0].px) return round6(metric[0] - (lines[0].px - px) * mpp)
    if (px > lines[lines.length - 1].px) return round6(metric[metric.length - 1] + (px - lines[lines.length - 1].px) * mpp)
    for (let i = 0; i + 1 < lines.length; i += 1) {
      if (px < lines[i].px || px > lines[i + 1].px) continue
      const t = (px - lines[i].px) / Math.max(1e-9, lines[i + 1].px - lines[i].px)
      return round6(metric[i] + t * (metric[i + 1] - metric[i]))
    }
    return round6((px - originPx) * mpp)
  }
  // LINK-F1B: the same ladder as a map one can go back through. `at` snaps a pixel within half a pixel of a grid line to
  // that line's metres (a region's integer edge is the line it was cut on); a map other objects are read through and
  // projected back onto the sheet must not have such steps. `map` is the plain interpolation — equal to `at` on every
  // line — and `px` its inverse: the metres rise strictly with the pixels (the anchor gate keeps every pinned gap within
  // a few pixels of the drawing), and beyond the outermost lines both run at the sheet's scale.
  const rising = lines.every((l, i) => i === 0 || (l.px > lines[i - 1].px && metric[i] > metric[i - 1]))
  const map = (px: number): number => {
    if (lines.length === 0) return round6((px - originPx) * mpp)
    if (px <= lines[0].px) return round6(metric[0] - (lines[0].px - px) * mpp)
    const last = lines.length - 1
    if (px >= lines[last].px) return round6(metric[last] + (px - lines[last].px) * mpp)
    let i = 0
    while (i + 1 < last && px > lines[i + 1].px) i += 1
    return round6(metric[i] + ((px - lines[i].px) / (lines[i + 1].px - lines[i].px)) * (metric[i + 1] - metric[i]))
  }
  const px = (m: number): number => {
    if (lines.length === 0) return round6(originPx + m / mpp)
    if (m <= metric[0]) return round6(lines[0].px - (metric[0] - m) / mpp)
    const last = lines.length - 1
    if (m >= metric[last]) return round6(lines[last].px + (m - metric[last]) / mpp)
    let i = 0
    while (i + 1 < last && m > metric[i + 1]) i += 1
    return round6(lines[i].px + ((m - metric[i]) / (metric[i + 1] - metric[i])) * (lines[i + 1].px - lines[i].px))
  }
  return { at, span, anchors, ...(rising ? { map, px } : {}) }
}

// ---------------------------------------------------------------------------
// 3b. the storey-support relation (005L)
// ---------------------------------------------------------------------------

/** How far behind the chosen placement a rival may score and still be weighed, and still make a near tie a conflict. */
const STOREY_RIVAL_WINDOW = 0.1
/** How many placements behind the chosen one are weighed for a rival: the walls have long since ranked the rest. */
const STOREY_RIVALS_WEIGHED = 24
/** A margin no larger than this is no margin: the scores are equal, and only the order they were found in would choose. */
const STOREY_TIE = 1e-6

/**
 * 005L (council A5L-8, D5L-5): a storey's walls are drawn at its plan's own wall thickness; a parapet round a roof
 * terrace, a balustrade or a partition is drawn at half of it or less. A wall at least this share of the plan's wall
 * thickness can enclose a storey.
 */
const STOREY_WALL_SHARE = 0.75

type UpperBody = { region: PlanRegion; rect: PixelRect; faces: Partial<PixelRect>; wallFraction: number; storeyWallFraction: number; reached: string[] }
type SupportPiece = { regionId: string; x0: number; z0: number; x1: number; z1: number }
type SupportOutcome = { regions: UpperRegionRecord[]; relations: StoreySupportRelation[]; supported: Map<string, SupportPiece[]> }

/**
 * The walled bodies of another storey's plan: a function of that plan alone.
 *
 * Each body is the decomposition's walled region, with two corrections the plan's own walls make (005L council):
 *  - how much of its perimeter is wall of a storey's thickness (`storeyWallFraction`), beside how much is wall at all:
 *    a terrace closed by a parapet is walled, and no storey;
 *  - a side the region's grid line stops short of, where both of the storey's outer walls along the other axis run on
 *    past it (`reached`): a storey's outline is where its outer walls end, not where a chain or a room's line inside
 *    them does — a gable drawn as glazing between piers leaves the region a metre short of the gable, and the eaves
 *    walls on both sides still run to it. A side shared with another body is the boundary between them, and stays.
 */
function upperBodiesOf(plan: PlanReading): UpperBody[] {
  const unit: WorldFrame = { metresPerPixelX: 1, metresPerPixelY: 1, originPx: { x: 0, y: 0 } }
  const bodies = planBodies(plan.decomposition)
  const longest = { VERTICAL: Math.max(0, ...plan.bands.filter((b) => b.axis === 'VERTICAL').map((b) => b.length)), HORIZONTAL: Math.max(0, ...plan.bands.filter((b) => b.axis === 'HORIZONTAL').map((b) => b.length)) }
  const facade = plan.bands.filter((b) => b.length >= FACADE_WALL_SHARE * longest[b.axis] && b.thickness >= STOREY_WALL_SHARE * plan.wallPx)
  const storeyWalls = plan.bands.filter((b) => b.thickness >= STOREY_WALL_SHARE * plan.wallPx)
  const alongOf = (b: Band): [number, number] => (b.axis === 'VERTICAL' ? [b.bounds.y0, b.bounds.y1] : [b.bounds.x0, b.bounds.x1])
  /** How much of [lo, hi] on the line `at` (of the given axis) the walls cover, in pixels. */
  const covered = (walls: readonly Band[], axis: Band['axis'], at: number, lo: number, hi: number): number => {
    const pieces = walls
      .filter((b) => b.axis === axis && Math.abs(b.axisPx - at) <= plan.wallPx)
      .map((b) => alongOf(b))
      .map(([a, z]): [number, number] => [Math.max(lo, a), Math.min(hi, z)])
      .filter(([a, z]) => z > a)
      .sort((p, q) => p[0] - q[0])
    let total = 0
    let cursor = lo
    for (const [a, z] of pieces) {
      if (z <= cursor) continue
      total += z - Math.max(a, cursor)
      cursor = z
    }
    return total
  }
  return bodies
    .map((region) => {
      const r = region.rect
      const w = r.x1 - r.x0
      const h = r.y1 - r.y0
      const perimeter = 2 * (w + h)
      const storeyWalled = covered(storeyWalls, 'VERTICAL', r.x0, r.y0, r.y1) + covered(storeyWalls, 'VERTICAL', r.x1, r.y0, r.y1) + covered(storeyWalls, 'HORIZONTAL', r.y0, r.x0, r.x1) + covered(storeyWalls, 'HORIZONTAL', r.y1, r.x0, r.x1)
      const sharedSide = (side: 'x0' | 'x1' | 'y0' | 'y1'): boolean =>
        bodies.some((other) => {
          if (other === region) return false
          const o = other.rect
          if (side === 'x0' || side === 'x1') return Math.abs((side === 'x0' ? o.x1 : o.x0) - (side === 'x0' ? r.x0 : r.x1)) <= plan.wallPx && overlap1d(r.y0, r.y1, o.y0, o.y1) > 0
          return Math.abs((side === 'y0' ? o.y1 : o.y0) - (side === 'y0' ? r.y0 : r.y1)) <= plan.wallPx && overlap1d(r.x0, r.x1, o.x0, o.x1) > 0
        })
      // the outer walls along the region's own two sides on one axis, each running along at least half of that side
      const sideWalls = (axis: Band['axis'], at: number, lo: number, hi: number): Band[] => facade.filter((b) => b.axis === axis && Math.abs(b.axisPx - at) <= plan.wallPx && overlap1d(alongOf(b)[0], alongOf(b)[1], lo, hi) >= 0.5 * (hi - lo))
      // how far both walls reach past a side: the nearer of the two reaches, or none when either wall stops at it
      const reach = (first: Band[], second: Band[], end: 'low' | 'high', at: number): number | undefined => {
        if (first.length === 0 || second.length === 0) return undefined
        const far = (ws: Band[]): number => (end === 'low' ? Math.min(...ws.map((b) => alongOf(b)[0])) : Math.max(...ws.map((b) => alongOf(b)[1])))
        const both = end === 'low' ? Math.max(far(first), far(second)) : Math.min(far(first), far(second))
        return (end === 'low' ? at - both : both - at) > 0 ? both : undefined
      }
      const xWalls = [sideWalls('VERTICAL', r.x0, r.y0, r.y1), sideWalls('VERTICAL', r.x1, r.y0, r.y1)] as const
      const yWalls = [sideWalls('HORIZONTAL', r.y0, r.x0, r.x1), sideWalls('HORIZONTAL', r.y1, r.x0, r.x1)] as const
      const rect: PixelRect = { ...r }
      const reached: string[] = []
      const y0 = sharedSide('y0') ? undefined : reach(xWalls[0], xWalls[1], 'low', r.y0)
      const y1 = sharedSide('y1') ? undefined : reach(xWalls[0], xWalls[1], 'high', r.y1)
      const x0 = sharedSide('x0') ? undefined : reach(yWalls[0], yWalls[1], 'low', r.x0)
      const x1 = sharedSide('x1') ? undefined : reach(yWalls[0], yWalls[1], 'high', r.x1)
      if (y0 !== undefined) (rect.y0 = y0), reached.push('min z')
      if (y1 !== undefined) (rect.y1 = y1), reached.push('max z')
      if (x0 !== undefined) (rect.x0 = x0), reached.push('min x')
      if (x1 !== undefined) (rect.x1 = x1), reached.push('max x')
      // The outer face of the wall each other outside side runs along, where a wall of a storey's thickness does (council
      // B5L-5): a set-back built on its grid line stands a wall inside the wall the plan draws there, and the opening
      // reader then sees the drawn wall as a window. Applied where the side is a set-back over a body (`storeySupportOf`).
      const face = (axis: Band['axis'], at: number, lo: number, hi: number, outward: -1 | 1): number | undefined => {
        const along = storeyWalls.filter((b) => b.axis === axis && Math.abs(b.axisPx - at) <= plan.wallPx && overlap1d(alongOf(b)[0], alongOf(b)[1], lo, hi) >= 0.5 * (hi - lo))
        if (along.length === 0) return undefined
        const outer = along.map((b) => b.axisPx + (outward * b.thickness) / 2)
        return outward < 0 ? Math.min(...outer) : Math.max(...outer)
      }
      const faces: Partial<PixelRect> = {
        ...(y0 === undefined && !sharedSide('y0') ? { y0: face('HORIZONTAL', r.y0, r.x0, r.x1, -1) } : {}),
        ...(y1 === undefined && !sharedSide('y1') ? { y1: face('HORIZONTAL', r.y1, r.x0, r.x1, 1) } : {}),
        ...(x0 === undefined && !sharedSide('x0') ? { x0: face('VERTICAL', r.x0, r.y0, r.y1, -1) } : {}),
        ...(x1 === undefined && !sharedSide('x1') ? { x1: face('VERTICAL', r.x1, r.y0, r.y1, 1) } : {}),
      }
      return { region, rect, faces, wallFraction: perimeterWallEvidence(region, plan.decomposition, unit).fraction, storeyWallFraction: round6(perimeter > 0 ? Math.min(1, storeyWalled / perimeter) : 0), reached }
    })
    .sort((a, b) => a.region.id.localeCompare(b.region.id))
}

/**
 * What one placement of another storey's plan stands on: every walled body of it, put on the plan below and weighed
 * against every body there.
 *
 * A region is a storey's body only as a body of the plan below is one: drawn mostly in wall — wall of a storey's
 * thickness — and wider than two walls and a room. It stands on a body below where they overlap by at least that span
 * along both axes; a thinner overlap is a wall's thickness, a registration's jitter or an eave, and carries nothing.
 * The part of a body that a region stands on is that region's footprint over it, with each side within a wall's band
 * of the body's own taken to it. A region most of which stands on nothing is no part of the building below — a second
 * drawing beside the plan, a legend — and lifts no body.
 */
function storeySupportOf(
  bodies: readonly UpperBody[],
  a: PlanAlignment,
  ctx: { frame: WorldFrame; masses: readonly MassHypothesis[]; storey: StoreyLayoutHypothesis; plan: PlanReading; minSpanM: number; tolM: number; jitterM: number; below: boolean },
): SupportOutcome {
  const regions: UpperRegionRecord[] = []
  const relations: StoreySupportRelation[] = []
  const supported = new Map<string, SupportPiece[]>()
  const alignmentId = `${a.targetId}@${a.scale.toFixed(4)}:${a.offsetX.toFixed(1)},${a.offsetY.toFixed(1)}`
  // A region's sides are cut on its plan's grid lines — a wall's axis, or its inner face — while a body below is
  // measured to its outer faces: the two disagree by up to the other plan's own wall, placed, on top of the
  // registration's jitter (half a wall of the plan below). Within that band a side is the body's side; further in is
  // a set-back, and stays one.
  const bandM = round6(ctx.jitterM + ctx.plan.wallPx * a.scale * Math.max(ctx.frame.metresPerPixelX, ctx.frame.metresPerPixelY))
  for (const { region, rect, faces, wallFraction, storeyWallFraction, reached } of bodies) {
    const px: PixelRect = { x0: rect.x0 * a.scale + a.offsetX, y0: rect.y0 * a.scale + a.offsetY, x1: rect.x1 * a.scale + a.offsetX, y1: rect.y1 * a.scale + a.offsetY }
    const b = ringBoundsOf(ringOfRect(px, ctx.frame))
    // the outer faces of its walls along the sides that have one, placed (a side's face, in metres, or the side itself)
    const fpx: PixelRect = { x0: (faces.x0 ?? rect.x0) * a.scale + a.offsetX, y0: (faces.y0 ?? rect.y0) * a.scale + a.offsetY, x1: (faces.x1 ?? rect.x1) * a.scale + a.offsetX, y1: (faces.y1 ?? rect.y1) * a.scale + a.offsetY }
    const f = ringBoundsOf(ringOfRect(fpx, ctx.frame))
    const w = b.x1 - b.x0
    const d = b.z1 - b.z0
    const area = w * d
    const isBody = wallFraction >= MIN_MASS_WALL_FRACTION && storeyWallFraction >= MIN_MASS_WALL_FRACTION && Math.min(w, d) >= ctx.minSpanM
    let carried = 0
    const carriers: Array<{ x0: number; z0: number; x1: number; z1: number }> = []
    const pieces: Array<{ massId: string; piece: SupportPiece }> = []
    const mine: StoreySupportRelation[] = []
    if (isBody) {
      for (const mass of ctx.masses) {
        const m = ringBoundsOf(mass.ring)
        const ox = overlap1d(b.x0, b.x1, m.x0, m.x1)
        const oz = overlap1d(b.z0, b.z1, m.z0, m.z1)
        const inter = ox * oz
        if (inter <= 0) continue
        const massArea = Math.max(1e-9, ringArea(mass.ring))
        const supports = ox >= ctx.minSpanM && oz >= ctx.minSpanM
        if (supports) {
          carried += inter
          carriers.push(m)
        }
        mine.push({
          upperStoreyId: ctx.storey.id,
          upperFrameId: ctx.plan.frame.id,
          upperRegionId: region.id,
          lowerMassId: mass.id,
          alignmentId,
          intersectionM2: round6(inter),
          upperSupportedShare: round6(inter / Math.max(1e-9, area)),
          lowerCoveredShare: round6(inter / massArea),
          overlapM: { x: round6(ox), z: round6(oz) },
          wallAgreement: a.agreement,
          supportStatus: supports ? 'SUPPORTS' : 'INCIDENTAL',
          evidenceIds: [],
          why: supports
            ? `the ${ctx.plan.storey.toLowerCase()} storey's walled region ${region.id}, registered onto the plan below, stands on this body over ${ox.toFixed(2)} × ${oz.toFixed(2)} m: ${Math.round((inter / Math.max(1e-9, area)) * 100)}% of the region, ${Math.round((inter / massArea) * 100)}% of the body`
            : `the ${ctx.plan.storey.toLowerCase()} storey's walled region ${region.id} overlaps this body by only ${ox.toFixed(2)} × ${oz.toFixed(2)} m, less than the ${ctx.minSpanM.toFixed(2)} m a room needs on both axes: a wall's thickness or the registration's jitter, which carries nothing`,
        })
        if (!supports) continue
        // a side within the band of the body's is the body's side; a side further in is a set-back, built at the outer
        // face of the wall the plan draws along it, never past the body
        const side = (v: number, edge: number, faced: number, low: boolean): number => (Math.abs(v - edge) < bandM ? edge : low ? Math.max(edge, Math.min(v, faced)) : Math.min(edge, Math.max(v, faced)))
        pieces.push({ massId: mass.id, piece: { regionId: region.id, x0: round6(side(Math.max(b.x0, m.x0), m.x0, f.x0, true)), z0: round6(side(Math.max(b.z0, m.z0), m.z0, f.z0, true)), x1: round6(side(Math.min(b.x1, m.x1), m.x1, f.x1, false)), z1: round6(side(Math.min(b.z1, m.z1), m.z1, f.z1, false)) } })
      }
    }
    const stands = pieces.length > 0
    // Most of it on nothing: a region the building below carries less than half of is not a part of that building.
    const mostlyUnsupported = stands && carried < 0.5 * area
    if (mostlyUnsupported) for (const r of mine) if (r.supportStatus === 'SUPPORTS') (r.supportStatus = 'INCIDENTAL'), (r.why = `${r.why}; but ${Math.round((1 - carried / Math.max(1e-9, area)) * 100)}% of the region stands on no body below, so it is no part of this building and carries nothing`)
    relations.push(...mine)
    if (stands && !mostlyUnsupported) for (const { massId, piece } of pieces) supported.set(massId, [...(supported.get(massId) ?? []), piece])
    const unsupported = Math.max(0, area - carried)
    // An overhang is measured side by side (council A5L-3, D5L-2): what stands on nothing within the band along the
    // region's edge is the registration's jitter; a part further in — the region less a band all round, not carried —
    // is an overhang the plans state, whichever side it is on and however long that side.
    const inner = { x0: b.x0 + bandM, z0: b.z0 + bandM, x1: b.x1 - bandM, z1: b.z1 - bandM }
    const innerArea = Math.max(0, inner.x1 - inner.x0) * Math.max(0, inner.z1 - inner.z0)
    const innerCarried = carriers.reduce((acc, m) => acc + overlap1d(inner.x0, inner.x1, m.x0, m.x1) * overlap1d(inner.z0, inner.z1, m.z0, m.z1), 0)
    const overhang: UpperRegionRecord['overhang'] = !isBody ? 'NOT_A_BODY' : !stands || mostlyUnsupported ? 'UNSUPPORTED' : unsupported <= 1e-6 ? 'NONE' : innerArea - innerCarried <= 1e-6 ? 'WITHIN_TOLERANCE' : 'BEYOND_TOLERANCE'
    regions.push({
      regionId: region.id,
      pixelRect: rect,
      bounds: { x0: round6(b.x0), z0: round6(b.z0), x1: round6(b.x1), z1: round6(b.z1) },
      areaM2: round6(area),
      wallFraction: round6(wallFraction),
      storeyWallFraction,
      body: isBody,
      unsupportedM2: round6(unsupported),
      overhang,
      why: [
        !isBody
          ? wallFraction < MIN_MASS_WALL_FRACTION
            ? `only ${Math.round(wallFraction * 100)}% of its perimeter is drawn as wall: line work, not a storey's body`
            : storeyWallFraction < MIN_MASS_WALL_FRACTION
              ? `only ${Math.round(storeyWallFraction * 100)}% of its perimeter is wall of a storey's thickness: a parapet, a balustrade or partitions enclose it, not a storey's outer walls`
              : `${Math.min(w, d).toFixed(2)} m across, less than two walls and a room: a mark, a strip or a pier, not a storey's body`
          : !stands
            ? 'it stands on no body below over a room’s span'
            : mostlyUnsupported
              ? `${round6(unsupported).toFixed(2)} m² of its ${round6(area).toFixed(2)} m² stands on no body below: more than half of it, so it is not a part of the building below`
              : `${round6(unsupported).toFixed(2)} m² of it stands on no body below`,
        ...(reached.length > 0 ? [`its ${reached.join(', ')} side${reached.length === 1 ? '' : 's'} taken to where its outer walls run`] : []),
      ].join('; '),
    })
  }
  // Pieces over one body that tile a rectangle between them — meeting at seams no wider than a wall's band — are one
  // footprint; pieces that leave a room's span uncovered between them stay apart (council B5L-3: an L is no rectangle).
  for (const [massId, list] of supported) {
    const box = { x0: Math.min(...list.map((p) => p.x0)), z0: Math.min(...list.map((p) => p.z0)), x1: Math.max(...list.map((p) => p.x1)), z1: Math.max(...list.map((p) => p.z1)) }
    const ordered = [...list].sort((p, q) => (q.x1 - q.x0) * (q.z1 - q.z0) - (p.x1 - p.x0) * (p.z1 - p.z0) || p.x0 - q.x0 || p.z0 - q.z0)
    supported.set(massId, list.length > 1 && onlySeams(list, box, bandM) ? [{ ...box, regionId: ordered[0].regionId }] : ordered)
  }
  return { regions, relations, supported }
}

/**
 * True when rectangles leave nothing of their bounding box uncovered but seams: every uncovered cell of the grid their
 * edges cut the box into is narrower than `seam` on one axis at least.
 */
function onlySeams(rects: ReadonlyArray<{ x0: number; z0: number; x1: number; z1: number }>, box: { x0: number; z0: number; x1: number; z1: number }, seam: number): boolean {
  const xs = [...new Set([box.x0, box.x1, ...rects.flatMap((r) => [r.x0, r.x1])])].sort((p, q) => p - q)
  const zs = [...new Set([box.z0, box.z1, ...rects.flatMap((r) => [r.z0, r.z1])])].sort((p, q) => p - q)
  for (let i = 0; i + 1 < xs.length; i += 1) {
    for (let j = 0; j + 1 < zs.length; j += 1) {
      const cx = (xs[i] + xs[i + 1]) / 2
      const cz = (zs[j] + zs[j + 1]) / 2
      if (rects.some((r) => cx >= r.x0 && cx <= r.x1 && cz >= r.z0 && cz <= r.z1)) continue
      if (xs[i + 1] - xs[i] >= seam && zs[j + 1] - zs[j] >= seam) return false
    }
  }
  return true
}

/**
 * How far a plan's walls, placed, reach past every body below them, in m²: the area of its walled envelope standing
 * on no body further in than a wall's band from the envelope's edge, or 0 when nothing does.
 */
function wallsBeyond(plan: PlanReading, a: PlanAlignment, frame: WorldFrame, masses: readonly MassHypothesis[], bandM: number): number {
  const env = plan.decomposition.envelope?.rect
  if (!env) return 0
  const b = ringBoundsOf(ringOfRect({ x0: env.x0 * a.scale + a.offsetX, y0: env.y0 * a.scale + a.offsetY, x1: env.x1 * a.scale + a.offsetX, y1: env.y1 * a.scale + a.offsetY }, frame))
  const inner = { x0: b.x0 + bandM, z0: b.z0 + bandM, x1: b.x1 - bandM, z1: b.z1 - bandM }
  const innerArea = Math.max(0, inner.x1 - inner.x0) * Math.max(0, inner.z1 - inner.z0)
  const carried = (r: { x0: number; z0: number; x1: number; z1: number }): number =>
    masses.reduce((acc, m) => {
      const q = ringBoundsOf(m.ring)
      return acc + overlap1d(r.x0, r.x1, q.x0, q.x1) * overlap1d(r.z0, r.z1, q.z0, q.z1)
    }, 0)
  if (innerArea - carried(inner) <= 1e-6) return 0
  return round6(Math.max(0, (b.x1 - b.x0) * (b.z1 - b.z0) - carried(b)))
}

/**
 * True when two placements stand a storey on the same bodies, and over each on the same footprint: the same pieces,
 * side by side within `tol` (council D5L-4). A storey flush with the front and the same storey flush with the rear
 * overlap mostly, and are still two readings of where it stands.
 */
function sameSupport(a: SupportOutcome, b: SupportOutcome, tol: number): boolean {
  const ids = [...new Set([...a.supported.keys(), ...b.supported.keys()])]
  for (const id of ids) {
    const pa = a.supported.get(id)
    const pb = b.supported.get(id)
    if (!pa || !pb || pa.length !== pb.length) return false
    const near = (p: SupportPiece, q: SupportPiece): boolean => Math.abs(p.x0 - q.x0) <= tol && Math.abs(p.z0 - q.z0) <= tol && Math.abs(p.x1 - q.x1) <= tol && Math.abs(p.z1 - q.z1) <= tol
    if (!pa.every((p) => pb.some((q) => near(p, q)))) return false
  }
  return true
}

/** Turn a rectangle of the base plan's pixels into a plan ring in metres. */
export function ringOfRect(rect: PixelRect, frame: WorldFrame): PlanRing {
  const toX = frame.x ?? ((px: number): number => (px - frame.originPx.x) * frame.metresPerPixelX)
  const toZ = frame.z ?? ((px: number): number => (px - frame.originPx.y) * frame.metresPerPixelY)
  const x0 = toX(rect.x0)
  const x1 = toX(rect.x1)
  const z0 = toZ(rect.y0)
  const z1 = toZ(rect.y1)
  return rectangleRing(round6(Math.min(x0, x1)), round6(Math.min(z0, z1)), round6(Math.max(x0, x1)), round6(Math.max(z0, z1)))
}

/** 005Y-N2: a pocket between two bay strips of one body (`bayStripsOf`): a recess in the body's face, open at its mouth. */
export type BayPocket = { bodyRegionId: string; side: PlanSide; rect: PixelRect; why: string }

/**
 * 005Y-N2: the front of a body reaching its outer face through strips too thin to be bodies of their own.
 *
 * A body cut on a line inside the building — the back of an entrance porch, say — leaves the building between that line
 * and the walls' own face as strips the flood fill encloses, each less deep than two walls and a room between them,
 * drawn shut across their outer face by wall, windows and a door, and shut towards the pocket between them. They are
 * weighed for wall on the grid's lines, and a wall standing a hair inside the line, a door between two short piers,
 * reads as line work there. Such a strip is no body, no terrace and no zone: it is the body's own front. A body's side
 * takes them when, along that side, every strip lies between the body's face and the face of the walls (`envelope`),
 * within the body's span; together they cover at least half of it; each is shut along its outer face (closure ≥ 0.62
 * on every cell); and every stretch between them is a pocket of cells the flood fill reached (not built), shut along
 * the body's face behind it and at both ends by the strips — a recess. A stretch at either end of the side (a notch at
 * a corner, an L) does not qualify, and nothing is read on a side whose strips leave one. The body is then the
 * rectangle to the walls' face, and each pocket a recess in it, open at its mouth on that face.
 */
export function bayStripsOf(regions: readonly PlanRegion[], decomposition: PlanDecomposition, frame: WorldFrame, minBodySpanM: number): { regions: PlanRegion[]; pockets: BayPocket[]; traces: string[] } {
  const envelope = decomposition.envelope?.rect
  const traces: string[] = []
  if (!envelope || decomposition.envelope?.outline) return { regions: [...regions], pockets: [], traces }
  const wallPx = decomposition.wallThickness.px
  const cellAt = new Map(decomposition.cells.map((c) => [`${c.ix}:${c.iy}`, c]))
  const walled = (r: PlanRegion): boolean => perimeterWallEvidence(r, decomposition, frame).fraction >= MIN_MASS_WALL_FRACTION
  const bodies = regions.filter(walled)
  const loose = regions.filter((r) => !walled(r))
  const taken = new Set<string>()
  const grown = new Map<string, PlanRegion>()
  const pockets: BayPocket[] = []
  const shut = (cells: ReadonlyArray<{ ix: number; iy: number }>, edge: number): boolean => cells.every((c) => (cellAt.get(`${c.ix}:${c.iy}`)?.edges[edge].closure ?? 0) >= 0.62)
  for (const body of bodies) {
    let rect = body.rect
    let cells = [...body.cells]
    const whys: string[] = []
    for (let edge = 0; edge < 4; edge += 1) {
      const side = SIDE_OF_EDGE[edge]
      const across = side === 'MIN_X' || side === 'MAX_X'
      const face = side === 'MIN_Z' ? rect.y0 : side === 'MAX_Z' ? rect.y1 : side === 'MIN_X' ? rect.x0 : rect.x1
      const outer = side === 'MIN_Z' ? envelope.y0 : side === 'MAX_Z' ? envelope.y1 : side === 'MIN_X' ? envelope.x0 : envelope.x1
      const depthPx = Math.abs(outer - face)
      const mpp = across ? frame.metresPerPixelX : frame.metresPerPixelY
      if (depthPx < wallPx / 2 || depthPx * mpp >= minBodySpanM) continue
      const [b0, b1] = across ? [rect.y0, rect.y1] : [rect.x0, rect.x1]
      const inner = (r: PixelRect): number => (side === 'MIN_Z' ? r.y1 : side === 'MAX_Z' ? r.y0 : side === 'MIN_X' ? r.x1 : r.x0)
      const outerOf = (r: PixelRect): number => (side === 'MIN_Z' ? r.y0 : side === 'MAX_Z' ? r.y1 : side === 'MIN_X' ? r.x0 : r.x1)
      const spanOf = (r: PixelRect): [number, number] => (across ? [r.y0, r.y1] : [r.x0, r.x1])
      const found = loose.filter((r) => !taken.has(r.id) && Math.abs(inner(r.rect) - face) <= 1 && Math.abs(outerOf(r.rect) - outer) <= wallPx && spanOf(r.rect)[0] >= b0 - 1 && spanOf(r.rect)[1] <= b1 + 1).sort((p, q) => spanOf(p.rect)[0] - spanOf(q.rect)[0])
      if (found.length < 2) continue
      const covered = found.reduce((a, r) => a + spanOf(r.rect)[1] - spanOf(r.rect)[0], 0)
      // the strips' outer face, every cell of it
      const outerCells = (r: PlanRegion): Array<{ ix: number; iy: number }> => r.cells.filter((c) => {
        const cell = cellAt.get(`${c.ix}:${c.iy}`)
        return !!cell && Math.abs(outerOf(cell.rect) - outerOf(r.rect)) <= 1
      })
      const ends = [spanOf(found[0].rect)[0], spanOf(found[found.length - 1].rect)[1]]
      const reasons: string[] = []
      if (covered < 0.5 * (b1 - b0)) reasons.push(`the strips cover ${Math.round((100 * covered) / (b1 - b0))}% of the side`)
      if (Math.abs(ends[0] - b0) > 1 || Math.abs(ends[1] - b1) > 1) reasons.push('the strips leave a stretch at an end of the side: a notch at a corner, not a recess')
      for (const r of found) if (!shut(outerCells(r), edge)) reasons.push(`${r.id} is not shut along its outer face`)
      const sidePockets: PixelRect[] = []
      for (let i = 0; i + 1 < found.length; i += 1) {
        const a = spanOf(found[i].rect)[1]
        const b = spanOf(found[i + 1].rect)[0]
        if (b - a <= 1) continue
        const pocket: PixelRect = across ? { x0: Math.min(face, outer), x1: Math.max(face, outer), y0: a, y1: b } : { x0: a, x1: b, y0: Math.min(face, outer), y1: Math.max(face, outer) }
        const inside = decomposition.cells.filter((c) => (c.rect.x0 + c.rect.x1) / 2 > pocket.x0 && (c.rect.x0 + c.rect.x1) / 2 < pocket.x1 && (c.rect.y0 + c.rect.y1) / 2 > pocket.y0 && (c.rect.y0 + c.rect.y1) / 2 < pocket.y1)
        const backEdge = (edge + 2) % 4
        const lowEnd = across ? 0 : 3
        const highEnd = across ? 2 : 1
        const lowCells = found[i].cells.filter((c) => (across ? cellAt.get(`${c.ix}:${c.iy}`)?.rect.y1 : cellAt.get(`${c.ix}:${c.iy}`)?.rect.x1) === a)
        const highCells = found[i + 1].cells.filter((c) => (across ? cellAt.get(`${c.ix}:${c.iy}`)?.rect.y0 : cellAt.get(`${c.ix}:${c.iy}`)?.rect.x0) === b)
        const backCells = inside.filter((c) => Math.abs(inner(c.rect) - face) <= 1)
        if (inside.length === 0 || inside.some((c) => c.classification === 'BUILT')) reasons.push(`the stretch ${a}..${b} between ${found[i].id} and ${found[i + 1].id} is not an open pocket`)
        else if (backCells.length === 0 || !shut(backCells, backEdge)) reasons.push(`the pocket ${a}..${b} is not shut along the body's face behind it`)
        else if (lowCells.length === 0 || highCells.length === 0 || !shut(lowCells, highEnd) || !shut(highCells, lowEnd)) reasons.push(`the pocket ${a}..${b} is not shut at both ends by the strips`)
        else sidePockets.push(pocket)
      }
      if (reasons.length > 0) {
        traces.push(`bay-strips ${body.id} ${side}: ${found.map((r) => r.id).join(', ')} refused — ${reasons.join('; ')}`)
        continue
      }
      for (const r of found) taken.add(r.id)
      cells = [...cells, ...found.flatMap((r) => r.cells)]
      rect = side === 'MIN_Z' ? { ...rect, y0: outer } : side === 'MAX_Z' ? { ...rect, y1: outer } : side === 'MIN_X' ? { ...rect, x0: outer } : { ...rect, x1: outer }
      const depthM = round6(depthPx * mpp)
      for (const pocket of sidePockets) pockets.push({ bodyRegionId: body.id, side, rect: pocket, why: `a pocket ${depthM.toFixed(2)} m deep between two strips of the body's ${side.replace('_', ' ').toLowerCase()} side, shut behind and at both ends: a recess open at its mouth on the walls' face` })
      const why = `its ${side.replace('_', ' ').toLowerCase()} side reaches the walls' face ${depthM.toFixed(2)} m out through ${found.map((r) => r.id).join(', ')} — strips too thin to be bodies, enclosed and shut along their outer face${sidePockets.length > 0 ? `, with ${sidePockets.length} recess${sidePockets.length === 1 ? '' : 'es'} between them` : ''}`
      whys.push(why)
      traces.push(`bay-strips ${body.id} ${side}: ${why}`)
    }
    if (whys.length > 0) grown.set(body.id, { ...body, rect, cells, metric: { x0: round6(body.metric.x0 + (rect.x0 - body.rect.x0) * frame.metresPerPixelX), z0: round6(body.metric.z0 + (rect.y0 - body.rect.y0) * frame.metresPerPixelY), x1: round6(body.metric.x1 + (rect.x1 - body.rect.x1) * frame.metresPerPixelX), z1: round6(body.metric.z1 + (rect.y1 - body.rect.y1) * frame.metresPerPixelY) }, why: `${body.why}; ${whys.join('; ')}` })
  }
  return { regions: regions.filter((r) => !taken.has(r.id)).map((r) => grown.get(r.id) ?? r), pockets, traces }
}

/** How much of a region's perimeter is drawn as wall rather than as line work. §9's evidence for whether it is a building at all. */
export function perimeterWallEvidence(region: PlanRegion, decomposition: PlanDecomposition, frame: WorldFrame, closureThreshold = 0.62): { perimeterM: number; walledM: number; fraction: number } {
  const mppX = frame.metresPerPixelX
  const mppY = frame.metresPerPixelY
  let perimeter = 0
  let walled = 0
  // 005C: on a plan cut on its opening-aware outline, the building need not be one rectangle, and the tiling cuts
  // an L or a U into rectangles that meet inside it. A side a region shares with other built cells of the same
  // outline is inside the building — neither wall nor line work — and is not part of what encloses the region.
  const builtElsewhere = decomposition.envelope?.outline ? new Set(decomposition.cells.filter((c) => c.classification === 'BUILT').map((c) => `${c.ix}:${c.iy}`)) : undefined
  for (const cell of decomposition.cells) {
    if (!region.cells.some((c) => c.ix === cell.ix && c.iy === cell.iy)) continue
    const sides: Array<[number, number, number]> = [
      [cell.rect.x1 - cell.rect.x0, cell.edges[0].wall, cell.edges[0].closure],
      [cell.rect.y1 - cell.rect.y0, cell.edges[1].wall, cell.edges[1].closure],
      [cell.rect.x1 - cell.rect.x0, cell.edges[2].wall, cell.edges[2].closure],
      [cell.rect.y1 - cell.rect.y0, cell.edges[3].wall, cell.edges[3].closure],
    ]
    const neighbours: Array<[number, number]> = [
      [cell.ix, cell.iy - 1],
      [cell.ix + 1, cell.iy],
      [cell.ix, cell.iy + 1],
      [cell.ix - 1, cell.iy],
    ]
    for (let s = 0; s < 4; s += 1) {
      // Only the region's own outside counts: a wall between two of its cells
      // is an internal partition, and counting it would make every subdivided
      // house look better walled than an undivided one.
      const inside = region.cells.some((c) => c.ix === neighbours[s][0] && c.iy === neighbours[s][1])
      if (inside) continue
      if (builtElsewhere?.has(`${neighbours[s][0]}:${neighbours[s][1]}`)) continue
      const lengthM = sides[s][0] * (s % 2 === 0 ? mppX : mppY)
      perimeter += lengthM
      if (sides[s][2] >= closureThreshold) walled += lengthM * sides[s][1]
    }
  }
  // A region wholly inside the outline's other built cells has no outside of its own to be enclosed by line work.
  const fraction = perimeter === 0 ? (builtElsewhere ? 1 : 0) : Math.min(1, walled / perimeter)
  return { perimeterM: round6(perimeter), walledM: round6(walled), fraction: round6(fraction) }
}

/**
 * A body with each OUTSIDE side that only a wall band marks moved from the
 * band's axis to its outer face.
 *
 * A grid line a chain breaks at sits on the chain's tick, which a plan's
 * overall chains put on the outer face; a line only a wall band supports sits
 * on the band's axis, half a wall inside the face. A body bounded by band
 * lines is half a wall short on those sides, which on a whole house is several
 * per cent of its footprint. Only sides no other body shares move: between two
 * bodies the axis is the boundary.
 */
/** Does a region reach beyond a rectangle on any side (by more than half a pixel of rounding)? */
export function reachesBeyond(rect: PixelRect, envelope: PixelRect): boolean {
  return rect.x0 < envelope.x0 - 0.5 || rect.x1 > envelope.x1 + 0.5 || rect.y0 < envelope.y0 - 0.5 || rect.y1 > envelope.y1 + 0.5
}

function toOuterFaces(region: PlanRegion, bodies: readonly PlanRegion[], plan: PlanReading, usePierFaces = false): PlanRegion {
  const half = plan.wallPx / 2
  const lineAt = (lines: readonly GridLine[], px: number): GridLine | undefined => lines.find((l) => Math.abs(l.px - px) < 0.5)
  const bandOnly = (line: GridLine | undefined): boolean => line !== undefined && line.support.chainIds.length === 0 && line.support.bandLength > 0
  const shared = (side: 'x0' | 'x1' | 'y0' | 'y1'): boolean =>
    bodies.some((other) => {
      if (other === region) return false
      const r = region.rect
      const o = other.rect
      if (side === 'x0' || side === 'x1') {
        const at = side === 'x0' ? r.x0 : r.x1
        const touches = Math.abs((side === 'x0' ? o.x1 : o.x0) - at) < 0.5
        return touches && Math.min(r.y1, o.y1) - Math.max(r.y0, o.y0) > 0
      }
      const at = side === 'y0' ? r.y0 : r.y1
      const touches = Math.abs((side === 'y0' ? o.y1 : o.y0) - at) < 0.5
      return touches && Math.min(r.x1, o.x1) - Math.max(r.x0, o.x0) > 0
    })
  const { linesX, linesY } = plan.decomposition
  const rect = { ...region.rect }
  const moved: string[] = []
  if (usePierFaces) {
    // A reinterpreted dimension may have snapped to the axis of a broken wall.
    // Move only to a face actually drawn on this side, never across a neighbour.
    for (const side of ['x0', 'x1', 'y0', 'y1'] as const) {
      if (shared(side)) continue
      const vertical = side === 'x0' || side === 'x1'
      const [from, to] = vertical ? [rect.y0, rect.y1] : [rect.x0, rect.x1]
      const along = plan.bands.filter(b => b.axis === (vertical ? 'VERTICAL' : 'HORIZONTAL')
        && Math.abs(b.axisPx - rect[side]) <= Math.max(2, 0.15 * b.thickness)
        && b.segments.reduce((n, s) => n + Math.max(0, Math.min(to, s.to) - Math.max(from, s.from)), 0) >= 0.25 * (to - from))
      if (along.length !== 1) continue
      rect[side] = along[0].bounds[side]
      moved.push(side)
    }
    return moved.length ? { ...region, rect, why: `${region.why}, drawn faces of aligned piers on ${moved.join(', ')}` } : region
  }
  if (bandOnly(lineAt(linesX, rect.x0)) && !shared('x0')) {
    rect.x0 -= half
    moved.push('min x')
  }
  if (bandOnly(lineAt(linesX, rect.x1)) && !shared('x1')) {
    rect.x1 += half
    moved.push('max x')
  }
  if (bandOnly(lineAt(linesY, rect.y0)) && !shared('y0')) {
    rect.y0 -= half
    moved.push('min z')
  }
  if (bandOnly(lineAt(linesY, rect.y1)) && !shared('y1')) {
    rect.y1 += half
    moved.push('max z')
  }
  if (moved.length === 0) return region
  return { ...region, rect, why: `${region.why}; its ${moved.join(', ')} side${moved.length === 1 ? '' : 's'}, marked by a wall band alone, taken to the band's outer face` }
}

/**
 * N7-FIX-04: the faces within a cell of a grid line that the grid does not keep — the lines thinned into it, and the
 * ticks a chain along that axis prints there (a tick within half a wall of the line is merged before thinning).
 */
function facesNear(line: GridLine, chains: readonly DimensionChain[], axis: 'X' | 'Y', cellPx: number): number[] {
  const ticks = chains.filter((c) => (c.axis === 'HORIZONTAL') === (axis === 'X')).flatMap((c) => c.ticksPx)
  return [...new Set([...(line.thinnedPx ?? []), ...ticks.filter((t) => Math.abs(t - line.px) >= 0.5 && Math.abs(t - line.px) < cellPx)].map((t) => round6(t)))].sort((a, b) => a - b)
}

/** The grid's minimum cell (`minCellM`) in the base plan's pixels. */
const minCellPxOf = (plan: PlanReading): number => DEFAULT_MIN_CELL_M / Math.max(plan.registration?.metresPerPixelX ?? 1, plan.registration?.metresPerPixelY ?? 1)

/**
 * N7-FIX-04 (set-back precision): a body whose side lies on a grid line the grid thinned another face into is moved
 * onto that face when the body's own walls are drawn there and not on the line.
 *
 * The grid needs a cell's worth between lines (`minCellM`) and keeps one line for two faces closer than that: a garage
 * set back 0.30 m from the house's front shares the house's front line, and was built to it — 0.30 m too deep. The
 * cells keep the grid's line (what is enclosed is decided there); the body's geometry takes the face its own wall
 * bands draw. For each side on such a line, every candidate face (the line, and each face thinned into it) is weighed
 * by the length of wall band, along that side and within the body's span, whose OUTER face lies on it; the side moves
 * to a thinned face only when its own bands are there and none are on the line. A side another body shares is never
 * moved, and a side only ever moves inward (a face outside the line is a wall strip's, 005Q). Nothing is shortened by a
 * convention: a face moves to where its wall is drawn, or stays.
 */
function recoverFaces(region: PlanRegion, bodies: readonly PlanRegion[], plan: PlanReading, chains: readonly DimensionChain[], cellPx: number): PlanRegion {
  const { linesX, linesY } = plan.decomposition
  const lineAt = (lines: readonly GridLine[], px: number): GridLine | undefined => lines.find((l) => Math.abs(l.px - px) < 0.5)
  const rect = { ...region.rect }
  const moved: string[] = []
  const sides: Array<{ key: 'x0' | 'x1' | 'y0' | 'y1'; name: string }> = [
    { key: 'x0', name: 'min x' },
    { key: 'x1', name: 'max x' },
    { key: 'y0', name: 'min z' },
    { key: 'y1', name: 'max z' },
  ]
  for (const { key, name } of sides) {
    const vertical = key === 'x0' || key === 'x1'
    const line = lineAt(vertical ? linesX : linesY, region.rect[key])
    // the faces thinned into the line, and the ticks a chain prints within a cell of it (a 0.15 m set-back's tick is
    // merged with the line before the grid is thinned, and is a printed face all the same)
    const thinned = line ? facesNear(line, chains, vertical ? 'X' : 'Y', cellPx) : []
    if (!line || thinned.length === 0) continue
    const shared = bodies.some((o) => {
      if (o.rect === region.rect || o === region) return false
      const opposite = key === 'x0' ? o.rect.x1 : key === 'x1' ? o.rect.x0 : key === 'y0' ? o.rect.y1 : o.rect.y0
      const overlap = vertical ? Math.min(region.rect.y1, o.rect.y1) - Math.max(region.rect.y0, o.rect.y0) : Math.min(region.rect.x1, o.rect.x1) - Math.max(region.rect.x0, o.rect.x0)
      return Math.abs(opposite - region.rect[key]) < 0.5 && overlap > 0
    })
    if (shared) continue
    const [s0, s1] = vertical ? [region.rect.y0, region.rect.y1] : [region.rect.x0, region.rect.x1]
    const support = (face: number): number => {
      let len = 0
      for (const b of plan.bands) {
        if ((b.axis === 'VERTICAL') !== vertical) continue
        // the band's outer face on this side: its far edge outward (pixel bounds are inclusive, faces half a pixel out)
        const outer = key === 'x0' ? b.bounds.x0 - 0.5 : key === 'x1' ? b.bounds.x1 + 0.5 : key === 'y0' ? b.bounds.y0 - 0.5 : b.bounds.y1 + 0.5
        if (Math.abs(outer - face) > Math.max(2, 0.35 * b.thickness)) continue
        const [a0, a1] = vertical ? [b.bounds.y0, b.bounds.y1] : [b.bounds.x0, b.bounds.x1]
        len += Math.max(0, Math.min(a1, s1) - Math.max(a0, s0))
      }
      return len
    }
    const onLine = support(line.px)
    // inward only: a set-back face stands INSIDE the line the grid kept (the body is shorter than the grid says). A face
    // outside it is the outer face of a wall whose inner face the body was cut on — the wall strip's question (005Q),
    // answered there and not here
    const inward = (t: number): boolean => (key === 'x0' || key === 'y0' ? t > line.px : t < line.px)
    const best = thinned.filter(inward).map((t) => ({ t, len: support(t) })).sort((a, b) => b.len - a.len || a.t - b.t)[0]
    if (!best || best.len <= 0 || onLine > 0) continue
    rect[key] = best.t
    moved.push(`${name} side from the grid line at ${line.px.toFixed(1)} px to its own wall's face at ${best.t.toFixed(1)} px (${best.len.toFixed(0)} px of its wall band there, none on the line)`)
  }
  if (moved.length === 0 || rect.x1 - rect.x0 <= 0 || rect.y1 - rect.y0 <= 0) return region
  return { ...region, rect, why: `${region.why}; set-back face recovered: ${moved.join('; ')}` }
}

/** v3.53.6: the share of a body's side a wall band must run along for the side to be taken to that wall's outer face. */
export const DRAWN_WALL_SIDE_SHARE = 0.5

/**
 * v3.53.6: a body's side that stops short of its own wall is taken to that wall's outer face.
 *
 * A body is cut on the grid's lines; a wall between two lines has its faces on neither, and the body's side then lies
 * a few pixels inside the wall's inner face with nothing drawn on it — the wall the body is built with stands on that
 * side, inside the room, and the drawn wall is left outside the model. For each side no other body shares: when no
 * wall band has its outer face on the side, and wall bands whose inner face lies from the side to a wall's thickness
 * outside it run along at least {@link DRAWN_WALL_SIDE_SHARE} of the side on one outer face, the side moves to that
 * face. A side another body stands against is left to both (a strip thinner than a body is no body), and a wall with
 * a body at least as large just behind it is that body's: the smaller body's side stays where it was cut. A side with its wall on it, a side with no wall beside it and a side whose nearest wall is further than a
 * wall's thickness away are left where they are: nothing is moved by a convention.
 */
function toDrawnWall(region: PlanRegion, original: PlanRegion, bodies: readonly PlanRegion[], plan: PlanReading, isBody: (r: PlanRegion) => boolean): PlanRegion {
  const rect = { ...region.rect }
  const moved: string[] = []
  for (const key of ['x0', 'x1', 'y0', 'y1'] as const) {
    const vertical = key === 'x0' || key === 'x1'
    const out = key === 'x1' || key === 'y1' ? 1 : -1
    const at = region.rect[key]
    // a side another body stands against is that body's too; a strip too thin to be a body (a wall's own cells, cut
    // off beside the side) is not another body
    const shared = bodies.some((o) => {
      if (o === original || o.rect === original.rect || !isBody(o)) return false
      const opposite = key === 'x0' ? o.rect.x1 : key === 'x1' ? o.rect.x0 : key === 'y0' ? o.rect.y1 : o.rect.y0
      const overlap = vertical ? Math.min(original.rect.y1, o.rect.y1) - Math.max(original.rect.y0, o.rect.y0) : Math.min(original.rect.x1, o.rect.x1) - Math.max(original.rect.x0, o.rect.x0)
      return Math.abs(opposite - original.rect[key]) < 0.5 && overlap > 0
    })
    if (shared) continue
    const [s0, s1] = vertical ? [region.rect.y0, region.rect.y1] : [region.rect.x0, region.rect.x1]
    const along = plan.bands.filter((b) => (b.axis === 'VERTICAL') === vertical).map((b) => {
      const [near, far] = vertical ? (out > 0 ? [b.bounds.x0, b.bounds.x1 + 1] : [b.bounds.x1 + 1, b.bounds.x0]) : out > 0 ? [b.bounds.y0, b.bounds.y1 + 1] : [b.bounds.y1 + 1, b.bounds.y0]
      const [a0, a1] = vertical ? [b.bounds.y0, b.bounds.y1 + 1] : [b.bounds.x0, b.bounds.x1 + 1]
      return { near, far, thickness: b.thickness, covered: Math.max(0, Math.min(a1, s1) - Math.max(a0, s0)) }
    }).filter((b) => b.covered > 0)
    // its wall is on it already: a band's outer face on the side (as `recoverFaces` weighs it)
    if (along.some((b) => Math.abs(b.far - at) <= Math.max(2, 0.35 * b.thickness))) continue
    const beside = along.filter((b) => (b.near - at) * out >= -2 && (b.near - at) * out <= plan.wallPx && (b.far - at) * out > 2)
    const faces = [...new Set(beside.map((b) => Math.round(b.far)))]
    const best = faces.map((f) => ({ f, covered: beside.filter((b) => Math.abs(b.far - f) <= 2).reduce((a, b) => a + b.covered, 0), far: Math.max(...beside.filter((b) => Math.abs(b.far - f) <= 2).map((b) => b.far * out)) * out })).sort((a, b) => b.covered - a.covered || a.f - b.f)[0]
    if (!best || best.covered < DRAWN_WALL_SIDE_SHARE * (s1 - s0)) continue
    // the wall is the larger body's: where a body at least as large stands just behind it, it is that body's wall (it
    // closes that body's room), and this side stays where it was cut
    const areaOf = (r: PlanRegion): number => (r.rect.x1 - r.rect.x0) * (r.rect.y1 - r.rect.y0)
    const behind = bodies.some((o) => {
      if (o === original || o.rect === original.rect || !isBody(o) || areaOf(o) < areaOf(original)) return false
      const [o0, o1] = vertical ? [o.rect.x0, o.rect.x1] : [o.rect.y0, o.rect.y1]
      const [w0, w1] = out > 0 ? [best.far, best.far + 2 * plan.wallPx] : [best.far - 2 * plan.wallPx, best.far]
      const overlap = vertical ? Math.min(original.rect.y1, o.rect.y1) - Math.max(original.rect.y0, o.rect.y0) : Math.min(original.rect.x1, o.rect.x1) - Math.max(original.rect.x0, o.rect.x0)
      return Math.min(o1, w1) - Math.max(o0, w0) > 0 && overlap > 0
    })
    if (behind) continue
    rect[key] = best.far
    moved.push(`${key === 'x0' ? 'min x' : key === 'x1' ? 'max x' : key === 'y0' ? 'min z' : 'max z'} side from ${at.toFixed(1)} px, where nothing is drawn, to the outer face at ${best.far.toFixed(1)} px of the wall drawn beside it (${best.covered.toFixed(0)} px of wall band along its ${(s1 - s0).toFixed(0)} px)`)
  }
  if (moved.length === 0) return region
  return { ...region, rect, why: `${region.why}; taken to its drawn wall: ${moved.join('; ')}` }
}

/** Which side of a region a given cell edge is, as a plan side. */
const SIDE_OF_EDGE: PlanSide[] = ['MIN_Z', 'MAX_X', 'MAX_Z', 'MIN_X']
export const oppositeSide = (side: PlanSide): PlanSide => (side === 'MIN_X' ? 'MAX_X' : side === 'MAX_X' ? 'MIN_X' : side === 'MIN_Z' ? 'MAX_Z' : 'MIN_Z')
export { SIDE_OF_EDGE }

/**
 * Work out what the building is made of.
 *
 * Returns a draft rather than a sealed set: the roof systems and the gate are
 * decided by separate passes that need the elevations, and sealing anything
 * before those have spoken would mean hashing a layout that is not finished.
 */
export function inferStructuralLayout(given: StructuralLayoutOptions): StructuralLayoutDraft {
  const options = layoutOptionsOnly(given)
  const { plans, unresolved, skipped: skippedPlans } = readPlans(options)
  const conflicts: LayoutConflict[] = []
  const traces: LayoutTrace[] = []
  const alternatives: AlternativeGroup[] = []
  const alignments = new Map<string, PlanAlignment>()
  const storeys: StoreyLayoutHypothesis[] = []
  const footprintRegions: FootprintRegionHypothesis[] = []
  const masses: MassHypothesis[] = []
  const attachments: AttachmentRelation[] = []
  const facadePlanes: FacadePlaneHypothesis[] = []
  const recesses: RecessHypothesis[] = []

  const storeyRegistrations: StoreyRegistration[] = []
  const empty: StructuralLayoutDraft = { plans, base: undefined, frame: undefined, alignments, storeys, footprintRegions, masses, attachments, facadePlanes, recesses, alternatives, conflicts, unresolved, traces, skippedPlans, storeyRegistrations }
  // A reading the resolver chose is read AS the base: that is the question it asked.
  const base = (options.plan ? plans.find((p) => p.frame.id === options.plan?.frameId) : undefined) ?? chooseBasePlan(plans)
  if (!base) {
    unresolved.push({ id: stableId('gap', 'no-plan', {}), what: 'the building’s composition', reason: 'the package carries no floor plan this pass could decompose', status: 'MISSING', frameIds: [] })
    return empty
  }
  const envelope = base.decomposition.envelope
  if (!envelope || !base.registration) {
    unresolved.push({
      id: stableId('gap', 'no-envelope', { frameId: base.frame.id }),
      what: 'the extent of the building’s walls',
      reason: envelope ? 'the chosen plan states no scale, so nothing on it can be turned into metres' : 'no wall band runs along one of the two axes of the chosen plan',
      status: 'MISSING',
      frameIds: [base.frame.id],
    })
    return { ...empty, base }
  }
  const baseChains = options.metrics.chains.filter((c) => c.frameId === base.frame.id)
  const tolerancePx = Math.max(2, base.wallPx / 2)
  // LINK-F1: the sheet's scale, one for both axes unless the anchors prove the sheet was stretched
  const sheet = sheetScale(base.registration)
  options.debug?.(`sheet scale: ${sheet.why}`)
  // v3.54.2 pilot: a scale measured on the drawing's overall dimensions, not fitted on the chains, checks their first statement too
  const longestAnchorPx = Math.max(0, ...base.registration.anchors.map((a) => a.pixelSpan))
  const independentScale = base.registration.provenance.extractor === 'CONSULTANT_VALIDATED' && longestAnchorPx > 0 ? { shareUncertainty: (2 * LADDER_TICK_PX) / longestAnchorPx } : undefined
  const ladderX = axisLadder(base.decomposition.linesX, baseChains, options.metrics.evidence, 'X', sheet.mppX, envelope.rect.x0, tolerancePx, independentScale)
  const ladderZ = axisLadder(base.decomposition.linesY, baseChains, options.metrics.evidence, 'Y', sheet.mppY, envelope.rect.y0, tolerancePx, independentScale)
  const frame: WorldFrame = {
    metresPerPixelX: sheet.mppX,
    metresPerPixelY: sheet.mppY,
    originPx: { x: envelope.rect.x0, y: envelope.rect.y0 },
    x: ladderX.at,
    z: ladderZ.at,
    ladders: { x: ladderX, z: ladderZ },
  }
  // the plan's drawn-band median: the measure of the DRAWING's tolerances (how far apart two lines may be and still be
  // one), not of any wall the model builds
  const wallM = round6(base.wallPx * Math.max(frame.metresPerPixelX, frame.metresPerPixelY))
  // N7-COUNCIL-FIX-02 (B-1/B-2): the exterior wall the bodies are gated and built with, read off the outer faces
  const houseWall = houseWallThickness(base.bands, envelope.rect, frame.metresPerPixelX, frame.metresPerPixelY, base.wallPx, base.decomposition.wallThickness.m, CONVENTION_WALL_M)
  const exteriorM = houseWall.m
  const bodyWalls: Record<string, WallThicknessReading> = {}
  options.debug?.(`exterior wall ${exteriorM} (${houseWall.source}: ${houseWall.why}); drawn band ${wallM}`)
  const indices = storeyIndices(plans)

  // The bodies of the base plan, wanted twice: once to say which of them each
  // upper storey stands on, and once to build the masses from.
  const walledFirst = options.plan?.merge === 'WALLED_FIRST' && options.plan.frameId === base.frame.id ? walledFirstRegions(base.decomposition, base.registration, MIN_MASS_WALL_FRACTION) : undefined
  const bodies = walledFirst
    ? planBodies({ ...base.decomposition, regions: [...walledFirst.regions, ...base.decomposition.regions.filter((r) => r.classification !== 'BUILT')] })
    : planBodies(base.decomposition)
  // 005C: on a plan cut on its opening-aware outline, a strip the largest-first cut left is joined to the part of the
  // neighbour it lies along. The long-band box's plans are cut as they always were.
  const recut = base.decomposition.envelope?.outline
    ? recutSlivers(bodies, base.decomposition, base.registration, minBodySpanM(exteriorM), (r) => perimeterWallEvidence(r, base.decomposition, frame).fraction >= MIN_MASS_WALL_FRACTION, 2 * wallM)
    : bodies
  // v3.53.6: two rectangles with no wall drawn between them that differ by less than a body is wide are one walled
  // room the grid cut in two (`joinOpenSeams`)
  const seams = joinOpenSeams(recut, base.decomposition, base.bands, base.wallPx, base.registration, minBodySpanM(exteriorM))
  for (const j of seams.joined) options.debug?.(`open seam: ${j}`)
  for (const j of seams.refused) options.debug?.(`open seam refused: ${j}`)
  const walledCut = seams.regions
  // the bodies the join made: the regions that were not among the cut's (a joined body is a new region)
  const joinedBodies = new Set(walledCut.filter((r) => !recut.includes(r)).map((r) => r.id))
  // v3.53.4: a single storey stands under the roof whose eaves its plan draws: where that line closes around the
  // building, the bodies are what the roof covers, not what a wall divides (`bodiesUnderTheEaves`)
  let roofExtent: RoofExtent | undefined
  let eavesPockets: BayPocket[] = []
  let built = walledCut
  const baseRaster = plans.length === 1 && !walledFirst ? options.raster(base.frame) : undefined
  if (baseRaster) {
    const eaves = bodiesUnderTheEaves(base, walledCut, baseRaster, frame.metresPerPixelX, frame.metresPerPixelY, (rect) => { const b = ringBoundsOf(ringOfRect(rect, frame)); return { x0: round6(b.x0), z0: round6(b.z0), x1: round6(b.x1), z1: round6(b.z1) } })
    options.debug?.(`eaves line ${base.frame.id}: ${eaves.extent.state}${eaves.extent.taken ? ' TAKEN' : ''}: ${eaves.extent.why}`)
    options.debug?.(`eaves line ${base.frame.id}: walled bodies ${walledCut.map((r, i) => `${i}:${r.id}[${r.rect.x0},${r.rect.y0},${r.rect.x1},${r.rect.y1}]${eaves.reading.beyond?.some((b) => b.body === i) ? ' BEYOND' : ''}`).join(' ')}; lines ${eaves.reading.lines.map((l) => `${l.axis}@${l.atPx}:${l.fromPx}..${l.toPx}${l.through ? ` through ${l.through.join(',')}` : ''}`).join(' ')}; roofed ${(eaves.reading.roofedRects ?? []).map((r) => `[${r.x0},${r.y0},${r.x1},${r.y1}]`).join(' ')}`)
    if (eaves.extent.taken) {
      built = eaves.regions
      roofExtent = eaves.extent
      eavesPockets = eaves.pockets
    } else if (eaves.extent.beyond) roofExtent = eaves.extent
  }
  if (walledFirst && walledFirst.demoted.length > 0) {
    const cellsAt = new Map(base.decomposition.cells.map((c) => [`${c.ix}:${c.iy}`, c]))
    const areaM2 = walledFirst.demoted.reduce((a, d) => {
      const cell = cellsAt.get(`${d.ix}:${d.iy}`)
      return a + (cell ? (cell.rect.x1 - cell.rect.x0) * (cell.rect.y1 - cell.rect.y0) * frame.metresPerPixelX * frame.metresPerPixelY : 0)
    }, 0)
    unresolved.push({
      id: stableId('gap', 'walled-first-demoted', { frameId: base.frame.id, cells: walledFirst.demoted.map((d) => `${d.ix}:${d.iy}`) }),
      what: `whether ${areaM2.toFixed(1)} m² of enclosed plan outside the walled bodies is built`,
      reason: `${walledFirst.demoted.length} enclosed cell${walledFirst.demoted.length === 1 ? ' belongs' : 's belong'} to no rectangle drawn at least ${Math.round(MIN_MASS_WALL_FRACTION * 100)}% in wall, so what closes them is line work — a terrace, a canopy or paving — and they are left out of the building`,
      status: 'AMBIGUOUS',
      frameIds: [base.frame.id],
    })
  }
  // --- storeys, and the alignment of each onto the base ---------------------
  const consideredOf = new Map<string, PlanAlignment[]>()
  const readingOf = new Map<string, PlanAlignmentReading>()
  for (const plan of plans) {
    const index = indices.get(plan.storey) ?? 0
    const isBase = plan.frame.id === base.frame.id
    let why = isBase ? `the plan the building's coordinates are taken from: ${base.extentWhy}` : ''
    let registeredFrom: string | undefined
    let confidence = isBase ? 0.9 : 0.4
    if (!isBase) {
      const reading = alignPlans(base, plan, options.plan?.alignByFitOnly ? { useStated: false } : {})
      const { best, considered } = reading
      if (best) {
        alignments.set(plan.frame.id, best)
        consideredOf.set(plan.frame.id, considered)
        readingOf.set(plan.frame.id, reading)
        registeredFrom = base.frame.id
        confidence = round6(Math.min(0.92, 0.35 + best.agreement * 0.6))
        why = `registered onto the plan below: ${best.why}`
      } else {
        why = 'this storey’s plan could not be registered onto the plan below'
        unresolved.push({
          id: stableId('gap', `align-${plan.storey.toLowerCase()}`, { frameId: plan.frame.id }),
          what: `where the ${plan.storey.toLowerCase()} storey sits over the storey below`,
          reason: 'no scaling of this plan puts its walls on the walls of the plan below',
          status: 'AMBIGUOUS',
          frameIds: [plan.frame.id, base.frame.id],
        })
      }
    }
    storeys.push({
      id: `storey-${index}`,
      index,
      frameIds: [plan.frame.id],
      footprintRegionIds: [],
      registeredFrom,
      confidence,
      why: why || 'read from this storey’s own plan',
    })
  }
  storeys.sort((a, b) => a.index - b.index)
  const baseStorey = storeys.find((s) => s.frameIds.includes(base.frame.id))
  if (!baseStorey) return { ...empty, base, frame }

  // --- the base storey's regions -------------------------------------------
  // 005Y-N2: a strip too thin to be a body, enclosed, between a walled body and the walls' own face, is that body's
  // front reaching its outer face; the pockets left between such strips are recesses in it (`bayStripsOf`).
  // A body outside the envelope the chains measure (an attached garage, a wing) has no chain stating where its walls
  // end; a side of it marked by a wall band alone is that wall's centre line, and the body reaches its outer face.
  // v3.53.6: only a body an open seam joined is moved onto its drawn wall (`toDrawnWall`): its side is this stage's own
  // product. A body the grid cut on a wall's inner face stays where 005Q's wall strip names it (N1a: named, never moved)
  const regionOf = (found: (typeof built)[number]) => {
    const faced = recoverFaces((options.plan?.faces === 'OUTER_FACE' && options.plan.frameId === base.frame.id) || reachesBeyond(found.rect, envelope.rect) ? toOuterFaces(found, built, base, options.plan?.usePierFaces) : found, built, base, baseChains, minCellPxOf(base))
    return joinedBodies.has(found.id) ? toDrawnWall(faced, found, built, base, (r) => Math.min((r.rect.x1 - r.rect.x0) * frame.metresPerPixelX, (r.rect.y1 - r.rect.y0) * frame.metresPerPixelY) >= minBodySpanM(exteriorM)) : faced
  }
  const strips = bayStripsOf(built.map(regionOf), base.decomposition, frame, minBodySpanM(exteriorM))
  for (const t of strips.traces) options.debug?.(t)
  for (const found of strips.regions) {
    const region = found
    const ring = ringOfRect(region.rect, frame)
    const wallEvidence = perimeterWallEvidence(region, base.decomposition, frame)
    options.debug?.(`region ${region.id} rect ${JSON.stringify(region.rect)} walled ${wallEvidence.fraction}`)
    // A body is enclosed by WALL. A region the flood fill could not reach but
    // whose boundary is almost all line work is a paved area, a canopy, an
    // annotation box or a piece of landscaping that happens to be drawn
    // closed — and building it would put a room where the drawing has none.
    if (wallEvidence.fraction < MIN_MASS_WALL_FRACTION) {
      unresolved.push({
        id: stableId('gap', `unwalled-${region.id}`, { frameId: base.frame.id, region: region.id }),
        what: `whether the ${(ringArea(ring)).toFixed(1)} m² region at ${ringBoundsOf(ring).x0.toFixed(2)}, ${ringBoundsOf(ring).z0.toFixed(2)} is part of the building`,
        reason: `only ${Math.round(wallEvidence.fraction * 100)}% of its perimeter is drawn as wall, so what encloses it is line work rather than construction`,
        status: 'AMBIGUOUS',
        frameIds: [base.frame.id],
      })
      continue
    }
    const span = ringBoundsOf(ring)
    const narrow = Math.min(span.x1 - span.x0, span.z1 - span.z0)
    // N7-COUNCIL-FIX-02: the body's own outer faces, when they are drawn otherwise than the house's
    const ownWall = bodyWallThickness(base.bands, region.rect, strips.regions.filter((o) => o !== found).map((o) => o.rect), frame.metresPerPixelX, frame.metresPerPixelY, base.wallPx, houseWall)
    const bodyM = ownWall?.m ?? exteriorM
    // on a plan cut on its outline only: the long-band box's plans are massed as they always were (005C post-review)
    if (base.decomposition.envelope?.outline && narrow < minBodySpanM(bodyM)) {
      unresolved.push({
        id: stableId('gap', `sliver-${region.id}`, { frameId: base.frame.id, region: region.id }),
        what: `whether the ${ringArea(ring).toFixed(2)} m² strip at ${span.x0.toFixed(2)}, ${span.z0.toFixed(2)} is part of the building`,
        reason: `it is ${narrow.toFixed(2)} m across, less than the ${minBodySpanM(bodyM).toFixed(2)} m two ${bodyM.toFixed(2)} m walls and a room between them need (${ownWall ? ownWall.why : `the house's exterior wall, ${houseWall.source === 'EXTERIOR_FACE_BANDS' ? 'read off its outer faces' : houseWall.why}`}): a wall's thickness, a step between outer faces or a pier, not a body`,
        status: 'AMBIGUOUS',
        frameIds: [base.frame.id],
      })
      continue
    }
    const id = `footprint-${baseStorey.index}-${region.id}`
    if (ownWall) bodyWalls[id] = ownWall
    footprintRegions.push({
      id,
      storeyId: baseStorey.id,
      kind: 'BUILT',
      ring,
      areaM2: round6(ringArea(ring)),
      frameId: base.frame.id,
      pixelRect: region.rect,
      wallEvidence,
      observationIds: [],
      evidenceIds: chainEvidenceFor(base, region.rect, options.metrics),
      confidence: round6(Math.min(0.95, region.confidence * (0.6 + 0.4 * wallEvidence.fraction))),
      why: `${region.why}; ${Math.round(wallEvidence.fraction * 100)}% of its perimeter is drawn as wall`,
    })
    baseStorey.footprintRegionIds.push(id)
    traces.push({
      id: stableId('trace', id, { id }),
      itemId: id,
      what: 'a walled region of the base plan',
      frameId: base.frame.id,
      pixelRect: region.rect,
      observationIds: [],
      evidenceIds: chainEvidenceFor(base, region.rect, options.metrics),
      why: `cut from the plan between grid lines the dimension chains and wall bands agree on: ${region.why}`,
    })
  }

  // --- the zones the chains measure beyond the walls ------------------------
  // 005Q (N1): a strip that is the building's own exterior wall, left outside by the face the body was cut on, stays on
  // the record as the dimensioned strip it is (the frame and the front plane are measured to it), and the face it leaves
  // open is named: no recess, no return and no terrace floor is read in it (`v2/reconstruct-v2.ts`, by this gap).
  const wallStrips = wallStripsOf(base, envelope.rect)
  for (const zone of zonesOutsideEnvelope(base, envelope.rect, frame)) {
    footprintRegions.push({ ...zone, storeyId: baseStorey.id })
    baseStorey.footprintRegionIds.push(zone.id)
  }
  for (const w of wallStrips) unresolved.push(w.gap)

  // --- masses ---------------------------------------------------------------
  const massOf = (region: FootprintRegionHypothesis, id: string): MassHypothesis => {
    const bounds = ringBoundsOf(region.ring)
    const spanX = ladderX.span(region.pixelRect.x0, region.pixelRect.x1)
    const spanZ = ladderZ.span(region.pixelRect.y0, region.pixelRect.y1)
    const spread = (sp: AxisSpan): number => (sp.stated ? (sp.agreed > 1 ? 0.01 : 0.02) : wallM / 2)
    // A span stated by a chain the resolver re-read at another scale was not printed as used: DERIVED, not MEASURED.
    const reread = (sp: AxisSpan): boolean => sp.evidenceIds.some((e) => options.plan?.rereadEvidenceIds.has(e) === true)
    const basisOf = (sp: AxisSpan): LayoutQuantity['basis'] => (sp.stated ? (reread(sp) ? 'DERIVED' : 'MEASURED') : 'SCALED')
    // 005Q (N1): a side of this body on the inner face of a wall the chains state the outer face of: the span across it
    // measures the wrong pair of faces, so it is not MEASURED, and the body says which face it leaves open
    const open = wallStrips.filter((w) => w.backOn(region.pixelRect))
    const openX = open.some((w) => w.side === 'MIN_X' || w.side === 'MAX_X')
    const openZ = open.some((w) => w.side === 'MIN_Z' || w.side === 'MAX_Z')
    const facesWhy = open.length > 0 ? `; its ${open.map((w) => w.sideName).join(' and ')} side${open.length === 1 ? '' : 's'} stand${open.length === 1 ? 's' : ''} on a wall's inner face (${open.map((w) => w.gap.id).join(', ')})` : ''
    const basisX = openX && basisOf(spanX) === 'MEASURED' ? 'DERIVED' : basisOf(spanX)
    const basisZ = openZ && basisOf(spanZ) === 'MEASURED' ? 'DERIVED' : basisOf(spanZ)
    return {
      id,
      role: 'UNKNOWN',
      ring: region.ring,
      footprintRegionIds: [region.id],
      storeySpan: { fromIndex: baseStorey.index, toIndex: baseStorey.index, storeyIds: [baseStorey.id] },
      facadePlaneIds: [],
      widthM: quantity(bounds.x1 - bounds.x0, bounds.x1 - bounds.x0 - spread(spanX), bounds.x1 - bounds.x0 + spread(spanX), 'm', basisX, spanX.evidenceIds.length > 0 ? spanX.evidenceIds : region.evidenceIds, `the distance between the outer faces of this body’s own walls: ${spanX.why}${openX ? '; one of them is a wall’s inner face' : ''}`),
      depthM: quantity(bounds.z1 - bounds.z0, bounds.z1 - bounds.z0 - spread(spanZ), bounds.z1 - bounds.z0 + spread(spanZ), 'm', basisZ, spanZ.evidenceIds.length > 0 ? spanZ.evidenceIds : region.evidenceIds, `the distance between the outer faces of this body’s own walls: ${spanZ.why}${openZ ? '; one of them is a wall’s inner face' : ''}`),
      observationIds: [],
      evidenceIds: region.evidenceIds,
      confidence: region.confidence,
      why: `a region of the base plan enclosed by its own walls: ${region.why}${facesWhy}`,
    }
  }
  for (const region of footprintRegions.filter((r) => r.storeyId === baseStorey.id && r.kind === 'BUILT')) masses.push(massOf(region, `mass-${masses.length}`))

  // --- how far up each mass goes (005L): the storey-support relation --------
  //
  // Registration says where another storey's plan sits; it does not say which body below carries it. Each walled
  // region of that plan is put on the plan below and weighed against every body there, and a body reaches that
  // storey only where a region stands on it over at least a room's span on both axes. Not where the plan's
  // bounding box happens to cover half of it: an envelope takes in a terrace, a void, an eave line, and on a sheet
  // with a mark beside the plan the mark — and an inset storey over a large house covers less than half of it and is
  // still carried by it entirely.
  const minSpanM = minBodySpanM(exteriorM)
  const tolM = round6(Math.max(wallM, tolerancePx * Math.max(frame.metresPerPixelX, frame.metresPerPixelY)))
  // the registration's own jitter: half a wall of the plan below (`tolerancePx`), in metres
  const jitterM = round6(tolerancePx * Math.max(frame.metresPerPixelX, frame.metresPerPixelY))
  const storeyOfPlan = (p: PlanReading): StoreyLayoutHypothesis | undefined => storeys.find((s) => s.frameIds.includes(p.frame.id))
  // Outward from the base (council A5L-6): a storey is decided after the one between it and the base, so a body
  // reaches it only through that one. Plans at the same distance keep their reading order (lowest first).
  const outward = plans
    .map((p, order) => ({ p, order, distance: Math.abs((storeyOfPlan(p)?.index ?? baseStorey.index) - baseStorey.index) }))
    .sort((a, b) => a.distance - b.distance || a.order - b.order)
    .map((x) => x.p)
  for (const plan of outward) {
    if (plan.frame.id === base.frame.id) continue
    const storey = storeyOfPlan(plan)
    if (!storey) continue
    const alignment = alignments.get(plan.frame.id)
    const below = storey.index < baseStorey.index
    if (!alignment) {
      storeyRegistrations.push({ frameId: plan.frame.id, storeyId: storey.id, storeyIndex: storey.index, declaredRole: plan.frame.roles.storey, candidates: 0, decision: 'NOT_REGISTERED', regions: [], relations: [], why: 'no placement of this plan puts its walls on the walls of the plan below' })
      continue
    }
    const reading = readingOf.get(plan.frame.id)
    const considered = consideredOf.get(plan.frame.id) ?? [alignment]
    const bodies = upperBodiesOf(plan)
    const outcome = (a: PlanAlignment) => storeySupportOf(bodies, a, { frame, masses, storey, plan, minSpanM, tolM, jitterM, below })
    const chosen = outcome(alignment)
    const standsOn = (o: SupportOutcome): string[] => [...o.supported.keys()].sort()
    // Two footprints whose sides lie within two of the bands a side is snapped by of each other are one reading: each
    // reading's side is within a band of where the wall is, so two readings of one storey can differ by two.
    const sameTol = round6(2 * (jitterM + plan.wallPx * alignment.scale * Math.max(frame.metresPerPixelX, frame.metresPerPixelY)))
    // The rival is the best placement that stands this storey on other bodies, or on the same ones materially
    // differently. A placement that lands the plan on the same walls by another route is the same reading. Where the
    // printed scale was held against a fit at another scale, the rivals are the other placements at the printed scale:
    // the walls have already been heard against the fit. Likewise where the outline was laid on a body below against a
    // fit that does not (N8-02A), the rivals are the other placements that lay it on a body.
    const atChosenScale = (c: PlanAlignment): boolean => Math.abs(c.scale / alignment.scale - 1) <= WALL_PAIR_SCALE_AGREEMENT
    const rivals = considered
      .slice(1)
      .filter((c) => (reading?.held?.by === 'PRINTED_SCALE' ? atChosenScale(c) : reading?.outline ? reading.outline.coincident.includes(c) : true) && alignment.score - c.score < STOREY_RIVAL_WINDOW)
      .slice(0, STOREY_RIVALS_WEIGHED)
    const weighed = rivals.map((c) => ({ c, o: outcome(c) }))
    const rival = weighed.find((r) => !sameSupport(chosen, r.o, sameTol))
    const margin = round6(alignment.score - (rival?.c.score ?? considered[1]?.score ?? 0))
    // How finely the walls tell placements apart (council A5L-7): two placements nearer than that are a tie.
    const tie = Math.max(STOREY_TIE, reading?.resolution ?? 0)
    if (considered.length > 1) {
      alternatives.push({
        id: stableId('alternative', `storey-${plan.storey.toLowerCase()}`, { frameId: plan.frame.id }),
        what: `which part of the building below the ${plan.storey.toLowerCase()} storey plan sits over`,
        members: considered.slice(0, 4).map((c) => ({ id: c.targetId, score: c.score, summary: c.why })),
        chosenId: alignment.targetId,
        margin,
        why: rival ? `the walls of this plan land on the walls below better under this placement than under any that stands the storey on other bodies` : 'every placement weighed stands the storey on the same bodies',
      })
    }
    const record: StoreyRegistration = {
      frameId: plan.frame.id,
      storeyId: storey.id,
      storeyIndex: storey.index,
      declaredRole: plan.frame.roles.storey,
      candidates: considered.length,
      chosen: { targetId: alignment.targetId, scale: alignment.scale, offsetX: alignment.offsetX, offsetY: alignment.offsetY, agreement: alignment.agreement, score: alignment.score, stated: alignment.stated },
      ...(rival ? { rival: { targetId: rival.c.targetId, scale: rival.c.scale, offsetX: rival.c.offsetX, offsetY: rival.c.offsetY, score: rival.c.score, masses: standsOn(rival.o) } } : {}),
      margin,
      resolution: round6(tie),
      scaleBasis: (() => {
        const corroborated = considered.some((c) => c !== alignment && (c.basis === 'WALL_PAIRS' || c.basis === 'PRINTED_SCALE' || c.basis === 'STATED') && Math.abs(c.scale / alignment.scale - 1) <= WALL_PAIR_SCALE_AGREEMENT)
        return {
          basis: alignment.basis,
          corroborated: alignment.basis !== 'SAME_PIXEL_SCALE' || corroborated,
          why:
            alignment.basis === 'SAME_PIXEL_SCALE'
              ? corroborated
                ? 'placed at the plan below’s own pixel scale, which facade walls paired on both axes or a printed scale agree with'
                : 'placed at the plan below’s own pixel scale on the assumption that the two sheets were exported at one scale: no printed scale and no facade wall pair states it'
              : `placed by ${alignment.basis.toLowerCase().replace(/_/g, ' ')}`,
        }
      })(),
      ...(reading?.printedScale ? { printedScale: { k: reading.printedScale.k, sharesAgainstFit: reading.printedScale.sharesAgainstFit, bodyInsideBelow: reading.printedScale.bodyInsideBelow, outcome: reading.printedScale.outcome } } : {}),
      decision: 'STACKED',
      regions: chosen.regions,
      relations: chosen.relations,
      why: '',
    }
    storeyRegistrations.push(record)
    // A reading the drawings state, held against a placement the walls fit better (council A5L-1, A5L-11), is said on
    // the record: the fit it was held against, and whether that fit stands the storey elsewhere (a side moves by more
    // than one band — two places, not two jittered readings of one). It is not a conflict: a storey set back from the
    // walls below shares less wall where it is than shifted flush to them, so every correctly stated set-back is held
    // against a better fit; the walls alone do not tell a misread statement from a true one.
    if (reading?.held) {
      const over = outcome(reading.held.over)
      const o = reading.held.over
      record.held = { by: reading.held.by, over: { targetId: o.targetId, scale: o.scale, offsetX: o.offsetX, offsetY: o.offsetY, score: o.score, masses: standsOn(over) }, standsElsewhere: !sameSupport(chosen, over, sameTol / 2) }
    }
    // A disagreement about which bodies the storey stands on is §6's question, the one that decides whether a
    // one-storey garage gains an upper ring. Two placements nearer than the walls can tell apart are not decided by
    // the walls at all, and taking the first would be taking whichever was enumerated first: the storey is left
    // standing on nothing, and said so. A held statement is not tied with the fit it was held against.
    const held = alignment.stated && !!rival && !rival.c.stated
    if (rival && margin <= tie && !held) {
      const a = standsOn(chosen)
      const b = standsOn(rival.o)
      const sameBodies = a.join(',') === b.join(',')
      record.decision = 'AMBIGUOUS'
      record.why = sameBodies
        ? `two placements stand it on the same bodies (${a.join(', ')}) over different footprints, nearer in score (${margin.toFixed(4)}) than the walls can tell apart (${tie.toFixed(4)})`
        : `two placements stand it on different bodies (${a.join(', ') || 'none'} against ${b.join(', ') || 'none'}), nearer in score (${margin.toFixed(4)}) than the walls can tell apart (${tie.toFixed(4)})`
      conflicts.push({ id: stableId('conflict', `storey-${plan.storey.toLowerCase()}`, { frameId: plan.frame.id }), kind: 'STOREY_COVERAGE_DISAGREES', what: `the ${plan.storey.toLowerCase()} storey plan fits two places on the plan below equally well, ${sameBodies ? 'over different footprints' : 'standing on different bodies'}`, itemIds: [...new Set([...a, ...b])].sort(), evidenceIds: [], magnitude: margin, unit: 'none' })
      unresolved.push({ id: stableId('gap', `support-${storey.index}`, { frameId: plan.frame.id }), what: `which body the ${plan.storey.toLowerCase()} storey stands on`, reason: record.why, status: 'AMBIGUOUS', frameIds: [plan.frame.id, base.frame.id] })
      continue
    }
    // In a near tie, a body only the better placement stands the storey on is not decided by the walls either (council
    // D5L-7): §6 answers it no. The storey is built over the bodies both readings agree on; the disputed one is named.
    const disputed = new Set<string>()
    // A near reading that only ADDS bodies — the garage under the storey as well — leaves the chosen reading the
    // conservative one (§6): it is on the record as an alternative, and no conflict. One that drops a body, or stands
    // on the same bodies over another footprint, disputes the chosen reading.
    const onlyAdds = !!rival && standsOn(chosen).every((id) => rival.o.supported.has(id)) && sameSupport({ ...chosen, supported: chosen.supported }, { ...rival.o, supported: new Map([...rival.o.supported].filter(([id]) => chosen.supported.has(id))) }, sameTol)
    if (rival && margin < STOREY_RIVAL_WINDOW && !held && !onlyAdds) {
      conflicts.push({
        id: stableId('conflict', `storey-${plan.storey.toLowerCase()}`, { frameId: plan.frame.id }),
        kind: 'STOREY_COVERAGE_DISAGREES',
        what: `the ${plan.storey.toLowerCase()} storey plan fits ${alignment.targetId} and ${rival.c.targetId} almost equally well, standing on ${standsOn(chosen).join(', ') || 'nothing'} against ${standsOn(rival.o).join(', ') || 'nothing'}`,
        itemIds: [...new Set([...standsOn(chosen), ...standsOn(rival.o)])].sort(),
        evidenceIds: [],
        magnitude: margin,
        unit: 'none',
      })
      // the rival that stands it on other bodies, where it stands it on some: one that stands it on none puts the plan
      // nowhere, which is no answer to which body carries it
      if (rival.o.supported.size > 0) for (const id of standsOn(chosen)) if (!rival.o.supported.has(id)) disputed.add(id)
    }
    // A storey BELOW the plan the building is measured from is the other way round: its bodies are what the base's
    // bodies stand on. Where that lower plan is the GROUND plan and the base an upper one — a ground plan the chains
    // could not scale, an upper plan taken as the base — a body of it beyond every body of the base is a part of the
    // building the base plan does not draw (a garage beside an upper floor), and stacking the rest under the base would
    // build the house without it: the storey is left unstacked and the hole named. A basement below the ground plan
    // that reaches past it (under a terrace) is an ordinary basement (council A5L-5): built where it stands under the
    // house, its excess named.
    // Its walls count as well as its walled regions: a body the flood fill took for outside (a garage behind a door
    // as wide as its front) is still walled, and its walls are on the plan.
    const guard = below && plan.storey === 'GROUND'
    const exceeds = guard ? chosen.regions.filter((r) => r.body && (r.overhang === 'BEYOND_TOLERANCE' || r.overhang === 'UNSUPPORTED')).map((r) => `${r.regionId} by ${r.unsupportedM2.toFixed(1)} m²`) : []
    const walls = guard ? wallsBeyond(plan, alignment, frame, masses, round6(jitterM + plan.wallPx * alignment.scale * Math.max(frame.metresPerPixelX, frame.metresPerPixelY))) : 0
    if (walls > 0) exceeds.push(`its walls by ${walls.toFixed(1)} m²`)
    if (exceeds.length > 0) {
      record.decision = 'NO_SUPPORT'
      record.why = `this lower storey reaches past every body of the plan the building is measured from: ${exceeds.join(', ')}`
      unresolved.push({ id: stableId('gap', `lower-exceeds-${storey.index}`, { frameId: plan.frame.id }), what: `the bodies of the ${plan.storey.toLowerCase()} storey that the ${base.storey.toLowerCase()} plan does not draw`, reason: `${record.why}: the base plan does not hold the whole building, and the storey below is not stacked under part of it`, status: 'MISSING', frameIds: [plan.frame.id, base.frame.id] })
      continue
    }
    // Contiguity (council A5L-6): a body reaches this storey only through the storey between it and the base.
    const adjacent = below ? storey.index + 1 : storey.index - 1
    const cut = new Set<string>()
    for (const id of chosen.supported.keys()) {
      const mass = masses.find((m) => m.id === id)
      if (!mass) continue
      const reachesAdjacent = below ? mass.storeySpan.fromIndex <= adjacent : mass.storeySpan.toIndex >= adjacent
      if (!reachesAdjacent) cut.add(id)
    }
    const kept = [...chosen.supported.keys()].filter((id) => !disputed.has(id) && !cut.has(id)).sort()
    for (const id of [...disputed].sort())
      unresolved.push({ id: stableId('gap', `support-disputed-${storey.index}-${id}`, { frameId: plan.frame.id, mass: id }), what: `whether the ${plan.storey.toLowerCase()} storey stands on ${id}`, reason: `a placement nearly as good as the chosen one (within ${STOREY_RIVAL_WINDOW}) does not stand the storey on it; the walls do not decide, and the body is not given the storey`, status: 'AMBIGUOUS', frameIds: [plan.frame.id, base.frame.id] })
    for (const id of [...cut].sort())
      unresolved.push({ id: stableId('gap', `support-gap-${storey.index}-${id}`, { frameId: plan.frame.id, mass: id }), what: `the ${plan.storey.toLowerCase()} storey over ${id}`, reason: `its walled region stands on ${id}, but the storey between it and the base does not reach that body: a storey is not built over a storey that is not there`, status: 'AMBIGUOUS', frameIds: [plan.frame.id, base.frame.id] })
    if (kept.length === 0) {
      record.decision = chosen.supported.size === 0 ? 'NO_SUPPORT' : 'AMBIGUOUS'
      record.why = chosen.supported.size === 0 ? 'none of its walled regions stands on a body below over a room’s span' : `every body it stands on is disputed by a near placement or not reached by the storey between: ${[...disputed, ...cut].sort().join(', ')}`
      if (chosen.supported.size === 0) unresolved.push({ id: stableId('gap', `coverage-${storey.index}`, { frameId: plan.frame.id }), what: `which body the ${plan.storey.toLowerCase()} storey stands on`, reason: `once registered, none of its ${chosen.regions.filter((r) => r.body).length} walled region${chosen.regions.filter((r) => r.body).length === 1 ? '' : 's'} stands on a body found on the plan below over the ${minSpanM.toFixed(2)} m a room needs on both axes`, status: 'AMBIGUOUS', frameIds: [plan.frame.id] })
      continue
    }
    record.why = `stands on ${kept.join(', ')}${disputed.size + cut.size > 0 ? `; not on ${[...disputed, ...cut].sort().join(', ')}, which the walls do not decide or the storey between does not reach` : ''}`
    for (const mass of masses) {
      if (!kept.includes(mass.id)) continue
      const pieces = chosen.supported.get(mass.id)
      if (!pieces) continue
      pieces.forEach((piece, k) => {
        const id = k === 0 ? `footprint-${storey.index}-${mass.id}` : `footprint-${storey.index}-${mass.id}-${k}`
        const ring = rectangleRing(piece.x0, piece.z0, piece.x1, piece.z1)
        const region = chosen.regions.find((r) => r.regionId === piece.regionId)
        const relation = chosen.relations.find((r) => r.upperRegionId === piece.regionId && r.lowerMassId === mass.id)
        footprintRegions.push({
          id,
          storeyId: storey.id,
          kind: 'BUILT',
          ring,
          areaM2: round6(ringArea(ring)),
          frameId: plan.frame.id,
          pixelRect: region?.pixelRect ?? plan.extent,
          wallEvidence: { perimeterM: round6(2 * (piece.x1 - piece.x0 + piece.z1 - piece.z0)), walledM: round6(2 * (piece.x1 - piece.x0 + piece.z1 - piece.z0) * (region?.wallFraction ?? 0)), fraction: round6(region?.wallFraction ?? 0) },
          observationIds: [],
          evidenceIds: [],
          confidence: round6(Math.min(0.9, storey.confidence * (0.7 + 0.3 * (relation?.upperSupportedShare ?? 0)))),
          why: relation?.why ?? `the ${plan.storey.toLowerCase()} storey stands on this body`,
        })
        storey.footprintRegionIds.push(id)
        mass.footprintRegionIds.push(id)
        traces.push({ id: stableId('trace', id, { id }), itemId: id, what: `the ${plan.storey.toLowerCase()} storey over this body`, frameId: plan.frame.id, pixelRect: region?.pixelRect ?? plan.extent, observationIds: [], evidenceIds: [], why: `${alignment.why}; ${relation?.why ?? ''}` })
      })
      mass.storeySpan = {
        fromIndex: Math.min(mass.storeySpan.fromIndex, storey.index),
        toIndex: Math.max(mass.storeySpan.toIndex, storey.index),
        storeyIds: [...new Set([...mass.storeySpan.storeyIds, storey.id])],
      }
    }
    // What stands on nothing is not clipped away in silence: a part of a walled region beyond every body by more than
    // a wall's band from its edge is an overhang the plans state and nothing here can carry — above the base, a part
    // of a storey no body carries; below it, a part of a basement no body stands over.
    for (const region of chosen.regions.filter((r) => r.overhang === 'BEYOND_TOLERANCE' || r.overhang === 'UNSUPPORTED')) {
      unresolved.push({
        id: stableId('gap', `overhang-${storey.index}-${region.regionId}`, { frameId: plan.frame.id, region: region.regionId }),
        what: below ? `what stands over ${region.unsupportedM2.toFixed(1)} m² of the ${plan.storey.toLowerCase()} storey's walled region ${region.regionId}` : `what carries ${region.unsupportedM2.toFixed(1)} m² of the ${plan.storey.toLowerCase()} storey's walled region ${region.regionId}`,
        reason:
          region.overhang === 'UNSUPPORTED'
            ? `registered onto the plan below, it stands on no body there over a room’s span, or most of it on none; it is not built`
            : below
              ? `registered under the plan above, it reaches past every body there by more than a wall's band; the part under a body is built and the rest is not`
              : `registered onto the plan below, it reaches past every body there by more than a wall's band; the part over a body is built and the rest is not, and no column or beam is invented to carry it`,
        status: 'AMBIGUOUS',
        frameIds: [plan.frame.id, base.frame.id],
      })
      if (region.overhang === 'BEYOND_TOLERANCE') {
        conflicts.push({ id: stableId('conflict', `overhang-${storey.index}-${region.regionId}`, { frameId: plan.frame.id, region: region.regionId }), kind: 'STOREY_COVERAGE_DISAGREES', what: `the ${plan.storey.toLowerCase()} storey's walled region ${region.regionId} ${below ? 'reaches past the bodies above' : 'overhangs the bodies below'} by ${region.unsupportedM2.toFixed(1)} m²`, itemIds: [region.regionId], evidenceIds: [], magnitude: round6(region.unsupportedM2), unit: 'none' })
      }
    }
  }

  // --- N7-COUNCIL-FIX-03 (Council C-1): a body the storey above stops short of, on a wall --------------------
  const seamSplits = splitAtUpperSeams({ base, frame, baseStorey, masses, footprintRegions, traces, minSpanM, tolM, massOf })
  for (const t of seamSplits) options.debug?.(`seam split ${t.massId} -> ${t.newMassId} at ${t.axis} ${t.atM}: ${t.why}`)

  // --- roles, attachments and facades --------------------------------------
  assignRoles(masses, !!base.decomposition.envelope?.outline)
  attachments.push(...attachmentsBetween(masses, wallM))
  facadePlanes.push(...facadesOf(masses, storeys, wallM))
  for (const plane of facadePlanes) {
    const mass = masses.find((m) => m.id === plane.massId)
    if (mass) mass.facadePlaneIds.push(plane.id)
  }
  for (const found of [...recessesOf(base, frame, masses, baseStorey, options.metrics), ...pocketRecesses([...strips.pockets, ...eavesPockets], base, frame, masses, baseStorey, options.metrics)]) {
    footprintRegions.push(found.region)
    baseStorey.footprintRegionIds.push(found.region.id)
    recesses.push(found.recess)
    traces.push({
      id: stableId('trace', found.region.id, { id: found.region.id }),
      itemId: found.recess.id,
      what: 'a pocket the building wraps but does not enclose',
      frameId: base.frame.id,
      pixelRect: found.region.pixelRect,
      observationIds: [],
      evidenceIds: found.region.evidenceIds,
      why: found.recess.why,
    })
  }

  return { plans, base, frame, alignments, storeys, footprintRegions, masses, attachments, facadePlanes, recesses, alternatives, conflicts, unresolved, traces, skippedPlans, storeyRegistrations, wallThickness: { house: houseWall, bodies: bodyWalls }, seamSplits, ...(roofExtent ? { roofExtent } : {}) }
}

/** N7-COUNCIL-FIX-03: a base-storey body cut in two on a wall where the storeys above it stop. */
export type SeamSplit = { massId: string; newMassId: string; axis: 'X' | 'Z'; atM: number; keptM: number; splitM: number; why: string }

/**
 * N7-COUNCIL-FIX-03 (Council C-1): a body of the base plan the storeys above stand on only in part, where the part they
 * leave is behind a wall the base plan draws right across the body, is two bodies: the house, and a one-storey garage
 * or wing against it with a roof of its own.
 *
 * The decomposition merges every enclosed cell it can into the largest rectangle (`mergeRegions`); a garage as deep as
 * the house, flush with both its faces, is one rectangle with it, and nothing on the ground plan alone tells them apart
 * (`facadeSeams` needs an outside face on the line). The storey above does: it stops on that line. Cut there only when
 * (a) every storey above the base that stands on the body stops within the registration's tolerance of one grid line of
 * the base plan, (b) that line crosses the whole body as continuous wall (`facadeSeams`' test: band over half of each
 * edge, shut over nine tenths with its doors), and (c) what is left beyond it holds two walls and a room. A part of
 * the storey's footprint beyond the line, or a line drawn as anything less than a wall, leaves the body whole.
 */
function splitAtUpperSeams(input: {
  base: PlanReading
  frame: WorldFrame
  baseStorey: StoreyLayoutHypothesis
  masses: MassHypothesis[]
  footprintRegions: FootprintRegionHypothesis[]
  traces: LayoutTrace[]
  minSpanM: number
  tolM: number
  massOf: (region: FootprintRegionHypothesis, id: string) => MassHypothesis
}): SeamSplit[] {
  const { base, frame, baseStorey, masses, footprintRegions, traces, minSpanM, tolM, massOf } = input
  const d = base.decomposition
  const nx = d.linesX.length - 1
  const ny = d.linesY.length - 1
  const cellAt = new Map(d.cells.map((c) => [`${c.ix}:${c.iy}`, c]))
  const continuous = (e: { wall: number; closure: number } | undefined): boolean => e !== undefined && e.wall >= 0.5 && e.closure >= 0.9
  const out: SeamSplit[] = []
  for (const mass of [...masses]) {
    if (mass.storeySpan.fromIndex !== baseStorey.index || mass.storeySpan.toIndex <= baseStorey.index) continue
    const own = footprintRegions.find((r) => r.id === mass.footprintRegionIds[0])
    if (!own || own.storeyId !== baseStorey.id) continue
    const upper = footprintRegions.filter((r) => r.kind === 'BUILT' && r.storeyId !== baseStorey.id && mass.footprintRegionIds.includes(r.id)).map((r) => ringBoundsOf(r.ring))
    if (upper.length === 0) continue
    const u = { x0: Math.min(...upper.map((b) => b.x0)), x1: Math.max(...upper.map((b) => b.x1)), z0: Math.min(...upper.map((b) => b.z0)), z1: Math.max(...upper.map((b) => b.z1)) }
    const b = ringBoundsOf(own.ring)
    const px = own.pixelRect
    // the cut candidates: a side of the body the storeys above stop short of by a body's span or more
    type Cut = { axis: 'X' | 'Z'; keep: 'LOW' | 'HIGH'; atM: number }
    const cuts: Cut[] = []
    if (b.x1 - u.x1 >= minSpanM) cuts.push({ axis: 'X', keep: 'LOW', atM: u.x1 })
    if (u.x0 - b.x0 >= minSpanM) cuts.push({ axis: 'X', keep: 'HIGH', atM: u.x0 })
    if (b.z1 - u.z1 >= minSpanM) cuts.push({ axis: 'Z', keep: 'LOW', atM: u.z1 })
    if (u.z0 - b.z0 >= minSpanM) cuts.push({ axis: 'Z', keep: 'HIGH', atM: u.z0 })
    for (const cut of cuts.slice(0, 1)) {
      const lines = cut.axis === 'X' ? d.linesX : d.linesY
      const toM = (p: number): number => (cut.axis === 'X' ? (frame.x ?? ((q: number) => (q - frame.originPx.x) * frame.metresPerPixelX))(p) : (frame.z ?? ((q: number) => (q - frame.originPx.y) * frame.metresPerPixelY))(p))
      const lo = cut.axis === 'X' ? px.x0 : px.y0
      const hi = cut.axis === 'X' ? px.x1 : px.y1
      const k = lines.findIndex((l) => l.px > lo + 1 && l.px < hi - 1 && Math.abs(toM(l.px) - cut.atM) <= tolM)
      if (k < 0) continue
      const linePx = lines[k].px
      // (b): every edge on the line inside the body is continuous wall
      const across = cut.axis === 'X' ? d.linesY : d.linesX
      const a0 = cut.axis === 'X' ? px.y0 : px.x0
      const a1 = cut.axis === 'X' ? px.y1 : px.x1
      let edges = 0
      let walled = 0
      for (let j = 0; j < (cut.axis === 'X' ? ny : nx); j += 1) {
        const mid = (across[j].px + across[j + 1].px) / 2
        if (mid < a0 || mid > a1) continue
        edges += 1
        const cell = cut.axis === 'X' ? cellAt.get(`${k}:${j}`) : cellAt.get(`${j}:${k}`)
        if (k < (cut.axis === 'X' ? nx : ny) && continuous(cell?.edges[cut.axis === 'X' ? 3 : 0])) walled += 1
      }
      if (edges === 0 || walled < edges) continue
      const keptRect = { ...px }
      const splitRect = { ...px }
      if (cut.axis === 'X') {
        if (cut.keep === 'LOW') { keptRect.x1 = linePx; splitRect.x0 = linePx } else { keptRect.x0 = linePx; splitRect.x1 = linePx }
      } else if (cut.keep === 'LOW') { keptRect.y1 = linePx; splitRect.y0 = linePx } else { keptRect.y0 = linePx; splitRect.y1 = linePx }
      const keptRing = ringOfRect(keptRect, frame)
      const splitRing = ringOfRect(splitRect, frame)
      const kb = ringBoundsOf(keptRing)
      const sb = ringBoundsOf(splitRing)
      if (Math.min(sb.x1 - sb.x0, sb.z1 - sb.z0) < minSpanM || Math.min(kb.x1 - kb.x0, kb.z1 - kb.z0) < minSpanM) continue
      const atM = round6(toM(linePx))
      const why = `the storey${upper.length === 1 ? '' : 's'} above stand${upper.length === 1 ? 's' : ''} on this body only to ${cut.axis === 'X' ? 'x' : 'z'} = ${atM.toFixed(2)} m, where the base plan draws a continuous wall right across it (${edges} edge${edges === 1 ? '' : 's'} of wall band): beyond it is a one-storey body of its own against the house, not more of the house`
      const splitRegion: FootprintRegionHypothesis = { ...own, id: `${own.id}-seam`, ring: splitRing, areaM2: round6(ringArea(splitRing)), pixelRect: splitRect, why: `${own.why}; ${why}` }
      Object.assign(own, { ring: keptRing, areaM2: round6(ringArea(keptRing)), pixelRect: keptRect })
      footprintRegions.push(splitRegion)
      baseStorey.footprintRegionIds.push(splitRegion.id)
      const kept = massOf(own, mass.id)
      Object.assign(mass, { ring: kept.ring, widthM: kept.widthM, depthM: kept.depthM, why: `${kept.why}; cut on the wall the storeys above stop at` })
      const added = massOf(splitRegion, `mass-${masses.length}`)
      masses.push(added)
      traces.push({ id: stableId('trace', `seam-${splitRegion.id}`, { id: splitRegion.id }), itemId: added.id, what: 'a body cut from another on the wall the storeys above stop at', frameId: base.frame.id, pixelRect: splitRect, observationIds: [], evidenceIds: [], why })
      out.push({ massId: mass.id, newMassId: added.id, axis: cut.axis, atM, keptM: round6(cut.axis === 'X' ? kb.x1 - kb.x0 : kb.z1 - kb.z0), splitM: round6(cut.axis === 'X' ? sb.x1 - sb.x0 : sb.z1 - sb.z0), why })
    }
  }
  return out
}

// ---------------------------------------------------------------------------
// 4. the pieces the layout is assembled from
// ---------------------------------------------------------------------------

/**
 * The metric evidence behind a region's boundaries.
 *
 * A region's edges are grid lines, and a grid line the chains support carries
 * the ids of the chain segments that supported it. This is the §5 requirement
 * that every accepted exterior segment is traceable to source coordinates,
 * satisfied by carrying the ids rather than by promising to.
 */
function chainEvidenceFor(plan: PlanReading, rect: PixelRect, metrics: MetricEvidenceSet): string[] {
  const ids = new Set<string>()
  const chainsById = new Map<string, DimensionChain>(metrics.chains.filter((c) => c.frameId === plan.frame.id).map((c) => [c.id, c]))
  const atLine = (lines: typeof plan.decomposition.linesX, px: number): void => {
    const line = lines.find((l) => Math.abs(l.px - px) < 0.5)
    if (!line) return
    for (const chainId of line.support.chainIds) {
      const chain = chainsById.get(chainId)
      if (!chain) continue
      for (const segment of chain.segments) {
        if (segment.evidenceId === undefined) continue
        if (Math.abs(segment.fromPx - line.px) > plan.wallPx && Math.abs(segment.toPx - line.px) > plan.wallPx) continue
        ids.add(segment.evidenceId)
      }
    }
  }
  atLine(plan.decomposition.linesX, rect.x0)
  atLine(plan.decomposition.linesX, rect.x1)
  atLine(plan.decomposition.linesY, rect.y0)
  atLine(plan.decomposition.linesY, rect.y1)
  return [...ids].sort()
}

/** The strips between the walled envelope and the plan's extent, one per side, each at least half a wall deep. */
function envelopeStrips(base: PlanReading, envelope: PixelRect): Array<{ side: PlanSide; rect: PixelRect }> {
  const minCell = Math.max(2, base.wallPx / 2)
  const strips: Array<{ side: PlanSide; rect: PixelRect }> = [
    { side: 'MIN_Z', rect: { x0: envelope.x0, y0: base.extent.y0, x1: envelope.x1, y1: envelope.y0 } },
    { side: 'MAX_Z', rect: { x0: envelope.x0, y0: envelope.y1, x1: envelope.x1, y1: base.extent.y1 } },
    { side: 'MIN_X', rect: { x0: base.extent.x0, y0: envelope.y0, x1: envelope.x0, y1: envelope.y1 } },
    { side: 'MAX_X', rect: { x0: envelope.x1, y0: envelope.y0, x1: base.extent.x1, y1: envelope.y1 } },
  ]
  return strips.filter((s) => s.rect.x1 - s.rect.x0 >= minCell && s.rect.y1 - s.rect.y0 >= minCell)
}

const zoneIdOf = (side: PlanSide): string => `zone-${side.toLowerCase()}`
const outerFaceSlug = (zoneId: string): string => `outer-face-${zoneId}`

/**
 * 005Q (N1): the strips between the walled envelope and the stated extent that are the building's own exterior wall.
 *
 * A body cut on the INNER face of an exterior wall leaves the wall itself between it and the extent, and the strip
 * beyond the body is then read as a zone: a recess with returns in it and a paved terrace floor that are the wall's own
 * poché. A strip is that wall when a long (≥ 2.5 walls), wall-thick (≥ 0.7 of a wall) band lies in it with its two
 * faces on the strip's two edges — each within the band's face window, max(5 px, 0.35 of its thickness), the one
 * `gridLines` claims faces with — over at least `WALL_STRIP_BOUNDS.cover` of the strip's length. E12: or with its outer
 * face on the strip's outer edge and its inner face past the strip's inner edge — the body cut on the band's axis, the
 * strip the wall's outer half: on one plan a grid line on the axis at 672.75 px left a 12.25 px strip, under half a wall,
 * and no zone; at 672 px it left 13 px, a zone, and a recess with returns, a floor, a balcony slab and a railing were
 * built in the wall's own outer half. Such a strip is read as
 * no recess, no return and no terrace (`isWallStripZone`); its face is named as an unresolved gap (the body stops a
 * wall short of the plan's extent); and a body standing on its back edge, along the stretch the wall ink covers, loses
 * MEASURED across it and names the face (`openFacesOf`). The band must fill the strip: the strip is no deeper than the
 * band by more than the same window, so a band clear of the strip's edges by more than one face window in all is not
 * the wall. The rule sees ink, not ownership: the band may be the body's own wall or another wall layer (a neighbour's
 * party-wall leaf, an insulation layer drawn solid), and the reason says so. Faces, the frame and the footprint never
 * move — the strip stays on the record as a zone, so every reading anchored to it stays where it was: the face the body
 * was cut on stays, and the model says it is the wrong one. Members read off a recess in the strip (a verge's depth, an
 * attached roof's projection, recessed-wall tones) fall back to their no-recess conventions.
 */
export const WALL_STRIP_BOUNDS = { cover: 0.25 } as const
export type WallStrip = { side: PlanSide; sideName: string; gap: LayoutGap; backOn: (rect: PixelRect) => boolean }
export function wallStripsOf(base: PlanReading, envelope: PixelRect): WallStrip[] {
  const wallPx = base.decomposition.wallThickness.px
  const names: Record<PlanSide, string> = { MIN_X: 'west', MAX_X: 'east', MIN_Z: 'rear', MAX_Z: 'front' }
  const out: WallStrip[] = []
  for (const { side, rect } of envelopeStrips(base, envelope)) {
    const across = side === 'MIN_X' || side === 'MAX_X'
    const [e0, e1] = across ? [rect.x0, rect.x1] : [rect.y0, rect.y1]
    const [s0, s1] = across ? [rect.y0, rect.y1] : [rect.x0, rect.x1]
    const runs: Array<[number, number]> = []
    for (const b of base.bands) {
      if ((b.axis === 'VERTICAL') !== across || b.thickness < wallPx * 0.7 || b.length < wallPx * 2.5) continue
      const [f0, f1] = across ? [b.bounds.x0, b.bounds.x1] : [b.bounds.y0, b.bounds.y1]
      const window = Math.max(5, b.thickness * 0.35)
      // E12: the band's outer face on the strip's outer edge, and the band reaching the strip's inner edge — its inner
      // face on it (the body cut on the wall's inner face), or past it (the body cut on the band's axis, the strip the
      // wall's outer part); the strip no deeper than the band
      const outerIsMax = side === 'MAX_X' || side === 'MAX_Z'
      const [fo, fi, eo, ei] = outerIsMax ? [f1, f0, e1, e0] : [f0, f1, e0, e1]
      const reachesInner = outerIsMax ? fi <= ei + window : fi >= ei - window
      if (Math.abs(fo - eo) > window || !reachesInner || e1 - e0 - b.thickness > window) continue
      const [a0, a1] = across ? [b.bounds.y0, b.bounds.y1] : [b.bounds.x0, b.bounds.x1]
      if (Math.min(a1, s1) > Math.max(a0, s0)) runs.push([Math.max(a0, s0), Math.min(a1, s1)])
    }
    runs.sort((p, q) => p[0] - q[0])
    // the stretches the wall ink covers, merged
    const covered: Array<[number, number]> = []
    for (const [a, b] of runs) {
      const last = covered[covered.length - 1]
      if (last && a <= last[1]) last[1] = Math.max(last[1], b)
      else covered.push([a, b])
    }
    const cover = covered.reduce((sum, [a, b]) => sum + (b - a), 0) / Math.max(1, s1 - s0)
    if (cover < WALL_STRIP_BOUNDS.cover) continue
    const sideName = names[side]
    const mpp = base.registration ? (across ? base.registration.metresPerPixelX : base.registration.metresPerPixelY) : 0
    const depthM = round6((e1 - e0) * mpp)
    // the inner edge of the strip is the envelope's side: a body stands on it when its own side lies within a wall of it,
    // along more than a wall of the stretches the wall ink covers (a body beside them, set back on its own outer face,
    // is not cut on this wall)
    const back = side === 'MIN_X' ? rect.x1 : side === 'MAX_X' ? rect.x0 : side === 'MIN_Z' ? rect.y1 : rect.y0
    const backOn = (r: PixelRect): boolean => {
      const face = side === 'MIN_X' ? r.x0 : side === 'MAX_X' ? r.x1 : side === 'MIN_Z' ? r.y0 : r.y1
      const [r0, r1] = across ? [r.y0, r.y1] : [r.x0, r.x1]
      const along = covered.reduce((sum, [a, b]) => sum + Math.max(0, Math.min(r1, b) - Math.max(r0, a)), 0)
      return Math.abs(face - back) <= wallPx && along > wallPx
    }
    out.push({
      side,
      sideName,
      backOn,
      gap: {
        id: stableId('gap', outerFaceSlug(zoneIdOf(side)), { frameId: base.frame.id, strip: rect }),
        what: `the outer face of the building’s ${sideName} wall`,
        reason: `wall-thick ink ${depthM.toFixed(2)} m deep fills the strip between the body and the plan's extent on its ${sideName} side, along ${Math.round(cover * 100)}% of that side: the body stops on that wall's inner face (the body's own wall, or another wall layer); the wall's outer face is not resolved, its thickness is not built there, and the strip is read as no recess, no return and no terrace`,
        status: 'AMBIGUOUS',
        frameIds: [base.frame.id],
      },
    })
  }
  return out
}

/** 005Q (N1): is this zone a strip the layout names as the building's own wall (`wallStripsOf`)? */
export function isWallStripZone(zoneId: string, gaps: readonly LayoutGap[]): boolean {
  const prefix = `gap-${slugify(outerFaceSlug(zoneId))}-`
  return gaps.some((g) => g.id.startsWith(prefix))
}

/** 005Q (N1): the outer faces a mass leaves unresolved — the gaps `inferStructuralLayout` names in the mass's `why`. */
export function openFacesOf(mass: Pick<MassHypothesis, 'why'>, gaps: readonly LayoutGap[]): LayoutGap[] {
  return gaps.filter((g) => g.id.startsWith(`gap-${slugify(outerFaceSlug('zone-'))}`) && mass.why.includes(g.id))
}

/**
 * The strips a dimension chain measures beyond the last wall.
 *
 * These are the reason an overall depth exceeds a walled depth, and they are
 * the single most consequential thing the old one-rectangle reconstruction got
 * wrong: it took the outermost dimension, called it the building, and gained
 * two metres of house that is actually an entrance platform at one end and a
 * terrace at the other. They are kept as evidence and never as building.
 */
function zonesOutsideEnvelope(base: PlanReading, envelope: PixelRect, frame: WorldFrame): FootprintRegionHypothesis[] {
  const out: FootprintRegionHypothesis[] = []
  for (const strip of envelopeStrips(base, envelope)) {
    const ring = ringOfRect(strip.rect, frame)
    const id = zoneIdOf(strip.side)
    out.push({
      id,
      storeyId: '',
      kind: 'ZONE',
      ring,
      areaM2: round6(ringArea(ring)),
      frameId: base.frame.id,
      pixelRect: strip.rect,
      wallEvidence: { perimeterM: 0, walledM: 0, fraction: 0 },
      observationIds: [],
      evidenceIds: [],
      confidence: 0.6,
      why: 'dimensioned on the plan and outside every wall on it: a zone the building reaches over or stands back from, not a part of it',
    })
  }
  return out
}

/**
 * Which mass is the building and which are attached to it.
 *
 * By how far up it goes first, and only then by how big it is. A garage with
 * twice the plan area of the house it is attached to is still the attachment,
 * because the house is the thing with two storeys, and a rule that went by
 * area alone would say otherwise on exactly the buildings where it matters.
 */
function assignRoles(masses: MassHypothesis[], outlineFrame = false): void {
  if (masses.length === 0) return
  // On an outline frame a strip is never the main body (005C post-review): it is what the cut left along a face.
  const strips = outlineFrame ? stripsOf(masses, (m) => ({ w: ringBoundsOf(m.ring).x1 - ringBoundsOf(m.ring).x0, h: ringBoundsOf(m.ring).z1 - ringBoundsOf(m.ring).z0 })) : new Set<MassHypothesis>()
  const rank = (m: MassHypothesis): number => (strips.has(m) ? 0 : 1e9) + (m.storeySpan.toIndex - m.storeySpan.fromIndex) * 1000 + ringArea(m.ring)
  const main = [...masses].sort((a, b) => rank(b) - rank(a) || a.id.localeCompare(b.id))[0]
  main.role = 'MAIN'
  main.why = `${main.why}; the body that reaches highest, and the largest of those that do`
  for (const mass of masses) {
    if (mass === main) continue
    mass.role = touching(mass.ring, main.ring, 0.5) ? 'ATTACHED' : 'UNKNOWN'
    mass.why = mass.role === 'ATTACHED' ? `${mass.why}; it shares a wall line with the main body` : `${mass.why}; it stands clear of the main body`
  }
}

/** True when two rectangles meet along a segment rather than merely coming near one another. */
function touching(a: PlanRing, b: PlanRing, tolerance: number): boolean {
  const ab = ringBoundsOf(a)
  const bb = ringBoundsOf(b)
  const xTouch = Math.abs(ab.x1 - bb.x0) <= tolerance || Math.abs(bb.x1 - ab.x0) <= tolerance
  const zTouch = Math.abs(ab.z1 - bb.z0) <= tolerance || Math.abs(bb.z1 - ab.z0) <= tolerance
  return (xTouch && overlap1d(ab.z0, ab.z1, bb.z0, bb.z1) > tolerance) || (zTouch && overlap1d(ab.x0, ab.x1, bb.x0, bb.x1) > tolerance)
}

/** The contact between two masses: which axis they meet on, where, and over what stretch. */
function contactOf(a: PlanRing, b: PlanRing, tolerance: number): AttachmentRelation['contact'] | undefined {
  const ab = ringBoundsOf(a)
  const bb = ringBoundsOf(b)
  const zSpan = overlap1d(ab.z0, ab.z1, bb.z0, bb.z1)
  const xSpan = overlap1d(ab.x0, ab.x1, bb.x0, bb.x1)
  if (zSpan > tolerance) {
    if (Math.abs(ab.x1 - bb.x0) <= tolerance) return { axis: 'X', at: round6((ab.x1 + bb.x0) / 2), from: round6(Math.max(ab.z0, bb.z0)), to: round6(Math.min(ab.z1, bb.z1)) }
    if (Math.abs(bb.x1 - ab.x0) <= tolerance) return { axis: 'X', at: round6((bb.x1 + ab.x0) / 2), from: round6(Math.max(ab.z0, bb.z0)), to: round6(Math.min(ab.z1, bb.z1)) }
  }
  if (xSpan > tolerance) {
    if (Math.abs(ab.z1 - bb.z0) <= tolerance) return { axis: 'Z', at: round6((ab.z1 + bb.z0) / 2), from: round6(Math.max(ab.x0, bb.x0)), to: round6(Math.min(ab.x1, bb.x1)) }
    if (Math.abs(bb.z1 - ab.z0) <= tolerance) return { axis: 'Z', at: round6((bb.z1 + ab.z0) / 2), from: round6(Math.max(ab.x0, bb.x0)), to: round6(Math.min(ab.x1, bb.x1)) }
  }
  return undefined
}

function attachmentsBetween(masses: readonly MassHypothesis[], wallM: number): AttachmentRelation[] {
  const out: AttachmentRelation[] = []
  const tolerance = Math.max(0.05, wallM)
  for (let i = 0; i < masses.length; i += 1) {
    for (let j = i + 1; j < masses.length; j += 1) {
      const a = masses[i]
      const b = masses[j]
      const contact = contactOf(a.ring, b.ring, tolerance)
      if (!contact) continue
      const shorter = ringArea(a.ring) <= ringArea(b.ring) ? a : b
      const longer = shorter === a ? b : a
      const span = Math.abs(contact.to - contact.from)
      out.push({
        id: stableId('attachment', `${a.id}-${b.id}-shares`, { a: a.id, b: b.id }),
        kind: 'SHARES_WALL_WITH',
        fromId: a.id,
        toId: b.id,
        contact,
        evidenceIds: [...new Set([...a.evidenceIds, ...b.evidenceIds])].sort(),
        confidence: round6(Math.min(0.92, 0.5 + Math.min(0.4, span / 10))),
        why: `their outlines meet along ${span.toFixed(2)} m of the line ${contact.axis} = ${contact.at.toFixed(2)}`,
      })
      out.push({
        id: stableId('attachment', `${shorter.id}-${longer.id}-attached`, { a: shorter.id, b: longer.id }),
        kind: 'ATTACHED_TO',
        fromId: shorter.id,
        toId: longer.id,
        contact,
        evidenceIds: [],
        confidence: round6(Math.min(0.9, 0.45 + Math.min(0.4, span / 10))),
        why: `${shorter.id} is the smaller of the two and stands against ${longer.id} rather than on its own`,
      })
    }
  }
  return out.sort((a, b) => a.id.localeCompare(b.id))
}

/**
 * The outside faces of every mass.
 *
 * A mass's four sides, minus the stretches another mass stands against — that
 * stretch is a party wall, not a facade, and hanging windows on it is how a
 * reconstruction ends up with a window looking into a garage.
 */
function facadesOf(masses: readonly MassHypothesis[], storeys: readonly StoreyLayoutHypothesis[], wallM: number): FacadePlaneHypothesis[] {
  const out: FacadePlaneHypothesis[] = []
  const tolerance = Math.max(0.05, wallM)
  for (const mass of masses) {
    const b = ringBoundsOf(mass.ring)
    const storeyIds = storeys.filter((s) => s.index >= mass.storeySpan.fromIndex && s.index <= mass.storeySpan.toIndex).map((s) => s.id)
    const sides: Array<{ side: PlanSide; axis: 'X' | 'Z'; at: number; from: number; to: number }> = [
      { side: 'MIN_X', axis: 'X', at: b.x0, from: b.z0, to: b.z1 },
      { side: 'MAX_X', axis: 'X', at: b.x1, from: b.z0, to: b.z1 },
      { side: 'MIN_Z', axis: 'Z', at: b.z0, from: b.x0, to: b.x1 },
      { side: 'MAX_Z', axis: 'Z', at: b.z1, from: b.x0, to: b.x1 },
    ]
    for (const side of sides) {
      const blocked: Array<[number, number]> = []
      for (const other of masses) {
        if (other === mass) continue
        const o = ringBoundsOf(other.ring)
        const meets = side.axis === 'X' ? Math.abs((side.side === 'MIN_X' ? o.x1 : o.x0) - side.at) <= tolerance : Math.abs((side.side === 'MIN_Z' ? o.z1 : o.z0) - side.at) <= tolerance
        if (!meets) continue
        const lo = side.axis === 'X' ? Math.max(side.from, o.z0) : Math.max(side.from, o.x0)
        const hi = side.axis === 'X' ? Math.min(side.to, o.z1) : Math.min(side.to, o.x1)
        if (hi > lo) blocked.push([lo, hi])
      }
      blocked.sort((p, q) => p[0] - q[0])
      const pieces: Array<{ from: number; to: number; exterior: boolean }> = []
      let cursor = side.from
      for (const [lo, hi] of blocked) {
        if (lo > cursor) pieces.push({ from: cursor, to: lo, exterior: true })
        pieces.push({ from: Math.max(cursor, lo), to: hi, exterior: false })
        cursor = Math.max(cursor, hi)
      }
      if (cursor < side.to) pieces.push({ from: cursor, to: side.to, exterior: true })
      for (const piece of pieces) {
        if (piece.to - piece.from < tolerance) continue
        out.push({
          id: stableId('facade', `${mass.id}-${side.side.toLowerCase()}`, { massId: mass.id, side: side.side, from: round6(piece.from), to: round6(piece.to) }),
          massId: mass.id,
          side: side.side,
          axis: side.axis,
          at: round6(side.at),
          from: round6(piece.from),
          to: round6(piece.to),
          storeyIds,
          exterior: piece.exterior,
          frameIds: [],
          confidence: mass.confidence,
          why: piece.exterior
            ? `${(piece.to - piece.from).toFixed(2)} m of this body's ${side.side.replace('_', ' ').toLowerCase()} face with nothing standing against it`
            : `${(piece.to - piece.from).toFixed(2)} m of this body's ${side.side.replace('_', ' ').toLowerCase()} face shared with another body: a party wall, not a facade`,
        })
      }
    }
  }
  return out.sort((a, b) => a.id.localeCompare(b.id))
}

/**
 * 005Y-N2: the pockets `bayStripsOf` left between the strips of a body's front, as recesses of that body: the mouth on
 * the walls' face, the back on the line the body was first cut on, a return at both ends (the strips' own ends).
 */
function pocketRecesses(
  pockets: readonly BayPocket[],
  base: PlanReading,
  frame: WorldFrame,
  masses: readonly MassHypothesis[],
  storey: StoreyLayoutHypothesis,
  metrics: MetricEvidenceSet,
): Array<{ recess: RecessHypothesis; region: FootprintRegionHypothesis }> {
  const out: Array<{ recess: RecessHypothesis; region: FootprintRegionHypothesis }> = []
  for (const pocket of pockets) {
    const host = masses.find((m) => m.footprintRegionIds.includes(`footprint-${storey.index}-${pocket.bodyRegionId}`))
    if (!host) continue
    const ring = ringOfRect(pocket.rect, frame)
    const b = ringBoundsOf(ring)
    const side = pocket.side
    const along = side === 'MIN_X' || side === 'MAX_X' ? { axis: 'X' as const, at: side === 'MIN_X' ? b.x0 : b.x1, from: b.z0, to: b.z1, backAt: side === 'MIN_X' ? b.x1 : b.x0, depth: b.x1 - b.x0 } : { axis: 'Z' as const, at: side === 'MIN_Z' ? b.z0 : b.z1, from: b.x0, to: b.x1, backAt: side === 'MIN_Z' ? b.z1 : b.z0, depth: b.z1 - b.z0 }
    const regionId = `footprint-${storey.index}-pocket-${host.id}-${out.length}`
    const evidenceIds = chainEvidenceFor(base, pocket.rect, metrics)
    out.push({
      region: { id: regionId, storeyId: storey.id, kind: 'RECESS', ring, areaM2: round6(ringArea(ring)), frameId: base.frame.id, pixelRect: pocket.rect, wallEvidence: { perimeterM: 0, walledM: 0, fraction: 0 }, observationIds: [], evidenceIds, confidence: 0.7, why: pocket.why },
      recess: {
        id: `recess-pocket-${host.id}-${out.length}`,
        massId: host.id,
        footprintRegionId: regionId,
        mouthSide: side,
        mouth: { axis: along.axis, at: round6(along.at), from: round6(along.from), to: round6(along.to) },
        backAt: round6(along.backAt),
        depthM: quantity(along.depth, along.depth * 0.9, along.depth * 1.1, 'm', 'DERIVED', evidenceIds, 'from the walls\' face to the line the body was first cut on, between grid lines the plan supports'),
        returns: { low: true, high: true },
        storeyIds: [storey.id],
        observationIds: [],
        evidenceIds,
        confidence: 0.7,
        why: pocket.why,
      },
    })
  }
  return out
}

/**
 * Recesses, as topology.
 *
 * A pocket the plan's flood fill could reach but the building wraps on three
 * sides. What makes it a recess rather than a room is the side it opens
 * through, and that side is what a facade later has to have a hole in — so it
 * is stated as a MOUTH on a named face, a BACK plane behind it, a depth, and
 * whether each side return wall was actually found.
 */
function recessesOf(
  base: PlanReading,
  frame: WorldFrame,
  masses: readonly MassHypothesis[],
  storey: StoreyLayoutHypothesis,
  metrics: MetricEvidenceSet,
): Array<{ recess: RecessHypothesis; region: FootprintRegionHypothesis }> {
  const out: Array<{ recess: RecessHypothesis; region: FootprintRegionHypothesis }> = []
  for (const region of base.decomposition.regions) {
    if (region.classification !== 'RECESS') continue
    // The mouth is the least shut of the four sides, taken over the cells of
    // this region only.
    const cells = base.decomposition.cells.filter((c) => region.cells.some((r) => r.ix === c.ix && r.iy === c.iy))
    const closure: number[] = [0, 0, 0, 0]
    const count: number[] = [0, 0, 0, 0]
    for (const cell of cells) {
      const neighbours: Array<[number, number]> = [
        [cell.ix, cell.iy - 1],
        [cell.ix + 1, cell.iy],
        [cell.ix, cell.iy + 1],
        [cell.ix - 1, cell.iy],
      ]
      for (let s = 0; s < 4; s += 1) {
        if (region.cells.some((r) => r.ix === neighbours[s][0] && r.iy === neighbours[s][1])) continue
        closure[s] += cell.edges[s].closure
        count[s] += 1
      }
    }
    const mean = closure.map((c, i) => (count[i] === 0 ? 1 : c / count[i]))
    let mouthIndex = 0
    for (let s = 1; s < 4; s += 1) if (mean[s] < mean[mouthIndex]) mouthIndex = s
    const mouthSide = SIDE_OF_EDGE[mouthIndex]
    const ring = ringOfRect(region.rect, frame)
    const b = ringBoundsOf(ring)
    const host = [...masses].sort((a, c) => rectOverlapArea(c.ring, ring) - rectOverlapArea(a.ring, ring) || a.id.localeCompare(c.id))[0]
    const along = mouthSide === 'MIN_X' || mouthSide === 'MAX_X' ? { axis: 'X' as const, at: mouthSide === 'MIN_X' ? b.x0 : b.x1, from: b.z0, to: b.z1, backAt: mouthSide === 'MIN_X' ? b.x1 : b.x0, depth: b.x1 - b.x0 } : { axis: 'Z' as const, at: mouthSide === 'MIN_Z' ? b.z0 : b.z1, from: b.x0, to: b.x1, backAt: mouthSide === 'MIN_Z' ? b.z1 : b.z0, depth: b.z1 - b.z0 }
    const returns = { low: mean[(mouthIndex + 1) % 4] >= 0.62, high: mean[(mouthIndex + 3) % 4] >= 0.62 }
    const regionId = `footprint-${storey.index}-${region.id}`
    const evidenceIds = chainEvidenceFor(base, region.rect, metrics)
    out.push({
      region: {
        id: regionId,
        storeyId: storey.id,
        kind: 'RECESS',
        ring,
        areaM2: round6(ringArea(ring)),
        frameId: base.frame.id,
        pixelRect: region.rect,
        wallEvidence: perimeterWallEvidence(region, base.decomposition, frame),
        observationIds: [],
        evidenceIds,
        confidence: region.confidence,
        why: region.why,
      },
      recess: {
        id: `recess-${out.length}`,
        massId: host?.id ?? '',
        footprintRegionId: regionId,
        mouthSide,
        mouth: { axis: along.axis, at: round6(along.at), from: round6(along.from), to: round6(along.to) },
        backAt: round6(along.backAt),
        depthM: quantity(along.depth, along.depth * 0.9, along.depth * 1.1, 'm', 'DERIVED', evidenceIds, 'the distance from the mouth to the back of the pocket, between grid lines the plan supports'),
        returns,
        storeyIds: [storey.id],
        observationIds: [],
        evidenceIds,
        confidence: round6(Math.min(0.85, region.confidence)),
        why: `the building wraps this pocket on ${[0, 1, 2, 3].filter((s) => s !== mouthIndex && mean[s] >= 0.62).length} sides and it opens through its ${mouthSide.replace('_', ' ').toLowerCase()} face`,
      },
    })
  }
  return out
}
