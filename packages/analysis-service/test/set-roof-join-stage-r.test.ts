/**
 * Stage R (registry 1.14.0, executor 1.14.0): SET_ROOF_JOIN — the remote reader STATES how a wing's roof meets the main
 * roof (VALLEY: one roof; STOP: the wing's roof ends against the other) and where its ridge stands (LEVEL / BELOW), with
 * a picture and a box; the analyzer lays the junction (the roof-system solver through `joinRoofSystems`). Offline,
 * through the executor: no consultant is called. The base is Bakopy G2E as APK 1381 shipped it (the wing's planes
 * stopping at the party line); a second base is that model with the wing's ridge lowered, as a reading might have it.
 */
import { describe, expect, it } from 'vitest'
import { applyDeliveryRules } from '@buildapp/geometry'
import { restateGableRidge, validateModel } from '@buildapp/model'
import { sealedOwnerModel } from '../../mobile-scene/scripts/scenes.js'
import { executeCorrections, modelRevision } from '../src/consult/correct/execute.js'
import type { BindPicture, CorrectionProposal } from '../src/consult/correct/execute.js'
import { CAPABILITIES, capabilityPrompt, CORRECTION_REGISTRY_VERSION, PATCH_OPERATIONS, PATCH_SCHEMA } from '../src/consult/correct/registry.js'

const sealed = sealedOwnerModel('bakopy-g2e-v3610', 'b5de2fd46676af945314c9d3e9edc1758bd08a41d661526844d6071338801a20', 'owner-v3610')
const picture = { n: 3, frameId: 'frame-garden', projection: 'PERSPECTIVE', transform: { x0: 0, y0: 0, scale: 1 }, raster: { width: 10, height: 10, data: new Uint8Array(300), channels: 3 }, sourceByteHash: 'c'.repeat(64) } as unknown as BindPicture
const box = { x0: 2, y0: 1, x1: 9, y1: 6 }
type M = typeof sealed
const propose = (m: M, patch: CorrectionProposal['patch'], targetId = 'roof-attached-0-plane-high', id = 'j1'): CorrectionProposal => ({ proposalId: id, baseRevision: modelRevision(m), operation: 'SET_ROOF_JOIN', targetId, patch, origin: 'REVIEW', uncertainty: 'LOW' })
const run = (m: M, p: CorrectionProposal) => executeCorrections({ model: m, views: [], pictures: [picture], proposals: [p] })
const valleysOf = (m: M) => m.roofEdges.filter((e) => e.kind === 'VALLEY')

describe('SET_ROOF_JOIN: a reader states how two roofs meet; the analyzer lays the junction', () => {
  it('is offered to the consultant with its fields (registry 1.14.0)', () => {
    expect(CORRECTION_REGISTRY_VERSION).toBe('1.14.0')
    expect(PATCH_OPERATIONS).toContain('SET_ROOF_JOIN')
    expect(capabilityPrompt()).toContain('SET_ROOF_JOIN —')
    expect(CAPABILITIES.SET_ROOF_JOIN.params).toEqual(['picture', 'box', 'joinTo', 'meets', 'ridgeAt'])
    expect(PATCH_SCHEMA.properties.meets.enum).toEqual(['VALLEY', 'STOP'])
    expect(PATCH_SCHEMA.properties.ridgeAt.enum).toEqual(['LEVEL', 'BELOW'])
  })

  it('VALLEY, ridge LEVEL: the wing runs into the main roof — one roof under the main id, two valleys', () => {
    expect(valleysOf(sealed)).toHaveLength(0)
    const out = run(sealed, propose(sealed, { picture: 3, box, joinTo: 'roof-main', meets: 'VALLEY', ridgeAt: 'LEVEL' }))
    expect(out.records[0].status).toBe('COMMITTED')
    expect(validateModel(out.model).ok).toBe(true)
    expect(out.model.roofs.some((r) => r.id === 'roof-main')).toBe(false)
    const roof = out.model.assemblies.find((a) => a.id === 'roof-main')
    expect(roof?.kind === 'ROOF' && roof.planeIds.length).toBe(5)
    expect(valleysOf(out.model)).toHaveLength(2)
    // the statement is kept beside the model, with its picture
    expect(out.model.constraints.some((c) => c.property === 'roofJoin' && (c.note ?? '').startsWith('VALLEY'))).toBe(true)
    expect(out.records[0].bound?.ids).toEqual(['roof-attached-0-plane-high', 'roof-main'])
    // stated again on the joined roof: nothing more to do, and nothing changes
    const again = run(out.model, propose(out.model, { picture: 3, box, joinTo: 'roof-main', meets: 'VALLEY' }, 'roof-attached-0-plane-low', 'j2'))
    expect(again.records[0].status).not.toBe('INVALID')
    expect(valleysOf(again.model)).toHaveLength(2)
  })

  it('a ridge stated LEVEL where the model holds it lower takes the main ridge’s height by its eaves and span', () => {
    const lowered = restateGableRidge(sealed, 'roof-attached-0-plane-low', 5.6) as M
    expect(lowered).toBeDefined()
    const out = run(lowered, propose(lowered, { picture: 3, box, joinTo: 'roof-main', meets: 'VALLEY', ridgeAt: 'LEVEL' }))
    expect(out.records[0].status).toBe('COMMITTED')
    const ridge = out.model.roofEdges.find((e) => e.kind === 'RIDGE' && e.planeIds.includes('roof-attached-0-plane-low'))
    expect(ridge?.start.y).toBeCloseTo(6.28, 2)
    // both valleys end on the main ridge
    for (const v of valleysOf(out.model)) expect([v.start, v.end].sort((a, b) => b.y - a.y)[0].x).toBeCloseTo(8.689249 / 2, 3)
  })

  it('ridge BELOW where the model holds it level contradicts the model: refused with what would settle it', () => {
    const out = run(sealed, propose(sealed, { picture: 3, box, joinTo: 'roof-main', meets: 'VALLEY', ridgeAt: 'BELOW' }))
    expect(out.records[0]).toMatchObject({ status: 'INVALID', code: 'CONTRADICTS_MODEL' })
    expect(out.model.roofs.some((r) => r.id === 'roof-main')).toBe(true)
  })

  it('STOP: the wing’s roof stays apart through every later delivery; on a roof already joined it is a contradiction', () => {
    const out = run(sealed, propose(sealed, { picture: 3, box, joinTo: 'roof-main', meets: 'STOP' }))
    expect(out.records[0].status).toBe('COMMITTED')
    const delivered = applyDeliveryRules(out.model)
    expect(delivered.record.roofJoins?.joined ?? []).toEqual([])
    expect(delivered.model.roofs.some((r) => r.id === 'roof-main')).toBe(true)
    expect(valleysOf(delivered.model)).toHaveLength(0)
    const joined = applyDeliveryRules(sealed).model
    expect(run(joined, propose(joined, { picture: 3, box, joinTo: 'roof-main', meets: 'STOP' })).records[0]).toMatchObject({ status: 'INVALID', code: 'CONTRADICTS_MODEL' })
  })

  it('refuses a claim with no picture, no host, no form, and targets that are not roofs', () => {
    expect(run(sealed, propose(sealed, { joinTo: 'roof-main', meets: 'VALLEY' })).records[0].status).toBe('NEEDS_EVIDENCE')
    expect(run(sealed, propose(sealed, { picture: 3, box, meets: 'VALLEY' })).records[0].status).toBe('INVALID')
    expect(run(sealed, propose(sealed, { picture: 3, box, joinTo: 'roof-main' })).records[0].status).toBe('INVALID')
    expect(run(sealed, propose(sealed, { picture: 3, box, joinTo: 'roof-main', meets: 'VALLEY' }, 'ring-main-0-w0')).records[0].status).not.toBe('COMMITTED')
  })

  it('SET_ROOF_MODULE names the composite roof by its id (or one of its planes) and sets its module, valleys lined', () => {
    const joined = applyDeliveryRules(sealed).model
    const p: CorrectionProposal = { proposalId: 'm1', baseRevision: modelRevision(joined), operation: 'SET_ROOF_MODULE', targetId: 'roof-attached-0-plane-low', patch: { picture: 3, box, roofModule: 'RAFTER_TILED', verge: 'NONE' }, origin: 'REVIEW', uncertainty: 'LOW' }
    const out = run(joined, p)
    expect(out.records[0].status).toBe('COMMITTED')
    const roof = out.model.assemblies.find((a) => a.id === 'roof-main')
    expect(roof?.kind === 'ROOF' && roof.module?.verge).toBeUndefined()
    expect(roof?.kind === 'ROOF' && roof.module?.valley?.kind).toBe('FLASHING')
  })
})
