/**
 * v3.55 stage E: the house stands on ONE base. A general rule over what the model states, for every house.
 *
 * Seen from a low angle, a house whose ground floor is several pieces — the slab of each body, each terrace — each
 * with its own thickness, reads as a floor that "splits underneath": steps of a couple of centimetres between the
 * pieces' undersides, and nothing under the gaps between them (a frame leg, a recess). The rule:
 *
 * 1. Every ground piece (a slab on the lowest level at its floor, a terrace with a PLINTH edge) is deepened to the
 *    deepest piece's underside, so all undersides lie in one plane. Tops never move: what is walked on is unchanged.
 * 2. (v3.55.2, OWNER: one layer, made right — not a second one under it) What stands on the ground — an exterior
 *    wall of the ground level, a gable frame's leg — with no ground piece under it is a hole in that layer: the piece
 *    beside it is carried on under it (its top hidden under what stands there), so the layer has no gaps. Only where
 *    the piece stays one simple axis-aligned ring; otherwise the hole is left and said.
 */
import { validateModel, type CanonicalBuildingModel, type Vec2 } from '@buildapp/model'

const r6 = (v: number): number => Math.round(v * 1e6) / 1e6

export type GroundBase = { deepened: string[]; filled?: string[]; datum?: number; why: string }

function axisAligned(poly: readonly Vec2[]): boolean {
  return poly.every((a, i) => {
    const b = poly[(i + 1) % poly.length]
    return Math.abs(a.x - b.x) < 1e-6 || Math.abs(a.z - b.z) < 1e-6
  })
}

function inside(p: Vec2, poly: readonly Vec2[]): boolean {
  let c = false
  for (let i = 0, j = poly.length - 1; i < poly.length; j = i++) {
    const a = poly[i]
    const b = poly[j]
    if (a.z > p.z !== b.z > p.z && p.x < ((b.x - a.x) * (p.z - a.z)) / (b.z - a.z) + a.x) c = !c
  }
  return c
}

/** The union of axis-aligned polygons as one counter-clockwise simple ring (x right, z down the page), or undefined. */
export function orthogonalUnion(polys: ReadonlyArray<readonly Vec2[]>): Vec2[] | undefined {
  // Coordinates closer than a millimetre are one line (two outlines drawn to the same face), or the union would
  // carry slivers a fraction of a millimetre wide; each cluster is represented by its first (lowest) value.
  const lines = (vs: number[]): number[] => {
    const sorted = [...vs].sort((a, b) => a - b)
    const out: number[] = []
    for (const v of sorted) if (out.length === 0 || v - out[out.length - 1] >= 0.001) out.push(v)
    return out
  }
  const xs = lines(polys.flatMap((p) => p.map((q) => q.x)))
  const zs = lines(polys.flatMap((p) => p.map((q) => q.z)))
  const nx = xs.length - 1
  const nz = zs.length - 1
  if (nx < 1 || nz < 1) return undefined
  const fill: boolean[] = []
  const at = (i: number, j: number): boolean => i >= 0 && j >= 0 && i < nx && j < nz && fill[j * nx + i]
  for (let j = 0; j < nz; j++)
    for (let i = 0; i < nx; i++) {
      const c = { x: (xs[i] + xs[i + 1]) / 2, z: (zs[j] + zs[j + 1]) / 2 }
      fill[j * nx + i] = polys.some((p) => inside(c, p))
    }
  // Boundary edges between a filled and an empty cell, directed with the filled cell on the left (x right, z up in
  // the edge's own sense): keyed by start grid node.
  const next = new Map<string, Array<[number, number]>>()
  const add = (i0: number, j0: number, i1: number, j1: number): void => {
    const k = `${i0},${j0}`
    const list = next.get(k) ?? []
    list.push([i1, j1])
    next.set(k, list)
  }
  let edges = 0
  for (let j = 0; j < nz; j++)
    for (let i = 0; i < nx; i++) {
      if (!at(i, j)) continue
      if (!at(i, j - 1)) (add(i + 1, j, i, j), edges++)
      if (!at(i + 1, j)) (add(i + 1, j + 1, i + 1, j), edges++)
      if (!at(i, j + 1)) (add(i, j + 1, i + 1, j + 1), edges++)
      if (!at(i - 1, j)) (add(i, j, i, j + 1), edges++)
    }
  if (edges === 0) return undefined
  // A node with two outgoing edges is a pinch (two pieces touching at a corner): not one simple ring.
  for (const v of next.values()) if (v.length !== 1) return undefined
  const [startKey] = next.keys()
  const ring: Array<[number, number]> = []
  let key = startKey
  for (let n = 0; n <= edges; n++) {
    const [i, j] = key.split(',').map(Number)
    ring.push([i, j])
    const to = next.get(key)?.[0]
    if (!to) return undefined
    key = `${to[0]},${to[1]}`
    if (key === startKey) break
  }
  if (ring.length !== edges) return undefined // more than one loop (a hole or a second piece)
  // Drop collinear nodes.
  const pts = ring.map(([i, j]) => ({ x: xs[i], z: zs[j] }))
  const out = pts.filter((p, k) => {
    const a = pts[(k + pts.length - 1) % pts.length]
    const b = pts[(k + 1) % pts.length]
    return !((Math.abs(a.x - p.x) < 1e-9 && Math.abs(b.x - p.x) < 1e-9) || (Math.abs(a.z - p.z) < 1e-9 && Math.abs(b.z - p.z) < 1e-9))
  })
  return out.length >= 4 ? out : undefined
}

export function unifyGroundBase(model: CanonicalBuildingModel): { model: CanonicalBuildingModel; base: GroundBase } {
  const none = (why: string) => ({ model, base: { deepened: [], why } })
  if (model.levels.length === 0) return none('no levels')
  const ground = [...model.levels].sort((a, b) => a.elevation - b.elevation)[0]
  const slabs = model.slabs.filter((s) => s.levelId === ground.id && Math.abs(s.topOffset) <= 0.05)
  const terraces = model.terraces.filter((t) => t.levelId === ground.id && t.edge === 'PLINTH' && Math.abs(t.topOffset) <= 0.05)
  if (slabs.length + terraces.length < 2) return none('the ground floor is one piece')
  const bottomOf = (top: number, t: number): number => ground.elevation + top - t
  const datum = Math.min(...slabs.map((s) => bottomOf(s.topOffset, s.thickness)), ...terraces.map((t) => bottomOf(t.topOffset, t.thickness)))
  const deepened: string[] = []
  const deepen = <T extends { id: string; topOffset: number; thickness: number }>(x: T): T => {
    const t = r6(ground.elevation + x.topOffset - datum)
    if (Math.abs(t - x.thickness) < 1e-6) return x
    deepened.push(x.id)
    return { ...x, thickness: t }
  }
  let next: CanonicalBuildingModel = {
    ...model,
    slabs: model.slabs.map((s) => (slabs.includes(s) ? deepen(s) : s)),
    terraces: model.terraces.map((t) => (terraces.includes(t) ? deepen(t) : t)),
  }
  // v3.55.2: no second layer. What stands on the ground (an exterior wall of the ground level, a gable frame's leg)
  // and has no ground piece under it is a hole in the base, seen from any low angle: the ground piece beside it is
  // carried on under it (its top hidden under what stands there), so the base is one layer with no gaps.
  const rect = (a: Vec2, b: Vec2, t: number, u0 = 0, u1?: number): Vec2[] => {
    const L = Math.hypot(b.x - a.x, b.z - a.z)
    const ux = (b.x - a.x) / L
    const uz = (b.z - a.z) / L
    const e = u1 ?? L
    const bx = -uz * t
    const bz = ux * t
    const p0 = { x: a.x + ux * u0, z: a.z + uz * u0 }
    const p1 = { x: a.x + ux * e, z: a.z + uz * e }
    const xs = [p0.x, p1.x, p0.x + bx, p1.x + bx]
    const zs = [p0.z, p1.z, p0.z + bz, p1.z + bz]
    const x0 = Math.min(...xs)
    const x1 = Math.max(...xs)
    const z0 = Math.min(...zs)
    const z1 = Math.max(...zs)
    return [{ x: x0, z: z0 }, { x: x1, z: z0 }, { x: x1, z: z1 }, { x: x0, z: z1 }]
  }
  const standing: Vec2[][] = [
    ...model.walls.filter((w) => w.levelId === ground.id && w.kind === 'EXTERIOR' && w.baseOffset <= 0.05).map((w) => rect(w.start, w.end, w.thickness)),
    ...model.wallPanels
      .filter((p) => p.role === 'GABLE_FRAME')
      .flatMap((p) => {
        // each leg: a run of the bottom profile at the ground
        const out: Vec2[][] = []
        const at = p.bottom
        let i = 0
        while (i < at.length) {
          if (at[i].y > ground.elevation + 0.05) { i += 1; continue }
          let j = i
          while (j + 1 < at.length && at[j + 1].y <= ground.elevation + 0.05) j += 1
          if (at[j].u - at[i].u > 0.01) out.push(rect(p.start, p.end, p.thickness, at[i].u, at[j].u))
          i = j + 1
        }
        return out
      }),
  ]
  const pieces = [
    ...terraces.map((t) => ({ kind: 'terrace' as const, id: t.id, polygon: t.polygon as Vec2[] })),
    ...slabs.map((s) => ({ kind: 'slab' as const, id: s.id, polygon: s.polygon as Vec2[] })),
  ]
  const covered = (c: Vec2): boolean => pieces.some((q) => inside(c, q.polygon))
  const filled: string[] = []
  for (const r of standing) {
    if (!pieces.every((q) => axisAligned(q.polygon))) break
    // the parts of the footprint no piece covers, cell by cell on the coordinates of the footprint and the pieces
    const xs = [...new Set([...r.map((q) => q.x), ...pieces.flatMap((q) => q.polygon.map((v) => v.x))])].sort((a, b) => a - b)
    const zs = [...new Set([...r.map((q) => q.z), ...pieces.flatMap((q) => q.polygon.map((v) => v.z))])].sort((a, b) => a - b)
    const [rx0, rx1] = [Math.min(...r.map((q) => q.x)), Math.max(...r.map((q) => q.x))]
    const [rz0, rz1] = [Math.min(...r.map((q) => q.z)), Math.max(...r.map((q) => q.z))]
    const holes: Vec2[][] = []
    for (let i = 0; i + 1 < xs.length; i++)
      for (let j = 0; j + 1 < zs.length; j++) {
        if (xs[i] < rx0 - 1e-9 || xs[i + 1] > rx1 + 1e-9 || zs[j] < rz0 - 1e-9 || zs[j + 1] > rz1 + 1e-9) continue
        if (xs[i + 1] - xs[i] < 0.001 || zs[j + 1] - zs[j] < 0.001) continue
        const c = { x: (xs[i] + xs[i + 1]) / 2, z: (zs[j] + zs[j + 1]) / 2 }
        if (!covered(c)) holes.push([{ x: xs[i], z: zs[j] }, { x: xs[i + 1], z: zs[j] }, { x: xs[i + 1], z: zs[j + 1] }, { x: xs[i], z: zs[j + 1] }])
      }
    if (holes.length === 0) continue
    // the first piece (terraces before slabs) that takes the holes and stays one simple ring
    for (const q of pieces) {
      const ring = orthogonalUnion([q.polygon, ...holes])
      if (!ring) continue
      q.polygon = ring.map((v) => ({ x: r6(v.x), z: r6(v.z) }))
      if (!filled.includes(q.id)) filled.push(q.id)
      break
    }
  }
  const polygonOf = new Map(pieces.map((q) => [q.id, q.polygon]))
  next = {
    ...next,
    slabs: next.slabs.map((s) => (filled.includes(s.id) ? { ...s, polygon: polygonOf.get(s.id) ?? s.polygon } : s)),
    terraces: next.terraces.map((t) => (filled.includes(t.id) ? { ...t, polygon: polygonOf.get(t.id) ?? t.polygon } : t)),
  }
  const check = validateModel(next)
  if (!check.ok) return none(`the base would leave the model invalid: ${check.issues.find((i) => i.severity === 'ERROR')?.message ?? ''}`)
  return { model: check.model ?? next, base: { deepened, filled, datum: r6(datum), why: `undersides levelled${filled.length > 0 ? `; ${filled.join(', ')} carried on under what stands on the ground beside them` : ''}` } }
}
