/**
 * v3.54.17 R2 (audit §4, P0) — the editable elements of the revision a reviewer looks at, by their canonical ids.
 *
 * The reviewer's operations name "a listed element" (UPDATE_OPENING, REMOVE_OPENING, UPDATE_CHIMNEY, SET_PARAMETER,
 * SET_ROOF, SET_OUTLINE), but until now nothing was listed: the reviewer saw the model's pictures and could describe a
 * wrong door without any way to name it. This is that list — compact, versioned, deterministic, part of the message the
 * reviewer is actually sent — and never shown on the phone. For each element: its id, its type, its body / host / level,
 * the side it faces, where it is along that side as seen from outside (metres from the side's left end, and as a share
 * of the side), its heights, and where it is drawn in the model's SIDES picture (pixels), so a defect seen in the
 * pictures can be bound to an id instead of guessed.
 *
 * Not the whole model JSON: walls inside, slabs, materials and finishes are left out (no operation edits them by id).
 */
import { createHash } from 'node:crypto'
import type { CanonicalBuildingModel, Wall } from '@buildapp/model'
import { roofPlaneTopAt } from '@buildapp/model'
import { bodiesOf } from './massing/massing.js'
import { kindOfOpening, modelRevision, openingSpan, sideOfWall } from './correct/execute.js'
import type { Side } from './correct/execute.js'
import type { ModelViewPicture } from './model-views.js'

export const ELEMENT_INDEX_VERSION = '1.3.0' as const
/** The operations whose targetId must be a listed element (or a side / WHOLE where the registry says so). */
export const LISTED_TARGET_OPERATIONS = ['SET_MODULE', 'SET_LINING', 'SET_TERRACE', 'SET_ROOF_MODULE', 'UPDATE_OPENING', 'REMOVE_OPENING', 'UPDATE_CHIMNEY', 'SET_PARAMETER', 'SET_ROOF', 'SET_OUTLINE', 'SET_ROOF_OVERHANG'] as const

export type IndexedElement = {
  id: string
  type: 'BODY' | 'LEVEL' | 'WALL' | 'OPENING' | 'ROOF' | 'ROOF_PLANE' | 'DORMER' | 'CHIMNEY' | 'ROOFLIGHT' | 'BALCONY' | 'GABLE_FRAME' | 'TERRACE'
  /** WINDOW, DOOR, GLAZED_DOOR, GARAGE_DOOR for an opening; the roof's kind for a roof. */
  kind?: string
  body?: string
  host?: string
  level?: string
  side?: Side
  /** Metres from the side's left end as seen from outside, and the same as a share of the side's walled length. */
  along?: [number, number]
  share?: [number, number]
  /** Heights above ±0.00 (sill and head of an opening; base and top of a wall or stack; eaves of a roof). */
  heights?: [number, number]
  /** Where it is drawn in the SIDES picture, in its pixels. */
  sidesPx?: { x0: number; x1: number; y0: number; y1: number }
  note?: string
}
export type ElementIndex = { version: typeof ELEMENT_INDEX_VERSION; revision: string; elements: IndexedElement[]; sha256: string }

const r2 = (v: number): number => Math.round(v * 100) / 100
const SIDES: Side[] = ['FRONT', 'RIGHT', 'REAR', 'LEFT']
const alongAxis = (s: Side): 'x' | 'z' => (s === 'FRONT' || s === 'REAR' ? 'x' : 'z')
/** Seen from outside, a side's left end: FRONT at min x, RIGHT at min z, REAR at max x, LEFT at max z (the SIDES picture). */
const leftIsLow = (s: Side): boolean => s === 'FRONT' || s === 'RIGHT'

export function elementIndexOf(m: CanonicalBuildingModel, sides?: Pick<ModelViewPicture, 'frame'>): ElementIndex {
  const exterior = m.walls.filter((w) => w.kind === 'EXTERIOR')
  const range = new Map<Side, { lo: number; hi: number }>()
  for (const s of SIDES) {
    const ws = exterior.filter((w) => sideOfWall(m, w) === s)
    if (ws.length === 0) continue
    const a = alongAxis(s)
    const vs = ws.flatMap((w) => [w.start[a], w.end[a]])
    range.set(s, { lo: Math.min(...vs), hi: Math.max(...vs) })
  }
  const fromLeft = (s: Side, a: number): number => {
    const r = range.get(s)
    if (!r) return a
    return leftIsLow(s) ? a - r.lo : r.hi - a
  }
  const span = (s: Side, a0: number, a1: number): Pick<IndexedElement, 'along' | 'share'> => {
    const r = range.get(s)
    const p = [fromLeft(s, a0), fromLeft(s, a1)].sort((x, y) => x - y) as [number, number]
    const L = r ? r.hi - r.lo : 0
    return { along: [r2(p[0]), r2(p[1])], ...(L > 0 ? { share: [Math.round((p[0] / L) * 100) / 100, Math.round((p[1] / L) * 100) / 100] as [number, number] } : {}) }
  }
  // the SIDES picture: tile i shows side i; screen x of a model point, row of a height (model-views.ts)
  const f = sides?.frame
  const screen = (s: Side, x: number, z: number): number | undefined => {
    if (!f?.tileCentreM || !f.centre) return undefined
    const i = SIDES.indexOf(s)
    const c = f.centre
    const sx = s === 'FRONT' ? x - c.x : s === 'RIGHT' ? z - c.z : s === 'REAR' ? -(x - c.x) : -(z - c.z)
    return i * f.tile + f.tile / 2 + (sx - f.tileCentreM[i]) * f.pxPerM
  }
  const pxBox = (s: Side, a0: number, a1: number, y0: number, y1: number, depth: number): IndexedElement['sidesPx'] => {
    if (!f) return undefined
    const pt = (a: number): number | undefined => (alongAxis(s) === 'x' ? screen(s, a, depth) : screen(s, depth, a))
    const p0 = pt(a0)
    const p1 = pt(a1)
    if (p0 === undefined || p1 === undefined) return undefined
    return { x0: Math.round(Math.min(p0, p1)), x1: Math.round(Math.max(p0, p1)), y0: Math.round(f.rowOfZero - y1 * f.pxPerM), y1: Math.round(f.rowOfZero - y0 * f.pxPerM) }
  }
  const depthOf = (s: Side, w: Wall): number => (alongAxis(s) === 'x' ? w.start.z : w.start.x)
  const levelElevation = new Map(m.levels.map((l) => [l.id, l.elevation]))
  const bodies = bodiesOf(m)
  const bodyOfWall = new Map<string, string>()
  const bodyOfRoof = new Map<string, string>()
  for (const b of bodies) {
    for (const w of b.wallIds) bodyOfWall.set(w, b.id)
    for (const r of [...b.roofIds, ...b.planeIds]) bodyOfRoof.set(r, b.id)
  }
  const out: IndexedElement[] = []
  for (const b of bodies) out.push({ id: b.id, type: 'BODY', note: `rings ${b.ringIds.join(', ')}; plan ${r2(b.rect.minX)}..${r2(b.rect.maxX)} × ${r2(b.rect.minZ)}..${r2(b.rect.maxZ)} m; roofs ${[...b.roofIds, ...b.planeIds].join(', ') || 'none'}` })
  for (const l of [...m.levels].sort((a, b) => a.index - b.index)) out.push({ id: l.id, type: 'LEVEL', heights: [r2(l.elevation), r2(l.elevation + l.height)], note: `storey ${l.index}` })
  for (const w of exterior) {
    const s = sideOfWall(m, w)
    const base = (levelElevation.get(w.levelId) ?? 0) + w.baseOffset
    const a = s ? alongAxis(s) : 'x'
    out.push({ id: w.id, type: 'WALL', ...(bodyOfWall.get(w.id) ? { body: bodyOfWall.get(w.id) } : {}), level: w.levelId, ...(s ? { side: s, ...span(s, w.start[a], w.end[a]) } : {}), heights: [r2(base), r2(base + w.height)], ...(s ? { sidesPx: pxBox(s, w.start[a], w.end[a], base, base + w.height, depthOf(s, w)) } : {}), ...(w.topProfile ? { note: 'its top follows the roof' } : {}) })
  }
  for (const o of m.openings) {
    const sp = openingSpan(m, o)
    const wall = m.walls.find((w) => w.id === o.wallId)
    // v3.55.2 (1.1.0): the element filling it and the module it is, so SET_MODULE can name either
    const fill = m.windows.find((x) => x.openingId === o.id) ?? m.doors.find((x) => x.openingId === o.id)
    const fillNote = fill ? `fill ${fill.id}${fill.module ? ` (${fill.module.type}${fill.module.sashes ? `: ${fill.module.sashes.map((x) => x.operation).join(', ')}` : ''})` : ''}` : ''
    out.push({ id: o.id, type: 'OPENING', kind: kindOfOpening(m, o.id) ?? o.kind, host: o.wallId, ...(bodyOfWall.get(o.wallId) ? { body: bodyOfWall.get(o.wallId) } : {}), ...(wall ? { level: wall.levelId } : {}), ...(sp ? { side: sp.side, ...span(sp.side, sp.a0, sp.a1), heights: [r2(sp.y0), r2(sp.y1)], sidesPx: pxBox(sp.side, sp.a0, sp.a1, sp.y0, sp.y1, depthOf(sp.side, sp.wall)) } : {}), ...(!sp || fillNote ? { note: [sp ? '' : 'on an interior wall', fillNote].filter(Boolean).join('; ') } : {}) })
  }
  for (const rl of m.rooflights) {
    const ro = m.roofOpenings.find((x) => x.id === rl.roofOpeningId)
    out.push({ id: rl.id, type: 'ROOFLIGHT', ...(ro ? { host: ro.roofId, note: `plan ${r2(ro.footprint.minX)}..${r2(ro.footprint.maxX)} × ${r2(ro.footprint.minZ)}..${r2(ro.footprint.maxZ)} m${rl.module ? `; ${rl.module.type}${rl.module.rooflight ? ` ${rl.module.rooflight}` : ''}` : ''}` } : {}) })
  }
  // Stage H7 (1.3.0): the ROOF FORM as the model holds it, so that a reader can confirm or contradict it part by part — each
  // roof's eaves and ridge heights, each plane's fall and its creases, each roof of planes with its dormers, each dormer
  const dormerRoofs = new Set(m.assemblies.flatMap((a) => (a.kind === 'DORMER' && a.localRoofAssemblyId ? [a.localRoofAssemblyId] : [])))
  const dormerPlanes = new Set(m.assemblies.filter((a) => a.kind === 'ROOF' && dormerRoofs.has(a.id)).flatMap((a) => (a.kind === 'ROOF' ? a.planeIds : [])))
  const falls = (d: { x: number; z: number }): Side | undefined => (d.z < -0.7 ? 'FRONT' : d.z > 0.7 ? 'REAR' : d.x < -0.7 ? 'LEFT' : d.x > 0.7 ? 'RIGHT' : undefined)
  const topOf = (p: CanonicalBuildingModel['roofPlanes'][number]): number => Math.max(...p.boundary.map((v) => roofPlaneTopAt(p, v.x, v.z)))
  const lowOf = (p: CanonicalBuildingModel['roofPlanes'][number]): number => Math.min(...p.boundary.map((v) => roofPlaneTopAt(p, v.x, v.z)))
  for (const r of m.roofs) {
    const e = (levelElevation.get(r.levelId) ?? 0) + r.eaveOffset
    const span0 = r.kind === 'FLAT' ? 0 : (r.ridgeAxis === 'Z' ? r.footprint.maxX - r.footprint.minX : r.footprint.maxZ - r.footprint.minZ) / 2
    const ridge = e + span0 * Math.tan((r.pitchDeg * Math.PI) / 180)
    out.push({ id: r.id, type: 'ROOF', kind: r.kind, ...(bodyOfRoof.get(r.id) ? { body: bodyOfRoof.get(r.id) } : {}), level: r.levelId, heights: [r2(e), r2(ridge)], note: `pitch ${r2(r.pitchDeg)}°, ridge along ${r.ridgeAxis}; eaves at ${r2(e)} m, ${r.kind === 'FLAT' ? 'flat' : `ridge at ${r2(ridge)} m`}; no dormer` })
  }
  for (const a of m.assemblies) {
    if (a.kind !== 'ROOF' || dormerRoofs.has(a.id)) continue
    const ps = m.roofPlanes.filter((p) => a.planeIds.includes(p.id))
    if (ps.length === 0) continue
    const edges = m.roofEdges.filter((e) => a.edgeIds.includes(e.id))
    const count = (k: string): number => edges.filter((e) => e.kind === k).length
    const ridges = [...new Set(edges.filter((e) => e.kind === 'RIDGE').map((e) => r2(Math.max(e.start.y, e.end.y))))].sort((x, y) => y - x)
    const eaves = [...new Set(ps.map((p) => r2(lowOf(p))))].sort((x, y) => x - y)
    out.push({ id: a.id, type: 'ROOF', kind: a.classification, heights: [eaves[0], Math.max(...ps.map((p) => r2(topOf(p))))], note: `one roof of ${ps.length} planes (${ps.map((p) => p.id).join(', ')}); eaves at ${eaves.join(' / ')} m; ridge${ridges.length === 1 ? '' : 's'} at ${ridges.join(' / ') || 'none'} m; hips ${count('HIP')}, valleys ${count('VALLEY')}; ${a.dormerIds.length > 0 ? `dormers ${a.dormerIds.join(', ')}` : 'no dormer'}` })
  }
  for (const p of m.roofPlanes) {
    if (dormerPlanes.has(p.id)) continue
    const s = falls(p.downslope)
    const creases = m.roofEdges.filter((e) => e.planeIds.includes(p.id) && ['HIP', 'VALLEY', 'RIDGE', 'ROOF_STEP'].includes(e.kind)).map((e) => e.kind.toLowerCase())
    out.push({ id: p.id, type: 'ROOF_PLANE', ...(bodyOfRoof.get(p.id) ? { body: bodyOfRoof.get(p.id) } : {}), level: p.levelId, ...(s ? { side: s } : {}), heights: [r2(lowOf(p)), r2(topOf(p))], note: `pitch ${r2(p.pitchDeg)}°${s ? `, falls to the ${s.toLowerCase()}` : ''}${creases.length > 0 ? `; ${[...new Set(creases)].map((k) => `${creases.filter((c) => c === k).length} ${k}`).join(', ')}` : ''}` })
  }
  for (const d of m.assemblies) {
    if (d.kind !== 'DORMER') continue
    const host = m.roofPlanes.find((p) => d.hostPlaneIds.includes(p.id))
    const s = host ? falls(host.downslope) : undefined
    const own = m.roofPlanes.filter((p) => (m.assemblies.find((a) => a.id === d.localRoofAssemblyId && a.kind === 'ROOF') as { planeIds?: string[] } | undefined)?.planeIds?.includes(p.id))
    const xs = d.footprintOnRoof.map((v) => (s && alongAxis(s) === 'z' ? v.z : v.x))
    out.push({ id: d.id, type: 'DORMER', kind: d.dormerType, ...(host ? { host: host.id, level: host.levelId } : {}), ...(s ? { side: s, ...span(s, Math.min(...xs), Math.max(...xs)) } : {}), ...(own.length > 0 ? { heights: [r2(Math.min(...own.map(lowOf))), r2(Math.max(...own.map(topOf)))] } : {}), note: `a ${d.dormerType.toLowerCase()} dormer${s ? ` on the slope falling to the ${s.toLowerCase()}` : ''}` })
  }
  for (const c of m.chimneys) {
    const base = (levelElevation.get(c.levelId) ?? 0) + c.baseOffset
    // v3.54.17 R3: a stack's footprint is a plan rectangle (minX..maxX × minZ..maxZ); R2 read it as x/width and printed NaN
    const fp = c.footprint
    out.push({ id: c.id, type: 'CHIMNEY', level: c.levelId, heights: [r2(base), r2(base + c.height)], note: `plan ${r2(fp.minX)}..${r2(fp.maxX)} × ${r2(fp.minZ)}..${r2(fp.maxZ)} m` })
  }
  // v3.55.4 (1.2.0): what SET_LINING and SET_TERRACE name — balconies, gable frames, terraces — listed too
  for (const b of m.balconies) out.push({ id: b.id, type: 'BALCONY', level: b.levelId, kind: b.kind, note: `plan ${r2(b.footprint.minX)}..${r2(b.footprint.maxX)} × ${r2(b.footprint.minZ)}..${r2(b.footprint.maxZ)} m${b.soffitMaterialId ? `; soffit ${b.soffitMaterialId}` : ''}` })
  for (const w of m.wallPanels.filter((x) => x.role === 'GABLE_FRAME')) out.push({ id: w.id, type: 'GABLE_FRAME', level: w.levelId, note: `from (${r2(w.start.x)}, ${r2(w.start.z)}) to (${r2(w.end.x)}, ${r2(w.end.z)}) m${w.liningMaterialId ? `; lining ${w.liningMaterialId}` : ''}` })
  for (const t of m.terraces) out.push({ id: t.id, type: 'TERRACE', kind: t.surface, level: t.levelId, note: `plan ${r2(Math.min(...t.polygon.map((q) => q.x)))}..${r2(Math.max(...t.polygon.map((q) => q.x)))} × ${r2(Math.min(...t.polygon.map((q) => q.z)))}..${r2(Math.max(...t.polygon.map((q) => q.z)))} m${t.cover ? `; ${t.cover.kind} ${r2(t.cover.width * 100)}×${r2(t.cover.length * 100)} cm along ${t.cover.along}` : ''}` })
  const revision = modelRevision(m)
  return { version: ELEMENT_INDEX_VERSION, revision, elements: out, sha256: createHash('sha256').update(JSON.stringify({ revision, out })).digest('hex') }
}

/** The index as the reviewer reads it: one short line per element. `sidesPicture` is the SIDES picture's number. */
export function elementIndexText(index: ElementIndex, sidesPicture?: number): string {
  const line = (e: IndexedElement): string =>
    [
      e.id,
      e.type + (e.kind ? `/${e.kind}` : ''),
      e.side ? e.side : '',
      e.body ? `body ${e.body}` : '',
      e.host ? `host ${e.host}` : '',
      e.level ? `level ${e.level}` : '',
      e.along ? `${e.along[0]}–${e.along[1]} m from the left${e.share ? ` (${Math.round(e.share[0] * 100)}–${Math.round(e.share[1] * 100)} %)` : ''}` : '',
      e.heights ? `${e.heights[0]}–${e.heights[1]} m high` : '',
      e.sidesPx && sidesPicture ? `picture ${sidesPicture} x ${e.sidesPx.x0}–${e.sidesPx.x1}, y ${e.sidesPx.y0}–${e.sidesPx.y1}` : '',
      e.note ?? '',
    ].filter(Boolean).join(' · ')
  return [
    `MODEL ELEMENT INDEX (index ${index.version}, revision ${index.revision}): the editable elements of THIS revision by their ids — the only ids a targetId may name. Positions along a side are metres from that side's left end as seen from outside (as in the SIDES picture and in a source elevation of that side), heights above ±0.00.`,
    ...index.elements.map(line),
  ].join('\n')
}
