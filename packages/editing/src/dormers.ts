/**
 * Dormers ("jaskółki"): moved along the roof and up and down it, made wider and taller, given another roof, added,
 * doubled, mirrored and taken away.
 *
 * A dormer is its few numbers (`DormerSpec`) and everything else is computed from them and the slope it stands in: its
 * planes, the valleys, the cheeks, the hole in the roof. So an edit reads the numbers off the model, changes them and
 * lays the dormer out again under its own ids. Its window keeps its place in the middle of the front and is made smaller
 * only when it no longer fits.
 */
import {
  layoutDormer,
  pointInPolygonStrict,
  polygonBounds,
  rectToPolygon,
  roofOpeningOutline,
  roofPlaneTopAt,
  windowModule,
  type AssemblyOf,
  type DormerLayout,
  type DormerSpec,
  type DormerType,
  type Opening,
  type Relationship,
  type RoofEdge,
  type RoofPlane,
  type Vec2,
} from '@buildapp/model'
import type { Addition, EditResult, Values } from './editor.js'
import { freshId } from './ids.js'
import { planesFromRoof } from './roof-planes.js'
import { roofFails } from './roof-carry.js'
import { add2, at3, clamp, dot2, drawn, drop, editorOf, elevationOf, len2, lookParams, num, paint, put, refuse, settle, sub2, type Finish, type HandleSpec, type Model, type Snap } from './roof-kit.js'
import { clearOnSlope, middleLine, slopeAt, slopeMoves } from './slope.js'

export type Dormer = AssemblyOf<'DORMER'>

const SHAPES: readonly DormerType[] = ['GABLE', 'SHED', 'FLAT']
export const DORMER_FINISHES: readonly Finish[] = ['RENDER', 'TIMBER_VERTICAL', 'TIMBER_HORIZONTAL', 'BRICK', 'STONE', 'STANDING_SEAM', 'METAL']

/** The dormer an object belongs to: itself, its walls and cheeks, its roof and the roof's planes and edges, its hole. */
export function dormerOf(m: Model, id: string): Dormer | undefined {
  return m.assemblies.find((a): a is Dormer => {
    if (a.kind !== 'DORMER') return false
    if (a.id === id || a.wallIds.includes(id) || a.localRoofAssemblyId === id || a.cutOpeningId === id) return true
    const local = m.assemblies.find((x) => x.id === a.localRoofAssemblyId)
    return local?.kind === 'ROOF' && (local.planeIds.includes(id) || local.edgeIds.includes(id))
  })
}

/** What stands in the way of something on this outline: stacks through the roof and the roof's other openings. */
export function inTheWay(m: Model, outline: readonly Vec2[], hostId: string, own?: string): Set<string> {
  const hit = (poly: readonly Vec2[]): boolean =>
    poly.some((q) => pointInPolygonStrict(q, outline)) || outline.some((q) => pointInPolygonStrict(q, poly)) || pointInPolygonStrict(middle(poly), outline) || crossing(poly, outline)
  return new Set([...m.chimneys.filter((c) => hit(rectToPolygon(c.footprint))).map((c) => c.id), ...m.roofOpenings.filter((o) => o.roofId === hostId && o.id !== own && o.throughId === undefined && hit(roofOpeningOutline(o))).map((o) => o.id)])
}
const middle = (poly: readonly Vec2[]): Vec2 => ({ x: poly.reduce((s, p) => s + p.x / poly.length, 0), z: poly.reduce((s, p) => s + p.z / poly.length, 0) })
const edgeDistance = (p: Vec2, poly: readonly Vec2[]): number =>
  Math.min(...poly.map((a, i) => {
    const b = poly[(i + 1) % poly.length]
    const L = Math.max(1e-9, len2(sub2(b, a)))
    const t = clamp(dot2(sub2(p, a), sub2(b, a)) / (L * L), 0, 1)
    return len2(sub2(p, add2(a, sub2(b, a), t)))
  }))
/**
 * Whether a stack only grazes a hole: a dormer's valley may run past its middle, a rooflight's frame past its edge. Houses
 * are drawn so, and what stood so has to be able to stand so again; nothing new is put there.
 */
export function grazes(m: Model, chimneyId: string, outline: readonly Vec2[], dormer: boolean): boolean {
  const c = m.chimneys.find((x) => x.id === chimneyId)
  if (!c) return false
  const mid = middle(rectToPolygon(c.footprint))
  const half = Math.min(c.footprint.maxX - c.footprint.minX, c.footprint.maxZ - c.footprint.minZ) / 2
  const out = edgeDistance(mid, outline) * (pointInPolygonStrict(mid, outline) ? -1 : 1)
  return out > (dormer ? -0.1 : half - 0.13)
}
const crossing = (a: readonly Vec2[], b: readonly Vec2[]): boolean =>
  a.some((p, i) => {
    const q = a[(i + 1) % a.length]
    return b.some((r, k) => {
      const t = b[(k + 1) % b.length]
      const side = (u: Vec2, v: Vec2, w: Vec2): number => (v.x - u.x) * (w.z - u.z) - (v.z - u.z) * (w.x - u.x)
      return side(p, q, r) * side(p, q, t) < -1e-12 && side(r, t, p) * side(r, t, q) < -1e-12
    })
  })

const localRoof = (m: Model, d: Dormer): AssemblyOf<'ROOF'> | undefined => m.assemblies.find((a): a is AssemblyOf<'ROOF'> => a.kind === 'ROOF' && a.id === d.localRoofAssemblyId)
export const hostPlane = (m: Model, d: Dormer): RoofPlane | undefined => m.roofPlanes.find((p) => p.id === d.hostPlaneIds[0])
const frontOf = (m: Model, d: Dormer) => m.walls.find((w) => w.id === d.wallIds[0])

/** The numbers a dormer is made of, read off the model; undefined when it is not laid out as one. */
export function dormerSpec(m: Model, d: Dormer): DormerSpec | undefined {
  const host = hostPlane(m, d)
  const front = frontOf(m, d)
  const planes = (localRoof(m, d)?.planeIds ?? []).flatMap((id) => m.roofPlanes.find((p) => p.id === id) ?? [])
  if (!host || !front || planes.length === 0 || d.dormerType === 'UNKNOWN') return undefined
  const [p] = planes
  const overhang = Math.max(...planes.flatMap((q) => q.boundary.map((v) => dot2(sub2(v, front.start), host.downslope))))
  const half = len2(sub2(front.end, front.start)) / 2
  const base = { host, front: { start: front.start, end: front.end }, eaveY: p.datum.y, wallThickness: front.thickness, roofThickness: p.thickness, frontOverhang: Math.max(0, overhang) }
  if (d.dormerType === 'GABLE') return { ...base, type: 'GABLE', ridgeY: p.datum.y + half * Math.tan((p.pitchDeg * Math.PI) / 180) }
  if (d.dormerType === 'SHED') return { ...base, type: 'SHED', shedPitchDeg: p.pitchDeg }
  if (d.dormerType === 'FLAT') return { ...base, type: 'FLAT' }
  const ridge = Math.max(...planes.map((q) => q.datum.y))
  return { ...base, type: 'EYEBROW', ridgeY: ridge, roofThickness: p.thickness }
}

/** The dormer's parts under a layout: which id each plane and edge of it carries. */
function partIds(d: Dormer, roof: AssemblyOf<'ROOF'>, was: DormerLayout | undefined, is: DormerLayout): { plane: Map<string, string>; edge: Map<string, string> } {
  const plane = new Map<string, string>()
  const edge = new Map<string, string>()
  const old = { plane: new Map<string, string>(), edge: new Map<string, string>() }
  if (was && was.planes.length === roof.planeIds.length) was.planes.forEach((p, i) => old.plane.set(p.key, roof.planeIds[i]))
  if (was && was.edges.length === roof.edgeIds.length) was.edges.forEach((e, i) => old.edge.set(e.key, roof.edgeIds[i]))
  for (const p of is.planes) plane.set(p.key, old.plane.get(p.key) ?? `${d.id}-roof${is.planes.length > 1 ? `-${p.key.toLowerCase()}` : ''}`)
  for (const e of is.edges) edge.set(e.key, old.edge.get(e.key) ?? `${d.id}-${e.key}`)
  return { plane, edge }
}

/**
 * A window as it stood in the old front, in the new one: it keeps its share of the front's width and of the height over
 * it, so a dormer made as it was has its window as it was; narrower only where it would not fit.
 */
function fitOpening(o: Opening, was: DormerLayout, is: DormerLayout): Opening | null {
  const margin = 0.12
  const headroom = (l: DormerLayout, a: number, width: number, sill: number): number => Math.min(l.frontUndersideAt(a), l.frontUndersideAt(a + width)) - l.frontWall.baseY - sill
  const sill = Math.max(0, is.hostDropAtFront + o.sill - was.hostDropAtFront)
  const k = is.width / was.width
  for (let width = Math.min(o.width * k, is.width - 2 * margin); width >= 0.3; width -= 0.05) {
    const centre = clamp((o.offset + o.width / 2) * k, margin + width / 2, is.width - margin - width / 2)
    const offset = centre - width / 2
    const room = headroom(is, offset, width, sill)
    const height = Math.min((o.height * room) / Math.max(0.05, headroom(was, o.offset, o.width, o.sill)), room - 0.03)
    if (height >= Math.min(o.height, 0.4)) return { ...o, offset, width, sill, height, head: undefined }
  }
  return null
}

const relId = (d: string, from: string, kind: string, to: string): string => {
  const short = (id: string): string => (id.startsWith(`${d}-`) ? id.slice(d.length + 1) : id)
  return `${d}-rel-${short(from)}-${kind.toLowerCase().replace(/_/g, '-')}-${short(to)}`
}

/** The dormer laid out again from [spec], under its own ids; a reason when it cannot stand so. */
export function layDormer(m: Model, d: Dormer, spec: DormerSpec, before = dormerSpec(m, d)): { model: Model } | { refusal: { code: string; target: string } } {
  const roof = localRoof(m, d)
  const front = frontOf(m, d)
  const host = m.roofPlanes.find((p) => p.id === d.hostPlaneIds[0])
  if (!roof || !front || !host || !before) return { refusal: { code: 'NOT_EDITABLE', target: d.id } }
  const r = layoutDormer(spec)
  if (!r.ok) return { refusal: { code: 'NO_ROOM', target: d.id } }
  const L = r.layout
  // the hole has to stay on the one slope it is cut in, clear of its edges
  if (!L.cutOutline.every((q) => pointInPolygonStrict(q, host.boundary))) return { refusal: { code: 'OUTSIDE_HOST', target: d.id } }
  const old = layoutDormer(before)
  const was = old.ok ? old.layout : undefined
  const already = was ? inTheWay(m, was.cutOutline, host.id, d.cutOpeningId) : new Set<string>()
  const grazed = (id: string): boolean => grazes(m, id, L.cutOutline, true)
  for (const id of inTheWay(m, L.cutOutline, host.id, d.cutOpeningId)) if (!already.has(id) && !grazed(id)) return { refusal: { code: 'OVERLAPS', target: id } }
  const ids = partIds(d, roof, was, L)
  const look = m.roofPlanes.find((p) => p.id === roof.planeIds[0])?.materialId
  const level = elevationOf(m, front.levelId)
  let out = m
  const planeIds = L.planes.map((p) => ids.plane.get(p.key) as string)
  const edgeIds = L.edges.map((e) => ids.edge.get(e.key) as string)
  out = drop(out, 'roofPlanes', roof.planeIds.filter((x) => !planeIds.includes(x)))
  out = drop(out, 'roofEdges', roof.edgeIds.filter((x) => !edgeIds.includes(x)))
  out = put(out, 'roofPlanes', ...L.planes.map((p): RoofPlane => {
    const id = ids.plane.get(p.key) as string
    const has = m.roofPlanes.find((x) => x.id === id)
    return { ...(has ?? { id, levelId: front.levelId, evidence: d.evidence, materialId: look }), boundary: p.boundary, datum: p.datum, pitchDeg: p.pitchDeg, downslope: p.downslope, thickness: p.thickness }
  }))
  out = put(out, 'roofEdges', ...L.edges.map((e): RoofEdge => {
    const id = ids.edge.get(e.key) as string
    const has = m.roofEdges.find((x) => x.id === id)
    return { ...(has ?? { id, evidence: d.evidence }), kind: e.kind, planeIds: e.planes.map((k) => (k === 'HOST' ? host.id : (ids.plane.get(k) as string))), start: e.start, end: e.end }
  }))
  const cut = m.roofOpenings.find((o) => o.id === d.cutOpeningId)
  if (cut) out = put(out, 'roofOpenings', { ...cut, roofId: host.id, footprint: polygonBounds(L.cutOutline), outline: L.cutOutline })
  out = put(out, 'walls', { ...front, start: L.frontWall.start, end: L.frontWall.end, baseOffset: L.frontWall.baseY - level, height: L.frontWall.height, thickness: L.frontWall.thickness, topProfile: { kind: 'FOLLOW_ROOF_PLANES' as const, planeIds } })
  L.cheeks.forEach((c, i) => {
    const has = m.wallPanels.find((p) => p.id === d.wallIds[i + 1])
    if (has) out = put(out, 'wallPanels', { ...has, start: c.start, end: c.end, bottom: c.bottom, top: c.top, thickness: c.thickness, hostId: host.id })
  })
  let openingIds = d.openingIds
  if (was) {
    for (const o of m.openings.filter((x) => x.wallId === front.id)) {
      const fits = fitOpening(o, was, L)
      if (!fits) return { refusal: { code: 'TOO_SMALL', target: d.id } }
      out = put(out, 'openings', fits)
    }
    openingIds = d.openingIds.filter((id) => out.openings.some((o) => o.id === id))
  }
  // which part stands on which: stated again only when the parts are others
  if (planeIds.join() !== roof.planeIds.join() || host.id !== d.hostPlaneIds[0]) {
    const parts = new Set([...roof.planeIds, ...planeIds])
    out = { ...out, relationships: [...out.relationships.filter((q) => !(parts.has(q.from) || parts.has(q.to))), ...planeRelations(d.id, d.wallIds, L, ids.plane, host.id)] }
  }
  return {
    model: {
      ...out,
      assemblies: out.assemblies.map((a) => {
        if (a.id === d.id && a.kind === 'DORMER') return { ...a, dormerType: spec.type, footprintOnRoof: L.cutOutline, openingIds }
        if (a.id === roof.id && a.kind === 'ROOF') return { ...a, classification: spec.type === 'EYEBROW' ? 'COMPOSITE' : spec.type, planeIds, edgeIds }
        return a
      }),
    },
  }
}

function planeRelations(id: string, wallIds: readonly string[], L: DormerLayout, plane: ReadonlyMap<string, string>, hostId: string): Relationship[] {
  const out: Relationship[] = []
  const rel = (kind: Relationship['kind'], from: string, to: string): void => void out.push({ id: relId(id, from, kind, to), kind, from, to })
  for (const p of L.planes) {
    const pid = plane.get(p.key) as string
    rel('SUPPORTED_BY', pid, wallIds[0])
    rel('MEETS', pid, hostId)
    for (const c of p.key === 'L' ? [wallIds[1]] : p.key === 'R' ? [wallIds[2]] : p.key.startsWith('Arc') ? [] : [wallIds[1], wallIds[2]]) if (c) rel('SUPPORTED_BY', pid, c)
  }
  return out
}

// ---------------------------------------------------------------------------
// The dormer's numbers as the owner has them
// ---------------------------------------------------------------------------

type Frame = { u: Vec2; d: Vec2; /** the plane's extent across the slope */ s0: number; s1: number; /** the eave's distance down the slope from the datum */ eave: number }

const frameOf = (p: RoofPlane): Frame => {
  const d = p.downslope
  const u = { x: -d.z, z: d.x }
  const s = p.boundary.map((q) => dot2(q, u))
  return { u, d, s0: Math.min(...s), s1: Math.max(...s), eave: Math.max(...p.boundary.map((q) => dot2(q, d))) }
}

type Numbers = { offset: number; push: number; width: number; height: number; overhang: number; pitch?: number }

function numbersOf(spec: DormerSpec, f: Frame): Numbers {
  const { start, end } = spec.front
  const [a, b] = [dot2(start, f.u), dot2(end, f.u)]
  const y = roofPlaneTopAt(spec.host, start.x, start.z)
  const width = Math.abs(b - a)
  const base = { offset: Math.min(a, b) - f.s0, push: f.eave - dot2(start, f.d), width, height: spec.eaveY - y, overhang: spec.frontOverhang }
  if (spec.type === 'GABLE') return { ...base, pitch: (Math.atan(((spec.ridgeY as number) - spec.eaveY) / (width / 2)) * 180) / Math.PI }
  if (spec.type === 'SHED') return { ...base, pitch: spec.shedPitchDeg }
  return base
}

/** The spec with these numbers: moved, it keeps its heights over the roof; widened, its middle and its pitch. */
function specFrom(spec: DormerSpec, f: Frame, n: Numbers, type: DormerSpec['type']): DormerSpec {
  const at = (s: number): Vec2 => add2({ x: f.u.x * (f.s0 + s), z: f.u.z * (f.s0 + s) }, f.d, f.eave - n.push)
  const start = at(n.offset)
  const y = roofPlaneTopAt(spec.host, start.x, start.z)
  const eaveY = y + n.height
  const pitch = n.pitch ?? 40
  const base: DormerSpec = { type, host: spec.host, front: { start, end: at(n.offset + n.width) }, eaveY, wallThickness: spec.wallThickness, roofThickness: spec.roofThickness, frontOverhang: n.overhang }
  if (type === 'GABLE') return { ...base, ridgeY: eaveY + (n.width / 2) * Math.tan((pitch * Math.PI) / 180) }
  if (type === 'SHED') return { ...base, shedPitchDeg: pitch }
  if (type === 'EYEBROW') return { ...base, ridgeY: eaveY + ((spec.ridgeY as number) - spec.eaveY) }
  return base
}

/** The middle of the roof, the mirror of another dormer, half way between two, in line with one across the ridge. */
function alignments(m: Model, d: Dormer | undefined, host: RoofPlane, f: Frame, width: number): Snap[] {
  const span = f.s1 - f.s0
  const at = (c: number): number => c - width / 2
  const out: Snap[] = [{ value: at(span / 2), code: 'SYMMETRIC', target: host.id, line: middleLine({ ...f, run: f.eave - Math.min(...host.boundary.map((q) => dot2(q, f.d))), topAt: (q) => roofPlaneTopAt(host, q.x, q.z) }) }]
  const beside: number[] = []
  for (const other of m.assemblies) {
    if (other.kind !== 'DORMER' || other.id === d?.id) continue
    const w = frontOf(m, other)
    const h = hostPlane(m, other)
    if (!w || !h || Math.abs(dot2(h.downslope, f.d)) < 0.999) continue
    const c = (dot2(w.start, f.u) + dot2(w.end, f.u)) / 2 - f.s0
    out.push({ value: at(c), code: 'CENTRE', target: w.id })
    if (h.id !== host.id) continue
    out.push({ value: at(span - c), code: 'SYMMETRIC', target: w.id })
    beside.push(c)
  }
  beside.sort((a, b) => a - b)
  beside.slice(1).forEach((c, i) => out.push({ value: at((c + beside[i]) / 2), code: 'EQUAL_SPACING' }, { value: at(2 * c - beside[i]), code: 'EQUAL_SPACING' }, { value: at(2 * beside[i] - c), code: 'EQUAL_SPACING' }))
  return out
}

function apply(m: Model, id: string, values: Values): EditResult {
  const d = dormerOf(m, id)
  const spec = d ? dormerSpec(m, d) : undefined
  if (!d || !spec) return refuse('NOT_EDITABLE', id)
  const f = frameOf(hostPlane(m, d) as RoofPlane)
  const n = numbersOf(spec, f)
  let out = m
  const shape = (values.roofShape as DormerSpec['type'] | undefined) ?? spec.type
  if (['offset', 'offsetStart', 'offsetEnd', 'push', 'width', 'height', 'overhang', 'pitch', 'roofShape'].some((k) => k in values)) {
    // each side by itself, or widened about its middle, unless it is told where to begin
    const [start, end] = [num(values, 'offsetStart', 0), num(values, 'offsetEnd', 0)]
    const even = num(values, 'width', n.width)
    const width = even + start + end
    if (width < 0.8 - 1e-9 && width < n.width) return refuse('TOO_SMALL', id)
    const offset = num(values, 'offset', n.offset - (even - n.width) / 2) - start
    let pitch = num(values, 'pitch', n.pitch ?? 40)
    if (shape !== spec.type && !('pitch' in values)) pitch = shape === 'SHED' ? Math.max(5, spec.host.pitchDeg * 0.35) : 40
    const next = specFrom(spec, f, { offset, push: num(values, 'push', n.push), width, height: num(values, 'height', n.height), overhang: num(values, 'overhang', n.overhang), pitch }, shape)
    const laid = layDormer(out, d, next)
    if ('refusal' in laid) return { ok: false, refusal: laid.refusal }
    out = laid.model
  }
  const front = frontOf(m, d)
  out = paint(out, 'walls', front ? [front.id] : [], values)
  out = paint(out, 'wallPanels', d.wallIds.slice(1), values)
  return settle(out)
}

export const DORMER_EDITOR = editorOf({
  takes: (m, id) => dormerOf(m, id) !== undefined,
  describe(m, id) {
    const d = dormerOf(m, id)
    const spec = d ? dormerSpec(m, d) : undefined
    const front = d ? frontOf(m, d) : undefined
    if (!d || !spec || !front) return null
    const host = hostPlane(m, d) as RoofPlane
    const f = frameOf(host)
    const n = numbersOf(spec, f)
    const span = f.s1 - f.s0
    const lower = add2(add2({ x: f.u.x * (f.s0 + n.offset), z: f.u.z * (f.s0 + n.offset) }, f.d, f.eave - n.push), f.u, n.width / 2)
    const y = spec.eaveY - n.height
    const ridge = spec.ridgeY ?? spec.eaveY
    const slope = slopeAt(m, host.id, lower)
    // as wide, as tall, as far up its roof as another
    const others = m.assemblies.flatMap((a) => { const o = a.kind === 'DORMER' && a.id !== d.id ? dormerSpec(m, a) : undefined; return o && a.kind === 'DORMER' ? [{ id: a.wallIds[0], n: numbersOf(o, frameOf(hostPlane(m, a) as RoofPlane)) }] : [] })
    const sizes = (k: 'width' | 'height' | 'push'): Snap[] => others.map((o) => ({ value: o.n[k], code: 'SAME_SIZE', target: o.id }))
    const side = (s: 1 | -1): Vec2 => add2(lower, f.u, (s * n.width) / 2)
    const handles: HandleSpec[] = [
      {
        key: 'move',
        shape: 'MOVE',
        at: at3(lower, y + n.height / 2),
        axes: [
          { param: 'offset', axis: at3(f.u, 0), lines: { edges: [at3(side(-1), y), at3(side(1), y)], middle: at3(lower, y) } },
          { param: 'push', axis: { x: -f.d.x, y: 0, z: -f.d.z }, lines: { edges: [at3(lower, y)] } },
        ],
      },
      { key: 'left', shape: 'SIDE', at: at3(side(-1), y + n.height / 2), axes: [{ param: 'offsetStart', axis: at3({ x: -f.u.x, z: -f.u.z }, 0), lines: { edges: [at3(side(-1), y)] } }] },
      { key: 'right', shape: 'SIDE', at: at3(side(1), y + n.height / 2), axes: [{ param: 'offsetEnd', axis: at3(f.u, 0), lines: { edges: [at3(side(1), y)] } }] },
      { key: 'top', shape: 'TOP', at: at3(lower, ridge), axes: [{ param: 'height', axis: { x: 0, y: 1, z: 0 }, lines: { edges: [at3(lower, spec.ridgeY ?? spec.eaveY)] } }] },
    ]
    return {
      kind: 'DORMER',
      name: d.name ?? null,
      numbers: [
        { key: 'width', group: 'SIZE', type: 'LENGTH', value: n.width, lo: 0.8, hi: span, snaps: sizes('width') },
        { key: 'height', group: 'SIZE', type: 'LENGTH', value: n.height, lo: 0.3, hi: 4, snaps: sizes('height') },
        { key: 'offset', group: 'PLACE', type: 'LENGTH', value: n.offset, lo: 0, hi: span - n.width, snaps: alignments(m, d, host, f, n.width) },
        { key: 'push', group: 'PLACE', type: 'LENGTH', value: n.push, lo: 0, hi: 12, snaps: sizes('push') },
        ...(['offsetStart', 'offsetEnd'] as const).map((key) => ({ key, group: 'PLACE' as const, type: 'LENGTH' as const, value: 0, lo: Math.min(0, 0.8 - n.width), hi: Math.max(0, key === 'offsetStart' ? n.offset : span - n.width - n.offset) })),
        ...(n.pitch !== undefined ? [{ key: 'pitch', group: 'SHAPE' as const, type: 'ANGLE' as const, value: n.pitch, lo: spec.type === 'SHED' ? 3 : 15, hi: spec.type === 'SHED' ? host.pitchDeg - 1 : 65 }] : []),
        { key: 'overhang', group: 'SHAPE', type: 'LENGTH', value: n.overhang, lo: 0, hi: 1 },
      ],
      others: [...(SHAPES.includes(spec.type) ? [{ key: 'roofShape', group: 'SHAPE' as const, type: 'CHOICE' as const, value: spec.type, options: [...SHAPES] }] : []), ...lookParams(m, front.materialId, DORMER_FINISHES)],
      handles,
      skip: [host.id, ...d.wallIds, ...d.openingIds, ...(localRoof(m, d)?.planeIds ?? []), ...(d.cutOpeningId ? [d.cutOpeningId] : [])],
      plane: { at: at3(lower, y), n: at3(f.d, 0), within: n.push + 1.5 },
      ...(slope ? { tapes: { clear: clearOnSlope(m, slope, polygonBounds(d.footprintOnRoof), new Set([d.cutOpeningId ?? ''])), moves: slopeMoves(slope, 'offset', 'push') } } : {}),
      actions: ['REMOVE', 'DUPLICATE', 'MIRROR'],
      additions: m.openings.some((o) => o.wallId === front.id) ? [] : ['WINDOW'],
    }
  },
  apply,
  remove(m, id) {
    const d = dormerOf(m, id)
    return d ? settle(removeDormer(m, d)) : refuse('UNKNOWN_TARGET', id)
  },
  duplicate(m, id, at) {
    const d = dormerOf(m, id)
    const spec = d ? dormerSpec(m, d) : undefined
    if (!d || !spec) return refuse('NOT_EDITABLE', id)
    const f = frameOf(hostPlane(m, d) as RoofPlane)
    const n = numbersOf(spec, f)
    const span = f.s1 - f.s0
    const wanted = at ? [dot2(at, f.u) - f.s0 - n.width / 2] : [span - n.offset - n.width, n.offset + n.width + 0.6, n.offset - n.width - 0.6, n.offset + n.width + 0.2, n.offset - n.width - 0.2]
    return firstThatStands(m, d, spec, f, n, wanted)
  },
  mirror(m, id) {
    const d = dormerOf(m, id)
    const spec = d ? dormerSpec(m, d) : undefined
    if (!d || !spec) return refuse('NOT_EDITABLE', id)
    const f = frameOf(hostPlane(m, d) as RoofPlane)
    const n = numbersOf(spec, f)
    const offset = f.s1 - f.s0 - n.offset - n.width
    if (Math.abs(offset - n.offset) < 0.005) return refuse('NOTHING_CHANGED', id)
    return apply(m, id, { offset })
  },
})

/** The dormer and all it is made of, gone; the hole it stood in closes. */
export function removeDormer(m: Model, d: Dormer): Model {
  const roof = localRoof(m, d)
  const gone = new Set([d.id, ...d.wallIds, ...(roof ? [roof.id, ...roof.planeIds, ...roof.edgeIds] : []), ...(d.cutOpeningId ? [d.cutOpeningId] : [])])
  const openings = m.openings.filter((o) => gone.has(o.wallId)).map((o) => o.id)
  for (const o of openings) gone.add(o)
  for (const w of [...m.windows, ...m.doors]) if (gone.has(w.openingId)) gone.add(w.id)
  for (const r of m.surfaceRegions) if (gone.has(r.hostId)) gone.add(r.id)
  const keep = <T extends { id: string }>(list: readonly T[]): T[] => list.filter((o) => !gone.has(o.id))
  return {
    ...m,
    walls: keep(m.walls),
    wallPanels: keep(m.wallPanels),
    roofPlanes: keep(m.roofPlanes),
    roofEdges: keep(m.roofEdges),
    roofOpenings: keep(m.roofOpenings),
    openings: keep(m.openings),
    windows: keep(m.windows),
    doors: keep(m.doors),
    surfaceRegions: keep(m.surfaceRegions),
    relationships: m.relationships.filter((r) => !gone.has(r.from) && !gone.has(r.to)),
    constraints: m.constraints.map((c) => ({ ...c, targetIds: c.targetIds.filter((t) => !gone.has(t)) })).filter((c) => c.targetIds.length > 0),
    assemblies: keep(m.assemblies).map((a) => {
      if (a.kind === 'ROOF') return a.dormerIds.some((x) => gone.has(x)) || a.openingIds.some((x) => gone.has(x)) ? { ...a, dormerIds: a.dormerIds.filter((x) => !gone.has(x)), openingIds: a.openingIds.filter((x) => !gone.has(x)) } : a
      if (a.kind === 'FACADE') return { ...a, wallIds: a.wallIds.filter((x) => !gone.has(x)), openingIds: a.openingIds.filter((x) => !gone.has(x)) }
      return a
    }),
  }
}

// ---------------------------------------------------------------------------
// New dormers
// ---------------------------------------------------------------------------

type NewDormer = { spec: DormerSpec; hostId: string; wallMaterialId?: string; roofMaterialId?: string; window: Omit<Opening, 'id' | 'wallId' | 'kind'>[] | null; windowLike?: string }

/** A dormer built from nothing under new ids; null when it cannot stand there. */
function buildDormer(m: Model, b: NewDormer): { model: Model; id: string; frontId: string } | { refusal: string } {
  const r = layoutDormer(b.spec)
  if (!r.ok) return { refusal: 'NO_ROOM' }
  const L = r.layout
  const host = m.roofPlanes.find((p) => p.id === b.hostId)
  if (!host || !L.cutOutline.every((q) => pointInPolygonStrict(q, host.boundary))) return { refusal: 'OUTSIDE_HOST' }
  if (inTheWay(m, L.cutOutline, host.id).size > 0) return { refusal: 'OVERLAPS' }
  const id = freshId(m, 'assembly', 'dormer')
  let out = m
  const level = elevationOf(m, host.levelId)
  const plane = new Map(L.planes.map((p) => [p.key as string, `${id}-roof${L.planes.length > 1 ? `-${p.key.toLowerCase()}` : ''}`]))
  const planeIds = [...plane.values()]
  const [frontId, cheekL, cheekR, cutId, roofId] = [`${id}-front`, `${id}-cheek-l`, `${id}-cheek-r`, `${id}-cut`, `${id}-roof-assembly`]
  out = put(out, 'roofOpenings', { id: cutId, roofId: host.id, kind: 'DORMER' as const, footprint: polygonBounds(L.cutOutline), outline: L.cutOutline })
  out = put(out, 'roofPlanes', ...L.planes.map((p): RoofPlane => ({ id: plane.get(p.key) as string, levelId: host.levelId, boundary: p.boundary, datum: p.datum, pitchDeg: p.pitchDeg, downslope: p.downslope, thickness: p.thickness, materialId: b.roofMaterialId ?? host.materialId })))
  out = put(out, 'roofEdges', ...L.edges.map((e): RoofEdge => ({ id: `${id}-${e.key}`, kind: e.kind, planeIds: e.planes.map((k) => (k === 'HOST' ? host.id : (plane.get(k) as string))), start: e.start, end: e.end })))
  const fw = L.frontWall
  out = put(out, 'walls', { id: frontId, levelId: host.levelId, start: fw.start, end: fw.end, thickness: fw.thickness, height: fw.height, baseOffset: fw.baseY - level, kind: 'EXTERIOR' as const, topProfile: { kind: 'FOLLOW_ROOF_PLANES' as const, planeIds }, materialId: b.wallMaterialId })
  out = put(out, 'wallPanels', ...L.cheeks.map((c, i) => ({ id: i === 0 ? cheekL : cheekR, levelId: host.levelId, role: 'DORMER_CHEEK' as const, start: c.start, end: c.end, thickness: c.thickness, bottom: c.bottom, top: c.top, hostId: host.id, materialId: b.wallMaterialId })))
  const rels: Relationship[] = [frontId, cheekL, cheekR].map((w) => ({ id: relId(id, w, 'HOSTED_BY', host.id), kind: 'HOSTED_BY' as const, from: w, to: host.id }))
  out = { ...out, relationships: [...out.relationships, ...rels, ...planeRelations(id, [frontId, cheekL, cheekR], L, plane, host.id)] }
  const owner = m.assemblies.find((a): a is AssemblyOf<'ROOF'> => a.kind === 'ROOF' && a.planeIds.includes(host.id))
  const dormer: Dormer = { id, kind: 'DORMER', dormerType: b.spec.type, ...(owner ? { hostRoofAssemblyId: owner.id } : {}), hostPlaneIds: [host.id], footprintOnRoof: L.cutOutline, wallIds: [frontId, cheekL, cheekR], localRoofAssemblyId: roofId, cutOpeningId: cutId, openingIds: [], hostIds: [host.id], quality: 'COMPLETE' }
  out = {
    ...out,
    assemblies: [
      ...out.assemblies.map((a) => (owner && a.id === owner.id ? { ...owner, dormerIds: [...owner.dormerIds, id], openingIds: [...owner.openingIds, cutId] } : a)),
      { id: roofId, kind: 'ROOF' as const, classification: b.spec.type === 'EYEBROW' ? ('COMPOSITE' as const) : b.spec.type, planeIds, edgeIds: L.edges.map((e) => `${id}-${e.key}`), openingIds: [], dormerIds: [], chimneyIds: [], trimIds: [], hostIds: [host.id], quality: 'COMPLETE' as const },
      dormer,
    ],
  }
  for (const w of b.window ?? defaultWindow(L)) {
    const placed = putWindow(out, id, w, b.windowLike)
    if (!placed) return { refusal: 'TOO_SMALL' }
    out = placed
  }
  return { model: out, id, frontId }
}

/** A window that suits the front: as wide as leaves a pier each side, from a low sill to under the roof. */
function defaultWindow(L: DormerLayout): Array<Omit<Opening, 'id' | 'wallId' | 'kind'>> {
  for (let width = Math.min(2.4, L.width - 0.5); width >= 0.45; width -= 0.1) {
    const offset = (L.width - width) / 2
    const head = Math.min(L.frontUndersideAt(offset), L.frontUndersideAt(offset + width)) - L.frontWall.baseY - 0.08
    const sill = L.hostDropAtFront + 0.12
    const height = Math.min(1.5, head - sill)
    if (height >= Math.min(0.6, width * 0.7)) return [{ offset, sill, width, height }]
  }
  return []
}

function putWindow(m: Model, dormerId: string, w: Omit<Opening, 'id' | 'wallId' | 'kind'>, like?: string): Model | null {
  const d = m.assemblies.find((a): a is Dormer => a.kind === 'DORMER' && a.id === dormerId)
  const front = d ? frontOf(m, d) : undefined
  if (!d || !front || w.width < 0.3 || w.height < 0.3) return null
  const id = freshId(m, 'window')
  const openingId = freshId(m, 'opening')
  const pattern = m.windows.find((x) => x.id === like) ?? m.windows[0]
  const glass = pattern?.materialId ?? m.materials.find((x) => x.opacity !== undefined && x.opacity < 1)?.id
  const base = { id, openingId, frameWidth: 0.07, frameDepth: 0.08, frameInset: Math.max(0, Math.min(0.06, front.thickness - 0.08)), glassThickness: 0.024, divisions: w.width > 1.5 ? 2 : 1, ...(glass ? { materialId: glass } : {}) }
  const mod = windowModule(base, false, w)
  const out = put(put(m, 'openings', { id: openingId, wallId: front.id, kind: 'WINDOW' as const, ...w }), 'windows', { ...base, module: mod.module, ...(mod.divisions !== undefined ? { divisions: mod.divisions } : {}) })
  return { ...out, assemblies: out.assemblies.map((a) => (a.id === d.id && a.kind === 'DORMER' ? { ...a, openingIds: [...a.openingIds, openingId] } : a)) }
}

function firstThatStands(m: Model, d: Dormer, spec: DormerSpec, f: Frame, n: Numbers, offsets: readonly number[]): EditResult {
  const front = frontOf(m, d)
  const roof = localRoof(m, d)
  let last = refuse('NO_ROOM', d.id)
  for (const offset of offsets) {
    if (offset < 0 || offset + n.width > f.s1 - f.s0) continue
    const windows = m.openings.filter((o) => o.wallId === front?.id).map(({ offset: a, sill, width, height }) => ({ offset: a, sill, width, height }))
    const built = buildDormer(m, {
      spec: specFrom(spec, f, { ...n, offset }, spec.type),
      hostId: d.hostPlaneIds[0],
      wallMaterialId: front?.materialId,
      roofMaterialId: m.roofPlanes.find((p) => p.id === roof?.planeIds[0])?.materialId,
      window: windows,
      windowLike: m.windows.find((w) => w.openingId === d.openingIds[0])?.id,
    })
    if ('refusal' in built) {
      last = refuse(built.refusal, d.id)
      continue
    }
    const done = settle(built.model, { select: built.frontId })
    if (done.ok) return done
    last = done
  }
  return last
}

/** The slope a point lies on: the tapped plane, or the plane of the tapped roof under the finger. */
export function planeAt(m: Model, host: string | null | undefined, at: Vec2 & { y?: number }): RoofPlane | undefined {
  const own = m.roofPlanes.find((p) => p.id === host)
  if (own) return own
  const roof = m.assemblies.find((a) => a.id === host)
  const among = roof?.kind === 'ROOF' ? m.roofPlanes.filter((p) => roof.planeIds.includes(p.id)) : []
  const on = among.filter((p) => pointInPolygonStrict(at, p.boundary))
  return (on.length > 0 ? on : among).sort((p, q) => Math.abs(roofPlaneTopAt(p, at.x, at.z) - (at.y ?? 0)) - Math.abs(roofPlaneTopAt(q, at.x, at.z) - (at.y ?? 0)))[0]
}

const isPitchedRoof = (m: Model, id: string | null): boolean => {
  if (id === null || dormerOf(m, id)) return false
  const p = m.roofPlanes.find((x) => x.id === id)
  if (p) return p.pitchDeg > 15
  const a = m.assemblies.find((x) => x.id === id)
  if (a?.kind === 'ROOF') return m.roofPlanes.some((x) => a.planeIds.includes(x.id) && x.pitchDeg > 15)
  return m.roofs.some((r) => r.id === id && r.kind === 'GABLE' && r.pitchDeg > 15)
}

export const DORMER_ADDITION: Addition = {
  code: 'DORMER',
  fits: isPitchedRoof,
  add(m, edit) {
    const given = edit.values
    let model = m
    // a roof stated whole takes no dormer: it is stated as its planes first, the same roof to the millimetre
    const whole = m.roofs.find((r) => r.id === edit.host)
    if (whole) {
      const planes = planesFromRoof(m, whole.id)
      if (!planes) return refuse('UNSUPPORTED_SHAPE', whole.id)
      model = planes
    }
    const host = planeAt(model, edit.host, edit.at)
    if (!host || host.pitchDeg <= 15) return refuse('UNSUPPORTED_SHAPE', edit.host)
    const f = frameOf(host)
    const run = f.eave - Math.min(...host.boundary.map((q) => dot2(q, f.d)))
    const rise = run * Math.tan((host.pitchDeg * Math.PI) / 180)
    const wall = model.walls.find((w) => w.topProfile?.kind === 'FOLLOW_ROOF_PLANES' && w.kind === 'EXTERIOR' && !dormerOf(model, w.id)) ?? model.walls.find((w) => w.kind === 'EXTERIOR')
    let last = refuse('NO_ROOM', edit.host)
    // the proportions a roof this size carries, and smaller ones where the place is tight
    for (const k of [1, 0.85, 0.7, 0.55, 0.42]) {
      const width = num(given, 'width', clamp((f.s1 - f.s0) * 0.22, 1.4, 2.4) * k)
      const height = num(given, 'height', clamp(rise * 0.28, 0.75, 1.35) * k)
      const pitch = num(given, 'pitch', clamp(host.pitchDeg, 25, 45))
      const s = dot2(drawn(model, edit.at, roofPlaneTopAt(host, edit.at.x, edit.at.z), [f.u], 0, new Set([host.id])), f.u) - f.s0 - width / 2
      // the finger points at the middle of what it wants: the front stands a little lower down the slope
      const touched = f.eave - dot2(edit.at, f.d)
      const need = (height + (width / 2) * Math.tan((pitch * Math.PI) / 180)) / Math.tan((host.pitchDeg * Math.PI) / 180)
      for (const push of [clamp(touched - need / 2, 0.35, Math.max(0.35, run - need - 0.15)), clamp(run - need - 0.15, 0.3, run)]) {
        for (const aside of 'offset' in (given ?? {}) ? [0] : [0, 0.6, -0.6, 1.2, -1.2]) {
          const n: Numbers = { offset: clamp(num(given, 'offset', s + aside), 0.3, Math.max(0.3, f.s1 - f.s0 - width - 0.3)), push: num(given, 'push', push), width, height, overhang: num(given, 'overhang', 0.25), pitch }
          const type = (given?.roofShape as DormerSpec['type'] | undefined) ?? 'GABLE'
          const seed: DormerSpec = { type, host, front: { start: { x: 0, z: 0 }, end: { x: 1, z: 0 } }, eaveY: 0, wallThickness: 0.2, roofThickness: 0.2, frontOverhang: 0.25 }
          const built = buildDormer(model, { spec: specFrom(seed, f, type === 'SHED' ? { ...n, pitch: Math.max(5, host.pitchDeg * 0.35) } : n, type), hostId: host.id, wallMaterialId: wall?.materialId, window: null })
          if ('refusal' in built) {
            last = refuse(built.refusal, edit.host)
            continue
          }
          const done = settle(built.model, { select: built.frontId })
          if (done.ok && !roofFails(m, done.model)) return done
          if (!done.ok) last = done
        }
      }
    }
    return last
  },
}

/** A window in the front of a dormer that has none. */
export const DORMER_WINDOW_ADDITION: Addition = {
  code: 'WINDOW',
  fits: (m, host) => {
    const d = host === null ? undefined : dormerOf(m, host)
    const front = d ? frontOf(m, d) : undefined
    return front !== undefined && !m.openings.some((o) => o.wallId === front.id)
  },
  add(m, edit) {
    const d = edit.host ? dormerOf(m, edit.host) : undefined
    const spec = d ? dormerSpec(m, d) : undefined
    const laid = spec ? layoutDormer(spec) : undefined
    if (!d || !laid?.ok) return refuse('NOT_EDITABLE', edit.host)
    const [w] = defaultWindow(laid.layout)
    if (!w) return refuse('NO_ROOM', edit.host)
    const width = num(edit.values, 'width', w.width)
    const out = putWindow(m, d.id, { offset: (laid.layout.width - width) / 2, sill: w.sill, width, height: num(edit.values, 'height', w.height) })
    if (!out) return refuse('TOO_SMALL', edit.host)
    return settle(out, { select: out.windows[out.windows.length - 1].id })
  },
}

export const dormerNumbers = (m: Model, d: Dormer): Numbers | undefined => {
  const spec = dormerSpec(m, d)
  const host = hostPlane(m, d)
  return spec && host ? numbersOf(spec, frameOf(host)) : undefined
}

/** The dormers of changed slopes, laid out again where they stood on them ([slid]: how far a plane went along with its eave). */
export function carryDormers(before: Model, draft: Model, slid: ReadonlyMap<string, Vec2>): { model: Model } | { refusal: { code: string; target: string } } {
  let out = draft
  for (const d of before.assemblies) {
    if (d.kind !== 'DORMER') continue
    const spec = dormerSpec(before, d)
    const was = hostPlane(before, d)
    const is = hostPlane(draft, d)
    if (!spec || !was || !is || was === is) continue
    const by = slid.get(is.id) ?? { x: 0, z: 0 }
    const front = { start: add2(spec.front.start, by), end: add2(spec.front.end, by) }
    const dy = roofPlaneTopAt(is, front.start.x, front.start.z) - roofPlaneTopAt(was, spec.front.start.x, spec.front.start.z)
    const next: DormerSpec = { ...spec, host: is, front, eaveY: spec.eaveY + dy, ...(spec.ridgeY !== undefined ? { ridgeY: spec.ridgeY + dy } : {}), ...(spec.shedPitchDeg !== undefined ? { shedPitchDeg: Math.min(spec.shedPitchDeg, is.pitchDeg - 1) } : {}) }
    const laid = layDormer(out, d, next, spec)
    if ('refusal' in laid) return { refusal: { code: 'ROOF_WOULD_BREAK', target: d.id } }
    out = laid.model
  }
  return { model: out }
}

