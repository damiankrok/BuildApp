/**
 * v3.59.0 (arbitration 1.6.0): a replacement is charged for what it cannot lay again.
 *
 * The evidence below is the two live runs of stage H on one page (the same twenty drawings, read twice by the remote
 * reader): the counts and codes as recorded, the frame ids shortened. Run A: the left elevation registered on neither
 * body. Run B: it registered on the source body only — and the body with two storeys, thirteen rooms, a stair and two
 * balconies was replaced by a one-storey shell on that one row.
 */
import { describe, expect, it } from 'vitest'
import { CORROBORATION, RELAYING_OPERATION, bodiesExtent, contradictionsOf, decideBodyArbitration, holdingsOf, lossInWords, replacementLoss } from '../src/consult/body-arbitration.js'
import type { ArbitrationEvidence, BodyHoldings } from '../src/consult/body-arbitration.js'
import type { CanonicalBuildingModel } from '@buildapp/model'
import { PATCH_OPERATIONS, UNSUPPORTED_FAMILIES } from '../src/consult/correct/registry.js'
import { BODY_ARBITRATION } from '../src/consult/consult-analysis.js'
import { createEmptyModel } from '@buildapp/model'

const reg = (side: string, ok: boolean, code = ok ? 'REGISTERED' : 'AXIS_MISMATCH') => ({ frameId: `frame-${side.toLowerCase()}`, side, ok, code, ...(ok ? {} : { why: `the model's eaves land 38 px off the drawing's on the ${side.toLowerCase()} side` }) })
const form = { verdict: 'AGREES' as const, flatVolumes: 1, reportedFlatVolumes: 1, reportedMainRoof: 'GABLE' }
const printedOk = [{ literal: '1205', valueM: 12.05, modelM: 12.05, agrees: true }]
const ev = (regs: ReturnType<typeof reg>[], over: Partial<ArbitrationEvidence> = {}): ArbitrationEvidence => {
  const base: ArbitrationEvidence = { registrations: regs, printed: printedOk, height: { publishedM: 8.27, modelRidgeM: 7.95, agrees: true }, form, contradictions: 0, supports: 0, ...over }
  const contradictions = base.registrations.filter((q) => !q.ok).length + base.printed.filter((d) => !d.agrees).length + (base.height && !base.height.agrees ? 1 : 0) + (base.form?.verdict === 'CONTRADICTS' ? 1 : 0)
  const supports = base.registrations.filter((q) => q.ok).length + base.printed.filter((d) => d.agrees).length + (base.height?.agrees ? 1 : 0) + (base.form?.verdict === 'AGREES' ? 1 : 0)
  return { ...base, contradictions, supports }
}
const LOCAL: BodyHoldings = { storeys: 2, rooms: 13, stairs: 1, balconies: 2, openings: 22, rooflights: 3, chimneys: 2, terraces: 2 }
const SHELL: BodyHoldings = { storeys: 1, rooms: 0, stairs: 0, balconies: 0, openings: 0, rooflights: 0, chimneys: 0, terraces: 0 }

describe('arbitration 1.6.0: what a replacement costs', () => {
  it('counts what a model holds, and splits a loss into what an operation lays again and what none does', () => {
    expect(holdingsOf(createEmptyModel('m', 'm'))).toEqual({ storeys: 0, rooms: 0, stairs: 0, balconies: 0, openings: 0, rooflights: 0, chimneys: 0, terraces: 0 })
    const loss = replacementLoss(LOCAL, SHELL)
    expect(loss.notRelayable).toEqual({ storeys: 1, rooms: 13, stairs: 1, balconies: 2 })
    expect(loss.relayable).toEqual({ openings: 22, rooflights: 3, chimneys: 2, terraces: 2 })
    expect(lossInWords(loss.notRelayable)).toBe('1 storey, 13 rooms, 1 stair, 2 balconies')
    // a body that holds as much loses nothing; one that holds more is not charged for it
    expect(replacementLoss(SHELL, SHELL).notRelayable).toEqual({})
    expect(replacementLoss(SHELL, LOCAL)).toMatchObject({ notRelayable: {}, relayable: {} })
  })

  it('what is "relayable" is what the registry really offers: each named operation exists, and the rest are its unsupported families', () => {
    for (const op of Object.values(RELAYING_OPERATION)) if (op !== null) expect(PATCH_OPERATIONS).toContain(op)
    expect(RELAYING_OPERATION.rooms).toBeNull()
    expect(RELAYING_OPERATION.stairs).toBeNull()
    expect(RELAYING_OPERATION.balconies).toBeNull()
    expect(RELAYING_OPERATION.storeys).toBeNull()
    expect(UNSUPPORTED_FAMILIES).toContain('INTERIOR')
    expect(UNSUPPORTED_FAMILIES).toContain('BALCONY')
    // an operation that lays a balcony or the interior would make these two lines fail: the table above is then wrong
    expect(PATCH_OPERATIONS.some((op) => /BALCONY|ROOM|STAIR|INTERIOR|STOREY|LEVEL/.test(op))).toBe(false)
  })

  it('the version is 1.6.0 and corroboration means a second witness', () => {
    expect(BODY_ARBITRATION.version).toBe('1.7.0')
    expect(CORROBORATION).toBe(2)
  })
})

describe('arbitration 1.6.0: the decision', () => {
  const loss = replacementLoss(LOCAL, SHELL)

  it('run B: ONE elevation that does not register does not cost a house its storeys, rooms, stair and balconies', () => {
    const local = ev([reg('RIGHT', true), reg('LEFT', false), reg('FRONT', true)])
    const alt = ev([reg('RIGHT', true), reg('LEFT', true), reg('FRONT', true)])
    // as decided until 1.5.0 (no loss given): replaced, on one contradiction against none
    expect(decideBodyArbitration(local, alt)).toMatchObject({ decision: 'REPLACED_BY_SOURCE_BODY', route: 'UNCONTRADICTED', localC: 1, altC: 0 })
    const d = decideBodyArbitration(local, alt, loss)
    expect(d).toMatchObject({ decision: 'LOCAL_STANDS', refusedForLoss: true, against: { plan: 0, sideOrHeight: 1 } })
    // the statement is not dropped: it stays open, named, with what would settle it
    expect(d.open).toHaveLength(1)
    expect(d.open[0]).toMatchObject({ kind: 'ELEVATION_NOT_REGISTERED', about: 'SIDE_OR_HEIGHT', frameId: 'frame-left', side: 'LEFT', code: 'AXIS_MISMATCH' })
    expect(d.open[0]?.statement).toContain('38 px')
    expect(d.open[0]?.settledBy).toMatch(/SET_ROOF/)
  })

  it('run A: an elevation that registers on neither body is set aside; a contradicted body replaces nothing (as before)', () => {
    const local = ev([reg('RIGHT', true), reg('LEFT', false), reg('REAR', false, 'MIRROR_CONTRADICTED'), reg('FRONT', true)])
    const alt = ev([reg('RIGHT', false), reg('LEFT', false), reg('REAR', true), reg('FRONT', true)])
    for (const d of [decideBodyArbitration(local, alt), decideBodyArbitration(local, alt, loss)]) {
      expect(d).toMatchObject({ decision: 'LOCAL_STANDS', failsBoth: ['frame-left'], localC: 1, altC: 1, refusedForLoss: false })
      expect(d.open.map((o) => o.frameId)).toEqual(['frame-rear'])
    }
  })

  // 1.7.0: these two cases hold where no printed dimension confirms LOCAL's outline (printed: []); with one, see the 1.7.0 block
  it('two independent statements against LOCAL corroborate each other: the body is replaced, loss or not (no printed dimension confirms LOCAL)', () => {
    const alt = ev([reg('RIGHT', true), reg('LEFT', true), reg('FRONT', true)])
    // two elevations
    expect(decideBodyArbitration(ev([reg('RIGHT', false), reg('LEFT', false), reg('FRONT', true)], { printed: [] }), alt, loss)).toMatchObject({ decision: 'REPLACED_BY_SOURCE_BODY', route: 'UNCONTRADICTED', against: { plan: 0, sideOrHeight: 2 } })
    // an elevation and the page's height
    expect(decideBodyArbitration(ev([reg('RIGHT', true), reg('LEFT', false), reg('FRONT', true)], { printed: [], height: { publishedM: 8.27, modelRidgeM: 5.5, agrees: false } }), alt, loss)).toMatchObject({ decision: 'REPLACED_BY_SOURCE_BODY', against: { plan: 0, sideOrHeight: 2 } })
  })

  it('ONE statement about the plan the interior stands on is enough: a printed dimension the outline contradicts', () => {
    const local = ev([reg('RIGHT', true), reg('LEFT', true), reg('FRONT', true)], { printed: [{ literal: '925', valueM: 9.25, modelM: 7.83, agrees: false }] })
    const alt = ev([reg('RIGHT', true), reg('LEFT', true), reg('FRONT', true)], { printed: [{ literal: '925', valueM: 9.25, modelM: 9.25, agrees: true }] })
    expect(decideBodyArbitration(local, alt, loss)).toMatchObject({ decision: 'REPLACED_BY_SOURCE_BODY', route: 'UNCONTRADICTED', against: { plan: 1, sideOrHeight: 0 } })
  })

  it('the form route (1.4.0) is a statement about the plan: it still replaces a body that holds an interior', () => {
    const local = ev([reg('RIGHT', true), reg('LEFT', false), reg('FRONT', true)], { form: { verdict: 'CONTRADICTS', flatVolumes: 3, reportedFlatVolumes: 0, reportedMainRoof: 'GABLE' } })
    // the other body is contradicted too (its right side), so only the form can decide
    const alt = ev([reg('RIGHT', false), reg('LEFT', false), reg('FRONT', true)])
    const d = decideBodyArbitration(local, alt, loss)
    expect(d).toMatchObject({ decision: 'REPLACED_BY_SOURCE_BODY', route: 'FORM', failsBoth: ['frame-left'], localC: 1, altC: 1, against: { plan: 1, sideOrHeight: 0 } })
  })

  it('a replacement that loses nothing for good is decided exactly as before, on one contradiction', () => {
    const local = ev([reg('RIGHT', true), reg('LEFT', false), reg('FRONT', true)], { printed: [] })
    const alt = ev([reg('RIGHT', true), reg('LEFT', true), reg('FRONT', true)])
    // LOCAL is a shell too (no room, one storey): only relayable things differ
    const shellLoss = replacementLoss({ ...SHELL, openings: 6, chimneys: 1 }, SHELL)
    expect(shellLoss.notRelayable).toEqual({})
    expect(decideBodyArbitration(local, alt, shellLoss)).toMatchObject({ decision: 'REPLACED_BY_SOURCE_BODY', refusedForLoss: false })
  })

  it('a body the other does not beat stands whatever the loss; its contradictions are still named', () => {
    const local = ev([reg('RIGHT', true), reg('LEFT', false), reg('FRONT', true)])
    const alt = ev([reg('RIGHT', false), reg('LEFT', true), reg('FRONT', true)])
    const d = decideBodyArbitration(local, alt, loss)
    expect(d).toMatchObject({ decision: 'LOCAL_STANDS', refusedForLoss: false, localC: 1, altC: 1 })
    expect(contradictionsOf(local).map((o) => o.kind)).toEqual(['ELEVATION_NOT_REGISTERED'])
  })
})

describe('arbitration 1.6.0: a printed dimension is held against the bodies too', () => {
  it('the extent of the wall rings leaves out a wall that stands outside every ring', () => {
    const wall = (id: string, x0: number, z0: number, x1: number, z1: number) => ({ id, kind: 'EXTERIOR', levelId: 'lvl-0', start: { x: x0, z: z0 }, end: { x: x1, z: z1 } })
    // a 7.9 × 12.6 m ring and a wing beside it (to x = 12.05), and one return wall 0.99 m in front of both
    const walls = [wall('a0', 0, 0.99, 7.9, 0.99), wall('a1', 7.9, 0.99, 7.9, 13.59), wall('a2', 7.9, 13.59, 0, 13.59), wall('a3', 0, 13.59, 0, 0.99), wall('b0', 7.9, 0.99, 12.05, 0.99), wall('b1', 12.05, 0.99, 12.05, 8.5), wall('b2', 12.05, 8.5, 7.9, 8.5), wall('return', 12.05, 0, 12.05, 0.99)]
    const model = { ...createEmptyModel('m', 'm'), walls, wallRings: [{ id: 'ring-a', levelId: 'lvl-0', wallIds: ['a0', 'a1', 'a2', 'a3'] }, { id: 'ring-b', levelId: 'lvl-0', wallIds: ['b0', 'b1', 'b2'] }] } as unknown as CanonicalBuildingModel
    const e = bodiesExtent(model)
    expect(e?.x).toBeCloseTo(12.05, 6)
    // 12.6 m, not the 13.59 m of the box that takes the return wall in
    expect(e?.z).toBeCloseTo(12.6, 6)
    expect(bodiesExtent(createEmptyModel('m', 'm'))).toBeUndefined()
  })
})

describe('arbitration 1.7.0 (stage H7): a body the printed plan confirms is not replaced for one side or one height', () => {
  const alt = ev([reg('RIGHT', true), reg('LEFT', true), reg('FRONT', true)])
  it('every printed dimension agrees, nothing about the plan against it: LOCAL stands when the other body would lose any detail', () => {
    const detail = replacementLoss({ ...SHELL, openings: 28, terraces: 1 }, { ...SHELL, openings: 25 })
    expect(detail.notRelayable).toEqual({})
    const one = decideBodyArbitration(ev([reg('RIGHT', true), reg('LEFT', false), reg('FRONT', true)]), alt, detail)
    expect(one).toMatchObject({ decision: 'LOCAL_STANDS', keptForPlan: true, against: { plan: 0, sideOrHeight: 1 } })
    // the statements against it stay open, named
    expect(one.open.map((o) => o.kind)).toEqual(['ELEVATION_NOT_REGISTERED'])
    const two = decideBodyArbitration(ev([reg('RIGHT', false), reg('LEFT', false), reg('FRONT', true)]), alt, detail)
    expect(two).toMatchObject({ decision: 'LOCAL_STANDS', keptForPlan: true })
  })
  it('a printed dimension against LOCAL, the agreed form against it, or nothing to lose: decided as before', () => {
    const detail = replacementLoss({ ...SHELL, openings: 28 }, { ...SHELL, openings: 25 })
    expect(decideBodyArbitration(ev([reg('RIGHT', true), reg('LEFT', true), reg('FRONT', true)], { printed: [{ literal: '925', valueM: 9.25, modelM: 7.83, agrees: false }] }), alt, detail)).toMatchObject({ decision: 'REPLACED_BY_SOURCE_BODY' })
    expect(decideBodyArbitration(ev([reg('RIGHT', true), reg('LEFT', false), reg('FRONT', true)]), alt, replacementLoss(SHELL, SHELL))).toMatchObject({ decision: 'REPLACED_BY_SOURCE_BODY' })
    expect(decideBodyArbitration(ev([reg('RIGHT', true), reg('LEFT', false), reg('FRONT', true)], { printed: [] }), alt, detail)).toMatchObject({ decision: 'REPLACED_BY_SOURCE_BODY' })
  })
})
