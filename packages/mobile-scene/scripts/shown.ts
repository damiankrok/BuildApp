/**
 * The demonstration house as the app carries it (APK 1432): the same building — every wall, roof, opening and material of
 * the accepted model, to the last number — without the working record of how it was read. That record (addresses, file names,
 * measured boxes) stays with the sealed model in `packages/candidates`; a phone shows none of it and has no use for it.
 */
import type { CanonicalBuildingModel } from '@buildapp/model'

export type ShownAs = { id: string; name: string }

/** What a string of the working record looks like: an address, a picture's file, a pixel box. */
const RECORD = /https?:|\.(jpe?g|png|webp)|\d ?× ?\d+\)|widok-|elewacja-/i

export function asShown(model: CanonicalBuildingModel, as: ShownAs): CanonicalBuildingModel {
  const sources = new Map(model.evidenceSources.map((s, i) => [s.id, `source-${i + 1}`]))
  const clean = (v: unknown, key: string): unknown => {
    if (Array.isArray(v)) return key === 'sourceIds' ? v.map((id) => sources.get(id as string) ?? id) : v.map((x) => clean(x, key))
    if (v && typeof v === 'object') return Object.fromEntries(Object.entries(v).flatMap(([k, x]) => {
      if (typeof x !== 'string' || !RECORD.test(x)) return [[k, clean(x, k)]]
      // a fidelity stated in front of the record stays
      const fidelity = /^([A-Z_]{4,}):/.exec(x)
      return fidelity ? [[k, fidelity[1]]] : []
    }))
    return v
  }
  const shown = clean(model, '') as CanonicalBuildingModel
  return {
    ...shown,
    id: as.id,
    name: as.name,
    ...(model.building ? { building: { ...model.building, name: as.name } } : {}),
    evidenceSources: model.evidenceSources.map((s) => ({ id: sources.get(s.id) as string, kind: s.kind, label: 'design drawings' })) as CanonicalBuildingModel['evidenceSources'],
  }
}
