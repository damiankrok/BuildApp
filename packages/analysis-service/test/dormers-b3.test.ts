/**
 * Stage B3: dormers read between the roof lines the PICTURE draws (not the model's rows through a registration), a front
 * whose window takes the roof's grey, a median that never makes a third colour, and the attic's partitions that stop at
 * a dormer's front. Synthetic pictures and controlled models only: no house of the evaluation set is named.
 */
import { describe, expect, it } from 'vitest'
import { applyCommands } from '@buildapp/commands'
import type { BuildingCommand } from '@buildapp/commands'
import { createEmptyModel } from '@buildapp/model'
import type { CanonicalBuildingModel } from '@buildapp/model'
import type { Raster } from '@buildapp/source-cv'
import { readStacks } from '../src/describe/chimneys.js'
import { layoutDormer } from '@buildapp/model'
import { glazedPeak, roundedCrown, medianRaster, readDormers, readRoofRows, skyTestOf } from '../src/describe/dormers.js'
import { clearPartitionsForFront } from '../src/consult/correct/dormer-clearance.js'

const SKY: [number, number, number] = [150, 190, 230]
const WALL: [number, number, number] = [235, 232, 225]
const GREY_ROOF: [number, number, number] = [108, 110, 122]
const GREY_GLASS: [number, number, number] = [104, 108, 124]

function canvas(w: number, h: number, bg: readonly number[]) {
  const data = new Uint8ClampedArray(w * h * 4)
  const set = (x: number, y: number, c: readonly number[]) => { const o = (y * w + x) * 4; data[o] = c[0]; data[o + 1] = c[1]; data[o + 2] = c[2]; data[o + 3] = 255 }
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) set(x, y, bg)
  const rect = (x0: number, y0: number, x1: number, y1: number, c: readonly number[]) => { for (let y = y0; y <= y1; y++) for (let x = x0; x <= x1; x++) set(x, y, c) }
  return { raster: { width: w, height: h, data } as Raster, rect, set }
}
const tile = (x: number, y: number): [number, number, number] => (y % 6 === 0 ? [95, 35, 30] : y % 6 === 1 ? [190, 95, 80] : x % 8 === 0 ? [110, 45, 38] : [150, 62, 52])

/** A render: blue sky, a tiled slope from row 100 to the eaves at row 200, a light wall under it to the ground at 290. */
function slope(paint: (c: ReturnType<typeof canvas>) => void = () => {}): Raster {
  const c = canvas(500, 300, SKY)
  c.rect(50, 200, 450, 290, WALL)
  for (let y = 100; y < 200; y++) for (let x = 50; x <= 450; x++) c.set(x, y, tile(x, y))
  paint(c)
  return c.raster
}

describe('B3: the roof lines the picture draws', () => {
  it('reads the eaves line and the ridge where the picture draws them, not where the model\'s rows put them', () => {
    // the model's rows stand 25 px (a metre at 0.04 m/px) above the drawn ones
    const r = readRoofRows({ raster: slope(), x0: 50, x1: 450, eavesRow: 175, ridgeRow: 80, groundRow: 290, mppV: 0.04 })
    expect(r.status).toBe('READ')
    if (r.status === 'READ') {
      expect(Math.abs(r.eavesRow - 199)).toBeLessThanOrEqual(2)
      expect(Math.abs(r.ridgeRow - 100)).toBeLessThanOrEqual(2)
    }
  })
  it('a slope with no roof colour states nothing (no line is invented)', () => {
    const c = canvas(500, 300, SKY)
    c.rect(50, 100, 450, 290, WALL)
    const r = readRoofRows({ raster: c.raster, x0: 50, x1: 450, eavesRow: 200, ridgeRow: 100, groundRow: 290, mppV: 0.04 })
    expect(r.status).toBe('NOT_READ')
  })
  it('near-white is the sky only on a picture whose top is paper', () => {
    expect(skyTestOf(slope())([250, 250, 250])).toBe(false)
    const paper = canvas(100, 100, [255, 255, 255]).raster
    expect(skyTestOf(paper)([250, 250, 250])).toBe(true)
  })
})

describe('B3: a median, never a third colour', () => {
  it('where a white wall meets a dark frame the median is one or the other, the average a grey', () => {
    const c = canvas(60, 20, WALL)
    c.rect(30, 0, 59, 19, [60, 40, 35])
    const m = medianRaster(c.raster, 4, { x0: 0, y0: 0, x1: 59, y1: 19 })
    for (let x = 24; x <= 36; x++) {
      const o = (10 * 60 + x) * 4
      const v = [m.data[o], m.data[o + 1], m.data[o + 2]]
      const isWall = Math.hypot(v[0] - WALL[0], v[1] - WALL[1], v[2] - WALL[2]) < 2
      const isFrame = Math.hypot(v[0] - 60, v[1] - 40, v[2] - 35) < 2
      expect(isWall || isFrame).toBe(true)
    }
  })
})

describe('B3: a wall dormer whose window takes the roof\'s grey', () => {
  /** A grey roof; a light front at columns 200..300 continuing the facade, a grey-glass window in its middle, its own gable. */
  const greySide = (withDormer: boolean): Raster => {
    const c = canvas(500, 300, SKY)
    c.rect(50, 200, 450, 290, WALL)
    for (let y = 100; y < 200; y++) for (let x = 50; x <= 450; x++) c.set(x, y, y % 5 === 0 ? [80, 82, 92] : GREY_ROOF)
    if (withDormer) {
      c.rect(200, 140, 300, 199, WALL)
      for (let y = 110; y < 140; y++) { const half = Math.round(((y - 110) / 30) * 50); c.rect(250 - half, y, 250 + half, y, WALL) }
      for (let y = 106; y < 140; y++) { const half = Math.round(((y - 106) / 34) * 58); c.set(250 - half, y, GREY_ROOF); c.set(250 + half, y, GREY_ROOF) }
      c.rect(225, 150, 275, 196, GREY_GLASS)
    }
    return c.raster
  }
  it('reads one front over the whole run, its window and all, and none on the plain slope', () => {
    const r = readDormers({ raster: greySide(true), x0: 50, x1: 450, eavesRow: 200, ridgeRow: 100, mpp: 0.03, wallRows: [230, 270] })
    expect(r.status).toBe('READ')
    if (r.status === 'READ') {
      expect(r.candidates.length).toBe(1)
      expect(r.candidates[0].box.x0).toBeLessThanOrEqual(206)
      expect(r.candidates[0].box.x1).toBeGreaterThanOrEqual(294)
      expect(r.candidates[0].front).toBe('FLUSH')
    }
    const none = readDormers({ raster: greySide(false), x0: 50, x1: 450, eavesRow: 200, ridgeRow: 100, mpp: 0.03, wallRows: [230, 270] })
    expect(none.status === 'READ' && none.candidates.length).toBe(0)
  })
})

describe('B3: the attic\'s partitions stop at a dormer\'s front', () => {
  const attic = (walls: Array<{ id: string; start: { x: number; z: number }; end: { x: number; z: number } }>): CanonicalBuildingModel => {
    const r = applyCommands(createEmptyModel('m-b3', 'b3'), [
      { type: 'createBuilding', id: 'b', name: 'controlled' },
      { type: 'createLevel', id: 'l1', name: 'Attic', index: 1, elevation: 2.8, height: 3 },
      ...walls.map((w) => ({ type: 'createWall', id: w.id, levelId: 'l1', start: w.start, end: w.end, thickness: 0.12, height: 3, baseOffset: 0, kind: 'INTERIOR' })),
    ] as BuildingCommand[])
    if (r.failedAt !== undefined) throw new Error(JSON.stringify(r.results[r.failedAt]))
    return r.model
  }
  // the front's outer face at z = 0.6 from x 3 to 6, its body 0.2 m up the slope (the host falls towards -z)
  const front = { start: { x: 3, z: 0.6 }, end: { x: 6, z: 0.6 }, thickness: 0.2 }
  const down = { x: 0, z: -1 }
  it('one running into the front stops at its inner face; one elsewhere is untouched', () => {
    const m = attic([{ id: 'p-into', start: { x: 4.5, z: 0.3 }, end: { x: 4.5, z: 4 } }, { id: 'p-away', start: { x: 8, z: 0.3 }, end: { x: 8, z: 4 } }])
    const r = clearPartitionsForFront(m, 'l1', front, down)
    if ('why' in r) throw new Error(r.why)
    const into = r.model.walls.find((w) => w.id === 'p-into')
    expect(Math.min(into?.start.z ?? 0, into?.end.z ?? 0)).toBeGreaterThan(0.8)
    expect(r.model.walls.find((w) => w.id === 'p-away')?.start.z).toBe(0.3)
    expect(r.notes.join(' ')).toMatch(/p-into/)
  })
  it('one the front would cut in two is not shortened: the dormer is refused by name', () => {
    const m = attic([{ id: 'p-along', start: { x: 1, z: 0.7 }, end: { x: 9, z: 0.7 } }])
    const r = clearPartitionsForFront(m, 'l1', front, down)
    expect('why' in r && r.why).toMatch(/p-along/)
  })
  it('a stub under the front is removed, a run along it stops at the cheek', () => {
    const m = attic([{ id: 'p-stub', start: { x: 4, z: 0.35 }, end: { x: 4, z: 0.9 } }, { id: 'p-side', start: { x: 5, z: 0.7 }, end: { x: 9, z: 0.7 } }])
    const r = clearPartitionsForFront(m, 'l1', front, down)
    if ('why' in r) throw new Error(r.why)
    expect(r.model.walls.some((w) => w.id === 'p-stub')).toBe(false)
    const side = r.model.walls.find((w) => w.id === 'p-side')
    expect(Math.min(side?.start.x ?? 0, side?.end.x ?? 0)).toBeGreaterThan(6)
  })
})

describe('B3 roof details', () => {
  it('accepts a glazed triangle with a common sill but not a rectangular skylight', () => {
    const read = (triangular: boolean) => {
      const c = canvas(280, 260, [118, 120, 132])
      for (let x = 90; x <= 190; x++) {
        const y = triangular ? 75 + Math.abs(x - 140) : 75
        c.rect(x, y - 3, x, 146, [32, 34, 36])
        if (Math.abs(x - 140) > 2) c.rect(x, y, x, 142, [125, 163, 209])
      }
      return glazedPeak({ raster: c.raster, x0: 0, x1: 279, ridgeRow: 15, eavesRow: 205, mpp: 0.02, wallRows: [215, 245] })
    }
    expect(read(true)).toMatchObject({ dormerType: 'GABLE', front: 'SET_BACK', glazed: true })
    expect(read(false)).toBeUndefined()
  })

  it('distinguishes an arch from a straight gable or a sloping line', () => {
    const t = Array.from({ length: 41 }, (_, i) => Math.abs(i / 20 - 1))
    expect(roundedCrown(t.map((x) => Math.round(30 + x * x * 22)))).toBe(true)
    expect(roundedCrown(t.map((x) => 30 + x * 22))).toBe(false)
    expect(roundedCrown(t.map((_, i) => i * i))).toBe(false)
  })

  it('joins the eyebrow to the host without gaps in the crown', () => {
    const result = layoutDormer({ type: 'EYEBROW', host: { datum: { x: 0, y: 3, z: 0 }, downslope: { x: 0, z: -1 }, thickness: 0.2, pitchDeg: 40 },
      front: { start: { x: 2, z: 0 }, end: { x: 5, z: 0 } }, eaveY: 4, ridgeY: 4.65, wallThickness: 0.2, roofThickness: 0.1, frontOverhang: 0.1 })
    if (!result.ok) throw Error(result.reason)
    const { planes, cutOutline, frontUndersideAt } = result.layout
    expect(planes.length).toBeGreaterThan(2)
    expect(frontUndersideAt(1.5) - frontUndersideAt(0)).toBeCloseTo(0.65)
    expect(cutOutline.length).toBe(planes.length + 3)
    for (const [i, p] of planes.entries()) {
      if (i) expect(p.boundary[3]).toEqual(planes[i - 1].boundary[2])
      expect(p.boundary[3].z * Math.tan(40 * Math.PI / 180) + 3).toBeCloseTo(p.datum.y)
    }
  })

  it('reads the cap through different horizontal and vertical scales, excluding foliage and a pole', () => {
    const c = canvas(300, 180, SKY)
    c.rect(0, 100, 299, 179, GREY_ROOF)
    c.rect(90, 50, 119, 100, GREY_ROOF)
    c.rect(156, 50, 159, 100, GREY_ROOF)
    c.rect(212, 50, 231, 100, [35, 120, 25])
    const stacks = readStacks({ raster: c.raster, x0: 0, x1: 299, ridgeRow: 100, eavesRow: 165, mpp: 0.02, mppV: 0.01 })
    expect(stacks).toHaveLength(1)
    expect(stacks[0]).toMatchObject({ widthM: 0.6, riseM: 0.5 })
  })
})
