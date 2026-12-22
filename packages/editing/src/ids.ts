/**
 * Ids of what an edit makes. Costs, photos and progress hang on ids, so an id is never given twice in a house's life:
 * the engine numbers every edit it is asked for (the number is kept in the log and never goes back), and an id carries
 * the number of the edit that made it. The same log therefore always gives the same ids.
 *
 * Every editor that creates an object takes its id from here, never from the model's `nextId`.
 */
import { ID_PREFIX, hasObject, type CanonicalBuildingModel, type SemanticKind } from '@buildapp/model'

let serial = 0

/** Set by the engine before each edit; `run` sees ids of that edit. */
export function withSerial<T>(n: number, run: () => T): T {
  const before = serial
  serial = n
  try {
    return run()
  } finally {
    serial = before
  }
}

/** The number of the edit being made: what a mark on several objects of one edit shares. */
export const editSerial = (): number => serial

/** A free id for a new object: `wall-e12`, then `wall-e12-2`… `label` tells pieces of one thing apart (`wall-e12-front`). */
export function freshId(model: CanonicalBuildingModel, kind: SemanticKind, label?: string): string {
  const stem = `${ID_PREFIX[kind]}-e${serial}${label ? `-${label}` : ''}`
  if (!hasObject(model, stem)) return stem
  for (let n = 2; ; n++) if (!hasObject(model, `${stem}-${n}`)) return `${stem}-${n}`
}
