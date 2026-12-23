import { describe, it } from 'vitest'
import { ALL, HOUSES, add, exercise, finish, objectsOf, pointOn, tally } from './roofs-support.js'

describe('what stands above the walls, on every shipped house', () => {
  it('roofs: every edge, height, pitch, shape and look', () => {
    const t = tally()
    for (const { key, model } of HOUSES) for (const id of objectsOf(model, ['ROOF'], [...model.roofs, ...model.assemblies, ...model.roofPlanes].map((o) => o.id))) exercise(t, key, model, id)
    for (const { key, model } of HOUSES) for (const p of model.wallPanels) if (p.role === 'GABLE_FRAME') exercise(t, key, model, p.id)
    finish('roofs', t)
  }, 240_000)

  it('dormers: moved, resized, reshaped, doubled, mirrored, taken away; a new one on every slope', () => {
    const t = tally()
    for (const { key, model } of HOUSES) {
      for (const id of objectsOf(model, ['DORMER'], model.assemblies.map((a) => a.id))) exercise(t, key, model, id)
      const hosts = [...model.roofs.filter((r) => r.kind === 'GABLE').map((r) => ({ host: r.id, at: { x: (r.footprint.minX * 3 + r.footprint.maxX) / 4, y: 5, z: (r.footprint.minZ + r.footprint.maxZ) / 2 } })), ...model.roofPlanes.filter((p) => !p.id.startsWith('dormer')).map((p) => ({ host: p.id, at: pointOn(model, p.id) }))]
      let tried = 0
      for (const { host, at } of hosts) {
        const made = add(t, key, model, 'DORMER', host, at)
        const id = made?.assemblies.find((a) => a.kind === 'DORMER' && !model.assemblies.some((b) => b.id === a.id))?.id
        // the first two are taken hold of, the rest have to stand
        if (made && id && (ALL || tried++ < 2)) exercise(t, `${key}+dormer`, made, id)
      }
    }
    finish('dormers', t)
  }, 240_000)

  it('rooflights and chimneys', () => {
    const t = tally()
    for (const { key, model } of HOUSES) {
      for (const id of objectsOf(model, ['ROOFLIGHT', 'CHIMNEY'], [...model.rooflights, ...model.chimneys].map((o) => o.id))) exercise(t, key, model, id)
      const hosts = [...model.roofs.map((r) => ({ host: r.id, at: { x: (r.footprint.minX * 3 + r.footprint.maxX) / 4, y: 5, z: (r.footprint.minZ + r.footprint.maxZ) / 2 } })), ...model.roofPlanes.filter((p) => !p.id.startsWith('dormer')).map((p) => ({ host: p.id, at: pointOn(model, p.id) }))]
      for (const { host, at } of hosts) for (const what of ['ROOFLIGHT', 'CHIMNEY']) add(t, key, model, what, host, at)
    }
    finish('rooflights and chimneys', t)
  }, 240_000)
})
