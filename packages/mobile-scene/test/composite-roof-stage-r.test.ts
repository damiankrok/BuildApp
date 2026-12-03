/**
 * Stage R (OWNER on APK 1381, Bakopy G2E: "oba dachy powinny być połączone w jedno … proceduralnie generowane listewki
 * … gdy daję «zdejmij dach», nie znika cały dach"): the delivered model through the delivery rules is ONE composite roof
 * — the wing's planes run into the main roof along two valleys — compiled as one roof object with its module laid plane
 * by plane, and told to the viewer as one roof.
 */
import { describe, expect, it } from 'vitest'
import { applyDeliveryRules, compileBuilding, compilePlaneRoofAssembly, geometryClosureAudit } from '@buildapp/geometry'
import { validateModel, type RoofPlane } from '@buildapp/model'
import { buildMobileSceneBundle } from '../src/index.js'
import { sealedOwnerModel } from '../scripts/scenes.js'

const sealed = sealedOwnerModel('bakopy-g2e-v3610', 'b5de2fd46676af945314c9d3e9edc1758bd08a41d661526844d6071338801a20', 'owner-v3610')
const delivered = applyDeliveryRules(sealed)
const m = delivered.model
const scene = compileBuilding(m)
const roof = m.assemblies.find((a) => a.id === 'roof-main')

const inside = (q: { x: number; z: number }, poly: readonly { x: number; z: number }[]): boolean => {
  let hit = false
  for (let i = 0, j = poly.length - 1; i < poly.length; j = i, i += 1) {
    const [a, b] = [poly[i], poly[j]]
    if (a.z > q.z !== b.z > q.z && q.x < ((b.x - a.x) * (q.z - a.z)) / (b.z - a.z) + a.x) hit = !hit
  }
  return hit
}
const distTo = (q: { x: number; z: number }, poly: readonly { x: number; z: number }[]): number => {
  if (inside(q, poly)) return 0
  let d = Infinity
  for (let i = 0; i < poly.length; i += 1) {
    const [a, b] = [poly[i], poly[(i + 1) % poly.length]]
    const L2 = (b.x - a.x) ** 2 + (b.z - a.z) ** 2
    const t = Math.max(0, Math.min(1, ((q.x - a.x) * (b.x - a.x) + (q.z - a.z) * (b.z - a.z)) / L2))
    d = Math.min(d, Math.hypot(q.x - (a.x + t * (b.x - a.x)), q.z - (a.z + t * (b.z - a.z))))
  }
  return d
}

describe('stage R: Bakopy G2E delivered as one composite roof', () => {
  it('the delivery rules join the wing into the main roof: one ROOF of five planes, two valleys, the module carried over', () => {
    expect(delivered.record.roofJoins?.joined.map((j) => [j.roofId, j.wings])).toEqual([['roof-main', ['roof-attached-0']]])
    expect(validateModel(m).ok).toBe(true)
    expect(roof?.kind).toBe('ROOF')
    if (roof?.kind !== 'ROOF') return
    expect(roof.planeIds).toHaveLength(5)
    expect(m.roofEdges.filter((e) => e.kind === 'VALLEY' && roof.edgeIds.includes(e.id))).toHaveLength(2)
    expect(roof.module?.module).toBe('RAFTER_TILED')
    expect(roof.module?.valley).toBeDefined()
    // the rules are idempotent on the joined model
    expect(applyDeliveryRules(m).record.roofJoins).toBeUndefined()
  })

  it('compiles as ONE roof object: every plane a solid of its own, the module its own parts, nothing left as a loose plane', () => {
    const own = scene.meshes.filter((x) => x.objectId === 'roof-main')
    expect(new Set(own.map((x) => x.objectKind))).toEqual(new Set(['roof']))
    expect(own.filter((x) => x.part === 'ROOF_PLANE').map((x) => x.solidId).sort()).toEqual(roof?.kind === 'ROOF' ? [...roof.planeIds].sort() : [])
    expect(scene.meshes.some((x) => x.objectKind === 'roofPlane')).toBe(false)
    expect(new Set(own.map((x) => x.part))).toEqual(new Set(['ROOF_PLANE', 'ROOF_RAFTER', 'ROOF_BATTEN', 'ROOF_FLASHING']))
    expect(scene.diagnostics.filter((d) => d.severity === 'ERROR')).toEqual([])
    // the members are closed solids
    const key = (p: { x: number; y: number; z: number }) => `${p.x.toFixed(6)},${p.y.toFixed(6)},${p.z.toFixed(6)}`
    for (const part of own.filter((x) => x.part === 'ROOF_RAFTER' || x.part === 'ROOF_BATTEN')) {
      const edges = new Map<string, number>()
      for (const t of part.triangles) for (const [a, b] of [[t.a, t.b], [t.b, t.c], [t.c, t.a]] as const) { const s = [key(a), key(b)].sort().join('|'); edges.set(s, (edges.get(s) ?? 0) + 1) }
      expect([...edges.values()].every((n) => n === 2)).toBe(true)
    }
    // the closure audit finds nothing the sealed model did not
    const k = (f: { code: string; message: string }) => `${f.code} ${f.message.replace(/[0-9.]+/g, '#')}`
    const before = new Set(geometryClosureAudit(sealed, compileBuilding(sealed)).findings.map(k))
    expect(geometryClosureAudit(m, scene).findings.map(k).filter((x) => !before.has(x))).toEqual([])
  })

  it('lays the members plane by plane: jack rafters cut at the valleys, battens clipped to each plane, a sheet in each valley', () => {
    if (roof?.kind !== 'ROOF' || !roof.module) throw new Error('no module')
    const planes = m.roofPlanes.filter((p) => roof.planeIds.includes(p.id)) as RoofPlane[]
    const edges = m.roofEdges.filter((e) => roof.edgeIds.includes(e.id))
    const built = compilePlaneRoofAssembly({ planes, edges, module: roof.module, stacks: m.chimneys.map((c) => c.footprint) })
    // no member stands outside the roof's planes in plan (a rafter hangs a member's depth under its plane)
    for (const t of [...built.rafters, ...built.battens]) for (const p of [t.a, t.b, t.c]) expect(Math.min(...planes.map((pl) => distTo(p, pl.boundary)))).toBeLessThan(0.1)
    // the wing's planes carry rafters, and some are jacks: cut along a valley, their footprint is not a rectangle
    const wing = planes.filter((p) => p.id.startsWith('roof-attached-0'))
    const onWing = built.rafters.filter((t) => [t.a, t.b, t.c].every((p) => wing.some((pl) => distTo(p, pl.boundary) < 0.1) && !planes.filter((x) => !x.id.startsWith('roof-attached-0')).some((pl) => inside(p, pl.boundary))))
    expect(onWing.length).toBeGreaterThan(100)
    expect(built.count.rafters).toBeGreaterThan(40)
    expect(built.count.battens).toBeGreaterThan(60)
    // verges: the main gable's four and the wing's two; ridges: each side of three ridge edges
    expect(built.count.verges).toBe(6)
    expect(built.count.ridges).toBe(6)
    const noValley = compilePlaneRoofAssembly({ planes, edges, module: { ...roof.module, valley: undefined } })
    expect(built.flashing.length).toBeGreaterThan(noValley.flashing.length)
    // stacks: no rafter or batten crosses a chimney's footprint
    for (const c of m.chimneys) {
      const f = c.footprint
      const inStack = (p: { x: number; z: number }) => p.x > f.minX + 0.01 && p.x < f.maxX - 0.01 && p.z > f.minZ + 0.01 && p.z < f.maxZ - 0.01
      for (const t of [...built.rafters, ...built.battens]) expect([t.a, t.b, t.c].some(inStack)).toBe(false)
    }
  })

  it('is told to the viewer as one roof: kind roof, its planes, valleys and module as facts, no loose plane objects', () => {
    const b = buildMobileSceneBundle(m)
    const o = b.objects.find((x) => x.id === 'roof-main')
    expect(o?.kind).toBe('roof')
    expect(o?.kindLabel).toBe('Roof')
    expect(o?.parts).toEqual(['ROOF_BATTEN', 'ROOF_FLASHING', 'ROOF_PLANE', 'ROOF_RAFTER'])
    expect(o?.facts.find((f) => f.label === 'Valleys')?.value).toBe('2')
    expect(o?.facts.find((f) => f.label === 'Planes')?.value).toBe('5')
    expect(b.objects.some((x) => x.kind === 'roofPlane')).toBe(false)
    expect(b.scene.meshes.filter((x) => x.objectId === 'roof-main' && x.part === 'ROOF_PLANE').every((x) => x.semanticGroup === 'ROOF_MAIN')).toBe(true)
  })
})
