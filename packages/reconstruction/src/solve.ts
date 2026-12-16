/**
 * The solver: from sealed evidence to a building candidate.
 *
 * Read the order, because the order is the argument:
 *
 *  1. **Massing** from the plan's dimension chains. The footprint is the one
 *     thing a set of drawings states unambiguously and repeatedly, so it is
 *     settled first and everything else is measured against it.
 *  2. **Levels** from the section's ladder of level datums. Heights are the
 *     other thing a drawing states outright.
 *  3. **Views** are registered against 1 and 2. An elevation states no
 *     dimension of its own, so it borrows both of its scales from numbers
 *     already established — never from a camera fitted to its own pixels.
 *  4. **Openings and facade solids** are read off those registered views,
 *     after fusion has reduced a detector's hundreds of sightings to the
 *     handful of members a building actually has.
 *  5. **The roof** is derived, not read: the ridge height above the eaves and
 *     the span between them give the pitch, and a printed pitch corroborates
 *     it where one is legible.
 *  6. **The DSL program** is emitted and sealed, and nothing else may touch
 *     the model.
 *
 * Three rules hold throughout, and the code is arranged so that breaking them
 * would be conspicuous:
 *
 * - Nothing here knows which project it is reconstructing. There is no
 *   publisher, no project name, no reference model, and no constant that came
 *   from one. Every number is read from the evidence or defaulted from a
 *   building convention that is stated where it is used.
 * - Every primitive that reaches the model carries a trace to the hypothesis,
 *   the evidence and the observations behind it.
 * - Anything the evidence does not determine becomes an entry in `unresolved`.
 *   It is never quietly defaulted into geometry that looks decided.
 */
import { round6, stableId } from '@buildapp/source-common'
import type { PixelRect } from '@buildapp/source-common'
import type { SourceCoordinateFrame, SourceObservation, SourceObservationGraph } from '@buildapp/source-observations'
import type { Raster } from '@buildapp/source-cv'
import type { CoordinateRegistration, MetricEvidence, MetricEvidenceSet } from '@buildapp/source-metrics'
import type { BuildingCommand } from '@buildapp/commands'
import { detectContradictions, solveQuantity } from './constraints.js'
import type { Constraint, SolvedQuantity } from './constraints.js'
import { fuseCandidates } from './fusion.js'
import type { FusionCounts, RawCandidate } from './fusion.js'
import { buildingExtent, elevationMetric, registerElevations } from './views.js'
import type { BuildingSide, ElevationRegistration, MassingFacts } from './views.js'
import type { PrimitiveHypothesis, PrimitiveHypothesisSet, UnresolvedHypothesis } from './hypotheses.js'
import type { CandidateContradiction, PrimitiveTrace, SolverStep, UnresolvedCandidate } from './candidate.js'

export const SOLVER_NAME = 'reconstruction.solver' as const
export const SOLVER_VERSION = '1.0.0' as const

/**
 * Building conventions used where the sources say nothing.
 *
 * Every one of these is a DEFAULT, not a measurement, and everything built
 * from one is marked `ASSUMED` and listed in `unresolved`. They are collected
 * here rather than scattered through the code so that a reader can see the
 * whole set of things this solver is prepared to make up, and so that a
 * reviewer can argue with the list.
 */
export const CONVENTIONS = {
  /** A domestic external wall, when no plan dimension measures one. */
  wallThickness: 0.38,
  /** An intermediate floor slab. */
  slabThickness: 0.28,
  /** A roof build-up. */
  roofThickness: 0.28,
  /** An eaves overhang, when no elevation shows one clearly. */
  roofOverhang: 0.6,
  /** A storey, when the section gives no second datum. */
  storeyHeight: 2.8,
  /** The head of a domestic opening above its floor, when nothing states one. */
  openingHead: 2.2,
  /** A window's sill above its floor, when nothing states one. */
  windowSill: 0.9,
  /** A door leaf, when nothing states one. */
  doorHeight: 2.1,
  /**
   * The widest bar that can divide one opening without making it two.
   *
   * The same number as a mullion, and for the same reason: a transom, a
   * garage door's panel joint and the glazing bar under a fanlight all divide
   * a hole that the wall was built with as one hole.
   */
  transomM: 0.16,
} as const

export type ReconstructionInput = {
  label: string
  slug: string
  graph: SourceObservationGraph
  metrics: MetricEvidenceSet
  /** Restrict to these frames, for a mutation test that removes a drawing. */
  frameFilter?: (frame: SourceCoordinateFrame) => boolean
}

export type SolveContext = {
  steps: SolverStep[]
  constraints: Constraint[]
  quantities: SolvedQuantity[]
  hypotheses: PrimitiveHypothesis[]
  unresolvedHypotheses: UnresolvedHypothesis[]
  unresolved: UnresolvedCandidate[]
  traces: PrimitiveTrace[]
  fusion: FusionCounts
}

const step = (ctx: SolveContext, s: Omit<SolverStep, 'index'>): void => {
  ctx.steps.push({ ...s, index: ctx.steps.length })
}

const gap = (ctx: SolveContext, u: Omit<UnresolvedCandidate, 'id'>): void => {
  ctx.unresolved.push({ ...u, id: stableId('gap', u.what.slice(0, 40), { what: u.what, status: u.status }) })
}

// ---------------------------------------------------------------------------
// 1. massing
// ---------------------------------------------------------------------------

export type PlanChoice = { frame: SourceCoordinateFrame; registration: CoordinateRegistration; evidence: MetricEvidence[] }

/**
 * The plan to measure the building from.
 *
 * Several renderings of one plan are all registered, and they do not all
 * deserve equal weight: the one fitted from the most anchors, at the highest
 * resolution, with the smallest residual, is the one whose numbers to use. The
 * others corroborate it, and a disagreement between them is already recorded
 * as a conflict by the metric layer.
 */
export function choosePlan(graph: SourceObservationGraph, metrics: MetricEvidenceSet, keep?: (f: SourceCoordinateFrame) => boolean): PlanChoice | undefined {
  const candidates = metrics.coordinateRegistrations
    .filter((r) => r.plane === 'PLAN_XZ')
    .map((registration) => ({ registration, frame: graph.coordinateFrames.find((f) => f.id === registration.frameId) }))
    .filter((c): c is { registration: CoordinateRegistration; frame: SourceCoordinateFrame } => c.frame !== undefined)
    .filter((c) => c.frame.roles.storey === 'GROUND' || c.frame.roles.storey === 'UNKNOWN')
    .filter((c) => (keep ? keep(c.frame) : true))
  if (candidates.length === 0) return undefined
  const best = candidates.sort((a, b) => {
    const score = (c: (typeof candidates)[number]): number => c.registration.confidence * 2 + c.registration.anchors.length * 0.1 + Math.min(1, c.frame.size.width / 1000) - c.registration.residual.rmsM * 4
    return score(b) - score(a) || a.frame.id.localeCompare(b.frame.id)
  })[0]
  return { frame: best.frame, registration: best.registration, evidence: metrics.evidence.filter((e) => e.frameId === best.frame.id) }
}

/**
 * The chain on each axis that states the building's own dimension.
 *
 * Not simply the longest one. A plan carries several chains per axis and they
 * measure different things: the walls, the walls plus a terrace, one wing, a
 * run of internal divisions. Length alone picks whichever happens to reach
 * furthest across the sheet, which on a plan with an entrance zone at each end
 * is the one that includes the zones — and the building comes out two metres
 * too deep with no indication that anything went wrong.
 *
 * Three signals, in order:
 *
 *  1. **Corroboration.** Two chains on one axis whose totals agree are stating
 *     the same dimension twice, which is as close to certain as a drawing
 *     gets. That is the case the overall dimension and its own subdivision
 *     make — `1185` above `770 + 415` — and it wins outright.
 *  2. **How much of it was actually READ.** A chain every segment of which
 *     carries a printed number is a statement; one held together by segments
 *     derived from the scale is an inference, and inference loses.
 *  3. **Span**, last, to separate what the first two leave tied.
 *
 * The totals that lose are not discarded — they stay in the metric evidence as
 * the chains they are, so the zones and the subdivisions remain on the record.
 */
export function footprintFrom(metrics: MetricEvidenceSet, frameId: string): { width?: { value: number; chainId: string; evidenceIds: string[]; hard: boolean; why: string }; depth?: { value: number; chainId: string; evidenceIds: string[]; hard: boolean; why: string } } {
  const byId = new Map(metrics.evidence.map((e) => [e.id, e]))
  // A chain's total is recomputed here from the EVIDENCE its segments cite,
  // not read off the chain record. The chain knows the structure — which
  // segments there are and in what order — and the evidence knows the values,
  // and keeping one copy of each means a corrected reading reaches the
  // building instead of being shadowed by a total computed before the
  // correction.
  const valued = (c: (typeof metrics.chains)[number]): Array<{ value: number; origin: string; confidence: number; id?: string }> =>
    c.segments.map((s) => {
      const evidence = s.evidenceId ? byId.get(s.evidenceId) : undefined
      return { value: evidence?.value ?? s.valueCm ?? Number.NaN, origin: evidence?.origin ?? s.origin ?? 'UNRESOLVED', confidence: evidence?.confidence ?? s.confidence, id: s.evidenceId }
    })
  const chains = metrics.chains.filter((c) => c.frameId === frameId && c.segments.length > 0 && valued(c).every((v) => Number.isFinite(v.value)))
  const pick = (axis: 'HORIZONTAL' | 'VERTICAL') => {
    const mine = chains.filter((c) => c.axis === axis)
    if (mine.length === 0) return undefined
    const span = (c: (typeof mine)[number]): number => c.ticksPx[c.ticksPx.length - 1] - c.ticksPx[0]
    const readFraction = (c: (typeof mine)[number]): number => {
      const parts = valued(c)
      return parts.length === 0 ? 0 : parts.filter((p) => (p.origin === 'READ' || p.origin === 'CHAIN_CORRECTED') && p.confidence > 0.05).length / parts.length
    }
    const totalOf = (c: (typeof mine)[number]): number => round6(valued(c).reduce((a, p) => a + p.value, 0))
    const widest = Math.max(...mine.map(span))
    const scored = mine.map((c) => {
      const total = totalOf(c)
      const agrees = mine.filter((other) => other.id !== c.id && Math.abs(totalOf(other) - total) <= Math.max(2, total * 0.01))
      return { chain: c, total, agrees, score: agrees.length * 10 + readFraction(c) * 5 + span(c) / Math.max(1, widest) }
    })
    const best = scored.sort((a, b) => b.score - a.score || b.total - a.total || a.chain.id.localeCompare(b.chain.id))[0]
    const evidenceIds = valued(best.chain).map((p) => p.id).filter((id): id is string => id !== undefined)
    const fraction = readFraction(best.chain)
    // A total is a STATEMENT of the drawing only when every part of it was
    // printed there, or when a second chain that has SOME printed part says
    // the same thing. Two chains agreeing where neither carries a legible
    // number are not two statements — they are one sheet scale, derived
    // twice, and treating that as exact would make an inference unfalsifiable.
    const hard = fraction === 1 || (best.agrees.length > 0 && fraction > 0)
    return {
      value: round6(best.total / 100),
      chainId: best.chain.id,
      evidenceIds,
      hard,
      why:
        best.agrees.length > 0
          ? `two ${axis.toLowerCase()} chains agree on ${round6(best.total / 100)} m`
          : fraction === 1
            ? `a ${axis.toLowerCase()} chain whose every segment is printed sums to ${round6(best.total / 100)} m`
            : `the best-supported ${axis.toLowerCase()} chain sums to ${round6(best.total / 100)} m, with ${Math.round((1 - fraction) * 100)} per cent of it derived from the sheet scale rather than printed`,
    }
  }
  return { width: pick('HORIZONTAL'), depth: pick('VERTICAL') }
}

// ---------------------------------------------------------------------------
// 2. levels
// ---------------------------------------------------------------------------

export type LevelFacts = {
  /** Floor elevations above the entrance level, ground up. */
  floors: number[]
  /** Storey heights between them. */
  heights: number[]
  /** The highest datum the section prints: the ridge, where one is marked. */
  topDatum?: number
  /** The datum below the ridge: where the walls stop and the roof begins. */
  eaves?: number
  evidenceIds: string[]
  /** Whether the floors came from printed datums (a ladder of at least two) or from a convention. */
  measured: boolean
  /**
   * v3.51 (C1a): what each floor rests on, index for index with `floors`. A floor is PRINTED where its own datum was
   * read, DATUM_ZERO where it is the ±0,00 every printed height is measured from but whose own mark was not read, and
   * CONVENTION where nothing printed states it.
   */
  floorBasis: LevelBasis[]
  /**
   * v3.51 (C1a): what each height rests on, index for index with `heights`. PRINTED_DIFFERENCE is the gap between two
   * printed datums (a derived quantity, never a printed one); CONVENTION is the conventional storey height;
   * REPEATED_BELOW is the storey below's height taken again for a storey no datum closes. A `measured` bundle can hold
   * CONVENTION and REPEATED_BELOW heights: those are assumptions, whatever the bundle's flag says.
   */
  heightBasis: HeightBasis[]
  /**
   * SHAPE-LIVE-01: the highest datum read was refused as the ridge because the section draws its roof well above it
   * (`v2/section-datums.ts`); why, and whether it was kept as a floor.
   */
  topRefused?: { value: number; keptAsFloor: boolean; onSlab: boolean; why: string; datums: Array<{ id: string; value: number; row: number }> }
  /** E13: two upper floor marks of one storey in two parts (a split level): the main body's kept, the other named. */
  splitLevel?: { kept: number; other: number; why: string }
}

export type LevelBasis = 'PRINTED' | 'DATUM_ZERO' | 'CONVENTION'
export type HeightBasis = 'PRINTED_DIFFERENCE' | 'CONVENTION' | 'REPEATED_BELOW'

/** E13: two upper floor marks this close, both on slabs, are one storey's two parts; and a split level is above the ground. */
export const SPLIT_LEVEL_MAX_M = 1.2
export const SPLIT_LEVEL_MIN_FLOOR_M = 1.5

/** What the section's drawing says about the highest datum read: the ridge, or a mark below the drawn roof. */
export type TopDatumCheck = (datums: Array<{ id: string; value: number; row: number }>) => { belowDrawnRoof: boolean; onSlab: boolean; why: string } | undefined

/**
 * The storeys, from the heights a section prints.
 *
 * A published section marks the finished floor of each storey and the ridge.
 * The gaps between consecutive datums are storey heights — except the last
 * one, which is the roof and is not a storey. Telling them apart needs one
 * rule, and the rule is geometric: the top datum is the ridge when the drawing
 * also shows a roof, and a gap smaller than a door is not a storey at all.
 */
export function levelsFrom(
  metrics: MetricEvidenceSet,
  frameId?: string,
  topCheck?: TopDatumCheck,
  /**
   * E13: how many storeys at or above the ground the plans show (one per storey a floor plan is drawn for), when
   * known. Which storeys a house has is the plans' to say: a mark below the ridge printed over a slab is a floor only
   * where reading it as the eaves would leave a storey the plans show without one.
   */
  planStoreys?: number,
): LevelFacts {
  const datums = metrics.evidence
    .filter((e) => e.kind === 'LEVEL_DATUM' && (frameId === undefined || e.frameId === frameId))
    .filter((e) => e.association.kind !== 'UNATTACHED')
    .sort((a, b) => a.value - b.value)
  if (datums.length < 2) return { floors: [0], heights: [CONVENTIONS.storeyHeight], evidenceIds: datums.map((d) => d.id), measured: false, floorBasis: ['CONVENTION'], heightBasis: ['CONVENTION'] }
  const read: number[] = []
  for (const d of datums) {
    // Two datums a few centimetres apart are a finished floor and a structural
    // one, not two storeys.
    if (read.length > 0 && Math.abs(d.value - read[read.length - 1]) < 0.4) continue
    read.push(round6(d.value))
  }
  // A small negative height is the ground outside, not a floor: a section
  // marks the terrain a step below the ground floor's ±0.00. And every
  // height on a section is measured FROM ±0.00, so the ground floor is at
  // zero whether or not the reader managed to read the ±0.00 mark itself —
  // without this, a missed ±0.00 makes the terrain the ground floor and the
  // eaves the first-floor level.
  const terrain = (v: number): boolean => v < -0.05 && v > -1.5
  const values = read.filter((v) => !terrain(v))
  // B1: the same holds under a basement: a basement floor (a datum below the terrain band) and a mark above it do not
  // make the basement the ground floor — the ±0,00 they are both measured from stands between them
  const zeroAdded = values.length > 0 && !values.some((v) => Math.abs(v) < 0.05) && values.some((v) => v > 0)
  if (zeroAdded) values.splice(values.findIndex((v) => v > 0), 0, 0)
  if (values.length < 2) return { floors: [0], heights: [CONVENTIONS.storeyHeight], evidenceIds: datums.map((d) => d.id), measured: false, floorBasis: ['CONVENTION'], heightBasis: ['CONVENTION'] }
  // v3.51 (C1a): the ±0,00 put in where its mark was not read is the datum system's zero, not a reading
  const basisOf = (floors: number[]): LevelBasis[] => floors.map((v) => (zeroAdded && Math.abs(v) < 1e-9 ? 'DATUM_ZERO' : 'PRINTED'))
  // SHAPE-LIVE-01: the highest datum is the ridge only if nothing of the building is drawn far above it. A section
  // whose apex label was not read still draws its roof; the datum under it is the eaves or the attic floor, and the
  // ridge is left to the roof's own rules rather than sunk to that datum.
  const rowOf = (v: number): number | undefined => {
    const d = datums.find((x) => Math.abs(x.value - v) < 1e-6 && x.measuredGeometry?.type === 'SEGMENT')
    return d && d.measuredGeometry?.type === 'SEGMENT' ? d.measuredGeometry.a.y : undefined
  }
  // every datum the reader placed on the sheet, the ones a few centimetres from another included: each is a row
  const placed = datums.map((d) => ({ id: d.id, value: round6(d.value), row: rowOf(d.value) })).filter((d): d is { id: string; value: number; row: number } => d.row !== undefined)
  const check = topCheck && placed.some((d) => Math.abs(d.value - values[values.length - 1]) < 1e-6) ? topCheck(placed) : undefined
  if (check?.belowDrawnRoof) {
    // It is the top of the walls below it — an eave mark, or the slab of an attic or a ceiling under the roof — and
    // never a floor of its own: which storeys the house has is the plans' to say, and a slab under a bungalow's roof
    // would otherwise make a storey no plan shows.
    const top = values[values.length - 1]
    const floors = values.slice(0, values.length - 1)
    const heights: number[] = []
    for (let i = 0; i + 1 < floors.length; i += 1) heights.push(round6(floors[i + 1] - floors[i]))
    if (floors.length > 0) heights.push(round6(top - floors[floors.length - 1]))
    return { floors, heights, topDatum: undefined, eaves: undefined, evidenceIds: datums.map((d) => d.id), measured: true, floorBasis: basisOf(floors), heightBasis: heights.map((): HeightBasis => 'PRINTED_DIFFERENCE'), topRefused: { value: top, keptAsFloor: false, onSlab: check.onSlab, why: check.why, datums: placed } }
  }
  const topDatum = values[values.length - 1]
  // E13 (a development section: two upper floor marks half a metre apart, one over a garage and one over the house): the mark below the ridge printed over
  // a slab across the building is a floor, not the eaves; an upper-floor mark less than SPLIT_LEVEL_MAX_M below it is
  // the same storey's other part — a split level — not a storey of its own. The main body's floor is the one printed nearer the ridge mark across the sheet (the ridge stands over
  // the main body); the other is named, not dropped. Neither is the eaves: the walls' head is then left to the roof.
  const xOf = (v: number): number | undefined => {
    const d = datums.find((x) => Math.abs(x.value - v) < 1e-6 && x.measuredGeometry?.type === 'SEGMENT')
    return d && d.measuredGeometry?.type === 'SEGMENT' ? (d.measuredGeometry.a.x + d.measuredGeometry.b.x) / 2 : undefined
  }
  // the section's own slab test (`readTopDatum`): a dark run along the mark's row across much of the building's width
  // every height is measured from ±0,00: where its own mark was not read, its row is where the other marks' ladder puts it
  const withZero = ((): Array<{ id: string; value: number; row: number }> => {
    if (placed.some((d) => Math.abs(d.value) < 0.05) || placed.length < 2) return placed
    const [a, b] = [placed[0], placed[placed.length - 1]]
    if (Math.abs(a.row - b.row) < 1e-6) return placed
    const mpp = (b.value - a.value) / (a.row - b.row)
    return [...placed, { id: 'zero-from-ladder', value: 0, row: round6(a.row + a.value / mpp) }]
  })()
  const onSlab = (v: number): boolean => topCheck?.(withZero.filter((d) => d.value <= v + 1e-6))?.onSlab === true
  if (values.length >= 4) {
    const [lower, upper] = [values[values.length - 3], values[values.length - 2]]
    const topX = xOf(topDatum)
    const lx = xOf(lower)
    const ux = xOf(upper)
    // the mark below the ridge would be the eaves; one printed over a slab across the building is a floor instead, and
    // a lower upper-floor mark within SPLIT_LEVEL_MAX_M of it is that storey's other part
    // (the storeys the plans show must have room for it: the split level's floors, at or above ±0,00, no more than them)
    const splitFloorsAbove = values.slice(0, values.length - 3).filter((v) => v > -0.05).length + 1
    if (planStoreys !== undefined && splitFloorsAbove <= planStoreys && lower >= SPLIT_LEVEL_MIN_FLOOR_M && upper - lower <= SPLIT_LEVEL_MAX_M && topX !== undefined && lx !== undefined && ux !== undefined && onSlab(upper)) {
      const main = Math.abs(lx - topX) <= Math.abs(ux - topX) ? lower : upper
      const other = main === lower ? upper : lower
      const floors = [...values.slice(0, values.length - 3), main]
      const heights: number[] = []
      for (let i = 0; i + 1 < floors.length; i += 1) heights.push(round6(floors[i + 1] - floors[i]))
      const heightBasis: HeightBasis[] = heights.map((): HeightBasis => 'PRINTED_DIFFERENCE')
      heightBasis.push(heights.length > 0 ? 'REPEATED_BELOW' : 'CONVENTION')
      heights.push(heights.length > 0 ? heights[heights.length - 1] : CONVENTIONS.storeyHeight)
      return { floors, heights, topDatum, eaves: undefined, evidenceIds: datums.map((d) => d.id), measured: true, floorBasis: basisOf(floors), heightBasis, splitLevel: { kept: main, other, why: `${main.toFixed(2)} and ${other.toFixed(2)} are both printed over slabs ${round6(Math.abs(upper - lower)).toFixed(2)} m apart: one storey in two parts; ${main.toFixed(2)} is printed nearer the ridge mark, over the main body, and ${other.toFixed(2)} is the other part's floor` } }
    }
  }
  // A section of a pitched house marks its heights in a fixed order: the floor
  // of each storey, then the EAVES where the walls stop, then the ridge. So
  // the top two datums are not storeys — the highest is the roof's apex and
  // the one below it is the top of the walls — and reading them as floors is
  // how a two-storey house comes out three storeys tall with a flat roof
  // wedged inside it.
  //
  // Below three datums there is nothing to split: a section that prints only a
  // floor and a ridge states no storey height at all, and the last gap is
  // taken as the storey rather than invented.
  // E13 (a section whose eaves mark was not read): the mark below the ridge printed over a
  // slab across the building is that storey's floor, not the eaves — the walls' head is then left to the roof
  // — only where the plans show a storey that, with that mark read as the eaves, would have no floor: a ceiling slab
  // under a bungalow's roof, or over a two-storey house's upper storey, is the walls' head and never a storey no plan shows
  const floorsIfEaves = values.slice(0, values.length - 2).filter((v) => v > -0.05).length
  const belowTopOnSlab = planStoreys !== undefined && floorsIfEaves < planStoreys && values.length >= 3 && values[values.length - 2] >= SPLIT_LEVEL_MIN_FLOOR_M && onSlab(values[values.length - 2])
  // B1: and the eaves stand above the ground floor — under a basement the mark below the ridge can be the ±0,00 itself
  const hasEaves = values.length >= 3 && !belowTopOnSlab && values[values.length - 2] > 0.05
  const eaves = hasEaves ? values[values.length - 2] : undefined
  const floors = hasEaves ? values.slice(0, values.length - 2) : values.slice(0, Math.max(1, values.length - 1))
  const heights: number[] = []
  for (let i = 0; i + 1 < floors.length; i += 1) heights.push(round6(floors[i + 1] - floors[i]))
  const heightBasis: HeightBasis[] = heights.map((): HeightBasis => 'PRINTED_DIFFERENCE')
  // v3.51 (C1a): the top storey's height is printed (a difference) only where the eaves close it; a section printing
  // just ±0,00 and the ridge states no storey height, and the 2.80 m taken then is a convention, not a reading
  if (eaves !== undefined && floors.length > 0) {
    heights.push(round6(eaves - floors[floors.length - 1]))
    heightBasis.push('PRINTED_DIFFERENCE')
  } else if (heights.length === 0) {
    heights.push(CONVENTIONS.storeyHeight)
    heightBasis.push('CONVENTION')
  } else {
    heights.push(heights[heights.length - 1])
    heightBasis.push('REPEATED_BELOW')
  }
  return { floors, heights, topDatum, eaves, evidenceIds: datums.map((d) => d.id), measured: true, floorBasis: basisOf(floors), heightBasis }
}

// ---------------------------------------------------------------------------
// 3. views
// ---------------------------------------------------------------------------

/** Register every elevation the graph carries against the massing already established. */
export function registerElevationFrames(
  graph: SourceObservationGraph,
  massing: MassingFacts,
  keep?: (f: SourceCoordinateFrame) => boolean,
  raster?: (frame: SourceCoordinateFrame) => Raster | undefined,
): { registrations: ElevationRegistration[]; refused: Array<{ frameId: string; why: string }> } {
  const seenAsset = new Set<string>()
  const refusedEarly: Array<{ frameId: string; why: string }> = []
  const frames: Array<{ frame: SourceCoordinateFrame; extent: PixelRect; extentWhy: string }> = []
  const ordered = graph.coordinateFrames
    .filter((f) => f.roles.projection === 'ORTHOGRAPHIC_ELEVATION')
    .filter((f) => (keep ? keep(f) : true))
    .sort((a, b) => b.size.width - a.size.width || a.id.localeCompare(b.id))
  for (const frame of ordered) {
    // One registration per drawing: a second rendering of the same elevation
    // adds pixels, not evidence.
    if (seenAsset.has(frame.assetId)) continue
    const measured = buildingExtent(
      frame,
      graph.observations.filter((o) => o.frameId === frame.id),
      raster?.(frame),
    )
    if (!measured) {
      refusedEarly.push({ frameId: frame.id, why: 'nothing was traced on this drawing and its pixels show no straight architectural structure, so there is nothing to scale against' })
      continue
    }
    seenAsset.add(frame.assetId)
    frames.push({ frame, extent: measured.rect, extentWhy: measured.why })
  }
  const { registrations, refused } = registerElevations(frames, massing)
  return { registrations, refused: [...refusedEarly, ...refused].sort((a, b) => a.frameId.localeCompare(b.frameId)) }
}

// ---------------------------------------------------------------------------
// 4. facade features
// ---------------------------------------------------------------------------

const rectOfObservation = (o: SourceObservation): PixelRect | undefined => {
  const g = o.pixelGeometry
  if (g.type === 'RECT') return g.rect
  const points = g.type === 'POLYGON' || g.type === 'POLYLINE' ? g.points : g.type === 'SEGMENT' ? [g.a, g.b] : g.type === 'POINT' ? [g.point] : g.lines.flatMap((l) => [l.a, l.b])
  if (points.length === 0) return undefined
  return { x0: Math.min(...points.map((p) => p.x)), y0: Math.min(...points.map((p) => p.y)), x1: Math.max(...points.map((p) => p.x)), y1: Math.max(...points.map((p) => p.y)) }
}

/** Turn observations on registered views into raw candidates the fusion layer can reduce. */
export function candidatesFrom(graph: SourceObservationGraph, registrations: readonly ElevationRegistration[], kinds: readonly string[]): RawCandidate<{ side: BuildingSide; registration: ElevationRegistration }>[] {
  const byFrame = new Map(registrations.map((r) => [r.frameId, r]))
  const out: RawCandidate<{ side: BuildingSide; registration: ElevationRegistration }>[] = []
  for (const o of graph.observations) {
    if (!kinds.includes(o.kind)) continue
    const registration = byFrame.get(o.frameId)
    if (!registration || !registration.side) continue
    const box = rectOfObservation(o)
    if (!box) continue
    const frame = graph.coordinateFrames.find((f) => f.id === o.frameId)
    if (!frame) continue
    const width = box.x1 - box.x0
    const height = box.y1 - box.y0
    out.push({
      id: o.id,
      frameId: o.frameId,
      assetKey: `${registration.side}`,
      box,
      norm: { x0: round6(box.x0 / frame.size.width), y0: round6(box.y0 / frame.size.height), x1: round6(box.x1 / frame.size.width), y1: round6(box.y1 / frame.size.height) },
      orientation: width > height * 1.6 ? 'HORIZONTAL' : height > width * 1.6 ? 'VERTICAL' : 'OTHER',
      confidence: o.confidence,
      depthLayer: o.depthLayer,
      viewRole: 'ORTHOGRAPHIC_ELEVATION',
      observationIds: [o.id],
      payload: { side: registration.side, registration },
    })
  }
  return out.sort((a, b) => a.id.localeCompare(b.id))
}

export { fuseCandidates, elevationMetric, detectContradictions, solveQuantity, step, gap }
export type { Constraint, SolvedQuantity, CandidateContradiction, PrimitiveTrace, SolverStep, UnresolvedCandidate }
