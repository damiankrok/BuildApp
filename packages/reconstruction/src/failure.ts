/**
 * Why a reconstruction stopped, as a code a person and a program can both act on.
 *
 * A solver that cannot build a building has always known why — "the flood fill
 * reached every cell", "no wall band runs along one axis" — and has then thrown
 * a sentence that the service, rightly unwilling to pass an arbitrary message
 * to a phone, flattened into "the analyzer could not reconstruct a building".
 * The knowledge was there and was thrown away at the last step.
 *
 * So an EXPECTED failure is not an exception with a message: it is one of the
 * codes below, the phase it happened in, a sentence written for a reader, and
 * a set of flat counts that say how far the reading got. None of it carries a
 * path, a stack or a line of source, so all of it may cross to a client. A
 * generic failure is left for what nobody expected.
 */
import type { GapEvidenceRecord } from './gap-evidence.js'

export const RECONSTRUCTION_FAILURE_CODES = [
  // --- reading the plans --------------------------------------------------------
  /** The package has no floor plan at all. */
  'PLAN_NOT_FOUND',
  /** Floor plans are listed, but none of their bytes could be decoded here. */
  'PLAN_NOT_DECODABLE',
  /** The chosen plan states no usable scale: no chain read, or the only scale it supports is physically implausible. */
  'PLAN_NO_DIMENSION_FRAME',
  /** No wall-thick ink was found on the plan. */
  'PLAN_NO_WALL_BANDS',
  /** Walls were found, but not on both axes, so they enclose nothing. */
  'PLAN_NO_WALLED_ENVELOPE',
  /** Neither the chains nor the walls support two grid lines on each axis. */
  'PLAN_GRID_EMPTY',
  /** The flood fill reached every cell: no part of the plan is enclosed. */
  'PLAN_NO_ENCLOSED_CELLS',
  /** Enclosed cells exist, but every region they make is walled too little to be a building. */
  'PLAN_NO_BUILT_REGIONS',
  /** Regions were accepted, but no mass (or no world frame) could be made from them. */
  'PLAN_NO_MASSES',
  /** A body was built, and the layout gate found it contradicts the sources (its footprint against the published one, two bodies in one place). */
  'PLAN_LAYOUT_REJECTED',
  /**
   * The first reading of the plan stopped, and the other readings the plan
   * resolver weighed (other copies, extents, scales, tilings) either break the
   * layout too or are equally supported and describe different buildings.
   * The diagnostics list the readings; none was picked for the person.
   */
  'PLAN_RESOLUTION_INCONCLUSIVE',
  /**
   * 005B: the run stopped, and the base plan's scale is not supported by one
   * printed dimension read as printed — every reading that agrees with it was
   * fitted to it. The diagnostics name the scales weighed, what contradicts
   * them and the evidence that is missing; no house is built on it.
   */
  'METRIC_RESOLUTION_INCONCLUSIVE',
  /**
   * 005C: the run stopped, and the base plan's outline itself is in question:
   * the strict reading (drawn openings only) and the reading that bridges
   * blank door-sized gaps by what lies behind them both adopt an outline, and
   * their areas differ by more than 6 %. The diagnostics name both and their
   * support; the published figure never chooses between them.
   */
  'BOUNDARY_RESOLUTION_INCONCLUSIVE',
  /** An upper plan could not be registered onto the one below. */
  'PLAN_STOREY_ALIGNMENT_FAILED',
  /** An upper plan fits two places on the one below almost equally well. */
  'PLAN_STOREY_ALIGNMENT_AMBIGUOUS',
  // --- registering the other views --------------------------------------------------
  'VIEW_REGISTRATION_NO_ANCHORS',
  'VIEW_REGISTRATION_AMBIGUOUS',
  'ELEVATION_REGISTRATION_FAILED',
  'SECTION_REGISTRATION_FAILED',
  // --- solving, emitting, compiling, verifying ----------------------------------------
  'TOPOLOGY_NO_VALID_HYPOTHESIS',
  'METRIC_SOLVE_FAILED',
  /** The model refused a command the solver emitted. */
  'MODEL_EMISSION_FAILED',
  'SCENE_COMPILE_FAILED',
  'VERIFY_REPLAY_FAILED',
  'VERIFY_CLOSURE_FAILED',
  /** Nobody expected this. The phase is still known. */
  'INTERNAL_ERROR',
] as const

export type ReconstructionFailureCode = (typeof RECONSTRUCTION_FAILURE_CODES)[number]

/** The solver's own phases, plus the two the service runs after it. */
export type ReconstructionFailurePhase = 'REGISTRATION' | 'TOPOLOGY' | 'METRICS' | 'MODEL' | 'COMPILE' | 'VERIFY'

/** Flat, safe facts about how far a reading got: counts, sizes, ids of frames. Never a path, never a stack. */
export type FailureDiagnostics = Record<string, number | string | boolean>

/** What a person is told first, per family of failure. */
export const FAILURE_TITLES: Record<ReconstructionFailureCode, string> = {
  PLAN_NOT_FOUND: 'No floor plan to read',
  PLAN_NOT_DECODABLE: 'The floor plans could not be decoded',
  PLAN_NO_DIMENSION_FRAME: 'The floor plan states no usable scale',
  PLAN_NO_WALL_BANDS: 'No walls found on the floor plan',
  PLAN_NO_WALLED_ENVELOPE: 'The floor-plan walls do not enclose a building',
  PLAN_GRID_EMPTY: 'No structural grid on the floor plan',
  PLAN_NO_ENCLOSED_CELLS: 'Could not reconstruct the floor-plan body',
  PLAN_NO_BUILT_REGIONS: 'Could not reconstruct the floor-plan body',
  PLAN_NO_MASSES: 'Could not reconstruct the floor-plan body',
  PLAN_LAYOUT_REJECTED: 'The floor-plan reading contradicts the project data',
  PLAN_RESOLUTION_INCONCLUSIVE: 'No reading of the floor plan holds up',
  METRIC_RESOLUTION_INCONCLUSIVE: 'The floor plan’s scale cannot be established',
  BOUNDARY_RESOLUTION_INCONCLUSIVE: 'The building’s outline cannot be established',
  PLAN_STOREY_ALIGNMENT_FAILED: 'The storeys could not be aligned',
  PLAN_STOREY_ALIGNMENT_AMBIGUOUS: 'The storeys align two ways',
  VIEW_REGISTRATION_NO_ANCHORS: 'The views could not be registered',
  VIEW_REGISTRATION_AMBIGUOUS: 'The views register two ways',
  ELEVATION_REGISTRATION_FAILED: 'The elevations could not be registered',
  SECTION_REGISTRATION_FAILED: 'The section could not be registered',
  TOPOLOGY_NO_VALID_HYPOTHESIS: 'No consistent building topology',
  METRIC_SOLVE_FAILED: 'The dimensions could not be solved',
  MODEL_EMISSION_FAILED: 'The model could not be built',
  SCENE_COMPILE_FAILED: 'The 3D scene could not be compiled',
  VERIFY_REPLAY_FAILED: 'The result did not verify',
  VERIFY_CLOSURE_FAILED: 'The result did not verify',
  INTERNAL_ERROR: 'The analyzer hit an internal error',
}

/**
 * An expected reconstruction failure.
 *
 * `message` is written for a reader and names only things in the SOURCE —
 * drawings, walls, chains — so it may be shown as is. `substage` says which
 * step of the phase stopped (PLAN_READ, PLAN_DECOMPOSITION, …). `plans` is the
 * decomposition digest, for a diagnostics bundle and its overlays.
 */
export class ReconstructionFailure extends Error {
  constructor(
    readonly code: ReconstructionFailureCode,
    readonly phase: ReconstructionFailurePhase,
    message: string,
    readonly diagnostics: FailureDiagnostics = {},
    readonly substage?: string,
    readonly plans?: PlanDiagnosticsReport,
  ) {
    super(message)
    this.name = 'ReconstructionFailure'
  }
}

export const isReconstructionFailure = (e: unknown): e is ReconstructionFailure => e instanceof ReconstructionFailure || (typeof e === 'object' && e !== null && (e as { name?: unknown }).name === 'ReconstructionFailure' && typeof (e as { code?: unknown }).code === 'string')

// ---------------------------------------------------------------------------
// The plan-decomposition digest
// ---------------------------------------------------------------------------

type Rect = { x0: number; y0: number; x1: number; y1: number }

/**
 * 005N: one compound facade span as the digest carries it — the parent gap, every piece of wall-thick ink weighed as a
 * separator and why it was or was not one, each atomic interval with its own evidence, its role, its final decision
 * and the cells behind its mouth. Coordinates and ids only.
 */
export type CompoundFacadeDigest = {
  id: string
  /** The reading the span was cut in: the box reading, or the adopted outline's (whose source the box reading is). */
  reading: 'BOX' | 'OUTLINE'
  axis: 'X' | 'Y'
  linePx: number
  fromPx: number
  toPx: number
  inkFromPx: number
  inkToPx: number
  widthM: number
  inward: 1 | -1
  separators: Array<{ id: string; fromPx: number; toPx: number; axisPx: number; inkKind: string; returnM: number; accepted: boolean; kind: string; why: string }>
  intervals: Array<{
    id: string
    fromPx: number
    toPx: number
    widthM: number
    bounds: string[]
    role: string
    signature: string
    infill: number
    infillRunsPast: boolean
    jambInk: [boolean, boolean]
    callout?: { id: string; widthCm: number }
    pocketM2?: number
    recess?: { backWallPx: number; depthM: number; cover: number; returns: [number, number]; gridLinePx?: number; lineAdded?: boolean }
    /** The decision the plan's wide openings carry for it, after the pocket test. */
    decision: string
    /** The cells directly behind its mouth, class by class (B built, R recess, O outside), with their grid indices. */
    behind: Array<{ ix: number; iy: number; cls: 'B' | 'R' | 'O' }>
    why: string
  }>
  why: string
}

/** One plan as the structural pass read it, in the frame's own pixels: enough to draw every overlay and to count. */
export type PlanDiagnostics = {
  frameId: string
  assetId: string
  storey: string
  annotation: string
  sizePx: { width: number; height: number }
  variantByteHash: string
  /** Metres per pixel, or null when the plan states no scale. */
  scale: { mppX: number; mppY: number; anchors: number; rmsM: number } | null
  wallPx: number
  extent: Rect
  extentWeak: boolean
  /** 005B: where each axis of the frame came from, and the chains refused as the building's extent. */
  extentProvenance?: { x: string; y: string }
  extentRefused?: string[]
  /** 005B: the frame's independent metric solution, when the metric evidence carries one. */
  metric?: { relation: string; confidence: string; isotropy: string; independentWitnesses: number; cmPerPixelX?: number; cmPerPixelY?: number; legacyCmPerPixel?: number }
  /** 005F: whether the plan prints dimensions at all — labels bound to dimension lines — or prints them and they do not settle a scale. */
  dimensionEvidence?: { kind: 'NO_DIMENSION_EVIDENCE' | 'DIMENSION_EVIDENCE_INCONCLUSIVE'; labels: number; lines: number }
  envelope: Rect | null
  bands: Array<{ axis: 'H' | 'V'; bounds: Rect; thickness: number }>
  chains: Array<{ axis: 'H' | 'V'; baselinePx: number; ticksPx: number[]; read: number }>
  linesX: number[]
  linesY: number[]
  cells: Array<{ ix: number; iy: number; rect: Rect; cls: 'B' | 'R' | 'O'; enclosed: boolean }>
  regions: Array<{ id: string; cls: 'BUILT' | 'RECESS'; rect: Rect }>
  wideOpenings: Array<{ id?: string; kind: string; axis: 'X' | 'Y'; linePx: number; fromPx: number; toPx: number; widthM: number; decision: string; score: number; why: string; compound?: { spanId: string; intervalId: string; role: string } }>
  /** 005N: the facade gaps a separator cut into atomic intervals (`compound-facade.ts`), only when there are any. */
  compoundFacades?: CompoundFacadeDigest[]
  bays: Array<{ side: string; rect: Rect; mouth: string }>
  hypotheses: Array<{ id: string; builtCells: number; closedOpenings: number; score: number; chosen: boolean; why: string }>
  /** 005C: the opening-aware boundary: gap classes, the candidates' support, the policies and every part's relation. */
  boundary?: {
    accepted: boolean
    gaps: Record<string, number>
    bridged: { strong: number; weak: number; pocketMouths: number; unjudged: number }
    candidates: Array<{ id: string; cells: number; areaM2: number; perimeterM: number; wallM: number; strongOpeningM: number; weakOpeningM: number; unsupportedM: number; gapsBridged: number; maxBridgedGapM: number }>
    extensions: Array<{ cells: number; areaM2: number; continuesAcrossM: number; accepted: boolean }>
    policies: { strictAreaM2: number; strictAccepted: boolean; exclusionAreaM2: number; exclusionAccepted: boolean; disagree: boolean }
    bodies: Array<{ relation: string; built: boolean; enclosed: boolean; areaM2: number; rect: Rect; junctionWallShare: number; sideWallShare: number; mouthM?: number }>
    shutGarageMouths: number
    /** 005F: the extent's stated sides the box stops materially inside, and the completions judged (only when there are any). */
    extentConflicts?: Array<{ side: string; strength: string; chainIds: string[]; extentPx: number; boxPx: number; gapM: number; gapWalls: number; stretches: Array<{ fromPx: number; toPx: number }>; stretchesOmitted?: number; decision: string; why: string }>
    completions?: Array<{ kind: string; decision: string; reason: string; rectBefore: Rect; areaBeforeM2: number; rect: Rect; areaM2: number; junction: { lengthM: number; openM: number; doorM: number }; sides: { lengthM: number; wallShare: number; postShare: number }; evidence: { glazing: number; chains: number; vehicleDoors: number; returns: number; strictEncloses: boolean; labelled?: number }; weakGaps: Array<{ widthM: number; signature: string; jambs: string[]; vehicleDoor: boolean }>; side?: string; reread?: Array<{ gapId: string; axis: string; linePx: number; fromPx: number; toPx: number; widthM: number; signature: string; calloutCm?: number }> }>
    /** v3.53.3: rooms the box's first reading walked into through their own opening, and whether the second reading built them. */
    enclosedRooms?: Array<{ rect: Rect; areaM2: number; openings: Array<{ gapId: string; axis: string; linePx: number; fromPx: number; toPx: number; widthM: number; signature: string; calloutCm?: number }>; built: boolean; why: string }>
    /** 005F: parts the completion cap left unjudged, and the long-band box (only with conflicts or completions). */
    completionsUnjudged?: number
    box?: Rect
    why: string
    /** 005K: the reading's identity and scale, and one record per gap it left WEAK (`gap-evidence.ts`). */
    decompositionId?: string
    mpp?: { x: number; y: number }
    drawnGapRule?: 'OFF' | 'ON'
    gapEvidence?: GapEvidenceRecord[]
    gapEvidenceOmitted?: number
  }
  masses: Array<{ id: string; rect: Rect }>
}

export type PlanDiagnosticsReport = {
  planFrames: number
  selectedPlanFrameId: string | null
  plans: PlanDiagnostics[]
  /** Frames the pass looked at and could not read, and why. */
  skipped: Array<{ frameId: string; why: string }>
  /** When the first reading stopped and the plan resolver weighed others (005A): what it weighed and decided. Absent otherwise. */
  resolution?: Record<string, number | string | boolean>
  /** 005B: when a first reading that completed on weak metric evidence was weighed against its metric alternatives. */
  challenge?: Record<string, number | string | boolean>
  /**
   * B1: the reading was delivered as an APPROXIMATION (`v2/approximate-plan.ts`, or the published-scale last resort):
   * its basis, what its scale rests on (`scaleSource`), the strict failure it answers, and whether the published
   * footprint is an independent check of it (`consistencyIndependent` false when the figure set the scale).
   */
  approximate?: Record<string, number | string | boolean>
  /**
   * 005L (council E5L-6): every other storey's plan, as the storey-support relation decided it — its placement, what
   * the placement's scale rests on, its walled regions and what each stands on. Numbers and ids only.
   */
  storeys?: StoreyDigest[]
}

/** 005L: one storey's registration and support, as the Evidence Pack shows it. */
export type StoreyDigest = {
  frameId: string
  storeyIndex: number
  decision: string
  chosen: { targetId: string; scale: number; offsetX: number; offsetY: number; score: number; stated: boolean } | null
  margin: number | null
  resolution: number | null
  scaleBasis: { basis: string; corroborated: boolean } | null
  printedScale: { k: number; outcome: string } | null
  held: { by: string; standsElsewhere: boolean; overScore: number } | null
  regions: Array<{ regionId: string; bounds: { x0: number; z0: number; x1: number; z1: number }; body: boolean; overhang: string; unsupportedM2: number; standsOn: string[] }>
  why: string
}

/** The counts a failure screen shows, from the digest. */
export function planCounts(report: PlanDiagnosticsReport | undefined): FailureDiagnostics {
  if (!report) return {}
  const base = report.plans.find((p) => p.frameId === report.selectedPlanFrameId) ?? report.plans[0]
  const out: FailureDiagnostics = { planFrames: report.planFrames, plansRead: report.plans.length }
  if (report.selectedPlanFrameId) out.selectedPlanFrameId = report.selectedPlanFrameId
  if (!base) return out
  out.planSizePx = `${base.sizePx.width}x${base.sizePx.height}`
  out.dimensionChains = base.chains.length
  out.dimensionChainsRead = base.chains.filter((c) => c.read > 0).length
  out.scaleCmPerPx = base.scale ? Math.round(base.scale.mppX * 1e6) / 1e4 : 0
  if (base.metric) {
    out.metricRelation = base.metric.relation
    out.metricConfidence = base.metric.confidence
    out.metricIsotropy = base.metric.isotropy
    out.independentWitnesses = base.metric.independentWitnesses
  }
  if (base.extentProvenance) out.extentProvenance = `${base.extentProvenance.x}/${base.extentProvenance.y}`
  if (base.extentRefused && base.extentRefused.length > 0) out.extentChainsRefused = base.extentRefused.length
  out.wallBands = base.bands.length
  out.wallThicknessPx = base.wallPx
  out.walledEnvelope = base.envelope !== null
  out.gridLinesX = base.linesX.length
  out.gridLinesY = base.linesY.length
  out.cells = base.cells.length
  out.enclosedCells = base.cells.filter((c) => c.enclosed).length
  out.builtRegions = base.regions.filter((r) => r.cls === 'BUILT').length
  out.recessRegions = base.regions.filter((r) => r.cls === 'RECESS').length
  out.wideOpenings = base.wideOpenings.length
  out.wideOpeningsClosed = base.wideOpenings.filter((w) => w.decision === 'OPENING_IN_WALL').length
  out.masses = base.masses.length
  return out
}
