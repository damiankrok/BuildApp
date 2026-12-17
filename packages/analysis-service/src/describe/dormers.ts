/**
 * Stage L1 — a dormer read from the elevation of the side it faces, deterministically.
 *
 * On an elevation registered to a side whose roof SLOPE faces the viewer, the main roof is a band between the eaves row
 * and the ridge row (both the model's heights through the analyzer's registration of that picture). A dormer — a wall
 * dormer ("jaskółka") whose front continues the facade, or a dormer standing in the slope — interrupts that band: over its
 * run the lower part of the band is not roof but WALL coloured (its front), topped by its own small roof.
 *
 *   1. the roof colour is the median of the band's pixels, the wall colour the median of the wall just under the eaves
 *      row (both on this picture, over the side's run);
 *   2. a column is a FRONT column where, in the lower `DORMER.lowerBand` of the band, at least `DORMER.wallCover` of the
 *      pixels are neither roof coloured nor sky (its wall, its window, its trim) and at most `DORMER.roofMax` are roof
 *      coloured (stage L1 log: a wall colour sampled on the facade below is not the dormer's — a modern front mixes
 *      render, panels and timber);
 *   3. adjacent front columns are one candidate; it is kept only between `DORMER.minWidthM` and `DORMER.maxEaveShare`
 *      of the side's walled run (the executor's own bounds: narrower is a stack, wider is a wing or a storey), and not
 *      within `DORMER.endMarginM` of a side's end (a gable frame, a corner);
 *   4. its box: the run's two ends; its own eaves where the wall colour stops at the run's edges; its apex where it stops
 *      at the run's middle. FLUSH where the wall colour is continuous across the eaves row, SET_BACK otherwise; glazed
 *      where at least `DORMER.glassShare` of the front is glass.
 *
 * The statement goes through the correction executor's ADD_DORMER (the same binder, bounds and source gate as a
 * remote reader's), which may refuse it by name. Precision before reach: a picture whose band is shorter than
 * `DORMER.minBandPx`, a side without a facing slope, or a roof colour the wall's own colour cannot be told from states
 * nothing.
 */
import type { Raster } from '@buildapp/source-cv'
import type { PixelBox } from './window-panes.js'

export const LOCAL_DORMERS_VERSION = '1.2.0' as const

export const DORMER = {
  lowerBand: 0.5,
  /** B3: the lowest share of the band (the eaves' fascia, a gutter, a wall dormer's balcony) is not read for its front. */
  eavesSkip: 0.1,
  /** B3: a pixel darker than this share of the roof's luma and not roof coloured is shade (a cheek's shadow, an iron railing): neither roof nor wall. */
  shadeLuma: 0.55,
  /** B3: the facade's light wall colour: samples this much (luma) lighter than the roof, at least this share of the facade's. */
  lightOver: 40,
  lightMinShare: 0.2,
  /** B3: a column of a light front holds that colour over at least this share of the band; a run is a front where this share of its columns do. */
  lightCover: 0.3,
  lightRunShare: 0.35,
  /** B3: the widest window (m) a light front's columns are joined across. */
  windowGapM: 1.6,
  wallCover: 0.6,
  roofMax: 0.2,
  /** B3: … or at most this share of the side's median column (the slope), whichever is more. */
  roofMaxOfSlope: 0.5,
  minWidthM: 0.8,
  maxEaveShare: 0.6,
  endMarginM: 0.5,
  glassShare: 0.12,
  minBandPx: 18,
  /** RGB distance under which a pixel takes a reference colour. */
  colourDistance: 42,
  /** B3: the half-width (m) of the median taken over a column's neighbours (a frame or a mullion is narrower). */
  columnMedianM: 0.15,
  /** B3: a dormer's own roof edge holds the roof's colour over at least this many metres of rows. */
  roofRunM: 0.12,
  /** B3: a dormer front's column stays mostly not roof over at least this share of the rows left down to the eaves line. */
  frontRunShare: 0.3,
  /** The roof and wall colours must stand this far apart (RGB) for the band to be read at all. */
  minContrast: 60,
} as const

const px = (r: Raster, x: number, y: number): [number, number, number] => {
  const xi = Math.min(r.width - 1, Math.max(0, Math.round(x)))
  const yi = Math.min(r.height - 1, Math.max(0, Math.round(y)))
  const o = (yi * r.width + xi) * 4
  return [r.data[o], r.data[o + 1], r.data[o + 2]]
}
const dist = (a: readonly number[], b: readonly number[]): number => Math.hypot(a[0] - b[0], a[1] - b[1], a[2] - b[2])
/** Roof coloured at (x, y) on the median-filtered picture (`medianRaster`). */
const roofAt = (r: Raster, _raw: Raster, x: number, y: number, roof: readonly number[]): boolean => dist(px(r, x, y), roof) <= DORMER.colourDistance
const luma = (c: readonly number[]): number => 0.299 * c[0] + 0.587 * c[1] + 0.114 * c[2]
const med = (v: number[]): number => {
  const s = [...v].sort((a, b) => a - b)
  return s.length ? s[Math.floor(s.length / 2)] : 0
}
const medianColour = (cs: Array<[number, number, number]>): [number, number, number] => [med(cs.map((c) => c[0])), med(cs.map((c) => c[1])), med(cs.map((c) => c[2]))]
const blueSky = (c: readonly number[]): boolean => c[2] > c[0] + 25 && c[2] > 150
const paper = (c: readonly number[]): boolean => c[0] > 245 && c[1] > 245 && c[2] > 245
/**
 * Sky: clearly blue and bright (a render's sky), or near-white paper above a drawing's roof line. B3: near-white is the
 * sky only on a picture whose top is paper — on a render under a blue sky a white rendered wall (a dormer's front, its
 * gable trim) is near-white too, and was read as sky: the dormer's front then never covered the band.
 */
export function skyTestOf(r: Raster): (c: readonly number[]) => boolean {
  let white = 0
  let n = 0
  const rows = Math.max(1, Math.round(0.04 * r.height))
  const step = Math.max(1, Math.floor(r.width / 200))
  for (let y = 0; y < rows; y++) for (let x = 0; x < r.width; x += step) { if (paper(px(r, x, y))) white++; n++ }
  const onPaper = n > 0 && white / n >= 0.6
  return onPaper ? (c) => blueSky(c) || paper(c) : blueSky
}
const isGlass = (c: readonly number[], wall: readonly number[]): boolean => {
  const l = 0.299 * c[0] + 0.587 * c[1] + 0.114 * c[2]
  const lw = 0.299 * wall[0] + 0.587 * wall[1] + 0.114 * wall[2]
  return c[2] >= c[0] - 4 && l < lw - 25
}

export type DormerBandInput = {
  raster: Raster
  /** The side's walled run in the picture's columns (left, right as drawn). */
  x0: number
  x1: number
  eavesRow: number
  ridgeRow: number
  /** Metres per pixel along the side. */
  mpp: number
  /** Rows (top, bottom) where the facade's wall colour is sampled; absent: just under the eaves row. */
  wallRows?: [number, number]
}

export type DormerCandidate = { dormerType: 'GABLE' | 'EYEBROW'; box: PixelBox; front: 'FLUSH' | 'SET_BACK'; glazed: boolean; widthM: number; why: string }
export type DormerReading = { status: 'READ'; candidates: DormerCandidate[]; roof: [number, number, number]; wall: [number, number, number]; why: string } | { status: 'NOT_READ'; code: string; why: string }

/**
 * Stage B2: the picture's colour averaged over a small square, so a tiled roof reads as one surface. A tile's own
 * light and shadow stood more than `colourDistance` apart on most of the A2 holdout roofs (the band then took one colour
 * on 25–54 % of its pixels: NO_ROOF_BAND); averaged over about a tile, the roof is one colour and a dormer's front,
 * a window and the sky still are not.
 */
export function smoothedRaster(r: Raster, radius: number): Raster {
  if (radius < 1) return r
  const W = r.width
  const H = r.height
  const I = new Float64Array((W + 1) * (H + 1) * 3)
  for (let y = 0; y < H; y += 1) {
    const row = [0, 0, 0]
    for (let x = 0; x < W; x += 1) {
      const o = (y * W + x) * 4
      for (let c = 0; c < 3; c += 1) {
        row[c] += r.data[o + c]
        I[((y + 1) * (W + 1) + x + 1) * 3 + c] = I[(y * (W + 1) + x + 1) * 3 + c] + row[c]
      }
    }
  }
  const out = new Uint8ClampedArray(W * H * 4)
  for (let y = 0; y < H; y += 1) {
    const ya = Math.max(0, y - radius)
    const yb = Math.min(H, y + radius + 1)
    for (let x = 0; x < W; x += 1) {
      const xa = Math.max(0, x - radius)
      const xb = Math.min(W, x + radius + 1)
      const n = (yb - ya) * (xb - xa)
      const o = (y * W + x) * 4
      for (let c = 0; c < 3; c += 1) out[o + c] = (I[(yb * (W + 1) + xb) * 3 + c] - I[(ya * (W + 1) + xb) * 3 + c] - I[(yb * (W + 1) + xa) * 3 + c] + I[(ya * (W + 1) + xa) * 3 + c]) / n
      out[o + 3] = 255
    }
  }
  return { width: W, height: H, data: out }
}

/**
 * B3: the picture's per-channel median over a square of half-side `radius` (separable: the median of each row's run,
 * then of the column's), inside `box` only; the rest of the picture is copied. Like the average (B2) it reads a tiled
 * roof as one surface; unlike it, it never makes a third colour where two meet: an average over a white wall and a dark
 * window frame is grey — a grey roof's colour — at every window's edge, the median is the wall or the frame.
 */
export function medianRaster(r: Raster, radius: number, box: { x0: number; y0: number; x1: number; y1: number }): Raster {
  const W = r.width
  const H = r.height
  const out = new Uint8ClampedArray(r.data)
  if (radius < 1) return { width: W, height: H, data: out }
  const x0 = Math.max(0, Math.floor(box.x0))
  const x1 = Math.min(W - 1, Math.ceil(box.x1))
  const y0 = Math.max(0, Math.floor(box.y0))
  const y1 = Math.min(H - 1, Math.ceil(box.y1))
  if (x1 < x0 || y1 < y0) return { width: W, height: H, data: out }
  const buf = new Uint8Array(2 * radius + 1)
  const median = (k: number): number => {
    for (let i = 1; i < k; i++) { const v = buf[i]; let j = i - 1; while (j >= 0 && buf[j] > v) { buf[j + 1] = buf[j]; j-- } buf[j + 1] = v }
    return buf[k >> 1]
  }
  // rows first over a band wide enough for the columns' pass, then the columns
  const ya = Math.max(0, y0 - radius)
  const yb = Math.min(H - 1, y1 + radius)
  const bw = x1 - x0 + 1
  const rows = new Uint8Array((yb - ya + 1) * bw * 3)
  for (let y = ya; y <= yb; y++) for (let x = x0; x <= x1; x++) for (let c = 0; c < 3; c++) {
    let k = 0
    for (let d = -radius; d <= radius; d++) { const xx = x + d; if (xx >= 0 && xx < W) buf[k++] = r.data[(y * W + xx) * 4 + c] }
    rows[((y - ya) * bw + (x - x0)) * 3 + c] = median(k)
  }
  for (let y = y0; y <= y1; y++) for (let x = x0; x <= x1; x++) for (let c = 0; c < 3; c++) {
    let k = 0
    for (let d = -radius; d <= radius; d++) { const yy = y + d; if (yy >= ya && yy <= yb) buf[k++] = rows[((yy - ya) * bw + (x - x0)) * 3 + c] }
    out[(y * W + x) * 4 + c] = median(k)
  }
  return { width: W, height: H, data: out }
}

/** B2: the averaging square's half-side, as a share of the roof band's height (about a tile on a render). */
export const SMOOTH_SHARE = 1 / 40

/**
 * Stage B3 (OWNER: "proportions by pixels, by eye"): where the PICTURE draws the main roof's eaves line and ridge on this
 * side. The model's own rows (its eaves and ridge through the view's registration) can stand a metre off the drawn ones —
 * a body fitted by its ridge keeps the model's eaves wherever the plan and the section put them, and the band read for a
 * dormer's front then lies over the dormer's own gable (stage B2: every candidate refused). Here the roof's colour is
 * taken over the model's band, and each row of the side's run is scored by the share of its columns that are roof
 * coloured. The eaves line is the row across which that share falls most (roof above, wall, fascia or gutter below);
 * the ridge is the first row from the top along which the roof runs unbroken over `ROOF_ROWS.ridgeRunShare` of the side
 * (a chimney stack is narrower). Both rows are a reading of the picture's lines: the dormer read between them is placed on
 * the model's slope by its share of the drawn rise — a pixel proportion, never a height.
 */
export const ROOF_ROWS = {
  /** The rows over which the roof's share is averaged each side of a candidate line, as a share of the model's band (at least 3 px). */
  lineBandShare: 0.1,
  /** Across the eaves line the roof's share of the side's columns falls by at least this much … */
  minDrop: 0.15,
  /** … and the roof band's rows hold the roof's colour over more than this share of the side's columns. */
  minAbove: 0.35,
  /** A ridge: roof coloured without a break over this share of the side's run. */
  ridgeRunShare: 0.1,
  /** The search reaches this share of the model's band above its ridge row. */
  searchAboveShare: 0.6,
  /** The eaves line is searched down to this height above the ground (m): under it stands a storey's wall. */
  minEavesM: 1.8,
} as const

export type RoofRowsInput = {
  raster: Raster
  x0: number
  x1: number
  /** The model's rows (through the view's registration): where the roof's colour is sampled and the search is centred. */
  eavesRow: number
  ridgeRow: number
  /** The ground's row and metres per pixel (vertical), bounding the search for the eaves line. */
  groundRow: number
  mppV: number
}
export type RoofRowsReading = { status: 'READ'; eavesRow: number; ridgeRow: number; roof: [number, number, number]; drop: number; why: string } | { status: 'NOT_READ'; code: string; why: string }

export function readRoofRows(input: RoofRowsInput): RoofRowsReading {
  const raw = input.raster
  const isSky = skyTestOf(raw)
  const band0 = Math.max(4, input.eavesRow - input.ridgeRow)
  const yA0 = Math.max(0, Math.round(input.ridgeRow - ROOF_ROWS.searchAboveShare * band0))
  const yB0 = Math.min(raw.height - 2, Math.round(input.groundRow - ROOF_ROWS.minEavesM / input.mppV))
  const r = medianRaster(raw, Math.max(1, Math.round(band0 * SMOOTH_SHARE)), { x0: Math.min(input.x0, input.x1), x1: Math.max(input.x0, input.x1), y0: Math.min(yA0, input.ridgeRow), y1: Math.max(yB0, input.eavesRow) })
  const x0 = Math.max(0, Math.round(Math.min(input.x0, input.x1)))
  const x1 = Math.min(r.width - 1, Math.round(Math.max(input.x0, input.x1)))
  if (x1 - x0 < 20) return { status: 'NOT_READ', code: 'OUT_OF_PICTURE', why: 'the side\'s run is not in the picture' }
  const step = Math.max(1, Math.floor((x1 - x0) / 240))
  // the roof's colour over the model's band (sky left out)
  const samples: Array<[number, number, number]> = []
  const y0s = Math.max(0, Math.round(input.ridgeRow))
  const y1s = Math.min(r.height - 1, Math.round(input.eavesRow))
  for (let x = x0; x <= x1; x += step) for (let y = y0s; y <= y1s; y += Math.max(1, Math.floor(band0 / 30))) if (!isSky(px(raw, x, y))) samples.push(px(r, x, y))
  if (samples.length < 20) return { status: 'NOT_READ', code: 'NO_ROOF_BAND', why: 'the model\'s roof band holds too few pixels that are not sky' }
  const roof = medianColour(samples)
  let on = 0
  for (const c of samples) if (dist(c, roof) <= DORMER.colourDistance) on++
  if (on < 0.45 * samples.length) return { status: 'NOT_READ', code: 'NO_ROOF_BAND', why: `only ${Math.round((on / samples.length) * 100)} % of the model's roof band takes one colour (rgb ${roof.join(',')}): no roof colour to follow` }
  const yA = yA0
  const yB = yB0
  if (yB - yA < 10) return { status: 'NOT_READ', code: 'OUT_OF_PICTURE', why: 'no rows between the roof and the ground to search' }
  const cols = Math.floor((x1 - x0) / step) + 1
  const share: number[] = []
  const run: number[] = []
  for (let y = yA; y <= yB; y++) {
    let n = 0
    let best = 0
    let cur = 0
    let gap = 0
    for (let x = x0; x <= x1; x += step) {
      if (roofAt(r, raw, x, y, roof)) { n++; cur += 1 + gap; gap = 0 } else if (cur > 0 && gap < 2) gap++
      else { cur = 0; gap = 0 }
      best = Math.max(best, cur)
    }
    share.push(n / cols)
    run.push(best / cols)
  }
  const k = Math.max(3, Math.round(ROOF_ROWS.lineBandShare * band0))
  const mean = (a: number, b: number): number => { let s = 0; let n = 0; for (let i = Math.max(0, a); i <= Math.min(share.length - 1, b); i++) { s += share[i]; n++ } return n ? s / n : 0 }
  // the ridge: the first row from the top along which the roof runs unbroken over a share of the side (a stack is narrower)
  let ridge = -1
  for (let i = 0; i + 2 < share.length; i++) if (run[i] >= ROOF_ROWS.ridgeRunShare && run[i + 1] >= ROOF_ROWS.ridgeRunShare && run[i + 2] >= ROOF_ROWS.ridgeRunShare) { ridge = i; break }
  if (ridge < 0) return { status: 'NOT_READ', code: 'NO_RIDGE_LINE', why: `the roof colour (rgb ${roof.join(',')}) runs over ${ROOF_ROWS.ridgeRunShare * 100} % of the side on no row` }
  // the eaves line: the roof band runs down from the ridge while its rows are mostly roof — the row that ends the run of
  // rows whose roof share, less `ROOF_ROWS.minAbove`, adds up most. A shaded wall under a deep overhang (on a light grey
  // roof's render: the roof's very colour) or a lower roof further down adds less than the walls between them take away.
  let sum = 0
  let bestSum = 0
  let eaves = -1
  for (let i = ridge; i < share.length; i++) {
    sum += share[i] - ROOF_ROWS.minAbove
    if (sum > bestSum + 1e-9) { bestSum = sum; eaves = i }
  }
  const above = eaves >= 0 ? mean(eaves - k + 1, eaves) : 0
  const drop = eaves >= 0 ? above - mean(eaves + 1, eaves + k) : 0
  // what stands under the line is seen: the search reaches past it (a side all of one colour ends at the search's end)
  if (eaves < 0 || eaves + k >= share.length || drop < ROOF_ROWS.minDrop || eaves - ridge < DORMER.minBandPx) return { status: 'NOT_READ', code: 'NO_EAVES_LINE', why: `no row of the side's run where the roof colour (rgb ${roof.join(',')}) stops under the drawn ridge (row ${yA + ridge}): the band's last roof row ${eaves >= 0 ? yA + eaves : '—'}${eaves + k >= share.length ? ' (at the search\'s end: nothing seen under it)' : ''} falls by ${(drop * 100).toFixed(0)} % of the columns (at least ${ROOF_ROWS.minDrop * 100} % needed)` }
  const eavesRow = yA + eaves
  const ridgeRow = yA + ridge
  return { status: 'READ', eavesRow, ridgeRow, roof, drop: Math.round(drop * 100) / 100, why: `the picture draws the roof (rgb ${roof.join(',')}) down to row ${eavesRow}, where it stops on ${Math.round(drop * 100)} % of the side's columns (the eaves line; the model's eaves row ${Math.round(input.eavesRow)}), and its ridge at row ${ridgeRow} (the model's ${Math.round(input.ridgeRow)}): PIXEL_PROPORTION` }
}

// Compare a peaked and a rounded front on the same samples. Fit offset and
// scale separately, since the edge margin removes part of the arch. Demand
// a clear win on both halves before selecting the less common shape.
export function roundedCrown(rows: readonly number[]): boolean {
  if (rows.length < 15) return false
  const fits = (side: number[]) => {
    const score = (degree: number) => {
      const t = side.map((_, i) => (i / (side.length - 1)) ** degree)
      const avg = (xs: number[]) => xs.reduce((s, v) => s + v, 0) / xs.length
      const x = avg(t)
      const y = avg(side)
      const rise = avg(t.map((v, i) => (v - x) * (side[i] - y))) / avg(t.map((v) => (v - x) ** 2))
      const error = avg(t.map((v, i) => Math.abs(side[i] - y - rise * (v - x))))
      return { rise, error }
    }
    const arch = score(2)
    return arch.rise >= 8 && arch.error < 0.06 * arch.rise && arch.error < 0.55 * score(1).error
  }
  const mid = Math.floor(rows.length / 2)
  return fits(rows.slice(0, Math.ceil(rows.length / 2)).reverse()) && fits(rows.slice(mid))
}

export function readDormers(input: DormerBandInput): DormerReading {
  const { mpp } = input
  const eaves = Math.round(input.eavesRow)
  const ridge = Math.round(input.ridgeRow)
  const band = eaves - ridge
  // colours are compared on the averaged picture; sky (a hue, not a texture) is told on the picture itself — an average
  // of glass and a light wall would otherwise read as sky at every window's edge
  const raw = input.raster
  const isSky = skyTestOf(raw)
  const r = medianRaster(raw, Math.max(1, Math.round(band * SMOOTH_SHARE)), { x0: Math.min(input.x0, input.x1), x1: Math.max(input.x0, input.x1), y0: ridge, y1: Math.max(eaves + 3, input.wallRows ? input.wallRows[1] : eaves + Math.max(6, Math.round(0.25 * band))) })
  const x0 = Math.max(0, Math.round(Math.min(input.x0, input.x1)))
  const x1 = Math.min(r.width - 1, Math.round(Math.max(input.x0, input.x1)))
  if (band < DORMER.minBandPx) return { status: 'NOT_READ', code: 'BAND_TOO_SMALL', why: `the roof band is ${band} px high on this picture: too small to read a dormer in (at least ${DORMER.minBandPx})` }
  if (ridge < 0 || eaves >= r.height || x1 - x0 < 10) return { status: 'NOT_READ', code: 'OUT_OF_PICTURE', why: 'the roof band runs past the picture' }
  const roofSamples: Array<[number, number, number]> = []
  const wallSamples: Array<[number, number, number]> = []
  const step = Math.max(1, Math.floor((x1 - x0) / 120))
  for (let x = x0; x <= x1; x += step) {
    // B2: the roof's colour where dormers do not stand (they stand on the lower part of the slope, over the eaves), and
    // never the sky a hipped end leaves in the band's corners
    for (let y = ridge + Math.round(0.2 * band); y <= ridge + Math.round(0.55 * band); y += Math.max(1, Math.floor(band / 20))) {
      const c = px(r, x, y)
      if (!isSky(px(raw, x, y))) roofSamples.push(c)
    }
    const [w0, w1] = input.wallRows ? [Math.round(input.wallRows[0]), Math.round(input.wallRows[1])] : [eaves + 3, eaves + Math.max(6, Math.round(0.25 * band))]
    for (let y = w0; y <= w1; y += Math.max(1, Math.floor((w1 - w0) / 12))) wallSamples.push(px(r, x, y))
  }
  const roof = medianColour(roofSamples)
  const wall = medianColour(wallSamples)
  // the roof must be one colour on this picture (a band most of whose pixels take its median): else the band is not the roof
  let onRoof = 0
  for (const c of roofSamples) if (dist(c, roof) <= DORMER.colourDistance) onRoof++
  if (roofSamples.length === 0 || onRoof < 0.6 * roofSamples.length) return { status: 'NOT_READ', code: 'NO_ROOF_BAND', why: `only ${Math.round((onRoof / roofSamples.length) * 100)} % of the band between the model's eaves and ridge rows takes one colour (rgb ${roof.join(',')}): the roof is not where the registration puts it, or not one surface` }
  const lowTop = eaves - Math.max(3, Math.round(DORMER.lowerBand * band))
  // B3: the band's lowest rows hold the eaves' fascia and gutter and a wall dormer's balcony, not its front
  const lowBottom = Math.max(lowTop + 2, eaves - Math.max(2, Math.round(DORMER.eavesSkip * band)))
  const shadeUnder = DORMER.shadeLuma * luma(roof)
  const fs: number[] = []
  const ws: number[] = []
  for (let x = x0; x <= x1; x++) {
    let w = 0
    let f = 0
    let n = 0
    for (let y = lowTop; y <= lowBottom; y++) {
      if (roofAt(r, raw, x, y, roof)) f++
      else if (luma(px(r, x, y)) < shadeUnder) continue
      else if (!isSky(px(raw, x, y))) w++
      n++
    }
    fs.push(n > 0 ? f / n : 1)
    ws.push(n > 0 ? w / n : 0)
  }
  // B3: the facade's LIGHT wall colour (a render's white or cream), where the facade below the eaves has one clearly lighter
  // than the roof: a wall dormer's front is mostly that colour, whatever its window mirrors (a render's glass can take a
  // grey roof's very colour)
  const lights = wallSamples.filter((c) => luma(c) >= luma(roof) + DORMER.lightOver)
  const light = lights.length >= DORMER.lightMinShare * wallSamples.length ? medianColour(lights) : undefined
  const ls: number[] = []
  if (light) for (let x = x0; x <= x1; x++) {
    let l = 0
    let n = 0
    for (let y = lowTop; y <= lowBottom; y++) { if (dist(px(r, x, y), light) <= DORMER.colourDistance) l++; n++ }
    ls.push(n > 0 ? l / n : 0)
  }
  // B3: a column's shares are the median over its neighbours within `DORMER.columnMedianM`: a window's frame, a mullion or
  // a shaded glazing bar in the front is a few columns of roof-like grey, not a break between two dormers
  const half = Math.max(1, Math.round(DORMER.columnMedianM / mpp))
  const medOf = (v: number[], i: number): number => med(v.slice(Math.max(0, i - half), Math.min(v.length, i + half + 1)))
  // B3: "no roof" is relative to the roof itself on this picture: where the slope reads roof over most of the band, a
  // front holding a window that mirrors the roof's grey still reads half as much roof as the slope beside it
  const roofMax = Math.max(DORMER.roofMax, DORMER.roofMaxOfSlope * med(fs))
  const roofless = fs.map((_, i) => medOf(fs, i) <= roofMax)
  const wallLike = fs.map((_, i) => roofless[i] && medOf(ws, i) >= DORMER.wallCover)
  // B3: a front is a run with no roof over the lower band, from a wall column to a wall column, mostly wall: its window
  // may mirror the sky (a render's glass reads blue) and is still the front, never a break between two dormers
  const front: boolean[] = wallLike.map(() => false)
  for (let i = 0; i < roofless.length;) {
    if (!roofless[i]) { i++; continue }
    let j = i
    while (j + 1 < roofless.length && roofless[j + 1]) j++
    let a = i
    let b = j
    while (a <= b && !wallLike[a]) a++
    while (b >= a && !wallLike[b]) b--
    let walls = 0
    for (let q = a; q <= b; q++) if (wallLike[q]) walls++
    if (b >= a && walls >= 0.5 * (b - a + 1)) for (let q = a; q <= b; q++) front[q] = true
    i = j + 1
  }
  if (light) {
    // columns that hold the light wall over `DORMER.lightCover` of the band, joined across a window up to `DORMER.windowGapM`
    // wide; a run is a front where at least `DORMER.lightRunShare` of it is such columns
    const lit = ls.map((_, i) => medOf(ls, i) >= DORMER.lightCover)
    const gap = Math.round(DORMER.windowGapM / mpp)
    for (let i = 0; i < lit.length;) {
      if (!lit[i]) { i++; continue }
      let j = i
      let last = i
      let count = 0
      while (j < lit.length && j - last <= gap) { if (lit[j]) { last = j; count++ } j++ }
      if (count >= DORMER.lightRunShare * (last - i + 1)) for (let q = i; q <= last; q++) front[q] = true
      i = last + 1
    }
  }
  const sideM = (x1 - x0) * mpp
  const candidates: DormerCandidate[] = []
  const notes: string[] = []
  let s = -1
  for (let i = 0; i <= front.length; i++) {
    const on = i < front.length && front[i]
    if (on && s < 0) s = i
    if (!on && s >= 0) {
      const a = x0 + s
      const b = x0 + i - 1
      s = -1
      const widthM = (b - a + 1) * mpp
      if (widthM < DORMER.minWidthM) continue
      if (widthM > DORMER.maxEaveShare * sideM) { notes.push(`a wall-coloured run ${widthM.toFixed(2)} m wide is more than ${DORMER.maxEaveShare * 100} % of the side: a wing or a storey, not a dormer`); continue }
      if ((a - x0) * mpp < DORMER.endMarginM || (x1 - b) * mpp < DORMER.endMarginM) { notes.push(`a wall-coloured run at the side's end (${((a - x0) * mpp).toFixed(2)}..${((b - x0) * mpp).toFixed(2)} m): a gable frame or a corner, not a dormer`); continue }
      // its own eaves: where its front stops going up at the run's edges (the first roof-coloured pixel: its own roof);
      // its apex: the same at the run's middle (a window in its front is passed through, never the roof)
      // B3: its roof is where the roof colour holds over `DORMER.roofRunM` of rows (a tile course and its fascia), not a
      // shaded pixel of its front
      const runRows = Math.max(3, Math.round(DORMER.roofRunM / mpp))
      const upTo = (x: number): number => {
        let y = eaves - 2
        let k = 0
        // a front set back on the slope stands over roof: that roof is passed first
        while (y > ridge && roofAt(r, raw, x, y, roof)) y--
        while (y > ridge) {
          if (roofAt(r, raw, x, y, roof)) { k++; if (k >= runRows) return y + runRows } else k = 0
          y--
        }
        return y + 1 + k
      }
      const edgeIn = Math.max(1, Math.round(0.08 * (b - a)))
      // B3: the front's top in each column, read DOWN from the ridge: the first row under the roof from which the column
      // stays mostly not roof over a good part of what is left above the eaves — under the dormer's own roof. A window in
      // the front (a render's glass can take the roof's grey) lies lower and is never reached; a watermark's letter or a
      // stack over the roof is too short a run to count. Then the profile's middle third gives the apex, its outer
      // sixths the dormer's own eaves (each a median over its columns: a stray column moves neither).
      const topOf = (x: number): number => {
        for (let y = ridge + 3; y < eaves - 3; y++) {
          if (roofAt(r, raw, x, y, roof)) continue
          const L = Math.max(runRows, Math.round(DORMER.frontRunShare * (eaves - y)))
          let not = 0
          for (let q = y; q < y + L; q++) if (!roofAt(r, raw, x, q, roof) && !isSky(px(raw, x, q))) not++
          if (not >= 0.6 * L) return y
        }
        return upTo(x)
      }
      const profile: number[] = []
      for (let x = a + edgeIn; x <= b - edgeIn; x += Math.max(1, Math.floor((b - a) / 48))) profile.push(topOf(x))
      const third = Math.max(1, Math.floor(profile.length / 3))
      const sixth = Math.max(1, Math.floor(profile.length / 6))
      const mids = profile.slice(third, profile.length - third)
      const chunk = Math.max(1, Math.ceil(mids.length / 3))
      const apexY = Math.round(Math.min(...[0, 1, 2].map((q) => mids.slice(q * chunk, (q + 1) * chunk)).filter((c) => c.length > 0).map(med)))
      const eavesY = Math.round(Math.max(med(profile.slice(0, sixth)), med(profile.slice(profile.length - sixth))))
      if (eavesY - apexY < 3) { notes.push(`a wall-coloured run ${widthM.toFixed(2)} m wide with no gable of its own over it (apex row ${apexY}, eaves row ${eavesY}): a flat-topped interruption, not stated`); continue }
      // FLUSH: the wall colour runs on across the eaves row (the facade continues into the dormer's front)
      let across = 0
      let n = 0
      for (let x = a + edgeIn; x <= b - edgeIn; x++) {
        for (let y = eaves - 2; y <= eaves + 2; y++) { if (!roofAt(r, raw, x, y, roof) && !isSky(px(raw, x, y))) across++; n++ }
      }
      let glass = 0
      let gn = 0
      for (let x = a + edgeIn; x <= b - edgeIn; x++) for (let y = eavesY; y <= eaves - 2; y++) { if (isGlass(px(r, x, y), wall) || blueSky(px(raw, x, y))) glass++; gn++ }
      const flush = n > 0 && across / n >= 0.6
      const glazed = gn > 0 && glass / gn >= DORMER.glassShare
      const dormerType = roundedCrown(profile) ? 'EYEBROW' : 'GABLE'
      candidates.push({ dormerType, box: { x0: a, y0: apexY, x1: b, y1: eavesY }, front: flush ? 'FLUSH' : 'SET_BACK', glazed, widthM: Math.round(widthM * 100) / 100, why: `columns ${a}..${b} (${widthM.toFixed(2)} m) are neither roof nor sky over the lower ${Math.round(DORMER.lowerBand * 100)} % of the roof band, under a ${dormerType.toLowerCase()} of their own from row ${eavesY} to its apex at row ${apexY}; ${flush ? 'the wall colour runs on across the eaves row (front FLUSH)' : 'the eaves line runs on under it (front SET_BACK)'}; ${glazed ? `${Math.round((glass / gn) * 100)} % glass in its front` : 'no glass read in its front'}` })
    }
  }
  if (!candidates.length) {
    const glazed = glazedPeak(input)
    if (glazed) candidates.push(glazed)
  }
  return { status: 'READ', candidates, roof, wall, why: `roof rgb ${roof.join(',')}, wall rgb ${wall.join(',')}; ${candidates.length} dormer${candidates.length === 1 ? '' : 's'} read${notes.length ? `; not read: ${notes.join('; ')}` : ''}` }
}

/** A triangular glazed gable can reflect the sky across its entire face.
 * Look for a common dark sill and two sloping jambs above it, without
 * relying on a sample of plaster. A rectangular rooflight has no peak.
 */
export function glazedPeak({ raster, x0, x1, mpp, ridgeRow, eavesRow }: DormerBandInput): DormerCandidate | undefined {
  const start = Math.ceil(Math.min(x0, x1) + DORMER.endMarginM / mpp)
  const end = Math.floor(Math.max(x0, x1) - DORMER.endMarginM / mpp)
  const band = eavesRow - ridgeRow
  if (!(mpp > 0) || start < 0 || end >= raster.width || band < 40 || ridgeRow < 0 || eavesRow >= raster.height) return
  const sillTolerance = Math.max(2, Math.round(0.06 / mpp))
  type Column = { x: number; top: number; sill: number }
  const columns: Column[] = []
  for (let x = start; x <= end; x++) {
    let top = -1
    let glass = 0
    for (let y = Math.ceil(ridgeRow + band * 0.08); y < eavesRow; y++) {
      const c = px(raster, x, y)
      if (luma(c) < 90) {
        const height = y - top
        if (top >= 0 && height >= 0.18 / mpp && glass >= height * 0.7 && y > ridgeRow + band * 0.52) {
          columns.push({ x, top, sill: y })
        }
        top = y
        glass = 0
      } else if (c[2] - c[0] > 28 && c[2] > 165 && c[1] > c[0]) glass++
    }
  }
  if (columns.length < DORMER.minWidthM / mpp * 0.6) return
  const groups = new Map<number, Column[]>()
  for (const c of columns) {
    for (const k of [Math.floor(c.sill / sillTolerance), Math.floor(c.sill / sillTolerance) + 1]) {
      const row = groups.get(k) ?? []
      row.push(c)
      groups.set(k, row)
    }
  }
  for (const run of [...groups.values()].sort((a, b) => b.length - a.length)) {
    const a = run[0].x
    const b = run[run.length - 1].x
    const width = b - a
    if (width * mpp < DORMER.minWidthM || width > DORMER.maxEaveShare * Math.abs(x1 - x0) || run.length < 0.68 * width) continue
    const u = (x: number) => Math.abs(2 * (x - a) / width - 1)
    const apex = run.filter(c => u(c.x) < 0.22)
    const left = run.filter(c => c.x < a + width * 0.16)
    const right = run.filter(c => c.x > b - width * 0.16)
    if (Math.min(left.length, right.length, apex.length) < 0.06 * width) continue
    const height = (cs: Column[]) => med(cs.map(c => c.top))
    const rise = ((height(left) + height(right)) / 2 - height(apex)) / 0.7
    if (rise < 0.25 * width || rise > width || Math.abs(height(left) - height(right)) > 0.18 * rise) continue
    const peak = med(run.map(c => c.top - rise * u(c.x)))
    if (run.filter(c => Math.abs(c.top - peak - rise * u(c.x)) < Math.max(3, rise * 0.13)).length < 0.8 * run.length) continue
    const sill = med(run.map(c => c.sill))
    if (peak + rise > sill + sillTolerance || sill >= eavesRow - sillTolerance) continue
    return { dormerType: 'GABLE', front: 'SET_BACK', glazed: true, widthM: Math.round(width * mpp * 100) / 100,
      box: { x0: a, x1: b, y0: Math.round(peak), y1: sill },
      why: 'two matching diagonal frame edges around reflective glazing above a common sill, by pixel proportion' }
  }
}
