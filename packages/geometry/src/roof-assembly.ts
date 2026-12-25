/**
 * v3.60.0 (OWNER: "dachy modułowe … dach wie, że ma łaty, krokwie … i zrób te dachy, zacznij robić"): a roof's MODULE
 * compiled. `Roof.assembly` says how the roof is built; this lays its members from the roof's own geometry:
 *
 *   - RAFTERS under the roof's plane, evenly fitted about `spacing` apart, stopped at every roof opening, with a
 *     TRIMMER above and below an opening between the rafters either side of it (the opening is the module's insert);
 *   - BATTENS on the plane under the head of every course of the covering, stopped at every roof opening;
 *   - a VERGE FLASHING along each gable end of each slope: over the covering's ends, turned down the gable's face —
 *     and cut PLUMB at the eave and at the ridge (OWNER on APK 1377: "obicie kończy się pod ukosem, a powinno wzdłuż
 *     ściany jak na referencji"): its end stands in the eave's own vertical plane, and the two slopes' flashings meet
 *     in the ridge's;
 *   - a RIDGE CAPPING over the ridge, down each slope, over the verge flashings' tops.
 *
 * Every member is a closed solid of its own. The roof's plate is not changed: the rafters lie inside its depth and
 * the battens on it, as they did when a viewer drew them (v3.59.0); now they are the model's and one compiler lays
 * them for every viewer. Gable roofs on a rectangle (the `roofs` of the schema); a roof stated as planes is next.
 */
import type { Roof, RoofAssembly, RoofEdge, RoofOpening, RoofPlane } from '@buildapp/model'
import { quadOut, triOut, triangulatePolygon } from './primitives.js'
import type { RoofGeometry } from './roof-compiler.js'
import { edgeSheet, sweep, upstandFlashing, UPSTAND_APRON_M, UPSTAND_SIDE_M, type Plan, type UpstandCorner } from './roof-flashing.js'
import { cross, dot, v3, type Triangle, type Vec3 } from './types.js'

/** How far a covering's top stands over its batten (a tile's own depth with its camber and lap): a display assumption. */
export const ROOF_COVERING_DEPTH_M = 0.052
/** The sheet's own thickness. */
export const ROOF_SHEET_M = 0.006
/** How far a verge flashing stands proud of the gable's face, and its end of the eave's. */
export const ROOF_FLASHING_CLEAR_M = 0.012
/** v1423: how far the sheet under the tiles' ends turns down an eave's edge. */
export const ROOF_EAVE_DROP_M = 0.045
/** How far a rafter and a batten stop short of a roof opening's outline (the opening's own frame and collar). */
export const ROOF_INSERT_CLEAR_M = 0.08
/** How far a batten stops short of the plane's sides (under the verge flashing). */
export const ROOF_BATTEN_END_M = 0.04
/** The head of a course lies this far under the top of its tile; the batten is under it. */
export const ROOF_BATTEN_UNDER_HEAD_M = 0.012

export type RoofAssemblyMeshes = {
  rafters: Triangle[]
  battens: Triangle[]
  flashing: Triangle[]
  /** What was laid, for a record and for tests. */
  count: { rafters: number; trimmers: number; battens: number; verges: number; ridges: number; /** stage H7: cappings down the hips (absent where the roof has none) */ hips?: number; /** v1423: strips round stacks and dormers, and sheets over a dormer roof's edges (absent where there are none) */ upstands?: number; edges?: number }
}

const sub = (a: Vec3, b: Vec3): Vec3 => v3(a.x - b.x, a.y - b.y, a.z - b.z)

/** One slope of a gable roof in its own coordinates: `s` along the ridge, `t` up the slope from the eave, `o` off the plane. */
type Slope = {
  sMin: number
  sMax: number
  /** The slope's length from the eave's edge to the ridge. */
  T: number
  tan: number
  cos: number
  at(s: number, t: number, o: number): Vec3
  normal: Vec3
  up: Vec3
  across: Vec3
  /**
   * An opening's rectangle on this slope: `[s0, s1, t0, t1, reach]`. `reach`: how much further down the slope the
   * opening lies at a depth of one metre under the plane — 0 for a hole cut square to the roof (a rooflight), the
   * pitch's tangent for one cut plumb (a stack passes straight down).
   */
  keepOuts: Array<[number, number, number, number, number]>
}

function slopesOf(roof: Roof, g: RoofGeometry, openings: readonly RoofOpening[]): Slope[] {
  if (g.kind !== 'GABLE' || g.slope <= 0) return []
  const alongX = roof.ridgeAxis === 'X'
  const c = g.covered
  const [sMin, sMax] = alongX ? [c.minX, c.maxX] : [c.minZ, c.maxZ]
  const [crossMin, crossMax] = alongX ? [c.minZ, c.maxZ] : [c.minX, c.maxX]
  const mid = (crossMin + crossMax) / 2
  const theta = (g.pitchDeg * Math.PI) / 180
  const cos = Math.cos(theta)
  const sin = Math.sin(theta)
  const half = (crossMax - crossMin) / 2
  const T = half / cos
  const world = (s: number, cross: number, y: number): Vec3 => (alongX ? v3(s, y, cross) : v3(cross, y, s))
  const out: Slope[] = []
  for (const dir of [1, -1] as const) {
    const edge = dir === 1 ? crossMin : crossMax
    const yEdge = alongX ? g.topAt(sMin, edge) : g.topAt(edge, sMin)
    const at = (s: number, t: number, o: number): Vec3 => world(s, edge + dir * (t * cos - o * sin), yEdge + t * sin + o * cos)
    const keepOuts: Slope['keepOuts'] = []
    for (const o of openings) {
      const f = o.footprint
      const [a0, a1] = alongX ? [f.minX, f.maxX] : [f.minZ, f.maxZ]
      const [b0, b1] = alongX ? [f.minZ, f.maxZ] : [f.minX, f.maxX]
      // the slope the opening's middle lies on
      if (((b0 + b1) / 2 - mid) * dir > 0) continue
      const t0 = Math.max(0, Math.min(Math.abs(b0 - edge), Math.abs(b1 - edge)) / cos)
      const t1 = Math.min(T, Math.max(Math.abs(b0 - edge), Math.abs(b1 - edge)) / cos)
      if (t1 - t0 > 1e-6 && a1 > sMin && a0 < sMax) keepOuts.push([a0, a1, t0, t1, o.cut === 'NORMAL_TO_ROOF' ? 0 : sin / cos])
    }
    out.push({
      sMin,
      sMax,
      T,
      tan: sin / cos,
      cos,
      at,
      normal: sub(at(0, 0, 1), at(0, 0, 0)),
      up: sub(at(0, 1, 0), at(0, 0, 0)),
      across: sub(at(1, 0, 0), at(0, 0, 0)),
      keepOuts,
    })
  }
  return out
}

/** A box on a slope: `s0..s1` across, `t0..t1` up, `o0..o1` off the plane. All six faces: one closed solid. */
function box(out: Triangle[], sl: Slope, s0: number, s1: number, t0: number, t1: number, o0: number, o1: number): boolean {
  if (s1 - s0 <= 1e-4 || t1 - t0 <= 1e-4 || o1 - o0 <= 1e-4) return false
  const p = sl.at
  const neg = (a: Vec3): Vec3 => v3(-a.x, -a.y, -a.z)
  quadOut(out, p(s0, t0, o1), p(s1, t0, o1), p(s1, t1, o1), p(s0, t1, o1), sl.normal)
  quadOut(out, p(s0, t0, o0), p(s1, t0, o0), p(s1, t1, o0), p(s0, t1, o0), neg(sl.normal))
  quadOut(out, p(s0, t0, o0), p(s1, t0, o0), p(s1, t0, o1), p(s0, t0, o1), neg(sl.up))
  quadOut(out, p(s0, t1, o0), p(s1, t1, o0), p(s1, t1, o1), p(s0, t1, o1), sl.up)
  quadOut(out, p(s0, t0, o0), p(s0, t1, o0), p(s0, t1, o1), p(s0, t0, o1), neg(sl.across))
  quadOut(out, p(s1, t0, o0), p(s1, t1, o0), p(s1, t1, o1), p(s1, t0, o1), sl.across)
  return true
}

/**
 * A profile (in its own 2D coordinates) carried from one end to the other: `at(u, v, end)` places a profile point at
 * either end. A closed solid: the two ends' caps and a face per profile edge, each wound outward.
 */
function profilePrism(out: Triangle[], profile: ReadonlyArray<readonly [number, number]>, at: (u: number, v: number, end: 0 | 1) => Vec3): void {
  const n = profile.length
  let area = 0
  for (let i = 0; i < n; i++) area += profile[i][0] * profile[(i + 1) % n][1] - profile[(i + 1) % n][0] * profile[i][1]
  const ccw = area > 0
  const tri = triangulatePolygon(profile.map(([u, v]) => ({ x: u, z: v })))
  if (!tri) return
  const A = profile.map(([u, v]) => at(u, v, 0))
  const B = profile.map(([u, v]) => at(u, v, 1))
  const mean = (ps: Vec3[]): Vec3 => v3(ps.reduce((a, p) => a + p.x, 0) / ps.length, ps.reduce((a, p) => a + p.y, 0) / ps.length, ps.reduce((a, p) => a + p.z, 0) / ps.length)
  const axis = sub(mean(B), mean(A))
  for (const [i, j, k] of tri) {
    triOut(out, A[i], A[j], A[k], v3(-axis.x, -axis.y, -axis.z))
    triOut(out, B[i], B[j], B[k], axis)
  }
  for (let i = 0; i < n; i++) {
    const j = (i + 1) % n
    const du = profile[j][0] - profile[i][0]
    const dv = profile[j][1] - profile[i][1]
    const len = Math.hypot(du, dv)
    if (len < 1e-9) continue
    const ou = ((ccw ? dv : -dv) / len) * 1e-3
    const ov = ((ccw ? -du : du) / len) * 1e-3
    const mu = (profile[i][0] + profile[j][0]) / 2
    const mv = (profile[i][1] + profile[j][1]) / 2
    quadOut(out, A[i], A[j], B[j], B[i], sub(at(mu + ou, mv + ov, 0), at(mu, mv, 0)))
  }
}

/** `[lo, hi]` without the stretches in [cuts]: what is left, in order, each at least `least` long. */
function without(lo: number, hi: number, cuts: Array<[number, number]>, least: number): Array<[number, number]> {
  let spans: Array<[number, number]> = [[lo, hi]]
  for (const [c0, c1] of cuts) spans = spans.flatMap(([a, b]): Array<[number, number]> => (c1 <= a || c0 >= b ? [[a, b]] : [[a, Math.min(b, c0)], [Math.max(a, c1), b]]))
  return spans.filter(([a, b]) => b - a >= least)
}

/** The members of [roof]'s module. Empty when the roof states none or is not a gable roof. */
export function compileRoofAssembly(roof: Roof, g: RoofGeometry, openings: readonly RoofOpening[] = []): RoofAssemblyMeshes {
  const meshes: RoofAssemblyMeshes = { rafters: [], battens: [], flashing: [], count: { rafters: 0, trimmers: 0, battens: 0, verges: 0, ridges: 0 } }
  const a = roof.assembly
  if (!a) return meshes
  const m = ROOF_INSERT_CLEAR_M
  for (const sl of slopesOf(roof, g, openings)) {
    const width = sl.sMax - sl.sMin
    if (width < 0.5 || sl.T < 0.5) continue

    // rafters: evenly fitted about `spacing` apart, up the whole slope, stopped at every opening they would cross
    const lines = Math.max(1, Math.round(width / a.rafter.spacing))
    const pitch = width / lines
    const half = a.rafter.width / 2
    const centres = Array.from({ length: lines }, (_, k) => sl.sMin + pitch * (k + 0.5))
    // a rafter hangs `depth` under the plane: under a plumb hole it stops that much sooner on the way up
    const below = (k: Slope['keepOuts'][number]): number => k[2] - m - k[4] * a.rafter.depth
    const cutsAt = (c: number): Array<[number, number]> => sl.keepOuts.filter((k) => k[0] - m < c + half && k[1] + m > c - half).map((k): [number, number] => [below(k), k[3] + m])
    for (const c of centres) {
      for (const [t0, t1] of without(0.03, sl.T - 0.02, cutsAt(c), 0.2)) if (box(meshes.rafters, sl, c - half, c + half, t0, t1, -a.rafter.depth, 0)) meshes.count.rafters++
    }
    // trimmers: above and below an opening, between the whole rafters either side of it
    for (const k of sl.keepOuts) {
      const whole = centres.filter((c) => cutsAt(c).every(([c0, c1]) => c1 <= below(k) - a.rafter.width || c0 >= k[3] + m + a.rafter.width))
      const left = Math.max(...whole.filter((c) => c + half <= k[0] - m), -Infinity)
      const right = Math.min(...whole.filter((c) => c - half >= k[1] + m), Infinity)
      if (!Number.isFinite(left) || !Number.isFinite(right)) continue
      for (const [t0, t1] of [[below(k) - a.rafter.width, below(k)], [k[3] + m, k[3] + m + a.rafter.width]] as const) {
        if (t0 < 0.03 || t1 > sl.T - 0.02) continue
        // v1423: a trimmer stops at the next opening it would run across, as a rafter does
        for (const [s0, s1] of without(left + half, right - half, sl.keepOuts.filter((o) => o !== k && below(o) < t1 && o[3] + m > t0).map((o): [number, number] => [o[0] - m, o[1] + m]), 0.05)) if (box(meshes.rafters, sl, s0, s1, t0, t1, -a.rafter.depth, 0)) meshes.count.trimmers++
      }
    }

    // battens: one under the head of every course, across the slope, short of its sides and of every opening
    const rows = Math.max(1, Math.ceil(sl.T / a.covering.exposure - 1e-9))
    const gauge = sl.T / rows
    const laid = new Set<number>()
    for (let row = 0; row < rows; row++) {
      const top = Math.min(row * gauge + a.covering.length, sl.T) - ROOF_BATTEN_UNDER_HEAD_M
      const bottom = top - a.batten.width
      const key = Math.round(top * 1000)
      if (bottom <= 0 || laid.has(key)) continue
      laid.add(key)
      const cuts = sl.keepOuts.filter((k) => k[2] - m < top && k[3] + m > bottom).map((k): [number, number] => [k[0] - m, k[1] + m])
      for (const [s0, s1] of without(sl.sMin + ROOF_BATTEN_END_M, sl.sMax - ROOF_BATTEN_END_M, cuts, 0.05)) if (box(meshes.battens, sl, s0, s1, bottom, top, 0, a.batten.height)) meshes.count.battens++
    }

    const over = a.batten.height + ROOF_COVERING_DEPTH_M
    const th = ROOF_SHEET_M
    // a verge flashing along each end: a Γ over the covering's ends and down the gable's face, its ends PLUMB — at
    // the eave in the plane ROOF_FLASHING_CLEAR_M outside the eave's own, at the ridge in the ridge's
    if (a.verge) {
      for (const outward of [-1, 1] as const) {
        const end = outward === -1 ? sl.sMin : sl.sMax
        const edge = end + outward * ROOF_FLASHING_CLEAR_M
        const inner = end - outward * a.verge.lap
        const profile: Array<[number, number]> = [
          [inner, over - 0.02],
          [inner, over],
          [edge, over],
          [edge, -a.verge.drop],
          [edge - outward * th, -a.verge.drop],
          [edge - outward * th, over - th],
        ]
        profilePrism(meshes.flashing, profile, (s, o, e) => sl.at(s, e === 0 ? o * sl.tan - ROOF_FLASHING_CLEAR_M / sl.cos : sl.T + o * sl.tan, o))
        meshes.count.verges++
      }
    }
    // the ridge capping: down this slope from the ridge's own plane, over the verge flashings' tops
    if (a.ridge) {
      const top = over + 0.004
      const foot = a.batten.height + 0.004
      const t0 = sl.T - a.ridge.lap
      const profile: Array<[number, number]> = [
        [t0, foot],
        [t0, top],
        [sl.T + top * sl.tan, top],
        [sl.T + (top - th) * sl.tan, top - th],
        [t0 + th, top - th],
        [t0 + th, foot],
      ]
      const s0 = sl.sMin - ROOF_FLASHING_CLEAR_M - 0.004
      const s1 = sl.sMax + ROOF_FLASHING_CLEAR_M + 0.004
      profilePrism(meshes.flashing, profile, (t, o, e) => sl.at(e === 0 ? s0 : s1, t, o))
      meshes.count.ridges++
    }
  }
  // v1423: the sheet under the tiles' ends along both eaves
  for (const sl of slopesOf(roof, g, [])) {
    const down = v3(-sl.up.x, 0, -sl.up.z)
    const l = Math.hypot(down.x, down.z) || 1
    const c = ROOF_FLASHING_CLEAR_M
    if (sl.sMax - sl.sMin >= 0.5 && edgeSheet(meshes.flashing, sl.at(sl.sMin - c, 0, 0), sl.at(sl.sMax + c, 0, 0), { x: down.x / l, z: down.z / l }, (p) => g.topAt(p.x, p.z), 0.06, ROOF_EAVE_DROP_M, c, 0.013)) meshes.count.edges = (meshes.count.edges ?? 0) + 1
  }
  // v1423: the strip of sheet round every stack through it
  const alongX = roof.ridgeAxis === 'X'
  const c = g.covered
  const mid = alongX ? (c.minZ + c.maxZ) / 2 : (c.minX + c.maxX) / 2
  const cos = Math.cos((g.pitchDeg * Math.PI) / 180)
  if (g.kind === 'GABLE' && g.slope > 0) for (const o of openings) {
    if (o.kind !== 'PENETRATION') continue
    const on: SurfaceAt = (p) => {
      if (p.x < c.minX || p.x > c.maxX || p.z < c.minZ || p.z > c.maxZ) return undefined
      const side = (alongX ? p.z : p.x) < mid ? -1 : 1
      return { key: String(side), y: g.topAt(p.x, p.z), cos, down: alongX ? { x: 0, z: side } : { x: side, z: 0 } }
    }
    if (stackUpstand(meshes.flashing, o.footprint, on, a.batten.height + ROOF_COVERING_DEPTH_M + 0.004)) meshes.count.upstands = (meshes.count.upstands ?? 0) + 1
  }
  return meshes
}

// ---------------------------------------------------------------------------
// Stage R: the module of a roof of PLANES (a ROOF assembly), plane by plane
// ---------------------------------------------------------------------------

/** A plane's own frame: `s` across its fall, `t` up it from its lowest edge (both metres in the plane), `o` off it. */
type PlaneFrame = {
  plane: RoofPlane
  tan: number
  sin: number
  cos: number
  /** Plan point → (s, t). */
  st(p: { x: number; z: number }): P2
  at(s: number, t: number, o: number): Vec3
  normal: Vec3
  /** The plane's outline in (s, t), counter-clockwise. */
  poly: P2[]
  T: number
}

type P2 = { s: number; t: number }

function planeFrame(plane: RoofPlane): PlaneFrame | undefined {
  const d = plane.downslope
  const dl = Math.hypot(d.x, d.z)
  if (dl < 1e-9) return undefined
  const dn = { x: d.x / dl, z: d.z / dl }
  const a = { x: -dn.z, z: dn.x }
  const theta = (plane.pitchDeg * Math.PI) / 180
  const cos = Math.cos(theta)
  const sin = Math.sin(theta)
  const D = plane.datum
  // horizontal distance up the fall from the datum's line
  const up = (p: { x: number; z: number }): number => -((p.x - D.x) * dn.x + (p.z - D.z) * dn.z)
  const tE = Math.min(...plane.boundary.map(up))
  const y0 = D.y + (sin / cos) * tE
  const st = (p: { x: number; z: number }): P2 => ({ s: (p.x - D.x) * a.x + (p.z - D.z) * a.z, t: (up(p) - tE) / cos })
  const at = (s: number, t: number, o: number): Vec3 => {
    const h = tE + t * cos - o * sin
    return v3(D.x + a.x * s - dn.x * h, y0 + t * sin + o * cos, D.z + a.z * s - dn.z * h)
  }
  let poly = plane.boundary.map(st)
  let area = 0
  for (let i = 0; i < poly.length; i++) area += poly[i].s * poly[(i + 1) % poly.length].t - poly[(i + 1) % poly.length].s * poly[i].t
  if (area < 0) poly = [...poly].reverse()
  return { plane, tan: sin / cos, sin, cos, st, at, normal: sub(at(0, 0, 1), at(0, 0, 0)), poly, T: Math.max(...poly.map((p) => p.t)) }
}

/** A convex polygon of (s, t) cut to `ks·s + kt·t ≥ c` (Sutherland–Hodgman; convex in, convex out). */
function clipConvex(poly: readonly P2[], ks: number, kt: number, c: number): P2[] {
  const out: P2[] = []
  for (let i = 0; i < poly.length; i++) {
    const p = poly[i]
    const q = poly[(i + 1) % poly.length]
    const fp = ks * p.s + kt * p.t - c
    const fq = ks * q.s + kt * q.t - c
    if (fp >= -1e-12) out.push(p)
    if ((fp > 1e-12 && fq < -1e-12) || (fp < -1e-12 && fq > 1e-12)) {
      const k = fp / (fp - fq)
      out.push({ s: p.s + (q.s - p.s) * k, t: p.t + (q.t - p.t) * k })
    }
  }
  const d = out.filter((p, i) => Math.hypot(p.s - out[(i + out.length - 1) % out.length].s, p.t - out[(i + out.length - 1) % out.length].t) > 1e-9)
  return d.length >= 3 ? d : []
}

/** A polygon of (s, t) without corners on a straight run or repeated (a prism's faces need none). */
function simplify(poly: readonly P2[]): P2[] {
  let v = poly.filter((p, i) => Math.hypot(p.s - poly[(i + poly.length - 1) % poly.length].s, p.t - poly[(i + poly.length - 1) % poly.length].t) > 1e-9)
  for (let changed = true; changed && v.length > 3; ) {
    changed = false
    for (let i = 0; i < v.length; i++) {
      const [a, q, b] = [v[(i + v.length - 1) % v.length], v[i], v[(i + 1) % v.length]]
      const cr = (q.s - a.s) * (b.t - q.t) - (q.t - a.t) * (b.s - q.s)
      if (Math.abs(cr) <= 1e-10 * Math.max(1, Math.hypot(b.s - a.s, b.t - a.t))) {
        v = v.filter((_, k) => k !== i)
        changed = true
        break
      }
    }
  }
  return v
}

const isConvex = (poly: readonly P2[]): boolean => {
  for (let i = 0; i < poly.length; i++) {
    const [a, q, b] = [poly[(i + poly.length - 1) % poly.length], poly[i], poly[(i + 1) % poly.length]]
    if ((q.s - a.s) * (b.t - q.t) - (q.t - a.t) * (b.s - q.s) < -1e-10) return false
  }
  return true
}

/**
 * The part of a simple polygon between two lines of one axis (`lo ≤ s ≤ hi`, or of `t`), as convex pieces: the band
 * is cut at every corner inside it, between two cuts the polygon's edges that cross the slab are paired in order
 * (even-odd), and a piece runs on across a cut as long as it stays convex (so a member is one solid where the outline
 * only bends under it). Exact for any simple outline — a plane notched at a valley, two valleys meeting at an apex.
 */
function bandPieces(poly: readonly P2[], axis: 's' | 't', lo: number, hi: number): P2[][] {
  const u = (p: P2): number => (axis === 's' ? p.s : p.t)
  const w = (p: P2): number => (axis === 's' ? p.t : p.s)
  const mk = (uu: number, ww: number): P2 => (axis === 's' ? { s: uu, t: ww } : { s: ww, t: uu })
  const events = [...new Set([lo, hi, ...poly.map(u).filter((x) => x > lo + 1e-9 && x < hi - 1e-9)])].sort((x, y) => x - y)
  type Run = { bottom: P2[]; top: P2[] }
  const done: Run[] = []
  let open: Run[] = []
  const closed = (r: Run): P2[] => {
    const ring = [...r.bottom, ...[...r.top].reverse()]
    const area = ring.reduce((acc, p, j) => acc + p.s * ring[(j + 1) % ring.length].t - ring[(j + 1) % ring.length].s * p.t, 0)
    return simplify(area > 0 ? ring : [...ring].reverse())
  }
  for (let k = 0; k + 1 < events.length; k++) {
    const e0 = events[k]
    const e1 = events[k + 1]
    if (e1 - e0 <= 1e-9) continue
    const mid = (e0 + e1) / 2
    const crossing: Array<{ w0: number; w1: number; wm: number }> = []
    for (let i = 0; i < poly.length; i++) {
      const p = poly[i]
      const q = poly[(i + 1) % poly.length]
      const [a, b] = u(p) <= u(q) ? [p, q] : [q, p]
      if (u(b) - u(a) <= 1e-12 || u(a) > e0 + 1e-9 || u(b) < e1 - 1e-9) continue
      const wAt = (x: number): number => w(a) + ((w(b) - w(a)) * (x - u(a))) / (u(b) - u(a))
      crossing.push({ w0: wAt(e0), w1: wAt(e1), wm: wAt(mid) })
    }
    crossing.sort((x, y) => x.wm - y.wm)
    const next: Run[] = []
    for (let i = 0; i + 1 < crossing.length; i += 2) {
      const [b, t] = [crossing[i], crossing[i + 1]]
      const fresh: Run = { bottom: [mk(e0, b.w0), mk(e1, b.w1)], top: [mk(e0, t.w0), mk(e1, t.w1)] }
      // run on the open piece this one continues (its right side is this one's left side), while it stays convex
      const j = open.findIndex((r) => {
        const rb = r.bottom[r.bottom.length - 1]
        const rt = r.top[r.top.length - 1]
        return Math.abs(u(rb) - e0) <= 1e-9 && Math.abs(w(rb) - b.w0) <= 1e-9 && Math.abs(w(rt) - t.w0) <= 1e-9
      })
      if (j >= 0) {
        const r = open[j]
        const merged: Run = { bottom: [...r.bottom, fresh.bottom[1]], top: [...r.top, fresh.top[1]] }
        open = open.filter((_, k2) => k2 !== j)
        if (isConvex(closed(merged))) {
          next.push(merged)
          continue
        }
        done.push(r)
      }
      next.push(fresh)
    }
    done.push(...open)
    open = next
  }
  done.push(...open)
  return done.map(closed).filter((x) => x.length >= 3)
}

/** Is (s, t) on the polygon (inside or on its edge)? */
const onPoly = (poly: readonly P2[], q: P2): boolean => bandPieces(poly, 's', q.s - 1e-4, q.s + 1e-4).some((x) => Math.min(...x.map((p) => p.t)) <= q.t + 1e-9 && Math.max(...x.map((p) => p.t)) >= q.t - 1e-9)

/** A convex footprint of (s, t) carried from `o0` to `o1` off the plane: one closed solid. */
function prism(out: Triangle[], f: PlaneFrame, footprint: readonly P2[], o0: number, o1: number): boolean {
  const poly = simplify(footprint)
  if (poly.length < 3 || o1 - o0 <= 1e-4) return false
  const top = poly.map((p) => f.at(p.s, p.t, o1))
  const bot = poly.map((p) => f.at(p.s, p.t, o0))
  const n = f.normal
  const neg = (a: Vec3): Vec3 => v3(-a.x, -a.y, -a.z)
  for (let i = 1; i + 1 < poly.length; i++) {
    triOut(out, top[0], top[i], top[i + 1], n)
    triOut(out, bot[0], bot[i], bot[i + 1], neg(n))
  }
  const c = poly.reduce((acc, p) => ({ s: acc.s + p.s / poly.length, t: acc.t + p.t / poly.length }), { s: 0, t: 0 })
  for (let i = 0; i < poly.length; i++) {
    const j = (i + 1) % poly.length
    const m = { s: (poly[i].s + poly[j].s) / 2, t: (poly[i].t + poly[j].t) / 2 }
    quadOut(out, bot[i], bot[j], top[j], top[i], sub(f.at(m.s, m.t, 0), f.at(c.s, c.t, 0)))
  }
  return true
}

const extentOf = (poly: readonly P2[], axis: 's' | 't'): number => {
  const v = poly.map((p) => (axis === 's' ? p.s : p.t))
  return Math.max(...v) - Math.min(...v)
}

/** The profile of a sheet bent along a crease, for its ends. */
const CHEVRON = [{ x: -1, z: 1.2 }, { x: 0, z: 1 }, { x: 1, z: 1.2 }, { x: 1, z: 0.2 }, { x: 0, z: 0 }, { x: -1, z: 0.2 }]

const topOf = (p: RoofPlane, q: Plan): number => (p.pitchDeg === 0 ? p.datum.y : p.datum.y - Math.tan((p.pitchDeg * Math.PI) / 180) * ((q.x - p.datum.x) * p.downslope.x + (q.z - p.datum.z) * p.downslope.z))

function inside(poly: readonly Plan[], p: Plan): boolean {
  let c = false
  for (let i = 0, j = poly.length - 1; i < poly.length; j = i++) {
    const [a, b] = [poly[i], poly[j]]
    if (a.z > p.z !== b.z > p.z && p.x < ((b.x - a.x) * (p.z - a.z)) / (b.z - a.z) + a.x) c = !c
  }
  return c
}

type SurfaceAt = (p: Plan) => { key: string; y: number; cos: number; down: Plan } | undefined

/** The strip round a stack, over as many slopes as it stands on: a corner is added where a ridge passes under a side. */
function stackUpstand(out: Triangle[], r: { minX: number; maxX: number; minZ: number; maxZ: number }, surfaceAt: SurfaceAt, over: number): boolean {
  // the wall on the right of the line: clockwise seen with x right and z up
  const box: Plan[] = [{ x: r.minX, z: r.minZ }, { x: r.minX, z: r.maxZ }, { x: r.maxX, z: r.maxZ }, { x: r.maxX, z: r.minZ }]
  const corners: Plan[] = []
  for (let i = 0; i < 4; i++) {
    const [a, b] = [box[i], box[(i + 1) % 4]]
    const sa = surfaceAt(a)
    const sb = surfaceAt(b)
    if (!sa || !sb) return false
    corners.push(a)
    if (sa.key === sb.key) continue
    let [lo, hi] = [0, 1]
    const at = (k: number): Plan => ({ x: a.x + (b.x - a.x) * k, z: a.z + (b.z - a.z) * k })
    for (let n = 0; n < 30; n++) { const k = (lo + hi) / 2; if (surfaceAt(at(k))?.key === sa.key) lo = k; else hi = k }
    corners.push(at((lo + hi) / 2))
  }
  const reach = corners.map((c, i) => {
    const n = corners[(i + 1) % corners.length]
    const m = { x: (c.x + n.x) / 2, z: (c.z + n.z) / 2 }
    const l = Math.hypot(n.x - c.x, n.z - c.z) || 1
    const s = surfaceAt(m)
    return s && (-(n.z - c.z) / l) * s.down.x + ((n.x - c.x) / l) * s.down.z > 0.5 ? UPSTAND_APRON_M * s.cos : UPSTAND_SIDE_M
  })
  const first = surfaceAt(corners[0])!
  let last = first
  return upstandFlashing(out, { corners, reach, closed: true, over, surface: (p) => { const s = surfaceAt(p) ?? last; last = s; return { y: s.y, cos: s.cos } } })
}

/** v1423: a dormer as its roof sees it: the hole it stands in, the slope it is cut in, its own planes. */
export type DormerJoint = {
  outline: readonly Plan[]
  host: RoofPlane
  planes: readonly RoofPlane[]
  edges: readonly RoofEdge[]
  /** World height of the lowest opening in its front; the apron stops under it. */
  sillY?: number
}

/**
 * v1423: a dormer's joints with the slope it stands in, from its hole's outline alone: the strip down each cheek and
 * across the front — an apron there — its corners mitred, dying into the valley's channel at the top; and the sheet over
 * its own roof's eaves (a flat one: all its free edges), which closes the tiles' ends over the cheeks.
 */
function dormerFlashing(meshes: RoofAssemblyMeshes, d: DormerJoint, a: RoofAssembly, over: number): void {
  const down = d.host.downslope
  const fall = (p: Plan): number => p.x * down.x + p.z * down.z
  const n = d.outline.length
  // the front: the outline's lowest level edge
  let f = -1
  for (let i = 0; i < n; i++) {
    const [p, q] = [d.outline[i], d.outline[(i + 1) % n]]
    if (Math.abs(fall(p) - fall(q)) < 1e-3 && Math.hypot(q.x - p.x, q.z - p.z) > 0.1 && (f < 0 || fall(p) > fall(d.outline[f]) + 1e-3)) f = i
  }
  if (f < 0) return
  let ring = [d.outline[(f + n - 1) % n], d.outline[f], d.outline[(f + 1) % n], d.outline[(f + 2) % n]]
  // the wall on the right of the line: the front runs so that its left is down the slope
  const left = { x: -(ring[2].z - ring[1].z), z: ring[2].x - ring[1].x }
  if (left.x * down.x + left.z * down.z < 0) ring = ring.reverse()
  const cos = Math.cos((d.host.pitchDeg * Math.PI) / 180)
  const lies = over + 0.004
  const mid = { x: (ring[1].x + ring[2].x) / 2 - down.x * 0.05, z: (ring[1].z + ring[2].z) / 2 - down.z * 0.05 }
  const host = (p: Plan): number => topOf(d.host, p)
  /** What is over a cheek: the dormer roof's own edge, just inside the outline. */
  const roofOver = (p: Plan): number => {
    const l = Math.hypot(mid.x - p.x, mid.z - p.z) || 1
    const side = { x: down.z, z: -down.x }
    const to = (mid.x - p.x) * side.x + (mid.z - p.z) * side.z
    const q = l < 1e-6 ? p : { x: p.x + side.x * Math.sign(to) * 0.02, z: p.z + side.z * Math.sign(to) * 0.02 }
    const plane = d.planes.find((x) => inside(x.boundary, q)) ?? d.planes[0]
    return topOf(plane, p)
  }
  const cheek = (foot: Plan, corner: Plan): UpstandCorner[] => {
    const L = Math.hypot(corner.x - foot.x, corner.z - foot.z)
    if (L < 0.12) return []
    const at = (k: number): Plan => ({ x: foot.x + ((corner.x - foot.x) / L) * k, z: foot.z + ((corner.z - foot.z) / L) * k })
    const room = (k: number): number => roofOver(at(k)) - host(at(k)) - (lies + 0.1) / cos
    const list: UpstandCorner[] = [{ ...at(-0.09), lies: a.batten.height + ROOF_SHEET_M + 0.003, top: -Infinity }, { ...at(0.02), top: roofOver(at(0.02)) }]
    // where the cheek has grown tall enough for the whole upstand
    const [r0, r1] = [room(0.03), room(L - 0.03)]
    if (r0 < 0 && r1 > 0) { const k = 0.03 + ((L - 0.06) * -r0) / (r1 - r0); list.push({ ...at(k), top: roofOver(at(k)) }) }
    return list
  }
  const under = Math.min(d.sillY !== undefined ? d.sillY - 0.012 : Infinity, ...d.planes.map((p) => topOf(p, ring[1]) - 0.05))
  const [l, r] = [cheek(ring[0], ring[1]), cheek(ring[3], ring[2]).reverse()]
  const corners: UpstandCorner[] = [...l, { ...ring[1], top: under }, { ...ring[2], top: under }, ...r]
  const reach = corners.map((_, i) => (i === l.length ? UPSTAND_APRON_M * cos : UPSTAND_SIDE_M))
  if (upstandFlashing(meshes.flashing, { corners, reach, closed: false, over: lies, surface: (p) => ({ y: host(p), cos }) })) meshes.count.upstands = (meshes.count.upstands ?? 0) + 1

  // a flat roof is sheet over its whole top: no tile lies on it
  for (const p of d.planes) {
    if (p.pitchDeg !== 0) continue
    const fr = planeFrame(p)
    if (fr && isConvex(fr.poly)) prism(meshes.flashing, fr, fr.poly, 0.001, 0.005)
  }

  // the dormer roof's own free edges
  for (const e of d.edges) {
    const plane = d.planes.find((p) => p.id === e.planeIds[0])
    if (!plane || e.planeIds.length !== 1) continue
    const flat = plane.pitchDeg === 0
    if (!(e.kind === 'EAVE' || (flat && (e.kind === 'BOUNDARY' || e.kind === 'VERGE')))) continue
    const L = Math.hypot(e.end.x - e.start.x, e.end.z - e.start.z)
    if (L < 0.05) continue
    const along = { x: (e.end.x - e.start.x) / L, z: (e.end.z - e.start.z) / L }
    let out = { x: -along.z, z: along.x }
    const m = { x: (e.start.x + e.end.x) / 2, z: (e.start.z + e.end.z) / 2 }
    if (inside(plane.boundary, { x: m.x + out.x * 0.01, z: m.z + out.z * 0.01 })) out = { x: -out.x, z: -out.z }
    // past a free end the sheet runs to the outside of the next edge's; it stops where the edge dies into the slope
    const clear = ROOF_FLASHING_CLEAR_M
    const ends = [[e.start, -1], [e.end, 1]].map(([p, s]) => {
      const q = p as { x: number; y: number; z: number }
      const free = Math.abs(host(q) - q.y) > 0.02 ? clear * (s as number) : 0
      return v3(q.x + along.x * free, q.y, q.z + along.z * free)
    })
    if (edgeSheet(meshes.flashing, ends[0], ends[1], out, (p) => topOf(plane, p), flat ? 0.1 : 0.06, a.verge?.drop ?? 0.13, clear, flat ? 0.006 : 0.013)) meshes.count.edges = (meshes.count.edges ?? 0) + 1
  }
}

const unit = (a: Vec3): Vec3 => {
  const l = Math.hypot(a.x, a.y, a.z) || 1
  return v3(a.x / l, a.y / l, a.z / l)
}

export type PlaneRoofModuleInput = {
  planes: readonly RoofPlane[]
  /** The roof's edges (its assembly's): verges take a flashing, ridges a capping, valleys a sheet. */
  edges: readonly RoofEdge[]
  module: RoofAssembly
  /** Roof openings on its planes: the module's inserts. */
  openings?: readonly RoofOpening[]
  /** The stacks through it (chimneys' plan boxes): rafters and battens stop at them, as at a plumb hole. */
  stacks?: ReadonlyArray<{ minX: number; maxX: number; minZ: number; maxZ: number }>
  /** v1423: the dormers standing in it, for their joints. */
  dormers?: readonly DormerJoint[]
}

/**
 * Stage R: the members of a roof stated as PLANES, laid plane by plane from each plane's own polygon — what
 * `compileRoofAssembly` lays on a rectangle gable, generalised:
 *
 *   - RAFTERS evenly fitted about `spacing` apart across each plane, each running up the plane as far as its polygon
 *     goes — a jack rafter is cut along the valley it meets — stopped at every insert (roof opening, stack), with
 *     trimmers above and below an insert between the whole rafters either side;
 *   - BATTENS under the head of every course, the course gauge dividing the plane's own eave-to-top run exactly,
 *     clipped to its polygon (at a valley a batten ends on the valley line), short of its verges and of every insert;
 *   - a VERGE FLASHING along each verge, its ends plumb (at the eave outside the eave's plane, at the top in the plane
 *     of the ridge it reaches);
 *   - a RIDGE CAPPING down each slope of each ridge, over the verge flashings where the ridge ends at a verge;
 *   - a VALLEY SHEET along each valley, `lap` up both slopes from the crease, on the battens;
 *   - v1423: an UPSTAND strip round every stack and dormer, and a sheet over a dormer roof's eaves.
 *
 * Every member is a closed solid of its own; the planes' plates are not changed. A rectangle gable stated as a
 * legacy roof keeps `compileRoofAssembly`, byte for byte.
 */
export function compilePlaneRoofAssembly(input: PlaneRoofModuleInput): RoofAssemblyMeshes {
  const meshes: RoofAssemblyMeshes = { rafters: [], battens: [], flashing: [], count: { rafters: 0, trimmers: 0, battens: 0, verges: 0, ridges: 0 } }
  const a = input.module
  const m = ROOF_INSERT_CLEAR_M
  const frames = new Map<string, PlaneFrame>()
  for (const p of input.planes) {
    const f = planeFrame(p)
    if (f) frames.set(p.id, f)
  }
  const over = a.batten.height + ROOF_COVERING_DEPTH_M
  const th = ROOF_SHEET_M
  for (const f of frames.values()) {
    // a flat plane is a slope's neighbour in a valley, never tiled
    if (f.plane.pitchDeg <= 0) continue
    const sMin = Math.min(...f.poly.map((p) => p.s))
    const sMax = Math.max(...f.poly.map((p) => p.s))
    const width = sMax - sMin
    if (width < 0.5 || f.T < 0.5) continue
    // the inserts on this plane, as (s0, s1, t0, t1, reach) — reach as in the gable's module
    const keepOuts: Array<[number, number, number, number, number]> = []
    const rectOn = (r: { minX: number; maxX: number; minZ: number; maxZ: number }, reach: number): void => {
      const cs = [{ x: r.minX, z: r.minZ }, { x: r.maxX, z: r.minZ }, { x: r.maxX, z: r.maxZ }, { x: r.minX, z: r.maxZ }].map(f.st)
      const k: [number, number, number, number, number] = [Math.min(...cs.map((c) => c.s)), Math.max(...cs.map((c) => c.s)), Math.max(0, Math.min(...cs.map((c) => c.t))), Math.min(f.T, Math.max(...cs.map((c) => c.t))), reach]
      // on this plane: its middle on the plane's polygon
      if (k[3] - k[2] > 1e-6 && onPoly(f.poly, { s: (k[0] + k[1]) / 2, t: (k[2] + k[3]) / 2 })) keepOuts.push(k)
    }
    for (const o of input.openings ?? []) if (o.roofId === f.plane.id) rectOn(o.footprint, o.cut === 'NORMAL_TO_ROOF' ? 0 : f.tan)
    for (const st of input.stacks ?? []) rectOn(st, f.tan)

    // rafters
    const lines = Math.max(1, Math.round(width / a.rafter.spacing))
    const pitch = width / lines
    const half = a.rafter.width / 2
    const centres = Array.from({ length: lines }, (_, k) => sMin + pitch * (k + 0.5))
    const below = (k: (typeof keepOuts)[number]): number => k[2] - m - k[4] * a.rafter.depth
    const cutsAt = (c: number): Array<[number, number]> => keepOuts.filter((k) => k[0] - m < c + half && k[1] + m > c - half).map((k): [number, number] => [below(k), k[3] + m])
    for (const c of centres) {
      for (const q of bandPieces(f.poly, 's', c - half, c + half)) {
        let pieces = [clipConvex(clipConvex(q, 0, 1, 0.03), 0, -1, -(f.T - 0.02))].filter((x) => x.length >= 3)
        for (const [c0, c1] of cutsAt(c)) pieces = pieces.flatMap((x) => [clipConvex(x, 0, -1, -c0), clipConvex(x, 0, 1, c1)]).filter((x) => x.length >= 3)
        for (const x of pieces) if (extentOf(x, 't') >= 0.2 && prism(meshes.rafters, f, x, -a.rafter.depth, 0)) meshes.count.rafters++
      }
    }
    // trimmers: above and below an insert, between the whole rafters either side of it
    for (const k of keepOuts) {
      const whole = centres.filter((c) => cutsAt(c).every(([c0, c1]) => c1 <= below(k) - a.rafter.width || c0 >= k[3] + m + a.rafter.width))
      const left = Math.max(...whole.filter((c) => c + half <= k[0] - m), -Infinity)
      const right = Math.min(...whole.filter((c) => c - half >= k[1] + m), Infinity)
      if (!Number.isFinite(left) || !Number.isFinite(right)) continue
      for (const [t0, t1] of [[below(k) - a.rafter.width, below(k)], [k[3] + m, k[3] + m + a.rafter.width]] as const) {
        if (t0 < 0.03 || t1 > f.T - 0.02) continue
        for (const q of bandPieces(f.poly, 't', t0, t1)) {
          const x = clipConvex(clipConvex(q, 1, 0, left + half), -1, 0, -(right - half))
          // v1423: a trimmer stops at the next insert it would run across (a dormer's ran through the rooflight beside it)
          let pieces = [x].filter((y) => y.length >= 3)
          for (const o of keepOuts) if (o !== k && below(o) < t1 && o[3] + m > t0) pieces = pieces.flatMap((y) => [clipConvex(y, -1, 0, -(o[0] - m)), clipConvex(y, 1, 0, o[1] + m)]).filter((y) => y.length >= 3)
          for (const y of pieces) if (extentOf(y, 's') >= 0.05 && prism(meshes.rafters, f, y, -a.rafter.depth, 0)) meshes.count.trimmers++
        }
      }
    }

    // battens, short of the verges (each verge is a line of constant s) and of every insert
    const verges = input.edges.filter((e) => e.kind === 'VERGE' && e.planeIds[0] === f.plane.id).map((e) => ({ a: f.st(e.start), b: f.st(e.end) }))
    const cs = f.poly.reduce((acc, p) => acc + p.s / f.poly.length, 0)
    const rows = Math.max(1, Math.ceil(f.T / a.covering.exposure - 1e-9))
    const gauge = f.T / rows
    const laid = new Set<number>()
    for (let row = 0; row < rows; row++) {
      const top = Math.min(row * gauge + a.covering.length, f.T) - ROOF_BATTEN_UNDER_HEAD_M
      const bottom = top - a.batten.width
      const key = Math.round(top * 1000)
      if (bottom <= 0 || laid.has(key)) continue
      laid.add(key)
      const cuts = keepOuts.filter((k) => k[2] - m < top && k[3] + m > bottom).map((k): [number, number] => [k[0] - m, k[1] + m])
      for (const q of bandPieces(f.poly, 't', bottom, top)) {
        let x = q
        for (const v of verges) {
          if (Math.max(v.a.t, v.b.t) < bottom || Math.min(v.a.t, v.b.t) > top) continue
          const sv = (v.a.s + v.b.s) / 2
          x = sv > cs ? clipConvex(x, -1, 0, -(sv - ROOF_BATTEN_END_M)) : clipConvex(x, 1, 0, sv + ROOF_BATTEN_END_M)
          if (x.length < 3) break
        }
        let pieces = x.length >= 3 ? [x] : []
        for (const [c0, c1] of cuts) pieces = pieces.flatMap((y) => [clipConvex(y, -1, 0, -c0), clipConvex(y, 1, 0, c1)]).filter((y) => y.length >= 3)
        for (const y of pieces) if (extentOf(y, 's') >= 0.05 && prism(meshes.battens, f, y, 0, a.batten.height)) meshes.count.battens++
      }
    }

    // verge flashings: a Γ over the covering's ends and down the gable's face, plumb at both ends
    if (a.verge) {
      for (const v of verges) {
        const [lo, hi] = v.a.t <= v.b.t ? [v.a, v.b] : [v.b, v.a]
        if (hi.t - lo.t < 0.3 || Math.abs(hi.s - lo.s) > 0.01) continue
        const end = (lo.s + hi.s) / 2
        const outward = end > cs ? 1 : -1
        const edge = end + outward * ROOF_FLASHING_CLEAR_M
        const inner = end - outward * a.verge.lap
        const profile: Array<[number, number]> = [
          [inner, over - 0.02],
          [inner, over],
          [edge, over],
          [edge, -a.verge.drop],
          [edge - outward * th, -a.verge.drop],
          [edge - outward * th, over - th],
        ]
        const atEave = lo.t <= 1e-3
        profilePrism(meshes.flashing, profile, (s, o, e) => f.at(s, e === 0 ? lo.t + o * f.tan - (atEave ? ROOF_FLASHING_CLEAR_M / f.cos : 0) : hi.t + o * f.tan, o))
        meshes.count.verges++
      }
    }
  }

  // ridge cappings: down each slope from the ridge's own plane, over the verge flashings where the ridge meets a verge
  if (a.ridge) {
    const vergeEnds = input.edges.filter((e) => e.kind === 'VERGE').flatMap((e) => [e.start, e.end])
    const atVerge = (p: { x: number; z: number }): boolean => vergeEnds.some((q) => Math.hypot(q.x - p.x, q.z - p.z) <= 1e-3)
    const valleys = input.edges.filter((e) => e.kind === 'VALLEY')
    // v1423: a ridge that runs into a slope (a dormer's, a wing's) carries its capping on until it is under that slope's tiles
    const intoSlope = (p: { x: number; z: number }, own: readonly string[]): number => {
      for (const v of valleys) {
        if (![v.start, v.end].some((q) => Math.hypot(q.x - p.x, q.z - p.z) <= 1e-3)) continue
        const slope = v.planeIds.map((id) => frames.get(id)).find((f) => f && !own.includes(f.plane.id) && f.tan > 0.05)
        const f = frames.get(own[0])
        if (slope && f) return Math.min(0.4, (over + th + 0.004) / f.cos / slope.tan)
      }
      return 0
    }
    for (const e of input.edges) {
      if (e.kind !== 'RIDGE' || e.planeIds.length !== 2) continue
      // the bend of a rounded crown is no ridge: a capping on every fold of it would be
      const [ra, rb] = e.planeIds.map((id) => frames.get(id))
      if (ra && rb && dot(unit(ra.normal), unit(rb.normal)) > Math.cos((24 * Math.PI) / 180)) continue
      for (const id of e.planeIds) {
        const f = frames.get(id)
        if (!f) continue
        const pa = f.st(e.start)
        const pb = f.st(e.end)
        const tR = (pa.t + pb.t) / 2
        if (Math.abs(pa.t - pb.t) > 0.01 || Math.abs(pb.s - pa.s) < 0.2) continue
        const [s0p, s1p, e0, e1] = pa.s <= pb.s ? [pa.s, pb.s, e.start, e.end] : [pb.s, pa.s, e.end, e.start]
        const s0 = s0p - (atVerge(e0) ? ROOF_FLASHING_CLEAR_M + 0.004 : intoSlope(e0, e.planeIds))
        const s1 = s1p + (atVerge(e1) ? ROOF_FLASHING_CLEAR_M + 0.004 : intoSlope(e1, e.planeIds))
        const top = over + 0.004
        const foot = a.batten.height + 0.004
        const t0 = tR - a.ridge.lap
        const profile: Array<[number, number]> = [
          [t0, foot],
          [t0, top],
          [tR + top * f.tan, top],
          [tR + (top - th) * f.tan, top - th],
          [t0 + th, top - th],
          [t0 + th, foot],
        ]
        profilePrism(meshes.flashing, profile, (t, o, end) => f.at(end === 0 ? s0 : s1, t, o))
        meshes.count.ridges++
      }
    }
  }

  // stage H7: hip cappings — where two slopes meet in a sloping convex crease (a hip), the ridge's capping runs down it: an
  // inverted chevron lying on the covering of both slopes, lapping each by the ridge capping's own lap
  if (a.ridge) {
    const o0 = over + 0.004
    const o1 = over + 0.004 + th
    const lap = a.ridge.lap
    for (const e of input.edges) {
      if (e.kind !== 'HIP' || e.planeIds.length !== 2) continue
      const fa = frames.get(e.planeIds[0])
      const fb = frames.get(e.planeIds[1])
      if (!fa || !fb) continue
      const P0 = v3(e.start.x, e.start.y, e.start.z)
      const P1 = v3(e.end.x, e.end.y, e.end.z)
      const dv = sub(P1, P0)
      if (Math.hypot(dv.x, dv.y, dv.z) < 0.3) continue
      const v = unit(dv)
      const mid = v3((P0.x + P1.x) / 2, (P0.y + P1.y) / 2, (P0.z + P1.z) / 2)
      const into = (f: PlaneFrame): Vec3 => {
        const w = unit(cross(unit(f.normal), v))
        return onPoly(f.poly, f.st({ x: mid.x + w.x * 0.05, z: mid.z + w.z * 0.05 })) ? w : v3(-w.x, -w.y, -w.z)
      }
      const wa = into(fa)
      const wb = into(fb)
      const na = unit(fa.normal)
      const nb = unit(fb.normal)
      const k = 1 / (1 + dot(na, nb))
      const bis = v3((na.x + nb.x) * k, (na.y + nb.y) * k, (na.z + nb.z) * k)
      const off = (P: Vec3, w: Vec3, n: Vec3, o: number): Vec3 => v3(P.x + w.x * lap + n.x * o, P.y + w.y * lap + n.y * o, P.z + w.z * lap + n.z * o)
      const ring = (P: Vec3): Vec3[] => [off(P, wa, na, o1), v3(P.x + bis.x * o1, P.y + bis.y * o1, P.z + bis.z * o1), off(P, wb, nb, o1), off(P, wb, nb, o0), v3(P.x + bis.x * o0, P.y + bis.y * o0, P.z + bis.z * o0), off(P, wa, na, o0)]
      sweep(meshes.flashing, CHEVRON, [ring(P0), ring(P1)])
      meshes.count.hips = (meshes.count.hips ?? 0) + 1
    }
  }

  // valley sheets: a chevron lying on both slopes along the crease, on the battens, under the tiles of both. Each wing's
  // ends are carried to the edge of the slope it lies on — down to its eave, up to the ridge — and where a slope runs on
  // past the crease's end (the main slope over a dormer's ridge) the wing runs on over it, so the two valleys' sheets meet
  if (a.valley) {
    const o0 = a.batten.height
    const o1 = a.batten.height + th
    const lap = a.valley.lap
    for (const e of input.edges) {
      if (e.kind !== 'VALLEY' || e.planeIds.length !== 2) continue
      const fa = frames.get(e.planeIds[0])
      const fb = frames.get(e.planeIds[1])
      if (!fa || !fb) continue
      const up = e.end.y >= e.start.y
      const P0 = up ? v3(e.start.x, e.start.y, e.start.z) : v3(e.end.x, e.end.y, e.end.z)
      const P1 = up ? v3(e.end.x, e.end.y, e.end.z) : v3(e.start.x, e.start.y, e.start.z)
      const dv = sub(P1, P0)
      if (Math.hypot(dv.x, dv.y, dv.z) < 0.05) continue
      const v = unit(dv)
      const level = Math.abs(v.y) < 1e-6
      // the direction square to the crease, in each plane, that rises out of the other: a slope a dormer stands in runs on
      // under it, so its outline cannot say which side is roof
      const into = (f: PlaneFrame, other: PlaneFrame): Vec3 => {
        const w = unit(cross(unit(f.normal), v))
        return dot(w, unit(other.normal)) > 0 ? w : v3(-w.x, -w.y, -w.z)
      }
      const na = unit(fa.normal)
      const nb = unit(fb.normal)
      const k = 1 / (1 + dot(na, nb))
      const bis = v3((na.x + nb.x) * k, (na.y + nb.y) * k, (na.z + nb.z) * k)
      const wing = (f: PlaneFrame, other: PlaneFrame): { at: (end: 0 | 1, o: number) => Vec3 } => {
        const w = into(f, other)
        const n = unit(f.normal)
        const slide = ([P0, P1] as const).map((P, end) => {
          const dir = end === 0 ? -1 : 1
          const on = (d: number): boolean => onPoly(f.poly, f.st({ x: P.x + w.x * lap + v.x * d * dir, z: P.z + w.z * lap + v.z * d * dir }))
          const step = 0.01
          let d = 0
          if (on(0)) {
            while (d < 3 * lap && on(d + step)) d += step
            // the slope runs on past the crease's end: over a ridge's end the wings of both valleys meet; at a foot the sheet ends
            return dir * (d >= 3 * lap - step ? (end === 1 && !level ? lap * 1.1 : 0) : d)
          }
          while (d > -3 * lap && !on(d)) d -= step
          return dir * Math.max(d, -Math.hypot(dv.x, dv.y, dv.z))
        })
        return { at: (end, o) => { const P = end === 0 ? P0 : P1; return v3(P.x + w.x * lap + v.x * slide[end] + n.x * o, P.y + w.y * lap + v.y * slide[end] + n.y * o, P.z + w.z * lap + v.z * slide[end] + n.z * o) } }
      }
      const [A, B] = [wing(fa, fb), wing(fb, fa)]
      const crease = (end: 0 | 1, o: number): Vec3 => { const P = end === 0 ? P0 : P1; return v3(P.x + bis.x * o, P.y + bis.y * o, P.z + bis.z * o) }
      sweep(meshes.flashing, CHEVRON, ([0, 1] as const).map((end) => [A.at(end, o1), crease(end, o1), B.at(end, o1), B.at(end, o0), crease(end, o0), A.at(end, o0)]))
    }
  }

  // v1423: what stands through the slopes takes a strip of sheet round it
  const planeAt = (p: Plan, near?: RoofPlane): RoofPlane | undefined => (near && inside(near.boundary, p) ? near : input.planes.find((q) => q.pitchDeg > 0 && inside(q.boundary, p)))
  for (const st of input.stacks ?? []) {
    if (stackUpstand(meshes.flashing, st, (p) => { const q = planeAt(p); return q ? { key: q.id, y: topOf(q, p), cos: Math.cos((q.pitchDeg * Math.PI) / 180), down: q.downslope } : undefined }, over + 0.004)) meshes.count.upstands = (meshes.count.upstands ?? 0) + 1
  }
  for (const d of input.dormers ?? []) dormerFlashing(meshes, d, a, over)

  // v1423: the sheet under the tiles' ends along every eave of the roof's own (a dormer's come with its joints)
  const held = new Set((input.dormers ?? []).flatMap((d) => d.planes.map((p) => p.id)))
  const inValley = (p: Plan): boolean => input.edges.some((e) => e.kind === 'VALLEY' && [e.start, e.end].some((q) => Math.hypot(q.x - p.x, q.z - p.z) <= 1e-3))
  for (const e of input.edges) {
    if (e.kind !== 'EAVE' || e.planeIds.length !== 1 || held.has(e.planeIds[0])) continue
    const f = frames.get(e.planeIds[0])
    if (!f || f.plane.pitchDeg <= 0 || Math.abs(e.start.y - e.end.y) > 0.01) continue
    const L = Math.hypot(e.end.x - e.start.x, e.end.z - e.start.z)
    if (L < 0.05) continue
    const along = { x: (e.end.x - e.start.x) / L, z: (e.end.z - e.start.z) / L }
    const d = f.plane.downslope
    const out = Math.abs(along.x * d.x + along.z * d.z) < 1e-3 ? d : undefined
    if (!out) continue
    const end = (p: Vec3, s: number): Vec3 => { const k = inValley(p) ? 0 : ROOF_FLASHING_CLEAR_M * s; return v3(p.x + along.x * k, p.y, p.z + along.z * k) }
    if (edgeSheet(meshes.flashing, end(v3(e.start.x, e.start.y, e.start.z), -1), end(v3(e.end.x, e.end.y, e.end.z), 1), out, (p) => topOf(f.plane, p), 0.06, ROOF_EAVE_DROP_M, ROOF_FLASHING_CLEAR_M, 0.013)) meshes.count.edges = (meshes.count.edges ?? 0) + 1
  }
  return meshes
}
