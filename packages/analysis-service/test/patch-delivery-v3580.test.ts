/**
 * v3.58.0 — kept corrections are delivered (the stage H defect: "the kept patches could not be delivered because the
 * base did not rebuild byte for byte").
 *
 * A correction is made on the model a run delivers, which is the model AFTER the delivery rules. The re-run that
 * delivers the patched model compared the base the corrections name with its own model BEFORE the rules, so the two
 * never agreed once a rule changed anything, and every kept correction was dropped as PATCH_BASE_MISMATCH. Here: a
 * run, a patch on its delivered model, and the same run again with the patch — it is delivered, through the rules.
 */
import { createHash } from 'node:crypto'
import { describe, expect, it } from 'vitest'
import { memoryByteCache } from '@buildapp/source-package'
import { LARCHFIELD, syntheticPublisher } from '@buildapp/synthetic-drawings'
import { serializeModel, validateModel } from '@buildapp/model'
import { applyDeliveryRules } from '@buildapp/geometry'
import { runAnalysis } from '../src/index.js'

const publisher = syntheticPublisher({ projects: [{ code: 'larchfield-lf01', title: 'Larchfield', house: LARCHFIELD }] })
const options = { adapters: [publisher.adapter], deps: publisher.deps, cache: memoryByteCache(), now: () => new Date('2026-01-01T00:00:00Z') }
const sha = (text: string): string => createHash('sha256').update(text).digest('hex')

describe('a patch made on the delivered model is delivered by the run that rebuilds its base', () => {
  it('names the delivered model as its base, and comes out through the delivery rules', async () => {
    const first = await runAnalysis({ kind: 'URL', url: publisher.pageUrl('larchfield-lf01') }, options)
    const base = first.reconstruction.model
    // the rules did something on this house, or the old comparison would have agreed by accident
    expect(first.trace.entries.some((e) => e.substage === 'DELIVERY_RULES')).toBe(true)
    const patched = { ...base, materials: base.materials.map((m, i) => (i === 0 ? { ...m, color: '#123456' } : m)) }
    expect(validateModel(patched).ok).toBe(true)
    const again = await runAnalysis({ kind: 'PACKAGE', pkg: first.pkg, graph: first.graph }, { ...options, patchedModel: { baseSha256: sha(serializeModel(base)), model: patched } })
    const corrections = again.trace.entries.find((e) => e.substage === 'CORRECTIONS')
    expect(corrections).toMatchObject({ status: 'PASSED', counts: { patched: 1 } })
    expect(serializeModel(again.reconstruction.model)).toBe(serializeModel(applyDeliveryRules(patched).model))
    expect(again.reconstruction.model.materials[0].color).toBe('#123456')
  })

  it('a patch made on another base is still refused, by name', async () => {
    const first = await runAnalysis({ kind: 'URL', url: publisher.pageUrl('larchfield-lf01') }, options)
    const again = await runAnalysis({ kind: 'PACKAGE', pkg: first.pkg, graph: first.graph }, { ...options, patchedModel: { baseSha256: 'f'.repeat(64), model: first.reconstruction.model } })
    expect(again.trace.entries.find((e) => e.substage === 'CORRECTIONS')).toMatchObject({ status: 'DEGRADED', reasonCode: 'PATCH_BASE_MISMATCH' })
  })
})
