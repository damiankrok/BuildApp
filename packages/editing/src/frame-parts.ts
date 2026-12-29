/**
 * The legs of a gable frame as walls of their own: each is taken in hand by itself (`leg:<side>:<frame>`), made wider,
 * lower, taken away, or carried further out than the frame, up to where the balcony between them ends. What stands out
 * past the frame's face is a panel hosted on it; it is made again from the leg whenever the frame changes.
 */
import type { WallPanel } from '@buildapp/model'
import type { KindEditor } from './editor.js'
import type { Vec3 } from './protocol.js'
import { heightAt, partsOf, withLegs, SIDES, type Leg, type Side } from './frame-legs.js'
import { roofFails } from './roof-carry.js'
import { betweenLegs } from './roof-frames.js'
import { add2, at3, dot2, drop, editorOf, elevationOf, len2, lookParams, num, paint, put, r6, refuse, settle, sub2, unit2, type Finish, type Model, type NumberSpec, type Snap } from './roof-kit.js'

export const FRAME_FINISHES: readonly Finish[] = ['RENDER', 'TIMBER_VERTICAL', 'CONCRETE', 'STONE', 'BRICK', 'METAL']
const LEG_ID = /^leg:(start|end):/
/** A wall longer than this in front of a house is another wall. */
const FURTHEST_M = 6
const LEAST_REACH_M = 0.05

export const legId = (frame: string, side: Side): string => `leg:${side}:${frame}`
export const frameOf = (m: Model, id: string): WallPanel | undefined => m.wallPanels.find((p) => p.id === id && p.role === 'GABLE_FRAME')
const reachId = (frame: string, side: Side): string => `${frame}:reach-${side}`
export const reachOfLeg = (m: Model, frame: string, side: Side): WallPanel | undefined => m.wallPanels.find((p) => p.id === reachId(frame, side))
export const reachesOf = (m: Model, frame: string): string[] => SIDES.map((s) => reachId(frame, s)).filter((id) => m.wallPanels.some((p) => p.id === id))

/** The leg [id] speaks of: by its own name, or the panel it stands out with. */
function legOf(m: Model, id: string): { frame: WallPanel; side: Side; leg: Leg } | null {
  const named = LEG_ID.exec(id)
  const side = (named?.[1] ?? /:reach-(start|end)$/.exec(id)?.[1]) as Side | undefined
  const frame = side && frameOf(m, named ? id.slice(named[0].length) : id.slice(0, id.lastIndexOf(':reach-')))
  const leg = frame && partsOf(frame).legs[side as Side]
  return frame && leg ? { frame, side: side as Side, leg } : null
}

/** How the frame lies on the plan: along its face, out of the house, and where its band begins. */
function lie(p: WallPanel) {
  const u = unit2(sub2(p.end, p.start))
  return { u, n: { x: u.z, z: -u.x }, start: add2(p.start, u, partsOf(p).legs.start?.out ?? 0) }
}

/** The panel in front of a leg, [length] metres out from the frame's face; its outer side runs on from the leg's. */
function reachPanel(p: WallPanel, side: Side, leg: Leg, length: number, height: number, like?: WallPanel): WallPanel {
  const { L } = partsOf(p)
  const { u, n, start } = lie(p)
  const outer = add2(start, u, side === 'end' ? L : 0)
  const far = add2(outer, n, length)
  // the outward side is on the right of the way from start to end
  const [a, b] = side === 'end' ? [far, outer] : [outer, far]
  const run = [{ u: 0, y: leg.base }, { u: r6(length), y: leg.base }]
  return { ...(like ?? { evidence: p.evidence }), id: reachId(p.id, side), levelId: p.levelId, role: 'SCREEN', start: a, end: b, thickness: leg.width, bottom: run, top: run.map((q) => ({ ...q, y: r6(leg.base + height) })), hostId: p.id, ...(p.materialId ? { materialId: p.materialId } : {}) } as WallPanel
}

const lengthOf = (p: WallPanel | undefined): number => (p ? len2(sub2(p.end, p.start)) : 0)
/** As high as the leg is at its outer edge, where the roof comes down to it. */
const tallest = (p: WallPanel, side: Side, leg: Leg): number => {
  const { top, L } = partsOf(p)
  return r6(Math.min(heightAt(top, side === 'end' ? L : 0), heightAt(top, side === 'end' ? L - leg.width : leg.width)) - leg.base)
}

/** What stands out past the legs, put again where the legs now are; it goes with a leg that went, or began to lean. */
export function reachesFollowed(m: Model): Model {
  let out = m
  for (const r of m.wallPanels) {
    if (r.role !== 'SCREEN' || !/:reach-(start|end)$/.test(r.id)) continue
    const of = legOf(out, r.id)
    if (!of || of.leg.out > 1e-6) {
      out = drop(out, 'wallPanels', [r.id])
      continue
    }
    const height = Math.min(r.top[0].y - r.bottom[0].y, tallest(of.frame, of.side, of.leg))
    const next = reachPanel(of.frame, of.side, of.leg, lengthOf(r), height, r)
    if (JSON.stringify(next) !== JSON.stringify(r)) out = put(out, 'wallPanels', next)
  }
  return out
}

/** Which leg of the frame a point is on; null on its band. */
export function legAt(m: Model, id: string, at: { x: number; y: number; z: number }): string | null {
  const p = frameOf(m, id)
  if (!p) return null
  const { legs, L, under } = partsOf(p)
  const { u, start } = lie(p)
  const t = dot2(sub2(at, start), u)
  const y = at.y - elevationOf(m, p.levelId)
  for (const side of SIDES) {
    const leg = legs[side]
    if (!leg) continue
    const [lo, hi] = side === 'end' ? [L - leg.width, L + leg.out] : [-leg.out, leg.width]
    if (t > lo - 0.02 && t < hi + 0.02 && y < heightAt(under, side === 'end' ? L - leg.width : leg.width) + 0.05) return legId(id, side)
  }
  return null
}

/** The fronts of what lies before the gable: where a leg may well end. */
function fronts(m: Model, p: WallPanel): Snap[] {
  const { u, n } = lie(p)
  const face = dot2(p.start, n)
  const [t0, t1] = [dot2(p.start, u), dot2(p.end, u)]
  const outlines = [
    ...m.balconies.map((b) => ({ id: b.id, at: [{ x: b.footprint.minX, z: b.footprint.minZ }, { x: b.footprint.maxX, z: b.footprint.maxZ }] })),
    ...m.terraces.map((t) => ({ id: t.id, at: [...t.polygon] })),
    ...m.platforms.map((t) => ({ id: t.id, at: [...t.polygon] })),
  ]
  return outlines.flatMap(({ id, at }): Snap[] => {
    const along = at.map((q) => dot2(q, u))
    const out = Math.max(...at.map((q) => dot2(q, n))) - face
    const beside = Math.min(Math.max(...along), t1) - Math.max(Math.min(...along), t0) > 0.3
    return beside && out > -0.02 && out < FURTHEST_M ? [{ value: r6(p.thickness + Math.max(0, out)), code: 'SLAB_EDGE', target: id }] : []
  })
}

/** [frame]: the editor of the whole, which knows what a leg's foot stands on. */
export const frameLegOf = (whole: KindEditor): KindEditor => editorOf({
  takes: (m, id) => legOf(m, id) !== null,
  describe(m, id) {
    const of = legOf(m, id)
    if (!of) return null
    const { frame: p, side, leg } = of
    const { L, under } = partsOf(p)
    const { u, n, start } = lie(p)
    const y = elevationOf(m, p.levelId)
    const away = side === 'end' ? u : { x: -u.x, z: -u.z }
    const outer = add2(start, u, side === 'end' ? L : 0)
    const reach = reachOfLeg(m, p.id, side)
    const out = lengthOf(reach)
    const most = tallest(p, side, leg)
    const height = reach ? reach.top[0].y - reach.bottom[0].y : most
    const depth = p.thickness + out
    const middle = add2(outer, away, -leg.width / 2)
    const upright = leg.out < 1e-6
    const head = heightAt(under, side === 'end' ? L - leg.width : leg.width)
    // the leg as it is seen: its face, and what stands out before it
    const face = (from: number, up: (t: number) => number): Vec3[] => {
      const [t0, t1] = side === 'end' ? [L - leg.width, L] : [0, leg.width]
      const lean = side === 'end' ? leg.out : -leg.out
      const on = (t: number, h: number): Vec3 => at3(add2(add2(start, u, t), n, from), y + h)
      return [on(t0 + lean, leg.base), on(t1 + lean, leg.base), on(t1, up(t1)), on(t0, up(t0))]
    }
    const round = (): Vec3[][] => {
      const own = face(0, () => head)
      if (!reach) return [own]
      const [back, front] = [face(0, () => leg.base + height), face(out, () => leg.base + height)]
      // the box before it, every side looking out, and what is left of its own face above that
      const sides = front.map((p, i) => [front[(i + 1) % 4], p, back[i], back[(i + 1) % 4]])
      return [front, ...sides, ...(own[2].y - back[2].y > 0.01 ? [[back[3], back[2], own[2], own[3]]] : [])]
    }
    const numbers: NumberSpec[] = [
      ...(upright ? [{ key: 'depth', group: 'SIZE' as const, type: 'LENGTH' as const, value: depth, lo: p.thickness, hi: Math.max(depth, p.thickness + FURTHEST_M), snaps: [...fronts(m, p), ...SIDES.filter((s) => s !== side && partsOf(p).legs[s]).map((s): Snap => ({ value: r6(p.thickness + lengthOf(reachOfLeg(m, p.id, s))), code: 'SAME_SIZE' }))], steady: true }] : []),
      { key: 'width', group: 'SIZE', type: 'LENGTH', value: leg.width, lo: Math.min(leg.width, 0.2), hi: Math.max(leg.width, Math.min(4, L - 0.3)), snaps: SIDES.flatMap((s): Snap[] => { const o = partsOf(p).legs[s]; return s !== side && o ? [{ value: o.width, code: 'SAME_SIZE' }] : [] }) },
      ...(reach ? [{ key: 'height', group: 'SIZE' as const, type: 'LENGTH' as const, value: height, lo: Math.min(height, 0.3), hi: Math.max(height, most), snaps: [{ value: most, code: 'SAME_HEIGHT' as const }], steady: true }] : []),
      ...(reach ? [] : [{ key: side === 'end' ? 'footLeft' : 'footRight', group: 'SHAPE' as const, type: 'LENGTH' as const, value: leg.out, lo: 0, hi: Math.max(3, leg.out), snaps: [{ value: 0, code: 'RIGHT_ANGLE' as const }] }]),
    ]
    return {
      kind: 'FRAME_LEG',
      name: null,
      numbers,
      others: lookParams(m, p.materialId, FRAME_FINISHES),
      handles: [
        ...(upright ? [{ key: 'front', shape: 'SIDE' as const, at: at3(add2(middle, n, out), y + leg.base + Math.min(height, head - leg.base) / 2), axes: [{ param: 'depth', axis: at3(n, 0) }] }] : []),
        { key: 'inner', shape: 'SIDE', at: at3(add2(add2(outer, away, leg.out - leg.width), n, out / 2), y + (leg.base + head) / 2), axes: [{ param: 'width', axis: at3({ x: -away.x, z: -away.z }, 0) }] },
        ...(reach ? [{ key: 'top', shape: 'TOP' as const, at: at3(add2(middle, n, out), y + leg.base + height), axes: [{ param: 'height', axis: { x: 0, y: 1, z: 0 } }] }] : []),
        ...(reach ? [] : [{ key: 'foot', shape: 'CORNER' as const, at: at3(add2(outer, away, leg.out), y + leg.base), axes: [{ param: side === 'end' ? 'footLeft' : 'footRight', axis: at3(away, 0) }] }]),
      ],
      actions: ['REMOVE'],
      skip: [p.id, ...reachesOf(m, p.id)],
      outline: round(),
      levelId: p.levelId,
    }
  },
  apply(m, id, values) {
    const of = legOf(m, id)
    if (!of) return refuse('NOT_EDITABLE', id)
    const { frame, side } = of
    let out = m
    const foot = side === 'end' ? 'footLeft' : 'footRight'
    if (foot in values) {
      const done = whole.set(m, frame.id, { [foot]: values[foot] })
      if (!done.ok) return done
      const { [foot]: _, ...rest } = values
      return Object.keys(rest).length > 0 ? this.apply(done.model, id, rest) : done
    }
    if ('width' in values) {
      const parts = partsOf(frame)
      const next = withLegs(frame, parts, { ...parts.legs, [side]: { ...of.leg, width: num(values, 'width', of.leg.width) } })
      if (!next) return refuse('TOO_SMALL', id)
      out = reachesFollowed(betweenLegs(m, put(out, 'wallPanels', next)))
      const fails = roofFails(m, out)
      if (fails) return { ok: false, refusal: fails }
    }
    if ('depth' in values || 'height' in values) {
      const now = legOf(out, id)
      if (!now) return refuse('NOT_EDITABLE', id)
      const was = reachOfLeg(out, frame.id, side)
      const length = num(values, 'depth', now.frame.thickness + lengthOf(was)) - now.frame.thickness
      const height = num(values, 'height', was ? was.top[0].y - was.bottom[0].y : tallest(now.frame, side, now.leg))
      out = length < LEAST_REACH_M ? drop(out, 'wallPanels', [reachId(frame.id, side)]) : put(out, 'wallPanels', reachPanel(now.frame, side, now.leg, length, height, was))
    }
    return settle(paint(out, 'wallPanels', [frame.id, ...reachesOf(out, frame.id)], values))
  },
  remove(m, id) {
    const of = legOf(m, id)
    if (!of) return refuse('NOT_EDITABLE', id)
    const parts = partsOf(of.frame)
    const next = withLegs(of.frame, parts, { ...parts.legs, [of.side]: null })
    return next ? settle(reachesFollowed(betweenLegs(m, put(m, 'wallPanels', next)))) : refuse('NOT_EDITABLE', id)
  },
})
