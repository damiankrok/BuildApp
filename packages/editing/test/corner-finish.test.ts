/** 1434: a finish chosen for one side of a house reaches its corners, over the ends of the walls round them. */
import { compileBuilding, triangleNormal } from '@buildapp/geometry'
import { describe, expect, it } from 'vitest'
import { performEdit } from '../src/perform.js'
import { lineOfWall } from '../src/plan.js'
import { HOUSES } from './support/houses.js'

describe('a side of a house in another finish', () => {
  it.each(HOUSES.map((h) => [h.key, h.model] as const))('%s: nothing of the old one is left in the plane of the wall', (_, model) => {
    const wall = model.walls.filter((w) => w.kind === 'EXTERIOR').reduce((a, b) => (Math.hypot(a.end.x - a.start.x, a.end.z - a.start.z) >= Math.hypot(b.end.x - b.start.x, b.end.z - b.start.z) ? a : b))
    const done = performEdit(model, { type: 'SET', target: wall.id, values: { scope: 'FACADE', finish: 'BRICK', colour: '#a5563c' } }, 1)
    if (!done.ok) throw new Error(JSON.stringify(done))
    const line = lineOfWall(wall)
    const sides = new Set(done.model.walls.filter((w) => w.kind === 'EXTERIOR' && w.levelId === wall.levelId).map((w) => w.id))
    const meshes = compileBuilding(done.model).meshes.filter((m) => m.part === 'WALL' && sides.has(m.objectId))
    const finish = (id: string | undefined) => done.model.materials.find((m) => m.id === id)?.finishClass
    for (const m of meshes) {
      const inPlane = m.triangles.filter((t) => triangleNormal(t).x * line.n.x + triangleNormal(t).z * line.n.z > 0 && [t.a, t.b, t.c].every((p) => Math.abs((p.x - line.o.x) * line.n.x + (p.z - line.o.z) * line.n.z) < 1e-6))
      if (inPlane.length > 0) expect(finish(m.materialId), m.objectId).toBe('BRICK')
    }
    // nor is a strip of boards left over a part of it
    const facade = new Set(done.model.walls.filter((w) => w.kind === 'EXTERIOR' && lineOfWall(w).n.x * line.n.x + lineOfWall(w).n.z * line.n.z > 0.999).map((w) => w.id))
    for (const r of done.model.surfaceRegions) if (facade.has(r.hostId) && r.face === 'OUTER' && !r.layer) expect(finish(r.materialId), r.id).toBe('BRICK')
  })

  it.each(HOUSES.map((h) => [h.key, h.model] as const))('%s: the room behind it keeps its walls', (_, model) => {
    const wall = model.walls.filter((w) => w.kind === 'EXTERIOR' && model.walls.some((x) => x.kind === 'INTERIOR' && x.levelId === w.levelId)).reduce((a, b) => (Math.hypot(a.end.x - a.start.x, a.end.z - a.start.z) >= Math.hypot(b.end.x - b.start.x, b.end.z - b.start.z) ? a : b))
    const done = performEdit(model, { type: 'SET', target: wall.id, values: { scope: 'THIS', finish: 'BRICK', colour: '#a5563c' } }, 1)
    if (!done.ok) throw new Error(JSON.stringify(done))
    const line = lineOfWall(wall)
    const parts = compileBuilding(done.model).meshes.filter((m) => m.part === 'WALL' && m.objectId === wall.id)
    const room = parts.filter((m) => m.triangles.some((t) => triangleNormal(t).x * line.n.x + triangleNormal(t).z * line.n.z < 0 && [t.a, t.b, t.c].every((p) => Math.abs((line.o.x - p.x) * line.n.x + (line.o.z - p.z) * line.n.z - wall.thickness) < 1e-6)))
    expect(room.length).toBeGreaterThan(0)
    for (const m of room) expect(done.model.materials.find((x) => x.id === m.materialId)?.finishClass, m.materialId).not.toBe('BRICK')
  })
})
