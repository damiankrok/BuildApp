/** The sweep of the shipped houses as tests, in parts that run beside each other. */
import { describe, expect, it } from 'vitest'
import { HOUSES } from './houses.js'
import { sweep, told, type Sweep } from './sweep.js'

/** What an edit and its opposite may still leave different: where a finish was cut away, or an opening stood closer than an edit puts one. */
const IRREVERSIBLE_SHARE = 0.06

export function sweepOf(part: number, parts: number): void {
  // the houses with the most to try first, so the parts come out even
  const houses = [...HOUSES].sort((a, b) => b.model.walls.length + b.model.openings.length - a.model.walls.length - a.model.openings.length).filter((_, i) => (i % (2 * parts) < parts ? i % parts : parts - 1 - (i % parts)) === part - 1)
  describe(`every wall, opening, finish, room and storey: ${houses.map((h) => h.key).join(', ')}`, () => {
    const done: Sweep[] = []
    for (const house of houses) {
      it(`${house.key}: every handle to its ends, every choice and action`, () => {
        const s = sweep(house)
        done.push(s)
        expect(s.wrong).toEqual([])
        expect(s.irreversible.length, s.irreversible.join('\n')).toBeLessThanOrEqual((s.irreversible.length + s.reversible) * IRREVERSIBLE_SHARE)
      }, 240_000)
    }
    it('says what came of it', () => {
      process.stdout.write(`${told(done)}\n`)
      expect(done.length).toBe(houses.length)
    })
  })
}
