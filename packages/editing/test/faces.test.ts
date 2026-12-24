import { describe, expect, it } from 'vitest'
import { compileBuilding } from '@buildapp/geometry'
import { FACE, faceOf, FACES, outlineOf } from '../src/faces.js'
import { outOf } from '../src/plan.js'
import { performEdit } from '../src/perform.js'
import { lengthOf } from '../src/wall-push.js'
import { outsideOf } from '../src/walls.js'
import { HOUSES } from './support/houses.js'

const sides = HOUSES.flatMap(({ key, model }) => {
  const seen = new Set<string>()
  return model.walls.flatMap((w) => {
    const f = faceOf(model, w.id)
    const name = f?.walls.map((x) => x.id).sort().join()
    if (!f || !name || seen.has(name)) return []
    seen.add(name)
    return [{ key, model, f, id: FACE + w.id }]
  })
})

describe('a side of the house as one', () => {
  it('holds every storey of it, the same from whichever wall it is asked', () => {
    expect(sides.length).toBeGreaterThanOrEqual(9)
    for (const { key, model, f } of sides) for (const w of f.walls) expect(faceOf(model, w.id)?.walls.map((x) => x.id).sort(), `${key} ${w.id}`).toEqual(f.walls.map((x) => x.id).sort())
  })

  it('is outlined where its walls are drawn', () => {
    for (const { key, model, f } of sides) {
      const loop = outlineOf(model, f)
      const drawn = compileBuilding(model).meshes.filter((m) => f.walls.some((w) => w.id === m.objectId))
      const ys = drawn.flatMap((m) => m.triangles.flatMap((t) => [t.a, t.b, t.c]).filter((p) => Math.abs(outOf(f.line, p)) < 0.02).map((p) => p.y))
      expect(Math.max(...loop.map((p) => p.y)), key).toBeCloseTo(ys.reduce((a, b) => Math.max(a, b), -Infinity), 1)
      expect(Math.min(...loop.map((p) => p.y)), key).toBeCloseTo(ys.reduce((a, b) => Math.min(a, b), Infinity), 1)
      expect(loop.length, key).toBeLessThan(16)
    }
  })

  it('is as long as its longest wall', () => {
    for (const { key, model, f, id } of sides) expect(FACES.sheet(model, id)!.params.find((p) => p.key === 'length')!.value, `${key} ${id}`).toBeCloseTo(Math.max(...f.walls.map(lengthOf)), 1)
  })

  it('is painted whole, with the finishes on it, and nothing else is', () => {
    for (const { key, model, f, id } of sides) {
      const r = performEdit(model, { type: 'SET', target: id, values: { colour: '#aa3322', finish: 'RENDER' } }, 7)
      if (!r.ok) throw new Error(key + JSON.stringify(r))
      const own = new Set(f.walls.map((w) => w.id))
      const colour = (wid: string): string | undefined => r.model.materials.find((m) => m.id === outsideOf(r.model, r.model.walls.find((w) => w.id === wid)!))?.color
      for (const w of model.walls.filter((x) => x.kind === 'EXTERIOR')) {
        if (own.has(w.id)) expect(colour(w.id), `${key} ${w.id}`).toBe('#aa3322')
        else expect(r.model.walls.find((x) => x.id === w.id)!.materialId, `${key} ${w.id}`).toBe(w.materialId)
      }
      for (const s of r.model.surfaceRegions.filter((x) => own.has(x.hostId) && x.face === 'OUTER' && !x.layer)) expect(r.model.materials.find((m) => m.id === s.materialId)?.color).toBe('#aa3322')
    }
  })

  it('moves and rises by its own numbers', () => {
    let done = 0
    for (const { key, model, id } of sides) {
      const sheet = FACES.sheet(model, id)!
      for (const [k, by] of [['push', 0.2], ['height', 0.2]] as const) {
        const p = sheet.params.find((x) => x.key === k)
        if (!p || typeof p.value !== 'number' || (p.max ?? 0) < p.value + by) continue
        const r = performEdit(model, { type: 'SET', target: id, values: { [k]: Math.round((p.value + by) * 1000) / 1000 } }, 8)
        expect(r.ok, `${key} ${id} ${k} ${JSON.stringify(r.ok ? '' : r)}`).toBe(true)
        if (r.ok && k === 'height') expect(FACES.sheet(r.model, id)!.params.find((x) => x.key === k)!.value as number).toBeCloseTo(p.value + by, 2)
        done++
      }
    }
    expect(done).toBeGreaterThan(8)
  })
})
