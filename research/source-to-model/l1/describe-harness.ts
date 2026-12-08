/**
 * Stage L1 — the local describer on the inputs a phone-path run dumped (`local-run.ts --dump`), in seconds: the model,
 * the registered views, the drawn rectangles and the elevation rasters. Writes describe.json and, per statement and per
 * opening not stated, a crop of the picture (scratch output, never in Git) for an eye check.
 *
 *   npx vite-node research/source-to-model/l1/describe-harness.ts -- --dump <dir> --model <model.json> --out <dir> [--crops]
 */
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'
import { parseModel } from '@buildapp/model'
import { decodeImage, startDecoders } from '@buildapp/source-package'
import { stableJson } from '@buildapp/source-common'
import { describeLocally } from '../../../packages/analysis-service/src/describe/local-describer.js'
import type { BindPicture } from '../../../packages/analysis-service/src/consult/correct/execute.js'
import { encodePng } from '../../../packages/analysis-service/src/diagnostics.js'

const argv = process.argv.slice(2).filter((a) => a !== '--')
const opt = (n: string): string | undefined => (argv.indexOf(`--${n}`) >= 0 ? argv[argv.indexOf(`--${n}`) + 1] : undefined)
await startDecoders()
const dump = opt('dump') as string
const out = opt('out') as string
mkdirSync(out, { recursive: true })
const inputs = JSON.parse(readFileSync(join(dump, 'inputs.json'), 'utf8'))
const pictures: BindPicture[] = inputs.pictures.map((p: { n: number; frameId: string; projection: string; sourceByteHash: string; file: string }) => ({ n: p.n, frameId: p.frameId, projection: p.projection, sourceByteHash: p.sourceByteHash, transform: { x0: 0, y0: 0, scale: 1 }, raster: decodeImage(new Uint8Array(readFileSync(join(dump, p.file)))) }))
const model = parseModel(readFileSync(opt('model') as string, 'utf8'))
const d = describeLocally({ model, views: inputs.views, pictures, drawn: inputs.drawn, printedLevels: inputs.printedLevels, facts: inputs.facts })
writeFileSync(join(out, 'describe.json'), `${stableJson(d)}\n`)
if (argv.includes('--crops')) {
  const crop = (frameId: string, b: { x0: number; y0: number; x1: number; y1: number }, name: string): void => {
    const pic = pictures.find((p) => p.frameId === frameId)
    if (!pic) return
    const pad = 6
    const x0 = Math.max(0, Math.floor(b.x0) - pad)
    const y0 = Math.max(0, Math.floor(b.y0) - pad)
    const x1 = Math.min(pic.raster.width - 1, Math.ceil(b.x1) + pad)
    const y1 = Math.min(pic.raster.height - 1, Math.ceil(b.y1) + pad)
    const w = x1 - x0 + 1
    const h = y1 - y0 + 1
    const data = new Uint8ClampedArray(w * h * 4)
    for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) for (let k = 0; k < 4; k++) data[(y * w + x) * 4 + k] = pic.raster.data[((y0 + y) * pic.raster.width + x0 + x) * 4 + k]
    writeFileSync(join(out, `${name.replace(/[^a-z0-9-]+/gi, '_')}.png`), encodePng({ width: w, height: h, data }))
  }
  for (const s of d.statements) if (s.frameId && s.box) crop(s.frameId, s.box, `S-${s.subject}`)
  for (const dr of inputs.drawn as Array<{ openingId: string; frameId: string; box: { x0: number; y0: number; x1: number; y1: number } }>) if (!d.statements.some((s) => s.subject === dr.openingId)) crop(dr.frameId, dr.box, `D-${dr.openingId}`)
}
process.stdout.write(`${d.statements.length} statements, ${d.proposals.length} proposals, ${d.notStated.length} not stated\n`)
for (const s of d.statements) process.stdout.write(`S ${s.subject} ${s.operation} ${JSON.stringify(s.value).slice(0, 160)}\n`)
const codes: Record<string, number> = {}
for (const n of d.notStated) codes[n.code] = (codes[n.code] ?? 0) + 1
process.stdout.write(`not stated: ${JSON.stringify(codes)}\n`)
process.exit(0)
