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

export const LOCAL_DORMERS_VERSION = '1.1.0' as const

export const DORMER = {
  lowerBand: 0.4,
  wallCover: 0.6,
  roofMax: 0.2,
  minWidthM: 0.8,
  maxEaveShare: 0.6,
  endMarginM: 0.5,
  glassShare: 0.12,
  minBandPx: 18,
  /** RGB distance under which a pixel takes a reference colour. */
  colourDistance: 42,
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
const med = (v: number[]): number => {
  const s = [...v].sort((a, b) => a - b)
  return s.length ? s[Math.floor(s.length / 2)] : 0
}
const medianColour = (cs: Array<[number, number, number]>): [number, number, number] => [med(cs.map((c) => c[0])), med(cs.map((c) => c[1])), med(cs.map((c) => c[2]))]
/** Sky: clearly blue and bright (a render's sky), or near-white paper above a drawing's roof line. */
const isSky = (c: readonly number[]): boolean => (c[2] > c[0] + 25 && c[2] > 150) || (c[0] > 245 && c[1] > 245 && c[2] > 245)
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

export type DormerCandidate = { box: PixelBox; front: 'FLUSH' | 'SET_BACK'; glazed: boolean; widthM: number; why: string }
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

/** B2: the averaging square's half-side, as a share of the roof band's height (about a tile on a render). */
export const SMOOTH_SHARE = 1 / 40

export function readDormers(input: DormerBandInput): DormerReading {
  const { mpp } = input
  const eaves = Math.round(input.eavesRow)
  const ridge = Math.round(input.ridgeRow)
  const band = eaves - ridge
  // colours are compared on the averaged picture; sky (a hue, not a texture) is told on the picture itself — an average
  // of glass and a light wall would otherwise read as sky at every window's edge
  const raw = input.raster
  const r = smoothedRaster(raw, Math.max(1, Math.round(band * SMOOTH_SHARE)))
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
  const front: boolean[] = []
  for (let x = x0; x <= x1; x++) {
    let w = 0
    let f = 0
    let n = 0
    for (let y = lowTop; y <= eaves - 2; y++) {
      const c = px(r, x, y)
      if (dist(c, roof) <= DORMER.colourDistance) f++
      else if (!isSky(px(raw, x, y))) w++
      n++
    }
    front.push(n > 0 && w / n >= DORMER.wallCover && f / n <= DORMER.roofMax)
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
      const upTo = (x: number): number => {
        let y = eaves - 2
        while (y > ridge) {
          if (dist(px(r, x, y), roof) <= DORMER.colourDistance) break
          y--
        }
        return y + 1
      }
      const edgeIn = Math.max(1, Math.round(0.08 * (b - a)))
      const eavesY = Math.max(upTo(a + edgeIn), upTo(b - edgeIn))
      const apexY = Math.min(upTo(Math.round((a + b) / 2)), upTo(Math.round((a + b) / 2) - 1), upTo(Math.round((a + b) / 2) + 1))
      if (eavesY - apexY < 3) { notes.push(`a wall-coloured run ${widthM.toFixed(2)} m wide with no gable of its own over it (apex row ${apexY}, eaves row ${eavesY}): a flat-topped interruption, not stated`); continue }
      // FLUSH: the wall colour runs on across the eaves row (the facade continues into the dormer's front)
      let across = 0
      let n = 0
      for (let x = a + edgeIn; x <= b - edgeIn; x++) {
        for (let y = eaves - 2; y <= eaves + 2; y++) { const c = px(r, x, y); if (dist(c, roof) > DORMER.colourDistance && !isSky(px(raw, x, y))) across++; n++ }
      }
      let glass = 0
      let gn = 0
      for (let x = a + edgeIn; x <= b - edgeIn; x++) for (let y = eavesY; y <= eaves - 2; y++) { if (isGlass(px(r, x, y), wall)) glass++; gn++ }
      const flush = n > 0 && across / n >= 0.6
      const glazed = gn > 0 && glass / gn >= DORMER.glassShare
      candidates.push({ box: { x0: a, y0: apexY, x1: b, y1: eavesY }, front: flush ? 'FLUSH' : 'SET_BACK', glazed, widthM: Math.round(widthM * 100) / 100, why: `columns ${a}..${b} (${widthM.toFixed(2)} m) are neither roof nor sky over the lower ${Math.round(DORMER.lowerBand * 100)} % of the roof band, under a gable of their own from row ${eavesY} to its apex at row ${apexY}; ${flush ? 'the wall colour runs on across the eaves row (front FLUSH)' : 'the eaves line runs on under it (front SET_BACK)'}; ${glazed ? `${Math.round((glass / gn) * 100)} % glass in its front` : 'no glass read in its front'}` })
    }
  }
  return { status: 'READ', candidates, roof, wall, why: `roof rgb ${roof.join(',')}, wall rgb ${wall.join(',')}; ${candidates.length} dormer${candidates.length === 1 ? '' : 's'} read${notes.length ? `; not read: ${notes.join('; ')}` : ''}` }
}
