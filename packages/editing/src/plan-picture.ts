/**
 * What a picture of a floor plan draws, in its own pixels: the outline of the house, the walls inside it and the holes
 * in them. A proposal for the owner to put right on the drawing board, never a measurement: the picture states no scale
 * here, and the one offered (`metresPerPixel`) is a guess from what doors and walls usually measure.
 *
 * A photograph is first made a sheet again: its light evened out, its lines set upright (`turned`). Walls may be filled,
 * or drawn as their two faces with nothing between them. Walls are strokes far thicker than the lines of furniture and text; a hole is a
 * gap between two pieces of wall that is as deep as the wall and no deeper; the house is what nothing from outside gets
 * into once the holes are shut. A picture that does not add up to a closed house gives null, and the owner draws over it.
 */
import type { Vec2 } from '@buildapp/model'
import type { SketchOpeningKind } from './sketch.js'

export type PlanRaster = { width: number; height: number; /** RGBA, row by row. */ data: Uint8Array | Uint8ClampedArray }

export type PlanProposal = {
  /** Points are x to the right and z UP the sheet, in pixels from the picture's lower left corner. */
  outline: Vec2[]
  partitions: Array<{ a: Vec2; b: Vec2; thickness: number }>
  openings: Array<{ kind: SketchOpeningKind; at: Vec2; width: number }>
  /** The outside wall's thickness as drawn. */
  wall: number
  /** A guess, for the owner to correct by one known length. */
  metresPerPixel: number
  /** How far the sheet leant on the picture, degrees clockwise about its middle; the points are on it set upright. */
  turned: number
}

type Box = { x0: number; y0: number; x1: number; y1: number }
type Grid = { w: number; h: number; a: Uint8Array }

/** Usual measures the guess at the scale rests on. */
const USUAL = { wall: 0.42, door: 0.9 }

/** How long the run of set cells through each cell is, along the rows or down the columns. */
function runs(g: Grid, down: boolean): Int32Array {
  const out = new Int32Array(g.w * g.h)
  const [lines, length, step, next] = down ? [g.w, g.h, g.w, 1] : [g.h, g.w, 1, g.w]
  for (let l = 0; l < lines; l++) {
    const base = l * next
    let from = -1
    for (let k = 0; k <= length; k++) {
      const on = k < length && g.a[base + k * step] === 1
      if (on && from < 0) from = k
      if (!on && from >= 0) {
        for (let q = from; q < k; q++) out[base + q * step] = k - from
        from = -1
      }
    }
  }
  return out
}

function components(g: Grid): Array<{ box: Box; cells: number[] }> {
  const seen = new Uint8Array(g.a.length)
  const out: Array<{ box: Box; cells: number[] }> = []
  for (let s = 0; s < g.a.length; s++) {
    if (g.a[s] !== 1 || seen[s]) continue
    seen[s] = 1
    const cells = [s]
    const box = { x0: g.w, y0: g.h, x1: 0, y1: 0 }
    for (let k = 0; k < cells.length; k++) {
      const c = cells[k]
      const [x, y] = [c % g.w, (c / g.w) | 0]
      box.x0 = Math.min(box.x0, x); box.x1 = Math.max(box.x1, x + 1); box.y0 = Math.min(box.y0, y); box.y1 = Math.max(box.y1, y + 1)
      if (x > 0 && g.a[c - 1] === 1 && !seen[c - 1]) { seen[c - 1] = 1; cells.push(c - 1) }
      if (x < g.w - 1 && g.a[c + 1] === 1 && !seen[c + 1]) { seen[c + 1] = 1; cells.push(c + 1) }
      if (y > 0 && g.a[c - g.w] === 1 && !seen[c - g.w]) { seen[c - g.w] = 1; cells.push(c - g.w) }
      if (y < g.h - 1 && g.a[c + g.w] === 1 && !seen[c + g.w]) { seen[c + g.w] = 1; cells.push(c + g.w) }
    }
    out.push({ box, cells })
  }
  return out
}

/** What a square of [side] cells can be laid in without touching an unset cell; nothing narrower is left. */
function opened(g: Grid, side: number): Grid {
  const sum = new Int32Array((g.w + 1) * (g.h + 1))
  for (let y = 0; y < g.h; y++) for (let x = 0; x < g.w; x++) sum[(y + 1) * (g.w + 1) + x + 1] = g.a[y * g.w + x] + sum[y * (g.w + 1) + x + 1] + sum[(y + 1) * (g.w + 1) + x] - sum[y * (g.w + 1) + x]
  const marks = new Int32Array((g.w + 1) * (g.h + 1))
  for (let y = 0; y + side <= g.h; y++) for (let x = 0; x + side <= g.w; x++) {
    const n = sum[(y + side) * (g.w + 1) + x + side] - sum[y * (g.w + 1) + x + side] - sum[(y + side) * (g.w + 1) + x] + sum[y * (g.w + 1) + x]
    if (n < side * side) continue
    marks[y * (g.w + 1) + x]++; marks[y * (g.w + 1) + x + side]--; marks[(y + side) * (g.w + 1) + x]--; marks[(y + side) * (g.w + 1) + x + side]++
  }
  const a = new Uint8Array(g.a.length)
  for (let y = 0; y < g.h; y++) for (let x = 0; x < g.w; x++) {
    const i = y * (g.w + 1) + x
    if (x > 0) marks[i] += marks[i - 1]
    if (y > 0) marks[i] += marks[i - g.w - 1]
    if (x > 0 && y > 0) marks[i] -= marks[i - g.w - 2]
    if (marks[i] > 0) a[y * g.w + x] = 1
  }
  return { w: g.w, h: g.h, a }
}

/** Gaps between pieces of wall that are as deep as a wall: the holes for doors and windows. */
function gaps(w: Grid, down: boolean, wall: number, thin: number): Box[] {
  const at = (l: number, k: number): number => (down ? w.a[k * w.w + l] : w.a[l * w.w + k])
  const [lines, length] = down ? [w.w, w.h] : [w.h, w.w]
  const [least, most] = [Math.max(6, wall * 0.9), wall * 15]
  type Open = { from: number; to: number; first: number; last: number }
  let live: Open[] = []
  const out: Box[] = []
  const slack = Math.max(2, wall * 0.18)
  // a wall may be a little thicker beside its hole than the hole is deep
  const step = Math.round(slack + wall * 0.28)
  const close = (o: Open): void => {
    const deep = o.last - o.first + 1
    if (deep < Math.max(3, thin * 0.8) || deep > wall * 1.6) return
    // a wall ends here: beside its end there is nothing, on both sides of it
    const clear = (l: number, k: number): boolean => l < 0 || l >= lines || k < 0 || k >= length || at(l, k) === 0
    const ends = (k: number): boolean => clear(o.first - step, k) && clear(o.last + step, k)
    const reach = Math.max(2, Math.round(Math.min(deep, wall) * 0.35))
    if (!ends(o.from - reach) && !ends(o.to - 1 + reach)) return
    out.push(down ? { x0: o.first, x1: o.last + 1, y0: o.from, y1: o.to } : { x0: o.from, x1: o.to, y0: o.first, y1: o.last + 1 })
  }
  for (let l = 0; l <= lines; l++) {
    const here: Array<{ from: number; to: number }> = []
    if (l < lines) for (let k = 0, from = -1; k < length; k++) {
      if (at(l, k) === 1) {
        if (from >= 0 && k - from >= least && k - from <= most) here.push({ from, to: k })
        from = k + 1
      }
    }
    const next: Open[] = []
    for (const o of live) {
      const i = here.findIndex((r) => Math.abs(r.from - o.from) <= slack && Math.abs(r.to - o.to) <= slack)
      if (i < 0) { close(o); continue }
      next.push({ from: Math.max(o.from, here[i].from), to: Math.min(o.to, here[i].to), first: o.first, last: l })
      here.splice(i, 1)
    }
    live = [...next, ...here.map((r) => ({ ...r, first: l, last: l }))]
  }
  return out
}

/** The region's outline, corner to corner, steps smaller than [least] smoothed away. */
function outlineOf(g: Grid, least: number): Vec2[] {
  const on = (x: number, y: number): boolean => x >= 0 && y >= 0 && x < g.w && y < g.h && g.a[y * g.w + x] === 1
  let start = -1
  for (let i = 0; i < g.a.length && start < 0; i++) if (g.a[i] === 1) start = i
  if (start < 0) return []
  // along the cracks between cells, the region on the right hand
  let [x, y, dx, dy] = [start % g.w, (start / g.w) | 0, 1, 0]
  const from = { x, y }
  const ring: Array<{ x: number; y: number }> = []
  for (let guard = 0; guard < g.a.length * 4; guard++) {
    x += dx; y += dy
    const right = on(x + (dx - dy - 1) / 2, y + (dy + dx - 1) / 2)
    const left = on(x + (dx + dy - 1) / 2, y + (dy - dx - 1) / 2)
    if (left) { ring.push({ x, y }); [dx, dy] = [dy, -dx] } else if (!right) { ring.push({ x, y }); [dx, dy] = [-dy, dx] }
    if (x === from.x && y === from.y) break
  }
  // sides one after another; the shortest under the limit goes, its neighbours meet halfway
  let pts = ring
  const long = (i: number): number => { const a = pts[i], b = pts[(i + 1) % pts.length]; return Math.abs(a.x - b.x) + Math.abs(a.y - b.y) }
  while (pts.length > 4) {
    let k = 0
    for (let i = 1; i < pts.length; i++) if (long(i) < long(k)) k = i
    if (long(k) >= least) break
    const n = pts.length
    const [p, a, b, q] = [pts[(k + n - 1) % n], pts[k], pts[(k + 1) % n], pts[(k + 2) % n]]
    const upright = a.x === b.x
    // the longer neighbour keeps its line
    const keep = Math.abs(p.x - a.x) + Math.abs(p.y - a.y) >= Math.abs(q.x - b.x) + Math.abs(q.y - b.y) ? a : b
    const drop = new Set([k, (k + 1) % n])
    const before = (k + n - 1) % n
    const after = (k + 2) % n
    pts = pts.map((v, i) => (i === before || i === after ? (upright ? { x: v.x, y: keep.y } : { x: keep.x, y: v.y }) : v)).filter((_, i) => !drop.has(i))
    // two sides now on one line are one
    pts = pts.filter((v, i, all) => { const u = all[(i + all.length - 1) % all.length], w = all[(i + 1) % all.length]; return !((u.x === v.x && v.x === w.x) || (u.y === v.y && v.y === w.y)) })
  }
  return pts.map((p) => ({ x: p.x, z: p.y }))
}

const toRing = (p: Vec2, ring: readonly Vec2[]): number => Math.min(...ring.map((a, i) => {
  const b = ring[(i + 1) % ring.length]
  const l = Math.hypot(b.x - a.x, b.z - a.z)
  const t = Math.min(1, Math.max(0, ((p.x - a.x) * (b.x - a.x) + (p.z - a.z) * (b.z - a.z)) / (l * l)))
  return Math.hypot(p.x - a.x - t * (b.x - a.x), p.z - a.z - t * (b.z - a.z))
}))

type Reading = Omit<PlanProposal, 'turned'> & { score: number }

const inkOf = (light: Uint8Array, w: number, h: number, dark: number): Grid => {
  const a = new Uint8Array(w * h)
  for (let i = 0; i < light.length; i++) a[i] = light[i] <= dark ? 1 : 0
  return { w, h, a }
}

/** The light of a photograph made even: a lamp to one side and the shadow of a hand are no walls. A scan stays as it is. */
function evened(light: Uint8Array, w: number, h: number): Uint8Array {
  const n = 24
  const [sx, sy] = [w / n, h / n]
  // the paper itself, tile by tile: what nearly nothing there is brighter than
  const paper = new Float64Array(n * n)
  for (let v = 0; v < n; v++) for (let u = 0; u < n; u++) {
    const count = new Uint32Array(256)
    let all = 0
    for (let y = Math.floor(v * sy); y < Math.floor((v + 1) * sy); y += 2) for (let x = Math.floor(u * sx); x < Math.floor((u + 1) * sx); x += 2) { count[light[y * w + x]]++; all++ }
    let seen = 0
    for (let l = 255; l >= 0; l--) { seen += count[l]; if (seen > all * 0.12) { paper[v * n + u] = l; break } }
  }
  // a tile that is all wall takes the paper beside it
  const wide = paper.map((_, i) => { const [u, v] = [i % n, (i / n) | 0]; let m = 0; for (let b = -1; b <= 1; b++) for (let a = -1; a <= 1; a++) if (u + a >= 0 && u + a < n && v + b >= 0 && v + b < n) m = Math.max(m, paper[(v + b) * n + u + a]); return m })
  if (Math.min(...wide) > 225) return light
  const out = new Uint8Array(light.length)
  for (let y = 0; y < h; y++) {
    const q = Math.min(n - 1.001, Math.max(0, (y + 0.5) / sy - 0.5))
    const v = Math.floor(q)
    for (let x = 0; x < w; x++) {
      const p = Math.min(n - 1.001, Math.max(0, (x + 0.5) / sx - 0.5))
      const u = Math.floor(p)
      const [a, b, k] = [p - u, q - v, v * n + u]
      const here = (wide[k] * (1 - a) + wide[k + 1] * a) * (1 - b) + (wide[k + n] * (1 - a) + wide[k + n + 1] * a) * b
      out[y * w + x] = Math.min(255, (light[y * w + x] * 250) / Math.max(40, here))
    }
  }
  return out
}

/** How far from upright the lines of the sheet stand, degrees clockwise: where they fall on fewest rows and columns. */
function leaning(light: Uint8Array, w: number, h: number): number {
  const at: number[] = []
  for (let y = 1; y < h - 1; y++) for (let x = 1; x < w - 1; x++) {
    const i = y * w + x
    // the faces of things only: a filled wall has no more to say than its two lines
    if (light[i] < 150 && (light[i - 1] >= 150 || light[i - w] >= 150)) at.push(x - w / 2, y - h / 2)
  }
  const step = 2 * Math.max(1, Math.floor(at.length / 2 / 30000))
  if (at.length < 400) return 0
  const reach = Math.ceil(Math.hypot(w, h) / 2) + 2
  const rows = new Float64Array(reach * 2)
  const sharp = (deg: number): number => {
    const [c, s] = [Math.cos((deg * Math.PI) / 180), Math.sin((deg * Math.PI) / 180)]
    let sum = 0
    for (const upright of [false, true]) {
      rows.fill(0)
      for (let i = 0; i < at.length; i += step) rows[Math.round(upright ? c * at[i] + s * at[i + 1] : c * at[i + 1] - s * at[i]) + reach]++
      for (const n of rows) sum += n * n
    }
    return sum
  }
  let best = 0
  let most = sharp(0) * 1.02
  for (let d = -15; d <= 15; d += 0.5) { const v = sharp(d); if (v > most) { most = v; best = d } }
  const about = best
  for (let d = about - 0.4; d <= about + 0.4; d += 0.1) { const v = sharp(d); if (v > most) { most = v; best = d } }
  return Math.abs(best) < 0.15 ? 0 : best
}

/** The sheet turned back by [deg] about its middle; what comes in from outside it is paper. */
function upright(light: Uint8Array, w: number, h: number, deg: number): Uint8Array {
  const out = new Uint8Array(light.length).fill(255)
  const [c, s] = [Math.cos((deg * Math.PI) / 180), Math.sin((deg * Math.PI) / 180)]
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) {
    const [dx, dy] = [x - w / 2, y - h / 2]
    const [u, v] = [c * dx - s * dy + w / 2, s * dx + c * dy + h / 2]
    const [i, j] = [Math.floor(u), Math.floor(v)]
    if (i < 0 || j < 0 || i >= w - 1 || j >= h - 1) continue
    const [a, b, k] = [u - i, v - j, j * w + i]
    out[y * w + x] = (light[k] * (1 - a) + light[k + 1] * a) * (1 - b) + (light[k + w] * (1 - a) + light[k + w + 1] * a) * b
  }
  return out
}

/** Walls drawn as their two faces, filled in: [ink] with every long even strip between two lines set, or null where there are none. */
function filledIn(ink: Grid): Grid | null {
  const { w, h } = ink
  const white: Grid = { w, h, a: ink.a.map((v) => 1 - v) }
  const most = Math.round(Math.max(w, h) / 14)
  type Strip = { x0: number; y0: number; x1: number; y1: number; upright: boolean; deep: number; long: number; cells: number[] }
  const strips: Strip[] = []
  for (const upright of [false, true]) {
    // how far it is from face to face, and how far it goes on so
    const deep = runs(white, !upright)
    const band: Grid = { w, h, a: new Uint8Array(w * h) }
    for (let i = 0; i < deep.length; i++) band.a[i] = white.a[i] === 1 && deep[i] >= 3 && deep[i] <= most ? 1 : 0
    const on = runs(band, upright)
    for (let i = 0; i < band.a.length; i++) if (on[i] < deep[i] * 2.2) band.a[i] = 0
    for (const c of components(band)) {
      const [long, across] = upright ? [c.box.y1 - c.box.y0, c.box.x1 - c.box.x0] : [c.box.x1 - c.box.x0, c.box.y1 - c.box.y0]
      const thick = c.cells.length / long
      if (thick < 3 || across > thick * 1.35 || long < thick * 2.2) continue
      strips.push({ ...c.box, upright, deep: thick, long, cells: c.cells })
    }
  }
  // panes, treads and shelves lie side by side with one line between them; a wall's faces have a room beyond them
  const lone = strips.filter((s) => !strips.some((o) => {
    if (o === s || o.upright !== s.upright || o.deep > s.deep * 1.9 || o.deep < s.deep / 1.9) return false
    const [a0, a1, b0, b1, s0, s1, o0, o1] = s.upright ? [s.y0, s.y1, o.y0, o.y1, s.x0, s.x1, o.x0, o.x1] : [s.x0, s.x1, o.x0, o.x1, s.y0, s.y1, o.y0, o.y1]
    const shared = Math.min(a1, b1) - Math.max(a0, b0)
    return shared > Math.min(s.long, o.long) * 0.6 && Math.max(s0, o0) - Math.min(s1, o1) < 7
  }))
  const lengths = new Float64Array(most + 2)
  for (const s of lone) lengths[Math.min(most + 1, Math.round(s.deep))] += s.long
  const around = (t: number): number => { let n = 0; for (let k = Math.floor(t * 0.85); k <= t * 1.15; k++) n += lengths[k] ?? 0; return n }
  let wall = 0
  for (let t = most; t >= 5 && wall === 0; t--) if (around(t) > Math.max(w, h) * 0.6) wall = t
  if (wall === 0) return null
  const out: Grid = { w, h, a: ink.a.slice() }
  for (const s of lone) if (s.deep <= wall * 1.2 && s.deep >= wall * 0.16) for (const i of s.cells) out.a[i] = 1
  // where two walls meet the faces stop short of each other: the corner between them is wall too, as is a pier between
  // two openings and the slit in a wall whose faces nearly touch
  const corner = Math.round(wall * 1.3)
  for (const c of components({ w, h, a: out.a.map((v) => 1 - v) })) {
    const [short, long] = [Math.min(c.box.x1 - c.box.x0, c.box.y1 - c.box.y0), Math.max(c.box.x1 - c.box.x0, c.box.y1 - c.box.y0)]
    if (long <= corner || short <= 3 || (short <= corner && short >= wall * 0.7 && long <= wall * 2.6)) for (const i of c.cells) out.a[i] = 1
  }
  return out
}

function readAt(light: Uint8Array, ink: Grid): Reading | null {
  const { w, h } = ink
  const [along, down] = [runs(ink, false), runs(ink, true)]
  const least = Math.max(3, Math.round(Math.max(w, h) / 420))

  // how much wall of each thickness there is, in pixels of length
  const lengths = new Float64Array(200)
  for (let i = 0; i < ink.a.length; i++) {
    const [t, l] = along[i] < down[i] ? [along[i], down[i]] : [down[i], along[i]]
    if (t >= least && t < 200 && l >= 3 * t) lengths[t] += 1 / t
  }
  const around = (t: number): number => { let n = 0; for (let k = Math.ceil(t * 0.88); k <= t * 1.12; k++) n += lengths[k] ?? 0; return n }
  let wall = 0
  for (let t = Math.min(199, Math.round(Math.max(w, h) / 12)); t >= least; t--) if (around(t) > Math.max(w, h) * 0.45) { wall = t; break }
  if (wall === 0) return null
  for (let t = wall; t > wall * 0.75; t--) if (lengths[t] > lengths[wall]) wall = t

  // walls: thick, and either long or a pier between two windows
  const thin = Math.max(least, wall * 0.17)
  const strokes = opened(ink, Math.ceil(thin))
  const walls: Grid = { w, h, a: new Uint8Array(w * h) }
  for (const c of components(strokes)) {
    const [short, long] = [Math.min(c.box.x1 - c.box.x0, c.box.y1 - c.box.y0), Math.max(c.box.x1 - c.box.x0, c.box.y1 - c.box.y0)]
    if (long >= wall * 2.5 || (short >= wall * 0.8 && long >= wall)) for (const i of c.cells) walls.a[i] = 1
  }

  const holes = [...gaps(walls, false, wall, thin).map((b) => ({ ...b, upright: false })), ...gaps(walls, true, wall, thin).map((b) => ({ ...b, upright: true }))]
  const shut: Grid = { w, h, a: walls.a.slice() }
  for (const b of holes) for (let y = b.y0; y < b.y1; y++) shut.a.fill(1, y * w + b.x0, y * w + b.x1)

  // the house: what the outside cannot reach
  const open: Grid = { w: w + 2, h: h + 2, a: new Uint8Array((w + 2) * (h + 2)) }
  for (let y = 0; y < h + 2; y++) for (let x = 0; x < w + 2; x++) open.a[y * (w + 2) + x] = x > 0 && y > 0 && x <= w && y <= h && shut.a[(y - 1) * w + x - 1] === 1 ? 0 : 1
  const outside = components(open)[0]
  const house: Grid = { w, h, a: new Uint8Array(w * h).fill(1) }
  for (const i of outside.cells) { const [x, y] = [(i % (w + 2)) - 1, ((i / (w + 2)) | 0) - 1]; if (x >= 0 && y >= 0 && x < w && y < h) house.a[y * w + x] = 0 }
  // a wall that runs on past the house is no part of its inside
  const body = components(opened(house, Math.round(wall * 1.7))).sort((a, b) => b.cells.length - a.cells.length)[0]
  if (!body || body.cells.length < (wall * 8) ** 2) return null
  const one: Grid = { w, h, a: new Uint8Array(w * h) }
  for (const i of body.cells) one.a[i] = 1
  const ring = outlineOf(one, wall * 1.4)
  if (ring.length < 4) return null

  const mid = (b: Box): Vec2 => ({ x: (b.x0 + b.x1) / 2, z: (b.y0 + b.y1) / 2 })
  const inHouse = (p: Vec2): boolean => one.a[Math.min(h - 1, Math.floor(p.z)) * w + Math.min(w - 1, Math.floor(p.x))] === 1
  const across = (b: Box & { upright: boolean }): number => (b.upright ? b.y1 - b.y0 : b.x1 - b.x0)
  // inside, a gap much wider than a door is no hole in a wall but the open end of one
  const own = holes.filter((b) => inHouse(mid(b)) && (toRing(mid(b), ring) < wall || across(b) < wall * 4.2))
  const inside: Grid = { w, h, a: walls.a.slice() }
  for (const b of own) for (let y = b.y0; y < b.y1; y++) inside.a.fill(1, y * w + b.x0, y * w + b.x1)

  // the walls inside: what is wall, holes shut, away from the outline
  const [r, d] = [runs(inside, false), runs(inside, true)]
  const inner: PlanProposal['partitions'] = []
  for (const upright of [false, true]) {
    const strip: Grid = { w, h, a: new Uint8Array(w * h) }
    for (let i = 0; i < strip.a.length; i++) {
      const [thick, long] = upright ? [r[i], d[i]] : [d[i], r[i]]
      if (inside.a[i] === 1 && one.a[i] === 1 && thick <= wall * 1.5 && long >= Math.max(wall * 1.6, thick * 2)) strip.a[i] = 1
    }
    for (const c of components(strip)) {
      const long = upright ? c.box.y1 - c.box.y0 : c.box.x1 - c.box.x0
      if (long < wall * 1.8) continue
      const thick = c.cells.length / long
      const m = mid(c.box)
      const [a, b] = upright ? [{ x: m.x, z: c.box.y0 }, { x: m.x, z: c.box.y1 }] : [{ x: c.box.x0, z: m.z }, { x: c.box.x1, z: m.z }]
      if (Math.max(toRing(m, ring), toRing({ x: (a.x * 3 + b.x) / 4, z: (a.z * 3 + b.z) / 4 }, ring), toRing({ x: (a.x + b.x * 3) / 4, z: (a.z + b.z * 3) / 4 }, ring)) > wall * 1.15) inner.push({ a, b, thickness: thick })
    }
  }
  const partitions = joined(inner, ring, wall)

  // a door is drawn with its swing: a quarter of a circle about a jamb
  const swings = (b: Box & { upright: boolean }): boolean => {
    const size = b.upright ? b.y1 - b.y0 : b.x1 - b.x0
    let best = 0
    for (const hinge of [0, 1]) for (const side of [0, 1]) for (const near of [0, 1]) {
      const about = b.upright ? { x: near ? b.x0 : b.x1, y: hinge ? b.y1 : b.y0 } : { x: hinge ? b.x1 : b.x0, y: near ? b.y0 : b.y1 }
      for (const share of [0.9, 1, 1.1]) {
        let hit = 0
        for (let k = 1; k < 16; k++) {
          const t = (k / 16) * (Math.PI / 2)
          const [u, v] = [Math.cos(t) * size * share * (hinge ? -1 : 1), Math.sin(t) * size * share * (side ? 1 : -1)]
          const [x, y] = b.upright ? [about.x + v, about.y + u] : [about.x + u, about.y + v]
          let seen = false
          for (let q = -2; q <= 2 && !seen; q++) for (let p = -2; p <= 2 && !seen; p++) { const [i, j] = [Math.round(x) + p, Math.round(y) + q]; if (i >= 0 && j >= 0 && i < w && j < h && light[j * w + i] < 170 && walls.a[j * w + i] === 0) seen = true }
          if (seen) hit++
        }
        best = Math.max(best, hit / 15)
      }
    }
    return best >= 0.8
  }
  const holesNamed = own.map((b) => ({ b, out: toRing(mid(b), ring) < wall, size: across(b), swings: swings(b) }))
  const doors = holesNamed.filter((o) => o.swings && !o.out).map((o) => o.size).sort((a, b) => a - b)
  const byDoors = doors.length >= 2 ? USUAL.door / doors[Math.floor(doors.length / 2)] : 0
  // the doors are believed when the wall they make is one
  const scale = wall * byDoors > 0.3 && wall * byDoors < 0.58 ? byDoors : USUAL.wall / wall
  /** Whether lines run along the hole: a pane or a sill. */
  const glazed = (b: Box & { upright: boolean }): boolean => {
    const [n, deep] = b.upright ? [b.y1 - b.y0, b.x1 - b.x0] : [b.x1 - b.x0, b.y1 - b.y0]
    for (let l = Math.max(1, Math.round(deep * 0.15)); l < deep * 0.85; l++) {
      let hit = 0
      for (let k = 0; k < n; k++) if (light[b.upright ? (b.y0 + k) * w + b.x0 + l : (b.y0 + l) * w + b.x0 + k] < 170) hit++
      if (hit > n * 0.8) return true
    }
    return false
  }
  const openings = holesNamed.map(({ b, out, size, swings: door }) => {
    const metres = size * scale
    const kind: SketchOpeningKind = !out ? (door || metres < 1.15 ? 'DOOR' : 'PASSAGE') : glazed(b) ? (metres > 1.9 ? 'BALCONY_DOOR' : 'WINDOW') : metres < 1.6 ? (door ? 'DOOR' : 'WINDOW') : metres > 2.1 ? 'GARAGE_DOOR' : 'BALCONY_DOOR'
    return { kind, at: mid(b), width: size }
  })

  // how much of the outline is drawn as wall, or as a hole in one
  let [drawn, all] = [0, 0]
  ring.forEach((a, i) => {
    const b = ring[(i + 1) % ring.length]
    const l = Math.hypot(b.x - a.x, b.z - a.z)
    const u = { x: (b.x - a.x) / l, z: (b.z - a.z) / l }
    for (let t = 0; t < l; t += 2) {
      all++
      const [x, y] = [Math.floor(a.x + u.x * t - u.z * wall * 0.4), Math.floor(a.z + u.z * t + u.x * wall * 0.4)]
      if (x >= 0 && y >= 0 && x < w && y < h && shut.a[y * w + x] === 1) drawn++
    }
  })
  if (drawn / all < 0.7) return null
  const up = (p: Vec2): Vec2 => ({ x: p.x, z: h - p.z })
  // of two readings of one house the one that also has its rooms
  const within = partitions.reduce((n, p) => n + Math.hypot(p.b.x - p.a.x, p.b.z - p.a.z), 0)
  const round = ring.reduce((n, a, i) => { const b = ring[(i + 1) % ring.length]; return n + Math.hypot(b.x - a.x, b.z - a.z) }, 0)
  return {
    outline: ring.map(up).reverse(),
    partitions: partitions.map((p) => ({ a: up(p.a), b: up(p.b), thickness: p.thickness })),
    openings: openings.map((o) => ({ ...o, at: up(o.at) })),
    wall,
    metresPerPixel: scale,
    score: (drawn / all) * Math.sqrt(body.cells.length) * (1 + 0.3 * Math.min(1, within / (round * 0.4))),
  }
}

/** Ends of the walls inside drawn on to the wall they run up to, and pieces on one line made one. */
function joined(list: PlanProposal['partitions'], ring: readonly Vec2[], wall: number): PlanProposal['partitions'] {
  const upright = (p: { a: Vec2; b: Vec2 }): boolean => p.a.x === p.b.x
  const out: PlanProposal['partitions'] = []
  for (const p of [...list].sort((a, b) => (a.a.x + a.a.z) - (b.a.x + b.a.z))) {
    const u = upright(p)
    const had = out.find((o) => upright(o) === u && Math.abs(u ? o.a.x - p.a.x : o.a.z - p.a.z) < wall * 0.45 && (u ? p.a.z - o.b.z : p.a.x - o.b.x) < wall * 1.5 && (u ? o.a.z - p.b.z : o.a.x - p.b.x) < wall * 1.5)
    if (!had) { out.push({ ...p }); continue }
    if (u) { had.a = { x: had.a.x, z: Math.min(had.a.z, p.a.z) }; had.b = { x: had.a.x, z: Math.max(had.b.z, p.b.z) } } else { had.a = { x: Math.min(had.a.x, p.a.x), z: had.a.z }; had.b = { x: Math.max(had.b.x, p.b.x), z: had.a.z } }
    had.thickness = Math.max(had.thickness, p.thickness)
  }
  for (const p of out) {
    const u = upright(p)
    for (const end of ['a', 'b'] as const) {
      const e = p[end]
      let best: { at: number; off: number } | null = null
      const offer = (at: number): void => { const off = Math.abs(at - (u ? e.z : e.x)); if (off < wall * 1.5 && (!best || off < best.off)) best = { at, off } }
      for (const q of out) if (q !== p && upright(q) !== u) {
        const [lo, hi, line] = u ? [q.a.x, q.b.x, q.a.z] : [q.a.z, q.b.z, q.a.x]
        const c = u ? p.a.x : p.a.z
        if (c > lo - wall && c < hi + wall) offer(line)
      }
      ring.forEach((a, i) => {
        const b = ring[(i + 1) % ring.length]
        if (u ? a.z !== b.z : a.x !== b.x) return
        const [lo, hi, line] = u ? [Math.min(a.x, b.x), Math.max(a.x, b.x), a.z] : [Math.min(a.z, b.z), Math.max(a.z, b.z), a.x]
        const c = u ? p.a.x : p.a.z
        // up to the inner face, on whichever side of the outline the wall is
        if (c > lo - 1 && c < hi + 1) offer(line + Math.sign((u ? e.z : e.x) - line || 1) * wall * 0.9)
      })
      if (best) p[end] = u ? { x: e.x, z: (best as { at: number }).at } : { x: (best as { at: number }).at, z: e.z }
    }
  }
  return out
}

/** The best reading over how dark a wall may be drawn; null when none closes a house. */
export function readPlanPicture(r: PlanRaster): PlanProposal | null {
  const [w, h] = [r.width, r.height]
  let light: Uint8Array = new Uint8Array(w * h)
  for (let i = 0; i < light.length; i++) light[i] = Math.round(r.data[i * 4] * 0.299 + r.data[i * 4 + 1] * 0.587 + r.data[i * 4 + 2] * 0.114)
  light = evened(light, w, h)
  const turned = leaning(light, w, h)
  if (turned !== 0) light = upright(light, w, h, turned)
  let best: Reading | null = null
  // a darker reading holds less furniture: a lighter one has to be clearly better
  const offer = (read: Reading | null): void => { if (read && (!best || read.score > best.score * 1.08)) best = read }
  for (const dark of [60, 100, 140, 180, 210]) offer(readAt(light, inkOf(light, w, h, dark)))
  // a house found in walls as thick as walls is drawn filled; only else its faces are looked for
  const filled = best !== null && (best as Reading).wall >= Math.max(w, h) / 170
  for (const dark of filled ? [] : [120, 185]) {
    const walls = filledIn(inkOf(light, w, h, dark))
    if (walls) offer(readAt(light, walls))
  }
  if (!best) return null
  const { score: _, ...proposal } = best as Reading
  return { ...proposal, turned: Math.round(turned * 10) / 10 }
}
