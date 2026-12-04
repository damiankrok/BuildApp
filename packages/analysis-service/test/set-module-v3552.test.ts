/**
 * v3.55.2 (registry 1.7.0): SET_MODULE — the API says what a window, door or rooflight IS from the catalogue, and the
 * analyzer sets exactly that on the element, checked against its host and panes, through the same executor and
 * transaction as every other correction. Offline: no consultant is called.
 */
import { describe, expect, it } from 'vitest'
import { compileBuilding } from '@buildapp/geometry'
import { MODULE_TYPES } from '@buildapp/model'
import { sealedOwnerModel } from '../../mobile-scene/scripts/scenes.js'
import { executeCorrections, modelRevision } from '../src/consult/correct/execute.js'
import type { BindPicture, CorrectionProposal } from '../src/consult/correct/execute.js'
import { CAPABILITIES, capabilityPrompt, CORRECTION_REGISTRY_VERSION, PATCH_SCHEMA } from '../src/consult/correct/registry.js'

const m = sealedOwnerModel('marcowki-c-v35423', '2ac7ee126a342a924c7a7fe28cb106708fb19976952209e49b24aaeb1ee1386e', 'owner-v35423')
const picture = { n: 1, frameId: 'frame-rear', projection: 'ELEVATION', transform: { x0: 0, y0: 0, scale: 1 }, raster: { width: 10, height: 10, data: new Uint8Array(300), channels: 3 }, sourceByteHash: 'a'.repeat(64) } as unknown as BindPicture
const propose = (targetId: string, patch: CorrectionProposal['patch']): CorrectionProposal => ({ proposalId: `p-${targetId}`, baseRevision: modelRevision(m), operation: 'SET_MODULE', targetId, patch, origin: 'REVIEW', uncertainty: 'LOW' })
const run = (p: CorrectionProposal) => executeCorrections({ model: m, views: [], pictures: [picture], proposals: [p] })

describe('SET_MODULE: the catalogue is the contract the API is told', () => {
  it('is offered with every module the catalogue has, its fields enumerated from it', () => {
    expect(CORRECTION_REGISTRY_VERSION).toBe('1.17.0')
    for (const t of MODULE_TYPES) expect(CAPABILITIES.SET_MODULE.prompt).toContain(t)
    expect(capabilityPrompt()).toContain('SET_MODULE —')
    expect(PATCH_SCHEMA.properties.module.enum).toEqual([...MODULE_TYPES])
  })

  it('makes a fixed window a turn-tilt one when the source shows its sash, and the compiler builds its motion', () => {
    const id = 'opening-0-west-3-0-unit'
    const out = run(propose(id, { module: 'WINDOW_SASH', sashes: ['TURN_TILT'], picture: 1, box: { x0: 1, y0: 1, x1: 4, y1: 5 } }))
    expect(out.records[0].status).toBe('COMMITTED')
    const w = out.model.windows.find((x) => x.id === id)
    expect(w?.module).toEqual({ type: 'WINDOW_SASH', sashes: [{ operation: 'TURN_TILT' }] })
    const moving = compileBuilding(out.model).meshes.filter((x) => x.objectId === id && x.motion)
    // v3.58.0: the handle is its plate and, a piece of its own, the lever that turns before the sash
    expect(moving.map((x) => x.part).sort()).toEqual(['WINDOW_FRAME', 'WINDOW_GLASS', 'WINDOW_HANDLE', 'WINDOW_HANDLE'])
    expect(moving.filter((x) => x.motion?.lever)).toHaveLength(1)
    // nothing else changed
    expect(out.model.walls).toEqual(m.walls)
  })

  it('refuses a module its element cannot take, a sash count the panes do not have, and a claim with no source location', () => {
    expect(run(propose('opening-0-west-3-0-unit', { module: 'GARAGE_SECTIONAL', picture: 1, box: { x0: 1, y0: 1, x1: 4, y1: 5 } })).records[0].status).toBe('INVALID')
    expect(run(propose('opening-0-west-3-0-unit', { module: 'WINDOW_SASH', sashes: ['TURN', 'TURN'], picture: 1, box: { x0: 1, y0: 1, x1: 4, y1: 5 } })).records[0].code).toBe('MODULE_INVALID')
    expect(run(propose('opening-0-west-3-0-unit', { module: 'WINDOW_SASH', sashes: ['TURN'] })).records[0].status).toBe('NEEDS_EVIDENCE')
    expect(run(propose('no-such', { module: 'WINDOW_FIXED', picture: 1, box: { x0: 1, y0: 1, x1: 4, y1: 5 } })).records[0].status).not.toBe('COMMITTED')
  })

  it('makes a rooflight top-hung when the source shows it so', () => {
    const out = run(propose('rooflight-left-0-unit', { module: 'ROOFLIGHT', rooflight: 'TOP_HUNG', picture: 1, box: { x0: 1, y0: 1, x1: 4, y1: 5 } }))
    expect(out.records[0].status).toBe('COMMITTED')
    const ops = compileBuilding(out.model).meshes.filter((x) => x.objectId === 'rooflight-left-0-unit' && x.motion).map((x) => x.motion?.operation)
    expect(new Set(ops)).toEqual(new Set(['TOP_HUNG']))
  })
})
