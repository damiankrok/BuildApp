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
  it('v3.60.0: keeps the triangular glazings where the plan draws them — the trace to the frame legs is withdrawn', () => {
    expect(TRACED_GLAZINGS_V3555).toEqual([])
    // the analyzer's own reading: the printed 270/320 and 234/303(304), each between a piece of wall at the leg and
    // the pillar or the ridge, heads parallel to the 40° roof
    const want = { 'opening-1-front-4-0': [2.7, 3.2], 'opening-1-rear-6-0': [2.34, 3.04], 'opening-1-rear-6-1': [2.34, 3.03] } as const
    for (const [id, [width, tall]] of Object.entries(want)) {
      const o = m.openings.find((x) => x.id === id)!
      expect(o.width).toBeCloseTo(width, 6)
      const far = o.head?.kind === 'RAKED' ? o.head.heightFar : o.height
      expect(Math.max(o.height, far)).toBeCloseTo(tall, 6)
      expect(Math.abs(o.height - far) / o.width).toBeCloseTo(Math.tan((40 * Math.PI) / 180), 4)
      expect(o.evidence?.properties?.width).toBe('SOURCE_EXACT')
    }
    // the front glazing stops 0.6 m short of the frame's inner leg (7.24 m), the garden ones 0.3 m
    const f = m.openings.find((x) => x.id === 'opening-1-front-4-0')!
    expect(7.244 - (f.offset + f.width)).toBeGreaterThan(0.55)
    const r = m.openings.find((x) => x.id === 'opening-1-rear-6-1')!
    expect(r.offset - 0.645).toBeGreaterThan(0.28)
  })

  it('keeps the gable finishes over the widened glazings (an opening inside a region does not move its edge)', () => {
    const front = m.surfaceRegions.find((r) => r.id === 'appearance-front-ring-main-1-w0-timber-0')!
    expect(front.rect.a1).toBeGreaterThan(7.2)
    const rear = m.surfaceRegions.find((r) => r.id === 'appearance-rear-ring-main-1-w2-dark-render-0')!
    expect(rear.rect.a0).toBeLessThan(0.75)
  })

  it('clads the garage canopy underside, its recess return and the garden left panel in timber', () => {
    const timberIds = new Set(m.materials.filter((x) => x.finishClass?.startsWith('TIMBER')).map((x) => x.id))
    expect(m.surfaceRegions.some((r) => r.hostId === 'return-front-0-1' && r.face === 'INNER' && timberIds.has(r.materialId))).toBe(true)
    // the panel left of the garden glazing lies in the wider field of the same timber: said once since 1439
    expect(m.surfaceRegions.some((r) => r.hostId === 'ring-main-0-w2' && r.rect.a0 <= 0.7 && r.rect.a1 >= 0.934 && r.rect.b1 >= 3.06 && timberIds.has(r.materialId))).toBe(true)
    // the band before the garage's roof is a beam of its own since 1439, and wears its underside itself
    expect(m.linearSolids.find((s) => s.id === 'roof-attached-0:beam')?.soffitMaterialId).toBeDefined()
    const soffit = scene.meshes.filter((x) => x.objectId === 'roof-attached-0:beam' && x.materialId && timberIds.has(x.materialId))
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
