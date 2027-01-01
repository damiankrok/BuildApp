/**
 * The house editor's contract (docs/HOUSE_EDITING.md): what the app asks and what the engine answers.
 *
 * Everything the app shows while editing — the numbers, their limits, the handles on the house, what may be added
 * where — comes from the engine as a `EditSheet`. The app draws it and sends back an `Edit`; it holds no rule about
 * walls or roofs. Words are codes from `vocabulary.json`; the app has a Polish string for each.
 *
 * Points are in the model's frame (metres; x right, y up, z into the building), angles in degrees.
 */
import type { PlanProposal } from './plan-picture.js'
import type { HouseSketch } from './sketch.js'

export type Vec3 = { x: number; y: number; z: number }

/** One number, choice or colour of an object. */
export type EditParam = {
  key: string
  group: 'SIZE' | 'PLACE' | 'SHAPE' | 'MODULE' | 'LOOK'
  type: 'LENGTH' | 'AREA' | 'ANGLE' | 'COUNT' | 'CHOICE' | 'TOGGLE' | 'COLOUR'
  /** LENGTH/AREA (m²)/ANGLE/COUNT: number; CHOICE: an option code; TOGGLE: boolean; COLOUR: #rrggbb. Null: not stated in the model. */
  value: number | string | boolean | null
  min?: number
  max?: number
  /** What one tap on − or + changes, and what a drag snaps to. */
  step?: number
  options?: string[]
  /** Where the number is measured on the house, from and to: a tape to draw it on. */
  line?: [Vec3, Vec3]
}

/**
 * What a value lines up with: at `value` of the axis's param the moved edge, face or middle stands in line with `target`.
 * `line`: the two ends of the line to draw in the house while it does.
 */
export type EditGuide = { value: number; /** A code of the vocabulary's `guides`. */ code: string; target?: string; line?: [Vec3, Vec3] }

/** Something to take hold of on the house. Moving it `t` metres along an axis sets `param` to `value + t * perMetre`. */
export type EditHandle = {
  key: string
  /** SIDE: a face or an edge moves; CORNER: two sides at once; MOVE: the whole object; TOP: up and down; TURN: round `at`, its axis is what it turns about (right-handed in this frame) and its param is in degrees. */
  shape: 'SIDE' | 'CORNER' | 'MOVE' | 'TOP' | 'TURN'
  at: Vec3
  /** Which gizmo it belongs to: along the thing's own slope (LOCAL), or level and plumb (WORLD). Absent: to both. A sheet with neither has one gizmo. */
  frame?: 'LOCAL' | 'WORLD'
  axes: Array<{ param: string; axis: Vec3; perMetre: number; min: number; max: number; step: number; /** worth stopping at (alignments), as values of `param`, nearest first: those of `guides` */ snaps?: number[]; guides?: EditGuide[] }>
}

export type EditAction = { code: 'REMOVE' | 'DUPLICATE' | 'SPLIT' | 'MIRROR' | 'PART' | 'PAIR' }

export type EditSheet = {
  target: string
  kind: string
  name: string | null
  params: EditParam[]
  handles: EditHandle[]
  actions: EditAction[]
  /** What it mirrors, by the id of that; null: nothing, and it could be paired with one of its kind. Absent: it knows no mirror. */
  twin?: string | null
  /** What can be put on this object (a window in a wall, a dormer on a roof). */
  additions: string[]
  /** A side of the house (`face:…`) is no object of the scene: the objects it is made of, and its outline as closed loops. */
  parts?: string[]
  outline?: Vec3[][]
  /** A partition as it runs on the plan, for taking away a part of it. */
  run?: WallRun
}

/** `at(t) = start + along * t`, metres; `across` leads from its one face to the other. */
export type WallRun = {
  start: PlanPoint
  along: PlanPoint
  across: PlanPoint
  length: number
  /** What lies between the walls that meet it: the parts one thinks of, each to be taken away by itself. */
  pieces: Array<{ from: number; to: number }>
}

export type Edit =
  | { type: 'SET'; target: string; values: Record<string, number | string | boolean | null> }
  /** `at`: where the finger pointed; `host`: the object it pointed at. Missing values take the addition's defaults.
   *  A WALL or a PARTITION runs from `at` to `values.x2`, `values.z2` (the model's frame, metres), or `values.length` along the likeliest direction. */
  | { type: 'ADD'; what: string; host?: string; at: Vec3; values?: Record<string, number | string | boolean | null> }
  /** `span`: only that part of a partition, metres from its start; a door it cuts through goes or stays whole. */
  | { type: 'REMOVE'; target: string; span?: { from: number; to: number } }
  | { type: 'DUPLICATE'; target: string; at?: Vec3 }
  /** A wall gets a corner at `at`: from then on it is two walls that move apart from each other. */
  | { type: 'SPLIT'; target: string; at: Vec3 }
  | { type: 'MIRROR'; target: string }
  /** From now on the two mirror each other, `with` brought to what `target` is; null lets the pair go. */
  | { type: 'PAIR'; target: string; with?: string | null }

export type EditNotice = { code: string; target?: string; count?: number; value?: number }

/** The files of a house made from a drawing, and what of the drawing could not be built (`notices`). */
export type SketchedHouse = { model: string; scene: string; sceneSha256: string; contentHash: string; modelHash: string; notices: EditNotice[] }

export type EditState = {
  /** Grows with every change of the model, undo and redo included. */
  revision: number
  editCount: number
  canUndo: boolean
  canRedo: boolean
  /** The scene bundle of this revision, a file in `work`; null when nothing has been edited: the shipped scene stands. */
  scene: string | null
  changed: string[]
  created: string[]
  removed: string[]
  notices: EditNotice[]
  /** The object to have in hand next: what was just added, or a piece of what was split. */
  select: string | null
}

/** A point of the plan, the model's x and z. */
export type PlanPoint = { x: number; z: number }

export type PlanOpening = {
  /** What to INSPECT: the window or the door in the hole, or the hole of a passage. */
  id: string
  wallId: string
  kind: 'WINDOW' | 'BALCONY_DOOR' | 'DOOR' | 'GARAGE_DOOR' | 'PASSAGE'
  /** The hole on the plan, one for each leaf of the wall: outer face from start to end, then the inner face back. */
  quads: PlanPoint[][]
  width: number
  height: number
  /** Over the storey's floor. */
  sill: number
  /** What turns: about `hinge`, from `shut` to `open`. */
  leaves: Array<{ hinge: PlanPoint; shut: PlanPoint; open: PlanPoint }>
}

/** One storey as an architect draws it, cut a metre over its floor. */
export type PlanLevel = {
  id: string
  name: string | null
  index: number
  elevation: number
  /** The floors of its rooms together, m². */
  area: number
  /** Over its outside walls. */
  bounds: { minX: number; maxX: number; minZ: number; maxZ: number } | null
  /** `low`: it ends under the cut and is only seen from above. */
  walls: Array<{ id: string; kind: 'EXTERIOR' | 'INTERIOR'; polygon: PlanPoint[]; low: boolean; thickness: number }>
  openings: PlanOpening[]
  /** `at`: where its name stands. */
  rooms: Array<{ id: string; name: string | null; polygon: PlanPoint[]; holes: PlanPoint[][]; area: number; at: PlanPoint }>
  /** `arrives`: it comes up here from the storey below. `way`: the middle of each riser, going up. */
  stairs: Array<{ id: string; arrives: boolean; outline: PlanPoint[]; treads: PlanPoint[][]; way: PlanPoint[] }>
  chimneys: Array<{ id: string; polygon: PlanPoint[] }>
  /** Terraces, landings and balconies of this storey. */
  beside: Array<{ id: string; kind: string; polygon: PlanPoint[] }>
}

export type EditPlan = { levels: PlanLevel[] }

/** One thing that is not as it was delivered. */
export type HouseChange = {
  /** A code of the vocabulary's `changes`. */
  code: 'ADDED' | 'REMOVED' | 'CHANGED'
  target: string
  /** A code of the vocabulary's `kinds`. */
  kind: string
  name: string | null
  levelId: string | null
  /** The rooms it stands in or between; of what is gone, those it stood between. */
  rooms: string[]
  /** How far it stands from where it stood, metres. */
  moved?: number
  values: Array<{ param: string; type: EditParam['type']; before: number | string | boolean | null; after: number | string | boolean | null }>
}

/** What the owner has made of the delivered house, for whoever draws it up. */
export type HouseChanges = {
  changes: HouseChange[]
  /** Codes of the vocabulary's `checks`: what a designer has to look at because of these changes. A hint, never a verdict. */
  checks: string[]
  /** Floors of all rooms, and the ground the house covers, m²; null where the model does not say. */
  floor: { before: number; after: number }
  footprint: { before: number; after: number } | null
}

export type EditRequest = { id: number } & (
  /** `model`: the accepted model (serializeModel). `work`: a directory of this house's edits: `edits.json`, `model.json`, `scene.json`. An existing `edits.json` is replayed. */
  | { op: 'OPEN'; model: string; work: string }
  /** `face:` before a wall's id: the whole side of the house it is in; refused where the wall is all of it. */
  | { op: 'INSPECT'; target: string; /** Where on it the finger is: of a thing made of parts the sheet is that of the part there, under the part's own id. */ at?: Vec3; /** The finger paints: what is meant is the whole surface there, or the zone laid on it. */ paint?: boolean }
  /** What the edit would give, drawn as lines; changes nothing and is cheap enough to ask for while a finger moves. */
  | { op: 'PREVIEW'; edit: Edit; /** A storey seen from above: what changes on it comes as moves and solids, with the plan of the house, in place of lines. `*`: the whole house as it stands, with lines for what cannot come as solids (roofs, laid boards). */ solid?: string }
  | { op: 'APPLY'; edit: Edit }
  | { op: 'UNDO' }
  | { op: 'REDO' }
  /** Back to the accepted model; the log goes, and can be brought back with UNDO. */
  | { op: 'RESET' }
  /** What can be put on the bare plot, away from any object. */
  | { op: 'ADDITIONS' }
  /** The floor plans: of the house as it stands, as `edit` would leave it, or as it was `delivered`. */
  | { op: 'PLAN'; edit?: Edit; delivered?: boolean }
  /** What is not as it was delivered. */
  | { op: 'CHANGES' }
  /**
   * A house from a drawing (`sketch.ts`), written to `work` as `model.json` and `scene.json`: a delivered house like any
   * other from then on. Needs no open house and leaves the open one as it is.
   */
  | { op: 'SKETCH'; sketch: HouseSketch; work: string }
  /** What a picture of a floor plan draws (`plan-picture.ts`): `picture` is a file of `width` × `height` pixels, RGBA. */
  | { op: 'READ_PLAN'; picture: string; width: number; height: number }
)

/** One mesh of an object as an edit would leave it, in millimetres of the model's frame: nine numbers a triangle. */
export type EditSolid = {
  id: string
  part: string
  material?: string
  at: number[]
}

/** An object that has only gone from its place, turned and stretched by nothing: how far, in millimetres. */
export type EditMoved = { id: string; by: [number, number, number] }

export type EditReply = { id: number } & (
  | { ok: true; state: EditState }
  | { ok: true; sheet: EditSheet }
  /** `lines`: feature edges of what changes, as x,y,z,x,y,z … per segment. `values`: what was asked, after limits and snaps. */
  | { ok: true; preview: { lines: number[]; hidden: string[]; values: Record<string, number | string | boolean | null>; notices: EditNotice[]; solids?: EditSolid[]; moved?: EditMoved[]; plan?: EditPlan } }
  | { ok: true; additions: string[] }
  | { ok: true; plan: EditPlan }
  | { ok: true; changes: HouseChanges }
  | { ok: true; sketched: SketchedHouse }
  /** Null: no house could be made out; the owner draws over the picture. */
  | { ok: true; read: PlanProposal | null }
  | { ok: false; refusal: { code: string; target?: string; limit?: number } }
)
