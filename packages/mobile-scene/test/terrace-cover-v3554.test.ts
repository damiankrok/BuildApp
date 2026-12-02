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
    expect(model.terraces.find((t) => t.id === 'terrace-rear-66')?.cover).toMatchObject({ kind: 'BOARDS', along: 'X', width: 0.26, gap: 0.022 })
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
    // rows across z with a gap: the distinct z edges of the tops come in board / gap pairs
    const zs = [...new Set(cover.triangles.flatMap((x) => [x.a, x.b, x.c]).filter((p) => Math.abs(p.y - top) < 1e-6).map((p) => Math.round(p.z * 1e4)))].sort((a, b) => a - b)
    const steps = zs.slice(1).map((z, i) => z - zs[i])
    // v3.55.9: 26 cm boards with a 2.2 cm joint, the rows eased to fit the terrace whole (3.09 m: 11 rows of 26.09 cm)
    expect(steps).toContain(220) // the 22 mm gap
    expect(steps).toContain(2609) // an eased 261 mm board
    expect(steps.every((d) => Math.abs(d - 220) <= 1 || Math.abs(d - 2609) <= 1)).toBe(true) // no sliver row at either edge
    expect(cover.triangles.length / 12).toBeGreaterThan(30)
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
