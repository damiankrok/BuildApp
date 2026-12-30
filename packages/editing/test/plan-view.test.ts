import { mkdtempSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { afterAll, describe, expect, it } from 'vitest'
import { polygonSignedArea } from '@buildapp/model'
import { HouseEditorEngine, VOCABULARY, type Edit, type EditPlan, type EditSheet, type EditState, type HouseChanges } from '../src/index.js'
import { roomAt } from '../src/rooms.js'
import { HOUSES, type House } from './support/houses.js'

const root = mkdtempSync(join(tmpdir(), 'house-plan-'))
afterAll(() => rmSync(root, { recursive: true, force: true }))
let n = 0

class Visit {
  readonly engine = new HouseEditorEngine('test')
  constructor(readonly house: House) {
    this.ask('OPEN', { model: house.path, work: join(root, `w${n++}`) })
  }
  raw(op: string, fields: object = {}) {
    return this.engine.handle({ id: 1, op, ...fields } as never) as { ok: boolean; refusal?: { code: string } } & Record<string, unknown>
  }
  ask(op: string, fields: object = {}): Record<string, unknown> {
    const r = this.raw(op, fields)
    if (!r.ok) throw new Error(`${this.house.key} ${op} ${JSON.stringify(fields)}: ${JSON.stringify(r)}`)
    return r
  }
  plan = (fields: object = {}): EditPlan => this.ask('PLAN', fields).plan as EditPlan
  changes = (): HouseChanges => this.ask('CHANGES').changes as HouseChanges
  sheet = (target: string): EditSheet => this.ask('INSPECT', { target }).sheet as EditSheet
  apply = (edit: Edit): EditState => this.ask('APPLY', { edit }).state as EditState
}

const roomIn = (p: EditPlan, id: string) => p.levels.flatMap((l) => l.rooms).find((r) => r.id === id)!

/** Houses whose plan names its rooms; the others are only walls so far. */
const roomy = (h: House): boolean => h.model.rooms.length > 0

describe.each(HOUSES.map((h) => [h.key, h] as const))('the plan of %s', (_, house) => {
  it('draws every storey: walls, holes in them, rooms with their names inside', () => {
    const v = new Visit(house)
    const p = v.plan()
    expect(p.levels.map((l) => l.id).sort()).toEqual(house.model.levels.map((l) => l.id).sort())
    expect(p.levels.map((l) => l.elevation)).toEqual([...p.levels.map((l) => l.elevation)].sort((a, b) => a - b))
    for (const l of p.levels) {
      for (const w of l.walls) expect(Math.abs(polygonSignedArea(w.polygon)), w.id).toBeGreaterThan(1e-4)
      for (const r of l.rooms) expect(roomAt(house.model, l.id, r.at)?.id, r.id).toBe(r.id)
      const walls = new Set(l.walls.map((w) => w.id))
      for (const o of l.openings) {
        expect(walls.has(o.wallId), o.id).toBe(true)
        expect(v.raw('INSPECT', { target: o.id }).ok, o.id).toBe(true)
        for (const q of o.quads) expect(Math.hypot(q[1].x - q[0].x, q[1].z - q[0].z)).toBeCloseTo(o.width, 3)
      }
    }
    expect(p.levels.flatMap((l) => l.rooms).length).toBe(house.model.rooms.length)
    expect(v.plan({ delivered: true })).toEqual(p)
    expect(v.changes()).toMatchObject({ changes: [], checks: [] })
  })

  it.runIf(roomy(house))('makes a room as large as it is asked for, and says so', () => {
    const v = new Visit(house)
    let tried = 0
    for (const r of house.model.rooms) {
      const area = v.sheet(r.id).params.find((p) => p.key === 'area')!
      const now = area.value as number
      expect(now).toBeCloseTo(roomIn(v.plan(), r.id).area, 2)
      expect(area.min!).toBeLessThanOrEqual(now)
      expect(area.max!).toBeGreaterThanOrEqual(now)
      const to = area.max! > now + 1 ? now + 1 : area.min! < now - 1 ? now - 1 : null
      if (to === null) continue
      const edit: Edit = { type: 'SET', target: r.id, values: { area: to } }
      const plan = v.raw('PLAN', { edit })
      if (!plan.ok) { expect(['NO_ROOM', 'WALLS_WOULD_CROSS', 'OVERLAPS', 'TOO_SMALL', 'ROOF_WOULD_BREAK'], `${r.id} ${JSON.stringify(plan)}`).toContain(plan.refusal!.code); continue }
      const got = roomIn(plan.plan as EditPlan, r.id).area
      // the room is given a whole half centimetre of wall at a time
      expect(Math.abs(got - to), `${r.id} ${now} → ${to}, came ${got}`).toBeLessThan(0.12)
      tried++
      if (tried > 2) continue
      v.apply(edit)
      expect(roomIn(v.plan(), r.id).area).toBeCloseTo(got, 3)
      const c = v.changes()
      expect(c.changes.some((x) => x.target === r.id && x.kind === 'ROOM' && x.code === 'CHANGED'), JSON.stringify(c)).toBe(true)
      expect(c.changes.some((x) => (x.kind === 'WALL' || x.kind === 'PARTITION') && (x.moved ?? 0) > 0), JSON.stringify(c)).toBe(true)
      v.ask('UNDO')
      expect(v.changes().changes).toEqual([])
    }
    expect(tried, 'rooms that could be resized').toBeGreaterThan(0)
  })

  it.runIf(roomy(house))('moves the wall of a room by its handle and by its width', () => {
    const v = new Visit(house)
    let done = 0
    const odd: string[] = []
    for (const r of house.model.rooms) {
      const s = v.sheet(r.id)
      const w = s.params.find((p) => p.key === 'width')!
      if ((w.max ?? 0) > (w.value as number) + 0.3) {
        const p = v.raw('PLAN', { edit: { type: 'SET', target: r.id, values: { width: (w.value as number) + 0.3 } } })
        if (p.ok) {
          const xs = roomIn(p.plan as EditPlan, r.id).polygon.map((q) => q.x)
          expect(Math.max(...xs) - Math.min(...xs), r.id).toBeCloseTo((w.value as number) + 0.3, 1)
          done++
        }
      }
      for (const h of s.handles.filter((x) => x.shape === 'SIDE')) {
        const a = h.axes[0]
        const by = a.min < -0.2 ? -0.2 : a.max > 0.2 ? 0.2 : null
        if (by === null) continue
        const p = v.raw('PLAN', { edit: { type: 'SET', target: r.id, values: { [a.param]: by } } })
        if (!p.ok) continue
        const went = roomIn(p.plan as EditPlan, r.id).area - roomIn(v.plan(), r.id).area
        // a wall with a jog in it may take in the jog and give back less
        if (Math.sign(went) !== Math.sign(by)) odd.push(`${r.id} ${a.param} ${by}: ${went}`)
        done++
      }
    }
    expect(done).toBeGreaterThan(0)
    expect(odd.length, odd.join('\n')).toBeLessThanOrEqual(done * 0.1)
  })

  it.runIf(roomy(house))('lists what was put in, taken out and moved, once each', () => {
    const v = new Visit(house)
    const plan = v.plan()
    const level = plan.levels.find((l) => l.rooms.length > 1)!
    const door = level.openings.find((o) => o.kind === 'DOOR' && level.walls.some((w) => w.id === o.wallId && w.kind === 'INTERIOR'))
    const window = level.openings.find((o) => o.kind === 'WINDOW' && (() => { const w = v.sheet(o.id).params.find((p) => p.key === 'width')!; return w.max! > (w.value as number) + 0.2 })())
    if (window) {
      v.apply({ type: 'SET', target: window.id, values: { width: window.width + 0.1 } })
      v.apply({ type: 'SET', target: window.id, values: { width: window.width + 0.2 } })
      const c = v.changes()
      const line = c.changes.filter((x) => x.target === window.id)
      expect(line).toHaveLength(1)
      expect(line[0]).toMatchObject({ code: 'CHANGED', kind: 'WINDOW', values: [{ param: 'width', type: 'LENGTH' }] })
      expect(line[0].values[0].after as number).toBeCloseTo(window.width + 0.2, 3)
      expect(c.checks).toContain('LINTEL')
    }
    if (door && v.raw('APPLY', { edit: { type: 'REMOVE', target: door.id } }).ok) expect(v.changes().changes.filter((x) => x.code === 'REMOVED' && x.kind === 'DOOR').map((x) => x.target)).toEqual([door.id])
    const room = [...level.rooms].sort((a, b) => b.area - a.area)[0]
    const before = v.changes().changes.length
    const added = v.raw('APPLY', { edit: { type: 'ADD', what: 'PARTITION', host: room.id, at: { x: room.at.x, y: level.elevation, z: room.at.z } } })
    if (added.ok) {
      const c = v.changes()
      const id = (added.state as EditState).select!
      expect(c.changes.filter((x) => x.target === id)).toMatchObject([{ code: 'ADDED', kind: 'PARTITION' }])
      expect(c.changes.length).toBeGreaterThan(before)
      for (const x of c.changes) {
        expect(VOCABULARY.kinds, JSON.stringify(x)).toContain(x.kind)
        expect(VOCABULARY.changes).toContain(x.code)
        for (const w of x.values) expect(VOCABULARY.params).toContain(w.param)
      }
      for (const k of c.checks) expect(VOCABULARY.checks).toContain(k)
    }
    v.ask('RESET')
    expect(v.changes().changes).toEqual([])
    expect(v.plan()).toEqual(plan)
  })
})
