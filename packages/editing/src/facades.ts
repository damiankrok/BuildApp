/**
 * A facade as whoever looks at it sees it: whatever lies in one plane and touches — the walls of each storey, the end of a
 * wall round the corner, a frame's leg, the band under an eave, a balcony's edge — is one surface and is painted as one
 * (OWNER, 1435: "zamiast jedna płaszczyzna razem jako jedno malowanie to się dzieli na słup i górę"). It is found from the
 * compiled house, never from a list of kinds that would have to be kept up, and has no object of its own: the paint is the
 * walls' own material, and a finished side (`sideFinishes`) of what is no wall's face.
 */
import { compileBuilding, facing, flushWith, IN_PLANE_M, inZone, isPainted, sidePlane, wallBeams, type CompiledScene, type Side, type SidePlane, type Triangle } from '@buildapp/geometry'
import { pointInPolygonStrict, type CanonicalBuildingModel, type SurfaceRegion, type Wall } from '@buildapp/model'
import { wallTops } from './check.js'
import { dormerOf } from './dormers.js'
import type { EditResult, Values } from './editor.js'
import { FACE, faceOf, objectOf } from './faces.js'
import { withoutPieces } from './lines.js'
import { lookIn, lookParams, materialOf, materialWith, type Look } from './look.js'
import type { EditParam, EditSheet, Vec3 } from './protocol.js'
import { loopArea, outerEdges } from './outline.js'
import { refusal } from './wall-push.js'
import { wallOf } from './walls.js'

type Model = CanonicalBuildingModel
type Way = { x: number; z: number }
type AB = { a: number; b: number }

const scenes = new WeakMap<Model, CompiledScene>()
/** The house without what is laid piece by piece, compiled once for each model. [valid]: it has just been found to be. */
export function lightScene(model: Model, valid = false): CompiledScene {
  const known = scenes.get(model)
  if (known) return known
  const made = compileBuilding(withoutPieces(model), { valid })
  scenes.set(model, made)
  return made
}

const tops = new WeakMap<Model, ReturnType<typeof wallTops>>()
function topsOf(model: Model): ReturnType<typeof wallTops> {
  const known = tops.get(model)
  if (known) return known
  const made = wallTops(model, new Set(model.walls.filter((w) => w.topProfile).map((w) => w.id)))
  tops.set(model, made)
  return made
}

const SIDES: readonly Side[] = ['OUTER', 'INNER', 'START', 'END']
/** Things this near one another in a plane are one surface. */
const TOUCH_M = 0.06

type Box = { a0: number; a1: number; b0: number; b1: number }
export type Piece = { id: string; /** Which side of it, of a wall. */ side: Side | null; area: number; box: Box; /** Square metres seen in each material. */ worn: Map<string | undefined, number>; /** Its triangles in the plane. */ faces: AB[][] }
export type Facade = { /** The wall's side its plane is told by. */ wallId: string; side: Side; plane: SidePlane; pieces: Piece[]; box: Box }

/** So much of a wall out of doors is a side of the house however much more of it is indoors, m². */
const SEEN_M2 = 2

const middleOf = (t: Triangle): Vec3 => ({ x: (t.a.x + t.b.x + t.c.x) / 3, y: (t.a.y + t.b.y + t.c.y) / 3, z: (t.a.z + t.b.z + t.c.z) / 3 })
const areaOf = (t: Triangle): number => {
  const [ux, uy, uz, vx, vy, vz] = [t.b.x - t.a.x, t.b.y - t.a.y, t.b.z - t.a.z, t.c.x - t.a.x, t.c.y - t.a.y, t.c.z - t.a.z]
  return Math.hypot(uy * vz - uz * vy, uz * vx - ux * vz, ux * vy - uy * vx) / 2
}
const joined = (p: Box, q: Box): Box => ({ a0: Math.min(p.a0, q.a0), a1: Math.max(p.a1, q.a1), b0: Math.min(p.b0, q.b0), b1: Math.max(p.b1, q.b1) })
const touches = (p: Box, q: Box): boolean => Math.min(p.a1, q.a1) - Math.max(p.a0, q.a0) > -TOUCH_M && Math.min(p.b1, q.b1) - Math.max(p.b0, q.b0) > -TOUCH_M

/** Whether a face of [wall] is met by the open air at [p] of it: no floor lies before it and no wall stands there. */
function outdoors(model: Model, wall: Wall, p: Vec3, way: Way): boolean {
  const at = { x: p.x + way.x * 0.08, z: p.z + way.z * 0.08 }
  // the floor before a dormer lies under the roof it stands on
  if (!dormerOf(model, wall.id) && model.slabs.some((s) => s.levelId === wall.levelId && pointInPolygonStrict(at, s.polygon))) return false
  return !model.walls.some((w) => {
    if (w.id === wall.id || w.levelId !== wall.levelId) return false
    const f = sidePlane(model, w.id, 'OUTER')
    if (!f) return false
    const [a, s] = [f.at({ ...at, y: p.y }).a, -f.off({ ...at, y: p.y })]
    if (a <= 0 || a >= Math.hypot(w.end.x - w.start.x, w.end.z - w.start.z) || s <= 0 || s >= w.thickness) return false
    // over a low wall the air is open: a dormer may stand on the wall of the storey under the roof
    const top = w.topProfile ? topsOf(model).get(w.id)?.top(a, s) : undefined
    return p.y < (model.levels.find((l) => l.id === w.levelId)?.elevation ?? 0) + w.baseOffset + (top ?? w.height) + 0.01
  })
}

/** The surface [wallId]'s [side] is part of; null when that side is not seen from outside. */
export function facadeOf(model: Model, wallId: string, side: Side): Facade | null {
  const own = wallOf(model, wallId)
  const plane = sidePlane(model, wallId, side)
  if (!own || own.kind !== 'EXTERIOR' || !plane) return null
  const regions = new Map(model.surfaceRegions.map((r) => [r.id, r]))
  const meshes = lightScene(model).meshes
  // the edge of a covering is the roof's; a band finished as walls are is the facade's
  const covering = new Set(meshes.filter((m) => m.part === 'ROOF').map((m) => m.materialId))
  // a flat roof has no eave: the band round it is wall whatever it wears, or painting the roof as the band is would part them for good
  const flat = new Set(model.roofs.filter((r) => r.kind === 'FLAT').map((r) => r.id))
  // a frame's front is a thing of its own while it is of its own finish; its edge is the wall's it stands beside
  const framed = new Set(model.wallPanels.filter((p) => p.role === 'GABLE_FRAME' && p.materialId !== own.materialId && Math.abs((p.end.x - p.start.x) * plane.way.x + (p.end.z - p.start.z) * plane.way.z) < 0.1).map((p) => p.id))
  type Part = { id: string; wall: Wall | undefined; laid: boolean; worn: string | undefined; q: AB[]; area: number; open: number }
  const parts: Part[] = []
  const share = new Map<string, { area: number; open: number }>()
  const beams = wallBeams(model)
  for (const m of meshes) {
    if (!isPainted(m, beams) || (m.part === 'ROOF_TRIM' && covering.has(m.materialId) && !flat.has(m.objectId)) || framed.has(m.objectId)) continue
    const laid = regions.get(m.objectId)
    const id = laid?.hostId ?? m.objectId
    const wall = wallOf(model, id)
    if (wall && wall.kind !== 'EXTERIOR') continue
    for (const t of m.triangles) {
      if (!flushWith(plane, t)) continue
      const area = areaOf(t)
      const open = !wall || outdoors(model, wall, middleOf(t), plane.way) ? area : 0
      parts.push({ id, wall, laid: laid !== undefined, worn: m.materialId, q: [t.a, t.b, t.c].map(plane.at), area, open })
      if (laid) continue
      const all = share.get(id) ?? { area: 0, open: 0 }
      share.set(id, { area: all.area + area, open: all.open + open })
    }
  }
  const seen = (id: string): boolean => { const s = share.get(id); return s !== undefined && s.open >= s.area * 0.3 }
  // of a wall that stands mostly inside, the side of the house is what comes out
  const outcome = (id: string): boolean => !seen(id) && (share.get(id)?.open ?? 0) >= SEEN_M2 && sideOf(model, id, plane.way) === 'OUTER'
  const ofIt = new Map([...share.keys()].map((id) => [id, seen(id) ? 'ALL' : outcome(id) ? 'OPEN' : 'NONE'] as const))
  const found = new Map<string, Piece>()
  for (const { id, wall, laid, worn, q, area, open } of parts) {
    const how = ofIt.get(id) ?? 'NONE'
    if (how === 'NONE' || (how === 'OPEN' && open === 0)) continue
    const box = { a0: Math.min(...q.map((c) => c.a)), a1: Math.max(...q.map((c) => c.a)), b0: Math.min(...q.map((c) => c.b)), b1: Math.max(...q.map((c) => c.b)) }
    const p = found.get(id) ?? { id, side: wall ? sideOf(model, id, plane.way) : null, area: 0, box, worn: new Map(), faces: [] as AB[][] }
    if (!laid) {
      p.area += area
      p.faces.push(q)
    } else {
      // what a finish covers is not seen in the wall's own material
      const under = wall?.materialId
      p.worn.set(under, (p.worn.get(under) ?? 0) - area)
    }
    p.box = joined(p.box, box)
    p.worn.set(worn, (p.worn.get(worn) ?? 0) + area)
    found.set(id, p)
  }
  const seed = found.get(wallId)
  if (!seed) return null
  const pieces: Piece[] = [seed]
  const left = [...found.values()].filter((p) => p !== seed && p.area > 1e-4)
  for (let i = 0; i < pieces.length; i++) {
    for (let k = left.length - 1; k >= 0; k--) if (touches(pieces[i].box, left[k].box)) pieces.push(...left.splice(k, 1))
  }
  return { wallId, side, plane, pieces, box: pieces.map((p) => p.box).reduce(joined) }
}

const edges = new WeakMap<Facade, Vec3[][]>()
/** The line round all of it that is painted at once, whatever it is made of. */
export function edgeOf(f: Facade): Vec3[][] {
  const known = edges.get(f)
  if (known) return known
  const made = outerEdges(f.pieces.flatMap((p) => p.faces)).map((loop) => {
    const ring = loop.map(f.plane.point)
    // told as every outline is (`faces.ts`): along the foot and back along the top, which looks outwards in the viewer's frame, the model's with z turned round
    const n = ring.reduce((s, p, i) => { const q = ring[(i + 1) % ring.length]; return { x: s.x + p.y * q.z - p.z * q.y, z: s.z + p.x * q.y - p.y * q.x } }, { x: 0, z: 0 })
    return (n.x * f.plane.way.x + n.z * f.plane.way.z > 0 ? ring.reverse() : ring).map((p) => ({ x: tidied(p.x), y: tidied(p.y), z: tidied(p.z) }))
  })
  edges.set(f, made)
  return made
}
const tidied = (v: number): number => Math.round(v * 1000) / 1000 || 0

/** The side of a wall that looks [way]. */
export function sideOf(model: Model, wallId: string, way: Way): Side | null {
  return SIDES.find((s) => {
    const p = sidePlane(model, wallId, s)
    return p !== null && p.way.x * way.x + p.way.z * way.z > 0.99
  }) ?? null
}

/** The facade at a point of the house's outside, told by the biggest wall in it; null where there is none. */
export function facadeAt(model: Model, at: Vec3): Facade | null {
  let best: { t: Triangle; id: string; off: number } | null = null
  const regions = new Map(model.surfaceRegions.map((r) => [r.id, r.hostId]))
  const beams = wallBeams(model)
  for (const m of lightScene(model).meshes) {
    if (!isPainted(m, beams)) continue
    for (const t of m.triangles) {
      const n = facing(t)
      if (Math.abs(n.y) > 0.05) continue
      const off = Math.abs((at.x - t.a.x) * n.x + (at.y - t.a.y) * n.y + (at.z - t.a.z) * n.z)
      if (off > IN_PLANE_M || (best && off >= best.off - 1e-6) || !holds(t, n, at)) continue
      best = { t, id: regions.get(m.objectId) ?? m.objectId, off }
    }
  }
  if (!best) return null
  const n = facing(best.t)
  const way = { x: n.x, z: n.z }
  // the wall that was hit, else any whose side lies in that plane and whose surface has what was hit in it
  const near = model.walls.filter((w) => w.kind === 'EXTERIOR').sort((x, y) => Number(y.id === best!.id) - Number(x.id === best!.id))
  for (const w of near) {
    const side = sideOf(model, w.id, way)
    const plane = side && sidePlane(model, w.id, side)
    if (!plane || Math.abs(plane.off(at)) > IN_PLANE_M * 1.5) continue
    const f = facadeOf(model, w.id, side)
    if (f?.pieces.some((p) => p.id === best!.id)) return f
  }
  return null
}

function holds(t: Triangle, n: Vec3, p: Vec3): boolean {
  const edge = (a: Vec3, b: Vec3): number => {
    const [ex, ey, ez, px, py, pz] = [b.x - a.x, b.y - a.y, b.z - a.z, p.x - a.x, p.y - a.y, p.z - a.z]
    const l = Math.hypot(ex, ey, ez) || 1
    return ((ey * pz - ez * py) * n.x + (ez * px - ex * pz) * n.y + (ex * py - ey * px) * n.z) / l
  }
  return edge(t.a, t.b) > -0.02 && edge(t.b, t.c) > -0.02 && edge(t.c, t.a) > -0.02
}

/** The material most of it is seen in. */
export function wornBy(f: Facade): string | undefined {
  const all = new Map<string | undefined, number>()
  for (const p of f.pieces) for (const [id, area] of p.worn) all.set(id, (all.get(id) ?? 0) + area)
  return [...all].reduce((a, b) => (b[1] > a[1] ? b : a))[0]
}

/** A part of a facade the owner made: painting what it lies on leaves it. */
export const ownZone = (r: SurfaceRegion): boolean => r.spread === true || r.layer !== undefined || /-e\d+/.test(r.id)

/** The owner's zone at [at], the last laid first. */
export function zoneAt(model: Model, at: Vec3): SurfaceRegion | null {
  const here = model.surfaceRegions.filter((r) => {
    const plane = r.spread ? sidePlane(model, r.hostId, r.face) : null
    return plane !== null && Math.abs(plane.off(at)) < IN_PLANE_M * 1.5 && inZone(r, plane.at(at))
  })
  return here.sort((x, y) => (y.layer ?? 0) - (x.layer ?? 0) || (y.id < x.id ? -1 : 1))[0] ?? null
}

// --- paint ------------------------------------------------------------------------------------------------------------

/** How far a paint goes, told by itself: PLANE:x:z the surface that looks that way, SIDE:x:z all that look that way, ALL. */
const SCOPE = /^(PLANE|SIDE):(-?[\d.]+):(-?[\d.]+)$|^ALL$/
export const isScope = (v: unknown): v is string => typeof v === 'string' && SCOPE.test(v)
const told = (way: Way): string => `${Math.round(way.x * 1000) / 1000 || 0}:${Math.round(way.z * 1000) / 1000 || 0}`
export const scopesOf = (f: Facade): string[] => [`PLANE:${told(f.plane.way)}`, `SIDE:${told(f.plane.way)}`, 'ALL']

/** One surface in one material: nothing of another is left in its plane but the owner's own zones, and nothing else changes. */
function surfaced(model: Model, f: Facade, id: string): Model {
  const faces = new Set(f.pieces.filter((p) => p.side === 'OUTER').map((p) => p.id))
  const sides = new Map(f.pieces.flatMap((p) => (p.side ? [[p.id, p.side] as const] : [])))
  const inPlane = new Set(f.pieces.map((p) => p.id))
  const flush = (s: { wallId: string; side: Side }): boolean => {
    const p = sidePlane(model, s.wallId, s.side)
    return p !== null && p.way.x * f.plane.way.x + p.way.z * f.plane.way.z > 0.99 && Math.abs(f.plane.off(p.point({ a: 0, b: 0 }))) < IN_PLANE_M
  }
  const gone = new Set(model.surfaceRegions.filter((r) => !ownZone(r) && sides.get(r.hostId) === r.face).map((r) => r.id))
  const before = lightScene(model)
  const out: Model = {
    ...model,
    walls: model.walls.map((w) => (faces.has(w.id) ? { ...w, materialId: id } : w)),
    sideFinishes: [
      ...(model.sideFinishes ?? []).filter((s) => !(inPlane.has(s.hostId) && flush(s.flushWith))),
      ...f.pieces.filter((p) => p.side !== 'OUTER').map((p) => ({ hostId: p.id, flushWith: p.side ? { wallId: p.id, side: p.side } : { wallId: f.wallId, side: f.side }, materialId: id })),
    ],
  }
  if (gone.size > 0) {
    const kept = (ids: string[]): string[] => ids.filter((x) => !gone.has(x))
    out.surfaceRegions = model.surfaceRegions.filter((r) => !gone.has(r.id))
    out.relationships = model.relationships.filter((x) => !gone.has(x.from) && !gone.has(x.to))
    out.constraints = model.constraints.map((c) => (c.targetIds.some((x) => gone.has(x)) ? { ...c, targetIds: kept(c.targetIds) } : c)).filter((c) => c.targetIds.length > 0)
    out.assemblies = model.assemblies.map((a) => (a.kind === 'FACADE' && a.regionIds.some((x) => gone.has(x)) ? { ...a, regionIds: kept(a.regionIds) } : a))
  }
  // the other sides of the walls that took the material stay as they were seen
  const after = lightScene(out)
  const pins: NonNullable<Model['sideFinishes']> = []
  for (const w of model.walls) {
    if (!faces.has(w.id) || w.materialId === id) continue
    for (const side of SIDES) {
      const plane = sidePlane(model, w.id, side)
      if (side === 'OUTER' || !plane) continue
      const [was, is] = [seenIn(model, before, w, plane), seenIn(model, after, w, plane)]
      if (was !== undefined && was !== is) pins.push({ hostId: w.id, flushWith: { wallId: w.id, side }, materialId: was })
    }
  }
  const all = [...out.sideFinishes!, ...pins]
  if (all.length > 0) return { ...out, sideFinishes: all }
  const { sideFinishes: _, ...rest } = out
  return rest
}

/** The material a side of [w] is seen in from outside; undefined where it is not. */
function seenIn(model: Model, scene: CompiledScene, w: Wall, plane: SidePlane): string | undefined {
  const sizes = new Map<string, number>()
  for (const m of scene.meshes) {
    if (m.objectId !== w.id || m.part !== 'WALL' || m.materialId === undefined) continue
    for (const t of m.triangles) if (flushWith(plane, t) && outdoors(model, w, middleOf(t), plane.way)) sizes.set(m.materialId, (sizes.get(m.materialId) ?? 0) + areaOf(t))
  }
  return sizes.size === 0 ? undefined : [...sizes].reduce((a, b) => (b[1] > a[1] ? b : a))[0]
}

/** Every surface of the house's outside that looks [way] (any way without it), each once. */
function facadesTo(model: Model, way: Way | null): Facade[] {
  const out: Facade[] = []
  for (const w of model.walls) {
    if (w.kind !== 'EXTERIOR') continue
    for (const side of SIDES) {
      const plane = sidePlane(model, w.id, side)
      if (!plane || (way && plane.way.x * way.x + plane.way.z * way.z < 0.99) || out.some((f) => f.pieces.some((p) => p.id === w.id && p.side === side))) continue
      const f = facadeOf(model, w.id, side)
      if (f) out.push(f)
    }
  }
  return out
}

const wallHeld = (model: Model, target: string): Wall | undefined => {
  const w = wallOf(model, objectOf(target))
  return w?.kind === 'EXTERIOR' ? w : undefined
}

/** A SET whose `scope` is one of [scopesOf]: the paint first of all; every other number of it is the object's own editor's. */
export function paintedAcross(model: Model, target: string, values: Values): EditResult {
  const look = lookIn(values)
  const w = wallHeld(model, target)
  if (look === 'BAD' || !isScope(values.scope)) return refusal('OUT_OF_RANGE', target)
  if (!w) return refusal('NOT_EDITABLE', target)
  const [, kind = 'ALL', x, z] = SCOPE.exec(values.scope)!
  const way = kind === 'ALL' ? null : { x: Number(x), z: Number(z) }
  const side = way ? sideOf(model, w.id, way) : 'OUTER'
  const own = side && facadeOf(model, w.id, side)
  if (!own) return refusal('NOT_EDITABLE', target)
  const worn = materialOf(model, wornBy(own))
  const whole: Look = look ?? { ...(worn ? { colour: worn.color } : {}), ...(worn?.finishClass ? { finish: worn.finishClass } : {}) }
  const made = materialWith(model, worn?.id, whole)
  let m = made.model
  if (kind === 'PLANE') m = surfaced(m, own, made.id)
  else for (const f of facadesTo(m, way)) m = surfaced(m, facadeOf(m, f.wallId, f.side) ?? f, made.id)
  return { ok: true, model: m }
}

/** [after] with the bands of the flat roof [id] as they were seen in [before]: they are of the walls they lie flush with. */
export function bandsKept(before: Model, after: Model, id: string): Model {
  if (!before.roofs.some((r) => r.id === id && r.kind === 'FLAT')) return after
  const own = (f: Facade): Piece | undefined => f.pieces.find((p) => p.id === id)
  const kept = facadesTo(before, null).flatMap((f) => {
    const was = own(f)
    const now = was && facadeOf(after, f.wallId, f.side)
    const materialId = was && wornBy({ ...f, pieces: [was] })
    if (!was || !now || materialId === undefined || !own(now) || wornBy({ ...now, pieces: [own(now)!] }) === materialId) return []
    return [{ hostId: id, flushWith: { wallId: f.wallId, side: f.side }, materialId }]
  })
  return kept.length === 0 ? after : { ...after, sideFinishes: [...(after.sideFinishes ?? []).filter((s) => !kept.some((k) => k.hostId === s.hostId && k.flushWith.wallId === s.flushWith.wallId && k.flushWith.side === s.flushWith.side)), ...kept] }
}

/** The line round each slope of the roofs [ids]: what a covering is laid on, without its verges, its eaves and its underside. */
export function slopeEdges(model: Model, ids: ReadonlySet<string>): Vec3[][] {
  const planes: Array<{ n: Vec3; d: number; tris: Triangle[] }> = []
  for (const m of lightScene(model).meshes) {
    if ((m.part !== 'ROOF' && m.part !== 'ROOF_PLANE') || !(ids.has(m.objectId) || (m.solidId !== undefined && ids.has(m.solidId)))) continue
    for (const t of m.triangles) {
      const n = facing(t)
      if (n.y < 0.2) continue
      const d = n.x * t.a.x + n.y * t.a.y + n.z * t.a.z
      const p = planes.find((q) => q.n.x * n.x + q.n.y * n.y + q.n.z * n.z > 0.9999 && Math.abs(q.d - d) < 0.01)
      if (p) p.tris.push(t)
      else planes.push({ n, d, tris: [t] })
    }
  }
  return planes.flatMap(({ n, d, tris }) => {
    // seen from above, x to the right and -z up: a slope is a plan with heights
    const y = (x: number, z: number): number => (d - n.x * x - n.z * z) / n.y
    return outerEdges(tris.map((t) => [t.a, t.b, t.c].map((p) => ({ a: p.x, b: -p.z })))).filter((l) => Math.abs(loopArea(l)) > 0.3).map((l) => (loopArea(l) > 0 ? [...l].reverse() : l).map((p) => ({ x: tidied(p.a), y: tidied(y(p.a, -p.b)), z: tidied(-p.b) })))
  })
}

/** The model without finished sides of what is no longer there, or without those of [painted], a wall, a balcony or a beam with a new look of its own. */
export function sidesTidied(model: Model, painted?: string): Model {
  if (!model.sideFinishes) return model
  const ids = new Set([...model.walls, ...model.wallPanels, ...model.roofs, ...model.roofPlanes, ...model.roofEdges, ...model.balconies, ...model.linearSolids].map((o) => o.id))
  const walls = new Set(model.walls.map((w) => w.id))
  const kept = model.sideFinishes.filter((s) => ids.has(s.hostId) && walls.has(s.flushWith.wallId) && !(s.hostId === painted && (walls.has(painted) || [...model.balconies, ...model.linearSolids].some((b) => b.id === painted))))
  if (kept.length === model.sideFinishes.length) return model
  if (kept.length > 0) return { ...model, sideFinishes: kept }
  const { sideFinishes: _, ...rest } = model
  return rest
}

/** The sheet of a wall or a side of the house, with the look of the surface it is part of and how far the paint may go. */
export function withFacade(model: Model, sheet: EditSheet, f: Facade | null): EditSheet {
  if (!f || !wallHeld(model, sheet.target)) return sheet
  const look = lookParams(model, wornBy(f), 'WALL')
  const options = scopesOf(f)
  return {
    ...sheet,
    outline: edgeOf(f),
    actions: [...sheet.actions, { code: 'PART' }],
    params: [...sheet.params.filter((p) => !['colour', 'finish', 'scope'].includes(p.key)), ...look, { key: 'scope', group: 'LOOK', type: 'CHOICE', value: options[0], options } as EditParam],
  }
}

/** What a finger that paints means by a point of the house: the side of the house there, or a zone on it; null: the thing itself. */
export function paintTarget(model: Model, at: Vec3): { target: string; facade: Facade } | null {
  const f = facadeAt(model, at)
  if (!f) return null
  return { target: f.side === 'OUTER' && faceOf(model, f.wallId) ? FACE + f.wallId : f.wallId, facade: f }
}
