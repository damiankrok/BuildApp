/** 1431: the whole house follows the finger. What is shown while it moves is what stands once it is let go. */
import { mkdtempSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { describe, expect, it } from 'vitest'
import { compileBuilding, type CompiledScene } from '@buildapp/geometry'
import type { CanonicalBuildingModel } from '@buildapp/model'
import { HouseEditorEngine, WHOLE_HOUSE } from '../src/engine.js'
import type { Edit, EditReply } from '../src/index.js'
import { withoutPieces } from '../src/lines.js'
import { HOUSES } from './support/houses.js'

const mm = (v: number): number => Math.round(v * 1000)
const place = (): string => mkdtempSync(join(tmpdir(), 'live-'))

function shapes(scene: CompiledScene): Map<string, number[]> {
  const out = new Map<string, number[]>()
  for (const m of scene.meshes) {
    const at = out.get(m.objectId) ?? []
    for (const t of m.triangles) for (const p of [t.a, t.b, t.c]) at.push(mm(p.x), mm(p.y), mm(p.z))
    out.set(m.objectId, at)
  }
  return out
}

describe('the house under a moving finger', () => {
  for (const house of HOUSES) it(house.key, () => {
    const { model } = house
    const before = compileBuilding(withoutPieces(model))
    const window = model.windows.find((w) => model.openings.find((o) => o.id === w.openingId && o.width > 0.8 && o.height > 0.8 && !o.leaves?.length))
    const wall = model.walls.find((w) => w.kind === 'EXTERIOR')!
    const edits: Edit[] = [
      ...(window ? [{ type: 'SET', target: window.id, values: { windowShape: 'TRIANGLE' } } as Edit, { type: 'SET', target: window.id, values: { height: 0.7 } } as Edit] : []),
      { type: 'SET', target: wall.id, values: { push: 0.15 } },
    ]
    let seen = 0
    for (const edit of edits) {
      const engine = new HouseEditorEngine('test')
      engine.handle({ id: 1, op: 'OPEN', model: house.path, work: place() })
      const reply = engine.handle({ id: 2, op: 'PREVIEW', edit, solid: WHOLE_HOUSE }) as EditReply
      if (!('preview' in reply)) continue
      const p = reply.preview
      const now = shapes(before)
      const known = new Set(now.keys())
      for (const id of p.hidden) now.delete(id)
      for (const m of p.moved ?? []) now.set(m.id, now.get(m.id)!.map((v, i) => v + m.by[i % 3]))
      for (const s of p.solids ?? []) now.set(s.id, [...(now.get(s.id) ?? []), ...s.at])
      engine.handle({ id: 3, op: 'APPLY', edit })
      const scene = compileBuilding(withoutPieces((engine as unknown as { model: CanonicalBuildingModel }).model))
      const after = shapes(scene)
      const byLines = new Set([...scene.meshes.filter((m) => m.part.startsWith('ROOF')).map((m) => m.objectId), ...model.terraces.filter((t) => t.cover).map((t) => t.id)])
      for (const [id, at] of after) {
        if (byLines.has(id)) continue
        const drawn = now.get(id)
        expect(drawn?.length, `${JSON.stringify(edit)} ${id}`).toBe(at.length)
        for (let i = 0; i < at.length; i++) if (Math.abs(at[i] - drawn![i]) > 2) throw new Error(`${JSON.stringify(edit)}: ${id} stands ${drawn![i] - at[i]} mm off`)
      }
      for (const id of known) if (!after.has(id) && !byLines.has(id)) expect(now.has(id), id).toBe(false)
      // what cannot come as a solid says so by its lines
      if ([...after].some(([id, at]) => byLines.has(id) && known.has(id) && JSON.stringify(at) !== JSON.stringify(shapes(before).get(id)))) expect(p.lines.length).toBeGreaterThan(0)
      seen++
    }
    expect(seen).toBeGreaterThan(0)
  }, 60_000)
})
