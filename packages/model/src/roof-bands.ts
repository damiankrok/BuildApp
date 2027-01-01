/**
 * 1439 (OWNER: "dlaczego to jest jako jeden element skoro dach jest osobno"): the deep band along the edge of a flat roof
 * that stands over an open zone is a BEAM, an element of its own; the roof ends behind it. A thin board along an edge
 * stays the roof's trim. The sheet metal over a beam is laid by the same measures as a parapet's and goes with the beam.
 */
import type { CanonicalBuildingModel, LinearSolid } from './schema.js'

type Vec2 = { x: number; z: number }

/** From this depth on an edge band is no board: something is under it. */
export const BAND_IS_BEAM_M = 0.3
const BEAM_TAIL = ':beam'
export const COPING_SHEET_M = { rise: 0.006, overhang: 0.015, drop: 0.04 } as const

const r6 = (v: number): number => Math.round(v * 1e6) / 1e6
type Rect = { x0: number; x1: number; z0: number; z1: number }

export function detachRoofBands(model: CanonicalBuildingModel): { model: CanonicalBuildingModel; detached: string[] } {
  const detached: string[] = []
  const elevation = new Map(model.levels.map((l) => [l.id, l.elevation]))
  const taken = new Set(model.linearSolids.map((s) => s.id))
  let out = model
  for (const r of model.roofs) {
    const band = r.edgeMembers?.fascia
    const material = band?.materialId ?? r.materialId
    if (r.kind !== 'FLAT' || !band || band.depth < BAND_IS_BEAM_M || band.sides.length !== 1 || !material) continue
    const id = `${r.id}${BEAM_TAIL}`
    if (taken.has(id)) continue
    const base = elevation.get(r.levelId) ?? 0
    const f = r.footprint
    const side = band.sides[0]
    const [key, sign] = ({ MIN_X: ['minX', 1], MAX_X: ['maxX', -1], MIN_Z: ['minZ', 1], MAX_Z: ['maxZ', -1] } as const)[side]
    const alongX = side === 'MIN_Z' || side === 'MAX_Z'
    if ((alongX ? f.maxZ - f.minZ : f.maxX - f.minX) < band.depth + 0.5) continue
    const inner = r6(f[key] + sign * band.depth)
    const strip: Rect = { x0: f.minX, x1: f.maxX, z0: f.minZ, z1: f.maxZ }
    if (alongX) { strip.z0 = Math.min(f[key], inner); strip.z1 = Math.max(f[key], inner) } else { strip.x0 = Math.min(f[key], inner); strip.x1 = Math.max(f[key], inner) }
    // where a slab in one line with it begins a hair inside it, it ends at the slab
    for (const b of model.balconies) {
      const g = b.footprint
      if (alongX ? g.maxZ <= strip.z0 || g.minZ >= strip.z1 : g.maxX <= strip.x0 || g.minX >= strip.x1) continue
      const [lo, hi, k0, k1] = alongX ? [g.minX, g.maxX, 'x0', 'x1'] as const : [g.minZ, g.maxZ, 'z0', 'z1'] as const
      if (hi > strip[k0] && hi - strip[k0] < 0.06) strip[k0] = hi
      if (lo < strip[k1] && strip[k1] - lo < 0.06) strip[k1] = lo
    }
    const top = base + r.eaveOffset + band.topOffset
    // a wall across its end, flush with the side of the house, is that side up to the top: the beam ends against it, and
    // the side is one surface instead of a wall with the head of a beam over it
    const raised = new Set<string>()
    const lo0 = { ...strip }
    for (const w of out.walls) {
      if (w.topProfile?.kind !== 'FOLLOW_ROOF' || w.topProfile.roofId !== r.id) continue
      const [p, q, c0, c1] = alongX ? [w.start.x, w.end.x, 'x0', 'x1'] as const : [w.start.z, w.end.z, 'z0', 'z1'] as const
      const [s0, s1] = alongX ? [w.start.z, w.end.z] : [w.start.x, w.end.x]
      const [k0, k1] = alongX ? ['z0', 'z1'] as const : ['x0', 'x1'] as const
      if (Math.abs(p - q) > 1e-6 || Math.abs(Math.min(s0, s1) - lo0[k0]) > 0.05 || Math.abs(Math.max(s0, s1) - lo0[k1]) > 0.05) continue
      const inward = alongX ? -(w.end.z - w.start.z) : w.end.x - w.start.x
      if (Math.abs(p - lo0[c1]) < 0.02 && inward < 0) { strip[c1] = p - w.thickness; raised.add(w.id) } else if (Math.abs(p - lo0[c0]) < 0.02 && inward > 0) { strip[c0] = p + w.thickness; raised.add(w.id) }
    }
    const y = r6(top - band.height / 2)
    const [mx, mz] = [r6((strip.x0 + strip.x1) / 2), r6((strip.z0 + strip.z1) / 2)]
    const beam: LinearSolid = {
      id,
      levelId: r.levelId,
      role: 'BEAM',
      start: alongX ? { x: r6(strip.x0), y, z: mz } : { x: mx, y, z: r6(strip.z0) },
      end: alongX ? { x: r6(strip.x1), y, z: mz } : { x: mx, y, z: r6(strip.z1) },
      width: band.height,
      depth: band.depth,
      materialId: material,
      ...(band.soffitMaterialId ? { soffitMaterialId: band.soffitMaterialId } : {}),
      ...(r.evidence ? { evidence: r.evidence } : {}),
    }
    const { fascia: _, ...members } = r.edgeMembers ?? {}
    const { edgeMembers: _all, ...bare } = r
    const inset = r.plateInset
    const roof = {
      ...bare,
      ...(Object.keys(members).length > 0 ? { edgeMembers: members } : {}),
      footprint: { ...f, [key]: inner },
      // the plate runs in to the parapet behind the beam as it does to the others
      ...(inset ? { plateInset: { ...inset, [key]: Math.max(inset[key] ?? 0, ...Object.values(inset).map((v) => v ?? 0)) } } : {}),
    }
    // a wall that ended under the band ends under the beam
    const over = (p: Vec2): boolean => p.x > strip.x0 - 0.05 && p.x < strip.x1 + 0.05 && p.z > strip.z0 - 0.05 && p.z < strip.z1 + 0.05
    const lowered = new Map<string, number>()
    const walls = out.walls.map((w) => {
      if (w.topProfile?.kind !== 'FOLLOW_ROOF' || w.topProfile.roofId !== r.id) return w
      if (raised.has(w.id)) { const { topProfile: _r, ...rest } = w; return { ...rest, height: r6(top - (elevation.get(w.levelId) ?? 0) - w.baseOffset) } }
      if (!over(w.start) || !over(w.end)) return w
      const { topProfile: _t, ...rest } = w
      const height = Math.min(w.height, r6(y - band.height / 2 - (elevation.get(w.levelId) ?? 0) - w.baseOffset))
      lowered.set(w.id, height)
      return { ...rest, height }
    })
    out = {
      ...out,
      roofs: out.roofs.map((x) => (x.id === r.id ? roof : x)),
      walls,
      // and what it is clad in with it
      surfaceRegions: lowered.size === 0 ? out.surfaceRegions : out.surfaceRegions.map((g) => {
        const h = lowered.get(g.hostId)
        if (h === undefined || g.rect.b1 <= h) return g
        return { ...g, rect: { ...g.rect, b1: h }, ...(g.outline ? { outline: g.outline.map((q) => ({ ...q, b: Math.min(q.b, h) })) } : {}) }
      }),
      // the metal over both is laid again, over each its own
      linearSolids: [...out.linearSolids.filter((s) => s.role !== 'COPING' || s.hostId !== r.id), beam],
      // a side of the band that was painted is a side of the beam
      ...(out.sideFinishes ? { sideFinishes: [...out.sideFinishes, ...out.sideFinishes.filter((s) => s.hostId === r.id).map((s) => ({ ...s, hostId: id }))] } : {}),
    }
    detached.push(id)
  }
  return { model: out, detached }
}

/** The flat seen from above of a level member: its middle line's ends and which way is along and across it. */
const runOf = (s: LinearSolid): { a: Vec2; u: Vec2; n: Vec2; length: number } => {
  const [dx, dz] = [s.end.x - s.start.x, s.end.z - s.start.z]
  const length = Math.hypot(dx, dz)
  const u = { x: dx / length, z: dz / length }
  return { a: { x: s.start.x, z: s.start.z }, u, n: { x: -u.z, z: u.x }, length }
}

/** The sheet metal over [beam]: a cap, and a skirt [drop] deep down every side that nothing stands against. */
export function beamCoping(model: CanonicalBuildingModel, beam: LinearSolid, materialId: string, drop: number = COPING_SHEET_M.drop): LinearSolid[] {
  const { a, u, n, length } = runOf(beam)
  if (!(length > 0.05) || Math.abs(beam.start.y - beam.end.y) > 1e-6) return []
  const { rise, overhang: o } = COPING_SHEET_M
  const elevation = new Map(model.levels.map((l) => [l.id, l.elevation]))
  const top = beam.start.y + beam.width / 2
  const d = beam.depth
  const at = (t: number, s: number, y: number) => ({ x: r6(a.x + u.x * t + n.x * s), y: r6(y), z: r6(a.z + u.z * t + n.z * s) })
  // what stands beside it at its top: a roof with its parapet, a taller wall, a frame, a slab
  const blocked = (p: { x: number; z: number }): boolean =>
    model.roofs.some((r) => r.kind === 'FLAT' && p.x > r.footprint.minX && p.x < r.footprint.maxX && p.z > r.footprint.minZ && p.z < r.footprint.maxZ && Math.abs((elevation.get(r.levelId) ?? 0) + r.eaveOffset - top) < 0.5) ||
    model.balconies.some((b) => { const t = (elevation.get(b.levelId) ?? 0) + b.topOffset; const g = b.footprint; return t > top - 0.005 && t - b.thickness < top && p.x > g.minX && p.x < g.maxX && p.z > g.minZ && p.z < g.maxZ }) ||
    [...model.walls.map((w) => ({ s: w.start, e: w.end, t: w.thickness, y: (elevation.get(w.levelId) ?? 0) + w.baseOffset + w.height, y0: (elevation.get(w.levelId) ?? 0) + w.baseOffset })), ...model.wallPanels.map((w) => ({ s: w.start, e: w.end, t: w.thickness, y: Infinity, y0: -Infinity }))].some((w) => {
      const L = Math.hypot(w.e.x - w.s.x, w.e.z - w.s.z)
      if (L < 1e-6 || w.y < top - 0.005 || w.y0 > top) return false
      const v = { x: (w.e.x - w.s.x) / L, z: (w.e.z - w.s.z) / L }
      const [t, s] = [(p.x - w.s.x) * v.x + (p.z - w.s.z) * v.z, -(p.x - w.s.x) * v.z + (p.z - w.s.z) * v.x]
      return t > 0 && t < L && s > 0 && s < w.t
    })
  const free = (t: number, s: number): boolean => !blocked(at(t, s, top))
  // an end cut aslant lies against what it is cut along: the metal ends there too, and there is no edge to turn down
  const cutAt = (cut: LinearSolid['startCut'], s: number, square: number): number => {
    const k = cut ? cut.normal.x * u.x + cut.normal.z * u.z : 0
    return !cut || Math.abs(k) < 0.2 ? square : ((cut.point.x - a.x - n.x * s) * cut.normal.x + (cut.point.z - a.z - n.z * s) * cut.normal.z) / k
  }
  const cuts = { ...(beam.startCut ? { startCut: beam.startCut } : {}), ...(beam.endCut ? { endCut: beam.endCut } : {}) }
  const mid = top + (rise - drop) / 2
  const piece = (tag: string, start: LinearSolid['start'], end: LinearSolid['end'], width: number, depth: number): LinearSolid => ({ id: `${beam.id}:coping-${tag}`, levelId: beam.levelId, hostId: beam.id, role: 'COPING', start, end, width: r6(width), depth: r6(depth), materialId })
  const [left, right, first, last] = [free(length / 2, -d / 2 - 0.05), free(length / 2, d / 2 + 0.05), !beam.startCut && free(-0.05, 0), !beam.endCut && free(length + 0.05, 0)]
  const [t0, t1] = [first ? -o : 0, last ? length + o : length]
  return [
    { ...piece('cap', at(0, 0, top + rise / 2), at(length, 0, top + rise / 2), rise, d), ...cuts },
    ...(left ? [{ ...piece('left', at(cutAt(beam.startCut, -(d + o) / 2, t0), -(d + o) / 2, mid), at(cutAt(beam.endCut, -(d + o) / 2, t1), -(d + o) / 2, mid), drop + rise, o), ...cuts }] : []),
    ...(right ? [{ ...piece('right', at(cutAt(beam.startCut, (d + o) / 2, t0), (d + o) / 2, mid), at(cutAt(beam.endCut, (d + o) / 2, t1), (d + o) / 2, mid), drop + rise, o), ...cuts }] : []),
    ...(first ? [piece('first', at(-o / 2, -d / 2, mid), at(-o / 2, d / 2, mid), drop + rise, o)] : []),
    ...(last ? [piece('last', at(length + o / 2, -d / 2, mid), at(length + o / 2, d / 2, mid), drop + rise, o)] : []),
  ]
}

/** The roof whose band the beam [id] was. */
export const bandRoofOf = (id: string): string => id.slice(0, -BEAM_TAIL.length)

/** The beam a flat roof's deep edge band became, if it did. */
export const bandBeamOf = (model: CanonicalBuildingModel, roofId: string): LinearSolid | undefined => model.linearSolids.find((s) => s.id === `${roofId}${BEAM_TAIL}` && s.role === 'BEAM')

/** The beams just made of bands, with the metal of the roof they came from, as deep as down to the slab that goes on from them. */
export function beamsCoped(model: CanonicalBuildingModel, ids: readonly string[]): CanonicalBuildingModel {
  const elevation = new Map(model.levels.map((l) => [l.id, l.elevation]))
  const laid = ids.flatMap((id) => {
    const beam = model.linearSolids.find((s) => s.id === id)
    const roof = model.roofs.find((r) => r.id === bandRoofOf(id))
    if (!beam || !roof?.materialId) return []
    const top = beam.start.y + beam.width / 2
    const { a, u, length } = runOf(beam)
    const b = { x: a.x + u.x * length, z: a.z + u.z * length }
    const near = (p: Vec2, g: { minX: number; maxX: number; minZ: number; maxZ: number }): boolean => p.x > g.minX - 0.05 && p.x < g.maxX + 0.05 && p.z > g.minZ - 0.05 && p.z < g.maxZ + 0.05
    const drops = model.balconies.filter((s) => near(a, s.footprint) || near(b, s.footprint)).map((s) => top - (elevation.get(s.levelId) ?? 0) - s.topOffset).filter((d) => d > 1e-4 && d <= 0.1)
    return beamCoping(model, beam, roof.materialId, drops.length > 0 ? Math.min(...drops) : undefined)
  })
  return laid.length === 0 ? model : { ...model, linearSolids: [...model.linearSolids, ...laid] }
}

/** The level members along the edge of flat roof [roofId] whose top is its parapet's: they close it on that side. */
export function beamsAlong(model: CanonicalBuildingModel, roofId: string, top?: number): LinearSolid[] {
  const r = model.roofs.find((x) => x.id === roofId)
  if (!r) return []
  const f = r.footprint
  const y = (model.levels.find((l) => l.id === r.levelId)?.elevation ?? 0) + r.eaveOffset
  return model.linearSolids.filter((s) => {
    if (s.role !== 'BEAM' || s.depth < BAND_IS_BEAM_M || Math.abs(s.start.y - s.end.y) > 1e-6) return false
    const over = s.start.y + s.width / 2
    if (top === undefined ? over < y - 0.01 || over > y + 0.9 : Math.abs(over - top) > 1e-3) return false
    const { u, length } = runOf(s)
    if (Math.max(Math.abs(u.x), Math.abs(u.z)) < 1 - 1e-6) return false
    const h = { x: (Math.abs(u.x) * length + Math.abs(u.z) * s.depth) / 2, z: (Math.abs(u.z) * length + Math.abs(u.x) * s.depth) / 2 }
    const m = { x: (s.start.x + s.end.x) / 2, z: (s.start.z + s.end.z) / 2 }
    const meet = (a0: number, a1: number, b0: number, b1: number): number => Math.min(a1, b1) - Math.max(a0, b0)
    const [ox, oz] = [meet(m.x - h.x, m.x + h.x, f.minX, f.maxX), meet(m.z - h.z, m.z + h.z, f.minZ, f.maxZ)]
    return (Math.abs(oz) < 0.02 && ox > 0.3) || (Math.abs(ox) < 0.02 && oz > 0.3)
  })
}
