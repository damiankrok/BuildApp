/**
 * Stage L1 — the baseline table: each house's LOCAL model (the phone's path, `local-run.ts`) against the shipped model
 * (the API-assisted delivery the app carries, built exactly as `packages/mobile-scene/scripts/scenes.ts` builds it) and
 * against the page's published facts. Evaluation only: nothing here reaches runtime, and the shipped models are
 * targets, never inputs to the analyzer.
 *
 *   npx vite-node research/source-to-model/l1/evaluate.ts -- --root <scratch>/stageL1 --label <run label> [--out <json>]
 *
 * For each house in <root>/houses.tsv it reads <root>/<label>/<house>/{model.json,scene.json,facts.json} and writes
 * one JSON record per house plus a summary table (stdout, markdown).
 */
import { readFileSync, writeFileSync, existsSync } from 'node:fs'
import { join } from 'node:path'
import { parseModel } from '@buildapp/model'
import type { CanonicalBuildingModel } from '@buildapp/model'
import { buildMobileSceneBundle } from '@buildapp/mobile-scene'
import { compileBuilding } from '@buildapp/geometry'
import { SCENES } from '../../../packages/mobile-scene/scripts/scenes.js'

const argv = process.argv.slice(2).filter((a) => a !== '--')
const opt = (n: string): string | undefined => (argv.indexOf(`--${n}`) >= 0 ? argv[argv.indexOf(`--${n}`) + 1] : undefined)
const root = opt('root') as string
const label = opt('label') as string

/** The shipped scene key of each evaluated house (absent: not shipped, compared with the page's facts only). */
const SHIPPED: Record<string, string> = { marcowki: 'marcowki-c-v35501', bakopy: 'bakopy-g2e-v3620', lucernie: 'lucernie-v3630', rukoli: 'rukoli-v3630', werbenach: 'werbenach-v3630', jablonkach: 'jablonkach-v3630' }

type Side = 'FRONT' | 'REAR' | 'LEFT' | 'RIGHT'
type Op = { id: string; side: Side; kind: string; c: number; w: number; y0: number; y1: number; module?: string; sashes: number; bars: number }
type Summary = {
  storeys: number
  footprint: { x: number; z: number; ringArea: number }
  ridge: number | null
  eaves: number | null
  roofs: string[]
  roofPlanes: number
  dormers: Side[]
  chimneys: number
  rooflights: number
  terraces: number
  balconies: number
  gableFrames: number
  pergolas: number
  slatScreens: number
  finishes: number
  linings: number
  roofModule: string | null
  openings: Op[]
  interiorWalls: number
  interiorWallLength: number
  interiorDoors: number
  rooms: number
  roomArea: number
}

const r2 = (v: number): number => Math.round(v * 100) / 100

function sideOfNormal(nx: number, nz: number): Side {
  if (Math.abs(nz) >= Math.abs(nx)) return nz < 0 ? 'FRONT' : 'REAR'
  return nx < 0 ? 'LEFT' : 'RIGHT'
}

function summarise(m: CanonicalBuildingModel, sceneText: string): Summary {
  const anyM = m as unknown as Record<string, Array<Record<string, unknown>>>
  const levels = new Map(m.levels.map((l) => [l.id, l]))
  const ext = m.walls.filter((w) => w.kind === 'EXTERIOR')
  const xs = ext.flatMap((w) => [w.start.x, w.end.x])
  const zs = ext.flatMap((w) => [w.start.z, w.end.z])
  const minX = Math.min(...xs)
  const minZ = Math.min(...zs)
  // footprint area: a 5 cm grid inside the ground storey's exterior walls' outer faces (ray parity over every segment)
  const groundLevels = new Set(m.levels.filter((l) => l.elevation <= 0.01).map((l) => l.id))
  const segs = ext.filter((w) => groundLevels.has(w.levelId)).map((w) => [w.start.x, w.start.z, w.end.x, w.end.z] as const)
  let cells = 0
  const g = 0.05
  for (let x = minX + g / 2; x < Math.max(...xs); x += g) for (let z = minZ + g / 2; z < Math.max(...zs); z += g) {
    let inside = false
    for (const [ax, az, bx, bz] of segs) if ((az > z) !== (bz > z) && x < ax + ((z - az) * (bx - ax)) / (bz - az)) inside = !inside
    if (inside) cells++
  }
  const ringArea = cells * g * g
  const scene = JSON.parse(sceneText) as { objects: Array<{ kind: string; id: string; bounds: { min: { y: number }; max: { y: number } } }> }
  const roofObjs = scene.objects.filter((o) => (o.kind === 'roof' || o.kind === 'roofPlane') && !/dormer/.test(o.id))
  const ridge = roofObjs.length ? r2(Math.max(...roofObjs.map((o) => o.bounds.max.y))) : null
  const eaves = roofObjs.length ? r2(Math.min(...roofObjs.map((o) => o.bounds.min.y))) : null
  const wallById = new Map(m.walls.map((w) => [w.id, w]))
  const unitByOpening = new Map<string, { module?: { type?: string; sashes?: unknown[]; bars?: unknown } }>()
  for (const u of [...(m.windows ?? []), ...(m.doors ?? [])] as Array<{ openingId: string; module?: { type?: string; sashes?: unknown[]; bars?: unknown } }>) unitByOpening.set(u.openingId, u)
  const openings: Op[] = []
  let interiorDoors = 0
  for (const o of m.openings) {
    const w = wallById.get(o.wallId)
    if (!w) continue
    if (w.kind === 'INTERIOR') { interiorDoors++; continue }
    const L = Math.hypot(w.end.x - w.start.x, w.end.z - w.start.z)
    const ux = (w.end.x - w.start.x) / L
    const uz = (w.end.z - w.start.z) / L
    const side = sideOfNormal(uz, -ux)
    const t = o.offset + o.width / 2
    const cx = w.start.x + ux * t - minX
    const cz = w.start.z + uz * t - minZ
    const lvl = levels.get(w.levelId)
    const y0 = (lvl?.elevation ?? 0) + (w.baseOffset ?? 0) + o.sill
    const u = unitByOpening.get(o.id)
    const bars = u?.module?.bars as { vertical?: unknown[]; horizontal?: unknown[] } | number | undefined
    const nb = typeof bars === 'number' ? bars : (Array.isArray((bars as { vertical?: unknown[] })?.vertical) ? (bars as { vertical: unknown[] }).vertical.length : 0) + (Array.isArray((bars as { horizontal?: unknown[] })?.horizontal) ? (bars as { horizontal: unknown[] }).horizontal.length : 0)
    openings.push({ id: o.id, side, kind: o.kind, c: r2(side === 'FRONT' || side === 'REAR' ? cx : cz), w: r2(o.width), y0: r2(y0), y1: r2(y0 + o.height), ...(u?.module?.type ? { module: u.module.type } : {}), sashes: u?.module?.sashes?.length ?? 0, bars: nb })
  }
  const interior = m.walls.filter((w) => w.kind === 'INTERIOR')
  const assemblies = anyM.assemblies ?? []
  const dormerSides: Side[] = []
  for (const a of assemblies.filter((x) => x.kind === 'DORMER')) {
    const id = String(a.id)
    const s = /front/.test(id) ? 'FRONT' : /rear/.test(id) ? 'REAR' : /left/.test(id) ? 'LEFT' : /right/.test(id) ? 'RIGHT' : 'FRONT'
    dormerSides.push(s)
  }
  const roofKinds = [...(m.roofs ?? []).map((r) => `${r.kind}${r.kind !== 'FLAT' ? `/${r.ridgeAxis}/${Math.round(r.pitchDeg)}°` : ''}`), ...assemblies.filter((a) => a.kind === 'ROOF' && !/dormer/.test(String(a.id))).map((a) => `ASM:${String(a.classification)}`)]
  const roofModule = ((m.roofs ?? []).find((r) => (r as { assembly?: { module?: string } }).assembly?.module) as { assembly?: { module?: string } } | undefined)?.assembly?.module ?? (assemblies.find((a) => a.kind === 'ROOF' && a.module) ? String((assemblies.find((a) => a.kind === 'ROOF' && a.module)?.module as { module?: string })?.module ?? 'MODULE') : null)
  const rooms = (m.rooms ?? []) as Array<{ polygon: Array<{ x: number; z: number }> }>
  const roomArea = rooms.reduce((s, r) => { let a = 0; const p = r.polygon; for (let i = 0; i < p.length; i++) { const q = p[(i + 1) % p.length]; a += p[i].x * q.z - q.x * p[i].z } return s + Math.abs(a) / 2 }, 0)
  return {
    storeys: m.levels.length,
    footprint: { x: r2(Math.max(...xs) - minX), z: r2(Math.max(...zs) - minZ), ringArea: r2(ringArea) },
    ridge, eaves,
    roofs: roofKinds,
    roofPlanes: (anyM.roofPlanes ?? []).filter((p) => !/dormer/.test(String(p.id))).length,
    dormers: dormerSides,
    chimneys: (m.chimneys ?? []).length,
    rooflights: (anyM.rooflights ?? []).length,
    terraces: (anyM.terraces ?? []).length,
    balconies: (anyM.balconies ?? []).length,
    gableFrames: (anyM.wallPanels ?? []).length,
    pergolas: assemblies.filter((a) => a.kind === 'PERGOLA').length,
    slatScreens: assemblies.filter((a) => a.kind === 'SLAT_SCREEN' || /slat/i.test(String(a.id))).length,
    finishes: (anyM.surfaceRegions ?? []).length,
    linings: (anyM.surfaceRegions ?? []).filter((s) => /lining/i.test(String(s.id)) || s.face === 'SOFFIT').length,
    roofModule,
    openings,
    interiorWalls: interior.length,
    interiorWallLength: r2(interior.reduce((s, w) => s + Math.hypot(w.end.x - w.start.x, w.end.z - w.start.z), 0)),
    interiorDoors,
    rooms: rooms.length,
    roomArea: r2(roomArea),
  }
}

/** Openings matched side by side: same side, centre within 1.0 m, bottoms within 0.8 m; greedy by distance. */
function matchOpenings(a: Op[], b: Op[]): { matched: number; meanErr: number | null; perSide: Record<Side, [number, number]>; moduleAgree: number } {
  const perSide = { FRONT: [0, 0], REAR: [0, 0], LEFT: [0, 0], RIGHT: [0, 0] } as Record<Side, [number, number]>
  for (const o of a) perSide[o.side][0]++
  for (const o of b) perSide[o.side][1]++
  const pairs: Array<[number, number, number]> = []
  a.forEach((x, i) => b.forEach((y, j) => { if (x.side === y.side && Math.abs(x.c - y.c) <= 1.0 && Math.abs(x.y0 - y.y0) <= 0.8) pairs.push([Math.abs(x.c - y.c) + 0.5 * Math.abs(x.y0 - y.y0), i, j]) }))
  pairs.sort((p, q) => p[0] - q[0])
  const ua = new Set<number>(); const ub = new Set<number>(); const errs: number[] = []
  let moduleAgree = 0
  for (const [, i, j] of pairs) { if (ua.has(i) || ub.has(j)) continue; ua.add(i); ub.add(j); errs.push(Math.abs(a[i].c - b[j].c)); if (a[i].module && a[i].module === b[j].module && a[i].sashes === b[j].sashes) moduleAgree++ }
  return { matched: errs.length, meanErr: errs.length ? r2(errs.reduce((s, e) => s + e, 0) / errs.length) : null, perSide, moduleAgree }
}

const houses = readFileSync(join(root, 'houses.tsv'), 'utf8').trim().split('\n').map((l) => l.split('\t')[0])
const shippedCache = new Map<string, { model: CanonicalBuildingModel; scene: string }>()
const shippedOf = (key: string): { model: CanonicalBuildingModel; scene: string } => {
  const hit = shippedCache.get(key)
  if (hit) return hit
  const spec = SCENES.find((s) => s.key === key)
  if (!spec) throw new Error(`no shipped scene ${key}`)
  const model = spec.build()
  const scene = JSON.stringify(buildMobileSceneBundle(model, { scene: compileBuilding(model) }))
  const v = { model, scene }
  shippedCache.set(key, v)
  return v
}
const records: Record<string, unknown> = {}
const rows: string[] = []
rows.push('| house | LOCAL | storeys L/S | footprint L / S (fact m²) | ridge L/S (fact h) | eaves L/S | roofs L | roofs S | dormers L/S | chimneys L/S | rooflights L/S | ext. openings L/S, matched, mean err | modules agree | int. walls L/S | int. doors L/S | rooms L/S | terraces L/S | gable frames L/S | pergolas L/S | finishes L/S |')
rows.push('|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|')
for (const h of houses) {
  const dir = join(root, label, h)
  if (!existsSync(join(dir, 'result.json'))) continue
  const result = JSON.parse(readFileSync(join(dir, 'result.json'), 'utf8')) as { status: string; reasonCode?: string; localDescribe?: unknown }
  const shippedKey = SHIPPED[h]
  const S = shippedKey ? (() => { const s = shippedOf(shippedKey); return summarise(s.model, s.scene) })() : undefined
  if (result.status !== 'COMPLETED') {
    records[h] = { status: result.status, reasonCode: result.reasonCode ?? null, shipped: S ?? null }
    rows.push(`| ${h} | FAILED ${result.reasonCode ?? ''} | – | – | – | – | – | ${S ? S.roofs.join(', ') : ''} | – | – | – | – | – | – | – | – | – | – | – | – |`)
    continue
  }
  const L = summarise(parseModel(readFileSync(join(dir, 'model.json'), 'utf8')), readFileSync(join(dir, 'scene.json'), 'utf8'))
  const facts = JSON.parse(readFileSync(join(dir, 'facts.json'), 'utf8')) as { publishedFacts: Array<{ key: string; value: number }>; publishedRooms: Array<{ area: number; storey: string }> }
  const fact = (k: string): number | undefined => facts.publishedFacts.find((f) => f.key === k)?.value
  const match = S ? matchOpenings(L.openings, S.openings) : undefined
  records[h] = { status: 'COMPLETED', local: L, shipped: S ?? null, match: match ?? null, facts: { footprint: fact('footprint_area') ?? null, height: fact('building_height') ?? null, roomsPublished: facts.publishedRooms.length, roomAreaPublished: r2(facts.publishedRooms.reduce((s, r) => s + r.area, 0)) }, localDescribe: result.localDescribe ?? null }
  const sv = <T,>(f: (s: Summary) => T): string => (S ? String(f(S)) : '–')
  rows.push(`| ${h} | OK | ${L.storeys}/${sv((s) => s.storeys)} | ${L.footprint.ringArea} / ${sv((s) => s.footprint.ringArea)} (${fact('footprint_area') ?? '?'}) | ${L.ridge}/${sv((s) => s.ridge)} (${fact('building_height') ?? '?'}) | ${L.eaves}/${sv((s) => s.eaves)} | ${L.roofs.join(', ')} | ${sv((s) => s.roofs.join(', '))} | ${L.dormers.length}/${sv((s) => s.dormers.length)} | ${L.chimneys}/${sv((s) => s.chimneys)} | ${L.rooflights}/${sv((s) => s.rooflights)} | ${L.openings.length}/${sv((s) => s.openings.length)}${match ? `, ${match.matched}, ${match.meanErr ?? '–'} m` : ''} | ${match ? match.moduleAgree : '–'} | ${L.interiorWalls}/${sv((s) => s.interiorWalls)} | ${L.interiorDoors}/${sv((s) => s.interiorDoors)} | ${L.rooms}/${sv((s) => s.rooms)} (${facts.publishedRooms.length}) | ${L.terraces}/${sv((s) => s.terraces)} | ${L.gableFrames}/${sv((s) => s.gableFrames)} | ${L.pergolas}/${sv((s) => s.pergolas)} | ${L.finishes}/${sv((s) => s.finishes)} |`)
}
if (opt('out')) writeFileSync(opt('out') as string, `${JSON.stringify(records, null, 1)}\n`)
process.stdout.write(`${rows.join('\n')}\n`)
process.exit(0)
