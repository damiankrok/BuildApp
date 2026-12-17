/**
 * Stage R (v3.62.0; OWNER on APK 1381: "oba dachy powinny być połączone w jedno — to nie są dwa osobne dachy
 * dwuspadowe, tylko złożony dach … i gdy daję «zdejmij dach», nie znika cały dach"): a delivered rule that JOINS a
 * house's pitched roofs where one runs into another, and states the result as ONE roof.
 *
 * A model may hold a legacy gable (`roofs`, a rectangle) and, beside it, a wing's gable stated as two planes whose
 * ridge ends on the gable's eave line — "the planes stop at the party line", in the air over the main slope. A real
 * T or L junction is built otherwise: the wing's planes run on over the main slope and are cut where the two top
 * surfaces meet, along two VALLEYS; the main slope is cut away under the wing; the wing's ridge runs on to where it
 * meets the main roof (the main ridge when the two ridges stand level). That is exactly what the roof-system solver
 * computes (`solveRoofSystem`, the massing's solver: upper envelope of the regions' surfaces, the run-on, the
 * creases); nothing here re-derives it.
 *
 * The rule recovers each roof's REGION from the model (a legacy gable's footprint and heights; a pair of planes that
 * make one gable over a rectangle), lets the solver decide which pairs join, and where one does, replaces the legacy
 * gable and the wing's planes by the solver's planes and edges, held together by a ROOF assembly under the legacy
 * gable's id — one roof, which the viewer hides, picks and isolates as one, and which carries the legacy roof's module.
 * The walls that followed either roof follow the joined planes. A model in which nothing joins is returned as it is.
 *
 * Refused (named, the model unchanged) where the planes could not hold the legacy roof exactly: eaves projecting past
 * the walls, edge members, a roof opening the joined planes would split, any other reference to the legacy roof, a
 * solver violation, or a result that does not validate.
 */
import type { Vec2 } from './geometry-types.js'
import type { Evidence } from './evidence.js'
import type { Assembly, CanonicalBuildingModel, Roof, RoofEdge, RoofPlane, Wall } from './schema.js'
import { roofPlaneTopAt } from './roof-plane.js'
import { ROOF_VALLEY_FLASHING } from './joinery.js'
import { validateModel } from './validate.js'
import { polygonArea } from './geometry-types.js'
import { solveRoofSystem, type RoofRegion, type RoofSystemBox, type RoofSystemSolution, type SolvedPlane } from './roof-system.js'

export const ROOF_JOIN_VERSION = '1.0.0' as const

/** A wing's ridge read this close under the ridge it runs into (m) meets it (the analyzer's own `RIDGE_LEVEL_M`). */
export const ROOF_JOIN_RIDGE_LEVEL_M = 0.05

/**
 * The property of a NOTE constraint by which a reader states how a wing's roof meets another (`SET_ROOF_JOIN`): its
 * targets are the wing's planes and the other roof, its note starts with `STOP` (the wing's roof stops against the other
 * — a wall between them, an abutment) or `VALLEY`. Only `STOP` changes what the rule does: it keeps the two apart.
 */
export const ROOF_JOIN_PROPERTY = 'roofJoin'

/** Has a reader stated that the roof of these planes stops against `hostId` (never joined to it)? */
export function roofJoinStopped(model: CanonicalBuildingModel, wingPlaneIds: readonly string[], hostId: string): boolean {
  return model.constraints.some((c) => c.kind === 'NOTE' && c.property === ROOF_JOIN_PROPERTY && (c.note ?? '').startsWith('STOP') && c.targetIds.includes(hostId) && wingPlaneIds.some((id) => c.targetIds.includes(id)))
}

/** A gable stated as two planes, by any of its planes' ids (the pair a RIDGE joins), with its region; undefined otherwise. */
export function planeGableOf(model: CanonicalBuildingModel, planeId: string): { lowId: string; highId: string; region: RoofRegion } | undefined {
  const g = planeGables(model).find((x) => x.low.id === planeId || x.high.id === planeId)
  return g ? { lowId: g.low.id, highId: g.high.id, region: g.region } : undefined
}

/** A legacy gable's ridge height (world y), or undefined when it is not a pitched gable on a known level. */
export function legacyGableRidgeY(model: CanonicalBuildingModel, roofId: string): number | undefined {
  const r = model.roofs.find((x) => x.id === roofId)
  if (!r || r.kind !== 'GABLE' || r.pitchDeg <= 0) return undefined
  const level = model.levels.find((l) => l.id === r.levelId)
  if (!level) return undefined
  const f = r.footprint
  const half = r.ridgeAxis === 'Z' ? (f.maxX - f.minX) / 2 : (f.maxZ - f.minZ) / 2
  return level.elevation + r.eaveOffset + half * Math.tan((r.pitchDeg * Math.PI) / 180)
}

/**
 * A gable stated as two planes, its ridge restated at `ridgeY` with its eaves where they are: both planes take the pitch
 * that rises from the eaves to that ridge over half the span, their datum on the eave line, and every edge of the two
 * planes is put back on their surfaces. The walls under them follow by their own profile. Undefined where the planes are
 * not one gable or the pitch would not be a roof's (8–62°).
 */
export function restateGableRidge(model: CanonicalBuildingModel, planeId: string, ridgeY: number): CanonicalBuildingModel | undefined {
  const g = planeGables(model).find((x) => x.low.id === planeId || x.high.id === planeId)
  if (!g) return undefined
  const { rect, ridgeAxis, eaveY } = g.region
  const half = ridgeAxis === 'X' ? (rect.z1 - rect.z0) / 2 : (rect.x1 - rect.x0) / 2
  const pitch = Math.round(((Math.atan((ridgeY - eaveY) / half) * 180) / Math.PI) * 1e4) / 1e4
  if (!(pitch >= 8 && pitch <= 62)) return undefined
  const eaveDatum = (p: RoofPlane): RoofPlane['datum'] => {
    // the plane's eave corner: the lowest point of its rectangle
    const lowFirst = [...p.boundary].sort((a, b) => roofPlaneTopAt(p, a.x, a.z) - roofPlaneTopAt(p, b.x, b.z) || a.x - b.x || a.z - b.z)[0]
    return { x: round6(lowFirst.x), y: round6(eaveY), z: round6(lowFirst.z) }
  }
  const restated = new Map([g.low, g.high].map((p) => [p.id, { ...p, pitchDeg: pitch, datum: eaveDatum(p) }]))
  const roofPlanes = model.roofPlanes.map((p) => restated.get(p.id) ?? p)
  const roofEdges = model.roofEdges.map((e) => {
    const on = restated.get(e.planeIds[0])
    if (!on) return e
    return { ...e, start: { ...e.start, y: round6(roofPlaneTopAt(on, e.start.x, e.start.z)) }, end: { ...e.end, y: round6(roofPlaneTopAt(on, e.end.x, e.end.z)) } }
  })
  return { ...model, roofPlanes, roofEdges }
}

export type RoofJoinRecord = {
  /** The joined roof: a ROOF assembly under the legacy gable's id. */
  roofId: string
  /** The plane gables that run into it (their region names, from their planes' ids). */
  wings: string[]
  planeIds: string[]
  valleys: number
  why: string
  /** What the solver adjusted within its tolerances (a wing's eaves or ridge snapped to the roof it runs into). */
  adjustments: string[]
}
export type RoofJoinRefusal = { roofId: string; why: string }

type Gable = { region: RoofRegion; low: RoofPlane; high: RoofPlane; ridgeEdgeId: string }

const near = (a: number, b: number, eps = 1e-4): boolean => Math.abs(a - b) <= eps

/** The plan rectangle a polygon is, or undefined when it is not an axis-parallel rectangle. */
function rectOf(poly: readonly Vec2[]): RoofSystemBox | undefined {
  const xs = poly.map((p) => p.x)
  const zs = poly.map((p) => p.z)
  const box = { x0: Math.min(...xs), x1: Math.max(...xs), z0: Math.min(...zs), z1: Math.max(...zs) }
  const onCorner = poly.every((p) => (near(p.x, box.x0) || near(p.x, box.x1)) && (near(p.z, box.z0) || near(p.z, box.z1)))
  const corners = new Set(poly.map((p) => `${near(p.x, box.x0) ? 0 : 1}${near(p.z, box.z0) ? 0 : 1}`))
  return onCorner && corners.size === 4 && poly.length === 4 ? box : undefined
}

/**
 * A wing's gable stated as two planes: a RIDGE joins them, each is an axis-parallel rectangle falling away from the
 * ridge line they share, at one pitch, and the two make one rectangle. Its region: that rectangle, the eaves' and the
 * ridge's heights. Anything else (a hip, a plane cut at valleys already, a plane of a roof assembly) is not one.
 */
function planeGables(model: CanonicalBuildingModel): Gable[] {
  const grouped = new Set(model.assemblies.flatMap((a) => (a.kind === 'ROOF' ? a.planeIds : [])))
  const byId = new Map(model.roofPlanes.map((p) => [p.id, p]))
  const out: Gable[] = []
  for (const e of model.roofEdges) {
    if (e.kind !== 'RIDGE' || e.planeIds.length !== 2) continue
    const [a, b] = e.planeIds.map((id) => byId.get(id))
    if (!a || !b || grouped.has(a.id) || grouped.has(b.id) || a.pitchDeg <= 0 || !near(a.pitchDeg, b.pitchDeg, 0.01)) continue
    if (model.roofEdges.some((x) => x !== e && x.kind !== 'EAVE' && x.kind !== 'VERGE' && x.kind !== 'ABUTMENT' && (x.planeIds.includes(a.id) || x.planeIds.includes(b.id)))) continue
    const ra = rectOf(a.boundary)
    const rb = rectOf(b.boundary)
    if (!ra || !rb) continue
    // the two fall away from each other along one axis
    const alongX = near(Math.abs(a.downslope.x), 1, 1e-6) && near(a.downslope.z, 0, 1e-6) && near(b.downslope.x, -a.downslope.x, 1e-6) && near(b.downslope.z, 0, 1e-6)
    const alongZ = near(Math.abs(a.downslope.z), 1, 1e-6) && near(a.downslope.x, 0, 1e-6) && near(b.downslope.z, -a.downslope.z, 1e-6) && near(b.downslope.x, 0, 1e-6)
    if (!alongX && !alongZ) continue
    const rect = { x0: Math.min(ra.x0, rb.x0), x1: Math.max(ra.x1, rb.x1), z0: Math.min(ra.z0, rb.z0), z1: Math.max(ra.z1, rb.z1) }
    // one rectangle, split at its middle across the fall
    const [lo, hi] = (alongX ? a.downslope.x : a.downslope.z) < 0 ? [a, b] : [b, a]
    const rl = lo === a ? ra : rb
    const rh = hi === a ? ra : rb
    const mid = alongX ? (rect.x0 + rect.x1) / 2 : (rect.z0 + rect.z1) / 2
    const split = alongX ? near(rl.x1, mid, 1e-3) && near(rh.x0, mid, 1e-3) && near(rl.x0, rect.x0) && near(rh.x1, rect.x1) : near(rl.z1, mid, 1e-3) && near(rh.z0, mid, 1e-3) && near(rl.z0, rect.z0) && near(rh.z1, rect.z1)
    const same = alongX ? near(rl.z0, rh.z0) && near(rl.z1, rh.z1) : near(rl.x0, rh.x0) && near(rl.x1, rh.x1)
    if (!split || !same) continue
    const eaveLo = alongX ? roofPlaneTopAt(lo, rect.x0, rect.z0) : roofPlaneTopAt(lo, rect.x0, rect.z0)
    const eaveHi = alongX ? roofPlaneTopAt(hi, rect.x1, rect.z0) : roofPlaneTopAt(hi, rect.x0, rect.z1)
    const ridge = alongX ? roofPlaneTopAt(lo, mid, rect.z0) : roofPlaneTopAt(lo, rect.x0, mid)
    if (!near(eaveLo, eaveHi, 1e-3) || !near(ridge, alongX ? roofPlaneTopAt(hi, mid, rect.z0) : roofPlaneTopAt(hi, rect.x0, mid), 1e-3)) continue
    const name = commonStem(lo.id, hi.id)
    out.push({ region: { id: name, hostBodyId: name, rect, kind: 'GABLE', ridgeAxis: alongX ? 'Z' : 'X', eaveY: eaveLo, ridgeY: ridge, thicknessM: lo.thickness }, low: lo, high: hi, ridgeEdgeId: e.id })
  }
  return out
}

/** The name two planes of one roof share (`roof-attached-0-plane-low`, `…-high` → `roof-attached-0`). */
function commonStem(a: string, b: string): string {
  let k = 0
  while (k < a.length && k < b.length && a[k] === b[k]) k += 1
  const stem = a.slice(0, k).replace(/[-_]+$/, '').replace(/-plane$/, '')
  return stem.length > 0 ? stem : `${a}+${b}`
}

/** A legacy gable as a region: its footprint (no projecting eaves), its eaves at the walls and its ridge. */
function legacyRegion(model: CanonicalBuildingModel, r: Roof): RoofRegion | RoofJoinRefusal {
  if (r.kind !== 'GABLE' || r.pitchDeg <= 0) return { roofId: r.id, why: 'not a pitched gable' }
  if (r.overhang > 1e-9) return { roofId: r.id, why: `its eaves project ${r.overhang.toFixed(2)} m past the walls, where no wing's party line stops: the gable is kept whole` }
  if (r.edgeMembers) return { roofId: r.id, why: 'it carries edge members its planes would not: the gable is kept whole' }
  if (r.plateInset) return { roofId: r.id, why: 'its plate is inset from its footprint: the gable is kept whole' }
  const level = model.levels.find((l) => l.id === r.levelId)
  if (!level) return { roofId: r.id, why: 'its level is not in the model' }
  const f = r.footprint
  const eaveY = level.elevation + r.eaveOffset
  const half = r.ridgeAxis === 'Z' ? (f.maxX - f.minX) / 2 : (f.maxZ - f.minZ) / 2
  return { id: r.id, hostBodyId: r.id, rect: { x0: f.minX, x1: f.maxX, z0: f.minZ, z1: f.maxZ }, kind: 'GABLE', ridgeAxis: r.ridgeAxis, eaveY, ridgeY: eaveY + half * Math.tan((r.pitchDeg * Math.PI) / 180), thicknessM: r.thickness }
}

/** Every reference to `id` in the model other than those the rule restates (walls' tops, roof openings, relationships). */
function otherReferences(model: CanonicalBuildingModel, id: string): string[] {
  const out: string[] = []
  const quoted = JSON.stringify(id)
  for (const [key, value] of Object.entries(model)) {
    if (!Array.isArray(value) || key === 'roofs' || key === 'walls' || key === 'roofOpenings' || key === 'relationships') continue
    for (const item of value as unknown[]) {
      // a reader's statement of how this roof meets another names it, and keeps naming it as the joined roof
      if (key === 'constraints' && (item as { property?: string }).property === ROOF_JOIN_PROPERTY) continue
      if (JSON.stringify(item).includes(quoted)) out.push(`${key}:${(item as { id?: string }).id ?? '?'}`)
    }
  }
  for (const w of model.walls) {
    const { topProfile, ...rest } = w
    if (JSON.stringify(rest).includes(quoted)) out.push(`walls:${w.id}`)
    void topProfile
  }
  return out
}

const round6 = (v: number): number => {
  const r = Math.round(v * 1e6) / 1e6
  return r === 0 ? 0 : r
}

/**
 * Join the house's roofs where one runs into another (see the module's doc). Idempotent: a joined roof is a ROOF
 * assembly of planes, which this rule never takes apart again.
 */
export function joinRoofSystems(model: CanonicalBuildingModel): { model: CanonicalBuildingModel; joined: RoofJoinRecord[]; refused: RoofJoinRefusal[]; grouped: string[] } {
  const j = joinLegacyGables(model)
  const g = groupRoofPlanes(j.model)
  return { model: g.model, joined: j.joined, refused: j.refused, grouped: g.grouped }
}

function joinLegacyGables(model: CanonicalBuildingModel): { model: CanonicalBuildingModel; joined: RoofJoinRecord[]; refused: RoofJoinRefusal[] } {
  const joined: RoofJoinRecord[] = []
  const refused: RoofJoinRefusal[] = []
  const gables = planeGables(model)
  if (gables.length === 0) return { model, joined, refused }
  let m = model
  for (const roof of model.roofs) {
    if (roof.kind !== 'GABLE' || roof.pitchDeg <= 0) continue
    const main = legacyRegion(m, roof)
    // which wings meet this roof at all: the solver with this roof and every plane gable
    const free = gables.filter((g) => m.roofPlanes.some((p) => p.id === g.low.id) && !joined.some((j) => j.wings.includes(g.region.id)))
    if (free.length === 0) break
    if (!('rect' in main)) {
      // only named when a wing would have run into it
      const probe = solveRoofSystem([{ ...regionOfRoofForProbe(m, roof) }, ...free.map((g) => g.region)])
      if (probe.relations.some((r) => r.kind === 'VALLEY' && r.b === roof.id)) refused.push(main)
      continue
    }
    // a reader that SAW the wing's roof stop against this one (SET_ROOF_JOIN … STOP) keeps them apart
    const regions = free.map((g) => (roofJoinStopped(m, [g.low.id, g.high.id], roof.id) ? { ...g.region, separateFrom: [roof.id] } : g.region))
    const first = solveRoofSystem([main, ...regions])
    const wings = free.filter((g) => first.relations.some((r) => r.kind === 'VALLEY' && r.a === g.region.id && r.b === roof.id))
    if (wings.length === 0) continue
    // the joined system alone: this roof and the wings that run into it
    // a wing's ridge a hair UNDER the main ridge (within RIDGE_LEVEL_M) meets it: the solver snaps one read above, and
    // one read below would leave a notch whose apex stands millimetres off the main ridge — two creases that are one
    const level = wings.map((g) => (g.region.ridgeY < main.ridgeY && main.ridgeY - g.region.ridgeY <= ROOF_JOIN_RIDGE_LEVEL_M ? { ...g.region, ridgeY: main.ridgeY } : g.region))
    const sol = solveRoofSystem([main, ...level])
    const snapped = wings.filter((g, i) => level[i] !== g.region).map((g) => `${g.region.id} ridgeY ${g.region.ridgeY.toFixed(3)} → ${main.ridgeY.toFixed(3)} m: read ${(main.ridgeY - g.region.ridgeY).toFixed(3)} m under the ridge of ${roof.id} it runs into: within ${ROOF_JOIN_RIDGE_LEVEL_M} m the two ridges meet`)
    const ids = new Set([roof.id, ...wings.map((g) => g.region.id)])
    const bad = sol.violations.filter((v) => ids.has(v.regionId))
    if (bad.length > 0) {
      refused.push({ roofId: roof.id, why: `the joined roof is not one roof's: ${bad.map((v) => v.why).join('; ')}` })
      continue
    }
    const others = otherReferences(m, roof.id)
    if (others.length > 0) {
      refused.push({ roofId: roof.id, why: `the gable is referenced by ${others.join(', ')}, which the joined planes would not hold: kept whole` })
      continue
    }
    const next = applyJoin(m, roof, wings, sol, snapped)
    if ('why' in next) {
      refused.push({ roofId: roof.id, why: next.why })
      continue
    }
    const checked = validateModel(next.model)
    if (!checked.ok) {
      refused.push({ roofId: roof.id, why: `the joined roof does not validate (${checked.issues.filter((i) => i.severity === 'ERROR').slice(0, 3).map((i) => i.message).join('; ')}): the gable is kept whole` })
      continue
    }
    m = next.model
    joined.push(next.record)
  }
  return { model: m, joined, refused }
}

/**
 * Stage H7: a legacy gable restated as ONE roof of planes — its two slopes under its own id (`<id>-plane-low`,
 * `<id>-plane-high`), held by a ROOF assembly under the gable's id, the very same surfaces (the roof-system solver with
 * that one region) — so that a dormer can be cut in a slope (the model cuts dormers only in planes). The walls that
 * followed the gable follow its planes; its roof openings move to the plane that holds each; its module goes with it.
 * Refused, the model unchanged, exactly where the join would refuse it (projecting eaves, edge members, an inset plate,
 * any other reference to the gable, a result that does not validate).
 */
export function restateLegacyGable(model: CanonicalBuildingModel, roofId: string): { model: CanonicalBuildingModel; planeIds: string[] } | { why: string } {
  const roof = model.roofs.find((r) => r.id === roofId)
  if (!roof) return { why: `${roofId} is not a legacy roof of this model` }
  const main = legacyRegion(model, roof)
  if (!('rect' in main)) return { why: main.why }
  const others = otherReferences(model, roof.id)
  if (others.length > 0) return { why: `the gable is referenced by ${others.join(', ')}, which its planes would not hold: kept whole` }
  const sol = solveRoofSystem([main])
  if (sol.violations.length > 0) return { why: `the gable is not one roof's: ${sol.violations.map((v) => v.why).join('; ')}` }
  // B3: a roof plane takes vertical cuts only; a rooflight the gable cut square to its slope keeps its plan box, cut
  // vertically, on the plane that holds it (the same window in the same place; only the cut's direction is the plane's)
  const vertical = model.roofOpenings.some((o) => o.roofId === roof.id && (o.cut ?? 'VERTICAL') !== 'VERTICAL') ? { ...model, roofOpenings: model.roofOpenings.map((o) => (o.roofId === roof.id && (o.cut ?? 'VERTICAL') !== 'VERTICAL' ? { ...o, cut: 'VERTICAL' as const } : o)) } : model
  const next = applyJoin(vertical, roof, [], sol)
  if ('why' in next) return next
  const restated: CanonicalBuildingModel = {
    ...next.model,
    assemblies: next.model.assemblies.map((a) =>
      a.id === roof.id && a.kind === 'ROOF' ? { ...a, classification: 'GABLE' as const, evidence: { status: 'GEOMETRIC_INFERRED' as const, interpretation: `the ${roof.pitchDeg}° gable ${roof.id} restated as its two planes, one roof (roof join ${ROOF_JOIN_VERSION}): the same surfaces, so that a slope can carry a dormer` } } : a,
    ),
  }
  const checked = validateModel(restated)
  if (!checked.ok) return { why: `the restated gable does not validate (${checked.issues.filter((i) => i.severity === 'ERROR').slice(0, 3).map((i) => i.message).join('; ')}): kept whole` }
  return { model: restated, planeIds: next.record.planeIds }
}

/** A region for a gable the rule will not restate, only to ask the solver whether a wing would have joined it. */
function regionOfRoofForProbe(model: CanonicalBuildingModel, r: Roof): RoofRegion {
  const level = model.levels.find((l) => l.id === r.levelId)
  const f = r.footprint
  const eaveY = (level?.elevation ?? 0) + r.eaveOffset
  const half = r.ridgeAxis === 'Z' ? (f.maxX - f.minX) / 2 : (f.maxZ - f.minZ) / 2
  return { id: r.id, hostBodyId: r.id, rect: { x0: f.minX, x1: f.maxX, z0: f.minZ, z1: f.maxZ }, kind: 'GABLE', ridgeAxis: r.ridgeAxis, eaveY, ridgeY: eaveY + half * Math.tan((r.pitchDeg * Math.PI) / 180), thicknessM: r.thickness }
}

function applyJoin(model: CanonicalBuildingModel, roof: Roof, wings: readonly Gable[], sol: RoofSystemSolution, snapped: readonly string[] = []): { model: CanonicalBuildingModel; record: RoofJoinRecord } | { why: string } {
  // the planes' names: the legacy gable's under its own id, a wing's keep theirs (a piece of a split plane is numbered)
  const count = new Map<string, number>()
  for (const p of sol.planes) count.set(`${p.regionId}|${p.key}`, (count.get(`${p.regionId}|${p.key}`) ?? 0) + 1)
  const seen = new Map<string, number>()
  const nameOf = new Map<string, string>()
  for (const p of sol.planes) {
    const key = `${p.regionId}|${p.key}`
    const k = seen.get(key) ?? 0
    seen.set(key, k + 1)
    const wing = wings.find((g) => g.region.id === p.regionId)
    const base = wing ? (p.key === 'LOW' ? wing.low.id : wing.high.id) : `${roof.id}-plane-${p.key === 'LOW' ? 'low' : 'high'}`
    nameOf.set(p.id, (count.get(key) ?? 1) > 1 ? `${base}-${k}` : base)
  }
  const taken = new Set(allIds(model))
  for (const g of wings) for (const id of [g.low.id, g.high.id]) taken.delete(id)
  taken.delete(roof.id)
  for (const id of nameOf.values()) if (taken.has(id)) return { why: `a joined plane would take the id ${id}, which the model already uses` }

  const oldWingPlanes = new Set(wings.flatMap((g) => [g.low.id, g.high.id]))
  const original = new Map(wings.flatMap((g) => [[g.low.id, g.low], [g.high.id, g.high]] as const))
  const adjustments = [...snapped, ...sol.adjustments.map((a) => `${a.regionId} ${a.property} ${a.from.toFixed(3)} → ${a.to.toFixed(3)} m: ${a.why}`)]
  const relationWhy = sol.relations.filter((r) => r.kind === 'VALLEY').map((r) => r.why).join('; ')
  const planeOf = (p: SolvedPlane): RoofPlane => {
    const wing = wings.find((g) => g.region.id === p.regionId)
    const from = wing ? original.get(p.key === 'LOW' ? wing.low.id : wing.high.id) : undefined
    const evidence: Evidence | undefined = from?.evidence ?? roof.evidence
    const note = wing
      ? `runs on over ${roof.id} to where the two top surfaces meet (joined roof ${roof.id})`
      : `one slope of the ${roof.pitchDeg}° gable ${roof.id}, cut back where the roof of ${wings.map((g) => g.region.id).join(', ')} runs over it (joined roof ${roof.id})`
    return {
      id: nameOf.get(p.id) as string,
      levelId: from?.levelId ?? roof.levelId,
      boundary: p.boundary.map((q) => ({ x: round6(q.x), z: round6(q.z) })),
      datum: { x: round6(p.datum.x), y: round6(p.datum.y), z: round6(p.datum.z) },
      pitchDeg: p.pitchDeg,
      downslope: { x: p.downslope.x, z: p.downslope.z },
      thickness: p.thicknessM,
      ...((from?.materialId ?? roof.materialId) ? { materialId: from?.materialId ?? roof.materialId } : {}),
      ...(evidence ? { evidence: { ...evidence, interpretation: `${evidence.interpretation ? `${evidence.interpretation}; ` : ''}${note}` } } : { evidence: { status: 'GEOMETRIC_INFERRED', interpretation: note } as Evidence }),
    }
  }
  const planes = sol.planes.map(planeOf)
  const byNew = new Map(planes.map((p) => [p.id, p]))
  const y = (planeId: string, q: Vec2): number => round6(roofPlaneTopAt(byNew.get(planeId) as RoofPlane, q.x, q.z))
  const P3 = (planeId: string, q: Vec2) => ({ x: round6(q.x), y: y(planeId, q), z: round6(q.z) })
  const edges: RoofEdge[] = []
  const edgeIds = new Set<string>()
  const edgeId = (base: string): string => {
    let id = base
    for (let k = 1; edgeIds.has(id) || (taken.has(id) && !model.roofEdges.some((e) => e.id === id && e.planeIds.every((x) => oldWingPlanes.has(x)))); k += 1) id = `${base}-${k}`
    edgeIds.add(id)
    return id
  }
  const short = (id: string): string => id.replace(/^roof-/, '')
  for (const c of sol.creases) {
    const [a, b] = c.planeIds.map((id) => nameOf.get(id) as string)
    edges.push({ id: edgeId(`${roof.id}-${c.kind.toLowerCase()}-${short(a)}-${short(b)}`), kind: c.kind, planeIds: [a, b], start: P3(a, c.start), end: P3(a, c.end) })
  }
  for (const f of sol.freeEdges) {
    const a = nameOf.get(f.planeId) as string
    edges.push({ id: edgeId(`${roof.id}-${f.kind.toLowerCase()}-${short(a)}`), kind: f.kind, planeIds: [a], start: P3(a, f.start), end: P3(a, f.end) })
  }
  const planeIds = planes.map((p) => p.id)
  // the walls that followed either roof follow the joined planes (each section dies into the plane over it)
  const follows = (w: Wall): boolean => (w.topProfile?.kind === 'FOLLOW_ROOF' && w.topProfile.roofId === roof.id) || (w.topProfile?.kind === 'FOLLOW_ROOF_PLANES' && w.topProfile.planeIds.some((id) => oldWingPlanes.has(id)))
  const walls = model.walls.map((w) => (follows(w) ? { ...w, topProfile: { kind: 'FOLLOW_ROOF_PLANES' as const, planeIds: [...planeIds] } } : w))
  // a roof opening of the legacy gable moves to the plane that holds it whole, or the gable is kept
  const roofOpenings = []
  for (const o of model.roofOpenings) {
    if (o.roofId !== roof.id && !oldWingPlanes.has(o.roofId)) { roofOpenings.push(o); continue }
    const corners = [{ x: o.footprint.minX, z: o.footprint.minZ }, { x: o.footprint.maxX, z: o.footprint.minZ }, { x: o.footprint.maxX, z: o.footprint.maxZ }, { x: o.footprint.minX, z: o.footprint.maxZ }]
    const host = planes.find((p) => corners.every((q) => inside(q, p.boundary)))
    if (!host) return { why: `roof opening ${o.id} would not lie on one joined plane: the gable is kept whole` }
    roofOpenings.push({ ...o, roofId: host.id })
  }
  // relationships of the old planes go with them (a plane renamed into pieces is related through each)
  const renamed = (id: string): string[] => (oldWingPlanes.has(id) ? planeIds.filter((n) => n === id || n.startsWith(`${id}-`)) : [id])
  const relationships = model.relationships.flatMap((r) => {
    const from = renamed(r.from)
    return from.map((f, i) => (f === r.from ? r : { ...r, id: `${r.id}-${i}`, from: f }))
  })
  const chimneyIds = model.chimneys
    .filter((c) => planes.some((p) => inside({ x: (c.footprint.minX + c.footprint.maxX) / 2, z: (c.footprint.minZ + c.footprint.maxZ) / 2 }, p.boundary)))
    .map((c) => c.id)
  const hostIds = [...new Set(model.walls.filter(follows).flatMap((w) => model.wallRings.filter((r) => r.wallIds.includes(w.id)).map((r) => r.id)))].sort()
  const valleys = edges.filter((e) => e.kind === 'VALLEY').length
  const why = `${roof.id} and ${wings.map((g) => g.region.id).join(', ')} are one roof: ${relationWhy}${adjustments.length > 0 ? `; adjusted within the reading's tolerance: ${adjustments.join('; ')}` : ''}`
  const assembly: Assembly = {
    id: roof.id,
    kind: 'ROOF',
    classification: 'INTERSECTING',
    planeIds,
    edgeIds: edges.map((e) => e.id),
    openingIds: roofOpenings.filter((o) => planeIds.includes(o.roofId)).map((o) => o.id),
    dormerIds: [],
    chimneyIds,
    trimIds: [],
    hostIds,
    quality: 'COMPLETE',
    // the legacy roof's module goes with it; a legacy roof had no valleys, so a valley lining it never stated is the catalogue's
    ...(roof.assembly ? { module: { ...roof.assembly, ...(valleys > 0 && !roof.assembly.valley ? { valley: { ...ROOF_VALLEY_FLASHING } } : {}) } } : {}),
    evidence: { status: 'GEOMETRIC_INFERRED', interpretation: `joined roof (roof join ${ROOF_JOIN_VERSION}, roof system ${sol.version}): ${why}` },
  }
  const next: CanonicalBuildingModel = {
    ...model,
    roofs: model.roofs.filter((r) => r.id !== roof.id),
    roofPlanes: [...model.roofPlanes.filter((p) => !oldWingPlanes.has(p.id)), ...planes].sort((a, b) => (a.id < b.id ? -1 : a.id > b.id ? 1 : 0)),
    roofEdges: [...model.roofEdges.filter((e) => !e.planeIds.some((id) => oldWingPlanes.has(id))), ...edges].sort((a, b) => (a.id < b.id ? -1 : a.id > b.id ? 1 : 0)),
    roofOpenings,
    walls,
    relationships,
    assemblies: [...model.assemblies, assembly].sort((a, b) => (a.id < b.id ? -1 : a.id > b.id ? 1 : 0)),
  }
  return { model: next, record: { roofId: roof.id, wings: wings.map((g) => g.region.id), planeIds, valleys, why, adjustments } }
}

function inside(q: Vec2, poly: readonly Vec2[], eps = 1e-6): boolean {
  let hit = false
  for (let i = 0, j = poly.length - 1; i < poly.length; j = i, i += 1) {
    const [a, b] = [poly[i], poly[j]]
    const len = Math.hypot(b.x - a.x, b.z - a.z)
    if (len > 0 && Math.abs((q.x - a.x) * (b.z - a.z) - (q.z - a.z) * (b.x - a.x)) / len <= eps && q.x >= Math.min(a.x, b.x) - eps && q.x <= Math.max(a.x, b.x) + eps && q.z >= Math.min(a.z, b.z) - eps && q.z <= Math.max(a.z, b.z) + eps) return true
    if (a.z > q.z !== b.z > q.z && q.x < ((b.x - a.x) * (q.z - a.z)) / (b.z - a.z) + a.x) hit = !hit
  }
  return hit
}

function allIds(model: CanonicalBuildingModel): string[] {
  const out: string[] = []
  for (const value of Object.values(model)) if (Array.isArray(value)) for (const item of value as Array<{ id?: unknown }>) if (item && typeof item.id === 'string') out.push(item.id)
  return out
}

/**
 * Stage R: planes the model already joins by creases (ridges, hips, valleys, steps) are ONE roof — each connected set of
 * two or more pitched planes that no ROOF assembly holds yet is given one, named after its largest plane's roof
 * (`roof-main-plane-low` → `roof-main`). Nothing of the planes or edges changes; the compiler then answers with the
 * roof's id for all of them, and the roof modules reach it. A model whose planes are all held is returned as it is.
 */
export function groupRoofPlanes(model: CanonicalBuildingModel): { model: CanonicalBuildingModel; grouped: string[] } {
  const held = new Set(model.assemblies.flatMap((a) => (a.kind === 'ROOF' ? a.planeIds : [])))
  const free = model.roofPlanes.filter((p) => !held.has(p.id) && p.pitchDeg > 0)
  if (!free.length) return { model, grouped: [] }
  const freeIds = new Set(free.map((p) => p.id))
  const parent = new Map(free.map((p) => [p.id, p.id]))
  const find = (id: string): string => {
    let r = id
    while (parent.get(r) !== r) r = parent.get(r) as string
    return r
  }
  for (const e of model.roofEdges) {
    if (e.planeIds.length !== 2 || !['RIDGE', 'HIP', 'VALLEY', 'ROOF_STEP'].includes(e.kind) || !e.planeIds.every((id) => freeIds.has(id))) continue
    const [a, b] = e.planeIds.map(find)
    if (a !== b) parent.set(a < b ? b : a, a < b ? a : b)
  }
  const groups = new Map<string, RoofPlane[]>()
  for (const p of free) groups.set(find(p.id), [...(groups.get(find(p.id)) ?? []), p])
  const taken = new Set(allIds(model))
  const added: Assembly[] = []
  for (const planes of groups.values()) {
    // A single lean-to is a complete roof if all four edges are stated.
    if (planes.length === 1) {
      const edges = model.roofEdges.filter(e => e.planeIds.length === 1 && e.planeIds[0] === planes[0].id)
      if (edges.length !== 4 || !edges.some(e => e.kind === 'ABUTMENT') || !edges.some(e => e.kind === 'EAVE') ||
          edges.filter(e => e.kind === 'VERGE').length !== 2) continue
    }
    const ids = new Set(planes.map((p) => p.id))
    const largest = [...planes].sort((a, b) => Math.abs(polygonArea(b.boundary)) - Math.abs(polygonArea(a.boundary)) || (a.id < b.id ? -1 : 1))[0]
    let id = largest.id.replace(/-plane(-.*)?$/, '').replace(/-(minX|maxX|minZ|maxZ)(-\d+)?$/, '')
    if (id === largest.id || taken.has(id)) id = `${id}-roof`
    for (let k = 1; taken.has(id); k += 1) id = `${largest.id}-roof-${k}`
    taken.add(id)
    const edges = model.roofEdges.filter((e) => e.planeIds.every((x) => ids.has(x)))
    const kinds = new Set(edges.map((e) => e.kind))
    const classification = planes.length === 1 ? 'SHED' : kinds.has('VALLEY') ? 'INTERSECTING' : kinds.has('ROOF_STEP') ? 'STEPPED' : kinds.has('HIP') ? 'HIP' : planes.length === 2 ? 'GABLE' : 'COMPOSITE'
    const chimneyIds = model.chimneys.filter((c) => planes.some((p) => inside({ x: (c.footprint.minX + c.footprint.maxX) / 2, z: (c.footprint.minZ + c.footprint.maxZ) / 2 }, p.boundary))).map((c) => c.id)
    const planeIdList = planes.map((p) => p.id).sort()
    const hostIds = [...new Set(model.walls.filter((w) => w.topProfile?.kind === 'FOLLOW_ROOF_PLANES' && w.topProfile.planeIds.some((x) => ids.has(x))).flatMap((w) => model.wallRings.filter((r) => r.wallIds.includes(w.id)).map((r) => r.id)))].sort()
    added.push({
      id,
      kind: 'ROOF',
      classification,
      planeIds: planeIdList,
      edgeIds: edges.map((e) => e.id).sort(),
      openingIds: model.roofOpenings.filter((o) => ids.has(o.roofId)).map((o) => o.id).sort(),
      dormerIds: [],
      chimneyIds,
      trimIds: [],
      hostIds,
      quality: 'COMPLETE',
      evidence: { status: 'GEOMETRIC_INFERRED', interpretation: planes.length === 1 ? 'single slope between eave and abutment' : `one roof (roof join ${ROOF_JOIN_VERSION}): ${planeIdList.length} planes the model joins by ${[...kinds].filter((k) => ['RIDGE', 'HIP', 'VALLEY', 'ROOF_STEP'].includes(k)).map((k) => k.toLowerCase()).join(', ')}` },
    })
  }
  if (added.length === 0) return { model, grouped: [] }
  const next = { ...model, assemblies: [...model.assemblies, ...added].sort((a, b) => (a.id < b.id ? -1 : a.id > b.id ? 1 : 0)) }
  return validateModel(next).ok ? { model: next, grouped: added.map((a) => a.id) } : { model, grouped: [] }
}
