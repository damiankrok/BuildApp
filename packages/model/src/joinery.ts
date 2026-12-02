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
/**
 * v3.55.9 (OWNER: "z daleka się zlewa, nie widać desek — to miniaturka domu, deski mogą być większe i przerwy większe"):
 * the board is a DISPLAY_ASSUMPTION drawn at the scale the house is looked at — a model on the table, not a site
 * survey — so a board is 26 cm across with a 2.2 cm open joint and 4 cm thick, and reads as a board from the whole
 * house's distance. A size the source gives (SET_TERRACE) still wins.
 */
export const TERRACE_COVER_DEFAULT = {
  BOARDS: { kind: 'BOARDS', width: 0.26, length: 3.0, gap: 0.022, thickness: 0.04 },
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
