/**
 * v3.55: the general rules every delivered model passes through, in order, for every house — the analyzer's run
 * applies them before compiling the scene, and an owner model is exported through the same function:
 *
 * 1. joinery modules (stage A): every window, door and rooflight states the module it is, from what the model says;
 * 2. gable frames (stage D): returns + verge board become one GABLE_FRAME plate;
 * 3. ground base (stage E): one underside plane, no gaps under what stands on the ground;
 * 4. finishes (stage C): a finish region runs to its wall's own edges, not a staircase short of them.
 *
 * Each rule leaves the model as it was where it does not apply, or where its result would not validate.
 */
import { assignJoineryModules, type CanonicalBuildingModel, type JoineryAssignment } from '@buildapp/model'
import { unifyGableFrames, type GableFrameUnification } from './gable-frames.js'
import { unifyGroundBase, type GroundBase } from './ground-base.js'
import { tidyFinishRegions, type FinishTidy } from './finish-regions.js'

export type DeliveryRulesRecord = { joinery: JoineryAssignment[]; gableFrames: GableFrameUnification[]; groundBase: GroundBase; finishes: FinishTidy[] }

export function applyDeliveryRules(model: CanonicalBuildingModel): { model: CanonicalBuildingModel; record: DeliveryRulesRecord } {
  const joinery = assignJoineryModules(model)
  const frames = unifyGableFrames(joinery.model)
  const base = unifyGroundBase(frames.model)
  const finishes = tidyFinishRegions(base.model)
  return { model: finishes.model, record: { joinery: joinery.assigned, gableFrames: frames.unified, groundBase: base.base, finishes: finishes.tidied } }
}
