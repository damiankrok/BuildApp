/**
 * The hipped roof over any outline: every side of it gets a slope of its own, all equally steep, and the slopes meet
 * where walls moving inwards at one speed would meet (the outline's straight skeleton). Hips run from the corners that
 * stand out, valleys from those that go in, ridges between walls that face each other.
 *
 * The outline shrinks until it is gone. Two things can happen on the way: a side shrinks to nothing, and its neighbours
 * meet; or a corner that goes in runs into the side across, and the outline falls apart in two. Houses are full of
 * equal sides and right angles, where many of these happen at one moment; so the sides are first turned by less than
 * anybody could measure, which puts them in an order, and what comes to lie closer than a millimetre is one point again.
 */
import type { Vec2 } from '@buildapp/model'
import { tidy } from './plan.js'
import { areaOf, isSimple } from './sketch-plan.js'

export type Meeting = { sides: [number, number]; a: Vec2; b: Vec2 }
export type Skeleton = {
  /** The slope over each side: its ring, anticlockwise, beginning with the side itself. Sides of one line have one slope between them, the first one's; the others' are empty. */
  faces: Vec2[][]
  /** Whose slope lies over each side. */
  over: number[]
  /** The lines two slopes meet in. */
  meetings: Meeting[]
}

type Line = { n: Vec2; u: Vec2; c: number; w: number }
type Corner = { from: Vec2; since: number }
/** The outline at some moment: its sides in order, and `corners[k]` between side k − 1 and side k. */
type Front = { sides: number[]; corners: Corner[] }

const NEAR = 1e-3
/** A side this short is gone: more than the sides are turned by, less than anybody draws. */
const SPENT = 1e-4
/** A corner faster than this runs along a ridge, between walls that face each other. */
const RACING = 1e3
const cross = (a: Vec2, b: Vec2): number => a.x * b.z - a.z * b.x
const dot = (a: Vec2, b: Vec2): number => a.x * b.x + a.z * b.z
const apart = (a: Vec2, b: Vec2): number => Math.hypot(a.x - b.x, a.z - b.z)

/** The skeleton of a simple, anticlockwise [ring] without straight corners; null when it cannot be told. */
export function skeletonOf(ring: readonly Vec2[]): Skeleton | null {
  for (let seed = 1; seed <= 40; seed++) {
    const found = attempt(ring, seed)
    if (found) return found
  }
  return null
}

function attempt(ring: readonly Vec2[], seed: number): Skeleton | null {
  // the same numbers for the same outline, every time
  let state = seed * 7919
  const slight = (): number => { state = (state * 48271) % 2147483647; return (state / 2147483647 - 0.5) * 2e-6 }
  /** The first side on the same line. */
  const wall = ring.map((a, i) => ring.findIndex((p, j) => j === i || (j < i && dot(dirOf(ring, j), dirOf(ring, i)) > 1 - 1e-9 && Math.abs(cross(dirOf(ring, j), { x: a.x - p.x, z: a.z - p.z })) < NEAR)))
  /** The same, or every other try each side for itself: what one way ends in a knot the other gets through. */
  const alike = seed % 2 === 0 ? ring.map((_, i) => i) : wall
  const lines: Line[] = []
  ring.forEach((a, i) => {
    if (alike[i] !== i) return void lines.push(lines[alike[i]])
    const b = ring[(i + 1) % ring.length]
    const l = apart(a, b)
    const e = slight()
    const u = { x: (b.x - a.x) / l - ((b.z - a.z) / l) * e, z: (b.z - a.z) / l + ((b.x - a.x) / l) * e }
    const n = { x: -u.z, z: u.x }
    lines.push({ n, u, c: dot(n, { x: (a.x + b.x) / 2, z: (a.z + b.z) / 2 }), w: 1 + slight() })
  })
  /** The corner of sides i and j as it moves: where it is at time t is `at + t · by`. */
  const moving = (i: number, j: number, corner: Corner): { at: Vec2; by: Vec2 } | null => {
    const [p, q] = [lines[i], lines[j]]
    // two pieces of one side, met again: straight in
    if (p === q) return { at: { x: corner.from.x - p.n.x * p.w * corner.since, z: corner.from.z - p.n.z * p.w * corner.since }, by: { x: p.n.x * p.w, z: p.n.z * p.w } }
    const d = cross(p.n, q.n)
    if (Math.abs(d) < 1e-11) return null
    const solve = (r: number, s: number): Vec2 => ({ x: (r * q.n.z - s * p.n.z) / d, z: (p.n.x * s - q.n.x * r) / d })
    return { at: solve(p.c, q.c), by: solve(p.w, q.w) }
  }
  const where = (m: { at: Vec2; by: Vec2 }, t: number): Vec2 => ({ x: m.at.x + m.by.x * t, z: m.at.z + m.by.z * t })

  const speed = (m: { by: Vec2 }): number => Math.hypot(m.by.x, m.by.z)
  /** [p] on the ridge from [a] to [b], or its end nearest to it or, some tries, the far one: only the whole can tell which. */
  const onRidge = (a: Vec2, b: Vec2, p: Vec2): Vec2 => {
    const l2 = (b.x - a.x) ** 2 + (b.z - a.z) ** 2
    const s = l2 < NEAR * NEAR ? 0 : ((p.x - a.x) * (b.x - a.x) + (p.z - a.z) * (b.z - a.z)) / l2
    if (s > 0 && s < 1) return p
    return (s >= 1) === (slight() > 0) ? b : a
  }

  const met: Meeting[] = []
  const meet = (i: number, j: number, a: Vec2, b: Vec2): void => void met.push({ sides: [i, j], a, b })
  const fronts: Array<{ front: Front; t: number }> = [{ front: { sides: ring.map((_, i) => i), corners: ring.map((p) => ({ from: p, since: 0 })) }, t: 0 }]
  for (let steps = 0; fronts.length > 0; steps++) {
    if (steps > 40 * ring.length) return null
    const { front, t } = fronts.pop()!
    const n = front.sides.length
    const side = (k: number): number => front.sides[(k + n) % n]
    // two walls across from each other, in however many pieces: the ridge between them
    const turns = front.sides.flatMap((s, k) => (alike[s] !== alike[side(k - 1)] ? [k] : []))
    if (turns.length < 2) return null
    if (new Set(front.sides.map((s) => alike[s])).size === 2) {
      if (turns.length > 2) return null
      const [p, q] = turns
      const [a, b] = [front.corners[p].from, front.corners[q].from]
      const l2 = Math.max(1e-12, (b.x - a.x) ** 2 + (b.z - a.z) ** 2)
      const on = (s: number): Vec2 => ({ x: a.x + (b.x - a.x) * s, z: a.z + (b.z - a.z) * s })
      // the pieces of either wall, each with the stretch of the ridge that lies in front of it
      const stretches = (first: number, last: number, from: number, to: number): Array<{ side: number; from: number; to: number }> => {
        const out: Array<{ side: number; from: number; to: number }> = []
        let at = from
        for (let k = first; k !== last; k = (k + 1) % n) {
          const next = (k + 1) % n
          const c = front.corners[next].from
          const s = next === last ? to : Math.min(1, Math.max(0, ((c.x - a.x) * (b.x - a.x) + (c.z - a.z) * (b.z - a.z)) / l2))
          out.push({ side: side(k), from: Math.min(at, s), to: Math.max(at, s) })
          if (next !== last) meet(side(k), side(next), c, on(s))
          at = s
        }
        return out
      }
      const here = stretches(p, q, 0, 1)
      for (const x of stretches(q, p, 1, 0)) for (const y of here) {
        const [s0, s1] = [Math.max(x.from, y.from), Math.min(x.to, y.to)]
        if (s1 >= s0) meet(x.side, y.side, on(s0), on(s1))
      }
      continue
    }
    const corners = front.sides.map((_, k) => moving(side(k - 1), side(k), front.corners[k]))
    if (corners.some((m) => m === null)) return null
    const m = corners as Array<{ at: Vec2; by: Vec2 }>
    const lengthOf = (k: number, at: number): number => { const [p, q] = [where(m[k], at), where(m[(k + 1) % n], at)]; return dot(lines[side(k)].u, { x: q.x - p.x, z: q.z - p.z }) }
    let next: { t: number; gone: number } | { t: number; corner: number; into: number } | null = null
    for (let k = 0; k < n; k++) {
      const [l0, l1] = [lengthOf(k, t), lengthOf(k, t + 1)]
      // between two pieces of one wall a side that is as good as gone would stay so for ever
      if (l0 > SPENT && l1 >= l0 - 1e-12) continue
      const at = l0 > SPENT ? t + l0 / (l0 - l1) : t
      if (!next || at < next.t) next = { t: at, gone: k }
    }
    for (let k = 0; k < n; k++) {
      if (cross(lines[side(k - 1)].u, lines[side(k)].u) >= 0) continue
      for (let j = 0; j < n; j++) {
        if (j === k || j === (k - 1 + n) % n) continue
        const l = lines[side(j)]
        const [d0, d1] = [0, 1].map((s) => { const p = where(m[k], t + s); return dot(l.n, p) - l.c - l.w * (t + s) })
        if (d0 < -1e-9 || d1 >= d0 - 1e-12) continue
        const at = t + Math.max(0, d0) / (d0 - d1)
        if (next && at >= next.t) continue
        const p = where(m[k], at)
        const along = dot(l.u, { x: p.x - where(m[j], at).x, z: p.z - where(m[j], at).z })
        if (along < -1e-9 || along > lengthOf(j, at) + 1e-9) continue
        next = { t: at, corner: k, into: j }
      }
    }
    if (!next || !Number.isFinite(next.t)) return null
    if ('gone' in next) {
      const k = next.gone
      // a corner between walls that face each other runs along their ridge too fast to be told where it is, and one between
      // two pieces of a wall tells nothing: ask a true one
      const ends = n === 3 ? [0, 1, 2] : [k, (k + 1) % n]
      const known = ends.filter((c) => alike[side(c - 1)] !== alike[side(c)] && speed(m[c]) < RACING).sort((p, q) => speed(m[p]) - speed(m[q]))[0]
      const x = known !== undefined ? where(m[known], next.t) : onRidge(front.corners[ends[0]].from, front.corners[ends[1]].from, where(m[ends[0]], next.t))
      if (n === 3) { for (let c = 0; c < 3; c++) meet(side(c - 1), side(c), front.corners[c].from, x); continue }
      meet(side(k - 1), side(k), front.corners[k].from, x)
      meet(side(k), side(k + 1), front.corners[(k + 1) % n].from, x)
      const sides = front.sides.filter((_, i) => i !== k)
      const left = front.corners.filter((_, i) => i !== k)
      left[k % (n - 1)] = { from: x, since: next.t }
      fronts.push({ front: { sides, corners: left }, t: next.t })
    } else {
      const { corner: k, into: j } = next
      const x = where(m[k], next.t)
      meet(side(k - 1), side(k), front.corners[k].from, x)
      // on from the corner to the side it ran into, and on from that side back to the corner
      const run = (from: number, to: number): number[] => { const out: number[] = []; for (let i = from; ; i = (i + 1) % n) { out.push(i); if (i === to) return out } }
      for (const part of [run(k, j), run(j, (k - 1 + n) % n)]) fronts.push({ front: { sides: part.map((i) => front.sides[i]), corners: part.map((i, c) => (c === 0 ? { from: x, since: next!.t } : front.corners[i])) }, t: next.t })
    }
  }
  return assembled(ring, wall, met)
}

/** The faces out of the lines round them, with points a millimetre apart made one. */
function assembled(ring: readonly Vec2[], wall: readonly number[], met: readonly Meeting[]): Skeleton | null {
  const points: Vec2[] = ring.map((p) => ({ x: p.x, z: p.z }))
  const pointOf = (p: Vec2): number => {
    if (!Number.isFinite(p.x + p.z)) return -1
    const i = points.findIndex((q) => apart(p, q) < NEAR)
    return i >= 0 ? i : points.push({ x: tidy(p.x), z: tidy(p.z) }) - 1
  }
  // pieces of one wall whose slopes came to lie side by side have one slope
  const over = ring.map((_, i) => i)
  for (let again = true; again; ) {
    again = false
    for (const { sides: [i, j], a, b } of met) if (wall[i] === wall[j] && over[i] !== over[j] && apart(a, b) >= NEAR) {
      const [to, from] = [Math.min(over[i], over[j]), Math.max(over[i], over[j])]
      over.forEach((o, k) => { if (o === from) over[k] = to })
      again = true
    }
  }
  const all = met.map((m) => ({ sides: m.sides.map((i) => over[i]) as [number, number], a: pointOf(m.a), b: pointOf(m.b) }))
  if (all.some((m) => m.a < 0 || m.b < 0)) return null
  let lines = all.filter((m) => m.a !== m.b && m.sides[0] !== m.sides[1])
  // where the line between two pieces of one slope ended nothing meets any more
  for (let k = ring.length; k < points.length; k++) {
    const here = lines.filter((m) => m.a === k || m.b === k)
    if (here.length !== 2 || !here[0].sides.every((s) => here[1].sides.includes(s))) continue
    const [a, b] = here.map((m) => (m.a === k ? m.b : m.a))
    lines = [...lines.filter((m) => !here.includes(m)), { sides: here[0].sides, a, b }]
  }
  // every point where the sides as they were drawn put it, and what comes together there one point
  for (let again = true; again; ) {
    again = false
    for (let k = ring.length; k < points.length; k++) {
      const round = [...new Set(lines.flatMap((m) => (m.a === k || m.b === k ? m.sides : [])))]
      const to = round.length > 2 ? level(ring, round) : null
      if (to && apart(to, points[k]) < 5 * NEAR) points[k] = to
      const one = points.findIndex((p, i) => i < k && apart(p, points[k]) < NEAR)
      const mine = lines.filter((m) => m.a === k || m.b === k)
      if (one < 0 || mine.length === 0) continue
      lines = lines.map((m) => ({ ...m, a: m.a === k ? one : m.a, b: m.b === k ? one : m.b })).filter((m) => m.a !== m.b)
      again = true
    }
  }
  // two slopes meet only where both are equally high, which is equally far in from their sides
  if (lines.some((m) => [m.a, m.b].some((k) => Math.abs(inFrom(ring, m.sides[0], points[k]) - inFrom(ring, m.sides[1], points[k])) > 5 * NEAR))) return null
  const faces: Vec2[][] = []
  for (let i = 0; i < ring.length; i++) {
    if (over[i] !== i) { faces.push([]); continue }
    const mine = lines.filter((m) => m.sides.includes(i))
    const others = over.flatMap((o, j) => (o === i && j !== i ? [j] : []))
    const goal = i
    let at = (i + 1) % ring.length
    const way = [i, at]
    while (at !== goal) {
      const j = others.indexOf(at)
      if (j >= 0) {
        others.splice(j, 1)
        at = (at + 1) % ring.length
        if (at !== goal) way.push(at)
        continue
      }
      const k = mine.findIndex((m) => m.a === at || m.b === at)
      if (k < 0) return null
      const [m] = mine.splice(k, 1)
      at = m.a === at ? m.b : m.a
      if (at !== goal) way.push(at)
    }
    const face = way.map((k) => points[k])
    if (mine.length > 0 || others.length > 0 || face.length < 3 || !isSimple(face)) return null
    faces.push(face)
  }
  if (Math.abs(faces.reduce((s, f) => s + areaOf(f), 0) - areaOf(ring)) > 1e-3 * areaOf(ring)) return null
  return { faces, over: [...over], meetings: lines.map((m) => ({ sides: m.sides, a: points[m.a], b: points[m.b] })) }
}

/** The point as far from every one of [sides] as from the others: where their slopes meet, now of the sides as they were drawn. */
function level(ring: readonly Vec2[], sides: readonly number[]): Vec2 | null {
  // least squares over n · p − t = c
  const M = [[0, 0, 0, 0], [0, 0, 0, 0], [0, 0, 0, 0]]
  for (const i of sides) {
    const u = dirOf(ring, i)
    const row = [-u.z, u.x, -1, -u.z * ring[i].x + u.x * ring[i].z]
    for (let r = 0; r < 3; r++) for (let c = 0; c < 4; c++) M[r][c] += row[r] * row[c]
  }
  for (let r = 0; r < 3; r++) {
    const best = [r, r + 1, r + 2].filter((k) => k < 3).sort((a, b) => Math.abs(M[b][r]) - Math.abs(M[a][r]))[0]
    ;[M[r], M[best]] = [M[best], M[r]]
    if (Math.abs(M[r][r]) < 1e-6) return null
    for (let k = 0; k < 3; k++) if (k !== r) { const f = M[k][r] / M[r][r]; for (let c = r; c < 4; c++) M[k][c] -= f * M[r][c] }
  }
  return { x: tidy(M[0][3] / M[0][0]), z: tidy(M[1][3] / M[1][1]) }
}

/**
 * The same roof with gables where it can have them: over a side whose slope is a triangle between two others, that
 * slope is left out and the two run on to the wall, their ridge with them. Null when it has no such side.
 */
export function gabled(ring: readonly Vec2[], s: Skeleton): (Skeleton & { gables: number[] }) | null {
  const n = ring.length
  let faces = s.faces.map((f) => [...f])
  let meetings = [...s.meetings]
  const gables: number[] = []
  const sideLength = (i: number): number => apart(ring[i], ring[(i + 1) % n])
  const facing = (i: number): number => dot(dirOf(ring, (i + n - 1) % n), dirOf(ring, (i + 1) % n))
  for (const i of ring.map((_, k) => k).sort((p, q) => facing(p) - facing(q) || sideLength(p) - sideLength(q))) {
    const [f, g] = [s.over[(i + n - 1) % n], s.over[(i + 1) % n]]
    if (faces[i].length !== 3 || gables.includes(f) || gables.includes(g) || f === g) continue
    // walls that run towards each other or beside each other, not one round the corner from the next
    if (facing(i) > -0.7) continue
    const [a, b, top] = faces[i]
    const ridge = meetings.find((m) => m.sides.includes(f) && m.sides.includes(g) && (apart(m.a, top) < NEAR || apart(m.b, top) < NEAR))
    if (!ridge) continue
    const far = apart(ridge.a, top) < NEAR ? ridge.b : ridge.a
    const d = { x: top.x - far.x, z: top.z - far.z }
    const side = { x: b.x - a.x, z: b.z - a.z }
    const k = cross(d, side)
    if (Math.abs(k) < 1e-9) continue
    const t = cross({ x: a.x - far.x, z: a.z - far.z }, d) / k
    if (!(t > 0.15 && t < 0.85)) continue
    const end = { x: tidy(a.x + side.x * t), z: tidy(a.z + side.z * t) }
    const next = faces.map((face, m) => (m === f || m === g ? straight(face.map((p) => (apart(p, top) < NEAR ? end : p))) : face))
    if (![next[f], next[g]].every((face) => face.length >= 3 && isSimple(face))) continue
    faces = next.map((face, m) => (m === i ? [] : face))
    meetings = meetings.filter((m) => !m.sides.includes(i)).map((m) => (m === ridge ? { ...m, a: end, b: far } : m))
    gables.push(i)
  }
  if (gables.length === 0) return null
  const area = faces.reduce((sum, f) => sum + (f.length > 2 ? areaOf(f) : 0), 0)
  return Math.abs(area - areaOf(ring)) < 1e-3 * areaOf(ring) ? { faces, over: s.over, meetings, gables } : null
}

const dirOf = (ring: readonly Vec2[], i: number): Vec2 => {
  const [a, b] = [ring[i], ring[(i + 1) % ring.length]]
  const l = apart(a, b)
  return { x: (b.x - a.x) / l, z: (b.z - a.z) / l }
}
const inFrom = (ring: readonly Vec2[], i: number, p: Vec2): number => cross(dirOf(ring, i), { x: p.x - ring[i].x, z: p.z - ring[i].z })
/** Without points said twice. */
const straight = (ring: Vec2[]): Vec2[] => ring.filter((p, i) => apart(p, ring[(i + 1) % ring.length]) >= NEAR)
