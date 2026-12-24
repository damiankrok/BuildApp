import { describe, expect, it } from 'vitest'
import { findObject } from '@buildapp/model'
import { performEdit } from '../src/perform.js'
import { lineOfWall, pointAt } from '../src/plan.js'
import { lengthOf } from '../src/wall-push.js'
import { HOUSES } from './support/houses.js'

describe('a partition that closes no room', () => {
  it('begins at a wall that is touched and ends in the middle of the floor', () => {
    let made = 0
    let asked = 0
    for (const { key, model } of HOUSES) for (const w of model.walls.filter((x) => x.kind === 'INTERIOR' && lengthOf(x) > 1.5)) {
      const l = lineOfWall(w)
      const y = model.levels.find((v) => v.id === w.levelId)!.elevation
      // three centimetres inside the wall, as the app sends it, clear of its doors
      const free = [0.25, 0.5, 0.75].map((k) => k * lengthOf(w)).find((t) => !model.openings.some((o) => o.wallId === w.id && t > o.offset - 0.3 && t < o.offset + o.width + 0.3))
      if (free === undefined) continue
      const from = pointAt(l, free, -0.03)
      const to = pointAt(l, free, 1)
      if (!model.rooms.some((r) => r.levelId === w.levelId)) continue
      asked++
      const r = performEdit(model, { type: 'ADD', what: 'PARTITION', host: w.id, at: { x: from.x, y, z: from.z }, values: { x2: to.x, z2: to.z } }, asked)
      if (!r.ok) { expect(['WALLS_WOULD_CROSS', 'NO_ROOM', 'OVERLAPS', 'TOO_SMALL'], `${key} ${w.id}`).toContain(r.refusal.code); continue }
      const hit = findObject(r.model, r.select!)
      expect(hit?.kind, `${key} ${w.id}`).toBe('wall')
      expect((hit!.object as typeof w).levelId).toBe(w.levelId)
      made++
    }
    expect(asked).toBeGreaterThan(20)
    expect(made / asked).toBeGreaterThan(0.7)
  })
})
