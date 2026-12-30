import { describe, expect, it } from 'vitest'
import { compileBuilding, type CompiledMesh } from '@buildapp/geometry'
import { validateModel } from '@buildapp/model'
import { editorOf } from '../src/perform.js'
import { performEdit } from '../src/index.js'
import { HOUSES } from './roofs-support.js'

const volume = (ms: readonly CompiledMesh[]): number => ms.flatMap((m) => m.triangles).reduce((s, { a, b, c }) => s + (a.x * (b.y * c.z - b.z * c.y) + a.y * (b.z * c.x - b.x * c.z) + a.z * (b.x * c.y - b.y * c.x)) / 6, 0)
/** Every edge of a closed solid is walked once each way. */
const open = (ms: readonly CompiledMesh[]): number => {
  const seen = new Map<string, number>()
  const k = (p: { x: number; y: number; z: number }): string => [p.x, p.y, p.z].map((v) => Math.round(v * 1e5) + 0).join()
  for (const t of ms.flatMap((m) => m.triangles)) for (const [p, q] of [[t.a, t.b], [t.b, t.c], [t.c, t.a]]) {
    const [a, b] = [k(p), k(q)]
    if (a === b) continue
    const [key, d] = a < b ? [`${a}|${b}`, 1] : [`${b}|${a}`, -1]
    seen.set(key, (seen.get(key) ?? 0) + d)
  }
  return [...seen.values()].filter((n) => n !== 0).length
}

describe('a partition leans', () => {
  it('with its doors, its foot where it stood, and what ends on it goes along', () => {
    let done = 0, withDoor = 0, met = 0
    for (const { key, model } of HOUSES) {
      const before = compileBuilding(model)
      for (const w of model.walls.filter((x) => x.kind === 'INTERIOR')) {
        const p = editorOf(model, w.id)?.sheet(model, w.id)?.params.find((x) => x.key === 'lean')
        if (!p) continue
        const to = Math.max(p.min!, Math.min(p.max!, (p.max! >= 8 ? 8 : -8)))
        const r = performEdit(model, { type: 'SET', target: w.id, values: { lean: to } }, 1)
        expect(r.ok, `${key} ${w.id} ${to} ${JSON.stringify(r.ok ? '' : r.refusal)}`).toBe(true)
        if (!r.ok) continue
        expect(validateModel(r.model).ok).toBe(true)
        const after = compileBuilding(r.model)
        const own = (ms: readonly CompiledMesh[], id: string): CompiledMesh[] => ms.filter((m) => m.solidId === id)
        const [a, b] = [own(before.meshes, w.id), own(after.meshes, w.id)]
        const y0 = Math.min(...a.flatMap((m) => m.triangles).map((t) => t.a.y))
        const foot = (ms: CompiledMesh[]): string[] => [...new Set(ms.flatMap((m) => m.triangles).flatMap((t) => [t.a, t.b, t.c]).filter((q) => q.y < y0 + 1e-6).map((q) => `${q.x.toFixed(4)},${q.z.toFixed(4)}`))].sort()
        expect(foot(b), `${key} ${w.id} foot`).toEqual(foot(a))
        expect(open(b), `${key} ${w.id} closed`).toBe(open(a))
        expect(volume(b)).toBeGreaterThan(0.6 * volume(a))
        for (const m of model.walls) {
          if (m.id === w.id) continue
          const [x, y] = [own(before.meshes, m.id), own(after.meshes, m.id)]
          expect(open(y), `${key} ${m.id} beside ${w.id}`).toBe(open(x))
          if (JSON.stringify(x.map((q) => q.triangles)) !== JSON.stringify(y.map((q) => q.triangles))) met++
        }
        if (model.openings.some((o) => o.wallId === w.id)) withDoor++
        done++
        const back = performEdit(r.model, { type: 'SET', target: w.id, values: { lean: 0 } }, 1)
        expect(back.ok && back.model.walls.find((x) => x.id === w.id)?.leanDeg).toBeUndefined()
      }
    }
    console.log({ done, withDoor, met })
    expect(done).toBeGreaterThan(30)
    expect(withDoor).toBeGreaterThan(10)
    expect(met).toBeGreaterThan(5)
  }, 120_000)
})
