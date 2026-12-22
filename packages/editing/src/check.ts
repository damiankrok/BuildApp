/**
 * Whether an edited house is one: the model's own rules, and no opening above its wall's top (a gable's slope). What is
 * wrong comes back as a refusal in the owner's words. And how far a number may go before that happens.
 */
import { nominalExtent, openingHeadAt, openingLeaves, physicalSpan, resolveWallTopology, semanticIssues, type CanonicalBuildingModel, type ValidationIssue } from '@buildapp/model'
import { planeSurface, roofGeometry, wallTopFunction, type WallTop } from '@buildapp/geometry'
import type { EditResult, Refusal } from './editor.js'
import { alongOf, dotOf, lineOfWall, outOf } from './plan.js'

const CODES: ReadonlyArray<[RegExp, string]> = [
  [/^OPENINGS_OVERLAP$/, 'OVERLAPS'],
  [/^(OPENING_|STAIR_|SLAB_HOLE|ROOM_HOLE|MALFORMED_POLYGON)/, 'NO_ROOM'],
  [/^(WALLS_OVERLAP|T_JUNCTION|BUTT_|JUNCTION_|RING_|ENDPOINT_)/, 'WALLS_WOULD_CROSS'],
  [/^(WALL_CONSUMED|DEGENERATE_|INVALID_RECT|FILL_TOO_LARGE|DOOR_ASSEMBLY_INVALID)/, 'TOO_SMALL'],
  [/^(ROOF_|INVALID_ROOF)/, 'ROOF_WOULD_BREAK'],
  [/^SURFACE_REGION_OUTSIDE_HOST$/, 'OUTSIDE_HOST'],
]

export function refusalOf(issue: Pick<ValidationIssue, 'code' | 'objectId'>): Refusal {
  const code = CODES.find(([p]) => p.test(issue.code))?.[1] ?? 'INVALID_MODEL'
  return { code, ...(issue.objectId ? { target: issue.objectId } : {}) }
}

/** The top of every wall that has openings, as the compiler sees it. */
export function wallTops(model: CanonicalBuildingModel, wallIds?: ReadonlySet<string>): Map<string, WallTop & { a0: number; a1: number }> {
  const levels = new Map(model.levels.map((l) => [l.id, l]))
  const planes = new Map(model.roofPlanes.map((p) => [p.id, p]))
  const roofs = new Map(model.roofs.flatMap((roof) => (levels.has(roof.levelId) ? [[roof.id, { roof, geometry: roofGeometry(roof, levels.get(roof.levelId)!) }] as const] : [])))
  const extents = resolveWallTopology(model).extents
  const out = new Map<string, WallTop & { a0: number; a1: number }>()
  for (const w of model.walls) {
    const level = levels.get(w.levelId)
    if (!level || (wallIds && !wallIds.has(w.id))) continue
    const span = physicalSpan(extents.get(w.id) ?? nominalExtent(w))
    out.set(w.id, { ...wallTopFunction(w, level, roofs, span, (ids) => planeSurface(ids.flatMap((id) => planes.get(id) ?? []), () => [])), ...span })
  }
  return out
}

/** The lowest the wall's top is between [a] and [b] along it. */
export function lowestTop(top: WallTop, thickness: number, a: number, b: number): number {
  let low = Infinity
  for (const u of [a, b, ...top.breaks.filter((x) => x > a && x < b)]) for (const c of [0, thickness]) low = Math.min(low, top.top(u, c))
  return low
}

function openingAboveTop(model: CanonicalBuildingModel): string | null {
  const walls = new Map(model.walls.map((w) => [w.id, w]))
  const with_ = new Set(model.openings.flatMap((o) => openingLeaves(o).map((l) => l.wallId)))
  const tops = wallTops(model, with_)
  for (const o of model.openings) {
    for (const leaf of openingLeaves(o)) {
      const w = walls.get(leaf.wallId)
      const top = tops.get(leaf.wallId)
      if (!w || !top || !w.topProfile || w.topProfile.kind === 'FLAT') continue
      const at = { ...o, offset: leaf.offset }
      for (const u of [leaf.offset, leaf.offset + o.width, ...top.breaks.filter((x) => x > leaf.offset && x < leaf.offset + o.width)]) {
        for (const c of [0, w.thickness]) if (openingHeadAt(at, u) > top.top(u, c) - 1e-4) return o.id
      }
    }
  }
  return null
}

/** Walls that end in the middle of another wall's opening: a partition run into a door or a window. */
function runIntoOpenings(model: CanonicalBuildingModel): Map<string, string> {
  const out = new Map<string, string>()
  for (const o of model.openings) {
    for (const leaf of openingLeaves(o)) {
      const h = model.walls.find((w) => w.id === leaf.wallId)
      if (!h) continue
      const l = lineOfWall(h)
      for (const w of model.walls) {
        if (w.id === h.id || w.levelId !== h.levelId) continue
        const k = lineOfWall(w)
        if (Math.abs(dotOf(l.u, k.u)) > 1e-6) continue
        for (const p of [w.start, w.end]) {
          const s = outOf(l, p)
          if (s > 0.05 || s < -h.thickness - 0.05) continue
          const t = alongOf(l, p)
          const q = t - w.thickness * dotOf(k.n, l.u)
          if (Math.max(t, q) > leaf.offset + 0.02 && Math.min(t, q) < leaf.offset + o.width - 0.02) out.set(`${w.id}|${o.id}`, o.id)
        }
      }
    }
  }
  return out
}

type Known = { errors: Set<string>; above: string | null; runInto: Map<string, string> }
const knownOf = new WeakMap<CanonicalBuildingModel, Known>()

function knownErrors(model: CanonicalBuildingModel): Known {
  let k = knownOf.get(model)
  if (!k) knownOf.set(model, (k = { errors: new Set(semanticIssues(model).filter((i) => i.severity === 'ERROR').map((i) => `${i.code}|${i.objectId ?? ''}`)), above: openingAboveTop(model), runInto: runIntoOpenings(model) }))
  return k
}

/** The result, or a refusal when the house would have an error it did not have. */
export function checked(before: CanonicalBuildingModel, result: EditResult): EditResult {
  if (!result.ok || result.model === before) return result
  const known = knownErrors(before)
  for (const i of semanticIssues(result.model)) if (i.severity === 'ERROR' && !known.errors.has(`${i.code}|${i.objectId ?? ''}`)) return { ok: false, refusal: refusalOf(i) }
  const above = openingAboveTop(result.model)
  if (above && above !== known.above) return { ok: false, refusal: { code: 'NO_ROOM', target: above } }
  for (const [pair, id] of runIntoOpenings(result.model)) if (!known.runInto.has(pair)) return { ok: false, refusal: { code: 'NO_ROOM', target: id } }
  return result
}

/**
 * How far from [from] towards [to] a number may go, in steps: [holds] says whether the house stands with it. The last
 * value that does; [from] itself when none does.
 */
export function reach(holds: (value: number) => boolean, from: number, to: number, step: number): number {
  const at = (k: number): number => Math.round((from + Math.sign(to - from) * k * step) * 1000) / 1000
  const whole = Math.floor(Math.abs(to - from) / step + 1e-6)
  if (whole < 1) return from
  if (holds(at(whole))) return at(whole)
  let low = 0
  let high = whole
  // most often the way is blocked near the start or near the end: look there first
  while (high - low > 1) {
    const mid = (low + high) >> 1
    if (holds(at(mid))) low = mid
    else high = mid
  }
  return at(low)
}
