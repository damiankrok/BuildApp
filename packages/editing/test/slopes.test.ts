import { describe, expect, it } from 'vitest'
import type { CanonicalBuildingModel, Opening } from '@buildapp/model'
import { editorOf, performEdit } from '../src/perform.js'
import type { EditSheet } from '../src/protocol.js'
import { HOUSES } from './support/houses.js'

const raked = HOUSES.flatMap(({ key, model }) => model.windows.flatMap((w) => {
  const o = model.openings.find((x) => x.id === w.openingId)
  return o?.head?.kind === 'RAKED' ? [{ key: `${key} ${w.id}`, model, id: w.id, o }] : []
}))
const sheetOf = (model: CanonicalBuildingModel, id: string): EditSheet => editorOf(model, id)!.sheet(model, id)!
const openingOf = (model: CanonicalBuildingModel, id: string): Opening => model.openings.find((o) => o.id === id)!
const farOf = (o: Opening): number => (o.head?.kind === 'RAKED' ? o.head.heightFar : o.height)
const rangeOf = (s: EditSheet, key: string) => s.params.find((p) => p.key === key) as { value: number; min: number; max: number } | undefined

describe('a window under a slope', () => {
  it('goes along its slope and square to it as it is', () => {
    let done = 0
    for (const { key, model, id, o } of raked) {
      const s = sheetOf(model, id)
      const tilt = (farOf(o) - o.height) / o.width
      const p = rangeOf(s, 'slide')
      if (!p) continue
      for (const v of [p.min, p.max]) {
        if (v === 0) continue
        const r = performEdit(model, { type: 'SET', target: id, values: { slide: v } }, 1)
        if (!r.ok) throw new Error(`${key} ${v} ${JSON.stringify(r)}`)
        const n = openingOf(r.model, o.id)
        expect([n.width, n.height, farOf(n)], key).toEqual([o.width, o.height, farOf(o)])
        // its head is still on the line it was on
        expect(n.sill + n.height - (o.sill + o.height), key).toBeCloseTo(tilt * (n.offset - o.offset), 2)
        done++
      }
    }
    expect(done).toBeGreaterThan(0)
  })

  it('has two gizmos, one along the slope and one level', () => {
    let found = 0
    for (const { key, model, id } of raked) {
      const s = sheetOf(model, id)
      const local = s.handles.find((h) => h.key === 'move-local')
      if (!local) continue
      expect(local.axes.map((x) => x.param), key).toEqual(rangeOf(s, 'sill')!.value < 0.05 ? ['offset', 'height'] : ['slide', 'across'])
      expect(Math.abs(local.axes[0].axis.y), key).toBeGreaterThan(0.1)
      const [a, b] = local.axes.map((x) => x.axis)
      expect(a.x * b.x + a.y * b.y + a.z * b.z, key).toBeCloseTo(0, 3)
      expect(s.handles.find((h) => h.key === 'move')!.frame).toBe('WORLD')
      found++
    }
    expect(found).toBeGreaterThan(3)
  })

  it('lies as the roof does once its top is drawn, whatever the roof was before', () => {
    let done = 0
    for (const { key, model, id, o } of raked) {
      const wall = model.walls.find((w) => w.id === o.wallId)!
      // the roof is made steeper; the wall follows it, the window is as it was
      const roof = model.assemblies.find((a) => a.kind === 'ROOF' && a.planeIds.length > 1)?.id ?? model.roofs[0]?.id ?? model.roofPlanes[0]?.id
      if (!roof) continue
      const pitch = rangeOf(sheetOf(model, roof), 'pitch')
      if (!pitch || pitch.max < pitch.value + 2) continue
      const up = performEdit(model, { type: 'SET', target: roof, values: { pitch: Math.min(pitch.max, pitch.value + 4) } }, 1)
      if (!up.ok) continue
      const s = sheetOf(up.model, id)
      const h = rangeOf(s, 'height')!
      const next = Math.min(h.max, h.value + 0.1)
      if (next <= h.value) continue
      const r = performEdit(up.model, { type: 'SET', target: id, values: { height: next } }, 2)
      if (!r.ok) throw new Error(`${key} ${JSON.stringify(r)}`)
      const n = openingOf(r.model, o.id)
      const tilt = (x: Opening): number => Math.abs(farOf(x) - x.height) / x.width
      expect(tilt(n), `${key} on ${wall.id}`).toBeGreaterThan(tilt(o) + 0.02)
      done++
    }
    expect(done).toBeGreaterThan(0)
  })
})

describe('one edge alone', () => {
  it('a window is drawn down or up by its lower edge, its head where it was', () => {
    let done = 0
    for (const { key, model } of HOUSES) for (const w of model.windows.slice(0, 6)) {
      const o = openingOf(model, w.openingId)
      const p = rangeOf(sheetOf(model, w.id), 'offsetBottom')
      if (!p) continue
      for (const v of [p.min, p.max]) {
        if (Math.abs(v) < 0.02) continue
        const r = performEdit(model, { type: 'SET', target: w.id, values: { offsetBottom: v } }, 1)
        if (!r.ok) throw new Error(`${key} ${w.id} ${v} ${JSON.stringify(r)}`)
        const n = openingOf(r.model, o.id)
        expect(n.sill + n.height, `${key} ${w.id}`).toBeCloseTo(o.sill + o.height, 3)
        expect(n.sill + farOf(n), `${key} ${w.id}`).toBeCloseTo(o.sill + farOf(o), 3)
        expect(n.sill, `${key} ${w.id}`).toBeCloseTo(o.sill - v, 3)
        done++
      }
    }
    expect(done).toBeGreaterThan(10)
  })
})

describe('a pitched roof', () => {
  it('is moved along its ridge, and drawn square to its slope and along it', () => {
    let slid = 0
    let square = 0
    for (const { key, model } of HOUSES) for (const a of model.assemblies.filter((x) => x.kind === 'ROOF')) {
      const s = sheetOf(model, a.id)
      if (!s || s.kind !== 'ROOF') continue
      const p = rangeOf(s, 'slide')
      if (p && p.max > 0.05) {
        const r = performEdit(model, { type: 'SET', target: a.id, values: { slide: p.max } }, 1)
        if (!r.ok) throw new Error(`${key} ${a.id} ${JSON.stringify(r)}`)
        const ends = (m: CanonicalBuildingModel) => { const ps = m.roofPlanes.filter((q) => a.kind === 'ROOF' && a.planeIds.includes(q.id)).flatMap((q) => q.boundary); return [Math.max(...ps.map((v) => v.x)) - Math.min(...ps.map((v) => v.x)), Math.max(...ps.map((v) => v.z)) - Math.min(...ps.map((v) => v.z))] }
        ends(r.model).forEach((v, i) => expect(v, `${key} ${a.id}`).toBeCloseTo(ends(model)[i], 2))
        slid++
      }
      for (const h of s.handles.filter((x) => x.key.startsWith('slope-'))) {
        expect(h.frame).toBe('LOCAL')
        expect(h.axes[0].axis.y * h.axes[0].perMetre, `${key} ${a.id}`).toBeCloseTo(1, 3)
        square++
      }
    }
    expect(slid).toBeGreaterThan(0)
    expect(square).toBeGreaterThan(3)
  })
})
