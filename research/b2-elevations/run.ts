/**
 * Stage B2 (research harness) — one house through the phone's path (`runAnalysis` as `apps/local-analyzer/src/local.ts`
 * calls it: localDescribe ON, preferOriginalSheets, offline byte cache), with the A1 dump/replay split:
 *
 *   dump:   npx vite-node research/b2-elevations/run.ts -- --mode dump   --url <page> --cache <dir> --house <h> --out <dir>
 *   replay: npx vite-node research/b2-elevations/run.ts -- --mode replay --url <page> --cache <dir> --house <h> --in <dumpDir> --out <dir>
 *
 * `dump` keeps the package, observation graph and metric evidence (gzip); `replay` hands them back with `reuseMetrics`,
 * so only registration, solver, model, describer and verification run again (seconds instead of minutes). Both modes
 * write the files `research/source-to-model/l1/local-run.ts` writes (model, scene, trace, audit, facts, result,
 * local-describe), so `holdout/inventory.py` reads either. Outputs never go inside the source tree; no paid service.
 */
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { gunzipSync, gzipSync } from 'node:zlib'
import { join, resolve } from 'node:path'
import { pathToFileURL } from 'node:url'
import { serializeModel } from '@buildapp/model'
import { archonAdapter, fileByteCache, genericProjectPageAdapter, startDecoders, SourcePackageSchema } from '@buildapp/source-package'
import { stableJson } from '@buildapp/source-common'
import { workerImageEmbedder, workerRecogniser, workspaceAssetPaths, workspaceImageRolePaths } from '@buildapp/numeric-recogniser-ort'
// @ts-expect-error — a plain ES module without type declarations
import { bundleImageRoleWorker, bundleRecogniserWorker } from '../../packages/numeric-recogniser-ort/build.mjs'
import { runAnalysis } from '../../packages/analysis-service/src/run.js'

const argv = process.argv.slice(2).filter((a) => a !== '--')
const opt = (n: string): string | undefined => (argv.indexOf(`--${n}`) >= 0 ? argv[argv.indexOf(`--${n}`) + 1] : undefined)
const mode = opt('mode') ?? 'dump'
const out = resolve(opt('out') as string)
const REPO = resolve(process.cwd())
if (out === REPO || out.startsWith(`${REPO}/`)) throw new Error('REFUSED: outputs never go inside the source tree')
mkdirSync(out, { recursive: true })
const house = opt('house') ?? 'house'
const gz = (name: string, data: unknown): void => writeFileSync(join(out, `${name}.json.gz`), gzipSync(stableJson(data), { level: 6 }))
const ungz = (dir: string, name: string): unknown => JSON.parse(gunzipSync(readFileSync(join(dir, `${name}.json.gz`))).toString('utf8'))

await startDecoders()
const rw = join(process.cwd(), '.cache', 'numeric-recogniser-ort', `ocr-worker-${process.pid}.mjs`)
await bundleRecogniserWorker(rw)
const recogniser = workerRecogniser({ workerUrl: pathToFileURL(rw), paths: workspaceAssetPaths() })
const cw = join(process.cwd(), '.cache', 'numeric-recogniser-ort', `image-role-worker-${process.pid}.mjs`)
await bundleImageRoleWorker(cw)
const content = workerImageEmbedder({ workerUrl: pathToFileURL(cw), paths: workspaceImageRolePaths() })

type Any = Record<string, any> // eslint-disable-line @typescript-eslint/no-explicit-any
const debugLines: string[] = []
const opts = (): Any => ({
  ...(argv.includes('--debug') ? { debug: (m: string) => debugLines.push(m) } : {}),
  adapters: [archonAdapter, genericProjectPageAdapter], cache: fileByteCache(opt('cache') as string),
  offline: true, recogniser, content, assetConcurrency: 3, preferOriginalSheets: true, localDescribe: 'ON',
})

const t0 = Date.now()
try {
  let run: Any
  if (mode === 'dump') {
    run = await runAnalysis({ kind: 'URL', url: opt('url') as string }, opts() as never)
    gz('pkg', run.pkg)
    gz('graph', run.graph)
    gz('metrics', run.metrics)
  } else {
    const dir = resolve(opt('in') as string)
    const pkg = SourcePackageSchema.parse(ungz(dir, 'pkg'))
    run = await runAnalysis({ kind: 'PACKAGE', pkg, graph: ungz(dir, 'graph') as never }, { ...opts(), reuseMetrics: ungz(dir, 'metrics') } as never)
  }
  writeFileSync(join(out, 'audit.json'), stableJson({
    packageHash: run.pkg.contentHash, modelHash: run.reconstruction.candidate.modelHash,
    measurement: run.result.measurement, timings: run.timings,
    families: (run.reconstruction.building.openings as Any[]).map((o) => ({ id: o.id, side: o.facade, type: o.family, width: o.widthM })),
    levels: run.reconstruction.model.levels.length, chimneys: run.reconstruction.model.chimneys.length,
    rooflights: run.reconstruction.model.rooflights.length,
  }))
  writeFileSync(join(out, 'model.json'), serializeModel(run.reconstruction.model))
  writeFileSync(join(out, 'scene.json'), run.sceneText)
  writeFileSync(join(out, 'trace.json'), `${stableJson(run.trace ?? null)}\n`)
  if (run.localDescribe) writeFileSync(join(out, 'local-describe.json'), `${stableJson(run.localDescribe)}\n`)
  writeFileSync(join(out, 'facts.json'), `${stableJson({ publishedFacts: run.pkg.publishedFacts, publishedRooms: run.pkg.publishedRooms })}\n`)
  writeFileSync(join(out, 'facade.json'), `${stableJson(run.reconstruction.facadeAlignment ?? null)}\n`)
  if (debugLines.length > 0) writeFileSync(join(out, 'debug.txt'), `${debugLines.join('\n')}\n`)
  writeFileSync(join(out, 'result.json'), `${stableJson({ house, status: 'COMPLETED', modelHash: run.reconstruction.candidate.modelHash, ms: Date.now() - t0 })}\n`)
  process.stdout.write(`${house}: COMPLETED in ${Date.now() - t0} ms\n`)
} catch (e) {
  const err = e as Any
  if (mode === 'dump' && err.attachments) {
    if (err.attachments.pkg) gz('pkg', err.attachments.pkg)
    if (err.attachments.graph) gz('graph', err.attachments.graph)
    if (err.attachments.metrics) gz('metrics', err.attachments.metrics)
  }
  const reasonCode = err.reasonCode ?? err.detail?.reasonCode ?? err.details?.reasonCode ?? null
  writeFileSync(join(out, 'result.json'), `${stableJson({ house, status: 'FAILED', code: err.code ?? null, reasonCode, message: String(err.message ?? e).slice(0, 600), ms: Date.now() - t0 })}\n`)
  process.stdout.write(`${house}: FAILED ${reasonCode ?? ''} ${String(err.message ?? e).slice(0, 200)}\n`)
}
process.exit(0)
