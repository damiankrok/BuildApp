/**
 * Puts the app's files together for the iPhone: `node tools/package.mjs --out <dir>` writes assets/ and engine/.
 * What is the phone's own (materials for Metal, sounds as m4a) lies here; all else comes from the Android app's sources.
 */
import { execFileSync } from 'node:child_process'
import { cp, mkdir, readFile, readdir, rm, writeFile } from 'node:fs/promises'
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const here = resolve(dirname(fileURLToPath(import.meta.url)), '..')
const android = resolve(here, '../android/app')
const given = process.argv.indexOf('--out')
if (given < 0) throw new Error('--out <dir>')
const out = resolve(process.argv[given + 1])
const assets = join(out, 'assets')
for (const made of ['assets', 'engine']) await rm(join(out, made), { recursive: true, force: true })
await mkdir(join(assets, 'scenes'), { recursive: true })

for (const same of ['licenses', 'weather', 'world']) await cp(join(android, 'src/main/assets', same), join(assets, same), { recursive: true })
await cp(join(here, 'app/materials'), join(assets, 'materials'), { recursive: true })
await cp(join(here, 'app/sound'), join(assets, 'sound'), { recursive: true })
await cp(join(android, 'src/main/res/font'), join(assets, 'font'), { recursive: true })

const same = async (ours, theirs, name) => {
  const a = (await readdir(ours)).sort().join(); const b = (await readdir(theirs)).sort().join()
  if (a !== b) throw new Error(`${name}: ${ours} and ${theirs} do not hold the same files`)
}
await same(join(here, 'app/materials'), join(android, 'src/main/assets/materials'), 'materials (tools/materials.sh)')

// The houses the app ships with: the same choice as the Android build's shipShowcaseScenes.
const scenes = join(android, 'scenes')
const shipped = JSON.parse(await readFile(join(scenes, 'index.json'), 'utf8')).filter((e) => e.showcase != null)
if (!shipped.length) throw new Error('no exported scene is marked as shipped (showcase)')
for (const e of shipped) for (const file of [e.asset, `${e.key}.model.json`]) await cp(join(scenes, file), join(assets, 'scenes', file))
await writeFile(join(assets, 'scenes/index.json'), JSON.stringify(shipped))

execFileSync(process.execPath, [join(here, 'engine/build.mjs'), '--out', join(out, 'engine')], { stdio: 'inherit' })
