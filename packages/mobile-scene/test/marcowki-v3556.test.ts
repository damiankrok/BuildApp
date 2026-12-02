/**
 * v3.55.6 (OWNER on APK 1367): the triangular glazings traced on the elevations reach the frame's legs; the garage
 * canopy's underside and its recess's return are timber, as is the panel left of the garden glazing; the dark render is
 * the elevations' graphite; the eave keeps its face over the gable frames.
 */
import { describe, expect, it } from 'vitest'
import { compileBuilding } from '@buildapp/geometry'
import { SCENES } from '../scripts/scenes.js'
import { TRACED_GLAZINGS_V3555 } from '../scripts/observations-v3553.js'

const m = SCENES.find((s) => s.key === 'marcowki-c-v35501')!.build()
const scene = compileBuilding(m)

describe('Marcówki v3.55.6', () => {
  it('draws the triangular glazings as traced, up to the frame legs, with the printed height at the tall edge', () => {
    for (const t of TRACED_GLAZINGS_V3555) {
      const o = m.openings.find((x) => x.id === t.id)!
      // the traced extent, its edges put on a frame leg within 8 cm (v3.55.8)
      expect(Math.abs(o.offset - t.offset)).toBeLessThan(0.08)
      expect(Math.abs(o.offset + o.width - (t.offset + t.width))).toBeLessThan(0.08)
      expect(o.evidence?.status).toBe('SOURCE_DERIVED')
      // the raked head runs parallel to the 40° roof
      const far = o.head?.kind === 'RAKED' ? o.head.heightFar : o.height
      expect(Math.abs(o.height - far) / o.width).toBeCloseTo(Math.tan((40 * Math.PI) / 180), 6)
    }
    // the front glazing ends within 5 cm of the frame's inner leg (7.24 m)
    const f = m.openings.find((x) => x.id === 'opening-1-front-4-0')!
    expect(7.244 - (f.offset + f.width)).toBeLessThan(0.05)
  })

  it('keeps the gable finishes over the widened glazings (an opening inside a region does not move its edge)', () => {
    const front = m.surfaceRegions.find((r) => r.id === 'appearance-front-ring-main-1-w0-timber-0')!
    expect(front.rect.a1).toBeGreaterThan(7.2)
    const rear = m.surfaceRegions.find((r) => r.id === 'appearance-rear-ring-main-1-w2-dark-render-0')!
    expect(rear.rect.a0).toBeLessThan(0.75)
  })

  it('clads the garage canopy underside, its recess return and the garden left panel in timber', () => {
    expect(m.roofs.find((r) => r.id === 'roof-attached-0')?.edgeMembers?.fascia?.soffitMaterialId).toBeDefined()
    const timberIds = new Set(m.materials.filter((x) => x.finishClass?.startsWith('TIMBER')).map((x) => x.id))
    expect(m.surfaceRegions.some((r) => r.hostId === 'return-front-0-1' && r.face === 'INNER' && timberIds.has(r.materialId))).toBe(true)
    expect(m.surfaceRegions.some((r) => r.hostId === 'ring-main-0-w2' && r.rect.a1 < 1.5 && timberIds.has(r.materialId))).toBe(true)
    const soffit = scene.meshes.filter((x) => x.objectId === 'roof-attached-0' && x.part === 'ROOF_TRIM' && x.materialId && timberIds.has(x.materialId))
    expect(soffit.length).toBeGreaterThan(0)
  })

  it('paints the dark render the elevations\' graphite and carries the eave over both gable frames', () => {
    expect(m.materials.find((x) => x.id === 'mat-render-dark')?.color).toBe('#535556')
    // v3.59.0: one eave board at each eave along the whole roof (it was a piece over each frame, met in a seam)
    const boards = scene.meshes.filter((x) => x.objectId === 'roof-main' && x.solidId === 'roof-main:eave-board')
    expect(boards).toHaveLength(1)
    const zs = boards[0].triangles.flatMap((t) => [t.a.z, t.b.z, t.c.z])
    const frames = m.wallPanels.filter((x) => x.role === 'GABLE_FRAME')
    expect(Math.min(...zs)).toBeCloseTo(Math.min(...frames.flatMap((f) => [f.start.z, f.end.z])), 6)
    expect(Math.max(...zs) - Math.min(...zs)).toBeGreaterThan(14)
    expect(scene.meshes.some((x) => x.solidId.includes(':eave-return-'))).toBe(false)
  })
})
