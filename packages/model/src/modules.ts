/**
 * The joinery module catalogue (PLAN v3.55, stage A): what a window, a door or a rooflight IS, in one place.
 *
 * A module is a parametric unit that fills an opening the model already has. Its size is the opening's (width,
 * height, the wall's depth); the module adds only what the source can say about the unit itself: which of its panes
 * open, how, on which side. Everything downstream reads this one table:
 *
 * - the model schema (`ModuleSchema`, an optional `module` on `Window`, `Door`, `Rooflight`),
 * - the geometry compiler (each opening sash, leaf or panel compiled as its own pieces with its motion),
 * - the mobile scene bundle (the motion each moving mesh carries; a viewer plays it, never infers it),
 * - the analyzer's API contract (stage B: the tool schema and the prompt text are generated from `MODULE_CATALOG`,
 *   so the API is told exactly what the analyzer will build from each answer).
 *
 * The catalogue holds no house: no names, no sizes of a particular unit. Sizes come from the opening.
 * Additive to schema 1.9.0: a model without modules is the model it was, byte for byte.
 */
import { z } from 'zod'

export const MODULE_CATALOG_VERSION = '1.0.0' as const

export const MODULE_TYPES = [
  'WINDOW_FIXED',
  'WINDOW_SASH',
  'BALCONY_DOOR',
  'SLIDING_HS',
  'ENTRANCE_DOOR',
  'INTERIOR_DOOR',
  'GARAGE_SECTIONAL',
  'ROOFLIGHT',
] as const
export type ModuleType = (typeof MODULE_TYPES)[number]

/** How one pane of a glazed module opens. TURN: side-hung, inward. TILT: bottom-hung, the top inward. SLIDING: a lift-and-slide pane. */
export const SASH_OPERATIONS = ['FIXED', 'TURN', 'TILT', 'TURN_TILT', 'SLIDING'] as const
export type SashOperation = (typeof SASH_OPERATIONS)[number]

/** How a rooflight sash opens: about a horizontal axis through its middle, or hung from its top edge. */
export const ROOFLIGHT_OPERATIONS = ['CENTRE_PIVOT', 'TOP_HUNG'] as const
export type RooflightOperation = (typeof ROOFLIGHT_OPERATIONS)[number]

/** The element a module may fill. */
export type ModuleHost = 'WINDOW' | 'DOOR' | 'ROOFLIGHT'

export type ModuleParameter = {
  name: string
  /** What the analyzer reads it as; metres for sizes, a count, or one of `values`. */
  unit: 'm' | 'count' | 'enum'
  values?: readonly string[]
  min?: number
  max?: number
  /** Required by the module, or optional with the stated default. */
  required: boolean
  description: string
}

export type ModuleDefinition = {
  type: ModuleType
  hosts: readonly ModuleHost[]
  /** One line for people and for the API's prompt. */
  description: string
  /** What the analyzer builds from a placement of this module: the contract the API is told. */
  builds: string
  /** How the unit moves when the owner taps it in the app. */
  motion: string
  parameters: readonly ModuleParameter[]
}

const SIZE: readonly ModuleParameter[] = [
  { name: 'width', unit: 'm', min: 0.3, max: 8, required: true, description: 'clear width of the structural opening' },
  { name: 'height', unit: 'm', min: 0.3, max: 4, required: true, description: 'height of the structural opening from its sill' },
]
const SASHES: ModuleParameter = {
  name: 'sashes',
  unit: 'enum',
  values: SASH_OPERATIONS,
  required: false,
  description: 'one entry per pane from the opening\'s near edge (the wall\'s start side); FIXED when the source shows no sash. A pane is a division between mullions that the source draws',
}

export const MODULE_CATALOG: Readonly<Record<ModuleType, ModuleDefinition>> = {
  WINDOW_FIXED: {
    type: 'WINDOW_FIXED',
    hosts: ['WINDOW'],
    description: 'fixed glazing in a frame, one or more panes, any head (level, raked under a roof slope)',
    builds: 'a frame in the wall opening, mullions where the source draws them, glass in every pane; nothing moves',
    motion: 'none',
    parameters: [...SIZE, { name: 'panes', unit: 'count', min: 1, max: 12, required: false, description: 'panes divided by mullions; default 1' }],
  },
  WINDOW_SASH: {
    type: 'WINDOW_SASH',
    hosts: ['WINDOW'],
    description: 'a window with opening sashes: each pane FIXED, TURN, TILT or TURN_TILT, hinged on its LEFT or RIGHT edge',
    builds: 'a frame, a sash ring round every opening pane, glass; each opening sash is its own moving piece',
    motion: 'TURN_TILT and TILT tip the sash inward about its bottom edge; TURN swings it inward about its hinge edge',
    parameters: [...SIZE, SASHES, { name: 'hinge', unit: 'enum', values: ['LEFT', 'RIGHT'], required: false, description: 'hinge edge of a TURN sash: LEFT = the edge nearer the opening\'s near edge' }],
  },
  BALCONY_DOOR: {
    type: 'BALCONY_DOOR',
    hosts: ['WINDOW', 'DOOR'],
    description: 'a glazed door to a balcony or terrace reaching the floor, 1–2 sashes',
    builds: 'like WINDOW_SASH with the sill at the floor',
    motion: 'the opening sash tips inward (TURN_TILT) or swings inward (TURN)',
    parameters: [...SIZE, SASHES],
  },
  SLIDING_HS: {
    type: 'SLIDING_HS',
    hosts: ['WINDOW'],
    description: 'a lift-and-slide door: 2–4 large panes, at least one SLIDING over a FIXED neighbour',
    builds: 'a frame, a sash ring round every pane, glass; each SLIDING pane is its own moving piece',
    motion: 'the sliding pane steps inside and glides over its fixed neighbour',
    parameters: [...SIZE, SASHES],
  },
  ENTRANCE_DOOR: {
    type: 'ENTRANCE_DOOR',
    hosts: ['DOOR'],
    description: 'an entrance door: one solid or glazed leaf, optional glazed sidelights',
    builds: 'a frame, the leaf with its handle, fixed sidelight glass in its own frame',
    motion: 'the leaf swings about its hinge edge',
    parameters: [...SIZE],
  },
  INTERIOR_DOOR: {
    type: 'INTERIOR_DOOR',
    hosts: ['DOOR'],
    description: 'an interior door between two rooms',
    builds: 'a frame and a leaf with its handle',
    motion: 'the leaf swings about its hinge edge',
    parameters: [...SIZE],
  },
  GARAGE_SECTIONAL: {
    type: 'GARAGE_SECTIONAL',
    hosts: ['DOOR'],
    description: 'a sectional vehicle door: horizontal sections running up under the ceiling',
    builds: 'a frame and a stack of sections with grooves between them',
    motion: 'the sections roll up into the head',
    parameters: [...SIZE, { name: 'sections', unit: 'count', min: 2, max: 10, required: false, description: 'number of sections; default from 0.55 m each' }],
  },
  ROOFLIGHT: {
    type: 'ROOFLIGHT',
    hosts: ['ROOFLIGHT'],
    description: 'a window in a pitched roof slope, CENTRE_PIVOT or TOP_HUNG',
    builds: 'a hole in the named roof plane, cut normal to the roof, a frame ring and the glazed sash',
    motion: 'CENTRE_PIVOT turns the sash about its middle (the bottom outward); TOP_HUNG lifts the bottom outward from the top edge',
    parameters: [
      { name: 'width', unit: 'm', min: 0.4, max: 2, required: true, description: 'across the slope' },
      { name: 'length', unit: 'm', min: 0.5, max: 2.5, required: true, description: 'up the slope' },
      { name: 'rooflight', unit: 'enum', values: ROOFLIGHT_OPERATIONS, required: false, description: 'how the sash opens; default CENTRE_PIVOT' },
    ],
  },
}

/** Which module types may fill a host element. */
export function moduleTypesFor(host: ModuleHost): ModuleType[] {
  return MODULE_TYPES.filter((t) => MODULE_CATALOG[t].hosts.includes(host))
}

export const ModuleSashSchema = z
  .object({
    operation: z.enum(SASH_OPERATIONS),
    /** TURN / TURN_TILT: the hinge edge (LEFT = the edge nearer the opening's near edge, as a door panel's hinge). Absent: the pane's outer edge. */
    hinge: z.enum(['LEFT', 'RIGHT']).optional(),
  })
  .strict()
export type ModuleSash = z.infer<typeof ModuleSashSchema>

/**
 * The module an element is (1.9.0, additive). `sashes`: one per pane of a glazed module, from the near edge; the pane
 * count is the window's own (`divisions`, or its mullions + 1). `sections`: a sectional door's. `rooflight`: a
 * rooflight's opening. Sizes are never here: they are the opening's.
 */
export const ModuleSchema = z
  .object({
    type: z.enum(MODULE_TYPES),
    sashes: z.array(ModuleSashSchema).min(1).optional(),
    sections: z.number().int().min(2).max(10).optional(),
    rooflight: z.enum(ROOFLIGHT_OPERATIONS).optional(),
    /**
     * v3.55.3: a horizontal transom across pane `pane` at `height` metres above the opening's sill: the cell below it
     * is the sash the pane's `sashes` entry names (a balcony door under a fixed light), the cell above is fixed glass —
     * raked under a sloping head, as a gable's triangular glazing is built.
     */
    transoms: z.array(z.object({ pane: z.number().int().min(0), height: z.number().gt(0.3) }).strict()).optional(),
  })
  .strict()
export type Module = z.infer<typeof ModuleSchema>

/**
 * What is wrong with `module` on a `host` element of `panes` panes (windows only), as sentences; empty when nothing is.
 * A glazed module names one sash per pane; a sectional count belongs to a sectional door, a rooflight opening to a
 * rooflight; a sliding unit slides at least one pane and keeps at least one fixed.
 */
export function moduleProblems(module: Module, host: ModuleHost, panes: number | undefined): string[] {
  const out: string[] = []
  const def = MODULE_CATALOG[module.type]
  if (!def.hosts.includes(host)) out.push(`module ${module.type} cannot fill a ${host.toLowerCase()}`)
  if (module.sashes) {
    if (host !== 'WINDOW') out.push(`sashes are named only on a window, not on a ${host.toLowerCase()}`)
    else if (panes !== undefined && module.sashes.length !== panes) out.push(`${module.sashes.length} sashes named for ${panes} panes`)
    if (module.type === 'WINDOW_FIXED' && module.sashes.some((s) => s.operation !== 'FIXED')) out.push('a fixed window names an opening sash')
    if (module.type !== 'SLIDING_HS' && module.sashes.some((s) => s.operation === 'SLIDING')) out.push(`a SLIDING pane belongs to SLIDING_HS, not ${module.type}`)
    if (module.type === 'SLIDING_HS' && (!module.sashes.some((s) => s.operation === 'SLIDING') || !module.sashes.some((s) => s.operation === 'FIXED')))
      out.push('a lift-and-slide unit slides at least one pane over at least one fixed pane')
  }
  if (module.transoms) {
    if (host !== 'WINDOW') out.push('transoms are named only on a window')
    for (const t of module.transoms) if (panes !== undefined && t.pane >= panes) out.push(`a transom in pane ${t.pane} of ${panes}`)
    if (new Set(module.transoms.map((t) => t.pane)).size !== module.transoms.length) out.push('two transoms in one pane')
  }
  if (module.sections !== undefined && module.type !== 'GARAGE_SECTIONAL') out.push(`sections belong to GARAGE_SECTIONAL, not ${module.type}`)
  if (module.rooflight !== undefined && module.type !== 'ROOFLIGHT') out.push(`a rooflight opening belongs to ROOFLIGHT, not ${module.type}`)
  return out
}

/**
 * v3.55.2: the finish catalogue — what a surface is clad in, so a look can draw its boards, render, bricks, tiles or
 * deck (stage G). Like the joinery modules, one table read by the schema (`Material.finishClass`), the analyzer's API
 * contract and the viewers. `module` is the repeat a look draws (board, brick or tile course width), a display
 * assumption of the catalogue, never a measured size.
 */
export const FINISH_KINDS = ['RENDER', 'TIMBER_VERTICAL', 'TIMBER_HORIZONTAL', 'BRICK', 'STONE', 'CONCRETE', 'DECK_BOARDS', 'PAVING', 'TILE_FLAT', 'TILE_PROFILED', 'STANDING_SEAM', 'MEMBRANE', 'METAL'] as const
export type FinishKind = (typeof FINISH_KINDS)[number]

export type FinishDefinition = { kind: FinishKind; surfaces: ReadonlyArray<'WALL' | 'ROOF' | 'TERRACE'>; description: string; moduleM: number }

export const FINISH_CATALOG: Readonly<Record<FinishKind, FinishDefinition>> = {
  RENDER: { kind: 'RENDER', surfaces: ['WALL'], description: 'render (plaster), a fine grain', moduleM: 0.004 },
  TIMBER_VERTICAL: { kind: 'TIMBER_VERTICAL', surfaces: ['WALL'], description: 'timber cladding, boards standing vertical', moduleM: 0.12 },
  TIMBER_HORIZONTAL: { kind: 'TIMBER_HORIZONTAL', surfaces: ['WALL'], description: 'timber cladding, boards laid horizontal', moduleM: 0.14 },
  BRICK: { kind: 'BRICK', surfaces: ['WALL'], description: 'facing brick in stretcher bond', moduleM: 0.075 },
  STONE: { kind: 'STONE', surfaces: ['WALL'], description: 'stone cladding', moduleM: 0.2 },
  CONCRETE: { kind: 'CONCRETE', surfaces: ['WALL', 'TERRACE'], description: 'exposed concrete', moduleM: 0.6 },
  DECK_BOARDS: { kind: 'DECK_BOARDS', surfaces: ['TERRACE'], description: 'timber decking boards', moduleM: 0.145 },
  PAVING: { kind: 'PAVING', surfaces: ['TERRACE'], description: 'paving slabs', moduleM: 0.6 },
  TILE_FLAT: { kind: 'TILE_FLAT', surfaces: ['ROOF'], description: 'flat roof tiles', moduleM: 0.32 },
  TILE_PROFILED: { kind: 'TILE_PROFILED', surfaces: ['ROOF'], description: 'profiled roof tiles', moduleM: 0.33 },
  STANDING_SEAM: { kind: 'STANDING_SEAM', surfaces: ['ROOF', 'WALL'], description: 'standing-seam metal sheet', moduleM: 0.5 },
  MEMBRANE: { kind: 'MEMBRANE', surfaces: ['ROOF'], description: 'a flat roof membrane', moduleM: 1 },
  METAL: { kind: 'METAL', surfaces: ['WALL'], description: 'metal panels', moduleM: 0.6 },
}

/** The canonical text of the catalogue, hashed into every API request and every bundle that carries motion. */
export function moduleCatalogText(): string {
  return JSON.stringify({ version: MODULE_CATALOG_VERSION, modules: MODULE_TYPES.map((t) => MODULE_CATALOG[t]), finishes: FINISH_KINDS.map((k) => FINISH_CATALOG[k]) })
}
