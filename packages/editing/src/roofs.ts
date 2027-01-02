/**
 * Roofs: every edge out and in, the pitch, the height of the eaves and of the ridge, the ridge off the middle, the
 * thickness, the shape, the colour and the covering.
 *
 * What is kept when a number changes, and why:
 * - an edge moved out runs on down its own slope (the rafters are longer); the walls and the ridge stay where they are;
 * - another pitch stretches the whole roof upwards from the height of the walls it bears on: the walls stay as high,
 *   the ridge rises or sinks, and in plan nothing moves, so hips, valleys and dormers stay where they are;
 * - the eaves' height lifts the whole roof, and the walls under it with it.
 *
 * A gable roof stated whole is stated as planes the first time one of these is asked of it (`roof-planes.ts`); a flat
 * one keeps its rectangle.
 */
import {
  ROOF_ASSEMBLY_CATALOGUE,
  ROOF_ASSEMBLY_MIN_PITCH_DEG,
  ROOF_VALLEY_FLASHING,
  assignParapetCopings,
  polygonArea,
  polygonBounds,
  rectToPolygon,
  roofPlaneDrop,
  roofPlaneSlope,
  roofPlaneTopAt,
  type AssemblyOf,
  type PlanRect,
  type Roof,
  type RoofEdge,
  type RoofPlane,
  type Vec2,
  type Vec3,
} from '@buildapp/model'
import type { EditResult, Values } from './editor.js'
import { dormerOf } from './dormers.js'
import { tidy } from './plan.js'
import type { EditParam } from './protocol.js'
import { covers, dropRoofOpenings, hostFor, meetsRoof, putRoofOpening, recutChimney } from './roof-carry.js'
import { planesFromRoof } from './roof-planes.js'
import { rework, settleRoofs, type Reworked } from './roof-rework.js'
import { dormerPlanes, edgesAt, isRidge, liftPlane, netOf, roofGroupOf, samePlane, solveNet, turnPlane, wallNormal, wallsUnder, type Net, type NetEdge } from './roof-net.js'
import { DOWN, add2, at3, deg, dot2, drop, editorOf, elevationOf, len2, lookParams, materialFor, num, paint, prune, put, rad, refuse, settle, sub2, unit2, type Finish, type HandleSpec, type Model, type NumberSpec, type Snap } from './roof-kit.js'

export const ROOF_FINISHES: readonly Finish[] = ['TILE_FLAT', 'TILE_PROFILED', 'STANDING_SEAM', 'METAL', 'MEMBRANE']
/** What a flat roof is covered with: no tile lies on one. What it wears already stays among them. */
export const FLAT_ROOF_FINISHES: readonly Finish[] = ['MEMBRANE', 'STANDING_SEAM', 'METAL']
const flatFinishes = (m: Model, materialId: string | undefined): readonly Finish[] => {
  const worn = m.materials.find((x) => x.id === materialId)?.finishClass as Finish | undefined
  return !worn || FLAT_ROOF_FINISHES.includes(worn) ? FLAT_ROOF_FINISHES : [...FLAT_ROOF_FINISHES, worn]
}
const UP = { x: 0, y: 1, z: 0 }

// ---------------------------------------------------------------------------
// The roof an object belongs to
// ---------------------------------------------------------------------------

/** The planes of the pitched roof [id] names: a plane of it, its assembly, one of its edges. Empty for anything else. */
export function roofOf(m: Model, id: string): string[] {
  if (dormerOf(m, id)) return []
  const a = m.assemblies.find((x) => x.id === id)
  const plane = m.roofPlanes.find((p) => p.id === id)?.id ?? (a?.kind === 'ROOF' ? a.planeIds[0] : undefined) ?? m.roofEdges.find((e) => e.id === id)?.planeIds[0]
  if (plane === undefined || dormerPlanes(m).has(plane)) return []
  const group = roofGroupOf(m, plane)
  // an assembly may hold roofs that do not touch: they are one roof to whoever tapped it
  if (a?.kind === 'ROOF') for (const p of a.planeIds) if (!group.includes(p)) group.push(...roofGroupOf(m, p).filter((q) => !group.includes(q)))
  return m.roofPlanes.filter((p) => group.includes(p.id)).map((p) => p.id)
}

const planesOf = (m: Model, ids: readonly string[]): RoofPlane[] => m.roofPlanes.filter((p) => ids.includes(p.id))

// ---------------------------------------------------------------------------
// The edges that move together
// ---------------------------------------------------------------------------

type Side = { key: string; edges: NetEdge[]; /** out over the wall under it, metres */ overhang: number; eave: boolean; ref: NetEdge; /** the wall it is measured from */ wall: string }

/** Free edges that share a corner across a ridge, a hip or a valley, or lie in one eave, move as one. */
function edgeGroups(net: Net): NetEdge[][] {
  const free = net.edges.flat().filter((e) => e.kind !== 'JOIN')
  const parent = free.map((_, i) => i)
  const root = (i: number): number => (parent[i] === i ? i : (parent[i] = root(parent[i])))
  const join = (a: NetEdge, b: NetEdge): void => {
    const [i, j] = [free.indexOf(a), free.indexOf(b)]
    if (i >= 0 && j >= 0) parent[root(i)] = root(j)
  }
  for (const e of net.edges.flat()) {
    if (e.kind !== 'JOIN') continue
    for (const v of [e.a, e.b]) {
      const here = edgesAt(net, v).filter((f) => f.kind !== 'JOIN')
      for (const f of here) for (const g of here) if (f.p === e.p && g.p === e.across) join(f, g)
    }
  }
  for (const f of free) for (const g of free) if (f !== g && f.kind === 'EAVE' && g.kind === 'EAVE' && samePlane(net.planes[f.p], net.planes[g.p])) join(f, g)
  const by = new Map<number, NetEdge[]>()
  free.forEach((e, i) => by.set(root(i), [...(by.get(root(i)) ?? []), e]))
  return [...by.values()]
}

const normals = (edges: readonly NetEdge[]): number => {
  const seen: Vec2[] = []
  for (const e of edges) if (!seen.some((n) => dot2(n, e.out) > 0.999)) seen.push(e.out)
  return seen.length
}

const sideName = (n: Vec2): string => (Math.abs(n.x) >= Math.abs(n.z) ? (n.x < 0 ? 'MinX' : 'MaxX') : n.z < 0 ? 'MinZ' : 'MaxZ')

/** The roof's edges as the owner moves them: one number each, how far it stands out over the wall. */
function sidesOf(m: Model, net: Net): Side[] {
  const out: Side[] = []
  const groups = edgeGroups(net).sort((a, b) => Math.max(...b.map((e) => len2(sub2(e.b, e.a)))) - Math.max(...a.map((e) => len2(sub2(e.b, e.a)))))
  for (const edges of groups) {
    const under = edges.flatMap((e) => wallsUnder(m, net, e).slice(0, 1).map((w) => ({ e, w })))
    const best = under.sort((a, b) => Math.abs(a.w.overhang) - Math.abs(b.w.overhang))[0]
    if (!best) continue
    const name = normals(edges) > 1 ? null : sideName(best.e.out)
    const key = [...(name === null ? ['overhang'] : [`overhang${name}`, `edge${name}`])].find((k) => !out.some((s) => s.key === k))
    if (!key) continue
    out.push({ key, edges, overhang: best.w.overhang, eave: best.e.kind === 'EAVE', ref: best.e, wall: best.w.wall.id })
  }
  return out
}

/** The planes with one side's edges [by] metres further out; eaves of one side stay level with each other. */
function extend(net: Net, moves: ReadonlyArray<{ side: Side; by: number }>): RoofPlane[] | null {
  const shift = new Map<NetEdge, number>()
  for (const { side, by } of moves) {
    const t = roofPlaneSlope(net.planes[side.ref.p])
    for (const e of side.edges) {
      const k = side.eave && e.kind === 'EAVE' ? t / Math.max(1e-6, roofPlaneSlope(net.planes[e.p])) : 1
      shift.set(e, by * k)
    }
  }
  return solveNet(net, net.planes, (e) => shift.get(e) ?? 0)
}

// ---------------------------------------------------------------------------
// Pitch, ridge, eaves
// ---------------------------------------------------------------------------

type Ridge = { p: number; q: number; a: Vec2; b: Vec2; y: number }

function mainRidge(net: Net, near?: number): Ridge | null {
  const all = net.edges.flat().filter((e) => isRidge(net, e))
  const mine = near === undefined ? [] : all.filter((e) => samePlane(net.planes[e.p], net.planes[near]) || samePlane(net.planes[e.across as number], net.planes[near]))
  const best = (mine.length > 0 ? mine : all).sort((a, b) => len2(sub2(b.b, b.a)) - len2(sub2(a.b, a.a)))[0]
  return best ? { p: best.p, q: best.across as number, a: best.a, b: best.b, y: roofPlaneTopAt(net.planes[best.p], best.a.x, best.a.z) } : null
}

/** Where a slope bears on its wall: a plan point on the wall's outer line, or on its eave where no wall stands under it. */
function pivotOf(m: Model, net: Net, p: number): { at: Vec2; onWall: boolean } {
  const same = net.planes.flatMap((q, i) => (samePlane(net.planes[p], q) ? [i] : []))
  const eaves = same.flatMap((i) => net.edges[i].filter((e) => e.kind === 'EAVE'))
  const walls = eaves.flatMap((e) => wallsUnder(m, net, e).slice(0, 1).map((w) => ({ e, w }))).sort((a, b) => Math.abs(a.w.overhang) - Math.abs(b.w.overhang))
  if (walls.length > 0) return { at: add2(walls[0].e.a, walls[0].e.out, -walls[0].w.overhang), onWall: true }
  const e = eaves[0]
  return { at: e ? e.a : { x: net.planes[p].datum.x, z: net.planes[p].datum.z }, onWall: false }
}

/** The planes [which] turned to other pitches (`to`: tangent of the pitch, from the plane's own), held as `pivotOf` says. */
function turned(m: Model, net: Net, which: readonly number[], to: (p: number) => number): RoofPlane[] {
  const out = [...net.planes]
  for (const p of which) {
    const P = net.planes[p]
    const pitch = deg(Math.atan(to(p)))
    const pivot = pivotOf(m, net, p)
    const rise = pivot.onWall ? roofPlaneDrop({ pitchDeg: pitch, thickness: P.thickness }) - roofPlaneDrop(P) : 0
    // the thin covering over a gable frame is one surface with the slope beside it, not another depth under it
    const deep = net.planes.find((q) => samePlane(P, q) && q.thickness > P.thickness + 1e-6)
    const next = turnPlane(P, pitch, pivot.at, deep && pivot.onWall ? roofPlaneDrop({ pitchDeg: pitch, thickness: deep.thickness }) - roofPlaneDrop(deep) : rise)
    out[p] = deep ? { ...next, thickness: roofPlaneDrop(P) * Math.cos(rad(pitch)) } : next
  }
  return out
}

/** How much deeper the deepest plate stands under its top at slopes [k] times as steep: the roof is raised by it, off its walls. */
const deeper = (net: Net, k: number, thicker = 0): number => {
  const plates = net.planes.filter((p) => p.thickness > 0.1)
  const deepest = (by: number, times: number): number => Math.max(0, ...plates.map((p) => roofPlaneDrop({ thickness: p.thickness + by, pitchDeg: deg(Math.atan(roofPlaneSlope(p) * times)) })))
  return deepest(thicker, k) - deepest(0, 1)
}

/** The whole roof [k] times as steep, stretched upwards from the height at which it bears on its walls. */
function stretched(m: Model, net: Net, on: number, k: number): RoofPlane[] {
  const pivot = pivotOf(m, net, on)
  const y0 = roofPlaneTopAt(net.planes[on], pivot.at.x, pivot.at.z)
  const rise = deeper(net, k)
  return net.planes.map((p) => {
    const pitchDeg = deg(Math.atan(roofPlaneSlope(p) * k))
    // the thin covering over a gable frame stays as thin as it looks from the front
    const thickness = p.thickness > 0.1 ? p.thickness : roofPlaneDrop(p) * Math.cos(rad(pitchDeg))
    return { ...p, pitchDeg, thickness, datum: { ...p.datum, y: y0 + (p.datum.y - y0) * k + rise } }
  })
}

/** How many times as steep the roof has to be for its main ridge to stand at [y]. */
function steepness(m: Model, net: Net, r: Ridge, y: number): number | null {
  const at = (k: number): number => roofPlaneTopAt(stretched(m, net, r.p, k)[r.p], r.a.x, r.a.z)
  let [lo, hi] = [0.05, 8]
  if (at(lo) > y || at(hi) < y) return null
  for (let n = 0; n < 60; n++) {
    const k = (lo + hi) / 2
    if (at(k) < y) lo = k
    else hi = k
  }
  return (lo + hi) / 2
}

/** A gable and nothing else: two surfaces facing away from each other. */
const plainGable = (net: Net): Ridge | null => {
  const surfaces: RoofPlane[] = []
  for (const p of net.planes) if (!surfaces.some((q) => samePlane(p, q))) surfaces.push(p)
  return surfaces.length === 2 && dot2(surfaces[0].downslope, surfaces[1].downslope) < -0.999 ? mainRidge(net) : null
}

/** How far the ridge stands off the middle between the two walls, towards the side the second plane falls to. */
function ridgeOffset(m: Model, net: Net, r: Ridge): { value: number; half: number; towards: Vec2; pivots: [Vec2, Vec2] } {
  const [a, b] = [pivotOf(m, net, r.p).at, pivotOf(m, net, r.q).at]
  const towards = net.planes[r.q].downslope
  const [ta, tb, t] = [dot2(a, towards), dot2(b, towards), dot2(r.a, towards)]
  return { value: t - (ta + tb) / 2, half: Math.abs(tb - ta) / 2, towards, pivots: [a, b] }
}

function offsetRidge(m: Model, net: Net, r: Ridge, to: number): RoofPlane[] {
  const o = ridgeOffset(m, net, r)
  const mid = (dot2(o.pivots[0], o.towards) + dot2(o.pivots[1], o.towards)) / 2
  const line = mid + to
  let planes = [...net.planes]
  // the ridge keeps its height; each slope runs from its wall to the new line (a few turns settle the plate's own depth)
  for (let n = 0; n < 12; n++) {
    const now = planes
    planes = turned(m, net, net.planes.map((_, i) => i), (p) => {
      const pivot = dot2(net.planes[p].downslope, o.towards) > 0 ? o.pivots[1] : o.pivots[0]
      const run = Math.abs(line - dot2(pivot, o.towards))
      return Math.max(0.02, (r.y - roofPlaneTopAt(now[p], pivot.x, pivot.z)) / Math.max(0.1, run))
    })
  }
  return planes
}

// ---------------------------------------------------------------------------
// The shape
// ---------------------------------------------------------------------------

export type Shape = 'GABLE' | 'HIP' | 'SHED' | 'FLAT'

type Plain = { rect: PlanRect; shape: Shape; alongX: boolean; low: RoofPlane; high?: RoofPlane; ends: RoofPlane[]; eaveY: number; tan: number }

/** A roof over one rectangle, with one of the four shapes; null for anything else. */
function plainRoof(m: Model, net: Net): Plain | null {
  const all = net.planes.flatMap((p) => p.boundary)
  const rect = polygonBounds(all)
  const area = net.planes.reduce((s, p) => s + polygonArea(p.boundary), 0)
  if (Math.abs(area - (rect.maxX - rect.minX) * (rect.maxZ - rect.minZ)) > 0.02 * area) return null
  const eaves = net.edges.flat().filter((e) => e.kind === 'EAVE')
  const y = (e: NetEdge): number => roofPlaneTopAt(net.planes[e.p], e.a.x, e.a.z)
  if (net.planes.length === 1) {
    const [p] = net.planes
    const alongX = Math.abs(p.downslope.z) > 0.5
    return { rect, shape: p.pitchDeg < 0.01 ? 'FLAT' : 'SHED', alongX, low: p, ends: [], eaveY: p.pitchDeg < 0.01 ? p.datum.y : y(eaves[0]), tan: roofPlaneSlope(p) }
  }
  if (m.wallPanels.some((w) => w.role === 'GABLE_FRAME' && w.hostId !== undefined && m.assemblies.some((a) => a.kind === 'ROOF' && a.id === w.hostId && net.planes.some((p) => a.planeIds.includes(p.id))))) return null
  const r = mainRidge(net)
  if (!r || eaves.some((e) => Math.abs(y(e) - y(eaves[0])) > 5e-3)) return null
  const [P, Q] = [net.planes[r.p], net.planes[r.q]]
  const lowFirst = P.downslope.x + P.downslope.z < 0
  const [low, high] = lowFirst ? [P, Q] : [Q, P]
  const base = { rect, alongX: Math.abs(P.downslope.z) > 0.5, low, high, eaveY: y(eaves[0]), tan: roofPlaneSlope(P) }
  if (net.planes.length === 2) return { ...base, shape: 'GABLE', ends: [] }
  if (net.planes.length === 4) return { ...base, shape: 'HIP', ends: net.planes.filter((p) => p !== P && p !== Q) }
  return null
}

const without = (n: number): number => (n === 0 ? 0 : n)

/** The roof stated again in another shape over the same rectangle, its planes that stay keeping their ids. */
function reshape(m: Model, net: Net, plain: Plain, shape: Shape): Reworked {
  const { rect, alongX, low } = plain
  const [c0, c1, a0, a1] = alongX ? [rect.minZ, rect.maxZ, rect.minX, rect.maxX] : [rect.minX, rect.maxX, rect.minZ, rect.maxZ]
  const P = (a: number, c: number): Vec2 => (alongX ? { x: a, z: c } : { x: c, z: a })
  const mid = (c0 + c1) / 2
  const half = (c1 - c0) / 2
  const stem = low.id.replace(/(-plane)?-(low|high|minX|maxX|minZ|maxZ)$/, '')
  const owner = m.assemblies.find((a): a is AssemblyOf<'ROOF'> => a.kind === 'ROOF' && a.planeIds.includes(low.id))
  const free = (id: string): string => (m.roofPlanes.some((p) => p.id === id) && !net.at.has(id) ? `${id}-1` : id)
  const highId = plain.high?.id ?? free(`${stem}-plane-high`)
  const plane = (id: string, boundary: Vec2[], at: Vec2, fall: Vec2, tan: number): RoofPlane => {
    const has = net.planes.find((p) => p.id === id) ?? low
    return { ...has, id, boundary, datum: at3(at, plain.eaveY), pitchDeg: deg(Math.atan(tan)), downslope: { x: without(fall.x), z: without(fall.z) }, thickness: low.thickness }
  }
  const was = plain.shape === 'FLAT' ? Math.tan(rad(35)) : plain.shape === 'SHED' && shape !== 'SHED' ? plain.tan * 2 : plain.tan
  let planes: RoofPlane[]
  if (shape === 'FLAT') planes = [plane(low.id, rectToPolygon(rect), P(a0, c0), P(0, -1), 0)]
  else if (shape === 'SHED') planes = [plane(low.id, [P(a0, c0), P(a1, c0), P(a1, c1), P(a0, c1)], P(a0, c0), P(0, -1), was / 2)]
  else if (shape === 'GABLE') planes = [plane(low.id, [P(a0, c0), P(a1, c0), P(a1, mid), P(a0, mid)], P(a0, c0), P(0, -1), was), plane(highId, [P(a0, mid), P(a1, mid), P(a1, c1), P(a0, c1)], P(a0, c1), P(0, 1), was)]
  else {
    // a hip runs as far along the ridge as the slopes run across it: one pitch all round
    if (a1 - a0 < 2 * half + 0.3) return { refusal: { code: 'UNSUPPORTED_SHAPE' } }
    const [r0, r1] = [a0 + half, a1 - half]
    const ends = [...plain.ends].sort((p, q) => dot2(p.downslope, P(1, 0)) - dot2(q.downslope, P(1, 0)))
    planes = [
      plane(low.id, [P(a0, c0), P(a1, c0), P(r1, mid), P(r0, mid)], P(a0, c0), P(0, -1), was),
      plane(highId, [P(r0, mid), P(r1, mid), P(a1, c1), P(a0, c1)], P(a0, c1), P(0, 1), was),
      plane(ends[0]?.id ?? free(`${stem}-plane-end-min`), [P(a0, c1), P(a0, c0), P(r0, mid)], P(a0, c0), P(-1, 0), was),
      plane(ends[1]?.id ?? free(`${stem}-plane-end-max`), [P(a1, c0), P(a1, c1), P(r1, mid)], P(a1, c0), P(1, 0), was),
    ]
  }
  const ids = planes.map((p) => p.id)
  const lost = net.planes.map((p) => p.id).filter((id) => !ids.includes(id))
  for (const d of m.assemblies) {
    if (d.kind !== 'DORMER' || !net.at.has(d.hostPlaneIds[0])) continue
    if (shape === 'FLAT' || lost.includes(d.hostPlaneIds[0])) return { refusal: { code: 'HOLDS_OTHERS', target: d.id } }
  }
  const module = owner?.module ?? ROOF_ASSEMBLY_CATALOGUE.RAFTER_TILED
  const tiled = planes[0].pitchDeg >= ROOF_ASSEMBLY_MIN_PITCH_DEG && planes[0].thickness >= module.rafter.depth
  let out: Model = drop(m, 'roofPlanes', lost)
  out = put(out, 'roofPlanes', ...planes)
  // the edges are the new shape's: stated again, an id staying with the edge that is still there
  const oldEdges = m.roofEdges.filter((e) => e.planeIds.every((id) => net.at.has(id)))
  const edges = owner || oldEdges.length > 0 ? statedEdges(netOf(planes), oldEdges, owner?.id ?? stem) : []
  out = boardsAlong(m, put(drop(out, 'roofEdges', oldEdges.map((e) => e.id)), 'roofEdges', ...edges), oldEdges, edges)
  // every wall under it ends at whichever plane stands over it now
  const list = covers(m)
  out = {
    ...out,
    walls: out.walls.map((w) => {
      const follows = w.topProfile?.kind === 'FOLLOW_ROOF_PLANES' && w.topProfile.planeIds.some((id) => net.at.has(id))
      if (follows && w.topProfile?.kind === 'FOLLOW_ROOF_PLANES') return { ...w, topProfile: { kind: 'FOLLOW_ROOF_PLANES' as const, planeIds: [...w.topProfile.planeIds.filter((id) => !net.at.has(id)), ...ids] } }
      if (w.kind !== 'EXTERIOR' || !meetsRoof(m, w, list) || dormerOf(m, w.id)) return w
      const c = add2(add2(w.start, sub2(w.end, w.start), 0.5), wallNormal(w), -w.thickness / 2)
      return net.planes.some((p) => list.some((x) => x.id === p.id && x.covers(c))) ? { ...w, topProfile: { kind: 'FOLLOW_ROOF_PLANES' as const, planeIds: ids } } : w
    }),
    assemblies: out.assemblies.map((a) => (owner && a.id === owner.id ? { ...owner, planeIds: ids, edgeIds: [...owner.edgeIds.filter((x) => !oldEdges.some((e) => e.id === x)), ...edges.map((e) => e.id)], classification: shape, ...(tiled ? { module } : { module: undefined }) } : a)),
    relationships: out.relationships.filter((r) => !lost.includes(r.from) && !lost.includes(r.to)),
  }
  out = { ...out, assemblies: out.assemblies.map((a) => JSON.parse(JSON.stringify(a)) as typeof a) }
  for (const o of m.roofOpenings) {
    if (!net.at.has(o.roofId) || o.kind === 'DORMER') continue
    const host = hostFor(out, o.footprint, ids)
    if (host) out = putRoofOpening(out, { ...(out.roofOpenings.find((x) => x.id === o.id) ?? o), roofId: host })
    else if (o.kind === 'ROOFLIGHT') return { refusal: { code: 'HOLDS_OTHERS', target: o.id } }
    else out = dropRoofOpenings(out, [o.id])
  }
  for (const w of out.walls) if (w.topProfile?.kind === 'FOLLOW_ROOF_PLANES' && w.topProfile.planeIds.some((id) => ids.includes(id))) {
    // room for a gable to rise into: the roof cuts it to its own height
    const need = Math.max(...planes.flatMap((p) => p.boundary.map((q) => roofPlaneTopAt(p, q.x, q.z)))) - elevationOf(out, w.levelId) - w.baseOffset
    if (w.kind === 'EXTERIOR' && w.height < need) out = put(out, 'walls', { ...w, height: need })
  }
  const done = settleRoofs(m, out, new Map())
  if ('refusal' in done) return done
  let model = done.model
  for (const c of m.chimneys) if (m.roofOpenings.some((o) => o.throughId === c.id && net.at.has(o.roofId))) model = recutChimney(model, c.id)
  return { model }
}

/**
 * The boards that ran along edges which are no more: each runs on along the edges that stand in their place, as far beside
 * and below them as it was. Where an eave steps out for a part of a wall, its board does too.
 */
export function boardsAlong(before: Model, m: Model, was: readonly RoofEdge[], now: readonly RoofEdge[]): Model {
  const gone = new Map(was.filter((e) => !now.some((x) => x.id === e.id)).map((e) => [e.id, e]))
  if (!m.linearSolids.some((s) => s.hostId !== undefined && gone.has(s.hostId))) return m
  const fall = (from: Model, e: RoofEdge): Vec2 => from.roofPlanes.find((p) => p.id === e.planeIds[0])?.downslope ?? { x: 0, z: 0 }
  const taken = new Set(m.linearSolids.map((s) => s.id))
  return {
    ...m,
    linearSolids: m.linearSolids.flatMap((s) => {
      const old = s.hostId === undefined ? undefined : gone.get(s.hostId)
      if (!old) return [s]
      const u = unit2(sub2(old.end, old.start))
      const along = (p: Vec2): number => dot2(sub2(p, old.start), u)
      const [t0, t1] = [along(s.start), along(s.end)]
      const [lo, hi] = [Math.min(t0, t1), Math.max(t0, t1)]
      const rise = (old.end.y - old.start.y) / Math.max(len2(sub2(old.end, old.start)), 1e-9)
      const runs = now
        .filter((e) => e.kind === old.kind && Math.abs(dot2(unit2(sub2(e.end, e.start)), u)) > 0.9999 && dot2(fall(m, e), fall(before, old)) > 0.99)
        .map((e) => {
          const [a, b] = along(e.start) < along(e.end) ? [e.start, e.end] : [e.end, e.start]
          const off = sub2(a, add2(old.start, u, along(a)))
          return { id: e.id, from: along(a), to: along(b), by: { x: off.x, y: a.y - (old.start.y + rise * along(a)), z: off.z } }
        })
        .filter((r) => Math.min(r.to, hi) - Math.max(r.from, lo) > 0.02)
        .sort((x, y) => x.from - y.from)
      // no edge like it is left: it is a board of the slope
      if (runs.length === 0) return [{ ...s, hostId: m.roofPlanes.some((p) => p.id === old.planeIds[0]) ? old.planeIds[0] : undefined }]
      return runs.map((r, i) => {
        // what stood past the ends of the edge still does
        const [a, b] = [i === 0 ? lo : Math.max(r.from, lo), i === runs.length - 1 ? hi : Math.min(r.to, hi)]
        const at = (t: number): Vec3 => {
          const k = (t - t0) / (t1 - t0)
          return { x: tidy(s.start.x + (s.end.x - s.start.x) * k + r.by.x), y: tidy(s.start.y + (s.end.y - s.start.y) * k + r.by.y), z: tidy(s.start.z + (s.end.z - s.start.z) * k + r.by.z) }
        }
        let id = s.id
        for (let n = 2; i > 0 && taken.has(id); n++) id = `${s.id}-${n}`
        taken.add(id)
        const [p, q] = t0 < t1 ? [a, b] : [b, a]
        const { startCut, endCut, ...rest } = s
        return { ...rest, id, hostId: r.id, start: at(p), end: at(q), ...(startCut && p === t0 ? { startCut } : {}), ...(endCut && q === t1 ? { endCut } : {}) }
      })
    }),
  }
}

/** The edges of a net as the model states them, reusing the ids of [old] edges that lie on the same line of the same planes. */
export function statedEdges(net: Net, old: readonly RoofEdge[], stem: string): RoofEdge[] {
  const out: RoofEdge[] = []
  const left = [...old]
  const taken = new Set(old.map((e) => e.id))
  for (const e of net.edges.flat()) {
    if (e.kind === 'JOIN' && (e.flush || e.p > (e.across as number))) continue
    const P = net.planes[e.p]
    const [start, end] = [at3(e.a, roofPlaneTopAt(P, e.a.x, e.a.z)), at3(e.b, roofPlaneTopAt(P, e.b.x, e.b.z))]
    const level = Math.abs(start.y - end.y) < 1e-6
    let kind: RoofEdge['kind']
    let planeIds = [P.id]
    if (e.kind === 'JOIN') {
      const Q = net.planes[e.across as number]
      const v = add2(add2(e.a, sub2(e.b, e.a), 0.5), e.out, -0.1)
      const convex = roofPlaneTopAt(Q, v.x, v.z) > roofPlaneTopAt(P, v.x, v.z)
      kind = !convex ? 'VALLEY' : level ? 'RIDGE' : 'HIP'
      planeIds = [P.id, Q.id]
    } else kind = P.pitchDeg < 0.01 ? 'EAVE' : e.kind === 'EAVE' ? 'EAVE' : e.kind === 'VERGE' ? 'VERGE' : 'BOUNDARY'
    const k = left.findIndex((o) => o.kind === kind && o.planeIds.length === planeIds.length && o.planeIds.every((id) => planeIds.includes(id)) && (planeIds.length === 2 || len2(sub2(add2(o.start, sub2(o.end, o.start), 0.5), add2(start, sub2(end, start), 0.5))) < 1))
    const has = k >= 0 ? left.splice(k, 1)[0] : undefined
    let id = has?.id ?? `${stem}-${kind.toLowerCase()}-${P.id.slice(P.id.lastIndexOf('-') + 1)}`
    for (let n = 2; !has && taken.has(id); n++) id = `${stem}-${kind.toLowerCase()}-${P.id.slice(P.id.lastIndexOf('-') + 1)}-${n}`
    taken.add(id)
    out.push({ ...(has ?? { id }), kind, planeIds, start, end })
  }
  return out
}

// ---------------------------------------------------------------------------
// The editor of pitched roofs
// ---------------------------------------------------------------------------

const TURNS = ['pitch', 'ridgeHeight', 'ridgeOffset'] as const

/** The model with the roof of [id] in planes, and the planes: a roof stated whole is restated on the way. */
function asPlanes(m: Model, id: string): { model: Model; ids: string[]; tapped: string } | null {
  if (m.roofs.some((r) => r.id === id)) {
    const model = planesFromRoof(m, id)
    return model ? { model, ids: roofOf(model, id), tapped: id } : null
  }
  const ids = roofOf(m, id)
  return ids.length > 0 ? { model: m, ids, tapped: id } : null
}

function applyPitched(m: Model, id: string, values: Values): EditResult {
  const got = asPlanes(m, id)
  if (!got) return refuse('NOT_EDITABLE', id)
  let out = got.model
  const step = (next: (net: Net, now: Model) => RoofPlane[] | null): EditResult | null => {
    const net = netOf(planesOf(out, got.ids))
    const solved = next(net, out)
    if (!solved) return refuse('ROOF_WOULD_BREAK', id)
    const done = rework(out, out, net, solved)
    if ('refusal' in done) return { ok: false, refusal: done.refusal }
    out = done.model
    return null
  }
  const tappedPlane = (net: Net): number | undefined => net.at.get(got.tapped)

  if (typeof values.roofShape === 'string') {
    const net = netOf(planesOf(out, got.ids))
    const plain = plainRoof(out, net)
    if (!plain) return refuse('UNSUPPORTED_SHAPE', id)
    const done = reshape(out, net, plain, values.roofShape as Shape)
    if ('refusal' in done) return { ok: false, refusal: { target: id, ...done.refusal } }
    out = done.model
    got.ids = roofOf(out, out.roofPlanes.some((p) => p.id === got.tapped) || out.assemblies.some((a) => a.id === got.tapped) ? got.tapped : plain.low.id)
  }
  if ('thickness' in values) {
    const bad = step((net) => {
      const from = Math.max(...net.planes.map((p) => p.thickness))
      const by = num(values, 'thickness', from) - from
      // its underside stays on the walls: it grows upwards
      const rise = deeper(net, 1, by)
      return net.planes.map((p) => liftPlane(p.thickness > 0.1 ? { ...p, thickness: p.thickness + by } : p, rise))
    })
    if (bad) return bad
  }
  if ('eaveHeight' in values) {
    const bad = step((net, now) => {
      const by = num(values, 'eaveHeight', 0) - numbersOf(now, net, tappedPlane(net)).eaveHeight
      return net.planes.map((p) => liftPlane(p, by))
    })
    if (bad) return bad
  }
  for (const key of TURNS) {
    if (!(key in values)) continue
    const bad = step((net, now) => {
      const r = mainRidge(net, tappedPlane(net))
      if (key === 'pitch') {
        const on = tappedPlane(net) ?? r?.p ?? 0
        return solveNet(net, stretched(now, net, on, Math.tan(rad(num(values, 'pitch', 0))) / roofPlaneSlope(net.planes[on])), () => 0)
      }
      if (!r) return null
      if (key === 'ridgeHeight') {
        const k = steepness(now, net, r, num(values, 'ridgeHeight', r.y))
        return k === null ? null : solveNet(net, stretched(now, net, r.p, k), () => 0)
      }
      return solveNet(net, offsetRidge(now, net, r, num(values, 'ridgeOffset', 0)), () => 0)
    })
    if (bad) return bad
  }
  if ('slide' in values) {
    const bad = step((net, now) => {
      const s = shiftOf(sidesOf(now, net))
      const by = num(values, 'slide', 0)
      return s ? extend(net, [{ side: s.on, by }, { side: s.back, by: -by }]) : null
    })
    if (bad) return bad
  }
  const sideKeys = Object.keys(values).filter((k) => k.startsWith('overhang') || k.startsWith('edge'))
  if (sideKeys.length > 0) {
    const bad = step((net, now) => {
      const sides = sidesOf(now, net)
      const moves = sideKeys.flatMap((k) => {
        const side = sides.find((s) => s.key === k)
        return side ? [{ side, by: num(values, k, side.overhang) - side.overhang }] : []
      })
      return moves.length === sideKeys.length ? extend(net, moves) : null
    })
    if (bad) return bad
  }
  if ('colour' in values || 'finish' in values) out = paintRoof(out, got.ids, values)
  return settle(out)
}

/** The covering of the whole roof: its planes, its dormers' roofs, and the boards that were of the same material. */
function paintRoof(m: Model, ids: readonly string[], values: Values): Model {
  const mat = m.roofPlanes.find((p) => p.id === ids[0])?.materialId
  const dormers = m.assemblies.flatMap((a) => (a.kind === 'DORMER' && ids.includes(a.hostPlaneIds[0]) ? [a.localRoofAssemblyId] : []))
  const own = m.assemblies.flatMap((a) => (a.kind === 'ROOF' && dormers.includes(a.id) ? a.planeIds : []))
  const edges = new Set(m.roofEdges.filter((e) => e.planeIds.some((p) => ids.includes(p))).map((e) => e.id))
  const boards = m.linearSolids.filter((s) => s.hostId !== undefined && edges.has(s.hostId) && s.materialId === mat).map((s) => s.id)
  let out = paint(m, 'roofPlanes', [...ids, ...own.filter((p) => m.roofPlanes.find((x) => x.id === p)?.materialId === mat)], values)
  out = paint(out, 'linearSolids', boards, values)
  return out
}

type RoofNumbers = { pitch: number; eaveHeight: number; ridgeHeight?: number; ridgeOffset?: { value: number; half: number; towards: Vec2 }; thickness: number; ridge: Ridge | null; eaves: NetEdge[] }

function numbersOf(m: Model, net: Net, tapped: number | undefined): RoofNumbers {
  const ridge = mainRidge(net, tapped)
  const p = tapped ?? ridge?.p ?? 0
  const eaves = net.edges.flat().filter((e) => e.kind === 'EAVE')
  const mine = eaves.filter((e) => samePlane(net.planes[e.p], net.planes[p]))
  const e = mine[0] ?? eaves[0]
  const eaveHeight = e ? roofPlaneTopAt(net.planes[e.p], e.a.x, e.a.z) : net.planes[p].datum.y
  const gable = plainGable(net)
  return {
    pitch: net.planes[p].pitchDeg,
    eaveHeight,
    ...(ridge ? { ridgeHeight: ridge.y } : {}),
    ...(gable ? { ridgeOffset: ridgeOffset(m, net, gable) } : {}),
    thickness: Math.max(...net.planes.map((q) => q.thickness)),
    ridge,
    eaves,
  }
}

/** The two gable ends a roof may be moved between along its ridge: one runs out by as much as the other draws in. */
const shiftOf = (sides: readonly Side[]): { on: Side; back: Side } | null => {
  const ends = sides.filter((s) => !s.eave)
  return ends.length === 2 && dot2(ends[0].edges[0].out, ends[1].edges[0].out) < -0.999 ? { on: ends[0], back: ends[1] } : null
}

const isPitched = (m: Model, id: string): boolean => roofOf(m, id).length > 0 || m.roofs.some((r) => r.id === id && r.kind === 'GABLE')

export const PITCHED_ROOF_EDITOR = editorOf({
  takes: isPitched,
  describe(m, id) {
    const got = asPlanes(m, id)
    if (!got) {
      // a roof this editor cannot state as planes still takes a colour
      const r = m.roofs.find((x) => x.id === id)
      return r ? { kind: 'ROOF', name: r.name ?? null, numbers: [], others: lookParams(m, r.materialId, ROOF_FINISHES) } : null
    }
    const model = got.model
    const net = netOf(planesOf(model, got.ids))
    const n = numbersOf(model, net, net.at.get(id))
    const sides = sidesOf(model, net)
    const plain = plainRoof(model, net)
    const numbers: NumberSpec[] = []
    const flat = n.pitch < 0.01
    if (!flat) numbers.push({ key: 'pitch', group: 'SHAPE', type: 'ANGLE', value: n.pitch, lo: 5, hi: 65 })
    numbers.push({ key: 'eaveHeight', group: 'PLACE', type: 'LENGTH', value: n.eaveHeight, lo: 1.8, hi: n.eaveHeight + 4 })
    if (n.ridgeHeight !== undefined) numbers.push({ key: 'ridgeHeight', group: 'PLACE', type: 'LENGTH', value: n.ridgeHeight, lo: n.eaveHeight + 0.3, hi: n.ridgeHeight + 5 })
    if (n.ridgeOffset) numbers.push({ key: 'ridgeOffset', group: 'SHAPE', type: 'LENGTH', value: n.ridgeOffset.value, lo: Math.min(n.ridgeOffset.value, -n.ridgeOffset.half + 0.8), hi: Math.max(n.ridgeOffset.value, n.ridgeOffset.half - 0.8), snaps: [{ value: 0, code: 'SYMMETRIC' }] })
    for (const s of sides) numbers.push({ key: s.key, group: 'SIZE', type: 'LENGTH', value: s.overhang, lo: Math.min(0, s.overhang), hi: Math.max(s.overhang, s.eave ? 2 : 2.5), snaps: [{ value: 0, code: 'WALL_FACE', ...(s.wall ? { target: s.wall } : {}) }, ...sides.filter((o) => o !== s && o.eave === s.eave).map((o): Snap => ({ value: o.overhang, code: 'SAME_SIZE' }))] })
    numbers.push({ key: 'thickness', group: 'SIZE', type: 'LENGTH', value: n.thickness, lo: Math.min(n.thickness, 0.18), hi: Math.max(n.thickness, 0.6), step: 0.01 })

    for (const x of numbers) x.steady = true

    const handles: HandleSpec[] = []
    for (const s of sides) {
      // one handle in the middle of each straight run of this side
      const runs: NetEdge[][] = []
      for (const e of s.edges) {
        const run = runs.find((r) => dot2(r[0].out, e.out) > 0.999 && Math.abs(dot2(sub2(r[0].a, e.a), e.out)) < 1e-3)
        if (run) run.push(e)
        else runs.push([e])
      }
      const base = roofPlaneSlope(net.planes[s.ref.p])
      runs.forEach((run, i) => {
        const [e] = run
        const u = unit2(sub2(e.b, e.a))
        const ts = run.flatMap((x) => [dot2(x.a, u), dot2(x.b, u)])
        const v = add2(e.a, u, (Math.min(...ts) + Math.max(...ts)) / 2 - dot2(e.a, u))
        // a verge is taken hold of at the ridge end's height half way: on the slope, not in the air
        const on = run.find((x) => dot2(v, u) >= Math.min(dot2(x.a, u), dot2(x.b, u)) - 1e-6 && dot2(v, u) <= Math.max(dot2(x.a, u), dot2(x.b, u)) + 1e-6) ?? e
        const k = s.eave && e.kind === 'EAVE' ? base / Math.max(1e-6, roofPlaneSlope(net.planes[e.p])) : 1
        handles.push({
          key: runs.length > 1 ? `${s.key}-${i + 1}` : s.key,
          shape: 'SIDE',
          ...(!flat && s.eave && e.kind === 'EAVE' ? { frame: 'WORLD' as const } : {}),
          at: at3(v, roofPlaneTopAt(net.planes[on.p], v.x, v.z)),
          axes: [{ param: s.key, axis: at3(e.out, 0), perMetre: 1 / k, lines: { edges: [e.a, e.b].map((p) => at3(p, roofPlaneTopAt(net.planes[e.p], p.x, p.z))) } }, ...(e.kind === 'EAVE' ? [{ param: 'eaveHeight', axis: UP, lines: { edges: [at3(v, roofPlaneTopAt(net.planes[on.p], v.x, v.z))] } }] : [])],
        })
      })
    }
    // the corners where two sides end: both at once
    const cornerSides = (v: Vec2): Array<{ s: Side; e: NetEdge }> => {
      const here = edgesAt(net, v).filter((e) => e.kind !== 'JOIN')
      return sides.flatMap((s) => { const e = here.find((x) => s.edges.includes(x)); return e ? [{ s, e }] : [] })
    }
    const corners: Vec2[] = []
    for (const p of net.planes) for (const v of p.boundary) {
      const c = cornerSides(v)
      if (c.length !== 2 || corners.some((q) => len2(sub2(q, v)) < 0.01)) continue
      corners.push(v)
      handles.push({ key: `corner-${corners.length}`, shape: 'CORNER', at: at3(v, roofPlaneTopAt(p, v.x, v.z)), axes: c.map(({ s, e }) => ({ param: s.key, axis: at3(e.out, 0), lines: { edges: [at3(v, roofPlaneTopAt(p, v.x, v.z))] } })) })
    }
    const shift = shiftOf(sides)
    if (shift) numbers.push({ key: 'slide', group: 'PLACE', type: 'LENGTH', value: 0, lo: -Math.max(0, shift.on.overhang), hi: Math.max(0, shift.back.overhang), steady: true })
    if (n.ridge && shift) {
      const at = add2(n.ridge.a, sub2(n.ridge.b, n.ridge.a), 0.25)
      handles.push({ key: 'move', shape: 'MOVE', at: at3(at, n.ridge.y), axes: [{ param: 'slide', axis: at3(shift.on.edges[0].out, 0) }] })
    }
    // turned about its ridge a slope is steeper or gentler: the pitch, taken hold of
    if (n.ridge && !flat) {
      const at = add2(n.ridge.a, sub2(n.ridge.b, n.ridge.a), 0.5)
      const u = unit2(sub2(n.ridge.b, n.ridge.a))
      handles.push({ key: 'turn', shape: 'TURN', at: at3(at, (n.ridge.y + n.eaveHeight) / 2), axes: [{ param: 'pitch', axis: at3(u, 0) }] })
    }
    // a slope's own gizmo: square to it the whole roof goes up or down, along it the eave runs out or in
    if (!flat) for (const s of sides) {
      const e = s.eave ? s.edges.find((x) => x.kind === 'EAVE') : undefined
      if (!e) continue
      const p = net.planes[e.p]
      const tan = roofPlaneSlope(p)
      const cos = 1 / Math.hypot(1, tan)
      const k = roofPlaneSlope(net.planes[s.ref.p]) / Math.max(1e-6, tan)
      const mid = add2(e.a, sub2(e.b, e.a), 0.5)
      const c = p.boundary.reduce((q, v) => ({ x: q.x + v.x / p.boundary.length, z: q.z + v.z / p.boundary.length }), { x: 0, z: 0 })
      handles.push({ key: `slope-${s.key}`, shape: 'SIDE', frame: 'LOCAL', at: at3(c, roofPlaneTopAt(p, c.x, c.z)), axes: [{ param: 'eaveHeight', axis: { x: e.out.x * tan * cos, y: cos, z: e.out.z * tan * cos }, perMetre: 1 / cos }] })
      handles.push({ key: `eave-${s.key}`, shape: 'SIDE', frame: 'LOCAL', at: at3(mid, roofPlaneTopAt(p, mid.x, mid.z)), axes: [{ param: s.key, axis: { x: e.out.x * cos, y: -tan * cos, z: e.out.z * cos }, perMetre: cos / k }] })
    }
    // the covering taken hold of square to it: on the walls it stays where it is, and grows upwards
    const over = net.planes.find((p) => p.thickness > 0.1) ?? net.planes[0]
    if (over) {
      const tan = roofPlaneSlope(over)
      const c = over.boundary.reduce((q, v) => ({ x: q.x + v.x / over.boundary.length, z: q.z + v.z / over.boundary.length }), { x: 0, z: 0 })
      const e = sides.flatMap((s) => s.edges).find((x) => x.kind === 'EAVE' && net.planes[x.p] === over)
      const cos = 1 / Math.hypot(1, tan)
      handles.push({ key: 'thick', shape: 'SIDE', at: at3(c, roofPlaneTopAt(over, c.x, c.z)), axes: [{ param: 'thickness', axis: e ? { x: e.out.x * tan * cos, y: cos, z: e.out.z * tan * cos } : UP }] })
    }
    if (n.ridge) {
      const mid = add2(n.ridge.a, sub2(n.ridge.b, n.ridge.a), 0.5)
      handles.push({ key: 'ridge', shape: 'TOP', at: at3(mid, n.ridge.y), axes: [{ param: 'ridgeHeight', axis: UP, lines: { edges: [at3(mid, n.ridge.y)] } }, ...(n.ridgeOffset ? [{ param: 'ridgeOffset', axis: at3(n.ridgeOffset.towards, 0) }] : [])] })
    }
    const mat = model.roofPlanes.find((p) => p.id === got.ids[0])?.materialId
    const name = model.assemblies.find((a) => a.id === id)?.name ?? model.roofPlanes.find((p) => p.id === id)?.name
    return {
      kind: 'ROOF',
      name: name ?? null,
      numbers,
      others: [...eavesParam(model, got.ids, sides), ...(plain ? [{ key: 'roofShape', group: 'SHAPE' as const, type: 'CHOICE' as const, value: plain.shape, options: shapesFor(plain) }] : []), ...lookParams(model, mat, ROOF_FINISHES)],
      handles,
      skip: [...got.ids, id],
    }
  },
  apply(m, id, values) {
    // the look of a roof is no reason to state it anew
    const whole = m.roofs.find((r) => r.id === id)
    if (whole && Object.keys(values).every((k) => k === 'colour' || k === 'finish')) return settle(paintWhole(m, whole, values))
    return typeof values.eaves === 'string' ? applyEaves(m, id, values) : applyPitched(m, id, values)
  },
})

export type Eaves = 'FLUSH' | 'OPEN' | 'SOFFIT'
/** How far the roof runs out over its walls in each, most wanted first: round a court there may be room for less. */
const EAVES_M: Record<Eaves, readonly number[]> = { FLUSH: [0], OPEN: [0.5, 0.35, 0.2], SOFFIT: [0.8, 0.6, 0.45, 0.3, 0.2] }

const eavesParam = (m: Model, ids: readonly string[], sides: readonly Side[]): EditParam[] => {
  const over = sides.filter((s) => s.eave && s.key.startsWith('overhang')).map((s) => s.overhang)
  if (over.length === 0) return []
  const value: Eaves = Math.max(...over) < 0.08 ? 'FLUSH' : m.roofPlanes.some((p) => ids.includes(p.id) && p.soffitMaterialId) ? 'SOFFIT' : 'OPEN'
  return [{ key: 'eaves', group: 'SHAPE', type: 'CHOICE', value, options: ['FLUSH', 'OPEN', 'SOFFIT'] }]
}

/** The edge of the roof as a whole: cut off at the walls, run out over them, or run out wide with boards under it. */
function applyEaves(m: Model, id: string, { eaves, ...rest }: Values): EditResult {
  const got = asPlanes(m, id)
  const wanted = EAVES_M[eaves as Eaves]
  if (!got || !wanted) return refuse('NOT_EDITABLE', id)
  // a gable that stands in a frame keeps the depth of it
  const framed = (s: Side): boolean => m.wallPanels.some((p) => {
    const u = unit2(sub2(p.end, p.start))
    return p.role === 'GABLE_FRAME' && s.edges.some((e) => dot2({ x: u.z, z: -u.x }, e.out) > 0.999 && Math.abs(dot2(sub2(p.start, e.a), e.out)) < 0.3)
  })
  const sides = sidesOf(got.model, netOf(planesOf(got.model, got.ids))).filter((s) => s.key.startsWith('overhang') && !framed(s))
  let done: EditResult = refuse('ROOF_WOULD_BREAK', id)
  for (const far of wanted) {
    done = applyPitched(m, id, { ...rest, ...Object.fromEntries(sides.filter((s) => Math.abs(s.overhang - far) > 1e-4).map((s) => [s.key, far])) })
    if (done.ok) break
  }
  if (!done.ok) return done
  let out = done.model
  const ids = roofOf(out, out.roofPlanes.some((p) => p.id === id) || out.assemblies.some((a) => a.id === id) ? id : (got.ids.find((x) => out.roofPlanes.some((p) => p.id === x)) ?? id))
  const planes = out.roofPlanes.filter((p) => ids.includes(p.id))
  if (eaves === 'SOFFIT') {
    const boards = materialFor(out, undefined, { colour: '#a9835c', finish: 'TIMBER_HORIZONTAL' })
    out = put(boards.model, 'roofPlanes', ...planes.map((p) => ({ ...p, soffitMaterialId: p.soffitMaterialId ?? boards.id })))
  } else out = prune(put(out, 'roofPlanes', ...planes.map(({ soffitMaterialId: _, ...p }) => p)))
  return settle(out)
}

const shapesFor = (p: Plain): Shape[] => {
  const [w, d] = [p.rect.maxX - p.rect.minX, p.rect.maxZ - p.rect.minZ]
  const [along, across] = p.alongX ? [w, d] : [d, w]
  return ['GABLE', ...(along >= across + 0.3 || p.shape === 'HIP' ? (['HIP'] as const) : []), 'SHED', 'FLAT']
}

/** The roof that is painted by whoever paints the roof of the dormer [id] speaks of; null when it is of a covering of its own. */
export function coveringUnder(m: Model, id: string): string | null {
  const d = dormerOf(m, id)
  const own = d && m.assemblies.find((a) => a.id === d.localRoofAssemblyId)
  if (!d || own?.kind !== 'ROOF' || (id !== own.id && !own.planeIds.includes(id))) return null
  const host = d.hostPlaneIds[0]
  return own.planeIds.some((p) => coveringOf(m, host).has(p)) ? host : null
}

/** What the covering of the roof [id] is: the roof itself, or the planes that are painted together. */
export function coveringOf(m: Model, id: string): Set<string> {
  if (m.roofs.some((r) => r.id === id)) return new Set([id])
  const ids = roofOf(m, id)
  if (ids.length === 0) return new Set()
  const was = new Map(m.roofPlanes.map((p) => [p.id, p.materialId]))
  return new Set(paintRoof(m, ids, { colour: '#010203' }).roofPlanes.filter((p) => p.materialId !== was.get(p.id)).map((p) => p.id))
}

function paintWhole(m: Model, r: Roof, values: Values): Model {
  const mat = r.materialId
  const out = paint(m, 'roofs', [r.id], values)
  return paint(out, 'linearSolids', m.linearSolids.filter((s) => s.hostId === r.id && s.materialId === mat).map((s) => s.id), values)
}

// ---------------------------------------------------------------------------
// The editor of flat roofs stated over a rectangle
// ---------------------------------------------------------------------------

type FlatSide = 'minX' | 'maxX' | 'minZ' | 'maxZ'
const FLAT_SIDES: ReadonlyArray<{ side: FlatSide; out: Vec2; key: string; name: 'MIN_X' | 'MAX_X' | 'MIN_Z' | 'MAX_Z' }> = [
  { side: 'minX', out: { x: -1, z: 0 }, key: 'overhangMinX', name: 'MIN_X' },
  { side: 'maxX', out: { x: 1, z: 0 }, key: 'overhangMaxX', name: 'MAX_X' },
  { side: 'minZ', out: { x: 0, z: -1 }, key: 'overhangMinZ', name: 'MIN_Z' },
  { side: 'maxZ', out: { x: 0, z: 1 }, key: 'overhangMaxZ', name: 'MAX_Z' },
]

/** The sides a flat roof stands out over its walls on, or could: not where a parapet or another wall closes it. */
function flatSides(m: Model, r: Roof): Array<(typeof FLAT_SIDES)[number] & { overhang: number; mid: Vec2 }> {
  const f = r.footprint
  const y = elevationOf(m, r.levelId) + r.eaveOffset
  return FLAT_SIDES.flatMap((s) => {
    const at = f[s.side]
    const lineOf = (v: Vec2): number => dot2(v, s.out)
    const span = s.out.x !== 0 ? [f.minZ, f.maxZ] : [f.minX, f.maxX]
    const walls = m.walls.filter((w) => {
      if (w.kind !== 'EXTERIOR' || Math.abs(dot2(wallNormal(w), s.out)) < 0.999) return false
      const t = s.out.x !== 0 ? [w.start.z, w.end.z] : [w.start.x, w.end.x]
      const y0 = elevationOf(m, w.levelId) + w.baseOffset
      return Math.min(Math.max(...t), span[1]) - Math.max(Math.min(...t), span[0]) > 0.3 && y0 < y && y0 + w.height > y - r.thickness - 0.5
    })
    const facing = walls.filter((w) => dot2(wallNormal(w), s.out) > 0.999).map((w) => ({ w, overhang: at * (s.out.x + s.out.z) - lineOf(w.start) })).filter((x) => x.overhang > -0.3 && x.overhang < 3)
    const near = facing.sort((a, b) => Math.abs(a.overhang) - Math.abs(b.overhang))[0]
    if (!near) return []
    const band = r.edgeMembers?.fascia?.sides.includes(s.name)
    // a wall that rises past the plate closes the roof on this side, unless the roof already runs out past it
    if (!band && elevationOf(m, near.w.levelId) + near.w.baseOffset + near.w.height > y - r.thickness + 0.02) return []
    if (walls.some((w) => w !== near.w && dot2(wallNormal(w), s.out) < -0.999 && Math.abs(at * (s.out.x + s.out.z) - lineOf(w.start)) < 0.1)) return []
    const mid = s.out.x !== 0 ? { x: at, z: (f.minZ + f.maxZ) / 2 } : { x: (f.minX + f.maxX) / 2, z: at }
    return [{ ...s, overhang: near.overhang, mid }]
  })
}

/** The sheet-metal coping of a flat roof's parapet, laid again on the walls as they stand. */
export function recope(before: Model, m: Model, roofIds: readonly string[]): Model {
  const had = roofIds.filter((id) => before.linearSolids.some((s) => s.role === 'COPING' && s.hostId === id))
  if (had.length === 0) return m
  const bare = drop(m, 'linearSolids', m.linearSolids.filter((s) => s.role === 'COPING' && s.hostId !== undefined && had.includes(s.hostId)).map((s) => s.id))
  const laid = assignParapetCopings(bare, new Set(had)).model
  const fresh = laid.linearSolids.filter((s) => !bare.linearSolids.some((x) => x.id === s.id) && s.hostId !== undefined && had.includes(s.hostId))
  const old = new Map(before.linearSolids.map((s) => [s.id, s]))
  // the pieces keep the metal's own colour, and the order they stood in
  const by = new Map(fresh.map((s) => [s.id, { ...s, materialId: old.get(s.id)?.materialId ?? s.materialId }]))
  const kept = m.linearSolids.flatMap((s) => {
    if (s.role !== 'COPING' || s.hostId === undefined || !had.includes(s.hostId)) return [s]
    const n = by.get(s.id)
    by.delete(s.id)
    return n ? [n] : []
  })
  return { ...m, linearSolids: [...kept, ...by.values()] }
}

/** A flat roof moved to another rectangle or height, with what ends at it. */
export function restateFlat(before: Model, draft: Model, r: Roof, next: Roof): Model {
  let out = put(draft, 'roofs', next)
  const [f, g] = [r.footprint, next.footprint]
  const move = (v: number, a: number, b: number): number => (Math.abs(v - a) < 1e-3 ? v + (b - a) : v)
  // a wall that carries the roof's own edge ends where the edge ends
  for (const w of draft.walls) {
    if (w.topProfile?.kind !== 'FOLLOW_ROOF' || w.topProfile.roofId !== r.id || w !== before.walls.find((x) => x.id === w.id)) continue
    const to = (p: Vec2): Vec2 => (Math.abs(w.start.x - w.end.x) < 1e-6 ? { x: p.x, z: move(move(p.z, f.minZ, g.minZ), f.maxZ, g.maxZ) } : { x: move(move(p.x, f.minX, g.minX), f.maxX, g.maxX), z: p.z })
    out = put(out, 'walls', { ...w, start: to(w.start), end: to(w.end) })
  }
  return out
}

export const FLAT_ROOF_EDITOR = editorOf({
  takes: (m, id) => m.roofs.some((r) => r.id === id && r.kind === 'FLAT'),
  describe(m, id) {
    const r = m.roofs.find((x) => x.id === id)
    if (!r) return null
    const y = elevationOf(m, r.levelId) + r.eaveOffset
    const sides = flatSides(m, r)
    const f = r.footprint
    return {
      kind: 'ROOF',
      name: r.name ?? null,
      numbers: [
        { key: 'eaveHeight', group: 'PLACE', type: 'LENGTH', value: y, lo: 1.8, hi: y + 3 },
        ...sides.map((s): NumberSpec => ({ key: s.key, group: 'SIZE', type: 'LENGTH', value: s.overhang, lo: Math.min(0, s.overhang), hi: Math.max(s.overhang, 2.5) })),
        { key: 'thickness', group: 'SIZE', type: 'LENGTH', value: r.thickness, lo: Math.min(r.thickness, 0.12), hi: Math.max(r.thickness, 0.6), step: 0.01 },
      ],
      others: lookParams(m, r.materialId, flatFinishes(m, r.materialId)),
      handles: [...sides.map((s): HandleSpec => ({ key: s.key, shape: 'SIDE', at: at3(s.mid, y), axes: [{ param: s.key, axis: at3(s.out, 0), lines: { edges: [at3(s.mid, y)] } }] })), { key: 'under', shape: 'SIDE', at: { x: (f.minX + f.maxX) / 2, y: y - r.thickness, z: (f.minZ + f.maxZ) / 2 }, axes: [{ param: 'thickness', axis: DOWN }] }, { key: 'top', shape: 'TOP', at: { x: (f.minX + f.maxX) / 2, y, z: (f.minZ + f.maxZ) / 2 }, axes: [{ param: 'eaveHeight', axis: UP, lines: { edges: [{ x: (f.minX + f.maxX) / 2, y, z: (f.minZ + f.maxZ) / 2 }] } }] }],
    }
  },
  apply(m, id, values) {
    const r = m.roofs.find((x) => x.id === id)
    if (!r) return refuse('NOT_EDITABLE', id)
    let next: Roof = { ...r, footprint: { ...r.footprint }, thickness: num(values, 'thickness', r.thickness) }
    let out = m
    for (const s of flatSides(m, r)) {
      if (!(s.key in values)) continue
      const by = num(values, s.key, s.overhang) - s.overhang
      next.footprint[s.side] += by * (s.out.x + s.out.z)
      // the band along that edge is as deep as the roof stands out
      const fascia = next.edgeMembers?.fascia
      if (fascia?.sides.includes(s.name)) {
        if (fascia.sides.length > 1 || fascia.depth + by < 0.05) return refuse('ROOF_WOULD_BREAK', id)
        next = { ...next, edgeMembers: { ...next.edgeMembers, fascia: { ...fascia, depth: fascia.depth + by } } }
      }
    }
    const y = elevationOf(m, r.levelId) + r.eaveOffset
    const lift = num(values, 'eaveHeight', y) - y
    if (Math.abs(lift) > 1e-9) {
      next = { ...next, eaveOffset: r.eaveOffset + lift }
      // its parapets are its own: they rise and sink with it
      for (const w of m.walls) {
        if (w.kind !== 'EXTERIOR' || w.levelId !== r.levelId || w.topProfile) continue
        const top = elevationOf(m, w.levelId) + w.baseOffset + w.height
        const mid = add2(add2(w.start, sub2(w.end, w.start), 0.5), wallNormal(w), -w.thickness / 2)
        const f = r.footprint
        if (top < y - r.thickness - 0.05 || top > y + 0.9 || mid.x < f.minX - 0.1 || mid.x > f.maxX + 0.1 || mid.z < f.minZ - 0.1 || mid.z > f.maxZ + 0.1) continue
        if (m.walls.some((o) => o.id !== w.id && o.levelId !== w.levelId && o.kind === 'EXTERIOR' && Math.abs(dot2(wallNormal(o), wallNormal(w))) > 0.999 && Math.abs(dot2(sub2(o.start, w.start), wallNormal(w))) < 0.05 && elevationOf(m, o.levelId) + o.baseOffset >= top - 0.05 && spansMeet(o, w))) return refuse('HOLDS_OTHERS', w.id)
        out = put(out, 'walls', { ...w, height: w.height + lift })
      }
    }
    out = restateFlat(m, out, r, next)
    const done = settleRoofs(m, out, new Map())
    if ('refusal' in done) return { ok: false, refusal: done.refusal }
    out = recope(m, done.model, [id])
    if ('colour' in values || 'finish' in values) out = paintWhole(out, out.roofs.find((x) => x.id === id) as Roof, values)
    return settle(out)
  },
})

const spansMeet = (a: { start: Vec2; end: Vec2 }, b: { start: Vec2; end: Vec2 }): boolean => {
  const u = unit2(sub2(b.end, b.start))
  const [a0, a1, b0, b1] = [dot2(a.start, u), dot2(a.end, u), dot2(b.start, u), dot2(b.end, u)]
  return Math.min(Math.max(a0, a1), Math.max(b0, b1)) - Math.max(Math.min(a0, a1), Math.min(b0, b1)) > 0.3
}
