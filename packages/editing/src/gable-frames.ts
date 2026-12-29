/**
 * The frame that edges a gable: which of its legs it has, how wide they are and how far their feet stand out, its colour
 * and what it is faced with. Its height and its rakes are the roof's, its place the gable wall's, so those are changed
 * there; the balcony and the facade between its legs keep reaching from leg to leg.
 */
import type { WallPanel } from '@buildapp/model'
import { groundAt } from './carried.js'
import type { KindEditor } from './editor.js'
import { heightAt, partsOf, SIDES, withLegs, type FrameLegs, type Leg, type Side } from './frame-legs.js'
import { roofFails } from './roof-carry.js'
import { betweenLegs } from './roof-frames.js'
import { add2, at3, editorOf, elevationOf, lookParams, num, paint, put, r6, refuse, settle, sub2, unit2, type Model } from './roof-kit.js'

const frameOf = (m: Model, id: string): WallPanel | undefined => m.wallPanels.find((p) => p.id === id && p.role === 'GABLE_FRAME')

/** Seen from in front of the gable, the end the panel starts at is on the right. */
const SEEN = { LEFT: 'end', RIGHT: 'start' } as const
const FOOT = { end: 'footLeft', start: 'footRight' } as const
const FOOT_MOST = 3
const standing = (l: FrameLegs): string => (l.start && l.end ? 'BOTH' : l.end ? 'LEFT' : l.start ? 'RIGHT' : 'NONE')

/** What the foot of this leg stands on, from the panel's level. */
function baseUnder(m: Model, p: WallPanel, L: number, side: Side, leg: Leg, from: number): number {
  const y = elevationOf(m, p.levelId)
  const u = unit2(sub2(p.end, p.start))
  const start = add2(p.start, u, partsOf(p).legs.start?.out ?? 0)
  const at = add2(add2(start, u, side === 'end' ? L + leg.out - leg.width / 2 : leg.width / 2 - leg.out), { x: -u.z, z: u.x }, p.thickness / 2)
  return r6(groundAt(m, at, y + from + 0.6) - y)
}

export const GABLE_FRAME_EDITOR = editorOf({
  takes: (m, id) => frameOf(m, id) !== undefined,
  describe(m, id) {
    const p = frameOf(m, id)
    if (!p) return null
    const { legs, L } = partsOf(p)
    const u = unit2(sub2(p.end, p.start))
    const y = elevationOf(m, p.levelId)
    const start = add2(p.start, u, legs.start?.out ?? 0)
    const width = (legs.start ?? legs.end)?.width
    const sides = SIDES.flatMap((side) => {
      const leg = legs[side]
      if (!leg) return []
      const away = side === 'end' ? u : { x: -u.x, z: -u.z }
      const outer = side === 'end' ? add2(start, u, L) : start
      return [{ side, leg, away, outer }]
    })
    return {
      kind: 'GABLE_FRAME',
      name: null,
      numbers: [
        ...(width === undefined ? [] : [{ key: 'width', group: 'SIZE' as const, type: 'LENGTH' as const, value: width, lo: Math.min(width, 0.2), hi: Math.max(width, 1.5) }]),
        ...sides.map(({ side, leg }) => ({ key: FOOT[side], group: 'SHAPE' as const, type: 'LENGTH' as const, value: leg.out, lo: 0, hi: Math.max(FOOT_MOST, leg.out), snaps: [{ value: 0, code: 'RIGHT_ANGLE' as const }] })),
      ],
      others: [{ key: 'legs', group: 'SHAPE', type: 'CHOICE', value: standing(legs), options: ['BOTH', 'LEFT', 'RIGHT', 'NONE'] }, ...lookParams(m, p.materialId, ['RENDER', 'TIMBER_VERTICAL', 'CONCRETE', 'STONE', 'BRICK', 'METAL'])],
      handles: sides.flatMap(({ side, leg, away, outer }) => {
        const head = heightAt(partsOf(p).under, side === 'end' ? L - leg.width : leg.width)
        const inner = add2(outer, away, leg.out / 2 - leg.width)
        return [
          { key: `leg-${side}`, shape: 'SIDE' as const, at: at3(inner, y + (leg.base + head) / 2), axes: [{ param: 'width', axis: at3({ x: -away.x, z: -away.z }, 0) }] },
          // its foot taken hold of: it leans out from under the roof, and stays cut to the ground
          { key: FOOT[side], shape: 'CORNER' as const, at: at3(add2(outer, away, leg.out), y + leg.base), axes: [{ param: FOOT[side], axis: at3(away, 0) }] },
        ]
      }),
    }
  },
  apply(m, id, values) {
    const p = frameOf(m, id)
    if (!p) return refuse('NOT_EDITABLE', id)
    const parts = partsOf(p)
    let out = m
    if (['width', 'legs', 'footLeft', 'footRight'].some((k) => k in values)) {
      const stands = typeof values.legs === 'string' ? values.legs : standing(parts.legs)
      const like = parts.legs.start ?? parts.legs.end
      const one = (side: Side): Leg | null => {
        if (stands === 'NONE' || (stands !== 'BOTH' && SEEN[stands as 'LEFT'] !== side)) return null
        const was = parts.legs[side]
        // both legs grow by as much: two that were not quite alike stay so
        const leg: Leg = { width: ((was ?? like)?.width ?? 0.4) + num(values, 'width', like?.width ?? 0) - (like?.width ?? 0), out: num(values, FOOT[side], was?.out ?? 0), base: was?.base ?? 0 }
        // a leg that stood on the ground stands on what is under it where it is put
        if (!was) return { ...leg, base: baseUnder(m, p, parts.L, side, leg, 0) }
        return Math.abs(leg.out - was.out) > 1e-6 && Math.abs(baseUnder(m, p, parts.L, side, was, was.base) - was.base) < 0.05 ? { ...leg, base: baseUnder(m, p, parts.L, side, leg, was.base) } : leg
      }
      const legs = { start: one('start'), end: one('end') }
      const next = withLegs(p, parts, legs)
      if (!next || SIDES.some((s) => legs[s] && legs[s].width < 0.15)) return refuse('TOO_SMALL', id)
      out = betweenLegs(m, put(out, 'wallPanels', next))
      const fails = roofFails(m, out)
      if (fails) return { ok: false, refusal: fails }
    }
    return settle(paint(out, 'wallPanels', [id], values))
  },
})

/** The caps along a flat roof's parapet are the roof: whoever taps one has the roof in hand. */
export function trimOf(roof: KindEditor): KindEditor {
  const host = (m: Model, id: string): string | null => {
    const s = m.linearSolids.find((x) => x.id === id && (x.role === 'COPING' || x.role === 'FASCIA' || x.role === 'VERGE_BOARD'))
    const at = s?.hostId ? (m.roofEdges.find((e) => e.id === s.hostId)?.planeIds[0] ?? s.hostId) : undefined
    return at !== undefined && roof.takes(m, at) ? at : null
  }
  return {
    takes: (m, id) => host(m, id) !== null,
    sheet: (m, id) => { const h = host(m, id); return h ? roof.sheet(m, h) : null },
    set: (m, id, values) => { const h = host(m, id); return h ? roof.set(m, h, values) : refuse('NOT_EDITABLE', id) },
  }
}
