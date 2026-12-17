/**
 * Stage L1 — THE LOCAL DESCRIBER: the statements a remote reader made about a house (the structure read and the
 * describing operations), made here deterministically from the analyzer's own readers, and executed through the SAME
 * correction executor the remote answers went through — so the catalogue's modular elements (joinery modules, dormers
 * in one roof) are reused, never rebuilt.
 *
 * What it states, each with its provenance and status (`SOURCE_EXACT` printed, `SOURCE_TRACED` read off the
 * publisher's pixels, `SOURCE_DERIVED` computed from what the analyzer measured, `DISPLAY_ASSUMPTION` a convention named
 * as one, `TRACE_UNCERTAIN` a reading that is named but not acted on):
 *
 *   - THE STRUCTURE (`structure`), in the shape of the remote structure read: storeys, every roof as its own item (what
 *     it covers, kind, ridge direction, eaves and ridge heights, how it meets the others: JOINED / ABUTS / SEPARATE),
 *     the parts (a garage, a wing), what is not a volume (balcony, terrace, dormer) and the counts of dormers, chimneys
 *     and roof windows. It is what the analyzer's model and readings say, restated with each value's status — on the
 *     phone it is a record (the model already holds it), and the yardstick against which a remote read is compared.
 *   - SET_MODULE: a window's or glazed door's pane division where its elevation draws the bars (`window-panes.ts`), a
 *     sectional garage door's sections where it draws the grooves. The bars are SOURCE_TRACED; the module family and
 *     the sash operations follow from the panes, the opening's size and its sill by the joinery catalogue's own rule
 *     (`windowModule`) and stay DISPLAY_ASSUMPTION where no opening symbol is drawn — the reading never invents a sash.
 *   - ADD_DORMER: a dormer read on the elevation of the side it faces (`dormers.ts`), through that picture's registration.
 *
 * What it does not state is named (`notStated`), with why: a window whose box the registration does not trust, a
 * picture too small, a profile that reads two ways. Ambiguity is not resolved by choosing.
 */
import type { CanonicalBuildingModel } from '@buildapp/model'
import { windowModule } from '@buildapp/model'
import type { Raster } from '@buildapp/source-cv'
import { alongAxis, executeCorrections, modelRevision, openingBoxes, sideEavesM, sideOfWall, sideRange, sideRidgeM, SIDES, slopePlane } from '../consult/correct/execute.js'
import type { BindPicture, BindView, CorrectionOutcome, CorrectionProposal, Side } from '../consult/correct/execute.js'
import { LOCAL_CHIMNEYS_VERSION, readStacks } from './chimneys.js'
import type { StackCandidate } from './chimneys.js'
import { readDormers, readRoofRows, LOCAL_DORMERS_VERSION } from './dormers.js'
import { readPanes, readSections, WINDOW_PANES_VERSION } from './window-panes.js'
import type { PixelBox } from './window-panes.js'

export const LOCAL_DESCRIBER_VERSION = '1.2.0' as const

export type Fidelity = 'SOURCE_EXACT' | 'SOURCE_TRACED' | 'SOURCE_DERIVED' | 'DISPLAY_ASSUMPTION' | 'TRACE_UNCERTAIN'
export type Valued<T> = { v: T; status: Fidelity; from: string }

export type LocalRoof = {
  id: string
  of: 'MAIN' | 'PART' | 'DORMER'
  kind: 'GABLE' | 'HIP' | 'FLAT' | 'SHED' | 'OTHER'
  covers: { minX: number; maxX: number; minZ: number; maxZ: number }
  ridgeAlong: 'FRONT' | 'SIDE' | 'NONE'
  pitchDeg: Valued<number | null>
  eavesM: Valued<number | null>
  ridgeM: Valued<number | null>
  meets: Array<{ roofId: string; how: 'JOINED' | 'ABUTS' | 'SEPARATE'; why: string }>
}

export type LocalStructure = {
  storeys: Valued<'ONE' | 'ONE_WITH_ATTIC' | 'TWO' | 'TWO_WITH_ATTIC' | 'OTHER'>
  roofs: LocalRoof[]
  parts: Array<{ what: 'GARAGE' | 'WING'; where: 'LEFT' | 'RIGHT' | 'FRONT' | 'REAR'; roofId: string; lowerThanMain: boolean; status: Fidelity; why: string }>
  notVolumes: Array<{ what: 'BALCONY' | 'TERRACE' | 'DORMER'; where: Side; id: string; status: Fidelity }>
  dormers: Valued<number>
  chimneys: Valued<number>
  roofWindows: Valued<number>
}

export type LocalStatement = { subject: string; operation: string; status: Fidelity; method: string; value: Record<string, unknown>; frameId?: string; sourceByteHash?: string; box?: PixelBox; why: string }
export type LocalDescription = {
  version: string
  readers: { panes: string; dormers: string; chimneys: string }
  baseRevision: string
  structure: LocalStructure
  statements: LocalStatement[]
  proposals: CorrectionProposal[]
  notStated: Array<{ subject: string; code: string; why: string }>
}

export type LocalDescribeInput = {
  model: CanonicalBuildingModel
  /** The analyzer's own registrations of the elevations (`viewsOfRun` of the reconstruction's facade alignment). */
  views: readonly BindView[]
  /** Every registered elevation's raster, numbered from 1 (the proposals name them by number). */
  pictures: readonly BindPicture[]
  /**
   * The rectangle each model opening's elevation reading DREW, in that picture's pixels (the solver's own reading,
   * paired with the opening by the facade alignment): the window as drawn, also where the view's heights are not
   * trusted (its rows are the drawing's, only their metres are doubtful). Absent for an opening: its box is projected.
   */
  drawn?: ReadonlyArray<{ openingId: string; frameId: string; box: PixelBox }>
  /** Printed level marks (metres) the analyzer read on the section, for a height's status. */
  printedLevels?: readonly number[]
  /** The page's facts (a printed roof pitch). */
  facts?: ReadonlyArray<{ key: string; value: number | string; unit?: string }>
}

const r2 = (v: number): number => Math.round(v * 100) / 100
const pxOf = (v: BindView, along: number): number => (along - v.projection.alongAtPx0) / (v.projection.alongSign * v.projection.mpp)
const rowOf = (v: BindView, y: number): number => v.projection.zeroRow - y / (v.projection.mppV ?? v.projection.mpp)

/** A height's status: printed where a level mark the analyzer read on the section agrees within 3 cm. */
function heightStatus(y: number | null, printed: readonly number[]): Fidelity {
  if (y === null) return 'TRACE_UNCERTAIN'
  return printed.some((p) => Math.abs(p - y) <= 0.03) ? 'SOURCE_EXACT' : 'SOURCE_DERIVED'
}

/** A roof of planes: its ridge runs across the fall of its largest planes (FRONT where they fall to the front and rear). */
function ridgeAlongOf(planes: ReadonlyArray<{ downslope: { x: number; z: number }; boundary: ReadonlyArray<{ x: number; z: number }> }>): 'FRONT' | 'SIDE' | 'NONE' {
  const area = (p: (typeof planes)[number]): number => Math.abs(p.boundary.reduce((t, a, i) => { const b = p.boundary[(i + 1) % p.boundary.length]; return t + a.x * b.z - b.x * a.z }, 0)) / 2
  let toFront = 0
  let toSide = 0
  for (const p of planes) { if (Math.abs(p.downslope.z) >= Math.abs(p.downslope.x)) toFront += area(p); else toSide += area(p) }
  if (toFront > 1.2 * toSide) return 'FRONT'
  if (toSide > 1.2 * toFront) return 'SIDE'
  return 'NONE'
}

function structureOf(m: CanonicalBuildingModel, printed: readonly number[], facts: LocalDescribeInput['facts']): LocalStructure {
  const lvl = new Map(m.levels.map((l) => [l.id, l]))
  const printedPitch = facts?.find((f) => f.key === 'roof_pitch' && typeof f.value === 'number')?.value as number | undefined
  const roofs: LocalRoof[] = []
  for (const r of m.roofs) {
    const l = lvl.get(r.levelId)
    const eaves = (l?.elevation ?? 0) + r.eaveOffset
    const f = r.footprint
    const span = r.kind === 'FLAT' ? 0 : r.ridgeAxis === 'Z' ? f.maxX - f.minX : f.maxZ - f.minZ
    const ridge = r.kind === 'FLAT' ? eaves : eaves + (span / 2) * Math.tan((r.pitchDeg * Math.PI) / 180)
    const kind = (['GABLE', 'HIP', 'FLAT', 'SHED'] as const).includes(r.kind as 'GABLE') ? (r.kind as LocalRoof['kind']) : 'OTHER'
    roofs.push({
      id: r.id, of: 'PART', kind, covers: { minX: r2(f.minX), maxX: r2(f.maxX), minZ: r2(f.minZ), maxZ: r2(f.maxZ) },
      ridgeAlong: r.kind === 'FLAT' ? 'NONE' : r.ridgeAxis === 'X' ? 'FRONT' : 'SIDE',
      pitchDeg: { v: r.kind === 'FLAT' ? 0 : r2(r.pitchDeg), status: printedPitch !== undefined && Math.abs(printedPitch - r.pitchDeg) < 0.5 ? 'SOURCE_EXACT' : 'SOURCE_DERIVED', from: printedPitch !== undefined ? `the page prints ${printedPitch}°` : 'the model\'s roof as the analyzer built it from the section and elevations' },
      eavesM: { v: r2(eaves), status: heightStatus(eaves, printed), from: 'the roof\'s level and eave offset' },
      ridgeM: { v: r2(ridge), status: heightStatus(r2(ridge), printed), from: r.kind === 'FLAT' ? 'a flat roof: its top' : 'eaves plus half the span at the pitch' },
      meets: [],
    })
  }
  // a roof of planes (a ROOF assembly) is one roof; planes no assembly holds yet (before the delivery rules join them)
  // are one roof per connected group (planes whose outlines touch)
  const held = new Set(m.assemblies.flatMap((a) => (a.kind === 'ROOF' ? ((a as { planeIds?: string[] }).planeIds ?? []) : [])))
  const loose = m.roofPlanes.filter((p) => !held.has(p.id) && !/dormer/.test(p.id))
  const groups: Array<{ id: string; kind: 'ROOF'; classification: string; planeIds: string[] }> = []
  const near = (a: (typeof loose)[number], b: (typeof loose)[number]): boolean => a.boundary.some((p) => b.boundary.some((q) => Math.hypot(p.x - q.x, p.z - q.z) < 0.05))
  for (const p of loose) {
    const into = groups.filter((g) => g.planeIds.some((id) => near(p, loose.find((q) => q.id === id) as (typeof loose)[number])))
    if (into.length === 0) groups.push({ id: `planes:${p.id}`, kind: 'ROOF', classification: 'OTHER', planeIds: [p.id] })
    else { into[0].planeIds.push(p.id); for (const g of into.slice(1)) { into[0].planeIds.push(...g.planeIds); groups.splice(groups.indexOf(g), 1) } }
  }
  for (const g of groups) {
    const ps = m.roofPlanes.filter((p) => g.planeIds.includes(p.id))
    const falls = new Set(ps.map((p) => `${Math.round(p.downslope.x)},${Math.round(p.downslope.z)}`))
    // a hip has its ends as triangles; four falls without one are two gables meeting (an intersecting roof, named OTHER)
    g.classification = falls.size >= 4 && ps.some((p) => p.boundary.length === 3) ? 'HIP' : falls.size === 2 ? 'GABLE' : ps.length === 1 && ps[0].pitchDeg > 0 ? 'SHED' : 'OTHER'
  }
  for (const a of [...m.assemblies.filter((x) => x.kind === 'ROOF'), ...groups]) {
    const planes = m.roofPlanes.filter((p) => (a as { planeIds?: string[] }).planeIds?.includes(p.id))
    if (planes.length === 0 || roofs.some((r) => r.id === a.id)) continue
    const xs = planes.flatMap((p) => p.boundary.map((q) => q.x))
    const zs = planes.flatMap((p) => p.boundary.map((q) => q.z))
    const top = (p: (typeof planes)[number]): number => Math.max(...p.boundary.map((q) => p.datum.y - Math.tan((p.pitchDeg * Math.PI) / 180) * ((q.x - p.datum.x) * p.downslope.x + (q.z - p.datum.z) * p.downslope.z)))
    const eaves = Math.min(...planes.map((p) => p.datum.y))
    const ridge = Math.max(...planes.map(top))
    const cls = String((a as { classification?: string }).classification ?? 'OTHER')
    const dormer = /dormer/.test(a.id)
    roofs.push({
      id: a.id, of: dormer ? 'DORMER' : 'PART', kind: cls === 'GABLE' || cls === 'HIP' || cls === 'SHED' ? cls : 'OTHER',
      covers: { minX: r2(Math.min(...xs)), maxX: r2(Math.max(...xs)), minZ: r2(Math.min(...zs)), maxZ: r2(Math.max(...zs)) },
      ridgeAlong: ridgeAlongOf(planes), pitchDeg: { v: r2(planes[0].pitchDeg), status: 'SOURCE_DERIVED', from: 'the roof\'s planes' },
      eavesM: { v: r2(eaves), status: heightStatus(eaves, printed), from: 'the lowest plane datum' }, ridgeM: { v: r2(ridge), status: heightStatus(r2(ridge), printed), from: 'the planes\' highest point' }, meets: [],
    })
  }
  const area = (r: LocalRoof): number => (r.covers.maxX - r.covers.minX) * (r.covers.maxZ - r.covers.minZ)
  const main = [...roofs].filter((r) => r.of !== 'DORMER').sort((a, b) => Number(b.kind !== 'FLAT') - Number(a.kind !== 'FLAT') || area(b) - area(a))[0]
  if (main) main.of = 'MAIN'
  // how two roofs meet: touching footprints with eaves within 0.25 m are JOINED (one roof system); touching with the
  // eaves apart is ABUTS (a lower roof against the higher body's wall); apart, SEPARATE
  const touch = (a: LocalRoof, b: LocalRoof): boolean => a.covers.minX <= b.covers.maxX + 0.05 && b.covers.minX <= a.covers.maxX + 0.05 && a.covers.minZ <= b.covers.maxZ + 0.05 && b.covers.minZ <= a.covers.maxZ + 0.05
  for (const a of roofs) for (const b of roofs) {
    if (a === b || a.of === 'DORMER' || b.of === 'DORMER') continue
    const ea = a.eavesM.v ?? 0
    const eb = b.eavesM.v ?? 0
    const how = !touch(a, b) ? 'SEPARATE' : Math.abs(ea - eb) <= 0.25 && a.kind !== 'FLAT' && b.kind !== 'FLAT' ? 'JOINED' : 'ABUTS'
    a.meets.push({ roofId: b.id, how, why: how === 'SEPARATE' ? 'the footprints do not touch' : how === 'JOINED' ? `the footprints touch and the eaves agree (${ea.toFixed(2)} / ${eb.toFixed(2)} m)` : `the footprints touch and the eaves differ (${ea.toFixed(2)} / ${eb.toFixed(2)} m) or one is flat` })
  }
  const garageDoors = m.doors.filter((d) => d.usage === 'GARAGE' || d.module?.type === 'GARAGE_SECTIONAL')
  const garageAt = garageDoors.map((d) => {
    const o = m.openings.find((q) => q.id === d.openingId)
    const w = o ? m.walls.find((q) => q.id === o.wallId) : undefined
    if (!o || !w) return undefined
    const L = Math.hypot(w.end.x - w.start.x, w.end.z - w.start.z)
    const t = (o.offset + o.width / 2) / L
    return { x: w.start.x + (w.end.x - w.start.x) * t, z: w.start.z + (w.end.z - w.start.z) * t }
  }).filter((p): p is { x: number; z: number } => !!p)
  const parts: LocalStructure['parts'] = []
  for (const r of roofs.filter((q) => q.of === 'PART')) {
    if (!main) break
    const cx = (r.covers.minX + r.covers.maxX) / 2
    const cz = (r.covers.minZ + r.covers.maxZ) / 2
    const mx = (main.covers.minX + main.covers.maxX) / 2
    const mz = (main.covers.minZ + main.covers.maxZ) / 2
    const where = Math.abs(cx - mx) >= Math.abs(cz - mz) ? (cx < mx ? 'LEFT' : 'RIGHT') : cz < mz ? 'FRONT' : 'REAR'
    const garage = garageAt.some((p) => p.x >= r.covers.minX - 0.4 && p.x <= r.covers.maxX + 0.4 && p.z >= r.covers.minZ - 0.4 && p.z <= r.covers.maxZ + 0.4)
    parts.push({ what: garage ? 'GARAGE' : 'WING', where, roofId: r.id, lowerThanMain: (r.ridgeM.v ?? 0) < (main.ridgeM.v ?? 0) - 0.3, status: 'SOURCE_DERIVED', why: garage ? 'a garage door of the model stands under this roof' : 'a roof of its own beside the main roof' })
  }
  const notVolumes: LocalStructure['notVolumes'] = []
  const sideOfPoly = (poly: ReadonlyArray<{ x: number; z: number }>): Side => {
    const xs = m.walls.flatMap((w) => [w.start.x, w.end.x])
    const zs = m.walls.flatMap((w) => [w.start.z, w.end.z])
    const cx = poly.reduce((s, q) => s + q.x, 0) / poly.length
    const cz = poly.reduce((s, q) => s + q.z, 0) / poly.length
    const dx = [cx - Math.min(...xs), Math.max(...xs) - cx]
    const dz = [cz - Math.min(...zs), Math.max(...zs) - cz]
    const best = Math.min(dx[0], dx[1], dz[0], dz[1])
    return best === dz[0] ? 'FRONT' : best === dz[1] ? 'REAR' : best === dx[0] ? 'LEFT' : 'RIGHT'
  }
  for (const b of m.balconies) notVolumes.push({ what: 'BALCONY', where: sideOfPoly([{ x: b.footprint.minX, z: b.footprint.minZ }, { x: b.footprint.maxX, z: b.footprint.maxZ }]), id: b.id, status: 'SOURCE_DERIVED' })
  for (const t of m.terraces) notVolumes.push({ what: 'TERRACE', where: sideOfPoly(t.polygon), id: t.id, status: 'SOURCE_DERIVED' })
  for (const d of m.assemblies.filter((x) => x.kind === 'DORMER')) notVolumes.push({ what: 'DORMER', where: (SIDES.find((s) => d.id.includes(s.toLowerCase())) ?? 'FRONT') as Side, id: d.id, status: 'SOURCE_TRACED' })
  const levels = [...m.levels].sort((a, b) => a.elevation - b.elevation)
  const topIsAttic = levels.length >= 2 && m.walls.some((w) => w.levelId === levels[levels.length - 1].id && w.kind === 'EXTERIOR' && (w.topProfile?.kind === 'FOLLOW_ROOF' || w.topProfile?.kind === 'FOLLOW_ROOF_PLANES'))
  const storeys = levels.length === 1 ? 'ONE' : levels.length === 2 ? (topIsAttic ? 'ONE_WITH_ATTIC' : 'TWO') : levels.length === 3 && topIsAttic ? 'TWO_WITH_ATTIC' : 'OTHER'
  return {
    storeys: { v: storeys, status: 'SOURCE_DERIVED', from: `${levels.length} storey${levels.length === 1 ? '' : 's'} in the model${topIsAttic ? ', the top one under the roof (its walls follow the roof)' : ''}` },
    roofs, parts, notVolumes,
    dormers: { v: m.assemblies.filter((x) => x.kind === 'DORMER').length, status: 'SOURCE_TRACED', from: 'dormers in the model' },
    chimneys: { v: m.chimneys.length, status: 'SOURCE_DERIVED', from: 'chimneys in the model' },
    roofWindows: { v: m.rooflights.length, status: 'SOURCE_DERIVED', from: 'rooflights in the model' },
  }
}

/** The best registered view of a side (the analyzer's own, its smallest error along). */
/**
 * B2: whether the model already holds a gable facing `side` over the run a0..a1 — a wing's or a cross gable's roof whose
 * slopes fall along the facade (a legacy gable with its ridge towards the viewer, or roof planes falling sideways over
 * the run's middle). Such a gable is drawn on the elevation exactly as a dormer is (a wall-coloured front under a gable
 * of its own) and is the reading's known false positive (stage L1: a wing's gable named as a dormer). Returns why, or
 * undefined when the run lies on a slope facing the viewer only.
 */
export function wingUnder(m: CanonicalBuildingModel, side: Side, a0: number, a1: number): string | undefined {
  const ax = alongAxis(side)
  const mid = (a0 + a1) / 2
  for (const r of m.roofs) {
    if (r.kind !== 'GABLE' || !(r.pitchDeg > 0)) continue
    const towardViewer = ax === 'x' ? r.ridgeAxis === 'Z' : r.ridgeAxis === 'X'
    const [f0, f1] = ax === 'x' ? [r.footprint.minX, r.footprint.maxX] : [r.footprint.minZ, r.footprint.maxZ]
    if (towardViewer && mid >= f0 && mid <= f1) return `the model holds the gable ${r.id} facing the ${side.toLowerCase()} side over it: a wing's or a cross gable's end, not a dormer`
  }
  for (const p of m.roofPlanes) {
    if (/dormer/.test(p.id)) continue
    const sideways = ax === 'x' ? Math.abs(p.downslope.x) > Math.abs(p.downslope.z) : Math.abs(p.downslope.z) > Math.abs(p.downslope.x)
    if (!sideways) continue
    const run = p.boundary.map((v) => (ax === 'x' ? v.x : v.z))
    const [f0, f1] = [Math.min(...run), Math.max(...run)]
    // a hip's end plane falls sideways too, at the side's ends: it is the main roof's, never a gable over the facade
    if (/end-(min|max)/.test(p.id)) continue
    if (mid > f0 + 0.3 && mid < f1 - 0.3 && p.pitchDeg >= 15) return `the model holds the plane ${p.id} falling along the ${side.toLowerCase()} facade over it: a wing's or a cross gable's slope, not a dormer`
  }
  return undefined
}

function viewOfSide(views: readonly BindView[], side: Side): BindView | undefined {
  return [...views].filter((v) => v.side === side).sort((a, b) => a.alongErrorM - b.alongErrorM)[0]
}

export function describeLocally(input: LocalDescribeInput): LocalDescription {
  const m = input.model
  const baseRevision = modelRevision(m)
  const statements: LocalStatement[] = []
  const proposals: CorrectionProposal[] = []
  const notStated: LocalDescription['notStated'] = []
  const stacks: Array<StackCandidate & { side: Side; pic: BindPicture; top: number; centre: number }> = []
  const pictureOf = (frameId: string): BindPicture | undefined => input.pictures.find((p) => p.frameId === frameId)
  const toPic = (pic: BindPicture, b: PixelBox): PixelBox => ({ x0: b.x0 * pic.transform.scale + pic.transform.x0, y0: b.y0 * pic.transform.scale + pic.transform.y0, x1: b.x1 * pic.transform.scale + pic.transform.x0, y1: b.y1 * pic.transform.scale + pic.transform.y0 })
  const r3 = (v: number): number => Math.round(v * 1000) / 1000
  // --- joinery: the panes and sections the elevations draw ---------------------------------------------------------
  for (const side of SIDES) {
    const v = viewOfSide(input.views, side)
    const sideOpenings = m.openings.filter((o) => { const w = m.walls.find((q) => q.id === o.wallId); return w && w.kind === 'EXTERIOR' && sideOfWall(m, w) === side })
    if (!v) {
      for (const o of sideOpenings) notStated.push({ subject: o.id, code: 'NO_VIEW', why: `no elevation is registered to the ${side.toLowerCase()} side` })
      continue
    }
    const pic = pictureOf(v.frameId)
    if (!pic) {
      for (const o of sideOpenings) notStated.push({ subject: o.id, code: 'NO_PICTURE', why: `the ${side.toLowerCase()} elevation's raster is not at hand` })
      continue
    }
    const drawnOf = new Map((input.drawn ?? []).filter((d) => d.frameId === v.frameId).map((d) => [d.openingId, d.box]))
    const projected = v.heights ? openingBoxes(m, v) : []
    const ids = new Set([...projected.map((q) => q.id), ...[...drawnOf.keys()].filter((id) => sideOpenings.some((o) => o.id === id))])
    for (const o of sideOpenings) if (!ids.has(o.id)) notStated.push({ subject: o.id, code: v.heights ? 'NOT_PROJECTED' : 'VIEW_WITHOUT_HEIGHTS', why: v.heights ? 'the opening does not project into its side\'s elevation' : `the ${side.toLowerCase()} elevation is registered along the side only and its reading drew no rectangle for this opening: its rows are unknown` })
    for (const id of [...ids].sort()) {
      const drawnBox = drawnOf.get(id)
      const box = drawnBox ?? projected.find((q) => q.id === id)?.box
      if (!box) continue
      const o = m.openings.find((q) => q.id === id)
      if (!o) continue
      const win = m.windows.find((w) => w.openingId === id)
      const door = m.doors.find((d) => d.openingId === id)
      const tolPx = v.alongErrorM / v.projection.mpp
      const wPx = box.x1 - box.x0
      if (!drawnBox && tolPx > 0.12 * wPx) { notStated.push({ subject: id, code: 'REGISTRATION_LOOSE', why: `the ${side.toLowerCase()} elevation is registered within ${v.alongErrorM.toFixed(2)} m along: ${tolPx.toFixed(1)} px on an opening ${wPx.toFixed(0)} px wide — its frame legs could be read as bars` }); continue }
      const pbox = toPic(pic, box)
      if (door && (door.usage === 'GARAGE' || door.module?.type === 'GARAGE_SECTIONAL')) {
        const s = readSections(pic.raster, pbox)
        if (s.status !== 'READ') { notStated.push({ subject: id, code: s.code, why: s.why }); continue }
        statements.push({ subject: id, operation: 'SET_MODULE', status: 'SOURCE_TRACED', method: `window-panes ${WINDOW_PANES_VERSION} readSections`, value: { module: 'GARAGE_SECTIONAL', sections: s.sections }, frameId: pic.frameId, sourceByteHash: pic.sourceByteHash, box: pbox, why: s.why })
        proposals.push({ proposalId: `local:${id}:sections`, baseRevision, operation: 'SET_MODULE', targetId: id, origin: 'LOCAL', uncertainty: 'MEDIUM', justification: s.why, patch: { picture: pic.n, box: pbox, module: 'GARAGE_SECTIONAL', sections: s.sections } })
        continue
      }
      // a door leaf is not read: on the evaluation houses a glazed entrance door's sidelight and its leaf's glazing strip
      // read as bars (a door would have been cut into a window), and a two-leaf terrace door read as one pane (stage L1 log)
      if (!win) { notStated.push({ subject: id, code: 'NOT_A_WINDOW', why: 'a door leaf: its leaf and glazing are not read by this version (a glazed entrance door\'s sidelight reads as bars)' }); continue }
      if ((o as { head?: unknown }).head) { notStated.push({ subject: id, code: 'SHAPED_HEAD', why: 'a shaped head (raked glazing): its panes are not read by this version' }); continue }
      const read = readPanes(pic.raster, pbox)
      if (read.status !== 'READ') { notStated.push({ subject: id, code: read.code, why: read.why }); continue }
      const panes = read.mullions.length + 1
      const reachesFloor = o.sill <= 0.05
      // the module family and the sash operations: the catalogue's rule on the read panes; one read pane stays one pane
      let chosen = windowModule({ ...win, divisions: panes, mullions: read.mullions.length > 0 ? read.mullions : undefined, operations: undefined } as Parameters<typeof windowModule>[0], reachesFloor, { width: o.width })
      if (chosen.divisions && chosen.divisions !== panes) chosen = { module: { type: 'WINDOW_FIXED' }, because: `the picture draws ${panes} pane${panes === 1 ? '' : 's'} where the catalogue would assume ${chosen.divisions}: the drawn pane stands, fixed glazing (no opening symbol is drawn)` }
      const sashes = chosen.module.sashes?.map((q) => q.operation)
      statements.push({ subject: id, operation: 'SET_MODULE', status: 'SOURCE_TRACED', method: `window-panes ${WINDOW_PANES_VERSION} readPanes`, value: { mullions: read.mullions, panes, horizontalBars: read.horizontalBars, module: chosen.module.type, ...(sashes ? { sashes } : {}), moduleStatus: 'DISPLAY_ASSUMPTION', moduleWhy: chosen.because }, frameId: pic.frameId, sourceByteHash: pic.sourceByteHash, box: pbox, why: read.why })
      proposals.push({ proposalId: `local:${id}:panes`, baseRevision, operation: 'SET_MODULE', targetId: id, origin: 'LOCAL', uncertainty: 'MEDIUM', justification: `${read.why}; module: ${chosen.because}`, patch: { picture: pic.n, box: pbox, module: chosen.module.type, ...(sashes ? { sashes } : {}), ...(read.mullions.length > 0 ? { mullions: read.mullions.map(r3) } : {}) } })
    }
  }
  // --- dormers: on each side a slope faces ---------------------------------------------------------------------------
  for (const side of SIDES) {
    const v = viewOfSide(input.views, side)
    const pic = v ? pictureOf(v.frameId) : undefined
    if (!v || !pic) continue
    const range = sideRange(m, side)
    if (!range) continue
    const plane = slopePlane(m, side, range)
    const roofFacing = plane ?? m.roofs.find((r) => r.kind === 'GABLE' && r.pitchDeg > 0 && ((r.ridgeAxis === 'X') === (alongAxis(side) === 'x')))
    const anchored = v.heights || v.roofAnchored
    const eaves = sideEavesM(m, side, range)
    const ridge = sideRidgeM(m, side)
    if (ridge === undefined || !(ridge > eaves + 0.5)) { notStated.push({ subject: `dormers:${side}`, code: 'NO_RIDGE', why: `the model gives no ridge above the ${side.toLowerCase()} eaves` }); continue }
    const xa = pxOf(v, range.lo) * pic.transform.scale + pic.transform.x0
    const xb = pxOf(v, range.hi) * pic.transform.scale + pic.transform.x0
    const picRow = (y: number): number => rowOf(v, y) * pic.transform.scale + pic.transform.y0
    // A stack can also stand out against the sky on a gable end.
    const mpp = v.projection.mpp / pic.transform.scale
    const mppV = (v.projection.mppV ?? v.projection.mpp) / pic.transform.scale
    if (anchored) for (const stack of readStacks({ raster: pic.raster, x0: xa, x1: xb, ridgeRow: picRow(ridge), eavesRow: picRow(eaves), mpp, mppV })) {
      const centre = v.projection.alongAtPx0 + v.projection.alongSign * mpp * ((stack.box.x0 + stack.box.x1) / 2 - pic.transform.x0)
      stacks.push({ ...stack, side, pic, top: (picRow(0) - stack.box.y0) * mppV, centre })
    }
    if (!roofFacing) { notStated.push({ subject: `dormers:${side}`, code: 'NO_FACING_SLOPE', why: `no pitched slope faces the ${side.toLowerCase()} side: no dormer is read there` }); continue }
    // B3: the band is the roof as the PICTURE draws it — its eaves line and ridge read on this side's run — and only
    // without such lines the model's own rows through the registration (stage B2: those stood up to a metre off)
    const lines = readRoofRows({ raster: pic.raster, x0: xa, x1: xb, eavesRow: picRow(eaves), ridgeRow: picRow(ridge), groundRow: picRow(0), mppV: (v.projection.mppV ?? v.projection.mpp) / pic.transform.scale })
    if (!anchored && lines.status !== 'READ') { notStated.push({ subject: `dormers:${side}`, code: 'VIEW_WITHOUT_HEIGHTS', why: `the ${side.toLowerCase()} elevation has no vertical registration: the roof band cannot be placed` }); continue }
    const eavesRow = lines.status === 'READ' ? lines.eavesRow : picRow(eaves)
    const ridgeRow = lines.status === 'READ' ? lines.ridgeRow : picRow(ridge)
    const rowsFrom = lines.status === 'READ' ? `the drawn roof lines (${lines.why})` : `the model's rows through the registration (the picture's lines not read: ${lines.why})`
    // the wall's colour is sampled on the middle of the facade, between the eaves line and the ground (0.3–0.65 of it)
    const wallRows: [number, number] = [eavesRow + 0.3 * (picRow(0) - eavesRow), eavesRow + 0.65 * (picRow(0) - eavesRow)]
    const reading = readDormers({ raster: pic.raster, x0: xa, x1: xb, eavesRow, ridgeRow, mpp: v.projection.mpp / pic.transform.scale, wallRows })
    if (reading.status !== 'READ') { notStated.push({ subject: `dormers:${side}`, code: reading.code, why: `${reading.why}; roof band from ${rowsFrom}` }); continue }
    if (reading.candidates.length === 0) { notStated.push({ subject: `dormers:${side}`, code: 'NONE_READ', why: `${reading.why}; roof band from ${rowsFrom}` }); continue }
    // stage L1 (log, iteration 2): on the evaluation houses the band reading named a wing's gable as a dormer (one house
    // with none) and missed the one wide wall dormer (its front narrows under its own eaves): a dormer reading was NAMED,
    // TRACE_UNCERTAIN, and not handed to the executor — an invented dormer costs more than a missed one.
    // B2 (OWNER: dormers from the elevations, by proportion): a wing's gable stands over walls of its own, outside the
    // facade's line; a dormer stands on the slope over the facade (a wall dormer's front continues it). A candidate over
    // a run where the model's walls on this side stand forward of the facade's line by more than `WING_STEP_M` is a wing
    // and stays named only; any other goes to the executor (its own bounds and source gate may still refuse it), as a
    // pixel-proportion reading: its size and place are traced from the picture, never measured.
    const frameAlong = (pxPic: number): number => v.projection.alongAtPx0 + v.projection.alongSign * v.projection.mpp * ((pxPic - pic.transform.x0) / pic.transform.scale)
    reading.candidates.forEach((c, i) => {
      const [a0, a1] = [frameAlong(c.box.x0), frameAlong(c.box.x1)].sort((p, q) => p - q)
      const wing = wingUnder(m, side, a0, a1)
      const subject = `dormer:${side}:${i}`
      if (wing) {
        statements.push({ subject, operation: 'ADD_DORMER', status: 'TRACE_UNCERTAIN', method: `dormers ${LOCAL_DORMERS_VERSION}`, value: { front: c.front, glazed: c.glazed, widthM: c.widthM, dormerType: c.dormerType, executed: false }, frameId: pic.frameId, sourceByteHash: pic.sourceByteHash, box: c.box, why: `${c.why}; named, not built: ${wing}` })
        return
      }
      statements.push({ subject, operation: 'ADD_DORMER', status: 'TRACE_UNCERTAIN', method: `dormers ${LOCAL_DORMERS_VERSION}`, value: { front: c.front, glazed: c.glazed, widthM: c.widthM, dormerType: c.dormerType, executed: true, sizeStatus: 'PIXEL_PROPORTION', rows: lines.status === 'READ' ? 'PICTURE_LINES' : 'MODEL' }, frameId: pic.frameId, sourceByteHash: pic.sourceByteHash, box: c.box, why: `${c.why}; the model holds no gable facing this side over it: a dormer on the slope, built by the picture's proportions between ${rowsFrom}` })
      proposals.push({ proposalId: `local:${subject}`, baseRevision, operation: 'ADD_DORMER', targetId: side, origin: 'LOCAL', uncertainty: 'MEDIUM', justification: `${c.why} (dormers ${LOCAL_DORMERS_VERSION}, pixel proportion)`, patch: { picture: pic.n, box: { x0: r3(c.box.x0), y0: r3(c.box.y0), x1: r3(c.box.x1), y1: r3(c.box.y1) }, dormerType: c.dormerType, front: c.front, glazed: c.glazed, eavesY: r3(eavesRow), ridgeLineY: r3(ridgeRow) } })
    })
  }
  // Choose one silhouette as the inventory. Opposite views confirm it, perpendicular ones
  // supply depth. Two stacks can overlap in projection, so never sum counts across views.
  const groups = SIDES.map((side) => stacks.filter((s) => s.side === side))
  const primary = groups.sort((a, b) => b.length - a.length || b.reduce((n, s) => n + s.riseM, 0) - a.reduce((n, s) => n + s.riseM, 0))[0]
  const depthUsed = new Set<typeof stacks[number]>()
  // The plan has priority: never add to a complete inventory just because a
  // cap projects slightly away from the flue below it.
  for (const [i, stack] of primary.entries()) {
    if (m.chimneys.length >= primary.length) break
    const { side, pic, box, centre, top, widthM, riseM } = stack
    const axis = alongAxis(side)
    const corroborated = stacks.some((s) => s.side !== side && alongAxis(s.side) === axis && Math.abs(s.centre - centre) < (s.widthM + widthM) / 2 && Math.abs(top - s.top) < 0.6)
    const matches = stacks.filter((s) => alongAxis(s.side) !== axis && Math.abs(s.top - top) < 0.6)
      .sort((a, b) => Math.abs(a.top - top) - Math.abs(b.top - top))
    // Several caps on the same ridge can hide behind one another in profile.
    // Reuse a depth only if both end views see it at the same height.
    const shared = matches.filter((s) => Math.abs(s.top - top) <= 0.25 && matches.some((t) =>
      t.side !== s.side && Math.abs(t.top - top) <= 0.25 && Math.abs(t.centre - s.centre) < (s.widthM + t.widthM) / 2))
      .sort((a, b) => b.widthM * b.riseM - a.widthM * a.riseM)[0]
    const depth = matches.find((s) => !depthUsed.has(s)) ?? shared
    const subject = `stack:${side}:${i}`
    if (!depth && !corroborated) {
      notStated.push({ subject, code: 'UNCONFIRMED_STACK', why: 'No second elevation supports this cap' })
      continue
    }
    if (depth) for (const s of stacks) {
      if (alongAxis(s.side) !== axis && Math.abs(s.centre - depth.centre) < (s.widthM + depth.widthM) / 2) depthUsed.add(s)
    }
    const why = `${stack.why}; ${depth ? 'depth from a perpendicular elevation' : 'opposite view confirms cap, depth estimated from the roof'}`
    statements.push({ subject, operation: 'ADD_CHIMNEY', status: 'TRACE_UNCERTAIN', method: `stacks ${LOCAL_CHIMNEYS_VERSION}`, value: { widthM, riseM, sizeStatus: 'PIXEL_PROPORTION' }, frameId: pic.frameId, sourceByteHash: pic.sourceByteHash, box, why })
    proposals.push({ proposalId: `local:${subject}`, baseRevision, operation: 'ADD_CHIMNEY', targetId: side, origin: 'LOCAL', uncertainty: 'MEDIUM', justification: why,
      patch: { picture: pic.n, box, ...(depth ? { depthPicture: depth.pic.n, depthBox: depth.box } : {}) } })
  }
  return { version: LOCAL_DESCRIBER_VERSION, readers: { panes: WINDOW_PANES_VERSION, dormers: LOCAL_DORMERS_VERSION, chimneys: LOCAL_CHIMNEYS_VERSION }, baseRevision, structure: structureOf(m, input.printedLevels ?? [], input.facts), statements, proposals, notStated }
}

/** The description's operations through the correction executor (the remote answers' path), on the model it describes. */
export function applyLocalDescription(input: LocalDescribeInput, d: LocalDescription): CorrectionOutcome {
  return executeCorrections({ model: input.model, views: input.views, pictures: input.pictures, proposals: d.proposals })
}

/** What a run keeps of a local description: the statements, what the executor did with each, and what was not stated. */
export type LocalDescribeRecord = {
  version: string
  structure: LocalStructure
  statements: LocalStatement[]
  notStated: LocalDescription['notStated']
  executed: Array<{ proposalId: string; operation: string; targetId: string; status: string; code?: string; why: string }>
  baseRevision: string
  revision: string
}

export function describeAndApply(input: LocalDescribeInput): { model: CanonicalBuildingModel; record: LocalDescribeRecord } {
  const d = describeLocally(input)
  if (d.proposals.length === 0) return { model: input.model, record: { version: d.version, structure: d.structure, statements: d.statements, notStated: d.notStated, executed: [], baseRevision: d.baseRevision, revision: d.baseRevision } }
  const out = applyLocalDescription(input, d)
  return { model: out.model, record: { version: d.version, structure: d.structure, statements: d.statements, notStated: d.notStated, executed: out.records.map((r) => ({ proposalId: r.proposalId, operation: r.operation, targetId: r.targetId, status: r.status, ...(r.code ? { code: r.code } : {}), why: r.why })), baseRevision: out.baseRevision, revision: out.revision } }
}

export type { Raster }
