/** Floors: what they are finished in. Their outlines follow the walls. */
import type { KindEditor } from './editor.js'
import { lookIn, lookParams, materialWith } from './look.js'
import { refusal } from './wall-push.js'

export const SLABS: KindEditor = {
  takes: (model, id) => model.slabs.some((s) => s.id === id),
  sheet(model, id) {
    const s = model.slabs.find((x) => x.id === id)
    return s ? { target: id, kind: 'SLAB', name: s.name ?? null, params: lookParams(model, s.materialId, 'TERRACE'), handles: [], actions: [], additions: [] } : null
  },
  set(model, id, values) {
    const s = model.slabs.find((x) => x.id === id)
    if (!s) return refusal('UNKNOWN_TARGET', id)
    const look = lookIn(values)
    if (look === 'BAD' || look === null) return refusal('OUT_OF_RANGE', id)
    const made = materialWith(model, s.materialId, look)
    return { ok: true, model: { ...made.model, slabs: made.model.slabs.map((x) => (x.id === id ? { ...x, materialId: made.id } : x)) } }
  },
}
