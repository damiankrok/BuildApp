/**
 * Stage B3 — chimney stacks read on an elevation, deterministically (OWNER: "lay the walls, fit the four sides as drawn,
 * put the windows and the rest on"). A plan's solid block on every storey found the stacks of some houses; a house whose
 * plans draw the flues as hatched walls had none (A2: one holdout house 0 of 3), while every elevation draws them plainly
 * above the roof.
 *
 * In each column of the side's run the top of what stands there is the first row from the top that is neither sky nor
 * foliage (`columnTops`). A stack is a run of columns whose top stands well above the columns just beside it on BOTH sides
 * (at least `STACK.minRiseM` higher) and is flat across (its cap), with the step at each side abrupt (a wall of the stack,
 * not the slope of a gable or a hip). Its box: its sides, its top, and where it meets the roof — the higher of the two
 * neighbouring tops. Width between `STACK.minWidthM` and `STACK.maxWidthM` (the executor's own bounds narrower).
 *
 * The statement goes through the correction executor's ADD_CHIMNEY (its binder, bounds, duplicate rule and source gate);
 * the size and place are traced from the picture, never measured. Nothing here knows a project.
 */
import type { Raster } from '@buildapp/source-cv'
import type { PixelBox } from './window-panes.js'

export const LOCAL_CHIMNEYS_VERSION = '1.0.0' as const

export const STACK = {
  /** A stack stands this much (m) above the roof beside it on both sides. */
  minRiseM: 0.35,
  /** … over a run this wide (m) — narrower is a vent or an antenna, wider a body or a dormer. */
  minWidthM: 0.25,
  maxWidthM: 2.0,
  /** Its cap is flat: its columns' tops lie within this (m). */
  capSpreadM: 0.2,
  /** The neighbouring roof is read this far (m) outside each side. */
  besideM: 0.3,
  /** The step at a side is abrupt: the top falls by most of the rise within this (m) along. */
  stepM: 0.12,
} as const

const px = (r: Raster, x: number, y: number): [number, number, number] => {
  const o = (Math.min(r.height - 1, Math.max(0, y)) * r.width + Math.min(r.width - 1, Math.max(0, x))) * 4
  return [r.data[o], r.data[o + 1], r.data[o + 2]]
}
/** Sky (blue), paper (white, on a drawing), a cloud (bright and grey, on a render) or foliage (green): not the house. */
const isBackground = (c: readonly number[], paper: boolean): boolean => (c[2] > c[0] + 25 && c[2] > 150) || (paper && c[0] > 240 && c[1] > 240 && c[2] > 240) || (Math.min(c[0], c[1], c[2]) > 185 && Math.max(c[0], c[1], c[2]) - Math.min(c[0], c[1], c[2]) < 35) || (c[1] - Math.max(c[0], c[2]) >= 8 && c[1] > 60)
const med = (v: number[]): number => { const s = [...v].sort((a, b) => a - b); return s.length ? s[Math.floor(s.length / 2)] : 0 }

/** The first row from `fromRow` down to `toRow` in each column that is neither sky nor foliage for 3 rows; toRow where none is. */
export function columnTops(r: Raster, x0: number, x1: number, fromRow: number, toRow: number): number[] {
  let white = 0
  let n = 0
  for (let x = 0; x < r.width; x += Math.max(1, Math.floor(r.width / 200))) { const c = px(r, x, 1); if (c[0] > 240 && c[1] > 240 && c[2] > 240) white++; n++ }
  const paper = n > 0 && white / n >= 0.6
  const out: number[] = []
  for (let x = x0; x <= x1; x++) {
    let top = toRow
    for (let y = Math.max(0, fromRow); y <= toRow - 3; y++) {
      if (!isBackground(px(r, x, y), paper) && !isBackground(px(r, x, y + 1), paper) && !isBackground(px(r, x, y + 2), paper)) { top = y; break }
    }
    out.push(top)
  }
  return out
}

export type StackCandidate = { box: PixelBox; widthM: number; riseM: number; why: string }

export function readStacks(input: { raster: Raster; x0: number; x1: number; ridgeRow: number; eavesRow: number; mpp: number; mppV?: number }): StackCandidate[] {
  const { raster: r, mpp } = input
  const vertical = input.mppV ?? mpp
  if (!(mpp > 0 && vertical > 0 && input.ridgeRow < input.eavesRow)) return []
  const x0 = Math.max(0, Math.round(Math.min(input.x0, input.x1)))
  const x1 = Math.min(r.width - 1, Math.round(Math.max(input.x0, input.x1)))
  const band = Math.max(4, input.eavesRow - input.ridgeRow)
  // stacks rise up to about the band's height over the ridge
  const fromRow = Math.max(0, Math.round(input.ridgeRow - band))
  const T = columnTops(r, x0, x1, fromRow, Math.round(input.eavesRow))
  // The roof may rise towards a cap. Require the full rise in the neighbourhood
  // but allow the last few columns of the slope to mask part of the step.
  const rise = 0.50 * STACK.minRiseM / vertical
  const beside = Math.max(2, Math.round(STACK.besideM / mpp))
  const stepPx = Math.max(2, Math.round(STACK.stepM / mpp))
  const out: StackCandidate[] = []
  // runs of columns standing above both neighbours: start where the top jumps up abruptly, end where it falls abruptly
  for (let i = beside; i < T.length - beside; i++) {
    // a left side: within stepPx the top rises by at least `rise`
    const left = T[i - 1] - T[i] >= rise || (T[i - stepPx] !== undefined && T[i - stepPx] - T[i] >= STACK.minRiseM / vertical)
    if (!left) continue
    let j = i
    const cap: number[] = []
    while (j < T.length && j - i < STACK.maxWidthM / mpp + stepPx && !(T[j + 1] - T[j] >= rise || T[j + stepPx] - T[j] >= rise)) { cap.push(T[j]); j++ }
    if (j >= T.length - 1) break
    // The early step test sees the far edge several pixels before it ends.
    // Follow the cap right up to the drop rather than shrinking its measured width.
    while (j + 1 < T.length && j - i < STACK.maxWidthM / mpp && Math.abs(T[j + 1] - T[i]) * vertical <= STACK.capSpreadM) cap.push(T[j++])
    const end = j
    cap.push(T[end])
    const capTop = med(cap)
    // the step down at the right side
    const right = T[Math.min(T.length - 1, end + stepPx)]
    const widthPx = end - i + 1
    const widthM = widthPx * mpp
    const spread = (Math.max(...cap) - Math.min(...cap)) * vertical
    const lBeside = med(T.slice(Math.max(0, i - beside - stepPx), i - stepPx + 1))
    const rBeside = med(T.slice(end + stepPx, Math.min(T.length, end + stepPx + beside)))
    // A pitched neighbour can climb right up to one side. Use the actual
    // discontinuity there, but still require a full exposed side on the other.
    const leftRoof = Math.max(lBeside, T[i - 1])
    const rightRoof = Math.max(rBeside, T[end + 1])
    const meet = Math.round(Math.min(leftRoof, rightRoof))
    const riseM = (meet - capTop) * vertical
    if (widthM >= STACK.minWidthM && widthM <= STACK.maxWidthM && spread <= STACK.capSpreadM + 0.25 * widthM && riseM >= STACK.minRiseM / 2 && (Math.max(lBeside, rBeside) - capTop) * vertical >= STACK.minRiseM && Math.max(right, T[end + 1]) - capTop >= rise) {
      // A mortar seam through a bright cap can split it in two. Join only
      // adjacent pieces at the same height, never across a clear patch of sky.
      const last = out[out.length - 1]
      const gap = last ? (x0 + i - last.box.x1 - 1) * mpp : Infinity
      if (last && gap <= 0.08 && (x0 + end - last.box.x0 + 1) * mpp <= STACK.maxWidthM && Math.abs(last.box.y0 - capTop) * vertical < 0.06) {
        last.box.x1 = x0 + end
        last.box.y1 = Math.min(last.box.y1, meet)
        last.widthM = Math.round((last.box.x1 - last.box.x0 + 1) * mpp * 100) / 100
        last.riseM = Math.round((last.box.y1 - last.box.y0) * vertical * 100) / 100
        last.why = `one continuous cap across a narrow seam, ${last.widthM} m wide by pixel proportion`
      } else out.push({ box: { x0: x0 + i, x1: x0 + end, y0: Math.round(capTop), y1: meet }, widthM: Math.round(widthM * 100) / 100, riseM: Math.round(riseM * 100) / 100, why: `columns ${x0 + i}..${x0 + end} (${widthM.toFixed(2)} m) stand ${riseM.toFixed(2)} m above the roof on both sides, flat across their top (row ${Math.round(capTop)}), with an abrupt side at each end: a stack` })
      i = end
    }
  }
  return out
}
