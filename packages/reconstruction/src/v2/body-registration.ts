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
  /** On the eaves side of a pitched main roof: the eaves' lip, a line the picture draws between the wall and the slope. */
  eavesLine?: { from: number; to: number; y: number }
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
  let eavesLine: FacadeOutline['eavesLine']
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
      eavesLine = { from: f0 - oh, to: f1 + oh, y: lip }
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
  return { side, axis, spans, from, to, topY, groundY, ...(eavesLine ? { eavesLine } : {}) }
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
/** The band (m) read above and below a predicted line: what stands under the line and whether it ends there. */
export const EDGE_BAND_M = 0.25
/** Two bands this far apart in mean colour (RGB distance) meet at a drawn line. */
export const EDGE_CONTRAST = 35
/** Building under a predicted line: at most this share of the band below it is background. */
export const SOLID_MAX_BACKGROUND = 0.25
/** Past the outline's ends, over this share of its width, the roof must not run on: a miss there costs this much. */
/** The wall band read above the ground (m): over a plinth and the shrubs before it, under the eaves of a low body. */
export const WALL_BAND_M: readonly [number, number] = [1.0, 2.2]
/** A wall band is building at most this share background. */
export const WALL_MAX_BACKGROUND = 0.3
/** The lines' share of the score; the walls under and beside the outline take the rest. */
export const LINES_WEIGHT = 0.6
/** Beside the outline, over this share of its width each side, wall-like columns cost this much of the score. */
export const OUTSIDE_REACH_SHARE = 0.2
export const OUTSIDE_WEIGHT = 0.5
/** With a registration along the facade already in hand: the scale within this share of it, the slide within this share of the width. */
export const PRIOR_SCALE_SLACK = 0.1
export const PRIOR_SLIDE_SHARE = 0.08

/** Column-wise running sums of a picture (background share and colour), for band means in constant time. */
export type ColumnSums = { width: number; height: number; bg: Float32Array; r: Float32Array; g: Float32Array; b: Float32Array }

export function columnSums(raster: Raster, background: Mask): ColumnSums {
  const W = raster.width
  const H = raster.height
  const n = (H + 1) * W
  const bg = new Float32Array(n)
  const r = new Float32Array(n)
  const g = new Float32Array(n)
  const b = new Float32Array(n)
  for (let x = 0; x < W; x += 1) {
    const base = x * (H + 1)
    for (let y = 0; y < H; y += 1) {
      const i = y * W + x
      const o = i * 4
      bg[base + y + 1] = bg[base + y] + background.data[i]
      r[base + y + 1] = r[base + y] + raster.data[o]
      g[base + y + 1] = g[base + y] + raster.data[o + 1]
      b[base + y + 1] = b[base + y] + raster.data[o + 2]
    }
  }
  return { width: W, height: H, bg, r, g, b }
}

type Band = { bg: number; c: [number, number, number] }
function band(s: ColumnSums, x: number, y0: number, y1: number): Band | undefined {
  const xi = Math.round(x)
  const a = Math.max(0, Math.round(Math.min(y0, y1)))
  const z = Math.min(s.height, Math.round(Math.max(y0, y1)))
  if (xi < 0 || xi >= s.width || z - a < 1) return undefined
  const base = xi * (s.height + 1)
  const n = z - a
  return { bg: (s.bg[base + z] - s.bg[base + a]) / n, c: [(s.r[base + z] - s.r[base + a]) / n, (s.g[base + z] - s.g[base + a]) / n, (s.b[base + z] - s.b[base + a]) / n] }
}
const dist3 = (p: readonly number[], q: readonly number[]): number => Math.hypot(p[0] - q[0], p[1] - q[1], p[2] - q[2])

/** A top line: building under it, and over it at least this share of background (sky, or crowns read in part). */
export const TOP_OVER_BACKGROUND = 0.35
/** An eaves line between a wall and a slope: the two bands differ by at least this much in mean colour (RGB). */
export const EAVES_CONTRAST = 50
/** Crowns over a roof are this much greener (g − max(r, b), mean) than the roof under them. */
export const TOP_GREENER = 6

/**
 * Does the picture draw the outline's top here: building under the row and, over it, background in good part (a roof
 * before crowns the background model read only partly still has them over it, never more roof).
 */
function topAt(s: ColumnSums, x: number, row: number, k: number): boolean {
  const below = band(s, x, row + 1, row + 1 + k)
  const above = band(s, x, row - 1 - k, row - 1)
  if (!below || !above || below.bg > SOLID_MAX_BACKGROUND) return false
  if (above.bg >= TOP_OVER_BACKGROUND) return true
  // crowns the background model missed: a different colour, and greener than what stands under the line
  const green = (c: readonly number[]): number => c[1] - Math.max(c[0], c[2])
  return dist3(above.c, below.c) >= EDGE_CONTRAST && green(above.c) >= green(below.c) + TOP_GREENER
}

/** Does the picture draw a line between two materials here (the eaves' lip between a wall and a slope)? */
function materialLineAt(s: ColumnSums, x: number, row: number, k: number): boolean {
  const below = band(s, x, row + 1, row + 1 + k)
  const above = band(s, x, row - 1 - k, row - 1)
  return !!below && !!above && below.bg <= SOLID_MAX_BACKGROUND && above.bg <= SOLID_MAX_BACKGROUND && dist3(above.c, below.c) >= EAVES_CONTRAST
}

/** The picture's lines, column by column: for every pixel, how far (px) up or down the nearest top line and the nearest line between two materials are. */
export type EdgeFields = { width: number; height: number; top: Uint16Array; material: Uint16Array; k: number }

const FAR = 65535

/** Each column's top lines (`topAt`) and material lines (`materialLineAt`) at a band of `k` px, as distance fields along the column. */
export function edgeFields(s: ColumnSums, k = Math.max(3, Math.round(0.012 * s.height))): EdgeFields {
  const W = s.width
  const H = s.height
  const top = new Uint16Array(W * H).fill(FAR)
  const material = new Uint16Array(W * H).fill(FAR)
  for (let x = 0; x < W; x += 1) {
    for (const [field, test] of [[top, topAt], [material, materialLineAt]] as const) {
      let last = -FAR
      for (let y = 0; y < H; y += 1) {
        if (test(s, x, y, k)) last = y
        field[y * W + x] = Math.min(FAR, y - last)
      }
      last = 2 * FAR
      for (let y = H - 1; y >= 0; y -= 1) {
        if (field[y * W + x] === 0) last = y
        field[y * W + x] = Math.min(field[y * W + x], Math.min(FAR, last - y))
      }
    }
  }
  return { width: W, height: H, top, material, k }
}

/** A predicted line this far (m) from the drawn one scores nothing; nearer, it scores in proportion. */
export const LINE_REACH_M = 0.6

/**
 * The scale and the slide along the view at which the picture draws the outline best. Per sampled column the outline
 * predicts its top line, and on the eaves side of a pitched roof its eaves line (the lip under the slope): each is a
 * hit where the picture draws a line there (`lineAt`) or where the column's top (`heights`) stands within tolerance.
 * Past the outline's two ends the roof's colour must stop. The ground row is the silhouette's bottom; the scale is one
 * for both axes, so the height of the top line fixes it and the lines decide between near scales.
 */
export function fitOutline(heights: Int32Array, outline: FacadeOutline, side: FacadeSide, sums?: ColumnSums, groundRow?: number, fields?: EdgeFields, prior?: { mpp: number; leftPx: number }): OutlineFit | undefined {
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
  // the outline's top sampled once (along from the outline's left end as drawn), and its eaves line where it has one
  const tops: Array<{ y: number; fitted: boolean; eaves?: number } | undefined> = []
  for (let k = 0; k < samples; k += 1) {
    const u = (k + 0.5) / samples
    const along = alongSign === 1 ? outline.from + u * span : outline.to - u * span
    const t = outlineTopAt(outline, along)
    const e = outline.eavesLine && along >= outline.eavesLine.from && along <= outline.eavesLine.to && t && t.y > outline.eavesLine.y + 0.4 ? outline.eavesLine.y : undefined
    tops.push(t ? { ...t, ...(e !== undefined ? { eaves: e } : {}) } : undefined)
  }
  const fittedN = tops.filter((t) => t?.fitted).length
  if (fittedN < samples * 0.3) return undefined
  const lineN = fittedN + tops.filter((t) => t?.fitted && t.eaves !== undefined).length
  const g0 = groundRow
  const evaluate = (mpp: number, leftPx: number): { score: number; inl: number; extra: number; med: number } => {
    const widthPx = span / mpp
    const k = fields?.k ?? Math.max(3, Math.round(EDGE_BAND_M / mpp))
    let inl = 0
    const res: number[] = []
    const reach = LINE_REACH_M / mpp
    const near = (field: Uint16Array, x: number, row: number): number => {
      const yi = Math.round(row)
      if (!fields || yi < 0 || yi >= fields.height) return 0
      return Math.max(0, 1 - field[yi * fields.width + x] / reach)
    }
    for (let i = 0; i < samples; i += 1) {
      const t = tops[i]
      if (!t || !t.fitted) continue
      const x = Math.round(leftPx + ((i + 0.5) / samples) * widthPx)
      if (x < 0 || x >= W) continue
      const r = heights[x] * mpp - (t.y - outline.groundY)
      res.push(Math.abs(r))
      // with the picture's lines at hand the drawn line decides (softly, by its distance); the column's first top (trees
      // over a roof) only without them
      if (fields && g0 !== undefined) {
        inl += near(fields.top, x, g0 - (t.y - outline.groundY) / mpp)
        if (t.eaves !== undefined) inl += near(fields.material, x, g0 - (t.eaves - outline.groundY) / mpp)
      } else if (Math.abs(r) <= tol) inl += 1
    }
    // the walls: the band a little above the ground is building (not background, not foliage) under the outline, and
    // not beside it — a body fitted too small leaves walls outside, one fitted too large stands on trees or sky
    let walls = 0
    let wallN = 0
    let extra = 0
    let outside = 0
    if (sums && g0 !== undefined) {
      const y0 = g0 - WALL_BAND_M[1] / mpp
      const y1 = g0 - WALL_BAND_M[0] / mpp
      const isWall = (x: number): boolean | undefined => {
        const bd = band(sums, x, y0, y1)
        if (!bd) return undefined
        return bd.bg <= WALL_MAX_BACKGROUND && bd.c[1] - Math.max(bd.c[0], bd.c[2]) < TOP_GREENER
      }
      for (let i = 0; i < samples; i += 1) {
        const t = tops[i]
        if (!t || t.y - outline.groundY < WALL_BAND_M[1] + 0.3) continue
        const x = Math.round(leftPx + ((i + 0.5) / samples) * widthPx)
        const w = isWall(x)
        if (w === undefined) continue
        wallN += 1
        if (w) walls += 1
      }
      const stepPx = widthPx / samples
      for (const dir of [-1, 1]) {
        for (let d = stepPx; d <= OUTSIDE_REACH_SHARE * widthPx; d += stepPx) {
          const x = Math.round(dir < 0 ? leftPx - d : leftPx + widthPx + d)
          const w = isWall(x)
          if (w === undefined) continue
          outside += 1
          if (w) extra += 1
        }
      }
    }
    const extraShare = outside > 0 ? extra / outside : 0
    res.sort((a, b) => a - b)
    const med = res.length > 0 ? res[Math.floor(res.length / 2)] : Number.POSITIVE_INFINITY
    const lines = inl / lineN
    const wallShare = wallN > 0 ? walls / wallN : lines
    const score = sums ? LINES_WEIGHT * lines + (1 - LINES_WEIGHT) * wallShare - OUTSIDE_WEIGHT * extraShare : lines
    return { score, inl, extra: extraShare, med }
  }
  let best: { mpp: number; leftPx: number; score: number; inl: number; extra: number; med: number } | undefined
  // a registration the view already has along the facade (its walls' ends, its silhouette's width) bounds the search
  const [lo, hi] = prior ? [prior.mpp * (1 - PRIOR_SCALE_SLACK), prior.mpp * (1 + PRIOR_SCALE_SLACK)] : [mppMin, mppMax]
  for (let i = 0; i < FIT_SCALE_STEPS; i += 1) {
    const mpp = lo * Math.pow(hi / lo, i / (FIT_SCALE_STEPS - 1))
    // the outline's height must stand within the picture's columns at this scale
    if (height / mpp > tallest * 1.6 || height / mpp < tallest * 0.4) continue
    const widthPx = span / mpp
    const [from, to] = prior ? [prior.leftPx - PRIOR_SLIDE_SHARE * widthPx, prior.leftPx + PRIOR_SLIDE_SHARE * widthPx] : [-0.1 * widthPx, W + 0.1 * widthPx - widthPx]
    for (let leftPx = from; leftPx <= to; leftPx += 2) {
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
    inlierShare: round6(best.inl / lineN),
    extraShare: round6(best.extra),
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
