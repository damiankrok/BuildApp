import type { Raster } from '@buildapp/source-cv'
import type { SourceCoordinateFrame as Frame } from '@buildapp/source-observations'

// A coarse map of the dark walls, centred on their ink (small thumbnails are often
// padded differently). Ignore the pale furniture and composite transparent paper on white.
const N = 36
function signature({ width, height, data }: Raster) {
  let total = 0, cx = 0, cy = 0
  const ink = (i: number) => {
    const luma = (77 * data[i] + 150 * data[i + 1] + 29 * data[i + 2]) / 256
    return Math.max(0, Math.min(100, (255 - luma) * data[i + 3] / 255 - 113))
  }
  for (let y = 0, i = 0; y < height; y++) for (let x = 0; x < width; x++, i += 4) {
    const v = ink(i)
    total += v
    cx += x * v
    cy += y * v
  }
  const density = total / (width * height * 100)
  if (density < 0.008 || density > 0.28) return
  cx /= total
  cy /= total
  const cells = new Float64Array(N * N)
  const bin = (p: number) => Math.min(N - 1, Math.max(0, Math.floor(N / 2 + p * 30)))
  for (let y = 0, i = 0; y < height; y++) {
    const row = N * bin((y - cy) / height)
    for (let x = 0; x < width; x++, i += 4) {
      const v = ink(i)
      if (v) cells[row + bin((x - cx) / width)] += v
    }
  }
  return { cells, density }
}

type Shape = ReturnType<typeof signature>
function alike(a: Shape, b: Shape): boolean {
  if (!a || !b || Math.max(a.density, b.density) > 1.35 * Math.min(a.density, b.density)) return false
  let ab = 0, aa = 0, bb = 0
  for (let i = 0; i < a.cells.length; i++) {
    const x = a.cells[i], y = b.cells[i]
    ab += x * y
    aa += x * x
    bb += y * y
  }
  return ab >= 0.94 * Math.sqrt(aa * bb)
}

/** The graph still carries every drawing. Only defer a small print of the same
 * dimensioned plan. Tables, unknown floors and other projections always get read. */
export function planBackups(frames: readonly Frame[], raster: (f: Frame) => Raster | undefined): Map<string, string> {
  const shapes = new Map<string, Shape>()
  const shape = (f: Frame) => {
    if (!shapes.has(f.id)) {
      const r = raster(f)
      shapes.set(f.id, r && signature(r))
    }
    return shapes.get(f.id)
  }
  const backups = new Map<string, string>()
  const plans = frames.filter(({ roles: r }) => r.document === 'FLOOR_PLAN' && r.projection === 'ORTHOGRAPHIC_PLAN'
    && r.annotation === 'DIMENSIONED' && ['GROUND', 'UPPER', 'ATTIC', 'BASEMENT'].includes(r.storey))
    .sort((a, b) => b.size.width - a.size.width || a.id.localeCompare(b.id))
  for (const f of plans) {
    const { width, height } = f.size
    const primary = plans.find(p => p.roles.storey === f.roles.storey && !backups.has(p.id)
      && width <= p.size.width * 0.8 && height <= p.size.height * 0.8
      && Math.abs(width * p.size.height / (height * p.size.width) - 1) < 0.015 && alike(shape(p), shape(f)))
    if (primary) backups.set(f.id, primary.id)
  }
  return backups
}
