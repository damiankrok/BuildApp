/**
 * Stage B2: an elevation registered on the body as built (`body-registration.ts`), on synthetic pictures only: a gable
 * house drawn at a known scale and slide in front of sky and a strip of trees, with a lower flat-roofed body beside it.
 * The fit must find the scale and the slide it was drawn at, tell the mirrored side apart when the body is not
 * symmetric, name both sides when it is, and refuse a picture with no house in it.
 */
import { describe, expect, it } from 'vitest'
import type { Mask, Raster } from '@buildapp/source-cv'
import { alongSignOf, chooseSideAssignment, columnHeights, columnSums, edgeFields, facadeOutline, FIT_MIN_SCORE, fitOutline, outlineTopAt, type FacadeSide, type OutlineMass, type OutlineRoof } from '../src/v2/body-registration.js'

const W = 640
const H = 360
const SKY: [number, number, number] = [120, 170, 235]
const TREE: [number, number, number] = [40, 110, 45]
const ROOF: [number, number, number] = [150, 60, 50]
const WALL: [number, number, number] = [235, 230, 220]
const GROUND_ROW = 320

/** A main body 10 m wide (x 0..10, ridge along z), gable 40°, eaves 3 m, and a flat 4 m wing at x 10..14, 2.8 m tall. */
const masses: OutlineMass[] = [
  { id: 'main', x0: 0, x1: 10, z0: 0, z1: 8, wallTopY: 3, roofKnown: true },
  { id: 'wing', x0: 10, x1: 14, z0: 0, z1: 5, wallTopY: 2.8, roofKnown: true },
]
const roof: OutlineRoof = { ridgeAxis: 'Z', ridgeAt: 5, ridgeY: 3 + 5 * Math.tan((40 * Math.PI) / 180), eaveY: 3, pitchDeg: 40, footprint: { x0: 0, x1: 10, z0: 0, z1: 8 }, overhangM: 0, ends: { min: 'GABLE', max: 'GABLE' } }

/** Draw the FRONT outline at `mpp` with the outline's west end at column `left` (or mirrored), roof on top of walls. */
function drawn(mpp: number, left: number, mirrored = false): Raster {
  const data = new Uint8ClampedArray(W * H * 4)
  const outline = facadeOutline('FRONT', masses, roof, 0)
  if (!outline) throw new Error('no outline')
  for (let y = 0; y < H; y += 1) {
    for (let x = 0; x < W; x += 1) {
      const o = (y * W + x) * 4
      let c: [number, number, number] = y > GROUND_ROW ? [90, 140, 60] : y > 150 ? TREE : SKY
      const u = (x - left) * mpp
      const along = mirrored ? outline.to - u : outline.from + u
      const top = u >= 0 && u <= outline.to - outline.from ? outlineTopAt(outline, along) : undefined
      const yM = (GROUND_ROW - y) * mpp
      if (top && y <= GROUND_ROW && yM <= top.y) c = yM > 3 && along < 10 ? ROOF : WALL
      // a band of texture on the trees so the background model sees vegetation
      if (c === TREE && (x + y) % 3 === 0) c = [70, 140, 60]
      data[o] = c[0]
      data[o + 1] = c[1]
      data[o + 2] = c[2]
      data[o + 3] = 255
    }
  }
  return { width: W, height: H, data }
}

/** Background: the sky and the green parts (the reconstruction uses `elevationBackground`; plain colours suffice here). */
function background(r: Raster): Mask {
  const data = new Uint8Array(r.width * r.height)
  for (let i = 0; i < data.length; i += 1) {
    const [R, G, B] = [r.data[i * 4], r.data[i * 4 + 1], r.data[i * 4 + 2]]
    data[i] = B > R + 30 || G - Math.max(R, B) >= 8 ? 1 : 0
  }
  return { width: r.width, height: r.height, data }
}

function fit(r: Raster, side: FacadeSide) {
  const bg = background(r)
  const sums = columnSums(r, bg)
  const outline = facadeOutline(side, masses, roof, 0)
  if (!outline) throw new Error('no outline')
  return fitOutline(columnHeights(bg, GROUND_ROW, 0, 3), outline, side, sums, GROUND_ROW, edgeFields(sums))
}

describe('B2 body-outline registration', () => {
  it('lays the body out in the view: a gable end on with the wing level at its walls, the eaves line on the eaves side', () => {
    const front = facadeOutline('FRONT', masses, roof, 0)
    expect(front?.from).toBe(0)
    expect(front?.to).toBe(14)
    expect(outlineTopAt(front!, 5)?.y).toBeCloseTo(roof.ridgeY, 6)
    expect(outlineTopAt(front!, 12)?.y).toBe(2.8)
    expect(front?.eavesLine).toBeUndefined()
    const side = facadeOutline('RIGHT', masses, roof, 0)
    expect(side?.eavesLine?.y).toBe(3)
    expect(outlineTopAt(side!, 4)?.y).toBeCloseTo(roof.ridgeY, 6)
  })

  it('finds the scale and the slide the picture was drawn at', () => {
    const f = fit(drawn(0.03, 150), 'FRONT')
    expect(f).toBeDefined()
    expect(f!.score).toBeGreaterThanOrEqual(FIT_MIN_SCORE)
    expect(Math.abs(f!.mpp / 0.03 - 1)).toBeLessThan(0.04)
    expect(Math.abs(f!.leftPx - 150)).toBeLessThan(8)
    expect(f!.alongSign).toBe(alongSignOf('FRONT'))
  })

  it('an unsymmetric body fits its own side better than the mirrored one', () => {
    const asDrawn = drawn(0.03, 150)
    const mirrored = drawn(0.03, 150, true)
    const own = fit(asDrawn, 'FRONT')
    const wrong = fit(mirrored, 'FRONT')
    expect(own && wrong).toBeTruthy()
    expect(own!.score).toBeGreaterThan(wrong!.score + 0.05)
  })

  it('names both side assignments when the two fit alike, and picks the clear one otherwise', () => {
    const alike = chooseSideAssignment([{ score: 0.8 }, { score: 0.8 }], [{ score: 0.79 }, { score: 0.78 }])
    expect(alike.ambiguous).toBe(true)
    expect(alike.why).toContain('TRACE_UNCERTAIN')
    const clear = chooseSideAssignment([{ score: 0.6 }, { score: 0.62 }], [{ score: 0.85 }, { score: 0.83 }])
    expect(clear.ambiguous).toBe(false)
    expect(clear.chosen[0].score).toBe(0.85)
  })

  it('refuses a picture with no house standing on its ground', () => {
    const empty = drawn(0.03, 2000)
    expect(fit(empty, 'FRONT')).toBeUndefined()
  })
})
