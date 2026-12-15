/**
 * Stage A1 (audit only) — one house through the phone's path, then replays of its solver on the SAME reading.
 *
 *   dump:   npx vite-node research/a1-overfit/ablate-run.ts -- --mode dump   --url <page> --cache <dir> --house <h> --out <dir>
 *   replay: npx vite-node research/a1-overfit/ablate-run.ts -- --mode replay --url <page> --cache <dir> --house <h> --in <dumpDir> --out <dir>
 *
 * `dump` runs `runAnalysis` exactly as `apps/local-analyzer/src/local.ts` does (localDescribe ON, preferOriginalSheets)
 * on an offline byte cache and keeps its package, observation graph and metric evidence (gzip, OUTSIDE the repository).
 * `replay` hands those back (`{ kind: 'PACKAGE', pkg, graph }` + `reuseMetrics`), so only the registration, solver,
 * model, describer and verification run again — minutes become seconds, and a constant changed in a scratch copy of
 * the source tree shows its effect on the reconstruction alone. Constants read before the metric evidence (drawing
 * observation, OCR gates, scale reading) are NOT exercised by a replay; that needs a dump of its own.
 *
 * Read-only research: it changes nothing in the analyzer, never calls a paid service, never writes inside the repo.
 * Both modes write summary.json: the few things the audit compares per house.
 */
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { gunzipSync, gzipSync } from 'node:zlib'
import { join, resolve } from 'node:path'
import { pathToFileURL } from 'node:url'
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
const countBy = <T>(xs: readonly T[], key: (x: T) => string): Record<string, number> =>
  xs.reduce<Record<string, number>>((a, x) => ({ ...a, [key(x)]: (a[key(x)] ?? 0) + 1 }), {})

function summarise(run: Any): Any {
  const m = run.reconstruction.model as Any
  const openings = (run.reconstruction.building.openings as Any[]).map((o) => ({ facade: o.facade, family: o.family, w: Math.round(o.widthM * 100) / 100 }))
  const assemblies = m.assemblies as Any[]
  const ld = run.localDescribe as Any | undefined
  return {
    house,
    status: 'COMPLETED',
    modelHash: run.reconstruction.candidate.modelHash,
    coverage: run.result.measurement?.coverage ?? null,
    scale: run.result.measurement?.scale ?? null,
    completeness: run.result.measurement?.completeness ?? null,
    levels: (m.levels as Any[]).map((l) => ({ name: l.name, elevation: l.elevation })),
    counts: {
      rooms: m.rooms.length, walls: m.walls.length, windows: m.windows.length, doors: m.doors.length, openings: m.openings.length,
      chimneys: m.chimneys.length, rooflights: m.rooflights.length, roofs: m.roofs.length, roofPlanes: m.roofPlanes.length,
      roofOpenings: m.roofOpenings.length, balconies: m.balconies.length, terraces: m.terraces.length, wallPanels: m.wallPanels.length,
    },
    roofKinds: countBy(m.roofs as Any[], (r) => r.kind),
    roofsAssumed: (m.roofs as Any[]).filter((r) => JSON.stringify(r).includes('ASSUMED')).length,
    roofPlanesAssumed: (m.roofPlanes as Any[]).filter((r) => JSON.stringify(r).includes('ASSUMED')).length,
    roofOpeningKinds: countBy(m.roofOpenings as Any[], (r) => r.kind),
    assemblies: countBy(assemblies, (a) => (a.kind === 'DORMER' ? `DORMER:${a.dormerType}` : a.kind)),
    families: countBy(openings, (o) => o.family),
    gates: openings.filter((o) => o.family === 'GARAGE_DOOR'),
    openingsBySide: countBy(openings, (o) => `${o.facade}:${o.family}`),
    describe: ld ? countBy(ld.executed as Any[], (x) => `${x.status}`) : null,
    describeOps: ld ? countBy(ld.statements as Any[], (x) => `${x.op ?? x.operation ?? x.kind ?? '?'}`) : null,
  }
}

const opts = (): Any => ({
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
    const graph = ungz(dir, 'graph')
    const metrics = ungz(dir, 'metrics')
    run = await runAnalysis({ kind: 'PACKAGE', pkg, graph: graph as never }, { ...opts(), reuseMetrics: metrics } as never)
  }
  writeFileSync(join(out, 'summary.json'), `${stableJson({ ...summarise(run), ms: Date.now() - t0 })}\n`)
  writeFileSync(join(out, 'trace.json'), `${stableJson(run.trace ?? null)}\n`)
  process.stdout.write(`${house}: COMPLETED in ${Date.now() - t0} ms\n`)
} catch (e) {
  const err = e as Any
  if (mode === 'dump' && err.attachments) {
    if (err.attachments.pkg) gz('pkg', err.attachments.pkg)
    if (err.attachments.graph) gz('graph', err.attachments.graph)
    if (err.attachments.metrics) gz('metrics', err.attachments.metrics)
  }
  const reasonCode = err.reasonCode ?? err.detail?.reasonCode ?? null
  writeFileSync(join(out, 'summary.json'), `${stableJson({ house, status: 'FAILED', code: err.code ?? null, reasonCode, message: String(err.message ?? e).slice(0, 600), ms: Date.now() - t0 })}\n`)
  process.stdout.write(`${house}: FAILED ${reasonCode ?? ''} ${String(err.message ?? e).slice(0, 200)}\n`)
}
process.exit(0)
