/**
 * A gable roof stated whole (`Roof`: a rectangle, a pitch) stated as its planes instead — the same roof, to the
 * millimetre: its two slopes, the thin covering over its gable frames, its edges, its module and its openings.
 *
 * A whole roof is two equal slopes over a rectangle and nothing else can be said of it: it has no eave longer on one
 * side, no ridge off the middle, no dormer. The moment the owner asks for one of these, the roof is stated as planes
 * under the same id, and every edit after that has one kind of pitched roof to work on.
 */
import { type AssemblyOf, type LinearSolid, type RoofEdge, type RoofPlane, type Vec2, type Vec3, type WallPanel } from '@buildapp/model'
import { EAVE_RETURN_DEPTH_M, roofGeometry, vergeEnds } from '@buildapp/geometry'
import { hostFor, rectCentre } from './roof-carry.js'
import { drop, put, rad, refusalOf, type Model } from './roof-kit.js'

const stated = new WeakMap<Model, Map<string, Model | null>>()

/** The model with that roof in planes; null where planes could not hold it. Asked over and over while a sheet is measured. */
export function planesFromRoof(m: Model, roofId: string): Model | null {
  const of = stated.get(m) ?? new Map<string, Model | null>()
  stated.set(m, of)
  const has = of.get(roofId)
  if (has !== undefined) return has
  const made = statePlanes(m, roofId)
  of.set(roofId, made)
  return made
}

/** [draft]: the house around the roof is still being changed, so it is not judged here. */
export function statePlanes(m: Model, roofId: string, draft = false): Model | null {
  const roof = m.roofs.find((r) => r.id === roofId)
  const level = roof ? m.levels.find((l) => l.id === roof.levelId) : undefined
  if (!roof || !level || roof.kind !== 'GABLE' || roof.pitchDeg <= 0 || roof.edgeMembers?.fascia) return null
  if (m.assemblies.some((a) => a.kind === 'GARAGE' && a.roofIds.includes(roofId))) return null
  const g = roofGeometry(roof, level)
  const alongX = roof.ridgeAxis === 'X'
  const [a0, a1] = alongX ? [g.covered.minX, g.covered.maxX] : [g.covered.minZ, g.covered.maxZ]
  const [p0, p1] = alongX ? [g.plate.minX, g.plate.maxX] : [g.plate.minZ, g.plate.maxZ]
  const [c0, c1] = alongX ? [g.covered.minZ, g.covered.maxZ] : [g.covered.minX, g.covered.maxX]
  const mid = (c0 + c1) / 2
  const P = (a: number, c: number): Vec2 => (alongX ? { x: a, z: c } : { x: c, z: a })
  const P3 = (a: number, c: number): Vec3 => {
    const p = P(a, c)
    return { x: p.x, y: g.topAt(p.x, p.z), z: p.z }
  }
  const cos = Math.cos(rad(roof.pitchDeg))
  const verge = roof.edgeMembers?.verge
  const cap = verge?.cap ? verge.cap.thickness : 0
  const ends = verge ? vergeEnds(roof) : []
  const endAt = (low: boolean): (typeof ends)[number] | undefined => ends.find((e) => (e.side === 'MIN_X' || e.side === 'MIN_Z') === low)

  // along the ridge: the plate, and the covering over a frame at either end
  type Strip = { tag: string; from: number; to: number; thickness: number }
  const strips: Strip[] = [{ tag: '', from: endAt(true) ? p0 : a0, to: endAt(false) ? p1 : a1, thickness: roof.thickness }]
  if (cap > 0 && endAt(true)) strips.push({ tag: '-over-min', from: a0, to: p0, thickness: cap * cos })
  if (cap > 0 && endAt(false)) strips.push({ tag: '-over-max', from: p1, to: a1, thickness: cap * cos })
  const planes: RoofPlane[] = []
  const edges: RoofEdge[] = []
  const boards: LinearSolid[] = []
  const evidence = roof.evidence
  for (const side of ['low', 'high'] as const) {
    const eave = side === 'low' ? c0 : c1
    const fall = P(0, side === 'low' ? -1 : 1)
    for (const s of strips) {
      const id = `${roofId}-plane-${side}${s.tag}`
      const ring = side === 'low' ? [P(s.from, c0), P(s.to, c0), P(s.to, mid), P(s.from, mid)] : [P(s.from, mid), P(s.to, mid), P(s.to, c1), P(s.from, c1)]
      planes.push({ id, ...(evidence ? { evidence } : {}), levelId: roof.levelId, boundary: ring, datum: P3(s.from, eave), pitchDeg: roof.pitchDeg, downslope: { x: fall.x === 0 ? 0 : fall.x, z: fall.z === 0 ? 0 : fall.z }, thickness: s.thickness, ...(roof.materialId ? { materialId: s.tag && verge?.cap?.materialId ? verge.cap.materialId : roof.materialId } : {}) })
      const edge = (name: string, kind: RoofEdge['kind'], from: Vec3, to: Vec3): void => void edges.push({ id: `${roofId}-${name}-${side}${s.tag}`, ...(evidence ? { evidence } : {}), kind, planeIds: [id], start: from, end: to })
      edge('eave', 'EAVE', P3(s.from, eave), P3(s.to, eave))
      if (s.from <= a0 + 1e-9) edge('verge-min', 'VERGE', P3(s.from, eave), P3(s.from, mid))
      if (s.to >= a1 - 1e-9) edge('verge-max', 'VERGE', P3(s.to, eave), P3(s.to, mid))
    }
    // the board that ran along the whole eave, over the frames' sides too
    if (cap > 0 && ends.some((e) => e.frameId) && roof.materialId) {
      const out = side === 'low' ? -1 : 1
      const c = eave + out * (0.0025 + EAVE_RETURN_DEPTH_M / 2)
      const [yTop, yBot] = [g.eaveY - cap, g.eaveY - Math.max(g.verticalDrop, cap + 0.02)]
      const [s, e] = [P(a0, c), P(a1, c)]
      boards.push({ id: `${roofId}-eave-board-${side}`, levelId: roof.levelId, hostId: `${roofId}-eave-${side}`, role: 'FASCIA', start: { x: s.x, y: (yTop + yBot) / 2, z: s.z }, end: { x: e.x, y: (yTop + yBot) / 2, z: e.z }, width: yTop - yBot, depth: EAVE_RETURN_DEPTH_M, materialId: roof.materialId })
    }
  }
  for (const s of strips) edges.push({ id: `${roofId}-ridge${s.tag}`, ...(evidence ? { evidence } : {}), kind: 'RIDGE', planeIds: [`${roofId}-plane-low${s.tag}`, `${roofId}-plane-high${s.tag}`], start: P3(s.from, mid), end: P3(s.to, mid) })

  // a verge board of the roof's own becomes the plate it is: a band under the covering along both rakes
  const bands: WallPanel[] = []
  for (const e of ends) {
    if (e.frameId) continue
    const low = e.side === 'MIN_X' || e.side === 'MIN_Z'
    const reversed = e.side === 'MAX_Z' || e.side === 'MIN_X'
    const at = low ? a0 : a1
    const [from, to] = reversed ? [P(at, c1), P(at, c0)] : [P(at, c0), P(at, c1)]
    const L = c1 - c0
    const top = [{ u: 0, y: g.eaveY - cap }, { u: L / 2, y: g.ridgeY - cap }, { u: L, y: g.eaveY - cap }]
    bands.push({ id: `${roofId}-verge-board-${low ? 'min' : 'max'}`, levelId: roof.levelId, role: 'GABLE_FRAME', start: from, end: to, thickness: e.depth, bottom: top.map((p) => ({ u: p.u, y: p.y - (e.width - cap) })), top, hostId: roofId, ...(verge?.materialId ? { materialId: verge.materialId } : roof.materialId ? { materialId: roof.materialId } : {}) })
  }

  const planeIds = planes.map((p) => p.id)
  let out: Model = { ...drop(m, 'roofs', [roofId]), roofPlanes: [...m.roofPlanes, ...planes], roofEdges: [...m.roofEdges, ...edges], linearSolids: [...m.linearSolids, ...boards], wallPanels: [...m.wallPanels, ...bands] }
  out = { ...out, walls: out.walls.map((w) => (w.topProfile?.kind === 'FOLLOW_ROOF' && w.topProfile.roofId === roofId ? { ...w, topProfile: { kind: 'FOLLOW_ROOF_PLANES' as const, planeIds } } : w)) }
  const openingIds: string[] = []
  const chimneyIds: string[] = []
  for (const o of m.roofOpenings) {
    if (o.roofId !== roofId) continue
    const c = rectCentre(o.footprint)
    const v = alongX ? c.z : c.x
    const slope = `${roofId}-plane-${v < mid ? 'low' : 'high'}`
    const host = hostFor(out, o.footprint, [slope, ...planeIds], 0)
    if (!host) return null
    const { cut: _square, ...rest } = o
    out = put(out, 'roofOpenings', { ...rest, roofId: host })
    openingIds.push(o.id)
    if (o.throughId) chimneyIds.push(o.throughId)
  }
  const assembly: AssemblyOf<'ROOF'> = {
    id: roofId,
    ...(roof.name ? { name: roof.name } : {}),
    ...(evidence ? { evidence } : {}),
    ...(roof.tags ? { tags: roof.tags } : {}),
    kind: 'ROOF',
    classification: 'GABLE',
    planeIds,
    edgeIds: edges.map((e) => e.id),
    openingIds,
    dormerIds: [],
    chimneyIds,
    trimIds: [...boards.map((b) => b.id), ...m.wallPanels.filter((p) => p.role === 'GABLE_FRAME' && p.hostId === roofId).map((p) => p.id), ...bands.map((p) => p.id)],
    hostIds: [],
    quality: 'COMPLETE',
    ...(roof.assembly ? { module: roof.assembly } : {}),
  }
  out = { ...out, assemblies: [...out.assemblies, assembly] }
  return !draft && refusalOf(out) ? null : out
}

