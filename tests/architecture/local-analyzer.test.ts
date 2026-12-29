/**
 * Architecture tests for the analyzer on the phone (BUILDAPP-03Y2).
 *
 * The danger this stage introduces is a SECOND analyzer: a "mobile" variant
 * that starts as a copy and drifts, a Kotlin solver, a geometry kernel on the
 * phone, or a bundle that quietly carries the answer for the one house the
 * analyzer was tuned on. These tests read what the APK actually ships — the
 * bundle esbuild makes from `apps/local-analyzer`, exactly as the Android
 * build makes it — and the Kotlin and Gradle sources, and fail by name.
 *
 *  1. The local analyzer is the production pipeline: `runAnalysis`, bundled
 *     from the same packages the analyzer API bundles, with nothing of its own
 *     between the link and the scene.
 *  2–4. No reference model, no benchmark or research gold, no sealed candidate,
 *     no fixture, and no string naming the tuned-on project in the bundle.
 *  5. No second geometry kernel: the phone's Kotlin passes bytes and hashes;
 *     the building comes from the one compiler, in the bundle.
 *  6. The model is still made DSL → CanonicalBuildingModel → compiler.
 *  7. (Local and desktop replay agree: apps/local-analyzer/test/program.test.ts.)
 *  8. (Cancel removes the scratch: local.test.ts, program.test.ts, the Kotlin
 *     LocalAnalysisTest and the device test.)
 *  + No secret and no vision provider in the APK; the test-only launcher never
 *    reaches the app's own assets; the bundle asks for no API newer than Node 18.
 */
import { existsSync, readFileSync, readdirSync, statSync } from 'node:fs'
import { join, relative, resolve } from 'node:path'
import { build } from 'esbuild'
import { beforeAll, describe, expect, it } from 'vitest'

const ROOT = resolve(import.meta.dirname, '../..')
const LOCAL = resolve(ROOT, 'apps/local-analyzer')
const ANDROID = resolve(ROOT, 'apps/android')
const KOTLIN_MAIN = resolve(ANDROID, 'app/src/main/java/com/buildplan/preview')

const FORBIDDEN_MODULE = /packages\/(candidates|reference-[^/]+|synthetic-drawings|demo|editor|verification)\/|packages\/architecture\/src\/(fixtures\/|hypotheses\/demos)|(^|\/)research\/|stage-reports\/|tests\/(benchmark|architecture)\/|apps\/(analyzer-api|web|android)\/|apps\/local-analyzer\/(test|scripts|fixture)\//
const PROJECT_WORDS = /marc[oó]wk|m2fa281446a8ca/i
const PIPELINE_STEPS = ['acquireSourcePackage(', 'analyzeSourcePackage(', 'extractMetricEvidence(', 'reconstructV2(', 'compileBuilding(', 'buildMobileSceneBundle(']

function filesUnder(dir: string, ext: RegExp): string[] {
  if (!existsSync(dir)) return []
  const out: string[] = []
  const walk = (d: string): void => {
    for (const name of readdirSync(d)) {
      if (name === 'node_modules' || name === 'dist') continue
      const p = join(d, name)
      if (statSync(p).isDirectory()) walk(p)
      else if (ext.test(name)) out.push(p)
    }
  }
  walk(dir)
  return out.sort()
}

const codeOf = (source: string): string =>
  source
    .replace(/\/\*[\s\S]*?\*\//g, ' ')
    .replace(/\/\/.*$/gm, ' ')
    .replace(/"(?:[^"\\]|\\.)*"/g, '""')

let inputs: string[] = []
let bundled = ''
let bytesByInput: Record<string, number> = {}

beforeAll(async () => {
  // the SAME build options apps/local-analyzer/build.mjs uses for analyzer.mjs
  const result = await build({
    entryPoints: [join(LOCAL, 'src/analyzer.ts')],
    bundle: true,
    platform: 'node',
    format: 'esm',
    target: 'node22',
    write: false,
    metafile: true,
    outfile: '/virtual-out/analyzer.mjs',
    logLevel: 'silent',
  })
  inputs = Object.keys(result.metafile.inputs).map((p) => relative(ROOT, resolve(ROOT, p)))
  bundled = result.outputFiles.map((f) => f.text).join('\n')
  bytesByInput = Object.fromEntries(Object.entries(Object.values(result.metafile.outputs)[0].inputs).map(([p, v]) => [relative(ROOT, resolve(ROOT, p)), v.bytesInOutput]))
}, 120_000)

describe('1. the analyzer the APK ships is the production pipeline', () => {
  it('is bundled from the analysis service, the analyzer v2, the DSL, the model, the compiler and the scene bundle', () => {
    for (const pkg of ['analysis-service', 'source-package', 'source-analyzer', 'source-metrics', 'reconstruction', 'commands', 'model', 'geometry', 'mobile-scene']) {
      expect(inputs.some((p) => p.includes(`packages/${pkg}/src/`)), `${pkg} is part of the local analyzer`).toBe(true)
    }
  })

  it('the local entry calls runAnalysis and no pipeline step of its own', () => {
    const local = readFileSync(join(LOCAL, 'src/local.ts'), 'utf8')
    expect(local).toMatch(/runAnalysis\(/)
    for (const file of filesUnder(join(LOCAL, 'src'), /\.ts$/)) {
      const code = codeOf(readFileSync(file, 'utf8'))
      for (const step of PIPELINE_STEPS) expect(code.includes(step), `${relative(ROOT, file)} calls ${step} itself`).toBe(false)
    }
  })

  it('carries no module of its own beyond the thin entry, program, wiring and the two platform adapters (text, UTF-8 decoder)', () => {
    const own = inputs.filter((p) => p.startsWith('apps/local-analyzer/')).sort()
    expect(own).toEqual([
      'apps/local-analyzer/src/analyzer.ts',
      'apps/local-analyzer/src/local.ts',
      'apps/local-analyzer/src/memory.ts',
      'apps/local-analyzer/src/pipes.ts',
      'apps/local-analyzer/src/program.ts',
      'apps/local-analyzer/src/text-tables.ts',
      'apps/local-analyzer/src/text.ts',
      'apps/local-analyzer/src/utf8-decoder.ts',
      'apps/local-analyzer/src/wiring.ts',
    ])
    // and that code is small: the analyzer is everything else (text-tables.ts is generated data, held to ICU by test/text.test.ts)
    const ownBytes = own.filter((p) => !p.endsWith('text-tables.ts')).reduce((a, p) => a + (bytesByInput[p] ?? 0), 0)
    const total = Object.values(bytesByInput).reduce((a, b) => a + b, 0)
    expect(ownBytes / total).toBeLessThan(0.02)
  })

  // v3.53.2 (APK 1324..1328 never started on a phone): the strict UTF-8 decoder a runtime without ICU is given must be
  // in place before any library's module is evaluated — resvg's glue makes a strict decoder when it is
  it('installs the UTF-8 decoder adapter before any library module is evaluated', () => {
    const lines = bundled.split('\n')
    const at = (re: RegExp): number => lines.findIndex((l) => re.test(l))
    const adapter = at(/^\/\/ .*local-analyzer\/src\/utf8-decoder\.ts$/)
    const install = at(/^var UTF8_DECODER = installStrictUtf8Decoder\(\);?$/)
    const resvg = at(/^\/\/ .*@resvg\/resvg-wasm\/index\.mjs$/)
    expect(adapter).toBeGreaterThan(-1)
    expect(install).toBeGreaterThan(adapter)
    expect(resvg).toBeGreaterThan(install)
    // everything ahead of it is a CommonJS module esbuild wraps lazily: nothing of it runs when the bundle is loaded
    const ahead = lines.slice(0, adapter).flatMap((l, k) => (/^\/\/ .*\.(c?js|mjs|ts)$/.test(l) ? [lines[k + 1] ?? ''] : []))
    expect(ahead.length).toBeGreaterThan(0)
    expect(ahead.filter((next) => !/^var require_\w+ = __commonJS\(\{$/.test(next))).toEqual([])
  })

  it('registers the production publishers and no vision provider', () => {
    const wiring = codeOf(readFileSync(join(LOCAL, 'src/wiring.ts'), 'utf8'))
    expect(wiring).toMatch(/archonAdapter/)
    expect(wiring).not.toMatch(/synthetic|fixture|candidates|reference|vision|anthropic/i)
    expect(readFileSync(join(LOCAL, 'runtime/main.mjs'), 'utf8')).toMatch(/localWiring\(\)/)
  })
})

describe('2–4. no truth, no benchmark, no project in what the phone runs', () => {
  it('contains no reference, candidate, benchmark, research, fixture, app or stage-artefact module', () => {
    expect(inputs.filter((p) => FORBIDDEN_MODULE.test(p))).toEqual([])
    // 005H: the one JSON in the analyzer is the recogniser's pins (ids and SHA-256s) — never data, never an answer
    // SOURCE-01: and the encoder's pins, and the image-content head — fitted parameters bound to that encoder by its
    // SHA-256 (asserted in the analyzer-api architecture test), never data about a house
    expect(inputs.filter((p) => p.endsWith('.json') && !p.includes('node_modules')).sort()).toEqual(['packages/numeric-recogniser-ort/models/image-role.json', 'packages/numeric-recogniser-ort/models/manifest.json', 'packages/source-analyzer/src/content-head.json'])
  })

  it('names no project: not the house it was tuned on, not its code', () => {
    expect([...new Set(bundled.match(new RegExp(PROJECT_WORDS.source, 'gi')) ?? [])]).toEqual([])
    for (const file of [...filesUnder(join(LOCAL, 'src'), /\.ts$/), join(LOCAL, 'runtime/main.mjs')]) {
      expect(PROJECT_WORDS.test(readFileSync(file, 'utf8')), `${relative(ROOT, file)} names a project`).toBe(false)
    }
  })

  it('declares no specimen package as a runtime dependency', () => {
    const deps = Object.keys((JSON.parse(readFileSync(join(LOCAL, 'package.json'), 'utf8')) as { dependencies?: Record<string, string> }).dependencies ?? {})
    expect(deps.filter((d) => /candidates|reference-|synthetic-drawings|demo|editor|benchmark/.test(d))).toEqual([])
  })
})

describe('no secret, no provider key, no vision SDK in the APK', () => {
  it('the bundle reads no provider key and carries none of the vision SDK', () => {
    expect(bundled).not.toMatch(/ANTHROPIC_API_KEY|x-api-key|sk-ant-/)
    const sdkBytes = Object.entries(bytesByInput).filter(([p]) => p.includes('@anthropic-ai/sdk')).reduce((a, [, b]) => a + b, 0)
    expect(sdkBytes).toBe(0)
  })
})

describe('5–6. the phone runs no second geometry kernel; the model comes from the DSL', () => {
  const localKotlin = filesUnder(join(KOTLIN_MAIN, 'analyzer/local'), /\.kt$/)

  it('has Kotlin sources for the local analyzer to check', () => {
    expect(localKotlin.length).toBeGreaterThan(0)
  })

  it('the Kotlin around the runtime builds nothing: no geometry, no solver, no drawing decoded', () => {
    for (const file of localKotlin) {
      const code = codeOf(readFileSync(file, 'utf8'))
      for (const forbidden of ['Bitmap', 'BitmapFactory', 'ImageDecoder', 'FloatArray', 'Mesh', 'Wall', 'Roof', 'Opening', 'triangulate', 'extrude', 'compileBuilding', 'reconstruct', 'solve']) {
        expect(new RegExp(`\\b${forbidden}\\b`).test(code), `${relative(ROOT, file)} mentions ${forbidden}`).toBe(false)
      }
    }
  })

  it('the only native code is the bridge to node::Start', () => {
    const cpp = filesUnder(join(ANDROID, 'app/src/main/cpp'), /\.(c|cc|cpp|h|hpp)$/).map((f) => relative(ROOT, f))
    expect(cpp).toEqual(['apps/android/app/src/main/cpp/node_bridge.cpp'])
    const code = readFileSync(join(ANDROID, 'app/src/main/cpp/node_bridge.cpp'), 'utf8')
    expect(code).toMatch(/node::Start/)
    expect(code).not.toMatch(/\b(mesh|wall|roof|solver|geometry)\b/i)
  })

  it('the model is made by replaying the Building DSL and compiled by the one compiler', () => {
    // the pipeline in the bundle: DSL commands → CanonicalBuildingModel → compileBuilding → scene bundle
    expect(inputs.some((p) => p.startsWith('packages/commands/src/'))).toBe(true)
    expect(bundled).toMatch(/function compileBuilding\(/)
    expect(bundled).toMatch(/function verifyReplay\(/)
    expect(bundled).toMatch(/function buildMobileSceneBundle\(/)
  })
})

describe('the Android build ships exactly this bundle, and the fixture only in the test APK', () => {
  const gradle = readFileSync(join(ANDROID, 'app/build.gradle.kts'), 'utf8')

  it('bundles apps/local-analyzer/build.mjs into the app assets at build time; nothing is committed', () => {
    expect(gradle).toMatch(/apps\/local-analyzer\/build\.mjs/)
    expect(gradle).toMatch(/variant\.sources\.assets\?\.addGeneratedSourceDirectory\(bundleLocalAnalyzer/)
    expect(filesUnder(join(ANDROID, 'app/src/main/assets'), /\.(m?js|cjs)$/)).toEqual([])
  })

  it('adds the synthetic-publisher launcher to the instrumentation test APK only', () => {
    expect(gradle).toMatch(/variant\.androidTest\?\.sources\?\.assets\?\.addGeneratedSourceDirectory\(bundleLocalAnalyzerFixture/)
    expect(gradle).not.toMatch(/variant\.sources\.assets\?\.addGeneratedSourceDirectory\(bundleLocalAnalyzerFixture/)
  })

  it('pins the embedded runtime: Node 26.14.0, integrity-checked, fetched not committed', () => {
    const fetch = readFileSync(join(ANDROID, 'tools/fetch-node-runtime.mjs'), 'utf8')
    expect(fetch).toMatch(/nodeVersion: '26\.14\.0'/)
    expect(fetch).toMatch(/sha256: '[0-9a-f]{64}'/)
    expect(readFileSync(join(ROOT, '.gitignore'), 'utf8')).toMatch(/^apps\/android\/third_party\/$/m)
  })

  it('the program, the bundle manifest and the app speak one protocol', async () => {
    const program = readFileSync(join(ROOT, 'apps/local-analyzer/src/program.ts'), 'utf8').match(/LOCAL_ANALYZER_PROTOCOL = (\d+)/)?.[1]
    const bundle = readFileSync(join(ROOT, 'apps/local-analyzer/build.mjs'), 'utf8').match(/export const PROTOCOL = (\d+)/)?.[1]
    const app = readFileSync(join(ANDROID, 'app/src/main/java/com/buildplan/preview/analyzer/local/LocalEvents.kt'), 'utf8').match(/const val PROTOCOL = (\d+)/)?.[1]
    expect(program).toBeDefined()
    expect([bundle, app]).toEqual([program, program])
  })

  it('shares diagnostics through a non-exported FileProvider limited to the three cache folders it writes for sharing', () => {
    const manifest = readFileSync(join(ANDROID, 'app/src/main/AndroidManifest.xml'), 'utf8')
    expect(manifest).toMatch(/androidx\.core\.content\.FileProvider"\s+android:authorities="\$\{applicationId\}\.diagnostics"\s+android:exported="false"/)
    const paths = readFileSync(join(ANDROID, 'app/src/main/res/xml/diagnostics_paths.xml'), 'utf8')
    expect(paths.match(/<(cache|files|external|root)[-a-z]*-path|<(files|cache|external|root)-path/g)).toEqual(['<cache-path', '<cache-path', '<cache-path'])
    expect(paths).toMatch(/path="shared-diagnostics\/"/)
    expect(paths).toMatch(/path="shared-plans\/"/)
    expect(paths).toMatch(/path="shared-reports\/"/)
  })

  it('runs the analyzer in a separate, non-exported process', () => {
    const manifest = readFileSync(join(ANDROID, 'app/src/main/AndroidManifest.xml'), 'utf8')
    expect(manifest).toMatch(/android:name="\.analyzer\.local\.LocalAnalyzerService"\s+android:exported="false"\s+android:process=":analyzer"/)
  })
})

describe('the phone’s runtime has no ICU: the analyzer uses nothing of ICU the adapter does not reproduce', () => {
  // Android's Node is built with --with-intl=none; src/text.ts reproduces exactly
  // localeCompare(other) under CLDR root and normalize('NFD'), and nothing else
  const packagesCode = ['analysis-service', 'source-common', 'source-cv', 'source-package', 'source-observations', 'source-analyzer', 'source-vision', 'source-metrics', 'image-metrology', 'reconstruction', 'commands', 'model', 'geometry', 'mobile-scene']
    .flatMap((p) => filesUnder(join(ROOT, 'packages', p, 'src'), /\.ts$/))
    .filter((f) => !/\.test\.ts$/.test(f))

  it('no Intl, no toLocale*, no localeCompare with a locale or options, no normalisation form but NFD', () => {
    const offenders: string[] = []
    for (const file of packagesCode) {
      const code = readFileSync(file, 'utf8').replace(/\/\*[\s\S]*?\*\//g, ' ').replace(/\/\/.*$/gm, ' ')
      for (const [what, re] of [
        ['Intl', /\bIntl\./],
        ['toLocale*', /\.toLocale[A-Za-z]*\(/],
        ['localeCompare with a locale or options', /\.localeCompare\([^()]*(\([^()]*\))?[^()]*,/],
        ['normalize to a form other than NFD', /\.normalize\(\s*['"](NFC|NFKC|NFKD)['"]/],
        ['a Unicode property escape', /\\p\{/],
      ] as const) {
        if (re.test(code)) offenders.push(`${relative(ROOT, file)}: ${what}`)
      }
    }
    expect(offenders).toEqual([])
  })

  it('the program installs the adapter before any analyzer code runs', () => {
    const program = readFileSync(join(LOCAL, 'src/program.ts'), 'utf8')
    expect(program.indexOf('installTextAdapter()')).toBeGreaterThan(0)
    expect(program.indexOf('installTextAdapter()')).toBeLessThan(program.indexOf('runLocalAnalysis({'))
  })
})

describe('the bundles ask for no API newer than Node 18', () => {
  // APIs newer than Node 18.20 that the production packages must not call directly
  const NEWER = ['AbortSignal.any', 'Object.groupBy', 'Map.groupBy', 'Promise.withResolvers', 'Array.fromAsync', '.toSorted(', '.toReversed(', '.toSpliced(', 'import.meta.dirname', 'import.meta.filename']
  const production = ['analysis-service', 'source-common', 'source-cv', 'source-package', 'source-observations', 'source-analyzer', 'source-vision', 'source-metrics', 'image-metrology', 'reconstruction', 'commands', 'model', 'geometry', 'mobile-scene']
    .flatMap((p) => filesUnder(join(ROOT, 'packages', p, 'src'), /\.ts$/))
    .concat(filesUnder(join(LOCAL, 'src'), /\.ts$/))
    .filter((f) => !/\.test\.ts$/.test(f))

  it('calls none of them outside the one shim that checks for them', () => {
    const offenders: string[] = []
    for (const file of production) {
      if (file.endsWith('analysis-service/src/signals.ts')) continue
      const code = codeOf(readFileSync(file, 'utf8'))
      for (const api of NEWER) if (code.includes(api)) offenders.push(`${relative(ROOT, file)}: ${api}`)
    }
    expect(offenders).toEqual([])
  })
})

/**
 * BUILDPLAN-ANALYZER-005H: the external numeric recogniser rides beside the analyzer, never inside it. The analyzer
 * bundle spawns a worker and carries no ONNX Runtime; the worker bundle carries ONNX Runtime Web and the decoder and
 * nothing of the pipeline; the self-test bundle (an owner diagnostic, loaded only for `--self-test`) carries the
 * synthetic corpus and nothing of the analyzer; and none of them can reach the network.
 */
describe('005H. the recogniser beside the analyzer', () => {
  const bundleOf = async (entry: string): Promise<{ inputs: string[]; text: string }> => {
    const result = await build({ entryPoints: [entry], bundle: true, platform: 'node', format: 'esm', target: 'node22', write: false, metafile: true, outfile: '/virtual-out/x.mjs', logLevel: 'silent' })
    return { inputs: Object.keys(result.metafile.inputs).map((p) => relative(ROOT, resolve(ROOT, p))), text: result.outputFiles.map((f) => f.text).join('\n') }
  }

  it('the analyzer carries no ONNX Runtime and no recogniser engine: it only spawns the worker', () => {
    expect(inputs.filter((p) => p.includes('onnxruntime'))).toEqual([])
    // SOURCE-01: plus the image-content encoder's client and its pins — no engine, no runtime
    expect(inputs.filter((p) => p.startsWith('packages/numeric-recogniser-ort/')).sort()).toEqual(['packages/numeric-recogniser-ort/models/image-role.json', 'packages/numeric-recogniser-ort/models/manifest.json', 'packages/numeric-recogniser-ort/src/client-entry.ts', 'packages/numeric-recogniser-ort/src/client.ts', 'packages/numeric-recogniser-ort/src/image-role-client.ts', 'packages/numeric-recogniser-ort/src/manifest.ts'])
  })

  it('the worker carries ONNX Runtime Web and the decoder, and nothing of the pipeline', async () => {
    const worker = await bundleOf(join(ROOT, 'packages/numeric-recogniser-ort/src/worker.ts'))
    expect(worker.inputs.some((p) => p.includes('onnxruntime-web'))).toBe(true)
    expect(worker.inputs.filter((p) => /packages\/(?!numeric-recogniser-ort\/)/.test(p))).toEqual([])
    expect(worker.inputs.filter((p) => FORBIDDEN_MODULE.test(p))).toEqual([])
  })

  it('the self-test carries the synthetic corpus and the recogniser client, and nothing of the analyzer', async () => {
    const selfTest = await bundleOf(join(LOCAL, 'src/self-test-entry.ts'))
    const own = selfTest.inputs.filter((p) => p.startsWith('packages/')).map((p) => p.split('/').slice(0, 2).join('/'))
    expect([...new Set(own)].sort()).toEqual(['packages/numeric-recogniser-ort', 'packages/source-metrics', 'packages/synthetic-drawings'])
    expect(selfTest.inputs.filter((p) => p.startsWith('packages/source-metrics/'))).toEqual(['packages/source-metrics/src/recogniser.ts'])
    expect(selfTest.inputs.filter((p) => p.startsWith('packages/synthetic-drawings/')).sort()).toEqual(['packages/synthetic-drawings/src/digit-corpus.ts', 'packages/synthetic-drawings/src/ocr-corpus.ts'])
    expect(selfTest.inputs.some((p) => p.includes('onnxruntime'))).toBe(false)
  })

  it('the launcher loads the self-test only for --self-test, and the analyzer otherwise', () => {
    const main = readFileSync(join(LOCAL, 'runtime/main.mjs'), 'utf8')
    expect(main).toMatch(/argv\.includes\('--self-test'\)[\s\S]*import\('\.\/ocr-self-test\.mjs'\)[\s\S]*else[\s\S]*import\('\.\/analyzer\.mjs'\)/)
  })

  it('no recogniser source names a network call or a remote address', () => {
    for (const file of filesUnder(join(ROOT, 'packages/numeric-recogniser-ort/src'), /\.ts$/)) {
      const code = codeOf(readFileSync(file, 'utf8'))
      expect(code, relative(ROOT, file)).not.toMatch(/\bfetch\(|https?:\/\/|XMLHttpRequest|node:https?'|node:net'|node:dgram'/)
    }
  })

  it('the APK packaging declares the recogniser files and no new native library or Gradle dependency', () => {
    const gradle = readFileSync(join(ANDROID, 'app/build.gradle.kts'), 'utf8')
    expect(gradle).toMatch(/fetchRecogniserModel/)
    expect(gradle).not.toMatch(/onnxruntime-android|com\.microsoft\.onnxruntime|mlkit|tesseract|opencv/i)
    const manifest = JSON.parse(readFileSync(join(ROOT, 'packages/numeric-recogniser-ort/models/manifest.json'), 'utf8')) as { runtime: { files: Record<string, unknown> } }
    expect(Object.keys(manifest.runtime.files).every((f) => !f.endsWith('.so'))).toBe(true)
  })
})
