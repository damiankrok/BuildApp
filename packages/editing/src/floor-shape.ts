/**
 * What a floor outside the house may become besides wider and deeper: every free corner goes by itself, every free edge
 * that is not square to the house goes by itself, it turns where it stands, its corners grow round, and it is carried on
 * to the surface beside it — another floor, a flat roof, a wall — as one with it.
 */
import { polygonArea, polygonIsSimple, type Vec2 } from '@buildapp/model'
import { edgesOf, freeSides, heldAt, outlineFrom, reachOf, roundingOf, runsInto, seamsOf, surfacesBeside, type Edge, type Floor } from './floors.js'
import type { EditParam } from './protocol.js'
import { wallNormal } from './roof-net.js'
import { add2, at3, deg, dot2, elevationOf, len2, r6, rad, reach, sub2, unit2, type HandleSpec, type Model, type NumberSpec, type Snap } from './roof-kit.js'

type Values = Record<string, unknown>

/** So many corners have handles of their own: a floor with more of them would be all handles. */
const MOST = 8
const GOES_M = 4
const SHORTEST_EDGE_M = 0.05
const SHARPEST = Math.sin(rad(8))
/** A floor held at one wall turns so far and still stands against it; one that is held nowhere goes round. */
const TURN_HELD = 60
/** Across so much air a floor is carried on to the next surface, when their tops differ by no more than a step. */
const ACROSS_M = 4
const STEP_M = 0.4

const areaOf = (o: readonly Vec2[]): number => Math.abs(polygonArea(o))

/** Is it still a floor: no edge too short to stand on, no corner like a needle, nothing in its way? */
function sound(m: Model, f: Floor, outline: readonly Vec2[]): boolean {
  const n = outline.length
  if (n < 3 || !polygonIsSimple(outline) || areaOf(outline) < 0.3) return false
  for (let i = 0; i < n; i++) {
    const [a, p, b] = [outline[(i + n - 1) % n], outline[i], outline[(i + 1) % n]]
    if (len2(sub2(b, p)) < SHORTEST_EDGE_M) return false
    const [u, v] = [unit2(sub2(a, p)), unit2(sub2(b, p))]
    if (dot2(u, v) > 0 && Math.abs(u.x * v.z - u.z * v.x) < SHARPEST) return false
  }
  return runsInto(m, f, outline) === null
}

/**
 * The floor with a corner wherever a wall behind one of its edges ends: a balcony drawn out of its nook has sides of its own
 * from there on, though the model says it with four corners.
 */
export function asHeld(m: Model, f: Floor): Floor {
  const edges = edgesOf(m, f, true)
  const outline = edges.flatMap((e): Vec2[] => {
    const L = len2(sub2(e.b, e.a))
    const steps = Math.min(200, Math.ceil(L / 0.05))
    if (L < 0.5) return [e.a]
    const u = unit2(sub2(e.b, e.a))
    const held = (t: number): boolean => heldAt(m, f, add2(add2(e.a, u, t), e.out, 0.04))
    const at: number[] = []
    let last = held(L * 0.5 / steps)
    for (let k = 1; k < steps; k++) {
      const now = held((L * (k + 0.5)) / steps)
      if (now === last) continue
      let [lo, hi] = [(L * (k - 0.5)) / steps, (L * (k + 0.5)) / steps]
      for (let i = 0; i < 12; i++) { const mid = (lo + hi) / 2; if (held(mid) === last) lo = mid; else hi = mid }
      at.push(Math.round(hi * 1000) / 1000)
      last = now
    }
    // a door leaf's width of something behind it, or free, is not a side
    const cuts = [0, ...at, L]
    const kept = at.filter((t, i) => t - cuts[i] > 0.25 && cuts[i + 2] - t > 0.25)
    return [e.a, ...(at.length > 2 ? [] : kept).map((t) => { const p = add2(e.a, u, t); return { x: r6(p.x), z: r6(p.z) } })]
  })
  if (outline.length === f.outline.length || (f.o.cornerRadii?.some((r) => r > 0) ?? false)) return f
  return { ...f, outline }
}

/** No corner where the edge only goes on: what [asHeld] put in goes again when nothing came of it. */
export function plainly(outline: readonly Vec2[]): Vec2[] {
  const n = outline.length
  const kept = outline.filter((p, i) => {
    const [a, b] = [outline[(i + n - 1) % n], outline[(i + 1) % n]]
    const [u, v] = [unit2(sub2(p, a)), unit2(sub2(b, p))]
    return Math.abs(u.x * v.z - u.z * v.x) > 1e-5 || dot2(u, v) < 0
  })
  return kept.length >= 3 ? kept : [...outline]
}

// --- corners ----------------------------------------------------------------------------------------------------------

type Corner = { i: number; at: Vec2; ways: Array<{ key: string; along: Vec2 }> }

/** The corners that go: freely where both edges are free, along the wall where one of them stands against it. */
function cornersOf(edges: readonly Edge[]): Corner[] {
  const n = edges.length
  if (n > MOST) return []
  return edges.flatMap((e, i): Corner[] => {
    const before = edges[(i + n - 1) % n]
    if (!e.free && !before.free) return []
    if (dot2(e.out, before.out) > 0.9999) return []
    if (e.free && before.free) return [{ i, at: e.a, ways: [{ key: `corner${i + 1}Along`, along: { x: 1, z: 0 } }, { key: `corner${i + 1}Out`, along: { x: 0, z: 1 } }] }]
    const held = e.free ? before : e
    const u = unit2(sub2(held.b, held.a))
    return [{ i, at: e.a, ways: [{ key: `corner${i + 1}Along`, along: Math.abs(u.x) >= Math.abs(u.z) ? (u.x < 0 ? { x: -u.x, z: -u.z } : u) : u.z < 0 ? { x: -u.x, z: -u.z } : u }] }]
  })
}

const cornerMoved = (outline: readonly Vec2[], i: number, by: Vec2): Vec2[] => outline.map((p, k) => (k === i ? { x: r6(p.x + by.x), z: r6(p.z + by.z) } : p))

/** Where a corner makes one of its edges square to the other, or to the house. */
function squares(outline: readonly Vec2[], i: number, way: Vec2): Snap[] {
  const n = outline.length
  return [outline[(i + n - 1) % n], outline[(i + 1) % n]].flatMap((q): Snap[] => { const by = dot2(sub2(q, outline[i]), way); return Math.abs(by) < GOES_M && Math.abs(by) > 1e-4 ? [{ value: r6(by), code: 'RIGHT_ANGLE' }] : [] })
}

// --- edges ------------------------------------------------------------------------------------------------------------

/** The free edges no side of the floor stands for: those that run aslant, and those that lie further in. */
function edgesAlone(m: Model, f: Floor, edges: readonly Edge[]): Edge[] {
  if (edges.length > MOST) return []
  const sides = freeSides(m, f)
  return edges.filter((e) => e.free && !sides.some((s) => dot2(s.out, e.out) > 0.9999 && Math.abs(dot2(e.a, s.out) - reachOf(f.outline, s.out)) < 1e-3))
}

/** An edge moved out by so much: its ends slide along the edges beside it. */
export function edgeMoved(outline: readonly Vec2[], i: number, out: Vec2, by: number): Vec2[] {
  const n = outline.length
  const slid = (at: number, from: number): Vec2 => {
    const [p, q] = [outline[at], outline[from]]
    const u = unit2(sub2(p, q))
    const k = dot2(u, out)
    const d = Math.abs(k) > 0.35 ? add2(p, u, by / k) : add2(p, out, by)
    return { x: r6(d.x), z: r6(d.z) }
  }
  const j = (i + 1) % n
  const [a, b] = [slid(i, (i + n - 1) % n), slid(j, (j + 1) % n)]
  // where the edge beside it runs on in the same line (it stands against a wall there) the two part with a step
  const straight = (p: Vec2, q: Vec2): boolean => Math.abs(dot2(unit2(sub2(q, p)), out)) < 0.02
  const [sa, sb] = [straight(outline[i], outline[(i + n - 1) % n]), straight(outline[j], outline[(j + 1) % n])]
  return outline.flatMap((p, k) => (k === i ? (sa && Math.abs(by) > 1e-6 ? [p, a] : [a]) : k === j ? (sb && Math.abs(by) > 1e-6 ? [b, p] : [b]) : [p]))
}

// --- turning ----------------------------------------------------------------------------------------------------------

/** `chain`: the corners that turn, from the wall round to the wall; `rest`: those that stay in the nook behind it. */
type Turning = { about: Vec2; now: number; held: { at: Vec2; out: Vec2 } | null; chain: Vec2[]; rest: Vec2[] }

const folded = (d: number): number => { let v = d; while (v > 90) v -= 180; while (v <= -90) v += 180; return v }

/**
 * How a floor stands, and what it turns about: its own middle where nothing holds it, the middle of where it is held at one
 * wall, and the mouth of a nook it was drawn out of. Null: held round a corner, it has nowhere to turn.
 */
function turningOf(f: Floor, edges: readonly Edge[]): Turning | null {
  const n = edges.length
  if (edges.every((e) => e.free)) {
    const long = [...edges].sort((p, q) => len2(sub2(q.b, q.a)) - len2(sub2(p.b, p.a)))[0]
    const d = sub2(long.b, long.a)
    const raw = folded(deg(Math.atan2(d.z, d.x)))
    const c = f.outline.reduce((s, p) => add2(s, p, 1 / n), { x: 0, z: 0 })
    return { about: c, now: raw > 45 ? raw - 90 : raw <= -45 ? raw + 90 : raw, held: null, chain: [...f.outline], rest: [] }
  }
  // one run of free edges, from where it leaves the wall to where it comes back to it
  const starts = edges.filter((e) => e.free && !edges[(e.i + n - 1) % n].free)
  if (starts.length !== 1) return null
  const run: Edge[] = []
  for (let k = starts[0].i; edges[k].free; k = (k + 1) % n) run.push(edges[k])
  // past the wall's own ends it runs on along it: those bits stand still like the rest of that side
  const against = edges.filter((e) => !e.free)
  const beside = (a: Edge, b: Edge): boolean => dot2(a.out, b.out) > 0.9999 && against.every((e) => dot2(e.out, against[0].out) > 0.9999)
  while (run.length > 1 && beside(run[0], edges[(run[0].i + n - 1) % n])) run.shift()
  while (run.length > 1 && beside(run[run.length - 1], edges[(run[run.length - 1].i + 1) % n])) run.pop()
  // a floor flush with the mouth of its nook has one edge out: that goes aslant by its corners
  if (run.length < 2) return null
  const held = Array.from({ length: n - run.length }, (_, k) => edges[(run[0].i + run.length + k) % n])
  const [p, q] = [run[0].a, run[run.length - 1].b]
  const u = unit2(sub2(p, q))
  const side = { x: u.z, z: -u.x }
  const out = dot2(run[0].out, side) + run.reduce((t, e) => t + dot2(sub2(e.b, p), side), 0) > 0 ? { x: -side.x, z: -side.z } : side
  const flat = held.every((e) => Math.abs(dot2(e.out, out)) > 0.9999 && Math.abs(dot2(sub2(e.a, p), out)) < 0.02)
  const nook = held.length > 1 && [held[0], held[held.length - 1]].every((e) => Math.abs(dot2(e.out, out)) < 0.02)
  if (!flat && !nook) return null
  if (run.some((e) => dot2(sub2(e.b, p), out) > 0.02)) return null
  // the edge across from the wall says which way it is turned
  const front = run.filter((e) => dot2(e.out, out) < -0.3).sort((a, b) => dot2(add2(a.a, a.b), out) - dot2(add2(b.a, b.b), out))[0]
  if (!front) return null
  const [w, v] = [unit2(sub2(p, q)), unit2(sub2(front.a, front.b))]
  return {
    about: add2(p, sub2(q, p), 0.5),
    now: deg(Math.atan2(w.x * v.z - w.z * v.x, dot2(w, v))),
    held: { at: p, out },
    chain: [...run.map((e) => e.a), q],
    rest: flat ? [] : held.slice(1).map((e) => e.a),
  }
}

/** The outline turned by so many degrees, its sides run on to the wall that holds it or cut at it. */
function turnedBy(t: Turning, by: number): Vec2[] {
  const [c, s] = [Math.cos(rad(by)), Math.sin(rad(by))]
  const round = (p: Vec2): Vec2 => { const d = sub2(p, t.about); return { x: t.about.x + d.x * c - d.z * s, z: t.about.z + d.x * s + d.z * c } }
  const clean = (o: readonly Vec2[], least = 1e-3): Vec2[] => o.map((p) => ({ x: r6(p.x), z: r6(p.z) })).filter((p, i, all) => len2(sub2(p, all[(i + 1) % all.length])) > least)
  if (!t.held) return clean(t.chain.map(round))
  const { at, out } = t.held
  const n = t.chain.length
  // the sides that end on the wall run on past it, so that the turned floor still reaches it all along
  const deep = Math.max(...t.chain.map((p) => -dot2(sub2(p, at), out))) + len2(sub2(t.chain[n - 1], t.chain[0]))
  const on = (p: Vec2, beside: Vec2): Vec2 => { const u = unit2(sub2(p, beside)); const k = dot2(u, out); return k > 0.2 ? add2(p, u, deep / k) : add2(p, out, deep) }
  const past = [on(t.chain[0], t.chain[1]), ...t.chain.slice(1, -1), on(t.chain[n - 1], t.chain[n - 2])].map(round)
  // what of it lies on this side of the wall
  const depth = (p: Vec2): number => dot2(sub2(p, at), out)
  // a corner that went into the wall would be lost for good: so far and no further
  if (past.slice(1, -1).some((p) => depth(p) > -0.05)) return []
  const kept: Array<Vec2 & { wall?: boolean }> = []
  past.forEach((p, i) => {
    const q = past[(i + 1) % n]
    const [d0, d1] = [depth(p), depth(q)]
    if (d0 <= 1e-9) kept.push(p)
    if ((d0 < -1e-9 && d1 > 1e-9) || (d0 > 1e-9 && d1 < -1e-9)) kept.push({ ...add2(p, sub2(q, p), d0 / (d0 - d1)), wall: true })
  })
  if (t.rest.length === 0) return clean(kept)
  // round the corners that turned, then back through the nook
  const k = kept.findIndex((p, i) => p.wall && kept[(i + kept.length - 1) % kept.length].wall)
  if (k < 0) return clean([...t.chain, ...t.rest])
  return clean([t.chain[0], ...kept.map((_, i) => kept[(k + i) % kept.length]), t.chain[n - 1], ...t.rest], SHORTEST_EDGE_M + 0.01)
}

// --- carried on to the next surface -----------------------------------------------------------------------------------

export type JoinKind = 'SLAB' | 'ROOF' | 'WALL'
type Join = { kind: JoinKind; id: string; gap: number; outline: Vec2[]; top: number }

/** What the floor can be carried on to, the nearest of each kind, with the outline it then has. */
export function joinsOf(m: Model, f: Floor): Join[] {
  const met = new Set(seamsOf(m, f).map((s) => s.id))
  const targets: Array<{ kind: JoinKind; id: string; top: number; edges: Array<{ a: Vec2; b: Vec2; out: Vec2 }> }> = [
    ...surfacesBeside(m, f).filter((g) => Math.abs(g.top - f.top) <= STEP_M && !met.has(g.id)),
    ...m.walls.filter((w) => w.kind === 'EXTERIOR').flatMap((w) => {
      const y = elevationOf(m, w.levelId) + w.baseOffset
      return f.top < y - 0.05 || f.top > y + w.height - 0.05 ? [] : [{ kind: 'WALL' as const, id: w.id, top: f.top, edges: [{ a: w.start, b: w.end, out: wallNormal(w) }] }]
    }),
  ]
  const best = new Map<JoinKind, Join>()
  const n = f.outline.length
  for (const e of edgesOf(m, f, true)) {
    if (!e.free) continue
    const L = len2(sub2(e.b, e.a))
    for (const g of targets) for (const k of g.edges) {
      const facing = dot2(k.out, e.out)
      const [far, wide] = [Math.min(...[k.a, k.b].flatMap((p) => [len2(sub2(p, e.a)), len2(sub2(p, e.b))])), len2(sub2(k.b, k.a))]
      if (facing > -0.7) {
        // round a corner: a piece between the two edges, as wide on the far side as it is on this one
        if (g.kind === 'WALL' || far < 0.02 || far > ACROSS_M || dot2(sub2(add2(k.a, k.b), add2(e.a, e.b)), e.out) < 0.1) continue
        const take = Math.min(wide, Math.max(L, 1))
        const v = unit2(sub2(k.b, k.a))
        const first = len2(sub2(k.a, e.b)) + len2(sub2(k.a, e.a)) <= len2(sub2(k.b, e.b)) + len2(sub2(k.b, e.a))
        const [c, d] = first ? [k.a, add2(k.a, v, take)] : [add2(k.b, v, -take), k.b]
        const outline = f.outline.flatMap((p, i) => (i === e.i ? [p, { x: r6(d.x), z: r6(d.z) }, { x: r6(c.x), z: r6(c.z) }] : [p]))
        const gap = far * 1.5 + 0.5
        const now = best.get(g.kind)
        if ((!now || gap < now.gap - 1e-6) && sound(m, f, outline)) best.set(g.kind, { kind: g.kind, id: g.id, gap, outline, top: g.top })
        continue
      }
      // where the way straight on from an end of the edge meets the other surface's line, held to the length of that
      const [v, long] = [unit2(sub2(k.b, k.a)), len2(sub2(k.b, k.a))]
      const hit = (p: Vec2): { t: number; d: number } => { const d = dot2(sub2(k.a, p), k.out) / facing; return { d, t: dot2(sub2(add2(p, e.out, d), k.a), v) } }
      const [p, q] = [hit(e.a), hit(e.b)]
      const [tp, tq] = [Math.max(0, Math.min(long, p.t)), Math.max(0, Math.min(long, q.t))]
      if (Math.abs(tp - tq) < 0.3 || (Math.min(p.d, q.d) < 0.02 && Math.abs(g.top - f.top) < 0.03) || Math.min(p.d, q.d) < -0.02 || Math.max(p.d, q.d) > ACROSS_M) continue
      const at = (t: number): Vec2 => { const c = add2(k.a, v, t); return { x: r6(c.x), z: r6(c.z) } }
      const [a, b] = [at(tp), at(tq)]
      const whole = Math.abs(tp - p.t) < 0.01 && Math.abs(tq - q.t) < 0.01
      const outline = whole ? f.outline.map((c, i) => (i === e.i ? a : i === (e.i + 1) % n ? b : c)) : f.outline.flatMap((c, i) => (i === e.i ? [c, a, b] : [c]))
      const gap = (p.d + q.d) / 2 + (whole ? 0 : Math.abs(L - Math.abs(tp - tq)) * 0.2)
      const now = best.get(g.kind)
      if ((!now || gap < now.gap - 1e-6) && sound(m, f, outline)) best.set(g.kind, { kind: g.kind, id: g.id, gap, outline, top: g.top })
    }
  }
  return [...best.values()]
}

const joinedTo = (m: Model, f: Floor): JoinKind | 'FREE' => {
  const s = seamsOf(m, f)[0]
  return !s ? 'FREE' : m.roofs.some((r) => r.id === s.id) ? 'ROOF' : 'SLAB'
}

// --- what the sheet offers, and what is made of the answer ------------------------------------------------------------

export function shapeControls(m: Model, plain: Floor): { numbers: NumberSpec[]; handles: HandleSpec[]; others: EditParam[] } {
  const f = asHeld(m, plain)
  const edges = edgesOf(m, f, true)
  const numbers: NumberSpec[] = []
  const handles: HandleSpec[] = []
  const range = (key: string, lo: number, hi: number, value: number, make: (v: number) => Vec2[], quantum: number) => {
    const fits = (v: number): boolean => sound(m, f, make(v))
    return { key, value, lo: reach(fits, value, lo, false, quantum), hi: reach(fits, value, hi, false, quantum), sure: true }
  }
  for (const c of cornersOf(edges)) {
    const axes = c.ways.map((w) => {
      const n = range(w.key, -GOES_M, GOES_M, 0, (v) => cornerMoved(f.outline, c.i, { x: w.along.x * v, z: w.along.z * v }), 0.05)
      numbers.push({ ...n, group: 'SHAPE', type: 'LENGTH', snaps: squares(f.outline, c.i, w.along) })
      return { param: w.key, axis: at3(w.along, 0), lines: { edges: [at3(c.at, f.top)] } }
    })
    handles.push({ key: `corner-${c.i + 1}`, shape: 'CORNER', at: at3(c.at, f.top), axes })
  }
  for (const e of edgesAlone(m, f, edges)) {
    const key = `edge${e.i + 1}`
    numbers.push({ ...range(key, -GOES_M, GOES_M, 0, (v) => edgeMoved(f.outline, e.i, e.out, v), 0.05), group: 'SHAPE', type: 'LENGTH' })
    const mid = add2(e.a, sub2(e.b, e.a), 0.5)
    handles.push({ key, shape: 'SIDE', at: at3(mid, f.top), axes: [{ param: key, axis: at3(e.out, 0), lines: { edges: [e.a, mid, e.b].map((p) => at3(p, f.top)) } }] })
  }
  const t = turningOf(f, edges)
  if (t) {
    const most = t.held ? Math.max(TURN_HELD, Math.abs(t.now)) : 90
    const n = range('rotation', -most, most, r6(Math.round(t.now * 10) / 10), (v) => (Math.abs(v - t.now) < 0.06 ? [...f.outline] : turnedBy(t, v - t.now)), 0.5)
    const steps = t.held ? [0, 15, -15, 30, -30, 45, -45] : [0, 30, -30, 45, -45, 60, -60, 90, -90]
    numbers.push({ ...n, group: 'PLACE', type: 'ANGLE', step: 1, snaps: steps.map((value) => ({ value, code: 'RIGHT_ANGLE' as const })) })
    handles.push({ key: 'turn', shape: 'TURN', at: at3(t.held ? add2(t.about, t.held.out, -0.02) : t.about, f.top), axes: [{ param: 'rotation', axis: { x: 0, y: -1, z: 0 } }] })
  }
  const n = f.outline.length
  const round = f.outline.flatMap((p, i) => (edges[i].free && edges[(i + n - 1) % n].free ? [Math.min(len2(sub2(f.outline[(i + 1) % n], p)), len2(sub2(f.outline[(i + n - 1) % n], p)))] : []))
  if (round.length > 0) {
    const now = roundingOf(f)
    numbers.push({ key: 'rounding', group: 'SHAPE', type: 'LENGTH', value: now, lo: 0, hi: Math.max(now, Math.min(3, Math.floor(Math.max(...round) * 10) / 10)), steady: true })
  }
  const joined = joinedTo(m, f)
  const options = [...new Set(['FREE', ...(joined === 'FREE' ? [] : [joined]), ...joinsOf(m, f).map((j) => j.kind)])]
  return { numbers, handles, others: options.length > 1 ? [{ key: 'joint', group: 'SHAPE', type: 'CHOICE', value: joined, options }] : [] }
}

/** The outline, the top and the roundness a set of answers asks for; null when there is nothing there to join it to. */
export function shapeAsked(m: Model, plain: Floor, values: Values): { outline: Vec2[]; top: number; rounding: number } | null {
  const own = Object.keys(values).some((k) => /^(corner|edge)\d|^rotation$|^joint$/.test(k))
  const f = own ? asHeld(m, plain) : plain
  const n = (key: string): number | null => (typeof values[key] === 'number' ? (values[key] as number) : null)
  let outline = outlineFrom(f, values)
  let top = n('elevation') ?? f.top
  const rounding = Math.max(0, n('rounding') ?? roundingOf(f))
  if (own) {
    const edges = edgesOf(m, f, true)
    for (const c of cornersOf(edges)) for (const w of c.ways) { const by = n(w.key); if (by) outline = cornerMoved(outline, c.i, { x: w.along.x * by, z: w.along.z * by }) }
    for (const e of [...edges].reverse()) { const by = n(`edge${e.i + 1}`); if (by) outline = edgeMoved(outline, e.i, e.out, by) }
    const to = n('rotation')
    if (to !== null) {
      const now = { ...f, outline }
      const t = turningOf(now, edges.map((e, i) => ({ ...e, a: outline[i], b: outline[(i + 1) % outline.length] })))
      if (t && Math.abs(to - t.now) > 0.049) outline = turnedBy(t, to - t.now)
    }
    if (typeof values.joint === 'string' && values.joint !== joinedTo(m, f)) {
      if (values.joint === 'FREE') {
        // taken off what it was carried on to: the edge that met it steps back
        const s = seamsOf(m, f)
        for (const e of edges) if (s.some((k) => Math.abs(dot2(sub2(k.a, e.a), e.out)) < 0.03 && Math.abs(dot2(sub2(k.b, e.a), e.out)) < 0.03)) outline = edgeMoved(outline, e.i, e.out, -0.6)
      } else {
        const j = joinsOf(m, f).find((x) => x.kind === values.joint)
        if (!j) return null
        outline = j.outline
        top = j.top
      }
    }
  }
  return { outline: own ? plainly(outline) : outline, top, rounding }
}
