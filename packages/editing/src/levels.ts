/** Storeys: how high one is. What stands on top of it — the storeys above, the roof, the stacks — goes up or down with it. */
import type { CanonicalBuildingModel, Level } from '@buildapp/model'
import { checked, lowestTop, reach, wallTops } from './check.js'
import type { EditResult, KindEditor } from './editor.js'
import { tidy } from './plan.js'
import type { EditParam, Vec3 } from './protocol.js'
import { boxOf, dormerWalls, ENVELOPE_TAG, lengthOf, refusal } from './wall-push.js'

const STEP_M = 0.05
const LOWEST_M = 2.2
/** Under the roof the outside walls may be no more than a kerb. */
const LOWEST_KNEE_M = 0.3
/** Down from the top of a storey: what is within this of it belongs to its top. */
const TOP_ZONE_M = 0.7

const above = (model: CanonicalBuildingModel, level: Level): Level[] => model.levels.filter((l) => l.elevation > level.elevation + 0.5)

/** A storey's height as the owner sees it: floor to floor; under the roof, floor to the lowest top of the outside walls. */
function valueOf(model: CanonicalBuildingModel, level: Level): number {
  if (above(model, level).length > 0) return level.height
  const dormers = dormerWalls(model)
  const ringed = new Set(model.wallRings.flatMap((r) => r.wallIds))
  const own = model.walls.filter((w) => w.levelId === level.id && w.kind === 'EXTERIOR' && !dormers.has(w.id) && (ringed.has(w.id) || w.tags?.includes(ENVELOPE_TAG)))
  const tops = wallTops(model, new Set(own.map((w) => w.id)))
  const low = Math.min(...own.map((w) => (tops.has(w.id) ? lowestTop(tops.get(w.id)!, w.thickness, 0, lengthOf(w)) + w.baseOffset : Infinity)))
  return Number.isFinite(low) ? Math.round(low * 1000) / 1000 : level.height
}

const lowestOf = (model: CanonicalBuildingModel, level: Level): number => (above(model, level).length > 0 ? LOWEST_M : LOWEST_KNEE_M)

const memo = new WeakMap<CanonicalBuildingModel, Map<string, { value: number; min: number; max: number }>>()

export function levelHeight(model: CanonicalBuildingModel, levelId: string): { value: number; min: number; max: number } | null {
  const level = model.levels.find((l) => l.id === levelId)
  if (!level) return null
  let own = memo.get(model)
  if (!own) memo.set(model, (own = new Map()))
  let r = own.get(levelId)
  if (!r) {
    const value = valueOf(model, level)
    const holds = (v: number): boolean => checked(model, raised(model, level, value, v - value)).ok
    r = { value, min: reach(holds, value, Math.min(value, Math.max(lowestOf(model, level), value - 1)), STEP_M), max: reach(holds, value, value + 1.5, STEP_M) }
    own.set(levelId, r)
  }
  return r
}

export function setLevelHeight(model: CanonicalBuildingModel, levelId: string, v: number): EditResult {
  const level = model.levels.find((l) => l.id === levelId)
  if (!level) return refusal('UNKNOWN_TARGET', levelId)
  const value = valueOf(model, level)
  const lowest = lowestOf(model, level)
  if (v < lowest - 1e-6 && v < value) return refusal('OUT_OF_RANGE', levelId, lowest)
  return raised(model, level, value, v - value)
}

function raised(model: CanonicalBuildingModel, level: Level, value: number, by: number): EditResult {
  if (Math.abs(by) < 6e-4) return { ok: true, model }
  const zone = level.elevation + value - TOP_ZONE_M
  /** World heights at or over the top of the storey. */
  const y = (v: number): number => (v > zone ? tidy(v + by) : v)
  const over = (offset: number): boolean => level.elevation + offset > zone
  const dormers = dormerWalls(model)
  const upper = new Set(above(model, level).map((l) => l.id))
  const taller = new Map<string, number>()
  const walls = model.walls.map((w) => {
    if (w.levelId !== level.id) return w
    if (dormers.has(w.id) || over(w.baseOffset)) return { ...w, baseOffset: tidy(w.baseOffset + by) }
    if (!over(w.baseOffset + w.height)) return w
    taller.set(w.id, w.height)
    return { ...w, height: tidy(w.height + by) }
  })
  for (const w of walls) if (w.height <= 0.3) return refusal('TOO_SMALL', w.id)
  const heads = model.openings.find((o) => {
    const w = walls.find((x) => x.id === o.wallId)
    return w && taller.has(w.id) && !w.topProfile && o.sill + o.height > w.height - 0.05
  })
  if (heads) return refusal('NO_ROOM', heads.id)
  const planes = new Set(model.roofPlanes.filter((p) => p.datum.y > zone).map((p) => p.id))
  const point = <T extends { x: number; y: number; z: number }>(p: T): T => ({ ...p, y: y(p.y) })
  const followed = planes.size > 0 || model.roofs.some((r) => r.levelId === level.id || upper.has(r.levelId))
  return {
    ok: true,
    notices: followed ? [{ code: 'ROOF_FOLLOWED' }] : [],
    model: {
      ...model,
      levels: model.levels.map((l) => (l.id === level.id ? { ...l, height: tidy(l.height + by) } : upper.has(l.id) ? { ...l, elevation: tidy(l.elevation + by) } : l)),
      walls,
      surfaceRegions: model.surfaceRegions.map((r) => {
        const h = taller.get(r.hostId)
        if (h === undefined || r.spread || r.rect.b1 < h - 0.02) return r
        const b = (v: number): number => (v > h - 0.02 ? tidy(v + by) : v)
        if (!r.outline) return { ...r, rect: { ...r.rect, b1: b(r.rect.b1) } }
        const outline = r.outline.map((q) => ({ a: q.a, b: b(q.b) }))
        return { ...r, outline, rect: boxOf(outline) }
      }),
      roofs: model.roofs.map((r) => (r.levelId === level.id ? { ...r, eaveOffset: tidy(r.eaveOffset + by) } : r)),
      roofPlanes: model.roofPlanes.map((p) => (planes.has(p.id) ? { ...p, datum: { ...p.datum, y: p.datum.y + by } } : p)),
      roofEdges: model.roofEdges.map((e) => (e.planeIds.every((id) => planes.has(id)) ? { ...e, start: { ...e.start, y: e.start.y + by }, end: { ...e.end, y: e.end.y + by } } : e)),
      chimneys: model.chimneys.map((c) => {
        const l = model.levels.find((x) => x.id === c.levelId)
        if (!l || upper.has(l.id) || l.elevation + c.baseOffset + c.height < zone) return c
        return l.elevation + c.baseOffset > zone ? { ...c, baseOffset: tidy(c.baseOffset + by) } : { ...c, height: tidy(c.height + by) }
      }),
      slabs: model.slabs.map((s) => (s.levelId === level.id && over(s.topOffset) ? { ...s, topOffset: tidy(s.topOffset + by) } : s)),
      balconies: model.balconies.map((s) => (s.levelId === level.id && over(s.topOffset) ? { ...s, topOffset: tidy(s.topOffset + by) } : s)),
      railings: model.railings.map((s) => (s.levelId === level.id && over(s.baseOffset) ? { ...s, baseOffset: tidy(s.baseOffset + by) } : s)),
      linearSolids: model.linearSolids.map((s) => ({
        ...s,
        start: point(s.start),
        end: point(s.end),
        ...(s.startCut ? { startCut: { ...s.startCut, point: point(s.startCut.point) } } : {}),
        ...(s.endCut ? { endCut: { ...s.endCut, point: point(s.endCut.point) } } : {}),
      })),
      wallPanels: model.wallPanels.map((p) => ({ ...p, bottom: p.bottom.map((q) => ({ u: q.u, y: p.role === 'DORMER_CHEEK' ? q.y + by : y(q.y) })), top: p.top.map((q) => ({ u: q.u, y: p.role === 'DORMER_CHEEK' ? q.y + by : y(q.y) })) })),
      assemblies: model.assemblies,
    },
  }
}

/** The middle of a storey's plan, at its ceiling: there its height is taken hold of. */
function overPlan(model: CanonicalBuildingModel, level: CanonicalBuildingModel['levels'][number], height: number): Vec3 {
  const own = model.slabs.filter((s) => s.levelId === level.id).flatMap((s) => s.polygon)
  const on = own.length > 0 ? own : model.walls.filter((w) => w.levelId === level.id).flatMap((w) => [w.start, w.end])
  const middle = (k: 'x' | 'z'): number => (on.length === 0 ? 0 : tidy((Math.min(...on.map((p) => p[k])) + Math.max(...on.map((p) => p[k]))) / 2))
  return { x: middle('x'), y: tidy(level.elevation + height), z: middle('z') }
}

export const LEVELS: KindEditor = {
  takes: (model, id) => model.levels.some((l) => l.id === id),
  sheet(model, id) {
    const level = model.levels.find((l) => l.id === id)
    const h = levelHeight(model, id)
    if (!level || !h) return null
    const param: EditParam = { key: 'height', group: 'SIZE', type: 'LENGTH', value: h.value, min: h.min, max: h.max, step: 0.01 }
    return { target: id, kind: 'LEVEL', name: level.name ?? null, params: [param], handles: [{ key: 'top', shape: 'TOP', at: overPlan(model, level, h.value), axes: [{ param: 'height', axis: { x: 0, y: 1, z: 0 }, perMetre: 1, min: h.min, max: h.max, step: 0.01 }] }], actions: [], additions: [] }
  },
  set(model, id, values) {
    if (typeof values.height !== 'number') return refusal('OUT_OF_RANGE', id)
    return setLevelHeight(model, id, values.height)
  },
}
