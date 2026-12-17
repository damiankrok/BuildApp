/**
 * The v2 analyzer, end to end (§11 passes A–N).
 *
 *  A  acquisition is upstream (the SourcePackage);          B  the atlas is the graph's frames;
 *  C  view registration: plans by chains / outer faces, renders by ridge datum, the section by its walls;
 *  D  observations: the graph plus the v2 raster readers;    E  metric evidence: the metric set plus v2 measurements;
 *  F  cross-view identity: the feature graph's relations;    G  topology: masses, recesses, returns, interior, stair, roof;
 *  H  metric solve: the readers' figures against printed ones;  I  secondary assemblies: fascias, verges, portal, balconies;
 *  J  DSL emission;  K  geometry: the sealed candidate's replay;  L  source-view verification;  M  repair;  N  quality.
 *
 * Everything here is generic. It knows drawings and buildings, and no project.
 */
import { readDrawnApex, readTopDatum } from './section-datums.js'
import { round6, stableId } from '@buildapp/source-common'
import type { SourceCoordinateFrame, SourceObservationGraph } from '@buildapp/source-observations'
import type { MetricEvidenceSet } from '@buildapp/source-metrics'
import type { Mask, Raster } from '@buildapp/source-cv'
import type { CanonicalBuildingModel } from '@buildapp/model'
import { CONVENTIONS, SOLVER_NAME, levelsFrom, registerElevationFrames } from '../solve.js'
import type { HeightBasis, LevelBasis, TopDatumCheck } from '../solve.js'
import { decideGroundClearHeight } from './section-clear-height.js'
import { finalOpeningRecord } from './opening-final.js'
import { recoverAmbiguousStorey, recoverFragmentedPlan } from './fragmented-walls.js'
import { APPROXIMATE_PLAN_ANSWERS, approximatePlan } from './approximate-plan.js'
import { extentContradiction, scaleFromPublishedExtent, scaleFromPublishedFootprint } from './published-scale.js'
import type { PublishedScaleRefusal } from './published-scale.js'
import { partialFootprint } from './partial-footprint.js'
import type { PartialFootprintRefusal } from './partial-footprint.js'
import { STOREY_RANK, groundLabelledAmong, planStoreyOf } from '../layout.js'
import type { PublishedScaleOutcome } from './published-scale.js'
import type { ClearHeightRejection } from './section-clear-height.js'
import { composeStructuralLayout } from '../structural.js'
import type { PublishedArea } from '../layout-gate.js'
import { ringBounds } from '../structural-layout.js'
import type { StructuralLayoutHypothesisSet } from '../structural-layout.js'
import { isWallStripZone, openFacesOf } from '../layout.js'
import type { PlanReading } from '../layout.js'
import type { WallThicknessReading } from '../exterior-walls.js'
import { preEmitRingChecks } from './pre-emit.js'
import type { PreEmitRingCheck } from './pre-emit.js'
import { fitPreviewProgram, previewCheckpoint, sealCandidate } from '../candidate.js'
import type { PreviewFailure, PreviewSkipped } from '../candidate.js'
import { cornerPocketSpecs } from './corner-pockets.js'
import { crossViewResiduals } from './cross-view.js'
import type { CrossViewResiduals } from './cross-view.js'
import { findPosts, PERGOLA_BEAM_ASSUMED, PERGOLA_HEIGHT_ASSUMED_M, pergolaFromPosts } from './pergola.js'
import { readCornerNotch } from './corner-recess.js'
import { balconyRect, balustradePath, behindBalustradeGroups, doorSpanCandidates, BALCONY_SLAB_ASSUMED_M, BALUSTRADE_HEIGHT_ASSUMED_M, floorLevelDoorGroups, readBalconyOutline } from './projecting-balcony.js'
import { planReconcileTolerance, refusalDiagnostics, reportWallReconciliation } from './wall-reconciliation-report.js'
import type { WallReconciliationReport } from './wall-reconciliation-report.js'
import type { OpeningFit, ReconstructionCandidate, UnresolvedCandidate, SolverStep, PrimitiveTrace } from '../candidate.js'
import { HYPOTHESIS_SET_SCHEMA, HYPOTHESIS_SET_SCHEMA_VERSION } from '../hypotheses.js'
import type { PrimitiveHypothesisSet } from '../hypotheses.js'
import { hashArtifact } from '@buildapp/source-common'
import { elevationFrameFromV2, flipZ, outerWallFaces, planFrameByOuterFaces, planFrameBySameSheet, planFrameV2, registerElevationV2, worldFrameFrom } from './frame.js'
import type { ElevationFrameV2, ElevationRegistrationV2, PlanFrameV2, WorldFrameV2 } from './frame.js'
import { scanZoneForReturns } from './recesses.js'
import type { RecessTopology, ZoneSide } from './recesses.js'
import { labelTokensOf, pointInPolygon, readInterior } from './interior.js'
import { storeyZones } from './storey-zones.js'
import { OPPOSITE_SIDE, partyFarFace, partyNearFace, partyStretch, readPartyWalls } from './party-wall.js'
import type { PartyWallRecord, PartyWallV2 } from './party-wall.js'
import type { InteriorReading, LabelToken } from './interior.js'
import { assembleStair, findTreadLadders, poolLadders } from './stair-topology.js'
import { CALLOUT_REACH_M, FIRM_CALLOUT_CONFIDENCE, GARAGE_LABEL, commonHeadReading, cornerAssemblies, openCornerBand, elevationExtent, garageMouth, gapOwnerKey, nearbyCallouts, planGaps, readWallOpenings, viewGroundRefusals, wallAppearanceExtent } from './openings-v2.js'
import { lumaOf } from './openings-v2.js'
import { DOOR_MAX_WIDTH_M, FRENCH_WINDOW_NOTE, calloutOwners, passageHead, stepOutDoors } from './opening-reading.js'
import type { CalloutOwnerGap } from './opening-reading.js'
import { decideRidgeAxis } from './ridge-axis.js'
import { recessedEntrance } from './recessed-entrance.js'
import type { OpeningReadingInput, OpeningV2, WallHost } from './openings-v2.js'
import { lowerProfile, shedLayout } from './lower-roof.js'
import { planeAt as roofPlaneAt, planeRoofLayout, rooflightPlaneKey } from './plane-roof.js'
import type { AttachedRoofForm } from './attached-roof-form.js'
import type { PlaneRoofKey, RoofEnd } from './plane-roof.js'
import { hostRoofTopAt, readAttachedRoof, readEavesOverhang, readChimneys, readPlanRooflights, readRooflights, registerSection, registerSectionByTwoAnchors, sectionStackOver, withRecognisedHalves } from './roof-details.js'
import type { PlanRooflightReading, RooflightReading, SectionFrame } from './roof-details.js'
import { readFasciaBand, readRailing, readVergeMember } from './facade.js'
import type { FacadeAssemblyHypothesis, FacadeMember } from './facade.js'
import { skyMask, solvePerspectiveCamera } from './camera.js'
import { attachedGableLayout, readAttachedRoofForm } from './attached-roof-form.js'
import { decideSideOrientation, decideSidesByOpenings, gableApexRow, gableOutline, mainTopProfile, roofTopOverBand, sameSheetSideRegistration } from './side-orientation.js'
import type { PerspectiveCameraV2 } from './camera.js'
import { emitBuilding, pitchedPlaneIds, planeRoofPlaneId } from './emit.js'
import { builtRoofUndersideAt, isValleyCut, mainRoofValleyCut, valleyCutWings } from './valley-cut.js'
import { readSlabVoids, voidOnSlab } from './slab-void.js'
import type { SlabVoid } from './slab-void.js'
import { fitStairToBoundingWalls, followStairSoffits } from './stair-fit.js'
import { ReconstructionFailure, planCounts } from '../failure.js'
import type { PlanDiagnosticsReport } from '../failure.js'
import { LAYOUT_REFUSAL_CODES, dimensionEvidenceOf, layoutRefused, layoutRejectionOf, planDiagnosticsOf, planFailureOf } from '../plan-diagnostics.js'
import { PLAN_RESOLVER_VERSION, challengeFirstReading, challengeRecord, firstReadingNeedsChallenge, resolutionRecord, resolvePlan, sourceConflictReviewFor, withdrawnRecord } from '../plan-resolution.js'
import type { PlanResolution, SourceConflictReview } from '../plan-resolution.js'
import { metricSolutionFor, readTintedCallouts } from '@buildapp/source-metrics'
import type { ResolverProgress } from '../plan-resolution.js'
import type { PlanSheet } from '../layout.js'
import { bodyCompleteness, modelCompleteness } from './body-completeness.js'
import type { SeamSplit } from '../layout.js'
import type { GateBay, PlanCell, PlanDecomposition } from '../plan-decomposition.js'
import type { BodyArea, BodyCompleteness, ModelCompleteness } from './body-completeness.js'
import type { Checkpoint, PixelRect } from '@buildapp/source-common'
import type { StructuralPassOptions } from '../structural.js'
import { rectAt } from './building.js'
import { FIT_MIN_SCORE, SIDE_MARGIN, chooseSideAssignment, columnHeights, columnSums, edgeFields, facadeOutline, fitOutline, outlineTopAt, type FacadeOutline, type FacadeSide, type OutlineFit, type OutlineMass, type OutlineRoof } from './body-registration.js'
import { buildingExtent } from '../views.js'
import { applyRoofFeatures } from './roof-feature.js'
import type { RoofFeatureCorrection, RoofFeatureOutcome } from './roof-feature.js'
import type { BandWallV2, CanopyV2, PlaneRoofV2, BuildingV2, EndCondition, MassToneV2, MassV2, PocketV2, ReturnWallV2, TerraceV2 } from './building.js'
import { buildFacadeGraph, closeBalconies, closePortalHeads, closeRailings, closeTerraces, closeVerges, alignStackedReturns, snapReturnsToBodyFaces } from './assembly-closure.js'
import type { BalconyEnd, ClosureNote } from './assembly-closure.js'
import { drawnShareOf, readTerraceExtension, terracePolygon } from './terrace.js'
import { readFinishRuns, readMassTones, readReturnTones } from './tones.js'
import { readTwinHalf } from './twin-elevation.js'
import { elevationBackground, silhouetteOverBackground } from './elevation-background.js'
import { featureGraphViolations, sealFeatureGraph } from './graph.js'
import type { ArchitecturalEvidenceGraph, FeatureFamily, FeatureGraphDraft, ProvenanceStatus, SolvedFeature, SourceSighting, ViewFamily } from './graph.js'
import { ledgerViolations, sealLedger } from './ledger.js'
import type { EvidenceConsumptionLedger, EvidenceConsumptionRecord } from './ledger.js'
import { qualityLevelOf, sealQualityReport } from './quality.js'
import { createSolverRecorder, emptySolverRecord, viewFamilyOf } from './solver-recorder.js'
import { readHouseStair } from './house-stair.js'
import type { FeatureQualityReport } from './quality.js'
import { repairFromResiduals, verifyAgainstViews } from './verify.js'
import type { RepairTrace, SourceViewResidual } from './verify.js'
import { dominantTone, lumaAt, neutralBands, topNeutralInkRow } from './scan.js'
import { ridgeForUnmeasuredAxis, levelDatumsAbovePublishedHeight, printedTerrainOf, topDatumBelowPublishedHeight } from './roof-datum.js'
import { viewAudit } from './view-audit.js'
import { measureOpeningOnView, scanFacadeOpenings } from './facade-openings.js'
import type { FacadeBand, FacadeView, FacadeOpeningReading, FacadeOpeningRejection } from './facade-openings.js'
import type { MeasuredOpening } from './facade-alignment.js'
import { alignFacades, applyOpeningCorrections } from './facade-alignment.js'
import type { FacadeAlignmentReport } from './facade-alignment.js'
import type { ViewAuditRecord } from './view-audit.js'
import { adjudicateThinBody, bodyDrawnInZone, thinBodies } from './thin-body.js'
import type { ThinBodyRecord, ZoneBodyTrace } from './thin-body.js'
import { ringCollisions } from './ring-collision.js'
import type { RingCollisionDiagnostic } from './ring-collision.js'
import type { ApproximateRidge } from './roof-datum.js'

// 2.2.0 (005A): a plan the first reading refuses is re-read by the plan
// resolver before the run stops (PLAN_RESOLVER_VERSION names its readings).
// Accepted houses are read exactly as before.

// 2.6.0 (N7-FIX-01): a thin body's far wall is read with the openings the drawing explains (glazing drawn across a gap,
// or a chain measuring it); an elevation corroborates a body only by drawing its outline; frames take the thickness of
// the wall that hosts them; a body drawn in a zone the decomposition left open is named. Houses with no thin body are
// read exactly as before.

// 2.7.0 (N7-COUNCIL-FIX-02): the exterior wall is read off the outer faces (not the median of every band), a body whose
// own faces agree on another wall is built with it, layout and emission gate with that one thickness; the wall
// reconciliation never narrows a ring below its own two walls; every ring rectangle is checked before emission, and a
// storey refused over a sound one leaves the storeys below it standing.

// 2.8.0 (N7-COUNCIL-FIX-03): a garage set back from the house's face keeps the corner pier the grid's thinning hid, a
// gate wider than a door between jambs, with two side walls and a back wall round a car's depth, is a garage's gate,
// a built rectangle never crosses a facade carried on through the building, a body the storeys above stop short of on
// a wall is two bodies; every walled area of the base plan is weighed against the model's bodies, and a drawn body the
// model does not build makes the run a partial preview, named with its cause.

// 2.9.0 (N7-FIX-04): a body set back less than a grid cell from another's face is built to its own face (the faces the
// grid thinned away are kept beside it, and the chains place them); a chain whose ticks land on two lines states their
// span before one that ends off them; a pocket the fill reached through its gate and on into the open strip before it
// is the garage alone; a layout holding an unresolved BLOCKING reason gives a partial preview, the model kept;
// completeness is reported in four parts and one verdict, with the plan's own walls weighed against the model.
// 2.10.0 (N8-01): a strip narrower than a body that only line work boxes in before a set-back wing is ground; a facade
// face at a corner block is weighed against the plan's wall band; the ridge vote and a wing's top skip the main span's
// end a wing stands against; a wing reaching the main ridge over an attic storey carries a gable of its own, its eaves
// below the main eaves, run into the main slope along two valleys; its plan's rooflights are cut in its own planes.
// 2.11.0 (N8-02A): a plan's extent keeps the walls joined to its chained walls at corners, tees or as end walls broken
// by openings (not an eaves outline running past them); an upper plan placed with its outer-wall frame on the outer
// faces of a body below is preferred over a fit onto inner walls unless that fit shares twice the wall, and is weighed
// only against other placements that lay the frame on a body.
// 2.12.0 (N8-02B): where two bodies meet, the plan's band across the contact is read: one band thinner than both walls
// is one wall of the drawn thickness, on the band, built once by the body on whose side it lies, the other body building
// none over the shared stretch and running its walls across to the band; two bands, or one as thick as both walls,
// stay two walls; the shared wall's doorways are read on the band at its own thickness.
// 2.13.0 (N8-03A): where two bodies meet and the plan draws no wall at all across the contact, its walls across drawn at
// both ends, the contact is open: neither body builds a wall there, the rooms either side are one room, and the gaps on
// it are no openings; a partition that stops a door's width short of the outer wall keeps its door where the swing is
// drawn; an overhead door's tracks are read in grey line ink only (a red dimension across one is not its length).
// 2.14.0 (N8-03B): an opening to the floor on the ground storey, wider than one door, with a leaf drawn in it shorter
// than the gap — at one jamb beside a fixed light, or at both jambs meeting — is a door that opens (a terrace door), its
// fill the leaves and light the plan draws (`drawnLeaves`); the leaf length is searched about a pivot at the wall's face
// or inside its thickness. One opening stays one opening: the panes divide it, they do not multiply it.
// 2.15.0 (N8-03C): a main gable a wing's roof runs into along valleys is stated as its planes, the slope under the wing
// cut back to the wing's valleys (two creases VALLEY between the main plane and the wing's planes; where the valleys
// meet on the main ridge the slope is two planes); the walls it caps die into those planes, a wall under the cut into
// the wing's; a doorway in a shared wall the main slope was too low for is decided against the roof as built.
// 2.16.0 (N8-03D1): a storey's plan may draw a void in its floor (a uniform mid-grey fill, solid, not hatched, distinct
// from the floor tone): it is read as its traced outline and cut from that storey's slab beside the stair hole; a patch
// that is small, narrow, striped, light, overlapping the stair hole or with nothing below it is refused and named
// 2.17.0 (N8-03D2): partitions and doors: a door's leaf may be drawn shorter than its gap (arc and leaf both read); a
// door may stand between a partition's end and a block's side, at either end of a partition, or between the faces of
// two parallel partitions whose ends meet; the jambs of one door pair by their drawn bands, not a rounding bucket, the
// furthest-reaching piece being the near jamb; a room number is an upright reading only; the openings the storey's
// slab is cut with (stair hole, voids — the same polygons) are no room's floor, and a room surrounding one has it as a
// hole (model schema 1.7.0)
// 2.18.0 (LINK-F1): the base plan has one scale for both axes unless its anchors prove the sheet stretched beyond their
// pixel uncertainty, and the bodies' chain ladders (layout 1.3.0) bend only for printed statements that agree with the
// longer ones to within their pixel uncertainty, so the bodies and the linear plan frame the walls, gaps, openings,
// stairs and partitions are mapped through agree to within that uncertainty; the ladders' anchors, pinned and rejected
// with their residuals, are a registration step
// 2.19.0 (LINK-F1B): one invertible plan map — the base plan's walls, gaps, openings, stairs, blocks and the storeys
// aligned onto it go through the same chain ladders as the bodies (strictly rising, inverted for pixel lookups, the
// sheet's scale beyond the outer lines); the symbol readers (tracks, door leaves and arcs, glazing) work on the
// raster's own pixel grid about the wall band the plan draws beside the gap, so the map's sub-pixel phase and local
// scale no longer change a family; a party wall's contact allows the pixel uncertainty of the anchors pinning its line;
// outer-wall ink beyond a modelled face is not read as a partition; slabs end on the face of the wall that carries them
// 2.20.0 (LINK-F1C): on a wall that runs between the faces of the walls it abuts, an opening the plan draws up to such
// a face keeps a stated 5 cm jamb there (the model needs wall on both sides of an opening; a sub-millimetre sliver put
// its reveal into the other wall's face). The compiler, unversioned, also changed in this stage: a wall top over a
// valley crossing its thickness takes the lowest underside across the wall; roof cut lines closer than 0.1 mm are one
// 2.26.0 (EXTERIOR-COMPLETE E9, Bakopy): trees behind a roof are background to the profile walks (`elevation-background`)
// and a top must run solid 0.3 m; a render whose straight-edge outline fits no span is measured again against the sky and
// the vegetation; an attached body whose top is level at the main ridge, within the main roof's width at an end of its
// ridge, is under the main roof run on (`UNDER_MAIN`); an opening's elevation reading has its sill below the storey's wall
// head; a wide low body is a vehicle door only in a garage's wall or with an opaque face; the one single-storey attached
// body whose floor fits the one listed garage is that garage where no room number was read
// 2.27.0 (EXTERIOR-COMPLETE, Bakopy and Zefiranty): a chain printed inside the house more than CHAIN_REACH_M off a thin
// band's length measures what stands on its own line, not the band (`thin-body`); a false strip that is the only reading
// the drawing holds is NOT_A_BODY, named and not built; a hip the page specifies takes the approximate ridge a gable
// would (`roof-datum`, half its shorter span); rooflights read against a gable's slopes are re-homed in the hipped
// layout's planes (`rooflightPlaneKey`) instead of holding the roof a gable
// 2.28.0 (EXTERIOR-COMPLETE E13): the registered views overturn the layout's ridge axis where one measures an eaves side
// the layout's axis would show as a gable end (`ridge-axis.ts`); above the ground storey a window to the floor
// wider than one leaf is a French window unless a balcony or a lower body's flat roof stands in front of it, and a window
// an elevation read behind a balustrade in front of a balcony is its door (`stepOutDoors`); a callout width tied on score
// is broken by the plan gap; a split level on the section (two upper floor marks within 1.2 m, the higher on a slab) is
// one storey, the main body's floor printed nearer the ridge, and neither is the eaves (`levelsFrom`); a roof the
// specification states hipped stays hipped over a rooflight read across a hip line, which is named and not built; the
// mark below the ridge over a slab is a floor only where the plans show a storey on it (a ceiling slab is the walls'
// head); a printed eaves mark the section's roof lines put at the eaves' lip is not the walls' head; the terrain
// is the ground mark the published building height is measured from (`printedTerrainOf`); an elevation extent the
// printed height refutes places neither end of the opening; a passage's head is no lower than the openings behind it
// 2.29.0 (v3.45): a room number the recogniser read supersedes the template's readings of its ink and is not held to
// the sheet's text height (`labelTokensOf`); a region holding two published numbers takes neither; a ground-storey
// opening at least vehicle-wide to the floor in a garage room's wall is a garage door in any body; where no view, fit
// or layout decides the ridge axis, a roof falling four ways at one pitch has its ridge along the longer side, and a
// convention is named (`ridge-axis.ts`); a door leaf drawn up to a sidelight's width short of its gap is the gap's own
// leaf (`doorLeafFound`); the bounded reconciliation reads no opening height on a view whose opening heights were
// refused, and never lifts a door's sill off its floor (`verify.ts`)
// 2.30.0 (v3.46): a view's heights are re-anchored on the main roof's own line — the lowest band of the top residuals
// holding a fair share of the columns, since whatever stands behind or on a roof only raises the top a walk from the sky
// finds (`topLineOffset`); a view whose vertical registration was refused is read only through that anchor, and gives no
// reading without it (a refused registration is evidence of neither a flat nor a pitched roof); an attached roof whose
// views see a pitched top they cannot settle is built by convention with that observation kept as an unresolved `form`
// 2.31.0 (v3.46): one callout, one opening — every printed callout of a storey belongs to the nearest gap it fits on any
// wall (`calloutOwners`), and a gap takes only its own: a gap whose ring is unread no longer borrows its twin's, and a
// ring by a corner no longer sizes a gap on each wall
// 2.32.0 (v3.51, C1/C2): each storey property carries its own authority (a printed elevation, a height derived from two
// printed datums, a convention named as one) and an amended value restates its own; the section's ground-storey clear
// height, bound by its line and ends, sets the slab band and the partitions under it (`section-clear-height.ts`); one
// admission policy for every later correction of an opening's heights (`opening-correction.ts`); typed meanings where
// notes and prose prefixes used to decide (French window, callout alternative roles); each opening's feature is closed
// from the final decision and what the program applied (`opening-final.ts`)
// 2.33.0 (v3.51, ANY-LINK): a plan that states no scale may take one, as an approximation named as such, from the
// building's two published dimensions or its published footprint (`published-scale.ts`), never where the drawing's own
// statements conflict; a stated pitch with no kind and no rise is a gable by a named convention; a single-storey
// house's ridge may be approximated from its storey's walls
// 2.34.0 (v3.51, ANY-LINK-3): when no reading of the whole plan holds, a first reading refused only for covering less
// than the published footprint is kept as a partial preview if the drawing states its scale, its bodies are the
// sheet's walls and it shows the open parts that explain the shortfall (`partial-footprint.ts`); a main body emitted
// as an opened ring counts as the main body when a refused object is cut out of the preview; a reading that stands on
// a scale nothing on the drawing confirmed, with the published building's proportions at another size, gives way to
// the scale the page's two published dimensions set (`extentContradiction`), or is kept with the contradiction named
// 2.35.0 (v3.53.3): a room inside the box that the box's reading walked into through the room's own named opening is
// built by a second reading with that opening shut (`rereadEnclosedRooms`, boundary evidence 1.3.0), so a house is not
// cut into a body and an annexe beside a lost corner; a printed opening callout agrees with a gap that jamb ink narrowed
// 2.36.0 (v3.53.4): what one roof covers is read apart from where the walls divide the plan. A single-storey plan's
// closed eaves line (`eave-outline.ts` 1.1.0) cuts its bodies (`bodiesUnderTheEaves`): the largest rectangle under it is
// the main body, what it encloses past that a wing under the same eaves, with the roof of the rectangle the eaves
// enclose through the main body (hipped beside a hipped main roof, a valley-joined gable beside a gabled one) and any
// unwalled end of it a porch under that roof on the post the plan draws. A view down the main ridge that shows one
// level top over the main body and over a body each side of it reads a roof crossing the main one (`readTopWithMain`),
// built as one roof over both. A hip the publisher states is overturned only by every view that reads its ends
// 2.37.0 (v3.53.5): a common roof beside a roof of its own. The eaves line (`eave-outline.ts` 1.2.0) may outline PART
// of the house: a body wholly beyond the roofed footprint keeps the walls' cut and whatever its own roof evidence says
// (`RoofExtent.beyond`; where the eaves are drawn through it, its roof lies below them), instead of unreading the
// outline for the bodies it does enclose. The reader no longer drops a long eaves line for clutter beside it, takes a
// pergola's rafters for none of it, follows the eaves through a lower body, and takes the footprint in to walls, not to
// a pier's face. A line cut for a roof is not a wall: between two bodies under one read roof, too little wall drawn is
// no wall (`party-wall.ts`), and a stretch of a shared wall the plan does not draw, wider than two door leaves and
// without a leaf, is open to the ceiling instead of a door under a lintel (`PARTY_GAP_NOT_A_DOOR_M`).
// 2.38.0 (v3.53.6): rooms are the storey's, not the roof bodies'. Bodies the plan draws no wall between, or only a wall
// with a stretch left out, are one zone (`storey-zones.ts`), read once on one floor (`readInterior`, `domain`), so a
// partition, a door or a room crossing the line the roof was cut on is read whole; a wall shared along part of a side
// moves the floor's edge along that part only; a corner recess (a porch, a covered terrace) is no room's floor. Two
// rectangles with no wall drawn between them that differ by less than a body is wide are one walled room
// (`joinOpenSeams`), and the side of such a joined body that stops short of its drawn wall is taken to that wall's
// outer face (`toDrawnWall`; a body the grid cut on a wall's inner face stays where 005Q's wall strip names it). A
// wall crossing a contact is no wall on it, and a flush facade drawn through a contact's end, as wall or window, is
// the wall across (`party-wall.ts`). Doors read only where the plan draws their swing (`swingArcInDoorway`: the arc a
// line over four fifths of its length, a leaf beside it that closes the doorway, the doorway clear): between two
// corners, against the wall across a partition's line, between two jamb nibs; a wall the floor's edge cuts short is
// read by its drawn length.
// 2.39.0 (v3.53.8): a door between the end of a wall stopping on a cell's edge and a pier too short for a band shuts
// that edge for the fill, when a wall the band reader found is one jamb and a callout of the door's width stands at it
// (`doorwayBetweenJambs`), so a vestibule behind its front door is no longer ground. Among BUILT tilings nearly as large
// as the largest, the one whose seams carry more drawn wall is taken (`TILE_NEAR_TIE`). A line between two bodies cut
// through one enclosed space — built on both sides, no wall drawn on most of it — is no wall (`seamOpenShare`, as under
// one roof). On the top storey a partition running into an attached body under a roof of its own is cut at that body's
// face: under a flat slab it rises to the soffit, under the body's pitched roof it dies into those planes.
// 2.40.0 (v3.53.9): a part of the house beyond the long-band box whose front is piers and wide openings comes back as a
// bay when its side walls are chains of collinear bands — a house wall running through the box's edge, or broken
// there by an opening the drawing itself shuts — and the drawing shuts its mouth (`baysOf`, `chainedReading`); only
// where the box stands with nothing the outline reading adds, and a garage the gate rule recognises keeps its barriers.
/** v3.53.4: a roof crossing the main one is as wide as the main roof's span; the bodies it stands on span that, within this (m). */
export const CROSS_ROOF_SPAN_SLACK_M = 0.35
/**
 * v3.53.5: a gap in the one wall between two bodies wider than this, with no door leaf drawn in it, is the wall not
 * standing there rather than a doorway: two leaves of the widest door a plan draws (`DOOR_MAX_WIDTH_M`).
 */
export const PARTY_GAP_NOT_A_DOOR_M = 2 * DOOR_MAX_WIDTH_M
// 2.41.0 (v3.53.10): an overall dimension line's last segment that is exactly the thickness of the wall its end tick stands
// on — the tick on the wall's outer face, a witness line across its inner face — is kept (KEPT_WALL_FACE), on that side's
// own evidence (a long wall band with its outer face at the tick, meeting a wall of the other orientation at a corner).
// Before, it was trimmed as an unread stub and the frame stopped on the inner face, losing the whole wall on that side.
// 2.42.0 (v3.53.11): where a fully read exterior overall chain spans most of the wall witness and the witness runs on
// past one of its end ticks by more than two walls (a logo under the plan, driveway walls past a garage gate), the ink
// beyond is not this building: the witness is cut back to the stated span, the other axis's chains are judged again,
// and the frame is the read chain on its axis and an exterior chain's ticks on the other, each side snapped outward to
// the outer face of a long wall band its tick falls in (`statedFrameOverWitness`).
// 2.43.0 (v3.53.13): the plan resolver keeps a STRONG metric scale against a far weaker rival hypothesis (resolver 1.6.0).
// 2.44.0 (v3.54.3): two changes that reach a result only on the consultant's path, named here so a result says which
// solver made it: (a) under a CONSULTANT_VALIDATED registration the world-frame ladder's first chain statement must agree
// with that independent scale (`layout.ts` `axisLadder`, since v3.54.2 candidate 3, then unversioned); (b) roof features a
// validated correction names are built into the building (`roof-feature.ts`). Without consulted evidence and without
// corrections the geometry is the 2.43.0 geometry; the model hash is compared apart from this version (the candidate's).
// 2.45.0 (v3.54.4): a level mark above the published building height is not used (`levelDatumsAbovePublishedHeight`): a
// section mark misread ten metres too high no longer becomes a storey. Without a published height nothing changes.
// 2.46.0 (B1): a plan every strict reading refuses is delivered as a labelled APPROXIMATION (`approximate-plan.ts`) instead
// of a refusal; the published footprint that set an approximate scale is named the scale's source, not its check; a
// basement does not become the ground floor (±0,00 between them); an upper storey whose plan cannot be placed is taken
// up through the tallest body (approximate); a roof keeps an approximate, labelled datum without a printed knee wall or
// building height; the rescue readings in `fragmented-walls.ts` no longer accept by the catalogue area; interior doors
// are stated INTERIOR with the rooms they join.
// 2.47.0 (B2, merged over B1's 2.46.0): elevations no datum registered are fitted by pixel proportion onto the body's outline as built
// (`body-registration.ts`, views of kind BODY_OUTLINE, the unlabelled sides placed by the better fit); an attached body
// standing behind another and no taller than its walls' head no longer hides it on a view; a gable frame is read at the
// ends of a ridge along either axis, and only where the plan draws its returns.
// 2.48.0: independent elevation tones and lower roofs from the fascia drawn against a taller body.
export const SOLVER_V2_VERSION = '2.48.0' as const

/** 005L: two pieces of one storey's footprint nearer than a room's narrowest span (`minBodySpanM`, never under 1 m) meet. */
const PIECES_MEET_M = 1
/** 005L: an outer-face plan frame refines the layout's registration only within the agreement its own two axes need. */
const PLAN_FRAME_SCALE_AGREEMENT = 0.03
/** N8-03A: the shortest stretch two rooms must meet an open contact over, side by side, to be read as one room. */
const OPEN_JOIN_MIN_M = 0.5

export type ReconstructionV2Options = {
  label: string
  slug: string
  sourcePackageId: string
  sourcePackageHash: string
  graph: SourceObservationGraph
  metrics: MetricEvidenceSet
  raster: (frame: SourceCoordinateFrame) => Raster | undefined
  publishedAreas?: readonly PublishedArea[]
  publishedRooms?: ReadonlyArray<{ storey: string; index: number; label: string; area: number }>
  /** B2: every roof pitch the page's roof line prints, in order (`statedRoofPitches`): a second one is a lower roof's. */
  statedRoofPitchesDeg?: readonly number[]
  frameFilter?: (frame: SourceCoordinateFrame) => boolean
  /** Diagnostic lines from the readers, for a developer watching a run; never part of the result. */
  debug?: (message: string) => void
  /** 005Y-N1: diagnostics only (FEATURE_DEBUG): candidate features and why each was kept or dropped. Write-only: the model is the same with it and without. */
  /** N7-P2, diagnostics only: each facade band's foreign mask, for overlays. Never part of a result. */
  facadeMaskSink?: (frameId: string, mask: Uint8Array, closed: Uint8Array, box: { c0: number; r0: number; W: number; H: number }) => void
  /**
   * N7-P2R, RESEARCH ONLY (never set in production): reproduce a misreading where segmentation makes it — a body's
   * extent narrowed right after the bodies are read — and optionally switch the thin-body adjudication off, so a real
   * program can be taken through misreading → refusal → diagnosis → recovery.
   */
  diagnostics?: { narrowMass?: { id: string; side: 'FRONT' | 'EAST' | 'REAR' | 'WEST'; keepM: number }; skipThinBodies?: boolean; skipBodyRegistration?: boolean }
  featureTrace?: (record: Record<string, unknown>) => void
  /** The model's id; defaults to `m-auto-v2-<slug>`. Two sealed candidates of one project side by side need two. */
  modelId?: string
  /**
   * v3.54.3: secondary roof features a validated correction names (`roof-feature.ts`), added to the building this run
   * reads before it is emitted. Each is built by the model's own dormer rule or refused with a typed reason
   * (`ReconstructionV2Result.roofFeatures`). Absent or empty: the run is exactly the run without it.
   */
  roofFeatures?: readonly RoofFeatureCorrection[]
  /**
   * v3.54.3: sides of a plan sheet a validated correction classified as closed by a glazed wall (CLASSIFY_BOUNDARY).
   * The plan's envelope may close there where the drawing's own dimension ticks and side walls also say so
   * (`plan-decomposition.ts` `glazedEndClosure`). Absent or empty: the run is exactly the run without it.
   */
  glazedEnds?: ReadonlyArray<{ frameId: string; side: 'TOP' | 'BOTTOM' | 'LEFT' | 'RIGHT' }>
  /**
   * Told when the solver enters each of its phases, for a caller reporting
   * progress. The solver is synchronous; this is a notification, and nothing
   * it does can reach the result.
   */
  onPhase?: (phase: ReconstructionV2Phase) => void
  /**
   * Told what each step of the solver established, as counts: the trace a
   * failure screen and a diagnostics bundle are built from. Deterministic;
   * nothing it receives can reach the result.
   */
  trace?: (event: SolverTraceEvent) => void
  /** Told as the plan resolver weighs each reading, when it runs. Nothing it does reaches the result. */
  resolverProgress?: ResolverProgress
  /**
   * B1: when every strict reading of the plan stops, deliver an APPROXIMATE reading (`approximate-plan.ts`) instead of
   * refusing the house. ON by default (the OWNER's direction: a recognisable house over a refusal); OFF restores the
   * strict refusal, for a caller that must not build on an unconfirmed reading.
   */
  approximatePlan?: 'ON' | 'OFF'
  /** Told inside the solver's longer loops (plan copies, perspective cameras), for progress and cancellation. Write-only. */
  checkpoint?: Checkpoint
  /** 005K, experimental: the boundary's drawn-gap rule (`PlanDecompositionOptions.drawnGapRule`). OFF unless asked for; the product never asks. */
  drawnGapRule?: 'OFF' | 'ON'
  /**
   * v3.54.12, experimental: an elevation whose silhouette misses the terrain datum by more than 0.3 m under one scale
   * gets a separate vertical scale from the ridge and terrain datums (bounded to 15 %). For redrawn elevations whose
   * proportions differ from the published picture. OFF unless asked for; the product never asks.
   */
  elevationVerticalFromDatums?: boolean
  /**
   * v3.54.12, experimental: finish regions are read on upper-storey recessed walls too (a gable's cladding behind its
   * frame); before, only the ground storey's. OFF unless asked for; the product never asks.
   */
  upperStoreyFinishes?: boolean
}

/** One step of the solver, as the service's trace records it. */
export type SolverTraceEvent = {
  phase: ReconstructionV2Phase
  substage: string
  status: 'PASSED' | 'DEGRADED' | 'FAILED'
  counts: Record<string, number | string | boolean>
  reasonCode?: string
  detail?: string
}

/** The solver's phases, in the order it runs them. */
export type ReconstructionV2Phase = 'REGISTRATION' | 'TOPOLOGY' | 'METRICS' | 'MODEL'

export type ReconstructionV2Result = {
  layout: StructuralLayoutHypothesisSet
  building: BuildingV2
  /** v3.54.3: what became of each roof-feature correction handed in (`ReconstructionV2Options.roofFeatures`). */
  roofFeatures?: RoofFeatureOutcome[]
  candidate: ReconstructionCandidate
  model: CanonicalBuildingModel
  hypotheses: PrimitiveHypothesisSet
  featureGraph: ArchitecturalEvidenceGraph
  ledger: EvidenceConsumptionLedger
  quality: FeatureQualityReport
  residuals: SourceViewResidual[]
  repair: RepairTrace
  registrations: { plans: PlanFrameV2[]; elevations: ElevationRegistrationV2[]; section?: { frameId: string; mpp: number; originCol: number; zeroRow: number }; cameras: Array<{ frameId: string; solved: boolean; residualPx?: number; why: string; camera?: PerspectiveCameraV2 }> }
  world: WorldFrameV2
  steps: SolverStep[]
  unresolved: UnresolvedCandidate[]
  violations: { graph: string[]; ledger: string[] }
  /** Every decision the assembly closure took, with its reason. */
  closure: ClosureNote[]
  /** The plan decomposition, in the plans' own pixels: what the overlays and a diagnostics bundle are drawn from. */
  planDiagnostics: PlanDiagnosticsReport
  /** Every opening the model could not take as the drawings print it: shrunk, lowered, or not built, with why. */
  openingFits: OpeningFit[]
  /** 005T-N3: the main roof's ridge was not printed and was taken approximately (`roof-datum.ts`); absent otherwise. */
  roofDatum?: ApproximateRidge
  /** 005Y-N7 (B): how the model agrees with each registered view, per kind of check. */
  crossViewResiduals: CrossViewResiduals
  /** 005Y-N7 (A): walls the model refused as overlapping and what was done; absent when none overlapped. */
  wallReconciliation?: WallReconciliationReport
  /**
   * N7-P1: the model is the last valid one before a later object failed, not the whole house: what failed, what was
   * left out with it, and the base checkpoint the preview keeps. Absent when every command the solver emitted is built.
   */
  partialPreview?: PartialPreviewReport
  /** N7-P2 (C, D): the openings each registered elevation draws against the plan's, the differences and the corrections. */
  facadeAlignment: FacadeAlignmentReport
  /** N7-P2 (A): every elevation and perspective frame: whether and how it was registered and read, or why not. */
  viewAudit: ViewAuditRecord[]
  /** N7-P2R: every attached body read narrower than its own two walls: what the source says it is, and what was built. */
  thinBodies: ThinBodyRecord[]
  /** N8-02B: every contact between two bodies on a storey: the band the plan draws across it, and one wall or two. */
  partyWalls: PartyWallRecord[]
  /** N7-FIX-01: bodies the plan draws in a zone the decomposition left open, that no mass was made of — named, not built. */
  zoneBodies: ZoneBodyTrace[]
  /**
   * N7-COUNCIL-FIX-02 (B-1/B-2): the exterior wall thickness the layout gated with and the emitter built with — the
   * house's and every body's that differs — with where each came from (`EXTERIOR_FACE_BANDS`, or an estimate said so).
   */
  wallThickness: { houseM: number; house: WallThicknessReading | null; bodies: Array<{ massId: string; reading: WallThicknessReading; applied: boolean; why?: string }> }
  /**
   * N7-COUNCIL-FIX-02 (D-2/C-4/B-3): every ring rectangle the emitter built that is not simply wide enough for two of
   * its walls — what it was taken for (thin walls, a shared wall, a portico, a source conflict, too little evidence).
   */
  preEmitRings: PreEmitRingCheck[]
  /**
   * N7-P2R: the openings counted where they come from — read on the plans (facade gaps and doorways between bodies),
   * found on the registered elevations by the plan-free scan alone, built in the model (interior doors included), and
   * left out by a partial preview.
   */
  openingCounts: { plan: number; elevationIndependent: number; model: number; skippedByPartialPreview: number }
  /**
   * N7-P1: the storey heights were read from a section, or are a convention taken for viewing only. v3.51 (C1a):
   * `measured` holds only when EVERY storey's height is the gap between two printed datums; a section printing ±0,00
   * and the ridge alone leaves the storey a convention, and that storey is named in `assumedStoreys`.
   */
  heights: { measured: boolean; assumedStoreyHeightM?: number; assumedStoreys?: Array<{ storeyIndex: number; heightM: number; basis: 'CONVENTION' | 'REPEATED_BELOW' }> }
  /** N7-COUNCIL-FIX-03 (§4): every walled area of the base plan against the bodies the model stands on it. */
  bodyCompleteness?: BodyCompleteness
  /**
   * N7-COUNCIL-FIX-03 (§2/§3): the corrections that kept a drawn body — bodies cut on the wall the storeys above stop at,
   * and every pocket walled on three sides with a wide mouth, shut as a garage's gate or left open with what was missing.
   */
  bodyRecovery: { seamSplits: SeamSplit[]; gateBays: GateBay[] }
  /** N7-FIX-04: completeness kept apart — the accepted decomposition, what is unresolved, the conflicts, the model. */
  modelCompleteness: ModelCompleteness
}

/** N7-P1: what a partial 3D preview is built from, and what it is not. */
export type PartialPreviewReport = {
  outcome: 'PARTIAL_3D_PREVIEW'
  /** CHECKPOINT: everything but the refused objects; MINIMAL_BASE: the main body's floors and walls alone. */
  basis: 'CHECKPOINT' | 'MINIMAL_BASE'
  /** Every refusal in the order it happened; the first is the one the run met. */
  failures: PreviewFailure[]
  /** Every command of the emitted program the preview does not build, with why. */
  skipped: PreviewSkipped[]
  /** The base: the program's prefix up to the main body's last floor or walls, and the hash of the model it builds. */
  checkpoint?: { commands: number; modelSha256: string; wallRings: string[]; slabs: string[] }
  /** N7-FIX-01: every ring refused for its own walls overlapping, with the way back to the reading that made it. */
  ringCollisions?: RingCollisionDiagnostic[]
  /** N7-COUNCIL-FIX-03 (§4): bodies the plan draws walled that no body of the model stands on, with the cause. */
  missingBodies?: BodyArea[]
  /** N7-FIX-04: BLOCKING reasons the chosen layout's gate holds and nothing resolved; the model built from it is kept. */
  layoutBlocking?: Array<{ code: string; what: string; why: string }>
}


/** 005Y: the roof's details (rooflights on the renders, eaves on the section), as the progress shows them. */
const ROOF_DETAILS_SUBPHASE = { id: 'ROOF_DETAILS', label: 'reading the roof details' }
/** 005Y: an elevation whose registered ground lands farther than this from the terrain does not decide a roof's ends. */
const ROOF_END_VIEW_MAX_GROUND_ERROR_M = 0.3
/** EXTERIOR-COMPLETE: a body's floor inside its walls within this share of the listed garage's area is that garage. */
export const GARAGE_BODY_AREA_TOLERANCE = 0.1

/** 005Y: how far an end's outline may stray from a hip's line (as a share of its rise to the ridge, and of the pitch's slope) to be read as one. */
const ROOF_END_SLOPE_TOLERANCE = 0.15

export function reconstructV2(options: ReconstructionV2Options): ReconstructionV2Result {
  const { graph } = options
  // Replaced only when the plan resolver re-read the base plan at another scale (005A).
  let metrics = options.metrics
  // v3.54.4: a level mark above the published building height is not a height of this building (`roof-datum.ts`)
  const overHeight = levelDatumsAbovePublishedHeight(metrics.evidence.filter((e) => e.kind === 'LEVEL_DATUM'), options.publishedAreas ?? [])
  if (overHeight) {
    const refusedIds = new Set(overHeight.refused.map((e) => e.id))
    metrics = { ...metrics, evidence: metrics.evidence.filter((e) => !refusedIds.has(e.id)) }
  }
  options.onPhase?.('REGISTRATION')
  const keep = options.frameFilter
  const ctx = emptySolverRecord()
  const recorder = createSolverRecorder(ctx)
  const { step, record, sighting, feature, amend, relate } = recorder
  const gap: typeof recorder.gap = (g) => {
    options.debug?.(`gap: ${g.what}: ${g.reason}`)
    return recorder.gap(g)
  }
  const frameById = new Map(graph.coordinateFrames.map((f) => [f.id, f]))
  if (overHeight) {
    const marks = overHeight.refused.map((e) => `+${e.value.toFixed(2)}`).join(', ')
    gap({ what: `the level mark${overHeight.refused.length > 1 ? 's' : ''} ${marks}`, reason: `above the published building height ${overHeight.heightM} m, which is measured from the terrain: not a height of this building (a misread mark); not used`, status: 'REFUSED', observationIds: [], evidenceIds: overHeight.refused.map((e) => e.id) })
    step({ stage: 'levels', what: 'level marks above the published building height refused', method: 'DIRECT', detail: `${marks} against ${overHeight.heightM} m`, inputs: overHeight.refused.length, outputs: 0 })
  }


  // ---------------------------------------------------------------------------
  // A/B/C. composition (03R), world frame, registrations
  // ---------------------------------------------------------------------------
  const sectionFrame = graph.coordinateFrames.find((f) => f.roles.projection === 'ORTHOGRAPHIC_SECTION' && (keep ? keep(f) : true))
  // SHAPE-LIVE-01: the section's drawing says whether its highest datum read is the top of the building
  const sectionRaster = sectionFrame ? options.raster(sectionFrame) : undefined
  // EXTERIOR-COMPLETE: or the published building height says so, and the drawing agrees (`roof-datum.ts`)
  // E13: of the marks below ±0,00, the one the published building height is measured from (`printedTerrainOf`)
  const printedTerrain = printedTerrainOf(metrics.evidence.filter((e) => e.kind === 'LEVEL_DATUM'), options.publishedAreas ?? [])
  const printedTerrainY = printedTerrain?.value
  if (printedTerrain?.why.startsWith('the published')) step({ stage: 'levels', what: 'the printed terrain, of the marks below ±0,00', method: 'DISCRETE_SELECTION', detail: printedTerrain.why, inputs: 2, outputs: 1 })
  const topCheck: TopDatumCheck | undefined = sectionRaster
    ? (datums) => {
        const drawn = readTopDatum(sectionRaster, datums)
        if (!drawn || drawn.belowDrawnRoof) return drawn
        const why = topDatumBelowPublishedHeight({ topDatum: Math.max(...datums.map((d) => d.value)), drawnRise: drawn.riseAtShare, publishedFacts: options.publishedAreas ?? [], ...(printedTerrainY !== undefined ? { printedTerrainY } : {}) })
        return why ? { ...drawn, belowDrawnRoof: true, why } : drawn
      }
    : undefined
  // E13: the storeys at or above the ground the plans show — one per storey a floor plan is drawn for
  const planStoreyRoles = new Set(graph.coordinateFrames.filter((f) => f.roles.document === 'FLOOR_PLAN' && (keep ? keep(f) : true) && ['GROUND', 'UPPER', 'ATTIC'].includes(f.roles.storey)).map((f) => f.roles.storey))
  const levels = levelsFrom(metrics, sectionFrame?.id, topCheck, planStoreyRoles.size > 0 ? planStoreyRoles.size : undefined)
  if (levels.splitLevel) {
    gap({ what: `the floor at ${levels.splitLevel.other.toFixed(2)} m`, reason: `a split level: ${levels.splitLevel.why}; the storey is built at the main body's ${levels.splitLevel.kept.toFixed(2)} m`, status: 'AMBIGUOUS', observationIds: [], evidenceIds: levels.evidenceIds })
    step({ stage: 'levels', what: 'a split level read on the section', method: 'DIRECT', detail: levels.splitLevel.why, inputs: levels.evidenceIds.length, outputs: 1 })
  }
  if (levels.topRefused) {
    gap({ what: 'the ridge datum of the section', reason: `the highest datum read, ${levels.topRefused.value.toFixed(2)} m, is not the ridge: ${levels.topRefused.why}; the ridge's own label was not read`, status: 'MISSING', observationIds: [], evidenceIds: levels.evidenceIds })
    step({ stage: 'levels', what: 'the highest datum read refused as the ridge', method: 'DIRECT', detail: levels.topRefused.why, inputs: levels.evidenceIds.length, outputs: 0 })
  }
  const structuralOptions: StructuralPassOptions = { slug: options.slug, sourcePackageId: options.sourcePackageId, sourcePackageHash: options.sourcePackageHash, graph, metrics, raster: options.raster, frameFilter: keep, levels, publishedAreas: options.publishedAreas, sheetCache: new Map<string, PlanSheet>(), ...(options.checkpoint ? { checkpoint: options.checkpoint } : {}), ...(options.drawnGapRule === 'ON' ? { drawnGapRule: 'ON' as const } : {}), ...(options.glazedEnds && options.glazedEnds.length > 0 ? { glazedEnds: options.glazedEnds } : {}), ...(options.debug ? { debug: options.debug } : {}), ...(options.approximatePlan !== 'OFF' ? { approximateStoreys: true } : {}) }
  const incumbent = composeStructuralLayout(structuralOptions)
  let { draft, layout } = incumbent
  let planDiagnostics: PlanDiagnosticsReport = planDiagnosticsOf(draft, graph, metrics, layout)
  // B1: the last event traced, so that a strict stop the approximate plan answers is traced once, not twice
  let lastTraced: SolverTraceEvent | undefined
  const trace = (event: SolverTraceEvent): void => {
    lastTraced = event
    options.trace?.(event)
  }
  trace({ phase: 'REGISTRATION', substage: 'PLAN_READ', status: draft.plans.length > 0 ? 'PASSED' : 'FAILED', counts: { planFrames: planDiagnostics.planFrames, plansRead: draft.plans.length, plansSkipped: draft.skippedPlans.length, ...(planDiagnostics.selectedPlanFrameId ? { selectedPlanFrameId: planDiagnostics.selectedPlanFrameId } : {}) } })
  // --- 005B: a run that stops on a scale nothing independent supports says so -----
  // When the base plan's scale rests on no printed dimension read as printed, the
  // plan failure is a consequence and the missing metric truth is the cause.
  const metricStop = (failure: ReconstructionFailure): ReconstructionFailure => {
    const frameId = failure.plans?.selectedPlanFrameId ?? planDiagnostics.selectedPlanFrameId ?? draft.base?.frame.id
    const solution = frameId ? metricSolutionFor(metrics, frameId) : undefined
    if (!solution || solution.confidence !== 'INCONCLUSIVE') return failure
    const top = solution.hypotheses.slice(0, 3).map((h) => `${h.cmPerPixel} cm/px (${h.independentGroups} independent, ${h.plausible ? 'plausible' : 'ruled out by the walls'})`)
    // 005F: a plan that prints dimensions and a plan that prints none are different refusals (typed, and said so).
    const evidence = frameId !== undefined ? dimensionEvidenceOf(metrics, frameId) : { kind: 'NO_DIMENSION_EVIDENCE' as const, labels: 0, lines: 0 }
    const missing =
      evidence.kind === 'NO_DIMENSION_EVIDENCE'
        ? 'a dimension printed on the floor plan itself — it prints none'
        : `a reading of the printed dimensions that settles one scale — ${evidence.labels} dimension label${evidence.labels === 1 ? ' was' : 's were'} found on ${evidence.lines} dimension line${evidence.lines === 1 ? '' : 's'}, and as read they do not: an overall dimension read unambiguously, or two readings on different chains that agree`
    const message = `the floor plan's scale cannot be established: ${solution.why}. ${top.length > 0 ? `The scales its readings state are ${top.join('; ')}` : 'None of its readings states a scale'}; ${solution.conflictingObservationIds.length} printed reading${solution.conflictingObservationIds.length === 1 ? '' : 's'} contradict the one it was read at. What is missing: ${missing}. (${failure.message})`
    return new ReconstructionFailure('METRIC_RESOLUTION_INCONCLUSIVE', 'REGISTRATION', message, { ...(failure.diagnostics ?? {}), firstFailure: failure.code, dimensionEvidence: evidence.kind, dimensionLabels: evidence.labels, dimensionLines: evidence.lines, metricRelation: solution.relation, metricConfidence: solution.confidence, scaleHypotheses: solution.hypotheses.length, independentWitnesses: solution.independentWitnesses, conflictingReadings: solution.conflictingObservationIds.length, ...(solution.legacy.cmPerPixel !== undefined ? { legacyCmPerPx: solution.legacy.cmPerPixel } : {}), ...(top.length > 0 ? { topScales: top.join(' | ') } : {}) }, 'METRIC_RESOLUTION', failure.plans ?? planDiagnostics)
  }

  // --- 005C: a run that stops where the plan's outline itself is in question says so -----
  // Both jamb policies adopted an outline and they disagree by more than the AGREES band: the stop
  // names both and their support rather than the consequence either one led to. A scale nothing
  // supports is the deeper cause and keeps its own stop.
  const boundaryRecord = draft.base?.decomposition.boundary
  const boundaryStop = (failure: ReconstructionFailure): ReconstructionFailure => {
    const policies = boundaryRecord?.policies
    if (!policies?.disagree || failure.code === 'METRIC_RESOLUTION_INCONCLUSIVE') return failure
    const describe = (id: string, p: typeof policies.strict): string => `${id} ${p.areaM2.toFixed(1)} m² (perimeter ${p.support.perimeterM.toFixed(1)} m: ${Math.round((p.support.wallM / Math.max(1e-9, p.support.perimeterM)) * 100)}% wall, ${p.support.strongOpeningM.toFixed(1)} m drawn openings, ${p.support.weakOpeningM.toFixed(1)} m blank gaps bridged, ${p.support.unsupportedM.toFixed(1)} m unsupported)`
    const message = `the building's outline cannot be established: read with drawn openings only it is ${describe('B_STRICT', policies.strict)}; bridging blank door-sized gaps by what lies behind them it is ${describe('B_EXCLUSION', policies.exclusion)}. The two differ by more than 6 %, and nothing in the drawing prefers one. What is missing: a door or glazing drawn across the blank gaps, or a dimension chain that closes the outline. (${failure.message})`
    return new ReconstructionFailure('BOUNDARY_RESOLUTION_INCONCLUSIVE', 'REGISTRATION', message, { ...(failure.diagnostics ?? {}), firstFailure: failure.code, strictAreaM2: policies.strict.areaM2, exclusionAreaM2: policies.exclusion.areaM2, strictUnsupportedM: policies.strict.support.unsupportedM, exclusionUnsupportedM: policies.exclusion.support.unsupportedM, candidates: 'B_STRICT|B_EXCLUSION' }, 'BOUNDARY_RESOLUTION', failure.plans ?? planDiagnostics)
  }

  // --- 005A: when the first reading of the plan stops, weigh the others -------
  // A first reading that holds keeps the fast path only when its metric truth is
  // independently supported (005B, below): every house read on such evidence is
  // read the same way, byte for byte.
  // --- 005D (resolver 1.4.0): the drawing speaks before the published figure -----------------
  // A first reading that built a body and was refused only because it misses the published footprint is
  // first asked whether the drawing itself contradicts its scale (a source conflict, decided without the
  // figure). If it does, the readings the drawing states are weighed with the figure as verifier only:
  // replaced, refused by name (SOURCE_CONFLICT), or — when none is better supported by the drawing — left
  // to the path below, where the figure that refused it is spent.
  const footprintOnly = !!worldFrameFrom(draft) && layout.masses.length > 0 && layoutRefused(layout) && layout.gate.reasons.filter((g) => g.severity === 'BLOCKING' && LAYOUT_REFUSAL_CODES.has(g.code)).every((g) => g.code.startsWith('FOOTPRINT_AREA'))
  // 1.5.0: an accusation the doubt policy withdrew (statements it turned on are contested by their own readers) is
  // recorded — in the trace, and as an AMBIGUOUS gap the result carries — and decides nothing.
  const noteWithdrawn = (review: SourceConflictReview | null): void => {
    const w = review?.withdrawn
    if (!review || !w) return
    const record = withdrawnRecord(review)
    trace({ phase: 'REGISTRATION', substage: 'SOURCE_CONFLICT_REVIEW', status: 'PASSED', counts: record, detail: `an accusation of the registered scale was withdrawn because statements it turned on are contested by their own readers (${w.why})` })
    gap({
      what: 'the scale of the base plan (an accusation withdrawn)',
      reason: `the drawing's readings as printed would accuse the registered scale (${w.why}); the statements that accusation turned on are contested by their own readers (${String(record.doubted) || 'none named'}), and plan resolver ${PLAN_RESOLVER_VERSION} does not let a reading in doubt accuse: these statements neither accuse the registered scale nor confirm it`,
      status: 'AMBIGUOUS',
      observationIds: [],
      evidenceIds: [...new Set([...w.evidenceIds, ...w.doubted.map((d) => d.evidenceId)])].sort(),
    })
  }
  const earlyReview = footprintOnly ? sourceConflictReviewFor(structuralOptions, incumbent) : null
  noteWithdrawn(earlyReview)
  const earlyConflict = earlyReview?.conflict ?? null
  // v3.51 ANY-LINK: a run that would stop here for want of a scale asks one last source — the footprint the page
  // publishes against the walls the plan draws (`published-scale.ts`). The scale it yields is an approximation and is
  // named one: the gap below, the registration's own provenance, and a result whose scale stays unverified.
  // v3.51 ANY-LINK-3: set when a standing reading on an unconfirmed scale is contradicted by the page's two published
  // dimensions; the published figures are then asked for the scale, and if they set none the reading is kept and the
  // contradiction named
  let sizeContradiction: { outlineM: [number, number]; publishedM: [number, number]; factor: number } | undefined
  let scaleConflictSeen = !!earlyConflict
  // B1: the resolver's verdict on the first reading, when it was asked: the approximate plan below takes its readings
  let lastResolution: PlanResolution | undefined
  // B1: every strict path below either leaves a reading that stands or throws; a plan failure is then answered by the
  // approximate plan (`approximate-plan.ts`) — a house with a readable plan is delivered, named approximate, not refused
  try {
  try {
    if (earlyConflict) {
      const outcome = challengeFirstReading(structuralOptions, incumbent, options.resolverProgress, { conflict: earlyConflict, footprintRefused: true })
      const record = challengeRecord(outcome, `the published footprint refused the first reading, and the drawing contradicts its scale: ${earlyConflict.why}`)
      if (outcome.kind === 'REPLACED') {
        draft = outcome.result.draft
        layout = outcome.result.layout
        metrics = outcome.metrics
        planDiagnostics = { ...planDiagnosticsOf(draft, graph, metrics, layout), challenge: record }
        trace({ phase: 'REGISTRATION', substage: 'METRIC_CHALLENGE', status: 'DEGRADED', counts: record, detail: outcome.why })
      } else if (outcome.kind === 'REFUSED') {
        const report = { ...planDiagnostics, challenge: record }
        const failure = new ReconstructionFailure('PLAN_RESOLUTION_INCONCLUSIVE', 'REGISTRATION', outcome.why, { ...planCounts(report), firstReading: 'FOOTPRINT_AREA_WRONG', why: 'SOURCE_CONFLICT', ...outcome.diagnostics }, 'PLAN_RESOLUTION', report)
        trace({ phase: 'REGISTRATION', substage: 'METRIC_CHALLENGE', status: 'FAILED', counts: record, reasonCode: failure.code, detail: outcome.why })
        throw metricStop(failure)
      } else {
        planDiagnostics = { ...planDiagnostics, challenge: record }
        trace({ phase: 'REGISTRATION', substage: 'METRIC_CHALLENGE', status: 'PASSED', counts: record, detail: outcome.why })
      }
    }
    if (!worldFrameFrom(draft) || layout.masses.length === 0 || layoutRefused(layout)) {
      const first = !worldFrameFrom(draft) || layout.masses.length === 0 ? planFailureOf(draft, layout, planDiagnostics) : layoutRejectionOf(layout, planDiagnostics)
      const resolution = resolvePlan(structuralOptions, incumbent, options.resolverProgress)
      lastResolution = resolution
      const record: Record<string, number | string | boolean> = { ...resolutionRecord(resolution), firstReading: first.code }
      // v3.51 ANY-LINK-3: no reading of the whole building was found. A first reading refused only for covering less
      // than the published footprint may still be a sound reading of PART of it (`partial-footprint.ts`): asked last,
      // after the resolver, and kept only as a partial preview that names what it does not build.
      const partialRefusals: PartialFootprintRefusal[] = []
      const kept = resolution.kind === 'INCONCLUSIVE' && draft === incumbent.draft ? partialFootprint(structuralOptions, incumbent, partialRefusals) : undefined
      const recovered = resolution.kind === 'INCONCLUSIVE' && !kept && footprintOnly && !earlyConflict && draft === incumbent.draft
        ? recoverFragmentedPlan(structuralOptions, incumbent) : undefined
      if (resolution.kind === 'INCONCLUSIVE' && !kept && !recovered && partialRefusals.length > 0 && partialRefusals[0] !== 'NOT_A_FOOTPRINT_REFUSAL') {
        trace({ phase: 'REGISTRATION', substage: 'PARTIAL_FOOTPRINT_REFUSED', status: 'FAILED', counts: { [partialRefusals[0]]: 1 }, reasonCode: partialRefusals[0], detail: `the first reading was asked whether it is a sound reading of part of the building, and is not: ${partialRefusals[0]}` })
      }
      if (resolution.kind === 'RESOLVED') {
        draft = resolution.result.draft
        layout = resolution.result.layout
        metrics = resolution.metrics
        planDiagnostics = { ...planDiagnosticsOf(draft, graph, metrics, layout), resolution: record }
        trace({ phase: 'REGISTRATION', substage: 'PLAN_RESOLUTION', status: 'DEGRADED', counts: record, detail: `the first reading stopped with ${first.code}; ${String(record.chosen)}` })
      } else if (recovered) {
        draft = recovered.result.draft
        layout = recovered.result.layout
        metrics = recovered.metrics
        planDiagnostics = { ...planDiagnosticsOf(draft, graph, metrics, layout), resolution: { ...record, outcome: 'PIER_READING', ...recovered.counts } }
        trace({ phase: 'REGISTRATION', substage: 'PIER_READING', status: 'DEGRADED', counts: recovered.counts, detail: recovered.why })
        gap({ what: 'the outline across wide openings', reason: recovered.why, status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
        step({ stage: 'massing', what: 'a second reading of aligned wall fragments', method: 'DIRECT', detail: recovered.why, inputs: Number(recovered.counts.joined), outputs: layout.masses.length })
      } else if (kept && resolution.kind === 'INCONCLUSIVE') {
        draft = kept.result.draft
        layout = kept.result.layout
        planDiagnostics = { ...planDiagnosticsOf(draft, graph, metrics, layout), resolution: record }
        trace({ phase: 'REGISTRATION', substage: 'PLAN_RESOLUTION', status: 'FAILED', counts: record, reasonCode: first.code, detail: resolution.message })
        trace({ phase: 'REGISTRATION', substage: 'PARTIAL_FOOTPRINT', status: 'DEGRADED', counts: { builtM2: kept.builtM2, publishedM2: kept.publishedM2, shortfallM2: kept.shortfallM2, shortfallShare: kept.shortfallShare, openParts: kept.openParts.length }, reasonCode: 'FOOTPRINT_AREA_SHORT', detail: `${kept.shortfallM2.toFixed(2)} m² of the ${kept.publishedM2} m² published footprint is not in the model: ${kept.why}` })
        gap({ what: `${kept.shortfallM2.toFixed(1)} m² of the building's published footprint (${Math.round(kept.shortfallShare * 100)} %)`, reason: `the lowest storey read covers ${kept.builtM2.toFixed(2)} m² of the ${kept.publishedM2} m² the page publishes, and no other reading of the plan held; ${kept.why}. The model is the part that was read, not the whole building`, status: 'MISSING', observationIds: [], evidenceIds: [] })
        step({ stage: 'massing', what: 'a reading of part of the building, kept as a partial preview', method: 'DIRECT', detail: kept.why, inputs: 1, outputs: 1 })
      } else if (resolution.kind === 'INCONCLUSIVE' && resolution.why === 'NONE_HOLDS' && resolution.counts.compositions === 0) {
        // No other reading got as far as a whole composition: the first reading's own
        // missing link is still the best account of what stopped the run.
        const report = { ...planDiagnostics, resolution: record }
        const failure = new ReconstructionFailure(first.code, first.phase, `${first.message}; ${resolution.message}`, { ...first.diagnostics, readingsWeighed: resolution.counts.readings, distinctOutlines: resolution.counts.distinctOutlines, ...(resolution.diagnostics.bestReading !== undefined ? { bestReading: resolution.diagnostics.bestReading } : {}) }, first.substage, report)
        trace({ phase: 'REGISTRATION', substage: 'PLAN_RESOLUTION', status: 'FAILED', counts: record, reasonCode: failure.code, detail: resolution.message })
        throw boundaryStop(metricStop(failure))
      } else if (resolution.kind === 'INCONCLUSIVE') {
        const report = { ...planDiagnostics, resolution: record }
        const failure = new ReconstructionFailure('PLAN_RESOLUTION_INCONCLUSIVE', 'REGISTRATION', `${first.message} ${resolution.message}`, { ...planCounts(report), firstReading: first.code, ...resolution.diagnostics }, 'PLAN_RESOLUTION', report)
        trace({ phase: 'REGISTRATION', substage: 'PLAN_RESOLUTION', status: 'FAILED', counts: record, reasonCode: failure.code, detail: resolution.message })
        throw boundaryStop(metricStop(failure))
      } else {
        // Nothing but the first reading could be generated: its own failure stands.
        planDiagnostics = { ...planDiagnostics, resolution: record }
        trace({ phase: 'REGISTRATION', substage: 'PLAN_RESOLUTION', status: 'FAILED', counts: record, reasonCode: first.code, detail: 'no other reading of the plan could be generated' })
      }
    } else {
      // --- 005B: a first reading that completed on weak metric evidence is weighed --------
      // 005D: so is one whose scale the drawing itself contradicts (a source conflict), whatever its confidence.
      // A reading that already answered the drawing's own challenge above is not challenged a second time.
      const need = earlyConflict ? { challenge: false, why: '' } : firstReadingNeedsChallenge(metrics, incumbent)
      const lateReview = earlyConflict ? null : sourceConflictReviewFor(structuralOptions, incumbent)
      noteWithdrawn(lateReview)
      const conflict = lateReview?.conflict ?? null
      if (conflict) scaleConflictSeen = true
      if (need.challenge || conflict) {
        const why = [need.challenge ? need.why : '', conflict ? `the drawing contradicts its scale: ${conflict.why}` : ''].filter(Boolean).join('; and ')
        const outcome = challengeFirstReading(structuralOptions, incumbent, options.resolverProgress, { conflict })
        const record = challengeRecord(outcome, why)
        if (outcome.kind === 'REFUSED') {
          const report = { ...planDiagnostics, challenge: record }
          const failure = new ReconstructionFailure('PLAN_RESOLUTION_INCONCLUSIVE', 'REGISTRATION', outcome.why, { ...planCounts(report), why: 'SOURCE_CONFLICT', ...outcome.diagnostics }, 'PLAN_RESOLUTION', report)
          trace({ phase: 'REGISTRATION', substage: 'METRIC_CHALLENGE', status: 'FAILED', counts: record, reasonCode: failure.code, detail: outcome.why })
          throw metricStop(failure)
        }
        if (outcome.kind === 'REPLACED') {
          draft = outcome.result.draft
          layout = outcome.result.layout
          metrics = outcome.metrics
        }
        planDiagnostics = { ...planDiagnosticsOf(draft, graph, metrics, layout), challenge: record }
        trace({ phase: 'REGISTRATION', substage: 'METRIC_CHALLENGE', status: outcome.kind === 'REPLACED' ? 'DEGRADED' : 'PASSED', counts: record, detail: `${why}; ${outcome.why}` })
        // A pass on a scale the drawing contradicted, kept because nothing it states is better supported, is never silent.
        if (outcome.kind === 'KEPT' && conflict) gap({ what: `the scale of the base plan`, reason: `the drawing contradicts the scale it was read at (${conflict.why}); no reading it states is better supported, so the first reading stands`, status: 'AMBIGUOUS', observationIds: [], evidenceIds: conflict.evidenceIds })
      }
    }
    // a first reading left standing with no frame, no body or a refused layout would stop just below; when what it
    // lacks is a scale, that stop is raised here, where the last source is asked
    if (!worldFrameFrom(draft) || layout.masses.length === 0 || layoutRefused(layout)) {
      const standing = !worldFrameFrom(draft) || layout.masses.length === 0 ? planFailureOf(draft, layout, planDiagnostics) : layoutRejectionOf(layout, planDiagnostics)
      const stop = metricStop(standing)
      if (stop.code === 'METRIC_RESOLUTION_INCONCLUSIVE') throw stop
    } else if (!scaleConflictSeen && draft.base) {
      // A reading that stands, at a scale nothing on the drawing confirmed, with the published building's proportions
      // at another size: the page's two dimensions contradict the scale, and are asked for it (the same last source).
      const solution = metricSolutionFor(metrics, draft.base.frame.id)
      const unconfirmed = !solution || solution.relation === 'LEGACY_UNCONFIRMED' || solution.relation === 'NO_SCALE'
      const w = options.publishedAreas?.find((a) => a.key === 'building_width' && a.unit === 'm')?.value
      const l = options.publishedAreas?.find((a) => a.key === 'building_length' && a.unit === 'm')?.value
      const contradiction = unconfirmed && w !== undefined && l !== undefined ? extentContradiction({ draft, layout, projection: incumbent.projection }, w, l) : undefined
      if (contradiction) {
        sizeContradiction = contradiction
        throw new ReconstructionFailure('METRIC_RESOLUTION_INCONCLUSIVE', 'REGISTRATION', `the plan was read at a scale nothing on it confirms, and its walled outline measures ${contradiction.outlineM[0].toFixed(2)} m by ${contradiction.outlineM[1].toFixed(2)} m against the published ${contradiction.publishedM[0]} m by ${contradiction.publishedM[1]} m: the same shape, ${Math.round(Math.abs(contradiction.factor - 1) * 100)} % ${contradiction.factor > 1 ? 'larger' : 'smaller'}`, { ...planCounts(planDiagnostics), why: 'PUBLISHED_EXTENT_CONTRADICTS_UNCONFIRMED_SCALE' }, 'PLAN_RESOLUTION', planDiagnostics)
      }
    }
  } catch (error) {
    if (!(error instanceof ReconstructionFailure) || error.code !== 'METRIC_RESOLUTION_INCONCLUSIVE') throw error
    // A published figure may set the scale of a plan that states none. Where the drawing itself states scales that
    // contradict one another — a refused challenge, or printed readings against the one it was read at — the figure
    // would be choosing among the drawing's own statements, which it never may: the stop stands.
    const drawingConflicts = error.diagnostics?.why === 'SOURCE_CONFLICT' || Number(error.diagnostics?.conflictingReadings ?? 0) > 0
    if (drawingConflicts) {
      trace({ phase: 'REGISTRATION', substage: 'PUBLISHED_SCALE_REFUSED', status: 'FAILED', counts: { DRAWING_STATES_CONFLICTING_SCALES: 1 }, reasonCode: 'DRAWING_STATES_CONFLICTING_SCALES', detail: 'the drawing states scales that contradict one another; a published figure does not choose among them' })
      throw error
    }
    const publishedFootprint = options.publishedAreas?.find((a) => a.key === 'footprint_area' && a.unit === 'm2')?.value
    const planFramesInView = graph.coordinateFrames.filter((f) => f.roles.projection === 'ORTHOGRAPHIC_PLAN' && f.roles.document === 'FLOOR_PLAN' && (!keep || keep(f)))
    const groundLabelled = groundLabelledAmong(planFramesInView)
    const ranked = planFramesInView.filter((f) => planStoreyOf(f, groundLabelled) in STOREY_RANK).sort((x, y) => STOREY_RANK[planStoreyOf(x, groundLabelled)] - STOREY_RANK[planStoreyOf(y, groundLabelled)] || y.size.width * y.size.height - x.size.width * x.size.height || (x.id < y.id ? -1 : 1))
    const lowest = ranked.length > 0 ? planStoreyOf(ranked[0], groundLabelled) : undefined
    const publishedWidth = options.publishedAreas?.find((a) => a.key === 'building_width' && a.unit === 'm')?.value
    const publishedLength = options.publishedAreas?.find((a) => a.key === 'building_length' && a.unit === 'm')?.value
    const stands = (outcome: PublishedScaleOutcome | undefined): outcome is PublishedScaleOutcome => !!outcome && !!worldFrameFrom(outcome.result.draft) && outcome.result.layout.masses.length > 0 && !layoutRefused(outcome.result.layout)
    const lowestFrames = ranked.filter((f) => planStoreyOf(f, groundLabelled) === lowest).slice(0, 3)
    let approximate: PublishedScaleOutcome | undefined
    const refusals: PublishedScaleRefusal[] = []
    const extent = publishedWidth !== undefined && publishedLength !== undefined ? ([publishedWidth, publishedLength] as const) : undefined
    // the building's two published dimensions first: they check each other, which one area cannot
    if (extent) for (const frame of lowestFrames) {
      const outcome = scaleFromPublishedExtent(structuralOptions, frame, extent[0], extent[1], { ...(publishedFootprint !== undefined ? { footprintM2: publishedFootprint } : {}), refusals })
      if (stands(outcome)) {
        approximate = outcome
        break
      }
    }
    if (!approximate && publishedFootprint !== undefined) for (const frame of lowestFrames) {
      const outcome = scaleFromPublishedFootprint(structuralOptions, frame, publishedFootprint, { ...(extent ? { extentM: extent } : {}), refusals })
      if (stands(outcome)) {
        approximate = outcome
        break
      }
    }
    if (!approximate) {
      // the published figures were asked and set no scale: said, so the stop does not read as "nothing was published"
      if (refusals.length > 0) trace({ phase: 'REGISTRATION', substage: 'PUBLISHED_SCALE_REFUSED', status: 'FAILED', counts: Object.fromEntries([...new Set(refusals)].map((r) => [r, refusals.filter((x) => x === r).length])), reasonCode: refusals[0], detail: `the page's published figures were asked for a scale and set none: ${[...new Set(refusals)].join(', ')}` })
      if (!sizeContradiction) throw error
      // the reading stood before it was asked: it is kept, and the contradiction is on the record
      trace({ phase: 'REGISTRATION', substage: 'PUBLISHED_EXTENT_CONTRADICTION', status: 'DEGRADED', counts: { outlineLongM: sizeContradiction.outlineM[0], outlineShortM: sizeContradiction.outlineM[1], publishedLongM: sizeContradiction.publishedM[0], publishedShortM: sizeContradiction.publishedM[1], factor: sizeContradiction.factor }, reasonCode: 'PUBLISHED_EXTENT_CONTRADICTS_UNCONFIRMED_SCALE', detail: error.message })
      gap({ what: 'the scale of the base plan', reason: `${error.message}; the published dimensions set no scale of their own on this sheet, so the reading stands at the unconfirmed one: its lengths are contradicted by the page`, status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
    }
    if (approximate) {
      draft = approximate.result.draft
      layout = approximate.result.layout
      metrics = approximate.metrics
      // B1: the page's figure set this scale: it is named the scale's source, and does not then confirm the area
      planDiagnostics = { ...planDiagnosticsOf(draft, graph, metrics, layout), approximate: { basis: approximate.basis === 'PLAN_EXTENT' ? 'PUBLISHED_EXTENT' : 'PUBLISHED_FOOTPRINT', scaleSource: 'PAGE_FIGURE', cmPerPx: approximate.cmPerPx, strictFailure: error.code, builtM2: round6(approximate.outlineM2), consistencyIndependent: false } }
      trace({ phase: 'REGISTRATION', substage: approximate.basis === 'PLAN_EXTENT' ? 'PUBLISHED_EXTENT_SCALE' : 'PUBLISHED_FOOTPRINT_SCALE', status: 'DEGRADED', counts: { cmPerPx: approximate.cmPerPx, publishedM2: approximate.publishedM2, outlineM2: approximate.outlineM2, iterations: approximate.iterations, ...(approximate.publishedExtentM && approximate.outlineExtentM ? { publishedLongM: approximate.publishedExtentM[0], publishedShortM: approximate.publishedExtentM[1], outlineLongM: approximate.outlineExtentM[0], outlineShortM: approximate.outlineExtentM[1] } : {}) }, detail: approximate.why })
      gap({ what: 'the scale of the base plan', reason: `${approximate.why}. Every length of this model follows from it: proportions for viewing, not measurements`, status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
      step({ stage: 'massing', what: approximate.basis === 'PLAN_EXTENT' ? 'an approximate plan scale from the published building dimensions' : 'an approximate plan scale from the published footprint', method: 'DIRECT', detail: approximate.why, inputs: 1, outputs: 1 })
    }
  }
  // B1: a page that publishes no footprint has nothing to ask the pier reading for; the drawing asks instead, where the
  // reading that stands explains too little of the plan's dark wall ink (`fragmented-walls.ts`, WALLS_UNEXPLAINED)
  if (draft === incumbent.draft && !scaleConflictSeen && options.approximatePlan !== 'OFF' && worldFrameFrom(draft) && layout.masses.length > 0 && !layoutRefused(layout)) {
    const recovered = recoverFragmentedPlan(structuralOptions, incumbent, 'WALLS_UNEXPLAINED')
    if (recovered) {
      draft = recovered.result.draft
      layout = recovered.result.layout
      metrics = recovered.metrics
      planDiagnostics = { ...planDiagnosticsOf(draft, graph, metrics, layout), resolution: { outcome: 'PIER_READING', ...recovered.counts } }
      trace({ phase: 'REGISTRATION', substage: 'PIER_READING', status: 'DEGRADED', counts: recovered.counts, detail: recovered.why })
      gap({ what: 'the outline across wide openings', reason: recovered.why, status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
    }
  }
  if (draft === incumbent.draft && !scaleConflictSeen) {
    const stacked = recoverAmbiguousStorey(structuralOptions, incumbent)
    if (stacked) {
      draft = stacked.result.draft
      layout = stacked.result.layout
      planDiagnostics = planDiagnosticsOf(draft, graph, metrics, layout)
      trace({ phase: 'REGISTRATION', substage: 'STOREY_PIER_READING', status: 'DEGRADED', counts: stacked.counts, detail: stacked.why })
      gap({ what: 'the upper floor placement', reason: stacked.why, status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
    }
  }
  // the strict verdict on what stands, raised here so that the approximate plan can answer it
  if (!worldFrameFrom(draft) || layout.masses.length === 0) throw boundaryStop(metricStop(planFailureOf(draft, layout, planDiagnostics)))
  if (layoutRefused(layout)) throw boundaryStop(metricStop(layoutRejectionOf(layout, planDiagnostics)))
  } catch (error) {
    if (!(error instanceof ReconstructionFailure) || !APPROXIMATE_PLAN_ANSWERS.has(error.code) || options.approximatePlan === 'OFF') throw error
    const approx = approximatePlan(structuralOptions, incumbent, lastResolution)
    const triedCounts = Object.fromEntries((approx?.tried ?? []).map((t, i) => [`${i + 1}:${t.basis}`, t.outcome]))
    const strictTraced = lastTraced?.status === 'FAILED' && lastTraced.reasonCode === error.code
    const traceStrict = (): void => {
      if (!strictTraced) trace({ phase: 'REGISTRATION', substage: error.substage ?? 'PLAN_RESOLUTION', status: 'FAILED', counts: planCounts(planDiagnostics), reasonCode: error.code, detail: error.message })
    }
    if (!approx) {
      // asked and answered nothing: said, and the strict stop stays the run's last word
      trace({ phase: 'REGISTRATION', substage: 'APPROXIMATE_PLAN', status: 'FAILED', counts: triedCounts, reasonCode: 'NO_APPROXIMATE_READING', detail: 'no approximate reading of the plan stands as a building either' })
      trace({ phase: 'REGISTRATION', substage: error.substage ?? 'PLAN_RESOLUTION', status: 'FAILED', counts: planCounts(planDiagnostics), reasonCode: error.code, detail: error.message })
      throw error
    }
    traceStrict()
    draft = approx.result.draft
    layout = approx.result.layout
    metrics = approx.metrics
    const approximateRecord: Record<string, number | string | boolean> = { basis: approx.basis, scaleSource: approx.scaleSource, cmPerPx: approx.cmPerPx, strictFailure: error.code, builtM2: round6(approx.consistency.builtM2), consistencyIndependent: approx.consistency.independent, figureChoseReading: approx.consistency.figureChose, ...(approx.consistency.publishedM2 !== undefined ? { publishedM2: approx.consistency.publishedM2 } : {}), ...(approx.consistency.share !== undefined ? { share: approx.consistency.share } : {}) }
    planDiagnostics = { ...planDiagnosticsOf(draft, graph, metrics, layout), approximate: approximateRecord }
    trace({ phase: 'REGISTRATION', substage: 'APPROXIMATE_PLAN', status: 'DEGRADED', counts: { ...approximateRecord, ...triedCounts }, reasonCode: approx.basis, detail: approx.why })
    gap({ what: 'the plan reading and its scale (approximate)', reason: `the strict reading stopped (${error.code}: ${error.message.slice(0, 300)}); ${approx.why}`, status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
    step({ stage: 'massing', what: `an approximate reading of the plan (${approx.basis})`, method: 'DIRECT', detail: approx.why, inputs: approx.tried.length, outputs: layout.masses.length })
  }
  const planCountsNow = planCounts(planDiagnostics)
  const world = worldFrameFrom(draft)
  if (!world || layout.masses.length === 0) {
    const failure = planFailureOf(draft, layout, planDiagnostics)
    trace({ phase: 'REGISTRATION', substage: failure.substage ?? 'PLAN_DECOMPOSITION', status: 'FAILED', counts: planCountsNow, reasonCode: failure.code, detail: failure.message })
    throw boundaryStop(metricStop(failure))
  }
  trace({ phase: 'REGISTRATION', substage: 'PLAN_DECOMPOSITION', status: 'PASSED', counts: planCountsNow })
  // The gate's verdict is part of what is sealed, and a BLOCKING one says the
  // reading is not of this building. Building it anyway only moves the
  // failure downstream, where it surfaces as a model the drawings never
  // described; stopping here names what is wrong.
  if (layoutRefused(layout)) {
    const failure = layoutRejectionOf(layout, planDiagnostics)
    trace({ phase: 'REGISTRATION', substage: 'STRUCTURAL_LAYOUT', status: 'FAILED', counts: { ...planCountsNow, gate: layout.gate.status }, reasonCode: failure.code, detail: failure.message })
    throw boundaryStop(metricStop(failure))
  }
  trace({ phase: 'REGISTRATION', substage: 'STRUCTURAL_LAYOUT', status: layout.gate.status === 'STRUCTURAL_LAYOUT_ACCEPTED' ? 'PASSED' : 'DEGRADED', counts: { masses: layout.masses.length, recesses: layout.recesses.length, roofs: layout.roofSupports.length, gate: layout.gate.status, gateReasons: layout.gate.reasons.filter((r) => r.severity !== 'NOTED').map((r) => `${r.severity}:${r.code}`).join(',') } })
  step({ stage: 'massing', what: 'the bodies the plans enclose, in the v2 frame', method: 'DISCRETE_SELECTION', detail: `${layout.masses.length} bodies; front outer plane at z = 0 (${world.why})`, inputs: draft.plans.length, outputs: layout.masses.length })
  for (const hole of layout.unresolved) gap({ what: hole.what, reason: hole.reason, status: hole.status === 'REFUSED' ? 'REFUSED' : hole.status, observationIds: [], evidenceIds: [] })

  // N7-COUNCIL-FIX-02 (B-1/B-2): the exterior wall the layout gated the bodies with — read off the house's outer faces,
  // or the all-band estimate or convention it says it is — so that layout, validation and emission share one T
  const houseWall = draft.wallThickness?.house ?? null
  // the plan's drawn-band median, as T was before: the scale partitions and the drawing's own tolerances are read at
  const drawnT = draft.base?.decomposition.wallThickness.m && draft.base.decomposition.wallThickness.m >= 0.15 && draft.base.decomposition.wallThickness.m <= 0.7 ? round6(draft.base.decomposition.wallThickness.m) : CONVENTIONS.wallThickness
  const T = houseWall ? round6(houseWall.m) : drawnT
  if (houseWall) {
    step({ stage: 'massing', what: `the exterior wall, ${T.toFixed(2)} m`, method: 'DIRECT', detail: `${houseWall.source}: ${houseWall.why}`, inputs: houseWall.faces.length, outputs: 1 })
    if (houseWall.source !== 'EXTERIOR_FACE_BANDS') gap({ what: `the exterior wall thickness, taken as ${T.toFixed(2)} m`, reason: houseWall.why, status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
  }
  const bodyWalls: Array<{ massId: string; reading: WallThicknessReading; applied: boolean; why?: string }> = []
  // v3.51 C1b: the ground storey's clear height, as the section dimensions it (finished floor → slab underside), fixes
  // the slab-and-floor band under the printed floor above; without such a reading the band rests on an ASSUMED clear
  // height (2.72 m), and is named so on the ground storey's feature
  const groundFloorAt = Math.max(0, levels.floors.findIndex((v) => Math.abs(v) < 0.05))
  const clearHeight = decideGroundClearHeight({ metrics, sectionFrameId: sectionFrame?.id, floors: levels.floors, floorBasis: levels.floorBasis, groundAt: groundFloorAt })
  const slabT = clearHeight.accepted
    ? round6(clearHeight.accepted.bandM)
    : levels.measured && levels.floors.length > groundFloorAt + 1
      ? round6(Math.min(0.4, Math.max(0.2, levels.floors[groundFloorAt + 1] - levels.floors[groundFloorAt] - ASSUMED_CLEAR_HEIGHT_M)))
      : CONVENTIONS.slabThickness
  if (clearHeight.accepted) step({ stage: 'massing', what: `the ground storey's clear height ${clearHeight.accepted.clearHeightM.toFixed(2)} m, from the section`, method: 'DIRECT', detail: `the printed dimension stands on the ±0,00 floor's row and its span at the section's ladder (${clearHeight.accepted.ladderMetresPerPx.toFixed(5)} m/px) is its value; the slab and floor over it are ${slabT.toFixed(2)} m to the printed floor above`, inputs: clearHeight.outcomes.length, outputs: 1 })
  else if (clearHeight.status === 'AMBIGUOUS') gap({ what: "the ground storey's clear height", reason: `the section dimensions it twice, differently (${clearHeight.outcomes.filter((o) => o.rejected === 'CONFLICTS_WITH_ANOTHER_READING').map((o) => o.candidate.valueM.toFixed(2)).join(' / ')} m): neither is applied, the slab band stays assumed`, status: 'AMBIGUOUS', observationIds: [], evidenceIds: clearHeight.outcomes.filter((o) => o.rejected === 'CONFLICTS_WITH_ANOTHER_READING').map((o) => o.candidate.evidenceId) })

  // Masses in the v2 frame.
  const v2Rect = (r: { x0: number; z0: number; x1: number; z1: number }): { x0: number; z0: number; x1: number; z1: number } => ({ x0: round6(r.x0), z0: round6(flipZ(world, r.z1)), x1: round6(r.x1), z1: round6(flipZ(world, r.z0)) })
  const pieces: MassV2[] = []
  const masses: MassV2[] = layout.masses.map((m) => {
    const b = ringBounds(m.ring)
    const z0 = flipZ(world, b.z1)
    const z1 = flipZ(world, b.z0)
    const id = m.role === 'MAIN' ? 'main' : `attached-${layout.masses.filter((x) => x.role !== 'MAIN').indexOf(m)}`
    const storeys: number[] = []
    for (let s = m.storeySpan.fromIndex; s <= m.storeySpan.toIndex; s += 1) storeys.push(s)
    // 005Q (N1): a body cut on a wall's inner face (the layout names the face it leaves open) is not SOURCE_EXACT
    const facesOpen = openFacesOf(m, layout.unresolved).map((g) => g.what)
    const exact = m.widthM.basis === 'MEASURED' && facesOpen.length === 0
    const featureId = feature('MASS', id, { width: { value: b.x1 - b.x0, low: m.widthM.low, high: m.widthM.high }, depth: { value: z1 - z0, low: m.depthM.low, high: m.depthM.high } }, [], exact ? 'SOURCE_EXACT' : 'SOURCE_DERIVED', m.why, { printed: exact, uncertaintyM: 0.02 })
    for (const e of m.evidenceIds) record({ evidenceId: e, evidenceKind: 'METRIC', what: 'a chain segment of the body', authority: 'HIGH', featureId, disposition: 'USED_IN_MODEL', reason: facesOpen.length > 0 ? `the body’s span, which ends on a wall’s inner face (unresolved: ${facesOpen.join('; ')})` : 'the body’s span', stage: 'TOPOLOGY' })
    // 005L: each storey's own footprint over this body, from the support relation: where the storey's walled region
    // stands on only part of the body, its walls are built there and not copied from the storey below. A storey whose
    // footprint over the body is in more than one piece keeps the largest as its own and builds each other piece as a
    // body of its own on that storey.
    const storeyRects: NonNullable<MassV2['storeyRects']> = []
    // the storey the body's own ring was measured on: its rectangle is the body (council A5L-4, B5L-6 — a storey below
    // it, a basement, keeps a footprint of its own like any other)
    const measuredOn = layout.footprintRegions.find((r) => r.id === m.footprintRegionIds[0])?.storeyId
    for (const s of storeys) {
      const storeyId = layout.storeys.find((x) => x.index === s)?.id
      const own = layout.footprintRegions.filter((r) => r.kind === 'BUILT' && r.storeyId === storeyId && m.footprintRegionIds.includes(r.id))
      if (storeyId === measuredOn || own.length === 0) continue
      const rects = own.map((r) => v2Rect(ringBounds(r.ring)))
      const first = rects[0]
      if (Math.abs(first.x0 - b.x0) > 1e-6 || Math.abs(first.x1 - b.x1) > 1e-6 || Math.abs(first.z0 - z0) > 1e-6 || Math.abs(first.z1 - z1) > 1e-6) storeyRects.push({ storey: s, ...first })
      // A piece that meets another of the same storey's pieces — an L, a T — is one space with it, and this emitter
      // builds rectangles with walls all round: two of them would put a wall the plan does not draw across the room,
      // with a door cut through it (council B5L-5). The largest is built and a meeting piece is named, not invented.
      const meets = (p: { x0: number; z0: number; x1: number; z1: number }, q: { x0: number; z0: number; x1: number; z1: number }): boolean => {
        const gapX = Math.max(p.x0 - q.x1, q.x0 - p.x1)
        const gapZ = Math.max(p.z0 - q.z1, q.z0 - p.z1)
        return (gapX < PIECES_MEET_M && gapZ < 0) || (gapZ < PIECES_MEET_M && gapX < 0)
      }
      const apart: typeof rects = []
      for (const r of rects.slice(1)) {
        if ([first, ...apart].some((q) => meets(r, q))) {
          gap({ what: `the part of storey ${s}'s footprint over ${id} at x ${r.x0.toFixed(2)}–${r.x1.toFixed(2)}, z ${r.z0.toFixed(2)}–${r.z1.toFixed(2)}`, reason: 'the storey stands on this body in more than one rectangle and they meet: it is one space of another shape, which is built here as its largest rectangle only', status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
          continue
        }
        apart.push(r)
      }
      apart.forEach((r, k) => {
        const pid = `${id}-s${s}-${k + 1}`
        const pf = feature('MASS', pid, { width: { value: r.x1 - r.x0, low: r.x1 - r.x0 - 0.05, high: r.x1 - r.x0 + 0.05 }, depth: { value: r.z1 - r.z0, low: r.z1 - r.z0 - 0.05, high: r.z1 - r.z0 + 0.05 } }, [], 'SOURCE_DERIVED', `a separate piece of storey ${s}'s footprint over ${id}, from its own walled region on that storey's plan`, { uncertaintyM: 0.1 })
        pieces.push({ id: pid, role: 'ATTACHED', ...r, storeys: [s], featureId: pf, sourceMassId: m.id, pieceOf: id })
      })
    }
    // N7-COUNCIL-FIX-02 (B-1): a body whose own outer faces are drawn otherwise than the house's is built with them
    const read = m.footprintRegionIds.map((r) => draft.wallThickness?.bodies[r]).find((x): x is WallThicknessReading => x !== undefined)
    // a body narrower than two of the house's walls is the thin-body pass's to decide (N7-P2R): it reads the plan across
    // the band, the printed chains and the elevations before it builds thin walls; its faces alone do not bypass that
    const thinAtHouse = Math.min(b.x1 - b.x0, b.z1 - b.z0) < 2 * T - 1e-6
    if (read && thinAtHouse) bodyWalls.push({ massId: id, reading: read, applied: false, why: `narrower than two of the house's ${T.toFixed(2)} m walls: left to the thin-body adjudication, which reads its walls itself` })
    const ownWall = read && !thinAtHouse ? read : undefined
    if (ownWall) {
      bodyWalls.push({ massId: id, reading: ownWall, applied: true })
      for (const p of pieces) if (p.pieceOf === id) p.wallThicknessM = round6(ownWall.m)
      step({ stage: 'massing', what: `${id}'s exterior wall, ${ownWall.m.toFixed(2)} m`, method: 'DIRECT', detail: ownWall.why, inputs: ownWall.faces.length, outputs: 1 })
    }
    return { id, role: m.role === 'MAIN' ? 'MAIN' : 'ATTACHED', x0: round6(b.x0), z0: round6(z0), x1: round6(b.x1), z1: round6(z1), storeys, featureId, sourceMassId: m.id, ...(storeyRects.length > 0 ? { storeyRects } : {}), ...(facesOpen.length > 0 ? { outerFacesOpen: facesOpen } : {}), ...(ownWall ? { wallThicknessM: round6(ownWall.m) } : {}) }
  })
  masses.push(...pieces)
  const narrowed = options.diagnostics?.narrowMass
  if (narrowed) {
    const m = masses.find((x) => x.id === narrowed.id)
    // keep `keepM` of the body measured from the side named: the far side is lost, as cells that stop short lose it
    if (m) Object.assign(m, narrowed.side === 'WEST' ? { x1: round6(m.x0 + narrowed.keepM) } : narrowed.side === 'EAST' ? { x0: round6(m.x1 - narrowed.keepM) } : narrowed.side === 'FRONT' ? { z1: round6(m.z0 + narrowed.keepM) } : { z0: round6(m.z1 - narrowed.keepM) })
  }
  const main = masses.find((m) => m.role === 'MAIN') ?? masses[0]
  const topStorey = Math.max(...main.storeys)

  // Levels.
  // SHAPE-LIVE-01: a ridge whose label was not read, measured where the section draws it (`section-datums.ts`): on the
  // scale the printed datums give, at the stated pitch. Measured on the drawing, not printed: SOURCE_DERIVED.
  const pitchSupport = layout.roofSupports.find((r) => r.massId === main.sourceMassId)
  const drawnApex =
    levels.topDatum === undefined && levels.topRefused && sectionRaster && pitchSupport?.pitchDeg && (pitchSupport.authority === 'PUBLISHED_SPECIFICATION' || pitchSupport.authority === 'PRINTED_ANGLE') && pitchSupport.kind !== 'FLAT' && pitchSupport.kind !== 'UNKNOWN'
      ? readDrawnApex(sectionRaster, levels.topRefused.datums, pitchSupport.pitchDeg.value, { topRefused: true })
      : undefined
  if (drawnApex) step({ stage: 'roof', what: 'the ridge datum, measured on the section drawing', method: 'DIRECT', detail: drawnApex.why, inputs: levels.topRefused?.datums.length ?? 0, outputs: 1 })
  const ridgeY = levels.topDatum ?? drawnApex?.ridgeY
  const levelsV2: BuildingV2['levels'] = []
  // 005L (council B5L-6): a storey's datum is found by its index from the ground floor's, not by its place in the
  // main body's list — a basement below the ground floor is not the ground floor's datum — and the levels are every
  // body's storeys, not the main body's alone: a basement under the garage is a level too.
  const groundAt = Math.max(0, levels.floors.findIndex((v) => Math.abs(v) < 0.05))
  const datumOf = (s: number): number => {
    const k = groundAt + s
    if (k >= 0 && k < levels.floors.length) return levels.floors[k]
    if (k < 0) return round6((levels.floors[0] ?? 0) - CONVENTIONS.storeyHeight * -k)
    return round6((levels.floors[levels.floors.length - 1] ?? 0) + CONVENTIONS.storeyHeight * (k - levels.floors.length + 1))
  }
  // 005T-N3: without a printed ridge, a gable (EXTERIOR-COMPLETE: or a hip) the page specifies may take an approximate ridge from its printed knee
  // wall and pitch, checked against the published building height (`roof-datum.ts`). It feeds the roof and the top
  // storey only; the elevations stay registered on printed datums alone.
  const mainSupport = layout.roofSupports.find((r) => r.massId === main.sourceMassId)
  const { result: approximateRidge, axis: approximateAxis } = ridgeForUnmeasuredAxis({
    printedRidgeY: ridgeY,
    roof: mainSupport ? { kind: mainSupport.kind, pitchDeg: mainSupport.pitchDeg?.value, pitchAuthority: mainSupport.authority, ridgeAxis: mainSupport.ridgeAxis } : undefined,
    body: main,
    topFloorY: datumOf(topStorey),
    topFloorPrinted: levels.measured && groundAt + topStorey < levels.floors.length && levels.floorBasis[groundAt + topStorey] !== 'CONVENTION',
    metrics,
    publishedFacts: options.publishedAreas ?? [],
    printedTerrainY,
    // v3.51: a house of one storey — no storey above the ground one in any body, no upper or attic plan — carries its roof on that storey's walls
    ...(topStorey === 0 && masses.every((m) => Math.max(...m.storeys) === 0) && !planStoreyRoles.has('UPPER') && !planStoreyRoles.has('ATTIC') ? { singleStoreyWalls: { heightM: levels.heights[groundAt] ?? CONVENTIONS.storeyHeight, printed: levels.measured && levels.heightBasis[groundAt] === 'PRINTED_DIFFERENCE' } } : {}),
    // B1 (A1 #7): a house of more storeys, or one whose page prints no height, keeps an approximate roof datum
    ...(options.approximatePlan !== 'OFF' ? { upperWalls: { role: planStoreyRoles.has('ATTIC') ? ('ATTIC' as const) : ('FULL' as const), heightM: levels.heights[groundAt + topStorey] ?? CONVENTIONS.storeyHeight, printed: levels.measured && levels.heightBasis[groundAt + topStorey] === 'PRINTED_DIFFERENCE', ...(levels.eaves !== undefined ? { sectionEavesY: levels.eaves } : {}) } } : {}),
  }, options.approximatePlan !== 'OFF' && levels.eaves === undefined && mainSupport?.eaveLevelM === undefined && mainSupport?.ridgeLevelM === undefined)
  const roofDatum = approximateRidge.ok ? approximateRidge.datum : undefined
  const roofRidgeY = ridgeY ?? roofDatum?.ridgeY
  if (roofDatum) {
    gap({ what: 'the ridge height of the main roof', reason: `not printed: ${roofDatum.why}`, status: 'AMBIGUOUS', observationIds: [], evidenceIds: roofDatum.evidenceIds })
    step({ stage: 'roof', what: roofDatum.eavesBasis === 'SINGLE_STOREY_WALLS' ? 'an approximate ridge datum from the single storey\'s walls, the pitch and the span' : roofDatum.eavesBasis === 'PRINTED_KNEE_WALL' ? 'an approximate ridge datum from the knee wall, the pitch and the span' : `an approximate ridge datum (${roofDatum.eavesBasis}${roofDatum.checked ? '' : ', unchecked'}), the pitch and the span`, method: 'DIRECT', detail: roofDatum.why, inputs: roofDatum.evidenceIds.length + 1, outputs: 1 })
  }
  const levelStoreys = [...new Set(masses.flatMap((m) => m.storeys))].sort((a, b) => a - b)
  // v3.51 (C1a): what each storey's elevation and height rest on, for the result's own summary
  const levelBases = new Map<number, { elevation: LevelBasis; height: HeightBasis }>()
  levelStoreys.forEach((index, i) => {
    const elevation = datumOf(index)
    // A storey's walls stop at the floor of the storey above. A section that prints one floor, the eaves and the
    // ridge states the TOP storey's wall height; when the plans show a storey over that floor, the eaves are that
    // storey's, and the one below it rises only to where the storey above begins.
    const above = i + 1 < levelStoreys.length ? datumOf(levelStoreys[i + 1]) : undefined
    const printed = levels.heights[groundAt + index] ?? CONVENTIONS.storeyHeight
    const clipped = above !== undefined && printed > above - elevation + 1e-6
    const stated = clipped ? round6(above - elevation) : printed
    // v3.51 (C1a): each property its own authority. An elevation is printed only where its own datum is; a height is
    // at best derived (the gap between two printed datums); a conventional or repeated value is an assumption even in a
    // bundle the section measured — two printed datums make neither the 2.80 m between them nor an extrapolated floor
    // a reading.
    const k = groundAt + index
    const elevationBasis: LevelBasis = k >= 0 && k < levels.floors.length ? levels.floorBasis[k] : 'CONVENTION'
    const aboveBasis: LevelBasis | undefined = above === undefined ? undefined : ((): LevelBasis => { const ka = groundAt + (levelStoreys[i + 1] as number); return ka >= 0 && ka < levels.floors.length ? levels.floorBasis[ka] : 'CONVENTION' })()
    const heightBasis: HeightBasis = clipped ? (elevationBasis !== 'CONVENTION' && aboveBasis !== 'CONVENTION' ? 'PRINTED_DIFFERENCE' : 'CONVENTION') : k >= 0 && k < levels.heights.length ? levels.heightBasis[k] : 'CONVENTION'
    const elevationProvenance: ProvenanceStatus = elevationBasis === 'PRINTED' ? 'SOURCE_EXACT' : elevationBasis === 'DATUM_ZERO' ? 'SOURCE_DERIVED' : 'ASSUMED_FOR_RENDERING'
    const heightProvenance: ProvenanceStatus = heightBasis === 'PRINTED_DIFFERENCE' && elevationBasis !== 'CONVENTION' ? 'SOURCE_DERIVED' : 'ASSUMED_FOR_RENDERING'
    levelBases.set(index, { elevation: elevationBasis, height: heightProvenance === 'SOURCE_DERIVED' ? 'PRINTED_DIFFERENCE' : heightBasis === 'REPEATED_BELOW' ? 'REPEATED_BELOW' : 'CONVENTION' })
    const pitched = layout.roofSupports.some((r) => r.massId === main.sourceMassId && r.kind !== 'FLAT' && r.kind !== 'UNKNOWN')
    const height = index === topStorey && pitched && roofRidgeY !== undefined && roofRidgeY > elevation + stated ? round6(roofRidgeY - elevation) : round6(stated)
    const levelWhy = `elevation: ${elevationBasis === 'PRINTED' ? 'a printed level datum on the section' : elevationBasis === 'DATUM_ZERO' ? 'the ±0,00 the printed datums are measured from (its own mark not read)' : 'not printed: the storey below plus a conventional storey height'}; height: ${heightProvenance === 'SOURCE_DERIVED' ? 'the gap between two printed datums' : heightBasis === 'REPEATED_BELOW' ? "not printed: the storey below's height taken again" : `not printed: a conventional ${CONVENTIONS.storeyHeight.toFixed(2)} m storey`}`
    const unresolvedLevel = [...(elevationProvenance === 'ASSUMED_FOR_RENDERING' ? ['elevation'] : []), ...(heightProvenance === 'ASSUMED_FOR_RENDERING' ? ['height'] : [])]
    // v3.51 C1b: the ground storey under a printed floor carries its clear height and the slab band over it, each with
    // its own authority — the printed dimension, or the assumed 2.72 m clear height
    const slabParams = k === groundFloorAt && i + 1 < levelStoreys.length && levels.floors.length > groundFloorAt + 1
      ? clearHeight.accepted
        ? { params: { clearHeight: { value: clearHeight.accepted.clearHeightM, low: clearHeight.accepted.clearHeightM - 0.01, high: clearHeight.accepted.clearHeightM + 0.01 }, slabBand: { value: slabT, low: slabT - 0.02, high: slabT + 0.02 } }, provenance: { clearHeight: 'SOURCE_EXACT' as const, slabBand: 'SOURCE_DERIVED' as const }, unresolved: [] as string[], why: `; clear height ${clearHeight.accepted.clearHeightM.toFixed(2)} m: the section's printed dimension; slab band ${slabT.toFixed(2)} m: the printed floor above less it` }
        : { params: { clearHeight: { value: round6(stated - slabT), low: round6(stated - slabT) - 0.1, high: round6(stated - slabT) + 0.1 }, slabBand: { value: slabT, low: slabT - 0.1, high: slabT + 0.1 } }, provenance: { clearHeight: 'ASSUMED_FOR_RENDERING' as const, slabBand: 'ASSUMED_FOR_RENDERING' as const }, unresolved: ['clearHeight', 'slabBand'], why: `; clear height and slab band: not read from the section (an assumed ${ASSUMED_CLEAR_HEIGHT_M.toFixed(2)} m clear height)` }
      : undefined
    const featureId = feature('LEVEL', `level-${index}`, { elevation: { value: elevation, low: elevation - 0.02, high: elevation + 0.02 }, height: { value: stated, low: stated - 0.05, high: stated + 0.05 }, ...(slabParams?.params ?? {}) }, sectionFrame && elevationBasis !== 'CONVENTION' ? [sighting(sectionFrame, `level datum of storey ${index}`, 0.9, [])] : [], elevationProvenance, `${levelWhy}${slabParams?.why ?? ''}`, { printed: elevationBasis === 'PRINTED', unresolvedProperties: [...unresolvedLevel, ...(slabParams?.unresolved ?? [])], parameterProvenance: { elevation: elevationProvenance, height: heightProvenance, ...(slabParams?.provenance ?? {}) } })
    if (slabParams && clearHeight.accepted) record({ evidenceId: clearHeight.accepted.evidenceId, evidenceKind: 'METRIC', what: `the ground storey's clear height ${clearHeight.accepted.clearHeightM.toFixed(2)} m on the section`, authority: 'HIGH', featureId, disposition: 'USED_IN_MODEL', reason: 'the ground storey walls under the slab, and the slab band to the printed floor above', stage: 'METRIC_SOLVE' })
    levelsV2.push({ index, id: `lvl-${i}`, elevation, height, wallTop: round6(elevation + stated), featureId })
  })
  for (const e of levels.evidenceIds) record({ evidenceId: e, evidenceKind: 'METRIC', what: 'a level datum', authority: 'HIGH', featureId: levelsV2[0]?.featureId, disposition: 'USED_IN_MODEL', reason: 'the storey levels and the ridge', stage: 'METRIC_SOLVE' })
  // v3.51 C1b: what the section's vertical dimensions were, for this relation, when not taken
  for (const o of clearHeight.outcomes) {
    if (!o.rejected || o.candidate.evidenceId === clearHeight.accepted?.evidenceId) continue
    const why = CLEAR_HEIGHT_REJECTION_WHY[o.rejected]
    if (!why) continue
    record({ evidenceId: o.candidate.evidenceId, evidenceKind: 'METRIC', what: `a vertical dimension ${o.candidate.valueM.toFixed(2)} m on the section`, authority: 'HIGH', disposition: why.disposition, reason: `${why.reason}${o.bandM !== undefined ? ` (band ${o.bandM.toFixed(2)} m)` : ''}`, stage: 'METRIC_SOLVE' })
  }
  const levelOf = (index: number) => levelsV2.find((l) => l.index === index)

  // Plan frames per storey.
  const planFrames: PlanFrameV2[] = []
  const planByStorey = new Map<number, { plan: PlanReading; frame: PlanFrameV2; raster: Raster }>()
  // 005L (council B5L-2): the storey a plan is of is the layout's, which ranks the storeys the plans show — an attic
  // over an upper floor is storey 2, not 1.
  const storeyIndexOf = (plan: PlanReading): number => draft.storeys.find((x) => x.frameIds.includes(plan.frame.id))?.index ?? ({ BASEMENT: -1, GROUND: 0, UPPER: 1, ATTIC: 1, ROOF: 2 })[plan.storey] ?? 0
  for (const plan of draft.plans) {
    const raster = options.raster(plan.frame)
    if (!raster) continue
    const index = storeyIndexOf(plan)
    const isBase = draft.base?.frame.id === plan.frame.id
    let frame = isBase ? planFrameV2(plan, index, world, draft) : undefined
    let why = 'chain-registered base plan'
    if (!frame) {
      // The body this storey covers: the mass reaching it with the largest area.
      // 005L: what this storey's walls stand on is its own footprint, which need not be the whole of any body.
      const covers = masses.filter((m) => m.storeys.includes(index)).map((m) => rectAt(m, index)).sort((a, b) => (b.x1 - b.x0) * (b.z1 - b.z0) - (a.x1 - a.x0) * (a.z1 - a.z0))[0] ?? main
      const byFaces = planFrameByOuterFaces(plan, index, world, { x0: covers.x0, z0: covers.z0, x1: covers.x1, z1: covers.z1 }, raster)
      const aligned = planFrameV2(plan, index, world, draft)
      // 005L (council B5L-5): where the layout's registration rests on a scale the drawings state (both plans' chains,
      // or the scale both print), the outer faces refine it only where they agree with it in scale. Faces fitted to the
      // wrong rectangle — the whole of an L outline put on one leg of it — agree with themselves on both axes and are
      // still wrong by the L. A registration fitted from the walls alone states nothing the faces must yield to.
      const statedBasis = ['STATED', 'PRINTED_SCALE'].includes(draft.alignments.get(plan.frame.id)?.basis ?? '')
      const agrees = !aligned || !byFaces || !statedBasis || Math.abs(byFaces.mppX / aligned.mppX - 1) <= PLAN_FRAME_SCALE_AGREEMENT
      // 005W-N1: faces that fit no scale of their own, on a sheet drawn exactly like the base plan's, take the base frame.
      const baseEntry = draft.base ? planByStorey.get(storeyIndexOf(draft.plans.find((p) => p.frame.id === draft.base?.frame.id) ?? plan)) : undefined
      const sameSheet = !byFaces && !statedBasis && baseEntry && baseEntry.plan.frame.id !== plan.frame.id ? planFrameBySameSheet(plan, index, raster, baseEntry) : undefined
      frame = byFaces && agrees ? byFaces : sameSheet ?? aligned
      why = byFaces && agrees ? byFaces.why : sameSheet ? sameSheet.why : byFaces ? `its outer wall faces would put it at ${byFaces.mppX} m/px against the ${aligned?.mppX} m/px its registration onto the plan below states; the registration stands` : 'no outer faces found'
    }
    if (!frame) {
      gap({ what: `a registration for the storey ${index} plan`, reason: 'neither its chains, its outer faces nor an alignment onto the base plan fixed a scale for it', status: 'MISSING', observationIds: [], evidenceIds: [] })
      continue
    }
    planFrames.push(frame)
    planByStorey.set(index, { plan, frame, raster })
    step({ stage: 'registration', what: `storey ${index} plan registered`, method: 'DIRECT', detail: `${frame.mppX} m/px; ${why}`, inputs: 1, outputs: 1 })
    // LINK-F1: the anchors of the one frame the base plan is mapped through, and the statements it would not bend for
    const ladders = isBase ? draft.frame?.ladders : undefined
    if (ladders) {
      const axes = [['X', ladders.x], ['Z', ladders.z]] as const
      const counted = axes.map(([a, l]) => `${a}: ${l.anchors.filter((x) => x.disposition === 'PINNED').length} pinned, ${l.anchors.filter((x) => x.disposition.startsWith('REJECTED')).length} rejected, ${l.anchors.filter((x) => x.disposition === 'NOT_PRINTED').length} not printed`)
      const rejected = axes.flatMap(([a, l]) => l.anchors.filter((x) => x.disposition.startsWith('REJECTED')).map((x) => `${a} ${x.metres} m over px ${x.fromPx}..${x.toPx} (${x.chainIds.join(',')}): ${x.residualPx} px against the longer statements, ${x.allowedPx} px allowed (${x.disposition})`))
      step({ stage: 'registration', what: 'the base plan’s shared frame (chain ladders)', method: 'DIRECT', detail: `sheet scale ${draft.frame?.metresPerPixelX} × ${draft.frame?.metresPerPixelY} m/px (registration ${plan.registration?.metresPerPixelX} × ${plan.registration?.metresPerPixelY}); ${counted.join('; ')}${rejected.length > 0 ? `; rejected: ${rejected.join('; ')}` : ''}`, inputs: axes.reduce((n, [, l]) => n + l.anchors.length, 0), outputs: axes.reduce((n, [, l]) => n + l.anchors.filter((x) => x.disposition === 'PINNED').length, 0) })
    }
  }

  trace({ phase: 'REGISTRATION', substage: 'PLAN_REGISTRATION', status: planFrames.length === draft.plans.length ? 'PASSED' : 'DEGRADED', counts: { plans: draft.plans.length, registered: planFrames.length }, ...(planFrames.length === draft.plans.length ? {} : { reasonCode: 'PLAN_STOREY_ALIGNMENT_FAILED' }) })

  // Elevation registrations (v2): silhouettes from the 03R extents, scales from the plan width and the ridge datum.
  const terrain = printedTerrainY
  const { registrations: legacy, refused: legacyRefused } = registerElevationFrames(graph, { width: main.x1 - main.x0 + masses.filter((m) => m.id !== main.id).reduce((a, m) => a + Math.max(0, m.x1 - main.x1) + Math.max(0, main.x0 - m.x0), 0), depth: world.walled.z1 - world.walled.z0, totalHeight: ridgeY ?? levelsV2[levelsV2.length - 1].wallTop }, keep, options.raster)
  const elevations: ElevationRegistrationV2[] = []
  const views: Array<{ view: ElevationFrameV2; raster: Raster }> = []
  /** 005W: elevations registered on the walls' band alone (005V-N4): read for the openings of their facade, nothing else. */
  const openingOnlyViews: Array<{ view: ElevationFrameV2; raster: Raster; bandOnly: true }> = []
  /** 005W-N1: the band registrations behind those views, by frame, so a side decision can move them to the other wall. */
  const bandRegistrations = new Map<string, ElevationRegistrationV2>()
  /** 005W-N1: side views re-registered at the sheet scale of the front or rear, read in their place for the openings. */
  const openingViewOverrides = new Map<string, { view: ElevationFrameV2; raster: Raster; bandOnly: true }>()
  /** Sky masks of the elevation rasters, computed once per raster. */
  const skyMasks = new Map<Raster, Mask>()
  const sideEaves = layout.roofSupports.find((r) => r.massId === main.sourceMassId)?.overhangM?.value ?? 0
  // 005Y: the eaves projection the section draws, read before the renders are registered: a render's silhouette spans
  // the walls plus the eaves, and registering it on the walls alone misses it. The span across the ridge is the
  // layout's axis here; the roof (G1) reads it again on its own footprint when the renders decide the other axis.
  const sectionEaves = ((): ReturnType<typeof readEavesOverhang> => {
    const raster = sectionFrame ? options.raster(sectionFrame) : undefined
    const sup = layout.roofSupports.find((r) => r.massId === main.sourceMassId)
    if (!sectionFrame || !raster || !sup || !sup.pitchDeg || sup.kind === 'FLAT' || sup.kind === 'UNKNOWN') return undefined
    const across = (sup.ridgeAxis ?? 'Z') === 'X' ? main.z1 - main.z0 : main.x1 - main.x0
    return readEavesOverhang(raster, across, { pitchDeg: sup.pitchDeg.value, thicknessM: CONVENTIONS.roofThickness }, undefined, options.debug)
  })()
  /** N7-P2 (A): why an elevation the 03R pass saw was not registered here, by frame. */
  const viewRefusals = new Map<string, string>()
  /** v3.54.15: the views the ridge datum could not hang (see the corner registrations below). */
  const ridgeRefusedIds = new Set<string>()
  for (const r of legacy) {
    if (!r.side) {
      viewRefusals.set(r.frameId, `no side could be assigned to it${r.sideWhy ? `: ${r.sideWhy}` : ''}`)
      continue
    }
    const frame = frameById.get(r.frameId)
    const raster = frame ? options.raster(frame) : undefined
    if (!frame || !raster || ridgeY === undefined) {
      viewRefusals.set(r.frameId, !raster ? 'its pixels were not available' : 'no ridge datum was read from a section, and an elevation is hung from it')
      continue
    }
    let reg = registerElevationV2({ id: r.frameId, assetId: r.assetId }, r.extent, r.side, r.sideConfidence, r.sideWhy, world, ridgeY, sideEaves, terrain, false, sectionEaves?.overhangM, options.elevationVerticalFromDatums === true)
    options.debug?.(`elevation-registration ${r.side} ${r.frameId} extent ${r.extent.x0},${r.extent.y0}..${r.extent.x1},${r.extent.y1} ridge ${ridgeY} terrain ${terrain} -> ${reg ? `${reg.mpp} m/px ground ${reg.bottomY}` : 'none'}`)
    // EXTERIOR-COMPLETE: a silhouette that fits no span may draw the unit beside its faded neighbour (`twin-elevation.ts`):
    // the unit's half is registered as a silhouette would be, and taken only when it fits.
    if (!reg) {
      const twin = readTwinHalf(raster, r.extent)
      const half = twin ? registerElevationV2({ id: r.frameId, assetId: r.assetId }, twin.extent, r.side, r.sideConfidence, r.sideWhy, world, ridgeY, sideEaves, terrain, false, sectionEaves?.overhangM, options.elevationVerticalFromDatums === true) : undefined
      options.debug?.(`twin-elevation ${r.side} ${r.frameId}: ${twin ? `${twin.half} half ${twin.extent.x0}..${twin.extent.x1} (spreads ${twin.spreads.join('/')}) -> ${half ? `${half.mpp} m/px ground ${half.bottomY}` : 'none'}` : 'not a pair'}`)
      if (twin && half) reg = { ...half, why: `${half.why}; ${twin.why}` }
    }
    // EXTERIOR-COMPLETE (Bakopy): a render set before trees measures no outline from its straight edges — the apex and
    // a gable's far side against the crowns are lost. The silhouette is measured again against the sky and the vegetation
    // behind it (`elevation-background.ts`), the ground kept, and taken only when it fits a span as any silhouette must.
    if (!reg) {
      let mask = skyMasks.get(raster)
      if (!mask) {
        mask = skyMask(raster)
        skyMasks.set(raster, mask)
      }
      const outline = silhouetteOverBackground(raster, mask, r.extent.y1)
      const again = outline ? registerElevationV2({ id: r.frameId, assetId: r.assetId }, outline.extent, r.side, r.sideConfidence, r.sideWhy, world, ridgeY, sideEaves, terrain, false, sectionEaves?.overhangM, options.elevationVerticalFromDatums === true) : undefined
      options.debug?.(`elevation-registration ${r.side} ${r.frameId} over the background: ${outline ? `${outline.extent.x0},${outline.extent.y0}..${outline.extent.x1},${outline.extent.y1}` : 'none'} -> ${again ? `${again.mpp} m/px ground ${again.bottomY}` : 'none'}`)
      if (outline && again) reg = { ...again, why: `${again.why}; ${outline.why}` }
    }
    // 005V-N4: a silhouette that fits no span of the house may take in what stands beside it (a pergola) or a roof's
    // overhang. The walls are then looked for as a repeated band of neutral pixels across the silhouette, scaled by the
    // walled width alone; the apex stays the ridge datum, and only a band whose ground then lands on the terrain within
    // the same tolerance is taken (the one that lands nearest). The openings are not used to choose it.
    if (!reg) {
      // 005W: a view registered on the walls' band feeds the openings of its facade only. The roof, the rooflights,
      // the chimneys and the wall finish keep to views the silhouette registered: the band says where the walls are, not
      // where the roof's outline or the render's colours sit.
      // 005Y-N5 (C5): where the silhouette's top is not the roof's (a roof traced as background), the band is also tried
      // with the ridge datum on the top of what stands over it; the ground decides between the two, as between bands.
      let mask = skyMasks.get(raster)
      const walled = neutralBands(raster, r.extent)
        .filter((b) => b.share >= WALL_BAND_MIN_SHARE && b.x1 - b.x0 >= WALL_BAND_MIN_WIDTH * (r.extent.x1 - r.extent.x0))
        .flatMap((b) => {
          if (!mask) {
            mask = skyMask(raster)
            skyMasks.set(raster, mask)
          }
          const roofTop = roofTopOverBand(mask, r.extent.y0, r.extent.y1, b.x0, b.x1)
          return [{ y0: r.extent.y0, why: '' }, ...(roofTop ? [{ y0: roofTop.row, why: `; apex taken at row ${roofTop.row}: ${roofTop.why}` }] : [])].map((top) => ({ b, reg: registerElevationV2({ id: r.frameId, assetId: r.assetId }, { ...r.extent, x0: b.x0, x1: b.x1, y0: top.y0 }, r.side as 'FRONT' | 'REAR' | 'LEFT' | 'RIGHT', r.sideConfidence, `${r.sideWhy}; scaled on the walls' band, columns ${b.x0}..${b.x1} of the silhouette's ${r.extent.x0}..${r.extent.x1} (${b.rows} rows)${top.why}`, world, ridgeY, sideEaves, terrain, true) }))
        })
        .filter((c): c is { b: { x0: number; x1: number; rows: number; share: number; y0: number; y1: number }; reg: NonNullable<ReturnType<typeof registerElevationV2>> } => c.reg !== undefined)
        .sort((a, b) => a.reg.anisotropyCheck - b.reg.anisotropyCheck)
      options.debug?.(`wall-bands ${r.side} ${r.frameId} -> ${walled.map((c) => `${c.b.x0}..${c.b.x1}@${c.reg.extent.y0}:${c.reg.anisotropyCheck.toFixed(3)}`).join(' ')}`)
      const band = walled[0]?.reg
      if (band) {
        openingOnlyViews.push({ view: elevationFrameFromV2(band, world), raster, bandOnly: true })
        bandRegistrations.set(band.frameId, band)
        step({ stage: 'registration', what: `the ${r.side.toLowerCase()} elevation registered on its walls' band, for its openings only`, method: 'DIRECT', detail: `${band.mpp} m/px, ground at ${band.bottomY} (${band.spanWhy})`, inputs: 1, outputs: 1 })
        continue
      }
    }
    if (!reg) {
      gap({ what: `a v2 registration for the ${r.side.toLowerCase()} elevation`, reason: 'its silhouette fits neither the walled nor the characteristic span with the ridge at its apex', status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
      viewRefusals.set(r.frameId, 'its silhouette fits neither the walled nor the characteristic span with the ridge at its apex, and no wall band of it lands the ground on the terrain')
      ridgeRefusedIds.add(r.frameId)
      continue
    }
    elevations.push(reg)
    views.push({ view: elevationFrameFromV2(reg, world), raster })
    for (const o of graph.observations.filter((x) => x.frameId === r.frameId && (x.kind === 'SILHOUETTE' || x.kind === 'MASS_REGION'))) record({ evidenceId: o.id, evidenceKind: 'OBSERVATION', what: `${o.kind} on the ${r.side.toLowerCase()} render`, authority: 'MEDIUM', disposition: 'USED_AS_CORROBORATION', reason: 'the silhouette the render was registered by; every feature read on the render rests on it', stage: 'REGISTRATION' })
  }
  // 005Y-N2: one house stands on one ground. A view registered on its walls' band takes its width from the band and its
  // height from the apex on the ridge datum; where its ground lands more than 0.3 m from where the house's other
  // registered views (at least two) put it — their median — the apex it was hung from is not the ridge, and its
  // heights are not read: the view is left out, and named.
  for (let i = openingOnlyViews.length - 1; i >= 0; i -= 1) {
    const own = bandRegistrations.get(openingOnlyViews[i].view.registration.frameId)
    if (!own) continue
    const others = [...elevations, ...[...bandRegistrations.values()].filter((b) => b.frameId !== own.frameId)].map((r) => r.bottomY).sort((a, b) => a - b)
    if (others.length < 2) continue
    const median = others.length % 2 === 1 ? others[(others.length - 1) / 2] : (others[others.length / 2 - 1] + others[others.length / 2]) / 2
    if (Math.abs(own.bottomY - median) <= 0.3) continue
    openingOnlyViews.splice(i, 1)
    bandRegistrations.delete(own.frameId)
    viewRefusals.set(own.frameId, `registered on its walls' band it puts the ground at ${own.bottomY.toFixed(2)} m against ${median.toFixed(2)} m from the house's other views`)
    gap({ what: `the heights of the openings on the ${own.side.toLowerCase()} elevation`, reason: `registered on its walls' band, it puts the ground at ${own.bottomY.toFixed(2)} m where the house's other ${others.length} registered views put it at ${median.toFixed(2)} m: its apex is not on the ridge datum, and the view is not read`, status: 'REFUSED', observationIds: [], evidenceIds: [] })
  }
  // 005Y-N3 (H5): the same ground test for the views the silhouette registered. Hung from the ridge datum at the
  // silhouette's top row, a view whose top row is not the ridge (a gable's apex too narrow to start the silhouette)
  // puts the ground off. Near the apex its heights hold (a roof's outline, a chimney's top); low on the wall they are off
  // by the ground's error, so its openings' heights are not read: the printed callout and the convention stand there,
  // and the view is named. The ground is the printed terrain datum where the section gives one; without it, the views
  // that agree with each other, when they outnumber the ones that do not — a tie decides nothing.
  const openingHeightRefused = new Set<string>()
  for (const { frameId, reason } of viewGroundRefusals(elevations, [...bandRegistrations.values()], terrain)) {
    const own = elevations.find((e) => e.frameId === frameId)
    if (!own) continue
    openingHeightRefused.add(frameId)
    gap({ what: `the heights of the openings on the ${own.side.toLowerCase()} elevation`, reason: `registered on its silhouette from the ridge datum, ${reason}: its top row is not the ridge, and heights low on its walls are not read (its roof outline and chimneys, near the datum, still are)`, status: 'REFUSED', observationIds: [], evidenceIds: [] })
    options.featureTrace?.({ kind: 'VIEW_OPENING_HEIGHTS_REFUSED', frameId, side: own.side, groundY: own.bottomY, terrainY: terrain ?? null, decision: 'REFUSED', reason })
  }
  // N7-P2 (B): without a ridge datum no view is hung vertically. Its horizontal registration still stands on two anchors
  // the model does not supply: the wall band's two ends are the walled span the plan measures. Such a view is read for
  // where the openings are along the facade and how wide — never for their heights (its ground row is the drawn terrain
  // line, the plinth unknown) — and for nothing else.
  // v3.54.15: a datum the house gains must not cost it a view. A view the ridge datum could not hang (its silhouette
  // fits no span with the ridge at its apex, and no wall band of it lands on the terrain) is registered as it was before
  // there was a datum: on its wall band's ends, for positions along the facade only, and named as such.
  const cornerRegistrations: ElevationRegistrationV2[] = []
  const ridgeRefused = (frameId: string): boolean => ridgeY !== undefined && ridgeRefusedIds.has(frameId)
  if (ridgeY === undefined || legacy.some((r) => r.side && ridgeRefused(r.frameId))) {
    for (const r of legacy) {
      if (!r.side) continue
      if (ridgeY !== undefined && !ridgeRefused(r.frameId)) continue
      if (ridgeY !== undefined && elevations.some((e) => e.side === r.side)) continue
      const refusedBy = ridgeY === undefined ? undefined : viewRefusals.get(r.frameId)
      const frame = frameById.get(r.frameId)
      const raster = frame ? options.raster(frame) : undefined
      if (!frame || !raster) continue
      const allBands = neutralBands(raster, r.extent)
      let band = allBands
        .filter((b) => b.share >= WALL_BAND_MIN_SHARE && b.x1 - b.x0 >= WALL_BAND_MIN_WIDTH * (r.extent.x1 - r.extent.x0))
        .sort((a, b) => b.x1 - b.x0 - (a.x1 - a.x0) || a.x0 - b.x0)[0]
      options.debug?.(`corner-registration ${r.side} ${r.frameId} extent ${r.extent.x0},${r.extent.y0}..${r.extent.x1},${r.extent.y1} bands ${allBands.map((b) => `${b.x0}..${b.x1}@${b.share.toFixed(2)}`).join(' ')} -> ${band ? `${band.x0}..${band.x1}` : 'none'}`)
      if (!band) {
        viewRefusals.set(r.frameId, refusedBy ? `${refusedBy}; nor a band of wall across its silhouette to register its walls\u2019 ends on` : 'no ridge datum to hang it from, and no band of wall across its silhouette to register its walls\u2019 ends on')
        continue
      }
      if (refusedBy) viewRefusals.delete(r.frameId)
      const frontRear = r.side === 'FRONT' || r.side === 'REAR'
      const span = frontRear ? { a0: world.walled.x0, a1: world.walled.x1 } : { a0: world.walled.z0, a1: world.walled.z1 }
      // If the wall run would make the estimated roof nearly twice the
      // drawn height, check for a faded neighbouring half. Keep the whole
      // run unless the visible half independently restores the aspect ratio.
      if (frontRear && roofDatum) {
        const height = r.extent.y1 - r.extent.y0
        const rise = roofDatum.ridgeY - (terrain ?? 0)
        const ratio = (band.x1 - band.x0) * rise / ((span.a1 - span.a0) * height)
        const twin = ratio > 1.65 && ratio < 2.4 ? readTwinHalf(raster, { ...r.extent, x0: band.x0, x1: band.x1 }) : undefined
        if (twin) {
          band = { ...band, x0: twin.extent.x0, x1: twin.extent.x1 }
          step({ stage: 'registration', what: 'the sheltered unit of a paired elevation', method: 'DISCRETE_SELECTION', detail: twin.why, inputs: 2, outputs: 1 })
        }
      }
      const mpp = round6((span.a1 - span.a0) / (band.x1 - band.x0))
      const alongSign: 1 | -1 = r.side === 'FRONT' || r.side === 'RIGHT' ? 1 : -1
      const groundY = terrain ?? 0
      cornerRegistrations.push({ frameId: r.frameId, assetId: r.assetId, side: r.side, sideConfidence: r.sideConfidence, sideWhy: r.sideWhy, mpp, extent: { ...r.extent, x0: band.x0, x1: band.x1 }, alongAtLeft: round6(alongSign === 1 ? span.a0 : span.a1), alongSign, zeroRow: round6(r.extent.y1 + groundY / mpp), spanM: round6(span.a1 - span.a0), spanWhy: `the ${(span.a1 - span.a0).toFixed(2)} m walled ${frontRear ? 'width' : 'depth'} across the wall band, columns ${band.x0}..${band.x1}`, bottomY: groundY, anisotropyCheck: 0, confidence: round6(Math.min(0.5, r.sideConfidence * 0.6)), why: `${refusedBy ? `the ridge datum could not hang it (${refusedBy})` : 'no ridge datum'}: registered on the wall band's two ends (the walled span the plan measures) for positions along the facade only; the ground row is the drawn terrain line, so no height is read` })
      step({ stage: 'registration', what: `the ${r.side.toLowerCase()} elevation registered on its walls' ends, for positions along the facade only`, method: 'DIRECT', detail: `${mpp} m/px over the ${(span.a1 - span.a0).toFixed(2)} m walled span; ${refusedBy ? 'the ridge datum could not hang it' : 'no ridge datum'}, so no height is read on it`, inputs: 1, outputs: 1 })
    }
  }
  step({ stage: 'registration', what: 'renders registered on the ridge datum', method: 'DIRECT', detail: elevations.map((e) => `${e.side}: ${e.mpp} m/px, ground at ${e.bottomY} (${e.spanWhy})`).join('; ') || 'none', inputs: legacy.length, outputs: elevations.length })
  const viewsOf = (facade: 'FRONT' | 'REAR' | 'WEST' | 'EAST'): Array<{ view: ElevationFrameV2; raster: Raster }> => views.filter((v) => v.view.side === (facade === 'WEST' ? 'LEFT' : facade === 'EAST' ? 'RIGHT' : facade))
  if (ridgeY === undefined && legacy.length > 0) gap({ what: 'a registration for the elevations', reason: 'no ridge datum was read from a section, and the elevations are registered on it', status: 'MISSING', observationIds: [], evidenceIds: [] })
  trace({
    phase: 'REGISTRATION',
    substage: 'ELEVATION_REGISTRATION',
    status: elevations.length > 0 ? 'PASSED' : 'DEGRADED',
    counts: { elevationFrames: legacy.length, registered: elevations.length, ridgeDatum: ridgeY !== undefined },
    ...(elevations.length > 0 ? {} : { reasonCode: ridgeY === undefined ? 'VIEW_REGISTRATION_NO_ANCHORS' : 'ELEVATION_REGISTRATION_FAILED', detail: ridgeY === undefined ? 'no ridge datum was read, and the elevations are registered on it' : 'no elevation silhouette fitted the walled or the characteristic span' }),
  })

  options.onPhase?.('TOPOLOGY')
  // ---------------------------------------------------------------------------
  // G1. the main roof and whether it covers the zones
  // ---------------------------------------------------------------------------
  const support = mainSupport && approximateAxis ? { ...mainSupport, ridgeAxis: approximateAxis } : mainSupport
  let mainRoof: BuildingV2['mainRoof']
  // E13: the section's eaves reading, when it was needed early to tell an eaves' lip from the walls' head
  let earlyEaves: { across: number; reading: ReturnType<typeof readEavesOverhang> } | undefined
  if (support && support.kind !== 'FLAT' && support.kind !== 'UNKNOWN' && support.pitchDeg && roofRidgeY !== undefined) {
    const ridgeY = roofRidgeY
    // Which way the ridge runs is read off the renders: a gable end has an
    // apex at mid-span, a side view a flat top. A view votes only when the
    // difference is unmistakable; the layout's own axis stands when no view
    // does, or when the views disagree.
    const apexVotes: Array<{ side: string; peakM: number; gableEnd: boolean }> = []
    for (const v of views) {
      const extent = v.view.registration.extent
      // The topmost ink in a column: an outline on a line drawing, the roof
      // or a tree on a render. Trees only lower a peak, and a lowered peak
      // only withholds a vote. 005V: the ink is neutral (`topNeutralInkRow`): a render's sky is not.
      // Sampled on the main body's own span, so an attached body in the same
      // view does not move the apex column off the gable.
      const along = v.view.side === 'FRONT' || v.view.side === 'REAR' ? [main.x0, main.x1] : [main.z0, main.z1]
      const at = (f: number): number | undefined => {
        const x = Math.round(v.view.pxOf(along[0] + (along[1] - along[0]) * f))
        if (x < extent.x0 || x > extent.x1) return undefined
        const y = topNeutralInkRow(v.raster, x, Math.max(0, extent.y0 - 4), extent.y1)
        return y === undefined ? undefined : v.view.yOf(y)
      }
      const mid = at(0.5)
      // N8-01: an attached body against the main one at an end of this span stands in the same columns behind that
      // end's slope — a wing's roof running up to the ridge — and its top is not the main roof's: that end does not vote,
      // and the other end alone must show the gable's fall
      const frontRear = v.view.side === 'FRONT' || v.view.side === 'REAR'
      const against = (edge: number): boolean => masses.some((m) => m.id !== main.id && Math.abs((frontRear ? (edge === along[0] ? m.x1 : m.x0) : edge === along[0] ? m.z1 : m.z0) - edge) <= 0.05)
      const ends = [...(against(along[0]) ? [] : [at(0.15)]), ...(against(along[1]) ? [] : [at(0.85)])].filter((y): y is number => y !== undefined)
      const needed = (against(along[0]) ? 0 : 1) + (against(along[1]) ? 0 : 1)
      if (mid === undefined || needed === 0 || ends.length < needed) continue
      const peakM = round6(mid - Math.max(...ends))
      // 005Y: a gable end rises at the pitch across the whole span the view sees, so between 15 % and 50 % of it by
      // 0.35 of the span at the pitch. A hipped roof's eaves side rises too, but only by the hip's run, a trapezoid:
      // with a stated pitch, an apex well short of the full triangle is not a gable end.
      // (A measured pitch is a rise over the layout's span, which the views may turn; only a stated one checks a view.)
      const statedPitch = support.authority === 'PUBLISHED_SPECIFICATION' || support.authority === 'PRINTED_ANGLE'
      const fullRise = statedPitch && support.pitchDeg ? 0.35 * Math.abs(along[1] - along[0]) * Math.tan((support.pitchDeg.value * Math.PI) / 180) : 0
      apexVotes.push({ side: v.view.side, peakM, gableEnd: peakM > 0.6 && (fullRise === 0 || peakM >= 0.75 * fullRise) })
    }
    const { votedAxis, fittedAxis, overturned, ridgeAxis, fallback } = decideRidgeAxis({ apexVotes, layoutAxis: support.ridgeAxis, statedPitchDeg: support.authority === 'PUBLISHED_SPECIFICATION' || support.authority === 'PRINTED_ANGLE' ? support.pitchDeg?.value : undefined, hip: support.kind === 'HIP', spanX: main.x1 - main.x0, spanZ: main.z1 - main.z0 })
    if (overturned && fittedAxis) {
      step({ stage: 'roof', what: 'the ridge axis, from the rise the views measured, over the layout\'s', method: 'DISCRETE_SELECTION', detail: fittedAxis.why, inputs: apexVotes.length, outputs: 1 })
      gap({ what: `which way the ridge runs over ${main.id}`, reason: `the layout's rise test put the ridge along ${support.ridgeAxis}; ${fittedAxis.why}: the views stand`, status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
    } else if (fittedAxis && !support.ridgeAxis) step({ stage: 'roof', what: 'the ridge axis, from the rise the views measured', method: 'DISCRETE_SELECTION', detail: fittedAxis.why, inputs: apexVotes.length, outputs: 1 })
    // v3.45: nothing decided the axis — say how it was settled; a convention is a named gap, geometry a step
    if (fallback) {
      step({ stage: 'roof', what: 'the ridge axis, with no view, fit or layout deciding it', method: 'DIRECT', detail: fallback.why, inputs: apexVotes.length, outputs: 1 })
      if (!fallback.geometric) gap({ what: `which way the ridge runs over ${main.id}`, reason: fallback.why, status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
    }
    options.debug?.(`ridge-axis support ${support.kind}/${support.authority}/${support.why?.slice(0, 160)}; votes ${apexVotes.map((a) => `${a.side}:${a.peakM.toFixed(2)}${a.gableEnd ? '*' : ''}`).join(' ')} voted ${votedAxis ?? '-'} layout ${support.ridgeAxis ?? '-'} fitted ${fittedAxis?.axis ?? '-'} -> ${ridgeAxis}`)
    const ridgeAt = ridgeAxis === 'Z' ? round6((main.x0 + main.x1) / 2) : round6((main.z0 + main.z1) / 2)
    const halfSpan = ridgeAxis === 'Z' ? (main.x1 - main.x0) / 2 : (main.z1 - main.z0) / 2
    // A measured pitch is a rise over the layout's half span; if the views put
    // the ridge the other way, the rise stands and the pitch follows the true span.
    const printedPitch = support.authority === 'PUBLISHED_SPECIFICATION' || support.authority === 'PRINTED_ANGLE'
    const supportHalfSpan = (support.ridgeAxis ?? 'Z') === 'Z' ? (main.x1 - main.x0) / 2 : (main.z1 - main.z0) / 2
    const pitch = !printedPitch && support.ridgeAxis && support.ridgeAxis !== ridgeAxis ? round6((Math.atan((supportHalfSpan * Math.tan((support.pitchDeg.value * Math.PI) / 180)) / halfSpan) * 180) / Math.PI) : support.pitchDeg.value
    const axisWhy = fittedAxis && (overturned || !support.ridgeAxis) ? fittedAxis.why : votedAxis ? `the ${apexVotes.filter((a) => a.gableEnd).map((a) => a.side.toLowerCase()).join(' and ')} render${apexVotes.filter((a) => a.gableEnd).length === 1 ? ' shows' : 's show'} a gable apex (${apexVotes.map((a) => `${a.side.toLowerCase()} ${a.peakM >= 0 ? '+' : ''}${a.peakM.toFixed(2)}`).join(', ')})` : `no render shows an unmistakable apex (${apexVotes.map((a) => `${a.side.toLowerCase()} ${a.peakM.toFixed(2)}`).join(', ') || 'none registered'}); the layout's axis stands`
    const derivedEave = round6(ridgeY - halfSpan * Math.tan((pitch * Math.PI) / 180))
    const eaveY = derivedEave
    const sideViews = views.filter((v) => (ridgeAxis === 'Z' ? v.view.side === 'LEFT' || v.view.side === 'RIGHT' : v.view.side === 'FRONT' || v.view.side === 'REAR'))
    // 005Y: a span registered with the section's eaves is the walls plus the eaves: the eaves are not a zone.
    const zoneVotes = sideViews.map((v) => { const e = elevations.find((x) => x.frameId === v.view.registration.frameId); return (e?.spanM ?? 0) - 2 * (e?.eavesM ?? 0) })
    // What the side views have to exceed is the depth the BODIES already
    // explain, all of them: a wing projecting past the main body widens the
    // view by its own depth, and that is not the roof reaching a zone.
    const bodiesSpan = ridgeAxis === 'Z' ? Math.max(...masses.map((m) => m.z1)) - Math.min(...masses.map((m) => m.z0)) : Math.max(...masses.map((m) => m.x1)) - Math.min(...masses.map((m) => m.x0))
    const walledSpan = Math.max(ridgeAxis === 'Z' ? world.walled.z1 - world.walled.z0 : world.walled.x1 - world.walled.x0, bodiesSpan)
    const coversZones = zoneVotes.length > 0 && zoneVotes.every((s) => s > walledSpan + 0.2)
    const footprint = ridgeAxis === 'Z' ? { x0: main.x0, x1: main.x1, z0: coversZones ? world.envelope.z0 : main.z0, z1: coversZones ? world.envelope.z1 : main.z1 } : { x0: coversZones ? world.envelope.x0 : main.x0, x1: coversZones ? world.envelope.x1 : main.x1, z0: main.z0, z1: main.z1 }
    const sids = sideViews.map((v) => sighting(frameById.get(v.view.registration.frameId) as SourceCoordinateFrame, 'roof silhouette spanning the zones', 0.8))
    if (sectionFrame) sids.push(sighting(sectionFrame, 'roof pitch and ridge', 0.9))
    const featureId = feature('ROOF', 'roof-main', { pitchDeg: { value: pitch, low: pitch - 0.5, high: pitch + 0.5, unit: 'deg' }, ridgeY: { value: ridgeY, low: ridgeY - 0.02, high: ridgeY + 0.02 }, eaveY: { value: eaveY, low: eaveY - 0.05, high: eaveY + 0.05 }, extent: { value: footprint.z1 - footprint.z0, low: footprint.z1 - footprint.z0 - 0.1, high: footprint.z1 - footprint.z0 + 0.1 } }, sids, roofDatum || drawnApex ? 'SOURCE_DERIVED' : support.authority === 'PUBLISHED_SPECIFICATION' || support.authority === 'PRINTED_ANGLE' ? 'SOURCE_EXACT' : 'SOURCE_DERIVED', roofDatum ? `${support.why}; ${roofDatum.why}` : drawnApex ? `${support.why}; ${drawnApex.why}` : support.why, { printed: !roofDatum && !drawnApex, uncertaintyM: roofDatum ? 0.3 : drawnApex ? 0.1 : 0.05, parameterProvenance: { extent: coversZones ? 'SOURCE_CORROBORATED' : 'SOURCE_DERIVED', eaveY: roofDatum ? 'ASSUMED_FOR_RENDERING' : 'SOURCE_DERIVED', ...(roofDatum ? { ridgeY: 'ASSUMED_FOR_RENDERING' } : drawnApex ? { ridgeY: 'SOURCE_DERIVED' } : {}) } })
    mainRoof = { massId: main.id, kind: 'GABLE', pitchDeg: pitch, ridgeAxis, ridgeAt, eaveY, ridgeY, footprint, coversZones, coversZonesWhy: coversZones ? `both side renders span the characteristic depth at the ridge scale, so the roof reaches the outer planes` : 'the side renders span the walled depth only', buildUpVerticalM: round6(Math.max(0.15, eaveY - (levelOf(topStorey)?.wallTop ?? eaveY))), thicknessM: CONVENTIONS.roofThickness, authority: support.authority, featureId, provenance: roofDatum || drawnApex ? 'SOURCE_DERIVED' : support.authority === 'PUBLISHED_SPECIFICATION' || support.authority === 'PRINTED_ANGLE' ? 'SOURCE_EXACT' : 'SOURCE_DERIVED' }
    for (const e of support.evidenceIds) record({ evidenceId: e, evidenceKind: 'METRIC', what: 'the roof pitch statement', authority: 'HIGH', featureId, disposition: 'USED_IN_MODEL', reason: 'the main roof pitch', stage: 'METRIC_SOLVE' })
    step({ stage: 'roof', what: 'the main roof', method: 'DISCRETE_SELECTION', detail: `${pitch}° ${support.kind.toLowerCase()} ridge along ${ridgeAxis} (${axisWhy}), eave ${eaveY}, ${mainRoof.coversZonesWhy}`, inputs: sideViews.length, outputs: 1 })
    // E13 (a development section: the eaves mark printed at the lip, beside a printed knee wall): the mark below the ridge is the walls' head only where the walls
    // stop there. Where the section's own roof lines, drawn at the stated pitch, run past the walls to a lip that mark
    // prints, it marks that lip: the walls run on up under the roof. Read as their head it is a knee wall a metre short
    // of the roof, and a gable's windows are cut under a soffit that is not there. The walls' head is then the roof's
    // underside at the walls; the eaves reading is kept for the roof's details.
    if (sectionFrame && levels.eaves !== undefined) {
      const raster = options.raster(sectionFrame)
      const reg = metrics.coordinateRegistrations.find((r) => r.frameId === sectionFrame.id && r.plane === 'SECTION_HY')
      const top = levelOf(topStorey)
      if (raster && reg && top) {
        const f = mainRoof.footprint
        const across = mainRoof.ridgeAxis === 'X' ? f.z1 - f.z0 : f.x1 - f.x0
        const printed = metrics.evidence.filter((e) => e.kind === 'LEVEL_DATUM' && e.frameId === sectionFrame.id).map((e) => e.value)
        const reading = readEavesOverhang(raster, across, { pitchDeg: mainRoof.pitchDeg, thicknessM: mainRoof.thicknessM }, { zeroRow: reg.originPx.y, mppY: reg.metresPerPixelY, printedLevels: printed }, options.debug)
        earlyEaves = reading ? { across, reading } : undefined
        const underside = round6(mainRoof.eaveY - mainRoof.thicknessM / Math.cos((mainRoof.pitchDeg * Math.PI) / 180))
        if (reading?.printedLipY !== undefined && Math.abs(reading.printedLipY - levels.eaves) <= 1e-6 && underside > top.wallTop) {
          const lip = levels.eaves
          const why = `the section prints ${lip >= 0 ? '+' : ''}${lip.toFixed(2)} at the eaves' lip ${reading.overhangM.toFixed(2)} m past the walls, where its roof lines at ${mainRoof.pitchDeg}° end, not where the walls stop: the walls run up under the roof to ${underside.toFixed(2)}`
          top.wallTop = underside
          mainRoof.buildUpVerticalM = round6(Math.max(0.15, mainRoof.eaveY - underside))
          // the underside is the printed lip's roof line less a CONVENTIONAL roof thickness: an assumption, not a datum gap
          amend(top.featureId, 'height', { value: underside - top.elevation, low: underside - top.elevation - 0.1, high: underside - top.elevation + 0.1 }, `${why} (at an assumed ${mainRoof.thicknessM.toFixed(2)} m roof)`, 'ASSUMED_FOR_RENDERING')
          step({ stage: 'levels', what: `the walls' head of storey ${topStorey}, under the roof rather than at a printed eaves' lip`, method: 'DIRECT', detail: reading.why, inputs: 2, outputs: 1 })
          options.debug?.(`eaves-lip ${why}`)
        }
      }
    }
    // 005Y: what stands at each end of the ridge. On an elevation of an eaves side, d metres in from an end wall a hip's
    // outline stands at the eaves plus d at the pitch (an eaves projection moves the lip out and down along the same
    // slope, so the outline there is unchanged), a gable's at the ridge. Every eaves-side view that sees the end must
    // say the same; a view that says neither, or the other, keeps the gable.
    const endVotes: Array<{ side: string; min: RoofEnd | 'UNCLEAR'; max: RoofEnd | 'UNCLEAR'; at: string }> = []
    const rise = ridgeY - eaveY
    const tanP = Math.tan((pitch * Math.PI) / 180)
    if (rise > 0.5) {
      for (const v of sideViews) {
        // Only a view whose silhouette landed on the terrain when it was registered can say where the ends are.
        const sound = elevations.find((e) => e.frameId === v.view.registration.frameId)
        if (!sound || sound.anisotropyCheck > ROOF_END_VIEW_MAX_GROUND_ERROR_M) {
          options.debug?.(`roof ends: ${v.view.side} not used, its ground lands ${sound ? sound.anisotropyCheck.toFixed(2) : '?'} m off the terrain`)
          continue
        }
        const extent = v.view.registration.extent
        const [a0, a1] = ridgeAxis === 'Z' ? [main.z0, main.z1] : [main.x0, main.x1]
        const classify = (end: 'min' | 'max'): { kind: RoofEnd | 'UNCLEAR'; at: string } => {
          const rs: number[] = []
          const hs: Array<{ d: number; y: number }> = []
          for (const k of [0.2, 0.35, 0.5]) {
            const d = halfSpan * k
            const along = end === 'min' ? a0 + d : a1 - d
            const x = Math.round(v.view.pxOf(along))
            if (x < extent.x0 || x > extent.x1) return { kind: 'UNCLEAR', at: 'outside the view' }
            const y = topNeutralInkRow(v.raster, x, Math.max(0, extent.y0 - 4), extent.y1)
            if (y === undefined) return { kind: 'UNCLEAR', at: 'no outline' }
            const hip = eaveY + d * tanP
            hs.push({ d, y: v.view.yOf(y) })
            rs.push((v.view.yOf(y) - hip) / Math.max(0.3, ridgeY - hip))
          }
          // The outline's own rise between the samples: a hip climbs at the pitch, a gable's ridge stays level.
          const rise = (hs[hs.length - 1].y - hs[0].y) / Math.max(1e-6, hs[hs.length - 1].d - hs[0].d)
          const climbs = Math.abs(rise - tanP) <= ROOF_END_SLOPE_TOLERANCE * tanP
          const level = Math.abs(rise) <= ROOF_END_SLOPE_TOLERANCE * tanP
          const at = `${rs.map((r) => r.toFixed(2)).join('/')} rising ${rise.toFixed(2)} against ${tanP.toFixed(2)}`
          return { kind: climbs && rs.every((r) => Math.abs(r) < ROOF_END_SLOPE_TOLERANCE) ? 'HIP' : level && rs.every((r) => Math.abs(r - 1) < 0.3) ? 'GABLE' : 'UNCLEAR', at }
        }
        const lo = classify('min')
        const hi = classify('max')
        endVotes.push({ side: v.view.side, min: lo.kind, max: hi.kind, at: `${lo.at} | ${hi.at}` })
      }
    }
    // A hipped roof the page states is hipped unless the elevations draw a gable at that end; any other roof is hipped
    // at an end only where every eaves-side view draws a hip there.
    // v3.53.4: "the elevations" is every eaves-side view that was read, as it is for the other roofs. One view's outline
    // level over an end is also a tree standing behind the roof (the outline is the topmost neutral ink in a column),
    // and it overturned a published statement on its own: a hip stated on the page and seen as one by the other view
    // was built as a gable.
    const statedHip = support.kind === 'HIP'
    const endOf = (key: 'min' | 'max'): RoofEnd => (statedHip ? (endVotes.length > 0 && endVotes.every((e) => e[key] === 'GABLE') ? 'GABLE' : 'HIP') : endVotes.length > 0 && endVotes.every((e) => e[key] === 'HIP') ? 'HIP' : 'GABLE')
    const ends = { min: endOf('min'), max: endOf('max') }
    if (statedHip && (ends.min === 'GABLE' || ends.max === 'GABLE')) gap({ what: 'the hipped ends of the main roof', reason: `the roof is stated as hipped, but an eaves-side elevation draws a gable at the ${ends.min === 'GABLE' ? 'lower' : 'upper'} end (${endVotes.map((e) => `${e.side.toLowerCase()} ${e.at}`).join('; ')}); that end is built as a gable`, status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
    options.debug?.(`roof ends: ${JSON.stringify(endVotes)}`)
    if (ends.min === 'HIP' || ends.max === 'HIP') {
      const drawn = endVotes.length > 0 ? `the eaves-side elevations (${endVotes.map((e) => `${e.side.toLowerCase()}: outline over the ends at ${e.at} of the way from the hip's line to the ridge`).join('; ')})` : 'no eaves-side elevation was registered to check it'
      mainRoof.ends = { ...ends, why: `${statedHip ? `the page states a hipped roof (${support.why}); ${drawn}` : drawn} — ${ends.min === 'HIP' && ends.max === 'HIP' ? 'a hip at both ends of the ridge' : `a hip at the ${ends.min === 'HIP' ? 'lower' : 'upper'} end of the ridge only`}` }
      step({ stage: 'roof', what: 'the ends of the main roof, read on the eaves-side elevations', method: 'DISCRETE_SELECTION', detail: mainRoof.ends.why, inputs: sideViews.length, outputs: 1 })
    }
  } else {
    gap({ what: 'the main roof', reason: 'no pitched roof with a stated pitch and a ridge datum was inferred over the main body', status: 'MISSING', observationIds: [], evidenceIds: [] })
  }

  // ---------------------------------------------------------------------------
  // G1b. which unlabelled side view is which, now that the main body's profile is known
  // ---------------------------------------------------------------------------
  if (mainRoof && ridgeY !== undefined) {
    const roof = mainRoof
    const labelled = (frameId: string): boolean => {
      const v = frameById.get(frameId)?.roles.view as string | undefined
      return v === 'LEFT' || v === 'RIGHT' || v === 'SIDE_LEFT' || v === 'SIDE_RIGHT'
    }
    const sides = views.map((v, index) => ({ ...v, index })).filter((v) => (v.view.side === 'LEFT' || v.view.side === 'RIGHT') && !labelled(v.view.registration.frameId))
    const mirrored = sides.map((v) => {
      const reg = elevations.find((e) => e.frameId === v.view.registration.frameId)
      const other = v.view.side === 'LEFT' ? 'RIGHT' : 'LEFT'
      const again = reg ? registerElevationV2({ id: reg.frameId, assetId: reg.assetId }, reg.extent, other, reg.sideConfidence, `${reg.sideWhy}; mirrored to the ${other.toLowerCase()} wall by the main body's side profile`, world, ridgeY, sideEaves, terrain, false, sectionEaves?.overhangM, options.elevationVerticalFromDatums === true) : undefined
      return again ? { v, reg: again, view: elevationFrameFromV2(again, world) } : undefined
    })
    const pairs = mirrored.filter((m): m is NonNullable<typeof m> => m !== undefined)
    if (sides.length > 0 && pairs.length === sides.length) {
      const profile = mainTopProfile(roof, 'Z')
      const decision = decideSideOrientation(pairs.map((m) => ({ current: m.v.view, mirrored: m.view, raster: m.v.raster })), profile, skyMasks, options.debug)
      if (decision.swap) {
        for (const m of pairs) {
          views[m.v.index] = { view: m.view, raster: m.v.raster }
          const at = elevations.findIndex((e) => e.frameId === m.reg.frameId)
          if (at >= 0) elevations[at] = m.reg
        }
      }
      step({ stage: 'registration', what: 'the unlabelled side views oriented by the main body’s profile', method: 'DISCRETE_SELECTION', detail: decision.why, inputs: sides.length, outputs: decision.swap ? sides.length : 0 })
    }
  }

  // ---------------------------------------------------------------------------
  // G1c. 005W-N1: which side wall each unlabelled side view shows, from the openings
  // ---------------------------------------------------------------------------
  // A symmetric gable fits its profile both ways, and a side view no silhouette registered is placed on the one wall
  // left. The plan's gaps in the two side walls are the objects both views must show: the views, silhouette- and
  // band-registered alike, are scored as assigned and all moved to the other wall, and swapped together only on a clear
  // reading (decideSidesByOpenings). Nothing else of a view changes: its scale, its ground and its use stay as they were.
  {
    const unlabelledSide = (frameId: string, side: string): boolean => (side === 'LEFT' || side === 'RIGHT') && frameById.get(frameId)?.roles.view === 'SIDE_UNSPECIFIED'
    const moved = (reg: ElevationRegistrationV2, walledOnly: boolean): ElevationRegistrationV2 | undefined => {
      const other = reg.side === 'LEFT' ? 'RIGHT' : 'LEFT'
      return ridgeY === undefined ? undefined : registerElevationV2({ id: reg.frameId, assetId: reg.assetId }, reg.extent, other, reg.sideConfidence, `${reg.sideWhy}; moved to the ${other.toLowerCase()} wall by the openings the plan draws in the side walls`, world, ridgeY, sideEaves, terrain, walledOnly, sectionEaves?.overhangM)
    }
    const silhouetteSides = views
      .map((v, index) => ({ v, index, reg: elevations.find((e) => e.frameId === v.view.registration.frameId) }))
      .filter((x) => unlabelledSide(x.v.view.registration.frameId, x.v.view.side) && x.reg)
      .map((x) => ({ ...x, again: moved(x.reg as ElevationRegistrationV2, false) }))
    const bandSides = openingOnlyViews
      .map((v, index) => ({ v, index, reg: bandRegistrations.get(v.view.registration.frameId) }))
      .filter((x) => unlabelledSide(x.v.view.registration.frameId, x.v.view.side) && x.reg)
      .map((x) => ({ ...x, again: moved(x.reg as ElevationRegistrationV2, true) }))
    // A side elevation the publisher labels a side, refused at registration because its silhouette (a pergola, a
    // terrace beside the house) fits no span, is the opposite side wall of the one silhouette-registered side view when
    // the two are drawn on one sheet scale: the main roof's gable outline spans the same pixels on both, in two bands of
    // rows. It then takes that view's scale and ground row, mirrored, with its own gable axis on the ridge; read for its
    // openings only, like any band-registered view (sameSheetSideRegistration).
    const sheetSides: Array<{ v: { view: ElevationFrameV2; raster: Raster; bandOnly: true }; index: number; again: ElevationRegistrationV2 | undefined }> = []
    const mate = silhouetteSides.length === 1 ? silhouetteSides[0] : undefined
    if (mate && mainRoof && ridgeY !== undefined && mainRoof.ridgeAxis === 'X') {
      const mateReg = mate.reg as ElevationRegistrationV2
      for (const r of legacyRefused) {
        const frame = frameById.get(r.frameId)
        const raster = frame ? options.raster(frame) : undefined
        if (!frame || !raster || frame.roles.view !== 'SIDE_UNSPECIFIED') continue
        let mask = skyMasks.get(raster)
        if (!mask) {
          mask = skyMask(raster)
          skyMasks.set(raster, mask)
        }
        let mateMask = skyMasks.get(mate.v.raster)
        if (!mateMask) {
          mateMask = skyMask(mate.v.raster)
          skyMasks.set(mate.v.raster, mateMask)
        }
        const apexRow = mate.v.view.pyOf(ridgeY)
        const eaveRow = mate.v.view.pyOf(mainRoof.eaveY)
        const outlineOf = (m: Mask): ReturnType<typeof gableOutline> => gableOutline(m, apexRow, eaveRow)
        // The mate's ground row is its silhouette's top put on the ridge; where its own gable outline places the apex,
        // that row is the ridge instead (gableApexRow), for both views of the sheet.
        const apex = gableApexRow(outlineOf(mateMask), mainRoof.pitchDeg)
        const sheetMate: ElevationRegistrationV2 = apex ? { ...mateReg, mppV: undefined, zeroRow: round6(apex.row + ridgeY / mateReg.mpp), why: `${mateReg.why}; ${apex.why}, which is the ridge datum` } : mateReg
        const ridgeAtNow = mainRoof.ridgeAt
        const built = (side: 'LEFT' | 'RIGHT') => sameSheetSideRegistration({ id: frame.id, assetId: frame.assetId }, side, sheetMate, mate.v.view, outlineOf(mateMask), outlineOf(mask), ridgeAtNow, r.why)
        const reg = built(mateReg.side === 'LEFT' ? 'RIGHT' : 'LEFT')
        options.debug?.(`same-sheet side ${frame.id}: ${reg ? reg.why : 'refused'}`)
        if (!reg) continue
        const v = { view: elevationFrameFromV2(reg, world), raster, bandOnly: true as const }
        openingOnlyViews.push(v)
        bandRegistrations.set(reg.frameId, reg)
        sheetSides.push({ v, index: openingOnlyViews.length - 1, again: built(reg.side === 'LEFT' ? 'RIGHT' : 'LEFT') })
      }
    }
    const all = [...silhouetteSides, ...bandSides, ...sheetSides]
    if (all.length > 0 && all.every((x) => x.again)) {
      const gapsOf = (side: 'LEFT' | 'RIGHT') =>
        main.storeys.flatMap((index) => {
          const entry = planByStorey.get(index)
          const l = levelOf(index)
          if (!entry || !l) return []
          const r = rectAt(main, index)
          const facade = side === 'LEFT' ? 'WEST' : 'EAST'
          const planeAt = facade === 'WEST' ? r.x0 : r.x1
          const inward = facade === 'WEST' ? 1 : -1
          const gable = mainRoof?.ridgeAxis === 'X' && index === topStorey
          const host: WallHost = { massId: main.id, facade, planeAt, from: r.z0, to: r.z1, centreAt: round6(planeAt + (inward * T) / 2), storeyIndex: index, floorY: l.elevation, storeyHeightM: gable ? round6((mainRoof as NonNullable<typeof mainRoof>).ridgeY - l.elevation) : l.height }
          const gaps = planGaps(entry.raster, entry.frame, host, T).map((g) => g.interval).sort((p, q) => p[0] - q[0])
          const solids: Array<[number, number]> = []
          let solidFrom = r.z0
          for (const g of gaps) {
            if (g[0] > solidFrom) solids.push([solidFrom, g[0]])
            solidFrom = Math.max(solidFrom, g[1])
          }
          if (r.z1 > solidFrom) solids.push([solidFrom, r.z1])
          const topY = gable ? round6((mainRoof as NonNullable<typeof mainRoof>).eaveY) : l.elevation + l.height
          return gaps.map((interval) => ({ interval, floorY: host.floorY, storeyHeightM: host.storeyHeightM, solids, topY }))
        })
      const decision = decideSidesByOpenings(
        all.map((x) => ({ current: x.v.view, swapped: elevationFrameFromV2(x.again as ElevationRegistrationV2, world), raster: x.v.raster })),
        gapsOf,
        (raster, view, g) => {
          const ext = elevationExtent(raster, view, g.interval, g.floorY, g.storeyHeightM) ?? wallAppearanceExtent(raster, view, g.interval, g.solids, g.floorY, g.topY)
          return !!ext && ext.headY - ext.sillY >= 0.5
        },
        options.debug,
      )
      if (decision.swap) {
        for (const x of silhouetteSides) {
          const again = x.again as ElevationRegistrationV2
          views[x.index] = { view: elevationFrameFromV2(again, world), raster: x.v.raster }
          const at = elevations.findIndex((e) => e.frameId === again.frameId)
          if (at >= 0) elevations[at] = again
        }
        for (const x of [...bandSides, ...sheetSides]) {
          const again = x.again as ElevationRegistrationV2
          openingOnlyViews[x.index] = { view: elevationFrameFromV2(again, world), raster: x.v.raster, bandOnly: true }
          bandRegistrations.set(again.frameId, again)
        }
      }
      step({ stage: 'registration', what: 'the unlabelled side views placed on their walls by the openings', method: 'DISCRETE_SELECTION', detail: decision.why, inputs: all.length, outputs: decision.swap ? all.length : 0 })
    }
    // For the openings, the side views of the sheet are read at the scale of a front or rear view of the same sheet: a
    // raster of the same size whose ridge row is the side view's gable apex (within 1 % of its height). The front and
    // rear scales come from the walled width; a side view's comes from its silhouette, which takes in eaves, chimneys
    // and terraces. Each keeps its gable axis on the ridge, and is read band-only, with the per-wall check.
    if (mate && sheetSides.length > 0 && mainRoof && ridgeY !== undefined) {
      const refs = [...bandRegistrations.values(), ...elevations].filter((r) => r.side === 'FRONT' || r.side === 'REAR')
      const baseEntry = [...planByStorey.values()].find((e) => e.plan.frame.id === draft.base?.frame.id)
      const baseFaces = baseEntry ? outerWallFaces(baseEntry.raster, baseEntry.plan.wallPx, baseEntry.plan.extent) : undefined
      const drawnMidZ = baseEntry && baseFaces ? round6((baseEntry.frame.toWorld(baseFaces.x0, baseFaces.y0).z + baseEntry.frame.toWorld(baseFaces.x0, baseFaces.y1).z) / 2) : undefined
      const sides = [{ view: views[mate.index].view, raster: views[mate.index].raster, reg: elevations.find((e) => e.frameId === views[mate.index].view.registration.frameId) }, ...sheetSides.map((x) => ({ view: openingOnlyViews[x.index].view, raster: openingOnlyViews[x.index].raster, reg: bandRegistrations.get(openingOnlyViews[x.index].view.registration.frameId) }))]
      for (const side of sides) {
        if (!side.reg) continue
        let mask = skyMasks.get(side.raster)
        if (!mask) {
          mask = skyMask(side.raster)
          skyMasks.set(side.raster, mask)
        }
        const outline = gableOutline(mask, side.view.pyOf(ridgeY), side.view.pyOf(mainRoof.eaveY))
        const apex = gableApexRow(outline, mainRoof.pitchDeg)
        if (!outline || !apex) continue
        const axis = (outline.bands[0].centre + outline.bands[1].centre) / 2
        const ref = refs.find((r) => {
          const f = frameById.get(r.frameId)
          const raster = f ? options.raster(f) : undefined
          const ridgeRow = r.zeroRow - ridgeY / r.mpp
          return !!raster && raster.width === side.raster.width && raster.height === side.raster.height && Math.abs(ridgeRow - apex.row) <= 0.01 * (r.zeroRow - ridgeRow)
        })
        if (!ref) continue
        const sign: 1 | -1 = side.reg.side === 'RIGHT' ? 1 : -1
        // Along the house the gable axis is the middle of the outline the base plan draws, where the plans measure from
        // (a symmetric gable's ridge); it stands only within 0.3 m of the roof's own ridge line.
        if (drawnMidZ === undefined || Math.abs(drawnMidZ - mainRoof.ridgeAt) > 0.3) continue
        const reg: ElevationRegistrationV2 = { ...side.reg, mpp: ref.mpp, mppV: undefined, zeroRow: round6(apex.row + ridgeY / ref.mpp), alongSign: sign, alongAtLeft: round6(drawnMidZ - sign * (axis - side.reg.extent.x0) * ref.mpp), spanWhy: `the sheet scale of ${ref.frameId} (${ref.side.toLowerCase()}), whose ridge row is this view's gable apex`, why: `${apex.why}; at the ${ref.mpp} m/px of the ${ref.side.toLowerCase()} view of the same sheet, with the gable axis at column ${axis.toFixed(1)} over the middle of the base plan's drawn outline, z ${drawnMidZ}` }
        openingViewOverrides.set(reg.frameId, { view: elevationFrameFromV2(reg, world), raster: side.raster, bandOnly: true })
        step({ stage: 'registration', what: `the ${reg.side.toLowerCase()} view at the sheet scale, for its openings`, method: 'DIRECT', detail: reg.why, inputs: 1, outputs: 1 })
      }
    }
  }

  // ---------------------------------------------------------------------------
  // G1d. B2: the views no datum registered, turned to the body itself (`body-registration.ts`)
  // ---------------------------------------------------------------------------
  // A view with no registration for heights (refused by the ridge datum, registered for positions only, or never assigned
  // a side) is fitted to the outline of the body as built so far — every mass to its walls' head, the main roof by its
  // ridge, pitch and ends — by scale and slide along the view. A side the publisher leaves unnamed is fitted to both side
  // walls and the clearer fit decides; alike, both are named and the source order stands. A pixel-proportion
  // registration: what is read through it is traced from the picture, never printed.
  const bodyRegistered = new Map<string, { fit: OutlineFit; why: string; ambiguous: boolean }>()
  if (!options.diagnostics?.skipBodyRegistration) {
    const groundY = terrain ?? 0
    const outlineMasses: OutlineMass[] = masses.map((m) => {
      const top = Math.max(...m.storeys)
      const r = rectAt(m, top)
      const coveredByMain = !!mainRoof && r.x0 >= mainRoof.footprint.x0 - 0.06 && r.x1 <= mainRoof.footprint.x1 + 0.06 && r.z0 >= mainRoof.footprint.z0 - 0.06 && r.z1 <= mainRoof.footprint.z1 + 0.06
      // a body the main roof covers is fitted by that roof; any other's roof is not read yet: its walls' head is not its top
      return { id: m.id, x0: m.x0, x1: m.x1, z0: m.z0, z1: m.z1, wallTopY: levelOf(top)?.wallTop ?? groundY + 2.8, roofKnown: m.id === main.id ? true : coveredByMain || (!mainRoof && m.role === 'MAIN') }
    })
    const outlineRoof: OutlineRoof | undefined = mainRoof ? { ridgeAxis: mainRoof.ridgeAxis, ridgeAt: mainRoof.ridgeAt, ridgeY: mainRoof.ridgeY, eaveY: mainRoof.eaveY, pitchDeg: mainRoof.pitchDeg, footprint: mainRoof.footprint, overhangM: mainRoof.eaves?.overhangM ?? 0, ends: mainRoof.ends ?? { min: 'GABLE', max: 'GABLE' } } : undefined
    // without a main roof every body's top is its walls' head: a flat-roofed house is fitted on its walls
    const masses4Outline = outlineRoof ? outlineMasses : outlineMasses.map((m) => ({ ...m, roofKnown: true }))
    const bandSound = (frameId: string): boolean => { const b = bandRegistrations.get(frameId); return !!b && !openingHeightRefused.has(frameId) && b.anisotropyCheck <= 0.35 }
    const sound = (frameId: string): boolean => (elevations.some((e) => e.frameId === frameId) && !openingHeightRefused.has(frameId)) || bandSound(frameId)
    /** What the view already has along the facade: its silhouette's or its walls' ends registration, for the side it holds. */
    const priorOf = (frameId: string, side: FacadeSide, outline: FacadeOutline): { mpp: number; leftPx: number } | undefined => {
      const reg = elevations.find((e) => e.frameId === frameId) ?? bandRegistrations.get(frameId) ?? cornerRegistrations.find((e) => e.frameId === frameId)
      if (!reg || reg.side !== side) return undefined
      const end = reg.alongSign === 1 ? outline.from : outline.to
      return { mpp: reg.mpp, leftPx: reg.extent.x0 + (reg.alongSign * (end - reg.alongAtLeft)) / reg.mpp }
    }
    const seenAsset = new Set<string>()
    const targets: Array<{ frame: SourceCoordinateFrame; raster: Raster; groundRow: number; ceilingRow: number; sides: FacadeSide[] }> = []
    const held = new Set<FacadeSide>([...elevations, ...bandRegistrations.values()].filter((e) => sound(e.frameId)).map((e) => e.side))
    const elevationFramesAll = graph.coordinateFrames.filter((f) => f.roles.projection === 'ORTHOGRAPHIC_ELEVATION' && (keep ? keep(f) : true)).sort((a, b) => b.size.width - a.size.width || a.id.localeCompare(b.id))
    for (const frame of elevationFramesAll) {
      if (seenAsset.has(frame.assetId)) continue
      seenAsset.add(frame.assetId)
      if (sound(frame.id)) continue
      const raster = options.raster(frame)
      if (!raster) continue
      const extent = buildingExtent(frame, graph.observations.filter((o) => o.frameId === frame.id), raster)
      if (!extent) continue
      const v = frame.roles.view as string
      const sides: FacadeSide[] = v === 'FRONT' || v === 'REAR' ? [v] : v === 'SIDE_LEFT' || v === 'LEFT' ? ['LEFT'] : v === 'SIDE_RIGHT' || v === 'RIGHT' ? ['RIGHT'] : v === 'SIDE_UNSPECIFIED' ? (['LEFT', 'RIGHT'] as FacadeSide[]).filter((x) => !held.has(x)) : []
      if (sides.length === 0) continue
      targets.push({ frame, raster, groundRow: extent.rect.y1, ceilingRow: 0, sides })
    }
    const fits = targets.map((t) => {
      let mask = skyMasks.get(t.raster)
      if (!mask) {
        mask = skyMask(t.raster)
        skyMasks.set(t.raster, mask)
      }
      const background = elevationBackground(t.raster, mask)
      const heights = columnHeights(background, t.groundRow, t.ceilingRow, 3)
      const sums = columnSums(t.raster, background)
      const fields = edgeFields(sums)
      const bySide = new Map<FacadeSide, OutlineFit>()
      const outlines = new Map<FacadeSide, FacadeOutline>()
      for (const side of t.sides) {
        const outline = facadeOutline(side, masses4Outline, outlineRoof, groundY)
        if (outline) outlines.set(side, outline)
        const fit = outline ? fitOutline(heights, outline, side, sums, t.groundRow, fields, priorOf(t.frame.id, side, outline)) : undefined
        if (fit && outline && options.debug) options.debug(`body-registration-profile ${t.frame.id} ${side} ground ${t.groundRow} heights ${Array.from(heights).join(',')} outline ${Array.from({ length: 81 }, (_, k) => { const a = outline.from + ((outline.to - outline.from) * k) / 80; const top = outlineTopAt(outline, a); return `${a.toFixed(2)}:${top ? top.y.toFixed(2) : 'x'}:${top?.fitted ? 1 : 0}` }).join(',')}`)
        options.debug?.(`body-registration ${t.frame.id} ${side}: ${fit ? `mpp ${fit.mpp} left ${fit.leftPx} score ${fit.score} inliers ${fit.inlierShare} extra ${fit.extraShare} median ${fit.medianResidualM} m over ${fit.columns} columns` : 'no fit'}`)
        if (fit) bySide.set(side, fit)
      }
      return { t, bySide, outlines }
    })
    // the unlabelled side views: one wall each, decided together where there are two
    const assign = new Map<string, { side: FacadeSide; why: string; ambiguous: boolean }>()
    const unlabelled = fits.filter((f) => f.t.frame.roles.view === 'SIDE_UNSPECIFIED' && f.t.sides.length === 2)
    if (unlabelled.length === 2) {
      const [p, q] = unlabelled
      const given = [p.bySide.get('LEFT'), q.bySide.get('RIGHT')]
      const swapped = [p.bySide.get('RIGHT'), q.bySide.get('LEFT')]
      if (given.every((g) => g) && swapped.every((g) => g)) {
        const c = chooseSideAssignment(given as OutlineFit[], swapped as OutlineFit[])
        // alike: the wall an earlier decision gave the view (the roof's side profile, the side walls' openings) stands,
        // and only without one the source order
        const earlier = [...elevations, ...bandRegistrations.values(), ...cornerRegistrations].find((e) => e.frameId === p.t.frame.id)?.side
        const asGiven = c.ambiguous && (earlier === 'LEFT' || earlier === 'RIGHT') ? earlier === 'LEFT' : c.chosen === (given as OutlineFit[])
        const why = c.ambiguous && (earlier === 'LEFT' || earlier === 'RIGHT') ? c.why.replace('the source order stands', 'the walls an earlier reading gave the views stand') : c.why
        assign.set(p.t.frame.id, { side: asGiven ? 'LEFT' : 'RIGHT', why, ambiguous: c.ambiguous })
        assign.set(q.t.frame.id, { side: asGiven ? 'RIGHT' : 'LEFT', why, ambiguous: c.ambiguous })
      }
    }
    for (const f of fits) {
      if (assign.has(f.t.frame.id)) continue
      const ranked = [...f.bySide.values()].sort((a, b) => b.score - a.score)
      if (ranked.length === 0) continue
      const ambiguous = ranked.length > 1 && ranked[0].score - ranked[1].score < SIDE_MARGIN
      const why = ranked.length > 1 ? `fitted to both free side walls: ${ranked.map((r) => `${r.side.toLowerCase()} ${r.score.toFixed(2)}`).join(', ')}${ambiguous ? ' — alike: both are named, the first free wall stands (TRACE_UNCERTAIN)' : ''}` : `the ${ranked[0].side.toLowerCase()} elevation as labelled`
      assign.set(f.t.frame.id, { side: ambiguous ? f.t.sides[0] : ranked[0].side, why, ambiguous })
    }
    // one view per wall, as at the first registration: a second picture of a wall (another rendering of the same drawing)
    // adds pixels, not evidence — the better fit is taken, and a wall a sound view already holds keeps it
    const bestOfSide = new Map<FacadeSide, { frameId: string; score: number }>()
    for (const f of fits) {
      const a = assign.get(f.t.frame.id)
      const sc = a ? f.bySide.get(a.side)?.score : undefined
      if (a && sc !== undefined && sc > (bestOfSide.get(a.side)?.score ?? Number.NEGATIVE_INFINITY)) bestOfSide.set(a.side, { frameId: f.t.frame.id, score: sc })
    }
    for (const f of fits) {
      const a = assign.get(f.t.frame.id)
      const fit = a ? f.bySide.get(a.side) : undefined
      const outline = a ? f.outlines.get(a.side) : undefined
      if (!a || !fit || !outline) continue
      if (held.has(a.side) || bestOfSide.get(a.side)?.frameId !== f.t.frame.id) continue
      if (fit.score < FIT_MIN_SCORE) {
        gap({ what: `a body-outline registration for the ${a.side.toLowerCase()} elevation`, reason: `its column heights follow the body's outline on ${(fit.inlierShare * 100).toFixed(0)} % of the fitted columns (score ${fit.score.toFixed(2)}, ${FIT_MIN_SCORE} needed): not taken`, status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
        continue
      }
      const widthPx = (outline.to - outline.from) / fit.mpp
      const reg: ElevationRegistrationV2 = {
        frameId: f.t.frame.id,
        assetId: f.t.frame.assetId,
        side: a.side,
        sideConfidence: a.ambiguous ? 0.3 : 0.55,
        sideWhy: a.why,
        mpp: fit.mpp,
        extent: { x0: Math.round(fit.leftPx), x1: Math.round(fit.leftPx + widthPx), y0: Math.round(f.t.groundRow - (outline.topY - groundY) / fit.mpp), y1: Math.round(f.t.groundRow) },
        alongAtLeft: round6(fit.alongAtLeft - fit.alongSign * (Math.round(fit.leftPx) - fit.leftPx) * fit.mpp),
        alongSign: fit.alongSign,
        zeroRow: round6(f.t.groundRow + groundY / fit.mpp),
        spanM: round6(widthPx * fit.mpp),
        spanWhy: `B2 body outline: the picture scaled and slid onto the body's outline as built (${(fit.inlierShare * 100).toFixed(0)} % of ${fit.columns} columns within ${fit.toleranceM.toFixed(2)} m, median ${fit.medianResidualM.toFixed(2)} m)`,
        bottomY: round6(groundY),
        // the fit's own quality stands for the ground error a datum registration reports: a full fit is a few cm
        anisotropyCheck: round6(Math.max(0.05, 2 * (1 - fit.score) * fit.toleranceM)),
        confidence: round6(Math.max(0.2, Math.min(0.6, fit.score * (a.ambiguous ? 0.5 : 0.75)))),
        why: `PIXEL_PROPORTION (TRACE_UNCERTAIN): ${fit.mpp.toFixed(5)} m/px from the body's outline, the ground on the silhouette's bottom row ${Math.round(f.t.groundRow)} at ${groundY.toFixed(2)} m; side: ${a.why}`,
      }
      const at = elevations.findIndex((e) => e.frameId === reg.frameId)
      const view = { view: elevationFrameFromV2(reg, world), raster: f.t.raster }
      if (at >= 0) {
        elevations[at] = reg
        const vi = views.findIndex((v) => v.view.registration.frameId === reg.frameId)
        if (vi >= 0) views[vi] = view
        else views.push(view)
      } else {
        elevations.push(reg)
        views.push(view)
      }
      openingHeightRefused.delete(reg.frameId)
      for (let i = openingOnlyViews.length - 1; i >= 0; i -= 1) if (openingOnlyViews[i].view.registration.frameId === reg.frameId) openingOnlyViews.splice(i, 1)
      bandRegistrations.delete(reg.frameId)
      openingViewOverrides.delete(reg.frameId)
      for (let i = cornerRegistrations.length - 1; i >= 0; i -= 1) if (cornerRegistrations[i].frameId === reg.frameId) cornerRegistrations.splice(i, 1)
      viewRefusals.delete(reg.frameId)
      bodyRegistered.set(reg.frameId, { fit, why: reg.why, ambiguous: a.ambiguous })
      if (a.ambiguous) gap({ what: `which side wall the elevation ${reg.frameId} shows`, reason: a.why, status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
      step({ stage: 'registration', what: `B2: the ${a.side.toLowerCase()} elevation registered on the body's outline`, method: 'DISCRETE_SELECTION', detail: `${reg.why}; ${reg.spanWhy}`, inputs: f.bySide.size, outputs: 1 })
    }
  }

  // ---------------------------------------------------------------------------
  // N7-P2R: an attached body too narrow for its own two walls is adjudicated on the source — the plan's ink across it,
  // the printed chains on its faces, the elevations that see it — before anything is read on its walls
  // ---------------------------------------------------------------------------
  const thinBodyRecords: ThinBodyRecord[] = []
  const zoneBodies: ZoneBodyTrace[] = []
  const bandWalls: BandWallV2[] = []
  for (const { mass, axis } of options.diagnostics?.skipThinBodies ? [] : thinBodies(masses, T)) {
    const rec = adjudicateThinBody(mass, axis, {
      masses,
      wallThicknessM: mass.wallThicknessM ?? T,
      sourceOf: (id) => {
        const lm = layout.masses.find((x) => x.id === id)
        return lm ? { why: lm.why, widthBasis: (axis === 'X' ? lm.widthM : lm.depthM).basis, evidenceIds: (axis === 'X' ? lm.widthM : lm.depthM).evidenceIds } : undefined
      },
      plan: (index) => planByStorey.get(index),
      chains: metrics.chains,
      views: [...views, ...openingOnlyViews],
      skyOf: (raster) => {
        let mask = skyMasks.get(raster)
        if (!mask) {
          mask = skyMask(raster)
          skyMasks.set(raster, mask)
        }
        return mask
      },
      levels: levelsV2,
    })
    thinBodyRecords.push(rec)
    const d = rec.decision
    if (d.kind === 'WIDEN' && d.after) Object.assign(mass, { x0: d.after.x0, z0: d.after.z0, x1: d.after.x1, z1: d.after.z1 })
    else if (d.kind === 'SHARED_WALL' && d.openSide) mass.openSide = d.openSide
    else if (d.kind === 'DRAWN_THIN_WALLS' && d.wallThicknessM !== undefined) mass.wallThicknessM = d.wallThicknessM
    else if (d.kind === 'SOLID_WALL') {
      // one wall on the band's far face, its material towards the face it shares
      const far = rec.shared ? { WEST: 'EAST', EAST: 'WEST', FRONT: 'REAR', REAR: 'FRONT' }[rec.shared.facade] : axis === 'X' ? 'EAST' : 'REAR'
      const line = far === 'EAST' ? { start: { x: mass.x1, z: mass.z0 }, end: { x: mass.x1, z: mass.z1 } } : far === 'WEST' ? { start: { x: mass.x0, z: mass.z1 }, end: { x: mass.x0, z: mass.z0 } } : far === 'REAR' ? { start: { x: mass.x1, z: mass.z1 }, end: { x: mass.x0, z: mass.z1 } } : { start: { x: mass.x0, z: mass.z0 }, end: { x: mass.x1, z: mass.z0 } }
      for (const st of mass.storeys) bandWalls.push({ id: `band-${mass.id}-${st}`, sourceMassId: mass.sourceMassId, storeyIndex: st, ...line, thicknessM: round6(rec.narrowM), featureId: mass.featureId, provenance: 'SOURCE_DERIVED', why: `${d.why}; built as one wall where ${mass.id} was read` })
      masses.splice(masses.indexOf(mass), 1)
    } else if (d.kind === 'NOT_A_BODY') {
      // EXTERIOR-COMPLETE (Bakopy): named, not built — the drawing says there is no body here
      masses.splice(masses.indexOf(mass), 1)
      gap({ what: `whether the ${rec.narrowM.toFixed(2)} m strip ${mass.id} is part of the building`, reason: `read as a body narrower than its own two walls, but ${d.why}`, status: 'AMBIGUOUS', observationIds: [], evidenceIds: rec.source.evidenceIds })
    }
    step({ stage: 'massing', what: `N7-P2R: ${mass.id} is ${rec.narrowM.toFixed(2)} m across, narrower than two ${T.toFixed(2)} m walls`, method: d.kind === 'KEEP_PARTIAL' ? 'REFUSED' : 'DISCRETE_SELECTION', detail: `${d.kind}: ${d.why}; readings ${rec.hypotheses.map((h) => `${h.kind.toLowerCase()} ${h.status.toLowerCase()}`).join(', ')}; first bad: ${rec.firstBad}`, inputs: rec.hypotheses.length, outputs: d.kind === 'KEEP_PARTIAL' ? 0 : 1 })
    if (d.kind === 'KEEP_PARTIAL') gap({ what: `the body ${mass.id}, ${rec.narrowM.toFixed(2)} m across`, reason: `narrower than its own two walls, and the source does not decide what it is: ${d.why}`, status: 'AMBIGUOUS', observationIds: [], evidenceIds: rec.source.evidenceIds })
  }

  // ---------------------------------------------------------------------------
  // G2. recesses and returns from the zones, per storey
  // ---------------------------------------------------------------------------
  // 005Q (N1): a zone the layout names as the building's own wall (an unresolved outer face) is no recess and no terrace
  const zoneRegions = layout.footprintRegions.filter((r) => r.kind === 'ZONE' && !isWallStripZone(r.id, layout.unresolved))
  const recesses: RecessTopology[] = []
  const returns: ReturnWallV2[] = []
  const sideOfZone = (id: string): ZoneSide | undefined => (id.endsWith('min_z') ? 'REAR' : id.endsWith('max_z') ? 'FRONT' : id.endsWith('min_x') ? 'WEST' : id.endsWith('max_x') ? 'EAST' : undefined)
  for (const zone of zoneRegions) {
    const side = sideOfZone(zone.id)
    if (!side) continue
    const zb = ringBounds(zone.ring)
    const zoneV2 = { x0: zb.x0, x1: zb.x1, z0: flipZ(world, zb.z1), z1: flipZ(world, zb.z0) }
    // Masses whose face lies on the zone's back plane.
    const backAt = side === 'FRONT' ? zoneV2.z1 : side === 'REAR' ? zoneV2.z0 : side === 'WEST' ? zoneV2.x1 : zoneV2.x0
    const mouthAt = side === 'FRONT' ? zoneV2.z0 : side === 'REAR' ? zoneV2.z1 : side === 'WEST' ? zoneV2.x0 : zoneV2.x1
    const onFace = masses.filter((m) => (side === 'FRONT' ? Math.abs(m.z0 - backAt) : side === 'REAR' ? Math.abs(m.z1 - backAt) : side === 'WEST' ? Math.abs(m.x0 - backAt) : Math.abs(m.x1 - backAt)) < 0.15)
    if (onFace.length === 0) continue
    for (const [index, entry] of planByStorey) {
      // 005L: a storey stands on this face only where its own footprint reaches it, not wherever its body does.
      const faceAt = (r: { x0: number; z0: number; x1: number; z1: number }): number => (side === 'FRONT' ? r.z0 : side === 'REAR' ? r.z1 : side === 'WEST' ? r.x0 : r.x1)
      const reaching = onFace.filter((m) => m.storeys.includes(index) && Math.abs(faceAt(rectAt(m, index)) - backAt) < 0.15).map((m) => ({ ...rectAt(m, index), featureId: m.featureId }))
      if (reaching.length === 0) continue
      const from = Math.min(...reaching.map((m) => (side === 'FRONT' || side === 'REAR' ? m.x0 : m.z0)))
      const to = Math.max(...reaching.map((m) => (side === 'FRONT' || side === 'REAR' ? m.x1 : m.z1)))
      // Another body standing in the zone (a wing projecting through it) owns
      // its stretch: the zone is only a zone beside it.
      const zoneBox = { x0: Math.min(zoneV2.x0, zoneV2.x1), x1: Math.max(zoneV2.x0, zoneV2.x1), z0: Math.min(zoneV2.z0, zoneV2.z1), z1: Math.max(zoneV2.z0, zoneV2.z1) }
      const occupied = masses
        .filter((m) => !onFace.includes(m) && m.storeys.includes(index))
        .map((m) => rectAt(m, index))
        .filter((m) => {
          const w = Math.max(0, Math.min(m.x1, zoneBox.x1) - Math.max(m.x0, zoneBox.x0))
          const d = Math.max(0, Math.min(m.z1, zoneBox.z1) - Math.max(m.z0, zoneBox.z0))
          return w * d >= 0.5 * (m.x1 - m.x0) * (m.z1 - m.z0)
        })
        .map((m) => (side === 'FRONT' || side === 'REAR' ? ([m.x0, m.x1] as const) : ([m.z0, m.z1] as const)))
      const topology = scanZoneForReturns(entry.raster, entry.frame, world, { side, from, to, backAt, mouthAt, ...(occupied.length > 0 ? { occupied } : {}) }, index)
      recesses.push(topology)
      // N7-FIX-01: a zone with no wall of the house's thickness in it may still hold a body drawn with walls of its own
      // that the decomposition left open (a far wall broken by openings): never built from here, always named
      if (topology.returns.length === 0 && occupied.length === 0) {
        const lost = bodyDrawnInZone(entry.raster, entry.frame, { side, backAt, mouthAt, from, to }, index)
        if (lost) {
          zoneBodies.push(lost)
          gap({ what: `a body drawn in the ${lost.depthM.toFixed(2)} m zone on the ${side.toLowerCase()} on the storey ${index} plan, ${side === 'FRONT' || side === 'REAR' ? 'x' : 'z'} ${lost.from.toFixed(2)}–${lost.to.toFixed(2)}`, reason: `${lost.why}; no body was made of it, so it is not built — FIRST_BAD: PLAN_DECOMPOSITION (the cell was read open, the zone as an empty strip)`, status: 'AMBIGUOUS', observationIds: [], evidenceIds: zone.evidenceIds })
          step({ stage: 'massing', what: `N7-FIX-01: a body drawn in the ${side.toLowerCase()} zone that no mass was made of`, method: 'REFUSED', detail: lost.why, inputs: 1, outputs: 0 })
        }
      }
      const sid = sighting(entry.plan.frame, `${side.toLowerCase()} zone on the storey ${index} plan`, topology.confidence, [], undefined)
      const recessFeature = feature('RECESS', `recess-${side.toLowerCase()}-${index}`, { depth: { value: topology.depthM, low: topology.depthM - 0.05, high: topology.depthM + 0.05 }, mouthAt: { value: mouthAt, low: mouthAt - 0.05, high: mouthAt + 0.05 } }, [sid], topology.returns.length > 0 ? 'SOURCE_CORROBORATED' : 'SOURCE_DERIVED', topology.why, { storeyIndex: index, printed: true, uncertaintyM: 0.04, hostId: reaching[0].featureId })
      relate('HOSTED_BY', recessFeature, reaching[0].featureId, 'the recess opens through this body’s face')
      for (const e of zone.evidenceIds) record({ evidenceId: e, evidenceKind: 'METRIC', what: 'the zone’s printed depth', authority: 'HIGH', featureId: recessFeature, disposition: 'USED_IN_MODEL', reason: 'the recess depth', stage: 'TOPOLOGY' })
      topology.returns.forEach((r, i) => {
        const id = `return-${side.toLowerCase()}-${index}-${i}`
        // A return's outer face stands in the plane at the zone's outer end; it runs from the mouth to the wall face.
        const along = side === 'FRONT' || side === 'REAR' ? 'X' : 'Z'
        const outerAtLow = r.from <= from + 0.05
        const faceAt = outerAtLow ? r.from : r.to
        let start: { x: number; z: number }
        let end: { x: number; z: number }
        if (side === 'FRONT') {
          start = outerAtLow ? { x: faceAt, z: backAt } : { x: faceAt, z: mouthAt }
          end = outerAtLow ? { x: faceAt, z: mouthAt } : { x: faceAt, z: backAt }
        } else if (side === 'REAR') {
          start = outerAtLow ? { x: faceAt, z: mouthAt } : { x: faceAt, z: backAt }
          end = outerAtLow ? { x: faceAt, z: backAt } : { x: faceAt, z: mouthAt }
        } else if (side === 'WEST') {
          start = outerAtLow ? { x: mouthAt, z: faceAt } : { x: backAt, z: faceAt }
          end = outerAtLow ? { x: backAt, z: faceAt } : { x: mouthAt, z: faceAt }
        } else {
          start = outerAtLow ? { x: backAt, z: faceAt } : { x: mouthAt, z: faceAt }
          end = outerAtLow ? { x: mouthAt, z: faceAt } : { x: backAt, z: faceAt }
        }
        // A return in the middle of the zone (not at an outer end) has its material on the side away from the recess it closes; taken as the low side.
        void along
        const rsid = sighting(entry.plan.frame, `return wall ink in the ${side.toLowerCase()} zone`, r.support / r.scanLines, [], r.pixelRect)
        const returnFeature = feature('RETURN_WALL', id, { from: { value: r.from, low: r.from - 0.04, high: r.from + 0.04 }, to: { value: r.to, low: r.to - 0.04, high: r.to + 0.04 }, thickness: { value: r.thicknessM, low: r.thicknessM - 0.05, high: r.thicknessM + 0.05 } }, [rsid], 'SOURCE_DERIVED', `wall-thick ink on ${r.support} of ${r.scanLines} scan lines across the zone`, { storeyIndex: index, hostId: recessFeature, uncertaintyM: 0.04 })
        relate('PART_OF', returnFeature, recessFeature, 'a return of the recess')
        const occupied: [number, number] = outerAtLow ? [round6(faceAt), round6(faceAt + r.thicknessM)] : [round6(faceAt - r.thicknessM), round6(faceAt)]
        returns.push({ id, side, storeyIndex: index, start: { x: round6(start.x), z: round6(start.z) }, end: { x: round6(end.x), z: round6(end.z) }, thicknessM: r.thicknessM, alongInterval: occupied, recessId: topology.id, featureId: returnFeature, provenance: 'SOURCE_DERIVED', why: `a ${r.thicknessM.toFixed(2)} m return standing in the ${topology.depthM.toFixed(2)} m ${side.toLowerCase()} zone on the storey ${index} plan` })
      })
    }
  }
  step({ stage: 'recesses', what: 'recess topology from the zones', method: 'DISCRETE_SELECTION', detail: recesses.map((r) => `${r.side} storey ${r.storeyIndex}: ${r.returns.length} returns, open ${r.open.map((o) => `${o.from.toFixed(2)}..${o.to.toFixed(2)}`).join('/')}`).join('; ') || 'no zones', inputs: zoneRegions.length, outputs: recesses.length })

  // ---------------------------------------------------------------------------
  // G3. the stair: ladders on every plan, pooled
  // ---------------------------------------------------------------------------
  const rise = levelsV2.length > 1 ? round6(levelsV2[1].elevation - levelsV2[0].elevation) : 0
  const stair = readHouseStair({ graph, frameById, sectionFrame, planByStorey, body: { x0: main.x0, z0: main.z0, x1: main.x1, z1: main.z1 }, topStorey, levels: levelsV2 }, recorder)

  // ---------------------------------------------------------------------------
  // G4. interior per storey (with the stair as a barrier where it is not floor)
  // ---------------------------------------------------------------------------
  // 005Y-N2: the recesses the layout found that lie inside a body's rectangle on their storey: pockets in one of its faces
  // (`bayStripsOf`, or a pocket of the plan's decomposition the body's rectangle was cut over). A pocket has a return at
  // both ends and room for them inside the face; one reaching a corner is a notch in the outline, refused by name.
  type PocketSpec = { rec: (typeof layout.recesses)[number]; host: MassV2; region: (typeof layout.footprintRegions)[number]; index: number; rect: { x0: number; z0: number; x1: number; z1: number }; facade: 'FRONT' | 'REAR' | 'WEST' | 'EAST'; alongX: boolean; from: number; to: number; mouthAt: number; backAt: number; inward: number; refused?: string }
  function pocketsOf(recs: typeof layout.recesses): PocketSpec[] {
    const out: PocketSpec[] = []
    for (const rec of recs) {
      const host = masses.find((m) => m.sourceMassId === rec.massId && !m.pieceOf)
      const region = layout.footprintRegions.find((r) => r.id === rec.footprintRegionId)
      const index = layout.storeys.find((s) => rec.storeyIds.includes(s.id))?.index
      if (!host || !region || index === undefined || !host.storeys.includes(index)) continue
      const pr = v2Rect(ringBounds(region.ring))
      const m = rectAt(host, index)
      if (pr.x0 < m.x0 - 0.02 || pr.x1 > m.x1 + 0.02 || pr.z0 < m.z0 - 0.02 || pr.z1 > m.z1 + 0.02) continue
      const facade = Math.abs(pr.z0 - m.z0) < 0.05 ? 'FRONT' : Math.abs(pr.z1 - m.z1) < 0.05 ? 'REAR' : Math.abs(pr.x0 - m.x0) < 0.05 ? 'WEST' : Math.abs(pr.x1 - m.x1) < 0.05 ? 'EAST' : undefined
      if (!facade) continue
      const alongX = facade === 'FRONT' || facade === 'REAR'
      const [from, to] = alongX ? [pr.x0, pr.x1] : [pr.z0, pr.z1]
      const mouthAt = facade === 'FRONT' ? pr.z0 : facade === 'REAR' ? pr.z1 : facade === 'WEST' ? pr.x0 : pr.x1
      const backAt = facade === 'FRONT' ? pr.z1 : facade === 'REAR' ? pr.z0 : facade === 'WEST' ? pr.x1 : pr.x0
      const inward = facade === 'FRONT' || facade === 'WEST' ? 1 : -1
      // too shallow or too narrow to hold a back wall and two returns: a jog in the wall's ink, not a pocket
      if (Math.abs(backAt - mouthAt) <= T || to - from <= 2 * T) continue
      const [faceFrom, faceTo] = alongX ? [m.x0, m.x1] : [m.z0, m.z1]
      const refused = !rec.returns.low || !rec.returns.high ? 'a return wall is not found at one of its ends: not a pocket the body wraps' : from < faceFrom + T - 0.02 || to > faceTo - T + 0.02 ? 'it reaches a corner of the body: a notch in its outline, not a pocket in one face, and the body is built as its rectangle' : undefined
      out.push({ rec, host, region, index, rect: pr, facade, alongX, from, to, mouthAt, backAt, inward, ...(refused ? { refused } : {}) })
    }
    return out
  }
  // ---------------------------------------------------------------------------
  // G3b. N8-02B: one wall where two bodies meet and the plan draws one band
  // ---------------------------------------------------------------------------
  // LINK-F1B: a contact on a base-plan line pinned by a dimension whose tick misses the line is that many pixels less certain
  const contactSlackM = (axis: 'X' | 'Z', at: number): number => {
    const l = axis === 'X' ? draft.frame?.ladders?.x : draft.frame?.ladders?.z
    if (!l?.px) return 0
    const px = l.px(axis === 'X' ? at : world.zFlip - at)
    const mpp = axis === 'X' ? draft.frame?.metresPerPixelX ?? 0 : draft.frame?.metresPerPixelY ?? 0
    const off = Math.max(0, ...l.anchors.filter((a) => a.disposition === 'PINNED' && (Math.abs(a.fromPx - px) < 0.5 || Math.abs(a.toPx - px) < 0.5)).map((a) => a.offPx))
    return round6(off * mpp)
  }
  // v3.53.5: the bodies the base plan's eaves line puts under one roof (`RoofExtent`, the cut taken): the line between
  // two of them was cut for that roof, so too little wall drawn on it is no wall (`party-wall.ts`)
  const underEaves = (m: MassV2): boolean => {
    if (!draft.roofExtent?.taken) return false
    const regionIds = layout.masses.find((x) => x.id === m.sourceMassId)?.footprintRegionIds ?? []
    return draft.roofExtent.bodies.some((w) => regionIds.some((id) => id.endsWith(`-${w.regionId}`)))
  }
  // v3.53.8: two bodies cut from one enclosed space of the base plan — built cells on both sides of the line between
  // them, and the plan's fill crossing most of it with no wall (`cutThroughOneSpace`): the line tiles an L, it is not
  // drawn. A wall stands on it only where the plan draws one (`party-wall.ts`, as under one roof).
  const cutThroughOneSpace = (a: MassV2, b: MassV2, storey: number): string | undefined => {
    const base = draft.base
    if (!base || planByStorey.get(storey)?.frame.frameId !== base.frame.id) return undefined
    const rectsOf = (m: MassV2): PixelRect[] => {
      const ids = layout.masses.find((x) => x.id === m.sourceMassId)?.footprintRegionIds ?? []
      return layout.footprintRegions.filter((r) => ids.includes(r.id) && r.kind === 'BUILT' && r.pixelRect).map((r) => r.pixelRect as PixelRect)
    }
    const share = seamOpenShare(base.decomposition, rectsOf(a), rectsOf(b))
    if (!share || share.builtShare < SEAM_MIN_BUILT || share.openShare < SEAM_MIN_OPEN) return undefined
    return `the line between them was cut through one enclosed space of the plan — built on both sides over ${Math.round(share.builtShare * 100)} % of it, and no wall drawn on ${Math.round(share.openShare * 100)} % of that — to tile the storey into rectangles, and a wall stands on it only where the plan draws one`
  }
  const partyRecords = readPartyWalls({ masses, plans: new Map([...planByStorey].map(([index, entry]) => [index, { raster: entry.raster, frame: entry.frame }])), wallOf: (m) => m.wallThicknessM ?? T, contactSlackM, underOneRoof: (a, b) => underEaves(a) && underEaves(b), cutThroughOneSpace })
  const partyWalls: PartyWallV2[] = partyRecords.flatMap((r) => (r.wall ? [r.wall] : []))
  for (const r of partyRecords) {
    step({ stage: 'massing', what: `N8-02B: the contact of ${r.massIds.join(' and ')} on storey ${r.storeyIndex}`, method: r.decision === 'UNDECIDED' ? 'REFUSED' : 'DISCRETE_SELECTION', detail: `${r.decision}: ${r.why}`, inputs: r.reading.samples, outputs: r.decision === 'ONE_WALL' ? 1 : r.decision === 'TWO_WALLS' ? 2 : 0 })
    // N8-03A: an open contact builds nothing: it is a decision read off the plan, named in the steps, not a gap
    if (r.decision === 'UNDECIDED') gap({ what: `the wall between ${r.massIds.join(' and ')} on storey ${r.storeyIndex}, ${r.span[0].toFixed(2)}..${r.span[1].toFixed(2)} along`, reason: `${r.why}; built as two walls, which the plan may not draw`, status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
  }
  /**
   * N8-02B: the rectangle a body's interior is read inside: where it shares a wall, its inner face on that side is the
   * band's face (the one wall's, for the host where the band stands deeper than its own wall would; the band's far face
   * for the other body), so its partitions and rooms are read to the wall that is there.
   */
  const interiorRect = (m: MassV2, index: number): { x0: number; z0: number; x1: number; z1: number } => {
    const r = { ...rectAt(m, index) }
    const t = m.wallThicknessM ?? T
    // N8-03A: an open contact moves no face: each body is read inside its own walls, and the rooms are joined below
    for (const p of partyWalls.filter((x) => x.storeyIndex === index && !x.open)) {
      const hostSide = p.hostMassId === m.id ? p.hostFacade : p.otherMassId === m.id ? OPPOSITE_SIDE[p.hostFacade] : undefined
      if (!hostSide) continue
      const face = p.hostMassId === m.id ? partyNearFace(p) : partyFarFace(p)
      // LINK-F1B: the interior is read up to the face of the wall that stands there — the shared wall's own face,
      // nearer or further than the house wall's thickness from the contact — so its ink is not read as a partition
      // or merged into a block beside it
      if (hostSide === 'EAST') r.x1 = round6(face + t)
      else if (hostSide === 'WEST') r.x0 = round6(face - t)
      else if (hostSide === 'REAR') r.z1 = round6(face + t)
      else r.z0 = round6(face - t)
    }
    return r
  }
  const interior: InteriorReading[] = []
  const publishedRooms = options.publishedRooms ?? []
  /** N8-03A: a room joined across an open contact, and the bodies it stands in. */
  const roomMasses = new Map<string, string[]>()
  /**
   * v3.53.6: the stretches of the one wall two bodies share that the plan leaves undrawn with no door leaf in them,
   * wider than two leaves (`PARTY_GAP_NOT_A_DOOR_M`): where the wall does not stand (built as passages below). Read
   * here, before the interiors, with the reader the doorways in that wall are read with.
   */
  const partyPassages = (p: PartyWallV2, index: number): Array<[number, number]> => {
    const entry = planByStorey.get(index)
    const host = masses.find((x) => x.id === p.hostMassId)
    const other = masses.find((x) => x.id === p.otherMassId)
    const l = levelOf(index)
    if (p.open || !entry || !host || !other || !l) return []
    const [from, to] = partyStretch(p, host.wallThicknessM ?? T, other.wallThicknessM ?? T)
    const band: WallHost = { massId: host.id, facade: p.hostFacade, planeAt: partyFarFace(p), from, to, centreAt: round6((p.band[0] + p.band[1]) / 2), storeyIndex: index, floorY: l.elevation, storeyHeightM: l.height, endsAtFaces: true }
    const callouts = metrics.evidence.filter((e) => e.kind === 'OPENING_CALLOUT' && e.frameId === entry.plan.frame.id)
    const gaps = readWallOpenings({ plan: entry.frame, planRaster: entry.raster, host: band, wallThicknessM: p.thicknessM, callouts, views: [], attachedSingleStorey: false, onRefused: () => undefined, index: 0 })
    return gaps.filter((o) => !o.leaf && !o.leaves && o.widthM > PARTY_GAP_NOT_A_DOOR_M).map((o) => [o.interval[0], o.interval[1]] as [number, number])
  }
  // N8-03D1: a void in the floor of an upper storey, as its plan fills it (`slab-void.ts`)
  const slabVoids: SlabVoid[] = []
  for (const [index, entry] of planByStorey) {
    if (index <= 0) continue
    const onStorey = masses.filter((x) => x.storeys.includes(index))
    const below = masses.filter((x) => x.storeys.includes(index - 1)).map((x) => rectAt(x, index - 1))
    const hole = stair && stair.toLevel === index ? { stairHole: stair.slabHole } : {}
    const read = readSlabVoids(entry.raster, entry.frame, index, onStorey.map((x) => interiorRect(x, index)), { ...hole, below })
    for (const v of read.voids) options.featureTrace?.({ kind: 'SLAB_VOID', ...v })
    for (const v of read.refused) options.featureTrace?.({ kind: 'SLAB_VOID_REFUSED', ...v })
    slabVoids.push(...read.voids)
    if (read.voids.length > 0 || read.refused.length > 0) step({ stage: 'interior', what: `N8-03D1: voids in the floor of storey ${index}`, method: 'DISCRETE_SELECTION', detail: [...read.voids.map((v) => `READ: ${v.why}`), ...read.refused.map((v) => `refused: ${v.why}`)].join('; '), inputs: read.voids.length + read.refused.length, outputs: read.voids.length })
  }
  for (const [index, entry] of planByStorey) {
    // Room labels are read from the page vote's tokens: the other passes' readings are raw evidence for the metric solver (005B).
    // 005U-N4: the readings the orientation vote discarded come along as set-aside candidates (`LabelToken.setAside`).
    // v3.45: a room number the recogniser read supersedes the template's readings of the same ink (`labelTokensOf`)
    const tokens: LabelToken[] = labelTokensOf(metrics.ocrTokens.filter((t) => t.frameId === entry.plan.frame.id))
    const storeyLabel = index === 0 ? 'GROUND' : index < 0 ? 'BASEMENT' : 'ATTIC'
    const rooms = publishedRooms.filter((r) => r.storey === storeyLabel || (index > 0 && r.storey === 'UPPER')).map((r) => ({ number: String(r.index), label: r.label, areaM2: r.area }))
    const barriers: Array<{ x0: number; z0: number; x1: number; z1: number }> = []
    if (stair) {
      const riserM = rise / Math.max(1, stair.hypothesis.risersTotal)
      let cumulative = 0
      stair.hypothesis.flights.forEach((f, i) => {
        const startRise = cumulative * riserM
        const endRise = (cumulative + f.risers) * riserM
        const rect = f.direction === 'PLUS_X' || f.direction === 'MINUS_X' ? { x0: Math.min(f.from, f.to), x1: Math.max(f.from, f.to), z0: f.band.from, z1: f.band.to } : { x0: f.band.from, x1: f.band.to, z0: Math.min(f.from, f.to), z1: Math.max(f.from, f.to) }
        const landing = stair.hypothesis.landings[i]
        if (index === 0 && startRise < 2.0) {
          barriers.push(rect)
          if (landing && endRise < 2.0) barriers.push(landing)
        }
        if (index > 0) {
          barriers.push(stair.slabHole)
        }
        cumulative += f.risers
      })
    }
    // 005Y-N2: a recess inside a body (a pocket in its face) is outside: no room floods into it through its back wall's door
    for (const p of pocketsOf(layout.recesses)) if (p.index === index && !p.refused) barriers.push(p.rect)
    const onStorey = masses.filter((x) => x.storeys.includes(index)).map((x) => rectAt(x, index))
    const labelArea = { x0: Math.min(...onStorey.map((r) => r.x0)), z0: Math.min(...onStorey.map((r) => r.z0)), x1: Math.max(...onStorey.map((r) => r.x1)), z1: Math.max(...onStorey.map((r) => r.z1)) }
    // N8-03D2: the openings this storey's slab is cut with — the stair hole and the voids read above, the very polygons
    // emitted as the slab's holes — are no room's floor
    // emitted as the slab's holes — are no room's floor: the stair hole kept inside the walls' faces, a void taken to
    // them (`voidOnSlab`), as `emitBuilding` cuts them
    const openingsOn = (m: MassV2): Array<Array<{ x: number; z: number }>> => {
      if (index <= 0) return []
      const r = interiorRect(m, index)
      const t = m.wallThicknessM ?? T
      const edge = { x0: r.x0 + t, z0: r.z0 + t, x1: r.x1 - t, z1: r.z1 - t }
      const clamp = (v: number, lo: number, hi: number): number => Math.min(Math.max(v, lo), hi)
      const h = stair && stair.toLevel === index && m.id === main.id ? stair.slabHole : undefined
      const stairHole = h ? [[{ x: h.x0, z: h.z0 }, { x: h.x1, z: h.z0 }, { x: h.x1, z: h.z1 }, { x: h.x0, z: h.z1 }].map((p) => ({ x: clamp(p.x, edge.x0, edge.x1), z: clamp(p.z, edge.z0, edge.z1) }))] : []
      return [...stairHole, ...slabVoids.filter((v) => v.storeyIndex === index).map((v) => voidOnSlab(v.polygon, edge)).filter((p): p is Array<{ x: number; z: number }> => !!p)]
    }
    // v3.53.6: the storey's zones (`storey-zones.ts`): bodies the plan draws no wall between, or only a wall with a
    // stretch left out, are read once, on one floor — the roof's cut changes neither the rooms' number nor their outlines
    const here = masses.filter((x) => x.storeys.includes(index))
    const zoned = storeyZones({ masses, storeyIndex: index, partyWalls, rectOf: (m) => rectAt(m, index), wallOf: (m) => m.wallThicknessM ?? T, passagesOf: (p) => partyPassages(p, index), minJoinM: OPEN_JOIN_MIN_M })
    const insideOf = (m: MassV2): { x0: number; z0: number; x1: number; z1: number } => zoned.floorOf(m).base
    if (zoned.links.length > 0) step({ stage: 'interior', what: `v3.53.6: the zones of storey ${index}`, method: 'DISCRETE_SELECTION', detail: `${zoned.links.join('; ')}: read as ${zoned.zones.filter((z) => z.members.length > 1).map((z) => z.members.map((m) => m.id).join('+')).join(', ')}`, inputs: here.length, outputs: zoned.zones.length })
    const readZones = (outside: ReadonlyArray<{ x0: number; z0: number; x1: number; z1: number }>): Array<{ m: MassV2; reading: InteriorReading }> => {
    const readings: Array<{ m: MassV2; reading: InteriorReading }> = []
    for (const { members, first: m, domain, shut } of zoned.zones) {
      const zone = domain !== undefined
      const slabOpenings = zone ? members.flatMap((x) => openingsOn(x)) : openingsOn(m)
      const reading = readInterior(entry.raster, entry.frame, interiorRect(m, index), m.wallThicknessM ?? T, index, tokens, rooms, { extraBarriers: [...barriers, ...outside, ...shut], slabOpenings, labelArea, drawnWallM: drawnT, ...(domain ? { domain } : {}), onNote: options.debug ? (note) => options.debug?.(`interior ${m.id} storey ${index}: ${note}`) : undefined, onDebug: options.debug ? (info) => options.debug?.(`interior ${m.id} storey ${index}: ${info.axis} band at px ${info.centrePx.toFixed(1)} (${info.axis === 'Z' ? 'x' : 'z'} ${(info.axis === 'Z' ? entry.frame.toWorld(info.centrePx, 0).x : entry.frame.toWorld(0, info.centrePx).z).toFixed(2)}), ${info.thick} px thick: ${info.runsPx.map((r) => `${(info.axis === 'Z' ? entry.frame.toWorld(0, r.to).z : entry.frame.toWorld(r.from, 0).x).toFixed(2)}..${(info.axis === 'Z' ? entry.frame.toWorld(0, r.from).z : entry.frame.toWorld(r.to, 0).x).toFixed(2)}`).join(', ')}`) : undefined })
      reading.walls = reading.walls.map((w) => ({ ...w, id: `${m.id}-${w.id}` }))
      reading.doors = reading.doors.map((d) => ({ ...d, id: `${m.id}-${d.id}`, betweenIds: [d.betweenIds[0].includes(':') ? d.betweenIds[0] : `${m.id}-${d.betweenIds[0]}`, d.betweenIds[1].includes(':') ? d.betweenIds[1] : `${m.id}-${d.betweenIds[1]}`] as [string, string] }))
      reading.rooms = reading.rooms.map((r) => ({ ...r, id: `${m.id}-${r.id}`, doorIds: r.doorIds.map((d) => `${m.id}-${d}`) }))
      reading.blocks = reading.blocks.map((b) => ({ ...b, id: `${m.id}-${b.id}` }))
      reading.unresolved = reading.unresolved.map((u) => (u.roomId ? { ...u, roomId: `${m.id}-${u.roomId}` } : u))
      // a room of a zone stands in each body whose floor it lies on
      if (zone) {
        for (const room of reading.rooms) {
          const inBodies = members.filter((x) => {
            const r = insideOf(x)
            for (let z = Math.max(r.z0, room.bounds.z0) + 0.1; z < Math.min(r.z1, room.bounds.z1); z += 0.2) for (let x2 = Math.max(r.x0, room.bounds.x0) + 0.1; x2 < Math.min(r.x1, room.bounds.x1); x2 += 0.2) if (pointInPolygon({ x: x2, z }, room.polygon)) return true
            return false
          })
          roomMasses.set(room.id, (inBodies.length > 0 ? inBodies : [m]).map((x) => x.id))
        }
      }
      readings.push({ m, reading })
    }
    return readings
    }
    // v3.53.6: a covered terrace or a porch cut out of a body's corner (`readCornerNotch`, built as a recess below) is
    // outside: under the roof, open to the air, and no room's floor — a room behind it ends at the recess's back wall.
    // The notches are read as they are read below (a corner holding a labelled room is no notch), which asks for the
    // rooms: so the storey is read once to know its rooms, the corners are read, and where one is a recess the storey
    // is read again with the recess and its back walls shut out.
    const first = readZones([])
    const firstRooms = first[0]?.reading.rooms ?? []
    const roomInside = (r: { x0: number; z0: number; x1: number; z1: number }): boolean => firstRooms.some((room) => room.label !== undefined && (room.bounds.x0 + room.bounds.x1) / 2 > r.x0 && (room.bounds.x0 + room.bounds.x1) / 2 < r.x1 && (room.bounds.z0 + room.bounds.z1) / 2 > r.z0 && (room.bounds.z0 + room.bounds.z1) / 2 < r.z1)
    const cornerRecesses: Array<{ x0: number; z0: number; x1: number; z1: number }> = []
    for (const host of here.filter((m) => !m.pieceOf)) {
      const t = host.wallThicknessM ?? T
      for (const zSide of ['FRONT', 'REAR'] as const) {
        for (const xSide of ['WEST', 'EAST'] as const) {
          const notch = readCornerNotch(entry.raster, entry.frame, rectAt(host, index), T, xSide, zSide, roomInside)
          if (!notch) continue
          // with its two back walls: the room behind starts at their inner faces
          cornerRecesses.push({ x0: round6(notch.rect.x0 - (xSide === 'EAST' ? t : 0)), z0: round6(notch.rect.z0 - (zSide === 'REAR' ? t : 0)), x1: round6(notch.rect.x1 + (xSide === 'WEST' ? t : 0)), z1: round6(notch.rect.z1 + (zSide === 'FRONT' ? t : 0)) })
        }
      }
    }
    const readings = cornerRecesses.length > 0 ? readZones(cornerRecesses) : first
    if (cornerRecesses.length > 0) step({ stage: 'interior', what: `v3.53.6: the corner recesses of storey ${index} are no room's floor`, method: 'DISCRETE_SELECTION', detail: cornerRecesses.map((r) => `${(r.x1 - r.x0).toFixed(2)} × ${(r.z1 - r.z0).toFixed(2)} m at ${r.x0.toFixed(2)}, ${r.z0.toFixed(2)} (with its back walls)`).join('; '), inputs: first.reduce((a, r) => a + r.reading.rooms.length, 0), outputs: readings.reduce((a, r) => a + r.reading.rooms.length, 0) })
    if (options.debug) for (const { m, reading } of readings) options.debug(`interior ${m.id} storey ${index} as read: ${reading.rooms.map((r) => `${r.id}${r.number ? `#${r.number}` : ''} ${r.areaM2.toFixed(2)} m² [${r.bounds.x0.toFixed(2)},${r.bounds.z0.toFixed(2)},${r.bounds.x1.toFixed(2)},${r.bounds.z1.toFixed(2)}]${r.openPlan ? ' OPEN' : ''}`).join('; ') || 'no room'}; doors ${reading.doors.map((d) => `${d.id} ${d.wallAxis}@${d.at.toFixed(2)}:${d.from.toFixed(2)}..${d.to.toFixed(2)}`).join(', ') || 'none'}`)
    for (const { m, reading } of readings) {
      interior.push(reading)
      const sid = sighting(entry.plan.frame, `interior ink of ${m.id} on storey ${index}`, 0.7)
      for (const w of reading.walls) feature('INTERIOR_WALL', w.id, { at: { value: w.at, low: w.at - 0.04, high: w.at + 0.04 }, from: { value: w.from, low: w.from - 0.05, high: w.from + 0.05 }, to: { value: w.to, low: w.to - 0.05, high: w.to + 0.05 }, thickness: { value: w.thicknessM, low: w.thicknessM - 0.03, high: w.thicknessM + 0.03 } }, [sid], 'SOURCE_DERIVED', w.why, { storeyIndex: index, hostId: m.featureId, uncertaintyM: 0.05, confidence: w.confidence })
      for (const d of reading.doors) feature('INTERIOR_DOOR', d.id, { from: { value: d.from, low: d.from - 0.05, high: d.from + 0.05 }, width: { value: d.widthM, low: d.widthM - 0.08, high: d.widthM + 0.08 } }, [sid], 'SOURCE_DERIVED', d.why, { storeyIndex: index, uncertaintyM: 0.06, unresolvedProperties: ['height'], parameterProvenance: { height: 'ASSUMED_FOR_RENDERING' }, confidence: d.confidence })
      for (const r of reading.rooms) feature('ROOM', r.id, { area: { value: r.areaM2, low: r.areaM2 * 0.9, high: r.areaM2 * 1.1 } }, [sid], r.number && r.publishedAreaM2 ? 'SOURCE_CORROBORATED' : 'SOURCE_DERIVED', r.why, { storeyIndex: index, hostId: m.featureId, printed: !!r.publishedAreaM2, uncertaintyM: 0.06, unresolvedProperties: r.openPlan ? ['subdivision (open plan)'] : [], confidence: r.confidence })
      for (const u of reading.unresolved) gap({ what: u.what, reason: u.reason, status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
    }
  }
  step({ stage: 'interior', what: 'partitions, doors and rooms', method: 'DISCRETE_SELECTION', detail: interior.map((i) => `storey ${i.storeyIndex}: ${i.walls.length} walls, ${i.doors.length} doors, ${i.rooms.length} rooms, ${i.blocks.length} blocks`).join('; '), inputs: planByStorey.size, outputs: interior.reduce((a, i) => a + i.rooms.length, 0) })

  trace({ phase: 'TOPOLOGY', substage: 'TOPOLOGY', status: mainRoof ? 'PASSED' : 'DEGRADED', counts: { masses: masses.length, mainRoof: !!mainRoof, recesses: recesses.length, returns: returns.length, partitions: interior.reduce((a, i) => a + i.walls.length, 0), rooms: interior.reduce((a, i) => a + i.rooms.length, 0), stair: stair ? stair.emit : 'none' }, ...(mainRoof ? {} : { detail: 'no pitched main roof was inferred' }) })
  options.onPhase?.('METRICS')
  // ---------------------------------------------------------------------------
  // G5/H. openings on every exterior wall, cross-view
  // ---------------------------------------------------------------------------
  const openings: OpeningV2[] = []
  /** 005W-N1: band-registered views some wall's gaps confirmed (readWallOpenings' per-wall check). */
  const acceptedBandViews = new Set<string>()
  const sharedDoors: BuildingV2['sharedDoors'] = []
  /** N8-03C: doorways in a shared wall too tall for the main slope over it, decided once every roof is known. */
  const underMainSlope: Array<{ door: BuildingV2['sharedDoors'][number]; band: [number, number]; floorY: number; slopeTopY: number; what: string }> = []
  const isGableEnd = (m: MassV2, facade: 'FRONT' | 'REAR' | 'WEST' | 'EAST'): boolean => !!mainRoof && m.id === main.id && ((mainRoof.ridgeAxis === 'Z' && (facade === 'FRONT' || facade === 'REAR')) || (mainRoof.ridgeAxis === 'X' && (facade === 'WEST' || facade === 'EAST')))
  // 005U-N4: a garage room's one open side (`garageMouth`): the room is named a garage by a number read inside it
  // and the publisher's list, never by its area; two open sides, or none, and no gap is made a vehicle door.
  // EXTERIOR-COMPLETE: the publisher states a garage for this house (its area among the published facts)
  const garageStated = (options.publishedAreas ?? []).some((f) => f.key === 'garage_area' && f.value > 0)
  const vehicleMouths = new Map<string, { from: number; to: number; roomId: string; why: string }>()
  // 005Y-N5 (C3): the garage rooms the publisher's list names, for the doors in their walls
  const garageRooms: Array<{ massId: string; bounds: { x0: number; z0: number; x1: number; z1: number }; why: string }> = []
  const decomposition = draft.base?.decomposition
  for (const reading of interior) {
    const entry = planByStorey.get(reading.storeyIndex)
    if (!entry || !decomposition || decomposition.frameId !== entry.frame.frameId || reading.storeyIndex !== 0) continue
    for (const room of reading.rooms) {
      // N8-03A: a room joined across an open contact stands in each of its bodies
      for (const mass of masses.filter((x) => (roomMasses.get(room.id) ?? []).includes(x.id) || (!roomMasses.has(room.id) && room.id.startsWith(`${x.id}-`)))) {
      if (room.number && room.label && GARAGE_LABEL.test(room.label)) garageRooms.push({ massId: mass.id, bounds: room.bounds, why: `${room.id}, numbered ${room.number} = ${room.label} on the publisher's list` })
      const found = garageMouth(room, rectAt(mass, reading.storeyIndex), decomposition.wideOpenings, entry.frame, T)
      if (found.length === 1) {
        const [f] = found
        vehicleMouths.set(`${mass.id}:${f.facade}`, { from: f.from, to: f.to, roomId: room.id, why: `the one open side (${f.id}) of ${room.id}, numbered ${room.number} = ${room.label} on the publisher's list` })
      } else if (found.length > 1) {
        gap({ what: `the vehicle door of ${room.id}`, reason: `${found.length} open sides of the plan meet it (${found.map((f) => f.id).join(', ')}): none is chosen`, status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
      }
      }
    }
  }
  options.debug?.(`garage-rooms ${garageRooms.map((g) => `${g.massId}:${g.why}`).join(' | ') || 'none'}; mouths ${[...vehicleMouths.keys()].join(',') || 'none'}; stated ${garageStated}`)
  let hostIndex = 0
  // A vehicle door on one wall says nothing about windows on the remaining walls.
  // Never feed earlier facade classifications back in as a room label: this made
  // terrace glazing into a second gate depending on which side was read first.
  // EXTERIOR-COMPLETE: where no room's number was read, the one single-storey attached body whose floor inside its
  // walls is the one garage the publisher's list states (within GARAGE_BODY_AREA_TOLERANCE) is that garage, when no other
  // attached body comes within twice that; otherwise none is bound (named, not chosen)
  const listedGarages = publishedRooms.filter((x) => x.storey === 'GROUND' && GARAGE_LABEL.test(x.label))
  const bodyGarage = ((): { massId: string; why: string } | undefined => {
    if (garageRooms.length > 0 || listedGarages.length !== 1) return undefined
    const listed = listedGarages[0]
    // every attached body is weighed, and the one that fits must stand clear of all the others: a body within twice the
    // tolerance is as near a fit (Bakopy: the living wing 40.58 m² and the garage 32.8 m² against 38.01 m²)
    const weighed = masses.filter((x) => x.role === 'ATTACHED').map((x) => {
      const inside = Math.max(0, x.x1 - x.x0 - 2 * (x.wallThicknessM ?? T)) * Math.max(0, x.z1 - x.z0 - 2 * (x.wallThicknessM ?? T))
      return { massId: x.id, inside, off: Math.abs(inside - listed.area) / listed.area, single: x.storeys.length === 1 && x.storeys[0] === 0 }
    })
    const fits = weighed.filter((f) => f.single && f.off <= GARAGE_BODY_AREA_TOLERANCE)
    const near = weighed.filter((f) => f.off <= 2 * GARAGE_BODY_AREA_TOLERANCE)
    if (fits.length === 1 && near.length > 1) gap({ what: 'the body that holds the listed garage', reason: `${near.map((f) => `${f.massId} (${f.inside.toFixed(2)} m² inside its walls)`).join(' and ')} all come near the listed ${listed.label} of ${listed.area} m²: none is chosen`, status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
    if (fits.length !== 1 || near.length !== 1) return undefined
    return { massId: fits[0].massId, why: `${fits[0].massId}, ${fits[0].inside.toFixed(2)} m² inside its walls, is the only attached body that comes near the listed ${listed.label} of ${listed.area} m²` }
  })()
  const garagesOf = (m: MassV2, r: { x0: number; z0: number; x1: number; z1: number }): Array<{ bounds: { x0: number; z0: number; x1: number; z1: number }; why: string }> => {
    const named = garageRooms.filter((g) => g.massId === m.id)
    if (named.length > 0) return named
    return bodyGarage?.massId === m.id ? [{ bounds: r, why: bodyGarage.why }] : []
  }
  // A facade's wall as the opening reader sees it: its plane, run and centre line, its storey's floor and height, a
  // gable's or the eaves' cut over its top.
  const wallHostOf = (m: MassV2, index: number, facade: 'FRONT' | 'EAST' | 'REAR' | 'WEST'): WallHost => {
    const l = levelOf(index) as NonNullable<ReturnType<typeof levelOf>>
    const r = rectAt(m, index)
    const planeAt = facade === 'FRONT' ? r.z0 : facade === 'REAR' ? r.z1 : facade === 'WEST' ? r.x0 : r.x1
    const inward = facade === 'FRONT' || facade === 'WEST' ? 1 : -1
    const from = facade === 'FRONT' || facade === 'REAR' ? r.x0 : r.z0
    const to = facade === 'FRONT' || facade === 'REAR' ? r.x1 : r.z1
    const gable = isGableEnd(m, facade) && index === topStorey && mainRoof ? { eaveY: mainRoof.eaveY, pitchDeg: mainRoof.pitchDeg, ridgeAlongAt: mainRoof.ridgeAt, eaveAtLow: from, eaveAtHigh: to, buildUpVerticalM: mainRoof.buildUpVerticalM } : undefined
    // 005V: a top-storey wall of the main body parallel to the ridge stops where the roof's underside meets it.
    const underEaves = !gable && mainRoof && m.id === main.id && index === topStorey ? round6(mainRoof.eaveY - mainRoof.thicknessM / Math.cos((mainRoof.pitchDeg * Math.PI) / 180)) : undefined
    return { massId: m.id, facade, planeAt, from, to, centreAt: round6(planeAt + (inward * T) / 2), storeyIndex: index, ...(gable ? { gable } : {}), ...(underEaves !== undefined ? { eaveTopY: underEaves } : {}), floorY: l.elevation, storeyHeightM: gable ? round6((mainRoof as NonNullable<typeof mainRoof>).ridgeY - l.elevation) : l.height, wallHeadY: l.wallTop }
  }
  // v3.46: one callout, one opening. Every facade gap of a storey is found first, and each printed callout of that
  // storey belongs to the nearest gap it fits, on any wall (`calloutOwners`); a gap then takes only its own callouts.
  const facadeGaps = new Map<string, ReturnType<typeof planGaps>>()
  const ownersByStorey = new Map<number, Map<string, string>>()
  for (const index of [...new Set(masses.flatMap((x) => x.storeys))].sort((a, b) => a - b)) {
    const entry = planByStorey.get(index)
    if (!entry || !levelOf(index)) continue
    const ownerGaps: CalloutOwnerGap[] = []
    for (const m of masses.filter((x) => x.storeys.includes(index))) {
      for (const facade of ['FRONT', 'EAST', 'REAR', 'WEST'] as const) {
        if (m.openSide === facade) continue
        const host = wallHostOf(m, index, facade)
        const found = planGaps(entry.raster, entry.frame, host, m.wallThicknessM ?? T)
        facadeGaps.set(`${m.id}:${index}:${facade}`, found)
        for (const g of found) ownerGaps.push({ key: gapOwnerKey(host, g.interval), facade, centre: (g.interval[0] + g.interval[1]) / 2, centreAt: host.centreAt, widthM: g.interval[1] - g.interval[0] })
      }
    }
    const storeyCallouts = metrics.evidence.filter((e) => e.kind === 'OPENING_CALLOUT' && e.frameId === entry.plan.frame.id)
    ownersByStorey.set(index, calloutOwners(ownerGaps, nearbyCallouts(entry.frame, storeyCallouts), CALLOUT_REACH_M))
  }
  for (const m of masses) {
    for (const index of m.storeys) {
      const entry = planByStorey.get(index)
      const l = levelOf(index)
      if (!entry || !l) continue
      const callouts = metrics.evidence.filter((e) => e.kind === 'OPENING_CALLOUT' && e.frameId === entry.plan.frame.id)
      // 005L: this storey's own walls, which stand on its footprint over the body
      const r = rectAt(m, index)
      for (const facade of ['FRONT', 'EAST', 'REAR', 'WEST'] as const) {
        // N7-P2R: no wall of its own on the side it shares: the other body's wall is read for that side's doors
        if (m.openSide === facade) continue
        const host = wallHostOf(m, index, facade)
        const wallInput: OpeningReadingInput = { ...(options.featureTrace ? { trace: options.featureTrace } : {}), gaps: facadeGaps.get(`${m.id}:${index}:${facade}`), calloutOwners: ownersByStorey.get(index), onBandViewAccepted: (frameId) => acceptedBandViews.add(frameId), plan: entry.frame, planRaster: entry.raster, host, wallThicknessM: m.wallThicknessM ?? T, callouts, views: [...viewsOf(facade).filter((v) => !openingHeightRefused.has(v.view.registration.frameId) || openingViewOverrides.has(v.view.registration.frameId)), ...openingOnlyViews.filter((v) => v.view.side === (facade === 'WEST' ? 'LEFT' : facade === 'EAST' ? 'RIGHT' : facade))].map((v) => openingViewOverrides.get(v.view.registration.frameId) ?? v), attachedSingleStorey: m.role === 'ATTACHED' && m.storeys.length === 1, onRefused: (r) => gap({ what: `the gap ${r.interval[0].toFixed(2)}..${r.interval[1].toFixed(2)} on the ${facade.toLowerCase()} wall of ${m.id}, storey ${index}`, reason: r.why, status: 'REFUSED', observationIds: [], evidenceIds: [] }), ...(vehicleMouths.has(`${m.id}:${facade}`) && index === 0 ? { vehicleMouth: vehicleMouths.get(`${m.id}:${facade}`) } : {}), ...(index === 0 ? { garageRooms: garagesOf(m, r) } : {}), ...(garageStated ? { garageStated: true } : {}), faceViews: viewsOf(facade).filter((v) => openingHeightRefused.has(v.view.registration.frameId)), ...(terrain !== undefined ? { groundErrorByFrame: new Map([...elevations, ...bandRegistrations.values()].map((e) => [e.frameId, round6(Math.abs(e.bottomY - terrain))])) } : {}), index: hostIndex++ }
        const ordinary = readWallOpenings(wallInput)
        const found = facade === 'FRONT' && index === 0 && m.id === main.id
          ? recessedEntrance(wallInput, masses, ordinary)
          : ordinary
        const faceIndex = hostIndex - 1
        // N8-02B: over a stretch this face shares as one wall, the gaps are read on that wall (below, or by its host)
        const shared = partyWalls.filter((p) => p.storeyIndex === index && ((p.hostMassId === m.id && p.hostFacade === facade) || (p.otherMassId === m.id && OPPOSITE_SIDE[p.hostFacade] === facade)))
        for (const o of found) {
          const sharedHere = shared.find((p) => o.interval[1] > p.span[0] + 0.01 && o.interval[0] < p.span[1] - 0.01)
          if (sharedHere?.open) {
            // N8-03A: where the plan draws no wall, a "gap" is the absence of the wall, not an opening in one
            step({ stage: 'openings', what: `N8-03A: the gap ${o.interval[0].toFixed(2)}..${o.interval[1].toFixed(2)} on the ${facade.toLowerCase()} face of ${m.id}, storey ${index}`, method: 'REFUSED', detail: `omitted: it lies on the open contact ${sharedHere.id} (${sharedHere.span[0].toFixed(2)}..${sharedHere.span[1].toFixed(2)}), where no wall is built; read as ${o.family}${o.elevation ? ` with heights from ${o.elevation.frameId}` : ''}, which is no opening`, inputs: 1, outputs: 0 })
            continue
          }
          if (sharedHere) continue
          // A gap on a face another body stands against is a door between the two bodies, not a facade opening.
          const other = masses.find((xm) => {
            if (xm.id === m.id || !xm.storeys.includes(index)) return false
            const x = rectAt(xm, index)
            return facade === 'EAST' ? Math.abs(x.x0 - r.x1) < 0.05 && o.interval[0] >= x.z0 - 0.05 && o.interval[1] <= x.z1 + 0.05 : facade === 'WEST' ? Math.abs(x.x1 - r.x0) < 0.05 && o.interval[0] >= x.z0 - 0.05 && o.interval[1] <= x.z1 + 0.05 : facade === 'FRONT' ? Math.abs(x.z1 - r.z0) < 0.05 && o.interval[0] >= x.x0 - 0.05 && o.interval[1] <= x.x1 + 0.05 : Math.abs(x.z0 - r.z1) < 0.05 && o.interval[0] >= x.x0 - 0.05 && o.interval[1] <= x.x1 + 0.05
          })
          if (other) {
            // built once: from the main body's side, and between two other bodies from the first of them (005C:
            // an outline frame's attached bodies meet each other, and their doors used to be dropped)
            if (m.role === 'MAIN' || (other.role !== 'MAIN' && m.id < other.id)) sharedDoors.push({ ...o, id: `shared-${o.id}`, family: 'DOOR', headY: round6(o.sillY + CONVENTIONS.doorHeight), otherMassId: other.id, why: `${o.why}; this face is shared with ${other.id}, so the gap is a doorway between the two bodies` })
            continue
          }
          openings.push(o)
        }
        // N8-02B: the one wall the plan draws between this body and the one beside it, read on its own band at its own
        // thickness: its gaps are the doorways between the two bodies
        for (const p of shared.filter((x) => x.hostMassId === m.id && !x.open)) {
          const [from, to] = partyStretch(p, m.wallThicknessM ?? T, masses.find((x) => x.id === p.otherMassId)?.wallThicknessM ?? T)
          const band: WallHost = { massId: m.id, facade, planeAt: partyFarFace(p), from, to, centreAt: round6((p.band[0] + p.band[1]) / 2), storeyIndex: index, floorY: l.elevation, storeyHeightM: l.height, endsAtFaces: true }
          const doors = readWallOpenings({ plan: entry.frame, planRaster: entry.raster, host: band, wallThicknessM: p.thicknessM, callouts, views: [], attachedSingleStorey: false, onRefused: (r) => gap({ what: `the gap ${r.interval[0].toFixed(2)}..${r.interval[1].toFixed(2)} in the wall ${m.id} shares with ${p.otherMassId}, storey ${index}`, reason: r.why, status: 'REFUSED', observationIds: [], evidenceIds: [] }), index: faceIndex })
          // under the main roof's slope the one wall stands as high as the roof's underside over its far face
          const top = host.eaveTopY !== undefined && mainRoof ? round6(host.eaveTopY + Math.abs(host.planeAt - partyFarFace(p)) * Math.tan((mainRoof.pitchDeg * Math.PI) / 180)) : undefined
          for (const o of doors) {
            // v3.53.5: a stretch of that band the plan does not draw, wider than two door leaves and with no leaf drawn
            // in it, is not a doorway under a lintel: the wall does not stand there. It was built as a 2.1 m "door"
            // several metres wide, a wall hanging across a room the plan draws running through.
            if (!o.leaf && !o.leaves && o.widthM > PARTY_GAP_NOT_A_DOOR_M) {
              // its head as a recess's mouth takes it where nothing reads it: under the floor above, or a hand under the eaves
              const eavesTop = index === topStorey && mainRoof ? round6(mainRoof.eaveY - mainRoof.thicknessM / Math.cos((mainRoof.pitchDeg * Math.PI) / 180)) : round6(l.elevation + l.height)
              const ceilingY = round6(Math.min(l.elevation + l.height - slabT, eavesTop - 0.2, top ?? Number.POSITIVE_INFINITY))
              sharedDoors.push({ ...o, id: `shared-${o.id.replace(/^opening-/, 'party-')}`, family: 'DOOR' as const, headY: ceilingY, provenance: { ...o.provenance, head: 'ASSUMED_FOR_RENDERING' }, otherMassId: p.otherMassId, passage: true, why: `the plan draws no wall over ${o.widthM.toFixed(2)} m of the line between ${m.id} and ${p.otherMassId} (${o.interval[0].toFixed(2)}..${o.interval[1].toFixed(2)}), and no door leaf in it — wider than two leaves (${PARTY_GAP_NOT_A_DOOR_M.toFixed(1)} m): the ${p.thicknessM.toFixed(2)} m wall the plan draws beside it does not stand there, and the stretch is open up to the eaves' level (whether a beam hangs below that the plan does not say)` })
              continue
            }
            const door = { ...o, id: `shared-${o.id.replace(/^opening-/, 'party-')}`, family: 'DOOR' as const, headY: round6(o.sillY + CONVENTIONS.doorHeight), otherMassId: p.otherMassId, why: `${o.why.replace(/ in the \w+ wall of \S+/, ` in the ${p.thicknessM.toFixed(2)} m wall ${m.id} shares with ${p.otherMassId}`)}; read on the one band the plan draws between the bodies, so the gap is a doorway between them` }
            if (top !== undefined && o.sillY + CONVENTIONS.doorHeight > top - 0.05) {
              // N8-03C: the main slope is not the last word over this wall: a roof attached to the other body may run
              // over it along valleys, and the main slope is then cut away under it. Decided once the roofs are known.
              underMainSlope.push({ door, band: [p.band[0], p.band[1]], floorY: l.elevation, slopeTopY: top, what: `the doorway ${o.interval[0].toFixed(2)}..${o.interval[1].toFixed(2)} the storey ${index} plan draws in the wall ${m.id} shares with ${p.otherMassId}` })
              continue
            }
            sharedDoors.push(door)
          }
        }
      }
      // 005Y-N3 (H1): one glazing wrapping a corner of this body on this storey: its two pieces are named one assembly
      const here = openings.filter((o) => o.massId === m.id && o.storeyIndex === index)
      for (const c of cornerAssemblies(here, r, T, entry.raster, entry.frame)) {
        const pa = openings.find((x) => x.id === c.a)
        const pb = openings.find((x) => x.id === c.b)
        // 005Y-N5: a pierless corner whose two pieces share one band is opened through the corner block
        const band = pa && pb ? openCornerBand(pa, pb) : { open: false, why: 'a piece is missing' }
        for (const [self, other] of [[c.a, c.b], [c.b, c.a]] as const) {
          const o = openings.find((x) => x.id === self)
          if (!o) continue
          o.cornerWith = other
          if (band.open) {
            const along = o.facade === 'FRONT' || o.facade === 'REAR' ? c.corner.x : c.corner.z
            o.openEnd = Math.abs(o.interval[0] - along) <= Math.abs(o.interval[1] - along) ? 'LOW' : 'HIGH'
          } else o.unresolved.push(`one glazing with ${other} round the corner (${c.corner.x.toFixed(2)}, ${c.corner.z.toFixed(2)}); the plan draws no pier there, but ${band.why}`)
        }
        options.featureTrace?.({ kind: 'CORNER_ASSEMBLY', massId: m.id, storey: index, a: c.a, b: c.b, corner: c.corner, pierInk: c.pierInk, decision: 'READ', open: band.open, why: `${c.why}; ${band.why}` })
        step({ stage: 'openings', what: `the corner assembly ${c.a} + ${c.b}`, method: 'DIRECT', detail: c.why, inputs: 2, outputs: 1 })
      }
    }
  }
  // 005Y-N3 (H5): a printed height the recogniser did not confirm (the lattice's reading alone), whose own runner-up is a
  // head the recogniser did read firmly on this storey while its first reading matches none, takes that common head:
  // openings of one storey share their heads more often than a weak digit is right. Named, both readings kept.
  const calloutConfidence = (id: string): number => metrics.evidence.find((e) => e.id === id)?.confidence ?? 0
  for (const o of openings) {
    const c = o.callout
    if (!c || o.elevation) continue
    const firm = new Set(openings.filter((x) => x !== o && x.storeyIndex === o.storeyIndex && x.callout && calloutConfidence(x.callout.evidenceId) >= FIRM_CALLOUT_CONFIDENCE).map((x) => x.callout?.heightCm as number))
    const commonCm = commonHeadReading(c, calloutConfidence(c.evidenceId), firm)
    const common = commonCm === undefined ? undefined : { cm: commonCm }
    const l = levelOf(o.storeyIndex)
    if (!common || !l) continue
    const h = common.cm / 100
    const sillY = h >= 1.95 ? l.elevation : round6(l.elevation + Math.max(0, 2.2 - h))
    o.unresolved.push(`the printed height reads ${c.heightCm} first and ${common.cm} second, the lattice's reading alone; ${common.cm} is the head the recogniser read firmly on other openings of this storey, and is taken`)
    o.why = `${o.why}; its printed height taken as ${common.cm}, the storey's common head, over a weak ${c.heightCm}`
    options.featureTrace?.({ kind: 'OPENING_COMMON_HEAD', id: o.id, from: c.heightCm, to: common.cm, firmHeadsOnStorey: [...firm].sort(), decision: 'CHANGED' })
    o.callout = { ...c, heightCm: common.cm, resolvedBy: 'COMMON_HEAD' }
    o.sillY = sillY
    o.headY = round6(sillY + h)
    o.provenance = { ...o.provenance, sill: h >= 1.95 ? 'SOURCE_DERIVED' : 'ASSUMED_FOR_RENDERING', head: 'SOURCE_DERIVED' }
  }
  // 005Y-N2: a recess the layout found inside a body (`bayStripsOf`, or any pocket lying within a body's rectangle): the
  // ring wall's gap over its mouth is a PASSAGE, not an opening to fill; two returns and a back wall close it, and the
  // back wall's own openings are read on its line in the plan.
  const pockets: NonNullable<BuildingV2['pockets']> = []
  for (const spec of pocketsOf(layout.recesses)) {
    const { rec, host, region, index, facade, alongX, from, to, mouthAt, backAt, inward } = spec
    const entry = planByStorey.get(index)
    const l = levelOf(index)
    if (!entry || !l) continue
    if (spec.refused) {
      gap({ what: `the recess ${rec.id} in ${host.id}'s ${facade.toLowerCase()} face`, reason: spec.refused, status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
      continue
    }
    // the facade's gaps over the mouth are the mouth itself: taken off the openings, their elevation head kept
    const over = openings.filter((o) => o.massId === host.id && o.facade === facade && o.storeyIndex === index && Math.min(o.interval[1], to) - Math.max(o.interval[0], from) > 0.5 * Math.min(o.widthM, to - from))
    for (const o of over) openings.splice(openings.indexOf(o), 1)
    const read = over.find((o) => o.elevation && o.interval[1] - o.interval[0] >= 0.8 * (to - from))
    const wallTop = main.id === host.id && index === topStorey && mainRoof ? round6(mainRoof.eaveY - mainRoof.thicknessM / Math.cos((mainRoof.pitchDeg * Math.PI) / 180)) : round6(l.elevation + l.height)
    const assumedHead = round6(Math.min(l.elevation + l.height - slabT, wallTop - 0.2))
    let headY = read ? round6(Math.min(read.headY, wallTop - 0.2)) : assumedHead
    const id = `pocket-${host.id}-${index}-${pockets.length}`
    // each wall's face towards the pocket is where the plan's ink says: the recess's region may be cut on the walls'
    // faces or on their centre lines, as the grid fell. Across the line the region gives, at five places along it, the
    // dark run that line falls in or touches (within a wall) is the wall; its edge on the pocket's side is the face.
    const inkFace = (alongWall: 'X' | 'Z', at: number, span: [number, number], pocketSide: 1 | -1): number => {
      const faces: number[] = []
      const mppAcross = (entry.frame.mppX + entry.frame.mppY) / 2
      for (const f of [0.2, 0.35, 0.5, 0.65, 0.8]) {
        const s = span[0] + f * (span[1] - span[0])
        const darkAt = (c: number): boolean => {
          const p = alongWall === 'X' ? entry.frame.toPixel(s, c) : entry.frame.toPixel(c, s)
          return lumaOf(entry.raster, p.x, p.y) < 128
        }
        // walk from the region's line into the wall (away from the pocket) until ink, then on until paper
        let c = at - pocketSide * T
        if (!darkAt(at) && !darkAt(at - pocketSide * mppAcross)) {
          let found = false
          for (let d = 0; d <= T; d += mppAcross) if (darkAt(at - pocketSide * d)) { c = at - pocketSide * d; found = true; break }
          if (!found) continue
        } else c = at
        // from inside the wall, the face on the pocket's side
        let face = c
        for (let d = 0; d <= 1.5 * T; d += mppAcross) {
          if (!darkAt(c + pocketSide * d)) break
          face = c + pocketSide * d
        }
        faces.push(face)
      }
      if (faces.length < 3) return at
      faces.sort((a, b) => a - b)
      const median = faces[Math.floor(faces.length / 2)]
      return Math.abs(median - at) <= T ? round6(median) : at
    }
    const depthAxis: 'X' | 'Z' = alongX ? 'Z' : 'X'
    const lowFace = inkFace(depthAxis === 'Z' ? 'Z' : 'X', from, [Math.min(mouthAt, backAt), Math.max(mouthAt, backAt)], 1)
    const highFace = inkFace(depthAxis === 'Z' ? 'Z' : 'X', to, [Math.min(mouthAt, backAt), Math.max(mouthAt, backAt)], -1)
    const backFace = inkFace(alongX ? 'X' : 'Z', backAt, [lowFace, highFace], inward === 1 ? -1 : 1)
    void depthAxis
    // the walls, each by its face towards the pocket (a wall's line is a face, its material to the left of its run): the
    // returns outside the mouth, from the ring wall's inner face to the back wall's far face; the back wall between them
    const ring0 = mouthAt + inward * T
    const back1 = backFace + inward * T
    const at = (u: number, v: number): { x: number; z: number } => (alongX ? { x: round6(u), z: round6(v) } : { x: round6(v), z: round6(u) })
    const faced = (a: { x: number; z: number }, b: { x: number; z: number }, material: { x: number; z: number }): { start: { x: number; z: number }; end: { x: number; z: number } } => {
      const d = { x: b.x - a.x, z: b.z - a.z }
      return -d.z * material.x + d.x * material.z > 0 ? { start: a, end: b } : { start: b, end: a }
    }
    const lowDir = alongX ? { x: -1, z: 0 } : { x: 0, z: -1 }
    const highDir = alongX ? { x: 1, z: 0 } : { x: 0, z: 1 }
    const deepDir = alongX ? { x: 0, z: inward } : { x: inward, z: 0 }
    const walls: PocketV2['walls'] = [
      { id: `${id}-return-low`, role: 'RETURN', ...faced(at(lowFace, ring0), at(lowFace, back1), lowDir), thicknessM: T },
      { id: `${id}-return-high`, role: 'RETURN', ...faced(at(highFace, ring0), at(highFace, back1), highDir), thicknessM: T },
      { id: `${id}-back`, role: 'BACK', ...faced(at(lowFace, backFace), at(highFace, backFace), deepDir), thicknessM: T },
    ]
    const callouts = metrics.evidence.filter((e) => e.kind === 'OPENING_CALLOUT' && e.frameId === entry.plan.frame.id)
    const backHost: WallHost = { massId: host.id, facade, planeAt: round6(backFace), from: round6(lowFace), to: round6(highFace), centreAt: round6(backFace + (inward * T) / 2), storeyIndex: index, floorY: l.elevation, storeyHeightM: l.height, endsAtFaces: true }
    // EXTERIOR-COMPLETE: the back wall stands parallel to the face it is set back from, so the face's elevation draws its
    // openings at their places along it (an orthographic view keeps no depth): their heights and faces are read there
    const backOpenings = readWallOpenings({ ...(options.featureTrace ? { trace: options.featureTrace } : {}), plan: entry.frame, planRaster: entry.raster, host: backHost, wallThicknessM: T, callouts, views: viewsOf(facade), attachedSingleStorey: false, onRefused: (r) => gap({ what: `the gap ${r.interval[0].toFixed(2)}..${r.interval[1].toFixed(2)} on the back wall of the recess in ${host.id}'s ${facade.toLowerCase()} face`, reason: r.why, status: 'REFUSED', observationIds: [], evidenceIds: [] }), index: hostIndex++ }).map((o) => ({ ...o, id: `${id}-${o.id}` }))
    // E13 (a regression house: the mouth's head read at 2.00 on the front elevation, the 2.10 m door in its back wall standing
    // under it): a passage is no lower than the openings it leads to. A head read below the tallest of them is that
    // opening's head seen through the mouth, not the mouth's: the head stays the storey's ceiling, assumed, and the
    // reading is named.
    const head = passageHead(read ? headY : undefined, backOpenings.map((o) => o.headY), assumedHead)
    const headRead = head.read ? read : undefined
    if (head.refused) gap({ what: `the head of the recess ${id}'s mouth`, reason: `${head.refused} (the ${read?.elevation?.frameId} elevation)`, status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
    headY = head.headY
    const why = `${rec.why}; its mouth ${lowFace.toFixed(2)}..${highFace.toFixed(2)} m between the returns' faces the plan's ink gives, on the ${facade.toLowerCase()} face is a passage${headRead ? `, its head read on the ${headRead.elevation?.frameId} elevation` : read ? ', its head the storey\'s ceiling (assumed: the head the elevation reads is an opening behind the mouth)' : ', its head the storey\'s ceiling (assumed: the elevation does not read it)'}, and ${backOpenings.length} opening${backOpenings.length === 1 ? '' : 's'} stand in its back wall`
    const sid = sighting(entry.plan.frame, `a recess in the ${facade.toLowerCase()} face on the storey ${index} plan`, rec.confidence, [], region.pixelRect)
    const featureId = feature('RECESS', id, { depth: { value: Math.abs(backFace - mouthAt), low: Math.abs(backFace - mouthAt) - 0.05, high: Math.abs(backFace - mouthAt) + 0.05 }, width: { value: highFace - lowFace, low: highFace - lowFace - 0.05, high: highFace - lowFace + 0.05 }, headY: { value: headY, low: headY - 0.1, high: headY + 0.1 } }, [sid], 'SOURCE_DERIVED', why, { storeyIndex: index, hostId: host.featureId, uncertaintyM: 0.05, parameterProvenance: { headY: headRead ? 'IMAGE_METRIC_REGISTERED' : 'ASSUMED_FOR_RENDERING' } })
    relate('HOSTED_BY', featureId, host.featureId, 'the recess opens through this body’s face')
    for (const o of over) gap({ what: `the gap ${o.interval[0].toFixed(2)}..${o.interval[1].toFixed(2)} on the ${facade.toLowerCase()} wall of ${host.id}, storey ${index}`, reason: `it is the mouth of a recess (${id}): a passage, not a ${o.family.toLowerCase().replace(/_/g, ' ')}`, status: 'REFUSED', observationIds: [], evidenceIds: [] })
    pockets.push({ id, massId: host.id, facade, storeyIndex: index, from: round6(lowFace), to: round6(highFace), mouthAt: round6(mouthAt), backAt: round6(backFace), headY, headProvenance: headRead ? 'IMAGE_METRIC_REGISTERED' : 'ASSUMED_FOR_RENDERING', walls, backOpenings, featureId, why })
  }
  // 005Y-N7 (C): a covered terrace or porch cut out of a corner of a body (corner-recess.ts): two pockets, one in each
  // face, whose passages open through the corner, the two back walls the plan draws, and the post at the outer corner
  for (const host of masses.filter((m) => !m.pieceOf)) {
    for (const index of host.storeys) {
      const entry = planByStorey.get(index)
      const l = levelOf(index)
      if (!entry || !l) continue
      const body = rectAt(host, index)
      const rooms = interior.find((i) => i.storeyIndex === index)?.rooms ?? []
      const insideRoom = (r: { x0: number; z0: number; x1: number; z1: number }): boolean => rooms.some((room) => room.label !== undefined && (room.bounds.x0 + room.bounds.x1) / 2 > r.x0 && (room.bounds.x0 + room.bounds.x1) / 2 < r.x1 && (room.bounds.z0 + room.bounds.z1) / 2 > r.z0 && (room.bounds.z0 + room.bounds.z1) / 2 < r.z1)
      for (const zSide of ['FRONT', 'REAR'] as const) {
        for (const xSide of ['WEST', 'EAST'] as const) {
          const notch = readCornerNotch(entry.raster, entry.frame, body, T, xSide, zSide, insideRoom, (why) => options.debug?.(`corner-recess ${host.id} storey ${index}: ${why}`))
          if (!notch) continue
          // a corner already holding a pocket or a balcony is not read twice
          if (pockets.some((p) => p.massId === host.id && p.storeyIndex === index && (p.facade === xSide || p.facade === zSide))) continue
          const wallTop = main.id === host.id && index === topStorey && mainRoof ? round6(mainRoof.eaveY - mainRoof.thicknessM / Math.cos((mainRoof.pitchDeg * Math.PI) / 180)) : round6(l.elevation + l.height)
          const headY = round6(Math.min(l.elevation + l.height - slabT, wallTop - 0.2))
          const assembly = `corner-recess-${host.id}-${index}-${zSide.toLowerCase()}-${xSide.toLowerCase()}`
          const sid = sighting(entry.plan.frame, `a recess cut out of the ${zSide.toLowerCase()}-${xSide.toLowerCase()} corner on the storey ${index} plan`, 0.75)
          const featureId = feature('RECESS', assembly, { width: { value: notch.rect.x1 - notch.rect.x0, low: notch.rect.x1 - notch.rect.x0 - 0.05, high: notch.rect.x1 - notch.rect.x0 + 0.05 }, depth: { value: notch.rect.z1 - notch.rect.z0, low: notch.rect.z1 - notch.rect.z0 - 0.05, high: notch.rect.z1 - notch.rect.z0 + 0.05 }, headY: { value: headY, low: headY - 0.1, high: headY + 0.1 } }, [sid], 'SOURCE_DERIVED', notch.why, { storeyIndex: index, hostId: host.featureId, uncertaintyM: 0.05, parameterProvenance: { headY: 'ASSUMED_FOR_RENDERING' } })
          relate('HOSTED_BY', featureId, host.featureId, 'the recess is cut out of this body’s corner, under its roof')
          const callouts = metrics.evidence.filter((e) => e.kind === 'OPENING_CALLOUT' && e.frameId === entry.plan.frame.id)
          for (const spec of cornerPocketSpecs(notch, body, T)) {
            const { facade, from, to, mouthAt, backAt, openEnd, back } = spec
            // the facade's gaps over the mouth are the open side itself: taken off the openings, and named
            const over = openings.filter((o) => o.massId === host.id && o.facade === facade && o.storeyIndex === index && Math.min(o.interval[1], to) - Math.max(o.interval[0], from) > 0.5 * Math.min(o.widthM, to - from))
            for (const o of over) {
              openings.splice(openings.indexOf(o), 1)
              gap({ what: `the gap ${o.interval[0].toFixed(2)}..${o.interval[1].toFixed(2)} on the ${facade.toLowerCase()} wall of ${host.id}, storey ${index}`, reason: `it is the open side of ${assembly}: a passage, not a ${o.family.toLowerCase().replace(/_/g, ' ')}`, status: 'REFUSED', observationIds: [], evidenceIds: [] })
            }
            const id = `pocket-${host.id}-${index}-${pockets.length}`
            const backHost: WallHost = { massId: host.id, facade, planeAt: round6(back.faceAt), from: round6(back.from), to: round6(back.to), centreAt: round6(back.faceAt + (back.into * T) / 2), storeyIndex: index, floorY: l.elevation, storeyHeightM: l.height, endsAtFaces: true }
            const backOpenings = readWallOpenings({ ...(options.featureTrace ? { trace: options.featureTrace } : {}), plan: entry.frame, planRaster: entry.raster, host: backHost, wallThicknessM: T, callouts, views: [], attachedSingleStorey: false, onRefused: (r) => gap({ what: `the gap ${r.interval[0].toFixed(2)}..${r.interval[1].toFixed(2)} on the back wall of ${assembly}`, reason: r.why, status: 'REFUSED', observationIds: [], evidenceIds: [] }), index: hostIndex++ }).map((o) => ({ ...o, id: `${id}-${o.id}` }))
            const why = `${notch.why}; the ${facade.toLowerCase()} side ${from.toFixed(2)}..${to.toFixed(2)} is open through the corner under a head at the storey's ceiling (assumed: no elevation reads it), and ${backOpenings.length} opening${backOpenings.length === 1 ? '' : 's'} stand in the wall behind it`
            pockets.push({ id, massId: host.id, facade, storeyIndex: index, from, to, mouthAt, backAt, headY, headProvenance: 'ASSUMED_FOR_RENDERING', walls: [{ id: `${id}-back`, role: 'BACK', start: back.start, end: back.end, thicknessM: T }], backOpenings, openEnd, ...(spec.carriesPost && notch.post ? { post: notch.post } : {}), featureId, why })
          }
          step({ stage: 'pockets', what: `a recess cut out of a corner of ${host.id}, storey ${index}`, method: 'DIRECT', detail: notch.why, inputs: 2, outputs: 2 })
        }
      }
    }
  }
  step({ stage: 'pockets', what: 'recesses inside a body’s face', method: 'DISCRETE_SELECTION', detail: pockets.map((p) => `${p.facade} ${p.from.toFixed(2)}..${p.to.toFixed(2)}, ${Math.abs(p.backAt - p.mouthAt).toFixed(2)} m deep, ${p.backOpenings.length} back openings`).join('; ') || 'none', inputs: layout.recesses.length, outputs: pockets.length })
  const openingFeature = (o: OpeningV2): void => {
    const entry = planByStorey.get(o.storeyIndex)
    const sids = entry ? [sighting(entry.plan.frame, `wall gap ${o.interval[0].toFixed(2)}..${o.interval[1].toFixed(2)} on the ${o.facade.toLowerCase()} wall`, 0.7, [], o.planGap.pixelRect)] : []
    if (o.elevation) {
      const f = frameById.get(o.elevation.frameId)
      if (f) sids.push(sighting(f, `opening extent on the ${o.facade.toLowerCase()} render`, o.elevation.confidence))
    }
    const printed = !!o.callout
    const mass = masses.find((m) => m.id === o.massId)
    feature('OPENING', o.id, { from: { value: o.interval[0], low: o.interval[0] - o.uncertaintyM, high: o.interval[0] + o.uncertaintyM }, width: { value: o.widthM, low: o.widthM - o.uncertaintyM, high: o.widthM + o.uncertaintyM }, sillY: { value: o.sillY, low: o.sillY - 0.1, high: o.sillY + 0.1 }, headY: { value: o.headY, low: o.headY - 0.1, high: o.headY + 0.1 } }, sids, o.provenance.head === 'SOURCE_CORROBORATED' ? 'SOURCE_CORROBORATED' : printed ? 'SOURCE_EXACT' : o.elevation ? 'IMAGE_METRIC_REGISTERED' : 'SOURCE_DERIVED', o.why, { storeyIndex: o.storeyIndex, hostId: mass?.featureId, printed, uncertaintyM: o.uncertaintyM, unresolvedProperties: o.unresolved, parameterProvenance: { sillY: o.provenance.sill, headY: o.provenance.head, width: o.provenance.width, profile: o.provenance.profile, family: o.provenance.family }, confidence: o.confidence })
    if (mass) relate('HOSTED_BY', `feat-${o.id}`, mass.featureId, `an opening in the ${o.facade.toLowerCase()} wall`)
    if (o.callout) record({ evidenceId: o.callout.evidenceId, evidenceKind: 'METRIC', what: `callout ${o.callout.widthCm}/${o.callout.heightCm}`, authority: 'HIGH', featureId: `feat-${o.id}`, disposition: 'USED_IN_MODEL', reason: 'the opening’s printed width and height', stage: 'METRIC_SOLVE' })
  }
  for (const o of [...openings, ...sharedDoors]) openingFeature(o)
  step({ stage: 'openings', what: 'openings cut from the plans, sized by callouts and elevations', method: 'DISCRETE_SELECTION', detail: `${openings.length} facade openings (${openings.filter((o) => o.callout).length} with a printed callout, ${openings.filter((o) => o.elevation).length} read on an elevation, ${openings.filter((o) => o.profile === 'RAKED_SINGLE').length} raked) and ${sharedDoors.length} doorway${sharedDoors.length === 1 ? '' : 's'} between bodies`, inputs: masses.length * 4, outputs: openings.length + sharedDoors.length })

  // ---------------------------------------------------------------------------
  // G6. roof details: attached roofs, chimneys, rooflights
  // ---------------------------------------------------------------------------
  const attachedRoofs: BuildingV2['attachedRoofs'] = []
  let sectionReg: ReturnType<typeof registerSection>
  if (sectionFrame) {
    const raster = options.raster(sectionFrame)
    const reg = metrics.coordinateRegistrations.find((r) => r.frameId === sectionFrame.id && r.plane === 'SECTION_HY')
    if (raster && reg) sectionReg = registerSection(raster, reg.metresPerPixelY, reg.originPx.y, [{ axis: 'X', from: world.envelope.x0, to: world.envelope.x1 }, { axis: 'Z', from: world.walled.z0, to: world.walled.z1 }], sectionFrame.id, ridgeY)
    options.debug?.(`section-registration ${sectionFrame.id} ladder ${reg ? `${reg.metresPerPixelY} m/px zero ${reg.originPx.y}` : 'none'} -> ${sectionReg ? `${sectionReg.mpp} m/px origin ${sectionReg.originCol} axis ${sectionReg.axis}` : 'none'}`)
    if (sectionReg) step({ stage: 'registration', what: 'section registered by its wall columns', method: 'DIRECT', detail: `${sectionReg.mpp.toFixed(6)} m/px, a cross-section along ${sectionReg.axis}`, inputs: 1, outputs: 1 })
    // 005Y: the main roof's eaves projection, where the section cuts across its ridge (its own walls give its scale).
    if (raster && mainRoof) {
      const f = mainRoof.footprint
      const across = mainRoof.ridgeAxis === 'X' ? f.z1 - f.z0 : f.x1 - f.x0
      const printed = metrics.evidence.filter((e) => e.kind === 'LEVEL_DATUM' && e.frameId === sectionFrame.id).map((e) => e.value)
      options.checkpoint?.tick({ subphase: ROOF_DETAILS_SUBPHASE })
      const eaves = earlyEaves && reg && Math.abs(earlyEaves.across - across) <= 1e-6 ? earlyEaves.reading : readEavesOverhang(raster, across, { pitchDeg: mainRoof.pitchDeg, thicknessM: mainRoof.thicknessM }, reg ? { zeroRow: reg.originPx.y, mppY: reg.metresPerPixelY, printedLevels: printed } : undefined, options.debug)
      options.debug?.(`eaves: ${eaves ? eaves.why : 'no reading'}`)
      if (eaves) {
        mainRoof.eaves = { overhangM: eaves.overhangM, provenance: eaves.printedLipY !== undefined ? 'SOURCE_CORROBORATED' : 'IMAGE_METRIC_REGISTERED', why: eaves.why }
        step({ stage: 'roof-details', what: 'the eaves projection of the main roof, read on the section', method: 'DIRECT', detail: eaves.why, inputs: 1, outputs: 1 })
      } else gap({ what: 'the eaves projection of the main roof', reason: 'the section does not draw both eaves past the walls along a slope of the stated pitch, in agreement: the roof ends at the walls', status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
    }
  }
  const lowerPlanes: PlaneRoofV2[] = []
  const pitchedAttachedRoofs: BuildingV2['pitchedAttachedRoofs'] = []
  // v3.53.4: wings under the eaves line the main body's roof is drawn with (`RoofExtent`): each with the rectangle its
  // roof stands on — the wing and the strip of the main body behind it, through to that body's far face
  const eavesWings: Array<{ mass: (typeof masses)[number]; over: { x0: number; z0: number; x1: number; z1: number }; ridgeAxis: 'X' | 'Z'; why: string; open: Array<{ rect: { x0: number; z0: number; x1: number; z1: number }; posts: Array<{ x0: number; z0: number; x1: number; z1: number }>; why: string }>; ends?: { min: RoofEnd; max: RoofEnd }; covers?: string[] }> = []
  const canopies: CanopyV2[] = []
  const roofExtent = draft.roofExtent?.taken ? draft.roofExtent : undefined
  // v3.53.4 — a roof crossing the main one. Where a view that looks down the main ridge shows, instead of the main
  // roof's gable, one level top line over the main body and over a body on EACH side of it across the ridge
  // (`readTopWithMain`), a second roof runs through the main one at its height, its ridge across the main ridge, over
  // both bodies and the strip of the main body between them. At the same eaves, pitch and ridge its span is the main
  // roof's own, so its rectangle is that span wide, on the two bodies. An end of the main roof that lies on its eaves
  // line is inside it (hipped into its slope, the two planes one); its own ends, standing free, are gables.
  const crossMembers = new Set<string>()
  if (mainRoof && !mainRoof.ends && mainRoof.authority !== 'CONVENTION' && views.length > 0) {
    const crossAxis: 'X' | 'Z' = mainRoof.ridgeAxis === 'X' ? 'Z' : 'X'
    const f = mainRoof.footprint
    const mainWallTop = levelOf(topStorey)?.wallTop
    const buildUp = mainWallTop !== undefined ? round6(Math.max(0, mainRoof.eaveY - mainWallTop)) : 0
    const found: Array<{ m: (typeof masses)[number]; why: string }> = []
    for (const whole of masses.filter((x) => x.role === 'ATTACHED' && Math.max(...x.storeys) === topStorey)) {
      const sup = layout.roofSupports.find((r) => r.massId === whole.sourceMassId)
      const l = levelOf(topStorey)
      if ((sup && sup.kind !== 'FLAT' && sup.kind !== 'UNKNOWN') || !l) continue
      const m = { ...whole, ...rectAt(whole, topStorey) }
      const form = readAttachedRoofForm({ views, body: m, wallTopY: l.wallTop, eaveBuildUpM: buildUp, statedPitchDeg: mainRoof.pitchDeg, occluders: [...masses.filter((x) => x.id !== m.id), mainRoof.footprint], ceilingY: mainRoof.ridgeY + 1.5, mainRoof, masks: skyMasks })
      if ((form.kind === 'GABLE' || form.kind === 'UNREAD') && form.crossMainTop?.ridgeAxis === crossAxis) found.push({ m, why: form.crossMainTop.why })
    }
    // along the crossing ridge: the main body's two long faces; across it: the main ridge's run
    const [lo, hi] = crossAxis === 'Z' ? [f.z0, f.z1] : [f.x0, f.x1]
    const [r0, r1] = crossAxis === 'Z' ? [f.x0, f.x1] : [f.z0, f.z1]
    const alongOf = (m: { x0: number; z0: number; x1: number; z1: number }): [number, number] => (crossAxis === 'Z' ? [m.z0, m.z1] : [m.x0, m.x1])
    const acrossOf = (m: { x0: number; z0: number; x1: number; z1: number }): [number, number] => (crossAxis === 'Z' ? [m.x0, m.x1] : [m.z0, m.z1])
    const before = found.filter((q) => Math.abs(alongOf(q.m)[1] - lo) <= 0.06)
    const after = found.filter((q) => Math.abs(alongOf(q.m)[0] - hi) <= 0.06)
    if (before.length === 1 && after.length === 1) {
      const span = hi - lo
      const [u0, u1] = [Math.min(acrossOf(before[0].m)[0], acrossOf(after[0].m)[0]), Math.max(acrossOf(before[0].m)[1], acrossOf(after[0].m)[1])]
      const what = `the roof over ${before[0].m.id} and ${after[0].m.id}`
      if (Math.abs(u1 - u0 - span) > CROSS_ROOF_SPAN_SLACK_M) {
        gap({ what, reason: `${before[0].why}: a roof crossing the main one at its height runs over both; at the main roof's eaves and ${mainRoof.pitchDeg}° it is ${span.toFixed(2)} m wide, and the two bodies together span ${(u1 - u0).toFixed(2)} m across it: where it stands on them is not stated, and the roofs here are the convention`, status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
      } else {
        // the span, set on the face the bodies share with an end of the main roof when they share one
        const a0 = Math.abs(u0 - r0) <= 0.06 ? u0 : Math.abs(u1 - r1) <= 0.06 ? u1 - span : round6((u0 + u1 - span) / 2)
        const a1 = round6(a0 + span)
        const [t0, t1] = [alongOf(before[0].m)[0], alongOf(after[0].m)[1]]
        const over = crossAxis === 'Z' ? { x0: a0, x1: a1, z0: t0, z1: t1 } : { x0: t0, x1: t1, z0: a0, z1: a1 }
        const mainEnds = { min: Math.abs(a0 - r0) <= 0.06 ? ('HIP' as const) : ('GABLE' as const), max: Math.abs(a1 - r1) <= 0.06 ? ('HIP' as const) : ('GABLE' as const) }
        const why = `${before[0].why}; so over ${after[0].m.id} (${after[0].why}): one roof runs through the main one at its height, its ridge along ${crossAxis.toLowerCase()}, ${span.toFixed(2)} m wide as the main roof is (the same eaves, ${mainRoof.pitchDeg}° and ridge), from the far end of one body to the far end of the other, a gable at each`
        mainRoof.ends = { ...mainEnds, why: `a second roof crosses the main one at its height (${what}); ${mainEnds.min === 'HIP' || mainEnds.max === 'HIP' ? `the ${mainEnds.min === 'HIP' ? 'lower' : 'upper'} end of the main ridge lies on that roof's eaves line and is inside it, its slope the other roof's` : 'both ends of the main ridge stand clear of it, gables'}` }
        eavesWings.push({ mass: before[0].m, over, ridgeAxis: crossAxis, why, open: [], ends: { min: 'GABLE', max: 'GABLE' }, covers: [after[0].m.id] })
        crossMembers.add(before[0].m.id)
        crossMembers.add(after[0].m.id)
        options.debug?.(`cross roof: ${why}`)
      }
    }
  }
  for (const whole of masses.filter((x) => x.role === 'ATTACHED')) {
    if (crossMembers.has(whole.id)) continue
    const sup = layout.roofSupports.find((r) => r.massId === whole.sourceMassId)
    if (sup && sup.kind !== 'FLAT' && sup.kind !== 'UNKNOWN') continue
    const l = levelOf(Math.max(...whole.storeys))
    if (!l) continue
    // 005L (council B5L-4): the roof is over the top storey's own footprint. Where that storey stands on part of the
    // body only, the rest is covered by that storey's floor, the body's slab: a terrace, not a roof at the top's height.
    const m = { ...whole, ...rectAt(whole, Math.max(...whole.storeys)) }
    // The layout took this body's roof as flat by convention: the plans cannot
    // say otherwise. The elevations can, where they see the body against the sky.
    // v3.46: what the views saw when they could not settle the form (a pitched top whose height they cannot confirm):
    // kept on the roof built by convention, as an unresolved observation, not dropped.
    let unsettledForm: string | undefined
    let formKind: AttachedRoofForm['kind'] | undefined
    if (views.length > 0) {
      const mainWallTop = levelOf(topStorey)?.wallTop
      const stated = mainRoof && mainRoof.authority !== 'CONVENTION' ? mainRoof.pitchDeg : undefined
      const buildUp = mainRoof && mainWallTop !== undefined ? round6(Math.max(0, mainRoof.eaveY - mainWallTop)) : 0
      // B2: each body with its walls' head (a roof over it stands higher: the main roof's footprint carries its ridge)
      const occluders = [...masses.filter((x) => x.id !== m.id).map((x) => ({ x0: x.x0, x1: x.x1, z0: x.z0, z1: x.z1, ...(x.id !== main.id || !mainRoof ? { topY: levelOf(Math.max(...x.storeys))?.wallTop } : {}) })), ...(mainRoof ? [{ ...mainRoof.footprint, topY: mainRoof.ridgeY }] : [])]
      // N8-01: a body whose top storey is the main body's top storey may carry its roof on knee walls, as the main does
      const sharesTop = Math.max(...whole.storeys) === topStorey && topStorey > 0
      const verticalRefused = new Set([...openingHeightRefused].filter((f) => !openingViewOverrides.has(f)))
      const form = readAttachedRoofForm({ views, body: m, wallTopY: l.wallTop, eaveBuildUpM: buildUp, statedPitchDeg: stated, occluders, ceilingY: (mainRoof?.ridgeY ?? l.wallTop) + 1.5, mainRoof, masks: skyMasks, verticalRefused, debug: options.debug, ...(sharesTop ? { topStoreyFloorY: l.elevation } : {}) })
      options.debug?.(`attached roof form ${m.id} (${m.x0},${m.z0}..${m.x1},${m.z1}): ${form.kind}: ${form.why}`)
      formKind = form.kind
      step({ stage: 'roof-details', what: `the form of the roof over ${m.id}, read on the elevations`, method: 'DISCRETE_SELECTION', detail: `${form.kind}: ${form.why}${form.readings.length > 0 ? ` [${form.readings.map((r) => `${r.side.toLowerCase()} ${r.profile.toLowerCase()} ${r.riseM.toFixed(2)} m over ${r.samples} columns`).join('; ')}]` : ''}`, inputs: views.length, outputs: form.readings.length })
      // EXTERIOR-COMPLETE (Bakopy): the main roof runs on over the body: its footprint is carried over it, and the body
      // has no roof of its own (its walls die into the main roof's planes as the main body's do)
      if (form.kind === 'UNDER_MAIN' && mainRoof) {
        const f = form.footprint
        mainRoof = { ...mainRoof, footprint: { x0: Math.min(mainRoof.footprint.x0, f.x0), x1: Math.max(mainRoof.footprint.x1, f.x1), z0: Math.min(mainRoof.footprint.z0, f.z0), z1: Math.max(mainRoof.footprint.z1, f.z1) }, coversZonesWhy: `${mainRoof.coversZonesWhy}; it runs on over ${m.id}: ${form.why}` }
        relate('SUPPORTS', m.featureId, mainRoof.featureId, `the main roof runs on over ${m.id}`)
        continue
      }
      if (form.kind === 'UNREAD' && form.readings.some((r) => r.profile === 'LEVEL' || r.profile === 'PEAKED')) {
        unsettledForm = `the views see a pitched top over ${m.id} they cannot settle (${form.why}); the flat roof here is the convention, not what they show`
        gap({ what: `the form of the roof over ${m.id}`, reason: unsettledForm, status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
      }
      if (form.kind === 'GABLE') {
        const eaveY = form.eaveY ?? round6(l.wallTop + buildUp)
        const layoutOfRoof = attachedGableLayout(m, form.ridgeAxis, form.pitchDeg, eaveY, mainRoof)
        const sids = form.readings.filter((r) => r.profile !== 'LOW').map((r) => frameById.get(r.frameId)).filter((f): f is SourceCoordinateFrame => !!f).map((f) => sighting(f, `pitched roof over ${m.id}`, form.confidence))
        const pitchProvenance: ProvenanceStatus = form.pitchSource === 'STATED' ? 'SOURCE_DERIVED' : 'IMAGE_METRIC_REGISTERED'
        const featureId = feature('ATTACHED_ROOF', `roof-${m.id}`, { pitchDeg: { value: form.pitchDeg, low: form.pitchDeg - 1, high: form.pitchDeg + 1, unit: 'deg' }, eaveY: { value: eaveY, low: eaveY - 0.05, high: eaveY + 0.05 }, ridgeY: { value: layoutOfRoof.ridgeY, low: layoutOfRoof.ridgeY - 0.15, high: layoutOfRoof.ridgeY + 0.15 } }, sids, 'IMAGE_METRIC_REGISTERED', `${form.why}; ${layoutOfRoof.join.why}`, { hostId: m.featureId, uncertaintyM: 0.15, confidence: form.confidence, parameterProvenance: { pitchDeg: pitchProvenance, eaveY: 'SOURCE_DERIVED', ridgeY: 'SOURCE_DERIVED' } })
        relate('SUPPORTS', m.featureId, featureId, 'the body carries its roof')
        if (mainRoof && layoutOfRoof.join.kind === 'VALLEY') relate('MEETS_HOST', featureId, mainRoof.featureId, layoutOfRoof.join.why)
        pitchedAttachedRoofs.push({ massId: m.id, kind: 'GABLE', ridgeAxis: form.ridgeAxis, pitchDeg: layoutOfRoof.adjusted?.pitchDeg ?? form.pitchDeg, pitchSource: form.pitchSource, eaveY: layoutOfRoof.adjusted?.eaveY ?? eaveY, ridgeY: layoutOfRoof.ridgeY, thicknessM: mainRoof?.thicknessM ?? CONVENTIONS.roofThickness, footprint: { x0: m.x0, z0: m.z0, x1: m.x1, z1: m.z1 }, layout: layoutOfRoof, form, featureId, provenance: 'IMAGE_METRIC_REGISTERED' })
        continue
      }
    }
    // B2 (A2: every holdout house got a flat box over its lower part): the page prints a second pitch on the roof's own
    // line ("nachylenie 42 st., 24 st."), a lower roof's; a lower body whose top the elevations did not read as flat
    // carries a gable at that pitch, its ridge running out from the main body (the way the body projects), its eaves at
    // its own walls' head. Which body the second pitch belongs to and which way its ridge runs are not printed: a
    // DISPLAY_ASSUMPTION, named, built as the elevations' gable is (`attachedGableLayout`).
    const secondPitch = (options.statedRoofPitchesDeg ?? []).find((p) => !mainRoof || Math.abs(p - mainRoof.pitchDeg) >= 3)
    if (mainRoof && formKind !== 'FLAT' && Math.max(...whole.storeys) < topStorey) {
      const host = rectAt(main, topStorey)
      const profile = lowerProfile(views, m, host, l.wallTop, secondPitch)
      if (profile) {
        const { ridgeAxis, pitchDeg, lowAtMin, why } = profile
        const eaveY = round6(l.wallTop + Math.max(0.15, mainRoof.buildUpVerticalM))
        const ends: PlaneRoofV2['ends'] = { min: profile.kind === 'HIP' && lowAtMin ? 'HIP' : 'GABLE', max: profile.kind === 'HIP' && !lowAtMin ? 'HIP' : 'GABLE' }
        const lower = profile.kind === 'SHED' ? shedLayout(m, ridgeAxis, pitchDeg, eaveY, lowAtMin) : planeRoofLayout(m, ridgeAxis, pitchDeg, eaveY, ends)
        if (lower.ridgeY < mainRoof.ridgeY - 0.3 && (profile.kind === 'HIP' || lower.ridgeY <= mainRoof.eaveY + 0.25)) {
          const featureId = feature('ATTACHED_ROOF', `roof-${m.id}`, {
            pitchDeg: { value: pitchDeg, low: pitchDeg - 3, high: pitchDeg + 3, unit: 'deg' },
            eaveY: { value: eaveY, low: eaveY - 0.3, high: eaveY + 0.3 },
            ridgeY: { value: lower.ridgeY, low: lower.ridgeY - 0.5, high: lower.ridgeY + 0.5 },
          }, [], 'ASSUMED_FOR_RENDERING', why)
          lowerPlanes.push({ massId: m.id, ridgeAxis, pitchDeg, eaveY, ridgeY: lower.ridgeY, ends, thicknessM: mainRoof.thicknessM,
            layout: lower, featureId, provenance: 'ASSUMED_FOR_RENDERING', why })
          relate('SUPPORTS', m.featureId, featureId, 'the lower body carries the roof drawn on the elevation')
          // A projection over a porch must not also cover a separately roofed wing.
          const f = mainRoof.footprint
          if (profile.kind !== 'HIP' && mainRoof.ridgeAxis !== ridgeAxis) {
            if (ridgeAxis === 'Z' && lowAtMin) f.x0 = Math.max(f.x0, host.x0)
            if (ridgeAxis === 'Z' && !lowAtMin) f.x1 = Math.min(f.x1, host.x1)
            if (ridgeAxis === 'X' && lowAtMin) f.z0 = Math.max(f.z0, host.z0)
            if (ridgeAxis === 'X' && !lowAtMin) f.z1 = Math.min(f.z1, host.z1)
          }
          gap({ what: `the roof over ${m.id}`, reason: why, status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
          step({ stage: 'roof-details', what: `the lower roof over ${m.id}`, method: 'DISCRETE_SELECTION', detail: why, inputs: views.length, outputs: 1 })
          continue
        }
      }
    }
    options.debug?.(`second pitch for ${m.id}: stated ${JSON.stringify(options.statedRoofPitchesDeg ?? [])}, form ${formKind ?? 'none'}, storeys ${whole.storeys.join('/')} of top ${topStorey}, wall head ${l.wallTop} against the main eaves ${mainRoof?.eaveY}`)
    if (secondPitch !== undefined && mainRoof && formKind !== 'FLAT' && (Math.max(...whole.storeys) < topStorey || l.wallTop < mainRoof.eaveY - 0.3)) {
      const mainRect = rectAt(main, topStorey)
      const alongX = Math.abs(m.x1 - mainRect.x0) <= 0.3 || Math.abs(m.x0 - mainRect.x1) <= 0.3
      const ridgeAxis: 'X' | 'Z' = alongX ? 'X' : 'Z'
      const eaveY = round6(l.wallTop + Math.max(0.15, mainRoof.buildUpVerticalM))
      const layoutOfRoof = attachedGableLayout(m, ridgeAxis, secondPitch, eaveY, mainRoof)
      const why = `DISPLAY_ASSUMPTION: the page prints a second roof pitch, ${secondPitch}° beside the main roof's ${mainRoof.pitchDeg}°, and ${m.id} is a lower body whose roof the elevations did not read as flat${formKind ? ` (${formKind.toLowerCase()})` : ''}: a ${secondPitch}° gable over it, its ridge along ${ridgeAxis.toLowerCase()}, the way it projects from the main body, its eaves at its walls' head; the body the pitch belongs to and the ridge's direction are assumed`
      const featureId = feature('ATTACHED_ROOF', `roof-${m.id}`, { pitchDeg: { value: secondPitch, low: secondPitch - 1, high: secondPitch + 1, unit: 'deg' }, eaveY: { value: eaveY, low: eaveY - 0.3, high: eaveY + 0.3 }, ridgeY: { value: layoutOfRoof.ridgeY, low: layoutOfRoof.ridgeY - 0.5, high: layoutOfRoof.ridgeY + 0.5 } }, [], 'ASSUMED_FOR_RENDERING', `${why}; ${layoutOfRoof.join.why}`, { hostId: m.featureId, uncertaintyM: 0.5, confidence: 0.35, unresolvedProperties: ['ridgeAxis', 'endForm'], parameterProvenance: { pitchDeg: 'SOURCE_DERIVED', eaveY: 'ASSUMED_FOR_RENDERING', ridgeY: 'ASSUMED_FOR_RENDERING' } })
      relate('SUPPORTS', m.featureId, featureId, 'the body carries its roof')
      if (layoutOfRoof.join.kind === 'VALLEY') relate('MEETS_HOST', featureId, mainRoof.featureId, layoutOfRoof.join.why)
      const form: Extract<AttachedRoofForm, { kind: 'GABLE' }> = { kind: 'GABLE', ridgeAxis, pitchDeg: secondPitch, pitchSource: 'STATED', measuredRiseM: round6(layoutOfRoof.ridgeY - eaveY), expectedRiseM: round6(layoutOfRoof.ridgeY - eaveY), readings: [], confidence: 0.35, why }
      pitchedAttachedRoofs.push({ massId: m.id, kind: 'GABLE', ridgeAxis, pitchDeg: layoutOfRoof.adjusted?.pitchDeg ?? secondPitch, pitchSource: 'STATED', eaveY: layoutOfRoof.adjusted?.eaveY ?? eaveY, ridgeY: layoutOfRoof.ridgeY, thicknessM: mainRoof.thicknessM, footprint: { x0: m.x0, z0: m.z0, x1: m.x1, z1: m.z1 }, layout: layoutOfRoof, form, featureId, provenance: 'ASSUMED_FOR_RENDERING' })
      gap({ what: `the roof over ${m.id}`, reason: why, status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
      step({ stage: 'roof-details', what: `B2: the roof over ${m.id} at the page's second pitch`, method: 'DISCRETE_SELECTION', detail: why, inputs: 1, outputs: 1 })
      continue
    }
    // v3.53.4 — a wing the plan draws under the main roof's own eaves line carries a pitched roof at those eaves, not a
    // slab. The elevations say first (a flat top they read stands, with the eaves line against it on record); where
    // they cannot see the body — it stands in front of the main roof, not beside it — the eaves line says: the wing's
    // roof stands on the rectangle the eaves enclose with it through the main body, its ridge along that rectangle's
    // longer side when that is the way the wing projects. Longer the other way, the ridge is not stated and the
    // convention stands, named.
    const regionIds = layout.masses.find((x) => x.id === whole.sourceMassId)?.footprintRegionIds ?? []
    const wing = roofExtent?.bodies.find((w) => w.role === 'WING' && regionIds.some((id) => id.endsWith(`-${w.regionId}`)))
    if (wing && roofExtent && mainRoof && formKind !== 'FLAT' && m.storeys.includes(topStorey)) {
      const mainRect = rectAt(main, topStorey)
      const alongZ = m.z1 <= mainRect.z0 + 0.06 || m.z0 >= mainRect.z1 - 0.06
      // the wing's roof stands on all the eaves enclose past the main body: the walled body and any open end of it
      const planFrame = planByStorey.get(topStorey)?.frame
      const worldOf = (r: { x0: number; y0: number; x1: number; y1: number }): { x0: number; z0: number; x1: number; z1: number } | undefined => {
        if (!planFrame) return undefined
        const p = planFrame.toWorld(r.x0, r.y0)
        const q = planFrame.toWorld(r.x1, r.y1)
        return { x0: round6(Math.min(p.x, q.x)), x1: round6(Math.max(p.x, q.x)), z0: round6(Math.min(p.z, q.z)), z1: round6(Math.max(p.z, q.z)) }
      }
      const openEnds = (wing.open ?? []).flatMap((o) => {
        const rect = worldOf(o.rectPx)
        return rect ? [{ rect, posts: o.postsPx.map(worldOf).filter((q): q is NonNullable<typeof q> => !!q), why: o.why }] : []
      })
      const roofed = openEnds.reduce((a, o) => ({ x0: Math.min(a.x0, o.rect.x0), x1: Math.max(a.x1, o.rect.x1), z0: Math.min(a.z0, o.rect.z0), z1: Math.max(a.z1, o.rect.z1) }), { x0: m.x0, x1: m.x1, z0: m.z0, z1: m.z1 })
      const over = alongZ ? { x0: roofed.x0, x1: roofed.x1, z0: Math.min(roofed.z0, mainRect.z0), z1: Math.max(roofed.z1, mainRect.z1) } : { x0: Math.min(roofed.x0, mainRect.x0), x1: Math.max(roofed.x1, mainRect.x1), z0: roofed.z0, z1: roofed.z1 }
      const projects = alongZ ? over.z1 - over.z0 : over.x1 - over.x0
      const across = alongZ ? over.x1 - over.x0 : over.z1 - over.z0
      if (projects >= across) {
        eavesWings.push({ mass: m, over, open: openEnds, ridgeAxis: alongZ ? 'Z' : 'X', why: `${m.id} stands under the eaves line the plan draws around the building (${roofExtent.why}); its roof stands on the ${across.toFixed(2)} × ${projects.toFixed(2)} m rectangle those eaves enclose with it through the main body, its ridge along ${alongZ ? 'z' : 'x'}, the longer side and the way the wing projects` })
        continue
      }
      unsettledForm = `the plan draws ${m.id} under the main roof's own eaves line, so its roof is pitched; but the ${across.toFixed(2)} × ${projects.toFixed(2)} m rectangle those eaves enclose with it is longer across the wing than along it, and which way its ridge runs is not stated; the flat roof here is the convention, not what the plan shows`
      gap({ what: `the form of the roof over ${m.id}`, reason: unsettledForm, status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
    } else if (wing && formKind === 'FLAT') {
      gap({ what: `the form of the roof over ${m.id}`, reason: `the plan draws it under the main roof's eaves line, and the elevations read a flat top over it: the elevations stand`, status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
    }
    let reading: ReturnType<typeof readAttachedRoof>
    if (sectionReg && sectionFrame) {
      const raster = options.raster(sectionFrame)
      const span = sectionReg.axis === 'X' ? { from: m.x0, to: m.x1 } : { from: m.z0, to: m.z1 }
      if (raster) reading = readAttachedRoof(raster, sectionReg, m.id, span, l.elevation, l.wallTop + 1.5)
    }
    // Does the roof project over the zone in front of the body? The top storey plan draws its outline into the zone.
    const zoneInFront = recesses.find((r) => r.side === 'FRONT' && r.storeyIndex === topStorey)
    let projects = false
    const topPlan = planByStorey.get(topStorey)
    if (zoneInFront && topPlan && !m.storeys.includes(topStorey)) {
      // A drawn line near the zone's mouth across the body's width on the top storey's plan.
      const y = topPlan.frame.toPixel(m.x0, zoneInFront.mouthAt + 0.08).y
      const x0 = topPlan.frame.toPixel(m.x0 + 0.3, 0).x
      const x1 = topPlan.frame.toPixel(m.x1 - 0.3, 0).x
      let dark = 0
      let n = 0
      for (let px = Math.min(x0, x1); px <= Math.max(x0, x1); px += 1) {
        n += 1
        for (let dy = -5; dy <= 5; dy += 1) {
          const o = (Math.round(y + dy) * topPlan.raster.width + Math.round(px)) * 4
          const lum = 0.299 * topPlan.raster.data[o] + 0.587 * topPlan.raster.data[o + 1] + 0.114 * topPlan.raster.data[o + 2]
          if (lum < 205) {
            dark += 1
            break
          }
        }
      }
      projects = n > 0 && dark / n > 0.6
    }
    const slabTopY = reading ? reading.slabTopY : l.wallTop
    const slabSoffitY = reading ? reading.slabSoffitY : round6(l.wallTop - CONVENTIONS.roofThickness)
    const footprint = { x0: m.x0, x1: m.x1, z0: projects && zoneInFront ? zoneInFront.mouthAt : m.z0, z1: m.z1 }
    const sids = sectionFrame && reading ? [sighting(sectionFrame, `flat roof slab over ${m.id}`, reading.confidence)] : []
    if (projects && topPlan) sids.push(sighting(topPlan.plan.frame, `roof outline of ${m.id} reaching the zone`, 0.7))
    // v3.53.5: what the base plan's eaves line says of a body it leaves outside the roof it outlines. Lying beyond that
    // roof decides nothing about the body's own; the eaves drawn THROUGH it put its roof below them — a low roof of its
    // own, which a flat one is — and that is kept beside whatever the section or the convention gave.
    const besideEaves = (() => {
      const regionIds = layout.masses.find((x) => x.id === whole.sourceMassId)?.footprintRegionIds ?? []
      const beyond = draft.roofExtent?.beyond?.find((b) => regionIds.some((id) => id.endsWith(`-${b.regionId}`)))
      if (!beyond) return undefined
      return beyond.eavesDrawnThrough
        ? 'the plan draws the main roof\'s eaves line across this body: it stands beside that roof, not under it, and its own roof lies below those eaves — a low roof, as built here'
        : 'the plan\'s eaves line outlines the main roof without this body: it stands beside that roof, which says nothing of what its own roof is'
    })()
    if (besideEaves) step({ stage: 'roof-details', what: `v3.53.5: ${m.id} and the eaves line of the base plan`, method: 'DISCRETE_SELECTION', detail: besideEaves, inputs: 1, outputs: 1 })
    const featureId = feature('ATTACHED_ROOF', `roof-${m.id}`, { slabTopY: { value: slabTopY, low: slabTopY - 0.05, high: slabTopY + 0.05 }, ...(reading?.parapetTopY !== undefined ? { parapetTopY: { value: reading.parapetTopY, low: reading.parapetTopY - 0.05, high: reading.parapetTopY + 0.05 } } : {}) }, sids, reading ? 'SOURCE_EXACT' : 'ASSUMED_FOR_RENDERING', `${reading ? reading.why : 'no section draws this roof; its slab is taken at the storey top'}${unsettledForm ? `; ${unsettledForm}` : ''}${besideEaves ? `; ${besideEaves}` : ''}`, { hostId: m.featureId, uncertaintyM: 0.04, unresolvedProperties: [...(reading ? [] : ['slabTopY']), ...(unsettledForm ? ['form'] : [])], printed: !!reading })
    relate('SUPPORTS', m.featureId, featureId, 'the body carries its roof')
    attachedRoofs.push({ massId: m.id, reading, slabTopY, slabSoffitY, parapetTopY: reading?.parapetTopY, footprint, projectsOverZone: projects, featureId, provenance: reading ? 'SOURCE_EXACT' : 'ASSUMED_FOR_RENDERING' })
    if (reading) for (const e of levels.evidenceIds) record({ evidenceId: e, evidenceKind: 'METRIC', what: 'a level datum', authority: 'HIGH', disposition: 'USED_IN_MODEL', reason: 'the section scale the attached roof was read at', stage: 'METRIC_SOLVE' })
  }
  // v3.54.21 (NEW-H Lyon): the main body is never left open. Where no pitched main roof was inferred over it — its support
  // FLAT, or UNKNOWN with no pitched evidence — and no plane roof, no pitched or flat roof of its own covers it, it
  // carries a flat plate over its top storey through the attached bodies' own path: the section's slab and parapet where
  // the section is registered and reads them, else the storey's wall head by convention (ASSUMED_FOR_RENDERING). The gap
  // "the main roof" stays named; the plate only closes the top (an open box shows its partitions from above).
  {
    // (decided here, beside the attached bodies' plates and before the chimneys and the facade bands read against it)
    const coveredByWings = eavesWings.some((w) => w.mass.id === main.id || w.covers?.includes(main.id)) || crossMembers.has(main.id)
    const ownRoof = attachedRoofs.some((r) => r.massId === main.id) || pitchedAttachedRoofs.some((r) => r.massId === main.id)
    // UNKNOWN counts as unpitched only with no pitched evidence: no stated or printed pitch and no ridge datum (review F1/F8)
    const unpitched = !support || support.kind === 'FLAT' || (support.kind === 'UNKNOWN' && !support.pitchDeg && !support.ridgeLevelM)
    const l = levelOf(topStorey)
    if (!mainRoof && !coveredByWings && !ownRoof && unpitched && l) {
      const m = { ...main, ...rectAt(main, topStorey) }
      let reading: ReturnType<typeof readAttachedRoof>
      if (sectionReg && sectionFrame) {
        const raster = options.raster(sectionFrame)
        const span = sectionReg.axis === 'X' ? { from: m.x0, to: m.x1 } : { from: m.z0, to: m.z1 }
        if (raster) reading = readAttachedRoof(raster, sectionReg, m.id, span, l.elevation, l.wallTop + 1.5)
      }
      const slabTopY = reading ? reading.slabTopY : l.wallTop
      const slabSoffitY = reading ? reading.slabSoffitY : round6(l.wallTop - CONVENTIONS.roofThickness)
      const why = `${support?.kind === 'FLAT' ? 'the layout reads the main roof as flat' : 'no pitched roof was inferred over the main body (no stated pitch, no ridge datum)'}: it carries a flat plate over its top storey, ${reading ? `the section's slab (${reading.why})` : 'at the wall head by convention — its height is not measured'}`
      const featureId = feature('ATTACHED_ROOF', `roof-${m.id}`, { slabTopY: { value: slabTopY, low: slabTopY - 0.05, high: slabTopY + 0.05 }, ...(reading?.parapetTopY !== undefined ? { parapetTopY: { value: reading.parapetTopY, low: reading.parapetTopY - 0.05, high: reading.parapetTopY + 0.05 } } : {}) }, sectionFrame && reading ? [sighting(sectionFrame, `flat roof slab over ${m.id}`, reading.confidence)] : [], reading ? 'SOURCE_EXACT' : 'ASSUMED_FOR_RENDERING', why, { hostId: m.featureId, uncertaintyM: 0.04, unresolvedProperties: reading ? [] : ['slabTopY'], printed: !!reading })
      relate('SUPPORTS', m.featureId, featureId, 'the body carries its roof')
      attachedRoofs.push({ massId: m.id, reading, slabTopY, slabSoffitY, parapetTopY: reading?.parapetTopY, footprint: { x0: m.x0, x1: m.x1, z0: m.z0, z1: m.z1 }, projectsOverZone: false, featureId, provenance: reading ? 'SOURCE_EXACT' : 'ASSUMED_FOR_RENDERING' })
      step({ stage: 'roof', what: 'v3.54.21: the main body closed by a flat plate', method: 'DISCRETE_SELECTION', detail: why, inputs: 1, outputs: 1 })
      if (reading) for (const e of levels.evidenceIds) record({ evidenceId: e, evidenceKind: 'METRIC', what: 'a level datum', authority: 'HIGH', disposition: 'USED_IN_MODEL', reason: 'the section scale the main body\'s flat roof was read at', stage: 'METRIC_SOLVE' })
    }
  }
  // Chimneys.
  const mainRoofTopY = (x: number, z: number): number => {
    if (!mainRoof) return levelsV2[levelsV2.length - 1].wallTop
    const tan = Math.tan((mainRoof.pitchDeg * Math.PI) / 180)
    const across = mainRoof.ridgeAxis === 'Z' ? x : z
    const half = mainRoof.ridgeAxis === 'Z' ? (main.x1 - main.x0) / 2 : (main.z1 - main.z0) / 2
    return mainRoof.ridgeY - Math.min(half, Math.abs(across - mainRoof.ridgeAt)) * tan
  }
  // 005Y-N3 (H4): a chimney rises through the roof over its block, which need not be the main one: a stack over a
  // garage's pitched roof, or in the valley where that roof runs into the main slope, stands on the highest roof
  // surface covering it there. Where no roof the solver built covers the point, the main roof's profile stands as before.
  const roofTopY = (x: number, z: number): number => hostRoofTopAt({ x, z }, { ...(mainRoof ? { main: { footprint: mainRoof.footprint, topAt: mainRoofTopY } } : {}), pitched: pitchedAttachedRoofs, flat: attachedRoofs }, mainRoofTopY)
  const chimneyViews = views.filter((v) => (mainRoof?.ridgeAxis === 'Z' ? v.view.side === 'FRONT' || v.view.side === 'REAR' : v.view.side === 'LEFT' || v.view.side === 'RIGHT'))
  // 005Y-N1: the section that confirms a chimney the plans show on one storey only: the ladder-registered one, or one
  // registered by two independent anchors for this alone (`registerSectionByTwoAnchors`).
  const chimneySection = ((): { section: SectionFrame; raster: Raster; why: string } | undefined => {
    const raster = sectionFrame ? options.raster(sectionFrame) : undefined
    if (!sectionFrame || !raster) return undefined
    if (sectionReg) return { section: sectionReg, raster, why: 'the section registered by its ladder of levels' }
    const levels = metrics.evidence
      .filter((e) => e.kind === 'LEVEL_DATUM' && e.frameId === sectionFrame.id && e.measuredGeometry?.type === 'SEGMENT')
      .map((e) => ({ value: e.value, row: (e.measuredGeometry as { a: { y: number } }).a.y, confidence: e.confidence }))
    // The walls' outer faces: the walled spans.
    const two = registerSectionByTwoAnchors(raster, levels, [{ axis: 'X', from: world.walled.x0, to: world.walled.x1 }, { axis: 'Z', from: world.walled.z0, to: world.walled.z1 }], sectionFrame.id)
    options.debug?.(`chimney-section ${two ? two.why : 'none'}`)
    return two ? { section: two.section, raster, why: two.why } : undefined
  })()
  // 005Y-N2 audit: every interior reading feeds the chimney reader — the filter that stood here (`masses.find(… || true)`)
  // always found a body and so kept every reading; it is gone, and nothing it passed is left out
  const chimneyReadings = readChimneys(interior.map((i) => ({ storeyIndex: i.storeyIndex, blocks: i.blocks })), chimneyViews, roofTopY, options.featureTrace).flatMap((c) => {
    if (c.renderFrames.length > 0 || c.storeysSeen.length >= 2) return [c]
    // 005Y-N1: a block on one storey only, above the roof on no registered render, stands when the section draws a stack
    // over it above the roof — the section is a drawing of the house, as the plans are.
    const s = chimneySection
    const stack = s ? sectionStackOver(s.raster, s.section, s.section.axis === 'X' ? { from: c.x0, to: c.x1 } : { from: c.z0, to: c.z1 }, roofTopY((c.x0 + c.x1) / 2, (c.z0 + c.z1) / 2)) : undefined
    options.featureTrace?.({ kind: 'CHIMNEY_BLOCK', rect: { x0: c.x0, z0: c.z0, x1: c.x1, z1: c.z1 }, section: s ? { frameId: s.section.frameId, axis: s.section.axis, why: s.why } : null, stack: stack ?? null, decision: stack ? 'READ' : 'REJECTED', reason: stack ? `the section draws a stack ${stack.heightM} m above the roof over it` : `seen on one storey and above the roof on no registered render${s ? ', and the section draws no stack over it' : ', and no section is registered'}` })
    if (!stack || !s) return []
    return [{ ...c, topY: stack.topY, sectionFrameId: s.section.frameId, why: `${c.why}; the section draws its stack ${stack.heightM} m above the roof, to ${stack.topY.toFixed(2)} m` }]
  })
  const chimneys: BuildingV2['chimneys'] = chimneyReadings.map((c) => {
    const sids = c.storeysSeen.map((s) => planByStorey.get(s)).filter((e): e is NonNullable<typeof e> => !!e).map((e) => sighting(e.plan.frame, 'solid block of a chimney', 0.7, [], undefined))
    for (const f of c.renderFrames) {
      const frame = frameById.get(f)
      if (frame) sids.push(sighting(frame, 'chimney above the roof line', 0.7))
    }
    if (c.sectionFrameId && sectionFrame && sectionFrame.id === c.sectionFrameId) sids.push(sighting(sectionFrame, 'chimney stack above the roof on the section', 0.6))
    const featureId = feature('CHIMNEY', c.id, { x0: { value: c.x0, low: c.x0 - 0.06, high: c.x0 + 0.06 }, z0: { value: c.z0, low: c.z0 - 0.06, high: c.z0 + 0.06 }, ...(c.topY !== undefined ? { topY: { value: c.topY, low: c.topY - 0.1, high: c.topY + 0.1 } } : {}) }, sids, c.renderFrames.length > 0 ? 'SOURCE_CORROBORATED' : 'SOURCE_DERIVED', c.why, { uncertaintyM: 0.06, unresolvedProperties: c.topY === undefined ? ['topY'] : [], parameterProvenance: { topY: c.topY === undefined ? 'ASSUMED_FOR_RENDERING' : 'IMAGE_METRIC_REGISTERED' } })
    if (c.storeysSeen.length >= 2) relate('SAME_FEATURE_AS', sids[0], sids[1], 'the same block on both storeys’ plans')
    return { ...c, featureId, provenance: c.renderFrames.length > 0 ? 'SOURCE_CORROBORATED' : 'SOURCE_DERIVED' }
  })
  // Rooflights on the side renders.
  const rooflights: BuildingV2['rooflights'] = []
  const planRooflights: PlanRooflightReading[] = []
  const renderRooflights: Array<RooflightReading & { frameIds: string[] }> = []
  if (mainRoof) {
    // 005W-N1: a band-registered view stands for the roof only where its own facade's walls confirmed it: the plan's gaps
    // read on it as openings closed by wall above (readWallOpenings' per-wall check, at least two gaps).
    const confirmedBand = openingOnlyViews.filter((v) => acceptedBandViews.has(v.view.registration.frameId))
    for (const v of [...views, ...confirmedBand]) {
      const eaveSide = mainRoof.ridgeAxis === 'Z' ? (v.view.side === 'LEFT' ? 'LOW' : v.view.side === 'RIGHT' ? 'HIGH' : undefined) : v.view.side === 'FRONT' ? 'LOW' : v.view.side === 'REAR' ? 'HIGH' : undefined
      if (!eaveSide) continue
      const eaveAlong = mainRoof.ridgeAxis === 'Z' ? (eaveSide === 'LOW' ? main.x0 : main.x1) : eaveSide === 'LOW' ? main.z0 : main.z1
      const walledAlong = mainRoof.ridgeAxis === 'Z' ? { from: world.walled.z0, to: world.walled.z1 } : { from: world.walled.x0, to: world.walled.x1 }
      options.checkpoint?.tick({ subphase: ROOF_DETAILS_SUBPHASE })
      const found = readRooflights(v.view, v.raster, { eaveY: mainRoof.eaveY, ridgeY: mainRoof.ridgeY, pitchDeg: mainRoof.pitchDeg, eaveAlong, ridgeAlong: mainRoof.ridgeAt, slope: eaveSide }, walledAlong, options.debug)
      for (const r of found) {
        // Not a chimney: the patch does not overlap a chimney block's run along the ridge on this slope.
        const chimneyThere = chimneys.some((c) => {
          const along = mainRoof.ridgeAxis === 'Z' ? [c.z0, c.z1] : [c.x0, c.x1]
          const across = mainRoof.ridgeAxis === 'Z' ? (c.x0 + c.x1) / 2 : (c.z0 + c.z1) / 2
          const onThisSlope = eaveSide === 'LOW' ? across < mainRoof.ridgeAt : across > mainRoof.ridgeAt
          return onThisSlope && Math.min(along[1], r.alongTo) - Math.max(along[0], r.alongFrom) > -0.05
        })
        if (chimneyThere) continue
        renderRooflights.push({ ...r, frameIds: [r.frameId] })
      }
    }
    // 005X: the rooflights the plan of the storey under the main roof states. The plan says that a rooflight is there, on
    // which slope, where along the ridge and how big; a render only confirms it (or adds one the plan does not state, as
    // before). 005X-N2: the plan is read for them whether or not a render shows one — the plan is the ground, a render
    // only confirms (DEC-UNIVERSAL-OPENING-CORE-003); 005X-N1 had made the reading wait on a render's patch. Reading the
    // callout rings stays the costliest step of the run: the ring search is narrowed by a pooled test that cannot rule
    // out a ring the full test would find (`readTintedCallouts` prefilter), the reading of the candidates is not.
    const topEntry = mainRoof.kind === 'GABLE' ? planByStorey.get(topStorey) : undefined
    if (topEntry) {
      const r = rectAt(main, topStorey)
      const a = topEntry.frame.toPixel(r.x0, r.z1)
      const b = topEntry.frame.toPixel(r.x1, r.z0)
      const region = { x0: Math.min(a.x, b.x), y0: Math.min(a.y, b.y), x1: Math.max(a.x, b.x), y1: Math.max(a.y, b.y) }
      const mpp = (topEntry.frame.mppX + topEntry.frame.mppY) / 2
      // 005Y-N1: a ring the metric reading's recogniser read reads what it read (`withRecognisedHalves`).
      const callouts = withRecognisedHalves(readTintedCallouts(topEntry.raster, { region, frameId: topEntry.frame.frameId, minRadiusPx: Math.max(6, 0.15 / mpp), maxRadiusPx: Math.max(10, 0.45 / mpp), requireBar: true, ...(options.checkpoint ? { checkpoint: options.checkpoint } : {}) }), topEntry.frame.frameId, metrics.calloutRings)
      for (const c of callouts) { const w = topEntry.frame.toWorld(c.circle.cx, c.circle.cy); options.debug?.(`plan-rooflight ring ${c.widthCm}/${c.heightCm} bar ${!!c.bar} at px ${c.circle.cx.toFixed(0)},${c.circle.cy.toFixed(0)} world ${w.x.toFixed(2)},${w.z.toFixed(2)} body ${r.x0},${r.z0}..${r.x1},${r.z1}`) }
      planRooflights.push(...readPlanRooflights(callouts, topEntry.frame, r, T, { ridgeAxis: mainRoof.ridgeAxis, ridgeAt: mainRoof.ridgeAt, pitchDeg: mainRoof.pitchDeg, eaveY: mainRoof.eaveY }, options.featureTrace, topEntry.raster))
      options.debug?.(`plan-rooflights ${callouts.length} rings, ${planRooflights.length} rooflights, ${renderRooflights.length} render patches`)
      step({ stage: 'roof-details', what: 'rooflights stated by the plan under the roof', method: 'DIRECT', detail: `${callouts.length} callout ring${callouts.length === 1 ? '' : 's'} inside the storey, ${planRooflights.length} read as rooflights`, inputs: callouts.length, outputs: planRooflights.length })
      // N8-01: a body with a pitched roof of its own over the same top storey: its plan states its rooflights as the main
      // body's does, and they are cut in its own planes (plumb, as a plane takes them)
      for (const pr of pitchedAttachedRoofs) {
        const body = masses.find((m) => m.id === pr.massId)
        if (!body || Math.max(...body.storeys) !== topStorey) continue
        const br = rectAt(body, topStorey)
        const pa = topEntry.frame.toPixel(br.x0, br.z1)
        const pb = topEntry.frame.toPixel(br.x1, br.z0)
        const own = withRecognisedHalves(readTintedCallouts(topEntry.raster, { region: { x0: Math.min(pa.x, pb.x), y0: Math.min(pa.y, pb.y), x1: Math.max(pa.x, pb.x), y1: Math.max(pa.y, pb.y) }, frameId: topEntry.frame.frameId, minRadiusPx: Math.max(6, 0.15 / mpp), maxRadiusPx: Math.max(10, 0.45 / mpp), requireBar: true, ...(options.checkpoint ? { checkpoint: options.checkpoint } : {}) }), topEntry.frame.frameId, metrics.calloutRings)
        const [lowId, highId] = pitchedPlaneIds(pr.massId)
        const read = readPlanRooflights(own, topEntry.frame, br, T, { ridgeAxis: pr.ridgeAxis, ridgeAt: pr.layout.ridgeAt, pitchDeg: pr.pitchDeg, eaveY: pr.eaveY }, options.featureTrace, topEntry.raster)
        for (const q of read) {
          const id = `${q.id.replace('rooflight-plan-', `rooflight-${pr.massId}-`)}`
          const why = `${q.why}; in the roof of ${pr.massId}, cut plumb in its ${q.slope === 'LOW' ? 'lower' : 'higher'}-coordinate plane`
          const featureId = feature('ROOFLIGHT', id, { along: { value: q.alongFrom, low: q.alongFrom - 0.1, high: q.alongFrom + 0.1 }, width: { value: q.widthM, low: q.widthM - 0.05, high: q.widthM + 0.05 }, length: { value: q.lengthM, low: q.lengthM - 0.05, high: q.lengthM + 0.05 } }, [sighting(topEntry.plan.frame, 'a rooflight callout inside the storey under the roof', q.confidence)], 'SOURCE_DERIVED', why, { uncertaintyM: 0.1, unresolvedProperties: ['exact position up the slope'] })
          rooflights.push({ ...q, id, why, featureId, provenance: 'SOURCE_DERIVED', planeId: q.slope === 'LOW' ? lowId : highId, ridgeAxis: pr.ridgeAxis })
        }
        step({ stage: 'roof-details', what: `rooflights stated by the plan under the roof of ${pr.massId}`, method: 'DIRECT', detail: `${own.length} callout ring${own.length === 1 ? '' : 's'} inside it, ${read.length} read as rooflights`, inputs: own.length, outputs: read.length })
      }
    }
    const overlapsAlong = (p: { alongFrom: number; alongTo: number }, q: { alongFrom: number; alongTo: number }): boolean => Math.min(p.alongTo, q.alongTo) - Math.max(p.alongFrom, q.alongFrom) > 0.5 * Math.min(p.alongTo - p.alongFrom, q.alongTo - q.alongFrom)
    const chimneyAt = (r: { alongFrom: number; alongTo: number; slopeFrom: number; slopeTo: number }): boolean =>
      chimneys.some((c) => {
        const along = mainRoof.ridgeAxis === 'Z' ? [c.z0, c.z1] : [c.x0, c.x1]
        const across = mainRoof.ridgeAxis === 'Z' ? [c.x0, c.x1] : [c.z0, c.z1]
        return Math.min(along[1], r.alongTo) - Math.max(along[0], r.alongFrom) > 0 && Math.min(across[1], Math.max(r.slopeFrom, r.slopeTo)) - Math.max(across[0], Math.min(r.slopeFrom, r.slopeTo)) > 0
      })
    // EXTERIOR-COMPLETE: two readings whose footprints meet on the same slope are one rooflight (or a rooflight and the
    // chimney it cannot share the roof with), however far their centres drifted between the readers: one object, the
    // later reading kept as a sighting of it, never a second cut through the same tiles.
    const across = (r: { slopeFrom: number; slopeTo: number }): [number, number] => [Math.min(r.slopeFrom, r.slopeTo), Math.max(r.slopeFrom, r.slopeTo)]
    const meets = (p: { alongFrom: number; alongTo: number; slopeFrom: number; slopeTo: number }, q: { alongFrom: number; alongTo: number; slopeFrom: number; slopeTo: number }): boolean => {
      const [a0, a1] = across(p)
      const [b0, b1] = across(q)
      return Math.min(p.alongTo, q.alongTo) - Math.max(p.alongFrom, q.alongFrom) > -0.05 && Math.min(a1, b1) - Math.max(a0, b0) > -0.05
    }
    // Plan rooflights, each confirmed where a render shows a patch on the same slope over the same stretch of ridge.
    for (const p of planRooflights) {
      if (chimneyAt(p)) continue
      if (rooflights.some((q) => q.slope === p.slope && meets(p, q))) continue
      const seen = renderRooflights.filter((r) => r.slope === p.slope && overlapsAlong(p, r))
      const sids = [sighting((topEntry as NonNullable<typeof topEntry>).plan.frame, 'a rooflight callout inside the storey under the roof', p.confidence)]
      for (const r of seen) {
        const frame = frameById.get(r.frameId)
        if (frame) sids.push(sighting(frame, 'a light patch in the roof plane over the same stretch of ridge', r.confidence))
      }
      const provenance: ProvenanceStatus = seen.length > 0 ? 'SOURCE_CORROBORATED' : 'SOURCE_DERIVED'
      const why = `${p.why}${seen.length > 0 ? `; a render shows it on the same slope (${seen.map((r) => r.id).join(', ')})` : '; no render confirms it (watermark, contrast or no registered view of that slope)'}`
      const featureId = feature('ROOFLIGHT', p.id, { along: { value: p.alongFrom, low: p.alongFrom - 0.1, high: p.alongFrom + 0.1 }, width: { value: p.widthM, low: p.widthM - 0.05, high: p.widthM + 0.05 }, length: { value: p.lengthM, low: p.lengthM - 0.05, high: p.lengthM + 0.05 } }, sids, provenance, why, { uncertaintyM: 0.1, unresolvedProperties: ['exact position up the slope'] })
      rooflights.push({ ...p, why, featureId, provenance })
    }
    // A patch no plan rooflight explains stays what it was: a rooflight read on a render alone.
    for (const r of renderRooflights) {
      if (rooflights.some((p) => p.slope === r.slope && (overlapsAlong(p, r) || meets(p, r)))) continue
      if (chimneyAt(r)) continue
      const frame = frameById.get(r.frameId)
      const sid = frame ? [sighting(frame, 'a light patch in the roof plane', r.confidence)] : []
      const widthM = round6(r.alongTo - r.alongFrom)
      const lengthM = round6(Math.hypot(r.slopeTo - r.slopeFrom, r.yTo - r.yFrom))
      const featureId = feature('ROOFLIGHT', r.id, { along: { value: r.alongFrom, low: r.alongFrom - 0.1, high: r.alongFrom + 0.1 }, width: { value: widthM, low: widthM - 0.1, high: widthM + 0.1 }, length: { value: lengthM, low: lengthM - 0.15, high: lengthM + 0.15 } }, sid, 'IMAGE_METRIC_REGISTERED', r.why, { uncertaintyM: 0.1, unresolvedProperties: ['exact position up the slope'] })
      rooflights.push({ ...r, featureId, provenance: 'IMAGE_METRIC_REGISTERED', widthM, lengthM })
    }
  }
  step({ stage: 'roof-details', what: 'attached roofs, chimneys, rooflights', method: 'DISCRETE_SELECTION', detail: `${attachedRoofs.length} attached roof${attachedRoofs.length === 1 ? '' : 's'} (${attachedRoofs.filter((r) => r.reading).length} from the section), ${chimneys.length} chimney${chimneys.length === 1 ? '' : 's'}, ${rooflights.length} rooflight${rooflights.length === 1 ? '' : 's'}`, inputs: views.length, outputs: attachedRoofs.length + chimneys.length + rooflights.length })

  // ---------------------------------------------------------------------------
  // I. secondary assemblies: verges, balconies with fascias, railings, portal heads, terraces
  // ---------------------------------------------------------------------------
  const verges: BuildingV2['verges'] = []
  const balconies: BuildingV2['balconies'] = []
  const railings: BuildingV2['railings'] = []
  const portalHeads: BuildingV2['portalHeads'] = []
  const assemblies: FacadeAssemblyHypothesis[] = []
  const members: FacadeMember[] = []
  // B2 (A1 #3): the gable frame is read at whichever ends the ridge has — the front and rear where it runs along z, the
  // two side walls where it runs along x — and never at an end the elevations read as hipped
  if (mainRoof) {
    const gableEnds = mainRoof.ridgeAxis === 'Z' ? (['FRONT', 'REAR'] as const) : (['WEST', 'EAST'] as const)
    for (const side of gableEnds) {
      const atMin = side === 'FRONT' || side === 'WEST'
      if (mainRoof.ends?.[atMin ? 'min' : 'max'] === 'HIP') continue
      const recess = recesses.find((r) => r.side === side && r.storeyIndex === topStorey) ?? recesses.find((r) => r.side === side)
      // a frame is a frame in the plan too: returns standing out of the gable wall. A light band under the roof edge alone
      // is as often the gable's own plaster or a verge board (B2: on the side gables the generalisation reads, three of
      // four such bands were plain gables), and is not taken as a frame
      if (!recess || recess.returns.length === 0) continue
      const [along0, along1] = mainRoof.ridgeAxis === 'Z' ? [main.x0, main.x1] : [main.z0, main.z1]
      for (const v of viewsOf(side)) {
        const member = readVergeMember(v.raster, v.view, { along0, along1, ridgeAlong: mainRoof.ridgeAt, eaveY: mainRoof.eaveY, ridgeY: mainRoof.ridgeY }, recess)
        if (!member) continue
        members.push(member)
        const frame = frameById.get(v.view.registration.frameId)
        const sids = frame ? [sighting(frame, 'verge band along the rake', member.confidence)] : []
        const featureId = feature('ROOF_MEMBER', member.id, { width: { value: member.widthM ?? 0.5, low: (member.widthM ?? 0.5) - 0.08, high: (member.widthM ?? 0.5) + 0.08 } }, sids, recess && recess.returns.length > 0 ? 'SOURCE_CORROBORATED' : 'IMAGE_METRIC_REGISTERED', member.why, { uncertaintyM: 0.06, unresolvedProperties: ['depth'], parameterProvenance: { depth: 'ASSUMED_FOR_RENDERING' } })
        verges.push({ id: member.id, side, planeAt: side === 'FRONT' ? world.envelope.z0 : side === 'REAR' ? world.envelope.z1 : side === 'WEST' ? world.envelope.x0 : world.envelope.x1, member, depthM: 0.3, featureId, provenance: recess && recess.returns.length > 0 ? 'SOURCE_CORROBORATED' : 'IMAGE_METRIC_REGISTERED' })
        // The assembly: returns + verge = the gable frame.
        const frameReturns = returns.filter((r) => r.side === side)
        if (frameReturns.length > 0) {
          const id = `assembly-gable-${side.toLowerCase()}`
          assemblies.push({ id, facadeId: side, kind: 'GABLE_FRAME', memberHypothesisIds: [featureId, ...frameReturns.map((r) => r.featureId)], planeOffsets: { [featureId]: 0, ...Object.fromEntries(frameReturns.map((r) => [r.featureId, 0])) }, evidenceIds: sids, continuityRelations: frameReturns.map((r) => ({ from: r.featureId, to: featureId, kind: 'CONTINUES_AS' as const })), confidence: round6(Math.min(member.confidence, 0.85)), why: `the returns of the ${side.toLowerCase()} recess continue as the verge band along the rakes in the same plane` })
          for (const r of frameReturns) relate('CONTINUES_AS', r.featureId, featureId, 'the return continues into the verge member')
          const fa = feature('FACADE_ASSEMBLY', id, {}, sids, 'SOURCE_CORROBORATED', assemblies[assemblies.length - 1].why, { unresolvedProperties: [] })
          for (const r of frameReturns) relate('PART_OF', r.featureId, fa, 'a member of the gable frame')
          relate('PART_OF', featureId, fa, 'a member of the gable frame')
        }
        break
      }
    }
  }
  // Balconies: an upper-storey recess with a slab across its open interval, read as a fascia at the floor level on the render.
  for (const recess of recesses.filter((r) => r.storeyIndex > 0)) {
    const l = levelOf(recess.storeyIndex)
    const lower = recesses.find((r) => r.side === recess.side && r.storeyIndex === recess.storeyIndex - 1)
    if (!l) continue
    for (const v of viewsOf(recess.side)) {
      for (const open of recess.open) {
        const fascia = readFasciaBand(v.raster, v.view, { along0: open.from, along1: open.to }, l.elevation, recess.mouthAt, options.debug ? (s) => options.debug?.(`balcony ${recess.side} storey ${recess.storeyIndex} ${open.from.toFixed(2)}..${open.to.toFixed(2)} (frame ${v.view.registration.frameId}): ${s}`) : undefined)
        if (!fascia) continue
        // Where along the mouth the fascia actually runs: the columns that carry the band.
        const extent = fasciaExtent(v.raster, v.view, open, fascia.y)
        if (!extent) continue
        members.push(fascia)
        const frame = frameById.get(v.view.registration.frameId)
        const sids = frame ? [sighting(frame, 'balcony fascia band', fascia.confidence)] : []
        const plan = planByStorey.get(recess.storeyIndex)
        if (plan) sids.push(sighting(plan.plan.frame, 'balcony floor in the zone', 0.6))
        const thickness = round6(fascia.y[1] - fascia.y[0])
        const topY = round6(Math.min(l.elevation + 0.05, fascia.y[1]))
        const id = `balcony-${recess.side.toLowerCase()}-${recess.storeyIndex}`
        const featureId = feature('BALCONY', id, { from: { value: extent.from, low: extent.from - 0.1, high: extent.from + 0.1 }, to: { value: extent.to, low: extent.to - 0.1, high: extent.to + 0.1 }, topY: { value: topY, low: topY - 0.05, high: topY + 0.05 }, thickness: { value: thickness, low: thickness - 0.08, high: thickness + 0.08 } }, sids, 'IMAGE_METRIC_REGISTERED', `${fascia.why}; the slab top is the storey floor`, { storeyIndex: recess.storeyIndex, uncertaintyM: 0.05, unresolvedProperties: ['slab section (fascia only)'] })
        const z0 = recess.side === 'FRONT' ? recess.mouthAt : recess.backAt
        const z1 = recess.side === 'FRONT' ? recess.backAt : recess.mouthAt
        balconies.push({ id, kind: 'BALCONY', side: recess.side, storeyIndex: recess.storeyIndex, x0: extent.from, z0: Math.min(z0, z1), x1: extent.to, z1: Math.max(z0, z1), topY, thicknessM: thickness, fascia, featureId, provenance: 'IMAGE_METRIC_REGISTERED', why: fascia.why })
        const rail = readRailing(v.raster, v.view, { along0: extent.from, along1: extent.to }, topY, recess.mouthAt)
        if (rail) {
          const rid = `railing-${recess.side.toLowerCase()}-${recess.storeyIndex}`
          const rf = feature('RAILING', rid, { height: { value: rail.y[1] - rail.y[0], low: rail.y[1] - rail.y[0] - 0.08, high: rail.y[1] - rail.y[0] + 0.08 } }, sids, 'IMAGE_METRIC_REGISTERED', rail.why, { storeyIndex: recess.storeyIndex, hostId: featureId, uncertaintyM: 0.05, unresolvedProperties: ['post spacing'] })
          relate('SUPPORTS', featureId, rf, 'the balustrade stands on the slab')
          const zr = recess.side === 'FRONT' ? recess.mouthAt + 0.05 : recess.mouthAt - 0.05
          railings.push({ id: rid, storeyIndex: recess.storeyIndex, start: { x: round6(extent.from + 0.05), z: round6(zr) }, end: { x: round6(extent.to - 0.05), z: round6(zr) }, baseY: topY, heightM: round6(rail.y[1] - rail.y[0]), featureId: rf, provenance: 'IMAGE_METRIC_REGISTERED', why: rail.why })
        }
        // A fascia that runs on past the balcony over an attached body's zone is that body's roof edge: the portal head.
        for (const m of masses.filter((x) => x.role === 'ATTACHED')) {
          const roof = attachedRoofs.find((r) => r.massId === m.id)
          if (!roof || !roof.projectsOverZone) continue
          // The head belongs to the side the roof projects towards: the zone in front of the body.
          if (recess.side !== 'FRONT' || portalHeads.some((h) => h.massId === m.id)) continue
          const across = fasciaExtent(v.raster, v.view, { from: m.x0, to: m.x1 }, fascia.y)
          if (!across || across.to - across.from < (m.x1 - m.x0) * 0.6) continue
          const pid = `portal-head-${m.id}`
          const pf = feature('FACADE_MEMBER', pid, { y0: { value: fascia.y[0], low: fascia.y[0] - 0.05, high: fascia.y[0] + 0.05 }, y1: { value: fascia.y[1], low: fascia.y[1] - 0.05, high: fascia.y[1] + 0.05 } }, sids, 'SOURCE_CORROBORATED', `the fascia band continues across ${m.id}’s zone at the same level: the projecting roof’s edge`, { uncertaintyM: 0.05 })
          relate('CONTINUES_AS', featureId, pf, 'the balcony fascia continues as the portal head')
          relate('SUPPORTS', m.featureId, pf, 'the attached body carries the head')
          portalHeads.push({ id: pid, massId: m.id, x0: m.x0, x1: m.x1, z0: roof.footprint.z0, z1: lower ? lower.backAt : roof.footprint.z0 + 1, y0: fascia.y[0], y1: fascia.y[1], continuesFromId: id, featureId: pf, provenance: 'SOURCE_CORROBORATED', why: `the roof of ${m.id} projects over its zone; its edge is the ${(fascia.y[1] - fascia.y[0]).toFixed(2)} m band` })
          assemblies.push({ id: `assembly-portal-${m.id}`, facadeId: recess.side, kind: 'PORTAL_FRAME', memberHypothesisIds: [pf, featureId, ...returns.filter((r) => r.side === recess.side && r.storeyIndex === 0).map((r) => r.featureId)], planeOffsets: {}, evidenceIds: sids, continuityRelations: [{ from: featureId, to: pf, kind: 'CONTINUES_AS' }], confidence: 0.7, why: 'the balcony fascia, the projecting roof edge and the ground-storey returns frame the portal' })
        }
        break
      }
    }
  }
  // 005Y-N7 (C): balconies that stand proud of the wall: the outline the plan of the storey draws beyond a face, in
  // front of floor-level doors, closed back to the face at both ends (projecting-balcony.ts)
  for (const [storey, plan] of [...planByStorey].sort(([a], [b]) => a - b)) {
    const l = levelOf(storey)
    if (storey === 0 || !l) continue
    // EXTERIOR-COMPLETE: then, on a face that has no balcony yet, the French windows an elevation read behind a
    // balustrade (`behindBalustradeGroups`): the plan's outline in front of them is what makes them a balcony's doors
    const passes = [
      ...floorLevelDoorGroups(openings, storey, l.elevation).flatMap((g) => doorSpanCandidates(g, openings)).map((group) => ({ group, behind: false })),
      ...behindBalustradeGroups(openings, storey, l.elevation).flatMap((g) => doorSpanCandidates(g, openings)).map((group) => ({ group, behind: true })),
    ]
    for (const { group, behind } of passes) {
      if (balconies.some((b) => b.storeyIndex === storey && b.side === group.side)) continue
      const mass = masses.find((m) => m.id === group.massId)
      if (!mass) continue
      const wallSpan: [number, number] = group.side === 'FRONT' || group.side === 'REAR' ? [mass.x0, mass.x1] : [mass.z0, mass.z1]
      const outline = readBalconyOutline(plan.raster, plan.frame, group.side, group.planeAt, group.span, wallSpan, (why) => options.debug?.(`proud-balcony ${group.side} storey ${storey} doors ${group.span.join('..')} face ${group.planeAt}: ${why}`))
      if (!outline) continue
      // EXTERIOR-COMPLETE: French windows a balustrade stands in front of only where the face's elevation draws one
      // across them, above the floor
      if (behind && !viewsOf(group.side).some((v) => readRailing(v.raster, v.view, { along0: group.span[0], along1: group.span[1] }, l.elevation, group.planeAt))) continue
      const rect = balconyRect(group.side, group.planeAt, outline)
      const id = `balcony-${group.side.toLowerCase()}-${storey}-proud`
      const sids = [sighting(plan.plan.frame, 'balcony outline beyond the face', 0.75)]
      const featureId = feature('BALCONY', id, { from: { value: outline.from, low: outline.from - 0.05, high: outline.from + 0.05 }, to: { value: outline.to, low: outline.to - 0.05, high: outline.to + 0.05 }, reach: { value: outline.reach, low: outline.reach - 0.05, high: outline.reach + 0.05 } }, sids, 'SOURCE_DERIVED', `${outline.why}; it opens from ${group.openingIds.join(', ')}`, { storeyIndex: storey, uncertaintyM: 0.05, unresolvedProperties: ['slab thickness', 'balustrade height and infill'], parameterProvenance: { thickness: 'ASSUMED_FOR_RENDERING' } })
      balconies.push({ id, kind: 'BALCONY', side: group.side, storeyIndex: storey, ...rect, topY: l.elevation, thicknessM: BALCONY_SLAB_ASSUMED_M, projecting: true, featureId, provenance: 'SOURCE_DERIVED', why: `${outline.why}; the slab is ${BALCONY_SLAB_ASSUMED_M} m thick and its balustrade ${BALUSTRADE_HEIGHT_ASSUMED_M} m high for viewing (DISPLAY_ASSUMPTION: a plan draws neither)` })
      const path = balustradePath(group.side, group.planeAt, outline)
      const rid = `railing-${group.side.toLowerCase()}-${storey}-proud`
      const rf = feature('RAILING', rid, { height: { value: BALUSTRADE_HEIGHT_ASSUMED_M, low: 0.9, high: 1.2 } }, sids, 'SOURCE_DERIVED', 'the balustrade round the outline’s three free edges', { storeyIndex: storey, hostId: featureId, uncertaintyM: 0.05, unresolvedProperties: ['height (assumed)', 'infill'], parameterProvenance: { height: 'ASSUMED_FOR_RENDERING' } })
      relate('SUPPORTS', featureId, rf, 'the balustrade stands on the slab')
      relate('MEETS_HOST', featureId, mass.featureId, 'the slab projects from this body’s face at its floor')
      railings.push({ id: rid, storeyIndex: storey, start: path[0], end: path[path.length - 1], path, hostId: id, baseY: l.elevation, heightM: BALUSTRADE_HEIGHT_ASSUMED_M, featureId: rf, provenance: 'SOURCE_DERIVED', why: `round the three free edges of ${id}; ${BALUSTRADE_HEIGHT_ASSUMED_M} m high for viewing (DISPLAY_ASSUMPTION)` })
      step({ stage: 'facade', what: `a balcony standing proud of the ${group.side.toLowerCase()} face, storey ${storey}`, method: 'DIRECT', detail: outline.why, inputs: group.openingIds.length, outputs: 1 })
      if (behind) {
        // its doors reach the floor: what the elevation read as their sill is the balustrade's top
        for (const o of openings) {
          if (!group.openingIds.includes(o.id)) continue
          const readSill = round6(o.sillY - l.elevation)
          o.sillY = l.elevation
          o.provenance = { ...o.provenance, sill: 'SOURCE_DERIVED' }
          if (o.family === 'WINDOW') o.family = 'GLAZED_DOOR'
          o.stepsOnto = { kind: 'BALCONY', id, observed: true }
          delete o.glazingToFloor
          o.unresolved = [...o.unresolved, `a French window onto ${id}: its sill is the balcony floor (the elevation read ${readSill.toFixed(2)} m, the balustrade's top in front of it)`]
        }
      }
    }
  }
  // E13: an upper storey's window to the floor wider than one leaf (`FRENCH_WINDOW_NOTE`) is a door where the model now
  // stands something to step out onto in front of it — a balcony slab of its storey, or a flat roof of a lower body at
  // its floor — and a French window everywhere else (`stepOutDoors`).
  for (const o of stepOutDoors(openings, balconies, attachedRoofs, (s) => levelOf(s)?.elevation)) {
    o.opening.family = 'GLAZED_DOOR'
    // v3.51 (C2): the relation to what it steps out onto is the source's, recorded on the opening itself; the typed
    // French-window meaning ends here (the note for people is replaced below)
    o.opening.stepsOnto = { kind: o.kind, id: o.onto, observed: true }
    delete o.opening.glazingToFloor
    const floor = levelOf(o.opening.storeyIndex)?.elevation ?? o.opening.sillY
    const readSill = round6(o.opening.sillY - floor)
    if (o.behindBalustrade) {
      o.opening.sillY = floor
      o.opening.provenance = { ...o.opening.provenance, sill: 'SOURCE_DERIVED' }
    }
    o.opening.unresolved = [...o.opening.unresolved.filter((u) => u !== FRENCH_WINDOW_NOTE), o.behindBalustrade ? `a door onto ${o.onto}: its sill is the floor there (the elevation read ${readSill.toFixed(2)} m, the balustrade's top in front of it)` : `a door onto ${o.onto}: it opens to the floor there`]
    step({ stage: 'openings', what: `${o.opening.id} opens onto ${o.onto}`, method: 'DIRECT', detail: `a window to the floor with ${o.onto} in front of it, at its floor`, inputs: 2, outputs: 1 })
  }
  // Terraces: the recess floors at the ground storey, and the outlined platform beyond the mouth where the plan draws one.
  const terraces: TerraceV2[] = []
  const groundPlan = planByStorey.get(0)
  for (const recess of recesses.filter((r) => r.storeyIndex === 0)) {
    const l = levelOf(0)
    if (!l) continue
    const ax = recess.side === 'FRONT' || recess.side === 'REAR'
    for (const open of recess.open) {
      const id = `terrace-${recess.side.toLowerCase()}-${Math.round(open.from * 100)}`
      const floorRect = ax ? { x0: open.from, x1: open.to, z0: Math.min(recess.mouthAt, recess.backAt), z1: Math.max(recess.mouthAt, recess.backAt) } : { x0: Math.min(recess.mouthAt, recess.backAt), x1: Math.max(recess.mouthAt, recess.backAt), z0: open.from, z1: open.to }
      // The platform beyond the mouth, across the recess's whole span (returns included).
      const ext = groundPlan ? readTerraceExtension(groundPlan.raster, groundPlan.frame, recess.side, recess.mouthAt, [recess.spanFrom, recess.spanTo]) : undefined
      // A platform that would run into another body is not this terrace's.
      const extClear = ext && !masses.some((m) => {
        const far = recess.mouthAt + (recess.side === 'FRONT' || recess.side === 'WEST' ? -1 : 1) * ext.reach
        const c0 = Math.min(recess.mouthAt, far)
        const c1 = Math.max(recess.mouthAt, far)
        return ax ? m.x0 < ext.to - 0.05 && m.x1 > ext.from + 0.05 && m.z0 < c1 - 0.05 && m.z1 > c0 + 0.05 : m.z0 < ext.to - 0.05 && m.z1 > ext.from + 0.05 && m.x0 < c1 - 0.05 && m.x1 > c0 + 0.05
      })
      const extension = ext && extClear ? ext : undefined
      const polygon = terracePolygon(recess.side, recess.mouthAt, recess.backAt, [open.from, open.to], extension)
      const drawn = groundPlan ? drawnShareOf(groundPlan.raster, groundPlan.frame, floorRect) : 0
      const plinth = terrain !== undefined ? round6(l.elevation - terrain) : 0.15
      const sids = groundPlan ? [sighting(groundPlan.plan.frame, extension ? 'the recess floor and the outlined platform beyond its mouth' : 'the recess floor', extension ? 0.8 : 0.6)] : []
      if (sectionFrame && terrain !== undefined) sids.push(sighting(sectionFrame, 'terrain datum', 0.8))
      const massIds = masses.filter((m) => m.storeys.includes(0) && (recess.side === 'FRONT' ? Math.abs(m.z0 - recess.backAt) < 0.1 && m.x0 < open.to && m.x1 > open.from : recess.side === 'REAR' ? Math.abs(m.z1 - recess.backAt) < 0.1 && m.x0 < open.to && m.x1 > open.from : recess.side === 'WEST' ? Math.abs(m.x0 - recess.backAt) < 0.1 && m.z0 < open.to && m.z1 > open.from : Math.abs(m.x1 - recess.backAt) < 0.1 && m.z0 < open.to && m.z1 > open.from)).map((m) => m.id)
      const provenance: ProvenanceStatus = 'SOURCE_DERIVED'
      const featureId = feature('TERRACE', id, { topY: { value: l.elevation, low: l.elevation - 0.02, high: l.elevation + 0.02 }, thickness: { value: plinth, low: plinth - 0.05, high: plinth + 0.05 }, ...(extension ? { reach: { value: extension.reach, low: extension.reach - 0.05, high: extension.reach + 0.05 } } : {}) }, sids, provenance, extension ? `the recess floor, continuing ${extension.reach.toFixed(2)} m past the mouth to the outline the plan draws (${extension.why})` : 'the recess floor at the threshold', { storeyIndex: 0, unresolvedProperties: terrain === undefined ? ['thickness (the terrain datum was not read)'] : [], parameterProvenance: { thickness: terrain === undefined ? 'ASSUMED_FOR_RENDERING' : 'SOURCE_DERIVED' } })
      terraces.push({ id, storeyIndex: 0, side: recess.side, polygon, topY: l.elevation, thicknessM: plinth, surface: extension || drawn >= 0.3 ? 'PAVED' : 'UNKNOWN', edge: plinth > 0.05 ? 'PLINTH' : 'FLUSH', massIds, ...(extension && groundPlan ? { extension: { from: extension.from, to: extension.to, reach: extension.reach, frameId: groundPlan.plan.frame.id, why: extension.why } } : {}), featureId, provenance, why: extension ? `the floor of the ${recess.side.toLowerCase()} recess and the platform the plan outlines beyond it` : `the floor of the ${recess.side.toLowerCase()} recess` })
      for (const m of massIds) relate('MEETS_HOST', featureId, masses.find((x) => x.id === m)?.featureId ?? m, 'the terrace lies against this body at its threshold')
    }
  }
  // 005Q (N1, review round 1): a platform the plan outlines beyond a wall strip would start from the wall's outer face,
  // which is unresolved; it is named, never built (no recess is read in the strip to carry it)
  if (groundPlan && levelOf(0)) {
    for (const zone of layout.footprintRegions.filter((r) => r.kind === 'ZONE' && isWallStripZone(r.id, layout.unresolved))) {
      const side = sideOfZone(zone.id)
      if (!side) continue
      const zb = ringBounds(zone.ring)
      const zoneV2 = { x0: zb.x0, x1: zb.x1, z0: flipZ(world, zb.z1), z1: flipZ(world, zb.z0) }
      const mouthAt = side === 'FRONT' ? zoneV2.z0 : side === 'REAR' ? zoneV2.z1 : side === 'WEST' ? zoneV2.x0 : zoneV2.x1
      const backAt = side === 'FRONT' ? zoneV2.z1 : side === 'REAR' ? zoneV2.z0 : side === 'WEST' ? zoneV2.x1 : zoneV2.x0
      // across the ground-storey bodies whose face stands on the strip's back, as the recess reading probes (review round 2)
      const standing = masses.filter((m) => m.storeys.includes(0) && (side === 'FRONT' ? Math.abs(m.z0 - backAt) : side === 'REAR' ? Math.abs(m.z1 - backAt) : side === 'WEST' ? Math.abs(m.x0 - backAt) : Math.abs(m.x1 - backAt)) < 0.15)
      if (standing.length === 0) continue
      const along = side === 'FRONT' || side === 'REAR'
      const span: [number, number] = [Math.min(...standing.map((m) => (along ? m.x0 : m.z0))), Math.max(...standing.map((m) => (along ? m.x1 : m.z1)))]
      const ext = readTerraceExtension(groundPlan.raster, groundPlan.frame, side, mouthAt, span)
      if (ext) gap({ what: `the platform the plan outlines beyond the ${side.toLowerCase()} wall`, reason: `an outline ${ext.reach.toFixed(2)} m out from the plan's extent (${ext.why}) lies beyond a wall the body was cut short of; it is not built: the wall's outer face it would start from is unresolved`, status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
    }
  }
  // 005Y-N7 (C): a pergola beside the house: posts the ground plan draws as solid squares on the corners of a frame
  // against a face (pergola.ts); its height and beams are assumed for viewing, and named
  const pergolas: NonNullable<BuildingV2['pergolas']> = []
  const groundLevel = levelOf(0)
  const mainGround = masses.find((m) => m.role === 'MAIN' && m.storeys.includes(0))
  if (groundPlan && groundLevel && mainGround) {
    const body = rectAt(mainGround, 0)
    const posts = findPosts(groundPlan.raster, groundPlan.frame, body).filter((p) => !masses.some((m) => m.storeys.includes(0) && (p.x0 + p.x1) / 2 > rectAt(m, 0).x0 - 0.05 && (p.x0 + p.x1) / 2 < rectAt(m, 0).x1 + 0.05 && (p.z0 + p.z1) / 2 > rectAt(m, 0).z0 - 0.05 && (p.z0 + p.z1) / 2 < rectAt(m, 0).z1 + 0.05))
    options.debug?.(`pergola posts ${posts.map((p) => `${((p.x0 + p.x1) / 2).toFixed(2)},${((p.z0 + p.z1) / 2).toFixed(2)}`).join(' ')}`)
    const reading = pergolaFromPosts(posts, body)
    if (reading) {
      const id = `pergola-${reading.side.toLowerCase()}`
      const topY = round6(groundLevel.elevation + PERGOLA_HEIGHT_ASSUMED_M)
      const sids = [sighting(groundPlan.plan.frame, 'pergola posts outside the walls', 0.75)]
      const featureId = feature('PERGOLA', id, { width: { value: reading.rect.x1 - reading.rect.x0, low: reading.rect.x1 - reading.rect.x0 - 0.1, high: reading.rect.x1 - reading.rect.x0 + 0.1 }, depth: { value: reading.rect.z1 - reading.rect.z0, low: reading.rect.z1 - reading.rect.z0 - 0.1, high: reading.rect.z1 - reading.rect.z0 + 0.1 } }, sids, 'SOURCE_DERIVED', reading.why, { storeyIndex: 0, uncertaintyM: 0.1, unresolvedProperties: ['height (assumed)', 'beam section (assumed)', 'slats or roofing over the frame'], parameterProvenance: { height: 'ASSUMED_FOR_RENDERING' } })
      relate('MEETS_HOST', featureId, mainGround.featureId, `the frame stands against the ${reading.side.toLowerCase()} face`)
      pergolas.push({ id, side: reading.side, rect: reading.rect, posts: reading.posts, topY, featureId, why: `${reading.why}; ${PERGOLA_HEIGHT_ASSUMED_M} m high with ${PERGOLA_BEAM_ASSUMED.width} × ${PERGOLA_BEAM_ASSUMED.depth} m beams for viewing (DISPLAY_ASSUMPTION: a plan draws neither)` })
      step({ stage: 'facade', what: `a pergola against the ${reading.side.toLowerCase()} face`, method: 'DIRECT', detail: reading.why, inputs: posts.length, outputs: reading.posts.length })
    }
  }
  step({ stage: 'facade', what: 'verge members, balconies, railings, portal heads', method: 'DISCRETE_SELECTION', detail: `${verges.length} verge members, ${balconies.filter((b) => b.kind === 'BALCONY').length} balconies, ${railings.length} railings, ${portalHeads.length} portal heads, ${assemblies.length} assemblies`, inputs: views.length, outputs: verges.length + balconies.length + railings.length + portalHeads.length })
  // The stripe rule, recorded: every LINEAR_VOLUME_CANDIDATE that no member accounts for is a stripe.
  for (const o of graph.observations.filter((x) => x.kind === 'LINEAR_VOLUME_CANDIDATE')) {
    const frame = frameById.get(o.frameId)
    const v = views.find((x) => x.view.registration.frameId === o.frameId)
    if (!frame || !v) {
      record({ evidenceId: o.id, evidenceKind: 'OBSERVATION', what: 'a linear volume candidate on an unregistered view', authority: 'LOW', disposition: 'IGNORED_WITH_REASON', reason: 'the view carries no metric registration (a perspective, or an unassigned render)', stage: 'ASSEMBLY' })
      continue
    }
    const g = o.pixelGeometry
    const rect = g.type === 'RECT' ? g.rect : undefined
    const hit = rect && members.some((m) => m.frameIds.includes(o.frameId) && (() => { const y0 = v.view.yOf(rect.y1); const y1 = v.view.yOf(rect.y0); return Math.min(y1, m.y[1]) - Math.max(y0, m.y[0]) > 0.1 })())
    record({ evidenceId: o.id, evidenceKind: 'OBSERVATION', what: 'a linear volume candidate', authority: 'MEDIUM', disposition: hit ? 'USED_AS_CORROBORATION' : 'REJECTED_WITH_REASON', reason: hit ? 'it lies on a member the plan or a recess gives depth to' : 'no plan return, recess or slab level gives it depth: a stripe, not a volume', stage: 'ASSEMBLY' })
  }

  // ---------------------------------------------------------------------------
  // Perspective cameras (§17): attempted on every perspective view; used only when solved.
  // ---------------------------------------------------------------------------
  const cameras: ReconstructionV2Result['registrations']['cameras'] = []
  const solvedCameras: PerspectiveCameraV2[] = []
  const perspectives = graph.coordinateFrames.filter((f) => f.roles.projection === 'PERSPECTIVE' && (keep ? keep(f) : true))
  for (const [cameraIndex, frame] of perspectives.entries()) {
    options.checkpoint?.tick({ subphase: { id: 'CAMERAS', label: 'registering the renders' }, counters: { cameras: cameraIndex + 1, camerasTotal: perspectives.length } })
    const raster = options.raster(frame)
    if (!raster || !mainRoof) continue
    const cam = solvePerspectiveCamera(raster, frame.id, { x0: world.envelope.x0, x1: world.envelope.x1, z0: world.envelope.z0, z1: world.envelope.z1, eaveY: mainRoof.eaveY, ridgeY: mainRoof.ridgeY, ridgeAxis: mainRoof.ridgeAxis, ridgeAt: mainRoof.ridgeAt, groundY: 0, attached: [...attachedRoofs.map((r) => ({ x0: r.footprint.x0, x1: r.footprint.x1, z0: r.footprint.z0, z1: r.footprint.z1, topY: r.parapetTopY ?? r.slabTopY })), ...pitchedAttachedRoofs.map((r) => ({ ...r.footprint, topY: r.eaveY }))] })
    cameras.push({ frameId: frame.id, solved: !!cam, residualPx: cam?.residualPx.rms, why: cam ? cam.why : 'no camera hypothesis aligned enough silhouette corners with a plausible residual', ...(cam ? { camera: cam } : {}) })
    if (cam) {
      solvedCameras.push(cam)
      feature('CAMERA', `camera-${frame.id.slice(-10)}`, { residualPx: { value: cam.residualPx.rms, low: 0, high: cam.residualPx.max, unit: 'none' } }, [sighting(frame, 'silhouette corners of the perspective', cam.confidence)], 'IMAGE_METRIC_REGISTERED', cam.why)
    }
    for (const o of graph.observations.filter((x) => x.frameId === frame.id)) record({ evidenceId: o.id, evidenceKind: 'OBSERVATION', what: `${o.kind} on a perspective render`, authority: 'LOW', disposition: cam ? 'USED_AS_CORROBORATION' : 'IGNORED_WITH_REASON', reason: cam ? 'the perspective is registered; depth order was checked against it' : 'no camera could be solved for this render, so nothing on it can be placed', stage: 'REGISTRATION' })
  }
  step({ stage: 'camera', what: 'perspective cameras', method: solvedCameras.length > 0 ? 'BOUNDED_SEARCH' : 'REFUSED', detail: cameras.map((c) => `${c.frameId.slice(-12)}: ${c.solved ? `solved, ${c.residualPx?.toFixed(1)} px rms` : 'unsolved'}`).join('; ') || 'no perspective views', inputs: cameras.length, outputs: solvedCameras.length })

  // ---------------------------------------------------------------------------
  // Finish regions (colour, never geometry): the dominant tones of the recessed walls and the side bands.
  // ---------------------------------------------------------------------------
  // Broad tone of each body's walls, where they stand in the open on a registered render.
  const massTones: MassToneV2[] = readMassTones(masses, views, openings, recesses, levelsV2, {
    roofs: [...(mainRoof ? [{ massId: mainRoof.massId, eaveY: mainRoof.eaveY, ridgeY: mainRoof.ridgeY, ridgeAxis: mainRoof.ridgeAxis, pitchDeg: mainRoof.pitchDeg, ...(mainRoof.eaves ? { overhangM: mainRoof.eaves.overhangM } : {}), hipped: mainRoof.ends !== undefined }] : []), ...pitchedAttachedRoofs.map((r) => ({ massId: r.massId, eaveY: r.eaveY, ridgeY: r.ridgeY, ridgeAxis: r.ridgeAxis, pitchDeg: r.pitchDeg }))],
    balconies,
  })
  const surfaceRegions: BuildingV2['surfaceRegions'] = []
  // v3.54.12 (flag `upperStoreyFinishes`, default off): the recessed wall of an upper storey (a gable behind its frame)
  // is read as well, sampled above a balustrade's height, and its region reaches the wall's own top (the gable line).
  for (const recess of recesses.filter((r) => r.storeyIndex === 0 || (options.upperStoreyFinishes === true && r.storeyIndex > 0))) {
    const upper = recess.storeyIndex > 0
    for (const v of viewsOf(recess.side)) {
      for (const open of recess.open) {
        const l = levelOf(recess.storeyIndex)
        if (!l) continue
        const alongX = recess.side === 'FRONT' || recess.side === 'REAR'
        const massOn = masses.find((m) => m.storeys.includes(recess.storeyIndex) && (recess.side === 'FRONT' ? Math.abs(m.z0 - recess.backAt) < 0.1 : recess.side === 'REAR' ? Math.abs(m.z1 - recess.backAt) < 0.1 : true) && open.from < (alongX ? m.x1 : m.z1) && open.to > (alongX ? m.x0 : m.z0))
        if (!massOn) continue
        const clipped: [number, number] = [Math.max(open.from, alongX ? massOn.x0 : massOn.z0), Math.min(open.to, alongX ? massOn.x1 : massOn.z1)]
        if (clipped[1] - clipped[0] < 0.5) continue
        // The recessed wall's finishes, run by run along it; its openings are glass, not wall.
        const skip = openings.filter((o) => o.facade === recess.side && o.storeyIndex === recess.storeyIndex).map((o) => o.interval)
        const runs = readFinishRuns(v.view, v.raster, clipped, upper ? [l.elevation + 1.1, l.elevation + 2.3] : [l.elevation + 0.4, l.elevation + 2.0], skip)
        const bodyTone = massTones.find((t) => t.massId === massOn.id && t.storeyIndex === undefined)?.tone
        for (const run of runs) {
          if (run.to - run.from < 0.5 || run.tone === 'LIGHT' || run.tone === bodyTone) continue
          const id = `finish-${recess.side.toLowerCase()}-${upper ? `s${recess.storeyIndex}-` : ''}${Math.round(run.from * 100)}`
          const featureId = feature('SURFACE_REGION', id, {}, [sighting(frameById.get(v.view.registration.frameId) as SourceCoordinateFrame, 'finish tone of the recessed wall', run.share)], 'VISUAL_SEMANTIC', `the recessed wall reads ${run.tone.toLowerCase()} from ${run.from.toFixed(2)} to ${run.to.toFixed(2)} (${Math.round(run.share * 100)} % of the columns' samples agree)`, { storeyIndex: 0 })
          const topY = upper && mainRoof ? Math.max(l.elevation + l.height, mainRoof.ridgeY) : l.elevation + l.height
          surfaceRegions.push({ id, wallRef: { massId: massOn.id, storeyIndex: recess.storeyIndex, side: recess.side }, along: [run.from, run.to], y: [l.elevation, topY], tone: run.tone, featureId })
        }
      }
      break
    }
  }

  // ---------------------------------------------------------------------------
  // I2. assembly closure: how the members meet
  // ---------------------------------------------------------------------------
  const closureNotes: ClosureNote[] = []
  {
    const snapped = snapReturnsToBodyFaces(returns, masses)
    const stacked = alignStackedReturns(snapped.returns)
    returns.splice(0, returns.length, ...stacked.returns)
    const floors = closeTerraces(terraces, returns, recesses, masses)
    terraces.splice(0, terraces.length, ...floors.terraces)
    // A finish region on a recessed wall runs to the returns that bound the recess, wherever they now stand.
    for (const region of surfaceRegions) {
      const faces = returns.filter((r) => r.side === region.wallRef.side && r.storeyIndex === region.wallRef.storeyIndex).flatMap((r) => r.alongInterval)
      const snap = (a: number): number => faces.find((f) => Math.abs(f - a) <= 0.06) ?? a
      region.along = [round6(snap(region.along[0])), round6(snap(region.along[1]))]
    }
    closureNotes.push(...snapped.notes, ...stacked.notes, ...floors.notes)
    const plansForClosure = new Map([...planByStorey].map(([i, e]) => [i, { frame: e.frame, raster: e.raster, frameId: e.plan.frame.id }]))
    const bal = closeBalconies({ balconies, returns, recesses, levels: levelsV2, portalHeads, plans: plansForClosure, elevations: views })
    balconies.splice(0, balconies.length, ...bal.balconies)
    closureNotes.push(...bal.notes)
    const rails = closeRailings(railings, balconies, recesses, bal.ends)
    railings.splice(0, railings.length, ...rails.railings)
    closureNotes.push(...rails.notes)
    // A railing turning at a line the plan draws is read there too: the plan is a second source for it.
    for (const r of railings) {
      const b = balconies.find((x) => x.id === r.hostId)
      const e = b ? bal.ends.get(b.id) : undefined
      const solved = ctx.solved.find((x) => x.id === r.featureId)
      if (!e || !solved) continue
      for (const end of e) {
        if (!end.turns || !end.lineFrameId) continue
        const frame = frameById.get(end.lineFrameId)
        if (!frame) continue
        const sid = sighting(frame, `the balustrade drawn across the zone at ${end.at.toFixed(2)}`, 0.7)
        const hyp = ctx.hypotheses.find((h) => h.id === solved.hypothesisId)
        if (hyp) hyp.sightingIds.push(sid)
        solved.sourceCoverage = { ...solved.sourceCoverage, sightings: solved.sourceCoverage.sightings + 1, independentAssets: solved.sourceCoverage.independentAssets + 1, viewFamilies: [...new Set([...solved.sourceCoverage.viewFamilies, 'PLAN' as ViewFamily])] }
        solved.parameterProvenance = { ...solved.parameterProvenance, path: 'SOURCE_DERIVED' }
        solved.quality = qualityLevelOf(solved)
      }
      if (b) relate('SUPPORTS', b.featureId, r.featureId, 'the balustrade stands on the slab it guards')
      if ((r.path?.length ?? 2) > 2) relate('TURNS_AT', r.featureId, b?.featureId ?? r.featureId, 'the balustrade turns round the free end of the slab to the wall')
    }
    for (const b of balconies) {
      for (const end of b.ends ?? []) {
        const other = returns.find((x) => x.id === end.againstId) ?? portalHeads.find((x) => x.id === end.againstId)
        if (!other) continue
        relate(end.kind === 'MEETS' ? 'CONTINUES_AS' : end.kind === 'CARRIES' ? 'SUPPORTS' : 'TERMINATES_AT', b.featureId, other.featureId, end.why)
      }
    }
    const vg = closeVerges(verges, recesses, returns)
    verges.splice(0, verges.length, ...vg.verges)
    closureNotes.push(...vg.notes)
    for (const v of verges) {
      const solved = ctx.solved.find((x) => x.id === v.featureId)
      if (!solved || v.depthProvenance !== 'SOURCE_DERIVED') continue
      solved.parameters = { ...solved.parameters, depth: { value: round6(v.depthM), low: round6(v.depthM - 0.05), high: round6(v.depthM + 0.05), unit: 'm' } }
      solved.parameterProvenance = { ...solved.parameterProvenance, depth: 'SOURCE_DERIVED' }
      solved.unresolvedProperties = solved.unresolvedProperties.filter((p) => p !== 'depth')
      solved.quality = qualityLevelOf(solved)
    }
    const ph = closePortalHeads(portalHeads, balconies)
    portalHeads.splice(0, portalHeads.length, ...ph.portalHeads)
    closureNotes.push(...ph.notes)
  }
  // Broad tone of each body's walls, where they stand in the open on a registered render.
  const returnTones = readReturnTones(returns, views, levelsV2)
  for (const t of returnTones) closureNotes.push({ subject: t.returnId, what: `reads ${t.tone.toLowerCase()} (${Math.round(t.share * 100)} %)`, why: t.why })
  for (const t of massTones) {
    const m = masses.find((x) => x.id === t.massId)
    if (m) closureNotes.push({ subject: m.id, what: `${t.storeyIndex === undefined ? 'walls' : `storey ${t.storeyIndex} walls`} read ${t.tone.toLowerCase()} (${Math.round(t.share * 100)} %)`, why: t.why })
  }
  const facadeGraph = buildFacadeGraph({ returns, verges, balconies, railings, portalHeads, terraces, recesses, levels: levelsV2, ends: new Map(balconies.filter((b) => b.ends).map((b) => [b.id, (b.ends as [EndCondition, EndCondition]).map((e) => ({ ...e, railStopAt: e.at, turns: false })) as [BalconyEnd, BalconyEnd]])), roofEaveY: mainRoof?.eaveY })
  step({ stage: 'facade', what: 'assembly closure: how the members meet', method: 'DISCRETE_SELECTION', detail: `${closureNotes.length} decisions; ${terraces.length} terrace${terraces.length === 1 ? '' : 's'}${terraces.some((t) => t.extension) ? ` (${terraces.filter((t) => t.extension).length} with a platform beyond the mouth)` : ''}; ${railings.filter((r) => (r.path?.length ?? 2) > 2).length} railing${railings.filter((r) => (r.path?.length ?? 2) > 2).length === 1 ? '' : 's'} turning; facade graph ${facadeGraph.nodes.length} nodes, ${facadeGraph.edges.length} edges`, inputs: balconies.length + railings.length + verges.length + portalHeads.length + returns.length, outputs: facadeGraph.edges.length })

  trace({ phase: 'METRICS', substage: 'METRICS', status: 'PASSED', counts: { openings: openings.length, sharedDoors: sharedDoors.length, balconies: balconies.length, terraces: terraces.length, railings: railings.length, chimneys: chimneys.length, rooflights: rooflights.length } })
  options.onPhase?.('MODEL')
  // ---------------------------------------------------------------------------
  // J. emit, K. seal, L. verify, M. repair, N. quality
  // ---------------------------------------------------------------------------
  // 005Y: a main roof hipped at an end is built as planes (`planeRoofLayout`), its eaves projection kept by laying the
  // planes out over the body grown by the projection with their eaves lowered along the slope. Only a roof nothing else
  // is bound to as a gable is rebuilt: a rooflight, a verge member or a roof meeting it keeps the gable and the hip is
  // named instead.
  let planeRoofs: PlaneRoofV2[] | undefined
  let builtMainRoof = mainRoof
  const mainSupportKind = layout.roofSupports.find((s) => s.massId === main.sourceMassId)?.kind
  // v3.53.4: beside a main roof that is not hipped, a wing under its eaves is a gable valley-joined into it (the join
  // the elevations' gables use); beside a hipped one it is laid out with it below, as planes
  if (mainRoof && !mainRoof.ends) {
    for (const w of eavesWings) {
      const m = w.mass
      const l = levelOf(Math.max(...m.storeys))
      if (!l) continue
      const eaveY = mainRoof.eaveY
      const layoutOfRoof = attachedGableLayout(m, w.ridgeAxis, mainRoof.pitchDeg, eaveY, mainRoof)
      const form: Extract<AttachedRoofForm, { kind: 'GABLE' }> = { kind: 'GABLE', ridgeAxis: w.ridgeAxis, pitchDeg: mainRoof.pitchDeg, pitchSource: 'STATED', measuredRiseM: round6(layoutOfRoof.ridgeY - eaveY), expectedRiseM: round6(layoutOfRoof.ridgeY - eaveY), readings: [], confidence: 0.6, why: w.why }
      const sids = planByStorey.get(Math.max(...m.storeys)) ? [sighting((planByStorey.get(Math.max(...m.storeys)) as NonNullable<ReturnType<typeof planByStorey.get>>).plan.frame, `the eaves line around ${m.id}`, 0.7)] : []
      const featureId = feature('ATTACHED_ROOF', `roof-${m.id}`, { pitchDeg: { value: mainRoof.pitchDeg, low: mainRoof.pitchDeg - 1, high: mainRoof.pitchDeg + 1, unit: 'deg' }, eaveY: { value: eaveY, low: eaveY - 0.05, high: eaveY + 0.05 }, ridgeY: { value: layoutOfRoof.ridgeY, low: layoutOfRoof.ridgeY - 0.15, high: layoutOfRoof.ridgeY + 0.15 } }, sids, 'SOURCE_DERIVED', `${w.why}; ${layoutOfRoof.join.why}`, { hostId: m.featureId, uncertaintyM: 0.15, confidence: 0.6, unresolvedProperties: ['endForm'], parameterProvenance: { pitchDeg: 'SOURCE_DERIVED', eaveY: 'SOURCE_DERIVED', ridgeY: 'SOURCE_DERIVED' } })
      relate('SUPPORTS', m.featureId, featureId, 'the body carries its roof')
      if (layoutOfRoof.join.kind === 'VALLEY') relate('MEETS_HOST', featureId, mainRoof.featureId, layoutOfRoof.join.why)
      pitchedAttachedRoofs.push({ massId: m.id, kind: 'GABLE', ridgeAxis: w.ridgeAxis, pitchDeg: layoutOfRoof.adjusted?.pitchDeg ?? mainRoof.pitchDeg, pitchSource: 'STATED', eaveY: layoutOfRoof.adjusted?.eaveY ?? eaveY, ridgeY: layoutOfRoof.ridgeY, thicknessM: mainRoof.thicknessM, footprint: { x0: m.x0, z0: m.z0, x1: m.x1, z1: m.z1 }, layout: layoutOfRoof, form, featureId, provenance: 'SOURCE_DERIVED' })
      gap({ what: `the far end of the roof over ${m.id}`, reason: 'the eaves line gives the roof its rectangle and its ridge, not what stands at the ridge\'s outer end: built as a gable, by convention', status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
      step({ stage: 'roof-details', what: `the roof over ${m.id}, from the eaves line of the plan`, method: 'DIRECT', detail: `${w.why}; ${layoutOfRoof.join.why}`, inputs: 1, outputs: 1 })
    }
    eavesWings.length = 0
  }
  if (mainRoof?.ends) {
    const r = mainRoof
    const ends = mainRoof.ends
    const oh = r.eaves?.overhangM ?? 0
    const body = { x0: r.footprint.x0 - oh, x1: r.footprint.x1 + oh, z0: r.footprint.z0 - oh, z1: r.footprint.z1 + oh }
    const eaveY = round6(r.eaveY - oh * Math.tan((r.pitchDeg * Math.PI) / 180))
    const layout = planeRoofLayout(body, r.ridgeAxis, r.pitchDeg, eaveY, { min: ends.min, max: ends.max })
    // EXTERIOR-COMPLETE (Zefiranty): a rooflight read against the gable's two slopes is in a plane of the hipped roof too
    // when its whole plan footprint lies inside one plane (`rooflightPlaneKey`): it is re-homed there. One across a hip's
    // line holds the gable, as before.
    const homeOf = (q: (typeof rooflights)[number]): PlaneRoofKey | undefined => rooflightPlaneKey(layout, r.ridgeAxis, q)
    const unhomed = rooflights.filter((q) => !q.planeId && homeOf(q) === undefined)
    // E13: a roof the publisher's specification states hipped stays hipped over a rooflight read across one
    // of its hip lines: the statement is the stronger evidence, and the rooflight — whose plane is then unknown — is the
    // reading left unbuilt, named. A hip only the drawings suggest still yields to it, as before.
    const statedHipped = mainSupportKind === 'HIP' && r.authority === 'PUBLISHED_SPECIFICATION'
    if (statedHipped && unhomed.length > 0 && verges.length === 0 && pitchedAttachedRoofs.length === 0) {
      for (const q of unhomed) {
        rooflights.splice(rooflights.indexOf(q), 1)
        gap({ what: `the rooflight ${q.id}`, reason: `it lies across a hip line of the main roof, which the publisher's specification states hipped: no plane of the roof holds it, and it is not built`, status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
      }
      unhomed.length = 0
    }
    // 005Y-N1: a chimney no longer holds the roof as a gable: its penetration is cut plumb in the plane it stands in (emit).
    const bound = [...(unhomed.length > 0 ? ['rooflights'] : []), ...(verges.length > 0 ? ['verge boards'] : []), ...(pitchedAttachedRoofs.length > 0 ? ['attached pitched roofs'] : [])]
    if (bound.length > 0) {
      gap({ what: 'the hipped ends of the main roof', reason: `${mainRoof.ends.why}, but ${bound.join(', ')} are bound to it as a gable; the gable is kept`, status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
      // v3.53.4: a wing under the eaves beside a main roof kept as a gable after all has no join laid out for it here:
      // it is left without a roof of its own rather than given a slab the plan contradicts, and named
      for (const w of eavesWings) gap({ what: `the roof over ${w.mass.id}`, reason: `${w.why}; but the main roof it meets is kept as a gable (${bound.join(', ')}), and the wing's planes are not laid out against it: not built`, status: 'REFUSED', observationIds: [], evidenceIds: [] })
    } else {
      for (const q of rooflights) {
        if (q.planeId) continue
        const key = homeOf(q)
        if (key) Object.assign(q, { planeId: planeRoofPlaneId(r.massId, key), ridgeAxis: r.ridgeAxis })
      }
      planeRoofs = [{ massId: r.massId, ridgeAxis: r.ridgeAxis, pitchDeg: r.pitchDeg, eaveY, ridgeY: layout.ridgeY, ends: { min: r.ends!.min, max: r.ends!.max }, thicknessM: r.thicknessM, layout, featureId: r.featureId, provenance: r.provenance, why: `${r.pitchDeg}° roof on the authority of ${r.authority.toLowerCase().replace(/_/g, ' ')}; ${r.ends!.why}${r.eaves ? `; eaves ${oh.toFixed(2)} m past the walls on every side: ${r.eaves.why}` : ''}` }]
      builtMainRoof = undefined
      // v3.53.4: a wing under the same eaves: the hipped roof of the rectangle the eaves enclose with it, at the same
      // eaves and pitch. Two hipped roofs of one pitch over two rectangles of one eaves line meet in valleys where
      // their planes cross; each is laid out whole, and what one hides of the other is inside the roof.
      for (const w of eavesWings) {
        const wingBody = { x0: w.over.x0 - oh, x1: w.over.x1 + oh, z0: w.over.z0 - oh, z1: w.over.z1 + oh }
        const wingEnds = w.ends ?? { min: 'HIP' as const, max: 'HIP' as const }
        const wingLayout = planeRoofLayout(wingBody, w.ridgeAxis, r.pitchDeg, eaveY, wingEnds)
        const entry = planByStorey.get(Math.max(...w.mass.storeys))
        const sids = entry ? [sighting(entry.plan.frame, `the eaves line around ${w.mass.id}`, 0.7)] : []
        const why = w.ends ? `${w.why}; at the main roof's eaves and its ${r.pitchDeg}°, meeting it in valleys` : `${w.why}; hipped as the main roof is, at its eaves and its ${r.pitchDeg}°, meeting it in valleys`
        const featureId = feature('ATTACHED_ROOF', `roof-${w.mass.id}`, { pitchDeg: { value: r.pitchDeg, low: r.pitchDeg - 1, high: r.pitchDeg + 1, unit: 'deg' }, eaveY: { value: eaveY, low: eaveY - 0.05, high: eaveY + 0.05 }, ridgeY: { value: wingLayout.ridgeY, low: wingLayout.ridgeY - 0.15, high: wingLayout.ridgeY + 0.15 } }, sids, 'SOURCE_DERIVED', why, { hostId: w.mass.featureId, uncertaintyM: 0.15, confidence: 0.65, parameterProvenance: { pitchDeg: 'SOURCE_DERIVED', eaveY: 'SOURCE_DERIVED', ridgeY: 'SOURCE_DERIVED' } })
        relate('SUPPORTS', w.mass.featureId, featureId, 'the body carries its roof')
        relate('MEETS_HOST', featureId, r.featureId, w.ends ? 'the roof crosses the main one at its height and meets it in valleys' : 'the wing\'s hipped roof meets the main one in valleys, under one eaves line')
        for (const id of w.covers ?? []) {
          const covered = masses.find((x) => x.id === id)
          if (covered) relate('SUPPORTS', covered.featureId, featureId, 'the body stands under this roof')
        }
        planeRoofs.push({ massId: w.mass.id, ...(w.covers ? { coversMassIds: w.covers } : {}), ridgeAxis: w.ridgeAxis, pitchDeg: r.pitchDeg, eaveY, ridgeY: wingLayout.ridgeY, ends: wingEnds, thicknessM: r.thicknessM, layout: wingLayout, featureId, provenance: w.ends ? 'IMAGE_METRIC_REGISTERED' : 'SOURCE_DERIVED', why })
        // the eaves line gives the wing's roof its rectangle; that its outer end falls as a hip is the main roof's form
        // carried over, not something the plan draws: an approximation, and named as one
        if (!w.ends) gap({ what: `the far end of the roof over ${w.mass.id}`, reason: 'the eaves line gives the roof its rectangle and its ridge, not what stands at the ridge\'s outer end: built hipped, as the main roof is stated, by convention', status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
        // an open end of the wing: under this roof, outside the walls; the posts the plan draws there carry the roof's edge
        w.open.forEach((o, i) => {
          const posts = o.posts.map((q) => ({ x: round6((q.x0 + q.x1) / 2), z: round6((q.z0 + q.z1) / 2), widthM: round6(q.x1 - q.x0), depthM: round6(q.z1 - q.z0) }))
          const at = posts[0] ?? { x: (o.rect.x0 + o.rect.x1) / 2, z: (o.rect.z0 + o.rect.z1) / 2 }
          const key = roofPlaneAt(wingLayout, at)?.key ?? 'LOW'
          const id = `porch-${w.mass.id}-${i}`
          const porchFeature = feature('RECESS', id, { width: { value: o.rect.x1 - o.rect.x0, low: o.rect.x1 - o.rect.x0 - 0.05, high: o.rect.x1 - o.rect.x0 + 0.05 }, depth: { value: o.rect.z1 - o.rect.z0, low: o.rect.z1 - o.rect.z0 - 0.05, high: o.rect.z1 - o.rect.z0 + 0.05 } }, sids, 'SOURCE_DERIVED', o.why, { hostId: w.mass.featureId, uncertaintyM: 0.05 })
          relate('HOSTED_BY', porchFeature, featureId, 'the open end stands under the wing\'s roof')
          canopies.push({ id, kind: 'PORCH_ROOF', rect: o.rect, undersideY: round6(eaveY - r.thicknessM / Math.cos((r.pitchDeg * Math.PI) / 180)), thicknessM: 0, posts, plate: false, hostId: planeRoofPlaneId(w.mass.id, key), featureId: porchFeature, provenance: 'SOURCE_DERIVED', why: o.why })
          step({ stage: 'roof-details', what: `the open end of ${w.mass.id} under its roof`, method: 'DIRECT', detail: `${o.why}; ${posts.length} post${posts.length === 1 ? '' : 's'}`, inputs: 1, outputs: 1 })
        })
        step({ stage: 'roof-details', what: `the roof over ${w.mass.id}, from the eaves line of the plan`, method: 'DIRECT', detail: why, inputs: 1, outputs: 1 })
      }
    }
  }
  if (lowerPlanes.length) planeRoofs = [...(planeRoofs ?? []), ...lowerPlanes]
  // N8-03C: a doorway in a shared wall the main slope over it was too low for, against the roof as it will be built:
  // where a roof attached to the other body runs over the main slope along valleys, the slope is cut away under it
  // (`valley-cut.ts`) and the wall rises to that roof's underside. The door is cut where the built roof leaves room for
  // it over the whole doorway, both faces of the wall; otherwise it is refused, as before, naming the roof that stops it.
  if (underMainSlope.length > 0) {
    const cut = mainRoofValleyCut(builtMainRoof, pitchedAttachedRoofs, verges.length, pitchedPlaneIds)
    const wings = valleyCutWings(pitchedAttachedRoofs, pitchedPlaneIds)
    for (const u of underMainSlope) {
      const o = u.door
      const alongX = o.facade === 'FRONT' || o.facade === 'REAR'
      const under: number[] = []
      if (cut && isValleyCut(cut)) {
        for (const across of u.band) {
          for (let i = 0; i <= 10; i++) {
            const along = o.interval[0] + ((o.interval[1] - o.interval[0]) * i) / 10
            const y = alongX ? builtRoofUndersideAt(cut, wings, along, across) : builtRoofUndersideAt(cut, wings, across, along)
            if (y !== undefined) under.push(y)
          }
        }
      }
      const top = under.length === 22 ? round6(Math.min(...under)) : undefined
      if (top !== undefined && o.sillY + CONVENTIONS.doorHeight <= top - 0.05) {
        const why = `${o.why}; under the main slope the wall would stand ${(u.slopeTopY - u.floorY).toFixed(2)} m, but the roof over ${o.otherMassId} runs over that slope along valleys and the slope is cut away under it: over the doorway the wall rises to ${(top - u.floorY).toFixed(2)} m, under that roof`
        sharedDoors.push({ ...o, why })
        openingFeature({ ...o, why })
        step({ stage: 'openings', what: `N8-03C: ${u.what}`, method: 'DISCRETE_SELECTION', detail: why, inputs: 1, outputs: 1 })
        continue
      }
      const stopper = cut && isValleyCut(cut) ? `the roof as built leaves ${top !== undefined ? (top - u.floorY).toFixed(2) : 'no covered'} m over the doorway` : `the main roof is built whole under the roof of ${o.otherMassId}${cut ? ` (${(cut as { refused: string }).refused})` : ''}`
      gap({ what: u.what, reason: `under the main roof's slope that wall stands ${(u.slopeTopY - u.floorY).toFixed(2)} m above the floor, lower than a ${CONVENTIONS.doorHeight.toFixed(2)} m door: not cut (${stopper})`, status: 'REFUSED', observationIds: [], evidenceIds: [] })
    }
  }
  // N7-P2 (C, D): the openings each registered elevation draws, read from the drawing, against the plan's openings; a
  // height the model took by convention is taken from a view registered for heights where the two agree on the opening
  const facadeOf = (side: 'FRONT' | 'REAR' | 'LEFT' | 'RIGHT'): 'FRONT' | 'REAR' | 'WEST' | 'EAST' => (side === 'LEFT' ? 'WEST' : side === 'RIGHT' ? 'EAST' : side)
  const facadeViews: FacadeView[] = []
  const pxOf = (reg: { mpp: number }): number => reg.mpp
  for (const v of views) {
    const reg = elevations.find((e) => e.frameId === v.view.registration.frameId)
    if (!reg) continue
    facadeViews.push({ frameId: reg.frameId, facade: facadeOf(reg.side), view: v.view, raster: v.raster, registration: bodyRegistered.has(reg.frameId) ? 'BODY_OUTLINE' : 'SILHOUETTE', heights: !openingHeightRefused.has(reg.frameId) && reg.anisotropyCheck <= 0.35, alongErrorM: round6(2 * pxOf(reg)), heightErrorM: round6(Math.max(0.05, reg.anisotropyCheck / 2)) })
  }
  for (const v of openingOnlyViews) {
    const frameId = v.view.registration.frameId
    const reg = bandRegistrations.get(frameId)
    if (!reg || facadeViews.some((f) => f.frameId === frameId)) continue
    const over = openingViewOverrides.get(frameId)
    facadeViews.push({ frameId, facade: facadeOf((over ?? v).view.side), view: (over ?? v).view, raster: v.raster, registration: over ? 'SAME_SHEET' : 'WALL_BAND', heights: !openingHeightRefused.has(frameId) && reg.anisotropyCheck <= 0.35, alongErrorM: round6(2 * pxOf(reg)), heightErrorM: round6(Math.max(0.05, reg.anisotropyCheck / 2)) })
  }
  for (const reg of cornerRegistrations) {
    const frame = frameById.get(reg.frameId)
    const raster = frame ? options.raster(frame) : undefined
    if (!raster || facadeViews.some((f) => f.frameId === reg.frameId)) continue
    facadeViews.push({ frameId: reg.frameId, facade: facadeOf(reg.side), view: elevationFrameFromV2(reg, world), raster, registration: 'CORNERS_AND_GROUND', heights: false, alongErrorM: round6(3 * reg.mpp), heightErrorM: 0.5 })
  }
  const rank: Record<FacadeView['registration'], number> = { SILHOUETTE: 0, BODY_OUTLINE: 1, SAME_SHEET: 2, WALL_BAND: 3, CORNERS_AND_GROUND: 4 }
  facadeViews.sort((a, b) => rank[a.registration] - rank[b.registration] || a.frameId.localeCompare(b.frameId))
  const facadeRead = new Map<string, { measured: MeasuredOpening[]; candidates: FacadeOpeningReading[]; rejected: FacadeOpeningRejection[]; scanned: FacadeOpeningReading[]; foreignShare: (storeyIndex: number, from: number, to: number) => number | undefined }>()
  const xs = masses.flatMap((m) => [m.x0, m.x1])
  const zs = masses.flatMap((m) => [m.z0, m.z1])
  for (const fv of facadeViews) {
    const frontRear = fv.facade === 'FRONT' || fv.facade === 'REAR'
    // the storey bands from the levels; on a gable end the top band runs up under the roof's two slopes
    const gable = !!mainRoof && (frontRear ? mainRoof.ridgeAxis === 'Z' : mainRoof.ridgeAxis === 'X')
    const sortedLevels = [...levelsV2].sort((a, b) => a.elevation - b.elevation)
    // a storey's band covers only the bodies that have that storey, up to the top of their own walls
    const coversOf = (index: number, topY: number): FacadeBand['covers'] =>
      masses
        .filter((m) => m.storeys.includes(index))
        .map((m) => {
          const own = Math.max(...m.storeys)
          const ownTop = levelsV2.find((l) => l.index === own)?.wallTop ?? topY
          const attachedTop = attachedRoofs.find((r) => r.massId === m.id)
          return { from: frontRear ? m.x0 : m.z0, to: frontRear ? m.x1 : m.z1, topY: round6(Math.min(topY, own === index ? (attachedTop ? attachedTop.slabSoffitY : ownTop) - 0.05 : topY)) }
        })
    const solidsOf = (index: number): Array<[number, number]> => {
      const out: Array<[number, number]> = []
      for (const c of coversOf(index, 0) ?? []) {
        const gaps = openings.filter((o) => o.facade === fv.facade && o.storeyIndex === index).map((o) => o.interval).sort((a, b) => a[0] - b[0])
        let at = c.from
        for (const [g0, g1] of gaps) {
          if (g1 <= at || g0 >= c.to) continue
          if (g0 > at) out.push([round6(at), round6(g0)])
          at = Math.max(at, g1)
        }
        if (c.to > at) out.push([round6(at), round6(c.to)])
      }
      return out
    }
    const bands: FacadeBand[] = sortedLevels.map((l, i) => {
      const next = sortedLevels[i + 1]
      if (next) {
        const topY = round6(Math.min(l.wallTop, next.elevation) - 0.05)
        return { storeyIndex: l.index, floorY: l.elevation, topY, covers: coversOf(l.index, topY), solids: solidsOf(l.index) }
      }
      if (gable && mainRoof) {
        const r = mainRoof
        const half = (frontRear ? r.footprint.x1 - r.footprint.x0 : r.footprint.z1 - r.footprint.z0) / 2
        const slope = Math.tan((r.pitchDeg * Math.PI) / 180)
        const topY = round6(r.ridgeY - 0.1)
        return { storeyIndex: l.index, floorY: l.elevation, topY, topAt: (a: number) => Math.min(r.ridgeY, r.eaveY + slope * Math.max(0, half - Math.abs(a - r.ridgeAt))) - 0.12, covers: coversOf(l.index, topY), solids: solidsOf(l.index) }
      }
      const topY = round6(l.wallTop - 0.05)
      return { storeyIndex: l.index, floorY: l.elevation, topY, covers: coversOf(l.index, topY), solids: solidsOf(l.index) }
    })
    let sky = skyMasks.get(fv.raster)
    if (!sky) {
      sky = skyMask(fv.raster)
      skyMasks.set(fv.raster, sky)
    }
    const railingsHere = railings
      .filter((r) => (frontRear ? Math.abs(r.end.z - r.start.z) < 0.05 : Math.abs(r.end.x - r.start.x) < 0.05))
      .map((r) => ({ from: frontRear ? Math.min(r.start.x, r.end.x) : Math.min(r.start.z, r.end.z), to: frontRear ? Math.max(r.start.x, r.end.x) : Math.max(r.start.z, r.end.z), baseY: r.baseY, topY: round6(r.baseY + r.heightM) }))
    // each plan opening of this facade, measured on the view: the plan says where to look, the pixels where its edges are
    const mppV = Math.abs(fv.view.alongOf(1) - fv.view.alongOf(0))
    const measured: MeasuredOpening[] = openings
      .filter((o) => o.facade === fv.facade)
      .map((o) => {
        const band = bands.find((b) => b.storeyIndex === o.storeyIndex)
        if (!band) return { opening: o, reading: null }
        const mid = (o.interval[0] + o.interval[1]) / 2
        const cover = band.covers?.find((c) => mid >= c.from && mid <= c.to)
        const topY = Math.min(cover?.topY ?? band.topY, band.topAt ? band.topAt(mid) : band.topY)
        const m = measureOpeningOnView(fv.raster, fv.view, o.interval, solidsOf(o.storeyIndex), band.floorY, topY)
        if (!m) return { opening: o, reading: null }
        const reading: FacadeOpeningReading = { id: `fm-${o.id}`, facade: fv.facade, frameId: fv.frameId, observationIds: [], storeyIndex: o.storeyIndex, from: m.from, to: m.to, widthM: round6(m.to - m.from), sillY: m.sillY, headY: m.headY, kind: Math.abs(m.sillY - band.floorY) <= 0.15 && m.headY - m.sillY >= 1.8 ? 'GLAZED_DOOR' : 'WINDOW', mullions: [], touchesCorner: null, uncertaintyM: { along: round6(fv.alongErrorM + 2 * mppV), height: round6(fv.heightErrorM + 2 * mppV) }, evidence: { contrast: 0, glassShare: 0, transitionsPerM: 0 }, heightsTrusted: fv.heights }
        return { opening: o, reading }
      })
    const scan = scanFacadeOpenings(fv, bands, { wallSpan: frontRear ? { from: Math.min(...xs), to: Math.max(...xs) } : { from: Math.min(...zs), to: Math.max(...zs) }, levels: levelsV2, wallTopY: Math.max(...levelsV2.map((l) => l.wallTop)), ...(roofRidgeY !== undefined ? { ridgeY: roofRidgeY } : {}), railings: railingsHere }, sky, options.facadeMaskSink ? (m, c, b) => options.facadeMaskSink?.(fv.frameId, m, c, b) : undefined)
    // an opening the pixels show on their own counts as one only with strong evidence: full, glazed, of an opening's size
    const strong = scan.readings.filter((r) => r.evidence.glassShare >= STRONG_GLASS_SHARE && r.widthM >= 0.5 && r.headY - r.sillY >= 0.6)
    facadeRead.set(fv.frameId, { measured, candidates: strong, scanned: scan.readings, foreignShare: scan.foreignShare, rejected: [...scan.rejected, ...scan.readings.filter((r) => !strong.includes(r)).map((r) => ({ observationIds: [], frameId: r.frameId, reason: `not glazed enough to stand as an opening on the pixels alone (glass ${(r.evidence.glassShare * 100).toFixed(0)} %)`, box: { x0: fv.view.pxOf(r.from), x1: fv.view.pxOf(r.to), y0: fv.view.pyOf(r.headY), y1: fv.view.pyOf(r.sillY) } }))] })
  }
  const unregisteredFacades = (['FRONT', 'REAR', 'WEST', 'EAST'] as const).filter((f) => !facadeViews.some((v) => v.facade === f)).map((f) => ({ facade: f, why: ridgeY === undefined && legacy.length > 0 ? 'no view of this side was registered: no ridge datum to hang it from, and no side assigned to it on its own' : 'no view of this side was registered (see the view audit)' }))
  const facadeAlignment: FacadeAlignmentReport = alignFacades({ openings, views: facadeViews, read: facadeRead, levels: levelsV2, unregistered: unregisteredFacades })
  if (facadeAlignment.corrections.length > 0) openings.splice(0, openings.length, ...applyOpeningCorrections(openings, facadeAlignment.corrections))
  step({ stage: 'verification', what: 'N7-P2: the openings each elevation draws against the plan’s', method: 'DIRECT', detail: `${facadeViews.length} view${facadeViews.length === 1 ? '' : 's'} read (${facadeViews.map((v) => `${v.facade.toLowerCase()} ${v.registration.toLowerCase().replace(/_/g, ' ')}${v.heights ? '' : ', positions only'}`).join('; ') || 'none'}); ${facadeAlignment.readings.length} openings read, ${facadeAlignment.rejected.length} rectangles rejected; ${Object.entries(facadeAlignment.counts).filter(([, n]) => n > 0).map(([k, n]) => `${k.toLowerCase()} ${n}`).join(', ')}; ${facadeAlignment.corrections.length} height${facadeAlignment.corrections.length === 1 ? '' : 's'} corrected`, inputs: openings.length, outputs: facadeAlignment.corrections.length })
  for (const c of facadeAlignment.corrections) ctx.traces.push({ objectId: c.openingId, kind: 'repair', hypothesisId: `hyp-${c.openingId}`, evidenceIds: [], observationIds: facadeAlignment.readings.find((r) => r.id === c.readingId)?.observationIds ?? [], rejected: [], why: c.why })
  const building: BuildingV2 = { label: options.label, wallThicknessM: T, slabThicknessM: slabT, slabThicknessBasis: clearHeight.accepted ? 'SECTION_CLEAR_HEIGHT' : 'ASSUMED', levels: levelsV2, masses, mainRoof: builtMainRoof, ...(planeRoofs ? { planeRoofs } : {}), attachedRoofs, pitchedAttachedRoofs, recesses, ...(pockets.length > 0 ? { pockets } : {}), ...(pergolas.length > 0 ? { pergolas } : {}), returns, balconies, railings, portalHeads, verges, terraces, massTones, returnTones, facadeGraph, chimneys, rooflights, openings, sharedDoors, interior, stair, assemblies, surfaceRegions, terrainY: terrain, ...(slabVoids.length > 0 ? { slabVoids } : {}), ...(bandWalls.length > 0 ? { bandWalls } : {}), ...(partyWalls.length > 0 ? { partyWalls } : {}), ...(canopies.length > 0 ? { canopies } : {}) }
  const residualsBefore = verifyAgainstViews({ building, views, openingHeightsRefused: new Set([...openingHeightRefused].filter((f) => !openingViewOverrides.has(f))) })
  const repair = repairFromResiduals(building, residualsBefore, 2)
  const residuals = verifyAgainstViews({ building, views, openingHeightsRefused: new Set([...openingHeightRefused].filter((f) => !openingViewOverrides.has(f))) })
  // 005Y-N7 (B): the residuals per view and per kind, with what the bounded reconciliation did (cross-view.ts)
  const crossView = crossViewResiduals(residuals, elevations.map((e) => ({ frameId: e.frameId, side: e.side, mpp: e.mpp, spanM: e.spanM, spanWhy: e.spanWhy })), repair)
  step({ stage: 'verification', what: 'the model against each registered view', method: 'DIRECT', detail: crossView.views.map((v) => `${v.side.toLowerCase()} ${v.verdict.toLowerCase()} (${v.withinTolerance}/${v.checks})`).join('; ') || 'no view registered', inputs: residuals.length, outputs: crossView.views.length })
  step({ stage: 'verification', what: 'the model projected into the registered views', method: 'DIRECT', detail: `${residuals.length} residuals, ${residuals.filter((r) => !r.withinTolerance).length} outside tolerance after ${repair.iterations.length} repair round${repair.iterations.length === 1 ? '' : 's'} (${repair.iterations.reduce((a, i) => a + i.applied.length, 0)} applied, ${repair.iterations.reduce((a, i) => a + i.refused.length, 0)} refused)`, inputs: residualsBefore.length, outputs: residuals.length })
  for (const it of repair.iterations) for (const op of it.applied) ctx.traces.push({ objectId: op.featureId, kind: 'repair', hypothesisId: `hyp-${op.featureId}`, evidenceIds: [], observationIds: [], rejected: [], why: op.why })

  // v3.54.3: roof features a validated correction names, built into the building by the model's own dormer rule
  let roofFeatureOutcomes: RoofFeatureOutcome[] | undefined
  if (options.roofFeatures && options.roofFeatures.length > 0) {
    const featured = applyRoofFeatures(building, options.roofFeatures)
    roofFeatureOutcomes = featured.outcomes
    if (featured.building !== building) {
      const restated = building.mainRoof !== undefined && featured.building.mainRoof === undefined
      Object.assign(building, featured.building)
      if (restated) delete building.mainRoof
    }
    for (const o of featured.outcomes) {
      step({ stage: 'roof-details', what: `the roof feature ${o.id} a correction names`, method: o.status === 'APPLIED' ? 'DIRECT' : 'REFUSED', detail: o.why, inputs: 1, outputs: o.status === 'APPLIED' ? 1 : 0 })
      if (o.status === 'REFUSED') gap({ what: `the roof feature ${o.id}`, reason: `${o.code}: ${o.why}`, status: 'REFUSED', observationIds: [], evidenceIds: [] })
    }
    trace({ phase: 'MODEL', substage: 'ROOF_FEATURES', status: featured.outcomes.every((o) => o.status === 'APPLIED') ? 'PASSED' : 'DEGRADED', counts: { asked: featured.outcomes.length, applied: featured.outcomes.filter((o) => o.status === 'APPLIED').length } })
  }

  // N7-COUNCIL-FIX-02 (D-2/C-4/B-3): every rectangle the emitter is about to build a ring on, measured against the walls
  // it will be built with, at the place the emitter reads it (`rectAt`): the main body, storey rectangles and pieces
  // too. What cannot hold its walls is named here; the thin-body pass already named the attached bodies it read.
  const preEmitRings = preEmitRingChecks(building.masses, T, thinBodyRecords)
  for (const c of preEmitRings) {
    if (!c.ringWouldOverlap || c.kind === 'BODY') continue
    gap({ what: `the ${c.kind === 'MAIN' ? 'main body' : c.kind === 'PIECE' ? 'piece' : 'storey rectangle'} ${c.massId}, storey ${c.storeyIndex}, ${c.widthM.toFixed(2)} m across`, reason: c.why, status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
    step({ stage: 'emission', what: `pre-emission check: ${c.massId} storey ${c.storeyIndex} (${c.kind.toLowerCase()}) cannot hold its walls`, method: 'REFUSED', detail: c.why, inputs: 1, outputs: 0 })
  }
  const emitted = emitBuilding(building, options.label, options.debug)
  const { dropped } = emitted
  // The wall topology plan (004A): what was fused, snapped, trimmed or split before
  // the partitions were emitted, and the joints that could not be resolved — each
  // of those a named hole, never an invalid wall.
  if (emitted.topology.decisions.length > 0) {
    const byKind: Record<string, number> = {}
    for (const d of emitted.topology.decisions) byKind[d.kind] = (byKind[d.kind] ?? 0) + 1
    step({ stage: 'emission', what: 'partition topology planned before emission', method: 'DIRECT', detail: Object.entries(byKind).sort().map(([k, n]) => `${n} ${k.toLowerCase().replace(/_/g, ' ')}`).join('; '), inputs: emitted.topology.decisions.length, outputs: emitted.topology.unresolved.length })
    trace({ phase: 'MODEL', substage: 'WALL_TOPOLOGY', status: emitted.topology.unresolved.length > 0 ? 'DEGRADED' : 'PASSED', counts: { decisions: emitted.topology.decisions.length, unresolvedJoints: emitted.topology.unresolved.length, ...Object.fromEntries(Object.entries(byKind).map(([k, n]) => [k.toLowerCase(), n])) } })
  }
  for (const u of emitted.topology.unresolved) gap({ what: u.what, reason: u.reason, status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
  const modelId = (options.modelId ?? `m-auto-v2-${options.slug}`).replace(/[^A-Za-z0-9_.:-]+/g, '-')
  // The model's own validator decides what fits; only openings it refuses as
  // not fitting their host are shrunk or dropped, and each one is named.
  // 005Y-N7 (A): a program the model refuses only because two walls overlap is reconciled within the plan's own
  // uncertainty and fitted again; a program with no overlap takes exactly the path it always took.
  // N7-P1: a refusal after the base no longer loses the house (`fitPreviewProgram`): the refused object goes out
  // atomically with its body and what needs it, and the rest is fitted again; nothing accepted is moved and nothing is
  // validated less. A program the model takes whole takes exactly the path it always took.
  const mainMassId = masses.find((m) => m.role === 'MAIN')?.id ?? masses[0]?.id ?? 'main'
  const fitted = fitPreviewProgram(emitted.program, { label: options.label, modelId, mainMassId, toleranceM: planReconcileTolerance(planFrames) })
  const { fit, reconciled } = fitted
  const previewFailures = fitted.failures
  const previewSkipped = fitted.skipped
  const previewBasis = fitted.basis
  const wallReconciliation = reconciled ? reportWallReconciliation(reconciled, step, gap, trace) : undefined
  if (!fit.ok) {
    // What the model refused, in enough detail to find the first wrong inference
    // (004A): the command's own id, the objects the validator named, the largest
    // measured violation, and the validator's sentence — which names walls and
    // metres and nothing about the machine.
    const objectIds = [...new Set(fit.errors.map((e) => e.objectId).filter((id): id is string => typeof id === 'string'))]
    const measured = fit.errors.map((e) => (e as { measured?: number }).measured).filter((m): m is number => typeof m === 'number')
    const otherWall = fit.errors.map((e) => /walls? (\S+) and (\S+) share/.exec(e.message ?? '')).find((m) => m)
    throw new ReconstructionFailure('MODEL_EMISSION_FAILED', 'MODEL', `the model refused command ${fit.failedAt} (${fit.command.type}): ${fit.errors.map((e) => e.code).join(', ')}`, {
      command: fit.command.type,
      codes: [...new Set(fit.errors.map((e) => e.code))].join(','),
      commandIndex: fit.failedAt,
      ...('id' in fit.command && typeof fit.command.id === 'string' ? { commandId: fit.command.id } : {}),
      ...(objectIds.length > 0 ? { objectIds: objectIds.join(',') } : {}),
      ...(otherWall ? { walls: `${otherWall[1]},${otherWall[2]}` } : {}),
      ...(measured.length > 0 ? { measured: Math.max(...measured) } : {}),
      ...(fit.errors[0]?.message ? { detail: fit.errors[0].message.slice(0, 200) } : {}),
      ...(reconciled && !reconciled.ok && reconciled.refusal ? refusalDiagnostics(reconciled.refusal) : {}),
    })
  }
  // 005Y-N4 (D): the stair against the walls that bound its shaft, not in them (a move within the reading's uncertainty)
  const stairFit = fitStairToBoundingWalls(fit.program, options.label, modelId)
  // 005Y-N4 (D): partitions under the flights stop at the flights' underside (nothing deleted)
  const soffits = followStairSoffits(stairFit.program, options.label, modelId)
  const program = soffits.program
  for (const w of soffits.walls) {
    step({ stage: 'emission', what: `the wall ${w.wallId} under the stair`, method: w.action === 'FOLLOWS_SOFFIT' ? 'DIRECT' : 'REFUSED', detail: w.why, inputs: 1, outputs: w.action === 'FOLLOWS_SOFFIT' ? 1 : 0 })
    if (w.action === 'REFUSED') gap({ what: `the wall ${w.wallId} where it meets ${w.stairId}`, reason: w.why, status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
  }
  for (const f of stairFit.fits) {
    if (f.action !== 'NONE') step({ stage: 'emission', what: 'the stair fitted to the walls bounding its shaft', method: f.action === 'MOVED' ? 'DIRECT' : 'REFUSED', detail: f.why, inputs: f.bounding.length, outputs: f.action === 'MOVED' ? 1 : 0 })
    if (f.action === 'REFUSED') gap({ what: `the place of ${f.stairId} in its shaft`, reason: f.why, status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
    if (f.inside.length > 0) gap({ what: `the walls under ${f.stairId}`, reason: `${f.inside.join(', ')} stand inside the stair's outline, deeper than a reading's uncertainty: walls under a flight or landing; they are kept, and where they rise through the flight it is named, not hidden`, status: 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
  }
  const bindings = emitted.bindings.filter((b) => fit.indexMap[b.commandIndex] >= 0).map((b) => ({ ...b, commandIndex: fit.indexMap[b.commandIndex] }))
  for (const f of fit.fits) {
    gap({ what: `the opening ${f.openingId} as the drawings print it`, reason: f.why, status: f.action === 'DROPPED' ? 'REFUSED' : 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
    const solved = ctx.solved.find((s) => s.id === `feat-${f.openingId}` || s.id === f.openingId)
    if (solved) solved.unresolvedProperties = [...solved.unresolvedProperties, f.action === 'DROPPED' ? f.why : `fitted to its host: ${f.why}`]
  }
  // v3.51 (C2): each opening's feature is closed from the FINAL state — the decision after the facade alignment and the
  // repair, and what the fitted program built of it (`opening-final.ts`); the record written when the gap was read no
  // longer stands for the result
  for (const o of openings) {
    const solved = ctx.solved.find((s) => s.id === `feat-${o.id}`)
    if (!solved) continue
    const cut = program.find((c) => c.type === 'cutOpening' && c.id === o.id)
    const final = finalOpeningRecord(o, levelOf(o.storeyIndex)?.elevation ?? 0, cut && cut.type === 'cutOpening' ? { kind: cut.kind, sill: cut.sill, width: cut.width, height: cut.height } : undefined, fit.fits.find((f) => f.openingId === o.id))
    solved.parameters = { ...solved.parameters, ...final.parameters }
    solved.parameterProvenance = { ...solved.parameterProvenance, ...final.parameterProvenance }
    solved.application = final.application
    solved.quality = solved.provenance === 'UNRESOLVED' ? solved.quality : qualityLevelOf(solved)
  }
  // a doorway between two bodies is accepted as a door on its floor, one door-height tall — the decision the emitter
  // applied without the record saying so (the gap's own window-like sill and head were what the feature still showed)
  for (const d of sharedDoors) {
    const solved = ctx.solved.find((s) => s.id === `feat-${d.id}`)
    if (!solved) continue
    const floorY = levelOf(d.storeyIndex)?.elevation ?? 0
    const cut = program.find((c) => c.type === 'cutOpening' && c.id === d.id)
    const accepted = { ...d, sillY: floorY, headY: round6(floorY + (d.headY - d.sillY)), provenance: { ...d.provenance, sill: 'SOURCE_DERIVED' as const } }
    const final = finalOpeningRecord(accepted, floorY, cut && cut.type === 'cutOpening' ? { kind: cut.kind, sill: cut.sill, width: cut.width, height: cut.height } : undefined, fit.fits.find((f) => f.openingId === d.id))
    solved.parameters = { ...solved.parameters, ...final.parameters }
    solved.parameterProvenance = { ...solved.parameterProvenance, ...final.parameterProvenance }
    solved.application = final.application
    solved.quality = solved.provenance === 'UNRESOLVED' ? solved.quality : qualityLevelOf(solved)
  }
  if (fit.fits.length > 0) step({ stage: 'emission', what: 'openings fitted to the walls that host them', method: 'DIRECT', detail: fit.fits.map((f) => `${f.openingId} ${f.action.toLowerCase()} (${f.code})`).join('; '), inputs: emitted.program.length, outputs: program.length })
  trace({ phase: 'MODEL', substage: 'EMISSION', status: fit.fits.length > 0 ? 'DEGRADED' : 'PASSED', counts: { commands: program.length, openingsFitted: fit.fits.filter((f) => f.action !== 'DROPPED').length, openingsDropped: fit.fits.filter((f) => f.action === 'DROPPED').length } })
  for (const d of dropped) {
    const solved = ctx.solved.find((s) => s.id === `feat-${d.featureId}`)
    if (!solved) continue
    solved.quality = 'L0'
    solved.provenance = 'UNRESOLVED'
    solved.unresolvedProperties = [...solved.unresolvedProperties, `not built: ${d.why}`]
  }
  // N7-P1: a partial preview names what it is: the refusal that cut it, every command it does not build, and the base
  // checkpoint it keeps. Nothing of this is set when every emitted command was built, so such a run is unchanged.
  let partialPreview: PartialPreviewReport | undefined
  if (previewFailures.length > 0) {
    const objects = previewSkipped.filter((x) => x.type !== 'setEvidence')
    for (const f of previewFailures) step({ stage: 'emission', what: `PARTIAL_3D_PREVIEW: ${f.type}${f.id ? ` ${f.id}` : ''} refused`, method: 'REFUSED', detail: `${f.codes.join(', ')}: ${f.message}`, inputs: 1, outputs: 0 })
    step({ stage: 'emission', what: 'PARTIAL_3D_PREVIEW: the last valid model kept', method: 'DIRECT', detail: `${previewBasis === 'MINIMAL_BASE' ? 'the main body\u2019s floors and walls alone' : 'everything but the refused objects'}; ${objects.length} object${objects.length === 1 ? '' : 's'} left out: ${objects.map((x) => x.id ?? x.type).join(', ')}`, inputs: emitted.program.length, outputs: program.length })
    for (const x of objects) gap({ what: `${x.type}${x.id ? ` ${x.id}` : ''}`, reason: `left out of this partial 3D preview: ${x.why}`, status: x.cause === 'FAILED' ? 'REFUSED' : 'MISSING', observationIds: [], evidenceIds: [] })
    // a feature none of whose objects is built is what `dropped` makes it: topology only, unresolved, and saying why
    const skippedIndex = new Set(previewSkipped.map((x) => x.commandIndex))
    const stillBound = new Set(bindings.map((b) => b.featureId))
    for (const b of emitted.bindings) {
      if (!skippedIndex.has(b.commandIndex)) continue
      const solved = ctx.solved.find((x) => x.id === b.featureId || x.id === `feat-${b.featureId}`)
      if (!solved) continue
      solved.unresolvedProperties = [...solved.unresolvedProperties, `not built in the partial 3D preview: ${b.objectId}`]
      if (stillBound.has(b.featureId)) continue
      solved.quality = 'L0'
      solved.provenance = 'UNRESOLVED'
    }
    trace({ phase: 'MODEL', substage: 'PARTIAL_3D_PREVIEW', status: 'DEGRADED', counts: { refusals: previewFailures.length, skipped: objects.length, minimal: previewBasis === 'MINIMAL_BASE' }, reasonCode: 'PARTIAL_3D_PREVIEW' })
    const checkpoint = previewCheckpoint(program, mainMassId, options.label, modelId)
    const collisions = ringCollisions({ failures: previewFailures, skipped: previewSkipped, history: fitted.reconciliationHistory, masses, thin: thinBodyRecords, houseWallThicknessM: T, preEmit: preEmitRings })
    for (const c of collisions) step({ stage: 'emission', what: `N7-FIX-01: ${c.ringId} refused for its own walls (${c.walls.join(' / ')})`, method: 'REFUSED', detail: c.why, inputs: 1, outputs: 0 })
    partialPreview = { outcome: 'PARTIAL_3D_PREVIEW', basis: previewBasis, failures: previewFailures, skipped: previewSkipped, ...(checkpoint ? { checkpoint } : {}), ...(collisions.length > 0 ? { ringCollisions: collisions } : {}) }
  }
  for (const sp of draft.seamSplits ?? []) step({ stage: 'massing', what: `N7-FIX-03: ${sp.massId} cut at ${sp.axis.toLowerCase()} = ${sp.atM.toFixed(2)} m into ${sp.keptM.toFixed(2)} m and ${sp.newMassId} ${sp.splitM.toFixed(2)} m`, method: 'DIRECT', detail: sp.why, inputs: 1, outputs: 2 })
  for (const bay of draft.base?.decomposition.gateBays ?? []) step({ stage: 'massing', what: `N7-FIX-03: a pocket ${bay.widthM.toFixed(2)} × ${bay.depthM.toFixed(2)} m behind a ${bay.gapM.toFixed(2)} m mouth ${bay.decision === 'GATE_SHUT' ? 'shut as a garage gate' : 'left open'}`, method: bay.decision === 'GATE_SHUT' ? 'DIRECT' : 'REFUSED', detail: bay.why, inputs: bay.cells.length, outputs: bay.decision === 'GATE_SHUT' ? bay.cells.length : 0 })
  // N7-COUNCIL-FIX-03 (§4): every area the base plan draws walled, against the bodies the model is built from. A drawn
  // body no body of the model stands on makes the run a partial preview, named with its cause; the model keeps
  // everything it built.
  const completeness = draft.base && draft.frame ? bodyCompleteness({
    decomposition: draft.base.decomposition,
    frame: draft.frame,
    built: layout.masses.filter((m) => masses.some((v) => v.sourceMassId === m.id)).map((m) => ({ id: m.id, ring: m.ring })),
    dropped: layout.masses
      .filter((m) => !masses.some((v) => v.sourceMassId === m.id))
      .map((m) => {
        // the thin-body pass's own decision (a body read as one solid wall), when it made one: deliberate, on the record
        const v2Id = m.role === 'MAIN' ? 'main' : `attached-${layout.masses.filter((x) => x.role !== 'MAIN').indexOf(m)}`
        const rec = thinBodyRecords.find((t) => t.massId === v2Id)
        return { id: m.id, ring: m.ring, why: rec ? `the thin-body pass decided ${rec.decision.kind}: ${rec.decision.why}` : 'it is not carried into the model', deliberate: !!rec }
      }),
    gaps: layout.unresolved.map((g) => ({ id: g.id, what: g.what, reason: g.reason })),
    bands: draft.base.bands,
  }) : undefined
  for (const a of completeness?.areas ?? []) {
    if (a.decision === 'REPRESENTED' || a.decision === 'JOINED') continue
    step({ stage: 'massing', what: `N7-FIX-03: the drawn area ${a.id} (${a.areaM2.toFixed(1)} m²) ${a.decision.toLowerCase()}`, method: a.decision === 'OMITTED' ? 'DIRECT' : 'REFUSED', detail: a.why, inputs: 1, outputs: 0 })
    if (a.decision !== 'OMITTED') gap({ what: a.decision === 'MISSING' ? `the body the plan draws at x ${a.rectM.x0.toFixed(2)}–${a.rectM.x1.toFixed(2)}, z ${a.rectM.z0.toFixed(2)}–${a.rectM.z1.toFixed(2)} (${a.areaM2.toFixed(1)} m²)` : `what stands at x ${a.rectM.x0.toFixed(2)}–${a.rectM.x1.toFixed(2)}, z ${a.rectM.z0.toFixed(2)}–${a.rectM.z1.toFixed(2)} (${a.areaM2.toFixed(1)} m²)`, reason: a.why, status: a.decision === 'MISSING' ? 'MISSING' : 'AMBIGUOUS', observationIds: [], evidenceIds: [] })
  }
  if (completeness && completeness.missing.length > 0) {
    const failures = completeness.missing.map((a) => ({ commandIndex: -1, type: 'body', id: a.id, codes: ['BODY_MISSING_FROM_MODEL'], message: a.why, objectIds: [] }))
    trace({ phase: 'MODEL', substage: 'PARTIAL_3D_PREVIEW', status: 'DEGRADED', counts: { missingBodies: completeness.missing.length }, reasonCode: 'BODY_MISSING_FROM_MODEL' })
    partialPreview = partialPreview
      ? { ...partialPreview, failures: [...partialPreview.failures, ...failures], missingBodies: completeness.missing }
      : { outcome: 'PARTIAL_3D_PREVIEW', basis: 'CHECKPOINT', failures, skipped: [], missingBodies: completeness.missing }
  }
  // N7-FIX-04: the layout the model was built from, as its gate left it. A BLOCKING reason that stops the run (a
  // refusal code) never reaches here; one the gate carries as a degraded corroboration (the massing against an
  // elevation's outline) used to reach a COMPLETE model. The model built from that layout is kept, and is not called
  // complete: the reason is named on the preview. A rival layout the resolver weighed and dropped is not this one.
  const layoutBlocking = layout.gate.reasons.filter((r) => r.severity === 'BLOCKING')
  if (layoutBlocking.length > 0) {
    const failures = layoutBlocking.map((r) => ({ commandIndex: -1, type: 'layout', id: r.code, codes: ['LAYOUT_BLOCKING_UNRESOLVED', r.code], message: `${r.what} — ${r.why}`, objectIds: [...r.itemIds] }))
    step({ stage: 'massing', what: 'N7-FIX-04: the chosen layout holds BLOCKING reasons its gate did not resolve', method: 'REFUSED', detail: layoutBlocking.map((r) => `${r.code}: ${r.what}`).join('; '), inputs: layoutBlocking.length, outputs: 0 })
    trace({ phase: 'MODEL', substage: 'PARTIAL_3D_PREVIEW', status: 'DEGRADED', counts: { layoutBlocking: layoutBlocking.length }, reasonCode: 'LAYOUT_BLOCKING_UNRESOLVED' })
    partialPreview = partialPreview
      ? { ...partialPreview, failures: [...partialPreview.failures, ...failures], layoutBlocking: layoutBlocking.map((r) => ({ code: r.code, what: r.what, why: r.why })) }
      : { outcome: 'PARTIAL_3D_PREVIEW', basis: 'CHECKPOINT', failures, skipped: [], layoutBlocking: layoutBlocking.map((r) => ({ code: r.code, what: r.what, why: r.why })) }
  }
  const completenessOfModel = modelCompleteness({ body: completeness, gateReasons: layout.gate.reasons, modelRefusals: previewFailures.length })
  step({ stage: 'massing', what: `N7-FIX-04: model completeness ${completenessOfModel.verdict}`, method: completenessOfModel.verdict === 'PARTIAL' ? 'REFUSED' : 'DIRECT', detail: completenessOfModel.why, inputs: 1, outputs: 1 })
  const hypothesisSet: PrimitiveHypothesisSet = {
    schema: HYPOTHESIS_SET_SCHEMA,
    schemaVersion: HYPOTHESIS_SET_SCHEMA_VERSION,
    id: '',
    sourcePackageId: options.sourcePackageId,
    sourcePackageHash: options.sourcePackageHash,
    observationGraphId: graph.id,
    observationGraphHash: graph.contentHash,
    metricEvidenceId: metrics.id,
    metricEvidenceHash: metrics.contentHash,
    proposers: [{ name: 'analyzer-v2', version: SOLVER_V2_VERSION }],
    hypotheses: [],
    unresolved: [],
    fusion: { rawCandidates: 0, afterDuplicateSuppression: 0, afterClustering: 0, afterContinuityMerge: 0, accepted: 0, rejected: [] },
    contentHash: '',
  } as unknown as PrimitiveHypothesisSet
  const hypothesesHash = hashArtifact('buildapp.analyzer-v2-hypotheses', SOLVER_V2_VERSION, [{ label: 'features', unordered: ctx.hypotheses }])
  hypothesisSet.id = `hypotheses-v2-${hypothesesHash.slice(0, 16)}`
  hypothesisSet.contentHash = hypothesesHash

  // Traces: one per bound object.
  for (const b of bindings) {
    const solved = ctx.solved.find((s) => s.id === b.featureId || s.id === `feat-${b.featureId}`)
    if (!solved) continue
    const obs = solved.sourceCoverage.sightings > 0 ? ctx.sightings.filter((s) => ctx.hypotheses.find((h) => h.id === solved.hypothesisId)?.sightingIds.includes(s.id)).flatMap((s) => s.observationIds) : []
    ctx.traces.push({ objectId: b.objectId, kind: b.objectKind, hypothesisId: solved.hypothesisId, evidenceIds: [], observationIds: [...new Set(obs)], rejected: [], why: solved.why })
  }
  const { candidate, model } = sealCandidate(
    {
      schema: 'buildapp.reconstruction-candidate',
      schemaVersion: '1.1.0',
      sourcePackageId: options.sourcePackageId,
      sourcePackageHash: options.sourcePackageHash,
      observationGraphId: graph.id,
      observationGraphHash: graph.contentHash,
      metricEvidenceId: metrics.id,
      metricEvidenceHash: metrics.contentHash,
      hypothesisSetId: hypothesisSet.id,
      hypothesisSetHash: hypothesisSet.contentHash,
      structuralLayoutId: layout.id,
      structuralLayoutHash: layout.contentHash,
      structuralStatus: layout.gate.status,
      modelId,
      label: options.label,
      // A resolved building also depends on the resolver's rules, so its version joins the solver's; a first
      // reading that held never met the resolver, and its candidate stays byte for byte what it was.
      solver: { name: `${SOLVER_NAME}.v2`, version: planDiagnostics.resolution ? `${SOLVER_V2_VERSION}+resolver.${PLAN_RESOLVER_VERSION}` : SOLVER_V2_VERSION },
      program,
      quantities: [],
      contradictions: [],
      unresolved: ctx.unresolved,
      traces: ctx.traces,
      steps: ctx.steps,
      residuals: { metricRmsM: round6(Math.sqrt(residuals.reduce((a, r) => a + r.residualM * r.residualM, 0) / Math.max(1, residuals.length))), metricMaxM: round6(residuals.reduce((a, r) => Math.max(a, Math.abs(r.residualM)), 0)), hard: ctx.solved.filter((s) => s.provenance === 'SOURCE_EXACT').length, soft: ctx.solved.filter((s) => s.provenance !== 'SOURCE_EXACT' && s.provenance !== 'UNRESOLVED').length, unresolved: ctx.solved.filter((s) => s.provenance === 'UNRESOLVED' || s.unresolvedProperties.length > 0).length },
    },
    options.slug,
  )

  // The remaining evidence, every id with a disposition.
  for (const o of graph.observations) {
    if (ctx.consumed.has(o.id)) continue
    const frame = frameById.get(o.frameId)
    const fam = frame ? viewFamilyOf(frame) : 'PAGE'
    let disposition: EvidenceConsumptionRecord['disposition'] = 'IGNORED_WITH_REASON'
    let reason = 'read for the record; the v2 passes read this drawing’s pixels directly'
    if (o.kind === 'WALL_BAND') { disposition = 'USED_AS_CORROBORATION'; reason = 'the plan’s wall bands corroborate the bodies and partitions the v2 pass read from the same raster' }
    else if (o.kind === 'OPENING_INTERVAL') { disposition = 'USED_AS_CORROBORATION'; reason = 'a gap the plan reader also found, or a doorway inside the body' }
    else if (o.kind === 'OPENING') { disposition = fam === 'ELEVATION' ? 'USED_AS_CORROBORATION' : 'IGNORED_WITH_REASON'; reason = fam === 'ELEVATION' ? 'a rectangle on a registered render; openings were placed from the plan gaps and sized on the render' : 'on a view without a metric registration' }
    else if (o.kind === 'ROOF_EDGE' || o.kind === 'RIDGE') { disposition = 'USED_AS_CORROBORATION'; reason = 'the roof line the render registration was checked against' }
    else if (o.kind === 'LOGGIA') { disposition = fam === 'ELEVATION' ? 'USED_AS_CORROBORATION' : 'IGNORED_WITH_REASON'; reason = fam === 'ELEVATION' ? 'a recess mouth on a render; the recess topology came from the plan zones' : 'on a view without a metric registration' }
    else if (o.kind === 'SURFACE_REGION' || o.kind === 'WALL_REGION') { disposition = 'IGNORED_WITH_REASON'; reason = 'colour, not geometry: finish regions are read from the registered renders directly' }
    else if (o.kind === 'PARALLEL_LINE_FAMILY') { disposition = 'IGNORED_WITH_REASON'; reason = 'dimension chains are read by the metric layer from the raster' }
    else if (o.kind === 'STAIR' || o.kind === 'STAIR_SYMBOL' || o.kind === 'POLYLINE') { disposition = 'USED_AS_CORROBORATION'; reason = 'a stair reading on a plan or section, corroborating the ladders' }
    else if (o.kind === 'LEVEL_DATUM') { disposition = 'USED_AS_CORROBORATION'; reason = 'the datum lines the metric ladder was fitted through' }
    record({ evidenceId: o.id, evidenceKind: 'OBSERVATION', what: `${o.kind} on ${fam.toLowerCase()} ${o.frameId.slice(-10)}`, authority: o.confidence >= 0.75 ? 'MEDIUM' : 'LOW', disposition, reason, stage: 'OBSERVATION' })
  }
  for (const e of metrics.evidence) {
    if (ctx.consumed.has(e.id)) continue
    const plan = planFrames.find((p) => p.frameId === e.frameId)
    let disposition: EvidenceConsumptionRecord['disposition'] = 'USED_AS_CORROBORATION'
    let reason = 'a printed figure on a registered drawing that corroborates the frame it was read through'
    if (e.kind === 'OPENING_CALLOUT') {
      // A ring the reader could not read as one coherent pair of numbers is
      // a circle on the sheet — furniture, a plant, a fitting — not a callout;
      // one it could read, that no wall gap of that width lies near, is a
      // callout of an opening this pass did not cut.
      const coherent = e.confidence >= 0.2
      disposition = coherent ? 'UNRESOLVED' : 'REJECTED_WITH_REASON'
      reason = coherent ? 'a printed opening callout that matched no wall gap of its width within reach' : `a ring read as "${e.rawText}" at no coherent confidence (${e.confidence}): a circle on the sheet, not a callout`
    }
    else if (e.kind === 'LINEAR_DIMENSION' && !plan) { disposition = 'IGNORED_WITH_REASON'; reason = 'a dimension on a drawing the v2 frame does not register (a variant, the section, the site plan)' }
    else if (e.kind === 'ANGLE') { disposition = 'USED_AS_CORROBORATION'; reason = 'an angle reading beside the printed pitch' }
    record({ evidenceId: e.id, evidenceKind: 'METRIC', what: `${e.kind} ${e.rawText} on ${e.frameId.slice(-10)}`, authority: e.confidence >= 0.6 ? 'HIGH' : 'MEDIUM', disposition, reason, stage: 'METRIC' })
  }
  for (const a of options.publishedAreas ?? []) {
    record({ evidenceId: `page:${a.key}`, evidenceKind: 'PAGE_FACT', what: `${a.label} ${a.value} ${a.unit}`, authority: 'HIGH', disposition: a.key.includes('footprint') ? 'USED_AS_CORROBORATION' : 'IGNORED_WITH_REASON', reason: a.key.includes('footprint') ? 'checked against the bodies’ area by the layout gate' : 'an aggregate: no geometry may be derived from it', stage: 'QUALITY' })
  }
  for (const r of publishedRooms) {
    const matched = interior.some((i) => i.rooms.some((x) => x.number === String(r.index) && x.label === r.label))
    record({ evidenceId: `page:room:${r.storey}:${r.index}`, evidenceKind: 'PAGE_ROOM', what: `${r.storey} ${r.index} ${r.label} ${r.area}`, authority: 'MEDIUM', disposition: matched ? 'USED_AS_CORROBORATION' : 'UNRESOLVED', reason: matched ? 'the room number was read inside a room polygon and the area compared' : 'no room polygon carries this number', stage: 'QUALITY' })
  }
  ctx.ledger = [...ctx.consumed.values()]

  const graphDraft: FeatureGraphDraft = { id: `feature-graph-${options.slug}`, sourcePackageHash: options.sourcePackageHash, observationGraphHash: graph.contentHash, metricEvidenceHash: metrics.contentHash, sightings: ctx.sightings, measurements: ctx.measurements, hypotheses: ctx.hypotheses, alternatives: ctx.alternatives, solved: ctx.solved, bindings: bindings.map((b) => ({ id: `bind-${b.objectId}`, solvedFeatureId: ctx.solved.find((s) => s.id === b.featureId || s.id === `feat-${b.featureId}`)?.id ?? `feat-${b.featureId}`, objectId: b.objectId, objectKind: b.objectKind, commandIndex: b.commandIndex })), relations: ctx.relations }
  const featureGraph = sealFeatureGraph(graphDraft)
  const ledger = sealLedger(`ledger-${options.slug}`, featureGraph.contentHash, ctx.ledger)
  const quality = sealQualityReport(`quality-${options.slug}`, featureGraph.contentHash, ctx.solved, (fid) => featureGraph.bindings.filter((b) => b.solvedFeatureId === fid).map((b) => b.objectId))
  const violations = { graph: featureGraphViolations(graphDraft), ledger: ledgerViolations(ctx.ledger, [...graph.observations.map((o) => o.id), ...metrics.evidence.map((e) => e.id)]) }
  step({ stage: 'quality', what: 'per-feature quality', method: 'DIRECT', detail: Object.entries(quality.summary).map(([fam, levels]) => `${fam} ${Object.entries(levels).map(([l, n]) => `${l}:${n}`).join('/')}`).join(', '), inputs: ctx.solved.length, outputs: quality.records.length })

  return { layout, building, ...(roofFeatureOutcomes ? { roofFeatures: roofFeatureOutcomes } : {}), candidate, model, hypotheses: hypothesisSet, featureGraph, ledger, quality, residuals, repair, registrations: { plans: planFrames, elevations, section: sectionReg ? { frameId: sectionReg.frameId, mpp: sectionReg.mpp, originCol: sectionReg.originCol, zeroRow: sectionReg.zeroRow } : undefined, cameras }, world, steps: ctx.steps, unresolved: ctx.unresolved, violations, closure: closureNotes, planDiagnostics, openingFits: fit.fits, ...(wallReconciliation ? { wallReconciliation } : {}), crossViewResiduals: crossView, ...(roofDatum ? { roofDatum } : {}), ...(partialPreview ? { partialPreview } : {}), ...(completeness ? { bodyCompleteness: completeness } : {}), modelCompleteness: completenessOfModel, bodyRecovery: { seamSplits: draft.seamSplits ?? [], gateBays: draft.base?.decomposition.gateBays ?? [] }, facadeAlignment, thinBodies: thinBodyRecords, partyWalls: partyRecords, zoneBodies, wallThickness: { houseM: T, house: houseWall, bodies: bodyWalls }, preEmitRings: preEmitRings.filter((c) => c.verdict !== 'HOLDS_TWO_WALLS'), openingCounts: { plan: openings.length + sharedDoors.length, elevationIndependent: [...facadeRead.values()].reduce((a, r) => a + r.scanned.length, 0), model: model.openings.length, skippedByPartialPreview: (partialPreview?.skipped ?? []).filter((x) => x.type === 'cutOpening').length }, viewAudit: viewAudit({ horizontalOnly: new Map(cornerRegistrations.map((r) => [r.frameId, r])), frames: graph.coordinateFrames.filter((f) => (keep ? keep(f) : true)), first: legacy, firstRefused: legacyRefused, refusals: viewRefusals, registered: elevations, openingsOnly: bandRegistrations, sameSheet: new Set(openingViewOverrides.keys()), heightsRefused: openingHeightRefused, cameras }), heights: heightsSummary(levelBases, levelsV2) }
}

/** The columns of a render across which a band of the given rows carries dark tone: the band's along extent. */
function fasciaExtent(raster: Raster, view: ElevationFrameV2, span: { from: number; to: number }, y: [number, number]): { from: number; to: number } | undefined {
  const rowTop = Math.round(view.pyOf(y[1] - 0.05))
  const rowBottom = Math.round(view.pyOf(y[0] + 0.05))
  const px0 = Math.round(view.pxOf(span.from))
  const px1 = Math.round(view.pxOf(span.to))
  const cols: boolean[] = []
  const lo = Math.min(px0, px1)
  const hi = Math.max(px0, px1)
  for (let px = lo; px <= hi; px += 1) {
    let dark = 0
    let n = 0
    for (let py = Math.min(rowTop, rowBottom); py <= Math.max(rowTop, rowBottom); py += 2) {
      const o = (py * raster.width + px) * 4
      if (o < 0 || o + 2 >= raster.data.length) continue
      const l = 0.299 * raster.data[o] + 0.587 * raster.data[o + 1] + 0.114 * raster.data[o + 2]
      n += 1
      if (l < 150) dark += 1
    }
    cols.push(n > 0 && dark / n >= 0.6)
  }
  // The longest run of dark columns.
  let best: [number, number] | undefined
  let start: number | undefined
  for (let i = 0; i <= cols.length; i += 1) {
    const v = i < cols.length && cols[i]
    if (v && start === undefined) start = i
    if (!v && start !== undefined) {
      if (!best || i - start > best[1] - best[0]) best = [start, i - 1]
      start = undefined
    }
  }
  if (!best) return undefined
  const a = view.alongOf(lo + best[0])
  const b = view.alongOf(lo + best[1] + 1)
  if (Math.abs(b - a) < 0.8) return undefined
  return { from: round6(Math.min(a, b)), to: round6(Math.max(a, b)) }
}

/** N7-P2: an opening read from a view's pixels alone, with no plan gap there, needs this share of glass-coloured pixels. */
const STRONG_GLASS_SHARE = 0.5
/** 005V-N4: a band of the elevation is a candidate for the walls only when it repeats on this share of the rows … */
const WALL_BAND_MIN_SHARE = 0.1
/** … and spans this share of the silhouette's width. */
const WALL_BAND_MIN_WIDTH = 0.4

/** v3.51 (C1a): the result's storey-height summary from each storey's own basis — never the level bundle's flag. */
function heightsSummary(bases: ReadonlyMap<number, { elevation: LevelBasis; height: HeightBasis }>, levels: BuildingV2['levels']): ReconstructionV2Result['heights'] {
  const assumed = levels
    .map((l) => ({ l, b: bases.get(l.index) }))
    .filter((x): x is { l: BuildingV2['levels'][number]; b: { elevation: LevelBasis; height: HeightBasis } } => x.b !== undefined && x.b.height !== 'PRINTED_DIFFERENCE')
    .map(({ l, b }) => ({ storeyIndex: l.index, heightM: round6(l.wallTop - l.elevation), basis: b.height === 'REPEATED_BELOW' ? ('REPEATED_BELOW' as const) : ('CONVENTION' as const) }))
  if (assumed.length === 0) return { measured: true }
  return { measured: false, assumedStoreyHeightM: assumed[0].heightM, assumedStoreys: assumed }
}

/** v3.51 C1b: the clear height assumed for the slab band where the section dimensions none (named, never printed). */
export const ASSUMED_CLEAR_HEIGHT_M = 2.72

/** v3.51 C1b: what a refused section dimension was, for the ledger (typed by the reason, not parsed from it). */
const CLEAR_HEIGHT_REJECTION_WHY: Partial<Record<ClearHeightRejection, { disposition: EvidenceConsumptionRecord['disposition']; reason: string }>> = {
  SPAN_DISAGREES_WITH_VALUE: { disposition: 'REJECTED_WITH_REASON', reason: "its line's span at the section's ladder scale is not its printed value: the line read is not this dimension's" },
  BAND_NOT_PHYSICAL: { disposition: 'REJECTED_WITH_REASON', reason: 'it stands on the ground floor, but the band it leaves to the printed floor above is no slab and floor: another ceiling, not this storey\'s' },
  NO_PRINTED_FLOOR_ABOVE: { disposition: 'IGNORED_WITH_REASON', reason: 'a clear height with no printed floor above it: no slab band follows (a single storey, or the top storey under the roof)' },
  CONFLICTS_WITH_ANOTHER_READING: { disposition: 'CONFLICTED', reason: "another reading of the ground storey's clear height disagrees with it; neither is applied" },
}

/** v3.53.8: the shares of a seam between two bodies' pixel rectangles that have built cells on both sides, and of those, that the fill crossed. */
export const SEAM_MIN_BUILT = 0.5
export const SEAM_MIN_OPEN = 0.5
/** v3.53.8: an edge with less than this share of wall (ink or a door between wall pieces) carries no wall. */
export const SEAM_WALL_SHARE = 0.5
/**
 * v3.53.8: a row of cells along the seam no deeper than this (m), walled on its far edge, is a lining of the space across
 * the seam — a garage's built-in cupboards, a niche — and the wall that parts the two spaces is the one behind it.
 */
export const SEAM_STRIP_MAX_M = 1.2
export function seamOpenShare(decomposition: PlanDecomposition, ra: readonly PixelRect[], rb: readonly PixelRect[]): { builtShare: number; openShare: number } | null {
  const cells = new Map(decomposition.cells.map((c) => [`${c.ix}:${c.iy}`, c]))
  const centre = (r: PixelRect): [number, number] => [(r.x0 + r.x1) / 2, (r.y0 + r.y1) / 2]
  const inAny = (rs: readonly PixelRect[], c: PlanCell): boolean => {
    const [x, y] = centre(c.rect)
    return rs.some((r) => x >= r.x0 && x <= r.x1 && y >= r.y0 && y <= r.y1)
  }
  let span = 0
  let built = 0
  let open = 0
  const mpp = decomposition.wallThickness.px > 0 ? decomposition.wallThickness.m / decomposition.wallThickness.px : 0
  const stripPx = mpp > 0 ? SEAM_STRIP_MAX_M / mpp : 0
  const walled = (e: PlanCell['edges'][number]): boolean => e.wall + e.opening >= SEAM_WALL_SHARE
  /** A cell no deeper than a lining away from the seam, its far edge (`far`) walled. */
  const liningStrip = (cell: PlanCell, far: number): boolean => {
    const depth = far === 0 || far === 2 ? cell.rect.y1 - cell.rect.y0 : cell.rect.x1 - cell.rect.x0
    return depth <= stripPx && walled(cell.edges[far])
  }
  for (const c of decomposition.cells) {
    if (!inAny(ra, c)) continue
    const sides: Array<[number, number, number]> = [[c.ix, c.iy - 1, 0], [c.ix + 1, c.iy, 1], [c.ix, c.iy + 1, 2], [c.ix - 1, c.iy, 3]]
    for (const [jx, jy, side] of sides) {
      const n = cells.get(`${jx}:${jy}`)
      if (!n || !inAny(rb, n)) continue
      const length = side === 0 || side === 2 ? c.rect.x1 - c.rect.x0 : c.rect.y1 - c.rect.y0
      span += length
      if (c.classification !== 'BUILT' || n.classification !== 'BUILT') continue
      built += length
      // no wall stands on it: neither wall ink nor a door between pieces of wall (line work alone is no wall) — and none
      // stands a lining's depth behind it on either side, closing a strip off as part of the space across
      if (!walled(c.edges[side]) && !liningStrip(c, (side + 2) % 4) && !liningStrip(n, side)) open += length
    }
  }
  if (span <= 0) return null
  return { builtShare: round6(built / span), openShare: built > 0 ? round6(open / built) : 0 }
}
