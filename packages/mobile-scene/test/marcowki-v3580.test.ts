/**
 * v3.58.0: the OWNER's points on APK 1375 that are the model's — a finish in line with the balcony over it and with
 * the window beside it, a relation the remote reader can STATE and the rules then hold, finish skins with no slit of
 * the wall's own colour at their ends, and handles whose levers are pieces of their own that turn before the leaf or
 * the sash opens. General rules and compiler output; nothing names this house.
 */
import { describe, expect, it } from 'vitest'
import { COPING_OVERHANG_M } from '../../model/src/index.js'
import { FINISH_ALIGN_M, FINISH_ALIGN_STATED_M, FINISH_EDGE_PROPERTY, SURFACE_REGION_OFFSET, SURFACE_REGION_SKIN, applyDeliveryRules, compileBuilding, geometryClosureAudit, tidyFinishRegions } from '../../geometry/src/index.js'
import { serializeModel, validateModel } from '../../model/src/index.js'
import { SCENES } from '../scripts/scenes.js'

const model = SCENES.find((s) => s.key === 'marcowki-c-v35501')?.build() as ReturnType<typeof applyDeliveryRules>['model']
const scene = compileBuilding(model)
const region = (id: string) => model.surfaceRegions.find((r) => r.id === id)
const corners = (id: string) => (region(id)?.outline ?? []).map((p) => [p.a, p.b])

describe('a finish follows the lines of what stands on its face', () => {
  const balcony = model.balconies.find((b) => b.id === 'balcony-front-1')
  const end = balcony?.footprint.minX ?? Number.NaN

  it("ends where the balcony over it ends: one plumb edge, no notch under the slab's corner", () => {
    const dark = corners('appearance-front-ring-main-0-w0-dark-render-0')
    const timber = corners('appearance-front-ring-main-0-w0-timber-0')
    expect(dark).toHaveLength(4)
    expect(timber).toHaveLength(4)
    expect(Math.min(...dark.map((p) => p[0]))).toBeCloseTo(end, 6)
    expect(Math.max(...timber.map((p) => p[0]))).toBeCloseTo(end, 6)
    // every edge plumb or level
    for (const ring of [dark, timber]) for (let i = 0; i < ring.length; i++) {
      const p = ring[i]
      const q = ring[(i + 1) % ring.length]
      expect(p[0] === q[0] || p[1] === q[1]).toBe(true)
    }
  })

  it('stops at the head of the window it runs beside or over', () => {
    const east = model.openings.find((o) => o.id === 'opening-0-east-1-0')
    const west = model.openings.find((o) => o.id === 'opening-0-west-3-0')
    expect(region('appearance-east-ring-main-0-w1-0-dark-render-0')?.outline?.some((p) => p.b === (east?.sill ?? 0) + (east?.height ?? 0))).toBe(true)
    expect(region('appearance-west-ring-main-0-w3-dark-render-0')?.rect.b1).toBe((west?.sill ?? 0) + (west?.height ?? 0))
  })

  it('is settled: the rules applied again change nothing', () => {
    expect(serializeModel(applyDeliveryRules(model).model)).toBe(serializeModel(model))
  })

  it('a STATED relation is held from further away than a guessed one', () => {
    const off = end - 0.4
    expect(0.4).toBeGreaterThan(FINISH_ALIGN_M)
    expect(0.4).toBeLessThan(FINISH_ALIGN_STATED_M)
    const moved = {
      ...model,
      surfaceRegions: model.surfaceRegions.map((r) => {
        if (r.id === 'appearance-front-ring-main-0-w0-dark-render-0') return { ...r, rect: { ...r.rect, a0: off }, outline: r.outline?.map((p) => (Math.abs(p.a - end) < 1e-6 ? { ...p, a: off } : p)) }
        if (r.id === 'appearance-front-ring-main-0-w0-timber-0') return { ...r, rect: { ...r.rect, a1: off }, outline: r.outline?.map((p) => (Math.abs(p.a - end) < 1e-6 ? { ...p, a: off } : p)) }
        return r
      }),
    }
    expect(validateModel(moved).ok).toBe(true)
    // guessed: 0.4 m off the balcony's end is not its end
    expect(tidyFinishRegions(moved).model.surfaceRegions.find((r) => r.id === 'appearance-front-ring-main-0-w0-dark-render-0')?.rect.a0).toBeCloseTo(off, 6)
    // stated: the dark finish follows the balcony — and the timber beside it keeps sharing the edge
    const stated = { ...moved, constraints: [...moved.constraints, { id: 'align-test', kind: 'ALIGN' as const, targetIds: ['appearance-front-ring-main-0-w0-dark-render-0', 'balcony-front-1'], property: FINISH_EDGE_PROPERTY }] }
    expect(validateModel(stated).ok).toBe(true)
    const held = tidyFinishRegions(stated).model
    expect(held.surfaceRegions.find((r) => r.id === 'appearance-front-ring-main-0-w0-dark-render-0')?.rect.a0).toBeCloseTo(end, 6)
    expect(held.surfaceRegions.find((r) => r.id === 'appearance-front-ring-main-0-w0-timber-0')?.rect.a1).toBeCloseTo(end, 6)
  })
})

describe('a finish skin is seated in the wall it clads', () => {
  it('every region of the delivered model is seated', () => {
    expect(model.surfaceRegions.length).toBeGreaterThan(5)
    expect(model.surfaceRegions.every((r) => r.seated === true)).toBe(true)
  })

  it("is a part of the wall's own face (1439); unseated, it stands clear of it, as before", () => {
    // the front wall's outer face is the plane z = its start's z, the house in front of it at smaller z
    const wall = model.walls.find((w) => w.id === 'ring-main-0-w0')
    const face = wall?.start.z ?? Number.NaN
    const zs = (s: ReturnType<typeof compileBuilding>) => s.meshes.filter((m) => m.objectId === 'appearance-front-ring-main-0-w0-dark-render-0' && !m.solidId.includes(':reveal:')).flatMap((m) => m.triangles.flatMap((t) => [t.a.z, t.b.z, t.c.z]))
    expect(zs(scene)).toEqual([])
    const own = scene.meshes.filter((m) => m.surfaceRegionId === 'appearance-front-ring-main-0-w0-dark-render-0')
    const region = model.surfaceRegions.find((r) => r.id === 'appearance-front-ring-main-0-w0-dark-render-0')
    expect(own.length).toBeGreaterThan(0)
    for (const m of own) expect([m.objectId, m.part, m.solidId, m.materialId]).toEqual(['ring-main-0-w0', 'WALL', 'ring-main-0-w0', region?.materialId])
    for (const p of own.flatMap((m) => m.triangles.flatMap((t) => [t.a, t.b, t.c]))) expect(p.z).toBeCloseTo(face, 6)
    const clear = zs(compileBuilding({ ...model, surfaceRegions: model.surfaceRegions.map(({ seated: _s, ...r }) => r) }))
    expect(Math.min(...clear)).toBeCloseTo(face - (SURFACE_REGION_OFFSET + SURFACE_REGION_SKIN), 6)
    expect(Math.max(...clear)).toBeCloseTo(face - SURFACE_REGION_OFFSET, 6)
  })
})

describe("a handle's lever is a piece of its own", () => {
  type V = { x: number; y: number; z: number }
  const turn = (p: V, o: V, a: V, deg: number): V => {
    const t = (deg * Math.PI) / 180
    const v = { x: p.x - o.x, y: p.y - o.y, z: p.z - o.z }
    const c = Math.cos(t)
    const s = Math.sin(t)
    const d = a.x * v.x + a.y * v.y + a.z * v.z
    const cr = { x: a.y * v.z - a.z * v.y, y: a.z * v.x - a.x * v.z, z: a.x * v.y - a.y * v.x }
    return { x: o.x + v.x * c + cr.x * s + a.x * d * (1 - c), y: o.y + v.y * c + cr.y * s + a.y * d * (1 - c), z: o.z + v.z * c + cr.z * s + a.z * d * (1 - c) }
  }
  const levers = scene.meshes.filter((m) => m.motion?.lever)

  it("a door's lever is pressed down about its spindle and let go", () => {
    const door = levers.filter((m) => m.part === 'DOOR_HANDLE')
    expect(door.length).toBeGreaterThan(0)
    for (const m of door) {
      const l = m.motion?.lever
      if (!l) throw new Error('no lever')
      expect(l.returns).toBe(true)
      expect(Math.abs(l.degrees)).toBe(32)
      expect(Math.abs(l.axis.y)).toBeLessThan(1e-9)
      // its far end goes down
      const points = m.triangles.flatMap((t) => [t.a, t.b, t.c])
      const far = points.reduce((best, p) => (Math.hypot(p.x - l.origin.x, p.z - l.origin.z) > Math.hypot(best.x - l.origin.x, best.z - l.origin.z) ? p : best))
      expect(turn(far, l.origin, l.axis, l.degrees).y).toBeLessThan(far.y - 0.03)
      // it rides the leaf: the same group, the same swing
      expect(m.motion?.rotate).toBeDefined()
      expect(scene.meshes.some((q) => q.objectId === m.objectId && q.part === 'DOOR_LEAF' && q.motion?.group === m.motion?.group)).toBe(true)
    }
  })

  it("a window's handle turns a quarter about its stem and stays turned", () => {
    const window = levers.filter((m) => m.part === 'WINDOW_HANDLE')
    expect(window.length).toBeGreaterThanOrEqual(3)
    for (const m of window) {
      const l = m.motion?.lever
      if (!l) throw new Error('no lever')
      expect(l.returns).toBeUndefined()
      expect(Math.abs(l.degrees)).toBe(90)
      expect(Math.hypot(l.axis.x, l.axis.y, l.axis.z)).toBeCloseTo(1, 9)
    }
    // a sliding door's grip is no lever, and a fixed handle plate stays a piece of the sash
    expect(scene.meshes.some((m) => m.part === 'WINDOW_HANDLE' && m.motion && !m.motion.lever)).toBe(true)
  })
})

describe("v3.59.0: a flat roof's parapet ends in a sheet-metal coping, and the render under it meets the balcony's in one line", () => {
  const copings = model.linearSolids.filter((x) => x.role === 'COPING')
  const balcony = model.balconies.find((b) => b.id === 'balcony-front-1')
  const line = (model.levels.find((l) => l.id === balcony?.levelId)?.elevation ?? Number.NaN) + (balcony?.topOffset ?? Number.NaN)

  it('lays a cap over the parapet and a skirt round its outside, from the balcony\'s top up, in the roof\'s metal', () => {
    const roof = model.roofs.find((r) => r.id === 'roof-attached-0')
    const caps = copings.filter((c) => c.id.includes(':coping-cap-'))
    const skirts = copings.filter((c) => c.id.includes(':coping-skirt-'))
    expect(caps.length).toBeGreaterThanOrEqual(3)
    // the outside of this parapet: its front, its far side and its rear — not the side against the house
    expect(skirts).toHaveLength(3)
    // the band before the roof is a beam of its own (1439) and wears its own metal; the rest is the roof's
    expect([...new Set(copings.map((c) => c.hostId))].sort()).toEqual(['roof-attached-0', 'roof-attached-0:beam'])
    for (const c of copings) expect(c.materialId).toBe(roof?.materialId)
    // a skirt hangs from over the parapet's top down to the balcony's line, not to the default height
    for (const c of skirts) expect(c.start.y - c.width / 2).toBeCloseTo(line, 5)
    // none along the side where the roof meets the house
    const partyX = roof?.footprint.minX ?? Number.NaN
    expect(skirts.some((c) => c.start.x === c.end.x && Math.abs(c.start.x - partyX) < 0.2)).toBe(false)
  })

  it('lies against the parapet, never in it: the band where it was, the skirt proud of it, nothing new for the closure audit', () => {
    const band = scene.meshes.filter((x) => x.solidId === 'roof-attached-0:beam').flatMap((x) => x.triangles.flatMap((t) => [t.a, t.b, t.c]))
    const slab = scene.meshes.filter((x) => x.objectId === 'balcony-front-1').flatMap((x) => x.triangles.flatMap((t) => [t.a, t.b, t.c]))
    // the render below the coping is in the balcony's own plane and starts on the balcony's own underside
    expect(Math.min(...band.map((p) => p.z))).toBeCloseTo(Math.min(...slab.map((p) => p.z)), 5)
    expect(Math.min(...band.map((p) => p.y))).toBeCloseTo(Math.min(...slab.map((p) => p.y)), 6)
    const metal = scene.meshes.filter((x) => copings.some((c) => c.id === x.objectId)).flatMap((x) => x.triangles.flatMap((t) => [t.a, t.b, t.c]))
    expect(Math.min(...metal.map((p) => p.z))).toBeCloseTo(Math.min(...band.map((p) => p.z)) - COPING_OVERHANG_M, 5)
    expect(Math.min(...metal.map((p) => p.y))).toBeCloseTo(line, 5)
    const key = (f: { code: string; message: string }): string => `${f.code} ${f.message.replace(/[0-9.]+/g, '#')}`
    const bare = { ...model, linearSolids: model.linearSolids.filter((x) => x.role !== 'COPING') }
    const before = new Set(geometryClosureAudit(bare, compileBuilding(bare)).findings.map(key))
    expect(geometryClosureAudit(model, scene).findings.map(key).filter((k) => !before.has(k))).toEqual([])
  })

  it('is settled: the rules applied again add no second coping', () => {
    expect(applyDeliveryRules(model).model.linearSolids.filter((x) => x.role === 'COPING')).toHaveLength(copings.length)
  })
})
