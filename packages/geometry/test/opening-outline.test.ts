/** 1431: an opening with corners of its own is really cut, filled and finished, whatever convex shape it has. */
import { describe, expect, it } from 'vitest'
import { openingRing, openingOutlineProblem, ringArea2, ringInset, type Opening } from '@buildapp/model'
import { manifoldReport, materialLength, meshVolume } from '@buildapp/verification'
import { compileBuilding, solidTriangles } from '../src/index.js'
import { V, withGround } from './helpers.js'

type Outline = NonNullable<Opening['outline']>
const W = 2.4
const H = 2
const model = (outline: Outline, sill = 0.7, more: Record<string, unknown> = {}, extra: Parameters<typeof withGround> = []) =>
  withGround(
    { type: 'createWall', id: 'w', levelId: 'ground', start: { x: 0, z: 0 }, end: { x: 8, z: 0 }, thickness: 0.4, height: 6, topProfile: { kind: 'POLYLINE', points: [{ u: 0, height: 3 }, { u: 4.1, height: 5.7 }, { u: 8, height: 3 }] } },
    { type: 'cutOpening', id: 'g', wallId: 'w', kind: 'WINDOW', offset: 2, sill, width: W, height: H, outline, ...more },
    { type: 'placeWindow', id: 'win', openingId: 'g', frameWidth: 0.07, frameDepth: 0.08, frameInset: 0.12, glassThickness: 0.024, divisions: 2 },
    ...extra,
  )
const solid = 8 * 3 + (8 * 2.7) / 2

const shapes: Record<string, Outline> = {
  'a triangle on its base': [{ u: 0, v: 0 }, { u: 1, v: 0 }, { u: 0.3, v: 1 }],
  'a triangle on its tip': [{ u: 0, v: 1 }, { u: 0.6, v: 0 }, { u: 1, v: 1 }],
  'a leaning quadrilateral': [{ u: 0.1, v: 0 }, { u: 1, v: 0.2 }, { u: 0.8, v: 1 }, { u: 0, v: 0.7 }],
  'a house': [{ u: 0, v: 0 }, { u: 1, v: 0 }, { u: 1, v: 0.6 }, { u: 0.5, v: 1 }, { u: 0, v: 0.6 }],
  'a diamond': [{ u: 0.5, v: 0 }, { u: 1, v: 0.5 }, { u: 0.5, v: 1 }, { u: 0, v: 0.5 }],
}

const check = (name: string, outline: Outline, sill = 0.7): void => {
  const m = model(outline, sill)
  const scene = compileBuilding(m)
  expect(scene.diagnostics, name).toEqual([])
  const wall = solidTriangles(scene, 'w')
  expect(manifoldReport(wall), name).toMatchObject({ closed: true, boundaryEdges: 0, duplicateEdges: 0 })
  const ring = openingRing(m.openings[0])
  expect(meshVolume(wall), name).toBeCloseTo((solid - ringArea2(ring) / 2) * 0.4, 6)
  const parts = scene.meshes.filter((x) => x.objectId === 'win')
  for (const p of parts) expect(manifoldReport(p.triangles), `${name} ${p.part}`).toMatchObject({ closed: true, boundaryEdges: 0 })
  const inner = ringArea2(ringInset(ring, 0.07)) / 2
  const frame = parts.find((p) => p.part === 'WINDOW_FRAME')!
  expect(meshVolume(frame.triangles), `${name}: the frame`).toBeCloseTo((ringArea2(ring) / 2 - inner) * 0.08, 6)
}

describe('an opening with corners of its own', () => {
  for (const [name, outline] of Object.entries(shapes)) it(`${name}: the wall closes round it, and the frame and the panes close in it`, () => check(name, outline))

  it('is a hole where it is and a wall where it is not', () => {
    const tris = solidTriangles(compileBuilding(model(shapes['a triangle on its tip'])), 'w')
    const at = (u: number, v: number) => materialLength(tris, V(2 + u * W, 0.7 + v * H, -1), V(0, 0, 1))
    expect(at(0.6, 0.5)).toBe(0)
    expect(at(0.1, 0.2)).toBeCloseTo(0.4, 9)
    expect(at(0.95, 0.4)).toBeCloseTo(0.4, 9)
  })

  it('may stand on the floor with a side, not with a tip', () => {
    check('on the floor', shapes['a triangle on its base'], 0)
    expect(openingOutlineProblem(model(shapes['a diamond'], 0.2).openings[0])).toBeNull()
    expect(() => model(shapes['a diamond'], 0)).toThrow()
  })

  it('closes for any convex shape', () => {
    let seed = 7
    const next = (): number => (seed = (seed * 48271) % 2147483647) / 2147483647
    let tried = 0
    for (let k = 0; k < 160; k++) {
      const n = 3 + Math.floor(next() * 5)
      const turns = Array.from({ length: n }, next).sort((a, b) => a - b)
      const raw = turns.map((t) => ({ x: Math.cos(t * 2 * Math.PI) * (1 + (k % 3)), y: Math.sin(t * 2 * Math.PI) }))
      const [x0, x1, y0, y1] = [Math.min(...raw.map((p) => p.x)), Math.max(...raw.map((p) => p.x)), Math.min(...raw.map((p) => p.y)), Math.max(...raw.map((p) => p.y))]
      const outline = raw.map((p) => ({ u: (p.x - x0) / (x1 - x0), v: (p.y - y0) / (y1 - y0) }))
      const o = { kind: 'WINDOW' as const, offset: 2, sill: 0.7, width: W, height: H, outline }
      if (openingOutlineProblem(o) || ringArea2(ringInset(openingRing(o), 0.07)) < 0.2) continue
      tried++
      check(`shape ${k} ${JSON.stringify(outline)}`, outline)
    }
    expect(tried).toBeGreaterThan(40)
  })

  it('leaves the finish off the hole and lines its reveals', () => {
    const outline = shapes['a triangle on its tip']
    const region = { type: 'createSurfaceRegion' as const, id: 'r', hostId: 'w', face: 'OUTER' as const, rect: { a0: 1, a1: 6, b0: 0.2, b1: 3 }, materialId: 'wood' }
    const scene = compileBuilding(model(outline, 0.7, {}, [{ type: 'defineMaterial', id: 'wood', name: 'wood', color: '#885533' }, region]))
    const skin = scene.meshes.filter((x) => x.objectId === 'r').flatMap((x) => x.triangles)
    const at = (u: number, v: number) => materialLength(skin, V(2 + u * W, 0.7 + v * H, -1), V(0, 0, 1))
    expect(at(0.6, 0.5)).toBe(0)
    expect(at(0.1, 0.2)).toBeGreaterThan(0)
  })

  it('refuses what is no such shape', () => {
    const o = { kind: 'WINDOW' as const, offset: 0, sill: 1, width: 2, height: 2 }
    expect(openingOutlineProblem({ ...o, outline: [{ u: 0, v: 0 }, { u: 0, v: 1 }, { u: 1, v: 0 }] })).toMatch(/turn/)
    expect(openingOutlineProblem({ ...o, outline: [{ u: 0, v: 0 }, { u: 1, v: 0 }, { u: 0.4, v: 0.3 }, { u: 0, v: 1 }] })).toMatch(/turn/)
    expect(openingOutlineProblem({ ...o, outline: [{ u: 0, v: 0 }, { u: 1, v: 0 }, { u: 0.4, v: 0.9 }] })).toMatch(/box/)
    expect(openingOutlineProblem({ ...o, kind: 'DOOR', outline: shapes['a house'] })).toMatch(/window/)
  })
})
