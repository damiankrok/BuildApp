/** Railings: what fills them, how high, how far apart the posts stand, their colour; along a floor's edges, or a line of their own. */
import type { Railing, Vec2 } from '@buildapp/model'
import type { Addition, EditResult } from './editor.js'
import { floorOf, railLine, type Floor } from './floors.js'
import { freshId } from './ids.js'
import { at3, add2, dot2, drop, editorOf, elevationOf, len2, lookParams, num, paint, put, refuse, settle, sub2, unit2, type Model } from './roof-kit.js'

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

export const RAILING_EDITOR = editorOf({
  takes: (m, id) => m.railings.some((r) => r.id === id),
  describe(m, id) {
    const r = m.railings.find((x) => x.id === id)
    if (!r) return null
    const line = lineOf(r)
    const y = elevationOf(m, r.levelId) + r.baseOffset + r.height
    const longest = line.slice(1).map((b, i) => ({ a: line[i], b })).sort((p, q) => len2(sub2(q.b, q.a)) - len2(sub2(p.b, p.a)))[0]
    const straight = line.length === 2
    const u = unit2(sub2(r.end, r.start))
    const L = len2(sub2(r.end, r.start))
    return {
      kind: 'RAILING',
      name: r.name ?? null,
      numbers: [
        { key: 'height', group: 'SIZE', type: 'LENGTH', value: r.height, lo: Math.min(r.height, 0.4), hi: Math.max(r.height, 2.2), steady: true, snaps: m.railings.filter((o) => o.id !== id).map((o) => ({ value: o.height, code: 'SAME_SIZE', target: o.id })) },
        { key: 'spacing', group: 'SHAPE', type: 'LENGTH', value: r.postSpacing, lo: Math.min(r.postSpacing, 0.5), hi: Math.max(r.postSpacing, 3), steady: true },
        ...(straight ? [{ key: 'offsetStart', group: 'SIZE' as const, type: 'LENGTH' as const, value: 0, lo: -3, hi: L - 0.4 }, { key: 'offsetEnd', group: 'SIZE' as const, type: 'LENGTH' as const, value: 0, lo: -3, hi: L - 0.4 }] : []),
      ],
      others: [{ key: 'railing', group: 'SHAPE', type: 'CHOICE', value: r.infill, options: [...INFILLS].filter((x) => x !== 'NONE' || r.infill === 'NONE') }, ...lookParams(m, r.materialId)],
      handles: [
        { key: 'top', shape: 'TOP', at: at3(add2(longest.a, sub2(longest.b, longest.a), 0.5), y), axes: [{ param: 'height', axis: { x: 0, y: 1, z: 0 } }] },
        ...(straight ? [{ key: 'start', shape: 'SIDE' as const, at: at3(r.start, y - r.height / 2), axes: [{ param: 'offsetStart', axis: at3(u, 0), lines: { edges: [at3(r.start, y)] } }] }, { key: 'end', shape: 'SIDE' as const, at: at3(r.end, y - r.height / 2), axes: [{ param: 'offsetEnd', axis: at3({ x: -u.x, z: -u.z }, 0), lines: { edges: [at3(r.end, y)] } }] }] : []),
      ],
      actions: ['REMOVE'],
    }
  },
  apply(m, id, values) {
    const r = m.railings.find((x) => x.id === id)
    if (!r) return refuse('NOT_EDITABLE', id)
    const u = unit2(sub2(r.end, r.start))
    const [a, b] = [num(values, 'offsetStart', 0), num(values, 'offsetEnd', 0)]
    if (len2(sub2(r.end, r.start)) - a - b < 0.3) return refuse('TOO_SMALL', id)
    let next: Railing = { ...r, height: num(values, 'height', r.height), postSpacing: num(values, 'spacing', r.postSpacing) }
    if (a !== 0 || b !== 0) {
      next = { ...next, start: add2(r.start, u, a), end: add2(r.end, u, -b), path: undefined }
      const host = r.hostId ? floorOf(m, r.hostId) : null
      if (host) {
        // it guards that floor's edge: it does not run on past it
        const s = host.outline.map((p) => dot2(p, u))
        if (dot2(next.start, u) < Math.min(...s) - 0.01 || dot2(next.end, u) > Math.max(...s) + 0.01) return refuse('OUTSIDE_HOST', id)
      }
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
