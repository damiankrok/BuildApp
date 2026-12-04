/**
 * Stage H8 — the NUMERIC PLAN READ: one request per storey plan, before the API sees anything the analyzer built, that
 * reports the plan as numbers in metres — where every wall runs, how thick it is, which walls are partitions and which
 * rooms they separate, where each door and window sits on its wall, the stairs and the rooms — each number with how it
 * is known.
 *
 * The contract is built around what such a reader does well and what it does badly. It reads printed labels and the
 * topology of a drawing (which wall meets which, which room is behind which door) well; it places pixels poorly. So no
 * pixel is asked for at all. The frame is the plan's own: x to the right of the sheet, y down the sheet, metres, origin
 * at the top-left corner of the box of the outer wall faces; its two sides are the plan's printed overall dimensions
 * (the ANCHOR, named in the answer). Every other position is to be the cumulative sum of a printed dimension CHAIN
 * (`DERIVED`, saying which chain and pieces), and only where no chain gives it a measurement at the drawing's scale
 * (`MEASURED`) or a guess (`ESTIMATED`). `UNKNOWN` carries no number.
 *
 * The answer is held against itself deterministically (`parsePlanRead`): a room whose polygon's area disagrees with its
 * printed area, a partition that meets no wall at either end, a door wider than its wall, two openings overlapping on one
 * wall, a point outside the frame, a DERIVED position that no printed chain reproduces — each is refused or downgraded
 * BY NAME, never repaired. What the analyzer then does with a read (`plan-reconcile.ts`) is decided by its own witnesses.
 *
 * Nothing here knows a house, a publisher or a benchmark.
 */
import { createHash } from 'node:crypto'
import type { Raster } from '@buildapp/source-cv'
import { pictureOf, sendOne } from './metric-read.js'
import type { ConsultSpend, ConsultantModel, ModelTurn, Price } from './loop.js'

export const PLAN_READ_SCHEMA = 'buildapp.plan-read' as const
export const PLAN_READ_VERSION = '1.1.0' as const
/** plan-read/2 (H8, the OWNER's decision): every roof as its own item (with the elevations and the section attached to the ground plan's request), each wall's and opening's rough place in the picture's pixels and the reader's own proportion checks — for the self-check, never for placing. */
export const PLAN_READ_PROMPT_VERSION = 'plan-read/2' as const
export const PLAN_ROOF_KINDS = ['GABLE', 'HIP', 'HALF_HIP', 'SHED', 'FLAT', 'OTHER'] as const
export const PLAN_ROOF_RELATIONS = ['JOINED_VALLEY', 'JOINED_RIDGE', 'ABUTS_WALL', 'SEPARATE'] as const

export const PLAN_NUM_STATUSES = ['PRINTED', 'DERIVED', 'MEASURED', 'ESTIMATED', 'UNKNOWN'] as const
export type PlanNumStatus = (typeof PLAN_NUM_STATUSES)[number]
export const PLAN_OPENING_KINDS = ['DOOR', 'WINDOW', 'GLAZED_DOOR', 'GARAGE_DOOR', 'PASSAGE'] as const
export type PlanOpeningKind = (typeof PLAN_OPENING_KINDS)[number]
export const PLAN_SWINGS = ['LEFT', 'RIGHT', 'DOUBLE', 'SLIDING', 'NONE', 'UNKNOWN'] as const
const SIDES = ['TOP', 'BOTTOM', 'LEFT', 'RIGHT', 'INTERIOR'] as const
const STOREYS = ['GROUND', 'UPPER', 'ATTIC', 'BASEMENT', 'UNKNOWN'] as const

/** One number of the read: its value in metres (m² for an area, a count for risers) and how it is known. */
export type PlanNum = { v: number | null; s: PlanNumStatus; from?: string }
export type PlanPoint = { x: PlanNum; y: PlanNum }
export type PlanChain = { id: string; side: (typeof SIDES)[number]; axis: 'X' | 'Y'; startM: PlanNum; pieces: Array<{ literal: string; valueM: number | null }>; along: string }
export type PlanWall = { id: string; kind: 'EXTERIOR' | 'PARTITION'; from: PlanPoint; to: PlanPoint; thicknessM: PlanNum; rooms: string[]; /** plan-read/2: its centre line's ends in the picture's pixels, as the reader puts them (rough; only for the proportion check) */ px?: [[number, number], [number, number]]; /** set by the closure: the picture's proportions agree (OK), are off (OFF, downgraded) or grossly off (refused) */ proportion?: 'OK' | 'OFF'; /** set by the parser: every coordinate of its centre line is the cumulative sum of a printed chain (± half its thickness) */ chainWitnessed?: boolean }
export type PlanOpening = { id: string; kind: PlanOpeningKind; wallId: string; offsetM: PlanNum; widthM: PlanNum; heightM: PlanNum; sillM: PlanNum; swing: (typeof PLAN_SWINGS)[number]; literal?: string; /** plan-read/2: its width in the picture's pixels as the reader sees it */ pxWidth?: number; proportion?: 'OK' | 'OFF' }
/** plan-read/2: one roof of the house as its own item — what it covers, its form, its heights, how it meets the others. */
export type PlanRoof = { id: string; covers: PlanPoint[]; kind: (typeof PLAN_ROOF_KINDS)[number]; ridge: 'X' | 'Y' | 'NONE'; eavesM: PlanNum; ridgeM: PlanNum; pitchDeg: PlanNum; meets: Array<{ roofId: string; how: (typeof PLAN_ROOF_RELATIONS)[number] }> }
/** One adjustment the closure made (H8 trust policy): the quantity, from → to, why. */
export type PlanAdjustment = { subject: string; from: number; to: number; why: string }
/** The reader's own proportion check: two of its elements, their ratio in metres and in the picture's pixels. */
export type PlanSelfCheck = { a: string; b: string; metricRatio: number; pixelRatio: number; ok: boolean; note?: string }
export type PlanStair = { id: string; polygon: PlanPoint[]; up: 'X+' | 'X-' | 'Y+' | 'Y-' | 'UNKNOWN'; risers: PlanNum }
export type PlanRoom = { id: string; name: string; printedAreaM2: PlanNum; polygon: PlanPoint[] | null; polygonAreaM2?: number }
export type PlanCheck = { code: string; subject: string; effect: 'REFUSED' | 'DOWNGRADED' | 'NOTED'; why: string }
export type PlanReadResult = {
  schema: typeof PLAN_READ_SCHEMA
  schemaVersion: typeof PLAN_READ_VERSION
  frameId: string
  storey: (typeof STOREYS)[number]
  imageSha256: string
  frame: { anchor: string; widthM: PlanNum; depthM: PlanNum }
  outline: PlanPoint[] | null
  chains: PlanChain[]
  walls: PlanWall[]
  openings: PlanOpening[]
  stairs: PlanStair[]
  rooms: PlanRoom[]
  checks: PlanCheck[]
  /** plan-read/2 */
  roofs: PlanRoof[]
  selfChecks: PlanSelfCheck[]
  /** the trust policy's closure: what was adjusted (within 5 %) and how */
  adjustments: PlanAdjustment[]
  /** the frame's closure: CLOSED (within the tolerance, after adjustment) or DISPUTED (beyond 5 %: nothing of the read replaces the analyzer's) */
  closure: { state: 'CLOSED' | 'DISPUTED'; why: string; scale?: { x: number; y: number }; proportionScalePxPerM?: number }
}

/** Tolerances, fixed before any answer. */
export const PLAN_READ_TOLERANCES = {
  frameMinM: 3,
  frameMaxM: 80,
  /** a point may stand this far outside the frame (a balcony or a step drawn past the walls is not a wall) */
  outsideM: 0.3,
  /** the outline's box against the frame */
  outlineFrameM: 0.06,
  /** a DERIVED coordinate agrees with a chain station within this */
  chainM: 0.025,
  /** a wall end meets another wall within its half thickness plus this */
  meetM: 0.12,
  wallMinM: 0.2,
  thicknessMinM: 0.04,
  thicknessMaxM: 0.8,
  /** an opening may overhang its wall's ends by this */
  overhangM: 0.03,
  widthRange: { DOOR: [0.5, 2.6], GLAZED_DOOR: [0.5, 6.5], PASSAGE: [0.5, 4], WINDOW: [0.3, 7], GARAGE_DOOR: [1.8, 7.5] } as Record<PlanOpeningKind, [number, number]>,
  /** a room's polygon area against its printed area: within this many m² or this share, whichever is larger */
  areaAbsM2: 0.6,
  areaShare: 0.08,
} as const

// ---- the tool ------------------------------------------------------------------------------------------------------

// No union types (nullable fields) anywhere: the provider's strict grammar takes at most 16 of them, and an UNKNOWN number
// is said by its status (its v is then ignored), an absent text by an empty string, an absent polygon by an empty list.
const NUM = { type: 'object', additionalProperties: false, required: ['v', 's', 'from'], properties: { v: { type: 'number', description: 'metres (m² for an area, a count for risers); ignored when s is UNKNOWN (give 0)' }, s: { enum: PLAN_NUM_STATUSES }, from: { type: 'string', description: 'DERIVED: the chain id(s) and piece numbers it sums (e.g. "C1 pieces 1-3 + half thickness"); MEASURED/ESTIMATED: how; else empty' } } } as const
const POINT = { type: 'object', additionalProperties: false, required: ['x', 'y'], properties: { x: NUM, y: NUM } } as const
export const PLAN_READ_TOOL = {
  name: 'report_plan',
  description: 'Report the floor plan as numbers in metres in the plan frame (x right, y down, origin at the top-left outer corner of the walls).',
  input_schema: {
    type: 'object',
    additionalProperties: false,
    required: ['storey', 'frame', 'outline', 'chains', 'walls', 'openings', 'stairs', 'rooms', 'roofs', 'selfChecks'],
    properties: {
      storey: { enum: STOREYS },
      frame: { type: 'object', additionalProperties: false, required: ['anchor', 'widthM', 'depthM'], properties: { anchor: { type: 'string', description: 'which printed overall dimensions or chains give the frame: e.g. "overall 1365 along the bottom, overall 1204 along the left"' }, widthM: NUM, depthM: NUM } },
      outline: { type: 'array', items: POINT, description: 'the outer faces of the exterior walls as a closed polygon (corners in order, not repeated); its box is 0..widthM × 0..depthM' },
      chains: { type: 'array', items: { type: 'object', additionalProperties: false, required: ['id', 'side', 'axis', 'startM', 'pieces', 'along'], properties: { id: { type: 'string' }, side: { enum: SIDES }, axis: { enum: ['X', 'Y'], description: 'X: the chain runs left-right on the sheet; Y: up-down' }, startM: NUM, pieces: { type: 'array', items: { type: 'object', additionalProperties: false, required: ['literal', 'valueM'], properties: { literal: { type: 'string', description: 'as printed' }, valueM: { type: 'number', description: 'metres; 0 when illegible' } } } }, along: { type: 'string', description: 'what it runs along (e.g. "outside the front wall, second row")' } } } },
      walls: { type: 'array', items: { type: 'object', additionalProperties: false, required: ['id', 'kind', 'from', 'to', 'thicknessM', 'rooms'], properties: { id: { type: 'string' }, kind: { enum: ['EXTERIOR', 'PARTITION'] }, from: POINT, to: POINT, thicknessM: NUM, rooms: { type: 'array', items: { type: 'string' }, description: 'the ids of the rooms on its two sides (one for an exterior wall)' }, px: { type: 'array', items: { type: 'array', items: { type: 'number' } }, description: 'its centre line\'s two ends in the PICTURE\'s pixels [[x,y],[x,y]], rough — used only to check proportions' } } }, description: 'every straight wall run by its CENTRE LINE; an exterior run ends at the corners of the outline; a partition ends on the wall it meets' },
      openings: { type: 'array', items: { type: 'object', additionalProperties: false, required: ['id', 'kind', 'wallId', 'offsetM', 'widthM', 'heightM', 'sillM', 'swing', 'literal'], properties: { id: { type: 'string' }, kind: { enum: PLAN_OPENING_KINDS }, wallId: { type: 'string' }, offsetM: { ...NUM, description: 'from the wall\'s `from` end, along its centre line, to the near side of the opening' }, widthM: NUM, heightM: NUM, sillM: NUM, swing: { enum: PLAN_SWINGS, description: 'for a door: the hinge side seen from the room it opens into, as drawn' }, literal: { type: 'string', description: 'the size callout printed at it, as printed (e.g. "90/205"), else empty' }, pxWidth: { type: 'number', description: 'its width in the picture\'s pixels, rough — used only to check proportions' } } } },
      roofs: { type: 'array', description: 'EVERY roof of the house as its own item (only when elevations or a section are attached; else empty)', items: { type: 'object', additionalProperties: false, required: ['id', 'covers', 'kind', 'ridge', 'eavesM', 'ridgeM', 'pitchDeg', 'meets'], properties: { id: { type: 'string' }, covers: { type: 'array', items: POINT, description: 'the part of the plan it covers: the outer faces of the walls it rests on, in the plan frame' }, kind: { enum: PLAN_ROOF_KINDS }, ridge: { enum: ['X', 'Y', 'NONE'], description: 'the ridge runs along x (left-right on the plan) or y (up-down)' }, eavesM: { ...NUM, description: 'the eaves (where the walls meet the roof) above the ground floor\'s finished floor' }, ridgeM: { ...NUM, description: 'the ridge (or a flat roof\'s top) above the ground floor\'s finished floor' }, pitchDeg: NUM, meets: { type: 'array', items: { type: 'object', additionalProperties: false, required: ['roofId', 'how'], properties: { roofId: { type: 'string' }, how: { enum: PLAN_ROOF_RELATIONS, description: 'JOINED_VALLEY / JOINED_RIDGE: one roof surface with it; ABUTS_WALL: it stops against a wall of a higher body; SEPARATE: apart, at another level' } } } } } } },
      selfChecks: { type: 'array', description: 'your own check of proportions by eye: pairs of your walls or openings whose ratio in metres you compare with their ratio in the picture\'s pixels', items: { type: 'object', additionalProperties: false, required: ['a', 'b', 'metricRatio', 'pixelRatio', 'ok', 'note'], properties: { a: { type: 'string' }, b: { type: 'string' }, metricRatio: { type: 'number' }, pixelRatio: { type: 'number' }, ok: { type: 'boolean' }, note: { type: 'string' } } } },
      stairs: { type: 'array', items: { type: 'object', additionalProperties: false, required: ['id', 'polygon', 'up', 'risers'], properties: { id: { type: 'string' }, polygon: { type: 'array', items: POINT }, up: { enum: ['X+', 'X-', 'Y+', 'Y-', 'UNKNOWN'], description: 'the direction the first flight climbs, in the frame' }, risers: NUM } } },
      rooms: { type: 'array', items: { type: 'object', additionalProperties: false, required: ['id', 'name', 'printedAreaM2', 'polygon'], properties: { id: { type: 'string' }, name: { type: 'string', description: 'as printed' }, printedAreaM2: NUM, polygon: { type: 'array', items: POINT, description: 'the room\'s floor to the inner faces of its walls (empty when you cannot draw it)' } } } },
    },
  },
} as const

export const PLAN_READ_SYSTEM = `You read ONE architectural floor plan of a house and report it as numbers, with report_plan. You are not shown and not told what anyone else read.

THE FRAME. Metres; x to the right on the sheet, y down the sheet; origin (0,0) at the top-left corner of the box around the OUTER faces of the exterior walls. widthM and depthM are that box's sides, from the printed OVERALL dimensions (say which in anchor). Never give a pixel.

NUMBERS. Every number is {v, s, from} (from: empty unless DERIVED, MEASURED or ESTIMATED):
- PRINTED: the number is printed on the drawing for exactly that quantity (an overall size, a wall thickness, a door callout, a room's area).
- DERIVED: you computed it from printed numbers — a position is the running sum of the pieces of a printed dimension chain from the frame edge; name the chain and pieces in from. Prefer this for every position.
- MEASURED: no printed chain gives it; you measured it on the drawing against the printed dimensions (scale). Say so in from.
- ESTIMATED: a guess. UNKNOWN: you cannot tell — give v 0; it is ignored.
A sum is never PRINTED. Do not round a printed number. Centimetre labels (e.g. 365) are 3.65 m.

WHAT TO REPORT, in this order of care:
1. chains: every printed dimension chain along the outside and inside: its axis, where it starts in the frame (startM), its pieces as printed. These are the ground truth of every position.
2. outline: the outer faces of the exterior walls, corners in order.
3. walls: EVERY straight wall run by its CENTRE LINE (from, to) and thickness: exterior runs corner to corner, and every partition (interior wall, including thin ones) from the wall it starts on to the wall it ends on — its ends lie on the other wall's centre line. Say which rooms it separates (room ids). A wall broken by a door is ONE wall with the door in it, not two.
4. openings: every door, window, garage door and open passage IN ITS WALL: wallId, offsetM from the wall's from-end along it to the near jamb, widthM (the printed callout first, e.g. 90/205 → width 0.9, height 2.05), heightM and sillM where printed (else UNKNOWN), the door's swing as drawn.
5. stairs: footprint polygon, the direction the first flight climbs, risers if countable.
6. rooms: name and printed area as printed, and the polygon of its floor to the inner wall faces.
7. roofs (only when elevations or a section are attached after the plan): EVERY roof as its own item, also roofs over different parts at different levels that do not touch: the part of the plan it covers (outer wall faces, plan frame), its kind, ridge direction, eaves and ridge heights above the ground floor's finished floor (and pitch) from the printed levels, and how it meets each other roof: joined (valley, shared ridge), abutting a wall of a higher part, or separate at another level.
8. px and selfChecks: for every wall the two ends of its centre line in the PICTURE's pixels, for every opening its width in pixels — roughly; then check your own numbers by eye: for at least six pairs (long walls against each other, an opening against its wall) compare the ratio of your metres with the ratio of the pixels, and mark ok false where they disagree by more than about 10 %; correct the number if you can.
Topology matters more than a centimetre: which wall meets which, which door joins which rooms, which walls are partitions. Report what is drawn on THIS plan only (an upper storey's walls are not on the ground plan). Do not describe the house in prose.`

// ---- parsing and the read's own checks -----------------------------------------------------------------------------

const T = PLAN_READ_TOLERANCES
const isNum = (q: unknown): q is number => typeof q === 'number' && Number.isFinite(q)
const s6 = (v: number): number => Math.round(v * 1e6) / 1e6

function numOf(raw: unknown, subject: string, checks: PlanCheck[]): PlanNum {
  const o = (raw ?? {}) as { v?: unknown; s?: unknown; from?: unknown }
  const s = (PLAN_NUM_STATUSES as readonly string[]).includes(String(o.s)) ? (o.s as PlanNumStatus) : 'UNKNOWN'
  const from = typeof o.from === 'string' && o.from.trim() ? o.from.trim().slice(0, 200) : undefined
  // UNKNOWN carries no number, whatever v says (the tool has no null: an UNKNOWN's v is ignored)
  if (s === 'UNKNOWN') return { v: null, s: 'UNKNOWN' }
  if (!isNum(o.v)) {
    checks.push({ code: 'STATUS_WITHOUT_VALUE', subject, effect: 'DOWNGRADED', why: `${subject}: status ${s} with no number — read as UNKNOWN` })
    return { v: null, s: 'UNKNOWN' }
  }
  return { v: s6(o.v), s, ...(from ? { from } : {}) }
}
const pointOf = (raw: unknown, subject: string, checks: PlanCheck[]): PlanPoint => {
  const o = (raw ?? {}) as { x?: unknown; y?: unknown }
  return { x: numOf(o.x, `${subject}.x`, checks), y: numOf(o.y, `${subject}.y`, checks) }
}
const known = (p: PlanPoint): p is { x: { v: number; s: PlanNumStatus }; y: { v: number; s: PlanNumStatus } } => p.x.v !== null && p.y.v !== null
const xy = (p: PlanPoint): [number, number] => [p.x.v as number, p.y.v as number]

/** Shoelace area (absolute) of a ring. */
export function ringArea(ps: ReadonlyArray<readonly [number, number]>): number {
  let a = 0
  for (let i = 0; i < ps.length; i += 1) {
    const [x0, y0] = ps[i]
    const [x1, y1] = ps[(i + 1) % ps.length]
    a += x0 * y1 - x1 * y0
  }
  return Math.abs(a) / 2
}
/** Whether two non-adjacent edges of a ring cross (a ring that crosses itself has no meaningful area). */
export function selfIntersecting(ps: ReadonlyArray<readonly [number, number]>): boolean {
  const n = ps.length
  const cross = (a: readonly [number, number], b: readonly [number, number], c: readonly [number, number]): number => (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0])
  for (let i = 0; i < n; i += 1) {
    for (let j = i + 1; j < n; j += 1) {
      if (j === i || (j + 1) % n === i || (i + 1) % n === j) continue
      const [a, b, c, d] = [ps[i], ps[(i + 1) % n], ps[j], ps[(j + 1) % n]]
      const d1 = cross(c, d, a)
      const d2 = cross(c, d, b)
      const d3 = cross(a, b, c)
      const d4 = cross(a, b, d)
      if (((d1 > 1e-9 && d2 < -1e-9) || (d1 < -1e-9 && d2 > 1e-9)) && ((d3 > 1e-9 && d4 < -1e-9) || (d3 < -1e-9 && d4 > 1e-9))) return true
    }
  }
  return false
}
/** Distance from a point to a segment, and the segment parameter (metres along it from `a`). */
export function toSegment(p: readonly [number, number], a: readonly [number, number], b: readonly [number, number]): { d: number; t: number; len: number } {
  const [dx, dy] = [b[0] - a[0], b[1] - a[1]]
  const len = Math.hypot(dx, dy)
  if (len < 1e-9) return { d: Math.hypot(p[0] - a[0], p[1] - a[1]), t: 0, len: 0 }
  const t = Math.max(0, Math.min(len, ((p[0] - a[0]) * dx + (p[1] - a[1]) * dy) / len))
  return { d: Math.hypot(p[0] - (a[0] + (dx * t) / len), p[1] - (a[1] + (dy * t) / len)), t, len }
}

/** The stations every printed chain puts along each axis: its start and the running sum of its pieces. */
export function chainStations(chains: readonly PlanChain[]): { X: number[]; Y: number[] } {
  const out = { X: [] as number[], Y: [] as number[] }
  for (const c of chains) {
    if (c.startM.v === null) continue
    let at = c.startM.v
    out[c.axis].push(at)
    for (const p of c.pieces) {
      if (p.valueM === null) break
      at += p.valueM
      out[c.axis].push(s6(at))
    }
  }
  return out
}

/**
 * The read held against itself. Returns the canonical read (with the refused elements left out and every refusal named),
 * or why the whole read is refused (no frame: nothing can be placed).
 */
export function parsePlanRead(raw: unknown, meta: { frameId: string; imageSha256: string }): { plan?: PlanReadResult; refused: string[] } {
  const checks: PlanCheck[] = []
  const r = (raw ?? {}) as Record<string, unknown>
  const frameRaw = (r.frame ?? {}) as Record<string, unknown>
  const widthM = numOf(frameRaw.widthM, 'frame.widthM', checks)
  const depthM = numOf(frameRaw.depthM, 'frame.depthM', checks)
  const W = widthM.v
  const D = depthM.v
  if (W === null || D === null || W < T.frameMinM || D < T.frameMinM || W > T.frameMaxM || D > T.frameMaxM) return { refused: [`FRAME_UNKNOWN: the frame's sides are ${W ?? 'unknown'} × ${D ?? 'unknown'} m — without the printed overall dimensions nothing of the read can be placed`, ...checks.map((c) => `${c.code}: ${c.why}`)] }
  const inside = (p: PlanPoint): boolean => known(p) && p.x.v >= -T.outsideM && p.y.v >= -T.outsideM && p.x.v <= W + T.outsideM && p.y.v <= D + T.outsideM
  const refuse = (code: string, subject: string, why: string): void => void checks.push({ code, subject, effect: 'REFUSED', why })
  const arr = (k: string): unknown[] => (Array.isArray(r[k]) ? (r[k] as unknown[]) : [])
  // chains
  const chains: PlanChain[] = arr('chains').flatMap((c, i) => {
    const o = (c ?? {}) as Record<string, unknown>
    const id = typeof o.id === 'string' && o.id ? o.id.slice(0, 40) : `C${i + 1}`
    const axis = o.axis === 'Y' ? 'Y' : 'X'
    const side = (SIDES as readonly string[]).includes(String(o.side)) ? (o.side as PlanChain['side']) : 'INTERIOR'
    const pieces = (Array.isArray(o.pieces) ? o.pieces : []).map((p) => { const q = (p ?? {}) as { literal?: unknown; valueM?: unknown }; return { literal: String(q.literal ?? '').slice(0, 20), valueM: isNum(q.valueM) && q.valueM > 0 && q.valueM < 60 ? s6(q.valueM) : null } })
    if (pieces.length === 0) return []
    return [{ id, side, axis, startM: numOf(o.startM, `chain ${id}.startM`, checks), pieces, along: String(o.along ?? '').slice(0, 120) }]
  })
  const stations = chainStations(chains)
  for (const c of chains) {
    const total = c.pieces.reduce((t, p) => t + (p.valueM ?? 0), 0)
    const extent = c.axis === 'X' ? W : D
    if (c.side !== 'INTERIOR' && c.startM.v !== null && Math.abs(c.startM.v) <= T.chainM && Math.abs(total - extent) > T.chainM && total > 0.8 * extent) checks.push({ code: 'CHAIN_DOES_NOT_CLOSE', subject: `chain ${c.id}`, effect: 'NOTED', why: `chain ${c.id} (${c.along}) sums to ${total.toFixed(3)} m from the frame edge, the frame's ${c.axis === 'X' ? 'width' : 'depth'} is ${extent} m` })
  }
  // a DERIVED coordinate no chain reproduces (± half the wall's thickness, the chains run to faces) is downgraded
  const onChain = (axis: 'X' | 'Y', v: number, half: number): boolean => stations[axis].some((s) => Math.abs(s - v) <= T.chainM || Math.abs(s + half - v) <= T.chainM || Math.abs(s - half - v) <= T.chainM) || Math.abs(v) <= T.chainM || Math.abs(v - (axis === 'X' ? W : D)) <= T.chainM || Math.abs(v - half) <= T.chainM || Math.abs((axis === 'X' ? W : D) - half - v) <= T.chainM
  const derivedCheck = (n: PlanNum, axis: 'X' | 'Y', half: number, subject: string): PlanNum => {
    if (n.s !== 'DERIVED' || n.v === null || onChain(axis, n.v, half)) return n
    checks.push({ code: 'DERIVED_NOT_ON_A_CHAIN', subject, effect: 'DOWNGRADED', why: `${subject} = ${n.v} m is stated DERIVED${n.from ? ` (${n.from})` : ''}, but no printed chain of this read reaches it (± half the wall): read as ESTIMATED` })
    return { ...n, s: 'ESTIMATED' }
  }
  // outline
  let outline: PlanPoint[] | null = arr('outline').map((p, i) => pointOf(p, `outline[${i}]`, checks))
  if (outline.length < 4 || !outline.every(known)) {
    if (outline.length > 0) refuse('OUTLINE_INCOMPLETE', 'outline', `the outline has ${outline.length} corner(s), ${outline.filter((p) => !known(p)).length} without a number: not taken`)
    outline = null
  } else {
    const xs = outline.map((p) => p.x.v as number)
    const ys = outline.map((p) => p.y.v as number)
    const off = Math.max(Math.abs(Math.min(...xs)), Math.abs(Math.min(...ys)), Math.abs(Math.max(...xs) - W), Math.abs(Math.max(...ys) - D))
    if (off > T.outlineFrameM) { refuse('OUTLINE_NOT_THE_FRAME', 'outline', `the outline's box is ${Math.min(...xs).toFixed(2)}..${Math.max(...xs).toFixed(2)} × ${Math.min(...ys).toFixed(2)}..${Math.max(...ys).toFixed(2)} m, the frame is 0..${W} × 0..${D}: the answer contradicts its own anchor by ${off.toFixed(2)} m; the outline is not taken`); outline = null }
    else if (selfIntersecting(outline.map(xy))) { refuse('OUTLINE_SELF_INTERSECTING', 'outline', 'the outline crosses itself: not taken'); outline = null }
  }
  // rooms (first: walls name them)
  const rooms: PlanRoom[] = arr('rooms').flatMap((q, i) => {
    const o = (q ?? {}) as Record<string, unknown>
    const id = typeof o.id === 'string' && o.id ? o.id.slice(0, 40) : `R${i + 1}`
    const name = String(o.name ?? '').slice(0, 60)
    const printedAreaM2 = numOf(o.printedAreaM2, `room ${id}.printedAreaM2`, checks)
    let polygon: PlanPoint[] | null = Array.isArray(o.polygon) && o.polygon.length > 0 ? o.polygon.map((p, k) => pointOf(p, `room ${id}.polygon[${k}]`, checks)) : null
    let polygonAreaM2: number | undefined
    if (polygon) {
      if (polygon.length < 3 || !polygon.every(known)) { refuse('ROOM_POLYGON_INCOMPLETE', `room ${id}`, `room ${id} (${name}): its polygon has ${polygon.length} corner(s) with ${polygon.filter((p) => !known(p)).length} unknown: the polygon is not taken`); polygon = null }
      else if (!polygon.every(inside)) { refuse('POINT_OUTSIDE_FRAME', `room ${id}`, `room ${id} (${name}): a corner lies outside the frame by more than ${T.outsideM} m: the polygon is not taken`); polygon = null }
      else if (selfIntersecting(polygon.map(xy))) { refuse('ROOM_POLYGON_SELF_INTERSECTING', `room ${id}`, `room ${id} (${name}): its polygon crosses itself: not taken`); polygon = null }
      else {
        polygonAreaM2 = s6(ringArea(polygon.map(xy)))
        const pa = printedAreaM2.v
        if (pa !== null && Math.abs(polygonAreaM2 - pa) > Math.max(T.areaAbsM2, T.areaShare * pa)) {
          refuse('ROOM_AREA_MISMATCH', `room ${id}`, `room ${id} (${name}): its polygon covers ${polygonAreaM2.toFixed(2)} m², its printed area is ${pa} m² — the answer contradicts itself; the polygon is not taken (the printed area is kept)`)
          polygon = null
          polygonAreaM2 = undefined
        }
      }
    }
    return [{ id, name, printedAreaM2, polygon, ...(polygonAreaM2 !== undefined ? { polygonAreaM2 } : {}) }]
  })
  const roomIds = new Set(rooms.map((q) => q.id))
  // walls
  let walls: PlanWall[] = arr('walls').flatMap((q, i) => {
    const o = (q ?? {}) as Record<string, unknown>
    const id = typeof o.id === 'string' && o.id ? o.id.slice(0, 40) : `W${i + 1}`
    const kind = o.kind === 'EXTERIOR' ? 'EXTERIOR' : 'PARTITION'
    const thicknessM = numOf(o.thicknessM, `wall ${id}.thicknessM`, checks)
    const from = pointOf(o.from, `wall ${id}.from`, checks)
    const to = pointOf(o.to, `wall ${id}.to`, checks)
    if (!known(from) || !known(to)) { refuse('WALL_UNPLACED', `wall ${id}`, `wall ${id}: an end without a number: not taken`); return [] }
    if (!inside(from) || !inside(to)) { refuse('POINT_OUTSIDE_FRAME', `wall ${id}`, `wall ${id}: an end lies outside the frame by more than ${T.outsideM} m: not taken`); return [] }
    const len = Math.hypot((to.x.v as number) - (from.x.v as number), (to.y.v as number) - (from.y.v as number))
    if (len < T.wallMinM) { refuse('WALL_TOO_SHORT', `wall ${id}`, `wall ${id} is ${len.toFixed(2)} m long: not a wall run`); return [] }
    if (thicknessM.v === null || thicknessM.v < T.thicknessMinM || thicknessM.v > T.thicknessMaxM) { refuse('WALL_THICKNESS', `wall ${id}`, `wall ${id}: thickness ${thicknessM.v ?? 'unknown'} m is not a wall's: not taken`); return [] }
    const half = thicknessM.v / 2
    const horizontal = Math.abs((to.y.v as number) - (from.y.v as number)) <= Math.abs((to.x.v as number) - (from.x.v as number))
    // the coordinate ACROSS a straight wall is the one a chain gives (a wall along x sits at a y, and vice versa)
    const f2: PlanPoint = horizontal ? { x: from.x, y: derivedCheck(from.y, 'Y', half, `wall ${id}.from.y`) } : { x: derivedCheck(from.x, 'X', half, `wall ${id}.from.x`), y: from.y }
    const t2: PlanPoint = horizontal ? { x: to.x, y: derivedCheck(to.y, 'Y', half, `wall ${id}.to.y`) } : { x: derivedCheck(to.x, 'X', half, `wall ${id}.to.x`), y: to.y }
    const across = horizontal ? [f2.y, t2.y] : [f2.x, t2.x]
    const chainWitnessed = across.every((n) => n.v !== null && onChain(horizontal ? 'Y' : 'X', n.v, half))
    const named = (Array.isArray(o.rooms) ? o.rooms : []).map((x) => String(x))
    const unknownRooms = named.filter((x) => !roomIds.has(x))
    if (unknownRooms.length > 0) checks.push({ code: 'UNKNOWN_ROOM', subject: `wall ${id}`, effect: 'NOTED', why: `wall ${id} names room(s) ${unknownRooms.join(', ')} the read does not list: dropped` })
    const pxRaw = Array.isArray(o.px) && o.px.length === 2 && (o.px as unknown[]).every((q) => Array.isArray(q) && q.length === 2 && q.every(isNum)) ? (o.px as [[number, number], [number, number]]) : undefined
    return [{ id, kind, from: f2, to: t2, thicknessM, rooms: named.filter((x) => roomIds.has(x)), chainWitnessed, ...(pxRaw ? { px: pxRaw } : {}) }]
  })
  // H8 trust policy (the OWNER's decision): the read is taken as stated, and made to CLOSE as a house — orthogonal runs,
  // one line per wall line, the outer faces on the printed frame (a misclosure up to 5 % per axis distributed over the
  // read proportionally), ends snapped onto the wall lines they run to. Every change is recorded; beyond 5 % the closure
  // is DISPUTED and nothing of the read replaces the analyzer's own.
  const original = new Map(walls.map((w) => [w.id, { from: xy(w.from), to: xy(w.to) }]))
  const closed = closeWalls(walls, W, D)
  const adjustments = closed.adjustments
  const tf = closed.tf
  walls = closed.walls
  // a partition must meet a wall at least at one end; one that meets none floats
  const seg = (w: PlanWall): [[number, number], [number, number]] => [xy(w.from), xy(w.to)]
  const meets = (p: [number, number], self: PlanWall): boolean => walls.some((o) => o !== self && toSegment(p, ...seg(o)).d <= (o.thicknessM.v as number) / 2 + T.meetM)
  walls = walls.filter((w) => {
    if (w.kind !== 'PARTITION') return true
    const [a, b] = seg(w)
    const ma = meets(a, w)
    const mb = meets(b, w)
    if (!ma && !mb) { refuse('WALL_NOT_MEETING', `wall ${w.id}`, `partition ${w.id} meets no wall at either end: not taken`); return false }
    if (!ma || !mb) checks.push({ code: 'FREE_END', subject: `wall ${w.id}`, effect: 'NOTED', why: `partition ${w.id} meets no wall at its ${ma ? 'to' : 'from'} end (a nib or a stub, as drawn)` })
    return true
  })
  const wallById = new Map(walls.map((w) => [w.id, w]))
  // openings
  const openings: PlanOpening[] = []
  for (const [i, q] of arr('openings').entries()) {
    const o = (q ?? {}) as Record<string, unknown>
    const id = typeof o.id === 'string' && o.id ? o.id.slice(0, 40) : `O${i + 1}`
    const kind = (PLAN_OPENING_KINDS as readonly string[]).includes(String(o.kind)) ? (o.kind as PlanOpeningKind) : 'DOOR'
    const wallId = String(o.wallId ?? '')
    const w = wallById.get(wallId)
    const offsetM = numOf(o.offsetM, `opening ${id}.offsetM`, checks)
    const widthM = numOf(o.widthM, `opening ${id}.widthM`, checks)
    const heightM = numOf(o.heightM, `opening ${id}.heightM`, checks)
    const sillM = numOf(o.sillM, `opening ${id}.sillM`, checks)
    if (!w) { refuse('UNKNOWN_HOST', `opening ${id}`, `opening ${id} names wall "${wallId}", which the read does not list (or refused): not taken`); continue }
    if (offsetM.v === null || widthM.v === null) { refuse('OPENING_UNPLACED', `opening ${id}`, `opening ${id}: no offset or width: not taken`); continue }
    const [lo, hi] = T.widthRange[kind]
    if (widthM.v < lo || widthM.v > hi) { refuse('OPENING_WIDTH', `opening ${id}`, `opening ${id} (${kind}) is ${widthM.v} m wide, outside ${lo}–${hi} m: not taken`); continue }
    const orig = original.get(w.id) as { from: [number, number]; to: [number, number] }
    const len = Math.hypot(orig.to[0] - orig.from[0], orig.to[1] - orig.from[1])
    if (offsetM.v < -T.overhangM || offsetM.v + widthM.v > len + T.overhangM) { refuse('OPENING_BEYOND_WALL', `opening ${id}`, `opening ${id} runs ${offsetM.v.toFixed(2)}..${(offsetM.v + widthM.v).toFixed(2)} m along wall ${w.id}, which is ${len.toFixed(2)} m long (a door wider than its wall): not taken`); continue }
    const [o0, o1] = [offsetM.v, offsetM.v + widthM.v]
    const clash = openings.find((x) => x.wallId === wallId && Math.min((x.offsetM.v as number) + (x.widthM.v as number), o1) - Math.max(x.offsetM.v as number, o0) > 0.05)
    if (clash) { refuse('OPENING_OVERLAP', `opening ${id}`, `opening ${id} overlaps ${clash.id} on wall ${w.id}: not taken`); continue }
    const swing = (PLAN_SWINGS as readonly string[]).includes(String(o.swing)) ? (o.swing as PlanOpening['swing']) : 'UNKNOWN'
    // the opening's place in the plan, carried through the closure onto the closed wall
    const u0: [number, number] = [(orig.to[0] - orig.from[0]) / len, (orig.to[1] - orig.from[1]) / len]
    const c0 = tf(orig.from[0] + u0[0] * (offsetM.v + widthM.v / 2), orig.from[1] + u0[1] * (offsetM.v + widthM.v / 2))
    const e0 = tf(orig.from[0] + u0[0] * offsetM.v, orig.from[1] + u0[1] * offsetM.v)
    const e1 = tf(orig.from[0] + u0[0] * (offsetM.v + widthM.v), orig.from[1] + u0[1] * (offsetM.v + widthM.v))
    const [fx, fy] = xy(w.from)
    const [tx, ty] = xy(w.to)
    const L1 = Math.hypot(tx - fx, ty - fy)
    const u1 = [(tx - fx) / L1, (ty - fy) / L1]
    const width1 = s6(Math.hypot(e1[0] - e0[0], e1[1] - e0[1]))
    const off1 = s6((c0[0] - fx) * u1[0] + (c0[1] - fy) * u1[1] - width1 / 2)
    let offsetN = offsetM
    if (Math.abs(off1 - offsetM.v) > 0.005) { adjustments.push({ subject: `opening ${id}.offsetM`, from: offsetM.v, to: off1, why: 'carried with its wall through the closure' }); offsetN = { ...offsetM, v: off1 } }
    let widthN = widthM
    if (Math.abs(width1 - widthM.v) > 0.005) { adjustments.push({ subject: `opening ${id}.widthM`, from: widthM.v, to: width1, why: 'scaled with the axis it lies on' }); widthN = { ...widthM, v: width1 } }
    const pxw = isNum(o.pxWidth) && o.pxWidth > 0 ? o.pxWidth : undefined
    openings.push({ id, kind, wallId, offsetM: offsetN, widthM: widthN, heightM, sillM, swing, ...(typeof o.literal === 'string' && o.literal.trim() ? { literal: o.literal.trim().slice(0, 20) } : {}), ...(pxw ? { pxWidth: pxw } : {}) })
  }
  const stairs: PlanStair[] = arr('stairs').flatMap((q, i) => {
    const o = (q ?? {}) as Record<string, unknown>
    const id = typeof o.id === 'string' && o.id ? o.id.slice(0, 40) : `S${i + 1}`
    const polygon = (Array.isArray(o.polygon) ? o.polygon : []).map((p, k) => pointOf(p, `stair ${id}.polygon[${k}]`, checks))
    if (polygon.length < 3 || !polygon.every(known) || !polygon.every(inside)) { refuse('STAIR_UNPLACED', `stair ${id}`, `stair ${id}: its footprint is incomplete or outside the frame: not taken`); return [] }
    if (ringArea(polygon.map(xy)) < 1) { refuse('STAIR_TOO_SMALL', `stair ${id}`, `stair ${id}: its footprint covers under 1 m²: not taken`); return [] }
    const up = ['X+', 'X-', 'Y+', 'Y-'].includes(String(o.up)) ? (o.up as PlanStair['up']) : 'UNKNOWN'
    return [{ id, polygon, up, risers: numOf(o.risers, `stair ${id}.risers`, checks) }]
  })
  const storey = (STOREYS as readonly string[]).includes(String(r.storey)) ? (r.storey as PlanReadResult['storey']) : 'UNKNOWN'
  const roofs: PlanRoof[] = arr('roofs').flatMap((q, i) => {
    const o = (q ?? {}) as Record<string, unknown>
    const id = typeof o.id === 'string' && o.id ? o.id.slice(0, 40) : `RF${i + 1}`
    const covers = (Array.isArray(o.covers) ? o.covers : []).map((p, k) => pointOf(p, `roof ${id}.covers[${k}]`, checks))
    if (covers.length < 3 || !covers.every(known) || !covers.every(inside)) { refuse('ROOF_UNPLACED', `roof ${id}`, `roof ${id}: what it covers is incomplete or outside the frame: not taken`); return [] }
    const kind = (PLAN_ROOF_KINDS as readonly string[]).includes(String(o.kind)) ? (o.kind as PlanRoof['kind']) : 'OTHER'
    const ridge: PlanRoof['ridge'] = o.ridge === 'X' || o.ridge === 'Y' ? o.ridge : 'NONE'
    const eavesM = numOf(o.eavesM, `roof ${id}.eavesM`, checks)
    const ridgeM = numOf(o.ridgeM, `roof ${id}.ridgeM`, checks)
    const clash = eavesM.v !== null && ridgeM.v !== null && kind !== 'FLAT' && ridgeM.v <= eavesM.v
    if (clash) refuse('ROOF_HEIGHTS', `roof ${id}`, `roof ${id}: its ridge ${ridgeM.v} m is not above its eaves ${eavesM.v} m — the heights are dropped`)
    const meets = (Array.isArray(o.meets) ? o.meets : []).flatMap((m) => { const q2 = (m ?? {}) as { roofId?: unknown; how?: unknown }; return (PLAN_ROOF_RELATIONS as readonly string[]).includes(String(q2.how)) && typeof q2.roofId === 'string' ? [{ roofId: q2.roofId, how: q2.how as PlanRoof['meets'][number]['how'] }] : [] })
    const none: PlanNum = { v: null, s: 'UNKNOWN' }
    return [{ id, covers: covers.map((p) => tfPoint(p, tf)), kind, ridge, eavesM: clash ? none : eavesM, ridgeM: clash ? none : ridgeM, pitchDeg: numOf(o.pitchDeg, `roof ${id}.pitchDeg`, checks), meets }]
  })
  const selfChecks: PlanSelfCheck[] = arr('selfChecks').flatMap((q) => { const o = (q ?? {}) as Record<string, unknown>; return isNum(o.metricRatio) && isNum(o.pixelRatio) ? [{ a: String(o.a ?? ''), b: String(o.b ?? ''), metricRatio: s6(o.metricRatio), pixelRatio: s6(o.pixelRatio), ok: o.ok === true, ...(typeof o.note === 'string' && o.note ? { note: o.note.slice(0, 160) } : {}) }] : [] })
  const plan: PlanReadResult = { schema: PLAN_READ_SCHEMA, schemaVersion: PLAN_READ_VERSION, frameId: meta.frameId, storey, imageSha256: meta.imageSha256, frame: { anchor: String(frameRaw.anchor ?? '').slice(0, 300), widthM, depthM }, outline: outline ? outline.map((p) => tfPoint(p, tf)) : null, chains, walls, openings, stairs: stairs.map((q) => ({ ...q, polygon: q.polygon.map((p) => tfPoint(p, tf)) })), rooms: rooms.map((q) => (q.polygon ? { ...q, polygon: q.polygon.map((p) => tfPoint(p, tf)) } : q)), checks, roofs, selfChecks, adjustments, closure: closed.closure }
  proportionCheck(plan)
  if (plan.closure.state === 'DISPUTED') plan.checks.push({ code: 'CLOSURE_DISPUTED', subject: 'frame', effect: 'REFUSED', why: plan.closure.why })
  return { plan, refused: plan.checks.filter((c) => c.effect === 'REFUSED').map((c) => `${c.code}: ${c.why}`) }
}

// ---- the trust policy's closure and proportion check (H8, the OWNER's decision) -----------------------------------

export const PLAN_CLOSURE = {
  /** a run within this many degrees of an axis is made exactly orthogonal */
  orthoDeg: 3,
  /** wall lines this near across are one line */
  lineM: 0.03,
  /** the misclosure an axis may carry and still close (distributed proportionally over it) */
  closeShare: 0.05,
  /** an end this near a wall line (beyond the wall's half thickness) snaps onto it */
  snapM: 0.25,
  /** a wall's or opening's metres against the picture's pixels, off the read's median scale by more than this: downgraded */
  offShare: 0.12,
  /** … by more than this: disputed (refused) */
  grossShare: 0.25,
  /** pixels of slack in a rough place */
  slackPx: 4,
} as const

type Tf = (x: number, y: number) => [number, number]
const setV = (n: PlanNum, v: number): PlanNum => ({ ...n, v: s6(v) })
function tfPoint(p: PlanPoint, tf: Tf): PlanPoint {
  if (!known(p)) return p
  const [x, y] = tf(p.x.v, p.y.v)
  return { x: setV(p.x, x), y: setV(p.y, y) }
}

/** Orthogonal runs, one line per wall line, the outer faces on the frame (≤ 5 % per axis), ends snapped onto wall lines. */
export function closeWalls(input: readonly PlanWall[], W: number, D: number): { walls: PlanWall[]; adjustments: PlanAdjustment[]; tf: Tf; closure: PlanReadResult['closure'] } {
  const C = PLAN_CLOSURE
  const adj: PlanAdjustment[] = []
  const walls = input.map((w) => ({ ...w, from: { ...w.from }, to: { ...w.to } }))
  const note = (subject: string, from: number, to: number, why: string): void => { if (Math.abs(from - to) > 0.001) adj.push({ subject, from: s6(from), to: s6(to), why }) }
  const isH = (w: PlanWall): boolean => Math.abs((w.to.y.v as number) - (w.from.y.v as number)) <= Math.abs((w.to.x.v as number) - (w.from.x.v as number))
  // 1. orthogonal
  for (const w of walls) {
    const [fx, fy, tx, ty] = [w.from.x.v as number, w.from.y.v as number, w.to.x.v as number, w.to.y.v as number]
    const across = isH(w) ? Math.abs(ty - fy) : Math.abs(tx - fx)
    const along = isH(w) ? Math.abs(tx - fx) : Math.abs(ty - fy)
    const dev = (Math.atan2(across, along) * 180) / Math.PI
    if (dev === 0 || dev > C.orthoDeg) continue
    if (isH(w)) { const m = (fy + ty) / 2; note(`wall ${w.id}.y`, fy, m, `run ${dev.toFixed(1)}° off the x axis made orthogonal`); w.from.y = setV(w.from.y, m); w.to.y = setV(w.to.y, m) }
    else { const m = (fx + tx) / 2; note(`wall ${w.id}.x`, fx, m, `run ${dev.toFixed(1)}° off the y axis made orthogonal`); w.from.x = setV(w.from.x, m); w.to.x = setV(w.to.x, m) }
  }
  // 2. one line per wall line (length-weighted mean of the runs within `lineM` across)
  for (const horiz of [true, false]) {
    const ws = walls.filter((w) => isH(w) === horiz).map((w) => ({ w, at: horiz ? (w.from.y.v as number) : (w.from.x.v as number), len: Math.hypot((w.to.x.v as number) - (w.from.x.v as number), (w.to.y.v as number) - (w.from.y.v as number)) })).sort((a, b) => a.at - b.at)
    let group: typeof ws = []
    const flush = (): void => {
      if (group.length > 1) {
        const m = group.reduce((t, q) => t + q.at * q.len, 0) / group.reduce((t, q) => t + q.len, 0)
        for (const q of group) {
          note(`wall ${q.w.id}.${horiz ? 'y' : 'x'}`, q.at, m, `on one line with ${group.filter((g) => g !== q).map((g) => g.w.id).join(', ')}`)
          if (horiz) { q.w.from.y = setV(q.w.from.y, m); q.w.to.y = setV(q.w.to.y, m) } else { q.w.from.x = setV(q.w.from.x, m); q.w.to.x = setV(q.w.to.x, m) }
        }
      }
      group = []
    }
    for (const q of ws) { if (group.length > 0 && q.at - group[group.length - 1].at > C.lineM) flush(); group.push(q) }
    flush()
  }
  // 3. the outer faces on the frame: per axis, the box of the exterior walls' outer faces laid on 0..W / 0..D
  const ext = walls.filter((w) => w.kind === 'EXTERIOR')
  const faces = (alongX: boolean): [number, number] | undefined => {
    const vs = ext.filter((w) => isH(w) !== alongX).flatMap((w) => { const c = alongX ? (w.from.x.v as number) : (w.from.y.v as number); const h = (w.thicknessM.v as number) / 2; return [c - h, c + h] })
    return vs.length >= 2 ? [Math.min(...vs), Math.max(...vs)] : undefined
  }
  const axis = (f: [number, number] | undefined, ext0: number, name: string): { o: number; k: number; ok: boolean; why: string } => {
    if (!f) return { o: 0, k: 1, ok: true, why: `${name}: no exterior run across it; taken as stated` }
    const k = ext0 / (f[1] - f[0])
    const off = Math.abs(1 - 1 / k)
    if (off > C.closeShare) return { o: f[0], k, ok: false, why: `${name}: the exterior walls' outer faces span ${(f[1] - f[0]).toFixed(3)} m, the frame ${ext0} m (${(off * 100).toFixed(1)} % > ${C.closeShare * 100} %): the read does not close` }
    return { o: f[0], k, ok: true, why: `${name}: outer faces ${f[0].toFixed(3)}..${f[1].toFixed(3)} m on the frame 0..${ext0} m (misclosure ${(off * 100).toFixed(2)} %, distributed proportionally)` }
  }
  const ax = axis(faces(true), W, 'x')
  const ay = axis(faces(false), D, 'y')
  if (!ax.ok || !ay.ok) return { walls, adjustments: adj, tf: (x, y) => [x, y], closure: { state: 'DISPUTED', why: [ax, ay].filter((q) => !q.ok).map((q) => q.why).join('; ') } }
  const tf: Tf = (x, y) => [s6((x - ax.o) * ax.k), s6((y - ay.o) * ay.k)]
  if (Math.abs(ax.k - 1) > 1e-6 || Math.abs(ax.o) > 1e-6 || Math.abs(ay.k - 1) > 1e-6 || Math.abs(ay.o) > 1e-6) {
    adj.push({ subject: 'frame.x', from: s6(ax.o), to: 0, why: `${ax.why} (scale ${ax.k.toFixed(5)})` }, { subject: 'frame.y', from: s6(ay.o), to: 0, why: `${ay.why} (scale ${ay.k.toFixed(5)})` })
    for (const w of walls) { w.from = tfPoint(w.from, tf); w.to = tfPoint(w.to, tf) }
  }
  // 4. partition ends onto the wall lines they run to (a T onto the host's axis), within the snap reach beyond its half thickness
  for (const w of walls) {
    if (w.kind !== 'PARTITION') continue
    for (const end of ['from', 'to'] as const) {
      const p = xy(w[end])
      const horiz = isH(w)
      let best: { d: number; to: [number, number]; host: string } | undefined
      for (const o of walls) {
        if (o === w || isH(o) === horiz) continue
        const [a, b] = [xy(o.from), xy(o.to)]
        const half = (o.thicknessM.v as number) / 2
        const at = horiz ? a[0] : a[1]
        const [lo, hi] = horiz ? [Math.min(a[1], b[1]), Math.max(a[1], b[1])] : [Math.min(a[0], b[0]), Math.max(a[0], b[0])]
        const alongP = horiz ? p[1] : p[0]
        if (alongP < lo - C.snapM || alongP > hi + C.snapM) continue
        const d = Math.abs((horiz ? p[0] : p[1]) - at)
        if (d > half + C.snapM) continue
        // only the end's own side: the nearer end of the wall runs to it
        const other = xy(w[end === 'from' ? 'to' : 'from'])
        if (Math.abs((horiz ? other[0] : other[1]) - at) < d) continue
        const to: [number, number] = horiz ? [at, p[1]] : [p[0], at]
        if (!best || d < best.d) best = { d, to, host: o.id }
      }
      if (best && best.d > 0.001) {
        note(`wall ${w.id}.${end}.${horiz ? 'x' : 'y'}`, horiz ? p[0] : p[1], horiz ? best.to[0] : best.to[1], `the end snapped onto the line of ${best.host}`)
        w[end] = { x: setV(w[end].x, best.to[0]), y: setV(w[end].y, best.to[1]) }
      }
    }
  }
  return { walls, adjustments: adj, tf, closure: { state: 'CLOSED', why: `${ax.why}; ${ay.why}`, scale: { x: s6(ax.k), y: s6(ay.k) } } }
}

/**
 * The deterministic counterpart of the reader's own proportion check: every wall's metres against its rough place in the
 * picture (px), every opening's width against its pixel width; the read's own median pixels per metre is the scale. An
 * element off it beyond `offShare` (less the rough place's slack) is DOWNGRADED (taken, named), beyond `grossShare` it is
 * refused (DISPUTED) — a wall with its openings. The reader's own checks marked not ok are named.
 */
export function proportionCheck(plan: PlanReadResult): void {
  const C = PLAN_CLOSURE
  const items: Array<{ kind: 'wall' | 'opening'; id: string; m: number; px: number }> = []
  for (const w of plan.walls) if (w.px) { const m = Math.hypot((w.to.x.v as number) - (w.from.x.v as number), (w.to.y.v as number) - (w.from.y.v as number)); const px = Math.hypot(w.px[1][0] - w.px[0][0], w.px[1][1] - w.px[0][1]); if (m >= 1 && px > 0) items.push({ kind: 'wall', id: w.id, m, px }) }
  for (const o of plan.openings) if (o.pxWidth && o.widthM.v !== null && o.widthM.v >= 0.6) items.push({ kind: 'opening', id: o.id, m: o.widthM.v, px: o.pxWidth })
  for (const c of plan.selfChecks.filter((q) => !q.ok)) plan.checks.push({ code: 'READER_PROPORTION_FLAG', subject: `${c.a} / ${c.b}`, effect: 'NOTED', why: `the reader's own check: ${c.a} / ${c.b} is ${c.metricRatio} in metres and ${c.pixelRatio} in pixels${c.note ? ` (${c.note})` : ''}` })
  if (items.length < 4) return
  const scales = items.map((q) => q.px / q.m).sort((a, b) => a - b)
  const med = scales[Math.floor(scales.length / 2)]
  plan.closure.proportionScalePxPerM = s6(med)
  const refusedWalls = new Set<string>()
  for (const q of items) {
    const dev = Math.abs(q.px / q.m / med - 1) - C.slackPx / q.px
    const el = q.kind === 'wall' ? plan.walls.find((w) => w.id === q.id) : plan.openings.find((o) => o.id === q.id)
    if (!el) continue
    if (dev > C.grossShare) {
      plan.checks.push({ code: 'PROPORTION_GROSS', subject: `${q.kind} ${q.id}`, effect: 'REFUSED', why: `${q.kind} ${q.id}: ${q.m.toFixed(2)} m over ${q.px.toFixed(0)} px is ${(q.px / q.m).toFixed(1)} px/m, the read's median ${med.toFixed(1)} px/m (${(dev * 100).toFixed(0)} % off beyond the slack): the picture's proportions contradict it — not taken` })
      if (q.kind === 'wall') refusedWalls.add(q.id)
      else plan.openings = plan.openings.filter((o) => o.id !== q.id)
    } else if (dev > C.offShare) {
      plan.checks.push({ code: 'PROPORTION_OFF', subject: `${q.kind} ${q.id}`, effect: 'DOWNGRADED', why: `${q.kind} ${q.id}: ${(q.px / q.m).toFixed(1)} px/m against the read's median ${med.toFixed(1)} px/m (${(dev * 100).toFixed(0)} % off): taken, named` })
      el.proportion = 'OFF'
    } else el.proportion = 'OK'
  }
  if (refusedWalls.size > 0) { plan.walls = plan.walls.filter((w) => !refusedWalls.has(w.id)); plan.openings = plan.openings.filter((o) => !refusedWalls.has(o.wallId)) }
}

// ---- the request ---------------------------------------------------------------------------------------------------

export type PlanReadFrame = { frameId: string; storey: string; raster: Raster; caption: string; /** plan-read/2: elevations and a section of the same house, attached after the plan for the roofs */ context?: ReadonlyArray<{ caption: string; raster: Raster }> }
export type PlanReadRecord = { frameId: string; storey: string; raw: unknown; plan?: PlanReadResult; refused: string[]; usd: number; requestId?: string; model: string; effort?: string; promptVersion: string; response: 'COMPLETE' | 'TRUNCATED' | 'REFUSED' | 'NO_TOOL_CALL' | 'FAILED' }
export type PlanReadSummary = { version: string; promptVersion: string; reads: PlanReadRecord[]; usd: number }
type Ctx = { model: ConsultantModel; price: Price; spend?: ConsultSpend; record?: (e: { at: string; kind: string; [k: string]: unknown }) => void; signal?: AbortSignal; now?: () => Date }

const toolInput = (turn: ModelTurn, name: string): unknown => (turn.content as Array<{ type: string; name?: string; input?: unknown }>).find((b) => b.type === 'tool_use' && b.name === name)?.input

/** One request per storey plan; nothing of the analyzer's is in it (the picture is the frame's raster, downscaled only above 1400 px). */
export async function readPlans(ctx: Ctx, frames: readonly PlanReadFrame[]): Promise<PlanReadSummary> {
  const reads: PlanReadRecord[] = []
  for (const f of frames) {
    const pic = pictureOf(f.raster)
    const imageSha256 = createHash('sha256').update(pic.png).digest('hex')
    const content = [
      { type: 'text', text: `The ${f.storey.toLowerCase()} floor plan of a house — "${f.caption}". Report it in metres in the plan frame.` },
      { type: 'image', source: { type: 'base64', media_type: 'image/png', data: Buffer.from(pic.png).toString('base64') } },
      ...((f.context ?? []).length > 0 ? [{ type: 'text', text: `Attached after the plan, for the roofs (item 7) and heights only — not to be read as plans: ${(f.context ?? []).map((c, i) => `picture ${i + 2}: "${c.caption}"`).join('; ')}.` }] : [{ type: 'text', text: 'No elevation or section is attached: give roofs as an empty list.' }]),
      ...(f.context ?? []).map((c) => ({ type: 'image', source: { type: 'base64', media_type: 'image/png', data: Buffer.from(pictureOf(c.raster).png).toString('base64') } })),
    ]
    const at = (): string => (ctx.now ?? (() => new Date()))().toISOString()
    const r = await sendOne(ctx, `plan read ${f.frameId}`, PLAN_READ_SYSTEM, content, PLAN_READ_TOOL, 1 + (f.context ?? []).length)
    if ('failed' in r) {
      ctx.record?.({ at: at(), kind: 'PLAN_READ_FAILED', frameId: f.frameId, why: r.failed })
      reads.push({ frameId: f.frameId, storey: f.storey, raw: null, refused: [r.failed], usd: 0, model: ctx.model.model, ...(ctx.model.effort ? { effort: ctx.model.effort } : {}), promptVersion: PLAN_READ_PROMPT_VERSION, response: 'FAILED' })
      continue
    }
    const raw = toolInput(r.turn, PLAN_READ_TOOL.name)
    const response: PlanReadRecord['response'] = r.turn.stopReason === 'refusal' ? 'REFUSED' : r.turn.stopReason === 'max_tokens' ? 'TRUNCATED' : raw === undefined ? 'NO_TOOL_CALL' : 'COMPLETE'
    const parsed = response === 'COMPLETE' ? parsePlanRead(raw, { frameId: f.frameId, imageSha256 }) : { refused: [`${response}: the answer is not read (stop_reason ${r.turn.stopReason ?? 'none'})`] }
    ctx.record?.({ at: at(), kind: 'PLAN_READ', frameId: f.frameId, storey: f.storey, response, walls: parsed.plan?.walls.length ?? 0, openings: parsed.plan?.openings.length ?? 0, rooms: parsed.plan?.rooms.length ?? 0, refused: parsed.refused.length, usd: r.usd })
    reads.push({ frameId: f.frameId, storey: f.storey, raw: raw ?? null, ...(parsed.plan ? { plan: parsed.plan } : {}), refused: parsed.refused, usd: r.usd, ...(r.turn.requestId ? { requestId: r.turn.requestId } : {}), model: r.turn.model, ...(ctx.model.effort ? { effort: ctx.model.effort } : {}), promptVersion: PLAN_READ_PROMPT_VERSION, response })
  }
  return { version: PLAN_READ_VERSION, promptVersion: PLAN_READ_PROMPT_VERSION, reads, usd: Math.round(reads.reduce((a, q) => a + q.usd, 0) * 1e6) / 1e6 }
}
