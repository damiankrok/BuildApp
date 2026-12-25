/**
 * v1423 (OWNER: "połączenia jaskółek są słabe … powinny być jak prawdziwe połączenia … modułowe, że nieważne gdzie będzie
 * jaskółka, to się to poprawi"): the sheet metal where something stands through a roof or a slope runs into another.
 *
 * Nothing here knows a dormer's type, a place or a house. Each joint is laid from the two surfaces that make it:
 *
 *   - an UPSTAND goes round what stands on the slope (a dormer's front and cheeks, a stack): a sheet lying on the covering,
 *     its free edge turned down onto the tiles, and turned up the wall — one strip with mitred corners;
 *   - an EDGE sheet closes a small roof's edge: a leg on the roof under its tiles, turned down over the edge;
 *   - a VALLEY sheet lies under the tiles of both slopes along their crease, its ends cut to the slopes it lies on.
 */
import { triangulatePolygon } from './primitives.js'
import { v3, type Triangle, type Vec3 } from './types.js'

export type Plan = { x: number; z: number }

/** How far a joint's sheet reaches over the tiles: down the slope, beside and above what stands there (display assumptions). */
export const UPSTAND_APRON_M = 0.16
export const UPSTAND_SIDE_M = 0.11
/** How far it stands up the wall over the tiles, and its free edge turns down onto them. */
export const UPSTAND_RISE_M = 0.1
export const UPSTAND_LIP_M = 0.034
/** The sheet's own thickness, and its gap to the wall it is dressed up. */
const SHEET_M = 0.006
const GAP_M = 0.002

const sub = (a: Vec3, b: Vec3): Vec3 => v3(a.x - b.x, a.y - b.y, a.z - b.z)
const crossOf = (a: Vec3, b: Vec3): Vec3 => v3(a.y * b.z - a.z * b.y, a.z * b.x - a.x * b.z, a.x * b.y - a.y * b.x)
const dotOf = (a: Vec3, b: Vec3): number => a.x * b.x + a.y * b.y + a.z * b.z

/**
 * A strip of one profile through [rings] (each the profile's corners at one station, in the profile's order), closed on
 * itself or capped at its ends: closed solids, a solid per stretch — so a stretch bent at a corner stays one with sound
 * faces — each wound outward by its own volume. [outline]: the profile in the plane, for the caps.
 */
export function sweep(out: Triangle[], outline: ReadonlyArray<Plan>, rings: ReadonlyArray<readonly Vec3[]>, closed = false): void {
  const caps = triangulatePolygon([...outline])
  if (!caps) return
  const n = outline.length
  const tris: Triangle[] = []
  const push = (a: Vec3, b: Vec3, c: Vec3): void => {
    const x = crossOf(sub(b, a), sub(c, a))
    if (dotOf(x, x) > 1e-16) tris.push({ a, b, c })
  }
  const segments = closed ? rings.length : rings.length - 1
  for (let k = 0; k < segments; k++) {
    const A = rings[k]
    const B = rings[(k + 1) % rings.length]
    for (let i = 0; i < n; i++) {
      const j = (i + 1) % n
      push(A[i], A[j], B[j])
      push(A[i], B[j], B[i])
    }
  }
  if (!closed) {
    // a triangle of a polygon's triangulation taken in ascending order turns as the polygon does
    for (const t of caps) {
      const [i, j, k] = [...t].sort((x, y) => x - y)
      push(rings[0][k], rings[0][j], rings[0][i])
      const last = rings[rings.length - 1]
      push(last[i], last[j], last[k])
    }
  }
  if (tris.length === 0) return
  const o = tris[0].a
  const volume = tris.reduce((s, t) => s + dotOf(sub(t.a, o), crossOf(sub(t.b, o), sub(t.c, o))), 0)
  for (const t of tris) out.push(volume >= 0 ? t : { a: t.a, b: t.c, c: t.b })
}

/** One corner of an upstand's line on the plan. */
export type UpstandCorner = Plan & {
  /** The highest the sheet may stand on the wall here (the eave over it, a window's sill). */
  top?: number
  /** The sheet lies this far off the roof here instead of on the covering (where it runs into a valley's channel). */
  lies?: number
}

export type UpstandInput = {
  /** Along the wall's outer face, in order; [reach]: how far the stretch FROM each corner lies over the tiles. */
  corners: readonly UpstandCorner[]
  reach: readonly number[]
  closed: boolean
  /** The roof's surface under a plan point, and the cosine of its pitch there. */
  surface: (p: Plan) => { y: number; cos: number }
  /** How far the covering's top stands off the surface. */
  over: number
}

/** The strip round what stands on a slope. The wall is on the right hand of the line; the tiles are on its left. */
export function upstandFlashing(out: Triangle[], input: UpstandInput): boolean {
  const { corners, closed } = input
  const n = corners.length
  if (n < 2) return false
  const seg = (k: number): { nx: number; nz: number; r: number } => {
    const a = corners[k]
    const b = corners[(k + 1) % n]
    const l = Math.hypot(b.x - a.x, b.z - a.z) || 1
    return { nx: -(b.z - a.z) / l, nz: (b.x - a.x) / l, r: input.reach[k] }
  }
  const rings = corners.map((c, k) => {
    const before = closed || k > 0 ? seg((k + n - 1) % n) : seg(k)
    const after = closed || k < n - 1 ? seg(k) : before
    /** The plan point `less` short of the free edge, or at `q` from the wall: where the two stretches' own lines meet. */
    const at = (q0: number, q1: number): Plan => {
      const det = before.nx * after.nz - before.nz * after.nx
      if (Math.abs(det) < 1e-6) return { x: c.x + after.nx * ((q0 + q1) / 2), z: c.z + after.nz * ((q0 + q1) / 2) }
      return { x: c.x + (q0 * after.nz - q1 * before.nz) / det, z: c.z + (q1 * before.nx - q0 * after.nx) / det }
    }
    const lies = c.lies ?? input.over
    const on = (p: Plan, o: number): Vec3 => {
      const s = input.surface(p)
      return v3(p.x, s.y + o / s.cos, p.z)
    }
    const wall = at(GAP_M, GAP_M)
    const face = at(GAP_M + SHEET_M, GAP_M + SHEET_M)
    const lip = at(before.r - SHEET_M, after.r - SHEET_M)
    const edge = at(before.r, after.r)
    const foot = on(face, lies + SHEET_M)
    const low = lies === input.over ? UPSTAND_LIP_M : Math.min(UPSTAND_LIP_M, lies * 0.5)
    const y = Math.max(foot.y + 1e-3, Math.min(on(wall, lies + UPSTAND_RISE_M).y, c.top ?? Infinity))
    return [v3(wall.x, y, wall.z), v3(face.x, y, face.z), foot, on(edge, lies + SHEET_M), on(edge, lies - low), on(lip, lies - low), on(lip, lies), on(wall, lies)]
  })
  const [g, t, r] = [GAP_M, SHEET_M, 0.1]
  sweep(out, [{ x: g, z: 0.1 }, { x: g + t, z: 0.1 }, { x: g + t, z: t }, { x: r, z: t }, { x: r, z: -0.03 }, { x: r - t, z: -0.03 }, { x: r - t, z: 0 }, { x: g, z: 0 }], rings, closed)
  return true
}

/** A sheet over a roof's edge from [a] to [b] (on its surface): [leg] back over the roof, [drop] down the edge's face. [outward]: plan. */
export function edgeSheet(out: Triangle[], a: Vec3, b: Vec3, outward: Plan, surface: (p: Plan) => number, leg: number, drop: number, clear: number, off = 0.003): boolean {
  const l = Math.hypot(b.x - a.x, b.z - a.z)
  if (l < 0.05) return false
  const t = SHEET_M
  const ring = (p: Vec3): Vec3[] => {
    const at = (q: number, y: (q: Plan) => number): Vec3 => {
      const f = { x: p.x + outward.x * q, z: p.z + outward.z * q }
      return v3(f.x, y(f), f.z)
    }
    const lie = (o: number) => (f: Plan): number => surface(f) + o
    const down = (): number => p.y - drop
    return [at(-leg, lie(off)), at(-leg, lie(off + t)), at(clear, lie(off + t)), at(clear, down), at(clear - t, down), at(clear - t, lie(off))]
  }
  sweep(out, [{ x: -1, z: 0 }, { x: -1, z: 0.1 }, { x: 0.1, z: 0.1 }, { x: 0.1, z: -1 }, { x: 0, z: -1 }, { x: 0, z: 0 }], [ring(a), ring(b)])
  return true
}
