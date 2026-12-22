import { describe, it } from 'vitest'
import { HOUSES, add, exercise, faces, far, finish, fresh, objectsOf, tally } from './roofs-support.js'

describe('what carries, on every shipped house', () => {
  it('frames, columns and beams that are there', () => {
    const t = tally()
    for (const { key, model } of HOUSES) for (const id of objectsOf(model, ['TIMBER_FRAME', 'COLUMN', 'BEAM'], [...model.assemblies, ...model.linearSolids].map((o) => o.id))) exercise(t, key, model, id)
    finish('structure, there', t)
  }, 60_000)

  it('new pergolas, frames and canopies on walls, terraces and the plot', () => {
    const t = tally()
    for (const { key, model } of HOUSES) {
      const spots = [...faces(model), ...model.terraces.map((x) => ({ id: x.id, at: { x: x.polygon[2].x, y: 0, z: x.polygon[2].z } })), { id: null, at: far(model) }]
      for (const what of ['PERGOLA', 'TIMBER_FRAME', 'CANOPY']) {
        let done = 0
        for (const s of spots) {
          const made = add(t, key, model, what, s.id, s.at)
          if (made && done++ === 0) for (const id of fresh(model, made)) exercise(t, `${key}+${what}`, made, id)
        }
        if (done === 0) t.wrong.push(`${key}: no ${what} anywhere`)
      }
    }
    finish('frames and canopies, new', t)
  }, 60_000)

  it('new columns under balconies, eaves and on the ground, a beam between two', () => {
    const t = tally()
    for (const { key, model } of HOUSES) {
      const spots = [
        ...model.balconies.map((b) => ({ id: b.id as string | null, at: { x: b.footprint.minX, y: 3, z: b.footprint.minZ }, must: true })),
        ...model.roofPlanes.filter((p) => !p.id.startsWith('dormer')).map((p) => ({ id: p.id as string | null, at: { ...p.boundary[0], y: 3 }, must: false })),
        ...model.roofs.map((r) => ({ id: r.id as string | null, at: { x: r.footprint.minX, y: 3, z: r.footprint.minZ }, must: false })),
        { id: null, at: far(model), must: true },
      ]
      let done = 0
      for (const s of spots) {
        const made = add(t, key, model, 'COLUMN', s.id, s.at, s.must)
        const id = made && fresh(model, made)[0]
        if (!made || !id) continue
        if (done++ < 2) exercise(t, `${key}+COLUMN ${s.id}`, made, id)
        const two = add(t, `${key}+COLUMN ${s.id}`, made, 'COLUMN', id, s.at)
        const beam = two && add(t, `${key}+2 COLUMNS ${s.id}`, two, 'BEAM', id, s.at)
        if (beam && two && done < 3) exercise(t, `${key}+BEAM ${s.id}`, beam, fresh(two, beam)[0])
      }
      const wall = faces(model)[0]
      const beam = add(t, key, model, 'BEAM', wall.id, { ...wall.at, y: wall.at.y + 1.3 }, true)
      if (beam) exercise(t, `${key}+BEAM`, beam, fresh(model, beam)[0])
    }
    finish('columns and beams, new', t)
  }, 60_000)
})
