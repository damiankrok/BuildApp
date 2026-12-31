/**
 * A wall moved out of or into the house along its normal, and everything that stands on its line with it.
 *
 * What moves is found by geometry: the walls on the same line that touch it (on its storey) or stand over or under it, a
 * second leaf back to back with it. Walls that end on them stretch or shorten; floors, rooms, terraces have the edges on
 * that line moved; what is fixed to the wall from outside goes along. The roof comes after, through `RoofFollow`. The
 * result closes as the house closed before, or the push is refused.
 */
import { nominalExtent, polygonIsSimple, wallPhysicalFootprint, type Assembly, type CanonicalBuildingModel, type LinearSolid, type Opening, type Railing, type SurfaceRegion, type Vec2, type Wall, type WallEnd } from '@buildapp/model'
import type { EditResult, WallShift } from './editor.js'
import { freshId } from './ids.js'
import { alongOf, cleaned, crossOf, dotOf, edgesMoved, lineOfWall, movedBy, near, outOf, pointAt, isRightAngled, rectIn, rectMoved, rectPolygon, regionArea, regionsWhere, tidy, touchesItself, type Line, type Run } from './plan.js'
import type { EditNotice } from './protocol.js'
import { roofFollow } from './roof-follow-of.js'

/** Two wall lines this close are one line. */
export const SAME_LINE_M = 0.06
/** A wall's end this close to another wall stands on it. */
export const TOUCH_M = 0.06
/** The shortest wall an edit leaves. */
export const SHORTEST_WALL_M = 0.3
/** What is left between two parallel walls at least. */
export const CLEAR_BETWEEN_M = 0.03
/** Shorter than this a return wall is none: the two walls beside it are in one line again. */
const NO_RETURN_M = 0.005

export const CORNER_TAG = 'corner:'
export const ENVELOPE_TAG = 'body-envelope'

export const refusal = (code: string, target?: string, limit?: number): EditResult => ({ ok: false, refusal: { code, ...(target !== undefined ? { target } : {}), ...(limit !== undefined ? { limit } : {}) } })

export const lengthOf = (w: Pick<Wall, 'start' | 'end'>): number => Math.hypot(w.end.x - w.start.x, w.end.z - w.start.z)
export const endOf = (w: Wall, e: WallEnd): Vec2 => (e === 'START' ? w.start : w.end)
export const parallel = (a: Line, b: Line): boolean => Math.abs(crossOf(a.u, b.u)) < 1e-6
export const square = (a: Line, b: Line): boolean => Math.abs(dotOf(a.u, b.u)) < 1e-6

const ENDS: readonly WallEnd[] = ['START', 'END']

/** Walls that are part of a dormer: they stand on the roof and go with it. */
export function dormerWalls(model: CanonicalBuildingModel): Set<string> {
  return new Set(model.assemblies.flatMap((a) => (a.kind === 'DORMER' ? a.wallIds : [])))
}

const cornersOf = (w: Wall): string[] => (w.tags ?? []).filter((t) => t.startsWith(CORNER_TAG))
export const splitFrom = (a: Wall, b: Wall): boolean => cornersOf(a).some((t) => cornersOf(b).includes(t))

/** The wall standing where [p] is (within [tol]), on the level, not one of [but]. */
export function wallAt(model: CanonicalBuildingModel, levelId: string, p: Vec2, but: readonly string[], fits: (w: Wall, l: Line) => boolean = () => true, tol = TOUCH_M): Wall | undefined {
  let best: Wall | undefined
  let bestOut = Infinity
  for (const w of model.walls) {
    if (w.levelId !== levelId || but.includes(w.id)) continue
    const l = lineOfWall(w)
    const s = outOf(l, p)
    const t = alongOf(l, p)
    const L = lengthOf(w)
    const out = Math.max(s, -w.thickness - s, -t, t - L)
    if (out > tol || !fits(w, l)) continue
    if (out < bestOut) {
      best = w
      bestOut = Math.max(out, 0)
    }
  }
  return best
}

export const jointAt = (model: CanonicalBuildingModel, wallId: string, end: WallEnd) =>
  model.wallJunctions.find((j) => (j.kind === 'CORNER' ? (j.a.wallId === wallId && j.a.end === end) || (j.b.wallId === wallId && j.b.end === end) : j.wall.wallId === wallId && j.wall.end === end))

/** The wall that meets this end square: the one its corner names, or the one it stands on. */
export function neighbourAt(model: CanonicalBuildingModel, w: Wall, end: WallEnd): Wall | undefined {
  const j = jointAt(model, w.id, end)
  if (j) {
    const id = j.kind === 'CORNER' ? (j.a.wallId === w.id ? j.b.wallId : j.a.wallId) : j.againstWallId
    return model.walls.find((x) => x.id === id)
  }
  const own = lineOfWall(w)
  const under = wallAt(model, w.levelId, endOf(w, end), [w.id], (_, l) => square(own, l))
  return under ?? model.walls.find((x) => standsAtEnd(w, end, x))
}

/** Whether [x] ends on this wall right at its end: a corner the plan states without a joint. */
function standsAtEnd(w: Wall, end: WallEnd, x: Wall): boolean {
  if (x.id === w.id || x.levelId !== w.levelId || x.kind !== w.kind) return false
  const own = lineOfWall(w)
  const l = lineOfWall(x)
  if (!square(own, l)) return false
  const at = end === 'END' ? lengthOf(w) : 0
  return ENDS.some((e) => {
    const p = endOf(x, e)
    const s = outOf(own, p)
    const t = alongOf(own, p)
    const depth = [t, t - x.thickness * dotOf(l.n, own.u)]
    return s < TOUCH_M && s > -w.thickness - TOUCH_M && depth.some((d) => Math.abs(d - at) < TOUCH_M)
  })
}

/** The wall this one was split from, in one line with it at this end. */
export function twinAt(model: CanonicalBuildingModel, w: Wall, end: WallEnd): Wall | undefined {
  const own = lineOfWall(w)
  const p = endOf(w, end)
  return model.walls.find((x) => {
    if (x.id === w.id || x.levelId !== w.levelId || !splitFrom(x, w)) return false
    const l = lineOfWall(x)
    return parallel(own, l) && Math.abs(outOf(own, x.start)) < 1e-3 && ENDS.some((e) => Math.hypot(endOf(x, e).x - p.x, endOf(x, e).z - p.z) < 0.01)
  })
}

const isFree = (model: CanonicalBuildingModel, w: Wall, end: WallEnd): boolean => jointAt(model, w.id, end) === undefined && wallAt(model, w.levelId, endOf(w, end), [w.id]) === undefined

/** The walls that move with [w]: on its line and touching, over it, under it, or its second leaf. */
export function movingWalls(model: CanonicalBuildingModel, w: Wall): Wall[] {
  const line = lineOfWall(w)
  const dormers = dormerWalls(model)
  const out: Wall[] = [w]
  const spanOf = (x: Wall): [number, number] => {
    const a = alongOf(line, x.start)
    const b = alongOf(line, x.end)
    return a < b ? [a, b] : [b, a]
  }
  for (let i = 0; i < out.length; i++) {
    const a = out[i]
    const [a0, a1] = spanOf(a)
    const sa = outOf(line, a.start)
    for (const b of model.walls) {
      if (out.includes(b) || b.kind !== w.kind || dormers.has(b.id)) continue
      const l = lineOfWall(b)
      if (!parallel(line, l) || Math.abs(outOf(line, b.start) - sa) > SAME_LINE_M) continue
      const [b0, b1] = spanOf(b)
      const shared = Math.min(a1, b1) - Math.max(a0, b0)
      if (b.levelId === a.levelId) {
        if (shared < -TOUCH_M || splitFrom(a, b)) continue
        // two partitions face to face are two partitions
        if (w.kind === 'INTERIOR' && dotOf(line.u, l.u) < 0) continue
      } else if (w.kind === 'INTERIOR' || shared < SHORTEST_WALL_M || dotOf(line.u, l.u) < 0) continue
      out.push(b)
    }
  }
  return out
}

/** Numbers along a wall (openings, regions, a stated top) after its start moved by [by] along it and its length became [length]. */
export function restated(model: CanonicalBuildingModel, before: Wall, after: Wall): CanonicalBuildingModel {
  const l = lineOfWall(before)
  const by = alongOf(l, after.start)
  const L0 = lengthOf(before)
  const L1 = lengthOf(after)
  if (Math.abs(by) < 1e-9 && Math.abs(L1 - L0) < 1e-9) return model
  const shift = (o: Opening): Opening => {
    if (o.wallId === before.id) return { ...o, offset: tidy(o.offset - by) }
    if (!o.leaves?.some((x) => x.wallId === before.id)) return o
    return { ...o, leaves: o.leaves.map((x) => (x.wallId === before.id ? { ...x, offset: tidy(x.offset - by) } : x)) }
  }
  // a finish that ran to the wall's end runs to its end still; one over most of the wall keeps its margins there
  const from = (margin: number) => (v: number): number => (v < margin ? Math.max(0, Math.min(v, L1)) : v > L0 - margin ? Math.max(0, L1 - (L0 - v)) : Math.min(L1, Math.max(0, v - by)))
  const regions: SurfaceRegion[] = []
  for (const r of model.surfaceRegions) {
    if (r.hostId !== before.id || r.face === 'START' || r.face === 'END') {
      regions.push(r)
      continue
    }
    // a zone of the whole plane stays where it is on it, past the wall's ends or not
    if (r.spread) {
      const rect = { ...r.rect, a0: tidy(r.rect.a0 - by), a1: tidy(r.rect.a1 - by) }
      regions.push({ ...r, rect, ...(r.outline ? { outline: r.outline.map((q) => ({ a: tidy(q.a - by), b: q.b })) } : {}) })
      continue
    }
    const a = from(r.rect.a1 - r.rect.a0 > L0 / 2 ? 0.8 : 0.02)
    const rect = { ...r.rect, a0: tidy(a(r.rect.a0)), a1: tidy(a(r.rect.a1)) }
    if (rect.a1 - rect.a0 < 0.02) continue
    if (!r.outline) {
      regions.push({ ...r, rect })
      continue
    }
    const outline = cleaned(r.outline.map((q) => ({ x: tidy(a(q.a)), z: q.b }))).map((q) => ({ a: q.x, b: q.z }))
    if (outline.length < 3) continue
    regions.push({ ...r, rect: boxOf(outline), outline })
  }
  return { ...model, openings: model.openings.map(shift), surfaceRegions: regions }
}

export const boxOf = (o: readonly { a: number; b: number }[]): { a0: number; a1: number; b0: number; b1: number } => ({
  a0: Math.min(...o.map((q) => q.a)),
  a1: Math.max(...o.map((q) => q.a)),
  b0: Math.min(...o.map((q) => q.b)),
  b1: Math.max(...o.map((q) => q.b)),
})

const withWall = (model: CanonicalBuildingModel, before: Wall, after: Wall): CanonicalBuildingModel => {
  const m = restated(model, before, after)
  const L = lengthOf(after)
  const by = alongOf(lineOfWall(before), after.start)
  const next = after.topProfile?.kind === 'POLYLINE' && Math.abs(by) > 1e-9 ? { ...after, topProfile: { ...after.topProfile, points: after.topProfile.points.map((q) => ({ ...q, u: tidy(Math.max(0, Math.min(L, q.u - by))) })) } } : after
  return { ...m, walls: m.walls.map((x) => (x.id === before.id ? next : x)) }
}
export { withWall }

type RunEnd = { at: number; twin?: Wall; of?: Wall }

/**
 * [wallId] pushed out of the house by [d] metres (in: negative). `roofs: false` leaves the roofs where they are, for a
 * caller that brings them along itself.
 */
export function pushWall(model: CanonicalBuildingModel, wallId: string, d: number, options: { roofs?: boolean } = {}): EditResult {
  const wall = model.walls.find((w) => w.id === wallId)
  if (!wall) return refusal('UNKNOWN_TARGET', wallId)
  if (Math.abs(d) < 1e-9) return { ok: true, model }
  const line = lineOfWall(wall)
  const moving = movingWalls(model, wall)

  // a return wall that would shrink to nothing: first in line with the wall beside it, then on
  const flush = nextFlush(model, moving, line, d)
  if (flush !== null) {
    const first = pushOnce(model, wall, line, moving, flush, options)
    if (!first.ok || Math.abs(d - flush) < 1e-6) return first
    const rest = pushWall(first.model, wallId, d - flush, options)
    return rest.ok ? { ...rest, notices: merged([...(first.notices ?? []), ...(rest.notices ?? [])]) } : rest
  }
  return pushOnce(model, wall, line, moving, d, options)
}

const merged = (n: readonly EditNotice[]): EditNotice[] => n.filter((x, i) => n.findIndex((y) => y.code === x.code) === i)

/** How far to the first return wall that disappears on the way, or null. */
function nextFlush(model: CanonicalBuildingModel, moving: readonly Wall[], line: Line, d: number): number | null {
  let best: number | null = null
  for (const m of moving) {
    for (const e of ENDS) {
      const back = returnAt(model, m, e)
      if (!back) continue
      const s = outOf(line, back.beyond.start) - outOf(line, m.start)
      if (Math.sign(s) !== Math.sign(d) || Math.abs(s) > Math.abs(d) + NO_RETURN_M) continue
      if (best === null || Math.abs(s) < Math.abs(best)) best = s
    }
  }
  return best
}

/** The short wall between this end and a wall parallel to it, when the outside of the three is one face with a jog. */
function returnAt(model: CanonicalBuildingModel, m: Wall, e: WallEnd): { back: Wall; beyond: Wall; ends: { back: WallEnd; beyond: WallEnd } } | null {
  const j = jointAt(model, m.id, e)
  if (!j || j.kind !== 'CORNER') return null
  const ref = j.a.wallId === m.id ? j.b : j.a
  const back = model.walls.find((w) => w.id === ref.wallId)
  if (!back) return null
  const far: WallEnd = ref.end === 'START' ? 'END' : 'START'
  const k = jointAt(model, back.id, far)
  if (!k || k.kind !== 'CORNER') return null
  const next = k.a.wallId === back.id ? k.b : k.a
  const beyond = model.walls.find((w) => w.id === next.wallId)
  if (!beyond || next.end !== (e === 'END' ? 'START' : 'END')) return null
  return dotOf(lineOfWall(m).u, lineOfWall(beyond).u) > 0.999 ? { back, beyond, ends: { back: far, beyond: next.end } } : null
}

function pushOnce(model: CanonicalBuildingModel, wall: Wall, line: Line, moving: readonly Wall[], d: number, options: { roofs?: boolean }): EditResult {
  const by: Vec2 = { x: line.n.x * d, z: line.n.z * d }
  const ids = new Set(moving.map((w) => w.id))
  const levels = new Set(moving.map((w) => w.levelId))
  const notices: EditNotice[] = []
  let m = model

  // where the moving line ends, and what stands there
  const spans = moving.map((w) => {
    const a = alongOf(line, w.start)
    const b = alongOf(line, w.end)
    return { w, t0: Math.min(a, b), t1: Math.max(a, b), forward: b > a }
  })
  const T = Math.max(...moving.map((w) => w.thickness))
  const ends: RunEnd[][] = []
  const runs: Run[] = []
  for (const s of [...spans].sort((a, b) => a.t0 - b.t0)) {
    const last = runs[runs.length - 1]
    if (last && s.t0 <= last.t1 + TOUCH_M) last.t1 = Math.max(last.t1, s.t1)
    else runs.push({ t0: s.t0, t1: s.t1, cut0: 0, cut1: 0 })
  }
  for (const r of runs) {
    const twinOf = (at: number): RunEnd => {
      for (const s of spans) {
        const e: WallEnd | null = near(s.t0, at, 0.01) ? (s.forward ? 'START' : 'END') : near(s.t1, at, 0.01) ? (s.forward ? 'END' : 'START') : null
        if (!e) continue
        const twin = twinAt(model, s.w, e)
        if (twin) return { at, twin, of: s.w }
      }
      return { at }
    }
    const a = twinOf(r.t0)
    const b = twinOf(r.t1)
    ends.push([a, b])
    // inside, a return wall's own thickness stands on the side the wall was pushed to
    r.cut0 = a.twin ? (d > 0 ? r.t0 + T : r.t0 - T) : r.t0 - T - 0.1
    r.cut1 = b.twin ? (d > 0 ? r.t1 - T : r.t1 + T) : r.t1 + T + 0.1
  }
  const over = (t0: number, t1: number, least = 0.02): boolean => runs.some((r) => Math.min(t1, r.t1) - Math.max(t0, r.t0) > least)

  // nothing may be jumped over: parallel walls, a stair, a stack
  const dormers = dormerWalls(model)
  for (const w of model.walls) {
    if (ids.has(w.id) || !levels.has(w.levelId) || dormers.has(w.id)) continue
    const l = lineOfWall(w)
    if (!parallel(line, l)) continue
    const a = alongOf(line, w.start)
    const b = alongOf(line, w.end)
    if (!over(Math.min(a, b), Math.max(a, b), 0.1)) continue
    const s = outOf(line, w.start)
    const depth = dotOf(l.n, line.n) > 0 ? [s - w.thickness, s] : [s, s + w.thickness]
    for (const o of spans) {
      if (o.w.levelId !== w.levelId || Math.min(o.t1, Math.max(a, b)) - Math.max(o.t0, Math.min(a, b)) < 0.1) continue
      const so = outOf(line, o.w.start)
      const own = dotOf(lineOfWall(o.w).n, line.n) > 0 ? [so - o.w.thickness, so] : [so, so + o.w.thickness]
      const ahead = d > 0 ? depth[0] - own[1] : own[0] - depth[1]
      if (ahead < -0.02) continue
      if (ahead - Math.abs(d) < Math.min(CLEAR_BETWEEN_M, ahead) - 1e-6) return refusal('NO_ROOM', w.id)
    }
  }
  const depthOf = (w: Wall): [number, number] => {
    const so = outOf(line, w.start)
    return dotOf(lineOfWall(w).n, line.n) > 0 ? [so - w.thickness, so] : [so, so + w.thickness]
  }
  if (wall.kind === 'EXTERIOR' && d < 0) {
    const overtaken = (r: { t0: number; t1: number; s0: number; s1: number }, levelId?: string): boolean =>
      spans.some((o) => {
        if ((levelId !== undefined && o.w.levelId !== levelId) || Math.min(r.t1, o.t1) - Math.max(r.t0, o.t0) < 0.02) return false
        const face = depthOf(o.w)[0]
        return r.s1 < face + 0.02 && r.s1 > face + d + 0.005
      })
    const chimney = model.chimneys.find((x) => overtaken(rectIn(line, x.footprint)))
    if (chimney) return refusal('NO_ROOM', chimney.id)
    const stair = model.stairs.find((x) => overtaken(rectIn(line, x.footprint), x.levelId))
    if (stair) return refusal('NO_ROOM', stair.id)
  }
  /** Whether this end of a wall square to the line stands on a moving wall: up to a crack short of it, or inside it, never through it. */
  const standsOn = (w: Wall, e: WallEnd): boolean => {
    // a corner with a wall that stays keeps the end where it is
    if (jointAt(model, w.id, e)) return false
    const p = endOf(w, e)
    const t = alongOf(line, p)
    const s = outOf(line, p)
    // a line of walls that runs on past here is passed by, not ended — unless its two parts meet right at the moving face
    const own = lineOfWall(w)
    if (Math.abs(s) > 0.08 && model.walls.some((x) => x.id !== w.id && x.levelId === w.levelId && !ids.has(x.id) && parallel(own, lineOfWall(x)) && Math.abs(outOf(own, x.start)) < SAME_LINE_M && ENDS.some((f) => Math.abs(alongOf(own, endOf(x, f)) - alongOf(own, p)) < TOUCH_M))) return false
    const body = Math.sign(outOf(line, endOf(w, e === 'START' ? 'END' : 'START')) - s)
    const level = spans.filter((o) => o.w.levelId === w.levelId)
    if (
      level.some((o) => {
        const [lo, hi] = depthOf(o.w)
        return t > o.t0 - 0.03 && t < o.t1 + 0.03 && s > lo - (body < 0 ? 0.08 : 0.03) && s < hi + (body > 0 ? 0.08 : 0.03)
      })
    )
      return true
    // the moving wall may stand between two walls square to it, their ends level with its outside
    const depth = [t, t - w.thickness * dotOf(own.n, line.u)].sort((x, y) => x - y)
    return level.some((o) => {
      const [lo, hi] = depthOf(o.w)
      return s > lo - 0.03 && s < hi + 0.06 && [o.t0, o.t1].some((x) => x > depth[0] - 0.03 && x < depth[1] + 0.03)
    })
  }
  const joined = (w: Wall, e: WallEnd): boolean => {
    const j = jointAt(model, w.id, e)
    if (!j) return false
    if (j.kind === 'CORNER') return ids.has(j.a.wallId) || ids.has(j.b.wallId)
    return ids.has(j.againstWallId)
  }

  // the walls: the moving ones whole, the ones that end on them by that end
  const stretched: string[] = []
  for (const w of model.walls) {
    if (!levels.has(w.levelId) || dormers.has(w.id)) continue
    if (ids.has(w.id)) {
      m = withWall(m, w, { ...w, start: movedBy(w.start, by), end: movedBy(w.end, by) })
      continue
    }
    const l = lineOfWall(w)
    if (parallel(line, l)) continue
    const takes = ENDS.filter((e) => joined(w, e) || standsOn(w, e))
    if (takes.length === 0) continue
    if (!square(line, l)) return refusal('UNSUPPORTED_SHAPE', w.id)
    const outside = takes.length === 1 && outOf(line, endOf(w, takes[0] === 'START' ? 'END' : 'START')) > 0.05
    const whole = takes.length === 2 || (wall.kind === 'EXTERIOR' && outside && isFree(model, w, takes[0] === 'START' ? 'END' : 'START'))
    const next: Wall = { ...w, start: whole || takes[0] === 'START' ? movedBy(w.start, by) : w.start, end: whole || takes[0] === 'END' ? movedBy(w.end, by) : w.end }
    const L = lengthOf(next)
    const turned = L > 1e-9 && dotOf(lineOfWall(next).u, l.u) < 0
    const back = moving.some((x) => ENDS.some((e) => returnAt(model, x, e)?.back.id === w.id))
    if (back && L < NO_RETURN_M) {
      // in one line again: the return wall is gone
      const own = model.openings.find((o) => o.wallId === w.id)
      if (own) return refusal('NO_ROOM', own.id)
      m = without(m, w.id)
      continue
    }
    if (turned || (!back && L < Math.min(SHORTEST_WALL_M, lengthOf(w)) - 1e-9)) return refusal('TOO_SMALL', w.id)
    m = withWall(m, w, next)
    if (!whole) stretched.push(w.id)
  }

  // where the line was split and its other part stays: a return wall between the two
  for (const pair of ends) {
    for (const end of pair) {
      if (!end.twin || !end.of) continue
      // the split runs through every storey of the line
      for (const s of spans) {
        const e: WallEnd | null = near(s.t0, end.at, 0.01) ? (s.forward ? 'START' : 'END') : near(s.t1, end.at, 0.01) ? (s.forward ? 'END' : 'START') : null
        const twin = e && twinAt(model, s.w, e)
        if (e && twin && !ids.has(twin.id)) m = withReturn(m, s.w.id, e, twin.id)
      }
    }
  }

  const opened = reattached(model, m, levels)
  if (!opened.ok) return opened
  m = opened.model

  // floors and rooms on the line, and what lies on the ground against it
  const s0 = Math.min(...moving.map((w) => outOf(line, w.start) - (dotOf(lineOfWall(w).n, line.n) > 0 ? w.thickness : 0))) - 0.1
  const s1 = 0.1
  const inner = (s: number): boolean => s < -T / 2
  const follow = <T extends { id: string; levelId: string; polygon: Vec2[] }>(list: readonly T[], from: number, to: number): { list: T[]; moved: string[] } => {
    const done: string[] = []
    const out = list.map((o) => {
      if (!levels.has(o.levelId)) return o
      const p = edgesMoved(o.polygon, line, runs, from, to, d, inner)
      if (!p) return o
      done.push(o.id)
      return { ...o, polygon: p }
    })
    return { list: out, moved: done }
  }
  const rooms = follow(m.rooms, s0, s1)
  // a room drawn round something the wall now passes over (a recess, a jog of a door) gives up what the wall took
  const sweptBy = (more: number): Vec2[][] => runs.map((r) => rectPolygon(line, r.t0 - more, r.t1 + more, d > 0 ? -T - 0.05 : -T + d, d > 0 ? d : 0.05))
  const largest = (polys: readonly (readonly Vec2[])[]): Vec2[] | undefined => regionsWhere(polys, ([own, ...taken]) => own && !taken.some(Boolean)).sort((a, b) => regionArea(b) - regionArea(a))[0]?.outer
  m = {
    ...m,
    rooms: rooms.list.map((r) => {
      if (!rooms.moved.includes(r.id)) return r
      const was = model.rooms.find((x) => x.id === r.id) as typeof r
      const [face, to] = d > 0 ? [0, d] : [-T, -T + d]
      const crossed = was.polygon.some((p) => {
        const s = outOf(line, p)
        return over(alongOf(line, p), alongOf(line, p) + 1e-3, 1e-4) && (d > 0 ? s > face + 0.1 && s < to + 0.12 : s < face - 0.1 && s > to - 0.12)
      })
      if (!isRightAngled(was.polygon)) return r
      if (!crossed && polygonIsSimple(r.polygon) && !touchesItself(r.polygon)) return r
      // a corner left standing on another is a room no floor can be laid in: a little more of the way is taken, or less
      for (const more of [0, 0.03, -0.03, 0.08]) {
        const polygon = largest([was.polygon, ...sweptBy(more)])
        if (polygon && !touchesItself(polygon)) return { ...r, polygon }
      }
      return was
    }),
  }
  if (rooms.moved.length > 0) notices.push({ code: 'ROOMS_CHANGED', count: rooms.moved.length })
  if (wall.kind === 'EXTERIOR') {
    const slabs = follow(m.slabs, s0, s1)
    m = { ...m, slabs: slabs.list }
    if (slabs.moved.length > 0) notices.push({ code: 'SLAB_FOLLOWED', count: slabs.moved.length })
    const beside = besideMoved(m, line, runs, over, d, by, T)
    if (!beside.ok) return beside
    m = beside.model
  }
  const partitions = stretched.filter((id) => model.walls.find((w) => w.id === id)?.kind === 'INTERIOR').length
  if (partitions > 0) notices.push({ code: 'PARTITIONS_FOLLOWED', count: partitions })

  if (wall.kind === 'EXTERIOR' && options.roofs !== false) {
    const shifts: WallShift[] = moving.map((w) => {
      const n = lineOfWall(w).n
      return { wallId: w.id, normal: { x: tidy(n.x), z: tidy(n.z) }, distance: tidy(d * dotOf(n, line.n)) }
    })
    const r = roofFollow(model, m, shifts)
    if (!r.ok) return r
    return { ok: true, model: r.model, notices: merged([...notices, ...(r.notices ?? [])]) }
  }
  return { ok: true, model: m, notices }
}

/** A wall gone with the joints and finishes that were its own; the ring it stood in is a line of walls from now on. */
export function without(model: CanonicalBuildingModel, wallId: string): CanonicalBuildingModel {
  const joints = new Set(model.wallJunctions.filter((j) => (j.kind === 'CORNER' ? [j.a.wallId, j.b.wallId] : [j.wall.wallId, j.againstWallId]).includes(wallId)).map((j) => j.id))
  const m = ringsOpened(model, wallId)
  const hosts = (ids: string[] | undefined): string[] | undefined => ids?.filter((x) => x !== wallId)
  return {
    ...m,
    walls: m.walls.filter((w) => w.id !== wallId),
    wallJunctions: m.wallJunctions.filter((j) => !joints.has(j.id)),
    surfaceRegions: m.surfaceRegions.filter((r) => r.hostId !== wallId),
    relationships: m.relationships.filter((r) => r.from !== wallId && r.to !== wallId),
    linearSolids: m.linearSolids.map((s) => (s.hostId === wallId ? { ...s, hostId: undefined } : s)),
    wallPanels: m.wallPanels.map((s) => (s.hostId === wallId ? { ...s, hostId: undefined } : s)),
    terraces: m.terraces.map((t) => (t.hostWallIds?.includes(wallId) ? { ...t, hostWallIds: hosts(t.hostWallIds) } : t)),
    platforms: m.platforms.map((t) => (t.hostWallIds?.includes(wallId) ? { ...t, hostWallIds: hosts(t.hostWallIds) } : t)),
    constraints: m.constraints.map((c) => (c.targetIds.includes(wallId) ? { ...c, targetIds: c.targetIds.filter((x) => x !== wallId) } : c)).filter((c) => c.targetIds.length > 0),
    assemblies: m.assemblies.map((a) => unnamed(a, wallId)),
  }
}

function unnamed(a: Assembly, id: string): Assembly {
  const names = (v: unknown): boolean => Array.isArray(v) && v.includes(id)
  if (!Object.values(a).some(names)) return a
  return Object.fromEntries(Object.entries(a).map(([k, v]) => [k, names(v) ? (v as string[]).filter((x) => x !== id) : v])) as unknown as Assembly
}

/** A ring says every one of its corners turns; once one does not, its walls are the envelope by their tag. */
export function ringsOpened(model: CanonicalBuildingModel, wallId: string): CanonicalBuildingModel {
  const rings = model.wallRings.filter((r) => r.wallIds.includes(wallId))
  if (rings.length === 0) return model
  const walls = new Set(rings.flatMap((r) => r.wallIds))
  const ids = new Set(rings.map((r) => r.id))
  const spare = (list: string[]): string[] => list.filter((x) => !ids.has(x))
  return {
    ...model,
    wallRings: model.wallRings.filter((r) => !ids.has(r.id)),
    walls: model.walls.map((w) => (walls.has(w.id) && !w.tags?.includes(ENVELOPE_TAG) ? { ...w, tags: [...(w.tags ?? []), ENVELOPE_TAG] } : w)),
    assemblies: model.assemblies.map((a) => (a.hostIds.some((x) => ids.has(x)) ? { ...a, hostIds: spare(a.hostIds) } : a)),
    relationships: model.relationships.filter((r) => !ids.has(r.from) && !ids.has(r.to)),
    constraints: model.constraints.map((c) => ({ ...c, targetIds: spare(c.targetIds) })).filter((c) => c.targetIds.length > 0),
  }
}

/** The return wall between a pushed wall's end and the part of its line that stayed. */
function withReturn(model: CanonicalBuildingModel, movedId: string, end: WallEnd, twinId: string): CanonicalBuildingModel {
  const a = model.walls.find((w) => w.id === movedId) as Wall
  const b = model.walls.find((w) => w.id === twinId) as Wall
  // outward normals follow from the direction of travel round the house: from the end of one to the start of the next
  const [from, to] = end === 'END' ? [a, b] : [b, a]
  const out = outOf(lineOfWall(b), a.start) > 0
  const id = freshId(model, 'wall', 'return')
  const wall: Wall = {
    id,
    levelId: a.levelId,
    start: from.end,
    end: to.start,
    thickness: a.thickness,
    height: Math.max(a.height, b.height),
    baseOffset: a.baseOffset,
    kind: a.kind,
    ...(a.topProfile && a.topProfile.kind !== 'POLYLINE' ? { topProfile: a.topProfile } : {}),
    ...(a.materialId ? { materialId: a.materialId } : {}),
    tags: a.kind === 'EXTERIOR' ? [ENVELOPE_TAG] : [],
  }
  if (wall.tags?.length === 0) delete wall.tags
  // the return shows what the wall that stands out shows at that corner
  const front = out ? a : b
  const at = out === (end === 'END') ? lengthOf(front) - 0.05 : 0.05
  const seen = model.surfaceRegions.filter((r) => r.hostId === front.id && r.face === 'OUTER' && !r.spread && r.rect.a0 < at && r.rect.a1 > at && r.rect.b1 - r.rect.b0 > front.height * 0.6)
  if (seen.length > 0) wall.materialId = seen[seen.length - 1].materialId
  const corner = (x: string, xe: WallEnd, y: string, ye: WallEnd, label: string) => ({ id: freshId(model, 'wallJunction', `${id}-${label}`), kind: 'CORNER' as const, a: { wallId: x, end: xe }, b: { wallId: y, end: ye }, owner: id, tolerance: 0.001 })
  return { ...model, walls: [...model.walls, wall], wallJunctions: [...model.wallJunctions, corner(from.id, 'END', id, 'START', 'a'), corner(id, 'END', to.id, 'START', 'b')] }
}

/** Every wall end that stood on a wall stands on one still; one left a crack short is brought up to it. */
function reattached(before: CanonicalBuildingModel, after: CanonicalBuildingModel, levels: ReadonlySet<string>): EditResult {
  let m = after
  const dormers = dormerWalls(before)
  for (const w of before.walls) {
    if (!levels.has(w.levelId) || dormers.has(w.id)) continue
    const l = lineOfWall(w)
    // a partition may end in the open: rooms run into one another there
    const lost = (): EditResult | null => (w.kind === 'INTERIOR' ? null : refusal('WALLS_WOULD_CROSS', w.id))
    const crossing = (_: Wall, x: Line): boolean => !parallel(l, x)
    for (const e of ENDS) {
      const now = m.walls.find((x) => x.id === w.id)
      if (!now) break
      if (jointAt(m, w.id, e)) continue
      const p = endOf(now, e)
      const was = endOf(w, e)
      const had = wallAt(before, w.levelId, was, [w.id], crossing)
      if (!had) continue
      const tight = wallAt(before, w.levelId, was, [w.id], crossing, 0.002)
      if (wallAt(m, w.levelId, p, [w.id], crossing, tight ? 0.002 : TOUCH_M)) continue
      // or on the next wall of its own line
      if (wallAt(m, w.levelId, p, [w.id], (_, x) => parallel(l, x) && Math.abs(outOf(l, x.o)) < SAME_LINE_M)) continue
      const near1 = tight ? wallAt(m, w.levelId, p, [w.id], crossing, 0.12) : undefined
      if (!near1) {
        const bad = lost()
        if (bad) return bad
        continue
      }
      const x = lineOfWall(near1)
      if (!square(l, x)) return refusal('UNSUPPORTED_SHAPE', w.id)
      const s = outOf(x, p)
      const gap = s > 0 ? s : s < -near1.thickness ? s + near1.thickness : 0
      const q = movedBy(p, x.n, -gap)
      const next = { ...now, [e === 'START' ? 'start' : 'end']: q }
      if (!wallAt({ ...m, walls: m.walls.map((k) => (k.id === w.id ? next : k)) }, w.levelId, q, [w.id], crossing, 0.002)) {
        const bad = lost()
        if (bad) return bad
        continue
      }
      m = withWall(m, now, next)
    }
  }
  return { ok: true, model: m }
}

/** What stands outside against the line: balconies with their railings, terraces, pergolas, platforms and steps, stacks. */
function besideMoved(model: CanonicalBuildingModel, line: Line, runs: readonly Run[], over: (t0: number, t1: number, least?: number) => boolean, d: number, by: Vec2, /** The wall's thickness. */ T: number): EditResult {
  let m = model
  const touching = (r: { t0: number; t1: number; s0: number; s1: number }): boolean => over(r.t0, r.t1, 0.05) && r.s0 > -0.1 && r.s0 < 0.1
  const partly = (r: { t0: number; t1: number }, share = 0.5): boolean => runs.reduce((a, x) => a + Math.max(0, Math.min(r.t1, x.t1) - Math.max(r.t0, x.t0)), 0) < (r.t1 - r.t0) * share
  const carried = new Set<string>()

  const balconies = m.balconies.map((b) => {
    const r = rectIn(line, b.footprint)
    if (!touching(r) || partly(r)) return b
    carried.add(b.id)
    return { ...b, footprint: rectMoved(b.footprint, by), ...(b.outline ? { outline: b.outline.map((q) => movedBy(q, by)) } : {}) }
  })
  m = { ...m, balconies }

  const boxIn = (p: readonly Vec2[]): { t0: number; t1: number; s0: number; s1: number } => {
    const t = p.map((q) => alongOf(line, q))
    const s = p.map((q) => outOf(line, q))
    return { t0: Math.min(...t), t1: Math.max(...t), s0: Math.min(...s), s1: Math.max(...s) }
  }
  // in front of this wall alone it goes along whole; one that runs on past the wall, lies behind its line and ends on it, or
  // stands against another wall too gives only its edge there
  const whole = (levelId: string, p: readonly Vec2[]): boolean => {
    const r = boxIn(p)
    if (r.s0 <= -0.1 || partly(r, 0.9)) return false
    return !model.walls.some((w) => {
      if (w.levelId !== levelId) return false
      const x = boxIn(wallPhysicalFootprint(w, nominalExtent(w)))
      const across = Math.min(x.s1, r.s1) - Math.max(x.s0, r.s0)
      const along = Math.min(x.t1, r.t1) - Math.max(x.t0, r.t0)
      return (across > 0.3 && along > -0.1) || (along > 0.3 && across > -0.1 && x.s1 > r.s1)
    })
  }
  const ground = <T extends { id: string; levelId: string; polygon: Vec2[] }>(list: readonly T[]): T[] =>
    list.map((t) => {
      const p = edgesMoved(t.polygon, line, runs, -0.1, 0.1, d, () => false)
      if (!p) return t
      carried.add(t.id)
      return { ...t, polygon: whole(t.levelId, t.polygon) ? t.polygon.map((q) => movedBy(q, by)) : p }
    })
  m = { ...m, terraces: ground(m.terraces) }
  const platforms = m.platforms.map((t) => {
    const r = boxIn(t.polygon)
    if (!touching(r)) return t
    carried.add(t.id)
    return { ...t, polygon: t.polygon.map((q) => movedBy(q, by)), ...(t.slope ? { slope: { ...t.slope, origin: movedBy(t.slope.origin, by) } } : {}) }
  })
  m = { ...m, platforms }
  m = {
    ...m,
    stepRuns: m.stepRuns.map((s) => {
      const p = [s.start, movedBy(s.start, s.direction, s.steps * s.going)]
      const r = boxIn(p)
      const onWall = touching(r)
      const onPlatform = platforms.some((x) => carried.has(x.id) && m.platforms.includes(x) && Math.abs(boxIn(x.polygon).s1 - d - r.s0) < 0.1 && over(r.t0 - 0.05, r.t1 + 0.05))
      return onWall || onPlatform ? { ...s, start: movedBy(s.start, by) } : s
    }),
  }

  const railings: Railing[] = m.railings.map((r) => {
    if (r.hostId === undefined || !carried.has(r.hostId)) return r
    const host = model.terraces.find((t) => t.id === r.hostId)
    if (!host || whole(host.levelId, host.polygon)) return { ...r, start: movedBy(r.start, by), end: movedBy(r.end, by), ...(r.path ? { path: r.path.map((q) => movedBy(q, by)) } : {}) }
    const on = (q: Vec2): Vec2 => (Math.abs(outOf(line, q)) < 0.15 && over(alongOf(line, q) - 0.05, alongOf(line, q) + 0.05) ? movedBy(q, by) : q)
    return { ...r, start: on(r.start), end: on(r.end), ...(r.path ? { path: r.path.map(on) } : {}) }
  })
  m = { ...m, railings }

  // members: one that stands on the wall goes with it, and the whole pergola it is part of
  const roofs = new Set([...m.roofs.map((r) => r.id), ...m.roofPlanes.map((r) => r.id), ...m.roofEdges.map((r) => r.id)])
  const groupOf = new Map<string, string>()
  for (const a of m.assemblies) {
    if (a.kind === 'PERGOLA') for (const id of [...a.postIds, ...a.primaryBeamIds, ...a.secondaryBeamIds]) groupOf.set(id, a.id)
    if (a.kind === 'CANOPY' || a.kind === 'CARPORT' || a.kind === 'BALCONY' || a.kind === 'TERRACE') for (const id of [...a.supportIds, ...('beamIds' in a ? a.beamIds : [])]) groupOf.set(id, a.id)
  }
  const at = (q: { x: number; z: number }): { t: number; s: number } => ({ t: alongOf(line, q), s: outOf(line, q) })
  const onWall = (q: { x: number; z: number }): boolean => {
    const { t, s } = at(q)
    return s > -0.1 && s < 0.13 && over(t - 0.05, t + 0.05)
  }
  const held = new Set<string>()
  // the metal over a beam goes where the beam goes, and a beam with its long side at the wall goes with the wall
  const beams = new Map(m.linearSolids.filter((s) => s.role === 'BEAM').map((s) => [s.id, s]))
  for (const s of m.linearSolids) if (s.role === 'COPING' && s.hostId !== undefined && beams.has(s.hostId)) groupOf.set(s.id, groupOf.get(s.hostId) ?? s.hostId)
  const against = (s: LinearSolid): boolean => {
    const [a, b] = [at(s.start), at(s.end)]
    return Math.abs(a.s - b.s) < 0.01 && [-1, 1].some((k) => Math.abs(a.s + (k * s.depth) / 2) < 0.02) && over(Math.min(a.t, b.t) + 0.05, Math.max(a.t, b.t) - 0.05)
  }
  // one that ends at the inner face of the wall still does
  const reaches = (s: LinearSolid, q: LinearSolid['start']): boolean => {
    const { t, s: out } = at(q)
    return s.role === 'BEAM' && Math.abs(s.start.y - s.end.y) < 0.01 && Math.abs(out + T) < 0.02 && over(t - 0.05, t + 0.05)
  }
  for (const s of m.linearSolids) {
    if (s.hostId !== undefined && (roofs.has(s.hostId) || (s.role === 'COPING' && beams.has(s.hostId)))) continue
    if (s.role === 'BEAM' && against(s)) held.add(groupOf.get(s.id) ?? s.id)
    const g = groupOf.get(s.id) ?? s.id
    if (onWall(s.start) || onWall(s.end)) held.add(g)
  }
  const lifted = (q: LinearSolid['start']): LinearSolid['start'] => ({ x: tidy(q.x + by.x), y: q.y, z: tidy(q.z + by.z) })
  m = {
    ...m,
    linearSolids: m.linearSolids.map((s) => {
      const g = groupOf.get(s.id) ?? s.id
      if (s.hostId !== undefined && roofs.has(s.hostId)) return s
      if (!held.has(g)) return reaches(s, s.end) ? { ...s, end: lifted(s.end) } : reaches(s, s.start) ? { ...s, start: lifted(s.start) } : s
      const cut = (c: NonNullable<LinearSolid['startCut']>) => ({ ...c, point: lifted(c.point) })
      return { ...s, start: lifted(s.start), end: lifted(s.end), ...(s.startCut ? { startCut: cut(s.startCut) } : {}), ...(s.endCut ? { endCut: cut(s.endCut) } : {}) }
    }),
    // a stack against the outside of the wall
    chimneys: m.chimneys.map((c) => (touching(rectIn(line, c.footprint)) ? { ...c, footprint: rectMoved(c.footprint, by) } : c)),
    // a screen or a parapet of the wall; what stands on a roof goes with the roof
    wallPanels: m.wallPanels.map((p) => {
      if (p.role === 'GABLE_FRAME' || p.role === 'DORMER_CHEEK') return p
      const r = boxIn([p.start, p.end])
      const hosted = p.hostId !== undefined && m.walls.some((w) => w.id === p.hostId) && Math.abs(r.s1 - r.s0) < 0.01 && Math.abs(r.s0) < 0.35 && over(r.t0, r.t1, 0.05)
      return hosted || touching(r) ? { ...p, start: movedBy(p.start, by), end: movedBy(p.end, by) } : p
    }),
  }
  return { ok: true, model: m }
}

/** The end of a wall moved by [by] metres along it (longer: positive), whatever stood there left alone. */
export function endMoved(model: CanonicalBuildingModel, w: Wall, end: WallEnd, by: number): CanonicalBuildingModel {
  const l = lineOfWall(w)
  const p = end === 'END' ? pointAt(l, lengthOf(w) + by, 0) : pointAt(l, -by, 0)
  const q = { x: tidy(p.x), z: tidy(p.z) }
  return withWall(model, w, { ...w, [end === 'END' ? 'end' : 'start']: q })
}
