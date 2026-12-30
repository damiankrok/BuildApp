/**
 * An open timber frame — posts, the beams on them, and the rafters or slats across — as one thing: a pergola on a wall or
 * a frame standing free. Whichever stick the finger is on, the whole frame is in hand: its sides go out and in, it is
 * moved and raised whole, and the rafters are counted or spaced.
 *
 * Stretching moves what stands at the moved side and spreads what stands between, so putting a side back gives the frame
 * back. Their number changes only when it is asked for, except for the posts under a beam longer than one should span.
 */
import type { Assembly, LinearSolid, Vec2, Vec3 } from '@buildapp/model'
import type { Addition, EditResult } from './editor.js'
import { flat, footOf, groundAt, isUpright, membersHit, withoutMembers, type Member } from './carried.js'
import { floorOf, reachOf, solidAt } from './floors.js'
import { drawnAlong, groundLevel, hostWall, nearestFace, onWallOrPlot } from './ground.js'
import { freshId } from './ids.js'
import { wallNormal } from './roof-net.js'
import { clearAround } from './snapping.js'
import { add2, at3, boxLines, clamp, dot2, editorOf, len2, lookParams, materialFor, num, paint, put, r6, refuse, settle, sub2, unit2, type Finish, type HandleSpec, type Model, type NumberSpec } from './roof-kit.js'

const UP = { x: 0, y: 1, z: 0 }
const FINISHES: readonly Finish[] = ['TIMBER_HORIZONTAL', 'TIMBER_VERTICAL', 'RENDER', 'METAL']
/** The longest a beam runs from post to post (a display assumption, not a calculation). */
const SPAN = 6.5
const LEAST_GAP = 0.12
const E = 1e-5

type Pergola = Extract<Assembly, { kind: 'PERGOLA' }>
type Frame = {
  a: Pergola
  /** Along the beams, and across them: away from the wall where there is one. */
  u: Vec2
  n: Vec2
  wall: string | null
  posts: Member[]
  /** Beams along [u]. */
  rows: Member[]
  /** Beams across, in the posts' plane. */
  cross: Member[]
  rafters: Member[]
  t: [number, number]
  s: [number, number]
  top: number
  foot: number
}

const span = (list: readonly number[]): [number, number] => [Math.min(...list), Math.max(...list)]

function frameOf(m: Model, id: string): Frame | null {
  const a = m.assemblies.find((x): x is Pergola => x.kind === 'PERGOLA' && (x.id === id || x.postIds.includes(id) || x.primaryBeamIds.includes(id) || x.secondaryBeamIds.includes(id)))
  if (!a) return null
  const by = new Map(m.linearSolids.map((s) => [s.id, s]))
  const pick = (ids: readonly string[]): Member[] => ids.flatMap((i) => by.get(i) ?? [])
  const [posts, beams, rafters] = [pick(a.postIds), pick(a.primaryBeamIds), pick(a.secondaryBeamIds)]
  const long = [...beams].sort((p, q) => len2(sub2(flat(q.end), flat(q.start))) - len2(sub2(flat(p.end), flat(p.start))))
  const way = (s: Member): Vec2 => unit2(sub2(flat(s.end), flat(s.start)))
  // the rafters say which way across is; without them the longest beam says which way along is
  const lead = rafters[0] ? long.find((b) => Math.abs(dot2(way(b), way(rafters[0]))) < 0.1) : long[0]
  if (!lead || posts.length === 0) return null
  const wall = a.hostIds.find((h) => m.walls.some((w) => w.id === h)) ?? null
  let u = way(lead)
  if (Math.abs(u.x) > Math.abs(u.z) ? u.x < 0 : u.z < 0) u = { x: -u.x, z: -u.z }
  let n = { x: -u.z, z: u.x }
  if (wall) {
    const w = wallNormal(m.walls.find((x) => x.id === wall)!)
    if (dot2(w, n) < 0) n = { x: -n.x, z: -n.z }
  }
  n = { x: n.x === 0 ? 0 : n.x, z: n.z === 0 ? 0 : n.z }
  const rows = beams.filter((b) => Math.abs(dot2(way(b), u)) > 0.9)
  const cross = beams.filter((b) => Math.abs(dot2(way(b), u)) <= 0.9)
  const ends = (list: readonly Member[], d: Vec2): number[] => list.flatMap((s) => [dot2(flat(s.start), d), dot2(flat(s.end), d)])
  const all = [...posts, ...beams, ...rafters]
  return {
    a, u, n, wall, posts, rows, cross, rafters,
    t: span([...ends(rows, u)]),
    s: rafters.length > 0 ? span(ends(rafters, n)) : span([...rows, ...posts].flatMap((s) => [dot2(flat(s.start), n) - s.depth / 2, dot2(flat(s.start), n) + s.depth / 2])),
    top: Math.max(...all.map((s) => Math.max(s.start.y, s.end.y) + (isUpright(s) ? 0 : s.width / 2))),
    foot: Math.min(...posts.map(footOf)),
  }
}

const membersOf = (f: Frame): string[] => [...f.posts, ...f.rows, ...f.cross, ...f.rafters].map((s) => s.id)
const sorted = (list: readonly Member[], d: Vec2): Member[] => [...list].sort((a, b) => dot2(flat(a.start), d) - dot2(flat(b.start), d))
const spacingOf = (f: Frame): number | null => {
  if (f.rafters.length < 2) return null
  const [a, b] = span(f.rafters.map((s) => dot2(flat(s.start), f.u)))
  return (b - a) / (f.rafters.length - 1)
}

/** The four sides: which number moves each, and which way out is. */
const sidesOf = (f: Frame): Array<{ key: string; out: Vec2; along: 't' | 's'; end: 0 | 1 }> => {
  // the sides are called by the way of the house they are nearest to, however the frame is turned
  const wide = Math.abs(f.u.x) >= Math.abs(f.u.z)
  const name = (o: Vec2, along: boolean): string => (along === wide ? (o.x > 0 ? 'edgeMaxX' : 'edgeMinX') : o.z > 0 ? 'edgeMaxZ' : 'edgeMinZ')
  const back = (v: Vec2): Vec2 => ({ x: v.x === 0 ? 0 : -v.x, z: v.z === 0 ? 0 : -v.z })
  return [
    { key: name(back(f.u), true), out: back(f.u), along: 't' as const, end: 0 as const },
    { key: name(f.u, true), out: f.u, along: 't', end: 1 },
    ...(f.wall === null ? [{ key: name(back(f.n), false), out: back(f.n), along: 's' as const, end: 0 as const }] : []),
    { key: name(f.n, false), out: f.n, along: 's', end: 1 },
  ]
}

/** A coordinate carried by a stretch: the ends of its kind go with their side, what is between keeps its share. */
const stretched = (v: number, [lo, hi]: [number, number], [dlo, dhi]: [number, number]): number => {
  if (hi - lo < E) return v + (Math.abs(dhi) > 0 ? dhi : dlo)
  if (v <= lo + E) return v + dlo
  if (v >= hi - E) return v + dhi
  return v + dlo + ((dhi - dlo) * (v - lo)) / (hi - lo)
}

const bays = (length: number): number => Math.max(1, Math.ceil(length / SPAN - 1e-6))

function changed(m: Model, f: Frame, values: Record<string, unknown>): Model | EditResult {
  const dt: [number, number] = [0, 0]
  const ds: [number, number] = [0, 0]
  for (const side of sidesOf(f)) {
    const [lo, hi] = side.along === 't' ? f.t : f.s
    const by = num(values as never, side.key, hi - lo) - (hi - lo)
    ;(side.along === 't' ? dt : ds)[side.end] += side.end === 0 ? -by : by
  }
  const mid = add2({ x: f.u.x * ((f.t[0] + f.t[1]) / 2), z: f.u.z * ((f.t[0] + f.t[1]) / 2) }, f.n, (f.s[0] + f.s[1]) / 2)
  const by = { x: num(values as never, 'x', mid.x) - mid.x, z: num(values as never, 'z', mid.z) - mid.z }
  if (typeof values.offset === 'number') { by.x += f.u.x * values.offset; by.z += f.u.z * values.offset }
  const dy = num(values as never, 'height', f.top - f.foot) - (f.top - f.foot)
  const section = num(values as never, 'thickness', f.posts[0].width)
  const grow = (section - f.posts[0].width) / 2

  const [tOf, sOf] = [(p: Vec3) => dot2(flat(p), f.u), (p: Vec3) => dot2(flat(p), f.n)]
  const across = span(f.rows.map((r) => sOf(r.start)))
  const shift = (list: readonly Member[], s: [number, number], tEnds = span(list.flatMap((k) => [tOf(k.start), tOf(k.end)])), inset = 0): Member[] =>
    list.map((k) => {
      const at = (p: Vec3): Vec3 => {
        const [t, d] = [tOf(p), sOf(p)]
        const t1 = stretched(t, tEnds, [dt[0] + inset, dt[1] - inset])
        const d1 = stretched(d, s, ds)
        return { x: r6(p.x + f.u.x * (t1 - t) + f.n.x * (d1 - d) + by.x), y: r6(p.y + dy), z: r6(p.z + f.u.z * (t1 - t) + f.n.z * (d1 - d) + by.z) }
      }
      return { ...k, start: at(k.start), end: at(k.end) }
    })
  const own = (list: readonly Member[]): [number, number] => span(list.flatMap((k) => [sOf(k.start), sOf(k.end)]))
  let out = put(m, 'linearSolids', ...shift(f.rows, across), ...shift(f.cross, own(f.cross)), ...shift(f.rafters, own(f.rafters)))

  // posts: at the ends of their beam, on the floor they come to stand on
  const posts = shift(f.posts, across, undefined, grow).map((p, i) => {
    const was = f.posts[i]
    const low = was.start.y <= was.end.y ? 'start' : 'end'
    const head = Math.max(p.start.y, p.end.y)
    const onFloor = Math.abs(groundAt(m, flat(was.start), Math.max(was.start.y, was.end.y) - 0.5) - footOf(was)) < 0.03
    return { ...p, width: section, depth: section, [low]: { ...p[low], y: onFloor ? groundAt(m, flat(p.start), head - 0.5) : footOf(was) } } as Member
  })
  const length = f.t[1] - f.t[0]
  const longer = length + dt[1] - dt[0]
  const keep: Member[] = []
  const gone: string[] = []
  const rowsOfPosts = new Map<number, Member[]>()
  for (const p of posts) { const k = Math.round(sOf(p.start) * 20); rowsOfPosts.set(k, [...(rowsOfPosts.get(k) ?? []), p]) }
  let r = 0
  for (const list of rowsOfPosts.values()) {
    const row = sorted(list, f.u)
    const want = row.length === bays(length) + 1 ? bays(longer) + 1 : row.length
    const [a, b] = [row[0], row[row.length - 1]]
    const between = row.slice(1, -1)
    keep.push(a)
    for (let i = 1; i < want - 1; i++) {
      const p = add2(flat(a.start), sub2(flat(b.start), flat(a.start)), i / (want - 1))
      const like = between[i - 1] ?? { ...a, id: freshId(m, 'linearSolid', `post-${r}-${i}`) }
      const head = Math.max(a.start.y, a.end.y)
      keep.push(want === row.length ? like : { ...like, start: at3(p, a.start.y), end: at3(p, a.end.y), [a.start.y <= a.end.y ? 'start' : 'end']: at3(p, groundAt(m, p, head - 0.5)) })
    }
    if (row.length > 1) keep.push(b)
    gone.push(...between.slice(Math.max(0, want - 2)).map((p) => p.id))
    r++
  }
  out = put(gone.length > 0 ? withoutMembers(out, gone) : out, 'linearSolids', ...keep)
  let a: Pergola = { ...(out.assemblies.find((x) => x.id === f.a.id) as Pergola), postIds: keep.map((p) => p.id) }

  // rafters: as many as asked, spread between the first and the last
  const spacing = spacingOf(f)
  const have = sorted(out.linearSolids.filter((s) => f.rafters.some((x) => x.id === s.id)), f.u)
  const [ta, tb] = have.length > 1 ? [tOf(have[0].start), tOf(have[have.length - 1].start)] : [f.t[0] + dt[0] + dot2(by, f.u) + 0.04, f.t[1] + dt[1] + dot2(by, f.u) - 0.04]
  const want = typeof values.count === 'number' ? values.count : typeof values.spacing === 'number' && spacing !== null ? Math.max(2, Math.round((tb - ta) / values.spacing) + 1) : have.length
  if (want !== have.length) {
    if (want > 1 && (tb - ta) / (want - 1) < LEAST_GAP - 1e-6) return refuse('TOO_SMALL', f.a.id)
    const rows = out.linearSolids.filter((s) => f.rows.some((x) => x.id === s.id))
    const beam = rows[0]
    const [s0, s1] = span(rows.map((x) => sOf(x.start)))
    const like: Member = have[0] ?? { id: '', levelId: beam.levelId, role: 'PERGOLA_BEAM', start: at3(add2({ x: 0, z: 0 }, f.n, f.wall ? s0 - 0.04 : s0 - 0.07), beam.start.y + beam.width / 2 + 0.077), end: at3(add2({ x: 0, z: 0 }, f.n, s1 + 0.07), beam.start.y + beam.width / 2 + 0.077), width: 0.154, depth: 0.048, ...(beam.materialId ? { materialId: beam.materialId } : {}) }
    const next: Member[] = []
    for (let i = 0; i < want; i++) {
      const t = want === 1 ? (ta + tb) / 2 : ta + ((tb - ta) * i) / (want - 1)
      const to = (p: Vec3): Vec3 => { const q = add2(flat(p), f.u, t - tOf(p)); return { x: r6(q.x), y: p.y, z: r6(q.z) } }
      next.push({ ...like, id: have[i]?.id ?? freshId(m, 'linearSolid', `rafter-${i}`), start: to(like.start), end: to(like.end) })
    }
    out = put(withoutMembers(out, have.slice(want).map((s) => s.id)), 'linearSolids', ...next)
    a = { ...a, secondaryBeamIds: next.map((s) => s.id) }
  }
  return { ...out, assemblies: out.assemblies.map((x) => (x.id === a.id ? a : x)) }
}

/** Is the wall the frame hangs on behind both ends of the beam on it? */
function offWall(m: Model, f: Frame): boolean {
  if (!f.wall) return false
  const back = f.rows.reduce((p, q) => (dot2(flat(q.start), f.n) < dot2(flat(p.start), f.n) ? q : p))
  return [back.start, back.end].some((p, i) => {
    const q = add2(add2(flat(p), f.n, -back.depth / 2 - 0.06), sub2(flat(i === 0 ? back.end : back.start), flat(p)), 0.02)
    return solidAt(m, q, p.y) === null
  })
}

/** How far it is turned from lying along the house, degrees. */
const turnOf = (f: Frame): number => {
  const a = (Math.atan2(f.u.z, f.u.x) * 180) / Math.PI
  return Math.round((a - Math.round(a / 90) * 90) * 10) / 10
}

/** The frame turned about its middle: its posts go to the ground where they come to stand. */
function turned(m: Model, f: Frame, by: number): Model {
  const [c, s] = [Math.cos((by * Math.PI) / 180), Math.sin((by * Math.PI) / 180)]
  const mid = add2({ x: f.u.x * ((f.t[0] + f.t[1]) / 2), z: f.u.z * ((f.t[0] + f.t[1]) / 2) }, f.n, (f.s[0] + f.s[1]) / 2)
  const to = (p: Vec3): Vec3 => { const d = sub2(flat(p), mid); return { x: r6(mid.x + d.x * c - d.z * s), y: p.y, z: r6(mid.z + d.x * s + d.z * c) } }
  const posts = f.posts.map((p) => {
    const next = { ...p, start: to(p.start), end: to(p.end) }
    const low = p.start.y <= p.end.y ? 'start' : 'end'
    const head = Math.max(p.start.y, p.end.y) - 0.5
    return Math.abs(groundAt(m, flat(p.start), head) - footOf(p)) < 0.03 ? { ...next, [low]: { ...next[low], y: groundAt(m, flat(next.start), head) } } : next
  })
  return put(m, 'linearSolids', ...posts, ...[...f.rows, ...f.cross, ...f.rafters].map((x) => ({ ...x, start: to(x.start), end: to(x.end) })))
}

/** A frame that hung on its wall, taken away from it: it stands by itself, on posts of its own where the wall held it. */
function loosened(m: Model, f: Frame, out: number): Model {
  const to = (p: Vec3): Vec3 => ({ x: r6(p.x + f.n.x * out), y: p.y, z: r6(p.z + f.n.z * out) })
  const free = [...f.posts, ...f.rows, ...f.cross, ...f.rafters].map((s): LinearSolid => { const { hostId: _, ...bare } = s; return { ...bare, start: to(s.start), end: to(s.end) } })
  const back = f.rows.reduce((p, q) => (dot2(flat(q.start), f.n) < dot2(flat(p.start), f.n) ? q : p))
  const d = dot2(flat(back.start), f.n)
  const outer = Math.max(...f.posts.map((p) => dot2(flat(p.start), f.n)))
  let next = put(m, 'linearSolids', ...free)
  const posts = f.posts.filter((p) => dot2(flat(p.start), f.n) > outer - 0.05).map((p, i): LinearSolid => {
    const { hostId: _, ...bare } = p
    const q = add2(flat(p.start), f.n, d + out - dot2(flat(p.start), f.n))
    const head = Math.max(p.start.y, p.end.y)
    const at = (v: Vec3): Vec3 => ({ x: r6(q.x), y: v.y === head ? head : groundAt(m, q, head - 0.5), z: r6(q.z) })
    return { ...bare, id: freshId(m, 'linearSolid', `frame-back-${i}`), start: at(p.start), end: at(p.end) }
  })
  next = put(next, 'linearSolids', ...posts)
  return { ...next, assemblies: next.assemblies.map((a) => (a.id === f.a.id ? { ...f.a, hostIds: [], postIds: [...f.a.postIds, ...posts.map((p) => p.id)] } : a)) }
}

const whole = (before: Model, was: Frame | null, draft: Model, id: string, more: { select?: string } = {}): EditResult => {
  const f = frameOf(draft, id)
  if (!f) return refuse('INVALID_MODEL', id)
  if (offWall(draft, f) && !(was && offWall(before, was))) return refuse('OUTSIDE_HOST', f.wall ?? id)
  const hit = membersHit(before, draft, membersOf(f))
  return hit ? { ok: false, refusal: hit } : settle(draft, more)
}

export const TIMBER_FRAME_EDITOR = editorOf({
  takes: (m, id) => frameOf(m, id) !== null,
  describe(m, id) {
    const f = frameOf(m, id)
    if (!f) return null
    const at = (t: number, s: number): Vec2 => add2({ x: f.u.x * t, z: f.u.z * t }, f.n, s)
    const mid = at((f.t[0] + f.t[1]) / 2, (f.s[0] + f.s[1]) / 2)
    const y = f.rows[0].start.y
    const [p0, p1] = [at(f.t[0], f.s[0]), at(f.t[1], f.s[1])]
    const box = { minX: Math.min(p0.x, p1.x), maxX: Math.max(p0.x, p1.x), minZ: Math.min(p0.z, p1.z), maxZ: Math.max(p0.z, p1.z) }
    const lines = boxLines(box, f.top)
    const levelId = f.posts[0].levelId
    const numbers: NumberSpec[] = []
    const handles: HandleSpec[] = []
    const ends = (side: ReturnType<typeof sidesOf>[number]): Vec3[] => (side.along === 't' ? [at(f.t[side.end], f.s[0]), at(f.t[side.end], f.s[1])] : [at(f.t[0], f.s[side.end]), at(f.t[1], f.s[side.end])]).map((p) => at3(p, y))
    for (const side of sidesOf(f)) {
      const [lo, hi] = side.along === 't' ? f.t : f.s
      const value = hi - lo
      numbers.push({ key: side.key, group: 'SIZE', type: 'LENGTH', value, lo: Math.min(value, 1), hi: Math.max(value, side.along === 't' ? 14 : 8) })
      const p = side.along === 't' ? at(f.t[side.end], (f.s[0] + f.s[1]) / 2) : at((f.t[0] + f.t[1]) / 2, f.s[side.end])
      handles.push({ key: side.key, shape: 'SIDE', at: at3(p, y), axes: [{ param: side.key, axis: at3(side.out, 0), lines: { edges: ends(side) } }] })
    }
    for (const i of [0, 1] as const) {
      const [p, q] = [sidesOf(f).find((x) => x.along === 't' && x.end === i), sidesOf(f).find((x) => x.along === 's' && x.end === 1)]
      if (p && q) handles.push({ key: `corner-${i + 1}`, shape: 'CORNER', at: at3(at(f.t[i], f.s[1]), y), axes: [p, q].map((x) => ({ param: x.key, axis: at3(x.out, 0), lines: { edges: [at3(at(f.t[i], f.s[1]), y)] } })) })
    }
    const height = f.top - f.foot
    numbers.push({ key: 'height', group: 'SIZE', type: 'LENGTH', value: height, lo: Math.min(height, 1.9), hi: Math.max(height, 4.5) })
    numbers.push({ key: 'thickness', group: 'SIZE', type: 'LENGTH', value: f.posts[0].width, lo: Math.min(f.posts[0].width, 0.08), hi: Math.max(f.posts[0].width, 0.4), step: 0.01 })
    const run = f.t[1] - f.t[0] - 0.08
    numbers.push({ key: 'count', group: 'MODULE', type: 'COUNT', value: f.rafters.length, lo: 0, hi: Math.max(f.rafters.length, Math.min(60, Math.floor(run / LEAST_GAP))), steady: true })
    const spacing = spacingOf(f)
    if (spacing !== null) numbers.push({ key: 'spacing', group: 'MODULE', type: 'LENGTH', value: spacing, lo: Math.min(spacing, Math.max(LEAST_GAP, run / 59) + 0.01), hi: Math.max(spacing, run), step: 0.05, steady: true })
    const slide = f.wall === null ? (['x', 'z'] as const) : Math.abs(f.u.x) > 1 - 1e-6 ? (['x'] as const) : Math.abs(f.u.z) > 1 - 1e-6 ? (['z'] as const) : []
    for (const k of slide) numbers.push({ key: k, group: 'PLACE', type: 'LENGTH', value: mid[k], lo: mid[k] - 12, hi: mid[k] + 12 })
    if (slide.length === 0) numbers.push({ key: 'offset', group: 'PLACE', type: 'LENGTH', value: 0, lo: -12, hi: 12 })
    // off its wall it stands by itself, and turns
    if (f.wall) numbers.push({ key: 'push', group: 'PLACE', type: 'LENGTH', value: 0, lo: 0, hi: 6, sure: true })
    else numbers.push({ key: 'rotation', group: 'PLACE', type: 'ANGLE', value: turnOf(f), lo: turnOf(f) - 90, hi: turnOf(f) + 90, step: 1, snaps: [{ value: 0, code: 'RIGHT_ANGLE' }] })
    handles.push({ key: 'move', shape: 'MOVE', at: at3(mid, f.top), axes: [...(slide.length === 0 ? [{ param: 'offset', axis: at3(f.u, 0) }] : slide.map((k) => ({ param: k, axis: { x: k === 'x' ? 1 : 0, y: 0, z: k === 'z' ? 1 : 0 }, lines: lines[k] }))), ...(f.wall ? [{ param: 'push', axis: at3(f.n, 0) }] : [])] })
    if (!f.wall) handles.push({ key: 'turn', shape: 'TURN', at: at3(mid, f.top), axes: [{ param: 'rotation', axis: { x: 0, y: -1, z: 0 }, perMetre: 1 }] })
    handles.push({ key: 'top', shape: 'TOP', at: at3(at((f.t[0] + f.t[1]) / 2, f.s[1]), f.top), axes: [{ param: 'height', axis: UP, lines: { edges: [at3(mid, f.top)] } }] })
    return { kind: 'TIMBER_FRAME', name: f.a.name ?? null, numbers, others: lookParams(m, f.rows[0].materialId, FINISHES), handles, actions: ['REMOVE', 'DUPLICATE'], additions: [], skip: [f.a.id, ...membersOf(f)], levelId, ...(f.wall ? { plane: { at: at3(mid, y), n: at3(f.n, 0), within: (f.s[1] - f.s[0]) / 2 + 1 } } : {}), tapes: { clear: clearAround(m, levelId, box, new Set(f.wall ? [f.wall] : [])), moves: slide.map((k) => ({ param: k, axis: { x: k === 'x' ? 1 : 0, z: k === 'z' ? 1 : 0 } })) } }
  },
  apply(m, id, values) {
    const f = frameOf(m, id)
    if (!f) return refuse('NOT_EDITABLE', id)
    let next = changed(m, f, values)
    if ('ok' in next) return next
    let now = frameOf(next, f.a.id)
    if (now?.wall && typeof values.push === 'number' && values.push > 0.005) next = loosened(next, now, values.push)
    now = frameOf(next, f.a.id)
    if (now && typeof values.rotation === 'number' && Math.abs(values.rotation - turnOf(now)) > 0.05) {
      if (now.wall) return refuse('NOT_EDITABLE', now.wall)
      next = turned(next, now, values.rotation - turnOf(now))
      now = frameOf(next, f.a.id)
    }
    return whole(m, f, now ? paint(next, 'linearSolids', membersOf(now), values) : next, f.a.id)
  },
  remove(m, id) {
    const f = frameOf(m, id)
    if (!f) return refuse('NOT_EDITABLE', id)
    const out = withoutMembers(m, [...membersOf(f), f.a.id])
    return settle({ ...out, assemblies: out.assemblies.filter((a) => a.id !== f.a.id) })
  },
  duplicate(m, id, at) {
    const f = frameOf(m, id)
    if (!f) return refuse('NOT_EDITABLE', id)
    const width = f.t[1] - f.t[0]
    const depth = f.s[1] - f.s[0]
    const mid = add2({ x: f.u.x * ((f.t[0] + f.t[1]) / 2), z: f.u.z * ((f.t[0] + f.t[1]) / 2) }, f.n, (f.s[0] + f.s[1]) / 2)
    const steps: Vec2[] = at ? [f.wall ? { x: f.u.x * dot2(sub2(at, mid), f.u), z: f.u.z * dot2(sub2(at, mid), f.u) } : sub2(at, mid)] : [width + 0.3, -width - 0.3].map((d) => ({ x: f.u.x * d, z: f.u.z * d }))
    if (!at && !f.wall) steps.push(...[depth + 0.3, -depth - 0.3].map((d) => ({ x: f.n.x * d, z: f.n.z * d })))
    // against a wall with no room beside it, it is set down free in front
    if (!at && f.wall) steps.push({ x: f.n.x * (depth + 0.5), z: f.n.z * (depth + 0.5) })
    let why: EditResult = refuse('NO_ROOM', id)
    for (const by of steps) {
      const free = f.wall !== null && Math.abs(dot2(by, f.n)) > 0.1
      const ids = new Map(membersOf(f).map((x, i) => [x, freshId(m, 'linearSolid', `frame-${i}`)]))
      const group = freshId(m, 'assembly', 'frame')
      const to = (p: Vec3): Vec3 => ({ x: r6(p.x + by.x), y: p.y, z: r6(p.z + by.z) })
      const copies = [...f.posts, ...f.rows, ...f.cross, ...f.rafters].map((s): LinearSolid => {
        const { hostId: _, ...bare } = s
        return { ...(free ? bare : s), id: ids.get(s.id)!, start: to(s.start), end: to(s.end) }
      })
      const name = (list: readonly string[]): string[] => list.map((x) => ids.get(x)!)
      let posts = name(f.a.postIds)
      if (free) {
        // the beam that hung on the wall gets posts of its own
        const back = f.rows.reduce((p, q) => (dot2(flat(q.start), f.n) < dot2(flat(p.start), f.n) ? q : p))
        const d = dot2(flat(back.start), f.n)
        for (const [i, p] of f.posts.entries()) {
          const q = add2(add2(flat(p.start), f.n, d - dot2(flat(p.start), f.n)), by)
          const pid = freshId(m, 'linearSolid', `frame-back-${i}`)
          copies.push({ ...p, id: pid, start: at3(q, p.start.y), end: at3(q, p.end.y) })
          posts = [...posts, pid]
        }
      }
      const { evidence: _e, name: _n, ...rest } = f.a
      const a: Pergola = { ...rest, id: group, hostIds: free ? [] : f.a.hostIds, postIds: posts, primaryBeamIds: name(f.a.primaryBeamIds), secondaryBeamIds: name(f.a.secondaryBeamIds) }
      const done = whole(m, null, { ...put(m, 'linearSolids', ...copies), assemblies: [...m.assemblies, a] }, group, { select: group })
      if (done.ok) return done
      why = done
    }
    return why
  },
})

// ---------------------------------------------------------------------------
// New ones
// ---------------------------------------------------------------------------

type Place = { u: Vec2; n: Vec2; /** the back corner the frame starts from */ from: Vec2; width: number; depth: number; wall?: string; floor?: string }

/** A frame built at a place: beams on posts, the back one on the wall where there is one, and rafters or a closed ring of beams. */
function built(m: Model, p: Place, top: number, slats: boolean, look: { id: string }): { model: Model; group: string } | null {
  const level = groundLevel(m)
  if (!level) return null
  const [beam, thick, post, rafter] = [0.22, 0.08, 0.14, 0.154]
  const y = r6(top - (slats ? rafter : 0) - beam / 2)
  const at = (t: number, s: number, h: number): Vec3 => { const q = add2(add2(p.from, p.u, t), p.n, s); return { x: r6(q.x), y: r6(h), z: r6(q.z) } }
  const member = (label: string, role: 'PERGOLA_POST' | 'PERGOLA_BEAM', start: Vec3, end: Vec3, width: number, depth: number, hostId?: string): LinearSolid => ({ id: freshId(m, 'linearSolid', label), levelId: level.id, role, start, end, width, depth, materialId: look.id, ...(hostId ? { hostId } : {}) })
  const back = p.wall ? 0.04 + 0.002 : post / 2
  const front = p.depth - post / 2
  const rows = [member('beam-front', 'PERGOLA_BEAM', at(0, front, y), at(p.width, front, y), beam, thick), member('beam-back', 'PERGOLA_BEAM', at(0, back, y), at(p.width, back, y), beam, thick, p.wall)]
  const cross = slats ? [] : [thick / 2, p.width - thick / 2].map((t, i) => member(`beam-side-${i}`, 'PERGOLA_BEAM', at(t, back + thick / 2, y), at(t, front - thick / 2, y), beam, thick))
  const n = bays(p.width)
  const posts = (p.wall ? [front] : [front, back]).flatMap((s, r) => Array.from({ length: n + 1 }, (_, i) => {
    const t = post / 2 + ((p.width - post) * i) / n
    return member(`post-${r}-${i}`, 'PERGOLA_POST', at(t, s, groundAt(m, flat(at(t, s, 0)), top - 1)), at(t, s, y - beam / 2), post, post)
  }))
  const count = slats ? Math.max(2, Math.round((p.width - 0.08) / 0.6) + 1) : 0
  const rafters = Array.from({ length: count }, (_, i) => { const t = 0.04 + ((p.width - 0.08) * i) / (count - 1); return member(`rafter-${i}`, 'PERGOLA_BEAM', at(t, p.wall ? 0.002 : 0, y + beam / 2 + rafter / 2), at(t, p.depth, y + beam / 2 + rafter / 2), rafter, 0.048) })
  const group = freshId(m, 'assembly', slats ? 'pergola' : 'frame')
  const a: Pergola = { id: group, kind: 'PERGOLA', quality: 'COMPLETE', coverage: 'OPEN', hostIds: p.wall ? [p.wall] : [], postIds: posts.map((s) => s.id), primaryBeamIds: [...rows, ...cross].map((s) => s.id), secondaryBeamIds: rafters.map((s) => s.id), ...(p.floor ? { slabOrTerraceId: p.floor } : {}) }
  return { model: { ...put(m, 'linearSolids', ...posts, ...rows, ...cross, ...rafters), assemblies: [...m.assemblies, a] }, group }
}

/** Where a frame may go for a finger at a point: over the terrace it pointed at, on the wall by it, or free on the ground. */
function places(m: Model, edit: Parameters<Addition['add']>[1]): Place[] {
  const level = groundLevel(m)
  const y = (level?.elevation ?? 0) + 0.5
  const f = edit.host ? floorOf(m, edit.host) : null
  const out: Place[] = []
  const [w0, d0] = [num(edit.values, 'width', 4), num(edit.values, 'depth', 3)]
  const wall = hostWall(m, edit.host)
  if (f) {
    const c = { x: (reachOf(f.outline, { x: 1, z: 0 }) - reachOf(f.outline, { x: -1, z: 0 })) / 2, z: (reachOf(f.outline, { x: 0, z: 1 }) - reachOf(f.outline, { x: 0, z: -1 })) / 2 }
    const face = nearestFace(m, edit.at, y) && nearestFace(m, c, y)
    if (face) {
      const back = -reachOf(f.outline, { x: -face.n.x, z: -face.n.z }) - dot2(face.wall.start, face.n)
      const ts = f.outline.map((p) => dot2(sub2(p, face.wall.start), face.u))
      const [t0, t1] = [Math.max(0, Math.min(...ts)), Math.min(face.L, Math.max(...ts))]
      const depth = reachOf(f.outline, face.n) - dot2(face.wall.start, face.n)
      if (Math.abs(back) < 0.3 && t1 - t0 > 1.5 && depth > 1.2) for (const k of [1, 0.7]) out.push({ u: face.u, n: face.n, from: add2(face.wall.start, face.u, t0 + ((t1 - t0) * (1 - k)) / 2), width: Math.min(t1 - t0, 8) * k, depth: Math.min(depth, 5), wall: face.wall.id, floor: f.o.id })
    }
    const [x0, x1, z0, z1] = [-reachOf(f.outline, { x: -1, z: 0 }), reachOf(f.outline, { x: 1, z: 0 }), -reachOf(f.outline, { x: 0, z: -1 }), reachOf(f.outline, { x: 0, z: 1 })]
    const [w, d] = [Math.min(x1 - x0 - 0.2, 6), Math.min(z1 - z0 - 0.2, 4)]
    if (w > 1.2 && d > 1.2) out.push({ u: { x: 1, z: 0 }, n: { x: 0, z: 1 }, from: { x: clamp(edit.at.x - w / 2, x0 + 0.1, x1 - 0.1 - w), z: clamp(edit.at.z - d / 2, z0 + 0.1, z1 - 0.1 - d) }, width: w, depth: d, floor: f.o.id })
    return out
  }
  const face = nearestFace(m, edit.at, y, wall)
  if (face && (wall || face.out < 1.5)) {
    const t = drawnAlong(m, face, y)
    for (const k of [1, 0.75, 0.5]) for (const aside of [0, 1, -1]) {
      const w = Math.min(w0 * k, face.L)
      if (w >= 1) out.push({ u: face.u, n: face.n, from: add2(face.wall.start, face.u, clamp(t + aside, w / 2, face.L - w / 2) - w / 2), width: w, depth: d0, wall: face.wall.id })
    }
    return out
  }
  const [u, n] = [{ x: 1, z: 0 }, { x: 0, z: 1 }]
  for (const k of [1, 0.75]) out.push({ u, n, from: { x: edit.at.x - (w0 * k) / 2, z: edit.at.z - (d0 * k) / 2 }, width: w0 * k, depth: d0 * k })
  return out
}

const frameAddition = (code: 'PERGOLA' | 'TIMBER_FRAME'): Addition => ({
  code,
  fits: (m, host) => onWallOrPlot(m, host) || (host !== null && floorOf(m, host) !== null && floorOf(m, host)?.is !== 'balconies' && (floorOf(m, host)?.top ?? 9) < 1.5),
  add(m, edit) {
    const like = m.assemblies.find((a): a is Pergola => a.kind === 'PERGOLA')
    const worn = like && m.linearSolids.find((s) => s.id === like.primaryBeamIds[0])?.materialId
    const look = worn ? { model: m, id: worn } : materialFor(m, undefined, { colour: '#8a6a4a', finish: 'TIMBER_HORIZONTAL' })
    let why: EditResult = refuse('NO_ROOM', edit.host)
    for (const p of places(m, edit)) {
      const foot = groundAt(m, add2(add2(p.from, p.u, p.width / 2), p.n, p.depth / 2), 1.5)
      for (const height of typeof edit.values?.height === 'number' ? [edit.values.height] : [2.7, 2.5, 2.35, 2.2]) {
        const made = built(look.model, p, foot + height, code === 'PERGOLA', look)
        if (!made) continue
        const done = whole(m, null, made.model, made.group, { select: made.group })
        if (done.ok) return done
        why = done
      }
    }
    return why
  },
})

export const PERGOLA_ADDITION = frameAddition('PERGOLA')
export const TIMBER_FRAME_ADDITION = frameAddition('TIMBER_FRAME')
