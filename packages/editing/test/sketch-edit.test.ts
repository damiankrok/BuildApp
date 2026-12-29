/** A house drawn without a right angle is edited like any other: its walls go out and in, turn and are taken by the corner, and the roof comes along. */
import { describe, expect, it } from 'vitest'
import { compileBuilding } from '@buildapp/geometry'
import { semanticIssues, type CanonicalBuildingModel, type Vec2 } from '@buildapp/model'
import { buildSketch, performEdit, SKETCH_SCHEMA } from '../src/index.js'
import { editorOf } from '../src/perform.js'

const P = (...l: Array<[number, number]>): Vec2[] => l.map(([x, z]) => ({ x, z }))
const PLANS = {
  irregular: P([0, 0], [14, 0], [12, 9], [6.5, 5.5], [8, 12.5], [0, 13]),
  bay: P([0, 0], [4, 0], [5, -1.5], [8, -1.5], [9, 0], [13, 0], [13, 9], [0, 9]),
}
const wrong = (m: CanonicalBuildingModel): string[] => [...semanticIssues(m), ...compileBuilding(m).diagnostics].filter((i) => i.severity === 'ERROR').map((i) => i.message)

describe('a house without a right angle', () => {
  for (const [name, outline] of Object.entries(PLANS)) for (const kind of ['HIP', 'GABLE'] as const) it(`${name}, ${kind}: every wall and every corner of it moves`, () => {
    const house = buildSketch({ schema: SKETCH_SCHEMA, schemaVersion: 1, id: 'sketch-test', name: 'Dom', storeys: [{ outline }], roof: { kind } })
    if (!house.ok) throw new Error(JSON.stringify(house.refusal))
    const refused: string[] = []
    let asked = 0
    const ask = (target: string, key: string, value: number): void => {
      asked++
      const r = performEdit(house.model, { type: 'SET', target, values: { [key]: value } }, 1)
      if (!r.ok) refused.push(`${target} ${key} ${value}: ${r.refusal.code}`)
      else refused.push(...wrong(r.model).map((w) => `${target} ${key} ${value}: ${w}`))
    }
    for (const w of house.model.walls.filter((x) => x.kind === 'EXTERIOR')) {
      const params = new Map(editorOf(house.model, w.id)!.sheet(house.model, w.id)!.params.map((p) => [p.key, p]))
      const push = params.get('push')!
      expect(push.min! < 0 && push.max! > 0, `${w.id} goes ${push.min} to ${push.max}`).toBe(true)
      for (const v of [Math.min(0.4, push.max!), Math.max(-0.4, push.min!)]) ask(w.id, 'push', v)
      for (const key of ['corner1Out', 'corner1Along', 'corner2Out', 'corner2Along']) for (const v of [0.4, -0.4]) ask(w.id, key, v)
      for (const v of [2, -2]) ask(w.id, 'rotation', (params.get('rotation')!.value as number) + v)
    }
    expect(refused).toEqual([])
    expect(asked).toBeGreaterThan(60)
  }, 60_000)

  it('its roof is made steeper, runs further out, and takes a dormer on any slope', () => {
    const house = buildSketch({ schema: SKETCH_SCHEMA, schemaVersion: 1, id: 'sketch-test', name: 'Dom', storeys: [{ outline: PLANS.irregular }], roof: { kind: 'HIP' } })
    if (!house.ok) throw new Error(JSON.stringify(house.refusal))
    const planes = house.model.roofPlanes
    for (const [key, value] of [['pitch', 40], ['overhang', 1.1], ['eaveHeight', 3.4]] as const) {
      const values = { [key]: value }
      const r = performEdit(house.model, { type: 'SET', target: planes[0].id, values }, 1)
      expect(r.ok && wrong(r.model)).toEqual([])
    }
    for (const p of planes) {
      const c = p.boundary.reduce((s, v) => ({ x: s.x + v.x / p.boundary.length, z: s.z + v.z / p.boundary.length }), { x: 0, z: 0 })
      expect(performEdit(house.model, { type: 'ADD', what: 'DORMER', host: p.id, at: { ...c, y: 4 } }, 1), p.id).toMatchObject({ ok: true })
    }
  })
})
