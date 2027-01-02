/**
 * What carries and what is hung: columns, beams and canopies. A column reaches what is over it and keeps reaching it
 * wherever it is put; a beam takes its columns along; a canopy is a plate on the wall, with columns when it has any.
 */
import { BAND_IS_BEAM_M, beamCoping, beamsAlong, COPING_SHEET_M, type LinearSolid, type Platform, type Vec2, type Wall } from '@buildapp/model'
import type { Addition, EditResult, KindEditor, Refusal } from './editor.js'
import { carries, flat, footAt, footOf, groundAt, headAt, headOf, isColumn, isLevel, isUpright, membersHit, overColumn, overhead, reachAgain, spreadOf, stanceOf, standing, withoutMembers, type Member, type Stance } from './carried.js'
import { endsOnCuts, facesAt, fitsAhead, fitted, type Face } from './fitting.js'
import { floorOf, freeSides, inside, outlineFrom, reachOf, refloor, sideControls, solidAt, type Floor } from './floors.js'
import { against, carryUnder, drawnAlong, dropFloor, groundLevel, hostWall, isDormerPart, nearestFace, onWallOrPlot, openingNear } from './ground.js'
import { freshId } from './ids.js'
import { joined, jointOf, jointsFor, postOf, unjoined } from './joints.js'
import { covers } from './roof-carry.js'
import { recope } from './roofs.js'
import { wallNormal } from './roof-net.js'
import { clearAround } from './snapping.js'
import { DOWN, add2, at3, boxLines, clamp, dot2, drawn, editorOf, elevationOf, len2, lookParams, materialFor, num, paint, put, r6, refuse, settle, sub2, unit2, type Finish, type HandleSpec, type Model, type NumberSpec, type Snap } from './roof-kit.js'

const UP = { x: 0, y: 1, z: 0 }
const COLUMN_FINISHES: readonly Finish[] = ['RENDER', 'CONCRETE', 'STONE', 'BRICK', 'TIMBER_VERTICAL', 'METAL']
const BEAM_FINISHES: readonly Finish[] = ['TIMBER_HORIZONTAL', 'TIMBER_VERTICAL', 'RENDER', 'CONCRETE', 'METAL']
const CANOPY_FINISHES: readonly Finish[] = ['METAL', 'RENDER', 'CONCRETE', 'TIMBER_HORIZONTAL', 'TIMBER_VERTICAL']
/** Leaning further than this it is no column any more. */
const LEAN_MOST_DEG = 40
const DEG = 180 / Math.PI
const leanDeg = (perMetre: number): number => r6(Math.atan(perMetre) * DEG)
/** How far the middle of a column stands in from the edge of what it carries. */
const INSET = 0.15

const framed = (m: Model): Set<string> => new Set(m.assemblies.flatMap((a) => (a.kind === 'PERGOLA' ? [...a.postIds, ...a.primaryBeamIds, ...a.secondaryBeamIds] : [])))
const settled = (before: Model, draft: Model, ids: readonly string[], more: { select?: string } = {}): EditResult => {
  const hit = membersHit(before, draft, ids)
  return hit ? { ok: false, refusal: hit } : settle(draft, more)
}

// ---------------------------------------------------------------------------
// Columns
// ---------------------------------------------------------------------------

/** Half way between two others in its row, as far on as the last two are apart, across from another under the same slab, in the slab's middle. */
function lines(m: Model, s: Member, axis: 'x' | 'z'): Snap[] {
  const across = axis === 'x' ? 'z' : 'x'
  const row = m.linearSolids.filter((o) => o.id !== s.id && (isUpright(o) || isColumn(o)) && Math.abs(footAt(o)[across] - footAt(s)[across]) < 0.1).map((o) => ({ id: o.id, at: footAt(o)[axis] })).sort((a, b) => a.at - b.at)
  const out: Snap[] = []
  const c = carries(m, s)
  const f = c ? floorOf(m, c.id) : null
  const [lo, hi] = f ? [-reachOf(f.outline, axis === 'x' ? { x: -1, z: 0 } : { x: 0, z: -1 }), reachOf(f.outline, axis === 'x' ? { x: 1, z: 0 } : { x: 0, z: 1 })] : [0, 0]
  // between two of the row, and between one of them and the slab's edge
  const stops = f ? [{ id: f.o.id, at: lo + s[axis === 'x' ? 'width' : 'depth'] / 2 }, ...row, { id: f.o.id, at: hi - s[axis === 'x' ? 'width' : 'depth'] / 2 }] : row
  stops.slice(1).forEach((b, i) => out.push({ value: (b.at + stops[i].at) / 2, code: 'EQUAL_SPACING', target: b.id }))
  row.slice(1).forEach((b, i) => out.push({ value: 2 * b.at - row[i].at, code: 'EQUAL_SPACING', target: b.id }, { value: 2 * row[i].at - b.at, code: 'EQUAL_SPACING', target: row[i].id }))
  if (f) out.push({ value: (lo + hi) / 2, code: 'SYMMETRIC', target: f.o.id }, ...row.map((o): Snap => ({ value: lo + hi - o.at, code: 'SYMMETRIC', target: o.id })))
  return out
}

/** The column put at [p] with the section and height asked for, or why it cannot stand there. */
function replaced(m: Model, s: Member, p: Vec2, section: { width: number; depth: number }, height?: number, stance: Stance = stanceOf(s)): Member | Refusal {
  const was = carries(m, s)
  const [foot0, head0] = [footOf(s), headOf(s)]
  const onFloor = Math.abs(groundAt(m, footAt(s), head0 - 0.3) - foot0) < 0.03
  const foot = onFloor ? groundAt(m, p, head0 - 0.3) : foot0
  const as = { ...s, ...section }
  const over = overColumn(m, as, p, foot, stance)
  if (height !== undefined) {
    const top = foot + height
    if (over && Math.abs(over.y - top) < 0.03) return standing(as, p, foot, over, stance)
    if (over && top > over.y) return { code: 'OVERLAPS', target: over.id, limit: r6(over.y - foot) }
    return standing(as, p, foot, top, stance)
  }
  if (was) return over && Math.abs(over.y - was.y) < 1.2 ? standing(as, p, foot, over, stance) : { code: 'OUTSIDE_HOST', target: was.id }
  return over && head0 > over.y ? { code: 'OVERLAPS', target: over.id } : standing(as, p, foot, head0, stance)
}

/** The four sides of a column, each to be drawn out by itself: along its own width and depth, called by the way they look most. */
function columnSides(s: Member, turn: number): Array<{ key: string; out: Vec2; of: 'width' | 'depth'; size: number }> {
  const u = { x: Math.cos(turn / DEG), z: Math.sin(turn / DEG) }
  const byX = Math.abs(u.x) >= Math.abs(u.z) - 1e-6
  return ([['width', u], ['depth', { x: -u.z, z: u.x }]] as const).flatMap(([of, a]) => [1, -1].map((k) => {
    const out = { x: a.x * k, z: a.z * k }
    const along = (of === 'width') === byX ? 'X' : 'Z'
    return { key: `edge${(along === 'X' ? out.x : out.z) > 0 ? 'Max' : 'Min'}${along}`, out, of, size: s[of] }
  }))
}

export const COLUMN_EDITOR = editorOf({
  takes: (m, id) => m.linearSolids.some((s) => s.id === id && isColumn(s)) && !framed(m).has(id),
  describe(m, id) {
    const s = m.linearSolids.find((x) => x.id === id)
    if (!s) return null
    const p = footAt(s)
    const q = headAt(s)
    const stance = stanceOf(s)
    const [foot, head] = [footOf(s), headOf(s)]
    const over = overColumn(m, s, p, foot, stance)
    const { w, d } = spreadOf(s, stance.turn)
    const half = at3(add2(p, sub2(q, p), 0.5), (foot + head) / 2)
    const upright: Snap[] = [{ value: 0, code: 'RIGHT_ANGLE' }]
    const top = over ? over.y - foot : Math.max(6, head - foot)
    const thicker = columnSides(s, stance.turn)
    const box = { minX: p.x - w / 2, maxX: p.x + w / 2, minZ: p.z - d / 2, maxZ: p.z + d / 2 }
    const sides = boxLines(box, foot)
    // what its head is joined to, or carries; what else beside it there is to join it to
    const joint = jointOf(m, s)
    const joints = [...new Set([...(joint && !joint.beside ? [joint.kind] : ['FREE' as const]), ...(joint ? [joint.kind] : []), ...jointsFor(m, s)])]
    return {
      kind: 'COLUMN',
      name: s.name ?? null,
      numbers: [
        { key: 'width', group: 'SIZE', type: 'LENGTH', value: s.width, lo: Math.min(s.width, 0.08), hi: Math.max(s.width, 1), step: 0.01 },
        { key: 'depth', group: 'SIZE', type: 'LENGTH', value: s.depth, lo: Math.min(s.depth, 0.08), hi: Math.max(s.depth, 1), step: 0.01 },
        { key: 'height', group: 'SIZE', type: 'LENGTH', value: head - foot, lo: Math.min(head - foot, 0.4), hi: Math.max(head - foot, top), snaps: [...(over ? [{ value: over.y - foot, code: 'SAME_HEIGHT' as const, target: over.id }] : []), ...m.linearSolids.filter((o) => o.id !== s.id && isColumn(o)).map((o): Snap => ({ value: headOf(o) - foot, code: 'SAME_HEIGHT', target: o.id }))] },
        ...thicker.map((t) => ({ key: t.key, group: 'PLACE' as const, type: 'LENGTH' as const, value: 0, lo: Math.min(0, 0.08 - t.size), hi: Math.max(0, 1 - t.size), step: 0.01 })),
        { key: 'x', group: 'PLACE', type: 'LENGTH', value: p.x, lo: p.x - 10, hi: p.x + 10, snaps: lines(m, s, 'x') },
        { key: 'z', group: 'PLACE', type: 'LENGTH', value: p.z, lo: p.z - 10, hi: p.z + 10, snaps: lines(m, s, 'z') },
        { key: 'rotation', group: 'PLACE', type: 'ANGLE', value: stance.turn, lo: -90, hi: 90, step: 1, snaps: [0, 45, -45, 90, -90].map((value) => ({ value, code: 'RIGHT_ANGLE' as const })), steady: true },
        { key: 'leanX', group: 'SHAPE', type: 'ANGLE', value: leanDeg(stance.lean.x), lo: -LEAN_MOST_DEG, hi: LEAN_MOST_DEG, step: 1, snaps: upright },
        { key: 'leanZ', group: 'SHAPE', type: 'ANGLE', value: leanDeg(stance.lean.z), lo: -LEAN_MOST_DEG, hi: LEAN_MOST_DEG, step: 1, snaps: upright },
      ],
      others: [...(joints.length > 1 ? [{ key: 'joint', group: 'SHAPE' as const, type: 'CHOICE' as const, value: joint?.kind ?? 'FREE', options: joints }] : []), ...lookParams(m, s.materialId, COLUMN_FINISHES)],
      handles: [
        { key: 'move', shape: 'MOVE', at: at3(p, foot + Math.min(1, (head - foot) / 2)), axes: [{ param: 'x', axis: { x: 1, y: 0, z: 0 }, lines: sides.x }, { param: 'z', axis: { x: 0, y: 0, z: 1 }, lines: sides.z }] },
        { key: 'top', shape: 'TOP', at: at3(q, head), axes: [{ param: 'height', axis: UP, lines: { edges: [at3(q, head)] } }] },
        ...thicker.map((t): HandleSpec => { const at = at3(add2(flat(half), t.out, t.size / 2), half.y); return { key: t.key, shape: 'SIDE', at, axes: [{ param: t.key, axis: at3(t.out, 0), lines: { edges: [at] } }] } }),
        { key: 'turn', shape: 'TURN', at: half, axes: [{ param: 'rotation', axis: { x: 0, y: -1, z: 0 } }] },
        // its head taken hold of: the foot stays where it is
        { key: 'head', shape: 'CORNER', at: at3(q, head), axes: [{ param: 'leanX', axis: { x: 1, y: 0, z: 0 }, perMetre: DEG / (head - foot) }, { param: 'leanZ', axis: { x: 0, y: 0, z: 1 }, perMetre: DEG / (head - foot) }] },
      ],
      levelId: s.levelId,
      tapes: { clear: clearAround(m, s.levelId, box, new Set([s.id])), moves: [{ param: 'x', axis: { x: 1, z: 0 } }, { param: 'z', axis: { x: 0, z: 1 } }] },
      actions: ['REMOVE', 'DUPLICATE'],
      additions: ['BEAM', 'COLUMN'],
    }
  },
  apply(m, id, values) {
    const s = m.linearSolids.find((x) => x.id === id)
    if (!s) return refuse('NOT_EDITABLE', id)
    const [foot, was] = [footAt(s), stanceOf(s)]
    const tilt = (key: string, now: number): number => (key in values ? Math.tan(num(values, key, 0) / DEG) : now)
    const stance = { turn: num(values, 'rotation', was.turn), lean: { x: tilt('leanX', was.lean.x), z: tilt('leanZ', was.lean.z) } }
    if (Math.hypot(stance.lean.x, stance.lean.z) > Math.tan(LEAN_MOST_DEG / DEG) + 1e-6) return refuse('OUT_OF_RANGE', id)
    const had = jointOf(m, s)
    // thicker on one side only: the one across from it stays
    const section = { width: num(values, 'width', s.width), depth: num(values, 'depth', s.depth) }
    let stands: Vec2 = { x: num(values, 'x', foot.x), z: num(values, 'z', foot.z) }
    for (const t of columnSides(s, was.turn)) {
      const more = num(values, t.key, 0)
      section[t.of] = r6(section[t.of] + more)
      stands = add2(stands, t.out, more / 2)
    }
    if (Math.min(section.width, section.depth) < Math.min(0.06, s.width, s.depth)) return refuse('TOO_SMALL', id)
    const next = replaced(unjoined(m, id), s, stands, section, typeof values.height === 'number' ? values.height : undefined, stance)
    if ('code' in next) return { ok: false, refusal: next }
    // told what it is: one that leans is no longer a column by its look alone
    const told = isUpright(next) || next.role ? next : { ...next, role: 'COLUMN' as const }
    const out = put(m, 'linearSolids', told)
    const asked = values.joint
    // a height of its own is a head joined to nothing; else what it was joined to beside it, it is joined to where it now stands
    const wanted = typeof asked === 'string' ? (asked === 'FREE' ? null : (e: { kind: string }) => e.kind === asked) : had?.beside && !('height' in values) ? (e: { id: string }) => e.id === had.id : null
    const got = wanted && joined(out, told, wanted)
    if (got) return settled(m, paint(got.model, 'linearSolids', got.ids.filter((x) => got.model.linearSolids.find((o) => o.id === x)?.materialId === s.materialId), values), got.ids)
    return typeof asked === 'string' && wanted ? refuse('NO_ROOM', id) : settled(m, paint(unjoined(out, id), 'linearSolids', [id], values), [id])
  },
  remove: (m, id) => settle(withoutMembers(unjoined(m, id), [id])),
  duplicate(m, id, at) {
    const s = m.linearSolids.find((x) => x.id === id)
    if (!s) return refuse('NOT_EDITABLE', id)
    const p = footAt(s)
    const next = freshId(m, 'linearSolid', 'column')
    const spots = at ? [{ x: at.x, z: at.z }] : [2, 1.5, 1, 0.6].flatMap((d) => [{ x: p.x + d, z: p.z }, { x: p.x - d, z: p.z }, { x: p.x, z: p.z + d }, { x: p.x, z: p.z - d }])
    for (const q of spots) {
      const c = replaced(m, s, q, { width: s.width, depth: s.depth })
      if ('code' in c || m.linearSolids.some((o) => (isUpright(o) || isColumn(o)) && Math.hypot(footAt(o).x - q.x, footAt(o).z - q.z) < (o.width + s.width) / 2 + 0.05)) continue
      const done = settled(m, supported(put(m, 'linearSolids', { ...c, id: next }), id, next), [next], { select: next })
      if (done.ok) return done
    }
    return refuse('NO_ROOM', id)
  },
})

/** The piece that fills the bend at a post's head is the post: whoever taps it has the post in hand. */
export const JOINT_EDITOR: KindEditor = {
  takes: (m, id) => postOf(m, id) !== null,
  sheet: (m, id) => { const p = postOf(m, id); return p ? COLUMN_EDITOR.sheet(m, p) : null },
  set: (m, id, values) => { const p = postOf(m, id); return p ? COLUMN_EDITOR.set(m, p, values) : refuse('NOT_EDITABLE', id) },
  remove: (m, id) => { const p = postOf(m, id); return (p && COLUMN_EDITOR.remove?.(m, p)) || refuse('NOT_EDITABLE', id) },
}

/** [next] named wherever [like] is named as a support. */
const supported = (m: Model, like: string, next: string): Model => ({ ...m, assemblies: m.assemblies.map((a) => ('supportIds' in a && a.supportIds.includes(like) ? { ...a, supportIds: [...a.supportIds, next] } : a)) })

/** The place under the thing pointed at where a column carries it: at its free edge, a hand's width in, outside the walls. */
function underEdge(outline: readonly Vec2[], at: Vec2, free: (p: Vec2) => boolean): Vec2 | null {
  const n = outline.length
  const turn = Math.sign(outline.reduce((s, p, i) => s + p.x * outline[(i + 1) % n].z - outline[(i + 1) % n].x * p.z, 0)) || 1
  const spots: Vec2[] = []
  for (let i = 0; i < n; i++) {
    const [a, b] = [outline[i], outline[(i + 1) % n]]
    const L = len2(sub2(b, a))
    if (L < 2 * INSET + 0.05) continue
    const u = unit2(sub2(b, a))
    const inward = turn > 0 ? { x: -u.z, z: u.x } : { x: u.z, z: -u.x }
    const t = clamp(dot2(sub2(at, a), u), INSET, L - INSET)
    for (const k of [t, INSET, L - INSET, L / 2]) spots.push(add2(add2(a, u, k), inward, INSET))
  }
  return spots.filter(free).sort((p, q) => len2(sub2(p, at)) - len2(sub2(q, at)))[0] ?? null
}

const columnLook = (m: Model): { model: Model; id: string; width: number; depth: number } => {
  const like = m.linearSolids.find((s) => isColumn(s))
  if (like?.materialId) return { model: m, id: like.materialId, width: like.width, depth: like.depth }
  return { ...materialFor(m, undefined, { colour: '#d9d5cc', finish: 'RENDER' }), width: 0.2, depth: 0.2 }
}

export const COLUMN_ADDITION: Addition = {
  code: 'COLUMN',
  fits: (m, host) =>
    host === null ||
    floorOf(m, host) !== null ||
    covers(m).some((c) => c.id === host) ||
    m.assemblies.some((a) => a.id === host && (a.kind === 'ROOF' || a.kind === 'CANOPY')) ||
    m.linearSolids.some((s) => s.id === host && (isColumn(s) || isLevel(s)) && !framed(m).has(s.id)) ||
    (hostWall(m, host) !== null && !isDormerPart(m, hostWall(m, host))),
  add(m, edit) {
    const level = groundLevel(m)
    if (!level) return refuse('INVALID_MODEL')
    const look = columnLook(m)
    const width = num(edit.values, 'width', look.width)
    const depth = num(edit.values, 'depth', look.depth)
    const at: Vec2 = { x: edit.at.x, z: edit.at.z }
    const group = m.assemblies.find((a) => a.id === edit.host)
    const host = group?.kind === 'CANOPY' ? group.slabId : edit.host
    const f = host ? floorOf(m, host) : null
    const beam = m.linearSolids.find((s) => s.id === host && isLevel(s) && !isUpright(s))
    const over = covers(m).filter((c) => c.id === host || (group?.kind === 'ROOF' && group.planeIds.includes(c.id)))
    const carried: ReadonlyArray<readonly Vec2[]> = f && f.top - f.o.thickness > 1.5 ? [f.outline] : over.map((c) => c.outline)
    const clear = (p: Vec2): boolean => {
      const foot = groundAt(m, p, edit.at.y + 0.2)
      const corners = [-1, 1].flatMap((i) => [-1, 1].map((k) => ({ x: p.x + (i * width) / 2, z: p.z + (k * depth) / 2 })))
      return !corners.some((q) => solidAt(m, q, foot + 0.1) ?? solidAt(m, q, foot + 1.5)) && !m.linearSolids.some((o) => isUpright(o) && Math.hypot(o.start.x - p.x, o.start.z - p.z) < width)
    }
    // where it is to stand on the ground it goes to the line it nearly is on
    let p: Vec2 | null = carried.length > 0 || beam ? at : drawn(m, at, level.elevation, [{ x: 1, z: 0 }, { x: 0, z: 1 }], width / 2)
    if (carried.length > 0) p = carried.flatMap((o) => underEdge(o, at, clear) ?? []).sort((a, b) => len2(sub2(a, at)) - len2(sub2(b, at)))[0] ?? null
    else if (beam) {
      const u = unit2(sub2(flat(beam.end), flat(beam.start)))
      const L = len2(sub2(flat(beam.end), flat(beam.start)))
      const t = clamp(dot2(sub2(at, flat(beam.start)), u), Math.min(width / 2, L / 2), Math.max(L - width / 2, L / 2))
      p = [t, width / 2, L - width / 2, L / 2].map((k) => add2(flat(beam.start), u, k)).find(clear) ?? null
    } else {
      const wall = hostWall(m, host)
      const face = wall ? nearestFace(m, at, level.elevation + 0.5, wall) : null
      if (face) p = add2(at, face.n, Math.max(0, Math.max(width, depth) / 2 + 0.05 - face.out))
      else if (host && m.linearSolids.some((s) => s.id === host && isColumn(s))) return COLUMN_EDITOR.duplicate?.(m, host) ?? refuse('NOT_EDITABLE', host)
      if (p && !clear(p)) p = null
    }
    if (!p) return refuse('NO_ROOM', edit.host)
    // the finger pointed at what the column is to carry, or at the ground under it
    const foot = groundAt(m, p, carried.length > 0 || beam ? edit.at.y - 0.2 : Math.max(edit.at.y, level.elevation) + 0.3)
    const above = overhead(m, p, foot + 0.6, width, depth)
    const id = freshId(m, 'linearSolid', 'column')
    const bare: LinearSolid = { id, levelId: level.id, role: 'COLUMN', start: at3(p, foot), end: at3(p, foot + 2.5), width, depth, materialId: look.id, ...(f ? { hostId: f.o.id } : {}) }
    const asked = edit.values?.height
    const c = standing(bare, p, foot, typeof asked === 'number' && (!above || foot + asked < above.y) ? foot + asked : (above ?? foot + 2.5))
    let out = put(look.model, 'linearSolids', c)
    if (f) out = { ...out, assemblies: out.assemblies.map((a) => (('platformId' in a && a.platformId === f.o.id) || ('slabId' in a && a.slabId === f.o.id) ? { ...a, supportIds: [...a.supportIds, id] } : a)) as Model['assemblies'] }
    return settled(m, out, [id], { select: id })
  },
}

// ---------------------------------------------------------------------------
// Beams and other single members
// ---------------------------------------------------------------------------

const TRIMS: ReadonlySet<string> = new Set(['COPING', 'FASCIA', 'VERGE_BOARD'])
const isBeam = (m: Model, s: Member): boolean => postOf(m, s.id) === null && !isUpright(s) && !isColumn(s) && !TRIMS.has(s.role ?? '') && !framed(m).has(s.id)

/** Which way a level member runs, seen from above, −90 < a <= 90. */
const headingOf = (s: Member): number => {
  const a = Math.atan2(s.end.z - s.start.z, s.end.x - s.start.x) * DEG
  return r6(a > 90 + 1e-9 ? a - 180 : a <= -90 + 1e-9 ? a + 180 : a)
}

/** Whether a level member runs rather along x than along z: its ends are then called by x, and its long sides by z. */
const runsByX = (u: Vec2): boolean => Math.abs(u.x) >= Math.abs(u.z) - 1e-6
const sideName = (o: Vec2, byX: boolean): string => (byX ? (o.x > 0 ? 'edgeMaxX' : 'edgeMinX') : o.z > 0 ? 'edgeMaxZ' : 'edgeMinZ')

/** The long sides of a beam, each to be drawn out by itself: which way each faces, and what it is called, by the way it looks most. */
function sidesOf(s: Member): Array<{ key: string; out: Vec2 }> {
  const u = unit2(sub2(flat(s.end), flat(s.start)))
  return [{ x: u.z, z: -u.x }, { x: -u.z, z: u.x }].map((out) => ({ key: sideName(out, !runsByX(u)), out }))
}

/** The sheet metal over every beam that is another in [after] than in [before], laid again. */
export function metalFollowed(before: Model, after: Model): Model {
  const was = new Map(before.linearSolids.map((s) => [s.id, s]))
  const ids = [...new Set(before.linearSolids.flatMap((s) => (s.role === 'COPING' && s.hostId !== undefined && was.get(s.hostId)?.role === 'BEAM' ? [s.hostId] : [])))]
  const other = ids.filter((id) => { const now = after.linearSolids.find((s) => s.id === id); return now !== was.get(id) && JSON.stringify(now) !== JSON.stringify(was.get(id)) })
  if (other.length === 0) return after
  const laid = metalFollows(before, after, other)
  return JSON.stringify(laid.linearSolids) === JSON.stringify(after.linearSolids) ? after : laid
}

/** The sheet metal over the beams [ids] laid again on them as they lie now, and on the flat roofs they close or closed. */
function metalFollows(before: Model, draft: Model, ids: readonly string[]): Model {
  const metal = before.linearSolids.filter((s) => s.role === 'COPING' && s.hostId !== undefined && ids.includes(s.hostId))
  if (metal.length === 0) return draft
  let out = { ...draft, linearSolids: draft.linearSolids.filter((s) => !metal.some((x) => x.id === s.id)) }
  for (const id of ids) {
    const own = metal.filter((s) => s.hostId === id)
    const now = out.linearSolids.find((s) => s.id === id)
    if (!now || own.length === 0) continue
    const skirt = own.find((s) => !s.id.endsWith('coping-cap'))
    out = put(out, 'linearSolids', ...beamCoping(out, now, own[0].materialId, skirt ? skirt.width - COPING_SHEET_M.rise : undefined))
  }
  const closed = before.roofs.filter((r) => r.kind === 'FLAT' && [before, draft].some((m) => beamsAlong(m, r.id).some((s) => ids.includes(s.id)))).map((r) => r.id)
  return recope(before, out, closed)
}

/** The headings that lay [s] along a side near it that stands aslant, or square to one. */
function lies(m: Model, s: Member): Snap[] {
  const [a, b] = [flat(s.start), flat(s.end)]
  const near = (f: Face): boolean => [a, b, add2(a, sub2(b, a), 0.5)].some((p) => { const v = sub2(f.b, f.a); const k = clamp(dot2(sub2(p, f.a), v) / dot2(v, v), 0, 1); return len2(sub2(add2(f.a, v, k), p)) < 2.5 })
  const out = new Map<number, Snap>()
  for (const f of facesAt(m, s.start.y - s.width / 2, s.start.y + s.width / 2, new Set([s.id])).filter(near)) for (const turn of [0, 90]) {
    let value = Math.atan2(f.b.z - f.a.z, f.b.x - f.a.x) * DEG + turn
    while (value > 90) value -= 180
    while (value <= -90) value += 180
    value = Math.round(value * 1000) / 1000
    if (Math.abs(value / 45 - Math.round(value / 45)) > 0.002 && !out.has(value)) out.set(value, { value, code: f.code, target: f.id, line: [at3(f.a, s.start.y), at3(f.b, s.start.y)] })
  }
  return [...out.values()]
}

type End = { key: string; at: 'start' | 'end'; out: Vec2 }
/** The two ends of a level member and what their numbers are called. */
function endsOf(s: Member): End[] {
  const u = unit2(sub2(flat(s.end), flat(s.start)))
  const back = { x: -u.x, z: -u.z }
  const byX = runsByX(u)
  return [{ key: sideName(back, byX), at: 'start', out: back }, { key: sideName(u, byX), at: 'end', out: u }]
}

const under = (m: Model, id: string): Member[] => m.linearSolids.filter((s) => isColumn(s) && !framed(m).has(s.id) && carries(m, s)?.id === id)

export const BEAM_EDITOR = editorOf({
  takes: (m, id) => m.linearSolids.some((s) => s.id === id && isBeam(m, s)),
  describe(m, id) {
    const s = m.linearSolids.find((x) => x.id === id)
    if (!s) return null
    const mid = add2(flat(s.start), sub2(flat(s.end), flat(s.start)), 0.5)
    const y = (s.start.y + s.end.y) / 2
    const L = Math.hypot(s.end.x - s.start.x, s.end.y - s.start.y, s.end.z - s.start.z)
    const numbers: NumberSpec[] = []
    const handles: HandleSpec[] = []
    if (isLevel(s)) numbers.push({ key: 'length', group: 'SIZE', type: 'LENGTH', value: L, lo: Math.min(L, 0.3), hi: Math.max(L, 12) })
    if (isLevel(s)) for (const e of endsOf(s)) {
      const on = fitsAhead(m, s, e.at)
      numbers.push({ key: e.key, group: 'SIZE', type: 'LENGTH', value: L, lo: Math.min(L, 0.3), hi: Math.max(L, 12), snaps: [...(on && on.by > 1e-4 ? [{ value: L + on.by, code: on.face.code, target: on.face.id, line: on.line } satisfies Snap] : []), ...m.linearSolids.filter((o) => isBeam(m, o) && o.id !== id).map((o): Snap => ({ value: Math.hypot(o.end.x - o.start.x, o.end.z - o.start.z), code: 'SAME_SIZE', target: o.id }))] })
      handles.push({ key: e.key, shape: 'SIDE', at: s[e.at], axes: [{ param: e.key, axis: at3(e.out, 0), lines: { edges: [s[e.at]] } }] })
    }
    const thin = s.depth < BAND_IS_BEAM_M
    for (const e of sidesOf(s)) {
      const at = at3(add2(mid, e.out, s.depth / 2), y)
      numbers.push({ key: e.key, group: 'SIZE', type: 'LENGTH', value: s.depth, lo: Math.min(s.depth, thin ? 0.04 : 0.1), hi: Math.max(s.depth, 2.5), ...(thin ? { step: 0.01 } : {}) })
      handles.push({ key: e.key, shape: 'SIDE', at, axes: [{ param: e.key, axis: at3(e.out, 0), lines: { edges: [at] } }] })
    }
    numbers.push(
      { key: 'height', group: 'SIZE', type: 'LENGTH', value: s.width, lo: Math.min(s.width, 0.04), hi: Math.max(s.width, 1.2), step: 0.01 },
      { key: 'depth', group: 'SIZE', type: 'LENGTH', value: s.depth, lo: Math.min(s.depth, 0.04), hi: Math.max(s.depth, 2.5), step: 0.01 },
      // higher on one side only: the other stays where it is
      ...(['offsetTop', 'offsetBottom'] as const).map((key) => ({ key, group: 'PLACE' as const, type: 'LENGTH' as const, value: 0, lo: Math.min(0, 0.04 - s.width), hi: Math.max(0, 1.2 - s.width), step: 0.01 })),
      { key: 'elevation', group: 'PLACE', type: 'LENGTH', value: y, lo: y - 4, hi: y + 4 },
      { key: 'x', group: 'PLACE', type: 'LENGTH', value: mid.x, lo: mid.x - 10, hi: mid.x + 10 },
      { key: 'z', group: 'PLACE', type: 'LENGTH', value: mid.z, lo: mid.z - 10, hi: mid.z + 10 },
    )
    if (isLevel(s)) {
      numbers.push({ key: 'rotation', group: 'PLACE', type: 'ANGLE', value: headingOf(s), lo: -90, hi: 90, step: 1, snaps: [...[0, 45, -45, 90, -90].map((value) => ({ value, code: 'RIGHT_ANGLE' as const })), ...lies(m, s)] })
      handles.push({ key: 'turn', shape: 'TURN', at: at3(mid, y), axes: [{ param: 'rotation', axis: { x: 0, y: -1, z: 0 } }] })
    }
    const side = unit2(sub2(flat(s.end), flat(s.start)))
    const half = { x: (Math.abs(side.x) * L + Math.abs(side.z) * s.depth) / 2, z: (Math.abs(side.z) * L + Math.abs(side.x) * s.depth) / 2 }
    const sides = boxLines({ minX: mid.x - half.x, maxX: mid.x + half.x, minZ: mid.z - half.z, maxZ: mid.z + half.z }, y)
    handles.push({ key: 'move', shape: 'MOVE', at: at3(mid, y), axes: [{ param: 'x', axis: { x: 1, y: 0, z: 0 }, lines: sides.x }, { param: 'z', axis: { x: 0, y: 0, z: 1 }, lines: sides.z }] })
    handles.push({ key: 'top', shape: 'TOP', at: at3(mid, y + s.width / 2), axes: [{ param: 'elevation', axis: UP, lines: { edges: [at3(mid, y + s.width / 2), at3(mid, y - s.width / 2)] } }] })
    for (const [key, k] of [['offsetTop', 1], ['offsetBottom', -1]] as const) {
      const at = at3(mid, y + (k * s.width) / 2)
      handles.push({ key, shape: 'SIDE', at, axes: [{ param: key, axis: { x: 0, y: k, z: 0 }, lines: { edges: [at] } }] })
    }
    return { kind: 'BEAM', name: s.name ?? null, numbers, others: lookParams(m, s.materialId, BEAM_FINISHES), handles, actions: ['REMOVE'], additions: isLevel(s) ? ['COLUMN'] : [], levelId: s.levelId, skip: under(m, id).map((c) => c.id) }
  },
  apply(m, id, values) {
    const s = m.linearSolids.find((x) => x.id === id)
    if (!s) return refuse('NOT_EDITABLE', id)
    const mid = add2(flat(s.start), sub2(flat(s.end), flat(s.start)), 0.5)
    const by = { x: num(values, 'x', mid.x) - mid.x, z: num(values, 'z', mid.z) - mid.z }
    const [over, below] = [num(values, 'offsetTop', 0), num(values, 'offsetBottom', 0)]
    const dy = num(values, 'elevation', (s.start.y + s.end.y) / 2) - (s.start.y + s.end.y) / 2 + (over - below) / 2
    const L = len2(sub2(flat(s.end), flat(s.start)))
    const next: Member = { ...s, width: r6(num(values, 'height', s.width) + over + below), depth: num(values, 'depth', s.depth), start: { ...s.start }, end: { ...s.end } }
    if (next.width < Math.min(0.03, s.width)) return refuse('TOO_SMALL', id)
    // told only how long it is, it goes on at its end
    if (isLevel(s)) for (const e of endsOf(s)) if (e.key in values || (e.at === 'end' && 'length' in values)) {
      next[e.at] = at3(add2(flat(s[e.at]), e.out, num(values, e.key in values ? e.key : 'length', L) - L), s[e.at].y)
      // drawn to another length its end is square again until it comes to something
      delete next[e.at === 'end' ? 'endCut' : 'startCut']
    }
    // made deeper to one side only, the side it is cut along stays where it is
    const slid = { ...by }
    for (const e of sidesOf(s)) if (e.key in values) {
      const more = num(values, e.key, s.depth) - s.depth
      next.depth = r6(next.depth + more)
      by.x += (e.out.x * more) / 2
      by.z += (e.out.z * more) / 2
    }
    const moved = (p: LinearSolid['start']): LinearSolid['start'] => ({ x: r6(p.x + by.x), y: r6(p.y + dy), z: r6(p.z + by.z) })
    next.start = moved(next.start)
    next.end = moved(next.end)
    const cut = (c: NonNullable<LinearSolid['startCut']>): NonNullable<LinearSolid['startCut']> => ({ ...c, point: { x: r6(c.point.x + slid.x), y: r6(c.point.y + dy), z: r6(c.point.z + slid.z) } })
    if (next.startCut) next.startCut = cut(next.startCut)
    if (next.endCut) next.endCut = cut(next.endCut)
    const turned = 'rotation' in values && isLevel(s) ? num(values, 'rotation', 0) - headingOf(s) : 0
    const [cos, sin] = [Math.cos(turned / DEG), Math.sin(turned / DEG)]
    const about = add2(flat(next.start), sub2(flat(next.end), flat(next.start)), 0.5)
    const round = (p: LinearSolid['start']): LinearSolid['start'] => (turned === 0 ? p : { x: r6(about.x + (p.x - about.x) * cos - (p.z - about.z) * sin), y: p.y, z: r6(about.z + (p.x - about.x) * sin + (p.z - about.z) * cos) })
    if (turned !== 0) {
      next.start = round(next.start)
      next.end = round(next.end)
      delete next.startCut
      delete next.endCut
    }
    const held = under(m, id)
    // its columns go along with it, and round with it
    const along = (c: Member): Member => {
      const was = stanceOf(c)
      const foot = round({ x: footAt(c).x + by.x, y: 0, z: footAt(c).z + by.z })
      return standing(c, flat(foot), footOf(c), headOf(c), { turn: was.turn + turned, lean: { x: was.lean.x * cos - was.lean.z * sin, z: was.lean.x * sin + was.lean.z * cos } })
    }
    const placed = ['x', 'z', 'rotation', 'elevation', 'length', 'depth', 'height', 'offsetTop', 'offsetBottom', ...[...endsOf(s), ...sidesOf(s)].map((e) => e.key)].some((k) => k in values) ? fitted(m, endsOnCuts(next)) : next
    let out = put(m, 'linearSolids', placed, ...held.map(along))
    out = reachAgain(m, out, new Set(held.map((c) => c.id)))
    const lost = held.find((c) => { const n = out.linearSolids.find((x) => x.id === c.id); return !n || carries(out, n)?.id !== id })
    if (lost) return refuse('HOLDS_OTHERS', lost.id)
    return settled(m, paint(out, 'linearSolids', [id], values), [id, ...held.map((c) => c.id)])
  },
  remove: (m, id) => settle(withoutMembers(m, [id, ...m.linearSolids.filter((s) => s.role === 'COPING' && s.hostId === id).map((s) => s.id)])),
})

export const BEAM_ADDITION: Addition = {
  code: 'BEAM',
  fits: (m, host) => host !== null && (m.linearSolids.some((s) => s.id === host && isColumn(s) && !framed(m).has(s.id)) || (hostWall(m, host) !== null && !isDormerPart(m, hostWall(m, host)))),
  add(m, edit) {
    const level = groundLevel(m)
    if (!level) return refuse('INVALID_MODEL')
    const id = freshId(m, 'linearSolid', 'beam')
    const from = m.linearSolids.find((s) => s.id === edit.host && isColumn(s))
    const mat = from?.materialId ? { model: m, id: from.materialId } : materialFor(m, undefined, { colour: '#8a6a4a', finish: 'TIMBER_HORIZONTAL' })
    const [height, depth] = [num(edit.values, 'height', 0.2), num(edit.values, 'depth', 0.12)]
    const bare = { id, levelId: level.id, role: 'BEAM' as const, width: height, depth, materialId: mat.id }
    if (from) {
      const p = headAt(from)
      const others = m.linearSolids
        .filter((s) => s.id !== from.id && isColumn(s) && !framed(m).has(s.id) && Math.abs(headOf(s) - headOf(from)) < 0.6)
        .map((s) => ({ s, d: len2(sub2(headAt(s), p)) }))
        .filter((o) => o.d > 0.5 && o.d < 8)
        .sort((a, b) => a.d - b.d)
      const face = nearestFace(m, p, headOf(from) - 0.2)
      const reaches: Array<{ to: Vec2; posts: Member[] }> = others.slice(0, 3).map((o) => ({ to: headAt(o.s), posts: [from, o.s] }))
      if (face && face.out > 0.3 && face.out < 6 && face.t > 0 && face.t < face.L) reaches.push({ to: add2(p, face.n, -face.out), posts: [from] })
      for (const r of reaches) {
        const u = unit2(sub2(r.to, p))
        const soffits = [0, 0.25, 0.5, 0.75, 0.99].map((k) => overhead(m, add2(p, sub2(r.to, p), k), headOf(from) - 1, depth, depth, r.posts.map((c) => c.id))?.y ?? Infinity)
        const top = Math.min(...r.posts.map(headOf), ...soffits) - 0.001
        const y = r6(top - height / 2)
        const beam: Member = { ...bare, start: at3(add2(p, u, -from.width / 2), y), end: at3(r.posts.length > 1 ? add2(r.to, u, from.width / 2) : r.to, y) }
        const done = settled(m, put(mat.model, 'linearSolids', ...r.posts.map((c) => standing(c, footAt(c), footOf(c), y - height / 2)), beam), [id, ...r.posts.map((c) => c.id)], { select: id })
        if (done.ok) return done
      }
      return refuse('NO_ROOM', edit.host)
    }
    const face = nearestFace(m, edit.at, edit.at.y, hostWall(m, edit.host))
    if (!face) return refuse('NOT_EDITABLE', edit.host)
    const over = openingNear(m, face.wall, face.t, edit.at.y)
    const y0 = elevationOf(m, face.wall.levelId) + face.wall.baseOffset
    const y = clamp(over ? over.head + height / 2 + 0.05 : edit.at.y, y0 + height / 2, y0 + face.wall.height - height / 2)
    const at = (k: number, lower: number): LinearSolid['start'] => { const q = add2(add2(face.wall.start, face.u, k), face.n, depth / 2 + 0.002); return { x: r6(q.x), y: r6(y - lower), z: r6(q.z) } }
    let why: EditResult = refuse('NO_ROOM', edit.host)
    // a wall standing out beside it takes some of the length, a soffit over it some of the height
    for (const lower of over ? [0] : [0, 0.25, 0.5]) for (const k of [1, 0.85, 0.7, 0.5]) for (const aside of [0, 0.5, -0.5]) {
      const L = Math.min(num(edit.values, 'length', Math.max(3, (over?.width ?? 0) + 0.4)), face.L) * k
      const t = clamp((over?.t ?? drawnAlong(m, face, edit.at.y)) + aside, L / 2, face.L - L / 2)
      why = settled(m, put(mat.model, 'linearSolids', { ...bare, hostId: face.wall.id, start: at(t - L / 2, lower), end: at(t + L / 2, lower) }), [id], { select: id })
      if (why.ok) return why
    }
    // what it ran into was itself against the soffit: between the opening and the soffit there is no room for it
    return !why.ok && why.refusal.target === id ? refuse('NO_ROOM', edit.host) : why
  },
}

// ---------------------------------------------------------------------------
// Canopies
// ---------------------------------------------------------------------------

type CanopyFloor = Extract<Floor, { is: 'platforms' }>
const canopyOf = (m: Model, id: string): { assembly: Extract<Model['assemblies'][number], { kind: 'CANOPY' }>; floor: CanopyFloor } | null => {
  const a = m.assemblies.find((x) => x.kind === 'CANOPY' && (x.id === id || x.slabId === id))
  const f = a?.kind === 'CANOPY' && a.slabId ? floorOf(m, a.slabId) : null
  return a?.kind === 'CANOPY' && f?.is === 'platforms' ? { assembly: a, floor: f } : null
}

/** Points over an outline, its corners a hair inside. */
function samples(ring: readonly Vec2[]): Vec2[] {
  const c = ring.reduce((s, p) => ({ x: s.x + p.x / ring.length, z: s.z + p.z / ring.length }), { x: 0, z: 0 })
  return ring.flatMap((p, i) => [0, 0.33, 0.67].map((k) => add2(p, sub2(ring[(i + 1) % ring.length], p), k))).flatMap((p) => [0.98, 0.6, 0.2].map((k) => add2(c, sub2(p, c), k)))
}

/** What a plate at the wall is in the way of: a window or a door behind it, the roof or a balcony over it. */
function plateHit(m: Model, f: Floor): Refusal | null {
  const [low, high] = [f.top - f.o.thickness, f.top]
  for (const o of m.openings) {
    const w = m.walls.find((x) => x.id === o.wallId)
    if (!w || w.kind !== 'EXTERIOR') continue
    const y0 = elevationOf(m, w.levelId) + w.baseOffset + o.sill
    if (y0 > high - 0.005 || y0 + o.height < low + 0.005) continue
    const u = unit2(sub2(w.end, w.start))
    const n = wallNormal(w)
    if ([0.02, 0.25, 0.5, 0.75, 0.98].some((k) => inside(add2(add2(w.start, u, o.offset + o.width * k), n, 0.05), f.outline))) return { code: 'OVERLAPS', target: o.id }
  }
  const list = covers(m)
  const floors = m.balconies.flatMap((b) => floorOf(m, b.id) ?? [])
  for (const p of samples(f.outline)) {
    for (const c of list) if (c.covers(p) && c.underAt(p) < high + 0.003 && c.topAt(p) > low) return { code: 'OVERLAPS', target: c.id }
    for (const b of floors) if (b.top > low + 0.003 && b.top - b.o.thickness < high - 0.003 && inside(p, b.outline)) return { code: 'OVERLAPS', target: b.o.id }
  }
  return null
}

const onWall = (m: Model, w: Wall, y: number): boolean => y <= elevationOf(m, w.levelId) + w.baseOffset + w.height + 1e-6 || solidAt(m, add2(add2(w.start, sub2(w.end, w.start), 0.5), wallNormal(w), -w.thickness / 2), y) !== null

export const CANOPY_EDITOR = editorOf({
  takes: (m, id) => canopyOf(m, id) !== null,
  describe(m, id) {
    const c = canopyOf(m, id)
    if (!c) return null
    const f = c.floor
    const { numbers, handles, plane } = sideControls(m, f)
    numbers.push({ key: 'elevation', group: 'PLACE', type: 'LENGTH', value: f.top, lo: f.top - 2, hi: f.top + 3 })
    numbers.push({ key: 'thickness', group: 'SIZE', type: 'LENGTH', value: f.o.thickness, lo: Math.min(f.o.thickness, 0.04), hi: Math.max(f.o.thickness, 0.5), step: 0.01 })
    const mid = { x: (reachOf(f.outline, { x: 1, z: 0 }) - reachOf(f.outline, { x: -1, z: 0 })) / 2, z: (reachOf(f.outline, { x: 0, z: 1 }) - reachOf(f.outline, { x: 0, z: -1 })) / 2 }
    return {
      kind: 'ROOF',
      name: c.assembly.name ?? null,
      numbers,
      others: lookParams(m, f.o.materialId, CANOPY_FINISHES),
      handles: [...handles, { key: 'top', shape: 'TOP', at: at3(mid, f.top), axes: [{ param: 'elevation', axis: UP, lines: { edges: [at3(mid, f.top), at3(mid, f.top - f.o.thickness)] } }] }, { key: 'under', shape: 'SIDE', at: at3(mid, f.top - f.o.thickness), axes: [{ param: 'thickness', axis: DOWN, lines: { edges: [at3(mid, f.top - f.o.thickness)] } }] }],
      actions: ['REMOVE'],
      skip: [f.o.id, ...c.assembly.supportIds],
      levelId: f.o.levelId,
      ...(plane ? { plane } : {}),
      additions: ['COLUMN'],
    }
  },
  apply(m, id, values) {
    const c = canopyOf(m, id)
    if (!c) return refuse('NOT_EDITABLE', id)
    const f = c.floor
    const top = num(values, 'elevation', f.top)
    const thickness = num(values, 'thickness', f.o.thickness)
    if (top - thickness < groundAt(m, f.outline[2], top - 1) + 1.8) return refuse('TOO_SMALL', id)
    const wall = m.walls.find((w) => w.id === c.assembly.hostIds[0])
    if (wall && !onWall(m, wall, top)) return refuse('OUTSIDE_HOST', wall.id)
    const done = refloor(m, f, outlineFrom(f, values), f.top)
    if ('refusal' in done) return { ok: false, refusal: done.refusal }
    const p = done.model.platforms.find((x) => x.id === f.o.id) as Platform
    let out = put(done.model, 'platforms', { ...p, thickness, topOffset: r6(f.o.topOffset + top - f.top) })
    const hit = plateHit(out, floorOf(out, p.id) as Floor)
    if (hit) return { ok: false, refusal: hit }
    out = carryUnder(m, out, f)
    return settle(paint(out, 'platforms', [p.id], values))
  },
  remove(m, id) {
    const c = canopyOf(m, id)
    if (!c) return refuse('NOT_EDITABLE', id)
    const gone = c.assembly.id
    const bare: Model = { ...m, assemblies: m.assemblies.filter((a) => a.id !== gone).map((a) => { if (a.kind !== 'ENTRANCE' || a.canopyId !== gone) return a; const { canopyId: _, ...rest } = a; return rest }) }
    return settle(dropFloor(withoutMembers(bare, c.assembly.supportIds.filter((x) => m.linearSolids.some((s) => s.id === x))), c.floor.o.id, 'platforms'))
  },
})

export const CANOPY_ADDITION: Addition = {
  code: 'CANOPY',
  fits: (m, host) => host !== null && onWallOrPlot(m, host),
  add(m, edit) {
    const level = groundLevel(m)
    const face = nearestFace(m, edit.at, edit.at.y, hostWall(m, edit.host))
    if (!level || !face) return refuse('NOT_EDITABLE', edit.host)
    const over = openingNear(m, face.wall, face.t, edit.at.y)
    const foot = groundAt(m, add2(add2(face.wall.start, face.u, face.t), face.n, 0.5), edit.at.y + 0.3)
    const thickness = 0.12
    const top = num(edit.values, 'elevation', over ? over.head + 0.15 + thickness : Math.max(foot + 2.4, edit.at.y))
    const [width, depth] = [num(edit.values, 'width', Math.max(1.8, (over?.width ?? 0) + 0.8)), num(edit.values, 'depth', 1.2)]
    const mat = materialFor(m, undefined, { colour: '#4a4d50', finish: 'METAL' })
    const id = freshId(m, 'platform', 'canopy')
    const group = freshId(m, 'assembly', 'canopy')
    let why: Refusal = { code: 'NO_ROOM', ...(edit.host ? { target: edit.host } : {}) }
    for (const [k, y] of [[1, top], [1, top - 0.1], [0.75, top], [1, foot + 2.4], [0.75, foot + 2.3]] as const) {
      const w = Math.min(width * k, face.L)
      const mid = clamp(over?.t ?? drawnAlong(m, face, edit.at.y), w / 2, face.L - w / 2)
      if (!onWall(m, face.wall, y)) { why = { code: 'OUTSIDE_HOST', target: face.wall.id }; continue }
      const plate: Platform = { id, levelId: level.id, role: 'UNKNOWN_PLATFORM', polygon: against(face, mid - w / 2, mid + w / 2, depth * k).map((p) => ({ x: r6(p.x), z: r6(p.z) })), topOffset: r6(y - level.elevation), thickness, materialId: mat.id, hostWallIds: [face.wall.id] }
      const out: Model = { ...put(mat.model, 'platforms', plate), assemblies: [...mat.model.assemblies, { id: group, kind: 'CANOPY', quality: 'COMPLETE', hostIds: [face.wall.id], supportIds: [], beamIds: [], slabId: id, openSides: openSides(face.n), usage: over ? 'ENTRANCE' : 'SHELTER' }] }
      const f = floorOf(out, id) as Floor
      const hit = plateHit(out, f) ?? (freeSides(out, f).length < 1 ? { code: 'NO_ROOM', target: face.wall.id } : null)
      if (hit) { why = hit; continue }
      const done = settle(out, { select: group })
      if (done.ok) return done
      why = done.refusal
    }
    return { ok: false, refusal: why }
  },
}

/** A plate from [t0] to [t1] along [wall], as high over the ground floor as nothing stands in its way. */
export function platedFront(m: Model, wall: Wall, t0: number, t1: number, depth: number, thickness: number, materialId: string): EditResult {
  const level = groundLevel(m)
  if (!level) return refuse('INVALID_MODEL')
  const face = { wall, n: wallNormal(wall), u: unit2(sub2(wall.end, wall.start)) }
  const next = m.levels.map((l) => l.elevation).filter((e) => e > level.elevation + 2).sort((a, b) => a - b)[0]
  const foot = groundAt(m, add2(add2(wall.start, face.u, (t0 + t1) / 2), face.n, 0.5), level.elevation + 0.3)
  const heights = [...(next === undefined ? [] : [next, next + 0.15, next - 0.15]), foot + 3, foot + 2.85, foot + 2.7, foot + 2.55, foot + 2.4]
  const [id, group] = [freshId(m, 'platform', 'canopy'), freshId(m, 'assembly', 'canopy')]
  let why: EditResult = refuse('NO_ROOM', wall.id)
  for (const y of heights) {
    const plate: Platform = { id, levelId: level.id, role: 'UNKNOWN_PLATFORM', polygon: against(face, t0, t1, depth).map((p) => ({ x: r6(p.x), z: r6(p.z) })), topOffset: r6(y - level.elevation), thickness, materialId, hostWallIds: [wall.id] }
    const out: Model = { ...put(m, 'platforms', plate), assemblies: [...m.assemblies, { id: group, kind: 'CANOPY', quality: 'COMPLETE', hostIds: [wall.id], supportIds: [], beamIds: [], slabId: id, openSides: openSides(face.n), usage: 'ENTRANCE' } as Model['assemblies'][number]] }
    const hit = plateHit(out, floorOf(out, id) as Floor)
    if (hit) { why = { ok: false, refusal: hit }; continue }
    const done = settle(out, { select: group })
    if (done.ok) return done
    why = done
  }
  return why
}

const openSides = (n: Vec2): Array<'MIN_X' | 'MAX_X' | 'MIN_Z' | 'MAX_Z'> => ([['MIN_X', { x: -1, z: 0 }], ['MAX_X', { x: 1, z: 0 }], ['MIN_Z', { x: 0, z: -1 }], ['MAX_Z', { x: 0, z: 1 }]] as const).flatMap(([k, d]) => (dot2(d, n) > -0.5 ? [k] : []))
