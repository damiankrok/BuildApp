/**
 * v3.60.0 (executor 1.13.0): the module decides the unit's family. The catalogue makes a lift-and-slide door a WINDOW
 * unit; the analyzer fills a floor-height glazed opening with a DOOR. A reader that states the catalogue's module on
 * such an opening was refused ("cannot fill a door"); the opening is now cut again where it stands and filled with a
 * window unit that carries the module. Offline: no consultant is called.
 */
import { describe, expect, it } from 'vitest'
import { compileBuilding } from '@buildapp/geometry'
import { MODULE_CATALOG } from '@buildapp/model'
import { sealedOwnerModel } from '../../mobile-scene/scripts/scenes.js'
import { executeCorrections, modelRevision } from '../src/consult/correct/execute.js'
import type { BindPicture, CorrectionProposal } from '../src/consult/correct/execute.js'

const m = sealedOwnerModel('marcowki-c-v35423', '2ac7ee126a342a924c7a7fe28cb106708fb19976952209e49b24aaeb1ee1386e', 'owner-v35423')
const picture = { n: 1, frameId: 'frame-rear', projection: 'ELEVATION', transform: { x0: 0, y0: 0, scale: 1 }, raster: { width: 10, height: 10, data: new Uint8Array(300), channels: 3 }, sourceByteHash: 'a'.repeat(64) } as unknown as BindPicture
const propose = (targetId: string, patch: CorrectionProposal['patch']): CorrectionProposal => ({ proposalId: `p-${targetId}-${JSON.stringify(patch).length}`, baseRevision: modelRevision(m), operation: 'SET_MODULE', targetId, patch, origin: 'REVIEW', uncertainty: 'LOW' })
const run = (p: CorrectionProposal) => executeCorrections({ model: m, views: [], pictures: [picture], proposals: [p] })
const box = { x0: 1, y0: 1, x1: 4, y1: 5 }
const exterior = new Set(m.walls.filter((w) => w.kind === 'EXTERIOR').map((w) => w.id))
const doorOf = (garage: boolean) => m.doors.find((d) => ((d as { usage?: string }).usage === 'GARAGE') === garage && exterior.has(m.openings.find((o) => o.id === d.openingId)?.wallId ?? ''))

describe('v3.60.0 SET_MODULE: a window\'s module stated on a door-filled opening replaces the fill', () => {
  it('the catalogue makes the lift-and-slide unit a window\'s, which is what the rule rests on', () => {
    expect(MODULE_CATALOG.SLIDING_HS.hosts).toEqual(['WINDOW'])
  })

  it('a two-pane sliding unit on an exterior door: the opening stands where it stood, a window unit carries the module, the door is gone', () => {
    const door = doorOf(false)
    expect(door, 'the fixture has an exterior door that is not a garage door').toBeTruthy()
    if (!door) return
    const op = m.openings.find((o) => o.id === door.openingId)
    expect(op).toBeTruthy()
    if (!op) return
    const out = run(propose(op.id, { module: 'SLIDING_HS', sashes: ['SLIDING', 'FIXED'], picture: 1, box }))
    expect(out.records[0].status, out.records[0].why).toBe('COMMITTED')
    const again = out.model.openings.find((o) => o.id === op.id)
    expect(again).toMatchObject({ wallId: op.wallId, offset: op.offset, width: op.width, height: op.height, sill: op.sill })
    expect(out.model.doors.some((d) => d.openingId === op.id)).toBe(false)
    const unit = out.model.windows.find((w) => w.openingId === op.id)
    expect(unit?.id).toBe(`${op.id}-unit`)
    expect(unit?.module).toEqual({ type: 'SLIDING_HS', sashes: [{ operation: 'SLIDING' }, { operation: 'FIXED' }] })
    // the bar's place was not stated: two equal panes, and the record says it is assumed
    expect(unit?.mullions).toEqual([0.5])
    expect(out.records[0].measure?.why).toMatch(/in place of the door .*the panes are equal \(assumed\)/)
    // nothing else moved, and the compiler builds the unit with its sliding pane
    expect(out.model.walls).toEqual(m.walls)
    expect(out.model.openings.filter((o) => o.id !== op.id)).toEqual(m.openings.filter((o) => o.id !== op.id))
    const moving = compileBuilding(out.model).meshes.filter((x) => x.objectId === unit?.id && x.motion)
    expect(moving.length).toBeGreaterThan(0)
  })

  it('stated bars are kept as stated', () => {
    const door = doorOf(false)
    if (!door) return
    const out = run(propose(door.openingId, { module: 'SLIDING_HS', sashes: ['FIXED', 'SLIDING'], mullions: [0.4], picture: 1, box }))
    expect(out.records[0].status, out.records[0].why).toBe('COMMITTED')
    expect(out.model.windows.find((w) => w.openingId === door.openingId)?.mullions).toEqual([0.4])
    expect(out.records[0].measure?.why).not.toMatch(/assumed/)
  })

  it('counter-trials: a garage door is never made a window; a sliding unit that names no fixed pane is refused; a door\'s own module still goes on the door', () => {
    const garage = doorOf(true)
    if (garage) expect(run(propose(garage.openingId, { module: 'SLIDING_HS', sashes: ['SLIDING', 'FIXED'], picture: 1, box })).records[0]).toMatchObject({ status: 'INVALID', code: 'MODULE_INVALID' })
    const door = doorOf(false)
    if (!door) return
    expect(run(propose(door.openingId, { module: 'SLIDING_HS', sashes: ['SLIDING', 'SLIDING'], picture: 1, box })).records[0]).toMatchObject({ status: 'INVALID', code: 'MODULE_INVALID' })
    const kept = run(propose(door.openingId, { module: 'ENTRANCE_DOOR', picture: 1, box }))
    expect(kept.records[0].status, kept.records[0].why).toBe('COMMITTED')
    expect(kept.model.doors.find((d) => d.id === door.id)?.module).toEqual({ type: 'ENTRANCE_DOOR' })
    expect(kept.model.windows.some((w) => w.openingId === door.openingId)).toBe(false)
  })
})
