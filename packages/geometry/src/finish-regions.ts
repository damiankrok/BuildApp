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
import { outlineProblem, validateModel, type CanonicalBuildingModel, type RoofPlane, type SurfaceRegion } from '@buildapp/model'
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

export type FinishTidy = { regionId: string; before: number; after: number }

const r6 = (v: number): number => Math.round(v * 1e6) / 1e6

export function tidyFinishRegions(model: CanonicalBuildingModel): { model: CanonicalBuildingModel; tidied: FinishTidy[] } {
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
  const regions = model.surfaceRegions.map((r): SurfaceRegion => {
    const w = walls.get(r.hostId)
    if (!w || r.face !== 'OUTER' || !r.outline) return r
    const level = levels.get(w.levelId)
    if (!level) return r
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
      return band !== undefined && p.b >= band - FINISH_UNDER_BAND_M
    }
    // v3.55.3: an opening standing at the region's edge, a strip short of it, stands in the band (the elevation draws
    // the door inside the dark panel): the edge goes to the opening's far jamb; the compiler cuts the opening out
    const b0r = Math.min(...r.outline.map((q) => q.b))
    const b1r = Math.max(...r.outline.map((q) => q.b))
    const inBand = model.openings.filter((o) => o.wallId === w.id).filter((o) => {
      const lo = Math.max(o.sill, b0r)
      const hi = Math.min(o.sill + o.height, b1r)
      return hi - lo >= 0.7 * o.height
    })
    const toJamb = (a: number): number => {
      for (const o of inBand) {
        const o0 = o.offset
        const o1 = o.offset + o.width
        // already on a jamb (a second pass): stays
        if (a >= o0 - 1e-6 && a <= o1 + 1e-6) continue
        if (a > o1 && a - o1 <= FINISH_OPENING_GAP_M) return r6(o0)
        if (a < o0 && o0 - a <= FINISH_OPENING_GAP_M) return r6(o1)
      }
      return a
    }
    const snapped = r.outline.map((p) => ({
      a: p.a < FINISH_SNAP_M ? 0 : p.a > L - FINISH_SNAP_M ? r6(L) : toJamb(p.a),
      b: p.b < FINISH_SNAP_M ? 0 : reachesTop(p) ? r6(H) : p.b,
    }))
    const outline = clean(snapped)
    if (outline.length < 3) return r
    const rect = { a0: Math.min(...outline.map((p) => p.a)), a1: Math.max(...outline.map((p) => p.a)), b0: Math.min(...outline.map((p) => p.b)), b1: Math.max(...outline.map((p) => p.b)) }
    if (outlineProblem(outline, rect, false)) return r
    if (outline.length === r.outline.length && outline.every((p, i) => p.a === r.outline?.[i].a && p.b === r.outline?.[i].b)) return r
    tidied.push({ regionId: r.id, before: r.outline.length, after: outline.length })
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
function bandAbove(model: CanonicalBuildingModel, w: CanonicalBuildingModel['walls'][number], baseElevation: number): (a: number) => number | undefined {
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
      if (y <= baseY + 0.05) return undefined // a leg: the column is hidden whole
      return y - baseY
    }
    return undefined
  }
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
