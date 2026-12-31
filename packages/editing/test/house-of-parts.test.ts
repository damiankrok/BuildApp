/**
 * 1439. What is one thing to whoever lives in the house is one thing in the model: a face of a wall is one surface
 * whatever it is finished with, and the deep band before a flat roof is a beam of its own, not a part of the roof.
 */
import { mkdtempSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { describe, expect, it } from 'vitest'
import { applyDeliveryRules, compileBuilding, flushWith, type CompiledScene } from '@buildapp/geometry'
import { detachRoofBands, serializeModel, validateModel, type CanonicalBuildingModel, type LinearSolid } from '@buildapp/model'
import { HouseEditorEngine } from '../src/engine.js'
import { facadeOf } from '../src/facades.js'
import { performEdit, type Edit } from '../src/index.js'
import { HOUSES } from './support/houses.js'

const beamOf = (m: CanonicalBuildingModel): LinearSolid | undefined => m.linearSolids.find((s) => s.role === 'BEAM' && s.id.endsWith(':beam') && m.roofs.some((r) => `${r.id}:beam` === s.id))
const alone = (s: CompiledScene): string => JSON.stringify([s.meshes, s.diagnostics, s.stats, s.bounds])

function done(model: CanonicalBuildingModel, edit: Edit): CanonicalBuildingModel {
  const r = performEdit(model, edit, 1)
  if (!r.ok) throw new Error(JSON.stringify([edit, r.refusal]))
  return r.model
}

describe('a finish is a part of its wall', () => {
  for (const { key, model } of HOUSES) it(key, () => {
    const ruled = applyDeliveryRules(model).model
    const seated = new Map(ruled.surfaceRegions.filter((r) => r.seated).map((r) => [r.id, r]))
    const meshes = compileBuilding(ruled).meshes
    // no plate of its own on a face: only what lines the jambs of an opening still names the region
    for (const m of meshes) if (m.part === 'SURFACE_REGION' && seated.has(m.objectId)) expect(m.solidId, m.objectId).toMatch(/:reveal:/)
    for (const m of meshes) if (m.surfaceRegionId !== undefined) {
      const r = seated.get(m.surfaceRegionId)
      expect([m.objectId, m.part, m.materialId]).toEqual([r?.hostId, 'WALL', r?.materialId])
    }
    // two regions of one material never lie one in the other on one face
    const all = [...seated.values()].filter((r) => !r.outline && !r.layer)
    for (const r of all) for (const o of all) if (r !== o && r.hostId === o.hostId && r.face === o.face && r.materialId === o.materialId) {
      expect(r.rect.a0 >= o.rect.a0 && r.rect.a1 <= o.rect.a1 && r.rect.b0 >= o.rect.b0 && r.rect.b1 <= o.rect.b1, `${r.id} in ${o.id}`).toBe(false)
    }
  })
})

describe('the band before a flat roof', () => {
  const houses = HOUSES.map((h) => ({ key: h.key, model: applyDeliveryRules(h.model).model })).filter((h) => beamOf(h.model))
  it('is a beam in at least one house', () => expect(houses.length).toBeGreaterThan(0))
  for (const { key, model } of houses) {
    const beam = beamOf(model)!
    const roof = model.roofs.find((r) => `${r.id}:beam` === beam.id)!
    const metal = (m: CanonicalBuildingModel): LinearSolid[] => m.linearSolids.filter((s) => s.role === 'COPING' && s.hostId === beam.id)
    const engine = (m: CanonicalBuildingModel): HouseEditorEngine => {
      const e = new HouseEditorEngine()
      const dir = mkdtempSync(join(tmpdir(), 'parts-'))
      writeFileSync(join(dir, 'house.json'), serializeModel(m))
      expect(e.handle({ id: 1, op: 'OPEN', model: join(dir, 'house.json'), work: join(dir, 'work') }).ok).toBe(true)
      return e
    }
    it(`${key}: the rules leave it as it is the second time`, () => {
      expect(applyDeliveryRules(model).model).toEqual(model)
      expect(validateModel(model).ok).toBe(true)
      expect(roof.edgeMembers?.fascia).toBeUndefined()
      expect(compileBuilding(model).diagnostics.filter((d) => d.severity === 'ERROR')).toEqual([])
    })
    it(`${key}: it is made longer where a balcony was in the way`, () => {
      const range = (m: CanonicalBuildingModel): number => {
        const s = engine(m).handle({ id: 2, op: 'INSPECT', target: beam.id }) as unknown as { sheet: { params: { key: string; min?: number; max?: number }[] } }
        const p = s.sheet.params.find((x) => x.key === 'edgeMinX' || x.key === 'edgeMinZ')!
        return p.max! - p.min!
      }
      const beside = model.balconies.reduce((m, b) => done(m, { type: 'REMOVE', target: b.id } as Edit), model)
      expect(range(beside)).toBeGreaterThan(range(model) + (model.balconies.length > 0 ? 1 : -1))
    })
    it(`${key}: its metal goes with it, and it with the wall it lies against`, () => {
      const wall = model.walls.find((w) => w.kind === 'EXTERIOR' && w.levelId === roof.levelId && Math.abs(w.start.z - w.end.z) < 1e-6 &&
        Math.abs(Math.abs(w.start.z - beam.start.z) - beam.depth / 2) < 0.02 && Math.abs((w.start.x + w.end.x) / 2 - (beam.start.x + beam.end.x) / 2) < Math.abs(beam.end.x - beam.start.x) / 2)
      if (!wall) return
      const after = done(model, { type: 'SET', target: wall.id, values: { push: 0.3 } } as Edit)
      const by = after.linearSolids.find((s) => s.id === beam.id)!.start.z - beam.start.z
      expect(Math.abs(by)).toBeCloseTo(0.3, 3)
      expect(metal(after).length).toBe(metal(model).length)
      for (const m of metal(model)) expect(after.linearSolids.find((s) => s.id === m.id)!.start.z - m.start.z).toBeCloseTo(by, 3)
    })
    it(`${key}: it is painted with the wall under it, end to end, and the metal on it is not`, () => {
      const facade = model.walls.flatMap((w) => (['OUTER', 'START', 'END'] as const).map((s) => facadeOf(model, w.id, s))).find((f) => f?.pieces.some((p) => p.id === beam.id))
      if (!facade) throw new Error('the beam is of no surface')
      const way = `${Math.round(facade.plane.way.x)}:${Math.round(facade.plane.way.z)}`
      const after = done(model, { type: 'SET', target: facade.wallId, values: { colour: '#123456', finish: 'TIMBER_VERTICAL', scope: `PLANE:${way}` } } as Edit)
      const paint = after.materials.find((m) => m.color === '#123456')!.id
      const worn = (id: string) => new Set(compileBuilding(after).meshes.filter((m) => m.objectId === id).flatMap((m) => m.triangles.filter((t) => flushWith(facade.plane, t)).map(() => m.materialId)))
      for (const p of facade.pieces) expect([...worn(p.id)], p.id).toEqual([paint])
      for (const m of metal(model)) expect(worn(m.id).has(paint), m.id).toBe(false)
      // a look of its own takes the paint off it again
      const own = done(after, { type: 'SET', target: beam.id, values: { colour: '#654321' } } as Edit)
      expect((own.sideFinishes ?? []).some((s) => s.hostId === beam.id)).toBe(false)
    })
    it(`${key}: it is made deeper without the roof`, () => {
      const after = done(model, { type: 'SET', target: beam.id, values: { height: beam.width + 0.05 } } as Edit)
      expect(after.roofs).toEqual(model.roofs)
    })
  }
})

it('a band that was painted before is a beam painted the same', () => {
  const r = HOUSES.map((h) => h.model).find((m) => beamOf(m))!
  const beam = beamOf(r)!
  const roof = r.roofs.find((x) => `${x.id}:beam` === beam.id)!
  const material = r.materials.find((m) => m.id !== beam.materialId)!.id
  const flush = { wallId: r.walls.find((w) => w.kind === 'EXTERIOR')!.id, side: 'START' as const }
  const old: CanonicalBuildingModel = {
    ...r,
    linearSolids: r.linearSolids.filter((s) => s.id !== beam.id && s.hostId !== beam.id),
    roofs: r.roofs.map((x) => (x.id === roof.id ? { ...x, footprint: { ...x.footprint, minZ: beam.start.z - beam.depth / 2 }, edgeMembers: { ...x.edgeMembers, fascia: { sides: ['MIN_Z'], topOffset: 0.24, height: beam.width, depth: beam.depth, materialId: beam.materialId, soffitMaterialId: beam.soffitMaterialId } } } : x)),
    sideFinishes: [{ hostId: roof.id, flushWith: flush, materialId: material }],
  }
  const made = detachRoofBands(old)
  expect(made.detached).toEqual([beam.id])
  expect(made.model.sideFinishes).toContainEqual({ hostId: beam.id, flushWith: flush, materialId: material })
})

/** What was worked out before is given out again only where nothing it came of has changed. */
describe('a house compiled while it is edited is the house compiled from nothing', () => {
  for (const { key, model } of HOUSES) it(key, () => {
    compileBuilding(model)
    const wall = model.walls.find((w) => w.kind === 'EXTERIOR')!
    const inner = model.walls.find((w) => w.kind !== 'EXTERIOR')
    const opening = model.openings[0]
    const tried: Edit[] = [
      { type: 'SET', target: wall.id, values: { push: 0.2 } },
      { type: 'SET', target: wall.id, values: { push: -0.2 } },
      ...(inner ? [{ type: 'SET', target: inner.id, values: { distanceMinX: 1.5 } }, { type: 'SET', target: inner.id, values: { distanceMinZ: 1.5 } }] : []),
      ...(opening ? [{ type: 'SET', target: opening.id, values: { width: opening.width - 0.1 } }] : []),
      ...model.roofs.slice(0, 2).flatMap((r) => [{ type: 'SET', target: r.id, values: { pitch: 33 } }, { type: 'SET', target: r.id, values: { thickness: 0.3 } }]),
      ...model.balconies.slice(0, 1).map((b) => ({ type: 'REMOVE', target: b.id })),
    ] as Edit[]
    let took = 0
    for (const edit of tried) {
      const r = performEdit(model, edit, 1)
      if (!r.ok) continue
      took++
      expect(alone(compileBuilding(r.model)), JSON.stringify(edit)).toBe(alone(compileBuilding(structuredClone(r.model))))
    }
    expect(took).toBeGreaterThan(0)
    expect(alone(compileBuilding(model))).toBe(alone(compileBuilding(structuredClone(model))))
  })
})
