/**
 * Surface regions: a finish rectangle on one face of a wall -> a thin skin
 * standing just proud of that face, clipped to the wall's real material.
 *
 * The skin's outline is the region's rectangle on the wall's face, bounded
 * above by the wall's own top function (a roof soffit, a gable line) and
 * along by the face's physical extent; every opening the wall carries is
 * cut out of it (clipped to the rectangle, so an opening straddling the
 * rectangle's edge becomes a notch). The outline is extruded a few
 * millimetres in front of the face — `OFFSET` clear of the wall so the two
 * surfaces never z-fight, `SKIN` thick so the skin is a closed solid a ray
 * can measure — as one manifold through the region tessellation. It is
 * appearance: non-structural, no wall volume changed, and hidden with its
 * host wall.
 */
import { openingHeadAt, wallFrame, wallPoint, type Level, type Opening, type SurfaceRegion, type Wall, type WallExtent } from '@buildapp/model'
import { extrudeLocalRegion } from './region.js'
import { frameBox } from './primitives.js'
import type { TopFunction } from './wall-compiler.js'
import type { Triangle, Vec3 } from './types.js'

/** Clearance between the wall face and the skin's back. */
export const SURFACE_REGION_OFFSET = 0.003
/** Thickness of the skin solid. */
export const SURFACE_REGION_SKIN = 0.002
/** v3.58.0: how far a SEATED skin's back stands inside its host's material (and a seated lining inside the reveal). */
export const SURFACE_REGION_SEAT = 0.002
/** v3.58.0: how far a seated skin runs past the end of its face, so its end cap is never in the plane of the face round the corner. */
export const SURFACE_REGION_SEAT_PAST = 0.0005

/** 1418: how much further out each `layer` of a zone laid over other finishes stands. */
export const SURFACE_REGION_LIFT = 0.006

const EPS = 1e-9

type AB = { a: number; b: number }

/** Sutherland–Hodgman clip of a convex polygon against an axis-aligned rectangle in (a, b). */
function clipToRect(poly: AB[], a0: number, a1: number, b0: number, b1: number): AB[] {
  const clip = (pts: AB[], inside: (p: AB) => boolean, cut: (p: AB, q: AB) => AB): AB[] => {
    const out: AB[] = []
    for (let i = 0; i < pts.length; i++) {
      const p = pts[i]
      const q = pts[(i + 1) % pts.length]
      const pin = inside(p)
      const qin = inside(q)
      if (pin) out.push(p)
      if (pin !== qin) out.push(cut(p, q))
    }
    return out
  }
  const lerpA = (p: AB, q: AB, a: number): AB => ({ a, b: p.b + ((a - p.a) * (q.b - p.b)) / (q.a - p.a) })
  const lerpB = (p: AB, q: AB, b: number): AB => ({ a: p.a + ((b - p.b) * (q.a - p.a)) / (q.b - p.b), b })
  let out = clip(poly, (p) => p.a >= a0 - EPS, (p, q) => lerpA(p, q, a0))
  out = clip(out, (p) => p.a <= a1 + EPS, (p, q) => lerpA(p, q, a1))
  out = clip(out, (p) => p.b >= b0 - EPS, (p, q) => lerpB(p, q, b0))
  out = clip(out, (p) => p.b <= b1 + EPS, (p, q) => lerpB(p, q, b1))
  // drop repeated points
  const dedup: AB[] = []
  for (const p of out) {
    const last = dedup[dedup.length - 1]
    if (!last || Math.abs(last.a - p.a) > EPS || Math.abs(last.b - p.b) > EPS) dedup.push(p)
  }
  if (dedup.length > 1 && Math.abs(dedup[0].a - dedup[dedup.length - 1].a) <= EPS && Math.abs(dedup[0].b - dedup[dedup.length - 1].b) <= EPS) dedup.pop()
  return dedup
}

const area = (p: readonly AB[]): number => {
  let s = 0
  for (let i = 0; i < p.length; i++) {
    const x = p[i]
    const y = p[(i + 1) % p.length]
    s += x.a * y.b - y.a * x.b
  }
  return Math.abs(s) / 2
}

/** Sutherland–Hodgman clip of any polygon by one half-plane `inside(p) >= 0` (a line given as a signed distance). */
function clipHalf(poly: AB[], dist: (p: AB) => number): AB[] {
  const out: AB[] = []
  for (let i = 0; i < poly.length; i++) {
    const p = poly[i]
    const q = poly[(i + 1) % poly.length]
    const dp = dist(p)
    const dq = dist(q)
    if (dp >= -EPS) out.push(p)
    if ((dp > EPS && dq < -EPS) || (dp < -EPS && dq > EPS)) {
      const t = dp / (dp - dq)
      out.push({ a: p.a + t * (q.a - p.a), b: p.b + t * (q.b - p.b) })
    }
  }
  return dedupe(out)
}
function dedupe(pts: AB[]): AB[] {
  const d: AB[] = []
  for (const p of pts) {
    const last = d[d.length - 1]
    if (!last || Math.abs(last.a - p.a) > EPS || Math.abs(last.b - p.b) > EPS) d.push(p)
  }
  if (d.length > 1 && Math.abs(d[0].a - d[d.length - 1].a) <= EPS && Math.abs(d[0].b - d[d.length - 1].b) <= EPS) d.pop()
  return d
}
/** Clip a polygon by a convex one (counter-clockwise or not: its orientation is taken from its area). */
function clipConvex(poly: AB[], convex: readonly AB[]): AB[] {
  const ccw = signed(convex) >= 0
  let out = poly
  for (let i = 0; i < convex.length && out.length >= 3; i++) {
    const p = convex[i]
    const q = convex[(i + 1) % convex.length]
    const s = ccw ? 1 : -1
    out = clipHalf(out, (x) => s * ((q.a - p.a) * (x.b - p.b) - (q.b - p.b) * (x.a - p.a)))
  }
  return out
}
const signed = (p: readonly AB[]): number => {
  let s = 0
  for (let i = 0; i < p.length; i++) {
    const x = p[i]
    const y = p[(i + 1) % p.length]
    s += x.a * y.b - y.a * x.b
  }
  return s / 2
}
/** Insert a vertex wherever an edge crosses one of the vertical lines `a = u` (computed from the original edge). */
function splitAtVerticals(poly: readonly AB[], us: readonly number[]): AB[] {
  const out: AB[] = []
  for (let i = 0; i < poly.length; i++) {
    const p = poly[i]
    const q = poly[(i + 1) % poly.length]
    out.push(p)
    const lo = Math.min(p.a, q.a)
    const hi = Math.max(p.a, q.a)
    const cut = us.filter((u) => u > lo + EPS && u < hi - EPS).sort((x, y) => (p.a < q.a ? x - y : y - x))
    for (const u of cut) out.push({ a: u, b: p.b + ((u - p.a) * (q.b - p.b)) / (q.a - p.a) })
  }
  return dedupe(out)
}

/**
 * v3.54.12 — a finish on a wall's END CAP (`face` START or END): the face across the wall's thickness where its
 * material stops, e.g. the end of a wall that holds a corner and so stands in the plane of the facade it meets. The
 * rect's `a` is ACROSS the thickness here (0 = the outer face, T = the inner face), `b` up as on the faces. The cap
 * plane is the wall's resolved end cut (`extent`), so a cap hidden by the neighbour that owns the corner is skinned
 * inside it and stays invisible; nothing is drawn where the wall's material is not. Openings do not cross a cap.
 */
function compileEndCapRegion(
  out: Triangle[],
  region: SurfaceRegion,
  f: ReturnType<typeof wallFrame>,
  T: number,
  ctx: { top: TopFunction; extent: WallExtent },
): Triangle[] {
  const start = region.face === 'START'
  const cut = start ? ctx.extent.start : ctx.extent.end
  const sign = start ? -1 : 1
  const p0 = Math.max(region.rect.a0, 0)
  const p1 = Math.min(region.rect.a1, T)
  const b0 = Math.max(region.rect.b0, 0)
  if (p1 - p0 <= EPS || T <= EPS) return out
  const aAt = (p: number): number => cut.outer + ((cut.inner - cut.outer) * p) / T
  const topAt = (p: number): number => Math.min(region.rect.b1, ctx.top(aAt(p), p))
  const t0 = topAt(p0)
  const t1 = topAt(p1)
  if (Math.max(t0, t1) - b0 <= 1e-6) return out
  // local frame: a across the thickness (world −n), b up, the extrusion away from the cap along the wall's axis
  const frame = { u: { x: -f.n.x, y: -f.n.y, z: -f.n.z }, up: f.up, n: { x: -sign * f.u.x, y: -sign * f.u.y, z: -sign * f.u.z } }
  const point = (p: number, b: number, s: number): Vec3 => wallPoint(f, aAt(p) + sign * s, b, p)
  const poly: AB[] = [
    { a: p0, b: b0 },
    { a: p1, b: b0 },
    { a: p1, b: Math.max(b0, t1) },
    { a: p0, b: Math.max(b0, t0) },
  ]
  extrudeLocalRegion(out, frame, point, poly, [], region.seated ? -SURFACE_REGION_SEAT : SURFACE_REGION_OFFSET, SURFACE_REGION_OFFSET + SURFACE_REGION_SKIN)
  return out
}

export function compileSurfaceRegion(
  region: SurfaceRegion,
  wall: Wall,
  level: Level,
  ctx: { top: TopFunction; topBreaks: readonly number[]; openings: readonly Opening[]; extent: WallExtent },
): Triangle[] {
  const out: Triangle[] = []
  const f = wallFrame(wall, level)
  const T = wall.thickness
  if (region.face === 'START' || region.face === 'END') return compileEndCapRegion(out, region, f, T, ctx)
  const outer = region.face === 'OUTER'
  const cFace = outer ? 0 : T
  // v3.58.0: a seated skin's back stands inside the wall, so the wall's own colour is not seen behind its ends
  const back = region.seated ? -SURFACE_REGION_SEAT : SURFACE_REGION_OFFSET
  const front = region.layer ? SURFACE_REGION_OFFSET + SURFACE_REGION_SKIN + region.layer * SURFACE_REGION_LIFT : SURFACE_REGION_OFFSET + SURFACE_REGION_SKIN
  const cLo = outer ? -front : T + back
  const cHi = outer ? -back : T + front
  const past = region.seated ? SURFACE_REGION_SEAT_PAST : 0
  const faceA0 = (outer ? ctx.extent.start.outer : ctx.extent.start.inner) - past
  const faceA1 = (outer ? ctx.extent.end.outer : ctx.extent.end.inner) + past
  const a0 = Math.max(region.rect.a0, faceA0)
  const a1 = Math.min(region.rect.a1, faceA1)
  const b0 = Math.max(region.rect.b0, 0)
  const b1 = region.rect.b1
  if (a1 - a0 <= EPS || b1 - b0 <= EPS) return out
  const top = (u: number): number => ctx.top(u, cFace)

  // a-breaks: the ends, the wall's top breaks inside, and every crossing of the top with b0 / b1
  const base = [a0, a1, ...ctx.topBreaks.filter((u) => u > a0 + EPS && u < a1 - EPS)].sort((x, y) => x - y)
  const crossings: number[] = []
  for (let i = 0; i + 1 < base.length; i++) {
    for (const b of [b0, b1]) {
      const d0 = top(base[i]) - b
      const d1 = top(base[i + 1]) - b
      if ((d0 < -EPS && d1 > EPS) || (d0 > EPS && d1 < -EPS)) crossings.push(base[i] + (d0 / (d0 - d1)) * (base[i + 1] - base[i]))
    }
  }
  const breaks = [...new Set([...base, ...crossings])].sort((x, y) => x - y)

  // runs of strips where the region has height (the top above b0)
  const alive = (u: number): boolean => Math.min(b1, top(u)) > b0 + 1e-6
  const runs: Array<[number, number]> = []
  for (let i = 0; i + 1 < breaks.length; i++) {
    if (!(alive(breaks[i]) && alive(breaks[i + 1]))) continue
    const last = runs[runs.length - 1]
    if (last && Math.abs(last[1] - breaks[i]) <= EPS) last[1] = breaks[i + 1]
    else runs.push([breaks[i], breaks[i + 1]])
  }
  const point = (a: number, b: number, c: number): Vec3 => wallPoint(f, a, b, c)
  // schema 1.9.0: the region's outline, cut to where the face has material (between its ends, under its top) strip by
  // strip — under each strip the top is one straight line, so the strip is convex and clips the outline exactly — the
  // strips' pieces one region (their shared edges cancel), every opening it overlaps left out of it
  if (region.outline) {
    const pieces: AB[][] = []
    // v3.58.0: a seated outline that ends at the face's end runs past it with the skin
    const ring: AB[] = past > 0 ? region.outline.map((p) => ({ a: p.a >= faceA1 - past - EPS ? p.a + past : p.a <= faceA0 + past + EPS ? p.a - past : p.a, b: p.b })) : region.outline
    const outline = splitAtVerticals(ring, breaks)
    for (const [ua, ub] of runs) {
      const us = breaks.filter((u) => u >= ua - EPS && u <= ub + EPS)
      for (let i = 0; i + 1 < us.length; i++) {
        const u0 = us[i]
        const u1 = us[i + 1]
        if (u1 - u0 <= EPS) continue
        const strip: AB[] = [
          { a: u0, b: b0 },
          { a: u1, b: b0 },
          { a: u1, b: Math.min(b1, top(u1)) },
          { a: u0, b: Math.min(b1, top(u0)) },
        ]
        const piece = clipConvex(outline, strip)
        if (piece.length >= 3 && Math.abs(signed(piece)) > 1e-9) pieces.push(piece)
      }
    }
    if (pieces.length === 0) return out
    const holes: AB[][] = []
    for (const o of ctx.openings) {
      const hole = clipConvex(ring, [
        { a: o.offset, b: o.sill },
        { a: o.offset + o.width, b: o.sill },
        { a: o.offset + o.width, b: openingHeadAt(o, o.offset + o.width) },
        { a: o.offset, b: openingHeadAt(o, o.offset) },
      ])
      const inFace = clipToRect(hole, a0, a1, b0, b1)
      if (inFace.length >= 3 && area(inFace) > 1e-9) holes.push(inFace)
    }
    extrudeLocalRegion(out, f, point, pieces[0], holes, cLo, cHi, pieces.slice(1))
    return out
  }
  for (const [ua, ub] of runs) {
    const us = breaks.filter((u) => u >= ua - EPS && u <= ub + EPS)
    const poly: AB[] = [
      { a: ua, b: b0 },
      { a: ub, b: b0 },
    ]
    for (let i = us.length - 1; i >= 0; i--) poly.push({ a: us[i], b: Math.min(b1, top(us[i])) })
    // holes: every opening of this wall, clipped to the run's rectangle
    const holes: AB[][] = []
    for (const o of ctx.openings) {
      const hole = clipToRect(
        [
          { a: o.offset, b: o.sill },
          { a: o.offset + o.width, b: o.sill },
          { a: o.offset + o.width, b: openingHeadAt(o, o.offset + o.width) },
          { a: o.offset, b: openingHeadAt(o, o.offset) },
        ],
        ua,
        ub,
        b0,
        b1,
      )
      if (hole.length >= 3 && area(hole) > 1e-9) holes.push(hole)
    }
    extrudeLocalRegion(out, f, point, poly, holes, cLo, cHi)
  }
  return out
}

/** v3.55.4: does `region` cover the face point (a, b)? Its outline when it has one, else its rect. */
export function regionCovers(region: SurfaceRegion, a: number, b: number): boolean {
  const { a0, a1, b0, b1 } = region.rect
  if (a < a0 || a > a1 || b < b0 || b > b1) return false
  const poly = region.outline
  if (!poly) return true
  let inside = false
  for (let i = 0, j = poly.length - 1; i < poly.length; j = i++) {
    const p = poly[i]
    const q = poly[j]
    if (p.b > b !== q.b > b && a < ((q.a - p.a) * (b - p.b)) / (q.b - p.b) + p.a) inside = !inside
  }
  return inside
}

/** How far outside an opening's edge the face is read for the finish its reveal takes. */
export const REVEAL_FINISH_SAMPLE_M = 0.04

/**
 * v3.55.4 (OWNER: "elewacja przy oknach jest czarna, a jak się przybliży, płaszczyzny przy oknie są białe"): a reveal
 * is finished as the face it opens through. For each edge of the opening (a jamb, the head, the sill) the face just
 * outside it is read: where an OUTER region covers it, a skin in that region's finish lines the reveal from the outer
 * face to the frame; where an INNER one does, from the frame to the inner face. The skin stands `SURFACE_REGION_OFFSET`
 * clear of the reveal and is `SURFACE_REGION_SKIN` thick, a closed box like the region's own skin, and runs past the
 * edge's ends by that much so neighbouring skins meet in the corner. The wall's solid is untouched.
 */
export function revealLinings(
  wall: Wall,
  level: Level,
  opening: Opening,
  regions: readonly SurfaceRegion[],
  frame: { c0: number; c1: number },
): Array<{ region: SurfaceRegion; triangles: Triangle[] }> {
  // the finish on top is the one that turns into the reveal
  const faces = regions.filter((r) => r.face === 'OUTER' || r.face === 'INNER').sort((x, y) => (y.layer ?? 0) - (x.layer ?? 0))
  if (faces.length === 0) return []
  const f = wallFrame(wall, level)
  const T = wall.thickness
  const o = opening
  const ring: AB[] = [
    { a: o.offset, b: o.sill },
    { a: o.offset + o.width, b: o.sill },
    { a: o.offset + o.width, b: openingHeadAt(o, o.offset + o.width) },
    { a: o.offset, b: openingHeadAt(o, o.offset) },
  ]
  const centre = { a: o.offset + o.width / 2, b: o.sill + o.height / 2 }
  const near = SURFACE_REGION_OFFSET
  const far = SURFACE_REGION_OFFSET + SURFACE_REGION_SKIN
  const byRegion = new Map<string, { region: SurfaceRegion; triangles: Triangle[] }>()
  for (let i = 0; i < 4; i++) {
    const p = ring[i]
    const q = ring[(i + 1) % 4]
    const len = Math.hypot(q.a - p.a, q.b - p.b)
    if (len < 1e-6) continue
    const t = { a: (q.a - p.a) / len, b: (q.b - p.b) / len }
    // the edge's normal in the face, turned away from the opening
    let m = { a: -t.b, b: t.a }
    const mid = { a: (p.a + q.a) / 2, b: (p.b + q.b) / 2 }
    if (m.a * (mid.a - centre.a) + m.b * (mid.b - centre.b) < 0) m = { a: -m.a, b: -m.b }
    const sample = { a: mid.a + m.a * REVEAL_FINISH_SAMPLE_M, b: mid.b + m.b * REVEAL_FINISH_SAMPLE_M }
    for (const side of ['OUTER', 'INNER'] as const) {
      const region = faces.find((r) => r.face === side && regionCovers(r, sample.a, sample.b))
      if (!region) continue
      // v3.58.0 (OWNER: "przy drzwiach też są szare przy ościeżnicach"): a seated lining runs on into the frame instead of
      // stopping 2 mm short of it, where the wall's own reveal showed as a light line round the frame
      const meet = region.seated ? -SURFACE_REGION_SEAT : 0.002
      const [cA, cB] = side === 'OUTER' ? [-far, frame.c0 - meet] : [frame.c1 + meet, T + far]
      if (cB - cA < 0.005) continue
      // into the opening by `near`..`far`, along the edge past both ends by `far`
      const start = { a: p.a - t.a * far - m.a * far, b: p.b - t.b * far - m.b * far }
      const origin = wallPoint(f, start.a, start.b, cA)
      const along = wallPoint(f, start.a + t.a * (len + 2 * far), start.b + t.b * (len + 2 * far), cA)
      // v3.58.0: a seated lining runs on into the reveal, so no slit beside the opening shows the wall's own colour
      const depth = region.seated ? far + SURFACE_REGION_SEAT : far - near
      const across = wallPoint(f, start.a + m.a * depth, start.b + m.b * depth, cA)
      const deep = wallPoint(f, start.a, start.b, cB)
      const sub = (x: Vec3, y: Vec3): Vec3 => ({ x: x.x - y.x, y: x.y - y.y, z: x.z - y.z })
      const g = byRegion.get(region.id) ?? { region, triangles: [] }
      frameBox(g.triangles, origin, sub(along, origin), sub(across, origin), sub(deep, origin))
      byRegion.set(region.id, g)
    }
  }
  return [...byRegion.values()].sort((x, y) => (x.region.id < y.region.id ? -1 : 1))
}
