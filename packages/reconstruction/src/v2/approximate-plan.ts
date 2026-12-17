/**
 * B1 (OWNER, 15.12.2026): a house with a readable plan is never refused for want of a scale or a settled reading.
 *
 * The strict pass stops when nothing independent confirms the plan's scale, when the readings of the plan contradict
 * one another, or when the walls are drawn in a style the band reader does not see. The OWNER's direction is that a
 * model he can recognise beats a refusal: approximate lengths are fine, provided they are NAMED approximate. This module
 * is asked only after every strict path has stopped, and it delivers the first reading below that stands as a building,
 * every one of them labelled with what its scale and its outline rest on:
 *
 *   FIRST_READING         the first reading itself, refused only by the published footprint
 *   BEST_DRAWING_READING  the best reading the plan resolver composed in full, which nothing independent confirmed
 *   SHEET_WINDOW          every plan's walls read again through a window from the sheet's own thickness distribution
 *   PIER_READING          the dark piers joined across wide glazing (`fragmented-walls.ts`), at the registered scale
 *   DRAWING_SCALE         a scale the plan's own dimension readings state (most independent witnesses first)
 *   PUBLISHED_EXTENT      the scale at which the traced outline has the page's two building dimensions
 *   PUBLISHED_FOOTPRINT   the scale at which the traced outline has the page's footprint area
 *   OUTLINE_WALLS         the building's silhouette with parametric walls of an assumed thickness laid along it
 *
 * The page's figures are an openly labelled INPUT here, never a hidden judge. Where a figure set the scale the result
 * says so, and the same figure is not then reported as confirming the area (`consistency.independent` is false). Where
 * it did not, the area against it is REPORTED (the gate says `FOOTPRINT_AREA_MISMATCH`, degrading, never refusing); a
 * reading more than the gate's own 20 % band away from it is tried after the others, so that a plainly partial reading
 * does not stand while a fuller one is available — and is still delivered, named, when nothing else stands.
 */
import { round6, stableId } from '@buildapp/source-common'
import type { PixelRect } from '@buildapp/source-common'
import { compareEvidence, metricSolutionFor } from '@buildapp/source-metrics'
import type { CoordinateRegistration, MetricEvidenceSet } from '@buildapp/source-metrics'
import type { SourceCoordinateFrame } from '@buildapp/source-observations'
import { connectedComponents, dilate, erode, runLengthBands } from '@buildapp/source-cv'
import type { Mask } from '@buildapp/source-cv'
import { STOREY_RANK, groundLabelledAmong, planSheet, planStoreyOf, wallBandWindow } from '../layout.js'
import type { PlanReadingChoice, PlanSheet } from '../layout.js'
import { wallWitness } from '../plan-extent.js'
import { wallClusterExtent } from '../plan-decomposition.js'
import { layoutRefused } from '../plan-diagnostics.js'
import { metricsAtScale, wallThicknessPlausible } from '../plan-resolution.js'
import type { PlanResolution } from '../plan-resolution.js'
import { builtFootprintM2 } from '../layout-gate.js'
import { composeStructuralLayout } from '../structural.js'
import type { StructuralPassOptions, StructuralPassResult } from '../structural.js'
import { worldFrameFrom } from './frame.js'
import { pierCoverage, pierSheet } from './fragmented-walls.js'
import { scaleFromPublishedExtent, scaleFromPublishedFootprint } from './published-scale.js'
import type { PublishedScaleRefusal } from './published-scale.js'

export const APPROXIMATE_PLAN_VERSION = '1.0.0' as const
export const APPROXIMATE_PLAN_PROVENANCE = `reconstruction.approximate-plan@${APPROXIMATE_PLAN_VERSION}` as const

/**
 * The strict stops the approximate plan answers: every way the plan READING can stop. A package with no floor plan, or
 * none that decodes, has nothing to approximate, and an upper storey that does not align is the storey chain's to say.
 */
export const APPROXIMATE_PLAN_ANSWERS: ReadonlySet<string> = new Set([
  'PLAN_NO_DIMENSION_FRAME',
  'PLAN_NO_WALL_BANDS',
  'PLAN_NO_WALLED_ENVELOPE',
  'PLAN_GRID_EMPTY',
  'PLAN_NO_ENCLOSED_CELLS',
  'PLAN_NO_BUILT_REGIONS',
  'PLAN_NO_MASSES',
  'PLAN_LAYOUT_REJECTED',
  'PLAN_RESOLUTION_INCONCLUSIVE',
  'METRIC_RESOLUTION_INCONCLUSIVE',
  'BOUNDARY_RESOLUTION_INCONCLUSIVE',
])

export type ApproximatePlanBasis =
  | 'FIRST_READING'
  | 'BEST_DRAWING_READING'
  | 'SHEET_WINDOW'
  | 'PIER_READING'
  | 'DRAWING_SCALE'
  | 'PUBLISHED_EXTENT'
  | 'PUBLISHED_FOOTPRINT'
  | 'OUTLINE_WALLS'

/** The order the readings are tried in: the drawing's own first, the page's figures next, the bare outline last. */
export const APPROXIMATE_PLAN_ORDER: readonly ApproximatePlanBasis[] = ['FIRST_READING', 'BEST_DRAWING_READING', 'SHEET_WINDOW', 'PIER_READING', 'DRAWING_SCALE', 'PUBLISHED_EXTENT', 'PUBLISHED_FOOTPRINT', 'OUTLINE_WALLS']

/** The layout gate's own WRONG band (`layout-gate.ts`): further than this from a figure it was not scaled to, a reading waits for the others. */
export const APPROXIMATE_CONSISTENT_SHARE = 0.2
/** DISPLAY_ASSUMPTION: the thickness the outline's parametric walls are laid at when no wall the plan draws gives one. */
export const OUTLINE_WALL_ASSUMED_M = 0.4
/** At most this many of the drawing's own scales are tried (the resolver's own budget of rival scales is two). */
export const DRAWING_SCALES_TRIED = 3

export type ApproximatePlan = {
  result: StructuralPassResult
  metrics: MetricEvidenceSet
  basis: ApproximatePlanBasis
  frameId: string
  /** The scale the reading stands on, cm per pixel of its base plan. */
  cmPerPx: number
  /** Where that scale comes from, in words: a printed reading, the page's figure, the registration nothing confirmed. */
  scaleSource: 'DRAWING_READINGS' | 'REGISTRATION_UNCONFIRMED' | 'PAGE_FIGURE'
  /**
   * The lowest storey's area against the published footprint: reported, and independent only when the figure neither set
   * the scale nor put an earlier reading behind this one (`figureChose`): a figure that chose cannot also confirm.
   */
  consistency: { builtM2: number; publishedM2?: number; share?: number; independent: boolean; figureChose: boolean }
  why: string
  /** Every reading asked, in order, and what became of it. */
  tried: Array<{ basis: ApproximatePlanBasis; outcome: string }>
}

type Candidate = { basis: ApproximatePlanBasis; result: StructuralPassResult; metrics: MetricEvidenceSet; frameId: string; cmPerPx: number; scaleSource: ApproximatePlan['scaleSource']; why: string }

const reportOnly = (basis: ApproximatePlanBasis): { why: string } => ({ why: `the reading is delivered as an approximation (${basis}); the published footprint is reported against it, not used to refuse it` })

const lowestPlanFrames = (options: StructuralPassOptions): SourceCoordinateFrame[] => {
  const inView = options.graph.coordinateFrames.filter((f) => f.roles.projection === 'ORTHOGRAPHIC_PLAN' && f.roles.document === 'FLOOR_PLAN' && (!options.frameFilter || options.frameFilter(f)))
  const ground = groundLabelledAmong(inView)
  const ranked = inView
    .filter((f) => planStoreyOf(f, ground) in STOREY_RANK)
    .sort((x, y) => STOREY_RANK[planStoreyOf(x, ground)] - STOREY_RANK[planStoreyOf(y, ground)] || Number(y.roles.annotation === 'DIMENSIONED') - Number(x.roles.annotation === 'DIMENSIONED') || y.size.width * y.size.height - x.size.width * x.size.height || (x.id < y.id ? -1 : 1))
  // the storey the building stands on is the ground floor: a basement plan, when the package has one, is not the
  // building's outline (it is often a part of it) and is asked only when no ground floor plan is there
  const groundFrames = ranked.filter((f) => planStoreyOf(f, ground) === 'GROUND')
  const lowest = groundFrames.length > 0 ? groundFrames : ranked.filter((f) => planStoreyOf(f, ground) === (ranked[0] ? planStoreyOf(ranked[0], ground) : ''))
  return lowest.slice(0, 2)
}

const registrationOf = (metrics: MetricEvidenceSet, frameId: string): CoordinateRegistration | undefined => metrics.coordinateRegistrations.find((r) => r.frameId === frameId && r.plane === 'PLAN_XZ')

/** A registration at `cmPerPx` that says, in its provenance, that it is an approximation and what it rests on. */
export function approximateRegistration(frame: SourceCoordinateFrame, cmPerPx: number, basis: ApproximatePlanBasis, detail: string): CoordinateRegistration {
  return {
    id: stableId('registration', 'approximate-plan', { frameId: frame.id, basis, cmPerPx: round6(cmPerPx) }),
    frameId: frame.id,
    assetId: frame.assetId,
    variantByteHash: frame.variantByteHash,
    plane: 'PLAN_XZ',
    metresPerPixelX: round6(cmPerPx / 100),
    metresPerPixelY: round6(cmPerPx / 100),
    anisotropy: 1,
    originPx: { x: 0, y: frame.size.height },
    flipX: false,
    flipY: true,
    anchors: [],
    rejected: [],
    residual: { rmsM: 0, maxM: 0, rmsPx: 0 },
    confidence: 0.2,
    provenance: { name: APPROXIMATE_PLAN_PROVENANCE, detail: `APPROXIMATE (${basis}): ${detail}`, extractor: 'DERIVED' },
    note: `APPROXIMATE: ${basis.toLowerCase().replace(/_/g, ' ')} — proportions for viewing, not measurements`,
  }
}

const withRegistration = (metrics: MetricEvidenceSet, reg: CoordinateRegistration): MetricEvidenceSet => ({ ...metrics, coordinateRegistrations: [...metrics.coordinateRegistrations.filter((r) => !(r.frameId === reg.frameId && r.plane === 'PLAN_XZ')), reg] })

const defaultChoice = (frameId: string, extra: Partial<PlanReadingChoice> = {}): PlanReadingChoice => ({ frameId, extent: 'CHAIN_RECT', merge: 'LARGEST_FIRST', faces: 'AS_GRIDDED', mouths: 'AS_DECIDED', rereadEvidenceIds: new Set(), alignByFitOnly: false, ...extra })

/** Does the reading stand as a building at all (whatever the published figure says)? Undefined when it does; else why not. */
export function approximateRefusal(result: StructuralPassResult): string | undefined {
  if (!result.draft.base || result.layout.masses.length === 0) return 'NO_BODY'
  if (!worldFrameFrom(result.draft)) return 'NO_WORLD_FRAME'
  if (layoutRefused(result.layout)) return `GATE:${result.layout.gate.reasons.filter((r) => r.severity === 'BLOCKING').map((r) => r.code).join('+')}`
  // at the scale it was read at, the walls it stands on must be walls (15–70 cm): otherwise the scale is not this sheet's
  if (!wallThicknessPlausible(result.draft.base.decomposition.wallThickness.m)) return 'WALL_THICKNESS_IMPLAUSIBLE'
  return undefined
}

const tryCompose = (options: StructuralPassOptions): StructuralPassResult | string => {
  try {
    return composeStructuralLayout(options)
  } catch (error) {
    return `NO_COMPOSITION: ${String((error as Error).message ?? error).slice(0, 120)}`
  }
}

/**
 * The building's silhouette as a plan sheet of its own: the ink closed across door and window gaps, its holes filled,
 * its largest piece kept, and a band of `wallPx` laid along its edge. Every reader that reads the drawn ink still reads
 * the original raster; only the decomposition sees this sheet, and it then finds one walled outline. The wall drawn in
 * it is an ASSUMED thickness, named so in the reading's `why`.
 */
export function outlineSheet(mask: Mask, cluster: PixelRect, wallPx: number, bridgePx: number): { sheet: PlanSheet; areaPx: number } | undefined {
  const { width, height } = mask
  const clip: Mask = { width, height, data: new Uint8Array(width * height) }
  const pad = Math.round(bridgePx)
  for (let y = Math.max(0, cluster.y0 - pad); y < Math.min(height, cluster.y1 + pad); y += 1) for (let x = Math.max(0, cluster.x0 - pad); x < Math.min(width, cluster.x1 + pad); x += 1) clip.data[y * width + x] = mask.data[y * width + x]
  const closed = erode(dilate(clip, Math.max(1, Math.round(bridgePx))), Math.max(1, Math.round(bridgePx)))
  // fill the holes: whatever the outside cannot reach through the closed ink is inside the building
  const outside = new Uint8Array(width * height)
  const queue: number[] = []
  const seed = (x: number, y: number): void => {
    const i = y * width + x
    if (!closed.data[i] && !outside[i]) {
      outside[i] = 1
      queue.push(i)
    }
  }
  for (let x = 0; x < width; x += 1) {
    seed(x, 0)
    seed(x, height - 1)
  }
  for (let y = 0; y < height; y += 1) {
    seed(0, y)
    seed(width - 1, y)
  }
  while (queue.length > 0) {
    const i = queue.pop() as number
    const x = i % width
    const y = (i - x) / width
    if (x > 0) seed(x - 1, y)
    if (x + 1 < width) seed(x + 1, y)
    if (y > 0) seed(x, y - 1)
    if (y + 1 < height) seed(x, y + 1)
  }
  const solid: Mask = { width, height, data: new Uint8Array(width * height) }
  for (let i = 0; i < solid.data.length; i += 1) solid.data[i] = outside[i] ? 0 : 1
  // strokes standing off the body (a dimension line, a leader) are thinner than a wall: opened away
  const body = dilate(erode(solid, Math.max(1, Math.round(wallPx))), Math.max(1, Math.round(wallPx)))
  const parts = connectedComponents(body, { minPixels: Math.round(wallPx * wallPx * 16), connectivity: 4 })
  const largest = [...parts].sort((a, b) => b.pixels - a.pixels)[0]
  if (!largest) return undefined
  const keep: Mask = { width, height, data: new Uint8Array(width * height) }
  // the largest piece only: flood from its centroid region inside `body`
  const start = (() => {
    const b = largest.bounds
    for (let y = b.y0; y <= b.y1; y += 1) for (let x = b.x0; x <= b.x1; x += 1) if (body.data[y * width + x]) return y * width + x
    return -1
  })()
  if (start < 0) return undefined
  const stack = [start]
  keep.data[start] = 1
  let areaPx = 0
  while (stack.length > 0) {
    const i = stack.pop() as number
    areaPx += 1
    const x = i % width
    const y = (i - x) / width
    for (const [dx, dy] of [[1, 0], [-1, 0], [0, 1], [0, -1]] as const) {
      const nx = x + dx
      const ny = y + dy
      if (nx < 0 || ny < 0 || nx >= width || ny >= height) continue
      const j = ny * width + nx
      if (body.data[j] && !keep.data[j]) {
        keep.data[j] = 1
        stack.push(j)
      }
    }
  }
  // the wall: the silhouette less its inside, one wall thick
  const inner = erode(keep, Math.max(1, Math.round(wallPx)))
  const ring: Mask = { width, height, data: new Uint8Array(width * height) }
  for (let i = 0; i < ring.data.length; i += 1) ring.data[i] = keep.data[i] && !inner.data[i] ? 1 : 0
  const t = Math.max(2, Math.round(wallPx))
  const bands = runLengthBands(ring, wallBandWindow([{ length: Math.max(width, height), thickness: t }], t, Math.max(t + 2, 40)))
  if (bands.length < 4) return undefined
  return { sheet: { mask: ring, bands, wallPx: t, decompositions: new Map(), witness: wallWitness(bands, t, ring) }, areaPx }
}

/**
 * Ask every approximate reading in order and deliver the first that stands; `incumbent` is the strict pass's first
 * reading and `resolution` the resolver's verdict on it, when it was asked. Never throws; undefined when not even the
 * outline stands (no plan raster, no ink).
 */
export function approximatePlan(options: StructuralPassOptions, incumbent: StructuralPassResult, resolution?: PlanResolution): ApproximatePlan | undefined {
  const published = options.publishedAreas?.find((a) => a.key === 'footprint_area' && a.unit === 'm2')?.value
  const publishedW = options.publishedAreas?.find((a) => a.key === 'building_width' && a.unit === 'm')?.value
  const publishedL = options.publishedAreas?.find((a) => a.key === 'building_length' && a.unit === 'm')?.value
  const tried: ApproximatePlan['tried'] = []
  // held in a box: it is set inside `offer`, and read after the last reading was asked
  const held: { deferred?: { c: Candidate; consistency: ApproximatePlan['consistency'] } } = {}
  const frames = lowestPlanFrames(options)
  const baseFrame = incumbent.draft.base?.frame ?? frames[0]

  // Compare readings on the same ink. A plan with no published area can
  // otherwise accept just one closed room before reaching the pier reading.
  const base = incumbent.draft.base
  const image = published === undefined && base ? options.raster(base.frame) : undefined
  const piers = image && base ? pierSheet(image, base.mask) : undefined
  const drawings: { incomplete?: { c: Candidate; coverage: number } } = {}
  const consistencyOf = (c: Candidate): ApproximatePlan['consistency'] => {
    const builtM2 = builtFootprintM2(c.result.layout.storeys, c.result.layout.footprintRegions)
    const figureChose = held.deferred !== undefined && held.deferred.c !== c
    const independent = c.scaleSource !== 'PAGE_FIGURE' && !figureChose
    return published !== undefined && published > 0 ? { builtM2, publishedM2: published, share: round6(builtM2 / published), independent, figureChose } : { builtM2, independent, figureChose }
  }
  const finish = (c: Candidate, consistency: ApproximatePlan['consistency'], deferredNote?: string): ApproximatePlan => {
    const area = consistency.publishedM2 !== undefined
      ? consistency.independent
        ? `its lowest storey covers ${consistency.builtM2.toFixed(1)} m² against the ${consistency.publishedM2} m² the page publishes (${Math.round((consistency.share ?? 0) * 100)} %), reported, not confirmed`
        : consistency.figureChose
          ? `its lowest storey covers ${consistency.builtM2.toFixed(1)} m² (${Math.round((consistency.share ?? 0) * 100)} % of the published ${consistency.publishedM2} m²); the page's figure put an earlier reading behind this one, so it does not also confirm the area`
          : `its lowest storey covers ${consistency.builtM2.toFixed(1)} m²; the page's figure set the scale, so it does not also confirm the area`
      : `its lowest storey covers ${consistency.builtM2.toFixed(1)} m²; the page publishes no footprint to hold it against`
    return {
      result: c.result,
      metrics: c.metrics,
      basis: c.basis,
      frameId: c.frameId,
      cmPerPx: round6(c.cmPerPx),
      scaleSource: c.scaleSource,
      consistency,
      why: `APPROXIMATE plan (${c.basis}): ${c.why}; ${area}${deferredNote ? `; ${deferredNote}` : ''}. Lengths are proportions for viewing, not measurements`,
      tried,
    }
  }
  /** Weigh one candidate; returns the plan when it is taken now. */
  const offer = (c: Candidate | string, basis: ApproximatePlanBasis): ApproximatePlan | undefined => {
    if (typeof c === 'string') {
      tried.push({ basis, outcome: c })
      return undefined
    }
    const refusal = approximateRefusal(c.result)
    if (refusal) {
      tried.push({ basis, outcome: refusal })
      return undefined
    }
    if (piers && c.frameId === base?.frame.id && c.result.draft.base?.frame.id === c.frameId) {
      const bodies = c.result.draft.footprintRegions.flatMap((r) => r.frameId === c.frameId && r.kind === 'BUILT' && r.pixelRect ? [r.pixelRect] : [])
      const coverage = pierCoverage(piers.sheet, piers.cluster, bodies)
      if (coverage !== undefined && coverage < 0.75) {
        if (!drawings.incomplete || coverage > drawings.incomplete.coverage) drawings.incomplete = { c, coverage }
        tried.push({ basis, outcome: `STANDS but explains only ${Math.round(coverage * 100)}% of the drawn wall runs` })
        return undefined
      }
    }
    const consistency = consistencyOf(c)
    const far = c.scaleSource !== 'PAGE_FIGURE' && consistency.share !== undefined && Math.abs(consistency.share - 1) > APPROXIMATE_CONSISTENT_SHARE
    if (far) {
      tried.push({ basis, outcome: `STANDS, ${Math.round((consistency.share ?? 0) * 100)} % of the published footprint: tried after the others` })
      if (!held.deferred) held.deferred = { c, consistency }
      return undefined
    }
    tried.push({ basis, outcome: 'TAKEN' })
    return finish(c, consistency)
  }
  const cmOf = (metrics: MetricEvidenceSet, frameId: string): number => (registrationOf(metrics, frameId)?.metresPerPixelX ?? 0) * 100

  // --- FIRST_READING -------------------------------------------------------------------------------------------
  if (incumbent.draft.base && incumbent.layout.masses.length > 0) {
    const frameId = incumbent.draft.base.frame.id
    const r = tryCompose({ ...options, footprintReportOnly: reportOnly('FIRST_READING') })
    const got = offer(typeof r === 'string' ? r : { basis: 'FIRST_READING', result: r, metrics: options.metrics, frameId, cmPerPx: cmOf(options.metrics, frameId), scaleSource: 'REGISTRATION_UNCONFIRMED', why: 'the first reading of the plan, at the scale it was registered at, which no printed dimension confirmed independently' }, 'FIRST_READING')
    if (got) return got
  } else tried.push({ basis: 'FIRST_READING', outcome: 'NO_BODY' })

  // --- BEST_DRAWING_READING ------------------------------------------------------------------------------------
  const composed = resolution?.kind === 'INCONCLUSIVE' ? (resolution.composed ?? []).filter((c) => c.reading.score.hard.length === 0).slice(0, 2) : []
  if (composed.length === 0) tried.push({ basis: 'BEST_DRAWING_READING', outcome: resolution ? 'NO_COMPOSED_READING' : 'NOT_ASKED' })
  for (const [k, c] of composed.entries()) {
    const r = tryCompose({ ...options, metrics: c.metrics, plan: c.plan, footprintReportOnly: reportOnly('BEST_DRAWING_READING') })
    const rival = composed[k === 0 ? 1 : 0]
    const scaleSource = c.reading.hypothesis.scale.kind === 'REGISTRATION' ? ('REGISTRATION_UNCONFIRMED' as const) : ('DRAWING_READINGS' as const)
    const got = offer(typeof r === 'string' ? r : {
      basis: 'BEST_DRAWING_READING', result: r, metrics: c.metrics, frameId: c.plan.frameId, cmPerPx: cmOf(c.metrics, c.plan.frameId), scaleSource,
      why: `the ${k === 0 ? 'best' : 'second'} of the readings the plan resolver composed in full (${c.reading.hypothesis.departures.map((x) => x.toLowerCase()).join(', ') || 'as first read'}), which nothing independent confirmed${rival ? `; another reading describes a different building and is not chosen by any source (${rival.reading.score.footprint.areaM2.toFixed(1)} m²)` : ''}`,
    }, 'BEST_DRAWING_READING')
    if (got) return got
  }

  // --- SHEET_WINDOW --------------------------------------------------------------------------------------------
  {
    const inView = options.graph.coordinateFrames.filter((f) => f.roles.projection === 'ORTHOGRAPHIC_PLAN' && f.roles.document === 'FLOOR_PLAN' && (!options.frameFilter || options.frameFilter(f)))
    const sheetCache = new Map<string, PlanSheet>()
    for (const f of inView) {
      const sheet = planSheet(f, { ...options, sheetCache: undefined }, undefined, 'SHEET')
      if (sheet) sheetCache.set(f.id, sheet)
    }
    if (sheetCache.size === 0) tried.push({ basis: 'SHEET_WINDOW', outcome: 'SHEET_NOT_READ' })
    else {
      const r = tryCompose({ ...options, sheetCache, footprintReportOnly: reportOnly('SHEET_WINDOW') })
      const frameId = typeof r === 'string' ? baseFrame?.id ?? '' : r.draft.base?.frame.id ?? ''
      const got = offer(typeof r === 'string' ? r : { basis: 'SHEET_WINDOW', result: r, metrics: options.metrics, frameId, cmPerPx: cmOf(options.metrics, frameId), scaleSource: 'REGISTRATION_UNCONFIRMED', why: "the plans' walls read again through a thickness window taken from each sheet's own distribution of wall bands (the fixed window found no building), at the registered scale" }, 'SHEET_WINDOW')
      if (got) return got
    }
  }

  // --- PIER_READING --------------------------------------------------------------------------------------------
  if (baseFrame) {
    const image = options.raster(baseFrame)
    const base = incumbent.draft.base
    const reg = registrationOf(options.metrics, baseFrame.id)
    const read = image && base && base.frame.id === baseFrame.id ? pierSheet(image, base.mask) : undefined
    if (!read || !reg) tried.push({ basis: 'PIER_READING', outcome: !reg ? 'NO_REGISTRATION' : 'NO_PIERS' })
    else {
      const sheetCache = new Map(options.sheetCache)
      sheetCache.set(baseFrame.id, read.sheet)
      let taken: ApproximatePlan | undefined
      for (const extent of ['CHAIN_RECT', 'WALL_MASS_CLUSTER'] as const) {
        const r = tryCompose({ ...options, sheetCache, plan: defaultChoice(baseFrame.id, { extent, faces: 'OUTER_FACE', usePierFaces: true, alignByFitOnly: true }), footprintReportOnly: reportOnly('PIER_READING') })
        taken = offer(typeof r === 'string' ? r : { basis: 'PIER_READING', result: r, metrics: options.metrics, frameId: baseFrame.id, cmPerPx: reg.metresPerPixelX * 100, scaleSource: 'REGISTRATION_UNCONFIRMED', why: `the dark piers line up across openings on ${read.joined} bands (walls drawn as piers between wide glazing), read on ${extent === 'CHAIN_RECT' ? 'the chains' : 'the wall ink'} at the registered scale` }, 'PIER_READING')
        if (taken) return taken
      }
    }
  }

  // --- DRAWING_SCALE ---------------------------------------------------------------------------------------------
  for (const frame of frames) {
    const solution = metricSolutionFor(options.metrics, frame.id)
    const sheet = planSheet(frame, { ...options, sheetCache: options.sheetCache ?? new Map() })
    if (!solution || !sheet) {
      tried.push({ basis: 'DRAWING_SCALE', outcome: !solution ? 'NO_METRIC_SOLUTION' : 'SHEET_NOT_READ' })
      continue
    }
    const registered = cmOf(options.metrics, frame.id)
    const scales: Array<{ cmPerPx: number; why: string }> = []
    for (const h of [...solution.hypotheses].filter((x) => x.plausible && x.independentGroups >= 1).sort((a, b) => compareEvidence(a, b) || a.cmPerPixel - b.cmPerPixel)) {
      if (scales.length >= DRAWING_SCALES_TRIED) break
      if (scales.some((s) => Math.abs(s.cmPerPx / h.cmPerPixel - 1) <= 0.03)) continue
      scales.push({ cmPerPx: h.cmPerPixel, why: `${round6(h.cmPerPixel)} cm/px, which ${h.independentGroups} independent reading${h.independentGroups === 1 ? '' : 's'} of the plan's printed dimensions state (${h.why})` })
    }
    if (scales.length === 0) tried.push({ basis: 'DRAWING_SCALE', outcome: 'NO_PLAUSIBLE_READING' })
    for (const s of scales) {
      const tolerancePx = Math.max(2, sheet.wallPx / 2)
      const at = metricsAtScale(options.metrics, frame.id, s.cmPerPx, tolerancePx)
      const metrics = withRegistration(at.view, approximateRegistration(frame, s.cmPerPx, 'DRAWING_SCALE', s.why))
      const r = tryCompose({ ...options, metrics, sheetCache: new Map(), plan: defaultChoice(frame.id, { rereadEvidenceIds: at.reread, alignByFitOnly: Math.abs(s.cmPerPx / Math.max(1e-9, registered) - 1) > 0.03 }), footprintReportOnly: reportOnly('DRAWING_SCALE') })
      const got = offer(typeof r === 'string' ? r : { basis: 'DRAWING_SCALE', result: r, metrics, frameId: frame.id, cmPerPx: s.cmPerPx, scaleSource: 'DRAWING_READINGS', why: `the plan read at ${s.why}; the readings of the plan do not settle one scale between them, so this one is not confirmed` }, 'DRAWING_SCALE')
      if (got) return got
    }
  }

  // --- PUBLISHED_EXTENT / PUBLISHED_FOOTPRINT ---------------------------------------------------------------------
  // The page's figures applied to the outline the plan draws: an openly labelled scale source, not a check.
  const refusals: PublishedScaleRefusal[] = []
  if (publishedW !== undefined && publishedL !== undefined) {
    let taken: ApproximatePlan | undefined
    for (const frame of frames) {
      const before = refusals.length
      const outcome = scaleFromPublishedExtent(options, frame, publishedW, publishedL, { refusals })
      if (!outcome) {
        tried.push({ basis: 'PUBLISHED_EXTENT', outcome: refusals.slice(before).join('+') || 'NOT_SET' })
        continue
      }
      const r = tryCompose({ ...options, metrics: outcome.metrics, sheetCache: new Map(), footprintReportOnly: reportOnly('PUBLISHED_EXTENT') })
      taken = offer(typeof r === 'string' ? r : { basis: 'PUBLISHED_EXTENT', result: r, metrics: outcome.metrics, frameId: frame.id, cmPerPx: outcome.cmPerPx, scaleSource: 'PAGE_FIGURE', why: `scale from the page figure (approximate): ${outcome.why}` }, 'PUBLISHED_EXTENT')
      if (taken) return taken
    }
  } else tried.push({ basis: 'PUBLISHED_EXTENT', outcome: 'NOT_PUBLISHED' })
  if (published !== undefined) {
    for (const frame of frames) {
      const before = refusals.length
      const outcome = scaleFromPublishedFootprint(options, frame, published, { refusals })
      if (!outcome) {
        tried.push({ basis: 'PUBLISHED_FOOTPRINT', outcome: refusals.slice(before).join('+') || 'NOT_SET' })
        continue
      }
      const r = tryCompose({ ...options, metrics: outcome.metrics, sheetCache: new Map(), footprintReportOnly: reportOnly('PUBLISHED_FOOTPRINT') })
      const got = offer(typeof r === 'string' ? r : { basis: 'PUBLISHED_FOOTPRINT', result: r, metrics: outcome.metrics, frameId: frame.id, cmPerPx: outcome.cmPerPx, scaleSource: 'PAGE_FIGURE', why: `scale from the page figure (approximate): ${outcome.why}` }, 'PUBLISHED_FOOTPRINT')
      if (got) return got
    }
  } else tried.push({ basis: 'PUBLISHED_FOOTPRINT', outcome: 'NOT_PUBLISHED' })

  // a reading that stands but lies far from the page's figure is better than the bare outline
  const incomplete = drawings.incomplete
  if (incomplete && !held.deferred) {
    return finish(incomplete.c, consistencyOf(incomplete.c), `only ${Math.round(incomplete.coverage * 100)}% wall coverage, no more complete reading stood`)
  }
  const deferred = held.deferred
  // nothing else stood: the figure ordered the readings and chose none, so the mismatch it reports is its own check
  if (deferred) return finish(deferred.c, { ...deferred.consistency, independent: deferred.c.scaleSource !== 'PAGE_FIGURE', figureChose: false }, `it was tried after the others because it lies beyond the ${Math.round(APPROXIMATE_CONSISTENT_SHARE * 100)} % band of the published footprint, and no other reading stood`)

  // --- OUTLINE_WALLS ---------------------------------------------------------------------------------------------
  for (const frame of frames) {
    const sheet = planSheet(frame, { ...options, sheetCache: options.sheetCache ?? new Map() })
    const cluster = sheet ? wallClusterExtent(sheet.mask, sheet.wallPx)?.rect : undefined
    const reg = registrationOf(options.metrics, frame.id)
    if (!sheet || !cluster) {
      tried.push({ basis: 'OUTLINE_WALLS', outcome: 'SHEET_NOT_READ' })
      continue
    }
    // the scale: the registration where there is one; else the drawn wall taken as the assumed wall (DISPLAY_ASSUMPTION)
    const cmPerPx = reg ? reg.metresPerPixelX * 100 : (OUTLINE_WALL_ASSUMED_M * 100) / Math.max(1, sheet.wallPx)
    const wallPx = Math.max(2, (OUTLINE_WALL_ASSUMED_M * 100) / cmPerPx)
    const outline = outlineSheet(sheet.mask, cluster, wallPx, Math.max(sheet.wallPx * 2, wallPx * 2))
    if (!outline) {
      tried.push({ basis: 'OUTLINE_WALLS', outcome: 'NO_OUTLINE' })
      continue
    }
    const metrics = reg ? options.metrics : withRegistration(options.metrics, approximateRegistration(frame, cmPerPx, 'OUTLINE_WALLS', `no scale on the plan: the drawn wall (${sheet.wallPx} px) taken as an assumed ${OUTLINE_WALL_ASSUMED_M} m wall`))
    const sheetCache = new Map(options.sheetCache)
    sheetCache.set(frame.id, outline.sheet)
    const r = tryCompose({ ...options, metrics, sheetCache, plan: defaultChoice(frame.id, { extent: 'WALL_MASS_CLUSTER', faces: 'OUTER_FACE' }), footprintReportOnly: reportOnly('OUTLINE_WALLS') })
    const got = offer(typeof r === 'string' ? r : { basis: 'OUTLINE_WALLS', result: r, metrics, frameId: frame.id, cmPerPx, scaleSource: reg ? 'REGISTRATION_UNCONFIRMED' : 'DRAWING_READINGS', why: `the walls the plan draws were not read as walls; the building's silhouette (${Math.round(outline.areaPx)} px of ink closed across its openings) is laid with parametric walls of an assumed ${OUTLINE_WALL_ASSUMED_M} m (DISPLAY_ASSUMPTION)${reg ? '' : `, the scale itself from the drawn wall taken as that wall`}` }, 'OUTLINE_WALLS')
    if (got) return got
  }
  return undefined
}
