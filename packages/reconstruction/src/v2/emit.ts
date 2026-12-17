/**
 * Emitting a BuildingV2 as a Building DSL program.
 *
 * Every command is bound to the solved feature it came from, so the feature
 * graph can say which model object each feature became and the ledger can
 * say which evidence reached the model. Frame: MODEL_FRAME, front outer
 * plane z = 0, exterior rings anticlockwise from the front-west corner:
 * w0 front (x0→x1 at z0), w1 east (z0→z1 at x1), w2 rear (x1→x0 at z1),
 * w3 west (z1→z0 at x0).
 */
import type { PlaneRoofKey } from './plane-roof.js'
import { pergolaBeams, PERGOLA_BEAM_ASSUMED } from './pergola.js'
import { round6 } from '@buildapp/source-common'
import type { BuildingCommand } from '@buildapp/commands'
import type { EvidenceStatus } from '@buildapp/model'
import { rectAt } from './building.js'
import type { BuildingV2, MassV2 } from './building.js'
import type { ProvenanceStatus } from './graph.js'
import type { DrawnLeaves, OpeningV2 } from './openings-v2.js'
import { isValleyCut, mainRoofValleyCut, segmentCrossesNotch } from './valley-cut.js'
import { VOID_SNAP_M, voidOnSlab } from './slab-void.js'
import { CONVENTIONS } from '../solve.js'
import { planWallTopology } from './wall-topology.js'
import { partyFarFace, sideSegments } from './party-wall.js'
import type { PartySide, PartyWallV2, SideSegment } from './party-wall.js'
import type { HostBand, PlanDecision, WallTopologyPlan } from './wall-topology.js'

/** AUDIT-1TO1 A1: the covering over a gable frame's top — a flashing's thickness (DISPLAY_ASSUMPTION). */
export const VERGE_CAP_M = 0.05

export type Binding = { featureId: string; objectId: string; objectKind: string; commandIndex: number }

export type TopologyDecision = PlanDecision & { storeyIndex: number }
export type UnresolvedJoint = WallTopologyPlan['unresolved'][number] & { storeyIndex: number }

export type EmitResult = {
  program: BuildingCommand[]
  bindings: Binding[]
  notes: string[]
  dropped: Array<{ featureId: string; why: string }>
  /** What the wall topology planner decided on the partitions, and which joints it could not resolve (004A). */
  topology: { decisions: TopologyDecision[]; unresolved: UnresolvedJoint[] }
}

export const MATERIALS_V2 = {
  wall: 'mat-wall',
  slab: 'mat-slab',
  roof: 'mat-roof',
  member: 'mat-member',
  glass: 'mat-glass',
  dark: 'mat-render-dark',
  timber: 'mat-timber',
  partition: 'mat-partition',
  chimney: 'mat-chimney',
  terrace: 'mat-terrace',
  mid: 'mat-render-mid',
  gate: 'mat-gate',
} as const

/** The material a broad tone read off the renders stands for. */
/**
 * 005T: the frame of an exterior window or door, inside the wall that hosts it. The model's default frames reach
 * 0.20 m into the wall (a window: inset 0.12 + depth 0.08) and 0.22 m (a door: 0.10 + 0.12), while the solver accepts
 * a wall read from 0.15 m: a house read with thinner walls was refused at its first window, its whole model lost to a
 * rendering default. Where the default fits, nothing is emitted, so the command is byte for byte what it was; where it
 * does not, the frame takes at most 60 % of the wall (as a partition's door frame does) and sits inset in what is left.
 * The wall is not touched, and a frame is an assumption for rendering either way.
 */
export const EXTERIOR_FRAME_DEFAULTS = { WINDOW: { inset: 0.12, depth: 0.08 }, DOOR: { inset: 0.1, depth: 0.12 } } as const
export function frameWithinWall(kind: 'WINDOW' | 'DOOR', thicknessM: number): { frameDepth?: number; frameInset?: number; leafThickness?: number } {
  const d = EXTERIOR_FRAME_DEFAULTS[kind]
  if (d.inset + d.depth <= thicknessM + 1e-9) return {}
  const frameDepth = round6(Math.min(d.depth, thicknessM * 0.6))
  const frameInset = round6(Math.max(0, Math.min(d.inset, thicknessM - frameDepth - 0.01)))
  return { frameDepth, frameInset, ...(kind === 'DOOR' ? { leafThickness: round6(Math.min(0.045, thicknessM * 0.3)) } : {}) }
}

/**
 * N8-03B: the panels of a door the plan draws with more than one part — a leaf beside a fixed light, or two leaves —
 * across the opening from the wall's near jamb, each panel the share of the width the drawing gives it. A leaf hinges
 * at the jamb it is drawn from; the fixed light is glazed (the rest of the gap, which no leaf sweeps). The wall's `u`
 * may run against the plan's axis (`reversed`): the plan's LOW jamb is then the wall's far one.
 */
export function drawnLeafAssembly(d: DrawnLeaves, widthM: number, reversed: boolean): { hingeSide: 'LEFT' | 'RIGHT'; swing: 'IN' | 'OUT'; assembly: { panels: Array<{ kind: 'LEAF'; fraction: number; hinge: 'LEFT' | 'RIGHT'; glazing: 'FULL' } | { kind: 'GLAZED'; fraction: number }>; mullionWidth: number } } {
  type Part = { kind: 'LEAF'; share: number; hingeAt: 'LOW' | 'HIGH' } | { kind: 'GLAZED'; share: number }
  const parts: Part[] =
    d.arrangement === 'DOUBLE'
      ? d.leaves.map((l) => ({ kind: 'LEAF' as const, share: l.lengthM / (d.leaves[0].lengthM + d.leaves[1].lengthM), hingeAt: l.hingeAt }))
      : d.leaves[0].hingeAt === 'LOW'
        ? [{ kind: 'LEAF', share: d.leaves[0].lengthM / widthM, hingeAt: 'LOW' }, { kind: 'GLAZED', share: 1 - d.leaves[0].lengthM / widthM }]
        : [{ kind: 'GLAZED', share: 1 - d.leaves[0].lengthM / widthM }, { kind: 'LEAF', share: d.leaves[0].lengthM / widthM, hingeAt: 'HIGH' }]
  const ordered = reversed ? [...parts].reverse() : parts
  // the shares as fractions that sum to exactly 1: every one rounded but the last, which takes the rest
  const fractions = ordered.map((p) => round6(p.share))
  fractions[fractions.length - 1] = round6(1 - fractions.slice(0, -1).reduce((a, b) => a + b, 0))
  const hingeOf = (at: 'LOW' | 'HIGH'): 'LEFT' | 'RIGHT' => ((at === 'LOW') !== reversed ? 'LEFT' : 'RIGHT')
  const panels = ordered.map((p, i) => (p.kind === 'LEAF' ? { kind: 'LEAF' as const, fraction: fractions[i], hinge: hingeOf(p.hingeAt), glazing: 'FULL' as const } : { kind: 'GLAZED' as const, fraction: fractions[i] }))
  const firstLeaf = panels.find((p) => p.kind === 'LEAF') as { hinge: 'LEFT' | 'RIGHT' }
  return { hingeSide: firstLeaf.hinge, swing: d.leaves[0].swing, assembly: { panels, mullionWidth: 0.04 } }
}

const materialForTone = (tone: string | undefined, fallback: string): string => (tone === 'DARK' ? MATERIALS_V2.dark : tone === 'MID' ? MATERIALS_V2.mid : fallback)

const modelStatus = (p: ProvenanceStatus): EvidenceStatus => {
  switch (p) {
    case 'SOURCE_EXACT':
      return 'SOURCE_EXACT'
    case 'SOURCE_CORROBORATED':
      return 'SOURCE_CORROBORATED'
    case 'SOURCE_DERIVED':
      return 'SOURCE_DERIVED'
    case 'IMAGE_METRIC_REGISTERED':
      return 'VISUAL_INFERRED'
    case 'VISUAL_SEMANTIC':
      return 'VISUAL_INFERRED'
    case 'ASSUMED_FOR_RENDERING':
      return 'ASSUMED'
    case 'UNRESOLVED':
      return 'UNRESOLVED'
  }
}

/**
 * N8-02B: the tag on the walls of a body built wall by wall because it shares a wall with the body beside it: no ring
 * record groups them, and they are its envelope (`wallFinishes` in mobile-scene, `sceneFactsOf` in the web viewer).
 */
export const ENVELOPE_TAG = 'body-envelope'

export const ringWallId = (massId: string, storey: number, side: 'FRONT' | 'EAST' | 'REAR' | 'WEST'): string => `ring-${massId}-${storey}-w${{ FRONT: 0, EAST: 1, REAR: 2, WEST: 3 }[side]}`

const FACADE_INDEX = { FRONT: 0, EAST: 1, REAR: 2, WEST: 3 } as const
/** N7-P2R: the edge of a body's ring the plan draws no wall of its own on, by index (w0 front … w3 west). */
const openIndex = (m: Pick<MassV2, 'openSide'>): number | undefined => (m.openSide ? FACADE_INDEX[m.openSide] : undefined)

/** Where an opening sits along its ring wall, measured from the wall's start in the anticlockwise traversal. */
export function wallOffset(mass: Pick<MassV2, 'x0' | 'z0' | 'x1' | 'z1'>, facade: OpeningV2['facade'], interval: [number, number]): { offset: number; reversed: boolean } {
  switch (facade) {
    case 'FRONT':
      return { offset: round6(interval[0] - mass.x0), reversed: false }
    case 'EAST':
      return { offset: round6(interval[0] - mass.z0), reversed: false }
    case 'REAR':
      return { offset: round6(mass.x1 - interval[1]), reversed: true }
    case 'WEST':
      return { offset: round6(mass.z1 - interval[1]), reversed: true }
  }
}

/** The ids of the two planes of a pitched attached roof, low side first. */
export const pitchedPlaneIds = (massId: string): [string, string] => [`roof-${massId}-plane-low`, `roof-${massId}-plane-high`]
/** 005X-N1: the id of one plane of a body's plane roof. */
/** The thickness `createDormer` gives a dormer's front wall when none is stated (the command's default). */
export const DORMER_FRONT_WALL_M = 0.2

export const planeRoofPlaneId = (massId: string, key: PlaneRoofKey): string => `roof-${massId}-plane-${key.toLowerCase().replace('_', '-')}`

export function emitBuilding(b: BuildingV2, modelName: string, onDebug?: (line: string) => void): EmitResult {
  const program: BuildingCommand[] = []
  const bindings: Binding[] = []
  const notes: string[] = []
  const dropped: Array<{ featureId: string; why: string }> = []
  const topology: EmitResult['topology'] = { decisions: [], unresolved: [] }
  /** Each emitted wall's centreline in plan: what a roof's cut is tested against. */
  const emittedWallLines = new Map<string, { a: { x: number; z: number }; b: { x: number; z: number } }>()
  /** A wall's centreline: its outer-face line moved half its thickness onto its material (behind `up × u`). */
  const centreline = (a: { x: number; z: number }, b: { x: number; z: number }, t: number): { a: { x: number; z: number }; b: { x: number; z: number } } => {
    const len = Math.hypot(b.x - a.x, b.z - a.z) || 1
    const n = { x: (b.z - a.z) / len, z: -(b.x - a.x) / len }
    return { a: { x: a.x - (n.x * t) / 2, z: a.z - (n.z * t) / 2 }, b: { x: b.x - (n.x * t) / 2, z: b.z - (n.z * t) / 2 } }
  }
  const push = (command: BuildingCommand, featureId?: string, objectKind?: string): void => {
    program.push(command)
    if (command.type === 'createWall' && command.id) emittedWallLines.set(command.id, centreline(command.start, command.end, command.thickness))
    else if (command.type === 'createWallRing' && command.id) {
      const ring = command.id
      const t = command.thickness
      command.polygon.forEach((p, i) => emittedWallLines.set(`${ring}-w${i}`, centreline(p, command.polygon[(i + 1) % command.polygon.length], t)))
    }
    if (featureId && objectKind && 'id' in command && typeof command.id === 'string') bindings.push({ featureId, objectId: command.id, objectKind, commandIndex: program.length - 1 })
  }
  const evidence = (targetId: string, status: ProvenanceStatus, interpretation: string, properties?: Record<string, ProvenanceStatus>): void => {
    push({ type: 'setEvidence', targetId, evidence: { status: modelStatus(status), interpretation, ...(properties ? { properties: Object.fromEntries(Object.entries(properties).map(([k, v]) => [k, modelStatus(v)])) } : {}) } })
  }

  push({ type: 'setModelName', name: modelName })
  push({ type: 'createBuilding', id: 'bld-auto-v2', name: modelName })
  // v3.53: a described house states its broad colours; the drawings' path keeps the defaults
  const pal = b.palette ?? {}
  push({ type: 'defineMaterial', id: MATERIALS_V2.wall, name: 'Rendered wall', color: pal.wall ?? '#e8e4dc' })
  push({ type: 'defineMaterial', id: MATERIALS_V2.slab, name: 'Concrete slab', color: '#c9c6c0' })
  push({ type: 'defineMaterial', id: MATERIALS_V2.roof, name: 'Roof covering', color: pal.roof ?? '#5a5550' })
  push({ type: 'defineMaterial', id: MATERIALS_V2.member, name: 'Facade member', color: '#ece9e2' })
  push({ type: 'defineMaterial', id: MATERIALS_V2.glass, name: 'Glazing', color: '#9fc3d8', opacity: 0.35 })
  push({ type: 'defineMaterial', id: MATERIALS_V2.dark, name: 'Dark render', color: '#3a3a3c' })
  push({ type: 'defineMaterial', id: MATERIALS_V2.timber, name: 'Timber cladding', color: pal.accent ?? '#b07a4a' })
  push({ type: 'defineMaterial', id: MATERIALS_V2.partition, name: 'Partition', color: '#d9d5cc' })
  push({ type: 'defineMaterial', id: MATERIALS_V2.chimney, name: 'Chimney', color: '#6d6a66' })
  push({ type: 'defineMaterial', id: MATERIALS_V2.terrace, name: 'Terrace paving', color: '#a49c92' })
  push({ type: 'defineMaterial', id: MATERIALS_V2.mid, name: 'Grey render', color: '#8e8983' })
  push({ type: 'defineMaterial', id: MATERIALS_V2.gate, name: 'Garage door', color: pal.garageDoor ?? '#55585c' })

  for (const m of b.masses) onDebug?.(`mass ${m.id} (${m.role}) x ${m.x0}..${m.x1} z ${m.z0}..${m.z1} storeys ${m.storeys.join(',')} wall ${b.wallThicknessM}`)
  // N8-03C: the main gable cut where a wing's roof runs over it, or why it is built whole (`valley-cut.ts`)
  const cutOrRefusal = mainRoofValleyCut(b.mainRoof, b.pitchedAttachedRoofs, b.verges.length, pitchedPlaneIds)
  const mainCut = cutOrRefusal && isValleyCut(cutOrRefusal) ? cutOrRefusal : undefined
  const mainCutRefusal = cutOrRefusal && !isValleyCut(cutOrRefusal) && b.pitchedAttachedRoofs.some((r) => r.layout.join.kind === 'VALLEY' && !r.joinRoofId) ? cutOrRefusal.refused : undefined
  const levelId = (index: number): string => b.levels.find((l) => l.index === index)?.id ?? 'lvl-0'
  const levelOf = (index: number) => b.levels.find((l) => l.index === index)
  /** N7-P2R: a body's wall thickness: the house's, unless the plan draws this body's walls thinner (`thin-body.ts`). */
  const tOf = (m: Pick<MassV2, 'wallThicknessM'>): number => m.wallThicknessM ?? b.wallThicknessM
  // N8-02B: a body's sides on a storey, split where it shares one wall with the body beside it (`party-wall.ts`);
  // undefined for a body that shares none there, which is built as before
  const tById = (id: string): number => {
    const x = b.masses.find((m) => m.id === id)
    return x ? tOf(x) : b.wallThicknessM
  }
  const segmentsOf = (m: MassV2, storey: number): Record<PartySide, SideSegment[]> | undefined => sideSegments(b.partyWalls, m, storey, tById)
  /** The walls emitted on each side of a split body: where each starts along the side, for the openings cut in them. */
  type SideWall = { id: string; kind: 'OWN' | 'PARTY'; from: number; to: number; startAlong: number; thicknessM: number }
  const sideWalls = new Map<string, SideWall[]>()
  const SIDES = ['FRONT', 'EAST', 'REAR', 'WEST'] as const
  /** The wall an opening on a side of a body is cut in, and its offset from that wall's start. */
  const hostWallAt = (mass: MassV2, storey: number, facade: PartySide, interval: [number, number]): { wallId: string; offset: number; reversed: boolean; t: number; party?: true } | undefined => {
    const walls = sideWalls.get(`${mass.id}:${storey}:${facade}`)
    if (!walls) {
      const { offset, reversed } = wallOffset(rectAt(mass, storey), facade, interval)
      return { wallId: ringWallId(mass.id, storey, facade), offset, reversed, t: tOf(mass) }
    }
    const mid = (interval[0] + interval[1]) / 2
    const w = walls.find((x) => mid >= x.from - 1e-6 && mid <= x.to + 1e-6)
    if (!w) return undefined
    const reversed = facade === 'REAR' || facade === 'WEST'
    return { wallId: w.id, offset: round6(reversed ? w.startAlong - interval[1] : interval[0] - w.startAlong), reversed, t: w.thicknessM, ...(w.kind === 'PARTY' ? { party: true as const } : {}) }
  }
  /** Every wall standing on a side of a body on a storey: its ring wall, or the pieces of a split side. */
  const wallsOnSide = (mass: MassV2, storey: number, facade: PartySide): string[] => sideWalls.get(`${mass.id}:${storey}:${facade}`)?.map((w) => w.id) ?? [ringWallId(mass.id, storey, facade)]
  const emittedWalls = new Set<string>()
  const storeyOwn = (m: MassV2, storey: number) => (m.storeyRects ?? []).find((x) => x.storey === storey)
  /**
   * N8-02B: a body that shares a wall on this storey, built wall by wall in the ring's order: its own stretches with the
   * ring's corners (even edges own), the one wall it hosts on the band the plan draws, nothing where the other body's
   * one wall stands; a wall of its own meeting that stretch at a corner ends there, no junction to resolve.
   */
  const emitSplitBody = (m: MassV2, storey: number, r: { x0: number; z0: number; x1: number; z1: number }, ringId: string, segs: Record<PartySide, SideSegment[]>, materials: string[], base: Omit<Extract<BuildingCommand, { type: 'createWall' }>, 'id' | 'start' | 'end' | 'thickness'>): string[] => {
    const emitted: string[] = []
    const trav = SIDES.map((side, k) => (k >= 2 ? [...segs[side]].reverse() : segs[side]))
    const startAlong = (k: number, s: SideSegment): number => (k >= 2 ? s.to : s.from)
    const endAlong = (k: number, s: SideSegment): number => (k >= 2 ? s.from : s.to)
    const point = (k: number, along: number, across?: number): { x: number; z: number } => (k === 0 ? { x: along, z: across ?? r.z0 } : k === 1 ? { x: across ?? r.x1, z: along } : k === 2 ? { x: along, z: across ?? r.z1 } : { x: across ?? r.x0, z: along })
    const ids: string[][] = [[], [], [], []]
    for (let k = 0; k < 4; k += 1) {
      const list = trav[k]
      const single = list.length === 1 && list[0].kind === 'OWN'
      let n = 0
      const walls: SideWall[] = []
      list.forEach((s, i) => {
        if (s.kind === 'NONE' || s.kind === 'CORNER') {
          ids[k].push('')
          return
        }
        const party = s.kind === 'PARTY' ? s.party : undefined
        const id = party ? party.id : single ? `${ringId}-w${k}` : `${ringId}-w${k}-${n++}`
        const a0 = startAlong(k, s)
        const a1 = endAlong(k, s)
        let startJunction: Extract<BuildingCommand, { type: 'createWall' }>['startJunction']
        let endJunction: Extract<BuildingCommand, { type: 'createWall' }>['endJunction']
        if (!party && i === 0) {
          const pk = (k + 3) % 4
          const prev = trav[pk][trav[pk].length - 1]
          if (prev.kind === 'OWN' && k > 0) startJunction = { kind: 'CORNER', with: { wallId: ids[pk][ids[pk].length - 1], end: 'END' }, owner: k % 2 === 0 ? 'SELF' : 'OTHER' }
        }
        if (!party && i === list.length - 1) {
          const nk = (k + 1) % 4
          const next = trav[nk][0]
          if (next.kind === 'OWN' && k === 3) endJunction = { kind: 'CORNER', with: { wallId: ids[0][0], end: 'START' }, owner: 'OTHER' }
        }
        const thickness = party ? party.thicknessM : tOf(m)
        // no ring record groups these walls: the tag says they are the body's envelope all the same (`ENVELOPE_TAG`)
        push({ ...base, materialId: party ? base.materialId : materials[k], id, tags: [ENVELOPE_TAG], thickness, start: point(k, round6(a0), party ? partyFarFace(party) : undefined), end: point(k, round6(a1), party ? partyFarFace(party) : undefined), ...(startJunction ? { startJunction } : {}), ...(endJunction ? { endJunction } : {}) }, m.featureId, 'walls')
        if (party) evidence(id, party.provenance, party.why, { thickness: 'SOURCE_DERIVED' })
        else {
          // the body's own walls say what its ring would have said of it, and that it shares a wall
          const parties = [...new Map(SIDES.flatMap((sd) => segs[sd]).flatMap((x) => (x.party ? [[x.party.id, x.party] as const] : []))).values()]
          const drawnOnce = parties.filter((p) => !p.open).map((p) => p.id)
          const open = parties.filter((p) => p.open).map((p) => p.id)
          // N8-03A: where the plan draws no wall between the bodies the evidence says so, not that one wall is shared
          const shares = `${Math.abs(a1 - a0).toFixed(2)} m of ${m.id}'s ${SIDES[k].toLowerCase()} wall; ${[...(drawnOnce.length > 0 ? [`the body shares a wall the plan draws once with the body beside it (${drawnOnce.join(', ')})`] : []), ...(open.length > 0 ? [`the body meets the body beside it where the plan draws no wall, and neither builds one there (${open.join(', ')})`] : [])].join('; ')}`
          const own = storeyOwn(m, storey)
          if (own) evidence(id, 'SOURCE_DERIVED', `storey ${storey}'s own walls, ${(own.x1 - own.x0).toFixed(2)} × ${(own.z1 - own.z0).toFixed(2)} m: the walled region of that storey's plan, registered onto the body below; ${shares}`)
          else if (m.outerFacesOpen && m.outerFacesOpen.length > 0) evidence(id, 'SOURCE_DERIVED', `${(m.x1 - m.x0).toFixed(2)} × ${(m.z1 - m.z0).toFixed(2)} m body cut on a wall's inner face; unresolved: ${m.outerFacesOpen.join('; ')}; ${shares}`)
          else evidence(id, 'SOURCE_EXACT', `${(m.x1 - m.x0).toFixed(2)} × ${(m.z1 - m.z0).toFixed(2)} m body from the plan's printed chains and wall bands; ${shares}`)
        }
        ids[k].push(id)
        emitted.push(id)
        walls.push({ id, kind: party ? 'PARTY' : 'OWN', from: s.from, to: s.to, startAlong: round6(a0), thicknessM: thickness })
      })
      sideWalls.set(`${m.id}:${storey}:${SIDES[k]}`, walls)
    }
    return emitted
  }
  for (const l of b.levels) {
    push({ type: 'createLevel', id: l.id, name: l.index === 0 ? 'Ground' : `Level ${l.index}`, index: l.index, elevation: round6(l.elevation), height: round6(l.height) }, l.featureId, 'levels')
  }

  // --- the planes of pitched attached roofs, ahead of the walls that die into them ---
  for (const r of b.pitchedAttachedRoofs) {
    const l = levelOf(Math.max(...(b.masses.find((m) => m.id === r.massId)?.storeys ?? [0])))
    if (!l) continue
    const [lowId, highId] = pitchedPlaneIds(r.massId)
    for (const plane of r.layout.planes) {
      push({ type: 'createRoofPlane', id: plane.key === 'LOW' ? lowId : highId, levelId: l.id, boundary: plane.boundary, datum: plane.datum, pitchDeg: r.pitchDeg, downslope: plane.downslope, thickness: r.thicknessM, materialId: MATERIALS_V2.roof }, r.featureId, 'roofPlanes')
    }
  }

  // --- 005X-N1: the planes of plane roofs (a hip at either end), ahead of the walls that die into them ---
  for (const r of b.planeRoofs ?? []) {
    const l = levelOf(Math.max(...(b.masses.find((m) => m.id === r.massId)?.storeys ?? [0])))
    if (!l) continue
    for (const plane of r.layout.planes) {
      push({ type: 'createRoofPlane', id: planeRoofPlaneId(r.massId, plane.key), levelId: l.id, boundary: plane.boundary, datum: plane.datum, pitchDeg: plane.pitchDeg, downslope: plane.downslope, thickness: r.thicknessM, materialId: MATERIALS_V2.roof }, r.featureId, 'roofPlanes')
    }
  }

  // --- masses: slab and ring per storey -------------------------------------
  const capWallIds: string[] = []
  /** N8-03D1: the slab voids cut, and the slab each went into. */
  const voidsEmitted: Array<{ v: NonNullable<BuildingV2['slabVoids']>[number]; slabId: string }> = []
  const attachedCapIds = new Map<string, string[]>()
  /** v3.54.21: the pocket walls of a MAIN body's top storey closed by its own flat plate — they die into that plate */
  const platePocketCaps = new Map<string, string[]>()
  const emittedInteriorByStorey = new Map<number, string[]>()
  for (const m of b.masses) {
    const body = [
      { x: m.x0, z: m.z0 },
      { x: m.x1, z: m.z0 },
      { x: m.x1, z: m.z1 },
      { x: m.x0, z: m.z1 },
    ]
    for (const storey of m.storeys) {
      // 005L: a storey's walls enclose its own footprint over the body; its floor is the body's, the ceiling of the
      // storey below, whatever stands on it.
      const r = rectAt(m, storey)
      const polygon = [
        { x: r.x0, z: r.z0 },
        { x: r.x1, z: r.z0 },
        { x: r.x1, z: r.z1 },
        { x: r.x0, z: r.z1 },
      ]
      const l = levelOf(storey)
      if (!l) continue
      const isTop = storey === Math.max(...m.storeys)
      const attached = b.attachedRoofs.find((r) => r.massId === m.id)
      const pitched = isTop ? b.pitchedAttachedRoofs.find((r) => r.massId === m.id) : undefined
      const planeRoof = isTop ? b.planeRoofs?.find((r) => r.massId === m.id || r.coversMassIds?.includes(m.id)) : undefined
      const holes = b.stair && b.stair.toLevel === storey && m.id === b.masses.find((x) => x.role === 'MAIN')?.id ? [[{ x: b.stair.slabHole.x0, z: b.stair.slabHole.z0 }, { x: b.stair.slabHole.x1, z: b.stair.slabHole.z0 }, { x: b.stair.slabHole.x1, z: b.stair.slabHole.z1 }, { x: b.stair.slabHole.x0, z: b.stair.slabHole.z1 }]] : undefined
      // A floor slab over a storey of this body spans between the inner faces
      // of the walls that carry it: the walls run from the ground to the
      // eaves in one face, and the slab meets them face to face. A slab edge
      // drawn in the plane of the wall's outer face — or a slab top in the
      // plane of the wall's top, seen through a door at floor level — is two
      // faces in one place. The lowest slab is the plinth and keeps the full
      // outline.
      const bearsOnWalls = storey !== Math.min(...m.storeys)
      const inset = bearsOnWalls ? round6(tOf(m)) : 0
      // the lowest storey's floor is its own footprint (council B5L-6: a partial basement's floor is under the basement only)
      // N8-02B: over a side where the other body's one wall stands, the slab runs to that wall's face
      const segs = segmentsOf(m, storey)
      const sharedFace = (side: PartySide): number | undefined => {
        const p = segs?.[side].find((s) => s.kind === 'NONE')?.party
        return p ? partyFarFace(p) : undefined
      }
      const edge = { x0: sharedFace('WEST') ?? round6(m.x0 + inset), z0: sharedFace('FRONT') ?? round6(m.z0 + inset), x1: sharedFace('EAST') ?? round6(m.x1 - inset), z1: sharedFace('REAR') ?? round6(m.z1 - inset) }
      // LINK-F1B: where this body itself builds the shared wall (PARTY), its slab meets that wall's own face — the face the
      // emitted wall has, not the house wall's thickness in from the outline: above the lowest storey the face toward the
      // body, on the lowest storey (both bodies' floors meet under it) its far face, where the other body's floor starts.
      // The rest of each side keeps its own edge, so a side half party, half own wall gets a step.
      // the walls that carry a slab are the storey's below it: their shared wall, where this body builds one, is where
      // its floor bears (a body may share a wall on the ground storey only and carry its upper floor on it)
      const below = bearsOnWalls ? Math.max(...m.storeys.filter((x) => x < storey)) : undefined
      const carrying = below !== undefined ? segmentsOf(m, below) ?? segs : segs
      const hostBuilds = (p: PartyWallV2): Array<[number, number]> => {
        const host = b.masses.find((x) => x.id === p.hostMassId)
        const hs = host ? segmentsOf(host, storey) : undefined
        return (hs?.[p.hostFacade] ?? []).filter((x) => x.party?.id === p.id && (x.kind === 'PARTY' || x.kind === 'CORNER')).map((x) => [x.from, x.to])
      }
      const supported = carrying ? supportedSlab(carrying, bearsOnWalls ? edge : { x0: r.x0, z0: r.z0, x1: r.x1, z1: r.z1 }, bearsOnWalls, !bearsOnWalls, hostBuilds) : undefined
      const slabPolygon = supported ?? (inset > 0 ? [{ x: edge.x0, z: edge.z0 }, { x: edge.x1, z: edge.z0 }, { x: edge.x1, z: edge.z1 }, { x: edge.x0, z: edge.z1 }] : polygon)
      // A stair void that reaches a wall ends at the wall's inner face: the slab is not there to be cut.
      const stairHoles = holes?.map((h) => h.map((p) => ({ x: round6(Math.min(Math.max(p.x, m.x0 + inset), m.x1 - inset)), z: round6(Math.min(Math.max(p.z, m.z0 + inset), m.z1 - inset)) })))
      // N8-03D1: a void the storey's plan fills, a hole beside the stair's; an edge within VOID_SNAP_M of the slab's
      // edge is that edge (the drawn line between the fill and the wall is the wall's face)
      const voidHoles = (b.slabVoids ?? [])
        .filter((v) => v.storeyIndex === storey && !m.pieceOf)
        .flatMap((v) => {
          const cut = voidOnSlab(v.polygon, edge)
          if (!cut) return []
          voidsEmitted.push({ v, slabId: `slab-${m.id}-${storey}` })
          return [cut]
        })
      const clippedHoles = stairHoles || voidHoles.length > 0 ? [...(stairHoles ?? []), ...voidHoles] : undefined
      // a piece stands on the floor of the body it is a piece of: no slab of its own (council B5L-5)
      if (!m.pieceOf) push({ type: 'createSlab', id: `slab-${m.id}-${storey}`, levelId: l.id, polygon: slabPolygon, ...(clippedHoles ? { holes: clippedHoles } : {}), topOffset: 0, thickness: b.slabThicknessM, materialId: MATERIALS_V2.slab }, m.featureId, 'slabs')
      const voidsHere = voidsEmitted.filter((x) => x.slabId === `slab-${m.id}-${storey}`)
      // the hole is traced from the plan's fill (its outline SOURCE_DERIVED); that the fill means a void is read from its
      // tone and solidity, not from the words printed in it (VISUAL_SEMANTIC)
      // v3.51 C1b: a floor over a storey is as thick as the band the section's clear height leaves, or an assumption
      const slabThickness: Record<string, ProvenanceStatus> = storey > 0 ? { thickness: b.slabThicknessBasis === 'SECTION_CLEAR_HEIGHT' ? 'SOURCE_DERIVED' : 'ASSUMED_FOR_RENDERING' } : {}
      if (!m.pieceOf && voidsHere.length > 0) evidence(`slab-${m.id}-${storey}`, 'SOURCE_DERIVED', `the floor of storey ${storey}${stairHoles ? ', with the stair hole' : ''}; ${voidsHere.map((x) => x.v.why).join('; ')}; an edge within ${VOID_SNAP_M} m of the slab's edge is taken to it`, { holes: 'SOURCE_DERIVED', 'holes.meaning': 'VISUAL_SEMANTIC', ...slabThickness })
      else if (!m.pieceOf && storey > 0) evidence(`slab-${m.id}-${storey}`, 'SOURCE_DERIVED', `the floor of storey ${storey}`, slabThickness)
      // A single-storey attached body under a flat roof: its walls rise to the parapet where the section draws one.
      // Under its own pitched roof a body's walls die into the roof's planes: the gable ends rise to the ridge.
      const height = planeRoof ? round6(planeRoof.ridgeY - l.elevation + 0.5) : pitched ? round6(pitched.ridgeY - l.elevation + 0.5) : attached && isTop ? round6((attached.parapetTopY ?? attached.slabTopY) - l.elevation) : round6(l.height)
      const ringId = `ring-${m.id}-${storey}`
      // The body's walls take the tone the renders show for them: a dark body is built in dark render. Each storey takes
      // its own reading; one the renders do not show takes the ground storey's, as every storey did before.
      const groundTone = b.massTones.find((t) => t.massId === m.id && t.storeyIndex === undefined)
      const tone = storey === 0 ? groundTone : (b.massTones.find((t) => t.massId === m.id && t.storeyIndex === storey) ?? groundTone)
      const ringMaterial = tone && tone.share >= 0.5 ? materialForTone(tone.tone, MATERIALS_V2.wall) : MATERIALS_V2.wall
      const materials = SIDES.map((side) => {
        // Shadow and timber often occupy most of a light facade. Only a consistently
        // dark sample warrants darkening the whole wall. Do not copy one face upstairs.
        const face = tone?.faces?.[side]
        return face && face.share >= (face.tone === 'DARK' ? 0.8 : 0.6) ? materialForTone(face.tone, MATERIALS_V2.wall) : ringMaterial
      })
      const overrides = materials.some((id) => id !== ringMaterial) ? { walls: materials.map((materialId) => ({ materialId })) } : {}
      const topProfile = planeRoof ? { topProfile: { kind: 'FOLLOW_ROOF_PLANES' as const, planeIds: planeRoof.layout.planes.map((pl) => planeRoofPlaneId(planeRoof.massId, pl.key)) } } : pitched ? { topProfile: { kind: 'FOLLOW_ROOF_PLANES' as const, planeIds: pitchedPlaneIds(pitched.massId) } } : {}
      let ownWalls = [0, 1, 2, 3].filter((i) => i !== openIndex(m)).map((i) => `${ringId}-w${i}`)
      if (segs) ownWalls = emitSplitBody(m, storey, r, ringId, segs, materials, { type: 'createWall', levelId: l.id, height, baseOffset: 0, kind: 'EXTERIOR', ...topProfile, materialId: ringMaterial })
      else if (openIndex(m) === undefined) push({ type: 'createWallRing', id: ringId, levelId: l.id, polygon, thickness: tOf(m), height, baseOffset: 0, kind: 'EXTERIOR', cornerOwnership: 'ALTERNATE', ...topProfile, ...overrides, materialId: ringMaterial }, m.featureId, 'wallRings')
      else {
        // N7-P2R: the plan draws one wall between this body and the one beside it — the other body's — so this body is
        // built with its other three walls: the ring's edges in the ring's order, its two corners as the ring owns them
        // (even edges own), and no wall on the shared side
        const k = openIndex(m) as number
        const [a, bb, c] = [(k + 1) % 4, (k + 2) % 4, (k + 3) % 4]
        const edge = (i: number) => ({ materialId: materials[i], start: polygon[i], end: polygon[(i + 1) % 4] })
        const wallIdOf = (i: number): string => `${ringId}-w${i}`
        const base = { type: 'createWall' as const, levelId: l.id, thickness: tOf(m), height, baseOffset: 0, kind: 'EXTERIOR' as const, ...topProfile, materialId: ringMaterial }
        push({ ...base, id: wallIdOf(a), ...edge(a) }, m.featureId, 'walls')
        push({ ...base, id: wallIdOf(c), ...edge(c) }, m.featureId, 'walls')
        // the middle wall meets both: at vertex bb the owner is the even edge, as in the ring
        push({ ...base, id: wallIdOf(bb), ...edge(bb), startJunction: { kind: 'CORNER', with: { wallId: wallIdOf(a), end: 'END' }, owner: bb % 2 === 0 ? 'SELF' : 'OTHER' }, endJunction: { kind: 'CORNER', with: { wallId: wallIdOf(c), end: 'START' }, owner: c % 2 === 0 ? 'OTHER' : 'SELF' } }, m.featureId, 'walls')
        for (const id of ownWalls) evidence(id, 'SOURCE_DERIVED', `one of ${m.id}'s three own walls: the plan draws one wall on its ${(['FRONT', 'EAST', 'REAR', 'WEST'] as const)[k].toLowerCase()} side, shared with the body beside it`)
      }
      for (const id of ownWalls) emittedWalls.add(id)
      if (isTop && !attached && !pitched && !planeRoof) capWallIds.push(...ownWalls)
      if (attached && isTop) attachedCapIds.set(m.id, ownWalls)
    }
    // the storey the body was measured on: the one with no footprint of its own (a basement below it may have one)
    const measuredOn = m.storeys.find((s) => !(m.storeyRects ?? []).some((r) => r.storey === s)) ?? m.storeys[0]
    // 005Q (N1): a body cut on a wall's inner face is not the printed chains' body: its ring says which face is open
    if (openIndex(m) !== undefined || segmentsOf(m, measuredOn)) {
      // N7-P2R, N8-02B: no ring; each own wall carries its evidence (above)
    } else if (m.outerFacesOpen && m.outerFacesOpen.length > 0) evidence(`ring-${m.id}-${measuredOn}`, 'SOURCE_DERIVED', `${(m.x1 - m.x0).toFixed(2)} × ${(m.z1 - m.z0).toFixed(2)} m body cut on a wall's inner face; unresolved: ${m.outerFacesOpen.join('; ')}`)
    else if (b.bodyBasis) evidence(`ring-${m.id}-${measuredOn}`, b.bodyBasis.status, `${(m.x1 - m.x0).toFixed(2)} × ${(m.z1 - m.z0).toFixed(2)} m body: ${b.bodyBasis.why}`)
    else evidence(`ring-${m.id}-${measuredOn}`, 'SOURCE_EXACT', `${(m.x1 - m.x0).toFixed(2)} × ${(m.z1 - m.z0).toFixed(2)} m body from the plan's printed chains and wall bands`)
    for (const own of (m.storeyRects ?? []).filter((x) => !segmentsOf(m, x.storey))) evidence(`ring-${m.id}-${own.storey}`, 'SOURCE_DERIVED', `storey ${own.storey}'s own walls, ${(own.x1 - own.x0).toFixed(2)} × ${(own.z1 - own.z0).toFixed(2)} m: the walled region of that storey's plan, registered onto the body below, where it stands on the body`)
  }

  // --- return walls (the recess topology) -------------------------------------
  // A return standing under an attached body's roof dies into that roof: the portal pier under the head.
  const returnsUnderAttached = new Map<string, string[]>()
  for (const r of b.returns) {
    const l = levelOf(r.storeyIndex)
    if (!l) continue
    const mainMass = b.masses.find((m) => m.role === 'MAIN')
    const isTop = r.storeyIndex === Math.max(...(mainMass?.storeys ?? [0]))
    const ownTone = b.returnTones.find((t) => t.returnId === r.id)
    // SHAPE-LIVE-01: a return on the top storey is capped by the roof over it. One standing outside the main roof's
    // footprint and under no attached roof has no roof over it: capped by the main roof's planes it would follow their
    // extension past the eaves and the ridge and stand up as a spike. It stops at its storey's wall head instead.
    const rx0 = Math.min(r.start.x, r.end.x)
    const rx1 = Math.max(r.start.x, r.end.x)
    const rz0 = Math.min(r.start.z, r.end.z)
    const rz1 = Math.max(r.start.z, r.end.z)
    const mf = b.mainRoof?.footprint
    const underMain = !!mf && rx0 >= mf.x0 - 0.01 && rx1 <= mf.x1 + 0.01 && rz0 >= mf.z0 - 0.01 && rz1 <= mf.z1 + 0.01
    const underAny = underMain || b.attachedRoofs.some((a) => rx0 >= a.footprint.x0 - 0.01 && rx1 <= a.footprint.x1 + 0.01 && rz0 >= a.footprint.z0 - 0.01 && rz1 <= a.footprint.z1 + 0.01)
    const uncovered = isTop && !underAny && l.wallTop < l.elevation + l.height - 1e-6
    push({ type: 'createWall', id: r.id, levelId: l.id, start: r.start, end: r.end, thickness: r.thicknessM, height: round6(uncovered ? l.wallTop - l.elevation : l.height), baseOffset: 0, kind: 'EXTERIOR', materialId: ownTone && ownTone.share >= 0.5 ? materialForTone(ownTone.tone, MATERIALS_V2.member) : MATERIALS_V2.member }, r.featureId, 'walls')
    const x0 = Math.min(r.start.x, r.end.x)
    const x1 = Math.max(r.start.x, r.end.x)
    const z0 = Math.min(r.start.z, r.end.z)
    const z1 = Math.max(r.start.z, r.end.z)
    const under = b.attachedRoofs.find((a) => {
      const mass = b.masses.find((m) => m.id === a.massId)
      return !!mass && mass.storeys.includes(r.storeyIndex) && x0 >= a.footprint.x0 - 0.01 && x1 <= a.footprint.x1 + 0.01 && z0 >= a.footprint.z0 - 0.01 && z1 <= a.footprint.z1 + 0.01 && (r.side === 'FRONT' || r.side === 'REAR' ? r.alongInterval[0] >= a.footprint.x0 - 0.01 && r.alongInterval[1] <= a.footprint.x1 + 0.01 : r.alongInterval[0] >= a.footprint.z0 - 0.01 && r.alongInterval[1] <= a.footprint.z1 + 0.01)
    })
    if (under) returnsUnderAttached.set(under.massId, [...(returnsUnderAttached.get(under.massId) ?? []), r.id])
    else if (isTop && !uncovered) capWallIds.push(r.id)
    evidence(r.id, r.provenance, uncovered ? `${r.why}; no roof covers it, so it stops at the storey's wall head (${l.wallTop.toFixed(2)} m) instead of following the main roof's planes past its edge` : r.why)
  }

  // N7-P2R: a band the plan draws solid, read first as a body: one wall of its drawn thickness
  for (const w of b.bandWalls ?? []) {
    const l = levelOf(w.storeyIndex)
    if (!l) continue
    push({ type: 'createWall', id: w.id, levelId: l.id, start: w.start, end: w.end, thickness: w.thicknessM, height: round6(l.height), baseOffset: 0, kind: 'EXTERIOR', materialId: MATERIALS_V2.wall }, w.featureId, 'walls')
    evidence(w.id, w.provenance, w.why)
  }

  // 005Y-N2: the walls of a recess in a body's face, rising as the body's walls do: under the body's plane roof they die
  // into its planes, under the main roof they are capped with it
  for (const p of b.pockets ?? []) {
    const mass = b.masses.find((m) => m.id === p.massId)
    const l = levelOf(p.storeyIndex)
    if (!mass || !l) continue
    const isTop = p.storeyIndex === Math.max(...mass.storeys)
    const planeRoof = isTop ? (b.planeRoofs ?? []).find((r) => r.massId === mass.id || r.coversMassIds?.includes(mass.id)) : undefined
    for (const w of p.walls) {
      // under the storey above, a wall stops at that floor's slab, as a partition does
      push({ type: 'createWall', id: w.id, levelId: l.id, start: w.start, end: w.end, thickness: w.thicknessM, height: isTop ? round6(l.height) : round6(l.height - b.slabThicknessM), baseOffset: 0, kind: 'EXTERIOR', ...(planeRoof ? { topProfile: { kind: 'FOLLOW_ROOF_PLANES' as const, planeIds: planeRoof.layout.planes.map((pl) => planeRoofPlaneId(planeRoof.massId, pl.key)) } } : {}), materialId: MATERIALS_V2.wall }, p.featureId, 'walls')
      const ownPlate = isTop && !planeRoof && mass.role === 'MAIN' && !b.mainRoof ? b.attachedRoofs.find((r) => r.massId === mass.id) : undefined
      if (ownPlate) platePocketCaps.set(mass.id, [...(platePocketCaps.get(mass.id) ?? []), w.id])
      else if (isTop && !planeRoof && mass.role === 'MAIN') capWallIds.push(w.id)
      evidence(w.id, 'SOURCE_DERIVED', `the ${w.role === 'BACK' ? 'back wall' : 'return'} of ${p.id}: ${p.why}`)
    }
  }

  // --- interior: partitions with their doors, rooms --------------------------------
  for (const storey of b.interior) {
    const l = levelOf(storey.storeyIndex)
    if (!l) continue
    const mainMass = b.masses.find((m) => m.role === 'MAIN')
    const isTop = storey.storeyIndex === Math.max(...(mainMass?.storeys ?? [0]))
    // Merge collinear pieces joined by door gaps into one wall each.
    type Run = { axis: 'X' | 'Z'; at: number; from: number; to: number; thicknessM: number; pieces: string[]; doors: typeof storey.doors; featureId: string }
    const runs: Run[] = []
    const byPiece = new Map(storey.walls.map((w) => [w.id, w]))
    const used = new Set<string>()
    for (const w of storey.walls) {
      if (used.has(w.id)) continue
      const run: Run = { axis: w.axis, at: w.at, from: w.from, to: w.to, thicknessM: w.thicknessM, pieces: [w.id], doors: [], featureId: w.id }
      used.add(w.id)
      let grew = true
      while (grew) {
        grew = false
        for (const d of storey.doors) {
          if (d.wallAxis !== run.axis || Math.abs(d.at - run.at) > b.wallThicknessM * 0.5) continue
          const [a, c] = d.betweenIds
          const other = run.pieces.includes(a) ? c : run.pieces.includes(c) ? a : undefined
          if (!other || run.doors.includes(d)) continue
          const piece = byPiece.get(other)
          run.doors.push(d)
          if (piece && !used.has(piece.id)) {
            used.add(piece.id)
            run.pieces.push(piece.id)
            run.from = Math.min(run.from, piece.from)
            run.to = Math.max(run.to, piece.to)
          } else {
            // A block jamb: the run reaches the door's far edge.
            run.from = Math.min(run.from, d.from, d.to)
            run.to = Math.max(run.to, d.from, d.to)
          }
          grew = true
        }
      }
      runs.push(run)
    }
    const height = isTop ? round6(l.height) : round6(l.height - b.slabThicknessM)
    // The topology plan (004A): the raw runs against the exterior walls of every
    // body on this storey and against each other — duplicates fused, a run inside
    // an exterior wall dropped, a grazing run snapped clear, ends trimmed to the
    // face they meet, crossings split, and anything still sharing area left out
    // and named. No two emitted walls share plan area, so no junction record is
    // needed for the model to accept them, and every command prefix is valid.
    const gapM = 0.015
    const hosts: HostBand[] = []
    for (const body of b.masses.filter((x) => x.storeys.includes(storey.storeyIndex))) {
      const T = tOf(body)
      const ring = `ring-${body.id}-${storey.storeyIndex}`
      // 005L (council B5L-7): the exterior walls on this storey are its own footprint's, not the body's
      const m = rectAt(body, storey.storeyIndex)
      const split = sideWalls.size > 0 ? SIDES.map((side) => sideWalls.get(`${body.id}:${storey.storeyIndex}:${side}`)) : []
      if (split.some((x) => x)) {
        // N8-02B: a split body's walls as they were built: its own stretches on its faces, the wall it hosts on the band
        for (let k = 0; k < 4; k += 1) {
          for (const w of split[k] ?? []) {
            const party = w.kind === 'PARTY' ? (b.partyWalls ?? []).find((p) => p.id === w.id) : undefined
            const across = party ? round6((party.band[0] + party.band[1]) / 2) : k === 0 ? round6(m.z0 + T / 2) : k === 1 ? round6(m.x1 - T / 2) : k === 2 ? round6(m.z1 - T / 2) : round6(m.x0 + T / 2)
            hosts.push({ id: w.id, axis: k % 2 === 0 ? 'X' : 'Z', at: across, thicknessM: w.thicknessM, from: w.from, to: w.to })
          }
        }
        continue
      }
      const own = (i: number): boolean => openIndex(body) !== i
      if (own(0)) hosts.push({ id: `${ring}-w0`, axis: 'X', at: round6(m.z0 + T / 2), thicknessM: T, from: m.x0, to: m.x1 })
      if (own(1)) hosts.push({ id: `${ring}-w1`, axis: 'Z', at: round6(m.x1 - T / 2), thicknessM: T, from: m.z0, to: m.z1 })
      if (own(2)) hosts.push({ id: `${ring}-w2`, axis: 'X', at: round6(m.z1 - T / 2), thicknessM: T, from: m.x0, to: m.x1 })
      if (own(3)) hosts.push({ id: `${ring}-w3`, axis: 'Z', at: round6(m.x0 + T / 2), thicknessM: T, from: m.z0, to: m.z1 })
    }
    for (const p of (b.pockets ?? []).filter((x) => x.storeyIndex === storey.storeyIndex)) {
      for (const w of p.walls) {
        // the wall's line is its face; its material lies to the left of its run, its centre half a thickness in
        const alongX = Math.abs(w.end.x - w.start.x) >= Math.abs(w.end.z - w.start.z)
        const length = Math.hypot(w.end.x - w.start.x, w.end.z - w.start.z)
        const inward = { x: -(w.end.z - w.start.z) / length, z: (w.end.x - w.start.x) / length }
        const half = w.thicknessM / 2
        hosts.push(alongX ? { id: w.id, axis: 'X', at: round6(w.start.z + inward.z * half), thicknessM: w.thicknessM, from: Math.min(w.start.x, w.end.x), to: Math.max(w.start.x, w.end.x), keepBeyond: true } : { id: w.id, axis: 'Z', at: round6(w.start.x + inward.x * half), thicknessM: w.thicknessM, from: Math.min(w.start.z, w.end.z), to: Math.max(w.start.z, w.end.z), keepBeyond: true })
      }
    }
    for (const r of b.returns.filter((x) => x.storeyIndex === storey.storeyIndex)) {
      const alongX = Math.abs(r.end.x - r.start.x) >= Math.abs(r.end.z - r.start.z)
      // a return is stated on its outer face line; its material lies on the side of the mass it belongs to
      const half = r.thicknessM / 2
      const inward = r.side === 'FRONT' ? 1 : r.side === 'REAR' ? -1 : r.side === 'WEST' ? 1 : -1
      hosts.push(alongX ? { id: r.id, axis: 'X', at: round6(r.start.z + inward * half), thicknessM: r.thicknessM, from: Math.min(r.start.x, r.end.x), to: Math.max(r.start.x, r.end.x) } : { id: r.id, axis: 'Z', at: round6(r.start.x + inward * half), thicknessM: r.thicknessM, from: Math.min(r.start.z, r.end.z), to: Math.max(r.start.z, r.end.z) })
    }
    // v3.54.3: a dormer's front wall stands on its host body's top storey; a partition of that storey stops at its inner
    // face as it stops at any exterior wall's (the model keeps two walls out of one place)
    for (const d of b.dormers ?? []) {
      const body = b.masses.find((x) => x.id === d.massId)
      const plane = (b.planeRoofs ?? []).find((r) => r.massId === d.massId)?.layout.planes.find((pl) => pl.key === d.planeKey)
      if (!body || !plane || Math.max(...body.storeys) !== storey.storeyIndex) continue
      const alongX = Math.abs(d.front.end.x - d.front.start.x) >= Math.abs(d.front.end.z - d.front.start.z)
      const t = DORMER_FRONT_WALL_M
      // stated on its outer face; its material lies up the slope from it
      hosts.push(alongX ? { id: `${d.id}-front`, axis: 'X', at: round6(d.front.start.z - plane.downslope.z * (t / 2)), thicknessM: t, from: Math.min(d.front.start.x, d.front.end.x), to: Math.max(d.front.start.x, d.front.end.x) } : { id: `${d.id}-front`, axis: 'Z', at: round6(d.front.start.x - plane.downslope.x * (t / 2)), thicknessM: t, from: Math.min(d.front.start.z, d.front.end.z), to: Math.max(d.front.start.z, d.front.end.z) })
    }
    const doorById = new Map(storey.doors.map((d) => [d.id, d]))
    for (const run of runs) onDebug?.(`storey ${storey.storeyIndex} raw ${run.featureId} ${run.axis} at ${run.at} ${run.from}..${run.to} t ${run.thicknessM}`)
    const plan = planWallTopology(
      runs.map((run) => ({ id: run.featureId, axis: run.axis, at: run.at, from: run.from, to: run.to, thicknessM: run.thicknessM, pieces: run.pieces, doors: run.doors.map((d) => ({ id: d.id, from: Math.min(d.from, d.to), to: Math.max(d.from, d.to), widthM: d.widthM })), featureId: run.featureId })),
      hosts,
      { gapM },
    )
    for (const d of plan.decisions) {
      notes.push(`storey ${storey.storeyIndex}: ${d.kind.toLowerCase().replace(/_/g, ' ')} — ${d.detail}`)
      onDebug?.(`storey ${storey.storeyIndex} topology ${d.kind} ${d.detail}`)
    }
    for (const u of plan.unresolved) topology.unresolved.push({ storeyIndex: storey.storeyIndex, ...u })
    topology.decisions.push(...plan.decisions.map((d) => ({ storeyIndex: storey.storeyIndex, ...d })))
    for (const d of plan.dropped) dropped.push({ featureId: d.pieceId, why: d.why })
    for (const run of plan.runs) onDebug?.(`storey ${storey.storeyIndex} run ${run.id} ${run.axis} at ${run.at} ${run.from}..${run.to} t ${run.thicknessM} doors ${run.doors.map((d) => `${d.from}..${d.to}`).join(',')}`)
    // v3.53.8: a partition takes the height of the body it stands in. A run that enters an attached
    // body under a roof of its own is cut at that body's face: the part under a flat slab rises to the slab's soffit and
    // follows no roof, the part under the body's own pitched roof dies into that roof's planes; neither is capped by the
    // main roof, so no stretch of partition stands above a roof it is not under (WALL_NOT_UNDER_ROOF). Elsewhere the run
    // is emitted as before.
    // (on any storey that is the attached body's own top storey: a single-storey wing beside a two-storey house too)
    const ownRoofBodies = b.masses.filter((m) => m.storeys.includes(storey.storeyIndex) && storey.storeyIndex === Math.max(...m.storeys) && (b.attachedRoofs.some((r) => r.massId === m.id) || b.pitchedAttachedRoofs.some((r) => r.massId === m.id)) && !(b.planeRoofs ?? []).some((r) => r.massId === m.id || r.coversMassIds?.includes(m.id)))
    const flatBodies = ownRoofBodies
    // … and a run crossing from one plane roof's bodies into another's (a wing under a roof of its own beside the house's)
    // is cut where the roof changes, each stretch dying into the planes it stands under (005Y, below)
    const planeRoofOf = (m: MassV2): string | undefined => (b.planeRoofs ?? []).find((r) => r.massId === m.id || r.coversMassIds?.includes(m.id))?.massId
    const planeBodies = b.masses.filter((m) => m.storeys.includes(storey.storeyIndex) && storey.storeyIndex === Math.max(...m.storeys) && planeRoofOf(m) !== undefined && !flatBodies.includes(m))
    /** A stretch in a body under its own roof: a flat slab (no profile, the slab's soffit) or its own pitched planes. */
    type Piece = { id: string; from: number; to: number; height: number; flatMassId?: string; profile?: [string, string]; roofKey?: string; planeMassId?: string }
    // the wall a model keeps beside an opening at a wall's end
    const DOOR_END_M = 0.05
    const piecesOf = (run: (typeof plan.runs)[number]): Piece[] => {
      const inside = (m: (typeof flatBodies)[number], u: number): boolean => {
        const r = rectAt(m, storey.storeyIndex)
        const [lo, hi, a0, a1] = run.axis === 'X' ? [r.x0, r.x1, r.z0, r.z1] : [r.z0, r.z1, r.x0, r.x1]
        return run.at > a0 + 1e-6 && run.at < a1 - 1e-6 && u > lo + 1e-6 && u < hi - 1e-6
      }
      const cuts = new Set<number>([run.from, run.to])
      for (const m of [...flatBodies, ...planeBodies]) {
        const r = rectAt(m, storey.storeyIndex)
        for (const u of run.axis === 'X' ? [r.x0, r.x1] : [r.z0, r.z1]) if (u > run.from + 1e-6 && u < run.to - 1e-6) cuts.add(round6(u))
      }
      const ordered = [...cuts].sort((p, q) => p - q)
      const segments: Piece[] = []
      for (let k = 0; k + 1 < ordered.length; k += 1) {
        const mid = (ordered[k] + ordered[k + 1]) / 2
        const flat = flatBodies.find((m) => inside(m, mid))
        const plane = flat ? undefined : planeBodies.find((m) => inside(m, mid))
        const planeMassId = plane ? planeRoofOf(plane) : undefined
        const pitchedRoof = flat ? b.pitchedAttachedRoofs.find((r) => r.massId === flat.id) : undefined
        const roof = flat && !pitchedRoof ? b.attachedRoofs.find((r) => r.massId === flat.id) : undefined
        const piece: Piece = {
          id: run.id,
          from: ordered[k],
          to: ordered[k + 1],
          height,
          ...(flat && pitchedRoof ? { flatMassId: flat.id, height: round6(pitchedRoof.ridgeY - l.elevation + 0.5), profile: pitchedPlaneIds(flat.id) } : {}),
          ...(flat && roof ? { flatMassId: flat.id, height: round6(Math.min(height, roof.slabSoffitY - l.elevation)) } : {}),
          ...(planeMassId ? { planeMassId } : {}),
          // outside every body (a run's end reaching past a face): it belongs with the stretch beside it
          roofKey: flat ? `own:${flat.id}` : planeMassId ? `plane:${planeMassId}` : b.masses.some((m) => m.storeys.includes(storey.storeyIndex) && inside(m, mid)) ? '' : 'outside',
        }
        const last = segments[segments.length - 1]
        // a body with no roof of its own beside a plane-roofed one stays with that roof's stretch, as it always was
        const isPlane = (k?: string): boolean => !!k && k.startsWith('plane:')
        if (last && (last.roofKey === piece.roofKey || piece.roofKey === 'outside' || (piece.roofKey === '' && isPlane(last.roofKey)))) last.to = piece.to
        else if (last && (last.roofKey === 'outside' || (last.roofKey === '' && isPlane(piece.roofKey)))) segments[segments.length - 1] = { ...piece, from: last.from }
        else segments.push(piece)
      }
      // one roof over the whole run: emitted as before (a plane roof is found by the run's middle, below)
      if (segments.length <= 1) return [{ id: run.id, from: run.from, to: run.to, height: segments[0]?.height ?? height, ...(segments[0]?.flatMassId ? { flatMassId: segments[0].flatMassId } : {}), ...(segments[0]?.profile ? { profile: segments[0].profile } : {}) }]
      // a door in a stretch under the slab that starts (or ends) at the cut keeps its width: the cut moves the 5 cm a wall
      // keeps beside an opening into the neighbouring stretch, which only lowers 5 cm of partition there
      for (let k = 0; k + 1 < segments.length; k += 1) {
        const [lo, hi] = [segments[k], segments[k + 1]]
        if (!!lo.flatMassId === !!hi.flatMassId) continue
        const cut = lo.to
        for (const d of run.doors) {
          if (hi.flatMassId && d.from >= cut - 1e-6 && d.from < cut + DOOR_END_M) lo.to = hi.from = round6(Math.min(lo.to, d.from - DOOR_END_M))
          if (lo.flatMassId && d.to <= cut + 1e-6 && d.to > cut - DOOR_END_M) lo.to = hi.from = round6(Math.max(lo.to, d.to + DOOR_END_M))
        }
      }
      // the longest stretch outside every flat body keeps the run's id; the others are named for where they stand
      const keeper = segments.filter((x) => !x.flatMassId).sort((p, q) => q.to - q.from - (p.to - p.from))[0] ?? segments[0]
      // named for the roof they stand under; a second stretch under the same roof (the run passes another between) is numbered
      const used = new Set<string>([run.id])
      return segments.map((x, k) => {
        if (x === keeper) return x
        const base = `${run.id}-${x.flatMassId ? `under-${x.flatMassId}` : x.planeMassId ? `under-${x.planeMassId}` : `part-${k}`}`
        let id = base
        for (let n = 2; used.has(id); n += 1) id = `${base}-${n}`
        used.add(id)
        return { ...x, id }
      })
    }
    for (const run of plan.runs) {
      const half = run.thicknessM / 2
      const pieces = piecesOf(run)
      for (const piece of pieces) {
        const start = run.axis === 'X' ? { x: round6(piece.from), z: round6(run.at - half) } : { x: round6(run.at + half), z: round6(piece.from) }
        const end = run.axis === 'X' ? { x: round6(piece.to), z: round6(run.at - half) } : { x: round6(run.at + half), z: round6(piece.to) }
        // 005Y: a partition on the top storey of a body under a plane roof dies into its planes, as the ring does.
        const under = piece.planeMassId && pieces.length > 1 ? (b.planeRoofs ?? []).find((r) => r.massId === piece.planeMassId) : (b.planeRoofs ?? []).find((r) => {
          const mid = { x: (start.x + end.x) / 2, z: (start.z + end.z) / 2 }
          // v3.53.4: … and so does one in a body that stands under another body's roof (`coversMassIds`)
          return [r.massId, ...(r.coversMassIds ?? [])].some((id) => {
            const m = b.masses.find((x) => x.id === id)
            return !!m && storey.storeyIndex === Math.max(...m.storeys) && mid.x >= m.x0 - 1e-6 && mid.x <= m.x1 + 1e-6 && mid.z >= m.z0 - 1e-6 && mid.z <= m.z1 + 1e-6
          })
        })
        const topProfile = piece.profile ? { topProfile: { kind: 'FOLLOW_ROOF_PLANES' as const, planeIds: piece.profile } } : under && !piece.flatMassId ? { topProfile: { kind: 'FOLLOW_ROOF_PLANES' as const, planeIds: under.layout.planes.map((pl) => planeRoofPlaneId(under.massId, pl.key)) } } : {}
        push({ type: 'createWall', id: piece.id, levelId: l.id, start, end, thickness: round6(run.thicknessM), height: piece.height, baseOffset: 0, kind: 'INTERIOR', ...topProfile, materialId: MATERIALS_V2.partition }, run.featureId, 'walls')
        // a stretch under a flat slab is not one the main roof caps
        if (!piece.flatMassId) emittedInteriorByStorey.set(storey.storeyIndex, [...(emittedInteriorByStorey.get(storey.storeyIndex) ?? []), piece.id])
        if (piece.id === run.id) for (const p of run.pieces) if (p !== run.id) bindings.push({ featureId: p, objectId: run.id, objectKind: 'walls', commandIndex: program.length - 1 })
        // v3.51 C1b: under the storey above, a partition's height is the storey less the slab band, as derived as that band is
        evidence(piece.id, 'SOURCE_DERIVED', `${run.pieces.length} piece${run.pieces.length === 1 ? '' : 's'} of partition ink on the plan${run.doors.length > 0 ? ` with ${run.doors.length} door gap${run.doors.length === 1 ? '' : 's'}` : ''}`, { height: isTop || b.slabThicknessBasis === 'SECTION_CLEAR_HEIGHT' ? 'SOURCE_DERIVED' : 'ASSUMED_FOR_RENDERING' })
        // v3.53.8: a door belongs to the stretch that holds most of it; a stub is left only at the run's own ends — a cut
        // between two stretches is wall on both sides, and a door across it is moved into its stretch, its width kept
        const share = (x: (typeof run.doors)[number], q: Piece): number => Math.min(x.to, q.to) - Math.max(x.from, q.from)
        const ownDoors = pieces.length === 1 ? run.doors : run.doors.filter((x) => pieces.every((q) => share(x, q) <= share(x, piece) + 1e-9) && pieces.find((q) => share(x, q) >= share(x, piece) - 1e-9) === piece)
        for (const d of ownDoors) {
          // A door needs wall on both sides of it: a gap at a trimmed end (a block jamb) is narrowed to leave a stub.
          const runLength = round6(piece.to - piece.from)
          const stubFrom = piece.from <= run.from + 1e-9 ? 0.06 : DOOR_END_M
          const stubTo = piece.to >= run.to - 1e-9 ? 0.06 : DOOR_END_M
          const inside = pieces.length === 1 ? d.from - piece.from : Math.min(Math.max(d.from - piece.from, 0), runLength - stubTo - d.widthM)
          const offset = round6(Math.max(stubFrom, inside))
          const width = round6(Math.min(d.widthM, runLength - stubTo - offset))
          if (width < 0.5 || offset + width > runLength - Math.min(0.05, stubTo) + 1e-9) continue
          const source = doorById.get(d.id)
          // B1: an interior door is the module at the place the plan's partition gap gives, between the rooms on either side
          const between = storey.rooms.filter((room) => room.doorIds.includes(d.id)).map((room) => (room.label ? `${room.label} (${room.id})` : room.id))
          push({ type: 'cutOpening', id: d.id, wallId: piece.id, kind: 'DOOR', offset, sill: 0, width, height: Math.min(CONVENTIONS.doorHeight, round6(piece.height - 0.1)) }, d.id, 'openings')
          push({ type: 'placeDoor', id: `${d.id}-leaf`, openingId: d.id, frameDepth: round6(Math.min(0.1, run.thicknessM * 0.6)), frameInset: 0.01, leafThickness: round6(Math.min(0.045, run.thicknessM * 0.3)), usage: 'INTERIOR', materialId: MATERIALS_V2.timber }, d.id, 'doors')
          evidence(d.id, 'SOURCE_DERIVED', `${source?.why ?? 'a door gap in the partition ink'}${between.length > 0 ? `; between ${between.join(' and ')}` : ''}`, { height: 'ASSUMED_FOR_RENDERING' })
        }
      }
    }
    for (const room of storey.rooms) {
      if (room.polygon.length < 4) continue
      push({ type: 'createRoom', id: room.id, levelId: l.id, polygon: room.polygon, ...(room.holes && room.holes.length > 0 ? { holes: room.holes } : {}), ...(room.label ? { usage: room.label } : {}) }, room.id, 'rooms')
      evidence(room.id, room.number ? 'SOURCE_CORROBORATED' : 'SOURCE_DERIVED', room.why)
    }
  }

  // --- roofs -------------------------------------------------------------------
  /**
   * The verge boards, as the main roof's own edge members: vertical depth
   * from the member's perpendicular width at the pitch, depth along the
   * ridge from the closure (the depth of the frame's returns). A gable read
   * at one end only takes its board at that end.
   */
  function vergeMembers(): { edgeMembers?: { verge: { width: number; depth: number; materialId: string; ends: Array<{ side: 'MIN_X' | 'MAX_X' | 'MIN_Z' | 'MAX_Z'; width: number; depth: number }>; cap: { thickness: number } } } } {
    const roof = b.mainRoof
    if (!roof || b.verges.length === 0) return {}
    const cos = Math.cos((roof.pitchDeg * Math.PI) / 180)
    const ends = b.verges.map((v) => ({ side: (roof.ridgeAxis === 'Z' ? (v.side === 'FRONT' || v.side === 'WEST' ? 'MIN_Z' : 'MAX_Z') : v.side === 'FRONT' || v.side === 'WEST' ? 'MIN_X' : 'MAX_X') as 'MIN_X' | 'MAX_X' | 'MIN_Z' | 'MAX_Z', width: round6((v.member.widthM ?? 0.5) / cos), depth: round6(v.depthM) }))
    const first = ends[0]
    // AUDIT-1TO1 A1: a gable frame's top is under the roof covering (the covering runs to the gable plane; a
    // flashing caps the board), so the board takes a covering cap in the roof's material. The cap's thickness is a
    // display assumption (VERGE_CAP_M); that the covering reaches the gable plane is the frame's reading itself.
    return { edgeMembers: { verge: { width: first.width, depth: first.depth, materialId: MATERIALS_V2.member, ends, cap: { thickness: VERGE_CAP_M } } } }
  }
  if (b.mainRoof && mainCut) {
    // N8-03C: the main gable as its planes, the slope a wing runs over cut back to the wing's valleys (`valley-cut.ts`)
    const roof = b.mainRoof
    const l = levelOf(Math.max(...(b.masses.find((m) => m.id === roof.massId)?.storeys ?? [0])))
    const interiorTop = l ? emittedInteriorByStorey.get(l.index) ?? [] : []
    for (const pl of mainCut.planes) {
      push({ type: 'createRoofPlane', id: pl.id, levelId: l?.id ?? 'lvl-0', boundary: pl.boundary, datum: pl.datum, pitchDeg: pl.pitchDeg, downslope: pl.downslope, thickness: pl.thicknessM, materialId: MATERIALS_V2.roof }, roof.featureId, 'roofPlanes')
      evidence(pl.id, roof.provenance, `one ${pl.side === 'LOW' ? 'low' : 'high'} slope of the ${roof.pitchDeg}° main gable on the authority of ${roof.authority.toLowerCase().replace(/_/g, ' ')}; ${roof.coversZonesWhy}; ${mainCut.why}`, { footprint: roof.coversZones ? 'SOURCE_CORROBORATED' : 'SOURCE_DERIVED', boundary: 'SOURCE_DERIVED' })
    }
    // each crease stated with its segment: a wing's plane also runs along the main wall under the main eave
    for (const r of mainCut.ridges) push({ type: 'connectRoofPlanes', id: r.id, kind: 'RIDGE', planeIds: [r.low, r.high], segment: { start: r.start, end: r.end } }, roof.featureId, 'roofEdges')
    for (const v of mainCut.valleys) push({ type: 'connectRoofPlanes', id: v.id, kind: 'VALLEY', planeIds: [v.mainPlaneId, v.wingPlaneId], segment: { start: v.start, end: v.end } }, roof.featureId, 'roofEdges')
    for (const e of mainCut.eaves) push({ type: 'createRoofEdge', id: e.id, kind: 'EAVE', planeId: e.planeId, start: e.start, end: e.end }, roof.featureId, 'roofEdges')
    for (const e of mainCut.verges) push({ type: 'createRoofEdge', id: e.id, kind: 'VERGE', planeId: e.planeId, start: e.start, end: e.end }, roof.featureId, 'roofEdges')
    // the walls the gable caps die into its planes; one standing under a wing's cut dies into the wing's planes there
    const mainIds = mainCut.planes.map((p) => p.id)
    const wingIds = [...new Set(mainCut.valleys.map((v) => v.massId))].flatMap((id) => pitchedPlaneIds(id))
    for (const wallId of [...capWallIds, ...interiorTop]) {
      const w = emittedWallLines.get(wallId)
      const crosses = !!w && segmentCrossesNotch(w.a, w.b, mainCut)
      push({ type: 'setProperty', targetId: wallId, property: 'topProfile', value: { kind: 'FOLLOW_ROOF_PLANES', planeIds: crosses ? [...mainIds, ...wingIds] : mainIds } })
    }
  } else if (b.mainRoof) {
    const roof = b.mainRoof
    const l = levelOf(Math.max(...(b.masses.find((m) => m.id === roof.massId)?.storeys ?? [0])))
    const interiorTop = l ? emittedInteriorByStorey.get(l.index) ?? [] : []
    if (mainCutRefusal) notes.push(`the main gable is built whole: ${mainCutRefusal}`)
    push(
      {
        type: 'createRoof',
        id: 'roof-main',
        levelId: l?.id ?? 'lvl-0',
        kind: 'GABLE',
        footprint: { minX: roof.footprint.x0, maxX: roof.footprint.x1, minZ: roof.footprint.z0, maxZ: roof.footprint.z1 },
        eaveOffset: round6(roof.eaveY - (l?.elevation ?? 0)),
        pitchDeg: roof.pitchDeg,
        ridgeAxis: roof.ridgeAxis,
        overhang: roof.eaves?.overhangM ?? 0,
        thickness: roof.thicknessM,
        ...vergeMembers(),
        materialId: MATERIALS_V2.roof,
        capWallIds: [...capWallIds, ...interiorTop],
      },
      roof.featureId,
      'roofs',
    )
    for (const v of b.verges) bindings.push({ featureId: v.featureId, objectId: 'roof-main', objectKind: 'roofs', commandIndex: program.length - 1 })
    evidence('roof-main', roof.provenance, `${roof.pitchDeg}° gable on the authority of ${roof.authority.toLowerCase().replace(/_/g, ' ')}; ${roof.coversZonesWhy}${b.verges.length > 0 ? `; verge boards along both rakes, ${b.verges.map((v) => `${v.side.toLowerCase()} ${(v.member.widthM ?? 0).toFixed(2)} m wide by ${v.depthM.toFixed(2)} m deep`).join(', ')}` : ''}${roof.eaves ? `; eaves ${roof.eaves.overhangM.toFixed(2)} m past the walls: ${roof.eaves.why}; the gable ends project as far, which no source states` : ''}`, { footprint: roof.coversZones ? 'SOURCE_CORROBORATED' : 'SOURCE_DERIVED', ...(roof.eaves ? { overhang: roof.eaves.provenance, 'overhang.gableEnds': 'ASSUMED_FOR_RENDERING' } : {}), ...(b.verges.length > 0 ? { 'edgeMembers.verge': b.verges.every((v) => v.depthProvenance === 'SOURCE_DERIVED') ? 'SOURCE_DERIVED' : 'IMAGE_METRIC_REGISTERED' } : {}) })
  }
  for (const r of b.attachedRoofs) {
    const mass = b.masses.find((m) => m.id === r.massId)
    const l = levelOf(Math.max(...(mass?.storeys ?? [0])))
    // The plate bears into the walls that carry it (to their centreline); the
    // head that edges it over the zone in front is its own fascia member.
    const half = round6((mass ? tOf(mass) : b.wallThicknessM) / 2)
    const head = b.portalHeads.find((p) => p.massId === r.massId)
    const fascia = head && mass ? { sides: ['MIN_Z' as const], topOffset: round6(head.y1 - r.slabTopY), height: round6(head.y1 - head.y0), depth: round6(mass.z0 - r.footprint.z0), materialId: MATERIALS_V2.dark } : undefined
    // N8-02B: over a side where the host's one wall stands, the plate runs to that wall's face, bearing on nothing more
    const topSegs = mass && l ? segmentsOf(mass, l.index) : undefined
    const sharedAt = (side: PartySide): number | undefined => {
      const p = topSegs?.[side].find((x) => x.kind === 'NONE')?.party
      return p ? partyFarFace(p) : undefined
    }
    const footprint = { minX: sharedAt('WEST') ?? r.footprint.x0, maxX: sharedAt('EAST') ?? r.footprint.x1, minZ: sharedAt('FRONT') ?? r.footprint.z0, maxZ: sharedAt('REAR') ?? r.footprint.z1 }
    const plateInset = { minX: sharedAt('WEST') !== undefined ? 0 : half, maxX: sharedAt('EAST') !== undefined ? 0 : half, minZ: sharedAt('FRONT') !== undefined ? 0 : half, maxZ: sharedAt('REAR') !== undefined ? 0 : half }
    push(
      {
        type: 'createRoof',
        id: `roof-${r.massId}`,
        levelId: l?.id ?? 'lvl-0',
        kind: 'FLAT',
        footprint,
        eaveOffset: round6(r.slabTopY - (l?.elevation ?? 0)),
        overhang: 0,
        thickness: round6(Math.max(0.12, r.slabTopY - r.slabSoffitY)),
        ...(fascia && fascia.depth > 0.05 ? { edgeMembers: { fascia } } : {}),
        plateInset,
        materialId: MATERIALS_V2.roof,
        // Its returns under the head, and the partitions of its top storey, die into the plate.
        capWallIds: [...(returnsUnderAttached.get(r.massId) ?? []), ...(l ? (emittedInteriorByStorey.get(l.index) ?? []).filter((id) => id.startsWith(`${r.massId}-iwall-`)) : []), ...(platePocketCaps.get(r.massId) ?? [])],
      },
      r.featureId,
      'roofs',
    )
    if (head) bindings.push({ featureId: head.featureId, objectId: `roof-${r.massId}`, objectKind: 'roofs', commandIndex: program.length - 1 })
    evidence(`roof-${r.massId}`, r.provenance, `${r.reading ? r.reading.why : 'no section draws this roof; its height is the storey height'}${head ? `; its edge over the zone is the portal head, ${head.why}` : ''}`, { eaveOffset: r.reading ? 'SOURCE_EXACT' : 'ASSUMED_FOR_RENDERING', ...(head ? { 'edgeMembers.fascia': head.provenance } : {}) })
  }

  // A pitched roof over an attached body: two planes, their ridge, their free
  // edges, and — where the ridge runs into the main roof — the valleys along
  // which the planes stop on the main slope.
  for (const r of b.pitchedAttachedRoofs) {
    const mass = b.masses.find((m) => m.id === r.massId)
    const l = levelOf(Math.max(...(mass?.storeys ?? [0])))
    if (!mass || !l) continue
    const [lowId, highId] = pitchedPlaneIds(r.massId)
    const idOf = (key: 'LOW' | 'HIGH'): string => (key === 'LOW' ? lowId : highId)
    push({ type: 'connectRoofPlanes', id: `roof-${r.massId}-ridge`, kind: 'RIDGE', planeIds: [lowId, highId] }, r.featureId, 'roofEdges')
    for (const e of r.layout.eaves) push({ type: 'createRoofEdge', id: `roof-${r.massId}-${e.kind === 'EAVE' ? 'eave' : 'abutment'}-${e.key.toLowerCase()}`, kind: e.kind, planeId: idOf(e.key), start: e.start, end: e.end }, r.featureId, 'roofEdges')
    for (const e of r.layout.verges) push({ type: 'createRoofEdge', id: `roof-${r.massId}-verge-${e.key.toLowerCase()}-${Math.round((r.ridgeAxis === 'Z' ? e.start.z : e.start.x) * 1000)}`, kind: 'VERGE', planeId: idOf(e.key), start: e.start, end: e.end }, r.featureId, 'roofEdges')
    // The planes carry on the body's walls; where they run over the main roof they meet it along the valleys.
    const ring = `ring-${mass.id}-${l.index}`
    for (const plane of r.layout.planes) {
      const wall = r.ridgeAxis === 'Z' ? (plane.key === 'LOW' ? `${ring}-w3` : `${ring}-w1`) : plane.key === 'LOW' ? `${ring}-w0` : `${ring}-w2`
      if (wall !== `${ring}-w${openIndex(mass)}` && emittedWalls.has(wall)) push({ type: 'createRelationship', kind: 'SUPPORTED_BY', from: idOf(plane.key), to: wall, note: 'the plane bears on the wall under its eave' })
      const cutHost = mainCut?.valleys.find((v) => v.wingPlaneId === idOf(plane.key))?.mainPlaneId
      if (r.layout.join.kind === 'VALLEY' && (b.mainRoof || r.joinRoofId)) push({ type: 'createRelationship', kind: 'INTERSECTS', from: idOf(plane.key), to: r.joinRoofId ?? cutHost ?? 'roof-main', note: `a valley: ${r.layout.join.why}` })
    }
    for (const plane of r.layout.planes) {
      evidence(idOf(plane.key), r.provenance, `${r.form.why}; ${r.layout.join.why}`, { pitchDeg: r.pitchSource === 'STATED' ? 'SOURCE_DERIVED' : 'IMAGE_METRIC_REGISTERED', boundary: 'SOURCE_DERIVED' })
    }
  }

  // 005X-N1: a plane roof: its ridge, its hips, its free edges, each plane on the wall under its eave.
  for (const r of b.planeRoofs ?? []) {
    const mass = b.masses.find((m) => m.id === r.massId)
    const l = levelOf(Math.max(...(mass?.storeys ?? [0])))
    if (!mass || !l) continue
    const idOf = (key: PlaneRoofKey): string => planeRoofPlaneId(r.massId, key)
    if (r.layout.planes.length === 1) {
      push({ type: 'createRoofEdge', id: `roof-${r.massId}-abutment`, kind: 'ABUTMENT', planeId: idOf(r.layout.planes[0].key), start: r.layout.ridge[0], end: r.layout.ridge[1] }, r.featureId, 'roofEdges')
    }
    for (const j of r.layout.joins) push({ type: 'connectRoofPlanes', id: `roof-${r.massId}-${j.kind.toLowerCase()}-${j.keys.map((k) => k.toLowerCase().replace('_', '-')).join('-')}`, kind: j.kind, planeIds: [idOf(j.keys[0]), idOf(j.keys[1])] }, r.featureId, 'roofEdges')
    for (const e of r.layout.eaves) push({ type: 'createRoofEdge', id: `roof-${r.massId}-eave-${e.key.toLowerCase().replace('_', '-')}`, kind: 'EAVE', planeId: idOf(e.key), start: e.start, end: e.end }, r.featureId, 'roofEdges')
    for (const e of r.layout.verges) push({ type: 'createRoofEdge', id: `roof-${r.massId}-verge-${e.key.toLowerCase()}-${Math.round((r.ridgeAxis === 'Z' ? e.start.z : e.start.x) * 1000)}`, kind: 'VERGE', planeId: idOf(e.key), start: e.start, end: e.end }, r.featureId, 'roofEdges')
    const ring = `ring-${mass.id}-${l.index}`
    // the wall each plane bears on: the slopes on the walls along the ridge, an end plane on the end wall under it
    const wallOf: Record<PlaneRoofKey, string> = r.ridgeAxis === 'Z' ? { LOW: `${ring}-w3`, HIGH: `${ring}-w1`, END_MIN: `${ring}-w0`, END_MAX: `${ring}-w2` } : { LOW: `${ring}-w0`, HIGH: `${ring}-w2`, END_MIN: `${ring}-w3`, END_MAX: `${ring}-w1` }
    for (const plane of r.layout.planes) {
      if (wallOf[plane.key] !== `${ring}-w${openIndex(mass)}` && emittedWalls.has(wallOf[plane.key])) push({ type: 'createRelationship', kind: 'SUPPORTED_BY', from: idOf(plane.key), to: wallOf[plane.key], note: 'the plane bears on the wall under its eave' })
      evidence(idOf(plane.key), r.provenance, r.why, { pitchDeg: r.provenance, boundary: r.provenance })
    }
  }

  // v3.53: dormers, each in the plane of its body's plane roof that carries it; the DSL lays it out and cuts the host
  for (const d of b.dormers ?? []) {
    const roof = (b.planeRoofs ?? []).find((r) => r.massId === d.massId)
    if (!roof || !roof.layout.planes.some((pl) => pl.key === d.planeKey)) {
      notes.push(`${d.id}: ${d.massId} has no roof plane ${d.planeKey.toLowerCase()} to carry a dormer: not built`)
      continue
    }
    push({ type: 'createDormer', id: d.id, hostPlaneId: planeRoofPlaneId(d.massId, d.planeKey), dormerType: d.type, front: d.front, eaveY: round6(d.eaveY), ...(d.ridgeY !== undefined ? { ridgeY: round6(d.ridgeY) } : {}), ...(d.shedPitchDeg !== undefined ? { shedPitchDeg: d.shedPitchDeg } : {}), wallMaterialId: MATERIALS_V2.wall, roofMaterialId: MATERIALS_V2.roof, ...(d.window ? { window: { width: round6(d.window.width), height: round6(d.window.height), materialId: MATERIALS_V2.glass } } : {}) }, d.featureId, 'assemblies')
    evidence(d.id, d.provenance, d.why)
  }
  // v3.53: a roof over an open area: a flat plate at its underside, on the posts that carry it; no walls
  for (const c of b.canopies ?? []) {
    const l = levelOf(0)
    if (!l) continue
    if (c.plate !== false) push({ type: 'createRoof', id: c.id, levelId: l.id, kind: 'FLAT', footprint: { minX: c.rect.x0, maxX: c.rect.x1, minZ: c.rect.z0, maxZ: c.rect.z1 }, eaveOffset: round6(c.undersideY + c.thicknessM - l.elevation), overhang: 0, thickness: c.thicknessM, materialId: MATERIALS_V2.roof }, c.featureId, 'roofs')
    c.posts.forEach((p, i) => push({ type: 'createColumn', id: `${c.id}-post-${i}`, levelId: l.id, role: 'POST', base: { x: round6(p.x), z: round6(p.z) }, baseOffset: 0, height: round6(c.undersideY - l.elevation), width: round6(p.widthM ?? 0.2), depth: round6(p.depthM ?? 0.2), hostId: c.plate === false && c.hostId ? c.hostId : c.id, materialId: p.widthM !== undefined ? MATERIALS_V2.wall : MATERIALS_V2.member }, c.featureId, 'linearSolids'))
    if (c.plate !== false) evidence(c.id, c.provenance, c.why)
    else c.posts.forEach((_p, i) => evidence(`${c.id}-post-${i}`, c.provenance, c.why))
  }

  // --- balconies, railings, terraces -------------------------------------------
  // Portal heads and verges are the roofs' own edge members (above); nothing here stands proud as a loose bar.
  for (const bal of b.balconies) {
    const l = levelOf(bal.storeyIndex)
    if (!l) continue
    push({ type: 'createBalcony', id: bal.id, levelId: l.id, kind: bal.kind, footprint: { minX: bal.x0, maxX: bal.x1, minZ: bal.z0, maxZ: bal.z1 }, topOffset: round6(bal.topY - l.elevation), thickness: bal.thicknessM, materialId: bal.kind === 'TERRACE' ? MATERIALS_V2.slab : MATERIALS_V2.dark }, bal.featureId, 'balconies')
    evidence(bal.id, bal.provenance, `${bal.why}${bal.ends ? `; ends: ${bal.ends.map((e) => `${e.kind.toLowerCase()} at ${e.at.toFixed(2)}`).join(', ')}` : ''}`)
  }
  for (const r of b.railings) {
    const l = levelOf(r.storeyIndex)
    if (!l) continue
    push({ type: 'createRailing', id: r.id, levelId: l.id, start: r.start, end: r.end, ...(r.path ? { path: r.path } : {}), baseOffset: round6(r.baseY - l.elevation), height: r.heightM, postSpacing: 1.0, infill: 'GLASS', ...(r.hostId ? { hostId: r.hostId } : {}), materialId: MATERIALS_V2.glass }, r.featureId, 'railings')
    evidence(r.id, r.provenance, r.why, r.path ? { path: 'SOURCE_DERIVED' } : undefined)
  }
  for (const t of b.terraces) {
    const l = levelOf(t.storeyIndex)
    if (!l) continue
    const hostWallIds = t.massIds.flatMap((mid) => {
      const mass = b.masses.find((m) => m.id === mid)
      const side = t.side === 'WEST' ? 'WEST' : t.side === 'EAST' ? 'EAST' : t.side
      return mass ? wallsOnSide(mass, t.storeyIndex, side) : [ringWallId(mid, t.storeyIndex, side)]
    })
    push({ type: 'createTerrace', id: t.id, levelId: l.id, polygon: t.polygon, topOffset: round6(t.topY - l.elevation), thickness: t.thicknessM, surface: t.surface, edge: t.edge, hostWallIds, materialId: MATERIALS_V2.terrace }, t.featureId, 'terraces')
    evidence(t.id, t.provenance, t.why, { thickness: b.terrainY === undefined ? 'ASSUMED_FOR_RENDERING' : 'SOURCE_DERIVED' })
  }

  // 005Y-N7 (C): a pergola: a post at each square the plan draws, beams round the frame through them
  for (const pg of b.pergolas ?? []) {
    const l = levelOf(0)
    if (!l) continue
    pg.posts.forEach((p, i) => {
      push({ type: 'createColumn', id: `${pg.id}-post-${i}`, levelId: l.id, role: 'PERGOLA_POST', base: { x: round6((p.x0 + p.x1) / 2), z: round6((p.z0 + p.z1) / 2) }, baseOffset: 0, height: round6(pg.topY - l.elevation), width: round6(Math.max(0.12, p.x1 - p.x0)), depth: round6(Math.max(0.12, p.z1 - p.z0)), materialId: MATERIALS_V2.timber }, pg.featureId, 'linearSolids')
    })
    pergolaBeams(pg.rect, pg.topY).forEach((beam, i) => {
      push({ type: 'createBeam', id: `${pg.id}-beam-${i}`, levelId: l.id, role: 'PERGOLA_BEAM', start: beam.start, end: beam.end, width: PERGOLA_BEAM_ASSUMED.width, depth: PERGOLA_BEAM_ASSUMED.depth, materialId: MATERIALS_V2.timber }, pg.featureId, 'linearSolids')
    })
    evidence(`${pg.id}-post-0`, 'SOURCE_DERIVED', pg.why, { height: 'ASSUMED_FOR_RENDERING' })
  }

  // --- chimneys and rooflights ---------------------------------------------------
  for (const c of b.chimneys) {
    const l = levelOf(0)
    const planeRoof = b.planeRoofs?.[0]
    const top = c.topY ?? (b.mainRoof ? b.mainRoof.ridgeY - 0.1 : planeRoof ? planeRoof.ridgeY - 0.1 : 0)
    push({ type: 'placeChimney', id: c.id, levelId: l?.id ?? 'lvl-0', footprint: { minX: c.x0, maxX: c.x1, minZ: c.z0, maxZ: c.z1 }, baseOffset: 0, height: round6(top - (l?.elevation ?? 0)), materialId: MATERIALS_V2.chimney }, c.featureId, 'chimneys')
    if (b.mainRoof) {
      // The model cuts a penetration strictly within one slope; a stack that
      // straddles the ridge pierces both, so it is placed through the roof
      // without a cut and the fact is noted rather than the footprint bent.
      const roof = b.mainRoof
      const across: [number, number] = roof.ridgeAxis === 'Z' ? [c.x0, c.x1] : [c.z0, c.z1]
      const straddles = roof.kind === 'GABLE' && across[0] < roof.ridgeAt + 0.01 && across[1] > roof.ridgeAt - 0.01
      const cornersOf = [{ x: c.x0, z: c.z0 }, { x: c.x1, z: c.z0 }, { x: c.x1, z: c.z1 }, { x: c.x0, z: c.z1 }]
      // N8-03C: a main gable stated as planes takes the cut plumb in the one plane that holds the whole stack
      const cutPlane = mainCut?.planes.find((pl) => cornersOf.every((q) => insidePolygon(q, pl.boundary)))
      if (straddles) notes.push(`${c.id} straddles the ridge at ${roof.ridgeAt}: placed through the roof without a penetration cut, which the model confines to one slope`)
      else if (mainCut && !cutPlane) notes.push(`${c.id} stands across an edge of the main gable's planes: placed through it without a penetration cut, which a plane confines to itself`)
      else push({ type: 'cutRoofOpening', id: `${c.id}-pen`, roofId: cutPlane?.id ?? 'roof-main', kind: 'PENETRATION', footprint: { minX: c.x0, maxX: c.x1, minZ: c.z0, maxZ: c.z1 }, ...(cutPlane ? { cut: 'VERTICAL' as const } : {}), throughId: c.id }, c.featureId, 'roofOpenings')
    } else if (planeRoof) {
      // 005Y-N1: under a plane roof the penetration is cut plumb in the one plane that holds the whole stack (a plane
      // takes vertical cuts only); a stack over a hip or the ridge is placed through without a cut, and noted.
      const corners = [{ x: c.x0, z: c.z0 }, { x: c.x1, z: c.z0 }, { x: c.x1, z: c.z1 }, { x: c.x0, z: c.z1 }]
      const plane = planeRoof.layout.planes.find((pl) => corners.every((q) => insidePolygon(q, pl.boundary)))
      if (plane) push({ type: 'cutRoofOpening', id: `${c.id}-pen`, roofId: planeRoofPlaneId(planeRoof.massId, plane.key), kind: 'PENETRATION', footprint: { minX: c.x0, maxX: c.x1, minZ: c.z0, maxZ: c.z1 }, cut: 'VERTICAL', throughId: c.id }, c.featureId, 'roofOpenings')
      else notes.push(`${c.id} stands over a hip or the ridge of the plane roof: placed through it without a penetration cut, which a plane confines to itself`)
    }
    // 005Y-N3 (H4): a stack under an attached body's pitched roof — over the garage, or in the valley where that roof
    // runs onto the main slope — passes through that plane too: cut plumb in the plane that holds the whole stack.
    const stackCorners = [{ x: c.x0, z: c.z0 }, { x: c.x1, z: c.z0 }, { x: c.x1, z: c.z1 }, { x: c.x0, z: c.z1 }]
    for (const r of b.pitchedAttachedRoofs) {
      const [lowId, highId] = pitchedPlaneIds(r.massId)
      const touched = r.layout.planes.filter((pl) => stackCorners.some((q) => insidePolygon(q, pl.boundary)))
      const whole = touched.find((pl) => stackCorners.every((q) => insidePolygon(q, pl.boundary)))
      if (whole) push({ type: 'cutRoofOpening', id: `${c.id}-pen-${r.massId}`, roofId: whole.key === 'LOW' ? lowId : highId, kind: 'PENETRATION', footprint: { minX: c.x0, maxX: c.x1, minZ: c.z0, maxZ: c.z1 }, cut: 'VERTICAL', throughId: c.id }, c.featureId, 'roofOpenings')
      else if (touched.length > 0) notes.push(`${c.id} stands across the ridge or an edge of the roof over ${r.massId}: placed through it without a penetration cut, which a plane confines to itself`)
    }
    // A stack the plan draws running into an outer wall it stands against is built into that wall: said, not moved.
    for (const m of b.masses) {
      for (const storey of m.storeys) {
        const r = rectAt(m, storey)
        const t = tOf(m)
        for (const side of ['FRONT', 'EAST', 'REAR', 'WEST'] as const) {
          const w = side === 'FRONT' ? { x0: r.x0, x1: r.x1, z0: r.z0, z1: r.z0 + t } : side === 'REAR' ? { x0: r.x0, x1: r.x1, z0: r.z1 - t, z1: r.z1 } : side === 'WEST' ? { x0: r.x0, x1: r.x0 + t, z0: r.z0, z1: r.z1 } : { x0: r.x1 - t, x1: r.x1, z0: r.z0, z1: r.z1 }
          const dx = Math.min(w.x1, c.x1) - Math.max(w.x0, c.x0)
          const dz = Math.min(w.z1, c.z1) - Math.max(w.z0, c.z0)
          const into = sideWalls.get(`${m.id}:${storey}:${side}`)?.find((x) => Math.min(x.to, side === 'FRONT' || side === 'REAR' ? c.x1 : c.z1) - Math.max(x.from, side === 'FRONT' || side === 'REAR' ? c.x0 : c.z0) > 0.01)?.id ?? (sideWalls.has(`${m.id}:${storey}:${side}`) ? undefined : ringWallId(m.id, storey, side))
          if (dx > 0.01 && dz > 0.01 && into) push({ type: 'createRelationship', kind: 'OVERLAPS_INTENTIONALLY', from: c.id, to: into, note: `the plan draws the stack's block ${Math.min(dx, dz).toFixed(2)} m into this wall: built into it` })
        }
      }
    }
    evidence(c.id, c.provenance, c.why, { height: c.topY === undefined ? 'ASSUMED_FOR_RENDERING' : 'IMAGE_METRIC_REGISTERED' })
  }
  for (const r of b.rooflights) {
    if (r.planeId) {
      // 005X-N1: in a plane of a plane roof, cut plumb (a plane takes vertical cuts only)
      const footprint = r.ridgeAxis === 'Z' ? { minX: Math.min(r.slopeFrom, r.slopeTo), maxX: Math.max(r.slopeFrom, r.slopeTo), minZ: r.alongFrom, maxZ: r.alongTo } : { minX: r.alongFrom, maxX: r.alongTo, minZ: Math.min(r.slopeFrom, r.slopeTo), maxZ: Math.max(r.slopeFrom, r.slopeTo) }
      push({ type: 'cutRoofOpening', id: r.id, roofId: r.planeId, kind: 'ROOFLIGHT', footprint, cut: 'VERTICAL' }, r.featureId, 'roofOpenings')
      push({ type: 'placeRooflight', id: `${r.id}-unit`, roofOpeningId: r.id, materialId: MATERIALS_V2.glass }, r.featureId, 'rooflights')
      evidence(r.id, r.provenance, r.why)
      continue
    }
    if (!b.mainRoof) continue
    const along: [number, number] = [r.alongFrom, r.alongTo]
    const slope: [number, number] = [Math.min(r.slopeFrom, r.slopeTo), Math.max(r.slopeFrom, r.slopeTo)]
    const footprint = b.mainRoof.ridgeAxis === 'Z' ? { minX: slope[0], maxX: slope[1], minZ: along[0], maxZ: along[1] } : { minX: along[0], maxX: along[1], minZ: slope[0], maxZ: slope[1] }
    // N8-03C: in a main gable stated as planes, cut plumb in the plane that holds it (a plane takes vertical cuts only)
    const corners = [{ x: footprint.minX, z: footprint.minZ }, { x: footprint.maxX, z: footprint.minZ }, { x: footprint.maxX, z: footprint.maxZ }, { x: footprint.minX, z: footprint.maxZ }]
    const cutPlane = mainCut?.planes.find((pl) => corners.every((q) => insidePolygon(q, pl.boundary)))
    if (mainCut && !cutPlane) {
      notes.push(`${r.id} lies across an edge of the main gable's planes: not cut`)
      continue
    }
    push({ type: 'cutRoofOpening', id: r.id, roofId: cutPlane?.id ?? 'roof-main', kind: 'ROOFLIGHT', footprint, cut: cutPlane ? 'VERTICAL' : 'NORMAL_TO_ROOF' }, r.featureId, 'roofOpenings')
    push({ type: 'placeRooflight', id: `${r.id}-unit`, roofOpeningId: r.id, materialId: MATERIALS_V2.glass }, r.featureId, 'rooflights')
    evidence(r.id, r.provenance, r.why)
  }

  // --- exterior openings ------------------------------------------------------------
  // N7-FIX-01 (D-3): a frame sits in the wall that hosts it — a body built with walls thinner than the house's takes its
  // frames from its own walls, never from the house's thickness
  const cutAndFill = (o: OpeningV2, wallId: string, offset: number, reversed: boolean, l: { elevation: number }, hostT: number): void => {
    const sill = round6(Math.max(0, o.sillY - l.elevation))
    const nearIsTall = o.tallEdge === undefined ? true : (o.tallEdge === 'LOW') !== reversed
    const heightNear = round6(Math.max(0.3, (nearIsTall || o.headFarY === undefined ? o.headY : o.headFarY) - o.sillY))
    const heightFar = o.headFarY === undefined ? undefined : round6(Math.max(0.3, (nearIsTall ? o.headFarY : o.headY) - o.sillY))
    const kind = o.family === 'WINDOW' || o.family === 'MULTI_PANEL_GLAZING' ? 'WINDOW' : 'DOOR'
    // A door leaf hangs from a level head: on a gable end a door is cut level at the low end of the rake, where a
    // window follows the roof.
    const raked = heightFar !== undefined && o.profile === 'RAKED_SINGLE'
    const levelDoor = raked && kind === 'DOOR'
    const height = levelDoor && heightFar !== undefined ? Math.min(heightNear, heightFar) : heightNear
    // 005Y-N5: the end of the wall at an open corner: the plan's LOW end is the wall's START unless the wall runs against the plan axis
    const openEnd = o.openEnd && !raked ? ((o.openEnd === 'LOW') !== reversed ? 'START' : 'END') : undefined
    push({ type: 'cutOpening', id: o.id, wallId, kind, offset: Math.max(0, offset), sill, width: o.widthM, height, ...(raked && !levelDoor ? { head: { kind: 'RAKED', heightFar } } : {}), ...(openEnd ? { openEnd } : {}) }, o.id, 'openings')
    // 005Y-N4 (C): a swing and hinge only from the leaf and arc the plan draws; the wall's u may run against the plan's axis
    const drawnSwing: { swing?: 'IN' | 'OUT'; hingeSide?: 'LEFT' | 'RIGHT' } = o.leaf ? { swing: o.leaf.swing, hingeSide: (o.leaf.hingeAt === 'LOW') !== reversed ? 'LEFT' : 'RIGHT' } : {}
    if (kind === 'WINDOW') {
      push({ type: 'placeWindow', id: `${o.id}-unit`, openingId: o.id, ...(o.mullions.length > 0 ? { mullions: o.mullions } : {}), ...frameWithinWall('WINDOW', hostT), materialId: MATERIALS_V2.glass }, o.id, 'windows')
    } else if (o.family === 'GARAGE_DOOR') {
      push({ type: 'placeDoor', id: `${o.id}-leaf`, openingId: o.id, ...frameWithinWall('DOOR', hostT), assembly: { panels: [{ kind: 'PANEL', fraction: 1 }], mullionWidth: 0.04 }, usage: 'GARAGE', materialId: MATERIALS_V2.gate }, o.id, 'doors')
    } else if (o.family === 'GLAZED_DOOR' && o.leaves) {
      push({ type: 'placeDoor', id: `${o.id}-leaf`, openingId: o.id, ...frameWithinWall('DOOR', hostT), ...drawnLeafAssembly(o.leaves, o.widthM, reversed), materialId: MATERIALS_V2.glass }, o.id, 'doors')
    } else if (o.family === 'GLAZED_DOOR') {
      push({ type: 'placeDoor', id: `${o.id}-leaf`, openingId: o.id, ...frameWithinWall('DOOR', hostT), ...drawnSwing, assembly: { panels: [{ kind: 'LEAF', fraction: 1, hinge: drawnSwing.hingeSide ?? 'LEFT', glazing: 'FULL' }], mullionWidth: 0.04 }, materialId: MATERIALS_V2.glass }, o.id, 'doors')
    } else {
      push({ type: 'placeDoor', id: `${o.id}-leaf`, openingId: o.id, ...frameWithinWall('DOOR', hostT), ...drawnSwing, materialId: MATERIALS_V2.timber }, o.id, 'doors')
    }
    evidence(o.id, o.provenance.head === 'SOURCE_EXACT' || o.provenance.head === 'SOURCE_CORROBORATED' ? 'SOURCE_CORROBORATED' : o.provenance.head === 'ASSUMED_FOR_RENDERING' ? 'ASSUMED_FOR_RENDERING' : 'SOURCE_DERIVED', o.why, { offset: o.provenance.interval, width: o.provenance.width, sill: o.provenance.sill, height: o.provenance.head, head: o.provenance.profile, kind: o.provenance.family })
  }
  for (const o of b.openings) {
    const mass = b.masses.find((m) => m.id === o.massId)
    const l = levelOf(o.storeyIndex)
    if (!mass || !l) continue
    const at = hostWallAt(mass, o.storeyIndex, o.facade, o.interval)
    if (!at) {
      notes.push(`${o.id} lies where ${mass.id} has no wall of its own (the wall it shares stands there): not cut`)
      continue
    }
    cutAndFill(o, at.wallId, at.offset, at.reversed, l, at.t)
  }
  // 005Y-N3 (H1): a corner assembly is one relationship between its two openings, written once
  // v3.51 ANY-LINK: a relation is stated only between openings this program actually cut — a corner piece whose wall
  // could not host it leaves no opening to relate to, and the model refused the whole house for that one sentence
  const cutIds = new Set(program.flatMap((c) => (c.type === 'cutOpening' ? [c.id] : [])))
  for (const o of b.openings) if (o.cornerWith && o.id < o.cornerWith && cutIds.has(o.id) && cutIds.has(o.cornerWith)) push({ type: 'createRelationship', kind: 'ALIGNS_WITH', from: o.id, to: o.cornerWith, note: `CORNER_GLAZING: one glazing round the corner of the body, in two walls; no pier drawn between the pieces${o.openEnd ? '; the corner block is open between their common sill and head' : '; the corner square stays wall (the pieces do not share one band)'}` })
  // 005Y-N2: a recess in a body's face — a passage through the ring wall over its mouth, its returns and back wall as
  // walls of their own, and the back wall's openings cut in it
  for (const p of b.pockets ?? []) {
    const mass = b.masses.find((m) => m.id === p.massId)
    const l = levelOf(p.storeyIndex)
    if (!mass || !l) continue
    const mouthHost = hostWallAt(mass, p.storeyIndex, p.facade, [p.from, p.to])
    if (!mouthHost) continue
    const { offset, reversed } = mouthHost
    // 005Y-N7 (C): a pocket at a corner opens through the corner block, together with the pocket in the other face
    const openEnd = p.openEnd ? ((p.openEnd === 'LOW') !== reversed ? 'START' : 'END') : undefined
    push({ type: 'cutOpening', id: `${p.id}-mouth`, wallId: mouthHost.wallId, kind: 'PASSAGE', offset: Math.max(0, offset), sill: 0, width: round6(p.to - p.from), height: round6(p.headY - l.elevation), ...(openEnd ? { openEnd } : {}) }, p.featureId, 'openings')
    evidence(`${p.id}-mouth`, p.headProvenance === 'ASSUMED_FOR_RENDERING' ? 'ASSUMED_FOR_RENDERING' : 'SOURCE_DERIVED', p.why, { height: p.headProvenance })
    if (p.post) {
      // the post the plan draws at the open corner, up to the passages' head
      push({ type: 'createColumn', id: `${p.id}-post`, levelId: l.id, role: 'POST', base: { x: round6((p.post.x0 + p.post.x1) / 2), z: round6((p.post.z0 + p.post.z1) / 2) }, baseOffset: 0, height: round6(p.headY - l.elevation), width: round6(p.post.x1 - p.post.x0), depth: round6(p.post.z1 - p.post.z0), materialId: MATERIALS_V2.wall }, p.featureId, 'linearSolids')
      evidence(`${p.id}-post`, 'SOURCE_DERIVED', `the post the plan draws at the open corner of the recess; ${p.why}`, { height: p.headProvenance })
    }
    const back = p.walls.find((w) => w.role === 'BACK')
    if (back) {
      // offsets run from the back wall's start, which is at either end of the mouth
      const startAlong = p.facade === 'FRONT' || p.facade === 'REAR' ? back.start.x : back.start.z
      const reversed = Math.abs(startAlong - p.to) < Math.abs(startAlong - p.from)
      for (const o of p.backOpenings) cutAndFill(o, back.id, round6(reversed ? p.to - o.interval[1] : o.interval[0] - p.from), reversed, l, back.thicknessM)
    }
  }
  for (const d of b.sharedDoors) {
    const mass = b.masses.find((m) => m.id === d.massId)
    const other = b.masses.find((m) => m.id === d.otherMassId)
    const l = levelOf(d.storeyIndex)
    if (!mass || !other || !l) continue
    // N8-02B: a doorway in the one wall the plan draws between the bodies is cut in that wall alone
    const party = hostWallAt(mass, d.storeyIndex, d.facade, d.interval)
    if (party?.party && d.passage) {
      // v3.53.5: the wall not standing over this stretch: open to the ceiling, nothing in it
      push({ type: 'cutOpening', id: d.id, wallId: party.wallId, kind: 'PASSAGE', offset: Math.max(0, party.offset), sill: 0, width: d.widthM, height: round6(d.headY - l.elevation) }, d.id, 'openings')
      evidence(d.id, 'SOURCE_DERIVED', d.why, { height: 'ASSUMED_FOR_RENDERING' })
      continue
    }
    if (party?.party) {
      push({ type: 'cutOpening', id: d.id, wallId: party.wallId, kind: 'DOOR', offset: Math.max(0, party.offset), sill: 0, width: d.widthM, height: round6(d.headY - d.sillY) }, d.id, 'openings')
      push({ type: 'placeDoor', id: `${d.id}-leaf`, openingId: d.id, ...frameWithinWall('DOOR', party.t), materialId: MATERIALS_V2.timber }, d.id, 'doors')
      evidence(d.id, 'SOURCE_DERIVED', d.why, { height: d.provenance.head })
      continue
    }
    const wallId = ringWallId(mass.id, d.storeyIndex, d.facade)
    const { offset } = wallOffset(rectAt(mass, d.storeyIndex), d.facade, d.interval)
    const otherFacade = d.facade === 'EAST' ? 'WEST' : d.facade === 'WEST' ? 'EAST' : d.facade === 'FRONT' ? 'REAR' : 'FRONT'
    const otherOffset = wallOffset(rectAt(other, d.storeyIndex), otherFacade, d.interval).offset
    // N7-P2R: a body with no wall of its own on the shared side: the door is cut in the one wall there is
    const mineOpen = openIndex(mass) === FACADE_INDEX[d.facade]
    const otherOpen = openIndex(other) === FACADE_INDEX[otherFacade]
    const host = mineOpen ? { wallId: ringWallId(other.id, d.storeyIndex, otherFacade), offset: otherOffset, t: tOf(other) } : { wallId, offset, t: tOf(mass) }
    push({ type: 'cutOpening', id: d.id, wallId: host.wallId, kind: 'DOOR', offset: Math.max(0, host.offset), sill: 0, width: d.widthM, height: round6(d.headY - d.sillY), ...(mineOpen || otherOpen ? {} : { leaves: [{ wallId: ringWallId(other.id, d.storeyIndex, otherFacade), offset: Math.max(0, otherOffset) }] }) }, d.id, 'openings')
    push({ type: 'placeDoor', id: `${d.id}-leaf`, openingId: d.id, ...frameWithinWall('DOOR', host.t), materialId: MATERIALS_V2.timber }, d.id, 'doors')
    evidence(d.id, 'SOURCE_DERIVED', d.why, { height: d.provenance.head })
  }

  // --- the stair -----------------------------------------------------------------------
  if (b.stair) {
    const s = b.stair
    const from = levelOf(s.fromLevel)
    const to = levelOf(s.toLevel)
    if (from && to) {
      if (s.emit === 'FLIGHTS') {
        const h = s.hypothesis
        const first = h.flights[0]
        // The first riser line's left-hand end, facing the direction of travel.
        const start = first.direction === 'PLUS_X' ? { x: first.from, z: first.band.to } : first.direction === 'MINUS_X' ? { x: first.from, z: first.band.from } : first.direction === 'PLUS_Z' ? { x: first.band.from, z: first.from } : { x: first.band.to, z: first.from }
        const segments: Array<{ kind: 'FLIGHT'; risers: number; going: number } | { kind: 'LANDING'; length: number; turn: 'NONE' | 'LEFT' | 'RIGHT'; onRiser?: true } | { kind: 'WINDER'; risers: number; turn: 'LEFT' | 'RIGHT'; angleDeg: 90 }> = []
        h.flights.forEach((f, i) => {
          const landing = h.landings[i]
          // 005Y-N5 (C4): a fanning square's first riser is the flight's last line (its entry edge): the flight hands it to
          // the winder, whose drawn tread lines are the rest
          if (landing?.winders && f.risers > 1) {
            segments.push({ kind: 'FLIGHT', risers: f.risers - 1, going: round6(f.goingM) })
            segments.push({ kind: 'WINDER', risers: landing.winders + 1, turn: landing.turn, angleDeg: 90 })
            return
          }
          segments.push({ kind: 'FLIGHT', risers: f.risers, going: round6(f.goingM) })
          // 005Y-N4: the landing square starts on the flight's last riser line (the landing edge is that riser), so the riser climbs onto it
          if (landing) segments.push({ kind: 'LANDING', length: round6(h.widthM), turn: landing.turn, onRiser: true })
        })
        push({ type: 'createStair', id: 'stair-main', levelId: from.id, toLevelId: to.id, start: { x: round6(start.x), z: round6(start.z) }, direction: first.direction, width: round6(h.widthM), segments }, s.featureId, 'stairs')
        evidence('stair-main', s.provenance, h.why)
      } else {
        push({ type: 'createStairPlaceholder', id: 'stair-main', levelId: from.id, toLevelId: to.id, footprint: { minX: s.hypothesis.shaft.x0, maxX: s.hypothesis.shaft.x1, minZ: s.hypothesis.shaft.z0, maxZ: s.hypothesis.shaft.z1 } }, s.featureId, 'stairs')
        evidence('stair-main', 'UNRESOLVED', s.hypothesis.why)
      }
    }
  }

  // --- finish regions --------------------------------------------------------------------
  for (const r of b.surfaceRegions) {
    const mass = b.masses.find((m) => m.id === r.wallRef.massId)
    if (!mass) continue
    const l = levelOf(r.wallRef.storeyIndex)
    if (!l) continue
    const regionHost = hostWallAt(mass, r.wallRef.storeyIndex, r.wallRef.side, r.along)
    if (!regionHost) continue
    const { wallId, offset, reversed } = regionHost
    const a0 = Math.max(0, offset)
    const a1 = round6(a0 + (r.along[1] - r.along[0]))
    void reversed
    const material = r.tone === 'WARM' ? MATERIALS_V2.timber : materialForTone(r.tone, MATERIALS_V2.wall)
    // the region never reaches above its host wall (an upper storey's region is asked up to the ridge: the wall's top
    // line, a gable, cuts it in the compiler)
    const hostCmd = program.find((c) => c.type === 'createWall' && (c as { id?: string }).id === wallId) as { height?: number } | undefined
    const b1 = round6(Math.min(r.y[1] - l.elevation, hostCmd?.height ?? Number.POSITIVE_INFINITY))
    push({ type: 'createSurfaceRegion', id: r.id, hostId: wallId, face: 'OUTER', rect: { a0, a1, b0: round6(r.y[0] - l.elevation), b1 }, materialId: material }, r.featureId, 'surfaceRegions')
    evidence(r.id, 'VISUAL_SEMANTIC', `a ${r.tone.toLowerCase()} finish region read on the render: colour, not geometry`)
  }

  return { program, bindings, notes, dropped, topology }
}

/** 005Y-N1: a plan point inside (or on the edge of) a polygon, by crossings; the edge counts as inside. */
function insidePolygon(p: { x: number; z: number }, poly: ReadonlyArray<{ x: number; z: number }>): boolean {
  const eps = 1e-6
  let inside = false
  for (let i = 0, j = poly.length - 1; i < poly.length; j = i, i += 1) {
    const a = poly[i]
    const b = poly[j]
    const cross = (b.x - a.x) * (p.z - a.z) - (b.z - a.z) * (p.x - a.x)
    if (Math.abs(cross) <= eps && p.x >= Math.min(a.x, b.x) - eps && p.x <= Math.max(a.x, b.x) + eps && p.z >= Math.min(a.z, b.z) - eps && p.z <= Math.max(a.z, b.z) + eps) return true
    if (a.z > p.z !== b.z > p.z && p.x < ((b.x - a.x) * (p.z - a.z)) / (b.z - a.z) + a.x) inside = !inside
  }
  return inside
}

/** LINK-F1B: the face of a shared wall toward its host, as `emitSplitBody` builds it (line on the far face, thickness inward). */
export function partyHostFace(p: PartyWallV2): number {
  const inward = p.hostFacade === 'EAST' || p.hostFacade === 'REAR' ? -1 : 1
  return round6(partyFarFace(p) + inward * p.thicknessM)
}

/**
 * LINK-F1B: a slab's outline over a body that shares a wall, each stretch of each side ending on the face of the wall
 * that actually carries it. Own walls (and the corners they own) keep the slab's own edge (`edge`); a stretch where this
 * body builds the shared wall (PARTY) ends on that wall's face toward it (`bears`: above the lowest storey) or on its far
 * face (the lowest storey, where the other body's floor begins under the same wall); a stretch where the other body
 * builds it (NONE, the wall drawn once) ends on its far face on every storey — on the lowest only where the contact has
 * a wall at all (an OPEN contact keeps the outline); on the lowest storey the host's corner stretches of the contact end
 * there too, so the two floors meet along the whole contact without overlapping. Undefined where nothing differs from `edge`, or where the steps
 * would not make one rectilinear outline (the caller keeps its rectangle).
 */
export function supportedSlab(
  segs: Record<PartySide, SideSegment[]>,
  edge: { x0: number; z0: number; x1: number; z1: number },
  bears: boolean,
  lowest: boolean,
  /** On the lowest storey, where the host of a shared wall builds it (its PARTY and CORNER stretches) along the contact. */
  hostBuilds?: (p: PartyWallV2) => Array<[number, number]>,
): Array<{ x: number; z: number }> | undefined {
  const base: Record<PartySide, number> = { FRONT: edge.z0, EAST: edge.x1, REAR: edge.z1, WEST: edge.x0 }
  const span: Record<PartySide, [number, number]> = { FRONT: [edge.x0, edge.x1], REAR: [edge.x0, edge.x1], EAST: [edge.z0, edge.z1], WEST: [edge.z0, edge.z1] }
  const pieces = (side: PartySide): Array<{ a: number; b: number; e: number }> => {
    const out: Array<{ a: number; b: number; e: number }> = []
    // on the lowest storey the other body's floor reaches the shared wall's far face only where the host builds that
    // wall (or the corner of it); past it the host's own wall runs on, and the floor starts at its own outline
    const split = (sg: SideSegment): SideSegment[] => {
      if (!(lowest && sg.kind === 'NONE' && sg.party && !sg.party.open && hostBuilds)) return [sg]
      const cover = hostBuilds(sg.party).map(([a, b]) => [Math.max(a, sg.from), Math.min(b, sg.to)] as [number, number]).filter(([a, b]) => b - a > 1e-6).sort((p, q) => p[0] - q[0])
      const parts: SideSegment[] = []
      let at = sg.from
      for (const [a, b] of cover) {
        if (a > at + 1e-6) parts.push({ kind: 'OWN', from: at, to: a })
        parts.push({ ...sg, from: Math.max(a, at), to: b })
        at = Math.max(at, b)
      }
      if (sg.to > at + 1e-6) parts.push({ kind: 'OWN', from: at, to: sg.to })
      return parts
    }
    for (const sg of segs[side].flatMap(split)) {
      const e =
        sg.kind === 'PARTY' && sg.party ? (bears ? partyHostFace(sg.party) : partyFarFace(sg.party))
        // on the lowest storey the two floors meet along the whole contact, the host's corners included
        : sg.kind === 'CORNER' && sg.party && lowest && !sg.party.open ? partyFarFace(sg.party)
        : sg.kind === 'NONE' && sg.party && (!lowest || !sg.party.open) ? partyFarFace(sg.party)
        : base[side]
      const a = Math.max(span[side][0], sg.from)
      const b = Math.min(span[side][1], sg.to)
      if (b - a <= 1e-6) continue
      const last = out[out.length - 1]
      if (last && Math.abs(last.e - e) <= 1e-6 && Math.abs(last.b - a) <= 1e-6) last.b = b
      else out.push({ a, b, e })
    }
    // stretches no segment covers keep the side's own edge
    const filled: Array<{ a: number; b: number; e: number }> = []
    let at = span[side][0]
    for (const q of out) {
      if (q.a > at + 1e-6) filled.push({ a: at, b: q.a, e: base[side] })
      filled.push(q)
      at = q.b
    }
    if (span[side][1] > at + 1e-6) filled.push({ a: at, b: span[side][1], e: base[side] })
    return filled
  }
  const sides = { FRONT: pieces('FRONT'), EAST: pieces('EAST'), REAR: pieces('REAR'), WEST: pieces('WEST') }
  if ((Object.keys(sides) as PartySide[]).every((sd) => sides[sd].every((q) => Math.abs(q.e - base[sd]) <= 1e-6))) return undefined
  const pts: Array<{ x: number; z: number }> = []
  const push = (x: number, z: number): void => {
    const p = { x: round6(x), z: round6(z) }
    const last = pts[pts.length - 1]
    if (!last || last.x !== p.x || last.z !== p.z) pts.push(p)
  }
  for (const q of sides.FRONT) { push(q.a, q.e); push(q.b, q.e) }
  for (const q of sides.EAST) { push(q.e, q.a); push(q.e, q.b) }
  for (const q of [...sides.REAR].reverse()) { push(q.b, q.e); push(q.a, q.e) }
  for (const q of [...sides.WEST].reverse()) { push(q.e, q.b); push(q.e, q.a) }
  if (pts.length > 1 && pts[0].x === pts[pts.length - 1].x && pts[0].z === pts[pts.length - 1].z) pts.pop()
  // a corner where a side's edge moved inward runs back along the side beside it: drop every point between two edges
  // on one line (straight on, or turning back along it)
  for (let changed = true; changed && pts.length > 3; ) {
    changed = false
    for (let i = 0; i < pts.length; i += 1) {
      const a = pts[(i + pts.length - 1) % pts.length]
      const m = pts[i]
      const c = pts[(i + 1) % pts.length]
      if ((a.x === m.x && m.x === c.x) || (a.z === m.z && m.z === c.z)) {
        pts.splice(i, 1)
        changed = true
        break
      }
    }
  }
  // rectilinear and simple: every edge axis-aligned
  for (let i = 0; i < pts.length; i += 1) {
    const a = pts[i]
    const c = pts[(i + 1) % pts.length]
    if (a.x !== c.x && a.z !== c.z) return undefined
  }
  return pts.length >= 4 ? pts : undefined
}
