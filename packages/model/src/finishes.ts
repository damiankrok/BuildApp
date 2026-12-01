/**
 * v3.55.2: the finish a material IS (`Material.finishClass`), from what the model states — a general rule.
 *
 * - A terrace states its surface: DECK is timber decking, PAVED is paving; its material takes that finish.
 * - The analyzer writes its finishes under its own material vocabulary (`ANALYZER_MATERIAL_FINISH`: the ids the
 *   reconstruction's emitter and the appearance consumer give a rendered wall, a dark render, timber cladding, a
 *   brick face, a facade member, a concrete slab). Timber cladding is read as boards standing vertical: the reading
 *   carries no direction, so that is a display assumption the API corrects with SET_FINISH when the source says.
 * - Anything else stays unstated: a look draws it plain. A material that already states a finish keeps it.
 */
import type { CanonicalBuildingModel, Material } from './schema.js'
import type { FinishKind } from './modules.js'

export const ANALYZER_MATERIAL_FINISH: Readonly<Record<string, FinishKind>> = {
  'mat-wall': 'RENDER',
  'mat-render-dark': 'RENDER',
  'mat-render-mid': 'RENDER',
  'mat-member': 'RENDER',
  'mat-timber': 'TIMBER_VERTICAL',
  'mat-brick': 'BRICK',
  'mat-slab': 'CONCRETE',
}

export type FinishAssignment = { materialId: string; finishClass: FinishKind; because: string }

export function classifyFinishes(model: CanonicalBuildingModel): { model: CanonicalBuildingModel; assigned: FinishAssignment[] } {
  const byTerrace = new Map<string, FinishKind>()
  for (const t of model.terraces) {
    if (!t.materialId) continue
    const k: FinishKind | undefined = t.surface === 'DECK' ? 'DECK_BOARDS' : t.surface === 'PAVED' ? 'PAVING' : undefined
    if (k) byTerrace.set(t.materialId, k)
  }
  const assigned: FinishAssignment[] = []
  const materials = model.materials.map((m): Material => {
    if (m.finishClass) return m
    const t = byTerrace.get(m.id)
    const k = t ?? ANALYZER_MATERIAL_FINISH[m.id]
    if (!k) return m
    assigned.push({ materialId: m.id, finishClass: k, because: t ? 'the terrace it covers states its surface' : 'the analyzer\'s own material for that finish' })
    return { ...m, finishClass: k }
  })
  return assigned.length === 0 ? { model, assigned } : { model: { ...model, materials }, assigned }
}
