/**
 * A roof of planes as a net: which edges two planes share and which are free, and what the net becomes when a plane
 * moves, tilts or runs further out.
 *
 * Nothing in a roof of planes is stated twice except its corners, and a corner is never free: it is where the lines of
 * its two edges meet. A shared edge is the line on which its two planes stand at one height; a free edge is a line of
 * its own (an eave, a verge). So an edit changes planes and free lines, and every corner is met again from them. The
 * order of the edges — the shape — is kept: where an edge would turn round or vanish, the shape cannot follow and the
 * net says so. Corners move by the difference between the old meeting and the new one, so a change taken back gives the
 * roof it was, to the last figure it was stated with.
 */
import { polygonArea, polygonIsSimple, roofPlaneDrop, roofPlaneSlope, roofPlaneTopAt, segmentOnBoundaries, type RoofPlane, type Vec2, type Wall } from '@buildapp/model'
import { add2, dot2, elevationOf, len2, put, sub2, unit2, type Model } from './roof-kit.js'

export type NetEdgeKind = 'JOIN' | 'EAVE' | 'VERGE' | 'FREE'
export type NetEdge = {
  /** Index into the net's planes and of the edge in its polygon (vertex i to i + 1). */
  p: number
  i: number
  a: Vec2
  b: Vec2
  kind: NetEdgeKind
  /** Unit, out of the plane's polygon. */
  out: Vec2
  /** JOIN: the plane across it. */
  across?: number
  /** JOIN of two planes that are one surface: the edge has no crease. */
  flush?: boolean
}
export type Net = { planes: RoofPlane[]; edges: NetEdge[][]; at: Map<string, number> }

const AT = 1e-3
const near = (a: Vec2, b: Vec2, eps = AT): boolean => Math.abs(a.x - b.x) <= eps && Math.abs(a.z - b.z) <= eps

/** The planes of every dormer's own roof: they die into their host and are not part of its net. */
export function dormerPlanes(m: Model): Set<string> {
  const out = new Set<string>()
  for (const d of m.assemblies) {
    if (d.kind !== 'DORMER') continue
    const local = m.assemblies.find((a) => a.id === d.localRoofAssemblyId)
    if (local?.kind === 'ROOF') for (const p of local.planeIds) out.add(p)
  }
  return out
}

const inwardTurn = (poly: readonly Vec2[]): number => {
  let s = 0
  for (let i = 0; i < poly.length; i++) s += poly[i].x * poly[(i + 1) % poly.length].z - poly[(i + 1) % poly.length].x * poly[i].z
  return Math.sign(s) || 1
}

/** The stretch two segments share, or null (collinear within a millimetre, at least 5 cm of it). */
function shared(a: Vec2, b: Vec2, c: Vec2, d: Vec2): { from: Vec2; to: Vec2 } | null {
  const u = unit2(sub2(b, a))
  const L = len2(sub2(b, a))
  const off = (q: Vec2): number => Math.abs((q.x - a.x) * u.z - (q.z - a.z) * u.x)
  if (L < 1e-6 || off(c) > AT || off(d) > AT) return null
  const t = (q: Vec2): number => dot2(sub2(q, a), u)
  const lo = Math.max(0, Math.min(t(c), t(d)))
  const hi = Math.min(L, Math.max(t(c), t(d)))
  return hi - lo > 0.05 ? { from: add2(a, u, lo), to: add2(a, u, hi) } : null
}

export const samePlane = (p: RoofPlane, q: RoofPlane): boolean =>
  Math.abs(p.pitchDeg - q.pitchDeg) < 1e-3 && dot2(p.downslope, q.downslope) > 1 - 1e-6 && Math.abs(roofPlaneTopAt(p, q.datum.x, q.datum.z) - q.datum.y) < 2e-3

function edgesOf(planes: readonly RoofPlane[]): NetEdge[][] {
  return planes.map((P, p) => {
    const turn = inwardTurn(P.boundary)
    return P.boundary.map((a, i): NetEdge => {
      const b = P.boundary[(i + 1) % P.boundary.length]
      const u = unit2(sub2(b, a))
      const out = turn > 0 ? { x: u.z, z: -u.x } : { x: -u.z, z: u.x }
      const fall = P.pitchDeg > 0 ? dot2(P.downslope, out) : 0
      // the edge a slope runs down to is an eave, whatever stands beyond it (two eaves over one gutter are two eaves)
      if (fall > 0.999) return { p, i, a, b, kind: 'EAVE', out }
      for (let q = 0; q < planes.length; q++) {
        if (q === p) continue
        const Q = planes[q]
        for (let k = 0; k < Q.boundary.length; k++) {
          const s = shared(a, b, Q.boundary[k], Q.boundary[(k + 1) % Q.boundary.length])
          if (!s) continue
          const gap = (v: Vec2): number => Math.abs(roofPlaneTopAt(P, v.x, v.z) - roofPlaneTopAt(Q, v.x, v.z))
          if (gap(s.from) > 5e-3 || gap(s.to) > 5e-3) continue
          return { p, i, a, b, kind: 'JOIN', out, across: q, ...(samePlane(P, Q) ? { flush: true } : {}) }
        }
      }
      return { p, i, a, b, kind: P.pitchDeg > 0 && Math.abs(fall) < 0.05 ? 'VERGE' : 'FREE', out }
    })
  })
}

export function netOf(planes: readonly RoofPlane[]): Net {
  return { planes: [...planes], edges: edgesOf(planes), at: new Map(planes.map((p, i) => [p.id, i])) }
}

/** The planes of the roof [planeId] belongs to: everything it meets in a crease, and what those meet. */
export function roofGroupOf(m: Model, planeId: string): string[] {
  const dormers = dormerPlanes(m)
  const planes = m.roofPlanes.filter((p) => dormers.has(p.id) === dormers.has(planeId))
  const net = netOf(planes)
  const from = net.at.get(planeId)
  if (from === undefined) return []
  const seen = new Set([from])
  const queue = [from]
  while (queue.length > 0) {
    const p = queue.pop() as number
    for (let q = 0; q < planes.length; q++) {
      if (seen.has(q)) continue
      if (net.edges[p].some((e) => e.across === q) || net.edges[q].some((e) => e.across === p)) {
        seen.add(q)
        queue.push(q)
      }
    }
  }
  return planes.filter((_, i) => seen.has(i)).map((p) => p.id)
}

export const isRidge = (net: Net, e: NetEdge): boolean => e.kind === 'JOIN' && !e.flush && dot2(net.planes[e.p].downslope, e.out) < -0.999 && dot2(net.planes[e.across as number].downslope, e.out) > 0.999
export const edgesAt = (net: Net, v: Vec2): NetEdge[] => net.edges.flat().filter((e) => near(e.a, v) || near(e.b, v))

// ---------------------------------------------------------------------------
// The change
// ---------------------------------------------------------------------------

/** x · X + z · Z + c = 0, (x, z) of length one. */
export type Line = { x: number; z: number; c: number }

/** The line on which two planes stand at one height; null when they are parallel surfaces. */
function crease(P: RoofPlane, Q: RoofPlane): Line | null {
  const [s, t] = [roofPlaneSlope(P), roofPlaneSlope(Q)]
  const gx = -s * P.downslope.x + t * Q.downslope.x
  const gz = -s * P.downslope.z + t * Q.downslope.z
  const l = Math.hypot(gx, gz)
  if (l < 1e-5) return null
  const k = roofPlaneTopAt(P, 0, 0) - roofPlaneTopAt(Q, 0, 0)
  return { x: gx / l, z: gz / l, c: k / l }
}

const meet = (l: Line, k: Line): Vec2 | null => {
  const d = l.x * k.z - l.z * k.x
  if (Math.abs(d) < 0.02) return null
  return { x: (-l.c * k.z + k.c * l.z) / d, z: (-l.x * k.c + k.x * l.c) / d }
}

/**
 * The net with its planes restated ([next]: the same planes in the same order; their boundaries are not read) and its free
 * edges moved outward by [shift], or laid on a line of their own ([turned], its normal outward). Null when the shape does
 * not survive.
 */
export function solveNet(net: Net, next: readonly RoofPlane[], shift: (e: NetEdge) => number, turned: (e: NetEdge) => Line | undefined = () => undefined): RoofPlane[] | null {
  const lines = net.edges.map((list) =>
    list.map((e): { before: Line; after: Line } | null => {
      if (e.kind === 'JOIN' && !e.flush) {
        const before = crease(net.planes[e.p], net.planes[e.across as number])
        const after = crease(next[e.p], next[e.across as number])
        return before && after ? { before, after } : null
      }
      const c = -dot2(e.out, e.a)
      return { before: { ...e.out, c }, after: turned(e) ?? { ...e.out, c: c - shift(e) } }
    }),
  )
  const welded: Array<{ from: Vec2; to: Vec2 }> = []
  const out: RoofPlane[] = []
  for (let p = 0; p < net.planes.length; p++) {
    const poly = net.planes[p].boundary
    const moved: Vec2[] = []
    for (let i = 0; i < poly.length; i++) {
      const l = lines[p][(i + poly.length - 1) % poly.length]
      const k = lines[p][i]
      if (!l || !k) return null
      const was = meet(l.before, k.before)
      const is = meet(l.after, k.after)
      let to: Vec2
      if (was && is) to = add2(poly[i], sub2(is, was))
      else {
        // two edges in one line: the corner between them goes along with the line, or there is no line any more
        const dl = l.before.c - l.after.c
        const sign = Math.sign(l.before.x * k.before.x + l.before.z * k.before.z)
        if (was || is || Math.abs(dl - sign * (k.before.c - k.after.c)) > 1e-6) return null
        to = add2(poly[i], { x: l.before.x, z: l.before.z }, dl)
      }
      const seen = welded.find((w) => near(w.from, poly[i], 2e-4))
      if (seen) {
        const along = add2(poly[i], sub2(seen.to, seen.from))
        if (!near(along, to, 2e-3)) return null
        // corners of one meeting go together, each keeping the last figure it was stated with
        to = along
      } else welded.push({ from: poly[i], to })
      moved.push(to)
    }
    out.push({ ...next[p], boundary: moved })
  }
  // the shape is the shape it was
  for (let p = 0; p < out.length; p++) {
    const poly = out[p].boundary
    if (!polygonIsSimple(poly) || polygonArea(poly) < 0.05) return null
    for (const e of net.edges[p]) {
      const was = sub2(e.b, e.a)
      const is = sub2(poly[(e.i + 1) % poly.length], poly[e.i])
      if (len2(was) < 0.02) continue
      if (len2(is) < 0.02 || dot2(unit2(was), unit2(is)) < (e.kind === 'JOIN' || turned(e) ? 0.5 : 0.9999)) return null
      if (e.kind !== 'JOIN') continue
      const [a, b] = [poly[e.i], poly[(e.i + 1) % poly.length]]
      if (!segmentOnBoundaries(a, b, out.filter((_, q) => q !== p).map((q) => q.boundary), 1e-3)) return null
      for (const v of [a, b]) if (Math.abs(roofPlaneTopAt(out[p], v.x, v.z) - roofPlaneTopAt(out[e.across as number], v.x, v.z)) > 1e-3 && segmentOnBoundaries(a, b, [out[e.across as number].boundary], 1e-3)) return null
    }
  }
  return out
}

/** The plane moved [d] metres down its slope in plan: its eave keeps its height, the ridge behind it rises. */
export const slidePlane = (p: RoofPlane, d: number): RoofPlane => ({ ...p, datum: { x: p.datum.x + p.downslope.x * d, y: p.datum.y, z: p.datum.z + p.downslope.z * d } })
/** The plane turned to [pitchDeg] about the level line through plan point [v], whose top stands [rise] higher afterwards. */
export const turnPlane = (p: RoofPlane, pitchDeg: number, v: Vec2, rise = 0): RoofPlane => ({ ...p, pitchDeg, datum: { x: v.x, y: roofPlaneTopAt(p, v.x, v.z) + rise, z: v.z } })
export const liftPlane = (p: RoofPlane, dy: number): RoofPlane => ({ ...p, datum: { ...p.datum, y: p.datum.y + dy } })

/**
 * Two ridges that met go on meeting: a wing's ridge that ran into the main ridge is brought to its height by the
 * wing's own pitch (its eaves stay), instead of leaving a step no plane covers.
 */
export function holdRidges(net: Net, next: readonly RoofPlane[], free: ReadonlySet<number> = new Set()): RoofPlane[] | null {
  type Ridge = { p: number; q: number; a: Vec2; b: Vec2 }
  const ridges: Ridge[] = []
  for (const e of net.edges.flat()) if (isRidge(net, e) && e.p < (e.across as number)) ridges.push({ p: e.p, q: e.across as number, a: e.a, b: e.b })
  for (const e of net.edges.flat()) if (isRidge(net, e) && e.p > (e.across as number) && !ridges.some((r) => r.p === e.across && r.q === e.p)) ridges.push({ p: e.across as number, q: e.p, a: e.a, b: e.b })
  const planes = [...next]
  const heightOf = (r: Ridge, list: readonly RoofPlane[]): number | null => {
    const l = crease(list[r.p], list[r.q])
    if (!l) return null
    const mid = { x: (r.a.x + r.b.x) / 2, z: (r.a.z + r.b.z) / 2 }
    const v = add2(mid, { x: l.x, z: l.z }, -(l.x * mid.x + l.z * mid.z + l.c))
    return roofPlaneTopAt(list[r.p], v.x, v.z)
  }
  const along = (r: Ridge): Vec2 => unit2(sub2(r.b, r.a))
  for (const r of ridges) {
    for (const v of [r.a, r.b]) {
      const others = ridges.filter((o) => o !== r && Math.abs(dot2(along(o), along(r))) < 0.9 && (near(o.a, v) || near(o.b, v)))
      if (others.length === 0) continue
      const h = heightOf(r, net.planes)
      const main = others.find((o) => Math.abs((heightOf(o, net.planes) ?? Infinity) - (h ?? 0)) < 5e-3)
      if (h === null || !main) continue
      // the main ridge runs on through the meeting: another stretch of it, or its own far side
      const through = ridges.some((o) => o !== main && Math.abs(dot2(along(o), along(main))) > 0.999 && (near(o.a, v) || near(o.b, v)))
      if (!through || free.has(r.p) || free.has(r.q)) continue
      const reach = heightOf(main, planes)
      if (reach === null) return null
      // as close as the two met before: nothing changes where nothing moved
      const target = reach + h - (heightOf(main, net.planes) as number)
      const eaveOf = (p: number): Vec2 => {
        const e = net.edges[p].find((x) => x.kind === 'EAVE')
        const w = e ? e.a : { x: net.planes[p].datum.x, z: net.planes[p].datum.z }
        // the same line on the restated plane
        const d = dot2(sub2({ x: planes[p].datum.x, z: planes[p].datum.z }, { x: net.planes[p].datum.x, z: net.planes[p].datum.z }), net.planes[p].downslope)
        return add2(w, net.planes[p].downslope, d)
      }
      const [vp, vq] = [eaveOf(r.p), eaveOf(r.q)]
      const [tp, tq] = [roofPlaneSlope(planes[r.p]), roofPlaneSlope(planes[r.q])]
      const tilt = (k: number): RoofPlane[] => {
        const list = [...planes]
        list[r.p] = turnPlane(planes[r.p], (Math.atan(tp * k) * 180) / Math.PI, vp)
        list[r.q] = turnPlane(planes[r.q], (Math.atan(tq * k) * 180) / Math.PI, vq)
        return list
      }
      let k = 1
      for (let n = 0; n < 8; n++) {
        const [h0, h1] = [heightOf(r, tilt(k)), heightOf(r, tilt(k * 1.001))]
        if (h0 === null || h1 === null || Math.abs(h1 - h0) < 1e-12) return null
        if (Math.abs(h0 - target) < 1e-10) break
        k += ((target - h0) / (h1 - h0)) * k * 0.001
        if (!(k > 0.2 && k < 5)) return null
      }
      if (Math.abs(k - 1) > 1e-12) {
        const t = tilt(k)
        planes[r.p] = t[r.p]
        planes[r.q] = t[r.q]
      }
    }
  }
  return planes
}

/** The model with the net's planes as [solved], and every roof edge and edge board on them brought along. */
export function writeNet(m: Model, net: Net, solved: readonly RoofPlane[]): Model {
  /** Where a point of an edge went: with the corner it is of any of the edge's planes, else along the plane's side it lies on. */
  const placed = (planeIds: readonly string[], v: Vec2): Vec2 | null => {
    const of = planeIds.flatMap((id) => net.at.get(id) ?? [])
    for (const p of of) {
      const i = net.planes[p].boundary.findIndex((q) => near(q, v))
      if (i >= 0) return add2(solved[p].boundary[i], sub2(v, net.planes[p].boundary[i]))
    }
    if (of.length === 0) return null
    const [was, is] = [net.planes[of[0]].boundary, solved[of[0]].boundary]
    for (let i = 0; i < was.length; i++) {
      const [a, b] = [was[i], was[(i + 1) % was.length]]
      const L = len2(sub2(b, a))
      const u = unit2(sub2(b, a))
      const t = dot2(sub2(v, a), u)
      if (t < 0 || t > L || Math.abs((v.x - a.x) * u.z - (v.z - a.z) * u.x) > AT) continue
      const [c, d] = [is[i], is[(i + 1) % is.length]]
      return add2(c, sub2(d, c), t / L)
    }
    return null
  }
  let out = put(m, 'roofPlanes', ...solved)
  const boards = new Map<string, { s: { x: number; y: number; z: number }; e: { x: number; y: number; z: number } }>()
  const edges = m.roofEdges.flatMap((e) => {
    if (!e.planeIds.every((id) => net.at.has(id))) return []
    const plane = solved[net.at.get(e.planeIds[0]) as number]
    const a = placed(e.planeIds, e.start)
    const b = placed(e.planeIds, e.end)
    if (!a || !b) return []
    const start = { x: a.x, y: roofPlaneTopAt(plane, a.x, a.z), z: a.z }
    const end = { x: b.x, y: roofPlaneTopAt(plane, b.x, b.z), z: b.z }
    const by = (p: typeof start, q: typeof start) => ({ x: p.x - q.x, y: p.y - q.y, z: p.z - q.z })
    boards.set(e.id, { s: by(start, e.start), e: by(end, e.end) })
    return [{ ...e, start, end }]
  })
  out = put(out, 'roofEdges', ...edges)
  const on = m.linearSolids.flatMap((s) => {
    const d = s.hostId ? boards.get(s.hostId) : undefined
    if (!d) return []
    const move = (p: typeof d.s, by: typeof d.s) => ({ x: p.x + by.x, y: p.y + by.y, z: p.z + by.z })
    const cut = (c: typeof s.startCut, by: typeof d.s) => (c ? { ...c, point: move(c.point, by) } : c)
    return [{ ...s, start: move(s.start, d.s), end: move(s.end, d.e), startCut: cut(s.startCut, d.s), endCut: cut(s.endCut, d.e) }]
  })
  return put(out, 'linearSolids', ...on)
}

// ---------------------------------------------------------------------------
// What stands under an edge
// ---------------------------------------------------------------------------

export const wallNormal = (w: Pick<Wall, 'start' | 'end'>): Vec2 => {
  const u = unit2(sub2(w.end, w.start))
  return { x: u.z, z: -u.x }
}

export type EdgeWall = { wall: Wall; /** how far the edge stands out over the wall's outer line */ overhang: number; /** metres of the edge over it */ along: number }

/** The exterior walls whose outer face a free edge stands over, the nearest line first; walls of dormers never. */
export function wallsUnder(m: Model, net: Net, e: NetEdge): EdgeWall[] {
  const plane = net.planes[e.p]
  const dormerWalls = new Set(m.assemblies.flatMap((a) => (a.kind === 'DORMER' ? a.wallIds : [])))
  const u = unit2(sub2(e.b, e.a))
  const L = len2(sub2(e.b, e.a))
  const found: EdgeWall[] = []
  for (const w of m.walls) {
    if (w.kind !== 'EXTERIOR' || dormerWalls.has(w.id) || dot2(wallNormal(w), e.out) < 0.999) continue
    const overhang = dot2(sub2(e.a, w.start), e.out)
    if (overhang < -0.3 || overhang > 2.3) continue
    const [t0, t1] = [dot2(sub2(w.start, e.a), u), dot2(sub2(w.end, e.a), u)]
    const along = Math.min(L, Math.max(t0, t1)) - Math.max(0, Math.min(t0, t1))
    if (along < 0.3) continue
    const y0 = elevationOf(m, w.levelId) + w.baseOffset
    const mid = add2(e.a, u, clamp01((t0 + t1) / 2, L))
    const under = roofPlaneTopAt(plane, mid.x - e.out.x * overhang, mid.z - e.out.z * overhang) - roofPlaneDrop(plane)
    if (y0 > under || y0 + w.height < under - 1.2) continue
    found.push({ wall: w, overhang, along })
  }
  return found.sort((a, b) => Math.abs(a.overhang) - Math.abs(b.overhang) || b.along - a.along || elevationOf(m, b.wall.levelId) - elevationOf(m, a.wall.levelId))
}
const clamp01 = (v: number, L: number): number => Math.max(0, Math.min(L, v))
