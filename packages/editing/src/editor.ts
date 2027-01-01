/**
 * How one kind of object is edited. Each family lives in its own file and is listed in `registry.ts`; the engine asks
 * the registry and knows no kind by name. Every function takes a valid model and gives a valid one, or a refusal: a
 * half-made house is never returned. The engine checks the whole model after each, clamps numbers to the sheet's limits
 * before calling `set`, and marks what the owner set, so an editor does none of that. A new object's id comes from
 * `freshId` (`ids.ts`), never from the model's `nextId`.
 */
import type { CanonicalBuildingModel } from '@buildapp/model'
import type { Description } from './roof-kit.js'
import type { Edit, EditNotice, EditSheet, Vec3 } from './protocol.js'

export type Values = Record<string, number | string | boolean | null>

export type Refusal = { code: string; target?: string; limit?: number }

export type EditResult =
  | { ok: true; model: CanonicalBuildingModel; notices?: EditNotice[]; select?: string }
  | { ok: false; refusal: Refusal }

export type KindEditor = {
  /** Whether this editor takes the object. The first one in the registry that says yes has it. */
  takes(model: CanonicalBuildingModel, id: string): boolean
  /** [only]: one number is asked for, and nothing else is measured; every limit costs a dozen tries of the whole edit. */
  sheet(model: CanonicalBuildingModel, id: string, only?: string): EditSheet | null
  set(model: CanonicalBuildingModel, id: string, values: Values): EditResult
  /** What the object is, with no limit tried: cheap enough to ask at every step of a pull. */
  told?(model: CanonicalBuildingModel, id: string): Description | null
  remove?(model: CanonicalBuildingModel, id: string, span?: { from: number; to: number }): EditResult
  duplicate?(model: CanonicalBuildingModel, id: string, at?: Vec3): EditResult
  split?(model: CanonicalBuildingModel, id: string, at: Vec3): EditResult
  mirror?(model: CanonicalBuildingModel, id: string): EditResult
}

export type Addition = {
  /** A code of the vocabulary's `additions`. */
  code: string
  /** Whether it can stand on [host] (null: the bare plot). */
  fits(model: CanonicalBuildingModel, host: string | null): boolean
  add(model: CanonicalBuildingModel, edit: Extract<Edit, { type: 'ADD' }>): EditResult
}

/** One wall's outer line moved [distance] metres along [normal] (plan, unit, out of the house). */
export type WallShift = { wallId: string; normal: { x: number; z: number }; distance: number }

/**
 * Bring the roofs after the walls under them. `before` is the valid model, `draft` the one whose walls, slabs and rooms
 * have moved; owned by the roof family (`roof-follow.ts`), called by the wall family for every push.
 */
export type RoofFollow = (before: CanonicalBuildingModel, draft: CanonicalBuildingModel, shifts: readonly WallShift[]) => EditResult
