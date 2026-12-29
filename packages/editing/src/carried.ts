/**
 * What stands on what: the underside a column reaches, the floor its foot is on, and what a member would run into. A
 * column that carried something carries it still after either of them changed.
 */
import { linearSolidBasis, pointInPolygonStrict, type LinearSolid, type MemberCut, type Vec2, type Vec3 } from '@buildapp/model'
import type { Refusal } from './editor.js'
import { floorOf, solidAt } from './floors.js'
import { covers, membersInRoof, roofFails } from './roof-carry.js'
import { add2, dot2, len2, put, r6, sub2, unit2, type Model } from './roof-kit.js'

export type Member = LinearSolid
export const flat = (p: Vec3): Vec2 => ({ x: p.x, z: p.z })
export const isUpright = (s: Pick<Member, 'start' | 'end'>): boolean => Math.abs(s.start.x - s.end.x) < 1e-6 && Math.abs(s.start.z - s.end.z) < 1e-6
export const isLevel = (s: Pick<Member, 'start' | 'end'>): boolean => Math.abs(s.start.y - s.end.y) < 1e-6
export const isColumn = (s: Member): boolean => (isUpright(s) && s.role === undefined) || ((s.role === 'COLUMN' || s.role === 'POST') && Math.abs(s.start.y - s.end.y) > Math.hypot(s.start.x - s.end.x, s.start.z - s.end.z))
export const lowEnd = (s: Member): 'start' | 'end' => (s.start.y <= s.end.y ? 'start' : 'end')
export const footAt = (s: Member): Vec2 => flat(s[lowEnd(s)])
export const headAt = (s: Member): Vec2 => flat(s[lowEnd(s) === 'start' ? 'end' : 'start'])
export const footOf = (s: Member): number => Math.min(s.start.y, s.end.y)
export const headOf = (s: Member): number => Math.max(s.start.y, s.end.y)

/** How a column stands: which way it is turned, seen from above, and how far it leans to either side for each metre up. */
export type Stance = { turn: number; lean: Vec2 }
/** Into −90 < a <= 90: a section has no front. */
const folded = (a: number): number => { const b = ((a % 180) + 180) % 180; return b > 90 + 1e-9 ? b - 180 : b }
export function stanceOf(s: Member): Stance {
  const { widthAxis } = linearSolidBasis(s)
  const by = sub2(headAt(s), footAt(s))
  const rise = Math.max(1e-6, headOf(s) - footOf(s))
  return { turn: r6(folded((Math.atan2(widthAxis.z, widthAxis.x) * 180) / Math.PI)), lean: { x: by.x / rise, z: by.z / rise } }
}
/** [s] with its section turned to [turn], whichever way it leans. */
function turnedTo(s: Member, turn: number): Member {
  const { rollDeg: _, ...bare } = s
  const b = linearSolidBasis(bare)
  const [c, z] = [Math.cos((turn * Math.PI) / 180), Math.sin((turn * Math.PI) / 180)]
  // across the member, and seen from above the way it is turned
  const w = { x: c, y: -(c * b.pathDir.x + z * b.pathDir.z) / b.pathDir.y, z }
  const on = (a: Vec3): number => a.x * w.x + a.y * w.y + a.z * w.z
  const roll = r6(folded((Math.atan2(on(b.depthAxis), on(b.widthAxis)) * 180) / Math.PI))
  return Math.abs(roll) < 1e-6 ? bare : { ...bare, rollDeg: roll }
}
/** How far its section reaches along x and along z. */
export function spreadOf(s: Pick<Member, 'width' | 'depth'>, turn: number): { w: number; d: number } {
  const [c, z] = [Math.abs(Math.cos((turn * Math.PI) / 180)), Math.abs(Math.sin((turn * Math.PI) / 180))]
  return { w: r6(c * s.width + z * s.depth), d: r6(z * s.width + c * s.depth) }
}

/** The grade beside the house: what stands on no floor stands on it. */
export function gradeOf(m: Model): number {
  const at = (levelId: string): number => m.levels.find((l) => l.id === levelId)?.elevation ?? 0
  const low = [...m.slabs, ...m.terraces, ...m.platforms.filter((p) => p.topOffset + at(p.levelId) < 1.5)].map((s) => at(s.levelId) + s.topOffset - s.thickness)
  return low.length > 0 ? Math.min(...low) : Math.min(...m.levels.map((l) => l.elevation), 0) - 0.3
}

/** The top of the floor a foot at [p] stands on: the highest one below [under], or the grade. */
export function groundAt(m: Model, p: Vec2, under: number): number {
  let best = gradeOf(m)
  for (const f of [...m.terraces, ...m.platforms, ...m.balconies]) {
    const o = floorOf(m, f.id)
    if (o && o.top < under && o.top > best && pointInPolygonStrict(p, o.outline)) best = o.top
  }
  return best
}

export type Over = { id: string; y: number; /** the soffit, when it is not level */ cut?: MemberCut }

/** The lowest underside over an upright [w] wide (x) and [d] deep (z) at [p], above [from]: a balcony, a canopy, a beam, a roof. */
export function overhead(m: Model, p: Vec2, from: number, w = 0.2, d = 0.2, except: readonly string[] = []): Over | null {
  const all: Over[] = []
  for (const f of [...m.balconies, ...m.platforms, ...m.terraces]) {
    const o = floorOf(m, f.id)
    if (!o || except.includes(f.id)) continue
    const y = o.top - o.o.thickness
    if (y > from && pointInPolygonStrict(p, o.outline)) all.push({ id: f.id, y })
  }
  for (const s of m.linearSolids) {
    if (except.includes(s.id) || !isLevel(s) || isUpright(s) || s.role === 'COPING' || s.role === 'FASCIA' || s.role === 'VERGE_BOARD') continue
    const u = unit2(sub2(flat(s.end), flat(s.start)))
    const q = sub2(p, flat(s.start))
    const [t, across] = [dot2(q, u), Math.abs(q.x * u.z - q.z * u.x)]
    if (t > -0.02 && t < len2(sub2(flat(s.end), flat(s.start))) + 0.02 && across < s.depth / 2 + 0.05 && s.start.y - s.width / 2 > from) all.push({ id: s.id, y: s.start.y - s.width / 2 })
  }
  const corners = [-1, 1].flatMap((i) => [-1, 1].map((k) => ({ x: p.x + (i * w) / 2, z: p.z + (k * d) / 2 })))
  for (const c of covers(m)) {
    if (!c.covers(p)) continue
    const ys = corners.map((q) => c.underAt(q))
    const [lo, hi, y] = [Math.min(...ys), Math.max(...ys), c.underAt(p)]
    if (lo <= from) continue
    if (hi - lo < 1e-4) all.push({ id: c.id, y })
    else {
      const e = 0.05
      const normal = { x: r6(-(c.underAt({ x: p.x + e, z: p.z }) - c.underAt({ x: p.x - e, z: p.z })) / (2 * e)), y: 1, z: r6(-(c.underAt({ x: p.x, z: p.z + e }) - c.underAt({ x: p.x, z: p.z - e })) / (2 * e)) }
      // over a ridge or a valley the soffit is no plane: the head stays level, under the lower side
      const straight = Math.abs(lo + hi - 2 * y) < 2e-3
      all.push(straight ? { id: c.id, y, cut: { point: { x: p.x, y: r6(y - 0.002), z: p.z }, normal } } : { id: c.id, y: lo })
    }
  }
  return all.sort((a, b) => a.y - b.y)[0] ?? null
}

/** What is over a column with its foot at [p]: over its head, wherever that leans to. */
export function overColumn(m: Model, s: Member, p: Vec2, foot: number, stance: Stance = stanceOf(s)): Over | null {
  const { w, d } = spreadOf(s, stance.turn)
  const { lean } = stance
  if (Math.hypot(lean.x, lean.z) < 1e-9) return overhead(m, p, foot + 0.3, w, d, [s.id])
  let y = headOf(s)
  let found: Over | null = null
  // the head of one that leans is where its soffit is, and the soffit is where its head is
  for (let i = 0; i < 12; i++) {
    found = overhead(m, add2(p, lean, y - foot), foot + 0.3, w, d, [s.id])
    if (!found || Math.abs(found.y - y) < 1e-6) return found
    y = found.y
  }
  return found
}

/** The column with its foot at [p] from [foot] to [top], or to what is over it, turned and leaning as it was. */
export function standing(s: Member, p: Vec2, foot: number, top: number | Over, stance: Stance = stanceOf(s)): Member {
  const low = lowEnd(s)
  const high = low === 'start' ? 'end' : 'start'
  const y = typeof top === 'number' ? top : top.y
  const { startCut: _a, endCut: _b, ...bare } = s
  const cut = typeof top === 'number' ? undefined : top.cut
  const leans = Math.hypot(stance.lean.x, stance.lean.z) > 1e-9
  const head = leans ? add2(p, stance.lean, y - foot) : p
  const at = { [low]: { x: r6(p.x), y: r6(foot), z: r6(p.z) }, [high]: { x: r6(head.x), y: r6(y), z: r6(head.z) } }
  // one that leans is cut level: it stands flat on its floor, and what it carries lies flat on it
  const level = (e: string): MemberCut => ({ point: at[e], normal: { x: 0, y: 1, z: 0 } })
  return { ...turnedTo({ ...bare, ...at } as Member, stance.turn), ...(leans ? { [`${low}Cut`]: level(low), [`${high}Cut`]: cut ?? level(high) } : cut ? { [`${high}Cut`]: cut } : {}) } as Member
}

/** What the upright carries: what is over it, when its head is at it. */
export function carries(m: Model, s: Member): Over | null {
  const o = overColumn(m, s, footAt(s), footOf(s))
  return o && Math.abs(o.y - headOf(s)) < 0.03 ? o : null
}

/** The columns of [before] that carried something reach it again in [draft], each standing where it stands there. */
export function reachAgain(before: Model, draft: Model, only?: ReadonlySet<string>): Model {
  const grouped = new Set(before.assemblies.flatMap((a) => (a.kind === 'PERGOLA' ? a.postIds : [])))
  const next = draft.linearSolids.flatMap((s) => {
    if (!isColumn(s) || grouped.has(s.id) || (only && !only.has(s.id))) return []
    const was = before.linearSolids.find((x) => x.id === s.id)
    if (!was || !carries(before, was)) return []
    const is = overColumn(draft, s, footAt(s), footOf(s))
    return is && (Math.abs(is.y - headOf(s)) > 1e-6 || is.cut || s.endCut || s.startCut) ? [standing(s, footAt(s), footOf(s), is)] : []
  })
  return put(draft, 'linearSolids', ...next)
}

/** Whether a cut at either end of [s] took [p] off it. */
function cutOff(s: Member, p: Vec3): boolean {
  const side = (c: MemberCut, q: Vec3): number => (q.x - c.point.x) * c.normal.x + (q.y - c.point.y) * c.normal.y + (q.z - c.point.z) * c.normal.z
  const middle = { x: (s.start.x + s.end.x) / 2, y: (s.start.y + s.end.y) / 2, z: (s.start.z + s.end.z) / 2 }
  return [s.startCut, s.endCut].some((c) => c !== undefined && side(c, p) * side(c, middle) < 0)
}

/** What the members [ids] of [draft] run into that they did not run into in [before]: a wall, a slab, a roof. */
export function membersHit(before: Model, draft: Model, ids: readonly string[]): Refusal | null {
  const own = new Set(ids)
  const at = (m: Model): Set<string> => {
    const out = new Set<string>()
    for (const s of m.linearSolids) {
      if (!own.has(s.id)) continue
      const up = isUpright(s) || isColumn(s)
      const [a, b] = [flat(s.start), flat(s.end)]
      const L = Math.hypot(b.x - a.x, s.end.y - s.start.y, b.z - a.z)
      const n = Math.max(2, Math.min(24, Math.ceil(L / 0.3)))
      const turn = up ? (stanceOf(s).turn * Math.PI) / 180 : 0
      const u = up ? { x: Math.cos(turn), z: Math.sin(turn) } : unit2(sub2(b, a))
      const side = { x: -u.z, z: u.x }
      const [hu, hs] = up ? [s.width / 2 - 0.006, s.depth / 2 - 0.006] : [0, s.depth / 2 - 0.006]
      for (let i = 0; i <= n; i++) {
        const k = 0.002 + (0.996 * i) / n
        const y = s.start.y + (s.end.y - s.start.y) * k
        const c = add2(a, sub2(b, a), k)
        for (const [p, q] of up ? [[-1, -1], [1, -1], [1, 1], [-1, 1]] : [[0, -1], [0, 1]]) {
          const at = add2(add2(c, u, p * hu), side, q * hs)
          if (cutOff(s, { x: at.x, y, z: at.z })) continue
          const wall = solidAt(m, at, y)
          if (wall) out.add(`${s.id}|${wall}`)
          for (const f of [...m.balconies, ...m.platforms]) {
            const o = floorOf(m, f.id)
            const half = up ? 0 : s.width / 2
            if (o && y - half < o.top - 0.005 && y + half > o.top - o.o.thickness + 0.005 && pointInPolygonStrict(at, o.outline)) out.add(`${s.id}|${f.id}`)
          }
        }
      }
    }
    return out
  }
  const still = (['walls', 'roofs', 'roofPlanes', 'balconies', 'levels', 'wallPanels'] as const).every((k) => before[k] === draft[k])
  const inRoof = (): Refusal | null => (still ? membersInRoof(before, draft, own) : roofFails(before, draft))
  const now = at(draft)
  if (now.size === 0) return inRoof()
  const was = at(before)
  const hit = [...now].find((x) => !was.has(x))
  if (hit) return { code: 'OVERLAPS', target: hit.slice(hit.indexOf('|') + 1) }
  return inRoof()
}

/** The model without the members [ids], and nothing that names them. */
export function withoutMembers(m: Model, ids: readonly string[]): Model {
  const gone = new Set(ids)
  const keep = (list: string[]): string[] => (list.some((x) => gone.has(x)) ? list.filter((x) => !gone.has(x)) : list)
  return {
    ...m,
    linearSolids: m.linearSolids.filter((s) => !gone.has(s.id)),
    relationships: m.relationships.filter((r) => !gone.has(r.from) && !gone.has(r.to)),
    constraints: m.constraints.map((c) => ({ ...c, targetIds: keep(c.targetIds) })).filter((c) => c.targetIds.length > 0),
    assemblies: m.assemblies.map((a) => {
      const next = Object.fromEntries(Object.entries(a).map(([k, v]) => [k, Array.isArray(v) && v.every((x) => typeof x === 'string') ? keep(v as string[]) : v]))
      return next as typeof a
    }),
  }
}
