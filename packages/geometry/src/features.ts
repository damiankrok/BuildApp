/**
 * Simple semantic features: slabs, balconies, railings, chimneys, room floor
 * markers and stair placeholders. Each is an independent semantic scene
 * object with its own mesh, never a painted appearance trick.
 */
import { rectToPolygon, type Balcony, type Chimney, type Level, type Railing, type Room, type Slab, type Stair, type Terrace, type Vec2 } from '@buildapp/model'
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

/**
 * A terrace: its polygon extruded from `top − thickness` to `top`, one closed platform. v3.55.4: with a `cover`, the
 * platform stops at the covering's underside (`top − cover.thickness`) and the covering is laid on it as pieces
 * ([compileTerraceCover]).
 */
export function compileTerrace(t: Terrace, level: Level): Triangle[] | null {
  const top = level.elevation + t.topOffset - (t.cover ? t.cover.thickness : 0)
  const out: Triangle[] = []
  return extrudePolygon(out, t.polygon, level.elevation + t.topOffset - t.thickness, top) ? out : null
}

/** v3.55.4: the most pieces one terrace's covering is laid with; beyond it the platform stays plain (a phone's budget). */
export const TERRACE_COVER_MAX_PIECES = 1500
/** v3.55.4: the clearance between a covering's pieces and the platform under them. */
export const TERRACE_COVER_CLEAR_M = 0.001

/**
 * v3.55.4: a terrace's covering, piece by piece, each a closed solid standing on the platform: rows `width` wide with
 * `gap` between them across `along`, each row cut every `length` with a `gap` butt joint — staggered row by row for
 * BOARDS (by 2/5 of a length), in line for SLABS. Rows and joints lie on a grid anchored at the plan origin; every piece is the
 * board's rectangle clipped to the polygon (a piece too small to lay is left out). Empty when there is no cover or the
 * count would pass [TERRACE_COVER_MAX_PIECES].
 */
export function compileTerraceCover(t: Terrace, level: Level): Triangle[] {
  const c = t.cover
  if (!c) return []
  const top = level.elevation + t.topOffset
  const xs = t.polygon.map((p) => p.x)
  const zs = t.polygon.map((p) => p.z)
  const [a0, a1, b0, b1] = c.along === 'X' ? [Math.min(...xs), Math.max(...xs), Math.min(...zs), Math.max(...zs)] : [Math.min(...zs), Math.max(...zs), Math.min(...xs), Math.max(...xs)]
  // v3.55.9 (OWNER: a 4 cm sliver of board along the deck's edge): the rows fit the terrace whole — as many rows as
  // fit nearest, every one the same width, the pitch eased by at most half a board over all the rows — so neither
  // edge ends in a ripped sliver. Along the rows the pieces stay on a grid anchored at the plan origin; a viewer reads
  // the rows' pitch and phase from the pieces' own vertices (one tone per piece)
  const nominal = c.width + c.gap
  const rows = Math.max(1, Math.round((b1 - b0 + c.gap) / nominal))
  const pitch = (b1 - b0 + c.gap) / rows
  const width = pitch - c.gap
  const stride = c.length + c.gap
  const perRow = Math.ceil((a1 - a0) / stride) + 2
  if (rows * perRow > TERRACE_COVER_MAX_PIECES) return []
  const plan = (a: number, b: number): Vec2 => (c.along === 'X' ? { x: a, z: b } : { x: b, z: a })
  const out: Triangle[] = []
  for (let k = 0; k < rows; k++) {
    const r0 = b0 + k * pitch
    const r1 = k === rows - 1 ? b1 : r0 + width
    if (r1 - r0 < 0.02) continue
    const shift = c.kind === 'BOARDS' ? (((k % 5) + 5) * 2 % 5) * 0.2 * stride : 0
    let first = true
    for (let s = Math.floor(a0 / stride) * stride - shift; s < a1; s += stride) {
      // the row's first piece starts at the polygon's edge, however little of its stride is left there
      if (first && s + c.length - a0 < 0.05) continue
      const p0 = first ? a0 : Math.max(s, a0)
      first = false
      const p1 = a1 - (s + c.length) < c.gap ? a1 : s + c.length
      if (p1 - p0 < 0.05) continue
      const rect = [plan(p0, r0), plan(p1, r0), plan(p1, r1), plan(p0, r1)]
      const piece = dropCollinear(clipToConvex(t.polygon, rect))
      // a concave terrace can clip into a piece pinched at a vertex or bridged along an edge: such a piece is not laid
      if (piece.length < 3 || Math.abs(signedArea(piece)) < 0.001 || !isSimple(piece)) continue
      // 1 mm clear of the platform: the two never share a face or an edge (joists hold a deck off its base too)
      extrudePolygon(out, piece, top - c.thickness + TERRACE_COVER_CLEAR_M, top)
    }
  }
  return out
}

/** The polygon without a vertex standing on the straight line between its neighbours. */
function dropCollinear(p: readonly Vec2[]): Vec2[] {
  const out = [...p]
  for (let changed = true; changed && out.length > 3; ) {
    changed = false
    for (let i = 0; i < out.length; i++) {
      const a = out[(i + out.length - 1) % out.length]
      const b = out[i]
      const c = out[(i + 1) % out.length]
      if (Math.abs((b.x - a.x) * (c.z - a.z) - (b.z - a.z) * (c.x - a.x)) < 1e-10) {
        out.splice(i, 1)
        changed = true
        break
      }
    }
  }
  return out
}

/** No repeated vertex and no two non-neighbouring edges touching. */
function isSimple(p: readonly Vec2[]): boolean {
  const n = p.length
  const keys = new Set(p.map((q) => `${q.x.toFixed(9)},${q.z.toFixed(9)}`))
  if (keys.size !== n) return false
  const cross = (o: Vec2, a: Vec2, b: Vec2): number => (a.x - o.x) * (b.z - o.z) - (a.z - o.z) * (b.x - o.x)
  for (let i = 0; i < n; i++) {
    for (let j = i + 1; j < n; j++) {
      if (j === i + 1 || (i === 0 && j === n - 1)) continue
      const [a, b, c, d] = [p[i], p[(i + 1) % n], p[j], p[(j + 1) % n]]
      const d1 = cross(c, d, a)
      const d2 = cross(c, d, b)
      const d3 = cross(a, b, c)
      const d4 = cross(a, b, d)
      if (((d1 > 1e-12 && d2 < -1e-12) || (d1 < -1e-12 && d2 > 1e-12)) && ((d3 > 1e-12 && d4 < -1e-12) || (d3 < -1e-12 && d4 > 1e-12))) return false
      if (Math.abs(d1) <= 1e-12 || Math.abs(d2) <= 1e-12 || Math.abs(d3) <= 1e-12 || Math.abs(d4) <= 1e-12) {
        const on = (q: Vec2, u: Vec2, v: Vec2): boolean => Math.abs(cross(u, v, q)) <= 1e-12 && q.x >= Math.min(u.x, v.x) - 1e-12 && q.x <= Math.max(u.x, v.x) + 1e-12 && q.z >= Math.min(u.z, v.z) - 1e-12 && q.z <= Math.max(u.z, v.z) + 1e-12
        if (on(a, c, d) || on(b, c, d) || on(c, a, b) || on(d, a, b)) return false
      }
    }
  }
  return true
}

const signedArea = (p: readonly Vec2[]): number => {
  let s = 0
  for (let i = 0; i < p.length; i++) s += p[i].x * p[(i + 1) % p.length].z - p[(i + 1) % p.length].x * p[i].z
  return s / 2
}

/** Sutherland–Hodgman: `subject` clipped by the convex `clip` (either winding). */
function clipToConvex(subject: readonly Vec2[], clip: readonly Vec2[]): Vec2[] {
  const sign = signedArea(clip) >= 0 ? 1 : -1
  let out: Vec2[] = [...subject]
  for (let i = 0; i < clip.length && out.length > 0; i++) {
    const a = clip[i]
    const b = clip[(i + 1) % clip.length]
    const side = (p: Vec2): number => sign * ((b.x - a.x) * (p.z - a.z) - (b.z - a.z) * (p.x - a.x))
    const input = out
    out = []
    for (let j = 0; j < input.length; j++) {
      const p = input[j]
      const q = input[(j + 1) % input.length]
      const sp = side(p)
      const sq = side(q)
      if (sp >= 0) out.push(p)
      if ((sp >= 0) !== (sq >= 0)) {
        const f = sp / (sp - sq)
        out.push({ x: p.x + (q.x - p.x) * f, z: p.z + (q.z - p.z) * f })
      }
    }
  }
  const dedup = out.filter((p, i) => i === 0 || Math.abs(p.x - out[i - 1].x) > 1e-9 || Math.abs(p.z - out[i - 1].z) > 1e-9)
  while (dedup.length > 1 && Math.abs(dedup[0].x - dedup[dedup.length - 1].x) <= 1e-9 && Math.abs(dedup[0].z - dedup[dedup.length - 1].z) <= 1e-9) dedup.pop()
  return dedup
}
