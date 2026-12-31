/** 1436: whatever a finger that paints is on, one whole surface is in hand, the line runs round all of it and that is what is painted. */
import { mkdtempSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { facing, IN_PLANE_M, PAINTED_PARTS, type Triangle } from '@buildapp/geometry'
import { afterAll, describe, expect, it } from 'vitest'
import { edgeOf, facadeOf, lightScene, slopeEdges } from '../src/facades.js'
import { faceOf, outlineOf } from '../src/faces.js'
import { HouseEditorEngine, type Edit, type EditSheet, type Vec3 } from '../src/index.js'
import { loopArea, outerEdges } from '../src/outline.js'
import { coveringOf } from '../src/roofs.js'
import { HOUSES } from './support/houses.js'

const root = mkdtempSync(join(tmpdir(), 'surfaces-'))
afterAll(() => rmSync(root, { recursive: true, force: true }))
let n = 0
type House = (typeof HOUSES)[number]
/** How far a loop looks along [n], by its own sense, in the model's frame. */
const turned = (l: readonly Vec3[], n: Vec3): number => l.reduce((s, p, i) => { const q = l[(i + 1) % l.length]; return s + (p.y * q.z - p.z * q.y) * n.x + (p.z * q.x - p.x * q.z) * n.y + (p.x * q.y - p.y * q.x) * n.z }, 0)
function opened(h: House) {
  const engine = new HouseEditorEngine('test')
  engine.handle({ id: 1, op: 'OPEN', model: h.path, work: join(root, `w${n++}`) })
  return {
    touch: (target: string, at: Vec3): EditSheet | null => { const r = engine.handle({ id: 2, op: 'INSPECT', target, at, paint: true }); return r.ok && 'sheet' in r ? r.sheet : null },
    edit: (edit: Edit): void => { const r = engine.handle({ id: 3, op: 'APPLY', edit }); if (!r.ok) throw new Error(JSON.stringify(r)) },
    get model() { return engine.model },
  }
}
const areaOf = (t: Triangle): number => {
  const [ux, uy, uz, vx, vy, vz] = [t.b.x - t.a.x, t.b.y - t.a.y, t.b.z - t.a.z, t.c.x - t.a.x, t.c.y - t.a.y, t.c.z - t.a.z]
  return Math.hypot(uy * vz - uz * vy, uz * vx - ux * vz, ux * vy - uy * vx) / 2
}
const middle = (t: Triangle): Vec3 => ({ x: (t.a.x + t.b.x + t.c.x) / 3, y: (t.a.y + t.b.y + t.c.y) / 3, z: (t.a.z + t.b.z + t.c.z) / 3 })
/** Whether the open sky is seen from [p], a little before the face that looks [n]: nothing stands in the way. */
function seenFrom(solid: Float64Array, p: Vec3, n: Vec3): boolean {
  const o = [p.x + n.x * 0.02, p.y + n.y * 0.02, p.z + n.z * 0.02]
  const d = [n.x + 0.13, n.y + 0.21, n.z + 0.09]
  for (let i = 0; i < solid.length; i += 9) {
    const [e1, e2, s] = [0, 1, 2].reduce((v, k) => { v[0].push(solid[i + 3 + k] - solid[i + k]); v[1].push(solid[i + 6 + k] - solid[i + k]); v[2].push(o[k] - solid[i + k]); return v }, [[], [], []] as number[][])
    const cross = (a: number[], b: number[]) => [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]]
    const dot = (a: number[], b: number[]) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2]
    const h = cross(d, e2)
    const det = dot(e1, h)
    if (Math.abs(det) < 1e-12) continue
    const u = dot(s, h) / det
    const q = cross(s, e1)
    const v = dot(d, q) / det
    if (u >= 0 && v >= 0 && u + v <= 1 && dot(e2, q) / det > 0.01) return false
  }
  return true
}
const demo = HOUSES.find((h) => h.key.startsWith('marcowki'))!
const flat = demo.model.roofs.find((r) => r.kind === 'FLAT')!.id

describe('a surface under a finger', () => {
  it('joins what touches and leaves joints out of the line', () => {
    const square = (a: number, b: number, w: number, h: number) => [[{ a, b }, { a: a + w, b }, { a: a + w, b: b + h }], [{ a, b }, { a: a + w, b: b + h }, { a, b: b + h }]]
    const one = outerEdges([...square(0, 0, 2, 1), ...square(2.03, 0, 1, 1), ...square(0, 1, 1, 1), ...square(0.5, 0.5, 1, 1)])
    expect(one).toHaveLength(1)
    expect(loopArea(one[0])).toBeCloseTo(3.03 + 1 + 0.25, 1)
    expect(outerEdges([...square(0, 0, 1, 1), ...square(1.5, 0, 1, 1)])).toHaveLength(2)
    // a hole is no edge of it
    expect(outerEdges([...square(0, 0, 3, 1), ...square(0, 2, 3, 1), ...square(0, 1, 1, 1), ...square(2, 1, 1, 1)])).toHaveLength(1)
  })

  it('is the pillar, the thick band and the front of the balcony at once, whichever of them is touched', () => {
    const h = opened(demo)
    const pillar = demo.model.balconies.map((b) => b.id).flatMap((id) => demo.model.walls.flatMap((w) => (['START', 'END', 'OUTER', 'INNER'] as const).map((s) => facadeOf(demo.model, w.id, s)).filter((f) => f?.pieces.some((p) => p.id === id) && f.pieces.some((p) => p.id === `${flat}:beam`))))[0]!
    expect(pillar.pieces.length).toBeGreaterThanOrEqual(3)
    const sheets = pillar.pieces.map((p) => {
      const t = p.faces.reduce((a, b) => (Math.abs(loopArea(b)) > Math.abs(loopArea(a)) ? b : a))
      return h.touch(p.id, pillar.plane.point({ a: (t[0].a + t[1].a + t[2].a) / 3, b: (t[0].b + t[1].b + t[2].b) / 3 }))!
    })
    for (const s of sheets) expect(s).toEqual(sheets[0])
    expect(sheets[0].outline).toHaveLength(1)
    const scope = sheets[0].params.find((p) => p.key === 'scope')!.value as string
    h.edit({ type: 'SET', target: sheets[0].target, values: { finish: 'STONE', colour: '#445566', scope } })
    const stone = h.model.materials.find((m) => m.color === '#445566')!.id
    for (const p of pillar.pieces) expect([...lightScene(h.model).meshes].some((m) => m.objectId === p.id && m.materialId === stone), p.id).toBe(true)
  })

  it('is told the way the outline of a side of the house has always been', () => {
    const wall = demo.model.walls.find((w) => faceOf(demo.model, w.id))!
    const f = facadeOf(demo.model, wall.id, 'OUTER')!
    const n = { x: f.plane.way.x, y: 0, z: f.plane.way.z }
    expect(Math.sign(turned(edgeOf(f)[0], n))).toBe(Math.sign(turned(outlineOf(demo.model, faceOf(demo.model, wall.id)!), n)))
  })

  it('stays one when the flat roof is painted as the beam before it is, and the roof is its top', () => {
    const h = opened(demo)
    const top = lightScene(h.model).meshes.filter((m) => m.objectId === flat && m.part === 'ROOF').flatMap((m) => m.triangles).filter((t) => facing(t).y > 0.9).reduce((a, b) => (areaOf(b) > areaOf(a) ? b : a))
    const s = h.touch(flat, middle(top))!
    expect(s).toMatchObject({ kind: 'ROOF', target: flat })
    expect(s.params.find((p) => p.key === 'finish')).toMatchObject({ options: ['MEMBRANE', 'STANDING_SEAM', 'METAL'] })
    expect(s.outline).toHaveLength(1)
    for (const p of s.outline![0]) expect(p.y).toBeCloseTo(top.a.y, 2)
    const bands = () => lightScene(h.model).meshes.filter((m) => m.objectId === `${flat}:beam`)
    const wearing = (): string[] => bands().map((m) => { const x = h.model.materials.find((k) => k.id === m.materialId)!; return `${x.color} ${m.triangles.length}` }).sort()
    const [was, facades] = [wearing(), h.model.walls.flatMap((w) => (['START', 'END', 'OUTER'] as const).map((k) => facadeOf(h.model, w.id, k)?.pieces.map((p) => p.id).sort().join() ?? ''))]
    const band = h.model.materials.find((m) => m.id === bands()[0].materialId)!
    h.edit({ type: 'SET', target: flat, values: { colour: band.color, finish: 'MEMBRANE' } })
    expect(wearing()).toEqual(was)
    expect(h.model.walls.flatMap((w) => (['START', 'END', 'OUTER'] as const).map((k) => facadeOf(h.model, w.id, k)?.pieces.map((p) => p.id).sort().join() ?? ''))).toEqual(facades)
  })

  it.each(HOUSES.map((x) => [x.key, x] as const))('%s: every wall, band, dormer and slope that is seen has its line, and the line holds the finger', (_, house) => {
    const h = opened(house)
    const m = house.model
    const bad: string[] = []
    const solid = Float64Array.from(lightScene(m).meshes.filter((x) => !/HANDLE|ROOM/.test(x.part)).flatMap((x) => x.triangles.flatMap((t) => [t.a, t.b, t.c].flatMap((p) => [p.x, p.y, p.z]))))
    for (const mesh of lightScene(m).meshes) {
      const outside = PAINTED_PARTS.has(mesh.part) && m.walls.find((w) => w.id === mesh.objectId)?.kind === 'EXTERIOR'
      const roof = mesh.part === 'ROOF' || mesh.part === 'ROOF_PLANE'
      if (!outside && !roof) continue
      const t = mesh.triangles.filter((x) => areaOf(x) > 0.3 && (roof ? facing(x).y > 0.2 : Math.abs(facing(x).y) < 0.05)).sort((a, b) => areaOf(b) - areaOf(a)).slice(0, 6).find((x) => seenFrom(solid, middle(x), facing(x)))
      if (!t) continue
      const at = middle(t)
      const s = h.touch(mesh.objectId, at)
      if (!s?.outline?.length) { bad.push(`${mesh.part} ${mesh.objectId}: no line`); continue }
      if (!s.params.some((p) => p.key === 'colour')) bad.push(`${mesh.objectId}: no colour`)
      const n = facing(t)
      const off = (p: Vec3): number => Math.abs((p.x - at.x) * n.x + (p.y - at.y) * n.y + (p.z - at.z) * n.z)
      // the viewer draws a line that is turned to it: told the wrong way round it would be the far slope's
      const mine = s.outline.find((l) => l.every((p) => off(p) < IN_PLANE_M * 2))
      if (mine && turned(mine, n) > 0) bad.push(`${mesh.objectId}: the line looks the wrong way`)
      if (!s.outline.some((l) => l.every((p) => off(p) < IN_PLANE_M * 2))) bad.push(`${mesh.objectId}: the line is in another plane`)
    }
    expect(bad).toEqual([])
    // the line holds what is painted, and nothing beside it
    for (const w of m.walls) {
      const f = w.kind === 'EXTERIOR' ? facadeOf(m, w.id, 'OUTER') : null
      if (!f) continue
      const line = edgeOf(f).reduce((s, l) => s + Math.abs(loopArea(l.map(f.plane.at))), 0)
      const holes = m.openings.filter((o) => f.pieces.some((p) => p.id === o.wallId)).reduce((s, o) => s + o.width * o.height, 0)
      const own = f.pieces.reduce((s, p) => s + p.area, 0)
      expect(line, w.id).toBeGreaterThan(own * 0.97 - 0.05)
      expect(line, w.id).toBeLessThan(own + holes * 1.1 + 0.6)
    }
    for (const id of [...m.roofs.map((r) => r.id), ...m.roofPlanes.map((p) => p.id)]) for (const l of slopeEdges(m, coveringOf(m, id))) expect(l.length).toBeLessThan(14)
  })
})
