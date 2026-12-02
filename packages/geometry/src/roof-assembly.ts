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
import type { Roof, RoofOpening } from '@buildapp/model'
import { quadOut, triOut, triangulatePolygon } from './primitives.js'
import type { RoofGeometry } from './roof-compiler.js'
import { v3, type Triangle, type Vec3 } from './types.js'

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
  count: { rafters: number; trimmers: number; battens: number; verges: number; ridges: number }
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
