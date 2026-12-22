// The program the app's embedded Node runtime starts for one editing session: editor.mjs, beside this file, with the
// arguments the app gives (see apps/house-editor/src/program.ts). A bundle that cannot be loaded must not end the process
// by itself: on Android an uncaught failure takes the whole service process with it. Caught, the reason goes to stderr
// and Node returns with exit code 4.
import { readFileSync } from 'node:fs'

let editor
try {
  editor = await import('./editor.mjs')
} catch (error) {
  process.stderr.write(`house editor: the bundle could not be loaded: ${error?.stack ?? error}\n`)
  process.exitCode = 4
}
if (editor) {
  let program = []
  try {
    const manifest = JSON.parse(readFileSync(new URL('./manifest.json', import.meta.url), 'utf8'))
    program = ['--program', manifest.files['editor.mjs'].sha256]
  } catch {
    // without a manifest the derived files are derived again at every OPEN of the plain name
  }
  process.exitCode = await editor.runProgram([...process.argv.slice(2), ...program])
}
