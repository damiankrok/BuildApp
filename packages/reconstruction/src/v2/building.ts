/**
 * BuildingV2 — what the v2 passes solved, before it is written as commands.
 *
 * Everything in the v2 world frame (MODEL_FRAME: front outer plane z = 0).
 * The emitter turns this into a DSL program and records which solved feature
 * each command came from; nothing here is geometry yet.
 */
import type { RecessTopology } from './recesses.js'
import type { InteriorReading } from './interior.js'
import type { StairTopologyHypothesis } from './stair-topology.js'
import type { OpeningV2 } from './openings-v2.js'
import type { AttachedRoofReading, ChimneyReading, RooflightReading } from './roof-details.js'
import type { FacadeMember, FacadeAssemblyHypothesis } from './facade.js'
import type { ProvenanceStatus } from './graph.js'
import type { AttachedGableLayout, AttachedRoofForm } from './attached-roof-form.js'
import type { PlaneRoofLayout, RoofEnd } from './plane-roof.js'
import type { PartyWallV2 } from './party-wall.js'
import type { SlabVoid } from './slab-void.js'

export type LevelV2 = { index: number; id: string; elevation: number; height: number; wallTop: number; featureId: string }

export type MassV2 = {
  id: string
  role: 'MAIN' | 'ATTACHED'
  x0: number
  z0: number
  x1: number
  z1: number
  storeys: number[]
  featureId: string
  /** The 03R mass id this came from. */
  sourceMassId: string
  /** 005Q (N1): the outer faces this body leaves unresolved — it was cut on those walls' inner faces. */
  outerFacesOpen?: string[]
  /**
   * 005L: a storey whose own walls stand on only part of this body — the footprint its plan's walled region stands on
   * — given apart. A storey not listed here stands on the whole body. The body's rectangle is its lowest storey's.
   */
  storeyRects?: Array<{ storey: number; x0: number; z0: number; x1: number; z1: number }>
  /**
   * 005L: a separate piece of one storey's footprint over another body (`sourceMassId`), standing on that body's floor:
   * it has walls of its own on that storey and no slab — its floor is the body's, the ceiling of the storey below.
   */
  pieceOf?: string
  /**
   * N7-P2R: the side this body shares with another, where the plan draws one wall for both (`thin-body.ts`): the body
   * is built with its other three walls, the other body's wall closing it. Set only for a body too narrow for a wall of
   * its own there.
   */
  openSide?: 'FRONT' | 'EAST' | 'REAR' | 'WEST'
  /** N7-P2R: the thickness the plan draws this body's walls at, where it is not the house's (`thin-body.ts`). */
  wallThicknessM?: number
}

/** The rectangle a body's walls enclose on one storey: its own footprint there, or the body's (005L). */
export const rectAt = (m: Pick<MassV2, 'x0' | 'z0' | 'x1' | 'z1' | 'storeyRects'>, storey: number): { x0: number; z0: number; x1: number; z1: number } => {
  const own = m.storeyRects?.find((r) => r.storey === storey)
  return own ? { x0: own.x0, z0: own.z0, x1: own.x1, z1: own.z1 } : { x0: m.x0, z0: m.z0, x1: m.x1, z1: m.z1 }
}

export type MainRoofV2 = {
  massId: string
  kind: 'GABLE'
  pitchDeg: number
  ridgeAxis: 'X' | 'Z'
  ridgeAt: number
  eaveY: number
  ridgeY: number
  /** The footprint the roof covers, zones included when the side views show it. */
  footprint: { x0: number; z0: number; x1: number; z1: number }
  coversZones: boolean
  coversZonesWhy: string
  buildUpVerticalM: number
  thicknessM: number
  authority: string
  featureId: string
  provenance: ProvenanceStatus
  /** 005Y: the eaves projection a section across the ridge draws, one value for every edge; absent when none was read. */
  eaves?: { overhangM: number; provenance: ProvenanceStatus; why: string }
  /** 005Y: what stands at each end of the ridge as the eaves-side elevations draw it; absent when they do not agree. */
  ends?: { min: RoofEnd; max: RoofEnd; why: string }
}

/**
 * 005X-N1: a pitched roof over one body as its own planes — two slopes and, at each end of the ridge, a gable or a hip
 * (`planeRoofLayout`). It stands in for the main gable or a pitched attached roof where a body's ends are not both
 * gables; a body carries at most one roof of any kind.
 */
export type PlaneRoofV2 = {
  massId: string
  /** v3.53.4: other bodies that stand under this roof and have none of their own; their walls die into its planes too. */
  coversMassIds?: string[]
  ridgeAxis: 'X' | 'Z'
  pitchDeg: number
  eaveY: number
  ridgeY: number
  ends: { min: RoofEnd; max: RoofEnd }
  thicknessM: number
  layout: PlaneRoofLayout
  featureId: string
  provenance: ProvenanceStatus
  why: string
}

export type AttachedRoofV2 = {
  massId: string
  reading?: AttachedRoofReading
  slabTopY: number
  slabSoffitY: number
  parapetTopY?: number
  footprint: { x0: number; z0: number; x1: number; z1: number }
  /** True when the roof projects over the zone in front of the body (a portal head). */
  projectsOverZone: boolean
  featureId: string
  provenance: ProvenanceStatus
}

/**
 * A pitched roof over an attached body, read off the elevations
 * (`attached-roof-form.ts`): its form, its pitch and the planes it is built
 * of, including where they die into the main roof.
 */
export type PitchedAttachedRoofV2 = {
  massId: string
  kind: 'GABLE'
  ridgeAxis: 'X' | 'Z'
  pitchDeg: number
  pitchSource: 'STATED' | 'MEASURED'
  /** Top surface at the eave line, and at the ridge. */
  eaveY: number
  ridgeY: number
  thicknessM: number
  footprint: { x0: number; z0: number; x1: number; z1: number }
  layout: AttachedGableLayout
  form: Extract<AttachedRoofForm, { kind: 'GABLE' }>
  /** 005X-N1: the roof plane its valleys die into, where the main roof is a plane roof rather than `roof-main`. */
  joinRoofId?: string
  featureId: string
  provenance: ProvenanceStatus
}

/**
 * How one end of a slab or member terminates: FREE (a drop, guarded if the
 * slab is), WALL (against a wall face that stands beside it), CARRIES (the
 * slab runs under a wall standing on it), MEETS (end to end with the next
 * member of its assembly).
 */
export type EndCondition = {
  kind: 'FREE' | 'WALL' | 'CARRIES' | 'MEETS'
  at: number
  againstId?: string
  why: string
  /** The balustrade along the slab turns here, back to the wall: a free end at which the plan draws it turning. */
  turns?: boolean
}

export type BalconyV2 = {
  id: string
  kind: 'BALCONY' | 'TERRACE'
  storeyIndex: number
  x0: number
  z0: number
  x1: number
  z1: number
  topY: number
  thicknessM: number
  fascia?: FacadeMember
  /** The two ends along the facade, low then high, after the assembly closure. */
  ends?: [EndCondition, EndCondition]
  /** The facade whose zone the slab stands in. */
  side?: 'FRONT' | 'REAR' | 'WEST' | 'EAST'
  /** 005Y-N7 (C): a slab standing proud of its face (no recess): the recess closure does not apply to it. */
  projecting?: true
  featureId: string
  provenance: ProvenanceStatus
  why: string
}
export type RailingV2 = {
  id: string
  storeyIndex: number
  start: { x: number; z: number }
  end: { x: number; z: number }
  /** A railing that turns: its plan polyline from start to end, one post per vertex. */
  path?: Array<{ x: number; z: number }>
  /** The slab it guards. */
  hostId?: string
  baseY: number
  heightM: number
  featureId: string
  provenance: ProvenanceStatus
  why: string
}
export type ReturnWallV2 = {
  id: string
  side: 'FRONT' | 'REAR' | 'WEST' | 'EAST'
  storeyIndex: number
  start: { x: number; z: number }
  end: { x: number; z: number }
  thicknessM: number
  /** The interval along the facade the return's material occupies. */
  alongInterval: [number, number]
  recessId: string
  featureId: string
  provenance: ProvenanceStatus
  why: string
}
export type PortalHeadV2 = { id: string; massId: string; x0: number; x1: number; z0: number; z1: number; y0: number; y1: number; continuesFromId?: string; featureId: string; provenance: ProvenanceStatus; why: string }
/** B2: a gable end on any side — FRONT/REAR where the ridge runs along z, WEST/EAST where it runs along x. */
export type VergeV2 = { id: string; side: 'FRONT' | 'REAR' | 'WEST' | 'EAST'; planeAt: number; member: FacadeMember; depthM: number; depthProvenance?: ProvenanceStatus; depthWhy?: string; featureId: string; provenance: ProvenanceStatus }

/**
 * A terrace: an exterior floor at the ground storey, first-class rather than
 * a balcony of kind TERRACE. Its polygon is the recess floor it continues,
 * plus the outlined platform beyond the mouth where the plan draws one.
 */
export type TerraceV2 = {
  id: string
  storeyIndex: number
  side: 'FRONT' | 'REAR' | 'WEST' | 'EAST'
  polygon: Array<{ x: number; z: number }>
  topY: number
  thicknessM: number
  surface: 'PAVED' | 'DECK' | 'UNKNOWN'
  edge: 'PLINTH' | 'FLUSH'
  /** The masses whose facade the terrace lies against. */
  massIds: string[]
  /** The platform beyond the mouth, when the plan outlines one. */
  extension?: { from: number; to: number; reach: number; frameId: string; why: string }
  featureId: string
  provenance: ProvenanceStatus
  why: string
}

/** A broad tone read for one body's walls on the registered renders. */
/** `storeyIndex` absent: the ground storey's reading; present: that upper storey's own reading. */
export type MassToneV2 = {
  /** Independent, approximate readings for visible faces. The aggregate remains the fallback for hidden faces. */
  faces?: Partial<Record<'FRONT' | 'EAST' | 'REAR' | 'WEST', { tone: string; share: number; samples: number }>>
  massId: string; storeyIndex?: number; tone: string; share: number; views: number; why: string }

/** A broad tone read for one return's outer face: the frame's finish where it stands in the outer plane. */
export type ReturnToneV2 = { returnId: string; side: 'FRONT' | 'REAR' | 'WEST' | 'EAST'; storeyIndex: number; tone: string; share: number; why: string }

/**
 * The facade composition as a graph: every member that makes up a frame, a
 * portal or a balcony assembly, and how each meets the next. Built after the
 * assembly closure, from the positions the model will carry.
 */
export type FacadeGraphNode = {
  id: string
  kind: 'RETURN' | 'VERGE' | 'BALCONY_SLAB' | 'PORTAL_HEAD' | 'RAILING' | 'TERRACE'
  featureId: string
  hostId?: string
  facade: 'FRONT' | 'REAR' | 'WEST' | 'EAST'
  start: { x: number; y: number; z: number }
  end: { x: number; y: number; z: number }
  depthM?: number
  termination: { start: EndCondition['kind'] | 'TURNS'; end: EndCondition['kind'] | 'TURNS' }
}
export type FacadeGraphEdge = { from: string; to: string; kind: 'CONTINUES_TO' | 'TERMINATES_AT' | 'TURNS_AT' | 'MEETS_HOST'; gapM: number; why: string }
export type FacadeGraph = { nodes: FacadeGraphNode[]; edges: FacadeGraphEdge[] }
export type SurfaceRegionV2 = { id: string; wallRef: { massId: string; storeyIndex: number; side: 'FRONT' | 'REAR' | 'WEST' | 'EAST' }; along: [number, number]; y: [number, number]; tone: string; featureId: string }

/**
 * 005Y-N2: a recess in a body's face — an entrance porch the body's walls wrap on three sides. The ring wall keeps
 * running across its mouth above a PASSAGE (an opening with nothing in it); two returns and a back wall, each a wall of
 * its own given by its face towards the pocket (its material to the left of its run), close it; the back wall's own openings are read on its line in the plan.
 */
export type PocketV2 = {
  id: string
  massId: string
  facade: 'FRONT' | 'REAR' | 'WEST' | 'EAST'
  storeyIndex: number
  /** The mouth along the facade, in world metres, between the returns' inner faces. */
  from: number
  to: number
  /** The facade plane and the back wall's face towards the pocket, along the depth axis. */
  mouthAt: number
  backAt: number
  /** The top of the passage through the ring wall. */
  headY: number
  headProvenance: ProvenanceStatus
  walls: Array<{ id: string; role: 'RETURN' | 'BACK'; start: { x: number; z: number }; end: { x: number; z: number }; thicknessM: number }>
  backOpenings: OpeningV2[]
  /** 005Y-N7 (C): a pocket at a corner of the body: its passage runs on through the corner (LOW: the smaller end). */
  openEnd?: 'LOW' | 'HIGH'
  /** 005Y-N7 (C): the post the plan draws at the open corner, in world metres. */
  post?: { x0: number; z0: number; x1: number; z1: number }
  featureId: string
  why: string
}

/** 005Y-N7 (C): a pergola: posts at the plan's squares, beams round the frame through them. */
export type PergolaV2 = {
  id: string
  side: 'FRONT' | 'REAR' | 'WEST' | 'EAST'
  rect: { x0: number; z0: number; x1: number; z1: number }
  posts: Array<{ x0: number; z0: number; x1: number; z1: number }>
  topY: number
  featureId: string
  why: string
}

export type BuildingV2 = {
  label: string
  wallThicknessM: number
  slabThicknessM: number
  /**
   * v3.51 C1b: what the slab band rests on — the ground storey's clear height as the section dimensions it
   * (SECTION_CLEAR_HEIGHT, derived from two printed facts), or an assumed clear height / the slab convention.
   */
  slabThicknessBasis?: 'SECTION_CLEAR_HEIGHT' | 'ASSUMED'
  levels: LevelV2[]
  masses: MassV2[]
  mainRoof?: MainRoofV2
  attachedRoofs: AttachedRoofV2[]
  /** Attached bodies whose own roof the elevations show pitched; never also in `attachedRoofs`. */
  pitchedAttachedRoofs: PitchedAttachedRoofV2[]
  /** 005X-N1: bodies under a roof of their own planes (a hip at either end); never also under another roof kind. */
  planeRoofs?: PlaneRoofV2[]
  recesses: RecessTopology[]
  /** 005Y-N2: recesses in a body's face (`PocketV2`). */
  pockets?: PocketV2[]
  /** 005Y-N7 (C): a pergola frame beside the house, from the posts the ground plan draws. */
  pergolas?: PergolaV2[]
  returns: ReturnWallV2[]
  balconies: BalconyV2[]
  railings: RailingV2[]
  portalHeads: PortalHeadV2[]
  verges: VergeV2[]
  terraces: TerraceV2[]
  massTones: MassToneV2[]
  returnTones: ReturnToneV2[]
  facadeGraph: FacadeGraph
  chimneys: Array<ChimneyReading & { featureId: string; provenance: ProvenanceStatus }>
  /** A rooflight with `planeId` is cut in that plane of a plane roof, its `along`/`slope` read as plan x/z (ridge X) or z/x. */
  rooflights: Array<RooflightReading & { featureId: string; provenance: ProvenanceStatus; widthM: number; lengthM: number; planeId?: string; ridgeAxis?: 'X' | 'Z' }>
  openings: OpeningV2[]
  /** Openings that pass through two coincident walls of two bodies. */
  /**
   * `passage` (v3.53.5): a stretch of the one wall between two bodies that the plan does not draw, wider than any door
   * and with no leaf in it — the wall not standing there, open to the ceiling, with nothing in it.
   */
  sharedDoors: Array<OpeningV2 & { otherMassId: string; passage?: true }>
  interior: InteriorReading[]
  /** N8-03D1: voids in the floors of upper storeys, as their plans fill them: holes in that storey's slab beside the stair's. */
  slabVoids?: SlabVoid[]
  stair?: { hypothesis: StairTopologyHypothesis; emit: 'FLIGHTS' | 'PLACEHOLDER'; fromLevel: number; toLevel: number; slabHole: { x0: number; z0: number; x1: number; z1: number }; featureId: string; provenance: ProvenanceStatus }
  assemblies: FacadeAssemblyHypothesis[]
  surfaceRegions: SurfaceRegionV2[]
  terrainY?: number
  /** N7-P2R: a band the plan draws solid, read first as a body: one wall of its drawn thickness (`thin-body.ts`). */
  bandWalls?: BandWallV2[]
  /** N8-02B: walls the plan draws once between two bodies (`party-wall.ts`), each built by its host body alone. */
  partyWalls?: PartyWallV2[]
  /** v3.53: dormers in the planes of plane roofs (`createDormer`), each by its front face across the host slope. */
  dormers?: DormerV2[]
  /** v3.53: roofs over open areas — an entrance canopy, a carport, a covered terrace — a plate on posts, no walls. */
  canopies?: CanopyV2[]
  /** v3.53: broad colours for the model's materials where a source states them; absent: the emitter's defaults. */
  palette?: { wall?: string; roof?: string; joinery?: string; garageDoor?: string; accent?: string }
  /**
   * v3.53: what the bodies' rectangles rest on when they are NOT the plan's printed chains and wall bands (a described
   * house). Absent: the drawings' path, whose rings are stated as it always stated them.
   */
  bodyBasis?: { status: ProvenanceStatus; why: string }
}

/** v3.53: a dormer in one plane of a body's plane roof. */
export type DormerV2 = {
  id: string
  massId: string
  /** The host plane of the body's plane roof. */
  planeKey: 'LOW' | 'HIGH' | 'END_MIN' | 'END_MAX'
  type: 'GABLE' | 'SHED' | 'FLAT'
  front: { start: { x: number; z: number }; end: { x: number; z: number } }
  eaveY: number
  ridgeY?: number
  shedPitchDeg?: number
  window?: { width: number; height: number }
  featureId: string
  provenance: ProvenanceStatus
  why: string
}

/** v3.53: a roof plate over an open area, with the posts that carry it. */
export type CanopyV2 = {
  id: string
  kind: 'ENTRANCE_CANOPY' | 'PORCH_ROOF' | 'CARPORT' | 'COVERED_TERRACE' | 'PERGOLA'
  rect: { x0: number; z0: number; x1: number; z1: number }
  undersideY: number
  thicknessM: number
  /** `widthM`/`depthM`: the post's own section where the plan draws it (a masonry pier); absent, a slender member. */
  posts: Array<{ x: number; z: number; widthM?: number; depthM?: number }>
  /** `false`: no plate of its own — the area lies under a body's roof (`hostId`: the roof plane over the posts), which the posts carry. */
  plate?: false
  hostId?: string
  featureId: string
  provenance: ProvenanceStatus
  why: string
}

/** N7-P2R: a wall the plan draws as a solid band, stated on its outer face line, its material to the left of its run. */
export type BandWallV2 = { id: string; sourceMassId: string; storeyIndex: number; start: { x: number; z: number }; end: { x: number; z: number }; thicknessM: number; featureId: string; provenance: ProvenanceStatus; why: string }
