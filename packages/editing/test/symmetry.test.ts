import { describe, expect, it } from 'vitest'
import { openingRing, wallPlanPointOf, type CanonicalBuildingModel } from '@buildapp/model'
import { performEdit } from '../src/index.js'
import { editorOf } from '../src/perform.js'
import type { Edit } from '../src/protocol.js'
import { twinOf } from '../src/symmetry.js'
import { HOUSES } from './support/houses.js'

const edit = (m: CanonicalBuildingModel, e: Edit, n = 1): CanonicalBuildingModel => {
  const r = performEdit(m, e, n)
  if (!r.ok) throw new Error(`${JSON.stringify(e)} ${JSON.stringify(r.refusal)}`)
  return r.model
}
const house = HOUSES.find((h) => h.key === 'dom-w-mystkowie')!.model

/** The corners of a window on the plan and up, whichever way its wall runs. */
const corners = (m: CanonicalBuildingModel, id: string): [number, number, number][] => {
  const o = m.openings.find((x) => x.id === m.windows.find((w) => w.id === id)!.openingId)!
  const w = m.walls.find((x) => x.id === o.wallId)!
  const y = m.levels.find((l) => l.id === w.levelId)!.elevation + w.baseOffset
  return openingRing(o).map((p) => { const q = wallPlanPointOf(w, p.a, 0); return [q.x, y + p.b, q.z] })
}
const mirrored = (m: CanonicalBuildingModel, a: string, b: string): void => {
  const s = m.constraints.find((c) => c.kind === 'SYMMETRY')!.plane!
  const other = corners(m, b)
  for (const [x, y, z] of corners(m, a)) {
    const k = 2 * ((x - s.at.x) * s.normal.x + (z - s.at.z) * s.normal.z)
    const [px, pz] = [x - k * s.normal.x, z - k * s.normal.z]
    expect(Math.min(...other.map((q) => Math.hypot(q[0] - px, q[1] - y, q[2] - pz)))).toBeLessThan(0.003)
  }
}

describe('two things that mirror each other', () => {
  // every wall with two windows of its own in it: the slanted ones under a gable among them
  const walls = HOUSES.flatMap((h) => h.model.walls.flatMap((w) => {
    const ids = h.model.openings.filter((o) => o.wallId === w.id).flatMap((o) => h.model.windows.filter((x) => x.openingId === o.id).map((x) => ({ id: x.id, at: o.offset, raked: o.head?.kind === 'RAKED' || o.outline !== undefined }))).sort((a, b) => a.at - b.at)
    return ids.length === 2 ? [{ key: h.key, model: h.model, wall: w.id, a: ids[0].id, b: ids[1].id, raked: ids[0].raked && ids[1].raked }] : []
  }))
  const pairs = walls.flatMap((c) => { const r = performEdit(c.model, { type: 'PAIR', target: c.a, with: c.b }, 1); return r.ok ? [{ ...c, model: r.model }] : [] })

  it('has houses to try it on', () => {
    expect(pairs.length).toBeGreaterThan(0)
    expect(pairs.some((p) => p.raked)).toBe(true)
  })

  it('makes a pair of two windows, and keeps it one whichever is changed', () => {
    let tried = 0
    for (const p of pairs) {
      mirrored(p.model, p.a, p.b)
      expect(twinOf(p.model, p.a, editorOf)).toBe(p.b)
      for (const [one, two] of [[p.a, p.b], [p.b, p.a]]) for (const values of [{ width: 0.9 } as Record<string, number | string>, { offsetEnd: -0.1 }, { sill: 0.3 }, { openSide: 'RIGHT' }]) {
        const r = performEdit(p.model, { type: 'SET', target: one, values }, 2)
        if (!r.ok) continue
        tried++
        mirrored(r.model, one, two)
      }
    }
    expect(tried).toBeGreaterThan(3)
  })

  it('lets go again, and then changes one alone', () => {
    const p = pairs[0]
    const loose = edit(p.model, { type: 'PAIR', target: p.b, with: null }, 2)
    expect(twinOf(loose, p.a, editorOf)).toBeNull()
    expect(loose.constraints.some((c) => c.kind === 'SYMMETRY')).toBe(false)
    const was = corners(loose, p.b)
    expect(corners(edit(loose, { type: 'SET', target: p.a, values: { offsetEnd: -0.1 } }, 3), p.b)).toEqual(was)
  })

  it('goes with the one that is taken away', () => {
    const p = pairs[0]
    const left = edit(p.model, { type: 'REMOVE', target: p.a }, 2)
    expect(left.constraints.some((c) => c.kind === 'SYMMETRY')).toBe(false)
  })

  it('pairs chimneys: one moved and made wider, the other goes the other way', () => {
    const [a, b] = house.chimneys.map((c) => c.id)
    const on = edit(house, { type: 'PAIR', target: a, with: b })
    const s = on.constraints.find((c) => c.kind === 'SYMMETRY')!.plane!
    const at = (m: CanonicalBuildingModel, id: string) => { const f = m.chimneys.find((c) => c.id === id)!.footprint; return { x: (f.minX + f.maxX) / 2, z: (f.minZ + f.maxZ) / 2, w: f.maxX - f.minX, d: f.maxZ - f.minZ } }
    const p = at(on, a)
    const next = edit(on, { type: 'SET', target: a, values: { z: p.z + 0.4, width: p.w + 0.2 } }, 2)
    const [q, r] = [at(next, a), at(next, b)]
    expect(r.w).toBeCloseTo(q.w, 3)
    expect(r.d).toBeCloseTo(q.d, 3)
    expect(r.x).toBeCloseTo(q.x, 3)
    expect(r.z).toBeCloseTo(2 * s.at.z - q.z, 3)
  })

  it('does not pair a window with a chimney', () => {
    const r = performEdit(house, { type: 'PAIR', target: house.windows[0].id, with: house.chimneys[0].id }, 1)
    expect(r.ok ? 'OK' : r.refusal.code).toBe('NOT_ALIKE')
  })
})
