/**
 * What goes along when a roof changes: the walls under it end under it, the dormers and the rooflights stay where they
 * were on their slope, the chimneys keep standing as far out of it as they did, and nothing comes out through it.
 */
import { polygonBounds, pointInPolygonStrict, pointOnPolygonBoundary, rectToPolygon, roofCreaseLine, roofPlaneDrop, roofPlaneTopAt, type PlanRect, type RoofOpening, type RoofPlane, type Vec2, type Vec3, type Wall } from '@buildapp/model'
import { roofGeometry } from '@buildapp/geometry'
import type { Refusal } from './editor.js'
import { dormerPlanes, wallNormal } from './roof-net.js'
import { add2, clamp, dot2, drop, elevationOf, len2, put, r6, sub2, unit2, type Model } from './roof-kit.js'

// ---------------------------------------------------------------------------
// The covering over a point
// ---------------------------------------------------------------------------

export type Cover = { id: string; topAt(p: Vec2): number; underAt(p: Vec2): number; covers(p: Vec2): boolean; outline: Vec2[] }

const known = new WeakMap<Model['roofPlanes'], { roofs: Model['roofs']; assemblies: Model['assemblies']; levels: Model['levels']; list: Cover[] }>()

/** Every roof surface but the dormers' own: legacy roofs whole, roofs of planes plane by plane. */
export function covers(m: Model): Cover[] {
  const has = known.get(m.roofPlanes)
  if (has && has.roofs === m.roofs && has.assemblies === m.assemblies && has.levels === m.levels) return has.list
  const list = coversOf(m)
  known.set(m.roofPlanes, { roofs: m.roofs, assemblies: m.assemblies, levels: m.levels, list })
  return list
}

function coverOfPlane(p: RoofPlane): Cover {
  const b = polygonBounds(p.boundary)
  const drop = roofPlaneDrop(p)
  const inBox = (q: Vec2): boolean => q.x >= b.minX - 1e-6 && q.x <= b.maxX + 1e-6 && q.z >= b.minZ - 1e-6 && q.z <= b.maxZ + 1e-6
  return {
    id: p.id,
    topAt: (q) => roofPlaneTopAt(p, q.x, q.z),
    underAt: (q) => roofPlaneTopAt(p, q.x, q.z) - drop,
    covers: (q) => inBox(q) && (pointInPolygonStrict(q, p.boundary) || pointOnPolygonBoundary(q, p.boundary, 1e-6)),
    outline: p.boundary,
  }
}

function coversOf(m: Model): Cover[] {
  const dormers = dormerPlanes(m)
  return [
    ...m.roofPlanes
      .filter((p) => !dormers.has(p.id))
      .map(coverOfPlane),
    ...m.roofs.flatMap((r): Cover[] => {
      const level = m.levels.find((l) => l.id === r.levelId)
      if (!level) return []
      const g = roofGeometry(r, level)
      return [{ id: r.id, topAt: (q) => g.topAt(q.x, q.z), underAt: (q) => g.undersideAt(q.x, q.z), covers: (q) => g.covers(q.x, q.z), outline: rectToPolygon(g.covered) }]
    }),
  ]
}

const over = (list: readonly Cover[], p: Vec2): Cover[] => list.filter((c) => c.covers(p))
export const topOver = (list: readonly Cover[], p: Vec2): number | undefined => {
  const c = over(list, p)
  return c.length > 0 ? Math.max(...c.map((x) => x.topAt(p))) : undefined
}

/** Points along a wall's outer line, a hair inside its material, and the same along its inner line. */
const along = (w: Wall, n = 12): Vec2[] => {
  const u = unit2(sub2(w.end, w.start))
  const L = len2(sub2(w.end, w.start))
  const inn = wallNormal(w)
  const out: Vec2[] = []
  // where two walls meet aslant the inside of one ends short of the other's: its corners are not the wall's own
  const inset = Math.abs(u.x) > 1e-4 && Math.abs(u.z) > 1e-4 ? Math.min(w.thickness * 0.8, L / 4) : 0.01
  for (const [c, e] of [[0.005, 0.01], [w.thickness - 0.005, inset]]) for (let k = 0; k <= n; k++) out.push(add2(add2(w.start, u, e + ((L - 2 * e) * k) / n), inn, -c))
  return out
}

const dormerWallIds = (m: Model): Set<string> => new Set(m.assemblies.flatMap((a) => (a.kind === 'DORMER' ? a.wallIds : [])))
const isFlat = (w: Wall): boolean => !w.topProfile || w.topProfile.kind === 'FLAT'

/** Does a level-topped wall end where the roof over its outer line begins (within a few centimetres)? */
export function meetsRoof(m: Model, w: Wall, list = covers(m)): { under: number } | null {
  if (!isFlat(w)) return null
  const u = unit2(sub2(w.end, w.start))
  const L = len2(sub2(w.end, w.start))
  const n = wallNormal(w)
  const top = elevationOf(m, w.levelId) + w.baseOffset + w.height
  const unders: number[] = []
  for (let k = 1; k < 8; k++) {
    const p = add2(add2(w.start, u, (L * k) / 8), n, -0.001)
    const c = over(list, p)
    if (c.length > 0) unders.push(Math.min(...c.map((x) => x.underAt(p))))
  }
  if (unders.length < 4) return null
  const under = Math.min(...unders)
  return Math.abs(top - under) <= 0.06 ? { under } : null
}

/**
 * The walls under changed roofs: a level-topped wall that ended at the roof ends at it again, and a wall that dies into
 * the roof is given the height to reach it.
 */
export function retopWalls(before: Model, draft: Model): Model {
  const [was, is] = [covers(before), covers(draft)]
  const skip = dormerWallIds(draft)
  const byId = new Map(before.walls.map((w) => [w.id, w]))
  const changed: Wall[] = []
  for (const w of draft.walls) {
    const o = byId.get(w.id)
    if (!o || skip.has(w.id)) continue
    if (isFlat(w)) {
      if (w.kind !== 'EXTERIOR') continue
      const a = meetsRoof(before, o, was)
      if (!a) continue
      const u = unit2(sub2(w.end, w.start))
      const L = len2(sub2(w.end, w.start))
      const unders: number[] = []
      for (let k = 1; k < 8; k++) {
        const p = add2(add2(w.start, u, (L * k) / 8), wallNormal(w), -0.001)
        const c = over(is, p)
        if (c.length > 0) unders.push(Math.min(...c.map((x) => x.underAt(p))))
      }
      if (unders.length === 0) continue
      const by = Math.min(...unders) - a.under
      if (Math.abs(by) <= 1e-7 || o.height + by <= 0.2) continue
      const next = { ...w, height: o.height + by }
      // under a hip the soffit comes down towards the corner: no level top fits there, so the wall ends in the soffit
      const y = elevationOf(draft, w.levelId) + w.baseOffset + next.height
      const above = along(w).map((p) => over(is, p))
      const low = Math.min(...above.flatMap((c, i) => c.map((x) => x.underAt(along(w)[i]))))
      const planes = [...new Set(above.flat().map((c) => c.id))].filter((id) => draft.roofPlanes.some((p) => p.id === id))
      changed.push(low < y - 0.03 && planes.length > 0 ? { ...next, topProfile: { kind: 'FOLLOW_ROOF_PLANES' as const, planeIds: planes } } : next)
      continue
    }
    if (w.topProfile?.kind === 'POLYLINE') continue
    const high = (list: readonly Cover[], x: Wall, m: Model): number => {
      const ys = along(x).flatMap((p) => { const c = over(list, p); return c.length > 0 ? [Math.min(...c.map((k) => k.underAt(p)))] : [] })
      return ys.length > 0 ? Math.max(...ys) - elevationOf(m, x.levelId) - x.baseOffset : -Infinity
    }
    const [h0, h1] = [high(was, o, before), high(is, w, draft)]
    if (h1 === -Infinity) continue
    // it stands as far above the roof, or stops as far below it, as it did: a roof put back gives the wall back
    const height = h0 === -Infinity ? Math.max(w.height, h1 + 0.05) : w.height + (h1 - h0)
    if (Math.abs(height - w.height) > 1e-6) changed.push({ ...w, height: r6(Math.max(height, 0.2)) })
  }
  return put(draft, 'walls', ...changed)
}

// ---------------------------------------------------------------------------
// What stands in the slopes
// ---------------------------------------------------------------------------

export const moveRect = (r: PlanRect, d: Vec2): PlanRect => ({ minX: r.minX + d.x, maxX: r.maxX + d.x, minZ: r.minZ + d.z, maxZ: r.maxZ + d.z })
export const rectCentre = (r: PlanRect): Vec2 => ({ x: (r.minX + r.maxX) / 2, z: (r.minZ + r.maxZ) / 2 })

/** The roof or roof plane a plan rectangle stands wholly on, with room to spare; undefined across a ridge or an edge. */
export function hostFor(m: Model, r: PlanRect, among: readonly string[], spare = 0.01): string | undefined {
  const corners = rectToPolygon({ minX: r.minX - spare, maxX: r.maxX + spare, minZ: r.minZ - spare, maxZ: r.maxZ + spare })
  for (const id of among) {
    const p = m.roofPlanes.find((x) => x.id === id)
    if (p && corners.every((q) => pointInPolygonStrict(q, p.boundary))) return id
    const roof = m.roofs.find((x) => x.id === id)
    if (!roof) continue
    const level = m.levels.find((l) => l.id === roof.levelId)
    if (!level) continue
    const c = roofGeometry(roof, level).plate
    if (!corners.every((q) => q.x > c.minX && q.x < c.maxX && q.z > c.minZ && q.z < c.maxZ)) continue
    const ridge = roofCreaseLine(roof)
    if (!ridge) return id
    const v = (q: Vec2): number => (ridge.axis === 'X' ? q.x : q.z)
    if (corners.every((q) => v(q) < ridge.value) || corners.every((q) => v(q) > ridge.value)) return id
  }
  return undefined
}

const overlapRect = (a: PlanRect, b: PlanRect): boolean => a.minX < b.maxX && b.minX < a.maxX && a.minZ < b.maxZ && b.minZ < a.maxZ

/** The model with roof openings [ids] gone, out of every roof's record too. */
export function dropRoofOpenings(m: Model, ids: readonly string[]): Model {
  if (ids.length === 0) return m
  const gone = new Set(ids)
  const out = drop(m, 'roofOpenings', ids)
  return { ...out, assemblies: out.assemblies.map((a) => (a.kind === 'ROOF' && a.openingIds.some((x) => gone.has(x)) ? { ...a, openingIds: a.openingIds.filter((x) => !gone.has(x)) } : a)) }
}

/** The model with a roof opening put in, or put where it now belongs, and recorded by the roof that holds it. */
export function putRoofOpening(m: Model, o: RoofOpening): Model {
  const out = put(m, 'roofOpenings', o)
  return {
    ...out,
    assemblies: out.assemblies.map((a) => {
      if (a.kind !== 'ROOF') return a
      const has = a.openingIds.includes(o.id)
      const holds = a.planeIds.includes(o.roofId)
      const known = m.roofOpenings.some((x) => x.id === o.id)
      if (has && !holds) return { ...a, openingIds: a.openingIds.filter((x) => x !== o.id) }
      // an opening the record never listed stays unlisted: only one that moved or is new is written in
      if (!has && holds && (!known || m.roofOpenings.find((x) => x.id === o.id)?.roofId !== o.roofId)) return { ...a, openingIds: [...a.openingIds, o.id] }
      return a
    }),
  }
}

export const cutIdOf = (chimneyId: string): string => `${chimneyId}-pen`

/** The hole a chimney needs in the roof, put where the chimney stands now; none where no single slope holds it. */
export function recutChimney(m: Model, chimneyId: string): Model {
  const c = m.chimneys.find((x) => x.id === chimneyId)
  const had = m.roofOpenings.find((o) => o.throughId === chimneyId)
  if (!c) return had ? dropRoofOpenings(m, [had.id]) : m
  const list = covers(m)
  const y1 = elevationOf(m, c.levelId) + c.baseOffset + c.height
  const at = rectCentre(c.footprint)
  const through = list.filter((x) => x.covers(at) && y1 > x.topAt(at))
  const host = hostFor(m, c.footprint, through.map((x) => x.id))
  const free = host !== undefined && !m.roofOpenings.some((o) => o.roofId === host && o.throughId !== chimneyId && overlapRect(o.footprint, c.footprint))
  if (!host || !free) return had ? dropRoofOpenings(m, [had.id]) : m
  const o: RoofOpening = had ? { ...had, roofId: host, footprint: { ...c.footprint } } : { id: cutIdOf(chimneyId), roofId: host, kind: 'PENETRATION', footprint: { ...c.footprint }, throughId: chimneyId }
  return putRoofOpening(m, o)
}

/** The least a stack stands out of the roof beside it. */
export const LEAST_OUT_M = 0.3
/** A roof this near a stack is what the stack has to reach over to draw. */
const DRAWS_OVER_M = 3
/** The roof at [p], and the highest of it about there. */
function roofAround(list: Parameters<typeof topOver>[0], p: Vec2): { here: number; round: number } | null {
  const here = topOver(list, p)
  if (here === undefined) return null
  let round = here
  for (let r = 0.25; r <= DRAWS_OVER_M; r += 0.25) for (let k = 0; k < 16; k++) {
    const y = topOver(list, { x: p.x + r * Math.cos((k * Math.PI) / 8), z: p.z + r * Math.sin((k * Math.PI) / 8) })
    if (y !== undefined && y > round) round = y
  }
  return { here, round }
}

/**
 * Rooflights and chimneys after their roofs changed. [slid]: how far each slope went along with its eave, in plan, by the
 * id of the plane (or `roof:LOW` / `roof:HIGH` for the two slopes of a roof stated whole).
 */
export function carryInserts(before: Model, draft: Model, slid: ReadonlyMap<string, Vec2>): Model | { refusal: Refusal } {
  const [was, is] = [covers(before), covers(draft)]
  let out = draft
  const slideOf = (o: RoofOpening): Vec2 | undefined => {
    const own = slid.get(o.roofId)
    if (own) return own
    const roof = before.roofs.find((r) => r.id === o.roofId)
    const ridge = roof ? roofCreaseLine(roof) : undefined
    if (!ridge) return undefined
    const c = rectCentre(o.footprint)
    return slid.get(`${o.roofId}:${(ridge.axis === 'X' ? c.x : c.z) < ridge.value ? 'LOW' : 'HIGH'}`)
  }
  for (const o of before.roofOpenings) {
    if (o.kind !== 'ROOFLIGHT') continue
    const d = slideOf(o)
    if (d && len2(d) > 1e-9) out = put(out, 'roofOpenings', { ...o, footprint: moveRect(o.footprint, d) })
    // a slope that lost ground at its edge pushes the rooflight in, by no more than a step or two
    const plane = draft.roofPlanes.find((p) => p.id === o.roofId)
    if (!plane || plane === before.roofPlanes.find((p) => p.id === o.roofId)) continue
    const now = out.roofOpenings.find((x) => x.id === o.id)
    if (!now || hostFor(out, now.footprint, [plane.id], 0)) continue
    const c = rectCentre(now.footprint)
    const mid = { x: plane.boundary.reduce((s, p) => s + p.x / plane.boundary.length, 0), z: plane.boundary.reduce((s, p) => s + p.z / plane.boundary.length, 0) }
    const across = { x: -plane.downslope.z, z: plane.downslope.x }
    const ways = [across, { x: -across.x, z: -across.z }, unit2(sub2(mid, c))].sort((a, b) => dot2(b, sub2(mid, c)) - dot2(a, sub2(mid, c)))
    let stands = false
    for (let k = 1; k <= 24 && !stands; k++) {
      for (const way of ways) {
        const moved = moveRect(now.footprint, { x: way.x * 0.05 * k, z: way.z * 0.05 * k })
        if (!hostFor(out, moved, [plane.id]) || out.roofOpenings.some((x) => x.id !== o.id && x.roofId === plane.id && overlapRect(x.footprint, moved))) continue
        out = put(out, 'roofOpenings', { ...now, footprint: moved })
        stands = true
        break
      }
    }
    if (!stands) return { refusal: { code: 'ROOF_WOULD_BREAK', target: o.id } }
  }
  for (const c of before.chimneys) {
    const p = rectCentre(c.footprint)
    const [a, b] = [roofAround(was, p), roofAround(is, p)]
    const y0 = elevationOf(before, c.levelId) + c.baseOffset
    const y1 = y0 + c.height
    if (!a || !b || y1 < a.here || (Math.abs(b.here - a.here) < 1e-9 && Math.abs(b.round - a.round) < 1e-9)) continue
    const now = out.chimneys.find((x) => x.id === c.id)
    // a steeper roof has its ridge higher over the stack, a lower one comes down and the stack with it
    const height = Math.max(y1 + b.round - a.round, b.here + LEAST_OUT_M) - y0
    if (now && height > 0.3) out = put(out, 'chimneys', { ...now, height: r6(height) })
  }
  for (const o of before.roofOpenings) if (o.kind === 'PENETRATION' && o.throughId !== undefined && out.roofOpenings.some((x) => x.id === o.id)) out = recutChimney(out, o.throughId)
  // a stack that stood astride a ridge, with no hole a slope could hold, may stand in one slope now
  for (const c of before.chimneys) if (!before.roofOpenings.some((o) => o.throughId === c.id) && elevationOf(before, c.levelId) + c.baseOffset + c.height > (topOver(was, rectCentre(c.footprint)) ?? Infinity) && !hostFor(before, c.footprint, was.map((x) => x.id))) out = recutChimney(out, c.id)
  return out
}

// ---------------------------------------------------------------------------
// The checks no validator makes
// ---------------------------------------------------------------------------

/** The height a wall's material reaches above its base, along it. */
type Tops = { topOf(w: Wall): (a: number) => number }

function topsOf(m: Model): Tops {
  const dormers = dormerPlanes(m)
  const list = covers(m)
  return {
    topOf: (w) => {
      const p = w.topProfile
      if (!p || p.kind === 'FLAT') return () => w.height
      if (p.kind === 'POLYLINE') return (a) => polyline(p.points, a)
      const ids = new Set(p.kind === 'FOLLOW_ROOF' ? [p.roofId] : p.planeIds)
      const own = [...list.filter((c) => ids.has(c.id)), ...m.roofPlanes.filter((q) => dormers.has(q.id) && ids.has(q.id)).map(coverOfPlane)]
      const u = unit2(sub2(w.end, w.start))
      const L = len2(sub2(w.end, w.start))
      const n = wallNormal(w)
      const y0 = elevationOf(m, w.levelId) + w.baseOffset
      const on = (a: number, c: number): number => {
        const q = add2(add2(w.start, u, Math.min(L - 1e-4, Math.max(1e-4, a))), n, -c)
        const here = over(own, q)
        return here.length > 0 ? Math.min(w.height, Math.min(...here.map((x) => x.underAt(q))) - y0) : w.height
      }
      return (a) => Math.min(on(a, 1e-4), on(a, w.thickness - 1e-4))
    },
  }
}

const polyline = (points: ReadonlyArray<{ u: number; height: number }>, a: number): number => {
  if (a <= points[0].u) return points[0].height
  for (let i = 0; i + 1 < points.length; i++) {
    const [p, q] = [points[i], points[i + 1]]
    if (a <= q.u) return q.u - p.u < 1e-9 ? q.height : p.height + ((a - p.u) / (q.u - p.u)) * (q.height - p.height)
  }
  return points[points.length - 1].height
}

/** How far a wall's openings stand out of its top; ≤ 0 when they are all under it. */
function headsOut(m: Model, tops: Tops, w: Wall): number {
  let worst = -Infinity
  const mine = m.openings.filter((o) => o.wallId === w.id)
  if (mine.length === 0) return worst
  const top = tops.topOf(w)
  for (const o of mine) {
    const far = o.head?.kind === 'RAKED' ? o.head.heightFar : o.height
    for (let k = 0; k <= 8; k++) worst = Math.max(worst, o.sill + o.height + ((far - o.height) * k) / 8 - top(o.offset + (o.width * k) / 8))
  }
  return worst
}

type Box = PlanRect & { id: string; y0: number; y1: number }

/** The level things a roof's edge or a gable frame can run into: balconies, and flat roofs with the band along their edge. */
function boxesOf(m: Model): Box[] {
  return [
    ...m.balconies.map((b): Box => { const y = elevationOf(m, b.levelId) + b.topOffset; return { ...b.footprint, id: b.id, y0: y - b.thickness, y1: y } }),
    ...m.roofs.filter((r) => r.kind === 'FLAT').map((r): Box => {
      const y = elevationOf(m, r.levelId) + r.eaveOffset
      const band = r.edgeMembers?.fascia
      return { ...r.footprint, id: r.id, y0: y - r.thickness, y1: Math.max(y, band ? y + band.topOffset : y) }
    }),
  ]
}

/** How deep the roofs and their gable frames stand in what is beside them, by the pair. */
const clashesKnown = new WeakMap<Model, Map<string, number>>()

function clashes(m: Model): Map<string, number> {
  let k = clashesKnown.get(m)
  if (!k) clashesKnown.set(m, (k = clashesOf(m)))
  return k
}

function clashesOf(m: Model): Map<string, number> {
  const out = new Map<string, number>()
  const note = (a: string, b: string, by: number): void => { if (by > 0) out.set(`${a}|${b}`, Math.max(by, out.get(`${a}|${b}`) ?? 0)) }
  const boxes = boxesOf(m)
  const list = covers(m)
  for (const b of boxes) {
    for (const c of list) {
      if (c.id === b.id) continue
      // a slab's end let a few centimetres into the roof beside it is how two bodies meet, not a clash
      for (let i = 0; i <= 4; i++) for (let k = 0; k <= 4; k++) {
        const p = { x: b.minX + 0.04 + ((b.maxX - b.minX - 0.08) * i) / 4, z: b.minZ + 0.04 + ((b.maxZ - b.minZ - 0.08) * k) / 4 }
        if (c.covers(p)) note(c.id, b.id, Math.min(b.y1, c.topAt(p)) - Math.max(b.y0, c.underAt(p)))
      }
    }
    for (const f of m.wallPanels) {
      if (f.role !== 'GABLE_FRAME') continue
      const u = unit2(sub2(f.end, f.start))
      const n = { x: u.z, z: -u.x }
      const corners = rectToPolygon(b).map((q) => sub2(q, f.start))
      const [c0, c1] = [Math.min(...corners.map((q) => -dot2(q, n))), Math.max(...corners.map((q) => -dot2(q, n)))]
      if (Math.min(c1, f.thickness) - Math.max(c0, 0) < 0.005) continue
      const u0 = Math.max(0, Math.min(...corners.map((q) => dot2(q, u)))) + 0.02
      const u1 = Math.min(len2(sub2(f.end, f.start)), Math.max(...corners.map((q) => dot2(q, u)))) - 0.02
      if (u1 <= u0) continue
      const at = (pts: ReadonlyArray<{ u: number; y: number }>, v: number): number => polyline(pts.map((q) => ({ u: q.u, height: q.y })), v)
      for (let k = 0; k <= 12; k++) { const v = u0 + ((u1 - u0) * k) / 12; note(f.id, b.id, Math.min(b.y1, at(f.top, v)) - Math.max(b.y0, at(f.bottom, v))) }
    }
  }
  return out
}

/** How far a frame's rafters may be let into the soffit over them: what stands tight under an eave is drawn so. */
export const LET_INTO_M = 0.1

const between = (a: Vec3, b: Vec3, k: number): Vec3 => ({ x: a.x + (b.x - a.x) * k, y: a.y + (b.y - a.y) * k, z: a.z + (b.z - a.z) * k })

/** A pergola or a beam stands clear of the roof, or as deep in it as it did: the first of [among] that does not. */
export function membersInRoof(before: Model, draft: Model, among?: ReadonlySet<string>): Refusal | null {
  const [was, is] = [covers(before), covers(draft)]
  for (const s of draft.linearSolids) {
    if ((among && !among.has(s.id)) || s.role === undefined || s.role === 'COPING' || s.role === 'FASCIA' || s.role === 'VERGE_BOARD') continue
    const top = Math.abs(s.start.y - s.end.y) > Math.hypot(s.start.x - s.end.x, s.start.z - s.end.z) && s.role !== 'RAFTER' ? 0 : s.width / 2
    const o = before.linearSolids.find((x) => x.id === s.id)
    // an upright cut to the soffit it carries ends in the soffit
    const end = (at: 'start' | 'end'): Vec3 => { const cut = s[`${at}Cut`]; return top === 0 && cut ? { ...s[at], y: Math.min(s[at].y, cut.point.y) } : s[at] }
    // all along it: a roof that goes by comes between its ends too
    const [from, to] = [end('start'), end('end')]
    const steps = Math.max(2, 2 * Math.ceil(Math.hypot(to.x - from.x, to.y - from.y, to.z - from.z) / 0.5))
    for (let i = 0; i <= steps; i++) {
      const k = i / steps
      const p = between(from, to, k)
      const c = over(is, p)
      if (c.length === 0 || p.y + top < Math.min(...c.map((x) => x.underAt(p))) + (s.role?.startsWith('PERGOLA') ? LET_INTO_M : 0.003) || p.y - top > Math.max(...c.map((x) => x.topAt(p)))) continue
      const q = o ? between(o.start, o.end, k) : undefined
      const w = q ? over(was, q) : []
      if (q && w.length > 0 && q.y + top >= Math.min(...w.map((x) => x.underAt(q)))) continue
      return { code: 'OVERLAPS', target: s.id }
    }
  }
  return null
}

/**
 * Does the roof of [draft] do for the house what it did in [before]: every wall that had a roof over it has one, no wall
 * comes out through it, no window head stands out of its wall, and no wall is pressed down to nothing?
 */
const SEAM_M = 0.008
export function roofFails(before: Model, draft: Model): Refusal | null {
  const [was, is] = [covers(before), covers(draft)]
  const [topsWas, topsIs] = [topsOf(before), topsOf(draft)]
  const skip = dormerWallIds(draft)
  const byId = new Map(before.walls.map((w) => [w.id, w]))
  const deep = clashes(before)
  for (const [pair, by] of clashes(draft)) if (by > (deep.get(pair) ?? 0) + 0.01) return { code: 'OVERLAPS', target: pair.split('|')[1] }
  const into = membersInRoof(before, draft)
  if (into) return into
  for (const w of draft.walls) {
    const o = byId.get(w.id)
    if (!o || skip.has(w.id)) continue
    const heads = headsOut(draft, topsIs, w)
    if (heads > -0.02 && heads > headsOut(before, topsWas, o) + 1e-4) return { code: 'ROOF_WOULD_BREAK', target: w.id }
    const [pa, pb] = [along(o), along(w)]
    // a roof that lies below the wall's foot is not over it
    const inner = (list: readonly Cover[], p: Vec2, foot: number): number | undefined => { const c = over(list, p).filter((x) => x.topAt(p) > foot + 0.02); return c.length > 0 ? Math.min(...c.map((x) => x.underAt(p))) : undefined }
    let bare = 0
    let out0 = -Infinity
    let out1 = -Infinity
    // a parapet stands up beside its roof, whatever that is
    let parapet = false
    const [y0, y1] = [elevationOf(before, o.levelId) + o.baseOffset, elevationOf(draft, w.levelId) + w.baseOffset]
    const follows = !isFlat(w)
    let least = Infinity
    for (let k = 0; k < pa.length; k++) {
      // right under the seam of two planes neither has the point: a finger's width beside it one does
      const beside = (): number | undefined => { for (const [x, z] of [[1, 1], [-1, -1], [1, -1], [-1, 1]]) { const y = inner(is, { x: pb[k].x + x * SEAM_M, z: pb[k].z + z * SEAM_M }, y1); if (y !== undefined) return y } return undefined }
      const [a, b] = [inner(was, pa[k], y0), inner(is, pb[k], y1) ?? beside()]
      if (a !== undefined && a > y0 && b === undefined) bare++
      if (a !== undefined) out0 = Math.max(out0, y0 + o.height - a)
      if (y0 + o.height > Math.min(Infinity, ...over(was, pa[k]).map((x) => x.topAt(pa[k]))) - 0.02) parapet = true
      if (b !== undefined) {
        out1 = Math.max(out1, y1 + w.height - b)
        least = Math.min(least, Math.min(b, y1 + w.height) - y1)
      }
    }
    // a wall that ends well under an eave was sheltered by it, not covered: it may stand in the open again
    if (bare > 0 && (follows || out0 > -0.3)) return { code: 'ROOF_WOULD_BREAK', target: w.id }
    if (!follows && y1 + w.height > -Infinity && out1 > 0.03 && out1 > out0 + 0.005 && !parapet) return { code: 'ROOF_WOULD_BREAK', target: w.id }
    if (follows && w.kind === 'EXTERIOR' && least < 0.25 && least < Infinity) {
      const lw = Math.min(...pa.flatMap((p) => inner(was, p, y0) ?? [])) - y0
      if (least < lw - 1e-4) return { code: 'ROOF_WOULD_BREAK', target: w.id }
    }
  }
  return null
}

// ---------------------------------------------------------------------------
// Finishes on walls that end under the roof
// ---------------------------------------------------------------------------

const TOUCHES_TOP = 0.06

/** Where along a wall the roof over it turns: its ridge, the edges of its planes. */
function breaksOf(m: Model, w: Wall): number[] {
  const u = unit2(sub2(w.end, w.start))
  const L = len2(sub2(w.end, w.start))
  const n = wallNormal(w)
  const out: number[] = []
  const cut = (a: Vec2, b: Vec2): void => {
    const [da, db] = [dot2(sub2(a, w.start), n), dot2(sub2(b, w.start), n)]
    if (da > 0 === db > 0) return
    const s = dot2(sub2(add2(a, sub2(b, a), da / (da - db)), w.start), u)
    if (s > 0 && s < L) out.push(s)
  }
  for (const c of covers(m)) c.outline.forEach((a, i) => cut(a, c.outline[(i + 1) % c.outline.length]))
  for (const r of m.roofs) {
    const ridge = roofCreaseLine(r)
    const f = r.footprint
    if (ridge) cut(ridge.axis === 'X' ? { x: ridge.value, z: f.minZ } : { x: f.minX, z: ridge.value }, ridge.axis === 'X' ? { x: ridge.value, z: f.maxZ } : { x: f.maxX, z: ridge.value })
  }
  return out
}

/** A finish that ran to its wall's top runs to it again where the roof lowered or raised that top. */
export function refitRegions(before: Model, draft: Model): Model {
  const [was, is] = [topsOf(before), topsOf(draft)]
  const old = new Map(before.walls.map((w) => [w.id, w]))
  const changed: Model['surfaceRegions'] = []
  for (const r of draft.surfaceRegions) {
    const w = draft.walls.find((x) => x.id === r.hostId)
    const o = w ? old.get(w.id) : undefined
    if (!w || !o || r.spread || r.face === 'START' || r.face === 'END') continue
    const [top0, t1] = [was.topOf(o), is.topOf(w)]
    // the same place along the wall as it stood: its start may have moved, and its ends are its ends
    const back = dot2(sub2(w.start, o.start), unit2(sub2(o.end, o.start)))
    const [L0, L1] = [len2(sub2(o.end, o.start)), len2(sub2(w.end, w.start))]
    const t0 = (a: number): number => top0(a < 0.02 ? 0 : a > L1 - 0.02 ? L0 : clamp(a + back, 0, L0))
    const onTop = (p: { a: number; b: number }): boolean => Math.abs(p.b - t0(p.a)) < TOUCHES_TOP
    const at = [...Array.from({ length: 21 }, (_, i) => r.rect.a0 + ((r.rect.a1 - r.rect.a0) * i) / 20), ...breaksOf(draft, w).filter((a) => a > r.rect.a0 && a < r.rect.a1)]
    const [high0, high1] = [Math.max(...at.map(t0)), Math.max(...at.map(t1))]
    if (!r.outline) {
      // a rectangle keeps being one: it is cut by the roof when the scene is made
      // under a gable it reached past the highest point the wall had there, and does so again
      const top = !isFlat(w) && r.rect.b1 > high0 - TOUCHES_TOP ? r.rect.b1 + high1 - high0 : Math.abs(r.rect.b1 - o.height) < 0.02 ? w.height : Math.abs(r.rect.b1 - t0((r.rect.a0 + r.rect.a1) / 2)) < TOUCHES_TOP && isFlat(w) ? r.rect.b1 + w.height - o.height : r.rect.b1
      if (Math.abs(top - r.rect.b1) > 1e-7 && top > r.rect.b0 + 0.01) changed.push({ ...r, rect: { ...r.rect, b1: top } })
      continue
    }
    const breaks = breaksOf(draft, w)
    const out: Array<{ a: number; b: number }> = []
    r.outline.forEach((p, i, all) => {
      const next = all[(i + 1) % all.length]
      // a corner over the roof is no edge anyone sees: it stays as far over it
      out.push(onTop(p) ? { a: p.a, b: Math.max(0, t1(p.a) + p.b - t0(p.a)) } : !isFlat(w) && p.b > high0 - TOUCHES_TOP ? { a: p.a, b: p.b + high1 - high0 } : p)
      if (!onTop(p) || !onTop(next)) return
      // the ridge may have moved between two corners that lie on the top
      const inside = breaks.filter((a) => (a - p.a) * (a - next.a) < 0 && Math.min(Math.abs(a - p.a), Math.abs(a - next.a)) > 0.01).sort((x, y) => (x - y) * Math.sign(next.a - p.a))
      for (const a of inside) {
        const last = out[out.length - 1]
        const b = t1(a) + p.b - t0(p.a)
        const straight = last.b + (((onTop(next) ? t1(next.a) + next.b - t0(next.a) : next.b) - last.b) * (a - last.a)) / (next.a - last.a)
        if (Math.abs(last.a - a) > 0.01 && Math.abs(b - straight) > 1e-3) out.push({ a, b })
      }
    })
    if (out.every((p, i) => Math.abs(p.a - (r.outline?.[i]?.a ?? NaN)) < 1e-7 && Math.abs(p.b - (r.outline?.[i]?.b ?? NaN)) < 1e-7)) continue
    // no higher than its wall, if it was not
    if (Math.max(...r.outline.map((p) => p.b)) <= o.height + 1e-6) out.forEach((p, i) => { out[i] = { a: p.a, b: Math.min(p.b, w.height) } })
    const [as, bs] = [out.map((p) => p.a), out.map((p) => p.b)]
    changed.push({ ...r, outline: out, rect: { a0: Math.min(...as), a1: Math.max(...as), b0: Math.min(...bs), b1: Math.max(...bs) } })
  }
  return put(draft, 'surfaceRegions', ...changed)
}
