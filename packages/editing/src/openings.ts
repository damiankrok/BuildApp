/** Openings and what fills them: windows, doors, gates and plain passages; one sheet for the hole and its unit. */
import { applyCommand } from '@buildapp/commands'
import { nominalExtent, openingHeadAt, openingHeadRange, openingLeaves, physicalCore, resolveWallTopology, type CanonicalBuildingModel, type Door, type Opening, type SashOperation, type Wall, type Window } from '@buildapp/model'
import { checked, lowestTop, reach, wallTops } from './check.js'
import type { Addition, EditResult, KindEditor, Values } from './editor.js'
import { freshId } from './ids.js'
import { lookIn, materialOf, materialWith } from './look.js'
import { alongOf, dotOf, lineOfWall, outOf, parallel2, pointAt, tidy } from './plan.js'
import type { EditGuide, EditHandle, EditNotice, EditParam, Vec3 } from './protocol.js'
import { drawnTo, guided, guidesFor } from './snapping.js'
import { lengthOf, refusal } from './wall-push.js'
import { asksShape, readyShape, reshaped, SHAPES, shapedAs, shapeOf, shapeWays, type ShapeRoom } from './window-shape.js'

const STEP_M = 0.05
/** What stays of the wall beside, between and over openings. */
const MARGIN_M = 0.05
const NARROWEST_M = 0.4
/** How far off its wall's plane something of the house still counts as on the same side of it. */
const IN_LINE_M = 1.5
const LOWEST_M = 0.4
const NARROWEST_PANE_M = 0.35
const FRAME_COLOUR = '#3b3f45'

type Fill = { window?: Window; door?: Door }
type Hit = { o: Opening; wall: Wall } & Fill

function hitOf(model: CanonicalBuildingModel, id: string): Hit | null {
  const byFill = model.windows.find((w) => w.id === id)?.openingId ?? model.doors.find((d) => d.id === id)?.openingId
  const o = model.openings.find((x) => x.id === (byFill ?? id))
  const wall = o && model.walls.find((w) => w.id === o.wallId)
  if (!o || !wall) return null
  const window = model.windows.find((w) => w.openingId === o.id)
  const door = model.doors.find((d) => d.openingId === o.id)
  return { o, wall, ...(window ? { window } : {}), ...(door ? { door } : {}) }
}

// --- the room there is ------------------------------------------------------------------------------------------------

/** The underside of the floor over a storey, above that storey's floor; null under a roof. */
function ceilingOf(model: CanonicalBuildingModel, levelId: string): number | null {
  const level = model.levels.find((l) => l.id === levelId)
  const next = level && model.levels.filter((l) => l.elevation > level.elevation + 0.5).sort((a, b) => a.elevation - b.elevation)[0]
  if (!level || !next) return null
  const slabs = model.slabs.filter((s) => s.levelId === next.id)
  return next.elevation - level.elevation - Math.max(0, ...slabs.map((s) => s.thickness - s.topOffset))
}

type Room = {
  /** How far to each side the hole could go with its sill and head as they are, along its own wall. */
  left: number
  right: number
  /** The highest its head may stand over its span. */
  top: number
  /** The lowest its sill may stand, and what it stands over. */
  bottom: number
}

/** What is free round a hole of this place and size: walls' ends, other openings, floors, slopes; in every leaf it cuts. */
function roomFor(model: CanonicalBuildingModel, o: Opening, raked = false): Room {
  const extents = resolveWallTopology(model).extents
  const own = model.walls.find((w) => w.id === o.wallId) as Wall
  const u = lineOfWall(own).u
  const span = openingHeadRange(o)
  let left = Infinity
  let right = Infinity
  let top = Infinity
  let bottom = 0
  const leaves = openingLeaves(o)
  const tops = wallTops(model, new Set(leaves.map((l) => l.wallId)))
  for (const leaf of leaves) {
    const w = model.walls.find((x) => x.id === leaf.wallId) as Wall
    const same = dotOf(lineOfWall(w).u, u) > 0
    const core = physicalCore(extents.get(w.id) ?? nominalExtent(w))
    const a0 = leaf.offset
    const a1 = leaf.offset + o.width
    let lo = core.a0 + MARGIN_M
    let hi = core.a1 - MARGIN_M
    for (const x of model.openings) {
      if (x.id === o.id) continue
      for (const l of openingLeaves(x)) {
        if (l.wallId !== w.id) continue
        const r = openingHeadRange(x)
        const b0 = l.offset
        const b1 = l.offset + x.width
        if (x.sill < span.max - 1e-6 && r.max > o.sill + 1e-6) {
          if (b1 <= a0 + 1e-6) lo = Math.max(lo, b1 + MARGIN_M)
          else if (b0 >= a1 - 1e-6) hi = Math.min(hi, b0 - MARGIN_M)
        } else if (b0 < a1 - 1e-6 && b1 > a0 + 1e-6) {
          if (x.sill >= span.max - 1e-6) top = Math.min(top, x.sill - MARGIN_M)
          else bottom = Math.max(bottom, r.max + MARGIN_M)
        }
      }
    }
    // a wall that ends on this one
    const line = lineOfWall(w)
    for (const x of model.walls) {
      if (x.id === w.id || x.levelId !== w.levelId) continue
      const k = lineOfWall(x)
      if (Math.abs(dotOf(k.u, line.u)) > 1e-6) continue
      for (const p of [x.start, x.end]) {
        const s = outOf(line, p)
        if (s > 0.05 || s < -w.thickness - 0.05) continue
        const t = alongOf(line, p)
        const q = t - x.thickness * dotOf(k.n, line.u)
        if (Math.max(t, q) <= a0 + 0.02) lo = Math.max(lo, Math.min(a0, Math.max(t, q)))
        else if (Math.min(t, q) >= a1 - 0.02) hi = Math.min(hi, Math.max(a1, Math.min(t, q)))
      }
    }
    // where the head would meet a slope
    const t = tops.get(w.id)
    if (t) {
      top = Math.min(top, w.height - MARGIN_M)
      if (w.topProfile && w.topProfile.kind !== 'FLAT') {
        if (!raked) {
          top = Math.min(top, lowestTop(t, w.thickness, a0, a1) - MARGIN_M)
          for (let k = a0; k > lo; k -= 0.02) {
            if (lowestTop(t, w.thickness, k, a0) - MARGIN_M < span.max - 1e-6) {
              lo = Math.min(a0, k + 0.02)
              break
            }
          }
          for (let k = a1; k < hi; k += 0.02) {
            if (lowestTop(t, w.thickness, a1, k) - MARGIN_M < span.max - 1e-6) {
              hi = Math.max(a1, k - 0.02)
              break
            }
          }
        }
      }
    }
    const before = Math.max(0, a0 - lo)
    const after = Math.max(0, hi - a1)
    left = Math.min(left, same ? before : after)
    right = Math.min(right, same ? after : before)
  }
  const ceiling = own.kind === 'EXTERIOR' || !own.topProfile ? ceilingOf(model, own.levelId) : null
  if (ceiling !== null) top = Math.min(top, ceiling - own.baseOffset - 0.02)
  return { left: down(left), right: down(right), top: Math.max(down(top), span.max), bottom: Math.min(up(bottom), o.sill) }
}

const down = (v: number): number => Math.floor(v * 1000 + 1e-6) / 1000
const up = (v: number): number => Math.ceil(v * 1000 - 1e-6) / 1000
const mm = (v: number): number => Math.round(v * 1000) / 1000

/** Whether the owner may give it corners of its own: glazing in one wall, on its own. */
const takesShape = (h: Hit): boolean => h.window !== undefined && h.o.kind === 'WINDOW' && !h.o.openEnd && (h.o.leaves?.length ?? 0) === 0 && ['WINDOW_FIXED', 'WINDOW_SASH'].includes(h.window.module?.type ?? 'WINDOW_FIXED')

/** What the corners of a window have for themselves. */
function shapeRoom(model: CanonicalBuildingModel, h: Hit): ShapeRoom {
  const r = roomFor(model, h.o, true)
  const sloped = h.wall.topProfile && h.wall.topProfile.kind !== 'FLAT' ? wallTops(model, new Set([h.wall.id])).get(h.wall.id) : undefined
  return { a0: h.o.offset - r.left, a1: h.o.offset + h.o.width + r.right, b0: r.bottom, b1: r.top, tops: sloped ? { top: sloped, wall: h.wall } : null, frame: h.window?.frameWidth ?? 0.07 }
}

// --- changing ---------------------------------------------------------------------------------------------------------

/** The hole with its near side moved by [by] along its own wall, in every leaf. */
function slid(model: CanonicalBuildingModel, o: Opening, by: number, width = o.width): Opening {
  const u = lineOfWall(model.walls.find((w) => w.id === o.wallId) as Wall).u
  const wider = width - o.width
  const leaves = o.leaves?.map((l) => {
    const w = model.walls.find((x) => x.id === l.wallId) as Wall
    // seen from the other side the near side is the far one
    return { ...l, offset: tidy(dotOf(lineOfWall(w).u, u) > 0 ? l.offset + by : l.offset - by - wider) }
  })
  return { ...o, offset: tidy(o.offset + by), width: tidy(width), ...(leaves ? { leaves } : {}) }
}

const withOpening = (model: CanonicalBuildingModel, o: Opening): CanonicalBuildingModel => ({ ...model, openings: model.openings.map((x) => (x.id === o.id ? o : x)) })
const withWindow = (model: CanonicalBuildingModel, w: Window): CanonicalBuildingModel => ({ ...model, windows: model.windows.map((x) => (x.id === w.id ? w : x)) })
const withDoor = (model: CanonicalBuildingModel, d: Door): CanonicalBuildingModel => ({ ...model, doors: model.doors.map((x) => (x.id === d.id ? d : x)) })

const panesOf = (w: Window): number => (w.mullions ? w.mullions.length + 1 : w.divisions)

function sashesFor(type: string, panes: number, operation: SashOperation, side: 'LEFT' | 'RIGHT' = 'LEFT'): NonNullable<Window['module']>['sashes'] {
  if (type === 'WINDOW_FIXED') return undefined
  if (type === 'SLIDING_HS') return Array.from({ length: panes }, (_, i) => ({ operation: (side === 'LEFT' ? i === 0 : i === panes - 1) ? ('SLIDING' as const) : ('FIXED' as const) }))
  const hinged = operation === 'TURN' || operation === 'TURN_TILT'
  return Array.from({ length: panes }, () => ({ operation, ...(hinged && panes === 1 ? { hinge: side } : {}) }))
}

/** The window as a unit of [type] with [panes] equal panes; transoms and uneven divisions belong to what it was before. */
function windowAs(w: Window, type: NonNullable<Window['module']>['type'], panes: number, operation: SashOperation, side?: 'LEFT' | 'RIGHT'): Window {
  const { mullions: _m, operations: _o, module: _u, ...rest } = w
  const sashes = sashesFor(type, panes, operation, side)
  return { ...rest, divisions: panes, module: { type, ...(sashes ? { sashes } : {}) } }
}

const operationOf = (w: Window): SashOperation | null => {
  const all = w.module?.sashes?.map((s) => s.operation).filter((x) => x !== 'FIXED')
  if (!all || all.length === 0) return 'FIXED'
  return all.every((x) => x === all[0]) ? (all[0] as SashOperation) : null
}
const defaultOperation = (type: string): SashOperation => (type === 'BALCONY_DOOR' ? 'TURN' : type === 'WINDOW_SASH' ? 'TURN_TILT' : 'FIXED')

const sideOf = (h: Fill): 'LEFT' | 'RIGHT' | null => {
  const s = h.window?.module?.sashes
  if (h.window) {
    if (!s) return null
    if (h.window.module?.type === 'SLIDING_HS') return s[0].operation === 'SLIDING' ? 'LEFT' : 'RIGHT'
    return s.length === 1 && s[0].operation !== 'TILT' && s[0].operation !== 'FIXED' ? (s[0].hinge ?? 'LEFT') : null
  }
  if (!h.door || h.door.module?.type === 'GARAGE_SECTIONAL') return null
  const leaf = h.door.assembly?.panels.find((p) => p.kind === 'LEAF')
  return h.door.assembly ? (leaf?.kind === 'LEAF' ? leaf.hinge : null) : h.door.hingeSide
}

const DOOR_MODULES = ['ENTRANCE_DOOR', 'GARAGE_SECTIONAL', 'INTERIOR_DOOR'] as const
const modulesOn = (wall: Wall, h: Fill): string[] => {
  if (wall.kind === 'INTERIOR') return ['INTERIOR_DOOR']
  const out = ['WINDOW_FIXED', 'WINDOW_SASH', 'BALCONY_DOOR', 'SLIDING_HS', 'ENTRANCE_DOOR', 'GARAGE_SECTIONAL']
  const own = h.window?.module?.type ?? h.door?.module?.type
  return own && !out.includes(own) ? [...out, own] : out
}

/** Sizes a unit starts with when nothing says otherwise. */
const SIZES: Record<string, { width: number; height: number }> = {
  WINDOW: { width: 1.2, height: 1.4 },
  BALCONY_DOOR: { width: 1, height: 2.2 },
  DOOR_OUT: { width: 1, height: 2.1 },
  DOOR_IN: { width: 0.9, height: 2.05 },
  GARAGE_DOOR: { width: 2.5, height: 2.2 },
  PASSAGE: { width: 1, height: 2.1 },
}

/** A new unit in the opening, made as the house's others are. */
function unitFor(model: CanonicalBuildingModel, o: Opening, wall: Wall, type: string): { model: CanonicalBuildingModel; id: string } {
  const like = (list: readonly { frameWidth: number; frameDepth: number; frameInset: number; materialId?: string; frameMaterialId?: string; module?: { type: string } }[], fallback: { frameWidth: number; frameDepth: number; frameInset: number }) => {
    const same = list.find((x) => x.module?.type === type) ?? list[0]
    const f = same ? { frameWidth: same.frameWidth, frameDepth: same.frameDepth, frameInset: same.frameInset } : fallback
    const inset = Math.max(0.01, Math.min(f.frameInset, wall.thickness - f.frameDepth - 0.01))
    return { frameWidth: f.frameWidth, frameDepth: tidy(Math.min(f.frameDepth, wall.thickness - inset - 0.01)), frameInset: tidy(inset), ...(same?.materialId ? { materialId: same.materialId } : {}), ...(same?.frameMaterialId ? { frameMaterialId: same.frameMaterialId } : {}) }
  }
  if ((DOOR_MODULES as readonly string[]).includes(type)) {
    const id = freshId(model, 'door')
    const garage = type === 'GARAGE_SECTIONAL'
    const outside = wall.kind === 'EXTERIOR'
    const others = model.doors.filter((d) => d.module?.type === type)
    const door: Door = {
      id,
      openingId: o.id,
      hingeSide: 'LEFT',
      swing: 'IN',
      openAngle: 0,
      leafThickness: garage ? 0.05 : 0.045,
      ...like(others.length > 0 ? others : [], outside ? { frameWidth: 0.06, frameDepth: 0.12, frameInset: 0.1 } : { frameWidth: 0.06, frameDepth: Math.min(0.1, wall.thickness * 0.6), frameInset: 0.01 }),
      ...(garage ? { assembly: { panels: [{ kind: 'PANEL' as const, fraction: 1 }], mullionWidth: 0.05 }, usage: 'GARAGE' as const } : { usage: outside ? ('ENTRANCE' as const) : ('INTERIOR' as const) }),
      module: { type: type as 'ENTRANCE_DOOR' },
    }
    return { model: { ...model, doors: [...model.doors, door] }, id }
  }
  const id = freshId(model, 'window')
  const panes = type === 'SLIDING_HS' ? 2 : Math.max(1, Math.round(o.width / (type === 'WINDOW_FIXED' ? 2.4 : 1.1)))
  const glass = model.windows.find((w) => w.materialId)?.materialId
  const base: Window = {
    id,
    openingId: o.id,
    ...like(model.windows, { frameWidth: 0.07, frameDepth: 0.08, frameInset: 0.12 }),
    ...(glass ? { materialId: glass } : {}),
    glassThickness: model.windows[0]?.glassThickness ?? 0.024,
    divisions: panes,
  }
  return { model: { ...model, windows: [...model.windows, windowAs(base, type as 'WINDOW_SASH', panes, defaultOperation(type))] }, id }
}

/** What a head that follows the roof keeps under it. */
const UNDER_ROOF_M = 0.25

/** The underside of the roof at both ends of the opening, above its wall's foot; null where it is level or breaks over it. */
function roofOver(model: CanonicalBuildingModel, o: Opening): { near: number; far: number } | null {
  const w = model.walls.find((x) => x.id === o.wallId) as Wall
  if (!w.topProfile || w.topProfile.kind === 'FLAT' || (o.leaves?.length ?? 0) > 0) return null
  const t = wallTops(model, new Set([w.id])).get(w.id)
  if (!t) return null
  const under = (u: number): number => Math.min(t.top(u, 0), t.top(u, w.thickness))
  const a = under(o.offset)
  const b = under(o.offset + o.width)
  if (Math.abs(a - b) < 0.05) return null
  // one slope over the whole of it: a head is a straight line
  if (t.breaks.some((x) => x > o.offset + 0.01 && x < o.offset + o.width - 0.01 && Math.abs(under(x) - (a + ((x - o.offset) / o.width) * (b - a))) > 0.02)) return null
  return { near: a, far: b }
}

/** How much higher the far end of a raked head stands once it is drawn: as the roof over it lies now, else as it was. */
function headRise(model: CanonicalBuildingModel, o: Opening): number {
  if (o.head?.kind !== 'RAKED') return 0
  const roof = roofOver(model, o)
  return roof ? roof.far - roof.near : o.head.heightFar - o.height
}

/** The head of the opening following the roof over it, as far under it as the wall needs. */
function rakedHead(model: CanonicalBuildingModel, o: Opening): Opening | null {
  const roof = roofOver(model, o)
  if (!roof) return null
  const near = tidy(roof.near - UNDER_ROOF_M - o.sill)
  const far = tidy(roof.far - UNDER_ROOF_M - o.sill)
  return near < 0.3 || far < 0.3 ? null : { ...o, height: near, head: { kind: 'RAKED', heightFar: far } }
}

function setOpening(model: CanonicalBuildingModel, id: string, values: Values): EditResult {
  let h = hitOf(model, id)
  if (!h) return refusal('UNKNOWN_TARGET', id)
  let m = model
  let select: string | undefined
  const number = (key: string): number | undefined | 'BAD' => (key in values ? (typeof values[key] === 'number' ? (values[key] as number) : 'BAD') : undefined)

  // the unit first: some want their sill on the floor
  if ('module' in values) {
    const type = values.module as string
    if (!modulesOn(h.wall, h).includes(type)) return refusal('OUT_OF_RANGE', id)
    const isDoor = (DOOR_MODULES as readonly string[]).includes(type)
    if (h.o.outline && type !== 'WINDOW_FIXED' && type !== 'WINDOW_SASH') {
      // a door leaf has square corners
      m = withOpening(m, shapedAs(h.o, readyShape(h.o, 'RECTANGLE') ?? []))
      h = hitOf(m, h.o.id) as Hit
    }
    let o = h.o
    if (type !== 'WINDOW_FIXED' && type !== 'WINDOW_SASH' && o.sill > 0.2) {
      const head = o.sill + o.height
      o = { ...o, sill: 0, height: tidy(head), ...(o.head?.kind === 'RAKED' ? { head: { kind: 'RAKED' as const, heightFar: tidy(o.head.heightFar + o.sill) } } : {}) }
    }
    if (isDoor && o.head?.kind === 'RAKED') {
      const { head, ...level } = o
      void head
      o = { ...level, height: Math.min(o.height, o.head.heightFar) }
    }
    if (h.window && !isDoor) {
      const panes = type === 'SLIDING_HS' ? Math.max(2, panesOf(h.window)) : panesOf(h.window)
      m = withWindow(withOpening(m, o), windowAs(h.window, type as 'WINDOW_SASH', panes, h.window.module?.type === type ? (operationOf(h.window) ?? defaultOperation(type)) : defaultOperation(type), sideOf(h) ?? 'LEFT'))
    } else if (h.door && isDoor && h.door.module?.type !== 'BALCONY_DOOR' && (type === 'GARAGE_SECTIONAL') === (h.door.module?.type === 'GARAGE_SECTIONAL')) {
      m = withDoor(withOpening(m, o), { ...h.door, module: { type: type as 'ENTRANCE_DOOR' } })
    } else if (h.door && type === 'BALCONY_DOOR' && h.door.module?.type === 'BALCONY_DOOR') {
      m = withOpening(m, o)
    } else {
      const old = h.window ?? h.door
      m = { ...m, openings: m.openings.map((x) => (x.id === o.id ? { ...o, kind: isDoor ? 'DOOR' : 'WINDOW' } : x)), windows: m.windows.filter((x) => x.openingId !== o.id), doors: m.doors.filter((x) => x.openingId !== o.id) }
      const made = unitFor(m, o, h.wall, type)
      m = old ? renamed(made.model, old.id, made.id) : made.model
      select = made.id
    }
    h = hitOf(m, h.o.id) as Hit
  }

  if ('panes' in values || 'operation' in values || 'openSide' in values) {
    const side = values.openSide
    if (side !== undefined && side !== 'LEFT' && side !== 'RIGHT') return refusal('OUT_OF_RANGE', id)
    if (h.window) {
      const type = h.window.module?.type ?? 'WINDOW_FIXED'
      const panes = number('panes')
      const n = panes ?? panesOf(h.window)
      if (panes === 'BAD' || n === 'BAD' || !Number.isInteger(n) || n < 1 || n > 12 || (type === 'SLIDING_HS' && n < 2)) return refusal('OUT_OF_RANGE', id)
      const op = 'operation' in values ? (values.operation as SashOperation) : (operationOf(h.window) ?? defaultOperation(type))
      if (!['FIXED', 'TURN', 'TILT', 'TURN_TILT', 'SLIDING'].includes(op)) return refusal('OUT_OF_RANGE', id)
      const reaches = h.o.sill < 0.2
      const as = type === 'SLIDING_HS' ? (op === 'SLIDING' ? type : 'BALCONY_DOOR') : op === 'FIXED' ? 'WINDOW_FIXED' : op === 'SLIDING' ? (n > 1 ? 'SLIDING_HS' : type) : type === 'WINDOW_FIXED' ? (reaches ? 'BALCONY_DOOR' : 'WINDOW_SASH') : type
      const same = n === panesOf(h.window) && as === type && !('operation' in values)
      // turning a unit round keeps its transoms and its division
      m = withWindow(m, same && h.window.module ? { ...h.window, module: { ...h.window.module, sashes: sashesFor(type, n, op, (side as 'LEFT') ?? sideOf(h) ?? 'LEFT') } } : windowAs(h.window, as as 'WINDOW_SASH', n, op, (side as 'LEFT') ?? sideOf(h) ?? 'LEFT'))
    } else if (h.door && side) {
      const a = h.door.assembly
      m = withDoor(m, { ...h.door, hingeSide: side, ...(a ? { assembly: { ...a, panels: a.panels.map((p) => (p.kind === 'LEAF' ? { ...p, hinge: side } : p)) } } : {}) })
    } else return refusal('NOT_EDITABLE', id)
    h = hitOf(m, h.o.id) as Hit
  }

  const taped = ['distanceStart', 'distanceEnd', 'distanceOpening'].filter((k) => k in values)
  if (taped.length > 0) {
    if (taped.some((k) => typeof values[k] !== 'number')) return refusal('OUT_OF_RANGE', id)
    const t = tapesOf(m, h)
    const wide = typeof values.width === 'number' ? values.width : h.o.width
    const from = typeof values.distanceStart === 'number' ? t.a0 + values.distanceStart : undefined
    const until = typeof values.distanceEnd === 'number' ? t.a1 - values.distanceEnd : undefined
    // both ends given say how wide it is
    if (from !== undefined && until !== undefined) values = { ...values, offset: tidy(from), width: tidy(until - from) }
    else if (from !== undefined || until !== undefined) values = { ...values, offset: tidy(from ?? until! - wide) }
    else {
      const d = values.distanceOpening as number
      if (!t.beside) return refusal('OUT_OF_RANGE', id)
      values = { ...values, offset: tidy(t.beside.after ? t.beside.at + d : t.beside.at - d - wide) }
    }
  }

  const moved = shifted(h.o, number('slide'), number('across'))
  if (moved === 'BAD') return refusal('OUT_OF_RANGE', id)
  if (moved) {
    if (h.o.openEnd) return refusal('UNSUPPORTED_SHAPE', id)
    if (moved.sill < 0 || h.o.offset + moved.by < 0) return refusal('NO_ROOM', id)
    m = withOpening(m, { ...slid(m, h.o, moved.by), sill: moved.sill })
    h = hitOf(m, h.o.id) as Hit
  }

  let [offset, width, height, sill, near, far, foot] = ['offset', 'width', 'height', 'sill', 'offsetStart', 'offsetEnd', 'offsetBottom'].map(number)
  if (offset === 'BAD' || width === 'BAD' || height === 'BAD' || sill === 'BAD' || near === 'BAD' || far === 'BAD' || foot === 'BAD') return refusal('OUT_OF_RANGE', id)
  if (foot !== undefined) {
    // the lower edge alone: the head stays where it is
    const o = h.o
    if (o.sill - foot < 0) return refusal('OUT_OF_RANGE', id, 0)
    if (foot < 0 && Math.min(o.height, o.head?.kind === 'RAKED' ? o.head.heightFar : o.height) + foot < 0.2) return refusal('TOO_SMALL', id, LOWEST_M)
    const next: Opening = { ...o, sill: tidy(o.sill - foot), height: tidy(o.height + foot), ...(o.head?.kind === 'RAKED' ? { head: { kind: 'RAKED', heightFar: tidy(o.head.heightFar + foot) } } : {}) }
    m = fitted(withOpening(m, next), next)
    h = hitOf(m, o.id) as Hit
  }
  if (near !== undefined || far !== undefined) {
    // a side moved by so much, the other where it is
    offset = tidy((offset ?? h.o.offset) - (near ?? 0))
    width = tidy((width ?? h.o.width) + (near ?? 0) + (far ?? 0))
  }
  if (offset !== undefined || width !== undefined || height !== undefined || sill !== undefined) {
    let o = h.o
    if (o.openEnd && (offset !== undefined || width !== undefined)) return refusal('UNSUPPORTED_SHAPE', id)
    if (width !== undefined && width < NARROWEST_M - 1e-9 && width < o.width) return refusal('TOO_SMALL', id, NARROWEST_M)
    if (height !== undefined && height < LOWEST_M - 1e-9 && height < o.height) return refusal('TOO_SMALL', id, LOWEST_M)
    // the width alone grows to both sides; with a place given, from there
    const next = width ?? o.width
    const by = offset !== undefined ? offset - o.offset : -(next - o.width) / 2
    if (o.offset + by < 0) return refusal('NO_ROOM', id)
    const slope = o.head?.kind === 'RAKED' ? (o.head.heightFar - o.height) / o.width : 0
    const was = o
    o = slid(m, o, tidy(by), next)
    if (slope !== 0) {
      // the head stays on its line under the slope
      const near = tidy(was.height + slope * (o.offset - was.offset))
      const far = tidy(near + slope * o.width)
      if (near < 0.2 || far < 0.2) return refusal('TOO_SMALL', id)
      o = { ...o, height: near, head: { kind: 'RAKED', heightFar: far } }
    }
    if (sill !== undefined) {
      if (sill < 0) return refusal('OUT_OF_RANGE', id, 0)
      o = { ...o, sill: tidy(sill) }
    }
    if (height !== undefined) {
      // a head pulled up or down lies as the roof over it does now, whatever that was when the window was made
      const rise = headRise(m, o)
      o = { ...o, height: tidy(height), ...(o.head?.kind === 'RAKED' ? { head: { kind: 'RAKED' as const, heightFar: tidy(height + rise) } } : {}) }
    }
    if (o.head?.kind === 'RAKED' && o.head.heightFar < 0.2) return refusal('TOO_SMALL', id)
    m = fitted(withOpening(m, o), o)
  }

  if ('headShape' in values) {
    const o = (hitOf(m, h.o.id) as Hit).o
    if (values.headShape === 'FLAT') {
      if (o.head?.kind === 'RAKED') {
        const { head, ...level } = o
        void head
        m = withOpening(m, { ...level, height: Math.min(o.height, o.head.heightFar) })
      }
    } else if (values.headShape === 'RAKED') {
      if (h.door) return refusal('UNSUPPORTED_SHAPE', id)
      const raked = o.head?.kind === 'RAKED' ? o : rakedHead(m, o)
      if (!raked) return refusal('UNSUPPORTED_SHAPE', id)
      m = withOpening(m, raked)
    } else return refusal('OUT_OF_RANGE', id)
  }

  if ('windowShape' in values || asksShape(values)) {
    const now = hitOf(m, h.o.id) as Hit
    if (!takesShape(now)) return refusal('UNSUPPORTED_SHAPE', id)
    if ('windowShape' in values && values.windowShape !== 'FREE') {
      const ring = readyShape(now.o, String(values.windowShape))
      if (!ring) return refusal('OUT_OF_RANGE', id)
      m = withOpening(m, shapedAs(now.o, ring))
    }
    if (asksShape(values)) {
      const from = hitOf(m, h.o.id) as Hit
      const next = reshaped(from.o, values, shapeRoom(m, from))
      if (!next) return refusal('OUT_OF_RANGE', id)
      m = fitted(withOpening(m, next), next)
    }
  }

  const frame = lookIn({ ...('frameColour' in values ? { colour: values.frameColour } : {}) })
  if (frame === 'BAD') return refusal('OUT_OF_RANGE', id)
  if (frame) {
    const now = hitOf(m, h.o.id) as Hit
    const unit = now.window ?? now.door
    if (!unit) return refusal('NOT_EDITABLE', id)
    const made = materialWith(m, unit.frameMaterialId, { ...frame, finish: 'METAL' })
    m = now.window ? withWindow(made.model, { ...now.window, frameMaterialId: made.id }) : withDoor(made.model, { ...(now.door as Door), frameMaterialId: made.id })
  }
  const leaf = lookIn({ ...('colour' in values ? { colour: values.colour } : {}) })
  if (leaf === 'BAD') return refusal('OUT_OF_RANGE', id)
  if (leaf) {
    const door = (hitOf(m, h.o.id) as Hit).door
    if (!door) return refusal('NOT_EDITABLE', id)
    const made = materialWith(m, door.materialId, leaf)
    m = withDoor(made.model, { ...door, materialId: made.id })
  }
  return { ok: true, model: m, ...(select ? { select } : {}) }
}

/** How far along the wall, and to which sill, an opening goes that is moved along its raked head ([slide]) and square to it ([across]) as it is. */
function shifted(o: Opening, slide: number | undefined | 'BAD', across: number | undefined | 'BAD'): { by: number; sill: number } | null | 'BAD' {
  if (slide === 'BAD' || across === 'BAD') return 'BAD'
  if (slide === undefined && across === undefined) return null
  const { cos, sin } = headSlope(o)
  return { by: tidy((slide ?? 0) * cos - (across ?? 0) * sin), sill: tidy(o.sill + (slide ?? 0) * sin + (across ?? 0) * cos) }
}

/** The way the head runs, along the wall and up. */
function headSlope(o: Opening): { cos: number; sin: number } {
  const rise = o.head?.kind === 'RAKED' ? o.head.heightFar - o.height : 0
  const long = Math.hypot(o.width, rise)
  return { cos: o.width / long, sin: rise / long }
}

/** The unit in a hole of another size: its panes and transoms still make sense. */
function fitted(model: CanonicalBuildingModel, o: Opening): CanonicalBuildingModel {
  const w = model.windows.find((x) => x.openingId === o.id)
  if (!w) return model
  const panes = panesOf(w)
  const least = panes * NARROWEST_PANE_M * 0.8
  if (o.width < least) return withWindow(model, windowAs(w, w.module?.type === 'SLIDING_HS' ? 'BALCONY_DOOR' : (w.module?.type ?? 'WINDOW_FIXED'), Math.max(1, Math.floor(o.width / NARROWEST_PANE_M)), operationOf(w) === 'SLIDING' ? 'TURN' : (operationOf(w) ?? 'TURN_TILT')))
  const low = Math.min(o.height, o.head?.kind === 'RAKED' ? o.head.heightFar : o.height)
  const kept = w.module?.transoms?.filter((t) => t.height < Math.max(o.height, o.head?.kind === 'RAKED' ? o.head.heightFar : 0) - 0.2 && t.height < low + 3)
  if (w.module?.transoms && kept && kept.length !== w.module.transoms.length) {
    const { transoms: _, ...rest } = w.module
    return withWindow(model, { ...w, module: { ...rest, ...(kept.length > 0 ? { transoms: kept } : {}) } })
  }
  return model
}

/** Everything that named one object names another. */
function renamed(model: CanonicalBuildingModel, from: string, to: string): CanonicalBuildingModel {
  const swap = (x: string): string => (x === from ? to : x)
  return {
    ...model,
    relationships: model.relationships.map((r) => (r.from === from || r.to === from ? { ...r, from: swap(r.from), to: swap(r.to) } : r)),
    constraints: model.constraints.map((c) => (c.targetIds.includes(from) ? { ...c, targetIds: c.targetIds.map(swap) } : c)),
    assemblies: model.assemblies.map((a) => (a.kind === 'ENTRANCE' && a.doorId === from ? { ...a, doorId: to } : a.kind === 'GARAGE' && a.doorIds.includes(from) ? { ...a, doorIds: a.doorIds.map(swap) } : a)),
  }
}

// --- the sheet --------------------------------------------------------------------------------------------------------

const param = (key: string, group: EditParam['group'], value: number, min: number, max: number, step = 0.01, line?: [Vec3, Vec3]): EditParam => ({ key, group, type: 'LENGTH', value: mm(value), min: Math.min(up(min), mm(value)), max: Math.max(down(max), mm(value)), step, ...(line ? { line } : {}) })

type Beside = { /** The edge of the other opening towards this one, along this one's wall. */ at: number; /** This one stands after it. */ after: boolean; gap: number; o: Opening; lo: number; hi: number }

/** Openings on the same wall, or on one that goes on in its line, beside [o]: the nearest first. */
function neighboursOf(model: CanonicalBuildingModel, h: Hit): Beside[] {
  const head = openingHeadRange(h.o).max
  const out: Beside[] = []
  for (const x of model.openings) {
    if (x.id === h.o.id || x.sill > head - 0.02 || openingHeadRange(x).max < h.o.sill + 0.02) continue
    const leaf = openingLeaves(x).find((l) => l.wallId === h.wall.id)
    if (!leaf) continue
    const [lo, hi] = [leaf.offset, leaf.offset + x.width]
    if (hi <= h.o.offset + 1e-6) out.push({ at: hi, after: true, gap: h.o.offset - hi, o: x, lo, hi })
    else if (lo >= h.o.offset + h.o.width - 1e-6) out.push({ at: lo, after: false, gap: lo - h.o.offset - h.o.width, o: x, lo, hi })
  }
  return out.sort((a, b) => a.gap - b.gap)
}

/** What a tape along the wall is held to: outside its corners, inside the walls a partition stands between; and the opening beside. */
function tapesOf(model: CanonicalBuildingModel, h: Hit): { a0: number; a1: number; beside?: Beside } {
  const beside = neighboursOf(model, h)[0]
  const ends = h.wall.kind === 'EXTERIOR' ? { a0: 0, a1: lengthOf(h.wall) } : physicalCore(resolveWallTopology(model).extents.get(h.wall.id) ?? nominalExtent(h.wall))
  return { a0: ends.a0, a1: ends.a1, ...(beside ? { beside } : {}) }
}

export const OPENINGS: KindEditor = {
  takes: (model, id) => hitOf(model, id) !== null,

  sheet(model, id) {
    const h = hitOf(model, id)
    if (!h) return null
    const { o, wall } = h
    const level = model.levels.find((l) => l.id === wall.levelId)
    if (!level) return null
    const raked = o.head?.kind === 'RAKED'
    const bent = raked || o.outline !== undefined
    const holds = (values: Values): boolean => checked(model, setOpening(model, o.id, values)).ok
    let { left, right, top, bottom } = roomFor(model, o, bent)
    const step = 0.05
    // under a slope, and wherever the reckoning and the check differ, the check has the word
    const settle = (far: number, values: (v: number) => Values): number => {
      if (far < 1e-6 || holds(values(far))) return far
      return reach((v) => holds(values(v)), 0, far, step)
    }
    left = settle(left, (v) => ({ offset: mm(o.offset - v) }))
    right = settle(right, (v) => ({ offset: mm(o.offset + v) }))
    const both = settle(2 * Math.min(left, right), (v) => ({ width: mm(o.width + v) }))
    const wideLeft = settle(left, (v) => ({ offset: mm(o.offset - v), width: mm(o.width + v) }))
    const wideRight = settle(right, (v) => ({ offset: o.offset, width: mm(o.width + v) }))
    const span = openingHeadRange(o)
    const rise = bent ? settle(2.5, (v) => ({ height: mm(o.height + v) })) : settle(Math.max(0, down(top - span.max)), (v) => ({ height: mm(o.height + v) }))
    const isDoor = h.door !== undefined || (!h.window && !h.door)
    const lift = bent ? (isDoor ? 0 : settle(1.5, (v) => ({ sill: mm(o.sill + v) }))) : settle(Math.max(0, down(top - span.max)), (v) => ({ sill: mm(o.sill + v) }))
    const slope = headSlope(o)
    // what stands on the floor stays on it: along its slope only its head goes
    const stands = o.sill < 0.05
    const free = raked && !isDoor && !o.openEnd && !stands
    // along the head and square to it, the window as it is
    const go = (key: 'slide' | 'across', way: 1 | -1): number => (free ? settle(3, (v) => ({ [key]: mm(way * v) })) : 0)
    const lowest = Math.min(o.height, raked ? (o.head as { heightFar: number }).heightFar : o.height)
    const alone = !isDoor && !o.openEnd && ['WINDOW_FIXED', 'WINDOW_SASH'].includes(h.window?.module?.type ?? 'WINDOW_FIXED')
    const footDown = alone ? settle(Math.max(0, o.sill - bottom), (v) => ({ offsetBottom: mm(v) })) : 0
    const footUp = alone ? settle(Math.max(0, down(lowest - LOWEST_M)), (v) => ({ offsetBottom: mm(-v) })) : 0
    const [slideTo, slideBack, acrossTo, acrossBack] = [go('slide', 1), go('slide', -1), go('across', 1), go('across', -1)]
    const narrow = Math.min(o.width, NARROWEST_M)
    const low = Math.min(o.height, raked ? LOWEST_M + Math.max(0, -headRise(model, o)) : isDoor ? 1.8 : LOWEST_M)
    const type = h.window?.module?.type ?? h.door?.module?.type ?? null
    const unit = h.window ?? h.door

    const line = lineOfWall(wall)
    const y = level.elevation + wall.baseOffset
    const on = (t: number, b: number): Vec3 => {
      const p = pointAt(line, t, 0)
      return { x: tidy(p.x), y: tidy(y + b), z: tidy(p.z) }
    }
    const u: Vec3 = { x: line.u.x, y: 0, z: line.u.z }
    const headAt = (t: number): number => openingHeadAt(o, t)
    const mid = o.offset + o.width / 2
    const end = o.offset + o.width
    const half = (o.sill + headAt(mid)) / 2
    const tapes = tapesOf(model, h)
    const { beside: next } = tapes
    const params: EditParam[] = [
      param('width', 'SIZE', o.width, narrow, o.width + both, 0.01, [on(o.offset, o.sill), on(end, o.sill)]),
      param('height', 'SIZE', o.height, low, o.height + rise, 0.01, [on(o.offset, o.sill), on(o.offset, o.sill + o.height)]),
      param('sill', 'SIZE', o.sill, bottom, o.sill + lift, 0.01, o.sill > 0.02 ? [on(mid, 0), on(mid, o.sill)] : undefined),
      param('offset', 'PLACE', o.offset, o.offset - left, o.offset + right, STEP_M),
      ...(o.openEnd
        ? []
        : [
            param('offsetStart', 'PLACE', 0, narrow - o.width, wideLeft, STEP_M),
            param('offsetEnd', 'PLACE', 0, narrow - o.width, wideRight, STEP_M),
            ...(footDown + footUp > 0 ? [param('offsetBottom', 'PLACE', 0, -footUp, footDown, STEP_M)] : []),
            ...(slideTo + slideBack > 0 ? [param('slide', 'PLACE', 0, -slideBack, slideTo, STEP_M)] : []),
            ...(acrossTo + acrossBack > 0 ? [param('across', 'PLACE', 0, -acrossBack, acrossTo, STEP_M)] : []),
            param('distanceStart', 'PLACE', o.offset - tapes.a0, o.offset - left - tapes.a0, o.offset + right - tapes.a0, STEP_M, [on(tapes.a0, half), on(o.offset, half)]),
            param('distanceEnd', 'PLACE', tapes.a1 - end, tapes.a1 - end - right, tapes.a1 - end + left, STEP_M, [on(end, half), on(tapes.a1, half)]),
            ...(next ? [param('distanceOpening', 'PLACE', next.gap, next.gap - (next.after ? left : right), next.gap + (next.after ? right : left), STEP_M, next.after ? [on(next.at, half), on(o.offset, half)] : [on(end, half), on(next.at, half)])] : []),
          ]),
    ]
    if (takesShape(h)) {
      const shape = shapeOf(o)
      params.push({ key: 'windowShape', group: 'SHAPE', type: 'CHOICE', value: shape ?? 'FREE', options: [...SHAPES, ...(shape ? [] : ['FREE'])] })
    }
    if (!o.outline && wall.topProfile && wall.topProfile.kind !== 'FLAT' && !h.door && (raked || rakedHead(model, o))) params.push({ key: 'headShape', group: 'SHAPE', type: 'CHOICE', value: raked ? 'RAKED' : 'FLAT', options: ['FLAT', 'RAKED'] })
    if (unit) params.push({ key: 'module', group: 'MODULE', type: 'CHOICE', value: type, options: modulesOn(wall, h) })
    if (h.window) {
      const most = Math.max(panesOf(h.window), Math.min(6, Math.floor(o.width / NARROWEST_PANE_M)))
      params.push({ key: 'panes', group: 'MODULE', type: 'COUNT', value: panesOf(h.window), min: type === 'SLIDING_HS' ? 2 : 1, max: most, step: 1 })
      if (!o.outline) params.push({ key: 'operation', group: 'MODULE', type: 'CHOICE', value: operationOf(h.window), options: ['FIXED', 'TURN', 'TILT', 'TURN_TILT', ...(panesOf(h.window) > 1 ? ['SLIDING'] : [])] })
    }
    const side = o.outline ? null : sideOf(h)
    if (side) params.push({ key: 'openSide', group: 'MODULE', type: 'CHOICE', value: side, options: ['LEFT', 'RIGHT'] })
    if (unit) params.push({ key: 'frameColour', group: 'LOOK', type: 'COLOUR', value: materialOf(model, unit.frameMaterialId)?.color.toLowerCase() ?? FRAME_COLOUR })
    if (h.door && !h.door.assembly?.panels.some((p) => p.kind === 'LEAF' && p.glazing === 'FULL')) params.push({ key: 'colour', group: 'LOOK', type: 'COLOUR', value: materialOf(model, h.door.materialId)?.color.toLowerCase() ?? null })

    const vertical: Vec3 = { x: 0, y: 1, z: 0 }
    const back: Vec3 = { x: -u.x, y: 0, z: -u.z }
    const own = new Set([o.id, ...(unit ? [unit.id] : [])])
    const about = { skip: own, levelId: wall.levelId, inside: wall.kind === 'INTERIOR' }
    const plane = { at: on(0, 0), n: { x: line.n.x, y: 0, z: line.n.z }, within: IN_LINE_M }
    const axisOf = (p: string, axis: Vec3, value: number, min: number, max: number, points: Pick<Parameters<typeof guidesFor>[1], 'edges' | 'middle' | 'plane' | 'extra'>): EditHandle['axes'][number] => {
      const range = { min: up(min), max: down(max) }
      return { param: p, axis, perMetre: 1, ...range, step: STEP_M, ...guided(guidesFor(model, { ...about, axis, value, ...range, ...points })) }
    }
    const alike = others(model, wall, o.id)
    // a side moved until the unit is as wide as another one, or stands evenly about the middle of the wall
    const sized = alike.filter((x) => x.kind === o.kind).map((x): EditGuide => ({ value: mm(x.width - o.width), code: 'SAME_SIZE', target: x.id }))
    const evenly = (side: 'START' | 'END'): EditGuide => {
      const other = lengthOf(wall) - (side === 'START' ? end : o.offset)
      return { value: mm(side === 'START' ? o.offset - other : other - end), code: 'SYMMETRIC', target: wall.id, line: [on(lengthOf(wall) / 2, 0), on(lengthOf(wall) / 2, headAt(mid) + 0.3)] }
    }
    const headLine = headAt(mid)
    // the window's own slope: along its head and square to it
    const along: Vec3 = { x: tidy(u.x * slope.cos), y: tidy(slope.sin), z: tidy(u.z * slope.cos) }
    const square: Vec3 = { x: tidy(-u.x * slope.sin), y: tidy(slope.cos), z: tidy(-u.z * slope.sin) }
    const plain = (p: string, axis: Vec3, value: number, min: number, max: number, perMetre = 1): EditHandle['axes'][number] => ({ param: p, axis, perMetre, min: up(min), max: down(max), step: STEP_M })
    const ways = !raked || isDoor || o.openEnd
      ? []
      : stands
        ? [plain('offset', along, o.offset, o.offset - left, o.offset + right, slope.cos), plain('height', square, o.height, low, o.height + rise, 1 / slope.cos)]
        : [plain('slide', along, 0, -slideBack, slideTo), plain('across', square, 0, -acrossBack, acrossTo)]
    const own2 = ways.length > 0 && ways.every((a) => a.max - a.min > 1e-6)
    const world = own2 ? { frame: 'WORLD' as const } : {}
    const roof = raked ? roofOver(model, o) : null
    const underRoof: EditGuide[] = roof ? [{ value: mm(roof.near - UNDER_ROOF_M - o.sill), code: 'ROOF_EDGE', line: [on(o.offset, roof.near - UNDER_ROOF_M), on(end, roof.far - UNDER_ROOF_M)] }] : []
    const handles: EditHandle[] = [
      ...(own2
        ? [
            { key: 'move-local', shape: 'MOVE' as const, frame: 'LOCAL' as const, at: on(mid, (o.sill + headAt(mid)) / 2), axes: ways },
            { key: 'top-local', shape: 'TOP' as const, frame: 'LOCAL' as const, at: on(mid, headAt(mid)), axes: [{ ...plain('height', square, o.height, low, o.height + rise, 1 / slope.cos), ...guided(underRoof.filter((g) => g.value > low && g.value < o.height + rise)) }] },
          ]
        : []),
      ...(footDown + footUp > 0 ? [{ key: 'bottom', shape: 'SIDE' as const, at: on(mid, o.sill), axes: [axisOf('offsetBottom', { x: 0, y: -1, z: 0 }, 0, -footUp, footDown, { edges: [on(mid, o.sill)] })] }] : []),
      {
        key: 'move',
        shape: 'MOVE',
        ...world,
        at: on(mid, (o.sill + headAt(mid)) / 2),
        axes: [
          axisOf('offset', u, o.offset, o.offset - left, o.offset + right, { edges: [on(o.offset, half), on(end, half)], middle: on(mid, half), plane, extra: placesAlong(model, h, on) }),
          ...(bottom === 0 && lift < 0.05 && o.sill < 0.05 ? [] : [axisOf('sill', vertical, o.sill, bottom, o.sill + lift, { edges: [on(mid, o.sill), on(mid, headLine)] })]),
        ],
      },
      { key: 'start', shape: 'SIDE', at: on(o.offset, (o.sill + headAt(o.offset)) / 2), axes: [axisOf('offsetStart', back, 0, narrow - o.width, wideLeft, { edges: [on(o.offset, half)], plane, extra: [evenly('START'), ...sized] })] },
      { key: 'end', shape: 'SIDE', at: on(end, (o.sill + headAt(end)) / 2), axes: [axisOf('offsetEnd', u, 0, narrow - o.width, wideRight, { edges: [on(end, half)], plane, extra: [evenly('END'), ...sized] })] },
      { key: 'top', shape: 'TOP', ...world, at: on(mid, headAt(mid)), axes: [axisOf('height', vertical, o.height, low, o.height + rise, { edges: raked ? [on(o.offset, o.sill + o.height)] : [on(mid, headLine)], extra: [...underRoof, ...alike.filter((x) => x.kind === o.kind).map((x) => ({ value: x.height, code: 'SAME_SIZE', target: x.id }))] })] },
    ]
    if (takesShape(h)) {
      const ways = shapeWays(o, shapeRoom(model, h))
      const ring = ways.corners.map((c) => c.at)
      for (const [i, c] of ways.corners.entries()) {
        const at = on(c.at.a, c.at.b)
        const rest = ring.filter((_, k) => k !== i)
        // over or beside another corner: an edge that stands plumb or lies level
        const inLine = (key: 'a' | 'b'): EditGuide[] => rest.map((p) => ({ value: mm(p[key] - c.at[key]), code: key === 'a' ? 'RIGHT_ANGLE' : 'SAME_HEIGHT', line: [on(p.a, p.b), key === 'a' ? on(p.a, c.at.b) : on(c.at.a, p.b)] }))
        const middle: EditGuide = { value: mm(mid - c.at.a), code: 'CENTRE', line: [on(mid, o.sill), on(mid, openingHeadRange(o).max)] }
        handles.push({
          key: `corner-${i + 1}`,
          shape: 'CORNER',
          at,
          axes: [
            axisOf(`corner${i + 1}Along`, u, 0, ...c.along, { edges: [at], plane, extra: [...inLine('a'), middle].filter((g) => Math.abs(g.value) > 1e-3) }),
            axisOf(`corner${i + 1}Up`, vertical, 0, ...c.up, { edges: [at], extra: inLine('b').filter((g) => Math.abs(g.value) > 1e-3) }),
          ],
        })
      }
      for (const [i, e] of ways.edges.entries()) handles.push({ key: `edge-${i + 1}`, shape: 'CORNER', at: on(e.at.a, e.at.b), axes: [plain(`edge${i + 1}`, { x: tidy(u.x * e.out.a), y: tidy(e.out.b), z: tidy(u.z * e.out.a) }, 0, ...e.way)] })
    }
    const beside = besidePlace(model, h)
    return {
      target: id,
      kind: h.window ? 'WINDOW' : h.door ? (type === 'GARAGE_SECTIONAL' ? 'GARAGE_DOOR' : 'DOOR') : o.kind === 'PASSAGE' ? 'PASSAGE' : 'OPENING',
      name: unit?.name ?? o.name ?? null,
      params,
      handles,
      actions: [...(beside !== null ? [{ code: 'DUPLICATE' } as const] : []), { code: 'REMOVE' } as const],
      additions: [],
    }
  },

  set: setOpening,

  remove(model, id) {
    const h = hitOf(model, id)
    if (!h) return refusal('UNKNOWN_TARGET', id)
    const r = applyCommand(model, { type: 'removeFeature', targetId: h.o.id, cascade: true })
    return r.ok ? { ok: true, model: r.model } : refusal('INVALID_MODEL', id)
  },

  duplicate(model, id, at) {
    const h = hitOf(model, id)
    if (!h) return refusal('UNKNOWN_TARGET', id)
    let offset = besidePlace(model, h)
    if (at) offset = placeNear(model, h.wall, { width: h.o.width, sill: h.o.sill, height: openingHeadRange(h.o).max - h.o.sill }, alongOf(lineOfWall(h.wall), at) - h.o.width / 2)
    if (offset === null) return refusal('NO_ROOM', id)
    const o: Opening = { ...slid(model, h.o, offset - h.o.offset), id: freshId(model, 'opening') }
    let m: CanonicalBuildingModel = { ...model, openings: [...model.openings, o] }
    let select = o.id
    if (h.window) {
      select = freshId(m, 'window')
      m = { ...m, windows: [...m.windows, { ...h.window, id: select, openingId: o.id }] }
    }
    if (h.door) {
      select = freshId(m, 'door')
      m = { ...m, doors: [...m.doors, { ...h.door, id: select, openingId: o.id }] }
    }
    return { ok: true, model: m, select }
  },
}

// --- places -----------------------------------------------------------------------------------------------------------

/** Free stretches of a wall for a hole between [sill] and [head]: from where to where its near side may stand. */
function freeSpans(model: CanonicalBuildingModel, wall: Wall, size: { width: number; sill: number; height: number }): Array<[number, number]> {
  const core = physicalCore(resolveWallTopology(model).extents.get(wall.id) ?? nominalExtent(wall))
  const taken: Array<[number, number]> = []
  for (const x of model.openings) {
    for (const l of openingLeaves(x)) {
      if (l.wallId !== wall.id) continue
      if (x.sill < size.sill + size.height && openingHeadRange(x).max > size.sill) taken.push([l.offset - MARGIN_M, l.offset + x.width + MARGIN_M])
    }
  }
  taken.sort((a, b) => a[0] - b[0])
  const out: Array<[number, number]> = []
  let at = core.a0 + MARGIN_M
  for (const [a, b] of [...taken, [core.a1 - MARGIN_M, Infinity] as [number, number]]) {
    if (a - at >= size.width - 1e-9) out.push([up(at), down(a - size.width)])
    at = Math.max(at, b)
  }
  return out.filter(([a, b]) => b >= a)
}

/** The free place nearest to [wish] for a hole of this size, or null. */
function placeNear(model: CanonicalBuildingModel, wall: Wall, size: { width: number; sill: number; height: number }, wish: number): number | null {
  let best: number | null = null
  for (const [a, b] of freeSpans(model, wall, size)) {
    const v = Math.min(b, Math.max(a, wish))
    if (best === null || Math.abs(v - wish) < Math.abs(best - wish)) best = v
  }
  return best === null ? null : mm(best)
}

/** Where a copy stands: beside it on the far side, else on the near one, a breath away. */
function besidePlace(model: CanonicalBuildingModel, h: Hit): number | null {
  const size = { width: h.o.width, sill: h.o.sill, height: openingHeadRange(h.o).max - h.o.sill }
  const spans = freeSpans(model, h.wall, size)
  const gap = 0.3
  const offers = [h.o.offset + h.o.width + gap, h.o.offset - h.o.width - gap]
  for (const v of [...offers, ...spans.flatMap(([a, b]) => (a > h.o.offset ? [a] : [b]))]) {
    if (!spans.some(([a, b]) => v >= a - 1e-9 && v <= b + 1e-9)) continue
    const trial: Opening = { ...slid(model, h.o, v - h.o.offset), id: 'trial' }
    if (checked(model, { ok: true, model: { ...model, openings: [...model.openings, trial] } }).ok) return mm(v)
  }
  return null
}

/** Places along its wall only an opening's own wall can tell: its middle, the middle between what stands on either side, the rhythm of the openings beside it, the mirror of another. */
function placesAlong(model: CanonicalBuildingModel, h: Hit, on: (t: number, b: number) => Vec3): EditGuide[] {
  const { o, wall } = h
  const L = lengthOf(wall)
  const w = o.width
  const half = o.sill + o.height / 2
  const upright = (t: number): [Vec3, Vec3] => [on(t, 0), on(t, o.sill + o.height + 0.3)]
  const out: EditGuide[] = [{ value: (L - w) / 2, code: 'CENTRE', target: wall.id, line: upright(L / 2) }]
  const beside = neighboursOf(model, h)
  const before = beside.filter((x) => x.after)
  const after = beside.filter((x) => !x.after)
  const level = (a: number, b: number): [Vec3, Vec3] => [on(a, half), on(b, half)]
  if (before[0] || after[0]) {
    const [lo, hi] = [before[0]?.at ?? 0, after[0]?.at ?? L]
    out.push({ value: (lo + hi - w) / 2, code: 'EQUAL_SPACING', target: (before[0] ?? after[0]).o.id, line: level(lo, hi) })
  }
  if (before[1]) out.push({ value: before[0].hi + (before[0].lo - before[1].hi), code: 'EQUAL_SPACING', target: before[0].o.id, line: level(before[1].hi, before[0].hi + (before[0].lo - before[1].hi)) })
  if (after[1]) out.push({ value: after[0].lo - (after[1].lo - after[0].hi) - w, code: 'EQUAL_SPACING', target: after[0].o.id, line: level(after[0].lo - (after[1].lo - after[0].hi), after[1].lo) })
  for (const x of beside) out.push({ value: L - (x.lo + x.hi) / 2 - w / 2, code: 'SYMMETRIC', target: x.o.id, line: upright(L / 2) })
  return out
}

const others = (model: CanonicalBuildingModel, wall: Wall, but?: string): Opening[] => {
  const walls = new Set(model.walls.filter((w) => w.levelId === wall.levelId && w.kind === wall.kind).map((w) => w.id))
  return model.openings.filter((o) => o.id !== but && walls.has(o.wallId))
}
/** The value most openings of the storey share, of those [take] reads. */
function common(list: readonly Opening[], take: (o: Opening) => number | null): number | null {
  const counts = new Map<number, number>()
  for (const o of list) {
    const v = take(o)
    if (v !== null) counts.set(Math.round(v * 100) / 100, (counts.get(Math.round(v * 100) / 100) ?? 0) + 1)
  }
  return [...counts].sort((a, b) => b[1] - a[1] || b[0] - a[0])[0]?.[0] ?? null
}

// --- adding -----------------------------------------------------------------------------------------------------------

/** The wall a finger means: the wall itself, the finish on it, or the wall of an opening it hit. */
export function hostWall(model: CanonicalBuildingModel, host: string | null): Wall | undefined {
  if (host === null) return undefined
  const direct = model.walls.find((w) => w.id === host)
  if (direct) return direct
  const region = model.surfaceRegions.find((r) => r.id === host)
  if (region) return model.walls.find((w) => w.id === region.hostId)
  return undefined
}

/** A second leaf back to back with the wall, or standing against its face: a hole goes through both. */
function leavesAt(model: CanonicalBuildingModel, wall: Wall, offset: number, width: number): { wallId: string; offset: number }[] {
  const line = lineOfWall(wall)
  const out: { wallId: string; offset: number }[] = []
  for (const w of model.walls) {
    if (w.id === wall.id || w.levelId !== wall.levelId || !parallel2(line, lineOfWall(w))) continue
    const l = lineOfWall(w)
    const s = outOf(line, w.start)
    const depth = dotOf(l.n, line.n) > 0 ? [s - w.thickness, s] : [s, s + w.thickness]
    if (Math.abs(depth[0]) > 0.03 && Math.abs(depth[1] + wall.thickness) > 0.03) continue
    const a = alongOf(l, pointAt(line, offset, 0))
    const b = alongOf(l, pointAt(line, offset + width, 0))
    const lo = Math.min(a, b)
    if (lo > 0.05 && lo + width < lengthOf(w) - 0.05) out.push({ wallId: w.id, offset: tidy(lo) })
  }
  return out
}

function addOpening(model: CanonicalBuildingModel, what: string, host: string | undefined, at: Vec3, values: Values = {}): EditResult {
  const wall = hostWall(model, host ?? null)
  const level = wall && model.levels.find((l) => l.id === wall.levelId)
  if (!wall || !level) return refusal('NOT_EDITABLE', host)
  const outside = wall.kind === 'EXTERIOR'
  const same = others(model, wall)
  const size = SIZES[what === 'DOOR' ? (outside ? 'DOOR_OUT' : 'DOOR_IN') : what]
  const head = common(same, (o) => (o.head?.kind === 'RAKED' || o.width > 4 ? null : o.sill + o.height))
  const windowSill = common(same, (o) => (o.kind === 'WINDOW' && o.sill > 0.3 ? o.sill : null))
  const free = lookedNumbers(values)
  const tops = wallTops(model, new Set([wall.id])).get(wall.id)
  const wish = alongOf(lineOfWall(wall), at)
  const height0 = at.y - level.elevation - wall.baseOffset
  // the head of the storey's openings, a sill as theirs; an attic wall or a wall above the storey's own floor by the finger
  const attic = what === 'WINDOW' && (height0 > level.height * 0.5 + 1.2 || (head !== null && height0 > head + 0.4))
  let sill = free.sill ?? (what === 'WINDOW' ? (attic ? Math.max(0, height0 - size.height / 2) : (windowSill ?? 0.85)) : 0)
  let height = free.height ?? (attic || head === null ? size.height : what === 'WINDOW' ? Math.max(LOWEST_M, head - sill) : what === 'BALCONY_DOOR' && head >= 1.9 ? head : size.height)
  let width = free.width ?? size.width
  const notices: EditNotice[] = []
  // under a slope or a low wall: as high as there is room
  const topAt = (offset: number): number => {
    const ceiling = ceilingOf(model, wall.levelId)
    const own = tops ? lowestTop(tops, wall.thickness, offset, offset + width) : wall.height
    return Math.min(own - MARGIN_M, ceiling === null ? Infinity : ceiling - wall.baseOffset - 0.02)
  }
  const core = physicalCore(resolveWallTopology(model).extents.get(wall.id) ?? nominalExtent(wall))
  const longest = core.a1 - core.a0 - 2 * MARGIN_M
  if (longest < NARROWEST_M) return refusal('NO_ROOM', wall.id)
  if (free.width === undefined) width = Math.min(width, down(longest))
  for (let round = 0; round < 12; round++) {
    let offset = placeNear(model, wall, { width, sill, height }, snappedPlace(model, wall, wish, { width, sill, height }))
    if (offset !== null) {
      const top = topAt(offset)
      if (sill + height > top + 1e-9) {
        const least = what === 'WINDOW' ? LOWEST_M : 1.9
        if (top - least >= sill) height = down(top - sill)
        else if (what === 'WINDOW' && top - LOWEST_M > 0.1) {
          height = Math.min(height, Math.max(LOWEST_M, down((top - 0.1) * 0.6)))
          sill = down(top - height)
        } else offset = null
      }
    }
    if (offset !== null && placeNear(model, wall, { width, sill, height }, offset) === offset) {
      const o: Opening = {
        id: freshId(model, 'opening'),
        wallId: wall.id,
        kind: what === 'WINDOW' || what === 'BALCONY_DOOR' ? 'WINDOW' : what === 'PASSAGE' ? 'PASSAGE' : 'DOOR',
        offset,
        sill: tidy(mm(sill)),
        width: mm(width),
        height: tidy(mm(height)),
      }
      const leaves = leavesAt(model, wall, o.offset, o.width)
      let m: CanonicalBuildingModel = { ...model, openings: [...model.openings, leaves.length > 0 ? { ...o, leaves } : o] }
      let select = o.id
      if (what !== 'PASSAGE') {
        const made = unitFor(m, o, wall, what === 'WINDOW' ? 'WINDOW_SASH' : what === 'BALCONY_DOOR' ? 'BALCONY_DOOR' : what === 'GARAGE_DOOR' ? 'GARAGE_SECTIONAL' : outside ? 'ENTRANCE_DOOR' : 'INTERIOR_DOOR')
        m = made.model
        select = made.id
      }
      const done = checked(model, { ok: true, model: m, select, notices: Math.abs(offset + width / 2 - wish) > 0.03 ? [{ code: 'SNAPPED' }, ...notices] : notices })
      if (done.ok) return done
    }
    // narrower, until nothing useful is left
    if (free.width !== undefined || width <= Math.max(NARROWEST_M, size.width * 0.5)) break
    width = mm(Math.max(NARROWEST_M, width - 0.1))
  }
  return refusal('NO_ROOM', wall.id)
}

const lookedNumbers = (values: Values): { width?: number; height?: number; sill?: number } => {
  const out: Record<string, number> = {}
  for (const k of ['width', 'height', 'sill']) if (typeof values[k] === 'number' && (values[k] as number) >= 0) out[k] = values[k] as number
  return out
}

/** The near side for a hole whose middle the finger pointed at: in line with something of the house that is close, else on 5 cm. */
function snappedPlace(model: CanonicalBuildingModel, wall: Wall, wish: number, size: { width: number; sill: number; height: number }): number {
  const level = model.levels.find((l) => l.id === wall.levelId)
  const line = lineOfWall(wall)
  const { width } = size
  const y = (level?.elevation ?? 0) + wall.baseOffset
  const on = (t: number, b: number): Vec3 => {
    const p = pointAt(line, t, 0)
    return { x: p.x, y: y + b, z: p.z }
  }
  const near = wish - width / 2
  const half = size.sill + size.height / 2
  const o: Opening = { id: '', wallId: wall.id, kind: 'WINDOW', offset: near, ...size }
  const extra = placesAlong(model, { o, wall }, on).map((g) => ({ ...g, value: g.value - near }))
  const u: Vec3 = { x: line.u.x, y: 0, z: line.u.z }
  return near + drawnTo(model, { axis: u, edges: [on(near, half), on(near + width, half)], middle: on(wish, half), plane: { at: on(0, 0), n: { x: line.n.x, y: 0, z: line.n.z }, within: IN_LINE_M }, levelId: wall.levelId, inside: wall.kind === 'INTERIOR', extra }, near).by
}

const adds = (code: string, kinds: ReadonlyArray<Wall['kind']>): Addition => ({
  code,
  fits: (model, host) => {
    const w = hostWall(model, host)
    return w !== undefined && kinds.includes(w.kind) && lengthOf(w) > NARROWEST_M + 2 * MARGIN_M
  },
  add: (model, edit) => addOpening(model, code, edit.host, edit.at, edit.values),
})

export const OPENING_ADDITIONS: Addition[] = [adds('WINDOW', ['EXTERIOR']), adds('BALCONY_DOOR', ['EXTERIOR']), adds('DOOR', ['EXTERIOR', 'INTERIOR']), adds('GARAGE_DOOR', ['EXTERIOR']), adds('PASSAGE', ['EXTERIOR', 'INTERIOR'])]
