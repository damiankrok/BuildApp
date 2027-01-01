/**
 * The frame that edges a gable: which of its legs it has, how wide they are and how far their feet stand out, its colour
 * and what it is faced with. Its height and its rakes are the roof's, its place the gable wall's, so those are changed
 * there; the balcony and the facade between its legs keep reaching from leg to leg.
 */
import type { WallPanel } from '@buildapp/model'
import { groundAt } from './carried.js'
import type { KindEditor } from './editor.js'
import { bandOf, withBand, heightAt, partsOf, SIDES, withLegs, type FrameLegs, type Leg, type Side } from './frame-legs.js'
import { roofFails } from './roof-carry.js'
import { betweenLegs } from './roof-frames.js'
import { footReach, FRAME_FINISHES, frameOf, withFeet, reachesFollowed, reachesOf } from './frame-parts.js'
import { DOWN, add2, at3, editorOf, elevationOf, lookParams, num, paint, put, r6, refuse, settle, sub2, unit2, type Model } from './roof-kit.js'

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

/** The roof's edge over the gable, and how far it goes: the frame is as deep as its roof stands out. */
type Over = { key: string; value: number; lo: number; hi: number }
/** Measuring a roof takes a moment: only this one edge of it, once for each house as it stands. */
const measured = new WeakMap<Model, Map<string, Over | null>>()
function overOf(roof: KindEditor, m: Model, p: WallPanel): Over | null {
  let own = measured.get(m)
  if (!own) measured.set(m, (own = new Map()))
  if (!own.has(p.id)) own.set(p.id, overOn(roof, m, p))
  return own.get(p.id) ?? null
}

function overOn(roof: KindEditor, m: Model, p: WallPanel): Over | null {
  const u = unit2(sub2(p.end, p.start))
  const [x, z] = [u.z, -u.x]
  const key = x > 0.999 ? 'overhangMaxX' : x < -0.999 ? 'overhangMinX' : z > 0.999 ? 'overhangMaxZ' : z < -0.999 ? 'overhangMinZ' : null
  const at = key && p.hostId !== undefined && roof.takes(m, p.hostId) ? roof.sheet(m, p.hostId, key)?.params.find((q) => q.key === key) : undefined
  return key && at && typeof at.value === 'number' && at.min !== undefined && at.max !== undefined ? { key, value: at.value, lo: at.min, hi: at.max } : null
}

export const gableFrameOf = (roof: KindEditor): KindEditor => editorOf({
  takes: (m, id) => frameOf(m, id) !== undefined,
  describe(m, id) {
    const p = frameOf(m, id)
    if (!p) return null
    const { legs, L } = partsOf(p)
    const u = unit2(sub2(p.end, p.start))
    const y = elevationOf(m, p.levelId)
    const start = add2(p.start, u, legs.start?.out ?? 0)
    const width = (legs.start ?? legs.end)?.width
    const over = overOf(roof, m, p)
    const deep = (v: number): number => r6(p.thickness + v - (over?.value ?? 0))
    const n = { x: u.z, z: -u.x }
    const face = add2(start, u, L / 2)
    const sides = SIDES.flatMap((side) => {
      const leg = legs[side]
      if (!leg) return []
      const away = side === 'end' ? u : { x: -u.x, z: -u.z }
      const outer = side === 'end' ? add2(start, u, L) : start
      return [{ side, leg, away, outer }]
    })
    const feet = sides.map(({ side, leg }) => footReach(m, p, side, leg))
    const band = bandOf(p)
    // the legs keep a hand under it, and it keeps to the gable
    const thickest = r6(Math.min(1.5, ...sides.map(({ side, leg }) => band.thickness + (heightAt(partsOf(p).under, side === 'end' ? L - leg.width : leg.width) - leg.base - 0.3) * band.cos)))
    return {
      kind: 'GABLE_FRAME',
      name: null,
      numbers: [
        ...(over && deep(over.hi) - Math.max(0.1, deep(over.lo)) > 0.02 ? [{ key: 'depth', group: 'SIZE' as const, type: 'LENGTH' as const, value: p.thickness, lo: Math.min(p.thickness, Math.max(0.1, deep(over.lo))), hi: Math.max(p.thickness, deep(over.hi)), steady: true }] : []),
        ...(width === undefined ? [] : [{ key: 'width', group: 'SIZE' as const, type: 'LENGTH' as const, value: width, lo: Math.min(width, 0.2), hi: Math.max(width, 1.5) }]),
        ...(thickest > band.thickness + 0.005 ? [{ key: 'thickness', group: 'SIZE' as const, type: 'LENGTH' as const, value: band.thickness, lo: Math.min(band.thickness, 0.1), hi: thickest }] : []),
        ...(feet.length > 0 ? [{ key: 'offsetBottom', group: 'PLACE' as const, type: 'LENGTH' as const, value: 0, lo: Math.max(...feet.map((f) => f.lo)), hi: Math.min(...feet.map((f) => f.hi)), snaps: feet.flatMap((f) => f.snaps).filter((s) => s.target !== id) }] : []),
        ...sides.map(({ side, leg }) => ({ key: FOOT[side], group: 'SHAPE' as const, type: 'LENGTH' as const, value: leg.out, lo: 0, hi: Math.max(FOOT_MOST, leg.out), snaps: [{ value: 0, code: 'RIGHT_ANGLE' as const }] })),
      ],
      others: [{ key: 'legs', group: 'SHAPE', type: 'CHOICE', value: standing(legs), options: ['BOTH', 'LEFT', 'RIGHT', 'NONE'] }, ...lookParams(m, p.materialId, FRAME_FINISHES)],
      handles: [...(thickest > band.thickness + 0.005 ? SIDES.map((side) => {
        const b = bandOf(p, side)
        return { key: `band-${side}`, shape: 'SIDE' as const, at: at3(add2(add2(start, u, b.u), n, -p.thickness / 2), y + b.y), axes: [{ param: 'thickness', axis: { x: u.x * b.down.u, y: b.down.y, z: u.z * b.down.u } }] }
      }) : []), ...sides.slice(0, 1).map(({ leg, away, outer }) => ({ key: 'under', shape: 'SIDE' as const, at: at3(add2(add2(outer, away, leg.out - leg.width / 2), n, -p.thickness / 2), y + leg.base), axes: [{ param: 'offsetBottom', axis: DOWN }] })), ...(over ? [{ key: 'front', shape: 'SIDE' as const, at: at3(face, y + (heightAt(partsOf(p).top, L / 2) + heightAt(partsOf(p).under, L / 2)) / 2), axes: [{ param: 'depth', axis: at3(n, 0) }] }] : []), ...sides.flatMap(({ side, leg, away, outer }) => {
        const head = heightAt(partsOf(p).under, side === 'end' ? L - leg.width : leg.width)
        const inner = add2(outer, away, leg.out / 2 - leg.width)
        return [
          { key: `leg-${side}`, shape: 'SIDE' as const, at: at3(inner, y + (leg.base + head) / 2), axes: [{ param: 'width', axis: at3({ x: -away.x, z: -away.z }, 0) }] },
          // its foot taken hold of: it leans out from under the roof, and stays cut to the ground
          { key: FOOT[side], shape: 'CORNER' as const, at: at3(add2(outer, away, leg.out), y + leg.base), axes: [{ param: FOOT[side], axis: at3(away, 0) }] },
        ]
      })],
    }
  },
  apply(before, id, values) {
    let m = before
    let p = frameOf(m, id)
    if (!p) return refuse('NOT_EDITABLE', id)
    if ('depth' in values) {
      const over = overOf(roof, m, p)
      const done = over && p.hostId !== undefined ? roof.set(m, p.hostId, { [over.key]: over.value + num(values, 'depth', p.thickness) - p.thickness }) : refuse('NOT_EDITABLE', id)
      if (!done.ok) return done
      m = reachesFollowed(done.model)
      p = frameOf(m, id)
      if (!p) return refuse('ROOF_WOULD_BREAK', id)
    }
    if ('offsetBottom' in values) {
      const by = num(values, 'offsetBottom', 0)
      const done = withFeet(m, id, { start: by, end: by })
      if ('refusal' in done) return { ok: false, refusal: done.refusal }
      m = done.model
      p = frameOf(m, id)
      if (!p) return refuse('ROOF_WOULD_BREAK', id)
    }
    if ('thickness' in values) {
      const next = withBand(p, num(values, 'thickness', 0))
      if (!next || partsOf(next).under.some((q) => q.y < 0.1) || SIDES.some((s) => { const { legs, under, L } = partsOf(next); const leg = legs[s]; return leg && heightAt(under, s === 'end' ? L - leg.width : leg.width) - leg.base < 0.2 })) return refuse('TOO_SMALL', id)
      m = reachesFollowed(put(m, 'wallPanels', next))
      const fails = roofFails(before, m)
      if (fails) return { ok: false, refusal: fails }
      p = next
    }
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
      out = reachesFollowed(betweenLegs(m, put(out, 'wallPanels', next)))
      const fails = roofFails(m, out)
      if (fails) return { ok: false, refusal: fails }
    }
    return settle(paint(out, 'wallPanels', [id, ...reachesOf(out, id)], values))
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
