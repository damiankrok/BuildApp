/** A part of a partition goes: what is left stands where it stood, doors are never cut, and what it held apart is one. */
import { describe, expect, it } from 'vitest'
import { HOUSES } from './support/houses.js'
import { editorOf, performEdit } from '../src/perform.js'
import type { CanonicalBuildingModel, Wall } from '@buildapp/model'
import type { WallRun } from '../src/protocol.js'

const runOf = (m: CanonicalBuildingModel, id: string): WallRun => editorOf(m, id)!.sheet(m, id)!.run!
const length = (w: Wall): number => Math.hypot(w.end.x - w.start.x, w.end.z - w.start.z)
const along = (r: WallRun, p: { x: number; z: number }): number => (p.x - r.start.x) * r.along.x + (p.z - r.start.z) * r.along.z
const across = (r: WallRun, p: { x: number; z: number }): number => (p.x - r.start.x) * r.across.x + (p.z - r.start.z) * r.across.z

describe('a part of a partition', () => {
  let parted = 0
  for (const house of HOUSES) it(`${house.key}: each piece between two walls can go by itself`, () => {
    const refused: string[] = []
    for (const w of house.model.walls.filter((x) => x.kind === 'INTERIOR')) {
      const run = runOf(house.model, w.id)
      expect(run.length).toBeCloseTo(length(w), 3)
      for (const [i, p] of run.pieces.entries()) {
        expect(p.to).toBeGreaterThan(p.from)
        if (i > 0) expect(p.from).toBeGreaterThanOrEqual(run.pieces[i - 1].to)
      }
      if (run.pieces.length < 2) continue
      for (const p of run.pieces) {
        const out = performEdit(house.model, { type: 'REMOVE', target: w.id, span: p }, 7)
        if (!out.ok) {
          refused.push(`${w.id} ${p.from}–${p.to}: ${out.refusal.code}`)
          continue
        }
        parted++
        const old = new Set(house.model.walls.map((x) => x.id))
        const left = out.model.walls.filter((x) => x.id === w.id || !old.has(x.id))
        const doors = house.model.openings.filter((o) => o.wallId === w.id)
        const kept = out.model.openings.filter((o) => left.some((x) => x.id === o.wallId))
        // the middle of the piece is open, and what is left lies on the old wall's line within its old length
        const middle = (p.from + p.to) / 2
        for (const x of left) {
          const [a, b] = [along(run, x.start), along(run, x.end)]
          expect(Math.min(a, b)).toBeGreaterThan(-1e-3)
          expect(Math.max(a, b)).toBeLessThan(run.length + 1e-3)
          expect(middle > Math.min(a, b) && middle < Math.max(a, b)).toBe(false)
          expect(Math.abs(across(run, x.start))).toBeLessThan(1e-3)
          expect(length(x)).toBeGreaterThanOrEqual(0.3 - 1e-6)
          expect(x.thickness).toBe(w.thickness)
        }
        // the longest of what is left goes on under the old name
        if (left.length > 0) expect(left.reduce((m, x) => (length(x) > length(m) ? x : m)).id).toBe(w.id)
        // a door that stays is where it was
        for (const o of kept) {
          const host = left.find((x) => x.id === o.wallId)!
          const was = doors.find((d) => d.id === o.id)!
          expect(along(run, host.start) + o.offset).toBeCloseTo(was.offset, 2)
          expect(o.offset).toBeGreaterThanOrEqual(-1e-6)
          expect(o.offset + o.width).toBeLessThanOrEqual(length(host) + 1e-6)
        }
        for (const d of doors) if (!kept.some((o) => o.id === d.id)) {
          expect(out.model.windows.some((x) => x.openingId === d.id) || out.model.doors.some((x) => x.openingId === d.id)).toBe(false)
        }
        for (const other of house.model.walls) if (other.id !== w.id) expect(out.model.walls.find((x) => x.id === other.id)).toEqual(other)
      }
    }
    expect(refused).toEqual([])
  })

  it('pieces were there to be taken', () => expect(parted).toBeGreaterThan(10))

  it('any stretch can go, and no door is cut by its end', () => {
    let seen = 0
    for (const house of HOUSES) for (const w of house.model.walls.filter((x) => x.kind === 'INTERIOR')) {
      const door = house.model.openings.find((o) => o.wallId === w.id && !o.leaves)
      if (!door || length(w) < 3) continue
      const cut = door.offset + door.width * 0.3
      for (const span of [{ from: 0, to: cut }, { from: cut, to: length(w) }]) {
        const out = performEdit(house.model, { type: 'REMOVE', target: w.id, span }, 7)
        if (!out.ok) continue
        const stays = out.model.openings.find((o) => o.id === door.id)
        const goes = door.offset + door.width / 2 > span.from && door.offset + door.width / 2 < span.to
        expect(stays === undefined, `${house.key} ${w.id}`).toBe(goes)
        if (stays) expect(stays.width).toBe(door.width)
        seen++
      }
    }
    expect(seen).toBeGreaterThan(4)
  })

  it('an outside wall is not taken in parts', () => {
    const m = HOUSES[0].model
    const w = m.walls.find((x) => x.kind === 'EXTERIOR')!
    expect(performEdit(m, { type: 'REMOVE', target: w.id, span: { from: 0.5, to: 1.5 } }, 7)).toMatchObject({ ok: false, refusal: { code: 'NOT_EDITABLE' } })
  })
})
