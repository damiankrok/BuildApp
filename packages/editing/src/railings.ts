/** Railings: what fills them, how high, how far apart the posts stand, their colour; along a floor's edges, or a line of their own. */
import { pointInPolygonStrict, type Railing, type Vec2 } from '@buildapp/model'
import type { Addition, EditResult } from './editor.js'
import { floorOf, railLine, solidAt, type Floor } from './floors.js'
import { freshId } from './ids.js'
import { at3, add2, drop, editorOf, elevationOf, len2, lookParams, num, paint, put, r6, refuse, settle, sub2, unit2, type Model, type Snap } from './roof-kit.js'

export const INFILLS = ['NONE', 'GLASS', 'BARS'] as const
export type Infill = (typeof INFILLS)[number]
const HEIGHT = 1.1

const metal = (m: Model): { model: Model; id: string } => {
  const has = m.materials.find((x) => x.name === 'Railing')
  if (has) return { model: m, id: has.id }
  const id = freshId(m, 'material', 'railing')
  return { model: { ...m, materials: [...m.materials, { id, name: 'Railing', color: '#3a3d40' }] }, id }
}

/** The material a railing of this fill is made of: glass is glass, bars are dark metal. */
function materialOf(m: Model, infill: Infill): { model: Model; id?: string } {
  if (infill !== 'GLASS') return metal(m)
  const glass = m.railings.find((r) => r.infill === 'GLASS' && r.materialId)?.materialId ?? m.windows.find((w) => w.materialId)?.materialId ?? m.materials.find((x) => (x.opacity ?? 1) < 1)?.id
  return glass ? { model: m, id: glass } : metal(m)
}

/** A floor railed (or not) with [infill] along its free edges. */
export function railed(m: Model, f: Floor, infill: Infill, height = HEIGHT): Model | null {
  const own = m.railings.filter((r) => r.hostId === f.o.id)
  if (infill === 'NONE') return withoutRailings(m, own.map((r) => r.id))
  if (own.length > 0) {
    const mat = materialOf(m, infill)
    return put(mat.model, 'railings', ...own.map((r): Railing => ({ ...r, infill, ...(mat.id && r.infill !== infill ? { materialId: mat.id } : {}) })))
  }
  const line = railLine(m, f)
  if (!line || line.length < 2) return null
  const mat = materialOf(m, infill)
  const id = freshId(m, 'railing')
  const rail: Railing = { id, levelId: f.o.levelId, start: line[0], end: line[line.length - 1], ...(line.length > 2 ? { path: line } : {}), baseOffset: f.top - elevationOf(m, f.o.levelId), height, postSpacing: 1, infill, hostId: f.o.id, role: 'GUARD', ...(mat.id ? { materialId: mat.id } : {}) }
  let out = put(mat.model, 'railings', rail)
  out = { ...out, assemblies: out.assemblies.map((a) => ((a.kind === 'BALCONY' || a.kind === 'TERRACE' || a.kind === 'LOGGIA') && a.platformId === f.o.id ? { ...a, railingIds: [...a.railingIds, id] } : a)) }
  return out
}

export function withoutRailings(m: Model, ids: readonly string[]): Model {
  if (ids.length === 0) return m
  const gone = new Set(ids)
  const out = drop(m, 'railings', ids)
  return {
    ...out,
    relationships: out.relationships.filter((r) => !gone.has(r.from) && !gone.has(r.to)),
    constraints: out.constraints.map((c) => ({ ...c, targetIds: c.targetIds.filter((t) => !gone.has(t)) })).filter((c) => c.targetIds.length > 0),
    assemblies: out.assemblies.map((a) => ('railingIds' in a && a.railingIds.some((x) => gone.has(x)) ? { ...a, railingIds: a.railingIds.filter((x) => !gone.has(x)) } : a)),
  }
}

export const lineOf = (r: Railing): Vec2[] => (r.path && r.path.length > 1 ? r.path : [r.start, r.end])

type End = 'start' | 'end'
/** The least a railing may be left with at an end, and all in all. */
const LEAST = 0.1
const FREE_M = 20

/** One end of a railing: where it is, the way it goes on, and how long its last straight piece is. */
const endOf = (r: Railing, end: End): { at: Vec2; out: Vec2; piece: number } => {
  const line = lineOf(r)
  const [at, before] = end === 'end' ? [line[line.length - 1], line[line.length - 2]] : [line[0], line[1]]
  return { at, out: unit2(sub2(at, before)), piece: len2(sub2(at, before)) }
}

/** A wall standing by itself, or what a leg of a gable frame was drawn out by, at a point. */
const panelAt = (m: Model, p: Vec2, y: number): string | null => m.wallPanels.find((w) => {
  if (w.role === 'GABLE_FRAME') return false
  const u = unit2(sub2(w.end, w.start))
  const q = sub2(p, w.start)
  const [along, across] = [q.x * u.x + q.z * u.z, q.x * u.z - q.z * u.x]
  const base = elevationOf(m, w.levelId)
  return along > 0.005 && along < len2(sub2(w.end, w.start)) - 0.005 && across < -0.005 && across > -w.thickness + 0.005 &&
    y > base + Math.min(...w.bottom.map((b) => b.y)) && y < base + Math.max(...w.top.map((t) => t.y))
})?.id ?? null

/** How much farther a railing can run at an end: to the wall it would meet, or to the edge of the floor it guards. */
function roomAt(m: Model, r: Railing, end: End): { by: number; to: string | null } {
  const host = r.hostId ? floorOf(m, r.hostId) : null
  const { at, out } = endOf(r, end)
  if (!host) return { by: FREE_M, to: null }
  const y = elevationOf(m, r.levelId) + r.baseOffset + Math.min(0.3, r.height / 2)
  const stops = (by: number): string | null => {
    const p = add2(at, out, by)
    return solidAt(m, p, y) ?? panelAt(m, p, y) ?? (pointInPolygonStrict(p, host.outline) ? null : host.o.id)
  }
  if (stops(0.01)) return { by: 0, to: stops(0.01) }
  let [free, held] = [0.01, 0.01]
  while (held < FREE_M && !stops(held)) { free = held; held += 0.04 }
  if (held >= FREE_M) return { by: FREE_M, to: null }
  const to = stops(held)
  for (let i = 0; i < 12; i++) { const mid = (free + held) / 2; if (stops(mid)) held = mid; else free = mid }
  // its last post stands on the floor, not over the edge of it
  return { by: r6(Math.max(0, free - (to === host.o.id ? 0.05 : 0))), to }
}

/** [r] run on by so much at its ends, the corners in it as they were. */
function runOn(r: Railing, by: Record<End, number>): Railing {
  const line = [...lineOf(r)]
  if (by.start !== 0) line[0] = add2(line[0], endOf(r, 'start').out, by.start)
  if (by.end !== 0) line[line.length - 1] = add2(line[line.length - 1], endOf(r, 'end').out, by.end)
  return { ...r, start: line[0], end: line[line.length - 1], path: line.length > 2 ? line : undefined }
}

/** The two ways a straight railing goes as it is: along its line, and square to it over the floor it guards. */
function waysOf(m: Model, r: Railing): Array<{ key: 'slide' | 'across'; along: Vec2; lo: number; hi: number }> {
  const line = lineOf(r)
  if (line.length !== 2) return []
  const u = endOf(r, 'end').out
  const n = { x: -u.z, z: u.x }
  const host = r.hostId ? floorOf(m, r.hostId) : null
  const y = elevationOf(m, r.levelId) + r.baseOffset + Math.min(0.3, r.height / 2)
  const points = Array.from({ length: 9 }, (_, i) => add2(line[0], sub2(line[1], line[0]), 0.02 + (0.96 * i) / 8))
  const free = (by: number): boolean => points.every((p) => { const q = add2(p, n, by); return !solidAt(m, q, y) && !panelAt(m, q, y) && (!host || pointInPolygonStrict(q, host.outline)) })
  const reach = (way: 1 | -1): number => { let by = 0; while (by < FREE_M && free(way * (by + 0.05))) by += 0.05; return r6(way * by) }
  return [
    { key: 'slide' as const, along: u, lo: -roomAt(m, r, 'start').by, hi: roomAt(m, r, 'end').by },
    { key: 'across' as const, along: n, lo: reach(-1), hi: reach(1) },
  ].filter((w) => w.hi - w.lo > 0.02)
}

/** The straight piece whose length is said, and the end that goes when it is changed: null where it lies between two others. */
function saidOf(m: Model, r: Railing): { length: number; end: End } | null {
  const line = lineOf(r)
  const pieces = line.slice(1).map((b, i) => len2(sub2(b, line[i])))
  const most = pieces.indexOf(Math.max(...pieces))
  if (pieces.length > 1 && most > 0 && most < pieces.length - 1) return null
  const end: End = pieces.length > 1 ? (most === 0 ? 'start' : 'end') : roomAt(m, r, 'end').by >= roomAt(m, r, 'start').by ? 'end' : 'start'
  return { length: pieces[most], end }
}

export const RAILING_EDITOR = editorOf({
  takes: (m, id) => m.railings.some((r) => r.id === id),
  describe(m, id) {
    const r = m.railings.find((x) => x.id === id)
    if (!r) return null
    const line = lineOf(r)
    const y = elevationOf(m, r.levelId) + r.baseOffset + r.height
    const longest = line.slice(1).map((b, i) => ({ a: line[i], b })).sort((p, q) => len2(sub2(q.b, q.a)) - len2(sub2(p.b, p.a)))[0]
    const said = saidOf(m, r)
    const ends = (['start', 'end'] as const).map((end) => ({ end, param: end === 'end' ? 'offsetEnd' : 'offsetStart', ...endOf(r, end), room: roomAt(m, r, end) }))
    const ways = waysOf(m, r)
    const middle = at3(add2(longest.a, sub2(longest.b, longest.a), 0.5), y - r.height / 2)
    const roomOf = (end: End) => ends.find((e) => e.end === end)!.room
    const snapTo = (room: { by: number; to: string | null }, from: number): Snap[] => (room.to ? [{ value: r6(from + room.by), code: room.to === r.hostId ? 'SLAB_EDGE' : 'WALL_FACE', target: room.to }] : [])
    return {
      kind: 'RAILING',
      name: r.name ?? null,
      numbers: [
        { key: 'height', group: 'SIZE', type: 'LENGTH', value: r.height, lo: Math.min(r.height, 0.4), hi: Math.max(r.height, 2.2), steady: true, snaps: m.railings.filter((o) => o.id !== id).map((o) => ({ value: o.height, code: 'SAME_SIZE', target: o.id })) },
        { key: 'spacing', group: 'SHAPE', type: 'LENGTH', value: r.postSpacing, lo: Math.min(r.postSpacing, 0.5), hi: Math.max(r.postSpacing, 3), steady: true },
        ...(said ? [{ key: 'length', group: 'SIZE' as const, type: 'LENGTH' as const, value: said.length, lo: Math.min(said.length, 0.4), hi: said.length + roomOf(said.end).by, snaps: snapTo(roomOf(said.end), said.length) }] : []),
        ...ends.map((e) => ({ key: e.param, group: 'SIZE' as const, type: 'LENGTH' as const, value: 0, lo: Math.min(0, (line.length > 2 ? LEAST : 0.4) - e.piece), hi: e.room.by, snaps: snapTo(e.room, 0) })),
        ...ways.map((w) => ({ key: w.key, group: 'PLACE' as const, type: 'LENGTH' as const, value: 0, lo: w.lo, hi: w.hi })),
      ],
      others: [{ key: 'railing', group: 'SHAPE', type: 'CHOICE', value: r.infill, options: [...INFILLS].filter((x) => x !== 'NONE' || r.infill === 'NONE') }, ...lookParams(m, r.materialId)],
      handles: [
        { key: 'top', shape: 'TOP', at: at3(add2(longest.a, sub2(longest.b, longest.a), 0.5), y), axes: [{ param: 'height', axis: { x: 0, y: 1, z: 0 } }] },
        ...ends.map((e) => ({ key: e.end, shape: 'SIDE' as const, at: at3(e.at, y - r.height / 2), axes: [{ param: e.param, axis: at3(e.out, 0), lines: { edges: [at3(e.at, y)] } }] })),
        ...(ways.length > 0 ? [{ key: 'move', shape: 'MOVE' as const, at: middle, axes: ways.map((w) => ({ param: w.key, axis: at3(w.along, 0), lines: { edges: ends.map((e) => at3(e.at, y)) } })) }] : []),
      ],
      actions: ['REMOVE'],
    }
  },
  apply(m, id, values) {
    const r = m.railings.find((x) => x.id === id)
    if (!r) return refuse('NOT_EDITABLE', id)
    const by = { start: num(values, 'offsetStart', 0), end: num(values, 'offsetEnd', 0) }
    const said = 'length' in values ? saidOf(m, r) : null
    if (said) by[said.end] += num(values, 'length', said.length) - said.length
    let next: Railing = { ...r, height: num(values, 'height', r.height), postSpacing: num(values, 'spacing', r.postSpacing) }
    if (by.start !== 0 || by.end !== 0) {
      const one = lineOf(r).length === 2
      if (one ? endOf(r, 'end').piece + by.start + by.end < 0.3 : (['start', 'end'] as const).some((e) => endOf(r, e).piece + by[e] < LEAST - 1e-6)) return refuse('TOO_SMALL', id)
      // it guards that floor's edge: it runs on neither past it nor through a wall
      if ((['start', 'end'] as const).some((e) => by[e] > 0 && by[e] > roomAt(m, r, e).by + 0.01)) return refuse('OUTSIDE_HOST', id)
      next = runOn(next, by)
    }
    for (const w of waysOf(m, next)) {
      const go = num(values, w.key, 0)
      if (go === 0) continue
      if (go < w.lo - 0.01 || go > w.hi + 0.01) return refuse('OUTSIDE_HOST', id)
      next = { ...next, start: add2(next.start, w.along, go), end: add2(next.end, w.along, go) }
    }
    let out = m
    if (typeof values.railing === 'string') {
      const mat = materialOf(m, values.railing as Infill)
      out = mat.model
      next = { ...next, infill: values.railing as Infill, ...(mat.id ? { materialId: mat.id } : {}) }
    }
    return settle(paint(put(out, 'railings', next), 'railings', [id], values))
  },
  remove: (m, id) => settle(withoutRailings(m, [id])),
})

export const RAILING_ADDITION: Addition = {
  code: 'RAILING',
  fits: (m, host) => host !== null && floorOf(m, host) !== null && !m.railings.some((r) => r.hostId === host),
  add(m, edit): EditResult {
    const f = edit.host ? floorOf(m, edit.host) : null
    if (!f) return refuse('NOT_EDITABLE', edit.host)
    const kind = (edit.values?.railing as Infill | undefined) ?? 'GLASS'
    const out = railed(m, f, kind === 'NONE' ? 'GLASS' : kind, num(edit.values, 'height', HEIGHT))
    if (!out) return refuse('NO_ROOM', edit.host)
    return settle(out, { select: out.railings[out.railings.length - 1].id })
  },
}
