/** The walls of the house and its partitions: moved, stretched, split, thickened, finished, taken away. */
import { gapAhead, wallAhead } from '@buildapp/geometry'
import { resolveWallTopology, polygonSignedArea, type CanonicalBuildingModel, type SideFinish, type SurfaceRegion, type Vec2, type Wall, type WallEnd } from '@buildapp/model'
import { checked, reach, stepsTo, wallTops } from './check.js'
import type { EditResult, KindEditor } from './editor.js'
import { editSerial, freshId } from './ids.js'
import { levelHeight, setLevelHeight } from './levels.js'
import { lookIn, lookParams, materialWith, type Look } from './look.js'
import { alongOf, dotOf, edgesMoved, lineOfWall, outOf, pointAt, tidy, type Line, type Run } from './plan.js'
import type { EditGuide, EditHandle, EditParam, Vec3, WallRun } from './protocol.js'
import { angleOf, lieOf, canTurn, roomsWithout, turned } from './angled.js'
import { clearAround, guided, guidesFor, wallBoxes } from './snapping.js'
import {
  CORNER_TAG,
  boxOf,
  dormerWalls,
  endMoved,
  endOf,
  ENVELOPE_TAG,
  jointAt,
  lengthOf,
  movingWalls,
  neighbourAt,
  parallel,
  refusal,
  ringsOpened,
  SHORTEST_WALL_M,
  square,
  twinAt,
  wallAt,
  without,
} from './wall-push.js'
import { allLaid, canSkew, cornerMoved, cornerWith, wallCarried, wallTurned } from './wall-skew.js'

const FURTHEST_M = 6
const STEP_M = 0.05
const THIN_M = { EXTERIOR: 0.15, INTERIOR: 0.08 } as const
const THICK_M = { EXTERIOR: 0.7, INTERIOR: 0.5 } as const
/** The lowest a partition is made. */
const LOWEST_PARTITION_M = 0.3

export const wallOf = (model: CanonicalBuildingModel, id: string): Wall | undefined => model.walls.find((w) => w.id === id)

// --- moving the ends --------------------------------------------------------------------------------------------------

/** The wall longer by [by] at [end] (shorter: negative): what stands there gives. */
export function lengthened(model: CanonicalBuildingModel, wallId: string, end: WallEnd, by: number): EditResult {
  const w = wallOf(model, wallId)
  if (!w) return refusal('UNKNOWN_TARGET', wallId)
  if (Math.abs(by) < 1e-9) return { ok: true, model }
  const twin = twinAt(model, w, end)
  if (twin) return cornerSlid(model, w, end, by)
  const line = lineOfWall(w)
  const joint = jointAt(model, w.id, end)
  const beside = w.kind === 'EXTERIOR' || joint ? neighbourAt(model, w, end) : undefined
  if (beside) {
    const n = lineOfWall(beside)
    if (!square(line, n)) return refusal('UNSUPPORTED_SHAPE', beside.id)
    return wallCarried(model, beside.id, by * (end === 'END' ? 1 : -1) * Math.sign(dotOf(line.u, n.n)))
  }
  if (w.kind === 'EXTERIOR' && !isOpen(model, w, end)) return refusal('HOLDS_OTHERS', w.id)
  if (lengthOf(w) + by < SHORTEST_WALL_M - 1e-9) return refusal('TOO_SMALL', w.id)
  return { ok: true, model: touching(endMoved(model, w, end, by), (m) => (by > 0 ? gapAhead(m, wallOf(m, wallId) as Wall, end, JOIN_M) : null), (gap) => endMoved(model, w, end, by + gap)) }
}

/** A wall [by] metres along its own line, as long as it is, with what is in it: the walls it ends at go with it. */
function slid(model: CanonicalBuildingModel, id: string, by: number): EditResult {
  const ahead: WallEnd = by > 0 ? 'END' : 'START'
  const w = wallOf(model, id)
  if (!w) return refusal('UNKNOWN_TARGET', id)
  const own = new Set(movingWalls(model, w).map((x) => x.id))
  const first = lengthened(model, id, ahead, Math.abs(by))
  if (!first.ok) return first
  const carried = { ...first.model, openings: first.model.openings.map((o) => (own.has(o.wallId) ? { ...o, offset: tidy(o.offset + by) } : o)) }
  const second = lengthened(carried, id, ahead === 'END' ? 'START' : 'END', -Math.abs(by))
  return second.ok ? { ...second, notices: [...(first.notices ?? []), ...(second.notices ?? [])] } : second
}

const glides = new WeakMap<CanonicalBuildingModel, Map<string, Range>>()

/** How far a wall goes along its own line: as far as both its ends can, with all that is in it and beside it in its place. */
function glideOf(model: CanonicalBuildingModel, w: Wall, limits: Limits): Range {
  let own = glides.get(model)
  if (!own) glides.set(model, (own = new Map()))
  const was = own.get(w.id)
  if (was) return was
  const holds = (v: number): boolean => checked(model, slid(model, w.id, v)).ok
  const go = (to: number): number => tidy(Math.sign(to) * stepsTo(holds, to, STEP_M) * STEP_M) || 0
  const range = { min: go(Math.min(0, Math.max(limits.end.min, -limits.start.max))), max: go(Math.max(0, Math.min(limits.end.max, -limits.start.min))) }
  own.set(w.id, range)
  return range
}

/** A wall carried this close to another is meant to stand against it. */
const JOIN_M = 0.1

/** [made], or the model where the last of the way to the wall ahead is gone too, when it holds. */
function touching(made: CanonicalBuildingModel, gapOf: (m: CanonicalBuildingModel) => number | null, further: (gap: number) => CanonicalBuildingModel | null): CanonicalBuildingModel {
  const gap = gapOf(made)
  if (gap === null || gap < 5e-4) return made
  const next = further(gap)
  return next && checked(made, { ok: true, model: next }).ok ? next : made
}

/** A wall pushed for whoever knows it only as the side of a room. */
export const partitionPushed = (model: CanonicalBuildingModel, id: string, by: number): EditResult => (wallOf(model, id)?.kind === 'INTERIOR' ? pushedUp(model, id, by) : wallCarried(model, id, by))

/** A partition pushed across the plan, up against the wall it is brought close to. */
function pushedUp(model: CanonicalBuildingModel, id: string, by: number): EditResult {
  const r = wallCarried(model, id, by)
  const w = wallOf(model, id)
  if (!r.ok || !w || w.kind !== 'INTERIOR') return r
  const n = lineOfWall(w).n
  const way = by > 0 ? n : { x: -n.x, z: -n.z }
  const own = new Set(movingWalls(model, w).map((x) => x.id))
  const faceOf = (x: Wall): Vec2[] => {
    const L = lengthOf(x)
    const n = Math.max(2, Math.ceil(L / 0.05))
    return Array.from({ length: n }, (_, i) => at(lineOfWall(x), 0.01 + ((L - 0.02) * i) / (n - 1), by > 0 ? 0 : -x.thickness))
  }
  // what already stands at it on that side goes along
  for (const x of model.walls) if (!own.has(x.id) && wallAhead({ ...model, walls: [x] }, w.levelId, faceOf(w), way, 0.03, own) !== null) own.add(x.id)
  let done: EditResult = r
  touching(r.model, (m) => wallAhead(m, w.levelId, faceOf(wallOf(m, id) as Wall), way, JOIN_M, own), (gap) => {
    const next = wallCarried(model, id, by + Math.sign(by) * gap)
    if (next.ok && checked(model, next).ok) done = next
    return null
  })
  return done
}

/** The point where a line was split, moved along it: one part gives what the other takes, on every storey of the line. */
function cornerSlid(model: CanonicalBuildingModel, w: Wall, end: WallEnd, by: number): EditResult {
  const line = lineOfWall(w)
  const at = alongOf(line, endOf(w, end))
  let m = model
  for (const own of movingWalls(model, w)) {
    for (const e of ['START', 'END'] as const) {
      if (Math.abs(alongOf(line, endOf(own, e)) - at) > 0.01) continue
      const twin = twinAt(model, own, e)
      if (!twin) continue
      const te: WallEnd = e === 'END' ? 'START' : 'END'
      if (lengthOf(own) + by < SHORTEST_WALL_M || lengthOf(twin) - by < SHORTEST_WALL_M) return refusal('TOO_SMALL', w.id)
      m = endMoved(m, wallOf(m, own.id) as Wall, e, by)
      m = endMoved(m, wallOf(m, twin.id) as Wall, te, -by)
    }
  }
  return { ok: true, model: m }
}

// --- thickness --------------------------------------------------------------------------------------------------------

/** An outside wall grows inwards, its outside where it was; a partition grows to both sides. */
function thickened(model: CanonicalBuildingModel, w: Wall, to: number): EditResult {
  const by = to - w.thickness
  if (Math.abs(by) < 6e-4) return { ok: true, model }
  const line = lineOfWall(w)
  const outward = w.kind === 'INTERIOR' ? by / 2 : 0
  const inward = by - outward
  const L = lengthOf(w)
  const run: Run[] = [{ t0: 0, t1: L, cut0: -w.thickness - 0.1, cut1: L + w.thickness + 0.1 }]
  let m: CanonicalBuildingModel = { ...model, walls: model.walls.map((x) => (x.id === w.id ? { ...x, thickness: tidy(to), start: at(line, 0, outward), end: at(line, L, outward) } : x)) }
  for (const x of model.walls) {
    if (x.id === w.id || x.levelId !== w.levelId) continue
    const l = lineOfWall(x)
    if (parallel(line, l) || !square(line, l)) continue
    for (const e of ['START', 'END'] as const) {
      if (jointAt(model, x.id, e)?.kind === 'CORNER') continue
      const s = outOf(line, endOf(x, e))
      const t = alongOf(line, endOf(x, e))
      if (t < -0.03 || t > L + 0.03 || wallAt(model, x.levelId, endOf(x, e), [x.id], (_, k) => square(l, k))?.id !== w.id) continue
      const face = Math.abs(s) < 0.08 ? outward : Math.abs(s + w.thickness) < 0.08 ? -inward : 0
      if (face === 0) continue
      const out = outOf(line, endOf(x, e === 'START' ? 'END' : 'START')) > s ? 1 : -1
      m = endMoved(m, wallOf(m, x.id) as Wall, e, -face * out)
    }
  }
  const follow = (poly: Vec2[]): Vec2[] => {
    const inner = edgesMoved(poly, line, run, -w.thickness - 0.1, -w.thickness + 0.1, -inward, () => true) ?? poly
    return outward === 0 ? inner : (edgesMoved(inner, line, run, -0.1, 0.1, outward, () => true) ?? inner)
  }
  const near = (o: { levelId: string }): boolean => o.levelId === w.levelId
  m = { ...m, rooms: m.rooms.map((r) => (near(r) ? { ...r, polygon: follow(r.polygon) } : r)) }
  if (w.kind === 'EXTERIOR') m = { ...m, slabs: m.slabs.map((s) => (near(s) ? { ...s, polygon: follow(s.polygon) } : s)) }
  // joinery deeper than the wall is made as deep as the wall
  const own = new Set(model.openings.filter((o) => o.wallId === w.id).map((o) => o.id))
  const fitted = <T extends { openingId: string; frameDepth: number; frameInset: number }>(f: T): T => {
    if (!own.has(f.openingId) || f.frameInset + f.frameDepth <= to + 1e-9) return f
    const inset = Math.max(0.01, Math.min(f.frameInset, to - f.frameDepth))
    return { ...f, frameInset: tidy(inset), frameDepth: tidy(Math.min(f.frameDepth, to - inset)) }
  }
  return { ok: true, model: { ...m, windows: m.windows.map(fitted), doors: m.doors.map(fitted) } }
}

const at = (l: Line, t: number, s: number): Vec2 => {
  const p = pointAt(l, t, s)
  return { x: tidy(p.x), z: tidy(p.z) }
}

// --- look -------------------------------------------------------------------------------------------------------------

const areaOf = (r: SurfaceRegion): number => (r.outline ? Math.abs(polygonSignedArea(r.outline.map((q) => ({ x: q.a, z: q.b })))) : (r.rect.a1 - r.rect.a0) * (r.rect.b1 - r.rect.b0))

/** The finish laid over most of the wall's outside, when there is one: that is the wall's look, not the material under it. */
export function coverOf(model: CanonicalBuildingModel, w: Wall): SurfaceRegion | undefined {
  const own = model.surfaceRegions.filter((r) => r.hostId === w.id && r.face === 'OUTER' && !r.layer)
  if (own.length === 0) return undefined
  const top = wallTops(model, new Set([w.id])).get(w.id)
  const L = lengthOf(w)
  const h = top ? [0.1, 0.3, 0.5, 0.7, 0.9].reduce((a, k) => a + top.top(L * k, 0), 0) / 5 : w.height
  const seen = (r: SurfaceRegion): number => areaOf({ ...r, ...(r.outline ? {} : { rect: { ...r.rect, b1: Math.min(r.rect.b1, h) } }) })
  const best = own.reduce((a, b) => (seen(a) >= seen(b) ? a : b))
  return seen(best) > L * h * 0.5 ? best : undefined
}

export const outsideOf = (model: CanonicalBuildingModel, w: Wall): string | undefined => coverOf(model, w)?.materialId ?? w.materialId

/** [whole]: with every strip of another finish laid over a part of it, each from what it was (1434: "całą elewację"). */
function painted(model: CanonicalBuildingModel, w: Wall, look: Look, whole = false): CanonicalBuildingModel {
  const cover = coverOf(model, w)
  const { model: m, id } = materialWith(model, cover?.materialId ?? w.materialId, look)
  let out: CanonicalBuildingModel = {
    ...m,
    walls: m.walls.map((x) => (x.id === w.id ? { ...x, materialId: id } : x)),
    ...(cover ? { surfaceRegions: m.surfaceRegions.map((r) => (r.id === cover.id ? { ...r, materialId: id } : r)) } : {}),
  }
  if (!whole) return out
  for (const strip of model.surfaceRegions) {
    if (strip.hostId !== w.id || strip.face !== 'OUTER' || strip.layer || strip.id === cover?.id) continue
    const own = materialWith(out, strip.materialId, look)
    out = { ...own.model, surfaceRegions: own.model.surfaceRegions.map((r) => (r.id === strip.id ? { ...r, materialId: own.id } : r)) }
  }
  return out
}

/** The walls a look spreads to: those of the same side of the house, or all the outside ones. */
function sharing(model: CanonicalBuildingModel, w: Wall, scope: unknown): Wall[] {
  if (scope !== 'FACADE' && scope !== 'HOUSE') return [w]
  const n = lineOfWall(w).n
  return model.walls.filter((x) => x.kind === w.kind && (scope === 'HOUSE' || dotOf(lineOfWall(x).n, n) > 0.999))
}

// --- the sheet --------------------------------------------------------------------------------------------------------

const memo = new WeakMap<CanonicalBuildingModel, Map<string, Limits>>()
type Range = { min: number; max: number }
type Limits = { push: Range; start: Range; end: Range; thickness: Range; height: Range | null }

const pushes = new WeakMap<CanonicalBuildingModel, Map<string, Range>>()

const isOpen = (model: CanonicalBuildingModel, w: Wall, e: WallEnd): boolean => jointAt(model, w.id, e) === undefined && wallAt(model, w.levelId, endOf(w, e), [w.id]) === undefined
const openEnd = (model: CanonicalBuildingModel, w: Wall): boolean => isOpen(model, w, 'START') || isOpen(model, w, 'END')

/** How far the wall can be pushed out and in. The walls that move together share the answer. */
export function pushRange(model: CanonicalBuildingModel, w: Wall): Range {
  let own = pushes.get(model)
  if (!own) pushes.set(model, (own = new Map()))
  const line = lineOfWall(w)
  const known = own.get(w.id)
  if (known) return known
  // first the walls and what is in the house, which is quick to ask; then the roof, from there
  const far = (to: number): number => {
    const bare = reach((v) => checked(model, wallCarried(model, w.id, v, { roofs: false }), true).ok, 0, to, STEP_M)
    if (bare === 0) return 0
    if (w.kind === 'EXTERIOR' && !openEnd(model, w)) return reach((v) => checked(model, wallCarried(model, w.id, v)).ok, 0, bare, STEP_M)
    // a partition, or a wall standing off the house, may be carried past a door or a window it cannot stand at: the way ends at the last place it can
    for (let v = bare; Math.abs(v) > STEP_M / 2; v = Math.round((v - Math.sign(v) * STEP_M) * 1000) / 1000) if (checked(model, wallCarried(model, w.id, v)).ok) return v
    return 0
  }
  const r: Range = { min: far(-FURTHEST_M), max: far(FURTHEST_M) }
  for (const x of movingWalls(model, w)) own.set(x.id, dotOf(lineOfWall(x).n, line.n) > 0 ? r : { min: -r.max, max: -r.min })
  return r
}

/** How far an end can go: what stands there is pushed, or the end alone moves. */
function endRange(model: CanonicalBuildingModel, w: Wall, end: WallEnd): Range {
  // a wall with an end in the open is set by that end; the house it stands at stays
  if (w.kind === 'EXTERIOR' && openEnd(model, w) && !isOpen(model, w, end)) return { min: 0, max: 0 }
  const beside = !twinAt(model, w, end) && (w.kind === 'EXTERIOR' || jointAt(model, w.id, end)) ? neighbourAt(model, w, end) : undefined
  if (beside && square(lineOfWall(w), lineOfWall(beside))) {
    const r = pushRange(model, beside)
    return (end === 'END' ? 1 : -1) * dotOf(lineOfWall(w).u, lineOfWall(beside).n) > 0 ? r : { min: -r.max, max: -r.min }
  }
  const holds = (v: number): boolean => checked(model, lengthened(model, w.id, end, v)).ok
  const most = reach(holds, 0, FURTHEST_M, STEP_M)
  const far = lengthened(model, w.id, end, Math.max(most, 1e-3))
  // less than a step from the wall ahead there is still that much to go
  const max = far.ok && checked(model, far).ok ? tidy(lengthOf(wallOf(far.model, w.id) as Wall) - lengthOf(w)) : most
  return { min: reach(holds, 0, Math.max(-FURTHEST_M, SHORTEST_WALL_M - lengthOf(w)), STEP_M), max: max > 0.002 ? max : most }
}

function limitsOf(model: CanonicalBuildingModel, w: Wall): Limits {
  let own = memo.get(model)
  if (!own) memo.set(model, (own = new Map()))
  const known = own.get(w.id)
  if (known) return known
  const holdsThick = (v: number): boolean => checked(model, thickened(model, w, v)).ok
  const thick: Range = { min: reach(holdsThick, w.thickness, Math.min(w.thickness, THIN_M[w.kind]), 0.01), max: reach(holdsThick, w.thickness, Math.max(w.thickness, THICK_M[w.kind]), 0.01) }
  const push = pushRange(model, w)
  // the last of the way is the whole of it: up to the wall that ends it
  const whole = (v: number): number => {
    const r = Math.abs(v) < 1e-9 || w.kind !== 'INTERIOR' ? null : pushedUp(model, w.id, v)
    return r?.ok ? tidy(outOf(lineOfWall(w), (wallOf(r.model, w.id) as Wall).start)) : v
  }
  const limits: Limits = {
    push: { min: whole(push.min), max: whole(push.max) },
    start: endRange(model, w, 'START'),
    end: endRange(model, w, 'END'),
    thickness: thick,
    height: heightRange(model, w),
  }
  own.set(w.id, limits)
  return limits
}

/** The height a wall is set by: its own when nothing stands on it, its storey's when it carries the house. */
function heightRange(model: CanonicalBuildingModel, w: Wall): Range | null {
  if (w.kind === 'EXTERIOR' && carries(model, w)) {
    const h = levelHeight(model, w.levelId)
    return h ? { min: h.min, max: h.max } : null
  }
  if (w.topProfile?.kind === 'POLYLINE') return null
  const level = model.levels.find((l) => l.id === w.levelId)
  const heads = model.openings.filter((o) => o.wallId === w.id || o.leaves?.some((l) => l.wallId === w.id)).map((o) => o.sill + Math.max(o.height, o.head?.kind === 'RAKED' ? o.head.heightFar : 0))
  const max = Math.max(topOf(model, w), w.topProfile ? topOf(model, { ...w, height: 99 }) : w.kind === 'EXTERIOR' ? Math.max(3, level?.height ?? 3) : ceilingOver(model, w, level?.height ?? w.height))
  return { min: tidy(Math.min(topOf(model, w), Math.max(LOWEST_PARTITION_M, ...heads.map((h) => Math.ceil((h + 0.05) * 100) / 100)))), max: tidy(max) }
}

/** The underside of the floor above, or the storey's height. */
function ceilingOver(model: CanonicalBuildingModel, w: Wall, height: number): number {
  const level = model.levels.find((l) => l.id === w.levelId)
  const above = level && model.levels.filter((l) => l.elevation > level.elevation + 0.5).sort((a, b) => a.elevation - b.elevation)[0]
  if (!level || !above) return Math.max(w.height, Math.min(height, 3.2))
  const slabs = model.slabs.filter((s) => s.levelId === above.id)
  return above.elevation - level.elevation - Math.max(0, ...slabs.map((s) => s.thickness - s.topOffset))
}

/** Whether anything stands on the wall: a roof it dies into, a storey over it, or it closes the house. */
export function carries(model: CanonicalBuildingModel, w: Wall): boolean {
  if (w.topProfile && w.topProfile.kind !== 'FLAT' && w.topProfile.kind !== 'POLYLINE') return true
  const ringed = model.wallRings.some((r) => r.wallIds.includes(w.id)) || w.tags?.includes(ENVELOPE_TAG) === true
  return ringed || (jointAt(model, w.id, 'START') !== undefined && jointAt(model, w.id, 'END') !== undefined)
}

function topOf(model: CanonicalBuildingModel, w: Wall): number {
  if (!w.topProfile || w.topProfile.kind === 'FLAT') return w.height
  const top = wallTops({ ...model, walls: model.walls.map((x) => (x.id === w.id ? w : x)) }, new Set([w.id])).get(w.id)
  if (!top) return w.height
  const L = lengthOf(w)
  return tidy(Math.max(...[0, L, ...top.breaks.filter((b) => b > 0 && b < L)].map((u) => Math.min(top.top(u, 0), top.top(u, w.thickness)))))
}

/** What moves when [w] is pushed: the walls themselves and what is in them; none of it is something to line up with. */
function movingWith(model: CanonicalBuildingModel, walls: readonly Wall[]): Set<string> {
  const out = new Set(walls.map((x) => x.id))
  for (const o of model.openings) if (out.has(o.wallId)) out.add(o.id)
  return out
}

type Tape = { key: string; value: number; min: number; max: number; line: [Vec3, Vec3]; /** The push that a metre more of it takes. */ per: 1 | -1 }

/** The clear distances across the rooms on either side of a partition, or on the inside of an outside wall. */
function tapesOf(model: CanonicalBuildingModel, w: Wall, push: Range | null): Tape[] {
  const box = wallBoxes(model).get(w.id)
  if (!box) return []
  const n = lineOfWall(w).n
  const moving = movingWith(model, movingWalls(model, w))
  const ahead = { side: Math.abs(n.x) > 0.5 ? (n.x > 0 ? 'MaxX' : 'MinX') : n.z > 0 ? 'MaxZ' : 'MinZ', per: -1 as const }
  const behind = { side: ahead.side.startsWith('Max') ? ahead.side.replace('Max', 'Min') : ahead.side.replace('Min', 'Max'), per: 1 as const }
  const clear = clearAround(model, w.levelId, box, moving, true)
  const found = (w.kind === 'INTERIOR' ? [ahead, behind] : [behind]).flatMap((d) => {
    const c = clear.find((x) => x.side === d.side)
    // a second leaf close behind is part of the wall, not the other side of a room
    return c && c.value > (w.kind === 'INTERIOR' ? 0.1 : 0.3) ? [{ ...d, ...c }] : []
  })
  const gap = (per: 1 | -1): number => found.find((c) => c.per === per)?.value ?? Infinity
  let least = push ? Math.max(push.min, -gap(1)) : 0
  let most = push ? Math.min(push.max, gap(-1)) : 0
  // short of the wall across, where the way ends there
  const stands = (v: number): boolean => Math.abs(v) < 1e-9 || checked(model, wallCarried(model, w.id, v)).ok
  if (push && least > push.min) least = back(least, stands)
  if (push && most < push.max) most = back(most, stands)
  return found.map((c) => ({ key: `distance${c.side}`, value: c.value, line: c.line, per: c.per, min: c.value + (c.per === 1 ? least : -most), max: c.value + (c.per === 1 ? most : -least) }))
}

function back(from: number, holds: (v: number) => boolean): number {
  for (let v = Math.trunc(from / STEP_M) * STEP_M; Math.abs(v) > STEP_M / 2; v = Math.round((v - Math.sign(v) * STEP_M) * 1000) / 1000) if (holds(v)) return v
  return 0
}

const lengthParam = (key: string, group: EditParam['group'], value: number, r: Range, step = 0.01, line?: [Vec3, Vec3]): EditParam => ({ key, group, type: 'LENGTH', value: Math.round(value * 1000) / 1000, min: Math.min(Math.ceil(r.min * 1000 - 1e-3) / 1000, Math.round(value * 1000) / 1000), max: Math.max(Math.floor(r.max * 1000 + 1e-3) / 1000, Math.round(value * 1000) / 1000), step, ...(line ? { line } : {}) })

/** How far a corner is let go by a handle, and a wall of the house turned: past what the house takes the finger is held. */
const CORNER_M = 3
const TURN_DEG = 40

type Corner = { end: WallEnd; key: 'corner1' | 'corner2'; out: Range; along: Range }
const cornersKnown = new WeakMap<CanonicalBuildingModel, Map<string, { corners: Corner[]; turn: Range | null }>>()
/** Which corners of the wall can go which way, and to which side it can turn: asked of the walls with a small step each. The roof is asked as the finger goes, for that takes a phone too long here. */
function cornersOf(model: CanonicalBuildingModel, w: Wall): { corners: Corner[]; turn: Range | null } {
  const own = cornersKnown.get(model) ?? new Map<string, { corners: Corner[]; turn: Range | null }>()
  cornersKnown.set(model, own)
  const known = own.get(w.id)
  if (known) return known
  const ok = (r: EditResult): boolean => checked(model, r).ok
  const range = (at: (v: number) => EditResult, step: number, most: number): Range => ({ min: ok(at(-step)) ? -most : 0, max: ok(at(step)) ? most : 0 })
  const can = canSkew(model, w)
  const corners = !can ? [] : (['START', 'END'] as const).map((end, i): Corner => ({
    end,
    key: i === 0 ? 'corner1' : 'corner2',
    out: range((out) => cornerMoved(model, w, end, { out, along: 0 }, allLaid), 0.1, CORNER_M),
    along: range((along) => cornerMoved(model, w, end, { out: 0, along }, allLaid), 0.1, CORNER_M),
  })).filter((c) => c.out.min < c.out.max || c.along.min < c.along.max)
  const turn = can ? range((deg) => wallTurned(model, w, deg, allLaid), 1, TURN_DEG) : null
  const found = { corners, turn: turn && turn.min < turn.max ? turn : null }
  own.set(w.id, found)
  return found
}

/** How far a wall of the house is turned from lying square to the rest, degrees. */
const offSquare = (model: CanonicalBuildingModel, w: Wall): number => { const a = lieOf(model, w); return a - Math.round(a / 90) * 90 }

/** How far the corner at [end] goes out for its wall to lie square to the house again. */
function squareAgain(model: CanonicalBuildingModel, w: Wall, end: WallEnd): number | null {
  const off = offSquare(model, w)
  return Math.abs(off) < 0.05 ? null : tidy(Math.tan((off * Math.PI) / 180) * lengthOf(w) * (end === 'END' ? 1 : -1))
}

export const WALLS: KindEditor = {
  takes: (model, id) => wallOf(model, id) !== undefined && !dormerWalls(model).has(id),

  sheet(model, id) {
    const w = wallOf(model, id)
    const level = w && model.levels.find((l) => l.id === w.levelId)
    if (!w || !level) return null
    const limits = limitsOf(model, w)
    const line = lineOfWall(w)
    const L = lengthOf(w)
    const y = (h: number): number => tidy(level.elevation + w.baseOffset + h)
    const top = topOf(model, w)
    const visible = Math.min(top, level.height)
    const on = (t: number, h: number, s = 0): Vec3 => {
      const p = pointAt(line, t, s)
      return { x: tidy(p.x), y: y(h), z: tidy(p.z) }
    }
    const axis = (v: Vec2, k = 1): Vec3 => ({ x: tidy(v.x * k), y: 0, z: tidy(v.z * k) })
    // the wall gives at its end when what stands there can give; else at its start
    const side: WallEnd = limits.end.max - limits.end.min > 1e-9 ? 'END' : 'START'
    const given = side === 'END' ? limits.end : limits.start
    const half = visible / 2
    const middle = w.kind === 'INTERIOR' ? -w.thickness / 2 : 0
    const breast = Math.min(half, 1.1)
    const turn = turns(model, w) ? angleOf(model, w) : null
    const skew = cornersOf(model, w)
    const leans = w.kind === 'INTERIOR' ? leanRange(model, w) : null
    const lies = tidy(Math.round(offSquare(model, w) * 10) / 10)
    // along its own line, as far as both its ends can go
    const glide = glideOf(model, w, limits)
    const params: EditParam[] = [
      lengthParam('length', 'SIZE', L, { min: L + given.min, max: L + given.max }, 0.01, [on(0, breast), on(L, breast)]),
      ...(limits.height ? [lengthParam('height', 'SIZE', heightOf(model, w, top), limits.height, 0.01, [on(L / 2, 0), on(L / 2, heightOf(model, w, top))])] : []),
      lengthParam('thickness', 'SIZE', w.thickness, limits.thickness, 0.01, [on(L / 2, visible), on(L / 2, visible, -w.thickness)]),
      ...tapesOf(model, w, limits.push).map((t) => lengthParam(t.key, 'PLACE', t.value, t, STEP_M, t.line)),
      lengthParam('push', 'PLACE', 0, limits.push, STEP_M),
      lengthParam('offsetStart', 'PLACE', 0, limits.start, STEP_M),
      lengthParam('offsetEnd', 'PLACE', 0, limits.end, STEP_M),
      ...(glide.max - glide.min > 1e-9 ? [lengthParam('slide', 'PLACE', 0, glide, STEP_M)] : []),
      ...(turn === null ? [] : [{ key: 'rotation', group: 'PLACE', type: 'ANGLE', value: turn, min: -90, max: 90, step: 5 } as EditParam]),
      ...(skew.turn ? [{ key: 'rotation', group: 'PLACE', type: 'ANGLE', value: lies, min: tidy(lies + skew.turn.min), max: tidy(lies + skew.turn.max), step: 1 } as EditParam] : []),
      ...skew.corners.flatMap((c) => [...(c.out.min < c.out.max ? [lengthParam(`${c.key}Out`, 'SHAPE', 0, c.out, STEP_M)] : []), ...(c.along.min < c.along.max ? [lengthParam(`${c.key}Along`, 'SHAPE', 0, c.along, STEP_M)] : [])]),
      ...(leans ? [{ key: 'lean', group: 'SHAPE', type: 'ANGLE', value: w.leanDeg ?? 0, ...leans, step: 1 } as EditParam] : []),
      ...lookParams(model, outsideOf(model, w), 'WALL'),
      ...(w.kind === 'EXTERIOR' ? [{ key: 'scope', group: 'LOOK', type: 'CHOICE', value: 'THIS', options: ['THIS', 'FACADE', 'HOUSE'] } as EditParam] : [{ key: 'scope', group: 'LOOK', type: 'CHOICE', value: 'THIS', options: ['THIS', 'HOUSE'] } as EditParam]),
    ]
    const inside = w.kind === 'INTERIOR'
    const up: Vec3 = { x: 0, y: 1, z: 0 }
    const about = { levelId: w.levelId, inside }
    const own = movingWith(model, movingWalls(model, w))
    const tapes = inside ? tapesOf(model, w, null) : []
    // a partition in the middle of what it parts
    const between = tapes.length === 2 ? [{ value: (tapes.find((t) => t.per === -1)!.value - tapes.find((t) => t.per === 1)!.value) / 2, code: 'CENTRE', line: [tapes[0].line[1], tapes[1].line[1]] as [Vec3, Vec3] }] : []
    const faces = [on(0, breast), on(L, breast), ...(inside ? [on(0, breast, -w.thickness), on(L, breast, -w.thickness)] : [])]
    const push = { param: 'push', axis: axis(line.n), perMetre: 1, ...limits.push, step: STEP_M, ...guided(guidesFor(model, { ...about, axis: axis(line.n), value: 0, ...limits.push, edges: faces, skip: own, extra: between })) }
    const endAxis = (e: WallEnd): EditHandle['axes'][number] => {
      const way = axis(line.u, e === 'END' ? 1 : -1)
      const range = e === 'END' ? limits.end : limits.start
      const beside = !inside || jointAt(model, w.id, e) ? neighbourAt(model, w, e) : undefined
      const skip = new Set([...movingWith(model, beside ? movingWalls(model, beside) : []), w.id])
      const t = e === 'END' ? L : 0
      return { param: e === 'END' ? 'offsetEnd' : 'offsetStart', axis: way, perMetre: 1, ...range, step: STEP_M, ...guided(guidesFor(model, { ...about, axis: way, value: 0, ...range, edges: [on(t, breast), ...(inside ? [on(t, breast, -w.thickness)] : [])], skip })) }
    }
    const start = endAxis('START')
    const end = endAxis('END')
    const high = limits.height && { min: Math.ceil(limits.height.min * 1000 - 1e-3) / 1000, max: Math.floor(limits.height.max * 1000 + 1e-3) / 1000 }
    // a storey's height takes everything over it along: only a wall of its own height has something to be level with
    const levelled = high && !(w.kind === 'EXTERIOR' && carries(model, w)) ? guided(guidesFor(model, { ...about, axis: up, value: heightOf(model, w, top), ...high, edges: [on(L / 2, heightOf(model, w, top), middle)], skip: own })) : {}
    const handles: EditHandle[] = [
      { key: 'push', shape: 'MOVE', at: on(L / 2, half, middle), axes: [push, ...(glide.max - glide.min > 1e-9 ? [{ param: 'slide', axis: axis(line.u), perMetre: 1, ...glide, step: STEP_M }] : [])] },
      { key: 'start', shape: 'SIDE', at: on(0, half, middle), axes: [start] },
      { key: 'end', shape: 'SIDE', at: on(L, half, middle), axes: [end] },
      ...(limits.height ? [{ key: 'top', shape: 'TOP', at: on(L / 2, visible, middle), axes: [{ param: 'height', axis: up, perMetre: 1, ...high, step: STEP_M, ...levelled }] } as EditHandle] : []),
    ]
    // thicker: an outside wall on its inside, a partition on both its sides alike
    const thick = (k: 1 | -1, perMetre: number): EditHandle => ({ key: k > 0 ? 'thick' : 'thickBack', shape: 'SIDE', at: on(L / 2, half, k > 0 ? 0 : -w.thickness), axes: [{ param: 'thickness', axis: axis(line.n, k), perMetre, min: limits.thickness.min, max: limits.thickness.max, step: 0.01 }] })
    handles.push(...(inside ? [thick(1, 2), thick(-1, 2)] : [thick(-1, 1)]))
    // its head by itself: the foot stays where it stands
    if (leans) {
      const tall = Math.max(0.5, visible)
      handles.push({ key: 'head', shape: 'CORNER', at: on(L / 2, visible, middle + Math.tan(((w.leanDeg ?? 0) * Math.PI) / 180) * visible), axes: [{ param: 'lean', axis: axis(line.n), perMetre: 180 / Math.PI / tall, ...leans, step: 1, ...guided([{ value: 0, code: 'RIGHT_ANGLE' }]) }] })
    }
    if (turn !== null) handles.push({ key: 'turn', shape: 'TURN', at: on(L / 2, half, middle), axes: [{ param: 'rotation', axis: { x: 0, y: -1, z: 0 }, perMetre: 1, min: -180, max: 180, step: 1, snaps: [0, 45, -45, 90, -90, 135, -135, 180, -180] }] })
    if (skew.turn) handles.push({ key: 'turn', shape: 'TURN', at: on(L / 2, half, middle), axes: [{ param: 'rotation', axis: { x: 0, y: -1, z: 0 }, perMetre: 1, min: tidy(lies + skew.turn.min), max: tidy(lies + skew.turn.max), step: 1, snaps: [0] }] })
    // a corner of the house by itself: the two walls that meet there turn to it
    for (const c of skew.corners) {
      const beside = cornerWith(model, w, c.end)
      const back = beside && squareAgain(model, beside.wall, beside.end)
      const way = c.end === 'END' ? 1 : -1
      const within = (r: Range, g: EditGuide[], own: number | null | undefined): Pick<EditHandle['axes'][number], 'snaps' | 'guides'> => guided([...(typeof own === 'number' ? [{ value: tidy(own), code: 'RIGHT_ANGLE' }] : []), ...g].filter((x) => x.value >= r.min && x.value <= r.max).sort((a, b) => Math.abs(a.value) - Math.abs(b.value)))
      const along = c.end === 'END' ? end : start
      handles.push({ key: c.end === 'END' ? 'cornerEnd' : 'cornerStart', shape: 'CORNER', at: on(c.end === 'END' ? L : 0, visible), axes: [
        { param: `${c.key}Along`, axis: axis(line.u, way), perMetre: 1, ...c.along, step: STEP_M, ...within(c.along, along.guides ?? [], back && beside ? back * Math.sign(dotOf(line.u, lineOfWall(beside.wall).n)) * way : null) },
        { param: `${c.key}Out`, axis: axis(line.n), perMetre: 1, ...c.out, step: STEP_M, ...within(c.out, push.guides ?? [], squareAgain(model, w, c.end)) },
      ] })
    }
    return {
      target: id,
      kind: w.kind === 'INTERIOR' ? 'PARTITION' : 'WALL',
      name: w.name ?? null,
      params,
      handles: handles.filter((h) => h.axes.some((a) => a.max - a.min > 1e-9)).map((h) => ({ ...h, axes: h.axes.filter((a) => a.max - a.min > 1e-9) })),
      actions: [...(L > 2 * SHORTEST_WALL_M ? [{ code: 'SPLIT' } as const] : []), ...(removable(model, w) ? [{ code: 'REMOVE' } as const] : [])],
      additions: [],
      ...(inside ? { run: runOf(model, w) } : {}),
    }
  },

  set(model, id, values) {
    let m = model
    const notices: NonNullable<Extract<EditResult, { ok: true }>['notices']> = []
    const step = (r: EditResult): EditResult | null => {
      if (!r.ok) return r
      m = r.model
      notices.push(...(r.notices ?? []))
      return null
    }
    const now = (): Wall => wallOf(m, id) as Wall
    for (const key of ['distanceMinX', 'distanceMaxX', 'distanceMinZ', 'distanceMaxZ'] as const) {
      if (!(key in values)) continue
      const v = values[key]
      const tape = tapesOf(m, now(), null).find((t) => t.key === key)
      if (typeof v !== 'number' || !tape) return refusal('OUT_OF_RANGE', id)
      const bad = step(wallCarried(m, id, tidy((v - tape.value) * tape.per)))
      if (bad) return bad
    }
    if ('rotation' in values) {
      if (typeof values.rotation !== 'number') return refusal('OUT_OF_RANGE', id)
      const skews = canSkew(m, now())
      if (!skews && !turns(m, now())) return refusal('NOT_EDITABLE', id)
      const bad = step(skews ? wallTurned(m, now(), values.rotation - offSquare(m, now())) : turned(m, now(), values.rotation))
      if (bad) return bad
    }
    for (const [key, end] of [['corner1', 'START'], ['corner2', 'END']] as const) {
      const [out, along] = [values[`${key}Out`], values[`${key}Along`]]
      if (out === undefined && along === undefined) continue
      if ((out !== undefined && typeof out !== 'number') || (along !== undefined && typeof along !== 'number')) return refusal('OUT_OF_RANGE', id)
      const bad = step(cornerMoved(m, now(), end, { out: out ?? 0, along: along ?? 0 }))
      if (bad) return bad
    }
    if ('lean' in values) {
      const bad = step(leant(m, now(), values.lean))
      if (bad) return bad
    }
    for (const key of ['thickness', 'height', 'push', 'slide', 'offsetStart', 'offsetEnd', 'length'] as const) {
      if (!(key in values)) continue
      const v = values[key]
      if (typeof v !== 'number') return refusal('OUT_OF_RANGE', id)
      const w = now()
      const bad = step(
        key === 'thickness'
          ? v < 0.05 || v > 1
            ? refusal('OUT_OF_RANGE', id)
            : thickened(m, w, v)
          : key === 'height'
            ? heightSet(m, w, v)
            : key === 'push'
              ? pushedUp(m, id, v)
              : key === 'slide'
                ? Math.abs(v) < 1e-9 ? { ok: true, model: m } : slid(m, id, v)
              : key === 'offsetStart'
                ? lengthened(m, id, 'START', v)
                : key === 'offsetEnd'
                  ? lengthened(m, id, 'END', v)
                  : lengthSet(m, w, v),
      )
      if (bad) return bad
    }
    const look = lookIn(values)
    if (look === 'BAD') return refusal('OUT_OF_RANGE', id)
    const scope = values.scope
    if (scope !== undefined && !['THIS', 'FACADE', 'HOUSE'].includes(scope as string)) return refusal('OUT_OF_RANGE', id)
    if (look) for (const w of sharing(m, now(), scope)) m = painted(m, wallOf(m, w.id) as Wall, look, scope === 'FACADE' || scope === 'HOUSE')
    else if (scope === 'FACADE' || scope === 'HOUSE') {
      // the whole side finished as this wall is
      const like = m.materials.find((x) => x.id === outsideOf(m, now()))
      if (like) for (const w of sharing(m, now(), scope)) if (w.id !== id) m = painted(m, wallOf(m, w.id) as Wall, { colour: like.color, ...(like.finishClass ? { finish: like.finishClass } : {}) })
    }
    return { ok: true, model: m, notices }
  },

  remove(model, id, span) {
    const w = wallOf(model, id)
    if (!w) return refusal('UNKNOWN_TARGET', id)
    if (span) return partGone(model, w, span)
    if (!removable(model, w)) return refusal('HOLDS_OTHERS', id)
    const gone = wallGone(model, w)
    if (w.kind !== 'INTERIOR') return { ok: true, model: gone, notices: [] }
    const rooms = roomsWithout(model, w)
    return { ok: true, model: { ...gone, rooms: rooms.rooms }, notices: rooms.changed > 0 ? [{ code: 'ROOMS_CHANGED', count: rooms.changed }] : [] }
  },

  split: (model, id, where) => splitWall(model, id, where),
}

function heightOf(model: CanonicalBuildingModel, w: Wall, top: number): number {
  if (w.kind === 'EXTERIOR' && carries(model, w)) return levelHeight(model, w.levelId)?.value ?? top
  return top
}

/** A partition leans no further than this, degrees. */
const LEANS_MOST = 30

/** Whether the head of a partition leaning by [deg] is still in the open: in no other wall of its storey. */
function leansInto(model: CanonicalBuildingModel, w: Wall, deg: number): string | null {
  const line = lineOfWall(w)
  const L = lengthOf(w)
  const by = Math.tan((deg * Math.PI) / 180) * topOf(model, w)
  for (const k of model.walls) {
    if (k.id === w.id || k.levelId !== w.levelId) continue
    const l = lineOfWall(k)
    const corners = [k.start, k.end].flatMap((p) => [p, { x: p.x - l.n.x * k.thickness, z: p.z - l.n.z * k.thickness }])
    const s = corners.map((p) => outOf(line, p))
    const t = corners.map((p) => alongOf(line, p))
    // what stands across it, it slides along; what stands along it, it would go into
    if (!parallel(line, l) || Math.min(...t) > L - 0.05 || Math.max(...t) < 0.05) continue
    const [near, far] = [Math.min(...s), Math.max(...s)]
    if (deg > 0 ? near > -0.05 && near < by : far < -w.thickness + 0.05 && far > by - w.thickness) return k.id
  }
  return null
}

function leanRange(model: CanonicalBuildingModel, w: Wall): Range | null {
  const most = (way: number): number => { let d = 0; while (d < LEANS_MOST && !leansInto(model, w, way * (d + 1))) d++; return d }
  const r = { min: Math.min(-most(-1), w.leanDeg ?? 0), max: Math.max(most(1), w.leanDeg ?? 0) }
  return r.max - r.min > 0.5 ? r : null
}

function leant(model: CanonicalBuildingModel, w: Wall, v: unknown): EditResult {
  if (w.kind !== 'INTERIOR') return refusal('NOT_EDITABLE', w.id)
  if (typeof v !== 'number' || Math.abs(v) > LEANS_MOST + 1e-9) return refusal('OUT_OF_RANGE', w.id)
  const into = leansInto(model, w, v)
  if (into) return refusal('NO_ROOM', into)
  const { leanDeg: _, ...rest } = w
  const next: Wall = Math.abs(v) < 0.05 ? rest : { ...rest, leanDeg: Math.round(v * 10) / 10 }
  return { ok: true, model: { ...model, walls: model.walls.map((x) => (x.id === w.id ? next : x)) } }
}

function heightSet(model: CanonicalBuildingModel, w: Wall, v: number): EditResult {
  if (w.kind === 'EXTERIOR' && carries(model, w)) return setLevelHeight(model, w.levelId, v)
  const r = heightRange(model, w)
  if (!r) return refusal('NOT_EDITABLE', w.id)
  if (v < r.min - 1e-3 || v > r.max + 1e-3) return refusal('OUT_OF_RANGE', w.id, v < r.min ? r.min : r.max)
  // at the roof again: the wall dies into it as before, its nominal height the storey's
  const level = model.levels.find((l) => l.id === w.levelId)
  const full = w.topProfile && v > r.max - 0.005 ? Math.max(v, level?.height ?? v) : v
  const h = tidy(full)
  const surfaceRegions = model.surfaceRegions.map((x) => {
    if (x.hostId !== w.id || x.spread) return x
    const b = (q: number): number => (q > w.height - 0.02 ? h : Math.min(q, h))
    const outline = x.outline?.map((q) => ({ a: q.a, b: tidy(b(q.b)) }))
    return outline ? { ...x, outline, rect: boxOf(outline) } : { ...x, rect: { ...x.rect, b1: tidy(b(x.rect.b1)) } }
  })
  return { ok: true, model: { ...model, surfaceRegions, walls: model.walls.map((x) => (x.id === w.id ? { ...x, height: h } : x)) } }
}

function lengthSet(model: CanonicalBuildingModel, w: Wall, v: number): EditResult {
  if (v < SHORTEST_WALL_M - 1e-9) return refusal('TOO_SMALL', w.id, SHORTEST_WALL_M)
  const by = v - lengthOf(w)
  if (Math.abs(by) < 6e-4) return { ok: true, model }
  const end = checked(model, lengthened(model, w.id, 'END', by))
  if (end.ok) return end
  const start = checked(model, lengthened(model, w.id, 'START', by))
  return start.ok ? start : end
}

// --- taking away ------------------------------------------------------------------------------------------------------

/** A partition goes; an outside wall only when the house stays closed without it: one with an end in the open. */
/** A partition, or a wall that stands by itself, may stand at any angle; a wall of the house closes it. */
const turns = (model: CanonicalBuildingModel, w: Wall): boolean => canTurn(model, w, w.kind === 'INTERIOR' || (removable(model, w) && isOpen(model, w, 'START') && isOpen(model, w, 'END')))

function removable(model: CanonicalBuildingModel, w: Wall): boolean {
  if (w.kind === 'INTERIOR') return !model.wallJunctions.some((j) => j.kind !== 'CORNER' && j.againstWallId === w.id)
  if (dormerWalls(model).has(w.id) || model.wallRings.some((r) => r.wallIds.includes(w.id)) || w.tags?.includes(ENVELOPE_TAG)) return false
  return openEnd(model, w)
}

function wallGone(model: CanonicalBuildingModel, w: Wall): CanonicalBuildingModel {
  const own = new Set(model.openings.filter((o) => o.wallId === w.id).map((o) => o.id))
  const fills = new Set([...model.windows, ...model.doors].filter((f) => own.has(f.openingId)).map((f) => f.id))
  const gone = new Set([...own, ...fills])
  const m = without(model, w.id)
  const openings = m.openings.filter((o) => !own.has(o.id)).map((o) => (o.leaves?.some((l) => l.wallId === w.id) ? dropLeaf(o, w.id) : o))
  return {
    ...m,
    openings,
    windows: m.windows.filter((x) => !fills.has(x.id)),
    doors: m.doors.filter((x) => !fills.has(x.id)),
    relationships: m.relationships.filter((r) => !gone.has(r.from) && !gone.has(r.to)),
    constraints: m.constraints.map((c) => ({ ...c, targetIds: c.targetIds.filter((t) => !gone.has(t)) })).filter((c) => c.targetIds.length > 0),
    assemblies: m.assemblies.map((a) => (a.kind === 'FACADE' ? { ...a, openingIds: a.openingIds.filter((x) => !gone.has(x)) } : a)),
  }
}

function dropLeaf<T extends { leaves?: { wallId: string; offset: number }[] }>(o: T, wallId: string): T {
  const leaves = o.leaves?.filter((l) => l.wallId !== wallId)
  const { leaves: _, ...rest } = o
  return (leaves && leaves.length > 0 ? { ...rest, leaves } : rest) as T
}

// --- a part of it -----------------------------------------------------------------------------------------------------

/** Less wall than this between two others is their joint, not a part of its own. */
const PIECE_M = 0.2
/** How near its face another wall has to come to meet it. */
const MEETS_M = 0.06

/** Where other walls of the storey meet [w], as stretches of it, in order. */
function metBy(model: CanonicalBuildingModel, w: Wall): Array<[number, number]> {
  const line = lineOfWall(w)
  const L = lengthOf(w)
  const out: Array<[number, number]> = []
  for (const k of model.walls) {
    if (k.id === w.id || k.levelId !== w.levelId) continue
    const l = lineOfWall(k)
    const corners = [k.start, k.end].flatMap((p) => [p, { x: p.x - l.n.x * k.thickness, z: p.z - l.n.z * k.thickness }])
    const s = corners.map((p) => outOf(line, p))
    if (Math.min(...s) > MEETS_M || Math.max(...s) < -w.thickness - MEETS_M || parallel(line, l)) continue
    // only what of it lies at the wall: a wall aslant is long along it farther off
    const near = corners.filter((_, i) => s[i] < MEETS_M + 1e-9 && s[i] > -w.thickness - MEETS_M - 1e-9)
    const t = (near.length > 0 ? near : corners).map((p) => alongOf(line, p))
    const lo = Math.max(0, Math.min(...t))
    const hi = Math.min(L, Math.max(...t))
    if (hi > lo) out.push([lo, hi])
  }
  return out.sort((a, b) => a[0] - b[0])
}

function runOf(model: CanonicalBuildingModel, w: Wall): WallRun {
  const line = lineOfWall(w)
  const L = lengthOf(w)
  const pieces: WallRun['pieces'] = []
  let from = 0
  for (const [lo, hi] of [...metBy(model, w), [L, L] as [number, number]]) {
    if (lo - from >= PIECE_M) pieces.push({ from: tidy(from), to: tidy(lo) })
    from = Math.max(from, hi)
  }
  const flat = (p: Vec2): Vec2 => ({ x: tidy(p.x), z: tidy(p.z) })
  return { start: flat(at(line, 0, 0)), along: { x: line.u.x, z: line.u.z }, across: { x: -line.n.x * w.thickness, z: -line.n.z * w.thickness }, length: tidy(L), pieces: pieces.length > 0 ? pieces : [{ from: 0, to: tidy(L) }] }
}

/** A part of a partition goes; what is left on each side of it is a partition of its own, the longer under the old id. */
function partGone(model: CanonicalBuildingModel, w: Wall, span: { from: number; to: number }): EditResult {
  if (w.kind !== 'INTERIOR') return refusal('NOT_EDITABLE', w.id)
  const L = lengthOf(w)
  let from = Math.max(0, Math.min(span.from, span.to))
  let to = Math.min(L, Math.max(span.from, span.to))
  if (!(to - from > 1e-6)) return refusal('OUT_OF_RANGE', w.id)
  // a door is never cut: it goes with the part most of it is in
  for (const o of model.openings) for (const l of [{ wallId: o.wallId, offset: o.offset }, ...(o.leaves ?? [])]) {
    if (l.wallId !== w.id) continue
    const [a, b] = [l.offset, l.offset + o.width]
    const goes = (a + b) / 2 > from && (a + b) / 2 < to
    if (goes) {
      from = Math.min(from, a - SPLIT_CLEAR_M)
      to = Math.max(to, b + SPLIT_CLEAR_M)
    } else if (b <= (from + to) / 2) from = Math.max(from, b + SPLIT_CLEAR_M)
    else if (a >= (from + to) / 2) to = Math.min(to, a - SPLIT_CLEAR_M)
  }
  if (from < SHORTEST_WALL_M) from = 0
  if (to > L - SHORTEST_WALL_M) to = L
  if (from === 0 && to === L) return WALLS.remove!(model, w.id)
  if (to - from < 0.01) return refusal('NO_ROOM', w.id)
  let m = model
  let part = w.id
  const laterStays = L - to > from
  if (to < L) {
    const r = cutInTwo(m, w, tidy(to), null, laterStays ? 'second' : 'first')
    m = r.model
    part = r.first
  }
  if (from > 0) {
    const r = cutInTwo(m, wallOf(m, part) as Wall, tidy(from), null, 'first')
    m = r.model
    part = r.second
  }
  const middle = wallOf(m, part) as Wall
  const rooms = roomsWithout(m, middle)
  return {
    ok: true,
    model: { ...wallGone(m, middle), rooms: rooms.rooms },
    notices: rooms.changed > 0 ? [{ code: 'ROOMS_CHANGED', count: rooms.changed }] : [],
  }
}

// --- splitting --------------------------------------------------------------------------------------------------------

/** How far from an opening a split may stand; the return wall the parts will need takes its thickness more. */
const SPLIT_CLEAR_M = 0.05
/** How far the split may be moved from the finger to find room. */
const SPLIT_SEARCH_M = 1.5

/**
 * The wall and what stands on its line above and below, cut in two where the finger pointed (or as near as openings
 * allow). Nothing is seen of it yet; from now on the two parts move apart, a return wall between them.
 */
export function splitWall(model: CanonicalBuildingModel, id: string, where: Vec3): EditResult {
  const w = wallOf(model, id)
  if (!w) return refusal('UNKNOWN_TARGET', id)
  const line = lineOfWall(w)
  const stack = movingWalls(model, w)
  const wish = alongOf(line, where)
  /** `room`: how much beside the split has to be free of openings and of partitions standing on the wall. */
  const blocked = (t: number, room: number): boolean => {
    if (t < SHORTEST_WALL_M + w.thickness || t > lengthOf(w) - SHORTEST_WALL_M - w.thickness) return true
    for (const x of stack) {
      const a = alongOf(line, x.start)
      const b = alongOf(line, x.end)
      const lo = Math.min(a, b)
      const hi = Math.max(a, b)
      if (t <= lo || t >= hi) continue
      if (t < lo + SHORTEST_WALL_M || t > hi - SHORTEST_WALL_M) return true
      const s = Math.sign(b - a)
      for (const o of model.openings) {
        for (const leaf of [{ wallId: o.wallId, offset: o.offset }, ...(o.leaves ?? [])]) {
          if (leaf.wallId !== x.id) continue
          const p = a + s * leaf.offset
          const q = a + s * (leaf.offset + o.width)
          if (t > Math.min(p, q) - SPLIT_CLEAR_M - room && t < Math.max(p, q) + SPLIT_CLEAR_M + room) return true
        }
      }
      if (room > 0) {
        for (const k of model.walls) {
          if (k.levelId !== x.levelId || !square(line, lineOfWall(k))) continue
          for (const p of [k.start, k.end]) {
            const s = outOf(line, p)
            if (s > SPLIT_CLEAR_M || s < -x.thickness - SPLIT_CLEAR_M) continue
            const c = alongOf(line, p)
            const d = c - k.thickness * dotOf(lineOfWall(k).n, line.u)
            if (t > Math.min(c, d) - room && t < Math.max(c, d) + room) return true
          }
        }
      }
    }
    return false
  }
  const offers: number[] = []
  for (let k = 0; k * 0.01 <= SPLIT_SEARCH_M; k++) offers.push(wish + k * 0.01, wish - k * 0.01)
  const places = offers.map((x) => Math.round(x * 100) / 100)
  const T = Math.max(...stack.map((x) => x.thickness))
  const t = places.find((x) => !blocked(x, T)) ?? places.find((x) => !blocked(x, 0))
  if (t === undefined) return refusal('NO_ROOM', id)

  const tag = `${CORNER_TAG}e${editSerial()}`
  let m = model
  let select = id
  for (const x of stack) {
    const cut = alongOf(lineOfWall(x), pointAt(line, t, 0))
    const L = lengthOf(x)
    if (cut < SHORTEST_WALL_M || cut > L - SHORTEST_WALL_M) continue
    const r = cutInTwo(m, x, tidy(cut), tag)
    m = r.model
    if (x.id === id) select = alongOf(line, where) >= t === (r.first === id) ? r.second : r.first
  }
  return { ok: true, model: m, notices: Math.abs(t - wish) > 0.02 ? [{ code: 'SNAPPED', target: id }] : [], select }
}

/** One wall as two in one line, the longer part under the old id. */
function cutInTwo(model: CanonicalBuildingModel, w: Wall, cut: number, tag: string | null, keeps?: 'first' | 'second'): { model: CanonicalBuildingModel; first: string; second: string } {
  const L = lengthOf(w)
  const line = lineOfWall(w)
  const point = at(line, cut, 0)
  const keepsFirst = keeps ? keeps === 'first' : cut >= L / 2
  const other = freshId(model, 'wall')
  const firstId = keepsFirst ? w.id : other
  const secondId = keepsFirst ? other : w.id
  let m = ringsOpened(model, w.id)
  const base = m.walls.find((x) => x.id === w.id) as Wall
  const tags = [...(base.tags ?? []), ...(tag === null ? [] : [tag])]
  // marks of earlier splits stay with the end they are at
  const stays = (part: 'first' | 'second'): string[] =>
    tags.filter((x) => {
      if (!x.startsWith(CORNER_TAG) || x === tag) return true
      const mate = m.walls.find((k) => k.id !== w.id && k.levelId === w.levelId && k.tags?.includes(x))
      if (!mate) return false
      const t = Math.min(...[mate.start, mate.end].map((p) => Math.abs(alongOf(line, p))))
      const u = Math.min(...[mate.start, mate.end].map((p) => Math.abs(alongOf(line, p) - L)))
      return part === 'first' ? t < u : u <= t
    })
  const profile = (from: number, to: number): Wall['topProfile'] => {
    const p = base.topProfile
    if (p?.kind !== 'POLYLINE') return p
    const h = (u: number): number => {
      const q = p.points
      if (u <= q[0].u) return q[0].height
      for (let i = 0; i + 1 < q.length; i++) if (u <= q[i + 1].u) return q[i + 1].u - q[i].u < 1e-9 ? q[i + 1].height : q[i].height + ((u - q[i].u) / (q[i + 1].u - q[i].u)) * (q[i + 1].height - q[i].height)
      return q[q.length - 1].height
    }
    return { kind: 'POLYLINE', points: [{ u: 0, height: h(from) }, ...p.points.filter((q) => q.u > from + 1e-6 && q.u < to - 1e-6).map((q) => ({ u: tidy(q.u - from), height: q.height })), { u: tidy(to - from), height: h(to) }] }
  }
  const part = (id: string, start: Vec2, end: Vec2, from: number, to: number, which: 'first' | 'second'): Wall => {
    const top = profile(from, to)
    return { ...base, id, start, end, tags: stays(which), ...(top ? { topProfile: top } : {}), ...(id === w.id ? {} : { name: undefined }) }
  }
  const strip = (x: Wall): Wall => Object.fromEntries(Object.entries(x).filter(([, v]) => v !== undefined)) as Wall
  const first = strip(part(firstId, base.start, point, 0, cut, 'first'))
  const second = strip(part(secondId, point, base.end, cut, L, 'second'))
  // corners: the start's stay with the first part, the end's with the second
  const re = (ref: { wallId: string; end: WallEnd }): { wallId: string; end: WallEnd } => (ref.wallId === w.id ? { ...ref, wallId: ref.end === 'START' ? firstId : secondId } : ref)
  const topology = resolveWallTopology(model)
  m = {
    ...m,
    walls: m.walls.flatMap((x) => (x.id === w.id ? [first, second] : [x])),
    wallJunctions: m.wallJunctions.map((j) => {
      if (j.kind === 'CORNER') {
        const a = re(j.a)
        const b = re(j.b)
        return { ...j, a, b, owner: j.owner === w.id ? (j.a.wallId === w.id ? a.wallId : b.wallId) : j.owner }
      }
      const contact = topology.junctions.get(j.id)?.contact
      return { ...j, wall: re(j.wall), againstWallId: j.againstWallId === w.id && contact ? (contact.a0 + contact.a1) / 2 < cut ? firstId : secondId : j.againstWallId }
    }),
    openings: m.openings.map((o) => {
      const place = (l: { wallId: string; offset: number }): { wallId: string; offset: number } => (l.wallId !== w.id ? l : l.offset + o.width / 2 < cut ? { wallId: firstId, offset: l.offset } : { wallId: secondId, offset: tidy(l.offset - cut) })
      if (o.wallId !== w.id && !o.leaves?.some((l) => l.wallId === w.id)) return o
      return { ...o, ...place({ wallId: o.wallId, offset: o.offset }), ...(o.leaves ? { leaves: o.leaves.map(place) } : {}) }
    }),
    surfaceRegions: m.surfaceRegions.flatMap((r) => (r.hostId === w.id ? regionCut(m, r, cut, firstId, secondId, L) : [r])),
    ...(m.sideFinishes ? { sideFinishes: m.sideFinishes.flatMap((s) => sideCut(s, w.id, firstId, secondId)) } : {}),
    linearSolids: m.linearSolids.map((s) => (s.hostId === w.id ? { ...s, hostId: alongOf(line, { x: (s.start.x + s.end.x) / 2, z: (s.start.z + s.end.z) / 2 }) < cut ? firstId : secondId } : s)),
    wallPanels: m.wallPanels.map((s) => (s.hostId === w.id ? { ...s, hostId: alongOf(line, { x: (s.start.x + s.end.x) / 2, z: (s.start.z + s.end.z) / 2 }) < cut ? firstId : secondId } : s)),
    terraces: m.terraces.map((t) => (t.hostWallIds?.includes(w.id) ? { ...t, hostWallIds: [...t.hostWallIds, other] } : t)),
    platforms: m.platforms.map((t) => (t.hostWallIds?.includes(w.id) ? { ...t, hostWallIds: [...t.hostWallIds, other] } : t)),
    // a roof that bears on the wall bears on both parts
    relationships: m.relationships.flatMap((r) => (r.to === w.id || r.from === w.id ? [r, { ...r, id: freshId(m, 'relationship', `${r.id}`), from: r.from === w.id ? other : r.from, to: r.to === w.id ? other : r.to }] : [r])),
  }
  return { model: m, first: firstId, second: secondId }
}

/** The start of a wall cut in two is the first part's, its end the second's; along its faces both parts have what it had. */
function sideCut(s: SideFinish, was: string, firstId: string, secondId: string): SideFinish[] {
  const { wallId, side } = s.flushWith
  const at = wallId !== was ? wallId : side === 'END' ? secondId : firstId
  const hosts = s.hostId !== was ? [s.hostId] : wallId === was && side === 'START' ? [firstId] : wallId === was && side === 'END' ? [secondId] : [firstId, secondId]
  return hosts.map((hostId) => ({ ...s, hostId, flushWith: { wallId: at, side } }))
}

function regionCut(model: CanonicalBuildingModel, r: SurfaceRegion, cut: number, firstId: string, secondId: string, L: number): SurfaceRegion[] {
  if (r.face === 'START') return [{ ...r, hostId: firstId }]
  if (r.face === 'END') return [{ ...r, hostId: secondId }]
  const { a0, a1 } = r.rect
  if (r.spread) {
    const by = (a0 + a1) / 2 < cut ? 0 : cut
    const rect = { ...r.rect, a0: tidy(a0 - by), a1: tidy(a1 - by) }
    return [{ ...r, hostId: by === 0 ? firstId : secondId, rect, ...(r.outline ? { outline: r.outline.map((q) => ({ a: tidy(q.a - by), b: q.b })) } : {}) }]
  }
  const parts: Array<{ host: string; lo: number; hi: number; by: number }> = [
    { host: firstId, lo: 0, hi: cut, by: 0 },
    { host: secondId, lo: cut, hi: L, by: cut },
  ].filter((p) => Math.min(a1, p.hi) - Math.max(a0, p.lo) > 0.01)
  // the bigger piece keeps the id
  parts.sort((p, q) => Math.min(a1, q.hi) - Math.max(a0, q.lo) - (Math.min(a1, p.hi) - Math.max(a0, p.lo)))
  return parts.flatMap((p, i) => {
    const id = i === 0 ? r.id : freshId(model, 'surfaceRegion', r.id)
    const rect = { ...r.rect, a0: tidy(Math.max(a0, p.lo) - p.by), a1: tidy(Math.min(a1, p.hi) - p.by) }
    if (!r.outline) return [{ ...r, id, hostId: p.host, rect }]
    const outline = halfPlane(halfPlane(r.outline, p.lo, 1), p.hi, -1).map((q) => ({ a: tidy(q.a - p.by), b: tidy(q.b) }))
    return outline.length < 3 ? [] : [{ ...r, id, hostId: p.host, rect: boxOf(outline), outline }]
  })
}

function halfPlane(poly: readonly { a: number; b: number }[], at: number, side: 1 | -1): { a: number; b: number }[] {
  const out: { a: number; b: number }[] = []
  for (let i = 0; i < poly.length; i++) {
    const p = poly[i]
    const q = poly[(i + 1) % poly.length]
    const dp = (p.a - at) * side
    const dq = (q.a - at) * side
    if (dp >= -1e-9) out.push(p)
    if ((dp > 1e-9 && dq < -1e-9) || (dp < -1e-9 && dq > 1e-9)) out.push({ a: at, b: p.b + ((at - p.a) / (q.a - p.a)) * (q.b - p.b) })
  }
  return out.filter((p, i) => i === 0 || Math.hypot(p.a - out[i - 1].a, p.b - out[i - 1].b) > 1e-6)
}

