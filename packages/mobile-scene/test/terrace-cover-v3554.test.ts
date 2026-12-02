/**
 * v3.55.4: a terrace's covering is laid piece by piece by the delivery rules and the compiler — boards on a deck,
 * slabs on paving — each a closed solid, with real gaps, on a platform that stops at the covering's underside; and a
 * flat roof's edge band meets its parapet walls' top. General rules, run here on the showcase's sealed input.
 */
import { describe, expect, it } from 'vitest'
import { alignParapetBands, assignTerraceCovers } from '@buildapp/model'
import { applyDeliveryRules, compileBuilding } from '@buildapp/geometry'
import { sealedOwnerModel } from '../scripts/scenes.js'

const sealed = sealedOwnerModel('marcowki-c-v35423', '2ac7ee126a342a924c7a7fe28cb106708fb19976952209e49b24aaeb1ee1386e', 'owner-v35423')
const ruled = applyDeliveryRules(sealed).model
const scene = compileBuilding(ruled)
const key = (p: { x: number; y: number; z: number }) => `${p.x.toFixed(6)},${p.y.toFixed(6)},${p.z.toFixed(6)}`

describe('terrace coverings laid as pieces', () => {
  it('gives a deck boards and paving slabs along the long side, and is idempotent', () => {
    const { model, covered } = assignTerraceCovers(sealed)
    expect(covered.sort()).toEqual(['terrace-front-66', 'terrace-rear-66'])
    expect(model.terraces.find((t) => t.id === 'terrace-rear-66')?.cover).toMatchObject({ kind: 'BOARDS', along: 'X', width: 0.34, gap: 0.035, border: 0.34 })
    expect(model.terraces.find((t) => t.id === 'terrace-front-66')?.cover?.kind).toBe('SLABS')
    expect(assignTerraceCovers(model).covered).toEqual([])
  })

  it('compiles each piece as a closed solid on the platform, with gaps between them', () => {
    const t = ruled.terraces.find((x) => x.id === 'terrace-rear-66')!
    const cover = scene.meshes.find((m) => m.objectId === t.id && m.part === 'TERRACE_COVER')!
    const platform = scene.meshes.find((m) => m.objectId === t.id && m.part === 'TERRACE')!
    // closed: every edge shared by two triangles
    const edges = new Map<string, number>()
    for (const tr of cover.triangles) for (const [a, b] of [[tr.a, tr.b], [tr.b, tr.c], [tr.c, tr.a]] as const) { const s = [key(a), key(b)].sort().join('|'); edges.set(s, (edges.get(s) ?? 0) + 1) }
    expect([...edges.values()].every((n) => n === 2)).toBe(true)
    // the pieces' tops are the terrace's top, the platform's top the covering's underside
    const top = t.topOffset
    expect(Math.max(...cover.triangles.flatMap((x) => [x.a.y, x.b.y, x.c.y]))).toBeCloseTo(top, 6)
    expect(Math.max(...platform.triangles.flatMap((x) => [x.a.y, x.b.y, x.c.y]))).toBeCloseTo(top - (t.cover?.thickness ?? 0), 6)
    // v3.60.0: a FINISHED deck — a border board along every edge, the rows inside it, the whole terrace covered:
    // the pieces' top faces add up to the terrace's area less the joints (no piece left out, no hole at a row's end)
    const area2 = (p: Array<{ x: number; z: number }>): number => Math.abs(p.reduce((a, q, i) => a + q.x * p[(i + 1) % p.length].z - p[(i + 1) % p.length].x * q.z, 0)) / 2
    let laid = 0
    for (const x of cover.triangles) if (Math.abs(x.a.y - top) < 1e-6 && Math.abs(x.b.y - top) < 1e-6 && Math.abs(x.c.y - top) < 1e-6) laid += area2([x.a, x.b, x.c])
    const whole = area2(t.polygon)
    expect(laid / whole).toBeGreaterThan(0.86)
    expect(laid / whole).toBeLessThan(0.97)
    // the border: along the outer edge (z = max) the pieces' outermost 0.34 m is one run of boards, cut only at butt
    // joints — every top vertex on the edge line belongs to a border board (no row's end shows there)
    const zMax = Math.max(...t.polygon.map((q) => q.z))
    const edge = cover.triangles.flatMap((x) => [x.a, x.b, x.c]).filter((q) => Math.abs(q.y - top) < 1e-6 && Math.abs(q.z - zMax) < 1e-6)
    const xs = [...new Set(edge.map((q) => Math.round(q.x * 1e3)))].sort((a, b) => a - b)
    expect(xs.length).toBeLessThanOrEqual(8) // three boards' ends at most, against eleven rows' ends before
    // the platform under a finished deck is the house's base, not a second layer of boards
    expect(platform.materialId).toBe(ruled.slabs.find((sl) => sl.levelId === t.levelId && sl.materialId !== undefined)?.materialId)
    expect(cover.materialId).toBe(t.materialId)
  })

  it('brings a flat roof\'s edge band up to its parapet walls\' top (no step at the corners)', () => {
    const { model, aligned } = alignParapetBands(sealed)
    expect(aligned).toEqual(['roof-attached-0'])
    const r = model.roofs.find((x) => x.id === 'roof-attached-0')!
    const f = r.edgeMembers?.fascia
    expect(r.eaveOffset + (f?.topOffset ?? 0)).toBeCloseTo(3.115904, 6)
    expect(alignParapetBands(model).aligned).toEqual([])
  })
})
