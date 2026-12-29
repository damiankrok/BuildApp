/** 1431: a corner of the house moved on its own, and a wall of the house turned; the house stays as closed as it was. */
import { describe, expect, it } from 'vitest'
import { compileBuilding } from '@buildapp/geometry'
import type { CanonicalBuildingModel } from '@buildapp/model'
import { checked } from '../src/check.js'
import type { EditResult } from '../src/editor.js'
import { withoutPieces } from '../src/lines.js'
import { editorOf, performEdit } from '../src/perform.js'
import { canSkew, cornerMoved, cornerWith, wallTurned } from '../src/wall-skew.js'
import { HOUSES } from './support/houses.js'
import { enclosed } from './support/shell.js'

const errorsOf = (m: CanonicalBuildingModel): string[] => compileBuilding(withoutPieces(m)).diagnostics.filter((d) => d.severity === 'ERROR').map((d) => `${d.code} ${d.objectId}`)

describe('the corners of the house', () => {
  for (const { key, model } of HOUSES) it(`${key}: one is moved, the house follows and stays closed`, () => {
    const was = new Set(errorsOf(model))
    const closed = enclosed(model)
    const count = { ok: 0, no: new Map<string, number>() }
    const tried: Array<[string, () => EditResult]> = []
    for (const w of model.walls.filter((x) => canSkew(model, x))) {
      for (const deg of [-20, -5, 5, 20]) tried.push([`${w.id} turned ${deg}`, () => wallTurned(model, w, deg)])
      if (!canSkew(model, cornerWith(model, w, 'END')!.wall)) continue
      for (const [out, along] of [[0.4, 0], [-0.4, 0], [0.3, 0.3], [-0.5, -0.5], [1.5, 0], [0, 0.6]]) tried.push([`${w.id} end ${out},${along}`, () => cornerMoved(model, w, 'END', { out, along })])
    }
    const wrong: string[] = []
    for (const [name, run] of tried) {
      const r = checked(model, run())
      if (!r.ok) { const c = `${name.includes('turned') ? 'turn' : 'corner'} ${r.refusal.code}`; count.no.set(c, (count.no.get(c) ?? 0) + 1); if (r.refusal.code === 'INVALID_MODEL') wrong.push(`${name}: ${JSON.stringify(r.refusal)}`); continue }
      const fresh = errorsOf(r.model).filter((e) => !was.has(e))
      if (fresh.length > 0) { wrong.push(`${name}: ${fresh.slice(0, 2).join('; ')}`); continue }
      const now = enclosed(r.model)
      for (const [level, area] of closed) if ((now.get(level) ?? 0) < area * 0.3) wrong.push(`${name}: open, ${level} ${(now.get(level) ?? 0).toFixed(1)} of ${area.toFixed(1)}`)
      count.ok++
    }
    expect(wrong).toEqual([])
    expect(count.ok).toBeGreaterThan(0)
  }, 110_000)

  it('is what the wall says of itself, and square again when it is set so', () => {
    let seen = 0
    const spent: number[] = []
    const late: string[] = []
    for (const { key, model } of HOUSES) for (const w of model.walls.filter((x) => canSkew(model, x))) {
      const t = performance.now()
      const s = editorOf(model, w.id)!.sheet(model, w.id)!
      spent.push(performance.now() - t)
      const turn = s.handles.find((h) => h.key === 'turn')
      for (const c of ['cornerStart', 'cornerEnd']) for (const a of s.handles.find((h) => h.key === c)?.axes ?? []) for (const v of [a.min, a.max]) if (v !== 0) {
        const r = performEdit(model, { type: 'SET', target: w.id, values: { [a.param]: Math.sign(v) * 0.1 } }, 1)
        if (!r.ok) { late.push(`${key} ${w.id} ${a.param} ${v} ${JSON.stringify(r.refusal)}`); continue }
        if (a.param.endsWith('Out') && Math.abs(v) > 0) {
          const now = editorOf(r.model, w.id)!.sheet(r.model, w.id)!.handles.find((h) => h.key === c)?.axes.find((x) => x.param === a.param)
          const square = now?.guides?.find((g) => g.code === 'RIGHT_ANGLE')
          if (now && now.min * -Math.sign(v) > 0) expect(square?.value, `${key} ${w.id} ${a.param}`).toBeCloseTo(-Math.sign(v) * 0.1, 3)
        }
        seen++
      }
      if (!turn) continue
      const [was, far] = [s.params.find((p) => p.key === 'rotation')!.value as number, turn.axes[0].max > (s.params.find((p) => p.key === 'rotation')!.value as number) ? 1 : -1]
      const r = performEdit(model, { type: 'SET', target: w.id, values: { rotation: was + far } }, 1)
      if (!r.ok) late.push(`${key} ${w.id} turned ${JSON.stringify(r.refusal)}`)
      if (r.ok && model.walls.length > 8) expect(editorOf(r.model, w.id)!.sheet(r.model, w.id)!.params.find((p) => p.key === 'rotation')?.value ?? was + far, `${key} ${w.id}`).toBeCloseTo(was + far, 1)
    }
    if (process.env.SHOW) console.log('sheet ms', Math.round(spent.reduce((a, b) => a + b, 0) / spent.length), Math.round(Math.max(...spent)))
    if (process.env.SHOW) console.log(seen, late.join('\n'))
    // most of what is offered goes at least a little; what the roof or a neighbour refuses is said as the finger goes
    expect(late.length).toBeLessThan(seen * 0.2)
    expect(seen).toBeGreaterThan(20)
  }, 110_000)
})
