/**
 * What the owner has made of the delivered house, thing by thing: the list a designer starts from. It is read off the
 * two models, not off the log, so an edit that was edited again is told once and one that came to nothing is not told.
 * The log only says what the owner took in hand: of the walls that merely followed nobody needs a line.
 */
import { polygonSignedArea, type CanonicalBuildingModel, type Opening, type Wall } from '@buildapp/model'
import type { Edit, HouseChange, HouseChanges } from './protocol.js'
import { objectOf } from './faces.js'
import { editorOf } from './perform.js'
import { alongOf, dotOf, lineOfWall, outOf, pointAt } from './plan.js'
import { roomsBeside, shiftOf } from './plan-view.js'
import { roomArea } from './rooms.js'
import { dormerWalls, lengthOf } from './wall-push.js'

type Model = CanonicalBuildingModel
type Step = { serial: number; edit: Edit | { type: 'RESET' } }
type Value = HouseChange['values'][number]

const TOLD_M = 0.01
const TOLD_M2 = 0.05
/** A wall inside as thick as this may carry the floor over it. */
const THICK_M = 0.17
/** A hole as wide as this asks for more than the lintel that was drawn. */
const WIDE_M = 1.8

/** Numbers that say how a thing was moved, or what others are doing: the change itself is told in words of its own. */
const PASSING = /^(push|slide|across|x|z|offset.*|distance.*|edge.*|scope)$/

const near = (a: number, b: number, eps = TOLD_M): boolean => Math.abs(a - b) < eps
const cm = (v: number): number => Math.round(v * 1000) / 1000

const openingKind = (m: Model, o: Opening): string => {
  const door = m.doors.find((d) => d.openingId === o.id)
  if (door) return door.usage === 'GARAGE' || door.assembly?.panels.every((p) => p.kind === 'PANEL') ? 'GARAGE_DOOR' : 'DOOR'
  return m.windows.some((w) => w.openingId === o.id) ? 'WINDOW' : 'PASSAGE'
}
const fillOf = (m: Model, o: Opening): string => m.windows.find((w) => w.openingId === o.id)?.id ?? m.doors.find((d) => d.openingId === o.id)?.id ?? o.id
const idsOf = (rooms: ReadonlyArray<{ id: string }>): string[] => rooms.map((r) => r.id)
const roomsAt = (m: Model, o: Opening): string[] => {
  const w = m.walls.find((x) => x.id === o.wallId)
  return w ? idsOf(roomsBeside(m, w, o.offset + o.width / 2)) : []
}

/** The ground the house covers: the outline of its lowest storey's walls. */
export function footprintOf(m: Model): number | null {
  const ground = [...m.levels].sort((a, b) => a.elevation - b.elevation).find((l) => m.wallRings.some((r) => r.levelId === l.id))
  if (!ground) return null
  const walls = new Map(m.walls.map((w) => [w.id, w]))
  const rings = m.wallRings.filter((r) => r.levelId === ground.id).map((r) => Math.abs(polygonSignedArea(r.wallIds.flatMap((id) => (walls.has(id) ? [walls.get(id)!.start] : [])))))
  return rings.length === 0 ? null : Math.max(...rings)
}

export function changesOf(base: Model, now: Model, steps: readonly Step[]): HouseChanges {
  const changes: HouseChange[] = []
  const checks = new Set<string>()
  const edits = steps.flatMap((s) => (s.edit.type === 'RESET' ? [] : [{ serial: s.serial, edit: s.edit }]))
  const taken = new Set(edits.flatMap(({ edit }) => (edit.type === 'ADD' ? [] : [objectOf(edit.target)])))
  const dormers = new Set([...dormerWalls(base), ...dormerWalls(now)])
  const wasWall = new Map(base.walls.map((w) => [w.id, w]))
  const isWall = new Map(now.walls.map((w) => [w.id, w]))
  const wasOpening = new Map(base.openings.map((o) => [o.id, o]))
  const isOpening = new Map(now.openings.map((o) => [o.id, o]))
  const told = new Set<string>()
  const tell = (c: HouseChange): void => {
    changes.push(c)
    told.add(c.target)
  }
  const bears = (w: Wall): boolean => w.kind === 'EXTERIOR' || w.thickness >= THICK_M
  /** What was asked for that is no number: a colour, a finish, which way a door opens. The last word counts. */
  const chosen = (ids: readonly string[]): Value[] => {
    const last = new Map<string, Value>()
    for (const { edit } of edits) {
      if (edit.type !== 'SET' || !ids.includes(objectOf(edit.target))) continue
      for (const [param, after] of Object.entries(edit.values)) {
        if (typeof after === 'number' || after === null || param === 'name' || PASSING.test(param)) continue
        last.set(param, { param, type: typeof after === 'boolean' ? 'TOGGLE' : after.startsWith('#') ? 'COLOUR' : 'CHOICE', before: null, after })
      }
    }
    return [...last.values()]
  }
  const length = (param: string, before: number | null, after: number | null): Value[] => (before !== null && after !== null && near(before, after) ? [] : [{ param, type: 'LENGTH', before: before === null ? null : cm(before), after: after === null ? null : cm(after) }])

  // -- rooms ------------------------------------------------------------------
  for (const r of now.rooms) {
    const was = base.rooms.find((x) => x.id === r.id)
    const area = roomArea(r)
    if (!was) {
      tell({ code: 'ADDED', target: r.id, kind: 'ROOM', name: r.name ?? null, levelId: r.levelId, rooms: [], values: [{ param: 'area', type: 'AREA', before: null, after: cm(area) }] })
    } else if (!near(roomArea(was), area, TOLD_M2)) {
      tell({ code: 'CHANGED', target: r.id, kind: 'ROOM', name: r.name ?? null, levelId: r.levelId, rooms: [], values: [{ param: 'area', type: 'AREA', before: cm(roomArea(was)), after: cm(area) }] })
    }
  }
  for (const r of base.rooms) if (!now.rooms.some((x) => x.id === r.id)) tell({ code: 'REMOVED', target: r.id, kind: 'ROOM', name: r.name ?? null, levelId: r.levelId, rooms: [], values: [{ param: 'area', type: 'AREA', before: cm(roomArea(r)), after: null }] })

  // -- walls ------------------------------------------------------------------
  const lines: Array<{ was: Wall; by: number }> = []
  for (const w of now.walls) {
    if (dormers.has(w.id)) continue
    const was = wasWall.get(w.id)
    const kind = w.kind === 'INTERIOR' ? 'PARTITION' : 'WALL'
    if (!was) {
      // a wall cut in two is still that wall; one that was put there is new
      const own = edits.find((e) => w.id === `wall-e${e.serial}` || w.id.startsWith(`wall-e${e.serial}-`))
      if (!own || (own.edit.type !== 'ADD' && own.edit.type !== 'DUPLICATE')) continue
      if (own.edit.type === 'ADD' && own.edit.what !== 'WALL' && own.edit.what !== 'PARTITION') continue
      tell({ code: 'ADDED', target: w.id, kind, name: w.name ?? null, levelId: w.levelId, rooms: idsOf(roomsBeside(now, w)), values: [...length('length', null, lengthOf(w)), ...length('thickness', null, w.thickness)] })
      continue
    }
    // out of its plane, or along itself with nothing of its length changed
    const out = shiftOf(was, w)
    const slid = out !== null && taken.has(w.id) && near(lengthOf(was), lengthOf(w)) ? Math.abs(alongOf(lineOfWall(was), pointAt(lineOfWall(w), lengthOf(w) / 2, 0)) - lengthOf(was) / 2) : 0
    const by = out === null ? null : Math.max(out, slid)
    const values: Value[] = [
      ...length('thickness', was.thickness, w.thickness),
      ...(taken.has(w.id) ? [...length('height', was.height, w.height), ...(out !== null && out < TOLD_M ? length('length', lengthOf(was), lengthOf(w)) : []), ...chosen([w.id])] : []),
    ]
    const far = by === null || by >= TOLD_M
    if (far && bears(was)) checks.add('LOAD_BEARING')
    if (!far && values.length === 0) continue
    // the walls of one line that went together are one wall to whoever reads
    if (far && by !== null && values.length === 0 && !taken.has(w.id)) {
      const line = lineOfWall(was)
      if (lines.some((l) => near(l.by, by) && Math.abs(dotOf(lineOfWall(l.was).n, line.n)) > 0.999 && Math.abs(outOf(line, l.was.start)) < 0.03)) continue
    }
    if (far && out !== null) lines.push({ was, by: out })
    tell({ code: 'CHANGED', target: w.id, kind, name: w.name ?? null, levelId: w.levelId, rooms: idsOf(roomsBeside(now, w)), ...(far ? { moved: cm(by ?? 0) } : {}), values })
  }
  for (const w of base.walls) {
    if (isWall.has(w.id) || dormers.has(w.id) || (w.kind === 'EXTERIOR' && !taken.has(w.id))) continue
    if (bears(w)) checks.add('LOAD_BEARING')
    tell({ code: 'REMOVED', target: w.id, kind: w.kind === 'INTERIOR' ? 'PARTITION' : 'WALL', name: w.name ?? null, levelId: w.levelId, rooms: idsOf(roomsBeside(base, w)), values: length('length', lengthOf(w), null) })
  }

  // -- windows, doors, passages -----------------------------------------------
  const inDormer = (o: Opening): boolean => dormers.has(o.wallId)
  for (const o of now.openings) {
    if (inDormer(o)) continue
    const w = isWall.get(o.wallId)
    const id = fillOf(now, o)
    const about = { target: id, kind: openingKind(now, o), name: null, levelId: w?.levelId ?? null, rooms: roomsAt(now, o) }
    const was = wasOpening.get(o.id)
    if (!was) {
      if (w && bears(w)) checks.add('LINTEL')
      tell({ code: 'ADDED', ...about, values: [...length('width', null, o.width), ...length('height', null, o.height), ...(o.kind === 'WINDOW' ? length('sill', null, o.sill) : [])] })
      continue
    }
    const old = wasWall.get(was.wallId)
    let moved = 0
    if (w && old) {
      const at = pointAt(lineOfWall(old), was.offset + was.width / 2, 0)
      moved = Math.abs(alongOf(lineOfWall(w), at) - (o.offset + o.width / 2))
    }
    const mine = taken.has(id) || taken.has(o.id)
    const values = [...length('width', was.width, o.width), ...length('height', was.height, o.height), ...length('sill', was.sill, o.sill), ...(mine ? chosen([id, o.id]) : [])]
    const went = moved >= (mine ? TOLD_M : 0.05)
    if (!went && values.length === 0) continue
    if (w && bears(w) && (o.width > was.width + 0.05 || (went && o.width >= WIDE_M))) checks.add('LINTEL')
    tell({ code: 'CHANGED', ...about, ...(went ? { moved: cm(moved) } : {}), values })
  }
  for (const o of base.openings) {
    if (isOpening.has(o.id) || inDormer(o)) continue
    tell({ code: 'REMOVED', target: fillOf(base, o), kind: openingKind(base, o), name: null, levelId: wasWall.get(o.wallId)?.levelId ?? null, rooms: roomsAt(base, o), values: length('width', o.width, null) })
  }

  // -- everything else, by the words the editor itself has for it -------------
  const levelOf = (m: Model, id: string): string | null => {
    for (const list of [m.roofs, m.terraces, m.balconies, m.platforms, m.chimneys, m.stairs, m.slabs, m.railings] as ReadonlyArray<ReadonlyArray<{ id: string; levelId?: string }>>) {
      const hit = list.find((o) => o.id === id)
      if (hit) return hit.levelId ?? null
    }
    return null
  }
  const plain = (id: string): boolean => wasWall.has(id) || isWall.has(id) || [...base.openings, ...now.openings, ...base.windows, ...now.windows, ...base.doors, ...now.doors, ...base.rooms, ...now.rooms].some((o) => o.id === id)
  const sheetIn = (m: Model, id: string) => editorOf(m, id)?.sheet(m, id) ?? null
  const seen = new Set<string>()
  for (const { serial, edit } of edits) {
    if (edit.type === 'ADD' || edit.type === 'DUPLICATE') {
      if (edit.type === 'ADD' && ['WALL', 'PARTITION', 'WINDOW', 'DOOR', 'BALCONY_DOOR', 'GARAGE_DOOR', 'PASSAGE'].includes(edit.what)) continue
      if (edit.type === 'DUPLICATE' && plain(objectOf(edit.target))) continue
      const mark = new RegExp(`-e${serial}(-|$)`)
      const made = [now.assemblies, now.roofs, now.rooflights, now.chimneys, now.balconies, now.terraces, now.platforms, now.stepRuns, now.railings, now.linearSolids, now.stairs, now.surfaceRegions].flatMap((l) => (l as ReadonlyArray<{ id: string }>).filter((o) => mark.test(o.id)))
      const sheet = made.map((o) => sheetIn(now, o.id)).find((s) => s !== null)
      if (!sheet || told.has(sheet.target)) continue
      if (['ROOF', 'DORMER', 'ROOFLIGHT', 'CHIMNEY'].includes(sheet.kind)) checks.add(sheet.kind === 'CHIMNEY' ? 'CHIMNEY' : 'ROOF')
      tell({ code: 'ADDED', target: sheet.target, kind: sheet.kind, name: sheet.name, levelId: levelOf(now, sheet.target), rooms: [], values: sheet.params.flatMap((p) => (p.group === 'SIZE' && p.type === 'LENGTH' && ['length', 'width', 'depth', 'height'].includes(p.key) ? [{ param: p.key, type: p.type, before: null, after: p.value }] : [])) })
      continue
    }
    const id = objectOf(edit.target)
    if (seen.has(edit.target)) continue
    seen.add(edit.target)
    // a side of the house: its walls are told above, its colour here
    if (edit.target !== id) {
      const values = chosen([id]).filter((v) => ['colour', 'finish'].includes(v.param))
      if (values.length > 0 && !told.has(id)) tell({ code: 'CHANGED', target: edit.target, kind: 'FACADE', name: null, levelId: null, rooms: [], values })
      continue
    }
    if (plain(id) || told.has(id)) continue
    const [was, is] = [sheetIn(base, id), sheetIn(now, id)]
    if (!was) continue
    if (!is) {
      if (['ROOF', 'DORMER', 'ROOFLIGHT', 'CHIMNEY'].includes(was.kind)) checks.add(was.kind === 'CHIMNEY' ? 'CHIMNEY' : 'ROOF')
      tell({ code: 'REMOVED', target: id, kind: was.kind, name: was.name, levelId: levelOf(base, id), rooms: [], values: [] })
      continue
    }
    const before = new Map(was.params.map((p) => [p.key, p]))
    const values = is.params.flatMap((p): Value[] => {
      const old = before.get(p.key)
      if (!old || PASSING.test(p.key) || old.value === p.value) return []
      if (typeof old.value === 'number' && typeof p.value === 'number' && near(old.value, p.value, p.type === 'LENGTH' ? TOLD_M : 0.05)) return []
      return [{ param: p.key, type: p.type, before: old.value, after: p.value }]
    })
    const place = (s: typeof is): { x: number; z: number } | null => {
      const h = s.handles.find((x) => x.shape === 'MOVE') ?? s.handles[0]
      return h ? h.at : null
    }
    const [a, b] = [place(was), place(is)]
    const moved = values.some((v) => v.type === 'LENGTH') || !a || !b ? 0 : Math.hypot(a.x - b.x, a.z - b.z)
    if (is.kind === 'LEVEL' && values.some((v) => v.param === 'height')) checks.add('HEIGHT')
    if (values.length > 0 || moved >= TOLD_M) tell({ code: 'CHANGED', target: id, kind: is.kind, name: is.name, levelId: is.kind === 'LEVEL' ? id : levelOf(now, id), rooms: [], ...(moved >= TOLD_M ? { moved: cm(moved) } : {}), values })
  }

  // -- what a designer has to look at -----------------------------------------
  const [f0, f1] = [footprintOf(base), footprintOf(now)]
  const footprint = f0 !== null && f1 !== null ? { before: cm(f0), after: cm(f1) } : null
  const ringed = (m: Model): string => m.wallRings.flatMap((r) => r.wallIds.map((id) => m.walls.find((w) => w.id === id)).map((w) => (w ? `${Math.round(w.start.x * 100)},${Math.round(w.start.z * 100)}` : ''))).sort().join(' ')
  if (footprint && (!near(footprint.before, footprint.after, TOLD_M2) || ringed(base) !== ringed(now))) checks.add('FOOTPRINT')
  const shape = (o: { id: string }): string => JSON.stringify(o, (k, v: unknown) => (['evidence', 'materialId', 'soffitMaterialId', 'name', 'tags', 'assembly'].includes(k) ? undefined : typeof v === 'number' ? Math.round(v * 1000) / 1000 : v))
  const differ = (a: ReadonlyArray<{ id: string }>, b: ReadonlyArray<{ id: string }>): boolean => a !== b && a.map(shape).sort().join() !== b.map(shape).sort().join()
  if (differ(base.roofs, now.roofs) || differ(base.roofPlanes, now.roofPlanes)) checks.add('ROOF')
  if (differ(base.chimneys, now.chimneys)) checks.add('CHIMNEY')
  if (differ(base.stairs, now.stairs) || (checks.has('HEIGHT') && now.stairs.length > 0)) checks.add('STAIRS')

  const ORDER = ['FOOTPRINT', 'LOAD_BEARING', 'LINTEL', 'ROOF', 'HEIGHT', 'STAIRS', 'CHIMNEY']
  const sum = (m: Model): number => cm(m.rooms.reduce((a, r) => a + roomArea(r), 0))
  return { changes, checks: ORDER.filter((c) => checks.has(c)), floor: { before: sum(base), after: sum(now) }, footprint }
}
