/**
 * BUILDPLAN-ANALYZER-005T-N3: a ridge height for a gable the publisher specifies, when no section prints one.
 *
 * The roof is built from a ridge datum the section prints (`levelsFrom` → `topDatum`); without it a house the page
 * specifies as a gable has no roof at all, and the model either refuses or would be a roofless box. A page often
 * prints, besides the pitch, the knee wall of the top storey and the building's overall height. With the top storey's
 * floor and the span across the ridge the layout already chose, those give the ridge:
 *
 *   R = F + K + h · tan(pitch)      (F the top storey's floor, K the knee wall, h half the span across the ridge)
 *
 * and the overall height checks it: the building is H tall above the terrain, so H − (R + B) must be a plausible
 * terrain depth below ±0.00, for some roof build-up B between nothing and a conventional roof. A height that does
 * not fit refuses the datum. The datum is never a printed one: the storey floor may itself be a convention, the
 * build-up is assumed, the terrain is not read, so the result says ASSUMED_FOR_RENDERING and the run warns. It feeds
 * the roof and nothing else — no render is measured on it.
 *
 * Precedence: a section's ridge datum wins; this rule only runs without one. A GABLE and (EXTERIOR-COMPLETE,
 * Zefiranty) a HIP are answered; a flat or unknown roof is never routed through it. A gable's span across the ridge is
 * the layout's ridge axis, never changed to make numbers fit; a hip pitched alike on every side rises over its body's
 * shorter span, which is geometry, not a choice:
 *
 *   R = F + K + min(w, d) / 2 · tan(pitch)
 *
 * v3.51 (ANY-LINK): a single-storey house has no knee wall to print — its roof sits on the walls of its only storey.
 * There the storey's own wall height stands where the knee wall does (K = the storey's height as the solver has it,
 * printed or the named convention), and the same published building height checks the result the same way. A house
 * with a storey above the ground one, or an attic, is never answered this way: its eaves are a knee wall the page did
 * not print.
 */
import { round6 } from '@buildapp/source-common'
import type { MetricEvidenceSet } from '@buildapp/source-metrics'
import { CONVENTIONS } from '../solve.js'

/** The terrain depths below ±0.00 the solver already accepts as a terrain datum (`reconstruct-v2.ts`). */
export const ROOF_DATUM_TERRAIN_DEPTH_M = { min: 0.05, max: 1.5 } as const
/** How far a printed terrain datum may sit from the one the building height implies. */
const PRINTED_TERRAIN_TOLERANCE_M = 0.05

export type ApproximateRidgeInput = {
  /** The section's printed ridge; when present the rule does nothing. */
  printedRidgeY: number | undefined
  roof: { kind: string; pitchDeg?: number; pitchAuthority?: string; ridgeAxis?: 'X' | 'Z' } | undefined
  /** The main body's plan rectangle. */
  body: { x0: number; x1: number; z0: number; z1: number }
  /** The top storey's floor, as the solver already has it, and whether a section printed it. */
  topFloorY: number
  topFloorPrinted: boolean
  metrics: Pick<MetricEvidenceSet, 'evidence'>
  publishedFacts: ReadonlyArray<{ key: string; value: number; unit: string }>
  /** A terrain datum the drawings print (negative, metres), when one was read. */
  printedTerrainY?: number
  /**
   * v3.51: the wall height of the top storey when it is the house's ONLY storey (no storey above the ground one, no
   * attic plan), and whether the sources print it. Absent for every other house.
   */
  singleStoreyWalls?: { heightM: number; printed: boolean }
  /**
   * B1 (A1 #7): a house of more than one storey whose page prints no knee wall, or a house whose page prints no building
   * height, keeps its roof on an APPROXIMATE datum instead of losing it: the eaves from the section's own eaves mark, a
   * full top storey's own walls, or — over an attic — an assumed knee wall (DISPLAY_ASSUMPTION). Absent, the rule is the
   * strict one above. With a published height the ridge is still checked against it; without one it is named unchecked.
   */
  upperWalls?: { role: 'ATTIC' | 'FULL'; heightM: number; printed: boolean; sectionEavesY?: number }
}

export type ApproximateRidge = {
  ridgeY: number
  eaveY: number
  /**
   * What the eaves stand on above the top storey's floor: a printed knee wall, or (v3.51) a single storey's own walls;
   * B1: the section's eaves mark, a full top storey's own walls, or an assumed knee wall over an attic.
   */
  eavesBasis: 'PRINTED_KNEE_WALL' | 'SINGLE_STOREY_WALLS' | 'SECTION_EAVES' | 'TOP_STOREY_WALLS' | 'ASSUMED_KNEE_WALL'
  /** B1: whether a published building height checked the ridge (false: the page prints none, and the datum is unchecked). */
  checked: boolean
  kneeWallM: number
  buildingHeightM: number
  halfSpanM: number
  /** H − R: the terrain depth plus roof build-up the published height leaves. */
  heightMarginM: number
  evidenceIds: string[]
  why: string
}

export type ApproximateRidgeResult = { ok: true; datum: ApproximateRidge } | { ok: false; reason: string }

const PITCH_AUTHORITIES = new Set(['PUBLISHED_SPECIFICATION', 'PRINTED_ANGLE'])

const NO_KNEE_WALL = 'the page prints no knee wall'
/** B1: DISPLAY_ASSUMPTION — the knee wall of an attic whose page and section state none (a common attic knee wall). */
export const ASSUMED_ATTIC_KNEE_WALL_M = 1.0

/** The one knee-wall height the page's specification prints, in metres; several different ones are no answer. */
function kneeWallOf(metrics: Pick<MetricEvidenceSet, 'evidence'>): { m: number; id: string } | { error: string } {
  const read = metrics.evidence.filter((e) => e.kind === 'LINEAR_DIMENSION' && e.association.kind === 'PUBLISHED_SPECIFICATION' && e.id.startsWith('metric-spec-knee-wall-'))
  const values = [...new Set(read.map((e) => round6(e.unit === 'cm' ? e.value / 100 : e.unit === 'mm' ? e.value / 1000 : e.value)))]
  if (values.length === 0) return { error: NO_KNEE_WALL }
  if (values.length > 1) return { error: `the page prints ${values.length} different knee walls (${values.join(', ')} m)` }
  if (values[0] < 0.3 || values[0] > 2) return { error: `a knee wall of ${values[0]} m is not one` }
  return { m: values[0], id: read[0].id }
}

// The layout's default (long-way) axis sometimes makes the stated height
// impossible. Only use the perpendicular span when independent printed facts
// corroborate it and neither ridge nor eave fixed the layout's axis.
export function ridgeForUnmeasuredAxis(input: ApproximateRidgeInput, allowTurn: boolean) {
  const first = approximateRidgeDatum(input)
  const roof = input.roof
  if (first.ok || !allowTurn || !roof?.ridgeAxis || roof.kind !== 'GABLE' || input.printedRidgeY !== undefined) return { result: first }
  const axis = roof.ridgeAxis === 'X' ? 'Z' as const : 'X' as const
  const alt = approximateRidgeDatum({ ...input, roof: { ...roof, ridgeAxis: axis } })
  if (!alt.ok || !alt.datum.checked || alt.datum.eavesBasis !== 'PRINTED_KNEE_WALL') return { result: first }
  return { axis, result: { ok: true as const, datum: { ...alt.datum, why: `DISPLAY_ASSUMPTION: alternate ridge axis ${axis} because ${first.reason}. ${alt.datum.why}` } } }
}

export function approximateRidgeDatum(input: ApproximateRidgeInput): ApproximateRidgeResult {
  if (input.printedRidgeY !== undefined) return { ok: false, reason: 'the section prints a ridge datum, which stands' }
  const roof = input.roof
  if (!roof || (roof.kind !== 'GABLE' && roof.kind !== 'HIP')) return { ok: false, reason: `the main roof is ${roof?.kind ?? 'not known'}; only a gable or a hip is answered here` }
  if (roof.pitchDeg === undefined || !PITCH_AUTHORITIES.has(roof.pitchAuthority ?? '')) return { ok: false, reason: 'no pitch the publisher or a drawing prints' }
  if (roof.pitchDeg < 15 || roof.pitchDeg > 60) return { ok: false, reason: `a pitch of ${roof.pitchDeg}° is outside what this rule answers` }
  if (roof.kind === 'GABLE' && !roof.ridgeAxis) return { ok: false, reason: 'the layout chose no ridge axis' }
  const printedKnee = kneeWallOf(input.metrics)
  const walls = input.singleStoreyWalls
  // a single storey's roof sits on that storey's walls: they stand where a knee wall would, when the page prints none
  const storeyWalls = 'error' in printedKnee && printedKnee.error === NO_KNEE_WALL && walls && walls.heightM >= 2.2 && walls.heightM <= 4 ? walls : undefined
  // B1: no knee wall printed over a house of more storeys than one: the section's eaves, a full top storey's walls, or an assumed attic knee wall
  const upper = input.upperWalls
  const upperKnee = 'error' in printedKnee && printedKnee.error === NO_KNEE_WALL && !storeyWalls && upper
    ? upper.sectionEavesY !== undefined && upper.sectionEavesY - input.topFloorY >= 0.3 && upper.sectionEavesY - input.topFloorY <= 4
      ? { m: round6(upper.sectionEavesY - input.topFloorY), basis: 'SECTION_EAVES' as const }
      : upper.role === 'FULL' && upper.heightM >= 2.2 && upper.heightM <= 4
        ? { m: round6(upper.heightM), basis: 'TOP_STOREY_WALLS' as const }
        : { m: ASSUMED_ATTIC_KNEE_WALL_M, basis: 'ASSUMED_KNEE_WALL' as const }
    : undefined
  if ('error' in printedKnee && !storeyWalls && !upperKnee) return { ok: false, reason: printedKnee.error }
  const knee = !('error' in printedKnee) ? printedKnee : storeyWalls ? { m: round6(storeyWalls.heightM), id: undefined } : { m: (upperKnee as NonNullable<typeof upperKnee>).m, id: undefined }
  const eavesBasis: ApproximateRidge['eavesBasis'] = storeyWalls ? 'SINGLE_STOREY_WALLS' : upperKnee ? upperKnee.basis : 'PRINTED_KNEE_WALL'
  const heights = input.publishedFacts.filter((f) => f.key === 'building_height' && f.unit === 'm')
  if (heights.length > 1) return { ok: false, reason: 'the page prints more than one building height' }
  // B1: without a published height the datum is built unchecked, and named so — where the strict rule is asked (no
  // B1 fallback given), the height is still required
  if (heights.length === 0 && !upper) return { ok: false, reason: 'the page prints no building height' }
  const H = heights.length === 1 ? heights[0].value : undefined
  if (H !== undefined && !(H >= 3 && H <= 20)) return { ok: false, reason: `a building height of ${H} m is not plausible` }
  const [w, d] = [input.body.x1 - input.body.x0, input.body.z1 - input.body.z0]
  const half = round6((roof.kind === 'HIP' ? Math.min(w, d) : roof.ridgeAxis === 'X' ? d : w) / 2)
  if (!(half > 0)) return { ok: false, reason: 'no span across the ridge' }
  const rise = half * Math.tan((roof.pitchDeg * Math.PI) / 180)
  const eaveY = round6(input.topFloorY + knee.m)
  const ridgeY = round6(eaveY + rise)
  const pitchIdOf = (): string | undefined => input.metrics.evidence.find((e) => e.kind === 'ANGLE' && e.association.kind === 'PUBLISHED_SPECIFICATION')?.id
  const kneeWords =
    eavesBasis === 'SECTION_EAVES' ? `the section's eaves mark (${knee.m} m above it)`
      : eavesBasis === 'TOP_STOREY_WALLS' ? `the walls of the top storey ${knee.m} m${upper?.printed ? '' : ' (a conventional storey height)'}`
        : eavesBasis === 'ASSUMED_KNEE_WALL' ? `an ASSUMED knee wall of ${knee.m} m (DISPLAY_ASSUMPTION: no knee wall is printed)`
          : eavesBasis === 'SINGLE_STOREY_WALLS' ? `the walls of its only storey ${knee.m} m` : `the printed knee wall ${knee.m} m`
  if (H === undefined) {
    const pitchId = pitchIdOf()
    return { ok: true, datum: { ridgeY, eaveY, eavesBasis, checked: false, kneeWallM: knee.m, buildingHeightM: 0, halfSpanM: half, heightMarginM: 0, evidenceIds: [...(knee.id ? [knee.id] : []), ...(pitchId ? [pitchId] : [])], why: `no section prints a ridge and the page prints no building height: taken at ${ridgeY} m (APPROXIMATE, unchecked) from the top storey's floor ${input.topFloorY} m${input.topFloorPrinted ? '' : ' (a conventional storey height, not printed)'} + ${kneeWords} + ${half} m × tan ${roof.pitchDeg}° — a datum for rendering, not a measurement` } }
  }
  const margin = round6(H - ridgeY)
  // H − (R + B) = d for some build-up B ∈ [0, roof] and a terrain depth d.
  const buildUp = CONVENTIONS.roofThickness
  if (input.printedTerrainY !== undefined) {
    const d = -input.printedTerrainY
    if (margin < d - PRINTED_TERRAIN_TOLERANCE_M || margin > d + buildUp + PRINTED_TERRAIN_TOLERANCE_M) {
      return { ok: false, reason: `the published height ${H} m over the printed terrain ${input.printedTerrainY} m leaves ${round6(margin - d)} m for the roof above a ridge at ${ridgeY} m, outside 0–${buildUp} m` }
    }
  } else if (margin < ROOF_DATUM_TERRAIN_DEPTH_M.min || margin > ROOF_DATUM_TERRAIN_DEPTH_M.max + buildUp) {
    return { ok: false, reason: `the published height ${H} m contradicts a ridge at ${ridgeY} m (it leaves ${margin} m, outside ${ROOF_DATUM_TERRAIN_DEPTH_M.min}–${round6(ROOF_DATUM_TERRAIN_DEPTH_M.max + buildUp)} m for terrain and roof build-up)` }
  }
  const pitchId = input.metrics.evidence.find((e) => e.kind === 'ANGLE' && e.association.kind === 'PUBLISHED_SPECIFICATION')?.id
  const why =
    `no section prints a ridge: taken at ${ridgeY} m from the top storey's floor ${input.topFloorY} m${input.topFloorPrinted ? '' : ' (a conventional storey height, not printed)'} + ${storeyWalls ? `the walls of its only storey ${knee.m} m${storeyWalls.printed ? '' : ' (a conventional storey height, not printed)'}` : kneeWords} + ${half} m × tan ${roof.pitchDeg}°${roof.kind === 'HIP' ? ' (a hip rises over half its shorter span)' : ''}; ` +
    `the published building height ${H} m leaves ${margin} m for terrain${input.printedTerrainY === undefined ? ' (not read)' : ''} and roof build-up (assumed nil at the eaves), which is consistent — an approximate datum for rendering, not a printed one`
  return { ok: true, datum: { ridgeY, eaveY, eavesBasis, checked: true, kneeWallM: knee.m, buildingHeightM: H, halfSpanM: half, heightMarginM: margin, evidenceIds: [...(knee.id ? [knee.id] : []), ...(pitchId ? [pitchId] : [])], why } }
}

/**
 * EXTERIOR-COMPLETE: whether the published building height says the highest datum a section reader managed to read is
 * NOT the ridge. A building H tall above the terrain has its ridge at about H − d (d the terrain depth below ±0.00,
 * printed or within ROOF_DATUM_TERRAIN_DEPTH_M) less the roof's build-up over the ridge datum. A top datum lower than
 * that by more than the build-up is an eave or a slab mark whose ridge label went unread — taking it for the ridge sinks
 * the roof to the eaves.
 *
 * The height alone does not refuse it: some pages measure to a chimney's top. The section must agree — its drawing has
 * to carry ink across part of the building's width (`riseAtShare`, `section-datums.ts`) at least half as high above the
 * datum as the height leaves — so a narrow chimney over a true ridge mark never refuses it. Returns the reason, or
 * undefined when the height and the drawing do not both say so.
 */
export function topDatumBelowPublishedHeight(input: {
  topDatum: number
  /** The drawing's rise above the top datum across part of the building's width (m), when the sheet gives a scale. */
  drawnRise: number | undefined
  publishedFacts: ReadonlyArray<{ key: string; value: number; unit: string }>
  printedTerrainY?: number
}): string | undefined {
  const heights = input.publishedFacts.filter((f) => f.key === 'building_height' && f.unit === 'm')
  if (heights.length !== 1 || input.drawnRise === undefined) return undefined
  const H = heights[0].value
  if (!(H >= 3 && H <= 20)) return undefined
  const depth = input.printedTerrainY !== undefined ? -input.printedTerrainY : ROOF_DATUM_TERRAIN_DEPTH_M.max
  const left = round6(H - depth - input.topDatum)
  if (!(left > CONVENTIONS.roofThickness + PRINTED_TERRAIN_TOLERANCE_M)) return undefined
  if (!(input.drawnRise >= left / 2)) return undefined
  const terrain = input.printedTerrainY !== undefined ? `the printed terrain ${input.printedTerrainY} m` : `a terrain at most ${ROOF_DATUM_TERRAIN_DEPTH_M.max} m below ±0.00`
  return `the published building height ${H} m over ${terrain} leaves ${left} m above the highest datum read (+${input.topDatum.toFixed(2)}), more than a roof build-up of ${CONVENTIONS.roofThickness} m, and the section draws ink ${input.drawnRise.toFixed(2)} m above that datum across part of the building's width: a roof stands above it, so it is not the ridge`
}

/** v3.54.4: how far above the published building height a level mark may stand and still be a height of the building. */
export const PUBLISHED_HEIGHT_OVER_TOLERANCE_M = 0.3

/**
 * v3.54.4 (a section whose level marks were each read ten metres too high: the stroke of the level marker before the
 * digits taken for a digit 1; the top one became a storey twice as tall as the building the page publishes).
 * `topDatumBelowPublishedHeight` refuses a top datum BELOW what the published height leaves; this
 * is the other side. The published building height is measured from the terrain, which lies at or below ±0,00, so no
 * floor, eave or ridge of the building stands higher above ±0,00 than that height. A level mark above it (by more than
 * a rounding of the page) is not a height of this building — a misread, a mark of a mast or of another drawing — and is
 * not used. Exactly one published height in metres is required; with none, nothing is refused.
 */
export function levelDatumsAbovePublishedHeight<T extends { id: string; value: number }>(levels: ReadonlyArray<T>, publishedFacts: ReadonlyArray<{ key: string; value: number; unit: string }>): { refused: T[]; heightM: number } | undefined {
  const heights = publishedFacts.filter((f) => f.key === 'building_height' && f.unit === 'm')
  if (heights.length !== 1) return undefined
  const H = heights[0].value
  if (!(H >= 3 && H <= 20)) return undefined
  const refused = levels.filter((e) => e.value > H + PUBLISHED_HEIGHT_OVER_TOLERANCE_M)
  return refused.length > 0 ? { refused, heightM: H } : undefined
}

/** E13: how far the published building height may differ from the ridge over a ground mark for that mark to be its base. */
export const PUBLISHED_HEIGHT_BASE_TOLERANCE_M = 0.05

/**
 * E13 (a development section printing a floor sunk under the stair and the ground outside, both below ±0,00): the
 * printed terrain. A section may print more than one mark a little below
 * ±0,00 — the ground outside and a floor sunk inside — and nothing in the value says which is the ground. Where the page
 * publishes the building height and the section prints the ridge, the ground is the mark that height is measured from:
 * the one whose distance to the highest mark is the published height. Otherwise (one mark, no published height, no
 * single mark meeting it) the most confident mark stands, as before.
 */
export function printedTerrainOf(levels: ReadonlyArray<{ value: number; confidence: number }>, publishedFacts: ReadonlyArray<{ key: string; value: number; unit: string }>): { value: number; why: string } | undefined {
  const grounds = levels.filter((e) => e.value < 0 && e.value > -1.5)
  if (grounds.length === 0) return undefined
  const fallback = [...grounds].sort((a, b) => b.confidence - a.confidence)[0]
  const distinct = [...new Set(grounds.map((g) => g.value))]
  const heights = publishedFacts.filter((f) => f.key === 'building_height' && f.unit === 'm')
  if (distinct.length < 2 || heights.length !== 1 || levels.length === 0) return { value: fallback.value, why: 'the most confident level mark printed below ±0,00' }
  const top = Math.max(...levels.map((e) => e.value))
  const H = heights[0].value
  const meeting = distinct.filter((g) => Math.abs(top - g - H) <= PUBLISHED_HEIGHT_BASE_TOLERANCE_M)
  if (meeting.length !== 1) return { value: fallback.value, why: `the most confident level mark printed below ±0,00 (${meeting.length === 0 ? 'none' : 'more than one'} of ${distinct.map((g) => g.toFixed(2)).join(', ')} is the base of the published ${H} m height under +${top.toFixed(2)})` }
  return { value: meeting[0], why: `the published building height ${H} m is +${top.toFixed(2)} over ${meeting[0].toFixed(2)}, of the marks ${distinct.map((g) => g.toFixed(2)).join(', ')} printed below ±0,00` }
}
