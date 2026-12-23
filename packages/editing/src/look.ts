/**
 * What surfaces are finished in: one colour and one finish per material. Changing one wall gives it a material of its own
 * (or one already there that is the same), so nothing else that shared the old one is repainted.
 */
import { FINISH_CATALOG, type CanonicalBuildingModel, type FinishKind, type Material } from '@buildapp/model'
import type { Values } from './editor.js'
import { freshId } from './ids.js'
import type { EditParam } from './protocol.js'

export type Look = { colour?: string; finish?: FinishKind }

const NAMES: Partial<Record<FinishKind, string>> = {
  RENDER: 'Render',
  TIMBER_VERTICAL: 'Timber cladding',
  TIMBER_HORIZONTAL: 'Timber cladding',
  BRICK: 'Facing brick',
  STONE: 'Stone cladding',
  CONCRETE: 'Concrete',
  DECK_BOARDS: 'Decking',
  PAVING: 'Paving',
  TILE_FLAT: 'Roof covering',
  TILE_PROFILED: 'Roof covering',
  STANDING_SEAM: 'Standing seam',
  MEMBRANE: 'Roof membrane',
  METAL: 'Metal',
}

export const materialOf = (model: CanonicalBuildingModel, id: string | undefined): Material | undefined => (id === undefined ? undefined : model.materials.find((m) => m.id === id))

const isColour = (v: unknown): v is string => typeof v === 'string' && /^#[0-9a-fA-F]{6}$/.test(v)

/** The look asked for in [values], or null when there is none in it, or 'BAD' when it is not one. */
export function lookIn(values: Values, colourKey = 'colour', finishKey = 'finish'): Look | null | 'BAD' {
  const out: Look = {}
  if (colourKey in values) {
    if (!isColour(values[colourKey])) return 'BAD'
    out.colour = (values[colourKey] as string).toLowerCase()
  }
  if (finishKey in values) {
    if (typeof values[finishKey] !== 'string' || !(values[finishKey] as string in FINISH_CATALOG)) return 'BAD'
    out.finish = values[finishKey] as FinishKind
  }
  return Object.keys(out).length === 0 ? null : out
}

/** A material that is [from] with this look: one already there when it is the same, else a new one. */
export function materialWith(model: CanonicalBuildingModel, from: string | undefined, look: Look, fallback = '#e8e4dc'): { model: CanonicalBuildingModel; id: string } {
  const old = materialOf(model, from)
  const color = (look.colour ?? old?.color ?? fallback).toLowerCase()
  const finishClass = look.finish ?? old?.finishClass
  if (old && old.color.toLowerCase() === color && old.finishClass === finishClass) return { model, id: old.id }
  // a finish tells how a surface is drawn; whether it is see-through belongs to the thing (glass stays glass)
  const same = model.materials.find((m) => m.color.toLowerCase() === color && m.finishClass === finishClass && m.opacity === old?.opacity)
  if (same) return { model, id: same.id }
  const id = freshId(model, 'material')
  const name = (look.finish && NAMES[look.finish]) ?? old?.name ?? 'Finish'
  const material: Material = { id, name, color, ...(old?.opacity !== undefined ? { opacity: old.opacity } : {}), ...(finishClass ? { finishClass } : {}) }
  return { model: { ...model, materials: [...model.materials, material] }, id }
}

/** Colour and finish as the sheet shows them; `surface` says which finishes are offered. */
export function lookParams(model: CanonicalBuildingModel, materialId: string | undefined, surface: 'WALL' | 'TERRACE' | 'ROOF' | null): EditParam[] {
  const m = materialOf(model, materialId)
  const out: EditParam[] = [{ key: 'colour', group: 'LOOK', type: 'COLOUR', value: m?.color.toLowerCase() ?? null }]
  if (surface) {
    const options = Object.values(FINISH_CATALOG)
      .filter((f) => f.surfaces.includes(surface))
      .map((f) => f.kind as string)
    if (m?.finishClass && !options.includes(m.finishClass)) options.push(m.finishClass)
    out.push({ key: 'finish', group: 'LOOK', type: 'CHOICE', value: m?.finishClass ?? null, options })
  }
  return out
}
