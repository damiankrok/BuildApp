/**
 * Bundle the house editor for the app's embedded Node runtime.
 *
 *   node build.mjs [--out <dir>] [--meta-out <file>]
 *
 * writes into <dir> (default `dist/`):
 *
 *   editor.mjs      the editing engine, the geometry compiler and the program around them, one self-contained ES module
 *   main.mjs        the launcher the app starts (runtime/main.mjs, copied)
 *   manifest.json   protocol, runtime target and the sha256 and size of each file, which the app checks before it runs them
 *   meta.json       esbuild's metafile: what went in; `--meta-out` puts it elsewhere, so the APK build keeps it out of the assets
 *
 * Target node22: the runtime in the APK is Node 26.14.0, the tests run the same bundle on Node 22. Nothing is minified, so the phone runs the readable code.
 */
import { build } from 'esbuild'
import { createHash } from 'node:crypto'
import { copyFile, mkdir, readFile, writeFile } from 'node:fs/promises'
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const here = dirname(fileURLToPath(import.meta.url))

export const RUNTIME = { name: 'javet-node-android', node: '26.14.0', target: 'node22' }
export const PROTOCOL = 1

const sha256 = (bytes) => createHash('sha256').update(bytes).digest('hex')

export async function bundleHouseEditor(outdir = join(here, 'dist'), { metaPath } = {}) {
  outdir = resolve(outdir)
  await mkdir(outdir, { recursive: true })
  const result = await build({
    entryPoints: [join(here, 'src/index.ts')],
    outfile: join(outdir, 'editor.mjs'),
    bundle: true,
    platform: 'node',
    format: 'esm',
    target: RUNTIME.target,
    sourcemap: false,
    legalComments: 'none',
    metafile: true,
    logLevel: 'warning',
  })
  await copyFile(join(here, 'runtime/main.mjs'), join(outdir, 'main.mjs'))
  const files = {}
  for (const name of ['editor.mjs', 'main.mjs']) {
    const bytes = await readFile(join(outdir, name))
    files[name] = { sha256: sha256(bytes), bytes: bytes.length }
  }
  const manifest = { schema: 'buildapp.house-editor-runtime', protocol: PROTOCOL, runtime: RUNTIME, entry: 'main.mjs', files }
  await writeFile(join(outdir, 'manifest.json'), `${JSON.stringify(manifest, null, 2)}\n`)
  const metaFile = metaPath ? resolve(metaPath) : join(outdir, 'meta.json')
  await mkdir(dirname(metaFile), { recursive: true })
  await writeFile(metaFile, JSON.stringify(result.metafile))
  return { manifest, meta: result.metafile }
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const argv = process.argv.slice(2)
  const at = (name) => (argv.indexOf(name) >= 0 ? argv[argv.indexOf(name) + 1] : undefined)
  const { manifest } = await bundleHouseEditor(at('--out'), { metaPath: at('--meta-out') })
  process.stdout.write(`${Object.entries(manifest.files).map(([name, info]) => `${name} ${info.bytes} bytes sha256 ${info.sha256}`).join('\n')}\n`)
}
