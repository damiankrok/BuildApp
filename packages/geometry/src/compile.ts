/**
 * The geometry compiler entry point: CanonicalBuildingModel -> CompiledScene.
 *
 * This is the only production path from semantics to triangles. The viewer
 * draws what comes out of here and nothing else; the editor recompiles after
 * every model change. Nothing in this module knows about React or Three.js.
 *
 * Invalid models are not compiled: a `MODEL_INVALID` diagnostic per issue is
 * returned with no meshes. Callers that hold a valid model (every command
 * result is one) always get geometry.
 */
import {
  nominalExtent,
  physicalSpan,
  resolveWallTopology,
  validateModel,
  wallFrame,
  wallPlanPoint,
  openingLeaves,
  openEndJoin,
  type CanonicalBuildingModel,
  type Level,
  type Opening,
  type Roof,
  type RoofPlane,
  type Wall,
  STRUCTURAL_MEMBER_ROLES,
  roofPlaneDrop,
  roofPlaneTopAt,
  pointInPolygonStrict,
  pointOnPolygonBoundary,
  ROOF_VALLEY_FLASHING,
} from '@buildapp/model'
import { compileDoorFill, compileWindowFill } from './fills.js'
import { besideStack, compileBalcony, compileBalconyParts, compileChimney, compileRailing, compileRoomFloor, compileSlab, compileStairPlaceholder, compileTerrace, compileTerraceCover } from './features.js'
import { compileRoofTriangles, compileRooflightFill, roofBreaksAlong, roofGeometry, type RoofGeometry } from './roof-compiler.js'
import { compilePlaneRoofAssembly, compileRoofAssembly } from './roof-assembly.js'
import { compileStair, compileStairBalustrade } from './stair-compiler.js'
import { facesFinished, facing, finished as coloured, type FacePart } from './side-finishes.js'
import { compileSurfaceRegion, revealLinings } from './surface-regions.js'
import { compileLinearSolid } from './linear-solids.js'
import { leaned, leaningTop } from './lean.js'
import { compileWall, type TopFunction } from './wall-compiler.js'
import { compilePlatform, compileRoofPlane, compileStepRun, compileUnknownAssembly, compileWallPanel, compileWallPanelParts, planeSurface, wallTopUnderPlanes, type PlaneSurface } from './architecture-compiler.js'
import { withoutHairlines } from './hairlines.js'
import { keptFor, tagOf, tagsOf } from './kept.js'
import { boundsOfTriangles, type Bounds, type CompileDiagnostic, type CompiledMesh, type CompiledScene, type Triangle } from './types.js'

const byId = <T extends { id: string }>(list: readonly T[]): T[] => [...list].sort((a, b) => (a.id < b.id ? -1 : a.id > b.id ? 1 : 0))

const FRAME_PARTS: ReadonlySet<CompiledMesh['part']> = new Set<CompiledMesh['part']>(['WINDOW_FRAME', 'WINDOW_MULLION', 'DOOR_FRAME', 'ROOFLIGHT_FRAME'])

export type WallTop = { top: TopFunction; breaks: number[]; diagnostics: CompileDiagnostic[] }

/** How far inside a wall's material its top is read when the point itself lies on an edge member's boundary. */
const BOUNDARY_NUDGE = 1e-6
/** A change of underside this large across `BOUNDARY_NUDGE` is a member's step, not the slope of a plate. */
const STRIP_STEP = 1e-3

/**
 * The top function of a wall: flat, an explicit polyline, or the underside of
 * a roof. `span` is the physical `a` range the wall occupies after topology
 * resolution (it may extend past the nominal ends at a reflex corner); roof
 * break points are collected over it.
 */
export function wallTopFunction(
  wall: Wall,
  level: Level,
  roofs: ReadonlyMap<string, { roof: Roof; geometry: RoofGeometry }>,
  span: { a0: number; a1: number } = physicalSpan(nominalExtent(wall)),
  planes?: (planeIds: readonly string[]) => PlaneSurface,
): WallTop {
  const profile = wall.topProfile
  if (!profile || profile.kind === 'FLAT') return { top: () => wall.height, breaks: [], diagnostics: [] }
  if (profile.kind === 'FOLLOW_ROOF_PLANES') {
    if (!planes) return { top: () => wall.height, breaks: [], diagnostics: [] }
    return wallTopUnderPlanes(wall, level, planes(profile.planeIds), span)
  }
  if (profile.kind === 'POLYLINE') {
    const pts = profile.points
    const top: TopFunction = (u) => {
      if (u <= pts[0].u) return pts[0].height
      const last = pts[pts.length - 1]
      if (u >= last.u) return last.height
      for (let i = 0; i + 1 < pts.length; i++) {
        const a = pts[i]
        const b = pts[i + 1]
        if (u >= a.u && u <= b.u) {
          const span = b.u - a.u
          return span <= 1e-12 ? b.height : a.height + ((u - a.u) / span) * (b.height - a.height)
        }
      }
      return last.height
    }
    return { top, breaks: pts.map((p) => p.u), diagnostics: [] }
  }
  const entry = roofs.get(profile.roofId)
  if (!entry) {
    // Validation guarantees the roof exists; keep the wall flat if it somehow does not.
    return { top: () => wall.height, breaks: [], diagnostics: [] }
  }
  const g = entry.geometry
  const f = wallFrame(wall, level)
  // A wall's face or end can lie exactly on the inner edge of an edge member's strip (a wall standing behind a gable
  // frame, its outer face against the frame's back): the point is on the strip's boundary, but the wall's material is
  // not under the strip. The top there is the underside above the material, so a point whose underside differs a hair
  // inside the wall is read there. Elsewhere the underside is continuous and the point is read where it is.
  const inside = (u: number, c: number): { x: number; z: number } => wallPlanPoint(f, Math.min(Math.max(u, span.a0 + BOUNDARY_NUDGE), span.a1 - BOUNDARY_NUDGE), Math.min(Math.max(c, BOUNDARY_NUDGE), wall.thickness - BOUNDARY_NUDGE))
  const top: TopFunction = (u, c) => {
    const p = wallPlanPoint(f, u, c)
    if (!g.covers(p.x, p.z)) return wall.height
    let under = g.undersideAt(p.x, p.z)
    const q = inside(u, c)
    if (g.covers(q.x, q.z)) {
      const there = g.undersideAt(q.x, q.z)
      if (Math.abs(there - under) > STRIP_STEP) under = there
    }
    return Math.min(wall.height, under - f.baseY)
  }
  const breaks: number[] = []
  const diagnostics: CompileDiagnostic[] = []
  let uncovered = false
  for (const c of [0, wall.thickness]) {
    const p = wallPlanPoint(f, span.a0, c)
    breaks.push(...roofBreaksAlong(g, p, { x: f.u.x, z: f.u.z }, span.a1 - span.a0).map((t) => t + span.a0))
    for (const u of [span.a0, span.a1, ...breaks]) {
      const q = wallPlanPoint(f, u, c)
      if (!g.covers(q.x, q.z)) uncovered = true
    }
  }
  // Where the roof underside rises through the wall's nominal height the top
  // changes from the soffit to the flat cap: that kink is a break too. The
  // underside is linear between the roof's own breaks, so the crossing on each
  // face is found exactly by interpolation over consecutive breaks.
  const sorted = [...new Set([span.a0, span.a1, ...breaks])].sort((a, b) => a - b)
  for (const c of [0, wall.thickness]) {
    const under = (u: number): number => {
      const q = wallPlanPoint(f, u, c)
      return g.covers(q.x, q.z) ? g.undersideAt(q.x, q.z) - f.baseY - wall.height : 0
    }
    for (let i = 0; i + 1 < sorted.length; i++) {
      const d0 = under(sorted[i])
      const d1 = under(sorted[i + 1])
      if ((d0 < -1e-9 && d1 > 1e-9) || (d0 > 1e-9 && d1 < -1e-9)) breaks.push(sorted[i] + (d0 / (d0 - d1)) * (sorted[i + 1] - sorted[i]))
    }
  }
  if (uncovered) {
    diagnostics.push({
      code: 'WALL_NOT_UNDER_ROOF',
      severity: 'WARNING',
      message: `wall ${wall.id} follows roof ${profile.roofId} but is not entirely under it; outside the roof it keeps its nominal height`,
      objectId: wall.id,
    })
  }
  return { top, breaks, diagnostics }
}

export function compileBuilding(model: CanonicalBuildingModel, given: { /** Whoever asks has found the model valid already. */ valid?: boolean } = {}): CompiledScene {
  const diagnostics: CompileDiagnostic[] = []
  const meshes: CompiledMesh[] = []
  const validation = given.valid ? null : validateModel(model)
  if (validation && !validation.ok) {
    for (const i of validation.issues) {
      if (i.severity === 'ERROR') diagnostics.push({ code: 'MODEL_INVALID', severity: 'ERROR', message: `[${i.code}] ${i.message}`, objectId: i.objectId })
    }
    return { modelId: model.id, meshes, diagnostics, bounds: null, stats: { triangleCount: 0, meshCount: 0, objectCount: 0 } }
  }

  const levels = new Map(model.levels.map((l) => [l.id, l]))
  const levelOf = (id: string, objectId: string): Level | undefined => {
    const l = levels.get(id)
    if (!l) diagnostics.push({ code: 'UNKNOWN_LEVEL', severity: 'ERROR', message: `${objectId} refers to level ${id}`, objectId })
    return l
  }
  const materialOf = (o: { materialId?: string }): string | undefined => o.materialId
  // 1418: a frame's own finish, on the parts that are frame
  const frameOf = (o: { frameMaterialId?: string }, part: CompiledMesh['part']): string | undefined => (o.frameMaterialId !== undefined && FRAME_PARTS.has(part) ? o.frameMaterialId : undefined)

  // Roofs first: walls need their undersides.
  // v3.55.3: a rooflight's collar spreads at most halfway to its nearest neighbour in plan — another roof opening or
  // a stack — so two collars never overlap and none runs into a chimney
  const neighbours = [...model.roofOpenings.map((x) => ({ id: x.id, r: x.footprint })), ...model.chimneys.map((c) => ({ id: c.id, r: c.footprint }))]
  const collarRoomOf = (o: { id: string; footprint: { minX: number; maxX: number; minZ: number; maxZ: number } }): number => {
    let room = Infinity
    for (const n of neighbours) {
      if (n.id === o.id) continue
      const dx = Math.max(0, n.r.minX - o.footprint.maxX, o.footprint.minX - n.r.maxX)
      const dz = Math.max(0, n.r.minZ - o.footprint.maxZ, o.footprint.minZ - n.r.maxZ)
      room = Math.min(room, Math.max(dx, dz) / 2)
    }
    return room
  }
  const roofs = new Map<string, { roof: Roof; geometry: RoofGeometry }>()
  for (const roof of byId(model.roofs)) {
    const level = levelOf(roof.levelId, roof.id)
    if (!level) continue
    roofs.set(roof.id, { roof, geometry: roofGeometry(roof, level) })
  }

  // Roof planes (1.6.0), for the walls that die into them.
  const planeById = new Map<string, RoofPlane>(model.roofPlanes.map((p) => [p.id, p]))
  // 005Y-N2: a wall under a plane stops at the plane even where the plane is cut: a chimney's penetration or a
  // rooflight's opening is a hole in the roof's covering, not in what the roof bears on — a partition under one used to
  // keep its nominal height there and rise through the roof as a spike.
  const planesSurface = (ids: readonly string[]): PlaneSurface => planeSurface(ids.map((id) => planeById.get(id)).filter((p): p is RoofPlane => p !== undefined), () => [])

  // Junctions and rings -> physical wall extents. The model validated, so the resolution carries no errors.
  const topology = resolveWallTopology(model)
  const extents = withoutHairlines(model, topology.extents)

  // Every cut each wall carries: its own openings plus the leaves of openings hosted elsewhere.
  // A leaf is the same semantic opening restated in that wall's frame (same id, its own offset).
  const windowByOpening = new Map(model.windows.map((w) => [w.openingId, w]))
  const doorByOpening = new Map(model.doors.map((d) => [d.openingId, d]))
  // 005Y-N5: an opening running on through a corner cuts its wall to the wall's physical end (the wall compiler leaves
  // that end open between sill and head), and its fill runs on to meet the fill across the corner face to face: the
  // owner's fill stops at the outer face of the other fill's frame, the trimmed wall's fill runs into the corner block
  // up to the inner face of the owner's frame. A stated open end without its join is cut as stated (a validation warning).
  const fillSpans = new Map<string, Opening>()
  const openCut = (o: Opening): Opening => {
    const joined = o.openEnd ? openEndJoin(model, topology, o) : undefined
    if (!o.openEnd || !joined?.ok) return o
    const span = joined.join.span
    const cut: Opening = { ...o, offset: span.a0, width: span.a1 - span.a0 }
    const across = windowByOpening.get(joined.join.partner.id) ?? doorByOpening.get(joined.join.partner.id)
    if (across) {
      const reach = joined.join.role === 'OWNER' ? -across.frameInset : joined.join.partnerWall.thickness - across.frameInset - across.frameDepth
      const a0 = o.openEnd === 'START' ? span.a0 - reach : span.a0
      const a1 = o.openEnd === 'END' ? span.a1 + reach : span.a1
      fillSpans.set(o.id, { ...o, offset: a0, width: a1 - a0 })
    }
    return cut
  }
  const cutsByWall = new Map<string, Opening[]>()
  for (const o of byId(model.openings)) {
    for (const leaf of openingLeaves(o)) {
      const cut: Opening = leaf.wallId === o.wallId ? openCut(o) : { ...o, wallId: leaf.wallId, offset: leaf.offset, leaves: undefined }
      cutsByWall.set(leaf.wallId, [...(cutsByWall.get(leaf.wallId) ?? []), cut])
    }
  }
  const primaryWallOf = new Map(model.openings.map((o) => [o.id, o.wallId]))
  const regionsByWall = new Map<string, typeof model.surfaceRegions>()
  /** A finish seated in its wall is the colour of that part of the wall's face; one that stands before it is a plate. */
  const inFace = (r: (typeof model.surfaceRegions)[number]): boolean => r.seated === true || r.layer !== undefined
  for (const r of byId(model.surfaceRegions)) if (!r.spread) regionsByWall.set(r.hostId, [...(regionsByWall.get(r.hostId) ?? []), r])

  /**
   * The ends of [wall] that lie in the outer face of the wall round the corner and are made of something else there.
   * A skin laid over that wall says itself how far it goes, and is not carried round.
   */
  const cornerFinishes = (wall: Wall, frame: ReturnType<typeof wallFrame>, triangles: readonly Triangle[]): { materialId: string | undefined; triangles: Triangle[] }[] => {
    const out: { materialId: string | undefined; triangles: Triangle[] }[] = []
    for (const sign of [-1, 1]) {
      const way = { x: frame.u.x * sign, z: frame.u.z * sign }
      const far = triangles.reduce((m, t) => Math.max(m, ...[t.a, t.b, t.c].map((p) => p.x * way.x + p.z * way.z)), -Infinity)
      const own = triangles.filter((t) => [t.a, t.b, t.c].every((p) => far - (p.x * way.x + p.z * way.z) < 1e-6))
      if (own.length === 0) continue
      const middle = own.reduce((m, t) => ({ x: m.x + (t.a.x + t.b.x + t.c.x) / 3 / own.length, z: m.z + (t.a.z + t.b.z + t.c.z) / 3 / own.length }), { x: 0, z: 0 })
      const round = model.walls.find((w) => {
        if (w.id === wall.id || w.kind !== 'EXTERIOR' || w.levelId !== wall.levelId) return false
        const f = wallFrame(w, { elevation: 0 })
        if (f.n.x * way.x + f.n.z * way.z < 1 - 1e-6) return false
        const dx = middle.x - f.origin.x
        const dz = middle.z - f.origin.z
        const along = dx * f.u.x + dz * f.u.z
        return Math.abs(dx * f.n.x + dz * f.n.z) < 0.01 && along > -0.05 && along < f.length + 0.05
      })
      const materialId = round && materialOf(round)
      if (round && materialId !== materialOf(wall)) out.push({ materialId, triangles: own })
    }
    return out
  }

  /** What most of the partitions of a storey are made of. */
  const partitions = new Map<string, string | undefined>()
  for (const level of model.levels) {
    const count = new Map<string | undefined, number>()
    for (const w of byId(model.walls)) if (w.kind === 'INTERIOR' && w.levelId === level.id) count.set(materialOf(w), (count.get(materialOf(w)) ?? 0) + 1)
    const most = [...count].reduce<[string | undefined, number] | undefined>((a, b) => (a && a[1] >= b[1] ? a : b), undefined)
    if (most) partitions.set(level.id, most[0])
  }
  /** 1434: the brick of a facade is not the wall of the room behind it: that face is as the partitions of the storey are. */
  const roomFace = (wall: Wall, frame: ReturnType<typeof wallFrame>, triangles: readonly Triangle[]): { materialId: string | undefined; triangles: Triangle[] }[] => {
    const materialId = partitions.get(wall.levelId)
    const finish = model.materials.find((m) => m.id === materialOf(wall))?.finishClass
    if (!partitions.has(wall.levelId) || materialId === materialOf(wall) || !finish || finish === 'RENDER') return []
    const depth = (p: { x: number; z: number }): number => (frame.origin.x - p.x) * frame.n.x + (frame.origin.z - p.z) * frame.n.z
    const own = triangles.filter((t) => [t.a, t.b, t.c].every((p) => Math.abs(depth(p) - wall.thickness) < 1e-6))
    return own.length > 0 ? [{ materialId, triangles: own }] : []
  }

  // all a wall can end under
  const above = `${tagsOf(model.levels)};${tagsOf(model.roofs)};${tagsOf(model.roofPlanes)}`
  for (const wall of byId(model.walls)) {
    const level = levelOf(wall.levelId, wall.id)
    if (!level) continue
    const openings = cutsByWall.get(wall.id) ?? []
    const extent = extents.get(wall.id) ?? nominalExtent(wall)
    const about = `${wall.topProfile && wall.topProfile.kind !== 'FLAT' ? above : tagOf(level)}|${JSON.stringify(extent)}|${JSON.stringify(openings)}`
    const { wt, r } = keptFor(wall, 'wall', about, () => {
      const plumb = wallTopFunction(wall, level, roofs, physicalSpan(extent), planesSurface)
      const top = wall.leanDeg ? { ...plumb, top: leaningTop(wall, plumb.top) } : plumb
      return { wt: top, r: compileWall({ wall, level, openings, top: top.top, topBreaks: top.breaks, extent }) }
    })
    diagnostics.push(...wt.diagnostics)
    diagnostics.push(...r.diagnostics)
    if (r.wallTriangles.length === 0) continue
    // 1434: at a corner the end of one wall lies in the face of the other, and is finished as that face is. It stays a
    // part of the wall's own closed solid; a mesh of its own only says what it is made of.
    const ends = wall.kind === 'EXTERIOR' ? [...cornerFinishes(wall, r.frame, r.wallTriangles), ...roomFace(wall, r.frame, r.wallTriangles)] : []
    const finished = new Set(ends.flatMap((e) => e.triangles))
    const plain: FacePart[] = [{ materialId: materialOf(wall), triangles: finished.size > 0 ? r.wallTriangles.filter((t) => !finished.has(t)) : r.wallTriangles }, ...ends]
    const finishes = (regionsByWall.get(wall.id) ?? []).filter(inFace).sort((x, y) => (x.layer ?? 0) - (y.layer ?? 0))
    const faces = finishes.length === 0 ? plain : keptFor(wall, 'faces', `${about}|${tagsOf(finishes)}|${materialOf(wall)}|${ends.map((e) => `${e.materialId}*${tagsOf(e.triangles)}`).join(';')}`, () => facesFinished(plain, model, finishes, extent))
    for (const e of faces) {
      meshes.push({
        objectId: wall.id,
        objectKind: 'wall',
        part: 'WALL',
        levelId: wall.levelId,
        solidId: wall.id,
        structural: true,
        materialId: e.materialId,
        ...(e.surfaceRegionId !== undefined ? { surfaceRegionId: e.surfaceRegionId } : {}),
        triangles: e.triangles,
      })
    }
    for (const o of openings) {
      const primary = primaryWallOf.get(o.id) === wall.id
      const reveal = r.reveals.get(o.id)
      if (!reveal) {
        if (primary && (windowByOpening.has(o.id) || doorByOpening.has(o.id))) {
          diagnostics.push({ code: 'FILL_WITHOUT_OPENING', severity: 'WARNING', message: `the fill of opening ${o.id} was skipped because the opening was not cut`, objectId: o.id })
        }
        continue
      }
      meshes.push({
        objectId: o.id,
        objectKind: 'opening',
        part: 'WALL_REVEAL',
        levelId: wall.levelId,
        solidId: wall.id,
        hostWallId: wall.id,
        openingId: o.id,
        structural: true,
        materialId: materialOf(wall),
        triangles: reveal,
      })
      // v3.55.4: the reveal lined in the finish of the face it opens through, outside and inside its frame — for a
      // joinery module (the delivery rules' fills), so the sealed models keep their bytes
      const fill = primary ? (windowByOpening.get(o.id) ?? doorByOpening.get(o.id)) : undefined
      if (fill?.module) {
        for (const lining of revealLinings(wall, level, o, regionsByWall.get(wall.id) ?? [], { c0: fill.frameInset, c1: fill.frameInset + fill.frameDepth })) {
          meshes.push({
            objectId: lining.region.id,
            objectKind: 'surfaceRegion',
            part: 'SURFACE_REGION',
            levelId: wall.levelId,
            solidId: `${lining.region.id}:reveal:${o.id}`,
            hostWallId: wall.id,
            structural: false,
            materialId: lining.region.materialId,
            triangles: lining.triangles,
          })
        }
      }
      // Fills sit in the host wall's leaf only.
      if (!primary) continue
      const win = windowByOpening.get(o.id)
      if (win) {
        const span = fillSpans.get(o.id) ?? o
        for (const piece of keptFor(win, 'fill', `${tagOf(wall)}|${tagOf(level)}|${JSON.stringify(span)}`, () => compileWindowFill(win, span, r.frame))) {
          meshes.push({
            objectId: win.id,
            objectKind: 'window',
            part: piece.part,
            levelId: wall.levelId,
            solidId: piece.motion ? `${win.id}:${piece.part}:${piece.motion.group}` : `${win.id}:${piece.part}`,
            hostWallId: wall.id,
            openingId: o.id,
            structural: false,
            materialId: frameOf(win, piece.part) ?? materialOf(win),
            triangles: piece.triangles,
            ...(piece.motion ? { motion: piece.motion } : {}),
          })
        }
      }
      const door = doorByOpening.get(o.id)
      if (door) {
        const span = fillSpans.get(o.id) ?? o
        for (const piece of keptFor(door, 'fill', `${tagOf(wall)}|${tagOf(level)}|${JSON.stringify(span)}`, () => compileDoorFill(door, span, r.frame).pieces)) {
          meshes.push({
            objectId: door.id,
            objectKind: 'door',
            part: piece.part,
            levelId: wall.levelId,
            solidId: piece.motion ? `${door.id}:${piece.part}:${piece.motion.group}` : `${door.id}:${piece.part}`,
            hostWallId: wall.id,
            openingId: o.id,
            structural: false,
            materialId: frameOf(door, piece.part) ?? materialOf(door),
            triangles: piece.triangles,
            ...(piece.motion ? { motion: piece.motion } : {}),
          })
        }
      }
    }
    // Finish regions on this wall's faces: skins clipped to the wall's real material (its top, its cut openings).
    for (const region of regionsByWall.get(wall.id) ?? []) {
      if (inFace(region)) continue
      const cuts = openings.filter((o) => r.cutOpeningIds.includes(o.id))
      const tris = keptFor(region, 'region', `${tagOf(wall)}|${about}`, () => compileSurfaceRegion(region, wall, level, { top: wt.top, topBreaks: wt.breaks, openings: cuts, extent }))
      if (tris.length === 0) continue
      meshes.push({
        objectId: region.id,
        objectKind: 'surfaceRegion',
        part: 'SURFACE_REGION',
        levelId: wall.levelId,
        solidId: region.id,
        hostWallId: wall.id,
        structural: false,
        materialId: region.materialId,
        triangles: tris,
      })
    }
  }

  // Linear solids: world-space members, compiled on their own rather than as
  // part of a host, because a member often runs past the wall it names.
  for (const solid of byId(model.linearSolids)) {
    const level = levelOf(solid.levelId, solid.id)
    if (!level) continue
    const tris = keptFor(solid, 'solid', '', () => compileLinearSolid(solid))
    if (tris.length === 0) {
      diagnostics.push({ code: 'LINEAR_SOLID_DEGENERATE', severity: 'ERROR', message: `linear solid ${solid.id}: its ends coincide, so there is nothing to extrude`, objectId: solid.id })
      continue
    }
    // boards under it: its underside is theirs
    const under = solid.soffitMaterialId ? tris.filter(facesDown) : []
    const own = under.length > 0 ? tris.filter((t) => !facesDown(t)) : tris
    for (const [materialId, triangles] of [[solid.materialId, own], [solid.soffitMaterialId, under]] as const) if (materialId && triangles.length > 0) meshes.push({
      objectId: solid.id,
      objectKind: 'linearSolid',
      part: 'LINEAR_SOLID',
      levelId: solid.levelId,
      solidId: solid.id,
      ...(solid.hostId !== undefined ? { hostWallId: model.walls.some((w) => w.id === solid.hostId) ? solid.hostId : undefined } : {}),
      // A member whose role is a column, a post, a beam, … is structure; an unclassified facade member is not.
      structural: solid.role !== undefined && STRUCTURAL_MEMBER_ROLES.includes(solid.role),
      materialId,
      triangles,
    })
  }

  for (const slab of byId(model.slabs)) {
    const level = levelOf(slab.levelId, slab.id)
    if (!level) continue
    const tris = keptFor(slab, 'solid', `${tagOf(level)}`, () => compileSlab(slab, level))
    if (!tris) {
      diagnostics.push({ code: 'POLYGON_NOT_TRIANGULATED', severity: 'ERROR', message: `slab ${slab.id}: polygon could not be triangulated`, objectId: slab.id })
      continue
    }
    meshes.push({ objectId: slab.id, objectKind: 'slab', part: 'SLAB', levelId: slab.levelId, solidId: slab.id, structural: true, materialId: materialOf(slab), triangles: tris })
  }

  const roofOpeningsByRoof = new Map<string, typeof model.roofOpenings>()
  for (const o of byId(model.roofOpenings)) roofOpeningsByRoof.set(o.roofId, [...(roofOpeningsByRoof.get(o.roofId) ?? []), o])
  const rooflightByOpening = new Map(model.rooflights.map((r) => [r.roofOpeningId, r]))
  for (const [id, { roof, geometry }] of [...roofs.entries()].sort(([a], [b]) => (a < b ? -1 : 1))) {
    const level = levels.get(roof.levelId)!
    const openings = roofOpeningsByRoof.get(id) ?? []
    const r = keptFor(roof, 'roof', `${tagOf(level)}|${tagsOf(openings)}`, () => compileRoofTriangles(roof, level, openings))
    meshes.push({ objectId: id, objectKind: 'roof', part: 'ROOF', levelId: roof.levelId, solidId: id, structural: true, materialId: materialOf(roof), triangles: r.triangles })
    // v3.60.0: the roof's module, laid from the same geometry: its rafters, its battens, its sheet metal — the roof's
    // own parts (they hide, isolate and answer with it), never structural solids of the closure audit
    if (roof.assembly) {
      const built = keptFor(roof, 'module', `${tagOf(level)}|${tagsOf(openings)}`, () => compileRoofAssembly(roof, geometry, openings))
      for (const [part, tag, tris] of [['ROOF_RAFTER', 'rafters', built.rafters], ['ROOF_BATTEN', 'battens', built.battens], ['ROOF_FLASHING', 'flashing', built.flashing]] as const) {
        if (tris.length > 0) meshes.push({ objectId: id, objectKind: 'roof', part, levelId: roof.levelId, solidId: `${id}:${tag}`, structural: false, materialId: materialOf(roof), triangles: tris })
      }
    }
    for (const trim of r.trims) {
      // A1: a verge's cap is covering — the roof's own part, as a solid of its own (its solid id is the cap's).
      const part = trim.kind === 'VERGE_CAP' ? 'ROOF' : 'ROOF_TRIM'
      // v3.55.5: a fascia band with a soffit — its downward faces (a canopy's underside) drawn in the soffit's finish
      const soffit = trim.kind === 'FASCIA' ? roof.edgeMembers?.fascia?.soffitMaterialId : undefined
      const under = soffit ? trim.triangles.filter(facesDown) : []
      meshes.push({ objectId: id, objectKind: 'roof', part, levelId: roof.levelId, solidId: trim.id, structural: true, materialId: trim.materialId ?? materialOf(roof), triangles: soffit ? trim.triangles.filter((t) => !facesDown(t)) : trim.triangles })
      if (soffit && under.length > 0) meshes.push({ objectId: id, objectKind: 'roof', part, levelId: roof.levelId, solidId: trim.id, structural: true, materialId: soffit, triangles: under })
    }
    for (const o of openings) {
      const reveal = r.reveals.get(o.id)
      if (!reveal) {
        diagnostics.push({ code: 'ROOF_OPENING_NOT_CUT', severity: 'ERROR', message: `roof opening ${o.id} was not cut through roof ${id}`, objectId: o.id })
        continue
      }
      meshes.push({ objectId: o.id, objectKind: 'roofOpening', part: 'ROOF_REVEAL', levelId: roof.levelId, solidId: id, hostRoofId: id, openingId: o.id, structural: true, materialId: materialOf(roof), triangles: reveal })
      const rl = rooflightByOpening.get(o.id)
      if (rl) {
        const room = collarRoomOf(o)
        for (const piece of keptFor(rl, 'fill', `${tagOf(roof)}|${tagOf(level)}|${tagOf(o)}|${room}`, () => compileRooflightFill(rl, o, geometry, roof, room))) {
          meshes.push({ objectId: rl.id, objectKind: 'rooflight', part: piece.part, levelId: roof.levelId, solidId: piece.motion ? `${rl.id}:${piece.part}:${piece.motion.group}` : `${rl.id}:${piece.part}`, hostRoofId: id, openingId: o.id, structural: false, materialId: piece.part === 'ROOF_TRIM' ? materialOf(roof) : (frameOf(rl, piece.part) ?? materialOf(rl)), triangles: piece.triangles, ...(piece.motion ? { motion: piece.motion } : {}) })
        }
      }
    }
  }

  for (const b of byId(model.balconies)) {
    const level = levelOf(b.levelId, b.id)
    if (!level) continue
    if (b.soffitMaterialId) {
      const parts = keptFor(b, 'parts', `${tagOf(level)}`, () => compileBalconyParts(b, level))
      meshes.push({ objectId: b.id, objectKind: 'balcony', part: 'BALCONY', levelId: b.levelId, solidId: b.id, structural: true, materialId: materialOf(b), triangles: parts.slab })
      meshes.push({ objectId: b.id, objectKind: 'balcony', part: 'BALCONY', levelId: b.levelId, solidId: b.id, structural: true, materialId: b.soffitMaterialId, triangles: parts.soffit })
    } else meshes.push({ objectId: b.id, objectKind: 'balcony', part: 'BALCONY', levelId: b.levelId, solidId: b.id, structural: true, materialId: materialOf(b), triangles: keptFor(b, 'solid', `${tagOf(level)}`, () => compileBalcony(b, level)) })
  }

  for (const r of byId(model.railings)) {
    const level = levelOf(r.levelId, r.id)
    if (!level) continue
    for (const piece of keptFor(r, 'solid', `${tagOf(level)}`, () => compileRailing(r, level))) {
      meshes.push({ objectId: r.id, objectKind: 'railing', part: piece.part, levelId: r.levelId, solidId: `${r.id}:${piece.part}`, structural: false, materialId: materialOf(r), triangles: piece.triangles })
    }
  }

  for (const t of byId(model.terraces)) {
    const level = levelOf(t.levelId, t.id)
    if (!level) continue
    const tris = keptFor(t, 'solid', `${tagOf(level)}`, () => compileTerrace(t, level))
    if (!tris) {
      diagnostics.push({ code: 'POLYGON_NOT_TRIANGULATED', severity: 'ERROR', message: `terrace ${t.id}: polygon could not be triangulated`, objectId: t.id })
      continue
    }
    // v3.56.0 (OWNER audit A2: the base showed two colours where the paved terrace's edge met the slab's): under a
    // paving laid as pieces, the platform is the bedding of the house's own base — it takes the ground slab's
    // material, so the exposed side of the base is one colour all the way round. The slabs keep the paving's; a
    // deck's platform keeps the deck's (its edge is a fascia of boards).
    // v3.60.0 (OWNER on APK 1377: "taras wygląda jak gruby blok paru warstw desek"): so does the platform under a
    // FINISHED deck (one with a border board): the boards are the deck, 4.5 cm of them, and what carries them is the
    // base. A deck laid to the edge without a border keeps its own platform, as before.
    const baseSlab = t.cover?.kind === 'SLABS' || t.cover?.border !== undefined ? model.slabs.find((sl) => sl.levelId === t.levelId && sl.materialId !== undefined) : undefined
    meshes.push({ objectId: t.id, objectKind: 'terrace', part: 'TERRACE', levelId: t.levelId, solidId: t.id, structural: true, materialId: baseSlab ? materialOf(baseSlab) : materialOf(t), triangles: tris })
    // v3.55.4: the covering, piece by piece (boards or slabs), on the platform
    const cover = keptFor(t, 'cover', `${tagOf(level)}`, () => compileTerraceCover(t, level))
    if (cover.length > 0) meshes.push({ objectId: t.id, objectKind: 'terrace', part: 'TERRACE_COVER', levelId: t.levelId, solidId: `${t.id}:cover`, structural: false, materialId: materialOf(t), triangles: cover })
  }

  for (const c of byId(model.chimneys)) {
    const level = levelOf(c.levelId, c.id)
    if (!level) continue
    meshes.push({ objectId: c.id, objectKind: 'chimney', part: 'CHIMNEY', levelId: c.levelId, solidId: c.id, structural: true, materialId: materialOf(c), triangles: keptFor(c, 'solid', `${tagOf(level)}`, () => compileChimney(c, level)) })
  }

  for (const room of byId(model.rooms)) {
    const level = levelOf(room.levelId, room.id)
    if (!level) continue
    const tris = keptFor(room, 'solid', `${tagOf(level)}`, () => compileRoomFloor(room, level))
    if (!tris) {
      diagnostics.push({ code: 'POLYGON_NOT_TRIANGULATED', severity: 'ERROR', message: `room ${room.id}: polygon could not be triangulated`, objectId: room.id })
      continue
    }
    meshes.push({ objectId: room.id, objectKind: 'room', part: 'ROOM_FLOOR', levelId: room.levelId, solidId: room.id, structural: false, triangles: tris })
  }

  for (const s of byId(model.stairs)) {
    const level = levelOf(s.levelId, s.id)
    if (!level) continue
    if (s.kind === 'FLIGHTS') {
      const to = levelOf(s.toLevelId, s.id)
      if (!to) continue
      const r = keptFor(s, 'solid', `${tagOf(level)}|${tagOf(to)}`, () => compileStair(s, level, to))
      if (!r.ok) {
        diagnostics.push({ code: 'STAIR_NOT_LAID_OUT', severity: 'ERROR', message: `stair ${s.id} could not be laid out: ${r.issues.join('; ')}`, objectId: s.id })
        continue
      }
      meshes.push({ objectId: s.id, objectKind: 'stair', part: 'STAIR_STEP', levelId: s.levelId, solidId: s.id, structural: true, materialId: materialOf(s), triangles: r.triangles })
      // v3.55.8: its balustrade, when the model states one
      const bal = keptFor(s, 'balustrade', `${tagOf(level)}|${tagOf(to)}`, () => compileStairBalustrade(s, level, to))
      if (bal.posts.length > 0) meshes.push({ objectId: s.id, objectKind: 'stair', part: 'RAILING_POST', levelId: s.levelId, solidId: `${s.id}:balustrade-posts`, structural: false, triangles: bal.posts })
      if (bal.rails.length > 0) meshes.push({ objectId: s.id, objectKind: 'stair', part: 'RAILING_RAIL', levelId: s.levelId, solidId: `${s.id}:balustrade-rail`, structural: false, triangles: bal.rails })
      continue
    }
    meshes.push({ objectId: s.id, objectKind: 'stair', part: 'STAIR_PLACEHOLDER', levelId: s.levelId, solidId: s.id, structural: false, triangles: compileStairPlaceholder(s, level) })
  }

  // --- schema 1.6.0 primitives ---------------------------------------------
  const rooflightByPlaneOpening = new Map(model.rooflights.map((r) => [r.roofOpeningId, r]))
  // Stage R: a roof of planes held together by a ROOF assembly is ONE roof — its planes, and the members of its module,
  // answer with the assembly's id (hidden, picked and isolated as one); each plane stays a solid of its own
  const roofOfPlane = new Map<string, string>()
  // Stage H7: a dormer the roof holds (its `dormerIds`) is the roof's insert — its own small roof's planes answer with the
  // host roof's id too, so the roof stays ONE roof (hidden, picked and isolated as one, with its dormers)
  const dormerPlanesOf = (a: { dormerIds: readonly string[] }): string[] =>
    a.dormerIds.flatMap((id) => {
      const d = model.assemblies.find((x) => x.id === id)
      const local = d && d.kind === 'DORMER' && d.localRoofAssemblyId ? model.assemblies.find((x) => x.id === d.localRoofAssemblyId) : undefined
      return local && local.kind === 'ROOF' ? local.planeIds : []
    })
  // v1423: a dormer cut in a roof's slope is that roof's whether or not the roof's record lists it, as a stack through it is:
  // its joints, its tiles and its module must not depend on who wrote the record
  const dormersOf = (a: { dormerIds: readonly string[]; planeIds: readonly string[] }): { dormerIds: string[] } => ({
    dormerIds: [...a.dormerIds, ...byId(model.assemblies).filter((d) => d.kind === 'DORMER' && !a.dormerIds.includes(d.id) && d.hostPlaneIds.some((p) => a.planeIds.includes(p))).map((d) => d.id)],
  })
  for (const a of model.assemblies) if (a.kind === 'ROOF') for (const id of dormerPlanesOf(dormersOf(a))) if (!roofOfPlane.has(id)) roofOfPlane.set(id, a.id)
  const heldDormerRoofs = new Set(model.assemblies.flatMap((a) => (a.kind === 'ROOF' ? dormersOf(a).dormerIds : [])).flatMap((id) => { const d = model.assemblies.find((x) => x.id === id); return d && d.kind === 'DORMER' && d.localRoofAssemblyId ? [d.localRoofAssemblyId] : [] }))
  for (const a of model.assemblies) if (a.kind === 'ROOF') for (const id of a.planeIds) if (!roofOfPlane.has(id)) roofOfPlane.set(id, a.id)
  for (const plane of byId(model.roofPlanes)) {
    const level = levelOf(plane.levelId, plane.id)
    if (!level) continue
    const openings = byId(model.roofOpenings.filter((o) => o.roofId === plane.id))
    const r = keptFor(plane, 'solid', tagsOf(openings), () => compileRoofPlane(plane, openings))
    if (r.triangles.length === 0) {
      diagnostics.push({ code: 'ROOF_PLANE_NOT_TRIANGULATED', severity: 'ERROR', message: `roof plane ${plane.id}: its region could not be tessellated`, objectId: plane.id })
      continue
    }
    const owner = roofOfPlane.get(plane.id)
    const under = plane.soffitMaterialId ? r.triangles.filter((t) => facing(t).y < -0.08) : []
    const over = under.length > 0 ? r.triangles.filter((t) => !under.includes(t)) : r.triangles
    for (const [materialId, triangles] of [[materialOf(plane), over], [plane.soffitMaterialId, under]] as const) if (materialId && triangles.length > 0) meshes.push({ objectId: owner ?? plane.id, objectKind: owner ? 'roof' : 'roofPlane', part: 'ROOF_PLANE', levelId: plane.levelId, solidId: plane.id, structural: true, materialId, triangles })
    for (const o of openings) {
      const reveal = r.reveals.get(o.id)
      if (!reveal) {
        diagnostics.push({ code: 'ROOF_OPENING_NOT_CUT', severity: 'ERROR', message: `roof opening ${o.id} was not cut through roof plane ${plane.id}`, objectId: o.id })
        continue
      }
      meshes.push({ objectId: o.id, objectKind: 'roofOpening', part: 'ROOF_REVEAL', levelId: plane.levelId, solidId: plane.id, hostRoofId: plane.id, openingId: o.id, structural: true, materialId: materialOf(plane), triangles: reveal })
      const rl = rooflightByPlaneOpening.get(o.id)
      if (rl) {
        const room = collarRoomOf(o)
        for (const piece of keptFor(rl, 'fill', `${tagOf(plane)}|${tagOf(o)}|${room}`, () => compileRooflightFill(rl, o, planeAsRoofGeometry(plane), PLANE_ROOF_STANDIN, room))) {
          meshes.push({ objectId: rl.id, objectKind: 'rooflight', part: piece.part, levelId: plane.levelId, solidId: piece.motion ? `${rl.id}:${piece.part}:${piece.motion.group}` : `${rl.id}:${piece.part}`, hostRoofId: plane.id, openingId: o.id, structural: false, materialId: piece.part === 'ROOF_TRIM' ? materialOf(plane) : (frameOf(rl, piece.part) ?? materialOf(rl)), triangles: piece.triangles, ...(piece.motion ? { motion: piece.motion } : {}) })
        }
      }
    }
  }
  // Stage R: the module of a roof of planes, laid plane by plane (`compilePlaneRoofAssembly`): the roof's own parts
  for (const a of byId(model.assemblies)) {
    if (a.kind !== 'ROOF' || !a.module) continue
    // Stage H7: a dormer's own roof held by a host roof is laid with the host's module, never twice
    if (heldDormerRoofs.has(a.id)) continue
    const dormerPlanes = dormerPlanesOf(dormersOf(a))
    // Stage H7: with its dormers' own planes (their battens and rafters, valley sheets where they die into the slope)
    const planes = [...a.planeIds, ...dormerPlanes].map((id) => planeById.get(id)).filter((p): p is RoofPlane => p !== undefined)
    if (planes.length === 0) continue
    const edgeIds = new Set(a.edgeIds)
    const planeIds = new Set(planes.map((p) => p.id))
    const built = compilePlaneRoofAssembly({
      planes,
      edges: model.roofEdges.filter((e) => edgeIds.has(e.id) || e.planeIds.every((id) => planeIds.has(id))),
      module: dormerPlanes.length > 0 && !a.module.valley ? { ...a.module, valley: { ...ROOF_VALLEY_FLASHING } } : a.module,
      openings: model.roofOpenings.filter((o) => planeIds.has(o.roofId)),
      // every stack whose middle stands on one of the roof's planes and whose top stands above it there — a chimney a
      // reader added later is the roof's insert as surely as one the roof's record lists
      stacks: model.chimneys.filter((c) => stackThrough(c, planes, levels.get(c.levelId)?.elevation ?? 0)).map((c) => c.footprint),
      // v1423: each dormer as its hole, its planes and its front's lowest opening: its joints are laid from these alone
      dormers: dormersOf(a).dormerIds.flatMap((id) => {
        const d = model.assemblies.find((x) => x.id === id)
        if (!d || d.kind !== 'DORMER') return []
        const host = planeById.get(d.hostPlaneIds[0])
        const own = dormerPlanesOf({ dormerIds: [id] }).map((x) => planeById.get(x)).filter((p): p is RoofPlane => p !== undefined)
        if (!host || own.length === 0 || d.footprintOnRoof.length < 4) return []
        const ids = new Set(own.map((p) => p.id))
        const sills = model.openings.flatMap((o) => { const w = d.wallIds.includes(o.wallId) ? model.walls.find((x) => x.id === o.wallId) : undefined; return w ? [(levels.get(w.levelId)?.elevation ?? 0) + (w.baseOffset ?? 0) + o.sill] : [] })
        return [{ outline: d.footprintOnRoof, host, planes: own, edges: model.roofEdges.filter((e) => e.planeIds.length === 1 && ids.has(e.planeIds[0])), ...(sills.length > 0 ? { sillY: Math.min(...sills) } : {}) }]
      }),
    })
    const levelId = planes[0].levelId
    const material = materialOf(planes[0])
    for (const [part, tag, tris] of [['ROOF_RAFTER', 'rafters', built.rafters], ['ROOF_BATTEN', 'battens', built.battens], ['ROOF_FLASHING', 'flashing', built.flashing]] as const) {
      if (tris.length > 0) meshes.push({ objectId: a.id, objectKind: 'roof', part, levelId, solidId: `${a.id}:${tag}`, structural: false, materialId: material, triangles: tris })
    }
  }
  for (const panel of byId(model.wallPanels)) {
    if (!levelOf(panel.levelId, panel.id)) continue
    if (panel.liningMaterialId) {
      const parts = keptFor(panel, 'parts', '', () => compileWallPanelParts(panel))
      meshes.push({ objectId: panel.id, objectKind: 'wallPanel', part: 'WALL_PANEL', levelId: panel.levelId, solidId: panel.id, structural: true, materialId: materialOf(panel), triangles: parts.main })
      meshes.push({ objectId: panel.id, objectKind: 'wallPanel', part: 'WALL_PANEL', levelId: panel.levelId, solidId: panel.id, structural: true, materialId: panel.liningMaterialId, triangles: parts.lining })
    } else meshes.push({ objectId: panel.id, objectKind: 'wallPanel', part: 'WALL_PANEL', levelId: panel.levelId, solidId: panel.id, structural: true, materialId: materialOf(panel), triangles: keptFor(panel, 'solid', '', () => compileWallPanel(panel)) })
  }
  for (const p of byId(model.platforms)) {
    const level = levelOf(p.levelId, p.id)
    if (!level) continue
    const tris = compilePlatform(p, level)
    if (!tris) {
      diagnostics.push({ code: 'PLATFORM_NOT_TRIANGULATED', severity: 'ERROR', message: `platform ${p.id}: polygon could not be triangulated`, objectId: p.id })
      continue
    }
    meshes.push({ objectId: p.id, objectKind: 'platform', part: 'PLATFORM', levelId: p.levelId, solidId: p.id, structural: true, materialId: materialOf(p), triangles: tris })
  }
  for (const s of byId(model.stepRuns)) {
    const level = levelOf(s.levelId, s.id)
    if (!level) continue
    const tris = compileStepRun(s, level)
    if (tris.length === 0) {
      diagnostics.push({ code: 'STEP_RUN_NOT_COMPILED', severity: 'ERROR', message: `step run ${s.id}: its profile could not be triangulated`, objectId: s.id })
      continue
    }
    meshes.push({ objectId: s.id, objectKind: 'stepRun', part: 'STEP_RUN', levelId: s.levelId, solidId: s.id, structural: true, materialId: materialOf(s), triangles: tris })
  }
  for (const a of byId(model.assemblies)) {
    if (a.kind !== 'UNKNOWN') continue
    const tris = compileUnknownAssembly(a)
    if (tris.length === 0) {
      diagnostics.push({ code: 'UNKNOWN_ASSEMBLY_NOT_RENDERED', severity: 'WARNING', message: `unknown assembly ${a.id} carries no observed plane or segment; it is recorded, not drawn`, objectId: a.id })
      continue
    }
    meshes.push({ objectId: a.id, objectKind: 'assembly', part: 'UNKNOWN_ASSEMBLY', solidId: a.id, structural: false, triangles: tris })
  }

  // a stack standing aslant leaves four corners of its square hole open: they are roof
  for (const c of byId(model.chimneys)) {
    const hole = c.turned ? model.roofOpenings.find((o) => o.throughId === c.id) : undefined
    const like = hole && meshes.find((x) => (x.part === 'ROOF' || x.part === 'ROOF_PLANE') && x.solidId === hole.roofId)
    if (!hole || !like) continue
    const plane = model.roofPlanes.find((q) => q.id === hole.roofId)
    const g = roofs.get(hole.roofId)?.geometry
    const over = plane ? (x: number, z: number) => roofPlaneTopAt(plane, x, z) : g && ((x: number, z: number) => g.topAt(x, z))
    const under = plane ? (x: number, z: number) => roofPlaneTopAt(plane, x, z) - roofPlaneDrop(plane) : g && ((x: number, z: number) => g.undersideAt(x, z))
    if (over && under) besideStack(c, hole.footprint, over, under).forEach((triangles, i) => meshes.push({ ...like, solidId: `${c.id}:beside:${i}`, triangles }))
  }

  // 1435: colour last, when everything stands
  const finished = coloured(leaned(meshes, model), model)
  let triangleCount = 0
  const objects = new Set<string>()
  for (const m of finished) {
    triangleCount += m.triangles.length
    objects.add(m.objectId)
  }
  // the box round all of it is for whoever asks: while a house is edited nobody does
  let box: Bounds | null | undefined
  return {
    modelId: model.id,
    meshes: finished,
    diagnostics,
    get bounds(): Bounds | null {
      if (box === undefined) {
        box = null
        for (const m of finished) box = boundsOfTriangles(m.triangles, box ?? undefined)
      }
      return box
    },
    stats: { triangleCount, meshCount: finished.length, objectCount: objects.size },
  }
}

/** Whether a triangle is part of an underside. */
function facesDown(t: Triangle): boolean {
  const ux = t.b.x - t.a.x, uy = t.b.y - t.a.y, uz = t.b.z - t.a.z
  const vx = t.c.x - t.a.x, vy = t.c.y - t.a.y, vz = t.c.z - t.a.z
  const nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx
  return ny < -0.9 * Math.hypot(nx, ny, nz)
}

/** Stage R: does a chimney stand through one of these planes (its middle on the plane, its top above it there)? */
function stackThrough(c: { footprint: { minX: number; maxX: number; minZ: number; maxZ: number }; height: number; baseOffset: number; levelId: string }, planes: readonly RoofPlane[], elevation = 0): boolean {
  const q = { x: (c.footprint.minX + c.footprint.maxX) / 2, z: (c.footprint.minZ + c.footprint.maxZ) / 2 }
  return planes.some((p) => (pointInPolygonStrict(q, p.boundary) || pointOnPolygonBoundary(q, p.boundary, 1e-9)) && elevation + c.baseOffset + c.height > roofPlaneTopAt(p, q.x, q.z))
}

/** A legacy roof shape the rooflight compiler can read for a plane: only a VERTICAL cut is taken on planes, for which it reads no roof field. */
const PLANE_ROOF_STANDIN = { kind: 'FLAT', footprint: { minX: 0, maxX: 1, minZ: 0, maxZ: 1 }, ridgeAxis: 'X', pitchDeg: 0, thickness: 1 } as unknown as Roof

/** A roof plane seen through the RoofGeometry interface the rooflight compiler reads (top, underside, drop). */
function planeAsRoofGeometry(plane: RoofPlane): RoofGeometry {
  const drop = roofPlaneDrop(plane)
  return {
    kind: plane.pitchDeg === 0 ? 'FLAT' : 'GABLE',
    eaveY: plane.datum.y,
    ridgeY: plane.datum.y,
    slope: Math.tan((plane.pitchDeg * Math.PI) / 180),
    pitchDeg: plane.pitchDeg,
    verticalDrop: drop,
    covered: { minX: -Infinity, maxX: Infinity, minZ: -Infinity, maxZ: Infinity },
    covers: () => true,
    topAt: (x, z) => roofPlaneTopAt(plane, x, z),
    undersideAt: (x, z) => roofPlaneTopAt(plane, x, z) - drop,
    creaseLines: [],
    plate: { minX: -Infinity, maxX: Infinity, minZ: -Infinity, maxZ: Infinity },
    memberStrips: [],
  }
}

/** All triangles of one closed solid (e.g. a wall with its reveals). */
export const solidTriangles = (scene: CompiledScene, solidId: string) =>
  scene.meshes.filter((m) => m.solidId === solidId).flatMap((m) => m.triangles)

/** All triangles owned by one semantic object. */
export const objectTriangles = (scene: CompiledScene, objectId: string) =>
  scene.meshes.filter((m) => m.objectId === objectId).flatMap((m) => m.triangles)
