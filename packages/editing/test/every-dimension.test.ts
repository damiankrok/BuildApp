/** What the panel can be told can be taken hold of too: every size has its handle, and every thing one along each of its lines. */
import { describe, expect, it } from 'vitest'
import { compileBuilding } from '@buildapp/geometry'
import { linearSolidCorners, linearSolidCutIssue, type CanonicalBuildingModel } from '@buildapp/model'
import { editorOf, performEdit } from '../src/perform.js'
import type { Edit, EditSheet } from '../src/protocol.js'
import { HOUSES } from './support/houses.js'

const house = HOUSES.find((h) => h.key === 'dom-w-mystkowie')!.model
const done = (m: CanonicalBuildingModel, e: Edit, n = 1): CanonicalBuildingModel => {
  const r = performEdit(m, e, n)
  if (!r.ok) throw new Error(JSON.stringify(r.refusal))
  return r.model
}
const sheet = (m: CanonicalBuildingModel, id: string): EditSheet => editorOf(m, id)!.sheet(m, id)!

/** The handles that change a size from one side, where none changes it from both. */
const SIDES: Record<string, RegExp> = {
  length: /^(length|offsetStart|offsetEnd|edgeM.*)$/,
  width: /^(width|offsetStart|offsetEnd|edgeM..X)$/,
  depth: /^(depth|edgeM..Z)$/,
  height: /^(height|offsetTop|offsetBottom)$/,
}
const taken = (s: EditSheet): string[] => s.handles.flatMap((h) => h.axes.filter((a) => a.perMetre !== 0).map((a) => a.param))
const loose = (s: EditSheet): string[] => s.params.filter((p) => p.group === 'SIZE' && p.type === 'LENGTH' && (p.max ?? 0) - (p.min ?? 0) > 0.005 && !taken(s).some((k) => (SIDES[p.key] ?? new RegExp(`^${p.key}$`)).test(k))).map((p) => p.key)
/** Its lines: across, along and up. */
const lines = (s: EditSheet): number => {
  const seen: Array<{ x: number; y: number; z: number }> = []
  for (const h of s.handles) if (h.shape !== 'TURN') for (const { axis: a, perMetre } of h.axes) if (perMetre !== 0 && !seen.some((b) => Math.abs(a.x * b.x + a.y * b.y + a.z * b.z) > 0.75)) seen.push(a)
  return seen.length
}
/** In a wall, in a roof, under a storey, held between two others: what has no third way of its own, or none at all. */
const FEWER: Record<string, number> = { WINDOW: 2, DOOR: 2, GARAGE_DOOR: 2, PASSAGE: 2, ROOFLIGHT: 2, SURFACE_REGION: 2, ROOM: 2, STAIR: 2, LEVEL: 1, SLAB: 0, RAILING: 2, ROOF: 1, BALCONY: 2, PARTITION: 2 }

describe('every dimension', () => {
  it('has a handle on the house, whatever the thing is', () => {
    const left: string[] = []
    const ids = Object.values(house as unknown as Record<string, unknown>).flatMap((l) => (Array.isArray(l) ? (l as Array<{ id?: unknown }>).flatMap((o) => (typeof o?.id === 'string' ? [o.id] : [])) : []))
    const frames = house.wallPanels.filter((p) => p.role === 'GABLE_FRAME').flatMap((p) => [`leg:start:${p.id}`, `leg:end:${p.id}`])
    const known = new Map<string, number>()
    for (const id of [...new Set([...ids, ...frames])]) {
      const s = editorOf(house, id)?.sheet(house, id)
      if (!s || (known.get(s.kind) ?? 0) >= 4) continue
      known.set(s.kind, (known.get(s.kind) ?? 0) + 1)
      const bare = loose(s)
      if (bare.length > 0) left.push(`${s.kind} ${id}: ${bare.join(' ')}`)
      if (lines(s) < (FEWER[s.kind] ?? 3)) left.push(`${s.kind} ${id}: ${lines(s)} lines`)
    }
    expect(left).toEqual([])
  }, 115_000)

  it('of a beam that stands aslant too, each side by itself', () => {
    const like = house.linearSolids.find((s) => s.id === 'roof-attached-0:beam')!
    const id = 'a-beam'
    const made: CanonicalBuildingModel = { ...house, linearSolids: [...house.linearSolids, { id, levelId: like.levelId, evidence: like.evidence, ...(like.materialId ? { materialId: like.materialId } : {}), start: { x: 3, y: 3, z: -5 }, end: { x: 5, y: 3, z: -5 }, width: 0.3, depth: 0.12 } as CanonicalBuildingModel['linearSolids'][number]] }
    const turned = done(made, { type: 'SET', target: id, values: { rotation: 30 } }, 2)
    for (const m of [made, turned]) {
      const s = sheet(m, id)
      expect(loose(s)).toEqual([])
      const was = m.linearSolids.find((x) => x.id === id)!
      const up = done(m, { type: 'SET', target: id, values: { offsetTop: 0.1 } }, 3).linearSolids.find((x) => x.id === id)!
      expect(up.width).toBeCloseTo(was.width + 0.1, 6)
      expect(up.start.y - up.width / 2).toBeCloseTo(was.start.y - was.width / 2, 6)
      for (const h of s.handles.filter((x) => x.shape === 'SIDE' && x.axes[0].axis.y === 0)) {
        const a = h.axes[0]
        const now = s.params.find((p) => p.key === a.param)!.value as number
        const next = done(m, { type: 'SET', target: id, values: { [a.param]: now + 0.1 } }, 3)
        const at = sheet(next, id).handles.find((x) => x.key === h.key)!.at
        // the side taken hold of comes out by as much, and by nothing else
        expect(at.x - h.at.x).toBeCloseTo(a.axis.x * 0.1, 3)
        expect(at.z - h.at.z).toBeCloseTo(a.axis.z * 0.1, 3)
      }
    }
  }, 60_000)
})

/** What carries a thing along a line; any other handle belongs to the side it stands in. */
const CARRIES = new Set(['offset', 'sill', 'push', 'x', 'z', 'elevation', 'slide', 'across', 'eaveHeight'])

describe('every flat side', () => {
  it('of what stands out of the house is pulled by a handle in it, or carries the thing', () => {
    const sides = new Map<string, { id: string; n: [number, number, number]; off: number; area: number }>()
    for (const mesh of compileBuilding(house, { valid: true }).meshes) for (const { a, b, c } of mesh.triangles) {
      const [u, w] = [{ x: b.x - a.x, y: b.y - a.y, z: b.z - a.z }, { x: c.x - a.x, y: c.y - a.y, z: c.z - a.z }]
      const k = [u.y * w.z - u.z * w.y, u.z * w.x - u.x * w.z, u.x * w.y - u.y * w.x]
      const l = Math.hypot(...k)
      if (l < 1e-6) continue
      const n = k.map((v) => v / l) as [number, number, number]
      const off = n[0] * a.x + n[1] * a.y + n[2] * a.z
      const key = [mesh.objectId, ...n.map((v) => v.toFixed(2)), off.toFixed(2)].join('|')
      const own = sides.get(key) ?? { id: mesh.objectId, n, off, area: 0 }
      own.area += l / 2
      sides.set(key, own)
    }
    const left: string[] = []
    let seen = 0
    const told = new Map<string, EditSheet | undefined>()
    const tell = (id: string): EditSheet[] => {
      if (!told.has(id)) told.set(id, editorOf(house, id)?.sheet(house, id) ?? undefined)
      return [told.get(id) ?? []].flat()
    }
    for (const s of sides.values()) {
      if (s.area < 0.05) continue
      const frame = house.wallPanels.some((p) => p.id === s.id && p.role === 'GABLE_FRAME')
      const sheets = (frame ? [`leg:start:${s.id}`, `leg:end:${s.id}`, s.id] : [s.id]).flatMap(tell)
      if (!sheets.some((x) => ['BALCONY', 'TERRACE', 'BEAM', 'COLUMN', 'GABLE_FRAME', 'CHIMNEY'].includes(x.kind))) continue
      seen++
      // a frame lies under the roof and against the house, and a balcony's sides stand between the legs: those go with what they meet
      const at = house.balconies.find((b) => b.id === s.id)
      if (frame && (s.n[1] > 0.3 || Math.abs(s.n[2]) > 0.9 && (s.id.endsWith('max-z') ? s.n[2] < 0 : s.n[2] > 0))) continue
      if (at && Math.abs(s.n[0]) > 0.9) continue
      const pulled = sheets.some((x) => x.handles.some((h) => h.shape !== 'TURN' && (h.shape !== 'CORNER' || h.axes.length === 1) && h.axes.some((a) => {
        if (a.perMetre === 0) return false
        const along = a.axis.x * s.n[0] + a.axis.y * s.n[1] + a.axis.z * s.n[2]
        if (CARRIES.has(a.param) || h.shape === 'MOVE') return Math.abs(along) > 0.7
        return along > 0.7 && Math.abs(h.at.x * s.n[0] + h.at.y * s.n[1] + h.at.z * s.n[2] - s.off) < 0.12
      })))
      // a chimney stands on what is under it
      if (!pulled && !(sheets[0].kind === 'CHIMNEY' && Math.abs(s.n[1]) > 0.9)) left.push(`${sheets[0].kind} ${s.id} ${s.n.map((v) => v.toFixed(2)).join(',')}`)
    }
    expect(seen).toBeGreaterThan(40)
    expect(left).toEqual([])
  }, 60_000)
})

describe('the band of a frame round a gable', () => {
  it('is as thick as it is pulled, and its upper line stays under the roof', () => {
    const id = 'roof-main:gable-frame-min-z'
    const s = sheet(house, id)
    const was = s.params.find((p) => p.key === 'thickness')!.value as number
    const m = done(house, { type: 'SET', target: id, values: { thickness: was + 0.2 } })
    const [p, q] = [house, m].map((x) => x.wallPanels.find((w) => w.id === id)!)
    expect(q.top).toEqual(p.top)
    expect(q.bottom[0]).toEqual(p.bottom[0])
    expect(sheet(m, id).params.find((x) => x.key === 'thickness')!.value).toBeCloseTo(was + 0.2, 4)
    for (const h of s.handles.filter((x) => x.key.startsWith('band-'))) {
      const at = sheet(m, id).handles.find((x) => x.key === h.key)!.at
      // the slope has come out by as much as was pulled, square to itself
      const a = h.axes[0].axis
      expect((at.x - h.at.x) * a.x + (at.y - h.at.y) * a.y + (at.z - h.at.z) * a.z).toBeCloseTo(0.2, 4)
    }
    expect(done(m, { type: 'SET', target: id, values: { thickness: was } }, 2).wallPanels.find((w) => w.id === id)!.bottom.every((v, i) => Math.abs(v.y - p.bottom[i].y) < 1e-4)).toBe(true)
  })
})

describe('surfaces of which only a part meets', () => {
  const b = house.balconies.find((x) => x.id === 'balcony-front-1')!
  const f = b.footprint
  const BEAM = 'roof-attached-0:beam'
  /** The balcony with a point to its right-hand side at [z]: whichever of its two sides the beam comes to, a part of its end stands out past it. */
  const house2 = (z: number): CanonicalBuildingModel => ({ ...house, balconies: house.balconies.map((x) => (x.id !== b.id ? x : { ...x, outline: [{ x: f.minX, z: f.minZ }, { x: f.maxX - 0.5, z: f.minZ }, { x: f.maxX, z }, { x: f.maxX - 0.5, z: f.maxZ }, { x: f.minX, z: f.maxZ }] })) })
  it('a beam goes on to the side although one of its corners stands out past it, and is cut in its line', () => {
    const m = house2(0.4)
    const back = done(m, { type: 'SET', target: BEAM, values: { edgeMinX: 2.5 } })
    const axis = sheet(back, BEAM).handles.find((h) => h.key === 'edgeMinX')!.axes[0]
    const to = axis.guides!.find((g) => g.target === b.id && g.code === 'SLAB_EDGE')
    expect(to).toBeTruthy()
    const s = done(back, { type: 'SET', target: BEAM, values: { edgeMinX: to!.value } }).linearSolids.find((x) => x.id === BEAM)!
    expect(s.startCut ?? s.endCut).toBeTruthy()
    expect(linearSolidCutIssue(s)).toBeNull()
    const lines = [(z: number): number => f.maxX - (0.5 * (z - 0.4)) / (f.maxZ - 0.4), (z: number): number => f.maxX - (0.5 * (0.4 - z)) / (0.4 - f.minZ)]
    const corners = linearSolidCorners(s).filter((q) => q.x < 9)
    expect(corners).toHaveLength(4)
    expect(lines.some((line) => corners.every((p) => Math.abs(p.x - line(p.z)) < 0.002))).toBe(true)
  })
})

describe('the foot of a frame beside a balcony', () => {
  const LEG = 'leg:end:roof-main:gable-frame-min-z'
  const FRAME = 'roof-main:gable-frame-min-z'
  for (const [how, m] of [['as it is', house], ['aslant', done(house, { type: 'SET', target: 'balcony-front-1', values: { corner2Along: -0.6 } })]] as const) {
    it(`goes down to the balcony's underside, and the balcony ends at it: ${how}`, () => {
      const s = sheet(m, LEG)
      const under = s.handles.find((h) => h.key === 'under')!
      const b = m.balconies.find((x) => x.id === 'balcony-front-1')!
      const below = m.levels.find((l) => l.id === b.levelId)!.elevation + b.topOffset - b.thickness
      expect(under.axes[0].axis.y).toBe(-1)
      expect(under.axes[0].snaps?.some((v) => Math.abs(under.at.y - v - below) < 1e-3)).toBe(true)
      // its front, its foot and both its sides are there to be seen and touched
      expect(s.outline).toHaveLength(4)
      const next = done(m, { type: 'SET', target: LEG, values: { offsetBottom: under.at.y - below } })
      const p = next.wallPanels.find((x) => x.id === FRAME)!
      expect(p.bottom.at(-1)!.y).toBeCloseTo(below, 4)
      const inner = p.start.x + (p.end.x - p.start.x) * (p.bottom.at(-2)!.u / Math.abs(p.end.x - p.start.x))
      expect(next.balconies.find((x) => x.id === b.id)!.footprint.maxX).toBeCloseTo(inner, 3)
      for (const r of next.railings.filter((x) => x.hostId === b.id)) for (const q of r.path ?? [r.start, r.end]) expect(q.x).toBeLessThan(inner)
    })
  }
})
