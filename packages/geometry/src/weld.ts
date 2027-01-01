/**
 * One skin (OWNER, 1435: "aby nie było takich linii widocznych przecięć"). Every wall, storey, frame and finish is a mesh
 * of its own, and where two of them share an edge each has corners only where it needs them itself. A corner of one that
 * lies along the edge of the other is on that edge in arithmetic but not on a screen, which puts every point on a grid of
 * its own: the light behind shows through as a dashed line. Here each such corner becomes a corner of both, so whatever
 * touches along a line shares every point of it. No surface moves, none gains or loses anything.
 */
import type { CompiledMesh, CompiledScene, GeometryPart, Triangle, Vec3 } from './types.js'

/** What the skin of a house is made of. What is laid piece by piece keeps the corners it was made with. */
const SKIN: ReadonlySet<GeometryPart> = new Set<GeometryPart>([
  'WALL', 'WALL_REVEAL', 'SURFACE_REGION', 'WALL_PANEL', 'SLAB', 'ROOF', 'ROOF_PLANE', 'ROOF_TRIM', 'ROOF_REVEAL', 'BALCONY', 'TERRACE', 'PLATFORM', 'CHIMNEY', 'LINEAR_SOLID',
  'WINDOW_FRAME', 'WINDOW_MULLION', 'DOOR_FRAME', 'DOOR_LEAF', 'DOOR_PANEL', 'ROOFLIGHT_FRAME',
])
/** Two corners nearer than this are one, and a corner this near an edge is on it. */
const SAME_M = 1e-4
const CELL_M = 0.25
/** Corners each axis can count: a house and what stands round it. */
const SPAN = 4096

const cellOf = (v: number): number => Math.floor(v / CELL_M) + SPAN / 2
const keyOf = (i: number, j: number, k: number): number => (i * SPAN + j) * SPAN + k

/** The corners of one cell, and the last edge that looked into it. */
type Cell = { at: Vec3[]; seen: number }

class Corners {
  private readonly cells = new Map<number, Cell>()
  private asked = 0

  /** The corner at [p]: the one there already, when there is one. */
  add(p: Vec3): Vec3 {
    const [i1, j1, k1] = [high(p.x), high(p.y), high(p.z)]
    for (let i = low(p.x); i <= i1; i++) for (let j = low(p.y); j <= j1; j++) for (let k = low(p.z); k <= k1; k++) {
      const cell = this.cells.get(keyOf(i, j, k))
      if (cell) for (const c of cell.at) if (Math.abs(c.x - p.x) < SAME_M && Math.abs(c.y - p.y) < SAME_M && Math.abs(c.z - p.z) < SAME_M) return c
    }
    const key = keyOf(cellOf(p.x), cellOf(p.y), cellOf(p.z))
    const cell = this.cells.get(key)
    if (cell) cell.at.push(p)
    else this.cells.set(key, { at: [p], seen: 0 })
    return p
  }

  /** The corners between [a] and [b], from [a] on. */
  between(a: Vec3, b: Vec3): Vec3[] {
    const dx = b.x - a.x, dy = b.y - a.y, dz = b.z - a.z
    const length = Math.hypot(dx, dy, dz)
    if (length < 4 * SAME_M) return NONE
    const ux = dx / length, uy = dy / length, uz = dz / length
    let found: Array<{ t: number; p: Vec3 }> | null = null
    const turn = ++this.asked
    const steps = Math.ceil((length / CELL_M) * 2)
    for (let s = 0; s <= steps; s++) {
      const t = s / steps
      const x0 = a.x + dx * t, y0 = a.y + dy * t, z0 = a.z + dz * t
      const i1 = high(x0), j0 = low(y0), j1 = high(y0), k0 = low(z0), k1 = high(z0)
      for (let i = low(x0); i <= i1; i++) for (let j = j0; j <= j1; j++) for (let k = k0; k <= k1; k++) {
        const cell = this.cells.get(keyOf(i, j, k))
        if (!cell || cell.seen === turn) continue
        cell.seen = turn
        for (const p of cell.at) {
          const x = p.x - a.x, y = p.y - a.y, z = p.z - a.z
          const along = x * ux + y * uy + z * uz
          if (along < 2 * SAME_M || along > length - 2 * SAME_M) continue
          if (Math.abs(x - ux * along) < SAME_M && Math.abs(y - uy * along) < SAME_M && Math.abs(z - uz * along) < SAME_M) (found ??= []).push({ t: along, p })
        }
      }
    }
    if (!found) return NONE
    return found.sort((p, q) => p.t - q.t).map((f) => f.p)
  }
}

/** The cells a point may have a neighbour in: its own, and the next one when it stands at the border. */
const low = (v: number): number => cellOf(v - 2 * SAME_M)
const high = (v: number): number => cellOf(v + 2 * SAME_M)
const NONE: Vec3[] = []

const flat = (a: Vec3, b: Vec3, c: Vec3): boolean => {
  const [ux, uy, uz, vx, vy, vz] = [b.x - a.x, b.y - a.y, b.z - a.z, c.x - a.x, c.y - a.y, c.z - a.z]
  return Math.hypot(uy * vz - uz * vy, uz * vx - ux * vz, ux * vy - uy * vx) < 1e-9
}

/** The triangle with [along] its sides (a to b, b to c, c to a) as corners of its own. */
function parted(a: Vec3, b: Vec3, c: Vec3, along: readonly [Vec3[], Vec3[], Vec3[]], out: Triangle[]): void {
  const most = along[0].length >= along[1].length && along[0].length >= along[2].length ? 0 : along[1].length >= along[2].length ? 1 : 2
  if (along[most].length === 0) {
    if (!flat(a, b, c)) out.push({ a, b, c })
    return
  }
  const corners = [a, b, c]
  const [from, to, tip] = [corners[most], corners[(most + 1) % 3], corners[(most + 2) % 3]]
  // a fan from the corner across; the two outer blades keep what lies on the other two sides
  const way = [from, ...along[most], to]
  for (let i = 0; i + 1 < way.length; i++) parted(way[i], way[i + 1], tip, [[], i + 2 === way.length ? along[(most + 1) % 3] : [], i === 0 ? along[(most + 2) % 3] : []], out)
}

/** The compiler gives the same triangles for a thing that has not changed, in a record made anew: here it is the same record too. */
const records = new WeakMap<readonly Triangle[], CompiledMesh[]>()

function known(m: CompiledMesh): CompiledMesh {
  let list = records.get(m.triangles)
  if (!list) records.set(m.triangles, (list = []))
  const keys = Object.keys(m) as Array<keyof CompiledMesh>
  const was = list.find((k) => Object.keys(k).length === keys.length && keys.every((x) => k[x] === m[x] || (x === 'motion' && JSON.stringify(k[x]) === JSON.stringify(m[x]))))
  if (was) return was
  if (list.length > 3) list.length = 0
  list.push(m)
  return m
}

/** What a mesh was welded to, number by number, and what came of it: one that touches what it touched before is the one from before. */
const kept = new WeakMap<CompiledMesh, { way: number[]; mesh: CompiledMesh }>()

const alike = (a: readonly number[], b: readonly number[]): boolean => {
  if (a.length !== b.length) return false
  for (let i = 0; i < a.length; i++) if (a[i] !== b[i]) return false
  return true
}

/** The scene with every corner of its skin shared by all it touches. */
export function welded(given: CompiledScene): CompiledScene {
  const scene = { ...given, meshes: given.meshes.map(known) }
  const corners = new Corners()
  const one = new Map<Vec3, Vec3>()
  const own = (p: Vec3): Vec3 => {
    let q = one.get(p)
    if (!q) one.set(p, (q = corners.add(p)))
    return q
  }
  // what opens moves away from what it touched: it keeps its own corners
  const skin = scene.meshes.map((m) => (SKIN.has(m.part) && !m.motion ? m.triangles.map((t) => ({ a: own(t.a), b: own(t.b), c: own(t.c) })) : null))
  // the same edge is asked for from both its sides, and from every wall that has it
  const edges = new Map<Vec3, Map<Vec3, Vec3[]>>()
  const between = (a: Vec3, b: Vec3): Vec3[] => {
    const back = edges.get(b)?.get(a)
    if (back) return back.length > 1 ? [...back].reverse() : back
    let from = edges.get(a)
    if (!from) edges.set(a, (from = new Map()))
    let found = from.get(b)
    if (!found) from.set(b, (found = corners.between(a, b)))
    return found
  }
  let count = 0
  const meshes = scene.meshes.map((m, i): CompiledMesh => {
    const triangles = skin[i]
    if (!triangles) {
      count += m.triangles.length
      return m
    }
    const sides = triangles.map((t): readonly [Vec3[], Vec3[], Vec3[]] => [between(t.a, t.b), between(t.b, t.c), between(t.c, t.a)])
    const way: number[] = []
    triangles.forEach((t, n) => {
      way.push(t.a.x, t.a.y, t.a.z, t.b.x, t.b.y, t.b.z, t.c.x, t.c.y, t.c.z)
      for (const side of sides[n]) {
        way.push(side.length)
        for (const p of side) way.push(p.x, p.y, p.z)
      }
    })
    const was = kept.get(m)
    if (was && alike(was.way, way)) {
      count += was.mesh.triangles.length
      return was.mesh
    }
    const out: Triangle[] = []
    triangles.forEach((t, n) => parted(t.a, t.b, t.c, sides[n], out))
    count += out.length
    const mesh = { ...m, triangles: out }
    kept.set(m, { way, mesh })
    return mesh
  })
  return { ...scene, meshes, stats: { ...scene.stats, triangleCount: count } }
}
