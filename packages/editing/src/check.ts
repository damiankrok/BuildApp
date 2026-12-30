/**
 * Whether an edited house is one: the model's own rules, and no opening above its wall's top (a gable's slope). What is
 * wrong comes back as a refusal in the owner's words. And how far a number may go before that happens.
 */
import { nominalExtent, openingHeadAt, openingRing, openingLeaves, physicalSpan, resolveWallTopology, semanticIssues, type CanonicalBuildingModel, type ValidationIssue } from '@buildapp/model'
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

/** The walls and openings an edit left as they were: what was so between them is so still. */
function untouched(before: CanonicalBuildingModel | undefined, after: CanonicalBuildingModel): (id: string) => boolean {
  if (!before) return () => false
  const same = new Set<object>([...before.walls, ...before.openings])
  const ids = new Set([...after.walls, ...after.openings].filter((o) => same.has(o)).map((o) => o.id))
  return (id) => ids.has(id)
}

const sameRoof = (a: CanonicalBuildingModel, b: CanonicalBuildingModel): boolean => a.roofs === b.roofs && a.roofPlanes === b.roofPlanes && a.levels === b.levels && a.wallJunctions === b.wallJunctions

function openingAboveTop(model: CanonicalBuildingModel, before?: CanonicalBuildingModel): string | null {
  const walls = new Map(model.walls.map((w) => [w.id, w]))
  const still = before && sameRoof(before, model) ? untouched(before, model) : () => false
  const asked = model.openings.filter((o) => openingLeaves(o).some((l) => !(still(o.id) && still(l.wallId)) && !['FLAT', undefined].includes(walls.get(l.wallId)?.topProfile?.kind)))
  if (asked.length === 0) return null
  const tops = wallTops(model, new Set(asked.flatMap((o) => openingLeaves(o).map((l) => l.wallId))))
  for (const o of asked) {
    for (const leaf of openingLeaves(o)) {
      const w = walls.get(leaf.wallId)
      const top = tops.get(leaf.wallId)
      if (!w || !top || !w.topProfile || w.topProfile.kind === 'FLAT') continue
      const at = { ...o, offset: leaf.offset }
      for (const u of [leaf.offset, leaf.offset + o.width, ...(o.outline ? openingRing(at).map((p) => p.a) : []), ...top.breaks.filter((x) => x > leaf.offset && x < leaf.offset + o.width)]) {
        for (const c of [0, w.thickness]) if (openingHeadAt(at, u) > top.top(u, c) - 1e-4) return o.id
      }
    }
  }
  return null
}

/** Walls that end in the middle of another wall's opening: a partition run into a door or a window. Each under two names: by the wall, and by the place, for a wall that has been cut in two since. */
function runIntoOpenings(model: CanonicalBuildingModel, before?: CanonicalBuildingModel): Array<{ opening: string; names: [string, string] }> {
  const out: Array<{ opening: string; names: [string, string] }> = []
  const still = untouched(before, model)
  // a dormer stands on the roof, over what is under it
  const dormers = dormersOf(model)
  const corners = new Set(model.wallJunctions.flatMap((j) => (j.kind === 'CORNER' ? [`${j.a.wallId}:${j.a.end}`, `${j.b.wallId}:${j.b.end}`] : [])))
  const lines = new Map(model.walls.map((w) => [w.id, lineOfWall(w)]))
  for (const o of model.openings) {
    for (const leaf of openingLeaves(o)) {
      const h = model.walls.find((w) => w.id === leaf.wallId)
      if (!h || dormers.has(h.id)) continue
      const l = lines.get(h.id)!
      const asWas = still(o.id) && still(h.id)
      for (const w of model.walls) {
        if (w.id === h.id || w.levelId !== h.levelId || dormers.has(w.id) || (asWas && still(w.id))) continue
        // under a window of the attic a partition goes by; asked of the house before, every wall in the plan counts
        if (before && (w.baseOffset > h.baseOffset + o.sill + o.height - 0.02 || w.baseOffset + w.height < h.baseOffset + o.sill + 0.02)) continue
        const k = lines.get(w.id)!
        if (Math.abs(dotOf(l.u, k.u)) > 1e-6) continue
        for (const [end, p] of [['START', w.start], ['END', w.end]] as const) {
          // at a corner the walls' own joint says what is free
          if (corners.has(`${w.id}:${end}`)) continue
          const s = outOf(l, p)
          if (s > 0.05 || s < -h.thickness - 0.05) continue
          const t = alongOf(l, p)
          const q = t - w.thickness * dotOf(k.n, l.u)
          if (Math.max(t, q) > leaf.offset + 0.02 && Math.min(t, q) < leaf.offset + o.width - 0.02) out.push({ opening: o.id, names: [`${o.id}|${w.id}`, `${o.id}|${Math.round(p.x * 20)}|${Math.round(p.z * 20)}`] })
        }
      }
    }
  }
  return out
}

const issuesKnown = new WeakMap<CanonicalBuildingModel, ValidationIssue[]>()
/** The model's own rules, asked once of each model: an editor asks before it answers, and the engine asks again. */
export function issuesOf(model: CanonicalBuildingModel): ValidationIssue[] {
  let k = issuesKnown.get(model)
  if (!k) issuesKnown.set(model, (k = semanticIssues(model)))
  return k
}

type Known = { errors: Set<string>; above: string | null; runInto: Set<string> }
const knownOf = new WeakMap<CanonicalBuildingModel, Known>()

function knownErrors(model: CanonicalBuildingModel): Known {
  let k = knownOf.get(model)
  if (!k) knownOf.set(model, (k = { errors: new Set(issuesOf(model).filter((i) => i.severity === 'ERROR').map((i) => `${i.code}|${i.objectId ?? ''}`)), above: openingAboveTop(model), runInto: new Set(runIntoOpenings(model).flatMap((r) => r.names)) }))
  return k
}

/** What the roof answers for: it moves its openings, dormers and edges when it follows. */
function ofRoof(model: CanonicalBuildingModel, i: ValidationIssue): boolean {
  if (/^(ROOF_|INVALID_ROOF)/.test(i.code)) return true
  // a dormer's front still stands where it stood
  return i.code === 'WALLS_OVERLAP' && [...dormersOf(model)].some((id) => i.message.includes(id))
}

const dormersOf = (model: CanonicalBuildingModel): Set<string> => new Set(model.assemblies.flatMap((a) => (a.kind === 'DORMER' ? a.wallIds : [])))

/**
 * A strip of paint is no reason for a wall to stand still (1435): where a wall came out shorter or lower than what is
 * painted on it, the paint ends with the wall, and goes with the last of it.
 */
function paintTrimmed(before: CanonicalBuildingModel, model: CanonicalBuildingModel): CanonicalBuildingModel {
  if (model.surfaceRegions.length === 0 || (model.walls === before.walls && model.surfaceRegions === before.surfaceRegions)) return model
  let any = false
  const surfaceRegions = model.surfaceRegions.flatMap((r) => {
    const host = r.spread ? undefined : model.walls.find((w) => w.id === r.hostId)
    if (!host) return [r]
    const L = r.face === 'START' || r.face === 'END' ? host.thickness : Math.hypot(host.end.x - host.start.x, host.end.z - host.start.z)
    const { a0, a1, b0, b1 } = r.rect
    if (a0 >= -1e-3 && a1 <= L + 1e-3 && b0 >= -1e-3 && b1 <= host.height + 1e-3) return [r]
    any = true
    const cut = (r.outline ?? [{ a: a0, b: b0 }, { a: a1, b: b0 }, { a: a1, b: b1 }, { a: a0, b: b1 }]).slice()
    const kept = clipped(clipped(clipped(clipped(cut, 'a', 0, 1), 'a', L, -1), 'b', 0, 1), 'b', host.height, -1)
    if (kept.length < 3) return []
    const [as, bs] = [kept.map((p) => p.a), kept.map((p) => p.b)]
    const rect = { ...r.rect, a0: Math.min(...as), a1: Math.max(...as), b0: Math.min(...bs), b1: Math.max(...bs) }
    if (rect.a1 - rect.a0 < 0.02 || rect.b1 - rect.b0 < 0.02) return []
    return [r.outline ? { ...r, rect, outline: kept } : { ...r, rect }]
  })
  return any ? { ...model, surfaceRegions } : model
}

type OnFace = { a: number; b: number }
/** What of a convex outline lies on one side of a line across the face. */
function clipped(poly: OnFace[], k: 'a' | 'b', at: number, side: 1 | -1): OnFace[] {
  const o = k === 'a' ? 'b' : 'a'
  const out: OnFace[] = []
  poly.forEach((p, i) => {
    const q = poly[(i + 1) % poly.length]
    const [dp, dq] = [(p[k] - at) * side, (q[k] - at) * side]
    if (dp >= 0) out.push(p)
    if ((dp > 0 && dq < 0) || (dp < 0 && dq > 0)) out.push({ [k]: at, [o]: p[o] + ((at - p[k]) / (q[k] - p[k])) * (q[o] - p[o]) } as OnFace)
  })
  return out
}

/** The result, or a refusal when the house would have an error it did not have. `roofless`: before the roof has followed. */
export function checked(before: CanonicalBuildingModel, result: EditResult, roofless = false): EditResult {
  if (!result.ok || result.model === before) return result
  const trimmed = paintTrimmed(before, result.model)
  if (trimmed !== result.model) result = { ...result, model: trimmed }
  const known = knownErrors(before)
  for (const i of issuesOf(result.model)) if (i.severity === 'ERROR' && !(roofless && ofRoof(before, i)) && !known.errors.has(`${i.code}|${i.objectId ?? ''}`)) return { ok: false, refusal: refusalOf(i) }
  const above = roofless ? null : openingAboveTop(result.model, before)
  if (above && above !== known.above) return { ok: false, refusal: { code: 'NO_ROOM', target: above } }
  if (!roofless) for (const r of runIntoOpenings(result.model, before)) if (!r.names.some((n) => known.runInto.has(n))) return { ok: false, refusal: { code: 'NO_ROOM', target: r.opening } }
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

/** Where a wall's way is looked at, in steps, before its end is looked for: what it cannot pass is not jumped over. */
const LOOKS = [5, 15, 40, 80]

/** In how many steps towards [to] the first place comes that does not hold, less one. */
export function stepsTo(holds: (v: number) => boolean, to: number, step: number): number {
  const mm = (v: number): number => Math.round(v * 1e6) / 1e6
  const way = Math.sign(to)
  const end = Math.round(Math.abs(to) / step)
  let good = 0
  let bad = end + 1
  for (const k of end === 0 ? [] : [...LOOKS.filter((x) => x < end), end]) {
    if (!holds(mm(way * k * step))) {
      bad = k
      break
    }
    good = k
  }
  while (bad - good > 1) {
    const mid = (good + bad) >> 1
    if (holds(mm(way * mid * step))) good = mid
    else bad = mid
  }
  return good
}
