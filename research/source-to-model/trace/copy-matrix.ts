/**
 * H5: the smaller-copy test on real pictures — every pair of the given files, the correlation `copyCorrelation` gives
 * and whether it calls the smaller one a copy. Usage: npx vite-node research/source-to-model/trace/copy-matrix.ts -- a.png b.jpg …
 */
import { readFileSync } from 'node:fs'
import { basename } from 'node:path'
import { decodeImage, startDecoders } from '../../../packages/source-package/src/image.js'
import { COPY_MIN_CORRELATION, copyCorrelation } from '../../../packages/analysis-service/src/consult/smaller-copy.js'

const files = process.argv.slice(2).filter((a) => a !== '--')
await startDecoders()
const pics = files.map((f) => ({ name: basename(f), r: decodeImage(new Uint8Array(readFileSync(f))) }))
for (const a of pics) {
  for (const b of pics) {
    if (a === b) continue
    const c = copyCorrelation(a.r, b.r)
    if (c === undefined) continue
    process.stdout.write(`${a.name} (${a.r.width}×${a.r.height}) in ${b.name} (${b.r.width}×${b.r.height}): ${c.toFixed(3)}${c >= COPY_MIN_CORRELATION ? '  COPY' : ''}\n`)
  }
}
