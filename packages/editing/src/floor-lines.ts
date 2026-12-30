/** Lines along the edge of a floor: how they go with it when its outline changes, and where another floor opens them. */
import { rounded, type Vec2 } from '@buildapp/model'
import { add2, dot2, len2, sub2, unit2 } from './roof-kit.js'

/** Where another floor goes on from a floor: along this stretch of its edge. */
export type Seam = { id: string; a: Vec2; b: Vec2 }

/** Is [p] within [reach] of the stretch from [a] to [b]? */
export function near(p: Vec2, a: Vec2, b: Vec2, reach: number): boolean {
  const u = unit2(sub2(b, a))
  const t = dot2(sub2(p, a), u)
  return t > -reach && t < len2(sub2(b, a)) + reach && Math.abs(across(p, a, u)) < reach
}
const across = (p: Vec2, a: Vec2, u: Vec2): number => (p.x - a.x) * u.z - (p.z - a.z) * u.x

/** [now] begun at the corner that answers to the first of [was]: a floor that was only turned or cut keeps its corners' order. */
export function matched(was: readonly Vec2[], now: readonly Vec2[]): Vec2[] {
  if (was.length !== now.length) return [...now]
  const n = now.length
  const cost = (k: number): number => was.reduce((s, p, i) => s + len2(sub2(p, now[(i + k) % n])), 0)
  const best = Array.from({ length: n }, (_, k) => k).sort((p, q) => cost(p) - cost(q) || p - q)[0]
  return now.map((_, i) => now[(i + best) % n])
}

/** Nearer than this to an end of its edge, a thing belongs to that end. */
const BY_END_M = 1

/**
 * Where a point near the edge of [was] is once the outline is [now], corner for corner: as far in from the edge it stood
 * at, in the same corner when it stood in one. Points further than [reach] from every edge go with the nearest corner.
 */
export function follow(was: readonly Vec2[], now: readonly Vec2[], reach: number): (p: Vec2) => Vec2 {
  const n = was.length
  if (now.length !== n) return (p) => p
  const by = was.map((p, i) => sub2(now[i], p))
  if (by.every((d) => len2(sub2(d, by[0])) < 1e-9)) return (p) => add2(p, by[0])
  const edges = was.map((a, i) => {
    const j = (i + 1) % n
    return { a, b: was[j], c: now[i], d: now[j], u: unit2(sub2(was[j], a)), v: unit2(sub2(now[j], now[i])), da: by[i], db: by[j] }
  })
  return (p) => {
    const at = edges.filter((e) => near(p, e.a, e.b, reach)).sort((e, k) => Math.abs(across(p, e.a, e.u)) - Math.abs(across(p, k.a, k.u)))
    if (at.length === 0) {
      const i = was.map((q, k) => [len2(sub2(p, q)), k]).sort((q, k) => q[0] - k[0])[0][1]
      return add2(p, by[i])
    }
    const e = at[0]
    const s = across(p, e.a, e.u)
    const k = at.find((x) => Math.abs(x.u.x * e.u.z - x.u.z * e.u.x) > 0.1)
    if (k) {
      // in a corner: where the two edges' own lines cross again
      const t = across(p, k.a, k.u)
      const d = e.v.x * k.v.z - e.v.z * k.v.x
      if (Math.abs(d) > 0.05) {
        // q·m1 = c1, q·m2 = c2 with m = (v.z, −v.x)
        const [c1, c2] = [e.c.x * e.v.z - e.c.z * e.v.x + s, k.c.x * k.v.z - k.c.z * k.v.x + t]
        return { x: (c1 * k.v.x - c2 * e.v.x) / (k.v.x * e.v.z - k.v.z * e.v.x), z: (c1 * k.v.z - c2 * e.v.z) / (k.v.x * e.v.z - k.v.z * e.v.x) }
      }
    }
    // near an end of its edge it goes with that end, as far from it as it was
    const [t, long, now] = [dot2(sub2(p, e.a), e.u), len2(sub2(e.b, e.a)), len2(sub2(e.d, e.c))]
    const inward = (at: number): Vec2 => add2(add2(e.c, e.v, at), { x: e.v.z, z: -e.v.x }, s)
    if (Math.min(t, long - t) < BY_END_M) return inward(Math.max(0, Math.min(now, t <= long - t ? t : now - (long - t))))
    // along an edge: over the same point of the plan where only the edge moved, further on where the edge went along
    const slid = Math.abs(dot2(e.da, e.v) - dot2(e.db, e.v)) < 1e-9 && len2(sub2(e.u, e.v)) < 1e-9 ? dot2(e.da, e.v) : 0
    const q = add2(p, e.v, slid)
    return add2(q, { x: e.v.z, z: -e.v.x }, s - across(q, e.c, e.v))
  }
}

/** Do two lines run the same way, or the same way back? */
export function sameLine(a: readonly Vec2[], b: readonly Vec2[], within = 0.03): boolean {
  if (a.length !== b.length) return false
  const alike = (q: readonly Vec2[]): boolean => a.every((p, i) => len2(sub2(p, q[i])) < within)
  return alike(b) || alike([...b].reverse())
}

/** What is left of a line once the seams are taken out of it. */
export function cutOut(line: readonly Vec2[], seams: readonly Seam[]): Vec2[][] {
  let left: Vec2[][] = [[...line]]
  for (const s of seams) left = left.flatMap((l) => without(l, s))
  return left.filter((l) => l.slice(1).reduce((sum, p, i) => sum + len2(sub2(p, l[i])), 0) > 0.15)
}

/** The gap is a hand wider than the way through is not: the end posts stand clear of it. */
function without(line: readonly Vec2[], s: Seam): Vec2[][] {
  const u = unit2(sub2(s.b, s.a))
  const L = len2(sub2(s.b, s.a))
  const out: Vec2[][] = []
  let now: Vec2[] = [line[0]]
  for (let i = 0; i + 1 < line.length; i++) {
    const [a, b] = [line[i], line[i + 1]]
    const [ta, tb] = [dot2(sub2(a, s.a), u), dot2(sub2(b, s.a), u)]
    const [sa, sb] = [across(a, s.a, u), across(b, s.a, u)]
    const along = Math.abs(sa) < 0.16 && Math.abs(sb) < 0.16 && Math.abs(tb - ta) > 1e-6
    const [k0, k1] = along ? [(0 - ta) / (tb - ta), (L - ta) / (tb - ta)].sort((p, q) => p - q) : [1, 1]
    if (along && k0 < 1 && k1 > 0) {
      if (k0 > 0) { now.push(add2(a, sub2(b, a), k0)); }
      if (now.length > 1) out.push(now)
      now = k1 < 1 ? [add2(a, sub2(b, a), k1), b] : [b]
    } else now.push(b)
  }
  if (now.length > 1) out.push(now)
  return out
}

const crossing = (a: Vec2, u: Vec2, b: Vec2, v: Vec2): Vec2 | null => {
  const d = u.x * v.z - u.z * v.x
  return Math.abs(d) < 1e-6 ? null : add2(a, u, ((b.x - a.x) * v.z - (b.z - a.z) * v.x) / d)
}

/** A line that goes round its corners in short pieces, with the corners it goes round. */
export function sharpened(line: readonly Vec2[]): Vec2[] {
  const way = line.slice(1).map((p, i) => unit2(sub2(p, line[i])))
  const soft = (i: number): boolean => i > 0 && i < line.length - 1 && dot2(way[i - 1], way[i]) < 1 - 1e-6 && dot2(way[i - 1], way[i]) > Math.cos((20 * Math.PI) / 180)
  const out: Vec2[] = []
  for (let i = 0; i < line.length; i++) {
    if (!soft(i)) { out.push(line[i]); continue }
    let j = i
    while (soft(j + 1)) j++
    const c = j > i ? crossing(line[i], way[i - 1], line[j], way[j]) : null
    if (c) out.push(c)
    else for (let k = i; k <= j; k++) out.push(line[k])
    i = j
  }
  return out
}

/** Railings along an outline whose corners are round: those that met in such a corner are one now, one that ended there ends where it is still straight. */
export function roundedWith<R>(outline: readonly Vec2[], radii: readonly number[], lines: ReadonlyArray<{ r: R; line: Vec2[] }>): Array<{ r: R; line: Vec2[] }> {
  const IN = 0.25
  const round = (p: Vec2): number => { const i = outline.findIndex((c, k) => (radii[k] ?? 0) > 1e-6 && len2(sub2(c, p)) < IN); return i }
  let left = lines.map((l) => ({ ...l }))
  for (let again = true; again; ) {
    again = false
    for (const a of left) for (const b of left) {
      if (again || a === b) continue
      for (const [p, q] of [[a.line, b.line], [a.line, [...b.line].reverse()], [[...a.line].reverse(), b.line], [[...a.line].reverse(), [...b.line].reverse()]]) {
        const [e, s] = [p[p.length - 1], q[0]]
        if (again || round(e) < 0 || round(e) !== round(s) || len2(sub2(e, s)) > IN) continue
        const c = crossing(p[p.length - 2], unit2(sub2(e, p[p.length - 2])), s, unit2(sub2(q[1], s))) ?? e
        a.line = [...p.slice(0, -1), c, ...q.slice(1)]
        left = left.filter((x) => x !== b)
        again = true
      }
    }
  }
  return left.map(({ r, line }) => {
    const at = line.map((p, i) => {
      const k = round(p)
      if (k < 0) return { p, radius: 0 }
      if (i > 0 && i < line.length - 1) return { p, radius: Math.max(0.05, radii[k] - 0.05) }
      const next = line[i === 0 ? 1 : i - 1]
      const back = Math.min(radii[k], len2(sub2(next, p)) - 0.2)
      return { p: back > 0 ? add2(p, unit2(sub2(next, p)), back) : p, radius: 0 }
    })
    const arc = rounded(at.map((x) => x.p), at.map((x, i) => (i === 0 || i === at.length - 1 ? 0 : x.radius)))
    return { r, line: arc }
  })
}

/** Has an outline changed the way its edges run, corner for corner? Then what is on it goes with its corners, not with its box. */
export const askew = (was: readonly Vec2[], now: readonly Vec2[]): boolean =>
  was.length === now.length && was.some((p, i) => dot2(unit2(sub2(was[(i + 1) % was.length], p)), unit2(sub2(now[(i + 1) % now.length], now[i]))) < 1 - 1e-6)
