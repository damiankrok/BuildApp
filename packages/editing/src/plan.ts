/**
 * Plan geometry of an edit: a line with its own axes, polygons whose edges move with it, and the union and difference of
 * polygons with right angles.
 */
import { polygonSignedArea, type PlanRect, type Vec2, type Wall } from '@buildapp/model'

export const near = (a: number, b: number, eps = 1e-6): boolean => Math.abs(a - b) <= eps
export const tidy = (v: number): number => {
  const r = Math.round(v * 1e6) / 1e6
  return Object.is(r, -0) ? 0 : r
}

/** A line in the plan: `t` along it from `o`, `s` out of it along `n`. */
export type Line = { o: Vec2; u: Vec2; n: Vec2 }

export function lineOfWall(w: Pick<Wall, 'start' | 'end'>): Line {
  const l = Math.hypot(w.end.x - w.start.x, w.end.z - w.start.z)
  const u = { x: (w.end.x - w.start.x) / l, z: (w.end.z - w.start.z) / l }
  // axis-parallel walls keep exact axes, so a point moved out and back is the same number
  for (const k of ['x', 'z'] as const) if (Math.abs(u[k]) < 1e-9) u[k] = 0
  if (u.x === 0) u.z = Math.sign(u.z)
  if (u.z === 0) u.x = Math.sign(u.x)
  return { o: w.start, u, n: { x: u.z, z: u.x === 0 ? 0 : -u.x } }
}

export const alongOf = (l: Line, p: Vec2): number => (p.x - l.o.x) * l.u.x + (p.z - l.o.z) * l.u.z
export const outOf = (l: Line, p: Vec2): number => (p.x - l.o.x) * l.n.x + (p.z - l.o.z) * l.n.z
export const pointAt = (l: Line, t: number, s: number): Vec2 => ({ x: l.o.x + l.u.x * t + l.n.x * s, z: l.o.z + l.u.z * t + l.n.z * s })
export const movedBy = (p: Vec2, d: Vec2, by = 1): Vec2 => ({ x: tidy(p.x + d.x * by), z: tidy(p.z + d.z * by) })
export const crossOf = (a: Vec2, b: Vec2): number => a.x * b.z - a.z * b.x
export const dotOf = (a: Vec2, b: Vec2): number => a.x * b.x + a.z * b.z

/** A rectangle's extent in the axes of a line. */
export function rectIn(l: Line, r: PlanRect): { t0: number; t1: number; s0: number; s1: number } {
  const c = [
    { x: r.minX, z: r.minZ },
    { x: r.maxX, z: r.maxZ },
  ]
  const t = c.map((p) => alongOf(l, p))
  const s = c.map((p) => outOf(l, p))
  return { t0: Math.min(...t), t1: Math.max(...t), s0: Math.min(...s), s1: Math.max(...s) }
}

export const rectMoved = (r: PlanRect, d: Vec2, by = 1): PlanRect => ({ minX: tidy(r.minX + d.x * by), maxX: tidy(r.maxX + d.x * by), minZ: tidy(r.minZ + d.z * by), maxZ: tidy(r.maxZ + d.z * by) })

/** The polygon without points that say nothing: doubled ones, those in the middle of an edge, and spikes of no width. */
export function cleaned(poly: readonly Vec2[], eps = 1e-5): Vec2[] {
  let p = [...poly]
  for (let again = true; again && p.length > 3; ) {
    again = false
    for (let i = 0; i < p.length; i++) {
      const a = p[(i + p.length - 1) % p.length]
      const b = p[i]
      const c = p[(i + 1) % p.length]
      const ab = { x: b.x - a.x, z: b.z - a.z }
      const bc = { x: c.x - b.x, z: c.z - b.z }
      const la = Math.hypot(ab.x, ab.z)
      const lb = Math.hypot(bc.x, bc.z)
      if (la < eps || lb < eps || Math.abs(crossOf(ab, bc)) / (la * lb) < 1e-7) {
        p = p.filter((_, k) => k !== i)
        again = true
        break
      }
    }
  }
  return p
}

/** Where an edge that runs on past the end of what moves is cut: the end itself, and by how much an inner edge is cut short of it. */
export type Run = { t0: number; t1: number; cut0: number; cut1: number }

/**
 * The polygon with the parts of its edges that lie along the line, between `s0` and `s1` out of it and within the runs,
 * moved out by [d]. An edge that runs on past a run is cut there; edges square to the line stretch. Null: nothing lay there.
 */
export function edgesMoved(poly: readonly Vec2[], l: Line, runs: readonly Run[], s0: number, s1: number, d: number, inner: (s: number) => boolean): Vec2[] | null {
  const n = poly.length
  const pieces: Array<Vec2[] | null> = []
  let any = false
  for (let i = 0; i < n; i++) {
    const p = poly[i]
    const q = poly[(i + 1) % n]
    const sp = outOf(l, p)
    const sq = outOf(l, q)
    pieces.push(null)
    if (Math.abs(sp - sq) > 1e-4 || sp < s0 || sp > s1) continue
    const tp = alongOf(l, p)
    const tq = alongOf(l, q)
    if (Math.abs(tp - tq) < 1e-6) continue
    const lo = Math.min(tp, tq)
    const hi = Math.max(tp, tq)
    const own: Array<{ a: number; b: number; moved: boolean }> = []
    let at = lo
    for (const r of runs) {
      // the ends of an edge stand a wall's thickness or a crack off the ends of the run: such an end goes along whole
      const c0 = inner(sp) ? r.cut0 : r.t0
      const c1 = inner(sp) ? r.cut1 : r.t1
      const a = lo > c0 - 0.12 ? lo : c0
      const b = hi < c1 + 0.12 ? hi : c1
      if (b - a < 0.02 || a >= hi || b <= lo) continue
      if (a > at + 1e-9) own.push({ a: at, b: a, moved: false })
      own.push({ a, b, moved: true })
      at = b
    }
    if (own.length === 0) continue
    if (at < hi - 1e-9) own.push({ a: at, b: hi, moved: false })
    any = true
    const forward = tq > tp
    const ordered = forward ? own : [...own].reverse()
    pieces[i] = ordered.flatMap((o) => {
      const from = forward ? o.a : o.b
      const to = forward ? o.b : o.a
      const s = o.moved ? sp + d : sp
      return [from, to].map((t) => {
        const w = pointAt(l, t, s)
        return { x: tidy(w.x), z: tidy(w.z) }
      })
    })
  }
  if (!any) return null
  const out: Vec2[] = []
  for (let i = 0; i < n; i++) {
    const own = pieces[i]
    if (own) out.push(...own)
    else if (!pieces[(i + n - 1) % n]) out.push(poly[i])
  }
  // the first point stays the first
  if (pieces[n - 1] && !pieces[0]) out.unshift(out.pop() as Vec2)
  return cleaned(out)
}

// --- right-angled polygons: union and difference -------------------------------------------------------------------

export type Region = { outer: Vec2[]; holes: Vec2[][] }

/** For every cell of the grid whose middles are at [xs] and [zs], row by row, whether it lies in [poly]. */
function cellsIn(poly: readonly Vec2[], xs: readonly number[], zs: readonly number[]): Uint8Array {
  const out = new Uint8Array(xs.length * zs.length)
  zs.forEach((z, row) => {
    const crossed: number[] = []
    for (let i = 0, j = poly.length - 1; i < poly.length; j = i++) {
      const a = poly[i]
      const b = poly[j]
      if (a.z > z !== b.z > z) crossed.push(((b.x - a.x) * (z - a.z)) / (b.z - a.z) + a.x)
    }
    if (crossed.length === 0) return
    crossed.sort((a, b) => a - b)
    let gone = 0
    for (let i = 0; i < xs.length; i++) {
      while (gone < crossed.length && crossed[gone] <= xs[i]) gone++
      out[row * xs.length + i] = (crossed.length - gone) & 1
    }
  })
  return out
}

export const isRightAngled = (poly: readonly Vec2[]): boolean => poly.every((p, i) => near(p.x, poly[(i + 1) % poly.length].x, 1e-4) || near(p.z, poly[(i + 1) % poly.length].z, 1e-4))

/**
 * The regions of the plan where [holds] is true, over the grid all the given polygons draw. Each is an outline with its
 * holes; neighbours that touch only at a point are apart.
 */
export function regionsWhere(polys: ReadonlyArray<readonly Vec2[]>, holds: (inPoly: boolean[]) => boolean): Region[] {
  const line = (values: number[]): number[] => {
    const v = [...values].sort((a, b) => a - b)
    return v.filter((x, i) => i === 0 || x - v[i - 1] > 1e-5)
  }
  const xs = line(polys.flatMap((p) => p.map((q) => q.x)))
  const zs = line(polys.flatMap((p) => p.map((q) => q.z)))
  const w = xs.length - 1
  const h = zs.length - 1
  if (w < 1 || h < 1) return []
  const cell = new Uint8Array(w * h)
  const middles = (v: number[]): number[] => v.slice(1).map((b, i) => (v[i] + b) / 2)
  const [mx, mz] = [middles(xs), middles(zs)]
  const covers = polys.map((p) => cellsIn(p, mx, mz))
  const own = polys.map(() => false)
  for (let k = 0; k < cell.length; k++) {
    for (let n = 0; n < covers.length; n++) own[n] = covers[n][k] === 1
    if (holds(own)) cell[k] = 1
  }
  const mark = new Int32Array(w * h)
  const out: Region[] = []
  let label = 0
  for (let start = 0; start < cell.length; start++) {
    if (!cell[start] || mark[start]) continue
    label++
    const stack = [start]
    mark[start] = label
    while (stack.length > 0) {
      const c = stack.pop() as number
      const i = c % w
      const j = (c - i) / w
      for (const [ni, nj] of [
        [i - 1, j],
        [i + 1, j],
        [i, j - 1],
        [i, j + 1],
      ]) {
        if (ni < 0 || nj < 0 || ni >= w || nj >= h) continue
        const k = nj * w + ni
        if (cell[k] && !mark[k]) {
          mark[k] = label
          stack.push(k)
        }
      }
    }
    // boundary edges with the region on their left, joined into rings
    const own = (i: number, j: number): boolean => i >= 0 && j >= 0 && i < w && j < h && mark[j * w + i] === label
    const next = new Map<string, Array<[number, number]>>()
    const edge = (a: [number, number], b: [number, number]): void => {
      const k = `${a[0]},${a[1]}`
      const list = next.get(k)
      if (list) list.push(b)
      else next.set(k, [b])
    }
    for (let j = 0; j < h; j++) {
      for (let i = 0; i < w; i++) {
        if (!own(i, j)) continue
        if (!own(i, j - 1)) edge([i, j], [i + 1, j])
        if (!own(i + 1, j)) edge([i + 1, j], [i + 1, j + 1])
        if (!own(i, j + 1)) edge([i + 1, j + 1], [i, j + 1])
        if (!own(i - 1, j)) edge([i, j + 1], [i, j])
      }
    }
    const rings: Vec2[][] = []
    while (next.size > 0) {
      const first = next.keys().next().value as string
      const ring: Array<[number, number]> = []
      let at = first.split(',').map(Number) as [number, number]
      let from: [number, number] | null = null
      for (;;) {
        const k = `${at[0]},${at[1]}`
        const list = next.get(k)
        if (!list) break
        // at a point where two corners meet, turn so that the ring stays with its own corner
        let pick = 0
        if (list.length > 1 && from) {
          const dx = at[0] - from[0]
          const dz = at[1] - from[1]
          pick = list.findIndex((b) => Math.sign(dx) * (b[1] - at[1]) - Math.sign(dz) * (b[0] - at[0]) > 0)
          if (pick < 0) pick = 0
        }
        const [to] = list.splice(pick, 1)
        if (list.length === 0) next.delete(k)
        ring.push(at)
        from = at
        at = to
        if (`${at[0]},${at[1]}` === first) break
      }
      rings.push(cleaned(ring.map(([i, j]) => ({ x: tidy(xs[i]), z: tidy(zs[j]) }))))
    }
    const outer = rings.reduce((a, b) => (Math.abs(polygonSignedArea(a)) >= Math.abs(polygonSignedArea(b)) ? a : b))
    out.push({ outer, holes: rings.filter((r) => r !== outer && r.length >= 4) })
  }
  return out
}

/** Whether the outline touches itself: a corner on another edge. Such a polygon has an area but no inside to lay out. */
export function touchesItself(poly: readonly Vec2[]): boolean {
  const n = poly.length
  for (let i = 0; i < n; i++) {
    const p = poly[i]
    for (let k = 0; k < n; k++) {
      if (k === i || (k + 1) % n === i) continue
      const a = poly[k]
      const b = poly[(k + 1) % n]
      const l = Math.hypot(b.x - a.x, b.z - a.z)
      if (l < 1e-9) return true
      const t = ((p.x - a.x) * (b.x - a.x) + (p.z - a.z) * (b.z - a.z)) / (l * l)
      if (t > -1e-6 && t < 1 + 1e-6 && Math.abs(crossOf({ x: b.x - a.x, z: b.z - a.z }, { x: p.x - a.x, z: p.z - a.z })) / l < 1e-5) return true
    }
  }
  return false
}

export const regionArea = (r: Region): number => Math.abs(polygonSignedArea(r.outer)) - r.holes.reduce((a, h) => a + Math.abs(polygonSignedArea(h)), 0)

export const rectPolygon = (l: Line, t0: number, t1: number, s0: number, s1: number): Vec2[] => {
  const p = [pointAt(l, t0, s0), pointAt(l, t1, s0), pointAt(l, t1, s1), pointAt(l, t0, s1)].map((q) => ({ x: tidy(q.x), z: tidy(q.z) }))
  return polygonSignedArea(p) >= 0 ? p : p.reverse()
}

export const parallel2 = (a: Line, b: Line): boolean => Math.abs(crossOf(a.u, b.u)) < 1e-6
