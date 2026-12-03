/**
 * Stage H7: fill a byte cache from a project page ONLINE, so that `run.ts` (which acquires offline) can read it.
 * The bytes stay in the cache directory named on the command line (outside the repository); nothing is written here.
 *
 *   NODE_USE_ENV_PROXY=1 npx vite-node research/source-to-model/v35419/acquire.ts -- --url <page> --cache <dir>
 */
import { acquireSourcePackage, archonAdapter, fileByteCache, genericProjectPageAdapter } from '@buildapp/source-package'

const argv = process.argv.slice(2).filter((a) => a !== '--')
const opt = (n: string): string | undefined => (argv.indexOf(`--${n}`) >= 0 ? argv[argv.indexOf(`--${n}`) + 1] : undefined)
const url = opt('url')
const cache = opt('cache')
if (!url || !cache) throw new Error('acquire.ts takes --url <page> --cache <dir>')
const pkg = await acquireSourcePackage(url, [archonAdapter, genericProjectPageAdapter], { cache: fileByteCache(cache) })
const assets = (pkg as { assets?: Array<{ role?: string; roles?: string[] }> }).assets ?? []
process.stdout.write(`assets ${assets.length}; failures ${JSON.stringify((pkg as { failures?: unknown[] }).failures?.length ?? 0)}\n`)
