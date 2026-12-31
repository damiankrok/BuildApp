/** The roofs, dormers, rooflights, chimneys, terraces, balconies, columns, beams, frames, stairs and railings. */
import type { Addition, KindEditor, RoofFollow } from './editor.js'
import { CHIMNEY_ADDITION, CHIMNEY_EDITOR } from './chimneys.js'
import { DORMER_ADDITION, DORMER_EDITOR, DORMER_WINDOW_ADDITION } from './dormers.js'
import { frameLegOf } from './frame-parts.js'
import { gableFrameOf, trimOf } from './gable-frames.js'
import { BALCONY_ADDITION, BALCONY_EDITOR, FLOOR_EDITOR, PLATFORM_ADDITION, STEPS_ADDITION, STEPS_EDITOR, TERRACE_ADDITION } from './ground.js'
import { RAILING_ADDITION, RAILING_EDITOR } from './railings.js'
import { roofFollowsWalls } from './roof-follow.js'
import { ROOFLIGHT_ADDITION, ROOFLIGHT_EDITOR } from './rooflights.js'
import { SCREEN_ADDITION, SCREEN_EDITOR } from './screens.js'
import { STAIR_EDITOR } from './stairs.js'
import { BEAM_ADDITION, BEAM_EDITOR, CANOPY_ADDITION, CANOPY_EDITOR, COLUMN_ADDITION, COLUMN_EDITOR, JOINT_EDITOR } from './structure.js'
import { PERGOLA_ADDITION, TIMBER_FRAME_ADDITION, TIMBER_FRAME_EDITOR } from './timber-frames.js'
import { FLAT_ROOF_EDITOR, PITCHED_ROOF_EDITOR } from './roofs.js'

const GABLE_FRAME_EDITOR = gableFrameOf(PITCHED_ROOF_EDITOR)

/** The first that takes an object has it: a dormer's front wall, cheeks and roof are the dormer. */
export const ROOF_EDITORS: KindEditor[] = [DORMER_EDITOR, ROOFLIGHT_EDITOR, CHIMNEY_EDITOR, FLAT_ROOF_EDITOR, PITCHED_ROOF_EDITOR, trimOf(FLAT_ROOF_EDITOR), trimOf(BEAM_EDITOR), trimOf(PITCHED_ROOF_EDITOR), frameLegOf(GABLE_FRAME_EDITOR), GABLE_FRAME_EDITOR, SCREEN_EDITOR, JOINT_EDITOR, CANOPY_EDITOR, FLOOR_EDITOR, BALCONY_EDITOR, STEPS_EDITOR, RAILING_EDITOR, TIMBER_FRAME_EDITOR, COLUMN_EDITOR, BEAM_EDITOR, STAIR_EDITOR]
export const ROOF_ADDITIONS: Addition[] = [DORMER_ADDITION, DORMER_WINDOW_ADDITION, ROOFLIGHT_ADDITION, CHIMNEY_ADDITION, TERRACE_ADDITION, BALCONY_ADDITION, PLATFORM_ADDITION, STEPS_ADDITION, RAILING_ADDITION, SCREEN_ADDITION, COLUMN_ADDITION, BEAM_ADDITION, PERGOLA_ADDITION, TIMBER_FRAME_ADDITION, CANOPY_ADDITION]
export const ROOF_FOLLOW: RoofFollow | null = roofFollowsWalls
export { roofFollowsWalls }
