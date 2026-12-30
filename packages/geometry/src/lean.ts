/**
 * A partition that leans: built plumb, then every point of it, of its openings and of what fills them goes sideways as
 * far as it is high. What ends on it goes along its own line to where the leaning face is.
 */
import type { CanonicalBuildingModel, Vec2, Vec3, Wall } from '@buildapp/model'
import type { CompiledMesh, MeshMotion } from './types.js'
import type { TopFunction } from './wall-compiler.js'

const slopeOf = (w: Wall): number => Math.tan(((w.leanDeg ?? 0) * Math.PI) / 180)

type Line = { a: Vec2; u: Vec2; n: Vec2; length: number }
const lineOf = (w: Wall): Line => {
  const [dx, dz] = [w.end.x - w.start.x, w.end.z - w.start.z]
  const length = Math.hypot(dx, dz)
  const u = { x: dx / length, z: dz / length }
  return { a: w.start, u, n: { x: u.z, z: -u.x }, length }
}

/** The top of a leaning wall: it goes up to what is over it where it ends up, not where it starts from. */
export function leaningTop(w: Wall, top: TopFunction): TopFunction {
  const k = slopeOf(w)
  if (k === 0) return top
  return (u, c) => {
    let h = top(u, c)
    for (let i = 0; i < 12; i++) h = (h + top(u, c - k * h)) / 2
    return h
  }
}

type Shift = (p: Vec3) => Vec3

/** The meshes with every leaning wall leant. */
export function leaned(meshes: readonly CompiledMesh[], model: CanonicalBuildingModel): CompiledMesh[] {
  const walls = model.walls.filter((w) => slopeOf(w) !== 0)
  if (walls.length === 0) return [...meshes]
  const shifts = new Map<string, Shift[]>()
  const add = (id: string, s: Shift): void => { shifts.set(id, [...(shifts.get(id) ?? []), s]) }
  for (const w of walls) {
    const l = lineOf(w)
    const y0 = (model.levels.find((x) => x.id === w.levelId)?.elevation ?? 0) + w.baseOffset
    const k = slopeOf(w)
    add(w.id, (p) => { const by = k * (p.y - y0); return { x: p.x + l.n.x * by, y: p.y, z: p.z + l.n.z * by } })
    for (const o of model.walls) {
      if (o.id === w.id || o.levelId !== w.levelId) continue
      const m = lineOf(o)
      const across = m.u.x * l.n.x + m.u.z * l.n.z
      if (Math.abs(across) < 0.3) continue
      for (const [end, way] of [[o.start, -1], [o.end, 1]] as const) {
        const [t, s] = [(end.x - l.a.x) * l.u.x + (end.z - l.a.z) * l.u.z, (end.x - l.a.x) * l.n.x + (end.z - l.a.z) * l.n.z]
        if (t < -0.02 || t > l.length + 0.02 || s > 0.08 || s < -w.thickness - 0.08) continue
        // the points of its end, as far along as that wall reaches
        const from = (way > 0 ? m.length : 0) - way * (w.thickness / Math.abs(across) + 0.08 + (o.thickness * Math.sqrt(Math.max(0, 1 - across * across))) / Math.abs(across))
        add(o.id, (p) => {
          const at = (p.x - m.a.x) * m.u.x + (p.z - m.a.z) * m.u.z
          if ((at - from) * way < 0) return p
          const by = (k * (p.y - y0)) / across
          return { x: p.x + m.u.x * by, y: p.y, z: p.z + m.u.z * by }
        })
      }
    }
  }
  return meshes.map((mesh) => {
    const list = shifts.get(mesh.hostWallId ?? mesh.objectId) ?? []
    if (list.length === 0) return mesh
    const go: Shift = (p) => list.reduce((q, s) => s(q), p)
    return { ...mesh, triangles: mesh.triangles.map((t) => ({ ...t, a: go(t.a), b: go(t.b), c: go(t.c) })), ...(mesh.motion ? { motion: moved(mesh.motion, go) } : {}) }
  })
}

/** A sash goes about the leaning hinge, a leaf along the leaning wall. */
function moved(m: MeshMotion, go: Shift): MeshMotion {
  const way = (at: Vec3, v: Vec3): Vec3 => { const [p, q] = [go(at), go({ x: at.x + v.x, y: at.y + v.y, z: at.z + v.z })]; return { x: q.x - p.x, y: q.y - p.y, z: q.z - p.z } }
  const unit = (v: Vec3): Vec3 => { const n = Math.hypot(v.x, v.y, v.z) || 1; return { x: v.x / n, y: v.y / n, z: v.z / n } }
  const turned = <R extends { origin: Vec3; axis: Vec3 }>(r: R): R => ({ ...r, origin: go(r.origin), axis: unit(way(r.origin, r.axis)) })
  return {
    ...m,
    ...(m.rotate ? { rotate: turned(m.rotate) } : {}),
    ...(m.alternate ? { alternate: { ...m.alternate, rotate: turned(m.alternate.rotate) } } : {}),
    ...(m.lever ? { lever: turned(m.lever) } : {}),
    ...(m.track ? { track: { ...m.track, origin: go(m.track.origin), up: unit(way(m.track.origin, m.track.up)) } } : {}),
  }
}
