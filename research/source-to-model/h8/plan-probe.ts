/**
 * Stage H8 — the numeric plan read on ONE picture, outside the pipeline: the exact PNG a run sent (or would send) for a
 * plan frame, read live or replayed, parsed and checked. Used for the contract probe and to read a storey without
 * re-running the whole analysis; the recorded turns are the same shape `--plan-read-replay` takes.
 *
 *   npx vite-node research/source-to-model/h8/plan-probe.ts -- --png <picture.png> --frame <frameId> --storey GROUND
 *       --out <dir> [--live --ledger <json> --ceiling <usd>] [--replay <turns.json>] [--effort high] [--model <id>]
 *
 * The key is read from the process environment by the transport only. The picture stays outside the repository.
 */
import { createHash } from 'node:crypto'
import { mkdirSync, readFileSync, writeFileSync, existsSync } from 'node:fs'
import { join } from 'node:path'
import { decodeImage, startDecoders } from '@buildapp/source-package'
import { stableJson } from '@buildapp/source-common'
import { anthropicConsultant } from '../../../packages/analysis-service/src/consult/anthropic.js'
import { CONSULT_PRICES } from '../../../packages/analysis-service/src/consult/cost.js'
import type { ConsultantModel, ConsultEffort, ModelTurn } from '../../../packages/analysis-service/src/consult/loop.js'
import { readPlans } from '../../../packages/analysis-service/src/consult/plan-read.js'
import { ledgerSpend } from '../v35417/ledger.js'

const argv = process.argv.slice(2).filter((a) => a !== '--')
const opt = (n: string): string | undefined => (argv.indexOf(`--${n}`) >= 0 ? argv[argv.indexOf(`--${n}`) + 1] : undefined)
const out = opt('out') as string
mkdirSync(out, { recursive: true })
const modelId = opt('model') ?? 'claude-opus-5-5'
const effort = (opt('effort') ?? 'high') as ConsultEffort
type Recorded = { request: { systemSha: string; note: string; latencyMs?: number; at?: string; imageSha256?: string }; turn: ModelTurn }
/** the sha256 of the picture a request carries (a recorded answer is replayed for the same picture only) */
const imageShaOf = (req: { messages: unknown[] }): string | undefined => { const img = JSON.stringify(req.messages).match(/"data":"([^"]+)"/)?.[1]; return img ? createHash('sha256').update(Buffer.from(img, 'base64')).digest('hex') : undefined }
const turns: Recorded[] = existsSync(join(out, 'plan-read-turns.json')) && !argv.includes('--fresh') ? (JSON.parse(readFileSync(join(out, 'plan-read-turns.json'), 'utf8')) as Recorded[]) : []
let transport: ConsultantModel
if (argv.includes('--live')) {
  const live = anthropicConsultant({ model: modelId, maxOutputTokens: Number(opt('max-tokens') ?? 32000), timeoutMs: 900_000, effort })
  if (!live.available()) throw new Error('no API key in this process environment')
  transport = { ...live, send: async (req) => { const t0 = Date.now(); const t = await live.send(req); turns.push({ request: { systemSha: req.system.slice(0, 40), note: `plan-read ${opt('frame')}`, latencyMs: Date.now() - t0, at: new Date(t0).toISOString(), imageSha256: imageShaOf(req) }, turn: t }); writeFileSync(join(out, 'plan-read-turns.json'), `${JSON.stringify(turns, null, 1)}\n`); return t } }
} else {
  const rec = JSON.parse(readFileSync(opt('replay') as string, 'utf8')) as Recorded[]
  const k = Number(opt('index') ?? 0)
  transport = { id: 'replay', model: modelId, maxOutputTokens: 32000, effort, send: async () => ({ ...rec[k].turn, usage: { inputTokens: 0, outputTokens: 0 } }) }
}
const spend = argv.includes('--live') ? ledgerSpend({ phase: 'plan-read-probe', house: opt('house') ?? '-', variant: 'H8' }, { path: opt('ledger') as string, openingUsd: 0, ceilingUsd: Number(opt('ceiling') ?? 4.5) }) : undefined
await startDecoders()
const raster = decodeImage(new Uint8Array(readFileSync(opt('png') as string)))
const summary = await readPlans({ model: transport, price: CONSULT_PRICES[modelId], ...(spend ? { spend } : {}), record: (e) => process.stderr.write(`${JSON.stringify(e).slice(0, 300)}\n`) }, [{ frameId: opt('frame') as string, storey: opt('storey') ?? 'GROUND', raster, caption: opt('caption') ?? '' }])
writeFileSync(join(out, `plan-read-${opt('storey') ?? 'GROUND'}.json`), `${stableJson(summary)}\n`)
const r = summary.reads[0]
const p = r.plan
console.log(`${r.response}; usd ${summary.usd}; walls ${p?.walls.length ?? 0} (${p?.walls.filter((w) => w.kind === 'PARTITION').length ?? 0} partitions), openings ${p?.openings.length ?? 0}, rooms ${p?.rooms.length ?? 0}, stairs ${p?.stairs.length ?? 0}, chains ${p?.chains.length ?? 0}; refused ${r.refused.length}`)
for (const c of p?.checks ?? []) console.log(`  ${c.effect} ${c.code}: ${c.why.slice(0, 200)}`)
for (const q of r.refused.filter((x) => !p)) console.log(`  ${q}`)
process.exit(0)
