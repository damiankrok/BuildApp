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
import { cross, dot, v3, type Triangle, type Vec3 } from './types.js'

/** How far a covering's top stands over its batten (a tile's own depth with its camber and lap): a display assumption. */
export const ROOF_COVERING_DEPTH_M = 0.052
/** The sheet's own thickness. */
export const ROOF_SHEET_M = 0.006
/** How far a verge flashing stands proud of the gable's face, and its end of the eave's. */
export const ROOF_FLASHING_CLEAR_M = 0.012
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
  count: { rafters: number; trimmers: number; battens: number; verges: number; ridges: number; /** stage H7: cappings down the hips (absent where the roof has none) */ hips?: number }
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
        if (box(meshes.rafters, sl, left + half, right - half, t0, t1, -a.rafter.depth, 0)) meshes.count.trimmers++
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
  if (plane.pitchDeg <= 0) return undefined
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

/** A closed prism between two rings of 3D points of one profile (`profile`: its own 2D outline, for the caps). */
function ringPrism(out: Triangle[], profile: Array<{ x: number; z: number }>, A: readonly Vec3[], B: readonly Vec3[]): void {
  const tri = triangulatePolygon(profile)
  if (!tri) return
  const mean = (ps: readonly Vec3[]): Vec3 => v3(ps.reduce((s, p) => s + p.x, 0) / ps.length, ps.reduce((s, p) => s + p.y, 0) / ps.length, ps.reduce((s, p) => s + p.z, 0) / ps.length)
  const axis = sub(mean(B), mean(A))
  for (const [i, j, k] of tri) {
    triOut(out, A[i], A[j], A[k], v3(-axis.x, -axis.y, -axis.z))
    triOut(out, B[i], B[j], B[k], axis)
  }
  const cA = mean(A)
  const al = dot(axis, axis) || 1
  for (let i = 0; i < A.length; i++) {
    const j = (i + 1) % A.length
    const away = sub(v3((A[i].x + A[j].x) / 2, (A[i].y + A[j].y) / 2, (A[i].z + A[j].z) / 2), cA)
    // outward: away from the profile's middle, square to the prism's axis
    const k = dot(away, axis) / al
    quadOut(out, A[i], A[j], B[j], B[i], v3(away.x - axis.x * k, away.y - axis.y * k, away.z - axis.z * k))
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
 *   - a VALLEY SHEET along each valley, `lap` up both slopes from the crease, on the battens.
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
          if (x.length >= 3 && prism(meshes.rafters, f, x, -a.rafter.depth, 0)) meshes.count.trimmers++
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
    for (const e of input.edges) {
      if (e.kind !== 'RIDGE' || e.planeIds.length !== 2) continue
      for (const id of e.planeIds) {
        const f = frames.get(id)
        if (!f) continue
        const pa = f.st(e.start)
        const pb = f.st(e.end)
        const tR = (pa.t + pb.t) / 2
        if (Math.abs(pa.t - pb.t) > 0.01 || Math.abs(pb.s - pa.s) < 0.2) continue
        const [s0p, s1p, e0, e1] = pa.s <= pb.s ? [pa.s, pb.s, e.start, e.end] : [pb.s, pa.s, e.end, e.start]
        const s0 = s0p - (atVerge(e0) ? ROOF_FLASHING_CLEAR_M + 0.004 : 0)
        const s1 = s1p + (atVerge(e1) ? ROOF_FLASHING_CLEAR_M + 0.004 : 0)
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
      ringPrism(meshes.flashing, [{ x: -1, z: 1.2 }, { x: 0, z: 1 }, { x: 1, z: 1.2 }, { x: 1, z: 0.2 }, { x: 0, z: 0 }, { x: -1, z: 0.2 }], ring(P0), ring(P1))
      meshes.count.hips = (meshes.count.hips ?? 0) + 1
    }
  }

  // valley sheets: a chevron lying on both slopes along the crease, on the battens
  if (a.valley) {
    const o0 = a.batten.height
    const o1 = a.batten.height + th
    const lap = a.valley.lap
    for (const e of input.edges) {
      if (e.kind !== 'VALLEY' || e.planeIds.length !== 2) continue
      const fa = frames.get(e.planeIds[0])
      const fb = frames.get(e.planeIds[1])
      if (!fa || !fb) continue
      const P0 = v3(e.start.x, e.start.y, e.start.z)
      const P1 = v3(e.end.x, e.end.y, e.end.z)
      const dv = sub(P1, P0)
      if (Math.hypot(dv.x, dv.y, dv.z) < 0.3) continue
      const v = unit(dv)
      const mid = v3((P0.x + P1.x) / 2, (P0.y + P1.y) / 2, (P0.z + P1.z) / 2)
      // the direction square to the crease, in each plane, that runs into that plane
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
      ringPrism(meshes.flashing, [{ x: -1, z: 1.2 }, { x: 0, z: 1 }, { x: 1, z: 1.2 }, { x: 1, z: 0.2 }, { x: 0, z: 0 }, { x: -1, z: 0.2 }], ring(P0), ring(P1))
    }
  }
  return meshes
}
