/**
 * A gable frame — the plate with two legs and a band along the rakes that edges a gable (`GABLE_FRAME`) — fitted again to
 * a roof that changed: its band runs under the covering as before and as deep, its legs stay as wide and as low, each on
 * its own side wall, and its back stays on the gable wall behind it.
 */
import type { Vec2, WallPanel, WallPanelProfilePoint } from '@buildapp/model'
import { balconyOf } from './floors.js'
import { leaningAs, uprightFrame } from './frame-legs.js'
import { covers, type Cover } from './roof-carry.js'
import { wallNormal } from './roof-net.js'
import { add2, clamp, dot2, len2, put, sub2, unit2, type Model } from './roof-kit.js'

const profile = (points: readonly WallPanelProfilePoint[], u: number): number => {
  if (u <= points[0].u) return points[0].y
  for (let i = 0; i + 1 < points.length; i++) if (u <= points[i + 1].u) return points[i].y + ((points[i + 1].y - points[i].y) * (u - points[i].u)) / Math.max(1e-9, points[i + 1].u - points[i].u)
  return points[points.length - 1].y
}

/** The covering's top along a gable's face line, as the two rakes it makes: where they start, meet and end. */
export type Rakes = { from: number; peak: number; to: number; at(c: number): number }

export function rakesOver(list: readonly Cover[], origin: Vec2, u: Vec2, inward: Vec2, around: number): Rakes | null {
  // the slopes whose outline crosses the face line a hair behind the face
  const p = add2(origin, inward, 0.01)
  const spans: Array<{ lo: number; hi: number; cover: Cover }> = []
  for (const cover of list) {
    const cuts: number[] = []
    const ring = cover.outline
    for (let i = 0; i < ring.length; i++) {
      const [a, b] = [ring[i], ring[(i + 1) % ring.length]]
      const [da, db] = [dot2(sub2(a, p), inward), dot2(sub2(b, p), inward)]
      if (da > 0 === db > 0) continue
      const k = da / (da - db)
      cuts.push(dot2(sub2(add2(a, sub2(b, a), k), p), u))
    }
    cuts.sort((x, y) => x - y)
    for (let i = 0; i + 1 < cuts.length; i += 2) if (cuts[i + 1] - cuts[i] > 0.02) spans.push({ lo: cuts[i], hi: cuts[i + 1], cover })
  }
  spans.sort((a, b) => a.lo - b.lo)
  const k = spans.findIndex((s) => s.lo - 0.01 <= around && s.hi + 0.01 >= around)
  if (k < 0) return null
  let [i, j] = [k, k]
  while (i > 0 && Math.abs(spans[i - 1].hi - spans[i].lo) < 5e-3) i--
  while (j + 1 < spans.length && Math.abs(spans[j + 1].lo - spans[j].hi) < 5e-3) j++
  const run = spans.slice(i, j + 1)
  const y = (s: (typeof run)[number], c: number): number => s.cover.topAt(add2(p, u, c))
  const at = (c: number): number => {
    const s = run.find((x) => c >= x.lo - 1e-9 && c <= x.hi + 1e-9) ?? (c < run[0].lo ? run[0] : run[run.length - 1])
    // a roof stated whole is one cover with its ridge inside it; a plane is itself
    return y(s, c)
  }
  const [from, to] = [run[0].lo, run[run.length - 1].hi]
  const e = 1e-3
  const [s0, s1] = [(at(from + e) - at(from)) / e, (at(to) - at(to - e)) / e]
  if (Math.abs(s0 - s1) < 1e-6) return null
  const peak = (at(to) - at(from) + s0 * from - s1 * to) / (s0 - s1)
  return { from, peak, to, at }
}

/** The frames of [draft] fitted to its roofs, from how they sat on the roofs of [before]. */
export function refitFrames(before: Model, draft: Model): Model {
  const frames = draft.wallPanels.filter((p) => p.role === 'GABLE_FRAME')
  if (frames.length === 0) return draft
  const [was, is] = [covers(before), covers(draft)]
  const wallMoves = draft.walls.flatMap((w) => {
    const o = before.walls.find((x) => x.id === w.id)
    if (!o || w.kind !== 'EXTERIOR') return []
    const n = wallNormal(o)
    return [{ n, at: dot2(o.start, n), by: dot2(sub2(w.start, o.start), n) }]
  })
  /** How far the exterior wall facing [n] whose outer line lies at [at] moved out. */
  const wallMove = (n: Vec2, at: number, tol = 0.03): number | undefined => {
    const hits = wallMoves.filter((w) => dot2(w.n, n) > 0.999 && Math.abs(w.at - at) < tol)
    return hits.length > 0 ? hits.sort((a, b) => Math.abs(b.by) - Math.abs(a.by))[0].by : undefined
  }
  const next: WallPanel[] = []
  for (const now of frames) {
    const had = before.wallPanels.find((p) => p.id === now.id)
    if (!had) continue
    // a leg that leans is fitted standing under its band's end, and leans out from there again
    const [f, o] = [uprightFrame(now), uprightFrame(had)]
    const u = unit2(sub2(o.end, o.start))
    const L = len2(sub2(o.end, o.start))
    const n = { x: u.z, z: -u.x }
    const inward = { x: -n.x, z: -n.z }
    const r0 = rakesOver(was, o.start, u, inward, L / 2)
    if (!r0) continue
    // the edge of the covering over the face, and how far the face stood behind it
    const reachOf = (list: readonly Cover[], c: Vec2): number | undefined => {
      const on = list.filter((x) => [0.02, o.thickness / 2, o.thickness + 0.05].some((back) => x.covers(add2(c, inward, back))))
      return on.length > 0 ? Math.max(...on.flatMap((x) => x.outline.map((q) => dot2(q, n)))) : undefined
    }
    const c0 = add2(o.start, u, r0.peak + 0.05)
    const e0 = reachOf(was, c0)
    const back0 = dot2(o.start, n) - o.thickness
    const wallBy = wallMove(n, back0) ?? 0
    const e1 = reachOf(is, add2(c0, n, wallBy))
    if (e0 === undefined || e1 === undefined) continue
    const faceBy = e1 - e0
    const thickness = o.thickness + faceBy - wallBy
    const origin = add2(o.start, n, faceBy)
    const around = r0.peak
    const r1 = rakesOver(is, origin, u, inward, around) ?? rakesOver(is, origin, u, inward, r0.from + 0.1)
    if (!r1 || thickness < 0.05) continue
    // two surfaces that touch are measured apart by a hair, never into each other
    const cap = r0.at(r0.peak) - profile(o.top, r0.peak) + 1e-6
    const band = profile(o.top, r0.peak) - profile(o.bottom, r0.peak)
    const bandBottom0 = (c: number): number => r0.at(c) - cap - band
    // the legs: the stretches of the underside that lie well under the band
    const legs: Array<{ lo: number; hi: number; base: number }> = []
    for (let i = 0; i + 1 < o.bottom.length; i++) {
      const [a, b] = [o.bottom[i], o.bottom[i + 1]]
      if (Math.abs(a.y - b.y) > 1e-6 || bandBottom0((a.u + b.u) / 2) - a.y < 0.2) continue
      const last = legs[legs.length - 1]
      if (last && Math.abs(last.hi - a.u) < 1e-6 && Math.abs(last.base - a.y) < 1e-6) last.hi = b.u
      else legs.push({ lo: a.u, hi: b.u, base: a.y })
    }
    const start0 = dot2(o.start, u)
    const moved = legs.map((g) => {
      const first = (g.lo + g.hi) / 2 < L / 2
      const out = first ? { x: -u.x, z: -u.z } : u
      const at = start0 + (first ? g.lo : g.hi)
      const by = (wallMove(out, first ? -at : at, 0.06) ?? (first ? r0.from - r1.from : r1.to - r0.to)) * (first ? -1 : 1)
      return { lo: g.lo + by, hi: g.hi + by, base: g.base }
    })
    const [from, to] = [r1.from, r1.to]
    if (moved.some((g) => g.lo < from - 1e-3 || g.hi > to + 1e-3)) {
      for (const g of moved) {
        g.lo = Math.max(g.lo, from)
        g.hi = Math.min(g.hi, to)
      }
    }
    const step = 0.002
    const underBand = (c: number): number => r1.at(c) - cap - band
    const legAt = (c: number): { lo: number; hi: number; base: number } | undefined => moved.find((g) => c >= g.lo - 1e-9 && c <= g.hi + 1e-9 && g.hi - g.lo > 0.02)
    const marks = [from, r1.peak, to, ...moved.flatMap((g) => [g.lo, g.hi, ...(g.lo - step > from ? [g.lo - step] : []), ...(g.hi + step < to ? [g.hi + step] : [])])]
    const us = [...new Set(marks.map((c) => Math.round(c * 1e6) / 1e6))].filter((c) => c >= from - 1e-9 && c <= to + 1e-9).sort((a, b) => a - b)
    const bottom = us.map((c) => ({ u: c - us[0], y: Math.min(legAt(c)?.base ?? underBand(c), underBand(c)) }))
    const top = [from, r1.peak, to].map((c) => ({ u: Math.round(c * 1e6) / 1e6 - us[0], y: r1.at(c) - cap }))
    const startAt = add2(origin, u, us[0])
    const endAt = add2(origin, u, us[us.length - 1])
    // the length the panel is measured by is the distance of its ends
    const length = len2(sub2(endAt, startAt))
    bottom[bottom.length - 1].u = length
    top[top.length - 1].u = length
    next.push(leaningAs({ ...f, start: startAt, end: endAt, thickness, bottom, top }, now))
  }
  return put(draft, 'wallPanels', ...next)
}

/** The free inner faces of a frame's legs: plan lines a balcony between them ends at. */
function legFaces(p: WallPanel): Array<{ at: Vec2; u: Vec2; n: Vec2; depth: number }> {
  const u = unit2(sub2(p.end, p.start))
  const n = { x: u.z, z: -u.x }
  const out: Array<{ at: Vec2; u: Vec2; n: Vec2; depth: number }> = []
  for (let i = 0; i + 1 < p.bottom.length; i++) {
    const [a, b] = [p.bottom[i], p.bottom[i + 1]]
    if (b.u - a.u > 0.01 || Math.abs(a.y - b.y) < 0.5) continue
    out.push({ at: add2(p.start, u, a.y < b.y ? a.u : b.u), u: a.y < b.y ? u : { x: -u.x, z: -u.z }, n, depth: p.thickness })
  }
  return out
}

/** A balcony that spans from leg to leg of a gable frame spans from leg to leg still, and its railing with it. */
export function betweenLegs(before: Model, draft: Model): Model {
  let out = draft
  for (const f of before.wallPanels) {
    const g = f.role === 'GABLE_FRAME' ? draft.wallPanels.find((p) => p.id === f.id) : undefined
    if (!g) continue
    const [was, is] = [legFaces(f), legFaces(g)]
    if (was.length !== is.length) continue
    was.forEach((w, i) => {
      const by = dot2(sub2(is[i].at, w.at), w.u)
      if (Math.abs(by) < 1e-6) return
      for (const b of before.balconies) {
        const now = out.balconies.find((x) => x.id === b.id)
        if (!now) continue
        const line = dot2(w.at, w.u)
        const [lo, hi] = Math.abs(w.u.x) > 0.5 ? [b.footprint.minX, b.footprint.maxX] : [b.footprint.minZ, b.footprint.maxZ]
        const side = w.u.x + w.u.z > 0 ? lo : -hi
        const depth = Math.abs(w.n.x) > 0.5 ? [b.footprint.minX, b.footprint.maxX] : [b.footprint.minZ, b.footprint.maxZ]
        const back = dot2(w.at, w.n)
        const over = depth.map((v) => back - v * (w.n.x + w.n.z)).sort((x, y) => x - y)
        if (Math.abs(side - line) > 0.03 || over[1] < 0.05 || over[0] > w.depth - 0.05) continue
        const key = Math.abs(w.u.x) > 0.5 ? (w.u.x > 0 ? 'minX' : 'maxX') : w.u.z > 0 ? 'minZ' : 'maxZ'
        const along = (p: Vec2): Vec2 => (Math.abs(dot2(p, w.u) - line) < 0.15 ? add2(p, w.u, by) : p)
        const footprint = { ...now.footprint, [key]: now.footprint[key] + by * (w.u.x + w.u.z) }
        out = put(out, 'balconies', now.outline ? balconyOf(now, now.outline.map((p) => (Math.abs(dot2(p, w.u) - side) < 0.02 ? add2(p, w.u, by) : p))) : { ...now, footprint })
        out = put(out, 'railings', ...out.railings.filter((r) => r.hostId === b.id).map((r) => ({ ...r, start: along(r.start), end: along(r.end), ...(r.path ? { path: r.path.map(along) } : {}) })))
      }
      // a finish on the wall behind the frame that began at the leg begins at the leg
      for (const x of draft.walls) {
        const n = wallNormal(x)
        if (x.kind !== 'EXTERIOR' || dot2(n, w.n) < 0.999 || Math.abs(dot2(sub2(x.start, w.at), w.n) + g.thickness) > 0.05) continue
        const u = unit2(sub2(x.end, x.start))
        const L = len2(sub2(x.end, x.start))
        const a0 = dot2(sub2(w.at, x.start), u)
        const da = by * dot2(w.u, u)
        const shift = (a: number): number => (Math.abs(a - a0) < 0.06 ? clamp(a + da, 0, L) : a)
        for (const r of out.surfaceRegions) {
          if (r.hostId !== x.id || r.face !== 'OUTER' || r.spread) continue
          const outline = r.outline?.map((q) => ({ ...q, a: shift(q.a) }))
          const rect = { ...r.rect, a0: shift(r.rect.a0), a1: shift(r.rect.a1) }
          if (rect.a1 - rect.a0 > 0.02 && (rect.a0 !== r.rect.a0 || rect.a1 !== r.rect.a1 || JSON.stringify(outline) !== JSON.stringify(r.outline))) out = put(out, 'surfaceRegions', { ...r, rect, ...(outline ? { outline } : {}) })
        }
      }
    })
  }
  return out
}
