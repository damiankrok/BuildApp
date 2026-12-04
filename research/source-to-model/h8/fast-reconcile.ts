/**
 * Stage H8 (0 USD) — the plan-read stage alone on a delivered model: a recorded plan read parsed with the current code,
 * laid on the model by the plan frame the run recorded (`PLAN_FRAME_OF_MODEL`), reconciled, and its wall operations run
 * through the executor. A development harness (minutes, not a full replay): the evaluation numbers come from full replays.
 *
 *   npx vite-node research/source-to-model/h8/fast-reconcile.ts -- --run <out dir of a run> --turns <plan-read-turns.json>
 *       --png <the plan picture as sent> --frame <frameId> --out <dir> [--storey GROUND]
 *
 * Writes <out>/plan-read.json (reads + reconcile, as a run writes it) and <out>/model.json, for `evaluate.ts`.
 */
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'
import { decodeImage, startDecoders } from '@buildapp/source-package'
import { parseModel, serializeModel } from '@buildapp/model'
import { stableJson } from '@buildapp/source-common'
import type { ConsultantModel, ModelTurn } from '../../../packages/analysis-service/src/consult/loop.js'
import { CONSULT_PRICES } from '../../../packages/analysis-service/src/consult/cost.js'
import { readPlans } from '../../../packages/analysis-service/src/consult/plan-read.js'
import { planReadProposals, reconcilePlanRead, storeyBox } from '../../../packages/analysis-service/src/consult/plan-reconcile.js'
import { wallInkOf } from '../../../packages/analysis-service/src/consult/plan-skeleton.js'
import { executeCorrections, modelRevision } from '../../../packages/analysis-service/src/consult/correct/execute.js'

const argv = process.argv.slice(2).filter((a) => a !== '--')
const opt = (n: string): string | undefined => (argv.indexOf(`--${n}`) >= 0 ? argv[argv.indexOf(`--${n}`) + 1] : undefined)
const run = opt('run') as string
const out = opt('out') as string
mkdirSync(out, { recursive: true })
await startDecoders()
const rec = JSON.parse(readFileSync(opt('turns') as string, 'utf8')) as Array<{ turn: ModelTurn }>
const k = Number(opt('index') ?? 0)
const transport: ConsultantModel = { id: 'replay', model: 'claude-opus-5-5', maxOutputTokens: 32000, send: async () => ({ ...rec[k].turn, usage: { inputTokens: 0, outputTokens: 0 } }) }
const raster = decodeImage(new Uint8Array(readFileSync(opt('png') as string)))
const frameId = opt('frame') as string
const pr = await readPlans({ model: transport, price: CONSULT_PRICES['claude-opus-5-5'] }, [{ frameId, storey: opt('storey') ?? 'GROUND', raster, caption: '' }])
const model = parseModel(readFileSync(join(run, 'model.json'), 'utf8'))
const events = JSON.parse(readFileSync(join(run, 'events.json'), 'utf8')) as Array<{ kind: string; frameId?: string; o?: { x: number; z: number }; x1000?: { x: number; z: number }; y1000?: { x: number; z: number }; basis?: string }>
const pf = events.find((e) => e.kind === 'PLAN_FRAME_OF_MODEL')
if (!pf?.o || !pf.x1000 || !pf.y1000) throw new Error('the run recorded no plan frame of its model')
const sheetX = { x: pf.x1000.x - pf.o.x, z: pf.x1000.z - pf.o.z }
const sheetY = { x: pf.y1000.x - pf.o.x, z: pf.y1000.z - pf.o.z }
const det = sheetX.x * sheetY.z - sheetX.z * sheetY.x
const o = pf.o
const toPixel = (x: number, z: number): { x: number; y: number } => { const dx = x - o.x; const dz = z - o.z; return { x: (1000 * (dx * sheetY.z - dz * sheetY.x)) / det, y: (1000 * (sheetX.x * dz - sheetX.z * dx)) / det } }
const level = [...model.levels].sort((a, b) => a.elevation - b.elevation)[0]
const box = storeyBox(model, level.id)
if (!box) throw new Error('no exterior walls')
const outlinePx = [toPixel(box.minX, box.minZ), toPixel(box.maxX, box.minZ), toPixel(box.maxX, box.maxZ), toPixel(box.minX, box.maxZ)].map((q) => [q.x, q.y] as [number, number])
const sheet = pf.frameId === frameId ? { frameId, raster, toPixel, mPerPx: Math.hypot(sheetX.x, sheetX.z) / 1000, ink: wallInkOf(raster, outlinePx) } : undefined
const pkg = JSON.parse(readFileSync(join(run, 'source-package.json'), 'utf8')) as { publishedRooms?: Array<{ index?: number; label: string; area?: number; storey?: string }> }
const plan = pr.reads[0].plan
if (!plan) throw new Error(`no plan: ${pr.reads[0].refused.join('; ')}`)
const r = reconcilePlanRead({ read: plan, model, anchor: { levelId: level.id, sheetX, sheetY, basis: `${pf.basis} of ${pf.frameId}`, ...(sheet ? { sheet } : {}) }, pageRooms: pkg.publishedRooms ?? [] })
const ps = planReadProposals(r, model, modelRevision(model))
const ex = executeCorrections({ model, views: [], pictures: [], proposals: ps })
writeFileSync(join(out, 'plan-read.json'), `${stableJson({ ...pr, reconcile: { version: r.version, storeys: [r] } })}\n`)
writeFileSync(join(out, 'model.json'), serializeModel(ex.model))
writeFileSync(join(out, 'records.json'), `${stableJson(ex.records)}\n`)
console.log(`frame ${r.frame.standing}: ${r.frame.why.slice(0, 200)}\ncounts ${JSON.stringify(r.counts)}; proposals ${ps.length}: ${ex.records.map((q) => `${q.operation} ${q.status}${q.code ? ` ${q.code}` : ''}`).join('; ')}`)
process.exit(0)
