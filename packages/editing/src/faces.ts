/**
 * A side of the house as whoever looks at it sees it: one surface from the ground to the eave, whatever number of walls
 * the model builds it from (a wall a storey, a short return beside a garage, the legs of a gable frame). It has no
 * object of its own; its id is `face:` before the id of any wall in it. What moves it moves its walls, which stand on one
 * line and go together already; what paints it paints all of them, and the finishes laid on them.
 */
import { polygonSignedArea, type CanonicalBuildingModel, type Vec2, type Wall, type WallPanel } from '@buildapp/model'
import { wallTops } from './check.js'
import type { EditResult, KindEditor } from './editor.js'
import { lookIn, lookParams, materialWith } from './look.js'
import { alongOf, dotOf, lineOfWall, outOf, pointAt, tidy, type Line } from './plan.js'
import type { EditParam, Vec3 } from './protocol.js'
import { dormerWalls, lengthOf, movingWalls, parallel, refusal } from './wall-push.js'
import { outsideOf, wallOf, WALLS } from './walls.js'

export const FACE = 'face:'
/** The object of the model [id] speaks of: a side of the house by one of its walls, a part of a thing by the thing. */
export const objectOf = (id: string): string => (id.startsWith(FACE) ? id.slice(FACE.length) : id.replace(/^leg:(start|end):/, ''))

/** A piece of the same storey beside the rest belongs to it up to this length; a longer one is a side of its own. */
const RETURN_M = 1.5
const IN_PLANE_M = 0.03

export type Face = { line: Line; walls: Wall[]; frames: WallPanel[]; /** The wall the face is measured and pushed by: the longest. */ base: Wall; /** The floor of its lowest storey. */ low: number; /** The one under the roof. */ top: Wall }

const inside = (p: Vec2, poly: readonly Vec2[]): boolean => {
  let c = false
  for (let i = 0, j = poly.length - 1; i < poly.length; j = i++) if (poly[i].z > p.z !== poly[j].z > p.z && p.x < ((poly[j].x - poly[i].x) * (p.z - poly[i].z)) / (poly[j].z - poly[i].z) + poly[i].x) c = !c
  return c
}

/** Null for what is no outside wall, and where the wall is the whole side anyway. */
export function faceOf(model: CanonicalBuildingModel, wallId: string): Face | null {
  const w = wallOf(model, wallId)
  if (!w || w.kind !== 'EXTERIOR' || dormerWalls(model).has(w.id)) return null
  const line = lineOfWall(w)
  const elevation = new Map(model.levels.map((l) => [l.id, l.elevation]))
  // a wall with rooms on both sides is no side of the house
  const seen = (x: Wall): boolean => {
    const l = lineOfWall(x)
    return [0.2, 0.5, 0.8].some((k) => {
      const p = pointAt(l, lengthOf(x) * k, 0.25)
      return !model.slabs.some((s) => s.levelId === x.levelId && inside(p, s.polygon))
    })
  }
  if (!seen(w)) return null
  const spanOf = (x: Wall): [number, number] => [alongOf(line, x.start), alongOf(line, x.end)].sort((a, b) => a - b) as [number, number]
  const near = movingWalls(model, w).filter((x) => x === w || (dotOf(lineOfWall(x).n, line.n) > 0.999 && Math.abs(outOf(line, x.start)) < IN_PLANE_M && seen(x)))
  const walls = [w]
  for (let i = 0; i < walls.length; i++) {
    const [a0, a1] = spanOf(walls[i])
    for (const x of near) {
      if (walls.includes(x)) continue
      const [b0, b1] = spanOf(x)
      const shared = Math.min(a1, b1) - Math.max(a0, b0)
      const beside = x.levelId === walls[i].levelId
      if (beside ? shared > -0.06 && Math.min(lengthOf(x), lengthOf(walls[i])) < RETURN_M : shared > 0.3) walls.push(x)
    }
  }
  const [t0, t1] = extentOf(walls.map(spanOf))
  const frames = model.wallPanels.filter((p) => {
    // the frame stands before one side and shows its edge on the two beside it
    if (p.role !== 'GABLE_FRAME' || parallel(lineOfWall(p), line)) return false
    const c = cornersOf(p).filter((q) => Math.abs(outOf(line, q)) < IN_PLANE_M).map((q) => alongOf(line, q))
    // its edge lies in the plane, beside the walls: the leg of the frame
    return c.length === 2 && Math.max(...c) - Math.min(...c) > 0.1 && Math.max(...c) > t0 - 0.1 && Math.min(...c) < t1 + 0.1
  })
  if (walls.length + frames.length < 2) return null
  const height = (x: Wall): number => elevation.get(x.levelId) ?? 0
  const low = Math.min(...walls.map(height))
  const base = walls.reduce((a, b) => (lengthOf(b) > lengthOf(a) + 0.02 || (lengthOf(b) > lengthOf(a) - 0.02 && height(b) < height(a)) ? b : a))
  const top = walls.reduce((a, b) => (height(b) > height(a) + 1e-6 || (height(b) === height(a) && lengthOf(b) > lengthOf(a) + 1e-6) ? b : a))
  return { line, walls, frames, base, low, top }
}

const extentOf = (spans: ReadonlyArray<readonly [number, number]>): [number, number] => [Math.min(...spans.map((s) => s[0])), Math.max(...spans.map((s) => s[1]))]

function cornersOf(p: WallPanel): Vec2[] {
  const l = lineOfWall(p)
  const L = lengthOf(p)
  return [pointAt(l, 0, 0), pointAt(l, L, 0), pointAt(l, L, -p.thickness), pointAt(l, 0, -p.thickness)]
}

type Strip = { t0: number; t1: number; foot: number; top: (t: number) => number; breaks: number[] }

/** The outline of the face from outside: along its foot, and back along its tops. */
export function outlineOf(model: CanonicalBuildingModel, f: Face): Vec3[] {
  const elevation = new Map(model.levels.map((l) => [l.id, l.elevation]))
  const tops = wallTops(model, new Set(f.walls.map((w) => w.id)))
  const strips: Strip[] = f.walls.map((w) => {
    const l = lineOfWall(w)
    const y = (elevation.get(w.levelId) ?? 0) + w.baseOffset
    const own = tops.get(w.id)
    const flip = dotOf(l.u, f.line.u) < 0
    const [a, b] = [alongOf(f.line, w.start), alongOf(f.line, w.end)]
    const u = (t: number): number => Math.max(0, Math.min(lengthOf(w), flip ? a - t : t - a))
    return { t0: Math.min(a, b), t1: Math.max(a, b), foot: y, top: (t) => y + (own ? own.top(u(t), 0) : w.height), breaks: (own?.breaks ?? []).filter((q) => q > 0 && q < lengthOf(w)).map((q) => (flip ? a - q : a + q)) }
  })
  for (const p of f.frames) {
    const c = cornersOf(p).filter((q) => Math.abs(outOf(f.line, q)) < IN_PLANE_M).map((q) => alongOf(f.line, q))
    const [t0, t1] = [Math.min(...c), Math.max(...c)]
    // the leg reaches as high as the wall it stands beside
    const beside = strips.filter((s) => s.t0 < t1 + 0.1 && s.t1 > t0 - 0.1)
    if (beside.length === 0) continue
    const at = Math.max(...beside.map((s) => s.top(Math.max(s.t0, Math.min(s.t1, (t0 + t1) / 2)))))
    strips.push({ t0, t1, foot: Math.min(...beside.map((s) => s.foot)), top: () => at, breaks: [] })
  }
  const cuts = [...new Set(strips.flatMap((s) => [s.t0, s.t1, ...s.breaks]).map((t) => Math.round(t * 1000) / 1000))].sort((a, b) => a - b)
  const low: Vec2[] = []
  const high: Vec2[] = []
  for (let i = 0; i + 1 < cuts.length; i++) {
    const [a, b] = [cuts[i], cuts[i + 1]]
    const here = strips.filter((s) => s.t0 < (a + b) / 2 && s.t1 > (a + b) / 2)
    if (b - a < 0.005 || here.length === 0) continue
    const foot = Math.min(...here.map((s) => s.foot))
    const over = (t: number): number => Math.max(...here.map((s) => s.top(t)))
    low.push({ x: a, z: foot }, { x: b, z: foot })
    high.push({ x: a, z: over(a + 1e-6) }, { x: b, z: over(b - 1e-6) })
  }
  // each corner once, and only corners
  const all = [...low, ...high.reverse()]
  const loop = all.filter((p, i) => { const b = all[(i + 1) % all.length]; return Math.hypot(p.x - b.x, p.z - b.z) > 0.004 })
  const kept = loop.filter((p, i) => {
    const a = loop[(i + loop.length - 1) % loop.length]
    const b = loop[(i + 1) % loop.length]
    return Math.abs((p.x - a.x) * (b.z - a.z) - (p.z - a.z) * (b.x - a.x)) > 1e-4
  })
  return kept.map((p) => {
    const q = pointAt(f.line, p.x, 0)
    return { x: tidy(q.x), y: tidy(p.z), z: tidy(q.z) }
  })
}

/** The material most of the face is seen in. */
const worn = (model: CanonicalBuildingModel, f: Face): string | undefined => {
  const sizes = new Map<string | undefined, number>()
  for (const w of f.walls) sizes.set(outsideOf(model, w), (sizes.get(outsideOf(model, w)) ?? 0) + lengthOf(w) * w.height)
  return [...sizes].reduce((a, b) => (b[1] > a[1] ? b : a))[0]
}

const MOVES = ['push', 'slide', 'offsetStart', 'offsetEnd', 'length'] as const

export const FACES: KindEditor = {
  takes: (model, id) => id.startsWith(FACE) && faceOf(model, objectOf(id)) !== null,

  sheet(model, id) {
    const f = faceOf(model, objectOf(id))
    const own = f && WALLS.sheet(model, f.base.id)
    if (!f || !own) return null
    const outline = outlineOf(model, f)
    const ys = outline.map((p) => p.y)
    const middle = (Math.min(...ys) + Math.max(...ys)) / 2
    // the storey under the roof gives the height; what stands below keeps its own
    const upper = f.top.id === f.base.id ? null : WALLS.sheet(model, f.top.id)
    const height = (upper ?? own).params.find((p) => p.key === 'height')
    const under = upper ? (model.levels.find((l) => l.id === f.top.levelId)?.elevation ?? 0) - f.low : (model.levels.find((l) => l.id === f.base.levelId)?.elevation ?? 0) - f.low
    const up = (v: number): number => Math.round((v + under) * 1000) / 1000
    const raised = height && typeof height.value === 'number' ? [{ ...height, value: up(height.value), min: up(height.min ?? 0), max: up(height.max ?? 0), ...(height.line && own.params[0].line ? { line: [{ ...height.line[0], y: Math.min(...ys) }, height.line[1]] as [Vec3, Vec3] } : {}) }] : []
    const top = (upper ?? own).handles.find((h) => h.key === 'top')
    return {
      target: id,
      kind: 'FACADE',
      name: null,
      params: [
        ...own.params.filter((p) => p.key === 'length'),
        ...raised,
        ...own.params.filter((p) => p.group === 'PLACE'),
        ...lookParams(model, worn(model, f), 'WALL'),
        { key: 'scope', group: 'LOOK', type: 'CHOICE', value: 'THIS', options: ['THIS', 'HOUSE'] } as EditParam,
      ],
      handles: [
        ...own.handles.filter((h) => h.key !== 'top' && !h.axes.some((a) => a.param === 'thickness')).map((h) => (h.shape === 'CORNER' ? h : { ...h, at: { ...h.at, y: h.key === 'push' ? tidy(middle) : h.at.y } })),
        ...(top ? [{ ...top, axes: top.axes.map((a) => ({ ...a, min: up(a.min), max: up(a.max), ...(a.snaps ? { snaps: a.snaps.map(up) } : {}), ...(a.guides ? { guides: a.guides.map((g) => ({ ...g, value: up(g.value) })) } : {}) })) }] : []),
      ],
      actions: [],
      additions: [],
      parts: [...f.walls.map((w) => w.id), ...f.frames.map((p) => p.id)],
      outline: polygonSignedArea(outline.map((p) => ({ x: alongOf(f.line, p), z: p.y }))) === 0 ? [] : [outline],
    }
  },

  set(model, id, values): EditResult {
    const f = faceOf(model, objectOf(id))
    if (!f) return refusal('UNKNOWN_TARGET', id)
    let m = model
    const notices: NonNullable<Extract<EditResult, { ok: true }>['notices']> = []
    const run = (wallId: string, own: typeof values): EditResult | null => {
      const r = WALLS.set(m, wallId, own)
      if (!r.ok) return r
      m = r.model
      notices.push(...(r.notices ?? []))
      return null
    }
    if ('height' in values) {
      if (typeof values.height !== 'number') return refusal('OUT_OF_RANGE', id)
      const level = (w: Wall): number => model.levels.find((l) => l.id === w.levelId)?.elevation ?? 0
      const bad = run(f.top.id, { height: tidy(values.height - (level(f.top) - f.low)) })
      if (bad) return bad
    }
    const moves = Object.fromEntries(Object.entries(values).filter(([k]) => (MOVES as readonly string[]).includes(k) || k.startsWith('distance')))
    if (Object.keys(moves).length > 0) {
      const bad = run(f.base.id, moves)
      if (bad) return bad
    }
    const look = lookIn(values)
    if (look === 'BAD') return refusal('OUT_OF_RANGE', id)
    const scope = values.scope
    if (scope !== undefined && scope !== 'THIS' && scope !== 'HOUSE') return refusal('OUT_OF_RANGE', id)
    if (look || scope === 'HOUSE') {
      const own = new Set((scope === 'HOUSE' ? m.walls.filter((w) => w.kind === 'EXTERIOR') : f.walls).map((w) => w.id))
      const like = m.materials.find((x) => x.id === worn(m, f))
      const made = materialWith(m, like?.id, look ?? { colour: like?.color, ...(like?.finishClass ? { finish: like.finishClass } : {}) })
      // a frame plastered with the wall it stands beside stays one surface with it; one of its own finish keeps it
      const plaster = new Set(f.walls.flatMap((w) => [w.materialId, outsideOf(m, w)]))
      const frames = new Set((scope === 'HOUSE' ? m.wallPanels.filter((p) => p.role === 'GABLE_FRAME') : f.frames).filter((p) => plaster.has(p.materialId)).map((p) => p.id))
      m = {
        ...made.model,
        walls: made.model.walls.map((w) => (own.has(w.id) ? { ...w, materialId: made.id } : w)),
        surfaceRegions: made.model.surfaceRegions.map((r) => (own.has(r.hostId) && r.face === 'OUTER' && !r.layer ? { ...r, materialId: made.id } : r)),
        wallPanels: made.model.wallPanels.map((p) => (frames.has(p.id) ? { ...p, materialId: made.id } : p)),
      }
    }
    return { ok: true, model: m, notices }
  },
}
