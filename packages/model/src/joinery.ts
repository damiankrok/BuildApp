/**
 * v3.55 stage A: the joinery module every window, door and rooflight IS, read off what the model already states —
 * one general rule for every house, never a list of elements of one.
 *
 * Precision before reach: a module names only what the model says. A window opens only where the model names how its
 * panes open (`operations`, read from the source by the analyzer or its consultant); an undivided pane with nothing
 * named stays WINDOW_FIXED — there is no sash to move. A door's module follows from its stated usage, its assembly and
 * its host wall (exterior or interior). A rooflight in a pitched roof is a ROOFLIGHT; its opening style is the
 * catalogue's default (CENTRE_PIVOT) unless already stated. An element that already names a module keeps it.
 */
import type { CanonicalBuildingModel, Door, Rooflight, Window } from './schema.js'
import type { Module, SashOperation } from './modules.js'

export type JoineryAssignment = { elementId: string; module: Module; because: string }

const OPERATION_OF: Record<string, SashOperation> = { FIXED: 'FIXED', SLIDING: 'SLIDING', TILT: 'TILT', TURN_TILT: 'TURN_TILT' }

export function windowModule(w: Window, reachesFloor: boolean): { module: Module; because: string } {
  const panes = w.mullions ? w.mullions.length + 1 : w.divisions
  const ops = w.operations && w.operations.length === panes ? w.operations.map((o) => OPERATION_OF[o] ?? 'FIXED') : undefined
  if (!ops || ops.every((o) => o === 'FIXED')) return { module: { type: 'WINDOW_FIXED' }, because: ops ? 'every pane is stated fixed' : 'no pane is stated to open' }
  const sashes = ops.map((operation) => ({ operation }))
  if (ops.includes('SLIDING') && ops.includes('FIXED')) return { module: { type: 'SLIDING_HS', sashes: sashes.map((s) => (s.operation === 'SLIDING' ? s : { operation: 'FIXED' as const })) }, because: 'a sliding pane over a fixed one is stated' }
  const clean = sashes.map((s) => (s.operation === 'SLIDING' ? { operation: 'FIXED' as const } : s))
  return { module: { type: reachesFloor ? 'BALCONY_DOOR' : 'WINDOW_SASH', sashes: clean }, because: reachesFloor ? 'opening panes are stated and the opening reaches the floor' : 'opening panes are stated' }
}

export function doorModule(d: Door, exterior: boolean): { module: Module; because: string } {
  const panels = d.assembly?.panels ?? []
  if (d.usage === 'GARAGE' || (panels.length > 0 && panels.every((p) => p.kind === 'PANEL'))) return { module: { type: 'GARAGE_SECTIONAL' }, because: d.usage === 'GARAGE' ? 'stated a garage door' : 'an assembly of solid panels alone' }
  if (d.usage === 'INTERIOR' || !exterior) return { module: { type: 'INTERIOR_DOOR' }, because: d.usage === 'INTERIOR' ? 'stated an interior door' : 'its wall is interior' }
  if (d.usage === 'TERRACE') return { module: { type: 'BALCONY_DOOR' }, because: 'stated a terrace door' }
  return { module: { type: 'ENTRANCE_DOOR' }, because: d.usage === 'ENTRANCE' ? 'stated the entrance' : 'a hinged door in an exterior wall' }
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
    if (w.module) return w
    const o = openings.get(w.openingId)
    const { module, because } = windowModule(w, !!o && o.sill <= 0.05)
    assigned.push({ elementId: w.id, module, because })
    return { ...w, module }
  })
  const doors = model.doors.map((d) => {
    if (d.module) return d
    const o = openings.get(d.openingId)
    const wall = o ? walls.get(o.wallId) : undefined
    const { module, because } = doorModule(d, wall?.kind !== 'INTERIOR')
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
export const TERRACE_COVER_DEFAULT = {
  BOARDS: { kind: 'BOARDS', width: 0.14, length: 2.4, gap: 0.007, thickness: 0.025 },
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
