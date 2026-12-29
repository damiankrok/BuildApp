/** 1431: a column turned and leaning. It stands flat on its floor, reaches what it carries, and says the angle it was given. */
import { describe, expect, it } from 'vitest'
import { compileBuilding } from '@buildapp/geometry'
import { linearSolidBasis, linearSolidCorners, type CanonicalBuildingModel, type LinearSolid } from '@buildapp/model'
import { editorOf, performEdit } from '../src/perform.js'
import { footOf, headOf, isColumn, stanceOf } from '../src/carried.js'
import { HOUSES } from './support/houses.js'

/** On the plot before the house, and under whatever of the house a column can carry. */
const columns = HOUSES.flatMap(({ key, model }) => {
  const [x, z] = [Math.min(...model.walls.flatMap((w) => [w.start.x, w.end.x])) - 3, Math.min(...model.walls.flatMap((w) => [w.start.z, w.end.z])) - 3]
  const hosts = [...model.balconies.map((b) => ({ id: b.id, at: { x: b.footprint.minX, y: 3, z: b.footprint.minZ } })), ...model.roofPlanes.slice(0, 1).map((p) => ({ id: p.id, at: { ...p.boundary[0], y: 3 } }))]
  const out: Array<{ house: string; model: CanonicalBuildingModel; id: string }> = []
  for (const h of [undefined, ...hosts]) {
    const r = performEdit(model, { type: 'ADD', what: 'COLUMN', ...(h ? { host: h.id } : {}), at: h?.at ?? { x, y: 0, z } }, 9)
    if (r.ok && r.select) out.push({ house: `${key} ${h?.id ?? 'plot'}`, model: r.model, id: r.select })
  }
  return out.slice(0, 3)
})
const of = (m: CanonicalBuildingModel, id: string): LinearSolid => m.linearSolids.find((s) => s.id === id)!
const set = (m: CanonicalBuildingModel, target: string, values: Record<string, number>) => performEdit(m, { type: 'SET', target, values }, 10)
const editSheet = (m: CanonicalBuildingModel, id: string) => editorOf(m, id)?.sheet(m, id)

describe('a column', () => {
  it('there are some to try', () => expect(columns.length).toBeGreaterThan(3))

  for (const { house, model, id } of columns) it(`${house}: it is turned to any degree and leans as far as the house lets it`, () => {
    const s = of(model, id)
    const sheet = editSheet(model, s.id)!
    expect(sheet.handles.map((h) => `${h.key}:${h.shape}`)).toEqual(expect.arrayContaining(['turn:TURN', 'head:CORNER']))
    for (const turn of [17, 45, -33]) {
      const r = set(model, s.id, { rotation: turn })
      if (!r.ok) { expect(['OVERLAPS', 'ROOF_WOULD_BREAK', 'OUTSIDE_HOST']).toContain(r.refusal.code); continue }
      expect(stanceOf(of(r.model, s.id)).turn).toBeCloseTo(turn, 4)
    }
    const p = sheet.params.find((x) => x.key === 'leanX')!
    const most = Math.abs(p.min as number) > Math.abs(p.max as number) ? (p.min as number) : (p.max as number)
    if (Math.abs(most) < 1) return
    const first = set(model, s.id, { leanX: most / 2 })
    expect(first.ok).toBe(true)
    if (!first.ok) return
    const second = set(first.model, s.id, { rotation: 30 })
    for (const m of [first.model, ...(second.ok ? [second.model] : [])]) {
      const c = of(m, s.id)
      expect(Math.atan(stanceOf(c).lean.x) * 180 / Math.PI).toBeCloseTo(most / 2, 3)
      expect(footOf(c)).toBeCloseTo(footOf(s), 5)
      // flat on the floor
      const feet = linearSolidCorners(c).map((q) => q.y).filter((y) => Math.abs(y - footOf(c)) < 1e-4)
      expect(feet).toHaveLength(4)
      expect(editSheet(m, s.id)!.params.find((x) => x.key === 'leanX')!.value).toBeCloseTo(most / 2, 3)
      expect(compileBuilding(m).meshes.some((x) => x.objectId === s.id)).toBe(true)
    }
    if (second.ok) expect(stanceOf(of(second.model, s.id)).turn).toBeCloseTo(30, 4)
    // plumb again it is the column it was
    const back = set(first.model, s.id, { leanX: 0 })
    expect(back.ok).toBe(true)
    if (back.ok) {
      const c = of(back.model, s.id)
      expect(headOf(c)).toBeCloseTo(headOf(s), 3)
      expect(linearSolidBasis(c).pathDir.x).toBeCloseTo(0, 6)
    }
  }, 60_000)

  it('a beam is turned about its middle, keeps its length and takes its columns round with it', () => {
    let tried = 0
    for (const { model, id } of columns.filter((c) => c.house.endsWith('plot'))) {
      const two = performEdit(model, { type: 'DUPLICATE', target: id }, 20)
      if (!two.ok) throw new Error(two.refusal.code)
      const made = performEdit(two.model, { type: 'ADD', what: 'BEAM', host: id, at: of(model, id).start }, 21)
      if (!made.ok || !made.select) throw new Error('no beam')
      const beam = of(made.model, made.select)
      const now = editSheet(made.model, beam.id)!.params.find((p) => p.key === 'rotation')!
      const r = set(made.model, beam.id, { rotation: (now.value as number) + ((now.max as number) - (now.value as number) > 20 ? 20 : -20) })
      if (!r.ok) { expect(r.refusal.code).toBe('OVERLAPS'); continue }
      const c = of(r.model, beam.id)
      expect(Math.hypot(c.end.x - c.start.x, c.end.z - c.start.z)).toBeCloseTo(Math.hypot(beam.end.x - beam.start.x, beam.end.z - beam.start.z), 4)
      for (const x of [id, two.select!]) {
        const post = of(r.model, x)
        expect(headOf(post)).toBeCloseTo(c.start.y - c.width / 2, 4)
        expect(Math.abs(Math.abs(stanceOf(post).turn) - 20)).toBeLessThan(1e-3)
      }
      tried++
    }
    expect(tried).toBeGreaterThan(2)
  }, 60_000)
})
