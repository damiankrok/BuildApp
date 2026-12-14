import { describe, expect, it } from 'vitest'
import { Canvas } from '@buildapp/synthetic-drawings'
import { adaptiveInkMask, inkChannel } from '@buildapp/source-cv'
import { pairedScale, pierSheet, sameWallPrint } from '../src/v2/fragmented-walls.js'

describe('a disputed printed overall dimension', () => {
  const overall = { axis: 'Y', from: 30, to: 430, cm: 800, chain: 'outer', id: 'one', agreed: false }
  const inside = { ...overall, to: 385, cm: 710, chain: 'inner', id: 'two', agreed: true }
  it('uses the second printed span to check a different digit at the same end', () => {
    expect(pairedScale([inside, overall])?.cmPerPx).toBe(2)
    expect(pairedScale([{ ...overall, cm: 300 }, inside])).toBeUndefined()
  })
  it('does not count the same label, chain, span, or a second disputed value as corroboration', () => {
    for (const change of [{ id: overall.id }, { chain: overall.chain }, { to: overall.to, cm: overall.cm }, { agreed: false }, { axis: 'X' }]) {
      expect(pairedScale([overall, { ...inside, ...change }])).toBeUndefined()
    }
    expect(pairedScale([overall])).toBeUndefined()
  })
  it('abstains when independent pairs contradict one another', () => {
    expect(pairedScale([overall, inside, { ...overall, id: 'three', cm: 400 }, { ...inside, id: 'four', cm: 355 }])).toBeUndefined()
  })
})

describe('aligned piers across wide glazing', () => {
  it('keeps the original opening pixels and excludes the pale footer', () => {
    const c = new Canvas(390, 350)
    c.rect(65, 50, 325, 280, 15)
    c.fill(140, 40, 240, 60, 255)
    c.line(138, 50, 242, 50, 1, 150)
    c.fill(120, 310, 340, 335, 170)
    const image = c.toRaster()
    const mask = adaptiveInkMask(inkChannel(image))
    const read = pierSheet(image, mask)
    expect(read?.sheet.mask).toBe(mask)
    expect(read?.sheet.bands.some(b => b.pieces > 1 && b.segments[0].to < 150 && b.segments[1].from > 230)).toBe(true)
    expect(read?.cluster.y1).toBeLessThan(300)
  })
  it('does not infer a body from pale decoration', () => {
    const c = new Canvas(280, 320)
    c.rect(55, 60, 210, 240, 18, 165)
    const image = c.toRaster()
    expect(pierSheet(image, adaptiveInkMask(inkChannel(image)))).toBeUndefined()
  })
})

describe('matching a storey whose scale was not read', () => {
  const base = { wallPx: 15, cluster: { x0: 60, x1: 490, y0: 120, y1: 410 } }
  it('accepts different margins but requires both spans and the wall thickness', () => {
    const moved = { wallPx: 16, cluster: { x0: 72, x1: 501, y0: 90, y1: 378 } }
    expect(sameWallPrint(base, moved)).toBe(true)
    expect(sameWallPrint(base, { ...moved, wallPx: 8 })).toBe(false)
    expect(sameWallPrint(base, { ...moved, cluster: { ...moved.cluster, x1: 430 } })).toBe(false)
    expect(sameWallPrint(base, { ...moved, cluster: { ...moved.cluster, y0: 70 } })).toBe(false)
  })
})
