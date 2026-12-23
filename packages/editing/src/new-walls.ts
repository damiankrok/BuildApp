/** Walls the owner draws: a partition between the walls it runs up to, and a wall of its own on the plot or off the house. */
import type { CanonicalBuildingModel, Vec2, Wall } from '@buildapp/model'
import { checked } from './check.js'
import type { Addition, EditResult } from './editor.js'
import { freshId } from './ids.js'
import { alongOf, crossOf, dotOf, lineOfWall, outOf, tidy } from './plan.js'
import type { Edit } from './protocol.js'
import { roomAt, roomsDividedBy } from './rooms.js'
import { hostWall } from './openings.js'
import { dormerWalls, lengthOf, refusal, SHORTEST_WALL_M } from './wall-push.js'

/** An end drawn this close to a wall runs up to it. */
const REACH_M = 0.4
const FURTHEST_M = 30

type Add = Extract<Edit, { type: 'ADD' }>

/** The storey the finger pointed at: the host's, else the highest floor under the point. */
function levelAt(model: CanonicalBuildingModel, host: string | undefined, y: number): string | undefined {
  const own = [...model.slabs, ...model.rooms, ...model.walls, ...model.terraces, ...model.balconies].find((o) => o.id === host)?.levelId
  if (own) return own
  const levels = [...model.levels].sort((a, b) => b.elevation - a.elevation)
  return (levels.find((l) => l.elevation <= y + 0.3) ?? levels[levels.length - 1])?.id
}

/** The house's own two directions: those of its longest outside wall. */
function axesOf(model: CanonicalBuildingModel): [Vec2, Vec2] {
  const longest = model.walls.filter((w) => w.kind === 'EXTERIOR').sort((a, b) => lengthOf(b) - lengthOf(a))[0] ?? model.walls[0]
  if (!longest) return [{ x: 1, z: 0 }, { x: 0, z: 1 }]
  const l = lineOfWall(longest)
  return [l.u, l.n]
}

/** How far from [p] along [dir] the nearest wall face across the way stands (0 inside a wall), within [most]. */
function faceAhead(model: CanonicalBuildingModel, levelId: string, p: Vec2, dir: Vec2, most: number, side: number): number | null {
  let best: number | null = null
  for (const w of model.walls) {
    if (w.levelId !== levelId) continue
    const l = lineOfWall(w)
    if (Math.abs(crossOf(l.n, dir)) > 1e-6) continue
    const t = alongOf(l, p)
    if (t < -side || t > lengthOf(w) + side) continue
    const s = outOf(l, p)
    const k = Math.sign(dotOf(l.n, dir))
    // the face first met on the way
    const face = k > 0 ? -w.thickness : 0
    const far = k > 0 ? 0 : -w.thickness
    const d = (face - s) * k
    if (d < 0 && (far - s) * k > 1e-9) return d
    if (d >= 0 && d <= most && (best === null || d < best)) best = d
  }
  return best
}

const shifted = (p: Vec2, d: Vec2, k: number): Vec2 => ({ x: tidy(p.x + d.x * k), z: tidy(p.z + d.z * k) })
const mode = (values: readonly number[]): number | undefined => {
  const n = new Map<number, number>()
  for (const v of values) n.set(v, (n.get(v) ?? 0) + 1)
  return [...n].sort((a, b) => b[1] - a[1] || b[0] - a[0])[0]?.[0]
}

/** The middle line drawn: right-angled with the house, on 5 cm across, each end up to the wall it nearly reached. */
function drawn(model: CanonicalBuildingModel, levelId: string, edit: Add, thickness: number, wall: Wall | undefined): { a: Vec2; dir: Vec2; length: number } | null {
  const [u, n] = axesOf(model)
  const from: Vec2 = { x: edit.at.x, z: edit.at.z }
  const x2 = edit.values?.x2
  const z2 = edit.values?.z2
  let dir: Vec2
  let length: number
  let to: 'GIVEN' | 'NEXT_WALL' = 'GIVEN'
  if (typeof x2 === 'number' && typeof z2 === 'number') {
    const d = { x: x2 - from.x, z: z2 - from.z }
    const [along, across] = [dotOf(d, u), dotOf(d, n)]
    const main = Math.abs(along) >= Math.abs(across) ? u : n
    const k = dotOf(d, main)
    dir = { x: main.x * Math.sign(k || 1), z: main.z * Math.sign(k || 1) }
    length = Math.abs(k)
  } else {
    // off the wall that was touched; else to the nearer of the walls around
    const away = wall ? lineOfWall(wall).n : undefined
    const inward = wall && (wall.kind === 'EXTERIOR' ? roomSide(model, wall) : outOf(lineOfWall(wall), from) > -wall.thickness / 2 ? 1 : -1)
    dir = away && inward ? { x: away.x * inward, z: away.z * inward } : [u, n].map((q) => ({ q, d: (faceAhead(model, levelId, from, q, FURTHEST_M, 0) ?? 99) + (faceAhead(model, levelId, from, { x: -q.x, z: -q.z }, FURTHEST_M, 0) ?? 99) })).sort((a, b) => a.d - b.d)[0].q
    const given = edit.values?.length
    length = typeof given === 'number' ? given : 0
    to = typeof given === 'number' ? 'GIVEN' : 'NEXT_WALL'
  }
  if (length < 0) return null
  if (wall && to === 'NEXT_WALL') {
    // from the face of the wall that was touched to the one across the room
    const l = lineOfWall(wall)
    const face = shifted(from, l.n, (dotOf(dir, l.n) > 0 ? 0 : -wall.thickness) - outOf(l, from))
    const ahead = faceAhead(model, levelId, shifted(face, dir, 0.03), dir, FURTHEST_M, thickness / 2)
    return ahead === null || ahead + 0.03 < SHORTEST_WALL_M ? null : { a: face, dir, length: tidy(ahead + 0.03) }
  }
  const back = { x: -dir.x, z: -dir.z }
  const side = thickness / 2
  // across the way on 5 cm of the plan, unless the end stands on something
  let a = from
  const behind = faceAhead(model, levelId, a, back, to === 'NEXT_WALL' ? FURTHEST_M : REACH_M, side)
  if (behind !== null) {
    a = shifted(a, back, behind)
    length += behind
  }
  let b = shifted(a, dir, length)
  const ahead = faceAhead(model, levelId, to === 'NEXT_WALL' ? shifted(a, dir, 0.05) : b, dir, to === 'NEXT_WALL' ? FURTHEST_M : REACH_M, side)
  if (to === 'NEXT_WALL') {
    if (ahead === null) return null
    length = ahead + 0.05
  } else if (ahead !== null) length += ahead
  b = shifted(a, dir, length)
  return length >= SHORTEST_WALL_M ? { a, dir, length } : null
}

/** +1 when the wall's outside faces a room, −1 when its inside does. */
function roomSide(model: CanonicalBuildingModel, w: Wall): 1 | -1 {
  const l = lineOfWall(w)
  const mid = { x: (w.start.x + w.end.x) / 2, z: (w.start.z + w.end.z) / 2 }
  const out = roomAt(model, w.levelId, shifted(mid, l.n, 0.3))
  const own = roomAt(model, w.levelId, shifted(mid, l.n, -w.thickness - 0.3))
  return out && !own ? 1 : -1
}

function addPartition(model: CanonicalBuildingModel, edit: Add): EditResult {
  const wall = hostWall(model, edit.host ?? null)
  const levelId = wall?.levelId ?? levelAt(model, edit.host, edit.at.y)
  const level = model.levels.find((l) => l.id === levelId)
  if (!level) return refusal('NOT_EDITABLE', edit.host)
  const like = model.walls.filter((w) => w.kind === 'INTERIOR' && w.levelId === level.id)
  const asked = edit.values?.thickness
  const thickness = typeof asked === 'number' && asked >= 0.05 && asked <= 0.6 ? asked : Math.min(0.15, mode(like.map((w) => Math.round(w.thickness * 100) / 100)) ?? 0.12)
  const line = drawn(model, level.id, edit, thickness, wall)
  if (!line) return refusal('TOO_SMALL', edit.host, SHORTEST_WALL_M)
  const full = like.filter((w) => w.topProfile?.kind !== 'POLYLINE')
  const height = mode(full.map((w) => w.height)) ?? Math.min(2.7, level.height)
  const top = full.find((w) => w.height === height && w.topProfile)?.topProfile
  const n = { x: line.dir.z, z: -line.dir.x }
  const a = shifted(line.a, n, thickness / 2)
  const made: Wall = {
    id: freshId(model, 'wall'),
    levelId: level.id,
    start: a,
    end: shifted(a, line.dir, line.length),
    thickness: tidy(thickness),
    height,
    baseOffset: 0,
    kind: 'INTERIOR',
    ...(top ? { topProfile: top } : {}),
    ...(like[0]?.materialId ? { materialId: like[0].materialId } : {}),
  }
  const m: CanonicalBuildingModel = { ...model, walls: [...model.walls, made] }
  const rooms = roomsDividedBy(m, made)
  return checked(model, { ok: true, model: { ...m, rooms: rooms.rooms }, select: made.id, notices: rooms.changed > 0 ? [{ code: 'ROOMS_CHANGED', count: rooms.changed }] : [] })
}

/** A wall standing by itself: beside the house or off it, as high as a fence unless the owner says otherwise. */
function addWall(model: CanonicalBuildingModel, edit: Add): EditResult {
  const wall = hostWall(model, edit.host ?? null)
  const ground = [...model.levels].sort((a, b) => a.elevation - b.elevation)[0]
  const levelId = wall?.levelId ?? levelAt(model, edit.host, edit.at.y)
  const level = model.levels.find((l) => l.id === levelId) ?? ground
  if (!level) return refusal('NOT_EDITABLE', edit.host)
  const values = edit.values ?? {}
  const num = (k: string, or: number, lo: number, hi: number): number => (typeof values[k] === 'number' ? Math.min(hi, Math.max(lo, values[k] as number)) : or)
  const thickness = num('thickness', 0.25, 0.1, 0.7)
  const height = num('height', 2, 0.3, 8)
  const given = typeof values.x2 === 'number' || typeof values.length === 'number'
  let line = given ? drawn(model, level.id, edit, thickness, undefined) : null
  if (!given && wall) {
    const l = lineOfWall(wall)
    const at = { x: edit.at.x, z: edit.at.z }
    line = { a: shifted(at, l.n, -outOf(l, at)), dir: l.n, length: 2 }
  }
  if (!line && !given) line = drawn(model, level.id, { ...edit, values: { ...values, length: 2 } }, thickness, undefined)
  if (!line) return refusal('TOO_SMALL', edit.host, SHORTEST_WALL_M)
  const n = { x: line.dir.z, z: -line.dir.x }
  const a = shifted(line.a, n, thickness / 2)
  const dormers = dormerWalls(model)
  const like = model.walls.filter((w) => w.kind === 'EXTERIOR' && !dormers.has(w.id)).sort((x, y) => lengthOf(y) * y.height - lengthOf(x) * x.height)[0]
  // on the plot a wall stands as deep as the house's own floor
  const deep = level.id === ground?.id ? Math.max(0, ...[...model.slabs, ...model.terraces].filter((s) => s.levelId === level.id && Math.abs(s.topOffset) < 0.3).map((s) => s.thickness - s.topOffset)) : 0
  const made: Wall = {
    id: freshId(model, 'wall'),
    levelId: level.id,
    start: a,
    end: shifted(a, line.dir, line.length),
    thickness: tidy(thickness),
    height: tidy(height + deep),
    baseOffset: tidy(-deep),
    kind: 'EXTERIOR',
    ...(like?.materialId ? { materialId: like.materialId } : {}),
  }
  return checked(model, { ok: true, model: { ...model, walls: [...model.walls, made] }, select: made.id })
}

/** The wall where the finger pointed, or as near beside it as doors and windows allow. */
function besideOpenings(model: CanonicalBuildingModel, edit: Add, make: (model: CanonicalBuildingModel, edit: Add) => EditResult): EditResult {
  const first = make(model, edit)
  const given = typeof edit.values?.x2 === 'number' && typeof edit.values.z2 === 'number'
  // a line the owner drew steps aside only for a door or a window; one that was only pointed at finds itself a place
  if (first.ok || (given ? first.refusal.code !== 'NO_ROOM' || !model.openings.some((o) => o.id === first.refusal.target) : !['NO_ROOM', 'TOO_SMALL', 'WALLS_WOULD_CROSS'].includes(first.refusal.code))) return first
  const [u, n] = axesOf(model)
  const way = given ? { x: (edit.values!.x2 as number) - edit.at.x, z: (edit.values!.z2 as number) - edit.at.z } : (() => {
    const w = hostWall(model, edit.host ?? null)
    return w ? lineOfWall(w).n : n
  })()
  const across = Math.abs(dotOf(way, u)) > Math.abs(dotOf(way, n)) ? n : u
  for (let k = 0.1; k <= (given ? 0.6 : 2) + 1e-9; k += 0.1) {
    for (const s of [k, -k]) {
      const at = { x: tidy(edit.at.x + across.x * s), y: edit.at.y, z: tidy(edit.at.z + across.z * s) }
      const r = make(model, { ...edit, at, ...(given ? { values: { ...edit.values, x2: tidy((edit.values!.x2 as number) + across.x * s), z2: tidy((edit.values!.z2 as number) + across.z * s) } } : {}) })
      if (r.ok) return { ...r, notices: [{ code: 'SNAPPED' }, ...(r.notices ?? [])] }
    }
  }
  return first
}

export const WALL_ADDITIONS: Addition[] = [
  {
    code: 'PARTITION',
    // a house whose floors nobody drew is pointed at through them: there the bare point has to do
    fits: (model, host) => (host === null ? model.slabs.length + model.rooms.length === 0 : model.rooms.some((r) => r.id === host) || model.slabs.some((s) => s.id === host) || (model.walls.some((w) => w.id === host) && !dormerWalls(model).has(host))),
    add: (model, edit) => besideOpenings(model, edit, addPartition),
  },
  {
    code: 'WALL',
    fits: (model, host) => host === null || [...model.terraces, ...model.platforms, ...model.slabs].some((o) => o.id === host) || (hostWall(model, host)?.kind === 'EXTERIOR' && !dormerWalls(model).has(hostWall(model, host)!.id)),
    add: (model, edit) => besideOpenings(model, edit, addWall),
  },
]
