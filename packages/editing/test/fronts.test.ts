/** The front of a house: each form stands on a drawn house as a whole model, is read back, and goes away again. */
import { describe, expect, it } from 'vitest'
import { compileBuilding } from '@buildapp/geometry'
import { parseModel, semanticIssues, type CanonicalBuildingModel, type Vec2 } from '@buildapp/model'
import { buildSketch, performEdit, SKETCH_SCHEMA, type HouseSketch } from '../src/index.js'
import { editorOf } from '../src/perform.js'

const P = (...l: Array<[number, number]>): Vec2[] => l.map(([x, z]) => ({ x, z }))
const RECT = P([0, 0], [12, 0], [12, 9], [0, 9])
const house = (kind: 'GABLE' | 'HIP', storeys: number, overhang = 0.6): CanonicalBuildingModel => {
  const r = buildSketch({ schema: SKETCH_SCHEMA, schemaVersion: 1, id: 't', name: 'T', storeys: Array.from({ length: storeys }, () => ({ outline: RECT })), roof: { kind, overhang } } as HouseSketch)
  if (!r.ok) throw new Error(JSON.stringify(r.refusal))
  return r.model
}
const errors = (m: CanonicalBuildingModel): string[] => semanticIssues(m).filter((i) => i.severity === 'ERROR').map((i) => `${i.code} ${i.message}`)

describe('the front of a house', () => {
  for (const kind of ['GABLE', 'HIP'] as const) for (const storeys of [1, 2]) {
    const m = house(kind, storeys)
    for (const w of m.walls.filter((x) => x.kind === 'EXTERIOR' && x.levelId === m.levels[0].id)) {
      it(`${kind} ${storeys} ${w.id}`, () => {
        const front = (at: CanonicalBuildingModel) => editorOf(at, w.id)!.sheet(at, w.id)!.params.find((p) => p.key === 'front')!
        const p = front(m)
        expect(p.value).toBe('PLAIN')
        expect(p.options!.includes('FRAME'), 'a frame under a gable and nowhere else').toBe(kind === 'GABLE' && Math.abs(w.start.x - w.end.x) < 1e-6)
        for (const option of p.options!.filter((o) => o !== 'PLAIN')) {
          const r = performEdit(m, { type: 'SET', target: w.id, values: { front: option } }, 1)
          expect(r.ok, `${option} ${JSON.stringify((r as { refusal?: unknown }).refusal)}`).toBe(true)
          if (!r.ok) continue
          expect(errors(parseModel(JSON.stringify(r.model)))).toEqual([])
          compileBuilding(r.model)
          expect(front(r.model).value).toBe(option)
          const back = performEdit(r.model, { type: 'SET', target: w.id, values: { front: 'PLAIN' } }, 1)
          expect(back.ok, `${option} back ${JSON.stringify((back as { refusal?: unknown }).refusal)}`).toBe(true)
          if (back.ok) { expect(front(back.model).value).toBe('PLAIN'); expect(back.model.wallPanels.length).toBe(m.wallPanels.length); expect(back.model.linearSolids.length).toBe(m.linearSolids.length) }
        }
      })
    }
  }
})

describe('the eaves of a roof', () => {
  for (const kind of ['GABLE', 'HIP'] as const) it(kind, () => {
    const m = house(kind, 1)
    const id = m.roofPlanes[0].id
    const eaves = (at: CanonicalBuildingModel) => editorOf(at, id)!.sheet(at, id)!.params.find((p) => p.key === 'eaves')?.value
    expect(eaves(m)).toBe('OPEN')
    let now = m
    for (const to of ['SOFFIT', 'FLUSH', 'SOFFIT', 'OPEN', 'FLUSH', 'OPEN']) {
      const r = performEdit(now, { type: 'SET', target: id, values: { eaves: to } }, 1)
      expect(r.ok, `${to} ${JSON.stringify((r as { refusal?: unknown }).refusal)}`).toBe(true)
      if (!r.ok) return
      now = r.model
      expect(errors(parseModel(JSON.stringify(now)))).toEqual([])
      expect(eaves(now)).toBe(to)
      const boards = new Set(now.roofPlanes.map((p) => p.soffitMaterialId))
      expect(compileBuilding(now).meshes.some((x) => x.part === 'ROOF_PLANE' && boards.has(x.materialId))).toBe(to === 'SOFFIT')
    }
  })
  it('a framed gable keeps its depth', () => {
    const m = house('GABLE', 1)
    const wall = m.walls.find((w) => editorOf(m, w.id)?.sheet(m, w.id)?.params.find((p) => p.key === 'front')?.options?.includes('FRAME'))!
    const framed = performEdit(m, { type: 'SET', target: wall.id, values: { front: 'DEEP_FRAME' } }, 1)
    if (!framed.ok) throw new Error()
    const r = performEdit(framed.model, { type: 'SET', target: m.roofPlanes[0].id, values: { eaves: 'SOFFIT' } }, 2)
    expect(r.ok, JSON.stringify((r as { refusal?: unknown }).refusal)).toBe(true)
    if (r.ok) expect(r.model.wallPanels.find((p) => p.role === 'GABLE_FRAME')?.thickness).toBeCloseTo(1.5)
  })
})

it('the front of the house and its roof are one sheet, with no wall in hand', () => {
  for (const kind of ['GABLE', 'HIP'] as const) for (const side of ['minZ', 'maxZ', 'minX', 'maxX']) {
    const m = house(kind, 2)
    const id = `front:${side}`
    const sheet = editorOf(m, id)!.sheet(m, id)!
    expect(sheet.params.map((p) => p.key)).toEqual(['front', 'eaves', 'roofShape', 'colour', 'finish'])
    for (const values of [{ front: 'PORTAL' }, { eaves: 'SOFFIT' }, { finish: 'STANDING_SEAM' }] as Array<Record<string, string>>) {
      const r = performEdit(m, { type: 'SET', target: id, values }, 1)
      expect(r.ok, JSON.stringify(values)).toBe(true)
      const [key, value] = Object.entries(values)[0]
      if (r.ok) expect(editorOf(r.model, id)!.sheet(r.model, id)!.params.find((p) => p.key === key)?.value).toBe(value)
    }
  }
})
