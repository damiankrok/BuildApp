/**
 * MARCOWKI-UI (OWNER, 2026-11-26): the app opens one readable showcase house on a clean start. The marker lives in the
 * scene registry (the only place that names a building) and reaches the phone as one extra field of `index.json`;
 * the frozen model and scene bytes of the delivery it points at must not move.
 */
import { createHash } from 'node:crypto'
import { existsSync, readFileSync } from 'node:fs'
import { join } from 'node:path'
import { describe, expect, it } from 'vitest'
import { ASSET_DIR, ROOT, SCENES } from '../scripts/scenes.js'

const sha256 = (bytes: Buffer) => createHash('sha256').update(bytes).digest('hex')

describe('the showcase scene', () => {
  it('is the first shipped house of the registry: the Marcówki delivery of the 1:1 audit, under the owner’s words; the houses delivered through the link follow it', () => {
    const marked = SCENES.filter((s) => s.showcase)
    // v3.55.1: the showcase is v35423 through the general delivery rules; v35423 stays, frozen, for comparison
    // v3.60.2: the app also ships the first house delivered through the link (stage H4), honestly named
    expect(marked.map((s) => s.key)).toEqual(['marcowki-c-v35501', 'bakopy-g2e-v3620', 'lucernie-v3630', 'rukoli-v3630', 'werbenach-v3630', 'jablonkach-v3630'])
    expect(marked[1].showcase).toEqual({ title: 'Dom w bakopach', subtitle: 'Z linku przez analizator i API — bez ręcznych poprawek', short: 'Bakopy' })
    const [spec] = marked
    expect(spec.showcase?.title).toBe('Dom w marcówkach')
    expect(spec.showcase?.subtitle).toContain('Model demonstracyjny')
    // variant C (APK 1356): the short name the small house pill over the 3D shows
    expect(spec.showcase?.short).toBe('Marcówki')
    // the registry's own record stays the technical one
    expect(spec.title).toBe('Marcówki — moduły, rama, podłoże v3.60.0 (oddany)')
  })

  it('keeps the frozen model and scene bytes of the earlier delivery, and seals the new one', () => {
    const v35423 = readFileSync(join(ROOT, 'packages/candidates/src/owner-v35423/marcowki-c-v35423.model.json'))
    expect(sha256(v35423)).toBe('2ac7ee126a342a924c7a7fe28cb106708fb19976952209e49b24aaeb1ee1386e')
    const v35422 = readFileSync(join(ROOT, 'packages/candidates/src/owner-v35422/marcowki-c-v35422.model.json'))
    expect(sha256(v35422)).toBe('230f8560a8ae2251505b94b54175f20ce33105e93a1ce57faba0008ac25f6c97')
    const model = readFileSync(join(ROOT, 'packages/candidates/src/owner-v35414/marcowki-c-v35414.model.json'))
    expect(sha256(model)).toBe('a66428c88135d1ad2d30678943acd0ea4746d4d2977b96a9b37d16f48759a0f5')
    // the scene moved once, in APK 1420: partitions reach the wall they all but touched (hairlines.ts); the models did not
    const scene = join(ASSET_DIR, 'marcowki-c-v35414.scene.json')
    if (!existsSync(scene)) return
    expect(sha256(readFileSync(scene))).toBe('66830e67987349feae7870863d4164f4907c8b597cd88a2430d9bb4da40a51ec')
  })

  it('reaches the app as one extra field of its index entry, and only there', () => {
    const indexPath = join(ASSET_DIR, 'index.json')
    if (!existsSync(indexPath)) return
    const index = JSON.parse(readFileSync(indexPath, 'utf8')) as { key: string; contentHash: string; showcase?: { title: string; subtitle: string } }[]
    const marked = index.filter((e) => e.showcase)
    expect(marked.map((e) => e.key)).toEqual(['marcowki-c-v35501', 'bakopy-g2e-v3620', 'lucernie-v3630', 'rukoli-v3630', 'werbenach-v3630', 'jablonkach-v3630'])
    expect(marked[0].showcase).toEqual(SCENES.find((s) => s.key === 'marcowki-c-v35501')?.showcase)
    expect(marked[0].contentHash).toBe('d250a960dec6ed08c4aeb23697fa1f01ea7658ad10f6ff004faab31d4c6e3f49')
  })
})
