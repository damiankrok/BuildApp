/**
 * The frame that edges a gable: how wide its legs are, its colour and what it is faced with. Its height and its rakes are
 * the roof's, its place the gable wall's, so those are changed there; the balcony and the facade between its legs keep
 * reaching from leg to leg.
 */
import type { WallPanel, WallPanelProfilePoint } from '@buildapp/model'
import type { KindEditor } from './editor.js'
import { roofFails } from './roof-carry.js'
import { betweenLegs } from './roof-frames.js'
import { add2, at3, editorOf, elevationOf, len2, lookParams, num, paint, put, r6, refuse, settle, sub2, unit2, type Model } from './roof-kit.js'

/** Indices of the two profile points where a leg's inner face rises to the band. */
type Leg = { foot: number; head: number; towards: 1 | -1; width: number }

function legsOf(p: WallPanel): Leg[] {
  const L = len2(sub2(p.end, p.start))
  const out: Leg[] = []
  for (let i = 0; i + 1 < p.bottom.length; i++) {
    const [a, b] = [p.bottom[i], p.bottom[i + 1]]
    if (b.u - a.u > 0.01 || Math.abs(a.y - b.y) < 0.5) continue
    out.push(a.y < b.y ? { foot: i, head: i + 1, towards: 1, width: a.u } : { foot: i + 1, head: i, towards: -1, width: L - b.u })
  }
  return out
}

/** The underside with this leg [by] wider: the band above it is shorter by as much, along its own rake. */
function widened(points: readonly WallPanelProfilePoint[], leg: Leg, by: number): WallPanelProfilePoint[] | null {
  const [foot, head, next] = [points[leg.foot], points[leg.head], points[leg.head + leg.towards]]
  if (!next || (next.u - (head.u + leg.towards * by)) * leg.towards < 0.05) return null
  const y = head.y + ((next.y - head.y) * leg.towards * by) / (next.u - head.u)
  return points.map((p, i) => (i === leg.foot ? { ...foot, u: r6(foot.u + leg.towards * by) } : i === leg.head ? { u: r6(head.u + leg.towards * by), y: r6(y) } : p))
}

const frameOf = (m: Model, id: string): WallPanel | undefined => m.wallPanels.find((p) => p.id === id && p.role === 'GABLE_FRAME')

export const GABLE_FRAME_EDITOR = editorOf({
  takes: (m, id) => frameOf(m, id) !== undefined,
  describe(m, id) {
    const p = frameOf(m, id)
    if (!p) return null
    const legs = legsOf(p)
    const u = unit2(sub2(p.end, p.start))
    const y = elevationOf(m, p.levelId)
    const width = legs[0]?.width
    return {
      kind: 'GABLE_FRAME',
      name: null,
      numbers: width === undefined ? [] : [{ key: 'width', group: 'SIZE', type: 'LENGTH', value: width, lo: Math.min(width, 0.2), hi: Math.max(width, 1.5) }],
      others: lookParams(m, p.materialId, ['RENDER', 'TIMBER_VERTICAL', 'CONCRETE', 'STONE', 'BRICK', 'METAL']),
      handles: legs.map((l, i) => ({ key: `leg-${i + 1}`, shape: 'SIDE' as const, at: at3(add2(p.start, u, p.bottom[l.foot].u), y + (p.bottom[l.foot].y + p.bottom[l.head].y) / 2), axes: [{ param: 'width', axis: at3({ x: u.x * l.towards, z: u.z * l.towards }, 0) }] })),
    }
  },
  apply(m, id, values) {
    const p = frameOf(m, id)
    if (!p) return refuse('NOT_EDITABLE', id)
    const legs = legsOf(p)
    let out = m
    if ('width' in values && legs.length > 0) {
      const by = num(values, 'width', legs[0].width) - legs[0].width
      let bottom: WallPanelProfilePoint[] | null = p.bottom
      for (const l of legs) bottom = bottom && widened(bottom, l, by)
      if (!bottom || legs.some((l) => l.width + by < 0.15)) return refuse('TOO_SMALL', id)
      out = betweenLegs(m, put(out, 'wallPanels', { ...p, bottom }))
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
