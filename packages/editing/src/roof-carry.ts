/**
 * What goes along when a roof changes: the walls under it end under it, the dormers and the rooflights stay where they
 * were on their slope, the chimneys keep standing as far out of it as they did, and nothing comes out through it.
 */
import { pointInPolygonStrict, pointOnPolygonBoundary, polygonIsSimple, rectToPolygon, roofCreaseLine, roofPlaneDrop, roofPlaneTopAt, type PlanRect, type Roof, type RoofOpening, type RoofPlane, type Vec2, type Wall } from '@buildapp/model'
import { planeSurface, roofGeometry, wallTopFunction, type PlaneSurface, type RoofGeometry } from '@buildapp/geometry'
import type { Refusal } from './editor.js'
import { dormerPlanes, wallNormal } from './roof-net.js'
import { add2, drop, elevationOf, len2, put, r6, sub2, unit2, type Model } from './roof-kit.js'

// ---------------------------------------------------------------------------
// The covering over a point
// ---------------------------------------------------------------------------

export type Cover = { id: string; topAt(p: Vec2): number; underAt(p: Vec2): number; covers(p: Vec2): boolean; outline: Vec2[] }

/** Every roof surface but the dormers' own: legacy roofs whole, roofs of planes plane by plane. */
export function covers(m: Model): Cover[] {
  const dormers = dormerPlanes(m)
  const inside = (p: Vec2, poly: readonly Vec2[]): boolean => pointInPolygonStrict(p, poly) || pointOnPolygonBoundary(p, poly, 1e-6)
  return [
    ...m.roofPlanes
      .filter((p) => !dormers.has(p.id))
      .map((p): Cover => ({ id: p.id, topAt: (q) => roofPlaneTopAt(p, q.x, q.z), underAt: (q) => roofPlaneTopAt(p, q.x, q.z) - roofPlaneDrop(p), covers: (q) => inside(q, p.boundary), outline: p.boundary })),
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
  for (const c of [0.005, w.thickness - 0.005]) for (let k = 0; k <= n; k++) out.push(add2(add2(w.start, u, 0.01 + ((L - 0.02) * k) / n), inn, -c))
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
      if (Math.abs(by) > 1e-7 && w.height + by > 0.2) changed.push({ ...w, height: w.height + by })
      continue
    }
    if (w.topProfile?.kind === 'POLYLINE') continue
    const high = (list: readonly Cover[], x: Wall, m: Model): number => {
      const ys = along(x).flatMap((p) => { const c = over(list, p); return c.length > 0 ? [Math.min(...c.map((k) => k.underAt(p)))] : [] })
      return ys.length > 0 ? Math.max(...ys) - elevationOf(m, x.levelId) - x.baseOffset : -Infinity
    }
    const [h0, h1] = [high(was, o, before), high(is, w, draft)]
    if (h1 <= w.height + 1e-6) continue
    // a wall stopped below the roof on purpose stays stopped as far below it
    changed.push({ ...w, height: r6(o.height < h0 - 0.02 ? w.height + (h1 - h0) : h1 + 0.05) })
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

/**
 * Rooflights and chimneys after their roofs changed. [slid]: how far each slope went along with its eave, in plan, by the
 * id of the plane (or `roof:LOW` / `roof:HIGH` for the two slopes of a roof stated whole).
 */
export function carryInserts(before: Model, draft: Model, slid: ReadonlyMap<string, Vec2>): Model {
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
  }
  for (const c of before.chimneys) {
    const p = rectCentre(c.footprint)
    const [a, b] = [topOver(was, p), topOver(is, p)]
    const y1 = elevationOf(before, c.levelId) + c.baseOffset + c.height
    if (a === undefined || b === undefined || Math.abs(b - a) < 1e-9 || y1 < a) continue
    const now = out.chimneys.find((x) => x.id === c.id)
    if (now && now.height + b - a > 0.3) out = put(out, 'chimneys', { ...now, height: now.height + (b - a) })
  }
  for (const o of before.roofOpenings) if (o.kind === 'PENETRATION' && o.throughId !== undefined && out.roofOpenings.some((x) => x.id === o.id)) out = recutChimney(out, o.throughId)
  return out
}

// ---------------------------------------------------------------------------
// The checks no validator makes
// ---------------------------------------------------------------------------

type Tops = { topOf(w: Wall): (a: number) => number }

function topsOf(m: Model): Tops {
  const levels = new Map(m.levels.map((l) => [l.id, l]))
  const roofs = new Map<string, { roof: Roof; geometry: RoofGeometry }>()
  for (const r of m.roofs) {
    const level = levels.get(r.levelId)
    if (level) roofs.set(r.id, { roof: r, geometry: roofGeometry(r, level) })
  }
  const planes = new Map<string, RoofPlane>(m.roofPlanes.map((p) => [p.id, p]))
  const surface = (ids: readonly string[]): PlaneSurface => planeSurface(ids.flatMap((id) => planes.get(id) ?? []), () => [])
  return {
    topOf: (w) => {
      const level = levels.get(w.levelId)
      if (!level) return () => w.height
      const L = len2(sub2(w.end, w.start))
      const t = wallTopFunction(w, level, roofs, { a0: 0, a1: L }, surface).top
      return (a) => Math.min(t(Math.min(L, Math.max(0, a)), 0), t(Math.min(L, Math.max(0, a)), w.thickness))
    },
  }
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

/**
 * Does the roof of [draft] do for the house what it did in [before]: every wall that had a roof over it has one, no wall
 * comes out through it, no window head stands out of its wall, and no wall is pressed down to nothing?
 */
export function roofFails(before: Model, draft: Model): Refusal | null {
  const [was, is] = [covers(before), covers(draft)]
  const [topsWas, topsIs] = [topsOf(before), topsOf(draft)]
  const skip = dormerWallIds(draft)
  const byId = new Map(before.walls.map((w) => [w.id, w]))
  for (const w of draft.walls) {
    const o = byId.get(w.id)
    if (!o || skip.has(w.id)) continue
    const heads = headsOut(draft, topsIs, w)
    if (heads > -0.02 && heads > headsOut(before, topsWas, o) + 1e-4) return { code: 'ROOF_WOULD_BREAK', target: w.id }
    const [pa, pb] = [along(o), along(w)]
    const inner = (list: readonly Cover[], p: Vec2): number | undefined => { const c = over(list, p); return c.length > 0 ? Math.min(...c.map((x) => x.underAt(p))) : undefined }
    let bare = 0
    let out0 = -Infinity
    let out1 = -Infinity
    const [y0, y1] = [elevationOf(before, o.levelId) + o.baseOffset, elevationOf(draft, w.levelId) + w.baseOffset]
    const follows = !isFlat(w)
    let least = Infinity
    for (let k = 0; k < pa.length; k++) {
      const [a, b] = [inner(was, pa[k]), inner(is, pb[k])]
      if (a !== undefined && a > y0 && b === undefined) bare++
      if (a !== undefined) out0 = Math.max(out0, y0 + o.height - a)
      if (b !== undefined) {
        out1 = Math.max(out1, y1 + w.height - b)
        least = Math.min(least, Math.min(b, y1 + w.height) - y1)
      }
    }
    if (bare > 0) return { code: 'ROOF_WOULD_BREAK', target: w.id }
    if (!follows && y1 + w.height > -Infinity && out1 > 0.03 && out1 > out0 + 0.005 && out0 < 0.5) return { code: 'ROOF_WOULD_BREAK', target: w.id }
    if (follows && w.kind === 'EXTERIOR' && least < 0.25 && least < Infinity) {
      const lw = Math.min(...pa.flatMap((p) => inner(was, p) ?? [])) - y0
      if (least < lw - 1e-4) return { code: 'ROOF_WOULD_BREAK', target: w.id }
    }
  }
  return null
}

export const simple = polygonIsSimple
