/**
 * Every object of a house that can be edited, every one of its handles at its least, in the middle and at its most, every
 * other number, choice and action: what comes out is a house, or a refusal in words.
 *
 * OK: the edit gave a valid house the compiler builds, closed as it was. REFUSED: it was refused where it may be (a place
 * that is taken, a shape that does not fit). WRONG: a handle's own limit refused, a house left broken or open, a crash.
 */
import { compileBuilding, HAIRLINE_M, type CompiledScene } from '@buildapp/geometry'
import { OBJECT_COLLECTIONS, validateModel, type CanonicalBuildingModel } from '@buildapp/model'
import type { Edit, EditSheet } from '../../src/index.js'
import { withoutPieces } from '../../src/lines.js'
import { additionsFor, editorOf, performEdit } from '../../src/perform.js'
import { HOUSE_EDITORS } from '../../src/registry.js'
import type { House } from './houses.js'
import { enclosed } from './shell.js'

export type Tally = { ok: number; refused: number; wrong: number }
export type Sweep = { tallies: Map<string, Tally>; wrong: string[]; irreversible: string[]; reversible: number }

const errorsOf = (s: CompiledScene): Set<string> => new Set(s.diagnostics.filter((d) => d.severity === 'ERROR').map((d) => `${d.code}|${d.objectId ?? ''}`))

/** The numbers of the geometry in a fixed order, and everything that is not a number: what an edit and its opposite give back. */
function shapeOf(m: CanonicalBuildingModel): { words: string; numbers: number[] } {
  const numbers: number[] = []
  const words = JSON.stringify({ walls: m.walls, openings: m.openings, slabs: m.slabs, levels: m.levels, balconies: m.balconies, terraces: m.terraces, chimneys: m.chimneys }, (k, v) => {
    // a roof stated over a rectangle may be stated plane by plane after an edit: what a wall dies into is the roof tests' to hold
    if (k === 'evidence' || k === 'tags' || k === 'name' || k === 'topProfile') return undefined
    if (typeof v !== 'number') return v
    numbers.push(v)
    return 0
  })
  return { words, numbers }
}

/**
 * The same shape to two millimetres: a sheet states its numbers to one. A partition's end drawn back to the wall it was
 * measured a hair short of stands against it.
 */
function sameShape(a: CanonicalBuildingModel, b: CanonicalBuildingModel, within = 0.002): boolean {
  const x = shapeOf(a)
  const y = shapeOf(b)
  return x.words === y.words && x.numbers.every((v, i) => Math.abs(v - y.numbers[i]) < within)
}

/** Numbers that are asked for as a way to go, not as a size: the way back is the same with the other sign. */
const WAYS = new Set(['push', 'offsetStart', 'offsetEnd'])

/** Distances that end where the place along the wall, tried already, ends. */
const SAME_WAY = new Set(['distanceStart', 'distanceEnd', 'distanceOpening'])

export function sweep(house: House, options: { kinds?: ReadonlySet<string>; own?: boolean } = {}): Sweep {
  const { model } = house
  const out: Sweep = { tallies: new Map(), wrong: [], irreversible: [], reversible: 0 }
  const known = errorsOf(compileBuilding(withoutPieces(model)))
  const closed = enclosed(model)
  const seen = new Map<string, number>()

  const attempt = (label: string, edit: Edit, must: boolean): CanonicalBuildingModel | null => {
    const tally = out.tallies.get(label) ?? { ok: 0, refused: 0, wrong: 0 }
    out.tallies.set(label, tally)
    const wrong = (why: string): null => {
      tally.wrong++
      out.wrong.push(`${house.key} ${JSON.stringify(edit)}: ${why}`)
      return null
    }
    let r: ReturnType<typeof performEdit>
    try {
      r = performEdit(model, edit, 1)
    } catch (error) {
      return wrong(`threw ${(error as Error).stack?.split('\n').slice(0, 3).join(' ')}`)
    }
    if (!r.ok) {
      if (r.refusal.code === 'NOTHING_CHANGED') tally.ok++
      else if (must || r.refusal.code === 'INVALID_MODEL' || r.refusal.code === 'INTERNAL') return wrong(JSON.stringify(r.refusal))
      else tally.refused++
      return null
    }
    const scene = compileBuilding(withoutPieces(r.model))
    const fresh = [...errorsOf(scene)].filter((e) => !known.has(e))
    if (fresh.length > 0) return wrong(`not built: ${fresh[0]}`)
    if (r.model.walls !== model.walls || r.model.wallJunctions !== model.wallJunctions) {
      const now = enclosed(r.model)
      for (const [level, area] of closed) if ((now.get(level) ?? 0) < area * 0.3) return wrong(`open: ${level} closes ${(now.get(level) ?? 0).toFixed(1)} of ${area.toFixed(1)} m²`)
    }
    tally.ok++
    return r.model
  }

  // an opening and the unit in it are one sheet: the unit speaks for both
  const filled = new Set([...model.windows, ...model.doors].map((x) => x.openingId))
  for (const collection of OBJECT_COLLECTIONS) {
    for (const object of model[collection] as readonly { id: string }[]) {
      if (filled.has(object.id)) continue
      const editor = editorOf(model, object.id)
      if (!editor || (options.own !== false && !HOUSE_EDITORS.includes(editor))) continue
      const sheet: EditSheet | null = editor.sheet(model, object.id)
      if (!sheet || (options.kinds && !options.kinds.has(sheet.kind))) continue
      const kind = sheet.kind
      const nth = seen.get(kind) ?? 0
      seen.set(kind, nth + 1)
      const set = (key: string, value: number | string | boolean): Edit => ({ type: 'SET', target: object.id, values: { [key]: value } })
      const handled = new Set<string>()
      for (const h of sheet.handles) {
        for (const a of h.axes) {
          if (handled.has(a.param)) continue
          handled.add(a.param)
          const middle = Math.round(((a.min + a.max) / 2) * 100) / 100
          for (const [i, v] of [a.min, middle, a.max].entries()) {
            // a partition may be carried past a door it cannot stop at, by itself or as the side of a room
            const side = kind === 'ROOM' && a.param.startsWith('edge')
            // how far a corner of the house goes is asked as the finger goes, and it stops at the last place the house takes
            const corner = /^corner[12](Out|Along)$/.test(a.param) && sheet.params.some((p) => p.key === a.param)
            const next = attempt(`${kind} ${a.param}`, set(a.param, v), a.param !== 'rotation' && !corner && !(i === 1 && side) && !(i === 1 && a.param === 'push' && (kind === 'PARTITION' || sheet.actions.some((x) => x.code === 'REMOVE'))))
            // turned across a narrow room a partition is cut to fit: only the journal gives its old length back
            if (!next || i !== 1 || a.param === 'rotation' || corner) continue
            const was = WAYS.has(a.param) || /^(corner|edge)[1-8]/.test(a.param) || side ? -v : ((sheet.params.find((p) => p.key === a.param)?.value as number) ?? 0)
            const back = performEdit(next, set(a.param, was), 2)
            if (!back.ok && back.refusal.code === 'NOTHING_CHANGED') out.reversible++
            else if (!back.ok) out.irreversible.push(`${house.key} ${object.id} ${a.param} ${v}: ${JSON.stringify(back.refusal)}`)
            else if (!sameShape(back.model, model, kind === 'PARTITION' && a.param.startsWith('offset') ? HAIRLINE_M : undefined)) out.irreversible.push(`${house.key} ${object.id} ${a.param} ${v}: another shape`)
            else out.reversible++
          }
        }
      }
      for (const p of sheet.params) {
        if (p.type === 'CHOICE') {
          for (const option of nth < 2 ? (p.options ?? []) : (p.options ?? []).slice(0, 1)) attempt(`${kind} ${p.key}`, set(p.key, option), p.key !== 'headShape' && p.key !== 'module')
        } else if (p.type === 'COLOUR') {
          if (nth < 2) attempt(`${kind} ${p.key}`, set(p.key, '#123456'), true)
        } else if (typeof p.value === 'number' && !handled.has(p.key) && !SAME_WAY.has(p.key)) {
          for (const v of [p.min, p.max]) if (v !== undefined) attempt(`${kind} ${p.key}`, set(p.key, v), true)
        }
      }
      const wall = model.walls.find((w) => w.id === object.id)
      const level = wall && model.levels.find((l) => l.id === wall.levelId)
      const at = (share: number): { x: number; y: number; z: number } => (wall && level ? { x: wall.start.x + (wall.end.x - wall.start.x) * share, y: level.elevation + wall.baseOffset + 1.3, z: wall.start.z + (wall.end.z - wall.start.z) * share } : { x: 0, y: 0, z: 0 })
      for (const action of sheet.actions) {
        const edit: Edit = action.code === 'PART' ? { type: 'ADD', what: 'FACADE_ZONE', host: object.id, at: at(0.5), values: { zoneShape: 'ARCH' } } : action.code === 'SPLIT' ? { type: 'SPLIT', target: object.id, at: at(0.5) } : { type: action.code, target: object.id }
        const next = attempt(`${kind} ${action.code}`, edit, action.code === 'REMOVE' || action.code === 'DUPLICATE')
        if (!next || action.code !== 'SPLIT') continue
        // the part in hand pushed out and in: a bump-out and a recess, or a refusal
        for (const by of [0.8, -0.5]) {
          const select = performEdit(model, edit, 1)
          if (!select.ok || !select.select) continue
          const pushed = performEdit(next, { type: 'SET', target: select.select, values: { push: by } }, 2)
          const label = `${kind} SPLIT+push`
          const tally = out.tallies.get(label) ?? { ok: 0, refused: 0, wrong: 0 }
          out.tallies.set(label, tally)
          if (!pushed.ok) tally[pushed.refusal.code === 'INVALID_MODEL' ? 'wrong' : 'refused']++
          else if ([...errorsOf(compileBuilding(withoutPieces(pushed.model)))].some((e) => !known.has(e)) || [...enclosed(pushed.model)].some(([l, a]) => a < (closed.get(l) ?? 0) * 0.5)) {
            tally.wrong++
            out.wrong.push(`${house.key} ${JSON.stringify(edit)} then push ${by}: broken`)
          } else tally.ok++
        }
      }
      if (wall) for (const what of additionsFor(model, object.id).filter((c) => ['WALL', 'PARTITION', 'WINDOW', 'BALCONY_DOOR', 'DOOR', 'GARAGE_DOOR', 'PASSAGE', 'FACADE_ZONE'].includes(c))) attempt(`${kind} +${what}`, { type: 'ADD', what, host: object.id, at: at(0.3 + 0.1 * (nth % 5)) }, false)
    }
  }
  const last = validateModel(model)
  if (!last.ok) out.wrong.push(`${house.key}: the house given is not valid`)
  return out
}

export function told(sweeps: readonly Sweep[]): string {
  const all = new Map<string, Tally>()
  for (const s of sweeps) for (const [k, t] of s.tallies) {
    const a = all.get(k) ?? { ok: 0, refused: 0, wrong: 0 }
    all.set(k, { ok: a.ok + t.ok, refused: a.refused + t.refused, wrong: a.wrong + t.wrong })
  }
  const lines = [...all].sort().map(([k, t]) => `${k.padEnd(32)} ${String(t.ok).padStart(5)} ok ${String(t.refused).padStart(4)} refused ${String(t.wrong).padStart(4)} wrong`)
  const sum = [...all.values()].reduce((a, t) => ({ ok: a.ok + t.ok, refused: a.refused + t.refused, wrong: a.wrong + t.wrong }), { ok: 0, refused: 0, wrong: 0 })
  return [...lines, `${'all'.padEnd(32)} ${String(sum.ok).padStart(5)} ok ${String(sum.refused).padStart(4)} refused ${String(sum.wrong).padStart(4)} wrong; ${sweeps.reduce((a, s) => a + s.reversible, 0)} set and set back`].join('\n')
}
