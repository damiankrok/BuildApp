import { describe, expect, it } from 'vitest'
import { linearSolidCorners, linearSolidCutIssue, type CanonicalBuildingModel } from '@buildapp/model'
import { performEdit } from '../src/index.js'
import { editorOf } from '../src/perform.js'
import { HOUSES } from './support/houses.js'
import type { Edit } from '../src/protocol.js'

const edit = (m: CanonicalBuildingModel, e: Edit, n = 1) => {
  const r = performEdit(m, e, n)
  if (!r.ok) throw new Error(JSON.stringify(r.refusal))
  return r.model
}
const house = HOUSES.find((h) => h.key === 'dom-w-mystkowie')!.model
const BEAM = 'roof-attached-0:beam'

describe('a beam drawn to a side that stands aslant', () => {
  const b = house.balconies.find((x) => x.id === 'balcony-front-1')!
  const f = b.footprint
  // its right-hand side drawn in at the back: the beam's square end would touch it in one corner only
  const aslant: CanonicalBuildingModel = { ...house, balconies: house.balconies.map((x) => (x.id !== b.id ? x : { ...x, outline: [{ x: f.minX, z: f.minZ }, { x: f.maxX, z: f.minZ }, { x: f.maxX - 0.5, z: f.maxZ }, { x: f.minX, z: f.maxZ }] })) }
  const beam = (m: CanonicalBuildingModel) => m.linearSolids.find((s) => s.id === BEAM)!
  const back = edit(aslant, { type: 'SET', target: BEAM, values: { edgeMinX: 2.5 } })

  it('is offered the whole of that side to go to', () => {
    const sheet = editorOf(back, BEAM)!.sheet(back, BEAM)!
    const axis = sheet.handles.find((h) => h.key === 'edgeMinX')!.axes[0]
    expect(axis.guides?.some((g) => g.target === b.id && g.code === 'SLAB_EDGE')).toBe(true)
  })

  it('lies along it over its whole end', () => {
    const sheet = editorOf(back, BEAM)!.sheet(back, BEAM)!
    const axis = sheet.handles.find((h) => h.key === 'edgeMinX')!.axes[0]
    const to = axis.guides!.find((g) => g.target === b.id && g.code === 'SLAB_EDGE')!.value
    for (const value of [to, to - 0.1]) {
      const s = beam(edit(back, { type: 'SET', target: BEAM, values: { edgeMinX: value } }))
      expect(s.startCut ?? s.endCut).toBeTruthy()
      expect(linearSolidCutIssue(s)).toBeNull()
      const near = linearSolidCorners(s).filter((p) => p.x < 9)
      const line = (z: number): number => f.maxX - (0.5 * (z - f.minZ)) / (f.maxZ - f.minZ)
      expect(near).toHaveLength(4)
      for (const p of near) expect(Math.abs(p.x - line(p.z))).toBeLessThan(0.002)
    }
  })

  it('has its metal end there too, and is square again when drawn back', () => {
    const on = edit(back, { type: 'SET', target: BEAM, values: { edgeMinX: 3.3 } })
    for (const s of on.linearSolids.filter((x) => x.role === 'COPING' && x.hostId === BEAM)) expect(linearSolidCutIssue(s)).toBeNull()
    const off = edit(on, { type: 'SET', target: BEAM, values: { edgeMinX: 2 } }, 2)
    expect(beam(off).startCut).toBeUndefined()
    expect(beam(off).endCut).toBeUndefined()
  })
})
