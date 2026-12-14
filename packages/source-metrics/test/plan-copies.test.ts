import { describe, expect, it } from 'vitest'
import { Canvas } from '@buildapp/synthetic-drawings'
import { extractMetricEvidence } from '../src/extract.js'
import { planBackups } from '../src/plan-copies.js'

const plan = (id: string, width: number, storey = 'GROUND', annotation = 'DIMENSIONED') => ({
  id, assetId: id, variantByteHash: '0'.repeat(64), size: { width, height: width },
  roles: { storey, annotation, document: 'FLOOR_PLAN', projection: 'ORTHOGRAPHIC_PLAN', view: 'NOT_APPLICABLE' },
})
const big = plan('sharp', 600), small = plan('thumb', 300)
const read = (f: typeof big) => {
  const n = f.size.width
  const c = new Canvas(n, n)
  c.rect(n * 0.2, n * 0.18, n * 0.8, n * 0.82, n / 30)
  c.line(n / 2, n * 0.18, n / 2, n * 0.82, n / 30)
  return c.toRaster()
}
describe('lower resolution drawing backups', () => {
  it('defers an equivalent dimensioned sheet in either input order', () => {
    for (const pair of [[small, big], [big, small]]) expect([...planBackups(pair, read)]).toEqual([['thumb', 'sharp']])
  })
  it('never folds different storeys, area tables, unknown storeys or same-size sheets together', () => {
    for (const other of [plan('other', 300, 'ATTIC'), plan('other', 300, 'GROUND', 'AREA_TABLE'), plan('other', 300, 'UNKNOWN'), plan('other', 600)]) {
      expect(planBackups([big, other], read).size).toBe(0)
    }
  })
  it('reads the backup too when the larger print has no dimensions that confirm scale', () => {
    const events: string[] = []
    const copies: string[] = []
    const source = { sourcePackageId: 'pkg-synthetic', sourcePackageHash: 'b'.repeat(64) }
    extractMetricEvidence({
      ...source, slug: 'synthetic', deferPlanCopies: true,
      graph: {
        ...source, schema: 'buildapp.source-observation-graph', schemaVersion: '1.0.0', id: 'obsgraph-synthetic',
        coordinateFrames: [small, big], extractors: [], observations: [], relations: [], conflicts: [],
        unresolved: [], contentHash: 'c'.repeat(64),
      },
      raster: read, onFrame: e => events.push(e.phase + ' ' + e.frame.id),
      onPlanCopy: id => copies.push(id),
    })
    expect(copies).toEqual([])
    expect(events).toEqual(['START sharp', 'END sharp', 'START thumb', 'END thumb'])
  })
  it('keeps distinct plans, blank sheets, and unreadable variants', () => {
    const c = new Canvas(300, 300)
    const blank = c.toRaster()
    c.rect(30, 45, 80, 260, 12)
    for (const other of [c.toRaster(), blank, undefined]) expect(planBackups([big, small], f => f === small ? other : read(f)).size).toBe(0)
  })
})
