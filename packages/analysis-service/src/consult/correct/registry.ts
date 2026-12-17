/**
 * v3.54.16 — the correction registry: ONE versioned declaration of what the active consultant may ask the analyzer to
 * change, which drives the prompt, the answer schema, the validator, the dispatch and the record of every proposal.
 *
 * Each operation listed here has an executable consumer (`execute.ts`, over `@buildapp/commands` on the model that
 * stands, or the reconstruction's own roof-feature consumer) and a measure of its effect. A family the analyzer cannot
 * change is NOT offered as an operation: the reviewer may still report it as a defect (`UNSUPPORTED_FAMILIES`), and the
 * record says so with the reason — it never reads as something the system can correct.
 */
import { MODULE_CATALOG, MODULE_CATALOG_VERSION, MODULE_TYPES, ROOFLIGHT_OPERATIONS, ROOF_MODULE_TYPES, SASH_OPERATIONS } from '@buildapp/model'

export const CORRECTION_REGISTRY_VERSION = '1.17.0' as const

export const PATCH_OPERATIONS = ['ASSIGN_VIEW', 'SET_PARAMETER', 'ADD_OPENING', 'UPDATE_OPENING', 'REMOVE_OPENING', 'ADD_CHIMNEY', 'UPDATE_CHIMNEY', 'SET_FINISH', 'ROOF_FEATURE', 'BUILD_MASSING', 'SET_ROOF', 'SET_OUTLINE', 'SET_ROOF_OVERHANG', 'ADD_ROOF_WINDOW', 'SET_MODULE', 'SET_LINING', 'SET_TERRACE', 'SET_ROOF_MODULE', 'ADD_PERGOLA', 'ADD_SLAT_SCREEN', 'ADD_GABLE_FRAME', 'SET_ROOF_JOIN', 'ADD_DORMER'] as const
export type PatchOperation = (typeof PATCH_OPERATIONS)[number]

export const OPENING_PATCH_KINDS = ['WINDOW', 'DOOR', 'GLAZED_DOOR', 'GARAGE_DOOR'] as const
export type OpeningPatchKind = (typeof OPENING_PATCH_KINDS)[number]
export const PARAMETER_PROPERTIES = ['LEVEL_ELEVATION', 'WALL_HEIGHT', 'CHIMNEY_HEIGHT', 'ROOF_PITCH'] as const
export type ParameterProperty = (typeof PARAMETER_PROPERTIES)[number]
export const FINISH_CLASSES = ['LIGHT_RENDER', 'DARK_RENDER', 'TIMBER', 'BRICK'] as const
export type FinishClass = (typeof FINISH_CLASSES)[number]
export const PATCH_UNITS = ['m', 'cm', 'mm', 'deg'] as const

/** What a reviewer may name as a defect but no consumer can change in this stage: recorded UNSUPPORTED_OPERATION. */
/** v3.54.17 R2: why a defect a listed operation corrects comes without a proposal (registry 1.2.0). */
export const DEFECT_BLOCKERS = ['NONE', 'AMBIGUOUS_TARGET', 'NO_LISTED_ELEMENT', 'NEEDS_EVIDENCE'] as const
export const UNSUPPORTED_FAMILIES = ['ROOF_FORM', 'OUTLINE_REGION', 'BALCONY', 'CANOPY', 'TERRACE', 'INTERIOR', 'OTHER'] as const

export type Capability = {
  op: PatchOperation
  family: 'VIEW' | 'PARAMETER' | 'OPENING' | 'ELEMENT' | 'FINISH' | 'ROOF_FEATURE' | 'BODY' | 'ROOF_FORM' | 'OUTLINE'
  /** The analyzer's consumer that executes it. */
  consumer: string
  /** What is measured on the new revision before the transaction commits. */
  measure: string
  /** The patch fields it reads. */
  params: readonly string[]
  /** The line of the reviewer's prompt that offers it. */
  prompt: string
}

export const CAPABILITIES: Record<PatchOperation, Capability> = {
  ASSIGN_VIEW: {
    op: 'ASSIGN_VIEW',
    family: 'VIEW',
    consumer: 'correct/bind registerView (the elevation registration the patch binder uses; axis and mirror checked against the side\'s walled span)',
    measure: "the drawn wall ends at one scale against the side's walled length (axis residual), the ground row inside the picture",
    params: ['picture', 'side', 'mirrored', 'wallLeftX', 'wallRightX', 'groundY', 'eavesY'],
    prompt: 'ASSIGN_VIEW — a source elevation shows a model side the analyzer did not register: picture, side, mirrored, wallLeftX/wallRightX (the outer corners of that side\'s walls in the picture), groundY (the ground line) and eavesY (where the walls meet the roof at the sides). Give it the same `group` as the openings you then place through that picture.',
  },
  SET_PARAMETER: {
    op: 'SET_PARAMETER',
    family: 'PARAMETER',
    consumer: 'commands/setProperty on the level, wall, chimney or roof named by targetId, with the dependent level heights and walls restated in the same transaction',
    measure: 'the printed value read again by the analyzer or the independent metric read (a witness that is not this proposal); the compiled scene',
    params: ['property', 'value', 'unit', 'literal', 'sourcePicture', 'box', 'host'],
    prompt: 'SET_PARAMETER — a PRINTED value the model contradicts: targetId (a level, wall, chimney or roof id of the MODEL ELEMENT INDEX), property (LEVEL_ELEVATION, WALL_HEIGHT, CHIMNEY_HEIGHT, ROOF_PITCH), value and unit as printed (m, cm, mm, deg), literal (the print exactly), sourcePicture and box (where it is printed), host (the body or wing the mark belongs to, as the drawing names it, when the house has more than one). Never a value you estimated.',
  },
  ADD_OPENING: {
    op: 'ADD_OPENING',
    family: 'OPENING',
    consumer: 'commands/cutOpening + placeWindow|placeDoor on the exterior wall the registration binds the box to',
    measure: "the built opening projected back into the source picture (its box against the proposal's) and the source picture's own edges around it (support against same-size boxes on the same wall band)",
    params: ['picture', 'box', 'kind', 'headLeftY', 'headRightY'],
    prompt: 'ADD_OPENING — an opening the source elevation shows and the model lacks: picture (a SOURCE elevation), box (the opening\'s frame in that picture: x0 < x1, y0 its head, y1 its sill or threshold), kind (WINDOW, DOOR, GLAZED_DOOR, GARAGE_DOOR), and headLeftY/headRightY only when its head is sloped. targetId: the side (FRONT, RIGHT, REAR, LEFT).',
  },
  UPDATE_OPENING: {
    op: 'UPDATE_OPENING',
    family: 'OPENING',
    consumer: 'commands/removeFeature + cutOpening + the same fill, under the SAME id (moved, resized, retyped or re-hosted)',
    measure: "both hypotheses — the model's opening and the proposal — held against the source picture's edges; the proposal is taken only when the source supports it clearly better",
    params: ['picture', 'box', 'kind', 'headLeftY', 'headRightY', 'absorbs'],
    prompt: "UPDATE_OPENING — an opening of the MODEL ELEMENT INDEX (targetId: its id there) stands at the wrong place, size, height or kind: picture, box and kind as for ADD_OPENING. Never add a second opening where the index lists one. Where the source shows ONE opening over two or more of the index's openings, update one of them to the source's shape and list the others in absorbs.",
  },
  REMOVE_OPENING: {
    op: 'REMOVE_OPENING',
    family: 'OPENING',
    consumer: 'commands/removeFeature (the opening and its fill)',
    measure: "the source picture at the model's opening: removed only when the source shows no opening there",
    params: ['picture'],
    prompt: 'REMOVE_OPENING — an opening of the MODEL ELEMENT INDEX (targetId) that the source elevation does not show: picture (the elevation that shows that wall).',
  },
  ADD_CHIMNEY: {
    op: 'ADD_CHIMNEY',
    family: 'ELEMENT',
    consumer: 'commands/placeChimney on the ground level, footprint from the registered box(es)',
    measure: 'the built stack projected back into the source picture; its top above the eaves; the source picture\'s edges around it',
    params: ['picture', 'box', 'depthPicture', 'depthBox'],
    prompt: 'ADD_CHIMNEY — a chimney stack above the roof that the model lacks: picture and box (the stack above the roof: x0..x1 its sides, y0 its top, y1 where it meets the roof); depthPicture and depthBox from an elevation at right angles when one shows it. targetId: the side of the first picture.',
  },
  UPDATE_CHIMNEY: {
    op: 'UPDATE_CHIMNEY',
    family: 'ELEMENT',
    consumer: 'commands/removeFeature + placeChimney under the same id',
    measure: 'as ADD_CHIMNEY, the model\'s stack and the proposal held against the source',
    params: ['picture', 'box', 'depthPicture', 'depthBox'],
    prompt: 'UPDATE_CHIMNEY — a chimney of the MODEL ELEMENT INDEX (targetId) at the wrong place or height: as ADD_CHIMNEY.',
  },
  SET_FINISH: {
    op: 'SET_FINISH',
    family: 'FINISH',
    consumer: 'appearance/applyAppearance (surface regions on the walls the box covers; openings and the obstacles\' own materials kept)',
    measure: "the model's usable geometry unchanged; the regions added on the side's walls",
    params: ['picture', 'box', 'material', 'alignTo'],
    prompt: 'SET_FINISH — a finish of a wall area the model gives another colour: picture, box (the area), material (LIGHT_RENDER, DARK_RENDER, TIMBER, BRICK). targetId: the side. alignTo (optional, state it whenever you SEE the relation): ids of the MODEL ELEMENT INDEX (an OPENING, a BALCONY) whose line an edge of this finish follows — the panel that ends where the balcony over it ends, the band whose top is the head of the window beside it. The analyzer then puts that edge on the element\'s own line even where your box is some way off it: say what belongs together, and the element\'s geometry decides where.',
  },
  ROOF_FEATURE: {
    op: 'ROOF_FEATURE',
    family: 'ROOF_FEATURE',
    consumer: 'reconstruction/roof-feature (gable, shed or flat dormer on a slope of the main roof)',
    measure: 'the feature built; levels, slabs, exterior walls, openings and rooms byte for byte the same',
    params: ['feature'],
    prompt: 'ROOF_FEATURE — a dormer on a slope of the main roof: fill `feature` as described below.',
  },
  BUILD_MASSING: {
    op: 'BUILD_MASSING',
    family: 'BODY',
    consumer: 'massing/solveMassing → commands/createBuilding + createLevel + createWallRing + createRoof per body (massing/ops.ts bindBuildMassing)',
    measure: 'the plan outline split into at most two rectangles, each body\'s heights and roof form read from elevations registered by the plan (never by the model\'s roof); the built roof drawn back into each registered source elevation (support); closure errors not increased; existing bodies untouched',
    params: [],
    prompt: 'BUILD_MASSING — the model lacks a whole body (a wing, a garage) or has no body at all: targetId WHOLE. The analyzer builds it from the plan outline and the elevation silhouettes it holds; you give nothing else. Missing anchors are named, never filled in.',
  },
  SET_ROOF: {
    op: 'SET_ROOF',
    family: 'ROOF_FORM',
    consumer: "commands/removeFeature (the body's roofs and planes) + setProperty (the top storey's wall heights and profiles) + createRoof GABLE|FLAT with capWallIds, or four createRoofPlane for a HIP (massing/ops.ts bindSetRoof)",
    measure: "the model's roof and the proposal's roof as the source elevation draws them, held against the original picture (polygon gate); openings above the new eaves refuse the patch; the built roof drawn back (overlap ≥ 0.8, support)",
    params: ['picture', 'roofKind', 'roofPolygon', 'side', 'wallLeftX', 'wallRightX', 'groundY'],
    prompt: "SET_ROOF — a body's roof has the wrong form, ridge direction or heights (e.g. flat where the elevation draws a gable): targetId (the body's roof, roof plane or wall id from the MODEL ELEMENT INDEX), picture (a SOURCE elevation), roofKind (GABLE, HIP or FLAT), roofPolygon (the roof's outline in that picture: [[x,y],…], a triangle for a gable end, a band for a gable's slopes, a trapezoid for a hip seen along its ridge). If the picture has no registration with heights, also side, wallLeftX/wallRightX (that body's wall ends, or the whole house's with extent HOUSE) and groundY. A HIP is stated on an elevation ALONG its ridge (the one whose roof top is shorter than its eaves at both ends): a hip end alone does not say how long the ridge is. Where the roofs of two bodies MEET (the index lists roof planes and VALLEY or ABUTMENT edges), name the roof by one of ITS planes and state that one roof as the picture draws it: the analyzer solves the whole roof system again and computes the valleys itself — you never draw a valley, and a join that is wrong (a valley where the lower roof only meets a wall, or the reverse) is reported as a defect with the two roofs named.",
  },
  SET_OUTLINE: {
    op: 'SET_OUTLINE',
    family: 'OUTLINE',
    consumer: "commands/setProperty on the body's walls (start, end), their openings' offsets and finish regions, resizeFeature on its roof footprint, setProperty on its slabs' and rooms' polygons (massing/ops.ts bindSetOutline)",
    measure: "the walls at the proposed extent and at the model's, held against the source elevation (polygon gate); openings or regions left outside, a party line or a plane roof refuse the patch; the built extent within 1 cm",
    params: ['picture', 'wallLeftX', 'wallRightX'],
    prompt: "SET_OUTLINE — a body is longer or shorter along one side than the source elevation draws it: targetId (a wall of that body from the MODEL ELEMENT INDEX), picture (a SOURCE elevation of that side), wallLeftX and wallRightX (where that body's walls end in the picture).",
  },
  SET_ROOF_OVERHANG: {
    op: 'SET_ROOF_OVERHANG',
    family: 'ROOF_FORM',
    consumer: "commands/setProperty on the roof's overhang (the eaves and the verges stand that far past the walls)",
    measure: "the overhang each end of the drawn roof stands past the drawn walls at the elevation's registration (both ends, ≤ 1.0 m, within 0.4 m of each other); the walls at that registration on the side's walls; the roof's overhang set to their mean",
    params: ['picture', 'roofLeftX', 'roofRightX', 'wallLeftX', 'wallRightX'],
    prompt: "SET_ROOF_OVERHANG — the roof stands past the walls in the SOURCE elevation (eaves or verges) by a different amount than in the model: targetId (the roof id from the MODEL ELEMENT INDEX), picture (a SOURCE elevation), roofLeftX/roofRightX (the drawn roof's two ends) and wallLeftX/wallRightX (the walls' two outer corners under it)."
  },
  ADD_ROOF_WINDOW: {
    op: 'ADD_ROOF_WINDOW',
    family: 'ROOF_FEATURE',
    consumer: 'commands/cutRoofOpening (ROOFLIGHT) + placeRooflight on the pitched roof seen face-on from that side: the box placed up the slope by its height over the eaves and the roof\'s pitch (v3.54.18)',
    measure: 'the box against the ORIGINAL elevation on the roof\'s own band (source gate, a framed element on the covering); the roof opening and its light built on the named roof, nothing else changed',
    params: ['picture', 'box', 'eavesY', 'ridgeLineY'],
    prompt: 'ADD_ROOF_WINDOW — a roof window (a skylight in the plane of a slope, NOT a dormer) the source elevation draws on a roof slope seen face-on and the model lacks: picture, box (the window as drawn on the slope), eavesY and ridgeLineY (the rows of that roof\'s eaves line and ridge in the picture: the window is placed between them). targetId: the side.',
  },
  SET_LINING: {
    op: 'SET_LINING',
    family: 'FINISH',
    consumer: 'the lining of a balcony slab\'s underside (soffitMaterialId), a gable frame\'s inner faces (liningMaterialId), a flat roof\'s edge band underside (fascia.soffitMaterialId, a canopy) or one whole face of a wall (a finish region): the finish class\'s material, set on the element named by targetId',
    measure: 'the element carries the lining material and its compiled underside or inner faces are drawn in it; picture and box name where a perspective or a section shows it',
    params: ['picture', 'box', 'material', 'face'],
    prompt: 'SET_LINING — a surface the elevations cannot show and a perspective does: the underside of a balcony (its soffit), the inner faces of a gable frame (the recess it frames), the underside of a flat roof\'s edge band (a canopy over an entrance or a garage) or one face of a wall (the return of a recess, a panel beside a glazing), clad in another finish than the element\'s front: targetId (the balcony, the frame panel, the roof or the wall of the MODEL ELEMENT INDEX), face (a wall only: OUTER or INNER), material (LIGHT_RENDER, DARK_RENDER, TIMBER, BRICK), picture and box (where the picture shows it).',
  },
  SET_TERRACE: {
    op: 'SET_TERRACE',
    family: 'ELEMENT',
    consumer: 'the terrace named by targetId: its surface (DECK or PAVED), the size of the pieces its covering is laid with, and how far it stands out from the wall it lies against; the compiler lays the covering piece by piece (boards staggered, slabs in line) on the platform',
    measure: 'the terrace carries the surface and covering stated, and its depth from its host wall is the stated one (a rectangular terrace against one wall); picture and box name where the source shows it',
    params: ['picture', 'box', 'surface', 'pieceWidth', 'pieceLength', 'depth'],
    prompt: 'SET_TERRACE — a terrace of the MODEL ELEMENT INDEX as the source shows it: targetId (its id), picture and box (where it is shown), surface (DECK for timber or composite boards, PAVED for slabs or tiles), and only what the source gives: pieceWidth and pieceLength (one board or slab, in metres, from a printed dimension or a catalogue the page names), depth (how far the terrace stands out from the wall it lies against, in metres, from a printed dimension). Never a size you estimated from pixels.',
  },
  SET_ROOF_MODULE: {
    op: 'SET_ROOF_MODULE',
    family: 'ELEMENT',
    consumer: `the roof modules' catalogue (model/joinery.ts ROOF_ASSEMBLY_CATALOGUE: ${ROOF_MODULE_TYPES.join(', ')}): the module is set on the pitched roof named by targetId; the compiler then lays its rafters, trimmers at its roof openings, battens, verge flashings and ridge capping`,
    measure: 'the roof carries the module, with a verge flashing and a ridge capping exactly where stated, and the model validates; picture and box name where the source shows the roof',
    params: ['picture', 'box', 'roofModule', 'verge', 'ridge'],
    prompt: `SET_ROOF_MODULE — how a PITCHED roof of the MODEL ELEMENT INDEX is built and finished, as a picture shows it: targetId (the roof's id), picture and box (where the roof is shown), roofModule (${ROOF_MODULE_TYPES.join(' or ')}: rafters and battens under a covering of tiles), and only what the picture shows of its edges: verge (FLASHING when sheet metal covers the covering's ends along the gable, NONE when the covering simply stops), ridge (CAPPING or NONE). Never a size: the members' sizes are the catalogue's. Not for a flat roof.`,
  },
  ADD_PERGOLA: {
    op: 'ADD_PERGOLA',
    family: 'ELEMENT',
    consumer: 'commands/createColumn + createBeam + createAssembly (PERGOLA): posts on its outer edge, a beam over them, a ledger on the wall it stands against and the beams between, as one open pergola assembly of linear solids',
    measure: 'the plan rectangle from two registered elevations at right angles (its run along one side, its depth on the adjacent side), against an exterior wall at its inner edge and outside the house; the assembly and every member built and validated',
    params: ['picture', 'box', 'depthPicture', 'depthBox', 'material', 'posts'],
    prompt: 'ADD_PERGOLA — an open frame of posts and beams (a pergola, timber or steel, over a terrace) the source shows in front of a wall and the model lacks: picture and box (a SOURCE elevation that shows it face-on: x0..x1 its outer ends along that side, y0 the top of its beams, y1 the ground under its posts), depthPicture and depthBox (the elevation of an ADJACENT side, where it is seen end-on: x0..x1 how far it stands out from the house), material (TIMBER, DARK_RENDER or LIGHT_RENDER: what its members are), posts (how many posts the face-on picture shows, when they can be counted). A post that holds up a roof corner over a recess is the same frame. Never a size in metres: the two boxes are the measure.',
  },
  ADD_SLAT_SCREEN: {
    op: 'ADD_SLAT_SCREEN',
    family: 'ELEMENT',
    consumer: 'commands/createColumn (one upright member per slat, restated DECORATIVE; posts at its ends when drawn) + createAssembly (FACADE): a screen of vertical slats standing free beside the house (H6)',
    measure: "its run and height from the face-on elevation, where across it stands from the adjacent side's elevation (in the face line of a parallel wall that place takes in); outside the house, within 3 m of a wall; every slat built",
    params: ['picture', 'box', 'depthPicture', 'depthBox', 'material', 'slats', 'posts'],
    prompt: 'ADD_SLAT_SCREEN — a screen of UPRIGHT slats with gaps between them (louvres, a slatted fence or wall, timber or metal) standing free beside the house — closing the side of an entrance recess, screening a terrace — that the model lacks: picture and box (a SOURCE elevation that shows it face-on: x0..x1 its ends along that side, y0 the slats\' top, y1 their foot), depthPicture and depthBox (the elevation of an ADJACENT side, where it is seen end-on: x0..x1 where across it stands), material (TIMBER, DARK_RENDER or LIGHT_RENDER), slats (how many slats the face-on picture shows, when they can be counted), posts (0, 1 or 2: thicker posts at its ends, when drawn). Not a pergola: a pergola has beams overhead. Not cladding: boards laid ON a wall are a finish. Never a size in metres: the two boxes are the measure.',
  },
  ADD_GABLE_FRAME: {
    op: 'ADD_GABLE_FRAME',
    family: 'ELEMENT',
    consumer: "commands/createWallPanel (GABLE_FRAME): one plate in front of the gable's outermost wall face — its legs to the ground and its band along the rakes, its top along the roof's pitch from the drawn apex (H6)",
    measure: "the frame's outer outline and what it frames on the face-on elevation (legs and band 0.08–1.5 m, the apex within 0.6 m of the roof's ridge, the legs to the ground); its depth read end-on when an adjacent elevation shows it, else named a display assumption; one frame per gable",
    params: ['picture', 'box', 'innerBox', 'depthPicture', 'depthBox', 'material'],
    prompt: "ADD_GABLE_FRAME — a thick FRAME edging a gable end (its two legs standing down to the ground and a band along both rakes to the apex, standing proud of the gable wall, the gable's field set inside it) that the model lacks: targetId (the pitched roof's id from the MODEL ELEMENT INDEX), picture (the SOURCE elevation that shows that gable face-on), box (the frame's OUTER outline: x0..x1 the outer edges of its two legs, y0 the top of its apex, y1 the foot of its legs), innerBox (what it frames: x0..x1 the INNER edges of the legs, y0 the band's inner apex, y1 the foot again), depthPicture and depthBox (optional: an ADJACENT side's elevation where the frame's leg is seen end-on: x0..x1 from the wall's face to the frame's front), material (DARK_RENDER, LIGHT_RENDER or TIMBER: the frame's own finish). A leg standing free beside a recess (a post under the roof's corner) is the frame's leg. Not a verge board or a flashing (those are the roof's): a frame has legs. Never a size in metres.",
  },
  // Stage R (registry 1.14.0): how two roofs meet, stated — not inferred — by a reader that sees it
  SET_ROOF_JOIN: {
    op: 'SET_ROOF_JOIN',
    family: 'ROOF_FORM',
    consumer: 'correct/roof-join-op.ts bindSetRoofJoin → model/roof-join.ts: VALLEY joins the wing’s gable of planes into the other gable as ONE roof (the roof-system solver lays the valleys and cuts the slope under the wing; a ridge stated LEVEL takes the other ridge’s height by its eaves and span); STOP keeps the two apart through every later delivery (a NOTE constraint the delivered rule honours)',
    measure: 'VALLEY: the two are one roof (a ROOF assembly under the other roof’s id) with at least two valleys along the wing’s planes; STOP: the statement is held and the wing’s roof is not joined; picture and box name where the source shows the junction',
    params: ['picture', 'box', 'joinTo', 'meets', 'ridgeAt'],
    prompt: "SET_ROOF_JOIN — how a wing's pitched roof MEETS another roof, as a picture shows it (a perspective or an elevation): targetId (one of the wing roof's planes, or its roof, from the MODEL ELEMENT INDEX), joinTo (the roof it meets: a roof or one of its planes), meets (VALLEY when the wing's slopes run into the other roof's slope along two valleys and the two are one roof — a T or L junction; STOP when the wing's roof ends against a wall rising above it, with no valley), ridgeAt (LEVEL when the wing's ridge meets the other ridge at the same height, BELOW when it dies into the other slope under that ridge), picture and box (where the junction is shown). Never a height or a length: the analyzer computes where the valleys run.",
  },
  // Stage H7 (registry 1.16.0): a dormer stated on ANY model (a body built from a read as well as LOCAL's), as one insert of
  // the one roof — its hole in the slope, its front wall and cheeks, its own small roof
  ADD_DORMER: {
    op: 'ADD_DORMER',
    family: 'ROOF_FEATURE',
    consumer: "correct/execute.ts bindAddDormer → model/roof-join.ts restateLegacyGable (a legacy gable becomes its two planes, one roof) + commands/createDormer (model/dormer.ts layoutDormer): the hole cut in the host slope, the front wall, two cheeks and the dormer's own roof planes dying into the slope along valleys, held by the one roof (its dormerIds); the roof module trims its rafters round the hole",
    measure: "the box on the source elevation of the side the dormer faces, through that elevation's registration: its run along the side and its own eaves and apex heights; the host slope falling towards that side under it; the model's dormer rule (front level across the slope, hole inside the slope, own pitch 12–70°, ridge under the host's); the dormer, its cut and its planes built and validated",
    params: ['picture', 'box', 'dormerType', 'front', 'glazed', 'eavesY', 'ridgeLineY'],
    prompt: 'ADD_DORMER — a DORMER the source shows on a pitched roof and the model lacks: a small roof standing out of a slope with its own front wall and cheeks — a gable dormer, a wall dormer over an entrance whose front continues the facade (the Polish "jaskółka", "lukarna", "facjata"), a shed or a flat dormer. NOT a roof window lying in the plane of the slope (ADD_ROOF_WINDOW), NOT a wing with its own walls down to the ground (a body). One proposal per dormer: targetId (the roof, or one of its planes, from the MODEL ELEMENT INDEX), picture (the SOURCE elevation of the side the dormer FACES, where its front is seen face-on), box (x0..x1 the outer faces of its two cheeks; y0 the top of its own roof — a gable dormer\'s apex, a shed or flat dormer\'s highest roof edge; y1 its OWN EAVES, where its own roof begins — the lower ends of a gable dormer\'s sloping edges, the front edge of a shed or flat dormer\'s roof; never its window sill, never the main roof\'s eaves), dormerType (GABLE, SHED or FLAT), front (FLUSH when its front wall continues the facade below it, SET_BACK when roof covering is seen below its front wall), glazed (whether its front holds a window or a door), eavesY and ridgeLineY (the rows of the MAIN roof\'s eaves line and ridge in that picture: the dormer is placed between them). Never a size in metres: the box against the roof\'s own rows is the measure.',
  },
  SET_MODULE: {
    op: 'SET_MODULE',
    family: 'OPENING',
    consumer: `the joinery module catalogue ${MODULE_CATALOG_VERSION} (model/modules.ts): the module is set on the window, door or rooflight named by targetId, checked against its host and its panes; the compiler then builds its sashes, leaves, sections and their motion`,
    measure: 'the module validates on its element (host, one sash per pane) and the compiled element carries the motion the module states; picture and box name where the source shows it',
    params: ['picture', 'box', 'module', 'sashes', 'hinge', 'rooflight', 'sections', 'mullions', 'transoms', 'leafGlazing', 'leafMaterial'],
    prompt: `SET_MODULE — what a window, door or rooflight of the MODEL ELEMENT INDEX IS, as the source shows it (sash lines, handles, the track of a sliding door, a sectional door's grooves): targetId (its id), picture and box (where the source shows it), module (one of the catalogue below), and only what the source shows: sashes (one per pane from the opening's near edge: ${SASH_OPERATIONS.join(', ')}), hinge (LEFT or RIGHT, of a side-hung sash), rooflight (${ROOFLIGHT_OPERATIONS.join(' or ')}), sections, mullions (where the vertical bars stand, each a fraction of the opening's width from its near edge, as drawn), transoms (a horizontal bar in a pane: pane index and its height in metres above the sill, from a printed or drawn dimension — a balcony door under a fixed light, a gable's triangular glazing), leafGlazing (a door's leaf: NONE, FULL, or STRIP — a narrow light inside the leaf, not beside it), leafMaterial (a door's leaf that is not glass, as the picture shows it: DARK_RENDER for a dark or anthracite leaf, LIGHT_RENDER for a light one, TIMBER for a timber one). Sizes are the opening's: never state one otherwise. A pane with no sash drawn is FIXED. Catalogue: ${MODULE_TYPES.map((t) => `${t} (${MODULE_CATALOG[t].description}; the analyzer builds ${MODULE_CATALOG[t].builds})`).join('; ')}.`,
  },
}

/**
 * Stage H8 (registry 1.17.0): the analyzer's own WALL operations — walls and the doors in them placed from stated
 * geometry in the model's frame (metres), made from the reconciled numeric plan read (origin PLAN). Declared here with
 * their consumers and measures; never offered to a reviewer (who places by pixels), so not in PATCH_OPERATIONS.
 */
export const PLAN_WALL_CAPABILITIES = {
  ADD_WALL: { consumer: 'correct/walls.ts bindAddWall → commands/createWall (face line from the stated centre line; each end snapped to the wall it runs into: T inside it, CORNER at its end, else BUTT, else stopped at its face) with the height of its storey (under the floor above, or the roof\'s underside on a top storey, or the interior convention)', measure: 'the wall built and validated with the junctions the model resolves; exterior joint errors not increased; nothing else changed' },
  UPDATE_WALL: { consumer: 'correct/walls.ts bindUpdateWall → removeFeature + createWall under the same id + cutOpening of its openings at their place in the plan', measure: 'the wall restated; every opening still inside it; a wall with filled openings is refused (not in this version)' },
  REMOVE_WALL: { consumer: 'correct/walls.ts bindRemoveWall → removeFeature (cascade: openings, fills, junctions)', measure: 'the wall is gone with its openings; nothing else changed' },
  ADD_DOOR: { consumer: 'correct/walls.ts bindAddDoor → commands/cutOpening (the wall compiler cuts the hole) + placeDoor (an interior leaf) on the wall that stands, the offset from the stated centre projected on that wall', measure: 'the opening inside its wall (ends kept clear), overlapping no other; built and cut by the compiler' },
} as const

export const isPatchOperation = (op: string): op is PatchOperation => (PATCH_OPERATIONS as readonly string[]).includes(op)

/** The reviewer prompt's list of operations, generated from the registry: what is offered is what is executable. */
/** v3.60.0: the operations by which an element is DESCRIBED (what it is, not where or how large): the description pass offers these only. */
/**
 * Not SET_FINISH: the first live descriptions stated two finish zones of a side whose elevation reading (the sketch
 * channel) had laid three, and as a reviewer's finishes they replaced them — the side lost its timber and the next look
 * disagreed with all three. A side's finish zones are one reading of one elevation; the description does not restate it.
 */
export const DESCRIBE_OPERATIONS = ['SET_MODULE', 'SET_ROOF_MODULE', 'SET_TERRACE', 'SET_LINING', 'ADD_PERGOLA', 'ADD_SLAT_SCREEN', 'ADD_GABLE_FRAME', 'SET_ROOF_JOIN', 'ADD_DORMER'] as const satisfies readonly PatchOperation[]
/** The prompt lines of some operations only (the description pass), generated from the same declarations. */
export function operationsPrompt(ops: readonly PatchOperation[]): string {
  return ops.map((op) => `- ${CAPABILITIES[op].prompt}`).join('\n')
}

export function capabilityPrompt(): string {
  return [
    `Operations you may propose (registry ${CORRECTION_REGISTRY_VERSION}; each is executed by the analyzer on the model that stands and measured against the source before it is kept):`,
    ...PATCH_OPERATIONS.map((op) => `- ${CAPABILITIES[op].prompt}`),
    `Any other difference (${UNSUPPORTED_FAMILIES.join(', ')}; ROOF_FORM and OUTLINE_REGION here mean what SET_ROOF and SET_OUTLINE cannot do: a hip or curved roof, a non-rectangular body, a third body) is a defect you report in defects with operation UNSUPPORTED: the analyzer cannot change it in this version, and saying so is the right answer.`,
    'Every coordinate is in the pixels of the picture you name (x to the right, y down); never a size in metres you computed. Independent changes get no group; changes that only make sense together (a view and the openings placed through it, a wall and its openings) share one group string and are kept or undone together.',
  ].join('\n')
}

const REGION = { type: 'object', properties: { x0: { type: 'number' }, y0: { type: 'number' }, x1: { type: 'number' }, y1: { type: 'number' } }, required: ['x0', 'y0', 'x1', 'y1'], additionalProperties: false } as const

/** The `patch` of a proposal: the union of every operation's fields, each optional; the validator reads per operation. */
export const PATCH_SCHEMA = {
  type: 'object',
  properties: {
    picture: { type: 'integer' },
    box: REGION,
    kind: { type: 'string', enum: [...OPENING_PATCH_KINDS] },
    headLeftY: { type: 'number' },
    headRightY: { type: 'number' },
    side: { type: 'string', enum: ['FRONT', 'RIGHT', 'REAR', 'LEFT'] },
    mirrored: { type: 'boolean' },
    wallLeftX: { type: 'number' },
    extent: { type: 'string', enum: ['BODY', 'HOUSE'], description: 'SET_ROOF: whether wallLeftX/wallRightX are that body\'s wall ends (BODY, the default) or the whole house\'s on that side (HOUSE)' },
    wallRightX: { type: 'number' },
    groundY: { type: 'number' },
    eavesY: { type: 'number' },
    ridgeLineY: { type: 'number', description: "ADD_DORMER, ADD_ROOF_WINDOW: the row of the main roof's ridge in the picture, with eavesY the row of its eaves line — the roof element is placed between them when the picture has no height datum of its own" },
    depthPicture: { type: 'integer' },
    depthBox: REGION,
    posts: { type: 'integer', description: 'ADD_PERGOLA: how many posts the face-on picture shows' },
    property: { type: 'string', enum: [...PARAMETER_PROPERTIES] },
    value: { type: 'number' },
    unit: { type: 'string', enum: [...PATCH_UNITS] },
    literal: { type: 'string' },
    sourcePicture: { type: 'integer' },
    host: { type: 'string' },
    material: { type: 'string', enum: [...FINISH_CLASSES] },
    roofKind: { type: 'string', enum: ['GABLE', 'HIP', 'FLAT'] },
    roofLeftX: { type: 'number' },
    roofRightX: { type: 'number' },
    roofPolygon: { type: 'array', items: { type: 'array', items: { type: 'number' } } },
    module: { type: 'string', enum: [...MODULE_TYPES], description: 'SET_MODULE: the catalogue module the element is' },
    sashes: { type: 'array', items: { type: 'string', enum: [...SASH_OPERATIONS] }, description: 'SET_MODULE: one per pane, from the opening\'s near edge' },
    hinge: { type: 'string', enum: ['LEFT', 'RIGHT'] },
    rooflight: { type: 'string', enum: [...ROOFLIGHT_OPERATIONS] },
    sections: { type: 'integer' },
    mullions: { type: 'array', items: { type: 'number' }, description: 'SET_MODULE: fractions of the opening width from its near edge' },
    transoms: { type: 'array', items: { type: 'object', properties: { pane: { type: 'integer' }, height: { type: 'number' } }, required: ['pane', 'height'], additionalProperties: false } },
    leafGlazing: { type: 'string', enum: ['NONE', 'FULL', 'STRIP'] },
    leafMaterial: { type: 'string', enum: [...FINISH_CLASSES], description: "SET_MODULE: what a door's leaf is made of when it is not glass" },
    innerBox: REGION,
    slats: { type: 'integer', description: 'ADD_SLAT_SCREEN: how many slats the face-on picture shows' },
    surface: { type: 'string', enum: ['DECK', 'PAVED'], description: 'SET_TERRACE: boards or slabs' },
    roofModule: { type: 'string', enum: [...ROOF_MODULE_TYPES], description: 'SET_ROOF_MODULE: the roof module of the catalogue' },
    verge: { type: 'string', enum: ['FLASHING', 'NONE'], description: 'SET_ROOF_MODULE: sheet metal over the covering\'s ends along the gable, or none' },
    ridge: { type: 'string', enum: ['CAPPING', 'NONE'], description: 'SET_ROOF_MODULE: a capping over the ridge, or none' },
    face: { type: 'string', enum: ['OUTER', 'INNER'], description: 'SET_LINING on a wall: which of its faces' },
    pieceWidth: { type: 'number', description: 'SET_TERRACE: one board or slab across, metres' },
    pieceLength: { type: 'number', description: 'SET_TERRACE: one board or slab along, metres' },
    depth: { type: 'number', description: 'SET_TERRACE: out from the host wall, metres, from a printed dimension' },
    alignTo: { type: 'array', items: { type: 'string' }, description: 'SET_FINISH: ids of index elements (an OPENING, a BALCONY) whose line an edge of this finish follows; the analyzer puts the edge on the element\'s own line' },
    absorbs: { type: 'array', items: { type: 'string' }, description: 'UPDATE_OPENING: ids of other index openings on the same wall that the new shape covers (two openings of the model that are one in the source); they are removed in the same transaction' },
    joinTo: { type: 'string', description: 'SET_ROOF_JOIN: the roof (or one of its planes) the wing’s roof meets' },
    meets: { type: 'string', enum: ['VALLEY', 'STOP'], description: 'SET_ROOF_JOIN: valleys (one roof) or the wing’s roof stops against the other' },
    ridgeAt: { type: 'string', enum: ['LEVEL', 'BELOW'], description: 'SET_ROOF_JOIN: the wing’s ridge level with the other ridge, or below it' },
    dormerType: { type: 'string', enum: ['GABLE', 'SHED', 'FLAT', 'EYEBROW'], description: "ADD_DORMER: the dormer's own roof" },
    front: { type: 'string', enum: ['FLUSH', 'SET_BACK'], description: 'ADD_DORMER: its front wall continues the facade below (FLUSH) or stands on the slope behind roof covering (SET_BACK)' },
    glazed: { type: 'boolean', description: 'ADD_DORMER: its front holds a window or a door' },
  },
  additionalProperties: false,
} as const

export const DEFECT_SEVERITIES = ['KEY', 'MAJOR', 'MINOR'] as const
export type DefectSeverity = (typeof DEFECT_SEVERITIES)[number]
export const DEFECT_SCOPES = ['FRONT', 'RIGHT', 'REAR', 'LEFT', 'ROOF', 'INTERIOR', 'WHOLE'] as const

/** A defect as the reviewer reports it: every difference gets one, whether or not an operation can correct it. */
export const DEFECT_SCHEMA = {
  type: 'object',
  properties: {
    id: { type: 'string' },
    about: { type: 'string' },
    scope: { type: 'string', enum: [...DEFECT_SCOPES] },
    severity: { type: 'string', enum: [...DEFECT_SEVERITIES] },
    certainty: { type: 'string', enum: ['CERTAIN', 'LIKELY', 'UNSURE'] },
    operation: { type: 'string', enum: [...PATCH_OPERATIONS, 'UNSUPPORTED'] },
    family: { type: 'string', enum: [...UNSUPPORTED_FAMILIES, 'NONE'] },
    continues: { type: 'string', description: 'the id of an open defect listed from an earlier look that this one restates (e.g. "L1:D2")' },
    targetId: { type: 'string', description: 'the id of the MODEL ELEMENT INDEX element this defect is about; empty when no listed element is' },
    blocker: { type: 'string', enum: [...DEFECT_BLOCKERS], description: 'why no proposal is given for a difference a listed operation corrects: AMBIGUOUS_TARGET (two or more listed elements could be it), NO_LISTED_ELEMENT (the index lists none there), NEEDS_EVIDENCE (the pictures do not show it clearly enough); NONE otherwise' },
  },
  required: ['id', 'about', 'scope', 'severity', 'certainty', 'operation'],
  additionalProperties: false,
} as const

export type PatchFields = {
  /** v3.55.2 SET_MODULE (registry 1.7.0): the catalogue module and what the source shows of it. */
  module?: (typeof MODULE_TYPES)[number]
  sashes?: Array<(typeof SASH_OPERATIONS)[number]>
  hinge?: 'LEFT' | 'RIGHT'
  rooflight?: (typeof ROOFLIGHT_OPERATIONS)[number]
  sections?: number
  mullions?: number[]
  transoms?: Array<{ pane: number; height: number }>
  leafGlazing?: 'NONE' | 'FULL' | 'STRIP'
  /** H6 SET_MODULE (registry 1.14.0): what a door's leaf is made of, as the picture shows it. */
  leafMaterial?: FinishClass
  /** H6 ADD_GABLE_FRAME (registry 1.14.0): what the frame frames, in the face-on picture's pixels. */
  innerBox?: { x0: number; y0: number; x1: number; y1: number }
  /** H6 ADD_SLAT_SCREEN (registry 1.14.0): the slats the face-on picture shows. */
  slats?: number
  /** v3.55.5 SET_LINING on a wall (registry 1.10.0). */
  face?: 'OUTER' | 'INNER'
  /** v3.60.0 SET_ROOF_MODULE (registry 1.12.0): the roof's module and which of its edges are finished. */
  roofModule?: (typeof ROOF_MODULE_TYPES)[number]
  verge?: 'FLASHING' | 'NONE'
  ridge?: 'CAPPING' | 'NONE'
  /** H5 ADD_PERGOLA (registry 1.13.0): the posts the face-on picture shows. */
  posts?: number
  /** Stage R SET_ROOF_JOIN (registry 1.14.0): the roof the wing's roof meets, how, and where its ridge stands. */
  joinTo?: string
  meets?: 'VALLEY' | 'STOP'
  ridgeAt?: 'LEVEL' | 'BELOW'
  /** Stage H7 ADD_DORMER (registry 1.16.0): the dormer's own roof, where its front stands, whether it is glazed. */
  dormerType?: 'GABLE' | 'SHED' | 'FLAT' | 'EYEBROW'
  front?: 'FLUSH' | 'SET_BACK'
  glazed?: boolean
  /** Stage H7 ADD_DORMER from the structure read (analyzer-made, never offered to a reviewer): its span on the side and its eaves and ridge as shares of the main rise. */
  dormerShares?: { from: number; to: number; eave: number; ridge: number }
  /** H5 ADD_PERGOLA from the elevation reader's pairing (analyzer-made, not offered to a reviewer): the depth's frame. */
  depthFrameId?: string
  /** v3.55.4 SET_TERRACE (registry 1.9.0). */
  surface?: 'DECK' | 'PAVED'
  pieceWidth?: number
  pieceLength?: number
  depth?: number
  /** v3.54.18: SET_FINISH from a typed reading — the zone's own outline in the frame's pixels (analyzer-made; the reviewer states a box). */
  outline?: Array<[number, number]>
  /**
   * v3.58.0 SET_FINISH (registry 1.11.0) — a RELATION, not a measurement: the model elements (an opening, a balcony) whose
   * line an edge of this finish follows. Kept in the model as ALIGN constraints (`FINISH_EDGE_PROPERTY`) between each region
   * the finish makes and the element; the delivery rules then put the edge on the element's own line (`tidyFinishRegions`).
   */
  alignTo?: string[]
  /** v3.54.17 R3: UPDATE_OPENING — openings of the same wall the new shape covers (the source's one opening is several in the model). */
  absorbs?: string[]
  /**
   * v3.54.18 — facade adoption (analyzer-made; honoured only for a SKETCH proposal on a frame the run adopted): the reading
   * of this elevation is supported by the picture on most of its openings and refuted on none, so where the picture does
   * not decide ONE element it follows the reading. Such an element is applied but never marked source-verified.
   */
  adopt?: true
  /** With `adopt` on a REMOVE: what in the reading explains the picture's edges where the model's opening stands (a finish-zone boundary it draws there). */
  explained?: string
  /** v3.54.18: ADD/UPDATE_OPENING from a typed reading — model openings of the same wall the new shape overlaps and the reading
   * does not draw. Two openings cannot stand on one stretch of wall: one the picture does not itself support gives way in the
   * same transaction; one the picture supports apart from the new shape refuses the proposal (analyzer-made, never the reviewer's). */
  displaces?: string[]
  /** v3.54.17 R3: SET_OUTLINE from a printed overall dimension of a registered plan (analyzer-made from the metric read). */
  printed?: { valueM: number; literal: string; planFrameId: string; from: [number, number]; to: [number, number]; sourceByteHash: string }
  /** v3.54.18: SET_ROOF from a typed reading — the row where the drawn walls end at the body's outer corners (the eaves at the wall). */
  wallTopY?: number
  /** v3.54.17 R3: SET_ROOF_OVERHANG — the drawn roof's two ends, in the picture's pixels. */
  roofLeftX?: number
  roofRightX?: number
  /** v3.54.17 R2: SET_ROOF — the wall ends are the body's (BODY) or the whole house's on that side (HOUSE). */
  extent?: 'BODY' | 'HOUSE'
  picture?: number
  box?: { x0: number; y0: number; x1: number; y1: number }
  kind?: OpeningPatchKind
  headLeftY?: number
  headRightY?: number
  side?: 'FRONT' | 'RIGHT' | 'REAR' | 'LEFT'
  mirrored?: boolean
  wallLeftX?: number
  wallRightX?: number
  groundY?: number
  eavesY?: number
  /** Stage H7 (registry 1.16.0): ADD_DORMER and ADD_ROOF_WINDOW — the main roof's ridge row (with eavesY its eaves row), the roof's own height anchor. */
  ridgeLineY?: number
  depthPicture?: number
  depthBox?: { x0: number; y0: number; x1: number; y1: number }
  property?: ParameterProperty
  value?: number
  unit?: (typeof PATCH_UNITS)[number]
  literal?: string
  sourcePicture?: number
  host?: string
  material?: FinishClass
  roofKind?: 'GABLE' | 'HIP' | 'FLAT'
  roofPolygon?: Array<[number, number]>
}

export type ReviewDefect = { id: string; about: string; scope: (typeof DEFECT_SCOPES)[number]; severity: DefectSeverity; certainty: 'CERTAIN' | 'LIKELY' | 'UNSURE'; operation: PatchOperation | 'UNSUPPORTED'; family?: (typeof UNSUPPORTED_FAMILIES)[number] | 'NONE'; continues?: string; /** v3.54.17 R2 (registry 1.2.0): the indexed element it is about, and why no proposal was given. */ targetId?: string; blocker?: (typeof DEFECT_BLOCKERS)[number] }
