/**
 * Stage B3 — a dormer's front wall and the attic's partitions.
 *
 * A dormer's front stands behind the facade wall under it (the model keeps two walls out of one place), on the attic
 * storey, inside the room it lights. A partition of that storey drawn up to the facade (or along it, a hand's breadth
 * inside) then shares plan area with the front over the storey's height, and the model refuses the whole dormer
 * (WALLS_OVERLAP) — on the B2/B3 holdout houses every wall dormer over an attic with partitions. Under a dormer the room
 * ends at the dormer's front: a partition that runs into it stops at its inner face, and one that runs along it stops
 * at the dormer's cheek. A partition the front would cut in two (the front lies inside its run) is not shortened: the
 * dormer is refused by name, as before. Openings keep their place on the wall; a partition whose opening would fall
 * off its shortened run is not shortened either. Declared junctions of a moved end are dropped (it no longer meets
 * what it met). Nothing here knows a project: numbers in, a model or a reason out.
 */
import type { CanonicalBuildingModel, Wall } from '@buildapp/model'

export const DORMER_CLEARANCE_VERSION = '1.0.0' as const
/** The gap left between a shortened partition and the dormer's front or cheek (m). */
export const PARTITION_CLEARANCE_M = 0.02
/** A partition shortened to less than this is not a partition any more: the dormer is refused instead (m). */
export const MIN_PARTITION_M = 0.4

type V = { x: number; z: number }
const dot = (a: V, b: V): number => a.x * b.x + a.z * b.z
const r6 = (v: number): number => Math.round(v * 1e6) / 1e6

export type FrontWall = { start: V; end: V; thickness: number }

/**
 * Shortens the INTERIOR walls on `levelId` that share plan area with the dormer's front wall (its outer face from
 * `start` to `end`, its body `thickness` up the slope, `downslope` the host's unit downslope).
 */
export function clearPartitionsForFront(m: CanonicalBuildingModel, levelId: string, front: FrontWall, downslope: V): { model: CanonicalBuildingModel; notes: string[] } | { why: string } {
  const d = downslope
  const u = { x: -d.z, z: d.x }
  const sOut = dot(front.start, d)
  const sIn = sOut - front.thickness
  const [f0, f1] = [Math.min(dot(front.start, u), dot(front.end, u)), Math.max(dot(front.start, u), dot(front.end, u))]
  const notes: string[] = []
  const moved = new Map<string, { wall: Wall; startShift: number; movedEnds: Array<'START' | 'END'> }>()
  const removed = new Set<string>()
  for (const w of m.walls) {
    if (w.kind !== 'INTERIOR' || w.levelId !== levelId) continue
    const len = Math.hypot(w.end.x - w.start.x, w.end.z - w.start.z)
    if (!(len > 1e-6)) continue
    const dir = { x: (w.end.x - w.start.x) / len, z: (w.end.z - w.start.z) / len }
    const t = w.thickness
    const ss = [dot(w.start, d), dot(w.end, d)]
    const uu = [dot(w.start, u), dot(w.end, u)]
    // the wall's band: its line and its thickness to either side (which side a partition's body runs is not assumed)
    const sLo = Math.min(...ss) - t
    const sHi = Math.max(...ss) + t
    const uLo = Math.min(...uu) - t
    const uHi = Math.max(...uu) + t
    if (!(Math.min(sHi, sOut) - Math.max(sLo, sIn) > 1e-6 && Math.min(uHi, f1) - Math.max(uLo, f0) > 1e-6)) continue
    const along = Math.abs(dot(dir, d))
    let ns = { ...w.start }
    let ne = { ...w.end }
    const ends: Array<'START' | 'END'> = []
    if (along > 0.9) {
      // runs into the front: the end towards the facade stops at the front's inner face (less the wall's own thickness)
      const stop = sIn - t - PARTITION_CLEARANCE_M
      const outer = ss[0] > ss[1] ? 'START' : 'END'
      const p = outer === 'START' ? w.start : w.end
      const k = (dot(p, d) - stop) / (outer === 'START' ? -dot(dir, d) : dot(dir, d))
      if (!(k > 0)) continue
      if (outer === 'START') ns = { x: r6(w.start.x + dir.x * k), z: r6(w.start.z + dir.z * k) }
      else ne = { x: r6(w.end.x - dir.x * k), z: r6(w.end.z - dir.z * k) }
      ends.push(outer)
    } else if (along < 0.2) {
      // runs along it: the end inside the front's run stops at the cheek; a front inside the partition's run would cut it
      const inside = (q: number): boolean => q > f0 - t && q < f1 + t
      const sIn0 = inside(uu[0])
      const sIn1 = inside(uu[1])
      if (!sIn0 && !sIn1) return { why: `the partition ${w.id} runs along the dormer's front across its whole width: the front would cut it in two` }
      if (sIn0 && sIn1) return { why: `the partition ${w.id} lies wholly within the dormer's front` }
      const end: 'START' | 'END' = sIn0 ? 'START' : 'END'
      const other = end === 'START' ? uu[1] : uu[0]
      const target = other < f0 ? f0 - t - PARTITION_CLEARANCE_M : f1 + t + PARTITION_CLEARANCE_M
      const here = end === 'START' ? uu[0] : uu[1]
      const shift = Math.abs(here - target)
      if (end === 'START') ns = { x: r6(w.start.x + dir.x * shift), z: r6(w.start.z + dir.z * shift) }
      else ne = { x: r6(w.end.x - dir.x * shift), z: r6(w.end.z - dir.z * shift) }
      ends.push(end)
    } else return { why: `the partition ${w.id} meets the dormer's front at a slant` }
    const nl = Math.hypot(ne.x - ns.x, ne.z - ns.z)
    if (nl < MIN_PARTITION_M) {
      // a stub standing (almost) wholly under the front: no room of its own is left to it there
      if (len - nl > nl && !m.openings.some((o) => o.wallId === w.id)) { removed.add(w.id); notes.push(`the partition ${w.id} (${len.toFixed(2)} m) stood under the dormer's front: removed`); continue }
      return { why: `the partition ${w.id} would keep only ${nl.toFixed(2)} m clear of the dormer's front` }
    }
    const startShift = Math.hypot(ns.x - w.start.x, ns.z - w.start.z)
    for (const o of m.openings.filter((q) => q.wallId === w.id)) {
      if (o.offset - startShift < 0.05 || o.offset - startShift + o.width > nl - 0.05) return { why: `the partition ${w.id} holds ${o.id}, which its run clear of the dormer's front would not` }
    }
    moved.set(w.id, { wall: { ...w, start: ns, end: ne }, startShift, movedEnds: ends })
    notes.push(`the partition ${w.id} stops ${(len - nl).toFixed(2)} m short, at the dormer's ${along > 0.9 ? 'front' : 'cheek'}`)
  }
  if (moved.size === 0 && removed.size === 0) return { model: m, notes }
  const junctionHits = (j: CanonicalBuildingModel['wallJunctions'][number]): boolean => {
    const refs = j.kind === 'CORNER' ? [j.a, j.b] : [j.wall]
    return refs.some((r) => removed.has(r.wallId) || (moved.get(r.wallId)?.movedEnds.includes(r.end) ?? false)) || (j.kind !== 'CORNER' && removed.has(j.againstWallId))
  }
  const model: CanonicalBuildingModel = {
    ...m,
    walls: m.walls.filter((w) => !removed.has(w.id)).map((w) => moved.get(w.id)?.wall ?? w),
    openings: m.openings.map((o) => { const mv = moved.get(o.wallId); return mv && mv.startShift > 0 ? { ...o, offset: r6(o.offset - mv.startShift) } : o }),
    wallJunctions: m.wallJunctions.filter((j) => !junctionHits(j)),
  }
  const dropped = m.wallJunctions.length - model.wallJunctions.length
  if (dropped > 0) notes.push(`${dropped} junction${dropped === 1 ? '' : 's'} of a shortened end dropped`)
  return { model, notes }
}
