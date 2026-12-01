/**
 * v3.55.3: the OWNER's points on APK 1364 — framed triangular glazing with balcony doors, a glazed entrance leaf, a
 * sectional door on its track, a chimney's crown, a rooflight's collar, the balconies' timber soffits and the front
 * frame's timber lining, a band reaching the door that stands in it — through general rules and the correction
 * executor, never by hand.
 */
import { describe, expect, it } from 'vitest'
import { applyDeliveryRules, compileBuilding, geometryClosureAudit } from '../../geometry/src/index.js'
import { validateModel } from '../../model/src/index.js'
import { sealedOwnerModel, SCENES } from '../scripts/scenes.js'
import { applyObservations, OBSERVATIONS_V3553 } from '../../../research/source-to-model/marcowki-audit/observations-v3553.js'

const base = applyDeliveryRules(sealedOwnerModel('marcowki-c-v35423', '2ac7ee126a342a924c7a7fe28cb106708fb19976952209e49b24aaeb1ee1386e', 'owner-v35423')).model
const observed = applyObservations(base)
const model = SCENES.find((s) => s.key === 'marcowki-c-v35501')?.build() as typeof base
const scene = compileBuilding(model)
const meshesOf = (id: string) => scene.meshes.filter((m) => m.objectId === id)

describe('the perspectives read through the correction executor', () => {
  it('commits every observation, each with its picture and box', () => {
    expect(observed.records.map((r) => r.status)).toEqual(OBSERVATIONS_V3553.map(() => 'COMMITTED'))
    for (const r of observed.records) expect(r.bound?.box).toBeDefined()
    expect(validateModel(model).ok).toBe(true)
  })
})

describe('framed triangular glazing with a balcony door', () => {
  it('builds a mullion, a transom, a door-height sash with its handle, and fixed glass above and beside', () => {
    for (const id of ['opening-1-front-4-0-unit', 'opening-1-rear-6-0-unit', 'opening-1-rear-6-1-unit']) {
      const ms = meshesOf(id)
      expect(ms.some((m) => m.part === 'WINDOW_MULLION')).toBe(true)
      const moving = ms.filter((m) => m.motion)
      expect(new Set(moving.map((m) => m.part))).toEqual(new Set(['WINDOW_FRAME', 'WINDOW_GLASS', 'WINDOW_HANDLE']))
      expect(ms.some((m) => m.part === 'WINDOW_GLASS' && !m.motion)).toBe(true)
    }
  })
})

describe('the entrance door', () => {
  it('is one leaf across the opening with a light inside it, a pull bar outside and a lever inside', () => {
    const d = model.doors.find((x) => x.id === 'opening-0-front-0-1-leaf')
    expect(d?.assembly?.panels).toEqual([{ kind: 'LEAF', fraction: 1, hinge: 'RIGHT', glazing: 'STRIP' }])
    const ms = meshesOf('opening-0-front-0-1-leaf')
    expect(ms.some((m) => m.part === 'DOOR_GLASS' && m.motion)).toBe(true)
  })
})

describe('the sectional garage door', () => {
  it('moves section by section on its track, each its own group', () => {
    const sections = meshesOf('opening-0-front-8-0-leaf').filter((m) => m.motion?.track)
    expect(sections.length).toBeGreaterThanOrEqual(3)
    expect(new Set(sections.map((m) => m.motion?.group)).size).toBe(sections.length)
    const t = sections.map((m) => m.motion?.track?.start ?? -1).sort((a, b) => a - b)
    expect(t[0]).toBe(0)
  })
})

describe('chimneys, rooflights, linings', () => {
  it('crowns each chimney round an open flue', () => {
    for (const c of model.chimneys) expect(c.crown).toBeDefined()
    expect(meshesOf('chimney-0')[0].triangles.length).toBeGreaterThan(12 * 4)
  })

  it('collars each rooflight over the covering, apart from its blockers', () => {
    for (const r of model.rooflights) expect(meshesOf(r.id).some((m) => m.part === 'ROOF_TRIM' && !m.motion)).toBe(true)
  })

  it('clads both balconies\' soffits and the front frame\'s inner faces in timber, the garden frame not', () => {
    expect(model.balconies.map((b) => b.soffitMaterialId)).toEqual(['mat-timber', 'mat-timber'])
    expect(model.wallPanels.find((p) => p.id === 'roof-main:gable-frame-min-z')?.liningMaterialId).toBe('mat-timber')
    expect(model.wallPanels.find((p) => p.id === 'roof-main:gable-frame-max-z')?.liningMaterialId).toBeUndefined()
    expect(meshesOf('balcony-front-1').map((m) => m.materialId).sort()).toEqual(['mat-render-dark', 'mat-timber'])
  })

  it('runs the side wall\'s dark band to the door standing in it', () => {
    const r = model.surfaceRegions.find((x) => x.id === 'appearance-west-ring-main-0-w3-dark-render-0')
    expect(Math.min(...(r?.outline ?? []).map((p) => p.a))).toBeCloseTo(3.664197, 5)
  })

  it('adds no closure finding the v3.55.2 delivery did not have', () => {
    const key = (f: { code: string; message: string }) => `${f.code} ${f.message}`
    const before = new Set(geometryClosureAudit(base, compileBuilding(base)).findings.map(key))
    const added = geometryClosureAudit(model, scene).findings.map(key).filter((k) => !before.has(k))
    expect(added).toEqual([])
  })
})
