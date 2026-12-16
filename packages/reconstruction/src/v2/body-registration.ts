/**
 * Stage B2 (OWNER, 15.12: "the analyzer can take the plan from above, lay out the walls, fit the four sides of the house
 * as drawn on the elevations … the proportions can be taken from the drawings by pixels, by eye"): an elevation
 * registered on the body the plans and the section already built.
 *
 * The ridge-datum registration (`registerElevationV2`) needs the silhouette's own box to be the house: its width one of
 * two spans, its top the ridge. A render set before trees, with a pergola or a terrace beside the house, a garage
 * band or a roof seen against crowns, gives a box that is none of these, and the view is refused — on the holdout
 * houses two of four views were never read. Here the view is turned to the body instead: the body is laid out in the
 * view's own plane (walls of every mass, the main roof's profile from its ridge, pitch and ends), and the picture is
 * scaled and slid along until the top of what stands on its ground line follows that profile best, column by column.
 * Chimneys, trees the background model missed and roofs the model does not know yet are outliers, not the fit; the
 * columns over a body whose roof is not known yet are left out of the fit altogether.
 *
 * A side elevation the publisher calls only "boczna" is fitted to both side walls (the view mirrored); the wall whose
 * profile it follows clearly better is taken, and where the two fit alike both are named and the source order stands.
 *
 * What this gives is a PIXEL-PROPORTION registration: one scale for both axes, the ground on the silhouette's bottom row
 * at the terrain datum, and positions and heights on the view as good as the fit (its median residual is on record).
 * It is never a printed measurement: whatever is read through it is SOURCE_TRACED at best, and its readings never
 * overrule the plan or the section.
 *
 * Pure: numbers and pixels in, a registration (or a refusal with the reason) out. Nothing here knows a project.
 */
import { round6 } from '@buildapp/source-common'
import type { Mask, Raster } from '@buildapp/source-cv'
import type { RoofEnd } from './plane-roof.js'

export const BODY_REGISTRATION_VERSION = '1.0.0' as const

export type FacadeSide = 'FRONT' | 'REAR' | 'LEFT' | 'RIGHT'

/** One stretch of the predicted outline along the facade: its top in world metres at an along coordinate. */
export type OutlineSpan = {
  from: number
  to: number
  top: (along: number) => number
  /** false: the top here is not known (a body whose roof is not read yet) — counted as building, not fitted. */
  fitted: boolean
  what: string
}

export type FacadeOutline = {
  side: FacadeSide
  /** The world axis the facade runs along. */
  axis: 'X' | 'Z'
  spans: OutlineSpan[]
  /** The outline's ends along the facade (walls and eaves). */
  from: number
  to: number
  /** The outline's highest point and the ground it stands on (world y). */
  topY: number
  groundY: number
}

export type OutlineMass = { x0: number; x1: number; z0: number; z1: number; wallTopY: number; id: string; roofKnown: boolean }
export type OutlineRoof = {
  ridgeAxis: 'X' | 'Z'
  ridgeAt: number
  ridgeY: number
  eaveY: number
  pitchDeg: number
  footprint: { x0: number; x1: number; z0: number; z1: number }
  overhangM: number
  ends: { min: RoofEnd; max: RoofEnd }
}

const axisOf = (side: FacadeSide): 'X' | 'Z' => (side === 'FRONT' || side === 'REAR' ? 'X' : 'Z')

/**
 * The body's outline seen square-on from `side`: each mass to its walls' head, the main roof as its profile — a gable
 * or hip end (a triangle from the eaves to the ridge) where the ridge runs away from the viewer, the ridge level over
 * its run with a hip's slope at a hipped end where it runs across the view. The eaves projection widens the roof.
 */
export function facadeOutline(side: FacadeSide, masses: readonly OutlineMass[], roof: OutlineRoof | undefined, groundY: number): FacadeOutline | undefined {
  const axis = axisOf(side)
  const spans: OutlineSpan[] = []
  for (const m of masses) {
    const [a0, a1] = axis === 'X' ? [m.x0, m.x1] : [m.z0, m.z1]
    if (!(a1 - a0 > 0.2)) continue
    spans.push({ from: a0, to: a1, top: () => m.wallTopY, fitted: m.roofKnown, what: m.id })
  }
  if (roof) {
    const tan = Math.tan((roof.pitchDeg * Math.PI) / 180)
    const oh = Math.max(0, roof.overhangM)
    const [f0, f1] = axis === 'X' ? [roof.footprint.x0, roof.footprint.x1] : [roof.footprint.z0, roof.footprint.z1]
    const lip = roof.eaveY - oh * tan
    if (roof.ridgeAxis !== axis) {
      // the ridge runs away from the viewer: a gable or a hip end, its apex over the ridge line
      spans.push({ from: f0 - oh, to: f1 + oh, top: (a) => Math.max(lip, Math.min(roof.ridgeY, roof.ridgeY - Math.abs(a - roof.ridgeAt) * tan)), fitted: true, what: 'the main roof (end on)' })
    } else {
      spans.push({
        from: f0 - oh,
        to: f1 + oh,
        top: (a) => {
          let y = roof.ridgeY
          if (roof.ends.min === 'HIP') y = Math.min(y, roof.eaveY + (a - f0) * tan)
          if (roof.ends.max === 'HIP') y = Math.min(y, roof.eaveY + (f1 - a) * tan)
          return Math.max(lip, y)
        },
        fitted: true,
        what: 'the main roof (eaves side)',
      })
    }
  }
  if (spans.length === 0) return undefined
  const from = Math.min(...spans.map((s) => s.from))
  const to = Math.max(...spans.map((s) => s.to))
  let topY = groundY
  for (let k = 0; k <= 200; k += 1) {
    const a = from + ((to - from) * k) / 200
    for (const s of spans) if (a >= s.from && a <= s.to) topY = Math.max(topY, s.top(a))
  }
  return { side, axis, spans, from, to, topY, groundY }
}

/** The outline's top at `along`: the highest span there; `fitted` false where only an unknown roof stands highest. */
export function outlineTopAt(o: FacadeOutline, along: number): { y: number; fitted: boolean } | undefined {
  let best: { y: number; fitted: boolean } | undefined
  for (const s of o.spans) {
    if (along < s.from || along > s.to) continue
    const y = s.top(along)
    if (!best || y > best.y + 1e-9) best = { y, fitted: s.fitted }
    else if (Math.abs(y - best.y) <= 1e-9 && s.fitted) best = { y, fitted: true }
  }
  return best
}

/**
 * The top of what stands on the ground in every column, as a height in px above `groundRow` (0 where nothing does):
 * the first pixel down from `ceilingRow` that is not background and stays solid for `solidPx` rows.
 */
export function columnHeights(background: Mask, groundRow: number, ceilingRow: number, solidPx: number): Int32Array {
  const W = background.width
  const out = new Int32Array(W)
  const g = Math.min(background.height - 1, Math.round(groundRow))
  const c = Math.max(0, Math.round(ceilingRow))
  for (let x = 0; x < W; x += 1) {
    for (let y = c; y < g; y += 1) {
      if (background.data[y * W + x] === 1) continue
      let n = 1
      while (n < solidPx && y + n < g && background.data[(y + n) * W + x] === 0) n += 1
      if (n < solidPx && y + n < g) {
        y += n
        continue
      }
      out[x] = g - y
      break
    }
  }
  return out
}

export type OutlineFit = {
  side: FacadeSide
  alongSign: 1 | -1
  mpp: number
  /** The pixel column of the outline's left end as the view is drawn, and the along coordinate there. */
  leftPx: number
  alongAtLeft: number
  /** Share of the fitted columns within tolerance, less a share for building standing where the body has none. */
  score: number
  inlierShare: number
  extraShare: number
  medianResidualM: number
  columns: number
  toleranceM: number
}

/** The along direction of a view seen from outside (as `registerElevationV2`): FRONT west→east, REAR east→west, LEFT rear→front, RIGHT front→rear. */
export const alongSignOf = (side: FacadeSide): 1 | -1 => (side === 'FRONT' || side === 'RIGHT' ? 1 : -1)

/** Search bounds: the scale from a fifth to the whole picture's width over the outline, in this many log steps. */
export const FIT_SCALE_STEPS = 72
/** A column of building this far (m) above the ground where the body has none is a pergola, a tree or a wrong fit. */
export const EXTRA_MIN_M = 1.2
/** Columns of extra building cost this share of a fitted one. */
export const EXTRA_WEIGHT = 0.35

/**
 * The scale and the slide along the view at which the picture's column heights follow the outline best. Columns are
 * sampled over the outline's own run; the tolerance is a share of the outline's height (pixels by eye, not a datum).
 */
export function fitOutline(heights: Int32Array, outline: FacadeOutline, side: FacadeSide): OutlineFit | undefined {
  const W = heights.length
  const alongSign = alongSignOf(side)
  const span = outline.to - outline.from
  const height = outline.topY - outline.groundY
  if (!(span > 1) || !(height > 1)) return undefined
  const tol = Math.max(0.2, 0.05 * height)
  let tallest = 0
  for (let x = 0; x < W; x += 1) tallest = Math.max(tallest, heights[x])
  if (tallest < 20) return undefined
  const mppMin = span / W
  const mppMax = span / (0.2 * W)
  const samples = 160
  // the outline's top sampled once (along from the outline's left end as drawn)
  const tops: Array<{ y: number; fitted: boolean } | undefined> = []
  for (let k = 0; k < samples; k += 1) {
    const u = (k + 0.5) / samples
    const along = alongSign === 1 ? outline.from + u * span : outline.to - u * span
    tops.push(outlineTopAt(outline, along))
  }
  const fittedN = tops.filter((t) => t?.fitted).length
  if (fittedN < samples * 0.3) return undefined
  const evaluate = (mpp: number, leftPx: number): { score: number; inl: number; extra: number; med: number } => {
    const widthPx = span / mpp
    let inl = 0
    const res: number[] = []
    for (let k = 0; k < samples; k += 1) {
      const t = tops[k]
      if (!t || !t.fitted) continue
      const x = Math.round(leftPx + ((k + 0.5) / samples) * widthPx)
      if (x < 0 || x >= W) continue
      const r = heights[x] * mpp - (t.y - outline.groundY)
      res.push(Math.abs(r))
      if (Math.abs(r) <= tol) inl += 1
    }
    // building beyond the outline's ends, within the outline's own width on either side
    let extra = 0
    let outside = 0
    const stepPx = Math.max(1, widthPx / samples)
    for (let x = leftPx - widthPx * 0.5; x < leftPx + widthPx * 1.5; x += stepPx) {
      if (x >= leftPx && x <= leftPx + widthPx) continue
      const xi = Math.round(x)
      if (xi < 0 || xi >= W) continue
      outside += 1
      if (heights[xi] * mpp >= EXTRA_MIN_M) extra += 1
    }
    res.sort((a, b) => a - b)
    const med = res.length > 0 ? res[Math.floor(res.length / 2)] : Number.POSITIVE_INFINITY
    // columns off the picture count as misses: a fit may not slide the body out of view to dodge them
    const score = inl / fittedN - (EXTRA_WEIGHT * extra) / Math.max(1, fittedN)
    void outside
    return { score, inl, extra, med }
  }
  let best: { mpp: number; leftPx: number; score: number; inl: number; extra: number; med: number } | undefined
  for (let i = 0; i < FIT_SCALE_STEPS; i += 1) {
    const mpp = mppMin * Math.pow(mppMax / mppMin, i / (FIT_SCALE_STEPS - 1))
    // the outline's height must stand within the picture's columns at this scale
    if (height / mpp > tallest * 1.6 || height / mpp < tallest * 0.5) continue
    const widthPx = span / mpp
    for (let leftPx = -0.1 * widthPx; leftPx + widthPx <= W + 0.1 * widthPx; leftPx += 2) {
      const e = evaluate(mpp, leftPx)
      if (!best || e.score > best.score + 1e-9) best = { mpp, leftPx, ...e }
    }
  }
  if (!best) return undefined
  // refine: a finer scale and a one-pixel slide around the best
  const coarse = best
  for (let f = -6; f <= 6; f += 1) {
    const mpp = coarse.mpp * (1 + f * 0.004)
    for (let d = -4; d <= 4; d += 1) {
      const e = evaluate(mpp, coarse.leftPx + d)
      if (e.score > best.score + 1e-9) best = { mpp, leftPx: coarse.leftPx + d, ...e }
    }
  }
  return {
    side,
    alongSign,
    mpp: round6(best.mpp),
    leftPx: round6(best.leftPx),
    alongAtLeft: round6(alongSign === 1 ? outline.from : outline.to),
    score: round6(best.score),
    inlierShare: round6(best.inl / fittedN),
    extraShare: round6(best.extra / fittedN),
    medianResidualM: round6(best.med),
    columns: fittedN,
    toleranceM: round6(tol),
  }
}

/** A fit is taken at this score or more (share of the fitted columns on the outline, less the extra building). */
export const FIT_MIN_SCORE = 0.6
/** Two side assignments fitting within this score of each other are both named; the source order stands. */
export const SIDE_MARGIN = 0.08

export type SideChoice<T> = { chosen: T; alternative?: T; ambiguous: boolean; why: string }

/**
 * Which of two unlabelled side views is which wall: both assignments (first view LEFT, second RIGHT, and swapped) are
 * scored by the sum of their fits; a clear margin decides, a narrow one is named and leaves the source order.
 */
export function chooseSideAssignment<T extends { score: number }>(asGiven: T[], swapped: T[]): SideChoice<T[]> {
  const a = asGiven.reduce((s, f) => s + f.score, 0) / Math.max(1, asGiven.length)
  const b = swapped.reduce((s, f) => s + f.score, 0) / Math.max(1, swapped.length)
  if (Math.abs(a - b) < SIDE_MARGIN) return { chosen: asGiven, alternative: swapped, ambiguous: true, why: `the two side assignments fit the body's outline alike (${a.toFixed(2)} as given, ${b.toFixed(2)} swapped): both are named, the source order stands (TRACE_UNCERTAIN)` }
  return a > b
    ? { chosen: asGiven, alternative: swapped, ambiguous: false, why: `the views fit the body's outline better as given (${a.toFixed(2)} against ${b.toFixed(2)} swapped)` }
    : { chosen: swapped, alternative: asGiven, ambiguous: false, why: `the views fit the body's outline better swapped (${b.toFixed(2)} against ${a.toFixed(2)} as given)` }
}
