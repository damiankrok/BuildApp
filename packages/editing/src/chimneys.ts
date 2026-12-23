/**
 * Chimneys: moved, made wider and taller, added and taken away. The hole in the roof goes with the stack, and the stack
 * keeps standing as far out of the roof as it did wherever it is moved to.
 */
import { CHIMNEY_CROWN_DEFAULT, rectToPolygon, roofOpeningOutline, type Chimney, type PlanRect } from '@buildapp/model'
import type { Addition, EditResult, Values } from './editor.js'
import { freshId } from './ids.js'
import { grazes, inTheWay } from './dormers.js'
import { covers, dropRoofOpenings, recutChimney, rectCentre, topOver } from './roof-carry.js'
import { clearOnSlope, slopeOver } from './slope.js'
import { at3, boxLines, drawn, drop, editorOf, elevationOf, lookParams, num, paint, put, refuse, settle, type Finish, type Model, type Snap } from './roof-kit.js'

const FINISHES: readonly Finish[] = ['BRICK', 'RENDER', 'STONE', 'CONCRETE', 'METAL']
/** The least a stack stands out of the roof beside it. */
const LEAST_OUT = 0.3

const rectOf = (x: number, z: number, w: number, d: number): PlanRect => ({ minX: x - w / 2, maxX: x + w / 2, minZ: z - d / 2, maxZ: z + d / 2 })
const meets = (a: PlanRect, b: PlanRect): boolean => a.minX < b.maxX - 1e-6 && b.minX < a.maxX - 1e-6 && a.minZ < b.maxZ - 1e-6 && b.minZ < a.maxZ - 1e-6

/** What a stack on [r] would run through that it may not: a stair, a dormer, a rooflight, another stack. */
function against(m: Model, r: PlanRect, own?: string): Set<string> {
  const out = new Set<string>()
  // plans are read to a few centimetres: a stack that touches the stairwell's edge does not stand in it
  for (const s of m.stairs) if (Math.min(r.maxX - s.footprint.minX, s.footprint.maxX - r.minX, r.maxZ - s.footprint.minZ, s.footprint.maxZ - r.minZ) > 0.06) out.add(s.id)
  for (const c of m.chimneys) if (c.id !== own && meets(r, c.footprint)) out.add(c.id)
  const holes = new Set(m.roofOpenings.map((o) => o.roofId))
  for (const host of holes) for (const id of inTheWay(m, rectToPolygon(r), host)) if (id !== own && !m.chimneys.some((c) => c.id === id)) out.add(id)
  return out
}

/** The stack on another place or of another size: over the roof as far as before, its flue inside it, its hole with it. */
function stand(m: Model, c: Chimney, next: Chimney): EditResult {
  const list = covers(m)
  const already = against(m, c.footprint, c.id)
  const moved = put(m, 'chimneys', next)
  const grazed = (id: string): boolean => {
    const o = m.roofOpenings.find((x) => x.id === id)
    return o !== undefined && grazes(moved, c.id, roofOpeningOutline(o), o.kind === 'DORMER')
  }
  for (const id of against(m, next.footprint, c.id)) if (!already.has(id) && !grazed(id)) return refuse('OVERLAPS', id)
  const top = topOver(list, rectCentre(next.footprint))
  const y1 = elevationOf(m, next.levelId) + next.baseOffset + next.height
  if (top !== undefined && y1 < top + LEAST_OUT - 1e-9 && next.height < c.height) return refuse('OUT_OF_RANGE', c.id)
  const side = Math.min(next.footprint.maxX - next.footprint.minX, next.footprint.maxZ - next.footprint.minZ)
  const crown = next.crown ? { ...next.crown, flue: Math.min(Math.max(next.crown.flue, 0.05), Math.round(side * 0.45 * 1000) / 1000) } : undefined
  return settle(recutChimney(put(m, 'chimneys', { ...next, crown }), c.id))
}

function apply(m: Model, id: string, values: Values): EditResult {
  const c = m.chimneys.find((x) => x.id === id)
  if (!c) return refuse('NOT_EDITABLE', id)
  const at = rectCentre(c.footprint)
  const footprint = rectOf(num(values, 'x', at.x), num(values, 'z', at.z), num(values, 'width', c.footprint.maxX - c.footprint.minX), num(values, 'depth', c.footprint.maxZ - c.footprint.minZ))
  let height = num(values, 'height', c.height)
  if (!('height' in values)) {
    const list = covers(m)
    const [a, b] = [topOver(list, at), topOver(list, rectCentre(footprint))]
    if (a !== undefined && b !== undefined) height += b - a
  }
  let out = m
  if (['x', 'z', 'width', 'depth', 'height'].some((k) => k in values)) {
    const done = stand(m, c, { ...c, footprint, height })
    if (!done.ok) return done
    out = done.model
  }
  return settle(paint(out, 'chimneys', [id], values))
}

function reachOf(m: Model): PlanRect {
  const pts = [...m.walls.flatMap((w) => [w.start, w.end]), ...covers(m).flatMap((c) => c.outline)]
  return { minX: Math.min(...pts.map((p) => p.x)) - 1, maxX: Math.max(...pts.map((p) => p.x)) + 1, minZ: Math.min(...pts.map((p) => p.z)) - 1, maxZ: Math.max(...pts.map((p) => p.z)) + 1 }
}

export const CHIMNEY_EDITOR = editorOf({
  takes: (m, id) => m.chimneys.some((c) => c.id === id) || m.roofOpenings.some((o) => o.id === id && o.throughId !== undefined),
  describe(m, asked) {
    const id = m.roofOpenings.find((o) => o.id === asked)?.throughId ?? asked
    const c = m.chimneys.find((x) => x.id === id)
    if (!c) return null
    const at = rectCentre(c.footprint)
    const [w, d] = [c.footprint.maxX - c.footprint.minX, c.footprint.maxZ - c.footprint.minZ]
    const y0 = elevationOf(m, c.levelId) + c.baseOffset
    const top = topOver(covers(m), at)
    const around = reachOf(m)
    const lines = boxLines(c.footprint, top ?? y0 + c.height)
    const slope = slopeOver(m, at)
    const sizes = (k: 'X' | 'Z'): Snap[] => m.chimneys.filter((x) => x.id !== id).map((x) => ({ value: x.footprint[`max${k}`] - x.footprint[`min${k}`], code: 'SAME_SIZE', target: x.id }))
    const hold = y0 + c.height + (c.crown?.pot ?? 0)
    const middle = top !== undefined ? (top + y0 + c.height) / 2 : y0 + c.height * 0.8
    return {
      kind: 'CHIMNEY',
      name: c.name ?? null,
      numbers: [
        { key: 'width', group: 'SIZE', type: 'LENGTH', value: w, lo: Math.min(w, 0.3), hi: Math.max(w, 2.5), snaps: sizes('X') },
        { key: 'depth', group: 'SIZE', type: 'LENGTH', value: d, lo: Math.min(d, 0.3), hi: Math.max(d, 2.5), snaps: sizes('Z') },
        { key: 'height', group: 'SIZE', type: 'LENGTH', value: c.height, lo: Math.min(c.height, top !== undefined ? top + LEAST_OUT - y0 : 1), hi: c.height + 4, steady: true },
        { key: 'x', group: 'PLACE', type: 'LENGTH', value: at.x, lo: around.minX, hi: around.maxX },
        { key: 'z', group: 'PLACE', type: 'LENGTH', value: at.z, lo: around.minZ, hi: around.maxZ },
      ],
      others: lookParams(m, c.materialId, FINISHES),
      handles: [
        { key: 'move', shape: 'MOVE', at: at3(at, middle), axes: [{ param: 'x', axis: { x: 1, y: 0, z: 0 }, lines: lines.x }, { param: 'z', axis: { x: 0, y: 0, z: 1 }, lines: lines.z }] },
        { key: 'top', shape: 'TOP', at: at3(at, hold), axes: [{ param: 'height', axis: { x: 0, y: 1, z: 0 }, lines: { edges: [at3(at, y0 + c.height)] } }] },
        { key: 'side-x', shape: 'SIDE', at: at3({ x: c.footprint.maxX, z: at.z }, middle), axes: [{ param: 'width', axis: { x: 1, y: 0, z: 0 }, perMetre: 2 }] },
        { key: 'side-z', shape: 'SIDE', at: at3({ x: at.x, z: c.footprint.minZ }, middle), axes: [{ param: 'depth', axis: { x: 0, y: 0, z: -1 }, perMetre: 2 }] },
      ],
      actions: ['REMOVE', 'DUPLICATE'],
      skip: m.roofOpenings.filter((o) => o.throughId === id).map((o) => o.id),
      ...(slope ? { tapes: { clear: clearOnSlope(m, slope, c.footprint, new Set([id])), moves: Math.abs(slope.d.x) > 0.5 ? [{ param: 'x', axis: { x: 1, z: 0 }, per: Math.cos(Math.atan(slope.tan)) }, { param: 'z', axis: { x: 0, z: 1 } }] : [{ param: 'x', axis: { x: 1, z: 0 } }, { param: 'z', axis: { x: 0, z: 1 }, per: Math.cos(Math.atan(slope.tan)) }] } } : {}),
    }
  },
  apply: (m, asked, values) => apply(m, m.roofOpenings.find((o) => o.id === asked)?.throughId ?? asked, values),
  remove(m, asked) {
    const id = m.roofOpenings.find((o) => o.id === asked)?.throughId ?? asked
    let out = dropRoofOpenings(m, m.roofOpenings.filter((o) => o.throughId === id).map((o) => o.id))
    out = drop(out, 'chimneys', [id])
    return settle({
      ...out,
      relationships: out.relationships.filter((r) => r.from !== id && r.to !== id),
      constraints: out.constraints.map((c) => ({ ...c, targetIds: c.targetIds.filter((t) => t !== id) })).filter((c) => c.targetIds.length > 0),
      assemblies: out.assemblies.map((a) => (a.kind === 'ROOF' && a.chimneyIds.includes(id) ? { ...a, chimneyIds: a.chimneyIds.filter((x) => x !== id) } : a)),
    })
  },
  duplicate(m, asked, at) {
    const id = m.roofOpenings.find((o) => o.id === asked)?.throughId ?? asked
    const c = m.chimneys.find((x) => x.id === id)
    if (!c) return refuse('NOT_EDITABLE', id)
    const p = rectCentre(c.footprint)
    const [w, d] = [c.footprint.maxX - c.footprint.minX, c.footprint.maxZ - c.footprint.minZ]
    const spots = at ? [at] : [1, -1].flatMap((k) => [1.2, 1.8, 2.6].flatMap((s) => [{ x: p.x, z: p.z + k * (d / 2 + s) }, { x: p.x + k * (w / 2 + s), z: p.z }]))
    for (const s of spots) {
      const made = build(m, s, { width: w, depth: d, like: c })
      if (made.ok) return made
    }
    return refuse('NO_ROOM', id)
  },
})

function build(m: Model, at: { x: number; z: number }, o: { width: number; depth: number; height?: number; like?: Chimney }): EditResult {
  const footprint = rectOf(at.x, at.z, o.width, o.depth)
  const [hit] = against(m, footprint)
  if (hit) return refuse('OVERLAPS', hit)
  const list = covers(m)
  const top = topOver(list, at)
  if (top === undefined) return refuse('OUTSIDE_HOST')
  const level = [...m.levels].sort((a, b) => a.elevation - b.elevation)[0]
  if (!level) return refuse('INVALID_MODEL')
  const out0 = o.like ? topOver(list, rectCentre(o.like.footprint)) : undefined
  // as far out as the stack it repeats, else over the ridge near it as a stack is built
  const ridge = Math.max(...list.filter((c) => c.covers(at)).flatMap((c) => c.outline.map((q) => c.topAt(q))))
  const y1 = o.like && out0 !== undefined ? top + elevationOf(m, o.like.levelId) + o.like.baseOffset + o.like.height - out0 : Math.min(ridge + 0.3, top + 1.6)
  const pattern = o.like ?? m.chimneys[0]
  const id = freshId(m, 'chimney')
  let out = m
  let materialId = pattern?.materialId
  if (!materialId) {
    materialId = freshId(m, 'material')
    out = { ...m, materials: [...m.materials, { id: materialId, name: 'Chimney', color: '#8a8580', finishClass: 'RENDER' as const }] }
  }
  const side = Math.min(o.width, o.depth)
  const chimney: Chimney = { id, levelId: level.id, footprint, baseOffset: 0, height: o.height ?? Math.max(y1, top + 0.6) - level.elevation, materialId, crown: { ...CHIMNEY_CROWN_DEFAULT, flue: Math.min(CHIMNEY_CROWN_DEFAULT.flue, Math.round(side * 0.45 * 1000) / 1000) } }
  return settle(recutChimney(put(out, 'chimneys', chimney), id), { select: id })
}

export const CHIMNEY_ADDITION: Addition = {
  code: 'CHIMNEY',
  fits: (m, host) => host !== null && (m.roofs.some((r) => r.id === host) || m.roofPlanes.some((p) => p.id === host) || m.assemblies.some((a) => a.id === host && a.kind === 'ROOF')),
  add(m, edit) {
    const size = { width: num(edit.values, 'width', 0.6), depth: num(edit.values, 'depth', 0.6), ...(typeof edit.values?.height === 'number' ? { height: edit.values.height } : {}) }
    const to = drawn(m, edit.at, edit.at.y, [{ x: 1, z: 0 }, { x: 0, z: 1 }], size.width / 2)
    let last = refuse('NO_ROOM', edit.host)
    for (const [dx, dz] of [[0, 0], [0.5, 0], [-0.5, 0], [0, 0.5], [0, -0.5], [1, 0], [-1, 0], [0, 1], [0, -1]]) {
      const made = build(m, { x: to.x + dx, z: to.z + dz }, size)
      if (made.ok) return made
      last = refuse(made.refusal.code, edit.host)
    }
    return last
  },
}
