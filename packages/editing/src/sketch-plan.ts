/** Plan polygons of a sketch: as the owner's finger left them, put in order. Anticlockwise with x to the right and z up the sheet. */
import type { Vec2 } from '@buildapp/model'
import { tidy } from './plan.js'

export const signedArea = (ring: readonly Vec2[]): number => ring.reduce((n, p, i) => { const q = ring[(i + 1) % ring.length]; return n + p.x * q.z - q.x * p.z }, 0) / 2
export const areaOf = (ring: readonly Vec2[]): number => Math.abs(signedArea(ring))

/** Without repeated points and points on a straight line, anticlockwise. */
export function ringOf(points: readonly Vec2[]): Vec2[] {
  let out = points.map((p) => ({ x: tidy(p.x), z: tidy(p.z) }))
  for (let again = true; again && out.length > 2; ) {
    again = false
    for (let i = 0; i < out.length; i++) {
      const [a, b, c] = [out[(i + out.length - 1) % out.length], out[i], out[(i + 1) % out.length]]
      const [l, m] = [Math.hypot(b.x - a.x, b.z - a.z), Math.hypot(c.x - b.x, c.z - b.z)]
      if (l < 0.02 || m < 0.02 || Math.abs((b.x - a.x) * (c.z - b.z) - (b.z - a.z) * (c.x - b.x)) < 0.002 * l * m) {
        out = out.filter((_, k) => k !== i)
        again = true
        break
      }
    }
  }
  return signedArea(out) < 0 ? out.reverse() : out
}

export function isSimple(ring: readonly Vec2[]): boolean {
  const n = ring.length
  if (n < 3) return false
  const side = (a: Vec2, b: Vec2, c: Vec2): number => (b.x - a.x) * (c.z - a.z) - (b.z - a.z) * (c.x - a.x)
  for (let i = 0; i < n; i++) {
    for (let j = i + 1; j < n; j++) {
      if (j === i + 1 || (i === 0 && j === n - 1)) continue
      const [a, b, c, d] = [ring[i], ring[(i + 1) % n], ring[j], ring[(j + 1) % n]]
      const apart = (k: 'x' | 'z'): boolean => Math.max(a[k], b[k]) < Math.min(c[k], d[k]) - 1e-6 || Math.max(c[k], d[k]) < Math.min(a[k], b[k]) - 1e-6
      // sides on one line cross nowhere unless they lie on each other
      if (!apart('x') && !apart('z') && side(a, b, c) * side(a, b, d) <= 1e-9 && side(c, d, a) * side(c, d, b) <= 1e-9) return false
    }
  }
  return true
}

/** The ring [by] metres further in, every side parallel to itself; out for a number under zero. */
export function inside(ring: readonly Vec2[], by: number): Vec2[] {
  const sides = ring.map((a, i) => {
    const b = ring[(i + 1) % ring.length]
    const l = Math.hypot(b.x - a.x, b.z - a.z)
    const u = { x: (b.x - a.x) / l, z: (b.z - a.z) / l }
    return { p: { x: a.x - u.z * by, z: a.z + u.x * by }, u }
  })
  return ring.map((_, i) => {
    const [s, t] = [sides[(i + ring.length - 1) % ring.length], sides[i]]
    const k = s.u.x * t.u.z - s.u.z * t.u.x
    const d = ((t.p.x - s.p.x) * t.u.z - (t.p.z - s.p.z) * t.u.x) / k
    return { x: tidy(s.p.x + s.u.x * d), z: tidy(s.p.z + s.u.z * d) }
  })
}
