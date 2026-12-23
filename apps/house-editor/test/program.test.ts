import { spawn, type ChildProcess } from 'node:child_process'
import { createHash } from 'node:crypto'
import { mkdtempSync, readFileSync, readdirSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { dirname, join, resolve } from 'node:path'
import { createInterface } from 'node:readline'
import type { Readable, Writable } from 'node:stream'
import { fileURLToPath } from 'node:url'
import { afterAll, beforeAll, describe, expect, it } from 'vitest'
// @ts-expect-error a build script without types
import { bundleHouseEditor } from '../build.mjs'

const here = dirname(fileURLToPath(import.meta.url))
const scenes = resolve(here, '../../android/app/scenes')
const root = mkdtempSync(join(tmpdir(), 'house-editor-'))
const dist = join(root, 'dist')
let meta: { outputs: Record<string, { inputs: Record<string, unknown> }> }

beforeAll(async () => {
  meta = (await bundleHouseEditor(dist, { metaPath: join(root, 'meta.json') })).meta
})
afterAll(() => rmSync(root, { recursive: true, force: true }))

/** The program on two pipes of its own, as the app runs it. */
function started(): { child: ChildProcess; ask: (line: unknown) => void; next: () => Promise<Record<string, unknown>>; over: Promise<number | null>; end: () => void } {
  const child = spawn(process.execPath, [join(dist, 'main.mjs'), '--events-fd', '3', '--control-fd', '4'], { stdio: ['ignore', 'pipe', 'pipe', 'pipe', 'pipe'] })
  const lines: string[] = []
  const waiting: Array<(line: string) => void> = []
  createInterface({ input: child.stdio[3] as Readable }).on('line', (l) => (waiting.length > 0 ? waiting.shift()!(l) : lines.push(l)))
  const control = child.stdio[4] as Writable
  return {
    child,
    ask: (line) => void control.write(`${typeof line === 'string' ? line : JSON.stringify(line)}\n`),
    next: async () => JSON.parse(lines.shift() ?? (await new Promise<string>((r) => waiting.push(r)))),
    over: new Promise((r) => child.on('exit', (code) => r(code))),
    end: () => control.end(),
  }
}

describe('the program the app runs', () => {
  it('is one file and its launcher, listed with their hashes, and carries no analyzer', () => {
    expect(readdirSync(dist).sort()).toEqual(['editor.mjs', 'main.mjs', 'manifest.json'])
    const manifest = JSON.parse(readFileSync(join(dist, 'manifest.json'), 'utf8'))
    expect(manifest).toMatchObject({ schema: 'buildapp.house-editor-runtime', protocol: 1, entry: 'main.mjs' })
    for (const [name, info] of Object.entries(manifest.files as Record<string, { sha256: string; bytes: number }>)) {
      const bytes = readFileSync(join(dist, name))
      expect(info).toEqual({ sha256: createHash('sha256').update(bytes).digest('hex'), bytes: bytes.length })
    }
    expect(manifest.files['editor.mjs'].bytes).toBeLessThan(1_500_000)
    const inputs = Object.keys(meta.outputs[Object.keys(meta.outputs)[0]].inputs)
    expect(inputs.filter((i) => /packages\/(source-|reconstruction|analysis-service|candidates|numeric-|demo)|\.wasm$/.test(i))).toEqual([])
  })

  it('says it is ready, answers in order, lives through what it cannot answer and ends with its input', async () => {
    const p = started()
    expect(await p.next()).toEqual({ ready: true, protocol: 1 })
    const file = readdirSync(scenes).find((f) => f.endsWith('.model.json'))!
    p.ask({ id: 1, op: 'OPEN', model: join(scenes, file), work: join(root, 'work') })
    p.ask('not a request')
    p.ask({ id: 2, op: 'OPEN', model: join(root, 'nothing.json'), work: join(root, 'work') })
    p.ask({ id: 3, op: 'NONSENSE' })
    p.ask({ id: 4, op: 'ADDITIONS' })
    expect(await p.next()).toMatchObject({ id: 1, ok: true, state: { editCount: 0 } })
    expect(await p.next()).toEqual({ id: -1, ok: false, refusal: { code: 'INTERNAL' } })
    expect(await p.next()).toEqual({ id: 2, ok: false, refusal: { code: 'INTERNAL' } })
    expect(await p.next()).toEqual({ id: 3, ok: false, refusal: { code: 'INTERNAL' } })
    expect(await p.next()).toMatchObject({ id: 4, ok: true })
    p.end()
    expect(await p.over).toBe(0)
  })
})
