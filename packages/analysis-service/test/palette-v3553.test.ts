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

  it('v3.60.0: a pixel is measured for the smallest zone it lies in — a light zone drawn round the whole facade is not measured over the zones inside it', () => {
    // a facade that is 70 % dark panel and timber, with light render only in a band on top — and a LIGHT_RENDER outline
    // drawn round all of it, as a reading of "the wall" is
    const data = new Uint8ClampedArray(W * H * 4)
    for (let y = 0; y < H; y++)
      for (let x = 0; x < W; x++) {
        const k = (y * W + x) * 4
        const [r, g, b] = y < 18 ? [0xec, 0xec, 0xea] : x < 50 ? [0xb0, 0x7a, 0x4a] : [0x3a, 0x3a, 0x3c]
        data[k] = r; data[k + 1] = g; data[k + 2] = b; data[k + 3] = 255
      }
    const facade = { width: W, height: H, data }
    const whole = {
      source: { sourceByteHash: 'b'.repeat(64) },
      toSource: [[1, 0, 0], [0, 1, 0]],
      regions: [
        { regionId: 'l', class: 'LIGHT_RENDER', outline: [[0, 0], [100, 0], [100, 60], [0, 60]], uncertaintyPx: 1 },
        { regionId: 't', class: 'TIMBER', outline: [[0, 18], [50, 18], [50, 60], [0, 60]], uncertaintyPx: 1 },
        { regionId: 'd', class: 'DARK_RENDER', outline: [[50, 18], [100, 18], [100, 60], [50, 60]], uncertaintyPx: 1 },
      ],
    } as unknown as AppearanceObservation
    const m = measureClassColours([whole], () => facade)
    // until 1.3.0 the median over the whole outline was the timber's or the dark panel's, and every bare wall took it
    expect(m.get('LIGHT_RENDER')?.hex).toBe('#ececea')
    expect(m.get('TIMBER')?.hex).toBe('#b07a4a')
    expect(m.get('DARK_RENDER')?.hex).toBe('#3a3a3c')
    // the light zone alone, with nothing drawn inside it, is measured over all of it, as before
    const alone = { ...whole, regions: [whole.regions[0]] } as unknown as AppearanceObservation
    expect(measureClassColours([alone], () => facade).get('LIGHT_RENDER')?.hex).not.toBe('#ececea')
  })

  it('measures nothing without the picture', () => {
    expect(measureClassColours([obs], () => undefined).size).toBe(0)
  })
})
