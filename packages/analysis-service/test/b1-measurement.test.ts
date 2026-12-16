/**
 * B1: an approximate plan is said in the measurement, and a published footprint that set the scale or chose the
 * reading is never reported as the check that confirms it (A1 #1: the figure is spent).
 */
import { describe, expect, it } from 'vitest'
import { measurementOf } from '../src/index.js'

const base = { builtM2: 100, publishedFootprintM2: 101, completeness: 'COMPLETE_WITH_OPEN_QUESTIONS', metric: { cmPerPixelX: 2, confidence: 'STRONG' }, builtMetresPerPixel: 0.02 }

describe('B1: the measurement of an approximate plan', () => {
  it('a strict reading within 6 % of the figure: MATCHES, no approximation said', () => {
    const m = measurementOf(base)
    expect(m.coverage.status).toBe('MATCHES')
    expect(m.reasons.map((r) => r.code)).not.toContain('PLAN_APPROXIMATE')
  })

  it('the figure set the scale: the area meets it by construction — not assessed, and said why', () => {
    const m = measurementOf({ ...base, approximate: { basis: 'PUBLISHED_FOOTPRINT', figureSetScale: true } })
    expect(m.coverage.status).toBe('NOT_ASSESSED')
    expect(m.coverage.share).toBeCloseTo(100 / 101, 5)
    expect(m.reasons.map((r) => r.code)).toEqual(expect.arrayContaining(['COVERAGE_IS_SCALE_SOURCE', 'PLAN_APPROXIMATE']))
    expect(m.quantities).not.toBe('USABLE_IN_SCOPE')
  })

  it('the figure chose this reading over another: not assessed either', () => {
    const m = measurementOf({ ...base, approximate: { basis: 'BEST_DRAWING_READING', figureSetScale: false, figureChoseReading: true } })
    expect(m.coverage.status).toBe('NOT_ASSESSED')
    expect(m.reasons.map((r) => r.code)).toContain('COVERAGE_CHOSE_READING')
  })

  it('opposite: an approximation the figure neither scaled nor chose is checked by it, and named approximate', () => {
    const m = measurementOf({ ...base, builtM2: 70, approximate: { basis: 'PIER_READING', figureSetScale: false } })
    expect(m.coverage.status).toBe('SHORT')
    expect(m.reasons.map((r) => r.code)).toContain('PLAN_APPROXIMATE')
    expect(m.quantities).toBe('LIMITED')
  })
})
