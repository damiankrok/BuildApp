/** One changed roof of planes brought to a whole house: everything on it and under it goes along, or the reason it cannot. */
import type { RoofPlane, Vec2 } from '@buildapp/model'
import type { Refusal } from './editor.js'
import { reachAgain } from './carried.js'
import { carryDormers } from './dormers.js'
import { carryInserts, refitRegions, retopWalls, roofFails } from './roof-carry.js'
import { betweenLegs, refitFrames } from './roof-frames.js'
import { writeNet, type Net } from './roof-net.js'
import type { Model } from './roof-kit.js'

export type Reworked = { model: Model } | { refusal: Refusal }

/**
 * [draft] with the roof of [net] as [solved]. [before]: the whole house as it stood, to know what met what. [slid]: how far
 * each plane went along with its eave, in plan (what stands in it goes with it).
 */
export function rework(before: Model, draft: Model, net: Net, solved: readonly RoofPlane[], slid: ReadonlyMap<string, Vec2> = new Map()): Reworked {
  return settleRoofs(before, writeNet(draft, net, solved), slid)
}

/** The same for a draft whose roofs are already restated. */
export function settleRoofs(before: Model, draft: Model, slid: ReadonlyMap<string, Vec2>): Reworked {
  const dormers = carryDormers(before, draft, slid)
  if ('refusal' in dormers) return dormers
  const carried = carryInserts(before, dormers.model, slid)
  if ('refusal' in carried) return carried
  let out = retopWalls(before, carried)
  out = betweenLegs(before, refitFrames(before, out))
  out = reachAgain(before, refitRegions(before, out))
  const fails = roofFails(before, out)
  return fails ? { refusal: fails } : { model: out }
}
