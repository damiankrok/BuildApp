/**
 * A surface laid to a surface: the end of a level member that comes to a side standing aslant to it — of a balcony, a
 * terrace, a slab, a wall — is cut along that side, so the two meet over the whole of it and not in one corner.
 */
import { floorEdge, wallPlanPointOf, type LinearSolid, type Vec2 } from '@buildapp/model'
import { flat, isLevel, type Member } from './carried.js'
import { add2, at3, dot2, elevationOf, len2, r6, sub2, unit2, type Model } from './roof-kit.js'
import type { Vec3 } from './protocol.js'

/** A side standing upright in the plan: from a to b, its face turned to [n]. */
export type Face = { id: string; a: Vec2; b: Vec2; n: Vec2; code: 'SLAB_EDGE' | 'WALL_FACE' }
type EndOf = 'start' | 'end'

/** How near its nearest corner has to come to the side for the whole end to be laid to it, and how far in it may already be. */
const TOUCHES_M = 0.006
const PAST_M = 0.03
/** Squarer to the side than this there is nothing to cut; further aslant the end would be a blade. */
const SQUARE = Math.cos((0.25 * Math.PI) / 180)
const BLADE = Math.cos((60 * Math.PI) / 180)

/** Every upright side that stands between [y0] and [y1]. */
export function facesAt(m: Model, y0: number, y1: number, skip: ReadonlySet<string> = new Set()): Face[] {
  const out: Face[] = []
  const ring = (id: string, code: Face['code'], pts: readonly Vec2[]): void => {
    const turn = Math.sign(pts.reduce((s, p, i) => s + p.x * pts[(i + 1) % pts.length].z - pts[(i + 1) % pts.length].x * p.z, 0)) || 1
    pts.forEach((a, i) => {
      const b = pts[(i + 1) % pts.length]
      if (len2(sub2(b, a)) < 0.05) return
      const u = unit2(sub2(b, a))
      out.push({ id, code, a, b, n: turn > 0 ? { x: u.z, z: -u.x } : { x: -u.z, z: u.x } })
    })
  }
  for (const s of [...m.balconies, ...m.platforms, ...m.terraces, ...m.slabs]) {
    const top = elevationOf(m, s.levelId) + s.topOffset
    if (!skip.has(s.id) && top > y0 + 0.02 && top - s.thickness < y1 - 0.02) ring(s.id, 'SLAB_EDGE', floorEdge(s))
  }
  for (const w of m.walls) {
    const base = elevationOf(m, w.levelId) + w.baseOffset
    if (skip.has(w.id) || base > y1 - 0.02 || base + w.height < y0 + 0.02) continue
    const L = Math.hypot(w.end.x - w.start.x, w.end.z - w.start.z)
    ring(w.id, 'WALL_FACE', [wallPlanPointOf(w, 0, 0), wallPlanPointOf(w, L, 0), wallPlanPointOf(w, L, w.thickness), wallPlanPointOf(w, 0, w.thickness)])
  }
  return out
}

/** The side the end [e] of [s] looks at aslant: how far on the middle of the end meets it, and how far its nearest corner. */
function ahead(faces: readonly Face[], s: Member, e: EndOf, most: number): { face: Face; middle: number; corner: number } | null {
  const out = unit2(e === 'end' ? sub2(flat(s.end), flat(s.start)) : sub2(flat(s.start), flat(s.end)))
  const side = { x: -out.z, z: out.x }
  const from = flat(s[e])
  let best: { face: Face; middle: number; corner: number } | null = null
  for (const f of faces) {
    const facing = -dot2(f.n, out)
    if (facing > SQUARE || facing < BLADE) continue
    const along = unit2(sub2(f.b, f.a))
    const L = len2(sub2(f.b, f.a))
    const at = [-s.depth / 2, 0, s.depth / 2].map((k) => {
      const p = add2(from, side, k)
      const t = dot2(sub2(f.a, p), f.n) / dot2(out, f.n)
      return { t, u: dot2(sub2(add2(p, out, t), f.a), along) }
    })
    if (at.some((x) => x.u < -0.02 || x.u > L + 0.02)) continue
    const corner = Math.min(...at.map((x) => x.t))
    if (corner > most || at[1].t < -PAST_M || (best && best.corner <= corner)) continue
    best = { face: f, middle: at[1].t, corner }
  }
  return best
}

const facesOf = (m: Model, s: Member): Face[] => facesAt(m, s.start.y - s.width / 2, s.start.y + s.width / 2, new Set([s.id]))

/** How far on each end of [s] would lie on the side it looks at, with the line they would meet in. */
export function fitsAhead(m: Model, s: Member, e: EndOf, most = 3): { by: number; face: Face; line: [Vec3, Vec3] } | null {
  const hit = isLevel(s) ? ahead(facesOf(m, s), s, e, most) : null
  const y = s.start.y - s.width / 2
  return hit ? { by: hit.middle, face: hit.face, line: [at3(hit.face.a, y), at3(hit.face.b, y)] } : null
}

/** [s] with each end that has come to a side standing aslant laid along it. */
export function fitted(m: Model, s: Member): Member {
  if (!isLevel(s)) return s
  const faces = facesOf(m, s)
  let out = s
  for (const e of ['start', 'end'] as const) {
    const hit = ahead(faces, out, e, TOUCHES_M)
    if (!hit) continue
    const way = unit2(e === 'end' ? sub2(flat(out.end), flat(out.start)) : sub2(flat(out.start), flat(out.end)))
    const p = add2(flat(out[e]), way, hit.middle)
    const point = { x: r6(p.x), y: out[e].y, z: r6(p.z) }
    out = { ...out, [e]: point, [e === 'end' ? 'endCut' : 'startCut']: { point, normal: { x: r6(-hit.face.n.x), y: 0, z: r6(-hit.face.n.z) } } }
  }
  return out
}

/** [s] whose cut ends end again where its middle meets the cut: after it was made deeper to one side. */
export function endsOnCuts(s: Member): Member {
  const u = unit2(sub2(flat(s.end), flat(s.start)))
  const on = (p: LinearSolid['start'], cut: Member['endCut']): LinearSolid['start'] => {
    const n = cut ? { x: cut.normal.x, z: cut.normal.z } : null
    if (!cut || !n || Math.abs(dot2(u, n)) < 0.2 || Math.abs(cut.normal.y) > 1e-6) return p
    const q = add2(flat(p), u, dot2(sub2(flat(cut.point), flat(p)), n) / dot2(u, n))
    return { x: r6(q.x), y: p.y, z: r6(q.z) }
  }
  return s.startCut || s.endCut ? { ...s, start: on(s.start, s.startCut), end: on(s.end, s.endCut) } : s
}
