/**
 * The roof over an outline the owner drew, of the kind the owner chose. An outline of right angles is taken apart into a
 * main body and its wings, and the model's own roof solver joins their roofs along valleys; over any other every wall
 * gets a slope of its own (`skeleton.ts`). A lean-to and a flat roof are one plane, cut to the outline.
 */
import { roofPlaneTopAt, solveRoofSystem, type RoofRegion, type Vec2, type Vec3 } from '@buildapp/model'
import { tidy } from './plan.js'
import { gabled, skeletonOf } from './skeleton.js'
import { areaOf, inside, isSimple, ringOf, signedArea } from './sketch-plan.js'

export type SketchRoofPlan = {
  planes: Array<{ boundary: Vec2[]; datum: Vec3; pitchDeg: number; downslope: Vec2 }>
  creases: Array<{ kind: 'RIDGE' | 'HIP' | 'VALLEY'; planes: [number, number]; a: Vec2; b: Vec2 }>
  free: Array<{ kind: 'EAVE' | 'VERGE' | 'BOUNDARY'; plane: number; a: Vec2; b: Vec2 }>
  /** Its highest line, the world's y. */
  ridge: number
  /** One roof was laid over a shape whose parts could not each have their own. */
  simplified: boolean
}

type Ask = { ring: Vec2[]; kind: 'GABLE' | 'HIP' | 'SHED' | 'FLAT'; pitch: number; ridge?: 'X' | 'Z'; high?: 'MIN_X' | 'MAX_X' | 'MIN_Z' | 'MAX_Z'; /** its underside at the outer face of the walls */ underside: number; thickness: number; inset: number }
type Box = { x0: number; x1: number; z0: number; z1: number }

const boxOf = (ring: readonly Vec2[]): Box => ({ x0: Math.min(...ring.map((p) => p.x)), x1: Math.max(...ring.map((p) => p.x)), z0: Math.min(...ring.map((p) => p.z)), z1: Math.max(...ring.map((p) => p.z)) })
const areaOfBox = (b: Box): number => (b.x1 - b.x0) * (b.z1 - b.z0)
const same = (p: Vec2, q: Vec2): boolean => Math.hypot(p.x - q.x, p.z - q.z) < 1e-4
const square = (ring: readonly Vec2[]): boolean => ring.every((p, i) => { const q = ring[(i + 1) % ring.length]; return Math.abs(p.x - q.x) < 1e-6 || Math.abs(p.z - q.z) < 1e-6 })

/** Every way of taking the outline apart: a rectangle as large as fits, and the rectangles left beside it. */
function partings(ring: readonly Vec2[]): Array<{ main: Box; wings: Box[] }> {
  const lines = (list: number[]): number[] => [...new Set(list)].sort((a, b) => a - b)
  const [xs, zs] = [lines(ring.map((p) => p.x)), lines(ring.map((p) => p.z))]
  const [nx, nz] = [xs.length - 1, zs.length - 1]
  if (nx > 9 || nz > 9) return []
  const holds = (x: number, z: number): boolean => {
    let hit = false
    for (let i = 0, j = ring.length - 1; i < ring.length; j = i++) if (ring[i].z > z !== ring[j].z > z && x < ((ring[j].x - ring[i].x) * (z - ring[i].z)) / (ring[j].z - ring[i].z) + ring[i].x) hit = !hit
    return hit
  }
  const cells = Array.from({ length: nx }, (_, i) => Array.from({ length: nz }, (_, j) => holds((xs[i] + xs[i + 1]) / 2, (zs[j] + zs[j + 1]) / 2)))
  type Span = [number, number, number, number]
  const full = (c: boolean[][], [i0, i1, j0, j1]: Span): boolean => {
    for (let i = i0; i <= i1; i++) for (let j = j0; j <= j1; j++) if (!c[i]?.[j]) return false
    return true
  }
  const spans = (c: boolean[][]): Span[] => {
    const out: Span[] = []
    for (let i0 = 0; i0 < nx; i0++) for (let j0 = 0; j0 < nz; j0++) for (let i1 = i0; i1 < nx; i1++) for (let j1 = j0; j1 < nz; j1++) {
      const s: Span = [i0, i1, j0, j1]
      if (full(c, s) && !full(c, [i0 - 1, i1, j0, j1]) && !full(c, [i0, i1 + 1, j0, j1]) && !full(c, [i0, i1, j0 - 1, j1]) && !full(c, [i0, i1, j0, j1 + 1])) out.push(s)
    }
    return out
  }
  const box = ([i0, i1, j0, j1]: Span): Box => ({ x0: xs[i0], x1: xs[i1 + 1], z0: zs[j0], z1: zs[j1 + 1] })
  return spans(cells).map((main) => {
    const left = cells.map((c, i) => c.map((v, j) => v && !(i >= main[0] && i <= main[1] && j >= main[2] && j <= main[3])))
    const wings: Box[] = []
    for (let rest = spans(left); rest.length > 0; rest = spans(left)) {
      const next = rest.sort((a, b) => areaOfBox(box(b)) - areaOfBox(box(a)))[0]
      wings.push(box(next))
      for (let i = next[0]; i <= next[1]; i++) for (let j = next[2]; j <= next[3]; j++) left[i][j] = false
    }
    return { main: box(main), wings }
  })
}

const rise = (deg: number): number => Math.tan((deg * Math.PI) / 180)

/** The roofs of a main body and its wings, joined; null when they do not make one roof over all of it. */
function joined(ask: Ask, kind: 'GABLE' | 'HIP', wingKind: 'GABLE' | 'HIP', parts: { main: Box; wings: Box[] }, axis: 'X' | 'Z', eave: number): SketchRoofPlan | null {
  const span = (b: Box, a: 'X' | 'Z'): number => (a === 'X' ? b.z1 - b.z0 : b.x1 - b.x0)
  const top = eave + (span(parts.main, axis) / 2) * rise(ask.pitch)
  const regions: RoofRegion[] = [{ id: 'main', hostBodyId: 'house', rect: parts.main, kind, ridgeAxis: axis, eaveY: eave, ridgeY: top, thicknessM: ask.thickness }]
  for (const [k, w] of parts.wings.entries()) {
    const host = regions.map((r) => r.rect).find((h) => (overlap(w.x0, w.x1, h.x0, h.x1) && (w.z1 === h.z0 || w.z0 === h.z1)) || (overlap(w.z0, w.z1, h.z0, h.z1) && (w.x1 === h.x0 || w.x0 === h.x1)))
    if (!host) return null
    // its ridge runs into the roof beside it
    const own = w.z1 === host.z0 || w.z0 === host.z1 ? 'Z' : 'X'
    const ridge = eave + (span(w, own) / 2) * rise(ask.pitch)
    if (ridge > top + 1e-6 || span(w, own) < 0.8) return null
    regions.push({ id: `wing-${k}`, hostBodyId: 'house', rect: w, kind: wingKind, ridgeAxis: own, eaveY: eave, ridgeY: ridge, thicknessM: ask.thickness })
  }
  const s = solveRoofSystem(regions)
  if (s.violations.length > 0 || s.regions.slice(1).some((r) => !s.relations.some((x) => (x.a === r.id || x.b === r.id) && x.kind === 'VALLEY'))) return null
  if (Math.abs(s.planes.reduce((n, p) => n + areaOf(p.boundary), 0) - areaOf(ask.ring)) > 0.02) return null
  const at = new Map(s.planes.map((p, i) => [p.id, i]))
  return {
    planes: s.planes.map((p) => ({ boundary: signedArea(p.boundary) < 0 ? [...p.boundary].reverse() : p.boundary, datum: p.datum, pitchDeg: p.pitchDeg, downslope: p.downslope })),
    creases: s.creases.map((c) => ({ kind: c.kind, planes: [at.get(c.planeIds[0])!, at.get(c.planeIds[1])!], a: c.start, b: c.end })),
    free: s.freeEdges.map((e) => ({ kind: e.kind === 'ABUTMENT' ? 'BOUNDARY' : e.kind, plane: at.get(e.planeId)!, a: e.start, b: e.end })),
    ridge: Math.max(...regions.map((r) => r.ridgeY)),
    simplified: false,
  }
}
const overlap = (a0: number, a1: number, b0: number, b1: number): boolean => Math.min(a1, b1) - Math.max(a0, b0) > 0.05

/** [ring] cut to the side of a line where `(p − at) · n` is not under zero. */
function half(ring: readonly Vec2[], at: Vec2, n: Vec2): Vec2[] {
  const d = (p: Vec2): number => (p.x - at.x) * n.x + (p.z - at.z) * n.z
  const out: Vec2[] = []
  ring.forEach((p, i) => {
    const q = ring[(i + 1) % ring.length]
    const [a, b] = [d(p), d(q)]
    if (a >= -1e-9) out.push(p)
    if ((a > 1e-9 && b < -1e-9) || (a < -1e-9 && b > 1e-9)) out.push({ x: tidy(p.x + ((q.x - p.x) * a) / (a - b)), z: tidy(p.z + ((q.z - p.z) * a) / (a - b)) })
  })
  return out
}

/** One roof over the outline's whole extent, its slopes cut to the outline. */
function single(ask: Ask, eave: number): SketchRoofPlan | null {
  const ring = ask.inset > 0 ? inside(ask.ring, ask.inset) : ask.ring
  const b = boxOf(ring)
  const mid = { x: (b.x0 + b.x1) / 2, z: (b.z0 + b.z1) / 2 }
  const k = rise(ask.pitch)
  let slopes: Array<{ down: Vec2; at: Vec2; y: number }>
  if (ask.kind === 'FLAT') slopes = [{ down: { x: 0, z: -1 }, at: mid, y: eave }]
  else if (ask.kind === 'SHED') {
    const high = ask.high ?? 'MAX_Z'
    const down = { MIN_X: { x: 1, z: 0 }, MAX_X: { x: -1, z: 0 }, MIN_Z: { x: 0, z: 1 }, MAX_Z: { x: 0, z: -1 } }[high]
    slopes = [{ down, at: { x: down.x > 0 ? b.x1 : b.x0, z: down.z > 0 ? b.z1 : b.z0 }, y: eave }]
  } else {
    const all = [{ down: { x: 0, z: -1 }, at: { x: mid.x, z: b.z0 } }, { down: { x: 0, z: 1 }, at: { x: mid.x, z: b.z1 } }, { down: { x: -1, z: 0 }, at: { x: b.x0, z: mid.z } }, { down: { x: 1, z: 0 }, at: { x: b.x1, z: mid.z } }]
    const axis = ask.ridge ?? (b.x1 - b.x0 >= b.z1 - b.z0 ? 'X' : 'Z')
    slopes = (ask.kind === 'HIP' ? all : axis === 'X' ? all.slice(0, 2) : all.slice(2)).map((s) => ({ ...s, y: eave }))
  }
  // each slope is the roof where no other lies lower
  const planes: SketchRoofPlan['planes'] = []
  for (const s of slopes) {
    let part: Vec2[] = [...ring]
    for (const o of slopes) {
      if (o === s) continue
      // height of a slope at p: k · (at − p) · down
      const n = { x: s.down.x - o.down.x, z: s.down.z - o.down.z }
      const c = (s.at.x * s.down.x + s.at.z * s.down.z) - (o.at.x * o.down.x + o.at.z * o.down.z)
      const l = Math.hypot(n.x, n.z)
      part = half(part, { x: (n.x * c) / (l * l), z: (n.z * c) / (l * l) }, n)
      if (part.length < 3) break
    }
    const cut = part.length < 3 ? part : ringOf(part)
    if (cut.length < 3 || areaOf(cut) < 0.01) continue
    if (!isSimple(cut)) return null
    planes.push({ boundary: cut, datum: { x: tidy(s.at.x), y: tidy(s.y), z: tidy(s.at.z) }, pitchDeg: ask.pitch, downslope: s.down })
  }
  if (planes.length === 0) return null
  const creases: SketchRoofPlan['creases'] = []
  const free: SketchRoofPlan['free'] = []
  planes.forEach((p, i) => p.boundary.forEach((a, n) => {
    const e = p.boundary[(n + 1) % p.boundary.length]
    const j = planes.findIndex((q, m) => m !== i && q.boundary.some((c, h) => same(c, e) && same(q.boundary[(h + 1) % q.boundary.length], a)))
    if (j > i) creases.push({ kind: Math.abs(roofPlaneTopAt(p, a.x, a.z) - roofPlaneTopAt(p, e.x, e.z)) < 1e-4 ? 'RIDGE' : 'HIP', planes: [i, j], a, b: e })
    if (j >= 0) return
    const l = Math.hypot(e.x - a.x, e.z - a.z)
    const along = Math.abs(((e.x - a.x) * p.downslope.x + (e.z - a.z) * p.downslope.z) / l)
    // out of the slope or into it: a lean-to's high side is no eave
    const falls = (e.z - a.z) * p.downslope.x - (e.x - a.x) * p.downslope.z > 0
    free.push({ kind: ask.kind === 'FLAT' || (along < 1e-3 && falls) ? 'EAVE' : along > 1 - 1e-3 ? 'VERGE' : 'BOUNDARY', plane: i, a, b: e })
  }))
  return { planes, creases, free, ridge: Math.max(...planes.flatMap((p) => p.boundary.map((q) => roofPlaneTopAt(p, q.x, q.z)))), simplified: false }
}

/** A slope over every wall, all equally steep: eaves level all round, whatever the outline. With gables where it can have them. */
function fitted(ask: Ask, eave: number): SketchRoofPlan | null {
  const { ring } = ask
  const hips = skeletonOf(ring)
  const ends = hips && ask.kind === 'GABLE' ? gabled(ring, hips) : null
  const s = ends ?? hips
  if (!s) return null
  const ways = ring.map((a, i) => { const b = ring[(i + 1) % ring.length]; const l = Math.hypot(b.x - a.x, b.z - a.z); return { x: (b.x - a.x) / l, z: (b.z - a.z) / l } })
  const kept = ring.map((_, i) => i).filter((i) => s.faces[i].length >= 3)
  const at = new Map(kept.map((i, k) => [i, k]))
  const planes = kept.map((i) => ({ boundary: s.faces[i], datum: { x: ring[i].x, y: eave, z: ring[i].z }, pitchDeg: ask.pitch, downslope: { x: ways[i].z + 0, z: 0 - ways[i].x } }))
  const creases = s.meetings.map(({ sides: [i, j], a, b }) => {
    const [p, q] = [planes[at.get(i)!], planes[at.get(j)!]]
    if (Math.abs(roofPlaneTopAt(p, a.x, a.z) - roofPlaneTopAt(p, b.x, b.z)) < 1e-3) return { kind: 'RIDGE' as const, planes: [at.get(i)!, at.get(j)!] as [number, number], a, b }
    // seen from its own side of the line a slope lies under the other's: a hip; over it: a valley
    const k = p.boundary.findIndex((v) => same(v, a))
    const on = same(p.boundary[(k + 1) % p.boundary.length], b) ? { x: a.z - b.z, z: b.x - a.x } : { x: b.z - a.z, z: a.x - b.x }
    const falls = (r: { downslope: Vec2 }): number => r.downslope.x * on.x + r.downslope.z * on.z
    return { kind: falls(p) < falls(q) ? ('VALLEY' as const) : ('HIP' as const), planes: [at.get(i)!, at.get(j)!] as [number, number], a, b }
  })
  const free: SketchRoofPlan['free'] = []
  planes.forEach((p, plane) => p.boundary.forEach((a, n) => {
    const b = p.boundary[(n + 1) % p.boundary.length]
    if (creases.some((c) => c.planes.includes(plane) && ((same(c.a, a) && same(c.b, b)) || (same(c.a, b) && same(c.b, a))))) return
    const l = Math.hypot(b.x - a.x, b.z - a.z)
    const along = Math.abs(((b.x - a.x) * p.downslope.x + (b.z - a.z) * p.downslope.z) / l)
    free.push({ kind: along < 1e-3 ? 'EAVE' : along > 1 - 1e-3 ? 'VERGE' : 'BOUNDARY', plane, a, b })
  }))
  return { planes, creases, free, ridge: Math.max(...planes.flatMap((p) => p.boundary.map((v) => roofPlaneTopAt(p, v.x, v.z)))), simplified: ask.kind === 'GABLE' && !ends }
}

export function roofOver(ask: Ask): SketchRoofPlan | null {
  const eave = tidy(ask.underside + ask.thickness / Math.cos((ask.pitch * Math.PI) / 180))
  if ((ask.kind === 'GABLE' || ask.kind === 'HIP') && square(ask.ring) && ask.ring.length > 4) {
    const found: Array<{ plan: SketchRoofPlan; asked: boolean; wings: number; area: number }> = []
    for (const parts of partings(ask.ring)) {
      const b = parts.main
      for (const axis of ['X', 'Z'] as const) {
        const long = b.x1 - b.x0 >= b.z1 - b.z0 ? 'X' : 'Z'
        if (ask.kind === 'HIP' && axis !== long) continue
        const plan = joined(ask, ask.kind, ask.kind, parts, axis, eave) ?? (ask.kind === 'HIP' ? joined(ask, 'HIP', 'GABLE', parts, axis, eave) : null)
        if (plan) found.push({ plan, asked: (ask.ridge ?? long) === axis, wings: parts.wings.length, area: areaOfBox(b) })
      }
    }
    const best = found.sort((p, q) => Number(q.asked) - Number(p.asked) || p.wings - q.wings || q.area - p.area)[0]
    if (best) return best.plan
  }
  if (ask.kind === 'FLAT' || ask.kind === 'SHED' || (square(ask.ring) && ask.ring.length === 4)) return single(ask, eave)
  const own = fitted(ask, eave)
  // four walls and the ridge the owner asked for, which is not the way these four would have it
  const across = ask.kind === 'GABLE' && ask.ring.length === 4 && ask.ridge !== undefined && !own?.creases.some((c) => c.kind === 'RIDGE' && (Math.abs(c.b.x - c.a.x) > Math.abs(c.b.z - c.a.z)) === (ask.ridge === 'X'))
  return (across || own?.simplified ? single(ask, eave) : null) ?? own ?? single(ask, eave)
}
