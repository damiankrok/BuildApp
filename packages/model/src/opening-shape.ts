/**
 * The shape of an opening whose corners stand where its owner put them (1431): a convex polygon in fractions of the
 * opening's own box, anticlockwise as seen with the wall running to the right (`u` along the wall, `v` up). Everything
 * that cuts, fills or finishes an opening reads it here; an opening without an outline is the box, or the box under a
 * raked head, as ever.
 */
import type { Opening } from './schema.js'

export type FacePoint = { a: number; b: number }
type Shape = Pick<Opening, 'offset' | 'width' | 'sill' | 'height' | 'head' | 'outline'>

const EPS = 1e-9

/** The corners on the wall's face, anticlockwise: the lower ones first when there is no outline. */
export function openingRing(o: Shape): FacePoint[] {
  if (o.outline) return o.outline.map((p) => ({ a: o.offset + p.u * o.width, b: o.sill + p.v * o.height }))
  const rise = o.head?.kind === 'RAKED' ? o.head.heightFar - o.height : 0
  return [
    { a: o.offset, b: o.sill },
    { a: o.offset + o.width, b: o.sill },
    { a: o.offset + o.width, b: o.sill + o.height + rise },
    { a: o.offset, b: o.sill + o.height },
  ]
}

/** The lower or the upper side of a ring as a line from its near end to its far one. A convex ring crosses each `a` once a side. */
export function ringSide(ring: readonly FacePoint[], side: 'FOOT' | 'HEAD'): FacePoint[] {
  const lo = Math.min(...ring.map((p) => p.a))
  const hi = Math.max(...ring.map((p) => p.a))
  const pick = (at: number): FacePoint => {
    const ends = ring.filter((p) => Math.abs(p.a - at) <= EPS)
    return ends.reduce((x, y) => ((side === 'FOOT' ? y.b < x.b : y.b > x.b) ? y : x))
  }
  const near = pick(lo)
  const far = pick(hi)
  const n = ring.length
  // anticlockwise, the foot runs from near to far and the head from far to near
  const [from, to] = side === 'FOOT' ? [near, far] : [far, near]
  const out = [from]
  for (let i = ring.indexOf(from); ring[i] !== to; ) {
    i = (i + 1) % n
    out.push(ring[i])
  }
  return side === 'FOOT' ? out : out.reverse()
}

/** The height of such a line at `a`; beyond its ends, that of the end. */
export function sideAt(line: readonly FacePoint[], a: number): number {
  if (a <= line[0].a) return line[0].b
  for (let i = 1; i < line.length; i++) {
    const [p, q] = [line[i - 1], line[i]]
    if (a <= q.a) return a === q.a ? q.b : p.b + ((a - p.a) / (q.a - p.a)) * (q.b - p.b)
  }
  return line[line.length - 1].b
}

/** What is left of a convex ring on the inner side of the line through `p` and `q` (its left), moved in by `by`. */
export function ringWithin(ring: readonly FacePoint[], p: FacePoint, q: FacePoint, by = 0): FacePoint[] {
  const len = Math.hypot(q.a - p.a, q.b - p.b)
  const n = { a: -(q.b - p.b) / len, b: (q.a - p.a) / len }
  const d = (x: FacePoint): number => (x.a - p.a) * n.a + (x.b - p.b) * n.b - by
  const out: FacePoint[] = []
  for (let i = 0; i < ring.length; i++) {
    const x = ring[i]
    const y = ring[(i + 1) % ring.length]
    const [dx, dy] = [d(x), d(y)]
    if (dx >= -EPS) out.push(x)
    if ((dx > EPS && dy < -EPS) || (dx < -EPS && dy > EPS)) out.push({ a: x.a + ((y.a - x.a) * dx) / (dx - dy), b: x.b + ((y.b - x.b) * dx) / (dx - dy) })
  }
  return out.filter((x, i) => Math.hypot(x.a - out[(i + 1) % out.length].a, x.b - out[(i + 1) % out.length].b) > 1e-7)
}

/** A convex ring with every side moved in by `by`; fewer than three corners when nothing is left. */
export function ringInset(ring: readonly FacePoint[], by: number): FacePoint[] {
  let out: FacePoint[] = [...ring]
  for (let i = 0; i < ring.length && out.length >= 3; i++) out = ringWithin(out, ring[i], ring[(i + 1) % ring.length], by)
  return out
}

/** Twice the signed area: positive for an anticlockwise ring. */
export const ringArea2 = (ring: readonly FacePoint[]): number => ring.reduce((s, p, i) => { const q = ring[(i + 1) % ring.length]; return s + p.a * q.b - q.a * p.b }, 0)

/** The least a corner turns (as the sine of the angle), and the least a side is long: below it a corner is no corner. */
export const OUTLINE_LEAST_TURN = 0.02
export const OUTLINE_LEAST_SIDE_M = 0.12

/** Why an opening cannot have its outline, or null. */
export function openingOutlineProblem(o: Shape & Pick<Opening, 'kind' | 'openEnd' | 'leaves'>): string | null {
  const line = o.outline
  if (!line) return null
  if (o.kind !== 'WINDOW') return 'only a window opening has corners of its own'
  if (o.head && o.head.kind !== 'LEVEL') return 'an outline states its own head'
  if (o.leaves && o.leaves.length > 0) return 'an opening through further leaves is level'
  if (o.openEnd) return 'an opening running on round a corner is level'
  for (const k of ['u', 'v'] as const) {
    if (Math.min(...line.map((p) => p[k])) > EPS || Math.max(...line.map((p) => p[k])) < 1 - EPS) return 'the outline does not fill its box'
  }
  const ring = openingRing(o)
  for (let i = 0; i < ring.length; i++) {
    const [p, q, r] = [ring[i], ring[(i + 1) % ring.length], ring[(i + 2) % ring.length]]
    const [l, m] = [Math.hypot(q.a - p.a, q.b - p.b), Math.hypot(r.a - q.a, r.b - q.b)]
    if (l < OUTLINE_LEAST_SIDE_M - 1e-6) return 'a side is too short'
    if (((q.a - p.a) * (r.b - q.b) - (q.b - p.b) * (r.a - q.a)) / (l * m) < OUTLINE_LEAST_TURN) return 'the outline does not turn one way at every corner'
  }
  // a wall cannot stand on the tip of its own opening
  if (o.sill <= EPS && ring.filter((p) => p.b <= EPS).length < 2) return 'the opening meets the floor in a point'
  return null
}
