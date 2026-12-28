import { describe, expect, it } from 'vitest'
import { mkdtempSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { compileBuilding, type CompiledScene } from '@buildapp/geometry'
import { HOUSES } from './support/houses.js'
import { HouseEditorEngine } from '../src/index.js'
import { withoutPieces } from '../src/lines.js'
import type { EditReply } from '../src/protocol.js'

const mm = (v: number) => Math.round(v * 1000)

/** Every object of a storey as the numbers its triangles are made of. */
function shapes(scene: CompiledScene, storey: string): Map<string, number[]> {
  const out = new Map<string, number[]>()
  for (const m of scene.meshes) {
    if (m.levelId !== storey) continue
    const at = out.get(m.objectId) ?? []
    for (const t of m.triangles) for (const p of [t.a, t.b, t.c]) at.push(mm(p.x), mm(p.y), mm(p.z))
    out.set(m.objectId, at)
  }
  return out
}

const roofed = (scene: CompiledScene) => new Set(scene.meshes.filter((m) => m.part.startsWith('ROOF')).map((m) => m.objectId))

describe('a storey seen from above while a wall is carried', () => {
  for (const house of HOUSES) it(`${house.key}: what is moved and what is made anew give the storey as the edit leaves it`, () => {
    const engine = new HouseEditorEngine('test')
    engine.handle({ id: 1, op: 'OPEN', model: house.path, work: mkdtempSync(join(tmpdir(), 'above-')) } as never)
    let seen = 0
    for (const wall of house.model.walls.filter((w) => w.kind !== 'EXTERIOR')) {
      if (seen === 4) break
      const reply = engine.handle({ id: 2, op: 'PREVIEW', edit: { type: 'SET', target: wall.id, values: { push: 0.12 } }, solid: wall.levelId } as never) as EditReply
      if (!('preview' in reply)) continue
      const p = reply.preview
      expect(p.lines).toEqual([])
      expect(p.plan?.levels.some((l) => l.id === wall.levelId)).toBe(true)
      const before = compileBuilding(withoutPieces(house.model))
      const now = shapes(before, wall.levelId)
      const roofs = roofed(before)
      for (const id of p.hidden) now.delete(id)
      for (const m of p.moved ?? []) now.set(m.id, now.get(m.id)!.map((v, i) => v + m.by[i % 3]))
      for (const s of p.solids ?? []) now.set(s.id, [...(now.get(s.id) ?? []), ...s.at])
      const copy = new HouseEditorEngine('test')
      const work = mkdtempSync(join(tmpdir(), 'above-'))
      copy.handle({ id: 1, op: 'OPEN', model: house.path, work } as never)
      copy.handle({ id: 2, op: 'APPLY', edit: { type: 'SET', target: wall.id, values: { push: 0.12 } } } as never)
      const after = shapes(compileBuilding(withoutPieces((copy as unknown as { model: typeof house.model }).model)), wall.levelId)
      for (const [id, at] of after) {
        if (roofs.has(id)) continue
        const drawn = now.get(id)
        expect(drawn?.length, id).toBe(at.length)
        for (let i = 0; i < at.length; i++) if (Math.abs(at[i] - drawn![i]) > 2) throw new Error(`${wall.id}: ${id} stands ${drawn![i] - at[i]} mm off`)
      }
      const own = p.moved?.find((m) => m.id === wall.id)
      const made = p.solids?.some((s) => s.id === wall.id)
      expect(own !== undefined || made, wall.id).toBe(true)
      seen++
    }
    expect(seen).toBeGreaterThan(0)
  }, 60_000)
})
