/** The roofs after the walls: the roof family's, and until it exists the plain one. Apart from `registry.ts`, which imports the walls. */
import type { RoofFollow } from './editor.js'
import { ROOF_FOLLOW } from './registry-roofs.js'
import { PLAIN_ROOF_FOLLOW } from './roof-follow-plain.js'

export const roofFollow: RoofFollow = (before, draft, shifts) => (ROOF_FOLLOW ?? PLAIN_ROOF_FOLLOW)(before, draft, shifts)
