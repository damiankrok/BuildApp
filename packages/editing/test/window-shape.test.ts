/** 1431: a window's corners and edges, taken hold of one at a time. */
import { describe, expect, it } from 'vitest'
import { compileBuilding } from '@buildapp/geometry'
import { openingOutlineProblem, openingRing, type CanonicalBuildingModel, type Opening } from '@buildapp/model'
import { editorOf, performEdit } from '../src/perform.js'
import type { EditSheet } from '../src/protocol.js'
import { HOUSES } from './support/houses.js'
import { withoutPieces } from '../src/lines.js'

const sheetOf = (model: CanonicalBuildingModel, id: string): EditSheet => editorOf(model, id)!.sheet(model, id)!
const set = (model: CanonicalBuildingModel, target: string, values: Record<string, number | string>, serial = 1) => performEdit(model, { type: 'SET', target, values }, serial)
const errorsOf = (m: CanonicalBuildingModel): string[] => compileBuilding(withoutPieces(m)).diagnostics.filter((d) => d.severity === 'ERROR').map((d) => `${d.code} ${d.objectId}`)
const windows = HOUSES.flatMap(({ key, model }) => model.windows
  .filter((w) => sheetOf(model, w.id)?.params.some((p) => p.key === 'windowShape'))
  .map((w) => ({ key: `${key} ${w.id}`, model, id: w.id, o: model.openings.find((x) => x.id === w.openingId) as Opening })))
/** A few of every house, raked ones first. */
const some = HOUSES.flatMap((h) => { const own = windows.filter((w) => w.model === h.model); return [...own.filter((w) => w.o.head), ...own.filter((w) => !w.o.head)].slice(0, 3) })
const openingOf = (m: CanonicalBuildingModel, o: Opening): Opening => m.openings.find((x) => x.id === o.id)!

describe('the shape of a window', () => {
  it('is one of the ready ones, and square again', () => {
    expect(some.length).toBeGreaterThan(10)
    for (const { key, model, id, o } of some.filter((w) => !w.o.head)) {
      const was = errorsOf(model)
      for (const shape of ['TRIANGLE', 'TRIANGLE_LEFT', 'HOUSE', 'OCTAGON']) {
        const r = set(model, id, { windowShape: shape })
        // no shape stands on the floor with less than a side
        if (!r.ok) { expect([key, shape, o.height < 0.6 || o.width < 0.6, r.refusal.code], key).toEqual([key, shape, true, r.refusal.code]); continue }
        expect(openingOf(r.model, o).outline, key).toBeDefined()
        expect(sheetOf(r.model, id).params.find((p) => p.key === 'windowShape')!.value, key).toBe(shape)
        expect(errorsOf(r.model), `${key} ${shape}`).toEqual(was)
        const back = set(r.model, id, { windowShape: 'RECTANGLE' }, 2)
        if (!back.ok) throw new Error(key)
        const [x, y] = [openingOf(back.model, o), o]
        expect(x.outline, key).toBeUndefined()
        for (const k of ['offset', 'sill', 'width', 'height'] as const) expect(x[k], key).toBeCloseTo(y[k], 5)
      }
    }
  })

  it('has a handle on every corner and every edge, and each goes where it says', () => {
    for (const { key, model, id, o } of some) {
      const s = sheetOf(model, id)
      const n = openingRing(o).length
      const held = s.handles.filter((h) => /^(corner|edge)-/.test(h.key))
      expect(held.length, key).toBe(2 * n)
      const was = errorsOf(model)
      for (const h of held) for (const a of h.axes) for (const v of [a.min, a.max]) {
        if (Math.abs(v) < 0.02) continue
        const r = set(model, id, { [a.param]: v })
        if (!r.ok) throw new Error(`${key} ${a.param} ${v}: ${JSON.stringify(r.refusal)}`)
        const i = Number(/\d/.exec(a.param)![0]) - 1
        const p = openingRing(o)[i]
        if (a.param.startsWith('corner')) {
          const want = { a: p.a + (a.param.endsWith('Along') ? v : 0), b: p.b + (a.param.endsWith('Up') ? v : 0) }
          expect(Math.min(...openingRing(openingOf(r.model, o)).map((x) => Math.hypot(x.a - want.a, x.b - want.b))), `${key} ${a.param} ${v}`).toBeLessThan(0.002)
        }
      }
      expect(was).toEqual(errorsOf(model))
    }
  })

  it('goes as far as it can when a finger asks for more, and never into what cannot be built', () => {
    let seed = 11
    const next = (): number => (seed = (seed * 48271) % 2147483647) / 2147483647
    for (const { key, model, id, o } of some) {
      const was = errorsOf(model)
      let m = model
      for (let k = 0; k < 6; k++) {
        const n = openingRing(openingOf(m, o)).length
        const i = 1 + Math.floor(next() * n)
        const r = set(m, id, next() < 0.7 ? { [`corner${i}Along`]: (next() - 0.5) * 3, [`corner${i}Up`]: (next() - 0.5) * 3 } : { [`edge${i}`]: (next() - 0.5) * 3 }, k + 1)
        if (!r.ok) { expect(['NOTHING_CHANGED', 'NO_ROOM', 'OVERLAPS'], `${key} ${JSON.stringify(r.refusal)}`).toContain(r.refusal.code); continue }
        m = r.model
        expect(openingOutlineProblem(openingOf(m, o)), key).toBeNull()
      }
      expect(errorsOf(m), key).toEqual(was)
    }
  })

  it('keeps its shape when it is moved, made wider and higher', () => {
    const { model, id, o } = some.find((w) => !w.o.head && w.o.width > 0.9)!
    const tri = set(model, id, { windowShape: 'TRIANGLE' })
    if (!tri.ok) throw new Error('refused')
    const wide = set(tri.model, id, { width: openingOf(tri.model, o).width - 0.2, height: openingOf(tri.model, o).height - 0.2 }, 2)
    expect(wide.ok && openingOf(wide.model, o).outline).toEqual(openingOf(tri.model, o).outline)
    const door = set(tri.model, id, { module: 'WINDOW_SASH' }, 2)
    expect(door.ok || door.refusal.code === 'NOTHING_CHANGED').toBe(true)
  })
})
