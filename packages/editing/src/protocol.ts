/**
 * The house editor's contract (docs/HOUSE_EDITING.md): what the app asks and what the engine answers.
 *
 * Everything the app shows while editing — the numbers, their limits, the handles on the house, what may be added
 * where — comes from the engine as a `EditSheet`. The app draws it and sends back an `Edit`; it holds no rule about
 * walls or roofs. Words are codes from `vocabulary.json`; the app has a Polish string for each.
 *
 * Points are in the model's frame (metres; x right, y up, z into the building), angles in degrees.
 */
export type Vec3 = { x: number; y: number; z: number }

/** One number, choice or colour of an object. */
export type EditParam = {
  key: string
  group: 'SIZE' | 'PLACE' | 'SHAPE' | 'MODULE' | 'LOOK'
  type: 'LENGTH' | 'ANGLE' | 'COUNT' | 'CHOICE' | 'TOGGLE' | 'COLOUR'
  /** LENGTH/ANGLE/COUNT: number; CHOICE: an option code; TOGGLE: boolean; COLOUR: #rrggbb. Null: not stated in the model. */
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

export type EditAction = { code: 'REMOVE' | 'DUPLICATE' | 'SPLIT' | 'MIRROR' }

export type EditSheet = {
  target: string
  kind: string
  name: string | null
  params: EditParam[]
  handles: EditHandle[]
  actions: EditAction[]
  /** What can be put on this object (a window in a wall, a dormer on a roof). */
  additions: string[]
  /** A side of the house (`face:…`) is no object of the scene: the objects it is made of, and its outline as closed loops. */
  parts?: string[]
  outline?: Vec3[][]
}

export type Edit =
  | { type: 'SET'; target: string; values: Record<string, number | string | boolean | null> }
  /** `at`: where the finger pointed; `host`: the object it pointed at. Missing values take the addition's defaults.
   *  A WALL or a PARTITION runs from `at` to `values.x2`, `values.z2` (the model's frame, metres), or `values.length` along the likeliest direction. */
  | { type: 'ADD'; what: string; host?: string; at: Vec3; values?: Record<string, number | string | boolean | null> }
  | { type: 'REMOVE'; target: string }
  | { type: 'DUPLICATE'; target: string; at?: Vec3 }
  /** A wall gets a corner at `at`: from then on it is two walls that move apart from each other. */
  | { type: 'SPLIT'; target: string; at: Vec3 }
  | { type: 'MIRROR'; target: string }

export type EditNotice = { code: string; target?: string; count?: number; value?: number }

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

export type EditRequest = { id: number } & (
  /** `model`: the accepted model (serializeModel). `work`: a directory of this house's edits: `edits.json`, `model.json`, `scene.json`. An existing `edits.json` is replayed. */
  | { op: 'OPEN'; model: string; work: string }
  /** `face:` before a wall's id: the whole side of the house it is in; refused where the wall is all of it. */
  | { op: 'INSPECT'; target: string }
  /** What the edit would give, drawn as lines; changes nothing and is cheap enough to ask for while a finger moves. */
  | { op: 'PREVIEW'; edit: Edit }
  | { op: 'APPLY'; edit: Edit }
  | { op: 'UNDO' }
  | { op: 'REDO' }
  /** Back to the accepted model; the log goes, and can be brought back with UNDO. */
  | { op: 'RESET' }
  /** What can be put on the bare plot, away from any object. */
  | { op: 'ADDITIONS' }
)

export type EditReply = { id: number } & (
  | { ok: true; state: EditState }
  | { ok: true; sheet: EditSheet }
  /** `lines`: feature edges of what changes, as x,y,z,x,y,z … per segment. `values`: what was asked, after limits and snaps. */
  | { ok: true; preview: { lines: number[]; hidden: string[]; values: Record<string, number | string | boolean | null>; notices: EditNotice[] } }
  | { ok: true; additions: string[] }
  | { ok: false; refusal: { code: string; target?: string; limit?: number } }
)
