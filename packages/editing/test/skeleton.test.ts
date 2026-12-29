/** The hipped roof over any outline: every wall gets its slope, the slopes cover the house and nothing twice. */
import { describe, expect, it } from 'vitest'
import type { Vec2 } from '@buildapp/model'
import { gabled, skeletonOf } from '../src/skeleton.js'
import { areaOf, isSimple, ringOf } from '../src/sketch-plan.js'

const ring = (...points: Array<[number, number]>): Vec2[] => ringOf(points.map(([x, z]) => ({ x, z })))
const regular = (n: number, r: number): Vec2[] => ringOf(Array.from({ length: n }, (_, i) => ({ x: r * Math.cos((2 * Math.PI * i) / n), z: r * Math.sin((2 * Math.PI * i) / n) })))
const SHAPES: Record<string, Vec2[]> = {
  'a rectangle': ring([0, 0], [12, 0], [12, 9], [0, 9]),
  'a square': ring([0, 0], [9, 0], [9, 9], [0, 9]),
  'an L': ring([0, 0], [14, 0], [14, 8], [6, 8], [6, 13], [0, 13]),
  'a T of equal arms': ring([0, 5], [5, 5], [5, 0], [11, 0], [11, 5], [16, 5], [16, 13], [0, 13]),
  'a U': ring([0, 0], [16, 0], [16, 12], [11, 12], [11, 7], [5, 7], [5, 12], [0, 12]),
  'a cross': ring([4, 0], [8, 0], [8, 4], [12, 4], [12, 8], [8, 8], [8, 12], [4, 12], [4, 8], [0, 8], [0, 4], [4, 4]),
  'a slanting wall': ring([0, 0], [12, 0], [14, 9], [0, 9]),
  'a notch and no right angle': ring([0, 0], [14, 0], [12, 9], [6.5, 5.5], [8, 12.5], [0, 13]),
  'a hexagon': regular(6, 6),
  'an octagon': regular(8, 6),
  'a bay window': ring([0, 0], [4, 0], [5, -1.5], [8, -1.5], [9, 0], [13, 0], [13, 9], [0, 9]),
  'a triangle': ring([0, 0], [12, 0], [5, 10]),
  'a Z': ring([0, 0], [8, 0], [8, 5], [14, 5], [14, 12], [6, 12], [6, 7], [0, 7]),
  'a bent wing': ring([0, 0], [10, 0], [17, 6], [12, 12], [7, 8], [0, 8]),
}

const inFrom = (r: readonly Vec2[], i: number, p: Vec2): number => {
  const [a, b] = [r[i], r[(i + 1) % r.length]]
  return ((b.x - a.x) * (p.z - a.z) - (b.z - a.z) * (p.x - a.x)) / Math.hypot(b.x - a.x, b.z - a.z)
}
/** What is wrong with the roof over [r], or null. */
function fault(r: readonly Vec2[]): string | null {
  const s = skeletonOf(r)
  if (!s) return 'no roof'
  const faces = s.faces.filter((f) => f.length > 0)
  if (faces.some((f) => f.length < 3 || !isSimple(f) || areaOf(f) <= 0)) return 'a slope that crosses itself'
  if (Math.abs(faces.reduce((sum, f) => sum + areaOf(f), 0) - areaOf(r)) > 2e-3 * areaOf(r)) return 'slopes that do not cover the house'
  // two slopes meet where both are equally high, that is equally far in from their walls
  for (const m of s.meetings) for (const p of [m.a, m.b]) if (Math.abs(inFrom(r, m.sides[0], p) - inFrom(r, m.sides[1], p)) > 0.02) return `slopes ${m.sides} that do not meet`
  return null
}

/** A run of the same numbers every time. */
const dice = (seed: number): (() => number) => { let s = seed; return () => { s = (s * 48271) % 2147483647; return s / 2147483647 } }

describe('the hipped roof over any outline', () => {
  for (const [name, r] of Object.entries(SHAPES)) it(`covers ${name}`, () => expect(fault(r)).toBeNull())

  it('has a gable at each end of an L, and none on a hexagon', () => {
    const l = SHAPES['an L']
    expect(gabled(l, skeletonOf(l)!)!.gables).toHaveLength(2)
    const six = SHAPES['a hexagon']
    expect(gabled(six, skeletonOf(six)!)).toBeNull()
  })

  it('covers a thousand and a half outlines nobody would draw', () => {
    const rnd = dice(5)
    const wrong: string[] = []
    for (let n = 0; n < 1500; ) {
      const step = rnd() < 0.5 ? 0.5 : 0.01
      const angles = Array.from({ length: 3 + Math.floor(rnd() * 9) }, () => rnd() * 2 * Math.PI).sort((a, b) => a - b)
      const r = ringOf(angles.map((a) => { const q = 2 + rnd() * 8; return { x: Math.round((q * Math.cos(a)) / step) * step, z: Math.round((q * Math.sin(a)) / step) * step } }))
      if (r.length < 3 || !isSimple(r) || areaOf(r) < 6) continue
      n++
      const f = fault(r)
      if (f) wrong.push(`${f}: ${JSON.stringify(r)}`)
    }
    expect(wrong).toEqual([])
  }, 60_000)

  it('covers a thousand houses of right angles, with walls as long as each other', () => {
    const rnd = dice(11)
    const wrong: string[] = []
    for (let n = 0; n < 1000; ) {
      const step = rnd() < 0.7 ? 1 : 0.5
      const wide = Array.from({ length: 1 + Math.floor(rnd() * 5) }, () => (2 + Math.floor(rnd() * 4)) * step)
      const top = wide.map(() => (3 + Math.floor(rnd() * 6)) * step)
      const low = wide.map(() => -Math.floor(rnd() * 5) * step)
      const at = wide.reduce<number[]>((x, w) => [...x, x[x.length - 1] + w], [0])
      const r = ringOf([
        ...wide.flatMap((_, i) => [{ x: at[i], z: low[i] }, { x: at[i + 1], z: low[i] }]),
        ...wide.map((_, i) => i).reverse().flatMap((i) => [{ x: at[i + 1], z: top[i] }, { x: at[i], z: top[i] }]),
      ])
      if (r.length < 4 || !isSimple(r)) continue
      n++
      const f = fault(r)
      if (f) wrong.push(`${f}: ${JSON.stringify(r)}`)
    }
    expect(wrong).toEqual([])
  }, 60_000)
})
