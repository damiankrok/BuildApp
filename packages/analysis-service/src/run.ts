/**
 * The link analysis, as one function.
 *
 *   URL ─► SourcePackage ─► observation graph ─► metric evidence ─► analyzer v2
 *       ─► ReconstructionCandidate + CanonicalBuildingModel ─► compiled scene
 *       ─► MobileSceneBundle ─► verified, hashed result
 *
 * There is one analyzer. The CLI (`reconstruct-v2.ts`), the analyzer HTTP API
 * and the tests all call `runAnalysis`; none of them has a pipeline of its
 * own, which is what makes "the CLI and the phone got the same building for
 * the same sealed input" a property of the code rather than a promise.
 *
 * This module knows no project and no publisher. The caller registers the
 * adapters it trusts and supplies the byte cache the run may use; the API gives
 * each job an empty cache of its own, so no job ever reads another's bytes.
 */
import { applyAppearance } from './appearance/consumer.js'
import { applyPalette } from './appearance/palette.js'
import type { PaletteMeasure } from './appearance/palette.js'
import type { Facade } from './appearance/visibility.js'
import { chooseDelivered } from './consult/choose.js'
import { viewsOfRun } from './consult/correct/execute.js'
import type { BindPicture } from './consult/correct/execute.js'
import { describeAndApply } from './describe/local-describer.js'
import type { LocalDescribeRecord } from './describe/local-describer.js'
import type { ElevationProjection } from './appearance/consumer.js'
import type { AppearanceObservation } from './appearance/contract.js'
import { stableJson } from '@buildapp/source-common'
import { frameRasters } from '@buildapp/source-cv'
import type { Checkpoint } from '@buildapp/source-common'
import { createCheckpoint } from './checkpoint.js'
import { assessModel, printedDatumsOf } from './assessment/index.js'
import type { AnalysisPhaseId, AnalysisTelemetry, PhaseStats } from './checkpoint.js'
import { SourcePackageSchema, acquireSourcePackage, decodeImage, publishedSpecificationsHash, selectedVariant, startDecoders } from '@buildapp/source-package'
import type { FetchDeps, FetchPolicy, SourceAdapter, SourceByteCache, SourcePackage } from '@buildapp/source-package'
import { analyzeSourcePackage } from '@buildapp/source-analyzer'
import type { ContentVerdict, ImageEmbedder } from '@buildapp/source-analyzer'
import { sourceInspectionOf } from './sources.js'
import { liveEmitter } from './live.js'
import type { LiveMark, LiveSheet, LiveSink } from './live.js'
import type { SourceAsset } from '@buildapp/source-package'
import type { SourceObservation } from '@buildapp/source-observations'
import type { MetricEvidence, OcrToken } from '@buildapp/source-metrics'
import type { SourceInspection } from './sources.js'
import type { SourceObservationGraph } from '@buildapp/source-observations'
import { nullVisionReasoner } from '@buildapp/source-vision'
import type { VisionReasoner } from '@buildapp/source-vision'
import { extractMetricEvidenceAsync, statedRoofPitches } from '@buildapp/source-metrics'
import type { ConsultedLevel, ConsultedReading, ConsultedSpan, LabelRecogniser, MetricEvidenceSet } from '@buildapp/source-metrics'
import { SOLVER_V2_VERSION, isReconstructionFailure, reconstructV2, verifyReplay } from '@buildapp/reconstruction'
import type { PlanDiagnosticsReport, ReconstructionV2Phase, ReconstructionV2Result, RoofFeatureCorrection } from '@buildapp/reconstruction'
import { serializeModel } from '@buildapp/model'
import type { CanonicalBuildingModel } from '@buildapp/model'
import { applyDeliveryRules, compileBuilding, geometryClosureAudit } from '@buildapp/geometry'
import type { ClosureReport } from '@buildapp/geometry'
import { buildMobileSceneBundle, loadBundle, serializeBundle, sha256 } from '@buildapp/mobile-scene'
import { AnalysisError, PHASE_STAGE as FAILURE_STAGE, RecogniserFailure, reconstructionError, recogniserFailureKind, throwIfAborted, toAnalysisError } from './errors.js'
import type { RecogniserFailureKind } from './errors.js'
import { TraceRecorder } from './trace.js'
import type { AnalysisTrace } from './trace.js'
import { diagnosticsBundle, lostPlanAddresses } from './diagnostics.js'
import { identityOf, validateAnalysisUrl } from './identity.js'
import type { AnalysisIdentity } from './identity.js'
import { anySignal } from './signals.js'
import { progressEvent } from './stages.js'
import type { AnalysisProgress, AnalysisStage } from './stages.js'
import type { LinkAnalysisResult, RecogniserSummary, VisionMode } from './result.js'
import { measurementOfReconstruction } from './measurement.js'
import { warningsOf } from './warnings.js'
import { previewOf, sourceBasisOf } from './preview.js'
import type { ReadingMeasure } from '@buildapp/source-cv'

/** 1.12.0 (B1): approximate plans are said in the measurement (PLAN_APPROXIMATE, COVERAGE_IS_SCALE_SOURCE) and the roof-datum warning. */
export const ANALYSIS_SERVICE_VERSION = '1.12.0' as const

/** What to analyse: a live URL, or a package (and optionally its graph) sealed earlier. */
export type AnalysisInput = { kind: 'URL'; url: string } | { kind: 'PACKAGE'; pkg: SourcePackage; graph?: SourceObservationGraph }

export type AnalysisOptions = {
  /** The publishers this caller trusts. Nothing is fetched from a page none of them understands. */
  adapters: readonly SourceAdapter[]
  /** Where this run's fetched bytes live. The API gives every job an empty one of its own. */
  cache: SourceByteCache
  policy?: FetchPolicy
  assetConcurrency?: 1 | 2 | 3
  /** Read nothing a publisher keeps from programs (`robots.txt`, TDMRep). */
  honourReservations?: boolean
  /** Mobile: reuse decoded sheets and defer matching thumbnails with a confirmed larger print. */
  preferOriginalSheets?: boolean
  /** The network seam. Tests put an in-memory publisher here; production leaves it empty. */
  deps?: FetchDeps
  offline?: boolean
  probeResolutionCandidates?: boolean
  /** A vision provider, server-side only. Absent: the deterministic analyzer alone, and the result says so. */
  vision?: VisionReasoner
  /**
   * BUILDPLAN-ANALYZER-005H: an external numeric recogniser, heard as a second witness beside the numeric lattice on
   * every plan's dimension labels (`extractMetricEvidenceAsync`). Absent — the default — the lattice reads alone, and
   * the run is byte for byte what it was before 005H. The run releases it as soon as the printed dimensions are read,
   * before reconstruction begins, and the result says which recogniser read and what it decided.
   */
  recogniser?: LabelRecogniser
  /**
   * SOURCE-01: the image encoder that reads what each published picture shows (`source-analyzer/content.ts`). With
   * one, a picture whose pixels surely show what its role's reader must not read (an interior in the gallery of
   * visualisations, a perspective captioned as an elevation) is kept as a source and given to no reader. Absent, the
   * publisher's roles decide alone, as before; the result's `sources` says which was the case.
   */
  content?: ImageEmbedder
  /**
   * SHAPE-LIVE-01: what the analyzer is looking at, as it looks (`live.ts`): the sheet, the marks on it and what the
   * step is for. Write-only; never reaches the result or a hash.
   */
  live?: LiveSink
  /**
   * BUILDPLAN-ANALYZER-005K, experimental: the boundary's drawn-gap rule. Absent or OFF — the default, and all the
   * product ever runs — the boundary reads exactly as before; the research harness asks for ON to measure the rule.
   */
  drawnGapRule?: 'OFF' | 'ON'
  /** v3.54.12, research only: a separate vertical scale for an elevation from the ridge and terrain datums (`ReconstructionV2Options.elevationVerticalFromDatums`). The product never sets it. */
  elevationVerticalFromDatums?: boolean
  /** v3.54.12, research only: finish regions on upper-storey recessed walls too (`ReconstructionV2Options.upperStoreyFinishes`). */
  upperStoreyFinishes?: boolean
  /**
   * v3.54.2 pilot: a consultant's literal readings of named dimension labels (`@buildapp/source-metrics` consulted.ts),
   * each a third witness heard before a frame's scale is solved. Absent — the default and all the product runs — the
   * run is byte for byte what it was. Only the consultation loop (`consult.ts`) passes it.
   */
  consulted?: readonly ConsultedReading[]
  /** v3.54.2 pilot: the metric solver's cross-axis witness rule (`@buildapp/source-metrics`). Absent: off, as before. */
  crossAxisWitness?: boolean
  /** v3.54.2 pilot: a consultant's whole printed dimensions (`consulted-spans.ts`). Absent: off, as before. */
  consultedSpans?: readonly ConsultedSpan[]
  /** v3.54.15: a consultant's level marks on sections (`ConsultedLevel`), admitted only by the same drawing. Absent: off. */
  consultedLevels?: readonly ConsultedLevel[]
  /**
   * v3.54.3: secondary roof features a validated correction names (`@buildapp/reconstruction` roof-feature.ts), built
   * into the building before it is emitted, each applied or refused with a typed reason (`AnalysisRun.reconstruction
   * .roofFeatures`). Absent — the default — the run is what it was. Only the consultation loop passes it.
   */
  roofFeatures?: readonly RoofFeatureCorrection[]
  /**
   * v3.54.3: sides of a plan sheet a validated correction classified as closed by a glazed wall (CLASSIFY_BOUNDARY;
   * `@buildapp/reconstruction` `glazedEndClosure`). Absent — the default — the run is what it was.
   */
  glazedEnds?: ReadonlyArray<{ frameId: string; side: 'TOP' | 'BOTTOM' | 'LEFT' | 'RIGHT' }>
  /**
   * v3.54.3: the metric evidence of an earlier run of THIS package and graph with THESE consulted readings, to be used
   * instead of reading the printed dimensions again — for a candidate that differs from that run only after the metric
   * layer (a geometry correction). It must name this package (`sourcePackageHash`), or the run refuses to start: a
   * candidate never borrows another source's metric revision.
   */
  reuseMetrics?: MetricEvidenceSet
  /**
   * B1: a plan every strict reading refuses is delivered as a labelled approximation (default ON, `reconstructV2`'s
   * `approximatePlan`); OFF keeps the strict refusal.
   */
  approximatePlan?: 'ON' | 'OFF'
  /**
   * v3.54.14 (L-MS): a flat-colour sketch of an elevation, drawn locally from the API's typed contours at the frame's
   * exact size (`appearance/elevation-sketch.ts`), read by the SOLVER in place of that elevation's original picture.
   * The metric layer never sees it (a run that passes sketches passes `reuseMetrics` too, so its printed facts are the
   * run's it is compared with). Absent — the default — the run is what it was.
   */
  elevationSketches?: ReadonlyArray<{ frameId: string; raster: ReturnType<typeof decodeImage> }>
  /**
   * v3.54.14 (L-MS): finish outlines applied to the reconstructed model before its scene is compiled — appearance
   * observations (`appearance/contract.ts`) with each one's registration, keyed by its source byte hash. The consumer
   * refuses any change to the usable geometry, so every measurement stays the reconstruction's. Absent: as before.
   */
  appearance?: { observations: readonly AppearanceObservation[]; projections: Readonly<Record<string, ElevationProjection>> }
  /** H6 (ADR-H6-5): the house's palette measured on every elevation the run read (`appearance/palette.ts`): colour only. */
  palette?: PaletteMeasure
  /**
   * v3.54.14 (L-MS, `consult/choose.ts`): with sketches read by the solver, a wall's own tone may change only on a side
   * whose sketch passed the proportion check; on any other side it stays the model's the sketches were compared with.
   * Applied before `appearance`. Absent: as before.
   */
  wallTonesFrom?: { model: CanonicalBuildingModel; acceptedSides: readonly Facade[] }
  /**
   * v3.54.16: the model the correction executor (`consult/correct/execute.ts`) built from this run's own model — the same
   * model with committed patches, made by the commands the analyzer emits. Delivered instead of the reconstruction's
   * model only when that model is byte for byte the executor's base (`baseSha256` of its serialization); otherwise the
   * patches belong to another revision and are not applied (the trace says so and the result keeps the base).
   */
  patchedModel?: { baseSha256: string; model: CanonicalBuildingModel }
  /**
   * Stage L1: THE LOCAL DESCRIBER (`describe/local-describer.ts`) — the analyzer's own deterministic readers state what
   * the remote reader's description stated (the panes a window's elevation draws, a garage door's sections, a dormer on
   * the side it faces, and the structure as a record), and the statements go through the correction executor on this
   * run's model before the delivery rules. ON in the phone's local analysis (no remote reader there); absent or OFF, the
   * run is byte for byte what it was (every consulted path, every recorded replay). Never with `patchedModel`.
   */
  localDescribe?: 'ON' | 'OFF'
  /** Override the derived identity. The CLI does, to reproduce a sealed candidate under its sealed name. */
  identity?: Partial<AnalysisIdentity>
  signal?: AbortSignal
  progress?: (event: AnalysisProgress) => void
  /** Diagnostic lines from the solver, for a developer; never part of the result. */
  debug?: (message: string) => void
  /** The clock, for the result's timestamps only; never reaches a hash. */
  now?: () => Date
  /** A monotonic clock in milliseconds, for `AnalysisRun.timings` only; never reaches a hash. */
  clock?: () => number
  jobId?: string
  /**
   * Telemetry (005A): the phase, its counts and a heartbeat, from inside the
   * long loops, at most once a second. Never reaches a result or a hash.
   */
  telemetry?: (event: AnalysisTelemetry) => void
  /** Asked from inside the long loops, at most every 200 ms: true cancels the run at the next loop boundary. */
  pollCancel?: () => boolean
  /** Resident memory, sampled with the telemetry for the performance record. */
  rss?: () => number
  /** What each phase cost, told once the run ends however it ends: the performance record. */
  onPhaseStats?: (stats: PhaseStats[]) => void
}

/**
 * Where the time of one run went, in milliseconds of a monotonic clock. The
 * phases partition the run: acquisition (fetching or reading the package),
 * observation (classification and reading the drawings, or replaying a
 * graph), metric extraction (decoding the rasters and reading the printed
 * numbers), reconstruction (the v2 solver up to the serialized model),
 * compile (scene compile and bundle export) and verification (replay, round
 * trip, closure audit). Diagnostics only: never part of a result or a hash.
 */
export type AnalysisTimings = {
  acquisitionMs: number
  observationMs: number
  metricExtractionMs: number
  reconstructionMs: number
  compileMs: number
  verificationMs: number
  totalMs: number
}

/** Everything one run produced: the result a client sees, and the internals a CLI writes as artifacts. */
export type AnalysisRun = {
  result: LinkAnalysisResult
  pkg: SourcePackage
  graph: SourceObservationGraph
  metrics: MetricEvidenceSet
  reconstruction: ReconstructionV2Result
  /** The exact bytes of the scene bundle a client downloads. */
  sceneText: string
  closure: ClosureReport
  timings: AnalysisTimings
  /** What each step established, for this completed run. */
  trace: AnalysisTrace
  /** The plan decomposition, for overlays and a diagnostics bundle. */
  planDiagnostics: PlanDiagnosticsReport
  /** What each phase cost. Diagnostics only: never part of a result or a hash. */
  phases: PhaseStats[]
  /** Stage L1: what the local describer stated and what the executor did with it (only with `localDescribe: 'ON'`). */
  localDescribe?: LocalDescribeRecord
}

/** The solver's phases, as telemetry phases. */
const SOLVER_PHASE: Record<ReconstructionV2Phase, AnalysisPhaseId> = {
  REGISTRATION: 'REGISTER_VIEWS',
  TOPOLOGY: 'SOLVE_TOPOLOGY',
  METRICS: 'SOLVE_METRICS',
  MODEL: 'BUILD_MODEL',
}

const PHASE_STAGE: Record<ReconstructionV2Phase, AnalysisStage> = {
  REGISTRATION: FAILURE_STAGE.REGISTRATION,
  TOPOLOGY: FAILURE_STAGE.TOPOLOGY,
  METRICS: FAILURE_STAGE.METRICS,
  MODEL: FAILURE_STAGE.MODEL,
}

const DRAWING_DOCUMENTS = new Set(['FLOOR_PLAN', 'ELEVATION', 'SECTION', 'SITE_PLAN', 'PERSPECTIVE_RENDER'])
/** The documents a building is reconstructed from. A render is a picture of the house, not a drawing of it. */
const TECHNICAL_DOCUMENTS = new Set(['FLOOR_PLAN', 'ELEVATION', 'SECTION', 'SITE_PLAN'])

/** A fetch that also stops when the run is cancelled. */
function cancellableDeps(deps: FetchDeps | undefined, signal: AbortSignal | undefined, onFetch: () => void): FetchDeps {
  const inner = deps?.fetchImpl ?? fetch
  const fetchImpl = ((input: Parameters<typeof fetch>[0], init?: RequestInit) => {
    onFetch()
    const signals = [init?.signal, signal].filter((s): s is AbortSignal => !!s)
    return inner(input, { ...init, signal: signals.length > 0 ? anySignal(signals) : undefined })
  }) as typeof fetch
  return { ...deps, fetchImpl }
}

/**
 * v3.51 ANY-LINK-4: a run, and — where its plan sheets have a second admissible reading size and the solver refused
 * the first reading — one more run on the same sealed package with the sheets read at that size.
 *
 * A plan sheet drawn finer than the readers' measured range is read at a smaller size, and there is no single right
 * one (source-cv/reading-size.ts: two measures of its typical wall). Measured on two sheets of one publisher, each
 * reads at one of the two sizes and is refused at the other. So the first measure is tried first — every run that
 * succeeds today is this run, unchanged — and only a solver refusal on sheets the other measure would read at another
 * size asks for the second. The second reading passes every gate the first would have; if it is refused too, the
 * first refusal is the run's answer. Sheets no larger than the measured range have one reading size and never come here.
 */
export async function runAnalysis(input: AnalysisInput, options: AnalysisOptions): Promise<AnalysisRun> {
  try {
    return await runAnalysisAt(input, options, { measure: 'EVERY_BAND' })
  } catch (first) {
    const e = first instanceof AnalysisError ? first : undefined
    const pkg = e?.attachments?.pkg
    const sheets = e?.attachments?.rereadable ?? []
    if (!e || e.code !== 'RECONSTRUCTION_FAILED' || !pkg || sheets.length === 0 || options.signal?.aborted) throw first
    try {
      return await runAnalysisAt({ kind: 'PACKAGE', pkg }, options, { measure: 'WALL_LONG_BANDS', after: { reasonCode: e.detail.reasonCode ?? e.code, sheets } })
    } catch (second) {
      const s = second instanceof AnalysisError ? second : undefined
      // a cancellation of the second reading is the run's cancellation; any other outcome leaves the first refusal standing
      if (s && (s.code === 'CANCELLED' || s.code === 'TIMEOUT')) throw second
      throw first
    }
  }
}

type PlanReading = { measure: ReadingMeasure; after?: { reasonCode: string; sheets: Array<{ assetId: string; readAt: { width: number; height: number }; otherwiseAt: { width: number; height: number } }> } }

async function runAnalysisAt(input: AnalysisInput, options: AnalysisOptions, reading: PlanReading): Promise<AnalysisRun> {
  const now = options.now ?? (() => new Date())
  const clock = options.clock ?? (() => performance.now())
  const startedAt = now().toISOString()
  // a sealed package may carry a vector sheet: its rasteriser starts through a promise (source-package/image.ts)
  await startDecoders()
  const t0 = clock()
  let mark = t0
  const lap = (): number => {
    const t = clock()
    const ms = t - mark
    mark = t
    return Math.round(ms)
  }
  const { signal } = options
  let last = -1
  let current: AnalysisStage = 'ACQUIRING_SOURCE'
  const trace = new TraceRecorder(clock, t0)
  const report = (stage: AnalysisStage, fraction = 0, detail?: string): void => {
    current = stage
    const event = progressEvent(stage, fraction, detail)
    // monotone by construction; a report that would move the bar back is dropped
    if (event.progress < last) return
    last = event.progress
    options.progress?.(event)
  }
  // The loops' ticks become telemetry here; nothing recorded is read back by the computation.
  const checkpoint = createCheckpoint({ clock, now, signal, pollCancel: options.pollCancel, emit: options.telemetry, overall: () => Math.max(0, last), rss: options.rss })
  // While the run awaits the network or the disk the loops are not ticking; a timer says so.
  // 005H: while a recogniser batch runs, the work is in its worker: the heartbeat says COMPUTE, not IO_WAIT.
  let externalBusy = false
  const heartbeat = options.telemetry ? setInterval(() => checkpoint.idle(externalBusy ? 'COMPUTE' : 'IO_WAIT'), 1000) : undefined
  heartbeat?.unref?.()
  // What the run has so far, for a failure's diagnostics bundle.
  let pkgSoFar: SourcePackage | undefined
  let routeKind: 'SPECIALIST' | 'GENERIC' | 'SEALED' = 'SEALED'
  let graphSoFar: SourceObservationGraph | undefined
  // v3.46: what the content check saw on each picture, kept for a run that fails later (an observation is not lost
  // because a later stage could not use it)
  let contentSoFar: ContentVerdict[] | undefined
  let metricsSoFar: MetricEvidenceSet | undefined
  let rereadableSoFar: Array<{ assetId: string; readAt: { width: number; height: number }; otherwiseAt: { width: number; height: number } }> = []
  // each picture at its frame's size: a plan sheet read at a reading size is handed on at that size (source-cv/reading-size.ts)
  const rasterCache = frameRasters()
  const sheetSizes = new Map<string, { width: number; height: number }>()

  const liveView = liveEmitter(options.live)
  try {
    // --- ACQUIRING_SOURCE ---------------------------------------------------
    report('ACQUIRING_SOURCE', 0, input.kind === 'URL' ? 'fetching the project page' : 'reading a sealed source package')
    liveView.emit({ step: 'FETCHING', stage: 'ACQUIRING_SOURCE', sheet: null, keepsLastSheet: false, detail: input.kind === 'URL' ? 'fetching the project page and its pictures' : 'reading a sealed source package' })
    checkpoint.phase('ACQUIRE_PAGE')
    throwIfAborted(signal)
    let pkg: SourcePackage
    let sourceUrl: string
    if (input.kind === 'URL') {
      const url = validateAnalysisUrl(input.url, options.adapters)
      sourceUrl = url.toString()
      let fetched = 0
      pkg = await acquireSourcePackage(sourceUrl, options.adapters, {
        cache: options.cache,
        policy: options.policy,
        offline: options.offline,
        probeResolutionCandidates: options.probeResolutionCandidates,
        assetConcurrency: options.assetConcurrency,
        honourReservations: options.honourReservations,
        checkpoint,
        onRoute: (route) => {
          checkpoint.phase('ACQUIRE_ASSETS')
          routeKind = route.kind
          report('ACQUIRING_SOURCE', 0.1, route.kind === 'SPECIALIST' ? `read by the ${route.adapter.id} reader` : `inspected as a project page (confidence ${route.classification.confidence})`)
        },
        deps: cancellableDeps(options.deps, signal, () => {
          fetched += 1
          report('ACQUIRING_SOURCE', 0, `${fetched} address${fetched === 1 ? '' : 'es'} fetched`)
        }),
      })
    } else {
      pkg = SourcePackageSchema.parse(input.pkg)
      sourceUrl = pkg.canonicalUrl
    }
    pkgSoFar = pkg
    throwIfAborted(signal)
    liveView.counts.images = pkg.assets.length
    const acquisitionMs = lap()
    {
      const failureCodes: Record<string, number> = {}
      for (const f of pkg.failures) failureCodes[`failed_${f.code}`] = (failureCodes[`failed_${f.code}`] ?? 0) + 1
      trace.record('ACQUIRING_SOURCE', input.kind === 'URL' ? 'FETCH' : 'SEALED_PACKAGE', 'PASSED', { route: routeKind, adapter: pkg.adapter.id, assets: pkg.assets.length, variants: pkg.assets.reduce((a, x) => a + x.variants.length, 0), addressesNotUsed: pkg.failures.length, planAddressesLost: lostPlanAddresses(pkg).length, ...failureCodes })
    }

    // --- CLASSIFYING_SOURCES ------------------------------------------------
    // The roles were claimed during acquisition; this is where they are counted,
    // and where a page with nothing to read stops before any drawing is read.
    report('CLASSIFYING_SOURCES', 0)
    checkpoint.phase('CLASSIFY', { total: pkg.assets.length })
    const byDocument: Record<string, number> = {}
    for (const a of pkg.assets) byDocument[a.roles.document] = (byDocument[a.roles.document] ?? 0) + 1
    const drawings = pkg.assets.filter((a) => DRAWING_DOCUMENTS.has(a.roles.document)).length
    // v3.51 ANY-LINK: where a content classifier runs, a page whose words name no drawing is first asked what its
    // pictures show (`analyzeSourcePackage` promotes an unlabelled picture to the role its pixels show); the stop is
    // then decided on what was actually read, below
    const noDrawingStop = (documents: Record<string, number>, technicalCount: number): AnalysisError => {
      const incomplete = technicalCount > 0
      const message = incomplete ? 'the page exposes no floor plan and no elevation; a building cannot be reconstructed from the rest' : 'the page exposes no plan, elevation or section this analyzer reads'
      const code = incomplete ? 'SOURCE_INCOMPLETE' : 'NO_DRAWINGS'
      trace.record('CLASSIFYING_SOURCES', 'ROLES', 'FAILED', { drawings, ...documents }, { reasonCode: code, detail: message })
      return new AnalysisError(code, message, { reasonCode: 'PLAN_NOT_FOUND', stage: 'CLASSIFYING_SOURCES', substage: 'ROLES', title: incomplete ? 'The project page has no floor plan' : 'No drawings to read', diagnostics: { drawings, ...documents } })
    }
    const askPixels = !!options.content && !(input.kind === 'PACKAGE' && input.graph) && pkg.assets.some((a) => a.roles.document === 'UNKNOWN')
    if ((byDocument.FLOOR_PLAN ?? 0) === 0 && (byDocument.ELEVATION ?? 0) === 0 && !askPixels) {
      // No technical drawing at all (renders are pictures, not drawings), or drawings but
      // neither of the two a building is reconstructed from. The first is a page without
      // drawings; the second is a project whose page is incomplete for this purpose, and
      // it is said as that, not as "no drawings".
      const technical = pkg.assets.filter((a) => TECHNICAL_DOCUMENTS.has(a.roles.document)).length
      const incomplete = technical > 0
      const message = incomplete ? 'the page exposes no floor plan and no elevation; a building cannot be reconstructed from the rest' : 'the page exposes no plan, elevation or section this analyzer reads'
      const code = incomplete ? 'SOURCE_INCOMPLETE' : 'NO_DRAWINGS'
      trace.record('CLASSIFYING_SOURCES', 'ROLES', 'FAILED', { drawings, ...byDocument }, { reasonCode: code, detail: message })
      throw new AnalysisError(code, message, { reasonCode: 'PLAN_NOT_FOUND', stage: 'CLASSIFYING_SOURCES', substage: 'ROLES', title: incomplete ? 'The project page has no floor plan' : 'No drawings to read', diagnostics: { drawings, ...byDocument } })
    }
    trace.record('CLASSIFYING_SOURCES', 'ROLES', 'PASSED', { drawings, ...byDocument })
    report('CLASSIFYING_SOURCES', 1, `${drawings} drawing${drawings === 1 ? '' : 's'} of ${pkg.assets.length} assets`)
    throwIfAborted(signal)

    // --- EXTRACTING_OBSERVATIONS --------------------------------------------
    const bytesFor = async (assetUrl: string): Promise<{ bytes: Uint8Array; mediaType: string } | null> => {
      throwIfAborted(signal)
      return options.cache.get(assetUrl)
    }
    let graph: SourceObservationGraph
    let visionMode: VisionMode
    let visionProvider: string | null = null
    let visionAttempted = 0
    let visionAccepted = 0
    let contentVerdicts: ContentVerdict[] = []
    let skippedAssets: Array<{ assetId: string; reason: string }> = []
    let contentClassifier: SourceInspection['classifier'] = null
    if (input.kind === 'PACKAGE' && input.graph) {
      graph = input.graph
      visionMode = 'REPLAYED_GRAPH'
      report('EXTRACTING_OBSERVATIONS', 0.65, 'observation graph replayed')
    } else {
      report('EXTRACTING_OBSERVATIONS', 0)
      checkpoint.phase('OBSERVE_ASSETS', { total: pkg.assets.length })
      const vision = options.vision ?? nullVisionReasoner()
      const analysis = await analyzeSourcePackage(pkg, {
        bytes: bytesFor,
        ...(options.preferOriginalSheets ? { onDecoded: rasterCache.set } : {}),
        vision,
        checkpoint,
        readingMeasure: reading.measure,
        ...(options.content ? { content: options.content } : {}),
        ...(signal ? { signal } : {}),
        onSheet: (e) => {
          if (e.step === 'DRAWING_READ') sheetSizes.set(e.asset.id, e.size)
          const sheet = sheetOf(e.asset, sheetSizes.get(e.asset.id))
          if (e.step === 'CONTENT_CHECK') liveView.emit({ step: 'CONTENT_CHECK', stage: 'EXTRACTING_OBSERVATIONS', sheet, detail: 'what this picture shows' })
          else if (e.step === 'CONTENT_REFUSED') {
            liveView.counts.imagesRefused += 1
            liveView.emit({ step: 'CONTENT_REFUSED', stage: 'EXTRACTING_OBSERVATIONS', sheet, detail: e.verdict.why })
          } else if (e.step === 'READING_DRAWING') liveView.emit({ step: 'READING_DRAWING', stage: 'EXTRACTING_OBSERVATIONS', sheet, detail: `reading the ${e.asset.roles.document.toLowerCase().replace(/_/g, ' ')}` })
          else {
            liveView.counts.imagesRead += 1
            liveView.emit({ step: 'DRAWING_READ', stage: 'EXTRACTING_OBSERVATIONS', sheet, detail: `${e.observations.length} observation${e.observations.length === 1 ? '' : 's'} on the ${e.asset.roles.document.toLowerCase().replace(/_/g, ' ')}`, marks: observationMarks(e.observations) })
          }
        },
        // only the graph is used from here on: release each drawing's masks as soon as it is read
        retainPrepared: false,
        // reading the drawings is about two thirds of this stage, the printed dimensions the rest
        onAsset: (index, total) => report('EXTRACTING_OBSERVATIONS', total === 0 ? 0.65 : (0.65 * index) / total, index < total ? `drawing ${index + 1} of ${total}` : undefined),
      })
      graph = analysis.graph
      contentVerdicts = analysis.content
      rereadableSoFar = analysis.rereadable
      if (reading.after) trace.record('EXTRACTING_OBSERVATIONS', 'PLAN_SHEETS_REREAD', 'DEGRADED', { sheets: reading.after.sheets.length }, { reasonCode: 'FIRST_READING_REFUSED', detail: `the first reading of the plan was refused (${reading.after.reasonCode}); ${reading.after.sheets.map((r) => `${r.assetId}: read at ${r.readAt.width}×${r.readAt.height} px, now at ${r.otherwiseAt.width}×${r.otherwiseAt.height} px`).join('; ')} — the size its wall-long bands ask for` })
      if (analysis.readingSizes.length > 0) trace.record('EXTRACTING_OBSERVATIONS', 'PLAN_SHEETS', 'DEGRADED', { reduced: analysis.readingSizes.length, maxTypicalWallPx: Math.max(...analysis.readingSizes.map((r) => r.typicalWallPx)), maxReduction: Math.max(...analysis.readingSizes.map((r) => r.reduction)) }, { detail: analysis.readingSizes.map((r) => `${r.assetId}: drawn at ${r.decoded.width}×${r.decoded.height} px with walls about ${r.typicalWallPx} px thick, finer than the plan readers' measured range; read at ${r.readAt.width}×${r.readAt.height} px`).join('; ') })
      skippedAssets = analysis.skipped
      contentClassifier = analysis.contentClassifier
      const live = vision.provider.id !== 'vision.none' && vision.available() && analysis.vision.attempted > 0
      // a request the null provider declined is not an attempt worth reporting
      visionAttempted = live ? analysis.vision.attempted : 0
      visionAccepted = live ? analysis.vision.accepted : 0
      visionMode = live ? 'LIVE_PROVIDER' : 'DETERMINISTIC_ONLY'
      visionProvider = live ? `${vision.provider.id}/${vision.provider.model}` : null
    }
    graphSoFar = graph
    for (const f of graph.coordinateFrames) sheetSizes.set(f.assetId, f.size)
    rasterCache.useFrames(graph.coordinateFrames)
    contentSoFar = contentVerdicts
    if ((byDocument.FLOOR_PLAN ?? 0) === 0 && (byDocument.ELEVATION ?? 0) === 0 && askPixels) {
      const read: Record<string, number> = {}
      for (const f of graph.coordinateFrames) read[f.roles.document] = (read[f.roles.document] ?? 0) + 1
      if ((read.FLOOR_PLAN ?? 0) === 0 && (read.ELEVATION ?? 0) === 0) throw noDrawingStop({ ...byDocument, ...read }, graph.coordinateFrames.filter((f) => TECHNICAL_DOCUMENTS.has(f.roles.document)).length + pkg.assets.filter((a) => TECHNICAL_DOCUMENTS.has(a.roles.document)).length)
      trace.record('CLASSIFYING_SOURCES', 'ROLES_FROM_PIXELS', 'DEGRADED', { ...read }, { detail: 'the page\'s words name no floor plan or elevation; unlabelled pictures were read by what their pixels show' })
    }
    throwIfAborted(signal)
    const observationMs = lap()
    trace.record('EXTRACTING_OBSERVATIONS', 'OBSERVATIONS', 'PASSED', { frames: graph.coordinateFrames.length, observations: graph.observations.length, relations: graph.relations.length, vision: visionMode })
    report('EXTRACTING_OBSERVATIONS', 0.65, 'reading printed dimensions and callouts')

    const needed = options.preferOriginalSheets && !options.appearance ? new Set(graph.coordinateFrames.map(f => f.variantByteHash)) : undefined
    checkpoint.phase('DECODE_RASTERS', { total: pkg.assets.length })
    for (const [index, asset] of pkg.assets.entries()) {
      checkpoint.tick({ done: index, assetIndex: index + 1, assetTotal: pkg.assets.length })
      const variant = selectedVariant(asset)
      if (rasterCache.has(variant.byteHash) || (needed && !needed.has(variant.byteHash))) continue
      const fetched = await bytesFor(variant.url)
      if (!fetched) continue
      try {
        rasterCache.set(variant.byteHash, decodeImage(fetched.bytes))
      } catch {
        rasterCache.set(variant.byteHash, undefined)
      }
    }
    const identity: AnalysisIdentity = { ...identityOf(pkg, options.adapters), ...options.identity }
    const raster = (frame: { variantByteHash: string }): ReturnType<typeof decodeImage> | undefined => rasterCache.get(frame.variantByteHash)
    // The metric pass is most of a run and reads one frame at a time: the stage's bar moves
    // with the frames (from where the drawings left it to the end of the stage), and the
    // telemetry says which frame and what inside it.
    checkpoint.phase('METRIC_FRAMES')
    const metricCheckpoint: Checkpoint = {
      phase: (id, o) => checkpoint.phase(id, o),
      tick: (w) => {
        if (w?.done !== undefined && w.total) report('EXTRACTING_OBSERVATIONS', 0.65 + 0.35 * (w.done / w.total), `frame ${w.done + 1} of ${w.total}`)
        checkpoint.tick(w)
      },
    }
    // 005H: the external recogniser reads each plan's labels in one batch, under its own sub-phase; whatever happens,
    // it is released here — its worker and its memory gone — before the solver starts.
    let recogniserMs = 0
    let releaseFailure: RecogniserFailureKind | undefined
    const reader = options.recogniser
    // The recogniser as the reading sees it: timed, marked busy, and a failure of its own named as such.
    const timed: LabelRecogniser | undefined = reader && {
      id: reader.id,
      model: reader.model,
      runtime: reader.runtime,
      ...(reader.runtimeSha256 ? { runtimeSha256: reader.runtimeSha256 } : {}),
      recognise: async (crops, o) => {
        const started = clock()
        externalBusy = true
        try {
          return await reader.recognise(crops, o)
        } catch (error) {
          if (signal?.aborted || (error as { name?: unknown } | null)?.name === 'AbortError') throw error
          throw new RecogniserFailure(error)
        } finally {
          externalBusy = false
          recogniserMs += clock() - started
        }
      },
    }
    let metrics: MetricEvidenceSet
    if (options.reuseMetrics && options.reuseMetrics.sourcePackageHash !== pkg.contentHash) throw new Error('reuseMetrics: the metric evidence handed in is of another source package')
    try {
      metrics = options.reuseMetrics ?? await extractMetricEvidenceAsync({
        checkpoint: metricCheckpoint,
        deferPlanCopies: options.preferOriginalSheets,
        onPlanCopy: (copy, primary) => trace.record('EXTRACTING_OBSERVATIONS', 'PLAN_COPY', 'PASSED', { copy, primary }),
        sourcePackageId: pkg.id,
        sourcePackageHash: pkg.contentHash,
        graph,
        slug: identity.slug,
        raster,
        specifications: pkg.publishedSpecifications,
        specificationHash: publishedSpecificationsHash(pkg.publishedSpecifications),
        ...(options.consulted && options.consulted.length > 0 ? { consulted: options.consulted } : {}),
        ...(options.crossAxisWitness ? { crossAxisWitness: true } : {}),
        ...(options.consultedSpans && options.consultedSpans.length > 0 ? { consultedSpans: options.consultedSpans } : {}),
        ...(options.consultedLevels && options.consultedLevels.length > 0 ? { consultedLevels: options.consultedLevels } : {}),
        recogniser: timed,
        signal,
        onRecognise: (e) => checkpoint.tick({ subphase: { id: 'OCR_EXTERNAL', label: 'recognising dimension labels' }, counters: { label: e.done, labelsTotal: e.total } }),
        onFrame: (e) => {
          const asset = pkg.assets.find((a) => a.id === e.frame.assetId)
          if (!asset) return
          if (e.phase === 'START') return liveView.emit({ step: 'READING_NUMBERS', stage: 'EXTRACTING_OBSERVATIONS', sheet: sheetOf(asset, sheetSizes.get(asset.id)), detail: 'reading the numbers printed on this sheet' })
          liveView.counts.ocrCandidates += e.tokens.length
          liveView.counts.measurementsRead += e.evidence.length
          liveView.emit({ step: 'NUMBERS_READ', stage: 'EXTRACTING_OBSERVATIONS', sheet: sheetOf(asset, sheetSizes.get(asset.id)), detail: `${e.tokens.length} text candidate${e.tokens.length === 1 ? '' : 's'}, ${e.evidence.length} reading${e.evidence.length === 1 ? '' : 's'} bound to a line or a callout`, marks: [...evidenceMarks(e.evidence, () => 'READ'), ...tokenMarks(e.tokens, e.evidence)] })
        },
      })
    } finally {
      // released here whatever happened; a failure to release is recorded, never put in place of the run's own error
      try {
        await reader?.release?.()
      } catch (error) {
        releaseFailure = recogniserFailureKind(error)
      }
    }
    metricsSoFar = metrics
    throwIfAborted(signal)
    const metricExtractionMs = lap()
    const recogniser = reader ? { ...recogniserSummaryOf(reader, metrics, Math.round(recogniserMs)), ...(releaseFailure ? { releaseFailure } : {}) } : undefined
    trace.record('EXTRACTING_OBSERVATIONS', 'METRIC_EVIDENCE', 'PASSED', {
      evidence: metrics.evidence.length,
      chains: metrics.chains.length,
      registrations: metrics.coordinateRegistrations.length,
      callouts: metrics.evidence.filter((e) => e.kind === 'OPENING_CALLOUT').length,
      levelDatums: metrics.evidence.filter((e) => e.kind === 'LEVEL_DATUM').length,
      scalesRefused: metrics.unresolved.filter((u) => u.id.startsWith('gap-scale-implausible')).length,
      undecodable: metrics.unresolved.filter((u) => u.id.startsWith('gap-undecodable')).length,
      ...(recogniser ? { externalReadings: recogniser.crops, externalCorroborating: recogniser.corroborating, externalDisagreements: recogniser.disagreements } : {}),
    })

    // --- REGISTERING_VIEWS … BUILDING_MODEL (the solver reports its own phases)
    liveView.emit({ step: 'SOLVING', stage: 'REGISTERING_VIEWS', sheet: null, detail: 'registering the views and building the house from what was read' })
    let resolving = false
    const sketchOf = new Map((options.elevationSketches ?? []).map((x) => [x.frameId, x.raster]))
    const solverRaster = sketchOf.size === 0 ? raster : (frame: { variantByteHash: string; id?: string }): ReturnType<typeof decodeImage> | undefined => (frame.id !== undefined && sketchOf.get(frame.id)) || raster(frame)
    const reconstruction = reconstructV2({
      debug: options.debug,
      ...(options.approximatePlan ? { approximatePlan: options.approximatePlan } : {}),
      modelId: identity.modelId,
      label: identity.label,
      slug: identity.slug,
      sourcePackageId: pkg.id,
      sourcePackageHash: pkg.contentHash,
      graph,
      metrics,
      raster: solverRaster,
      publishedAreas: pkg.publishedFacts,
      publishedRooms: pkg.publishedRooms,
      statedRoofPitchesDeg: statedRoofPitches(pkg.publishedSpecifications ?? []),
      onPhase: (phase) => {
        report(PHASE_STAGE[phase], 0)
        checkpoint.phase(SOLVER_PHASE[phase])
        liveView.emit({ step: 'SOLVING', stage: PHASE_STAGE[phase], sheet: null, detail: `solver: ${String(phase).toLowerCase().replace(/_/g, ' ')}` })
      },
      checkpoint,
      resolverProgress: (e) => {
        if (!resolving) {
          resolving = true
          checkpoint.phase('PLAN_RESOLUTION')
        }
        checkpoint.tick({ done: e.index, total: e.total, candidateIndex: e.index, candidateTotal: e.total, subphase: e.stage === 1 ? { id: 'READINGS', label: 'weighing a reading of the plan' } : { id: 'COMPOSITIONS', label: 'composing a reading in full' } })
      },
      trace: (e) => trace.record(PHASE_STAGE[e.phase], e.substage, e.status, e.counts, { reasonCode: e.reasonCode, detail: e.detail }),
      ...(options.drawnGapRule === 'ON' ? { drawnGapRule: 'ON' as const } : {}),
      ...(options.elevationVerticalFromDatums === true ? { elevationVerticalFromDatums: true } : {}),
      ...(options.upperStoreyFinishes === true ? { upperStoreyFinishes: true } : {}),
      ...(options.roofFeatures && options.roofFeatures.length > 0 ? { roofFeatures: options.roofFeatures } : {}),
      ...(options.glazedEnds && options.glazedEnds.length > 0 ? { glazedEnds: options.glazedEnds } : {}),
    })
    throwIfAborted(signal)
    if (options.wallTonesFrom) {
      const chosen = chooseDelivered({ metricModel: options.wallTonesFrom.model, formModel: reconstruction.model, formAccepted: true, acceptedSides: options.wallTonesFrom.acceptedSides })
      ;(reconstruction as { model: typeof reconstruction.model }).model = chosen.model
      if (chosen.record.kept.length > 0) trace.record('BUILDING_MODEL', 'WALL_TONES', 'PASSED', { kept: chosen.record.kept.length })
    }
    if (options.appearance && options.appearance.observations.length > 0) {
      // v3.55.3 stage F: the source pictures' pixels, for each class's measured colour
      const applied = applyAppearance(reconstruction.model, options.appearance.observations, (_f, h) => options.appearance?.projections[h], { rasterOf: (hash) => rasterCache.get(hash) })
      ;(reconstruction as { model: typeof reconstruction.model }).model = applied.model
    }
    if (options.palette && options.palette.length > 0) {
      // H6 (ADR-H6-5): after the finish consumer's own measurement (made on the readings it laid only), the palette of
      // every elevation read — the same rule on all of them; materials only, the geometry untouched
      const painted = applyPalette(reconstruction.model, options.palette)
      ;(reconstruction as { model: typeof reconstruction.model }).model = painted.model
      if (painted.applied.length > 0) trace.record('BUILDING_MODEL', 'PALETTE', 'PASSED', { materials: painted.applied.length })
    }
    let localDescribe: LocalDescribeRecord | undefined
    if (options.localDescribe === 'ON' && !options.patchedModel) {
      // stage L1: the analyzer's own readers describe the house on the pictures the solver registered, and the
      // statements are executed as a remote reader's were (the same executor, the same catalogue)
      checkpoint.tick({ subphase: { id: 'LOCAL_DESCRIBE', label: 'describing the elevations' } })
      const views = viewsOfRun(reconstruction.facadeAlignment.views)
      const pictures: BindPicture[] = []
      for (const v of views) {
        if (pictures.some((q) => q.frameId === v.frameId)) continue
        const f = graph.coordinateFrames.find((x) => x.id === v.frameId)
        const r = f ? raster(f) : undefined
        if (f && r) pictures.push({ n: pictures.length + 1, frameId: f.id, projection: f.roles.projection, transform: { x0: 0, y0: 0, scale: 1 }, raster: r, sourceByteHash: f.variantByteHash })
      }
      const printedLevels = metrics.evidence.filter((e) => e.kind === 'LEVEL_DATUM' && typeof e.value === 'number').map((e) => e.value as number)
      // the rectangle each opening's reading drew, back in its picture's pixels (the inverse of the view's projection)
      const fa = reconstruction.facadeAlignment
      const drawn = fa.comparisons.flatMap((c) => {
        const rd = c.openingId && c.readingId ? fa.readings.find((x) => x.id === c.readingId) : undefined
        const fv = rd ? fa.views.find((x) => x.frameId === rd.frameId) : undefined
        if (!rd || !fv || !c.openingId) return []
        const p = fv.projection
        const xa = (rd.from - p.alongAtPx0) / (p.alongSign * p.mpp)
        const xb = (rd.to - p.alongAtPx0) / (p.alongSign * p.mpp)
        return [{ openingId: c.openingId, frameId: rd.frameId, box: { x0: Math.min(xa, xb), x1: Math.max(xa, xb), y0: p.zeroRow - rd.headY / p.mpp, y1: p.zeroRow - rd.sillY / p.mpp } }]
      })
      const described = describeAndApply({ model: reconstruction.model, views, pictures, drawn, printedLevels, facts: pkg.publishedFacts })
      ;(reconstruction as { model: typeof reconstruction.model }).model = described.model
      localDescribe = described.record
      const kept = described.record.executed.filter((x) => x.status === 'COMMITTED').length
      trace.record('BUILDING_MODEL', 'LOCAL_DESCRIBE', 'PASSED', { statements: described.record.statements.length, committed: kept, notStated: described.record.notStated.length })
    }
    if (options.patchedModel) {
      const base = sha256(serializeModel(reconstruction.model))
      // v3.58.0: corrections are made on the model a run DELIVERS — after the delivery rules below — so the base they
      // name is this run's model after the rules. Comparing it with the model before the rules (v3.54.16, written
      // before the rules existed) never agreed once a rule changed anything, and every kept correction was dropped
      // as PATCH_BASE_MISMATCH. The patched model then takes the rules like any other, which are idempotent.
      const delivered = base === options.patchedModel.baseSha256 ? base : sha256(serializeModel(applyDeliveryRules(reconstruction.model).model))
      if (delivered === options.patchedModel.baseSha256) {
        ;(reconstruction as { model: typeof reconstruction.model }).model = options.patchedModel.model
        trace.record('BUILDING_MODEL', 'CORRECTIONS', 'PASSED', { patched: 1 })
      } else trace.record('BUILDING_MODEL', 'CORRECTIONS', 'DEGRADED', { patched: 0 }, { reasonCode: 'PATCH_BASE_MISMATCH', detail: `the corrections were made on ${options.patchedModel.baseSha256.slice(0, 12)}; this run built ${base.slice(0, 12)}` })
    }
    {
      // v3.55 delivery rules (`applyDeliveryRules`): joinery modules, one plate per gable frame, one ground base.
      const rules = applyDeliveryRules(reconstruction.model)
      ;(reconstruction as { model: typeof reconstruction.model }).model = rules.model
      const r = rules.record
      if (r.joinery.length + r.gableFrames.length + r.groundBase.deepened.length + (r.groundBase.filled?.length ?? 0) > 0)
        trace.record('BUILDING_MODEL', 'DELIVERY_RULES', 'PASSED', { modules: r.joinery.length, opening: r.joinery.filter((a) => a.module.type !== 'WINDOW_FIXED').length, gableFrames: r.gableFrames.length, groundFilled: r.groundBase.filled?.length ?? 0 })
    }
    const model = reconstruction.model
    const modelText = serializeModel(model)
    const reconstructionMs = lap()
    trace.record('BUILDING_MODEL', 'SEAL', reconstruction.partialPreview ? 'DEGRADED' : 'PASSED', { commands: reconstruction.candidate.program.length, masses: reconstruction.building.masses.length, unresolved: reconstruction.unresolved.length, ...(reconstruction.partialPreview ? { partialPreview: true, refusals: reconstruction.partialPreview.failures.length } : {}) }, reconstruction.partialPreview ? { reasonCode: 'PARTIAL_3D_PREVIEW' } : {})
    report('BUILDING_MODEL', 1)
    {
      // what the model did with each sheet's readings: the plans it was built from first, then the other sheets
      const used = new Map(reconstruction.ledger.records.filter((r) => r.evidenceKind === 'METRIC').map((r) => [r.evidenceId, r]))
      liveView.counts.measurementsUsed = [...used.values()].filter((r) => r.disposition === 'USED_IN_MODEL' || r.disposition === 'USED_AS_CORROBORATION').length
      liveView.counts.openingsBuilt = reconstruction.building.openings.length + reconstruction.building.sharedDoors.length
      // the model element a reading went into: the emitter's binding of its feature, never the feature's name alone
      const boundTo = new Map<string, string>()
      for (const b of reconstruction.featureGraph.bindings) if (!boundTo.has(b.solvedFeatureId)) boundTo.set(b.solvedFeatureId, b.objectId)
      const elementOfFeature = (fid: string | undefined): string | undefined => (fid ? boundTo.get(fid) ?? boundTo.get(`feat-${fid}`) : undefined)
      liveView.counts.elementsFromReadings = new Set([...used.values()].filter((r) => r.disposition === 'USED_IN_MODEL').map((r) => elementOfFeature(r.featureId)).filter((x): x is string => x !== undefined)).size
      liveView.counts.hypotheses = reconstruction.featureGraph.hypotheses.length
      const planIds = new Set(reconstruction.registrations.plans.map((p) => p.frameId))
      const frames = [...graph.coordinateFrames].sort((a, b) => Number(planIds.has(b.id)) - Number(planIds.has(a.id)) || a.id.localeCompare(b.id))
      for (const f of frames) {
        const ev = metrics.evidence.filter((e) => e.frameId === f.id)
        const asset = pkg.assets.find((a) => a.id === f.assetId)
        if (!asset || ev.length === 0) continue
        const status = (e: MetricEvidence): LiveMark['status'] => {
          const r = used.get(e.id)
          return !r ? 'READ' : r.disposition === 'USED_IN_MODEL' || r.disposition === 'USED_AS_CORROBORATION' ? 'ACCEPTED' : r.disposition === 'UNRESOLVED' ? 'READ' : 'REJECTED'
        }
        liveView.emit({ step: 'BUILT_FROM', stage: 'BUILDING_MODEL', sheet: sheetOf(asset, sheetSizes.get(asset.id)), detail: planIds.has(f.id) ? 'the plan the walls were built from: each reading as the model used or refused it' : 'this sheet’s readings as the model used or refused them', marks: evidenceMarks(ev, status, (e) => elementOfFeature(used.get(e.id)?.featureId)) })
      }
    }

    // --- COMPILING_SCENE ----------------------------------------------------
    report('COMPILING_SCENE', 0)
    checkpoint.phase('COMPILE_SCENE')
    liveView.emit({ step: 'COMPILING', stage: 'COMPILING_SCENE', sheet: null, detail: 'compiling the 3D scene from the model' })
    let scene: ReturnType<typeof compileBuilding>
    try {
      scene = compileBuilding(model)
    } catch {
      trace.record('COMPILING_SCENE', 'COMPILE', 'FAILED', {}, { reasonCode: 'SCENE_COMPILE_FAILED' })
      throw reconstructionError('SCENE_COMPILE_FAILED', 'COMPILING_SCENE', 'COMPILE', 'the geometry compiler could not compile the model the analyzer built')
    }
    report('COMPILING_SCENE', 0.6, `${scene.meshes.length} meshes`)
    // 005Y: a heartbeat between the heavy steps of the scene and its verification, none of which ticks inside.
    checkpoint.tick({ subphase: { id: 'SCENE_BUNDLE', label: 'packing the scene' } })
    const bundle = buildMobileSceneBundle(model, { scene })
    const sceneText = serializeBundle(bundle)
    throwIfAborted(signal)
    const compileMs = lap()
    trace.record('COMPILING_SCENE', 'COMPILE', 'PASSED', { meshes: scene.meshes.length, sceneBytes: Buffer.byteLength(sceneText, 'utf8') })

    // --- VERIFYING ----------------------------------------------------------
    report('VERIFYING', 0)
    checkpoint.phase('VERIFY')
    liveView.emit({ step: 'VERIFYING', stage: 'VERIFYING', sheet: null, detail: 'checking the model against the drawings' })
    checkpoint.tick({ subphase: { id: 'REPLAY', label: 'replaying the candidate' } })
    const replay = verifyReplay(reconstruction.candidate)
    checkpoint.tick({ subphase: { id: 'ROUND_TRIP', label: 'reloading the scene' } })
    if (!replay.ok) {
      trace.record('VERIFYING', 'REPLAY', 'FAILED', {}, { reasonCode: 'VERIFY_REPLAY_FAILED' })
      throw reconstructionError('VERIFY_REPLAY_FAILED', 'VERIFYING', 'REPLAY', 'the sealed candidate does not replay to the model it describes')
    }
    const reloaded = loadBundle(sceneText)
    if (!reloaded.ok || reloaded.bundle.contentHash !== bundle.contentHash) {
      trace.record('VERIFYING', 'ROUND_TRIP', 'FAILED', {}, { reasonCode: 'VERIFY_REPLAY_FAILED' })
      throw reconstructionError('VERIFY_REPLAY_FAILED', 'VERIFYING', 'ROUND_TRIP', 'the scene bundle does not survive its own round trip')
    }
    trace.record('VERIFYING', 'REPLAY', 'PASSED', { commands: reconstruction.candidate.program.length })
    report('VERIFYING', 0.3, 'replay byte-identical; checking joints')
    checkpoint.tick({ subphase: { id: 'CLOSURE', label: 'checking the joints' } })
    let closure: ClosureReport
    try {
      closure = geometryClosureAudit(model, scene)
    } catch {
      trace.record('VERIFYING', 'CLOSURE', 'FAILED', {}, { reasonCode: 'VERIFY_CLOSURE_FAILED' })
      throw reconstructionError('VERIFY_CLOSURE_FAILED', 'VERIFYING', 'CLOSURE', 'the joint audit could not be run over the compiled scene')
    }
    {
      const exteriorErrorsNow = closure.findings.filter((f) => f.scope === 'EXTERIOR' && f.severity === 'ERROR').length
      trace.record('VERIFYING', 'CLOSURE', exteriorErrorsNow === 0 ? 'PASSED' : 'DEGRADED', { exteriorErrors: exteriorErrorsNow, exteriorFindings: closure.metrics.exteriorFindingCount, interiorFindings: closure.metrics.interiorFindingCount })
    }
    report('VERIFYING', 1)

    const b = reconstruction.building
    const levels: Record<string, number> = { L0: 0, L1: 0, L2: 0 }
    for (const r of reconstruction.quality.records) levels[r.level] = (levels[r.level] ?? 0) + 1
    const outside = reconstruction.residuals.filter((r) => !r.withinTolerance).length
    const exteriorErrors = closure.findings.filter((f) => f.scope === 'EXTERIOR' && f.severity === 'ERROR').length
    const warningDetails = warningsOf({
      visionMode,
      failures: pkg.failures,
      residuals: reconstruction.residuals.length,
      residualsOutside: outside,
      exteriorJointErrors: exteriorErrors,
      graphViolations: reconstruction.violations.graph.length,
      ledgerViolations: reconstruction.violations.ledger.length,
      layoutReasons: reconstruction.layout.gate.reasons,
      openingFits: reconstruction.openingFits,
      ...(reconstruction.wallReconciliation ? { wallReconciliation: reconstruction.wallReconciliation } : {}),
      metric: reconstruction.planDiagnostics.plans.find((p) => p.frameId === reconstruction.planDiagnostics.selectedPlanFrameId)?.metric,
      extentWeak: reconstruction.planDiagnostics.plans.find((p) => p.frameId === reconstruction.planDiagnostics.selectedPlanFrameId)?.extentWeak,
      ...(reconstruction.roofDatum ? { approximateRoofDatum: { ridgeY: reconstruction.roofDatum.ridgeY, buildingHeightM: reconstruction.roofDatum.buildingHeightM, eavesBasis: reconstruction.roofDatum.eavesBasis, checked: reconstruction.roofDatum.checked } } : {}),
      ...(reconstruction.partialPreview ? { partialPreview: { failure: reconstruction.partialPreview.failures[0], missing: reconstruction.partialPreview.skipped.filter((x) => x.type !== 'setEvidence').length, basis: reconstruction.partialPreview.basis, ...(reconstruction.partialPreview.missingBodies ? { missingBodies: reconstruction.partialPreview.missingBodies.map((b) => b.id) } : {}), ...(reconstruction.partialPreview.layoutBlocking ? { layoutBlocking: reconstruction.partialPreview.layoutBlocking.map((b) => b.code) } : {}) } } : {}),
      ...(reconstruction.heights.measured ? {} : { heightAssumedM: reconstruction.heights.assumedStoreyHeightM }),
    })
    // N9-01: three axes on the delivered model and its compiled scene — technical validity, the solver's own
    // completeness unchanged, and the model held against the drawings — with what no relation compared.
    checkpoint.tick({ subphase: { id: 'ASSESSMENT', label: 'holding the model against the drawings' } })
    const assessment = assessModel({ model, scene, closure, reconstruction, frames: graph.coordinateFrames, raster, observations: graph.observations, datums: printedDatumsOf(metrics, graph.coordinateFrames) })
    // v3.53.8: what the model may be measured for, apart from the run's outcome; a scale the printed dimensions do not
    // measure is said as a limiting warning too, where every consumer already reads the result's limits
    const measurement = measurementOfReconstruction(reconstruction, pkg.publishedFacts, assessment.decompositionCompleteness.verdict, reconstruction.modelCompleteness.why)
    if (measurement.scale.status === 'DEPARTS') {
      const reason = measurement.reasons.find((x) => x.code === 'SCALE_DEPARTS')
      warningDetails.push({ code: 'SCALE_DEPARTS_FROM_MEASURED', severity: 'LIMITING', message: `the model's scale is not the one the plan's printed dimensions measure: ${reason?.consequence ?? ''}; its lengths and areas are not for quantities` })
    }
    trace.record('VERIFYING', 'ASSESSMENT', 'PASSED', { technicalErrors: assessment.technicalValidity.errors, conflicts: assessment.sourceFidelity.conflicts.length, unchecked: assessment.sourceUnchecked.counts.total })
    const sourceBasis = sourceBasisOf(pkg, reconstruction.planDiagnostics)
    const preview = previewOf({ model, ...(reconstruction.partialPreview ? { partial: reconstruction.partialPreview } : {}), heights: reconstruction.heights, source: sourceBasis, ...(reconstruction.roofDatum ? { approximateRoofDatum: reconstruction.roofDatum } : {}), completeness: reconstruction.modelCompleteness })

    const sources = sourceInspectionOf({ pkg, graph, metrics, ledger: reconstruction.ledger.records, viewAudit: reconstruction.viewAudit, planFrameIds: new Set(reconstruction.registrations.plans.map((p) => p.frameId)), cameras: reconstruction.registrations.cameras, content: contentVerdicts, skipped: skippedAssets, classifier: contentClassifier, bindings: reconstruction.featureGraph.bindings, openingCounts: reconstruction.openingCounts })
    const result: LinkAnalysisResult = {
      schema: 'buildapp.link-analysis-result',
      schemaVersion: '1.0.0',
      jobId: options.jobId ?? null,
      sourceUrl,
      canonicalUrl: pkg.canonicalUrl,
      title: identity.title,
      label: identity.label,
      modelId: identity.modelId,
      publisher: pkg.project.publisher,
      adapter: { id: pkg.adapter.id, version: pkg.adapter.version },
      sourcePackageId: pkg.id,
      sourcePackageHash: pkg.contentHash,
      observationGraphHash: graph.contentHash,
      metricEvidenceHash: metrics.contentHash,
      candidateHash: reconstruction.candidate.contentHash,
      modelHash: reconstruction.candidate.modelHash,
      modelSha256: sha256(modelText),
      sceneContentHash: bundle.contentHash,
      sceneSha256: sha256(sceneText),
      sceneBytes: Buffer.byteLength(sceneText, 'utf8'),
      counts: {
        assets: pkg.assets.length,
        assetsByDocument: byDocument,
        observations: graph.observations.length,
        frames: graph.coordinateFrames.length,
        metricEvidence: metrics.evidence.length,
        callouts: metrics.evidence.filter((e) => e.kind === 'OPENING_CALLOUT').length,
        commands: reconstruction.candidate.program.length,
        masses: b.masses.length,
        openings: b.openings.length + b.sharedDoors.length,
        rooms: b.interior.reduce((a, i) => a + i.rooms.length, 0),
        balconies: b.balconies.length,
        terraces: b.terraces.length,
        railings: b.railings.length,
        chimneys: b.chimneys.length,
        rooflights: b.rooflights.length,
        meshes: bundle.scene.meshes.length,
        triangles: bundle.scene.meshes.reduce((a, m) => a + m.positions.length / 9, 0),
      },
      quality: { levels: levels as LinkAnalysisResult['quality']['levels'], byFamily: reconstruction.quality.summary },
      unresolved: reconstruction.unresolved.map((u) => ({ what: u.what, reason: u.reason, status: u.status })),
      warnings: warningDetails.map((w) => w.message),
      warningDetails,
      preview,
      measurement,
      sourceBasis,
      vision: { mode: visionMode, provider: visionProvider, attempted: visionAttempted, accepted: visionAccepted },
      ...(recogniser ? { recogniser } : {}),
      verification: {
        replay: 'BYTE_IDENTICAL',
        residuals: reconstruction.residuals.length,
        residualsOutsideTolerance: outside,
        closure: { exteriorErrors, exteriorFindings: closure.metrics.exteriorFindingCount, interiorFindings: closure.metrics.interiorFindingCount },
      },
      assessment,
      sources,
      analyzer: { service: ANALYSIS_SERVICE_VERSION, solver: SOLVER_V2_VERSION },
      startedAt,
      completedAt: now().toISOString(),
      candidate: reconstruction.candidate,
      model,
      scene: bundle,
    }
    // The last lap closes at the same instant as the total, so the six phases partition it: the
    // summary is verification's last step, not time no phase owns.
    const verificationMs = lap()
    const timings: AnalysisTimings = { acquisitionMs, observationMs, metricExtractionMs, reconstructionMs, compileMs, verificationMs, totalMs: Math.round(mark - t0) }
    checkpoint.end()
    return { result, pkg, graph, metrics, reconstruction, sceneText, closure, timings, trace: trace.finish('COMPLETED'), planDiagnostics: reconstruction.planDiagnostics, phases: checkpoint.stats(), ...(localDescribe ? { localDescribe } : {}) }
  } catch (error) {
    checkpoint.end()
    const mapped = toAnalysisError(error, signal, { stage: current })
    // Every failure says which stage it happened in, whoever raised it.
    const e = mapped.detail.stage ? mapped : new AnalysisError(mapped.code, mapped.message, { ...mapped.detail, stage: current })
    const cancelled = e.code === 'CANCELLED' || e.code === 'TIMEOUT'
    // The step that stopped the run is in the trace whoever threw: the
    // solver records its own; anything else is recorded here.
    if (!trace.hasFailure()) trace.record(e.detail.stage ?? current, e.detail.substage ?? (cancelled ? 'CANCELLED' : 'UNEXPECTED'), cancelled ? 'CANCELLED' : 'FAILED', {}, { ...(e.detail.reasonCode ? { reasonCode: e.detail.reasonCode } : { reasonCode: e.code }), detail: e.message })
    const finished = trace.finish(cancelled ? 'CANCELLED' : 'FAILED')
    const plans = isReconstructionFailure(error) ? error.plans : undefined
    let bundle
    try {
      bundle = diagnosticsBundle({ outcome: finished.outcome, failure: e.failure(), pkg: pkgSoFar, plans, trace: finished, rasterOf: (hash) => rasterCache.get(hash) })
    } catch {
      bundle = undefined
    }
    // The sealed inputs the run had reached, so a failure in the solver can be replayed
    // on them alone (`second-house.ts --metrics`) without reading the drawings again.
    e.attachments = { trace: finished, ...(bundle ? { bundle } : {}), ...(plans ? { plans } : {}), ...(pkgSoFar ? { pkg: pkgSoFar } : {}), ...(graphSoFar ? { graph: graphSoFar } : {}), ...(rereadableSoFar.length > 0 ? { rereadable: rereadableSoFar } : {}), ...(metricsSoFar ? { metrics: metricsSoFar } : {}), ...(contentSoFar && contentSoFar.length > 0 ? { content: contentSoFar } : {}), ...(e.code === 'ANALYSIS_FAILED' ? { cause: error } : {}) }
    throw e
  } finally {
    if (heartbeat) clearInterval(heartbeat)
    options.onPhaseStats?.(checkpoint.stats())
  }
}

/**
 * 005H: what the external recogniser read and what the ensemble rule made of it, counted off the sealed evidence (so
 * the counts are the evidence's), with the time its batches took (diagnostics; never in a hash).
 */
export function recogniserSummaryOf(recogniser: Pick<LabelRecogniser, 'id' | 'model' | 'runtime' | 'runtimeSha256'>, metrics: MetricEvidenceSet, ms: number): RecogniserSummary {
  const read = (metrics.numericLattices ?? []).filter((l) => l.external)
  const decisions: Record<string, number> = {}
  for (const l of read) if (l.ensemble) decisions[l.ensemble.decision] = (decisions[l.ensemble.decision] ?? 0) + 1
  const count = (...ds: string[]): number => ds.reduce((a, d) => a + (decisions[d] ?? 0), 0)
  return {
    id: recogniser.id,
    modelSha256: recogniser.model.sha256,
    runtime: recogniser.runtime,
    ...(recogniser.runtimeSha256 ? { runtimeSha256: recogniser.runtimeSha256 } : {}),
    crops: read.length,
    stable: read.filter((l) => l.external?.stable).length,
    confident: read.filter((l) => l.ensemble?.external.confident).length,
    // corroborating: confident, stable and the model's own reading — what may agree as CLEAR or lead (red team A7)
    corroborating: read.filter((l) => l.ensemble?.external.confident && l.ensemble.external.stable && l.external?.greedy.text === l.ensemble.external.text).length,
    agrees: count('AGREES'),
    // disagreements with the lattice's own reading; a reading that led over none is counted apart
    disagreements: count('CONTESTS', 'CONTESTS_COUNT'),
    leads: count('LEADS'),
    decisions: Object.fromEntries(Object.entries(decisions).sort(([a], [b]) => (a < b ? -1 : 1))),
    ms,
  }
}

/** The service's front door for a URL, in the shape the API and the brief name. */
export async function runLinkAnalysis(request: { url: string; jobId: string; options: AnalysisOptions; signal?: AbortSignal; progress?: (event: AnalysisProgress) => void }): Promise<LinkAnalysisResult> {
  const run = await runAnalysis({ kind: 'URL', url: request.url }, { ...request.options, jobId: request.jobId, signal: request.signal ?? request.options.signal, progress: request.progress ?? request.options.progress })
  return run.result
}

/** The hashes that identify what a run produced; equal for equal sealed inputs, whoever ran it. */
export const hashesOf = (result: LinkAnalysisResult): Record<string, string> => ({
  sourcePackageHash: result.sourcePackageHash,
  observationGraphHash: result.observationGraphHash,
  metricEvidenceHash: result.metricEvidenceHash,
  candidateHash: result.candidateHash,
  modelHash: result.modelHash,
  sceneContentHash: result.sceneContentHash,
  sceneSha256: result.sceneSha256,
})

export const stableResultJson = (value: unknown): string => stableJson(value)

// ---------------------------------------------------------------------------
// SHAPE-LIVE-01: the marks a live preview draws, from the records the run already keeps
// ---------------------------------------------------------------------------
/** `readAt`: the frame the sheet's marks are in, once it is known — a plan's reading size is not always its bytes' size. */
function sheetOf(asset: SourceAsset, readAt?: { width: number; height: number }): LiveSheet {
  const v = selectedVariant(asset)
  return { assetId: asset.id, url: v.url, byteHash: v.byteHash, width: (readAt ?? v.decoded).width, height: (readAt ?? v.decoded).height, document: asset.roles.document }
}

const MARKED_OBSERVATIONS = new Set(['OPENING', 'WINDOW', 'DOOR'])
function observationMarks(observations: readonly SourceObservation[]): LiveMark[] {
  const out: LiveMark[] = []
  for (const o of observations) {
    if (!MARKED_OBSERVATIONS.has(o.kind) || o.pixelGeometry.type !== 'RECT') continue
    out.push({ kind: 'OPENING', status: 'CANDIDATE', box: o.pixelGeometry.rect, label: o.kind.toLowerCase() })
  }
  return out
}

function evidenceMarks(evidence: readonly MetricEvidence[], status: (e: MetricEvidence) => LiveMark['status'], elementOf: (e: MetricEvidence) => string | undefined = () => undefined): LiveMark[] {
  const out: LiveMark[] = []
  for (const e of evidence) {
    if (e.kind === 'DIMENSION_CHAIN' || e.kind === 'SCALE_ANCHOR') continue
    const g = e.measuredGeometry
    const line = g?.type === 'SEGMENT' ? { x0: g.a.x, y0: g.a.y, x1: g.b.x, y1: g.b.y } : undefined
    if (!e.textBox && !line) continue
    const printed = e.origin === 'READ' || e.origin === 'CHAIN_CORRECTED'
    const value = `${Number.isInteger(e.value) ? e.value : e.value.toFixed(2)} ${e.unit}`
    const label = !printed ? `≈ ${value} (worked out)` : e.origin === 'CHAIN_CORRECTED' ? `"${e.rawText}" → ${value}` : `"${e.rawText}"`
    const kind: LiveMark['kind'] = e.kind === 'OPENING_CALLOUT' ? 'OPENING' : e.kind === 'LEVEL_DATUM' ? 'LEVEL' : 'DIMENSION'
    const elementId = elementOf(e)
    out.push({ kind, status: status(e), ...(e.textBox ? { box: e.textBox } : {}), ...(line ? { line } : {}), label, ...(elementId ? { elementId } : {}) })
  }
  return out
}

/** Text the reader found that no reading was bound to: candidates. A token a reading came from is drawn as the reading. */
function tokenMarks(tokens: readonly OcrToken[], evidence: readonly MetricEvidence[]): LiveMark[] {
  const usedTokens = new Set(evidence.flatMap((e) => e.ocrTokenIds))
  return tokens.filter((t) => !usedTokens.has(t.id)).map((t) => ({ kind: 'TEXT' as const, status: 'CANDIDATE' as const, box: t.box, label: t.text }))
}
