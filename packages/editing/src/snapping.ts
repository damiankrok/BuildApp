/**
 * What a moved thing can come into line with, read off the whole model: lines and faces of walls, openings, edges of
 * roofs and floors, columns, on every storey. One helper for every kind: a handle says which way it goes and which of
 * its points may line up; an addition asks where near a touched point to stand. And the clear distances a tape measures.
 */
import { floorCorners, openingHeadRange, resolveWallTopology, nominalExtent, wallPhysicalFootprint, wallPlanPointOf, type CanonicalBuildingModel, type PlanRect, type Wall } from '@buildapp/model'
import type { EditGuide, Vec3 } from './protocol.js'

export type GuideCode = 'WALL_LINE' | 'WALL_FACE' | 'OPENING_EDGE' | 'ROOF_EDGE' | 'SLAB_EDGE' | 'CENTRE' | 'SYMMETRIC' | 'EQUAL_SPACING' | 'SAME_HEIGHT' | 'SAME_SIZE' | 'RIGHT_ANGLE'

/** Two guides at one place are one: the one that says more. */
const RANK: readonly GuideCode[] = ['WALL_LINE', 'WALL_FACE', 'EQUAL_SPACING', 'SYMMETRIC', 'CENTRE', 'OPENING_EDGE', 'SAME_HEIGHT', 'SAME_SIZE', 'RIGHT_ANGLE', 'ROOF_EDGE', 'SLAB_EDGE']
const SAYS_LESS: ReadonlySet<GuideCode> = new Set(['OPENING_EDGE', 'ROOF_EDGE', 'SLAB_EDGE', 'SAME_SIZE'])
const MOST = 8
const ONE_PLACE_M = 0.004
/** Something further aside than this is not seen to be in line. */
const ASIDE_M = 14
/** A guide of another storey or of the roof gives way to one as near on the same floor. */
const ELSEWHERE_M = 0.12

type Feature = { id: string; code: GuideCode; a: Vec3; b: Vec3; /** Which moves it guides: along the plan, or up and down. */ up: boolean; levelId?: string; inside: boolean; /** Lines up with a middle too, not with edges only: a ridge. */ ridge?: true }

const sub = (a: Vec3, b: Vec3): Vec3 => ({ x: a.x - b.x, y: a.y - b.y, z: a.z - b.z })
const dot = (a: Vec3, b: Vec3): number => a.x * b.x + a.y * b.y + a.z * b.z
const along = (p: Vec3, d: Vec3, k: number): Vec3 => ({ x: p.x + d.x * k, y: p.y + d.y * k, z: p.z + d.z * k })
const round = (v: number): number => Math.round(v * 1000) / 1000 + 0
const tidyPoint = (p: Vec3): Vec3 => ({ x: round(p.x), y: round(p.y), z: round(p.z) })

const known = new WeakMap<CanonicalBuildingModel, Feature[]>()

function features(m: CanonicalBuildingModel): Feature[] {
  const had = known.get(m)
  if (had) return had
  const out: Feature[] = []
  const elevation = new Map(m.levels.map((l) => [l.id, l.elevation]))
  const y0 = (levelId: string): number => elevation.get(levelId) ?? 0
  const at = (p: { x: number; z: number }, y: number): Vec3 => ({ x: p.x, y, z: p.z })
  const walls = new Map(m.walls.map((w) => [w.id, w]))
  for (const w of m.walls) {
    const y = y0(w.levelId) + w.baseOffset
    const inside = w.kind === 'INTERIOR'
    const L = Math.hypot(w.end.x - w.start.x, w.end.z - w.start.z)
    out.push({ id: w.id, code: inside ? 'WALL_FACE' : 'WALL_LINE', a: at(w.start, y), b: at(w.end, y), up: false, levelId: w.levelId, inside })
    out.push({ id: w.id, code: 'WALL_FACE', a: at(wallPlanPointOf(w, 0, w.thickness), y), b: at(wallPlanPointOf(w, L, w.thickness), y), up: false, levelId: w.levelId, inside: true })
    if (!w.topProfile || w.topProfile.kind === 'FLAT') out.push({ id: w.id, code: 'SAME_HEIGHT', a: at(w.start, y + w.height), b: at(w.end, y + w.height), up: true, levelId: w.levelId, inside })
  }
  for (const o of m.openings) {
    const w = walls.get(o.wallId)
    if (!w) continue
    const y = y0(w.levelId) + w.baseOffset
    const inside = w.kind === 'INTERIOR'
    const head = openingHeadRange(o).max
    const [p, q, c] = [o.offset, o.offset + o.width, o.offset + o.width / 2].map((t) => wallPlanPointOf(w, t, 0))
    for (const [s, code] of [[p, 'OPENING_EDGE'], [q, 'OPENING_EDGE'], [c, 'CENTRE']] as const) out.push({ id: o.id, code, a: at(s, y + o.sill), b: at(s, y + head), up: false, levelId: w.levelId, inside })
    for (const h of [o.sill, head]) out.push({ id: o.id, code: 'SAME_HEIGHT', a: at(p, y + h), b: at(q, y + h), up: true, levelId: w.levelId, inside })
  }
  const ring = (id: string, code: GuideCode, points: readonly Vec3[], levelId?: string): void => {
    points.forEach((p, i) => {
      const q = points[(i + 1) % points.length]
      out.push({ id, code, a: p, b: q, up: false, levelId, inside: false })
      if (Math.abs(p.y - q.y) < 1e-4) out.push({ id, code, a: p, b: q, up: true, levelId, inside: false })
    })
  }
  const box = (r: PlanRect, y: number): Vec3[] => [at({ x: r.minX, z: r.minZ }, y), at({ x: r.maxX, z: r.minZ }, y), at({ x: r.maxX, z: r.maxZ }, y), at({ x: r.minX, z: r.maxZ }, y)]
  for (const p of m.roofPlanes) {
    const k = Math.tan((p.pitchDeg * Math.PI) / 180)
    ring(p.id, 'ROOF_EDGE', p.boundary.map((q) => at(q, p.datum.y - k * ((q.x - p.datum.x) * p.downslope.x + (q.z - p.datum.z) * p.downslope.z))))
  }
  for (const r of m.roofs) {
    const o = r.overhang
    const f = r.footprint
    const y = y0(r.levelId) + r.eaveOffset
    ring(r.id, 'ROOF_EDGE', box({ minX: f.minX - o, maxX: f.maxX + o, minZ: f.minZ - o, maxZ: f.maxZ + o }, y))
    if (r.kind === 'GABLE') {
      const x = (f.minX + f.maxX) / 2
      const z = (f.minZ + f.maxZ) / 2
      const span = r.ridgeAxis === 'X' ? f.maxZ - f.minZ : f.maxX - f.minX
      const top = y + (span / 2) * Math.tan((r.pitchDeg * Math.PI) / 180)
      const [a, b] = r.ridgeAxis === 'X' ? [at({ x: f.minX, z }, top), at({ x: f.maxX, z }, top)] : [at({ x, z: f.minZ }, top), at({ x, z: f.maxZ }, top)]
      for (const up of [false, true]) out.push({ id: r.id, code: 'ROOF_EDGE', a, b, up, inside: false, ridge: true })
    }
  }
  for (const s of [...m.slabs, ...m.terraces, ...m.platforms, ...m.balconies]) {
    const top = y0(s.levelId) + s.topOffset
    const corners = floorCorners(s)
    ring(s.id, 'SLAB_EDGE', corners.map((p) => at(p, top)), s.levelId)
    // its underside: a beam's is drawn level with it
    corners.forEach((p, i) => out.push({ id: s.id, code: 'SLAB_EDGE', a: at(p, top - s.thickness), b: at(corners[(i + 1) % corners.length], top - s.thickness), up: true, levelId: s.levelId, inside: false }))
  }
  for (const s of m.linearSolids) {
    if (Math.hypot(s.end.x - s.start.x, s.end.z - s.start.z) < 0.01) {
      out.push({ id: s.id, code: 'CENTRE', a: s.start, b: s.end, up: false, inside: false })
      const top = s.end.y > s.start.y ? s.end : s.start
      out.push({ id: s.id, code: 'SAME_HEIGHT', a: top, b: top, up: true, inside: false })
    } else if (s.role === 'BEAM' && Math.abs(s.start.y - s.end.y) < 1e-6) {
      // the four sides of a beam, its top and its underside: what stands beside it goes on in the same face
      const L = Math.hypot(s.end.x - s.start.x, s.end.z - s.start.z)
      const n = { x: (-(s.end.z - s.start.z) / L) * (s.depth / 2), z: ((s.end.x - s.start.x) / L) * (s.depth / 2) }
      const box = [at({ x: s.start.x - n.x, z: s.start.z - n.z }, s.start.y), at({ x: s.end.x - n.x, z: s.end.z - n.z }, s.start.y), at({ x: s.end.x + n.x, z: s.end.z + n.z }, s.start.y), at({ x: s.start.x + n.x, z: s.start.z + n.z }, s.start.y)]
      box.forEach((p, i) => out.push({ id: s.id, code: 'WALL_FACE', a: p, b: box[(i + 1) % 4], up: false, inside: false }))
      for (const k of [s.width / 2, -s.width / 2]) out.push({ id: s.id, code: 'SAME_HEIGHT', a: { ...s.start, y: s.start.y + k }, b: { ...s.end, y: s.end.y + k }, up: true, inside: false })
    }
  }
  known.set(m, out)
  return out
}

export type GuideAsk = {
  /** The way the thing goes, unit; along the plan or straight up. */
  axis: Vec3
  /** What the param stands at, and what a metre along the axis adds to it. */
  value: number
  perMetre?: number
  min: number
  max: number
  /** The points of the moved thing that may come into line with an edge, a face or a line: its own edges and faces. */
  edges: readonly Vec3[]
  /** Its middle: it lines up with other middles and with a ridge. */
  middle?: Vec3
  /** The thing's own plane, by a point and the way out of it: what stands further off it than [within] is not on its side of the house. */
  plane?: { at: Vec3; n: Vec3; within: number }
  /** Objects that move along, or are the thing itself. */
  skip?: ReadonlySet<string>
  /** The storey the thing stands on. */
  levelId?: string
  /** False for what is seen only from outside: partitions and inner faces do not guide it. */
  inside?: boolean
  /** Guides only the kind itself can tell: equal spacing, symmetry, a size like another's. */
  extra?: readonly EditGuide[]
}

/** The line to draw from the feature to the moved point standing in line with it. */
function lineTo(f: Feature, p: Vec3, up: boolean): [Vec3, Vec3] {
  const d = sub(f.b, f.a)
  const l2 = dot(d, d)
  const k = l2 < 1e-9 ? 0 : Math.min(1, Math.max(0, dot(sub(p, f.a), d) / l2))
  const q = along(f.a, d, k)
  const aside = Math.hypot(p.x - q.x, p.z - q.z)
  if (!up && aside < 0.05 && Math.abs(p.y - q.y) < 0.05) return [tidyPoint(f.a), tidyPoint(f.b)]
  // level where the two stand apart, upright where one stands over the other
  const from = up || aside < 0.05 ? q : { ...q, y: p.y }
  const v = sub(p, from)
  const L = Math.hypot(v.x, v.y, v.z)
  if (L < 0.05) return [tidyPoint(f.a), tidyPoint(f.b)]
  return [tidyPoint(from), tidyPoint(along(p, v, 0.3 / L))]
}

/** What the values of a handle's axis line up with, nearest first, each place once, at most eight. */
export function guidesFor(model: CanonicalBuildingModel, ask: GuideAsk): EditGuide[] {
  const { axis, value, min, max } = ask
  const per = ask.perMetre ?? 1
  const up = Math.abs(axis.y) > 0.5
  const found: Array<EditGuide & { away: number }> = []
  const fits = (v: number): boolean => v > min - 1e-6 && v < max + 1e-6
  // the millimetre a place is rounded to never lies past the end of the way
  const within = (v: number): number => Math.min(max, Math.max(min, round(v)))
  for (const g of ask.extra ?? []) if (fits(g.value)) found.push({ ...g, value: within(g.value), away: Math.abs(g.value - value) / Math.abs(per) })
  for (const f of features(model)) {
    if (f.up !== up || ask.skip?.has(f.id) || (ask.inside === false && f.inside)) continue
    const c = dot(axis, f.a)
    if (Math.abs(dot(axis, f.b) - c) > 1e-3) continue
    const plane = ask.plane
    if (plane && Math.min(Math.abs(dot(sub(f.a, plane.at), plane.n)), Math.abs(dot(sub(f.b, plane.at), plane.n))) > plane.within) continue
    for (const e of f.code === 'CENTRE' ? (ask.middle ? [ask.middle] : []) : f.ridge && ask.middle ? [...ask.edges, ask.middle] : ask.edges) {
      const t = c - dot(axis, e)
      const v = value + t * per
      if (!fits(v)) continue
      const p = along(e, axis, t)
      const near = nearest(f, p)
      if (near > ASIDE_M) continue
      found.push({ value: within(v), code: f.code, target: f.id, line: lineTo(f, p, up), away: Math.abs(t) + (f.levelId === undefined || (ask.levelId !== undefined && f.levelId !== ask.levelId) ? ELSEWHERE_M : 0) + near * 1e-3 })
    }
  }
  found.sort((a, b) => a.away - b.away || RANK.indexOf(a.code as GuideCode) - RANK.indexOf(b.code as GuideCode))
  const out: EditGuide[] = []
  for (const { away: _, ...g } of found) {
    const same = out.findIndex((o) => Math.abs(o.value - g.value) <= ONE_PLACE_M * Math.abs(per))
    if (same < 0) out.push(g)
    else if (out[same].value === g.value && RANK.indexOf(g.code as GuideCode) < RANK.indexOf(out[same].code as GuideCode)) out[same] = g
  }
  if (out.length <= MOST) return out
  // more than fit: a far wall says more than a near edge of a floor
  const away = (g: EditGuide): number => (Math.abs(g.value - value) / Math.abs(per)) * (SAYS_LESS.has(g.code as GuideCode) ? 2 : 1)
  const kept = new Set([...out].sort((a, b) => away(a) - away(b)).slice(0, MOST))
  return out.filter((g) => kept.has(g))
}

function nearest(f: Feature, p: Vec3): number {
  const d = sub(f.b, f.a)
  const l2 = dot(d, d)
  const q = along(f.a, d, l2 < 1e-9 ? 0 : Math.min(1, Math.max(0, dot(sub(p, f.a), d) / l2)))
  return Math.hypot(p.x - q.x, p.y - q.y, p.z - q.z)
}

/** `snaps` and `guides` of an axis; nothing where there is nothing. */
export const guided = (g: readonly EditGuide[]): { snaps?: number[]; guides?: EditGuide[] } => (g.length > 0 ? { snaps: g.map((x) => x.value), guides: [...g] } : {})

/** How near a guide an added thing goes to it by itself. */
export const DRAWN_TO_M = 0.2
const PLAN_STEP_M = 0.05

/**
 * Where a thing pointed at with a finger stands along [axis], as metres from the touched place: on the nearest guide
 * within reach, else [grid], the touched coordinate on 5 cm.
 */
export function drawnTo(model: CanonicalBuildingModel, ask: Omit<GuideAsk, 'value' | 'perMetre' | 'min' | 'max'>, grid: number): { by: number; guide?: EditGuide } {
  const guide = guidesFor(model, { ...ask, value: 0, min: -DRAWN_TO_M, max: DRAWN_TO_M })[0]
  return guide ? { by: guide.value, guide } : { by: Math.round(grid / PLAN_STEP_M) * PLAN_STEP_M - grid }
}

// --- clear distances --------------------------------------------------------------------------------------------------

export type Side = 'MinX' | 'MaxX' | 'MinZ' | 'MaxZ'
export type Clear = { side: Side; value: number; wall: string; line: [Vec3, Vec3] }

/** The plan box of what a wall's material stands on. */
const boxes = new WeakMap<CanonicalBuildingModel, Map<string, PlanRect>>()
export function wallBoxes(m: CanonicalBuildingModel): Map<string, PlanRect> {
  let own = boxes.get(m)
  if (!own) {
    const extents = resolveWallTopology(m).extents
    own = new Map(
      m.walls.flatMap((w: Wall) => {
        if (Math.abs(w.start.x - w.end.x) > 1e-6 && Math.abs(w.start.z - w.end.z) > 1e-6) return []
        const f = wallPhysicalFootprint(w, extents.get(w.id) ?? nominalExtent(w))
        return [[w.id, { minX: Math.min(...f.map((p) => p.x)), maxX: Math.max(...f.map((p) => p.x)), minZ: Math.min(...f.map((p) => p.z)), maxZ: Math.max(...f.map((p) => p.z)) }] as const]
      }),
    )
    boxes.set(m, own)
  }
  return own
}

/** From each face of [box] straight on to the next wall of the storey: what a tape between them says. [facing]: only to walls across the way, for a wall whose ends others touch. */
export function clearAround(model: CanonicalBuildingModel, levelId: string, box: PlanRect, skip: ReadonlySet<string> = new Set(), facing = false): Clear[] {
  const level = model.levels.find((l) => l.id === levelId)
  const y = (level?.elevation ?? 0) + 1.1
  const all = wallBoxes(model)
  const out: Clear[] = []
  for (const side of ['MinX', 'MaxX', 'MinZ', 'MaxZ'] as const) {
    const onX = side.endsWith('X')
    const least = side.startsWith('Min')
    const [t0, t1] = onX ? [box.minZ, box.maxZ] : [box.minX, box.maxX]
    const face = onX ? (least ? box.minX : box.maxX) : least ? box.minZ : box.maxZ
    let best: Clear | null = null
    for (const w of model.walls) {
      const b = all.get(w.id)
      if (!b || w.levelId !== levelId || skip.has(w.id)) continue
      const [u0, u1] = onX ? [b.minZ, b.maxZ] : [b.minX, b.maxX]
      const lo = Math.max(t0, u0)
      const hi = Math.min(t1, u1)
      if (facing && Math.abs(onX ? w.end.x - w.start.x : w.end.z - w.start.z) > 1e-6) continue
      if (hi - lo < Math.min(0.2, (t1 - t0) * 0.5)) continue
      const there = onX ? (least ? b.maxX : b.minX) : least ? b.maxZ : b.minZ
      const gap = least ? face - there : there - face
      if (gap < -0.02 || (best && gap >= best.value)) continue
      const mid = (lo + hi) / 2
      best = { side, value: Math.max(0, round(gap)), wall: w.id, line: onX ? [tidyPoint({ x: face, y, z: mid }), tidyPoint({ x: there, y, z: mid })] : [tidyPoint({ x: mid, y, z: face }), tidyPoint({ x: mid, y, z: there })] }
    }
    if (best) out.push(best)
  }
  return out
}
