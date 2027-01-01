/** 1433: a gable frame is taken apart where one touches it, a balcony goes as a whole, and a wall can stand by itself. */
import { describe, expect, it } from 'vitest'
import { compileBuilding } from '@buildapp/geometry'
import type { CanonicalBuildingModel } from '@buildapp/model'
import { mkdtempSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { HouseEditorEngine } from '../src/engine.js'
import type { Edit, EditSheet, Vec3 } from '../src/index.js'
import { performEdit } from '../src/perform.js'
import { EDITORS } from '../src/registry.js'
import { HOUSES } from './support/houses.js'

const house = HOUSES.find((h) => h.key === 'dom-w-mystkowie')!
const model = house.model
const FRAME = 'roof-main:gable-frame-min-z'
const BALCONY = 'balcony-front-1'
const sheet = (m: CanonicalBuildingModel, id: string): EditSheet => EDITORS.find((e) => e.takes(m, id))!.sheet(m, id)!
const param = (m: CanonicalBuildingModel, id: string, key: string) => sheet(m, id).params.find((p) => p.key === key)!
let serial = 1
const done = (m: CanonicalBuildingModel, edit: Edit): CanonicalBuildingModel => {
  const r = performEdit(m, edit, serial++)
  if (!r.ok) throw new Error(`${edit.type} ${'target' in edit ? edit.target : edit.what}: ${JSON.stringify(r.refusal)}`)
  return r.model
}
const boxOf = (m: CanonicalBuildingModel, id: string) => {
  const at = compileBuilding(m).meshes.filter((x) => x.objectId === id).flatMap((x) => x.triangles.flatMap((t) => [t.a, t.b, t.c]))
  const of = (k: 'x' | 'y' | 'z'): [number, number] => [Math.min(...at.map((p) => p[k])), Math.max(...at.map((p) => p[k]))]
  return { x: of('x'), y: of('y'), z: of('z') }
}

describe('the frame round a gable, part by part', () => {
  const frame = model.wallPanels.find((p) => p.id === FRAME)!
  const box = boxOf(model, FRAME)
  const engine = new HouseEditorEngine('test')
  engine.handle({ id: 1, op: 'OPEN', model: house.path, work: mkdtempSync(join(tmpdir(), 'parts-')) })
  const inspect = (target: string, at?: Vec3): string => (engine.handle({ id: 2, op: 'INSPECT', target, ...(at ? { at } : {}) }) as { sheet: EditSheet }).sheet.target

  it('a finger on a leg has the leg in hand, on the band the frame', () => {
    const ids = [box.x[0] + 0.1, box.x[1] - 0.1].map((x) => inspect(FRAME, { x, y: 1, z: box.z[0] }))
    expect(new Set(ids)).toEqual(new Set([`leg:start:${FRAME}`, `leg:end:${FRAME}`]))
    expect(inspect(FRAME, { x: (box.x[0] + box.x[1]) / 2, y: box.y[1] - 0.1, z: box.z[0] })).toBe(FRAME)
    expect(inspect(FRAME)).toBe(FRAME)
  })

  it('a balcony pulled out of the frame, and the walls beside it drawn out to its edge', () => {
    const wide = param(model, BALCONY, 'edgeMinZ')
    let m = done(model, { type: 'SET', target: BALCONY, values: { edgeMinZ: (wide.value as number) + 1.2 } })
    for (const side of ['start', 'end'] as const) {
      const leg = `leg:${side}:${FRAME}`
      const front = sheet(m, leg).handles.find((h) => h.axes[0].param === 'depth')!
      // the balcony's edge, or the other leg that already goes to it
      const edge = front.axes[0].guides?.find((g) => Math.abs(g.value - frame.thickness - 1.2) < 0.005)
      expect(edge?.code).toBe(side === 'start' ? 'SLAB_EDGE' : 'SAME_SIZE')
      const before = boxOf(m, FRAME)
      m = done(m, { type: 'SET', target: leg, values: { depth: edge!.value } })
      const reach = boxOf(m, `${FRAME}:reach-${side}`)
      expect(reach.z[0]).toBeCloseTo(boxOf(m, BALCONY).z[0], 2)
      expect(reach.z[1]).toBeCloseTo(before.z[0], 3)
      // its sides run on from the leg's: the one at the edge of the frame, or the other
      expect(Math.min(...reach.x.flatMap((x) => before.x.map((b) => Math.abs(x - b))))).toBeLessThan(0.002)
      expect(param(m, leg, 'depth').value).toBeCloseTo(edge!.value, 3)
      // the lines round it go round the whole of it: every edge of the box before the frame belongs to two of its sides
      const lines = new Map<string, number>()
      const name = (p: { x: number; y: number; z: number }) => [p.x, p.y, p.z].map((v) => v.toFixed(3)).join()
      for (const f of sheet(m, leg).outline!.slice(0, 5)) f.forEach((p, i) => { const e = [name(p), name(f[(i + 1) % 4])].sort().join('|'); lines.set(e, (lines.get(e) ?? 0) + 1) })
      expect([...lines.values()].filter((n) => n === 2).length).toBe(8)
    }
    // whoever touches what stands out has the leg in hand
    expect(sheet(m, `${FRAME}:reach-end`).kind).toBe('FRAME_LEG')
    // wider, lower: both follow; the frame deeper: they stand before it still, as long as they were
    m = done(m, { type: 'SET', target: `leg:end:${FRAME}`, values: { width: 0.9, height: 1.2 } })
    const b = boxOf(m, `${FRAME}:reach-end`)
    expect(b.x[1] - b.x[0]).toBeCloseTo(0.9, 2)
    expect(b.y[1] - b.y[0]).toBeCloseTo(1.2, 2)
    m = done(m, { type: 'SET', target: FRAME, values: { depth: frame.thickness + 0.3 } })
    expect(boxOf(m, `${FRAME}:reach-end`).z[1]).toBeCloseTo(boxOf(m, FRAME).z[0], 2)
    // drawn back it is gone; a leg taken away takes its own with it
    expect(done(m, { type: 'SET', target: `leg:end:${FRAME}`, values: { depth: frame.thickness + 0.3 } }).wallPanels.some((p) => p.id === `${FRAME}:reach-end`)).toBe(false)
    const none = done(m, { type: 'REMOVE', target: `leg:start:${FRAME}` })
    expect(none.wallPanels.some((p) => p.id === `${FRAME}:reach-start`)).toBe(false)
    expect(none.wallPanels.some((p) => p.id === `${FRAME}:reach-end`)).toBe(true)
  })

  it('one leg by itself: the other stays as it was', () => {
    const m = done(model, { type: 'SET', target: `leg:start:${FRAME}`, values: { width: 1.1 } })
    expect(param(m, `leg:start:${FRAME}`, 'width').value).toBeCloseTo(1.1, 3)
    expect(param(m, `leg:end:${FRAME}`, 'width').value).toBeCloseTo(param(model, `leg:end:${FRAME}`, 'width').value as number, 6)
  })

  it('a deeper frame is a roof that stands out as far', () => {
    const m = done(model, { type: 'SET', target: FRAME, values: { depth: frame.thickness + 0.5 } })
    expect(boxOf(m, FRAME).z[0]).toBeCloseTo(box.z[0] - 0.5, 2)
  })
})

describe('floors as a whole, and walls that stand by themselves', () => {
  it('a new terrace goes along the house as large as it is', () => {
    const wall = model.walls.find((w) => w.kind === 'EXTERIOR' && Math.abs(w.start.x - w.end.x) < 1e-6 && Math.abs(w.start.z - w.end.z) > 6)!
    const at = { x: wall.start.x, y: 0.2, z: (wall.start.z + wall.end.z) / 2 }
    const m = done(model, { type: 'ADD', what: 'TERRACE', host: wall.id, at })
    const id = m.terraces.find((t) => !model.terraces.some((x) => x.id === t.id))!.id
    const way = sheet(m, id).handles.find((h) => h.shape === 'MOVE')!
    const axis = way.axes[0]
    const to = Math.abs(axis.max) > Math.abs(axis.min) ? Math.min(1, axis.max) : Math.max(-1, axis.min)
    expect(Math.abs(to)).toBeGreaterThan(0.3)
    const n = done(m, { type: 'SET', target: id, values: { [axis.param]: to } })
    const [p, q] = [m, n].map((x) => x.terraces.find((t) => t.id === id)!.polygon)
    p.forEach((c, i) => expect(Math.hypot(q[i].x - c.x, q[i].z - c.z)).toBeCloseTo(Math.abs(to), 3))
  })

  it('a side wall on a balcony: at its side, to its front, up and down with it', () => {
    const b = model.balconies.find((x) => x.id === BALCONY)!.footprint
    let m = done(model, { type: 'ADD', what: 'SCREEN', host: BALCONY, at: { x: b.maxX - 0.2, y: 3.1, z: (b.minZ + b.maxZ) / 2 } })
    const id = m.wallPanels.find((p) => p.hostId === BALCONY)!.id
    const one = boxOf(m, id)
    expect([one.x[1], one.z[0], one.z[1]].map((v) => Math.round(v * 100) / 100)).toEqual([b.maxX, b.minZ, b.maxZ].map((v) => Math.round(v * 100) / 100))
    m = done(m, { type: 'SET', target: BALCONY, values: { elevation: (param(m, BALCONY, 'elevation').value as number) - 0.2 } })
    expect(boxOf(m, id).y[0]).toBeCloseTo(one.y[0] - 0.2, 3)
    expect(done(m, { type: 'REMOVE', target: BALCONY }).wallPanels.some((p) => p.id === id)).toBe(false)
  })

  it('a screen on the plot: longer at one end, higher, turned, moved, twice', () => {
    let m = done(model, { type: 'ADD', what: 'SCREEN', at: { x: -8, y: 0, z: -8 } })
    const id = m.wallPanels.find((p) => !model.wallPanels.some((x) => x.id === p.id))!.id
    const was = boxOf(m, id)
    m = done(m, { type: 'SET', target: id, values: { offsetEnd: 1 } })
    expect(boxOf(m, id).x[1] - boxOf(m, id).x[0]).toBeCloseTo(was.x[1] - was.x[0] + 1, 3)
    m = done(m, { type: 'SET', target: id, values: { height: 1.4, thickness: 0.3 } })
    expect(boxOf(m, id).y[1] - boxOf(m, id).y[0]).toBeCloseTo(1.4, 3)
    m = done(m, { type: 'SET', target: id, values: { rotation: 30 } })
    expect(param(m, id, 'rotation').value).toBeCloseTo(30, 1)
    expect(param(m, id, 'length').value).toBeCloseTo(3, 2)
    m = done(m, { type: 'SET', target: id, values: { x: -7 } })
    m = done(m, { type: 'DUPLICATE', target: id })
    expect(m.wallPanels.filter((p) => p.role === 'SCREEN')).toHaveLength(2)
  })
})

const frameFoot = (m: CanonicalBuildingModel, leg: string): number => {
  const [, side, frame] = /^leg:(start|end):(.*)$/.exec(leg)!
  const { bottom } = m.wallPanels.find((p) => p.id === frame)!
  return bottom[side === 'start' ? 0 : bottom.length - 1].y
}

describe('on every shipped house', () => {
  it('each number of each leg goes to both its ends, and the house stays a house', () => {
    let legs = 0
    for (const h of HOUSES) for (const p of h.model.wallPanels.filter((x) => x.role === 'GABLE_FRAME')) for (const side of ['start', 'end']) {
      const id = `leg:${side}:${p.id}`
      if (!EDITORS.some((e) => e.takes(h.model, id))) continue
      legs++
      for (const q of sheet(h.model, id).params) if (q.type === 'LENGTH') for (const to of [q.min, q.max]) {
        if (to === undefined || Math.abs(to - (q.value as number)) < 1e-6) continue
        const m = done(h.model, { type: 'SET', target: id, values: { [q.key]: to } })
        const left = EDITORS.find((e) => e.takes(m, id))
        // how far down a foot goes is said from where it stands
        if (q.key === 'offsetBottom') expect(frameFoot(h.model, id) - frameFoot(m, id)).toBeCloseTo(to, 3)
        else expect(left?.sheet(m, id)?.params.find((x) => x.key === q.key)?.value).toBeCloseTo(to, 3)
        expect(m.wallPanels.filter((x) => x.id.includes(':reach-')).length).toBe(q.key === 'depth' ? 1 : 0)
      }
    }
    expect(legs).toBeGreaterThan(1)
  })
})
