/**
 * H5 (stage report STAGE_H5, ADR-H5-1): a picture that is a SMALLER COPY of another picture already chosen is not sent
 * again. The publisher's page carries each elevation twice — a large drawing and a small thumbnail of the same drawing
 * (with a slightly different crop) — and the description and the checks were sent both: the thumbnail's readings were
 * registered to no side of the model and wasted (an H4 delivered run: 21 statements NOT_REGISTERED, all from the two small
 * copies), while the request paid for the pixels.
 *
 * The test is the drawing's own content, never its name or its position on the page: both pictures are reduced to the
 * same small grid of luminance cells (area-averaged, so the scale does not matter) and compared by normalised
 * correlation, over the few crop offsets a thumbnail's re-crop allows. Two different elevations of one house share a
 * roof band, a ground band and trees, so the bar is high: only a near-identical arrangement of light and dark is a copy.
 */
export type RgbaRaster = { width: number; height: number; data: Uint8ClampedArray }

/** Cells of the comparison grid along the longer side; the shorter side keeps the picture's own proportion. */
export const COPY_GRID_CELLS = 64
/** Normalised correlation at or above which the smaller picture is a copy of the larger. */
export const COPY_MIN_CORRELATION = 0.9
/** Largest difference of aspect ratio (as a share) a re-cropped copy may show. */
export const COPY_MAX_ASPECT_SHARE = 0.08
/** The share of the grid a re-crop may shift or trim on each side. */
export const COPY_MAX_SHIFT_SHARE = 0.06

/** The picture's luminance on a `w × h` grid of area-averaged cells, over the window `[x0, x1) × [y0, y1)` of shares. */
function grid(r: RgbaRaster, w: number, h: number, win: { x0: number; y0: number; x1: number; y1: number }): Float64Array {
  const out = new Float64Array(w * h)
  const px0 = win.x0 * r.width
  const py0 = win.y0 * r.height
  const sx = ((win.x1 - win.x0) * r.width) / w
  const sy = ((win.y1 - win.y0) * r.height) / h
  for (let gy = 0; gy < h; gy++) {
    const ya = Math.max(0, Math.floor(py0 + gy * sy))
    const yb = Math.min(r.height, Math.max(ya + 1, Math.floor(py0 + (gy + 1) * sy)))
    for (let gx = 0; gx < w; gx++) {
      const xa = Math.max(0, Math.floor(px0 + gx * sx))
      const xb = Math.min(r.width, Math.max(xa + 1, Math.floor(px0 + (gx + 1) * sx)))
      let sum = 0
      let n = 0
      for (let y = ya; y < yb; y += 1) {
        for (let x = xa; x < xb; x += 1) {
          const i = (y * r.width + x) * 4
          sum += 0.299 * r.data[i] + 0.587 * r.data[i + 1] + 0.114 * r.data[i + 2]
          n += 1
        }
      }
      out[gy * w + gx] = n > 0 ? sum / n : 0
    }
  }
  return out
}

function correlation(a: Float64Array, b: Float64Array): number {
  const n = a.length
  let ma = 0
  let mb = 0
  for (let i = 0; i < n; i++) {
    ma += a[i]
    mb += b[i]
  }
  ma /= n
  mb /= n
  let sab = 0
  let saa = 0
  let sbb = 0
  for (let i = 0; i < n; i++) {
    const da = a[i] - ma
    const db = b[i] - mb
    sab += da * db
    saa += da * da
    sbb += db * db
  }
  return saa > 0 && sbb > 0 ? sab / Math.sqrt(saa * sbb) : 0
}

/**
 * The best correlation of `small` against `large` over the re-crops a copy may carry (the larger picture's window
 * trimmed or shifted by up to COPY_MAX_SHIFT_SHARE on each side), or `undefined` where the two cannot be copies at all
 * (`small` is not smaller, or the proportions differ by more than COPY_MAX_ASPECT_SHARE).
 */
export function copyCorrelation(small: RgbaRaster, large: RgbaRaster): number | undefined {
  if (small.width * small.height >= large.width * large.height) return undefined
  const as = small.width / small.height
  const al = large.width / large.height
  if (Math.abs(as - al) / al > COPY_MAX_ASPECT_SHARE) return undefined
  const w = as >= 1 ? COPY_GRID_CELLS : Math.max(4, Math.round(COPY_GRID_CELLS * as))
  const h = as >= 1 ? Math.max(4, Math.round(COPY_GRID_CELLS / as)) : COPY_GRID_CELLS
  const g = grid(small, w, h, { x0: 0, y0: 0, x1: 1, y1: 1 })
  const steps = [0, COPY_MAX_SHIFT_SHARE / 2, COPY_MAX_SHIFT_SHARE]
  let best = -1
  for (const l of steps) for (const rt of steps) for (const t of steps) for (const b of steps) {
    best = Math.max(best, correlation(g, grid(large, w, h, { x0: l, y0: t, x1: 1 - rt, y1: 1 - b })))
  }
  return best
}

/** Whether `small` is a smaller copy of `large` (see the module note). */
export const isSmallerCopy = (small: RgbaRaster, large: RgbaRaster): boolean => (copyCorrelation(small, large) ?? -1) >= COPY_MIN_CORRELATION
