/** One slope of a roof as a sheet of its own: along the eave and up from it, whichever way the roof is stated. */
import { polygonBounds, roofCreaseLine, roofOpeningOutline, roofPlaneSlope, roofPlaneTopAt, type PlanRect, type Vec2 } from '@buildapp/model'
import { roofGeometry } from '@buildapp/geometry'
import { covers, rectCentre } from './roof-carry.js'
import { add2, at3, dot2, r6, type Model } from './roof-kit.js'
import type { Vec3 } from './protocol.js'
import type { Clear } from './snapping.js'

export type Slope = {
  hostId: string
  /** Along the eave, and down the slope; plan, unit, along the axes. */
  u: Vec2
  d: Vec2
  /** The slope's extent along the eave, and how far down the eave lies. */
  s0: number
  s1: number
  eave: number
  /** Plan depth from the eave to the top. */
  run: number
  tan: number
  topAt(p: Vec2): number
  /** Its edge in plan. */
  outline: readonly Vec2[]
}

const axis = (v: Vec2): boolean => Math.abs(v.x) < 1e-6 || Math.abs(v.z) < 1e-6

/** The slope of [hostId] (a plane, or a roof stated whole) at a plan point; null for a slope askew to the axes. */
export function slopeAt(m: Model, hostId: string, p: Vec2): Slope | null {
  const plane = m.roofPlanes.find((x) => x.id === hostId)
  if (plane) {
    const d = plane.downslope
    if (!axis(d)) return null
    const u = { x: -d.z, z: d.x }
    const s = plane.boundary.map((q) => dot2(q, u))
    const t = plane.boundary.map((q) => dot2(q, d))
    return { hostId, u, d, s0: Math.min(...s), s1: Math.max(...s), eave: Math.max(...t), run: Math.max(...t) - Math.min(...t), tan: roofPlaneSlope(plane), topAt: (q) => roofPlaneTopAt(plane, q.x, q.z), outline: plane.boundary }
  }
  const roof = m.roofs.find((x) => x.id === hostId)
  const level = roof ? m.levels.find((l) => l.id === roof.levelId) : undefined
  if (!roof || !level) return null
  const g = roofGeometry(roof, level)
  const c = g.covered
  const ridge = roofCreaseLine(roof)
  const alongX = ridge ? ridge.axis === 'Z' : true
  const low = ridge ? (alongX ? p.z : p.x) < ridge.value : true
  const d = alongX ? { x: 0, z: low ? -1 : 1 } : { x: low ? -1 : 1, z: 0 }
  const u = { x: d.z === 0 ? 0 : -d.z, z: d.x }
  const corners = [{ x: c.minX, z: c.minZ }, { x: c.maxX, z: c.maxZ }]
  const s = corners.map((q) => dot2(q, u))
  const t = corners.map((q) => dot2(q, d))
  const run = (Math.max(...t) - Math.min(...t)) / (ridge ? 2 : 1)
  const eave = Math.max(...t)
  const corner = (a: number, b: number): Vec2 => ({ x: u.x * a + d.x * b, z: u.z * a + d.z * b })
  const [s0, s1] = [Math.min(...s), Math.max(...s)]
  return { hostId, u, d, s0, s1, eave, run, tan: g.slope, topAt: (q) => g.topAt(q.x, q.z), outline: [corner(s0, eave), corner(s1, eave), corner(s1, eave - run), corner(s0, eave - run)] }
}

export type OnSlope = { /** from the slope's left end to the thing's left side */ offset: number; /** from the eave to its lower side, in plan */ push: number; width: number; /** up the slope, in plan */ deep: number }

export function onSlope(s: Slope, r: PlanRect): OnSlope {
  const c = rectCentre(r)
  const [w, d] = Math.abs(s.u.x) > 0.5 ? [r.maxX - r.minX, r.maxZ - r.minZ] : [r.maxZ - r.minZ, r.maxX - r.minX]
  return { offset: dot2(c, s.u) - w / 2 - s.s0, push: s.eave - dot2(c, s.d) - d / 2, width: w, deep: d }
}

export function rectOnSlope(s: Slope, o: OnSlope): PlanRect {
  const a = s.s0 + o.offset + o.width / 2
  const t = s.eave - o.push - o.deep / 2
  const c = { x: s.u.x * a + s.d.x * t, z: s.u.z * a + s.d.z * t }
  const [w, d] = Math.abs(s.u.x) > 0.5 ? [o.width, o.deep] : [o.deep, o.width]
  return { minX: c.x - w / 2, maxX: c.x + w / 2, minZ: c.z - d / 2, maxZ: c.z + d / 2 }
}

/**
 * What a tape says on the roof round a thing standing in it: from each of its sides straight on to the slope's edge, or
 * to the dormer, the rooflight or the stack that comes first. [box]: the thing in plan; [own]: ids that are the thing.
 */
export function clearOnSlope(m: Model, slope: Slope, box: PlanRect, own: ReadonlySet<string>): Clear[] {
  const c = rectCentre(box)
  const outline = slope.outline
  const others = [...m.roofOpenings.filter((o) => o.roofId === slope.hostId && o.throughId === undefined).map((o) => ({ id: o.id, r: polygonBounds(roofOpeningOutline(o)) })), ...m.chimneys.map((x) => ({ id: x.id, r: x.footprint }))].filter((o) => !own.has(o.id))
  const out: Clear[] = []
  for (const [side, way] of [['MinX', { x: -1, z: 0 }], ['MaxX', { x: 1, z: 0 }], ['MinZ', { x: 0, z: -1 }], ['MaxZ', { x: 0, z: 1 }]] as const) {
    const onX = way.x !== 0
    const sign = way.x + way.z
    const face = onX ? (sign < 0 ? box.minX : box.maxX) : sign < 0 ? box.minZ : box.maxZ
    const from: Vec2 = onX ? { x: face, z: c.z } : { x: c.x, z: face }
    let best: { gap: number; id: string } | null = null
    const note = (gap: number, id: string): void => { if (gap > -0.02 && (!best || gap < best.gap)) best = { gap, id } }
    outline.forEach((a, i) => {
      const b = outline[(i + 1) % outline.length]
      const [s0, s1, t0, t1] = onX ? [a.z - c.z, b.z - c.z, a.x, b.x] : [a.x - c.x, b.x - c.x, a.z, b.z]
      if (s0 > 0 === s1 > 0) return
      note((t0 + ((t1 - t0) * s0) / (s0 - s1) - face) * sign, slope.hostId)
    })
    for (const o of others) {
      const [lo, hi, w0, w1] = onX ? [o.r.minZ, o.r.maxZ, box.minZ, box.maxZ] : [o.r.minX, o.r.maxX, box.minX, box.maxX]
      if (Math.min(hi, w1) - Math.max(lo, w0) > 0.05) note(((onX ? (sign < 0 ? o.r.maxX : o.r.minX) : sign < 0 ? o.r.maxZ : o.r.minZ) - face) * sign, o.id)
    }
    const found = best as { gap: number; id: string } | null
    if (!found) continue
    const to = add2(from, way, found.gap)
    const line: [Vec3, Vec3] = [at3(from, r6(slope.topAt(from))), at3(to, r6(slope.topAt(to)))]
    // the tape lies on the slope
    out.push({ side, value: found.gap <= 0 ? 0 : r6(Math.hypot(found.gap, line[1].y - line[0].y)), wall: found.id, line })
  }
  return out
}

/** The slope over a plan point, whichever roof it is of. */
export const slopeOver = (m: Model, p: Vec2): Slope | null => {
  const c = covers(m).filter((x) => x.covers(p)).sort((a, b) => b.topAt(p) - a.topAt(p))[0]
  return c ? slopeAt(m, c.id, p) : null
}

/** The middle of a slope, as the line to draw up it. */
export function middleLine(slope: Pick<Slope, 'u' | 'd' | 's0' | 's1' | 'eave' | 'run' | 'topAt'>): [Vec3, Vec3] {
  const at = (t: number): Vec3 => { const c = (slope.s0 + slope.s1) / 2; const p = { x: slope.u.x * c + slope.d.x * t, z: slope.u.z * c + slope.d.z * t }; return at3({ x: r6(p.x), z: r6(p.z) }, r6(slope.topAt(p))) }
  return [at(slope.eave), at(slope.eave - slope.run)]
}

/** The two ways a thing on this slope is moved, for its tapes: along the eave by [along], up the slope by [up]. */
export const slopeMoves = (slope: Slope, along: string, up: string) => [{ param: along, axis: slope.u }, { param: up, axis: { x: -slope.d.x, z: -slope.d.z }, per: Math.cos(Math.atan(slope.tan)) }]
