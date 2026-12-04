/**
 * Stage H8 — the numeric plan read RECONCILED with the analyzer's own reading of the plan, deterministically.
 *
 * The read (`plan-read.ts`) is stated in the plan's own frame, anchored to its printed overall dimensions. The analyzer
 * has its own anchor for the same storey: the outline of the body that stands (LOCAL's metric layer, or the outline the
 * massing traced) and the sheet → model map it was registered with. The read is put into the model's frame by THAT
 * anchor: the sheet's axes give the directions (a plan is never re-oriented by the read), and the box of the read's
 * outer faces is laid on the box of the storey's exterior walls. The two boxes are themselves a witness: within
 * `frameAgreeM` the frame is AGREED; within `frameStretchShare` it is taken with each axis stretched onto the model's
 * (named); beyond, the frame is DISPUTED and nothing of the read is placed.
 *
 * Every element of the read then stands like a property of the structure read (`structure.ts`):
 *   AGREED       a witness that is not the read says the same — the plan skeleton's ink reading, a partition or opening
 *                the model already has, the plan sheet's own wall ink along the line (or its gap at a door), the model's
 *                exterior wall on that line, a printed area the metric read found;
 *   UNWITNESSED  nothing else speaks of it and nothing contradicts it — taken where the model has nothing, named;
 *   DISPUTED     a witness says otherwise (the sheet draws no wall where the read puts a partition, a solid wall where it
 *                puts a door; no exterior wall of the model on the read's exterior line) — NOT taken, both on the record.
 * What may be BUILT from it (`planReadProposals`): partitions and their doors, through the wall operations, on a storey
 * where the model has no interior walls (any not disputed), and elsewhere only partitions and doors the sheet's ink
 * witnesses and the model lacks. Exterior walls and windows are reported (with their errors), not rebuilt here: the
 * body's outline stands.
 *
 * Nothing here knows a house.
 */
import type { CanonicalBuildingModel } from '@buildapp/model'
import type { Raster } from '@buildapp/source-cv'
import type { PlanPoint, PlanReadResult } from './plan-read.js'
import { PLAN_SKELETON } from './plan-skeleton.js'
import type { WallInk } from './plan-skeleton.js'
import type { InteriorObservation } from './correct/interior.js'
import type { CorrectionProposal } from './correct/execute.js'
import { centreLine } from './correct/walls.js'

export const PLAN_RECONCILE_VERSION = '1.1.0' as const
export const PLAN_RECONCILE = {
  /** the read's frame and the storey's walled box agree within this (metres, per axis) or this share */
  frameAgreeM: 0.12,
  frameAgreeShare: 0.012,
  /** beyond agreement, up to this share per axis the read is stretched onto the model's box (named); beyond, DISPUTED */
  frameStretchShare: 0.05,
  /** a sheet axis must map to a model axis within this (|sin|): the plan is not re-oriented */
  axisSin: 0.035,
  /** two parallel wall lines are the same wall within this across (plus their half thicknesses) … */
  sameLineM: 0.18,
  /** … over this share of the shorter */
  overlapShare: 0.5,
  /** an exterior wall of the read lies on the model's within this across */
  exteriorLineM: 0.3,
  /** two openings are one within this between their centres */
  sameOpeningM: 0.6,
  /** ink: stations along a line where the wall colour (or the reader's dark ink) lies within the line's half thickness + this many px */
  inkSlackPx: 2,
  inkAgree: 0.6,
  inkContradict: 0.25,
  /** a door's span drawn solid over this share is a wall, not a door; open under this share is a gap */
  doorSolid: 0.85,
  doorGap: 0.4,
  /** a printed area the metric read found within this (m²) */
  areaSameM2: 0.06,
} as const

type P2 = { x: number; z: number }
export type Standing = 'AGREED' | 'UNWITNESSED' | 'DISPUTED'
/** The plan sheet the read was made on, as the analyzer registered it (only for the ink witness). */
export type SheetWitness = { frameId: string; raster: Raster; toPixel: (x: number, z: number) => { x: number; y: number }; mPerPx: number; ink: WallInk }
/** The analyzer's anchor for one storey: which way the sheet's axes run in the model, and the storey to lay the read on. */
export type StoreyAnchor = { levelId: string; sheetX: P2; sheetY: P2; basis: string; sheet?: SheetWitness }
export type ReconciledWall = { id: string; kind: 'EXTERIOR' | 'PARTITION'; a: P2; b: P2; thicknessM: number; rooms: string[]; standing: Standing; witnesses: string[]; why: string; ink?: number; match?: { id: string; acrossCm: number; endsCm?: [number, number] } }
export type ReconciledOpening = { id: string; kind: string; wallId: string; centre: P2; widthM: number; heightM?: number; sillM?: number; swing: string; standing: Standing; witnesses: string[]; why: string; ink?: number; match?: { id: string; centreCm: number; widthCm: number } }
export type ReconciledRoom = { id: string; name: string; printedAreaM2: number | null; polygonAreaM2?: number; polygon?: P2[]; standing: Standing; witnesses: string[]; why: string; model?: { id: string; areaM2: number } }
export type StoreyReconcile = {
  version: string
  frameId: string
  storey: string
  levelId: string
  frame: { standing: Standing; readM: [number, number]; modelM: [number, number]; stretch: [number, number]; basis: string; why: string }
  walls: ReconciledWall[]
  openings: ReconciledOpening[]
  rooms: ReconciledRoom[]
  stairs: Array<{ id: string; polygon: P2[]; standing: Standing; why: string }>
  /** plan-read/2: every roof of the read in the model's frame, against the roofs the model holds over that footprint */
  roofs: ReconciledRoof[]
  counts: Record<Standing, number>
}
export type ReconciledRoof = { id: string; kind: string; ridge: 'X' | 'Z' | 'NONE'; footprint: { minX: number; maxX: number; minZ: number; maxZ: number }; eavesM: number | null; ridgeM: number | null; status: { eaves: string; ridge: string }; meets: Array<{ roofId: string; how: string }>; model: Array<{ id: string; kind: string; overlap: number; eavesM: number; ridgeAxis?: string }>; standing: Standing; why: string }

const r3 = (v: number): number => Math.round(v * 1000) / 1000
const sub = (p: P2, q: P2): P2 => ({ x: p.x - q.x, z: p.z - q.z })
const add = (p: P2, q: P2): P2 => ({ x: p.x + q.x, z: p.z + q.z })
const mul = (p: P2, k: number): P2 => ({ x: p.x * k, z: p.z * k })
const dot = (p: P2, q: P2): number => p.x * q.x + p.z * q.z
const crs = (p: P2, q: P2): number => p.x * q.z - p.z * q.x
const len = (p: P2): number => Math.hypot(p.x, p.z)
const unit = (p: P2): P2 => mul(p, 1 / Math.max(1e-12, len(p)))

/** The box of a storey's exterior walls (their material, both faces). */
export function storeyBox(m: CanonicalBuildingModel, levelId: string): { minX: number; maxX: number; minZ: number; maxZ: number } | undefined {
  // the walls of the storey's rings (a return or a screen wall standing outside every ring is not the walled box)
  const ringed = new Set(m.wallRings.filter((r) => r.levelId === levelId).flatMap((r) => r.wallIds))
  const all = m.walls.filter((w) => w.levelId === levelId && w.kind === 'EXTERIOR')
  // without rings (a LOCAL model), a run shorter than 1.5 m (a return, a pier) does not set the walled box either
  const long = all.filter((w) => Math.hypot(w.end.x - w.start.x, w.end.z - w.start.z) >= 1.5)
  const ws = all.some((w) => ringed.has(w.id)) ? all.filter((w) => ringed.has(w.id)) : long.length >= 3 ? long : all
  if (ws.length === 0) return undefined
  const pts = ws.flatMap((w) => { const c = centreLine(w); const n = { x: -c.u.z * c.half, z: c.u.x * c.half }; return [add(c.a, n), sub(c.a, n), add(c.b, n), sub(c.b, n)] })
  return { minX: Math.min(...pts.map((p) => p.x)), maxX: Math.max(...pts.map((p) => p.x)), minZ: Math.min(...pts.map((p) => p.z)), maxZ: Math.max(...pts.map((p) => p.z)) }
}

/** The map from the read's frame (metres, x right / y down the sheet) to the model, or why there is none. */
export function readToModel(read: PlanReadResult, box: { minX: number; maxX: number; minZ: number; maxZ: number }, anchor: StoreyAnchor): { map: (x: number, y: number) => P2; frame: StoreyReconcile['frame'] } | { frame: StoreyReconcile['frame'] } {
  const C = PLAN_RECONCILE
  const W = read.frame.widthM.v as number
  const D = read.frame.depthM.v as number
  const ux = unit(anchor.sheetX)
  const uy = unit(anchor.sheetY)
  const axisOf = (u: P2): 'x' | 'z' | undefined => (Math.abs(u.z) <= C.axisSin ? 'x' : Math.abs(u.x) <= C.axisSin ? 'z' : undefined)
  const [ax, ay] = [axisOf(ux), axisOf(uy)]
  const modelW = ax === 'x' ? box.maxX - box.minX : box.maxZ - box.minZ
  const modelD = ay === 'x' ? box.maxX - box.minX : box.maxZ - box.minZ
  const base = { readM: [r3(W), r3(D)] as [number, number], modelM: [r3(modelW), r3(modelD)] as [number, number], basis: anchor.basis }
  if (!ax || !ay || ax === ay) return { frame: { ...base, standing: 'DISPUTED', stretch: [1, 1], why: `the plan sheet's axes do not run along the model's (${anchor.basis}): the read is not placed` } }
  const kx = modelW / W
  const ky = modelD / D
  const ok = (k: number, ext: number): 'AGREED' | 'STRETCH' | 'NO' => (Math.abs(k * ext - ext) <= Math.max(C.frameAgreeM, C.frameAgreeShare * ext) ? 'AGREED' : Math.abs(k - 1) <= C.frameStretchShare ? 'STRETCH' : 'NO')
  const [okx, oky] = [ok(kx, W), ok(ky, D)]
  if (okx === 'NO' || oky === 'NO') return { frame: { ...base, standing: 'DISPUTED', stretch: [r3(kx), r3(ky)], why: `the read's frame ${W} × ${D} m (${read.frame.anchor || 'no anchor named'}) against the storey's walled box ${modelW.toFixed(2)} × ${modelD.toFixed(2)} m: more than ${(C.frameStretchShare * 100).toFixed(0)} % apart on ${okx === 'NO' ? 'the sheet\'s width' : 'the sheet\'s depth'}; the read is not placed` } }
  const agreed = okx === 'AGREED' && oky === 'AGREED'
  const [sx, sy] = agreed ? [1, 1] : [kx, ky]
  // the read's box laid on the model's: its least corner (wherever the sheet's axes point) on the box's min corner
  const o = { x: box.minX - Math.min(0, ux.x * W * sx) - Math.min(0, uy.x * D * sy), z: box.minZ - Math.min(0, ux.z * W * sx) - Math.min(0, uy.z * D * sy) }
  const map = (x: number, y: number): P2 => add(o, add(mul(ux, x * sx), mul(uy, y * sy)))
  return { map, frame: { ...base, standing: agreed ? 'AGREED' : 'UNWITNESSED', stretch: [r3(sx), r3(sy)], why: agreed ? `the read's frame ${W} × ${D} m (${read.frame.anchor || 'no anchor named'}) is the storey's walled box ${modelW.toFixed(2)} × ${modelD.toFixed(2)} m within ${Math.max(C.frameAgreeM, C.frameAgreeShare * Math.max(W, D)).toFixed(2)} m` : `the read's frame ${W} × ${D} m is ${(Math.abs(kx - 1) * 100).toFixed(1)} % / ${(Math.abs(ky - 1) * 100).toFixed(1)} % off the storey's walled box ${modelW.toFixed(2)} × ${modelD.toFixed(2)} m: taken stretched onto the model's (the analyzer's scale is the anchor)` } }
}

/** The share of stations along a model line where the sheet draws wall ink within the line's half thickness. */
export function inkAlong(sheet: SheetWitness, a: P2, b: P2, halfM: number, skip: ReadonlyArray<[number, number]> = []): number | undefined {
  const pa = sheet.toPixel(a.x, a.z)
  const pb = sheet.toPixel(b.x, b.z)
  const L = Math.hypot(pb.x - pa.x, pb.y - pa.y)
  if (L < 4) return undefined
  const [ux, uy] = [(pb.x - pa.x) / L, (pb.y - pa.y) / L]
  const [nx, ny] = [-uy, ux]
  const reach = Math.max(1, Math.round(halfM / sheet.mPerPx)) + PLAN_RECONCILE.inkSlackPx
  const r = sheet.raster
  const T = PLAN_SKELETON.colourTol
  const isInk = (x: number, y: number): boolean => {
    const [xi, yi] = [Math.round(x), Math.round(y)]
    if (xi < 0 || yi < 0 || xi >= r.width || yi >= r.height) return false
    const i = (yi * r.width + xi) * 4
    const [R, G, B] = [r.data[i], r.data[i + 1], r.data[i + 2]]
    if (sheet.ink.filled && Math.abs(R - sheet.ink.rgb[0]) <= T && Math.abs(G - sheet.ink.rgb[1]) <= T && Math.abs(B - sheet.ink.rgb[2]) <= T) return true
    return 0.299 * R + 0.587 * G + 0.114 * B < 95 && Math.max(R, G, B) - Math.min(R, G, B) < 70
  }
  // the ends are skipped by the half thickness of what they meet (a wall's end lies in another wall's ink anyway)
  const trim = Math.min(L * 0.15, reach + 2)
  let n = 0
  let hit = 0
  for (let s = trim; s <= L - trim; s += 2) {
    const sm = (s / L) * len(sub(b, a))
    if (skip.some(([p, q]) => sm >= p && sm <= q)) continue
    n += 1
    for (let d = -reach; d <= reach; d += 1) if (isInk(pa.x + ux * s + nx * d, pa.y + uy * s + ny * d)) { hit += 1; break }
  }
  return n >= 4 ? r3(hit / n) : undefined
}

const toP2 = (map: (x: number, y: number) => P2, p: PlanPoint): P2 => map(p.x.v as number, p.y.v as number)
/** Two segments on one wall line: the across distance and the overlap as a share of the shorter. */
function sameLine(a0: P2, a1: P2, b0: P2, b1: P2): { across: number; overlap: number; ends: [number, number] } | undefined {
  const ua = unit(sub(a1, a0))
  const ub = unit(sub(b1, b0))
  if (Math.abs(crs(ua, ub)) > 0.2) return undefined
  const across = Math.abs(crs(sub(b0, a0), ua) + crs(sub(b1, a0), ua)) / 2
  const La = len(sub(a1, a0))
  const t0 = dot(sub(b0, a0), ua)
  const t1 = dot(sub(b1, a0), ua)
  const [lo, hi] = [Math.min(t0, t1), Math.max(t0, t1)]
  const ov = Math.min(La, hi) - Math.max(0, lo)
  const ends: [number, number] = [Math.abs(lo - 0), Math.abs(hi - La)]
  return { across, overlap: ov / Math.max(1e-6, Math.min(La, hi - lo)), ends }
}

/** A room as the project page lists it (its number on the plan, its name, its area). */
export type PageRoom = { index?: number; label: string; area?: number; storey?: string }
export type ReconcileInput = { read: PlanReadResult; model: CanonicalBuildingModel; anchor: StoreyAnchor; skeleton?: InteriorObservation; metricAreas?: readonly number[]; /** the page's room table (a source text the read was not given): a room's polygon held against its listed area */ pageRooms?: readonly PageRoom[] }

/** The page's room for a room of the read: by the number the plan prints in it, else by its name, on the same storey. */
export function pageRoomOf(name: string, storey: string, rooms: readonly PageRoom[]): PageRoom | undefined {
  const same = (q: PageRoom): boolean => !q.storey || q.storey === storey || (storey === 'UPPER' && q.storey === 'ATTIC') || (storey === 'ATTIC' && q.storey === 'UPPER')
  const n = /^\s*(\d{1,2})\b/.exec(name)?.[1]
  if (n) { const hit = rooms.filter((q) => same(q) && q.index === Number(n)); if (hit.length === 1) return hit[0] }
  const t = name.trim().toLowerCase()
  const byName = rooms.filter((q) => same(q) && q.label.trim().toLowerCase() === t)
  return byName.length === 1 ? byName[0] : undefined
}

export function reconcilePlanRead(x: ReconcileInput): StoreyReconcile {
  const C = PLAN_RECONCILE
  const { read, model: m, anchor } = x
  const empty = (frame: StoreyReconcile['frame']): StoreyReconcile => ({ version: PLAN_RECONCILE_VERSION, frameId: read.frameId, storey: read.storey, levelId: anchor.levelId, frame, walls: [], openings: [], rooms: [], stairs: [], roofs: [], counts: { AGREED: 0, UNWITNESSED: 0, DISPUTED: 0 } })
  const box = storeyBox(m, anchor.levelId)
  if (!box) return empty({ standing: 'DISPUTED', readM: [read.frame.widthM.v ?? 0, read.frame.depthM.v ?? 0], modelM: [0, 0], stretch: [1, 1], basis: anchor.basis, why: `the model has no exterior wall on ${anchor.levelId}: nothing to lay the read on` })
  // the trust policy: a read that does not close as a house (beyond 5 %) replaces nothing; the analyzer's own stays
  if (read.closure?.state === 'DISPUTED') return empty({ standing: 'DISPUTED', readM: [read.frame.widthM.v ?? 0, read.frame.depthM.v ?? 0], modelM: [0, 0], stretch: [1, 1], basis: anchor.basis, why: `the read does not close: ${read.closure.why}` })
  const placed = readToModel(read, box, anchor)
  if (!('map' in placed)) return empty(placed.frame)
  const map = placed.map
  const sheet = anchor.sheet && anchor.sheet.frameId === read.frameId ? anchor.sheet : undefined
  const levelWalls = m.walls.filter((w) => w.levelId === anchor.levelId)
  const exterior = levelWalls.filter((w) => w.kind === 'EXTERIOR').map((w) => ({ w, c: centreLine(w) }))
  const interior = levelWalls.filter((w) => w.kind === 'INTERIOR').map((w) => ({ w, c: centreLine(w) }))
  const doorsOf = (wallId: string): Array<[number, number]> => read.openings.filter((o) => o.wallId === wallId).map((o) => [(o.offsetM.v as number) - 0.05, (o.offsetM.v as number) + (o.widthM.v as number) + 0.05])
  const sk = x.skeleton
  // walls
  const walls: ReconciledWall[] = read.walls.map((rw) => {
    const a = toP2(map, rw.from)
    const b = toP2(map, rw.to)
    const t = rw.thicknessM.v as number
    const base = { id: rw.id, kind: rw.kind, a, b, thicknessM: t, rooms: rw.rooms }
    if (rw.kind === 'EXTERIOR') {
      const hit = exterior.map(({ w, c }) => ({ w, s: sameLine(a, b, c.a, c.b) })).filter((q) => q.s && q.s.across <= C.exteriorLineM && q.s.overlap >= 0.6).sort((p, q) => (p.s?.across ?? 9) - (q.s?.across ?? 9))[0]
      return hit?.s ? { ...base, standing: 'AGREED' as Standing, witnesses: ['MODEL_EXTERIOR_WALL'], why: `on the model's exterior wall ${hit.w.id} (${(hit.s.across * 100).toFixed(0)} cm across)`, match: { id: hit.w.id, acrossCm: Math.round(hit.s.across * 100), endsCm: [Math.round(hit.s.ends[0] * 100), Math.round(hit.s.ends[1] * 100)] as [number, number] } } : { ...base, standing: 'DISPUTED' as Standing, witnesses: ['MODEL_EXTERIOR_WALL'], why: 'no exterior wall of the model lies on this line: the body\'s outline stands, the read\'s wall is not taken' }
    }
    const witnesses: string[] = []
    const notes: string[] = []
    let match: ReconciledWall['match']
    const same = (segs: Array<{ id: string; a: P2; b: P2; half: number }>, label: string): void => {
      const hit = segs.map((q) => ({ q, s: sameLine(a, b, q.a, q.b) })).filter((q) => q.s && q.s.across <= C.sameLineM + q.q.half + t / 2 && q.s.overlap >= C.overlapShare).sort((p, q) => (p.s?.across ?? 9) - (q.s?.across ?? 9))[0]
      if (hit?.s) { witnesses.push(label); notes.push(`${label.toLowerCase().replace(/_/g, ' ')} ${hit.q.id} (${(hit.s.across * 100).toFixed(0)} cm across)`); match ??= { id: hit.q.id, acrossCm: Math.round(hit.s.across * 100), endsCm: [Math.round(hit.s.ends[0] * 100), Math.round(hit.s.ends[1] * 100)] } }
    }
    if (sk) same(sk.walls.map((q) => ({ id: q.id, a: q.axis === 'X' ? { x: q.from, z: q.at } : { x: q.at, z: q.from }, b: q.axis === 'X' ? { x: q.to, z: q.at } : { x: q.at, z: q.to }, half: q.thicknessM / 2 })), 'PLAN_SKELETON')
    same(interior.map(({ w, c }) => ({ id: w.id, a: c.a, b: c.b, half: c.half })), 'MODEL_PARTITION')
    // a "partition" on a wall the model holds as exterior (a party wall between a garage and the house) is that wall
    same(exterior.map(({ w, c }) => ({ id: w.id, a: c.a, b: c.b, half: c.half })), 'MODEL_EXTERIOR_WALL')
    const ink = sheet ? inkAlong(sheet, a, b, t / 2, doorsOf(rw.id)) : undefined
    if (ink !== undefined && ink >= C.inkAgree) { witnesses.push('PLAN_INK'); notes.push(`the sheet draws wall ink along ${(ink * 100).toFixed(0)} % of it`) }
    if (witnesses.length > 0) return { ...base, standing: 'AGREED' as Standing, witnesses, why: notes.join('; '), ...(ink !== undefined ? { ink } : {}), ...(match ? { match } : {}) }
    if (ink !== undefined && ink <= C.inkContradict && sheet?.ink.filled) return { ...base, standing: 'DISPUTED' as Standing, witnesses: ['PLAN_INK'], why: `the sheet draws wall ink along only ${(ink * 100).toFixed(0)} % of the line where the read puts a partition: not taken`, ink }
    return { ...base, standing: 'UNWITNESSED' as Standing, witnesses: [], why: `no witness speaks of it${ink !== undefined ? ` (ink along ${(ink * 100).toFixed(0)} %, between the bounds)` : sheet ? '' : ' (no registered sheet of this read to look at)'}; nothing contradicts it`, ...(ink !== undefined ? { ink } : {}) }
  })
  const wallById = new Map(walls.map((w) => [w.id, w]))
  // openings
  const modelOpenings = m.openings.flatMap((o) => { const w = levelWalls.find((q) => q.id === o.wallId); if (!w) return []; const c = centreLine(w); return [{ o, centre: add(c.a, mul(c.u, o.offset + o.width / 2)), w }] })
  const openings: ReconciledOpening[] = read.openings.flatMap((ro) => {
    const w = wallById.get(ro.wallId)
    const rw = read.walls.find((q) => q.id === ro.wallId)
    if (!w || !rw) return []
    const u = unit(sub(w.b, w.a))
    const Lr = Math.hypot((rw.to.x.v as number) - (rw.from.x.v as number), (rw.to.y.v as number) - (rw.from.y.v as number))
    const k = len(sub(w.b, w.a)) / Math.max(1e-6, Lr)
    const off = (ro.offsetM.v as number) * k
    const width = (ro.widthM.v as number) * k
    const centre = add(w.a, mul(u, off + width / 2))
    const base = { id: ro.id, kind: ro.kind, wallId: ro.wallId, centre, widthM: r3(width), ...(ro.heightM.v !== null ? { heightM: ro.heightM.v } : {}), ...(ro.sillM.v !== null ? { sillM: ro.sillM.v } : {}), swing: ro.swing }
    const witnesses: string[] = []
    const notes: string[] = []
    let match: ReconciledOpening['match']
    const near = modelOpenings.map((q) => ({ q, d: len(sub(q.centre, centre)) })).filter((q) => q.d <= C.sameOpeningM).sort((p, q) => p.d - q.d)[0]
    if (near) { witnesses.push('MODEL_OPENING'); notes.push(`the model's opening ${near.q.o.id} (${(near.d * 100).toFixed(0)} cm off)`); match = { id: near.q.o.id, centreCm: Math.round(near.d * 100), widthCm: Math.round((near.q.o.width - width) * 100) } }
    if (sk && w.kind === 'PARTITION') {
      const sd = sk.doors.map((d) => ({ d, c: d.axis === 'X' ? { x: (d.from + d.to) / 2, z: d.at } : { x: d.at, z: (d.from + d.to) / 2 } })).map((q) => ({ ...q, dist: len(sub(q.c, centre)) })).filter((q) => q.dist <= C.sameOpeningM).sort((p, q) => p.dist - q.dist)[0]
      if (sd) { witnesses.push('PLAN_SKELETON'); notes.push(`the plan skeleton's door gap ${sd.d.id} (${(sd.dist * 100).toFixed(0)} cm off)`); match ??= { id: sd.d.id, centreCm: Math.round(sd.dist * 100), widthCm: Math.round((sd.d.to - sd.d.from - width) * 100) } }
    }
    const ink = sheet ? inkAlong(sheet, add(w.a, mul(u, off + 0.06)), add(w.a, mul(u, off + width - 0.06)), w.thicknessM / 2) : undefined
    if (ink !== undefined && ink <= C.doorGap && w.kind === 'PARTITION') { witnesses.push('PLAN_INK_GAP'); notes.push(`the sheet's wall ink stops over the opening (${(ink * 100).toFixed(0)} % drawn)`) }
    if (witnesses.length > 0) return [{ ...base, standing: 'AGREED' as Standing, witnesses, why: notes.join('; '), ...(ink !== undefined ? { ink } : {}), ...(match ? { match } : {}) }]
    if (ink !== undefined && ink >= C.doorSolid && w.kind === 'PARTITION' && sheet?.ink.filled) return [{ ...base, standing: 'DISPUTED' as Standing, witnesses: ['PLAN_INK'], why: `the sheet draws the wall solid over ${(ink * 100).toFixed(0)} % of the opening's span: not taken`, ink }]
    return [{ ...base, standing: 'UNWITNESSED' as Standing, witnesses: [], why: 'no witness speaks of it; nothing contradicts it', ...(ink !== undefined ? { ink } : {}) }]
  })
  // rooms: the printed area against the metric read's printed areas; the polygon against the model's rooms
  const rooms: ReconciledRoom[] = read.rooms.map((rr) => {
    const polygon = rr.polygon ? rr.polygon.map((p) => toP2(map, p)) : undefined
    const page = pageRoomOf(rr.name, read.storey, x.pageRooms ?? [])
    const pa = rr.printedAreaM2.v ?? (page?.area ?? null)
    const metric = rr.printedAreaM2.v !== null && (x.metricAreas ?? []).some((q) => Math.abs(q - (rr.printedAreaM2.v as number)) <= C.areaSameM2)
    const cen = polygon ? { x: polygon.reduce((s, p) => s + p.x, 0) / polygon.length, z: polygon.reduce((s, p) => s + p.z, 0) / polygon.length } : undefined
    const inside = (pt: P2, poly: ReadonlyArray<P2>): boolean => { let c = false; for (let i = 0, j = poly.length - 1; i < poly.length; j = i++) { const [pi, pj] = [poly[i], poly[j]]; if (pi.z > pt.z !== pj.z > pt.z && pt.x < ((pj.x - pi.x) * (pt.z - pi.z)) / (pj.z - pi.z) + pi.x) c = !c } return c }
    const mr = cen ? m.rooms.find((q) => q.levelId === anchor.levelId && inside(cen, q.polygon)) : undefined
    const area = (poly: ReadonlyArray<P2>): number => { let s = 0; for (let i = 0; i < poly.length; i += 1) { const [p, q] = [poly[i], poly[(i + 1) % poly.length]]; s += p.x * q.z - q.x * p.z } return Math.abs(s) / 2 }
    const modelOf = mr ? { model: { id: mr.id, areaM2: r3(area(mr.polygon)) } } : {}
    const base = { id: rr.id, name: page ? `${rr.name} ${page.label}`.trim() : rr.name, printedAreaM2: pa, ...(rr.polygonAreaM2 !== undefined ? { polygonAreaM2: rr.polygonAreaM2 } : {}), ...(polygon ? { polygon } : {}), ...modelOf }
    // the page's listed area against the read's polygon (in metres of the read, before any stretch): two sources, one room
    if (page?.area !== undefined && rr.polygonAreaM2 !== undefined) {
      const tol = Math.max(0.6, 0.08 * page.area)
      const d = rr.polygonAreaM2 - page.area
      return Math.abs(d) <= tol ? { ...base, standing: 'AGREED' as Standing, witnesses: ['PAGE_ROOM_TABLE', ...(metric ? ['METRIC_READ_AREA'] : [])], why: `the page lists room ${page.index ?? ''} ${page.label} at ${page.area} m²; the read's polygon covers ${rr.polygonAreaM2.toFixed(2)} m²` } : { ...base, standing: 'DISPUTED' as Standing, witnesses: ['PAGE_ROOM_TABLE'], why: `the page lists room ${page.index ?? ''} ${page.label} at ${page.area} m²; the read's polygon covers ${rr.polygonAreaM2.toFixed(2)} m² (${d > 0 ? '+' : ''}${d.toFixed(2)} m²): the polygon is not the room` }
    }
    return { ...base, standing: metric ? 'AGREED' as Standing : 'UNWITNESSED' as Standing, witnesses: metric ? ['METRIC_READ_AREA'] : [], why: metric ? `the independent metric read found the printed area ${pa} m² on this storey's plans` : pa !== null ? `area ${pa} m² (${page ? 'the page\'s table' : 'the read'}) with no polygon to hold it against` : 'no printed area read' }
  })
  const stairs = read.stairs.map((s) => ({ id: s.id, polygon: s.polygon.map((p) => toP2(map, p)), standing: (m.stairs.some((q) => q.levelId === anchor.levelId) ? 'AGREED' : 'UNWITNESSED') as Standing, why: m.stairs.some((q) => q.levelId === anchor.levelId) ? 'the model has a stair on this storey' : 'the model has no stair on this storey' }))
  const counts: Record<Standing, number> = { AGREED: 0, UNWITNESSED: 0, DISPUTED: 0 }
  for (const q of [...walls, ...openings, ...rooms]) counts[q.standing] += 1
  // roofs: the footprint in the model, the model's roofs over it (legacy roofs and roof planes), heights and form held against them
  const ground = [...m.levels].sort((p2, q2) => p2.elevation - q2.elevation)[0]?.elevation ?? 0
  const roofs: ReconciledRoof[] = (read.roofs ?? []).map((rf) => {
    const pts = rf.covers.map((p) => toP2(map, p))
    const fp = { minX: Math.min(...pts.map((p) => p.x)), maxX: Math.max(...pts.map((p) => p.x)), minZ: Math.min(...pts.map((p) => p.z)), maxZ: Math.max(...pts.map((p) => p.z)) }
    const areaOf = (r: typeof fp): number => Math.max(0, r.maxX - r.minX) * Math.max(0, r.maxZ - r.minZ)
    const inter = (r: typeof fp): number => areaOf({ minX: Math.max(r.minX, fp.minX), maxX: Math.min(r.maxX, fp.maxX), minZ: Math.max(r.minZ, fp.minZ), maxZ: Math.min(r.maxZ, fp.maxZ) })
    const lv = (id: string): number => m.levels.find((l) => l.id === id)?.elevation ?? 0
    const legacy = m.roofs.map((q) => ({ id: q.id, kind: q.kind, overlap: inter(q.footprint) / Math.max(1e-6, areaOf(fp)), eavesM: Math.round((lv(q.levelId) + q.eaveOffset - ground) * 100) / 100, ridgeAxis: q.ridgeAxis }))
    const planes = m.roofPlanes.map((q) => { const xs = q.boundary.map((b) => b.x); const zs = q.boundary.map((b) => b.z); const r = { minX: Math.min(...xs), maxX: Math.max(...xs), minZ: Math.min(...zs), maxZ: Math.max(...zs) }; return { id: q.id, kind: 'PLANE', overlap: inter(r) / Math.max(1e-6, areaOf(fp)), eavesM: Math.round((q.datum.y - ground) * 100) / 100 } })
    const over = [...legacy, ...planes].filter((q) => q.overlap >= 0.25).map((q) => ({ ...q, overlap: r3(q.overlap) }))
    const ridge: ReconciledRoof['ridge'] = rf.ridge === 'NONE' ? 'NONE' : (Math.abs(dot(rf.ridge === 'X' ? anchor.sheetX : anchor.sheetY, { x: 1, z: 0 })) > 0.5 ? 'X' : 'Z')
    const eaves = rf.eavesM.v
    const modelEaves = over.length > 0 ? Math.min(...over.map((q) => q.eavesM)) : undefined
    const standing: Standing = over.length === 0 ? 'DISPUTED' : eaves !== null && modelEaves !== undefined && Math.abs(eaves - modelEaves) > 0.6 ? 'DISPUTED' : eaves !== null && modelEaves !== undefined ? 'AGREED' : 'UNWITNESSED'
    const why = over.length === 0 ? 'the model holds no roof over this footprint' : `the model's ${over.map((q) => `${q.id} (${q.kind}, eaves ${q.eavesM} m, ${(q.overlap * 100).toFixed(0)} % of it)`).join(', ')}${eaves !== null ? `; the read's eaves ${eaves} m (${rf.eavesM.s})` : ''}`
    return { id: rf.id, kind: rf.kind, ridge, footprint: { minX: r3(fp.minX), maxX: r3(fp.maxX), minZ: r3(fp.minZ), maxZ: r3(fp.maxZ) }, eavesM: eaves, ridgeM: rf.ridgeM.v, status: { eaves: rf.eavesM.s, ridge: rf.ridgeM.s }, meets: rf.meets, model: over, standing, why }
  })
  return { version: PLAN_RECONCILE_VERSION, frameId: read.frameId, storey: read.storey, levelId: anchor.levelId, frame: placed.frame, walls, openings, rooms, stairs, roofs, counts }
}

/**
 * What the reconciliation lets the analyzer BUILD, as wall operations: on a storey without interior walls every
 * partition not disputed (longest first, so shorter ones T into them; a crossing splits the thinner one), with its doors
 * not disputed; on a storey that has its own, only partitions and doors the sheet's ink witnesses that the model lacks.
 */
export function planReadProposals(rec: StoreyReconcile, m: CanonicalBuildingModel, baseRevision: string): CorrectionProposal[] {
  if (rec.frame.standing === 'DISPUTED') return []
  const bare = !m.walls.some((w) => w.levelId === rec.levelId && w.kind === 'INTERIOR')
  const inkOnly = (q: { witnesses: string[] }): boolean => q.witnesses.includes('PLAN_INK') || q.witnesses.includes('PLAN_INK_GAP')
  const lacks = (q: ReconciledWall): boolean => !q.witnesses.includes('MODEL_PARTITION') && !q.witnesses.includes('PLAN_SKELETON') && !q.witnesses.includes('MODEL_EXTERIOR_WALL')
  // H8 trust policy (the OWNER's decision): what the read states and the closure kept is taken (API_STATED); the
  // witnesses are signals in the record, not a gate. A wall the model already holds on that line stays the model's.
  void inkOnly
  const take = rec.walls.filter((q) => q.kind === 'PARTITION' && lacks(q))
  // a crossing (both continue past each other by more than their thickness): the thinner, or the later, is split there
  type Piece = { id: string; src: ReconciledWall; a: P2; b: P2 }
  let pieces: Piece[] = take.map((q) => ({ id: q.id, src: q, a: q.a, b: q.b }))
  for (let pass = 0; pass < 6; pass += 1) {
    let changed = false
    const next: Piece[] = []
    for (const p of pieces) {
      const u = unit(sub(p.b, p.a))
      const L = len(sub(p.b, p.a))
      const cut = pieces.find((q) => {
        if (q === p) return false
        const v = unit(sub(q.b, q.a))
        const den = crs(u, v)
        if (Math.abs(den) < 0.5) return false
        const w = sub(q.a, p.a)
        const s = crs(w, v) / den
        const t = crs(w, u) / den
        const Lq = len(sub(q.b, q.a))
        const thinner = p.src.thicknessM < q.src.thicknessM || (p.src.thicknessM === q.src.thicknessM && p.id > q.id)
        return thinner && s > p.src.thicknessM + 0.1 && s < L - p.src.thicknessM - 0.1 && t > q.src.thicknessM && t < Lq - q.src.thicknessM
      })
      if (!cut) { next.push(p); continue }
      const v = unit(sub(cut.b, cut.a))
      const s = crs(sub(cut.a, p.a), v) / crs(u, v)
      const P = add(p.a, mul(u, s))
      next.push({ id: `${p.id}-x1`, src: p.src, a: p.a, b: P }, { id: `${p.id}-x2`, src: p.src, a: P, b: p.b })
      changed = true
    }
    pieces = next
    if (!changed) break
  }
  pieces.sort((p, q) => len(sub(q.b, q.a)) - len(sub(p.b, p.a)) || (p.id < q.id ? -1 : 1))
  const tag = `${rec.storey.toLowerCase()}`
  const level = rec.levelId
  const out: CorrectionProposal[] = []
  const wallIdOf = (p: Piece): string => `pr-${tag}-${p.id}`.replace(/[^A-Za-z0-9_-]/g, '-').slice(0, 60)
  for (const p of pieces) {
    const group = `plan-read:${tag}:${p.id}`
    const id = wallIdOf(p)
    out.push({ proposalId: `plan-read:${tag}:wall:${p.id}`, baseRevision, operation: 'ADD_WALL', targetId: level, group, origin: 'PLAN', uncertainty: p.src.standing === 'AGREED' ? 'LOW' : 'MEDIUM', wall: { id, levelId: level, kind: 'PARTITION', a: p.a, b: p.b, thicknessM: p.src.thicknessM, source: rec.frameId, why: `partition ${p.src.id} of the numeric plan read (${p.src.standing}${p.src.witnesses.length ? `: ${p.src.witnesses.join(', ')}` : ''}${p.src.rooms.length ? `; between ${p.src.rooms.join(' and ')}` : ''})` }, justification: p.src.why })
    // the doors of this wall that fall on this piece
    const u = unit(sub(p.b, p.a))
    const L = len(sub(p.b, p.a))
    for (const o of rec.openings.filter((q) => q.wallId === p.src.id && (q.kind === 'DOOR' || q.kind === 'PASSAGE' || q.kind === 'GLAZED_DOOR') && !q.witnesses.includes('MODEL_OPENING'))) {
      const t = dot(sub(o.centre, p.a), u)
      if (t - o.widthM / 2 < 0.05 || t + o.widthM / 2 > L - 0.05) continue
      out.push({ proposalId: `plan-read:${tag}:door:${o.id}`, baseRevision, operation: 'ADD_DOOR', targetId: id, group, origin: 'PLAN', uncertainty: 'MEDIUM', wallOpening: { id: `prd-${tag}-${o.id}`.replace(/[^A-Za-z0-9_-]/g, '-').slice(0, 60), wallId: id, kind: o.kind === 'PASSAGE' ? 'PASSAGE' : 'DOOR', centre: o.centre, widthM: o.widthM, ...(o.heightM !== undefined ? { heightM: o.heightM } : {}), leaf: o.kind !== 'PASSAGE', ...(o.swing === 'LEFT' || o.swing === 'RIGHT' ? { hinge: o.swing } : {}), source: rec.frameId, why: `door ${o.id} of the numeric plan read (${o.standing}${o.witnesses.length ? `: ${o.witnesses.join(', ')}` : ''})` }, justification: o.why })
    }
  }
  // doors the sheet witnesses on a partition the model already has (and the model lacks the door): on that model wall
  if (!bare) {
    for (const o of rec.openings.filter((q) => (q.kind === 'DOOR' || q.kind === 'PASSAGE' || q.kind === 'GLAZED_DOOR') && !q.witnesses.includes('MODEL_OPENING') && !q.witnesses.includes('PLAN_SKELETON'))) {
      const rw = rec.walls.find((q) => q.id === o.wallId)
      if (!rw || rw.kind !== 'PARTITION' || !rw.match || !rw.witnesses.includes('MODEL_PARTITION')) continue
      if (!m.walls.some((w) => w.id === rw.match?.id)) continue
      out.push({ proposalId: `plan-read:${tag}:door:${o.id}`, baseRevision, operation: 'ADD_DOOR', targetId: rw.match.id, origin: 'PLAN', uncertainty: 'MEDIUM', wallOpening: { id: `prd-${tag}-${o.id}`.replace(/[^A-Za-z0-9_-]/g, '-').slice(0, 60), wallId: rw.match.id, kind: o.kind === 'PASSAGE' ? 'PASSAGE' : 'DOOR', centre: o.centre, widthM: o.widthM, ...(o.heightM !== undefined ? { heightM: o.heightM } : {}), leaf: o.kind !== 'PASSAGE', source: rec.frameId, why: `door ${o.id} of the numeric plan read, in the model's partition ${rw.match.id} (${o.witnesses.join(', ')})` }, justification: o.why })
    }
  }
  return out
}
