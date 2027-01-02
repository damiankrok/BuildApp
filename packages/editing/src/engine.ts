/**
 * The editing session of one house: answers `EditRequest`s, keeps the log and writes what follows from it.
 *
 * Files of the house in `work`: `edits.json` is the truth and is written first; `model.json` and `scene.json` are what
 * replaying it on the delivered model gives, for the app to open without the engine. With no edits left the two derived
 * files go away and the delivered scene stands.
 *
 * The log is a list of steps, a RESET among them: taking one back is dropping the last step that applies. A step that no
 * longer applies (the delivered house changed under it) is passed over, kept in the log and reported.
 */
import { isFront } from './fronts.js'
import { createHash } from 'node:crypto'
import { existsSync, mkdirSync, readFileSync, renameSync, rmSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'
import { compileBuilding, wallBeams, type CompiledScene } from '@buildapp/geometry'
import { buildMobileSceneBundle, mobileSceneText, serializeBundle } from '@buildapp/mobile-scene'
import { findObject, loadModel, OBJECT_COLLECTIONS, parseModel, serializeModel, type CanonicalBuildingModel } from '@buildapp/model'
import type { Refusal } from './editor.js'
import { featureLines, sceneDifference, storeyDifference, withoutPieces } from './lines.js'
import { objectOf } from './faces.js'
import { legAt } from './frame-parts.js'
import { facadeAt, facadeOf, lightScene, ownZone, paintTarget, slopeEdges, withFacade, zoneAt } from './facades.js'
import { coveringOf, coveringUnder } from './roofs.js'
import { changesOf } from './changes.js'
import { planOf } from './plan-view.js'
import { additionsFor, editorOf, performEdit } from './perform.js'
import { readPlanPicture } from './plan-picture.js'
import { twinOf } from './symmetry.js'
import { buildSketch, SKETCH_SCHEMA, type HouseSketch } from './sketch.js'
import type { SketchedHouse, Edit, EditNotice, EditPlan, EditReply, EditRequest, EditSheet, EditState, Vec3 } from './protocol.js'

export const EDIT_LOG_SCHEMA = 'buildapp.house-edits'
export const EDIT_LOG_VERSION = 1

/** One step of the log. `serial`: the number new objects' ids carry; it is never given twice in a house's life. */
export type LogStep = { serial: number; edit: Edit | { type: 'RESET' } }

export type EditLog = {
  schema: typeof EDIT_LOG_SCHEMA
  schemaVersion: number
  base: { modelId: string; sha256: string }
  /** Which program derived `model.json` and `scene.json`: another one derives them again. */
  engine: string
  nextSerial: number
  revision: number
  steps: LogStep[]
}

type Held = { step: LogStep; applied: boolean; refusal?: Refusal }

const sha256 = (text: string): string => createHash('sha256').update(text, 'utf8').digest('hex')

/** Whole or not at all: a program stopped halfway leaves the file that was there. */
function writeWhole(path: string, text: string): void {
  const temporary = `${path}.tmp`
  writeFileSync(temporary, text, 'utf8')
  renameSync(temporary, path)
}

/** The model as it stood after each applied step, so taking one back is choosing the one before. */
type Point = { model: CanonicalBuildingModel; held: Held[] }

class Refused extends Error {
  constructor(readonly refusal: Refusal) {
    super(refusal.code)
  }
}

/** `PREVIEW.solid` for the house as it stands, no storey open. */
export const WHOLE_HOUSE = '*'

export class HouseEditorEngine {
  private base: CanonicalBuildingModel | null = null
  private baseSha = ''
  private work = ''
  private now: Point = { model: null as unknown as CanonicalBuildingModel, held: [] }
  private past: Point[] = []
  private future: Point[] = []
  private nextSerial = 1
  private revision = 0
  private full: { of: CanonicalBuildingModel; scene: CompiledScene } | null = null
  private sheets = new Map<string, EditSheet>()
  private sheetsOf: CanonicalBuildingModel | null = null

  constructor(private readonly program = 'source') {}

  handle(request: EditRequest): EditReply {
    try {
      return { id: request.id, ...this.answer(request) } as EditReply
    } catch (error) {
      if (error instanceof Refused) return { id: request.id, ok: false, refusal: error.refusal }
      process.stderr.write(`house editor: ${(error as Error)?.stack ?? String(error)}\n`)
      return { id: request.id, ok: false, refusal: { code: 'INTERNAL' } }
    }
  }

  private sketched(sketch: HouseSketch, work: string): SketchedHouse {
    if (sketch?.schema !== SKETCH_SCHEMA || sketch.schemaVersion !== 1) throw new Refused({ code: 'UNSUPPORTED_SHAPE' })
    const built = buildSketch(sketch)
    if (!built.ok) throw new Refused(built.refusal)
    mkdirSync(work, { recursive: true })
    const model = serializeModel(built.model)
    // compiled from what is written, so the scene and the file say the same
    const bundle = buildMobileSceneBundle(parseModel(model))
    const scene = serializeBundle(bundle)
    writeWhole(join(work, 'model.json'), model)
    writeWhole(join(work, 'scene.json'), scene)
    return { model: join(work, 'model.json'), scene: join(work, 'scene.json'), sceneSha256: sha256(scene), contentHash: bundle.contentHash, modelHash: sha256(model), notices: built.notices }
  }

  get model(): CanonicalBuildingModel {
    if (!this.base) throw new Refused({ code: 'INTERNAL' })
    return this.now.model
  }

  private answer(request: EditRequest): Record<string, unknown> {
    switch (request.op) {
      case 'OPEN':
        return { ok: true, state: this.open(request.model, request.work) }
      case 'INSPECT':
        return { ok: true, sheet: this.inspected(request.target, request.at, request.paint === true) }
      case 'PREVIEW':
        return { ok: true, preview: this.preview(request.edit, request.solid) }
      case 'APPLY':
        return { ok: true, state: this.apply(request.edit) }
      case 'UNDO':
        return { ok: true, state: this.undo() }
      case 'REDO':
        return { ok: true, state: this.redo() }
      case 'RESET':
        return { ok: true, state: this.reset() }
      case 'SKETCH':
        return { ok: true, sketched: this.sketched(request.sketch, request.work) }
      case 'READ_PLAN': {
        const data = readFileSync(request.picture)
        if (!(request.width > 0 && request.height > 0) || data.length !== request.width * request.height * 4) throw new Refused({ code: 'UNSUPPORTED_SHAPE' })
        return { ok: true, read: readPlanPicture({ width: request.width, height: request.height, data }) }
      }
      case 'ADDITIONS':
        return { ok: true, additions: additionsFor(this.model, null) }
      case 'PLAN':
        return { ok: true, plan: this.plan(request.edit, request.delivered === true) }
      case 'CHANGES':
        return { ok: true, changes: changesOf(this.base ?? this.model, this.model, this.standing()) }
      default:
        throw new Refused({ code: 'INTERNAL' })
    }
  }

  // -- opening ----------------------------------------------------------------

  private open(modelPath: string, work: string): EditState {
    const text = readFileSync(modelPath, 'utf8')
    const loaded = loadModel(text)
    if (!loaded.ok) throw new Refused({ code: 'INVALID_MODEL' })
    mkdirSync(work, { recursive: true })
    this.base = loaded.model
    this.baseSha = sha256(text)
    this.work = work
    this.past = []
    this.future = []
    this.now = { model: loaded.model, held: [] }
    this.full = this.sheetsOf = null
    this.nextSerial = 1
    this.revision = 0
    const log = this.readLog()
    if (log) {
      this.nextSerial = log.nextSerial
      this.revision = log.revision
      for (const step of log.steps) this.replay(step)
    }
    const skipped = this.now.held.filter((h) => !h.applied)
    const notices: EditNotice[] = skipped.length > 0 ? [{ code: 'EDITS_SKIPPED', count: skipped.length }] : []
    if (this.edited()) {
      const sceneStands = log !== null && log.engine === this.program && log.base.sha256 === this.baseSha && this.modelFileStands()
      if (!sceneStands) this.write()
    }
    return this.state({ changed: [], created: [], removed: [] }, notices, null)
  }

  private replay(step: LogStep): void {
    const { model, held } = this.now
    if (step.edit.type === 'RESET') {
      this.past.push(this.now)
      this.now = { model: this.base as CanonicalBuildingModel, held: [...held, { step, applied: true }] }
      return
    }
    let refusal: Refusal
    try {
      const r = performEdit(model, step.edit, step.serial)
      if (r.ok) {
        this.past.push(this.now)
        this.now = { model: r.model, held: [...held, { step, applied: true }] }
        return
      }
      refusal = r.refusal
    } catch (error) {
      process.stderr.write(`house editor: an edit of the log failed: ${(error as Error)?.stack ?? String(error)}\n`)
      refusal = { code: 'INTERNAL' }
    }
    // passed over: it goes with the step before it, so taking that one back never brings it into play
    this.now = { model, held: [...held, { step, applied: false, refusal }] }
  }

  private readLog(): EditLog | null {
    const path = join(this.work, 'edits.json')
    if (!existsSync(path)) return null
    const text = readFileSync(path, 'utf8')
    try {
      const log = JSON.parse(text) as EditLog
      if (log.schema !== EDIT_LOG_SCHEMA || !(log.schemaVersion <= EDIT_LOG_VERSION) || !Array.isArray(log.steps)) throw new Error(`not a log this program reads: ${String(log.schema)} ${String(log.schemaVersion)}`)
      const highest = log.steps.reduce((n, s) => Math.max(n, s.serial), 0)
      return { ...log, nextSerial: Math.max(log.nextSerial ?? 1, highest + 1), revision: log.revision ?? 0 }
    } catch (error) {
      // never thrown away: set aside under another name, and the house opens as it was delivered
      process.stderr.write(`house editor: edits.json could not be read: ${String(error)}\n`)
      renameSync(path, join(this.work, `edits.unread-${sha256(text).slice(0, 8)}.json`))
      return null
    }
  }

  private modelFileStands(): boolean {
    const path = join(this.work, 'model.json')
    return existsSync(join(this.work, 'scene.json')) && existsSync(path) && readFileSync(path, 'utf8') === serializeModel(this.now.model)
  }

  // -- asking -----------------------------------------------------------------

  /** [at]: the point of the house a finger is on. A zone there, or a part of a thing made of parts, is meant before the thing. */
  private inspected(target: string, at: Vec3 | undefined, paint: boolean): EditSheet {
    const model = this.model
    const faced = model.walls.some((w) => w.id === objectOf(target)) || model.surfaceRegions.some((r) => r.id === target)
    const own = model.surfaceRegions.find((r) => r.id === target)
    if (own?.spread) return this.sheet(target)
    const zone = at && faced ? zoneAt(model, at) : null
    if (zone) return this.sheet(zone.id)
    // the surface that is painted: of a side of the house, whatever of it was hit
    const held = [model.walls, model.surfaceRegions, model.wallPanels, model.roofs, model.balconies].some((l) => l.some((o) => o.id === objectOf(target))) || wallBeams(model).has(objectOf(target))
    if (at && paint && held && !(own && ownZone(own))) {
      const meant = paintTarget(model, at)
      if (meant) return withFacade(model, this.sheet(meant.target), meant.facade)
    }
    const sheet = this.sheet((at && legAt(model, target, at)) ?? (paint ? coveringUnder(model, target) : null) ?? target)
    if (paint && sheet.kind === 'ROOF') {
      // its covering, and no more: what else hangs on a roof is not painted with it
      const outline = slopeEdges(model, coveringOf(model, sheet.target))
      return outline.length > 0 ? { ...sheet, outline } : sheet
    }
    const wall = model.walls.find((w) => w.id === objectOf(sheet.target) && w.kind === 'EXTERIOR')
    if (!wall) return sheet
    const hit = at ? facadeAt(model, at) : null
    return withFacade(model, sheet, hit?.wallId === wall.id ? hit : facadeOf(model, wall.id, 'OUTER'))
  }

  private sheet(target: string): EditSheet {
    const model = this.model
    if (this.sheetsOf !== model) {
      this.sheets.clear()
      this.sheetsOf = model
    }
    const known = this.sheets.get(target)
    if (known) return known
    if (!isFront(target) && !findObject(model, objectOf(target))) throw new Refused({ code: 'UNKNOWN_TARGET', target })
    const sheet = editorOf(model, target)?.sheet(model, target)
    if (!sheet) throw new Refused({ code: 'NOT_EDITABLE', target })
    const twin = twinOf(model, objectOf(target), editorOf)
    const whole = { ...sheet, ...(twin !== undefined ? { twin, actions: [...sheet.actions, { code: 'PAIR' as const }] } : {}), additions: [...new Set([...sheet.additions, ...additionsFor(model, objectOf(target))])] }
    this.sheets.set(target, whole)
    return whole
  }

  /** The edit with its numbers inside the limits the sheet states, to a millimetre; what is logged is what was done. */
  private within(edit: Edit): { edit: Edit; notices: EditNotice[] } {
    if (edit.type !== 'SET') return { edit, notices: [] }
    const notices: EditNotice[] = []
    const values: Record<string, number | string | boolean | null> = {}
    const sheet = this.sheet(edit.target)
    // a number only a handle sets has its limits there
    const params = new Map<string, { min?: number; max?: number }>([...sheet.handles.flatMap((h) => h.axes.map((a) => [a.param, a] as const)), ...sheet.params.map((p) => [p.key, p] as const)])
    for (const [key, value] of Object.entries(edit.values)) {
      if (typeof value !== 'number') {
        values[key] = value
        continue
      }
      if (!Number.isFinite(value)) throw new Refused({ code: 'OUT_OF_RANGE', target: edit.target })
      const p = params.get(key)
      let v = Math.round(value * 1000) / 1000
      if (p?.min !== undefined && v < p.min - 1e-9) v = p.min
      if (p?.max !== undefined && v > p.max + 1e-9) v = p.max
      if (Math.abs(v - value) > 6e-4) notices.push({ code: 'VALUE_LIMITED', target: edit.target, value: v })
      values[key] = v
    }
    return { edit: { ...edit, values }, notices }
  }

  private fullScene(model: CanonicalBuildingModel): CompiledScene {
    if (this.full?.of !== model) this.full = { of: model, scene: compileBuilding(model) }
    return this.full.scene
  }

  private preview(asked: Edit, storey?: string): Extract<EditReply, { preview: unknown }>['preview'] {
    const model = this.model
    const { edit, notices } = this.within(asked)
    const r = performEdit(model, edit, this.nextSerial)
    if (!r.ok) throw new Refused(r.refusal)
    const before = lightScene(model)
    // the edit has been checked: it brings no error the house did not have
    const after = lightScene(r.model, before.meshes.length > 0)
    const d = sceneDifference(before, after)
    const whole = storey === WHOLE_HOUSE
    const told = storey === undefined ? null : storeyDifference(before, after, d, whole ? null : storey)
    if (told && whole) {
      // boards lie on a deck one by one: in the app's own house they are pieces
      const laid = new Set(r.model.terraces.filter((t) => t.cover).map((t) => t.id))
      told.solids = told.solids.filter((s) => !laid.has(s.id))
      told.hidden = told.hidden.filter((id) => !laid.has(id))
    }
    const shown = new Set([...(told?.solids ?? []).map((s) => s.id), ...(told?.moved ?? []).map((m) => m.id)])
    return {
      ...(whole ? { lines: featureLines(after, new Set([...d.changed, ...d.created].filter((id) => !shown.has(id)))) } : storey === undefined
        ? { lines: featureLines(after, new Set([...d.changed, ...d.created])) }
        : { lines: [], plan: planOf(r.model) }),
      hidden: [...d.changed, ...d.removed],
      ...(told ?? {}),
      values: edit.type === 'SET' ? edit.values : edit.type === 'ADD' ? (edit.values ?? {}) : {},
      notices: [...notices, ...(r.notices ?? [])],
    }
  }

  /** Works out no solid: a plan with an edit in it is cheap enough for every move of a finger. */
  private plan(asked: Edit | undefined, delivered: boolean): EditPlan {
    const model = this.model
    if (delivered) return planOf(this.base ?? model)
    if (!asked) return planOf(model)
    const r = performEdit(model, this.within(asked).edit, this.nextSerial)
    if (!r.ok) throw new Refused(r.refusal)
    return planOf(r.model)
  }

  /** The steps that stand on the delivered model now. */
  private standing(): LogStep[] {
    const { held } = this.now
    const steps = held.filter((h) => h.applied).map((h) => h.step)
    return steps.slice(steps.map((s) => s.edit.type).lastIndexOf('RESET') + 1)
  }

  // -- changing ---------------------------------------------------------------

  private apply(asked: Edit): EditState {
    const model = this.model
    const { edit, notices } = this.within(asked)
    const serial = this.nextSerial
    const r = performEdit(model, edit, serial)
    if (!r.ok) throw new Refused(r.refusal)
    const broken = this.brokenGeometry(model, r.model)
    if (broken) throw new Refused(broken)
    const before = this.now
    this.nextSerial = serial + 1
    this.past.push(before)
    this.future = []
    this.now = { model: r.model, held: [...before.held, { step: { serial, edit }, applied: true }] }
    return this.moved(model, [...notices, ...(r.notices ?? [])], r.select ?? null)
  }

  /** Geometry the compiler could not build, that it could before the edit. */
  private brokenGeometry(before: CanonicalBuildingModel, after: CanonicalBuildingModel): Refusal | null {
    const errors = this.newErrors(this.fullScene(before), this.compiledNext(after))
    return errors.length > 0 ? { code: 'INVALID_MODEL', ...(errors[0].objectId ? { target: errors[0].objectId } : {}) } : null
  }

  private next: { of: CanonicalBuildingModel; scene: CompiledScene } | null = null

  private compiledNext(model: CanonicalBuildingModel): CompiledScene {
    if (this.next?.of !== model) this.next = { of: model, scene: compileBuilding(model) }
    return this.next.scene
  }

  private newErrors(before: CompiledScene, after: CompiledScene): CompiledScene['diagnostics'] {
    const known = new Set(before.diagnostics.filter((d) => d.severity === 'ERROR').map((d) => `${d.code}|${d.objectId ?? ''}`))
    return after.diagnostics.filter((d) => d.severity === 'ERROR' && !known.has(`${d.code}|${d.objectId ?? ''}`))
  }

  private undo(): EditState {
    const from = this.model
    const point = this.past.pop()
    if (!point) throw new Refused({ code: 'NOTHING_CHANGED' })
    this.future.push(this.now)
    this.now = point
    return this.moved(from, [], null)
  }

  private redo(): EditState {
    const from = this.model
    const point = this.future.pop()
    if (!point) throw new Refused({ code: 'NOTHING_CHANGED' })
    this.past.push(this.now)
    this.now = point
    return this.moved(from, [], null)
  }

  private reset(): EditState {
    const from = this.model
    if (!this.edited()) throw new Refused({ code: 'NOTHING_CHANGED' })
    const serial = this.nextSerial++
    this.past.push(this.now)
    this.future = []
    this.now = { model: this.base as CanonicalBuildingModel, held: [...this.now.held, { step: { serial, edit: { type: 'RESET' } }, applied: true }] }
    return this.moved(from, [], null)
  }

  // -- what follows -----------------------------------------------------------

  /** Whether an edit stands on the delivered model: its own steps after the last RESET. */
  private edited(): boolean {
    return this.editCount() > 0
  }

  private editCount(): number {
    const { held } = this.now
    let n = 0
    for (let i = held.length - 1; i >= 0 && held[i].step.edit.type !== 'RESET'; i--) if (held[i].applied) n++
    return n
  }

  private moved(from: CanonicalBuildingModel, notices: EditNotice[], select: string | null): EditState {
    this.revision++
    const old = this.fullScene(from)
    const scene = this.compiledNext(this.now.model)
    this.write(scene)
    this.full = { of: this.now.model, scene }
    this.next = null
    const drawn = sceneDifference(old, scene)
    const records = modelDifference(from, this.now.model)
    const created = [...new Set([...records.created, ...drawn.created])]
    const removed = [...new Set([...records.removed, ...drawn.removed.filter((id) => !findObject(this.now.model, id))])]
    const apart = new Set([...created, ...removed])
    return this.state({ created, removed, changed: [...new Set([...records.changed, ...drawn.changed])].filter((id) => !apart.has(id)) }, notices, select)
  }

  private write(scene?: CompiledScene): void {
    const log: EditLog = {
      schema: EDIT_LOG_SCHEMA,
      schemaVersion: EDIT_LOG_VERSION,
      base: { modelId: (this.base as CanonicalBuildingModel).id, sha256: this.baseSha },
      engine: this.program,
      nextSerial: this.nextSerial,
      revision: this.revision,
      steps: this.now.held.map((h) => h.step),
    }
    writeWhole(join(this.work, 'edits.json'), `${JSON.stringify(log, null, 1)}\n`)
    const modelFile = join(this.work, 'model.json')
    const sceneFile = join(this.work, 'scene.json')
    if (!this.edited()) {
      rmSync(sceneFile, { force: true })
      rmSync(modelFile, { force: true })
      return
    }
    const compiled = scene ?? this.fullScene(this.now.model)
    writeWhole(sceneFile, mobileSceneText(this.now.model, { scene: compiled }))
    writeWhole(modelFile, serializeModel(this.now.model))
  }

  private state(d: { changed: string[]; created: string[]; removed: string[] }, notices: EditNotice[], select: string | null): EditState {
    return {
      revision: this.revision,
      editCount: this.editCount(),
      canUndo: this.past.length > 0,
      canRedo: this.future.length > 0,
      scene: this.edited() ? join(this.work, 'scene.json') : null,
      ...d,
      notices,
      select,
    }
  }
}

/** The objects whose record differs between two models. */
export function modelDifference(before: CanonicalBuildingModel, after: CanonicalBuildingModel): { changed: string[]; created: string[]; removed: string[] } {
  const changed: string[] = []
  const created: string[] = []
  const removed: string[] = []
  for (const collection of OBJECT_COLLECTIONS) {
    if (before[collection] === after[collection]) continue
    const old = new Map((before[collection] as readonly { id: string }[]).map((o) => [o.id, o]))
    for (const o of after[collection] as readonly { id: string }[]) {
      const was = old.get(o.id)
      if (!was) created.push(o.id)
      else if (was !== o && JSON.stringify(was) !== JSON.stringify(o)) changed.push(o.id)
      old.delete(o.id)
    }
    removed.push(...old.keys())
  }
  return { changed, created, removed }
}
