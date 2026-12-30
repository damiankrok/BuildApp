/**
 * Rooms by their size: "make the kitchen 14 m²". A room has no shape of its own, only the walls around it, so a new size
 * is a wall pushed: a partition where one can go, an outside wall where none can. Which one is the engine's to say; the
 * lines and the plan show it before the finger lifts.
 */
import type { CanonicalBuildingModel, Room, Wall } from '@buildapp/model'
import type { EditResult, KindEditor } from './editor.js'
import { dotOf, lineOfWall, tidy } from './plan.js'
import { middleOf } from './plan-view.js'
import type { EditHandle, EditParam, Vec3 } from './protocol.js'
import { checked, stepsTo } from './check.js'
import { floorsClosed, roomArea } from './rooms.js'
import { wallBoxes, type Side } from './snapping.js'
import { pushWall, refusal } from './wall-push.js'
import { partitionPushed, pushRange } from './walls.js'

/** How far a wall's face may stand from the edge of the floor that ends at it. */
const AT_WALL_M = 0.08
const STEP_M = 0.05
/** What a room's area may miss the number asked for by. */
const NEAR_M2 = 0.02
/** A room is not taken below this by moving a wall of another; a smaller one stays at least as large as it is. */
const SMALLEST_M2 = 1
const SIDES = ['MinX', 'MaxX', 'MinZ', 'MaxZ'] as const
const OUT: Record<Side, { x: number; z: number }> = { MinX: { x: -1, z: 0 }, MaxX: { x: 1, z: 0 }, MinZ: { x: 0, z: -1 }, MaxZ: { x: 0, z: 1 } }

type Bound = { side: Side; wall: Wall; /** How much of the room's edge it carries. */ long: number; /** All of that edge: the room is as wide as this wall stands. */ whole: boolean; /** Metres it goes out of the room and into it (negative). */ min: number; max: number; at: { x: number; z: number } }

const sizeOf = (r: Room): { minX: number; maxX: number; minZ: number; maxZ: number } => {
  const xs = r.polygon.map((p) => p.x)
  const zs = r.polygon.map((p) => p.z)
  return { minX: Math.min(...xs), maxX: Math.max(...xs), minZ: Math.min(...zs), maxZ: Math.max(...zs) }
}

const known = new WeakMap<CanonicalBuildingModel, Map<string, Bound[]>>()

/** The wall pushed, with the floor it uncovered given to a room, as the edit will leave it. */
function pushed(model: CanonicalBuildingModel, w: Wall, by: number): EditResult {
  const r = partitionPushed(model, w.id, tidy(by))
  if (!r.ok) return r
  const closed = floorsClosed(model, r.model)
  return closed === r.model ? r : { ...r, model: closed }
}

const free = new WeakMap<CanonicalBuildingModel, Map<string, { min: number; max: number }>>()

/** How far a wall can go with every room on both its sides still a room. */
function roomyRange(model: CanonicalBuildingModel, w: Wall): { min: number; max: number } {
  let own = free.get(model)
  if (!own) free.set(model, (own = new Map()))
  const known = own.get(w.id)
  if (known) return known
  const range = pushRange(model, w)
  const was = model.rooms.filter((r) => r.levelId === w.levelId).map((r) => [r.id, Math.min(roomArea(r), SMALLEST_M2) - 1e-3] as const)
  const holds = (v: number): boolean => {
    const r = pushWall(model, w.id, v, { roofs: false })
    if (!r.ok) return false
    const now = new Map(r.model.rooms.map((x) => [x.id, x]))
    return was.every(([id, least]) => now.has(id) && roomArea(now.get(id)!) >= least)
  }
  const go = (to: number): number => {
    const end = Math.round(Math.abs(to) / STEP_M)
    let good = stepsTo(holds, to, STEP_M)
    // the wall's own limit is a place it can stand at; a nearer one is looked at with everything on it
    while (good > 0 && good < end && !checked(model, pushed(model, w, Math.sign(to) * good * STEP_M)).ok) good--
    return tidy(Math.sign(to) * good * STEP_M)
  }
  const r = { min: go(range.min), max: go(range.max) }
  own.set(w.id, r)
  return r
}

/** The wall at each side of a room, as far as it can go; a side that ends at no wall, or at one that cannot move, has none. */
function boundsOf(model: CanonicalBuildingModel, r: Room): Bound[] {
  let own = known.get(model)
  if (!own) known.set(model, (own = new Map()))
  const was = own.get(r.id)
  if (was) return was
  const box = sizeOf(r)
  const all = wallBoxes(model)
  const out: Bound[] = []
  for (const side of SIDES) {
    const onX = side.endsWith('X')
    const least = side.startsWith('Min')
    const edge = onX ? (least ? box.minX : box.maxX) : least ? box.minZ : box.maxZ
    // the parts of the outline that lie at this very side
    const parts = r.polygon.flatMap((p, i) => {
      const q = r.polygon[(i + 1) % r.polygon.length]
      if (Math.abs((onX ? p.x : p.z) - edge) > 0.02 || Math.abs((onX ? q.x : q.z) - edge) > 0.02) return []
      const [a, b] = onX ? [p.z, q.z] : [p.x, q.x]
      return [[Math.min(a, b), Math.max(a, b)] as const]
    })
    const found = model.walls.flatMap((w) => {
      const b = all.get(w.id)
      if (!b || w.levelId !== r.levelId || Math.abs(onX ? w.end.x - w.start.x : w.end.z - w.start.z) > 1e-4) return []
      const face = onX ? (least ? b.maxX : b.minX) : least ? b.maxZ : b.minZ
      if (Math.abs(face - edge) > AT_WALL_M) return []
      const [w0, w1] = onX ? [b.minZ, b.maxZ] : [b.minX, b.maxX]
      const shared = parts.map(([a, c]) => [Math.max(a, w0), Math.min(c, w1)] as const).filter(([a, c]) => c > a)
      const long = shared.reduce((n, [a, c]) => n + c - a, 0)
      if (long < 0.3) return []
      const widest = shared.reduce((a, b) => (b[1] - b[0] > a[1] - a[0] ? b : a))
      const mid = (widest[0] + widest[1]) / 2
      return [{ w, long, at: onX ? { x: edge, z: mid } : { x: mid, z: edge } }]
    }).sort((a, b) => b.long - a.long)[0]
    if (!found) continue
    const s = dotOf(lineOfWall(found.w).n, OUT[side]) > 0 ? 1 : -1
    const range = roomyRange(model, found.w)
    const [min, max] = s > 0 ? [range.min, range.max] : [-range.max, -range.min]
    if (max - min < 1e-6) continue
    out.push({ side, wall: found.w, long: found.long, whole: parts.reduce((n, [a, c]) => n + c - a, 0) - found.long < 0.3, min: Object.is(min, -0) ? 0 : min, max: Object.is(max, -0) ? 0 : max, at: { x: tidy(found.at.x), z: tidy(found.at.z) } })
  }
  own.set(r.id, out)
  return out
}

/** Of several walls the one to move: a partition before the outside of the house, then the one that can go farther. */
const inOrder = (bounds: readonly Bound[]): Bound[] =>
  [...bounds].sort((a, b) => Number(a.wall.kind === 'EXTERIOR') - Number(b.wall.kind === 'EXTERIOR') || (b.max - b.min) * b.long - (a.max - a.min) * a.long)
const likeliest = (bounds: readonly Bound[]): Bound | undefined => inOrder(bounds)[0]

/** The wall that makes a room wider or narrower: one that carries the whole of its side, if there is one. */
const widthBy = (bounds: readonly Bound[], sides: readonly Side[]): Bound | undefined => {
  const own = bounds.filter((b) => sides.includes(b.side))
  return likeliest(own.filter((b) => b.whole)) ?? likeliest(own)
}

const moved = (model: CanonicalBuildingModel, b: Bound, out: number): EditResult => pushed(model, b.wall, out * (dotOf(lineOfWall(b.wall).n, OUT[b.side]) > 0 ? 1 : -1))

const areaIn = (r: EditResult, id: string): number | null => {
  const room = r.ok ? r.model.rooms.find((x) => x.id === id) : undefined
  return room ? roomArea(room) : null
}

function areaRange(model: CanonicalBuildingModel, r: Room, b: Bound): { min: number; max: number } {
  const now = roomArea(r)
  const at = (v: number): number => (Math.abs(v) < 1e-9 ? now : (areaIn(moved(model, b, v), r.id) ?? now))
  const [lo, hi] = [at(b.min), at(b.max)]
  return { min: Math.min(lo, now), max: Math.max(hi, now) }
}

/** The room made [area] large by its likeliest wall, or by the next one when a door or a window is in that wall's way. */
function areaSet(model: CanonicalBuildingModel, r: Room, area: number): EditResult {
  let first: EditResult | null = null
  for (const b of inOrder(boundsOf(model, r))) {
    const done = checked(model, areaBy(model, r, area, b))
    const got = areaIn(done, r.id)
    if (got !== null && Math.abs(got - area) < Math.max(0.15, b.long * STEP_M)) return done
    if (!first || (!first.ok && done.ok)) first = done
  }
  return first ?? refusal('NOT_EDITABLE', r.id)
}

function areaBy(model: CanonicalBuildingModel, r: Room, area: number, b: Bound): EditResult {
  const now = roomArea(r)
  let done: EditResult = { ok: true, model }
  let at = 0
  let has = now
  let per = b.long
  // the wall may meet others on its way, and then a metre of it is worth more or less
  for (let k = 0; k < 6 && Math.abs(area - has) > NEAR_M2; k++) {
    const to = Math.min(b.max, Math.max(b.min, tidy(Math.round((at + (area - has) / per) * 200) / 200)))
    if (Math.abs(to - at) < 1e-4) break
    const r2 = moved(model, b, to)
    if (!r2.ok) return k === 0 ? r2 : done
    const next = areaIn(r2, r.id)
    if (next === null) return refusal('TOO_SMALL', r.id)
    if (Math.abs(next - has) > 1e-6) per = Math.max(0.3, (next - has) / (to - at))
    if (k > 0 && Math.abs(next - area) >= Math.abs(has - area)) break
    done = r2
    at = to
    has = next
  }
  return done
}

const round = (v: number): number => Math.round(v * 1000) / 1000

/** The two ways a room goes as it is, both its walls there together; held on one side it goes by the other. */
const WAYS = [
  { key: 'slide', less: 'MinX', more: 'MaxX', axis: { x: 1, y: 0, z: 0 } },
  { key: 'across', less: 'MinZ', more: 'MaxZ', axis: { x: 0, y: 0, z: 1 } },
] as const

type Way = (typeof WAYS)[number]
const waysKnown = new WeakMap<CanonicalBuildingModel, Map<string, { min: number; max: number } | null>>()

/** The room carried by [by] along [w], as it is: the wall ahead first, so that it is never smaller on the way. */
function roomSlid(model: CanonicalBuildingModel, r: Room, w: Way, by: number): EditResult {
  const bounds = boundsOf(model, r)
  let m = model
  for (const side of by > 0 ? [w.more, w.less] : [w.less, w.more]) {
    const b = bounds.find((x) => x.side === side)
    if (!b) return refusal('NOT_EDITABLE', r.id)
    const wall = m.walls.find((x) => x.id === b.wall.id)
    if (!wall) return refusal('TOO_SMALL', r.id)
    const done = moved(m, { ...b, wall }, side === w.more ? by : -by)
    if (!done.ok) return done
    m = done.model
  }
  return m.rooms.some((x) => x.id === r.id) ? { ok: true, model: m } : refusal('TOO_SMALL', r.id)
}

/** How far the room goes along [w]; null when a wall at one of its ends does not move. */
function wayOf(model: CanonicalBuildingModel, r: Room, w: Way): { min: number; max: number } | null {
  let own = waysKnown.get(model)
  if (!own) waysKnown.set(model, (own = new Map()))
  const key = `${r.id}/${w.key}`
  const was = own.get(key)
  if (was !== undefined) return was
  const bounds = boundsOf(model, r)
  const [less, more] = [bounds.find((b) => b.side === w.less), bounds.find((b) => b.side === w.more)]
  const holds = (v: number): boolean => checked(model, roomSlid(model, r, w, v)).ok
  const go = (to: number): number => tidy(Math.sign(to) * stepsTo(holds, to, STEP_M) * STEP_M)
  const range = less && more ? { min: go(Math.min(0, Math.max(-less.max, more.min))), max: go(Math.max(0, Math.min(more.max, -less.min))) } : null
  const known = range && range.max - range.min > 1e-3 ? { min: range.min || 0, max: range.max || 0 } : null
  own.set(key, known)
  return known
}

export const ROOMS: KindEditor = {
  takes: (model, id) => model.rooms.some((r) => r.id === id),

  sheet(model, id) {
    const r = model.rooms.find((x) => x.id === id)
    if (!r) return null
    const level = model.levels.find((l) => l.id === r.levelId)
    const y = tidy((level?.elevation ?? 0) + 0.05)
    const bounds = boundsOf(model, r)
    const box = sizeOf(r)
    const mid = middleOf(r)
    const on = (x: number, z: number): Vec3 => ({ x: tidy(x), y, z: tidy(z) })
    const params: EditParam[] = []
    const lead = likeliest(bounds)
    const now = round(roomArea(r))
    if (lead) {
      const range = areaRange(model, r, lead)
      params.push({ key: 'area', group: 'SIZE', type: 'AREA', value: now, min: Math.min(now, Math.ceil(range.min * 100) / 100), max: Math.max(now, Math.floor(range.max * 100) / 100), step: 0.5 })
    } else params.push({ key: 'area', group: 'SIZE', type: 'AREA', value: now, min: now, max: now, step: 0.5 })
    for (const [key, sides, a, b, line] of [
      ['width', ['MinX', 'MaxX'], box.minX, box.maxX, [on(box.minX, mid.z), on(box.maxX, mid.z)]],
      ['depth', ['MinZ', 'MaxZ'], box.minZ, box.maxZ, [on(mid.x, box.minZ), on(mid.x, box.maxZ)]],
    ] as const) {
      const w = widthBy(bounds, sides)
      const value = round(b - a)
      params.push({ key, group: 'SIZE', type: 'LENGTH', value, min: round(value + (w?.whole ? w.min : 0)), max: round(value + (w?.max ?? 0)), step: STEP_M, line: [...line] as [Vec3, Vec3] })
    }
    const handles: EditHandle[] = bounds.map((b) => ({
      key: `side${b.side}`,
      shape: 'SIDE',
      at: { x: b.at.x, y: tidy(y + 1), z: b.at.z },
      axes: [{ param: `edge${b.side}`, axis: { x: OUT[b.side].x, y: 0, z: OUT[b.side].z }, perMetre: 1, min: b.min, max: b.max, step: STEP_M }],
    }))
    const moves: EditHandle['axes'] = []
    for (const w of WAYS) {
      const range = wayOf(model, r, w)
      if (range) {
        params.push({ key: w.key, group: 'PLACE', type: 'LENGTH', value: 0, ...range, step: STEP_M })
        moves.push({ param: w.key, axis: w.axis, perMetre: 1, ...range, step: STEP_M })
      } else for (const b of [bounds.find((x) => x.side === w.less), bounds.find((x) => x.side === w.more)]) if (b) moves.push({ param: `edge${b.side}`, axis: { x: OUT[b.side].x, y: 0, z: OUT[b.side].z }, perMetre: 1, min: b.min, max: b.max, step: STEP_M })
    }
    if (moves.length > 0) handles.push({ key: 'move', shape: 'MOVE', at: { ...on(mid.x, mid.z), y: tidy(y + 1) }, axes: moves })
    return { target: id, kind: 'ROOM', name: r.name ?? null, params, handles, actions: [], additions: [] }
  },

  set(model, id, values) {
    let m = model
    const notices: NonNullable<Extract<EditResult, { ok: true }>['notices']> = []
    const room = (): Room | undefined => m.rooms.find((r) => r.id === id)
    const step = (r: EditResult): EditResult | null => {
      if (!r.ok) return r
      m = r.model
      notices.push(...(r.notices ?? []))
      return room() ? null : refusal('TOO_SMALL', id)
    }
    if ('name' in values) {
      if (typeof values.name !== 'string' || values.name.trim() === '') return refusal('OUT_OF_RANGE', id)
      const name = values.name.trim()
      m = { ...m, rooms: m.rooms.map((r) => (r.id === id ? { ...r, name } : r)) }
    }
    for (const side of SIDES) {
      const v = values[`edge${side}`]
      if (v === undefined) continue
      const r = room()
      const b = r && boundsOf(m, r).find((x) => x.side === side)
      if (typeof v !== 'number' || !b) return refusal(typeof v !== 'number' ? 'OUT_OF_RANGE' : 'NOT_EDITABLE', id)
      if (Math.abs(v) < 1e-9) continue
      const bad = step(moved(m, b, v))
      if (bad) return bad
    }
    for (const w of WAYS) {
      const v = values[w.key]
      if (v === undefined) continue
      if (typeof v !== 'number') return refusal('OUT_OF_RANGE', id)
      if (Math.abs(v) < 1e-9) continue
      const r = room()
      const bad = step(r ? roomSlid(m, r, w, v) : refusal('NOT_EDITABLE', id))
      if (bad) return bad
    }
    for (const [key, sides] of [['width', ['MinX', 'MaxX']], ['depth', ['MinZ', 'MaxZ']]] as const) {
      const v = values[key]
      if (v === undefined) continue
      const r = room()
      const b = r && widthBy(boundsOf(m, r), sides)
      if (typeof v !== 'number' || !r || !b) return refusal(typeof v !== 'number' ? 'OUT_OF_RANGE' : 'NOT_EDITABLE', id)
      const box = sizeOf(r)
      const by = v - (key === 'width' ? box.maxX - box.minX : box.maxZ - box.minZ)
      if (Math.abs(by) < 6e-4) continue
      const bad = step(moved(m, b, by))
      if (bad) return bad
    }
    if ('area' in values) {
      const r = room()
      if (typeof values.area !== 'number' || !r) return refusal('OUT_OF_RANGE', id)
      const bad = step(areaSet(m, r, values.area))
      if (bad) return bad
    }
    return { ok: true, model: m, notices }
  },
}
