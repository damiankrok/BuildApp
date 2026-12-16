/**
 * Stage B2: a dormer read on a TILED roof (the A2 holdout roofs read as one colour on 25–54 % of the band and were
 * refused NO_ROOF_BAND), and the wing gate that keeps a wing's gable from being built as a dormer. Synthetic pictures.
 */
import { describe, expect, it } from 'vitest'
import type { CanonicalBuildingModel } from '@buildapp/model'
import type { Raster } from '@buildapp/source-cv'
import { readDormers, smoothedRaster } from '../src/describe/dormers.js'
import { wingUnder } from '../src/describe/local-describer.js'

const SKY: [number, number, number] = [150, 190, 230]
const WALL: [number, number, number] = [235, 232, 225]
const GLASS: [number, number, number] = [60, 80, 110]

function canvas(w: number, h: number, bg: [number, number, number]) {
  const data = new Uint8ClampedArray(w * h * 4)
  const set = (x: number, y: number, c: readonly number[]) => { const o = (y * w + x) * 4; data[o] = c[0]; data[o + 1] = c[1]; data[o + 2] = c[2]; data[o + 3] = 255 }
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) set(x, y, bg)
  const rect = (x0: number, y0: number, x1: number, y1: number, c: readonly number[]) => { for (let y = y0; y <= y1; y++) for (let x = x0; x <= x1; x++) set(x, y, c) }
  return { raster: { width: w, height: h, data } as Raster, rect, set }
}

/** Red tiles: each 6 px course has a dark shadow row and a lit row, the tiles' joints every 8 px darker still. */
const tile = (x: number, y: number): [number, number, number] => (y % 6 === 0 ? [95, 35, 30] : y % 6 === 1 ? [190, 95, 80] : x % 8 === 0 ? [110, 45, 38] : [150, 62, 52])

function tiledEavesSide(withDormer: boolean): Raster {
  const c = canvas(500, 300, SKY)
  c.rect(50, 200, 450, 290, WALL)
  for (let y = 100; y < 200; y++) for (let x = 50; x <= 450; x++) c.set(x, y, tile(x, y))
  if (withDormer) {
    c.rect(180, 150, 260, 199, WALL)
    for (let y = 120; y < 150; y++) { const half = Math.round(((y - 120) / 30) * 40); c.rect(220 - half, y, 220 + half, y, WALL) }
    c.rect(205, 160, 235, 190, GLASS)
  }
  return c.raster
}

describe('B2 dormers on a tiled roof', () => {
  it('averages a tile\'s light and shadow into one roof colour', () => {
    const s = smoothedRaster(tiledEavesSide(false), 3)
    const at = (x: number, y: number) => [s.data[(y * 500 + x) * 4], s.data[(y * 500 + x) * 4 + 1], s.data[(y * 500 + x) * 4 + 2]]
    const a = at(120, 130)
    const b = at(300, 171)
    expect(Math.hypot(a[0] - b[0], a[1] - b[1], a[2] - b[2])).toBeLessThan(42)
  })
  it('reads the wall dormer on the tiled slope, and none on the plain one', () => {
    const r = readDormers({ raster: tiledEavesSide(true), x0: 50, x1: 450, eavesRow: 200, ridgeRow: 100, mpp: 0.03 })
    expect(r.status).toBe('READ')
    if (r.status === 'READ') {
      expect(r.candidates.length).toBe(1)
      expect(r.candidates[0].box.x0).toBeGreaterThanOrEqual(172)
      expect(r.candidates[0].box.x1).toBeLessThanOrEqual(268)
      expect(r.candidates[0].glazed).toBe(true)
    }
    const none = readDormers({ raster: tiledEavesSide(false), x0: 50, x1: 450, eavesRow: 200, ridgeRow: 100, mpp: 0.03 })
    expect(none.status === 'READ' && none.candidates.length).toBe(0)
  })
})

describe('B2 wing gate', () => {
  const model = (roofs: unknown[], roofPlanes: unknown[]): CanonicalBuildingModel => ({ roofs, roofPlanes }) as unknown as CanonicalBuildingModel
  it('a gable facing the side over the run is a wing, not a dormer', () => {
    const m = model([{ id: 'roof-wing', kind: 'GABLE', pitchDeg: 40, ridgeAxis: 'Z', footprint: { minX: 2, maxX: 6, minZ: -4, maxZ: 0 } }], [])
    expect(wingUnder(m, 'FRONT', 3, 5)).toContain('roof-wing')
    expect(wingUnder(m, 'FRONT', 8, 9.5)).toBeUndefined()
  })
  it('the main gable seen on its eaves side and a hip\'s end planes are not wings', () => {
    const m = model(
      [{ id: 'roof-main', kind: 'GABLE', pitchDeg: 40, ridgeAxis: 'X', footprint: { minX: 0, maxX: 12, minZ: 0, maxZ: 8 } }],
      [{ id: 'roof-main-plane-end-min', pitchDeg: 40, downslope: { x: -1, z: 0 }, boundary: [{ x: 0, z: 0 }, { x: 0, z: 8 }, { x: 4, z: 4 }] }],
    )
    expect(wingUnder(m, 'FRONT', 5, 7)).toBeUndefined()
  })
  it('a plane falling along the facade over the run is a cross gable\'s slope', () => {
    const m = model([], [{ id: 'roof-wing-plane-low', pitchDeg: 35, downslope: { x: -1, z: 0 }, boundary: [{ x: 2, z: -4 }, { x: 4, z: -4 }, { x: 4, z: 2 }, { x: 2, z: 2 }] }])
    expect(wingUnder(m, 'FRONT', 2.5, 3.5)).toContain('roof-wing-plane-low')
  })
})
