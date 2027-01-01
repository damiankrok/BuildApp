import { cpSync, existsSync, mkdtempSync, readFileSync, readdirSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { afterAll, describe, expect, it } from 'vitest'
import { buildMobileSceneBundle, loadBundle, serializeBundle } from '@buildapp/mobile-scene'
import { parseModel, serializeModel } from '@buildapp/model'
import { HouseEditorEngine, VOCABULARY, type EditReply, type EditSheet, type EditState } from '../src/index.js'
import { HOUSES, SCENES_DIR } from './support/houses.js'

const root = mkdtempSync(join(tmpdir(), 'house-edits-'))
afterAll(() => rmSync(root, { recursive: true, force: true }))
let n = 0
const place = (): string => join(root, `w${n++}`)
const house = HOUSES.find((h) => h.model.levels.length > 1 && h.model.rooms.length > 0 && h.model.wallRings.length > 1)!

const stateOf = (r: EditReply): EditState => {
  if (!r.ok || !('state' in r)) throw new Error(JSON.stringify(r))
  return r.state
}
const sheetOf = (r: EditReply): EditSheet => {
  if (!r.ok || !('sheet' in r)) throw new Error(JSON.stringify(r))
  return r.sheet
}
const refusalOf = (r: EditReply): string => (r.ok ? 'OK' : r.refusal.code)
const read = (work: string, name: string): string => readFileSync(join(work, name), 'utf8')

/** An outside wall that can be pushed, and a window of the house. */
const wall = house.model.wallRings[0].wallIds[1]
const window = house.model.windows.find((w) => house.model.openings.some((o) => o.id === w.openingId && o.sill > 0 && house.model.wallRings.some((r) => r.wallIds.includes(o.wallId))))!.id

function opened(work = place(), model = house.path, program = 'test'): { engine: HouseEditorEngine; state: EditState; work: string } {
  const engine = new HouseEditorEngine(program)
  return { engine, state: stateOf(engine.handle({ id: 1, op: 'OPEN', model, work })), work }
}

describe('the editing session', () => {
  it('opens a house nobody has edited without writing anything', () => {
    const { state, work } = opened()
    expect(state).toMatchObject({ revision: 0, editCount: 0, canUndo: false, canRedo: false, scene: null })
    expect(readdirSync(work)).toEqual([])
  })

  it('writes after many edits the scene a house never seen before would have, whatever it kept from the ones before (1440)', () => {
    const { engine, work } = opened()
    const edits = [0.5, 0.2, 0.7].map((push) => ({ type: 'SET' as const, target: wall, values: { push } }))
    for (const edit of edits) {
      const r = engine.handle({ id: 2, op: 'APPLY', edit })
      if (!r.ok) continue
      expect(read(work, 'scene.json')).toBe(serializeBundle(buildMobileSceneBundle(parseModel(read(work, 'model.json')))))
    }
    stateOf(engine.handle({ id: 3, op: 'UNDO' }))
    expect(read(work, 'scene.json')).toBe(serializeBundle(buildMobileSceneBundle(parseModel(read(work, 'model.json')))))
  })

  it('writes the log, the model and the scene after an edit, and gives them back when it is taken back', () => {
    const { engine, work } = opened()
    const state = stateOf(engine.handle({ id: 2, op: 'APPLY', edit: { type: 'SET', target: wall, values: { push: 0.5 } } }))
    expect(state).toMatchObject({ revision: 1, editCount: 1, canUndo: true, canRedo: false, scene: join(work, 'scene.json') })
    expect(state.changed).toContain(wall)
    expect(readdirSync(work).sort()).toEqual(['edits.json', 'model.json', 'scene.json'])
    const bundle = loadBundle(read(work, 'scene.json'))
    expect(bundle.ok).toBe(true)
    const model = parseModel(read(work, 'model.json'))
    expect(model.walls.find((w) => w.id === wall)?.evidence?.status).toBe('USER_CONFIRMED')
    expect(serializeModel(model)).toBe(read(work, 'model.json'))

    const undone = stateOf(engine.handle({ id: 3, op: 'UNDO' }))
    expect(undone).toMatchObject({ revision: 2, editCount: 0, canUndo: false, canRedo: true, scene: null })
    expect(readdirSync(work)).toEqual(['edits.json'])
    const again = stateOf(engine.handle({ id: 4, op: 'REDO' }))
    expect(again).toMatchObject({ revision: 3, editCount: 1, canRedo: false })
    expect(serializeModel(parseModel(read(work, 'model.json')))).toBe(serializeModel(model))
  })

  it('replays the log to the same bytes, and gives no id twice', () => {
    const { engine, work } = opened()
    const at = house.model.walls.find((w) => w.id === wall)!
    const middle = { x: (at.start.x + at.end.x) / 2, y: 1, z: (at.start.z + at.end.z) / 2 }
    stateOf(engine.handle({ id: 2, op: 'APPLY', edit: { type: 'ADD', what: 'FACADE_ZONE', host: wall, at: middle } }))
    const first = stateOf(engine.handle({ id: 3, op: 'APPLY', edit: { type: 'DUPLICATE', target: window } })).select!
    stateOf(engine.handle({ id: 4, op: 'UNDO' }))
    const second = stateOf(engine.handle({ id: 5, op: 'APPLY', edit: { type: 'DUPLICATE', target: window } })).select!
    expect(second).not.toBe(first)
    stateOf(engine.handle({ id: 6, op: 'APPLY', edit: { type: 'SET', target: wall, values: { push: 0.4, colour: '#445566' } } }))
    const files = ['edits.json', 'model.json', 'scene.json'].map((f) => read(work, f))

    // another program derives the files again; its own opens what is there
    rmSync(join(work, 'scene.json'))
    rmSync(join(work, 'model.json'))
    const reopened = opened(work, house.path, 'test')
    expect(reopened.state).toMatchObject({ editCount: 3, canUndo: true })
    expect(['edits.json', 'model.json', 'scene.json'].map((f) => read(work, f))).toEqual(files)
    // undo works on what was done before the app was closed
    expect(stateOf(reopened.engine.handle({ id: 2, op: 'UNDO' })).editCount).toBe(2)
  })

  it('takes a reset back, also after the app was closed', () => {
    const { engine, work } = opened()
    stateOf(engine.handle({ id: 2, op: 'APPLY', edit: { type: 'SET', target: wall, values: { push: 0.5 } } }))
    const model = read(work, 'model.json')
    expect(stateOf(engine.handle({ id: 3, op: 'RESET' }))).toMatchObject({ editCount: 0, scene: null, canUndo: true })
    expect(existsSync(join(work, 'scene.json'))).toBe(false)
    const later = opened(work)
    expect(later.state).toMatchObject({ editCount: 0, scene: null, canUndo: true })
    expect(stateOf(later.engine.handle({ id: 2, op: 'UNDO' }))).toMatchObject({ editCount: 1 })
    expect(read(work, 'model.json')).toBe(model)
  })

  it('passes over a step the house no longer takes, keeps it and says so', () => {
    const { engine, work } = opened()
    stateOf(engine.handle({ id: 2, op: 'APPLY', edit: { type: 'SET', target: wall, values: { push: 0.5 } } }))
    const log = JSON.parse(read(work, 'edits.json'))
    log.steps.unshift({ serial: 77, edit: { type: 'SET', target: 'gone', values: { push: 1 } } })
    writeFileSync(join(work, 'edits.json'), JSON.stringify(log))
    const later = opened(work)
    expect(later.state).toMatchObject({ editCount: 1, notices: [{ code: 'EDITS_SKIPPED', count: 1 }] })
    stateOf(later.engine.handle({ id: 2, op: 'APPLY', edit: { type: 'SET', target: wall, values: { push: 0.1 } } }))
    expect(JSON.parse(read(work, 'edits.json')).steps.map((s: { serial: number }) => s.serial)).toEqual([77, 1, 78])
  })

  it('sets a log it cannot read aside', () => {
    const work = place()
    cpSync(SCENES_DIR, join(work, 'none'), { recursive: true, filter: (f) => f === SCENES_DIR })
    writeFileSync(join(work, 'edits.json'), '{ half')
    const { state } = opened(work)
    expect(state.editCount).toBe(0)
    expect(readdirSync(work).some((f) => f.startsWith('edits.unread-'))).toBe(true)
  })

  it('keeps a number inside its limits and logs what was done', () => {
    const { engine, work } = opened()
    const push = sheetOf(engine.handle({ id: 2, op: 'INSPECT', target: wall })).params.find((p) => p.key === 'push')!
    const state = stateOf(engine.handle({ id: 3, op: 'APPLY', edit: { type: 'SET', target: wall, values: { push: 99 } } }))
    expect(state.notices).toContainEqual({ code: 'VALUE_LIMITED', target: wall, value: push.max })
    expect(JSON.parse(read(work, 'edits.json')).steps[0].edit.values.push).toBe(push.max)
  })

  it('refuses in codes, changing nothing', () => {
    const { engine, work } = opened()
    expect(refusalOf(engine.handle({ id: 2, op: 'INSPECT', target: 'nothing' }))).toBe('UNKNOWN_TARGET')
    expect(refusalOf(engine.handle({ id: 3, op: 'APPLY', edit: { type: 'REMOVE', target: wall } }))).toBe('HOLDS_OTHERS')
    expect(refusalOf(engine.handle({ id: 4, op: 'UNDO' }))).toBe('NOTHING_CHANGED')
    expect(refusalOf(engine.handle({ id: 5, op: 'APPLY', edit: { type: 'SET', target: window, values: { width: Number.NaN } } }))).toBe('OUT_OF_RANGE')
    expect(readdirSync(work)).toEqual([])
  })

  it('previews without changing, in lines of what changes', () => {
    const { engine, work } = opened()
    const r = engine.handle({ id: 2, op: 'PREVIEW', edit: { type: 'SET', target: window, values: { width: 0.93 } } })
    if (!r.ok || !('preview' in r)) throw new Error(JSON.stringify(r))
    expect(r.preview.lines.length).toBeGreaterThan(60)
    expect(r.preview.lines.length % 6).toBe(0)
    expect(r.preview.hidden).toContain(window)
    expect(r.preview.values).toEqual({ width: 0.93 })
    expect(readdirSync(work)).toEqual([])
    expect(JSON.stringify(engine.model)).toBe(JSON.stringify(opened().engine.model))
  })

  it('paints one wall and leaves what shared its material', () => {
    const { engine } = opened()
    const before = engine.model.walls.find((w) => w.id === wall)!.materialId
    stateOf(engine.handle({ id: 2, op: 'APPLY', edit: { type: 'SET', target: wall, values: { colour: '#335577' } } }))
    const m = engine.model
    const own = m.walls.find((w) => w.id === wall)!.materialId
    expect(own).not.toBe(before)
    expect(m.materials.find((x) => x.id === own)?.color).toBe('#335577')
    expect(m.walls.filter((w) => w.id !== wall).every((w) => w.materialId !== own)).toBe(true)
    // the same colour elsewhere is the same material; one nothing wears any more goes
    const other = house.model.wallRings[0].wallIds[2]
    stateOf(engine.handle({ id: 3, op: 'APPLY', edit: { type: 'SET', target: other, values: { colour: '#335577' } } }))
    expect(engine.model.walls.find((w) => w.id === other)!.materialId).toBe(own)
    stateOf(engine.handle({ id: 4, op: 'APPLY', edit: { type: 'SET', target: wall, values: { colour: '#aabbcc', scope: 'HOUSE' } } }))
    expect(engine.model.materials.some((x) => x.id === own)).toBe(false)
  })
})

describe('the words', () => {
  it('uses no code that the vocabulary does not have', () => {
    const codes = new Set(Object.values(VOCABULARY).flatMap((v) => (Array.isArray(v) ? v : Object.values(v).flat())))
    const dir = new URL('../src/', import.meta.url)
    const used = readdirSync(dir)
      .filter((f) => f.endsWith('.ts'))
      .flatMap((f) => [...readFileSync(new URL(f, dir), 'utf8').matchAll(/(?:refus\w*\(|code: )'([A-Z][A-Z_]+)'/g)].map((m) => m[1]))
    expect([...new Set(used)].filter((c) => !codes.has(c))).toEqual([])
  })

  it('describes every object with kinds, parameters and options the app has words for', () => {
    for (const h of HOUSES) {
      const engine = new HouseEditorEngine('test')
      stateOf(engine.handle({ id: 1, op: 'OPEN', model: h.path, work: place() }))
      const kinds = new Set<string>()
      for (const o of [...h.model.levels, ...h.model.rooms, ...h.model.windows, ...h.model.doors, ...h.model.slabs, ...h.model.surfaceRegions]) {
        const r = engine.handle({ id: 2, op: 'INSPECT', target: o.id })
        const sheet = sheetOf(r)
        if (kinds.has(sheet.kind)) continue
        kinds.add(sheet.kind)
        expect(VOCABULARY.kinds).toContain(sheet.kind)
        for (const p of sheet.params) {
          expect(VOCABULARY.params).toContain(p.key)
          const words = (VOCABULARY.options as Record<string, string[]>)[p.key]
          for (const option of p.options ?? []) expect(words, p.key).toContain(option.split(':')[0])
        }
        for (const a of sheet.handles.flatMap((x) => x.axes)) expect(VOCABULARY.params).toContain(a.param)
        for (const a of sheet.additions) expect(VOCABULARY.additions).toContain(a)
      }
    }
  })
})
