/**
 * A floor outside the house — a terrace, a balcony, a landing — as an outline with sides that are free or stand against
 * something, and what is fixed to it: railings along its edges, steps at them.
 */
import { polygonIsSimple, rectToPolygon, type Balcony, type Platform, type Railing, type Terrace, type Vec2 } from '@buildapp/model'
import type { Refusal } from './editor.js'
import { wallNormal } from './roof-net.js'
import { add2, at3, dot2, elevationOf, len2, put, sub2, unit2, type Description, type HandleSpec, type Model, type NumberSpec } from './roof-kit.js'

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
  return b ? { is: 'balconies', o: b, outline: rectToPolygon(b.footprint), top: elevationOf(m, b.levelId) + b.topOffset } : null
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

/** The floor with another outline and top, and what is fixed to its edges with it: railings and steps move with their edge. */
export function refloor(m: Model, f: Floor, outline: Vec2[], top = f.top): { model: Model } | { refusal: Refusal } {
  if (!polygonIsSimple(outline)) return { refusal: { code: 'TOO_SMALL', target: f.o.id } }
  const hit = runsInto(m, f, outline)
  if (hit) return { refusal: hit }
  const dy = top - f.top
  // each side by how much it went out
  const moves = SIDES.map((s) => ({ out: s.out, was: reachOf(f.outline, s.out), by: reachOf(outline, s.out) - reachOf(f.outline, s.out) })).filter((s) => Math.abs(s.by) > 1e-9)
  const goes = (p: Vec2, reach: number): Vec2 => moves.reduce((q, s) => { const back = s.was - dot2(p, s.out); return back < reach && back > -0.2 ? add2(q, s.out, s.by) : q }, p)
  let out = m
  if (f.is === 'balconies') {
    const xs = outline.map((p) => p.x)
    const zs = outline.map((p) => p.z)
    out = put(out, 'balconies', { ...f.o, footprint: { minX: Math.min(...xs), maxX: Math.max(...xs), minZ: Math.min(...zs), maxZ: Math.max(...zs) }, topOffset: f.o.topOffset + dy })
  } else if (f.is === 'terraces') out = put(out, 'terraces', { ...f.o, polygon: outline, topOffset: f.o.topOffset + dy, thickness: f.o.thickness + dy })
  else out = put(out, 'platforms', { ...f.o, polygon: outline, topOffset: f.o.topOffset + dy, thickness: f.o.thickness + dy })
  out = put(
    out,
    'railings',
    ...m.railings.filter((r) => r.hostId === f.o.id).map((r): Railing => ({ ...r, start: goes(r.start, 0.12), end: goes(r.end, 0.12), ...(r.path ? { path: r.path.map((p) => goes(p, 0.12)) } : {}), baseOffset: r.baseOffset + dy })),
  )
  // steps up to an edge stay at that edge
  for (const s of m.stepRuns) {
    const end = add2(s.start, s.direction, s.steps * s.going)
    const at = moves.find((k) => dot2(s.direction, k.out) < -0.99 && Math.abs(dot2(end, k.out) - k.was) < 0.1)
    if (at) out = put(out, 'stepRuns', { ...s, start: add2(s.start, at.out, at.by) })
  }
  return { model: out }
}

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
  f.outline.forEach((p, i) => {
    const mine = sides.filter((s) => Math.abs(dot2(p, s.out) - reachOf(f.outline, s.out)) < 1e-3)
    if (mine.length === 2) handles.push({ key: `corner-${i + 1}`, shape: 'CORNER', at: at3(p, f.top), axes: mine.map((s) => ({ param: s.key, axis: at3(s.out, 0), lines: line(s) })) })
  })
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
  const n = f.outline.length
  const turn = Math.sign(f.outline.reduce((s, p, i) => s + p.x * f.outline[(i + 1) % n].z - f.outline[(i + 1) % n].x * p.z, 0)) || 1
  const edges = f.outline.map((a, i) => {
    const b = f.outline[(i + 1) % n]
    const u = unit2(sub2(b, a))
    const out = turn > 0 ? { x: u.z, z: -u.x } : { x: -u.z, z: u.x }
    let behind = 0
    for (let k = 1; k < 10; k++) if (solidAt(m, add2(add2(a, sub2(b, a), k / 10), out, 0.04), level(f))) behind++
    return { a, b, out, free: behind < 3 }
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
  const line: Vec2[] = []
  run.forEach((e, k) => {
    const prev = k > 0 ? run[k - 1] : null
    line.push(prev ? add2(add2(e.a, e.out, -inset), prev.out, -inset) : add2(e.a, e.out, -inset))
  })
  const last = run[run.length - 1]
  line.push(add2(last.b, last.out, -inset))
  return line
}

