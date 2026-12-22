/**
 * Whether the house is closed: each storey cut a little over its floor, and what the outside can reach through a gap
 * between the outside walls. A window or a door is a wall here; only a wall that does not meet the next one lets it in.
 */
import { nominalExtent, resolveWallTopology, wallPhysicalFootprint, type CanonicalBuildingModel, type Vec2 } from '@buildapp/model'

const CELL = 0.05

/** The ground closed in on each storey, m². */
export function enclosed(model: CanonicalBuildingModel): Map<string, number> {
  const extents = resolveWallTopology(model).extents
  const out = new Map<string, number>()
  for (const level of model.levels) {
    const y = 1
    const foot = model.walls.filter((w) => w.levelId === level.id && w.kind === 'EXTERIOR' && w.baseOffset < y && w.baseOffset + w.height > y).map((w) => wallPhysicalFootprint(w, extents.get(w.id) ?? nominalExtent(w)))
    if (foot.length === 0) continue
    const xs = foot.flat().map((p) => p.x)
    const zs = foot.flat().map((p) => p.z)
    const x0 = Math.min(...xs) - 3 * CELL
    const z0 = Math.min(...zs) - 3 * CELL
    const nx = Math.ceil((Math.max(...xs) - x0) / CELL) + 4
    const nz = Math.ceil((Math.max(...zs) - z0) / CELL) + 4
    const grid = new Uint8Array(nx * nz)
    for (const f of foot) fill(grid, nx, nz, x0, z0, f)
    const stack = [0]
    grid[0] = 2
    while (stack.length > 0) {
      const c = stack.pop() as number
      const i = c % nx
      const j = (c - i) / nx
      if (i > 0 && !grid[c - 1]) (grid[c - 1] = 2), stack.push(c - 1)
      if (i < nx - 1 && !grid[c + 1]) (grid[c + 1] = 2), stack.push(c + 1)
      if (j > 0 && !grid[c - nx]) (grid[c - nx] = 2), stack.push(c - nx)
      if (j < nz - 1 && !grid[c + nx]) (grid[c + nx] = 2), stack.push(c + nx)
    }
    let inside = 0
    for (const v of grid) if (v === 0) inside++
    out.set(level.id, inside * CELL * CELL)
  }
  return out
}

/** Every cell the convex footprint touches: a gap narrower than a cell is closed, a wider one is not. */
function fill(grid: Uint8Array, nx: number, nz: number, x0: number, z0: number, f: readonly Vec2[]): void {
  const xs = f.map((p) => p.x)
  const zs = f.map((p) => p.z)
  const area = f.reduce((a, p, i) => a + p.x * f[(i + 1) % f.length].z - f[(i + 1) % f.length].x * p.z, 0)
  const s = Math.sign(area)
  const grow = CELL * 0.51
  for (let j = Math.max(0, Math.floor((Math.min(...zs) - z0) / CELL) - 1); j <= Math.min(nz - 1, Math.ceil((Math.max(...zs) - z0) / CELL) + 1); j++) {
    for (let i = Math.max(0, Math.floor((Math.min(...xs) - x0) / CELL) - 1); i <= Math.min(nx - 1, Math.ceil((Math.max(...xs) - x0) / CELL) + 1); i++) {
      const p = { x: x0 + (i + 0.5) * CELL, z: z0 + (j + 0.5) * CELL }
      if (
        f.every((a, k) => {
          const b = f[(k + 1) % f.length]
          return (s * ((b.x - a.x) * (p.z - a.z) - (b.z - a.z) * (p.x - a.x))) / Math.hypot(b.x - a.x, b.z - a.z) > -grow
        })
      )
        grid[j * nx + i] = 1
    }
  }
}
