/**
 * Stage R SET_ROOF_JOIN (registry 1.14.0, executor 1.14.0; OWNER on APK 1381: "oba dachy powinny być połączone
 * w jedno … tylko API musi to dobrze opisać"): the remote reader STATES how a wing's roof meets another, as a picture
 * shows it — which roof runs into which, whether its ridge stands LEVEL with the other's or BELOW it, and whether the
 * two meet in VALLEYS (one roof) or the wing's roof STOPS against the other (a wall between them).
 *
 * What it states is topology, never a size: the valleys' ends are where the two planes meet (the delivered rule
 * `joinRoofSystems` computes them), and a ridge stated LEVEL takes the other roof's ridge height by its eaves and span
 * (its pitch follows) — no height is read from a perspective. A ridge stated BELOW one the model holds level, or a STOP
 * on a roof the model already joined, contradicts the model and is refused with what would settle it.
 */
import { joinRoofSystems, legacyGableRidgeY, planeGableOf, restateGableRidge, roofJoinStopped, ROOF_JOIN_PROPERTY } from '@buildapp/model'
import type { CanonicalBuildingModel } from '@buildapp/model'
import type { Bound, Ctx, CorrectionProposal, PatchRecord, Refusal } from './execute.js'
import { pictureOf } from './execute.js'

/** A wing's ridge within this of the other ridge (m) already is level with it (the solver's own snap is wider). */
const LEVEL_M = 0.05

type RoofUnit = { kind: 'JOINED'; id: string; planeIds: string[] } | { kind: 'LEGACY'; id: string } | { kind: 'PLANES'; id: string; planeIds: [string, string] }

/** What an id of the index names as a ROOF: a roof of planes (by its id or any of its planes), a legacy roof, a gable of two planes. */
export function roofUnitOf(m: CanonicalBuildingModel, id: string | undefined): RoofUnit | undefined {
  if (!id) return undefined
  const joined = m.assemblies.find((a) => a.kind === 'ROOF' && (a.id === id || a.planeIds.includes(id)))
  if (joined && joined.kind === 'ROOF') return { kind: 'JOINED', id: joined.id, planeIds: [...joined.planeIds] }
  if (m.roofs.some((r) => r.id === id)) return { kind: 'LEGACY', id }
  const g = planeGableOf(m, id)
  return g ? { kind: 'PLANES', id: g.region.id, planeIds: [g.lowId, g.highId] } : undefined
}

export function bindSetRoofJoin(ctx: Ctx, p: CorrectionProposal): Bound | Refusal {
  const m = ctx.model
  const f = p.patch ?? {}
  if (f.picture === undefined || !f.box) return { status: 'NEEDS_EVIDENCE', code: 'NO_SOURCE_LOCATION', why: 'SET_ROOF_JOIN must say where a picture shows the two roofs meet (picture and box)' }
  if (!f.joinTo) return { status: 'INVALID', code: 'MISSING_FIELD', why: 'SET_ROOF_JOIN names no roof the wing’s roof meets (joinTo)' }
  if (f.meets !== 'VALLEY' && f.meets !== 'STOP') return { status: 'INVALID', code: 'MISSING_FIELD', why: 'SET_ROOF_JOIN states neither VALLEY nor STOP (meets)' }
  const wing = roofUnitOf(m, p.targetId)
  const host = roofUnitOf(m, f.joinTo)
  if (!wing) return { status: 'INVALID', code: 'UNKNOWN_TARGET', why: `${p.targetId} is not a roof, a roof of planes or a plane of a gable of this revision` }
  if (!host) return { status: 'INVALID', code: 'UNKNOWN_TARGET', why: `${f.joinTo} is not a roof of this revision` }
  const pic = pictureOf(ctx, p, f.picture)
  const record: Pick<PatchRecord, 'bound' | 'source'> = { bound: { frameId: pic?.frameId ?? p.frameId ?? '', box: f.box, ids: [p.targetId, f.joinTo] }, ...(pic ? { source: { frameId: pic.frameId, sourceByteHash: pic.sourceByteHash, crop: f.box } } : {}) }
  const allowed = ['roofs:*', 'roofPlanes:*', 'roofEdges:*', 'roofOpenings:*', 'assemblies:*', 'walls:*', 'relationships:*', 'constraints:*']
  const sameRoof = wing.kind === 'JOINED' && host.kind === 'JOINED' && wing.id === host.id
  const noteId = `roof-join-${wing.id}-${host.id}`.replace(/[^A-Za-z0-9_.:-]/g, '-')
  const why = `read from a picture by the consultant: ${p.targetId} ${f.meets === 'VALLEY' ? `runs into ${f.joinTo} along valleys${f.ridgeAt ? `, its ridge ${f.ridgeAt.toLowerCase()} with ${f.joinTo}'s` : ''}` : `stops against ${f.joinTo}`}`

  if (f.meets === 'STOP') {
    if (sameRoof) return { status: 'INVALID', code: 'CONTRADICTS_MODEL', why: `${p.targetId} and ${f.joinTo} are one roof in this revision (they meet in valleys): taking a joined roof apart is not in this version; the statement stays a contradiction, settled by a section or the plan's roof outline`, record }
    if (wing.kind !== 'PLANES') return { status: 'INVALID', code: 'UNSUPPORTED_GEOMETRY', why: `${p.targetId} is not a gable stated as two planes: only such a wing's join is decided by the delivered rule`, record }
    const transform = (x: CanonicalBuildingModel): CanonicalBuildingModel => ({ ...x, constraints: [...x.constraints.filter((c) => c.id !== noteId), { id: noteId, kind: 'NOTE' as const, targetIds: [...wing.planeIds, host.id], property: ROOF_JOIN_PROPERTY, note: `STOP: ${why}` }] })
    const measure = (working: CanonicalBuildingModel): { failure?: string; measure: NonNullable<PatchRecord['measure']> } => {
      const ok = roofJoinStopped(working, wing.planeIds, host.id) && !working.assemblies.some((a) => a.kind === 'ROOF' && a.id === host.id && wing.planeIds.some((id) => a.planeIds.includes(id)))
      return ok ? { measure: { builtKind: 'ABUTMENT', sourceVerified: null, why } } : { failure: 'the wing’s roof was joined after all', measure: { sourceVerified: false, why: 'not applied' } }
    }
    return { commands: [], transform, allowed, expect: { kind: 'CUSTOM', measure }, record }
  }

  // VALLEY: the wing's roof runs into the host's — one roof
  if (sameRoof) {
    const transform = (x: CanonicalBuildingModel): CanonicalBuildingModel => x
    const measure = (): { measure: NonNullable<PatchRecord['measure']> } => ({ measure: { builtKind: 'VALLEY', sourceVerified: null, why: `${why}; the revision already holds them as one roof` } })
    return { commands: [], transform, allowed, expect: { kind: 'CUSTOM', measure }, record }
  }
  if (wing.kind !== 'PLANES' || host.kind !== 'LEGACY') return { status: 'INVALID', code: 'UNSUPPORTED_GEOMETRY', why: `the join is made between a gable stated as two planes and a gable roof; ${p.targetId} is ${wing.kind === 'PLANES' ? 'one' : 'not one'} and ${f.joinTo} is ${host.kind === 'LEGACY' ? 'one' : 'not one'}`, record }
  const hostRidge = legacyGableRidgeY(m, host.id)
  const g = planeGableOf(m, wing.planeIds[0])
  if (hostRidge === undefined || !g) return { status: 'INVALID', code: 'UNSUPPORTED_GEOMETRY', why: `${f.joinTo} is not a pitched gable`, record }
  const wingRidge = g.region.ridgeY
  if (f.ridgeAt === 'BELOW' && wingRidge > hostRidge - LEVEL_M) return { status: 'INVALID', code: 'CONTRADICTS_MODEL', why: `${p.targetId}'s ridge stands at ${wingRidge.toFixed(2)} m, level with ${f.joinTo}'s (${hostRidge.toFixed(2)} m): a picture's "below" gives no height to lower it to; settled by a section or a printed height`, record }
  const transform = (x: CanonicalBuildingModel): CanonicalBuildingModel => {
    let y: CanonicalBuildingModel = { ...x, constraints: x.constraints.filter((c) => !(c.kind === 'NOTE' && c.property === ROOF_JOIN_PROPERTY && c.targetIds.includes(host.id) && wing.planeIds.some((id) => c.targetIds.includes(id)))) }
    if (f.ridgeAt === 'LEVEL' && Math.abs(wingRidge - hostRidge) > LEVEL_M) y = restateGableRidge(y, wing.planeIds[0], hostRidge) ?? y
    y = { ...y, constraints: [...y.constraints, { id: noteId, kind: 'NOTE' as const, targetIds: [...wing.planeIds, host.id], property: ROOF_JOIN_PROPERTY, note: `VALLEY: ${why}` }] }
    return joinRoofSystems(y).model
  }
  const measure = (working: CanonicalBuildingModel): { failure?: string; measure: NonNullable<PatchRecord['measure']> } => {
    const roof = working.assemblies.find((a) => a.kind === 'ROOF' && a.id === host.id)
    const planes = roof && roof.kind === 'ROOF' ? roof.planeIds : []
    const valleys = working.roofEdges.filter((e) => e.kind === 'VALLEY' && e.planeIds.some((id) => wing.planeIds.includes(id) && planes.includes(id))).length
    return valleys >= 2 ? { measure: { builtKind: 'VALLEY', sourceVerified: null, why: `${why}; one roof ${host.id} of ${planes.length} planes, ${valleys} valleys` } } : { failure: `the two roofs did not join (${valleys} valleys): the junction the picture shows is not one the roof system can lay`, measure: { sourceVerified: false, why: 'not applied' } }
  }
  return { commands: [], transform, allowed, expect: { kind: 'CUSTOM', measure }, record }
}
