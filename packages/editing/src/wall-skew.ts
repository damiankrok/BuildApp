/**
 * A corner of the house taken hold of: the two walls that meet there turn to it, on every storey of their lines. What
 * ends on them, the floors, the rooms and what stands outside against them goes along; the roof stays, or grows first
 * where it would no longer reach. A wall of the house turned about its middle is both its corners moved.
 */
import type { CanonicalBuildingModel, Vec2, Wall, WallEnd } from '@buildapp/model'
import { checked } from './check.js'
import { floorOf, refloor } from './floors.js'
import type { EditResult } from './editor.js'
import { alongOf, cleaned, dotOf, lineOfWall, outOf, rectIn, rectMoved, tidy, type Line } from './plan.js'
import type { EditNotice } from './protocol.js'
import { roofFails } from './roof-carry.js'
import { roofsTurned } from './roof-follow.js'
import { roofFollow } from './roof-follow-of.js'
import { dormerWalls, endOf, jointAt, lengthOf, movingWalls, parallel, pushWall, refusal, SHORTEST_WALL_M, square, TOUCH_M, withWall } from './wall-push.js'

type Model = CanonicalBuildingModel
type Made = { ok: true; model: Model; notices: EditNotice[] } | Extract<EditResult, { ok: false }>

const ENDS: readonly WallEnd[] = ['START', 'END']
/** Two walls of a corner nearer to one line than this would be no corner. */
const SHARPEST = Math.sin((20 * Math.PI) / 180)

/** The wall that makes a corner of the house with this end. */
export function cornerWith(model: Model, w: Wall, end: WallEnd): { wall: Wall; end: WallEnd } | null {
  const j = jointAt(model, w.id, end)
  if (!j || j.kind !== 'CORNER') return null
  const ref = j.a.wallId === w.id ? j.b : j.a
  const wall = model.walls.find((x) => x.id === ref.wallId)
  return wall && wall.kind === 'EXTERIOR' ? { wall, end: ref.end } : null
}

/** Whether both ends of an outside wall are corners of the house: such a wall can turn, and each corner can move. */
export const canSkew = (model: Model, w: Wall): boolean => w.kind === 'EXTERIOR' && !dormerWalls(model).has(w.id) && cornerWith(model, w, 'START') !== null && cornerWith(model, w, 'END') !== null

/** The outside line of [wallId], and all that is on it, laid through [p0] and [p1] instead. */
function relaid(model: Model, wallId: string, p0: Vec2, p1: Vec2): Made {
  const w = model.walls.find((x) => x.id === wallId)
  if (!w) return refusal('UNKNOWN_TARGET', wallId) as Extract<EditResult, { ok: false }>
  const no = (code: string, target: string): Made => refusal(code, target) as Extract<EditResult, { ok: false }>
  const line = lineOfWall(w)
  const [t0, t1, s0, s1] = [alongOf(line, p0), alongOf(line, p1), outOf(line, p0), outOf(line, p1)]
  if (Math.abs(s0) < 1e-7 && Math.abs(s1) < 1e-7) return { ok: true, model, notices: [] }
  if (t1 - t0 < SHORTEST_WALL_M) return no('TOO_SMALL', wallId)
  const slope = (s1 - s0) / (t1 - t0)
  if (Math.abs(slope) > 1.2) return no('OUT_OF_RANGE', wallId)
  const deeper = Math.hypot(1, slope)
  /** How far out the line that lay [s] out of the old one now is, at [t]. */
  const out = (t: number, s = 0): number => s0 + slope * (t - t0) + s * deeper
  /** A point of the old line slid along [d] onto the new one. */
  const slid = (p: Vec2, d: Vec2): Vec2 | null => {
    const [t, s] = [alongOf(line, p), outOf(line, p)]
    const den = dotOf(d, line.n) - dotOf(d, line.u) * slope
    if (Math.abs(den) < SHARPEST) return null
    const k = (out(t, s) - s) / den
    return { x: tidy(p.x + d.x * k), z: tidy(p.z + d.z * k) }
  }
  const sheared = <P extends Vec2>(p: P): P => { const by = out(alongOf(line, p)); return { ...p, x: tidy(p.x + line.n.x * by), z: tidy(p.z + line.n.z * by) } }

  const moving = movingWalls(model, w)
  const ids = new Set(moving.map((x) => x.id))
  const levels = new Set(moving.map((x) => x.levelId))
  const dormers = dormerWalls(model)
  const spans = moving.map((x) => {
    const [a, b] = [alongOf(line, x.start), alongOf(line, x.end)]
    return { x, from: Math.min(a, b), to: Math.max(a, b) }
  })
  const T = Math.max(...moving.map((x) => x.thickness))
  const over = (a: number, b: number, least: number, levelId?: string): boolean => spans.some((o) => (levelId === undefined || o.x.levelId === levelId) && Math.min(b, o.to) - Math.max(a, o.from) > least)

  // a balcony on it turns with it, its railing along its new edges
  const hung = model.balconies.filter((b) => {
    const r = rectIn(line, b.footprint)
    return r.s0 < 0.1 && r.s1 > -T && over(r.t0, r.t1, 0.05)
  })

  const endsOn = (x: Wall, e: WallEnd): boolean => {
    const j = jointAt(model, x.id, e)
    if (j) return j.kind === 'CORNER' ? ids.has(j.a.wallId) || ids.has(j.b.wallId) : ids.has(j.againstWallId)
    const [t, s] = [alongOf(line, endOf(x, e)), outOf(line, endOf(x, e))]
    return s > -T - 0.08 && s < 0.08 && over(t - TOUCH_M, t + TOUCH_M, 0.03, x.levelId)
  }
  const ending: Array<{ x: Wall; ends: WallEnd[] }> = []
  for (const x of model.walls) {
    if (ids.has(x.id) || dormers.has(x.id) || !levels.has(x.levelId) || parallel(line, lineOfWall(x))) continue
    const ends = ENDS.filter((e) => endsOn(x, e))
    if (ends.length === 2) return no('UNSUPPORTED_SHAPE', x.id)
    if (ends.length === 1) ending.push({ x, ends })
  }

  // what stood inside stands inside, what stood outside stands outside
  const taken = (p: Vec2): boolean => {
    const [t, s] = [alongOf(line, p), outOf(line, p)]
    if (!over(t - 0.01, t + 0.01, 1e-4)) return false
    return s < -T / 2 ? s <= -T + 0.02 && s > out(t, -T) + 0.021 : s >= -0.02 && s < out(t) - 0.021
  }
  const held = new Set(ending.map((o) => o.x.id))
  for (const x of model.walls) if (!ids.has(x.id) && !held.has(x.id) && !dormers.has(x.id) && levels.has(x.levelId) && [x.start, x.end].some(taken)) return no('NO_ROOM', x.id)
  const cornersOf = (r: { minX: number; maxX: number; minZ: number; maxZ: number }): Vec2[] => [{ x: r.minX, z: r.minZ }, { x: r.maxX, z: r.minZ }, { x: r.maxX, z: r.maxZ }, { x: r.minX, z: r.maxZ }]
  for (const x of model.stairs) if (levels.has(x.levelId) && cornersOf(x.footprint).some(taken)) return no('NO_ROOM', x.id)
  for (const x of model.chimneys) if (cornersOf(x.footprint).some((p) => outOf(line, p) < -T / 2 && taken(p))) return no('NO_ROOM', x.id)

  // the walls: those that end on the line by that end, along themselves; the ones on it by the corners they make
  let m = model
  for (const { x, ends } of ending) {
    const own = lineOfWall(x)
    const p = endOf(x, ends[0])
    let to = slid(p, own.u)
    if (!to) return no('UNSUPPORTED_SHAPE', x.id)
    if (!jointAt(model, x.id, ends[0])) {
      // with no joint to cut it to the wall it stops where the first of its two faces is there; the crack left is closed where it is built
      const far = { x: p.x - own.n.x * x.thickness, z: p.z - own.n.z * x.thickness }
      const q = slid(far, own.u) as Vec2
      const [a, b] = [dotOf(own.u, { x: to.x - p.x, z: to.z - p.z }), dotOf(own.u, { x: q.x - far.x, z: q.z - far.z })]
      const by = ends[0] === 'END' ? Math.min(a, b) - 5e-4 : Math.max(a, b) + 5e-4
      to = { x: tidy(p.x + own.u.x * by), z: tidy(p.z + own.u.z * by) }
    }
    const next: Wall = { ...x, ...(ends[0] === 'START' ? { start: to } : { end: to }) }
    if (lengthOf(next) < Math.min(SHORTEST_WALL_M, lengthOf(x)) || dotOf(lineOfWall(next).u, lineOfWall(x).u) < 0) return no('TOO_SMALL', x.id)
    m = withWall(m, x, next)
  }
  for (const x of moving) {
    const at = (e: WallEnd): Vec2 | null => {
      const p = endOf(x, e)
      const by = ending.find((o) => o.x.levelId === x.levelId && Math.hypot(endOf(o.x, o.ends[0]).x - p.x, endOf(o.x, o.ends[0]).z - p.z) < T + 0.1 && (jointAt(model, x.id, e) === undefined || jointAt(model, x.id, e) === jointAt(model, o.x.id, o.ends[0])))
      return slid(p, by ? lineOfWall(by.x).u : line.n)
    }
    const [start, end] = [at('START'), at('END')]
    if (!start || !end) return no('UNSUPPORTED_SHAPE', x.id)
    const next: Wall = { ...x, start, end }
    if (lengthOf(next) < SHORTEST_WALL_M) return no('TOO_SMALL', x.id)
    m = withWall(m, x, next)
  }

  // floors, rooms and what lies on the ground against it: the edges on the line
  let broken: string | null = null
  const follow = <P extends { id: string; levelId: string; polygon: Vec2[] }>(list: readonly P[], from: number, count?: { n: number }): P[] => list.map((o) => {
    const p = o.polygon
    const n = p.length
    const on = p.map((a, i) => {
      const b = p[(i + 1) % n]
      const [sa, sb, ta, tb] = [outOf(line, a), outOf(line, b), alongOf(line, a), alongOf(line, b)]
      return Math.abs(sa - sb) < 2e-3 && Math.abs(ta - tb) > 0.01 && sa > from && sa < 0.1 && over(Math.min(ta, tb), Math.max(ta, tb), 0.02)
    })
    if (!levels.has(o.levelId) || !on.some(Boolean)) return o
    const polygon = p.map((a, i) => {
      const [before, after] = [on[(i + n - 1) % n], on[i]]
      if (!before && !after) return a
      if (before && after) return slid(a, line.n) as Vec2
      const b = before ? p[(i + 1) % n] : p[(i + n - 1) % n]
      return slid(a, lineOfWall({ start: a, end: b }).u) ?? (slid(a, line.n) as Vec2)
    })
    const area = (q: readonly Vec2[]): number => q.reduce((s, a, i) => s + a.x * q[(i + 1) % q.length].z - q[(i + 1) % q.length].x * a.z, 0) / 2
    if (area(polygon) * area(p) <= 0 || Math.abs(area(polygon)) < 0.3 * Math.min(1, Math.abs(area(p)))) broken = o.id
    if (count) count.n++
    return { ...o, polygon: cleaned(polygon) }
  })
  const rooms = { n: 0 }
  const slabs = { n: 0 }
  m = { ...m, rooms: follow(m.rooms, -T - 0.1, rooms), slabs: follow(m.slabs, -T - 0.1, slabs), terraces: follow(m.terraces, -0.1), platforms: follow(m.platforms, -0.1) }
  if (broken) return no('TOO_SMALL', broken)

  // what is fixed to it from outside
  const against = (p: Vec2): boolean => { const [t, s] = [alongOf(line, p), outOf(line, p)]; return s > -0.1 && s < 0.15 && over(t - 0.05, t + 0.05, 0.03) }
  const roofs = new Set([...m.roofs, ...m.roofPlanes, ...m.roofEdges].map((r) => r.id))
  const groupOf = new Map<string, string>()
  for (const a of m.assemblies) if (a.kind === 'PERGOLA') for (const id of [...a.postIds, ...a.primaryBeamIds, ...a.secondaryBeamIds]) groupOf.set(id, a.id)
  const onIt = new Set(m.linearSolids.filter((s) => !(s.hostId !== undefined && roofs.has(s.hostId)) && (against(s.start) || against(s.end))).map((s) => groupOf.get(s.id) ?? s.id))
  const onLine = (q: Vec2): Vec2 => (against(q) ? sheared(q) : q)
  m = {
    ...m,
    linearSolids: m.linearSolids.map((s) => {
      if ((s.hostId !== undefined && roofs.has(s.hostId)) || !onIt.has(groupOf.get(s.id) ?? s.id)) return s
      return { ...s, start: sheared(s.start), end: sheared(s.end), ...(s.startCut ? { startCut: { ...s.startCut, point: sheared(s.startCut.point) } } : {}), ...(s.endCut ? { endCut: { ...s.endCut, point: sheared(s.endCut.point) } } : {}) }
    }),
    railings: m.railings.map((r) => (r.hostId !== undefined && [...m.terraces, ...m.platforms].some((t) => t.id === r.hostId) ? { ...r, start: onLine(r.start), end: onLine(r.end), ...(r.path ? { path: r.path.map(onLine) } : {}) } : r)),
    stepRuns: m.stepRuns.map((s) => (against(s.start) ? { ...s, start: sheared(s.start) } : s)),
    wallPanels: m.wallPanels.map((p) => (p.role !== 'GABLE_FRAME' && p.role !== 'DORMER_CHEEK' && ((p.hostId !== undefined && ids.has(p.hostId)) || (against(p.start) && against(p.end))) ? { ...p, start: sheared(p.start), end: sheared(p.end) } : p)),
    chimneys: m.chimneys.map((c) => {
      const r = rectIn(line, c.footprint)
      if (r.s0 < -0.1 || r.s0 > 0.1 || !over(r.t0, r.t1, 0.05)) return c
      const by = Math.max(out(r.t0), out(r.t1))
      return { ...c, footprint: rectMoved(c.footprint, { x: line.n.x * by, z: line.n.z * by }) }
    }),
  }
  for (const b of hung) {
    const f = floorOf(m, b.id)
    const r = f && refloor(m, f, f.outline.map(sheared))
    if (!r || 'refusal' in r) return no(r ? r.refusal.code : 'HOLDS_OTHERS', b.id)
    m = r.model
  }
  const partitions = ending.filter((o) => o.x.kind === 'INTERIOR').length
  return { ok: true, model: m, notices: [
    ...(rooms.n > 0 ? [{ code: 'ROOMS_CHANGED', count: rooms.n } as EditNotice] : []),
    ...(slabs.n > 0 ? [{ code: 'SLAB_FOLLOWED', count: slabs.n } as EditNotice] : []),
    ...(partitions > 0 ? [{ code: 'PARTITIONS_FOLLOWED', count: partitions } as EditNotice] : []),
  ] }
}

type Laid = { wallId: string; p0: Vec2; p1: Vec2 }

export function allLaid(model: Model, plan: readonly Laid[]): Made {
  let m = model
  const notices: EditNotice[] = []
  for (const x of plan) {
    const r = relaid(m, x.wallId, x.p0, x.p1)
    if (!r.ok) return r
    m = r.model
    for (const n of r.notices) if (!notices.some((k) => k.code === n.code)) notices.push(n)
  }
  return { ok: true, model: m, notices }
}

/** The walls of [plan] each laid through its two points; where the roof then falls short it is brought out first. */
function laid(model: Model, plan: readonly Laid[]): EditResult {
  const plain = allLaid(model, plan)
  if (!plain.ok) return plain
  const short = roofFails(model, plain.model)
  if (!short) return plain
  const turned = roofsTurned(model, plain.model)
  const roofed: EditResult | null = turned && { ...plain, model: turned, notices: [{ code: 'ROOF_FOLLOWED' } as EditNotice, ...plain.notices] }
  if (roofed && checked(model, roofed).ok) return roofed
  let m = model
  let grew = false
  for (const x of plan) {
    const l = lineOfWall(m.walls.find((w) => w.id === x.wallId) as Wall)
    const most = Math.max(outOf(l, x.p0), outOf(l, x.p1))
    if (most < 1e-4) continue
    const r = pushWall(m, x.wallId, tidy(most))
    if (!r.ok) return { ok: false, refusal: short }
    m = r.model
    grew = true
  }
  if (!grew) return { ok: false, refusal: short }
  const again = allLaid(m, plan)
  if (!again.ok) return again
  const still = roofFails(m, again.model)
  return still ? { ok: false, refusal: still } : { ...again, notices: [{ code: 'ROOF_FOLLOWED' } as EditNotice, ...again.notices] }
}

type Lay = (model: Model, plan: readonly Laid[]) => EditResult

/** The corner at [end] of a wall moved: [out] of the wall, and [along] it away from the wall's middle. */
export function cornerMoved(model: Model, w: Wall, end: WallEnd, by: { out: number; along: number }, lay: Lay = laid): EditResult {
  const c = cornerWith(model, w, end)
  if (!c || !canSkew(model, w) || !canSkew(model, c.wall)) return refusal('NOT_EDITABLE', w.id)
  if (Math.abs(by.out) < 1e-9 && Math.abs(by.along) < 1e-9) return { ok: true, model }
  const l = lineOfWall(w)
  const p = endOf(w, end)
  const k = end === 'END' ? by.along : -by.along
  const q = { x: p.x + l.n.x * by.out + l.u.x * k, z: p.z + l.n.z * by.out + l.u.z * k }
  const plan = [{ w, end }, { w: c.wall, end: c.end }].map(({ w: x, end: e }): Laid => (e === 'END' ? { wallId: x.id, p0: x.start, p1: q } : { wallId: x.id, p0: q, p1: x.end }))
  // the one that keeps its line is only made longer or shorter by the other
  return lay(model, plan)
}

/** The wall turned by [deg] about its middle, as seen from above: from the x axis towards z. */
export function wallTurned(model: Model, w: Wall, deg: number, lay: Lay = laid): EditResult {
  if (!canSkew(model, w)) return refusal('NOT_EDITABLE', w.id)
  if (Math.abs(deg) < 0.01) return { ok: true, model }
  if (Math.abs(deg) > 45) return refusal('OUT_OF_RANGE', w.id)
  const l: Line = lineOfWall(w)
  const by = Math.tan((deg * Math.PI) / 180) * (lengthOf(w) / 2)
  // out of the wall is z towards −x along it: turning towards z draws the end in
  const at = (p: Vec2, s: number): Vec2 => ({ x: p.x + l.n.x * s, z: p.z + l.n.z * s })
  return lay(model, [{ wallId: w.id, p0: at(w.start, by), p1: at(w.end, -by) }])
}

/** Whether an outside wall has corners at both ends and at one of them a wall that does not stand square to it. */
const amidSlants = (model: Model, w: Wall): boolean => canSkew(model, w) && ENDS.some((e) => !square(lineOfWall(w), lineOfWall((cornerWith(model, w, e) as { wall: Wall }).wall)))

/** A wall carried [d] out along its own face: beside slanting walls each end runs along the wall it meets, and the roof comes after it. */
export function wallCarried(model: Model, id: string, d: number, options: { roofs?: boolean } = {}): EditResult {
  const w = model.walls.find((x) => x.id === id)
  if (!w || Math.abs(d) < 1e-9 || !amidSlants(model, w)) return pushWall(model, id, d, options)
  const l = lineOfWall(w)
  const at = (p: Vec2): Vec2 => ({ x: p.x + l.n.x * d, z: p.z + l.n.z * d })
  const r = allLaid(model, [{ wallId: id, p0: at(w.start), p1: at(w.end) }])
  if (!r.ok || options.roofs === false) return r
  const shifts = movingWalls(model, w).map((x) => { const n = lineOfWall(x).n; return { wallId: x.id, normal: { x: tidy(n.x), z: tidy(n.z) }, distance: tidy(d * dotOf(n, l.n)) } })
  const f = roofFollow(model, r.model, shifts)
  return f.ok ? { ok: true, model: f.model, notices: [...r.notices, ...(f.notices ?? [])] } : f
}
