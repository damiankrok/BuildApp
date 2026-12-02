/**
 * v3.55.8 (OWNER: "znajdź elementy, które się różnią, powinny być symetryczne, niepotrzebne linie; wnętrze; gotowe elementy"):
 * general rules found by the audit and run on the showcase — partitions meet the walls, one white for one plane, heads
 * aligned, one rooflight product, a stair balustrade, outer window sills, the garden glazings a mirrored pair.
 */
import { describe, expect, it } from 'vitest'
import { compileBuilding } from '@buildapp/geometry'
import { SCENES } from '../scripts/scenes.js'

const m = SCENES.find((s) => s.key === 'marcowki-c-v35501')!.build()
const scene = compileBuilding(m)

describe('Marcówki v3.55.8', () => {
  it('runs every interior partition on to the wall it ends against (no 15 mm crack)', () => {
    const ext = m.walls.filter((w) => w.kind === 'EXTERIOR')
    for (const w of m.walls.filter((x) => x.kind === 'INTERIOR')) {
      for (const p of [w.start, w.end]) {
        for (const e of ext) {
          const L = Math.hypot(e.end.x - e.start.x, e.end.z - e.start.z)
          const u = { x: (e.end.x - e.start.x) / L, z: (e.end.z - e.start.z) / L }
          const along = (p.x - e.start.x) * u.x + (p.z - e.start.z) * u.z
          if (along < 0 || along > L) continue
          const inner = Math.abs((p.x - e.start.x) * -u.z + (p.z - e.start.z) * u.x) - e.thickness
          expect(inner > 0.001 && inner < 0.03, `${w.id} ends ${inner.toFixed(4)} m off ${e.id}`).toBe(false)
        }
      }
    }
  })

  it('draws one white where the frame and the wall share a plane, and one rooflight size in a row', () => {
    expect(m.materials.find((x) => x.id === 'mat-member')?.color).toBe(m.materials.find((x) => x.id === 'mat-wall')?.color)
    const lights = m.roofOpenings.filter((o) => o.kind === 'ROOFLIGHT')
    const sizes = new Set(lights.map((o) => `${(o.footprint.maxX - o.footprint.minX).toFixed(4)}×${(o.footprint.maxZ - o.footprint.minZ).toFixed(4)}`))
    expect(sizes.size).toBe(1)
    const left = lights.filter((o) => o.footprint.maxX < 3.95).map((o) => (o.footprint.minX + o.footprint.maxX) / 2)
    expect(Math.max(...left) - Math.min(...left)).toBeLessThan(1e-6)
  })

  it('aligns the ground-floor window head with the other tall windows', () => {
    const o = m.openings.find((x) => x.id === 'opening-0-front-0-0')!
    expect(o.sill + o.height).toBeCloseTo(2.3, 6)
  })

  it('rails the stair on its well side and gives the raised window an outer sill', () => {
    expect(m.stairs[0].kind === 'FLIGHTS' && m.stairs[0].balustrade?.side).toBe('LEFT')
    expect(scene.meshes.some((x) => x.objectId === 'stair-main' && x.part === 'RAILING_RAIL' && x.triangles.length > 100)).toBe(true)
    // the west wall's raised window (sill 0.8 m): its sill stands 4 cm out of the facade (x = 0, outward −x)
    const raised = m.windows.find((w) => w.openingId === 'opening-0-west-3-1')!
    const xs = scene.meshes.filter((x) => x.objectId === raised.id && x.part === 'WINDOW_FRAME').flatMap((x) => x.triangles.flatMap((t) => [t.a.x, t.b.x, t.c.x]))
    expect(Math.min(...xs)).toBeCloseTo(-0.04, 4)
  })

  it('makes the garden glazings a mirrored pair about the ridge', () => {
    const a = m.openings.find((x) => x.id === 'opening-1-rear-6-1')!
    const b = m.openings.find((x) => x.id === 'opening-1-rear-6-0')!
    // v3.60.0: the analyzer's own reading of the plan stands (the trace that centred the pair is withdrawn): the pillar
    // between them is on the ridge within one plan pixel (2.6 cm)
    expect(Math.abs((a.offset + a.width + b.offset) / 2 - 3.95)).toBeLessThan(0.026)
    expect(a.width).toBeCloseTo(b.width, 6)
  })
})
