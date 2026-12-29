/**
 * A house from what the owner drew: outlines and lines on a plan, doors and windows on them, and the roof that was
 * chosen. The kernel's commands build the walls, floors and the roof; partitions, doors and windows go in as the very
 * edits the owner would make by hand, so a sketch obeys the same rules as the editor and is edited on like any house.
 *
 * What was not drawn is an assumption and says so (`ASSUMED`): heights, wall thicknesses, pitch, overhang.
 * What cannot be built is left out and named; the rest stands.
 */
import { applyCommands, type BuildingCommand } from '@buildapp/commands'
import { applyDeliveryRules } from '@buildapp/geometry'
import { createEmptyModel, layoutStair, type CanonicalBuildingModel, type StairDirection, type Vec2, type Wall } from '@buildapp/model'
import { alongOf, lineOfWall, outOf, tidy } from './plan.js'
import { editorOf, performEdit } from './perform.js'
import type { EditNotice } from './protocol.js'
import { areaOf, inside, isSimple, ringOf } from './sketch-plan.js'
import { roofOver, type SketchRoofPlan } from './sketch-roof.js'

export const SKETCH_SCHEMA = 'buildapp.house-sketch'

export type SketchRoofKind = 'GABLE' | 'HIP' | 'SHED' | 'FLAT'
export type SketchOpeningKind = 'WINDOW' | 'BALCONY_DOOR' | 'DOOR' | 'GARAGE_DOOR' | 'PASSAGE'
export type SketchSide = 'MIN_X' | 'MAX_X' | 'MIN_Z' | 'MAX_Z'

export type SketchStorey = {
  /** Outer faces of the outside walls, in metres: x to the right, z from the street into the house. */
  outline: Vec2[]
  /** The middle lines of the walls inside. */
  partitions?: Array<{ a: Vec2; b: Vec2; thickness?: number }>
  openings?: Array<{ kind: SketchOpeningKind; at: Vec2; width?: number; height?: number; sill?: number }>
  rooms?: Array<{ at: Vec2; name: string }>
  /** Up to the storey above: its box on the plan starts at `at` and goes `direction`. */
  stair?: { at: Vec2; direction: StairDirection }
  /** Floor to floor. */
  height?: number
}

export type HouseSketch = {
  schema: typeof SKETCH_SCHEMA
  schemaVersion: 1
  /** Identity of the model: letters, digits, dashes. */
  id: string
  name: string
  /** From the ground up. */
  storeys: SketchStorey[]
  /** Rooms under the roof over the last storey: how high its outside walls stand. */
  attic?: { knee: number }
  /** `ridge`: which way the ridge runs; `high`: a lean-to's high side. */
  roof: { kind: SketchRoofKind; pitch?: number; ridge?: 'X' | 'Z'; high?: SketchSide; overhang?: number }
  wallThickness?: number
  /** Where the plan came from, in the owner's words. */
  source?: string
}

export type SketchResult = { ok: true; model: CanonicalBuildingModel; notices: EditNotice[] } | { ok: false; refusal: { code: string; target?: string } }

export const SKETCH = {
  storeyHeight: 3,
  wall: 0.42,
  slab: 0.3,
  roofThickness: 0.3,
  /** Pitches a roof of each kind takes when none is said. */
  pitch: { GABLE: 38, HIP: 28, SHED: 12, FLAT: 0 } as Record<SketchRoofKind, number>,
  overhang: { GABLE: 0.6, HIP: 0.7, SHED: 0.4, FLAT: 0 } as Record<SketchRoofKind, number>,
  parapet: 0.35,
  largest: 60,
  leastArea: 6,
} as const

const MATERIALS: ReadonlyArray<[string, string, string, number?]> = [
  ['mat-wall', 'Rendered wall', '#eeebe4'],
  ['mat-slab', 'Concrete slab', '#c9c6c0'],
  ['mat-roof', 'Roof covering', '#4f545a'],
  ['mat-member', 'Facade member', '#ece9e2'],
  ['mat-glass', 'Glazing', '#9fc3d8', 0.35],
  ['mat-timber', 'Timber', '#ad8d70'],
  ['mat-partition', 'Partition', '#d9d5cc'],
  ['mat-gate', 'Garage door', '#55585c'],
]

type Storey = SketchStorey & { ring: Vec2[]; elevation: number; tall: number; attic: boolean }

const assumed = (interpretation: string) => ({ status: 'ASSUMED' as const, interpretation })

/** The storeys with their floors' heights, or what is wrong with them. */
function storeysOf(sketch: HouseSketch): Storey[] | { code: string; target?: string } {
  if (sketch.storeys.length === 0 || sketch.storeys.length > 4) return { code: 'NO_ROOM' }
  const out: Storey[] = []
  let elevation = 0
  for (const [i, s] of sketch.storeys.entries()) {
    const ring = ringOf(s.outline)
    if (!isSimple(ring) || areaOf(ring) < SKETCH.leastArea || ring.some((p) => !Number.isFinite(p.x + p.z))) return { code: 'UNSUPPORTED_SHAPE', target: `lvl-${i}` }
    const [xs, zs] = [ring.map((p) => p.x), ring.map((p) => p.z)]
    if (Math.max(...xs) - Math.min(...xs) > SKETCH.largest || Math.max(...zs) - Math.min(...zs) > SKETCH.largest) return { code: 'OUT_OF_RANGE', target: `lvl-${i}` }
    const tall = Math.min(6, Math.max(2.4, s.height ?? SKETCH.storeyHeight))
    out.push({ ...s, ring, elevation: tidy(elevation), tall, attic: false })
    elevation += tall
  }
  if (sketch.attic) {
    const top = out[out.length - 1]
    out.push({ outline: top.outline, ring: top.ring, elevation: tidy(elevation), tall: Math.min(2.4, Math.max(0.3, sketch.attic.knee)), attic: true })
  }
  return out
}

/** A stair of two flights side by side, turning half round, from [at] along [direction]; null when it cannot be laid out. */
function stairFor(id: string, from: Storey, to: Storey, stair: NonNullable<SketchStorey['stair']>): { command: BuildingCommand; hole: Vec2[] } | null {
  const rise = to.elevation - from.elevation
  const risers = Math.max(12, Math.round(rise / 0.176))
  const winders = 4
  const first = Math.floor((risers - winders) / 2)
  const segments = [
    { kind: 'FLIGHT' as const, risers: first, going: 0.27 },
    { kind: 'WINDER' as const, risers: winders, turn: 'RIGHT' as const, angleDeg: 180 as const },
    { kind: 'FLIGHT' as const, risers: risers - winders - first, going: 0.27 },
  ]
  const body = { id, levelId: 'lvl-a', toLevelId: 'lvl-b', start: { x: tidy(stair.at.x), z: tidy(stair.at.z) }, direction: stair.direction, width: 0.95, waist: 0.16, segments }
  const level = (l: Storey, i: string) => ({ id: i, buildingId: 'b', name: i, index: 0, elevation: l.elevation, height: l.tall })
  const laid = layoutStair(body as Parameters<typeof layoutStair>[0], level(from, 'lvl-a') as never, level(to, 'lvl-b') as never)
  if (!laid.ok || !laid.extent) return null
  const e = laid.extent
  return {
    command: { type: 'createStair', ...body } as unknown as BuildingCommand,
    hole: [
      { x: e.minX, z: e.minZ },
      { x: e.maxX, z: e.minZ },
      { x: e.maxX, z: e.maxZ },
      { x: e.minX, z: e.maxZ },
    ].map((p) => ({ x: tidy(p.x), z: tidy(p.z) })),
  }
}

export function buildSketch(sketch: HouseSketch): SketchResult {
  const storeys = storeysOf(sketch)
  if (!Array.isArray(storeys)) return { ok: false, refusal: storeys }
  const T = Math.min(0.7, Math.max(0.2, sketch.wallThickness ?? SKETCH.wall))
  const notices: EditNotice[] = []
  const top = storeys[storeys.length - 1]
  const kind = sketch.roof.kind
  const pitch = kind === 'FLAT' ? 0 : Math.min(60, Math.max(kind === 'SHED' ? 3 : 10, sketch.roof.pitch ?? SKETCH.pitch[kind]))

  // the roof lies on the outer edge of the last storey's walls
  const plan = roofOver({ ring: top.ring, kind, pitch, ridge: sketch.roof.ridge, high: sketch.roof.high, underside: tidy(top.elevation + top.tall), thickness: SKETCH.roofThickness, inset: kind === 'FLAT' ? T : 0 })
  if (!plan) return { ok: false, refusal: { code: 'ROOF_WOULD_BREAK' } }
  if (plan.simplified) notices.push({ code: 'ROOF_SIMPLIFIED' })
  // where a storey stands out from under the next one it has a flat roof of its own
  const lower: Array<{ storey: number; plan: SketchRoofPlan }> = []
  storeys.slice(0, -1).forEach((s, i) => {
    for (const ring of partsOutside(s.ring, storeys[i + 1].ring)) {
      const p = roofOver({ ring, kind: 'FLAT', pitch: 0, underside: tidy(s.elevation + s.tall), thickness: SKETCH.roofThickness, inset: 0 })
      if (p) lower.push({ storey: i, plan: p })
    }
  })

  const program: BuildingCommand[] = []
  const push = (c: Record<string, unknown>): void => void program.push(c as unknown as BuildingCommand)
  push({ type: 'setModelName', name: sketch.name })
  push({ type: 'createBuilding', id: 'bld-sketch', name: sketch.name })
  for (const [id, name, color, opacity] of MATERIALS) push({ type: 'defineMaterial', id, name, color, ...(opacity ? { opacity } : {}) })
  storeys.forEach((s, i) => push({ type: 'createLevel', id: `lvl-${i}`, name: i === 0 ? 'Ground' : `Level ${i}`, index: i, elevation: s.elevation, height: s.attic ? tidy(Math.max(2, plan.ridge - s.elevation)) : s.tall }))

  const planeIds: string[] = []
  const roofs = [{ storey: storeys.length - 1, plan, id: 'roof' }, ...lower.map((l, k) => ({ ...l, id: `roof-low-${k}` }))]
  for (const r of roofs) {
    r.plan.planes.forEach((p, k) => {
      const id = `${r.id}-plane-${k}`
      if (r.id === 'roof') planeIds.push(id)
      push({ type: 'createRoofPlane', id, levelId: `lvl-${r.storey}`, boundary: p.boundary, datum: p.datum, pitchDeg: p.pitchDeg, downslope: p.downslope, thickness: SKETCH.roofThickness, materialId: 'mat-roof', evidence: assumed('the roof the owner chose, laid over the drawn outline') })
    })
    r.plan.creases.forEach((c, k) => push({ type: 'connectRoofPlanes', id: `${r.id}-crease-${k}`, kind: c.kind, planeIds: [`${r.id}-plane-${c.planes[0]}`, `${r.id}-plane-${c.planes[1]}`], segment: { start: c.a, end: c.b } }))
    r.plan.free.forEach((e, k) => push({ type: 'createRoofEdge', id: `${r.id}-edge-${k}`, kind: e.kind, planeId: `${r.id}-plane-${e.plane}`, start: e.a, end: e.b }))
  }

  storeys.forEach((s, i) => {
    const last = i === storeys.length - 1
    const under = i > 0 ? inside(s.ring, T - 0.02) : s.ring
    const below = i > 0 ? storeys[i - 1] : undefined
    const stair = below?.stair ? stairFor(`stair-${i - 1}`, below, s, below.stair) : null
    const room = inside(s.ring, T)
    const clear = stair !== null && stair.hole.every((p) => within(room, p) && within(inside(below!.ring, T), p))
    if (below?.stair && !clear) notices.push({ code: 'SKETCH_LEFT_OUT', target: 'STAIR' })
    push({ type: 'createSlab', id: `slab-${i}`, levelId: `lvl-${i}`, polygon: under, ...(clear ? { holes: [stair!.hole] } : {}), topOffset: 0, thickness: SKETCH.slab, materialId: 'mat-slab' })
    const roofed = last && kind !== 'FLAT'
    push({
      type: 'createWallRing', id: `ring-${i}`, levelId: `lvl-${i}`, polygon: s.ring, thickness: T,
      height: roofed ? tidy(plan.ridge - s.elevation + 0.5) : last ? tidy(s.tall + SKETCH.roofThickness + SKETCH.parapet) : s.tall,
      ...(roofed ? { topProfile: { kind: 'FOLLOW_ROOF_PLANES', planeIds } } : {}),
      materialId: 'mat-wall',
      evidence: assumed('drawn by the owner; its height and thickness are assumptions'),
    })
    push({ type: 'createRoom', id: `room-${i}`, levelId: `lvl-${i}`, polygon: room, ...(clear ? { holes: [stair!.hole] } : {}) })
    if (clear) push({ ...(stair!.command as unknown as Record<string, unknown>), levelId: `lvl-${i - 1}`, toLevelId: `lvl-${i}` })
  })

  const run = applyCommands(createEmptyModel(sketch.id, sketch.name), program)
  if (run.failedAt !== undefined) {
    return { ok: false, refusal: { code: 'UNSUPPORTED_SHAPE' } }
  }
  let model = applyDeliveryRules(run.model).model
  let serial = 1
  const edit = (e: Parameters<typeof performEdit>[1]): boolean => {
    const r = performEdit(model, e, serial)
    serial += 1
    if (r.ok) model = r.model
    return r.ok
  }

  // eaves: as far out as asked, or as far as the roof takes it
  const overhang = Math.min(1.5, Math.max(0, sketch.roof.overhang ?? SKETCH.overhang[kind]))
  const sides = (editorOf(model, planeIds[0])?.sheet(model, planeIds[0])?.params ?? []).map((p) => p.key).filter((k) => k.startsWith('overhang'))
  const out = (share: number, keys: readonly string[]) => edit({ type: 'SET', target: planeIds[0], values: Object.fromEntries(keys.map((k) => [k, tidy(overhang * share)])) })
  // all sides at once; where that fails, each for itself
  if (overhang > 0.01 && ![1, 0.6].some((share) => out(share, sides))) for (const k of sides) if (!out(1, [k])) out(0.5, [k])

  storeys.forEach((s, i) => {
    const levelId = `lvl-${i}`
    const y = s.elevation
    // the long ones first: the short ones run up to them
    for (const p of joinedUp(s.partitions ?? [], s.ring, T)) {
      const done = edit({ type: 'ADD', what: 'PARTITION', host: `slab-${i}`, at: { x: p.a.x, y, z: p.a.z }, values: { x2: p.b.x, z2: p.b.z, ...(p.thickness ? { thickness: p.thickness } : {}) } })
      if (!done) notices.push({ code: 'SKETCH_LEFT_OUT', target: 'PARTITION' })
    }
    // the largest first: what is wide needs its place most
    const holes = [...(s.openings ?? [])].sort((p, q) => (q.width ?? 0) - (p.width ?? 0))
    for (const o of holes) {
      const wall = nearestWall(model, levelId, o.at, o.kind === 'DOOR' || o.kind === 'PASSAGE' ? undefined : 'EXTERIOR')
      const values = { ...(o.width ? { width: o.width } : {}), ...(o.height ? { height: o.height } : {}), ...(o.sill !== undefined ? { sill: o.sill } : {}) }
      const at = { x: o.at.x, y: y + 1.2, z: o.at.z }
      // a size that does not fit gives way to one that does
      const done = wall !== undefined && (edit({ type: 'ADD', what: o.kind, host: wall.id, at, values }) || (Object.keys(values).length > 0 && edit({ type: 'ADD', what: o.kind, host: wall.id, at })))
      if (!done) notices.push({ code: 'SKETCH_LEFT_OUT', target: o.kind })
    }
    for (const r of s.rooms ?? []) {
      const hit = model.rooms.find((x) => x.levelId === levelId && within(x.polygon, r.at))
      if (hit && r.name.trim() !== '') model = { ...model, rooms: model.rooms.map((x) => (x.id === hit.id ? { ...x, usage: r.name.trim(), name: r.name.trim() } : x)) }
    }
  })
  // the edits say USER_CONFIRMED of what the owner drew; heights and sizes nobody drew stay assumptions
  return { ok: true, model: applyDeliveryRules(model).model, notices: grouped(notices) }
}

type Line = NonNullable<SketchStorey['partitions']>[number]

/** How far short of the outside wall a drawn end may stop and still mean the wall. */
const SHORT_OF_M = 0.6
const longOf = (l: Line): number => Math.hypot(l.b.x - l.a.x, l.b.z - l.a.z)

/** The drawn lines as walls can stand: ends brought up to the outside walls, the long ones first, one crossing another in two pieces. */
function joinedUp(lines: readonly Line[], ring: Vec2[], T: number): Line[] {
  const room = inside(ring, T)
  const reach = (from: Vec2, to: Vec2): Vec2 => {
    const L = Math.hypot(to.x - from.x, to.z - from.z)
    const on = (k: number): Vec2 => ({ x: from.x + ((to.x - from.x) / L) * k, z: from.z + ((to.z - from.z) / L) * k })
    // from the middle out: to the last place before the wall, which the wall then runs up to
    for (let k = L / 2; k <= L + SHORT_OF_M; k += 0.01) if (!within(room, on(k))) return k > L / 2 ? on(k - 0.01) : to
    return to
  }
  const out: Line[] = []
  for (const l of lines.map((p) => ({ ...p, a: reach(p.b, p.a), b: reach(p.a, p.b) })).sort((p, q) => longOf(q) - longOf(p))) {
    const L = longOf(l)
    const u = { x: (l.b.x - l.a.x) / L, z: (l.b.z - l.a.z) / L }
    const cuts = out.flatMap((o) => {
      const v = { x: o.b.x - o.a.x, z: o.b.z - o.a.z }
      const d = u.x * v.z - u.z * v.x
      if (Math.abs(d) < 1e-3 * longOf(o)) return []
      const w = { x: o.a.x - l.a.x, z: o.a.z - l.a.z }
      const [t, s] = [(w.x * v.z - w.z * v.x) / d, (w.x * u.z - w.z * u.x) / d]
      return s > 0 && s < 1 && t > 0 && t < L ? [t] : []
    }).sort((p, q) => p - q)
    // what sticks out past a wall by less than this ends at the wall
    const at = [...(cuts[0] < 0.3 ? [] : [0]), ...cuts, ...(cuts.length > 0 && cuts[cuts.length - 1] > L - 0.3 ? [] : [L])]
    for (let i = 1; i < at.length; i++) if (at[i] - at[i - 1] > 0.05) out.push({ ...l, a: { x: l.a.x + u.x * at[i - 1], z: l.a.z + u.z * at[i - 1] }, b: { x: l.a.x + u.x * at[i], z: l.a.z + u.z * at[i] } })
  }
  // an end on another wall stops before it: the wall runs up to its face, wherever that one came to stand
  const shortOf = (l: Line, i: number, end: Vec2, from: Vec2): Vec2 => {
    const L = longOf(l)
    const u = { x: (end.x - from.x) / L, z: (end.z - from.z) / L }
    const by = out.flatMap((o, j) => {
      const M = longOf(o)
      const v = { x: (o.b.x - o.a.x) / M, z: (o.b.z - o.a.z) / M }
      const w = { x: end.x - o.a.x, z: end.z - o.a.z }
      const half = (o.thickness ?? 0.12) / 2
      const along = w.x * v.x + w.z * v.z
      if (j === i || Math.abs(u.x * v.z - u.z * v.x) < 0.5 || along < -0.3 || along > M + 0.3 || Math.abs(w.x * v.z - w.z * v.x) > half + 0.1) return []
      // of two that end at one corner the first goes on round it
      if (j > i) return along < half + 0.1 || along > M - half - 0.1 ? [-half] : []
      // at a slant the nearer side of this one gets to it first
      const sin = Math.abs(u.x * v.z - u.z * v.x)
      return [(half + ((l.thickness ?? 0.12) / 2) * Math.abs(u.x * v.x + u.z * v.z)) / sin + 0.12]
    })
    const back = by.length === 0 ? 0 : Math.max(...by)
    return L > back + 0.3 ? { x: end.x - u.x * back, z: end.z - u.z * back } : end
  }
  return out.map((l, i) => ({ ...l, a: shortOf(l, i, l.a, l.b), b: shortOf(l, i, l.b, l.a) }))
}

const grouped = (list: readonly EditNotice[]): EditNotice[] => {
  const out = new Map<string, EditNotice>()
  for (const n of list) {
    const key = `${n.code}|${n.target ?? ''}`
    const had = out.get(key)
    out.set(key, had ? { ...had, count: (had.count ?? 1) + 1 } : { ...n, count: 1 })
  }
  return [...out.values()]
}

const within = (ring: readonly Vec2[], p: Vec2): boolean => {
  let hit = false
  for (let i = 0, j = ring.length - 1; i < ring.length; j = i++) {
    const [a, b] = [ring[i], ring[j]]
    if (a.z > p.z !== b.z > p.z && p.x < ((b.x - a.x) * (p.z - a.z)) / (b.z - a.z) + a.x) hit = !hit
  }
  return hit
}

/** The wall of a storey nearest to a point of the plan, no further than 0.8 m from its body. */
function nearestWall(model: CanonicalBuildingModel, levelId: string, p: Vec2, kind?: Wall['kind']): Wall | undefined {
  let best: { w: Wall; d: number } | undefined
  for (const w of model.walls) {
    if (w.levelId !== levelId || (kind && w.kind !== kind)) continue
    const l = lineOfWall(w)
    const t = alongOf(l, p)
    const L = Math.hypot(w.end.x - w.start.x, w.end.z - w.start.z)
    const s = outOf(l, p)
    const d = Math.hypot(Math.max(0, -t, t - L), Math.max(0, s, -w.thickness - s))
    if (d < 0.8 && (!best || d < best.d - 1e-9)) best = { w, d }
  }
  return best?.w
}

/** What of [ring] no wall of [over] stands on, in rectangles, for outlines square to each other; else nothing. */
function partsOutside(ring: readonly Vec2[], over: readonly Vec2[]): Vec2[][] {
  const near = (list: number[]): number[] => [...new Set(list.map((v) => tidy(v)))].sort((a, b) => a - b)
  const xs = near([...ring, ...over].map((p) => p.x))
  const zs = near([...ring, ...over].map((p) => p.z))
  const free = xs.slice(0, -1).map((x, i) => zs.slice(0, -1).map((z, j) => {
    const c = { x: (x + xs[i + 1]) / 2, z: (z + zs[j + 1]) / 2 }
    return within(ring, c) && !within(over, c)
  }))
  const out: Vec2[][] = []
  for (;;) {
    let best: { i0: number; i1: number; j0: number; j1: number; area: number } | undefined
    for (let i0 = 0; i0 < free.length; i0++) for (let j0 = 0; j0 < zs.length - 1; j0++) for (let i1 = i0; i1 < free.length; i1++) for (let j1 = j0; j1 < zs.length - 1; j1++) {
      let all = true
      for (let i = i0; all && i <= i1; i++) for (let j = j0; all && j <= j1; j++) all = free[i][j]
      const area = (xs[i1 + 1] - xs[i0]) * (zs[j1 + 1] - zs[j0])
      if (all && (!best || area > best.area + 1e-9)) best = { i0, i1, j0, j1, area }
    }
    if (!best || best.area < 0.05) return out
    for (let i = best.i0; i <= best.i1; i++) for (let j = best.j0; j <= best.j1; j++) free[i][j] = false
    const [x0, x1, z0, z1] = [xs[best.i0], xs[best.i1 + 1], zs[best.j0], zs[best.j1 + 1]]
    if (Math.min(x1 - x0, z1 - z0) > 0.3) out.push([{ x: x0, z: z0 }, { x: x1, z: z0 }, { x: x1, z: z1 }, { x: x0, z: z1 }])
  }
}
