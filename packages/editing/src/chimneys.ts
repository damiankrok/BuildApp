/**
 * Chimneys: moved, made wider and taller, added and taken away. The hole in the roof goes with the stack, and the stack
 * keeps standing as far out of the roof as it did wherever it is moved to.
 */
import { CHIMNEY_CROWN_DEFAULT, rectToPolygon, roofOpeningOutline, stackCorners, stackOf, type Chimney, type PlanRect, type Vec2 } from '@buildapp/model'
import type { Addition, EditResult, Values } from './editor.js'
import { freshId } from './ids.js'
import { grazes, inTheWay } from './dormers.js'
import { covers, dropRoofOpenings, recutChimney, rectCentre, topOver } from './roof-carry.js'
import { clearOnSlope, slopeOver } from './slope.js'
import { add2, at3, boxLines, dot2, drawn, drop, editorOf, elevationOf, len2, lookParams, num, paint, put, r6, refuse, settle, sub2, unit2, type Finish, type Model, type Snap } from './roof-kit.js'

const FINISHES: readonly Finish[] = ['BRICK', 'RENDER', 'STONE', 'CONCRETE', 'METAL']
/** The least a stack stands out of the roof beside it. */
const LEAST_OUT = 0.3

const rectOf = (x: number, z: number, w: number, d: number): PlanRect => ({ minX: x - w / 2, maxX: x + w / 2, minZ: z - d / 2, maxZ: z + d / 2 })

/** The shortest way out of [b] for [a], both convex; null when they are apart. */
function wayOut(a: readonly Vec2[], b: readonly Vec2[]): { by: Vec2; deep: number } | null {
  let best: { by: Vec2; deep: number } | null = null
  for (const ring of [a, b]) for (let i = 0; i < ring.length; i++) {
    const e = unit2(sub2(ring[(i + 1) % ring.length], ring[i]))
    for (const n of [{ x: e.z, z: -e.x }, { x: -e.z, z: e.x }]) {
      const deep = Math.max(...b.map((p) => dot2(p, n))) - Math.min(...a.map((p) => dot2(p, n)))
      if (deep <= 1e-6) return null
      if (!best || deep < best.deep) best = { by: { x: n.x * deep, z: n.z * deep }, deep }
    }
  }
  return best
}
/** Plans are read to a few centimetres: a stack that touches the stairwell's edge does not stand in it. */
const TOUCHES_M = 0.06

/** What a stack on [r] would run through that it may not: a stair, a dormer, a rooflight, another stack. */
function against(m: Model, r: readonly Vec2[], own?: string): Set<string> {
  const out = new Set<string>()
  for (const s of m.stairs) if ((wayOut(r, rectToPolygon(s.footprint))?.deep ?? 0) > TOUCHES_M) out.add(s.id)
  for (const c of m.chimneys) if (c.id !== own && wayOut(r, stackCorners(c))) out.add(c.id)
  const holes = new Set(m.roofOpenings.map((o) => o.roofId))
  for (const host of holes) for (const id of inTheWay(m, r, host)) if (id !== own && !m.chimneys.some((c) => c.id === id)) out.add(id)
  return out
}

/** The stack on another place or of another size: over the roof as far as before, its flue inside it, its hole with it. */
function stand(m: Model, c: Chimney, next: Chimney): EditResult {
  const list = covers(m)
  const already = against(m, stackCorners(c), c.id)
  const moved = put(m, 'chimneys', next)
  const grazed = (id: string): boolean => {
    const o = m.roofOpenings.find((x) => x.id === id)
    return o !== undefined && grazes(moved, c.id, roofOpeningOutline(o), o.kind === 'DORMER')
  }
  for (const id of against(m, stackCorners(next), c.id)) if (!already.has(id) && !grazed(id)) return refuse('OVERLAPS', id)
  const top = topOver(list, rectCentre(next.footprint))
  const y1 = elevationOf(m, next.levelId) + next.baseOffset + next.height
  if (top !== undefined && y1 < top + LEAST_OUT - 1e-9 && next.height < c.height) return refuse('OUT_OF_RANGE', c.id)
  const side = Math.min(next.footprint.maxX - next.footprint.minX, next.footprint.maxZ - next.footprint.minZ)
  const crown = next.crown ? { ...next.crown, flue: Math.min(Math.max(next.crown.flue, 0.05), Math.round(side * 0.45 * 1000) / 1000) } : undefined
  return settle(recutChimney(put(m, 'chimneys', { ...next, crown }), c.id))
}

/** Its four sides, each taken outwards by itself: along its own width and depth. */
const SIDES = ['edgeMinX', 'edgeMaxX', 'edgeMinZ', 'edgeMaxZ'] as const

/** A stack about a point, turned: a quarter turn only changes its width for its depth. */
function standing(at: Vec2, width: number, depth: number, deg: number): Pick<Chimney, 'footprint' | 'turned'> {
  let [d, w, h] = [deg, width, depth]
  while (d > 90) { d -= 90; [w, h] = [h, w] }
  while (d < -90) { d += 90; [w, h] = [h, w] }
  d = Math.round(d * 10) / 10
  if (Math.abs(d) < 0.05) return { footprint: rectOf(at.x, at.z, w, h) }
  if (Math.abs(d) > 89.95) return { footprint: rectOf(at.x, at.z, h, w) }
  const [c, s] = [Math.cos((d * Math.PI) / 180), Math.abs(Math.sin((d * Math.PI) / 180))]
  return { footprint: rectOf(at.x, at.z, w * c + h * s, w * s + h * c), turned: { deg: d, width: w, depth: h } }
}

/** The most a stack goes aside for its corners to clear what it stands beside. */
const ASIDE_M = 0.35

/** Where a stack turned about [at] stands: a little aside when its corners would come into a stair or a stack it stood beside. */
function clearOf(m: Model, c: Chimney, at: Vec2, width: number, depth: number, deg: number): Vec2 {
  const beside = [...m.stairs.map((s) => ({ ring: rectToPolygon(s.footprint), least: TOUCHES_M })), ...m.chimneys.filter((o) => o.id !== c.id).map((o) => ({ ring: stackCorners(o), least: 0 }))]
    .filter((o) => (wayOut(stackCorners(c), o.ring)?.deep ?? 0) <= o.least)
  let p = at
  for (let k = 0; k < 4; k++) {
    const hit = beside.map((o) => ({ o, out: wayOut(stackCorners(standing(p, width, depth, deg)), o.ring) })).find((x) => x.out !== null && x.out.deep > x.o.least)
    if (!hit?.out) return p
    const go = (hit.out.deep - hit.o.least + 1e-3) / hit.out.deep
    p = { x: r6(p.x + hit.out.by.x * go), z: r6(p.z + hit.out.by.z * go) }
    if (len2(sub2(p, at)) > ASIDE_M) return at
  }
  return at
}

function apply(m: Model, id: string, values: Values): EditResult {
  const c = m.chimneys.find((x) => x.id === id)
  if (!c) return refuse('NOT_EDITABLE', id)
  const at = rectCentre(c.footprint)
  const now = stackOf(c)
  // each side by itself: the one across from it stays
  const [x0, x1, z0, z1] = SIDES.map((k) => num(values, k, 0))
  const width = num(values, 'width', now.width) + x0 + x1
  const depth = num(values, 'depth', now.depth) + z0 + z1
  if (Math.min(width, depth) < Math.min(0.2, now.width, now.depth)) return refuse('TOO_SMALL', id)
  const mid = add2(add2({ x: num(values, 'x', at.x), z: num(values, 'z', at.z) }, now.u, (x1 - x0) / 2), now.v, (z1 - z0) / 2)
  const turn = num(values, 'rotation', c.turned?.deg ?? 0)
  const { footprint, turned } = standing('rotation' in values ? clearOf(m, c, mid, width, depth, turn) : mid, width, depth, turn)
  let height = num(values, 'height', c.height)
  if (!('height' in values)) {
    const list = covers(m)
    const [a, b] = [topOver(list, at), topOver(list, rectCentre(footprint))]
    if (a !== undefined && b !== undefined) height += b - a
  }
  let out = m
  if (['x', 'z', 'width', 'depth', 'height', 'rotation', ...SIDES].some((k) => k in values)) {
    const { turned: _, ...plain } = c
    const done = stand(m, c, { ...plain, footprint, height, ...(turned ? { turned } : {}) })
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
    const { u, v, width: w, depth: d } = stackOf(c)
    const y0 = elevationOf(m, c.levelId) + c.baseOffset
    const top = topOver(covers(m), at)
    const around = reachOf(m)
    const lines = boxLines(c.footprint, top ?? y0 + c.height)
    const slope = slopeOver(m, at)
    const sizes = (k: 'X' | 'Z'): Snap[] => m.chimneys.filter((x) => x.id !== id).map((x) => ({ value: stackOf(x)[k === 'X' ? 'width' : 'depth'], code: 'SAME_SIZE', target: x.id }))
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
        ...SIDES.map((key) => { const size = key.endsWith('X') ? w : d; return { key, group: 'SIZE' as const, type: 'LENGTH' as const, value: 0, lo: Math.min(0, 0.3 - size), hi: Math.max(0, 2.5 - size) } }),
        { key: 'rotation', group: 'PLACE', type: 'ANGLE', value: c.turned?.deg ?? 0, lo: -90, hi: 90, step: 1, snaps: [{ value: 0, code: 'RIGHT_ANGLE' }] },
      ],
      others: lookParams(m, c.materialId, FINISHES),
      handles: [
        { key: 'move', shape: 'MOVE', at: at3(at, middle), axes: [{ param: 'x', axis: { x: 1, y: 0, z: 0 }, lines: lines.x }, { param: 'z', axis: { x: 0, y: 0, z: 1 }, lines: lines.z }] },
        { key: 'top', shape: 'TOP', at: at3(at, hold), axes: [{ param: 'height', axis: { x: 0, y: 1, z: 0 }, lines: { edges: [at3(at, y0 + c.height)] } }] },
        ...([['edgeMinX', u, -1, w], ['edgeMaxX', u, 1, w], ['edgeMinZ', v, -1, d], ['edgeMaxZ', v, 1, d]] as const).map(([key, way, k, size]) => {
          const out = { x: way.x * k + 0, z: way.z * k + 0 }
          const p = add2(at, out, size / 2)
          return { key, shape: 'SIDE' as const, at: at3(p, middle), axes: [{ param: key, axis: at3(out, 0), lines: { edges: [at3(p, middle)] } }] }
        }),
        { key: 'turn', shape: 'TURN', at: at3(at, middle), axes: [{ param: 'rotation', axis: { x: 0, y: -1, z: 0 }, perMetre: 1 }] },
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
  const [hit] = against(m, rectToPolygon(footprint))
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
  const chimney: Chimney = { id, levelId: level.id, footprint, ...(o.like?.turned ? { turned: o.like.turned } : {}), baseOffset: 0, height: o.height ?? Math.max(y1, top + 0.6) - level.elevation, materialId, crown: { ...CHIMNEY_CROWN_DEFAULT, flue: Math.min(CHIMNEY_CROWN_DEFAULT.flue, Math.round(side * 0.45 * 1000) / 1000) } }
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
