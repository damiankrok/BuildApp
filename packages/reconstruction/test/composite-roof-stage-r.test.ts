/**
 * Stage R (OWNER on APK 1381, Bakopy G2E): the analyzer's decision of how an attached gable meets the main gable. A wing
 * whose ridge stands LEVEL with the main ridge (within `RIDGE_LEVEL_M`) used to "stop at the party line" — a gable
 * standing in the air on the main roof's eave. It now runs on into the main roof along two valleys that meet ON the main
 * ridge, exactly as a lower ridge runs on to where it meets the main slope; the main gable is then cut back to the
 * valleys (`valleyCutMainRoof`). Every house here is invented: a main body 8 m wide, ridge along Z at 4 m, 35°.
 */
import { describe, expect, it } from 'vitest'
import { attachedGableLayout, RIDGE_LEVEL_M } from '../src/v2/attached-roof-form.js'
import type { MainRoofForJoin } from '../src/v2/attached-roof-form.js'
import { isValleyCut, valleyCutMainRoof } from '../src/v2/valley-cut.js'
import type { ValleyCut } from '../src/v2/valley-cut.js'

const PITCH = 35
const TAN = Math.tan((PITCH * Math.PI) / 180)
const EAVE = 3.2
const footprint = { x0: 0, z0: 0, x1: 8, z1: 14 }
const join: MainRoofForJoin = { ridgeAxis: 'Z', ridgeAt: 4, eaveY: EAVE, ridgeY: EAVE + 4 * TAN, pitchDeg: PITCH, footprint }
const main = { ridgeAxis: 'Z' as const, ridgeAt: 4, eaveY: EAVE, pitchDeg: PITCH, thicknessM: 0.28, footprint, overhangM: 0, hasEdgeMembers: false }

describe('stage R: an attached gable whose ridge meets the main ridge runs into the main roof', () => {
  it('a ridge level with the main ridge: VALLEY, both valleys from the eave corners to the main ridge (wing to the east)', () => {
    // 8 m wide, eaves at the main eaves: its ridge rises as high as the main one
    const l = attachedGableLayout({ x0: 8, z0: 3, x1: 14, z1: 11 }, 'X', PITCH, EAVE, join)
    expect(l.join.kind).toBe('VALLEY')
    if (l.join.kind !== 'VALLEY') return
    expect(l.join.partySide).toBe('MIN')
    for (const v of l.join.valleys) {
      expect(v.start.x).toBeCloseTo(8, 9)
      expect(v.end).toEqual({ x: 4, z: 7 })
    }
    // the ridge runs on to the main ridge; no verge at the party end
    expect(l.ridge.map((p) => p.x).sort((a, b) => a - b)).toEqual([4, 14])
    expect(l.verges.every((v) => v.start.x === 14 && v.end.x === 14)).toBe(true)
    // and the main gable is cut back to it: the high slope two planes either side of the apex on the ridge
    const c = valleyCutMainRoof(main, [{ massId: 'attached-0', pitchDeg: PITCH, thicknessM: 0.28, layout: l, planeIds: { LOW: 'roof-attached-0-plane-low', HIGH: 'roof-attached-0-plane-high' } }]) as ValleyCut
    expect(isValleyCut(c)).toBe(true)
    expect(c.planes.map((p) => p.id)).toEqual(['roof-main-plane-low', 'roof-main-plane-high-0', 'roof-main-plane-high-1'])
    expect(c.valleys).toHaveLength(2)
  })

  it('the same on the other side (a wing to the west, its party end at its MAX)', () => {
    const l = attachedGableLayout({ x0: -6, z0: 3, x1: 0, z1: 11 }, 'X', PITCH, EAVE, join)
    expect(l.join.kind).toBe('VALLEY')
    if (l.join.kind !== 'VALLEY') return
    expect(l.join.partySide).toBe('MAX')
    for (const v of l.join.valleys) expect(v.end).toEqual({ x: 4, z: 7 })
  })

  it('a ridge a few millimetres off the main one (as read) still meets it; the eaves a few centimetres off still join', () => {
    // Bakopy G2E's numbers: eaves 3.2 cm above the main eaves, the ridge 0.9 mm above the main ridge
    const half = (4 * TAN - 0.032 + 0.0009) / TAN
    const l = attachedGableLayout({ x0: 8, z0: 7 - half, x1: 14, z1: 7 + half }, 'X', PITCH, EAVE + 0.032, join)
    expect(l.join.kind).toBe('VALLEY')
    if (l.join.kind !== 'VALLEY') return
    for (const v of l.join.valleys) expect(v.end.x).toBeCloseTo(4, 9)
    // one roof: laid at the main eaves and ridge (named), so the valleys start exactly in the eave corners
    expect(l.adjusted?.eaveY).toBe(EAVE)
    expect(l.adjusted?.pitchDeg).toBeGreaterThan(PITCH)
    expect(l.ridgeY).toBeCloseTo(join.ridgeY, 6)
    for (const v of l.join.valleys) expect(v.start.x).toBe(8)
    expect(l.join.why).toMatch(/one roof/)
    // and the main gable is cut back along exactly those valleys
    const c = valleyCutMainRoof(main, [{ massId: 'attached-0', pitchDeg: l.adjusted?.pitchDeg ?? PITCH, thicknessM: 0.28, layout: l, planeIds: { LOW: 'roof-attached-0-plane-low', HIGH: 'roof-attached-0-plane-high' } }])
    expect(isValleyCut(c)).toBe(true)
  })

  it('a lower ridge still meets the main slope below the ridge (unchanged), and a ridge above the main one still stops', () => {
    const low = attachedGableLayout({ x0: 8, z0: 4, x1: 13, z1: 9 }, 'X', PITCH, EAVE, join)
    expect(low.join.kind).toBe('VALLEY')
    if (low.join.kind === 'VALLEY') expect(low.join.valleys[0].end.x).toBeCloseTo(8 - 2.5, 9)
    // 9 m wide at the same pitch: its ridge 0.5·tan above the main ridge — more than RIDGE_LEVEL_M
    const high = attachedGableLayout({ x0: 8, z0: 2.5, x1: 14, z1: 11.5 }, 'X', PITCH, EAVE, join)
    expect(EAVE + 4.5 * TAN - join.ridgeY).toBeGreaterThan(RIDGE_LEVEL_M)
    expect(high.join.kind).toBe('ABUTMENT')
  })
})
