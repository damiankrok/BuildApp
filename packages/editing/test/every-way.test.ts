/** Every kind of thing in a house goes, has its sides by themselves and turns, or it is written here why it does not. */
import { describe, expect, it } from 'vitest'
import { editorOf } from '../src/perform.js'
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
