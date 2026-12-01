/**
 * MARCOWKI-AUDIT, round 2 (2026-12-01, OWNER: windows and doors open on a tap; "a whole pane with no frames drawn
 * cannot be animated"): v35422 with the two lift-and-slide doors the elevations draw as two panes.
 *
 *   DERIVE_V35423_WRITE=1 npx vite-node research/source-to-model/marcowki-audit/derive-v35423.ts
 *
 * The garden glazing (4.70 m) and the east glazing (3.00 m) each show one central mullion on their elevations: two
 * panes (SOURCE_DERIVED). That one pane slides over the other is how a 4.70 m sill-less glazing onto a terrace is
 * built; which of the two slides is not drawn (ASSUMED). Every other window shows one undivided pane and stays fixed:
 * nothing is invented for it.
 */
import { createHash } from 'node:crypto'
import { mkdirSync, writeFileSync } from 'node:fs'
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { parseModel, serializeModel } from '../../../packages/model/src/index.js'
import { deriveV35422 } from './derive-v35422.js'

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), '../../..')

export function deriveV35423() {
  const m = JSON.parse(serializeModel(deriveV35422())) as Record<string, any>
  const slide = (id: string, locator: string) => {
    const w = m.windows.find((x: any) => x.id === id)
    w.divisions = 2
    w.operations = ['SLIDING', 'FIXED']
    w.evidence = {
      status: 'SOURCE_DERIVED',
      source: 'https://www.archon.pl/projekty-domow/projekt-dom-w-marcowkach-ge-m2fa281446a8ca',
      locator,
      interpretation: 'two panes about one central mullion (drawn); a lift-and-slide door, the near pane sliding over the far one (which pane slides is not drawn)',
      properties: { divisions: 'SOURCE_DERIVED', operations: 'ASSUMED' },
      sourceIds: ['archon-page-20261201'],
    }
  }
  slide('opening-0-rear-2-0-unit', 'elewacja-ogrodowa (550 × 256) x 240–360, y 185–245: one central mullion at x ≈ 300')
  slide('opening-0-east-1-0-unit', 'elewacja-boczna b7231… (550 × 256) x 340–412, y 187–244: one central mullion at x ≈ 376')
  return parseModel(JSON.stringify(m))
}

if (process.env.DERIVE_V35423_WRITE === '1') {
  const text = serializeModel(deriveV35423())
  const out = join(ROOT, 'packages/candidates/src/owner-v35423/marcowki-c-v35423.model.json')
  mkdirSync(dirname(out), { recursive: true })
  writeFileSync(out, text)
  console.log(out, createHash('sha256').update(text).digest('hex'))
}
