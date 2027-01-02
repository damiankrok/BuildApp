/**
 * One edit on one model: the registry's editor does it, the result is checked as a whole, and what the owner set is
 * marked as the owner's. A pure function of the model, the edit and the edit's number, so replaying a log is repeating it.
 */
import { allObjectIds, findObject, type CanonicalBuildingModel, type Evidence } from '@buildapp/model'
import { checked } from './check.js'
import type { EditResult, KindEditor } from './editor.js'
import { withSerial } from './ids.js'
import { isFront } from './fronts.js'
import { FACE, faceOf, objectOf } from './faces.js'
import { bandsKept, isScope, paintedAcross, sidesTidied } from './facades.js'
import type { Edit } from './protocol.js'
import { reachesFollowed } from './frame-parts.js'
import { rejoined } from './joints.js'
import { floorsClosed } from './rooms.js'
import { ADDITIONS, EDITORS } from './registry.js'
import { screensFollowed } from './screens.js'
import { paired, twinsFollowed } from './symmetry.js'
import { metalFollowed } from './structure.js'

export const refuse = (code: string, target?: string, limit?: number): EditResult => ({ ok: false, refusal: { code, ...(target !== undefined ? { target } : {}), ...(limit !== undefined ? { limit } : {}) } })

export const editorOf = (model: CanonicalBuildingModel, id: string): KindEditor | undefined => EDITORS.find((e) => e.takes(model, id))

/** What can be put on [host] (null: on the bare plot), in the registry's order, each once. */
export const additionsFor = (model: CanonicalBuildingModel, host: string | null): string[] => [...new Set(ADDITIONS.filter((a) => a.fits(model, host)).map((a) => a.code))]

/** The model with [ids] marked as set by the owner; their source and note stay readable beside it. */
export function confirmedByOwner(model: CanonicalBuildingModel, ids: Iterable<string>): CanonicalBuildingModel {
  let out = model
  for (const id of ids) {
    const hit = findObject(out, id)
    if (!hit || hit.kind === 'material' || hit.kind === 'evidenceSource') continue
    const old = (hit.object as { evidence?: Evidence }).evidence
    if (old?.status === 'USER_CONFIRMED') continue
    const list = hit.collection === 'building' ? null : hit.collection
    const next = { ...hit.object, evidence: { ...old, status: 'USER_CONFIRMED' as const } }
    out = list === null ? { ...out, building: next as unknown as CanonicalBuildingModel['building'] } : { ...out, [list]: (out[list] as readonly { id: string }[]).map((o) => (o.id === id ? next : o)) }
  }
  return out
}

function run(model: CanonicalBuildingModel, edit: Edit): EditResult {
  if (edit.type === 'ADD') {
    const host = edit.host ?? null
    if (host !== null && !findObject(model, host)) return refuse('UNKNOWN_TARGET', host)
    const addition = ADDITIONS.find((a) => a.code === edit.what && a.fits(model, host))
    return addition ? addition.add(model, edit) : refuse('NOT_EDITABLE', host ?? undefined)
  }
  if (!isFront(edit.target) && !findObject(model, objectOf(edit.target))) return refuse('UNKNOWN_TARGET', edit.target)
  if (edit.type === 'PAIR') return edit.with && !findObject(model, objectOf(edit.with)) ? refuse('UNKNOWN_TARGET', edit.with) : paired(model, editorOf, objectOf(edit.target), edit.with ? objectOf(edit.with) : null)
  const editor = editorOf(model, edit.target)
  if (!editor) return refuse('NOT_EDITABLE', edit.target)
  switch (edit.type) {
    case 'SET': {
      const { scope, colour, finish, ...rest } = edit.values
      if (isScope(scope)) {
        const first = Object.keys(rest).length > 0 ? editor.set(model, edit.target, rest) : null
        if (first && !first.ok) return first
        const paint = paintedAcross(first?.model ?? model, edit.target, { scope, ...(colour !== undefined ? { colour } : {}), ...(finish !== undefined ? { finish } : {}) })
        return paint.ok && first?.notices ? { ...paint, notices: first.notices } : paint
      }
      const done = editor.set(model, edit.target, edit.values)
      // a thing with a new look of its own wears it on every side
      return done.ok && (colour !== undefined || finish !== undefined) ? { ...done, model: bandsKept(model, sidesTidied(done.model, objectOf(edit.target)), edit.target) } : done
    }
    case 'REMOVE':
      return editor.remove?.(model, edit.target, edit.span) ?? refuse('NOT_EDITABLE', edit.target)
    case 'DUPLICATE':
      return editor.duplicate?.(model, edit.target, edit.at) ?? refuse('NOT_EDITABLE', edit.target)
    case 'SPLIT':
      return editor.split?.(model, edit.target, edit.at) ?? refuse('NOT_EDITABLE', edit.target)
    case 'MIRROR':
      return editor.mirror?.(model, edit.target) ?? refuse('NOT_EDITABLE', edit.target)
  }
}

/** A finish an earlier edit made and nothing wears any more goes; the house's own stay. */
function withoutSpareMaterials(model: CanonicalBuildingModel): CanonicalBuildingModel {
  const made = model.materials.filter((m) => /^material-e\d+/.test(m.id))
  if (made.length === 0) return model
  const text = JSON.stringify({ ...model, materials: [] })
  const spare = new Set(made.filter((m) => !text.includes(`"${m.id}"`)).map((m) => m.id))
  return spare.size === 0 ? model : { ...model, materials: model.materials.filter((m) => !spare.has(m.id)) }
}

export function performEdit(model: CanonicalBuildingModel, edit: Edit, serial: number): EditResult {
  const alone = withSerial(serial, () => run(model, edit))
  if (!alone.ok) return alone
  // what it mirrors goes along, the other way round
  const both = edit.type === 'PAIR' ? alone : withSerial(serial, () => twinsFollowed(model, alone.model, editorOf, edit.type === 'ADD' ? '' : objectOf(edit.target)))
  if (!both.ok) return both
  const asked = { ...alone, model: both.model }
  const done = { ...asked, model: sidesTidied(asked.model) }
  // a post joined to what changed is joined to it as it is now, where that can stand
  const met = withSerial(serial, () => metalFollowed(model, screensFollowed(model, reachesFollowed(rejoined(model, done.model)))))
  const made = met !== done.model && checked(model, { ...done, model: met }).ok ? { ...done, model: met } : done
  const closed = floorsClosed(model, made.model)
  // a floor that cannot be drawn is no reason to refuse the edit
  const result = closed !== made.model && checked(model, { ...made, model: closed }).ok ? { ...made, model: closed } : made
  if (result.model === model || JSON.stringify(result.model) === JSON.stringify(model)) return refuse('NOTHING_CHANGED', edit.type === 'ADD' ? undefined : edit.target)
  const sound = checked(model, result)
  if (!sound.ok) return sound
  const had = new Set(allObjectIds(model))
  const created = allObjectIds(sound.model).filter((id) => !had.has(id))
  const own = edit.type === 'ADD' || edit.type === 'DUPLICATE' ? created : edit.type === 'REMOVE' ? [] : [...(edit.target.startsWith(FACE) ? (faceOf(model, objectOf(edit.target))?.walls ?? []).map((w) => w.id) : [objectOf(edit.target)]), ...created]
  return { ...sound, model: confirmedByOwner(withoutSpareMaterials(sound.model), own) }
}

