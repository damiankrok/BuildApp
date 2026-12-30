/**
 * The edge of a floor outside the house. Its corners are what the model states; how round each is, `cornerRadii` says, and
 * the line it is built by comes out of both — so a corner that was rounded can still be taken hold of and made sharp again.
 */
import { polygonIsSimple, rectToPolygon, type Vec2 } from './geometry-types.js'

type Cornered = { cornerRadii?: readonly number[] }
type FloorLike = Cornered & ({ polygon: readonly Vec2[] } | { footprint: { minX: number; maxX: number; minZ: number; maxZ: number }; outline?: readonly Vec2[] })

/** One straight piece of a round corner turns by no more than this. */
const STEP = Math.PI / 12

/** The corners of a floor, sharp, as stated. */
export const floorCorners = (o: FloorLike): Vec2[] => ('polygon' in o ? [...o.polygon] : o.outline ? [...o.outline] : rectToPolygon(o.footprint))

/** The line a floor is built by: its corners, the round ones as arcs. Radii that belong to other corners say nothing. */
export function floorEdge(o: FloorLike): Vec2[] {
  const corners = floorCorners(o)
  if (!o.cornerRadii || o.cornerRadii.length !== corners.length || o.cornerRadii.every((r) => r <= 0)) return corners
  const round = rounded(corners, o.cornerRadii)
  return polygonIsSimple(round) ? round : corners
}

/** The polygon with a circle of so much radius laid in each corner, smaller where its sides are too short for it. */
export function rounded(corners: readonly Vec2[], radii: readonly number[]): Vec2[] {
  const n = corners.length
  return corners.flatMap((p, i) => {
    const [a, b] = [corners[(i + n - 1) % n], corners[(i + 1) % n]]
    const [la, lb] = [Math.hypot(a.x - p.x, a.z - p.z), Math.hypot(b.x - p.x, b.z - p.z)]
    if (radii[i] <= 1e-6 || la < 1e-6 || lb < 1e-6) return [p]
    const [u, v] = [{ x: (a.x - p.x) / la, z: (a.z - p.z) / la }, { x: (b.x - p.x) / lb, z: (b.z - p.z) / lb }]
    const between = Math.acos(Math.max(-1, Math.min(1, u.x * v.x + u.z * v.z)))
    const turn = Math.PI - between
    if (turn < 0.02 || between < 0.02) return [p]
    // the arc leaves each side so far from the corner; two round corners share the side between them
    const share = (k: number, long: number): number => long * (radii[(i + k + n) % n] > 1e-6 ? radii[i] / (radii[i] + radii[(i + k + n) % n]) : 1) * 0.96
    const back = Math.min(radii[i] * Math.tan(turn / 2), share(-1, la), share(1, lb))
    const r = back / Math.tan(turn / 2)
    const mid = { x: u.x + v.x, z: u.z + v.z }
    const m = Math.hypot(mid.x, mid.z)
    const far = Math.hypot(back, r)
    const c = { x: p.x + (mid.x / m) * far, z: p.z + (mid.z / m) * far }
    const from = { x: p.x + u.x * back - c.x, z: p.z + u.z * back - c.z }
    const to = { x: p.x + v.x * back - c.x, z: p.z + v.z * back - c.z }
    const sweep = Math.atan2(from.x * to.z - from.z * to.x, from.x * to.x + from.z * to.z)
    const steps = Math.max(2, Math.ceil(Math.abs(sweep) / STEP - 1e-6))
    return Array.from({ length: steps + 1 }, (_, k) => {
      const t = (sweep * k) / steps
      return { x: c.x + from.x * Math.cos(t) - from.z * Math.sin(t), z: c.z + from.x * Math.sin(t) + from.z * Math.cos(t) }
    })
  })
}

type Stack = { footprint: { minX: number; maxX: number; minZ: number; maxZ: number }; turned?: { deg: number; width: number; depth: number } }

/** A stack as it stands: its middle, the way its width goes, its own width and depth. */
export function stackOf(c: Stack): { c: Vec2; u: Vec2; v: Vec2; width: number; depth: number } {
  const f = c.footprint
  const a = ((c.turned?.deg ?? 0) * Math.PI) / 180
  const [x, z] = [Math.cos(a), Math.sin(a)]
  return { c: { x: (f.minX + f.maxX) / 2, z: (f.minZ + f.maxZ) / 2 }, u: { x, z }, v: { x: z === 0 ? 0 : -z, z: x }, width: c.turned?.width ?? f.maxX - f.minX, depth: c.turned?.depth ?? f.maxZ - f.minZ }
}

/** The four corners of a stack, round from the one at the start of its width and its depth. */
export function stackCorners(s: Stack): Vec2[] {
  const { c, u, v, width, depth } = stackOf(s)
  return [[-1, -1], [1, -1], [1, 1], [-1, 1]].map(([a, b]) => ({ x: c.x + (u.x * a * width) / 2 + (v.x * b * depth) / 2, z: c.z + (u.z * a * width) / 2 + (v.z * b * depth) / 2 }))
}
