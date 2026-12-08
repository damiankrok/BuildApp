/**
 * Stage L1 — the local describer's readers on controlled pictures: what they state, and what they refuse to state.
 */
import { describe, expect, it } from 'vitest'
import { readPanes, readSections } from '../src/describe/window-panes.js'
import { readDormers } from '../src/describe/dormers.js'
import { sealedOwnerModel } from '../../mobile-scene/scripts/scenes.js'
import { CORRECTION_EXECUTOR_VERSION, executeCorrections, modelRevision } from '../src/consult/correct/execute.js'
import type { BindPicture, CorrectionProposal } from '../src/consult/correct/execute.js'
import { describeLocally } from '../src/describe/local-describer.js'

type RGB = [number, number, number]
function canvas(w: number, h: number, bg: RGB) {
  const data = new Uint8ClampedArray(w * h * 4)
  for (let i = 0; i < w * h; i++) data.set([bg[0], bg[1], bg[2], 255], i * 4)
  const raster = { width: w, height: h, data }
  const rect = (x0: number, y0: number, x1: number, y1: number, c: RGB): void => {
    for (let y = y0; y <= y1; y++) for (let x = x0; x <= x1; x++) data.set([c[0], c[1], c[2], 255], (y * w + x) * 4)
  }
  return { raster, rect }
}
const WALL: RGB = [240, 238, 232]
const FRAME: RGB = [250, 250, 250]
const GLASS: RGB = [70, 90, 120]
const ROOF: RGB = [60, 62, 70]

/** A window: a frame 4 px wide round glass, with vertical bars at the given fractions (3 px wide). */
function windowPicture(bars: number[], opts: { railing?: boolean } = {}) {
  const c = canvas(200, 200, WALL)
  const box = { x0: 40, y0: 30, x1: 160, y1: 170 }
  c.rect(box.x0, box.y0, box.x1, box.y1, FRAME)
  c.rect(box.x0 + 4, box.y0 + 4, box.x1 - 4, box.y1 - 4, GLASS)
  for (const f of bars) { const x = Math.round(box.x0 + f * (box.x1 - box.x0)); c.rect(x - 1, box.y0, x + 1, box.y1, FRAME) }
  // dark balusters across the lower half only: never a bar
  if (opts.railing) for (let x = box.x0 + 10; x < box.x1 - 10; x += 9) c.rect(x, 110, x + 1, box.y1, [30, 30, 30])
  return { raster: c.raster, box }
}

describe('readPanes', () => {
  it('reads a central bar as two panes, at its place', () => {
    const { raster, box } = windowPicture([0.5])
    const r = readPanes(raster, box)
    expect(r.status).toBe('READ')
    if (r.status === 'READ') {
      expect(r.mullions.length).toBe(1)
      expect(Math.abs(r.mullions[0] - 0.5)).toBeLessThan(0.03)
    }
  })
  it('reads three panes and an undivided one', () => {
    const three = readPanes(...(Object.values(windowPicture([0.33, 0.67])) as [never, never]))
    expect(three.status === 'READ' && three.mullions.length).toBe(2)
    const one = readPanes(...(Object.values(windowPicture([])) as [never, never]))
    expect(one.status === 'READ' && one.mullions.length).toBe(0)
  })
  it('does not read balusters in front of the glass as bars', () => {
    const { raster, box } = windowPicture([0.5], { railing: true })
    const r = readPanes(raster, box)
    expect(r.status === 'READ' && r.mullions.length).toBe(1)
  })
  it('states nothing for a solid leaf (no glass), a tiny opening, or a grille', () => {
    const c = canvas(200, 200, WALL)
    c.rect(40, 30, 160, 170, FRAME)
    expect(readPanes(c.raster, { x0: 40, y0: 30, x1: 160, y1: 170 }).status).toBe('NOT_READ')
    const { raster } = windowPicture([0.5])
    expect(readPanes(raster, { x0: 40, y0: 30, x1: 55, y1: 45 }).status).toBe('NOT_READ')
    const grille = windowPicture([0.2, 0.32, 0.44, 0.56, 0.68, 0.8])
    const g = readPanes(grille.raster, grille.box)
    expect(g.status).toBe('NOT_READ')
  })
})

describe('readSections', () => {
  it('counts the evenly spaced grooves of a sectional door', () => {
    const c = canvas(240, 200, WALL)
    const box = { x0: 20, y0: 20, x1: 220, y1: 180 }
    c.rect(box.x0, box.y0, box.x1, box.y1, [200, 200, 205])
    for (const f of [0.25, 0.5, 0.75]) { const y = Math.round(box.y0 + f * (box.y1 - box.y0)); c.rect(box.x0, y, box.x1, y + 1, [120, 120, 125]) }
    const r = readSections(c.raster, box)
    expect(r.status === 'READ' && r.sections).toBe(4)
  })
  it('states nothing for a plain leaf', () => {
    const c = canvas(240, 200, WALL)
    c.rect(20, 20, 220, 180, [200, 200, 205])
    expect(readSections(c.raster, { x0: 20, y0: 20, x1: 220, y1: 180 }).status).toBe('NOT_READ')
  })
})

describe('readDormers', () => {
  /** An eaves-side elevation: wall below row 200, a roof band 100..200, a wall dormer breaking it from x 180 to 260. */
  function eavesSide(withDormer: boolean) {
    const c = canvas(500, 300, [150, 190, 230])
    c.rect(50, 200, 450, 290, WALL)
    c.rect(50, 100, 450, 199, ROOF)
    if (withDormer) {
      c.rect(180, 150, 260, 199, WALL)
      // its small gable: wall narrowing to an apex at row 120
      for (let y = 120; y < 150; y++) { const half = Math.round(((y - 120) / 30) * 40); c.rect(220 - half, y, 220 + half, y, WALL) }
      c.rect(205, 160, 235, 190, GLASS)
    }
    return c.raster
  }
  it('reads a wall dormer with its run, gable and glazing', () => {
    const r = readDormers({ raster: eavesSide(true), x0: 50, x1: 450, eavesRow: 200, ridgeRow: 100, mpp: 0.03 })
    expect(r.status).toBe('READ')
    if (r.status === 'READ') {
      expect(r.candidates.length).toBe(1)
      const d = r.candidates[0]
      expect(d.box.x0).toBeGreaterThanOrEqual(175)
      expect(d.box.x1).toBeLessThanOrEqual(265)
      expect(d.box.y0).toBeLessThan(d.box.y1)
      expect(d.front).toBe('FLUSH')
      expect(d.glazed).toBe(true)
    }
  })
  it('reads none on a plain slope', () => {
    const r = readDormers({ raster: eavesSide(false), x0: 50, x1: 450, eavesRow: 200, ridgeRow: 100, mpp: 0.03 })
    expect(r.status === 'READ' && r.candidates.length).toBe(0)
  })
  it('states nothing where the band the registration gives is not one roof surface', () => {
    const c = canvas(500, 300, [150, 190, 230])
    for (let x = 50; x < 450; x += 20) c.rect(x, 100, x + 9, 290, x % 40 === 10 ? WALL : ROOF)
    for (let x = 60; x < 450; x += 20) c.rect(x, 100, x + 9, 290, [200, 40, 40])
    expect(readDormers({ raster: c.raster, x0: 50, x1: 450, eavesRow: 200, ridgeRow: 100, mpp: 0.03 }).status).toBe('NOT_READ')
  })
})

describe('executor 1.18.0: a balcony door stated with two panes on a door becomes a window unit', () => {
  const m = sealedOwnerModel('marcowki-c-v35423', '2ac7ee126a342a924c7a7fe28cb106708fb19976952209e49b24aaeb1ee1386e', 'owner-v35423')
  const picture = { n: 1, frameId: 'f', projection: 'ELEVATION', transform: { x0: 0, y0: 0, scale: 1 }, raster: { width: 10, height: 10, data: new Uint8ClampedArray(400) }, sourceByteHash: 'a'.repeat(64) } as unknown as BindPicture
  const door = m.doors.find((d) => d.module?.type !== 'GARAGE_SECTIONAL' && d.usage !== 'GARAGE' && m.openings.some((o) => o.id === d.openingId && m.walls.some((w) => w.id === o.wallId && w.kind === 'EXTERIOR')))
  it('cuts the opening again where it stood and fills it with the module and its bar (refused before as two sashes on a door)', () => {
    expect(CORRECTION_EXECUTOR_VERSION).toBe('1.18.0')
    expect(door).toBeDefined()
    if (!door) return
    const p: CorrectionProposal = { proposalId: 'l', baseRevision: modelRevision(m), operation: 'SET_MODULE', targetId: door.openingId, origin: 'LOCAL', uncertainty: 'MEDIUM', patch: { picture: 1, box: { x0: 1, y0: 1, x1: 4, y1: 5 }, module: 'BALCONY_DOOR', sashes: ['TURN', 'TURN'], mullions: [0.5] } }
    const out = executeCorrections({ model: m, views: [], pictures: [picture], proposals: [p] })
    expect(out.records[0].status).toBe('COMMITTED')
    const unit = out.model.windows.find((w) => w.openingId === door.openingId)
    expect(unit?.module?.type).toBe('BALCONY_DOOR')
    expect(unit?.mullions).toEqual([0.5])
    expect(out.model.doors.some((d) => d.openingId === door.openingId)).toBe(false)
  })
  it('keeps a balcony door of one pane on the door (its leaf)', () => {
    if (!door) return
    const p: CorrectionProposal = { proposalId: 'l1', baseRevision: modelRevision(m), operation: 'SET_MODULE', targetId: door.openingId, origin: 'LOCAL', uncertainty: 'MEDIUM', patch: { picture: 1, box: { x0: 1, y0: 1, x1: 4, y1: 5 }, module: 'BALCONY_DOOR', sashes: ['TURN'] } }
    const out = executeCorrections({ model: m, views: [], pictures: [picture], proposals: [p] })
    expect(out.model.doors.some((d) => d.openingId === door.openingId)).toBe(true)
  })
})

describe('describeLocally without registered views', () => {
  it('states no module and no dormer, names every exterior opening it could not look at, and still gives the structure', () => {
    const m = sealedOwnerModel('marcowki-c-v35423', '2ac7ee126a342a924c7a7fe28cb106708fb19976952209e49b24aaeb1ee1386e', 'owner-v35423')
    const d = describeLocally({ model: m, views: [], pictures: [] })
    expect(d.proposals).toHaveLength(0)
    expect(d.notStated.filter((n) => n.code === 'NO_VIEW').length).toBeGreaterThan(0)
    expect(d.structure.storeys.v).toBe('ONE_WITH_ATTIC')
    const main = d.structure.roofs.find((r) => r.of === 'MAIN')
    expect(main?.kind).toBe('GABLE')
    expect(main?.ridgeAlong).toBe('SIDE')
    expect(d.structure.chimneys.v).toBe(2)
  })
})
