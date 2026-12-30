/** 1434: a railing is drawn out and in at either end, round a corner or not, as far as its floor and the walls let it. */
import { describe, expect, it } from 'vitest'
import type { CanonicalBuildingModel } from '@buildapp/model'
import type { Edit, EditSheet } from '../src/index.js'
import { performEdit } from '../src/perform.js'
import { EDITORS } from '../src/registry.js'
import { lineOf } from '../src/railings.js'
import { HOUSES } from './support/houses.js'

const sheet = (m: CanonicalBuildingModel, id: string): EditSheet => EDITORS.find((e) => e.takes(m, id))!.sheet(m, id)!
const param = (m: CanonicalBuildingModel, id: string, key: string) => sheet(m, id).params.find((p) => p.key === key)!
const railOf = (m: CanonicalBuildingModel, id: string) => m.railings.find((r) => r.id === id)!
const lengthOf = (m: CanonicalBuildingModel, id: string) => { const l = lineOf(railOf(m, id)); return l.slice(1).reduce((s, b, i) => s + Math.hypot(b.x - l[i].x, b.z - l[i].z), 0) }
let serial = 1
const set = (m: CanonicalBuildingModel, target: string, values: Extract<Edit, { type: 'SET' }>['values']) => performEdit(m, { type: 'SET', target, values }, serial++)

const cases = HOUSES.flatMap((h) => h.model.railings.map((r) => [h.key, r.id, h.model] as const))

describe('the ends of a railing', () => {
  it('there are railings with a corner in them, and straight ones', () => {
    const lines = cases.map(([, id, m]) => lineOf(railOf(m, id)).length)
    expect(Math.max(...lines)).toBeGreaterThan(2)
  })

  it.each(cases)('%s %s: shorter at an end and back again', (_, id, m) => {
    for (const key of ['offsetStart', 'offsetEnd'] as const) {
      const p = param(m, id, key)
      expect(p, key).toBeDefined()
      const less = Math.max(p.min!, -0.3)
      const shorter = set(m, id, { [key]: less })
      if (!shorter.ok) throw new Error(JSON.stringify(shorter.refusal))
      expect(lengthOf(shorter.model, id)).toBeCloseTo(lengthOf(m, id) + less, 3)
      expect(lineOf(railOf(shorter.model, id)).length).toBe(lineOf(railOf(m, id)).length)
      // there is room now where there was a wall
      const back = param(shorter.model, id, key)
      expect(back.max!).toBeGreaterThan(-less - 0.06)
      const again = set(shorter.model, id, { [key]: -less > back.max! ? back.max! : -less })
      if (!again.ok) throw new Error(JSON.stringify(again.refusal))
      expect(lengthOf(again.model, id)).toBeGreaterThan(lengthOf(m, id) - 0.06)
      expect(set(m, id, { [key]: 40 }).ok && m.railings.some((r) => r.id === id && r.hostId)).toBe(false)
    }
  })

  it('its handles at both ends, one that says how long it is, and the wall it can be drawn to', () => {
    const [, id, m] = cases.find(([k]) => k === 'dom-w-mystkowie')!
    const s = sheet(m, id)
    expect(s.handles.map((h) => h.key)).toEqual(expect.arrayContaining(['start', 'end']))
    const short = set(m, id, { offsetEnd: Math.max(param(m, id, 'offsetEnd').min!, -0.4) })
    if (!short.ok) throw new Error('short')
    const end = sheet(short.model, id).handles.find((h) => h.key === 'end')!.axes[0]
    expect(end.guides?.some((g) => Math.abs(g.value - end.max!) < 0.005)).toBe(true)
    const long = param(short.model, id, 'length')
    expect(long.value as number).toBeGreaterThan(0.4)
  })
})
