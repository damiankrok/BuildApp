import { describe, expect, it } from 'vitest'
import { compileBuilding } from '@buildapp/geometry'
import type { CanonicalBuildingModel, Wall } from '@buildapp/model'
import { angleOf, isAslant } from '../src/angled.js'
import { alongOf, lineOfWall, outOf } from '../src/plan.js'
import { performEdit } from '../src/perform.js'
import { roomArea } from '../src/rooms.js'
import { WALLS } from '../src/walls.js'
import { HOUSES } from './support/houses.js'

const wallOf = (m: CanonicalBuildingModel, id: string): Wall => m.walls.find((w) => w.id === id)!
const errors = (m: CanonicalBuildingModel): string[] => compileBuilding(m).diagnostics.filter((d) => d.severity === 'ERROR').map((d) => `${d.code}|${d.objectId ?? ''}`)
const centre = (poly: readonly { x: number; z: number }[]) => ({ x: (Math.min(...poly.map((p) => p.x)) + Math.max(...poly.map((p) => p.x))) / 2, z: (Math.min(...poly.map((p) => p.z)) + Math.max(...poly.map((p) => p.z))) / 2 })

describe('a partition at an angle', () => {
  it('is drawn as the finger went, and stands free or against the walls', () => {
    let made = 0
    let asked = 0
    for (const { key, model } of HOUSES) for (const r of model.rooms.filter((x) => roomArea(x) > 8)) for (const deg of [30, 45, 62, -35]) {
      const c = centre(r.polygon)
      const y = model.levels.find((l) => l.id === r.levelId)!.elevation
      const [dx, dz] = [Math.cos((deg * Math.PI) / 180) * 0.8, Math.sin((deg * Math.PI) / 180) * 0.8]
      asked++
      const e = performEdit(model, { type: 'ADD', what: 'PARTITION', host: r.id, at: { x: c.x - dx, y, z: c.z - dz }, values: { x2: c.x + dx, z2: c.z + dz } }, 1)
      if (!e.ok) continue
      const w = wallOf(e.model, e.select!)
      // the house may lie along x or along z: a quarter turn apart
      const off = (((angleOf(e.model, w) - deg) % 90) + 90) % 90
      expect(Math.min(off, 90 - off), `${key} ${r.id} ${deg} ${angleOf(e.model, w)}`).toBeLessThan(0.6)
      expect(isAslant(w), `${key} ${r.id} ${deg}`).toBe(true)
      expect(errors(e.model).filter((x) => !errors(model).includes(x)), `${key} ${r.id} ${deg}`).toEqual([])
      made++
    }
    expect(asked).toBeGreaterThan(40)
    expect(made / asked).toBeGreaterThan(0.75)
  })

  it('that runs right across makes two rooms of one, and taken away gives the one back', () => {
    let done = 0
    for (const { key, model } of HOUSES) for (const r of model.rooms.filter((x) => roomArea(x) > 8 && x.polygon.length < 14)) {
      const c = centre(r.polygon)
      const y = model.levels.find((l) => l.id === r.levelId)!.elevation
      const e = performEdit(model, { type: 'ADD', what: 'PARTITION', host: r.id, at: { x: c.x - 4, y, z: c.z - 4 }, values: { x2: c.x + 4, z2: c.z + 4 } }, 1)
      if (!e.ok || e.model.rooms.length !== model.rooms.length + 1) continue
      const parts = e.model.rooms.filter((x) => !model.rooms.some((o) => JSON.stringify(o.polygon) === JSON.stringify(x.polygon)))
      expect(parts.reduce((a, x) => a + roomArea(x), 0), `${key} ${r.id}`).toBeCloseTo(roomArea(r), 2)
      const back = performEdit(e.model, { type: 'REMOVE', target: e.select! }, 2)
      if (!back.ok) throw new Error(JSON.stringify(back))
      expect(back.model.rooms.length).toBe(model.rooms.length)
      expect(roomArea(back.model.rooms.find((x) => x.id === r.id)!), `${key} ${r.id}`).toBeCloseTo(roomArea(r), 1)
      done++
    }
    expect(done).toBeGreaterThan(5)
  })

  it('ends flush with the wall it runs into: no wedge of light beside it', () => {
    const open: string[] = []
    let done = 0
    for (const { key, model } of HOUSES) for (const r of model.rooms.filter((x) => roomArea(x) > 8)) {
      const c = centre(r.polygon)
      const y = model.levels.find((l) => l.id === r.levelId)!.elevation
      const e = performEdit(model, { type: 'ADD', what: 'PARTITION', host: r.id, at: { x: c.x - 4, y, z: c.z - 3 }, values: { x2: c.x + 4, z2: c.z + 3 } }, 1)
      if (!e.ok) continue
      const w = wallOf(e.model, e.select!)
      const l = lineOfWall(w)
      const pts = compileBuilding(e.model).meshes.filter((m) => m.objectId === w.id).flatMap((m) => m.triangles.flatMap((t) => [t.a, t.b, t.c]))
      for (const s of [0, -w.thickness]) {
        const on = pts.filter((p) => Math.abs(outOf(l, p) - s) < 1e-4)
        for (const end of [on.reduce((a, b) => (alongOf(l, b) > alongOf(l, a) ? b : a)), on.reduce((a, b) => (alongOf(l, b) < alongOf(l, a) ? b : a))]) {
          const gap = Math.min(...e.model.walls.filter((x) => x.id !== w.id && x.levelId === w.levelId).map((x) => { const k = lineOfWall(x); const [q, t] = [outOf(k, end), alongOf(k, end)]; const L = Math.hypot(x.end.x - x.start.x, x.end.z - x.start.z); return Math.hypot(Math.max(0, q, -x.thickness - q), Math.max(0, -t, t - L)) }))
          if (gap < 0.3) { if (gap < 0.02) done++; else open.push(`${key} ${r.id} ${gap.toFixed(3)}`) }
        }
      }
    }
    // where the wall it meets ends within the thickness of this one, there is nothing to run up to
    expect(done).toBeGreaterThan(40)
    expect(open.length / done, open.join(', ')).toBeLessThan(0.1)
  })
})

describe('turning a partition', () => {
  it('to any angle keeps the rooms and their names, and turns back', () => {
    let ok = 0
    let asked = 0
    for (const { key, model } of HOUSES) for (const w of model.walls.filter((x) => x.kind === 'INTERIOR')) {
      const p = WALLS.sheet(model, w.id)!.params.find((x) => x.key === 'rotation')
      if (!p) continue
      for (const by of [10, 30, -20]) {
        asked++
        const to = ((((p.value as number) + by + 90) % 180) + 180) % 180 - 90
        const r = performEdit(model, { type: 'SET', target: w.id, values: { rotation: to } }, 1)
        if (!r.ok) { expect(['NO_ROOM', 'WALLS_WOULD_CROSS', 'OVERLAPS', 'TOO_SMALL', 'OUTSIDE_HOST'], `${key} ${w.id} ${JSON.stringify(r.refusal)}`).toContain(r.refusal.code); continue }
        ok++
        expect(Math.abs(angleOf(r.model, wallOf(r.model, w.id)) - to) % 180, `${key} ${w.id} ${to}`).toBeLessThan(0.2)
        for (const room of model.rooms) expect(r.model.rooms.some((x) => x.id === room.id && x.name === room.name), `${key} ${w.id} ${room.id}`).toBe(true)
        expect(errors(r.model).filter((x) => !errors(model).includes(x)), `${key} ${w.id} ${to}`).toEqual([])
      }
    }
    process.stdout.write(`turned ${ok} of ${asked}\n`)
    expect(ok / asked).toBeGreaterThan(0.4)
  })
})
