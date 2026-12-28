/**
 * Bundle the local analyzer for the app's embedded Node runtime.
 *
 *   node build.mjs [--out <dir>] [--fixture] [--fixture-out <dir>] [--meta-out <file>]
 *
 * writes into <dir> (default `dist/`):
 *
 *   analyzer.mjs   the production pipeline and the program around it, one
 *                  self-contained ES module (esbuild inlines every workspace
 *                  package, exactly as the analyzer API's bundle does)
 *   main.mjs       the launcher the app starts (runtime/main.mjs, copied)
 *   ocr-worker.mjs                 005H: the external numeric recogniser's worker
 *                                  (ONNX Runtime Web's JS and the decoder inlined)
 *   ocr-self-test.mjs              005H: the OCR parity self-test (an owner
 *                                  diagnostic; main.mjs loads it for --self-test)
 *   ort-wasm-simd-threaded.wasm    ONNX Runtime Web 1.30.0's WebAssembly, and
 *   ort-wasm-simd-threaded.mjs     its loader, verified against the pins
 *   models/PP-OCRv6_tiny_rec.onnx  the pinned model, and its dictionary
 *   models/PP-OCRv6_tiny_rec.dict.json
 *   resvg.wasm     resvg's WebAssembly (@resvg/resvg-wasm 2.6.2, MPL-2.0), likewise
 *   webp_dec.wasm  libwebp's WebAssembly (@jsquash/webp 1.5.0), verified against
 *                  its pin: the bundle has no node_modules to find it in
 *   manifest.json  protocol, runtime target and the sha256 and size of each
 *                  file, which the app checks before it runs them
 *   meta.json      esbuild's metafile: what went in (architecture tests,
 *                  size report); `--meta-out` puts it elsewhere, which is
 *                  how the APK build keeps it out of the app's assets
 *
 * and with `--fixture` also the TEST-ONLY `fixture.mjs` + `fixture-main.mjs`
 * (the in-memory synthetic publisher) beside them, which the desktop parity
 * tests use; `--fixture-out <dir>` writes those two files alone into <dir>,
 * which is how the instrumentation test APK (and only it) gets them.
 *
 * Target node22: the runtime in the APK is Node 26.14.0, the tests run the same bundle on Node 22. Nothing is
 * minified, so the phone runs the same readable code the server does.
 */
import { build } from 'esbuild'
import { bundleImageRoleWorker, bundleRecogniserWorker, IMAGE_ROLE_WORKER_FILE, layOutRecogniserAssets, WORKER_FILE } from '../../packages/numeric-recogniser-ort/build.mjs'
import { createHash } from 'node:crypto'
import { copyFile, mkdir, readFile, writeFile } from 'node:fs/promises'
import { createRequire } from 'node:module'
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const here = dirname(fileURLToPath(import.meta.url))

export const RUNTIME = { name: 'javet-node-android', node: '26.14.0', target: 'node22' }
export const PROTOCOL = 3

const BANNER = "import { createRequire as __createRequire } from 'node:module'; const require = __createRequire(import.meta.url);"

const sha256 = (bytes) => createHash('sha256').update(bytes).digest('hex')

/** libwebp's decoder as `@jsquash/webp` 1.5.0 ships it; `packages/source-package/src/image.ts` reads it beside the bundle. */
export const WEBP_WASM = { file: 'webp_dec.wasm', sha256: '30fb52fa2a80166d25ba7debf902218904ba1f05ccce9f959f722beff9e2f344', bytes: 137960 }

/** resvg's rasteriser as `@resvg/resvg-wasm` 2.6.2 ships it (MPL-2.0, unmodified); read beside the bundle as `resvg.wasm`. */
export const SVG_WASM = { file: 'resvg.wasm', sha256: '22bf6e9f9a100d972da0411a69c5ba504367fc1fa87b3b64e3f35e53926d2d70', bytes: 2478606 }

async function layOutSvgRasteriser(outdir) {
  const from = createRequire(join(here, '../../packages/source-package/package.json')).resolve('@resvg/resvg-wasm/index_bg.wasm')
  const bytes = await readFile(from)
  const sha = sha256(bytes)
  if (sha !== SVG_WASM.sha256 || bytes.length !== SVG_WASM.bytes) throw new Error(`${SVG_WASM.file}: SHA-256 ${sha} (${bytes.length} B), pinned ${SVG_WASM.sha256} — refused`)
  await writeFile(join(outdir, SVG_WASM.file), bytes)
  return { [SVG_WASM.file]: { sha256: sha, bytes: bytes.length } }
}

async function layOutWebpDecoder(outdir) {
  const from = createRequire(join(here, '../../packages/source-package/package.json')).resolve('@jsquash/webp/codec/dec/webp_dec.wasm')
  const bytes = await readFile(from)
  const sha = sha256(bytes)
  if (sha !== WEBP_WASM.sha256 || bytes.length !== WEBP_WASM.bytes) throw new Error(`${WEBP_WASM.file}: SHA-256 ${sha} (${bytes.length} B), pinned ${WEBP_WASM.sha256} — refused`)
  await writeFile(join(outdir, WEBP_WASM.file), bytes)
  return { [WEBP_WASM.file]: { sha256: sha, bytes: bytes.length } }
}

async function bundleOne(entry, outfile, external = []) {
  const result = await build({
    entryPoints: [entry],
    outfile,
    bundle: true,
    platform: 'node',
    format: 'esm',
    target: RUNTIME.target,
    sourcemap: false,
    legalComments: 'none',
    metafile: true,
    logLevel: 'warning',
    external,
    // CommonJS dependencies (pngjs, jpeg-js) call require() for Node built-ins
    banner: { js: BANNER },
  })
  return result.metafile
}

/** The TEST-ONLY launcher and publisher: never part of the app's own assets. */
export async function bundleFixture(outdir) {
  outdir = resolve(outdir)
  await mkdir(outdir, { recursive: true })
  // the fixture bundle must NOT carry its own copy of the analyzer: it is only the publisher
  await bundleOne(join(here, 'fixture/fixture.ts'), join(outdir, 'fixture.mjs'))
  await copyFile(join(here, 'fixture/fixture-main.mjs'), join(outdir, 'fixture-main.mjs'))
}

export async function bundleLocalAnalyzer(outdir = join(here, 'dist'), { fixture = false, metaPath } = {}) {
  outdir = resolve(outdir)
  await mkdir(outdir, { recursive: true })
  const meta = await bundleOne(join(here, 'src/analyzer.ts'), join(outdir, 'analyzer.mjs'))
  await copyFile(join(here, 'runtime/main.mjs'), join(outdir, 'main.mjs'))
  // 005H: the recogniser's worker and its verified runtime and model; a missing or unpinned file fails the build.
  const workerMeta = await bundleRecogniserWorker(join(outdir, WORKER_FILE))
  // SOURCE-01: the image-content encoder's worker; its model is laid out with the recogniser's files below.
  await bundleImageRoleWorker(join(outdir, IMAGE_ROLE_WORKER_FILE))
  const selfTestMeta = await bundleOne(join(here, 'src/self-test-entry.ts'), join(outdir, 'ocr-self-test.mjs'))
  const recogniserFiles = await layOutRecogniserAssets(outdir)
  const files = {}
  for (const name of ['analyzer.mjs', 'main.mjs', WORKER_FILE, IMAGE_ROLE_WORKER_FILE, 'ocr-self-test.mjs']) {
    const bytes = await readFile(join(outdir, name))
    files[name] = { sha256: sha256(bytes), bytes: bytes.length }
  }
  Object.assign(files, recogniserFiles)
  Object.assign(files, await layOutWebpDecoder(outdir))
  Object.assign(files, await layOutSvgRasteriser(outdir))
  const manifest = { schema: 'buildapp.local-analyzer-runtime', protocol: PROTOCOL, runtime: RUNTIME, entry: 'main.mjs', files }
  await writeFile(join(outdir, 'manifest.json'), `${JSON.stringify(manifest, null, 2)}\n`)
  const metaFile = metaPath ? resolve(metaPath) : join(outdir, 'meta.json')
  await mkdir(dirname(metaFile), { recursive: true })
  await writeFile(metaFile, JSON.stringify(meta))
  await writeFile(metaFile.replace(/\.json$/, '') + '-ocr-worker.json', JSON.stringify(workerMeta))
  await writeFile(metaFile.replace(/\.json$/, '') + '-ocr-self-test.json', JSON.stringify(selfTestMeta))
  if (fixture) await bundleFixture(outdir)
  return { manifest, meta }
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const argv = process.argv.slice(2)
  const i = argv.indexOf('--out')
  const out = i >= 0 ? argv[i + 1] : join(here, 'dist')
  const m = argv.indexOf('--meta-out')
  const { manifest } = await bundleLocalAnalyzer(out, { fixture: argv.includes('--fixture'), metaPath: m >= 0 ? argv[m + 1] : undefined })
  const f = argv.indexOf('--fixture-out')
  if (f >= 0) await bundleFixture(argv[f + 1])
  const lines = Object.entries(manifest.files).map(([name, info]) => `${name} ${info.bytes} bytes sha256 ${info.sha256}`)
  process.stdout.write(`${lines.join('\n')}\n`)
}
