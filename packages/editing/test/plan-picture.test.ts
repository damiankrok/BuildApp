/** Reading a floor plan out of a picture, on plans drawn here: what was drawn is what comes back. */
import { describe, expect, it } from 'vitest'
import { buildSketch, readPlanPicture, SKETCH_SCHEMA, type PlanProposal } from '../src/index.js'

const [W, H, M] = [900, 700, 40]
/** A sheet of 40 pixels to the metre, its house's lower left corner at (100, 100) from the sheet's. */
class Sheet {
  readonly data = new Uint8Array(W * H * 4).fill(255)
  dot(px: number, py: number, v: number): void { const [x, y] = [Math.round(px), Math.round(py)]; if (x >= 0 && y >= 0 && x < W && y < H) this.data.fill(v, (y * W + x) * 4, (y * W + x) * 4 + 3) }
  /** Metres of the house, z up. */
  box(x0: number, z0: number, x1: number, z1: number, v = 0): void { for (let y = H - 100 - z1 * M; y < H - 100 - z0 * M; y++) for (let x = 100 + x0 * M; x < 100 + x1 * M; x++) this.dot(x, y, v) }
  swing(x: number, z: number, r: number, from: number): void { for (let a = 0; a <= 90; a += 0.5) { const t = ((from + a) * Math.PI) / 180; this.dot(100 + (x + Math.cos(t) * r) * M, H - 100 - (z + Math.sin(t) * r) * M, 40) } }
}
/** An L of 12 × 9 with a garage 4 × 6 beside it at the front, walls 0.45, one wall inside with a door. */
function drawn(wall: number): Sheet {
  const s = new Sheet()
  s.box(0, 0, 16, 6, wall); s.box(0, 0, 12, 9, wall)
  s.box(0.45, 0.45, 11.55, 8.55, 255); s.box(12, 0.45, 15.55, 5.55, 255)
  s.box(6, 0.45, 6.15, 8.55, wall)
  // a window with its pane, a front door and an inner one with their swings, a garage door with nothing in it
  s.box(2, 0, 3.5, 0.45, 255); s.box(2, 0.2, 3.5, 0.24, 0)
  s.box(8, 0, 9, 0.45, 255); s.swing(8, 0.45, 1, 0)
  s.box(6, 4, 6.15, 4.9, 255); s.swing(6.15, 4, 0.9, 0)
  s.box(12.6, 0, 15.1, 0.45, 255)
  // furniture, a stair and a dimension line: thin strokes, no walls
  for (let i = 0; i < 8; i++) s.box(1, 5 + i * 0.3, 2.5, 5.03 + i * 0.3, 60)
  s.box(0, 10, 16, 10.03, 0); s.box(8, 6, 10, 6.03, 0); s.box(8, 7.5, 10, 7.53, 0); s.box(8, 6, 8.03, 7.5, 0)
  return s
}
const near = (p: PlanProposal, x: number, z: number): PlanProposal['openings'][number] | undefined => p.openings.find((o) => Math.hypot(o.at.x - 100 - x * M, o.at.z - 100 - z * M) < 12)

describe('a floor plan out of a picture', () => {
  for (const wall of [0, 90, 170]) it(`walls drawn ${wall} dark`, () => {
    const p = readPlanPicture({ width: W, height: H, data: drawn(wall).data })
    expect(p).not.toBeNull()
    const corners = p!.outline.map((q) => [Math.round((q.x - 100) / M * 10) / 10, Math.round((q.z - 100) / M * 10) / 10])
    expect(corners).toHaveLength(6)
    for (const c of [[0, 0], [16, 0], [16, 6], [12, 6], [12, 9], [0, 9]]) expect(corners).toContainEqual(c)
    // the wall by the garage and the one inside
    expect(p!.partitions).toHaveLength(2)
    expect(near(p!, 2.75, 0.22)?.kind).toBe('WINDOW')
    expect(near(p!, 8.5, 0.22)?.kind).toBe('DOOR')
    expect(near(p!, 6.07, 4.45)?.kind).toBe('DOOR')
    expect(near(p!, 13.85, 0.22)?.kind).toBe('GARAGE_DOOR')
    expect(p!.openings).toHaveLength(4)
    // guessed from the wall: 0.42 m for one of 0.45
    expect(p!.metresPerPixel * M).toBeGreaterThan(0.88)
    expect(p!.metresPerPixel * M).toBeLessThan(1.05)
  })

  /** The sheet as a phone sees it: leaning by [deg], lit from one side. */
  function photographed(s: Sheet, deg: number, lit: boolean): Uint8Array {
    const out = new Uint8Array(W * H * 4).fill(255)
    const [c, d] = [Math.cos((deg * Math.PI) / 180), Math.sin((deg * Math.PI) / 180)]
    for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) {
      const [u, v] = [Math.round(c * (x - W / 2) + d * (y - H / 2) + W / 2), Math.round(-d * (x - W / 2) + c * (y - H / 2) + H / 2)]
      const ink = u >= 0 && v >= 0 && u < W && v < H ? s.data[(v * W + u) * 4] : 255
      out.fill(Math.round((ink * 0.8 + 38) * (lit ? 0.4 + (0.3 * x) / W + (0.25 * y) / H : 1)), (y * W + x) * 4, (y * W + x) * 4 + 3)
    }
    return out
  }
  for (const [deg, lit] of [[3, false], [-6, false], [0, true], [2.4, true]] as const) it(`leaning by ${deg}${lit ? ' in the shade' : ''}`, () => {
    const p = readPlanPicture({ width: W, height: H, data: photographed(drawn(0), deg, lit) })!
    expect(p).not.toBeNull()
    expect(Math.abs(p.turned - deg)).toBeLessThan(0.25)
    for (const [x, z] of [[0, 0], [16, 0], [16, 6], [12, 6], [12, 9], [0, 9]]) expect(Math.min(...p.outline.map((q) => Math.hypot((q.x - 100) / M - x, (q.z - 100) / M - z)))).toBeLessThan(0.2)
    expect(p.partitions).toHaveLength(2)
    expect(p.openings.map((o) => o.kind).sort()).toEqual(['DOOR', 'DOOR', 'GARAGE_DOOR', 'WINDOW'])
  })

  it('walls drawn as their two faces', () => {
    const s = drawn(0)
    const solid = s.data.slice()
    const dark = (x: number, y: number): boolean => x >= 0 && y >= 0 && x < W && y < H && solid[(y * W + x) * 4] < 100
    for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) if ([-2, 0, 2].every((a) => [-2, 0, 2].every((b) => dark(x + a, y + b)))) s.dot(x, y, 255)
    const p = readPlanPicture({ width: W, height: H, data: s.data })!
    expect(p).not.toBeNull()
    for (const [x, z] of [[0, 0], [16, 0], [16, 6], [12, 6], [12, 9], [0, 9]]) expect(Math.min(...p.outline.map((q) => Math.hypot((q.x - 100) / M - x, (q.z - 100) / M - z)))).toBeLessThan(0.3)
  })

  it('and that is a house', () => {
    const p = readPlanPicture({ width: W, height: H, data: drawn(0).data })!
    const m = (q: { x: number; z: number }) => ({ x: q.x / M, z: q.z / M })
    const r = buildSketch({ schema: SKETCH_SCHEMA, schemaVersion: 1, id: 'read', name: 'Z rzutu', storeys: [{ outline: p.outline.map(m), partitions: p.partitions.map((w) => ({ a: m(w.a), b: m(w.b), thickness: w.thickness / M })), openings: p.openings.map((o) => ({ kind: o.kind, at: m(o.at), width: o.width / M })) }], roof: { kind: 'GABLE' } })
    expect(r).toMatchObject({ ok: true, notices: [] })
    if (r.ok) expect([r.model.rooms.length, r.model.openings.length]).toEqual([3, 4])
  })

  it('a picture of something else is no plan', () => {
    const s = new Sheet()
    for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) s.dot(x, y, (x * 7 + y * 13) % 256)
    expect(readPlanPicture({ width: W, height: H, data: s.data })).toBeNull()
    expect(readPlanPicture({ width: W, height: H, data: new Sheet().data })).toBeNull()
  })
})
