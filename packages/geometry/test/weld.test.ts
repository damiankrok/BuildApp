/** 1435: what touches along a line shares every corner on it, and nothing of the house has moved. */
import { loadModel } from '@buildapp/model'
import { readdirSync, readFileSync } from 'node:fs'
import { join, resolve } from 'node:path'
import { describe, expect, it } from 'vitest'
import { compileBuilding, welded, type CompiledMesh, type Triangle, type Vec3 } from '../src/index.js'

const DIR = resolve(import.meta.dirname, '../../../apps/android/app/scenes')
const FACES = new Set(['WALL', 'SURFACE_REGION', 'WALL_PANEL', 'ROOF_TRIM', 'BALCONY'])
const areaOf = (t: Triangle): number => {
  const [ux, uy, uz, vx, vy, vz] = [t.b.x - t.a.x, t.b.y - t.a.y, t.b.z - t.a.z, t.c.x - t.a.x, t.c.y - t.a.y, t.c.z - t.a.z]
  return Math.hypot(uy * vz - uz * vy, uz * vx - ux * vz, ux * vy - uy * vx) / 2
}
const volumeOf = (t: Triangle): number => (t.a.x * (t.b.y * t.c.z - t.b.z * t.c.y) + t.a.y * (t.b.z * t.c.x - t.b.x * t.c.z) + t.a.z * (t.b.x * t.c.y - t.b.y * t.c.x)) / 6
const sum = (m: CompiledMesh, f: (t: Triangle) => number): number => m.triangles.reduce((s, t) => s + f(t), 0)

/** Corners of a face that lie inside an edge of another triangle. */
function open(meshes: readonly CompiledMesh[]): number {
  const corners = new Map<string, Vec3>()
  const still = meshes.filter((m) => FACES.has(m.part) && !m.motion)
  for (const m of still) for (const t of m.triangles) for (const p of [t.a, t.b, t.c]) corners.set(`${p.x}|${p.y}|${p.z}`, p)
  // by the line they stand on, so a house takes a moment and not a minute
  const upright = new Map<string, Vec3[]>()
  for (const p of corners.values()) {
    const key = `${Math.round(p.x * 1000)}|${Math.round(p.z * 1000)}`
    upright.set(key, [...(upright.get(key) ?? []), p])
  }
  let n = 0
  for (const m of still) for (const t of m.triangles) for (const [a, b] of [[t.a, t.b], [t.b, t.c], [t.c, t.a]]) {
    if (Math.abs(a.x - b.x) > 1e-9 || Math.abs(a.z - b.z) > 1e-9) continue
    const [lo, hi] = [Math.min(a.y, b.y), Math.max(a.y, b.y)]
    for (const p of upright.get(`${Math.round(a.x * 1000)}|${Math.round(a.z * 1000)}`) ?? []) if (Math.abs(p.x - a.x) < 1e-6 && Math.abs(p.z - a.z) < 1e-6 && p.y > lo + 1e-3 && p.y < hi - 1e-3) n++
  }
  return n
}

describe('one skin', () => {
  it.each(readdirSync(DIR).filter((f) => f.endsWith('.model.json')))('%s', (file) => {
    const read = loadModel(readFileSync(join(DIR, file), 'utf8'))
    if (!read.ok) throw new Error(file)
    const before = compileBuilding(read.model)
    const after = welded(before)
    expect(after.meshes.length).toBe(before.meshes.length)
    before.meshes.forEach((m, i) => {
      const now = after.meshes[i]
      expect({ ...now, triangles: 0 }).toEqual({ ...m, triangles: 0 })
      expect(sum(now, areaOf)).toBeCloseTo(sum(m, areaOf), 2)
      expect(sum(now, volumeOf)).toBeCloseTo(sum(m, volumeOf), 2)
      if (m.motion) expect(now.triangles).toBe(m.triangles)
    })
    expect(open(before.meshes)).toBeGreaterThan(0)
    expect(open(after.meshes)).toBe(0)
    // done once, next to nothing is left to do
    const again = welded(after)
    expect(Math.abs(again.stats.triangleCount - after.stats.triangleCount)).toBeLessThanOrEqual(25)
    expect(after.stats.triangleCount).toBe(after.meshes.reduce((s, m) => s + m.triangles.length, 0))
  })
})
