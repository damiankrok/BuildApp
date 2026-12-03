/**
 * v3.60.0 (registry 1.12.0): SET_ROOF_MODULE — a reader states which module a pitched roof is and whether sheet metal
 * closes its verges and its ridge; the analyzer sets exactly that through the executor and the compiler lays the
 * members. Offline: no consultant is called.
 */
import { describe, expect, it } from 'vitest'
import { applyDeliveryRules, compileBuilding } from '@buildapp/geometry'
import { ROOF_ASSEMBLY_CATALOGUE } from '@buildapp/model'
import { sealedOwnerModel } from '../../mobile-scene/scripts/scenes.js'
import { executeCorrections, modelRevision } from '../src/consult/correct/execute.js'
import type { BindPicture, CorrectionProposal } from '../src/consult/correct/execute.js'
import { CAPABILITIES, capabilityPrompt, CORRECTION_REGISTRY_VERSION, PATCH_SCHEMA } from '../src/consult/correct/registry.js'
import { elementIndexOf, LISTED_TARGET_OPERATIONS } from '../src/consult/element-index.js'

const sealed = sealedOwnerModel('marcowki-c-v35423', '2ac7ee126a342a924c7a7fe28cb106708fb19976952209e49b24aaeb1ee1386e', 'owner-v35423')
const picture = { n: 1, frameId: 'frame-garden', projection: 'PERSPECTIVE', transform: { x0: 0, y0: 0, scale: 1 }, raster: { width: 10, height: 10, data: new Uint8Array(300), channels: 3 }, sourceByteHash: 'b'.repeat(64) } as unknown as BindPicture
const box = { x0: 1, y0: 1, x1: 8, y1: 5 }
const propose = (m: typeof sealed, patch: CorrectionProposal['patch'], targetId = 'roof-main'): CorrectionProposal => ({ proposalId: `r-${targetId}`, baseRevision: modelRevision(m), operation: 'SET_ROOF_MODULE', targetId, patch, origin: 'REVIEW', uncertainty: 'LOW' })
const run = (m: typeof sealed, p: CorrectionProposal) => executeCorrections({ model: m, views: [], pictures: [picture], proposals: [p] })
const parts = (m: typeof sealed) => new Set(compileBuilding(m).meshes.filter((x) => x.objectId === 'roof-main').map((x) => x.part))

describe('SET_ROOF_MODULE: the roof as the source shows it, built by the compiler', () => {
  it('is offered to the consultant with its fields, and the roofs are in the element index', () => {
    expect(CORRECTION_REGISTRY_VERSION).toBe('1.16.0')
    expect(capabilityPrompt()).toContain('SET_ROOF_MODULE —')
    expect(CAPABILITIES.SET_ROOF_MODULE.params).toEqual(['picture', 'box', 'roofModule', 'verge', 'ridge'])
    expect(PATCH_SCHEMA.properties.roofModule.enum).toEqual(['RAFTER_TILED'])
    expect(LISTED_TARGET_OPERATIONS).toContain('SET_ROOF_MODULE')
    expect(elementIndexOf(sealed).elements.some((e) => e.id === 'roof-main')).toBe(true)
  })

  it('sets the module on a roof that stated none: the compiler then lays rafters, battens and sheet metal', () => {
    expect(sealed.roofs.find((r) => r.id === 'roof-main')?.assembly).toBeUndefined()
    expect(parts(sealed).has('ROOF_RAFTER')).toBe(false)
    const out = run(sealed, propose(sealed, { picture: 1, box, roofModule: 'RAFTER_TILED' }))
    expect(out.records[0].status).toBe('COMMITTED')
    expect(out.model.roofs.find((r) => r.id === 'roof-main')?.assembly).toEqual(ROOF_ASSEMBLY_CATALOGUE.RAFTER_TILED)
    const p = parts(out.model)
    for (const part of ['ROOF_RAFTER', 'ROOF_BATTEN', 'ROOF_FLASHING'] as const) expect(p.has(part)).toBe(true)
    // nothing else changed
    expect(out.model.walls).toEqual(sealed.walls)
    expect(out.model.roofs.find((r) => r.id === 'roof-attached-0')).toEqual(sealed.roofs.find((r) => r.id === 'roof-attached-0'))
  })

  it('states an edge the picture shows unfinished: no verge flashing, the ridge capping stays; the delivered rule does not put it back', () => {
    const out = run(sealed, propose(sealed, { picture: 1, box, roofModule: 'RAFTER_TILED', verge: 'NONE' }))
    expect(out.records[0].status).toBe('COMMITTED')
    const a = out.model.roofs.find((r) => r.id === 'roof-main')?.assembly
    expect(a?.verge).toBeUndefined()
    expect(a?.ridge).toEqual(ROOF_ASSEMBLY_CATALOGUE.RAFTER_TILED.ridge)
    const ruled = applyDeliveryRules(out.model)
    expect(ruled.record.roofAssemblies).toEqual([])
    expect(ruled.model.roofs.find((r) => r.id === 'roof-main')?.assembly?.verge).toBeUndefined()
  })

  it('refuses a flat roof, a claim with no source location, no module, and a target that is not a roof', () => {
    expect(run(sealed, propose(sealed, { picture: 1, box, roofModule: 'RAFTER_TILED' }, 'roof-attached-0')).records[0]).toMatchObject({ status: 'INVALID', code: 'NOT_PITCHED' })
    expect(run(sealed, propose(sealed, { roofModule: 'RAFTER_TILED' })).records[0].status).toBe('NEEDS_EVIDENCE')
    expect(run(sealed, propose(sealed, { picture: 1, box })).records[0].status).toBe('INVALID')
    expect(run(sealed, propose(sealed, { picture: 1, box, roofModule: 'RAFTER_TILED' }, 'terrace-rear-66')).records[0].status).not.toBe('COMMITTED')
  })
})
