/**
 * MARCOWKI-AUDIT round 2: the two lift-and-slide doors drawn as two panes on their elevations; nothing else moved.
 */
import { describe, expect, it } from 'vitest'
import { compileBuilding } from '../../geometry/src/index.js'
import { serializeModel } from '../../model/src/index.js'
import { sealedOwnerModel } from '../scripts/scenes.js'
import { buildMobileSceneBundle } from '../src/index.js'
import { deriveV35423 } from '../../../research/source-to-model/marcowki-audit/derive-v35423.js'

const V35422 = '230f8560a8ae2251505b94b54175f20ce33105e93a1ce57faba0008ac25f6c97'
const V35423 = '2ac7ee126a342a924c7a7fe28cb106708fb19976952209e49b24aaeb1ee1386e'
const SLIDING = ['opening-0-rear-2-0-unit', 'opening-0-east-1-0-unit']

describe('Marcówki v3.54.23 (doors that slide)', () => {
  const before = sealedOwnerModel('marcowki-c-v35422', V35422, 'owner-v35422')
  const after = sealedOwnerModel('marcowki-c-v35423', V35423, 'owner-v35423')

  it('is the derivation, replayed', () => {
    expect(serializeModel(deriveV35423())).toBe(serializeModel(after))
  })

  it('splits only the two drawn glazings into a sliding and a fixed pane; every other record is v3.54.22\'s', () => {
    for (const id of SLIDING) expect(after.windows.find((w) => w.id === id)).toMatchObject({ divisions: 2, operations: ['SLIDING', 'FIXED'] })
    const rest = (m: typeof after) => JSON.stringify({ ...m, windows: m.windows.filter((w) => !SLIDING.includes(w.id)) })
    expect(rest(after)).toBe(rest(before))
    for (const w of after.windows.filter((x) => !SLIDING.includes(x.id))) expect(w.operations).toBeUndefined()
  })

  it('tells the viewer which pane slides, and only for those two windows', () => {
    const bundle = buildMobileSceneBundle(after, { scene: compileBuilding(after) }) as unknown as { objects: Array<{ id: string; facts: Array<{ label: string; value: string }> }> }
    const op = (id: string) => bundle.objects.find((o) => o.id === id)?.facts.find((f) => f.label === 'Operation')?.value
    for (const id of SLIDING) expect(op(id)).toBe('Sliding, Fixed')
    expect(bundle.objects.filter((o) => o.facts.some((f) => f.label === 'Operation')).map((o) => o.id).sort()).toEqual([...SLIDING].sort())
  })
})
