/**
 * Stage L1 — one house through the PHONE's path (`runAnalysis` exactly as `apps/local-analyzer/src/local.ts` calls it:
 * the production publishers, the bundled-equivalent recogniser and image-role encoder, no consultant, no transport),
 * on a byte cache read offline. Writes model.json, scene.json, trace.json, facts.json, result.json to --out.
 *
 *   npx vite-node research/source-to-model/l1/local-run.ts -- --url <page> --cache <dir> --out <dir> --house <name> --describe ON [--sheets ALL]
 */
import { mkdirSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'
import { pathToFileURL } from 'node:url'
import { serializeModel } from '@buildapp/model'
import { archonAdapter, fileByteCache, genericProjectPageAdapter, startDecoders } from '@buildapp/source-package'
import { stableJson } from '@buildapp/source-common'
import { workerImageEmbedder, workerRecogniser, workspaceAssetPaths, workspaceImageRolePaths } from '@buildapp/numeric-recogniser-ort'
// @ts-expect-error — a plain ES module without type declarations
import { bundleImageRoleWorker, bundleRecogniserWorker } from '../../../packages/numeric-recogniser-ort/build.mjs'
import { runAnalysis } from '../../../packages/analysis-service/src/run.js'
import { viewsOfRun } from '../../../packages/analysis-service/src/consult/correct/execute.js'
import { encodePng } from '../../../packages/analysis-service/src/diagnostics.js'
import { decodeImage } from '@buildapp/source-package'
import { frameRasters } from '@buildapp/source-cv'

const argv = process.argv.slice(2).filter((a) => a !== '--')
const opt = (n: string): string | undefined => (argv.indexOf(`--${n}`) >= 0 ? argv[argv.indexOf(`--${n}`) + 1] : undefined)
const out = opt('out') as string
mkdirSync(out, { recursive: true })
const house = opt('house') ?? 'house'
await startDecoders()
const rw = join(process.cwd(), '.cache', 'numeric-recogniser-ort', `ocr-worker-${process.pid}.mjs`)
await bundleRecogniserWorker(rw)
const recogniser = workerRecogniser({ workerUrl: pathToFileURL(rw), paths: workspaceAssetPaths() })
const cw = join(process.cwd(), '.cache', 'numeric-recogniser-ort', `image-role-worker-${process.pid}.mjs`)
await bundleImageRoleWorker(cw)
const content = workerImageEmbedder({ workerUrl: pathToFileURL(cw), paths: workspaceImageRolePaths() })
const t0 = Date.now()
try {
  const run = await runAnalysis({ kind: 'URL', url: opt('url') as string }, {
    adapters: [archonAdapter, genericProjectPageAdapter], cache: fileByteCache(opt('cache') as string),
    offline: true, recogniser, content, assetConcurrency: 3,
    preferOriginalSheets: opt('sheets') !== 'ALL',
    ...(opt('describe') === 'ON' ? { localDescribe: 'ON' as const } : {}),
  })
  const batches = recogniser.stats()
  writeFileSync(join(out, 'audit.json'), stableJson({
    packageHash: run.pkg.contentHash, modelHash: run.reconstruction.candidate.modelHash,
    measurement: run.result.measurement, timings: run.timings,
    dimensionCrops: run.result.recogniser?.crops ?? 0,
    workerOcr: {
      batches: batches.length, submittedCrops: batches.reduce((n, b) => n + b.crops, 0),
      readMs: batches.reduce((n, b) => n + b.ocrMs, 0), loadMs: batches.reduce((n, b) => n + b.loadMs, 0),
    },
    families: run.reconstruction.building.openings.map(o => ({ id: o.id, side: o.facade, type: o.family, width: o.widthM })),
    levels: run.reconstruction.model.levels.length, chimneys: run.reconstruction.model.chimneys.length,
    rooflights: run.reconstruction.model.rooflights.length,
  }))
  const r = run as unknown as Record<string, unknown>
  // Keep the outside mass rectangles separate from the slab polygons.
  // A slab can end at the interior wall face over a basement.
  const groundBodies = run.reconstruction.building.masses.filter(m => m.storeys.includes(0)).map(m => {
    const { x0, x1, z0, z1 } = m.storeyRects?.find(r => r.storey === 0) ?? m
    return { x0, x1, z0, z1 }
  })
  writeFileSync(join(out, 'ground-bodies.json'), stableJson(groundBodies))
  writeFileSync(join(out, 'model.json'), serializeModel(run.reconstruction.model))
  writeFileSync(join(out, 'scene.json'), run.sceneText)
  writeFileSync(join(out, 'trace.json'), `${stableJson((run as unknown as { trace?: unknown }).trace ?? null)}\n`)
  if (r.localDescribe) writeFileSync(join(out, 'local-describe.json'), `${stableJson(r.localDescribe)}\n`)
  writeFileSync(join(out, 'facts.json'), `${stableJson({ publishedFacts: run.pkg.publishedFacts, publishedRooms: run.pkg.publishedRooms })}\n`)
  writeFileSync(join(out, 'result.json'), `${stableJson({ house, status: 'COMPLETED', modelHash: run.reconstruction.candidate.modelHash, localDescribe: r.localDescribe ? { statements: (r.localDescribe as { statements: unknown[] }).statements.length, executed: (r.localDescribe as { executed: Array<{ status: string }> }).executed.reduce<Record<string, number>>((a, x) => ({ ...a, [x.status]: (a[x.status] ?? 0) + 1 }), {}) } : null })}\n`)
  if (opt('dump')) {
    // the describer's inputs, for the fast harness (describe-harness.ts): the registered views, the drawn rectangles and
    // each registered elevation's raster at the solver's reading size — scratch output, never in Git
    const dump = opt('dump') as string
    mkdirSync(dump, { recursive: true })
    const fa = run.reconstruction.facadeAlignment
    const views = viewsOfRun(fa.views)
    const cache = fileByteCache(opt('cache') as string)
    const rasters = frameRasters()
    rasters.useFrames(run.graph.coordinateFrames)
    const pictures: Array<{ n: number; frameId: string; projection: string; sourceByteHash: string; file: string }> = []
    for (const v of views) {
      if (pictures.some((q) => q.frameId === v.frameId)) continue
      const f = run.graph.coordinateFrames.find((x) => x.id === v.frameId)
      const asset = f ? run.pkg.assets.find((a) => a.id === f.assetId) : undefined
      const variant = asset?.variants.find((x) => x.byteHash === f?.variantByteHash)
      const got = variant ? await cache.get(variant.url) : undefined
      if (!f || !got) continue
      rasters.set(f.variantByteHash, decodeImage(got.bytes))
      const ras = rasters.get(f.variantByteHash)
      if (!ras) continue
      const file = `picture-${pictures.length + 1}.png`
      writeFileSync(join(dump, file), encodePng(ras))
      pictures.push({ n: pictures.length + 1, frameId: f.id, projection: f.roles.projection, sourceByteHash: f.variantByteHash, file })
    }
    const drawn = fa.comparisons.flatMap((c) => {
      const rd = c.openingId && c.readingId ? fa.readings.find((x) => x.id === c.readingId) : undefined
      const fv = rd ? fa.views.find((x) => x.frameId === rd.frameId) : undefined
      if (!rd || !fv || !c.openingId) return []
      const p = fv.projection
      const xa = (rd.from - p.alongAtPx0) / (p.alongSign * p.mpp)
      const xb = (rd.to - p.alongAtPx0) / (p.alongSign * p.mpp)
      return [{ openingId: c.openingId, frameId: rd.frameId, box: { x0: Math.min(xa, xb), x1: Math.max(xa, xb), y0: p.zeroRow - rd.headY / p.mpp, y1: p.zeroRow - rd.sillY / p.mpp } }]
    })
    writeFileSync(join(dump, 'inputs.json'), `${stableJson({ views, pictures, drawn, printedLevels: run.metrics.evidence.filter((e) => e.kind === 'LEVEL_DATUM').map((e) => e.value), facts: run.pkg.publishedFacts })}\n`)
  }
  process.stdout.write(`${house}: COMPLETED in ${Date.now() - t0} ms\n`)
} catch (e) {
  const err = e as { code?: string; reasonCode?: string; message?: string; details?: { reasonCode?: string } }
  writeFileSync(join(out, 'result.json'), `${stableJson({ house, status: 'FAILED', code: err.code ?? null, reasonCode: err.reasonCode ?? err.details?.reasonCode ?? null, message: err.message ?? String(e) })}\n`)
  process.stdout.write(`${house}: FAILED ${err.reasonCode ?? err.details?.reasonCode ?? ''} ${err.message}\n`)
}
process.exit(0)
