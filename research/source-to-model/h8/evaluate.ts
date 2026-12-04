/**
 * Stage H8 — the numeric plan read held against a reference interior, and what it changed in the delivered model.
 *
 *   npx vite-node research/source-to-model/h8/evaluate.ts -- --run <out dir> [--base <out dir>] [--truth <scene.json|model.json>] [--json <file>]
 *
 * <run>/plan-read.json carries the read and its reconciliation (walls, openings, rooms in the model's frame); <run>/model.json
 * is the delivered model; <base>/model.json the same recorded answers without the plan read. The reference is a shipped
 * scene (walls and openings by their bounds: axis-aligned) or a canonical model. Every number printed is measured here.
 */
import { readFileSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'

const argv = process.argv.slice(2).filter((a) => a !== '--')
const opt = (n: string): string | undefined => (argv.indexOf(`--${n}`) >= 0 ? argv[argv.indexOf(`--${n}`) + 1] : undefined)
type P2 = { x: number; z: number }
type Seg = { id: string; level: string; a: P2; b: P2; t: number; kind: 'EXTERIOR' | 'INTERIOR' }
type Op = { id: string; level: string; c: P2; w: number; kind: string; interior: boolean }
const sub = (p: P2, q: P2): P2 => ({ x: p.x - q.x, z: p.z - q.z })
const len = (p: P2): number => Math.hypot(p.x, p.z)
const r2 = (v: number): number => Math.round(v * 100) / 100

function fromModel(m: { walls: Array<{ id: string; levelId: string; start: P2; end: P2; thickness: number; kind: 'EXTERIOR' | 'INTERIOR' }>; openings: Array<{ id: string; wallId: string; offset: number; width: number; kind: string }> }): { walls: Seg[]; ops: Op[] } {
  const walls = m.walls.map((w) => {
    const L = len(sub(w.end, w.start))
    const u = { x: (w.end.x - w.start.x) / L, z: (w.end.z - w.start.z) / L }
    const n = { x: -u.z * w.thickness / 2, z: u.x * w.thickness / 2 }
    return { id: w.id, level: w.levelId, a: { x: w.start.x + n.x, z: w.start.z + n.z }, b: { x: w.end.x + n.x, z: w.end.z + n.z }, t: w.thickness, kind: w.kind, u }
  })
  const ops = m.openings.flatMap((o) => { const w = walls.find((q) => q.id === o.wallId); if (!w) return []; const s = o.offset + o.width / 2; return [{ id: o.id, level: w.level, c: { x: w.a.x + w.u.x * s, z: w.a.z + w.u.z * s }, w: o.width, kind: o.kind, interior: w.kind === 'INTERIOR' }] })
  return { walls: walls.map(({ u: _u, ...q }) => q), ops }
}
function fromScene(s: { objects: Array<{ kind: string; id: string; levelId?: string; bounds: { min: { x: number; z: number }; max: { x: number; z: number } }; facts?: Array<{ label: string; value: string }> }> }): { walls: Seg[]; ops: Op[] } {
  const fact = (o: { facts?: Array<{ label: string; value: string }> }, k: string): string | undefined => o.facts?.find((f) => f.label === k)?.value
  const walls: Seg[] = s.objects.filter((o) => o.kind === 'wall').map((o) => {
    const [dx, dz] = [o.bounds.max.x - o.bounds.min.x, o.bounds.max.z - o.bounds.min.z]
    const t = Number((fact(o, 'Thickness') ?? '0').replace(/[^0-9.]/g, '')) || Math.min(dx, dz)
    const alongX = dx >= dz
    const cz = (o.bounds.min.z + o.bounds.max.z) / 2
    const cx = (o.bounds.min.x + o.bounds.max.x) / 2
    return { id: o.id, level: o.levelId ?? '', a: alongX ? { x: o.bounds.min.x, z: cz } : { x: cx, z: o.bounds.min.z }, b: alongX ? { x: o.bounds.max.x, z: cz } : { x: cx, z: o.bounds.max.z }, t, kind: /Interior/i.test(fact(o, 'Type') ?? '') ? 'INTERIOR' : 'EXTERIOR' }
  })
  const ops: Op[] = s.objects.filter((o) => o.kind === 'opening').map((o) => {
    const c = { x: (o.bounds.min.x + o.bounds.max.x) / 2, z: (o.bounds.min.z + o.bounds.max.z) / 2 }
    const host = walls.filter((w) => w.level === (o.levelId ?? '')).map((w) => ({ w, d: segDist(c, w) })).sort((p, q) => p.d - q.d)[0]
    return { id: o.id, level: o.levelId ?? '', c, w: Number((fact(o, 'Width') ?? '0').replace(/[^0-9.]/g, '')), kind: (fact(o, 'Type') ?? '').toUpperCase(), interior: host?.w.kind === 'INTERIOR' && host.d < host.w.t }
  })
  return { walls, ops }
}
function segDist(p: P2, s: { a: P2; b: P2 }): number {
  const d = sub(s.b, s.a)
  const L = len(d)
  const t = Math.max(0, Math.min(L, ((p.x - s.a.x) * d.x + (p.z - s.a.z) * d.z) / L))
  return len(sub(p, { x: s.a.x + (d.x * t) / L, z: s.a.z + (d.z * t) / L }))
}
/** Two wall lines: across distance, overlap share of the shorter, the end errors. */
function sameLine(a0: P2, a1: P2, b0: P2, b1: P2): { across: number; overlap: number } | undefined {
  const La = len(sub(a1, a0))
  const ua = { x: (a1.x - a0.x) / La, z: (a1.z - a0.z) / La }
  const ub0 = sub(b1, b0)
  const Lb = len(ub0)
  if (Math.abs(ua.x * ub0.z - ua.z * ub0.x) / Lb > 0.2) return undefined
  const cr = (p: P2): number => (p.x - a0.x) * ua.z - (p.z - a0.z) * ua.x
  const across = Math.abs(cr(b0) + cr(b1)) / 2
  const t0 = (b0.x - a0.x) * ua.x + (b0.z - a0.z) * ua.z
  const t1 = (b1.x - a0.x) * ua.x + (b1.z - a0.z) * ua.z
  const ov = Math.min(La, Math.max(t0, t1)) - Math.max(0, Math.min(t0, t1))
  return { across, overlap: ov / Math.min(La, Math.abs(t1 - t0)) }
}

const run = opt('run') as string
const pr = JSON.parse(readFileSync(join(run, 'plan-read.json'), 'utf8'))
const delivered = JSON.parse(readFileSync(join(run, 'model.json'), 'utf8'))
const base = opt('base') ? JSON.parse(readFileSync(join(opt('base') as string, 'model.json'), 'utf8')) : undefined
const truthPath = opt('truth')
const truthRaw = truthPath ? JSON.parse(readFileSync(truthPath, 'utf8')) : undefined
const truth = truthRaw ? (truthRaw.objects ? fromScene(truthRaw) : fromModel(truthRaw)) : undefined
const out: Record<string, unknown> = { run, truth: truthPath ?? null, storeys: [] as unknown[] }
const lines: string[] = []
for (const st of pr.reconcile?.storeys ?? []) {
  const lvl = st.levelId as string
  const row: Record<string, unknown> = { storey: st.storey, frameId: st.frameId, level: lvl, frame: st.frame, counts: st.counts }
  lines.push(`## ${st.storey} (${st.frameId}) on ${lvl}: frame ${st.frame.standing} — read ${st.frame.readM.join(' × ')} m, model ${st.frame.modelM.join(' × ')} m`)
  const parts = (st.walls as Array<{ id: string; kind: string; a: P2; b: P2; thicknessM: number; standing: string; witnesses: string[] }>).filter((w) => w.kind === 'PARTITION')
  const ext = (st.walls as Array<{ kind: string; standing: string; match?: { acrossCm: number } }>).filter((w) => w.kind === 'EXTERIOR')
  const standingOf = (xs: Array<{ standing: string }>): Record<string, number> => xs.reduce((a, x) => ({ ...a, [x.standing]: (a[x.standing] ?? 0) + 1 }), {} as Record<string, number>)
  row.partitions = { n: parts.length, standing: standingOf(parts) }
  row.exterior = { n: ext.length, standing: standingOf(ext), acrossCm: ext.filter((w) => w.match).map((w) => w.match?.acrossCm) }
  lines.push(`- partitions read ${parts.length} ${JSON.stringify(standingOf(parts))}; exterior runs ${ext.length} ${JSON.stringify(standingOf(ext))}, across errors vs the model's exterior walls (cm) ${JSON.stringify(ext.filter((w) => w.match).map((w) => w.match?.acrossCm))}`)
  if (truth && st.frame.standing !== 'DISPUTED') {
    const tParts = truth.walls.filter((w) => w.level === lvl && w.kind === 'INTERIOR')
    const used = new Set<string>()
    const matches = parts.map((p) => {
      const best = tParts.map((t) => ({ t, s: sameLine(p.a, p.b, t.a, t.b) })).filter((q) => q.s && q.s.across <= 0.25 + q.t.t / 2 + p.thicknessM / 2 && q.s.overlap >= 0.4).sort((x, y) => (x.s?.across ?? 9) - (y.s?.across ?? 9))[0]
      if (best) used.add(best.t.id)
      return { id: p.id, standing: p.standing, truth: best?.t.id ?? null, acrossCm: best?.s ? Math.round(best.s.across * 100) : null, lengthCm: best ? Math.round((len(sub(p.b, p.a)) - len(sub(best.t.b, best.t.a))) * 100) : null }
    })
    const missed = tParts.filter((t) => !used.has(t.id) && !matches.some((q) => q.truth === t.id)).map((t) => t.id)
    const hit = matches.filter((q) => q.truth)
    row.partitionsVsTruth = { truth: tParts.length, matched: hit.length, extra: matches.filter((q) => !q.truth).map((q) => q.id), missed, acrossCm: hit.map((q) => q.acrossCm), meanAcrossCm: hit.length ? r2(hit.reduce((s, q) => s + (q.acrossCm ?? 0), 0) / hit.length) : null, rows: matches }
    lines.push(`- vs reference: ${tParts.length} partitions; matched ${hit.length} (across error cm ${JSON.stringify(hit.map((q) => q.acrossCm))}, mean ${row.partitionsVsTruth && (row.partitionsVsTruth as { meanAcrossCm: number | null }).meanAcrossCm}); read but not in the reference ${JSON.stringify(matches.filter((q) => !q.truth).map((q) => q.id))}; reference not read ${JSON.stringify(missed)}`)
    const reads = st.openings as Array<{ id: string; kind: string; centre: P2; widthM: number; standing: string; wallId: string }>
    const isPart = new Set(parts.map((p) => p.id))
    const tOps = truth.ops.filter((o) => o.level === lvl)
    const opRows = reads.map((o) => {
      const cands = tOps.filter((t) => t.interior === isPart.has(o.wallId))
      const best = cands.map((t) => ({ t, d: len(sub(t.c, o.centre)) })).sort((x, y) => x.d - y.d)[0]
      return { id: o.id, kind: o.kind, interior: isPart.has(o.wallId), standing: o.standing, truth: best && best.d <= 0.6 ? best.t.id : null, centreCm: best ? Math.round(best.d * 100) : null, widthCm: best && best.d <= 0.6 ? Math.round((o.widthM - best.t.w) * 100) : null }
    })
    const doorRows = opRows.filter((q) => q.interior)
    const winRows = opRows.filter((q) => !q.interior)
    const tDoors = tOps.filter((t) => t.interior)
    const tExt = tOps.filter((t) => !t.interior)
    row.doorsVsTruth = { truth: tDoors.length, read: doorRows.length, matched: doorRows.filter((q) => q.truth).length, centreCm: doorRows.filter((q) => q.truth).map((q) => q.centreCm), rows: doorRows }
    row.exteriorOpeningsVsTruth = { truth: tExt.length, read: winRows.length, matched: winRows.filter((q) => q.truth).length, centreCm: winRows.filter((q) => q.truth).map((q) => q.centreCm), widthCm: winRows.filter((q) => q.truth).map((q) => q.widthCm), rows: winRows }
    lines.push(`- interior doors: reference ${tDoors.length}, read ${doorRows.length}, matched within 60 cm ${doorRows.filter((q) => q.truth).length} (centre error cm ${JSON.stringify(doorRows.filter((q) => q.truth).map((q) => q.centreCm))})`)
    lines.push(`- exterior openings: reference ${tExt.length}, read ${winRows.length}, matched ${winRows.filter((q) => q.truth).length} (centre cm ${JSON.stringify(winRows.filter((q) => q.truth).map((q) => q.centreCm))}, width cm ${JSON.stringify(winRows.filter((q) => q.truth).map((q) => q.widthCm))})`)
  }
  // the trust policy (H8, the OWNER's decision): what the read's closure did, and what the old witness gate would have let in
  const read = (pr.reads as Array<{ frameId: string; plan?: { closure?: { state: string; why: string; scale?: { x: number; y: number }; proportionScalePxPerM?: number }; adjustments?: Array<{ subject: string; from: number; to: number; why: string }>; checks: Array<{ code: string; effect: string }>; selfChecks?: Array<{ ok: boolean }> } }>).find((q) => q.frameId === st.frameId)?.plan
  if (read) {
    const adj = read.adjustments ?? []
    const byKind = (re: RegExp): number => adj.filter((q) => re.test(q.why)).length
    const codes = read.checks.reduce((a2, c) => ({ ...a2, [c.code]: (a2[c.code] ?? 0) + 1 }), {} as Record<string, number>)
    row.trust = { closure: read.closure ?? null, adjustments: adj.length, orthogonal: byKind(/orthogonal/), oneLine: byKind(/one line/), snapped: byKind(/snapped/), frame: adj.filter((q) => q.subject.startsWith('frame.')).map((q) => q.why), carried: byKind(/carried|scaled/), checks: codes, readerSelfChecks: { n: (read.selfChecks ?? []).length, flagged: (read.selfChecks ?? []).filter((q) => !q.ok).length } }
    lines.push(`- trust policy: closure ${read.closure?.state ?? '—'}${read.closure?.scale ? ` (scale x ${read.closure.scale.x}, y ${read.closure.scale.y})` : ''}; ${adj.length} adjustment(s): orthogonal ${byKind(/orthogonal/)}, onto one line ${byKind(/one line/)}, ends snapped ${byKind(/snapped/)}, openings carried ${byKind(/carried|scaled/)}; proportion px/m ${read.closure?.proportionScalePxPerM ?? '—'}; checks ${JSON.stringify(codes)}; reader's self-checks ${(read.selfChecks ?? []).length} (${(read.selfChecks ?? []).filter((q) => !q.ok).length} flagged)`)
  }
  const oldGate = parts.filter((p) => p.standing === 'AGREED' && (p.witnesses.includes('PLAN_INK')) && !p.witnesses.some((w) => ['MODEL_PARTITION', 'PLAN_SKELETON', 'MODEL_EXTERIOR_WALL'].includes(w)))
  const newGate = parts.filter((p) => !p.witnesses.some((w) => ['MODEL_PARTITION', 'PLAN_SKELETON', 'MODEL_EXTERIOR_WALL'].includes(w)))
  row.policy = { oldWouldBuild: oldGate.map((p) => p.id), newBuilds: newGate.map((p) => p.id), signalDisputed: parts.filter((p) => p.standing === 'DISPUTED').map((p) => p.id) }
  lines.push(`- partitions the model lacks: the old witness gate would build ${JSON.stringify(oldGate.map((p) => p.id))}; the new policy proposes ${JSON.stringify(newGate.map((p) => p.id))}; signals that disagree (no ink) ${JSON.stringify(parts.filter((p) => p.standing === 'DISPUTED').map((p) => p.id))}`)
  const roofs = (st.roofs ?? []) as Array<{ id: string; kind: string; ridge: string; eavesM: number | null; ridgeM: number | null; status: { eaves: string; ridge: string }; meets: Array<{ roofId: string; how: string }>; model: Array<{ id: string; kind: string; eavesM: number }>; standing: string; footprint: { minX: number; maxX: number; minZ: number; maxZ: number } }>
  if (roofs.length > 0) {
    row.roofs = roofs
    lines.push(`- roofs read ${roofs.length}: ${roofs.map((q) => `${q.id} ${q.kind} ridge ${q.ridge} ${(q.footprint.maxX - q.footprint.minX).toFixed(1)}×${(q.footprint.maxZ - q.footprint.minZ).toFixed(1)} m eaves ${q.eavesM ?? '—'}(${q.status.eaves[0]}) ridge ${q.ridgeM ?? '—'}(${q.status.ridge[0]}) ${q.meets.map((m) => `${m.how}→${m.roofId}`).join(',')} [model: ${q.model.map((m) => `${m.id} ${m.kind} e${m.eavesM}`).join(', ') || 'none'}] ${q.standing}`).join('; ')}`)
  }
  const rooms = st.rooms as Array<{ id: string; name: string; printedAreaM2: number | null; polygonAreaM2?: number; standing: string }>
  row.rooms = rooms.map((q) => ({ id: q.id, name: q.name, pageM2: q.printedAreaM2, polygonM2: q.polygonAreaM2 ?? null, standing: q.standing }))
  lines.push(`- rooms (page area → read polygon): ${rooms.map((q) => `${q.name} ${q.printedAreaM2 ?? '—'}→${q.polygonAreaM2 !== undefined ? q.polygonAreaM2.toFixed(2) : '—'} ${q.standing[0]}`).join('; ')}`)
  ;(out.storeys as unknown[]).push(row)
}
// what the delivered model gained against the base
if (base) {
  const ids = (m: { walls: Array<{ id: string }>; openings: Array<{ id: string }> }): Set<string> => new Set([...m.walls.map((w) => w.id), ...m.openings.map((o) => o.id)])
  const b = ids(base)
  const added = [...ids(delivered)].filter((id) => !b.has(id))
  const lost = [...b].filter((id) => !ids(delivered).has(id))
  const dm = fromModel(delivered)
  const addedWalls = dm.walls.filter((w) => added.includes(w.id))
  const addedOps = dm.ops.filter((o) => added.includes(o.id))
  const vs = truth ? addedWalls.map((w) => { const best = truth.walls.filter((t) => t.level === w.level).map((t) => ({ t, s: sameLine(w.a, w.b, t.a, t.b) })).filter((q) => q.s && q.s.overlap >= 0.4).sort((x, y) => (x.s?.across ?? 9) - (y.s?.across ?? 9))[0]; return { id: w.id, truth: best?.t.id ?? null, acrossCm: best?.s ? Math.round(best.s.across * 100) : null } }) : []
  out.delivered = { added, lost, addedWalls: addedWalls.map((w) => ({ id: w.id, level: w.level, lengthM: r2(len(sub(w.b, w.a))), t: w.t })), addedOpenings: addedOps.map((o) => ({ id: o.id, level: o.level, widthM: r2(o.w) })), addedWallsVsTruth: vs, interiorWalls: { base: base.walls.filter((w: { kind: string }) => w.kind === 'INTERIOR').length, delivered: delivered.walls.filter((w: { kind: string }) => w.kind === 'INTERIOR').length } }
  lines.push(`## delivered vs base: ${added.length} element(s) added (${addedWalls.length} walls, ${addedOps.length} openings), ${lost.length} lost; interior walls ${(out.delivered as { interiorWalls: { base: number; delivered: number } }).interiorWalls.base} → ${(out.delivered as { interiorWalls: { base: number; delivered: number } }).interiorWalls.delivered}${truth && vs.length ? `; added walls vs reference ${JSON.stringify(vs)}` : ''}`)
}
console.log(lines.join('\n'))
if (opt('json')) writeFileSync(opt('json') as string, `${JSON.stringify(out, null, 1)}\n`)
process.exit(0)
