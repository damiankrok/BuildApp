import type { Addition, KindEditor, RoofFollow } from './editor.js'
import { PLAIN_ROOF_FOLLOW } from './roof-follow-plain.js'
import { ROOF_ADDITIONS, ROOF_EDITORS, ROOF_FOLLOW } from './registry-roofs.js'

/** The walls, openings, rooms, storeys and finishes. */
export const HOUSE_EDITORS: KindEditor[] = []
export const HOUSE_ADDITIONS: Addition[] = []

/** What the engine asks, in order: the first editor that takes an object has it (a dormer's front wall is the dormer's). */
export const EDITORS: readonly KindEditor[] = [...ROOF_EDITORS, ...HOUSE_EDITORS]
export const ADDITIONS: readonly Addition[] = [...HOUSE_ADDITIONS, ...ROOF_ADDITIONS]

/** The roofs after the walls: the roof family's, and until it exists the plain one. */
export const roofFollow: RoofFollow = (before, draft, shifts) => (ROOF_FOLLOW ?? PLAIN_ROOF_FOLLOW)(before, draft, shifts)
