/**
 * What the roof family's editors share: drafts of a model, ids, the look of an object, and one way to build an editor
 * whose limits are measured rather than guessed.
 *
 * A limit shown on the phone has to be where the edit stops working. The rules that stop it are many (a roof opening
 * leaves its slope, a window meets the roof, a stair its hole), and they live in the validator and in the editors'
 * own checks — so a limit is found by asking the edit itself: walk out from the value the object has, stop where the
 * edit is refused, and close in on that place. The edit costs about a millisecond, so a sheet costs a few dozen.
 */
import { semanticIssues, type CanonicalBuildingModel, type Material, type ObjectCollection, type ValidationIssue, type Vec2 } from '@buildapp/model'
import type { EditResult, KindEditor, Refusal, Values } from './editor.js'
import type { EditAction, EditHandle, EditNotice, EditParam, EditSheet, Vec3 } from './protocol.js'

export type Model = CanonicalBuildingModel
export type Finish = NonNullable<Material['finishClass']>

/** What a finger's drag snaps to, and how finely a limit is closed in on (metres; degrees for angles). */
export const DRAG_STEP_M = 0.05
export const LIMIT_QUANTUM = 0.01
const LIMIT_SAMPLES = 10

export const r6 = (v: number): number => {
  const r = Math.round(v * 1e6) / 1e6
  return r === 0 ? 0 : r
}
export const rad = (deg: number): number => (deg * Math.PI) / 180
export const deg = (r: number): number => (r * 180) / Math.PI
export const dot2 = (a: Vec2, b: Vec2): number => a.x * b.x + a.z * b.z
export const add2 = (a: Vec2, b: Vec2, k = 1): Vec2 => ({ x: a.x + b.x * k, z: a.z + b.z * k })
export const sub2 = (a: Vec2, b: Vec2): Vec2 => ({ x: a.x - b.x, z: a.z - b.z })
export const len2 = (a: Vec2): number => Math.hypot(a.x, a.z)
export const unit2 = (a: Vec2): Vec2 => {
  const l = len2(a)
  return l > 0 ? { x: a.x / l, z: a.z / l } : a
}
export const at3 = (p: Vec2, y: number): Vec3 => ({ x: p.x, y, z: p.z })
export const clamp = (v: number, lo: number, hi: number): number => Math.max(lo, Math.min(hi, v))

// ---------------------------------------------------------------------------
// Drafts
// ---------------------------------------------------------------------------

type Item = { id: string }

/** The model with [next] in place of the objects of the same ids (new ones are added at the end). */
export function put<T extends Item>(m: Model, collection: ObjectCollection, ...next: T[]): Model {
  if (next.length === 0) return m
  const by = new Map(next.map((o) => [o.id, tidyObject(o)]))
  const list = (m[collection] as unknown as Item[]).map((o) => {
    const n = by.get(o.id)
    if (n) by.delete(o.id)
    return n ?? o
  })
  return { ...m, [collection]: [...list, ...by.values()] }
}

export function drop(m: Model, collection: ObjectCollection, ids: Iterable<string>): Model {
  const gone = new Set(ids)
  if (gone.size === 0) return m
  return { ...m, [collection]: (m[collection] as unknown as Item[]).filter((o) => !gone.has(o.id)) }
}

function tidyObject<T extends object>(o: T): T {
  const out: Record<string, unknown> = {}
  for (const [k, v] of Object.entries(o)) if (v !== undefined) out[k] = v
  return out as T
}

export const elevationOf = (m: Model, levelId: string): number => m.levels.find((l) => l.id === levelId)?.elevation ?? 0

// ---------------------------------------------------------------------------
// Refusals
// ---------------------------------------------------------------------------

export const refuse = (code: string, target?: string, limit?: number): Extract<EditResult, { ok: false }> => ({
  ok: false,
  refusal: { code, ...(target !== undefined ? { target } : {}), ...(limit !== undefined ? { limit } : {}) },
})

/** The validator's reasons in the owner's words. */
function codeOf(i: ValidationIssue): string {
  switch (i.code) {
    case 'ROOF_OPENINGS_OVERLAP':
    case 'OPENINGS_OVERLAP':
    case 'WALLS_OVERLAP':
      return 'OVERLAPS'
    case 'ROOF_OPENING_OUTSIDE_HOST':
    case 'ROOF_OPENING_CROSSES_RIDGE':
    case 'OPENING_OUTSIDE_HOST':
    case 'SURFACE_REGION_OUTSIDE_HOST':
      return 'OUTSIDE_HOST'
    case 'OPENING_TOUCHES_WALL_EDGE':
    case 'OPENING_IN_JUNCTION_ZONE':
    case 'STAIR_OUTSIDE_FOOTPRINT':
    case 'STAIR_LAYOUT_INVALID':
    case 'STAIR_RISE_INVALID':
    case 'SLAB_HOLE_OUTSIDE':
    case 'SLAB_HOLES_OVERLAP':
    case 'ROOF_PENETRATION_MISMATCH':
      return 'NO_ROOM'
    case 'MALFORMED_POLYGON':
    case 'INVALID_RECT':
    case 'FILL_TOO_LARGE':
    case 'DEGENERATE_RAILING':
    case 'LINEAR_SOLID_DEGENERATE':
    case 'WALL_PANEL_INVALID':
      return 'TOO_SMALL'
    case 'ROOF_PLANE_INVALID':
    case 'ROOF_EDGE_INVALID':
    case 'ROOF_EDGE_KIND_MISMATCH':
    case 'INVALID_ROOF':
      return 'ROOF_WOULD_BREAK'
    default:
      return 'INVALID_MODEL'
  }
}

/** What the validator refuses in [draft], in the owner's words; null when the model is whole. */
export function refusalOf(draft: Model): Refusal | null {
  const bad = semanticIssues(draft).find((i) => i.severity === 'ERROR')
  return bad ? { code: codeOf(bad), ...(bad.objectId ? { target: bad.objectId } : {}) } : null
}

/** The draft as an edit's result, or the reason it is not a house. */
export function settle(draft: Model, more: { notices?: EditNotice[]; select?: string } = {}): EditResult {
  const bad = refusalOf(draft)
  if (bad) return { ok: false, refusal: bad }
  return { ok: true, model: draft, ...(more.notices && more.notices.length > 0 ? { notices: more.notices } : {}), ...(more.select ? { select: more.select } : {}) }
}

// ---------------------------------------------------------------------------
// Ids
// ---------------------------------------------------------------------------

const SERIAL = /^edit-serial:(\d+)$/

/**
 * A new object's id: `<what>-e<n>`, where n only grows. The highest number given out is kept in the model's own notes,
 * so an id removed with its object is never given to another: costs and photos hang on ids and outlive the object.
 */
export function freshId(m: Model, what: string): { id: string; model: Model } {
  let last = 0
  for (const n of m.meta.notes) {
    const hit = SERIAL.exec(n)
    if (hit) last = Math.max(last, Number(hit[1]))
  }
  const next = last + 1
  return { id: `${what}-e${next}`, model: { ...m, meta: { ...m.meta, notes: [...m.meta.notes.filter((n) => !SERIAL.test(n)), `edit-serial:${next}`] } } }
}

// ---------------------------------------------------------------------------
// The look of an object
// ---------------------------------------------------------------------------

type Look = { colour?: string; finish?: Finish }

const sameLook = (a: Material, b: Material): boolean => a.color.toLowerCase() === b.color.toLowerCase() && a.finishClass === b.finishClass && a.opacity === b.opacity

/** Every place in the model that names a material, by field. */
const materialUsers = (m: Model, id: string): number => JSON.stringify({ ...m, materials: [] }).split(`"${id}"`).length - 1

/**
 * A material of [look], starting from [fromId]: one the model already has if there is one that looks exactly so (setting a
 * colour back gives the object its own material back), else a new one — another object's colour never changes along.
 */
export function materialFor(m: Model, fromId: string | undefined, look: Look): { model: Model; id: string } {
  const from = m.materials.find((x) => x.id === fromId)
  const want: Material = {
    id: '',
    name: from?.name ?? 'Finish',
    color: look.colour ?? from?.color ?? '#d9d5cc',
    ...(from?.opacity !== undefined ? { opacity: from.opacity } : {}),
    ...((look.finish ?? from?.finishClass) ? { finishClass: look.finish ?? from?.finishClass } : {}),
  }
  if (from && sameLook(from, want)) return { model: m, id: from.id }
  const has = m.materials.find((x) => x.name === want.name && sameLook(x, want)) ?? m.materials.find((x) => sameLook(x, want))
  if (has) return { model: m, id: has.id }
  const f = freshId(m, 'mat')
  return { model: { ...f.model, materials: [...f.model.materials, { ...want, id: f.id }] }, id: f.id }
}

/** Materials an edit made that nothing uses any more. */
export function prune(m: Model): Model {
  const dead = m.materials.filter((x) => /^mat-e\d+$/.test(x.id) && materialUsers(m, x.id) === 0)
  return dead.length === 0 ? m : drop(m, 'materials', dead.map((x) => x.id))
}

/** The colour and finish parameters of an object clad in [materialId]. */
export function lookParams(m: Model, materialId: string | undefined, finishes: readonly Finish[] = []): EditParam[] {
  const mat = m.materials.find((x) => x.id === materialId)
  const out: EditParam[] = [{ key: 'colour', group: 'LOOK', type: 'COLOUR', value: mat?.color ?? null }]
  if (finishes.length > 0) out.push({ key: 'finish', group: 'LOOK', type: 'CHOICE', value: mat?.finishClass ?? null, options: [...finishes] })
  return out
}

/** Give the objects [ids] of [collection] the look asked for in [values] (keys `colour`, `finish`). */
export function paint(m: Model, collection: ObjectCollection, ids: readonly string[], values: Values, field = 'materialId'): Model {
  const look: Look = { ...(typeof values.colour === 'string' ? { colour: values.colour } : {}), ...(typeof values.finish === 'string' ? { finish: values.finish as Finish } : {}) }
  if (look.colour === undefined && look.finish === undefined) return m
  let out = m
  for (const id of ids) {
    const o = (out[collection] as unknown as Array<Record<string, unknown> & Item>).find((x) => x.id === id)
    if (!o) continue
    const mat = materialFor(out, o[field] as string | undefined, look)
    out = put(mat.model, collection, { ...o, [field]: mat.id })
  }
  return prune(out)
}

// ---------------------------------------------------------------------------
// Editors with measured limits
// ---------------------------------------------------------------------------

export type NumberSpec = {
  key: string
  group: EditParam['group']
  type: 'LENGTH' | 'ANGLE' | 'COUNT'
  value: number
  /** Bounds no edit passes, whatever the house allows. */
  lo: number
  hi: number
  step?: number
  snaps?: number[]
}

export type Limits = Record<string, { min: number; max: number }>

export type HandleSpec = Omit<EditHandle, 'axes'> & { axes: Array<{ param: string; axis: Vec3; perMetre?: number }> }

export type Description = {
  kind: string
  name?: string | null
  numbers: NumberSpec[]
  others?: EditParam[]
  handles?: HandleSpec[]
  actions?: EditAction['code'][]
  additions?: string[]
}

/** The furthest value from [from] towards [to] that [works] takes, walking out until it does not. */
export function reach(works: (v: number) => boolean, from: number, to: number, quantum = LIMIT_QUANTUM): number {
  if (Math.abs(to - from) < 1e-9) return from
  let good = from
  let bad: number | null = null
  for (let k = 1; k <= LIMIT_SAMPLES; k++) {
    const v = k === LIMIT_SAMPLES ? to : from + ((to - from) * k) / LIMIT_SAMPLES
    if (works(v)) good = v
    else {
      bad = v
      break
    }
  }
  if (bad === null) return good
  while (Math.abs(bad - good) > quantum) {
    const mid = (good + bad) / 2
    if (works(mid)) good = mid
    else bad = mid
  }
  // a whole number of quanta, on the side that works
  const whole = to > from ? Math.floor(good / quantum + 1e-6) * quantum : Math.ceil(good / quantum - 1e-6) * quantum
  return r6((to > from ? whole > from : whole < from) && works(whole) ? whole : good)
}

const reachCount = (works: (v: number) => boolean, from: number, to: number): number => {
  const by = Math.sign(to - from)
  let good = from
  while (good !== to && works(good + by)) good += by
  return good
}

export type EditorDefinition = {
  takes(m: Model, id: string): boolean
  describe(m: Model, id: string): Description | null
  /** One edit, checked: the model it gives is valid. Only keys the description names arrive here, each inside its bounds. */
  apply(m: Model, id: string, values: Values): EditResult
} & Pick<KindEditor, 'remove' | 'duplicate' | 'split' | 'mirror'>

const changedOnly = (d: Description, values: Values): { values: Values } | { refusal: Refusal } => {
  const out: Values = {}
  for (const [key, v] of Object.entries(values)) {
    const n = d.numbers.find((x) => x.key === key)
    if (n) {
      if (typeof v !== 'number' || !Number.isFinite(v)) return { refusal: { code: 'OUT_OF_RANGE' } }
      const want = n.type === 'COUNT' ? Math.round(v) : v
      if (want < n.lo - 1e-6) return { refusal: { code: 'OUT_OF_RANGE', limit: r6(n.lo) } }
      if (want > n.hi + 1e-6) return { refusal: { code: 'OUT_OF_RANGE', limit: r6(n.hi) } }
      if (Math.abs(want - n.value) > 1e-7) out[key] = clamp(want, n.lo, n.hi)
      continue
    }
    const o = (d.others ?? []).find((x) => x.key === key)
    if (!o) return { refusal: { code: 'NOT_EDITABLE' } }
    if (o.type === 'CHOICE' && !(o.options ?? []).includes(v as string)) return { refusal: { code: 'UNSUPPORTED_SHAPE' } }
    if (o.type === 'COLOUR' && !(typeof v === 'string' && /^#[0-9a-fA-F]{6}$/.test(v))) return { refusal: { code: 'OUT_OF_RANGE' } }
    if (v !== o.value) out[key] = v
  }
  return { values: out }
}

/** A `KindEditor` from what an object is and what an edit of it does. */
export function editorOf(def: EditorDefinition): KindEditor {
  const works = (m: Model, id: string, key: string) => (v: number): boolean => def.apply(m, id, { [key]: v }).ok
  const run: KindEditor = {
    takes: def.takes,
    sheet(m, id): EditSheet | null {
      const d = def.describe(m, id)
      if (!d) return null
      const limits: Limits = {}
      for (const n of d.numbers) {
        const ok = works(m, id, n.key)
        const far = (to: number): number => (n.type === 'COUNT' ? reachCount(ok, n.value, to) : reach(ok, n.value, to))
        limits[n.key] = { min: far(n.lo), max: far(n.hi) }
      }
      const params: EditParam[] = d.numbers.map((n) => ({ key: n.key, group: n.group, type: n.type, value: r6(n.value), min: limits[n.key].min, max: limits[n.key].max, step: n.step ?? (n.type === 'LENGTH' ? DRAG_STEP_M : 1) }))
      const by = new Map(d.numbers.map((n) => [n.key, n]))
      const handles: EditHandle[] = []
      for (const h of d.handles ?? []) {
        const axes = h.axes.flatMap((a) => {
          const n = by.get(a.param)
          const l = limits[a.param]
          if (!n || !l || l.max - l.min < 1e-6) return []
          const snaps = (n.snaps ?? []).map(r6).filter((s) => s > l.min + 1e-6 && s < l.max - 1e-6)
          return [{ param: a.param, axis: a.axis, perMetre: a.perMetre ?? 1, min: l.min, max: l.max, step: n.step ?? (n.type === 'LENGTH' ? DRAG_STEP_M : 1), ...(snaps.length > 0 ? { snaps: [...new Set(snaps)].sort((x, y) => x - y) } : {}) }]
        })
        if (axes.length > 0) handles.push({ key: h.key, shape: h.shape, at: h.at, axes })
      }
      return { target: id, kind: d.kind, name: d.name ?? null, params: [...params, ...(d.others ?? [])], handles, actions: (d.actions ?? []).map((code) => ({ code })), additions: d.additions ?? [] }
    },
    set(m, id, values): EditResult {
      const d = def.describe(m, id)
      if (!d) return refuse('NOT_EDITABLE', id)
      const asked = changedOnly(d, values)
      if ('refusal' in asked) return { ok: false, refusal: { target: id, ...asked.refusal } }
      const keys = Object.keys(asked.values)
      if (keys.length === 0) return refuse('NOTHING_CHANGED', id)
      const done = def.apply(m, id, asked.values)
      if (done.ok || keys.length !== 1) return done
      const n = d.numbers.find((x) => x.key === keys[0])
      if (!n || done.refusal.limit !== undefined) return done
      const ok = works(m, id, n.key)
      const to = asked.values[n.key] as number
      return { ok: false, refusal: { ...done.refusal, limit: n.type === 'COUNT' ? reachCount(ok, n.value, to) : reach(ok, n.value, to) } }
    },
  }
  if (def.remove) run.remove = def.remove
  if (def.duplicate) run.duplicate = def.duplicate
  if (def.split) run.split = def.split
  if (def.mirror) run.mirror = def.mirror
  return run
}

/** A number of an edit, or [fallback] when the edit does not give it. */
export const num = (values: Values | undefined, key: string, fallback: number): number => {
  const v = values?.[key]
  return typeof v === 'number' && Number.isFinite(v) ? v : fallback
}
