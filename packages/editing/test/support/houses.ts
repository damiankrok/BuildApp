/** The houses the app ships, as the app ships them: `<key>.model.json` beside each showcase scene. */
import { readdirSync, readFileSync } from 'node:fs'
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { parseModel, type CanonicalBuildingModel } from '@buildapp/model'

export const SCENES_DIR = resolve(dirname(fileURLToPath(import.meta.url)), '../../../../apps/android/app/scenes')

export type House = { key: string; path: string; model: CanonicalBuildingModel }

export const HOUSES: readonly House[] = readdirSync(SCENES_DIR)
  .filter((f) => f.endsWith('.model.json'))
  .sort()
  .map((f) => ({ key: f.replace('.model.json', ''), path: join(SCENES_DIR, f), model: parseModel(readFileSync(join(SCENES_DIR, f), 'utf8')) }))
