/**
 * What a facade is painted with is a matter of its triangles, not of the things behind them (OWNER, 1435: "zamiast jedna
 * płaszczyzna razem jako jedno malowanie to się dzieli na słup i górę"). Two passes over the compiled meshes, colour only:
 * the sides of things that are finished otherwise than the thing (`sideFinishes`), and the zones laid over a whole plane
 * (`spread`), cut out of whatever lies in it. No surface moves and none is added, so a solid stays the closed solid it was.
 */
import { openingRing, wallFrame, wallPoint, type CanonicalBuildingModel, type SurfaceRegion, type WallExtent } from '@buildapp/model'
import type { CompiledMesh, GeometryPart, Triangle, Vec3 } from './types.js'

type AB = { a: number; b: number }
type Way = { x: number; z: number }

const SIDED: ReadonlySet<GeometryPart> = new Set<GeometryPart>(['WALL', 'WALL_PANEL', 'ROOF_TRIM', 'BALCONY'])
/** What a zone of a plane is cut out of. */
export const PAINTED_PARTS: ReadonlySet<GeometryPart> = new Set<GeometryPart>([...SIDED, 'SURFACE_REGION'])
/** The beams finished as walls are, their undersides otherwise: the band over a gate is one surface with the pillar under it. */
export const wallBeams = (model: CanonicalBuildingModel): ReadonlySet<string> => new Set(model.linearSolids.filter((s) => s.role === 'BEAM' && s.soffitMaterialId !== undefined).map((s) => s.id))
/** Whether a mesh is of the surfaces of the house that are painted as one. */
export const isPainted = (m: Pick<CompiledMesh, 'part' | 'objectId'>, beams: ReadonlySet<string>): boolean => PAINTED_PARTS.has(m.part) || (m.part === 'LINEAR_SOLID' && beams.has(m.objectId))
/** What lies this near a facade's plane is in it: a finish stands a few millimetres before its wall. */
export const IN_PLANE_M = 0.03
const FACING = 0.995

export function facing(t: Triangle): Vec3 {
  const [ux, uy, uz, vx, vy, vz] = [t.b.x - t.a.x, t.b.y - t.a.y, t.b.z - t.a.z, t.c.x - t.a.x, t.c.y - t.a.y, t.c.z - t.a.z]
  const n = { x: uy * vz - uz * vy, y: uz * vx - ux * vz, z: ux * vy - uy * vx }
  const l = Math.hypot(n.x, n.y, n.z) || 1
  return { x: n.x / l, y: n.y / l, z: n.z / l }
}

export const looks = (t: Triangle, way: Way): boolean => {
  const n = facing(t)
  return n.x * way.x + n.z * way.z > FACING
}

export type Side = 'START' | 'END' | 'INNER' | 'OUTER'
/** The plane of a side of a wall: `off` is how far before it a point stands, `at` where on it. */
export type SidePlane = { way: Way; at: (p: Vec3) => AB; off: (p: Vec3) => number; point: (q: AB) => Vec3 }

/** `a` runs along the wall on its faces, and across it, from the outer face in, on its ends; `b` up from its foot. */
export function sidePlane(model: CanonicalBuildingModel, wallId: string, side: Side): SidePlane | null {
  const wall = model.walls.find((w) => w.id === wallId)
  const level = wall && model.levels.find((l) => l.id === wall.levelId)
  if (!wall || !level) return null
  const f = wallFrame(wall, level)
  const face = side === 'OUTER' || side === 'INNER'
  const out = side === 'INNER' || side === 'START' ? -1 : 1
  const way = face ? { x: f.n.x * out, z: f.n.z * out } : { x: f.u.x * out, z: f.u.z * out }
  const along = face ? f.u : { x: -f.n.x, z: -f.n.z }
  const o = wallPoint(f, side === 'END' ? f.length : 0, 0, side === 'INNER' ? wall.thickness : 0)
  return {
    way,
    at: (p) => ({ a: (p.x - o.x) * along.x + (p.z - o.z) * along.z, b: p.y - o.y }),
    off: (p) => (p.x - o.x) * way.x + (p.z - o.z) * way.z,
    point: (q) => ({ x: o.x + along.x * q.a, y: o.y + q.b, z: o.z + along.z * q.a }),
  }
}

export const flushWith = (plane: SidePlane, t: Triangle): boolean => looks(t, plane.way) && [t.a, t.b, t.c].every((p) => Math.abs(plane.off(p)) < IN_PLANE_M)

function sidesFinished(meshes: readonly CompiledMesh[], model: CanonicalBuildingModel): CompiledMesh[] {
  const byHost = new Map<string, Array<{ plane: SidePlane; side: Side; materialId: string }>>()
  for (const s of model.sideFinishes ?? []) {
    const plane = sidePlane(model, s.flushWith.wallId, s.flushWith.side)
    if (plane) byHost.set(s.hostId, [...(byHost.get(s.hostId) ?? []), { plane, side: s.flushWith.side, materialId: s.materialId }])
  }
  if (byHost.size === 0) return [...meshes]
  const regions = new Map(model.surfaceRegions.map((r) => [r.id, r]))
  return meshes.flatMap((m) => {
    // a finish round the corner shows its edge here: a line of another colour down the side of the surface
    const laid = m.surfaceRegionId !== undefined ? regions.get(m.surfaceRegionId) : m.part === 'SURFACE_REGION' ? regions.get(m.objectId) : undefined
    const own = laid ? byHost.get(laid.hostId)?.filter((s) => s.side !== laid.face) : SIDED.has(m.part) || m.part === 'LINEAR_SOLID' ? byHost.get(m.objectId) : undefined
    if (!own || own.length === 0) return [m]
    const left: Triangle[] = []
    const on = own.map(() => [] as Triangle[])
    for (const t of m.triangles) {
      const k = own.findIndex((s) => flushWith(s.plane, t))
      if (k < 0) left.push(t)
      else on[k].push(t)
    }
    return [{ ...m, triangles: left }, ...own.map((s, k) => ({ ...m, materialId: s.materialId, triangles: on[k] }))].filter((x) => x.triangles.length > 0)
  })
}

export const zoneOutline = (r: SurfaceRegion): AB[] => r.outline ?? [{ a: r.rect.a0, b: r.rect.b0 }, { a: r.rect.a1, b: r.rect.b0 }, { a: r.rect.a1, b: r.rect.b1 }, { a: r.rect.a0, b: r.rect.b1 }]

const cross = (o: AB, p: AB, q: AB): number => (p.a - o.a) * (q.b - o.b) - (p.b - o.b) * (q.a - o.a)
const areaOf = (p: readonly AB[]): number => p.reduce((s, x, i) => s + x.a * p[(i + 1) % p.length].b - p[(i + 1) % p.length].a * x.b, 0) / 2

/** A simple outline as convex pieces, counter-clockwise: itself when it is one, else its ears. */
function convexPieces(outline: readonly AB[]): AB[][] {
  const ring = areaOf(outline) < 0 ? [...outline].reverse() : [...outline]
  if (ring.every((p, i) => cross(ring[(i + ring.length - 1) % ring.length], p, ring[(i + 1) % ring.length]) >= -1e-12)) return [ring]
  const out: AB[][] = []
  const left = [...ring]
  while (left.length > 3) {
    const k = left.findIndex((p, i) => {
      const [o, q] = [left[(i + left.length - 1) % left.length], left[(i + 1) % left.length]]
      return cross(o, p, q) > 1e-12 && left.every((x) => x === o || x === p || x === q || cross(o, p, x) < 1e-12 || cross(p, q, x) < 1e-12 || cross(q, o, x) < 1e-12)
    })
    if (k < 0) break
    out.push([left[(k + left.length - 1) % left.length], left[k], left[(k + 1) % left.length]])
    left.splice(k, 1)
  }
  return [...out, left]
}

const within = (c: readonly AB[], q: AB): boolean => c.every((p, i) => cross(p, c[(i + 1) % c.length], q) >= 0)
/** Whether [q] of the zone's plane lies in it. */
export const inZone = (r: SurfaceRegion, q: AB): boolean => convexPieces(zoneOutline(r)).some((c) => within(c, q))

type Corner = { q: AB; p: Vec3 }

/** [poly] parted by the line from [p] to [q]: what lies on its left, and what does not. */
function parted(poly: Corner[], p: AB, q: AB): [Corner[], Corner[]] {
  const length = Math.hypot(q.a - p.a, q.b - p.b) || 1
  const d = poly.map((c) => cross(p, q, c.q) / length)
  const inside: Corner[] = []
  const outside: Corner[] = []
  poly.forEach((c, i) => {
    const j = (i + 1) % poly.length
    if (d[i] >= -1e-7) inside.push(c)
    if (d[i] <= 1e-7) outside.push(c)
    if ((d[i] > 1e-7 && d[j] < -1e-7) || (d[i] < -1e-7 && d[j] > 1e-7)) {
      // from the same end whichever way the edge runs, so the triangle beside gets the very same point
      const [e, g, t] = d[i] > 0 ? [c, poly[j], d[i] / (d[i] - d[j])] : [poly[j], c, d[j] / (d[j] - d[i])]
      const x = {
        q: { a: e.q.a + (g.q.a - e.q.a) * t, b: e.q.b + (g.q.b - e.q.b) * t },
        p: { x: e.p.x + (g.p.x - e.p.x) * t, y: e.p.y + (g.p.y - e.p.y) * t, z: e.p.z + (g.p.z - e.p.z) * t },
      }
      inside.push(x)
      outside.push(x)
    }
  })
  return [inside, outside]
}

const seen = (poly: readonly Corner[]): boolean => poly.length >= 3 && Math.abs(areaOf(poly.map((c) => c.q))) > 1e-8
const fan = (poly: readonly Corner[]): Triangle[] => poly.slice(2).map((_, i) => ({ a: poly[0].p, b: poly[i + 1].p, c: poly[i + 2].p }))

/** What of [triangles] in [plane] lies in the convex [pieces], and what does not: no surface moves and none is added. */
function cutOut(triangles: readonly Triangle[], plane: SidePlane, pieces: readonly AB[][]): { on: Triangle[]; off: Triangle[] } {
  const [on, off]: [Triangle[], Triangle[]] = [[], []]
  for (const t of triangles) {
    if (!flushWith(plane, t)) {
      off.push(t)
      continue
    }
    let left: Corner[][] = [[t.a, t.b, t.c].map((p) => ({ p, q: plane.at(p) }))]
    const taken: Corner[][] = []
    for (const c of pieces) {
      left = left.flatMap((poly) => {
        const rest: Corner[][] = []
        let own = poly
        for (let i = 0; i < c.length && own.length >= 3; i++) {
          const [inside, outside] = parted(own, c[i], c[(i + 1) % c.length])
          if (seen(outside)) rest.push(outside)
          own = inside
        }
        if (!seen(own)) return [poly]
        taken.push(own)
        return rest
      })
    }
    if (taken.length === 0) off.push(t)
    else {
      on.push(...taken.flatMap(fan))
      off.push(...left.flatMap(fan))
    }
  }
  return { on, off }
}

/** This near the end of its wall, its top or its foot a finish goes to it, metres. */
const TO_THE_EDGE_M = 0.03

export type FacePart = { materialId: string | undefined; triangles: Triangle[]; surfaceRegionId?: string }

/**
 * 1439 (OWNER: "ściana, powierzchnia, to powinna być powierzchnia, a nie takie coś osobne"): what the faces of a wall are
 * finished with, cut out of the wall's own triangles. A finish is the colour of a part of the wall, not a plate before it.
 */
export function facesFinished(parts: readonly FacePart[], model: CanonicalBuildingModel, regions: readonly SurfaceRegion[], extent: WallExtent): FacePart[] {
  let out = [...parts]
  for (const r of regions) {
    const plane = sidePlane(model, r.hostId, r.face)
    if (!plane) continue
    const all = parts.flatMap((p) => p.triangles.filter((t) => flushWith(plane, t))).flatMap((t) => [t.a, t.b, t.c].map(plane.at))
    if (all.length === 0) continue
    const top = Math.max(...all.map((q) => q.b))
    const along = r.face === 'OUTER' ? [extent.start.outer, extent.end.outer] : r.face === 'INNER' ? [extent.start.inner, extent.end.inner] : [Math.min(...all.map((q) => q.a)), Math.max(...all.map((q) => q.a))]
    const past = (v: number, lo: number, hi: number): number => (v < lo + TO_THE_EDGE_M ? lo - 1 : v > hi - TO_THE_EDGE_M ? hi + 1 : v)
    const pieces = convexPieces(zoneOutline(r).map((q) => ({ a: past(q.a, along[0], along[1]), b: past(q.b, 0, top) })))
    out = out.flatMap((p) => {
      const { on, off } = cutOut(p.triangles, plane, pieces)
      if (on.length === 0) return [p]
      return [...(off.length > 0 ? [{ ...p, triangles: off }] : []), { materialId: r.materialId, triangles: on, surfaceRegionId: r.id }]
    })
  }
  return out
}

function zonesLaid(meshes: readonly CompiledMesh[], model: CanonicalBuildingModel): CompiledMesh[] {
  let out = [...meshes]
  const beams = wallBeams(model)
  const zones = model.surfaceRegions.filter((r) => r.spread).sort((x, y) => (x.layer ?? 0) - (y.layer ?? 0) || (x.id < y.id ? -1 : 1))
  for (const r of zones) {
    const plane = sidePlane(model, r.hostId, r.face)
    if (!plane) continue
    const pieces = convexPieces(zoneOutline(r))
    const holds = (q: AB): boolean => pieces.some((c) => within(c, q))
    // a window in the zone has its jambs finished as the zone round it
    const windows = new Set(
      model.openings
        .filter((o) => {
          const w = model.walls.find((x) => x.id === o.wallId)
          const level = w && model.levels.find((l) => l.id === w.levelId)
          if (!w || !level) return false
          const f = wallFrame(w, level)
          const ring = openingRing(o)
          const middle = wallPoint(f, ring.reduce((s, p) => s + p.a, 0) / ring.length, ring.reduce((s, p) => s + p.b, 0) / ring.length, r.face === 'INNER' ? w.thickness : 0)
          return Math.abs(plane.off(middle)) < IN_PLANE_M && holds(plane.at(middle))
        })
        .map((o) => o.id),
    )
    out = out.flatMap((m) => {
      if (m.part === 'WALL_REVEAL') return [m.openingId !== undefined && windows.has(m.openingId) ? { ...m, materialId: r.materialId } : m]
      if (!isPainted(m, beams)) return [m]
      const { on, off } = cutOut(m.triangles, plane, pieces)
      if (on.length === 0) return [m]
      return [...(off.length > 0 ? [{ ...m, triangles: off }] : []), { ...m, materialId: r.materialId, triangles: on }]
    })
  }
  return out
}

/** Colour last, when everything stands: the sides finished otherwise than their things, then the zones over them. */
export const finished = (meshes: readonly CompiledMesh[], model: CanonicalBuildingModel): CompiledMesh[] => zonesLaid(sidesFinished(meshes, model), model)
