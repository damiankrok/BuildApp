/**
 * Openings v2 (§14): every exterior opening as a cross-view feature.
 *
 * The PLAN gives the host wall, the order along it and the interval — a gap in
 * the wall band, read between the pieces of masonry either side of it. The
 * CALLOUT printed beside it gives the width and the height exactly. The
 * ELEVATION gives the sill, the head and the head's PROFILE: a rectangle, or a
 * head raked along the roof on a gable end. The family is a reading of the
 * plan symbol and the proportions, never of the sill alone. Every property
 * carries its own provenance; a property no view settles is named unresolved
 * rather than defaulted.
 */
import { round6 } from '@buildapp/source-common'
import type { PixelRect } from '@buildapp/source-common'
import type { Raster } from '@buildapp/source-cv'
import { verticalOpeningExtent } from '@buildapp/image-metrology'
import type { MetricEvidence } from '@buildapp/source-metrics'
import type { ElevationFrameV2, PlanFrameV2 } from './frame.js'
import { bandPieces, gapsBetween, inkFraction, mergeRuns, rgbAt, wallBodyPieces } from './scan.js'
import type { ProvenanceStatus } from './graph.js'
import { CONVENTIONS } from '../solve.js'
import { DOOR_MAX_WIDTH_M, FRENCH_WINDOW_NOTE, REACHES_FLOOR_M, VEHICLE_DOOR_MIN_WIDTH_M, classifyOpeningFamily, elevationConfidence, matchOpeningCallout, openingFace, preferredElevationExtent, resolveSillAndHead } from './opening-reading.js'
import type { OpeningFace } from './opening-reading.js'
import type { NearbyCallout } from './opening-reading.js'

export type Facade = 'FRONT' | 'REAR' | 'WEST' | 'EAST'
export type OpeningFamily = 'WINDOW' | 'DOOR' | 'GARAGE_DOOR' | 'GLAZED_DOOR' | 'MULTI_PANEL_GLAZING' | 'UNKNOWN'
export type HeadProfile = 'RECTANGULAR' | 'RAKED_SINGLE' | 'RAKED_DOUBLE' | 'POLYGONAL' | 'UNKNOWN'

export type WallHost = {
  massId: string
  facade: Facade
  /** The wall's outer face plane (z for FRONT/REAR, x for WEST/EAST) and its along extent in world metres. */
  planeAt: number
  from: number
  to: number
  /** The wall's centre line, for the plan scan. */
  centreAt: number
  storeyIndex: number
  /** Whether this wall is a gable end (perpendicular to the ridge) of a pitched roof, with the roof geometry to rake heads against. */
  gable?: { eaveY: number; pitchDeg: number; ridgeAlongAt: number; eaveAtLow: number; eaveAtHigh: number; buildUpVerticalM: number }
  /**
   * 005V: the top of a wall that runs under the eaves of the roof over it (a top storey's wall parallel to the ridge),
   * absolute: where the roof's underside meets the wall. Absent for gable ends and for walls with a storey above.
   */
  eaveTopY?: number
  floorY: number
  storeyHeightM: number
  /**
   * EXTERIOR-COMPLETE (Bakopy): the head of this storey's walls, absolute, where it is known: an opening of the storey
   * has its sill below it, even where its head rises into a gable.
   */
  wallHeadY?: number
  /**
   * 005Y-N5 (C5): `from` and `to` are the faces of the walls this one meets (a recess's back wall between its returns),
   * not the outer corners of a ring: nothing of the meeting walls lies inside the span, so a gap may start at either end.
   */
  endsAtFaces?: boolean
}

export type OpeningV2 = {
  id: string
  storeyIndex: number
  massId: string
  facade: Facade
  planeAt: number
  /** World interval along the wall (x for FRONT/REAR, z for WEST/EAST). */
  interval: [number, number]
  widthM: number
  sillY: number
  headY: number
  headFarY?: number
  /** Which end of the interval carries `headY` when raked: the tall edge. */
  tallEdge?: 'LOW' | 'HIGH'
  profile: HeadProfile
  family: OpeningFamily
  /** 005Y-N4 (C): the leaf as the plan draws it — which way it swings and at which end of the gap it hangs — when read. */
  leaf?: DrawnDoorLeaf
  /** N8-03B: the leaves of a door wider than one leaf — a leaf beside a fixed light, or two leaves — as the plan draws them. */
  leaves?: DrawnLeaves
  callout?: { widthCm: number; heightCm: number; evidenceId: string; distanceM: number; heightCandidates?: Array<{ cm: number; score: number }>; resolvedBy?: string; widthCorroboratedByPlan?: true }
  elevation?: { frameId: string; sillY: number; headY: number; contrast: number; confidence: number; face?: OpeningFace }
  /** Mullion positions as fractions of the width, from stubs the plan draws inside the gap. */
  mullions: number[]
  planGap: { frameId: string; pixelRect: PixelRect }
  provenance: Record<'interval' | 'width' | 'sill' | 'head' | 'profile' | 'family', ProvenanceStatus>
  uncertaintyM: number
  unresolved: string[]
  confidence: number
  why: string
  /**
   * 005Y-N3 (H1): the other piece of a corner assembly — one glazing wrapping the corner of the body, its two pieces in
   * two perpendicular walls with no pier drawn between them (`cornerAssemblies`). Each piece stays an opening of its
   * own wall; the relation is what says they are one thing.
   */
  cornerWith?: string
  /**
   * 005Y-N5: the end of this piece's plan interval at the corner (LOW: the smaller coordinate) where the glazing runs
   * on through the corner block — set only when the corner assembly has no pier and its two pieces share one sill and
   * one level head (`openCornerBand`); the model then opens the block between them (`Opening.openEnd`).
   */
  openEnd?: 'LOW' | 'HIGH'
  /**
   * v3.51 (C2): what a window to the floor is, as a typed meaning — FRENCH_WINDOW: above the ground storey, wider than
   * one leaf, a door only where something to step out onto stands in front of it. The human note in `unresolved` says
   * the same for people; no decision reads that note.
   */
  glazingToFloor?: 'FRENCH_WINDOW'
  /**
   * v3.51 (C2): the surface the opening is reached from where that is not its storey's floor — a landing, a step, the
   * other floor of a split level — in metres. A door's sill refers to this (`opening-correction.ts`).
   */
  access?: { kind: 'LANDING' | 'STEP' | 'SPLIT_LEVEL_FLOOR'; y: number; why: string }
  /**
   * v3.51 (C2): what the opening steps out onto, as the SOURCES show it — recorded apart from whether that platform's
   * slab was later built: a balcony the plan outlines in front of a door is its balcony even when the model could not
   * emit the slab.
   */
  stepsOnto?: { kind: 'BALCONY' | 'ROOF_TERRACE'; id: string; observed: true }
}

export type OpeningOptions = { minWidthM?: number; maxWidthM?: number; calloutReachM?: number; stubMaxM?: number }
/** 005V: how far inward of a registered face that crosses no wall ink the wall is looked for … */
const WALL_SEARCH_INWARD_M = 0.5
/** … and how far outward. */
const WALL_SEARCH_OUTWARD_M = 0.15
/** 005V: the share of the wall's length a line found that way must cross as wall ink to be taken for the wall. */
const WALL_SEARCH_MIN_COVER = 0.3
/** 005V: how far below the eaves an assumed head stays. */
const EAVE_CLEARANCE_M = 0.05
/** 005V: the least window an assumed opening may be lowered to under the eaves; below it the gap is refused. */
const MIN_ASSUMED_WINDOW_M = 1.0
/** How far along and across a wall a printed callout may stand from the gap it labels (m). */
export const CALLOUT_REACH_M = 2.0
const DEFAULTS: Required<OpeningOptions> = { minWidthM: 0.5, maxWidthM: 6.5, calloutReachM: CALLOUT_REACH_M, stubMaxM: 0.3 }

/**
 * The readings a callout evidence supports for each half, best first.
 *
 * A ring callout carries them as alternatives tagged `width candidate` and
 * `height candidate`; a callout read as one OCR token carries one reading per
 * half, at the token's confidence.
 */
/** 005W-N1: below this recogniser confidence a callout's height does not stand over an elevation that contradicts it. */
export const WEAK_CALLOUT_CONFIDENCE = 0.3

/**
 * 005W-N1: whether a printed height is too weak a reading to stand over the elevation: read below
 * WEAK_CALLOUT_CONFIDENCE, more than 0.5 m off the elevation's extent, and none of the recogniser's height readings
 * within 0.2 m of it. A height read with confidence, or one the elevation could be a reading of, stands as before.
 */
export function weakPrintedHeight(confidence: number | undefined, printedM: number, drawnM: number, candidates: ReadonlyArray<{ cm: number }> | undefined): boolean {
  if (confidence === undefined || confidence >= WEAK_CALLOUT_CONFIDENCE) return false
  if (Math.abs(drawnM - printedM) <= 0.5) return false
  return !(candidates ?? []).some((c) => Math.abs(c.cm / 100 - drawnM) <= 0.2)
}

export function calloutCandidates(evidence: MetricEvidence): { widths: Array<{ cm: number; score: number; planCorroborated?: true }>; heights: Array<{ cm: number; score: number }> } | null {
  const widths = evidence.alternatives
    .filter((a) => a.role === 'WIDTH')
    .map((a) => (a.gate === 'PLAN_CORROBORATION_REQUIRED' ? { cm: a.value, score: a.confidence, planCorroborated: true as const } : { cm: a.value, score: a.confidence }))
  const heights = evidence.alternatives.filter((a) => a.role === 'HEIGHT').map((a) => ({ cm: a.value, score: a.confidence }))
  if (widths.length > 0 && heights.length > 0) return { widths, heights }
  const pair = calloutPair(evidence)
  if (!pair) return null
  return { widths: [{ cm: pair.widthCm, score: evidence.confidence }], heights: [{ cm: pair.heightCm, score: evidence.confidence }] }
}

/** `110/230` read as a width and a height in centimetres, from a callout evidence's raw text. */
export function calloutPair(evidence: MetricEvidence): { widthCm: number; heightCm: number } | null {
  const text = evidence.rawText.replace(/\s/g, '')
  const m = /^(\d{2,3})[/xX](\d{2,3})$/.exec(text)
  if (!m) return null
  const widthCm = Number(m[1])
  const heightCm = Number(m[2])
  if (widthCm >= 40 && widthCm <= 700 && heightCm >= 40 && heightCm <= 400) return { widthCm, heightCm }
  return null
}

/**
 * LINK-F1C: the jamb an opening keeps where the plan draws its gap up to the face of a wall its own wall abuts (m).
 * Assumed for rendering: the plan draws the other wall as the jamb, the model keeps a strip of the opening's own wall,
 * a frame's narrowest reveal. One pixel at these sheets' scales (2–3 cm) is under it, so a gap read to the face within
 * the map's pixel uncertainty is treated as reaching it.
 */
export const OPENING_END_JAMB_M = 0.05

/**
 * LINK-F1C: an opening's interval on a wall that runs between the faces of the walls it abuts (`endsAtFaces`), kept
 * OPENING_END_JAMB_M off each face it reaches. A printed width (`keepWidth`) is kept: the opening is moved off the face
 * instead, when the other end stays clear of its own jamb; otherwise, and for a width read off the plan, the edge at the
 * face is taken in. Undefined when it reaches neither face: the interval is the source's.
 */
export function endJambs(interval: [number, number], span: [number, number], keepWidth = false): { interval: [number, number]; why: string } | undefined {
  const minLo = span[0] + OPENING_END_JAMB_M
  const maxHi = span[1] - OPENING_END_JAMB_M
  const lowHit = interval[0] < minLo
  const highHit = interval[1] > maxHi
  if (!lowHit && !highHit) return undefined
  const width = interval[1] - interval[0]
  if (keepWidth && lowHit !== highHit && maxHi - minLo >= width) {
    const shift = lowHit ? minLo - interval[0] : maxHi - interval[1]
    return { interval: [round6(interval[0] + shift), round6(interval[1] + shift)], why: `its printed width reaches the face of the wall it abuts at its ${lowHit ? 'low' : 'high'} end; the model keeps a ${OPENING_END_JAMB_M.toFixed(2)} m jamb of its own wall there (assumed: an opening leaves wall on both sides) and moves the opening ${Math.abs(shift).toFixed(3)} m off the face, its printed width kept` }
  }
  const lo = lowHit ? round6(minLo) : interval[0]
  const hi = highHit ? round6(maxHi) : interval[1]
  if (hi - lo <= 0) return undefined
  const ends = [lowHit ? 'low' : '', highHit ? 'high' : ''].filter(Boolean).join(' and ')
  return { interval: [lo, hi], why: `the plan draws it up to the face of the wall it abuts at its ${ends} end${ends.includes(' and ') ? 's' : ''}; the model keeps a ${OPENING_END_JAMB_M.toFixed(2)} m jamb of its own wall there (assumed: an opening leaves wall on both sides), ${round6(width - (hi - lo)).toFixed(3)} m off the width read` }
}

/** Gaps in one wall of a body on one plan, with the stubs (mullions) drawn inside them. */
export function planGaps(raster: Raster, plan: PlanFrameV2, host: WallHost, wallThicknessM: number, options: OpeningOptions = {}): Array<{ interval: [number, number]; stubs: Array<[number, number]>; pixelRect: PixelRect }> {
  const opt = { ...DEFAULTS, ...options }
  const along = host.facade === 'FRONT' || host.facade === 'REAR' ? 'X' : 'Y'
  const mpp = (plan.mppX + plan.mppY) / 2
  const wallPx = wallThicknessM / mpp
  const registeredPx = along === 'X' ? plan.toPixel(0, host.centreAt).y : plan.toPixel(host.centreAt, 0).x
  const p0 = along === 'X' ? plan.toPixel(host.from, host.centreAt).x : plan.toPixel(host.centreAt, host.to).y
  const p1 = along === 'X' ? plan.toPixel(host.to, host.centreAt).x : plan.toPixel(host.centreAt, host.from).y
  // The corner blocks of the walls this one meets stand inside a ring wall's span; a span between faces has none.
  const endInset = host.endsAtFaces ? 0 : wallPx * 0.9
  const from = Math.min(p0, p1) + endInset
  const to = Math.max(p0, p1) - endInset
  // Solid where at least 60 % of the wall's thickness is ink across the centre line.
  const piecesAt = (c: number) => bandPieces(raster, along, c, from, to, wallPx * 0.45, Math.max(2, Math.round(wallPx * 0.9 * 0.55)))
  let centrePx = registeredPx
  let pieces = piecesAt(centrePx)
  // 005V: wall first. When the registered line crosses no wall ink at all — the face registered a few pixels off the
  // drawn band, or a wall drawn thicker than it was read — the wall's whole length would read as one gap and be
  // dropped, losing every opening in it. The line is then looked for in a narrow band about the registered face (up to
  // WALL_SEARCH_INWARD_M inward, WALL_SEARCH_OUTWARD_M outward): the line crossing the most wall ink is the wall. A line
  // that finds the wall is never moved.
  if (pieces.length === 0) {
    const inward = host.facade === 'FRONT' || host.facade === 'WEST' ? 1 : -1
    const towardInside = Math.sign((along === 'X' ? plan.toPixel(0, host.centreAt + inward).y : plan.toPixel(host.centreAt + inward, 0).x) - registeredPx) || 1
    const coverage = (ps: ReturnType<typeof piecesAt>): number => ps.reduce((a, q) => a + (q.to - q.from + 1), 0)
    let best = { c: registeredPx, ps: pieces, cover: 0 }
    for (let d = -Math.round(WALL_SEARCH_OUTWARD_M / mpp); d <= Math.round(WALL_SEARCH_INWARD_M / mpp); d += 1) {
      const c = registeredPx + towardInside * d
      const ps = piecesAt(c)
      const cover = coverage(ps)
      if (cover > best.cover) best = { c, ps, cover }
    }
    if (best.cover >= WALL_SEARCH_MIN_COVER * (to - from)) {
      centrePx = best.c
      pieces = best.ps
    }
  }
  // 005Y-N5: the wall's own body about the line found — a band drawn a few pixels off it, or in a flat grey fill,
  // still closes the gap there; the thin-ink reading above stays (stubs and mullions come from it)
  const body = wallBodyPieces(raster, along, centrePx, from, to, wallPx * 0.75, Math.max(2, Math.round(wallPx * 0.5)))
  const solid = mergeRuns([...pieces, ...body], 2)
  const minGapPx = opt.minWidthM / mpp
  const gaps = gapsBetween(solid, from, to, minGapPx * 0.8)
  const toWorld = (px: number): number => (along === 'X' ? plan.toWorld(px, centrePx).x : plan.toWorld(centrePx, px).z)
  const out: Array<{ interval: [number, number]; stubs: Array<[number, number]>; pixelRect: PixelRect }> = []
  for (const g of gaps) {
    const a = toWorld(g.from)
    const b = toWorld(g.to + 1)
    const lo = Math.min(a, b)
    const hi = Math.max(a, b)
    if (hi - lo < opt.minWidthM || hi - lo > opt.maxWidthM) continue
    // Stubs: short solid pieces INSIDE the gap that the merge above did not see as wall (they are shorter than a mullion).
    const inside = pieces.filter((p) => p.from > g.from - 1 && p.to < g.to + 1 && (p.to - p.from + 1) * mpp <= opt.stubMaxM)
    const stubs: Array<[number, number]> = inside.map((p) => {
      const s0 = toWorld(p.from)
      const s1 = toWorld(p.to + 1)
      return [round6(Math.min(s0, s1)), round6(Math.max(s0, s1))]
    })
    const pixelRect: PixelRect = along === 'X' ? { x0: g.from, y0: centrePx - wallPx / 2, x1: g.to, y1: centrePx + wallPx / 2 } : { x0: centrePx - wallPx / 2, y0: g.from, x1: centrePx + wallPx / 2, y1: g.to }
    out.push({ interval: [round6(lo), round6(hi)], stubs, pixelRect })
  }
  return out
}

/**
 * A gap's vertical extent on a registered elevation of its facade, read as
 * the band of columns over the gap that differs from the wall beside it.
 */
export function elevationExtent(raster: Raster, view: ElevationFrameV2, interval: [number, number], floorY: number, storeyHeightM: number): { sillY: number; headY: number; contrast: number; share: number; why: string } | null {
  const c0 = view.pxOf(interval[0])
  const c1 = view.pxOf(interval[1])
  const from = Math.min(c0, c1)
  const to = Math.max(c0, c1)
  if (to - from < 4) return null
  const top = view.pyOf(floorY + storeyHeightM + 0.3)
  const bottom = view.pyOf(floorY - 0.05)
  const extent = verticalOpeningExtent(raster, { from, to }, { from: Math.min(top, bottom), to: Math.max(top, bottom) }, { minShare: 0.08 })
  if (!extent) return null
  const y0 = view.yOf(extent.toPx)
  const y1 = view.yOf(extent.fromPx)
  return { sillY: round6(Math.max(floorY, Math.min(y0, y1))), headY: round6(Math.max(y0, y1)), contrast: extent.contrast, share: extent.share, why: extent.why }
}

/** 005W: the narrowest stretch of solid wall whose appearance on an elevation is learnt (narrower is a pier or a jamb). */
const WALL_SAMPLE_MIN_M = 0.3
/** 005W: a sample row of a wall stretch this varied (sum of channel deviations) is not plain wall: occluded, a corner, a pipe. */
const WALL_SAMPLE_MAX_SPREAD = 24
/** 005W: a pixel within this distance (sum of channel differences) of a wall stretch's colour in its row looks like wall. */
const WALL_MATCH_MIN = 18
/** 005W: rows where at least this share of the opening's columns does not look like wall belong to the opening. */
const OPENING_ROW_SHARE = 0.5
/** 005W: rows of glass that happen to match the wall (a blind's slat, a reflection) are bridged up to this height. */
const OPENING_BRIDGE_M = 0.3
/** 005Y-N5 (C5): a row this unlike the wall on the opening's columns is the opening itself, wholly (glass, a leaf, a blind). */
const OPENING_WHOLE_ROW_SHARE = 0.9
/** 005Y-N5 (C5): a partly foreign stretch at an opening's end this tall or taller is not its frame, sill board or shutter box. */
const OPENING_OVERLAY_MIN_M = 0.5
/** 005W: the wall read over an opening's head that closes it above. */
const OPENING_LINTEL_M = 0.1
/** 005W: a read sill this close to the storey floor is the floor (a threshold or a frame read as wall). */
const FLOOR_SNAP_M = 0.15

/**
 * 005W: a gap's vertical extent read as an OBJECT against the wall it is cut in. The plan says which stretches of this
 * wall are solid; on a registered elevation those stretches show what the wall looks like, row by row (plaster, a
 * cladding band, a plinth). A row of the opening's columns belongs to the opening where most of its pixels look like
 * none of them — glass, a blind, a reflection, a frame or a door leaf alike — so a striped blind or a reflected tree is
 * not mistaken for wall the way a mean-brightness contrast mistakes it. Short runs of wall-like rows inside the opening
 * (a slat, a transom) are bridged; the longest run in the storey is the opening, and only when wall closes it above.
 * Nothing is learnt where the plan gives no solid stretch wide enough to sample, or where no stretch shows plain wall.
 * The caller uses it only for a gap no callout prints a height for, and keeps the contrast reader's band wherever that
 * band is not contained in this one.
 */
export function wallAppearanceExtent(raster: Raster, view: ElevationFrameV2, interval: [number, number], solids: ReadonlyArray<[number, number]>, floorY: number, topY: number): { sillY: number; headY: number; contrast: number; share: number; why: string } | null {
  const mpp = Math.abs(view.yOf(0) - view.yOf(1))
  if (!(mpp > 0)) return null
  const col = (along: number): number => view.pxOf(along)
  const c0 = Math.min(col(interval[0]), col(interval[1]))
  const c1 = Math.max(col(interval[0]), col(interval[1]))
  const inset = Math.max(1, (c1 - c0) * 0.1)
  const from = Math.max(0, Math.round(c0 + inset))
  const to = Math.min(raster.width - 1, Math.round(c1 - inset))
  if (to - from < 3) return null
  const trim = Math.max(2, 0.05 / mpp)
  const samples: Array<[number, number]> = []
  for (const [a, b] of solids) {
    if (Math.abs(b - a) < WALL_SAMPLE_MIN_M) continue
    const s0 = Math.max(0, Math.round(Math.min(col(a), col(b)) + trim))
    const s1 = Math.min(raster.width - 1, Math.round(Math.max(col(a), col(b)) - trim))
    if (s1 > s0) samples.push([s0, s1])
  }
  if (samples.length === 0) return null
  const top = Math.max(0, Math.round(Math.min(view.pyOf(topY), view.pyOf(floorY))))
  const bottom = Math.min(raster.height - 1, Math.round(Math.max(view.pyOf(topY), view.pyOf(floorY))))
  if (bottom - top < 4) return null
  const d = raster.data
  const rgb = (x: number, y: number): [number, number, number] => {
    const o = (y * raster.width + x) * 4
    return [d[o], d[o + 1], d[o + 2]]
  }
  const median = (v: number[]): number => {
    const s = [...v].sort((p, q) => p - q)
    return s[s.length >> 1]
  }
  const share: number[] = []
  for (let y = top; y <= bottom; y += 1) {
    const walls: Array<{ c: [number, number, number]; tol: number }> = []
    for (const [s0, s1] of samples) {
      const px: Array<[number, number, number]> = []
      for (let x = s0; x <= s1; x += 1) px.push(rgb(x, y))
      const c: [number, number, number] = [median(px.map((p) => p[0])), median(px.map((p) => p[1])), median(px.map((p) => p[2]))]
      const spread = median(px.map((p) => Math.abs(p[0] - c[0]) + Math.abs(p[1] - c[1]) + Math.abs(p[2] - c[2])))
      if (spread <= WALL_SAMPLE_MAX_SPREAD) walls.push({ c, tol: Math.max(WALL_MATCH_MIN, 3 * spread) })
    }
    if (walls.length === 0) {
      // Nothing here shows the wall (a roof, the sky, an occluded stretch): the row is neither wall nor opening.
      share.push(Number.NaN)
      continue
    }
    let foreign = 0
    for (let x = from; x <= to; x += 1) {
      const p = rgb(x, y)
      if (!walls.some((w) => Math.abs(p[0] - w.c[0]) + Math.abs(p[1] - w.c[1]) + Math.abs(p[2] - w.c[2]) < w.tol)) foreign += 1
    }
    share.push(foreign / (to - from + 1))
  }
  const bridge = Math.round(OPENING_BRIDGE_M / mpp)
  let best: { a: number; b: number } | null = null
  let run: { a: number; b: number } | null = null
  for (let i = 0; i < share.length; i += 1) {
    if (Number.isNaN(share[i])) {
      run = null
      continue
    }
    if (share[i] < OPENING_ROW_SHARE) continue
    if (run && i - run.b <= bridge) run.b = i
    else run = { a: i, b: i }
    if (!best || run.b - run.a > best.b - best.a) best = { ...run }
  }
  if (!best) return null
  // The opening has wall over its head: rows that look like the wall, read as such, close it above. A run that leaves
  // the wall (into the roof, the sky, a gable no stretch samples) is not an opening's extent.
  const lintel = Math.max(2, Math.round(OPENING_LINTEL_M / mpp))
  const above = share.slice(Math.max(0, best.a - lintel), best.a)
  if (above.length < lintel || above.some((v) => Number.isNaN(v) || v >= OPENING_ROW_SHARE)) return null
  // 005Y-N5 (C5): a stretch at either end of the run whose rows are only partly unlike the wall — none of them as unlike
  // it as the opening's own glass or leaf, which covers (nearly) every column — and taller than any frame, sill board or
  // shutter box, is something over the wall beside the opening (a watermark, a shadow, a sign), not the opening: its
  // head or sill is where the rows turn wholly foreign.
  const whole = (i: number): boolean => share[i] >= OPENING_WHOLE_ROW_SHARE
  const overlayRows = OPENING_OVERLAY_MIN_M / mpp
  let a = best.a
  let b = best.b
  while (a < b && !whole(a)) a += 1
  while (b > a && !whole(b)) b -= 1
  const trimmed = whole(a) ? { a: a - best.a >= overlayRows ? a : best.a, b: best.b - b >= overlayRows ? b : best.b } : best
  const inRun = share.slice(trimmed.a, trimmed.b + 1)
  const mean = inRun.reduce((p, q) => p + q, 0) / inRun.length
  if (mean < 0.6) return null
  const headY = view.yOf(top + trimmed.a)
  const lowY = view.yOf(top + trimmed.b + 1)
  // A run ending this close to the floor reaches it: the last rows are a threshold or a frame, not wall.
  const sill = Math.min(lowY, headY) - floorY <= FLOOR_SNAP_M ? floorY : Math.min(lowY, headY)
  return {
    sillY: round6(Math.max(floorY, sill)),
    headY: round6(Math.max(lowY, headY)),
    contrast: round6(Math.min(45, 100 * (mean - 0.5))),
    share: round6(mean),
    why: `rows ${top + trimmed.a}..${top + trimmed.b}${trimmed.a !== best.a || trimmed.b !== best.b ? ` (of ${top + best.a}..${top + best.b}: the rest only partly unlike the wall)` : ''} unlike the wall's ${samples.length} solid stretch${samples.length === 1 ? '' : 'es'} on ${Math.round(mean * 100)} % of the opening's columns`,
  }
}

/** The roof soffit height over a point on a gable-end wall. */
export function gableSoffitY(gable: NonNullable<WallHost['gable']>, along: number): number {
  const fromEave = Math.min(Math.abs(along - gable.eaveAtLow), Math.abs(along - gable.eaveAtHigh))
  const tan = Math.tan((gable.pitchDeg * Math.PI) / 180)
  return round6(gable.eaveY + fromEave * tan - gable.buildUpVerticalM)
}

export type OpeningReadingInput = {
  plan: PlanFrameV2
  planRaster: Raster
  host: WallHost
  wallThicknessM: number
  callouts: readonly MetricEvidence[]
  /**
   * Elevations that show this facade, with their rasters. 005W: `bandOnly` marks a view registered on the walls' band
   * alone (no silhouette fit): it is read only where the plan's gaps on this wall show as openings on it.
   */
  views: Array<{ view: ElevationFrameV2; raster: Raster; bandOnly?: boolean }>
  /** A wider gap than this on the ground storey of an attached single-storey body reads as a vehicle door. */
  attachedSingleStorey: boolean
  /** 005Y-N5 (C3): rooms of this body the publisher's list names garages (ground storey only). */
  garageRooms?: ReadonlyArray<{ bounds: { x0: number; z0: number; x1: number; z1: number }; why: string }>
  /**
   * 005U-N4: the one vehicle mouth bound to a garage room on this wall: a room the publisher's list names a garage
   * (by a number read inside it), meeting this outer wall, where the plan leaves exactly one side open. The gap that is
   * that mouth is a vehicle door in any body — integral garages stand in the main one — its kind derived from the
   * drawing, its heights assumed unless something reads them. Absent everywhere else.
   */
  vehicleMouth?: { from: number; to: number; roomId: string; why: string }
  /** EXTERIOR-COMPLETE: the publisher states a garage for this house (a published garage area). */
  garageStated?: boolean
  /** EXTERIOR-COMPLETE: the facade's registered views refused for opening heights, used only to read what fills an opening. */
  faceViews?: Array<{ view: ElevationFrameV2; raster: Raster }>
  /**
   * v3.54.15: how far each registered view puts the ground from the section's terrain datum (m), by frame. A sill read
   * on that view within this distance of the floor does not tell a door from a window: the plan's own symbols decide.
   */
  groundErrorByFrame?: ReadonlyMap<string, number>
  /** v3.46: the wall's plan gaps when the caller has found them already (to decide callout ownership across the storey). */
  gaps?: ReturnType<typeof planGaps>
  /** v3.46: which gap each callout of the storey belongs to (`calloutOwners`), keyed by `gapOwnerKey`. */
  calloutOwners?: ReadonlyMap<string, string>
  /** 005V: a gap not built as an opening, and why — reported by the caller as a refusal, never dropped silently. */
  onRefused?: (refusal: { interval: [number, number]; why: string }) => void
  /** 005Y-N1: diagnostics only (FEATURE_DEBUG): every gap, every callout weighed for it and why, and what it became. Write-only. */
  trace?: (record: Record<string, unknown>) => void
  /** 005W-N1: told the frame of every band-registered view that passed this wall's check (its gaps read on it). */
  onBandViewAccepted?: (frameId: string) => void
  index: number
}

/** The head a door takes when the plan's convention, not a reading, made it a door (m above the floor). */
const ASSUMED_DOOR_HEAD_M = 2.1
/** A head this far above the soffit at the far jamb of a gable-end opening rakes along the roof. */
const RAKE_SOFFIT_MARGIN_M = 0.05
/** A raked head that comes this close to the sill means the opening was read narrower or lower than it is. */
const RAKE_MIN_CLEAR_M = 0.3
/** A garage room's face counts as this wall when it lies within the wall's thickness plus this. */
const GARAGE_FACE_SLACK_M = 0.2

/** The best elevation reading of an opening across the views that show its wall (the most confident one). */
function readOpeningOnViews(views: OpeningReadingInput['views'], interval: [number, number], solids: ReadonlyArray<[number, number]>, host: WallHost, wallTopY: number, printed: boolean): OpeningV2['elevation'] {
  let elevation: OpeningV2['elevation']
  for (const { view, raster } of views) {
    // A printed callout fixes the height; the contrast reader's band only places it.
    const byObject = printed ? null : wallAppearanceExtent(raster, view, interval, solids, host.floorY, wallTopY)
    const byContrast = elevationExtent(raster, view, interval, host.floorY, host.storeyHeightM)
    const ext = preferredElevationExtent(byObject, byContrast)
    if (!ext) continue
    // EXTERIOR-COMPLETE (Bakopy): an opening of this storey has its sill below the storey's wall head — an extent whose
    // sill is above it is something on the gable over the storey (a change of cladding), not this gap
    if (host.wallHeadY !== undefined && ext.sillY >= host.wallHeadY) continue
    const confidence = elevationConfidence(ext.contrast)
    if (!elevation || confidence > elevation.confidence) {
      // EXTERIOR-COMPLETE: what fills it, read inside the extent the elevation gives it
      const xa = view.pxOf(interval[0])
      const xb = view.pxOf(interval[1])
      const face = openingFace(raster, { x0: Math.min(xa, xb), x1: Math.max(xa, xb), y0: view.pyOf(ext.headY), y1: view.pyOf(ext.sillY) })
      elevation = { frameId: view.registration.frameId, sillY: ext.sillY, headY: ext.headY, contrast: ext.contrast, confidence, ...(face ? { face } : {}) }
    }
  }
  return elevation
}

/** On a gable end, a head above the soffit at the far jamb is raked along the roof; null where the head is level. */
function rakedHead(host: WallHost, interval: [number, number], widthM: number, headY: number, sillY: number): { profile: HeadProfile; headFarY: number; tallEdge: 'LOW' | 'HIGH'; notes: string[] } | null {
  if (!host.gable) return null
  const soffitLow = gableSoffitY(host.gable, interval[0])
  const soffitHigh = gableSoffitY(host.gable, interval[1])
  const tallEdge: 'LOW' | 'HIGH' = soffitLow >= soffitHigh ? 'LOW' : 'HIGH'
  const farSoffit = tallEdge === 'LOW' ? soffitHigh : soffitLow
  if (headY <= farSoffit + RAKE_SOFFIT_MARGIN_M) return null
  const headFarY = round6(headY - widthM * Math.tan((host.gable.pitchDeg * Math.PI) / 180))
  return { profile: 'RAKED_SINGLE', headFarY, tallEdge, notes: headFarY <= sillY + RAKE_MIN_CLEAR_M ? ['the raked head would meet the sill: the opening is narrower or lower than read'] : [] }
}

/** Whether a garage room's bounds own this stretch of wall: its face on the wall's plane, the gap within its span. */
function garageRoomHolds(bounds: { x0: number; z0: number; x1: number; z1: number }, host: WallHost, gap: [number, number], wallThicknessM: number): boolean {
  const face = host.facade === 'FRONT' ? bounds.z0 : host.facade === 'REAR' ? bounds.z1 : host.facade === 'WEST' ? bounds.x0 : bounds.x1
  const [r0, r1] = host.facade === 'FRONT' || host.facade === 'REAR' ? [bounds.x0, bounds.x1] : [bounds.z0, bounds.z1]
  return Math.abs(face - host.planeAt) <= wallThicknessM + GARAGE_FACE_SLACK_M && gap[0] >= r0 - wallThicknessM && gap[1] <= r1 + wallThicknessM
}

/** Openings in one wall: plan gaps, then callouts, then the elevations. */
/** The callouts of a plan that carry a reading, with their text placed in world metres. */
export function nearbyCallouts(plan: PlanFrameV2, callouts: readonly MetricEvidence[]): NearbyCallout[] {
  return callouts.flatMap((ev) => {
    if (!ev.textBox) return []
    const candidates = calloutCandidates(ev)
    if (!candidates) return []
    const cx = (ev.textBox.x0 + ev.textBox.x1) / 2
    const cy = (ev.textBox.y0 + ev.textBox.y1) / 2
    return [{ id: ev.id, rawText: ev.rawText, confidence: ev.confidence, textCentre: plan.toWorld(cx, cy), pixelCentre: [round6(cx), round6(cy)] as [number, number], candidates }]
  })
}

/** v3.46: a plan gap's identity for callout ownership: its host and its interval. */
export const gapOwnerKey = (host: Pick<WallHost, 'massId' | 'storeyIndex' | 'facade'>, interval: readonly [number, number]): string => `${host.massId}:${host.storeyIndex}:${host.facade}:${interval[0].toFixed(3)}:${interval[1].toFixed(3)}`

export function readWallOpenings(input: OpeningReadingInput, options: OpeningOptions = {}): OpeningV2[] {
  const opt = { ...DEFAULTS, ...options }
  const { plan, host } = input
  const gaps = input.gaps ?? planGaps(input.planRaster, plan, host, input.wallThicknessM, options)
  const out: OpeningV2[] = []
  const along = host.facade === 'FRONT' || host.facade === 'REAR' ? 'X' : 'Z'
  // 005W: the solid stretches of this wall, between its gaps — where an elevation shows what the wall looks like.
  const solids: Array<[number, number]> = []
  let solidFrom = Math.min(host.from, host.to)
  for (const g of [...gaps].sort((p, q) => p.interval[0] - q.interval[0])) {
    if (g.interval[0] > solidFrom) solids.push([solidFrom, g.interval[0]])
    solidFrom = Math.max(solidFrom, g.interval[1])
  }
  if (Math.max(host.from, host.to) > solidFrom) solids.push([solidFrom, Math.max(host.from, host.to)])
  // 005W: a view registered on the walls' band alone is a hypothesis about where this wall is on the render. It stands
  // only where most of the plan's gaps (at least two) read on it as openings closed by wall above — the gaps check the
  // registration; they never chose it. Otherwise the wall reads as if that view were not there.
  const wallTop = (interval: [number, number]): number => Math.min(host.floorY + host.storeyHeightM, host.eaveTopY ?? Number.POSITIVE_INFINITY, host.gable ? Math.max(gableSoffitY(host.gable, interval[0]), gableSoffitY(host.gable, interval[1])) : Number.POSITIVE_INFINITY)
  const views = input.views.filter((v) => {
    if (!v.bandOnly) return true
    const reads = gaps.map((g) => wallAppearanceExtent(v.raster, v.view, g.interval, solids, host.floorY, wallTop(g.interval)))
    const read = reads.filter((x) => x !== null).length
    const accepted = gaps.length >= 2 && read >= Math.ceil((2 * gaps.length) / 3)
    input.trace?.({ kind: 'BAND_VIEW_CHECK', frameId: v.view.registration.frameId, massId: host.massId, storey: host.storeyIndex, facade: host.facade, accepted, px: [v.view.pxOf(host.from), v.view.pxOf(host.to)], py: [v.view.pyOf(host.floorY), v.view.pyOf(host.floorY + host.storeyHeightM)], raster: [v.raster.width, v.raster.height], gaps: gaps.map((g, i) => ({ intervalM: g.interval, read: reads[i] ? { sillY: reads[i]?.sillY, headY: reads[i]?.headY } : null })) })
    if (accepted) input.onBandViewAccepted?.(v.view.registration.frameId)
    return accepted
  })
  // The callouts near this wall that carry a reading, with their text placed in world metres.
  const nearby = nearbyCallouts(plan, input.callouts)
  const calloutBoxes: PixelBox[] = input.callouts.flatMap((e) => (e.textBox ? [{ x0: e.textBox.x0 - 2, y0: e.textBox.y0 - 2, x1: e.textBox.x1 + 2, y1: e.textBox.y1 + 2 }] : []))
  for (const gap of gaps) {
    const [lo, hi] = gap.interval
    const widthPlan = round6(hi - lo)
    const centre = (lo + hi) / 2
    // The drawn wall band the gap was read on, across the wall, in sheet pixels.
    const predictedBand = along === 'X' ? (gap.pixelRect.y0 + gap.pixelRect.y1) / 2 : (gap.pixelRect.x0 + gap.pixelRect.x1) / 2
    // LINK-F1B: the symbols in a gap (leaf, swing, glazing, tracks) are read from the wall band the plan DRAWS beside the
    // gap, found within one wall's thickness of where the host predicts it; the host's predicted faces are a search
    // window, not ink. Where no consistent band is drawn beside both jambs, the prediction stands.
    // The symbols are drawn at the sheet's scale, whatever the chain ladder makes of the metres between its lines: they
    // are read in the sheet's scale about the gap (`symbolFrame`), the gap placed where the shared map puts it.
    const ink = drawnWallBand(input.planRaster, plan, host, [lo, hi], input.wallThicknessM)
    const symHost: WallHost = ink ? { ...host, centreAt: ink.centreAt } : host
    const symT = input.wallThicknessM
    const symPlan = symbolFrame(plan, along === 'X' ? { x: (lo + hi) / 2, z: symHost.centreAt } : { x: symHost.centreAt, z: (lo + hi) / 2 })
    const bandCentre = ink ? ink.centrePx : predictedBand
    const unresolved: string[] = []
    const matched = matchOpeningCallout({ centre, widthM: widthPlan }, host, nearby, opt.calloutReachM, !!input.trace, input.calloutOwners ? { owners: input.calloutOwners, key: gapOwnerKey(host, gap.interval) } : undefined)
    const weighed = matched.weighed
    let callout = matched.callout
    // The interval: the plan gap, its width corrected to the printed one about the gap's centre.
    const widthRead = callout ? round6(callout.widthCm / 100) : widthPlan
    const intervalRead: [number, number] = callout ? [round6(centre - widthRead / 2), round6(centre + widthRead / 2)] : [lo, hi]
    // LINK-F1C: on a wall that runs between the faces of the walls it abuts, a gap the plan draws up to such a face has
    // that wall for its jamb — which the model cannot say (an opening leaves wall on both sides; only a joined open
    // corner runs through an end). The opening keeps OPENING_END_JAMB_M of its own wall there, its source edge kept as
    // read on the other side, rather than a sliver of wall under a millimetre whose reveal lies in the other wall's face.
    const jambs = host.endsAtFaces ? endJambs(intervalRead, [host.from, host.to], !!callout) : undefined
    const interval: [number, number] = jambs ? jambs.interval : intervalRead
    const widthM = jambs ? round6(interval[1] - interval[0]) : widthRead
    const elevation = readOpeningOnViews(views, interval, solids, host, wallTop(interval), !!callout)
    // --- sill and head
    const narrowed = !!jambs && Math.abs(jambs.interval[1] - jambs.interval[0] - widthRead) > 1e-6
    const prov: OpeningV2['provenance'] = { interval: jambs ? 'ASSUMED_FOR_RENDERING' : 'SOURCE_DERIVED', width: narrowed ? 'ASSUMED_FOR_RENDERING' : callout ? (callout.widthCorroboratedByPlan ? 'SOURCE_CORROBORATED' : 'SOURCE_EXACT') : 'SOURCE_DERIVED', sill: 'UNRESOLVED', head: 'UNRESOLVED', profile: 'SOURCE_DERIVED', family: 'VISUAL_SEMANTIC' }
    const calloutConfidence = (): number | undefined => input.callouts.find((e) => e.id === callout?.evidenceId)?.confidence
    const read = resolveSillAndHead(host, { callout, elevation }, (h, drawn, candidates) => ({ weak: weakPrintedHeight(calloutConfidence(), h, drawn, candidates), confidence: calloutConfidence() ?? 0 }))
    let heightsAssumed = false
    let doorBySymbol = false
    let doorSwing = false
    let sillY: number
    let headY: number
    if (read) {
      ;({ sillY, headY, callout } = read)
      prov.sill = read.sill
      prov.head = read.head
      unresolved.push(...read.notes)
    } else {
      // Nothing reads this opening's heights. An assumed sill is not evidence of what the opening is: only the plan's
      // own door symbol makes a door; anything else is drawn as a window at the conventional sill and head, and both
      // the kind and the heights are named as assumed. A gap a door's width with no glazing drawn across it is a door
      // on the ground storey (an entrance); above it, where an outside door needs a balcony, only a drawn swing makes one.
      heightsAssumed = true
      doorSwing = doorSwingDrawn(input.planRaster, symPlan, symHost, interval, symT)
      // Glazing is either symbol — dark ink or the light lines a frame and glass are drawn with.
      doorBySymbol = widthM <= DOOR_MAX_WIDTH_M && !glazingDrawn(input.planRaster, symPlan, symHost, interval, symT) && !glazingLinesDrawn(input.planRaster, symPlan, symHost, interval, symT, bandCentre) && (doorSwing || host.storeyIndex === 0)
      sillY = doorBySymbol ? host.floorY : round6(host.floorY + CONVENTIONS.windowSill)
      headY = round6(host.floorY + (doorBySymbol ? ASSUMED_DOOR_HEAD_M : CONVENTIONS.openingHead))
      prov.sill = 'ASSUMED_FOR_RENDERING'
      prov.head = 'ASSUMED_FOR_RENDERING'
      unresolved.push('sill and head (no callout read and no elevation shows this wall)')
      if (!doorBySymbol) unresolved.push('kind (no callout, no elevation and no door symbol on the plan: drawn as a window, not read as one)')
      else if (!doorSwing) unresolved.push('kind (an empty ground-storey gap a door wide, read as a door by the plan convention; no swing drawn)')
    }
    // --- under the eaves. A head nothing read is a convention; where it would reach above the wall the roof stops it
    // at, it is lowered under the eaves while a window of at least MIN_ASSUMED_WINDOW_M remains. Below that the gap
    // holds no window the convention can draw — a knee wall — and it is refused by name. A read height is never moved.
    if (heightsAssumed && host.eaveTopY !== undefined && headY > host.eaveTopY - EAVE_CLEARANCE_M) {
      const lowered = round6(host.eaveTopY - EAVE_CLEARANCE_M)
      if (lowered - sillY < MIN_ASSUMED_WINDOW_M) {
        input.onRefused?.({ interval: [lo, hi], why: `a ${widthPlan.toFixed(2)} m gap in the ${host.facade.toLowerCase()} wall of ${host.massId} on storey ${host.storeyIndex}, under the eaves: the wall stops ${(host.eaveTopY - host.floorY).toFixed(2)} m above the floor, too low for the assumed ${(headY - sillY).toFixed(2)} m window from ${(sillY - host.floorY).toFixed(2)} m (a knee wall; no callout or elevation reads an opening there) — not built` })
        input.trace?.({ kind: 'OPENING_GAP', id: null, frameId: plan.frameId, massId: host.massId, storey: host.storeyIndex, facade: host.facade, pixelRect: gap.pixelRect, intervalM: [round6(lo), round6(hi)], widthPlanM: widthPlan, callouts: weighed, decision: 'REFUSED', reason: 'under the eaves, too low for an assumed window' })
        continue
      }
      unresolved.push(`head lowered from ${(headY - host.floorY).toFixed(2)} to ${(lowered - host.floorY).toFixed(2)} m above the floor, under the eaves (assumed heights)`)
      headY = lowered
    }
    const raked = rakedHead(host, interval, widthM, headY, sillY)
    const profile = raked?.profile ?? 'RECTANGULAR'
    const headFarY = raked?.headFarY
    const tallEdge = raked?.tallEdge
    if (raked) {
      prov.profile = 'SOURCE_DERIVED'
      unresolved.push(...raked.notes)
    }
    // --- family
    // v3.54.15: a sill read on a view whose ground is itself uncertain by more than the sill's height above the floor
    // says nothing about whether the opening reaches the floor; its kind is the plan's (door symbol, swing, glazing), as
    // when nothing read its heights. The heights stay as read; only the family is not taken from them.
    const groundError = elevation ? input.groundErrorByFrame?.get(elevation.frameId) ?? 0 : 0
    const sillAbove = sillY - host.floorY
    const kindByPlan = !!elevation && read?.sill === 'IMAGE_METRIC_REGISTERED' && sillAbove >= REACHES_FLOOR_M && sillAbove <= groundError
    if (kindByPlan) {
      doorSwing = doorSwingDrawn(input.planRaster, symPlan, symHost, interval, symT)
      doorBySymbol = widthM <= DOOR_MAX_WIDTH_M && !glazingDrawn(input.planRaster, symPlan, symHost, interval, symT) && !glazingLinesDrawn(input.planRaster, symPlan, symHost, interval, symT, bandCentre) && (doorSwing || host.storeyIndex === 0)
      unresolved.push(`kind (its sill ${sillAbove.toFixed(2)} m above the floor was read on a view whose ground is ${groundError.toFixed(2)} m from the section's terrain: the plan's symbols decide door or window)`)
    }
    const mouth = input.vehicleMouth
    const mouthGap = !!mouth && host.storeyIndex === 0 && Math.min(hi, mouth.to) - Math.max(lo, mouth.from) >= 0.8 * Math.max(widthPlan, mouth.to - mouth.from) && !glazingDrawn(input.planRaster, symPlan, symHost, interval, symT)
    const reachesFloor = sillY - host.floorY < REACHES_FLOOR_M
    const tracks = host.storeyIndex === 0 && widthPlan >= VEHICLE_DOOR_MIN_WIDTH_M && (heightsAssumed || reachesFloor) ? overheadDoorTracks(input.planRaster, symPlan, symHost, [lo, hi], symT) : undefined
    const garageRoom = (input.garageRooms ?? []).find((g) => garageRoomHolds(g.bounds, host, [lo, hi], input.wallThicknessM))
    const decision = classifyOpeningFamily({
      storeyIndex: host.storeyIndex,
      widthM,
      sillAboveFloorM: sillY - host.floorY,
      heightM: headY - sillY,
      heightsAssumed: heightsAssumed || kindByPlan,
      doorBySymbol,
      doorSwing,
      ...(mouthGap && mouth ? { vehicleMouth: { why: mouth.why } } : {}),
      ...(tracks ? { overheadTracks: { why: tracks.why } } : {}),
      attachedSingleStorey: input.attachedSingleStorey,
      ...(garageRoom ? { garageRoom: { why: garageRoom.why } } : {}),
      ...(() => {
        // EXTERIOR-COMPLETE: the face, from the elevation's own extent; or, when heights came from a callout and no
        // extent was fitted, inside the resolved interval and heights on the facade's registered views
        if (elevation?.face) return { face: elevation.face }
        // a view refused for heights still places an opening along its wall, and the face is read well inside it
        for (const { view, raster } of [...views, ...(input.faceViews ?? [])]) {
          const xa = view.pxOf(lo)
          const xb = view.pxOf(hi)
          const face = openingFace(raster, { x0: Math.min(xa, xb), x1: Math.max(xa, xb), y0: view.pyOf(headY), y1: view.pyOf(sillY) })
          if (face) return { face }
        }
        return {}
      })(),
      ...(input.garageStated ? { garageStated: true } : {}),
      symbols: {
        glazed: () => glazingDrawn(input.planRaster, symPlan, symHost, interval, symT) || glazingLinesDrawn(input.planRaster, symPlan, symHost, interval, symT, bandCentre),
        leaf: () => doorLeafFound(input.planRaster, symPlan, symHost, interval, symT, calloutBoxes, input.trace ? (d) => input.trace?.({ kind: 'DOOR_LEAF_DEBUG', interval: [round6(lo), round6(hi)], facade: host.facade, massId: host.massId, ...d }) : undefined),
        swingDrawn: () => doorSwingDrawn(input.planRaster, symPlan, symHost, interval, symT),
        leaves: () => drawnLeaves(input.planRaster, symPlan, symHost, interval, symT, calloutBoxes, input.trace ? (d) => input.trace?.({ kind: 'DOOR_LEAVES_DEBUG', interval: [round6(lo), round6(hi)], facade: host.facade, massId: host.massId, ...d }) : undefined),
      },
    })
    const family = decision.family
    const leaf = decision.leaf
    const leaves = decision.leaves
    if (decision.provenance) prov.family = decision.provenance
    if (decision.vehicleDoorAssumedHeights) {
      sillY = host.floorY
      headY = round6(host.floorY + CONVENTIONS.openingHead)
      for (let k = unresolved.length - 1; k >= 0; k -= 1) if (unresolved[k].startsWith('kind (')) unresolved.splice(k, 1)
    }
    unresolved.push(...decision.notes)
    const mullions = gap.stubs.map(([s0, s1]) => round6(((s0 + s1) / 2 - interval[0]) / widthM)).filter((f) => f > 0.05 && f < 0.95)
    const confidence = round6(Math.min(0.92, 0.5 + (callout ? 0.2 : 0) + (elevation ? 0.15 : 0) + (callout && elevation && prov.head === 'SOURCE_CORROBORATED' ? 0.07 : 0)))
    input.trace?.({ kind: 'OPENING_GAP', id: `opening-${host.storeyIndex}-${host.facade.toLowerCase()}-${input.index}-${out.length}`, frameId: plan.frameId, massId: host.massId, storey: host.storeyIndex, facade: host.facade, pixelRect: gap.pixelRect, intervalM: [round6(lo), round6(hi)], widthPlanM: widthPlan, callouts: weighed, callout: callout ? { widthCm: callout.widthCm, heightCm: callout.heightCm, evidenceId: callout.evidenceId } : null, elevation: elevation ? { frameId: elevation.frameId, sillY: elevation.sillY, headY: elevation.headY } : null, family, ...(leaf ? { leaf } : {}), ...(leaves ? { leaves } : {}), provenanceFamily: prov.family, sillY: round6(sillY), headY: round6(headY), unresolved })
    out.push({
      id: `opening-${host.storeyIndex}-${host.facade.toLowerCase()}-${input.index}-${out.length}`,
      storeyIndex: host.storeyIndex,
      massId: host.massId,
      facade: host.facade,
      planeAt: host.planeAt,
      interval,
      widthM,
      sillY: round6(sillY),
      headY: round6(headY),
      headFarY,
      tallEdge,
      profile,
      family,
      ...(leaf ? { leaf } : {}),
      ...(leaves ? { leaves } : {}),
      ...(decision.glazingToFloor ? { glazingToFloor: decision.glazingToFloor } : {}),
      callout,
      elevation,
      mullions,
      planGap: { frameId: plan.frameId, pixelRect: gap.pixelRect },
      provenance: prov,
      uncertaintyM: callout ? 0.03 : 0.06,
      unresolved,
      confidence,
      why: `a ${widthPlan.toFixed(2)} m gap in the ${host.facade.toLowerCase()} wall of ${host.massId} on storey ${host.storeyIndex}${callout ? `, printed ${callout.widthCm}/${callout.heightCm}` : ', no callout read'}${elevation ? `, ${(elevation.headY - elevation.sillY).toFixed(2)} m tall on the elevation` : ', not read on an elevation'}${profile === 'RAKED_SINGLE' ? `; on a gable end its head rakes from ${headY.toFixed(2)} to ${headFarY?.toFixed(2)}` : ''}${jambs ? `; ${jambs.why}` : ''}`,
    })
  }
  // 005W-N1: a gap nothing read — no callout, no elevation — beside one of the same width (within 0.05 m) on the same
  // wall and storey whose callout was read, is drawn like it: its sill, head and kind, named as assumed for rendering
  // with the sibling it follows. Only a rectangular head under the wall's top, and only from a printed sibling; nothing
  // is measured by it, and the kind it takes stays assumed.
  for (const o of out) {
    if (o.callout || o.elevation || o.provenance.sill !== 'ASSUMED_FOR_RENDERING' || o.provenance.head !== 'ASSUMED_FOR_RENDERING') continue
    const sibling = out.find((x) => x !== o && x.callout && x.provenance.head !== 'UNRESOLVED' && x.profile === 'RECTANGULAR' && Math.abs(x.widthM - o.widthM) <= 0.05)
    if (!sibling) continue
    if (host.gable && sibling.headY > Math.min(gableSoffitY(host.gable, o.interval[0]), gableSoffitY(host.gable, o.interval[1])) - 0.05) continue
    if (host.eaveTopY !== undefined && sibling.headY > host.eaveTopY - EAVE_CLEARANCE_M) continue
    o.sillY = sibling.sillY
    o.headY = sibling.headY
    o.family = sibling.family
    o.unresolved = [...o.unresolved.filter((u) => !u.startsWith('sill and head') && !u.startsWith('kind')), `sill, head and kind assumed from ${sibling.id}, the same ${o.widthM.toFixed(2)} m width on this wall, printed ${sibling.callout?.widthCm}/${sibling.callout?.heightCm}`]
    // E13 (a balcony with two 1.79 m doors, one printed): a French window's kind is decided once the
    // balconies stand (`stepOutDoors`), so the note that defers it is the sibling's kind too
    if (sibling.glazingToFloor === 'FRENCH_WINDOW') {
      o.glazingToFloor = 'FRENCH_WINDOW'
      o.unresolved.push(FRENCH_WINDOW_NOTE)
    }
    o.provenance = { ...o.provenance, family: 'VISUAL_SEMANTIC' }
    o.why = `${o.why}; drawn like ${sibling.id} (the same width on this wall, printed)`
  }
  return out
}

/**
 * 005Y-N2: a door's plan symbol beside a gap, read strictly, on the face it is drawn on (a door opens in or out): a leaf
 * drawn open — a thin straight run of ink square to the wall, from the wall's face at one jamb, as long as the gap is wide and
 * ending there (paper on its line past 1.1 of the width) — and the arc it sweeps from its tip to the other jamb, inked
 * on most of its length about a pivot in the wall's thickness, where the frame stands. Ink is read against the paper
 * or the room's fill in front of the gap, not a fixed grey: a leaf is often a light line over a tinted floor. Hatching,
 * furniture, a cupboard's edge or a label make ink in the square in front of the gap but not this figure; the
 * ink-fraction test (`doorSwingDrawn`) cannot tell them apart. Leaf and arc are lines — paper a hand's breadth to either
 * side — where a planter's shrubs, a hatched floor or a filled symbol are blots.
 */
export function doorLeafDrawn(raster: Raster, plan: PlanFrameV2, host: WallHost, interval: [number, number], wallThicknessM: number, occluders: readonly PixelBox[] = []): boolean {
  return doorLeafFound(raster, plan, host, interval, wallThicknessM, occluders) !== undefined
}

/** 005Y-N4 (C): a pixel rectangle printed over the drawing (a callout's ring): what lies under it is not seen. */
export type PixelBox = { x0: number; y0: number; x1: number; y1: number }
/** 005Y-N4 (C): a drawn leaf and its arc: which way it opens (IN: into the body) and at which end of the gap it hangs. */
export type DrawnDoorLeaf = { swing: 'IN' | 'OUT'; hingeAt: 'LOW' | 'HIGH' }

/**
 * 005Y-N4 (C): `doorLeafDrawn`, telling which side of the wall the leaf and its arc are drawn on and at which jamb the
 * leaf hangs. A callout printed over the arc (as a door's own size often is, beside it) hides it: samples under an
 * `occluders` box are unseen, neither ink nor paper, and the arc is judged on what is seen: at least half of it, or a
 * third of it inked nearly throughout. With nothing hidden the test is `doorLeafDrawn`'s, unchanged.
 */
export function doorLeafFound(raster: Raster, plan: PlanFrameV2, host: WallHost, interval: [number, number], wallThicknessM: number, occluders: readonly PixelBox[] = [], debug?: (record: Record<string, unknown>) => void): DrawnDoorLeaf | undefined {
  const w = interval[1] - interval[0]
  const into = host.facade === 'FRONT' || host.facade === 'WEST' ? 1 : -1
  // v3.45: a plan draws the leaf the frame's width short of the gap as often as the gap's full width (Aurory's rear
  // 100/230 door: a 0.82 leaf, its arc to match). A leaf within a sidelight's width of the gap is the gap's own leaf
  // (`SIDELIGHT_MIN_M`), so its length is searched from the gap's width down to that, the leaf as long as its arc's
  // radius about a pivot at the wall's face (the strict test; a pivot inside the wall would let a leaf beside a fixed
  // light pass as the gap's own); shorter than that it is a leaf beside a fixed light, `drawnLeaves`'s to read.
  const step = (plan.mppX + plan.mppY) / 2
  const shorter: number[] = []
  for (let r = w - step; r >= Math.max(PARTIAL_LEAF_MIN_M, w - SIDELIGHT_MIN_M) - 1e-9; r -= step) shorter.push(r)
  let found: DrawnDoorLeaf | undefined
  ;[into, -into].some((inward) => {
    const probe = leafProbe(raster, plan, host, interval, wallThicknessM, occluders, inward as 1 | -1, debug)
    for (const hingeAt of ['LOW', 'HIGH'] as const) {
      if (probe.test(hingeAt, w) || shorter.some((r) => probe.test(hingeAt, r))) {
        found = { swing: inward === into ? 'IN' : 'OUT', hingeAt }
        return true
      }
    }
    return false
  })
  return found
}

/** N8-03B: a leaf the plan draws shorter than the gap it stands in: which jamb it hangs at, how long it is, which way it swings. */
export type DrawnPartialLeaf = { hingeAt: 'LOW' | 'HIGH'; lengthM: number; swing: 'IN' | 'OUT' }
/**
 * N8-03B: the leaves of a gap wider than any one of them — one leaf beside a fixed light, or two leaves meeting — as
 * the plan draws them. `leaves` runs from the gap's LOW jamb to its HIGH one.
 */
export type DrawnLeaves = { arrangement: 'LEAF_AND_LIGHT' | 'DOUBLE'; leaves: DrawnPartialLeaf[]; why: string }

/** A leaf this short is not drawn for a person to pass (m). */
export const PARTIAL_LEAF_MIN_M = 0.55
/** A fixed light beside a leaf is at least this wide (m); a leaf within this of the gap's width is the gap's own leaf. */
export const SIDELIGHT_MIN_M = 0.25
/** Two leaves meet when their lengths add up to the gap within this share of its width. */
export const DOUBLE_LEAF_TOLERANCE = 0.12

/**
 * N8-03B: the leaves the plan draws in a gap where no leaf as wide as the gap is drawn — `doorLeafFound`'s own test
 * (a leaf line at a jamb, paper past its tip and beside it, its arc thin and inked), with the leaf's length searched
 * from `PARTIAL_LEAF_MIN_M` to the gap's width less `SIDELIGHT_MIN_M`, at each jamb and on each side of the wall:
 *
 *   - one jamb holds a leaf, the other none: a leaf beside a fixed light, the light the rest of the gap;
 *   - both jambs hold one, on the same side, the lengths that pass at the two able to add up to the gap
 *     (`DOUBLE_LEAF_TOLERANCE`): two leaves meeting;
 *   - anything else (two leaves that overlap or leave a gap between them, or swing to opposite sides): nothing — the
 *     drawing is not read as either, and the gap stays what it was.
 *
 * A length passes when the leaf and its arc pass about a pivot at the wall's face (the leaf as long as the arc's
 * radius, `doorLeafFound`'s test) or about a pivot inside the wall's thickness (the leaf drawn past the face only by
 * the radius less the pivot's depth): plans draw the hinge at either. The pass admits a pixel of tolerance either side
 * of the arc, so a run of lengths passes about the drawn one; the leaf's length is the radius of the circle fitted to
 * the arc's own ink (`fitArc`), which must fall within the run. Nothing here sizes the opening: the gap is the plan's,
 * the leaf divides it.
 */
export function drawnLeaves(raster: Raster, plan: PlanFrameV2, host: WallHost, interval: [number, number], wallThicknessM: number, occluders: readonly PixelBox[] = [], debug?: (record: Record<string, unknown>) => void): DrawnLeaves | undefined {
  const w = interval[1] - interval[0]
  const into = host.facade === 'FRONT' || host.facade === 'WEST' ? 1 : -1
  const step = (plan.mppX + plan.mppY) / 2
  const longest = w - SIDELIGHT_MIN_M
  if (longest < PARTIAL_LEAF_MIN_M) return undefined
  type Jamb = { hingeAt: 'LOW' | 'HIGH'; run: [number, number]; fit?: { radiusM: number; pivotM: number; points: number }; swing: 'IN' | 'OUT' }
  const sides: Array<{ inward: 1 | -1; jambs: Jamb[] }> = []
  for (const inward of [into, -into] as Array<1 | -1>) {
    const probe = leafProbe(raster, plan, host, interval, wallThicknessM, occluders, inward)
    const jambs: Jamb[] = []
    const passed: Record<string, number[]> = {}
    for (const hingeAt of ['LOW', 'HIGH'] as const) {
      const passing: number[] = []
      for (let r = PARTIAL_LEAF_MIN_M; r <= longest + 1e-9; r += step) if (probe.test(hingeAt, r, true) || probe.test(hingeAt, r, false)) passing.push(r)
      passed[hingeAt] = passing.map(round6)
      if (passing.length === 0) continue
      const run: [number, number] = [passing[0], passing[passing.length - 1]]
      const fit = probe.fitArc(hingeAt, passing[Math.floor((passing.length - 1) / 2)], 0)
      jambs.push({ hingeAt, run, ...(fit ? { fit } : {}), swing: inward === into ? 'IN' : 'OUT' })
    }
    debug?.({ inward, passingLengthsM: passed, fits: Object.fromEntries(jambs.map((j) => [j.hingeAt, j.fit ?? null])) })
    if (jambs.length > 0) sides.push({ inward, jambs })
  }
  if (sides.length !== 1) return undefined
  const { jambs } = sides[0]
  if (jambs.length === 1) {
    // one leaf: its length is the arc's radius fitted to the ink, which must lie within the run that passed (a fit
    // pulled off it by other ink is no measurement, and the leaf is not read)
    const [j] = jambs
    const r = j.fit?.radiusM
    if (r === undefined || r < j.run[0] - 0.1 || r > j.run[1] + 0.1 || r > longest + 0.05) return undefined
    const leaf: DrawnPartialLeaf = { hingeAt: j.hingeAt, lengthM: round6(Math.min(r, longest)), swing: j.swing }
    return { arrangement: 'LEAF_AND_LIGHT', leaves: [leaf], why: `a leaf ${leaf.lengthM.toFixed(2)} m long is drawn at the ${leaf.hingeAt === 'LOW' ? 'low' : 'high'} jamb of the ${w.toFixed(2)} m gap, with its arc; the other ${(w - leaf.lengthM).toFixed(2)} m holds no leaf: a fixed light` }
  }
  // two leaves: their arcs meet, and each one's ink is the other's neighbour, so no circle is fitted; the pair stands
  // when the lengths that pass at the two jambs can add up to the gap, and each leaf takes the length nearest an even
  // share that does
  const [lo, hi] = jambs
  const tol = DOUBLE_LEAF_TOLERANCE * w
  if (lo.run[0] + hi.run[0] > w + tol || lo.run[1] + hi.run[1] < w - tol) return undefined
  const r1 = Math.min(Math.max(w / 2, lo.run[0]), lo.run[1])
  const r2 = Math.min(Math.max(w - r1, hi.run[0]), hi.run[1])
  const leaves: DrawnPartialLeaf[] = [
    { hingeAt: 'LOW', lengthM: round6(r1), swing: lo.swing },
    { hingeAt: 'HIGH', lengthM: round6(r2), swing: hi.swing },
  ]
  return { arrangement: 'DOUBLE', leaves, why: `two leaves are drawn from both jambs of the ${w.toFixed(2)} m gap with their arcs, meeting (${leaves[0].lengthM.toFixed(2)} and ${leaves[1].lengthM.toFixed(2)} m): a pair of leaves` }
}

/**
 * The leaf-and-arc test of `doorLeafFound` on one side of the wall, for a leaf of a stated length hung at one jamb: the
 * leaf a line from the jamb (up to a leaf's thickness off it) as long as the leaf, paper past its tip and a hand's
 * breadth beside it, and the arc of that radius about a pivot in the wall's thickness, inked from 6° to 84° off the
 * wall. The paper is judged over the whole gap, as `doorLeafFound` always has. With the radius the gap's width this is
 * `doorLeafFound`'s test exactly.
 */
function leafProbe(raster: Raster, plan: PlanFrameV2, host: WallHost, interval: [number, number], wallThicknessM: number, occluders: readonly PixelBox[], inward: 1 | -1, debug?: (record: Record<string, unknown>) => void): { test: (hingeAt: 'LOW' | 'HIGH', radiusM: number, pivotAware?: boolean) => boolean; fitArc: (hingeAt: 'LOW' | 'HIGH', r0: number, p0: number) => { radiusM: number; pivotM: number; points: number } | undefined } {
  const w = interval[1] - interval[0]
  const alongX = host.facade === 'FRONT' || host.facade === 'REAR'
  const step = (plan.mppX + plan.mppY) / 2
  const hidden = (p: { x: number; y: number }): boolean => occluders.some((b) => p.x >= b.x0 && p.x <= b.x1 && p.y >= b.y0 && p.y <= b.y1)
  const inner = host.centreAt + (inward * wallThicknessM) / 2
  const at = (along: number, depth: number): { x: number; y: number } => (alongX ? plan.toPixel(along, inner + inward * depth) : plan.toPixel(inner + inward * depth, along))
  const ground: number[] = []
  for (let u = 0.1; u <= 0.9; u += 0.1) {
    for (let v = 0.1; v <= 0.9; v += 0.1) {
      const p = at(interval[0] + u * w, v * w)
      ground.push(lumaOf(raster, Math.round(p.x), Math.round(p.y)))
    }
  }
  ground.sort((a, b) => a - b)
  const paper = ground[Math.floor(ground.length / 2)]
  const dark = (p: { x: number; y: number }): boolean => {
    for (let dy = -1; dy <= 1; dy += 1) for (let dx = -1; dx <= 1; dx += 1) if (lumaOf(raster, Math.round(p.x) + dx, Math.round(p.y) + dy) < paper - 35) return true
    return false
  }
  const share = (from: number, to: number, along: number): number => {
    let k = 0
    let n = 0
    for (let d = from; d <= to; d += step) {
      if (hidden(at(along, d))) continue
      n += 1
      if (dark(at(along, d))) k += 1
    }
    return n === 0 ? 0 : k / n
  }
  // `pivotAware` (N8-03B, partial leaves): the leaf hangs at a pivot in the wall's thickness, so the part of it drawn
  // past the wall's inner face is the arc's radius less the pivot's depth in the wall, and the leaf is tested at that
  // length for each pivot the arc is tried about. Without it — `doorLeafFound`'s test, kept exactly — the leaf is tested
  // at the radius once, before any pivot.
  // N8-03B: the arc's own radius, fitted to its ink: every inked point of the ring of half-width `band` about the
  // trial radius `r0` and pivot `p0`, 15° to 75° off the wall (clear of the leaf and the wall's face), fitted in the
  // least squares to a circle centred on the jamb's line, `u² + (v − p)² = r²` (u along the wall from the jamb, v the
  // depth past the face; linear in p and r² − p²), twice, the second time about the first fit
  const fitArc = (hingeAt: 'LOW' | 'HIGH', r0: number, p0: number): { radiusM: number; pivotM: number; points: number } | undefined => {
    const [hinge, towards] = hingeAt === 'LOW' ? [interval[0], 1] : [interval[1], -1]
    let r = r0
    let p = p0
    let points = 0
    for (const band of [0.12, 0.06]) {
      let sv = 0
      let s1 = 0
      let svv = 0
      let sy = 0
      let svy = 0
      points = 0
      for (let u = 0; u <= r + band; u += step) {
        for (let v = -wallThicknessM; v <= p + r + band; v += step) {
          const dist = Math.hypot(u, v - p)
          if (dist < r - band || dist > r + band) continue
          const deg = (Math.atan2(v - p, u) * 180) / Math.PI
          if (deg < 15 || deg > 75) continue
          const q = at(hinge + towards * u, v)
          if (hidden(q) || lumaOf(raster, Math.round(q.x), Math.round(q.y)) >= paper - 35) continue
          const y = u * u + v * v
          sv += v
          s1 += 1
          svv += v * v
          sy += y
          svy += v * y
          points += 1
        }
      }
      // normal equations of y = (2v)·p + c
      const det = 4 * svv * s1 - 2 * sv * (2 * sv)
      if (points < 8 || Math.abs(det) < 1e-12) return undefined
      const pp = (svy * 2 * s1 - 2 * sv * sy) / det
      const c = (4 * svv * sy - 4 * sv * svy) / det
      const rr2 = c + pp * pp
      if (!(rr2 > 0)) return undefined
      p = pp
      r = Math.sqrt(rr2)
    }
    return { radiusM: round6(r), pivotM: round6(p), points }
  }
  const test = (hingeAt: 'LOW' | 'HIGH', r: number, pivotAware = false): boolean => {
    const [hinge, towards] = hingeAt === 'LOW' ? [interval[0], 1] : [interval[1], -1]
    // a leaf is a line: paper a hand's breadth from it on the gap's side, away from the wall (on its other side a
    // partition may run along it; a row of shrubs in a planter, a hatched or filled area, is ink on both)
    const thinLeaf = (along: number, length: number): number => {
      let k = 0
      let n = 0
      for (let d = 0.2 * length; d <= 0.9 * length; d += step) {
        if (!dark(at(along, d)) || hidden(at(along + towards * 0.1, d))) continue
        n += 1
        if (!dark(at(along + towards * 0.1, d))) k += 1
      }
      return n === 0 ? 0 : k / n
    }
    // the leaf, at an offset from the jamb up to a leaf's thickness, drawn `length` past the wall's face
    const leafLine = (length: number): number | undefined => {
      for (let off = 0; off <= 0.12; off += step) {
        const along = hinge + towards * off
        if (share(0, 0.9 * length, along) >= 0.8 && share(1.1 * length, 1.3 * length, along) <= 0.3 && thinLeaf(along, length) >= 0.7) return along
      }
      return undefined
    }
    // the arc, its radius the leaf's length, inked from 6° to 84° off the wall — reaching the far end of the leaf's
    // sweep and the leaf's tip — and a line, paper a hand's breadth inside and outside it, from 30° on (nearer the wall
    // it runs into the wall's own ink), about one pivot in the wall's thickness
    const arcAbout = (tip: number, pivot: number): boolean => {
      let inked = 0
      let n = 0
      let thin = 0
      let m = 0
      let samples = 0
      for (let deg = 6; deg <= 84; deg += 3) {
        const a = (deg * Math.PI) / 180
        const on = (rr: number): boolean => dark(at(tip + towards * rr * Math.cos(a), pivot + rr * Math.sin(a)))
        samples += 1
        if (hidden(at(tip + towards * r * Math.cos(a), pivot + r * Math.sin(a)))) continue
        n += 1
        if (!on(r)) continue
        inked += 1
        if (deg < 30) continue
        m += 1
        if (!on(r - 0.1) && !on(r + 0.1)) thin += 1
      }
      // unhidden, the arc as before; partly under a callout, a third of it seen and inked nearly throughout
      const seenEnough = (n >= samples / 2 && inked / n >= 0.6) || (n < samples && n >= samples / 3 && inked / n >= 0.9)
      if (debug && inked > 0 && !pivotAware) debug({ inward, hingeAt, pivot: round6(pivot), samples, seen: n, inked, thin, m })
      return seenEnough && m > 0 && thin / m >= 0.5
    }
    if (pivotAware) {
      for (let pivot = -wallThicknessM; pivot <= 0.1 * r; pivot += step) {
        const length = r + Math.min(0, pivot)
        if (length < 0.3) continue
        const tip = leafLine(length)
        if (tip !== undefined && arcAbout(tip, pivot)) return true
      }
      return false
    }
    const leafAt = leafLine(r)
    debug?.({ inward, hingeAt, leafAt: leafAt === undefined ? null : round6(leafAt), leafShares: [0, 0.03, 0.06, 0.09, 0.12].map((off) => { const al = hinge + towards * off; return [round6(share(0, 0.9 * r, al)), round6(share(1.1 * r, 1.3 * r, al)), round6(thinLeaf(al, r))] }) })
    if (leafAt === undefined) return false
    for (let pivot = -wallThicknessM; pivot <= 0.1 * r; pivot += step) if (arcAbout(leafAt, pivot)) return true
    return false
  }
  return { test, fitArc }
}

/** Thin glazing lines drawn across the gap within the wall's thickness: a window or a glazed screen. */
function glazingDrawn(raster: Raster, plan: PlanFrameV2, host: WallHost, interval: [number, number], wallThicknessM: number): boolean {
  const along = host.facade === 'FRONT' || host.facade === 'REAR' ? 'X' : 'Y'
  const mpp = (plan.mppX + plan.mppY) / 2
  const half = (wallThicknessM * 0.45) / mpp
  const a0 = along === 'X' ? plan.toPixel(interval[0] + 0.1, host.centreAt) : plan.toPixel(host.centreAt, interval[1] - 0.1)
  const a1 = along === 'X' ? plan.toPixel(interval[1] - 0.1, host.centreAt) : plan.toPixel(host.centreAt, interval[0] + 0.1)
  const from = Math.round(Math.min(a0.x, a1.x, a0.y, a1.y) === Math.min(a0.x, a1.x) && along === 'X' ? Math.min(a0.x, a1.x) : Math.min(a0.y, a1.y))
  const to = Math.round(along === 'X' ? Math.max(a0.x, a1.x) : Math.max(a0.y, a1.y))
  const centre = along === 'X' ? a0.y : a0.x
  let withInk = 0
  let n = 0
  for (let i = from; i <= to; i += 1) {
    let dark = 0
    for (let d = -Math.ceil(half); d <= Math.ceil(half); d += 1) {
      const l = along === 'X' ? lumaOf(raster, i, centre + d) : lumaOf(raster, centre + d, i)
      if (l < 160) dark += 1
    }
    n += 1
    if (dark >= 1 && dark <= Math.max(2, half * 0.6)) withInk += 1
  }
  return n > 0 && withInk / n >= 0.6
}

/** 005V-N3: a thin glazing line is darker than a floor fill or the paper, lighter than wall ink allows for. */
const GLAZING_LINE_LUMA = 215
/** 005V-N3: how far either side of the drawn band's centre the glazing lines are looked for. */
const GLAZING_WINDOW_M = 0.25

/**
 * 005V-N3: the light glazing symbol. Many plans draw a window's frame and glass as thin grey lines across the gap,
 * lighter than wall ink (and than the dark-ink test above), between the room's floor fill and the paper outside. A
 * door's gap carries at most one such line — the threshold where the floor fill meets the paper — so a column with
 * two or more distinct thin lines across the drawn wall band is glazed, and the gap is glazed where most of its columns
 * are. The band is the drawn one (`bandCentrePx`, where the gap was read), not the registered face. 005W: consulted
 * only for a gap whose heights an elevation read; the span runs along the wall (x for a front or rear wall, y for a
 * side one).
 */
function glazingLinesDrawn(raster: Raster, plan: PlanFrameV2, host: WallHost, interval: [number, number], wallThicknessM: number, bandCentrePx: number): boolean {
  const along = host.facade === 'FRONT' || host.facade === 'REAR' ? 'X' : 'Y'
  const mpp = (plan.mppX + plan.mppY) / 2
  const half = Math.max((wallThicknessM * 0.45) / mpp, GLAZING_WINDOW_M / mpp)
  const a0 = along === 'X' ? plan.toPixel(interval[0] + 0.1, host.centreAt) : plan.toPixel(host.centreAt, interval[1] - 0.1)
  const a1 = along === 'X' ? plan.toPixel(interval[1] - 0.1, host.centreAt) : plan.toPixel(host.centreAt, interval[0] + 0.1)
  const from = Math.round(along === 'X' ? Math.min(a0.x, a1.x) : Math.min(a0.y, a1.y))
  const to = Math.round(along === 'X' ? Math.max(a0.x, a1.x) : Math.max(a0.y, a1.y))
  let glazed = 0
  let n = 0
  for (let i = from; i <= to; i += 1) {
    let lines = 0
    let inLine = false
    for (let d = -Math.ceil(half); d <= Math.ceil(half); d += 1) {
      const l = along === 'X' ? lumaOf(raster, i, bandCentrePx + d) : lumaOf(raster, bandCentrePx + d, i)
      const line = l < GLAZING_LINE_LUMA
      if (line && !inLine) lines += 1
      inLine = line
    }
    n += 1
    if (lines >= 2) glazed += 1
  }
  return n > 0 && glazed / n >= 0.6
}

export const lumaOf = (r: Raster, x: number, y: number): number => {
  const xi = Math.round(x)
  const yi = Math.round(y)
  if (xi < 0 || yi < 0 || xi >= r.width || yi >= r.height) return 255
  const o = (yi * r.width + xi) * 4
  return 0.299 * r.data[o] + 0.587 * r.data[o + 1] + 0.114 * r.data[o + 2]
}

/** A quarter-circle swing arc drawn inside the room beside the gap: a door. */
function doorSwingDrawn(raster: Raster, plan: PlanFrameV2, host: WallHost, interval: [number, number], wallThicknessM: number): boolean {
  // Sample the square inside the wall over the gap: an arc adds a little thin ink to an otherwise empty square.
  const w = interval[1] - interval[0]
  const inward = host.facade === 'FRONT' ? 1 : host.facade === 'REAR' ? -1 : host.facade === 'WEST' ? 1 : -1
  const along = host.facade === 'FRONT' || host.facade === 'REAR' ? 'X' : 'Z'
  const a0 = along === 'X' ? { x: interval[0], z: host.centreAt + inward * wallThicknessM * 0.6 } : { x: host.centreAt + inward * wallThicknessM * 0.6, z: interval[0] }
  const a1 = along === 'X' ? { x: interval[1], z: host.centreAt + inward * (wallThicknessM * 0.6 + w) } : { x: host.centreAt + inward * (wallThicknessM * 0.6 + w), z: interval[1] }
  const p = plan.toPixel(a0.x, a0.z)
  const q = plan.toPixel(a1.x, a1.z)
  const f = inkFraction(raster, Math.min(p.x, q.x), Math.min(p.y, q.y), Math.max(p.x, q.x), Math.max(p.y, q.y), 140)
  return f > 0.02 && f < 0.25
}

/** 005Y-N5 (C5): a plan's overhead-door track is a line lighter than wall ink (`GLAZING_LINE_LUMA`) … */
const TRACK_INK_LUMA = GLAZING_LINE_LUMA
/**
 * N8-03A: … and grey: a track is drawn in the plan's neutral line ink, so a pixel more coloured than this (the red of a
 * dimension printed across the track's far end, and the pink of its antialiasing) is not the track's.
 */
const TRACK_MAX_CHROMA = 12
/** … looked for this far either side of each jamb, along the wall (m) … */
const TRACK_SEARCH_ALONG_M = 0.3
/** … starting within this distance of the wall's inner face (m) … */
const TRACK_START_M = 0.3
/** … broken into dashes by gaps no longer than this (m) … */
const TRACK_DASH_GAP_M = 0.3
/** … and at least this long: a door's height, folded up under the ceiling (m). */
export const TRACK_MIN_LENGTH_M = 1.5
/** 005Y-N5 (C5): a dashed line is ink on this share of its length at least, and short of solid at most. */
const TRACK_INK_SHARE: readonly [number, number] = [0.25, 0.92]
/** 005Y-N5 (C5): along a dotted line drawn soft the ink's lightness swings by this much a pixel on average; along a solid one it holds. */
const TRACK_DOT_SWING_LUMA = 8
/** 005Y-N5 (C5): the two tracks of one door agree in length within this share. */
const TRACK_LENGTH_AGREEMENT = 0.1

/**
 * 005Y-N5 (C5): the plan symbol of an overhead (sectional or up-and-over) door: two thin dashed lines running from the
 * gap's two jambs straight into the room, square to the wall and about a door's height long — the tracks the leaf
 * folds back along. A line counts when it starts at the wall's inner face, is broken (into dashes, or into dark dots in
 * soft grey ink whose lightness swings pixel to pixel — never solid like a partition) and stays thin (the paper beside it is not ink). Both jambs must carry one, of about one length.
 * Returns the two lengths, or nothing.
 */
export function overheadDoorTracks(raster: Raster, plan: PlanFrameV2, host: WallHost, interval: [number, number], wallThicknessM: number): { lengthsM: [number, number]; why: string } | undefined {
  const inward = host.facade === 'FRONT' || host.facade === 'WEST' ? 1 : -1
  const alongX = host.facade === 'FRONT' || host.facade === 'REAR'
  const mpp = (plan.mppX + plan.mppY) / 2
  const face = host.centreAt + (inward * wallThicknessM) / 2
  const world = (along: number, depth: number): { x: number; z: number } => (alongX ? { x: along, z: face + inward * depth } : { x: face + inward * depth, z: along })
  // LINK-F1B: the frame only places the search — the face's pixel row (column) and the jambs' pixel columns (rows); the
  // dashed tracks are then read on the raster's own pixel grid. Stepping in metres and rounding each sample to a pixel
  // made the reading depend on the sub-pixel phase of the frame: a 0.3 px shift of the map hit other pixels of a dashed
  // line, and a garage gate's tracks came and went with the registration.
  const facePx = plan.toPixel(world(interval[0], 0).x, world(interval[0], 0).z)
  const deepPx = plan.toPixel(world(interval[0], 1).x, world(interval[0], 1).z)
  const across = alongX ? Math.round(facePx.y) : Math.round(facePx.x)
  const dir = Math.sign(alongX ? deepPx.y - facePx.y : deepPx.x - facePx.x) || 1
  const pxAlong = (along: number): number => {
    const p = plan.toPixel(world(along, 0).x, world(along, 0).z)
    return alongX ? p.x : p.y
  }
  const pixel = (c: number, k: number): { x: number; y: number } => (alongX ? { x: c, y: across + dir * k } : { x: across + dir * k, y: c })
  const ink = (p: { x: number; y: number }): boolean => {
    if (lumaOf(raster, p.x, p.y) >= TRACK_INK_LUMA) return false
    const [r, g, b] = rgbAt(raster, p.x, p.y)
    return Math.max(r, g, b) - Math.min(r, g, b) <= TRACK_MAX_CHROMA
  }
  /** Metres into the room at depth k pixels from the face, through the frame (not a mean scale). */
  const depthM = (c: number, k: number): number => {
    const p = pixel(c, k)
    const w = plan.toWorld(p.x, p.y)
    return Math.abs((alongX ? w.z : w.x) - face)
  }
  const reachPx = Math.ceil((TRACK_MIN_LENGTH_M * 2.5) / mpp)
  const sidePx = 3
  type Track = { column: number; last: number; length: number; clear: boolean }
  const track = (c: number): Track | undefined => {
    let first: number | undefined
    let last: number | undefined
    let inked = 0
    let swing = 0
    let prev: number | undefined
    let thin = 0
    for (let k = 0; k <= reachPx; k += 1) {
      const p = pixel(c, k)
      if (!ink(p)) {
        if (last !== undefined && depthM(c, k) - depthM(c, last) > TRACK_DASH_GAP_M) break
        if (first === undefined && depthM(c, k) > TRACK_START_M) return undefined
        continue
      }
      if (first === undefined) first = k
      last = k
      inked += 1
      const l = lumaOf(raster, p.x, p.y)
      if (prev !== undefined) swing += Math.abs(l - prev)
      prev = l
      if (!ink(pixel(c - sidePx, k)) && !ink(pixel(c + sidePx, k))) thin += 1
    }
    if (first === undefined || last === undefined) return undefined
    const length = depthM(c, last) - depthM(c, first)
    const samples = last - first + 1
    // Broken: gaps along it, or — a fine dotted line drawn soft — ink that alternates dark and grey; a partition is neither.
    const broken = inked / samples <= TRACK_INK_SHARE[1] || (inked > 1 && swing / (inked - 1) >= TRACK_DOT_SWING_LUMA)
    if (length < TRACK_MIN_LENGTH_M || inked / samples < TRACK_INK_SHARE[0] || !broken || thin < 0.55 * inked) return undefined
    return { column: c, last, length, clear: thin >= 0.8 * inked }
  }
  const atJamb = (jamb: number): Track | undefined => {
    const from = Math.ceil(Math.min(pxAlong(jamb - TRACK_SEARCH_ALONG_M), pxAlong(jamb + TRACK_SEARCH_ALONG_M)))
    const to = Math.floor(Math.max(pxAlong(jamb - TRACK_SEARCH_ALONG_M), pxAlong(jamb + TRACK_SEARCH_ALONG_M)))
    let best: Track | undefined
    for (let c = from; c <= to; c += 1) {
      const t = track(c)
      if (t && (!best || (t.clear && !best.clear) || (t.clear === best.clear && t.length > best.length))) best = t
    }
    return best
  }
  const left = atJamb(interval[0])
  const right = atJamb(interval[1])
  if (!left || !right) return undefined
  // A watermark or the drawn car may cross ONE track. Require the third,
  // transverse dashed stroke joining the two ends before admitting that pair.
  const obscured = !left.clear || !right.clear
  if (obscured) {
    if ((!left.clear && !right.clear) || Math.abs(left.last - right.last) > 2) return undefined
    const lo = Math.min(left.column, right.column), hi = Math.max(left.column, right.column)
    const span = hi - lo + 1
    let closed = false
    for (let k = Math.min(left.last, right.last) - 1; k <= Math.max(left.last, right.last) + 1; k++) {
      let dashes = 0, hits = 0, thin = 0, wasInk = false
      for (let c = lo; c <= hi; c++) {
        const on = ink(pixel(c, k))
        if (on && !wasInk) dashes++
        if (on) {
          hits++
          if (!ink(pixel(c, k - sidePx)) && !ink(pixel(c, k + sidePx))) thin++
        }
        wasInk = on
      }
      if (dashes >= 5 && hits >= span * 0.45 && hits <= span * 0.9 && thin >= hits * 0.55) closed = true
    }
    if (!closed) return undefined
  }
  const a = left.length, b = right.length
  if (Math.abs(a - b) > TRACK_LENGTH_AGREEMENT * Math.max(a, b)) return undefined
  return { lengthsM: [round6(a), round6(b)], why: `an overhead door's tracks: dashed lines ${a.toFixed(2)} and ${b.toFixed(2)} m long run into the room from both jambs${obscured ? ', their ends joined by a dashed crossbar' : ''}` }
}

/** 005U-N4: a room the publisher's list names a garage (the name, in the languages the sources print). */
export const GARAGE_LABEL = /gara[zżg]/i

/**
 * 005U-N4: the open sides of the plan that bound a garage room on an outer wall.
 *
 * The room is a garage only by a number read inside it naming a published garage — never by its area. A side counts
 * when the plan's decomposition decided the wall stops there (an open side, not the mouth of a recess), on one of the
 * body's outer faces, along the room's own face, for at least 80 % of its width. The caller takes a vehicle door from
 * exactly one; several are a question, none is nothing.
 */
export function garageMouth(
  room: { number?: string; label?: string; bounds: { x0: number; z0: number; x1: number; z1: number } },
  body: { x0: number; z0: number; x1: number; z1: number },
  wideOpenings: ReadonlyArray<{ axis: 'X' | 'Y'; linePx: number; fromPx: number; toPx: number; decision: string; compound?: { intervalId: string; role: string } }>,
  plan: Pick<PlanFrameV2, 'toWorld'>,
  wallThicknessM: number,
): Array<{ facade: 'FRONT' | 'REAR' | 'WEST' | 'EAST'; from: number; to: number; id: string }> {
  if (!room.number || !room.label || !GARAGE_LABEL.test(room.label)) return []
  const reach = wallThicknessM + 0.2
  const out: Array<{ facade: 'FRONT' | 'REAR' | 'WEST' | 'EAST'; from: number; to: number; id: string }> = []
  for (const w of wideOpenings) {
    if (w.decision !== 'OPEN_SIDE' || w.compound?.role === 'RECESS_MOUTH') continue
    const a = w.axis === 'Y' ? plan.toWorld(w.fromPx, w.linePx) : plan.toWorld(w.linePx, w.fromPx)
    const b = w.axis === 'Y' ? plan.toWorld(w.toPx, w.linePx) : plan.toWorld(w.linePx, w.toPx)
    const from = w.axis === 'Y' ? Math.min(a.x, b.x) : Math.min(a.z, b.z)
    const to = w.axis === 'Y' ? Math.max(a.x, b.x) : Math.max(a.z, b.z)
    const at = w.axis === 'Y' ? a.z : a.x
    const facade = w.axis === 'Y' ? (Math.abs(at - body.z0) <= reach ? 'FRONT' : Math.abs(at - body.z1) <= reach ? 'REAR' : undefined) : Math.abs(at - body.x0) <= reach ? 'WEST' : Math.abs(at - body.x1) <= reach ? 'EAST' : undefined
    if (!facade) continue
    const roomFace = facade === 'FRONT' ? room.bounds.z0 : facade === 'REAR' ? room.bounds.z1 : facade === 'WEST' ? room.bounds.x0 : room.bounds.x1
    if (Math.abs(roomFace - at) > reach) continue
    const roomFrom = w.axis === 'Y' ? room.bounds.x0 : room.bounds.z0
    const roomTo = w.axis === 'Y' ? room.bounds.x1 : room.bounds.z1
    if (Math.min(to, roomTo) - Math.max(from, roomFrom) < 0.8 * (to - from)) continue
    out.push({ facade, from: round6(from), to: round6(to), id: w.compound?.intervalId ?? `${w.axis}-${w.linePx}-${w.fromPx}-${w.toPx}` })
  }
  return out
}

/** 005Y-N3 (H1): how far past the corner square a piece of a corner assembly may stop: a frame's width. */
const CORNER_REACH_EXTRA_M = 0.25
/** 005Y-N3 (H1): the share of the corner square in wall ink above which the plan draws a pier there. */
const CORNER_PIER_INK = 0.35
/** 005Y-N3 (H1): wall ink is drawn darker than this; glazing lines, floor fill and paper are lighter. */
const CORNER_WALL_INK_LUMA = 100

export type CornerAssembly = { a: string; b: string; corner: { x: number; z: number }; pierInk: number; why: string }

/** 005Y-N5: two pieces of one corner glazing share one band when their sills and heads agree within this (m). */
export const OPEN_CORNER_BAND_M = 0.005

/**
 * 005Y-N5: whether a pierless corner assembly opens its corner block, and why. Both pieces must be rectangular (level
 * heads) and share a sill and a head: the block is one opening only between one sill and one head. Nothing is averaged
 * or assumed to make them agree — pieces at different heights keep the corner square as wall.
 */
export function openCornerBand(a: Pick<OpeningV2, 'id' | 'sillY' | 'headY' | 'headFarY' | 'profile'>, b: Pick<OpeningV2, 'id' | 'sillY' | 'headY' | 'headFarY' | 'profile'>): { open: boolean; why: string } {
  const level = (o: typeof a): boolean => o.profile === 'RECTANGULAR' && (o.headFarY === undefined || Math.abs(o.headFarY - o.headY) <= OPEN_CORNER_BAND_M)
  if (!level(a) || !level(b)) return { open: false, why: `${!level(a) ? a.id : b.id} has no level head: the corner square stays wall` }
  const dSill = Math.abs(a.sillY - b.sillY)
  const dHead = Math.abs(a.headY - b.headY)
  if (dSill > OPEN_CORNER_BAND_M || dHead > OPEN_CORNER_BAND_M) return { open: false, why: `the pieces differ by ${dSill.toFixed(3)} m at the sill and ${dHead.toFixed(3)} m at the head: the corner square stays wall between two bands` }
  return { open: true, why: `one band ${a.sillY.toFixed(2)}..${a.headY.toFixed(2)} m in both pieces: the corner block is open between them` }
}

/**
 * 005Y-N3 (H1): corner assemblies among one body's openings on one storey. Two openings in perpendicular walls whose
 * ends both reach the corner they share — each stops within the other wall's thickness of the outer corner, plus a
 * frame — are one glazing wrapping the corner when the plan draws no pier in the corner square (its share of wall ink
 * stays under `CORNER_PIER_INK`). A corner whose square is wall ink holds two openings near a pier, not one assembly.
 *
 * Nothing about the openings changes: each keeps its own wall, interval, heights and kind. A door is never made a
 * window here (or the reverse) — what each piece is stays decided by its own evidence.
 */
export function cornerAssemblies(openings: readonly OpeningV2[], rect: { x0: number; z0: number; x1: number; z1: number }, wallThicknessM: number, raster: Raster, plan: PlanFrameV2): CornerAssembly[] {
  const out: CornerAssembly[] = []
  const reach = wallThicknessM + CORNER_REACH_EXTRA_M
  const used = new Set<string>()
  const alongX = openings.filter((o) => o.facade === 'FRONT' || o.facade === 'REAR')
  const alongZ = openings.filter((o) => o.facade === 'WEST' || o.facade === 'EAST')
  for (const a of alongX) {
    for (const b of alongZ) {
      if (a.massId !== b.massId || a.storeyIndex !== b.storeyIndex || used.has(a.id) || used.has(b.id)) continue
      const x = b.facade === 'WEST' ? rect.x0 : rect.x1
      const z = a.facade === 'FRONT' ? rect.z0 : rect.z1
      const aEnd = Math.min(Math.abs(a.interval[0] - x), Math.abs(a.interval[1] - x))
      const bEnd = Math.min(Math.abs(b.interval[0] - z), Math.abs(b.interval[1] - z))
      if (aEnd > reach || bEnd > reach) continue
      const sx = b.facade === 'WEST' ? 1 : -1
      const sz = a.facade === 'FRONT' ? 1 : -1
      const p = plan.toPixel(x, z)
      const q = plan.toPixel(x + sx * wallThicknessM, z + sz * wallThicknessM)
      const pierInk = round6(inkFraction(raster, Math.min(p.x, q.x), Math.min(p.y, q.y), Math.max(p.x, q.x), Math.max(p.y, q.y), CORNER_WALL_INK_LUMA))
      if (pierInk > CORNER_PIER_INK) continue
      used.add(a.id)
      used.add(b.id)
      out.push({ a: a.id, b: b.id, corner: { x: round6(x), z: round6(z) }, pierInk, why: `${a.id} (${a.facade.toLowerCase()}) stops ${aEnd.toFixed(2)} m and ${b.id} (${b.facade.toLowerCase()}) ${bEnd.toFixed(2)} m from the corner (${x.toFixed(2)}, ${z.toFixed(2)}), and the plan draws no pier between them (${(pierInk * 100).toFixed(0)} % wall ink in the corner square): one glazing round the corner` })
    }
  }
  return out
}

/** 005Y-N3 (H5): a callout the recogniser read at this confidence or above is a firm reading of its printed size. */
export const FIRM_CALLOUT_CONFIDENCE = 0.9

/**
 * 005Y-N3 (H5): the storey's common head over a weak printed height. A printed height the recogniser did not confirm
 * (the callout below `FIRM_CALLOUT_CONFIDENCE`: the lattice's reading alone), whose first reading matches no head the
 * recogniser read firmly on the storey's other openings while its second or third does, takes that head: openings of
 * one storey share their heads more often than a weak digit is right. Returns the height to take, or nothing.
 */
export function commonHeadReading(callout: { heightCm: number; heightCandidates?: ReadonlyArray<{ cm: number; score: number }> }, calloutConfidence: number, firmHeadsCm: ReadonlySet<number>): number | undefined {
  if (calloutConfidence >= FIRM_CALLOUT_CONFIDENCE || !callout.heightCandidates || callout.heightCandidates.length < 2) return undefined
  if (firmHeadsCm.has(callout.heightCm)) return undefined
  return callout.heightCandidates.slice(1, 3).find((h) => firmHeadsCm.has(h.cm))?.cm
}

/** 005Y-N3 (H5): two registrations of one house whose grounds lie this close agree on it (the band test's tolerance). */
export const GROUND_AGREEMENT_M = 0.3

/**
 * 005Y-N3 (H5): the views whose ground is off — hung from the ridge datum at a top row that is not the ridge. The ground
 * is the printed terrain datum where the section gives one; without it, the views that agree with each other, when
 * they outnumber the ones that do not (a tie decides nothing). Returns each refused view with the reason.
 */
export function viewGroundRefusals(views: ReadonlyArray<{ frameId: string; bottomY: number }>, others: ReadonlyArray<{ bottomY: number }>, terrainY: number | undefined): Array<{ frameId: string; reason: string }> {
  const grounds = [...views, ...others]
  const agreeing = (y: number): number => grounds.filter((g) => Math.abs(g.bottomY - y) <= GROUND_AGREEMENT_M).length
  const out: Array<{ frameId: string; reason: string }> = []
  for (const own of views) {
    if (terrainY !== undefined) {
      if (Math.abs(own.bottomY - terrainY) > GROUND_AGREEMENT_M) out.push({ frameId: own.frameId, reason: `it puts the ground at ${own.bottomY.toFixed(2)} m where the section prints the terrain at ${terrainY.toFixed(2)} m` })
      continue
    }
    const mine = agreeing(own.bottomY)
    const best = grounds.filter((g) => Math.abs(g.bottomY - own.bottomY) > GROUND_AGREEMENT_M).reduce<{ y: number; n: number } | undefined>((acc, g) => {
      const n = agreeing(g.bottomY)
      return !acc || n > acc.n ? { y: g.bottomY, n } : acc
    }, undefined)
    if (best && best.n >= 2 && best.n > mine) out.push({ frameId: own.frameId, reason: `it puts the ground at ${own.bottomY.toFixed(2)} m where ${best.n} of the house's other registered views agree on ${best.y.toFixed(2)} m` })
  }
  return out
}


/**
 * LINK-F1B: how far either side of the jambs the drawn wall band is sampled, in pixels (a short stretch of the wall
 * itself): three pixels clear of the jamb's frame and leaf lines, plus the two pixels the jamb's mapped position is
 * uncertain by (two tick localisations of the chain it was placed by), so a sample never lands in the jamb's own ink.
 */
const BAND_SAMPLE_PX: readonly number[] = [5, 6, 7, 8, 9, 10]

/**
 * LINK-F1B: the wall band the plan draws beside a gap — just past each jamb, across the wall — as the faces symbol
 * readers measure from. The host's predicted faces bound the search to one wall thickness either side; in each sampled
 * column the dark run between half a wall and two walls thick nearest the prediction is the wall. Most columns must agree (their faces
 * within a pixel of the median): a wall that is drawn, not a piece of furniture or a neighbouring gap. Undefined where
 * that is not found, and the prediction stands.
 */
export function drawnWallBand(raster: Raster, plan: PlanFrameV2, host: WallHost, interval: [number, number], wallThicknessM: number): { centreAt: number; thicknessM: number; centrePx: number } | undefined {
  const alongX = host.facade === 'FRONT' || host.facade === 'REAR'
  const px = (along: number, across: number): { x: number; y: number } => (alongX ? plan.toPixel(along, across) : plan.toPixel(across, along))
  const A = (p: { x: number; y: number }): number => (alongX ? p.x : p.y)
  const C = (p: { x: number; y: number }): number => (alongX ? p.y : p.x)
  const f0 = C(px(interval[0], host.centreAt - wallThicknessM / 2))
  const f1 = C(px(interval[0], host.centreAt + wallThicknessM / 2))
  const lo = Math.min(f0, f1)
  const hi = Math.max(f0, f1)
  const tPx = hi - lo
  if (!(tPx >= 2)) return undefined
  const mid = (lo + hi) / 2
  const a0 = A(px(interval[0], host.centreAt))
  const a1 = A(px(interval[1], host.centreAt))
  const dir = a1 >= a0 ? 1 : -1
  const cols = [...BAND_SAMPLE_PX.map((d) => Math.round(a0 - dir * d)), ...BAND_SAMPLE_PX.map((d) => Math.round(a1 + dir * d))]
  // wall ink: neutral and darker than the paper by the margin the other plan readers use (walls are grey on some sheets)
  const dark = (a: number, c: number): boolean => lumaOf(raster, alongX ? a : c, alongX ? c : a) < 200
  const runs: Array<[number, number]> = []
  for (const a of cols) {
    let best: [number, number] | undefined
    for (let c = Math.floor(lo - tPx); c <= Math.ceil(hi + tPx); c += 1) {
      if (!dark(a, c) || dark(a, c - 1)) continue
      let e = c
      while (e + 1 <= Math.ceil(hi + 2 * tPx) && dark(a, e + 1)) e += 1
      // a run longer than two walls is a wall across the line (or a fill), not this wall's band
      if (e - c + 1 >= 0.5 * tPx && e - c + 1 <= 2 * tPx && (!best || Math.abs((c + e) / 2 - mid) < Math.abs((best[0] + best[1]) / 2 - mid))) best = [c, e]
    }
    if (best) runs.push(best)
  }
  if (runs.length < cols.length / 2) return undefined
  const med = (v: number[]): number => [...v].sort((p, q) => p - q)[Math.floor(v.length / 2)]
  const s = med(runs.map((r) => r[0]))
  const e = med(runs.map((r) => r[1]))
  if (runs.filter((r) => Math.abs(r[0] - s) <= 1 && Math.abs(r[1] - e) <= 1).length < cols.length / 2) return undefined
  const centrePx = (s + e + 1) / 2
  if (Math.abs(centrePx - mid) > tPx) return undefined
  const at = (c: number): number => {
    const w = alongX ? plan.toWorld(a0, c) : plan.toWorld(c, a0)
    return alongX ? w.z : w.x
  }
  const faceA = at(s)
  const faceB = at(e + 1)
  return { centreAt: round6((faceA + faceB) / 2), thicknessM: round6(Math.abs(faceB - faceA)), centrePx: round6(centrePx) }
}


/**
 * LINK-F1B: the frame a gap's symbols are read in — the plan's frame at the gap (the point given lands on the very pixel
 * the shared map puts it on) and the sheet's own scale about it. The chain ladder may stretch the metres between two of
 * its lines by a few per cent to honour a printed number; a door's leaf, its arc, a garage's tracks are drawn at the
 * drawing's scale all the same, and measured in the ladder's they are a pixel or two too long or too short.
 */
export function symbolFrame(plan: PlanFrameV2, at: { x: number; z: number }): PlanFrameV2 {
  const p0 = plan.toPixel(at.x, at.z)
  const sx = Math.sign(plan.toPixel(at.x + 1, at.z).x - p0.x) || 1
  const sz = Math.sign(plan.toPixel(at.x, at.z + 1).y - p0.y) || -1
  const toPixel = (x: number, z: number): { x: number; y: number } => ({ x: round6(p0.x + (sx * (x - at.x)) / plan.mppX), y: round6(p0.y + (sz * (z - at.z)) / plan.mppY) })
  const toWorld = (px: number, py: number): { x: number; z: number } => ({ x: round6(at.x + (sx * (px - p0.x)) * plan.mppX), z: round6(at.z + (sz * (py - p0.y)) * plan.mppY) })
  return { ...plan, toPixel, toWorld, originPx: toPixel(0, 0) }
}
