/**
 * v3.55 stage A: the joinery module every window, door and rooflight IS, read off what the model already states —
 * one general rule for every house, never a list of elements of one.
 *
 * Precision before reach: a module names only what the model says. A window opens as the model names how its panes
 * open (`operations`, read from the source by the analyzer or its consultant).
 * v3.64.2 (OWNER: "domy z API nie miały działających otwieranych okien i drzwi"): a window whose panes are NOT named
 * is no longer left fixed by default — on houses read through the API nearly no window names its panes, so nearly no
 * window opened. An ordinary pane (a level head, at most `ASSUMED_SASH_MAX_PANE` wide) is given the commonest sash —
 * TURN_TILT in a window, TURN in one that reaches the floor — as a DISPLAY_ASSUMPTION, said so in `because`. Kept
 * fixed: a shaped head (raked or gable glazing), a pane wider than that, and every pane the model states FIXED. A
 * window that already carries a module keeps it, except a WINDOW_FIXED with no stated panes, which the earlier rule
 * assigned for want of a statement: it is derived again. A door's module follows from its stated usage, its assembly and
 * its host wall (exterior or interior). A rooflight in a pitched roof is a ROOFLIGHT; its opening style is the
 * catalogue's default (CENTRE_PIVOT) unless already stated. An element that already names a module keeps it.
 */
import type { CanonicalBuildingModel, Door, Rooflight, Window } from './schema.js'
import type { Module, SashOperation } from './modules.js'
import { beamsAlong } from './roof-bands.js'

export type JoineryAssignment = { elementId: string; module: Module; because: string }

const OPERATION_OF: Record<string, SashOperation> = { FIXED: 'FIXED', SLIDING: 'SLIDING', TILT: 'TILT', TURN_TILT: 'TURN_TILT' }

/** v3.64.2: the widest pane given an assumed sash; a wider one is fixed glazing (a picture window, a glass wall). */
export const ASSUMED_SASH_MAX_PANE = 1.2

export function windowModule(w: Window, reachesFloor: boolean, opening?: { width: number; head?: unknown }): { module: Module; because: string; divisions?: number } {
  const panes = w.mullions ? w.mullions.length + 1 : w.divisions
  const ops = w.operations && w.operations.length === panes ? w.operations.map((o) => OPERATION_OF[o] ?? 'FIXED') : undefined
  if (!ops) return assumedWindowModule(panes, reachesFloor, opening)
  if (ops.every((o) => o === 'FIXED')) return { module: { type: 'WINDOW_FIXED' }, because: 'every pane is stated fixed' }
  const sashes = ops.map((operation) => ({ operation }))
  if (ops.includes('SLIDING') && ops.includes('FIXED')) return { module: { type: 'SLIDING_HS', sashes: sashes.map((s) => (s.operation === 'SLIDING' ? s : { operation: 'FIXED' as const })) }, because: 'a sliding pane over a fixed one is stated' }
  const clean = sashes.map((s) => (s.operation === 'SLIDING' ? { operation: 'FIXED' as const } : s))
  return { module: { type: reachesFloor ? 'BALCONY_DOOR' : 'WINDOW_SASH', sashes: clean }, because: reachesFloor ? 'opening panes are stated and the opening reaches the floor' : 'opening panes are stated' }
}

/** v3.64.2: an undivided window up to this wide (not reaching the floor) is two sashes behind a central mullion. */
export const ASSUMED_TWO_SASH_MAX = 2.4
/** v3.64.2: floor-length panes up to this wide are a lift-and-slide door (one pane slides over the next). */
export const ASSUMED_SLIDING_MAX_PANE = 2.6

/** v3.64.2: no pane named — the commonest joinery for its size, as a display assumption; shaped or very wide glazing fixed. */
function assumedWindowModule(panes: number, reachesFloor: boolean, opening?: { width: number; head?: unknown }): { module: Module; because: string; divisions?: number } {
  if (!opening) return { module: { type: 'WINDOW_FIXED' }, because: 'no pane is stated to open and the opening is not known' }
  if (opening.head) return { module: { type: 'WINDOW_FIXED' }, because: 'no pane is stated to open; a shaped head (raked or gable glazing) is fixed glazing' }
  const paneWidth = opening.width / Math.max(1, panes)
  const assumed = 'DISPLAY_ASSUMPTION: no pane is stated;'
  if (paneWidth <= ASSUMED_SASH_MAX_PANE) {
    const operation = reachesFloor ? ('TURN' as const) : ('TURN_TILT' as const)
    return { module: { type: reachesFloor ? 'BALCONY_DOOR' : 'WINDOW_SASH', sashes: Array.from({ length: panes }, () => ({ operation })) }, because: `${assumed} an ordinary pane opens ${operation} (the commonest sash)` }
  }
  if (!reachesFloor && panes === 1 && opening.width <= ASSUMED_TWO_SASH_MAX) {
    return { module: { type: 'WINDOW_SASH', sashes: [{ operation: 'TURN_TILT' }, { operation: 'TURN_TILT' }] }, divisions: 2, because: `${assumed} an undivided window ${opening.width.toFixed(2)} m wide is two TURN_TILT sashes behind a central mullion (the commonest)` }
  }
  if (reachesFloor && panes >= 2 && paneWidth <= ASSUMED_SLIDING_MAX_PANE) {
    return { module: { type: 'SLIDING_HS', sashes: Array.from({ length: panes }, (_, i) => ({ operation: i === 0 ? ('SLIDING' as const) : ('FIXED' as const) })) }, because: `${assumed} floor-length panes ${paneWidth.toFixed(2)} m wide are a lift-and-slide door, the near pane sliding over the next` }
  }
  return { module: { type: 'WINDOW_FIXED' }, because: `no pane is stated to open; panes ${paneWidth.toFixed(2)} m wide are fixed glazing` }
}

/**
 * Stage B2 (A2 audit: 26 ENTRANCE_DOOR modules on 7 houses, among them 4.6 and 5.6 m "doors" on an attic): an entrance
 * door stands on the ground storey and is a door's width. An exterior door on a storey above the ground one opens onto a
 * balcony or a terrace; one wider than `ENTRANCE_DOOR_MAX_WIDTH` (a leaf with one sidelight) is a glazed pair to a terrace.
 * Both are a BALCONY_DOOR. A usage the source states (ENTRANCE) is kept.
 */
export const ENTRANCE_DOOR_MAX_WIDTH = 1.5
/** A storey whose floor stands this far (m) above the ground storey's is not the ground storey. */
export const ABOVE_GROUND_STOREY_M = 1.2

export function doorModule(d: Door, exterior: boolean, where?: { aboveGroundM: number; widthM: number }): { module: Module; because: string } {
  const panels = d.assembly?.panels ?? []
  if (d.usage === 'GARAGE' || (panels.length > 0 && panels.every((p) => p.kind === 'PANEL'))) return { module: { type: 'GARAGE_SECTIONAL' }, because: d.usage === 'GARAGE' ? 'stated a garage door' : 'an assembly of solid panels alone' }
  if (d.usage === 'INTERIOR' || !exterior) return { module: { type: 'INTERIOR_DOOR' }, because: d.usage === 'INTERIOR' ? 'stated an interior door' : 'its wall is interior' }
  if (d.usage === 'TERRACE') return { module: { type: 'BALCONY_DOOR' }, because: 'stated a terrace door' }
  if (d.usage !== 'ENTRANCE' && where && where.aboveGroundM >= ABOVE_GROUND_STOREY_M) return { module: { type: 'BALCONY_DOOR' }, because: `an exterior door on a storey ${where.aboveGroundM.toFixed(2)} m above the ground storey opens onto a balcony or a terrace, not an entrance` }
  if (d.usage !== 'ENTRANCE' && where && where.widthM > ENTRANCE_DOOR_MAX_WIDTH) return { module: { type: 'BALCONY_DOOR' }, because: `an exterior door ${where.widthM.toFixed(2)} m wide is a glazed pair to the floor, wider than an entrance door with one sidelight (${ENTRANCE_DOOR_MAX_WIDTH} m)` }
  return { module: { type: 'ENTRANCE_DOOR' }, because: d.usage === 'ENTRANCE' ? 'stated the entrance' : 'a hinged door in an exterior wall of the ground storey' }
}

export function rooflightModule(r: Rooflight): { module: Module; because: string } {
  return { module: r.module ?? { type: 'ROOFLIGHT', rooflight: 'CENTRE_PIVOT' }, because: r.module ? 'stated' : 'a rooflight; the catalogue default opening' }
}

/** The model with a module on every window, door and rooflight that has none, and what was assigned and why. */
export function assignJoineryModules(model: CanonicalBuildingModel): { model: CanonicalBuildingModel; assigned: JoineryAssignment[] } {
  const assigned: JoineryAssignment[] = []
  const openings = new Map(model.openings.map((o) => [o.id, o]))
  const walls = new Map(model.walls.map((w) => [w.id, w]))
  const windows = model.windows.map((w) => {
    // a module stated by the source or a consultant stays; the earlier rule's "fixed for want of a statement" is derived again
    if (w.module && !(w.module.type === 'WINDOW_FIXED' && !w.operations)) return w
    const o = openings.get(w.openingId)
    const { module, because, divisions } = windowModule(w, !!o && o.sill <= 0.05, o)
    if (w.module && module.type === 'WINDOW_FIXED') return w
    assigned.push({ elementId: w.id, module, because })
    return divisions ? { ...w, module, divisions } : { ...w, module }
  })
  // the ground storey: the level standing nearest ±0 among those not below ground (a basement is not it)
  const levels = new Map(model.levels.map((l) => [l.id, l]))
  const atGround = model.levels.filter((l) => l.elevation >= -0.5)
  const groundElevation = (atGround.length > 0 ? atGround : model.levels).reduce<number | undefined>((g, l) => (g === undefined || Math.abs(l.elevation) < Math.abs(g) ? l.elevation : g), undefined)
  const doors = model.doors.map((d) => {
    if (d.module) return d
    const o = openings.get(d.openingId)
    const wall = o ? walls.get(o.wallId) : undefined
    const level = wall ? levels.get(wall.levelId) : undefined
    const where = o && level && groundElevation !== undefined ? { aboveGroundM: level.elevation - groundElevation, widthM: o.width } : undefined
    const { module, because } = doorModule(d, wall?.kind !== 'INTERIOR', where)
    assigned.push({ elementId: d.id, module, because })
    return { ...d, module }
  })
  const rooflights = model.rooflights.map((r) => {
    if (r.module) return r
    const { module, because } = rooflightModule(r)
    assigned.push({ elementId: r.id, module, because })
    return { ...r, module }
  })
  if (assigned.length === 0) return { model, assigned }
  return { model: { ...model, windows, doors, rooflights }, assigned }
}

/**
 * v3.55.3: a chimney the model states is finished as a chimney is — a cap overhanging its shaft round an open flue, and
 * a liner pot — not left a plain block. The sizes are display assumptions (no source here gives them); the flue is
 * kept within the stack's smaller side. A chimney that states its crown keeps it.
 */
export const CHIMNEY_CROWN_DEFAULT = { overhang: 0.04, thickness: 0.08, flue: 0.2, pot: 0.08 } as const

export function assignChimneyCrowns(model: CanonicalBuildingModel): { model: CanonicalBuildingModel; crowned: string[] } {
  const crowned: string[] = []
  const chimneys = model.chimneys.map((c) => {
    if (c.crown) return c
    const side = Math.min(c.footprint.maxX - c.footprint.minX, c.footprint.maxZ - c.footprint.minZ)
    if (side < 0.3 || c.height < 1) return c
    crowned.push(c.id)
    return { ...c, crown: { ...CHIMNEY_CROWN_DEFAULT, flue: Math.min(CHIMNEY_CROWN_DEFAULT.flue, Math.round(side * 0.45 * 1000) / 1000) } }
  })
  return crowned.length === 0 ? { model, crowned } : { model: { ...model, chimneys }, crowned }
}

/**
 * v3.55.4 (OWNER: "deski na tarasie każda pojedynczo — API podaje wymiar i współrzędne tarasu, analizator modułowo
 * tworzy wszystko"): every terrace whose surface or material says decking or paving gets its covering as pieces. The
 * pieces' sizes are the catalogue's display assumptions (a 140 mm board with a 7 mm gap, 25 mm thick, butt joints
 * every 2.4 m; a 600 mm slab with a 5 mm joint, 30 mm thick); they run along the terrace's longest edge (snapped to
 * the nearer plan axis). A terrace too thin to take the covering keeps a plain platform.
 */
/**
 * v3.55.9 (OWNER: "z daleka się zlewa, nie widać desek — to miniaturka domu, deski mogą być większe i przerwy większe"):
 * the board is a DISPLAY_ASSUMPTION drawn at the scale the house is looked at — a model on the table, not a site
 * survey — so a board is 26 cm across with a 2.2 cm open joint and 4 cm thick, and reads as a board from the whole
 * house's distance. A size the source gives (SET_TERRACE) still wins.
 * v3.60.0 (OWNER on APK 1377: "jeszcze większe deski i przerwy, aby z daleka było widać, że to taras z desek …
 * obramówka tarasu z deski całej wzdłuż"): 34 cm boards with a 3.5 cm joint, 4.5 cm thick, inside a border board of
 * the same width along every edge.
 */
export const TERRACE_COVER_DEFAULT = {
  BOARDS: { kind: 'BOARDS', width: 0.34, length: 3.6, gap: 0.035, thickness: 0.045, border: 0.34 },
  SLABS: { kind: 'SLABS', width: 0.6, length: 0.6, gap: 0.005, thickness: 0.03 },
} as const

export function assignTerraceCovers(model: CanonicalBuildingModel): { model: CanonicalBuildingModel; covered: string[] } {
  const covered: string[] = []
  const finish = new Map(model.materials.map((m) => [m.id, m.finishClass]))
  const terraces = model.terraces.map((t) => {
    if (t.cover) return t
    const f = t.materialId ? finish.get(t.materialId) : undefined
    const kind = t.surface === 'DECK' || f === 'DECK_BOARDS' ? 'BOARDS' : t.surface === 'PAVED' || f === 'PAVING' ? 'SLABS' : undefined
    if (!kind) return t
    const spec = TERRACE_COVER_DEFAULT[kind]
    if (t.thickness <= spec.thickness * 2) return t
    // the longest edge's direction, snapped to the nearer plan axis
    let best = 0
    let along: 'X' | 'Z' = 'X'
    for (let i = 0; i < t.polygon.length; i++) {
      const p = t.polygon[i]
      const q = t.polygon[(i + 1) % t.polygon.length]
      const dx = q.x - p.x
      const dz = q.z - p.z
      const len = Math.hypot(dx, dz)
      if (len > best) {
        best = len
        along = Math.abs(dx) >= Math.abs(dz) ? 'X' : 'Z'
      }
    }
    covered.push(t.id)
    return { ...t, cover: { ...spec, along } }
  })
  return covered.length === 0 ? { model, covered } : { model: { ...model, terraces }, covered }
}

/**
 * v3.60.0: the roof modules' catalogue. One entry so far. Sizes are DISPLAY_ASSUMPTIONs at the scale the house is
 * looked at (a model on the table): rafters 7 × 16 cm about 0.8 m apart, battens 5 × 3 cm, a 30 × 42 cm tile showing
 * 33 cm, an 11 cm verge flashing turned 13 cm down the gable, a ridge capping 14 cm down each slope.
 */
export const ROOF_ASSEMBLY_CATALOGUE = {
  RAFTER_TILED: {
    module: 'RAFTER_TILED',
    rafter: { width: 0.07, depth: 0.16, spacing: 0.8 },
    batten: { width: 0.05, height: 0.03 },
    covering: { kind: 'TILE', width: 0.3, length: 0.42, exposure: 0.33 },
    verge: { kind: 'FLASHING', lap: 0.11, drop: 0.13 },
    ridge: { kind: 'CAPPING', lap: 0.14 },
  },
} as const
/** v3.60.0: the catalogue's entries by name, for a reader's operation (`SET_ROOF_MODULE`). */
export const ROOF_MODULE_TYPES = ['RAFTER_TILED'] as const
/** v3.60.0: the flattest roof a tiled module is given to (a flatter one is a membrane roof). */
export const ROOF_ASSEMBLY_MIN_PITCH_DEG = 12

/**
 * v3.60.0 (a delivered rule): a pitched roof that states no module is a RAFTER_TILED one — the house's roof is built,
 * not a plate. A roof thinner than its rafters keeps its plate (the members would stand out of it), and so does a
 * flat roof (its edge is a parapet's: `assignParapetCopings`).
 */
export function assignRoofAssemblies(model: CanonicalBuildingModel): { model: CanonicalBuildingModel; assembled: string[] } {
  const assembled: string[] = []
  const spec = ROOF_ASSEMBLY_CATALOGUE.RAFTER_TILED
  const roofs = model.roofs.map((r) => {
    if (r.assembly || r.kind === 'FLAT' || r.pitchDeg < ROOF_ASSEMBLY_MIN_PITCH_DEG || r.thickness < spec.rafter.depth) return r
    assembled.push(r.id)
    return { ...r, assembly: { ...spec, rafter: { ...spec.rafter }, batten: { ...spec.batten }, covering: { ...spec.covering }, verge: { ...spec.verge }, ridge: { ...spec.ridge } } }
  })
  // Stage R: a roof of planes (a ROOF assembly) is built the same way — every plane pitched as a tiled roof is and deep
  // enough for its rafters — and its valleys are lined (`ROOF_VALLEY_FLASHING`)
  const planeById = new Map(model.roofPlanes.map((p) => [p.id, p]))
  let changed = false
  // stage H7: a dormer's own small roof is laid by the roof that holds the dormer (its module), never as a roof of its own
  const dormerRoofs = new Set(model.assemblies.flatMap((a) => (a.kind === 'DORMER' && a.localRoofAssemblyId ? [a.localRoofAssemblyId] : [])))
  const assemblies = model.assemblies.map((a) => {
    if (a.kind !== 'ROOF' || a.module || dormerRoofs.has(a.id)) return a
    const planes = a.planeIds.map((id) => planeById.get(id))
    if (planes.length === 0 || planes.some((p) => !p || p.pitchDeg < ROOF_ASSEMBLY_MIN_PITCH_DEG || p.thickness < spec.rafter.depth)) return a
    assembled.push(a.id)
    changed = true
    const hasValley = model.roofEdges.some((e) => e.kind === 'VALLEY' && a.edgeIds.includes(e.id))
    return { ...a, module: { ...spec, rafter: { ...spec.rafter }, batten: { ...spec.batten }, covering: { ...spec.covering }, verge: { ...spec.verge }, ridge: { ...spec.ridge }, ...(hasValley ? { valley: { ...ROOF_VALLEY_FLASHING } } : {}) } }
  })
  if (assembled.length === 0) return { model, assembled }
  return { model: { ...model, roofs, ...(changed ? { assemblies } : {}) }, assembled }
}

/** Stage R: the sheet lining a valley of a roof of planes, 15 cm up each slope from the crease (a display assumption). */
export const ROOF_VALLEY_FLASHING = { kind: 'FLASHING', lap: 0.15 } as const

/** v3.55.4: the furthest a flat roof's edge band may stop below its parapet walls' top and still be meant to meet it. */
export const PARAPET_BAND_SNAP_M = 0.1

/**
 * v3.55.4 (audit: a 5.6 cm step at the corners of a flat-roofed body): a flat roof's fascia band that stops within
 * `PARAPET_BAND_SNAP_M` below the top of the walls standing on its footprint's edge (its parapet) is carried up to that
 * top — the two are one parapet edge, read from two drawings a few centimetres apart. Its bottom stays where it is.
 */
export function alignParapetBands(model: CanonicalBuildingModel): { model: CanonicalBuildingModel; aligned: string[] } {
  const aligned: string[] = []
  const elevation = new Map(model.levels.map((l) => [l.id, l.elevation]))
  const roofs = model.roofs.map((r) => {
    const fascia = r.edgeMembers?.fascia
    if (r.kind !== 'FLAT' || !fascia) return r
    const base = elevation.get(r.levelId) ?? 0
    const fp = r.footprint
    const onEdge = (x: number, z: number): boolean => {
      const inX = x >= fp.minX - 0.05 && x <= fp.maxX + 0.05
      const inZ = z >= fp.minZ - 0.05 && z <= fp.maxZ + 0.05
      return inX && inZ && (Math.abs(x - fp.minX) < 0.6 || Math.abs(x - fp.maxX) < 0.6 || Math.abs(z - fp.minZ) < 0.6 || Math.abs(z - fp.maxZ) < 0.6)
    }
    const bandTop = base + r.eaveOffset + fascia.topOffset
    // the body's own parapet walls: on the roof's level, standing on its edge, their top just over the band's (a taller
    // neighbour — the main house's wall along a party edge — is not this roof's parapet)
    const tops = model.walls
      .filter((w) => w.kind === 'EXTERIOR' && w.levelId === r.levelId && onEdge(w.start.x, w.start.z) && onEdge(w.end.x, w.end.z))
      .map((w) => (elevation.get(w.levelId) ?? 0) + w.baseOffset + w.height)
      .filter((t) => t > bandTop && t - bandTop <= PARAPET_BAND_SNAP_M)
    if (tops.length === 0) return r
    const wallTop = Math.max(...tops)
    const d = wallTop - bandTop
    if (!(d > 1e-4 && d <= PARAPET_BAND_SNAP_M)) return r
    aligned.push(r.id)
    const r6 = (v: number): number => Math.round(v * 1e6) / 1e6
    return { ...r, edgeMembers: { ...r.edgeMembers, fascia: { ...fascia, topOffset: r6(fascia.topOffset + d), height: r6(fascia.height + d) } } }
  })
  return aligned.length === 0 ? { model, aligned } : { model: { ...model, roofs }, aligned }
}

/** v3.59.0: a parapet coping's height where nothing says otherwise, and how far it stands proud of the faces it caps (display assumptions: folded sheet metal). */
export const COPING_HEIGHT_M = 0.04
export const COPING_OVERHANG_M = 0.015
/** v3.59.0: how far over the parapet's top the coping's own top stands (the sheet's fold). */
export const COPING_RISE_M = 0.006

/**
 * v3.59.0 (OWNER, APK 1376: "ten gruby pasek nad garażem to tak naprawdę jest blacha … elewacja jest w linii z
 * kontynuacją na domu, tylko tam jest blacha górą"): the top of a flat roof's parapet is a sheet-metal COPING, an
 * element of its own, and the render under it ends where the coping begins.
 *
 * The parapet of a flat roof is its edge band and the walls standing on its edge (the walls `alignParapetBands`
 * reads). Round the outside of that parapet — never where it abuts something taller, never on the roof's own side —
 * runs a SKIRT of sheet metal, `COPING_OVERHANG_M` proud of the face, and over its top lies a CAP, `COPING_RISE_M`
 * thick: members of role COPING in the roof's material. They lie against the parapet, not in it. Where a balcony
 * adjoins the roof with its top no more than `PARAPET_BAND_SNAP_M` under the parapet's, the skirt comes down to the
 * balcony's top — the render of the two then meets in ONE line and what stands above it is metal, not a taller band
 * of render; otherwise the skirt is `COPING_HEIGHT_M` tall. Nothing of the parapet moves. Parapets square to the
 * model's axes only (another is left as it is). Idempotent.
 */
export function assignParapetCopings(model: CanonicalBuildingModel, /** Flat roofs known to have one though they state no band: it has become a beam of its own. */ known: ReadonlySet<string> = new Set()): { model: CanonicalBuildingModel; coped: string[] } {
  const coped: string[] = []
  const r6 = (v: number): number => Math.round(v * 1e6) / 1e6
  const elevation = new Map(model.levels.map((l) => [l.id, l.elevation]))
  const added: CanonicalBuildingModel['linearSolids'] = []
  type Rect = { x0: number; x1: number; z0: number; z1: number }
  const wallRect = (w: CanonicalBuildingModel['walls'][number]): Rect | undefined => {
    const dx = w.end.x - w.start.x
    const dz = w.end.z - w.start.z
    const L = Math.hypot(dx, dz)
    if (L < 1e-6 || (Math.abs(dx) > 1e-6 && Math.abs(dz) > 1e-6)) return undefined
    // inward of the outer-face line: (-uz, ux)
    const nx = (-dz / L) * w.thickness
    const nz = (dx / L) * w.thickness
    const xs = [w.start.x, w.end.x, w.start.x + nx, w.end.x + nx]
    const zs = [w.start.z, w.end.z, w.start.z + nz, w.end.z + nz]
    return { x0: Math.min(...xs), x1: Math.max(...xs), z0: Math.min(...zs), z1: Math.max(...zs) }
  }
  for (const r of model.roofs) {
    const fascia = r.edgeMembers?.fascia
    if (r.kind !== 'FLAT' || (!fascia && !known.has(r.id)) || !r.materialId) continue
    if (model.linearSolids.some((s) => s.role === 'COPING' && s.hostId === r.id)) continue
    const base = elevation.get(r.levelId) ?? 0
    const fp = r.footprint
    const topOf = (w: CanonicalBuildingModel['walls'][number]): number => (elevation.get(w.levelId) ?? 0) + w.baseOffset + w.height
    const onEdge = (x: number, z: number): boolean => {
      const inX = x >= fp.minX - 0.05 && x <= fp.maxX + 0.05
      const inZ = z >= fp.minZ - 0.05 && z <= fp.maxZ + 0.05
      return inX && inZ && (Math.abs(x - fp.minX) < 0.6 || Math.abs(x - fp.maxX) < 0.6 || Math.abs(z - fp.minZ) < 0.6 || Math.abs(z - fp.maxZ) < 0.6)
    }
    const rising = model.walls.filter((w) => w.kind === 'EXTERIOR' && w.levelId === r.levelId && !w.topProfile && onEdge(w.start.x, w.start.z) && onEdge(w.end.x, w.end.z)).map(topOf).filter((t) => t > base + r.eaveOffset + 0.01 && t < base + r.eaveOffset + 0.9)
    const top = fascia ? base + r.eaveOffset + fascia.topOffset : Math.max(...rising)
    if (!Number.isFinite(top)) continue
    // the parapet in plan: the edge band's strips and the parapet walls
    const d = fascia?.depth ?? 0
    const parts: Rect[] = (fascia?.sides ?? []).map((side) =>
      side === 'MIN_Z' ? { x0: fp.minX, x1: fp.maxX, z0: fp.minZ, z1: fp.minZ + d } : side === 'MAX_Z' ? { x0: fp.minX, x1: fp.maxX, z0: fp.maxZ - d, z1: fp.maxZ } : side === 'MIN_X' ? { x0: fp.minX, x1: fp.minX + d, z0: fp.minZ, z1: fp.maxZ } : { x0: fp.maxX - d, x1: fp.maxX, z0: fp.minZ, z1: fp.maxZ },
    )
    const own = new Set<string>()
    for (const w of model.walls) {
      if (w.kind !== 'EXTERIOR' || w.levelId !== r.levelId || !onEdge(w.start.x, w.start.z) || !onEdge(w.end.x, w.end.z)) continue
      if (Math.abs((elevation.get(w.levelId) ?? 0) + w.baseOffset + w.height - top) > 1e-3) continue
      const rect = wallRect(w)
      if (!rect) continue
      parts.push(rect)
      own.add(w.id)
    }
    // a wall that runs on from one of them past the roof's corner, as high as it, is the same parapet
    for (const w of model.walls) {
      if (fascia || own.has(w.id) || w.kind !== 'EXTERIOR' || w.levelId !== r.levelId || w.topProfile || Math.abs(topOf(w) - top) > 1e-3) continue
      const runsOn = model.walls.some((o) => own.has(o.id) && Math.abs((o.end.x - o.start.x) * (w.end.z - w.start.z) - (o.end.z - o.start.z) * (w.end.x - w.start.x)) < 1e-6 && (Math.hypot(o.start.x - w.end.x, o.start.z - w.end.z) < 0.02 || Math.hypot(o.end.x - w.start.x, o.end.z - w.start.z) < 0.02))
      const rect = runsOn ? wallRect(w) : undefined
      if (!rect) continue
      parts.push(rect)
      own.add(w.id)
    }
    if (parts.length === 0) continue
    // a beam along the edge closes it there, and has its own metal
    const beams = beamsAlong(model, r.id, top).map((s): Rect => {
      const across = Math.abs(s.end.x - s.start.x) > Math.abs(s.end.z - s.start.z)
      const [hx, hz] = across ? [0, s.depth / 2] : [s.depth / 2, 0]
      return { x0: Math.min(s.start.x, s.end.x) - hx, x1: Math.max(s.start.x, s.end.x) + hx, z0: Math.min(s.start.z, s.end.z) - hz, z1: Math.max(s.start.z, s.end.z) + hz }
    })
    // what stands taller beside it: there the parapet ends against a wall or a frame, and has no metal
    const taller: Rect[] = [
      ...model.walls.filter((w) => !own.has(w.id) && (elevation.get(w.levelId) ?? 0) + w.baseOffset + w.height > top + 0.2).flatMap((w) => wallRect(w) ?? []),
      ...model.wallPanels.map((p) => {
        const t = p.thickness
        return { x0: Math.min(p.start.x, p.end.x) - (Math.abs(p.end.x - p.start.x) < 1e-6 ? t : 0), x1: Math.max(p.start.x, p.end.x) + (Math.abs(p.end.x - p.start.x) < 1e-6 ? t : 0), z0: Math.min(p.start.z, p.end.z) - (Math.abs(p.end.z - p.start.z) < 1e-6 ? t : 0), z1: Math.max(p.start.z, p.end.z) + (Math.abs(p.end.z - p.start.z) < 1e-6 ? t : 0) }
      }),
    ]
    const inside = (q: Rect, x: number, z: number): boolean => x > q.x0 && x < q.x1 && z > q.z0 && z < q.z1
    // the line the render ends at: the top of a balcony that adjoins the roof just under the parapet's top
    const lines = model.balconies
      .filter((b) => b.footprint.minX <= fp.maxX + 0.05 && b.footprint.maxX >= fp.minX - 0.05 && b.footprint.minZ <= fp.maxZ + 0.05 && b.footprint.maxZ >= fp.minZ - 0.05)
      .map((b) => (elevation.get(b.levelId) ?? 0) + b.topOffset)
      .filter((y) => top - y > 1e-4 && top - y <= PARAPET_BAND_SNAP_M)
    const bottom = lines.length > 0 ? Math.max(...lines) : top - COPING_HEIGHT_M
    const why = `the sheet-metal coping of the parapet of flat roof ${r.id}: from ${lines.length > 0 ? 'the top of the balcony that adjoins it' : `${COPING_HEIGHT_M} m under its top`} to its top; its height, rise and overhang are display assumptions (v3.59 coping rule)`
    const member = (id: string, x0: number, z0: number, x1: number, z1: number, y: number, width: number, depth: number): void => {
      coped.push(id)
      added.push({ id, levelId: r.levelId, hostId: r.id, role: 'COPING', start: { x: r6(x0), y: r6(y), z: r6(z0) }, end: { x: r6(x1), y: r6(y), z: r6(z1) }, width: r6(width), depth: r6(depth), materialId: r.materialId as string, evidence: { status: 'GEOMETRIC_INFERRED', interpretation: why } })
    }
    // the parapet's cells on the grid of its parts' own edges
    const xs = [...new Set([...parts, ...beams].flatMap((q) => [r6(q.x0), r6(q.x1)]))].sort((a, b) => a - b).filter((v, i, all) => i === 0 || v - all[i - 1] > 1e-5)
    const zs = [...new Set([...parts, ...beams].flatMap((q) => [r6(q.z0), r6(q.z1)]))].sort((a, b) => a - b).filter((v, i, all) => i === 0 || v - all[i - 1] > 1e-5)
    const covered = (i: number, j: number): boolean => i >= 0 && j >= 0 && i + 1 < xs.length && j + 1 < zs.length && parts.some((q) => inside(q, (xs[i] + xs[i + 1]) / 2, (zs[j] + zs[j + 1]) / 2))
    const closed = (i: number, j: number): boolean => covered(i, j) || (i >= 0 && j >= 0 && i + 1 < xs.length && j + 1 < zs.length && beams.some((q) => inside(q, (xs[i] + xs[i + 1]) / 2, (zs[j] + zs[j + 1]) / 2)))
    // the cap: over every cell, a run of cells along x one member
    let caps = 0
    for (let j = 0; j + 1 < zs.length; j++) {
      for (let i = 0; i + 1 < xs.length; i++) {
        if (!covered(i, j)) continue
        let k = i
        while (covered(k + 1, j)) k++
        const [x0, x1, z0, z1] = [xs[i], xs[k + 1], zs[j], zs[j + 1]]
        const y = top + COPING_RISE_M / 2
        if (x1 - x0 >= z1 - z0) member(`${r.id}:coping-cap-${caps++}`, x0, (z0 + z1) / 2, x1, (z0 + z1) / 2, y, COPING_RISE_M, z1 - z0)
        else member(`${r.id}:coping-cap-${caps++}`, (x0 + x1) / 2, z0, (x0 + x1) / 2, z1, y, COPING_RISE_M, x1 - x0)
        i = k
      }
    }
    // the skirt: along every outside edge of the parapet, runs of cell edges joined
    const height = top + COPING_RISE_M - bottom
    const yMid = (top + COPING_RISE_M + bottom) / 2
    const o = COPING_OVERHANG_M
    const free = (x: number, z: number): boolean => !(x > fp.minX + 0.01 && x < fp.maxX - 0.01 && z > fp.minZ + 0.01 && z < fp.maxZ - 0.01) && !taller.some((q) => inside(q, x, z))
    let skirts = 0
    // edges along x: below (towards −z) and above (towards +z) each row
    for (let j = 0; j + 1 < zs.length; j++) for (const [dj, zEdge, out] of [[-1, zs[j], -1], [1, zs[j + 1], 1]] as const) {
      let from: number | undefined
      for (let i = 0; i <= xs.length - 1; i++) {
        const edge = i + 1 < xs.length && covered(i, j) && !closed(i, j + dj) && free((xs[i] + xs[i + 1]) / 2, zEdge + out * 0.05)
        if (edge && from === undefined) from = xs[i]
        if (!edge && from !== undefined) {
          member(`${r.id}:coping-skirt-${skirts++}`, from, zEdge + (out * o) / 2, xs[i], zEdge + (out * o) / 2, yMid, height, o)
          from = undefined
        }
      }
    }
    // edges along z: left (towards −x) and right (towards +x) of each column
    for (let i = 0; i + 1 < xs.length; i++) for (const [di, xEdge, out] of [[-1, xs[i], -1], [1, xs[i + 1], 1]] as const) {
      let from: number | undefined
      for (let j = 0; j <= zs.length - 1; j++) {
        const edge = j + 1 < zs.length && covered(i, j) && !closed(i + di, j) && free(xEdge + out * 0.05, (zs[j] + zs[j + 1]) / 2)
        if (edge && from === undefined) from = zs[j]
        if (!edge && from !== undefined) {
          member(`${r.id}:coping-skirt-${skirts++}`, xEdge + (out * o) / 2, from, xEdge + (out * o) / 2, zs[j], yMid, height, o)
          from = undefined
        }
      }
    }
  }
  if (added.length === 0) return { model, coped: [] }
  return { model: { ...model, linearSolids: [...model.linearSolids, ...added] }, coped }
}

/** v3.55.8: a stair handrail's height over the nosings (a display assumption, the common 0.9 m). */
export const STAIR_BALUSTRADE_HEIGHT_M = 0.9

/**
 * v3.55.8 (OWNER: "wnętrze — elementy modułowe"): a stair whose landings all turn one way has its open side there —
 * the well it climbs round — and gets a balustrade on that side. A straight flight, or one turning both ways, states
 * no side the model can read, and gets none.
 */
export function assignStairBalustrades(model: CanonicalBuildingModel): { model: CanonicalBuildingModel; railed: string[] } {
  const railed: string[] = []
  const stairs = model.stairs.map((s) => {
    if (s.kind !== 'FLIGHTS' || s.balustrade) return s
    const turns = s.segments.flatMap((g) => ((g.kind === 'LANDING' || g.kind === 'WINDER') && g.turn !== 'NONE' ? [g.turn] : []))
    if (turns.length === 0 || turns.some((t) => t !== turns[0])) return s
    railed.push(s.id)
    return { ...s, balustrade: { side: turns[0] as 'LEFT' | 'RIGHT', height: STAIR_BALUSTRADE_HEIGHT_M } }
  })
  return railed.length === 0 ? { model, railed } : { model: { ...model, stairs }, railed }
}

/** v3.55.8: two finishes of one class closer than this (CIE76 ΔE) are one colour read twice. */
export const NEAR_COLOUR_DE = 3.5

const lab = (hex: string): [number, number, number] => {
  const c = [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16) / 255).map((v) => (v <= 0.04045 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4))
  const X = (0.4124 * c[0] + 0.3576 * c[1] + 0.1805 * c[2]) / 0.95047
  const Y = 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2]
  const Z = (0.0193 * c[0] + 0.1192 * c[1] + 0.9505 * c[2]) / 1.08883
  const f = (t: number): number => (t > 216 / 24389 ? Math.cbrt(t) : (841 / 108) * t + 4 / 29)
  return [116 * f(Y) - 16, 500 * (f(X) - f(Y)), 200 * (f(Y) - f(Z))]
}

/**
 * v3.55.8 (audit: the white frame and the white wall meet in one plane in two whites, #ece9e2 and #e8e4dc — a seam
 * where the facade is one surface): materials of one finish class whose colours lie within `NEAR_COLOUR_DE` take the
 * colour of the one more elements use. The ids stay; only the near-duplicate colour goes.
 */
export function unifyNearColours(model: CanonicalBuildingModel): { model: CanonicalBuildingModel; unified: Array<{ materialId: string; to: string }> } {
  const text = JSON.stringify(model)
  const uses = (id: string): number => text.split(`"materialId":"${id}"`).length - 1 + text.split(`MaterialId":"${id}"`).length - 1
  const unified: Array<{ materialId: string; to: string }> = []
  const colour = new Map(model.materials.map((m) => [m.id, m.color]))
  const byClass = new Map<string, typeof model.materials>()
  for (const m of model.materials) if (m.finishClass && /^#[0-9a-fA-F]{6}$/.test(m.color)) byClass.set(m.finishClass, [...(byClass.get(m.finishClass) ?? []), m])
  for (const group of byClass.values()) {
    const ranked = [...group].sort((a, b) => uses(b.id) - uses(a.id) || (a.id < b.id ? -1 : 1))
    for (let i = 1; i < ranked.length; i++) {
      const m = ranked[i]
      const keeper = ranked.slice(0, i).find((k) => {
        const [l1, a1, b1] = lab(colour.get(k.id) as string)
        const [l2, a2, b2] = lab(colour.get(m.id) as string)
        return Math.hypot(l1 - l2, a1 - a2, b1 - b2) < NEAR_COLOUR_DE
      })
      if (keeper && colour.get(m.id) !== colour.get(keeper.id)) {
        colour.set(m.id, colour.get(keeper.id) as string)
        unified.push({ materialId: m.id, to: colour.get(keeper.id) as string })
      }
    }
  }
  if (unified.length === 0) return { model, unified }
  return { model: { ...model, materials: model.materials.map((m) => (colour.get(m.id) !== m.color ? { ...m, color: colour.get(m.id) as string } : m)) }, unified }
}

/** v3.55.8: how far a storey's opening head may stray from the storey's common head and still be meant to align. */
export const HEAD_ALIGN_M = 0.05

/**
 * v3.55.8 (audit: one ground-floor window's head 3.5 cm above the others'): on each storey, the exterior openings with
 * a level head whose head stands within `HEAD_ALIGN_M` of the storey's common heads (one at least two openings share
 * it) are put on the nearest such head — the opening keeps its height and moves; at the floor it keeps its sill and changes height.
 */
export function alignOpeningHeads(model: CanonicalBuildingModel): { model: CanonicalBuildingModel; aligned: string[] } {
  const aligned: string[] = []
  const walls = new Map(model.walls.map((w) => [w.id, w]))
  const r6 = (v: number): number => Math.round(v * 1e6) / 1e6
  const ext = model.openings.filter((o) => walls.get(o.wallId)?.kind === 'EXTERIOR' && (!o.head || o.head.kind === 'LEVEL'))
  const byLevel = new Map<string, typeof ext>()
  for (const o of ext) {
    const w = walls.get(o.wallId)
    if (w) byLevel.set(w.levelId, [...(byLevel.get(w.levelId) ?? []), o])
  }
  const changes = new Map<string, { sill: number; height: number }>()
  for (const group of byLevel.values()) {
    // heads by the centimetre, each kept as the exact heads in it (an opening moves onto an exact head, never onto a
    // rounded one a hair from its neighbours: that would leave slivers between them)
    const heads = new Map<string, number[]>()
    const headOf = (o: (typeof ext)[number]): number => (walls.get(o.wallId)?.baseOffset ?? 0) + o.sill + o.height
    for (const o of group) heads.set(headOf(o).toFixed(2), [...(heads.get(headOf(o).toFixed(2)) ?? []), headOf(o)])
    // a head at least two other openings of the storey share (their median), the nearest one
    const shared = [...heads.values()].filter((v) => v.length >= 2).map((v) => [...v].sort((a, b) => a - b)[v.length >> 1])
    for (const o of group) {
      const h = headOf(o)
      // the nearest shared head; an opening a hair off it goes onto it exactly too (a hair is a sliver in the wall)
      const mode = [...shared].sort((a, b) => Math.abs(a - h) - Math.abs(b - h))[0]
      if (mode === undefined) continue
      const d = mode - h
      if (Math.abs(d) <= 1e-7 || Math.abs(d) > HEAD_ALIGN_M) continue
      const sill = o.sill + d
      changes.set(o.id, sill >= -1e-9 ? { sill: r6(Math.max(0, sill)), height: o.height } : { sill: o.sill, height: r6(o.height + d) })
      aligned.push(o.id)
    }
  }
  if (aligned.length === 0) return { model, aligned }
  return { model: { ...model, openings: model.openings.map((o) => (changes.has(o.id) ? { ...o, ...changes.get(o.id) } : o)) }, aligned }
}

/** v3.55.8: rooflights within this share of each other's size are one product; centres this close share a row. */
export const ROOFLIGHT_SIZE_SHARE = 0.04
export const ROOFLIGHT_ROW_M = 0.05

/**
 * v3.55.8 (audit: three rooflights of 76.9, 78.9 and 78.0 cm — one product read three times — two of them a centimetre out
 * of line): the rooflight openings of one roof whose sizes agree within `ROOFLIGHT_SIZE_SHARE` take their mean size,
 * each about its own centre; those whose centres across the slope lie within `ROOFLIGHT_ROW_M` take their mean there.
 */
export function unifyRooflights(model: CanonicalBuildingModel): { model: CanonicalBuildingModel; unified: string[] } {
  const unified: string[] = []
  const r6 = (v: number): number => Math.round(v * 1e6) / 1e6
  const ros = model.roofOpenings.filter((o) => o.kind === 'ROOFLIGHT' && !o.outline)
  const next = new Map(ros.map((o) => [o.id, { ...o.footprint }]))
  const roofs = new Map(model.roofs.map((r) => [r.id, r]))
  const byRoof = new Map<string, typeof ros>()
  for (const o of ros) byRoof.set(o.roofId, [...(byRoof.get(o.roofId) ?? []), o])
  for (const [roofId, group] of byRoof) {
    if (group.length < 2) continue
    const w = (o: (typeof ros)[number]): number => o.footprint.maxX - o.footprint.minX
    const d = (o: (typeof ros)[number]): number => o.footprint.maxZ - o.footprint.minZ
    const mw = group.reduce((a, o) => a + w(o), 0) / group.length
    const md = group.reduce((a, o) => a + d(o), 0) / group.length
    if (!group.every((o) => Math.abs(w(o) - mw) / mw <= ROOFLIGHT_SIZE_SHARE && Math.abs(d(o) - md) / md <= ROOFLIGHT_SIZE_SHARE)) continue
    // across the slope: x for a ridge along z, z for a ridge along x
    const acrossX = roofs.get(roofId)?.ridgeAxis !== 'X'
    const centre = (o: (typeof ros)[number]): number => (acrossX ? (o.footprint.minX + o.footprint.maxX) / 2 : (o.footprint.minZ + o.footprint.maxZ) / 2)
    const along = (o: (typeof ros)[number]): number => (acrossX ? (o.footprint.minZ + o.footprint.maxZ) / 2 : (o.footprint.minX + o.footprint.maxX) / 2)
    for (const o of group) {
      const row = group.filter((q) => Math.abs(centre(q) - centre(o)) <= ROOFLIGHT_ROW_M)
      const c = row.reduce((a, q) => a + centre(q), 0) / row.length
      const a = along(o)
      const [cx, cz] = acrossX ? [c, a] : [a, c]
      next.set(o.id, { minX: r6(cx - mw / 2), maxX: r6(cx + mw / 2), minZ: r6(cz - md / 2), maxZ: r6(cz + md / 2) })
      unified.push(o.id)
    }
  }
  if (unified.length === 0) return { model, unified }
  const changed = unified.filter((id) => JSON.stringify(next.get(id)) !== JSON.stringify(model.roofOpenings.find((o) => o.id === id)?.footprint))
  if (changed.length === 0) return { model, unified: [] }
  return { model: { ...model, roofOpenings: model.roofOpenings.map((o) => (next.has(o.id) ? { ...o, footprint: next.get(o.id) as typeof o.footprint } : o)) }, unified: changed }
}
