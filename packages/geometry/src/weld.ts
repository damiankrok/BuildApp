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

type Corner = { p: Vec3 }

class Corners {
  private readonly cells = new Map<number, Corner[]>()

  /** The corner at [p]: the one there already, when there is one. */
  add(p: Vec3): Vec3 {
    for (const i of around(p.x)) for (const j of around(p.y)) for (const k of around(p.z)) {
      for (const c of this.cells.get(keyOf(i, j, k)) ?? []) if (Math.abs(c.p.x - p.x) < SAME_M && Math.abs(c.p.y - p.y) < SAME_M && Math.abs(c.p.z - p.z) < SAME_M) return c.p
    }
    const key = keyOf(cellOf(p.x), cellOf(p.y), cellOf(p.z))
    const cell = this.cells.get(key)
    if (cell) cell.push({ p })
    else this.cells.set(key, [{ p }])
    return p
  }

  /** The corners between [a] and [b], from [a] on. */
  between(a: Vec3, b: Vec3): Vec3[] {
    const [dx, dy, dz] = [b.x - a.x, b.y - a.y, b.z - a.z]
    const length = Math.hypot(dx, dy, dz)
    if (length < 4 * SAME_M) return []
    const [ux, uy, uz] = [dx / length, dy / length, dz / length]
    const found: Array<{ t: number; p: Vec3 }> = []
    const seen = new Set<number>()
    const steps = Math.ceil((length / CELL_M) * 2)
    for (let s = 0; s <= steps; s++) {
      const t = s / steps
      for (const i of around(a.x + dx * t)) for (const j of around(a.y + dy * t)) for (const k of around(a.z + dz * t)) {
        const key = keyOf(i, j, k)
        if (seen.has(key)) continue
        seen.add(key)
        for (const { p } of this.cells.get(key) ?? []) {
          const [x, y, z] = [p.x - a.x, p.y - a.y, p.z - a.z]
          const along = x * ux + y * uy + z * uz
          if (along < 2 * SAME_M || along > length - 2 * SAME_M) continue
          if (Math.abs(x - ux * along) < SAME_M && Math.abs(y - uy * along) < SAME_M && Math.abs(z - uz * along) < SAME_M) found.push({ t: along, p })
        }
      }
    }
    return found.sort((p, q) => p.t - q.t).map((f) => f.p)
  }
}

/** The cells a point may have a neighbour in: its own, and the next one when it stands at the border. */
function around(v: number): number[] {
  const own = cellOf(v)
  const [low, high] = [cellOf(v - 2 * SAME_M), cellOf(v + 2 * SAME_M)]
  return low === high ? [own] : [low, high]
}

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

/** The scene with every corner of its skin shared by all it touches. */
export function welded(scene: CompiledScene): CompiledScene {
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
  const known = new Map<Vec3, Map<Vec3, Vec3[]>>()
  const between = (a: Vec3, b: Vec3): Vec3[] => {
    const back = known.get(b)?.get(a)
    if (back) return back.length > 1 ? [...back].reverse() : back
    let from = known.get(a)
    if (!from) known.set(a, (from = new Map()))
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
    const out: Triangle[] = []
    for (const t of triangles) parted(t.a, t.b, t.c, [between(t.a, t.b), between(t.b, t.c), between(t.c, t.a)], out)
    count += out.length
    return { ...m, triangles: out }
  })
  return { ...scene, meshes, stats: { ...scene.stats, triangleCount: count } }
}
