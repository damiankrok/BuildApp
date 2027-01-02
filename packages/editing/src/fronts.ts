/**
 * What the front of a house is: a plain wall, the thick frame that edges a gable, only its rakes, a portal round the
 * ground floor, or a roof over it on posts. One choice on any outside wall, made of things the house already knows — a
 * gable frame, a canopy, standing walls, posts — so each of them is taken hold of and changed afterwards like any other.
 * What stands there now is read off the house, never off a name.
 */
import type { Platform, Vec2, Wall, WallPanel } from '@buildapp/model'
import { groundAt } from './carried.js'
import type { EditResult, KindEditor, Values } from './editor.js'
import { objectOf } from './faces.js'
import { bandOf, partsOf, withLegs } from './frame-legs.js'
import { reachesOf } from './frame-parts.js'
import { groundLevel } from './ground.js'
import { freshId } from './ids.js'
import { covers } from './roof-carry.js'
import { rakesOver } from './roof-frames.js'
import { wallNormal } from './roof-net.js'
import { add2, dot2, drop, elevationOf, materialFor, put, r6, refuse, settle, sub2, unit2, type Model } from './roof-kit.js'
import { between, isScreen } from './screens.js'
import { CANOPY_EDITOR, COLUMN_ADDITION, platedFront } from './structure.js'

export type Front = 'PLAIN' | 'FRAME' | 'DEEP_FRAME' | 'RAKES' | 'PORTAL' | 'PILLARS'

const DEPTH = { FRAME: 0.6, DEEP_FRAME: 1.5, RAKES: 0.6, PORTAL: 1.2, PILLARS: 1.8 } as const
const LEG_M = 0.5
const BAND_M = 0.4
/** From here on a frame is a recess one stands in. */
const DEEP_M = 1.2
const CHEEK_M = 0.35
const PLATE_M = 0.3
const IN_PLANE_M = 0.06

/** The side of the house [w] is in: its walls one over the other and side by side, from `t0` to `t1` along `u`. */
type Face = { walls: Wall[]; n: Vec2; u: Vec2; /** out along `n` */ line: number; t0: number; t1: number }

function sideOf(m: Model, w: Wall): Face {
  const n = wallNormal(w)
  const u = unit2(sub2(w.end, w.start))
  const line = dot2(w.start, n)
  const dormers = new Set(m.assemblies.flatMap((a) => (a.kind === 'DORMER' ? a.wallIds : [])))
  const near = m.walls.filter((x) => x.kind === 'EXTERIOR' && !dormers.has(x.id) && dot2(wallNormal(x), n) > 0.999 && Math.abs(dot2(x.start, n) - line) < IN_PLANE_M)
  const span = (x: Wall): [number, number] => [dot2(x.start, u), dot2(x.end, u)].sort((a, b) => a - b) as [number, number]
  let [t0, t1] = span(w)
  const walls = new Set([w])
  for (let grown = true; grown; ) {
    grown = false
    for (const x of near) {
      const [a, b] = span(x)
      if (walls.has(x) || a > t1 + 0.1 || b < t0 - 0.1) continue
      walls.add(x)
      grown = true
      ;[t0, t1] = [Math.min(t0, a), Math.max(t1, b)]
    }
  }
  return { walls: [...walls], n, u, line, t0, t1 }
}

type Gable = { roofId: string; key: string; overhang: number }

/** The roof whose gable end this side is, with the number its edge over it goes by. */
function gableOver(roof: KindEditor, m: Model, f: Face): Gable | null {
  const [x, z] = [f.n.x, f.n.z]
  const key = x > 0.999 ? 'overhangMaxX' : x < -0.999 ? 'overhangMinX' : z > 0.999 ? 'overhangMaxZ' : z < -0.999 ? 'overhangMinZ' : null
  if (!key) return null
  const list = covers(m)
  const mid = add2(at(f, (f.t0 + f.t1) / 2, -0.05), f.n, 0)
  const over = list.find((c) => c.covers(mid))
  const rakes = rakesOver(list, at(f, f.t0, 0), f.u, { x: -x, z: -z }, (f.t1 - f.t0) / 2)
  if (!over || !rakes || rakes.at(rakes.peak) < Math.max(rakes.at(rakes.from), rakes.at(rakes.to)) + 0.3) return null
  const roofId = m.assemblies.find((a) => a.kind === 'ROOF' && a.planeIds.includes(over.id))?.id ?? over.id
  const own = roof.takes(m, roofId) ? roof.told?.(m, roofId)?.numbers.find((q) => q.key === key) : undefined
  return own ? { roofId, key, overhang: own.value } : null
}

const at = (f: Face, t: number, out: number): Vec2 => ({ x: f.u.x * t + f.n.x * (f.line + out), z: f.u.z * t + f.n.z * (f.line + out) })

const framesOn = (m: Model, f: Face): WallPanel[] => m.wallPanels.filter((p) => {
  if (p.role !== 'GABLE_FRAME') return false
  const u = unit2(sub2(p.end, p.start))
  const mid = dot2(add2(p.start, sub2(p.end, p.start), 0.5), f.u)
  return dot2({ x: u.z, z: -u.x }, f.n) > 0.999 && Math.abs(dot2(p.start, f.n) - p.thickness - f.line) < 0.1 && mid > f.t0 && mid < f.t1
})

/** The plates that lie against most of this side, each with what stands under it at its ends. */
function platesOn(m: Model, f: Face): Array<{ id: string; plate: Platform; cheeks: string[]; posts: string[] }> {
  return m.assemblies.flatMap((a) => {
    if (a.kind !== 'CANOPY') return []
    const plate = m.platforms.find((p) => p.id === a.slabId)
    if (!plate) return []
    const ts = plate.polygon.map((p) => dot2(p, f.u))
    const outs = plate.polygon.map((p) => dot2(p, f.n) - f.line)
    const [lo, hi] = [Math.min(...ts), Math.max(...ts)]
    if (Math.abs(Math.min(...outs)) > 0.1 || lo < f.t0 - 0.2 || hi > f.t1 + 0.2 || hi - lo < (f.t1 - f.t0) * 0.7) return []
    const under = (p: Vec2): boolean => { const [t, o] = [dot2(p, f.u), dot2(p, f.n) - f.line]; return t > lo - 0.05 && t < hi + 0.05 && o > -0.05 && o < Math.max(...outs) + 0.05 }
    const cheeks = m.wallPanels.filter((p) => isScreen(m, p) && under(p.start) && under(p.end)).map((p) => p.id)
    const posts = m.linearSolids.filter((s) => (s.role === 'COLUMN' || s.role === 'POST') && under({ x: s.start.x, z: s.start.z })).map((s) => s.id)
    return [{ id: a.id, plate, cheeks, posts }]
  })
}

function standing(m: Model, f: Face): Front {
  const frame = framesOn(m, f)[0]
  if (frame) {
    const { legs } = partsOf(frame)
    return !legs.start && !legs.end ? 'RAKES' : frame.thickness >= DEEP_M ? 'DEEP_FRAME' : 'FRAME'
  }
  const plates = platesOn(m, f)
  return plates.some((p) => p.cheeks.length > 1) ? 'PORTAL' : plates.some((p) => p.posts.length > 1) ? 'PILLARS' : 'PLAIN'
}

/** The side without what made a front of it. */
function cleared(m: Model, f: Face): EditResult {
  let out = m
  for (const p of framesOn(m, f)) {
    out = drop(out, 'wallPanels', [p.id, ...reachesOf(out, p.id)])
    out = { ...out, roofs: out.roofs.map((r) => {
      const v = r.edgeMembers?.verge
      // the board a frame stood for goes with it: what is left is the edge of the covering
      return v?.ends?.some((e) => e.frameId === p.id) ? { ...r, edgeMembers: { ...r.edgeMembers, verge: { ...v, ends: v.ends.map(({ frameId, ...e }) => (frameId === p.id ? e : { ...e, ...(frameId ? { frameId } : {}) })) } } } : r
    }) }
  }
  for (const p of platesOn(m, f)) {
    if (p.cheeks.length < 2 && p.posts.length < 2) continue
    const done = CANOPY_EDITOR.remove?.(out, p.id) ?? refuse('NOT_EDITABLE', p.id)
    if (!done.ok) return done
    const posts = new Set(p.posts)
    out = drop(drop(done.model, 'wallPanels', p.cheeks), 'linearSolids', done.model.linearSolids.filter((s) => posts.has(s.id)).map((s) => s.id))
  }
  return { ok: true, model: out }
}

/** The roof brought out (or in) over the gable by [depth]; with [flush] its eaves draw in to the walls first. */
function roofOut(roof: KindEditor, m: Model, g: Gable, depth: number, flush: boolean): EditResult {
  const told = roof.told?.(m, g.roofId)?.numbers ?? []
  const values: Values = Math.abs((told.find((q) => q.key === g.key)?.value ?? 0) - depth) > 1e-4 ? { [g.key]: depth } : {}
  const across = (k: string): boolean => /^overhangM(in|ax)[XZ]$/.test(k) && k.at(-1) !== g.key.at(-1)
  const eaves = flush ? Object.fromEntries(told.filter((q) => across(q.key) && q.value > 0.3).map((q) => [q.key, 0])) : {}
  if (Object.keys(eaves).length > 0) {
    const both = roof.set(m, g.roofId, { ...values, ...eaves })
    if (both.ok) return both
  }
  return Object.keys(values).length === 0 ? { ok: true, model: m } : roof.set(m, g.roofId, values)
}

function framed(roof: KindEditor, m: Model, w: Wall, f: Face, g: Gable, kind: 'FRAME' | 'DEEP_FRAME' | 'RAKES'): EditResult {
  const depth = DEPTH[kind]
  const done = roofOut(roof, m, g, depth, kind !== 'RAKES')
  if (!done.ok) return done
  let out = done.model
  const back = { x: -f.n.x, z: -f.n.z }
  const list = covers(out)
  const origin = at(f, f.t0, depth)
  const rakes = rakesOver(list, origin, f.u, back, (f.t1 - f.t0) / 2)
  const level = groundLevel(out)
  if (!rakes || !level) return refuse('UNSUPPORTED_SHAPE', w.id)
  // under the covering by a hair all the way, however thick either slope of it is
  const deep = Math.max(...[rakes.from + 0.05, rakes.peak - 0.05, rakes.peak + 0.05, rakes.to - 0.05].map((c) => {
    const p = add2(add2(origin, f.u, c), back, 0.01)
    const over = list.find((x) => x.covers(p))
    return over ? over.topAt(p) - over.underAt(p) : 0
  }))
  const y = elevationOf(out, level.id)
  const top = [rakes.from, rakes.peak, rakes.to].map((c) => ({ u: r6(c - rakes.from), y: r6(rakes.at(c) - deep - 0.002 - y) }))
  const slope = (rakes.at(rakes.peak) - rakes.at(rakes.from)) / (rakes.peak - rakes.from)
  const look = materialFor(out, undefined, { colour: '#ece9e2', finish: 'RENDER' })
  out = look.model
  const lined = kind === 'DEEP_FRAME' ? materialFor(out, undefined, { colour: '#ad8d70', finish: 'TIMBER_VERTICAL' }) : null
  if (lined) out = lined.model
  const bare: WallPanel = {
    id: freshId(out, 'wallPanel', 'frame'), name: 'Gable frame', levelId: level.id, role: 'GABLE_FRAME', hostId: g.roofId, materialId: look.id, thickness: depth,
    start: add2(origin, f.u, rakes.from), end: add2(origin, f.u, rakes.to),
    top, bottom: top.map((q) => ({ ...q, y: r6(q.y - BAND_M * Math.hypot(1, slope)) })),
    ...(lined ? { liningMaterialId: lined.id } : {}),
    evidence: { status: 'USER_CONFIRMED' },
  } as WallPanel
  const parts = partsOf(bare)
  const leg = (c: number) => ({ width: LEG_M, out: 0, base: r6(groundAt(out, at(f, f.t0 + c, depth / 2), y + 0.6) - y) })
  const panel = kind === 'RAKES' ? bare : withLegs(bare, parts, { start: leg(rakes.from + LEG_M / 2), end: leg(rakes.to - LEG_M / 2) })
  return panel && bandOf(panel).thickness > 0.1 ? settle(put(out, 'wallPanels', panel)) : refuse('TOO_SMALL', w.id)
}

/** A plate over the ground floor from end to end, on cheeks or on posts. */
function plated(m: Model, w: Wall, f: Face, kind: 'PORTAL' | 'PILLARS', cheek: number): EditResult {
  const level = groundLevel(m)
  if (!level) return refuse('INVALID_MODEL')
  const low = f.walls.filter((x) => x.levelId === level.id).sort((a, b) => dist(b) - dist(a))[0]
  if (!low) return refuse('OUTSIDE_HOST', w.id)
  const portal = kind === 'PORTAL'
  const tone = portal ? materialFor(m, undefined, { colour: '#ece9e2', finish: 'RENDER' }) : materialFor(m, undefined, { colour: '#4a4d50', finish: 'METAL' })
  const depth = DEPTH[kind]
  const thickness = portal ? PLATE_M : 0.2
  const from = (c: number): number => c - dot2(low.start, f.u)
  const plate = platedFront(tone.model, low, from(f.t0), from(f.t1), depth, thickness, tone.id)
  if (!plate.ok) return plate
  let out = plate.model
  const slab = out.platforms.find((p) => p.id === (out.assemblies.find((a) => a.id === plate.select) as { slabId?: string } | undefined)?.slabId)
  if (!slab) return refuse('NO_ROOM', w.id)
  const y = elevationOf(out, level.id)
  const under = slab.topOffset - thickness
  if (portal) {
    for (const t of [f.t0 + cheek / 2, f.t1 - cheek / 2]) {
      const foot = groundAt(out, at(f, t, depth / 2), y + 0.5) - y
      const bare = { id: freshId(out, 'wallPanel', 'screen'), levelId: level.id, role: 'SCREEN', materialId: tone.id, evidence: { status: 'USER_CONFIRMED' } } as unknown as WallPanel
      out = put(out, 'wallPanels', between(bare, at(f, t, 0.002), at(f, t, depth), foot, under - 0.002 - foot, cheek))
    }
    return settle(out)
  }
  const count = Math.max(2, Math.round((f.t1 - f.t0) / 4.5) + 1)
  for (let i = 0; i < count; i++) {
    const p = at(f, f.t0 + 0.2 + ((f.t1 - f.t0 - 0.4) * i) / (count - 1), depth - 0.2)
    const done = COLUMN_ADDITION.add(out, { type: 'ADD', what: 'COLUMN', host: slab.id, at: { x: p.x, y: y + 1, z: p.z } })
    if (!done.ok) return done
    out = done.model
  }
  return settle(out)
}
const dist = (w: Wall): number => Math.hypot(w.end.x - w.start.x, w.end.z - w.start.z)

export function setFront(roof: KindEditor, m: Model, wallId: string, front: Front): EditResult {
  const w = m.walls.find((x) => x.id === wallId)
  if (!w) return refuse('NOT_EDITABLE', wallId)
  const f = sideOf(m, w)
  const bare = cleared(m, f)
  if (!bare.ok) return bare
  const now = gableOver(roof, bare.model, f)
  if (front === 'FRAME' || front === 'DEEP_FRAME' || front === 'RAKES') return now ? framed(roof, bare.model, w, f, now, front) : refuse('UNSUPPORTED_SHAPE', wallId)
  // without its frame the roof's edge comes back to the wall it stood out for
  const had = framesOn(m, f).length > 0
  let drawn: EditResult = bare
  if (had && now) for (const depth of [0, 0.1, 0.2, 0.3, now.overhang]) {
    drawn = roofOut(roof, bare.model, now, depth, false)
    if (drawn.ok) break
  }
  if (!drawn.ok) return drawn
  if (front === 'PLAIN') return settle(drawn.model)
  let done: EditResult = refuse('NO_ROOM', wallId)
  // beside a window at the very corner there is room for a thinner cheek only
  for (const cheek of front === 'PORTAL' ? [CHEEK_M, 0.25, 0.15] : [0]) {
    done = plated(drawn.model, w, f, front, cheek)
    if (done.ok) break
  }
  return done
}

/** What a front can be on this wall, and what it is; null where a wall has no open air before it. */
export function frontOf(roof: KindEditor, m: Model, wallId: string): { value: Front; options: Front[] } | null {
  const w = m.walls.find((x) => x.id === wallId)
  if (!w || w.kind !== 'EXTERIOR') return null
  const f = sideOf(m, w)
  if (f.t1 - f.t0 < 2.5) return null
  const value = standing(m, f)
  const gable = value === 'FRAME' || value === 'DEEP_FRAME' || value === 'RAKES' || gableOver(roof, m, f) !== null
  return { value, options: ['PLAIN', ...(gable ? (['FRAME', 'DEEP_FRAME', 'RAKES'] as const) : []), 'PORTAL', 'PILLARS'] }
}

/** The editor of walls, [walls], with the front of their side among what can be chosen on them. */
export const withFronts = (walls: KindEditor, roof: KindEditor): KindEditor => ({
  ...walls,
  sheet(m, id, only) {
    const sheet = walls.sheet(m, id, only)
    const front = sheet && only === undefined ? frontOf(roof, m, objectOf(id)) : null
    return sheet && front ? { ...sheet, params: [...sheet.params, { key: 'front', group: 'SHAPE', type: 'CHOICE', value: front.value, options: front.options }] } : sheet
  },
  set(m, id, values) {
    if (typeof values.front !== 'string') return walls.set(m, id, values)
    const { front, ...rest } = values
    const done = setFront(roof, m, objectOf(id), front as Front)
    return done.ok && Object.keys(rest).length > 0 ? walls.set(done.model, id, rest) : done
  },
})

/** A side of the whole house, by the way it looks: `front:minZ` is the front of the model. No object of the model has it. */
export const FRONT = 'front:'
const WAYS: Record<string, Vec2> = { minZ: { x: 0, z: -1 }, maxZ: { x: 0, z: 1 }, minX: { x: -1, z: 0 }, maxX: { x: 1, z: 0 } }
export const isFront = (id: string): boolean => id.startsWith(FRONT) && id.slice(FRONT.length) in WAYS

/** The wall the house shows that way: of its ground floor, in the widest side there; the one farther out of two alike. */
function wallTowards(m: Model, way: Vec2): Wall | null {
  const level = groundLevel(m)
  const walls = m.walls.filter((w) => w.kind === 'EXTERIOR' && w.levelId === level?.id && dot2(wallNormal(w), way) > 0.75)
  let best: { w: Wall; score: number } | null = null
  for (const w of walls) {
    const f = sideOf(m, w)
    const score = f.t1 - f.t0 + f.line * 0.1
    if (!best || score > best.score + 1e-6) best = { w, score }
  }
  return best?.w ?? null
}

/** The roof most of the house is under. */
function mainRoof(m: Model): string | null {
  const local = new Set(m.assemblies.flatMap((a) => (a.kind === 'DORMER' && a.localRoofAssemblyId ? [a.localRoofAssemblyId] : [])))
  const area = (p: readonly Vec2[]): number => Math.abs(p.reduce((s, a, i) => s + a.x * p[(i + 1) % p.length].z - p[(i + 1) % p.length].x * a.z, 0)) / 2
  const of = (ids: readonly string[]): number => m.roofPlanes.filter((p) => ids.includes(p.id)).reduce((s, p) => s + area(p.boundary), 0)
  const held = new Set(m.assemblies.flatMap((a) => (a.kind === 'ROOF' ? a.planeIds : [])))
  const all = [
    ...m.assemblies.flatMap((a) => (a.kind === 'ROOF' && !local.has(a.id) ? [{ id: a.id, area: of(a.planeIds) }] : [])),
    ...m.roofPlanes.filter((p) => !held.has(p.id)).map((p) => ({ id: p.id, area: area(p.boundary) })),
    ...m.roofs.map((r) => ({ id: r.id, area: (r.footprint.maxX - r.footprint.minX) * (r.footprint.maxZ - r.footprint.minZ) })),
  ]
  return all.sort((a, b) => b.area - a.area)[0]?.id ?? null
}

/** What of the roof is said with the front: its form, its edge and what it is covered with. */
const OF_ROOF = ['roofShape', 'eaves', 'finish', 'colour']

/** The front of the house and its roof in one sheet, for who has no wall in hand. */
export const frontsOf = (roofs: readonly KindEditor[], pitched: KindEditor): KindEditor => {
  const parts = (m: Model, id: string) => {
    const roofId = mainRoof(m)
    return { wall: wallTowards(m, WAYS[id.slice(FRONT.length)]), roofId, roof: roofId === null ? undefined : roofs.find((e) => e.takes(m, roofId)) }
  }
  return {
    takes: (_, id) => isFront(id),
    sheet(m, id) {
      const { wall, roofId, roof } = parts(m, id)
      const front = wall && frontOf(pitched, m, wall.id)
      const over = roof && roofId !== null ? (roof.sheet(m, roofId)?.params ?? []).filter((p) => OF_ROOF.includes(p.key)) : []
      const params = [...(front ? [{ key: 'front', group: 'SHAPE' as const, type: 'CHOICE' as const, value: front.value, options: front.options }] : []), ...over]
      return params.length === 0 ? null : { target: id, kind: 'FRONT', name: null, params, handles: [], actions: [], additions: [] }
    },
    set(m, id, values) {
      const { wall, roofId, roof } = parts(m, id)
      const { front, ...rest } = values
      let out: EditResult = { ok: true, model: m }
      if (typeof front === 'string') {
        if (!wall) return refuse('NOT_EDITABLE', id)
        out = setFront(pitched, m, wall.id, front as Front)
      }
      if (!out.ok || Object.keys(rest).length === 0) return out
      return roof && roofId !== null ? roof.set(out.model, roofId, rest) : refuse('NOT_EDITABLE', id)
    },
  }
}
