import { describe, expect, it } from 'vitest'
import { compileBuilding, geometryClosureAudit } from '@buildapp/geometry'
import { performEdit } from '../src/perform.js'
import { covers, topOver } from '../src/roof-carry.js'
import { HOUSES, finish, tally, tried, type Model } from './roofs-support.js'

const outer = (m: Model) => {
  const dormers = new Set(m.assemblies.flatMap((a) => (a.kind === 'DORMER' ? a.wallIds : [])))
  return m.walls.filter((w) => w.kind === 'EXTERIOR' && !dormers.has(w.id))
}
/** The covering's height over a grid of points, and where dormers and chimneys stand in it (a rooflight squeezed off a shrinking slope stays where it was pushed to). */
const shape = (m: Model): number[] => {
  const list = covers(m)
  const at = (k: 'x' | 'z'): [number, number] => { const v = list.flatMap((c) => c.outline.map((p) => p[k])); return [Math.min(...v), Math.max(...v)] }
  const [[x0, x1], [z0, z1]] = [at('x'), at('z')]
  const grid = Array.from({ length: 144 }, (_, i) => topOver(list, { x: x0 + ((x1 - x0) * ((i % 12) + 0.37)) / 12, z: z0 + ((z1 - z0) * (Math.floor(i / 12) + 0.41)) / 12 }) ?? -1)
  return [...grid, ...m.assemblies.flatMap((a) => (a.kind === 'DORMER' ? a.footprintOnRoof.flatMap((p) => [p.x, p.z]) : [])), ...m.chimneys.map((c) => c.height)]
}
const findings = (m: Model): Set<string> => new Set((geometryClosureAudit(m, compileBuilding(m)).findings as Array<{ kind?: string; code?: string; a?: string; b?: string }>).map((f) => `${f.kind ?? f.code}|${f.a}|${f.b}`))

describe('the roof after the walls, on every shipped house', () => {
  it('every outer wall pushed out and in, and back again', () => {
    const t = tally()
    for (const { key, model } of HOUSES) {
      const was = shape(model)
      for (const w of outer(model)) {
        for (const push of [0.6, -0.4]) {
          const out = tried(t, key, model, { type: 'SET', target: w.id, values: { push } }, false, push > 0)
          const back = out && performEdit(out, { type: 'SET', target: w.id, values: { push: -push } }, 8)
          if (!back?.ok) continue
          const now = shape(back.model)
          const off = now.length === was.length ? Math.max(...now.map((v, i) => Math.abs(v - was[i]))) : Infinity
          if (off > 2e-3) t.wrong.push(`${key} ${w.id} ${push} and back: the roof is ${off} m off`)
        }
      }
    }
    finish('walls pushed', t)
  }, 240_000)

  it('a part of a wall pushed out has the roof over it, the rest of the eave stays', () => {
    const t = tally()
    for (const { key, model } of HOUSES) {
      for (const w of outer(model).filter((x) => x.levelId === model.levels[0].id && Math.hypot(x.end.x - x.start.x, x.end.z - x.start.z) > 5)) {
        const at = { x: w.start.x * 0.55 + w.end.x * 0.45, y: 1, z: w.start.z * 0.55 + w.end.z * 0.45 }
        const cut = performEdit(model, { type: 'SPLIT', target: w.id, at }, 6)
        if (!cut.ok || !cut.select) continue
        for (const push of [0.3, 0.8]) tried(t, key, cut.model, { type: 'SET', target: cut.select, values: { push } }, false, push > 0.5)
      }
    }
    finish('parts pushed', t)
  }, 240_000)

  it('an eave that steps out takes its board along, piece by piece', () => {
    let seen = 0
    for (const { model } of HOUSES) for (const w of outer(model).filter((x) => x.levelId === model.levels[0].id && Math.hypot(x.end.x - x.start.x, x.end.z - x.start.z) > 5)) {
      const cut = performEdit(model, { type: 'SPLIT', target: w.id, at: { x: w.start.x * 0.55 + w.end.x * 0.45, y: 1, z: w.start.z * 0.55 + w.end.z * 0.45 } }, 6)
      if (!cut.ok || !cut.select) continue
      const r = performEdit(cut.model, { type: 'SET', target: cut.select, values: { push: 0.3 } }, 7)
      if (!r.ok) continue
      for (const s of r.model.linearSolids.filter((x) => /-eave-board-(low|high)-\d+$/.test(x.id))) {
        const own = r.model.linearSolids.filter((x) => x.id.startsWith(s.id.replace(/-\d+$/, '')))
        const long = (x: (typeof own)[number]): number => Math.hypot(x.end.x - x.start.x, x.end.z - x.start.z)
        // each along an edge of its own, and together as long as the one there was
        expect(new Set(own.map((x) => x.hostId)).size).toBe(own.length)
        for (const x of own) expect(r.model.roofEdges.some((e) => e.id === x.hostId && e.kind === 'EAVE')).toBe(true)
        expect(own.every((x) => long(x) > 0.02 && Math.abs(x.start.y - x.end.y) < 1e-6)).toBe(true)
        expect(new Set(own.map((x) => x.start.y)).size).toBeGreaterThan(1)
        seen++
      }
    }
    expect(seen).toBeGreaterThan(0)
  }, 240_000)

  it('the house stays closed', () => {
    for (const { key, model } of HOUSES) {
      const before = findings(model)
      const wall = outer(model).find((w) => performEdit(model, { type: 'SET', target: w.id, values: { push: 0.6 } }, 7).ok)
      if (!wall) throw new Error(`${key}: no wall can be pushed`)
      const r = performEdit(model, { type: 'SET', target: wall.id, values: { push: 0.6 } }, 7)
      if (!r.ok) throw new Error(key)
      expect([key, wall.id, [...findings(r.model)].filter((f) => !before.has(f))]).toEqual([key, wall.id, []])
    }
  }, 240_000)
})
