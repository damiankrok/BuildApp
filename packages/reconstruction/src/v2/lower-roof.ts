/** A lower wing often stands against the house, not the sky. Search for a
 * continuous dark fascia above a lighter wall. Compare the very same columns
 * under a horizontal, two mono-pitch and a peaked hypothesis. The result is a
 * display estimate, never a measured pitch or a reading from the catalogue. */
import { round6 } from '@buildapp/source-common'
import type { Raster } from '@buildapp/source-cv'
import type { PlanBox } from './attached-roof-form.js'
import type { ElevationFrameV2 } from './frame.js'
import type { PlaneRoofLayout } from './plane-roof.js'
import { rgbAt } from './scan.js'

type Section = { kind: 'SHED' | 'GABLE' | 'LEVEL'; pitch: number; lowAtMin: boolean; score: number; rise: number }
type Input = { view: ElevationFrameV2; raster: Raster }

/** Search in physical coordinates, so mirrored registrations vote the same way. */
export function fasciaSection({ view, raster }: Input, lo: number, hi: number, head: number): Section | undefined {
  const span = hi - lo
  if (span < 1.8 || span > 14) return
  const n = 48
  const step = 0.05
  const min = head - 1.2
  const rows = Math.ceil(5.2 / step)
  const columns = Array.from({ length: n }, (_, i) => {
    const x = Math.round(view.pxOf(lo + span * (i + 0.5) / n))
    const profile = new Uint8Array(rows)
    if (x < 0 || x >= raster.width) return profile
    const luma = (j: number) => {
      const y = Math.round(view.pyOf(min + j * step))
      if (y < 0 || y >= raster.height) return NaN
      const [r, g, b] = rgbAt(raster, x, y)
      if (g > Math.max(r, b) + 10 || b > r + 35) return NaN
      return (r + 2 * g + b) / 4
    }
    const values = Array.from({ length: rows }, (_, j) => luma(j))
    for (let j = 4; j < rows - 4; j++) {
      const upper = (values[j + 1] + values[j + 2] + values[j + 3]) / 3
      const lower = (values[j - 1] + values[j - 2] + values[j - 3]) / 3
      if (lower > 125 && upper < 160 && lower - upper >= 35) profile[j] = 1
    }
    return profile
  })
  let best: Section | undefined
  let levelScore = 0
  for (const kind of ['LEVEL', 'SHED', 'GABLE'] as const) {
    for (let pitch = kind === 'LEVEL' ? 0 : 9; pitch <= (kind === 'LEVEL' ? 0 : 55); pitch++) {
      const rise = span * Math.tan(pitch * Math.PI / 180) * (kind === 'GABLE' ? 0.5 : 1)
      if (rise > 3.8) break
      for (const lowAtMin of kind === 'SHED' ? [true, false] : [true]) {
        const offsets = columns.map((_, i) => {
          const t = (i + 0.5) / n
          return Math.round(rise / step * (kind === 'GABLE' ? 2 * Math.min(t, 1 - t) : lowAtMin ? t : 1 - t))
        })
        for (let base = 5; base <= 34; base++) {
          let count = 0
          let first = 0
          let last = 0
          for (let i = 0; i < n; i++) {
            const j = base + offsets[i]
            if (columns[i][j] || columns[i][j - 1] || columns[i][j + 1]) {
              count++
              if (i < n / 3) first++
              if (i >= 2 * n / 3) last++
            }
          }
          if (first < 5 || last < 5) continue
          const score = count / n
          if (kind === 'LEVEL') levelScore = Math.max(levelScore, score)
          if (score > (best?.score ?? 0)) best = { kind, pitch, lowAtMin, score, rise }
        }
      }
    }
  }
  if (!best || best.score < 0.56 || (best.kind !== 'LEVEL' && (best.score < levelScore + 0.13 || best.rise < 0.45))) return
  return best
}

/**
 * A hipped end has two diagonal creases above a horizontal eave. Look for
 * both on the same scan lines, over a continuous roof-coloured triangle.
 * Sampling across each line suppresses horizontal tile courses. Require a
 * dark roof field inside the triangle so a light gable stays a gable.
 */
export function hipEnd({ view, raster }: Input, a: number, b: number, head: number) {
  const x = view.pxOf((a + b) / 2)
  const span = Math.abs(view.pxOf(b) - view.pxOf(a))
  if (span < 80 || b - a < 2.5) return
  const pixels = span / (b - a)
  const yUnit = Math.abs(view.pyOf(head + 1) - view.pyOf(head))
  const value = (x: number, y: number) => {
    if (x < 0 || y < 0 || x >= raster.width || y >= raster.height) return NaN
    const [r, g, b] = rgbAt(raster, Math.floor(x), Math.floor(y))
    return g > Math.max(r, b) + 10 || b > r + 40 ? NaN : (r + 2 * g + b) / 4
  }
  // Strongest sustained transition from roof to wall around the wall head.
  let edge = 0
  let best = 0
  const dy = Math.max(2, Math.round(0.13 * yUnit))
  for (let y = Math.floor(view.pyOf(head + 0.6)); y < view.pyOf(head - 1); y++) {
    let count = 0
    for (let i = -18; i <= 18; i++) {
      const col = x + span * i / 40
      const top = value(col, y - dy)
      if (top < 170 && value(col, y + dy) > top + 32) count++
    }
    if (count > best) { best = count; edge = y }
  }
  if (best < 19) return
  let found: { pitch: number; score: number } | undefined
  const delta = Math.max(3, Math.round(0.085 * pixels))
  for (let shift = -2; shift <= 2; shift++) {
    const centre = x + shift * pixels * 0.13
    for (let pitch = 17; pitch <= 52; pitch++) {
      const slope = Math.tan(pitch * Math.PI / 180) * yUnit / pixels
      for (let lip = 0; lip <= 1; lip += 0.1) {
        const half = span / 2 + lip * pixels
        let left = 0
        let right = 0
        let interior = 0
        for (let i = 3; i <= 25; i++) {
          const offset = half * (1 - i / 28)
          const y = edge - slope * half * i / 28
          const crease = (u: number) => {
            const l = value(u - delta, y)
            const r = value(u + delta, y)
            return Math.max(l, r) - value(u, y) >= 28 || Math.abs(l - r) >= 48
          }
          if (crease(centre - offset)) left++
          if (crease(centre + offset)) right++
          if (value(centre - offset / 2, y) < 185 && value(centre + offset / 2, y) < 185) interior++
        }
        const score = Math.min(left, right) / 23
        if (interior >= 17 && score >= 0.65 && score > (found?.score ?? 0)) found = { pitch, score }
      }
    }
  }
  return found
}

export function lowerProfile(views: readonly Input[], body: PlanBox, host: PlanBox, wallTop: number, secondPitch?: number) {
  const x = Math.abs(body.x0 - host.x1) < 0.3 || Math.abs(body.x1 - host.x0) < 0.3
  const z = Math.abs(body.z0 - host.z1) < 0.3 || Math.abs(body.z1 - host.z0) < 0.3
  if (x === z) return
  const [a, b, near] = x ? [body.x0, body.x1, host.x0] : [body.z0, body.z1, host.z0]
  const lowAtMin = a < near
  const outer = x ? (lowAtMin ? 'LEFT' : 'RIGHT') : (lowAtMin ? 'FRONT' : 'REAR')
  const face = views.find(({ view }) => view.side === outer)
  const hips = face && hipEnd(face, x ? body.z0 : body.x0, x ? body.z1 : body.x1, wallTop)
  if (hips) {
    return { kind: 'HIP' as const, ridgeAxis: x ? 'X' as const : 'Z' as const, lowAtMin,
      pitchDeg: secondPitch !== undefined && Math.abs(hips.pitch - secondPitch) <= 6 ? secondPitch : hips.pitch,
      why: `DISPLAY_ASSUMPTION: two diagonal hips over the ${outer} eave, about ${hips.pitch} degrees (${Math.round(100 * hips.score)}% of sampled rows)` }
  }
  const sections = views.flatMap((v) => {
    if ((v.view.side === 'FRONT' || v.view.side === 'REAR') !== x) return []
    const s = fasciaSection(v, a, b, wallTop)
    return s ? [{ ...s, side: v.view.side }] : []
  })
  const hit = sections.filter((s) => s.kind !== 'LEVEL' && (s.kind !== 'SHED' || s.lowAtMin === lowAtMin)).sort((a, b) => b.score - a.score)[0]
  if (!hit || hit.kind === 'LEVEL') return
  const agree = sections.some((s) => s.side !== hit.side && s.kind === hit.kind && s.lowAtMin === hit.lowAtMin && Math.abs(s.pitch - hit.pitch) <= 6)
  const stated = secondPitch !== undefined && Math.abs(hit.pitch - secondPitch) <= 6
  if (!agree && !stated && hit.score < 0.8) return
  if (sections.some((s) => s.side !== hit.side && s.kind !== hit.kind && s.score >= hit.score)) return
  return { kind: hit.kind, ridgeAxis: x ? 'Z' as const : 'X' as const, pitchDeg: stated ? secondPitch : hit.pitch,
    lowAtMin, why: `DISPLAY_ASSUMPTION: ${hit.kind} from the fascia on ${hit.side} (${Math.round(100 * hit.score)}% of columns, about ${hit.pitch} degrees)${agree ? ', confirmed on the opposite face' : ''}${stated ? ', using the independently stated secondary pitch' : ''}` }
}

/** One slope, with its high edge against the taller body. */
export function shedLayout(b: PlanBox, axis: 'X' | 'Z', pitchDeg: number, eaveY: number, lowAtMin: boolean): PlaneRoofLayout {
  const [lo, hi, a, end] = axis === 'X' ? [b.z0, b.z1, b.x0, b.x1] : [b.x0, b.x1, b.z0, b.z1]
  const point = (u: number, v: number) => axis === 'X' ? { x: v, z: u } : { x: u, z: v }
  const ridgeAt = lowAtMin ? hi : lo
  const low = lowAtMin ? lo : hi
  const key = lowAtMin ? 'LOW' : 'HIGH'
  const ridgeY = round6(eaveY + (hi - lo) * Math.tan(pitchDeg * Math.PI / 180))
  return { ridgeAt, ridgeY, ridge: [point(ridgeAt, a), point(ridgeAt, end)], joins: [],
    planes: [{ key, pitchDeg, datum: { ...point(low, a), y: eaveY }, downslope: point(lowAtMin ? -1 : 1, 0),
      boundary: [{ x: b.x0, z: b.z0 }, { x: b.x1, z: b.z0 }, { x: b.x1, z: b.z1 }, { x: b.x0, z: b.z1 }] }],
    eaves: [{ key, start: point(low, a), end: point(low, end) }],
    verges: [a, end].map((t) => ({ key, start: point(low, t), end: point(ridgeAt, t) })) }
}
