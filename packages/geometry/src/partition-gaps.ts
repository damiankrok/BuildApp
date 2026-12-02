/**
 * v3.55.8 (audit: interior partitions stop 15 mm short of the exterior walls, a dark crack in every cut-away view): a
 * general delivery rule. An INTERIOR wall's end that stands within `PARTITION_GAP_M` of an exterior wall's face, square to
 * it and inside its length, runs on to that face. Moving a start shifts the wall's own openings back by the same
 * distance, so every opening stays where it was in plan. Each change is checked by the model's validation; a wall whose
 * change would not validate is left as it was.
 */
import { validateModel, type CanonicalBuildingModel, type Wall } from '@buildapp/model'

export const PARTITION_GAP_M = 0.03

export type PartitionClosure = { wallId: string; end: 'START' | 'END'; gap: number }

/** To a fixed point (at most three passes): a partition ending on another one that has just moved closes next pass. */
export function closePartitionGaps(model: CanonicalBuildingModel): { model: CanonicalBuildingModel; closed: PartitionClosure[] } {
  let current = model
  const closed: PartitionClosure[] = []
  for (let i = 0; i < 3; i++) {
    const r = closeOnce(current)
    if (r.closed.length === 0) break
    closed.push(...r.closed)
    current = r.model
  }
  return { model: current, closed }
}

function closeOnce(model: CanonicalBuildingModel): { model: CanonicalBuildingModel; closed: PartitionClosure[] } {
  const closed: PartitionClosure[] = []
  const r6 = (v: number): number => Math.round(v * 1e6) / 1e6
  const faces = model.walls.flatMap((w) => {
    const L = Math.hypot(w.end.x - w.start.x, w.end.z - w.start.z)
    if (L < 1e-6) return []
    const u = { x: (w.end.x - w.start.x) / L, z: (w.end.z - w.start.z) / L }
    // inward (towards c = thickness) is -n with n = (u.z, -u.x): both faces of the wall, as planes along u
    const inward = { x: -u.z, z: u.x }
    return [0, w.thickness].map((c) => ({ wall: w, u, L, normal: inward, origin: { x: w.start.x + inward.x * c, z: w.start.z + inward.z * c } }))
  })
  const walls = model.walls.map((w): Wall => w)
  const openings = [...model.openings]
  for (let wi = 0; wi < walls.length; wi++) {
    const w = walls[wi]
    if (w.kind !== 'INTERIOR') continue
    const L = Math.hypot(w.end.x - w.start.x, w.end.z - w.start.z)
    if (L < 0.1) continue
    const u = { x: (w.end.x - w.start.x) / L, z: (w.end.z - w.start.z) / L }
    let start = w.start
    let end = w.end
    let shift = 0
    for (const which of ['START', 'END'] as const) {
      const p = which === 'START' ? start : end
      // an end that already meets another wall's end is a junction: it stays
      if (model.walls.some((o) => o.id !== w.id && o.levelId === w.levelId && [o.start, o.end].some((q) => Math.hypot(q.x - p.x, q.z - p.z) < 0.002))) continue
      const out = which === 'START' ? { x: -u.x, z: -u.z } : u
      let best: { gap: number } | undefined
      for (const f of faces) {
        // the exterior shell's faces only: between partitions a gap is a door, a niche or a junction the model draws
        if (f.wall.id === w.id || f.wall.levelId !== w.levelId || f.wall.kind !== 'EXTERIOR') continue
        // square to this wall, and facing the end (the end walks along `out` into the face)
        if (Math.abs(f.u.x * u.x + f.u.z * u.z) > 0.01) continue
        const along = (p.x - f.origin.x) * f.u.x + (p.z - f.origin.z) * f.u.z
        if (along < -1e-6 || along > f.L + 1e-6) continue
        const dist = (p.x - f.origin.x) * f.normal.x + (p.z - f.origin.z) * f.normal.z
        const towards = -(out.x * f.normal.x + out.z * f.normal.z) * Math.sign(dist)
        const gap = Math.abs(dist)
        if (gap <= 1e-4 || gap > PARTITION_GAP_M || towards < 0.99) continue
        if (!best || gap < best.gap) best = { gap }
      }
      if (!best) continue
      const moved = { x: r6(p.x + out.x * best.gap), z: r6(p.z + out.z * best.gap) }
      if (which === 'START') {
        start = moved
        shift = best.gap
      } else end = moved
      closed.push({ wallId: w.id, end: which, gap: r6(best.gap) })
    }
    if (start === w.start && end === w.end) continue
    walls[wi] = { ...w, start, end }
    if (shift > 0) for (let i = 0; i < openings.length; i++) if (openings[i].wallId === w.id) openings[i] = { ...openings[i], offset: r6(openings[i].offset + shift) }
  }
  if (closed.length === 0) return { model, closed }
  const next = { ...model, walls, openings }
  const check = validateModel(next)
  if (!check.ok) return { model, closed: [] }
  return { model: check.model ?? next, closed }
}
