/** Rooms: their names, and their outlines when a partition comes, goes or stands elsewhere. */
import { polygonSignedArea, type CanonicalBuildingModel, type Room, type Vec2, type Wall } from '@buildapp/model'
import type { KindEditor } from './editor.js'
import { freshId } from './ids.js'
import { isRightAngled, lineOfWall, pointAt, rectPolygon, regionArea, regionsWhere, type Region } from './plan.js'
import { lengthOf, refusal } from './wall-push.js'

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

/** The rooms once [w] stands: one it runs right across is two, the larger under the old id and name. */
export function roomsDividedBy(model: CanonicalBuildingModel, w: Wall): { rooms: Room[]; changed: number } {
  const strip = wallStrip(w, 0.02, 0.15)
  let changed = 0
  let m = model
  for (const r of model.rooms) {
    if (r.levelId !== w.levelId || !isRightAngled(r.polygon) || !(r.holes ?? []).every(isRightAngled)) continue
    const parts = regionsWhere([r.polygon, strip, ...(r.holes ?? [])], ([own, wall, ...holes]) => own && !wall && !holes.some(Boolean))
      .filter((p) => regionArea(p) > SMALLEST_ROOM_M2)
      .sort((a, b) => regionArea(b) - regionArea(a))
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

export const roomArea = (r: Room): number => Math.abs(polygonSignedArea(r.polygon)) - (r.holes ?? []).reduce((a, h) => a + Math.abs(polygonSignedArea(h)), 0)

export const ROOMS: KindEditor = {
  takes: (model, id) => model.rooms.some((r) => r.id === id),
  sheet(model, id) {
    const r = model.rooms.find((x) => x.id === id)
    return r ? { target: id, kind: 'ROOM', name: r.name ?? null, params: [], handles: [], actions: [], additions: [] } : null
  },
  set(model, id, values) {
    if (typeof values.name !== 'string' || values.name.trim() === '') return refusal('OUT_OF_RANGE', id)
    const name = values.name.trim()
    return { ok: true, model: { ...model, rooms: model.rooms.map((r) => (r.id === id ? { ...r, name } : r)) } }
  },
}
