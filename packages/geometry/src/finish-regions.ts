/**
 * v3.55.2 stage C: a finish fills its wall to the wall's own edges — "like the fill bucket" (OWNER) — instead of
 * stopping a staircase short of them. A general rule over the model's OUTER finish regions, for every house.
 *
 * A region traced on a 2 cm grid ends, at the wall's raked top and at its ends, in steps a cell or two inside the
 * edge: the bare wall shows through between the steps as a jagged light fringe. The wall's real edges are known
 * (its ends, its base, its top under the roof), and the compiler clips every region to them. So each vertex of a
 * region lying within `SNAP_M` of an edge is put onto that edge — onto the nominal top for the raked top, which the
 * compiler then cuts back to the rake exactly. Boundaries between two finishes inside the wall are not touched (two
 * regions keep sharing their cells' edges; moving one would open a gap or an overlap).
 */
import { floorCorners, outlineProblem, validateModel, type CanonicalBuildingModel, type RoofPlane, type SurfaceRegion } from '@buildapp/model'
import { roofGeometry, type RoofGeometry } from './roof-compiler.js'
import { wallTopFunction } from './compile.js'
import { planeSurface } from './architecture-compiler.js'

export const FINISH_SNAP_M = 0.1
/**
 * How far below a frame band's lower edge an elevation's finish boundary may stop and still be the band's edge: the
 * band is drawn with its covering and its shadow on the elevation, a reading a cell or two of trace short of it.
 */
export const FINISH_UNDER_BAND_M = 0.3
/** v3.55.3: the widest strip of bare wall left between a finish band and an opening that stands in it. */
export const FINISH_OPENING_GAP_M = 0.25

/**
 * v3.55.9 (OWNER: "biała linia na kancie przy dachu"): an OUTER region no taller than this that runs along its wall's top
 * edge is the parapet's coping or flashing the elevation draws as a light line, not a finish of the wall: it is dropped,
 * and the wall keeps its own finish up to the top.
 */
export const FINISH_COPING_MAX_M = 0.15

/**
 * v3.58.0 (OWNER: "czarna elewacja w ogóle nie jest w linii, jak powinna być zgrana z balkonem w jednym miejscu,
 * a w drugim do okna"): how far a finish boundary may stand from the line of an element it visibly belongs to — the
 * free end of a balcony standing against the face, the underside of that balcony — and still be that line. A trace
 * reads the element's shadow and its perspective a cell or a few off; the element's own edge is known exactly.
 */
export const FINISH_ALIGN_M = 0.16
/** v3.58.0: the same for the level head of an opening the finish runs beside or over (a shorter reach: heads differ by a course). */
export const FINISH_ALIGN_HEAD_M = 0.08

/**
 * v3.58.0 — a RELATION stated about a finish (OWNER: "takie zależności są potrzebne, bo API powinno to też zaznaczać
 * dla analizatora i analizator powinien to potrafić rozczytać … nawet jak coś źle API podaje, to będzie wiedział
 * z informacji o liniach"): an ALIGN constraint with this `property` between a finish region and an opening or a
 * balcony says that an edge of the finish follows that element's line. It is not a number: where the edge goes is the
 * element's own geometry. A stated relation reaches further than a guessed one (`FINISH_ALIGN_STATED_M`).
 */
export const FINISH_EDGE_PROPERTY = 'finish-edge'
/** v3.58.0: how far an edge may stand from the line of an element it is STATED to follow and still be put on it. */
export const FINISH_ALIGN_STATED_M = 0.6

export type FinishTidy = { regionId: string; before: number; after: number }

const r6 = (v: number): number => Math.round(v * 1e6) / 1e6

/**
 * v3.55.6: run to a fixed point (at most four passes; v3.55.9: the first may only drop coping lines): snapping and straightening each settle what the other leaves, so
 * a second application of the delivered rules changes nothing.
 */
export function tidyFinishRegions(model: CanonicalBuildingModel): { model: CanonicalBuildingModel; tidied: FinishTidy[] } {
  let current = tidyOnce(model)
  for (let i = 0; i < 3; i++) {
    const next = tidyOnce(current.model)
    if (next.tidied.length === 0) break
    const before = new Map(current.tidied.map((t) => [t.regionId, t]))
    for (const t of next.tidied) before.set(t.regionId, { regionId: t.regionId, before: before.get(t.regionId)?.before ?? t.before, after: t.after })
    current = { model: next.model, tidied: [...before.values()] }
  }
  return current
}

function tidyOnce(model: CanonicalBuildingModel): { model: CanonicalBuildingModel; tidied: FinishTidy[] } {
  const levels = new Map(model.levels.map((l) => [l.id, l]))
  const roofs = new Map<string, { roof: (typeof model.roofs)[number]; geometry: RoofGeometry }>()
  for (const roof of model.roofs) {
    const level = levels.get(roof.levelId)
    if (level) roofs.set(roof.id, { roof, geometry: roofGeometry(roof, level) })
  }
  const planeById = new Map(model.roofPlanes.map((p) => [p.id, p]))
  const planes = (ids: readonly string[]) => planeSurface(ids.map((id) => planeById.get(id)).filter((p): p is RoofPlane => p !== undefined), () => [])
  const walls = new Map(model.walls.map((w) => [w.id, w]))
  const tidied: FinishTidy[] = []
  // v3.58.0: per wall, the elements a finish on it is stated to follow
  const NONE: ReadonlySet<string> = new Set()
  const hostOf = new Map(model.surfaceRegions.map((r) => [r.id, r.hostId]))
  const statedOn = new Map<string, Set<string>>()
  for (const c of model.constraints) {
    if (c.kind !== 'ALIGN' || c.property !== FINISH_EDGE_PROPERTY) continue
    const hosts = c.targetIds.map((id) => hostOf.get(id)).filter((h): h is string => h !== undefined)
    for (const h of hosts) for (const id of c.targetIds) if (!hostOf.has(id)) statedOn.set(h, (statedOn.get(h) ?? new Set()).add(id))
  }
  function snapOutline(r: SurfaceRegion, w: CanonicalBuildingModel['walls'][number], level: CanonicalBuildingModel['levels'][number]): Array<{ a: number; b: number }> {
    const L = Math.hypot(w.end.x - w.start.x, w.end.z - w.start.z)
    const H = w.height
    const top = wallTopFunction(w, level, roofs, { a0: 0, a1: L }, planes).top
    const hiddenFrom = bandAbove(model, w, level.elevation)
    const reachesTop = (p: { a: number; b: number }): boolean => {
      const a = Math.min(Math.max(p.a, 0), L)
      if (top(a, 0) - p.b < FINISH_SNAP_M) return true
      // under a gable frame's band, the strip from its lower edge up is hidden from the front: the finish that
      // reaches that edge runs on up behind it, as the elevation shows it continuing
      const band = hiddenFrom(a)
      return typeof band === 'number' && p.b >= band - FINISH_UNDER_BAND_M
    }
    // v3.55.3: an opening standing at the region's edge, a strip short of it, stands in the band (the elevation draws
    // the door inside the dark panel): the edge goes to the opening's far jamb; the compiler cuts the opening out
    const b0r = Math.min(...(r.outline ?? []).map((q) => q.b))
    const b1r = Math.max(...(r.outline ?? []).map((q) => q.b))
    // v3.55.6 (OWNER: "kolory elewacji źle dopasowane przy tych oknach"): an opening the region already covers is not
    // a reason to move its edge — that rule is for an opening standing just outside the band, beside its edge; moving
    // an edge to the far jamb of an opening inside the region cut the region back across the opening
    const ring = r.outline ?? []
    const covers = (a: number, b: number): boolean => {
      let inside = false
      for (let i = 0, j = ring.length - 1; i < ring.length; j = i++) {
        const p = ring[i]
        const q = ring[j]
        if (p.b > b !== q.b > b && a < ((q.a - p.a) * (b - p.b)) / (q.b - p.b) + p.a) inside = !inside
      }
      return inside
    }
    const inBand = model.openings.filter((o) => o.wallId === w.id).filter((o) => {
      const lo = Math.max(o.sill, b0r)
      const hi = Math.min(o.sill + o.height, b1r)
      return hi - lo >= 0.7 * o.height && !covers(o.offset + o.width / 2, (lo + hi) / 2)
    })
    const toJamb = (a: number): number => {
      for (const o of inBand) {
        const o0 = o.offset
        const o1 = o.offset + o.width
        // already on a jamb (a second pass): stays
        if (a >= o0 - 1e-6 && a <= o1 + 1e-6) continue
        // the jamb it goes to may itself stand a strip short of a frame's leg: then on to the leg
        if (a > o1 && a - o1 <= FINISH_OPENING_GAP_M) return toLeg(r6(o0))
        if (a < o0 && o0 - a <= FINISH_OPENING_GAP_M) return toLeg(r6(o1))
      }
      return toLeg(a)
    }
    // v3.55.4 (OWNER: a white sliver between the frame's leg and the timber): an edge a strip beside a gable frame's
    // leg goes to the leg's edge, behind which the wall is hidden whole
    const isLeg = (a: number): boolean => hiddenFrom(Math.min(Math.max(a, 0), L)) === 'LEG'
    const toLeg = (a: number): number => {
      if (isLeg(a)) return a
      for (const d of [-FINISH_SNAP_M, FINISH_SNAP_M]) {
        if (!isLeg(a + d)) continue
        let inLeg = a + d
        let out = a
        for (let i = 0; i < 30; i++) {
          const mid = (inLeg + out) / 2
          if (isLeg(mid)) inLeg = mid
          else out = mid
        }
        return r6(inLeg)
      }
      return a
    }
    // v3.58.0: the lines of what stands on this face. A balcony's slab against it hides the wall between its underside
    // and its top over its own length, and ends in a line the finish under it follows; an opening's level head is
    // the line a band beside or over it stops at.
    const slabs = slabsAgainst(model, w, level.elevation, levels)
    const a0r = Math.min(...ring.map((q) => q.a))
    const a1r = Math.max(...ring.map((q) => q.a))
    // v3.58.0: an element a finish of THIS FACE is stated to follow (`FINISH_EDGE_PROPERTY`) is followed from further
    // away — by every region of the face, so two finishes that share an edge keep sharing it
    const stated = statedOn.get(w.id) ?? NONE
    const reach = (id: string, guessed: number): number => (stated.has(id) ? FINISH_ALIGN_STATED_M : guessed)
    const near = model.openings.filter((o) => o.wallId === w.id && (stated.has(o.id) || (o.offset < a1r + FINISH_OPENING_GAP_M && o.offset + o.width > a0r - FINISH_OPENING_GAP_M)))
    const heads = near.filter((o) => !o.head || o.head.kind === 'LEVEL').map((o) => ({ at: r6(o.sill + o.height), reach: reach(o.id, FINISH_ALIGN_HEAD_M) }))
    const lines = [
      ...slabs.flatMap((sl) => [sl.a0, sl.a1].map((e) => ({ at: e, reach: reach(sl.id, FINISH_ALIGN_M) }))),
      // a stated opening's jambs are lines too (a guessed one's are `toJamb`'s, which knows which side the band is on)
      ...near.filter((o) => stated.has(o.id)).flatMap((o) => [o.offset, o.offset + o.width].map((e) => ({ at: e, reach: FINISH_ALIGN_STATED_M }))),
    ].filter((l) => l.at >= FINISH_SNAP_M && l.at <= L - FINISH_SNAP_M)
    const nearest = (v: number, among: ReadonlyArray<{ at: number; reach: number }>): number | undefined => {
      let best: number | undefined
      for (const l of among) if (Math.abs(v - l.at) <= l.reach && (best === undefined || Math.abs(v - l.at) < Math.abs(v - best))) best = l.at
      return best
    }
    const toEnd = (a: number): number => r6(nearest(a, lines) ?? a)
    const behindSlab = (a: number, b: number): number | undefined => {
      for (const sl of slabs) if (a >= sl.a0 - 1e-6 && a <= sl.a1 + 1e-6 && b >= sl.under - reach(sl.id, FINISH_ALIGN_M) && b <= sl.top + FINISH_SNAP_M) return r6(Math.min(H, sl.top))
      return undefined
    }
    const toHead = (b: number): number => nearest(b, heads) ?? b
    return (r.outline ?? []).map((p) => {
      const a = p.a < FINISH_SNAP_M ? 0 : p.a > L - FINISH_SNAP_M ? r6(L) : toEnd(toJamb(p.a))
      const b = p.b < FINISH_SNAP_M ? 0 : reachesTop(p) ? r6(H) : (behindSlab(a, p.b) ?? toHead(p.b))
      return { a, b }
    })
  }
  // v3.55.9: a coping line read as a finish band along the wall's top goes
  const coping = new Set<string>()
  for (const r of model.surfaceRegions) {
    const w = walls.get(r.hostId)
    if (!w || r.face !== 'OUTER' || !r.outline) continue
    const b0 = Math.min(...r.outline.map((q) => q.b))
    const b1 = Math.max(...r.outline.map((q) => q.b))
    if (b1 - b0 <= FINISH_COPING_MAX_M && w.height - b1 < FINISH_SNAP_M && b0 > FINISH_SNAP_M) coping.add(r.id)
  }
  if (coping.size > 0) {
    const pruned = { ...model, surfaceRegions: model.surfaceRegions.filter((r) => !coping.has(r.id)) }
    const check = validateModel(pruned)
    if (check.ok) return { model: check.model ?? pruned, tidied: [...coping].map((regionId) => ({ regionId, before: 1, after: 0 })) }
  }
  // first each outline onto the wall's edges, then every face's outlines straightened together, then each checked
  const snappedOf = new Map<string, Array<{ a: number; b: number }>>()
  for (const r of model.surfaceRegions) {
    const w = walls.get(r.hostId)
    if (!w || r.face !== 'OUTER' || !r.outline) continue
    const level = levels.get(w.levelId)
    if (!level) continue
    snappedOf.set(r.id, clean(snapOutline(r, w, level)))
  }
  const straight = straightenOutlines(model.surfaceRegions.map((r) => (snappedOf.has(r.id) ? { ...r, outline: snappedOf.get(r.id) } : r)).filter((r) => snappedOf.has(r.id)))
  const regions = model.surfaceRegions.map((r0): SurfaceRegion => {
    const snapped = straight.get(r0.id) ?? snappedOf.get(r0.id)
    if (!snapped || !r0.outline) return r0
    const r = r0
    const outline = clean(snapped)
    if (outline.length < 3) return r0
    const rect = { a0: Math.min(...outline.map((p) => p.a)), a1: Math.max(...outline.map((p) => p.a)), b0: Math.min(...outline.map((p) => p.b)), b1: Math.max(...outline.map((p) => p.b)) }
    if (outlineProblem(outline, rect, false)) return r0
    const before = r0.outline ?? []
    if (outline.length === before.length && outline.every((p, i) => p.a === before[i].a && p.b === before[i].b)) return r0
    tidied.push({ regionId: r.id, before: before.length, after: outline.length })
    return { ...r, rect, outline }
  })
  if (tidied.length === 0) return { model, tidied }
  const next = { ...model, surfaceRegions: regions }
  const check = validateModel(next)
  if (!check.ok) return { model, tidied: [] }
  return { model: check.model ?? next, tidied }
}

/**
 * Where a GABLE_FRAME plate stands in front of wall [w] (parallel, its back face at or just before the wall's outer
 * face), the wall-local height of the plate's band's lower edge at wall position `a`; undefined where no band is in
 * front (beside the plate, or in front of a leg, which hides the whole column).
 */
function bandAbove(model: CanonicalBuildingModel, w: CanonicalBuildingModel['walls'][number], baseElevation: number): (a: number) => number | 'LEG' | undefined {
  const L = Math.hypot(w.end.x - w.start.x, w.end.z - w.start.z)
  const ux = (w.end.x - w.start.x) / L
  const uz = (w.end.z - w.start.z) / L
  const baseY = baseElevation + w.baseOffset
  const fronts = model.wallPanels.filter((p) => {
    if (p.role !== 'GABLE_FRAME') return false
    const pl = Math.hypot(p.end.x - p.start.x, p.end.z - p.start.z)
    const px = (p.end.x - p.start.x) / pl
    const pz = (p.end.z - p.start.z) / pl
    if (Math.abs(px * ux + pz * uz) < 0.999) return false
    // the wall's outer line behind the plate's outer line by about the plate's depth (outward normal (pz, -px))
    const behind = -((w.start.x - p.start.x) * pz + (w.start.z - p.start.z) * -px)
    return behind > 0 && behind < p.thickness + 0.1
  })
  if (fronts.length === 0) return () => undefined
  const at = (profile: ReadonlyArray<{ u: number; y: number }>, u: number): number => {
    for (let i = 0; i + 1 < profile.length; i++) {
      const q0 = profile[i]
      const q1 = profile[i + 1]
      if (u >= q0.u - 1e-9 && u <= q1.u + 1e-9) return q1.u - q0.u < 1e-12 ? Math.min(q0.y, q1.y) : q0.y + ((u - q0.u) / (q1.u - q0.u)) * (q1.y - q0.y)
    }
    return profile[profile.length - 1].y
  }
  return (a) => {
    const x = w.start.x + ux * a
    const z = w.start.z + uz * a
    for (const p of fronts) {
      const pl = Math.hypot(p.end.x - p.start.x, p.end.z - p.start.z)
      const u = ((x - p.start.x) * (p.end.x - p.start.x) + (z - p.start.z) * (p.end.z - p.start.z)) / pl
      if (u < 0 || u > pl) continue
      const y = at(p.bottom, u)
      if (y <= baseY + 0.05) return 'LEG' // a leg: the column is hidden whole
      return y - baseY
    }
    return undefined
  }
}

/**
 * v3.58.0: the balcony slabs standing against wall [w]'s outer face — each as the stretch of the face it covers
 * (`a0`..`a1` along the wall) and the wall-local heights of its underside and its top. A slab stands against the
 * face when its footprint starts at the wall's outer line and runs outward from it.
 */
function slabsAgainst(
  model: CanonicalBuildingModel,
  w: CanonicalBuildingModel['walls'][number],
  baseElevation: number,
  levels: ReadonlyMap<string, CanonicalBuildingModel['levels'][number]>,
): Array<{ id: string; a0: number; a1: number; under: number; top: number }> {
  const L = Math.hypot(w.end.x - w.start.x, w.end.z - w.start.z)
  if (L < 1e-9) return []
  const ux = (w.end.x - w.start.x) / L
  const uz = (w.end.z - w.start.z) / L
  const baseY = baseElevation + w.baseOffset
  const out: Array<{ id: string; a0: number; a1: number; under: number; top: number }> = []
  for (const bal of model.balconies) {
    const level = levels.get(bal.levelId)
    if (!level) continue
    const corners = floorCorners(bal).map(({ x, z }) => ({ a: (x - w.start.x) * ux + (z - w.start.z) * uz, d: (x - w.start.x) * uz + (z - w.start.z) * -ux }))
    const dMin = Math.min(...corners.map((c) => c.d))
    const dMax = Math.max(...corners.map((c) => c.d))
    if (Math.abs(dMin) > 0.05 || dMax < 0.2) continue
    // a slab that is no rectangle stands against the wall with its corners there alone
    const at = bal.outline ? corners.filter((c) => c.d - dMin < 0.05) : corners
    const a0 = Math.max(0, Math.min(...at.map((c) => c.a)))
    const a1 = Math.min(L, Math.max(...at.map((c) => c.a)))
    if (a1 - a0 < 0.2) continue
    const top = level.elevation + bal.topOffset - baseY
    out.push({ id: bal.id, a0, a1, under: top - bal.thickness, top })
  }
  return out.sort((x, y) => (x.id < y.id ? -1 : 1))
}

/** Repeated points and collinear corners out (a run of steps pushed onto one edge is one straight edge). */
function clean(p: Array<{ a: number; b: number }>): Array<{ a: number; b: number }> {
  let out = p.filter((q, i) => {
    const n = p[(i + 1) % p.length]
    return !(q.a === n.a && q.b === n.b)
  })
  for (let pass = 0; pass < 4; pass++) {
    const n = out.length
    const kept = out.filter((q, i) => {
      const a = out[(i + n - 1) % n]
      const b = out[(i + 1) % n]
      return Math.abs((q.a - a.a) * (b.b - q.b) - (q.b - a.b) * (b.a - q.a)) > 1e-9
    })
    if (kept.length === out.length) break
    out = kept
  }
  return out
}

/** v3.55.4: how far a traced outline may move when its pixel steps are straightened (under two 2 cm cells). */
export const FINISH_STRAIGHTEN_M = 0.035
/** v3.55.4: an edge this close to vertical or level (degrees), and at least `FINISH_AXIS_MIN_M` long, is made so. */
export const FINISH_AXIS_DEG = 4
export const FINISH_AXIS_MIN_M = 0.3
/** v3.55.4: two regions' vertices this close on one face are one vertex (two cells of trace). */
export const FINISH_WELD_M = 0.04

type AB = { a: number; b: number }
const keyOf = (p: AB): string => `${p.a},${p.b}`
const lexLess = (p: AB, q: AB): boolean => p.a < q.a || (p.a === q.a && p.b < q.b)

/**
 * v3.55.4 (OWNER: "malowanie nierówne"): an outline traced from an elevation's pixels is a staircase of 2 cm cells —
 * a diagonal boundary a flight of tiny steps, a vertical one drifting a cell sideways every metre. Each outline is
 * cut at the vertices where the set of regions sharing it changes, every piece simplified (Douglas–Peucker within
 * `FINISH_STRAIGHTEN_M`), a piece two regions share simplified once, in one orientation, so both keep the same
 * boundary — no gap, no overlap. Then an edge within `FINISH_AXIS_DEG` of vertical or level is made so, its two ends
 * moved to their mean on every outline that holds them. By wall face; outlines with nothing to straighten are left.
 */
export function straightenOutlines(regions: readonly SurfaceRegion[]): Map<string, AB[]> {
  const out = new Map<string, AB[]>()
  const groups = new Map<string, SurfaceRegion[]>()
  for (const r of regions) {
    if (!r.outline || (r.face !== 'OUTER' && r.face !== 'INNER')) continue
    const k = `${r.hostId}|${r.face}`
    groups.set(k, [...(groups.get(k) ?? []), r])
  }
  for (const group0 of groups.values()) {
    group0.sort((x, y) => (x.id < y.id ? -1 : x.id > y.id ? 1 : 0))
    // two traces of one boundary land a cell apart: their vertices within `FINISH_WELD_M` become one (the least)
    const reps: AB[] = []
    for (const r of group0) for (const p of r.outline ?? []) reps.push(p)
    reps.sort((p, q) => (lexLess(p, q) ? -1 : lexLess(q, p) ? 1 : 0))
    const weld = new Map<string, AB>()
    const kept: AB[] = []
    for (const p of reps) {
      if (weld.has(keyOf(p))) continue
      const near = kept.find((q) => Math.abs(q.a - p.a) <= FINISH_WELD_M && Math.abs(q.b - p.b) <= FINISH_WELD_M)
      if (near) weld.set(keyOf(p), near)
      else {
        kept.push(p)
        weld.set(keyOf(p), p)
      }
    }
    let welded = false
    const group = group0.map((r) => {
      const ring: AB[] = []
      for (const p of r.outline ?? []) {
        const q = weld.get(keyOf(p)) ?? p
        if (q !== p) welded = true
        const last = ring[ring.length - 1]
        if (!last || last.a !== q.a || last.b !== q.b) ring.push(q)
      }
      while (ring.length > 1 && ring[0].a === ring[ring.length - 1].a && ring[0].b === ring[ring.length - 1].b) ring.pop()
      return { ...r, outline: ring }
    })
    const owners = new Map<string, string[]>()
    for (const r of group) for (const p of r.outline ?? []) owners.set(keyOf(p), [...new Set([...(owners.get(keyOf(p)) ?? []), r.id])])
    const sig = (p: AB): string => (owners.get(keyOf(p)) ?? []).join('|')
    const simplified = new Map<string, AB[]>()
    const next = new Map<string, AB[]>()
    for (const r of group) {
      const ring = r.outline ?? []
      const n = ring.length
      if (n < 3) continue
      // anchors: where the owners change, else the ring's least vertex and the one farthest from it
      let anchors = ring.map((_, i) => i).filter((i) => sig(ring[i]) !== sig(ring[(i + n - 1) % n]) || sig(ring[i]) !== sig(ring[(i + 1) % n]))
      if (anchors.length < 2) {
        let lo = 0
        for (let i = 1; i < n; i++) if (lexLess(ring[i], ring[lo])) lo = i
        let far = (lo + 1) % n
        for (let i = 0; i < n; i++) if (Math.hypot(ring[i].a - ring[lo].a, ring[i].b - ring[lo].b) > Math.hypot(ring[far].a - ring[lo].a, ring[far].b - ring[lo].b)) far = i
        anchors = [lo, far].sort((x, y) => x - y)
      }
      const result: AB[] = []
      for (let k = 0; k < anchors.length; k++) {
        const i0 = anchors[k]
        const i1 = anchors[(k + 1) % anchors.length]
        const chain: AB[] = []
        for (let i = i0; ; i = (i + 1) % n) {
          chain.push(ring[i])
          if (i === i1 && chain.length > 1) break
        }
        // one orientation for a chain whoever holds it
        const flip = lexLess(chain[chain.length - 1], chain[0])
        const canon = flip ? [...chain].reverse() : chain
        const ck = canon.map(keyOf).join(';')
        let s = simplified.get(ck)
        if (!s) {
          s = douglasPeucker(canon, FINISH_STRAIGHTEN_M)
          simplified.set(ck, s)
        }
        const piece = flip ? [...s].reverse() : s
        result.push(...piece.slice(0, -1))
      }
      if (result.length >= 3 && (result.length < n || welded)) next.set(r.id, result)
    }
    if (next.size === 0) continue
    // make near-vertical and near-level edges exact, a vertex moved once and the same on every outline
    const moved = new Map<string, AB>()
    const tan = Math.tan((FINISH_AXIS_DEG * Math.PI) / 180)
    for (const r of group) {
      const ring = next.get(r.id)
      if (!ring) continue
      for (let i = 0; i < ring.length; i++) {
        const p = ring[i]
        const q = ring[(i + 1) % ring.length]
        const da = Math.abs(q.a - p.a)
        const db = Math.abs(q.b - p.b)
        if (Math.hypot(da, db) < FINISH_AXIS_MIN_M || (da === 0 || db === 0)) continue
        if (moved.has(keyOf(p)) || moved.has(keyOf(q))) continue
        if (da <= tan * db) {
          const a = r6((p.a + q.a) / 2)
          moved.set(keyOf(p), { a, b: p.b })
          moved.set(keyOf(q), { a, b: q.b })
        } else if (db <= tan * da) {
          const b = r6((p.b + q.b) / 2)
          moved.set(keyOf(p), { a: p.a, b })
          moved.set(keyOf(q), { a: q.a, b })
        }
      }
    }
    for (const [id, ring] of next) out.set(id, ring.map((p) => moved.get(keyOf(p)) ?? p))
  }
  return out
}

/** Douglas–Peucker on an open chain, its ends kept; the farthest point first, the earlier on a tie. */
function douglasPeucker(chain: readonly AB[], tol: number): AB[] {
  if (chain.length <= 2) return [...chain]
  const keep = new Array<boolean>(chain.length).fill(false)
  keep[0] = true
  keep[chain.length - 1] = true
  const stack: Array<[number, number]> = [[0, chain.length - 1]]
  while (stack.length > 0) {
    const [i0, i1] = stack.pop() as [number, number]
    const p = chain[i0]
    const q = chain[i1]
    const L = Math.hypot(q.a - p.a, q.b - p.b)
    let best = -1
    let bestD = tol
    for (let i = i0 + 1; i < i1; i++) {
      const c = chain[i]
      const d = L < 1e-12 ? Math.hypot(c.a - p.a, c.b - p.b) : Math.abs((q.a - p.a) * (p.b - c.b) - (p.a - c.a) * (q.b - p.b)) / L
      if (d > bestD) {
        bestD = d
        best = i
      }
    }
    if (best < 0) continue
    keep[best] = true
    stack.push([i0, best], [best, i1])
  }
  return chain.filter((_, i) => keep[i])
}

/**
 * v3.58.0 (OWNER: "niektóre krawędzie mają takie linie białe zamiast ładnie zamykać kolorem, może się nie schodzą
 * płaszczyzny?"): every finish skin is SEATED — its back inside the wall it clads — so the 3 mm of air the skin stood
 * clear by no longer shows the wall's own colour at the skin's ends, round a corner and beside an opening's reveal.
 * A general rule over every region; idempotent.
 */
export function seatFinishRegions(model: CanonicalBuildingModel): { model: CanonicalBuildingModel; seated: string[] } {
  const seated = model.surfaceRegions.filter((r) => !r.seated).map((r) => r.id)
  if (seated.length === 0) return { model, seated }
  const next = { ...model, surfaceRegions: model.surfaceRegions.map((r): SurfaceRegion => (r.seated ? r : { ...r, seated: true })) }
  const check = validateModel(next)
  return check.ok ? { model: check.model ?? next, seated } : { model, seated: [] }
}

/** A strip of a finish no wider than this that runs out of it along another line is a reading's thread, not a finish. */
const THREAD_M = 0.05

/**
 * 1439 (OWNER: "ściana, powierzchnia, to powinna być powierzchnia, a nie takie coś osobne"): what lies on a face is as few
 * pieces as it can be. An outline's threads (a corner its two edges leave the same way, a hair apart) go, and a region
 * lying wholly in another of the same material on the same face goes: it says nothing. Colour only; idempotent.
 */
export function mergeFinishRegions(model: CanonicalBuildingModel): { model: CanonicalBuildingModel; merged: string[] } {
  const merged: string[] = []
  const unthreaded = (ring: AB[]): AB[] => {
    let out = ring
    for (let again = true; again && out.length > 3; ) {
      const k = out.findIndex((p, i) => {
        const [o, q] = [out[(i + out.length - 1) % out.length], out[(i + 1) % out.length]]
        const [u, v] = [{ a: o.a - p.a, b: o.b - p.b }, { a: q.a - p.a, b: q.b - p.b }]
        const [lu, lv] = [Math.hypot(u.a, u.b), Math.hypot(v.a, v.b)]
        const short = Math.min(lu, lv)
        return short > THREAD_M && u.a * v.a + u.b * v.b > 0 && (Math.abs(u.a * v.b - u.b * v.a) / (lu * lv)) * short < THREAD_M
      })
      again = k >= 0
      if (again) out = out.filter((_, i) => i !== k)
    }
    return out
  }
  const cleaned = model.surfaceRegions.map((r): SurfaceRegion => {
    if (!r.outline || r.layer) return r
    const outline = unthreaded(r.outline)
    if (outline === r.outline || outline.length < 3) return r
    merged.push(r.id)
    const [as, bs] = [outline.map((p) => p.a), outline.map((p) => p.b)]
    return { ...r, outline, rect: { a0: Math.min(...as), a1: Math.max(...as), b0: Math.min(...bs), b1: Math.max(...bs) } }
  })
  const named = new Set([...model.constraints.flatMap((c) => c.targetIds), ...model.relationships.flatMap((x) => [x.from, x.to])])
  const boxed = (r: SurfaceRegion): boolean => !r.outline || (r.outline.length === 4 && r.outline.every((p) => (Math.abs(p.a - r.rect.a0) < 0.02 || Math.abs(p.a - r.rect.a1) < 0.02) && (Math.abs(p.b - r.rect.b0) < 0.02 || Math.abs(p.b - r.rect.b1) < 0.02)))
  const spare = new Set<string>()
  for (const r of cleaned) {
    if (r.layer || named.has(r.id)) continue
    const over = cleaned.some((o) => o !== r && !o.layer && !spare.has(o.id) && o.hostId === r.hostId && o.face === r.face && o.materialId === r.materialId && boxed(o) &&
      r.rect.a0 >= o.rect.a0 - 1e-6 && r.rect.a1 <= o.rect.a1 + 1e-6 && r.rect.b0 >= o.rect.b0 - 1e-6 && r.rect.b1 <= o.rect.b1 + 1e-6)
    if (over) spare.add(r.id)
  }
  if (merged.length === 0 && spare.size === 0) return { model, merged }
  const check = validateModel({ ...model, surfaceRegions: cleaned.filter((r) => !spare.has(r.id)) })
  return check.ok && check.model ? { model: check.model, merged: [...merged, ...spare] } : { model, merged: [] }
}
