/** Bundles the house editor for the iPhone's page: `node build.mjs --out <dir>` writes index.html and editor.js. */
import { build } from 'esbuild'
import { createHash } from 'node:crypto'
import { mkdir, writeFile } from 'node:fs/promises'
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const here = dirname(fileURLToPath(import.meta.url))
const out = resolve(process.argv[process.argv.indexOf('--out') + 1])
const made = await build({
  entryPoints: [join(here, 'page.ts')], bundle: true, write: false, platform: 'browser', format: 'iife', target: 'safari16', legalComments: 'none', logLevel: 'warning',
  alias: { 'node:fs': join(here, 'fs.js'), 'node:path': join(here, 'path.js'), 'node:crypto': join(here, 'crypto.js') }, define: { PROGRAM: 'PROGRAM_HASH' },
  nodePaths: [resolve(here, '../../house-editor/node_modules'), resolve(here, '../../../node_modules')],
})
const text = made.outputFiles[0].text
// The derived files of another build are derived again: each build is known by what it says.
const hash = createHash('sha256').update(text).digest('hex')
await mkdir(out, { recursive: true })
await writeFile(join(out, 'editor.js'), `const PROGRAM_HASH = ${JSON.stringify(hash)}\n${text}`)
await writeFile(join(out, 'index.html'), '<!doctype html><meta charset="utf-8"><script src="editor.js"></script>\n')
