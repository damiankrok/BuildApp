/**
 * Simple semantic features: slabs, balconies, railings, chimneys, room floor
 * markers and stair placeholders. Each is an independent semantic scene
 * object with its own mesh, never a painted appearance trick.
 */
import { floorEdge, stackCorners, stackOf, type Balcony, type Chimney, type Level, type Railing, type Room, type Slab, type Stair, type Terrace, type Vec2 } from '@buildapp/model'
import { extrudePolygon, quadOut, triOut, worldBox } from './primitives.js'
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
  extrudePolygon(out, floorEdge(b), top - b.thickness, top)
  return out
}

/** v3.55.3: a balcony's slab and, apart, its underside (the faces looking down), for a soffit clad in its own finish. */
export function compileBalconyParts(b: Balcony, level: Level): { slab: Triangle[]; soffit: Triangle[] } {
  const all = compileBalcony(b, level)
  const down = (t: Triangle): boolean => (t.b.x - t.a.x) * (t.c.z - t.a.z) - (t.b.z - t.a.z) * (t.c.x - t.a.x) !== 0 && Math.abs(t.a.y - t.b.y) < 1e-9 && Math.abs(t.a.y - t.c.y) < 1e-9 && t.a.y < level.elevation + b.topOffset - 1e-6
  return { slab: all.filter((t) => !down(t)), soffit: all.filter(down) }
}

export function compileChimney(c: Chimney, level: Level): Triangle[] {
  if (!c.turned) return plainStack(c, level)
  // built square about its middle, then turned there
  const { c: m, u, v, width, depth } = stackOf(c)
  const square = plainStack({ ...c, footprint: { minX: -width / 2, maxX: width / 2, minZ: -depth / 2, maxZ: depth / 2 } }, level)
  const to = (p: Vec3): Vec3 => v3(m.x + u.x * p.x + v.x * p.z, p.y, m.z + u.z * p.x + v.z * p.z)
  return square.map((t) => ({ ...t, a: to(t.a), b: to(t.b), c: to(t.c) }))
}

/** The roof again in the corners a stack standing aslant leaves in the square hole cut for it. */
export function besideStack(c: Chimney, hole: { minX: number; maxX: number; minZ: number; maxZ: number }, topAt: (x: number, z: number) => number, underAt: (x: number, z: number) => number): Triangle[][] {
  const q = stackCorners(c)
  const box = [{ x: hole.minX, z: hole.minZ }, { x: hole.maxX, z: hole.minZ }, { x: hole.maxX, z: hole.maxZ }, { x: hole.minX, z: hole.maxZ }]
  // each side of the stack looks at the corner of the hole it stands across
  return q.flatMap((a, i) => {
    const b = q[(i + 1) % 4]
    const n = { x: b.z - a.z, z: a.x - b.x }
    const k = box.reduce((best, p) => ((p.x - a.x) * n.x + (p.z - a.z) * n.z > (best.x - a.x) * n.x + (best.z - a.z) * n.z ? p : best))
    const ring = [a, k, b]
    if (Math.abs((k.x - a.x) * (b.z - a.z) - (k.z - a.z) * (b.x - a.x)) < 1e-6) return []
    const out: Triangle[] = []
    const [hi, lo] = [ring.map((p) => v3(p.x, topAt(p.x, p.z), p.z)), ring.map((p) => v3(p.x, underAt(p.x, p.z), p.z))]
    const mid = { x: (a.x + b.x + k.x) / 3, z: (a.z + b.z + k.z) / 3 }
    triOut(out, hi[0], hi[1], hi[2], v3(0, 1, 0))
    triOut(out, lo[0], lo[1], lo[2], v3(0, -1, 0))
    for (let j = 0; j < 3; j++) {
      const m = (j + 1) % 3
      quadOut(out, lo[j], lo[m], hi[m], hi[j], v3((ring[j].x + ring[m].x) / 2 - mid.x, 0, (ring[j].z + ring[m].z) / 2 - mid.z))
    }
    return [out]
  })
}

function plainStack(c: Chimney, level: Level): Triangle[] {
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
/** A bend in a railing's line up to this is a piece of a round one, no corner. */
const SOFT_BEND = (20 * Math.PI) / 180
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
  // 1438: a run that goes round in short pieces (a round corner) has its posts as far apart as a straight one, and its
  // rail and its glass pass the bends between them.
  const bend = (i: number): number => { const [p, v, q] = [path[i - 1], path[i], path[i + 1]]; const [ax, az, bx, bz] = [v.x - p.x, v.z - p.z, q.x - v.x, q.z - v.z]; return Math.abs(Math.atan2(ax * bz - az * bx, ax * bx + az * bz)) }
  let since = 0
  const standing = path.map((v, i) => {
    if (i === 0 || i === path.length - 1) return true
    since += Math.hypot(v.x - path[i - 1].x, v.z - path[i - 1].z)
    if (bend(i) < SOFT_BEND && since < r.postSpacing * 0.9) return false
    since = 0
    return true
  })
  for (const v of path.filter((_, i) => i > 0 && i < path.length - 1 && standing[i])) worldBox(posts, v.x - POST / 2, v.x + POST / 2, y0, y1, v.z - POST / 2, v.z + POST / 2)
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
    const [near, far] = [seg === 0 ? 0 : standing[seg] ? POST / 2 : -0.002, seg === last ? L : standing[seg + 1] ? L - POST / 2 : L + 0.002]
    boxAlong(rails, near, far, RAIL_W, y1 - RAIL_H, y1)
    const [open, shut] = [standing[seg] ? null : near, standing[seg + 1] ? null : far]
    if (r.infill === 'BARS') {
      for (let k = 0; k + 1 < positions.length; k++) {
        const s0 = k === 0 && open !== null ? open : positions[k] + POST / 2
        const s1 = k + 2 === positions.length && shut !== null ? shut : positions[k + 1] - POST / 2
        // round a bend the bars go on at their distance, whole pieces of the line or not
        const round = (k === 0 && open !== null) || (k + 2 === positions.length && shut !== null)
        const n = round ? Math.max(1, Math.round((s1 - s0) / BAR_STEP)) : Math.max(0, Math.floor((s1 - s0) / BAR_STEP))
        for (let i = 1; i <= n; i++) {
          const s = round ? s0 + ((s1 - s0) * (i - 0.5)) / n : s0 + ((s1 - s0) * i) / (n + 1)
          boxAlong(infill, s - BAR / 2, s + BAR / 2, BAR, y0 + 0.05, y1 - RAIL_H)
        }
      }
    } else if (r.infill === 'GLASS') {
      for (let k = 0; k + 1 < positions.length; k++) {
        const s0 = k === 0 && open !== null ? open : positions[k] + POST / 2 + 0.01
        const s1 = k + 2 === positions.length && shut !== null ? shut : positions[k + 1] - POST / 2 - 0.01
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
  return extrudePolygon(out, floorEdge(t), level.elevation + t.topOffset - t.thickness, top) ? out : null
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
  const out: Triangle[] = []
  // v3.60.0 (OWNER: "taras powinien być zakończony, a nie takie przerwy w zakończeniu desek … obramówka tarasu z deski
  // całej wzdłuż"): a covering with a `border` is FINISHED: a board runs along every edge of the terrace, mitred at
  // the corners, and the rows are laid inside it and fill it whole — no row ends at the terrace's edge and no piece
  // is left out. Without `border` the covering is laid as before, to the same bytes.
  const edge = floorEdge(t)
  let field: readonly Vec2[] = edge
  if (c.border !== undefined) {
    const ccw = signedArea(edge) >= 0 ? edge : [...edge].reverse()
    const inner = insetPolygon(ccw, c.border)
    const within = insetPolygon(ccw, c.border + c.gap)
    if (inner && within) {
      layBorder(out, ccw, inner, c.length, c.gap, top - c.thickness + TERRACE_COVER_CLEAR_M, top)
      field = within
    }
  }
  const xs = field.map((p) => p.x)
  const zs = field.map((p) => p.z)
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
  if (rows * perRow > TERRACE_COVER_MAX_PIECES) return c.border !== undefined ? out : []
  const plan = (a: number, b: number): Vec2 => (c.along === 'X' ? { x: a, z: b } : { x: b, z: a })
  const finished = c.border !== undefined
  for (let k = 0; k < rows; k++) {
    const r0 = b0 + k * pitch
    const r1 = k === rows - 1 ? b1 : r0 + width
    if (r1 - r0 < 0.02) continue
    const shift = c.kind === 'BOARDS' ? (((k % 5) + 5) * 2 % 5) * 0.2 * stride : 0
    let first = true
    for (let s = Math.floor(a0 / stride) * stride - shift; s < a1; s += stride) {
      // the row's first piece starts at the polygon's edge, however little of its stride is left there
      if (first && s + c.length - a0 < (finished ? TERRACE_COVER_MIN_END_M : 0.05)) continue
      const p0 = first ? a0 : Math.max(s, a0)
      first = false
      // a finished covering leaves no stub at a row's end: the last board runs on to the edge
      const p1 = a1 - (s + c.length) < (finished ? TERRACE_COVER_MIN_END_M + c.gap : c.gap) ? a1 : s + c.length
      if (p1 - p0 < 0.05) continue
      const rect = [plan(p0, r0), plan(p1, r0), plan(p1, r1), plan(p0, r1)]
      const piece = dropCollinear(clipToConvex(field, rect))
      // a concave terrace can clip into a piece pinched at a vertex or bridged along an edge: such a piece is not laid
      if (piece.length < 3 || Math.abs(signedArea(piece)) < 0.001 || !isSimple(piece)) {
        // … whole. A finished covering lays what of it lies on the terrace, strip by strip between the terrace's own
        // lines (a board ripped along the wall it meets), so the terrace is covered there too
        if (finished) layStrips(out, field, c.along, p0, p1, r0, r1, top - c.thickness + TERRACE_COVER_CLEAR_M, top)
        if (finished && p1 >= a1) break
        continue
      }
      // 1 mm clear of the platform: the two never share a face or an edge (joists hold a deck off its base too)
      extrudePolygon(out, piece, top - c.thickness + TERRACE_COVER_CLEAR_M, top)
      if (finished && p1 >= a1) break
    }
  }
  return out
}

/** v3.60.0: the shortest board a finished covering ends a row with; a shorter end is given to its neighbour. */
export const TERRACE_COVER_MIN_END_M = 0.45

/**
 * v3.60.0: [poly] (counter-clockwise, simple) with every edge moved `d` inwards and the neighbours' lines met again
 * (a mitre). Null when that is not a polygon of the same shape: an edge that would turn round or vanish, a pinch.
 */
export function insetPolygon(poly: readonly Vec2[], d: number): Vec2[] | null {
  const n = poly.length
  if (n < 3) return null
  const lines = poly.map((p, i) => {
    const q = poly[(i + 1) % n]
    const len = Math.hypot(q.x - p.x, q.z - p.z)
    if (len < 1e-9) return null
    const ux = (q.x - p.x) / len
    const uz = (q.z - p.z) / len
    // the interior of a counter-clockwise polygon lies to the left of its edge: (−uz, ux)
    return { px: p.x - uz * d, pz: p.z + ux * d, ux, uz }
  })
  if (lines.some((l) => l === null)) return null
  const out: Vec2[] = []
  for (let i = 0; i < n; i++) {
    const l0 = lines[(i + n - 1) % n]!
    const l1 = lines[i]!
    const den = l0.ux * l1.uz - l0.uz * l1.ux
    if (Math.abs(den) < 1e-9) out.push({ x: l1.px, z: l1.pz })
    else {
      const k = ((l1.px - l0.px) * l1.uz - (l1.pz - l0.pz) * l1.ux) / den
      out.push({ x: l0.px + l0.ux * k, z: l0.pz + l0.uz * k })
    }
  }
  for (let i = 0; i < n; i++) {
    const q0 = out[i]
    const q1 = out[(i + 1) % n]
    const l = lines[i]!
    // every edge still runs its own way, and is long enough to be a board's side
    if ((q1.x - q0.x) * l.ux + (q1.z - q0.z) * l.uz < 0.05) return null
  }
  return signedArea(out) > 0.01 && isSimple(out) ? out : null
}

/** v3.60.0: the border boards between [outer] and [inner] (its inset): one run per edge, cut every `length`. */
function layBorder(out: Triangle[], outer: readonly Vec2[], inner: readonly Vec2[], length: number, gap: number, y0: number, y1: number): void {
  const n = outer.length
  for (let i = 0; i < n; i++) {
    const j = (i + 1) % n
    const p = outer[i]
    const q = outer[j]
    const len = Math.hypot(q.x - p.x, q.z - p.z)
    const ux = (q.x - p.x) / len
    const uz = (q.z - p.z) / len
    const t = (v: Vec2): number => (v.x - p.x) * ux + (v.z - p.z) * uz
    // the mitres stand half a joint back from the corner's own line, along the edge
    const outerAt = (s: number): Vec2 => ({ x: p.x + ux * s, z: p.z + uz * s })
    const innerAt = (s: number): Vec2 => ({ x: inner[i].x + ux * (s - t(inner[i])), z: inner[i].z + uz * (s - t(inner[i])) })
    const o0 = gap * 0.7
    const o1 = len - gap * 0.7
    const i0 = t(inner[i]) + gap * 0.7
    const i1 = t(inner[j]) - gap * 0.7
    const lo = Math.max(o0, i0)
    const hi = Math.min(o1, i1)
    if (o1 - o0 < 0.05 || i1 - i0 < 0.01) continue
    const count = hi - lo > length ? Math.ceil((hi - lo) / length) : 1
    for (let k = 0; k < count; k++) {
      const s0 = k === 0 ? undefined : lo + ((hi - lo) * k) / count + gap / 2
      const s1 = k === count - 1 ? undefined : lo + ((hi - lo) * (k + 1)) / count - gap / 2
      const piece = dropCollinear([outerAt(s0 ?? o0), outerAt(s1 ?? o1), innerAt(s1 ?? i1), innerAt(s0 ?? i0)])
      if (piece.length >= 3 && Math.abs(signedArea(piece)) >= 0.001 && isSimple(piece)) extrudePolygon(out, piece, y0, y1)
    }
  }
}

/**
 * v3.60.0: what of the rectangle `p0..p1 × r0..r1` (along × across) lies on [field], as strips between the field's own
 * lines across the rows: each strip the rectangle's stretch inside the field at the strip's middle. Exact for a
 * terrace with square corners; one with a raked edge is covered to within the strip.
 */
function layStrips(out: Triangle[], field: readonly Vec2[], along: 'X' | 'Z', p0: number, p1: number, r0: number, r1: number, y0: number, y1: number): void {
  const A = (v: Vec2): number => (along === 'X' ? v.x : v.z)
  const B = (v: Vec2): number => (along === 'X' ? v.z : v.x)
  const plan = (a: number, b: number): Vec2 => (along === 'X' ? { x: a, z: b } : { x: b, z: a })
  const cuts = [r0, ...field.map(B).filter((b) => b > r0 + 0.005 && b < r1 - 0.005).sort((x, y) => x - y), r1]
  for (let k = 0; k + 1 < cuts.length; k++) {
    const c0 = cuts[k]
    const c1 = cuts[k + 1]
    if (c1 - c0 < 0.005) continue
    const mid = (c0 + c1) / 2
    const hits: number[] = []
    for (let i = 0; i < field.length; i++) {
      const u = field[i]
      const v = field[(i + 1) % field.length]
      if (B(u) > mid !== B(v) > mid) hits.push(A(u) + ((mid - B(u)) / (B(v) - B(u))) * (A(v) - A(u)))
    }
    hits.sort((x, y) => x - y)
    for (let h = 0; h + 1 < hits.length; h += 2) {
      const s0 = Math.max(p0, hits[h])
      const s1 = Math.min(p1, hits[h + 1])
      if (s1 - s0 < 0.02) continue
      extrudePolygon(out, [plan(s0, c0), plan(s1, c0), plan(s1, c1), plan(s0, c1)], y0, y1)
    }
  }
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
