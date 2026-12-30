/** Rooflights: moved along the roof and up and down it, made larger and smaller, added, doubled, mirrored, taken away; the hole in the roof is theirs. */
import { rectToPolygon, type PlanRect, type RoofOpening, type Rooflight, type Vec2 } from '@buildapp/model'
import type { Addition, EditResult, Values } from './editor.js'
import { freshId } from './ids.js'
import { dormerOf, grazes, inTheWay, planeAt } from './dormers.js'
import { dropRoofOpenings, hostFor, putRoofOpening, rectCentre } from './roof-carry.js'
import { clearOnSlope, middleLine, onSlope, rectOnSlope, slopeAt, slopeMoves, type OnSlope, type Slope } from './slope.js'
import { add2, at3, clamp, dot2, drop, editorOf, num, put, refuse, settle, drawn, type Model, type Snap } from './roof-kit.js'

const STANDARD = { width: 0.78, length: 1.18 }

type Light = { opening: RoofOpening; unit?: Rooflight; slope: Slope; on: OnSlope; cos: number }

function lightOf(m: Model, id: string): Light | null {
  const unit = m.rooflights.find((r) => r.id === id || r.roofOpeningId === id)
  const opening = m.roofOpenings.find((o) => o.id === (unit?.roofOpeningId ?? id) && o.kind === 'ROOFLIGHT')
  const slope = opening && !opening.outline ? slopeAt(m, opening.roofId, rectCentre(opening.footprint)) : null
  return opening && slope ? { opening, ...(unit ? { unit } : {}), slope, on: onSlope(slope, opening.footprint), cos: Math.cos(Math.atan(slope.tan)) } : null
}

/** The opening on [footprint]: wholly on its slope, clear of everything else that comes through the roof there. */
function stands(m: Model, o: RoofOpening, was?: PlanRect): EditResult | null {
  if (hostFor(m, o.footprint, [o.roofId], 0.02) === undefined) return refuse('OUTSIDE_HOST', o.id)
  const already = was ? inTheWay(m, rectToPolygon(was), o.roofId, o.id) : new Set<string>()
  for (const id of inTheWay(m, rectToPolygon(o.footprint), o.roofId, o.id)) if (!already.has(id) && !grazes(m, id, rectToPolygon(o.footprint), false)) return refuse('OVERLAPS', id)
  return null
}

/** The mirror of another across the slope's middle, half way between two, as wide or as high up as another. */
function snaps(m: Model, l: Pick<Light, 'slope' | 'on' | 'cos'>, own?: string): Record<'offset' | 'push' | 'width' | 'height', Snap[]> {
  const { slope, on } = l
  const others = m.roofOpenings.filter((o) => o.kind === 'ROOFLIGHT' && o.id !== own && o.roofId === slope.hostId).map((o) => ({ id: o.id, ...onSlope(slope, o.footprint) })).filter((o) => o.push > -0.01)
  const span = slope.s1 - slope.s0
  const mids = others.map((o) => o.offset + o.width / 2).sort((a, b) => a - b)
  const at = (c: number): number => c - on.width / 2
  return {
    offset: [{ value: at(span / 2), code: 'SYMMETRIC', target: slope.hostId, line: middleLine(slope) }, ...others.map((o): Snap => ({ value: at(span - o.offset - o.width / 2), code: 'SYMMETRIC', target: o.id })), ...others.map((o): Snap => ({ value: at(o.offset + o.width / 2), code: 'CENTRE', target: o.id })), ...mids.slice(1).map((c, i): Snap => ({ value: at((c + mids[i]) / 2), code: 'EQUAL_SPACING' })), ...(mids.length > 1 ? [{ value: at(2 * mids[mids.length - 1] - mids[mids.length - 2]), code: 'EQUAL_SPACING' as const }, { value: at(2 * mids[0] - mids[1]), code: 'EQUAL_SPACING' as const }] : [])],
    push: others.flatMap((o): Snap[] => [{ value: o.push, code: 'SAME_HEIGHT', target: o.id }, { value: o.push + o.deep - on.deep, code: 'SAME_HEIGHT', target: o.id }]),
    width: others.map((o) => ({ value: o.width, code: 'SAME_SIZE', target: o.id })),
    height: others.map((o) => ({ value: o.deep / l.cos, code: 'SAME_SIZE', target: o.id })),
  }
}

function place(m: Model, l: Light, on: OnSlope): EditResult {
  const next = { ...l.opening, footprint: rectOnSlope(l.slope, on) }
  return stands(m, next, l.opening.footprint) ?? settle(put(m, 'roofOpenings', next))
}

function apply(m: Model, id: string, values: Values): EditResult {
  const l = lightOf(m, id)
  if (!l) return refuse('NOT_EDITABLE', id)
  // each side by itself: what is over from it stays
  const [start, end, top, bottom] = ['offsetStart', 'offsetEnd', 'offsetTop', 'offsetBottom'].map((k) => num(values, k, 0))
  const width = num(values, 'width', l.on.width) + start + end
  const deep = (num(values, 'height', l.on.deep / l.cos) + top + bottom) * l.cos
  if (width < 0.3 || deep / l.cos < 0.3) return refuse('TOO_SMALL', id)
  const on = { width, deep, offset: num(values, 'offset', l.on.offset - (width - start - end - l.on.width) / 2) - start, push: num(values, 'push', l.on.push - (deep - (top + bottom) * l.cos - l.on.deep) / 2) - bottom * l.cos }
  const moved = place(m, l, on)
  if (!moved.ok || typeof values.operation !== 'string' || !l.unit) return moved
  const unit = moved.model.rooflights.find((r) => r.id === l.unit?.id) as Rooflight
  return settle(put(moved.model, 'rooflights', { ...unit, module: { ...unit.module, type: 'ROOFLIGHT' as const, rooflight: values.operation as 'CENTRE_PIVOT' | 'TOP_HUNG' } }))
}

export const ROOFLIGHT_EDITOR = editorOf({
  takes: (m, id) => lightOf(m, id) !== null,
  describe(m, id) {
    const l = lightOf(m, id)
    if (!l) return null
    const { slope, on } = l
    const c = rectCentre(l.opening.footprint)
    const at = (p: Vec2) => at3(p, slope.topAt(p))
    const s = snaps(m, l, l.opening.id)
    const span = slope.s1 - slope.s0
    // a finger draws a rooflight on the slope, so up means up the slope
    const up = { x: -slope.d.x * l.cos, y: slope.tan * l.cos, z: -slope.d.z * l.cos }
    return {
      kind: 'ROOFLIGHT',
      name: l.unit?.name ?? l.opening.name ?? null,
      numbers: [
        { key: 'width', group: 'SIZE', type: 'LENGTH', value: on.width, lo: Math.min(on.width, 0.45), hi: Math.max(on.width, 3), snaps: s.width },
        { key: 'height', group: 'SIZE', type: 'LENGTH', value: on.deep / l.cos, lo: Math.min(on.deep / l.cos, 0.45), hi: Math.max(on.deep / l.cos, 3), snaps: s.height },
        { key: 'offset', group: 'PLACE', type: 'LENGTH', value: on.offset, lo: 0, hi: span - on.width, snaps: s.offset },
        { key: 'push', group: 'PLACE', type: 'LENGTH', value: on.push, lo: 0, hi: slope.run - on.deep, snaps: s.push },
        ...(['offsetStart', 'offsetEnd', 'offsetTop', 'offsetBottom'] as const).map((key) => { const size = key === 'offsetStart' || key === 'offsetEnd' ? on.width : on.deep / l.cos; return { key, group: 'PLACE' as const, type: 'LENGTH' as const, value: 0, lo: Math.min(0, 0.45 - size), hi: Math.max(0, 3 - size) } }),
      ],
      others: l.unit ? [{ key: 'operation', group: 'MODULE', type: 'CHOICE', value: l.unit.module?.rooflight ?? 'CENTRE_PIVOT', options: ['CENTRE_PIVOT', 'TOP_HUNG'] }] : [],
      handles: [
        { key: 'move', shape: 'MOVE', at: at(c), axes: [{ param: 'offset', axis: at3(slope.u, 0), lines: { edges: [at(add2(c, slope.u, -on.width / 2)), at(add2(c, slope.u, on.width / 2))], middle: at(c) } }, { param: 'push', axis: up, perMetre: l.cos, lines: { way: at3({ x: -slope.d.x, z: -slope.d.z }, 0) } }] },
        { key: 'left', shape: 'SIDE', at: at(add2(c, slope.u, -on.width / 2)), axes: [{ param: 'offsetStart', axis: at3({ x: -slope.u.x, z: -slope.u.z }, 0), lines: { edges: [at(add2(c, slope.u, -on.width / 2))] } }] },
        { key: 'right', shape: 'SIDE', at: at(add2(c, slope.u, on.width / 2)), axes: [{ param: 'offsetEnd', axis: at3(slope.u, 0), lines: { edges: [at(add2(c, slope.u, on.width / 2))] } }] },
        { key: 'top', shape: 'SIDE', at: at(add2(c, slope.d, -on.deep / 2)), axes: [{ param: 'offsetTop', axis: up }] },
        { key: 'bottom', shape: 'SIDE', at: at(add2(c, slope.d, on.deep / 2)), axes: [{ param: 'offsetBottom', axis: { x: -up.x, y: -up.y, z: -up.z } }] },
      ],
      actions: ['REMOVE', 'DUPLICATE', 'MIRROR'],
      skip: [l.opening.id, slope.hostId, ...(l.unit ? [l.unit.id] : [])],
      plane: { at: at(c), n: at3(slope.d, 0), within: slope.run + 1.5 },
      tapes: { clear: clearOnSlope(m, slope, l.opening.footprint, new Set([l.opening.id])), moves: slopeMoves(slope, 'offset', 'push') },
    }
  },
  apply,
  remove(m, id) {
    const l = lightOf(m, id)
    if (!l) return refuse('UNKNOWN_TARGET', id)
    return settle(dropRoofOpenings(drop(m, 'rooflights', m.rooflights.filter((r) => r.roofOpeningId === l.opening.id).map((r) => r.id)), [l.opening.id]))
  },
  duplicate(m, id, at) {
    const l = lightOf(m, id)
    if (!l) return refuse('NOT_EDITABLE', id)
    const step = l.on.width + 0.5
    const offsets = at ? [dot2(at, l.slope.u) - l.slope.s0 - l.on.width / 2] : [1, -1, 2, -2, 3, -3].map((k) => l.on.offset + k * step)
    let last = refuse('NO_ROOM', id)
    for (const offset of offsets) {
      const made = build(m, l.slope, { ...l.on, offset }, l)
      if (made.ok) return made
      last = refuse(made.refusal.code === 'OVERLAPS' ? 'NO_ROOM' : made.refusal.code, id)
    }
    return last
  },
  mirror(m, id) {
    const l = lightOf(m, id)
    if (!l) return refuse('NOT_EDITABLE', id)
    const offset = l.slope.s1 - l.slope.s0 - l.on.offset - l.on.width
    return Math.abs(offset - l.on.offset) < 0.005 ? refuse('NOTHING_CHANGED', id) : place(m, l, { ...l.on, offset })
  },
})

function build(m: Model, slope: Slope, on: OnSlope, like?: Pick<Light, 'opening' | 'unit'>): EditResult {
  const id = freshId(m, 'rooflight')
  const openingId = freshId(m, 'roofOpening')
  // a roof stated whole cuts square to its slope, a plane plumb
  const square = m.roofs.some((r) => r.id === slope.hostId)
  const opening: RoofOpening = { id: openingId, roofId: slope.hostId, kind: 'ROOFLIGHT', footprint: rectOnSlope(slope, on), ...(square ? { cut: 'NORMAL_TO_ROOF' as const } : {}) }
  const bad = stands(m, opening)
  if (bad) return bad
  const pattern = like?.unit ?? m.rooflights[0]
  const glass = pattern?.materialId ?? m.windows.find((w) => w.materialId)?.materialId ?? m.materials.find((x) => (x.opacity ?? 1) < 1)?.id
  const unit: Rooflight = { id, roofOpeningId: openingId, frameWidth: 0.07, glassThickness: 0.024, module: { type: 'ROOFLIGHT', rooflight: pattern?.module?.rooflight ?? 'CENTRE_PIVOT' }, ...(glass ? { materialId: glass } : {}) }
  return settle(put(putRoofOpening(m, opening), 'rooflights', unit), { select: id })
}

/** The plane, or the whole roof, that takes a rooflight under the finger. */
function hostAt(m: Model, host: string | undefined, at: Vec2 & { y?: number }): string | undefined {
  return m.roofs.some((r) => r.id === host) ? host : planeAt(m, host, at)?.id
}

export const ROOFLIGHT_ADDITION: Addition = {
  code: 'ROOFLIGHT',
  fits(m, host) {
    if (host === null || dormerOf(m, host)) return false
    if (m.roofs.some((r) => r.id === host && (r.kind === 'GABLE' || r.kind === 'FLAT'))) return true
    return m.roofPlanes.some((p) => p.id === host) || m.assemblies.some((a) => a.id === host && a.kind === 'ROOF')
  },
  add(m, edit) {
    const host = hostAt(m, edit.host, edit.at)
    const slope = host ? slopeAt(m, host, edit.at) : null
    if (!slope) return refuse('UNSUPPORTED_SHAPE', edit.host)
    const cos = Math.cos(Math.atan(slope.tan))
    const to = drawn(m, edit.at, slope.topAt(edit.at), [slope.u], 0, new Set([slope.hostId]))
    const near = m.roofOpenings.filter((o) => o.kind === 'ROOFLIGHT' && o.roofId === slope.hostId).map((o) => onSlope(slope, o.footprint))[0]
    let last = refuse('NO_ROOM', edit.host)
    for (const k of [1, 0.8, 0.65]) {
      const width = num(edit.values, 'width', (near?.width ?? STANDARD.width) * k)
      const deep = num(edit.values, 'height', (near ? near.deep / cos : STANDARD.length) * k) * cos
      const [s, t] = [dot2(to, slope.u) - slope.s0 - width / 2, slope.eave - dot2(edit.at, slope.d) - deep / 2]
      for (const aside of [0, 0.4, -0.4, 0.8, -0.8, 1.3, -1.3]) {
        for (const above of [0, 0.4, -0.4]) {
          const on = { width, deep, offset: clamp(s + aside, 0.15, Math.max(0.15, slope.s1 - slope.s0 - width - 0.15)), push: clamp(t + above, 0.15, Math.max(0.15, slope.run - deep - 0.15)) }
          const made = build(m, slope, on)
          if (made.ok) return made
          if (last.refusal.code === 'NO_ROOM') last = refuse(made.refusal.code, edit.host)
        }
      }
    }
    return last
  },
}
