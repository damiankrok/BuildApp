/**
 * Stage H6 (ADR-H6-5) — THE HOUSE'S PALETTE FROM EVERY ELEVATION READ. A class's colour (timber, dark render, light
 * render, brick, the roof's covering, the chimneys) is the median of the pixels inside that class's zones on EVERY
 * elevation the run read, each zone in its own picture's pixels (the reading is made on the original picture, so no
 * registration is needed to sample it). Before H6 the colours were measured only on the readings whose finish zones
 * passed the local proportion check: on the second house that was one elevation, whose only timber is in the shadow of
 * a porch, and the house's timber came out a dark red-brown (#7d5846) where the four elevations draw honey-coloured
 * boards; its roof and chimneys kept the catalogue's brown. A pixel belongs to the SMALLEST zone it lies in (the rule
 * the finish consumer paints by): the openings, elements and other finishes drawn inside a zone are left out of it.
 *
 * Colour, never geometry: nothing here moves, adds or removes an element.
 */
import type { CanonicalBuildingModel } from '@buildapp/model'
import type { ElevationSketch } from './elevation-sketch.js'

export const PALETTE_VERSION = '1.0.0' as const
/** Fewer pixels than this and a class keeps the colour it has: a sliver is no measurement. */
export const PALETTE_MIN_SAMPLES = 200
export type PaletteClass = 'TIMBER' | 'DARK_RENDER' | 'LIGHT_RENDER' | 'BRICK' | 'ROOF' | 'CHIMNEY'
/** The model material each class's colour is measured for. */
export const PALETTE_MATERIAL: Record<PaletteClass, { id: string; name: string }> = {
  TIMBER: { id: 'mat-timber', name: 'Timber cladding' },
  DARK_RENDER: { id: 'mat-render-dark', name: 'Dark render' },
  LIGHT_RENDER: { id: 'mat-wall', name: 'Rendered wall' },
  BRICK: { id: 'mat-brick', name: 'Facing brick' },
  ROOF: { id: 'mat-roof', name: 'Roof covering' },
  CHIMNEY: { id: 'mat-chimney', name: 'Chimney' },
}
export type PaletteMeasure = Array<{ class: PaletteClass; hex: string; samples: number; pictures: number }>
type Raster = { width: number; height: number; data: Uint8ClampedArray | Uint8Array }
type Ring = ReadonlyArray<readonly [number, number]>

const area = (r: Ring): number => Math.abs(r.reduce((t, q, i) => t + q[0] * r[(i + 1) % r.length][1] - r[(i + 1) % r.length][0] * q[1], 0)) / 2
const inside = (x: number, y: number, ring: Ring): boolean => {
  let c = false
  for (let i = 0, j = ring.length - 1; i < ring.length; j = i++) {
    const [xi, yi] = ring[i]
    const [xj, yj] = ring[j]
    if (yi > y !== yj > y && x < ((xj - xi) * (y - yi)) / (yj - yi) + xi) c = !c
  }
  return c
}

/** The zones of one reading, each with the class it is measured for (null: only excluded from the others). */
function zonesOf(s: ElevationSketch): Array<{ cls: PaletteClass | null; ring: Ring; area: number }> {
  const z: Array<{ cls: PaletteClass | null; ring: Ring }> = [
    ...s.walls.map((w) => ({ cls: w.class === 'TIMBER' || w.class === 'DARK_RENDER' || w.class === 'LIGHT_RENDER' || w.class === 'BRICK' ? (w.class as PaletteClass) : null, ring: w.polygon as Ring })),
    ...s.roofs.map((r) => ({ cls: 'ROOF' as const, ring: r.polygon as Ring })),
    ...s.openings.map((o) => ({ cls: null, ring: o.polygon as Ring })),
    ...s.elements.map((e) => ({ cls: e.kind === 'CHIMNEY' ? ('CHIMNEY' as const) : null, ring: e.polygon as Ring })),
  ]
  return z.filter((q) => q.ring.length >= 3).map((q) => ({ ...q, area: area(q.ring) }))
}

/** The median colour of each class over every reading given, sampled on a grid of at most ~4000 points per zone. */
export function measurePalette(readings: ReadonlyArray<{ sketch: ElevationSketch; raster: Raster; sourceByteHash: string }>): PaletteMeasure {
  const acc = new Map<PaletteClass, { r: number[]; g: number[]; b: number[]; pics: Set<string> }>()
  for (const { sketch, raster, sourceByteHash } of readings) {
    const channels = Math.round(raster.data.length / (raster.width * raster.height))
    if (channels < 3) continue
    const zones = zonesOf(sketch)
    for (const zone of zones) {
      if (!zone.cls) continue
      const smaller = zones.filter((q) => q !== zone && q.area < zone.area && q.cls !== zone.cls)
      const xs = zone.ring.map((p) => p[0])
      const ys = zone.ring.map((p) => p[1])
      const x0 = Math.max(0, Math.floor(Math.min(...xs)))
      const x1 = Math.min(raster.width - 1, Math.ceil(Math.max(...xs)))
      const y0 = Math.max(0, Math.floor(Math.min(...ys)))
      const y1 = Math.min(raster.height - 1, Math.ceil(Math.max(...ys)))
      if (x1 <= x0 || y1 <= y0) continue
      const step = Math.max(1, Math.round(Math.sqrt(((x1 - x0) * (y1 - y0)) / 4000)))
      const e = acc.get(zone.cls) ?? { r: [], g: [], b: [], pics: new Set<string>() }
      acc.set(zone.cls, e)
      for (let y = y0; y <= y1; y += step)
        for (let x = x0; x <= x1; x += step) {
          if (!inside(x + 0.5, y + 0.5, zone.ring) || smaller.some((q) => inside(x + 0.5, y + 0.5, q.ring))) continue
          const k = (y * raster.width + x) * channels
          e.r.push(raster.data[k])
          e.g.push(raster.data[k + 1])
          e.b.push(raster.data[k + 2])
          e.pics.add(sourceByteHash)
        }
    }
  }
  const median = (v: number[]): number => [...v].sort((a, b) => a - b)[Math.floor(v.length / 2)]
  const hex = (v: number): string => Math.round(v).toString(16).padStart(2, '0')
  return [...acc]
    .filter(([, e]) => e.r.length > 0)
    .sort((a, b) => (a[0] < b[0] ? -1 : 1))
    .map(([cls, e]) => ({ class: cls, hex: `#${hex(median(e.r))}${hex(median(e.g))}${hex(median(e.b))}`, samples: e.r.length, pictures: e.pics.size }))
}

/** The measured colours put on the model's materials of those classes (only materials the model has; a sliver changes nothing). */
export function applyPalette(model: CanonicalBuildingModel, palette: PaletteMeasure): { model: CanonicalBuildingModel; applied: Array<{ materialId: string; from: string; to: string; samples: number; pictures: number }> } {
  const applied: Array<{ materialId: string; from: string; to: string; samples: number; pictures: number }> = []
  const materials = model.materials.map((m) => {
    const p = palette.find((q) => PALETTE_MATERIAL[q.class].id === m.id)
    if (!p || p.samples < PALETTE_MIN_SAMPLES || m.color === p.hex) return m
    applied.push({ materialId: m.id, from: m.color, to: p.hex, samples: p.samples, pictures: p.pictures })
    return { ...m, color: p.hex, note: `SOURCE_DERIVED: the median sRGB of ${p.samples} pixels inside the ${p.class.toLowerCase().replace(/_/g, ' ')} zones of ${p.pictures} elevation reading(s) (palette ${PALETTE_VERSION}, stage H6)` }
  })
  return applied.length === 0 ? { model, applied } : { model: { ...model, materials }, applied }
}
