/**
 * MARCOWKI-UI (OWNER, 2026-11-26): the app opens one readable showcase house on a clean start. The marker lives in the
 * scene registry (the only place that names a building) and reaches the phone as one extra field of `index.json`;
 * the frozen model and scene bytes of the delivery it points at must not move.
 */
import { createHash } from 'node:crypto'
import { existsSync, readFileSync } from 'node:fs'
import { join } from 'node:path'
import { describe, expect, it } from 'vitest'
import { semanticIssues } from '@buildapp/model'
import { ASSET_DIR, ROOT, SCENES } from '../scripts/scenes.js'

const sha256 = (bytes: Buffer) => createHash('sha256').update(bytes).digest('hex')

describe('the showcase scene', () => {
  it('is the only shipped house of the registry: the reviewed house, under a name of its own', () => {
    const marked = SCENES.filter((s) => s.showcase)
    // v3.55.1: the showcase is v35423 through the general delivery rules; v35423 stays, frozen, for comparison
    // 1431: it is the only house the app ships; the ones delivered through a link stay exported for the tests
    expect(marked.map((s) => s.key)).toEqual(['dom-w-mystkowie'])
    const [spec] = marked
    expect(spec.showcase?.title).toBe('Dom w Mystkowie')
    expect(spec.showcase?.subtitle).toContain('Dom pokazowy')
    // 1432: under a name of its own; the reviewed building it is stays exported beside it, for the tests
    expect(spec.title).toBe('Dom w Mystkowie')
  })

  it('is the reviewed building to the last number, without the record of how it was read', () => {
    const [shown, reviewed] = ['dom-w-mystkowie', 'marcowki-c-v35501'].map((key) => SCENES.find((s) => s.key === key)!.build())
    // everything but words
    const numbers = (v: unknown): unknown => Array.isArray(v) ? v.map(numbers) : v && typeof v === 'object' ? Object.fromEntries(Object.entries(v).filter(([k, x]) => !['name', 'note', 'label', 'uri', 'source', 'locator', 'interpretation', 'evidenceSources', 'sourceIds'].includes(k) && !(k === 'id' && String(x) === String((v as { id?: string }).id) && String(x).startsWith('m-'))).map(([k, x]) => [k, numbers(x)])) : v
    expect(numbers(shown)).toEqual(numbers(reviewed))
    expect(JSON.stringify(shown)).not.toMatch(/https?:|archon|marc[oó]wk|m2fa2|\.jpg|widok-|elewacja-/i)
    expect(semanticIssues(shown).filter((i) => i.severity === 'ERROR')).toEqual([])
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
    expect(marked.map((e) => e.key)).toEqual(['dom-w-mystkowie'])
    expect(marked[0].showcase).toEqual(SCENES.find((s) => s.key === 'dom-w-mystkowie')?.showcase)
    expect(marked[0].contentHash).toBe('dc80d67cea16b495ebec8529360c22e9707c47cd88ba9603510220b690ebbdb5')
  })
})
