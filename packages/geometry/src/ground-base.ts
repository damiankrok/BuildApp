/**
 * v3.55 stage E: the house stands on ONE base. A general rule over what the model states, for every house.
 *
 * Seen from a low angle, a house whose ground floor is several pieces — the slab of each body, each terrace — each
 * with its own thickness, reads as a floor that "splits underneath": steps of a couple of centimetres between the
 * pieces' undersides, and nothing under the gaps between them (a frame leg, a recess). The rule:
 *
 * 1. Every ground piece (a slab on the lowest level at its floor, a terrace with a PLINTH edge) is deepened to the
 *    deepest piece's underside, so all undersides lie in one plane. Tops never move: what is walked on is unchanged.
 * 2. Under them, one PLINTH platform over the union of their outlines and of the ground walls' and gable frames'
 *    footprints: one solid, one material, the base the house stands on. Built only when the union is one simple
 *    ring of axis-aligned edges (computed exactly on the pieces' own coordinates); otherwise step 1 alone.
 */
import { validateModel, type CanonicalBuildingModel, type Material, type Platform, type Vec2 } from '@buildapp/model'

export const PLINTH_DEPTH_M = 0.25
export const PLINTH_MATERIAL: Material = { id: 'mat-plinth', name: 'Plinth', color: '#77746e', note: 'v3.55 ground base: a display assumption (the sources draw no plinth colour)' }

const r6 = (v: number): number => Math.round(v * 1e6) / 1e6

export type GroundBase = { deepened: string[]; plinthId?: string; datum?: number; why: string }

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
  if (model.platforms.some((p) => p.role === 'PLINTH' && p.levelId === ground.id)) return none('the model already states a plinth')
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
  // The plinth's outline: the ground pieces, the ground walls and anything standing on the ground in a gable frame.
  const rect = (a: Vec2, b: Vec2, t: number): Vec2[] => {
    const L = Math.hypot(b.x - a.x, b.z - a.z)
    const bx = (-(b.z - a.z) / L) * t
    const bz = ((b.x - a.x) / L) * t
    const xs = [a.x, b.x, a.x + bx, b.x + bx]
    const zs = [a.z, b.z, a.z + bz, b.z + bz]
    const x0 = Math.min(...xs)
    const x1 = Math.max(...xs)
    const z0 = Math.min(...zs)
    const z1 = Math.max(...zs)
    return [{ x: x0, z: z0 }, { x: x1, z: z0 }, { x: x1, z: z1 }, { x: x0, z: z1 }]
  }
  const outlines: Vec2[][] = [
    ...slabs.map((s) => s.polygon),
    ...terraces.map((t) => t.polygon),
    ...model.walls.filter((w) => w.levelId === ground.id && w.kind === 'EXTERIOR' && w.baseOffset <= 0.05).map((w) => rect(w.start, w.end, w.thickness)),
    ...model.wallPanels.filter((p) => p.role === 'GABLE_FRAME' && Math.min(...p.bottom.map((q) => q.y)) <= ground.elevation + 0.05).map((p) => rect(p.start, p.end, p.thickness)),
  ]
  const union = outlines.every(axisAligned) ? orthogonalUnion(outlines) : undefined
  let plinthId: string | undefined
  if (union) {
    plinthId = `${ground.id}:plinth`
    const plinth: Platform = {
      id: plinthId,
      name: 'Plinth',
      levelId: ground.id,
      role: 'PLINTH',
      polygon: union.map((p) => ({ x: r6(p.x), z: r6(p.z) })),
      topOffset: r6(datum - ground.elevation),
      thickness: PLINTH_DEPTH_M,
      materialId: PLINTH_MATERIAL.id,
      evidence: { status: 'ASSUMED', interpretation: 'one base under the ground floor\'s pieces, walls and frames (v3.55 ground base rule); its depth and colour are display assumptions' },
    }
    next = {
      ...next,
      platforms: [...next.platforms, plinth],
      materials: next.materials.some((m) => m.id === PLINTH_MATERIAL.id) ? next.materials : [...next.materials, PLINTH_MATERIAL],
    }
  }
  const check = validateModel(next)
  if (!check.ok) return none(`the base would leave the model invalid: ${check.issues.find((i) => i.severity === 'ERROR')?.message ?? ''}`)
  return { model: check.model ?? next, base: { deepened, plinthId, datum: r6(datum), why: union ? 'undersides levelled and one plinth under the union' : 'undersides levelled; the outline is not one axis-aligned ring, so no plinth' } }
}
