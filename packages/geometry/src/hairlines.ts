/**
 * Partitions that end a hair before the wall they run up to. Lines measured off a drawing stop at the drawn line, so a
 * partition and the wall across its end stand a centimetre or three apart, and the light shows through the joint. The
 * model keeps what was measured; the wall is built up to the other.
 */
import type { CanonicalBuildingModel, Vec2, Wall, WallEnd } from '@buildapp/model'
import type { nominalExtent } from '@buildapp/model'

type Extent = ReturnType<typeof nominalExtent>

/** Wider than this it is a gap somebody drew. */
export const HAIRLINE_M = 0.045

type Box = { wall: Wall; u: Vec2; n: Vec2; length: number }

const boxOf = (wall: Wall): Box => {
  const [dx, dz] = [wall.end.x - wall.start.x, wall.end.z - wall.start.z]
  const length = Math.hypot(dx, dz)
  const u = { x: dx / length, z: dz / length }
  return { wall, u, n: { x: u.z, z: -u.x }, length }
}
const dot = (a: Vec2, b: Vec2): number => a.x * b.x + a.z * b.z

/** How far from [p] along [way] the wall stands; null when the way misses it, 0 when it begins inside. */
function reaches(b: Box, p: Vec2, way: Vec2): number | null {
  const q = { x: p.x - b.wall.start.x, z: p.z - b.wall.start.z }
  let near = 0
  let far = Infinity
  for (const [o, v, lo, hi] of [[dot(q, b.u), dot(way, b.u), 0, b.length], [dot(q, b.n), dot(way, b.n), -b.wall.thickness, 0]]) {
    if (Math.abs(v) < 1e-9) {
      if (o < lo - 1e-9 || o > hi + 1e-9) return null
      continue
    }
    const [a, c] = [(lo - o) / v, (hi - o) / v].sort((x, y) => x - y)
    near = Math.max(near, a)
    far = Math.min(far, c)
  }
  return near <= far + 1e-9 ? near : null
}

/** What stands ahead of an end of the wall within [most] metres: how far off, or null. */
export function gapAhead(model: CanonicalBuildingModel, wall: Wall, end: WallEnd, most: number): number | null {
  const own = boxOf(wall)
  const way = end === 'END' ? own.u : { x: -own.u.x, z: -own.u.z }
  const at = end === 'END' ? wall.end : wall.start
  return wallAhead(model, wall.levelId, [0.01, wall.thickness / 2, wall.thickness - 0.01].map((s) => ({ x: at.x - own.n.x * s, z: at.z - own.n.z * s })), way, most, new Set([wall.id]))
}

/** The nearest wall of the storey along [way] from any of [points], within [most] metres; those of [skip] are looked through. */
export function wallAhead(model: CanonicalBuildingModel, levelId: string, points: readonly Vec2[], way: Vec2, most: number, skip: ReadonlySet<string>): number | null {
  let best: number | null = null
  for (const w of model.walls) {
    if (skip.has(w.id) || w.levelId !== levelId) continue
    const box = boxOf(w)
    for (const p of points) {
      const d = reaches(box, p, way)
      if (d !== null && d <= most && (best === null || d < best)) best = d
    }
  }
  return best
}

/**
 * Where a partition runs aslant into a wall: how far each of its two faces still has to go to it. One corner touches; the
 * rest of the end is cut to the wall's face, as a mason would. Null where the wall ahead stands square, or none does.
 */
function slantAhead(model: CanonicalBuildingModel, wall: Wall, end: WallEnd): [number, number] | null {
  const own = boxOf(wall)
  const way = end === 'END' ? own.u : { x: -own.u.x, z: -own.u.z }
  const at = end === 'END' ? wall.end : wall.start
  const face = (s: number): Vec2 => ({ x: at.x - own.n.x * s, z: at.z - own.n.z * s })
  let best: [number, number] | null = null
  for (const w of model.walls) {
    if (w.id === wall.id || w.levelId !== wall.levelId) continue
    const box = boxOf(w)
    const c = Math.abs(dot(own.u, box.u))
    if (c < 1e-3 || c > 0.985) continue
    const [p, q] = [reaches(box, face(0.0005), way), reaches(box, face(wall.thickness - 0.0005), way)]
    if (p === null || q === null || Math.min(p, q) > HAIRLINE_M || Math.max(p, q) > wall.thickness * 6) continue
    if (!best || Math.min(p, q) < Math.min(...best)) best = [p, q]
  }
  return best && Math.max(...best) > 1e-3 ? best : null
}

/** [extents] with every free end of a partition built up to the wall it all but touches. */
export function withoutHairlines(model: CanonicalBuildingModel, extents: ReadonlyMap<string, Extent>): Map<string, Extent> {
  const out = new Map(extents)
  for (const w of model.walls) {
    const e = out.get(w.id)
    if (!e || w.kind !== 'INTERIOR') continue
    const L = Math.hypot(w.end.x - w.start.x, w.end.z - w.start.z)
    const free = (outer: number, inner: number, at: number): boolean => Math.abs(outer - at) < 1e-9 && Math.abs(inner - at) < 1e-9
    const a = free(e.start.outer, e.start.inner, 0) ? gapAhead(model, w, 'START', HAIRLINE_M) : null
    const b = free(e.end.outer, e.end.inner, L) ? gapAhead(model, w, 'END', HAIRLINE_M) : null
    const slantA = free(e.start.outer, e.start.inner, 0) ? slantAhead(model, w, 'START') : null
    const slantB = free(e.end.outer, e.end.inner, L) ? slantAhead(model, w, 'END') : null
    if (slantA || slantB) {
      const start = slantA ? { ...e.start, outer: -slantA[0], inner: -slantA[1] } : a ? { ...e.start, outer: -a, inner: -a } : e.start
      const end = slantB ? { ...e.end, outer: L + slantB[0], inner: L + slantB[1] } : b ? { ...e.end, outer: L + b, inner: L + b } : e.end
      out.set(w.id, { ...e, start, end })
      continue
    }
    if (!a && !b) continue
    out.set(w.id, { ...e, ...(a ? { start: { ...e.start, outer: -a, inner: -a } } : {}), ...(b ? { end: { ...e.end, outer: L + b, inner: L + b } } : {}) })
  }
  return out
}
