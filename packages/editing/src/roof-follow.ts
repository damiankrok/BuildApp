/**
 * The roofs after the walls: called for every exterior wall pushed out or in.
 *
 * What is kept is the roof's pitch, its eaves' height and how far it stands out over the walls. So:
 * - a wall under an eave takes its slope along: the slope slides out level with the wall and the ridge behind it moves half as far
 *   and rises (or sinks) as the span grows (or shrinks);
 * - a wall under a gable takes the gable along: the roof gets longer or shorter, nothing else changes;
 * - a wing whose ridge ran into the main ridge goes on meeting it, by its own pitch: a step between two ridges would
 *   leave a triangle no roof covers;
 * - where only a part of a wall went out, the slope over that part runs on down (or along) over it, and the wall ends
 *   under it, lower at an eave; where a part went in, the roof stays and shelters the recess;
 * - dormers and rooflights stay where they were on their slope, chimneys where they stand in the house, each as far out
 *   of the roof as before; gable frames and parapets are fitted again.
 * Where none of this gives a whole roof — a ridge would vanish, a window would stand out of its lowered wall, a wall
 * would be left bare — the push is refused (`ROOF_WOULD_BREAK`, with the object it breaks at).
 */
import { polygonIsSimple, roofPlaneTopAt, type Roof, type RoofPlane, type Vec2, type Wall } from '@buildapp/model'
import type { EditResult, RoofFollow, WallShift } from './editor.js'
import { covers, type Cover } from './roof-carry.js'
import { statePlanes } from './roof-planes.js'
import { settleRoofs } from './roof-rework.js'
import { boardsAlong, recope, restateFlat, statedEdges } from './roofs.js'
import { dormerPlanes, holdRidges, netOf, roofGroupOf, samePlane, slidePlane, solveNet, wallNormal, wallsUnder, writeNet, type EdgeWall, type Line, type Net, type NetEdge } from './roof-net.js'
import { add2, dot2, drop, elevationOf, len2, put, refuse, sub2, unit2, type Model } from './roof-kit.js'

/** How the walls one side of a roof bears on moved: all of it, a part of it, or none. */
type Move = { all: number } | { part: Array<{ wall: string; by: number }> } | null

function moveOf(under: readonly EdgeWall[], by: ReadonlyMap<string, number>): Move {
  if (under.length === 0) return null
  const best = Math.min(...under.map((w) => Math.abs(w.overhang)))
  const bears = under.filter((w) => Math.abs(Math.abs(w.overhang) - best) < 0.05)
  const moved = bears.filter((w) => by.has(w.wall.id))
  if (moved.length === 0) return null
  // storeys stand on each other: a stretch counts as staying only where no wall over or under it moved
  const u = unit2(sub2(moved[0].wall.end, moved[0].wall.start))
  const spanOf = (w: EdgeWall): [number, number] => { const t = [dot2(w.wall.start, u), dot2(w.wall.end, u)]; return [Math.min(...t), Math.max(...t)] }
  const still = bears.reduce((s, w) => {
    if (by.has(w.wall.id)) return s
    let left = [spanOf(w)]
    for (const o of moved) {
      const [a, b] = spanOf(o)
      left = left.flatMap(([p, q]): Array<[number, number]> => [[p, Math.min(q, a)], [Math.max(p, b), q]]).filter(([p, q]) => q - p > 1e-6)
    }
    return s + Math.min(w.along, left.reduce((t, [p, q]) => t + q - p, 0))
  }, 0)
  const d = by.get(moved[0].wall.id) as number
  if (still < 0.3 && moved.every((w) => Math.abs((by.get(w.wall.id) as number) - d) < 1e-6)) return { all: d }
  return { part: moved.map((w) => ({ wall: w.wall.id, by: by.get(w.wall.id) as number })) }
}

/**
 * The roofs after walls that turned under their eaves: a slope whose walls all lie on another line now turns with them, as
 * steep and as far out over them as it was. Null where no slope can turn, or the roof would be another shape.
 */
export function roofsTurned(before: Model, draft: Model): Model | null {
  let now = draft
  let turnedAny = false
  const dormers = dormerPlanes(before)
  const seen = new Set<string>()
  for (const plane of before.roofPlanes) {
    if (dormers.has(plane.id) || seen.has(plane.id)) continue
    const ids = roofGroupOf(before, plane.id)
    for (const id of ids) seen.add(id)
    const net = netOf(before.roofPlanes.filter((p) => ids.includes(p.id)))
    const lines = new Map<NetEdge, Line>()
    const next = net.planes.map((p, i) => {
      const eaves = net.edges[i].filter((e) => e.kind === 'EAVE')
      const under = eaves.flatMap((e) => wallsUnder(before, net, e))
      if (under.length === 0) return p
      const best = Math.min(...under.map((w) => Math.abs(w.overhang)))
      const bears = under.filter((w) => Math.abs(Math.abs(w.overhang) - best) < 0.05)
      const lies = bears.map((b) => { const w = draft.walls.find((x) => x.id === b.wall.id) ?? b.wall; const n = wallNormal(w); return { n, c: dot2(n, w.start), was: dot2(wallNormal(b.wall), b.wall.start) } })
      const [l] = lies
      if (lies.some((x) => dot2(x.n, l.n) < 1 - 1e-9 || Math.abs(x.c - l.c) > 2e-3)) return p
      if (dot2(l.n, p.downslope) > 1 - 1e-10 && Math.abs(l.c - l.was) < 1e-6) return p
      const foot = { x: l.n.x * l.c, z: l.n.z * l.c }
      const old = { x: p.downslope.x * l.was, z: p.downslope.z * l.was }
      for (const e of eaves) lines.set(e, { ...l.n, c: -(l.c + dot2(e.a, e.out) - l.was) })
      return { ...p, downslope: { x: l.n.x + 0, z: l.n.z + 0 }, datum: { ...foot, y: roofPlaneTopAt(p, old.x, old.z) } }
    })
    if (lines.size === 0) continue
    const solved = solveNet(net, next, () => 0, (e) => lines.get(e))
    if (!solved) return null
    now = writeNet(now, net, solved)
    // a ridge between slopes that no longer face each other falls to one side: it is a hip
    now = { ...now, roofEdges: now.roofEdges.map((e) => (net.at.has(e.planeIds[0]) && e.planeIds.length === 2 && (e.kind === 'RIDGE' || e.kind === 'HIP') ? { ...e, kind: Math.abs(e.start.y - e.end.y) < 1e-3 ? ('RIDGE' as const) : ('HIP' as const) } : e)) }
    turnedAny = true
  }
  if (!turnedAny) return null
  const settled = settleRoofs(before, now, new Map())
  return 'refusal' in settled ? null : settled.model
}

type Followed = { model: Model; changed: boolean } | Extract<EditResult, { ok: false }>
type Slid = Map<string, Vec2>

/** One roof of planes after the walls under it; what stands on it and under it is brought along once every roof has moved. */
function planesFollow(before: Model, draft: Model, ids: readonly string[], by: ReadonlyMap<string, number>, slid: Slid): Followed {
  const net = netOf(before.roofPlanes.filter((p) => ids.includes(p.id)))
  const moves = new Map<NetEdge, number>()
  const partly: Array<{ wall: string; by: number; overhang: number }> = []
  const next = [...net.planes]
  const seen = new Set<number>()
  const take = (edges: readonly NetEdge[]): Move => {
    const under = edges.flatMap((e) => wallsUnder(before, net, e))
    const m = moveOf(under, by)
    if (m && 'part' in m) for (const p of m.part) if (!partly.some((x) => x.wall === p.wall)) partly.push({ ...p, overhang: Math.max(0, under.find((w) => w.wall.id === p.wall)?.overhang ?? 0) })
    return m
  }
  for (let p = 0; p < net.planes.length; p++) {
    if (seen.has(p)) continue
    const surface = net.planes.flatMap((q, i) => (samePlane(q, net.planes[p]) ? [i] : []))
    for (const i of surface) seen.add(i)
    const eaves = surface.flatMap((i) => net.edges[i].filter((e) => e.kind === 'EAVE'))
    const m = take(eaves)
    if (!m || !('all' in m)) continue
    for (const i of surface) {
      next[i] = slidePlane(net.planes[i], m.all)
      slid.set(net.planes[i].id, { x: net.planes[i].downslope.x * m.all, z: net.planes[i].downslope.z * m.all })
      for (const e of net.edges[i]) if (e.kind === 'EAVE') moves.set(e, m.all)
    }
  }
  // the gable ends, each along its whole line
  const free = net.edges.flat().filter((e) => e.kind === 'VERGE' || e.kind === 'FREE')
  const done = new Set<NetEdge>()
  const ends: Array<{ out: Vec2; by: number }> = []
  for (const e of free) {
    if (done.has(e)) continue
    const line = free.filter((o) => dot2(o.out, e.out) > 0.999 && Math.abs(dot2(sub2(o.a, e.a), e.out)) < 0.02)
    for (const o of line) done.add(o)
    const m = take(line)
    if (!m || !('all' in m)) continue
    ends.push({ out: e.out, by: m.all })
    for (const o of line) moves.set(o, m.all)
  }
  // the covering over a gable frame and the slope beside it part at the wall, wherever the wall goes
  for (const e of net.edges.flat()) {
    if (!e.flush) continue
    const inner = net.planes[e.p].thickness >= net.planes[e.across as number].thickness
    const end = ends.find((x) => dot2(x.out, e.out) > 0.999 === inner && Math.abs(dot2(x.out, e.out)) > 0.999)
    if (end) moves.set(e, inner ? end.by : -end.by)
  }
  if (moves.size === 0 && partly.length === 0) return { model: draft, changed: false }
  const held = holdRidges(net, next)
  const solved = held ? solveNet(net, held, (e) => moves.get(e) ?? 0) : null
  if (!solved) return refuse('ROOF_WOULD_BREAK', ids[0])
  let out = draft
  if (partly.length > 0) {
    const jogged = shelter(before, draft, netOf(solved), partly)
    if (!jogged) return refuse('ROOF_WOULD_BREAK', partly[0].wall)
    out = jogged.model
    if (jogged.planes) {
      // the walls' roof has more corners than it had: its edges are stated again
      const was = before.roofEdges.filter((e) => e.planeIds.every((id) => net.at.has(id)))
      const owner = before.assemblies.find((a) => a.kind === 'ROOF' && a.planeIds.some((id) => net.at.has(id)))
      out = put(out, 'roofPlanes', ...jogged.planes)
      if (was.length > 0) {
        const edges = statedEdges(netOf(jogged.planes), was, owner?.id ?? ids[0])
        out = boardsAlong(before, put(drop(out, 'roofEdges', was.map((e) => e.id)), 'roofEdges', ...edges), was, edges)
        out = { ...out, assemblies: out.assemblies.map((a) => (owner && a.id === owner.id && a.kind === 'ROOF' ? { ...a, edgeIds: [...a.edgeIds.filter((x) => !was.some((e) => e.id === x)), ...edges.map((e) => e.id)] } : a)) }
      }
      return { model: out, changed: true }
    }
  }
  return { model: writeNet(out, net, solved), changed: true }
}

/**
 * The roof over parts of walls that went out: each slope runs on over the part, as far past it as it stood out before. And
 * the walls there (the return walls beside them too) end under whatever is over them. `planes` is undefined where the roof
 * already covers them all.
 */
function shelter(before: Model, draft: Model, net: Net, parts: ReadonlyArray<{ wall: string; by: number; overhang: number }>): { model: Model; planes?: RoofPlane[] } | null {
  const ids = net.planes.map((p) => p.id)
  let planes = [...net.planes]
  let grown = false
  const had = new Set(before.walls.map((w) => w.id))
  const under = (w: Wall, list: readonly RoofPlane[]): boolean => {
    const mid = add2(add2(w.start, sub2(w.end, w.start), 0.5), wallNormal(w), -w.thickness / 2)
    return list.some((p) => inside(mid, p.boundary))
  }
  for (const part of parts) {
    if (part.by <= 0) continue
    const w = draft.walls.find((x) => x.id === part.wall)
    if (!w) continue
    const n = wallNormal(w)
    const target = dot2(w.start, n) + part.overhang
    const now = netOf(planes)
    for (const e of now.edges.flat()) {
      if (e.kind === 'JOIN' || dot2(e.out, n) < 0.999) continue
      const need = target - dot2(e.a, n)
      if (need < 1e-4 || need > part.by + 0.05) continue
      const u = unit2(sub2(e.b, e.a))
      const L = len2(sub2(e.b, e.a))
      const [t0, t1] = [dot2(sub2(w.start, e.a), u), dot2(sub2(w.end, e.a), u)].sort((a, b) => a - b)
      const side = Math.min(part.overhang, 0.4)
      let [s0, s1] = [Math.max(0, t0 - side), Math.min(L, t1 + side)]
      if (s1 - s0 < 0.2) continue
      const ring = planes[e.p].boundary
      const k = ring.length
      const [prev, next] = [unit2(sub2(ring[e.i], ring[(e.i + k - 1) % k])), unit2(sub2(ring[(e.i + 2) % k], ring[(e.i + 1) % k]))]
      const atStart = s0 < 0.15
      const atEnd = L - s1 < 0.15
      if (atStart) s0 = 0
      if (atEnd) s1 = L
      // at a gable the slope's side runs on with it; at a hip its corner stays and the run-on begins there
      const [straight0, straight1] = [atStart && dot2(prev, n) > 0.999, atEnd && dot2(next, n) < -0.999]
      if ((atStart && !straight0 && dot2(prev, n) > 0.95) || (atEnd && !straight1 && dot2(next, n) < -0.95)) return null
      const [q0, q1] = [add2(e.a, u, s0), add2(e.a, u, s1)]
      const out = [...(straight0 ? [] : atStart ? [e.a] : [e.a, q0]), add2(q0, n, need), add2(q1, n, need), ...(straight1 ? [] : atEnd ? [e.b] : [q1, e.b])]
      const rest: Vec2[] = []
      for (let i = 2; i < k; i++) rest.push(ring[(e.i + i) % k])
      const boundary = tidyRing([...out, ...rest])
      if (!polygonIsSimple(boundary)) return null
      planes = planes.map((p, i) => (i === e.p ? { ...p, boundary } : p))
      grown = true
    }
  }
  const moved = new Set(parts.map((p) => p.wall))
  const high = Math.max(...planes.flatMap((p) => p.boundary.map((q) => roofPlaneTopAt(p, q.x, q.z))))
  const list = covers(put(draft, 'roofPlanes', ...planes))
  const walls = draft.walls.flatMap((w) => {
    // a level wall that grew out under the slope ends under it there, and is as high as it was elsewhere
    const o = before.walls.find((x) => x.id === w.id)
    if (o && !moved.has(w.id) && (w.topProfile ?? { kind: 'FLAT' }).kind === 'FLAT' && len2(sub2(w.end, w.start)) > len2(sub2(o.end, o.start)) + 1e-3 && pokesOut(draft, w, list)) {
      return [{ ...w, topProfile: { kind: 'FOLLOW_ROOF_PLANES' as const, planeIds: ids } }]
    }
    if (w.kind !== 'EXTERIOR' || !(moved.has(w.id) || !had.has(w.id)) || !under(w, planes)) return []
    if (elevationOf(draft, w.levelId) + w.baseOffset + w.height < lowest(w, planes) - 0.8) return []
    const own = w.topProfile?.kind === 'FOLLOW_ROOF_PLANES' ? w.topProfile.planeIds : []
    const height = Math.max(w.height, high - elevationOf(draft, w.levelId) - w.baseOffset)
    return [{ ...w, height, topProfile: { kind: 'FOLLOW_ROOF_PLANES' as const, planeIds: [...new Set([...own, ...ids])] } }]
  })
  return { model: put(draft, 'walls', ...walls), ...(grown ? { planes } : {}) }
}

/** Does the wall's level top stand out through the covering somewhere along it? */
const pokesOut = (m: Model, w: Wall, list: readonly Cover[]): boolean => {
  const top = elevationOf(m, w.levelId) + w.baseOffset + w.height
  for (let k = 0; k <= 20; k++) for (const c of [0.01, w.thickness - 0.01]) {
    const p = add2(add2(w.start, sub2(w.end, w.start), 0.002 + (0.996 * k) / 20), wallNormal(w), -c)
    const over = list.filter((x) => x.covers(p)).map((x) => x.underAt(p))
    if (over.length > 0 && top > Math.min(...over) + 0.01) return true
  }
  return false
}

const lowest = (w: Wall, planes: readonly RoofPlane[]): number => {
  const mid = add2(w.start, sub2(w.end, w.start), 0.5)
  return Math.min(...planes.filter((p) => inside(add2(mid, wallNormal(w), -0.05), p.boundary)).map((p) => roofPlaneTopAt(p, mid.x, mid.z)), Infinity)
}

const inside = (p: Vec2, ring: readonly Vec2[]): boolean => {
  let c = false
  for (let i = 0, j = ring.length - 1; i < ring.length; j = i++) if (ring[i].z > p.z !== ring[j].z > p.z && p.x < ((ring[j].x - ring[i].x) * (p.z - ring[i].z)) / (ring[j].z - ring[i].z) + ring[i].x) c = !c
  return c
}

/** Without corners that are none. */
function tidyRing(ring: readonly Vec2[]): Vec2[] {
  return ring.filter((q, i) => {
    const [a, b] = [ring[(i + ring.length - 1) % ring.length], ring[(i + 1) % ring.length]]
    const cross = (q.x - a.x) * (b.z - q.z) - (q.z - a.z) * (b.x - q.x)
    return Math.abs(cross) > 1e-6 * Math.max(1, len2(sub2(b, a)))
  })
}

/** A flat roof over a rectangle after its walls: each side goes with the wall it reaches to, from either side of it. */
function flatFollows(before: Model, draft: Model, r: Roof, by: ReadonlyMap<string, number>): Followed {
  const footprint = { ...r.footprint }
  const y = elevationOf(before, r.levelId) + r.eaveOffset
  let changed = false
  for (const [side, out] of [['minX', { x: -1, z: 0 }], ['maxX', { x: 1, z: 0 }], ['minZ', { x: 0, z: -1 }], ['maxZ', { x: 0, z: 1 }]] as const) {
    const sign = out.x + out.z
    const at = r.footprint[side] * sign
    const span = out.x !== 0 ? [r.footprint.minZ, r.footprint.maxZ] : [r.footprint.minX, r.footprint.maxX]
    const near = before.walls.flatMap((w) => {
      if (w.kind !== 'EXTERIOR') return []
      const f = dot2(wallNormal(w), out)
      if (Math.abs(f) < 0.999) return []
      const t = out.x !== 0 ? [w.start.z, w.end.z] : [w.start.x, w.end.x]
      const along = Math.min(Math.max(...t), span[1]) - Math.max(Math.min(...t), span[0])
      const y0 = elevationOf(before, w.levelId) + w.baseOffset
      const off = at - dot2(w.start, out)
      // its own wall, a wall it stands out over, or the face of the wall it abuts
      if (along < 0.3 || y0 > y || y0 + w.height < y - r.thickness - 0.6 || off < -0.06 || off > (f > 0 ? 2.5 : 0.06)) return []
      return [{ w, off, along, facing: f > 0 }]
    })
    const best = near.sort((a, b) => Math.abs(a.off) - Math.abs(b.off))[0]
    if (!best) continue
    const mates = near.filter((x) => Math.abs(x.off - best.off) < 0.06)
    const moved = mates.filter((x) => by.has(x.w.id))
    if (moved.length === 0) continue
    const d = (by.get(moved[0].w.id) as number) * (moved[0].facing ? 1 : -1)
    const still = mates.filter((x) => !by.has(x.w.id) && x.facing === moved[0].facing).reduce((s, x) => s + x.along, 0)
    if (still > 0.3 && d > 0) return refuse('ROOF_WOULD_BREAK', moved[0].w.id)
    if (still > 0.3) continue
    footprint[side] += d * sign
    changed = true
  }
  if (!changed) return { model: draft, changed: false }
  if (footprint.maxX - footprint.minX < 0.8 || footprint.maxZ - footprint.minZ < 0.8) return refuse('ROOF_WOULD_BREAK', r.id)
  const now = draft.roofs.find((x) => x.id === r.id)
  if (!now) return { model: draft, changed: false }
  return { model: restateFlat(before, draft, r, { ...now, footprint }), changed: true }
}

/**
 * A terrace in front of a wall that ends in line with the wall round its corner goes on ending in line with it: its edge
 * there goes along, though no wall stands on it.
 */
function alignedGround(before: Model, draft: Model, by: ReadonlyMap<string, number>): Model {
  let out = draft
  for (const w of before.walls) {
    const d = by.get(w.id)
    if (d === undefined || w.baseOffset !== 0) continue
    const n = wallNormal(w)
    const u = unit2(sub2(w.end, w.start))
    const L = len2(sub2(w.end, w.start))
    for (const list of ['terraces', 'platforms'] as const) {
      for (const t of before[list]) {
        const now = out[list].find((x) => x.id === t.id)
        if (!now || t.levelId !== w.levelId || now.polygon.length !== t.polygon.length) continue
        const hit = new Set<number>()
        t.polygon.forEach((a, i) => {
          const k = (i + 1) % t.polygon.length
          const b = t.polygon[k]
          if (Math.abs(dot2(sub2(a, w.start), n)) > 0.02 || Math.abs(dot2(sub2(b, w.start), n)) > 0.02) return
          const [t0, t1] = [dot2(sub2(a, w.start), u), dot2(sub2(b, w.start), u)].sort((x, y) => x - y)
          const beside = Math.min(Math.abs(t1), Math.abs(t0 - L)) < 0.05
          if (beside && Math.min(t1, L) - Math.max(t0, 0) < 0.1) for (const j of [i, k]) hit.add(j)
        })
        // only what the walls left where it was
        const still = [...hit].filter((i) => Math.abs(dot2(sub2(now.polygon[i], t.polygon[i]), n)) < 1e-6)
        if (still.length < 2) continue
        const polygon = now.polygon.map((p, i) => (still.includes(i) ? add2(p, n, d) : p))
        if (polygonIsSimple(polygon)) out = { ...out, [list]: out[list].map((x) => (x.id === t.id ? { ...x, polygon } : x)) }
      }
    }
  }
  return out
}

export const roofFollowsWalls: RoofFollow = (before, draft, shifts: readonly WallShift[]) => {
  const by = new Map(shifts.filter((s) => Math.abs(s.distance) > 1e-9).map((s) => [s.wallId, s.distance]))
  if (by.size === 0) return { ok: true, model: draft }
  let [was, now] = [before, draft]
  const slid: Slid = new Map()
  const flats: string[] = []
  let followed = 0
  for (const roof of before.roofs) {
    if (roof.kind === 'FLAT') {
      const r = flatFollows(was, now, roof, by)
      if (!('model' in r)) return r
      now = r.model
      if (r.changed) {
        followed++
        flats.push(roof.id)
      }
      continue
    }
    // a gable stated whole is taken along as planes, when it is concerned at all
    const [p, q] = [statePlanes(was, roof.id, true), statePlanes(now, roof.id, true)]
    if (!p || !q) {
      if (before.walls.some((w) => by.has(w.id) && w.topProfile?.kind === 'FOLLOW_ROOF' && w.topProfile.roofId === roof.id)) return refuse('ROOF_WOULD_BREAK', roof.id)
      continue
    }
    const r = planesFollow(p, q, p.assemblies.flatMap((a) => (a.id === roof.id && a.kind === 'ROOF' ? a.planeIds : [])), by, slid)
    if (!('model' in r)) return r
    if (!r.changed) continue
    was = p
    now = r.model
    followed++
  }
  const dormers = dormerPlanes(was)
  const seen = new Set<string>()
  for (const plane of before.roofPlanes) {
    if (dormers.has(plane.id) || seen.has(plane.id)) continue
    const ids = roofGroupOf(was, plane.id)
    for (const id of ids) seen.add(id)
    const r = planesFollow(was, now, ids, by, slid)
    if (!('model' in r)) return r
    if (r.changed) followed++
    now = r.model
  }
  const settled = settleRoofs(was, now, slid)
  if ('refusal' in settled) return { ok: false, refusal: settled.refusal }
  now = alignedGround(before, recope(was, settled.model, flats), by)
  return { ok: true, model: now, ...(followed > 0 ? { notices: [{ code: 'ROOF_FOLLOWED', count: followed }] } : {}) }
}
