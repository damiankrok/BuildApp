/** The roofs, dormers, rooflights, chimneys, terraces, balconies, columns, beams, frames, stairs and railings. */
import type { Addition, KindEditor, RoofFollow } from './editor.js'
import { CHIMNEY_ADDITION, CHIMNEY_EDITOR } from './chimneys.js'
import { DORMER_ADDITION, DORMER_EDITOR, DORMER_WINDOW_ADDITION } from './dormers.js'
import { roofFollowsWalls } from './roof-follow.js'
import { ROOFLIGHT_ADDITION, ROOFLIGHT_EDITOR } from './rooflights.js'
import { FLAT_ROOF_EDITOR, PITCHED_ROOF_EDITOR } from './roofs.js'

/** The first that takes an object has it: a dormer's front wall, cheeks and roof are the dormer. */
export const ROOF_EDITORS: KindEditor[] = [DORMER_EDITOR, ROOFLIGHT_EDITOR, CHIMNEY_EDITOR, FLAT_ROOF_EDITOR, PITCHED_ROOF_EDITOR]
export const ROOF_ADDITIONS: Addition[] = [DORMER_ADDITION, DORMER_WINDOW_ADDITION, ROOFLIGHT_ADDITION, CHIMNEY_ADDITION]
export const ROOF_FOLLOW: RoofFollow | null = roofFollowsWalls
export { roofFollowsWalls }
