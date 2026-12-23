import { expect, it } from 'vitest'
import { performEdit } from '../src/perform.js'
import { HOUSES } from './support/houses.js'

it('a terrace that ends on the line of a pushed wall is stretched, not carried off', () => {
  let seen = 0
  for (const { key, model } of HOUSES) {
    for (const w of model.walls.filter((x) => x.kind === 'EXTERIOR')) {
      const l = Math.hypot(w.end.x - w.start.x, w.end.z - w.start.z)
      const out = (p: { x: number; z: number }): number => ((p.x - w.start.x) * (w.end.z - w.start.z) - (p.z - w.start.z) * (w.end.x - w.start.x)) / l
      // the ones wholly behind the outer line, reaching it
      const side = Math.sign(out({ x: model.walls.reduce((a, x) => a + x.start.x, 0) / model.walls.length, z: model.walls.reduce((a, x) => a + x.start.z, 0) / model.walls.length })) || 1
      const ends = model.terraces.filter((t) => {
        const s = t.polygon.map((p) => out(p) * side)
        return Math.abs(Math.min(...s)) < 0.02 && Math.max(...s) > 0.5
      })
      if (ends.length === 0) continue
      const r = performEdit(model, { type: 'SET', target: w.id, values: { push: 0.4 } }, 1)
      if (!r.ok) continue
      for (const t of ends) {
        const now = r.model.terraces.find((x) => x.id === t.id)!
        const kept = t.polygon.filter((p) => out(p) * side > 0.15)
        for (const p of kept) expect(now.polygon.some((q) => Math.hypot(q.x - p.x, q.z - p.z) < 0.002), `${key} ${w.id} ${t.id}`).toBe(true)
        if (JSON.stringify(now.polygon) !== JSON.stringify(t.polygon)) seen++
      }
    }
  }
  expect(seen).toBeGreaterThan(0)
}, 120_000)
