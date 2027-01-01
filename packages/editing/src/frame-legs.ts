/**
 * A gable frame read as what it is made of: its band under the rakes, and at either end a leg — how wide, down to where,
 * and how far its foot stands out from under the end of the band — or none. A leg leaning out stays one plate with the
 * band: its head is the band's own end, and its foot is cut level where it stands.
 */
import type { WallPanel, WallPanelProfilePoint } from '@buildapp/model'
import { add2, len2, r6, sub2, unit2 } from './roof-kit.js'

export type Leg = { /** across, measured level */ width: number; /** the height its foot stands at, from the panel's level */ base: number; /** how far its foot stands out */ out: number }
/** `start`: the leg at the panel's start; `end`: the one at its end. */
export type FrameLegs = { start: Leg | null; end: Leg | null }
export const SIDES = ['start', 'end'] as const
export type Side = (typeof SIDES)[number]

/** From the inner face of a leg to where the band's underside begins: a profile states one height at a place. */
const STEP = 0.002

export function heightAt(points: readonly WallPanelProfilePoint[], u: number): number {
  // past an end it goes on as it ran
  const i = Math.min(points.length - 2, Math.max(0, points.findIndex((p) => p.u >= u - 1e-9) - 1))
  const [a, b] = points.at(-1)!.u < u ? points.slice(-2) : [points[i], points[i + 1]]
  return a.y + ((b.y - a.y) * (u - a.u)) / Math.max(1e-9, b.u - a.u)
}

/** The panel's upper line and the band's under side, each from end to end of the band, and its legs. */
export type FrameParts = { top: WallPanelProfilePoint[]; under: WallPanelProfilePoint[]; legs: FrameLegs; /** the band's length */ L: number }

const turned = (points: readonly WallPanelProfilePoint[], L: number): WallPanelProfilePoint[] => points.map((p) => ({ u: L - p.u, y: p.y })).reverse()

/** The leg at the end of a profile, taken off it: what is left is the band, going on to where it ends. */
function endLeg(top: WallPanelProfilePoint[], bottom: WallPanelProfilePoint[]): { top: WallPanelProfilePoint[]; bottom: WallPanelProfilePoint[]; leg: Leg | null } {
  const [t, b] = [top.at(-1)!, bottom.at(-1)!]
  const before = bottom.at(-2)!
  const leaning = Math.abs(t.y - b.y) < 1e-4 && top.length > 2
  const upright = !leaning && bottom.length > 3 && Math.abs(b.y - before.y) < 1e-6 && before.u - bottom.at(-3)!.u < 0.01 && bottom.at(-3)!.y - b.y > 0.2
  if (!leaning && !upright) return { top, bottom, leg: null }
  const out = leaning ? t.u - top.at(-2)!.u : 0
  const band = bottom.slice(0, -2)
  const L = t.u - out
  return { top: leaning ? top.slice(0, -1) : top, bottom: [...band, { u: L, y: heightAt(band, L) }], leg: { width: b.u - before.u, base: b.y, out } }
}

export function partsOf(p: WallPanel): FrameParts {
  const L = len2(sub2(p.end, p.start))
  const e = endLeg([...p.top], [...p.bottom])
  const s = endLeg(turned(e.top, L), turned(e.bottom, L))
  const out = s.leg?.out ?? 0
  const at = (points: readonly WallPanelProfilePoint[]): WallPanelProfilePoint[] => turned(points, L).map((q) => ({ u: r6(q.u - out), y: q.y }))
  const [top, under] = [at(s.top), at(s.bottom)]
  return { top, under, legs: { start: s.leg, end: e.leg }, L: top.at(-1)!.u }
}

/** [p] with these legs: null when they leave no band between them. */
export function withLegs(p: WallPanel, parts: FrameParts, legs: FrameLegs): WallPanel | null {
  const { L, top, under } = parts
  const [s, e] = [legs.start, legs.end]
  const [from, to] = [s ? s.width + STEP : 0, e ? L - e.width - STEP : L]
  if (to - from < 0.1) return null
  const at = (u: number): WallPanelProfilePoint => ({ u, y: heightAt(under, u) })
  const bottom = [
    ...(s ? [{ u: -s.out, y: s.base }, { u: s.width - s.out, y: s.base }] : []),
    at(from),
    ...under.filter((q) => q.u > from + 1e-6 && q.u < to - 1e-6),
    at(to),
    ...(e ? [{ u: L - e.width + e.out, y: e.base }, { u: L + e.out, y: e.base }] : []),
  ]
  const upper = [...(s && s.out > 0 ? [{ u: -s.out, y: s.base }] : []), ...top, ...(e && e.out > 0 ? [{ u: L + e.out, y: e.base }] : [])]
  const by = s?.out ?? 0
  const u = unit2(sub2(p.end, p.start))
  const was = partsOf(p).legs.start?.out ?? 0
  const start = add2(p.start, u, was - by)
  const shifted = (points: WallPanelProfilePoint[]): WallPanelProfilePoint[] => points.map((q) => ({ u: r6(q.u + by), y: r6(q.y) }))
  return { ...p, start, end: add2(start, u, r6(L + by + (e?.out ?? 0))), bottom: shifted(bottom), top: shifted(upper) }
}

/** How thick the band over the legs is half way up its first slope, square to it, with that place and which way is out of it below. */
export function bandOf(p: WallPanel, side: Side = 'start'): { u: number; y: number; thickness: number; cos: number; down: { u: number; y: number } } {
  const { top, under, L } = partsOf(p)
  const u = side === 'start' ? L * 0.25 : L * 0.75
  const d = 0.05
  const slope = (heightAt(under, u + d) - heightAt(under, u - d)) / (2 * d)
  const cos = 1 / Math.hypot(1, slope)
  const y = heightAt(under, u)
  return { u, y, thickness: r6((heightAt(top, u) - y) * cos), cos, down: { u: slope * cos, y: -cos } }
}

/** [p] with its band so thick: its upper line lies under the roof and stays there. */
export function withBand(p: WallPanel, thickness: number): WallPanel | null {
  const was = bandOf(p)
  const parts = partsOf(p)
  const by = (thickness - was.thickness) / was.cos
  return withLegs(p, { ...parts, under: parts.under.map((q) => ({ u: q.u, y: q.y - by })) }, parts.legs)
}

/** [p] with its legs standing upright under the ends of its band. */
export function uprightFrame(p: WallPanel): WallPanel {
  const parts = partsOf(p)
  const { start, end } = parts.legs
  if (!start?.out && !end?.out) return p
  return withLegs(p, parts, { start: start && { ...start, out: 0 }, end: end && { ...end, out: 0 } }) ?? p
}

/** The upright frame [p] with its feet standing out as those of [like] do. */
export function leaningAs(p: WallPanel, like: WallPanel): WallPanel {
  const was = partsOf(like).legs
  if (!was.start?.out && !was.end?.out) return p
  const parts = partsOf(p)
  const one = (side: Side): Leg | null => parts.legs[side] && { ...parts.legs[side], out: was[side]?.out ?? 0 }
  return withLegs(p, parts, { start: one('start'), end: one('end') }) ?? p
}
