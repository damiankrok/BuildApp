/** The outlines of rooms when a partition comes, goes or stands elsewhere. */
import { compileRoomFloor } from '@buildapp/geometry'
import { polygonSignedArea, type CanonicalBuildingModel, type Room, type Vec2, type Wall } from '@buildapp/model'
import { freshId } from './ids.js'
import { isRightAngled, lineOfWall, outOf, pointAt, rectPolygon, regionArea, regionsWhere, type Region } from './plan.js'
import { lengthOf } from './wall-push.js'

/** What is left of a room cut in two that is a room; less is the edge of a wall. */
const SMALLEST_ROOM_M2 = 0.4

/** The ground a wall stands on, wider by [side] on each face and longer by [ends] at each end. */
export const wallStrip = (w: Wall, side: number, ends: number): Vec2[] => rectPolygon(lineOfWall(w), -ends, lengthOf(w) + ends, -w.thickness - side, side)

const inPolygon = (p: Vec2, poly: readonly Vec2[]): boolean => {
  let hit = false
  for (let i = 0, j = poly.length - 1; i < poly.length; j = i++) {
    const a = poly[i]
    const b = poly[j]
    if (a.z > p.z !== b.z > p.z && p.x < ((b.x - a.x) * (p.z - a.z)) / (b.z - a.z) + a.x) hit = !hit
  }
  return hit
}
export const roomAt = (model: CanonicalBuildingModel, levelId: string, p: Vec2): Room | undefined => model.rooms.find((r) => r.levelId === levelId && inPolygon(p, r.polygon) && !(r.holes ?? []).some((h) => inPolygon(p, h)))

const shaped = (r: Room, region: Region): Room => {
  const { holes: _, ...rest } = r
  return { ...rest, polygon: region.outer, ...(region.holes.length > 0 ? { holes: region.holes } : {}) }
}

/** The rooms once [w] is gone: those that faced each other over it are one, under the largest one's id and name. */
export function roomsJoinedOver(model: CanonicalBuildingModel, w: Wall): { rooms: Room[]; changed: number } {
  const line = lineOfWall(w)
  const L = lengthOf(w)
  const beside = (s: number): Set<Room> => {
    const out = new Set<Room>()
    for (let t = 0.1; t < L; t += 0.1) {
      const r = roomAt(model, w.levelId, pointAt(line, t, s))
      if (r) out.add(r)
    }
    return out
  }
  const all = [...new Set([...beside(0.12), ...beside(-w.thickness - 0.12)])]
  if (all.length < 2 || !all.every((r) => isRightAngled(r.polygon) && (r.holes ?? []).every(isRightAngled))) return { rooms: model.rooms, changed: 0 }
  const holes = all.flatMap((r) => r.holes ?? [])
  const strip = wallStrip(w, 0.08, 0.02)
  const n = all.length
  const joined = regionsWhere([...all.map((r) => r.polygon), strip, ...holes], (own) => (own.slice(0, n + 1).some(Boolean) ? !own.slice(n + 1).some(Boolean) : false)).sort((a, b) => regionArea(b) - regionArea(a))
  if (joined.length === 0) return { rooms: model.rooms, changed: 0 }
  const largest = all.reduce((a, b) => (Math.abs(polygonSignedArea(a.polygon)) >= Math.abs(polygonSignedArea(b.polygon)) ? a : b))
  const gone = new Set(all.filter((r) => r !== largest).map((r) => r.id))
  return { rooms: model.rooms.filter((r) => !gone.has(r.id)).map((r) => (r === largest ? shaped(r, joined[0]) : r)), changed: all.length }
}

/** The ground of the partitions [w] runs up to, of those they run up to, and so on. */
function metBy(model: CanonicalBuildingModel, w: Wall): Vec2[][] {
  const box = (x: Wall): { minX: number; maxX: number; minZ: number; maxZ: number } => {
    const p = wallStrip(x, 0.05, 0.05)
    return { minX: Math.min(...p.map((q) => q.x)), maxX: Math.max(...p.map((q) => q.x)), minZ: Math.min(...p.map((q) => q.z)), maxZ: Math.max(...p.map((q) => q.z)) }
  }
  let left = model.walls.filter((x) => x.id !== w.id && x.levelId === w.levelId && x.kind === 'INTERIOR' && isRightAngled(wallStrip(x, 0, 0))).map((x) => ({ x, b: box(x) }))
  const out: Wall[] = []
  for (let edge = [box(w)]; edge.length > 0; ) {
    const next = left.filter(({ b }) => edge.some((e) => b.minX < e.maxX && b.maxX > e.minX && b.minZ < e.maxZ && b.maxZ > e.minZ))
    left = left.filter((x) => !next.includes(x))
    out.push(...next.map((x) => x.x))
    edge = next.map((x) => x.b)
  }
  return out.map((x) => wallStrip(x, 0.02, 0.15))
}

/** The rooms once [w] stands: one it runs right across is two, the larger under the old id and name. */
export function roomsDividedBy(model: CanonicalBuildingModel, w: Wall): { rooms: Room[]; changed: number } {
  const strip = wallStrip(w, 0.02, 0.15)
  const chain = metBy(model, w)
  let changed = 0
  let m = model
  for (const r of model.rooms) {
    if (r.levelId !== w.levelId || !isRightAngled(r.polygon) || !(r.holes ?? []).every(isRightAngled)) continue
    const cut = (strips: Vec2[][]): Region[] => regionsWhere([r.polygon, ...strips, ...(r.holes ?? [])], ([own, ...rest]) => own && !rest.some(Boolean))
      .filter((p) => regionArea(p) > SMALLEST_ROOM_M2)
      .sort((a, b) => regionArea(b) - regionArea(a))
    let parts = cut([strip])
    // not right across by itself: with the partitions it meets, round a corner of the room
    if (parts.length < 2 && chain.length > 0) {
      const with_ = cut([strip, ...chain])
      if (with_.length > Math.max(1, cut(chain).length)) parts = with_
    }
    if (parts.length < 2) continue
    changed += parts.length
    const rooms = [...m.rooms.map((x) => (x.id === r.id ? shaped(x, parts[0]) : x))]
    for (const p of parts.slice(1)) {
      const id = freshId({ ...m, rooms }, 'room')
      rooms.push({ id, levelId: r.levelId, polygon: p.outer, ...(p.holes.length > 0 ? { holes: p.holes } : {}) })
    }
    m = { ...m, rooms }
  }
  return { rooms: m.rooms, changed }
}

/** How far round what is gone the floor was drawn short of it: a door's sill, the crack beside a wall. */
const SHORT_M = 0.2
const CRACK_M = 0.06
/** A place that borders a room along less of its outline than this is none of the room's: a strip before the stairs. */
const SHARED = 0.2

type Plan = CanonicalBuildingModel

/** What stood on the floors of [before] and stands there no more: chimneys, partitions, doorways through them. */
function vacated(before: Plan, after: Plan): Array<{ levels: readonly string[]; ground: Vec2[] }> {
  const out: Array<{ levels: readonly string[]; ground: Vec2[] }> = []
  // a millimetre is what restating a number may cost
  const same = (pairs: ReadonlyArray<readonly [number, number]>): boolean => pairs.every(([p, q]) => Math.abs(p - q) < 1e-3)
  const all = before.levels.map((l) => l.id)
  const rect = (r: { minX: number; maxX: number; minZ: number; maxZ: number }): Vec2[] => [{ x: r.minX - CRACK_M, z: r.minZ - CRACK_M }, { x: r.maxX + CRACK_M, z: r.minZ - CRACK_M }, { x: r.maxX + CRACK_M, z: r.maxZ + CRACK_M }, { x: r.minX - CRACK_M, z: r.maxZ + CRACK_M }]
  for (const c of before.chimneys) {
    const now = after.chimneys.find((x) => x.id === c.id)
    if (!now || !same(['minX', 'maxX', 'minZ', 'maxZ'].map((k) => [now.footprint, c.footprint].map((q) => q[k as 'minX']) as [number, number]))) out.push({ levels: all, ground: rect(c.footprint) })
  }
  for (const w of before.walls) {
    if (w.kind !== 'INTERIOR') continue
    const now = after.walls.find((x) => x.id === w.id)
    const doors = before.openings.filter((o) => o.wallId === w.id)
    const sill = (o: (typeof doors)[number]): void => void out.push({ levels: [w.levelId], ground: rectPolygon(lineOfWall(w), o.offset - SHORT_M, o.offset + o.width + SHORT_M, -w.thickness - SHORT_M, SHORT_M) })
    // a wall pushed across takes the edges of its rooms with it
    if (now && Math.max(Math.abs(outOf(lineOfWall(w), now.start)), Math.abs(outOf(lineOfWall(w), now.end))) > 1e-3) continue
    if (!now || lengthOf(now) < lengthOf(w) - CRACK_M) {
      out.push({ levels: [w.levelId], ground: wallStrip(w, CRACK_M, CRACK_M) })
      if (!now) doors.forEach(sill)
    } else for (const o of doors) {
      const kept = after.openings.find((x) => x.id === o.id)
      if (!kept || !same([[kept.offset, o.offset], [kept.width, o.width]])) sill(o)
    }
  }
  return out
}

/**
 * The floors after an edit: where something stood, the room around it goes on over the place, up to the walls and the
 * other rooms. Without it the bare slab would show there in its own colour.
 */
export function floorsClosed(before: Plan, after: Plan): Plan {
  const places = vacated(before, after)
  if (places.length === 0) return after
  let rooms = after.rooms
  for (const levelId of after.levels.map((l) => l.id)) {
    const freed = places.filter((p) => p.levels.includes(levelId) && isRightAngled(p.ground)).map((p) => p.ground)
    const here = rooms.filter((r) => r.levelId === levelId)
    if (freed.length === 0 || here.length === 0 || !here.every((r) => isRightAngled(r.polygon) && (r.holes ?? []).every(isRightAngled))) continue
    const floor = after.slabs.filter((s) => s.levelId === levelId && isRightAngled(s.polygon))
    const taken = [
      ...after.walls.filter((w) => w.levelId === levelId).map((w) => wallStrip(w, 0, 0)).filter(isRightAngled),
      ...after.chimneys.map((c) => [{ x: c.footprint.minX, z: c.footprint.minZ }, { x: c.footprint.maxX, z: c.footprint.minZ }, { x: c.footprint.maxX, z: c.footprint.maxZ }, { x: c.footprint.minX, z: c.footprint.maxZ }]),
      ...floor.flatMap((s) => (s.holes ?? []).filter(isRightAngled)),
    ]
    // a room covers its outline less its own holes
    const covers = here.map((r) => [r.polygon, ...(r.holes ?? [])])
    const [a, b, c] = [freed.length, freed.length + floor.length, freed.length + floor.length + taken.length]
    const bare = regionsWhere([...freed, ...floor.map((s) => s.polygon), ...taken, ...covers.flat()], (own) => {
      if (!own.slice(0, a).some(Boolean) || !own.slice(a, b).some(Boolean) || own.slice(b, c).some(Boolean)) return false
      let i = c
      return !covers.some((r) => {
        const cells = own.slice(i, (i += r.length))
        return cells[0] && !cells.slice(1).some(Boolean)
      })
    })
    for (const patch of bare) {
      // the room it shares the longest edge with goes on over it
      const edge = new Map<string, number>()
      let round = 0
      const now = { ...after, rooms }
      patch.outer.forEach((p, i) => {
        const q = patch.outer[(i + 1) % patch.outer.length]
        const L = Math.hypot(q.x - p.x, q.z - p.z)
        if (L < 1e-6) return
        round += L
        const n = Math.max(1, Math.round(L / 0.05))
        for (let k = 0; k < n; k++) for (const side of [0.004, -0.004]) {
          const t = (k + 0.5) / n
          const r = roomAt(now, levelId, { x: p.x + (q.x - p.x) * t + ((q.z - p.z) / L) * side, z: p.z + (q.z - p.z) * t - ((q.x - p.x) / L) * side })
          if (r) edge.set(r.id, (edge.get(r.id) ?? 0) + L / n)
        }
      })
      const best = [...edge].sort((x, y) => y[1] - x[1])[0]
      const room = best && best[1] >= round * SHARED && rooms.find((r) => r.id === best[0])
      if (!room) continue
      const holes = room.holes ?? []
      const [whole] = regionsWhere([room.polygon, patch.outer, ...holes, ...patch.holes], ([own, more, ...cut]) => (own && !cut.slice(0, holes.length).some(Boolean)) || (more && !cut.slice(holes.length).some(Boolean))).sort((x, y) => regionArea(y) - regionArea(x))
      const next = whole && shaped(room, whole)
      // an outline that meets itself at a corner is no floor to draw
      if (next && compileRoomFloor(next, after.levels.find((l) => l.id === levelId)!)) rooms = rooms.map((r) => (r === room ? next : r))
    }
  }
  return rooms === after.rooms ? after : { ...after, rooms }
}

export const roomArea = (r: Room): number => Math.abs(polygonSignedArea(r.polygon)) - (r.holes ?? []).reduce((a, h) => a + Math.abs(polygonSignedArea(h)), 0)
