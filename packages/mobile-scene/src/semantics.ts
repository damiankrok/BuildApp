/**
 * Semantic groups and the architectural palette.
 *
 * A compiled mesh says what it is (`part`) and what it belongs to
 * (`objectKind`); a viewer that colours by part alone lets a terrace, a slab
 * and a wall of the same render merge into one white mass. A SEMANTIC GROUP
 * is the styling vocabulary between the two: coarse enough that a palette can
 * give every group a deliberately separated value, fine enough that the
 * things a person tells apart on a drawing — main body, secondary body,
 * trim, glazing, frame, roof, flat roof, terrace — stay apart on screen.
 *
 * `semanticGroupOf` derives the group from the compiled part FIRST and from
 * the object's own facts SECOND. It never reads geometry, never guesses from
 * a coordinate, and never names a building. The palette is one constant,
 * shared: the bundle carries it so the phone draws from it, the web viewer
 * mirrors it (an architecture rule keeps the web clear of this package) and a
 * test proves the copies equal.
 *
 * Styling must never hide a geometry defect. Nothing here thickens an
 * outline, randomises a colour per object or leans on a screen-space effect;
 * it assigns colours and asks for a soft feature-edge line on structural
 * groups only.
 */
import type { GeometryPart } from '@buildapp/geometry'
import type { SemanticKind } from '@buildapp/model'

export type SemanticGroup =
  | 'WALL_MAIN'
  | 'WALL_SECONDARY'
  | 'WALL_INTERIOR'
  | 'WALL_CLADDING'
  | 'ROOF_MAIN'
  | 'FLAT_ROOF'
  | 'ROOF_TRIM'
  | 'WINDOW_GLASS'
  | 'WINDOW_FRAME'
  | 'DOOR'
  | 'GARAGE_DOOR'
  | 'SLAB'
  | 'BALCONY_SLAB'
  | 'RAILING'
  | 'FACADE_FRAME'
  | 'TERRACE_SURFACE'
  | 'CHIMNEY'
  | 'ROOFLIGHT'
  | 'STAIR'
  | 'ROOM'
  /** A column, a post, a beam, a lintel (schema 1.6.0 member roles). */
  | 'STRUCTURAL_MEMBER'
  /** The posts and beams of a pergola: an open frame, never a roof. */
  | 'PERGOLA_MEMBER'
  /** The restrained diagnostic surface of an unknown assembly: what was observed, not what it is. */
  | 'UNKNOWN_ASSEMBLY'
  | 'OTHER'

/** Every group, in a fixed order, so tables and tests can be exhaustive. */
export const SEMANTIC_GROUPS: readonly SemanticGroup[] = [
  'WALL_MAIN',
  'WALL_SECONDARY',
  'WALL_INTERIOR',
  'WALL_CLADDING',
  'ROOF_MAIN',
  'FLAT_ROOF',
  'ROOF_TRIM',
  'WINDOW_GLASS',
  'WINDOW_FRAME',
  'DOOR',
  'GARAGE_DOOR',
  'SLAB',
  'BALCONY_SLAB',
  'RAILING',
  'FACADE_FRAME',
  'TERRACE_SURFACE',
  'CHIMNEY',
  'ROOFLIGHT',
  'STAIR',
  'ROOM',
  'STRUCTURAL_MEMBER',
  'PERGOLA_MEMBER',
  'UNKNOWN_ASSEMBLY',
  'OTHER',
]

/**
 * What a bundle knows about the semantic object a mesh belongs to, beyond its
 * kind. Every field is optional: a producer states what its model states.
 *
 * - `kind` — the object's own `kind` field where its schema has one: a
 *   balcony's BALCONY / TERRACE / LOGGIA, a stair's FLIGHTS / PLACEHOLDER; for
 *   a door, `PANEL` when every panel of its assembly is a solid panel (a
 *   sectional or blank door) — there is no door kind in the schema, so this is
 *   the assembly read as one word; for a railing, its infill (GLASS / BARS / NONE).
 * - `roofKind` — a roof's GABLE / FLAT.
 * - `wallKind` — a wall's EXTERIOR / INTERIOR.
 * - `massRole` — MAIN / ATTACHED, when the producer knows which body of the
 *   building a wall belongs to. The CanonicalBuildingModel does not record
 *   masses, so no producer supplies it today.
 * - `finish` — an exterior wall's role in the facade, read off the model's
 *   own wall rings and material assignments: MEMBER when it stands outside
 *   every body's ring (a return or fin framing a recess); PRIMARY when it is
 *   a ring wall carrying the building's dominant exterior finish; SECONDARY
 *   when it is a ring wall in another finish — a garage in dark render
 *   beside a white house. See `wallFinishes` in the bundle.
 */
export type ObjectFacts = {
  kind?: string
  /** A member's role (COLUMN, POST, BEAM, PERGOLA_POST, FASCIA, …), a wall panel's (PARAPET, DORMER_CHEEK, …). */
  role?: string
  roofKind?: string
  wallKind?: string
  massRole?: string
  finish?: 'PRIMARY' | 'SECONDARY' | 'MEMBER'
  /** A member finished as a façade is: its underside in a finish of its own. */
  faced?: boolean
}

export type SemanticGroupInput = {
  objectKind: SemanticKind
  part: GeometryPart
  materialId?: string
  materialName?: string
  objectFacts?: ObjectFacts
  /**
   * SECONDARY when this mesh's own material is the building's secondary
   * finish — the finish of its secondary body's ring walls (see
   * `secondaryFinishes` in the bundle). A slab, a trim or a frame member built
   * in that render reads as that body: the garage box, the portal band over
   * its door and the balcony band that continues it are one anthracite.
   */
  materialRole?: 'SECONDARY'
  /** The triangles are the part of a wall's face a finish region covers. */
  finished?: boolean
}

const upper = (s: string | undefined): string => (s ?? '').toUpperCase()

/** A finish stated as timber boarding. */
const CLADDING_MATERIAL = /TIMBER|WOOD|CLADDING|BOARD|LARCH|CEDAR/

/**
 * The group of one compiled mesh.
 *
 * The compiled part decides first: a piece of glass is glass whatever object
 * it fills, a railing post is a railing. Where one part serves several
 * groups — a roof that is flat or pitched, a balcony that is a terrace, a
 * door that is a sectional panel — the object's facts decide, and a material
 * name is read only as a last resort, for the cases where a producer stated a
 * finish but not a kind (a "flat roof membrane" on a roof, a "partition" on a
 * wall, "glazing" in a railing).
 */
export function semanticGroupOf(input: SemanticGroupInput): SemanticGroup {
  const facts = input.objectFacts ?? {}
  const material = `${upper(input.materialId)} ${upper(input.materialName)}`
  const kind = upper(facts.kind)

  switch (input.part) {
    case 'WALL':
    case 'WALL_REVEAL': {
      if (upper(facts.wallKind) === 'INTERIOR') return 'WALL_INTERIOR'
      // as below: a part of a face finished otherwise reads as a band of its own, in timber as cladding
      if (input.finished) return CLADDING_MATERIAL.test(material) ? 'WALL_CLADDING' : 'WALL_SECONDARY'
      if (facts.finish === 'MEMBER') return input.materialRole === 'SECONDARY' ? 'WALL_SECONDARY' : 'FACADE_FRAME'
      if (upper(facts.massRole) === 'ATTACHED' || facts.finish === 'SECONDARY') return 'WALL_SECONDARY'
      if (!facts.wallKind && /PARTITION|INTERIOR/.test(material)) return 'WALL_INTERIOR'
      return 'WALL_MAIN'
    }
    case 'ROOF':
    case 'ROOF_REVEAL': {
      if (upper(facts.roofKind) === 'FLAT') return 'FLAT_ROOF'
      if (!facts.roofKind && /MEMBRANE|FLAT/.test(material)) return 'FLAT_ROOF'
      return 'ROOF_MAIN'
    }
    case 'ROOF_TRIM':
      return input.materialRole === 'SECONDARY' ? 'WALL_SECONDARY' : 'ROOF_TRIM'
    // v3.60.0: a roof module's members
    case 'ROOF_RAFTER':
    case 'ROOF_BATTEN':
      return 'STRUCTURAL_MEMBER'
    case 'ROOF_FLASHING':
      return 'ROOF_TRIM'
    case 'WINDOW_GLASS':
    case 'DOOR_GLASS':
    case 'ROOFLIGHT_GLASS':
      return 'WINDOW_GLASS'
    case 'WINDOW_FRAME':
    case 'WINDOW_MULLION':
    case 'WINDOW_HANDLE':
      return 'WINDOW_FRAME'
    case 'DOOR_FRAME':
    case 'DOOR_LEAF':
    case 'DOOR_PANEL':
    case 'DOOR_HANDLE':
      return kind === 'PANEL' ? 'GARAGE_DOOR' : 'DOOR'
    case 'SLAB':
      return 'SLAB'
    case 'BALCONY':
      return kind === 'TERRACE' ? 'TERRACE_SURFACE' : input.materialRole === 'SECONDARY' ? 'WALL_SECONDARY' : 'BALCONY_SLAB'
    case 'TERRACE':
    case 'TERRACE_COVER':
      return 'TERRACE_SURFACE'
    case 'RAILING_POST':
    case 'RAILING_RAIL':
      return 'RAILING'
    case 'RAILING_INFILL': {
      if (kind === 'GLASS') return 'WINDOW_GLASS'
      if (!facts.kind && /GLASS|GLAZ/.test(material)) return 'WINDOW_GLASS'
      return 'RAILING'
    }
    case 'CHIMNEY':
      return 'CHIMNEY'
    case 'ROOFLIGHT_FRAME':
      return 'ROOFLIGHT'
    case 'STAIR_STEP':
    case 'STAIR_PLACEHOLDER':
      return 'STAIR'
    case 'ROOM_FLOOR':
      return 'ROOM'
    case 'SURFACE_REGION':
      // A finish region is a secondary surface of the wall it sits on: it must
      // read as a band, not vanish into the wall's own colour. A region the
      // producer finished in timber is cladding, and reads as timber.
      return CLADDING_MATERIAL.test(material) ? 'WALL_CLADDING' : 'WALL_SECONDARY'
    case 'LINEAR_SOLID': {
      // A member the model classified reads as what it is: a column or a beam
      // as structure, a pergola member as the open frame, an edge board as
      // roof trim. Free members — portal heads, unclassified bands — frame the
      // facade, unless built in the secondary finish.
      const role = upper(facts.role)
      if (role === 'PERGOLA_POST' || role === 'PERGOLA_BEAM') return 'PERGOLA_MEMBER'
      // 1439: the deep band before a flat roof is a beam; in the finish of the balcony's band beside it, it reads as that
      if (role === 'BEAM' && facts.faced) return CLADDING_MATERIAL.test(material) ? 'WALL_CLADDING' : 'WALL_SECONDARY'
      if (role === 'COLUMN' || role === 'POST' || role === 'BEAM' || role === 'LINTEL' || role === 'RAFTER') return 'STRUCTURAL_MEMBER'
      if (role === 'FASCIA' || role === 'VERGE_BOARD') return input.materialRole === 'SECONDARY' ? 'WALL_SECONDARY' : 'ROOF_TRIM'
      // v3.59.0: a parapet's sheet-metal coping is roof trim whatever finish its parapet has
      if (role === 'COPING') return 'ROOF_TRIM'
      return input.materialRole === 'SECONDARY' ? 'WALL_SECONDARY' : 'FACADE_FRAME'
    }
    case 'ROOF_PLANE':
      return upper(facts.roofKind) === 'FLAT' ? 'FLAT_ROOF' : 'ROOF_MAIN'
    case 'WALL_PANEL':
      // A panel is wall: a parapet or a dormer cheek in the building's render,
      // a gable infill in timber boarding, a garage parapet in the secondary finish.
      // A gable frame (v3.54.8) frames the facade, as a free member does.
      if (upper(facts.role) === 'GABLE_FRAME') return input.materialRole === 'SECONDARY' ? 'WALL_SECONDARY' : 'FACADE_FRAME'
      if (CLADDING_MATERIAL.test(material)) return 'WALL_CLADDING'
      return input.materialRole === 'SECONDARY' ? 'WALL_SECONDARY' : 'WALL_MAIN'
    case 'PLATFORM':
      return 'TERRACE_SURFACE'
    case 'STEP_RUN':
      return 'STAIR'
    case 'UNKNOWN_ASSEMBLY':
      return 'UNKNOWN_ASSEMBLY'
    default:
      return 'OTHER'
  }
}

// ---------------------------------------------------------------------------
// The palette
// ---------------------------------------------------------------------------

export type EdgeTreatment = 'SOFT' | 'NONE'

export type GroupAppearance = {
  /** `#rrggbb`, sRGB. */
  color: string
  /** Present only for translucent groups; absent means opaque. */
  opacity?: number
  roughness: number
  metalness: number
  /** SOFT asks for a thin, low-opacity feature-edge line; NONE for none. */
  edge: EdgeTreatment
}

export type ArchitecturalPalette = Record<SemanticGroup, GroupAppearance>

export const ARCHITECTURAL_PALETTE_ID = 'architectural-v1' as const

/**
 * A restrained architectural palette: a warm off-white render on the main
 * body, a mid grey on a secondary body, a pale honey on timber cladding, a
 * deep warm grey roof, near-black
 * frames, cool translucent glass, warm timber doors, light concrete for slabs
 * and balconies, a darker warm stone for the terrace, a warm mid-dark grey
 * chimney, trims one step lighter than the walls.
 *
 * The values are a ladder on purpose. Every pair of groups that commonly
 * meets in a building (`ADJACENT_GROUPS`) differs by at least 0.06 in
 * relative luminance, so two adjacent elements never blend into one — the
 * defect this palette exists to remove. The test holds that number.
 */
export const ARCHITECTURAL_PALETTE: ArchitecturalPalette = {
  WALL_MAIN: { color: '#e3ddd3', roughness: 0.95, metalness: 0, edge: 'SOFT' },
  WALL_SECONDARY: { color: '#8f8b85', roughness: 0.95, metalness: 0, edge: 'SOFT' },
  WALL_INTERIOR: { color: '#d3cec3', roughness: 0.95, metalness: 0, edge: 'SOFT' },
  WALL_CLADDING: { color: '#e2c7a2', roughness: 0.8, metalness: 0, edge: 'SOFT' },
  ROOF_MAIN: { color: '#423e3b', roughness: 0.85, metalness: 0, edge: 'SOFT' },
  FLAT_ROOF: { color: '#69645f', roughness: 0.85, metalness: 0, edge: 'SOFT' },
  ROOF_TRIM: { color: '#f3eee6', roughness: 0.85, metalness: 0, edge: 'SOFT' },
  WINDOW_GLASS: { color: '#9ec0d6', opacity: 0.35, roughness: 0.12, metalness: 0.1, edge: 'NONE' },
  WINDOW_FRAME: { color: '#272626', roughness: 0.55, metalness: 0.05, edge: 'NONE' },
  DOOR: { color: '#8d6c46', roughness: 0.7, metalness: 0, edge: 'NONE' },
  GARAGE_DOOR: { color: '#58595c', roughness: 0.6, metalness: 0.1, edge: 'NONE' },
  SLAB: { color: '#c1beba', roughness: 0.9, metalness: 0, edge: 'SOFT' },
  BALCONY_SLAB: { color: '#b5b0aa', roughness: 0.9, metalness: 0, edge: 'SOFT' },
  RAILING: { color: '#3a3c3f', roughness: 0.5, metalness: 0.5, edge: 'NONE' },
  FACADE_FRAME: { color: '#a7a197', roughness: 0.8, metalness: 0, edge: 'SOFT' },
  TERRACE_SURFACE: { color: '#a49c92', roughness: 0.9, metalness: 0, edge: 'SOFT' },
  CHIMNEY: { color: '#7c7874', roughness: 0.9, metalness: 0, edge: 'SOFT' },
  ROOFLIGHT: { color: '#5e6166', roughness: 0.5, metalness: 0.2, edge: 'NONE' },
  STAIR: { color: '#b2aca4', roughness: 0.9, metalness: 0, edge: 'NONE' },
  ROOM: { color: '#8db1a8', opacity: 0.25, roughness: 1, metalness: 0, edge: 'NONE' },
  STRUCTURAL_MEMBER: { color: '#7f7a73', roughness: 0.8, metalness: 0, edge: 'SOFT' },
  PERGOLA_MEMBER: { color: '#caa77a', roughness: 0.8, metalness: 0, edge: 'SOFT' },
  UNKNOWN_ASSEMBLY: { color: '#7888a0', opacity: 0.6, roughness: 0.9, metalness: 0, edge: 'NONE' },
  OTHER: { color: '#b6b2ad', roughness: 0.9, metalness: 0, edge: 'NONE' },
}

/**
 * Pairs of groups that commonly touch. The palette keeps every pair at least
 * `MIN_ADJACENT_LUMINANCE_GAP` apart in relative luminance.
 */
export const ADJACENT_GROUPS: ReadonlyArray<readonly [SemanticGroup, SemanticGroup]> = [
  ['WALL_MAIN', 'ROOF_TRIM'],
  ['WALL_MAIN', 'SLAB'],
  ['WALL_MAIN', 'ROOF_MAIN'],
  ['WALL_MAIN', 'FLAT_ROOF'],
  ['WALL_MAIN', 'TERRACE_SURFACE'],
  ['WALL_MAIN', 'WALL_SECONDARY'],
  ['WALL_MAIN', 'WALL_INTERIOR'],
  ['WALL_MAIN', 'BALCONY_SLAB'],
  ['WALL_MAIN', 'CHIMNEY'],
  ['WALL_MAIN', 'FACADE_FRAME'],
  ['WALL_MAIN', 'WINDOW_FRAME'],
  ['WALL_MAIN', 'DOOR'],
  ['WALL_MAIN', 'GARAGE_DOOR'],
  ['WALL_MAIN', 'STAIR'],
  ['WALL_SECONDARY', 'ROOF_TRIM'],
  ['WALL_SECONDARY', 'SLAB'],
  ['WALL_SECONDARY', 'FLAT_ROOF'],
  ['WALL_SECONDARY', 'TERRACE_SURFACE'],
  ['WALL_SECONDARY', 'BALCONY_SLAB'],
  ['WALL_SECONDARY', 'WINDOW_FRAME'],
  ['WALL_SECONDARY', 'GARAGE_DOOR'],
  ['WALL_SECONDARY', 'RAILING'],
  ['WALL_MAIN', 'WALL_CLADDING'],
  ['WALL_SECONDARY', 'WALL_CLADDING'],
  ['WALL_CLADDING', 'SLAB'],
  ['WALL_CLADDING', 'TERRACE_SURFACE'],
  ['WALL_CLADDING', 'BALCONY_SLAB'],
  ['WALL_CLADDING', 'DOOR'],
  ['WALL_CLADDING', 'WINDOW_FRAME'],
  ['WALL_CLADDING', 'FACADE_FRAME'],
  ['WALL_INTERIOR', 'SLAB'],
  ['WALL_INTERIOR', 'DOOR'],
  ['WALL_INTERIOR', 'STAIR'],
  ['ROOF_MAIN', 'ROOF_TRIM'],
  ['ROOF_MAIN', 'CHIMNEY'],
  ['ROOF_MAIN', 'ROOFLIGHT'],
  ['ROOF_MAIN', 'FLAT_ROOF'],
  ['ROOF_MAIN', 'FACADE_FRAME'],
  ['FLAT_ROOF', 'ROOF_TRIM'],
  ['ROOF_TRIM', 'FACADE_FRAME'],
  ['ROOF_TRIM', 'CHIMNEY'],
  ['SLAB', 'TERRACE_SURFACE'],
  ['SLAB', 'BALCONY_SLAB'],
  ['SLAB', 'STAIR'],
  ['SLAB', 'FACADE_FRAME'],
  ['BALCONY_SLAB', 'RAILING'],
  ['TERRACE_SURFACE', 'RAILING'],
  ['WINDOW_FRAME', 'WINDOW_GLASS'],
  ['DOOR', 'WINDOW_GLASS'],
  // BUILDAPP-03G: members, pergola frames and unknown assemblies against the
  // floors they stand on and each other. They are NOT listed against the
  // tone-hintable groups (walls, roofs, the facade frame): a hint moves those
  // along their own ladder, and a new neighbour there would change what an
  // existing building's hinted palette resolves to. Their separation from
  // those groups at the base palette is held by `BASE_SEPARATED_GROUPS`.
  ['STRUCTURAL_MEMBER', 'TERRACE_SURFACE'],
  ['STRUCTURAL_MEMBER', 'SLAB'],
  ['STRUCTURAL_MEMBER', 'BALCONY_SLAB'],
  ['STRUCTURAL_MEMBER', 'STAIR'],
  ['STRUCTURAL_MEMBER', 'PERGOLA_MEMBER'],
  ['PERGOLA_MEMBER', 'TERRACE_SURFACE'],
  ['PERGOLA_MEMBER', 'SLAB'],
  ['UNKNOWN_ASSEMBLY', 'TERRACE_SURFACE'],
  ['UNKNOWN_ASSEMBLY', 'SLAB'],
]

/**
 * Pairs held apart at the BASE palette only (hints are not asked to respect
 * them): the 03G groups against the walls and roofs they meet.
 */
export const BASE_SEPARATED_GROUPS: ReadonlyArray<readonly [SemanticGroup, SemanticGroup]> = [
  ['STRUCTURAL_MEMBER', 'WALL_MAIN'],
  ['STRUCTURAL_MEMBER', 'WALL_SECONDARY'],
  ['STRUCTURAL_MEMBER', 'ROOF_MAIN'],
  ['STRUCTURAL_MEMBER', 'FLAT_ROOF'],
  ['PERGOLA_MEMBER', 'WALL_MAIN'],
  ['PERGOLA_MEMBER', 'WALL_SECONDARY'],
  ['PERGOLA_MEMBER', 'ROOF_MAIN'],
  ['PERGOLA_MEMBER', 'FLAT_ROOF'],
  ['UNKNOWN_ASSEMBLY', 'WALL_MAIN'],
  ['UNKNOWN_ASSEMBLY', 'ROOF_MAIN'],
  ['UNKNOWN_ASSEMBLY', 'FLAT_ROOF'],
]

export const MIN_ADJACENT_LUMINANCE_GAP = 0.06

/** Which groups asked for a feature-edge line: the structural ones. */
export const edgeGroups = (palette: ArchitecturalPalette = ARCHITECTURAL_PALETTE): SemanticGroup[] => SEMANTIC_GROUPS.filter((g) => palette[g].edge === 'SOFT')

// ---------------------------------------------------------------------------
// Colour arithmetic
// ---------------------------------------------------------------------------

/** `#rrggbb` -> [r, g, b] in 0..255. Throws on anything else: a palette is code. */
export function parseHex(color: string): [number, number, number] {
  const m = /^#([0-9a-f]{6})$/i.exec(color)
  if (!m) throw new Error(`not an #rrggbb colour: ${color}`)
  const n = parseInt(m[1], 16)
  return [(n >> 16) & 0xff, (n >> 8) & 0xff, n & 0xff]
}

const srgbToLinear = (c: number): number => {
  const v = c / 255
  return v <= 0.04045 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4
}

/** WCAG relative luminance, 0 (black) to 1 (white). */
export function relativeLuminance(color: string): number {
  const [r, g, b] = parseHex(color)
  return 0.2126 * srgbToLinear(r) + 0.7152 * srgbToLinear(g) + 0.0722 * srgbToLinear(b)
}

const colorDistance = (a: string, b: string): number => {
  const [ar, ag, ab] = parseHex(a)
  const [br, bg, bb] = parseHex(b)
  return Math.hypot(ar - br, ag - bg, ab - bb)
}

// ---------------------------------------------------------------------------
// Tone hints
// ---------------------------------------------------------------------------

export type Tone = 'LIGHT' | 'MID' | 'DARK' | 'WARM' | 'COOL'

export type ToneHints = Partial<Record<SemanticGroup, Tone>>

/**
 * The palette's own variants of each tone family. A hint never introduces a
 * colour the palette does not already have: it moves a group onto another
 * rung of the same ladder, so the result stays one coherent palette.
 */
export const TONE_FAMILIES: Record<Tone, readonly SemanticGroup[]> = {
  LIGHT: ['ROOF_TRIM', 'WALL_MAIN', 'WALL_INTERIOR'],
  MID: ['SLAB', 'BALCONY_SLAB', 'STAIR', 'FACADE_FRAME', 'TERRACE_SURFACE', 'WALL_SECONDARY'],
  DARK: ['CHIMNEY', 'FLAT_ROOF', 'GARAGE_DOOR', 'ROOFLIGHT', 'ROOF_MAIN', 'RAILING', 'WINDOW_FRAME'],
  WARM: ['WALL_MAIN', 'TERRACE_SURFACE', 'CHIMNEY', 'DOOR'],
  COOL: ['WINDOW_GLASS', 'GARAGE_DOOR', 'ROOFLIGHT', 'RAILING'],
}

/**
 * Shift the hinted groups to the nearest variant of their tone family.
 *
 * Pure: a new palette is returned and the input is untouched. Only `color`
 * moves; opacity, roughness, metalness and the edge treatment are the
 * group's own. A hint that agrees with the palette is a no-op, since the
 * group's own colour is then the nearest member of the family.
 */
export function applyToneHints(palette: ArchitecturalPalette, hints: ToneHints | undefined): ArchitecturalPalette {
  const out = { ...palette }
  for (const group of SEMANTIC_GROUPS) {
    const tone = hints?.[group]
    if (!tone) continue
    // Neighbours as they stand now (earlier hints applied): a hint may not
    // move a group into a neighbour's luminance, or two elements that meet
    // would merge into one — the defect the palette exists to remove.
    const neighbours = ADJACENT_GROUPS.filter(([a, b]) => a === group || b === group).map(([a, b]) => (a === group ? b : a))
    const keepsApart = (color: string): boolean => neighbours.every((n) => Math.abs(relativeLuminance(color) - relativeLuminance(out[n].color)) >= MIN_ADJACENT_LUMINANCE_GAP)
    const from = palette[group].color
    const variants = [...new Set(TONE_FAMILIES[tone].map((g) => palette[g].color))].sort((a, b) => colorDistance(from, a) - colorDistance(from, b))
    // The group's own colour, when it is in the family, is its own nearest variant: the hint is a no-op.
    const best = variants.includes(from) ? from : variants.find(keepsApart)
    if (best === undefined) continue
    out[group] = { ...palette[group], color: best }
  }
  return out
}

/**
 * The tone family of a finish colour, by relative luminance alone: the
 * coarse reading a render survives (light, mid, dark), not a hue.
 */
export function toneOfColor(color: string): Tone {
  const l = relativeLuminance(color)
  return l >= 0.45 ? 'LIGHT' : l >= 0.12 ? 'MID' : 'DARK'
}

/** The groups whose rung a model's own finishes may steer. Frames, glass, doors and the rest keep the palette's own. */
export const TONE_HINTABLE_GROUPS: readonly SemanticGroup[] = ['WALL_MAIN', 'WALL_SECONDARY', 'FACADE_FRAME', 'ROOF_MAIN', 'FLAT_ROOF']

// ---------------------------------------------------------------------------
// The bundle's styling block
// ---------------------------------------------------------------------------

export type BundleStyling = {
  palette: typeof ARCHITECTURAL_PALETTE_ID
  groups: ArchitecturalPalette
  toneHints?: ToneHints
}

/** The styling block a bundle carries: the shared palette, hints applied. */
export function bundleStyling(toneHints?: ToneHints): BundleStyling {
  const hasHints = toneHints !== undefined && Object.keys(toneHints).length > 0
  return {
    palette: ARCHITECTURAL_PALETTE_ID,
    groups: hasHints ? applyToneHints(ARCHITECTURAL_PALETTE, toneHints) : { ...ARCHITECTURAL_PALETTE },
    ...(hasHints ? { toneHints: { ...toneHints } } : {}),
  }
}
