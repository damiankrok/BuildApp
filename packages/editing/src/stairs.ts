/**
 * The stair inside the house: put elsewhere, turned a quarter, mirrored, wider or narrower, with more or fewer steps. Its
 * hole in the floor above and the walls built up under it go along; it may not run into a wall, nor start or end at one.
 *
 * The flights keep their lengths when the number of steps changes (the treads get deeper or shallower), and the well
 * between them keeps its width when the stair gets wider. A stair of which only the place is known has only a place.
 */
import { layoutStair, rightOf, stairDirectionVector, type FlightStair, type PlanRect, type Stair, type StairDirection, type StairLayout, type StairSegment, type Vec2, type Wall } from '@buildapp/model'
import type { EditResult } from './editor.js'
import { solidAt } from './floors.js'
import { moveRect, rectCentre } from './roof-carry.js'
import { wallNormal } from './roof-net.js'
import { clearAround } from './snapping.js'
import { add2, at3, boxLines, clamp, dot2, editorOf, elevationOf, len2, lookParams, num, paint, put, r6, refuse, settle, sub2, unit2, type Model, type NumberSpec } from './roof-kit.js'

const RISE = { least: 0.14, most: 0.21 }
const GOING = { least: 0.2, most: 0.4 }
const DIRECTIONS: readonly StairDirection[] = ['PLUS_X', 'PLUS_Z', 'MINUS_X', 'MINUS_Z']

const levelsOf = (m: Model, s: Stair) => ({ from: m.levels.find((l) => l.id === s.levelId), to: m.levels.find((l) => l.id === s.toLevelId) })
const laidOut = (m: Model, s: FlightStair): StairLayout | null => {
  const { from, to } = levelsOf(m, s)
  const l = from && to ? layoutStair(s, from, to) : null
  return l?.ok && l.extent ? l : null
}
const risersOf = (s: FlightStair): number => s.segments.reduce((n, x) => n + (x.kind === 'LANDING' ? 0 : x.risers), 0)

/** Whether the last riser of flight [i] climbs straight on to what follows: a landing it has no tread before, or the floor. */
const short = (list: readonly StairSegment[], i: number): boolean => { const n = list[i + 1]; return n !== undefined && n.kind === 'LANDING' && n.onRiser === true }

/** The same flights in [total] risers, each as long as it was; null when a tread would be no tread. */
function stepped(s: FlightStair, total: number): StairSegment[] | null {
  const flights = s.segments.flatMap((x, i) => (x.kind === 'FLIGHT' ? [{ i, extra: short(s.segments, i) ? 1 : 0, length: x.going * (x.risers - (short(s.segments, i) ? 1 : 0)), risers: x.risers }] : []))
  const fixed = s.segments.reduce((n, x) => n + (x.kind === 'WINDER' ? x.risers : 0), 0)
  const treads = total - fixed - flights.reduce((n, f) => n + f.extra, 0)
  const length = flights.reduce((n, f) => n + f.length, 0)
  if (treads < flights.length || length <= 0) return null
  const share = flights.map((f) => Math.max(1, Math.floor((treads * f.length) / length)))
  while (share.reduce((a, b) => a + b, 0) < treads) {
    const next = flights.map((f, k) => ({ k, lack: (treads * f.length) / length - share[k] })).sort((a, b) => b.lack - a.lack)[0]
    share[next.k]++
  }
  while (share.reduce((a, b) => a + b, 0) > treads) {
    const next = flights.map((f, k) => ({ k, spare: share[k] > 1 ? share[k] - (treads * f.length) / length : -Infinity })).sort((a, b) => b.spare - a.spare)[0]
    share[next.k]--
  }
  const out = [...s.segments]
  for (const [k, f] of flights.entries()) {
    const going = r6(f.length / share[k])
    if (going < GOING.least - 1e-6 || going > GOING.most + 1e-6) return null
    out[f.i] = { kind: 'FLIGHT', risers: share[k] + f.extra, going }
  }
  return out
}

type Turn = { quarter: number; mirrored: boolean; from: Vec2; to: Vec2; /** the plan's stretch about its middle, before it is turned */ scale: Vec2; along: Vec2 }
/** A plan point carried by the stair: stretched with it, mirrored, turned, moved. */
function carried(t: Turn, p: Vec2): Vec2 {
  let v = { x: (p.x - t.from.x) * t.scale.x, z: (p.z - t.from.z) * t.scale.z }
  if (t.mirrored) { const r = rightOf(t.along); const k = dot2(v, r); v = add2(v, r, -2 * k) }
  for (let i = 0; i < ((t.quarter % 4) + 4) % 4; i++) v = { x: -v.z, z: v.x }
  return { x: r6(t.to.x + v.x), z: r6(t.to.z + v.z) }
}

const rectOf = (w: Wall): PlanRect => {
  const n = wallNormal(w)
  const ps = [w.start, w.end, add2(w.start, n, -w.thickness), add2(w.end, n, -w.thickness)]
  return { minX: Math.min(...ps.map((p) => p.x)), maxX: Math.max(...ps.map((p) => p.x)), minZ: Math.min(...ps.map((p) => p.z)), maxZ: Math.max(...ps.map((p) => p.z)) }
}
const depthIn = (a: PlanRect, b: PlanRect): number => Math.min(a.maxX - b.minX, b.maxX - a.minX, a.maxZ - b.minZ, b.maxZ - a.minZ)

/** The walls built up under the stair: those whose top is stepped after it. */
const underStair = (m: Model, s: Stair): Wall[] => m.walls.filter((w) => w.levelId === s.levelId && w.kind === 'INTERIOR' && w.topProfile?.kind === 'POLYLINE' && depthIn(rectOf(w), s.footprint) > 0.02)

/** The hole in the floor above that the stair comes up through. */
const holeOf = (m: Model, s: Stair): { slab: string; index: number; polygon: Vec2[] } | null => {
  for (const slab of m.slabs) for (const [index, polygon] of (slab.holes ?? []).entries()) {
    if (slab.levelId !== s.toLevelId) continue
    const xs = polygon.map((p) => p.x)
    const zs = polygon.map((p) => p.z)
    if (depthIn({ minX: Math.min(...xs), maxX: Math.max(...xs), minZ: Math.min(...zs), maxZ: Math.max(...zs) }, s.footprint) > 0.3) return { slab: slab.id, index, polygon }
  }
  return null
}

/** The stepped top of a wall under the stair: under each step it passes, and as high as the storey where it passes none. */
function toppedUnder(m: Model, w: Wall, s: FlightStair, l: StairLayout): Wall {
  const base = elevationOf(m, w.levelId) + w.baseOffset
  // a riser below what is walked on there, and clear of the stair's own depth
  const clear = s.waist + l.riserHeight
  const plates = [...l.steps.flatMap((x) => (x.tread ? [{ poly: x.tread, y: x.top - clear }] : [])), ...l.landings.map((x) => ({ poly: x.polygon, y: x.top - clear }))]
  const u = unit2(sub2(w.end, w.start))
  const n = wallNormal(w)
  const L = len2(sub2(w.end, w.start))
  const inPoly = (p: Vec2, ring: readonly Vec2[]): boolean => {
    let c = false
    for (let i = 0, j = ring.length - 1; i < ring.length; j = i++) if (ring[i].z > p.z !== ring[j].z > p.z && p.x < ((ring[j].x - ring[i].x) * (p.z - ring[i].z)) / (ring[j].z - ring[i].z) + ring[i].x) c = !c
    return c
  }
  const at = (t: number): number | null => {
    let y = Infinity
    for (const k of [0.02, 0.5, 0.98]) for (const p of plates) if (inPoly(add2(add2(w.start, u, t), n, -w.thickness * k), p.poly)) y = Math.min(y, p.y)
    return y === Infinity ? null : r6(Math.max(Math.min(y - base, w.height), 0.05))
  }
  // where a step's edge crosses the wall its top changes
  const cuts = [0, L, ...plates.flatMap((p) => p.poly.map((q) => dot2(sub2(q, w.start), u)))].filter((t) => t >= 0 && t <= L).sort((a, b) => a - b).filter((t, i, all) => i === 0 || t - all[i - 1] > 1e-3)
  const points: Array<{ u: number; height: number }> = []
  const under = cuts.slice(1).map((b, i) => at((cuts[i] + b) / 2))
  for (let i = 0; i + 1 < cuts.length; i++) {
    // a crack past the last step goes on as the step beside it: the wall ends there, under the floor above
    const beside = cuts[i + 1] - cuts[i] < 0.3 ? Math.min(under[i - 1] ?? Infinity, under[i + 1] ?? Infinity) : Infinity
    const h = under[i] ?? Math.min(beside, w.height)
    const last = points[points.length - 1]
    if (last && Math.abs(last.height - h) < 1e-6) { last.u = r6(cuts[i + 1]); continue }
    points.push({ u: r6(cuts[i]), height: h }, { u: r6(i + 2 === cuts.length ? L : cuts[i + 1]), height: h })
  }
  return { ...w, topProfile: { kind: 'POLYLINE', points } }
}

/** What the stair stands in: a wall of either storey deeper than it did, or a wall right before its first or after its last step. */
function blocked(m: Model, before: Stair, after: Stair, own: ReadonlySet<string>, la: StairLayout | null, lb: StairLayout | null): string | null {
  for (const w of m.walls) {
    if (own.has(w.id) || (w.levelId !== before.levelId && w.levelId !== before.toLevelId)) continue
    const r = rectOf(w)
    const now = depthIn(r, after.footprint)
    if (now > 0.06 && now > Math.max(0, depthIn(r, before.footprint)) + 0.002) return w.id
  }
  if (!la || !lb) return null
  const ways = (l: StairLayout, k: 'first' | 'last'): Vec2[] => {
    const s = k === 'first' ? l.steps[0] : l.steps[l.steps.length - 1]
    const mid = add2(s.line.from, sub2(s.line.to, s.line.from), 0.5)
    return [0.3, 0.6].map((d) => add2(mid, s.direction, k === 'first' ? -d : d + (s.tread ? len2(sub2(s.tread[3] ?? s.tread[0], s.tread[0])) : 0)))
  }
  for (const [k, levelId] of [['first', before.levelId], ['last', before.toLevelId]] as const) {
    const y = elevationOf(m, levelId) + 1
    const shut = (l: StairLayout): string | null => ways(l, k).map((p) => solidAt(m, p, y)).find((x) => x !== null && !own.has(x)) ?? null
    const hit = shut(lb)
    if (hit && !shut(la)) return hit
  }
  return null
}

const turnOf = (d: StairDirection): number => DIRECTIONS.indexOf(d) * 90

function changed(m: Model, s: Stair, want: { x: number; z: number; quarter: number; mirrored: boolean; width?: number; steps?: number }): EditResult | { model: Model } {
  const middle = rectCentre(s.footprint)
  if (s.kind === 'PLACEHOLDER') {
    const next: Stair = { ...s, footprint: moveRect(s.footprint, { x: want.x - middle.x, z: want.z - middle.z }) }
    const hit = blocked(m, s, next, new Set(), null, null)
    return hit ? refuse('OVERLAPS', hit) : { model: put(m, 'stairs', next) }
  }
  const was = laidOut(m, s)
  if (!was?.extent) return refuse('UNSUPPORTED_SHAPE', s.id)
  const width = want.width ?? s.width
  const flights = want.steps !== undefined && want.steps !== risersOf(s) ? stepped(s, want.steps) : s.segments
  if (!flights) return refuse('NO_ROOM', s.id)
  // a landing that turns is as deep as the stair is wide, or as much deeper as it was
  const segments = flights.map((x) => (x.kind === 'LANDING' && x.turn !== 'NONE' ? { ...x, length: x.length + width - s.width } : x))
  // laid out where it stands first, then carried whole
  const here: FlightStair = { ...s, width, segments }
  const grown = laidOut(m, { ...here, footprint: { minX: -1e6, maxX: 1e6, minZ: -1e6, maxZ: 1e6 } })
  if (!grown?.extent) return refuse('NO_ROOM', s.id)
  const [e0, e1] = [was.extent, grown.extent]
  const [c0, c1] = [rectCentre(e0), rectCentre(e1)]
  const along = stairDirectionVector(s.direction)
  const to = { x: want.x + c0.x - middle.x, z: want.z + c0.z - middle.z }
  const own: Turn = { quarter: want.quarter, mirrored: want.mirrored, from: c1, to, scale: { x: 1, z: 1 }, along }
  const with_: Turn = { ...own, from: c0, scale: { x: (e1.maxX - e1.minX) / (e0.maxX - e0.minX), z: (e1.maxZ - e1.minZ) / (e0.maxZ - e0.minZ) } }
  const left = want.mirrored ? add2(here.start, rightOf(along), width) : here.start
  const flip = (x: 'LEFT' | 'RIGHT'): 'LEFT' | 'RIGHT' => (want.mirrored ? (x === 'LEFT' ? 'RIGHT' : 'LEFT') : x)
  const corners = [{ x: s.footprint.minX, z: s.footprint.minZ }, { x: s.footprint.maxX, z: s.footprint.maxZ }]
  // the stated footprint keeps its margins round the steps
  const spread = [{ x: e1.minX + corners[0].x - e0.minX, z: e1.minZ + corners[0].z - e0.minZ }, { x: e1.maxX + corners[1].x - e0.maxX, z: e1.maxZ + corners[1].z - e0.maxZ }].map((p) => carried(own, p))
  const next: FlightStair = {
    ...here,
    start: carried(own, left),
    direction: DIRECTIONS[(DIRECTIONS.indexOf(s.direction) + want.quarter + 4) % 4],
    segments: segments.map((x) => (x.kind === 'FLIGHT' || (x.kind === 'LANDING' && x.turn === 'NONE') ? x : { ...x, turn: flip(x.turn as 'LEFT' | 'RIGHT') })) as StairSegment[],
    footprint: { minX: Math.min(spread[0].x, spread[1].x), maxX: Math.max(spread[0].x, spread[1].x), minZ: Math.min(spread[0].z, spread[1].z), maxZ: Math.max(spread[0].z, spread[1].z) },
    ...(s.balustrade ? { balustrade: { ...s.balustrade, side: flip(s.balustrade.side) } } : {}),
  }
  const now = laidOut(m, next)
  if (!now) return refuse('NO_ROOM', s.id)
  if (now.riserHeight < RISE.least - 1e-6 && now.riserHeight < was.riserHeight - 1e-6) return refuse('OUT_OF_RANGE', s.id)
  if (now.riserHeight > RISE.most + 1e-6 && now.riserHeight > was.riserHeight + 1e-6) return refuse('OUT_OF_RANGE', s.id)
  const walls = underStair(m, s)
  const hit = blocked(m, s, next, new Set(walls.map((w) => w.id)), was, now)
  if (hit) return refuse('OVERLAPS', hit)
  let out = put(m, 'stairs', next)
  const same = width === s.width && flights === s.segments
  out = put(out, 'walls', ...walls.map((w): Wall => {
    // a wall mirrored runs the other way, so that its outer line stays its outer line
    const [a, b] = want.mirrored ? [w.end, w.start] : [w.start, w.end]
    const moved: Wall = { ...w, start: carried(with_, a), end: carried(with_, b) }
    if (!same) return toppedUnder(out, moved, next, now)
    if (!want.mirrored || w.topProfile?.kind !== 'POLYLINE') return moved
    const L = len2(sub2(w.end, w.start))
    return { ...moved, topProfile: { kind: 'POLYLINE', points: [...w.topProfile.points].reverse().map((p) => ({ u: r6(clamp(L - p.u, 0, L)), height: p.height })) } }
  }))
  const hole = holeOf(m, s)
  if (hole) {
    const slab = out.slabs.find((x) => x.id === hole.slab)!
    const cut = hole.polygon.map((p) => {
      // its edges keep their distance from the steps' outline
      const q = { x: p.x < c0.x ? e1.minX + p.x - e0.minX : e1.maxX + p.x - e0.maxX, z: p.z < c0.z ? e1.minZ + p.z - e0.minZ : e1.maxZ + p.z - e0.maxZ }
      return carried(own, same ? { x: p.x - c0.x + c1.x, z: p.z - c0.z + c1.z } : q)
    })
    out = put(out, 'slabs', { ...slab, holes: (slab.holes ?? []).map((h, i) => (i === hole.index ? (want.mirrored ? cut.reverse() : cut) : h)) })
  }
  return { model: out }
}

export const STAIR_EDITOR = editorOf({
  takes: (m, id) => m.stairs.some((s) => s.id === id),
  describe(m, id) {
    const s = m.stairs.find((x) => x.id === id)
    if (!s) return null
    const c = rectCentre(s.footprint)
    const y = elevationOf(m, s.levelId)
    const lines = boxLines(s.footprint, y)
    const more = { levelId: s.levelId, inside: true, skip: underStair(m, s).map((w) => w.id), tapes: { clear: clearAround(m, s.levelId, s.footprint, new Set(underStair(m, s).map((w) => w.id))), moves: [{ param: 'x', axis: { x: 1, z: 0 } }, { param: 'z', axis: { x: 0, z: 1 } }] } }
    const place: NumberSpec[] = [
      { key: 'x', group: 'PLACE', type: 'LENGTH', value: c.x, lo: c.x - 8, hi: c.x + 8 },
      { key: 'z', group: 'PLACE', type: 'LENGTH', value: c.z, lo: c.z - 8, hi: c.z + 8 },
    ]
    const move = { key: 'move', shape: 'MOVE' as const, at: at3(c, y + 1), axes: [{ param: 'x', axis: { x: 1, y: 0, z: 0 }, lines: lines.x }, { param: 'z', axis: { x: 0, y: 0, z: 1 }, lines: lines.z }] }
    const l = s.kind === 'FLIGHTS' ? laidOut(m, s) : null
    if (s.kind === 'PLACEHOLDER' || !l) return { kind: 'STAIR', name: s.name ?? null, numbers: place, handles: [move], ...more }
    const n = risersOf(s)
    const first = l.steps[0]
    return {
      kind: 'STAIR',
      name: s.name ?? null,
      numbers: [
        { key: 'width', group: 'SIZE', type: 'LENGTH', value: s.width, lo: Math.min(s.width, 0.7), hi: Math.max(s.width, 1.6), step: 0.01 },
        { key: 'steps', group: 'MODULE', type: 'COUNT', value: n, lo: Math.min(n, Math.ceil(l.rise / RISE.most)), hi: Math.max(n, Math.floor(l.rise / RISE.least)) },
        ...place,
        { key: 'rotation', group: 'PLACE', type: 'ANGLE', value: turnOf(s.direction), lo: 0, hi: 270, step: 90 },
      ],
      others: lookParams(m, s.materialId, ['TIMBER_HORIZONTAL', 'CONCRETE', 'STONE', 'METAL']),
      handles: [move, { key: 'width', shape: 'SIDE', at: at3(first.line.to, y + 0.3), axes: [{ param: 'width', axis: at3(rightOf(first.direction), 0), perMetre: 1 }] }, { key: 'turn', shape: 'TURN', at: at3(c, y + 1), axes: [{ param: 'rotation', axis: { x: 0, y: -1, z: 0 } }] }],
      actions: ['MIRROR'],
      ...more,
    }
  },
  apply(m, id, values) {
    const s = m.stairs.find((x) => x.id === id)
    if (!s) return refuse('NOT_EDITABLE', id)
    const c = rectCentre(s.footprint)
    const quarter = s.kind === 'FLIGHTS' ? Math.round((num(values, 'rotation', turnOf(s.direction)) - turnOf(s.direction)) / 90) : 0
    const done = changed(m, s, { x: num(values, 'x', c.x), z: num(values, 'z', c.z), quarter, mirrored: false, ...(typeof values.width === 'number' ? { width: values.width } : {}), ...(typeof values.steps === 'number' ? { steps: values.steps } : {}) })
    return 'ok' in done ? done : settle(paint(done.model, 'stairs', [id], values))
  },
  mirror(m, id) {
    const s = m.stairs.find((x) => x.id === id)
    if (s?.kind !== 'FLIGHTS') return refuse('NOT_EDITABLE', id)
    const done = changed(m, s, { ...rectCentre(s.footprint), quarter: 0, mirrored: true })
    return 'ok' in done ? done : settle(done.model)
  },
})
