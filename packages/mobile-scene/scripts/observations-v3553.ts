/**
 * v3.55.3 — what the two ARCHON perspectives of Marcówki show and the elevations cannot, read by the assistant on
 * the OWNER's request (2026-12-01) and stated as the consultant would state it: SET_MODULE and SET_LINING proposals,
 * each naming its picture (by the page's file and its bytes' sha256), the box in that picture's pixels (800 × 600) and
 * what is seen there. They go through the analyzer's correction executor (`executeCorrections`) exactly as an API
 * answer would: checked against the element, applied in a transaction, recorded. No geometry is written by hand, and
 * nothing here names a coordinate of the house: the sizes are the openings', the bars' places fractions of them, the
 * transom heights a door's (2.10 m, the house's own interior door height). With an API key, the consultant makes
 * these same proposals from the same pictures; until then this file is the reading.
 *
 * Source pictures (downloaded outside the repository; only their names and hashes are kept here):
 *   widok-1 … 6965a4a29ffff6828c320d5f7b3bb7c6__289.jpg  sha256 d32a9a41…a0b9  (front, evening)
 *   widok-2 … c275acb47b6ed48a60468842a964ad20__290.jpg  sha256 5b9c3937…28f1  (garden, day)
 */
import type { CanonicalBuildingModel } from '@buildapp/model'
import { applyCommands, type BuildingCommand } from '@buildapp/commands'
import { executeCorrections, modelRevision } from '../../analysis-service/src/consult/correct/execute.js'
import type { BindPicture, CorrectionOutcome, CorrectionProposal } from '../../analysis-service/src/consult/correct/execute.js'

const FRONT = { n: 1, frameId: 'widok-1-6965a4a29ffff6828c320d5f7b3bb7c6__289', sourceByteHash: 'd32a9a415739bd07cf8cf3800f46dfa0cf0dae7b044be64535429dee2b8da0b9' }
const GARDEN = { n: 2, frameId: 'widok-2-c275acb47b6ed48a60468842a964ad20__290', sourceByteHash: '5b9c39379f85723eef64d045cfc995ffec5c35c3c1ab6b4e6d2b696b66f228f1' }

/** The pictures as the executor records them: name, bytes' hash, no pixels (these operations are not gated on pixels). */
export const OBSERVATION_PICTURES: BindPicture[] = [FRONT, GARDEN].map((p) => ({ ...p, projection: 'PERSPECTIVE', transform: { x0: 0, y0: 0, scale: 1 }, raster: { width: 800, height: 600, channels: 3, data: new Uint8Array(0) } }) as unknown as BindPicture)

type Observation = Omit<CorrectionProposal, 'baseRevision' | 'origin' | 'proposalId'> & { id: string }

export const OBSERVATIONS_V3553: Observation[] = [
  {
    id: 'front-gable-glazing',
    operation: 'SET_MODULE',
    targetId: 'opening-1-front-4-0-unit',
    patch: { picture: 1, box: { x0: 276, y0: 172, x1: 418, y1: 330 }, module: 'BALCONY_DOOR', mullions: [0.396], transoms: [{ pane: 0, height: 2.3 }], sashes: ['TURN_TILT', 'FIXED'] },
    justification: 'the triangular glazing over the front balcony is framed: one mullion near its tall edge, a transom over a door-height leaf (a balcony door with its handle), a fixed light above it and a fixed trapezoid beside it',
  },
  {
    id: 'garden-gable-glazing-left',
    operation: 'SET_MODULE',
    targetId: 'opening-1-rear-6-0-unit',
    patch: { picture: 2, box: { x0: 225, y0: 175, x1: 352, y1: 330 }, module: 'BALCONY_DOOR', mullions: [0.41], transoms: [{ pane: 0, height: 2.23 }], sashes: ['TURN_TILT', 'FIXED'] },
    justification: 'each of the two triangular glazings to the garden balcony has a mullion near its tall edge and a balcony door under a transom there, a fixed light over it and a fixed light beside it; the door frame’s outer top corner lies ON the raked head (the transom meets the mullion where the mullion meets the head), so the light over the door is a triangle',
  },
  {
    id: 'garden-gable-glazing-right',
    operation: 'SET_MODULE',
    targetId: 'opening-1-rear-6-1-unit',
    patch: { picture: 2, box: { x0: 432, y0: 175, x1: 560, y1: 330 }, module: 'BALCONY_DOOR', mullions: [0.59], transoms: [{ pane: 1, height: 2.23 }], sashes: ['FIXED', 'TURN_TILT'] },
    justification: 'the mirror of the left one: the door under its transom at the tall edge, by the middle of the gable',
  },
  {
    id: 'entrance-door-leaf',
    operation: 'SET_MODULE',
    targetId: 'opening-0-front-0-1-leaf',
    patch: { picture: 1, box: { x0: 296, y0: 390, x1: 330, y1: 503 }, module: 'ENTRANCE_DOOR', leafGlazing: 'STRIP' },
    justification: 'the entrance is one anthracite leaf with a long pull bar and a narrow light inside the same leaf frame, not a sidelight beside it',
  },
  {
    id: 'front-balcony-soffit',
    operation: 'SET_LINING',
    targetId: 'balcony-front-1',
    patch: { picture: 1, box: { x0: 220, y0: 370, x1: 700, y1: 382 }, material: 'TIMBER' },
    justification: 'under the dark front balcony band the soffit over the entrance is timber, lit by the downlights',
  },
  {
    id: 'garden-balcony-soffit',
    operation: 'SET_LINING',
    targetId: 'balcony-rear-1',
    patch: { picture: 2, box: { x0: 210, y0: 360, x1: 590, y1: 372 }, material: 'TIMBER' },
    justification: 'under the dark garden balcony band the soffit over the terrace is timber',
  },
  {
    id: 'garage-canopy-soffit',
    operation: 'SET_LINING',
    targetId: 'roof-attached-0',
    patch: { picture: 1, box: { x0: 240, y0: 370, x1: 712, y1: 386 }, material: 'TIMBER' },
    justification: 'v3.55.5 (OWNER on APK 1367): the canopy over the entrance and the garage door — the underside of the flat roof\'s dark front band — is timber, lit warm by its downlights, as the soffit beside it',
  },
  {
    id: 'garage-recess-return',
    operation: 'SET_LINING',
    targetId: 'return-front-0-1',
    patch: { picture: 1, box: { x0: 698, y0: 376, x1: 716, y1: 505 }, material: 'TIMBER', face: 'INNER' },
    justification: 'v3.55.5 (OWNER on APK 1367): the return at the garage recess\'s right — the inner face of the dark post, facing the door — is timber like the soffit above it',
  },
  {
    id: 'front-frame-lining',
    operation: 'SET_LINING',
    targetId: 'roof-main:gable-frame-min-z',
    patch: { picture: 1, box: { x0: 90, y0: 100, x1: 440, y1: 300 }, material: 'TIMBER' },
    justification: 'the inner faces of the white front frame — the underside of its band along both rakes and its legs\' inner sides — are timber like the gable they frame (the garden frame\'s inner faces are white: no lining there)',
  },
]

/**
 * v3.55.5 (OWNER on APK 1367: "przestrzeń nad oknem za duża, okno na projekcie jest większe — zweryfikuj wielkość okien
 * trójkątnych"): the three triangular glazings traced on the two elevations (downloaded outside the repository; names and
 * bytes' sha256 below). Scale from the main body's width between the frame's outer edges (7.90 m, the plan's printed
 * dimension) on the same picture: front 201.25 px → 25.47 px/m, garden 201.75 px → 25.54 px/m; ground at the drawn
 * base line. Each opening keeps its printed height at its tall edge (plan 320, 304, 303); its extent along the wall and
 * the height of its short edge (where the glazing meets the frame's leg) are traced. The plan prints the widths 270 and
 * 234: the elevations and the front perspective draw the glazing to the frame's leg (3.26 m, 2.54 m, 2.50 m). The
 * two readings conflict; the drawn one is taken (it is what the OWNER recognises) and the conflict stays in the evidence.
 * The garden elevation also draws a narrow timber panel between the frame's left leg and the sliding door, the mirror
 * of the wide one on the right (a region the delivery rules then run to the leg and the jamb).
 */
const FRONT_ELEVATION = 'elewacja-frontowa-…-b165fc1dadc0b7ef46c3d1d74725aea3__264.jpg sha256 fecf3358dc06bd19a774003f68f9ae388bfde0c8e44e1eba1b1b9df0365908c0'
const GARDEN_ELEVATION = 'elewacja-ogrodowa-…-9b95a143134b5e1afdf79034a2391bd8__267.jpg sha256 f156ae82210a277f04aeaec210724204b78a4153da9393820ab3b6980debb13b'
type Traced = { id: string; offset: number; width: number; short: number; tall: 'NEAR' | 'FAR'; roofId: string; picture: string; px: string; printed: string }
/**
 * v3.55.6 (OWNER on APK 1368: "linia trójkątnego okna na referencji jest równoległa z dachem"): the raked head runs
 * parallel to the roof. The extent along the wall and the short edge (where the glazing meets the frame's leg, a band
 * about 0.3 m under the frame on both elevations) stay traced; the tall edge's height is the short one plus the width
 * times the roof's pitch. v3.55.8: the two garden glazings are one mirrored pair — the traced pillar between them
 * (3.20..4.67 m, 1.47 m wide) is centred on the ridge (3.215..4.685 m), 1.5 cm from where the trace put it. It is then above the printed height (front 3.69 m against 320, garden 3.18 / 3.15 against
 * 304 / 303): the conflict stays named in the evidence.
 */
/**
 * v3.60.0 (OWNER on APK 1377, with the source's garden view beside the model: "okna w modelu idą od ściany, a na
 * referencji są odsunięte … rama okna balkonowego w kąciku dotyka linii trójkątnego okna, a na modelu nie"): the trace
 * of v3.55.5–v3.55.8 is WITHDRAWN. It took the glass to the frame's legs from 550 px elevations (±4 cm a pixel, the
 * outer ends hidden behind the balustrades' glass) against the plan, which prints 270/320 and 234/303 and draws each
 * glazing between a 0.31 m (garden) and 0.60 m (front) piece of wall at the leg and the pillar or the ridge: attic plan
 * rzut-poddasza-…-117abb705763e8815846decc6fef54fd__11917.gif (853 × 853 px, 37.85 px/m between the outer faces,
 * 47..346 px), garden wall row y 200: wall 47..82, glass 83..170, pillar 171..220, glass 221..308, wall 309..345;
 * front wall row y 664: wall 47..195, glass 196..297, wall 298..345. The analyzer's own openings (offsets 3.925 /
 * 4.604 / 0.982, widths 2.70 / 2.34 / 2.34, tall edges 3.20 / 3.04 / 3.03, heads parallel to the roof) agree with
 * those rows within 3 cm and are what the model keeps; a plan outranks an elevation on where an opening is along its
 * wall. Nothing is traced over them.
 */
export const TRACED_GLAZINGS_V3555: Traced[] = []

/**
 * v3.60.0 (OWNER: "sprawdź jeszcze raz rozmieszczenie wszystkich otworów i okien i drzwi"): every exterior opening
 * held against the plans' own pixels. The ground floor's eight agree within 3 cm and stay. The three rooflights were
 * taken from light patches on the side renders (0.62 m wide); the attic plan prints 78/118 at each and draws its
 * dashed outline: rows y 407.5..438 and 488.6..517 (z centres 7.55 and 5.435 m), columns 64.7..95.3 and
 * 296.7..327.2 px (x centres 0.872 m from each eave wall's outer face, taken as one mirrored pair). The printed size
 * is laid about the drawn centre: 0.78 m along the ridge, 1.18 m up the slope (its plan length times the pitch's
 * cosine).
 */
export const TRACED_ROOFLIGHTS_V3600 = [
  { id: 'rooflight-left-0', side: 'MIN', acrossCentre: 0.872, alongCentre: 5.435 },
  { id: 'rooflight-left-1', side: 'MIN', acrossCentre: 0.872, alongCentre: 7.55 },
  { id: 'rooflight-right-0', side: 'MAX', acrossCentre: 0.872, alongCentre: 5.435 },
] as const
export const ROOFLIGHT_PRINTED = { width: 0.78, length: 1.18, callout: '78/118' } as const
const ATTIC_PLAN = 'rzut-poddasza-z-powierzchniami-…-117abb705763e8815846decc6fef54fd__11917.gif'

/** A traced glazing's two edge heights (above its sill): the short one traced, the tall one parallel to the roof. */
export function tracedHeights(t: Traced, pitchDeg: number): { height: number; heightFar: number } {
  const tall = Math.round((t.short + t.width * Math.tan((pitchDeg * Math.PI) / 180)) * 1e6) / 1e6
  return t.tall === 'NEAR' ? { height: tall, heightFar: t.short } : { height: t.short, heightFar: tall }
}
export const TRACED_REGIONS_V3555 = [
  { id: 'traced-v3555-garden-left-timber', hostId: 'ring-main-0-w2', rect: { a0: 0.7, a1: 0.934175, b0: 0, b1: 3.06 }, materialId: 'mat-timber', picture: GARDEN_ELEVATION, px: 'timber x 235..243 px, y 181..245 px' },
]

/**
 * v3.55.5 (OWNER on APK 1367: "czarny element nie jest czarny, to kolor okna"): the dark render measured on the two
 * daylight elevations — the garden balcony band, the annex wall, the gable infill, the garage band, the garage wall — is
 * a graphite #535556 (medians 84,86,87 · 81,83,84 · 82,84,85 · 82,84,85 · 84,85,86), the same grey as the window and
 * door frames there (#4e4e4e); the model's #3a3a3c was the catalogue's dark render, drawn near black.
 */
export const TRACED_COLOURS_V3555 = [{ materialId: 'mat-render-dark', color: '#535556', why: `median of five dark-render regions on ${FRONT_ELEVATION} and ${GARDEN_ELEVATION}` }]

/** v3.55.8: how near a traced glazing edge must be to a frame leg to be put on it. */
export const LEG_SNAP_M = 0.08

/** The inner faces of the legs of a gable frame standing in front of wall [wallId], as offsets along that wall. */
export function frameLegsAlong(model: CanonicalBuildingModel, wallId: string): number[] {
  const w = model.walls.find((x) => x.id === wallId)
  if (!w) return []
  const L = Math.hypot(w.end.x - w.start.x, w.end.z - w.start.z)
  const ux = (w.end.x - w.start.x) / L
  const uz = (w.end.z - w.start.z) / L
  const out: number[] = []
  for (const p of model.wallPanels.filter((x) => x.role === 'GABLE_FRAME')) {
    const pl = Math.hypot(p.end.x - p.start.x, p.end.z - p.start.z)
    const px = (p.end.x - p.start.x) / pl
    const pz = (p.end.z - p.start.z) / pl
    if (Math.abs(px * ux + pz * uz) < 0.999) continue
    // only the frame standing in front of this wall: its line within its own depth (and a little) of the wall's
    const off = Math.abs((p.start.x - w.start.x) * -uz + (p.start.z - w.start.z) * ux)
    if (off > p.thickness + 0.2) continue
    const along = (u: number): number => (p.start.x + px * u - w.start.x) * ux + (p.start.z + pz * u - w.start.z) * uz
    // a leg's inner face: where the profile's underside rises past the wall's base (or comes back down to it)
    const base = (model.levels.find((l) => l.id === w.levelId)?.elevation ?? 0) + w.baseOffset + 0.05
    for (let i = 0; i + 1 < p.bottom.length; i++) {
      const q0 = p.bottom[i]
      const q1 = p.bottom[i + 1]
      if ((q0.y <= base) !== (q1.y <= base) && Math.abs(q1.u - q0.u) < 0.05) out.push(along((q0.u + q1.u) / 2))
    }
  }
  return out
}

/** The traced corrections as commands, each carrying its evidence: the model validates them like any other edit. */
export function tracedCommands(model: CanonicalBuildingModel): BuildingCommand[] {
  const out: BuildingCommand[] = []
  for (const t of TRACED_GLAZINGS_V3555) {
    const o = model.openings.find((x) => x.id === t.id)
    const roof = model.roofs.find((r) => r.id === t.roofId)
    if (!o || !roof) continue
    // v3.55.8: an edge traced within LEG_SNAP_M of a gable frame's leg is on the leg (the elevation draws the glass
    // meeting it; a few centimetres of trace left a sliver of wall between them)
    const legs = frameLegsAlong(model, o.wallId)
    const snap = (a: number): number => legs.find((l) => Math.abs(l - a) <= LEG_SNAP_M) ?? a
    const a0 = Math.round(snap(t.offset) * 1e6) / 1e6
    const a1 = Math.round(snap(t.offset + t.width) * 1e6) / 1e6
    const h = tracedHeights({ ...t, width: a1 - a0 }, roof.pitchDeg)
    out.push({ type: 'setProperty', targetId: t.id, property: 'offset', value: a0 })
    out.push({ type: 'setProperty', targetId: t.id, property: 'width', value: Math.round((a1 - a0) * 1e6) / 1e6 })
    out.push({ type: 'setProperty', targetId: t.id, property: 'height', value: h.height })
    out.push({ type: 'setProperty', targetId: t.id, property: 'head', value: { kind: 'RAKED', heightFar: h.heightFar } })
    out.push({
      type: 'setEvidence',
      targetId: t.id,
      evidence: {
        status: 'SOURCE_DERIVED',
        interpretation: `v3.55.6 traced on ${t.picture}: ${t.px}; along the wall and the short edge's height traced, the head parallel to ${t.roofId} (OWNER); the printed ${t.printed} conflicts in width and tall height, the drawn extent and the roof's slope are taken`,
        properties: { offset: 'SOURCE_DERIVED', width: 'SOURCE_DERIVED', height: 'SOURCE_DERIVED' },
      },
    } as BuildingCommand)
  }
  for (const t of TRACED_ROOFLIGHTS_V3600) {
    const o = model.roofOpenings.find((x) => x.id === t.id)
    const roof = o && model.roofs.find((r) => r.id === o.roofId)
    if (!o || !roof || roof.ridgeAxis !== 'Z') continue
    const r6 = (v: number): number => Math.round(v * 1e6) / 1e6
    const half = (ROOFLIGHT_PRINTED.length * Math.cos((roof.pitchDeg * Math.PI) / 180)) / 2
    const cx = t.side === 'MIN' ? roof.footprint.minX + t.acrossCentre : roof.footprint.maxX - t.acrossCentre
    const footprint = { minX: r6(cx - half), maxX: r6(cx + half), minZ: r6(t.alongCentre - ROOFLIGHT_PRINTED.width / 2), maxZ: r6(t.alongCentre + ROOFLIGHT_PRINTED.width / 2) }
    out.push({ type: 'setProperty', targetId: t.id, property: 'footprint', value: footprint } as BuildingCommand)
    out.push({
      type: 'setEvidence',
      targetId: t.id,
      evidence: {
        status: 'SOURCE_DERIVED',
        interpretation: `v3.60.0 the printed ${ROOFLIGHT_PRINTED.callout} laid about the centre of its dashed outline on ${ATTIC_PLAN} (37.85 px/m); the patch read on the side render was ${r6(o.footprint.maxZ - o.footprint.minZ)} m wide`,
        properties: { footprint: 'SOURCE_DERIVED' },
      },
    } as BuildingCommand)
  }
  for (const c of TRACED_COLOURS_V3555) {
    if (model.materials.some((x) => x.id === c.materialId)) out.push({ type: 'setProperty', targetId: c.materialId, property: 'color', value: c.color } as BuildingCommand)
  }
  for (const r of TRACED_REGIONS_V3555) {
    if (model.surfaceRegions.some((x) => x.id === r.id)) continue
    out.push({ type: 'createSurfaceRegion', id: r.id, hostId: r.hostId, face: 'OUTER', rect: r.rect, materialId: r.materialId } as BuildingCommand)
  }
  return out
}

/** The observations applied to [model] through the correction executor; every record kept, refusals included. */
export function applyObservations(model0: CanonicalBuildingModel): CorrectionOutcome {
  const traced = applyCommands(model0, tracedCommands(model0))
  if (traced.failedAt !== undefined) throw new Error(`traced correction ${traced.failedAt} refused: ${JSON.stringify(traced.results[traced.failedAt])}`)
  const model = traced.model
  const baseRevision = modelRevision(model)
  const proposals: CorrectionProposal[] = OBSERVATIONS_V3553.map(({ id, ...o }) => ({ ...o, proposalId: `obs-v3553-${id}`, baseRevision, origin: 'REVIEW', uncertainty: 'LOW' }))
  return executeCorrections({ model, views: [], pictures: OBSERVATION_PICTURES, proposals })
}
