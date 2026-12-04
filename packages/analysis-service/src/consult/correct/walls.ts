/**
 * Stage H8 — MODULAR WALLS: walls placed from stated geometry, through the correction executor like every other change.
 *
 *   ADD_WALL     a straight wall from its CENTRE LINE in the model's frame (metres), its thickness and kind (EXTERIOR /
 *                PARTITION), on a storey. Its height comes from the storey: under the floor of the storey above (the
 *                slab's thickness, else a stated convention), or — on a top storey under a pitched roof — the storey's
 *                height cut by the roof's underside (FOLLOW_ROOF / FOLLOW_ROOF_PLANES), or on a lone storey the interior
 *                convention under the eaves. Each end SNAPS to the wall it runs into within `snapM` (an end short of a
 *                wall or past it): onto that wall's centre line, with the junction the model resolves — T where the
 *                contact lies inside the other wall, CORNER at its end; where the model refuses a junction the end stops
 *                at the other wall's near face (no junction, no shared volume). Two collinear walls are not merged.
 *   UPDATE_WALL  the same statement for a wall that stands (moved, lengthened, thickened): its openings keep their place
 *                in the plan (offsets restated along the new line); one that would fall outside refuses the patch.
 *   REMOVE_WALL  the wall, its openings, their fills and its junctions.
 *   ADD_DOOR     a door (or a passage, or a window with its sill) IN a wall that stands, given by its CENTRE point in
 *                the plan and its width: the offset along the wall is the wall's own business, so a wall that snapped
 *                still holds the door where the plan has it. The opening is a hole in the wall (`cutOpening`): the wall
 *                compiler cuts it — the wall "breaks" there and the door's leaf fills it, with no second solid.
 *
 * These are the analyzer's own operations (origin PLAN): never offered to a reviewer, who places by pixels. Nothing here
 * knows a house.
 */
import { applyCommands } from '@buildapp/commands'
import type { BuildingCommand } from '@buildapp/commands'
import type { CanonicalBuildingModel, Evidence, Wall } from '@buildapp/model'
import { INTERIOR_CONVENTIONS } from './interior.js'
import type { Bound, Ctx, CorrectionProposal, Refusal } from './execute.js'

export const WALL_OPS_VERSION = '1.0.0' as const
export const WALL_OPERATIONS = ['ADD_WALL', 'UPDATE_WALL', 'REMOVE_WALL', 'ADD_DOOR'] as const
export type WallOperation = (typeof WALL_OPERATIONS)[number]
export const isWallOperation = (op: string): op is WallOperation => (WALL_OPERATIONS as readonly string[]).includes(op)

export const WALL_CONVENTIONS = {
  /** an end this near (along the wall, beyond the other wall's half thickness) of another wall runs on to it */
  snapM: 0.25,
  /** two walls whose directions differ by less than this (|sin|) are parallel: no junction between them */
  parallelSin: 0.2,
  /** the floor build-up under a storey above when no slab of that storey states its thickness: ASSUMED */
  floorAboveM: 0.3,
  /** an opening stays this far from its wall's ends */
  endMarginM: 0.05,
  doorHeightM: 2.05,
  minLengthM: 0.3,
} as const

type P2 = { x: number; z: number }
/** H8: what an ADD_WALL / UPDATE_WALL states (metres, the model's frame). */
export type WallStatement = { id?: string; levelId: string; kind: 'EXTERIOR' | 'PARTITION'; a: P2; b: P2; thicknessM: number; heightM?: number; snapM?: number; source: string; why: string; /** how each property is known (SOURCE_DERIVED, ASSUMED, …) */ status?: { position?: Evidence['status']; thickness?: Evidence['status'] } }
/** H8: what an ADD_DOOR states. */
export type WallOpeningStatement = { id?: string; wallId: string; kind: 'DOOR' | 'PASSAGE' | 'WINDOW'; centre: P2; widthM: number; heightM?: number; sillM?: number; hinge?: 'LEFT' | 'RIGHT'; leaf?: boolean; source: string; why: string }

const r6 = (v: number): number => Math.round(v * 1e6) / 1e6
const sub = (p: P2, q: P2): P2 => ({ x: p.x - q.x, z: p.z - q.z })
const add = (p: P2, q: P2): P2 => ({ x: p.x + q.x, z: p.z + q.z })
const mul = (p: P2, k: number): P2 => ({ x: p.x * k, z: p.z * k })
const dot = (p: P2, q: P2): number => p.x * q.x + p.z * q.z
const crs = (p: P2, q: P2): number => p.x * q.z - p.z * q.x
const len = (p: P2): number => Math.hypot(p.x, p.z)
const unit = (p: P2): P2 => mul(p, 1 / Math.max(1e-12, len(p)))
const rp = (p: P2): P2 => ({ x: r6(p.x), z: r6(p.z) })
/** The side a wall's material lies on from its stated line (the model's wall frame: inward = (−u.z, u.x)). */
const inward = (u: P2): P2 => ({ x: -u.z, z: u.x })

/** A wall of the model as its centre line. */
export function centreLine(w: Pick<Wall, 'start' | 'end' | 'thickness'>): { a: P2; b: P2; u: P2; L: number; half: number } {
  const u = unit(sub(w.end, w.start))
  const n = mul(inward(u), w.thickness / 2)
  return { a: add(w.start, n), b: add(w.end, n), u, L: len(sub(w.end, w.start)), half: w.thickness / 2 }
}
/** The stated (face) line of a wall from its centre line. */
export function faceLine(a: P2, b: P2, thickness: number): { start: P2; end: P2 } {
  const n = mul(inward(unit(sub(b, a))), thickness / 2)
  return { start: rp(sub(a, n)), end: rp(sub(b, n)) }
}

type EndPlan = { at: P2; junction?: { kind: 'T' | 'CORNER' | 'BUTT'; hostId: string; hostEnd?: 'START' | 'END' }; trimmed?: P2; note: string }
/**
 * Where one end of a new centre line a→b lands among the walls of its storey: the nearest wall it runs into (or short of)
 * within the snap reach, the contact on that wall's centre line, and the junction the contact makes.
 */
export function snapEnd(end: 'a' | 'b', a: P2, b: P2, half: number, hosts: ReadonlyArray<Pick<Wall, 'id' | 'start' | 'end' | 'thickness'>>, snapM: number): EndPlan {
  const u = unit(sub(b, a))
  const E = end === 'a' ? a : b
  const sE = end === 'a' ? 0 : len(sub(b, a))
  let best: { d: number; plan: EndPlan } | undefined
  for (const h of hosts) {
    const c = centreLine(h)
    const denom = crs(u, c.u)
    if (Math.abs(denom) < WALL_CONVENTIONS.parallelSin) continue
    // a + s·u = c.a + t·c.u
    const w = sub(c.a, a)
    const s = crs(w, c.u) / denom
    const t = crs(w, u) / denom
    const reach = snapM + c.half
    if (Math.abs(s - sE) > reach) continue
    if (t < -half - snapM || t > c.L + half + snapM) continue
    const P = add(a, mul(u, s))
    const d = Math.abs(s - sE)
    const inside = t - half > 0.02 && c.L - t - half > 0.02
    const atEnd: 'START' | 'END' | undefined = inside ? undefined : t <= c.L / 2 ? 'START' : 'END'
    // the contact at the host's own end: the corner the two walls share
    const plan: EndPlan = inside
      ? { at: P, junction: { kind: 'T', hostId: h.id }, trimmed: sub(P, mul(u, (end === 'a' ? -1 : 1) * c.half)), note: `runs ${(s - sE >= 0) === (end === 'b') ? 'on' : 'back'} ${d.toFixed(2)} m to ${h.id} (T)` }
      : { at: P, junction: { kind: 'CORNER', hostId: h.id, hostEnd: atEnd }, trimmed: sub(P, mul(u, (end === 'a' ? -1 : 1) * c.half)), note: `meets the ${atEnd?.toLowerCase()} of ${h.id} (corner)` }
    if (!best || d < best.d) best = { d, plan }
  }
  return best?.plan ?? { at: E, note: 'free end' }
}

/** The height a wall on this storey gets, and its top. */
export function storeyWallHeight(m: CanonicalBuildingModel, levelId: string, a: P2, b: P2): { height: number; top?: Wall['topProfile']; why: string } {
  const level = m.levels.find((l) => l.id === levelId)
  if (!level) return { height: INTERIOR_CONVENTIONS.heightM, why: 'no such storey: the interior convention' }
  const above = [...m.levels].filter((l) => l.elevation > level.elevation + 0.5).sort((p, q) => p.elevation - q.elevation)[0]
  if (above) {
    const slab = m.slabs.filter((s) => s.levelId === above.id).map((s) => s.thickness).sort((p, q) => q - p)[0]
    const floor = slab ?? WALL_CONVENTIONS.floorAboveM
    return { height: r6(Math.max(INTERIOR_CONVENTIONS.minHeightM, above.elevation - level.elevation - floor)), why: `under the floor of ${above.id} (${slab !== undefined ? `its slab ${slab} m` : `an ASSUMED ${floor} m floor`})` }
  }
  const mid = { x: (a.x + b.x) / 2, z: (a.z + b.z) / 2 }
  const covers = (f: { minX: number; maxX: number; minZ: number; maxZ: number }): boolean => mid.x > f.minX && mid.x < f.maxX && mid.z > f.minZ && mid.z < f.maxZ
  const roof = m.roofs.find((r) => covers(r.footprint) && r.kind !== 'FLAT')
  const planes = m.roofPlanes.filter((p) => { const xs = p.boundary.map((q) => q.x); const zs = p.boundary.map((q) => q.z); return covers({ minX: Math.min(...xs), maxX: Math.max(...xs), minZ: Math.min(...zs), maxZ: Math.max(...zs) }) })
  // a top storey above the ground one is under its roof: the wall rises to the roof's underside
  if (level.index >= 1 && roof) return { height: level.height, top: { kind: 'FOLLOW_ROOF', roofId: roof.id }, why: `the top storey: up to the underside of ${roof.id}` }
  if (level.index >= 1 && planes.length > 0) return { height: level.height, top: { kind: 'FOLLOW_ROOF_PLANES', planeIds: planes.map((p) => p.id) }, why: `the top storey: up to the underside of ${planes.map((p) => p.id).join(', ')}` }
  // a lone storey: the interior convention under the eaves of what covers it
  const eaves = [...(roof ? [roof.eaveOffset] : []), ...planes.map((p) => p.datum.y - level.elevation)]
  const top = eaves.length > 0 ? Math.min(...eaves) - INTERIOR_CONVENTIONS.underEavesM : level.height
  return { height: r6(Math.max(INTERIOR_CONVENTIONS.minHeightM, Math.min(INTERIOR_CONVENTIONS.heightM, top, level.height))), why: `a storey with nothing above but its roof: the interior convention ${INTERIOR_CONVENTIONS.heightM} m, under the eaves (ASSUMED)` }
}

const evidenceOf = (source: string, interpretation: string, properties: Record<string, Evidence['status']>): Evidence => ({ status: 'SOURCE_DERIVED', source, interpretation, properties } as Evidence)

/** The createWall command for a centre line on a storey, every junction choice tried until the model takes one. */
function placeWall(m: CanonicalBuildingModel, id: string, st: WallStatement, materialId: string | undefined, skip: ReadonlySet<string>): { commands: BuildingCommand[]; notes: string[]; a: P2; b: P2 } | { why: string } {
  const half = st.thicknessM / 2
  const hosts = m.walls.filter((w) => w.levelId === st.levelId && !skip.has(w.id))
  const snapM = st.snapM ?? WALL_CONVENTIONS.snapM
  const ea = snapEnd('a', st.a, st.b, half, hosts, snapM)
  const eb = snapEnd('b', st.a, st.b, half, hosts, snapM)
  const h = st.heightM !== undefined ? { height: st.heightM, why: 'stated' } as ReturnType<typeof storeyWallHeight> : storeyWallHeight(m, st.levelId, st.a, st.b)
  const props: Record<string, Evidence['status']> = { start: st.status?.position ?? 'SOURCE_DERIVED', end: st.status?.position ?? 'SOURCE_DERIVED', thickness: st.status?.thickness ?? 'SOURCE_DERIVED', height: st.heightM !== undefined ? 'SOURCE_DERIVED' : 'ASSUMED' }
  // the choices for each end, best first: the junction, then the end stopped at the other wall's face, then as stated
  const choices = (e: EndPlan): Array<{ at: P2; spec?: Record<string, unknown>; note: string }> => {
    if (!e.junction) return [{ at: e.at, note: e.note }]
    const j = e.junction
    const out: Array<{ at: P2; spec?: Record<string, unknown>; note: string }> = []
    if (j.kind === 'T') out.push({ at: e.at, spec: { kind: 'T', againstWallId: j.hostId }, note: e.note })
    if (j.kind === 'CORNER' && j.hostEnd) out.push({ at: e.at, spec: { kind: 'CORNER', with: { wallId: j.hostId, end: j.hostEnd }, owner: 'OTHER' }, note: e.note })
    out.push({ at: e.at, spec: { kind: 'BUTT', againstWallId: j.hostId }, note: `${e.note}, butt` })
    if (e.trimmed) out.push({ at: e.trimmed, note: `${e.note}, stopped at its face (no junction the model takes)` })
    return out
  }
  for (const ca of choices(ea)) {
    for (const cb of choices(eb)) {
      if (len(sub(cb.at, ca.at)) < WALL_CONVENTIONS.minLengthM) continue
      const f = faceLine(ca.at, cb.at, st.thicknessM)
      const cmd = { type: 'createWall', id, levelId: st.levelId, start: f.start, end: f.end, thickness: r6(st.thicknessM), height: r6(h.height), baseOffset: 0, kind: st.kind === 'EXTERIOR' ? 'EXTERIOR' : 'INTERIOR', ...(h.top ? { topProfile: h.top } : {}), ...(materialId ? { materialId } : {}), ...(ca.spec ? { startJunction: ca.spec } : {}), ...(cb.spec ? { endJunction: cb.spec } : {}), evidence: evidenceOf(st.source, `${st.why}; height: ${h.why}`, props) } as unknown as BuildingCommand
      const res = applyCommands(m, [cmd])
      if (res.failedAt === undefined) return { commands: [cmd], notes: [`start: ${ca.note}`, `end: ${cb.note}`, `height ${h.height.toFixed(2)} m (${h.why})`], a: ca.at, b: cb.at }
    }
  }
  return { why: `the model takes the wall with none of the junction choices at its ends (${ea.note}; ${eb.note})` }
}

export function bindAddWall(ctx: Ctx, p: CorrectionProposal): Bound | Refusal {
  const st = p.wall
  if (!st) return { status: 'INVALID', code: 'NO_WALL', why: 'ADD_WALL states a wall (centre line, thickness, storey); this one does not' }
  const m = ctx.model
  if (!m.levels.some((l) => l.id === st.levelId)) return { status: 'INVALID', code: 'NO_LEVEL', why: `no storey ${st.levelId}` }
  if (!(st.thicknessM >= 0.04 && st.thicknessM <= 0.8)) return { status: 'INVALID', code: 'WALL_THICKNESS', why: `thickness ${st.thicknessM} m is not a wall's` }
  if (len(sub(st.b, st.a)) < WALL_CONVENTIONS.minLengthM) return { status: 'INVALID', code: 'WALL_TOO_SHORT', why: `a wall of ${len(sub(st.b, st.a)).toFixed(2)} m` }
  const taken = new Set([...m.walls.map((w) => w.id), ...m.openings.map((o) => o.id)])
  let id = st.id ?? `pw-${p.proposalId.replace(/[^A-Za-z0-9_-]/g, '-').slice(-40)}`
  for (let n = 2; taken.has(id); n += 1) id = `${st.id ?? 'pw'}-${n}`
  const cmds: BuildingCommand[] = []
  let materialId: string | undefined
  if (st.kind === 'PARTITION') {
    materialId = 'mat-partition'
    if (!m.materials.some((x) => x.id === materialId)) cmds.push({ type: 'defineMaterial', id: materialId, name: 'Partition', color: '#d9d5cc' } as BuildingCommand)
  }
  const base = cmds.length > 0 ? applyCommands(m, cmds).model : m
  const placed = placeWall(base, id, st, materialId, new Set())
  if ('why' in placed) return { status: 'ROLLED_BACK', code: 'WALL_NOT_TAKEN', why: placed.why }
  const record = { source: { frameId: st.source, sourceByteHash: '' }, bound: { frameId: st.source, ids: [id], values: { lengthM: r6(len(sub(placed.b, placed.a))), thicknessM: st.thicknessM, snappedA: r6(len(sub(placed.a, st.a))), snappedB: r6(len(sub(placed.b, st.b))) } } }
  const measure = (working: CanonicalBuildingModel): { failure?: string; measure: { sourceVerified: boolean | null; why: string } } => {
    const w = working.walls.find((q) => q.id === id)
    if (!w) return { failure: `${id} was not built`, measure: { sourceVerified: false, why: 'the candidate lacks the wall' } }
    return { measure: { sourceVerified: null, why: `${id} (${st.kind}) ${len(sub(placed.b, placed.a)).toFixed(2)} m × ${st.thicknessM} m: ${placed.notes.join('; ')} — ${st.why}` } }
  }
  return { commands: [...cmds, ...placed.commands], allowed: [`walls:${id}`, `wallJunctions:${id}*`, ...(materialId ? [`materials:${materialId}`] : [])], expect: { kind: 'CUSTOM', measure }, record } as Bound
}

export function bindUpdateWall(ctx: Ctx, p: CorrectionProposal): Bound | Refusal {
  const st = p.wall
  const m = ctx.model
  const w = m.walls.find((q) => q.id === p.targetId)
  if (!st || !w) return { status: 'INVALID', code: !st ? 'NO_WALL' : 'UNKNOWN_TARGET', why: !st ? 'UPDATE_WALL states the wall' : `no wall ${p.targetId}` }
  const ops = m.openings.filter((o) => o.wallId === w.id)
  const old = centreLine(w)
  // the openings' centres in the plan, to be found again on the new line
  const centres = ops.map((o) => ({ o, c: add(old.a, mul(old.u, o.offset + o.width / 2)) }))
  // the wall without its own junctions is placed afresh (its openings come back under the same ids)
  const without: BuildingCommand[] = [{ type: 'removeFeature', targetId: w.id, cascade: true } as BuildingCommand]
  const res = applyCommands(m, without)
  if (res.failedAt !== undefined) return { status: 'ROLLED_BACK', code: 'COMMAND_REFUSED', why: `the wall could not be taken out to restate it` }
  const placed = placeWall(res.model, w.id, { ...st, levelId: w.levelId }, w.materialId, new Set())
  if ('why' in placed) return { status: 'ROLLED_BACK', code: 'WALL_NOT_TAKEN', why: placed.why }
  const nw = centreLine({ start: faceLine(placed.a, placed.b, st.thicknessM).start, end: faceLine(placed.a, placed.b, st.thicknessM).end, thickness: st.thicknessM })
  const back: BuildingCommand[] = []
  for (const { o, c } of centres) {
    const t = dot(sub(c, nw.a), nw.u)
    const off = t - o.width / 2
    if (off < WALL_CONVENTIONS.endMarginM || off + o.width > nw.L - WALL_CONVENTIONS.endMarginM || Math.abs(crs(sub(c, nw.a), nw.u)) > nw.half + 0.05) return { status: 'INVALID', code: 'OPENING_OFF_WALL', why: `opening ${o.id} would fall off the restated wall (at ${t.toFixed(2)} m of ${nw.L.toFixed(2)} m)` }
    back.push({ type: 'cutOpening', id: o.id, wallId: w.id, kind: o.kind, offset: r6(off), sill: o.sill, width: o.width, height: o.height, ...(o.head ? { head: o.head } : {}) } as BuildingCommand)
  }
  const fills = [...m.windows.filter((q) => ops.some((o) => o.id === q.openingId)), ...m.doors.filter((q) => ops.some((o) => o.id === q.openingId))]
  if (fills.length > 0) return { status: 'UNSUPPORTED_OPERATION', code: 'FILLED_OPENINGS', why: `wall ${w.id} holds ${fills.length} filled opening(s): restating it would drop their fills (not in this version)` }
  return { commands: [...without, ...placed.commands, ...back], allowed: [`walls:${w.id}`, `wallJunctions:*`, ...ops.map((o) => `openings:${o.id}`)], expect: { kind: 'CUSTOM', measure: (working: CanonicalBuildingModel) => (working.walls.some((q) => q.id === w.id) ? { measure: { sourceVerified: null, why: `${w.id} restated: ${placed.notes.join('; ')}` } } : { failure: `${w.id} is gone`, measure: { sourceVerified: false, why: 'the restated wall is not in the candidate' } }) }, record: { source: { frameId: st.source, sourceByteHash: '' }, bound: { frameId: st.source, ids: [w.id], values: { lengthM: r6(nw.L) } } } } as Bound
}

export function bindRemoveWall(ctx: Ctx, p: CorrectionProposal): Bound | Refusal {
  const w = ctx.model.walls.find((q) => q.id === p.targetId)
  if (!w) return { status: 'INVALID', code: 'UNKNOWN_TARGET', why: `no wall ${p.targetId}` }
  const ops = ctx.model.openings.filter((o) => o.wallId === w.id).map((o) => o.id)
  const fills = [...ctx.model.windows, ...ctx.model.doors].filter((f) => ops.includes(f.openingId)).map((f) => f.id)
  return { commands: [{ type: 'removeFeature', targetId: w.id, cascade: true } as BuildingCommand], allowed: [`walls:${w.id}`, `wallJunctions:*`, 'wallRings:*', ...ops.map((id) => `openings:${id}`), ...fills.flatMap((id) => [`windows:${id}`, `doors:${id}`]), 'surfaceRegions:*'], expect: { kind: 'CUSTOM', measure: (working: CanonicalBuildingModel) => (working.walls.some((q) => q.id === w.id) ? { failure: `${w.id} is still in the candidate`, measure: { sourceVerified: false, why: 'not removed' } } : { measure: { sourceVerified: null, why: `${w.id} removed with ${ops.length} opening(s)` } }) }, record: { bound: { frameId: p.frameId ?? '', ids: [w.id] } } } as Bound
}

export function bindAddDoor(ctx: Ctx, p: CorrectionProposal): Bound | Refusal {
  const st = p.wallOpening
  if (!st) return { status: 'INVALID', code: 'NO_OPENING', why: 'ADD_DOOR states the wall, the centre and the width' }
  const m = ctx.model
  const w = m.walls.find((q) => q.id === st.wallId)
  if (!w) return { status: 'INVALID', code: 'UNKNOWN_HOST', why: `no wall ${st.wallId}` }
  const c = centreLine(w)
  const t = dot(sub(st.centre, c.a), c.u)
  const across = Math.abs(crs(sub(st.centre, c.a), c.u))
  if (across > c.half + 0.25) return { status: 'INVALID', code: 'NOT_ON_WALL', why: `the door's centre is ${across.toFixed(2)} m off the centre line of ${w.id}` }
  const off = t - st.widthM / 2
  if (off < WALL_CONVENTIONS.endMarginM || off + st.widthM > c.L - WALL_CONVENTIONS.endMarginM) return { status: 'INVALID', code: 'OPENING_BEYOND_WALL', why: `a ${st.widthM.toFixed(2)} m opening centred ${t.toFixed(2)} m along ${w.id} (${c.L.toFixed(2)} m) does not fit inside it` }
  const clash = m.openings.find((o) => o.wallId === w.id && Math.min(o.offset + o.width, off + st.widthM) - Math.max(o.offset, off) > 0.02)
  if (clash) return { status: 'INVALID', code: 'OPENINGS_OVERLAP', why: `it would overlap ${clash.id} on ${w.id}` }
  const sill = st.kind === 'WINDOW' ? st.sillM ?? 0.9 : 0
  const height = r6(Math.min(st.heightM ?? (st.kind === 'WINDOW' ? 1.4 : WALL_CONVENTIONS.doorHeightM), w.height - sill - 0.1))
  if (!(height > 0.3)) return { status: 'INVALID', code: 'NO_HEIGHT', why: `${w.id} is too low (${w.height} m) for the opening` }
  const taken = new Set([...m.openings.map((o) => o.id), ...m.doors.map((d) => d.id), ...m.walls.map((x) => x.id)])
  let id = st.id ?? `pd-${p.proposalId.replace(/[^A-Za-z0-9_-]/g, '-').slice(-40)}`
  for (let n = 2; taken.has(id); n += 1) id = `${st.id ?? 'pd'}-${n}`
  const props: Record<string, Evidence['status']> = { offset: 'SOURCE_DERIVED', width: 'SOURCE_DERIVED', height: st.heightM !== undefined ? 'SOURCE_DERIVED' : 'ASSUMED', sill: st.kind === 'WINDOW' && st.sillM === undefined ? 'ASSUMED' : 'SOURCE_DERIVED' }
  const cmds: BuildingCommand[] = [{ type: 'cutOpening', id, wallId: w.id, kind: st.kind === 'WINDOW' ? 'WINDOW' : 'DOOR', offset: r6(off), sill, width: r6(st.widthM), height, evidence: evidenceOf(st.source, st.why, props) } as BuildingCommand]
  const leaf = st.kind === 'DOOR' && st.leaf !== false
  // the leaf's frame sits inside the wall's thickness, centred (a thin partition holds a shallower frame)
  const frameDepth = r6(Math.max(0.03, Math.min(0.1, w.thickness - 0.02)))
  if (leaf) cmds.push({ type: 'placeDoor', id: `${id}-leaf`, openingId: id, hingeSide: st.hinge ?? 'LEFT', usage: w.kind === 'INTERIOR' ? 'INTERIOR' : 'SERVICE', leafThickness: r6(Math.min(0.04, frameDepth * 0.6)), frameDepth, frameInset: r6(Math.max(0, (w.thickness - frameDepth) / 2)) } as BuildingCommand)
  const measure = (working: CanonicalBuildingModel): { failure?: string; measure: { sourceVerified: boolean | null; why: string } } => {
    const o = working.openings.find((q) => q.id === id)
    if (!o) return { failure: `${id} was not cut`, measure: { sourceVerified: false, why: 'the candidate lacks the opening' } }
    return { measure: { sourceVerified: null, why: `${st.kind.toLowerCase()} ${id} ${st.widthM.toFixed(2)} m in ${w.id} at ${off.toFixed(2)} m — ${st.why}` } }
  }
  return { commands: cmds, allowed: [`openings:${id}`, ...(leaf ? [`doors:${id}-leaf`] : [])], expect: { kind: 'CUSTOM', measure }, record: { source: { frameId: st.source, sourceByteHash: '' }, bound: { frameId: st.source, hostId: w.id, ids: [id], values: { offsetM: r6(off), widthM: st.widthM } } } } as Bound
}
