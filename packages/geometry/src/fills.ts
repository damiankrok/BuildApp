/**
 * Window and door fills: what goes inside a structural opening.
 *
 * Both are emitted in the host wall's own frame (`a` along, `b` up, `c`
 * inward) and mapped to world through the wall frame, so a fill follows its
 * wall wherever the wall is. Each part is a separate mesh: frame, glass,
 * mullion, leaf, handle — a picker can tell a pane from its frame, and a
 * later stage can animate the leaf without touching the frame.
 *
 * The door leaf pivots about a vertical axis on its hinge side, rotated by
 * `openAngle` towards `swing`; the geometry is recomputed from that angle on
 * every compile, which is the future animation path.
 */
import { openingRing, ringInset, ringWithin, wallPoint, type Door, type DoorPanel, type Opening, type Window, type WallFrame } from '@buildapp/model'
import { cylinderOut, frameBox, quadOut, triOut, triangulatePolygon } from './primitives.js'
import { polygonSignedArea } from '@buildapp/model'
import { extrudeLocalRegion } from './region.js'
import { cross, dot, scale, add, sub, type GeometryPart, type MeshMotion, type Triangle, type Vec3 } from './types.js'

/** EXTERIOR-COMPLETE: the height of one section of a sectional vehicle door, and the groove between two (m). */
const GARAGE_SECTION_M = 0.55
const GARAGE_GROOVE_M = 0.03

export type FillPiece = { part: GeometryPart; triangles: Triangle[]; motion?: MeshMotion }

/** v3.55 modules: a sash ring's face width and its share of the frame depth. */
export const SASH_MEMBER_M = 0.065
/** v3.55.3: how far a sash laps over its frame on the room side, and how proud of the frame's face its lip stands. */
export const SASH_LAP_M = 0.018
/**
 * v3.55.3 (OWNER: hairline seams flicker at the joins as the model turns): a mullion stands 2 mm inside its frame's
 * faces (a transom 4 mm), so no two of their faces lie in one plane — coplanar overlapping faces of two solids
 * z-fight into shimmering lines.
 */
export const BAR_INSET_M = 0.002
export const SASH_LIP_M = 0.012
const SASH_DEPTH_SHARE = 0.7
/** How far a door leaf swings when opened, from closed (a door on its stop). */
export const SWING_OPEN_DEGREES = 88
/** How far a turning sash swings inward. */
export const TURN_OPEN_DEGREES = 80
/** How far a tilting sash tips its top inward about its bottom edge. */
export const TILT_OPEN_DEGREES = 12
/** v3.55.4: a sash whose opening starts at most this high stands on the floor: a door to walk through, opened first. */
export const DOOR_SILL_MAX_M = 0.3
/** v3.55.8: an outer window sill — only over this sill height, projecting this far past the facade, this thick, this much
 * wider than the opening each side, its top this far over the reveal's sill (display assumptions). */
export const OUTER_SILL_MIN_SILL_M = 0.3
export const OUTER_SILL_PROJECT_M = 0.04
export const OUTER_SILL_THICK_M = 0.03
export const OUTER_SILL_SIDE_M = 0.02
export const OUTER_SILL_CLEAR_M = 0.004
/** What is left of a rolled-up sectional door in its head, as a share of its height. */
export const ROLLED_KEEP = 0.06
/** How much of its own width a sliding pane travels over its fixed neighbour. */
export const SLIDE_SHARE = 0.92

const unit = (v: Vec3): Vec3 => {
  const l = Math.hypot(v.x, v.y, v.z)
  return l > 0 ? scale(v, 1 / l) : v
}

/** An axis-aligned box in wall-local coordinates. */
function localBox(out: Triangle[], f: WallFrame, a0: number, a1: number, b0: number, b1: number, c0: number, c1: number): void {
  const origin = wallPoint(f, a0, b0, c0)
  const eA = scale(f.u, a1 - a0)
  const eB = scale(f.up, b1 - b0)
  const eC = scale(f.n, -(c1 - c0))
  frameBox(out, origin, eA, eB, eC)
}

/**
 * A rectangular ring (a picture frame) in wall-local coordinates: outer
 * rectangle `a0..a1 x b0..b1`, member width `fw`, depth `c0..c1`. One closed
 * manifold — not four boxes with coincident faces.
 */
function localRing(out: Triangle[], f: WallFrame, a0: number, a1: number, b0: number, b1: number, fw: number, c0: number, c1: number): void {
  const O = [
    [a0, b0],
    [a1, b0],
    [a1, b1],
    [a0, b1],
  ] as const
  const I = [
    [a0 + fw, b0 + fw],
    [a1 - fw, b0 + fw],
    [a1 - fw, b1 - fw],
    [a0 + fw, b1 - fw],
  ] as const
  const P = (ab: readonly [number, number], c: number): Vec3 => wallPoint(f, ab[0], ab[1], c)
  const edgeOut = [scale(f.up, -1), f.u, f.up, scale(f.u, -1)] // bottom, right, top, left edges
  for (let i = 0; i < 4; i++) {
    const j = (i + 1) % 4
    // caps
    quadOut(out, P(O[i], c0), P(O[j], c0), P(I[j], c0), P(I[i], c0), f.n)
    quadOut(out, P(O[i], c1), P(O[j], c1), P(I[j], c1), P(I[i], c1), scale(f.n, -1))
    // outer side, facing away from the ring; inner side, facing into the hole
    quadOut(out, P(O[i], c0), P(O[j], c0), P(O[j], c1), P(O[i], c1), edgeOut[i])
    quadOut(out, P(I[i], c0), P(I[j], c0), P(I[j], c1), P(I[i], c1), scale(edgeOut[i], -1))
  }
}

/** A simple polygon in the wall's (a, b) plane extruded from c0 to c1 into one closed solid. */
/** v3.60.0: the least height of the light left over a transom the head comes down to; under it no transom is laid. */
export const TRANSOM_LIGHT_MIN_M = 0.15
/** v3.60.0: how far under the head's inner line the underside of such a transom lies at the pane's low side. */
export const TRANSOM_HEAD_CLEAR_M = 0.01

/** The part of [poly] (in a wall's (a, b) plane) at or under the line `b = top(a)`, `top` linear in `a`. */
function underLine(poly: ReadonlyArray<readonly [number, number]>, top: (a: number) => number): Array<[number, number]> {
  const out: Array<[number, number]> = []
  for (let i = 0; i < poly.length; i++) {
    const p = poly[i]
    const q = poly[(i + 1) % poly.length]
    const dp = top(p[0]) - p[1]
    const dq = top(q[0]) - q[1]
    if (dp >= 0) out.push([p[0], p[1]])
    if ((dp > 0 && dq < 0) || (dp < 0 && dq > 0)) {
      const t = dp / (dp - dq)
      out.push([p[0] + (q[0] - p[0]) * t, p[1] + (q[1] - p[1]) * t])
    }
  }
  return out
}

function extrudeLocalPolygon(out: Triangle[], f: WallFrame, poly: ReadonlyArray<readonly [number, number]>, c0: number, c1: number): void {
  const plan = poly.map(([a, b]) => ({ x: a, z: b }))
  const tri = triangulatePolygon(plan)
  if (!tri) return
  const P = (i: number, c: number): Vec3 => wallPoint(f, poly[i][0], poly[i][1], c)
  for (const [i, j, k] of tri) {
    triOut(out, P(i, c0), P(j, c0), P(k, c0), f.n)
    triOut(out, P(i, c1), P(j, c1), P(k, c1), scale(f.n, -1))
  }
  const ccw = polygonSignedArea(plan) > 0
  for (let i = 0; i < poly.length; i++) {
    const j = (i + 1) % poly.length
    const da = poly[j][0] - poly[i][0]
    const db = poly[j][1] - poly[i][1]
    // In the (a, b) plane a positive-area traversal keeps the interior on the left, so outward is (db, -da).
    const oa = ccw ? db : -db
    const ob = ccw ? -da : da
    const outward = add(scale(f.u, oa), scale(f.up, ob))
    quadOut(out, P(i, c0), P(j, c0), P(j, c1), P(i, c1), outward)
  }
}

/**
 * A ring between two four-sided polygons in the wall's (a, b) plane — the
 * outer outline `O` and the inner outline `I`, both in the same cyclic order —
 * extruded from `c0` to `c1`. One closed manifold: caps between matching
 * edges, outer sides facing away from the ring, inner sides facing into the
 * hole. `localRing` is the rectangular case; a raked-head window frame is a
 * trapezoid one.
 */
function localRingPolygon(out: Triangle[], f: WallFrame, O: ReadonlyArray<readonly [number, number]>, I: ReadonlyArray<readonly [number, number]>, c0: number, c1: number): void {
  const P = (ab: readonly [number, number], c: number): Vec3 => wallPoint(f, ab[0], ab[1], c)
  const ccw = polygonSignedArea(O.map(([a, b]) => ({ x: a, z: b }))) > 0
  for (let i = 0; i < O.length; i++) {
    const j = (i + 1) % O.length
    const da = O[j][0] - O[i][0]
    const db = O[j][1] - O[i][1]
    const outward = add(scale(f.u, ccw ? db : -db), scale(f.up, ccw ? -da : da))
    quadOut(out, P(O[i], c0), P(O[j], c0), P(I[j], c0), P(I[i], c0), f.n)
    quadOut(out, P(O[i], c1), P(O[j], c1), P(I[j], c1), P(I[i], c1), scale(f.n, -1))
    quadOut(out, P(O[i], c0), P(O[j], c0), P(O[j], c1), P(O[i], c1), outward)
    quadOut(out, P(I[i], c0), P(I[j], c0), P(I[j], c1), P(I[i], c1), scale(outward, -1))
  }
}

const MULLION_WIDTH = 0.05

/**
 * A rectangular ring in an arbitrary affine frame: corner `origin`, edge
 * vectors `eU` (across), `eV` (up), `eN` (through); outer rectangle
 * `u0..u1 × v0..v1` (in units of `eU` / `eV`), member width `fw`, from `n0`
 * to `n1` along `eN`. One closed manifold, faces wound outward by their
 * actual directions, so any handedness of the frame is fine. Used for a
 * glazed door leaf, which stands in its own rotated frame when open.
 */
function affineRing(out: Triangle[], origin: Vec3, eU: Vec3, eV: Vec3, eN: Vec3, u0: number, u1: number, v0: number, v1: number, fw: number, n0: number, n1: number): void {
  const at = (u: number, v: number, n: number): Vec3 => ({ x: origin.x + eU.x * u + eV.x * v + eN.x * n, y: origin.y + eU.y * u + eV.y * v + eN.y * n, z: origin.z + eU.z * u + eV.z * v + eN.z * n })
  const O = [
    [u0, v0],
    [u1, v0],
    [u1, v1],
    [u0, v1],
  ] as const
  const I = [
    [u0 + fw, v0 + fw],
    [u1 - fw, v0 + fw],
    [u1 - fw, v1 - fw],
    [u0 + fw, v1 - fw],
  ] as const
  const nCap = cross(eU, eV)
  const capOut = dot(nCap, eN) >= 0 ? nCap : scale(nCap, -1)
  const edgeOut = [scale(eV, -1), eU, eV, scale(eU, -1)]
  for (let i = 0; i < 4; i++) {
    const j = (i + 1) % 4
    quadOut(out, at(O[i][0], O[i][1], n1), at(O[j][0], O[j][1], n1), at(I[j][0], I[j][1], n1), at(I[i][0], I[i][1], n1), capOut)
    quadOut(out, at(O[i][0], O[i][1], n0), at(O[j][0], O[j][1], n0), at(I[j][0], I[j][1], n0), at(I[i][0], I[i][1], n0), scale(capOut, -1))
    quadOut(out, at(O[i][0], O[i][1], n0), at(O[j][0], O[j][1], n0), at(O[j][0], O[j][1], n1), at(O[i][0], O[i][1], n1), edgeOut[i])
    quadOut(out, at(I[i][0], I[i][1], n0), at(I[j][0], I[j][1], n0), at(I[j][0], I[j][1], n1), at(I[i][0], I[i][1], n1), scale(edgeOut[i], -1))
  }
}

/**
 * A window fill: a frame ring following the opening's outline (a rectangle,
 * or a trapezoid under a raked head), glass panes and mullions inside it. The
 * head line of the inner outline is the outer head offset by the frame width
 * measured perpendicular to it, so the frame member is the same width all
 * round.
 */
export function compileWindowFill(win: Window, opening: Opening, f: WallFrame): FillPiece[] {
  if (opening.outline) return shapedFill(win, opening, f)
  const a0 = opening.offset
  const a1 = opening.offset + opening.width
  const b0 = opening.sill
  const hNear = opening.sill + opening.height
  const hFar = opening.head?.kind === 'RAKED' ? opening.sill + opening.head.heightFar : hNear
  const fw = win.frameWidth
  const c0 = win.frameInset
  const c1 = win.frameInset + win.frameDepth
  /** Outer head height at `a`. */
  const headAt = (a: number): number => (hFar === hNear ? hNear : hNear + ((a - a0) / (a1 - a0)) * (hFar - hNear))
  const rake = (hFar - hNear) / (a1 - a0)
  /** Inner head height at `a`: the outer head lowered by the frame width, perpendicular to the head line. */
  const innerHeadAt = (a: number): number => headAt(a) - fw * Math.sqrt(1 + rake * rake)

  const frame: Triangle[] = []
  const innerA0 = a0 + fw
  const innerA1 = a1 - fw
  const innerB0 = b0 + fw
  if (hFar === hNear) {
    localRing(frame, f, a0, a1, b0, hNear, fw, c0, c1)
  } else {
    localRingPolygon(
      frame,
      f,
      [
        [a0, b0],
        [a1, b0],
        [a1, hFar],
        [a0, hNear],
      ],
      [
        [innerA0, innerB0],
        [innerA1, innerB0],
        [innerA1, innerHeadAt(innerA1)],
        [innerA0, innerHeadAt(innerA0)],
      ],
      c0,
      c1,
    )
  }

  const gc0 = c0 + win.frameDepth / 2 - win.glassThickness / 2
  const gc1 = gc0 + win.glassThickness
  const glass: Triangle[] = []
  const mullions: Triangle[] = []
  // Mullion positions: stated fractions of the opening width, or `divisions` equal panes.
  const stated = win.mullions?.map((m) => a0 + m * opening.width).filter((ma) => ma > innerA0 + fw && ma < innerA1 - fw)
  const n = stated ? stated.length + 1 : Math.max(1, win.divisions)
  const paneW = (innerA1 - innerA0) / n
  const mw = Math.min(MULLION_WIDTH, paneW / 3)
  const mullionAt = (k: number): number => (stated ? stated[k - 1] : innerA0 + k * paneW)
  const paneTop = (a: number): number => (hFar === hNear ? hNear - fw : innerHeadAt(a))
  // v3.55: a joinery module with a sash per pane, under a level head: every opening sash is its own moving piece.
  const sashes = win.module?.sashes
  // a module window's bars stand inside the frame's faces (an earlier model's, as they were: its bytes are sealed)
  const barInset = win.module ? BAR_INSET_M : 0
  const modular = !!sashes && sashes.length === n && win.module?.type !== 'WINDOW_FIXED'
  const sashPieces: FillPiece[] = []
  let group = 0
  for (let k = 0; k < n; k++) {
    const pa0 = k > 0 ? mullionAt(k) + mw / 2 : innerA0
    const pa1 = k < n - 1 ? mullionAt(k + 1) - mw / 2 : innerA1
    const sash = modular ? sashes?.[k] : undefined
    // v3.55.3: a transom across this pane: the cell under it is the sash, the cell over it fixed glass up to the head
    const tr = modular ? win.module?.transoms?.find((t) => t.pane === k) : undefined
    const topLow = Math.min(paneTop(pa0), paneTop(pa1))
    let cellTop: number | undefined = hFar === hNear ? paneTop(pa0) : undefined
    if (tr) {
      const bT = b0 + tr.height
      if (bT + mw < topLow && bT - mw > innerB0 + 0.3) {
        localBox(mullions, f, pa0, pa1, bT - mw / 2, bT + mw / 2, c0 + BAR_INSET_M * 2, c1 - BAR_INSET_M * 2)
        const up: Array<[number, number]> = [
          [pa0, bT + mw / 2],
          [pa1, bT + mw / 2],
          [pa1, paneTop(pa1)],
          [pa0, paneTop(pa0)],
        ]
        if (hFar === hNear) localBox(glass, f, pa0, pa1, bT + mw / 2, paneTop(pa0), gc0, gc1)
        else extrudeLocalPolygon(glass, f, up, gc0, gc1)
        cellTop = bT - mw / 2
      } else if (hFar !== hNear && bT - mw > innerB0 + 0.3) {
        // v3.60.0 (OWNER: "rama okna balkonowego w kąciku dotyka linii trójkątnego okna"): a transom the raked head
        // comes down to. The bar lies with its underside no higher than the head's inner line at the pane's low
        // side — the leaf's outer top corner is ON the head — and is cut off under the head; the light over it is
        // what is left between the bar and the head (a triangle when the head meets the bar within the pane).
        const topHigh = Math.max(paneTop(pa0), paneTop(pa1))
        const barB = Math.min(bT - mw / 2, topLow - TRANSOM_HEAD_CLEAR_M)
        const barT = barB + mw
        if (topHigh - barT > TRANSOM_LIGHT_MIN_M && barB > innerB0 + 0.3) {
          const bar = underLine(
            [
              [pa0, barB],
              [pa1, barB],
              [pa1, barT],
              [pa0, barT],
            ],
            paneTop,
          )
          const light = underLine(
            [
              [pa0, barT],
              [pa1, barT],
              [pa1, topHigh],
              [pa0, topHigh],
            ],
            paneTop,
          )
          if (bar.length >= 3) extrudeLocalPolygon(mullions, f, bar, c0 + BAR_INSET_M * 2, c1 - BAR_INSET_M * 2)
          if (light.length >= 3) extrudeLocalPolygon(glass, f, light, gc0, gc1)
          cellTop = barB
        }
      }
    }
    const ringed = !!sash && cellTop !== undefined && (sash.operation !== 'FIXED' || win.module?.type === 'SLIDING_HS')
    if (sash && ringed && cellTop !== undefined) {
      const top = cellTop
      const sw = Math.min(SASH_MEMBER_M, (pa1 - pa0) / 4, (top - innerB0) / 4)
      const sd = win.frameDepth * SASH_DEPTH_SHARE
      const sc0 = c0 + (win.frameDepth - sd) / 2
      const ring: Triangle[] = []
      localRing(ring, f, pa0, pa1, innerB0, top, sw, sc0, sc0 + sd)
      const pane: Triangle[] = []
      localBox(pane, f, pa0 + sw, pa1 - sw, innerB0 + sw, top - sw, gc0, gc1)
      const motion = sashMotion(sash, k, n, f, { pa0, pa1, b0: innerB0, b1: top, cMid: c0 + win.frameDepth / 2, depth: sd, door: win.module?.type === 'BALCONY_DOOR' || opening.sill <= DOOR_SILL_MAX_M }, group)
      if (motion) group++
      // the sash laps over the frame on the room side, as a real sash does: a lip proud of the frame's inner face
      if (motion || win.module?.type === 'SLIDING_HS') localRing(ring, f, pa0 - SASH_LAP_M, pa1 + SASH_LAP_M, innerB0 - SASH_LAP_M, top + SASH_LAP_M, sw + SASH_LAP_M, c1, c1 + SASH_LIP_M)
      sashPieces.push({ part: 'WINDOW_FRAME', triangles: ring, ...(motion ? { motion } : {}) })
      sashPieces.push({ part: 'WINDOW_GLASS', triangles: pane, ...(motion ? { motion } : {}) })
      // an opening sash carries its handle on the room side, where such sashes have it
      if (motion) {
        const handle: Triangle[] = []
        const arm: Triangle[] = []
        let lever: MeshMotion['lever']
        const ci = c1 + SASH_LIP_M
        const hb = Math.min((innerB0 + top) / 2, innerB0 + 1.05)
        if (sash.operation === 'TILT') lever = windowHandle(handle, arm, f, (pa0 + pa1) / 2, top - sw / 2, ci, 'ACROSS', 0)
        else if (motion.operation === 'SLIDING') {
          const ae = k + 1 < n ? pa0 + sw / 2 : pa1 - sw / 2
          slidingHandle(handle, f, ae, hb, ci)
        } else {
          const hingeLeft = (sash.hinge ?? (k < n / 2 ? 'LEFT' : 'RIGHT')) === 'LEFT'
          lever = windowHandle(handle, arm, f, hingeLeft ? pa1 - sw / 2 : pa0 + sw / 2, hb, ci, 'DOWN', hingeLeft ? -1 : 1)
        }
        if (handle.length > 0) sashPieces.push({ part: 'WINDOW_HANDLE', triangles: handle, motion })
        // v3.58.0: the handle's lever is a piece of its own, turned before the sash opens
        if (arm.length > 0 && lever) sashPieces.push({ part: 'WINDOW_HANDLE', triangles: arm, motion: { ...motion, lever } })
      }
    } else if (cellTop !== undefined) localBox(glass, f, pa0, pa1, innerB0, cellTop, gc0, gc1)
    else
      extrudeLocalPolygon(
        glass,
        f,
        [
          [pa0, innerB0],
          [pa1, innerB0],
          [pa1, paneTop(pa1)],
          [pa0, paneTop(pa0)],
        ],
        gc0,
        gc1,
      )
    if (k > 0) {
      const ma = mullionAt(k)
      if (hFar === hNear) localBox(mullions, f, ma - mw / 2, ma + mw / 2, innerB0, paneTop(ma), c0 + barInset, c1 - barInset)
      else
        extrudeLocalPolygon(
          mullions,
          f,
          [
            [ma - mw / 2, innerB0],
            [ma + mw / 2, innerB0],
            [ma + mw / 2, paneTop(ma + mw / 2)],
            [ma - mw / 2, paneTop(ma - mw / 2)],
          ],
          c0 + barInset,
          c1 - barInset,
        )
    }
  }
  const out: FillPiece[] = [
    { part: 'WINDOW_FRAME', triangles: frame },
    { part: 'WINDOW_GLASS', triangles: glass },
  ]
  if (mullions.length > 0) out.push({ part: 'WINDOW_MULLION', triangles: mullions })
  // v3.55.8 (OWNER: "gotowe elementy do dopasowania"): a module window standing over the floor gets an outer sill — a
  // plate under the opening from the frame out past the facade, a little wider than the opening, its top just over
  // the reveal's sill (display assumptions: OUTER_SILL_*)
  if (win.module && b0 >= OUTER_SILL_MIN_SILL_M) {
    const sill: Triangle[] = []
    localBox(sill, f, a0 - OUTER_SILL_SIDE_M, a1 + OUTER_SILL_SIDE_M, b0 - OUTER_SILL_THICK_M, b0 + OUTER_SILL_CLEAR_M, -OUTER_SILL_PROJECT_M, c0)
    out.push({ part: 'WINDOW_FRAME', triangles: sill })
  }
  if (!modular) return out
  // Panes that went into sashes leave the fixed glass; an empty fixed-glass piece is not emitted.
  return [...out.filter((p) => p.triangles.length > 0), ...sashPieces]
}

/**
 * 1431: fixed glazing in an outline with corners of its own: the frame is as wide along every side, and the mullions
 * and panes are what the inner outline leaves of them.
 */
function shapedFill(win: Window, opening: Opening, f: WallFrame): FillPiece[] {
  const ring = openingRing(opening)
  const inner = ringInset(ring, win.frameWidth)
  if (inner.length < 3) return []
  const c0 = win.frameInset
  const c1 = c0 + win.frameDepth
  const frame: Triangle[] = []
  extrudeLocalRegion(frame, f, (a, b, c) => wallPoint(f, a, b, c), ring, [inner], c0, c1)
  const a0 = opening.offset
  const [lo, hi] = [Math.min(...inner.map((p) => p.a)), Math.max(...inner.map((p) => p.a))]
  const n = win.mullions ? win.mullions.length + 1 : Math.max(1, win.divisions)
  const mw = Math.min(MULLION_WIDTH, (hi - lo) / n / 3)
  const bars = Array.from({ length: n - 1 }, (_, k) => (win.mullions ? a0 + win.mullions[k] * opening.width : lo + ((k + 1) * (hi - lo)) / n)).filter((a) => a > lo + win.frameWidth && a < hi - win.frameWidth)
  const between = (from: number, to: number): [number, number][] =>
    ringWithin(ringWithin(inner, { a: from, b: 1 }, { a: from, b: 0 }), { a: to, b: 0 }, { a: to, b: 1 }).map((p) => [p.a, p.b])
  const glass: Triangle[] = []
  const mullions: Triangle[] = []
  const gc0 = c0 + win.frameDepth / 2 - win.glassThickness / 2
  for (let k = 0; k <= bars.length; k++) {
    const pane = between(k > 0 ? bars[k - 1] + mw / 2 : lo - 1, k < bars.length ? bars[k] - mw / 2 : hi + 1)
    if (pane.length >= 3) extrudeLocalPolygon(glass, f, pane, gc0, gc0 + win.glassThickness)
    if (k === bars.length) continue
    const bar = between(bars[k] - mw / 2, bars[k] + mw / 2)
    if (bar.length >= 3) extrudeLocalPolygon(mullions, f, bar, c0 + BAR_INSET_M, c1 - BAR_INSET_M)
  }
  const out: FillPiece[] = [{ part: 'WINDOW_FRAME', triangles: frame }, { part: 'WINDOW_GLASS', triangles: glass }]
  if (mullions.length > 0) out.push({ part: 'WINDOW_MULLION', triangles: mullions })
  // the outer sill lies under a side that lies level; under a slope or a tip there is none
  const flat = ring.map((p, i) => [p, ring[(i + 1) % ring.length]] as const).find(([p, q]) => Math.abs(p.b - opening.sill) < 1e-6 && Math.abs(q.b - opening.sill) < 1e-6)
  if (win.module && opening.sill >= OUTER_SILL_MIN_SILL_M && flat) {
    const sill: Triangle[] = []
    localBox(sill, f, flat[0].a - OUTER_SILL_SIDE_M, flat[1].a + OUTER_SILL_SIDE_M, opening.sill - OUTER_SILL_THICK_M, opening.sill + OUTER_SILL_CLEAR_M, -OUTER_SILL_PROJECT_M, c0)
    out.push({ part: 'WINDOW_FRAME', triangles: sill })
  }
  return out
}

/** A window handle on the room face at (`a`, `b`, depth `c`): a base plate, a stem and a lever (DOWN, or ACROSS for a top-hung sash). */
/** v3.58.0: how far a window's handle turns before its sash opens, and how far a door's lever is pressed down. */
export const WINDOW_HANDLE_TURN_DEGREES = 90
export const DOOR_LEVER_PRESS_DEGREES = 32

function windowHandle(out: Triangle[], arm: Triangle[], f: WallFrame, a: number, b: number, c: number, lever: 'DOWN' | 'ACROSS', towards: -1 | 0 | 1): NonNullable<MeshMotion['lever']> {
  localBox(out, f, a - 0.016, a + 0.016, b - 0.04, b + 0.04, c, c + 0.012)
  const stem0 = wallPoint(f, a, b + 0.02, c + 0.012)
  const stem1 = wallPoint(f, a, b + 0.02, c + 0.04)
  cylinderOut(arm, stem0, stem1, 0.009, 12)
  const end = lever === 'DOWN' ? wallPoint(f, a, b - 0.11, c + 0.04) : wallPoint(f, a + 0.12, b + 0.02, c + 0.04)
  cylinderOut(arm, stem1, end, 0.009, 12)
  // the lever turns about its stem: a hanging one to level, pointing across the sash away from its closing edge
  // (`towards` along the wall); a top-hung sash's level one to upright
  const axis = unit(sub(stem1, stem0))
  const swept = cross(axis, sub(end, stem1))
  const want = lever === 'DOWN' ? scale(f.u, towards) : f.up
  return { origin: stem0, axis, degrees: (dot(swept, want) >= 0 ? 1 : -1) * WINDOW_HANDLE_TURN_DEGREES }
}

/** A lift-and-slide door's long grip on the room face: two standoffs and a bar. */
function slidingHandle(out: Triangle[], f: WallFrame, a: number, b: number, c: number): void {
  for (const db of [-0.16, 0.16]) cylinderOut(out, wallPoint(f, a, b + db, c), wallPoint(f, a, b + db, c + 0.045), 0.008, 10)
  cylinderOut(out, wallPoint(f, a, b - 0.2, c + 0.045), wallPoint(f, a, b + 0.2, c + 0.045), 0.012, 14)
}

/**
 * The motion of one sash `k` of `n` in the wall frame `f`: its extent along the wall (`pa0..pa1`), up (`b0..b1`), the
 * frame's mid-depth and the sash depth. Inward is +c (towards the room); a sash opens inward. Undefined for FIXED.
 */
function sashMotion(
  sash: { operation: string; hinge?: 'LEFT' | 'RIGHT' },
  k: number,
  n: number,
  f: WallFrame,
  e: { pa0: number; pa1: number; b0: number; b1: number; cMid: number; depth: number; door?: boolean },
  group: number,
): MeshMotion | undefined {
  const inward = scale(f.n, -1)
  // The top tips inward about the bottom edge: rotating `up` towards `inward` is about up × inward.
  const tilt = { origin: wallPoint(f, e.pa0, e.b0, e.cMid), axis: unit(cross(f.up, inward)), degrees: TILT_OPEN_DEGREES }
  // Hinged on the stated edge, else on the pane's outer edge (the end of the row it stands at).
  const hinge = sash.hinge ?? (k < n / 2 ? 'LEFT' : 'RIGHT')
  const across = hinge === 'LEFT' ? f.u : scale(f.u, -1)
  const turn = { origin: wallPoint(f, hinge === 'LEFT' ? e.pa0 : e.pa1, e.b0, e.cMid), axis: unit(cross(across, inward)), degrees: TURN_OPEN_DEGREES }
  if (sash.operation === 'TURN_TILT') {
    // v3.55.4 (OWNER: "okna przy balkonach powinny mieć nie tylko uchylenie, ale też otwarcie"): both ways, a door
    // (a sash standing on the floor) opened first, a window tilted first
    return e.door
      ? { group, operation: 'TURN', rotate: turn, alternate: { operation: 'TILT', rotate: tilt } }
      : { group, operation: 'TILT', rotate: tilt, alternate: { operation: 'TURN', rotate: turn } }
  }
  if (sash.operation === 'TILT') return { group, operation: 'TILT', rotate: tilt }
  if (sash.operation === 'TURN') return { group, operation: 'TURN', rotate: turn }
  if (sash.operation === 'SLIDING') {
    // Over the fixed neighbour: towards the next pane, or the previous one at the end of the row.
    const towards = k + 1 < n ? 1 : -1
    return {
      group,
      operation: 'SLIDING',
      translate: { step: scale(inward, e.depth + 0.01), travel: scale(f.u, towards * (e.pa1 - e.pa0) * SLIDE_SHARE) },
    }
  }
  return undefined
}

export type DoorLeafPose = {
  /** World point of the hinge axis at the leaf's base. */
  hingeBase: Vec3
  /** World unit vector from the hinge across the leaf. */
  across: Vec3
  /** Leaf width and height actually emitted. */
  width: number
  height: number
}

/** Glass in a door assembly (a sidelight or a glazed leaf) is this thick. */
export const DOOR_GLASS_THICKNESS = 0.024
/** Stile and rail width of a glazed leaf. */
export const GLAZED_LEAF_MEMBER = 0.11

export function compileDoorFill(door: Door, opening: Opening, f: WallFrame): { pieces: FillPiece[]; pose: DoorLeafPose } {
  const a0 = opening.offset
  const a1 = opening.offset + opening.width
  const b0 = opening.sill
  const b1 = opening.sill + opening.height
  const fw = door.frameWidth
  const c0 = door.frameInset
  const c1 = door.frameInset + door.frameDepth
  const frame: Triangle[] = []
  const leaf: Triangle[] = []
  const handle: Triangle[] = []
  const glass: Triangle[] = []
  const panel: Triangle[] = []
  let pose: DoorLeafPose | undefined
  // v3.55: a door that is a joinery module compiles each leaf (with its pane and handle) as its own moving pieces.
  const modular = !!door.module
  const movingLeaves: Array<{ leaf: Triangle[]; glass: Triangle[]; handle: Triangle[]; levers: Array<{ triangles: Triangle[]; lever: NonNullable<MeshMotion['lever']> }>; motion: MeshMotion }> = []
  const sectionPieces: FillPiece[] = []

  /**
   * One hinged leaf in the clear span `la0..la1` (frame members already taken
   * out), hinged on `hinge` (LEFT = the la0 edge), rotated by the door's open
   * angle. The leaf lives in its own (λ across, μ through, b up) frame; the
   * pose it returns is the animation path.
   */
  const hingedLeaf = (la0: number, la1: number, hinge: 'LEFT' | 'RIGHT', glazing: 'NONE' | 'FULL' | 'STRIP'): DoorLeafPose => {
    const glazed = glazing === 'FULL'
    const gap = 0.008
    const leafWidth = la1 - la0 - 2 * gap
    const leafBottom = b0 + (b0 <= 1e-9 ? 0.01 : gap)
    const leafTop = b1 - fw - gap
    const leafHeight = leafTop - leafBottom
    const lt = door.leafThickness
    const s = hinge === 'LEFT' ? 1 : -1
    const hingeA = hinge === 'LEFT' ? la0 + gap : la1 - gap
    const hingeC = c0 + door.frameDepth / 2
    const theta = (door.openAngle * Math.PI) / 180
    // Swing IN rotates the leaf towards +c (into the building), OUT towards -c.
    const sw = door.swing === 'IN' ? 1 : -1
    const eA = s * Math.cos(theta) // leaf direction, a component
    const eC = sw * Math.sin(theta) // leaf direction, c component
    // Leaf thickness direction, perpendicular in the (a, c) plane.
    const tA = -eC
    const tC = eA
    const local = (lambda: number, mu: number, b: number): Vec3 => wallPoint(f, hingeA + eA * lambda + tA * mu, b, hingeC + eC * lambda + tC * mu)
    const eLambda = add(scale(f.u, eA), scale(f.n, -eC))
    const eMu = add(scale(f.u, tA), scale(f.n, -tC))
    const origin = local(0, -lt / 2, leafBottom)
    const own = modular ? { leaf: [] as Triangle[], glass: [] as Triangle[], handle: [] as Triangle[], levers: [] as Array<{ triangles: Triangle[]; lever: NonNullable<MeshMotion['lever']> }> } : { leaf, glass, handle, levers: [] as Array<{ triangles: Triangle[]; lever: NonNullable<MeshMotion['lever']> }> }
    if (modular) {
      // The leaf swings on towards its swing side about the hinge line: rotating eLambda towards that side is about eLambda × side.
      const side = door.swing === 'IN' ? scale(f.n, -1) : f.n
      movingLeaves.push({
        ...own,
        motion: {
          group: movingLeaves.length,
          operation: 'SWING',
          rotate: { origin: local(0, 0, leafBottom), axis: unit(cross(eLambda, side)), degrees: Math.max(0, SWING_OPEN_DEGREES - door.openAngle) },
        },
      })
    }
    const leaf_ = own.leaf
    const glass_ = own.glass
    const handle_ = own.handle
    if (glazing === 'STRIP') {
      // v3.55.3: a narrow light inside the leaf, on its hinge side, in the leaf's own frame (an entrance door)
      const sw = Math.min(0.16, leafWidth * 0.2)
      const l0 = Math.min(0.1, leafWidth * 0.12)
      const l1 = l0 + sw
      const m0 = 0.14
      const m1 = Math.max(m0 + 0.3, leafHeight - 0.14)
      const box = (x0: number, x1: number, y0: number, y1: number): void => frameBox(leaf_, local(x0, -lt / 2, leafBottom + y0), scale(eLambda, x1 - x0), scale(eMu, lt), scale(f.up, y1 - y0))
      box(0, l0, 0, leafHeight)
      box(l1, leafWidth, 0, leafHeight)
      box(l0, l1, 0, m0)
      box(l0, l1, m1, leafHeight)
      frameBox(glass_, local(l0, -DOOR_GLASS_THICKNESS / 2, leafBottom + m0), scale(eLambda, sw), scale(eMu, DOOR_GLASS_THICKNESS), scale(f.up, m1 - m0))
    } else if (!glazed) {
      frameBox(leaf_, origin, scale(eLambda, leafWidth), scale(eMu, lt), scale(f.up, leafHeight))
    } else {
      // stiles and rails around a pane at the leaf's mid-thickness
      affineRing(leaf_, origin, eLambda, f.up, eMu, 0, leafWidth, 0, leafHeight, GLAZED_LEAF_MEMBER, 0, lt)
      const m = GLAZED_LEAF_MEMBER
      const g0 = local(m, -DOOR_GLASS_THICKNESS / 2, leafBottom + m)
      frameBox(glass_, g0, scale(eLambda, leafWidth - 2 * m), scale(eMu, DOOR_GLASS_THICKNESS), scale(f.up, leafHeight - 2 * m))
    }
    // Handle: a lever on the inside face near the free edge, at 1.0 m.
    const hLambda0 = leafWidth - 0.16
    const hLambda1 = leafWidth - 0.06
    const hB0 = Math.min(1.0, leafBottom + leafHeight * 0.5)
    if (!modular) frameBox(handle_, local(hLambda0, lt / 2, hB0), scale(eLambda, hLambda1 - hLambda0), scale(eMu, 0.06), scale(f.up, 0.03))
    else {
      // v3.55.3: a module door's hardware: a lever on a rosette and a lock escutcheon on each face; an entrance door
      // carries a long pull bar and a fingerprint button outside instead of the outer lever
      const entrance = door.usage === 'ENTRANCE' || door.module?.type === 'ENTRANCE_DOOR'
      const la = leafWidth - 0.075
      // which way along the leaf's thickness is the room: +μ or −μ, read off the wall's inward direction
      const inSide: 1 | -1 = dot(eMu, scale(f.n, -1)) >= 0 ? 1 : -1
      const lever = (towards: 1 | -1): void => {
        const side = (towards * inSide) as 1 | -1
        const face = side * (lt / 2)
        cylinderOut(handle_, local(la, face, hB0), local(la, face + side * 0.01, hB0), 0.026, 16)
        // v3.58.0: the spindle and the lever are a piece of their own — pressed down about the spindle before the leaf swings
        const arm: Triangle[] = []
        const spindle = local(la, face + side * 0.01, hB0)
        const elbow = local(la, face + side * 0.06, hB0)
        const tip = local(la - 0.135, face + side * 0.06, hB0)
        cylinderOut(arm, spindle, elbow, 0.009, 12)
        cylinderOut(arm, elbow, tip, 0.0095, 12)
        const axis = unit(sub(elbow, spindle))
        own.levers.push({ triangles: arm, lever: { origin: spindle, axis, degrees: (cross(axis, sub(tip, elbow)).y <= 0 ? 1 : -1) * DOOR_LEVER_PRESS_DEGREES, returns: true } })
        cylinderOut(handle_, local(la, face, hB0 - 0.09), local(la, face + side * 0.008, hB0 - 0.09), 0.02, 14)
      }
      lever(1)
      if (entrance) {
        const len = Math.min(1.4, leafHeight * 0.62)
        const pa = leafWidth - 0.085
        const y0 = leafBottom + (leafHeight - len) / 2
        const out = -inSide
        const face = out * (lt / 2)
        for (const y of [y0 + 0.12, y0 + len - 0.12]) cylinderOut(handle_, local(pa, face, y), local(pa, face + out * 0.06, y), 0.009, 12)
        cylinderOut(handle_, local(pa, face + out * 0.06, y0), local(pa, face + out * 0.06, y0 + len), 0.016, 16)
        cylinderOut(handle_, local(pa - 0.12, face, hB0 - 0.05), local(pa - 0.12, face + out * 0.008, hB0 - 0.05), 0.018, 16)
      } else lever(-1)
    }
    return { hingeBase: local(0, 0, leafBottom), across: eLambda, width: leafWidth, height: leafHeight }
  }

  if (!door.assembly) {
    // A U-shaped frame: two jambs and a head, one closed solid.
    extrudeLocalPolygon(
      frame,
      f,
      [
        [a0, b0],
        [a0 + fw, b0],
        [a0 + fw, b1 - fw],
        [a1 - fw, b1 - fw],
        [a1 - fw, b0],
        [a1, b0],
        [a1, b1],
        [a0, b1],
      ],
      c0,
      c1,
    )
    pose = hingedLeaf(a0 + fw, a1 - fw, door.hingeSide, 'NONE')
  } else {
    // The frame is the opening's rectangle less every panel's aperture: jambs,
    // head, the mullions between panels and a bottom rail under each fixed
    // panel, one closed solid. A leaf's aperture reaches the sill.
    const mw = door.assembly.mullionWidth
    const panels = door.assembly.panels
    const apertures: Array<{ a: number; b: number }[]> = []
    let cursor = a0
    const point = (a: number, b: number, c: number): Vec3 => wallPoint(f, a, b, c)
    panels.forEach((p: DoorPanel, i: number) => {
      const pa0 = cursor
      const pa1 = i === panels.length - 1 ? a1 : cursor + p.fraction * opening.width
      cursor = pa1
      const la0 = pa0 + (i === 0 ? fw : mw / 2)
      const la1 = pa1 - (i === panels.length - 1 ? fw : mw / 2)
      const bottom = p.kind === 'LEAF' ? b0 : b0 + fw
      apertures.push([
        { a: la0, b: bottom },
        { a: la1, b: bottom },
        { a: la1, b: b1 - fw },
        { a: la0, b: b1 - fw },
      ])
      if (p.kind === 'LEAF') {
        const leafPose = hingedLeaf(la0, la1, p.hinge, p.glazing)
        pose = pose ?? leafPose
      } else if (p.kind === 'GLAZED') {
        const gc = c0 + door.frameDepth / 2 - DOOR_GLASS_THICKNESS / 2
        localBox(glass, f, la0, la1, bottom, b1 - fw, gc, gc + DOOR_GLASS_THICKNESS)
      } else if (door.module?.type === 'GARAGE_SECTIONAL') {
        // v3.55.3: each section its own piece on the track (backing plate and face together), rolling under the ceiling
        const pc = c0 + door.frameDepth / 2 - door.leafThickness / 2
        const top = b1 - fw
        const sections = door.module.sections ?? Math.max(2, Math.round((top - bottom) / GARAGE_SECTION_M))
        const h = (top - bottom) / sections
        const origin = wallPoint(f, (la0 + la1) / 2, bottom, pc + door.leafThickness / 2)
        for (let k = 0; k < sections; k += 1) {
          const tris: Triangle[] = []
          localBox(tris, f, la0, la1, bottom + k * h, bottom + (k + 1) * h, pc + door.leafThickness * 0.6, pc + door.leafThickness)
          localBox(tris, f, la0, la1, bottom + k * h + GARAGE_GROOVE_M / 2, bottom + (k + 1) * h - GARAGE_GROOVE_M / 2, pc, pc + door.leafThickness * 0.6)
          sectionPieces.push({ part: 'DOOR_PANEL', triangles: tris, motion: { group: 0, operation: 'ROLL_UP', track: { origin, up: f.up, inward: scale(f.n, -1), height: top - bottom, start: k * h, size: h } } })
        }
      } else if (door.usage === 'GARAGE') {
        // EXTERIOR-COMPLETE: a vehicle door is a stack of horizontal sections; the grooves between them are geometry
        // (a recess over a backing plate), so the door reads as a sectional gate and not as one flat leaf.
        const pc = c0 + door.frameDepth / 2 - door.leafThickness / 2
        const top = b1 - fw
        const sections = Math.max(2, Math.round((top - bottom) / GARAGE_SECTION_M))
        const h = (top - bottom) / sections
        localBox(panel, f, la0, la1, bottom, top, pc + door.leafThickness * 0.6, pc + door.leafThickness)
        for (let k = 0; k < sections; k += 1) {
          localBox(panel, f, la0, la1, bottom + k * h + GARAGE_GROOVE_M / 2, bottom + (k + 1) * h - GARAGE_GROOVE_M / 2, pc, pc + door.leafThickness * 0.6)
        }
      } else {
        const pc = c0 + door.frameDepth / 2 - door.leafThickness / 2
        localBox(panel, f, la0, la1, bottom, b1 - fw, pc, pc + door.leafThickness)
      }
    })
    extrudeLocalRegion(
      frame,
      f,
      point,
      [
        { a: a0, b: b0 },
        { a: a1, b: b0 },
        { a: a1, b: b1 },
        { a: a0, b: b1 },
      ],
      apertures,
      c0,
      c1,
    )
  }

  const pieces: FillPiece[] = [{ part: 'DOOR_FRAME', triangles: frame }]
  if (leaf.length > 0) pieces.push({ part: 'DOOR_LEAF', triangles: leaf })
  if (glass.length > 0) pieces.push({ part: 'DOOR_GLASS', triangles: glass })
  if (panel.length > 0) {
    // A sectional door's sections roll up into its head, the frame's head member staying put.
    const rolls = door.module?.type === 'GARAGE_SECTIONAL'
    const top = wallPoint(f, a0, b1 - fw, c0).y
    const group = movingLeaves.length
    pieces.push({ part: 'DOOR_PANEL', triangles: panel, ...(rolls ? { motion: { group, operation: 'ROLL_UP' as const, fold: { top, keep: ROLLED_KEEP } } } : {}) })
  }
  if (handle.length > 0) pieces.push({ part: 'DOOR_HANDLE', triangles: handle })
  // the sections of a module sectional door: each its own moving group, placed on the track by its own start
  sectionPieces.forEach((p, k) => pieces.push({ ...p, motion: { ...(p.motion as MeshMotion), group: movingLeaves.length + k } }))
  for (const m of movingLeaves) {
    if (m.leaf.length > 0) pieces.push({ part: 'DOOR_LEAF', triangles: m.leaf, motion: m.motion })
    if (m.glass.length > 0) pieces.push({ part: 'DOOR_GLASS', triangles: m.glass, motion: m.motion })
    if (m.handle.length > 0) pieces.push({ part: 'DOOR_HANDLE', triangles: m.handle, motion: m.motion })
    for (const l of m.levers) pieces.push({ part: 'DOOR_HANDLE', triangles: l.triangles, motion: { ...m.motion, lever: l.lever } })
  }
  return {
    pieces,
    pose: pose ?? { hingeBase: wallPoint(f, a0 + fw, b0, c0 + door.frameDepth / 2), across: f.u, width: 0, height: 0 },
  }
}
