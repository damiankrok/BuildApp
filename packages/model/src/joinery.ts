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
