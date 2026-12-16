/**
 * Every expected way the structural pass can fail ends in its own code
 * (BUILDAPP-03Y2G §19), with the counts that say how far it got — never a
 * generic "could not reconstruct".
 *
 * Each case is a synthetic plan drawn to fail at exactly one link of the
 * chain the pass builds: a plan, its pixels, its scale, its walls, an
 * envelope, an enclosed cell, a walled region, a footprint that agrees with
 * the publisher's.
 */
import { describe, expect, it } from 'vitest'
import type { Raster } from '@buildapp/source-cv'
import type { SourceCoordinateFrame } from '@buildapp/source-observations'
import { ReconstructionFailure, dimensionEvidenceOf, reconstructV2 } from '../src/index.js'
import type { ReconstructionFailureCode, SolverTraceEvent } from '../src/index.js'
import { WALL, chain, graphOf, metricsOf, planFrame, registration, sheet, walls } from './plan.js'
import { BLACK, drawLine, fillRect } from '../../source-cv/test/draw.js'

const FRAME = 'frame-plan'
const frame = planFrame(FRAME, 'GROUND', { width: 460, height: 480 })
const onPlan = <T extends { frameId: string }>(x: T): T => ({ ...x, frameId: FRAME })
const chains = () => [onPlan(chain('cx', 'HORIZONTAL', [40, 360], { baselinePx: 20 })), onPlan(chain('cy', 'VERTICAL', [40, 280], { baselinePx: 20 }))]

function attempt(options: { frames?: SourceCoordinateFrame[]; raster?: Raster; registered?: boolean; withChains?: boolean; chains?: ReturnType<typeof chains>; publishedFootprintM2?: number }): { failure: ReconstructionFailure; trace: SolverTraceEvent[] } {
  const trace: SolverTraceEvent[] = []
  const frames = options.frames ?? [frame]
  const metrics = metricsOf(options.withChains === false ? [] : (options.chains ?? chains()), options.registered === false ? [] : [onPlan(registration())])
  try {
    reconstructV2({
      label: 'fixture',
      slug: 'fixture',
      sourcePackageId: 'src-test',
      sourcePackageHash: 'd'.repeat(64),
      graph: graphOf(frames),
      metrics,
      raster: () => options.raster,
      publishedAreas: options.publishedFootprintM2 === undefined ? undefined : [{ key: 'footprint_area', label: 'footprint', unit: 'm2', value: options.publishedFootprintM2 }],
      trace: (e) => trace.push(e),
      // B1: the strict reading's own stops are what this file names; the approximate plan that answers them is below
      approximatePlan: 'OFF',
    })
  } catch (error) {
    if (error instanceof ReconstructionFailure) return { failure: error, trace }
    throw error
  }
  throw new Error('the fixture was expected to fail')
}

const expectCode = (result: { failure: ReconstructionFailure; trace: SolverTraceEvent[] }, code: ReconstructionFailureCode): void => {
  expect(result.failure.code).toBe(code)
  expect(result.failure.phase).toBe('REGISTRATION')
  // the failing step is in the trace, with the same code
  expect(result.trace.at(-1)).toMatchObject({ status: 'FAILED', reasonCode: code })
  // the message is about the drawing, never about the machine
  expect(result.failure.message).not.toMatch(/\/|\\|node_modules|Error:/)
}

describe('an expected structural failure is named by its first missing link', () => {
  it('no floor plan → PLAN_NOT_FOUND', () => {
    const elevation = { ...frame, id: 'frame-elev', roles: { ...frame.roles, document: 'ELEVATION' as const, projection: 'ORTHOGRAPHIC_ELEVATION' as const } }
    const r = attempt({ frames: [elevation] })
    expectCode(r, 'PLAN_NOT_FOUND')
    expect(r.failure.diagnostics.planFrames).toBe(0)
  })

  it('a plan whose bytes cannot be decoded → PLAN_NOT_DECODABLE', () => {
    expectCode(attempt({ raster: undefined }), 'PLAN_NOT_DECODABLE')
  })

  it('a plan with nothing drawn on it → PLAN_NO_WALL_BANDS', () => {
    const r = attempt({ raster: sheet(460, 480), withChains: false })
    expectCode(r, 'PLAN_NO_WALL_BANDS')
  })

  it('walls and chains, but no scale the plan can be read at → PLAN_NO_DIMENSION_FRAME', () => {
    const r0 = sheet(460, 480)
    walls(r0, 40, 40, 359, 279, [{ side: 'S', from: 150, to: 197 }])
    const r = attempt({ raster: r0, registered: false })
    expectCode(r, 'PLAN_NO_DIMENSION_FRAME')
    expect(r.failure.diagnostics.wallBands).toBeGreaterThan(0)
  })

  it('walls along one axis only → PLAN_NO_WALLED_ENVELOPE', () => {
    const r0 = sheet(460, 480)
    fillRect(r0, 40, 40, 359, 40 + WALL - 1, BLACK)
    fillRect(r0, 40, 268, 359, 279, BLACK)
    const r = attempt({ raster: r0 })
    expectCode(r, 'PLAN_NO_WALLED_ENVELOPE')
    expect(r.failure.diagnostics.walledEnvelope).toBe(false)
  })

  it('walls on three sides and a 10 m front left open between two 3 m corner stubs → PLAN_NO_ENCLOSED_CELLS', () => {
    const r0 = sheet(460, 480)
    fillRect(r0, 40, 40, 359, 51, BLACK)
    fillRect(r0, 40, 40, 51, 279, BLACK)
    fillRect(r0, 348, 40, 359, 279, BLACK)
    fillRect(r0, 40, 268, 99, 279, BLACK)
    fillRect(r0, 300, 268, 359, 279, BLACK)
    const r = attempt({ raster: r0 })
    expectCode(r, 'PLAN_NO_ENCLOSED_CELLS')
    expect(r.failure.diagnostics.enclosedCells).toBe(0)
    expect(r.failure.diagnostics.cells).toBeGreaterThan(0)
  })

  it('a region shut by line work with wall only at its corners → PLAN_NO_BUILT_REGIONS', () => {
    const r0 = sheet(460, 480)
    // a 20 × 20 m square: four L-shaped corner pieces of wall, 3 m each way (30 % of the perimeter), thin lines between
    for (const [x, y, dx, dy] of [[20, 20, 1, 1], [419, 20, -1, 1], [20, 419, 1, -1], [419, 419, -1, -1]] as const) {
      const xs = [x, x + dx * 60].sort((a, b) => a - b)
      const ys = [y, y + dy * (WALL - 1)].sort((a, b) => a - b)
      fillRect(r0, xs[0], ys[0], xs[1], ys[1], BLACK)
      const xv = [x, x + dx * (WALL - 1)].sort((a, b) => a - b)
      const yv = [y, y + dy * 60].sort((a, b) => a - b)
      fillRect(r0, xv[0], yv[0], xv[1], yv[1], BLACK)
    }
    drawLine(r0, 80, 25, 360, 25, BLACK)
    drawLine(r0, 80, 414, 360, 414, BLACK)
    drawLine(r0, 25, 80, 25, 360, BLACK)
    drawLine(r0, 414, 80, 414, 360, BLACK)
    const square = [onPlan(chain('cx', 'HORIZONTAL', [20, 420], { baselinePx: 8 })), onPlan(chain('cy', 'VERTICAL', [20, 420], { baselinePx: 8 }))]
    const r = attempt({ raster: r0, chains: square })
    expectCode(r, 'PLAN_NO_BUILT_REGIONS')
    expect(r.failure.diagnostics.enclosedCells).toBeGreaterThan(0)
  })

  it('a body whose footprint contradicts the published one → PLAN_LAYOUT_REJECTED, the gate’s verdict enforced', () => {
    const r0 = sheet(460, 480)
    walls(r0, 40, 40, 359, 279, [{ side: 'S', from: 150, to: 197 }])
    const r = attempt({ raster: r0, publishedFootprintM2: 40 })
    expect(r.failure.code).toBe('PLAN_LAYOUT_REJECTED')
    expect(r.failure.substage).toBe('STRUCTURAL_LAYOUT')
    expect(r.failure.diagnostics.gateBlocking).toBe('FOOTPRINT_AREA_WRONG')
    expect(r.failure.message).toMatch(/192\.00 m² against the 40 m²/)
    // the digest the overlays are drawn from is carried with it
    expect(r.failure.plans?.plans[0].masses.length).toBe(1)
  })
})

describe('B1: with the approximate plan (the default), a strict stop on a readable plan is answered, named, not refused', () => {
  const deliver = (raster: Raster, extra: { registered?: boolean; publishedFootprintM2?: number }) => {
    const trace: SolverTraceEvent[] = []
    const result = reconstructV2({
      label: 'fixture', slug: 'fixture', sourcePackageId: 'src-test', sourcePackageHash: 'd'.repeat(64), graph: graphOf([frame]),
      metrics: metricsOf(chains(), extra.registered === false ? [] : [onPlan(registration())]),
      raster: () => raster,
      publishedAreas: extra.publishedFootprintM2 === undefined ? undefined : [{ key: 'footprint_area', label: 'footprint', unit: 'm2', value: extra.publishedFootprintM2 }],
      trace: (e) => trace.push(e),
    })
    return { result, trace }
  }

  it('a body whose footprint contradicts the published one: built, the strict refusal traced, the mismatch reported', () => {
    const r0 = sheet(460, 480)
    walls(r0, 40, 40, 359, 279, [{ side: 'S', from: 150, to: 197 }])
    const { result, trace } = deliver(r0, { publishedFootprintM2: 40 })
    expect(result.building.masses.length).toBeGreaterThan(0)
    expect(trace.some((e) => e.status === 'FAILED' && e.reasonCode === 'PLAN_LAYOUT_REJECTED')).toBe(true)
    expect(trace.find((e) => e.substage === 'APPROXIMATE_PLAN')).toMatchObject({ status: 'DEGRADED' })
    expect(result.planDiagnostics.approximate).toMatchObject({ strictFailure: 'PLAN_LAYOUT_REJECTED', consistencyIndependent: true })
    expect(result.layout.gate.reasons.some((g) => g.code === 'FOOTPRINT_AREA_MISMATCH' && g.severity === 'DEGRADING')).toBe(true)
    expect(result.unresolved.some((u) => u.what.includes('(approximate)'))).toBe(true)
  })

  it('opposite: a plan with nothing drawn on it has nothing to approximate, and the strict stop stays the last word', () => {
    const trace: SolverTraceEvent[] = []
    expect(() => reconstructV2({ label: 'fixture', slug: 'fixture', sourcePackageId: 'src-test', sourcePackageHash: 'd'.repeat(64), graph: graphOf([frame]), metrics: metricsOf([], [onPlan(registration())]), raster: () => sheet(460, 480), trace: (e) => trace.push(e) })).toThrow(ReconstructionFailure)
    expect(trace.at(-1)).toMatchObject({ status: 'FAILED', reasonCode: 'PLAN_NO_WALL_BANDS' })
    expect(trace.some((e) => e.substage === 'APPROXIMATE_PLAN' && e.reasonCode === 'NO_APPROXIMATE_READING')).toBe(true)
  })
})

describe('005F: a plan whose scale is not settled says whether it prints dimensions at all', () => {
  const F = 'frame-ground'
  it('no label on a dimension line and no chain: NO_DIMENSION_EVIDENCE', () => {
    expect(dimensionEvidenceOf(metricsOf([], []), F)).toEqual({ kind: 'NO_DIMENSION_EVIDENCE', labels: 0, lines: 0 })
  })
  it('dimensions found and read that settle no scale: DIMENSION_EVIDENCE_INCONCLUSIVE, with the counts', () => {
    const metrics = {
      ...metricsOf([], []),
      dimensionObservations: [
        { frameId: F, textRegionId: 't1', chainId: 'c1' },
        { frameId: F, textRegionId: 't2', chainId: 'c1' },
        { frameId: F, textRegionId: 't3', chainId: 'c2' },
        { frameId: 'frame-other', textRegionId: 't4', chainId: 'c3' },
      ],
    } as unknown as Parameters<typeof dimensionEvidenceOf>[0]
    expect(dimensionEvidenceOf(metrics, F)).toEqual({ kind: 'DIMENSION_EVIDENCE_INCONCLUSIVE', labels: 3, lines: 2 })
  })
  it('stray tokens bound to some line are no dimension the drawing prints (005F post-review D5F-1)', () => {
    const obs = (id: string, chainId: string, role: string, ocrClass?: string) => ({ frameId: F, textRegionId: id, chainId, binding: { role, offsetShare: 0, questionableEnds: 0, skipped: { tick: 0, questionable: 0, rejected: 0 } }, ...(ocrClass ? { ocr: { ocrClass } } : {}) })
    const of = (observations: unknown[]) => dimensionEvidenceOf({ ...metricsOf([], []), dimensionObservations: observations } as unknown as Parameters<typeof dimensionEvidenceOf>[0], F)
    // a token no candidate is centred on, and a LOW_QUALITY one: what a plan printing no dimension leaves bound
    expect(of([obs('a', 'c1', 'UNCENTRED'), obs('b', 'c2', 'PRIMARY', 'LOW_QUALITY')]).kind).toBe('NO_DIMENSION_EVIDENCE')
    // one reading on one line is not yet a scale's evidence
    expect(of([obs('a', 'c1', 'PRIMARY', 'SUPPORTED')]).kind).toBe('NO_DIMENSION_EVIDENCE')
    // two readings on two lines are
    expect(of([obs('a', 'c1', 'PRIMARY', 'AMBIGUOUS'), obs('b', 'c2', 'PRIMARY', 'SUPPORTED')]).kind).toBe('DIMENSION_EVIDENCE_INCONCLUSIVE')
  })
  it('a chain with no label read is still dimension evidence (the lines are there)', () => {
    const c = chain('c9', 'HORIZONTAL', [40, 280], { baselinePx: 12 })
    const r = dimensionEvidenceOf(metricsOf([{ ...c, frameId: F }], []), F)
    expect(r.kind).toBe('DIMENSION_EVIDENCE_INCONCLUSIVE')
    expect(r.lines).toBe(1)
  })
})
