import { describe, expect, it } from 'vitest'
import { layoutStair, semanticIssues } from '@buildapp/model'
import { performEdit } from '../src/perform.js'
import type { Edit } from '../src/protocol.js'
import { HOUSES, exercise, faultOf, finish, sheetOf, tally, type Model } from './roofs-support.js'

const housed = HOUSES.flatMap(({ key, model }) => model.stairs.map((s) => ({ key, model, id: s.id })))
/** The house with nothing round its stair but the walls built up under it. */
const cleared = (m: Model): Model => {
  const gone = new Set(m.walls.filter((w) => w.kind === 'INTERIOR' && w.topProfile?.kind !== 'POLYLINE').map((w) => w.id))
  const openings = new Set(m.openings.filter((o) => gone.has(o.wallId)).map((o) => o.id))
  return { ...m, rooms: [], walls: m.walls.filter((w) => !gone.has(w.id)), wallJunctions: m.wallJunctions.filter((j) => !JSON.stringify(j).match(/"[^"]+"/g)?.some((x) => gone.has(x.slice(1, -1)))), openings: m.openings.filter((o) => !openings.has(o.id)), doors: m.doors.filter((d) => !openings.has(d.openingId)), windows: m.windows.filter((w) => !openings.has(w.openingId)), surfaceRegions: m.surfaceRegions.filter((r) => !gone.has(r.hostId)), relationships: [], constraints: [], assemblies: m.assemblies.filter((a) => a.kind === 'ROOF' || a.kind === 'DORMER') }
}

describe('the stair', () => {
  it('in the houses that have one, as far as its walls let it', () => {
    const t = tally()
    for (const { key, model, id } of housed) exercise(t, key, model, id)
    finish('stairs, there', t)
  }, 240_000)

  it('with room round it: turned, mirrored, wider, moved, with its hole and the walls under it', () => {
    const t = tally()
    for (const { key, model, id } of housed) {
      const m = cleared(model)
      expect(semanticIssues(m).filter((i) => i.severity === 'ERROR')).toEqual([])
      exercise(t, `${key} cleared`, m, id)
      const s = m.stairs.find((x) => x.id === id)!
      if (s.kind !== 'FLIGHTS') continue
      const x = sheetOf(m, id)!.params.find((p) => p.key === 'x')!
      const out = (e: Edit, from = m): Model => { const r = performEdit(from, e, 3); if (!r.ok) throw new Error(JSON.stringify([e, r.refusal])); expect(faultOf(m, r.model)).toBeNull(); return r.model }
      const aside = out({ type: 'SET', target: id, values: { x: Math.max(x.min!, (x.value as number) - 0.5), width: 0.95 } })
      const stair = aside.stairs.find((q) => q.id === id)!
      const l = stair.kind === 'FLIGHTS' ? layoutStair(stair, aside.levels.find((q) => q.id === s.levelId)!, aside.levels.find((q) => q.id === s.toLevelId)!) : null
      expect(l?.ok).toBe(true)
      // no wall under the stair stands up through a step
      for (const w of aside.walls) if (w.topProfile?.kind === 'POLYLINE' && w.kind === 'INTERIOR') expect(Math.max(...w.topProfile.points.map((p) => p.height))).toBeLessThanOrEqual(w.height)
      const twice = out({ type: 'MIRROR', target: id }, out({ type: 'MIRROR', target: id }))
      expect(twice.stairs).toEqual(m.stairs.map((q) => ({ ...q, evidence: twice.stairs.find((k) => k.id === q.id)!.evidence })))
    }
    finish('stairs, with room', t)
  }, 240_000)
})
