import { describe, expect, it } from 'vitest'
import type { CanonicalBuildingModel } from '@buildapp/model'
import { performEdit } from '../src/index.js'
import { covers, rectCentre, topOver } from '../src/roof-carry.js'
import { HOUSES } from './support/houses.js'

/** How far each chimney stands over the highest roof within three metres of it. */
function over(m: CanonicalBuildingModel): number[] {
  const roofs = covers(m)
  return m.chimneys.map((c) => {
    const at = rectCentre(c.footprint)
    let high = topOver(roofs, at) ?? 0
    for (let r = 0.25; r <= 3; r += 0.25) for (let k = 0; k < 16; k++) {
      high = Math.max(high, topOver(roofs, { x: at.x + r * Math.cos((k * Math.PI) / 8), z: at.z + r * Math.sin((k * Math.PI) / 8) }) ?? high)
    }
    return m.levels.find((l) => l.id === c.levelId)!.elevation + c.baseOffset + c.height - high
  })
}

describe('1440: a chimney belongs to its roof', () => {
  const house = HOUSES.find((h) => h.model.chimneys.length > 0 && h.model.roofs.some((r) => r.id === 'roof-main'))!.model
  const as = over(house)

  for (const values of <Array<Record<string, number>>>[{ pitch: 52 }, { pitch: 30 }, { ridgeOffset: 1.5 }, { ridgeOffset: -1 }]) {
    it(`goes along with ${JSON.stringify(values)}`, () => {
      const r = performEdit(house, { type: 'SET', target: 'roof-main', values }, 1)
      expect(r.ok).toBe(true)
      if (!r.ok) return
      over(r.model).forEach((v, i) => expect(Math.abs(v - as[i]!), r.model.chimneys[i]!.id).toBeLessThan(0.12))
    })
  }
})
