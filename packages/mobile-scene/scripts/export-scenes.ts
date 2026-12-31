/**
 * `npm run mobile:export-scenes` — write the mobile scene assets.
 *
 * Output is deterministic: rerunning with an unchanged model rewrites the same
 * bytes, so a rebuild shows up as no diff. The script proves that on every run
 * rather than leaving drift to be discovered later.
 *
 * 1418: beside each house the app SHIPS (`showcase`) the accepted model itself is written, `<key>.model.json`: what the
 * house editor opens on the phone (docs/HOUSE_EDITING.md). `-- --models` writes these alone; no scene is touched.
 */
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'
import { buildMobileSceneBundle, serializeBundle } from '../src/index.js'
import { serializeModel } from '@buildapp/model'
import { ASSET_DIR, ROOT, SCENES, type SceneIndexEntry } from './scenes.js'

/** A house whose model lies beside its scene: the app ships it, or the editor is tested on it. The two never tell of different houses. */
const withModel = (spec: (typeof SCENES)[number]): boolean => spec.showcase !== undefined || existsSync(join(ASSET_DIR, `${spec.key}.model.json`))

/** The accepted model of a shipped house, in its canonical bytes; the scene beside it is what compiling it gives. */
function writeModel(key: string, model: ReturnType<(typeof SCENES)[number]['build']>): void {
  writeFileSync(join(ASSET_DIR, `${key}.model.json`), serializeModel(model), 'utf8')
}

function main(): void {
  mkdirSync(ASSET_DIR, { recursive: true })
  if (process.argv.includes('--models')) {
    for (const spec of SCENES) if (withModel(spec)) writeModel(spec.key, spec.build())
    return
  }
  const index: SceneIndexEntry[] = []

  for (const spec of SCENES) {
    const model = spec.build()
    if (withModel(spec)) writeModel(spec.key, model)
    const bundle = buildMobileSceneBundle(model)
    const asset = `${spec.key}.scene.json`
    const text = serializeBundle(bundle)
    writeFileSync(join(ASSET_DIR, asset), text, 'utf8')
    index.push({
      key: spec.key,
      title: spec.title,
      subtitle: spec.subtitle,
      asset,
      modelId: bundle.generatedFrom.modelId,
      modelSchemaVersion: bundle.generatedFrom.modelSchemaVersion,
      contentHash: bundle.contentHash,
      meshCount: bundle.scene.stats.meshCount,
      triangleCount: bundle.scene.stats.triangleCount,
      objectCount: bundle.scene.stats.objectCount,
      ...(spec.showcase ? { showcase: spec.showcase } : {}),
      ...(spec.roomTable ? { roomTable: spec.roomTable() } : {}),
    })
    const kb = (Buffer.byteLength(text, 'utf8') / 1024).toFixed(0)
    process.stdout.write(
      `${spec.key.padEnd(10)} ${bundle.scene.stats.meshCount} meshes  ${bundle.scene.stats.triangleCount} triangles  ` +
        `${bundle.scene.stats.objectCount} objects  ${kb} kB  ${bundle.contentHash.slice(0, 16)}…\n`,
    )
  }

  writeFileSync(join(ASSET_DIR, 'index.json'), JSON.stringify(index, null, 2) + '\n', 'utf8')
  process.stdout.write(`\nwrote ${index.length} scene bundles to ${ASSET_DIR.replace(ROOT, '.')}\n`)

  for (const entry of index) {
    const spec = SCENES.find((s) => s.key === entry.key)
    if (!spec) continue
    if (serializeBundle(buildMobileSceneBundle(spec.build())) !== readFileSync(join(ASSET_DIR, entry.asset), 'utf8')) {
      process.stderr.write(`\nEXPORT IS NOT DETERMINISTIC for ${entry.key}\n`)
      process.exit(1)
    }
  }
}

main()
