import { describe, it } from 'vitest'
import { HOUSES, add, exercise, faces, far, finish, fresh, objectsOf, tally } from './roofs-support.js'

describe('what the house stands out with, on every shipped house', () => {
  it('terraces, balconies and railings that are there', () => {
    const t = tally()
    for (const { key, model } of HOUSES) for (const id of objectsOf(model, ['TERRACE', 'PLATFORM', 'BALCONY', 'STEPS', 'RAILING'], [...model.terraces, ...model.platforms, ...model.balconies, ...model.stepRuns, ...model.railings].map((o) => o.id))) exercise(t, key, model, id)
    finish('ground, there', t)
  }, 240_000)

  it('new ones on walls and on the plot, and what can be done with them', () => {
    const t = tally()
    for (const { key, model } of HOUSES) {
      const spots = [...faces(model), { id: null, at: far(model) }]
      for (const what of ['TERRACE', 'BALCONY', 'PLATFORM', 'STEPS']) {
        let done = 0
        for (const s of spots) {
          const made = add(t, key, model, what, s.id, s.at)
          if (!made || done++ > 0) continue
          for (const id of fresh(model, made)) exercise(t, `${key}+${what}`, made, id)
        }
      }
      for (const b of [...model.balconies, ...model.terraces]) {
        const at = 'footprint' in b ? { x: b.footprint.minX, y: 3, z: b.footprint.minZ } : { x: b.polygon[0].x, y: 0, z: b.polygon[0].z }
        for (const what of ['RAILING', 'STEPS']) add(t, key, model, what, b.id, at)
      }
    }
    finish('ground, new', t)
  }, 240_000)
})
