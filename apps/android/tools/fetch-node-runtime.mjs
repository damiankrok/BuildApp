/**
 * Fetch the embedded Node runtime the local analyzer and the house editor run on.
 *
 *   node apps/android/tools/fetch-node-runtime.mjs [--out <dir>] [--abi arm64-v8a,x86_64] [--aar <file>]
 *
 * The runtime is Node.js 26.14.0 built for Android as a shared library by the Javet project
 * (https://github.com/caoccao/Javet, Apache-2.0), taken from its Maven Central artifact
 * `com.caoccao.javet:javet-node-android:6.0.5`. Only the native library and the licences are used, none of its Java
 * code. Its segments are aligned to 16 KB, as Android 15 devices with 16 KB pages and Google Play ask for.
 *
 * Nothing is trusted on arrival: the archive and every library must match the sha256 pinned below, or it fails.
 *
 * Output (gitignored; 120 MB per ABI before Gradle strips it is not committed):
 *
 *   <out>/<abi>/<library>    as published, under its own SONAME, by which the bridge asks for it
 *   <out>/LICENSE*           Javet's, Node.js's and V8's licences
 *   <out>/runtime.json       what was fetched, from where, and its hashes
 */
import { createHash } from 'node:crypto'
import { existsSync, mkdirSync, readFileSync, renameSync, rmSync, writeFileSync } from 'node:fs'
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { inflateRawSync } from 'node:zlib'

const here = dirname(fileURLToPath(import.meta.url))

export const NODE_RUNTIME = {
  runtime: 'javet-node-android',
  runtimeVersion: '6.0.5',
  nodeVersion: '26.14.0',
  library: 'libjavet-node-android.v.6.0.5.so',
  archives: [
    'https://repo1.maven.org/maven2/com/caoccao/javet/javet-node-android/6.0.5/javet-node-android-6.0.5.aar',
    'https://maven-central.storage-download.googleapis.com/maven2/com/caoccao/javet/javet-node-android/6.0.5/javet-node-android-6.0.5.aar',
  ],
  sha256: '10c16a55d422b3bf31be839f21877940f68292feb4801c5a353818b816ca3c35',
  libraries: {
    'arm64-v8a': 'f4c707de21383f58bbf6803e370fded732d2b37c2555e5d117a32b1dd52aa55c',
    x86_64: 'b7af780e3645f75be65a8467313fbbfb5563f1c7cb1e554a8301e8bbc83af186',
  },
  licenses: ['LICENSE', 'LICENSE.node', 'LICENSE.v8'],
}

/** arm64-v8a is the phone; x86_64 is the emulator the CI smoke test runs on. */
export const DEFAULT_ABIS = ['arm64-v8a', 'x86_64']

const sha256 = (bytes) => createHash('sha256').update(bytes).digest('hex')

/** The files of a zip archive by name, from its central directory; [read] unpacks one. Enough for a published AAR. */
function zipFiles(zip) {
  let end = zip.length - 22
  while (end >= 0 && zip.readUInt32LE(end) !== 0x06054b50) end--
  if (end < 0) throw new Error('not a zip archive')
  const files = new Map()
  let at = zip.readUInt32LE(end + 16)
  for (let i = zip.readUInt16LE(end + 10); i > 0; i--) {
    const [method, size, nameLength, extra, comment, local] = [zip.readUInt16LE(at + 10), zip.readUInt32LE(at + 20), zip.readUInt16LE(at + 28), zip.readUInt16LE(at + 30), zip.readUInt16LE(at + 32), zip.readUInt32LE(at + 42)]
    const name = zip.toString('utf8', at + 46, at + 46 + nameLength)
    files.set(name, () => {
      const from = local + 30 + zip.readUInt16LE(local + 26) + zip.readUInt16LE(local + 28)
      const body = zip.subarray(from, from + size)
      return method === 0 ? body : inflateRawSync(body)
    })
    at += 46 + nameLength + extra + comment
  }
  return files
}

async function download() {
  const said = []
  for (const url of NODE_RUNTIME.archives) {
    try {
      const response = await fetch(url)
      if (response.ok) return Buffer.from(await response.arrayBuffer())
      said.push(`${url}: HTTP ${response.status}`)
    } catch (error) {
      said.push(`${url}: ${error.cause?.message ?? error.message}`)
    }
  }
  throw new Error(said.join('\n'))
}

export async function fetchNodeRuntime({ out = join(here, '..', 'third_party', 'node-runtime'), abis = DEFAULT_ABIS, archivePath } = {}) {
  out = resolve(out)
  for (const abi of abis) if (!NODE_RUNTIME.libraries[abi]) throw new Error(`no Node runtime for ABI ${abi}`)
  const fileOf = (dir, abi) => join(dir, abi, NODE_RUNTIME.library)
  if (existsSync(join(out, 'runtime.json')) && abis.every((abi) => existsSync(fileOf(out, abi)) && sha256(readFileSync(fileOf(out, abi))) === NODE_RUNTIME.libraries[abi])) return { out, fetched: false }

  const archive = archivePath ? readFileSync(archivePath) : await download()
  const digest = sha256(archive)
  if (digest !== NODE_RUNTIME.sha256) throw new Error(`${NODE_RUNTIME.runtime} ${NODE_RUNTIME.runtimeVersion} is not the pinned archive (sha256 ${digest})`)
  const files = zipFiles(archive)
  const read = (name) => (files.get(name) ?? (() => { throw new Error(`${name} is not in the archive`) }))()

  const staging = `${out}.partial`
  rmSync(staging, { recursive: true, force: true })
  mkdirSync(staging, { recursive: true })
  const libraries = {}
  for (const abi of abis) {
    const body = read(`jni/${abi}/${NODE_RUNTIME.library}`)
    if (sha256(body) !== NODE_RUNTIME.libraries[abi]) throw new Error(`the ${abi} library is not the pinned file (sha256 ${sha256(body)})`)
    mkdirSync(join(staging, abi), { recursive: true })
    writeFileSync(fileOf(staging, abi), body)
    libraries[abi] = { sha256: sha256(body), bytes: body.length }
  }
  for (const name of NODE_RUNTIME.licenses) writeFileSync(join(staging, name), read(`META-INF/${name}`))
  const { runtime, runtimeVersion, nodeVersion, archives } = NODE_RUNTIME
  writeFileSync(join(staging, 'runtime.json'), `${JSON.stringify({ runtime, runtimeVersion, nodeVersion, source: archives[0], sha256: digest, libraries }, null, 2)}\n`)
  rmSync(out, { recursive: true, force: true })
  renameSync(staging, out)
  return { out, fetched: true }
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const argv = process.argv.slice(2)
  const value = (name) => {
    const i = argv.indexOf(`--${name}`)
    return i >= 0 ? argv[i + 1] : undefined
  }
  const { out, fetched } = await fetchNodeRuntime({ out: value('out'), abis: value('abi') ? value('abi').split(',') : DEFAULT_ABIS, archivePath: value('aar') })
  process.stdout.write(`${fetched ? 'fetched' : 'already present'}: Node ${NODE_RUNTIME.nodeVersion} (${NODE_RUNTIME.runtime} ${NODE_RUNTIME.runtimeVersion}) in ${out}\n`)
}
