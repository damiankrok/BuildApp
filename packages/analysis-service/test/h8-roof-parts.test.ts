/**
 * Stage H8 (massing 1.14.0) — a lower roof the outline does not split, built from the numeric plan read's roofs.
 *
 * A controlled house (not a benchmark): one 16 × 8 m rectangle on the plan — a house 10 m long under a gable along x, and a
 * garage 6 m long at its right end under its own lower gable. Only the two END elevations are drawn, so no pair of opposite
 * elevations shows the step the solver looks for: the outline alone gives one body. The read's roofs split it.
 */
import { describe, expect, it } from 'vitest'
import type { Side } from '../src/consult/correct/execute.js'
import { solveMassing } from '../src/consult/massing/massing.js'
import type { OutlineObservation, RoofPart, SilhouetteObservation } from '../src/consult/massing/massing.js'
import { roofPartsOf } from '../src/consult/consult-analysis.js'
import type { PlanReadSummary } from '../src/consult/plan-read.js'

const MPP = 0.02
const ZERO = 400
type TrueBody = { id: string; minX: number; maxX: number; minZ: number; maxZ: number; eaves: number; ridge?: number; axis?: 'X' | 'Z' }
const MAIN: TrueBody = { id: 'main', minX: 0, maxX: 10, minZ: 0, maxZ: 8, eaves: 3.2, ridge: 6.0, axis: 'X' }
const GARAGE: TrueBody = { id: 'garage', minX: 10, maxX: 16, minZ: 0, maxZ: 8, eaves: 2.6, ridge: 4.4, axis: 'Z' }
const ORIGIN: Record<Side, { a0: number; sign: 1 | -1; axis: 'x' | 'z' }> = { FRONT: { a0: -1, sign: 1, axis: 'x' }, RIGHT: { a0: -1, sign: 1, axis: 'z' }, REAR: { a0: 17, sign: -1, axis: 'x' }, LEFT: { a0: 9, sign: -1, axis: 'z' } }
const col = (s: Side, a: number): number => (ORIGIN[s].sign === 1 ? (a - ORIGIN[s].a0) / MPP : (ORIGIN[s].a0 - a) / MPP)
const row = (y: number): number => ZERO - y / MPP
function drawn(s: Side, bodies: TrueBody[]): { walls: Array<Array<[number, number]>>; roofs: Array<Array<[number, number]>> } {
  const out = { walls: [] as Array<Array<[number, number]>>, roofs: [] as Array<Array<[number, number]>> }
  for (const b of bodies) {
    const [lo, hi] = ORIGIN[s].axis === 'x' ? [b.minX, b.maxX] : [b.minZ, b.maxZ]
    const [c0, c1] = [Math.min(col(s, lo), col(s, hi)), Math.max(col(s, lo), col(s, hi))]
    out.walls.push([[c0, row(0)], [c1, row(0)], [c1, row(b.eaves)], [c0, row(b.eaves)]])
    if (b.ridge && b.axis) {
      const along = (ORIGIN[s].axis === 'x') === (b.axis === 'X')
      out.roofs.push(along ? [[c0, row(b.eaves)], [c1, row(b.eaves)], [c1, row(b.ridge)], [c0, row(b.ridge)]] : [[c0, row(b.eaves)], [c1, row(b.eaves)], [(c0 + c1) / 2, row(b.ridge)]])
    }
  }
  return out
}
const sil = (s: Side, bodies: TrueBody[]): SilhouetteObservation => { const d = drawn(s, bodies); return { observationId: `sk-${s}`, side: s, frameId: `frame-${s.toLowerCase()}`, sourceByteHash: 'a'.repeat(64), groundRow: ZERO, walls: d.walls, roofs: d.roofs } }
const OUTLINE: OutlineObservation = { observationId: 'plan-outline', frameId: 'frame-plan', sourceByteHash: 'p'.repeat(64), outline: [{ x: 0, z: 0 }, { x: 16, z: 0 }, { x: 16, z: 8 }, { x: 0, z: 8 }], by: 'CONTROL', fidelity: 'SOURCE_DERIVED', why: 'controlled' } as OutlineObservation
// the end elevations only: the left end sees the house's gable, the right end the garage's slopes
const SILS = [sil('LEFT', [MAIN]), sil('RIGHT', [GARAGE])]
const PARTS: RoofPart[] = [
  { id: 'R1', rect: { minX: 0, maxX: 10, minZ: 0, maxZ: 8 }, kind: 'GABLE', ridge: 'X', eavesM: { m: 3.2, status: 'DERIVED' }, ridgeM: { m: 6, status: 'PRINTED' } },
  { id: 'R2', rect: { minX: 10, maxX: 16, minZ: 0, maxZ: 8 }, kind: 'GABLE', ridge: 'Z', eavesM: { m: 2.6, status: 'DERIVED' }, ridgeM: { m: 4.4, status: 'PRINTED' }, relation: 'ABUTS_WALL' },
]

describe('H8 massing 1.14.0: a lower roof the outline does not split', () => {
  it('without the read: one rectangle, one body (the open H7 gap)', () => {
    const h = solveMassing({ outline: OUTLINE, silhouettes: SILS })
    expect(h.bodies?.length ?? 0).toBeLessThanOrEqual(1)
  })
  it('with the read\'s roofs: two bodies split at the read\'s boundary, their roofs never joined, the garage lower', () => {
    const h = solveMassing({ outline: OUTLINE, silhouettes: SILS, roofParts: PARTS })
    expect(h.bodies).toHaveLength(2)
    const [a, b] = [...(h.bodies ?? [])].sort((p, q) => p.rect.minX - q.rect.minX)
    expect(a.rect.maxX).toBeCloseTo(10, 6)
    expect(b.rect.minX).toBeCloseTo(10, 6)
    expect(h.alternatives.some((q) => q.startsWith('PLAN_READ_ROOF'))).toBe(true)
    expect((h.separateRoofs ?? []).length).toBe(1)
    expect(b.roof.eavesM).toBeLessThan(a.roof.eavesM)
  })
  it('counter-trials: a part the read says is JOINED, or whose eaves are not lower, does not split; a strip not at an end does not split', () => {
    expect(solveMassing({ outline: OUTLINE, silhouettes: SILS, roofParts: [PARTS[0], { ...PARTS[1], relation: 'JOINED' }] }).bodies?.length ?? 0).toBeLessThanOrEqual(1)
    expect(solveMassing({ outline: OUTLINE, silhouettes: SILS, roofParts: [PARTS[0], { ...PARTS[1], eavesM: { m: 3.3, status: 'DERIVED' } }] }).bodies?.length ?? 0).toBeLessThanOrEqual(1)
    expect(solveMassing({ outline: OUTLINE, silhouettes: SILS, roofParts: [PARTS[0], { ...PARTS[1], rect: { minX: 5, maxX: 9, minZ: 0, maxZ: 8 } }] }).bodies?.length ?? 0).toBeLessThanOrEqual(1)
  })
  it('the read\'s roofs in the outline\'s frame: x as the sheet\'s x, z up from the foot; refused on another sheet or a box 6 % off', () => {
    const N = (v: number) => ({ v, s: 'DERIVED' as const })
    const P = (x: number, y: number) => ({ x: N(x), y: N(y) })
    const plan = { frameId: 'frame-plan', frame: { anchor: '', widthM: N(16), depthM: N(8) }, closure: { state: 'CLOSED', why: '' }, roofs: [
      { id: 'R1', covers: [P(0, 0), P(10, 0), P(10, 8), P(0, 8)], kind: 'GABLE', ridge: 'X', eavesM: N(3.2), ridgeM: N(6), pitchDeg: { v: null, s: 'UNKNOWN' }, meets: [] },
      { id: 'R2', covers: [P(10, 2), P(16, 2), P(16, 8), P(10, 8)], kind: 'GABLE', ridge: 'Y', eavesM: N(2.6), ridgeM: N(4.4), pitchDeg: { v: null, s: 'UNKNOWN' }, meets: [{ roofId: 'R1', how: 'SEPARATE' }] },
    ] }
    const pr = { version: '1.1.0', promptVersion: 'plan-read/2', usd: 0, reads: [{ frameId: 'frame-plan', storey: 'GROUND', raw: null, plan, refused: [], usd: 0, model: 'm', promptVersion: 'plan-read/2', response: 'COMPLETE' }] } as unknown as PlanReadSummary
    const parts = roofPartsOf(pr, 'frame-plan', OUTLINE.outline) ?? []
    expect(parts).toHaveLength(2)
    const g = parts.find((q) => q.id === 'R2') as RoofPart
    // the sheet's y 2..8 (from the top) is z 0..6 up from the foot
    expect(g.rect.minZ).toBeCloseTo(0, 6)
    expect(g.rect.maxZ).toBeCloseTo(6, 6)
    expect(g.ridge).toBe('Z')
    expect(g.relation).toBe('SEPARATE')
    expect(roofPartsOf(pr, 'frame-other', OUTLINE.outline)).toBeUndefined()
    expect(roofPartsOf(pr, 'frame-plan', OUTLINE.outline.map((q) => ({ x: q.x * 1.06, z: q.z })))).toBeUndefined()
  })
})
