/**
 * What the house stands out with at its feet and on its walls: terraces, balconies, landings and steps. Every edge that is
 * free can be moved; an edge against a wall belongs to the wall and goes with it.
 */
import { askew, follow } from './floor-lines.js'
import { TERRACE_COVER_DEFAULT, type Balcony, type Platform, type StepRun, type Terrace, type Vec2, type Wall } from '@buildapp/model'
import { compileTerraceCover } from '@buildapp/geometry'
import type { Addition } from './editor.js'
import { gradeOf } from './carried.js'
import { freshId } from './ids.js'
import { shapeAsked, shapeControls } from './floor-shape.js'
import { balconyOf, floorOf, freeSides, paired, reachOf, refloor, runsInto, sideControls, solidAt, type Floor } from './floors.js'
import { railed, withoutRailings, INFILLS, type Infill } from './railings.js'
import { wallNormal } from './roof-net.js'
import { DOWN, add2, at3, boxLines, clamp, drawn, deg, dot2, drop, editorOf, elevationOf, len2, lookParams, materialFor, num, paint, put, refuse, settle, sub2, unit2, type Finish, type Model, type NumberSpec, type Snap } from './roof-kit.js'

const UP = { x: 0, y: 1, z: 0 }
const FLOOR_FINISHES: readonly Finish[] = ['DECK_BOARDS', 'PAVING', 'CONCRETE']
const BALCONY_FINISHES: readonly Finish[] = ['RENDER', 'CONCRETE', 'STONE', 'TIMBER_VERTICAL', 'TIMBER_HORIZONTAL', 'METAL']
const NATURAL: Readonly<Record<string, string>> = { DECK_BOARDS: '#c9a77c', PAVING: '#a49c92', CONCRETE: '#c4c1bb' }

export const groundLevel = (m: Model) => [...m.levels].sort((a, b) => Math.abs(a.elevation) - Math.abs(b.elevation) || a.index - b.index)[0]

export const dropFloor = (m: Model, id: string, list: 'terraces' | 'platforms' | 'balconies'): Model => {
  const out = withoutRailings(drop(m, list, [id]), m.railings.filter((r) => r.hostId === id).map((r) => r.id))
  return {
    ...out,
    // a side wall on it goes with it
    wallPanels: out.wallPanels.filter((p) => p.hostId !== id),
    relationships: out.relationships.filter((r) => r.from !== id && r.to !== id),
    constraints: out.constraints.map((c) => ({ ...c, targetIds: c.targetIds.filter((t) => t !== id) })).filter((c) => c.targetIds.length > 0),
    assemblies: out.assemblies
      .filter((a) => !((a.kind === 'BALCONY' || a.kind === 'TERRACE' || a.kind === 'LOGGIA') && a.platformId === id))
      .map((a) => {
        if (a.kind === 'PERGOLA' && a.slabOrTerraceId === id) return { ...a, slabOrTerraceId: undefined }
        if (a.kind === 'ENTRANCE' && a.landingId === id) return { ...a, landingId: undefined }
        if (a.kind === 'EXTERIOR_STAIR' && a.landingIds.includes(id)) return { ...a, landingIds: a.landingIds.filter((x) => x !== id) }
        return a.hostIds.includes(id) ? { ...a, hostIds: a.hostIds.filter((x) => x !== id) } : a
      })
      .map((a) => JSON.parse(JSON.stringify(a)) as typeof a),
  }
}

// ---------------------------------------------------------------------------
// Terraces and landings
// ---------------------------------------------------------------------------

/** The longest direction of an outline: the way boards are laid on it. */
const longWay = (outline: readonly Vec2[]): 'X' | 'Z' => (reachOf(outline, { x: 1, z: 0 }) + reachOf(outline, { x: -1, z: 0 }) >= reachOf(outline, { x: 0, z: 1 }) + reachOf(outline, { x: 0, z: -1 }) ? 'X' : 'Z')

/** The terrace laid with boards, with slabs, or plain; the material of another floor so laid, or the one such a floor is made of. */
function laid(m: Model, t: Terrace, finish: Finish): { model: Model; terrace: Terrace } {
  const same = m.terraces.find((x) => x.id !== t.id && m.materials.find((k) => k.id === x.materialId)?.finishClass === finish)?.materialId
  const other = same ?? m.materials.find((k) => k.finishClass === finish && !m.walls.some((w) => w.materialId === k.id))?.id
  const mat = other ? { model: m, id: other } : materialFor(m, undefined, { colour: NATURAL[finish] ?? NATURAL.CONCRETE, finish })
  const kind = finish === 'DECK_BOARDS' ? ('BOARDS' as const) : finish === 'PAVING' ? ('SLABS' as const) : null
  const cover = kind ? { ...TERRACE_COVER_DEFAULT[kind], along: t.cover?.along ?? longWay(t.polygon) } : undefined
  return { model: mat.model, terrace: { ...t, materialId: mat.id, surface: kind === 'BOARDS' ? 'DECK' : kind === 'SLABS' ? 'PAVED' : 'UNKNOWN', cover: cover && t.thickness > cover.thickness * 2 ? cover : undefined } }
}

/** As high as the storeys' floors, the other terraces and balconies, the doorsteps. */
const heights = (m: Model, f: Floor): Snap[] => [
  ...m.levels.map((l): Snap => ({ value: l.elevation, code: 'SAME_HEIGHT' })),
  ...[...m.terraces, ...m.platforms, ...m.balconies].flatMap((o): Snap[] => { const g = o.id === f.o.id ? null : floorOf(m, o.id); return g ? [{ value: g.top, code: 'SAME_HEIGHT', target: o.id }] : [] }),
  ...m.doors.flatMap((d): Snap[] => { const o = m.openings.find((x) => x.id === d.openingId); const w = m.walls.find((x) => x.id === o?.wallId); return o && w ? [{ value: elevationOf(m, w.levelId) + w.baseOffset + o.sill, code: 'SAME_HEIGHT', target: d.id }] : [] }),
]

const isLevel = (f: Floor): boolean => f.is !== 'platforms' || f.o.slope === undefined

export const FLOOR_EDITOR = editorOf({
  takes: (m, id) => m.terraces.some((t) => t.id === id) || m.platforms.some((p) => p.id === id),
  describe(m, id) {
    const f = floorOf(m, id)
    if (!f || f.is === 'balconies') return null
    const { numbers, handles, sides, plane } = isLevel(f) ? sideControls(m, f) : { numbers: [] as NumberSpec[], handles: [], sides: [], plane: undefined }
    const shape = isLevel(f) ? shapeControls(m, f) : { numbers: [], handles: [], others: [] }
    numbers.push(...shape.numbers)
    const grade = Math.min(gradeOf(m), f.top - f.o.thickness)
    const mid = { x: (reachOf(f.outline, { x: 1, z: 0 }) - reachOf(f.outline, { x: -1, z: 0 })) / 2, z: (reachOf(f.outline, { x: 0, z: 1 }) - reachOf(f.outline, { x: 0, z: -1 })) / 2 }
    const cover = f.is === 'terraces' ? f.o.cover : undefined
    numbers.push({ key: 'elevation', group: 'PLACE', type: 'LENGTH', value: f.top, lo: Math.min(f.top, grade + 0.12), hi: Math.max(f.top, 1.5), snaps: heights(m, f), steady: true })
    if (cover) {
      numbers.push({ key: 'boardWidth', group: 'MODULE', type: 'LENGTH', value: cover.width, lo: Math.min(cover.width, 0.09), hi: Math.max(cover.width, 1.2), step: 0.01, steady: true })
      numbers.push({ key: 'boardGap', group: 'MODULE', type: 'LENGTH', value: cover.gap, lo: 0, hi: Math.max(cover.gap, 0.05), step: 0.005, steady: true })
    }
    const mat = m.materials.find((x) => x.id === f.o.materialId)
    const finish: Finish | null = f.is === 'terraces' ? (f.o.cover ? (f.o.cover.kind === 'BOARDS' ? 'DECK_BOARDS' : 'PAVING') : (mat?.finishClass ?? null)) : (mat?.finishClass ?? null)
    return {
      kind: f.is === 'terraces' ? 'TERRACE' : 'PLATFORM',
      name: f.o.name ?? null,
      numbers,
      others: [
        ...shape.others,
        ...(f.is === 'terraces' ? [{ key: 'finish', group: 'LOOK' as const, type: 'CHOICE' as const, value: finish, options: [...FLOOR_FINISHES] }] : []),
        ...(cover ? [{ key: 'boardDirection', group: 'MODULE' as const, type: 'CHOICE' as const, value: cover.along === 'X' ? 'ALONG_X' : 'ALONG_Z', options: ['ALONG_X', 'ALONG_Z'] }] : []),
        ...lookParams(m, f.o.materialId, f.is === 'platforms' ? ['PAVING', 'CONCRETE', 'STONE', 'DECK_BOARDS'] : []),
      ],
      handles: [...handles, ...shape.handles, { key: 'top', shape: 'TOP', at: at3(mid, f.top), axes: [{ param: 'elevation', axis: UP }] }],
      actions: ['REMOVE'],
      skip: m.railings.filter((r) => r.hostId === id).map((r) => r.id),
      levelId: f.o.levelId,
      ...(plane ? { plane } : {}),
      additions: [...(sides.length > 0 ? ['RAILING', 'STEPS'] : []), ...(f.top < 1.5 ? ['PERGOLA', 'TIMBER_FRAME', 'COLUMN'] : [])],
    }
  },
  apply(m, id, values) {
    const f = floorOf(m, id)
    if (!f || f.is === 'balconies') return refuse('NOT_EDITABLE', id)
    const asked = shapeAsked(m, f, values)
    if (!asked) return refuse('NO_ROOM', id)
    const done = refloor(m, f, asked.outline, asked.top, asked.rounding)
    if ('refusal' in done) return { ok: false, refusal: done.refusal }
    let out = done.model
    if (f.is === 'terraces') {
      let t = out.terraces.find((x) => x.id === id) as Terrace
      if (typeof values.finish === 'string') {
        const n = laid(out, t, values.finish as Finish)
        out = n.model
        t = n.terrace
      }
      if (t.cover) {
        const width = num(values, 'boardWidth', t.cover.width)
        const slabs = t.cover.kind === 'SLABS'
        t = { ...t, cover: { ...t.cover, width, ...(slabs && 'boardWidth' in values ? { length: width } : {}), gap: num(values, 'boardGap', t.cover.gap), ...(values.boardDirection === 'ALONG_X' ? { along: 'X' as const } : values.boardDirection === 'ALONG_Z' ? { along: 'Z' as const } : {}) } }
        const level = out.levels.find((l) => l.id === t.levelId)
        // more pieces than a phone draws: the boards would vanish, so it is not done
        if (level && t.cover && (t.thickness <= t.cover.thickness * 1.5 || !fieldLaid(t, level))) return refuse('TOO_SMALL', id)
      }
      out = put(out, 'terraces', t)
      if (typeof values.colour === 'string') out = paint(out, 'terraces', [id], { colour: values.colour })
      return settle(out)
    }
    return settle(paint(out, 'platforms', [id], values))
  },
  remove(m, id) {
    const f = floorOf(m, id)
    return f ? settle(dropFloor(m, id, f.is)) : refuse('UNKNOWN_TARGET', id)
  },
})

/** Are the rows inside the border laid too, not only the border? */
function fieldLaid(t: Terrace, level: Model['levels'][number]): boolean {
  if (!t.cover) return true
  const all = compileTerraceCover(t, level).length
  if (all === 0) return false
  if (t.cover.border === undefined) return true
  const [w, d] = [reachOf(t.polygon, { x: 1, z: 0 }) + reachOf(t.polygon, { x: -1, z: 0 }), reachOf(t.polygon, { x: 0, z: 1 }) + reachOf(t.polygon, { x: 0, z: -1 })]
  if (Math.min(w, d) < 2 * (t.cover.border + t.cover.gap) + 0.1) return true
  const rows = (Math.min(w, d) - 2 * t.cover.border) / (t.cover.width + t.cover.gap)
  return rows < 2 || all > 12 * (t.polygon.length + 1) || all / 12 > t.polygon.length
}

// ---------------------------------------------------------------------------
// Balconies
// ---------------------------------------------------------------------------

const infillOf = (m: Model, id: string): Infill => m.railings.find((r) => r.hostId === id)?.infill ?? 'NONE'

export const BALCONY_EDITOR = editorOf({
  takes: (m, id) => m.balconies.some((b) => b.id === id),
  describe(m, id) {
    const f = floorOf(m, id)
    if (!f || f.is !== 'balconies') return null
    const { numbers, handles, plane } = sideControls(m, f)
    const b = f.o
    const free = freeSides(m, f)
    const shape = shapeControls(m, f)
    numbers.push(...shape.numbers)
    numbers.push({ key: 'elevation', group: 'PLACE', type: 'LENGTH', value: f.top, lo: Math.min(f.top, Math.max(1.8, f.top - 1)), hi: f.top + 1, snaps: heights(m, f) })
    numbers.push({ key: 'thickness', group: 'SIZE', type: 'LENGTH', value: b.thickness, lo: Math.min(b.thickness, 0.12), hi: Math.max(b.thickness, 0.8), step: 0.01, steady: true })
    const c = { x: (b.footprint.minX + b.footprint.maxX) / 2, z: (b.footprint.minZ + b.footprint.maxZ) / 2 }
    return {
      kind: 'BALCONY',
      name: b.name ?? null,
      numbers,
      others: [...(free.length > 0 ? [{ key: 'railing', group: 'SHAPE' as const, type: 'CHOICE' as const, value: infillOf(m, id), options: [...INFILLS] }] : []), ...shape.others, ...lookParams(m, b.materialId, BALCONY_FINISHES)],
      handles: [...handles, ...shape.handles, { key: 'top', shape: 'TOP', at: at3(c, f.top), axes: [{ param: 'elevation', axis: UP }] }, { key: 'under', shape: 'SIDE', at: at3(c, f.top - b.thickness), axes: [{ param: 'thickness', axis: DOWN, lines: { edges: [at3(c, f.top - b.thickness)] } }] }],
      actions: ['REMOVE'],
      skip: m.railings.filter((r) => r.hostId === id).map((r) => r.id),
      levelId: b.levelId,
      ...(plane ? { plane } : {}),
      additions: ['COLUMN'],
    }
  },
  apply(m, id, values) {
    const f = floorOf(m, id)
    if (!f || f.is !== 'balconies') return refuse('NOT_EDITABLE', id)
    const asked = shapeAsked(m, f, values)
    if (!asked) return refuse('NO_ROOM', id)
    const done = refloor(m, f, asked.outline, asked.top, asked.rounding)
    if ('refusal' in done) return { ok: false, refusal: done.refusal }
    let out = done.model
    const b = out.balconies.find((x) => x.id === id) as Balcony
    out = put(out, 'balconies', { ...b, thickness: num(values, 'thickness', b.thickness) })
    out = carryUnder(m, out, f)
    if (typeof values.railing === 'string') {
      const r = railed(out, floorOf(out, id) as Floor, values.railing as Infill)
      if (!r) return refuse('NO_ROOM', id)
      out = r
    }
    return settle(paint(out, 'balconies', [id], values))
  },
  remove: (m, id) => settle(dropFloor(m, id, 'balconies')),
})

/** Columns that carried the slab reach it again, and those at its edge stay at its edge. */
export function carryUnder(before: Model, draft: Model, was: Floor): Model {
  const is = floorOf(draft, was.o.id)
  if (!is) return draft
  const [y0, y1] = [was.top - was.o.thickness, is.top - is.o.thickness]
  const pair = paired(before, was, draft, is)
  return put(
    draft,
    'linearSolids',
    ...before.linearSolids.flatMap((s) => {
      if ((s.role !== 'COLUMN' && s.role !== 'POST') || Math.abs(Math.max(s.start.y, s.end.y) - y0) > 0.03) return []
      const p = { x: s.start.x, z: s.start.z }
      if (![{ x: 1, z: 0 }, { x: -1, z: 0 }, { x: 0, z: 1 }, { x: 0, z: -1 }].every((n) => dot2(p, n) < reachOf(was.outline, n) + 0.05)) return []
      let q = pair && askew(pair[0], pair[1]) ? follow(pair[0], pair[1], 0.6)(p) : p
      if (q === p) for (const n of [{ x: 1, z: 0 }, { x: -1, z: 0 }, { x: 0, z: 1 }, { x: 0, z: -1 }]) {
        const [a, b] = [reachOf(was.outline, n), reachOf(is.outline, n)]
        if (Math.abs(b - a) > 1e-9 && a - dot2(p, n) < 0.6) q = add2(q, n, b - a)
      }
      const [low, high] = s.start.y < s.end.y ? ['start', 'end'] as const : ['end', 'start'] as const
      if (y1 - s[low].y < 0.3) return []
      return [{ ...s, [low]: { ...s[low], x: q.x, z: q.z }, [high]: { x: q.x, y: y1, z: q.z } }]
    }),
  )
}

// ---------------------------------------------------------------------------
// Steps
// ---------------------------------------------------------------------------

/** The number of quarter turns of a direction from +x, as degrees. */
const turnOf = (d: Vec2): number => ((Math.round(deg(Math.atan2(d.z, d.x)) / 90) * 90) % 360 + 360) % 360
const dirOf = (turn: number): Vec2 => [{ x: 1, z: 0 }, { x: 0, z: 1 }, { x: -1, z: 0 }, { x: 0, z: -1 }][(((Math.round(turn / 90) % 4) + 4) % 4)]
const rightOf = (d: Vec2): Vec2 => ({ x: d.z, z: d.x === 0 ? 0 : -d.x })
/** The middle of the top edge: where the steps arrive, which is what stays when their number or depth changes. */
const arrival = (s: StepRun): Vec2 => add2(add2(s.start, s.direction, s.steps * s.going), rightOf(s.direction), s.width / 2)
const arriving = (s: StepRun, at: Vec2): StepRun => ({ ...s, start: add2(add2(at, s.direction, -s.steps * s.going), rightOf(s.direction), -s.width / 2) })

export const STEPS_EDITOR = editorOf({
  takes: (m, id) => m.stepRuns.some((s) => s.id === id),
  describe(m, id) {
    const s = m.stepRuns.find((x) => x.id === id)
    if (!s) return null
    const y0 = elevationOf(m, s.levelId) + s.baseOffset
    const top = arrival(s)
    const foot = add2(top, s.direction, -s.steps * s.going)
    const right = rightOf(s.direction)
    const mid = add2(top, s.direction, (-s.steps * s.going) / 2)
    const rise = s.steps * s.rise
    const [p, q] = [add2(foot, right, -s.width / 2), add2(top, right, s.width / 2)]
    const lines = boxLines({ minX: Math.min(p.x, q.x), maxX: Math.max(p.x, q.x), minZ: Math.min(p.z, q.z), maxZ: Math.max(p.z, q.z) }, y0 + rise)
    return {
      kind: 'STEPS',
      name: s.name ?? null,
      numbers: [
        { key: 'width', group: 'SIZE', type: 'LENGTH', value: s.width, lo: Math.min(s.width, 0.6), hi: Math.max(s.width, 8) },
        { key: 'depth', group: 'SIZE', type: 'LENGTH', value: s.going, lo: Math.min(s.going, 0.22), hi: Math.max(s.going, 0.6), step: 0.01 },
        { key: 'steps', group: 'MODULE', type: 'COUNT', value: s.steps, lo: 1, hi: Math.max(s.steps, Math.min(30, Math.floor(rise / 0.1))) },
        { key: 'height', group: 'SIZE', type: 'LENGTH', value: rise, lo: Math.min(rise, s.steps * 0.08), hi: Math.max(rise, s.steps * 0.24), step: 0.01 },
        { key: 'x', group: 'PLACE', type: 'LENGTH', value: top.x, lo: top.x - 12, hi: top.x + 12 },
        { key: 'z', group: 'PLACE', type: 'LENGTH', value: top.z, lo: top.z - 12, hi: top.z + 12 },
        { key: 'rotation', group: 'PLACE', type: 'ANGLE', value: turnOf(s.direction), lo: 0, hi: 270, step: 90 },
      ],
      others: lookParams(m, s.materialId, ['CONCRETE', 'STONE', 'PAVING', 'DECK_BOARDS', 'BRICK']),
      handles: [
        { key: 'move', shape: 'MOVE', at: at3(mid, y0 + rise / 2), axes: [{ param: 'x', axis: { x: 1, y: 0, z: 0 }, lines: lines.x }, { param: 'z', axis: { x: 0, y: 0, z: 1 }, lines: lines.z }] },
        { key: 'right', shape: 'SIDE', at: at3(add2(mid, right, s.width / 2), y0 + rise / 2), axes: [{ param: 'width', axis: at3(right, 0), perMetre: 2, lines: { edges: [at3(add2(top, right, s.width / 2), y0 + rise)] } }] },
        { key: 'left', shape: 'SIDE', at: at3(add2(mid, right, -s.width / 2), y0 + rise / 2), axes: [{ param: 'width', axis: at3({ x: -right.x, z: -right.z }, 0), perMetre: 2, lines: { edges: [at3(add2(top, right, -s.width / 2), y0 + rise)] } }] },
        { key: 'foot', shape: 'SIDE', at: at3(foot, y0), axes: [{ param: 'depth', axis: at3({ x: -s.direction.x, z: -s.direction.z }, 0), perMetre: 1 / s.steps }] },
        { key: 'top', shape: 'TOP', at: at3(top, y0 + rise), axes: [{ param: 'height', axis: UP, lines: { edges: [at3(top, y0 + rise)] } }] },
        { key: 'turn', shape: 'TURN', at: at3(mid, y0 + rise / 2), axes: [{ param: 'rotation', axis: { x: 0, y: -1, z: 0 } }] },
      ],
      actions: ['REMOVE'],
      levelId: s.levelId,
    }
  },
  apply(m, id, values) {
    const s = m.stepRuns.find((x) => x.id === id)
    if (!s) return refuse('NOT_EDITABLE', id)
    const top = arrival(s)
    const steps = Math.round(num(values, 'steps', s.steps))
    const rise = num(values, 'height', s.steps * s.rise)
    if (rise / steps < 0.079 || rise / steps > 0.241) return refuse('OUT_OF_RANGE', id)
    const direction = 'rotation' in values ? dirOf(num(values, 'rotation', 0)) : s.direction
    const next = arriving({ ...s, direction, steps, rise: rise / steps, going: num(values, 'depth', s.going), width: num(values, 'width', s.width), ...(s.treadThickness ? { treadThickness: Math.min(s.treadThickness, rise / steps) } : {}) }, { x: num(values, 'x', top.x), z: num(values, 'z', top.z) })
    const hit = stepsHit(m, next, s)
    if (hit) return refuse('OVERLAPS', hit)
    return settle(paint(put(m, 'stepRuns', next), 'stepRuns', [id], values))
  },
  remove(m, id) {
    const out = drop(m, 'stepRuns', [id])
    return settle({ ...out, relationships: out.relationships.filter((r) => r.from !== id && r.to !== id), assemblies: out.assemblies.map((a) => ('stepRunIds' in a && a.stepRunIds.includes(id) ? { ...a, stepRunIds: a.stepRunIds.filter((x) => x !== id) } : a)) })
  },
})

/** The wall a run of steps would go through, that it did not go through before. */
function stepsHit(m: Model, s: StepRun, was?: StepRun): string | null {
  const at = (r: StepRun): Set<string> => {
    const out = new Set<string>()
    const right = rightOf(r.direction)
    for (let i = 0; i <= 8; i++) for (let k = 0; k <= 8; k++) {
      const p = add2(add2(r.start, r.direction, 0.03 + ((r.steps * r.going - 0.06) * i) / 8), right, 0.03 + ((r.width - 0.06) * k) / 8)
      const w = solidAt(m, p, elevationOf(m, r.levelId) + r.baseOffset + r.steps * r.rise + 0.05)
      if (w) out.add(w)
    }
    return out
  }
  const before = was ? at(was) : new Set<string>()
  return [...at(s)].find((w) => !before.has(w)) ?? null
}

// ---------------------------------------------------------------------------
// New ones
// ---------------------------------------------------------------------------

/** The exterior wall whose face is nearest a point, and where along it the point is. */
export function nearestFace(m: Model, p: Vec2, y: number, only?: string | null): { wall: Wall; n: Vec2; u: Vec2; L: number; t: number; out: number } | null {
  const dormers = new Set(m.assemblies.flatMap((a) => (a.kind === 'DORMER' ? a.wallIds : [])))
  let best: { wall: Wall; n: Vec2; u: Vec2; L: number; t: number; out: number } | null = null
  for (const w of m.walls) {
    if (w.kind !== 'EXTERIOR' || dormers.has(w.id) || (only && w.id !== only)) continue
    const y0 = elevationOf(m, w.levelId) + w.baseOffset
    if (!only && (y < y0 - 0.5 || y > y0 + w.height)) continue
    const n = wallNormal(w)
    const u = unit2(sub2(w.end, w.start))
    const L = len2(sub2(w.end, w.start))
    const out = dot2(sub2(p, w.start), n)
    const t = dot2(sub2(p, w.start), u)
    const far = Math.hypot(Math.max(out, -out * 0.3), Math.max(0, -t, t - L))
    if (!best || far < Math.hypot(Math.max(best.out, -best.out * 0.3), Math.max(0, -best.t, best.t - best.L))) best = { wall: w, n, u, L, t, out }
  }
  return best
}

/** The place along a face the finger means: the line, the opening's middle or the edge it is nearly at. */
export const drawnAlong = (m: Model, face: { wall: Wall; u: Vec2; t: number }, y: number): number => dot2(sub2(drawn(m, add2(face.wall.start, face.u, face.t), y, [face.u]), face.wall.start), face.u)

export const hostWall = (m: Model, host: string | null | undefined): string | null => {
  if (!host) return null
  if (m.walls.some((w) => w.id === host && w.kind === 'EXTERIOR')) return host
  const o = m.openings.find((x) => x.id === host) ?? m.openings.find((x) => x.id === (m.windows.find((w) => w.id === host) ?? m.doors.find((d) => d.id === host))?.openingId)
  const w = o ? m.walls.find((x) => x.id === o.wallId && x.kind === 'EXTERIOR') : undefined
  return w?.id ?? m.walls.find((x) => x.id === m.surfaceRegions.find((r) => r.id === host)?.hostId && x.kind === 'EXTERIOR')?.id ?? null
}
export const isDormerPart = (m: Model, id: string | null): boolean => id !== null && m.assemblies.some((a) => a.kind === 'DORMER' && a.wallIds.includes(id))
export const onWallOrPlot = (m: Model, host: string | null): boolean => host === null || (hostWall(m, host) !== null && !isDormerPart(m, hostWall(m, host)))

/** The bottom of the opening the finger is over on that face, and its middle along the wall. */
export function openingNear(m: Model, wall: Wall, t: number, y: number): { t: number; sill: number; head: number; width: number } | null {
  const y0 = elevationOf(m, wall.levelId) + wall.baseOffset
  const on = m.openings.filter((o) => o.wallId === wall.id && t > o.offset - 0.4 && t < o.offset + o.width + 0.4 && y > y0 + o.sill - 0.6 && y < y0 + o.sill + o.height + 0.4)
  const o = on.sort((a, b) => Math.abs(a.offset + a.width / 2 - t) - Math.abs(b.offset + b.width / 2 - t))[0]
  return o ? { t: o.offset + o.width / 2, sill: y0 + o.sill, head: y0 + o.sill + o.height, width: o.width } : null
}

export const against = (face: { wall: Wall; n: Vec2; u: Vec2 }, t0: number, t1: number, depth: number): Vec2[] => {
  const p = (t: number, s: number): Vec2 => add2(add2(face.wall.start, face.u, t), face.n, s)
  return [p(t0, 0), p(t1, 0), p(t1, depth), p(t0, depth)]
}
export const boxed = (at: Vec2, w: number, d: number): Vec2[] => [{ x: at.x - w / 2, z: at.z - d / 2 }, { x: at.x + w / 2, z: at.z - d / 2 }, { x: at.x + w / 2, z: at.z + d / 2 }, { x: at.x - w / 2, z: at.z + d / 2 }]

/** An outline near the point that runs into nothing: against the wall where there is one, made smaller where the place is tight. */
function placed(m: Model, edit: Parameters<Addition['add']>[1], top: number, thickness: number, width: number, depth: number, reach: number): { outline: Vec2[]; wall?: string } | null {
  const face = nearestFace(m, edit.at, edit.at.y, hostWall(m, edit.host))
  const probe = (outline: Vec2[]): boolean => {
    const f = { is: 'terraces' as const, o: { id: '', levelId: '', thickness } as unknown as Terrace, outline: [{ x: 1e6, z: 1e6 }, { x: 1e6 + 1, z: 1e6 }, { x: 1e6, z: 1e6 + 1 }], top }
    return runsInto(m, f, outline, []) === null
  }
  const t = face ? drawnAlong(m, face, edit.at.y) : 0
  for (const k of [1, 0.75, 0.5, 0.35]) {
    const [w, d] = [width * k, depth * k]
    if (face && face.out < reach + d) {
      for (const aside of [0, 0.5, -0.5, 1, -1]) {
        const mid = clamp(t + aside, Math.min(w / 2, face.L / 2), Math.max(face.L - w / 2, face.L / 2))
        const outline = against(face, mid - w / 2, mid + w / 2, d)
        if (probe(outline)) return { outline, wall: face.wall.id }
      }
    } else {
      const outline = boxed(edit.at, w, d)
      if (probe(outline)) return { outline }
    }
  }
  return null
}

export const TERRACE_ADDITION: Addition = {
  code: 'TERRACE',
  fits: onWallOrPlot,
  add(m, edit) {
    const level = groundLevel(m)
    if (!level) return refuse('INVALID_MODEL')
    const grade = gradeOf(m)
    const top = num(edit.values, 'elevation', level.elevation)
    const thickness = Math.max(0.15, top - grade)
    const at = placed(m, { ...edit, at: { ...edit.at, y: level.elevation + 0.5 } }, top, thickness, num(edit.values, 'width', 4), num(edit.values, 'depth', 3), 1.5)
    if (!at) return refuse('NO_ROOM', edit.host)
    const id = freshId(m, 'terrace')
    const bare: Terrace = { id, levelId: level.id, polygon: at.outline, topOffset: top - level.elevation, thickness, surface: 'UNKNOWN', edge: 'PLINTH', ...(at.wall ? { hostWallIds: [at.wall] } : {}) }
    const n = laid(m, bare, (edit.values?.finish as Finish | undefined) ?? 'DECK_BOARDS')
    return settle(put(n.model, 'terraces', n.terrace), { select: id })
  },
}

export const PLATFORM_ADDITION: Addition = {
  code: 'PLATFORM',
  fits: onWallOrPlot,
  add(m, edit) {
    const level = groundLevel(m)
    if (!level) return refuse('INVALID_MODEL')
    const face = nearestFace(m, edit.at, level.elevation + 0.5, hostWall(m, edit.host))
    const door = face ? openingNear(m, face.wall, face.t, level.elevation + 0.5) : null
    const top = num(edit.values, 'elevation', door ? door.sill : level.elevation)
    const at = placed(m, { ...edit, at: { ...(face && door ? add2(add2(face.wall.start, face.u, door.t), face.n, 0.5) : edit.at), y: level.elevation + 0.5 } }, top, 0.3, num(edit.values, 'width', Math.max(1.6, (door?.width ?? 0) + 0.5)), num(edit.values, 'depth', 1.4), 1.5)
    if (!at) return refuse('NO_ROOM', edit.host)
    const id = freshId(m, 'platform')
    const mat = materialFor(m, undefined, { colour: NATURAL.CONCRETE, finish: 'CONCRETE' })
    const p: Platform = { id, levelId: level.id, role: 'LANDING', polygon: at.outline, topOffset: top - level.elevation, thickness: Math.max(0.12, top - gradeOf(m)), materialId: mat.id, ...(at.wall ? { hostWallIds: [at.wall] } : {}) }
    return settle(put(mat.model, 'platforms', p), { select: id })
  },
}

export const BALCONY_ADDITION: Addition = {
  code: 'BALCONY',
  fits: (m, host) => host !== null && onWallOrPlot(m, host) && Math.max(...m.walls.filter((w) => w.id === hostWall(m, host)).map((w) => elevationOf(m, w.levelId) + w.baseOffset + w.height)) > 3,
  add(m, edit) {
    const face = nearestFace(m, edit.at, edit.at.y, hostWall(m, edit.host))
    if (!face) return refuse('NOT_EDITABLE', edit.host)
    const door = openingNear(m, face.wall, face.t, edit.at.y)
    // at the floor of the storey the finger is on; at a door, at its threshold
    const floors = m.levels.map((l) => l.elevation).filter((e) => e > 1.8)
    const storey = floors.sort((a, b) => Math.abs(a - edit.at.y) - Math.abs(b - edit.at.y))[0]
    const top = num(edit.values, 'elevation', door && door.sill > 1.8 ? door.sill : storey !== undefined && storey < edit.at.y + 1 ? storey : Math.max(2.5, edit.at.y - 0.6))
    if (top < 1.8) return refuse('NO_ROOM', edit.host)
    const level = [...m.levels].filter((l) => l.elevation <= top + 0.01).sort((a, b) => b.elevation - a.elevation)[0] ?? m.levels[0]
    const thickness = 0.2
    const [width, depth] = [num(edit.values, 'width', Math.max(3, (door?.width ?? 0) + 1.2)), num(edit.values, 'depth', 1.4)]
    const id = freshId(m, 'balcony')
    const pattern = m.balconies[0]
    const mat = pattern?.materialId ? { model: m, id: pattern.materialId } : materialFor(m, undefined, { colour: NATURAL.CONCRETE, finish: 'CONCRETE' })
    for (const k of [1, 0.8, 0.6]) {
      const w = width * k
      const mid = clamp(door?.t ?? drawnAlong(m, face, edit.at.y), Math.min(w / 2, face.L / 2), Math.max(face.L - w / 2, face.L / 2))
      const outline = against(face, mid - w / 2, mid + w / 2, depth * k)
      const b = balconyOf({ id, levelId: level.id, kind: 'BALCONY', footprint: { minX: 0, maxX: 1, minZ: 0, maxZ: 1 }, topOffset: top - level.elevation, thickness, materialId: mat.id }, outline)
      const f: Floor = { is: 'balconies', o: b, outline: [{ x: 1e6, z: 1e6 }, { x: 1e6 + 1, z: 1e6 }, { x: 1e6, z: 1e6 + 1 }], top }
      if (runsInto(m, f, outline, [])) continue
      const out = put(mat.model, 'balconies', b)
      const kind = (edit.values?.railing as Infill | undefined) ?? 'GLASS'
      return settle(railed(out, floorOf(out, id) as Floor, kind) ?? out, { select: id })
    }
    return refuse('NO_ROOM', edit.host)
  },
}

export const STEPS_ADDITION: Addition = {
  code: 'STEPS',
  fits: (m, host) => onWallOrPlot(m, host) || (host !== null && floorOf(m, host) !== null && floorOf(m, host)?.is !== 'balconies'),
  add(m, edit) {
    const level = groundLevel(m)
    if (!level) return refuse('INVALID_MODEL')
    const grade = gradeOf(m)
    const f = edit.host ? floorOf(m, edit.host) : null
    let at: Vec2
    let out: Vec2
    let top = level.elevation
    let room = 8
    if (f) {
      const sides = freeSides(m, f)
      const s = sides.sort((a, b) => Math.abs(reachOf(f.outline, a.out) - dot2(edit.at, a.out)) - Math.abs(reachOf(f.outline, b.out) - dot2(edit.at, b.out)))[0]
      if (!s) return refuse('NO_ROOM', edit.host)
      const u = { x: Math.abs(s.out.z), z: Math.abs(s.out.x) }
      room = s.length
      const half = Math.min(num(edit.values, 'width', 1.5), room) / 2
      const mid = dot2(s.mid, u)
      const t = clamp(dot2(edit.at, u), mid - s.length / 2 + half, mid + s.length / 2 - half)
      at = add2(s.mid, u, t - mid)
      out = s.out
      top = f.top
    } else {
      const face = nearestFace(m, edit.at, level.elevation + 0.5, hostWall(m, edit.host))
      if (!face) return refuse('NOT_EDITABLE', edit.host)
      const door = openingNear(m, face.wall, face.t, level.elevation + 0.5)
      at = add2(face.wall.start, face.u, door?.t ?? clamp(face.t, 0.75, Math.max(0.75, face.L - 0.75)))
      out = face.n
      top = door && door.sill > grade + 0.1 ? door.sill : level.elevation
    }
    const rise = Math.max(top - grade, 0.12)
    const steps = Math.max(1, Math.round(rise / 0.17))
    const mat = materialFor(m, undefined, { colour: NATURAL.CONCRETE, finish: 'CONCRETE' })
    const id = freshId(m, 'stepRun')
    const direction = { x: out.x === 0 ? 0 : -out.x, z: out.z === 0 ? 0 : -out.z }
    const s = arriving({ id, levelId: level.id, role: 'ACCESS_STEPS', start: at, direction, width: Math.min(num(edit.values, 'width', 1.5), room), steps, going: 0.3, rise: rise / steps, baseOffset: top - rise - level.elevation, construction: 'SOLID', materialId: mat.id }, at)
    const hit = stepsHit(m, s)
    if (hit) return refuse('OVERLAPS', hit)
    return settle(put(mat.model, 'stepRuns', s), { select: id })
  },
}

