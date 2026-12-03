/**
 * v3.60.3 (stage H5) — THE INFORMATION TRACE of one consulted run: what each request to the remote reader sent and cost,
 * every item the reader stated, and what the analyzer did with it (applied: to which element, which property, before →
 * after; refused: code and why; dropped: why; kept only as a note) — and the reverse: what the analyzer asked about and
 * got no statement for. Built only from the run's own records (exchanges/, corrections.json, observation-fates.json,
 * fact-trace.json, quality.json, events.json, local-model.json, model.json); nothing is read again, nothing is spent.
 *
 *   npx vite-node research/source-to-model/trace/information-trace.ts -- <run out dir> [<more run out dirs>…]
 *
 * Writes <run out dir>/information-trace.md and information-trace.html, and prints a one-line summary per run.
 * Names no house: everything comes from the folder given.
 */
import { existsSync, readdirSync, readFileSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'
import { CONSULT_PRICES } from '../../../packages/analysis-service/src/consult/cost.js'
import { DESCRIBE_OPERATIONS } from '../../../packages/analysis-service/src/consult/correct/registry.js'

type J = Record<string, unknown>
const read = <T = J>(dir: string, name: string): T | undefined => (existsSync(join(dir, name)) ? (JSON.parse(readFileSync(join(dir, name), 'utf8')) as T) : undefined)
const arr = <T = J>(v: unknown): T[] => (Array.isArray(v) ? (v as T[]) : [])
const str = (v: unknown, n = 160): string => (v === undefined || v === null ? '' : (typeof v === 'string' ? v : JSON.stringify(v)).replace(/\s+/g, ' ').slice(0, n))
const esc = (s: string): string => s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
const md = (s: string): string => s.replace(/\|/g, '\\|')

/** Width × height of a PNG or JPEG from its header bytes. */
function pixelSize(path: string): [number, number] | undefined {
  if (!existsSync(path)) return undefined
  const b = readFileSync(path)
  if (b[0] === 0x89 && b[1] === 0x50) return [b.readUInt32BE(16), b.readUInt32BE(20)]
  if (b[0] === 0xff && b[1] === 0xd8) {
    let i = 2
    while (i + 9 < b.length) {
      if (b[i] !== 0xff) { i += 1; continue }
      const m = b[i + 1]
      const len = b.readUInt16BE(i + 2)
      if (m >= 0xc0 && m <= 0xcf && m !== 0xc4 && m !== 0xc8 && m !== 0xcc) return [b.readUInt16BE(i + 7), b.readUInt16BE(i + 5)]
      i += 2 + len
    }
  }
  return undefined
}

type Usage = { inputTokens?: number; outputTokens?: number; cacheReadInputTokens?: number; cacheCreation5mInputTokens?: number; cacheCreation1hInputTokens?: number; cacheCreationInputTokens?: number }
function usd(model: string, u: Usage): number | undefined {
  const p = (CONSULT_PRICES as Record<string, { inputUsdPerMTok: number; outputUsdPerMTok: number; cacheReadUsdPerMTok: number; cacheWrite5mUsdPerMTok: number; cacheWrite1hUsdPerMTok: number }>)[model]
  if (!p) return undefined
  const c5 = u.cacheCreation5mInputTokens ?? (u.cacheCreation1hInputTokens ? 0 : (u.cacheCreationInputTokens ?? 0))
  return ((u.inputTokens ?? 0) * p.inputUsdPerMTok + (u.outputTokens ?? 0) * p.outputUsdPerMTok + (u.cacheReadInputTokens ?? 0) * p.cacheReadUsdPerMTok + c5 * p.cacheWrite5mUsdPerMTok + (u.cacheCreation1hInputTokens ?? 0) * p.cacheWrite1hUsdPerMTok) / 1e6
}

type Req = { seq: number; attemptId: string; role: string; stage: string; model: string; effort: string; maxTokens: number | string; stop: string; usage: Usage; usd?: number; pictures: Array<{ sha: string; px?: [number, number]; bytes: number }>; tool: string; input?: J }
type Statement = { from: string; kind: string; target: string; text: string; fate: 'APPLIED' | 'REFUSED' | 'DROPPED' | 'NOTE' | 'AGREES'; detail: string }

/** The model's elements by id, for the before → after of an applied change. */
function elementsOf(model: J | undefined): Map<string, J> {
  const out = new Map<string, J>()
  const m = (model?.model ?? model) as J | undefined
  if (!m) return out
  for (const k of ['openings', 'windows', 'doors', 'rooflights', 'roofs', 'roofPlanes', 'terraces', 'balconies', 'wallPanels', 'chimneys', 'walls', 'linearSolids', 'levels', 'assemblies', 'surfaceRegions']) for (const e of arr<J>(m[k])) out.set(String(e.id), { ...e, __coll: k })
  // a host's finish: the regions on it, by material (SET_FINISH changes these, not the wall)
  const regions = arr<J>(m.surfaceRegions)
  for (const [id, e] of out) { const on = regions.filter((r) => r.hostId === id).map((r) => String(r.materialId)).sort(); if (on.length > 0) out.set(id, { ...e, finishRegions: on.join(',') }) }
  return out
}
const SKIP = new Set(['evidence', '__coll', 'materialId'])
function diff(a: J | undefined, b: J | undefined): string {
  if (!a && !b) return ''
  if (!a) return `added (${str(b?.__coll, 20)})`
  if (!b) return `removed (${str(a.__coll, 20)})`
  const keys = [...new Set([...Object.keys(a), ...Object.keys(b)])].filter((k) => !SKIP.has(k))
  const ch = keys.filter((k) => JSON.stringify(a[k]) !== JSON.stringify(b[k])).map((k) => `${k}: ${str(a[k], 60) || '—'} → ${str(b[k], 60) || '—'}`)
  return ch.length > 0 ? ch.join('; ') : 'unchanged in the delivered model (a later change undid it, or it changed a related element)'
}

export function traceRun(dir: string): { md: string; html: string; summary: string } {
  const exDir = join(dir, 'exchanges')
  const files = existsSync(exDir) ? readdirSync(exDir) : []
  const reqs: Req[] = []
  for (const f of files.filter((x) => x.endsWith('.request.json')).sort()) {
    const r = JSON.parse(readFileSync(join(exDir, f), 'utf8')) as J
    const id = String(r.attemptId)
    const t = existsSync(join(exDir, `${id}.turn.json`)) ? (JSON.parse(readFileSync(join(exDir, `${id}.turn.json`), 'utf8')) as J) : undefined
    const turn = (t?.turn ?? {}) as J
    const tr = (r.transport ?? {}) as J
    const use = arr<J>(turn.content).filter((b) => b.type === 'tool_use')
    const last = use[use.length - 1]
    const pics = arr<J>(r.pictures).map((p) => ({ sha: String(p.sha256), bytes: Number(p.bytes ?? 0), px: pixelSize(join(exDir, 'img', `${String(p.sha256)}.png`)) ?? pixelSize(join(exDir, 'img', `${String(p.sha256)}.jpg`)) }))
    const model = String(turn.model ?? tr.model ?? '?')
    const u = (turn.usage ?? {}) as Usage
    reqs.push({ seq: Number(r.seq), attemptId: id, role: String(r.role), stage: String(r.stage ?? ''), model, effort: tr.effort ? String(tr.effort) : 'not recorded', maxTokens: (tr.maxOutputTokens as number) ?? '?', stop: String(turn.stopReason ?? (t ? '?' : 'no answer')), usage: u, ...(usd(model, u) !== undefined ? { usd: usd(model, u) } : {}), pictures: pics, tool: last ? String(last.name) : '—', ...(last ? { input: last.input as J } : {}) })
  }
  const corrections = read<J>(dir, 'corrections.json')
  const records = arr<J>(corrections?.runs).flatMap((run) => arr<J>(run.records).map((rec) => ({ ...rec, __stage: run.stage, __delivered: run.delivered })))
  const recOf = (pid: string): J | undefined => [...records].reverse().find((r) => String(r.proposalId) === pid || String(r.proposalId).endsWith(`:${pid}`))
  const before = elementsOf(read<J>(dir, 'local-model.json'))
  const after = elementsOf(read<J>(dir, 'model.json'))
  const statements: Statement[] = []
  const fateOfRecord = (rec: J | undefined, dropped: string): Pick<Statement, 'fate' | 'detail'> => {
    if (!rec) return { fate: 'DROPPED', detail: dropped }
    const st = String(rec.status)
    const ids = arr<string>((rec.bound as J | undefined)?.ids)
    if (st === 'COMMITTED') return { fate: 'APPLIED', detail: `${ids.join(', ') || String(rec.targetId)}: ${ids.map((id) => diff(before.get(id), after.get(id))).join(' | ') || str((rec.measure as J | undefined)?.why, 200)}${rec.__delivered === false ? ' (its stage was NOT delivered)' : ''}` }
    if (st === 'DUPLICATE' || st === 'NO_EFFECT') return { fate: 'AGREES', detail: `${st} ${str(rec.code, 40)}: ${str(rec.why, 220)}` }
    return { fate: 'REFUSED', detail: `${st} ${str(rec.code, 40)}: ${str(rec.why, 260)}` }
  }

  // 1. the elevation readings (SKETCH): every element of every reading, by its fate in the analyzer
  for (const row of arr<J>(read<J>(dir, 'observation-fates.json')?.rows)) {
    const fate = String(row.fate)
    const f: Statement['fate'] = fate === 'BUILT' ? 'APPLIED' : fate === 'AGREES_WITH_MODEL' ? 'AGREES' : fate === 'REFUSED_BY_SOURCE' || fate === 'NOT_BUILT' ? 'REFUSED' : fate === 'UNDECIDED' ? 'NOTE' : 'DROPPED'
    const rec = row.proposalId ? recOf(String(row.proposalId)) : undefined
    const applied = f === 'APPLIED' && rec ? fateOfRecord(rec, '').detail : ''
    statements.push({ from: `SKETCH ${String(row.side ?? '?')} (${str(row.frameId, 60).slice(-10)})`, kind: String(row.kind), target: str(row.operation, 30), text: `${String(row.kind).toLowerCase()} at x ${str((row.box as J | undefined)?.x0, 6)}–${str((row.box as J | undefined)?.x1, 6)}`, fate: f, detail: `${fate}${row.code ? ` ${String(row.code)}` : ''}: ${applied || str(row.why, 240)}` })
  }
  // 2. the printed values (METRIC)
  for (const row of arr<J>(read<J>(dir, 'fact-trace.json')?.rows)) {
    const st = String(row.status)
    const f: Statement['fate'] = st === 'APPLIED' || st === 'CORRECTED' ? 'APPLIED' : st === 'AGREES' || st === 'RETAINED' ? 'AGREES' : st === 'REFUSED' ? 'REFUSED' : 'DROPPED'
    statements.push({ from: 'METRIC', kind: String(row.class), target: str(row.param, 60), text: `"${str(row.literal, 30)}"`, fate: f, detail: `${st}: ${row.before !== undefined && row.after !== undefined && row.before !== row.after ? `${str(row.before, 20)} → ${str(row.after, 20)}; ` : ''}${str(row.why, 220)}` })
  }
  // 3. the looks and the description (ROUNDS): every proposal and every defect, by what became of it
  const looks = arr<J>(corrections?.looks)
  const quality = (read<J>(dir, 'quality.json')?.quality ?? {}) as J
  const settlement = new Map(arr<J>(quality.defects).map((d) => [String(d.id), d]))
  const reviewReqs = reqs.filter((r) => r.role === 'ROUNDS' && r.input)
  const byStage = new Map<string, Req>()
  for (const r of reviewReqs) byStage.set(r.stage, r) // the last answer of a stage is the one that stood (a re-ask replaces the first)
  // stage H7: the registry's own list (it had stayed at the four of v3.60.0 and misreported every later describing operation)
  const DESCRIBING = new Set<string>(DESCRIBE_OPERATIONS)
  for (const [stage, r] of byStage) {
    const input = r.input as J
    const look = /REVIEW-(\d+)/.exec(stage)?.[1]
    const prefix = stage === 'DESCRIBE' ? 'd:' : look ? `g${look}:` : ''
    for (const p of arr<J>(input.proposedCorrections)) {
      const pid = `${prefix}${String(p.proposalId)}`
      const rec = records.find((x) => String(x.proposalId) === pid)
      const why = stage === 'DESCRIBE' && !DESCRIBING.has(String(p.operation)) ? `not a describing operation: the description step takes ${[...DESCRIBING].join(', ')} only` : look && Number(look) > 2 ? 'the last look reviews only: its proposals are recorded, not applied (round limit)' : 'no executor record for it (filtered before execution)'
      statements.push({ from: stage, kind: String(p.operation), target: String(p.targetId), text: `${str((p.proposed as J | undefined)?.literal, 90)} ${str(Object.fromEntries(Object.entries((p.patch ?? {}) as J).filter(([k]) => k !== 'box' && k !== 'picture')), 120)}`, ...fateOfRecord(rec, why) })
    }
    for (const d of arr<J>(input.defects)) {
      const key = look ? `L${look}:${String(d.id)}` : String(d.id)
      const s = settlement.get(key) ?? settlement.get(String(d.id))
      const hasProposal = arr<J>(input.proposedCorrections).some((p) => p.defectId === d.id)
      if (hasProposal) continue
      statements.push({ from: stage, kind: `DEFECT ${String(d.severity)}`, target: `${String(d.operation)}${d.targetId ? ` ${String(d.targetId)}` : ''}`, text: str(d.about, 200), fate: 'NOTE', detail: `kept as an open note — ${s ? `${String(s.settlement)}${s.blocker ? ` (${String(s.blocker)})` : ''}` : 'no settlement recorded'}${String(d.operation) === 'UNSUPPORTED' ? `: no operation can carry it (family ${String(d.family)})` : d.blocker ? `: the reader gave no proposal (${String(d.blocker)})` : ''}` })
    }
    for (const o of arr<J>(input.observations)) statements.push({ from: stage, kind: 'OBSERVATION', target: str(o.about, 50), text: str(o.seen, 220), fate: 'NOTE', detail: 'an observation: recorded, never consumed by an operation' })
  }
  // 4. the structure read (OUTLINE / STRUCTURE_READ): what the reader said the house is
  for (const r of reqs.filter((x) => x.tool === 'report_structure' && x.input)) {
    const f = ((r.input as J).form ?? r.input) as J
    for (const [k, v] of Object.entries(f)) if (v !== null && typeof v !== 'object') statements.push({ from: 'STRUCTURE', kind: 'FORM', target: k, text: str(v, 120), fate: 'NOTE', detail: 'held against the body (arbitration) and listed as a feature the looks verify; not applied to the model' })
    for (const n of arr<J>(f.notableVolumes ?? f.features ?? f.volumes)) statements.push({ from: 'STRUCTURE', kind: 'FEATURE', target: str(n.kind ?? n.type, 40), text: str(n, 200), fate: 'NOTE', detail: 'a feature the looks verify; no operation builds it from this read' })
  }
  // 5. the reverse: what was asked about and got no statement
  const events = arr<J>((read<J>(dir, 'events.json') as unknown as { events?: J[] } | undefined)?.events ?? read<J[]>(dir, 'events.json'))
  const desc = events.find((e) => e.kind === 'MODULAR_DESCRIPTION')
  const unasked: Array<{ what: string; id: string; why: string }> = []
  for (const id of arr<string>(desc?.notChecked)) unasked.push({ what: 'description', id, why: 'the reader listed it as not found in a source picture' })
  const lastLook = [...looks].reverse().find((l) => arr<J>(l.observations).length > 0)
  const featureEvent = events.find((e) => e.kind === 'SENT_MODEL_CHECK' && e.featureMap)
  const features = String(featureEvent?.featureMap ?? '').split('\n').filter((l) => /^- F-/.test(l))
  const seenAbout = arr<J>(lastLook?.observations).map((o) => String(o.about)).join(' ')
  for (const f of features) {
    const id = /F-[A-Z0-9-]+/.exec(f)?.[0] ?? f
    if (!seenAbout.includes(id)) unasked.push({ what: 'feature map', id: f.slice(2, 120), why: 'the last look did not say whether the model shows it' })
  }

  // ---- write
  const tot = reqs.reduce((a, r) => a + (r.usd ?? 0), 0)
  const count = (f: Statement['fate']): number => statements.filter((s) => s.fate === f).length
  const summary = `${dir}: ${reqs.length} requests, ${tot.toFixed(4)} USD; ${statements.length} statements — applied ${count('APPLIED')}, agrees ${count('AGREES')}, refused ${count('REFUSED')}, dropped ${count('DROPPED')}, note only ${count('NOTE')}; ${unasked.length} asked without a statement`
  const L: string[] = []
  L.push('# Information trace', '', `Run folder: \`${dir}\`. Built from the run's own records; nothing was read again. Cost is computed from each answer's token usage at list prices (\`consult/cost.ts\`).`, '', `**${summary.replace(`${dir}: `, '')}**`, '')
  L.push('## Requests', '', '| # | role | stage | model | effort | max_tokens | stop | in / out / cache-read / cache-write tokens | USD | pictures (px) |', '|---|---|---|---|---|---|---|---|---|---|')
  for (const r of reqs) L.push(`| ${r.seq} | ${r.role} | ${r.stage} | ${r.model} | ${r.effort} | ${r.maxTokens} | ${r.stop} | ${r.usage.inputTokens ?? 0} / ${r.usage.outputTokens ?? 0} / ${r.usage.cacheReadInputTokens ?? 0} / ${(r.usage.cacheCreation5mInputTokens ?? 0) + (r.usage.cacheCreation1hInputTokens ?? 0)} | ${r.usd?.toFixed(4) ?? '?'} | ${r.pictures.length}: ${r.pictures.map((p) => (p.px ? `${p.px[0]}×${p.px[1]}` : `${Math.round(p.bytes / 1024)} kB`)).join(', ')} |`)
  L.push('', `Total: ${tot.toFixed(6)} USD.`, '')
  const groups = ['APPLIED', 'AGREES', 'REFUSED', 'DROPPED', 'NOTE'] as const
  const name: Record<string, string> = { APPLIED: 'Applied', AGREES: 'Agrees with the model (nothing to change)', REFUSED: 'Refused', DROPPED: 'Dropped or ignored', NOTE: 'Kept only as a note' }
  for (const g of groups) {
    const rows = statements.filter((s) => s.fate === g)
    L.push(`## ${name[g]} (${rows.length})`, '', '| from | kind | target | stated | what the analyzer did |', '|---|---|---|---|---|')
    for (const s of rows) L.push(`| ${md(s.from)} | ${md(s.kind)} | ${md(s.target)} | ${md(s.text)} | ${md(s.detail)} |`)
    L.push('')
  }
  L.push(`## Asked, and no statement (${unasked.length})`, '', '| asked by | element / feature | why |', '|---|---|---|')
  for (const u of unasked) L.push(`| ${u.what} | ${md(u.id)} | ${md(u.why)} |`)
  L.push('')
  // H6: what every reader said about the ROOF's form and finish, gathered in one place (the roof is built by its own stage;
  // this is the record of what the API states about it, whatever its fate)
  const roofy = statements.filter((s) => /ROOF|DORMER/i.test(s.kind) || /ROOF FORM|DORMER/i.test(s.target) || /^(mainRoofKind|mainRidgeAlong|pitchDeg|pitchStatus|eavesM|ridgeM|dormers|roofWindows|chimneys)$/.test(s.target) || /\broof|\bridge|\bvalley|\bgable|\bhip\b|\beaves?\b|\bverge/i.test(`${s.target} ${s.text}`))
  L.push(`## What the API said about the roof (${roofy.length})`, '', '| from | kind | target | stated | fate | what the analyzer did |', '|---|---|---|---|---|---|')
  for (const s of roofy) L.push(`| ${md(s.from)} | ${md(s.kind)} | ${md(s.target)} | ${md(s.text)} | ${s.fate} | ${md(s.detail)} |`)
  L.push('')
  const H: string[] = []
  H.push('<!doctype html><meta charset="utf-8"><title>Information trace</title><style>body{font:13px system-ui;margin:16px}table{border-collapse:collapse;margin:8px 0}td,th{border:1px solid #bbb;padding:2px 6px;vertical-align:top}th{background:#eee}</style>')
  H.push(`<h1>Information trace</h1><p>${esc(summary)}</p><table><tr><th>#</th><th>role</th><th>stage</th><th>model</th><th>effort</th><th>max</th><th>stop</th><th>in/out</th><th>USD</th><th>pictures</th></tr>`)
  for (const r of reqs) H.push(`<tr><td>${r.seq}</td><td>${esc(r.role)}</td><td>${esc(r.stage)}</td><td>${esc(r.model)}</td><td>${esc(r.effort)}</td><td>${r.maxTokens}</td><td>${esc(r.stop)}</td><td>${r.usage.inputTokens ?? 0}/${r.usage.outputTokens ?? 0}</td><td>${r.usd?.toFixed(4) ?? '?'}</td><td>${r.pictures.map((p) => (p.px ? `${p.px[0]}×${p.px[1]}` : '?')).join(' ')}</td></tr>`)
  H.push('</table><table><tr><th>fate</th><th>from</th><th>kind</th><th>target</th><th>stated</th><th>what the analyzer did</th></tr>')
  for (const s of statements) H.push(`<tr><td>${s.fate}</td><td>${esc(s.from)}</td><td>${esc(s.kind)}</td><td>${esc(s.target)}</td><td>${esc(s.text)}</td><td>${esc(s.detail)}</td></tr>`)
  H.push('</table><h2>Asked, and no statement</h2><table>')
  for (const u of unasked) H.push(`<tr><td>${esc(u.what)}</td><td>${esc(u.id)}</td><td>${esc(u.why)}</td></tr>`)
  H.push('</table>')
  return { md: L.join('\n'), html: H.join('\n'), summary }
}

for (const dir of process.argv.slice(2).filter((a) => a !== '--')) {
  const t = traceRun(dir)
  writeFileSync(join(dir, 'information-trace.md'), `${t.md}\n`)
  writeFileSync(join(dir, 'information-trace.html'), `${t.html}\n`)
  console.log(t.summary)
}
