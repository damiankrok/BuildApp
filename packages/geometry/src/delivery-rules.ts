/**
 * v3.55: the general rules every delivered model passes through, in order, for every house — the analyzer's run
 * applies them before compiling the scene, and an owner model is exported through the same function:
 *
 * 1. joinery modules (stage A): every window, door and rooflight states the module it is, from what the model says;
 * 2. gable frames (stage D): returns + verge board become one GABLE_FRAME plate;
 * 3. ground base (stage E): one underside plane, no gaps under what stands on the ground;
 * 4. finishes (stage C): a finish region runs to its wall's own edges, not a staircase short of them;
 * 5. finish classes (stage G): each material states what it is clad in, where the model says (`classifyFinishes`);
 * 6. chimney crowns (v3.55.3): a stated chimney gets a cap, an open flue and a pot (`assignChimneyCrowns`);
 * 7. terrace coverings (v3.55.4): decking and paving laid piece by piece (`assignTerraceCovers`);
 * 8. parapet bands (v3.55.4): a flat roof's edge band meets its parapet walls' top (`alignParapetBands`);
 * 9. stair balustrades (v3.55.8): a stair turning one way is railed on that side (`assignStairBalustrades`);
 * 10. partitions (v3.55.8): an interior wall's end a crack short of a wall face runs on to it (`closePartitionGaps`);
 * 11. near colours (v3.55.8): two finishes of one class a hair's breadth apart in colour are one (`unifyNearColours`);
 * 12. heads (v3.55.8): a storey's opening heads a few centimetres off its common head align to it (`alignOpeningHeads`);
 * 13. rooflights (v3.55.8): one product read several times takes one size, and a row one line (`unifyRooflights`).
 * 14. roof bands (1439), before the copings: a flat roof's deep edge band over an open zone is a beam (`detachRoofBands`).
 * Stage R (v3.62.0), first of all: a wing's gable stated as planes whose ridge ends on another gable's side
 * runs on into it along valleys, and the two are ONE roof — a ROOF assembly of planes (`joinRoofSystems`); the roof
 * modules are then given to it as to any pitched roof (`assignRoofAssemblies`).
 *
 * Each rule leaves the model as it was where it does not apply, or where its result would not validate.
 */
import { validateModel, beamsCoped, bandRoofOf, detachRoofBands, joinRoofSystems, alignOpeningHeads, alignParapetBands, assignParapetCopings, assignRoofAssemblies, unifyNearColours, unifyRooflights, assignChimneyCrowns, assignStairBalustrades, assignJoineryModules, assignTerraceCovers, classifyFinishes, type CanonicalBuildingModel, type FinishAssignment, type JoineryAssignment, type RoofJoinRecord, type RoofJoinRefusal } from '@buildapp/model'
import { unifyGableFrames, type GableFrameUnification } from './gable-frames.js'
import { unifyGroundBase, type GroundBase } from './ground-base.js'
import { tidyFinishRegions, mergeFinishRegions, seatFinishRegions, type FinishTidy } from './finish-regions.js'
import { closePartitionGaps, type PartitionClosure } from './partition-gaps.js'

export type DeliveryRulesRecord = { roofAssemblies: string[]; roofJoins?: { joined: RoofJoinRecord[]; refused: RoofJoinRefusal[]; grouped: string[] }; joinery: JoineryAssignment[]; gableFrames: GableFrameUnification[]; groundBase: GroundBase; finishes: FinishTidy[]; finishClasses: FinishAssignment[]; chimneyCrowns: string[]; terraceCovers: string[]; parapetBands: string[]; stairBalustrades: string[]; partitions: PartitionClosure[]; nearColours: Array<{ materialId: string; to: string }>; heads: string[]; rooflights: string[]; seated: string[]; copings: string[] }

export function applyDeliveryRules(model: CanonicalBuildingModel): { model: CanonicalBuildingModel; record: DeliveryRulesRecord } {
  // stage R: the roofs are joined first — every later rule (the finishes cut to a wall's top above all) sees the walls
  // under the roof as delivered
  const joins = joinRoofSystems(model)
  const joinery = assignJoineryModules(joins.model)
  const frames = unifyGableFrames(joinery.model)
  const base = unifyGroundBase(frames.model)
  const finishes = tidyFinishRegions(base.model)
  const seats = seatFinishRegions(mergeFinishRegions(finishes.model).model)
  const classes = classifyFinishes(seats.model)
  const crowns = assignChimneyCrowns(classes.model)
  const covers = assignTerraceCovers(crowns.model)
  const bands = alignParapetBands(covers.model)
  // 1439: a deep band over an open zone is a beam of its own, and the roof ends behind it
  const beams = detachRoofBands(bands.model)
  const copings = assignParapetCopings(beamsCoped(beams.model, beams.detached), new Set(beams.detached.map(bandRoofOf)))
  const built = assignRoofAssemblies(copings.model)
  const rails = assignStairBalustrades(built.model)
  const parts = closePartitionGaps(rails.model)
  const colours = unifyNearColours(parts.model)
  const heads = alignOpeningHeads(colours.model)
  const lights = unifyRooflights(heads.model)
  const checked = validateModel(lights.model)
  const out = checked.ok ? (checked.model ?? lights.model) : colours.model
  return { model: out, record: { roofAssemblies: built.assembled, ...(joins.joined.length > 0 || joins.refused.length > 0 || joins.grouped.length > 0 ? { roofJoins: { joined: joins.joined, refused: joins.refused, grouped: joins.grouped } } : {}), copings: copings.coped, seated: seats.seated, heads: checked.ok ? heads.aligned : [], rooflights: checked.ok ? lights.unified : [], nearColours: colours.unified, partitions: parts.closed, stairBalustrades: rails.railed, terraceCovers: covers.covered, parapetBands: bands.aligned, joinery: joinery.assigned, gableFrames: frames.unified, groundBase: base.base, finishes: finishes.tidied, finishClasses: classes.assigned, chimneyCrowns: crowns.crowned } }
}
