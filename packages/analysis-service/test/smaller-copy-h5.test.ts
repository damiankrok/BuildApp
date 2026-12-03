import { describe, expect, it } from 'vitest'
import { COPY_MIN_CORRELATION, copyCorrelation, isSmallerCopy } from '../src/consult/smaller-copy.js'
import type { RgbaRaster } from '../src/consult/smaller-copy.js'

/** A drawing: light ground, a dark roof band, and dark boxes (windows) at the given shares of the width. */
function drawing(width: number, height: number, boxes: ReadonlyArray<[number, number]>, crop = { l: 0, t: 0, r: 0, b: 0 }): RgbaRaster {
  const data = new Uint8ClampedArray(width * height * 4)
  for (let y = 0; y < height; y++) {
    for (let x = 0; x < width; x++) {
      // the picture's coordinates in the uncropped drawing (shares)
      const u = crop.l + (x / width) * (1 - crop.l - crop.r)
      const v = crop.t + (y / height) * (1 - crop.t - crop.b)
      let g = 235
      if (v < 0.35 && u > 0.05 && u < 0.95) g = 70
      if (v > 0.55 && v < 0.85 && boxes.some(([a, b]) => u >= a && u <= b)) g = 40
      if (v > 0.92) g = 120
      const i = (y * width + x) * 4
      data[i] = g
      data[i + 1] = g
      data[i + 2] = g
      data[i + 3] = 255
    }
  }
  return { width, height, data }
}

describe('H5 (ADR-H5-1): a smaller copy of a picture already chosen is not sent again', () => {
  const front: Array<[number, number]> = [[0.2, 0.3], [0.36, 0.45], [0.5, 0.56], [0.62, 0.7]]
  const rear: Array<[number, number]> = [[0.1, 0.16], [0.55, 0.85]]
  const large = drawing(1280, 410, front)
  it('the page thumbnail of the same drawing, re-cropped a little, is a copy', () => {
    const thumb = drawing(550, 185, front, { l: 0.02, t: 0.01, r: 0.01, b: 0.03 })
    expect(copyCorrelation(thumb, large) ?? 0).toBeGreaterThanOrEqual(COPY_MIN_CORRELATION)
    expect(isSmallerCopy(thumb, large)).toBe(true)
  })
  it('counter-trial: a small picture of ANOTHER elevation of the same house (same roof band and ground) is not a copy', () => {
    const other = drawing(550, 180, rear)
    expect(isSmallerCopy(other, large)).toBe(false)
  })
  it('counter-trial: the larger picture is never a copy of the smaller, nor one of another proportion', () => {
    const thumb = drawing(550, 185, front)
    expect(copyCorrelation(large, thumb)).toBeUndefined()
    expect(copyCorrelation(drawing(400, 400, front), large)).toBeUndefined()
  })
})
