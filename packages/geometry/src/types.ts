/**
 * Output contract of the geometry compiler.
 *
 * Every triangle the viewer ever draws is inside a `CompiledMesh`, and every
 * mesh names the semantic object it belongs to. That is the trace from
 * rendered geometry back to the CanonicalBuildingModel: a picked mesh resolves
 * to `objectId` without parsing any name.
 *
 * Coordinates are the model's world frame (x right, y up, z into the
 * building). Triangles are wound so that `(b - a) x (c - a)` points out of the
 * material; a renderer working in a right-handed frame mirrors z and swaps b/c.
 */
import type { SemanticKind } from '@buildapp/model'

export type Vec3 = { x: number; y: number; z: number }
export type Triangle = { a: Vec3; b: Vec3; c: Vec3 }

export type GeometryPart =
  | 'WALL'
  | 'WALL_REVEAL'
  | 'WINDOW_FRAME'
  | 'WINDOW_GLASS'
  | 'WINDOW_MULLION'
  | 'DOOR_FRAME'
  | 'DOOR_LEAF'
  | 'DOOR_GLASS'
  | 'DOOR_PANEL'
  | 'DOOR_HANDLE'
  /** v3.55.2: the handle on an opening window or rooflight sash, metal like a door's. */
  | 'WINDOW_HANDLE'
  | 'SLAB'
  | 'ROOF'
  | 'ROOF_REVEAL'
  | 'ROOFLIGHT_FRAME'
  | 'ROOFLIGHT_GLASS'
  | 'BALCONY'
  | 'RAILING_POST'
  | 'RAILING_RAIL'
  | 'RAILING_INFILL'
  | 'CHIMNEY'
  | 'ROOM_FLOOR'
  | 'STAIR_PLACEHOLDER'
  | 'STAIR_STEP'
  | 'SURFACE_REGION'
  | 'LINEAR_SOLID'
  /** A terrace platform: an exterior floor at or near the ground datum, distinct from a slab. */
  | 'TERRACE'
  /** v3.55.4: a terrace's covering laid as pieces (boards, slabs), non-structural, on the platform. */
  | 'TERRACE_COVER'
  /** A roof edge member compiled with its roof: a verge board along a rake or a fascia along an eave. */
  | 'ROOF_TRIM'
  /** v3.60.0: a roof module's rafters and trimmers (`Roof.assembly`), under the roof's plane; each a closed solid. */
  | 'ROOF_RAFTER'
  /** v3.60.0: a roof module's battens, on the roof's plane under the covering's courses; each a closed solid. */
  | 'ROOF_BATTEN'
  /** v3.60.0: a roof module's sheet metal: the verge flashings and the ridge capping. */
  | 'ROOF_FLASHING'
  /** One planar roof surface of a roof stated as a plane graph (1.6.0). */
  | 'ROOF_PLANE'
  /** A vertical wall panel: a dormer cheek, a parapet run, a gable infill. */
  | 'WALL_PANEL'
  /** A landing, a porch, a ramp, a plinth. */
  | 'PLATFORM'
  /** An exterior step run, never an interior stair. */
  | 'STEP_RUN'
  /** The restrained generic representation of an unknown architectural assembly: only what was observed. */
  | 'UNKNOWN_ASSEMBLY'

export type CompiledMesh = {
  /** The semantic object this geometry belongs to; what selection resolves to. */
  objectId: string
  objectKind: SemanticKind
  part: GeometryPart
  /** The level the object stands on, for storey isolation. */
  levelId?: string
  /**
   * The closed solid these triangles are part of. Wall faces and the reveals
   * lining that wall's openings share the wall's id here, so `solidId` groups
   * exactly the triangles a closed-surface oracle should see together.
   */
  solidId: string
  /** For reveals and fills: the wall that hosts the opening (for a multi-leaf opening, the leaf this reveal lines). */
  hostWallId?: string
  /** For roof reveals and rooflight fills: the roof that hosts the roof opening. */
  hostRoofId?: string
  /** For reveals and fills: the opening (a wall opening or a roof opening). */
  openingId?: string
  /** Structural solids take part in duplicate-volume checks; markers and glazing do not. */
  structural: boolean
  materialId?: string
  /** 1439: these triangles of a wall's face are finished by this region: the finish is a part of the face, not a thing before it. */
  surfaceRegionId?: string
  triangles: Triangle[]
  /**
   * v3.55: how these triangles move when the owner opens the element (a sash, a leaf with its pane and handle, a
   * sectional door's sections). Present only on the moving pieces of a joinery module; every mesh of one `group` of an
   * object moves together. The compiler states the motion; a viewer plays it and infers nothing.
   */
  motion?: MeshMotion
}

/**
 * The motion of a moving piece, in the model's world frame. Exactly one of `rotate`, `translate`, `fold`:
 * - `rotate`: about the line through `origin` along unit `axis`, by `degrees` (right-hand rule) when fully open;
 * - `translate`: first `step` (out of the pane's plane), then `travel` (along it), both in full when fully open;
 * - `fold`: the piece shrinks towards world y = `top` to `keep` of its height (sections rolling up into the head).
 */
export type MeshMotion = {
  group: number
  operation: 'SWING' | 'TURN' | 'TILT' | 'SLIDING' | 'ROLL_UP' | 'CENTRE_PIVOT' | 'TOP_HUNG'
  rotate?: { origin: Vec3; axis: Vec3; degrees: number }
  translate?: { step: Vec3; travel: Vec3 }
  fold?: { top: number; keep: number }
  /**
   * v3.55.3: a sectional door's section on its track — up the opening (`up`, `height` metres from `origin`, the door's
   * bottom on its axis) and on under the ceiling (`inward`); the section's bottom starts `start` metres up the track
   * and it is `size` tall. Fully open, every section has moved `height` along the track: the door lies under the
   * ceiling. A viewer places the section's two ends on the path and turns it between them.
   */
  track?: { origin: Vec3; up: Vec3; inward: Vec3; height: number; start: number; size: number }
  /**
   * v3.55.4: a turn-tilt sash's second way of opening (`operation` names it): a balcony door turns first and tilts
   * second, a window tilts first and turns second. A viewer plays one of the two per opening, never both at once.
   */
  alternate?: { operation: 'TURN' | 'TILT'; rotate: { origin: Vec3; axis: Vec3; degrees: number } }
  /**
   * v3.58.0 (OWNER: "dodaj animację naciskania klamek, oraz na oknach też ruch tej rączki okiennej"): this piece is
   * a handle's lever. Before its group opens it turns about the line through `origin` along unit `axis` by `degrees`
   * (right-hand rule), in the group's own closed position — a door's lever pressed down, a window's handle turned.
   * `returns`: a sprung lever, let go once the leaf is on its way (a door's); absent, it stays turned while the sash
   * is open (a window's). A viewer plays it over the first part of the opening; the rest of the group waits for it.
   */
  lever?: { origin: Vec3; axis: Vec3; degrees: number; returns?: true }
}

export type CompileDiagnosticCode =
  | 'MODEL_INVALID'
  | 'UNKNOWN_LEVEL'
  | 'WALL_TOP_BELOW_BASE'
  | 'WALL_CONSUMED'
  | 'WALL_NOT_UNDER_ROOF'
  | 'OPENING_ABOVE_WALL_TOP'
  | 'OPENING_OPEN_END_UNSUPPORTED'
  | 'OPENING_NOT_CUT'
  | 'FILL_WITHOUT_OPENING'
  | 'POLYGON_NOT_TRIANGULATED'
  | 'ROOF_OPENING_NOT_CUT'
  | 'STAIR_NOT_LAID_OUT'
  | 'LINEAR_SOLID_DEGENERATE'
  | 'ROOF_PLANE_NOT_TRIANGULATED'
  | 'PLATFORM_NOT_TRIANGULATED'
  | 'STEP_RUN_NOT_COMPILED'
  | 'UNKNOWN_ASSEMBLY_NOT_RENDERED'

export type CompileDiagnostic = {
  code: CompileDiagnosticCode
  severity: 'ERROR' | 'WARNING'
  message: string
  objectId?: string
}

export type Bounds = { min: Vec3; max: Vec3 }

export type CompiledScene = {
  modelId: string
  meshes: CompiledMesh[]
  diagnostics: CompileDiagnostic[]
  bounds: Bounds | null
  stats: { triangleCount: number; meshCount: number; objectCount: number }
}

export const v3 = (x: number, y: number, z: number): Vec3 => ({ x, y, z })
export const sub = (a: Vec3, b: Vec3): Vec3 => ({ x: a.x - b.x, y: a.y - b.y, z: a.z - b.z })
export const add = (a: Vec3, b: Vec3): Vec3 => ({ x: a.x + b.x, y: a.y + b.y, z: a.z + b.z })
export const scale = (a: Vec3, s: number): Vec3 => ({ x: a.x * s, y: a.y * s, z: a.z * s })
export const dot = (a: Vec3, b: Vec3): number => a.x * b.x + a.y * b.y + a.z * b.z
export const cross = (a: Vec3, b: Vec3): Vec3 => ({ x: a.y * b.z - a.z * b.y, y: a.z * b.x - a.x * b.z, z: a.x * b.y - a.y * b.x })
export const length = (a: Vec3): number => Math.hypot(a.x, a.y, a.z)
export const normalize = (a: Vec3): Vec3 => {
  const l = length(a)
  return l > 0 ? scale(a, 1 / l) : a
}

/** Formula normal `(b - a) x (c - a)` of a triangle, not normalised. */
export const triangleNormal = (t: Triangle): Vec3 => cross(sub(t.b, t.a), sub(t.c, t.a))

export function boundsOfTriangles(tris: readonly Triangle[], into?: Bounds): Bounds | null {
  let b = into ?? null
  for (const t of tris) {
    for (const p of [t.a, t.b, t.c]) {
      if (!b) b = { min: { ...p }, max: { ...p } }
      else {
        b.min.x = Math.min(b.min.x, p.x)
        b.min.y = Math.min(b.min.y, p.y)
        b.min.z = Math.min(b.min.z, p.z)
        b.max.x = Math.max(b.max.x, p.x)
        b.max.y = Math.max(b.max.y, p.y)
        b.max.z = Math.max(b.max.z, p.z)
      }
    }
  }
  return b
}
