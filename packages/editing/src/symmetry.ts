/**
 * Two things that mirror each other: what is done to one is done to the other, the other way round. The pair is a fact of
 * the model (a SYMMETRY constraint with the plane they mirror across), so it lasts, and is taken back like any other edit.
 * The other one is brought to what the first one *is*, not told the same numbers, so nothing has to know which number of
 * which kind runs which way.
 */
import { openingRing, wallPlanPointOf, type CanonicalBuildingModel, type Constraint, type Door, type Opening, type Vec2, type Wall, type Window } from '@buildapp/model'
import { dormerOf } from './dormers.js'
import type { EditResult, KindEditor, Values } from './editor.js'
import { freshId } from './ids.js'
import { add2, deg, dot2, len2, sub2, unit2, type Description, type Model } from './roof-kit.js'
import { shapedAs } from './window-shape.js'

type Plane = { at: Vec2; n: Vec2 }
type Look = (m: Model, id: string) => KindEditor | undefined
const no = (code: string, target?: string): EditResult => ({ ok: false, refusal: { code, ...(target !== undefined ? { target } : {}) } })

/** The middle of the wall or the line of the ridge is meant, when the two stand this nearly alike about it. */
const MEANT_M = 0.75
const SAME = 5e-4
/** Kinds that may be paired, besides what fills an opening. */
const PAIRED: ReadonlySet<string> = new Set(['CHIMNEY', 'ROOFLIGHT', 'DORMER', 'COLUMN', 'BEAM'])

const across = (p: Vec2, s: Plane): Vec2 => add2(p, s.n, -2 * dot2(sub2(p, s.at), s.n))
const turnedOver = (v: Vec2, s: Plane): Vec2 => add2(v, s.n, -2 * dot2(v, s.n))

// --- what fills an opening --------------------------------------------------------------------------------------------

type Filled = { o: Opening; wall: Wall; window?: Window; door?: Door }
function filledOf(m: Model, id: string): Filled | null {
  const window = m.windows.find((w) => w.id === id || w.openingId === id)
  const door = window ? undefined : m.doors.find((d) => d.id === id || d.openingId === id)
  const o = m.openings.find((x) => x.id === (window?.openingId ?? door?.openingId))
  const wall = o && m.walls.find((w) => w.id === o.wallId)
  return o && wall && !o.openEnd && (o.leaves?.length ?? 0) === 0 ? { o, wall, ...(window ? { window } : {}), ...(door ? { door } : {}) } : null
}
const baseOf = (m: Model, w: Wall): number => (m.levels.find((l) => l.id === w.levelId)?.elevation ?? 0) + w.baseOffset
const wayOf = (w: Wall): Vec2 => unit2(sub2(w.end, w.start))

const other = <T extends 'LEFT' | 'RIGHT'>(side: T): 'LEFT' | 'RIGHT' => (side === 'LEFT' ? 'RIGHT' : 'LEFT')
type Module = NonNullable<Window['module']>
/** A unit seen in a mirror: its panes the other way round, each hung on its other edge. */
const unitOver = (u: Module): Module => ({ ...u, ...(u.sashes ? { sashes: [...u.sashes].reverse().map((s) => (s.hinge ? { ...s, hinge: other(s.hinge) } : s)) } : {}) })

function windowLike(from: Window, to: Window, over: boolean): Window {
  const { id: _i, openingId: _o, evidence: _e, name: _n, frameInset: _f, mullions, operations, module, ...rest } = from as Window & { name?: string }
  const { mullions: _m, operations: _p, module: _q, materialId: _a, frameMaterialId: _b, ...own } = to
  return {
    ...own,
    ...rest,
    ...(mullions ? { mullions: over ? mullions.map((x) => 1 - x).reverse() : mullions } : {}),
    ...(operations ? { operations: over ? [...operations].reverse() : operations } : {}),
    ...(module ? { module: over ? unitOver(module) : module } : {}),
  }
}

function doorLike(from: Door, to: Door, over: boolean): Door {
  const { id: _i, openingId: _o, evidence: _e, name: _n, frameInset: _f, usage: _u, module, ...rest } = from as Door & { name?: string }
  const { assembly: _a, module: _q, materialId: _b, frameMaterialId: _c, ...own } = to
  const panels = rest.assembly?.panels
  return {
    ...own,
    ...rest,
    ...(over ? { hingeSide: other(rest.hingeSide) } : {}),
    ...(rest.assembly && panels && over ? { assembly: { ...rest.assembly, panels: [...panels].reverse().map((p) => (p.kind === 'LEAF' ? { ...p, hinge: other(p.hinge) } : p)) } } : {}),
    ...(module ? { module: over ? unitOver(module) : module } : {}),
  }
}

/** The hole and what fills it brought to the mirror image of [from]. */
function filledLike(m: Model, from: Filled, to: Filled, s: Plane): EditResult {
  const way = wayOf(to.wall)
  const over = dot2(turnedOver(wayOf(from.wall), s), way) < 0
  const up = baseOf(m, from.wall) - baseOf(m, to.wall)
  const ring = openingRing(from.o).map((p) => ({ a: dot2(sub2(across(wallPlanPointOf(from.wall, p.a, 0), s), to.wall.start), way), b: p.b + up }))
  if (over) ring.reverse()
  // from the lower corner on the side the wall starts at, as a hole is told
  const first = ring.reduce((k, p, i) => (p.b < ring[k].b - SAME || (Math.abs(p.b - ring[k].b) <= SAME && p.a < ring[k].a) ? i : k), 0)
  const o = shapedAs(to.o, [...ring.slice(first), ...ring.slice(0, first)])
  const L = len2(sub2(to.wall.end, to.wall.start))
  if (o.offset < -SAME || o.offset + o.width > L + SAME || o.sill < -SAME) return no('NO_ROOM', to.window?.id ?? to.door?.id)
  const put = { ...o, offset: Math.max(0, o.offset), sill: Math.max(0, o.sill) }
  return {
    ok: true,
    model: {
      ...m,
      openings: m.openings.map((x) => (x.id === put.id ? put : x)),
      windows: from.window && to.window ? m.windows.map((w) => (w.id === to.window?.id ? windowLike(from.window as Window, w, over) : w)) : m.windows,
      doors: from.door && to.door ? m.doors.map((d) => (d.id === to.door?.id ? doorLike(from.door as Door, d, over) : d)) : m.doors,
    },
  }
}

/** One name for a thing that is hit by many: a window's hole, a dormer's wall, a stack's hole in the roof. */
function thingOf(m: Model, id: string): string {
  const f = filledOf(m, id)
  if (f) return f.window?.id ?? f.door?.id ?? f.o.id
  const hole = m.roofOpenings.find((o) => o.id === id)
  return hole?.throughId ?? dormerOf(m, id)?.id ?? m.rooflights.find((r) => r.id === id)?.roofOpeningId ?? id
}

// --- what stands by itself --------------------------------------------------------------------------------------------

const moveOf = (d: Description) => d.handles?.find((h) => h.shape === 'MOVE')
/** Sizes two things of a kind share; a side drawn out by so much is said by the size it makes. */
const shared = (key: string): boolean => !/^(x|z|slide|across|push|rotation|leanX|leanZ|length|edgeMax.|(offset|distance).*)$/.test(key)
const LOOKS: ReadonlySet<string> = new Set(['colour', 'finish', 'roofShape', 'operation'])

function standingLike(m: Model, look: Look, from: string, to: string, s: Plane): EditResult {
  const editor = look(m, to)
  const a = look(m, from)?.told?.(m, from)
  const b = editor?.told?.(m, to)
  if (!editor || !a || !b) return no('NOT_EDITABLE', to)
  const values: Values = {}
  const is = (d: Description, key: string): number | undefined => d.numbers.find((n) => n.key === key)?.value
  for (const n of a.numbers) {
    const now = is(b, n.key)
    if (now === undefined) continue
    let want: number | undefined
    if (n.key === 'rotation') {
      want = 2 * deg(Math.atan2(s.n.x, -s.n.z)) - n.value
      while (want > 90 + 1e-6) want -= 180
      while (want <= -90 + 1e-6) want += 180
    } else if (n.key === 'leanX' || n.key === 'leanZ') {
      const v = turnedOver({ x: is(a, 'leanX') ?? 0, z: is(a, 'leanZ') ?? 0 }, s)
      want = n.key === 'leanX' ? v.x : v.z
    } else if (shared(n.key) && !(n.key.startsWith('edge') && n.value === 0)) want = n.value
    if (want !== undefined && Math.abs(want - now) > SAME) values[n.key] = want
  }
  for (const p of a.others ?? []) if (LOOKS.has(p.key) && p.value !== null && (b.others ?? []).some((q) => q.key === p.key && q.value !== p.value)) values[p.key] = p.value
  let model = m
  if (Object.keys(values).length > 0) {
    const done = editor.set(model, to, values)
    if (!done.ok) return done
    model = done.model
  }
  // as it is now, by how far it stands from where the mirror has it
  const c = editor.told?.(model, to)
  const [p, q] = [moveOf(a), c ? moveOf(c) : undefined]
  if (!p || !c || !q) return { ok: true, model }
  const by = sub2(across(p.at, s), q.at)
  const place: Values = {}
  for (const axis of q.axes) {
    const now = is(c, axis.param)
    const go = dot2(by, axis.axis) / Math.max(1e-6, axis.axis.x ** 2 + axis.axis.z ** 2)
    if (now !== undefined && Math.abs(go) > SAME) place[axis.param] = now + go * (axis.perMetre ?? 1)
  }
  return Object.keys(place).length > 0 ? editor.set(model, to, place) : { ok: true, model }
}

// --- the pair ---------------------------------------------------------------------------------------------------------

const pairs = (m: Model): Constraint[] => m.constraints.filter((c) => c.kind === 'SYMMETRY')
/** What [id] mirrors, `null` when it mirrors nothing and could, `undefined` where the kind knows no mirror. */
export function twinOf(m: CanonicalBuildingModel, id: string, look: Look): string | null | undefined {
  const thing = thingOf(m, id)
  const pair = pairs(m).find((c) => c.plane && c.targetIds.length === 2 && c.targetIds.includes(thing))
  if (pair) return pair.targetIds.find((t) => t !== thing) ?? null
  return filledOf(m, thing) || PAIRED.has(look(m, thing)?.told?.(m, thing)?.kind ?? '') ? null : undefined
}

function like(m: Model, look: Look, from: string, to: string, s: Plane): EditResult {
  const [a, b] = [filledOf(m, from), filledOf(m, to)]
  return a && b ? filledLike(m, a, b, s) : standingLike(m, look, from, to, s)
}

const middleOf = (m: Model, look: Look, id: string): Vec2 | null => {
  const f = filledOf(m, id)
  if (f) return wallPlanPointOf(f.wall, f.o.offset + f.o.width / 2, 0)
  const d = look(m, id)?.told?.(m, id)
  const at = d ? moveOf(d)?.at : undefined
  return at ? { x: at.x, z: at.z } : null
}

/** Where the mirror stands: between the two, or in the middle of their wall or under the ridge when that is what is nearly meant. */
function planeFor(m: Model, a: Vec2, b: Vec2, wall: Wall | null): Plane {
  const d = sub2(b, a)
  const n = wall ? wayOf(wall) : Math.abs(d.x) >= Math.abs(d.z) ? { x: 1, z: 0 } : { x: 0, z: 1 }
  const mid = add2(a, d, 0.5)
  const ridges = m.roofs.flatMap((r) => (r.kind === 'GABLE' ? [{ n: r.ridgeAxis === 'X' ? { x: 0, z: 1 } : { x: 1, z: 0 }, at: { x: (r.footprint.minX + r.footprint.maxX) / 2, z: (r.footprint.minZ + r.footprint.maxZ) / 2 } }] : [])).filter((r) => Math.abs(dot2(r.n, n)) > 0.999).map((r) => r.at)
  const meant = [...(wall ? [add2(wall.start, sub2(wall.end, wall.start), 0.5)] : []), ...ridges]
    .map((p) => ({ p, off: Math.abs(dot2(sub2(p, mid), n)) })).filter((x) => x.off < MEANT_M).sort((x, y) => x.off - y.off)[0]
  return { at: meant ? add2(mid, n, dot2(sub2(meant.p, mid), n)) : mid, n }
}

const round = (v: number): number => Math.round(v * 1e6) / 1e6 + 0

/** [target] and [to] mirror each other from now on, [to] being brought to what [target] is; `null` lets it go. */
export function paired(m: Model, look: Look, asked: string, other: string | null): EditResult {
  const target = thingOf(m, asked)
  const to = other === null ? null : thingOf(m, other)
  const named = new Set([target, to])
  const loose = { ...m, constraints: m.constraints.filter((c) => c.kind !== 'SYMMETRY' || !c.targetIds.some((t) => named.has(t))) }
  if (to === null) return loose.constraints.length === m.constraints.length ? no('NOTHING_CHANGED', target) : { ok: true, model: loose }
  const [a, b] = [filledOf(m, target), filledOf(m, to)]
  const kind = (id: string): string | undefined => look(m, id)?.told?.(m, id)?.kind
  const alike = a && b ? a.o.id !== b.o.id && !a.window === !b.window : !a && !b && target !== to && PAIRED.has(kind(target) ?? '') && kind(target) === kind(to)
  const [p, q] = [middleOf(m, look, target), middleOf(m, look, to)]
  if (!alike || !p || !q || len2(sub2(p, q)) < 0.05) return no('NOT_ALIKE', to)
  const s = planeFor(m, p, q, a && b && a.wall.id === b.wall.id ? a.wall : null)
  const constraint: Constraint = { id: freshId(m, 'constraint', 'symmetry'), kind: 'SYMMETRY', targetIds: [target, to], plane: { at: { x: round(s.at.x), z: round(s.at.z) }, normal: { x: round(s.n.x), z: round(s.n.z) } } }
  const done = like(loose, look, target, to, s)
  return done.ok ? { ...done, model: { ...done.model, constraints: [...done.model.constraints, constraint] }, select: target } : done
}

const recordOf = (m: Model, id: string): string => {
  const f = filledOf(m, id)
  if (f) return JSON.stringify([f.o, f.window, f.door])
  const d = [...m.chimneys, ...m.linearSolids, ...m.roofOpenings, ...m.rooflights, ...m.assemblies].filter((x) => x.id === id)
  return JSON.stringify(d)
}

/** Every pair of which one was changed and the other was not, made alike again. [touched]: the thing the edit was made to. */
export function twinsFollowed(before: Model, after: Model, look: Look, touched: string): EditResult {
  const list = pairs(after)
  if (list.length === 0) return { ok: true, model: after }
  let model = after
  const lone = list.filter((c) => c.targetIds.length < 2)
  if (lone.length > 0) model = { ...model, constraints: model.constraints.filter((c) => !lone.includes(c)) }
  const own = thingOf(before, touched)
  for (const c of list) {
    if (!c.plane || c.targetIds.length !== 2) continue
    const [a, b] = c.targetIds
    const moved = (id: string): boolean => recordOf(before, id) !== recordOf(after, id)
    const from = own === a ? a : own === b ? b : moved(a) && !moved(b) ? a : moved(b) && !moved(a) ? b : null
    if (from === null) continue
    const done = like(model, look, from, from === a ? b : a, { at: c.plane.at, n: c.plane.normal })
    if (!done.ok) return done
    model = done.model
  }
  return { ok: true, model }
}
