/** v3.55.3 stage F: a class's colour is measured on the source picture inside its outlines — the median, robust. */
import { describe, expect, it } from 'vitest'
import { measureClassColours } from '../src/appearance/consumer.js'
import type { AppearanceObservation } from '../src/appearance/index.js'

const W = 100
const H = 60
const raster = (() => {
  const data = new Uint8ClampedArray(W * H * 4)
  for (let y = 0; y < H; y++)
    for (let x = 0; x < W; x++) {
      const k = (y * W + x) * 4
      // left half timber #b07a4a, right half dark render #3a3a3c, a black "window" in the timber
      const window = x >= 10 && x < 18 && y >= 10 && y < 20
      const [r, g, b] = window ? [0, 0, 0] : x < 50 ? [0xb0, 0x7a, 0x4a] : [0x3a, 0x3a, 0x3c]
      data[k] = r; data[k + 1] = g; data[k + 2] = b; data[k + 3] = 255
    }
  return { width: W, height: H, data }
})()

const obs = {
  source: { sourceByteHash: 'a'.repeat(64) },
  toSource: [[1, 0, 0], [0, 1, 0]],
  regions: [
    { regionId: 't', class: 'TIMBER', outline: [[0, 0], [50, 0], [50, 60], [0, 60]], uncertaintyPx: 1 },
    { regionId: 'd', class: 'DARK_RENDER', outline: [[50, 0], [100, 0], [100, 60], [50, 60]], uncertaintyPx: 1 },
  ],
} as unknown as AppearanceObservation

describe('stage F: colours measured on the source', () => {
  it('reads each class\'s median colour, a window inside the outline notwithstanding', () => {
    const m = measureClassColours([obs], () => raster)
    expect(m.get('TIMBER')?.hex).toBe('#b07a4a')
    expect(m.get('DARK_RENDER')?.hex).toBe('#3a3a3c')
    expect(m.get('TIMBER')?.samples).toBeGreaterThan(1000)
  })

  it('measures nothing without the picture', () => {
    expect(measureClassColours([obs], () => undefined).size).toBe(0)
  })
})
