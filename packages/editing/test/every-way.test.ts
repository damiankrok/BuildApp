/** Every kind of thing in a house goes, has its sides by themselves and turns, or it is written here why it does not. */
import { describe, expect, it } from 'vitest'
import { editorOf, performEdit } from '../src/perform.js'
import { HOUSES } from './roofs-support.js'

const EVERY = ['MOVE', 'SIDE', 'TOP']
/** What the handles of each kind do between them. */
const WAYS: Record<string, string[]> = {
  BALCONY: [...EVERY, 'CORNER', 'TURN'],
  TERRACE: [...EVERY, 'CORNER', 'TURN'],
  TIMBER_FRAME: EVERY,
  CHIMNEY: [...EVERY, 'TURN'],
  // its corner is the head, which leans it
  PARTITION: [...EVERY, 'CORNER', 'TURN'],
  // it carries the roof: it turns, and does not lean
  WALL: [...EVERY, 'CORNER', 'TURN'],
  ROOF: ['SIDE', 'CORNER', 'TURN'],
  // in a wall or a roof, which says how they stand
  WINDOW: [...EVERY, 'CORNER'],
  DOOR: EVERY,
  GARAGE_DOOR: EVERY,
  ROOFLIGHT: ['MOVE', 'SIDE'],
  DORMER: EVERY,
  // on the edge of its floor, and goes with it
  RAILING: EVERY,
  // on the edge of its roof, and goes with that
  GABLE_FRAME: ['SIDE', 'CORNER'],
  // the walls round it
  ROOM: ['MOVE', 'SIDE'],
  STAIR: ['MOVE', 'SIDE'],
}

describe('what the handles of each kind do', () => {
  it('is every way there is for it', () => {
    const left = new Map(Object.entries(WAYS).map(([k, v]) => [k, new Set(v)]))
    // a few of each list of the model are enough where they already do all there is
    const done = (s: { kind: string }): boolean => left.get(s.kind)?.size === 0
    for (const { model } of HOUSES) {
      for (const list of Object.values(model as unknown as Record<string, unknown>)) {
        if (!Array.isArray(list)) continue
        const idle = new Map<unknown, number>()
        for (const { id, kind } of list as Array<{ id?: unknown; kind?: unknown }>) {
          if (typeof id !== 'string' || (idle.get(kind) ?? 0) > 5) continue
          const s = editorOf(model, id)?.sheet(model, id)
          if (!s) continue
          for (const h of s.handles) left.get(s.kind)?.delete(h.shape)
          idle.set(kind, done(s) ? (idle.get(kind) ?? 0) + 1 : 0)
        }
      }
    }
    expect([...left].filter(([, v]) => v.size > 0).map(([k, v]) => `${k}: ${[...v].join(' ')}`)).toEqual([])
  }, 115_000)
})

describe('a chimney beside a stair', () => {
  it('turns all the way round, a little aside where its corners would come into the stairwell', () => {
    for (const { key, model } of HOUSES) for (const c of model.chimneys) for (const deg of [20, 45, 70, -35]) {
      const r = performEdit(model, { type: 'SET', target: c.id, values: { rotation: deg } }, 1)
      expect(r.ok, `${key} ${c.id} ${deg}`).toBe(true)
      if (!r.ok) continue
      const [a, b] = [c.footprint, r.model.chimneys.find((x) => x.id === c.id)!.footprint]
      expect(Math.hypot(a.minX + a.maxX - b.minX - b.maxX, a.minZ + a.maxZ - b.minZ - b.maxZ) / 2, `${key} ${c.id} ${deg}`).toBeLessThan(0.35)
    }
  }, 115_000)
})
