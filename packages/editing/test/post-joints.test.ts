import { compileBuilding } from '@buildapp/geometry'
import { linearSolidCorners, semanticIssues, type LinearSolid } from '@buildapp/model'
import { describe, expect, it } from 'vitest'
import { groundAt } from '../src/carried.js'
import { partsOf } from '../src/frame-legs.js'
import { editorOf, performEdit } from '../src/perform.js'
import type { Edit } from '../src/protocol.js'
import { HOUSES, type Model } from './roofs-support.js'

const house = HOUSES.find((h) => h.key === 'dom-w-mystkowie')!.model
let serial = 100
const done = (m: Model, edit: Edit): { model: Model; select?: string } => {
  const r = performEdit(m, edit, ++serial)
  if (!r.ok) throw new Error(`${JSON.stringify(edit)}: ${JSON.stringify(r.refusal)}`)
  expect(semanticIssues(r.model).filter((i) => i.severity === 'ERROR')).toEqual([])
  const was = new Set(compileBuilding(m).diagnostics.filter((d) => d.severity === 'ERROR').map((d) => d.message))
  expect(compileBuilding(r.model).diagnostics.filter((d) => d.severity === 'ERROR' && !was.has(d.message))).toEqual([])
  return r
}
const set = (m: Model, target: string, values: Record<string, string | number | boolean>): Model => done(m, { type: 'SET', target, values }).model
const param = (m: Model, id: string, key: string) => editorOf(m, id)!.sheet(m, id)!.params.find((p) => p.key === key)
const solid = (m: Model, id: string): LinearSolid => m.linearSolids.find((s) => s.id === id)!
const pieceOf = (m: Model, post: string): LinearSolid | undefined => m.linearSolids.find((s) => s.hostId === post)
const FRAME = 'roof-main:gable-frame-min-z'

describe('the legs of a gable frame', () => {
  const frame = (m: Model) => m.wallPanels.find((p) => p.id === FRAME)!
  it('stand out from under the roof, cut to the ground, and go back to where they stood', () => {
    // the other leg stands on the garage, between it and the balcony: there is no room for its foot there
    const other = partsOf(frame(house)).legs.start!.base === 0 ? 'footLeft' : 'footRight'
    expect(performEdit(house, { type: 'SET', target: FRAME, values: { [other]: 1.4 } }, ++serial).ok).toBe(false)
    for (const key of ['footLeft', 'footRight'].filter((k) => k !== other)) {
      const m = set(house, FRAME, { [key]: 1.4 })
      const p = frame(m)
      const { legs, L } = partsOf(p)
      const out = key === 'footLeft' ? legs.end! : legs.start!
      expect(out.out).toBeCloseTo(1.4, 5)
      expect(L).toBeCloseTo(7.9, 5)
      expect(Math.hypot(p.end.x - p.start.x, p.end.z - p.start.z)).toBeCloseTo(9.3, 5)
      const back = frame(set(m, FRAME, { [key]: 0 }))
      expect(partsOf(back).legs).toEqual(partsOf(frame(house)).legs)
      for (const [a, b] of [[back.start, frame(house).start], [back.end, frame(house).end]]) { expect(a.x).toBeCloseTo(b.x, 5); expect(a.z).toBeCloseTo(b.z, 5) }
    }
  })

  it('is taken away and put back, and leans on when the roof over it changes', () => {
    const bare = set(house, FRAME, { legs: 'LEFT' })
    expect(partsOf(frame(bare)).legs.start).toBeNull()
    const again = set(bare, FRAME, { legs: 'BOTH' })
    expect(partsOf(frame(again)).legs.start!.width).toBeCloseTo(partsOf(frame(again)).legs.end!.width, 2)
    const leaning = set(house, FRAME, { footRight: 1 })
    const steeper = set(leaning, 'roof-main', { pitch: param(leaning, 'roof-main', 'pitch')!.value as number + 3 })
    expect(partsOf(frame(steeper)).legs.start!.out).toBeCloseTo(1, 4)
  })
})

/** The corners of a member, and how far its foot is off the ground under it. */
const footGap = (m: Model, s: LinearSolid): number => {
  const low = Math.min(...linearSolidCorners(s).map((c) => c.y))
  const at = s.start.y < s.end.y ? s.start : s.end
  return Math.abs(low - groundAt(m, { x: at.x, z: at.z }, low + 0.5))
}

describe('a post joined to what is beside its head', () => {
  /** The house without the leg at x = 0, and a leaning post standing free beside the end of the band that is left. */
  const beside = (): { m: Model; id: string } => {
    const open = set(house, FRAME, { legs: partsOf(house.wallPanels.find((p) => p.id === FRAME)!).legs.start?.base === 0 ? 'LEFT' : 'RIGHT' })
    const made = done(open, { type: 'ADD', what: 'COLUMN', at: { x: -1.6, y: 0, z: 0.5 }, values: { height: 3.2, width: 0.4, depth: 0.4 } })
    return { m: set(made.model, made.select!, { leanX: 15 }), id: made.select! }
  }

  it('is offered what is near, bends into the end of the frame with no gap, and stands level on the ground', () => {
    const { m, id } = beside()
    expect(param(m, id, 'joint')!.value).toBe('FREE')
    expect(param(m, id, 'joint')!.options).toContain('FRAME')
    const j = set(m, id, { joint: 'FRAME' })
    expect(param(j, id, 'joint')!.value).toBe('FRAME')
    const [post, piece] = [solid(j, id), pieceOf(j, id)!]
    const { legs, under, top } = partsOf(j.wallPanels.find((p) => p.id === FRAME)!)
    expect(legs.start).toBeNull()
    // the piece starts at the band's end, as deep as the band, from its under side to its top
    const c = linearSolidCorners(piece)
    const atEnd = c.filter((q) => Math.abs(q.x) < 0.01)
    expect(Math.min(...atEnd.map((q) => q.y))).toBeCloseTo(under[0].y, 1)
    expect(Math.max(...atEnd.map((q) => q.y))).toBeCloseTo(top[0].y, 1)
    expect(piece.depth).toBeCloseTo(0.991425, 5)
    // and every corner of the post's head lies on the under side of the piece or of the band going on
    const slope = (top[1].y - top[0].y) / (top[1].u - top[0].u)
    for (const q of linearSolidCorners(post).filter((x) => x.y > 1)) expect(q.y).toBeCloseTo(under[0].y + slope * q.x, 1)
    expect(footGap(j, post)).toBeLessThan(0.005)
    expect(solid(j, id).start.x).toBeCloseTo(solid(m, id).start.x, 5)
  })

  it('stays joined when it, its section or the roof changes, and is let go by a height of its own', () => {
    const { m, id } = beside()
    const j = set(m, id, { joint: 'FRAME' })
    for (const values of [{ x: -1.9 }, { width: 0.3 }, { leanX: 10 }, { colour: '#a03020' }] as Array<Record<string, string | number>>) {
      const n = set(j, id, values)
      expect(param(n, id, 'joint')!.value).toBe('FRAME')
      expect(pieceOf(n, id)!.id).toBe(pieceOf(j, id)!.id)
      expect(footGap(n, solid(n, id))).toBeLessThan(0.005)
    }
    const steeper = set(j, 'roof-main', { pitch: (param(j, 'roof-main', 'pitch')!.value as number) + 3 })
    const top = partsOf(steeper.wallPanels.find((p) => p.id === FRAME)!)
    expect(Math.min(...linearSolidCorners(pieceOf(steeper, id)!).filter((q) => Math.abs(q.x) < 0.01).map((q) => q.y))).toBeCloseTo(top.under[0].y, 1)
    const free = set(j, id, { height: 2 })
    expect(param(free, id, 'joint')!.value).toBe('FREE')
    expect(pieceOf(free, id)).toBeUndefined()
    expect(free.relationships).toHaveLength(house.relationships.length)
    const gone = done(j, { type: 'REMOVE', target: pieceOf(j, id)!.id }).model
    expect(gone.linearSolids.some((s) => s.id === id || s.hostId === id)).toBe(false)
    expect(gone.relationships.length).toBe(house.relationships.length)
  })

  it('leans on a wall cut to its face, and is held by an arm where it stands upright', () => {
    const wall = house.walls.find((w) => w.kind === 'EXTERIOR' && Math.abs(w.start.x) < 0.01 && Math.abs(w.end.x) < 0.01 && w.levelId === 'lvl-0')!
    const made = done(house, { type: 'ADD', what: 'COLUMN', at: { x: -1.2, y: 0, z: 5 }, values: { height: 2.2, width: 0.2, depth: 0.2 } })
    const id = made.select!
    const arm = set(made.model, id, { joint: 'WALL' })
    expect(arm.relationships.at(-1)!.to).toBe(wall.id)
    const c = linearSolidCorners(pieceOf(arm, id)!)
    expect(Math.max(...c.map((q) => q.x))).toBeCloseTo(-0.002, 3)
    expect(Math.max(...c.map((q) => q.y))).toBeCloseTo(solid(made.model, id).end.y, 2)
    // twice moved, the arm is where it was: it does not creep down the wall
    const there = set(set(arm, id, { z: 5.4 }), id, { z: 5 })
    expect(pieceOf(there, id)!.start.y).toBeCloseTo(pieceOf(arm, id)!.start.y, 4)
    const strut = set(set(made.model, id, { leanX: 25 }), id, { joint: 'WALL' })
    expect(pieceOf(strut, id)).toBeUndefined()
    expect(linearSolidCorners(solid(strut, id)).filter((q) => Math.abs(q.x + 0.002) < 1e-3)).toHaveLength(4)
    expect(footGap(strut, solid(strut, id))).toBeLessThan(0.005)
  })

  it('bends into the eave of a roof', () => {
    const made = done(house, { type: 'ADD', what: 'COLUMN', at: { x: -1.3, y: 0, z: 7 }, values: { height: 3, width: 0.3, depth: 0.3 } })
    // this roof ends in line with the wall: one that leans in further has the wall in its way, and is not offered the roof
    expect(param(set(made.model, made.select!, { leanX: 15 }), made.select!, 'joint')!.options).not.toContain('ROOF')
    const m = set(made.model, made.select!, { leanX: 6 })
    expect(param(m, made.select!, 'joint')!.options).toContain('ROOF')
    const j = set(m, made.select!, { joint: 'ROOF' })
    expect(pieceOf(j, made.select!)).toBeDefined()
    expect(footGap(j, solid(j, made.select!))).toBeLessThan(0.005)
  })
})
