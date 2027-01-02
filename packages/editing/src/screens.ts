/**
 * Walls that stand by themselves outside: a side wall on a balcony, a screen on a terrace, a fin off the facade, a wall
 * in the garden. Each is a panel of its own: longer at either end, higher, thicker, moved, turned, in its own finish.
 */
import { askew, follow } from './floor-lines.js'
import type { Vec2, WallPanel } from '@buildapp/model'
import type { Addition, KindEditor } from './editor.js'
import { gradeOf, groundAt, overhead } from './carried.js'
import { floorOf, freeSides, paired, reachOf, type Floor } from './floors.js'
import { FRAME_FINISHES, frameOf } from './frame-parts.js'
import { drawnAlong, groundLevel, hostWall, nearestFace, onWallOrPlot } from './ground.js'
import { freshId } from './ids.js'
import { DOWN, add2, at3, clamp, deg, dot2, drawn, drop, editorOf, elevationOf, len2, lookParams, materialFor, num, paint, put, r6, rad, refuse, settle, sub2, unit2, type HandleSpec, type Model, type Snap } from './roof-kit.js'

const UP = { x: 0, y: 1, z: 0 }
const HEIGHT_M = 2.2
const THICK_M = 0.2
const SHORTEST_M = 0.2

export const isScreen = (m: Model, p: WallPanel): boolean => p.role === 'SCREEN' && !(p.hostId !== undefined && frameOf(m, p.hostId))
const screenOf = (m: Model, id: string): WallPanel | undefined => m.wallPanels.find((p) => p.id === id && isScreen(m, p))

/** Its middle line on the plan, and its height. */
function lie(p: WallPanel) {
  const u = unit2(sub2(p.end, p.start))
  const back = { x: -u.z, z: u.x }
  const L = len2(sub2(p.end, p.start))
  const [a, b] = [add2(p.start, back, p.thickness / 2), add2(p.end, back, p.thickness / 2)]
  return { u, L, a, b, mid: add2(a, u, L / 2), base: Math.min(...p.bottom.map((q) => q.y)), height: Math.max(...p.top.map((q) => q.y)) - Math.min(...p.bottom.map((q) => q.y)) }
}

/** The panel between two ends of its middle line. */
export function between(like: WallPanel, a: Vec2, b: Vec2, base: number, height: number, thickness: number): WallPanel {
  const u = unit2(sub2(b, a))
  const L = r6(len2(sub2(b, a)))
  const out = { x: u.z, z: -u.x }
  const run = [{ u: 0, y: r6(base) }, { u: L, y: r6(base) }]
  return { ...like, start: add2(a, out, thickness / 2), end: add2(b, out, thickness / 2), thickness, bottom: run, top: run.map((q) => ({ ...q, y: r6(base + height) })) }
}

/** Which way it runs, in degrees between -90 and 90. */
const turnOf = (u: Vec2): number => { const t = deg(Math.atan2(u.z, u.x)); return r6(t > 90 ? t - 180 : t <= -90 ? t + 180 : t) }

export const SCREEN_EDITOR: KindEditor = editorOf({
  takes: (m, id) => screenOf(m, id) !== undefined,
  describe(m, id) {
    const p = screenOf(m, id)
    if (!p) return null
    const { u, L, a, b, mid, base, height } = lie(p)
    const y = elevationOf(m, p.levelId) + base
    const others: Snap[] = m.wallPanels.filter((o) => o.id !== id && isScreen(m, o)).map((o) => ({ value: lie(o).height, code: 'SAME_HEIGHT', target: o.id }))
    const over = overhead(m, mid, y + 0.5, p.thickness, p.thickness, [id])
    const roof: Snap[] = over ? [{ value: r6(over.y - y), code: 'SAME_HEIGHT', target: over.id }] : []
    const at = (q: Vec2) => at3(q, y + Math.min(1, height / 2))
    return {
      kind: 'WALL_PANEL',
      name: p.name ?? null,
      numbers: [
        { key: 'length', group: 'SIZE', type: 'LENGTH', value: L, lo: Math.min(L, SHORTEST_M), hi: Math.max(L, 20), steady: true },
        { key: 'height', group: 'SIZE', type: 'LENGTH', value: height, lo: Math.min(height, 0.2), hi: Math.max(height, over ? over.y - y : 6), snaps: [...roof, ...others], steady: true },
        { key: 'thickness', group: 'SIZE', type: 'LENGTH', value: p.thickness, lo: Math.min(p.thickness, 0.05), hi: Math.max(p.thickness, 1), step: 0.01, steady: true },
        { key: 'x', group: 'PLACE', type: 'LENGTH', value: mid.x, lo: mid.x - 20, hi: mid.x + 20, steady: true },
        { key: 'z', group: 'PLACE', type: 'LENGTH', value: mid.z, lo: mid.z - 20, hi: mid.z + 20, steady: true },
        { key: 'rotation', group: 'PLACE', type: 'ANGLE', value: turnOf(u), lo: -90, hi: 90, step: 1, snaps: [0, 45, -45, 90, -90].map((value) => ({ value, code: 'RIGHT_ANGLE' as const })), steady: true },
        { key: 'offsetBottom', group: 'PLACE', type: 'LENGTH', value: 0, lo: Math.min(0, 0.2 - height), hi: Math.max(0, y - gradeOf(m)), snaps: [{ value: y - groundAt(m, mid, y + 0.1), code: 'SAME_HEIGHT' }], steady: true },
        { key: 'offsetStart', group: 'SHAPE', type: 'LENGTH', value: 0, lo: SHORTEST_M - L, hi: 20, steady: true },
        { key: 'offsetEnd', group: 'SHAPE', type: 'LENGTH', value: 0, lo: SHORTEST_M - L, hi: 20, steady: true },
      ],
      others: lookParams(m, p.materialId, FRAME_FINISHES),
      handles: [
        { key: 'move', shape: 'MOVE', at: at(mid), axes: [{ param: 'x', axis: { x: 1, y: 0, z: 0 }, lines: { edges: [at3(a, y), at3(b, y)], middle: at3(mid, y) } }, { param: 'z', axis: { x: 0, y: 0, z: 1 }, lines: { edges: [at3(a, y), at3(b, y)], middle: at3(mid, y) } }] },
        { key: 'start', shape: 'SIDE', at: at(a), axes: [{ param: 'offsetStart', axis: at3({ x: -u.x, z: -u.z }, 0), lines: { edges: [at3(a, y)] } }] },
        { key: 'end', shape: 'SIDE', at: at(b), axes: [{ param: 'offsetEnd', axis: at3(u, 0), lines: { edges: [at3(b, y)] } }] },
        { key: 'top', shape: 'TOP', at: at3(mid, y + height), axes: [{ param: 'height', axis: UP }] },
        { key: 'bottom', shape: 'SIDE', at: at3(mid, y), axes: [{ param: 'offsetBottom', axis: DOWN }] },
        // it grows to both its sides
        ...[1, -1].map((k) => ({ key: k > 0 ? 'face' : 'back', shape: 'SIDE' as const, at: at(add2(mid, { x: -u.z, z: u.x }, (k * p.thickness) / 2)), axes: [{ param: 'thickness', axis: at3({ x: -u.z * k, z: u.x * k }, 0), perMetre: 2 }] })),
        { key: 'turn', shape: 'TURN', at: at(mid), axes: [{ param: 'rotation', axis: { x: 0, y: -1, z: 0 } }] },
      ],
      actions: ['REMOVE', 'DUPLICATE'],
      levelId: p.levelId,
    }
  },
  apply(m, id, values) {
    const p = screenOf(m, id)
    if (!p) return refuse('NOT_EDITABLE', id)
    const { u, L, a, b, mid, base, height } = lie(p)
    const turn = 'rotation' in values ? num(values, 'rotation', 0) - turnOf(u) : 0
    const way = turn === 0 ? u : { x: u.x * Math.cos(rad(turn)) - u.z * Math.sin(rad(turn)), z: u.x * Math.sin(rad(turn)) + u.z * Math.cos(rad(turn)) }
    let [from, to] = turn === 0 ? [a, b] : [add2(mid, way, -L / 2), add2(mid, way, L / 2)]
    const by = { x: num(values, 'x', mid.x) - mid.x, z: num(values, 'z', mid.z) - mid.z }
    from = add2(add2(from, by), way, -num(values, 'offsetStart', 0))
    to = add2(add2(to, by), way, num(values, 'offsetEnd', 0))
    if ('length' in values) to = add2(from, way, num(values, 'length', L))
    if (dot2(sub2(to, from), way) < SHORTEST_M - 1e-6) return refuse('TOO_SMALL', id)
    const deeper = num(values, 'offsetBottom', 0)
    const tall = r6(num(values, 'height', height) + deeper)
    if (tall < Math.min(0.1, height)) return refuse('TOO_SMALL', id)
    return settle(paint(put(m, 'wallPanels', between(p, from, to, r6(base - deeper), tall, num(values, 'thickness', p.thickness))), 'wallPanels', [id], values))
  },
  remove: (m, id) => (screenOf(m, id) ? settle(drop(m, 'wallPanels', [id])) : refuse('NOT_EDITABLE', id)),
  duplicate(m, id, at) {
    const p = screenOf(m, id)
    if (!p) return refuse('NOT_EDITABLE', id)
    const { u, L, mid, base, height } = lie(p)
    const next = freshId(m, 'wallPanel', 'screen')
    const c = at ? { x: at.x, z: at.z } : add2(mid, { x: -u.z, z: u.x }, Math.max(1, p.thickness * 3))
    return settle(put(m, 'wallPanels', { ...between(p, add2(c, u, -L / 2), add2(c, u, L / 2), base, height, p.thickness), id: next }), { select: next })
  },
})

/** Along the side of a floor nearest to the finger that runs away from the house: from its back to its front. */
function besideFloor(m: Model, f: Floor, at: Vec2, thickness: number): [Vec2, Vec2] | null {
  const free = freeSides(m, f)
  const front = free.find((s) => !free.some((o) => dot2(o.out, s.out) < -0.999)) ?? null
  const sides = free.filter((s) => !front || Math.abs(dot2(s.out, front.out)) < 0.001)
  const side = sides.sort((p, q) => reachOf(f.outline, p.out) - dot2(at, p.out) - (reachOf(f.outline, q.out) - dot2(at, q.out)))[0]
  if (!side) return null
  const along = front ? front.out : { x: -side.out.z, z: side.out.x }
  const line = add2({ x: 0, z: 0 }, side.out, reachOf(f.outline, side.out) - thickness / 2)
  return [add2(line, along, -reachOf(f.outline, { x: -along.x, z: -along.z })), add2(line, along, reachOf(f.outline, along))]
}

/** A panel laid along another line keeps its own length, which its top and its foot are measured on. */
const sameLength = (p: WallPanel, a: Vec2, b: Vec2): Pick<WallPanel, 'start' | 'end'> => {
  const L = len2(sub2(p.end, p.start))
  const mid = add2(a, sub2(b, a), 0.5)
  const u = unit2(sub2(b, a))
  return { start: add2(mid, u, -L / 2), end: add2(mid, u, L / 2) }
}

/** What stands on a floor goes with it: up and down, and along where it was moved as a whole. */
export function screensFollowed(before: Model, draft: Model): Model {
  let out = draft
  for (const p of draft.wallPanels) {
    if (p.hostId === undefined || !isScreen(draft, p)) continue
    // changed by hand in this very edit, it is where it was put
    if (before.wallPanels.find((x) => x.id === p.id) !== p) continue
    const [was, is] = [floorOf(before, p.hostId), floorOf(draft, p.hostId)]
    if (!was || !is) continue
    const span = (f: Floor, e: Vec2): number => reachOf(f.outline, e) + reachOf(f.outline, { x: -e.x, z: -e.z })
    // made larger at one side it leaves what stands on it alone
    const gone = (e: Vec2): number => (Math.abs(span(is, e) - span(was, e)) < 1e-6 ? reachOf(is.outline, e) - reachOf(was.outline, e) : 0)
    const by = { x: gone({ x: 1, z: 0 }), z: gone({ x: 0, z: 1 }) }
    const y = is.top - was.top
    const pair = paired(before, was, draft, is)
    const turned = pair && askew(pair[0], pair[1]) ? follow(pair[0], pair[1], 0.3) : null
    if (Math.abs(y) < 1e-6 && len2(by) < 1e-6 && !turned) continue
    const up = (list: WallPanel['top']): WallPanel['top'] => list.map((q) => ({ ...q, y: r6(q.y + y) }))
    out = put(out, 'wallPanels', { ...p, ...(turned ? sameLength(p, turned(p.start), turned(p.end)) : { start: add2(p.start, by), end: add2(p.end, by) }), bottom: up(p.bottom), top: up(p.top) })
  }
  return out
}

export const SCREEN_ADDITION: Addition = {
  code: 'SCREEN',
  fits: (m, host) => host === null || floorOf(m, host) !== null || onWallOrPlot(m, host),
  add(m, edit) {
    const level = groundLevel(m)
    if (!level) return refuse('INVALID_MODEL')
    const thickness = num(edit.values, 'thickness', THICK_M)
    const at: Vec2 = { x: edit.at.x, z: edit.at.z }
    const f = edit.host ? floorOf(m, edit.host) : null
    let ends: [Vec2, Vec2] | null = null
    let foot: number
    const x2 = edit.values?.x2
    const z2 = edit.values?.z2
    if (typeof x2 === 'number' && typeof z2 === 'number') {
      ends = [at, { x: x2, z: z2 }]
      foot = f ? f.top : groundAt(m, at, edit.at.y + 0.3)
    } else if (f) {
      ends = besideFloor(m, f, at, thickness)
      foot = f.top
    } else {
      const wall = hostWall(m, edit.host)
      const face = wall ? nearestFace(m, at, edit.at.y, wall) : null
      const reach = num(edit.values, 'length', 1.5)
      if (face) {
        const t = clamp(drawnAlong(m, face, edit.at.y), thickness / 2, face.L - thickness / 2)
        const from = add2(face.wall.start, face.u, t)
        ends = [from, add2(from, face.n, reach)]
        foot = groundAt(m, add2(from, face.n, reach / 2), edit.at.y + 0.2)
      } else {
        const p = drawn(m, at, level.elevation, [{ x: 1, z: 0 }, { x: 0, z: 1 }], reach / 2)
        ends = [add2(p, { x: -1, z: 0 }), add2(p, { x: 1, z: 0 })]
        foot = groundAt(m, p, Math.max(edit.at.y, level.elevation) + 0.3)
      }
    }
    if (!ends || len2(sub2(ends[1], ends[0])) < SHORTEST_M) return refuse('NO_ROOM', edit.host)
    const mid = add2(ends[0], sub2(ends[1], ends[0]), 0.5)
    const over = overhead(m, mid, foot + 0.6, thickness, thickness)
    const height = Math.min(num(edit.values, 'height', HEIGHT_M), over ? over.y - foot : Infinity)
    if (height < 0.3) return refuse('NO_ROOM', edit.host)
    const id = freshId(m, 'wallPanel', 'screen')
    // it is finished as the house is where it stands
    const like = m.wallPanels.find((p) => p.role === 'GABLE_FRAME')?.materialId ?? m.walls.find((w) => w.kind === 'EXTERIOR')?.materialId
    const look = like ? { model: m, id: like } : materialFor(m, undefined, { colour: '#e8e4dc', finish: 'RENDER' })
    const holder = f?.o.levelId ?? level.id
    const bare = { id, levelId: holder, role: 'SCREEN', materialId: look.id, ...(f && edit.host ? { hostId: edit.host } : {}), evidence: { status: 'USER_CONFIRMED' } } as unknown as WallPanel
    return settle(put(look.model, 'wallPanels', between(bare, ends[0], ends[1], foot - elevationOf(m, holder), height, thickness)), { select: id })
  },
}
