import { describe, expect, it } from 'vitest'
import { compileBuilding, gapAhead, HAIRLINE_M } from '@buildapp/geometry'
import type { CanonicalBuildingModel } from '@buildapp/model'
import { lineOfWall, outOf, pointAt } from '../src/plan.js'
import { editorOf, performEdit } from '../src/perform.js'
import { roomAt } from '../src/rooms.js'
import { lengthOf } from '../src/wall-push.js'
import { WALLS } from '../src/walls.js'
import { HOUSES } from './support/houses.js'

const partitions = HOUSES.flatMap(({ key, model }) => model.walls.filter((w) => w.kind === 'INTERIOR').map((w) => ({ key, model, w })))

describe('walls that meet', () => {
  it('a partition drawn as far as it goes stands against the wall there', () => {
    let touch = 0
    const short: string[] = []
    for (const { key, model, w } of partitions) for (const [k, end] of [['offsetStart', 'START'], ['offsetEnd', 'END']] as const) {
      const p = WALLS.sheet(model, w.id)!.params.find((x) => x.key === k)!
      if (!p.max) continue
      const r = performEdit(model, { type: 'SET', target: w.id, values: { [k]: p.max } }, 1)
      if (!r.ok) throw new Error(`${key} ${w.id} ${k} ${JSON.stringify(r)}`)
      const gap = gapAhead(r.model, r.model.walls.find((x) => x.id === w.id)!, end, 0.12)
      if (gap === null) continue
      if (gap < 1.5e-3) touch++
      else {
        // only a door or a window in the wall ahead keeps it off
        const on = performEdit(model, { type: 'SET', target: w.id, values: { [k]: p.max + gap } }, 1)
        expect(on.ok ? 'fits' : on.refusal.code, `${key} ${w.id} ${k} stops ${gap} short`).toBe('NO_ROOM')
        short.push(`${key} ${w.id} ${k} ${gap.toFixed(3)} ${on.ok ? '' : JSON.stringify(on.refusal)}`)
      }
    }
    expect(touch).toBeGreaterThan(50)
    expect(short.length, short.join('\n')).toBeLessThan(15)
  })

  it('no light shows through a joint the drawing left a hair open', () => {
    for (const { key, model } of HOUSES) {
      const drawn = compileBuilding(model).meshes
      for (const w of model.walls.filter((x) => x.kind === 'INTERIOR')) for (const end of ['START', 'END'] as const) {
        const gap = gapAhead(model, w, end, HAIRLINE_M)
        if (!gap || gap < 1e-3) continue
        const l = lineOfWall(w)
        const face = end === 'END' ? lengthOf(w) + gap : -gap
        const ts = drawn.filter((m) => m.objectId === w.id && m.part === 'WALL').flatMap((m) => m.triangles.flatMap((t) => [t.a, t.b, t.c])).map((p) => (p.x - w.start.x) * l.u.x + (p.z - w.start.z) * l.u.z)
        expect(end === 'END' ? ts.reduce((a, b) => Math.max(a, b), -99) : ts.reduce((a, b) => Math.min(a, b), 99), `${key} ${w.id} ${end}`).toBeCloseTo(face, 4)
      }
    }
  })
})

describe('the floor where something stood', () => {
  /** Nothing over the slab there nor a centimetre beside it: a crack narrower than that is under the plaster. */
  const bare = (m: CanonicalBuildingModel, levelId: string, p: { x: number; z: number }): boolean => [[0, 0], [0.01, 0], [-0.01, 0], [0, 0.01], [0, -0.01]].every(([x, z]) => empty(m, levelId, { x: p.x + x, z: p.z + z }))
  const empty = (m: CanonicalBuildingModel, levelId: string, p: { x: number; z: number }): boolean =>
    roomAt(m, levelId, p) === undefined && !m.chimneys.some((c) => p.x > c.footprint.minX && p.x < c.footprint.maxX && p.z > c.footprint.minZ && p.z < c.footprint.maxZ) && !m.walls.some((w) => { const l = lineOfWall(w); const s = outOf(l, p); const t = (p.x - w.start.x) * l.u.x + (p.z - w.start.z) * l.u.z; return w.levelId === levelId && s <= 1e-6 && s >= -w.thickness - 1e-6 && t >= -0.05 && t <= lengthOf(w) + 0.05 })

  const open = (m: CanonicalBuildingModel, levelId: string, p: { x: number; z: number }): boolean => m.slabs.some((s) => s.levelId === levelId && (s.holes ?? []).some((h) => p.x > Math.min(...h.map((q) => q.x)) && p.x < Math.max(...h.map((q) => q.x)) && p.z > Math.min(...h.map((q) => q.z)) && p.z < Math.max(...h.map((q) => q.z))))

  it('is the room it stood in, wherever that room was before', () => {
    let done = 0
    for (const { key, model } of HOUSES) for (const c of model.chimneys) {
      const r = performEdit(model, { type: 'REMOVE', target: c.id }, 1)
      if (!r.ok) continue
      for (const l of model.levels) {
        if (!model.rooms.some((x) => x.levelId === l.id)) continue
        for (let i = 1; i < 10; i++) for (let j = 1; j < 10; j++) {
          const p = { x: c.footprint.minX + ((c.footprint.maxX - c.footprint.minX) * i) / 10, z: c.footprint.minZ + ((c.footprint.maxZ - c.footprint.minZ) * j) / 10 }
          if (!model.slabs.some((x) => x.levelId === l.id) || open(model, l.id, p)) continue
          if (key.startsWith('marcowki')) expect(bare(r.model, l.id, p), `${key} ${c.id} ${l.id} ${JSON.stringify(p)}`).toBe(false)
          done++
        }
      }
    }
    expect(done).toBeGreaterThan(200)
  })

  it('goes on over a partition that is taken away, its doorway too', () => {
    let done = 0
    for (const { key, model, w } of partitions.filter((x) => x.key.startsWith('marcowki'))) {
      if (!editorOf(model, w.id)?.sheet(model, w.id)?.actions.some((a) => a.code === 'REMOVE')) continue
      const r = performEdit(model, { type: 'REMOVE', target: w.id }, 1)
      if (!r.ok) continue
      const l = lineOfWall(w)
      const [front, behind] = [0.3, -w.thickness - 0.3]
      for (const t of [0.3, 0.5, 0.7].map((k) => k * lengthOf(w))) {
        const rooms = [front, behind].map((s) => roomAt(model, w.levelId, pointAt(l, t, s)) !== undefined)
        const across = [...(rooms[0] ? [0.1, 0.02] : []), ...(rooms[0] || rooms[1] ? [-w.thickness / 2] : []), ...(rooms[1] ? [-w.thickness - 0.02, -w.thickness - 0.1] : [])]
        for (const s of across) {
          if (open(model, w.levelId, pointAt(l, t, s))) continue
          expect(bare(r.model, w.levelId, pointAt(l, t, s)), `${key} ${w.id} at ${t.toFixed(2)} ${s}`).toBe(false)
          done++
        }
      }
    }
    expect(done).toBeGreaterThan(60)
  })
})
