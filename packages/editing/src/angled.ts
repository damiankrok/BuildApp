/** Partitions that run aslant: drawn at any angle, turned about their middle, and the rooms on either side of them. */
import { wallAhead } from '@buildapp/geometry'
import type { CanonicalBuildingModel, Room, Vec2, Wall } from '@buildapp/model'
import { checked } from './check.js'
import type { EditResult } from './editor.js'
import { freshId } from './ids.js'
import { alongOf, cleaned, crossOf, dotOf, isRightAngled, lineOfWall, outOf, pointAt, tidy } from './plan.js'
import { roomArea, roomAt, roomsDividedBy, roomsJoinedOver, wallStrip } from './rooms.js'
import { endOf, jointAt, lengthOf, refusal, SHORTEST_WALL_M } from './wall-push.js'

type Model = CanonicalBuildingModel

/** An end that comes this near a wall runs up to it. */
const REACH_M = 0.4
/** Nearer than this to a right angle or half of one, that is what was meant. */
const RIGHT_DEG = 6
const HALF_DEG = 4
const SMALLEST_PIECE_M2 = 0.4

/** The way of the longest of the house's outside walls that lie as most of them do, square to one another: degrees in the plan. */
function houseWay(model: Model): number {
  const walls = model.walls.filter((x) => x.kind === 'EXTERIOR').sort((a, b) => lengthOf(b) - lengthOf(a))
  const way = (w: Wall): number => { const a = ((degrees(lineOfWall(w).u) % 90) + 90) % 90; return a > 89.9 ? 0 : a }
  const sum = (a: number): number => walls.reduce((s, x) => s + (Math.abs(way(x) - a) < 0.1 ? lengthOf(x) : 0), 0)
  let best: { w: Wall; sum: number } | undefined
  for (const w of walls) { const s = sum(way(w)); if (!best || s > best.sum + 1e-6) best = { w, sum: s } }
  const w = best?.w ?? model.walls[0]
  return w ? degrees(lineOfWall(w).u) : 0
}
const degrees = (u: Vec2): number => (Math.atan2(u.z, u.x) * 180) / Math.PI
const wayOf = (deg: number): Vec2 => {
  const r = (deg * Math.PI) / 180
  const [x, z] = [Math.cos(r), Math.sin(r)]
  return { x: Math.abs(x) < 1e-12 ? 0 : x, z: Math.abs(z) < 1e-12 ? 0 : z }
}
/** Into −90 < a <= 90: a wall has no front. */
const folded = (a: number): number => {
  const b = ((a % 180) + 180) % 180
  return b > 90 + 1e-9 ? b - 180 : b
}

/** How a wall lies to the house's own direction, degrees. */
export const lieOf = (model: Model, w: Wall): number => folded(degrees(lineOfWall(w).u) - houseWay(model))
/** The same to a tenth, as it is read. */
export const angleOf = (model: Model, w: Wall): number => tidy(Math.round(lieOf(model, w) * 10) / 10)

/** The direction meant by [d]: along the house or across it, half way between, else to the degree. `aslant`: neither along nor across. */
export function directionOf(model: Model, d: Vec2): { u: Vec2; aslant: boolean } {
  const base = houseWay(model)
  const a = degrees(d) - base
  const right = Math.round(a / 90) * 90
  if (Math.abs(a - right) <= RIGHT_DEG) return { u: wayOf(base + right), aslant: false }
  const half = Math.round(a / 45) * 45
  return { u: wayOf(base + (Math.abs(a - half) <= HALF_DEG ? half : Math.round(a))), aslant: true }
}

/** The stretch of the middle line from [a] by [L] along [u] that lies clear between the walls, each end up to the one it comes near. */
export function clearRun(model: Model, levelId: string, a: Vec2, u: Vec2, L: number, thickness: number, skip: ReadonlySet<string> = new Set()): { a: Vec2; length: number; cut: number } | null {
  const mid = { x: a.x + (u.x * L) / 2, z: a.z + (u.z * L) / 2 }
  const n = { x: u.z, z: -u.x }
  const side = thickness / 2
  const reach = (way: Vec2): number => {
    const from = [-side, 0, side].map((s) => ({ x: mid.x + n.x * s, z: mid.z + n.z * s }))
    const face = wallAhead(model, levelId, from, way, L / 2 + REACH_M, skip)
    // a wall's own corner can stand between the lines looked along
    const corners = model.walls.filter((w) => w.levelId === levelId && !skip.has(w.id)).flatMap((w) => { const l = lineOfWall(w); return [0, lengthOf(w)].flatMap((t) => [pointAt(l, t, 0), pointAt(l, t, -w.thickness)]) })
    const ahead = corners.filter((p) => Math.abs((p.x - mid.x) * n.x + (p.z - mid.z) * n.z) < side).map((p) => (p.x - mid.x) * way.x + (p.z - mid.z) * way.z).filter((t) => t > 0 && t < L / 2 + REACH_M)
    const hit = face === null && ahead.length === 0 ? null : Math.min(face ?? Infinity, ...ahead)
    // a hair short: the corner touches, and the end is cut to the wall where it is built
    return hit === null ? L / 2 : hit - 5e-4
  }
  const [back, on] = [reach({ x: -u.x, z: -u.z }), reach(u)]
  if (back + on < SHORTEST_WALL_M) return null
  return { a: { x: mid.x - u.x * back, z: mid.z - u.z * back }, length: back + on, cut: L / 2 - back }
}

// --- rooms ------------------------------------------------------------------------------------------------------------

/** Where the middle line of [w] leaves [poly], counted along it from the wall's start: just before and just after the wall's middle. */
function chordOf(w: Wall, poly: readonly Vec2[]): { from: number; to: number; i: number; j: number } | null {
  const l = lineOfWall(w)
  const o = pointAt(l, 0, -w.thickness / 2)
  const m = lengthOf(w) / 2
  let from: { t: number; i: number } | undefined
  let to: { t: number; i: number } | undefined
  for (let i = 0; i < poly.length; i++) {
    const p = poly[i]
    const q = poly[(i + 1) % poly.length]
    const e = { x: q.x - p.x, z: q.z - p.z }
    const d = crossOf(l.u, e)
    if (Math.abs(d) < 1e-9) continue
    const r = { x: p.x - o.x, z: p.z - o.z }
    const t = crossOf(r, e) / d
    const k = crossOf(r, l.u) / d
    if (k < 0 || k >= 1) continue
    if (t <= m && (!from || t > from.t)) from = { t, i }
    if (t > m && (!to || t < to.t)) to = { t, i }
  }
  return from && to && from.i !== to.i ? { from: from.t, to: to.t, i: from.i, j: to.i } : null
}

/** A room an aslant partition runs right across is two. */
export function roomsCut(model: Model, w: Wall): Room[] {
  const mid = pointAt(lineOfWall(w), lengthOf(w) / 2, -w.thickness / 2)
  const r = roomAt(model, w.levelId, mid)
  const c = r && chordOf(w, r.polygon)
  // the floor stops a few centimetres short of the walls round it
  const near = w.thickness + 0.25
  if (!r || !c || c.from < -near || c.to > lengthOf(w) + near) return [...model.rooms]
  const at = (t: number): Vec2 => { const p = pointAt(lineOfWall(w), t, -w.thickness / 2); return { x: tidy(p.x), z: tidy(p.z) } }
  const [p, q] = [at(c.from), at(c.to)]
  const ring = (i: number, j: number, a: Vec2, b: Vec2): Vec2[] => {
    const out = [a]
    for (let k = (i + 1) % r.polygon.length; ; k = (k + 1) % r.polygon.length) {
      out.push(r.polygon[k])
      if (k === j) break
    }
    return cleaned([...out, b])
  }
  const parts = [ring(c.i, c.j, p, q), ring(c.j, c.i, q, p)].map((polygon) => {
    const holes = (r.holes ?? []).filter((h) => roomAt({ ...model, rooms: [{ ...r, polygon, holes: [] }] }, r.levelId, h[0]))
    const { holes: _, ...rest } = r
    return { ...rest, polygon, ...(holes.length > 0 ? { holes } : {}) } as Room
  })
  if (parts.some((x) => x.polygon.length < 3 || roomArea(x) < SMALLEST_PIECE_M2)) return [...model.rooms]
  const [big, small] = roomArea(parts[0]) >= roomArea(parts[1]) ? parts : [parts[1], parts[0]]
  const { name: _n, ...plain } = small as Room & { name?: string }
  return [...model.rooms.map((x) => (x.id === r.id ? big : x)), { ...plain, id: freshId(model, 'room') } as Room]
}

/** Two rooms that share the edge an aslant partition made, as the one they were. */
function roomsHealed(model: Model, w: Wall): Room[] {
  const l = lineOfWall(w)
  const same = (a: Vec2, b: Vec2): boolean => Math.hypot(a.x - b.x, a.z - b.z) < 1e-4
  const here = model.rooms.filter((r) => r.levelId === w.levelId)
  for (const a of here) for (let i = 0; i < a.polygon.length; i++) {
    const p = a.polygon[i]
    const q = a.polygon[(i + 1) % a.polygon.length]
    if (Math.abs(outOf(l, p) + w.thickness / 2) > 0.02 || Math.abs(outOf(l, q) + w.thickness / 2) > 0.02) continue
    for (const b of here) {
      const k = b === a ? -1 : b.polygon.findIndex((x, n) => same(x, q) && same(b.polygon[(n + 1) % b.polygon.length], p))
      if (k < 0) continue
      const turn = (poly: readonly Vec2[], from: number): Vec2[] => poly.map((_, n) => poly[(from + n) % poly.length])
      // round a from q to p, then round b from p to q
      const polygon = cleaned([...turn(a.polygon, (i + 1) % a.polygon.length), ...turn(b.polygon, (k + 1) % b.polygon.length).slice(1, -1)])
      const keep = roomArea(a) >= roomArea(b) ? a : b
      const holes = [...(a.holes ?? []), ...(b.holes ?? [])]
      const { holes: _, ...rest } = keep
      const one = { ...rest, polygon, ...(holes.length > 0 ? { holes } : {}) } as Room
      return model.rooms.filter((r) => r !== a && r !== b).concat(one)
    }
  }
  return [...model.rooms]
}

export const isAslant = (w: Wall): boolean => !isRightAngled(wallStrip(w, 0, 0))

/** The rooms once an aslant partition is gone. */
export function roomsWithout(model: Model, w: Wall): { rooms: Room[]; changed: number } {
  if (!isAslant(w)) return roomsJoinedOver(model, w)
  const rooms = roomsHealed(model, w)
  return { rooms, changed: rooms.length < model.rooms.length ? 2 : 0 }
}
/** The rooms once a partition stands. */
export function roomsWith(model: Model, w: Wall): { rooms: Room[]; changed: number } {
  if (!isAslant(w)) return roomsDividedBy(model, w)
  const rooms = roomsCut(model, w)
  return { rooms, changed: rooms.length > model.rooms.length ? 2 : 0 }
}

// --- turning ----------------------------------------------------------------------------------------------------------

/** Whether a wall may be turned: nothing is joined to it by name, and it holds no house up. */
export const canTurn = (model: Model, w: Wall, free: boolean): boolean =>
  free && jointAt(model, w.id, 'START') === undefined && jointAt(model, w.id, 'END') === undefined && !model.wallJunctions.some((j) => j.kind !== 'CORNER' && j.againstWallId === w.id)

/** The wall turned about its middle to [deg] from the house's own direction; the partitions that end on it follow it. */
export function turned(model: Model, w: Wall, deg: number): EditResult {
  const now = angleOf(model, w)
  if (Math.abs(folded(deg - now)) < 0.05) return { ok: true, model }
  const l = lineOfWall(w)
  const L = lengthOf(w)
  // the way that keeps its start nearest to where it was
  const goal = wayOf(houseWay(model) + deg)
  const u = dotOf(goal, l.u) >= 0 ? goal : { x: -goal.x, z: -goal.z }
  const mid = pointAt(l, L / 2, -w.thickness / 2)
  const onIt = model.walls.flatMap((x) => (x.id === w.id || x.levelId !== w.levelId || x.kind !== 'INTERIOR' ? [] : (['START', 'END'] as const).filter((e) => {
    const p = endOf(x, e)
    const [s, t] = [outOf(l, p), alongOf(l, p)]
    return s < 0.06 && s > -w.thickness - 0.06 && t > -0.06 && t < L + 0.06
  }).map((end) => ({ id: x.id, end }))))
  const skip = new Set([w.id, ...onIt.map((x) => x.id)])
  const run = clearRun(model, w.levelId, { x: mid.x - (u.x * L) / 2, z: mid.z - (u.z * L) / 2 }, u, L, w.thickness, skip)
  if (!run) return refusal('NO_ROOM', w.id)
  const n = { x: u.z, z: -u.x }
  const start = { x: tidy(run.a.x + (n.x * w.thickness) / 2), z: tidy(run.a.z + (n.z * w.thickness) / 2) }
  const next: Wall = { ...w, start, end: { x: tidy(start.x + u.x * run.length), z: tidy(start.z + u.z * run.length) } }
  const moved = model.openings.map((o) => (o.wallId === w.id ? { ...o, offset: tidy(o.offset - run.cut) } : o))
  if (moved.some((o) => o.wallId === w.id && (o.offset < 0.02 || o.offset + o.width > run.length - 0.02))) return refusal('NO_ROOM', w.id)
  const open = roomsWithout(model, w).rooms
  let m: Model = { ...model, rooms: open, openings: moved, walls: model.walls.map((x) => (x.id === w.id ? next : x)) }
  for (const { id, end } of onIt) {
    const x = m.walls.find((k) => k.id === id)!
    const own = lineOfWall(x)
    const long = lengthOf(x)
    const way = end === 'END' ? own.u : { x: -own.u.x, z: -own.u.z }
    const hit = wallAhead({ ...m, walls: [next] }, x.levelId, [0, x.thickness / 2, x.thickness].map((s) => pointAt(own, long / 2, -s)), way, long / 2 + 1.5, new Set([id]))
    const by = hit === null ? 0 : hit - 5e-4 - long / 2
    if (Math.abs(by) < 1e-4) continue
    const p = endOf(x, end)
    const q = { x: tidy(p.x + way.x * by), z: tidy(p.z + way.z * by) }
    m = { ...m, walls: m.walls.map((k) => (k.id === id ? { ...k, ...(end === 'END' ? { end: q } : { start: q }) } : k)), ...(end === 'START' ? { openings: m.openings.map((o) => (o.wallId === id ? { ...o, offset: tidy(o.offset + by) } : o)) } : {}) }
  }
  m = { ...m, rooms: named(model, roomsWith(m, next).rooms) }
  const sound = checked(model, { ok: true, model: m })
  return sound.ok ? { ...sound, notices: m.rooms.length !== model.rooms.length ? [{ code: 'ROOMS_CHANGED', count: 2 }] : [] } : sound
}

/** A room that was there before keeps its id and name, whichever piece of the plan came out the larger. */
function named(before: Model, rooms: Room[]): Room[] {
  // fewer than there were: nothing a turned wall should cost, the floors stay as they were
  if (rooms.length < before.rooms.length) return [...before.rooms]
  const lost = before.rooms.filter((r) => !rooms.some((x) => x.id === r.id))
  const made = rooms.filter((x) => !before.rooms.some((r) => r.id === x.id))
  if (lost.length !== 1 || made.length !== 1) return rooms
  const old = lost[0]
  const kept = rooms.find((x) => before.rooms.some((r) => r.id === x.id && JSON.stringify(r.polygon) !== JSON.stringify(x.polygon) && r.levelId === old.levelId))
  const within = (poly: Room, of: Room): number => poly.polygon.filter((p) => of.polygon.some((q) => Math.hypot(p.x - q.x, p.z - q.z) < 1e-3)).length
  const shape = (to: Room, from: Room): Room => { const { holes: _, ...rest } = to; return { ...rest, polygon: from.polygon, ...(from.holes ? { holes: from.holes } : {}) } as Room }
  // the piece that shares the more corners with the lost room is that room
  if (kept && within(kept, old) > within(made[0], old)) {
    const other = before.rooms.find((r) => r.id === kept.id)!
    return rooms.map((x) => (x === kept ? shape(other, made[0]) : x === made[0] ? shape(old, kept) : x))
  }
  return rooms.map((x) => (x === made[0] ? shape(old, x) : x))
}
