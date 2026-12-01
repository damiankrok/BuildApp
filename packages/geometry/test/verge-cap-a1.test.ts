/**
 * MARCOWKI-AUDIT A1: the roof covering runs over a gable frame. Seen from the side, the ARCHON elevations show the
 * covering to the gable plane, and from the front a thin dark edge on top of the white frame; the compiled board's top
 * was the board's own material, so the frame stood out white above the roof line on both side elevations.
 *
 * With `verge.cap`, the board's top `thickness` is covering — a solid of its own, the roof's part, in the roof's
 * material — flush with the slope, its outer face in the gable plane; the board below it keeps its own material and
 * underside. Without it, the board compiles byte for byte as before.
 */
import { describe, expect, it } from 'vitest'
import { compileBuilding } from '../src/index.js'
import { geometryClosureAudit } from '../src/closure.js'
import { withGround } from './helpers.js'

const roof = (cap?: { thickness: number; materialId?: string }) =>
  withGround(
    { type: 'defineMaterial', id: 'm-roof', name: 'Roof covering', color: '#3b3e42' },
    { type: 'defineMaterial', id: 'm-frame', name: 'Facade member', color: '#ece9e2' },
    {
      type: 'createRoof', id: 'roof', levelId: 'ground', kind: 'GABLE', footprint: { minX: 0, maxX: 8, minZ: 0, maxZ: 10 }, eaveOffset: 2.5, pitchDeg: 40, ridgeAxis: 'Z', thickness: 0.28, materialId: 'm-roof',
      edgeMembers: { verge: { width: 0.8, depth: 1, materialId: 'm-frame', ...(cap ? { cap } : {}) } },
    },
  )

const ys = (tris: { a: { y: number }; b: { y: number }; c: { y: number } }[]): number[] => tris.flatMap((t) => [t.a.y, t.b.y, t.c.y])

describe('a gable frame under the roof covering (A1)', () => {
  it('without a cap compiles exactly as before: the board is the board to its top', () => {
    const scene = compileBuilding(roof())
    const trims = scene.meshes.filter((m) => m.part === 'ROOF_TRIM')
    expect(trims).toHaveLength(2)
    expect(scene.meshes.filter((m) => m.part === 'ROOF')).toHaveLength(1)
    expect(trims.every((m) => m.materialId === 'm-frame')).toBe(true)
  })

  it('with a cap: the top of the board is covering in the roof material, flush with the slope, the board below it', () => {
    const plain = compileBuilding(roof())
    const capped = compileBuilding(roof({ thickness: 0.05 }))
    const caps = capped.meshes.filter((m) => m.part === 'ROOF' && m.solidId !== m.objectId)
    expect(caps.map((m) => m.solidId).sort()).toEqual(['roof:verge-cap-max-z', 'roof:verge-cap-min-z'])
    expect(caps.every((m) => m.materialId === 'm-roof' && m.objectId === 'roof')).toBe(true)
    const boardTop = (scene: typeof plain, id: string) => Math.max(...ys(scene.meshes.find((m) => m.solidId === id)!.triangles))
    const boardBottom = (scene: typeof plain, id: string) => Math.min(...ys(scene.meshes.find((m) => m.solidId === id)!.triangles))
    // the cap reaches the ridge where the board used to; the board now stops a cap below it and keeps its underside
    expect(Math.max(...ys(caps[0].triangles))).toBeCloseTo(boardTop(plain, 'roof:verge-min-z'), 9)
    expect(boardTop(capped, 'roof:verge-min-z')).toBeCloseTo(boardTop(plain, 'roof:verge-min-z') - 0.05, 9)
    expect(boardBottom(capped, 'roof:verge-min-z')).toBeCloseTo(boardBottom(plain, 'roof:verge-min-z'), 9)
    // the plate itself is untouched
    const plate = (scene: typeof plain) => scene.meshes.find((m) => m.part === 'ROOF' && m.solidId === m.objectId)!
    expect(plate(capped).triangles).toEqual(plate(plain).triangles)
  })

  it('a cap may name its own material, and every solid stays closed', () => {
    const capped = compileBuilding(roof({ thickness: 0.05, materialId: 'm-frame' }))
    expect(capped.meshes.filter((m) => m.solidId.includes('verge-cap')).every((m) => m.materialId === 'm-frame')).toBe(true)
    const audit = geometryClosureAudit(roof({ thickness: 0.05 }), compileBuilding(roof({ thickness: 0.05 })))
    const plainAudit = geometryClosureAudit(roof(), compileBuilding(roof()))
    // no finding the plain board does not have: the cap and the lowered board are closed solids, not a new defect
    const codes = (r: typeof audit) => r.findings.map((f) => f.code).sort()
    expect(codes(audit)).toEqual(codes(plainAudit))
  })
})
