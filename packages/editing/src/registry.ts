import type { Addition, KindEditor } from './editor.js'
import { FACES } from './faces.js'
import { frontsOf, withFronts } from './fronts.js'
import { LEVELS } from './levels.js'
import { WALL_ADDITIONS } from './new-walls.js'
import { OPENING_ADDITIONS, OPENINGS } from './openings.js'
import { ROOF_ADDITIONS, ROOF_EDITORS } from './registry-roofs.js'
import { PITCHED_ROOF_EDITOR } from './roofs.js'
import { ROOMS } from './room-sizes.js'
import { SLABS } from './slabs.js'
import { WALLS } from './walls.js'
import { FACADE_ZONE, ZONES } from './zones.js'

/** The walls, openings, rooms, storeys and finishes. */
export const HOUSE_EDITORS: KindEditor[] = [frontsOf(ROOF_EDITORS, PITCHED_ROOF_EDITOR), withFronts(FACES, PITCHED_ROOF_EDITOR), withFronts(WALLS, PITCHED_ROOF_EDITOR), OPENINGS, ZONES, SLABS, ROOMS, LEVELS]
export const HOUSE_ADDITIONS: Addition[] = [...WALL_ADDITIONS, ...OPENING_ADDITIONS, FACADE_ZONE]

/** What the engine asks, in order: the first editor that takes an object has it (a dormer's front wall is the dormer's). */
export const EDITORS: readonly KindEditor[] = [...ROOF_EDITORS, ...HOUSE_EDITORS]
export const ADDITIONS: readonly Addition[] = [...HOUSE_ADDITIONS, ...ROOF_ADDITIONS]

