/** Every object of the roof family on every shipped house, taken hold of the way a finger would: what came of it, counted. */
import { readFileSync, readdirSync } from 'node:fs'
import { join, resolve } from 'node:path'
import { parseModel, roofPlaneTopAt, semanticIssues, type CanonicalBuildingModel } from '@buildapp/model'
import { compileBuilding } from '@buildapp/geometry'
import { performEdit } from '../src/perform.js'
import type { Edit, EditSheet } from '../src/protocol.js'
import { ADDITIONS, EDITORS } from '../src/registry.js'
import { covers } from '../src/roof-carry.js'

export type Model = CanonicalBuildingModel

const SCENES = resolve(__dirname, '../../../apps/android/app/scenes')

export const HOUSES: ReadonlyArray<{ key: string; model: Model }> = readdirSync(SCENES)
  .filter((f) => f.endsWith('.model.json'))
  .sort()
  .map((f) => ({ key: f.replace('.model.json', ''), model: parseModel(readFileSync(join(SCENES, f), 'utf8')) }))

export type Tally = { ok: number; refused: number; wrong: string[] }
export const tally = (): Tally => ({ ok: 0, refused: 0, wrong: [] })

const errorsOf = (m: Model): Set<string> => new Set(compileBuilding(m).diagnostics.filter((d) => d.severity === 'ERROR').map((d) => `${d.code}|${d.objectId ?? ''}|${d.message.slice(0, 120)}`))
const cached = new WeakMap<Model, { errors: Set<string>; bare: Set<string> }>()

/** Walls with a stretch no roof stands over, of those that die into a roof or end at one. */
export function bareWalls(m: Model): Set<string> {
  const list = covers(m)
  const dormers = new Set(m.assemblies.flatMap((a) => (a.kind === 'DORMER' ? a.wallIds : [])))
  const out = new Set<string>()
  for (const w of m.walls) {
    if (w.kind !== 'EXTERIOR' || dormers.has(w.id)) continue
    const L = Math.hypot(w.end.x - w.start.x, w.end.z - w.start.z)
    const u = { x: (w.end.x - w.start.x) / L, z: (w.end.z - w.start.z) / L }
    for (const c of [0.01, w.thickness - 0.01]) {
      for (let k = 0; k <= 10; k++) {
        const s = 0.02 + ((L - 0.04) * k) / 10
        if (!list.some((r) => r.covers({ x: w.start.x + u.x * s - u.z * c, z: w.start.z + u.z * s + u.x * c }))) out.add(w.id)
      }
    }
  }
  return out
}

const known = (m: Model): { errors: Set<string>; bare: Set<string> } => {
  let k = cached.get(m)
  if (!k) cached.set(m, (k = { errors: errorsOf(m), bare: bareWalls(m) }))
  return k
}

/** Every result compiled (minutes), or only those at a limit, of an action or an addition: what lies between, and a colour, compiles as they do. */
export const ALL = process.env.BUILDAPP_EDIT_SWEEP === 'full'

/** What is wrong with an edited house that was not wrong before; null when it is as whole as it was. */
export function faultOf(before: Model, after: Model, compiled = true): string | null {
  const was = known(before)
  const bad = semanticIssues(after).find((i) => i.severity === 'ERROR')
  if (bad) return `${bad.code} ${bad.objectId ?? ''}: ${bad.message}`
  const fresh = compiled ? [...errorsOf(after)].find((e) => !was.errors.has(e)) : undefined
  if (fresh) return fresh
  const bare = [...bareWalls(after)].find((w) => !was.bare.has(w))
  if (bare) return `no roof over ${bare}`
  return null
}

export function tried(t: Tally, house: string, m: Model, edit: Edit, must: boolean, compiled = true): Model | null {
  const said = `${house} ${JSON.stringify(edit)}`
  let r: ReturnType<typeof performEdit>
  try {
    r = performEdit(m, edit, 7)
  } catch (e) {
    t.wrong.push(`${said}: threw ${(e as Error).stack?.split('\n').slice(0, 3).join(' ')}`)
    return null
  }
  if (!r.ok) {
    // a spacing between two whole numbers of rafters gives the same rafters
    if (r.refusal.code === 'NOTHING_CHANGED' && edit.type === 'SET' && 'spacing' in edit.values) return null
    if (must || r.refusal.code === 'INVALID_MODEL' || r.refusal.code === 'INTERNAL') t.wrong.push(`${said}: refused ${JSON.stringify(r.refusal)}`)
    else t.refused++
    return null
  }
  const fault = faultOf(m, r.model, compiled || ALL)
  if (fault) {
    t.wrong.push(`${said}: ${fault}`)
    return null
  }
  t.ok++
  return r.model
}

export const sheetOf = (m: Model, id: string): EditSheet | null => EDITORS.find((e) => e.takes(m, id))?.sheet(m, id) ?? null

/** The sheet's numbers at their ends and between, its choices, its actions; what a limit allows must work. */
export function exercise(t: Tally, house: string, m: Model, id: string): EditSheet | null {
  const sheet = sheetOf(m, id)
  if (!sheet) {
    t.wrong.push(`${house} ${id}: no sheet`)
    return null
  }
  for (const p of sheet.params) {
    if (p.min !== undefined && p.max !== undefined && typeof p.value === 'number') {
      if (p.value < p.min - 1e-6 || p.value > p.max + 1e-6) t.wrong.push(`${house} ${id}.${p.key}: ${p.value} outside ${p.min}…${p.max}`)
      for (const [v, must] of [[p.min, true], [p.type === 'COUNT' ? Math.round((p.min + p.max) / 2) : (p.min + p.max) / 2, false], [p.max, true]] as const) {
        if (Math.abs(v - p.value) > 1e-4) tried(t, house, m, { type: 'SET', target: id, values: { [p.key]: v } }, must, must)
      }
    }
    for (const o of p.options ?? []) if (o !== p.value) tried(t, house, m, { type: 'SET', target: id, values: { [p.key]: o } }, false, p.group !== 'LOOK')
    if (p.type === 'TOGGLE') tried(t, house, m, { type: 'SET', target: id, values: { [p.key]: p.value !== true } }, false)
    if (p.type === 'COLOUR') tried(t, house, m, { type: 'SET', target: id, values: { [p.key]: '#a03020' } }, true, false)
  }
  for (const a of sheet.actions) {
    if (a.code === 'SPLIT') continue
    tried(t, house, m, { type: a.code, target: id } as Edit, a.code === 'REMOVE')
  }
  return sheet
}

/** The members of timber frames: a frame is tried by itself, not by each of its sticks. */
const sticksOf = (m: Model): Set<string> => new Set(m.assemblies.flatMap((a) => (a.kind === 'PERGOLA' ? [...a.postIds, ...a.primaryBeamIds, ...a.secondaryBeamIds] : [])))

/** The objects an editor of the family [kinds] takes, each once however many of its parts can be tapped. */
export function objectsOf(m: Model, kinds: readonly string[], ids: readonly string[]): string[] {
  const seen = new Set<string>()
  const sticks = sticksOf(m)
  return ids.filter((id) => {
    if (sticks.has(id)) return false
    const editor = EDITORS.find((e) => e.takes(m, id))
    const s = editor?.sheet(m, id)
    if (!s || !kinds.includes(s.kind)) return false
    const key = JSON.stringify([s.kind, s.params, s.handles.map((h) => h.at)])
    if (seen.has(key)) return false
    seen.add(key)
    return true
  })
}

export const pointOn = (m: Model, planeId: string, a = 0.5, b = 0.5): { x: number; y: number; z: number } => {
  const p = m.roofPlanes.find((x) => x.id === planeId)
  if (!p) throw new Error(planeId)
  const c = p.boundary.reduce((s, q) => ({ x: s.x + q.x / p.boundary.length, z: s.z + q.z / p.boundary.length }), { x: 0, z: 0 })
  const v = p.boundary[0]
  const at = { x: c.x + (v.x - c.x) * (0.5 - a), z: c.z + (v.z - c.z) * (0.5 - b) }
  return { x: at.x, y: roofPlaneTopAt(p, at.x, at.z), z: at.z }
}

export function add(t: Tally, house: string, m: Model, what: string, host: string | null, at: { x: number; y: number; z: number }, must = false): Model | null {
  if (!ADDITIONS.some((a) => a.code === what && a.fits(m, host))) {
    if (must) t.wrong.push(`${house}: ${what} does not fit ${host}`)
    return null
  }
  return tried(t, house, m, { type: 'ADD', what, ...(host ? { host } : {}), at }, must)
}

export const report = (name: string, t: Tally): string => `${name}: ${t.ok} done, ${t.refused} refused, ${t.wrong.length} wrong`

export const finish = (name: string, t: Tally): void => {
  process.stdout.write(`${report(name, t)}\n`)
  if (t.wrong.length > 0) throw new Error(`${name}:\n${t.wrong.slice(0, 80).join('\n')}`)
  if (t.ok === 0) throw new Error(`${name}: nothing was tried`)
}

/** The middle of every exterior wall's face that is long enough to put something against. */
export const faces = (m: Model): Array<{ id: string; at: { x: number; y: number; z: number } }> => {
  const dormers = new Set(m.assemblies.flatMap((a) => (a.kind === 'DORMER' ? a.wallIds : [])))
  return m.walls
    .filter((w) => w.kind === 'EXTERIOR' && !dormers.has(w.id) && Math.hypot(w.end.x - w.start.x, w.end.z - w.start.z) > 3)
    .map((w) => ({ id: w.id, at: { x: (w.start.x + w.end.x) / 2, y: (m.levels.find((l) => l.id === w.levelId)?.elevation ?? 0) + w.baseOffset + 1, z: (w.start.z + w.end.z) / 2 } }))
}

/** A place on the plot well away from the house. */
export const far = (m: Model): { x: number; y: number; z: number } => ({ x: Math.max(...m.walls.map((w) => w.start.x)) + 6, y: 0, z: Math.max(...m.walls.map((w) => w.start.z)) + 6 })

/** What an edit made, each thing once: a frame by itself, not by its sticks. */
export const fresh = (a: Model, b: Model): string[] => {
  const seen = new Set<string>()
  return (['assemblies', 'terraces', 'balconies', 'platforms', 'stepRuns', 'railings', 'linearSolids'] as const)
    .flatMap((k) => b[k].filter((o) => !(a[k] as Array<{ id: string }>).some((x) => x.id === o.id)).map((o) => o.id))
    .filter((id) => {
      if (sticksOf(b).has(id)) return false
      const editor = EDITORS.find((e) => e.takes(b, id))
      const s = editor?.sheet(b, id)
      const key = s ? JSON.stringify([s.kind, s.params, s.handles.map((h) => h.at)]) : id
      return s !== null && s !== undefined && !seen.has(key) && seen.add(key) !== undefined
    })
}
