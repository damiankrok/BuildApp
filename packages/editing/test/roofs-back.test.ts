import { describe, it } from 'vitest'
import { compileBuilding } from '@buildapp/geometry'
import { performEdit } from '../src/perform.js'
import { EDITORS } from '../src/registry.js'
import { HOUSES, finish, objectsOf, sheetOf, tally, type Model } from './roofs-support.js'

const KINDS = ['ROOF', 'DORMER', 'ROOFLIGHT', 'CHIMNEY', 'TERRACE', 'PLATFORM', 'BALCONY', 'STEPS', 'RAILING', 'TIMBER_FRAME', 'COLUMN', 'BEAM', 'STAIR', 'GABLE_FRAME']
/** How far every compiled part reaches, by its object: what the eye would see moved. */
const extents = (m: Model): Map<string, number[]> => {
  const out = new Map<string, number[]>()
  for (const mesh of compileBuilding(m).meshes) {
    const b = out.get(mesh.objectId) ?? [Infinity, Infinity, Infinity, Infinity, Infinity, Infinity]
    for (const t of mesh.triangles) for (const p of [t.a, t.b, t.c]) [p.x, p.y, p.z, -p.x, -p.y, -p.z].forEach((v, i) => { if (v < b[i]) b[i] = v })
    out.set(mesh.objectId, b)
  }
  return out
}

describe('what is set and set back', () => {
  it('stands where it stood', () => {
    const t = tally()
    for (const { key, model } of HOUSES) {
      const stood = extents(model)
      // where a chimney stood the floor goes on, and stays when the chimney comes back onto it
      const floors = new Set(model.rooms.map((r) => r.id))
      // planes cut a rooflight's sides upright where the roof stated whole cut them square to its slope
      const square = new Set(model.roofOpenings.filter((o) => o.cut === 'NORMAL_TO_ROOF').flatMap((o) => [o.id, ...model.rooflights.filter((l) => l.roofOpeningId === o.id).map((l) => l.id)]))
      const ids = [...model.roofs, ...model.roofPlanes, ...model.assemblies, ...model.rooflights, ...model.chimneys, ...model.terraces, ...model.platforms, ...model.balconies, ...model.stepRuns, ...model.railings, ...model.stairs, ...model.wallPanels].map((o) => o.id).filter((id) => EDITORS.some((e) => e.takes(model, id)))
      for (const id of objectsOf(model, KINDS, ids)) {
        const under = model.chimneys.some((c) => c.id === id) ? floors : new Set<string>()
        for (const p of sheetOf(model, id)?.params ?? []) {
          if (typeof p.value !== 'number' || p.min === undefined || p.max === undefined || p.max - p.min < 0.02) continue
          // a distance is the place said another way (and may be to another neighbour by then): placing is tried with it
          if (p.key.startsWith('distance')) continue
          // a count goes in whole numbers
          const whole = (v: number): number => (p.type === 'COUNT' ? Math.round(v) : v)
          const to = whole(p.max - p.value > p.value - p.min ? p.value + (p.max - p.value) * 0.6 : p.value - (p.value - p.min) * 0.6)
          const there = performEdit(model, { type: 'SET', target: id, values: { [p.key]: to } }, 1)
          if (!there.ok) continue
          const back = performEdit(there.model, { type: 'SET', target: id, values: { [p.key]: p.value } }, 2)
          if (!back.ok) {
            // a way to go that is not there any more (a frame off its wall has all its sides instead), begun from nought
            if (p.value === 0 && !sheetOf(there.model, id)?.params.some((x) => x.key === p.key)) continue
            if (back.refusal.code !== 'NOTHING_CHANGED') t.wrong.push(`${key} ${id}.${p.key} ${p.value} → ${to}: no way back, ${JSON.stringify(back.refusal)}`)
            continue
          }
          const [a, b] = [stood, extents(back.model)]
          const off = [...a].filter(([o]) => !square.has(o) && !under.has(o)).map(([o, v]) => ({ o, d: Math.max(...v.map((x, i) => Math.abs(x - (b.get(o)?.[i] ?? x)))) })).sort((x, y) => y.d - x.d)[0]
          if (off && off.d > (model.railings.some((r) => r.id === off.o) ? 0.06 : p.key === 'rotation' && model.chimneys.some((c) => c.id === id) ? 0.35 : 3e-3)) t.wrong.push(`${key} ${id}.${p.key} ${p.value} → ${to} and back: ${off.o} is ${off.d.toFixed(3)} m off`)
          else t.ok++
        }
      }
    }
    finish('set and set back', t)
  }, 240_000)
})
