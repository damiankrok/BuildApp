/**
 * A last reading of a refused ground floor. Printed plans often have pale
 * watermarks joining the walls to the page logo, and glazing longer than
 * either pier. Find the bands in dark neutral ink, but keep the ORIGINAL
 * ink and the breaks between pieces for all opening / room readers.
 */
import { round6, stableId, type PixelRect } from '@buildapp/source-common'
import { runLengthBands } from '@buildapp/source-cv'
import type { Raster } from '@buildapp/source-cv'
import type { CoordinateRegistration, MetricEvidenceSet } from '@buildapp/source-metrics'
import { wallBandWindow } from '../layout.js'
import type { PlanSheet } from '../layout.js'
import { wallWitness } from '../plan-extent.js'
import { bandWallThickness, wallClusterExtent } from '../plan-decomposition.js'
import { layoutRefused } from '../plan-diagnostics.js'
import { metricsAtScale, wallCoverageOf, wallThicknessPlausible } from '../plan-resolution.js'
import { builtFootprintM2 } from '../layout-gate.js'
import { composeStructuralLayout } from '../structural.js'
import type { StructuralPassOptions, StructuralPassResult } from '../structural.js'
import { worldFrameFrom } from './frame.js'

export function pierSheet(image: Raster, mask: PlanSheet['mask']) {
  const { width, height, data } = image
  const solid = { width, height, data: new Uint8Array(width * height) }
  for (let i = 0, j = 0; i < solid.data.length; i++, j += 4) {
    if (data[j + 3] > 200 && Math.max(data[j], data[j + 1], data[j + 2]) < 100) solid.data[i] = 1
  }
  const survey = runLengthBands(solid, { minThickness: 6, maxThickness: 40, minLength: 24 })
  if (!survey.length) return
  const wallPx = bandWallThickness(survey, 12)
  const bands = runLengthBands(solid, {
    ...wallBandWindow(survey, wallPx, 40), minLength: Math.round(wallPx * 0.7),
    maxGapPx: Math.round(wallPx * 9), maxGapFraction: 0.83, axisTolerancePx: wallPx * 0.3,
  })
  const joined = bands.filter(b => b.pieces >= 2 && b.length >= 5 * wallPx)
  if (!joined.length) return
  const witness = wallWitness(bands, wallPx, solid)
  const cluster = wallClusterExtent(solid, wallPx)?.rect
  if (!witness || !cluster) return
  const sheet: PlanSheet = { mask, bands, wallPx, decompositions: new Map(), witness }
  return { sheet, cluster, joined: joined.length }
}

type Span = { axis: string; from: number; to: number; cm: number; chain: string; id: string; agreed: boolean }

/** A disputed overall numeral may only win with a second label on a
 * different chain, of a different length. No area or expected size enters. */
export function pairedScale(spans: Span[]) {
  const pairs = []
  for (const a of spans) for (const b of spans) {
    if (a.agreed || !b.agreed || a.chain === b.chain || a.id === b.id || a.axis !== b.axis) continue
    const x = a.to - a.from, y = b.to - b.from
    if (x <= 0 || y <= 0 || Math.abs(x - y) < 0.035 * Math.max(x, y)) continue
    if (Math.min(Math.abs(a.from - b.from), Math.abs(a.to - b.to)) > 2) continue
    const cmPerPx = (a.cm * x + b.cm * y) / (x * x + y * y)
    const errorPx = Math.max(Math.abs(a.cm / cmPerPx - x), Math.abs(b.cm / cmPerPx - y))
    if (errorPx <= 2 && cmPerPx > 0) pairs.push({ cmPerPx, errorPx, a, b })
  }
  pairs.sort((a, b) => a.errorPx - b.errorPx || a.a.id.localeCompare(b.a.id))
  const best = pairs[0]
  if (!best || pairs.some(p => Math.abs(p.cmPerPx / best.cmPerPx - 1) > 0.02)) return
  return best
}

function corroborated(metrics: MetricEvidenceSet, reg: CoordinateRegistration, cluster: NonNullable<ReturnType<typeof wallClusterExtent>>['rect']) {
  const spans: Span[] = []
  const labels = new Map((metrics.numericLattices ?? []).filter(l => l.frameId === reg.frameId).map(l => [l.id, l]))
  for (const d of metrics.dimensionObservations ?? []) {
    if (d.frameId !== reg.frameId || !d.ocr || !d.binding || d.binding.questionableEnds || d.binding.skipped.tick) continue
    const e = labels.get(d.ocr.latticeId)?.ensemble
    const v = e?.external
    if (!v?.confident || !v.stable || !v.valueCm || v.posterior < 0.95 || (e?.decision !== 'CONTESTS' && e?.decision !== 'AGREES')) continue
    const lo = d.axis === 'X' ? cluster.x0 : cluster.y0
    const hi = d.axis === 'X' ? cluster.x1 : cluster.y1
    if (d.spanPx < 0.8 * (hi - lo) || d.fromPx < lo - 3 || d.toPx > hi + 3) continue
    spans.push({ axis: d.axis, from: d.fromPx, to: d.toPx, cm: v.valueCm, chain: d.chainId, id: d.ocr.latticeId, agreed: e.decision === 'AGREES' })
  }
  const pair = pairedScale(spans)
  if (!pair) return
  const { cmPerPx, a, b } = pair
  const mpp = round6(cmPerPx / 100)
  const detail = `Two printed spans on separate chains: ${a.cm} cm over ${a.to - a.from} px and ${b.cm} cm over ${b.to - b.from} px. Derived scale, not verified on both axes.`
  const corrected: CoordinateRegistration = {
    ...reg, id: stableId('registration', 'paired-spans', { frameId: reg.frameId, labels: [a.id, b.id] }),
    metresPerPixelX: mpp, metresPerPixelY: mpp, anisotropy: 1, confidence: 0.35,
    anchors: [], rejected: [], residual: { rmsM: 0, maxM: 0, rmsPx: 0 },
    provenance: { name: 'reconstruction.paired-spans@1.0.0', extractor: 'DERIVED', detail }, note: detail,
  }
  return corrected
}

/**
 * B1: what asks for the pier reading. `PUBLISHED_SHORTFALL` (as before): the first reading covers under 80 % of the
 * published footprint. `WALLS_UNEXPLAINED` (a page that publishes no footprint): the drawing alone — the first
 * reading's bodies explain under three quarters of the dark wall ink the piers draw, which the second reading must then
 * explain, over a larger outline.
 */
/**
 * A midpoint inside a small rectangle is not evidence that the whole wall
 * fits inside it. Count the lengths of the actual ink runs covered by the
 * union of the bodies, omitting the gaps and avoiding overlapping votes.
 */
export function pierCoverage(sheet: Pick<PlanSheet, 'bands' | 'wallPx'>, cluster: PixelRect, bodies: readonly PixelRect[]): number | undefined {
  let total = 0
  let covered = 0
  const pad = sheet.wallPx
  for (const band of sheet.bands) {
    if (band.length < 2.5 * pad) continue
    const horizontal = band.axis === 'HORIZONTAL'
    const interval = (b: PixelRect, margin: number) => {
      const [x0, x1, y0, y1] = horizontal ? [b.x0, b.x1, b.y0, b.y1] : [b.y0, b.y1, b.x0, b.x1]
      return band.axisPx >= y0 - margin && band.axisPx <= y1 + margin ? { lo: x0 - margin, hi: x1 + margin } : undefined
    }
    const bounds = interval(cluster, 0)
    if (!bounds) continue
    const spans = bodies.flatMap((b) => {
      const span = interval(b, pad)
      return span ? [span] : []
    }).sort((a, b) => a.lo - b.lo)
    for (const segment of band.segments) {
      let start = Math.max(bounds.lo, segment.from)
      const end = Math.min(bounds.hi, segment.to)
      if (end <= start) continue
      total += end - start
      for (const span of spans) {
        covered += Math.max(0, Math.min(end, span.hi) - Math.max(start, span.lo))
        start = Math.max(start, span.hi)
        if (start >= end) break
      }
    }
  }
  if (!total) return undefined
  if (!bodies.length) return 0
  // A glazed wing contributes very little ink. The proposed bodies must also
  // reach the outer wall bands on both axes of this same sheet.
  const extent = (lo: 'x0' | 'y0', hi: 'x1' | 'y1') => {
    const low = Math.max(cluster[lo], Math.min(...bodies.map(b => b[lo])) - pad)
    const high = Math.min(cluster[hi], Math.max(...bodies.map(b => b[hi])) + pad)
    return cluster[hi] > cluster[lo] ? Math.max(0, high - low) / (cluster[hi] - cluster[lo]) : 1
  }
  return round6(Math.min(covered / total, extent('x0', 'x1'), extent('y0', 'y1')))
}

export type PierTrigger = 'PUBLISHED_SHORTFALL' | 'WALLS_UNEXPLAINED'

export function recoverFragmentedPlan(options: StructuralPassOptions, first: StructuralPassResult, trigger: PierTrigger = 'PUBLISHED_SHORTFALL') {
  const base = first.draft.base
  const publishedFigure = options.publishedAreas?.find(p => p.key === 'footprint_area' && p.unit === 'm2')?.value
  if (!base?.registration || base.frame.roles.storey !== 'GROUND') return
  if (trigger === 'PUBLISHED_SHORTFALL' && (!publishedFigure || publishedFigure <= 0)) return
  if (trigger === 'WALLS_UNEXPLAINED' && publishedFigure !== undefined) return
  const before = builtFootprintM2(first.layout.storeys, first.layout.footprintRegions)
  if (trigger === 'PUBLISHED_SHORTFALL' && before >= (publishedFigure as number) * 0.8) return
  const image = options.raster(base.frame)
  if (!image) return
  const read = pierSheet(image, base.mask)
  if (!read) return
  const { sheet, cluster, joined } = read
  if (trigger === 'WALLS_UNEXPLAINED') {
    const firstBodies = first.draft.footprintRegions.flatMap(r => r.frameId === base.frame.id && r.kind === 'BUILT' && r.pixelRect ? [r.pixelRect] : [])
    const ink = pierCoverage(sheet, cluster, firstBodies)
    if ((ink ?? wallCoverageOf(sheet, cluster, firstBodies)) >= 0.75) return
  }
  const original = base.registration
  const solution = options.metrics.metricSolutions?.find(s => s.frameId === base.frame.id)
  const registered = solution?.relation === 'CONFIRMED' && original.anchors.length >= 3
  const scale = registered ? original : corroborated(options.metrics, original, cluster)
  if (!scale || !wallThicknessPlausible(sheet.wallPx * scale.metresPerPixelX)) return
  const revised = registered ? undefined : metricsAtScale(options.metrics, base.frame.id, scale.metresPerPixelX * 100, Math.max(2, sheet.wallPx / 2))
  const metrics = !revised ? options.metrics : {
    ...revised.view,
    coordinateRegistrations: revised.view.coordinateRegistrations.map(r => r.id === original.id ? scale : r),
  }
  const sheetCache = new Map(options.sheetCache)
  sheetCache.set(base.frame.id, sheet)
  const result = composeStructuralLayout({ ...options, sheetCache, metrics, plan: {
    frameId: base.frame.id, extent: 'CHAIN_RECT', merge: 'LARGEST_FIRST', faces: 'OUTER_FACE',
    mouths: 'AS_DECIDED', usePierFaces: !registered, rereadEvidenceIds: revised?.reread ?? new Set(), alignByFitOnly: !registered,
  } })
  const built = builtFootprintM2(result.layout.storeys, result.layout.footprintRegions)
  const bodies = result.draft.footprintRegions.flatMap(r => r.frameId === base.frame.id && r.kind === 'BUILT' && r.pixelRect ? [r.pixelRect] : [])
  const coverage = (trigger === 'WALLS_UNEXPLAINED' ? pierCoverage(sheet, cluster, bodies) : undefined) ?? wallCoverageOf(sheet, cluster, bodies)
  options.debug?.(`pier reading: ${before} -> ${built}, coverage ${coverage}, ${scale.metresPerPixelX}, ${result.layout.gate.reasons.map(r => r.code)}`)
  // B1: the drawing decides (its walls explained, a body, a frame, the layout gate's own refusals); the published
  // footprint asked the question and is not then the answer's judge: how far the reading lies from it is reported
  if (coverage < 0.75 || !result.layout.masses.length || !worldFrameFrom(result.draft) || layoutRefused(result.layout)) return
  if (trigger === 'WALLS_UNEXPLAINED') {
    if (!(built > before)) return
    return { result, metrics, counts: { joined, before, built, coverage, frame: base.frame.id, scaleReRead: !registered, trigger } as Record<string, number | string | boolean>,
      why: `The first reading's bodies explain under three quarters of the wall runs or their span; the dark piers line up across openings on ${joined} bands, and the recovered outline (${built.toFixed(2)} m² against ${before.toFixed(2)} m²) explains ${Math.round(coverage * 100)} % of it. The page publishes no footprint to hold it against. ${registered ? 'The confirmed scale is unchanged.' : scale.note}` }
  }
  const published = publishedFigure as number
  const share = round6(built / published)
  return { result, metrics, counts: { joined, before, built, published, share, coverage, frame: base.frame.id, scaleReRead: !registered } as Record<string, number | string | boolean>,
    why: `The dark piers line up across openings on ${joined} bands. The recovered outline covers ${built.toFixed(2)} m², ${Math.round(share * 100)} % of the ${published} m² the page publishes: the page's figure asked for this second reading (the first covered ${Math.round((before / published) * 100)} % of it), and its agreement is reported, not a confirmation. ${registered ? 'The confirmed scale is unchanged.' : scale.note}` }
}

type PierReading = NonNullable<ReturnType<typeof pierSheet>>

/** Translation between two drawings is immaterial. Both dimensions and the
 * drawn thickness must agree, and the wall witness must span the dark ink. */
export function sameWallPrint(a: Pick<PierReading, 'cluster'> & { wallPx: number }, b: Pick<PierReading, 'cluster'> & { wallPx: number }): boolean {
  const close = (x: number, y: number) => x > 0 && y > 0 && Math.abs(x - y) <= Math.max(2, 0.015 * Math.min(x, y))
  return Math.abs(a.wallPx - b.wallPx) <= 0.15 * Math.min(a.wallPx, b.wallPx)
    && close(a.cluster.x1 - a.cluster.x0, b.cluster.x1 - b.cluster.x0)
    && close(a.cluster.y1 - a.cluster.y0, b.cluster.y1 - b.cluster.y0)
}

/** A faint roof/legend can reduce a full-width upper floor to an ambiguous
 * match on the partitions. Re-run the normal registration, never force a
 * storey into existence. The publisher's area is only a final veto. */
export function recoverAmbiguousStorey(options: StructuralPassOptions, first: StructuralPassResult) {
  const { base, plans, storeyRegistrations } = first.draft
  if (plans.length !== 2 || !base?.registration || base.frame.roles.storey !== 'GROUND' || layoutRefused(first.layout)) return
  const previous = storeyRegistrations.find(r => r.storeyIndex === 1 && r.decision === 'AMBIGUOUS')
  // (B1: a body taken up through the storey only as an approximation, `gap-storey-unplaced-1`, does not place it)
  if (!previous || (first.draft.masses.some(m => m.storeySpan.toIndex >= 1) && !first.draft.unresolved.some(u => u.id === 'gap-storey-unplaced-1'))) return
  const upper = plans.find(p => p.frame.id === previous.frameId)
  if (!upper || upper.registration || !['UPPER', 'ATTIC'].includes(upper.frame.roles.storey)) return
  const confirmed = options.metrics.metricSolutions?.some(s => s.frameId === base.frame.id && s.relation === 'CONFIRMED' && s.confidence === 'STRONG')
  if (!confirmed) return
  const read = (p: typeof base) => {
    const image = options.raster(p.frame)
    const fresh = image && pierSheet(image, p.mask)
    if (!fresh) return
    const { cluster, sheet } = fresh
    const { witness } = sheet
    if (!witness) return
    const edges = ['x0', 'y0', 'x1', 'y1'] as const
    if (edges.some(k => Math.abs(witness.rect[k] - cluster[k]) > sheet.wallPx / 2)) return
    return { cluster, sheet, wallPx: sheet.wallPx }
  }
  const low = read(base), high = read(upper)
  if (!low || !high || !sameWallPrint(low, high)) return
  const sheetCache = new Map(options.sheetCache)
  sheetCache.set(base.frame.id, low.sheet)
  sheetCache.set(upper.frame.id, high.sheet)
  const result = composeStructuralLayout({ ...options, sheetCache })
  const now = result.draft.storeyRegistrations.find(r => r.frameId === previous.frameId)
  if (now?.decision !== 'STACKED' || !now.chosen || Math.abs(now.chosen.scale - 1) > 0.02 ||
    now.chosen.score < 0.7 || (now.margin !== undefined && now.margin <= (now.resolution ?? 0)) ||
    !result.draft.masses.some(m => m.storeySpan.toIndex >= 1) || !worldFrameFrom(result.draft) || layoutRefused(result.layout)) return
  // B1: the drawings decide (the same wall print on both, a stacked placement at one scale, a clear margin); the
  // published footprint is reported beside the reading, and chooses nothing
  const published = options.publishedAreas?.find(p => p.key === 'footprint_area' && p.unit === 'm2')?.value
  const built = builtFootprintM2(result.layout.storeys, result.layout.footprintRegions)
  const before = builtFootprintM2(first.layout.storeys, first.layout.footprintRegions)
  const share = published && published > 0 ? round6(built / published) : undefined
  return { result, counts: { frame: upper.frame.id, score: now.chosen.score, fit: now.chosen.scale, built, before, ...(share !== undefined ? { published: published as number, share } : {}) },
    why: `The first upper-floor placement was ambiguous. On both drawings the dark walls span the same width and depth. The second registration fits an upper storey without an independent printed scale.${share !== undefined ? ` The lowest storey covers ${built.toFixed(2)} m², ${Math.round(share * 100)} % of the published footprint (reported, not a confirmation).` : ''}` }
}
