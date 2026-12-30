/**
 * A floor outside the house — a terrace, a balcony, a landing — as an outline with sides that are free or stand against
 * something, and what is fixed to it: railings along its edges, steps at them.
 */
import { floorCorners, floorEdge, polygonBounds, polygonIsSimple, rectToPolygon, type Balcony, type Platform, type Railing, type Terrace, type Vec2 } from '@buildapp/model'
import type { Refusal } from './editor.js'
import { cutOut, follow, matched, near, roundedWith, sameLine, sharpened, type Seam } from './floor-lines.js'
import { freshId } from './ids.js'
import { wallNormal } from './roof-net.js'
import { add2, at3, dot2, elevationOf, len2, put, r6, sub2, unit2, type Description, type HandleSpec, type Model, type NumberSpec } from './roof-kit.js'

export type SideKey = 'edgeMinX' | 'edgeMaxX' | 'edgeMinZ' | 'edgeMaxZ'
export const SIDES: ReadonlyArray<{ key: SideKey; out: Vec2 }> = [
  { key: 'edgeMinX', out: { x: -1, z: 0 } },
  { key: 'edgeMaxX', out: { x: 1, z: 0 } },
  { key: 'edgeMinZ', out: { x: 0, z: -1 } },
  { key: 'edgeMaxZ', out: { x: 0, z: 1 } },
]

export type Floor =
  | { is: 'terraces'; o: Terrace; outline: Vec2[]; top: number }
  | { is: 'platforms'; o: Platform; outline: Vec2[]; top: number }
  | { is: 'balconies'; o: Balcony; outline: Vec2[]; top: number }

export function floorOf(m: Model, id: string): Floor | null {
  const t = m.terraces.find((x) => x.id === id)
  if (t) return { is: 'terraces', o: t, outline: t.polygon, top: elevationOf(m, t.levelId) + t.topOffset }
  const p = m.platforms.find((x) => x.id === id)
  if (p) return { is: 'platforms', o: p, outline: p.polygon, top: elevationOf(m, p.levelId) + p.topOffset }
  const b = m.balconies.find((x) => x.id === id)
  return b ? { is: 'balconies', o: b, outline: floorCorners(b), top: elevationOf(m, b.levelId) + b.topOffset } : null
}

export const reachOf = (outline: readonly Vec2[], out: Vec2): number => Math.max(...outline.map((p) => dot2(p, out)))
const along = (out: Vec2): Vec2 => ({ x: Math.abs(out.z), z: Math.abs(out.x) })

/** The edges of the outline that lie furthest out on one side. */
function outermost(outline: readonly Vec2[], out: Vec2): Array<{ i: number; a: Vec2; b: Vec2 }> {
  const far = reachOf(outline, out)
  return outline.flatMap((a, i) => {
    const b = outline[(i + 1) % outline.length]
    return Math.abs(dot2(a, out) - far) < 1e-3 && Math.abs(dot2(b, out) - far) < 1e-3 ? [{ i, a, b }] : []
  })
}

/** Is there a wall, or a leg of a gable frame, at a point? */
export function solidAt(m: Model, p: Vec2, y: number): string | null {
  for (const w of m.walls) {
    const y0 = elevationOf(m, w.levelId) + w.baseOffset
    if (y < y0 - 0.02 || y > y0 + w.height + 0.02) continue
    const n = wallNormal(w)
    const u = unit2(sub2(w.end, w.start))
    const [s, t] = [dot2(sub2(p, w.start), n), dot2(sub2(p, w.start), u)]
    if (s <= -0.005 && s >= -w.thickness + 0.005 && t >= 0.005 && t <= len2(sub2(w.end, w.start)) - 0.005) return w.id
  }
  for (const f of m.wallPanels) {
    if (f.role !== 'GABLE_FRAME') continue
    const u = unit2(sub2(f.end, f.start))
    const n = { x: u.z, z: -u.x }
    const [s, t] = [dot2(sub2(p, f.start), n), dot2(sub2(p, f.start), u)]
    if (s > -0.005 || s < -f.thickness + 0.005) continue
    for (let i = 0; i + 1 < f.bottom.length; i++) if (t >= f.bottom[i].u && t <= f.bottom[i + 1].u && y > Math.min(f.bottom[i].y, f.bottom[i + 1].y) && Math.abs(f.bottom[i].y - f.bottom[i + 1].y) < 1e-6) return f.id
  }
  return null
}

/** The height at which a floor meets what stands beside it. */
const level = (f: Floor): number => (f.is === 'balconies' ? f.top - Math.min(f.o.thickness, 0.2) / 2 : f.top + 0.05)

/** Does a wall the floor cannot pass stand at this point? The leg of a frame or a pillar stands on a floor at the ground, and holds none of its edges. */
export const heldAt = (m: Model, f: Floor, p: Vec2): boolean => { const w = solidAt(m, p, level(f)); return w !== null && (f.is === 'balconies' || !standsFree(m, w)) }

/** The sides that can be moved: those with nothing standing right behind them. */
export function freeSides(m: Model, f: Floor): Array<{ key: SideKey; out: Vec2; mid: Vec2; length: number }> {
  return SIDES.flatMap((s) => {
    const edges = outermost(f.outline, s.out)
    if (edges.length === 0) return []
    const longest = [...edges].sort((p, q) => len2(sub2(q.b, q.a)) - len2(sub2(p.b, p.a)))[0]
    let behind = 0
    let of = 0
    for (const e of edges) for (let k = 1; k < 10; k++) {
      of++
      if (solidAt(m, add2(add2(e.a, sub2(e.b, e.a), k / 10), s.out, 0.04), level(f))) behind++
    }
    return behind > of * 0.25 ? [] : [{ ...s, mid: add2(longest.a, sub2(longest.b, longest.a), 0.5), length: len2(sub2(longest.b, longest.a)) }]
  })
}

export type Edge = { i: number; a: Vec2; b: Vec2; out: Vec2; free: boolean }

/** The edges of an outline with the way out of each. */
function edgesBare(f: { outline: readonly Vec2[] }): Edge[] {
  const n = f.outline.length
  const turn = Math.sign(f.outline.reduce((s, p, i) => s + p.x * f.outline[(i + 1) % n].z - f.outline[(i + 1) % n].x * p.z, 0)) || 1
  return f.outline.map((a, i) => {
    const b = f.outline[(i + 1) % n]
    const u = unit2(sub2(b, a))
    return { i, a, b, out: turn > 0 ? { x: u.z, z: -u.x } : { x: -u.z, z: u.x }, free: true }
  })
}

/** The same, told which of them have nothing standing right behind them. `held`: nothing that holds them there. */
export function edgesOf(m: Model, f: Floor, held = false): Edge[] {
  return edgesBare(f).map((e) => {
    let behind = 0
    for (let k = 1; k < 10; k++) {
      const p = add2(add2(e.a, sub2(e.b, e.a), k / 10), e.out, 0.04)
      if (held ? heldAt(m, f, p) : solidAt(m, p, level(f)) !== null) behind++
    }
    return { ...e, free: behind < 3 }
  })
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

/**
 * The outlines of a floor before and after a change, corner answering to corner: one of the two may have corners where the
 * wall behind it ends that the other does without. Null when they cannot be told.
 */
export function paired(before: Model, was: Floor, draft: Model, is: Floor): [Vec2[], Vec2[]] | null {
  if (was.outline.length === is.outline.length) return [[...was.outline], [...is.outline]]
  const [w, i] = [asHeld(before, was).outline, asHeld(draft, is).outline]
  for (const [a, b] of [[w, is.outline], [was.outline, i], [w, i]]) if (a.length === b.length) return [[...a], matched(a, b)]
  return null
}

const away = (p: Vec2, e: Edge): number => {
  const [u, L] = [unit2(sub2(e.b, e.a)), len2(sub2(e.b, e.a))]
  return len2(sub2(p, add2(e.a, u, Math.max(0, Math.min(L, dot2(sub2(p, e.a), u))))))
}

/** The outline with one side [by] metres further out. */
export function outlineMoved(outline: readonly Vec2[], out: Vec2, by: number): Vec2[] {
  const hit = new Set(outermost(outline, out).flatMap((e) => [e.i, (e.i + 1) % outline.length]))
  return outline.map((p, i) => (hit.has(i) ? add2(p, out, by) : p))
}

export const inside = (p: Vec2, ring: readonly Vec2[]): boolean => {
  let c = false
  for (let i = 0, j = ring.length - 1; i < ring.length; j = i++) if (ring[i].z > p.z !== ring[j].z > p.z && p.x < ((ring[j].x - ring[i].x) * (p.z - ring[i].z)) / (ring[j].z - ring[i].z) + ring[i].x) c = !c
  return c
}

/** A leg of a gable frame, a pillar of masonry: it stands on the ground floor's slabs and terraces, and closes no room. */
export const standsFree = (m: Model, id: string): boolean => m.wallPanels.some((p) => p.id === id) || (m.walls.some((w) => w.id === id && len2(sub2(w.end, w.start)) < 1.5) && !m.wallRings.some((r) => r.wallIds.includes(id)) && !m.openings.some((o) => o.wallId === id))

/** What a floor of this outline would newly run into: a wall, a leg, another floor at its height. */
export function runsInto(m: Model, f: Floor, outline: readonly Vec2[], own: readonly string[] = [f.o.id]): Refusal | null {
  const xs = outline.map((p) => p.x)
  const zs = outline.map((p) => p.z)
  const [x0, x1, z0, z1] = [Math.min(...xs), Math.max(...xs), Math.min(...zs), Math.max(...zs)]
  const others = [...m.terraces, ...m.platforms, ...m.balconies].flatMap((o) => (own.includes(o.id) ? [] : (floorOf(m, o.id) ?? []))).filter((o) => Math.abs(o.top - f.top) < 0.6)
  const step = Math.max(0.12, Math.min(0.3, Math.max(x1 - x0, z1 - z0) / 30))
  for (let x = x0 + 0.03; x < x1; x += step) {
    for (let z = z0 + 0.03; z < z1; z += step) {
      const p = { x, z }
      if (!inside(p, outline) || inside(p, f.outline)) continue
      const wall = solidAt(m, p, level(f))
      if (wall && !(f.is !== 'balconies' && standsFree(m, wall))) return { code: 'OVERLAPS', target: wall }
      const floor = others.find((o) => inside(p, o.outline))
      if (floor) return { code: 'OVERLAPS', target: floor.o.id }
    }
  }
  return null
}

/** A balcony of this outline: a rectangle is said as one, anything else by its corners. */
export function balconyOf(b: Balcony, outline: readonly Vec2[]): Balcony {
  const { outline: _o, cornerRadii: _r, ...rest } = b
  const footprint = polygonBounds(outline)
  const box = outline.length === 4 && outline.every((p) => (Math.abs(p.x - footprint.minX) < 1e-6 || Math.abs(p.x - footprint.maxX) < 1e-6) && (Math.abs(p.z - footprint.minZ) < 1e-6 || Math.abs(p.z - footprint.maxZ) < 1e-6))
  return { ...rest, footprint, ...(box ? {} : { outline: outline.map((p) => ({ x: r6(p.x), z: r6(p.z) })) }) }
}

/** How round the free corners of a floor are: all of them alike. */
export const roundingOf = (f: Floor): number => Math.max(0, ...(f.o.cornerRadii ?? []))

/** The floor with its free corners round by so much. */
export function roundedOff(m: Model, f: Floor, radius: number): Model {
  const free = edgesOf(m, f).map((e) => e.free)
  const n = f.outline.length
  const radii = f.outline.map((_, i) => (free[i] && free[(i + n - 1) % n] ? r6(radius) : 0))
  const some = radius > 1e-6 && radii.some((r) => r > 0)
  // the corners the radii are said of are the ones of the outline, in its order
  const corners = f.is === 'balconies' && some ? { outline: f.outline.map((p) => ({ x: r6(p.x), z: r6(p.z) })) } : {}
  const { cornerRadii: _, ...bare } = f.o
  const next = { ...(f.is === 'balconies' && !some ? balconyOf(f.o, f.outline) : bare), ...corners, ...(some ? { cornerRadii: radii } : {}) }
  return put(m, f.is, next as typeof f.o)
}

/** The floor with another outline and top, and what is fixed to its edges with it: railings and steps move with their edge. */
export function refloor(m: Model, f: Floor, asked: Vec2[], top = f.top, rounding = roundingOf(f)): { model: Model } | { refusal: Refusal } {
  if (!polygonIsSimple(asked)) return { refusal: { code: 'TOO_SMALL', target: f.o.id } }
  const outline = matched(f.outline, asked)
  const hit = runsInto(m, f, outline)
  if (hit) return { refusal: hit }
  const dy = top - f.top
  let out = m
  if (f.is === 'balconies') out = put(out, 'balconies', { ...balconyOf(f.o, outline), topOffset: f.o.topOffset + dy })
  else if (f.is === 'terraces') out = put(out, 'terraces', { ...f.o, polygon: outline, topOffset: f.o.topOffset + dy, thickness: f.o.thickness + dy })
  else out = put(out, 'platforms', { ...f.o, polygon: outline, topOffset: f.o.topOffset + dy, thickness: f.o.thickness + dy })
  if (rounding > 0 || f.o.cornerRadii) out = roundedOff(out, floorOf(out, f.o.id) as Floor, rounding)
  out = railingsAlong(m, out, f, dy)
  if (!out.stepRuns.some((s) => fixed(f, s))) return { model: out }
  // steps up to an edge stay at that edge, square to it
  const goes = follow(f.outline, outline, 0.1)
  for (const s of m.stepRuns) {
    const e = fixed(f, s)
    if (!e) continue
    const [a, b] = [outline[e.i], outline[(e.i + 1) % outline.length]]
    const [u0, u1] = [unit2(sub2(e.b, e.a)), unit2(sub2(b, a))]
    const [c, k] = [dot2(u0, u1), u0.x * u1.z - u0.z * u1.x]
    const turned = (d: Vec2): Vec2 => ({ x: d.x * c - d.z * k, z: d.x * k + d.z * c })
    const end = add2(s.start, s.direction, s.steps * s.going)
    if (outline.length !== f.outline.length) return { refusal: { code: 'HOLDS_OTHERS', target: s.id } }
    const at = goes(end)
    const direction = Math.abs(k) < 1e-6 ? s.direction : unit2(turned(s.direction))
    out = put(out, 'stepRuns', { ...s, direction, start: add2(at, direction, -s.steps * s.going) })
  }
  return { model: out }
}

/** The edge steps lead up to, when they do. */
function fixed(f: Floor, s: Model['stepRuns'][number]): Edge | null {
  const end = add2(s.start, s.direction, s.steps * s.going)
  return edgesBare(f).find((e) => dot2(s.direction, e.out) < -0.99 && Math.abs(dot2(sub2(end, e.a), e.out)) < 0.1 && near(end, e.a, e.b, 0.12)) ?? null
}

/** The other surfaces one can stand on, with their edges: floors outside the house, and flat roofs. */
export function surfacesBeside(m: Model, f: Floor): Array<{ kind: 'SLAB' | 'ROOF'; id: string; top: number; edges: Edge[] }> {
  return [
    ...[...m.terraces, ...m.platforms, ...m.balconies].flatMap((o) => {
      const g = o.id === f.o.id ? null : floorOf(m, o.id)
      return g ? [{ kind: 'SLAB' as const, id: o.id, top: g.top, edges: edgesBare(g) }] : []
    }),
    ...m.roofs.filter((r) => r.kind === 'FLAT').map((r) => {
      const y = elevationOf(m, r.levelId) + r.eaveOffset
      const band = r.edgeMembers?.fascia
      return { kind: 'ROOF' as const, id: r.id, top: r6(Math.max(y, band ? y + band.topOffset : y)), edges: edgesBare({ outline: rectToPolygon(r.footprint) }) }
    }),
  ]
}

/** Another surface's edge right at one of this floor's, both at one height: there one goes from the one to the other. */
export function seamsOf(m: Model, f: Floor): Seam[] {
  const mine = edgesBare(f)
  return surfacesBeside(m, f).flatMap((g) => {
    if (Math.abs(g.top - f.top) > 0.03) return []
    return g.edges.flatMap((e) => mine.flatMap((k): Seam[] => {
      if (dot2(e.out, k.out) > -0.996 || Math.abs(dot2(sub2(e.a, k.a), k.out)) > 0.03) return []
      const u = unit2(sub2(k.b, k.a))
      const [s0, s1] = [dot2(sub2(e.a, k.a), u), dot2(sub2(e.b, k.a), u)]
      const [from, to] = [Math.max(0, Math.min(s0, s1)), Math.min(len2(sub2(k.b, k.a)), Math.max(s0, s1))]
      return to - from < 0.3 ? [] : [{ id: g.id, a: add2(k.a, u, from), b: add2(k.a, u, to) }]
    }))
  })
}

/** The lines a floor is railed along: its free edges, open where another floor goes on from it. */
export function railLines(m: Model, f: Floor, inset?: number): Vec2[][] {
  const line = railLine(m, f, inset)
  return line ? cutOut(line, seamsOf(m, f)) : []
}

const pathOf = (r: Railing): Vec2[] => (r.path && r.path.length > 1 ? r.path : [r.start, r.end])
const railedBy = (r: Railing, line: readonly Vec2[]): Railing => {
  const { path, ...rest } = r
  return { ...rest, start: line[0], end: line[line.length - 1], ...(line.length > 2 || (path && path.length === line.length) ? { path: [...line] } : {}) }
}

/** The railings of a floor whose outline changed, and of the floors that meet it now or met it before. */
function railingsAlong(before: Model, draft: Model, f: Floor, dy: number): Model {
  let out = draft
  const now = floorOf(draft, f.o.id) as Floor
  const met = new Set([...seamsOf(before, f), ...seamsOf(draft, now)].map((s) => s.id))
  for (const id of [f.o.id, ...met]) {
    const own = before.railings.filter((r) => r.hostId === id)
    const [was, is] = [floorOf(before, id), floorOf(draft, id)]
    if (own.length === 0 || !was || !is) continue
    const lift = id === f.o.id ? dy : 0
    const inset = insetOf(was, own[0])
    const [had, has] = [railLines(before, was, inset), railLines(draft, is, inset)]
    // railed all along as a floor is: it goes on being so, whatever shape it has now
    const same = !was.o.cornerRadii && !is.o.cornerRadii && was.outline.length === is.outline.length && had.length === has.length && had.every((l, i) => l.length === has[i].length)
    const pair = id === f.o.id ? paired(before, was, draft, is) : null
    if ((id === f.o.id && !pair) || (!same && own.length === had.length && own.every((r) => had.some((l) => sameLine(l, pathOf(r)))))) {
      const [first, ...more] = own
      const made = has.map((l, i) => ({ ...railedBy(own[i] ?? { ...first, id: '' }, l), baseOffset: first.baseOffset + lift }))
      for (const r of made) { const named = r.id === '' ? { ...r, id: freshId(out, 'railing') } : r; out = put(out, 'railings', named); if (r.id === '') out = railingNamed(out, id, named.id) }
      const spare = more.filter((r) => !made.some((x) => x.id === r.id)).map((r) => r.id)
      out = spare.length > 0 ? withoutThem(out, spare) : out
      continue
    }
    // railed in a way of its own: each piece stays at the edge it stood at, and opens where another floor meets it
    const goes = pair ? follow(pair[0], pair[1], 0.13) : (p: Vec2) => p
    const seams = seamsOf(draft, is)
    const bends = id === f.o.id && Boolean(was.o.cornerRadii || is.o.cornerRadii)
    const lines = own.map((r) => {
      const old = bends ? sharpened(pathOf(r)) : pathOf(r)
      const line = old.map(goes)
      const met = pair ? endsMet(before, draft, was, is, pair, old, line, inset) : line
      // two of its posts brought on to one spot are one post: the one nearer its middle
      const apart = (i: number): boolean => len2(sub2(met[i], met[i - 1])) > 0.05
      const posts = met.filter((_, i) => (2 * i < met.length - 1 ? apart(i + 1) : i === 0 || 2 * i === met.length - 1 || apart(i)))
      return { r, line: posts.length > 1 ? posts : met }
    })
    const kept = bends ? roundedWith(is.outline, is.o.cornerRadii ?? [], lines) : lines
    out = withoutThem(out, own.filter((r) => !kept.some((k) => k.r === r)).map((r) => r.id))
    for (const { r, line } of kept) {
      const [one, ...others] = cutOut(line, seams)
      if (!one) { out = withoutThem(out, [r.id]); continue }
      out = put(out, 'railings', { ...railedBy(r, one), baseOffset: r.baseOffset + lift })
      for (const l of others) { const made = freshId(out, 'railing'); out = railingNamed(put(out, 'railings', { ...railedBy(r, l), id: made, baseOffset: r.baseOffset + lift }), id, made) }
    }
  }
  return out
}

/**
 * A railing that ended at a wall or at the leg of a frame ends at one again: drawn out past it, it runs on along the edges
 * and round the corners to the next; put back, what now stands inside it goes.
 */
function endsMet(before: Model, draft: Model, was: Floor, is: Floor, pair: [Vec2[], Vec2[]], old: readonly Vec2[], line: readonly Vec2[], inset: number): Vec2[] {
  if (line.length < 2) return [...line]
  const solid = (m: Model, at: Floor, p: Vec2): boolean => solidAt(m, p, at.top + 0.3) !== null
  const [earlier, edges] = pair.map((outline) => edgesBare({ outline }))
  const n = edges.length
  /** Does a railing running along [w] have no use at [x]: something stands there, or right beside the edge it is on? */
  const closed = (m: Model, at: Floor, x: Vec2, w: Vec2): boolean =>
    solid(m, at, x) || edgesBare(at).some((e) => Math.abs(dot2(unit2(sub2(e.b, e.a)), w)) > 0.999 && Math.abs(dot2(sub2(x, e.a), e.out) + inset) < 0.03 && near(x, e.a, e.b, inset + 0.05) && solid(m, at, add2(x, e.out, inset + 0.04)))
  /** How far from [from] along [u] the first place is where [stops] says so, or null within [L]. */
  const first = (from: Vec2, u: Vec2, L: number, stops: (p: Vec2) => boolean): number | null => {
    for (let s = 0; s <= L + 1e-9; s = s >= L - 1e-9 ? L + 1 : Math.min(L, s + 0.05)) {
      if (!stops(add2(from, u, s))) continue
      let [lo, hi] = [Math.max(0, s - 0.05), s]
      for (let k = 0; k < 14; k++) { const mid = (lo + hi) / 2; if (stops(add2(from, u, mid))) hi = mid; else lo = mid }
      return r6(hi)
    }
    return null
  }
  const oneEnd = (o: readonly Vec2[], all: Vec2[]): Vec2[] => {
    // drawn in again from past the end of the wall it went along: what ran there is off the floor
    let l = all
    while (l.length > 2 && !inside(l[l.length - 1], is.outline) && inside(o[o.length - 1], was.outline)) l = l.slice(0, -1)
    const [p0, q0] = [o[o.length - 1], o[o.length - 2]]
    const [p, q] = [l[l.length - 1], l[l.length - 2]]
    if (len2(sub2(p0, q0)) < 1e-3) return l
    const w0 = unit2(sub2(p0, q0))
    const j = earlier.findIndex((e) => Math.abs(dot2(unit2(sub2(e.b, e.a)), w0)) > 0.999 && Math.abs(dot2(sub2(p0, e.a), e.out) + inset) < 0.03 && near(p0, e.a, e.b, inset + 0.05))
    if (j < 0) return l
    const on = dot2(unit2(sub2(earlier[j].b, earlier[j].a)), w0) > 0 ? 1 : -1
    const along = unit2(sub2(edges[j].b, edges[j].a))
    const w = { x: along.x * on, z: along.z * on }
    // an edge drawn in to less than the railing kept from its end has no room for that: it begins at the corner again
    const none = dot2(sub2(p, q), w) < 0.1
    const cut = none && l.length > 2 ? l.slice(0, -1) : l
    const toEnd = unit2(sub2(cut[cut.length - 1], cut[cut.length - 2]))
    if (closed(draft, is, add2(cut[cut.length - 1], toEnd, -0.03), toEnd) && !closed(before, was, add2(p0, w0, -0.03), w0)) {
      for (let i = cut.length - 1; i > 0; i--) {
        const [a, b] = [cut[i - 1], cut[i]]
        const L = len2(sub2(b, a))
        const back = unit2(sub2(a, b))
        const free = L > 1e-3 ? first(b, back, L, (x) => !closed(draft, is, x, back)) : null
        if (free !== null) return L - free < 0.05 && i > 1 ? cut.slice(0, i) : [...cut.slice(0, i), add2(b, back, free)]
      }
      return l
    }
    if (!solid(before, was, add2(p0, w0, 0.08)) || (!none && solid(draft, is, add2(p, w, 0.08)))) return l
    const run = l.slice(0, -1)
    let from = none ? (on > 0 ? cornerIn(edges[(j + n - 1) % n], edges[j], inset) : cornerIn(edges[j], edges[(j + 1) % n], inset)) : p
    if (none && len2(sub2(from, run[run.length - 1])) > 0.05) run.push(from)
    for (let k = 0, i = j; k < n; k++, i = (i + on + n) % n) {
      const [e, next] = [edges[i], edges[(i + on + n) % n]]
      const corner = on > 0 ? cornerIn(e, next, inset) : cornerIn(next, e, inset)
      const u = unit2(sub2(e.b, e.a))
      const way = { x: u.x * on, z: u.z * on }
      const stop = first(from, way, Math.max(0, dot2(sub2(corner, from), way)), (x) => solid(draft, is, x) || solid(draft, is, add2(x, e.out, inset + 0.04)))
      if (stop !== null) return stop > 0.05 ? [...run, add2(from, way, stop)] : run.length > 1 || k > 0 ? run : l
      // no post where the edge only goes on
      if (Math.abs(dot2(e.out, next.out)) < 0.9999) run.push(corner)
      from = corner
    }
    return l
  }
  const far = oneEnd(old, [...line])
  return oneEnd([...old].reverse(), far.reverse()).reverse()
}

/** How far in from the edge a railing stands. */
function insetOf(f: Floor, r: Railing): number {
  const p = pathOf(r)
  const mid = add2(p[0], sub2(p[1], p[0]), 0.5)
  const d = Math.min(...edgesBare(f).filter((e) => near(mid, e.a, e.b, 0.3)).map((e) => Math.abs(dot2(sub2(mid, e.a), e.out))))
  return d < 0.2 ? r6(d) : 0.05
}

const railingNamed = (m: Model, host: string, id: string): Model => ({ ...m, assemblies: m.assemblies.map((a) => ((a.kind === 'BALCONY' || a.kind === 'TERRACE' || a.kind === 'LOGGIA') && a.platformId === host ? { ...a, railingIds: [...a.railingIds, id] } : a)) })
const withoutThem = (m: Model, ids: readonly string[]): Model => (ids.length === 0 ? m : {
  ...m,
  railings: m.railings.filter((r) => !ids.includes(r.id)),
  relationships: m.relationships.filter((r) => !ids.includes(r.from) && !ids.includes(r.to)),
  constraints: m.constraints.map((c) => ({ ...c, targetIds: c.targetIds.filter((t) => !ids.includes(t)) })).filter((c) => c.targetIds.length > 0),
  assemblies: m.assemblies.map((a) => ('railingIds' in a && a.railingIds.some((x) => ids.includes(x)) ? { ...a, railingIds: a.railingIds.filter((x) => !ids.includes(x)) } : a)),
})

/** The numbers and handles of a floor's free sides: each side's number is how far it is from the side across from it. */
export function sideControls(m: Model, f: Floor, least = 0.3): { numbers: NumberSpec[]; handles: HandleSpec[]; sides: ReturnType<typeof freeSides>; plane?: Description['plane'] } {
  const sides = freeSides(m, f)
  // against a wall, it is on that side of the house: what is on the other side is not in line with it to anyone's eye
  const held = SIDES.filter((s) => !sides.some((x) => x.key === s.key))
  const n = held.length === 1 ? { x: -held[0].out.x, z: -held[0].out.z } : null
  const plane = n ? { at: at3({ x: n.x * -reachOf(f.outline, held[0].out), z: n.z * -reachOf(f.outline, held[0].out) }, f.top), n: at3(n, 0), within: reachOf(f.outline, n) + reachOf(f.outline, held[0].out) + 1 } : undefined
  const numbers: NumberSpec[] = []
  const handles: HandleSpec[] = []
  // a side is a line: whichever end of it is near something comes into line with it
  const line = (s: (typeof sides)[number]) => { const half = { x: (Math.abs(s.out.z) * s.length) / 2, z: (Math.abs(s.out.x) * s.length) / 2 }; return { edges: [s.mid, add2(s.mid, half), add2(s.mid, half, -1)].map((p) => at3(p, f.top)) } }
  for (const s of sides) {
    const across = -reachOf(f.outline, { x: -s.out.x, z: -s.out.z })
    const value = reachOf(f.outline, s.out) - across
    numbers.push({ key: s.key, group: 'SIZE', type: 'LENGTH', value, lo: Math.min(value, least), hi: Math.max(value, 15) })
    handles.push({ key: s.key, shape: 'SIDE', at: at3(s.mid, f.top), axes: [{ param: s.key, axis: at3(s.out, 0), lines: line(s) }] })
  }
  // free at both its ends it moves as a whole, as large as it is
  const middle = { x: (reachOf(f.outline, { x: 1, z: 0 }) - reachOf(f.outline, { x: -1, z: 0 })) / 2, z: (reachOf(f.outline, { x: 0, z: 1 }) - reachOf(f.outline, { x: 0, z: -1 })) / 2 }
  const ways = WAYS.filter((w) => w.of.every((k) => sides.some((s) => s.key === k)))
  // fastened on one side it goes out from there by the other (1435, OWNER: "nie mogę balkonu wysunąć")
  const outward = WAYS.filter((w) => !ways.includes(w)).flatMap((w) => sides.filter((s) => (w.of as readonly string[]).includes(s.key)))
  for (const w of ways) numbers.push({ key: w.key, group: 'PLACE', type: 'LENGTH', value: 0, lo: -15, hi: 15 })
  if (ways.length + outward.length > 0) handles.push({ key: 'move', shape: 'MOVE', at: at3(middle, f.top), axes: [...ways.map((w) => ({ param: w.key, axis: at3(w.along, 0), lines: { edges: sides.filter((s) => Math.abs(dot2(s.out, w.along)) > 0.5).flatMap((s) => line(s).edges), middle: at3(middle, f.top) } })), ...outward.map((s) => ({ param: s.key, axis: at3(s.out, 0), lines: line(s) }))] })
  return { numbers, handles, sides, ...(plane ? { plane } : {}) }
}

/** The two ways a floor may go as a whole: along x and along z of the plan. */
const WAYS = [
  { key: 'slide', along: { x: 1, z: 0 }, of: ['edgeMinX', 'edgeMaxX'] },
  { key: 'across', along: { x: 0, z: 1 }, of: ['edgeMinZ', 'edgeMaxZ'] },
] as const

/** The outline a set of side numbers asks for. */
export function outlineFrom(f: Floor, values: Record<string, unknown>): Vec2[] {
  let outline: Vec2[] = [...f.outline]
  for (const s of SIDES) {
    const v = values[s.key]
    if (typeof v !== 'number') continue
    const across = -reachOf(outline, { x: -s.out.x, z: -s.out.z })
    outline = outlineMoved(outline, s.out, v - (reachOf(outline, s.out) - across))
  }
  for (const w of WAYS) {
    const by = values[w.key]
    if (typeof by === 'number' && by !== 0) outline = outline.map((p) => add2(p, w.along, by))
  }
  return outline
}

/**
 * The line a railing takes round a floor: its free edges, a hand's width in from them, from wall to wall. Null when no edge
 * is free. A floor free all round is railed on three sides: the way on to it stays open.
 */
export function railLine(m: Model, f: Floor, inset = 0.05): Vec2[] | null {
  // a round corner is railed round: what is free is asked of its sides, the line follows its edge
  const sides = edgesOf(m, f)
  const line = floorEdge(f.o)
  const n = line.length
  const edges = n === sides.length ? sides : edgesBare({ outline: line }).map((e) => {
    const mid = add2(e.a, sub2(e.b, e.a), 0.5)
    const own = [...sides].sort((p, q) => away(mid, p) - away(mid, q))[0]
    return { ...e, free: away(mid, own) > 1e-3 || own.free }
  })
  if (!edges.some((e) => e.free)) return null
  let first = edges.findIndex((e, i) => e.free && !edges[(i + n - 1) % n].free)
  let count = 0
  if (first < 0) {
    // free all round: open where it is longest
    const open = edges.map((e, i) => [len2(sub2(e.b, e.a)), i]).sort((p, q) => q[0] - p[0])[0][1]
    first = (open + 1) % n
    count = n - 1
  } else while (count < n && edges[(first + count) % n].free) count++
  const run = Array.from({ length: count }, (_, k) => edges[(first + k) % n])
  const rail: Vec2[] = []
  run.forEach((e, k) => {
    const prev = k > 0 ? run[k - 1] : null
    rail.push(prev ? cornerIn(prev, e, inset) : endIn(e, edges[(first + n - 1) % n], 'a', inset))
  })
  const last = run[run.length - 1]
  rail.push(endIn(last, edges[(first + count) % n], 'b', inset))
  return rail
}

/** Where the lines so far in from two edges that meet cross. */
function cornerIn(p: Edge, q: Edge, inset: number): Vec2 {
  const k = 1 + dot2(p.out, q.out)
  return k < 0.05 ? add2(q.a, q.out, -inset) : add2(add2(q.a, q.out, -inset / k), p.out, -inset / k)
}

/** The end of a railing at the wall an edge ends on: on the wall's face, whichever way the edge runs to it. */
function endIn(e: Edge, next: Edge, at: 'a' | 'b', inset: number): Vec2 {
  const p = add2(e[at], e.out, -inset)
  const u = unit2(sub2(e.b, e.a))
  const k = dot2(u, next.out)
  return next.free || Math.abs(k) < 0.2 ? p : add2(p, u, -dot2(sub2(p, e[at]), next.out) / k)
}

