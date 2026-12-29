/**
 * The analyzer, run on the device that asked for it.
 *
 *   URL ─► runAnalysis (the one production pipeline) ─► files + timings + memory
 *
 * This is the whole of the "local analyzer": a scratch directory for the
 * fetched bytes, a call to `runAnalysis` exactly as the HTTP API's worker makes
 * it, and the same four delivery files (`analysisFilesOf`). There is no second
 * solver, no second geometry kernel and no mobile variant of any stage — the
 * Android app runs this module's bundle in its embedded Node runtime, and the
 * desktop runs the same source under Node 22; the parity tests hold the two to
 * the same hashes.
 *
 * What this module adds is only what a phone needs around the pipeline:
 *
 *  - the fetched source bytes live in `workDir/bytes` and are removed when the
 *    run ends — completed, failed or cancelled — so no source image outlives
 *    the analysis that needed it;
 *  - where the time went (`AnalysisRun.timings`) and how much memory the
 *    process needed (`memorySample`), because on a phone both are the cost.
 *
 * The wiring has no vision member on purpose: the app carries no provider key,
 * so the deterministic analyzer runs alone and the result says so.
 */
import { rm } from 'node:fs/promises'
import { join } from 'node:path'
import { analysisFilesOf, runAnalysis } from '@buildapp/analysis-service'
import type { AnalysisFiles, AnalysisProgress, AnalysisRun, AnalysisTelemetry, AnalysisTimings, LiveSink, PhaseStats } from '@buildapp/analysis-service'
import { fileByteCache } from '@buildapp/source-package'
import type { FetchDeps, FetchPolicy, SourceAdapter } from '@buildapp/source-package'
import type { LabelRecogniser } from '@buildapp/source-metrics'
import type { ImageEmbedder } from '@buildapp/source-analyzer'
import { memorySample } from './memory.js'
import type { MemorySample } from './memory.js'

/**
 * What a local runtime registers: the publishers it trusts, the external numeric recogniser it ships (005H; a factory,
 * one per job) and, in tests only, a network seam. No vision provider.
 */
export type LocalWiring = { adapters: readonly SourceAdapter[]; deps?: FetchDeps; policy?: FetchPolicy; recogniser?: () => LocalRecogniser; content?: () => LocalContent }

/** SOURCE-01: the image-content encoder a bundle ships (a factory, one per job), with what its batches cost. */
export type LocalContent = ImageEmbedder & { stats?: () => unknown[]; release?: () => Promise<void> }

/** A recogniser that can say what its batches cost (the worker recogniser does): for the performance record only. */
export type LocalRecogniser = LabelRecogniser & { stats?: () => unknown[] }

export type LocalAnalysisRequest = {
  url: string
  /** This job's private scratch directory. The run's byte cache is `workDir/bytes`, removed when the run ends. */
  workDir: string
  wiring: LocalWiring
  /** 005H: this job's recogniser, made from `wiring.recogniser` by the caller (so it can name it before the run). */
  recogniser?: LocalRecogniser
  /** SOURCE-01: this job's image-content encoder, made from `wiring.content` by the caller. */
  content?: LocalContent
  /** SHAPE-LIVE-01: the sheet the analyzer is looking at, as it looks (write-only). */
  live?: LiveSink
  signal?: AbortSignal
  progress?: (event: AnalysisProgress) => void
  /** Phase, counts and heartbeat from inside the long loops (protocol 3). */
  telemetry?: (event: AnalysisTelemetry) => void
  /** Asked from inside the long loops: true cancels at the next loop boundary. */
  pollCancel?: () => boolean
  /** What each phase cost, told when the run ends however it ends. */
  onPhaseStats?: (stats: PhaseStats[]) => void
  jobId?: string
  now?: () => Date
}

export type LocalAnalysisOutput = {
  run: AnalysisRun
  files: AnalysisFiles
  timings: AnalysisTimings
  memory: MemorySample
}

/** The scratch directory a run keeps its fetched bytes in. */
export const bytesDirOf = (workDir: string): string => join(workDir, 'bytes')
/** SHAPE-LIVE-01: the job-private copies of the sheets the live preview shows; they go with the bytes. */
export const liveDirOf = (workDir: string): string => join(workDir, 'live')

export async function runLocalAnalysis(request: LocalAnalysisRequest): Promise<LocalAnalysisOutput> {
  const bytesDir = bytesDirOf(request.workDir)
  try {
    const run = await runAnalysis(
      { kind: 'URL', url: request.url },
      {
        adapters: request.wiring.adapters,
        deps: request.wiring.deps,
        policy: request.wiring.policy,
        // An empty cache in this job's own scratch directory, as the API's worker does.
        cache: fileByteCache(bytesDir),
        jobId: request.jobId,
        signal: request.signal,
        progress: request.progress,
        now: request.now,
        telemetry: request.telemetry,
        pollCancel: request.pollCancel,
        onPhaseStats: request.onPhaseStats,
        rss: () => process.memoryUsage.rss(),
        recogniser: request.recogniser,
        // stage L1: no remote reader on the phone — the analyzer's own describer states what the elevations draw
        localDescribe: 'ON',
        assetConcurrency: 3,
        honourReservations: true,
        preferOriginalSheets: true,
        ...(request.content ? { content: request.content } : {}),
        ...(request.live ? { live: request.live } : {}),
      },
    )
    return { run, files: analysisFilesOf(run), timings: run.timings, memory: memorySample() }
  } finally {
    // Success, failure or cancel: the source bytes go, and the live preview's copies of them. Only the result is kept.
    await rm(bytesDir, { recursive: true, force: true })
    await rm(liveDirOf(request.workDir), { recursive: true, force: true })
  }
}
