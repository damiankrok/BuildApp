/**
 * Stage L1 — the pane division of one window or glazed door, read from the elevation picture that draws it.
 *
 * What a remote reader states as `mullions` (the vertical bars between panes, as fractions of the opening's width) and
 * a garage door's `sections` (its horizontal grooves), read here deterministically from the publisher's own pixels:
 *
 *   1. the opening's box in the picture comes from the analyzer's registration of that elevation (never a guess);
 *   2. the FRAME colour is the median of a thin ring just inside the box (the window's own frame, where the box is right);
 *   3. inside the box (its outer 12 % left out, so the frame's own legs are never read as a bar), a COLUMN is a bar where
 *      the frame colour covers at least `BAR.cover` of its height while the glass on both sides of the run is not frame
 *      coloured; adjacent bar columns are one bar, a bar wider than `BAR.maxWidthShare` of the opening is not a bar;
 *   4. the glass must be there: at least `BAR.minGlass` of the inner pixels are not frame coloured (a solid door leaf, a
 *      shutter or a box that missed the window reads nothing).
 *
 * Precision before reach: a box the registration does not trust, a picture too small for the opening (fewer than
 * `BAR.minWidthPx` pixels across) or an ambiguous column profile states nothing — the opening keeps what the model says.
 * Railings and balusters in front of a window cover only part of its height and are not bars; a watermark's diagonal
 * strokes never fill a column.
 */
import type { Raster } from '@buildapp/source-cv'

export const WINDOW_PANES_VERSION = '1.0.0' as const

export type PixelBox = { x0: number; y0: number; x1: number; y1: number }

export const BAR = {
  /** The share of the inner height a bar column's frame colour must cover. */
  cover: 0.86,
  /** Columns either side of a bar (beyond its run) must be frame coloured on less than this share. */
  sideMax: 0.55,
  /** A bar is at most this share of the opening's width (a wider light stripe is a pier or a reflection). */
  maxWidthShare: 0.09,
  /** The outer share of the width (each side) never read: the frame's own legs. */
  edgeShare: 0.12,
  /** The share of the inner pixels that must be glass (not frame coloured). */
  minGlass: 0.45,
  /** The opening must be at least this many pixels wide and high. */
  minWidthPx: 24,
  minHeightPx: 24,
  /** RGB distance under which a pixel is frame coloured. */
  frameDistance: 46,
  /** Two bars closer than this share of the width are one reading too many: nothing is stated. */
  minPaneShare: 0.21,
  /** A ridge column: within this RGB distance of the frame colour… */
  ridgeNear: 34,
  /** …with the columns either side farther from it by at least this… */
  ridgeStep: 18,
  /** …on at least this share of the rows. */
  ridgeCover: 0.62,
  /** At most this many vertical bars are stated (more is a grille, named, not stated). */
  maxBars: 2,
} as const

const px = (r: Raster, x: number, y: number): [number, number, number] => {
  const xi = Math.min(r.width - 1, Math.max(0, Math.round(x)))
  const yi = Math.min(r.height - 1, Math.max(0, Math.round(y)))
  const o = (yi * r.width + xi) * 4
  return [r.data[o], r.data[o + 1], r.data[o + 2]]
}
const dist = (a: readonly number[], b: readonly number[]): number => Math.hypot(a[0] - b[0], a[1] - b[1], a[2] - b[2])
const median = (v: number[]): number => {
  const s = [...v].sort((a, b) => a - b)
  return s.length === 0 ? 0 : s[Math.floor(s.length / 2)]
}
const r3 = (v: number): number => Math.round(v * 1000) / 1000

export type PaneReading =
  | { status: 'READ'; mullions: number[]; frame: [number, number, number]; glassShare: number; bars: Array<{ at: number; cover: number; widthPx: number }>; horizontalBars: number; why: string }
  | { status: 'NOT_READ'; code: string; why: string }

/**
 * The glass colour: the median of the box's middle (its inner 60 %). The frame colour: the median of the pixels of a
 * ring 1–8 % inside the box that are NOT glass coloured (the frame's own legs and head, wherever the box's edge lies
 * within them). Undetermined where too few ring pixels differ from the glass.
 */
function colours(r: Raster, b: PixelBox): { glass: [number, number, number]; frame?: [number, number, number] } {
  const w = b.x1 - b.x0
  const h = b.y1 - b.y0
  const G: Array<[number, number, number]> = []
  for (let y = b.y0 + 0.2 * h; y <= b.y1 - 0.2 * h; y += Math.max(1, h / 40)) for (let x = b.x0 + 0.2 * w; x <= b.x1 - 0.2 * w; x += Math.max(1, w / 40)) G.push(px(r, x, y))
  const glass: [number, number, number] = [median(G.map((c) => c[0])), median(G.map((c) => c[1])), median(G.map((c) => c[2]))]
  const ring: Array<[number, number, number]> = []
  for (const f of [0.01, 0.025, 0.04, 0.06, 0.08]) {
    for (let x = b.x0 + f * w; x <= b.x1 - f * w; x += Math.max(1, w / 60)) { ring.push(px(r, x, b.y0 + f * h)); ring.push(px(r, x, b.y1 - f * h)) }
    for (let y = b.y0 + f * h; y <= b.y1 - f * h; y += Math.max(1, h / 60)) { ring.push(px(r, b.x0 + f * w, y)); ring.push(px(r, b.x1 - f * w, y)) }
  }
  const off = ring.filter((c) => dist(c, glass) > BAR.frameDistance)
  if (off.length < 0.2 * ring.length) return { glass }
  return { glass, frame: [median(off.map((c) => c[0])), median(off.map((c) => c[1])), median(off.map((c) => c[2]))] }
}

/** The share of each column (or row) of the inner box that is frame coloured. */
function profile(r: Raster, b: PixelBox, frame: readonly number[], axis: 'COLUMNS' | 'ROWS'): { cover: number[]; glass: number } {
  const x0 = Math.round(b.x0)
  const x1 = Math.round(b.x1)
  const y0 = Math.round(b.y0 + 0.1 * (b.y1 - b.y0))
  const y1 = Math.round(b.y1 - 0.1 * (b.y1 - b.y0))
  const W = x1 - x0 + 1
  const H = y1 - y0 + 1
  const hit = new Uint8Array(W * H)
  let glass = 0
  for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) {
    const f = dist(px(r, x0 + x, y0 + y), frame) <= BAR.frameDistance
    hit[y * W + x] = f ? 1 : 0
    if (!f) glass++
  }
  const cover: number[] = []
  if (axis === 'COLUMNS') for (let x = 0; x < W; x++) { let n = 0; for (let y = 0; y < H; y++) n += hit[y * W + x]; cover.push(n / H) }
  else for (let y = 0; y < H; y++) { let n = 0; for (let x = 0; x < W; x++) n += hit[y * W + x]; cover.push(n / W) }
  return { cover, glass: glass / (W * H) }
}

/**
 * A bar as a RIDGE of frame colour: per row, the pixel is near the frame colour (within `BAR.ridgeNear`) and the pixels
 * `k` columns to either side are clearly farther from it (by `BAR.ridgeStep`) — a thin bar of the frame's colour against
 * glass that may itself be dark (reflections of trees). The column's cover is the share of rows where one of its three
 * columns is such a ridge.
 */
function ridgeProfile(r: Raster, b: PixelBox, frame: readonly number[]): number[] {
  const x0 = Math.round(b.x0)
  const x1 = Math.round(b.x1)
  const y0 = Math.round(b.y0 + 0.1 * (b.y1 - b.y0))
  const y1 = Math.round(b.y1 - 0.1 * (b.y1 - b.y0))
  const W = x1 - x0 + 1
  const H = y1 - y0 + 1
  const k = Math.max(2, Math.round(0.02 * W))
  const d = new Float32Array(W * H)
  for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) d[y * W + x] = dist(px(r, x0 + x, y0 + y), frame)
  const ridge = new Uint8Array(W * H)
  for (let y = 0; y < H; y++) for (let x = k; x < W - k; x++) {
    const c = d[y * W + x]
    if (c <= BAR.ridgeNear && d[y * W + x - k] > c + BAR.ridgeStep && d[y * W + x + k] > c + BAR.ridgeStep) ridge[y * W + x] = 1
  }
  const cover: number[] = []
  for (let x = 0; x < W; x++) {
    let n = 0
    for (let y = 0; y < H; y++) if (ridge[y * W + x] || (x > 0 && ridge[y * W + x - 1]) || (x < W - 1 && ridge[y * W + x + 1])) n++
    cover.push(n / H)
  }
  return cover
}

/**
 * The glass of the window inside a drawn box that may be wider or taller than the window (a reading's rectangle takes
 * in a strip of wall or cladding): the columns and rows where at least 40 % of the pixels are neither frame coloured nor
 * of the colour round the box (the wall). The bars are then read across the glass's own extent.
 */
function glassExtent(r: Raster, b: PixelBox, frame: readonly number[]): PixelBox | undefined {
  const w = b.x1 - b.x0
  const h = b.y1 - b.y0
  const out: Array<[number, number, number]> = []
  for (const f of [0.03, 0.06]) {
    for (let x = b.x0; x <= b.x1; x += Math.max(1, w / 50)) { out.push(px(r, x, b.y0 - f * h)); out.push(px(r, x, b.y1 + f * h)) }
    for (let y = b.y0; y <= b.y1; y += Math.max(1, h / 50)) { out.push(px(r, b.x0 - f * w, y)); out.push(px(r, b.x1 + f * w, y)) }
  }
  const wall: [number, number, number] = [median(out.map((c) => c[0])), median(out.map((c) => c[1])), median(out.map((c) => c[2]))]
  const x0 = Math.round(b.x0)
  const x1 = Math.round(b.x1)
  const y0 = Math.round(b.y0)
  const y1 = Math.round(b.y1)
  const isGlass = (x: number, y: number): boolean => { const c = px(r, x, y); return dist(c, frame) > BAR.frameDistance && dist(c, wall) > BAR.frameDistance }
  const colShare = (x: number): number => { let n = 0; let t = 0; for (let y = Math.round(y0 + 0.25 * h); y <= Math.round(y1 - 0.25 * h); y++) { t++; if (isGlass(x, y)) n++ } return t ? n / t : 0 }
  const rowShare = (y: number, a: number, c: number): number => { let n = 0; let t = 0; for (let x = a; x <= c; x++) { t++; if (isGlass(x, y)) n++ } return t ? n / t : 0 }
  let gx0 = -1
  let gx1 = -1
  for (let x = x0; x <= x1; x++) if (colShare(x) >= 0.4) { if (gx0 < 0) gx0 = x; gx1 = x }
  if (gx0 < 0 || gx1 - gx0 < 0.5 * w) return undefined
  let gy0 = -1
  let gy1 = -1
  for (let y = y0; y <= y1; y++) if (rowShare(y, gx0, gx1) >= 0.4) { if (gy0 < 0) gy0 = y; gy1 = y }
  if (gy0 < 0 || gy1 - gy0 < 0.5 * h) return undefined
  return { x0: gx0, y0: gy0, x1: gx1, y1: gy1 }
}

/** Runs of indices whose cover is at least `min`. */
function runs(cover: readonly number[], min: number, lo: number, hi: number): Array<[number, number]> {
  const out: Array<[number, number]> = []
  let s = -1
  for (let i = lo; i <= hi; i++) {
    const on = cover[i] >= min
    if (on && s < 0) s = i
    if ((!on || i === hi) && s >= 0) {
      out.push([s, on && i === hi ? i : i - 1])
      s = -1
    }
  }
  return out
}

/**
 * The vertical bars of a glazed opening drawn in `box` of `raster`. `box` is the opening's outline in the picture's
 * pixels (x right, y down).
 */
export function readPanes(raster: Raster, drawnBox: PixelBox): PaneReading {
  let box = drawnBox
  const w = box.x1 - box.x0
  const h = box.y1 - box.y0
  if (w < BAR.minWidthPx || h < BAR.minHeightPx) return { status: 'NOT_READ', code: 'TOO_SMALL', why: `the opening is drawn ${Math.round(w)} × ${Math.round(h)} px: too small to read its bars (at least ${BAR.minWidthPx} × ${BAR.minHeightPx})` }
  if (box.x0 < 0 || box.y0 < 0 || box.x1 >= raster.width || box.y1 >= raster.height) return { status: 'NOT_READ', code: 'OUT_OF_PICTURE', why: 'the opening runs past the picture' }
  const cs = colours(raster, box)
  if (!cs.frame) return { status: 'NOT_READ', code: 'NO_FRAME', why: `the window's frame cannot be told from its glass (rgb ${cs.glass.join(',')}) round the box: its bars are not read` }
  if (dist(cs.frame, cs.glass) < 1.5 * BAR.frameDistance) return { status: 'NOT_READ', code: 'LOW_CONTRAST', why: `frame (rgb ${cs.frame.join(',')}) and glass (rgb ${cs.glass.join(',')}) are too alike to read a bar` }
  const frame = cs.frame
  // the bars are read across the glass's own extent (the frame's legs, and a strip of wall a drawn box took in, left out)
  const glassBox = glassExtent(raster, box, frame)
  if (!glassBox) return { status: 'NOT_READ', code: 'NO_GLASS_EXTENT', why: 'no glass spans at least half of the drawn box: the box is off the window, or the window is not glazed there' }
  box = glassBox
  const col = profile(raster, box, frame, 'COLUMNS')
  if (col.glass < BAR.minGlass) return { status: 'NOT_READ', code: 'NO_GLASS', why: `only ${Math.round(col.glass * 100)} % of the inside differs from its frame colour: a solid leaf, a shutter, or a box off the window` }
  const W = col.cover.length
  const lo = Math.ceil(BAR.edgeShare * W)
  const hi = Math.floor((1 - BAR.edgeShare) * W) - 1
  const bars: Array<{ at: number; cover: number; widthPx: number }> = []
  for (const [a, b] of runs(col.cover, BAR.cover, lo, hi)) {
    const widthPx = b - a + 1
    if (widthPx > Math.max(2, BAR.maxWidthShare * W)) return { status: 'NOT_READ', code: 'WIDE_STRIPE', why: `a frame-coloured stripe ${widthPx} px wide at ${r3((a + b) / 2 / W)} of the width is wider than a bar: a pier, a reflection or two openings in one box — nothing stated` }
    const left = col.cover.slice(Math.max(0, a - 1 - widthPx), Math.max(0, a - 1))
    const right = col.cover.slice(b + 2, Math.min(W, b + 2 + widthPx))
    const side = Math.max(left.length ? Math.min(...left) : 0, right.length ? Math.min(...right) : 0)
    if (side >= BAR.sideMax) continue
    const at = r3((a + b + 1) / 2 / W)
    bars.push({ at, cover: r3(Math.max(...col.cover.slice(a, b + 1))), widthPx })
  }
  if (bars.length > BAR.maxBars) return { status: 'NOT_READ', code: 'GRILLE', why: `${bars.length} vertical bars: a glazing grille, not a division into sashes — nothing stated` }
  // the ridge channel: a bar of the frame's colour against dark glass, where the plain colour cover cannot tell it from the glass
  const ridge = ridgeProfile(raster, box, frame)
  for (const [a, b] of runs(ridge, BAR.ridgeCover, lo, hi)) {
    const widthPx = b - a + 1
    if (widthPx > Math.max(4, BAR.maxWidthShare * W)) continue
    const at = r3((a + b + 1) / 2 / W)
    if (bars.some((q) => Math.abs(q.at - at) < 0.04)) continue
    bars.push({ at, cover: r3(Math.max(...ridge.slice(a, b + 1))), widthPx })
  }
  bars.sort((p, q) => p.at - q.at)
  for (let i = bars.length - 1; i > 0; i--) if (bars[i].at - bars[i - 1].at < 0.06) { bars[i - 1] = { at: r3((bars[i].at + bars[i - 1].at) / 2), cover: Math.max(bars[i].cover, bars[i - 1].cover), widthPx: bars[i].widthPx + bars[i - 1].widthPx }; bars.splice(i, 1) }
  if (bars.length > BAR.maxBars) return { status: 'NOT_READ', code: 'GRILLE', why: `${bars.length} vertical bars: a glazing grille, not a division into sashes — nothing stated` }
  const at = bars.map((b) => b.at)
  for (let i = 0; i <= at.length; i++) {
    const a = i === 0 ? 0 : at[i - 1]
    const b = i === at.length ? 1 : at[i]
    if (b - a < BAR.minPaneShare) return { status: 'NOT_READ', code: 'NARROW_PANE', why: `a pane ${r3(b - a)} of the width wide (bars at ${at.join(', ')}): narrower than ${BAR.minPaneShare} — a reading too many, nothing stated` }
  }
  // the horizontal bars are counted (a grille, a fanlight), never stated as panes
  const row = profile(raster, box, frame, 'ROWS')
  const H = row.cover.length
  const hRuns = runs(row.cover, BAR.cover, Math.ceil(0.06 * H), Math.floor(0.94 * H) - 1).filter(([a, b]) => b - a + 1 <= Math.max(2, 0.09 * H))
  return { status: 'READ', mullions: at, frame, glassShare: r3(col.glass), bars, horizontalBars: hRuns.length, why: at.length === 0 ? `no bar across the glass (frame rgb ${frame.join(',')}, ${Math.round(col.glass * 100)} % glass): one pane` : `${at.length} bar${at.length === 1 ? '' : 's'} across the whole height at ${at.join(', ')} of the width (frame rgb ${frame.join(',')}, ${Math.round(col.glass * 100)} % glass)` }
}

export type SectionReading = { status: 'READ'; sections: number; grooves: number[]; why: string } | { status: 'NOT_READ'; code: string; why: string }

/**
 * A sectional garage door's sections: horizontal grooves drawn across at least 80 % of its width, evenly spaced. Two to
 * seven grooves with a spread of spacings under 22 % state `sections` = grooves + 1; anything else states nothing.
 */
export function readSections(raster: Raster, box: PixelBox): SectionReading {
  const w = box.x1 - box.x0
  const h = box.y1 - box.y0
  if (w < BAR.minWidthPx || h < BAR.minHeightPx) return { status: 'NOT_READ', code: 'TOO_SMALL', why: `the door is drawn ${Math.round(w)} × ${Math.round(h)} px: too small to count its grooves` }
  if (box.x0 < 0 || box.y0 < 0 || box.x1 >= raster.width || box.y1 >= raster.height) return { status: 'NOT_READ', code: 'OUT_OF_PICTURE', why: 'the door runs past the picture' }
  const x0 = Math.round(box.x0 + 0.1 * w)
  const x1 = Math.round(box.x1 - 0.1 * w)
  const y0 = Math.round(box.y0 + 0.04 * h)
  const y1 = Math.round(box.y1 - 0.04 * h)
  const luma = (c: readonly number[]): number => 0.299 * c[0] + 0.587 * c[1] + 0.114 * c[2]
  const rowLuma: number[] = []
  const rowDark: number[] = []
  const lum: number[][] = []
  for (let y = y0; y <= y1; y++) {
    const line: number[] = []
    for (let x = x0; x <= x1; x++) line.push(luma(px(raster, x, y)))
    lum.push(line)
    rowLuma.push(line.reduce((a, b) => a + b, 0) / line.length)
  }
  // a groove row: darker than the rows 3 px above and below at least 80 % of its columns by 10 levels
  for (let i = 0; i < lum.length; i++) {
    const up = lum[Math.max(0, i - 3)]
    const dn = lum[Math.min(lum.length - 1, i + 3)]
    let n = 0
    for (let x = 0; x < lum[i].length; x++) if (lum[i][x] < Math.min(up[x], dn[x]) - 10) n++
    rowDark.push(n / lum[i].length)
  }
  const grooveRuns = runs(rowDark, 0.8, 0, rowDark.length - 1)
  const grooves = grooveRuns.map(([a, b]) => r3((y0 + (a + b) / 2 - box.y0) / h))
  if (grooves.length < 2 || grooves.length > 7) return { status: 'NOT_READ', code: 'NO_GROOVES', why: `${grooves.length} horizontal groove${grooves.length === 1 ? '' : 's'} across the door: not a sectional door's division — nothing stated` }
  const gaps = grooves.slice(1).map((g, i) => g - grooves[i])
  const mean = gaps.reduce((a, b) => a + b, 0) / gaps.length
  const spread = Math.max(...gaps.map((g) => Math.abs(g - mean))) / mean
  if (spread > 0.22) return { status: 'NOT_READ', code: 'UNEVEN', why: `grooves at ${grooves.join(', ')} of the height are not evenly spaced (spread ${Math.round(spread * 100)} %) — nothing stated` }
  void rowLuma
  // the sections are the door's height over the grooves' spacing (a groove lost in a dark band or a reflection does not
  // change the spacing the others keep); where that is not close to a whole number, nothing is stated
  const bySpacing = 1 / mean
  const sections = Math.round(bySpacing)
  if (Math.abs(bySpacing - sections) > 0.18 || sections < grooves.length + 1 || sections > 8) return { status: 'NOT_READ', code: 'UNEVEN', why: `grooves at ${grooves.join(', ')} of the height: a spacing of ${r3(mean)} does not divide the door into whole sections — nothing stated` }
  return { status: 'READ', sections, grooves, why: `${grooves.length} evenly spaced grooves across the door at ${grooves.join(', ')} of its height, ${r3(mean)} apart: ${sections} sections${sections > grooves.length + 1 ? ` (${sections - grooves.length - 1} groove${sections - grooves.length - 1 === 1 ? '' : 's'} not drawn distinctly, at the same spacing)` : ''}` }
}
