/**
 * Where the head of a post is joined to something beside it. What it is joined to — the end of a roof, of a gable frame's
 * band, of a beam, the edge of a slab — goes on as it runs until it is over the post, and the post is cut to its under
 * side: one bend with no gap. A post leaning on a wall is cut to the wall's face; one standing off it is held by an arm.
 * The piece that fills the bend is hosted on the post and is the post's: moved, painted and taken away with it.
 */
import type { LinearSolid, Vec2 } from '@buildapp/model'
import { carries, flat, footAt, footOf, headAt, headOf, isColumn, isUpright, membersHit, standing, stanceOf, withoutMembers, type Member, type Stance } from './carried.js'
import { floorOf } from './floors.js'
import { heightAt, partsOf } from './frame-legs.js'
import { nearestFace } from './ground.js'
import { freshId } from './ids.js'
import { covers } from './roof-carry.js'
import { add2, at3, dot2, elevationOf, len2, put, r6, sub2, unit2, type Model } from './roof-kit.js'

export const JOINTS = ['ROOF', 'FRAME', 'WALL', 'BEAM', 'SLAB'] as const
export type JointKind = (typeof JOINTS)[number]

/** Something a post can be joined to: where it ends beside the post, which way it goes on from there, and how deep it is. */
type End = {
  id: string
  kind: JointKind
  at: Vec2
  /** away from what it belongs to, level */
  out: Vec2
  top: number
  bottom: number
  /** how much it rises for each metre further out */
  slope: number
  /** across the bend, and what it is made of, where the piece carries on something of its own section */
  section?: { depth: number; materialId?: string }
  /** a wall: its face ends the post */
  face?: true
}

/** How far from its head a post still finds something to be joined to, and how far that then goes on to meet it. */
const REACH = 2.5
const UP = 3.5
const GOES_ON = 3
/** What touches is measured apart by a hair, never into each other. */
const HAIR = 0.002

const pieceOf = (m: Model, id: string): Member | undefined => m.linearSolids.find((s) => s.hostId === id && m.linearSolids.some((p) => p.id === id && isColumn(p)) && !isColumn(s))
/** The post whose bend this piece fills. */
export const postOf = (m: Model, id: string): string | null => {
  const s = m.linearSolids.find((x) => x.id === id)
  return s?.hostId !== undefined && pieceOf(m, s.hostId)?.id === id ? s.hostId : null
}
const linkOf = (m: Model, id: string) => m.relationships.find((r) => r.kind === 'CONNECTED_TO' && (r.from === id || r.from === pieceOf(m, id)?.id))

/** What of the house something named in the model is, to a post. */
function kindOf(m: Model, id: string): JointKind | null {
  if (m.walls.some((w) => w.id === id)) return 'WALL'
  if (m.wallPanels.some((p) => p.id === id)) return 'FRAME'
  if (m.linearSolids.some((s) => s.id === id)) return 'BEAM'
  if (m.roofPlanes.some((p) => p.id === id) || m.roofs.some((r) => r.id === id)) return 'ROOF'
  return floorOf(m, id) ? 'SLAB' : null
}

/** What the post is joined to beside it, or carries. */
export function jointOf(m: Model, s: Member): { id: string; kind: JointKind; beside: boolean } | null {
  const link = linkOf(m, s.id)
  const id = link?.to ?? carries(m, s)?.id
  const kind = id === undefined ? null : kindOf(m, id)
  return id !== undefined && kind ? { id, kind, beside: link !== undefined } : null
}

/** The model with the post [id] joined to nothing: its head stays where it is. */
export function unjoined(m: Model, id: string): Model {
  const piece = pieceOf(m, id)
  const link = linkOf(m, id)
  const bare = link ? { ...m, relationships: m.relationships.filter((r) => r.id !== link.id) } : m
  return piece ? withoutMembers(bare, [piece.id]) : bare
}

/** The edges of [outline] beside [p], nearest first: the point of each across from it, and the way out. */
function edgesBy(outline: readonly Vec2[], p: Vec2): Array<{ at: Vec2; out: Vec2; u: Vec2; d: number }> {
  const n = outline.length
  const turn = Math.sign(outline.reduce((s, q, i) => s + q.x * outline[(i + 1) % n].z - outline[(i + 1) % n].x * q.z, 0)) || 1
  return outline.flatMap((a, i) => {
    const b = outline[(i + 1) % n]
    const L = len2(sub2(b, a))
    if (L < 0.1) return []
    const u = unit2(sub2(b, a))
    const t = dot2(sub2(p, a), u)
    const out = turn > 0 ? { x: u.z, z: -u.x } : { x: -u.z, z: u.x }
    const at = add2(a, u, t)
    return t > 0 && t < L ? [{ at, out, u, d: Math.abs(dot2(sub2(p, at), out)) }] : []
  }).sort((a, b) => a.d - b.d)
}

/** Everything a post with its head at [p], [y] can be joined to. */
function endsNear(m: Model, s: Member, p: Vec2, y: number): End[] {
  const out: End[] = []
  const add = (e: End): void => {
    const d = Math.abs(dot2(sub2(p, e.at), e.out))
    if (d <= REACH && (e.top + e.bottom) / 2 - y <= UP && y - (e.top + e.bottom) / 2 <= REACH) out.push(e)
  }
  for (const c of covers(m)) {
    const e = edgesBy(c.outline, p).find((x) => Math.abs(c.topAt(add2(add2(x.at, x.out, -0.05), x.u, 0.1)) - c.topAt(add2(add2(x.at, x.out, -0.05), x.u, -0.1))) < 4e-3)
    if (!e) continue
    const [near, far] = [add2(e.at, e.out, -0.05), add2(e.at, e.out, -0.15)]
    const slope = (c.topAt(near) - c.topAt(far)) / 0.1
    if (slope > 0.01) continue // the upper edge of a slope: what is beyond it is another slope
    // the board along its edge is in front of it
    const board = m.linearSolids.filter((b) => b.role === 'FASCIA' && Math.abs(dot2(unit2(sub2(flat(b.end), flat(b.start))), e.out)) < 0.02 && Math.abs(b.start.y - c.topAt(near)) < 0.6).map((b) => dot2(sub2(flat(b.start), e.at), e.out) + b.depth / 2).filter((d) => d > 0 && d < 0.2)
    const by = Math.max(0, ...board)
    add({ id: c.id, kind: 'ROOF', at: add2(e.at, e.out, by), out: e.out, top: c.topAt(near) + slope * (0.05 + by), bottom: c.underAt(near) + slope * (0.05 + by), slope })
  }
  for (const f of m.wallPanels) {
    if (f.role !== 'GABLE_FRAME') continue
    const { top, under, legs, L } = partsOf(f)
    const u = unit2(sub2(f.end, f.start))
    const y0 = elevationOf(m, f.levelId)
    const start = add2(add2(f.start, u, legs.start?.out ?? 0), { x: -u.z, z: u.x }, f.thickness / 2)
    for (const [leg, k, away] of [[legs.start, 0, -1], [legs.end, L, 1]] as const) {
      if (leg || Math.abs(dot2(sub2(p, start), { x: -u.z, z: u.x })) > f.thickness / 2 + 1) continue
      const slope = ((heightAt(top, k) - heightAt(top, k - away * 0.1)) / 0.1)
      add({ id: f.id, kind: 'FRAME', at: add2(start, u, k), out: { x: u.x * away, z: u.z * away }, top: y0 + heightAt(top, k), bottom: y0 + heightAt(under, k), slope, section: { depth: f.thickness, materialId: f.materialId } })
    }
  }
  for (const b of m.linearSolids) {
    if (b.id === s.id || b.hostId === s.id || isUpright(b) || isColumn(b) || postOf(m, b.id) || ['COPING', 'FASCIA', 'VERGE_BOARD'].includes(b.role ?? '')) continue
    const run = sub2(flat(b.end), flat(b.start))
    if (len2(run) < 0.2) continue
    const u = unit2(run)
    if (Math.abs(dot2(sub2(p, flat(b.start)), { x: -u.z, z: u.x })) > b.depth / 2 + 1) continue
    const slope = (b.end.y - b.start.y) / len2(run)
    const half = (b.width / 2) * Math.hypot(1, slope)
    for (const [q, away] of [[b.start, -1], [b.end, 1]] as const) add({ id: b.id, kind: 'BEAM', at: flat(q), out: { x: u.x * away, z: u.z * away }, top: q.y + half, bottom: q.y - half, slope: slope * away, section: { depth: b.depth, materialId: b.materialId } })
  }
  for (const f of [...m.balconies, ...m.platforms, ...m.terraces]) {
    const o = floorOf(m, f.id)
    const e = o && edgesBy(o.outline, p)[0]
    if (o && e && o.top > footOf(s) + 0.5) add({ id: f.id, kind: 'SLAB', at: e.at, out: e.out, top: o.top, bottom: o.top - o.o.thickness, slope: 0 })
  }
  const w = nearestFace(m, p, y)
  if (w && w.t > 0 && w.t < w.L && w.out > -0.02) {
    const top = elevationOf(m, w.wall.levelId) + w.wall.baseOffset + w.wall.height
    add({ id: w.wall.id, kind: 'WALL', at: add2(p, w.n, -w.out), out: w.n, top: Math.min(y, top), bottom: Math.min(y, top) - s.width, slope: 0, face: true })
  }
  const from = (e: End): number => Math.hypot(dot2(sub2(p, e.at), e.out), (e.top + e.bottom) / 2 - y)
  return out.sort((a, b) => from(a) - from(b))
}

type Joined = { post: Member; piece: Omit<LinearSolid, 'id'> | null; to: string }

/** [s] joined to [e]: it stands in the line [e] goes on in, its foot where it was along it. Null: they do not meet. */
function meet(s: Member, e: End): Joined | null {
  const was = stanceOf(s)
  const foot = footOf(s)
  const at = (t: number): Vec2 => add2(e.at, e.out, t)
  const t0 = dot2(sub2(footAt(s), e.at), e.out)
  const turn = (Math.atan2(e.out.z, e.out.x) * 180) / Math.PI
  const lean = dot2(was.lean, e.out)
  const stance: Stance = { turn: r6(turn), lean: { x: lean * e.out.x, z: lean * e.out.z } }
  const as: Member = { ...s, depth: e.section?.depth ?? s.depth }
  const upTo = (y: number, normal: Vec2 & { y: number }): Member | null => (y - foot < 0.4 || y - foot > 12 ? null : standing(as, at(t0), foot, { id: e.id, y: r6(y), cut: { point: at3(at(t0 + lean * (y - foot)), y), normal: { x: normal.x, y: normal.y, z: normal.z } } }, stance))
  if (e.face && lean < -0.02) {
    // it leans on the wall: cut to its face
    const y = foot + (HAIR - t0) / lean
    const post = y <= e.top + REACH && t0 > HAIR ? upTo(y, { ...e.out, y: 0 }) : null
    if (post && y - headOf(s) < REACH) return { post, piece: null, to: e.id }
  }
  // the post's outer side, and what it is joined to going on to it
  const half = (as.width / 2) * Math.hypot(1, lean)
  const closing = 1 - lean * e.slope
  if (closing < 0.25) return null
  const cross = (side: number, y: number): number => (t0 + side * half + lean * (y - foot)) / closing
  const [far, near] = [Math.max(cross(1, e.top), cross(1, e.bottom)), cross(1, e.bottom)]
  if (cross(-1, e.bottom) > GOES_ON || t0 < -GOES_ON) return null
  const mid = cross(0, e.bottom - HAIR)
  const post = upTo(e.bottom - HAIR + e.slope * mid, { x: -e.slope * e.out.x, y: 1, z: -e.slope * e.out.z })
  if (!post) return null
  if (near <= HAIR + 0.005) return { post, piece: null, to: e.id }
  const [a, b] = [HAIR, far + 0.05]
  const middle = (e.top + e.bottom) / 2
  const point = (t: number): LinearSolid['start'] => ({ x: r6(at(t).x), y: r6(middle + e.slope * t), z: r6(at(t).z) })
  const outer = { x: r6(e.out.x), y: r6(-lean), z: r6(e.out.z) }
  return {
    post,
    to: e.id,
    piece: {
      levelId: s.levelId,
      hostId: s.id,
      role: 'FACADE_MEMBER',
      start: point(a),
      end: point(b),
      width: r6((e.top - e.bottom) / Math.hypot(1, e.slope)),
      depth: as.depth,
      startCut: { point: point(a), normal: { x: r6(e.out.x), y: 0, z: r6(e.out.z) } },
      endCut: { point: at3(at(t0 + half), foot), normal: outer },
      materialId: e.section?.materialId ?? s.materialId,
    },
  }
}

/** Where the head of [s] is, or was before an arm was put on it. */
function near(m: Model, s: Member): End[] {
  const piece = pieceOf(m, s.id)
  const link = linkOf(m, s.id)
  const arm = piece && link && kindOf(m, link.to) === 'WALL' ? piece.start.y + piece.width / 2 : null
  return endsNear(unjoined(m, s.id), s, headAt(s), arm ?? headOf(s))
}

/** The kinds of things beside the head of the post [s] it can be joined to, the nearest first. */
export function jointsFor(m: Model, s: Member): JointKind[] {
  return [...new Set(near(m, s).map((e) => e.kind))].filter((kind) => { const j = joined(m, s, (e) => e.kind === kind); return j !== null && !membersHit(m, j.model, j.ids) })
}

/** The post [s] put into the model joined to the nearest of what [wanted] takes that it reaches with nothing in the way; null where nothing meets it. */
export function joined(m: Model, s: Member, wanted: (e: { id: string; kind: JointKind }) => boolean): { model: Model; ids: string[] } | null {
  let blocked: { model: Model; ids: string[] } | null = null
  const old = pieceOf(m, s.id)
  const link = linkOf(m, s.id)
  const bare = unjoined(m, s.id)
  for (const e of near(m, s)) {
    const got = wanted(e) ? meet(s, e) : null
    if (!got) continue
    const piece = got.piece && { id: old?.id ?? freshId(bare, 'linearSolid', 'joint'), ...got.piece }
    const out = put(bare, 'linearSolids', got.post, ...(piece ? [piece] : []))
    const id = link?.id ?? freshId(bare, 'relationship', 'joint')
    const then = { model: { ...out, relationships: [...out.relationships, { id, kind: 'CONNECTED_TO' as const, from: piece?.id ?? s.id, to: got.to }] }, ids: piece ? [s.id, piece.id] : [s.id] }
    if (!membersHit(bare, then.model, then.ids)) return then
    blocked ??= then
  }
  return blocked
}

const same = (a: unknown, b: unknown): boolean => JSON.stringify(a, (_, v) => (typeof v === 'number' ? Math.round(v * 1e4) / 1e4 : v)) === JSON.stringify(b, (_, v) => (typeof v === 'number' ? Math.round(v * 1e4) / 1e4 : v))

/** The posts of [before] that were joined to something [draft] changed, joined to it as it is now; else to nothing. */
export function rejoined(before: Model, draft: Model): Model {
  let out = draft
  for (const link of before.relationships) {
    if (link.kind !== 'CONNECTED_TO') continue
    const id = postOf(before, link.from) ?? link.from
    const [was, is] = [before.linearSolids.find((s) => s.id === id), out.linearSolids.find((s) => s.id === id)]
    // one this edit put there itself is as it should be
    if (!was || !is || !isColumn(was) || was !== is || !out.relationships.some((r) => r.id === link.id)) continue
    const then = joined(before, was, (e) => e.id === link.to)
    if (!then || !same(then.model.linearSolids.find((s) => s.id === id), was)) continue
    const now = joined(out, is, (e) => e.id === link.to)
    if (!now) out = unjoined(out, id)
    else if (now.ids.some((x) => !same(now.model.linearSolids.find((s) => s.id === x), out.linearSolids.find((s) => s.id === x)))) out = now.model
  }
  return out
}
