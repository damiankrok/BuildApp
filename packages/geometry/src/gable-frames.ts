/**
 * v3.55 stage D: a gable frame is ONE element — its legs and its rake band one plate (a GABLE_FRAME wall panel) —
 * wherever a model states it as returns (short exterior walls standing in a verge's strip at the eave sides) plus the
 * roof's verge board. A general rule over what the model states, for every house: no element of one house is named.
 *
 * Why: as walls plus a board, a frame falls apart at every seam — a leg ends under the board at the eave, a storey's
 * leg ends at its storey, and the board belongs to the roof, so with the roof hidden the legs stand as stubs a metre
 * proud of the facade with nothing joining them. As one plate the frame is continuous from each leg's base, up the
 * rakes, to the ridge, and stays whole when the roof is hidden. The roof keeps the covering cap over it (`frameId`
 * on the verge end: no board is compiled there).
 *
 * The plate is exactly the volume the returns and the board held: each leg as wide as the widest return on its side,
 * from the lowest return's base; the band from the board's top (the roof's top less the cap) down by the board's
 * width; as deep as the verge strip. Returns that carry an opening, or a model the rule would leave invalid, are left
 * as they were.
 */
import { validateModel, type CanonicalBuildingModel, type Roof, type Wall, type WallPanel } from '@buildapp/model'
import { roofGeometry, vergeEnds } from './roof-compiler.js'

export type GableFrameUnification = { roofId: string; side: string; panelId: string; returns: string[] }

const r6 = (v: number): number => Math.round(v * 1e6) / 1e6

/** The plan rectangle a wall's material occupies (its outer line and the line `thickness` behind it). */
function wallRect(w: Wall): { minX: number; maxX: number; minZ: number; maxZ: number } {
  const L = Math.hypot(w.end.x - w.start.x, w.end.z - w.start.z)
  const ux = (w.end.x - w.start.x) / L
  const uz = (w.end.z - w.start.z) / L
  // outward normal n = up × u = (uz, 0, -ux); material along -n
  const bx = -uz * w.thickness
  const bz = ux * w.thickness
  const xs = [w.start.x, w.end.x, w.start.x + bx, w.end.x + bx]
  const zs = [w.start.z, w.end.z, w.start.z + bz, w.end.z + bz]
  return { minX: Math.min(...xs), maxX: Math.max(...xs), minZ: Math.min(...zs), maxZ: Math.max(...zs) }
}

export function unifyGableFrames(model: CanonicalBuildingModel): { model: CanonicalBuildingModel; unified: GableFrameUnification[] } {
  const unified: GableFrameUnification[] = []
  const levels = new Map(model.levels.map((l) => [l.id, l]))
  const opened = new Set(model.openings.map((o) => o.wallId))
  const taken = new Set<string>()
  const panels: WallPanel[] = []
  const roofs: Roof[] = []
  const TOL = 0.03
  for (const roof of model.roofs) {
    const level = levels.get(roof.levelId)
    const v = roof.edgeMembers?.verge
    if (!level || !v || roof.kind !== 'GABLE' || roof.ridgeAxis === undefined) {
      roofs.push(roof)
      continue
    }
    const g = roofGeometry(roof, level)
    const c = g.covered
    const alongX = roof.ridgeAxis === 'X'
    const k = v.cap ? v.cap.thickness : 0
    const ends = vergeEnds(roof)
    const newEnds: ReturnType<typeof vergeEnds> = []
    for (const end of ends) {
      const keep = () => newEnds.push(end)
      if (end.frameId) {
        keep()
        continue
      }
      // The gable plane (`e` along the ridge axis), the strip behind it, and the plate's own frame: start S, unit u
      // along the plane with the outward normal up × u pointing away from the building.
      const inward = end.side === 'MIN_X' || end.side === 'MIN_Z' ? 1 : -1
      const e = end.side === 'MIN_X' ? c.minX : end.side === 'MAX_X' ? c.maxX : end.side === 'MIN_Z' ? c.minZ : c.maxZ
      const a0 = Math.min(e, e + inward * end.depth)
      const a1 = Math.max(e, e + inward * end.depth)
      const cross0 = alongX ? c.minZ : c.minX
      const cross1 = alongX ? c.maxZ : c.maxX
      const L = cross1 - cross0
      // MIN_Z: u = +x; MAX_Z: u = −x; MIN_X: u = −z; MAX_X: u = +z (then up × u points out of the gable plane)
      const reversed = end.side === 'MAX_Z' || end.side === 'MIN_X'
      const crossAtU = (u: number): number => (reversed ? cross1 - u : cross0 + u)
      const plan = (u: number): { x: number; z: number } => (alongX ? { x: e, z: crossAtU(u) } : { x: crossAtU(u), z: e })
      const alongOf = (r: ReturnType<typeof wallRect>): [number, number] => (alongX ? [r.minX, r.maxX] : [r.minZ, r.maxZ])
      const crossOf = (r: ReturnType<typeof wallRect>): [number, number] => (alongX ? [r.minZ, r.maxZ] : [r.minX, r.maxX])
      // Returns: exterior walls in the strip, along the ridge axis, at an eave side, uncut.
      const returns = model.walls.filter((w) => {
        if (w.kind !== 'EXTERIOR' || taken.has(w.id) || opened.has(w.id)) return false
        const r = wallRect(w)
        const [p0, p1] = alongOf(r)
        const [q0, q1] = crossOf(r)
        const runsAlong = alongX ? Math.abs(w.end.z - w.start.z) < 1e-6 : Math.abs(w.end.x - w.start.x) < 1e-6
        const inStrip = p0 >= a0 - TOL && p1 <= a1 + TOL && p1 - p0 >= 0.8 * (a1 - a0)
        const atEave = Math.abs(q0 - cross0) < TOL || Math.abs(q1 - cross1) < TOL
        return runsAlong && inStrip && atEave && q1 - q0 < L / 3
      })
      if (returns.length === 0) {
        keep()
        continue
      }
      // Each leg: the side of u = 0 and the side of u = L, as wide as its widest return, from its lowest base.
      const uOf = (cross: number): number => (reversed ? cross1 - cross : cross - cross0)
      const legOf = (nearStart: boolean) => {
        const mine = returns.filter((w) => {
          const [q0, q1] = crossOf(wallRect(w))
          return nearStart === (reversed ? Math.abs(q1 - cross1) < TOL : Math.abs(q0 - cross0) < TOL)
        })
        if (mine.length === 0) return undefined
        const width = Math.max(...mine.map((w) => {
          const [q0, q1] = crossOf(wallRect(w))
          const us = [uOf(q0), uOf(q1)]
          return nearStart ? Math.max(...us) : L - Math.min(...us)
        }))
        const base = Math.min(...mine.map((w) => (levels.get(w.levelId)?.elevation ?? 0) + w.baseOffset))
        return { width, base, walls: mine }
      }
      const top = (u: number): number => {
        const p = plan(u)
        const inside = alongX ? { x: p.x + inward * 1e-6, z: p.z } : { x: p.x, z: p.z + inward * 1e-6 }
        return g.topAt(inside.x, inside.z) - k
      }
      const band = end.width - k
      const bandBottom = (u: number): number => top(u) - band
      const startLeg = legOf(true)
      const endLeg = legOf(false)
      // A leg whose base is at or above the band over it is no leg.
      const legOk = (leg: ReturnType<typeof legOf>, u: number) => !!leg && leg.base < bandBottom(u) - 0.05 && leg.width < L / 3
      const sLeg = legOk(startLeg, startLeg?.width ?? 0) ? startLeg : undefined
      const eLeg = legOk(endLeg, L - (endLeg?.width ?? 0)) ? endLeg : undefined
      if (!sLeg && !eLeg) {
        keep()
        continue
      }
      // the step from a leg to the band: wide enough to make no sliver (the closure audit's 0.5 mm), invisible
      const eps = 0.002
      const topProfile = [0, L / 2, L].map((u) => ({ u: r6(u), y: r6(top(u)) }))
      const bu = new Set<number>([0, L / 2, L])
      if (sLeg) [sLeg.width, sLeg.width + eps].forEach((u) => bu.add(u))
      if (eLeg) [L - eLeg.width - eps, L - eLeg.width].forEach((u) => bu.add(u))
      const bottom = [...bu]
        .sort((p, q) => p - q)
        .map((u) => {
          const y = sLeg && u <= sLeg.width + eps / 2 ? sLeg.base : eLeg && u >= L - eLeg.width - eps / 2 ? eLeg.base : bandBottom(u)
          return { u: r6(u), y: r6(Math.min(y, bandBottom(u))) }
        })
      const legs = [...(sLeg?.walls ?? []), ...(eLeg?.walls ?? [])]
      const lowest = legs.reduce((m, w) => ((levels.get(w.levelId)?.elevation ?? 0) < (levels.get(m.levelId)?.elevation ?? 0) ? w : m), legs[0])
      const side = end.side.toLowerCase().replace('_', '-')
      const id = `${roof.id}:gable-frame-${side}`
      panels.push({
        id,
        name: 'Gable frame',
        levelId: lowest.levelId,
        role: 'GABLE_FRAME',
        start: { x: r6(plan(0).x), z: r6(plan(0).z) },
        end: { x: r6(plan(L).x), z: r6(plan(L).z) },
        thickness: r6(end.depth),
        bottom,
        top: topProfile,
        hostId: roof.id,
        ...(v.materialId ? { materialId: v.materialId } : lowest.materialId ? { materialId: lowest.materialId } : {}),
        evidence: {
          status: 'GEOMETRIC_INFERRED',
          interpretation: `one plate for the gable frame: the ${legs.length} returns at the eave sides (${legs.map((w) => w.id).join(', ')}) and the roof's verge board at its ${side} end, the same volume, joined (v3.55 gable frame rule)`,
        },
      })
      for (const w of legs) taken.add(w.id)
      newEnds.push({ ...end, frameId: id })
      unified.push({ roofId: roof.id, side: end.side, panelId: id, returns: legs.map((w) => w.id) })
    }
    if (newEnds.some((x, i) => x.frameId !== ends[i]?.frameId)) {
      roofs.push({ ...roof, edgeMembers: { ...roof.edgeMembers, verge: { ...v, ends: newEnds } } } as Roof)
    } else roofs.push(roof)
  }
  if (unified.length === 0) return { model, unified }
  const next: CanonicalBuildingModel = {
    ...model,
    roofs,
    walls: model.walls.filter((w) => !taken.has(w.id)),
    wallPanels: [...model.wallPanels, ...panels],
    surfaceRegions: model.surfaceRegions.filter((r) => !taken.has(r.hostId)),
  }
  const check = validateModel(next)
  if (!check.ok) return { model, unified: [] }
  return { model: check.model ?? next, unified }
}
