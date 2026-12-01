/**
 * v3.55.4 (registry 1.9.0): SET_TERRACE — the API states a terrace's surface, its covering's piece size and its depth
 * from the wall it lies against; the analyzer sets exactly that through the executor, and the compiler lays the
 * covering piece by piece. Offline: no consultant is called.
 */
import { describe, expect, it } from 'vitest'
import { applyDeliveryRules, compileBuilding } from '@buildapp/geometry'
import { sealedOwnerModel } from '../../mobile-scene/scripts/scenes.js'
import { executeCorrections, modelRevision } from '../src/consult/correct/execute.js'
import type { BindPicture, CorrectionProposal } from '../src/consult/correct/execute.js'
import { CAPABILITIES, capabilityPrompt, PATCH_SCHEMA } from '../src/consult/correct/registry.js'
import { elementIndexOf } from '../src/consult/element-index.js'

const m = applyDeliveryRules(sealedOwnerModel('marcowki-c-v35423', '2ac7ee126a342a924c7a7fe28cb106708fb19976952209e49b24aaeb1ee1386e', 'owner-v35423')).model
const picture = { n: 1, frameId: 'frame-garden', projection: 'PERSPECTIVE', transform: { x0: 0, y0: 0, scale: 1 }, raster: { width: 10, height: 10, data: new Uint8Array(300), channels: 3 }, sourceByteHash: 'b'.repeat(64) } as unknown as BindPicture
const box = { x0: 1, y0: 1, x1: 4, y1: 5 }
const propose = (patch: CorrectionProposal['patch'], targetId = 'terrace-rear-66'): CorrectionProposal => ({ proposalId: `t-${targetId}`, baseRevision: modelRevision(m), operation: 'SET_TERRACE', targetId, patch, origin: 'REVIEW', uncertainty: 'LOW' })
const run = (p: CorrectionProposal) => executeCorrections({ model: m, views: [], pictures: [picture], proposals: [p] })

describe('SET_TERRACE: the terrace as the source states it, laid as pieces', () => {
  it('is offered to the consultant with its fields, and the terraces are in the element index', () => {
    expect(capabilityPrompt()).toContain('SET_TERRACE —')
    expect(CAPABILITIES.SET_TERRACE.params).toContain('depth')
    expect(PATCH_SCHEMA.properties.surface.enum).toEqual(['DECK', 'PAVED'])
    const types = new Set(elementIndexOf(m).elements.map((e) => e.type))
    for (const t of ['TERRACE', 'BALCONY', 'GABLE_FRAME']) expect(types.has(t as never)).toBe(true)
  })

  it('sets the board size and the depth; the compiler lays more boards on the deeper deck, each a closed piece', () => {
    const before = compileBuilding(m).meshes.find((x) => x.objectId === 'terrace-rear-66' && x.part === 'TERRACE_COVER')
    expect(before && before.triangles.length > 0).toBe(true)
    const out = run(propose({ picture: 1, box, surface: 'DECK', pieceWidth: 0.12, depth: 4 }))
    expect(out.records[0].status).toBe('COMMITTED')
    const t = out.model.terraces.find((x) => x.id === 'terrace-rear-66')
    expect(t?.cover?.width).toBe(0.12)
    const zs = t?.polygon.map((q) => q.z) ?? []
    expect(Math.max(...zs) - Math.min(...zs)).toBeCloseTo(4, 6)
    const after = compileBuilding(out.model).meshes.find((x) => x.objectId === 'terrace-rear-66' && x.part === 'TERRACE_COVER')
    expect((after?.triangles.length ?? 0) > (before?.triangles.length ?? 0)).toBe(true)
    // nothing else changed
    expect(out.model.walls).toEqual(m.walls)
  })

  it('turns a deck to paving: slabs, not boards', () => {
    const out = run(propose({ picture: 1, box, surface: 'PAVED' }))
    expect(out.records[0].status).toBe('COMMITTED')
    expect(out.model.terraces.find((x) => x.id === 'terrace-rear-66')?.cover?.kind).toBe('SLABS')
  })

  it('refuses a claim with no source location, a size out of range and a target that is not a terrace', () => {
    expect(run(propose({ surface: 'DECK' })).records[0].status).toBe('NEEDS_EVIDENCE')
    expect(run(propose({ picture: 1, box, pieceWidth: 3 })).records[0].status).toBe('INVALID')
    expect(run(propose({ picture: 1, box, surface: 'DECK' }, 'balcony-rear-1')).records[0].status).not.toBe('COMMITTED')
  })
})
