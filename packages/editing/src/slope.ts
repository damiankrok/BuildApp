/** One slope of a roof as a sheet of its own: along the eave and up from it, whichever way the roof is stated. */
import { roofCreaseLine, roofPlaneSlope, roofPlaneTopAt, type PlanRect, type Vec2 } from '@buildapp/model'
import { roofGeometry } from '@buildapp/geometry'
import { rectCentre } from './roof-carry.js'
import { dot2, type Model } from './roof-kit.js'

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
    return { hostId, u, d, s0: Math.min(...s), s1: Math.max(...s), eave: Math.max(...t), run: Math.max(...t) - Math.min(...t), tan: roofPlaneSlope(plane), topAt: (q) => roofPlaneTopAt(plane, q.x, q.z) }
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
  return { hostId, u, d, s0: Math.min(...s), s1: Math.max(...s), eave: Math.max(...t), run, tan: g.slope, topAt: (q) => g.topAt(q.x, q.z) }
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
