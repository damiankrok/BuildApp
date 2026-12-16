/**
 * B1 (OWNER 15.12.2026): a house with a readable plan is not refused — the approximate plan, the basement's ±0,00,
 * the footprint reported rather than refusing an approximate reading.
 */
import { describe, expect, it } from 'vitest'
import type { MetricEvidence, MetricEvidenceSet } from '@buildapp/source-metrics'
import type { Mask } from '@buildapp/source-cv'
import { levelsFrom } from '../src/index.js'
import { evaluateLayoutGate } from '../src/layout-gate.js'
import { APPROXIMATE_PLAN_ANSWERS, APPROXIMATE_PLAN_ORDER, outlineSheet } from '../src/v2/approximate-plan.js'
import { metricsOf } from './plan.js'

const datum = (value: number, i: number): MetricEvidence =>
  ({
    id: `metric-level-${i}`,
    kind: 'LEVEL_DATUM',
    frameId: 'frame-section',
    assetId: 'asset-section',
    variantByteHash: 'a'.repeat(64),
    value,
    unit: 'm',
    origin: 'READ',
    rawText: String(value),
    association: { kind: 'LEVEL_MARKER', score: 0.6, why: 'a fixture', observationIds: [] },
    ocrTokenIds: [],
    observationIds: [],
    alternatives: [],
    confidence: 0.8,
    provenance: { name: 'test', detail: 'a fixture', extractor: 'DERIVED' },
  }) as MetricEvidence
const withDatums = (values: number[]): MetricEvidenceSet => ({ ...metricsOf([], []), evidence: values.map(datum) })

describe('B1: a basement does not become the ground floor', () => {
  it('a basement floor −2,51 and a mark +3,07 with ±0,00 not read: the ground floor stands at ±0,00 between them', () => {
    const l = levelsFrom(withDatums([-2.51, 3.07]), 'frame-section')
    expect(l.floors).toContain(0)
    expect(l.floors[0]).toBe(-2.51)
    expect(l.floors.indexOf(0)).toBe(1)
    expect(l.floorBasis[l.floors.indexOf(0)]).toBe('DATUM_ZERO')
  })

  it('opposite: ±0,00 read under the basement mark changes nothing (it is not added twice)', () => {
    const l = levelsFrom(withDatums([-2.51, 0, 2.9, 3.07, 8.19]), 'frame-section')
    expect(l.floors.filter((v) => Math.abs(v) < 0.05)).toHaveLength(1)
    expect(l.floorBasis.every((b) => b === 'PRINTED')).toBe(true)
  })

  it('opposite: datums only below ±0,00 put in no zero of their own', () => {
    const l = levelsFrom(withDatums([-2.51, -0.3]), 'frame-section')
    expect(l.floors.some((v) => Math.abs(v) < 0.05 && l.floorBasis[l.floors.indexOf(v)] === 'DATUM_ZERO')).toBe(false)
  })
})

describe('B1: the approximate plan reports the published footprint, it does not refuse by it', () => {
  const masses = [{ id: 'm', ring: { points: [{ x: 0, z: 0 }, { x: 10, z: 0 }, { x: 10, z: 5 }, { x: 0, z: 5 }] }, storeySpan: { fromIndex: 0, toIndex: 0, storeyIds: ['s0'] } }]
  const storeys = [{ id: 's0', index: 0 }]
  const regions = [{ id: 'r', kind: 'BUILT', storeyId: 's0', ring: masses[0].ring }]
  const gate = (extra: Record<string, unknown>) =>
    evaluateLayoutGate({ masses, roofs: [], storeys, regions, conflicts: [], unresolved: [], metrics: metricsOf([], []), baseFrameId: 'f', publishedAreas: [{ key: 'footprint_area', label: 'x', value: 100, unit: 'm2' }], ...extra } as never)

  it('50 m² against a published 100 m²: refused by the strict gate', () => {
    const g = gate({})
    expect(g.reasons.find((r) => r.code === 'FOOTPRINT_AREA_WRONG')?.severity).toBe('BLOCKING')
  })

  it('…and reported, degrading, never blocking, when the reading is delivered as an approximation', () => {
    const g = gate({ footprintReportOnly: { why: 'a fixture' } })
    expect(g.reasons.some((r) => r.code === 'FOOTPRINT_AREA_WRONG')).toBe(false)
    const said = g.reasons.find((r) => r.code === 'FOOTPRINT_AREA_MISMATCH')
    expect(said?.severity).toBe('DEGRADING')
    expect(said?.why).toContain('50.0%')
    expect(g.status).not.toBe('STRUCTURAL_LAYOUT_REJECTED')
  })

  it('the readings are tried drawing first, page figures next, the bare outline last', () => {
    expect(APPROXIMATE_PLAN_ORDER.indexOf('DRAWING_SCALE')).toBeLessThan(APPROXIMATE_PLAN_ORDER.indexOf('PUBLISHED_EXTENT'))
    expect(APPROXIMATE_PLAN_ORDER.indexOf('PUBLISHED_FOOTPRINT')).toBeLessThan(APPROXIMATE_PLAN_ORDER.indexOf('OUTLINE_WALLS'))
    expect(APPROXIMATE_PLAN_ORDER[APPROXIMATE_PLAN_ORDER.length - 1]).toBe('OUTLINE_WALLS')
  })

  it('answers the plan-reading stops, never a package without a plan', () => {
    expect(APPROXIMATE_PLAN_ANSWERS.has('METRIC_RESOLUTION_INCONCLUSIVE')).toBe(true)
    expect(APPROXIMATE_PLAN_ANSWERS.has('PLAN_NO_BUILT_REGIONS')).toBe(true)
    expect(APPROXIMATE_PLAN_ANSWERS.has('PLAN_NOT_FOUND')).toBe(false)
    expect(APPROXIMATE_PLAN_ANSWERS.has('PLAN_NOT_DECODABLE')).toBe(false)
  })
})

describe('B1: the outline walls — the silhouette of a plan whose walls are drawn as thin outlines', () => {
  /** A 300×200 px L-shaped house drawn with 1 px outlines only, gaps for doors and glazing, and a dimension line off it. */
  const sheet = (): Mask => {
    const width = 400
    const height = 300
    const data = new Uint8Array(width * height)
    const line = (x0: number, y0: number, x1: number, y1: number): void => {
      for (let y = y0; y <= y1; y += 1) for (let x = x0; x <= x1; x += 1) data[y * width + x] = 1
    }
    // outer outline of an L: (50,50)–(350,250) less the corner (250,170)–(350,250)
    line(50, 50, 350, 50)
    line(50, 50, 50, 250)
    line(50, 250, 250, 250)
    line(250, 170, 250, 250)
    line(250, 170, 350, 170)
    line(350, 50, 350, 170)
    // the inner face of the wall, 10 px in, broken by a 30 px door and a 60 px glazing
    line(60, 60, 340, 60)
    line(60, 60, 60, 240)
    line(60, 240, 120, 240)
    line(150, 240, 240, 240)
    line(240, 160, 240, 240)
    line(240, 160, 340, 160)
    line(340, 60, 340, 100)
    line(340, 100, 340, 160)
    for (let x = 120; x < 150; x += 1) data[250 * width + x] = 0 // the door's gap through both faces
    // a dimension line well off the body
    line(50, 285, 350, 285)
    return { width, height, data }
  }

  it('lays one wall-thick ring along the L, with the dimension line left out', () => {
    const out = outlineSheet(sheet(), { x0: 50, y0: 50, x1: 351, y1: 251 }, 8, 16)
    expect(out).toBeDefined()
    const { sheet: s, areaPx } = out as NonNullable<typeof out>
    // the L's own area, 300×200 less 100×80
    expect(areaPx).toBeGreaterThan(0.85 * (300 * 200 - 100 * 80))
    expect(areaPx).toBeLessThan(1.15 * (300 * 200 - 100 * 80))
    expect(s.wallPx).toBe(8)
    expect(s.bands.length).toBeGreaterThanOrEqual(4)
    // nothing of the dimension line 35 px below the body is wall
    for (let x = 60; x < 340; x += 1) expect(s.mask.data[285 * 400 + x]).toBe(0)
    // the ring is hollow: the middle of the body is not wall
    expect(s.mask.data[120 * 400 + 150]).toBe(0)
  })

  it('opposite: an empty sheet gives no outline', () => {
    const empty: Mask = { width: 100, height: 100, data: new Uint8Array(100 * 100) }
    expect(outlineSheet(empty, { x0: 10, y0: 10, x1: 90, y1: 90 }, 4, 8)).toBeUndefined()
  })
})
