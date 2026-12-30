/**
 * The house as a floor plan, a storey at a time: what stands where, as an architect would draw it. The app draws these
 * shapes on the screen and on the designer's sheet and works nothing out itself; with an edit given it is the plan that
 * edit would give, rooms and their areas with it, cheap enough to ask for while a finger moves.
 */
import { floorEdge, layoutStair, nominalExtent, openingLeaves, resolveWallTopology, stackCorners, wallPhysicalFootprint, type CanonicalBuildingModel, type Door, type Level, type Opening, type Room, type Vec2, type Wall } from '@buildapp/model'
import { dotOf, lineOfWall, outOf, pointAt, tidy } from './plan.js'
import type { EditPlan, PlanLevel, PlanOpening } from './protocol.js'
import { roomArea } from './rooms.js'

/** How far above a floor the plan is cut. */
const CUT_M = 1.0
/** A wall that starts higher than this over the floor stands on something else: a gable over the storey's own wall. */
const HANGS_M = 1.2
/** An opening as low as this is walked through. */
const THRESHOLD_M = 0.15

const neat = (p: Vec2): Vec2 => ({ x: tidy(p.x), z: tidy(p.z) })
const ring = (p: readonly Vec2[]): Vec2[] => p.map(neat)
const rect = (r: { minX: number; maxX: number; minZ: number; maxZ: number }): Vec2[] => ring([{ x: r.minX, z: r.minZ }, { x: r.maxX, z: r.minZ }, { x: r.maxX, z: r.maxZ }, { x: r.minX, z: r.maxZ }])

const holds = (p: Vec2, poly: readonly Vec2[]): boolean => {
  let hit = false
  for (let i = 0, j = poly.length - 1; i < poly.length; j = i++) {
    const [a, b] = [poly[i], poly[j]]
    if (a.z > p.z !== b.z > p.z && p.x < ((b.x - a.x) * (p.z - a.z)) / (b.z - a.z) + a.x) hit = !hit
  }
  return hit
}

function awayFrom(p: Vec2, poly: readonly Vec2[]): number {
  let least = Infinity
  for (let i = 0; i < poly.length; i++) {
    const a = poly[i]
    const b = poly[(i + 1) % poly.length]
    const d = { x: b.x - a.x, z: b.z - a.z }
    const L2 = d.x * d.x + d.z * d.z
    const t = L2 < 1e-12 ? 0 : Math.min(1, Math.max(0, ((p.x - a.x) * d.x + (p.z - a.z) * d.z) / L2))
    least = Math.min(least, Math.hypot(a.x + d.x * t - p.x, a.z + d.z * t - p.z))
  }
  return least
}

/** Where a room's name is written: the place farthest from its walls, and of places as far the one nearest its middle. */
export function middleOf(r: Pick<Room, 'polygon' | 'holes'>): Vec2 {
  const xs = r.polygon.map((p) => p.x)
  const zs = r.polygon.map((p) => p.z)
  const [x0, x1, z0, z1] = [Math.min(...xs), Math.max(...xs), Math.min(...zs), Math.max(...zs)]
  const centre = { x: (x0 + x1) / 2, z: (z0 + z1) / 2 }
  let best = centre
  let score = -Infinity
  const n = 24
  for (let i = 1; i < n; i++) for (let k = 1; k < n; k++) {
    const p = { x: x0 + ((x1 - x0) * i) / n, z: z0 + ((z1 - z0) * k) / n }
    if (!holds(p, r.polygon) || (r.holes ?? []).some((h) => holds(p, h))) continue
    const free = Math.min(awayFrom(p, r.polygon), ...(r.holes ?? []).map((h) => awayFrom(p, h)))
    // a long room is as wide all along it: in its middle, not at one end
    const s = Math.round(free * 20) / 20 - Math.hypot(p.x - centre.x, p.z - centre.z) * 0.01
    if (s > score + 1e-9) {
      best = p
      score = s
    }
  }
  return neat(best)
}

/** The widest single leaf, and the widest pair. */
const LEAF_M = 1.3
const PAIR_M = 2.6
/** A sill higher over the floor than this is over everyone's head. */
const OVERHEAD_M = 2

/** The leaves of a door that turns: hinge, where the free edge stands shut, and where it stands open at a right angle. */
function leavesOf(d: Door, o: Opening, w: Wall): PlanOpening['leaves'] {
  if (d.usage === 'GARAGE') return []
  const line = lineOfWall(w)
  // on the face the door opens to
  const s = d.swing === 'OUT' ? 0 : -w.thickness
  const way = d.swing === 'OUT' ? 1 : -1
  const leaf = (from: number, to: number, hinge: 'LEFT' | 'RIGHT') => {
    const [h, f] = hinge === 'LEFT' ? [from, to] : [to, from]
    return { hinge: neat(pointAt(line, h, s)), shut: neat(pointAt(line, f, s)), open: neat(pointAt(line, h, s + way * (to - from))) }
  }
  // no single leaf is that wide: a pair of them, and wider still nobody has said how it opens
  const swing = (from: number, to: number, hinge: 'LEFT' | 'RIGHT') =>
    to - from > PAIR_M ? [] : to - from > LEAF_M ? [leaf(from, (from + to) / 2, 'LEFT'), leaf((from + to) / 2, to, 'RIGHT')] : [leaf(from, to, hinge)]
  if (!d.assembly) return swing(o.offset, o.offset + o.width, d.hingeSide)
  if (d.assembly.panels.every((p) => p.kind === 'PANEL')) return []
  let at = o.offset
  return d.assembly.panels.flatMap((p) => {
    const from = at
    at += p.fraction * o.width
    return p.kind === 'LEAF' ? swing(from, at, p.hinge) : []
  })
}

function openingsOn(model: CanonicalBuildingModel, walls: ReadonlyMap<string, Wall>): PlanOpening[] {
  return model.openings.flatMap((o) => {
    const own = walls.get(o.wallId)
    // a window up there is not on this floor's plan: a house drawn as one storey has those of its attic in the same wall
    if (!own || o.sill + own.baseOffset > OVERHEAD_M) return []
    const window = model.windows.find((w) => w.openingId === o.id)
    const door = model.doors.find((d) => d.openingId === o.id)
    const garage = door && (door.usage === 'GARAGE' || door.assembly?.panels.every((p) => p.kind === 'PANEL') === true)
    const kind: PlanOpening['kind'] = garage ? 'GARAGE_DOOR' : door ? 'DOOR' : !window ? 'PASSAGE' : o.sill <= THRESHOLD_M ? 'BALCONY_DOOR' : 'WINDOW'
    const quads = openingLeaves(o).flatMap((l) => {
      const w = walls.get(l.wallId)
      if (!w) return []
      const line = lineOfWall(w)
      return [ring([pointAt(line, l.offset, 0), pointAt(line, l.offset + o.width, 0), pointAt(line, l.offset + o.width, -w.thickness), pointAt(line, l.offset, -w.thickness)])]
    })
    return [{ id: window?.id ?? door?.id ?? o.id, wallId: own.id, kind, quads, width: tidy(o.width), height: tidy(o.height), sill: tidy(o.sill + own.baseOffset), leaves: door ? leavesOf(door, o, own) : [] }]
  })
}

/** A stair as it lies on the floor it starts from: its treads, landings, and the way up it. */
function stairsOn(model: CanonicalBuildingModel, level: Level): PlanLevel['stairs'] {
  return model.stairs.flatMap((s) => {
    const from = model.levels.find((l) => l.id === s.levelId)
    const to = model.levels.find((l) => l.id === s.toLevelId)
    if (!from || !to || (level.id !== from.id && level.id !== to.id)) return []
    const arrives = level.id === to.id
    if (s.kind === 'PLACEHOLDER') return [{ id: s.id, arrives, outline: rect(s.footprint), treads: [], way: [] }]
    const layout = layoutStair(s, from, to)
    const treads = [...layout.steps.flatMap((t) => (t.tread ? [ring(t.tread)] : [])), ...layout.landings.map((l) => ring(l.polygon))]
    const way = layout.steps.map((t) => neat({ x: (t.line.from.x + t.line.to.x) / 2, z: (t.line.from.z + t.line.to.z) / 2 }))
    return [{ id: s.id, arrives, outline: rect(layout.extent ?? s.footprint), treads, way }]
  })
}

export function planOf(model: CanonicalBuildingModel): EditPlan {
  const extents = resolveWallTopology(model).extents
  const levels = [...model.levels].sort((a, b) => a.elevation - b.elevation)
  return {
    levels: levels.map((level): PlanLevel => {
      const own = model.walls.filter((w) => w.levelId === level.id && w.baseOffset < HANGS_M)
      const byId = new Map(own.map((w) => [w.id, w]))
      const outside = own.filter((w) => w.kind === 'EXTERIOR')
      const walls = own.map((w) => ({ id: w.id, kind: w.kind, polygon: ring(wallPhysicalFootprint(w, extents.get(w.id) ?? nominalExtent(w))), low: w.baseOffset + w.height < CUT_M, thickness: tidy(w.thickness) }))
      const rooms = model.rooms.filter((r) => r.levelId === level.id).map((r) => ({ id: r.id, name: r.name ?? null, polygon: ring(r.polygon), holes: (r.holes ?? []).map(ring), area: Math.round(roomArea(r) * 1000) / 1000, at: middleOf(r) }))
      const flat = model.slabs.filter((s) => s.levelId === level.id)
      const beside = [
        ...model.terraces.filter((t) => t.levelId === level.id).map((t) => ({ id: t.id, kind: 'TERRACE', polygon: ring(floorEdge(t)) })),
        ...model.platforms.filter((p) => p.levelId === level.id).map((p) => ({ id: p.id, kind: 'PLATFORM', polygon: ring(floorEdge(p)) })),
        ...model.balconies.filter((b) => b.levelId === level.id).map((b) => ({ id: b.id, kind: 'BALCONY', polygon: b.outline || b.cornerRadii ? ring(floorEdge(b)) : rect(b.footprint) })),
      ]
      const cut = level.elevation + CUT_M
      const chimneys = model.chimneys.flatMap((c) => {
        const base = (model.levels.find((l) => l.id === c.levelId)?.elevation ?? 0) + c.baseOffset
        return base <= cut && base + c.height >= cut ? [{ id: c.id, polygon: c.turned ? ring(stackCorners(c)) : rect(c.footprint) }] : []
      })
      // the storey's size is that of its outside walls; an attic nobody closed has at least its floor
      const seen = (outside.length > 0 ? walls.filter((w) => w.kind === 'EXTERIOR').flatMap((w) => w.polygon) : [...walls.flatMap((w) => w.polygon), ...rooms.flatMap((r) => r.polygon), ...flat.flatMap((s) => s.polygon)])
      return {
        id: level.id,
        name: level.name ?? null,
        index: level.index,
        elevation: tidy(level.elevation),
        area: Math.round(rooms.reduce((a, r) => a + r.area, 0) * 1000) / 1000,
        bounds: seen.length === 0 ? null : { minX: Math.min(...seen.map((p) => p.x)), maxX: Math.max(...seen.map((p) => p.x)), minZ: Math.min(...seen.map((p) => p.z)), maxZ: Math.max(...seen.map((p) => p.z)) },
        walls,
        openings: openingsOn(model, byId),
        rooms,
        stairs: stairsOn(model, level),
        chimneys,
        beside,
      }
    }),
  }
}

/** The rooms on either side of a wall, or of an opening in it: by name, the nearer the middle the earlier. */
export function roomsBeside(model: CanonicalBuildingModel, w: Wall, along?: number): Room[] {
  const line = lineOfWall(w)
  const L = Math.hypot(w.end.x - w.start.x, w.end.z - w.start.z)
  const here = model.rooms.filter((r) => r.levelId === w.levelId)
  const out: Room[] = []
  const places = along === undefined ? [0.5, 0.25, 0.75, 0.1, 0.9].map((t) => t * L) : [along]
  for (const t of places) for (const s of [0.15, -w.thickness - 0.15]) {
    const p = pointAt(line, t, s)
    const r = here.find((x) => holds(p, x.polygon) && !(x.holes ?? []).some((h) => holds(p, h)))
    if (r && !out.includes(r)) out.push(r)
  }
  return out
}

/** How far [now] stands from the line [was] stood on, when they are the same line turned nowhere. */
export function shiftOf(was: Wall, now: Wall): number | null {
  const line = lineOfWall(was)
  if (Math.abs(dotOf(line.n, lineOfWall(now).n)) < 0.9999) return null
  return Math.max(...[now.start, now.end].map((p) => outOf(line, p)).map((s) => Math.abs(s)))
}
