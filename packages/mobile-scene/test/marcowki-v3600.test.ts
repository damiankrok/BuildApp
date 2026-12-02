/**
 * v3.60.0 (OWNER on APK 1377): the openings checked against the plans again (the gable glazings stand where the plan
 * draws them, a balcony door's outer top corner lies on the raked head, the rooflights are the printed 78/118); and the
 * ROOF MODULE: `Roof.assembly`, given by a delivered rule and laid by the compiler — rafters, trimmers at the
 * rooflights, battens, verge flashings cut plumb at the eave, a ridge capping.
 */
import { describe, expect, it } from 'vitest'
import { assignRoofAssemblies, ROOF_ASSEMBLY_CATALOGUE, validateModel } from '@buildapp/model'
import { applyDeliveryRules, compileBuilding, compileRoofAssembly, roofGeometry, ROOF_FLASHING_CLEAR_M } from '@buildapp/geometry'
import { SCENES, sealedOwnerModel } from '../scripts/scenes.js'
import { ROOFLIGHT_PRINTED } from '../scripts/observations-v3553.js'

const m = SCENES.find((s) => s.key === 'marcowki-c-v35501')!.build()
const scene = compileBuilding(m)
const roof = m.roofs.find((r) => r.id === 'roof-main')!
const level = m.levels.find((l) => l.id === roof.levelId)!

describe('v3.60.0: openings against the plans', () => {
  it('a balcony door under a raked head has its outer top corner ON the head: the light over it is a triangle', () => {
    for (const id of ['opening-1-front-4-0', 'opening-1-rear-6-0', 'opening-1-rear-6-1']) {
      const o = m.openings.find((x) => x.id === id)!
      const w = m.windows.find((x) => x.openingId === id)!
      expect(w.module?.type).toBe('BALCONY_DOOR')
      const tr = w.module!.transoms![0]
      // the stated transom is the head's height over the mullion (within the frame's own width)
      const far = o.head?.kind === 'RAKED' ? o.head.heightFar : o.height
      const headAtMullion = o.height + (far - o.height) * w.mullions![0]
      expect(Math.abs(tr.height - headAtMullion)).toBeLessThan(0.08)
      // compiled: a transom bar is there (the mullion part holds more than the mullion's own box), and the door's
      // sash moves
      const fill = scene.meshes.filter((x) => x.openingId === id)
      expect(fill.some((x) => x.part === 'WINDOW_FRAME' && x.motion)).toBe(true)
      const bars = fill.find((x) => x.part === 'WINDOW_MULLION')!
      const ys = bars.triangles.flatMap((t) => [t.a.y, t.b.y, t.c.y]).map((y) => y - level.elevation)
      // some bar vertices lie at the transom's level, well under the mullion's top
      expect(ys.some((y) => Math.abs(y - (tr.height - 0.1)) < 0.12)).toBe(true)
    }
  })

  it('the rooflights are the printed 78/118 about the plan symbols, a mirrored pair across the ridge', () => {
    const lights = m.roofOpenings.filter((o) => o.kind === 'ROOFLIGHT')
    expect(lights).toHaveLength(3)
    for (const o of lights) {
      expect(o.footprint.maxZ - o.footprint.minZ).toBeCloseTo(ROOFLIGHT_PRINTED.width, 6)
      expect((o.footprint.maxX - o.footprint.minX) / Math.cos((roof.pitchDeg * Math.PI) / 180)).toBeCloseTo(ROOFLIGHT_PRINTED.length, 5)
      expect(o.evidence?.status).toBe('SOURCE_DERIVED')
    }
    const left = lights.find((o) => o.id === 'rooflight-left-0')!
    const right = lights.find((o) => o.id === 'rooflight-right-0')!
    expect(left.footprint.minX - roof.footprint.minX).toBeCloseTo(roof.footprint.maxX - right.footprint.maxX, 6)
    expect(left.footprint.minZ).toBeCloseTo(right.footprint.minZ, 6)
  })
})

describe('v3.60.0: the roof module', () => {
  it('a delivered rule gives a pitched roof the RAFTER_TILED module and leaves a flat roof its plate; idempotent', () => {
    expect(roof.assembly).toEqual(ROOF_ASSEMBLY_CATALOGUE.RAFTER_TILED)
    expect(m.roofs.find((r) => r.kind === 'FLAT')?.assembly).toBeUndefined()
    expect(assignRoofAssemblies(m).assembled).toEqual([])
    expect(validateModel(m).ok).toBe(true)
    const sealed = sealedOwnerModel('marcowki-c-v35423', '2ac7ee126a342a924c7a7fe28cb106708fb19976952209e49b24aaeb1ee1386e', 'owner-v35423')
    expect(sealed.roofs.every((r) => r.assembly === undefined)).toBe(true)
    expect(applyDeliveryRules(sealed).record.roofAssemblies).toEqual(['roof-main'])
    // a model that states no module compiles no member: sealed scenes keep their bytes
    expect(compileBuilding(sealed).meshes.some((x) => x.part === 'ROOF_RAFTER' || x.part === 'ROOF_BATTEN' || x.part === 'ROOF_FLASHING')).toBe(false)
  })

  it('compiles the members as the roof\'s own parts: closed solids, non-structural, hidden with the roof', () => {
    const parts = scene.meshes.filter((x) => x.objectId === 'roof-main' && ['ROOF_RAFTER', 'ROOF_BATTEN', 'ROOF_FLASHING'].includes(x.part))
    expect(parts.map((x) => x.part).sort()).toEqual(['ROOF_BATTEN', 'ROOF_FLASHING', 'ROOF_RAFTER'])
    expect(parts.every((x) => x.structural === false && x.objectKind === 'roof')).toBe(true)
    const key = (p: { x: number; y: number; z: number }) => `${p.x.toFixed(6)},${p.y.toFixed(6)},${p.z.toFixed(6)}`
    for (const part of parts.filter((x) => x.part !== 'ROOF_FLASHING')) {
      const edges = new Map<string, number>()
      for (const t of part.triangles) for (const [a, b] of [[t.a, t.b], [t.b, t.c], [t.c, t.a]] as const) { const s = [key(a), key(b)].sort().join('|'); edges.set(s, (edges.get(s) ?? 0) + 1) }
      expect([...edges.values()].every((n) => n === 2)).toBe(true)
    }
  })

  it('lays rafters about 0.8 m apart, stopped at the rooflights with a trimmer above and below; battens under every course', () => {
    const built = compileRoofAssembly(roof, roofGeometry(roof, level), m.roofOpenings.filter((o) => o.roofId === roof.id))
    // 14.6 m of roof: 18 bays a slope
    const bays = Math.round((roof.footprint.maxZ - roof.footprint.minZ) / roof.assembly!.rafter.spacing)
    expect(bays).toBe(18)
    // every opening on the roof cuts at least one rafter in two and gets its two trimmers
    const openings = m.roofOpenings.filter((o) => o.roofId === roof.id)
    expect(openings.length).toBe(5)
    expect(built.count.trimmers).toBeGreaterThanOrEqual(6) // the three rooflights at least
    expect(built.count.rafters).toBeGreaterThan(2 * bays)
    // the slope is 5.16 m: 16 courses at 0.33 m, a batten under the head of each
    expect(built.count.battens).toBeGreaterThanOrEqual(2 * 15)
    expect(built.count.verges).toBe(4)
    expect(built.count.ridges).toBe(2)
    // no member lies in an opening: a stack's hole is plumb (no vertex over its footprint at any depth); a
    // rooflight's is square to the roof (no vertex ON the roof's plane or above it over its footprint)
    const g = roofGeometry(roof, level)
    for (const o of openings) {
      const f = o.footprint
      const inside = (p: { x: number; y: number; z: number }) => p.x > f.minX + 0.01 && p.x < f.maxX - 0.01 && p.z > f.minZ + 0.01 && p.z < f.maxZ - 0.01 && (o.cut !== 'NORMAL_TO_ROOF' || p.y >= g.topAt(p.x, p.z) - 1e-6)
      for (const t of [...built.rafters, ...built.battens]) expect(inside(t.a) || inside(t.b) || inside(t.c)).toBe(false)
    }
  })

  it('cuts the verge flashings plumb: the eave end stands in one vertical plane just outside the eave\'s, the ridge end in the ridge\'s', () => {
    const built = compileRoofAssembly(roof, roofGeometry(roof, level), [])
    const pts = built.flashing.flatMap((t) => [t.a, t.b, t.c])
    const xMin = Math.min(...pts.map((p) => p.x))
    expect(xMin).toBeCloseTo(roof.footprint.minX - ROOF_FLASHING_CLEAR_M, 6)
    // at that plane the flashing has its whole depth: from over the tiles down the gable's face
    const atEave = pts.filter((p) => Math.abs(p.x - xMin) < 1e-6)
    const ys = atEave.map((p) => p.y)
    expect(Math.max(...ys) - Math.min(...ys)).toBeGreaterThan(0.2)
    // nothing of a verge flashing passes the ridge's plane from its own side: the two slopes' meet there
    const ridgeX = (roof.footprint.minX + roof.footprint.maxX) / 2
    const gableZ = roof.footprint.minZ - ROOF_FLASHING_CLEAR_M
    const front = built.flashing.filter((t) => [t.a, t.b, t.c].every((p) => p.z < roof.footprint.minZ + 0.2))
    expect(front.length).toBeGreaterThan(0)
    expect(Math.min(...front.flatMap((t) => [t.a.z, t.b.z, t.c.z]))).toBeLessThanOrEqual(gableZ + 1e-6)
    expect(front.flatMap((t) => [t.a, t.b, t.c]).some((p) => Math.abs(p.x - ridgeX) < 1e-6)).toBe(true)
  })
})
