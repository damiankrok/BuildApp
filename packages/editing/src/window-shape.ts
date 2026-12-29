/**
 * The shape of a window (1431): its corners and its edges are taken hold of one at a time, or a ready shape is chosen.
 * Whatever is asked, the window stays one that can be built: convex, with room for its frame, inside its wall and under
 * its roof. A pull that asks for more goes as far as it can.
 */
import { openingHeadAt, openingOutlineProblem, openingRing, ringArea2, ringInset, type CanonicalBuildingModel, type FacePoint, type Opening, type Wall } from '@buildapp/model'
import type { WallTop } from '@buildapp/geometry'
import type { Values } from './editor.js'
import { tidy } from './plan.js'

export const SHAPES = ['RECTANGLE', 'TRIANGLE', 'TRIANGLE_LEFT', 'TRIANGLE_RIGHT', 'TRAPEZOID', 'HOUSE', 'OCTAGON'] as const
/** Corners an owner can hold; the ready shapes have no more. */
export const MOST_CORNERS = 8
const LEAST_M = 0.3
const LEAST_GLASS_M2 = 0.03
const UNDER_M = 0.05
const SAME_M = 1e-3
const FARTHEST_M = 4

/** The opening as this ring says it: a plain box or a slanted head where it is one, corners of its own where it is not. */
export function shapedAs(o: Opening, ring: readonly FacePoint[]): Opening {
  const { outline: _o, head: _h, ...rest } = o
  const [a0, a1] = [Math.min(...ring.map((p) => p.a)), Math.max(...ring.map((p) => p.a))]
  const [b0, b1] = [Math.min(...ring.map((p) => p.b)), Math.max(...ring.map((p) => p.b))]
  const same = (x: number, y: number): boolean => Math.abs(x - y) < SAME_M
  if (ring.length === 4 && same(ring[0].b, ring[1].b) && same(ring[1].a, ring[2].a) && same(ring[0].a, ring[3].a) && ring[2].b - b0 > LEAST_M && ring[3].b - b0 > LEAST_M && ring[1].a > ring[0].a) {
    const box = { ...rest, offset: tidy(ring[0].a), width: tidy(ring[1].a - ring[0].a), sill: tidy(ring[0].b), height: tidy(ring[3].b - ring[0].b) }
    return same(ring[2].b, ring[3].b) ? box : { ...box, head: { kind: 'RAKED', heightFar: tidy(ring[2].b - ring[0].b) } }
  }
  const share = (v: number, lo: number, hi: number): number => Math.min(1, Math.max(0, (v - lo) / (hi - lo)))
  return { ...rest, offset: tidy(a0), width: tidy(a1 - a0), sill: tidy(b0), height: tidy(b1 - b0), outline: ring.map((p) => ({ u: share(p.a, a0, a1), v: share(p.b, b0, b1) })) }
}

/** A ready shape in the opening's own box. */
export function readyShape(o: Opening, name: string): FacePoint[] | null {
  const shapes: Record<string, [number, number][]> = {
    RECTANGLE: [[0, 0], [1, 0], [1, 1], [0, 1]],
    TRIANGLE: [[0, 0], [1, 0], [0.5, 1]],
    TRIANGLE_LEFT: [[0, 0], [1, 0], [0, 1]],
    TRIANGLE_RIGHT: [[0, 0], [1, 0], [1, 1]],
    TRAPEZOID: [[0, 0], [1, 0], [0.75, 1], [0.25, 1]],
    HOUSE: [[0, 0], [1, 0], [1, 0.6], [0.5, 1], [0, 0.6]],
    OCTAGON: [[0.29, 0], [0.71, 0], [1, 0.29], [1, 0.71], [0.71, 1], [0.29, 1], [0, 0.71], [0, 0.29]],
  }
  const at = shapes[name]
  const high = o.head?.kind === 'RAKED' ? Math.min(o.height, o.head.heightFar) : o.height
  return at ? at.map(([u, v]) => ({ a: tidy(o.offset + u * o.width), b: tidy(o.sill + v * high) })) : null
}

/** The name of the shape it has, or null for one its owner made. */
export function shapeOf(o: Opening): string | null {
  if (!o.outline) return o.head?.kind === 'RAKED' ? null : 'RECTANGLE'
  const own = openingRing(o)
  return SHAPES.find((name) => {
    const ring = readyShape(o, name) as FacePoint[]
    const near = (p: FacePoint, q: FacePoint): boolean => Math.abs(p.a - q.a) < SAME_M && Math.abs(p.b - q.b) < SAME_M
    return ring.length === own.length && ring.every((q) => own.some((p) => near(p, q)))
  }) ?? null
}

export type ShapeRoom = { a0: number; a1: number; b0: number; b1: number; tops: { top: WallTop; wall: Wall } | null; frame: number }

/** Whether a window of this ring stands in its wall. */
export function shapeFits(o: Opening, ring: readonly FacePoint[], room: ShapeRoom, spare = UNDER_M): boolean {
  const next = shapedAs(o, ring)
  if (next.width < LEAST_M || next.height < LEAST_M || openingOutlineProblem(next)) return false
  if (next.offset < room.a0 - 1e-6 || next.offset + next.width > room.a1 + 1e-6 || next.sill < room.b0 - 1e-6 || Math.max(...ring.map((p) => p.b)) > room.b1 + 1e-6) return false
  if (ringArea2(ringInset(openingRing(next), room.frame)) / 2 < LEAST_GLASS_M2) return false
  if (!room.tops) return true
  const { top, wall } = room.tops
  const at = [...ring.map((p) => p.a), ...top.breaks.filter((x) => x > next.offset && x < next.offset + next.width)]
  return at.every((a) => openingHeadAt(next, a) < Math.min(top.top(a, 0), top.top(a, wall.thickness)) - spare)
}

/** How far a corner or an edge goes: the farthest share of [by] at which the window still stands. */
export function farthest(o: Opening, by: (share: number) => FacePoint[], room: ShapeRoom): number {
  const spare = shapeFits(o, by(0), room) ? UNDER_M : 1e-3
  if (shapeFits(o, by(1), room, spare)) return 1
  let [low, high] = [0, 1]
  for (let k = 0; k < 12; k++) {
    const mid = (low + high) / 2
    if (shapeFits(o, by(mid), room, spare)) low = mid
    else high = mid
  }
  return low
}

/** Out of the window, square to the edge from corner [i] to the next. */
export function edgeOut(ring: readonly FacePoint[], i: number): FacePoint {
  const [p, q] = [ring[i], ring[(i + 1) % ring.length]]
  const long = Math.hypot(q.a - p.a, q.b - p.b)
  return { a: (q.b - p.b) / long, b: -(q.a - p.a) / long }
}

/** The ring with corners and edges moved: `corner<n>Along`, `corner<n>Up` and `edge<n>`, metres. */
function pulled(ring: readonly FacePoint[], moves: ReadonlyArray<{ i: number; a: number; b: number }>, share: number): FacePoint[] {
  const out = ring.map((p) => ({ ...p }))
  for (const m of moves) if (m.a !== 0 || m.b !== 0) out[m.i] = { a: tidy(out[m.i].a + m.a * share), b: tidy(out[m.i].b + m.b * share) }
  return out
}

const KEY = /^(?:corner([1-8])(Along|Up)|edge([1-8]))$/
export const asksShape = (values: Values): boolean => Object.keys(values).some((k) => KEY.test(k))

/** The opening with its corners where the values put them, or as near as the wall lets them; null when a value is none. */
export function reshaped(o: Opening, values: Values, room: ShapeRoom): Opening | null {
  const ring = openingRing(o)
  const moves: Array<{ i: number; a: number; b: number }> = []
  for (const [key, v] of Object.entries(values)) {
    const k = KEY.exec(key)
    if (!k) continue
    const i = Number(k[1] ?? k[3]) - 1
    if (typeof v !== 'number' || !Number.isFinite(v) || i >= ring.length) return null
    if (k[3]) {
      const out = edgeOut(ring, i)
      moves.push({ i, a: out.a * v, b: out.b * v }, { i: (i + 1) % ring.length, a: out.a * v, b: out.b * v })
    } else moves.push({ i, a: k[2] === 'Along' ? v : 0, b: k[2] === 'Up' ? v : 0 })
  }
  const share = farthest(o, (s) => pulled(ring, moves, s), room)
  return share <= 0 ? o : shapedAs(o, pulled(ring, moves, share))
}

/** How far each way a corner or an edge goes by itself, metres. */
export function shapeWays(o: Opening, room: ShapeRoom): { corners: Array<{ at: FacePoint; along: [number, number]; up: [number, number] }>; edges: Array<{ at: FacePoint; out: FacePoint; way: [number, number] }> } {
  const ring = openingRing(o)
  const down = (v: number): number => Math.floor(v * 100 + 1e-6) / 100
  const go = (moves: Array<{ i: number; a: number; b: number }>): number => down(FARTHEST_M * farthest(o, (s) => pulled(ring, moves.map((m) => ({ ...m, a: m.a * FARTHEST_M, b: m.b * FARTHEST_M })), s), room))
  const both = (moves: (way: number) => Array<{ i: number; a: number; b: number }>): [number, number] => [-go(moves(-1)) || 0, go(moves(1))]
  return {
    corners: ring.map((at, i) => ({ at, along: both((w) => [{ i, a: w, b: 0 }]), up: both((w) => [{ i, a: 0, b: w }]) })),
    edges: ring.map((p, i) => {
      const j = (i + 1) % ring.length
      const out = edgeOut(ring, i)
      return { at: { a: (p.a + ring[j].a) / 2, b: (p.b + ring[j].b) / 2 }, out, way: both((w) => [i, j].map((k) => ({ i: k, a: w * out.a, b: w * out.b }))) }
    }),
  }
}
