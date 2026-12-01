/**
 * Simple semantic features: slabs, balconies, railings, chimneys, room floor
 * markers and stair placeholders. Each is an independent semantic scene
 * object with its own mesh, never a painted appearance trick.
 */
import { rectToPolygon, type Balcony, type Chimney, type Level, type Railing, type Room, type Slab, type Stair, type Terrace } from '@buildapp/model'
import { extrudePolygon, quadOut, worldBox } from './primitives.js'
import { extrudePlanRegion } from './region.js'
import { v3, type GeometryPart, type Triangle, type Vec3 } from './types.js'

/**
 * A slab: its polygon extruded between `top − thickness` and `top`. Without
 * holes it is the plain ear-clipped extrusion of earlier schema versions;
 * with holes it is the region `polygon − holes` (region.ts), so every hole is
 * a real through-void with its own reveals and the plate stays one closed
 * solid.
 */
export function compileSlab(slab: Slab, level: Level): Triangle[] | null {
  const top = level.elevation + slab.topOffset
  const out: Triangle[] = []
  if (slab.holes && slab.holes.length > 0) {
    extrudePlanRegion(out, slab.polygon, slab.holes, top - slab.thickness, top)
    return out.length > 0 ? out : null
  }
  return extrudePolygon(out, slab.polygon, top - slab.thickness, top) ? out : null
}

export function compileBalcony(b: Balcony, level: Level): Triangle[] {
  const top = level.elevation + b.topOffset
  const out: Triangle[] = []
  extrudePolygon(out, rectToPolygon(b.footprint), top - b.thickness, top)
  return out
}

/** v3.55.3: a balcony's slab and, apart, its underside (the faces looking down), for a soffit clad in its own finish. */
export function compileBalconyParts(b: Balcony, level: Level): { slab: Triangle[]; soffit: Triangle[] } {
  const all = compileBalcony(b, level)
  const down = (t: Triangle): boolean => (t.b.x - t.a.x) * (t.c.z - t.a.z) - (t.b.z - t.a.z) * (t.c.x - t.a.x) !== 0 && Math.abs(t.a.y - t.b.y) < 1e-9 && Math.abs(t.a.y - t.c.y) < 1e-9 && t.a.y < level.elevation + b.topOffset - 1e-6
  return { slab: all.filter((t) => !down(t)), soffit: all.filter(down) }
}

export function compileChimney(c: Chimney, level: Level): Triangle[] {
  const y0 = level.elevation + c.baseOffset
  const out: Triangle[] = []
  const f = c.footprint
  const k = c.crown
  if (!k || k.thickness >= c.height / 2 || k.flue >= Math.min(f.maxX - f.minX, f.maxZ - f.minZ)) {
    worldBox(out, f.minX, f.maxX, y0, y0 + c.height, f.minZ, f.maxZ)
    return out
  }
  // v3.55.3: one closed solid, stepped like a chimney is built — the shaft, the cap's underside stepping out, the
  // cap, its top stepping in to the liner pot, the pot, and the open flue going down into the stack. Every step is
  // a ring of four trapezoids between two rectangles' corners, so no edge meets another mid-span.
  const top = y0 + c.height
  const capBottom = top - k.thickness
  const cx = (f.minX + f.maxX) / 2
  const cz = (f.minZ + f.maxZ) / 2
  const h = k.flue / 2
  const o = k.overhang
  type R = { x0: number; x1: number; z0: number; z1: number }
  const corners = (r: R, y: number): Vec3[] => [v3(r.x0, y, r.z0), v3(r.x1, y, r.z0), v3(r.x1, y, r.z1), v3(r.x0, y, r.z1)]
  const walls = (r: R, ya: number, yb: number, inward: boolean): void => {
    const lo = corners(r, ya)
    const hi = corners(r, yb)
    const mid = v3((r.x0 + r.x1) / 2, (ya + yb) / 2, (r.z0 + r.z1) / 2)
    for (let i = 0; i < 4; i++) {
      const j = (i + 1) % 4
      const fc = v3((lo[i].x + lo[j].x) / 2, 0, (lo[i].z + lo[j].z) / 2)
      const n = v3(fc.x - mid.x, 0, fc.z - mid.z)
      quadOut(out, lo[i], lo[j], hi[j], hi[i], inward ? v3(-n.x, 0, -n.z) : n)
    }
  }
  const ring = (outer: R, inner: R, y: number, up: boolean): void => {
    const a = corners(outer, y)
    const i2 = corners(inner, y)
    for (let i = 0; i < 4; i++) {
      const j = (i + 1) % 4
      quadOut(out, a[i], a[j], i2[j], i2[i], v3(0, up ? 1 : -1, 0))
    }
  }
  const shaft: R = { x0: f.minX, x1: f.maxX, z0: f.minZ, z1: f.maxZ }
  const cap: R = { x0: f.minX - o, x1: f.maxX + o, z0: f.minZ - o, z1: f.maxZ + o }
  const flue: R = { x0: cx - h, x1: cx + h, z0: cz - h, z1: cz + h }
  const pot: R = { x0: cx - h - 0.025, x1: cx + h + 0.025, z0: cz - h - 0.025, z1: cz + h + 0.025 }
  const b0 = corners(shaft, y0)
  quadOut(out, b0[0], b0[1], b0[2], b0[3], v3(0, -1, 0))
  walls(shaft, y0, capBottom, false)
  ring(cap, shaft, capBottom, false)
  walls(cap, capBottom, top, false)
  const rim = k.pot > 0 ? top + k.pot : top
  if (k.pot > 0) {
    ring(cap, pot, top, true)
    walls(pot, top, rim, false)
    ring(pot, flue, rim, true)
  } else ring(cap, flue, top, true)
  walls(flue, capBottom, rim, true)
  const fb = corners(flue, capBottom)
  quadOut(out, fb[0], fb[1], fb[2], fb[3], v3(0, 1, 0))
  return out
}

/** A thin plate just above the floor, so a room is a selectable object. Not structural. */
export function compileRoomFloor(r: Room, level: Level): Triangle[] | null {
  const out: Triangle[] = []
  // 1.7.0: the openings in the floor the room surrounds are not its floor
  if (r.holes && r.holes.length > 0) {
    extrudePlanRegion(out, r.polygon, r.holes, level.elevation + 0.005, level.elevation + 0.02)
    return out.length > 0 ? out : null
  }
  return extrudePolygon(out, r.polygon, level.elevation + 0.005, level.elevation + 0.02) ? out : null
}

export function compileStairPlaceholder(s: Pick<Stair, 'footprint'>, level: Level): Triangle[] {
  const out: Triangle[] = []
  worldBox(out, s.footprint.minX, s.footprint.maxX, level.elevation + 0.005, level.elevation + 0.06, s.footprint.minZ, s.footprint.maxZ)
  return out
}

export type RailingPiece = { part: GeometryPart; triangles: Triangle[] }

const POST = 0.05
const RAIL_H = 0.04
const RAIL_W = 0.05
const BAR = 0.012
const BAR_STEP = 0.12
const GLASS_T = 0.012

/**
 * Posts at both ends and every `postSpacing` between, a top rail, and the
 * infill: vertical bars, a glass panel, or nothing.
 */
export function compileRailing(r: Railing, level: Level): RailingPiece[] {
  const y0 = level.elevation + r.baseOffset
  const y1 = y0 + r.height
  const posts: Triangle[] = []
  const rails: Triangle[] = []
  const infill: Triangle[] = []
  // A turning railing is its polyline; a straight one is the two-point case
  // of the same thing. The path's two ends are the railing's extent: the end
  // posts stand inside it, their outer faces on the end points, so a railing
  // drawn to a wall face meets the wall and does not enter it. Every corner
  // has one square post centred on its vertex, not one from each run.
  const path = r.path && r.path.length >= 2 ? r.path : [r.start, r.end]
  for (const v of path.slice(1, -1)) worldBox(posts, v.x - POST / 2, v.x + POST / 2, y0, y1, v.z - POST / 2, v.z + POST / 2)
  const last = path.length - 2
  for (let seg = 0; seg + 1 < path.length; seg += 1) {
    const a = path[seg]
    const b = path[seg + 1]
    const dx = b.x - a.x
    const dz = b.z - a.z
    const L = Math.hypot(dx, dz)
    if (L < 1e-9) continue
    const ux = dx / L
    const uz = dz / L
    // Perpendicular in plan.
    const px = -uz
    const pz = ux
    const boxAlong = (out: Triangle[], s0: number, s1: number, w: number, yb: number, yt: number): void => {
      const corners = [
        { x: a.x + ux * s0 + px * (w / 2), z: a.z + uz * s0 + pz * (w / 2) },
        { x: a.x + ux * s1 + px * (w / 2), z: a.z + uz * s1 + pz * (w / 2) },
        { x: a.x + ux * s1 - px * (w / 2), z: a.z + uz * s1 - pz * (w / 2) },
        { x: a.x + ux * s0 - px * (w / 2), z: a.z + uz * s0 - pz * (w / 2) },
      ]
      extrudePolygon(out, corners, yb, yt)
    }
    const count = Math.max(1, Math.ceil(L / r.postSpacing - 1e-9))
    const positions: number[] = []
    for (let k = 0; k <= count; k++) positions.push((k / count) * L)
    // Intermediate posts, and the end posts at the path's two ends (inside
    // the run); a corner's post is already standing.
    if (seg === 0) boxAlong(posts, 0, POST / 2, POST, y0, y1)
    for (const s of positions.slice(1, -1)) boxAlong(posts, s - POST / 2, s + POST / 2, POST, y0, y1)
    if (seg === last) boxAlong(posts, L - POST / 2, L, POST, y0, y1)
    // The rail runs end to end; at a corner the two rails stop at the faces of the corner post.
    boxAlong(rails, seg === 0 ? 0 : POST / 2, seg === last ? L : L - POST / 2, RAIL_W, y1 - RAIL_H, y1)
    if (r.infill === 'BARS') {
      for (let k = 0; k + 1 < positions.length; k++) {
        const s0 = positions[k] + POST / 2
        const s1 = positions[k + 1] - POST / 2
        const n = Math.max(0, Math.floor((s1 - s0) / BAR_STEP))
        for (let i = 1; i <= n; i++) {
          const s = s0 + ((s1 - s0) * i) / (n + 1)
          boxAlong(infill, s - BAR / 2, s + BAR / 2, BAR, y0 + 0.05, y1 - RAIL_H)
        }
      }
    } else if (r.infill === 'GLASS') {
      for (let k = 0; k + 1 < positions.length; k++) {
        const s0 = positions[k] + POST / 2 + 0.01
        const s1 = positions[k + 1] - POST / 2 - 0.01
        if (s1 > s0) boxAlong(infill, s0, s1, GLASS_T, y0 + 0.05, y1 - RAIL_H)
      }
    }
  }
  const out: RailingPiece[] = [
    { part: 'RAILING_POST', triangles: posts },
    { part: 'RAILING_RAIL', triangles: rails },
  ]
  if (infill.length > 0) out.push({ part: 'RAILING_INFILL', triangles: infill })
  return out
}

/** A terrace: its polygon extruded from `top − thickness` to `top`, one closed platform. */
export function compileTerrace(t: Terrace, level: Level): Triangle[] | null {
  const top = level.elevation + t.topOffset
  const out: Triangle[] = []
  return extrudePolygon(out, t.polygon, top - t.thickness, top) ? out : null
}
