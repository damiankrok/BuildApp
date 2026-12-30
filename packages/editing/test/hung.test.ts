import { describe, expect, it } from 'vitest'
import { validateModel, floorCorners, type CanonicalBuildingModel } from '@buildapp/model'
import { performEdit } from '../src/index.js'
import { editorOf } from '../src/perform.js'
import { HOUSES } from './roofs-support.js'

const railsOff = (m: CanonicalBuildingModel, id: string): number => {
  const b = m.balconies.find((x) => x.id === id)!
  const q = floorCorners(b)
  const far = (p: { x: number; z: number }): number => Math.min(...q.map((a, i) => { const c = q[(i + 1) % q.length]; const L = Math.hypot(c.x - a.x, c.z - a.z); const t = Math.max(0, Math.min(L, ((p.x - a.x) * (c.x - a.x) + (p.z - a.z) * (c.z - a.z)) / L)); return Math.hypot(p.x - a.x - ((c.x - a.x) * t) / L, p.z - a.z - ((c.z - a.z) * t) / L) }))
  return Math.max(0, ...m.railings.filter((r) => r.hostId === id).flatMap((r) => r.path ?? [r.start, r.end]).map(far))
}

describe('a balcony on a wall that turns', () => {
  it('turns with it, railing and all, and one is put on a wall aslant', () => {
    let turned = 0, added = 0
    const held: string[] = []
    for (const { key, model } of HOUSES) for (const w of model.walls.filter((x) => x.kind === 'EXTERIOR')) {
      const p = editorOf(model, w.id)?.sheet(model, w.id)?.params.find((x) => x.key === 'rotation')
      if (!p || typeof p.value !== 'number' || p.max! - p.min! < 3) continue
      const to = p.max! - p.value >= 3 ? p.value + 3 : p.value - 3
      const r = performEdit(model, { type: 'SET', target: w.id, values: { rotation: to } }, 1)
      if (!r.ok) { held.push(`${key.slice(0, 6)}/${w.id} ${r.refusal.code}`); continue }
      expect(validateModel(r.model).ok).toBe(true)
      const went = r.model.balconies.filter((b) => b.outline && !model.balconies.find((x) => x.id === b.id)?.outline)
      for (const b of went) { turned++; expect(railsOff(r.model, b.id), `${key} ${b.id}`).toBeLessThan(0.16) }
      if (added >= 4) continue
      const x = r.model.walls.find((q) => q.id === w.id)!
      const a = performEdit(r.model, { type: 'ADD', what: 'BALCONY', host: w.id, at: { x: (x.start.x + x.end.x) / 2, y: 3.6, z: (x.start.z + x.end.z) / 2 }, values: {} } as never, 1)
      if (!a.ok || !a.select) continue
      added++
      expect(validateModel(a.model).ok).toBe(true)
      expect(a.model.balconies.find((b) => b.id === a.select)?.outline?.length).toBe(4)
      expect(railsOff(a.model, a.select)).toBeLessThan(0.16)
    }
    console.log({ turned, added }, held.join(' '))
    expect(turned).toBeGreaterThan(0)
    expect(added).toBeGreaterThan(0)
  }, 115_000)
})
