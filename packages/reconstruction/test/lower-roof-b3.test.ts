import { describe, expect, it } from 'vitest'
import type { ElevationFrameV2 } from '../src/v2/frame.js'
import { pierCoverage } from '../src/v2/fragmented-walls.js'
import { fasciaSection, lowerProfile, shedLayout } from '../src/v2/lower-roof.js'

const wing = { x0: 6, x1: 10, z0: 1, z1: 7 }
const host = { x0: 0, x1: 6, z0: 0, z1: 8 }

function picture(fascia: (u: number) => number, rear = false) {
  const width = 200
  const height = 340
  const data = new Uint8ClampedArray(width * height * 4).fill(255)
  for (let x = 0; x < width; x++) {
    const y = Math.round(320 - 50 * fascia((rear ? width - 1 - x : x) / 50))
    for (let j = y - 10; j <= y; j++) {
      const o = 4 * (j * width + x)
      data[o] = 90
      data[o + 1] = 74
      data[o + 2] = 61
    }
  }
  const view = { side: rear ? 'REAR' : 'FRONT', pxOf: (a: number) => rear ? width - 1 - (a - 6) * 50 : (a - 6) * 50, pyOf: (y: number) => 320 - 50 * y } as ElevationFrameV2
  return { view, raster: { width, height, data } }
}

describe('lower roof against a taller wall', () => {
  it('finds a shed on both mirrored elevations without a stated pitch', () => {
    const line = (x: number) => 4.5 - x * 0.4
    const read = lowerProfile([picture(line), picture(line, true)], wing, host, 3)
    expect(read).toMatchObject({ kind: 'SHED', ridgeAxis: 'Z', lowAtMin: false })
    expect(read?.pitchDeg).toBeGreaterThan(17)
    const roof = shedLayout(wing, 'Z', 22, 3, false)
    expect(roof.planes).toHaveLength(1)
    expect(roof.planes[0].downslope).toEqual({ x: 1, z: 0 })
    expect(roof.ridgeAt).toBe(host.x1)
    expect(roof.ridgeY).toBeCloseTo(3 + 4 * Math.tan(22 * Math.PI / 180))
  })

  it('requires both diagonal hip seams and roofing inside the end triangle', () => {
    const { raster, view } = picture(() => 3)
    const outer = { ...view, side: 'RIGHT', pxOf: (a: number) => 50 * (a - 1) } as ElevationFrameV2
    const end = { ...wing, z1: 5 }
    for (let x = 0; x < raster.width; x++) {
      const row = 170 - 0.65 * Math.min(x, 200 - x)
      for (let y = 0; y <= 170; y++) {
        const offset = (y * raster.width + x) * 4
        raster.data.fill(Math.abs(y - row) < 3 ? 30 : 129, offset, offset + 3)
      }
    }
    expect(lowerProfile([{ view: outer, raster }], end, host, 3)?.kind).toBe('HIP')
    expect(lowerProfile([{ ...picture(() => 3), view: outer }], end, host, 3)).toBeUndefined()
  })

  it('distinguishes a peak, a level line and a slope draining into the house', () => {
    expect(fasciaSection(picture((x) => 4.5 - Math.abs(2 - x) * 0.65), 6, 10, 3)?.kind).toBe('GABLE')
    expect(fasciaSection(picture(() => 3), 6, 10, 3)?.kind).toBe('LEVEL')
    expect(lowerProfile([picture(() => 3)], wing, host, 3)).toBeUndefined()
    expect(lowerProfile([picture((x) => 3 + x * 0.46)], wing, host, 3)).toBeUndefined()
  })
})

it('counts only actual wall runs, omitting openings and overlapping votes', () => {
  const bounds = { x0: 0, x1: 100, y0: 0, y1: 10 }
  const sheet = { wallPx: 5, bands: [{ axis: 'HORIZONTAL' as const, bounds, axisPx: 5, thickness: 5, length: 100, fill: 0.8, pieces: 2,
    segments: [{ from: 0, to: 40 }, { from: 60, to: 100 }] }] }
  expect(pierCoverage(sheet, bounds, [{ ...bounds, x0: 40, x1: 60 }])).toBeCloseTo(0.125)
  expect(pierCoverage(sheet, bounds, [{ ...bounds, x1: 50 }, { ...bounds, x1: 55 }])).toBe(0.5)
  expect(pierCoverage(sheet, bounds, [bounds])).toBe(1)
})
