/**
 * Finishes laid on walls: the ones the house came with, panels of cladding the owner adds, and parts of a whole surface of
 * the house set off in a shape of their own (1435: "opcje po przytrzymaniu ściany na rozdział ściany w wybranym kształcie
 * i miejscu"). Colour, never structure.
 */
import { sidePlane, zoneOutline } from '@buildapp/geometry'
import { type CanonicalBuildingModel, type SurfaceRegion, type Wall } from '@buildapp/model'
import type { Addition, KindEditor, Values } from './editor.js'
import { wallTops } from './check.js'
import { facadeAt, facadeOf, wornBy, type Facade } from './facades.js'
import { freshId } from './ids.js'
import { lookIn, lookParams, materialOf, materialWith } from './look.js'
import { hostWall } from './openings.js'
import { alongOf, lineOfWall, outOf, pointAt, tidy } from './plan.js'
import type { EditHandle, EditParam, Vec3 } from './protocol.js'
import { drawnTo, guided, guidesFor } from './snapping.js'
import { lengthOf, refusal } from './wall-push.js'

const LEAST_M = 0.1
const STEP_M = 0.05
/** What stands further off the wall's plane is not on its side of the house. */
const IN_LINE_M = 1.5
const mm = (v: number): number => Math.round(v * 1000) / 1000

/** `lo`, `hi`, `foot`, `H`: how far along and how high it may lie, in the region's own numbers. */
type Hit = { r: SurfaceRegion; w: Wall; lo: number; hi: number; foot: number; H: number }

function hitOf(model: CanonicalBuildingModel, id: string): Hit | null {
  const r = model.surfaceRegions.find((x) => x.id === id)
  const w = r && model.walls.find((x) => x.id === r.hostId)
  if (!r || !w) return null
  const f = r.spread ? facadeOf(model, w.id, r.face) : null
  if (r.spread) {
    const own = { a0: r.rect.a0, a1: r.rect.a1, b0: r.rect.b0, b1: r.rect.b1 }
    const b = f?.box ?? own
    return { r, w, lo: Math.min(b.a0, own.a0), hi: Math.max(b.a1, own.a1), foot: Math.min(b.b0, own.b0), H: Math.max(b.b1, own.b1) }
  }
  return { r, w, lo: 0, hi: r.face === 'START' || r.face === 'END' ? w.thickness : lengthOf(w), foot: 0, H: w.height }
}

/** The finish on another rectangle; its outline goes along in proportion. */
function on(r: SurfaceRegion, rect: SurfaceRegion['rect']): SurfaceRegion {
  if (!r.outline) return { ...r, rect }
  const a = (v: number): number => tidy(rect.a0 + ((v - r.rect.a0) / (r.rect.a1 - r.rect.a0)) * (rect.a1 - rect.a0))
  const b = (v: number): number => tidy(rect.b0 + ((v - r.rect.b0) / (r.rect.b1 - r.rect.b0)) * (rect.b1 - rect.b0))
  return { ...r, rect, outline: r.outline.map((q) => ({ a: a(q.a), b: b(q.b) })) }
}

const withRegion = (model: CanonicalBuildingModel, r: SurfaceRegion): CanonicalBuildingModel => ({ ...model, surfaceRegions: model.surfaceRegions.map((x) => (x.id === r.id ? r : x)) })

/** How high the finish is seen: up to the wall's top where it stands. */
function seenTop(model: CanonicalBuildingModel, h: Hit): number {
  if (h.r.spread || !h.w.topProfile || h.w.topProfile.kind === 'FLAT') return h.H
  const t = wallTops(model, new Set([h.w.id])).get(h.w.id)
  if (!t) return h.H
  const c = h.r.face === 'INNER' ? h.w.thickness : 0
  return Math.min(h.H, Math.max(...[h.r.rect.a0, h.r.rect.a1, ...t.breaks.filter((x) => x > h.r.rect.a0 && x < h.r.rect.a1)].map((u) => t.top(u, c))))
}

/** The shapes a part of a wall is set off in; a band and a column are where a rectangle starts from. */
const SHAPES = ['RECT', 'ARCH', 'TRIANGLE', 'SLANT', 'OVAL'] as const
type Shape = (typeof SHAPES)[number]
const round = (from: number, to: number, n: number, foot: number): Array<[number, number]> =>
  Array.from({ length: n + 1 }, (_, i) => from + ((to - from) * i) / n).map((t) => [0.5 + 0.5 * Math.cos(t), foot + (1 - foot) * Math.sin(t)])
/** Each on a square of one: right, up. */
const OUTLINES: Record<Exclude<Shape, 'RECT'>, Array<[number, number]>> = {
  ARCH: [[0, 0], [1, 0], ...round(0, Math.PI, 16, 0.6)],
  TRIANGLE: [[0, 0], [1, 0], [0.5, 1]],
  SLANT: [[0, 0], [1, 0], [1, 1], [0, 0.4]],
  OVAL: round(0, 2 * Math.PI, 32, 0.5).slice(0, 32),
}

function shaped(r: SurfaceRegion, shape: Shape): SurfaceRegion {
  const { outline: _, ...plain } = r
  if (shape === 'RECT') return plain
  const { a0, a1, b0, b1 } = r.rect
  return { ...plain, outline: OUTLINES[shape].map(([u, v]) => ({ a: tidy(a0 + u * (a1 - a0)), b: tidy(b0 + v * (b1 - b0)) })) }
}

const shapeOf = (r: SurfaceRegion): Shape => {
  if (!r.outline) return 'RECT'
  return SHAPES.find((s) => s !== 'RECT' && OUTLINES[s].length === r.outline!.length) ?? 'RECT'
}

/** A part of the surface [f] round [at], in the shape and the size asked for. */
function partOf(model: CanonicalBuildingModel, f: Facade, at: Vec3, v: Values): ReturnType<Addition['add']> {
  const { box } = f
  const wish = String(v.zoneShape)
  const [W, H] = [box.a1 - box.a0, box.b1 - box.b0]
  const num = (k: string, or: number): number => (typeof v[k] === 'number' ? (v[k] as number) : or)
  const width = wish === 'BAND' ? W : Math.min(W, num('width', wish === 'COLUMN' ? Math.min(1.2, W / 2) : Math.min(2.4, W * 0.6)))
  const height = wish === 'COLUMN' ? H : Math.min(H, num('height', wish === 'BAND' ? Math.min(1, H / 2) : Math.min(2, H * 0.6)))
  if (width < LEAST_M || height < LEAST_M) return refusal('TOO_SMALL', f.wallId, LEAST_M)
  const p = f.plane.at(at)
  const a0 = Math.max(box.a0, Math.min(box.a1 - width, p.a - width / 2))
  const b0 = Math.max(box.b0, Math.min(box.b1 - height, p.b - height / 2))
  const look = lookIn(v)
  if (look === 'BAD') return refusal('OUT_OF_RANGE', f.wallId)
  // another finish than the wall's, so it is seen at once: timber, or stone on timber
  const worn = materialOf(model, wornBy(f))
  const timber = worn?.finishClass === 'TIMBER_VERTICAL'
  const made = materialWith(model, worn?.id, look ?? (timber ? { colour: '#8d8a84', finish: 'STONE' } : { colour: model.materials.find((x) => x.finishClass === 'TIMBER_VERTICAL' && x.opacity === undefined)?.color ?? '#b07a4a', finish: 'TIMBER_VERTICAL' }))
  const over = model.surfaceRegions.filter((r) => r.spread).reduce((n, r) => Math.max(n, r.layer ?? 1), 0)
  const id = freshId(made.model, 'surfaceRegion')
  const rect = { a0: tidy(a0), a1: tidy(a0 + width), b0: tidy(b0), b1: tidy(b0 + height) }
  const region = shaped({ id, hostId: f.wallId, face: f.side, rect, materialId: made.id, layer: Math.min(9, over + 1), spread: true }, wish === 'BAND' || wish === 'COLUMN' ? 'RECT' : (wish as Shape))
  return { ok: true, model: { ...made.model, surfaceRegions: [...made.model.surfaceRegions, region] }, select: id }
}

const param = (key: string, group: EditParam['group'], value: number, min: number, max: number, step = 0.01, line?: [Vec3, Vec3]): EditParam => ({ key, group, type: 'LENGTH', value: mm(value), min: mm(Math.min(min, value)), max: mm(Math.max(max, value)), step, ...(line ? { line } : {}) })

export const ZONES: KindEditor = {
  takes: (model, id) => hitOf(model, id) !== null,
  sheet(model, id) {
    const h = hitOf(model, id)
    const level = h && model.levels.find((l) => l.id === h.w.levelId)
    if (!h || !level) return null
    const { r, w, lo, hi, foot } = h
    const { a0, a1, b0, b1 } = r.rect
    const top = seenTop(model, h)
    const high = Math.min(b1, top)
    const plane0 = sidePlane(model, w.id, r.face)
    const along = r.spread === true || r.face === 'OUTER' || r.face === 'INNER'
    const line = lineOfWall(w)
    const y = level.elevation + w.baseOffset
    const s = r.face === 'INNER' ? -w.thickness : 0
    const at = (a: number, b: number): Vec3 => {
      const p = r.spread && plane0 ? plane0.point({ a, b }) : { ...pointAt(line, a, s), y: y + b }
      return { x: tidy(p.x), y: tidy(p.y), z: tidy(p.z) }
    }
    const [from, to] = [at(0, 0), at(1, 0)]
    const u: Vec3 = r.spread ? { x: tidy(to.x - from.x), y: 0, z: tidy(to.z - from.z) } : { x: line.u.x, y: 0, z: line.u.z }
    const mid = (a0 + a1) / 2
    const half = (b0 + high) / 2
    const least = Math.min(0, Math.ceil((LEAST_M - (a1 - a0)) * 1000 - 1e-6) / 1000)
    const params: EditParam[] = [
      ...(along
        ? [
            param('width', 'SIZE', a1 - a0, LEAST_M, a1 - a0 + 2 * Math.min(a0 - lo, hi - a1), 0.01, [at(a0, half), at(a1, half)]),
            param('height', 'SIZE', high - b0, LEAST_M, top - b0, 0.01, [at(mid, b0), at(mid, high)]),
            param('sill', 'SIZE', b0 - foot, 0, top - (high - b0) - foot, 0.01, b0 - foot > 0.02 ? [at(mid, foot), at(mid, b0)] : undefined),
            param('offset', 'PLACE', a0 - lo, 0, hi - lo - (a1 - a0), STEP_M, a0 - lo > 0.02 ? [at(lo, half), at(a0, half)] : undefined),
            param('offsetStart', 'PLACE', 0, least, a0 - lo, STEP_M),
            param('offsetEnd', 'PLACE', 0, least, hi - a1, STEP_M),
          ]
        : []),
      ...(r.spread ? [{ key: 'zoneShape', group: 'SHAPE', type: 'CHOICE', value: shapeOf(r), options: [...SHAPES] } as EditParam] : []),
      ...lookParams(model, r.materialId, 'WALL'),
    ]
    const vertical: Vec3 = { x: 0, y: 1, z: 0 }
    const n = r.spread && plane0 ? plane0.way : line.n
    const plane = { at: at(lo, foot), n: { x: n.x, y: 0, z: n.z }, within: IN_LINE_M }
    const axisOf = (key: string, axis: Vec3, value: number, min: number, max: number, edges: Vec3[], middle?: Vec3): EditHandle['axes'][number] => ({
      param: key,
      axis,
      perMetre: 1,
      min,
      max,
      step: STEP_M,
      ...guided(guidesFor(model, { axis, value, min, max, edges, ...(middle ? { middle } : {}), ...(axis.y === 0 ? { plane } : {}), skip: new Set([r.id]), levelId: w.levelId, inside: r.face === 'INNER' || w.kind === 'INTERIOR' })),
    })
    const handles: EditHandle[] = !along
      ? []
      : [
          { key: 'move', shape: 'MOVE', at: at(mid, half), axes: [axisOf('offset', u, a0 - lo, 0, mm(hi - lo - (a1 - a0)), [at(a0, half), at(a1, half)], at(mid, half)), axisOf('sill', vertical, b0 - foot, 0, mm(Math.max(b0, top - (high - b0)) - foot), [at(mid, b0), at(mid, high)])] },
          { key: 'start', shape: 'SIDE', at: at(a0, half), axes: [axisOf('offsetStart', { x: -u.x, y: 0, z: -u.z }, 0, least, mm(a0 - lo), [at(a0, half)])] },
          { key: 'end', shape: 'SIDE', at: at(a1, half), axes: [axisOf('offsetEnd', u, 0, least, mm(hi - a1), [at(a1, half)])] },
          { key: 'top', shape: 'TOP', at: at(mid, high), axes: [axisOf('height', vertical, high - b0, mm(Math.min(LEAST_M, high - b0)), mm(top - b0), [at(mid, high)])] },
        ]
    return { target: id, kind: 'SURFACE_REGION', name: r.name ?? null, params, handles: handles.map((k) => ({ ...k, axes: k.axes.filter((x) => x.max - x.min > 1e-9) })).filter((k) => k.axes.length > 0), actions: [{ code: 'REMOVE' }], additions: [], ...(r.spread ? { outline: [zoneOutline(r).map((q) => at(q.a, q.b))], parts: [] } : {}) }
  },
  set(model, id, values) {
    const h = hitOf(model, id)
    if (!h) return refusal('UNKNOWN_TARGET', id)
    let m = model
    const { lo, hi, foot, H } = h
    let r = h.r
    const n = (key: string): number | undefined => (key in values ? (values[key] as number) : undefined)
    const numbers = ['offset', 'width', 'height', 'sill', 'offsetStart', 'offsetEnd'].filter((k) => k in values)
    if (numbers.some((k) => typeof values[k] !== 'number' || !Number.isFinite(values[k]))) return refusal('OUT_OF_RANGE', id)
    if (numbers.length > 0) {
      let { a0, a1, b0, b1 } = r.rect
      const top = seenTop(model, h)
      const high = Math.min(b1, top)
      const wide = n('width')
      if (n('offset') !== undefined) [a0, a1] = [lo + n('offset')!, lo + n('offset')! + (a1 - a0)]
      if (wide !== undefined) [a0, a1] = n('offset') !== undefined ? [a0, a0 + wide] : [(a0 + a1 - wide) / 2, (a0 + a1 + wide) / 2]
      a0 -= n('offsetStart') ?? 0
      a1 += n('offsetEnd') ?? 0
      // the wall's slope cuts a finish that runs past it: its seen height is what the owner sets
      if (n('sill') !== undefined) [b0, b1] = [foot + n('sill')!, foot + n('sill')! + (high - b0)]
      if (n('height') !== undefined) b1 = b0 + n('height')! >= top - 1e-3 ? Math.max(top, h.r.rect.b1) : b0 + n('height')!
      if (a0 < lo - 0.0006 || a1 > hi + 0.0006 || b0 < foot - 0.0006 || b1 > H + 0.0006) return refusal('OUTSIDE_HOST', id)
      const rect = { a0: tidy(Math.max(lo, a0)), a1: tidy(Math.min(hi, a1)), b0: tidy(Math.max(foot, b0)), b1: tidy(Math.min(H, b1)) }
      if (rect.a1 - rect.a0 < Math.min(LEAST_M, h.r.rect.a1 - h.r.rect.a0) - 1e-5 || rect.b1 - rect.b0 < Math.min(LEAST_M, h.r.rect.b1 - h.r.rect.b0) - 1e-5) return refusal('TOO_SMALL', id, LEAST_M)
      r = on(r, rect)
      m = withRegion(m, r)
    }
    if ('zoneShape' in values) {
      if (!r.spread || !SHAPES.includes(values.zoneShape as Shape)) return refusal('OUT_OF_RANGE', id)
      r = shaped(r, values.zoneShape as Shape)
      m = withRegion(m, r)
    }
    const look = lookIn(values)
    if (look === 'BAD') return refusal('OUT_OF_RANGE', id)
    if (look) {
      const made = materialWith(m, r.materialId, look)
      m = withRegion(made.model, { ...r, materialId: made.id })
    }
    return { ok: true, model: m }
  },
  remove(model, id) {
    return hitOf(model, id)
      ? {
          ok: true,
          model: {
            ...model,
            surfaceRegions: model.surfaceRegions.filter((r) => r.id !== id),
            relationships: model.relationships.filter((x) => x.from !== id && x.to !== id),
            constraints: model.constraints.map((c) => (c.targetIds.includes(id) ? { ...c, targetIds: c.targetIds.filter((t) => t !== id) } : c)).filter((c) => c.targetIds.length > 0),
            assemblies: model.assemblies.map((a) => (a.kind === 'FACADE' ? { ...a, regionIds: a.regionIds.filter((x) => x !== id) } : a)),
          },
        }
      : refusal('UNKNOWN_TARGET', id)
  },
}

/** A panel of cladding where the finger pointed: two metres wide, from the floor to the head of the wall, over what is there. */
export const FACADE_ZONE: Addition = {
  code: 'FACADE_ZONE',
  fits: (model, host) => {
    const w = hostWall(model, host)
    return w !== undefined && lengthOf(w) > LEAST_M && (host === w.id || model.surfaceRegions.some((r) => r.id === host && (r.face === 'OUTER' || r.face === 'INNER')))
  },
  add(model, edit) {
    const w = hostWall(model, edit.host ?? null)
    const level = w && model.levels.find((l) => l.id === w.levelId)
    if (!w || !level) return refusal('NOT_EDITABLE', edit.host)
    const v: Values = edit.values ?? {}
    if ('zoneShape' in v) {
      const f = facadeAt(model, edit.at) ?? facadeOf(model, w.id, 'OUTER')
      if (f && [...SHAPES, 'BAND', 'COLUMN'].includes(String(v.zoneShape))) return partOf(model, f, edit.at, v)
      return refusal('NOT_EDITABLE', edit.host)
    }
    const L = lengthOf(w)
    const line = lineOfWall(w)
    const num = (k: string, or: number): number => (typeof v[k] === 'number' ? (v[k] as number) : or)
    const width = Math.min(L, num('width', Math.min(2, L)))
    const b0 = Math.max(0, num('sill', 0))
    const b1 = Math.min(w.height, b0 + num('height', w.height))
    const inside = outOf(line, edit.at) < -w.thickness / 2
    const wish = alongOf(line, edit.at) - width / 2
    const at = (t: number): Vec3 => ({ ...pointAt(line, t, 0), y: edit.at.y })
    const drawn = drawnTo(model, { axis: { x: line.u.x, y: 0, z: line.u.z }, edges: [at(wish), at(wish + width)], middle: at(wish + width / 2), plane: { at: at(0), n: { x: line.n.x, y: 0, z: line.n.z }, within: IN_LINE_M }, levelId: w.levelId, inside: inside || w.kind === 'INTERIOR' }, wish)
    const a0 = Math.min(L - width, Math.max(0, wish + drawn.by))
    if (width < LEAST_M || b1 - b0 < LEAST_M) return refusal('TOO_SMALL', w.id, LEAST_M)
    const look = lookIn(v)
    if (look === 'BAD') return refusal('OUT_OF_RANGE', w.id)
    // cladding the house has already, else timber
    const timber = model.materials.find((x) => x.finishClass === 'TIMBER_VERTICAL' && x.opacity === undefined)
    const made = look || !timber ? materialWith(model, timber?.id ?? w.materialId, look ?? { colour: '#b07a4a', finish: 'TIMBER_VERTICAL' }) : { model, id: timber.id }
    const under = model.surfaceRegions.filter((r) => r.hostId === w.id && r.face === (inside ? 'INNER' : 'OUTER') && r.rect.a0 < a0 + width && r.rect.a1 > a0 && r.rect.b0 < b1 && r.rect.b1 > b0)
    const layer = under.reduce((n, r) => Math.max(n, (r.layer ?? 0) + 1), 0)
    const id = freshId(made.model, 'surfaceRegion')
    const region: SurfaceRegion = { id, hostId: w.id, face: inside ? 'INNER' : 'OUTER', rect: { a0: tidy(a0), a1: tidy(a0 + width), b0: tidy(b0), b1: tidy(b1) }, materialId: made.id, seated: true, ...(layer > 0 ? { layer: Math.min(9, layer) } : {}) }
    return { ok: true, model: { ...made.model, surfaceRegions: [...made.model.surfaceRegions, region] }, select: id, ...(drawn.guide && Math.abs(a0 - wish) > 0.03 ? { notices: [{ code: 'SNAPPED' }] } : {}) }
  },
}
