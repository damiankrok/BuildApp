/** A house from a drawing: every kind of roof over every simple plan stands closed, and what was drawn is in it. */
import { mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { describe, expect, it } from 'vitest'
import { compileBuilding } from '@buildapp/geometry'
import { parseModel, roofPlaneTopAt, semanticIssues, type CanonicalBuildingModel, type Vec2 } from '@buildapp/model'
import { buildSketch, HouseEditorEngine, performEdit, SKETCH_SCHEMA, type HouseSketch, type SketchStorey } from '../src/index.js'

const P = (...l: Array<[number, number]>): Vec2[] => l.map(([x, z]) => ({ x, z }))
const RECT = P([0, 0], [12, 0], [12, 9], [0, 9])
const PLANS: Record<string, Vec2[]> = {
  rectangle: RECT,
  L: P([0, 0], [14, 0], [14, 8], [6, 8], [6, 13], [0, 13]),
  T: P([0, 5], [5, 5], [5, 0], [11, 0], [11, 5], [16, 5], [16, 13], [0, 13]),
  U: P([0, 0], [16, 0], [16, 12], [11, 12], [11, 7], [5, 7], [5, 12], [0, 12]),
  slanting: P([0, 0], [12, 0], [14, 9], [0, 9]),
  // no two walls square to each other, one corner deep in
  irregular: P([0, 0], [14, 0], [12, 9], [6.5, 5.5], [8, 12.5], [0, 13]),
  hexagon: P([10, 0], [12.5, 4.33], [10, 8.66], [5, 8.66], [2.5, 4.33], [5, 0]),
  bay: P([0, 0], [4, 0], [5, -1.5], [8, -1.5], [9, 0], [13, 0], [13, 9], [0, 9]),
  // drawn the other way round, with a point too many on a side
  clockwise: P([0, 0], [0, 9], [6, 9], [12, 9], [12, 0]),
}
const sketch = (storeys: SketchStorey[], more: Partial<HouseSketch> = {}): HouseSketch => ({ schema: SKETCH_SCHEMA, schemaVersion: 1, id: 'sketch-test', name: 'Mój dom', storeys, roof: { kind: 'GABLE' }, ...more })
const built = (s: HouseSketch): { model: CanonicalBuildingModel; notices: Array<{ code: string; target?: string; count?: number }> } => {
  const r = buildSketch(s)
  if (!r.ok) throw new Error(JSON.stringify(r.refusal))
  return r
}
const covers = (ring: readonly Vec2[], p: Vec2): boolean => {
  let hit = false
  let edge = false
  ring.forEach((a, i) => {
    const b = ring[(i + 1) % ring.length]
    const l = Math.hypot(b.x - a.x, b.z - a.z)
    const t = ((p.x - a.x) * (b.x - a.x) + (p.z - a.z) * (b.z - a.z)) / (l * l)
    if (t > -1e-6 && t < 1 + 1e-6 && Math.abs((p.x - a.x) * (b.z - a.z) - (p.z - a.z) * (b.x - a.x)) < 1e-4 * l) edge = true
    if (a.z > p.z !== b.z > p.z && p.x < ((b.x - a.x) * (p.z - a.z)) / (b.z - a.z) + a.x) hit = !hit
  })
  return hit || edge
}
const errorsOf = (m: CanonicalBuildingModel): string[] => semanticIssues(m).filter((i) => i.severity === 'ERROR').map((i) => `${i.code}: ${i.message}`)

describe('a house from a sketch', () => {
  for (const [name, outline] of Object.entries(PLANS)) {
    for (const kind of ['GABLE', 'HIP', 'SHED', 'FLAT'] as const) {
      it(`${name}, ${kind}`, () => {
        const { model, notices } = built(sketch([{ outline }], { roof: { kind } }))
        expect(errorsOf(model)).toEqual([])
        expect(compileBuilding(model).diagnostics.filter((d) => d.severity === 'ERROR')).toEqual([])
        // over every corner of the walls there is roof, or the parapet of a flat one stands
        if (kind !== 'FLAT') for (const p of outline) {
          const over = model.roofPlanes.filter((r) => covers(r.boundary, p))
          expect(over.length).toBeGreaterThan(0)
          expect(Math.min(...over.map((r) => roofPlaneTopAt(r, p.x, p.z)))).toBeGreaterThan(2.9)
        }
        if (name !== 'slanting') expect(notices).toEqual([])
      })
    }
  }

  it('puts in what was drawn: walls that make rooms, their names, doors and windows', () => {
    const { model, notices } = built(sketch([{
      outline: RECT,
      partitions: [{ a: { x: 6, z: 0.3 }, b: { x: 6, z: 8.7 } }, { a: { x: 0.3, z: 4.5 }, b: { x: 6, z: 4.5 } }],
      openings: [
        { kind: 'DOOR', at: { x: 8, z: 0 } }, { kind: 'WINDOW', at: { x: 3, z: 0 }, width: 1.8 }, { kind: 'BALCONY_DOOR', at: { x: 9, z: 9 }, width: 2.4 },
        { kind: 'DOOR', at: { x: 6, z: 2 } }, { kind: 'DOOR', at: { x: 6, z: 6 } },
      ],
      rooms: [{ at: { x: 9, z: 5 }, name: 'Salon' }, { at: { x: 3, z: 2 }, name: 'Kuchnia' }],
    }]))
    expect(notices).toEqual([])
    expect(model.rooms).toHaveLength(3)
    expect(model.rooms.map((r) => r.usage).sort()).toContain('Salon')
    expect(model.openings).toHaveLength(5)
    expect(model.windows.some((w) => model.openings.find((o) => o.id === w.openingId)?.width === 1.8)).toBe(true)
  })

  it('a ground floor alone gets its roof; with a knee wall there are rooms under it, and a stair to them', () => {
    const { model, notices } = built(sketch([{ outline: RECT, stair: { at: { x: 1.2, z: 1.5 }, direction: 'PLUS_Z' } }], { attic: { knee: 1.1 } }))
    expect(notices).toEqual([])
    expect(model.levels).toHaveLength(2)
    expect(model.stairs).toHaveLength(1)
    expect(model.slabs.find((s) => s.id === 'slab-1')?.holes).toHaveLength(1)
    expect(errorsOf(model)).toEqual([])
  })

  it('a storey smaller than the one under it leaves a flat roof beside it', () => {
    const { model } = built(sketch([{ outline: P([0, 0], [16, 0], [16, 9], [0, 9]) }, { outline: P([0, 0], [10, 0], [10, 9], [0, 9]) }], { roof: { kind: 'GABLE' } }))
    expect(errorsOf(model)).toEqual([])
    expect(model.roofPlanes.filter((p) => p.pitchDeg === 0)).toHaveLength(1)
  })

  it('lines drawn roughly: short of the wall, past it, right across one another, round a corner of the outside', () => {
    const four = built(sketch([{ outline: RECT, partitions: [{ a: { x: 0.7, z: 4.5 }, b: { x: 12, z: 4.5 } }, { a: { x: 6, z: 0.8 }, b: { x: 6, z: 8.2 } }] }]))
    expect(four.notices).toEqual([])
    expect(four.model.rooms).toHaveLength(4)
    // the wall that carries on the outside one behind an L's corner, and a room made of two walls in a corner
    const l = built(sketch([{ outline: PLANS.L, partitions: [{ a: { x: 5.8, z: 7.3 }, b: { x: 5.8, z: 0.3 }, thickness: 0.42 }, { a: { x: 3, z: 0.4 }, b: { x: 3, z: 3 } }, { a: { x: 0.4, z: 3 }, b: { x: 3, z: 3 } }] }]))
    expect(l.notices).toEqual([])
    expect(l.model.rooms).toHaveLength(3)
    expect(errorsOf(l.model)).toEqual([])
  })

  it('partitions that meet at a slant, with ends that go nowhere, all stand', () => {
    const line = (x0: number, z0: number, x1: number, z1: number) => ({ a: { x: x0, z: z0 }, b: { x: x1, z: z1 } })
    const { model, notices } = built(sketch([{ outline: PLANS.irregular, partitions: [line(0.4, 12.4, 1.7, 10.4), line(2, 10.4, 3.2, 6.9), line(3.2, 6.9, 1.6, 4.3), line(0.4, 0.8, 3, 2.3), line(8, 3.4, 6.5, 1)] }], { roof: { kind: 'HIP' } }))
    expect(notices).toEqual([])
    expect(model.walls.filter((w) => w.kind === 'INTERIOR').length).toBeGreaterThanOrEqual(5)
    expect(errorsOf(model)).toEqual([])
  })

  it('names what it leaves out, and what cannot be a house', () => {
    const { notices } = built(sketch([{ outline: RECT, openings: [{ kind: 'WINDOW', at: { x: 6, z: 4.5 } }] }]))
    expect(notices).toEqual([{ code: 'SKETCH_LEFT_OUT', target: 'WINDOW', count: 1 }])
    expect(buildSketch(sketch([{ outline: P([0, 0], [10, 8], [10, 0], [0, 8]) }]))).toMatchObject({ ok: false, refusal: { code: 'UNSUPPORTED_SHAPE' } })
    expect(buildSketch(sketch([]))).toMatchObject({ ok: false })
  })

  it('is edited on like any house: a dormer, a rooflight, the roof steeper', () => {
    const { model } = built(sketch([{ outline: RECT }], { attic: { knee: 1.2 }, roof: { kind: 'GABLE', pitch: 42 } }))
    const slope = model.roofPlanes[0]
    const y = roofPlaneTopAt(slope, 4, 2.2)
    for (const what of ['ROOFLIGHT', 'DORMER']) expect(performEdit(model, { type: 'ADD', what, host: slope.id, at: { x: 4, y, z: 2.2 } }, 50)).toMatchObject({ ok: true })
    expect(performEdit(model, { type: 'SET', target: slope.id, values: { pitch: 45 } }, 51)).toMatchObject({ ok: true })
  })

  it('the engine writes it as a delivered house, without one being open', () => {
    const work = mkdtempSync(join(tmpdir(), 'sketch-'))
    try {
      writeFileSync(join(work, 'white.rgba'), new Uint8Array(40 * 30 * 4).fill(255))
      const plan = { op: 'READ_PLAN' as const, picture: join(work, 'white.rgba'), width: 40 }
      expect(new HouseEditorEngine().handle({ id: 1, ...plan, height: 30 })).toEqual({ id: 1, ok: true, read: null })
      expect(new HouseEditorEngine().handle({ id: 1, ...plan, height: 31 })).toMatchObject({ ok: false })
      const reply = new HouseEditorEngine().handle({ id: 1, op: 'SKETCH', sketch: sketch([{ outline: RECT }]), work: join(work, 'new') })
      if (!reply.ok || !('sketched' in reply)) throw new Error(JSON.stringify(reply))
      const scene = JSON.parse(readFileSync(reply.sketched.scene, 'utf8'))
      expect(scene.contentHash).toBe(reply.sketched.contentHash)
      expect(parseModel(readFileSync(reply.sketched.model, 'utf8')).name).toBe('Mój dom')
      expect(new HouseEditorEngine().handle({ id: 2, op: 'OPEN', model: reply.sketched.model, work: join(work, 'edits') })).toMatchObject({ ok: true })
    } finally {
      rmSync(work, { recursive: true, force: true })
    }
  })
})

describe('ways between rooms', () => {
  it('a wall carried on over a gap with a way in it parts the storey into rooms (1444)', () => {
    const built = buildSketch({
      schema: SKETCH_SCHEMA, schemaVersion: 1, id: 'szkic-gaps', name: 'Dom',
      storeys: [
        {
          outline: [{ x: 0, z: 0 }, { x: 12, z: 0 }, { x: 12, z: 9 }, { x: 0, z: 9 }],
          partitions: [
            { a: { x: 0.42, z: 4.5 }, b: { x: 5, z: 4.5 } }, { a: { x: 6, z: 4.5 }, b: { x: 11.58, z: 4.5 } }, { a: { x: 8, z: 4.5 }, b: { x: 8, z: 2.4 } },
            { a: { x: 5, z: 4.5 }, b: { x: 6, z: 4.5 } }, { a: { x: 8, z: 2.4 }, b: { x: 8, z: 0.42 } },
          ],
          openings: [{ kind: 'DOOR', at: { x: 5.5, z: 4.5 }, width: 0.9 }, { kind: 'PASSAGE', at: { x: 8, z: 1.41 }, width: 1.68 }],
          stair: { at: { x: 1, z: 5.2 }, direction: 'PLUS_X' },
        },
        { outline: [{ x: 0, z: 0 }, { x: 12, z: 0 }, { x: 12, z: 9 }, { x: 0, z: 9 }] },
      ],
      roof: { kind: 'GABLE', pitch: 38 },
    } as HouseSketch)
    if (!built.ok) throw new Error(JSON.stringify(built.refusal))
    expect(built.notices).toEqual([])
    expect(built.model.rooms.filter((r) => r.levelId === 'lvl-0').length).toBe(3)
    expect(built.model.stairs.length).toBe(1)
  })
})
