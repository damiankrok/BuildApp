import { describe, expect, it } from 'vitest'
import { validateModel, floorCorners, type CanonicalBuildingModel } from '@buildapp/model'
import { performEdit } from '../src/index.js'
import { edgesOf, floorOf, solidAt } from '../src/floors.js'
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

/** The stretches of a floor's edge with nothing beside them that no railing guards, each with how long it is. */
const open = (m: CanonicalBuildingModel, id: string): number => {
  const f = floorOf(m, id)!
  const rails = m.railings.filter((r) => r.hostId === id).flatMap((r) => { const p = r.path ?? [r.start, r.end]; return p.slice(1).map((b, i) => [p[i], b] as const) })
  let bare = 0
  for (const e of edgesOf(m, f)) {
    const L = Math.hypot(e.b.x - e.a.x, e.b.z - e.a.z)
    for (let s = 0.15; s < L - 0.1; s += 0.1) {
      const p = { x: e.a.x + ((e.b.x - e.a.x) * s) / L, z: e.a.z + ((e.b.z - e.a.z) * s) / L }
      const beside = [-0.05, 0.05].some((d) => solidAt(m, { x: p.x + e.out.x * d, z: p.z + e.out.z * d }, f.top + 0.3))
      const railed = rails.some(([a, b]) => { const k = Math.hypot(b.x - a.x, b.z - a.z); const t = Math.max(0, Math.min(k, ((p.x - a.x) * (b.x - a.x) + (p.z - a.z) * (b.z - a.z)) / k)); return Math.hypot(p.x - a.x - ((b.x - a.x) * t) / k, p.z - a.z - ((b.z - a.z) * t) / k) < 0.2 })
      if (!beside && !railed) bare += 0.1
    }
  }
  return bare
}

describe('a railing that ended at the leg of a frame', () => {
  it('runs on round the corner to the house once its balcony is drawn out past it, and is short again when it is back', () => {
    let tried = 0
    for (const { key, model } of HOUSES) for (const b of model.balconies) {
      const own = model.railings.filter((r) => r.hostId === b.id)
      if (own.length === 0 || open(model, b.id) > 0.05) continue
      const sheet = editorOf(model, b.id)?.sheet(model, b.id)
      const move = sheet?.handles.find((h) => h.shape === 'MOVE')?.axes.find((a) => a.param.startsWith('edge'))
      const p = sheet?.params.find((x) => x.key === move?.param)
      if (!p || typeof p.value !== 'number' || p.max! - p.value < 1) continue
      const out = performEdit(model, { type: 'SET', target: b.id, values: { [p.key]: p.value + 1 } }, 1)
      if (!out.ok) continue
      tried++
      expect(open(out.model, b.id), `${key} ${b.id} out`).toBeLessThan(0.05)
      const turned = performEdit(out.model, { type: 'SET', target: b.id, values: { rotation: 10 } }, 1)
      if (turned.ok) expect(open(turned.model, b.id), `${key} ${b.id} turned`).toBeLessThan(0.05)
      const back = performEdit(out.model, { type: 'SET', target: b.id, values: { [p.key]: p.value } }, 1)
      expect(back.ok).toBe(true)
      if (!back.ok) continue
      for (const r of own) {
        const [was, is] = [r, back.model.railings.find((x) => x.id === r.id)!].map((x) => x.path ?? [x.start, x.end])
        expect(is.length, `${key} ${r.id}`).toBe(was.length)
        is.forEach((q, i) => expect(Math.hypot(q.x - was[i].x, q.z - was[i].z), `${key} ${r.id}`).toBeLessThan(0.05))
      }
    }
    console.log({ tried })
    expect(tried).toBeGreaterThan(0)
  }, 60_000)
})
