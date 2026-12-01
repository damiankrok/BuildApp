/**
 * MARCOWKI-AUDIT (2026-12-01): the Marcówki showcase with the 1:1 audit's corrections as accepted owner decisions.
 * The v35414 geometry stands (walls, openings, rooms, roof planes and every id); only what the audit names changed,
 * and every change carries the source picture and box it was read from (stage-reports/MARCOWKI_AUDIT_1TO1.md).
 */
import { describe, expect, it } from 'vitest'
import { compileBuilding } from '../../geometry/src/index.js'
import { usableGeometryFingerprint } from '../../analysis-service/src/appearance/index.js'
import { serializeModel } from '../../model/src/index.js'
import { sealedOwnerModel } from '../scripts/scenes.js'
import { deriveV35422 } from '../../../research/source-to-model/marcowki-audit/derive-v35422.js'

const V35414 = 'a66428c88135d1ad2d30678943acd0ea4746d4d2977b96a9b37d16f48759a0f5'
const V35422 = '230f8560a8ae2251505b94b54175f20ce33105e93a1ce57faba0008ac25f6c97'

describe('Marcówki v3.54.22 (the 1:1 audit)', () => {
  const before = sealedOwnerModel('marcowki-c-v35414', V35414, 'owner-v35414')
  const after = sealedOwnerModel('marcowki-c-v35422', V35422, 'owner-v35422')

  it('is the derivation, replayed: the sealed bytes are what the script writes', () => {
    expect(serializeModel(deriveV35422())).toBe(serializeModel(after))
  })

  it('keeps the geometry and every id of v3.54.14', () => {
    // With the audited records put back as they were, the usable geometry is v3.54.14's to the byte: nothing else moved.
    const restored = structuredClone(after)
    expect(after.id).toBe(before.id)
    restored.evidenceSources = before.evidenceSources
    restored.roofs = before.roofs
    restored.doors = before.doors
    restored.terraces = before.terraces
    expect(usableGeometryFingerprint(restored)).toBe(usableGeometryFingerprint(before))
    expect(usableGeometryFingerprint(after)).not.toBe(usableGeometryFingerprint(before))
    for (const k of ['walls', 'openings', 'rooms', 'windows', 'slabs', 'stairs', 'chimneys', 'roofOpenings', 'rooflights', 'balconies', 'railings', 'surfaceRegions'] as const) {
      expect((after[k] as Array<{ id: string }>).map((x) => x.id)).toEqual((before[k] as Array<{ id: string }>).map((x) => x.id))
    }
    expect(JSON.stringify(after.walls)).toBe(JSON.stringify(before.walls))
    expect(JSON.stringify(after.openings)).toBe(JSON.stringify(before.openings))
  })

  it('changes only what the audit names, each with its source', () => {
    const roof = after.roofs.find((r) => r.id === 'roof-main')!
    expect(roof.edgeMembers?.verge?.cap).toEqual({ thickness: 0.05 })
    expect(roof.evidence?.properties?.['edgeMembers.verge.cap']).toBe('SOURCE_DERIVED')
    const colour = (id: string) => after.materials.find((m) => m.id === id)
    expect(colour('mat-roof')?.color).toBe('#5a6069')
    expect(colour('mat-timber')?.color).toBe('#ad8d70')
    expect(colour('mat-chimney')?.color).toBe('#666b70')
    for (const id of ['mat-roof', 'mat-timber', 'mat-chimney', 'mat-door-dark', 'mat-deck']) expect(colour(id)?.note).toMatch(/box|SOURCE_DERIVED|VISUAL_INFERRED/)
    const front = after.doors.find((d) => d.id === 'opening-0-front-0-1-leaf')!
    expect(front.assembly?.panels.map((p) => p.kind)).toEqual(['LEAF', 'GLAZED'])
    expect(front.assembly?.panels[0]).toMatchObject({ glazing: 'NONE' })
    expect(front.materialId).toBe('mat-door-dark')
    const rear = after.doors.find((d) => d.id === 'opening-0-rear-10-0-leaf')!
    expect(rear.assembly?.panels[0]).toMatchObject({ kind: 'LEAF', glazing: 'FULL' })
    expect(after.terraces.find((t) => t.id === 'terrace-rear-66')).toMatchObject({ surface: 'DECK', materialId: 'mat-deck' })
    // nothing else among the doors and terraces moved
    const others = (m: typeof after) => JSON.stringify({ d: m.doors.filter((d) => !['opening-0-front-0-1-leaf', 'opening-0-rear-10-0-leaf'].includes(d.id)), t: m.terraces.filter((t) => t.id !== 'terrace-rear-66') })
    expect(others(after)).toBe(others(before))
  })

  it('compiles the covering over both gable frames, as the side elevations draw it', () => {
    const scene = compileBuilding(after)
    const caps = scene.meshes.filter((m) => m.objectId === 'roof-main' && m.part === 'ROOF' && m.solidId !== m.objectId)
    expect(caps.map((m) => m.solidId).sort()).toEqual(['roof-main:verge-cap-max-z', 'roof-main:verge-cap-min-z'])
    expect(caps.every((m) => m.materialId === 'mat-roof')).toBe(true)
    expect(scene.diagnostics.filter((d) => d.severity === 'ERROR')).toEqual(compileBuilding(before).diagnostics.filter((d) => d.severity === 'ERROR'))
  })
})
