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
import type { CanonicalBuildingModel } from '../../../packages/model/src/index.js'
import { executeCorrections, modelRevision } from '../../../packages/analysis-service/src/consult/correct/execute.js'
import type { BindPicture, CorrectionOutcome, CorrectionProposal } from '../../../packages/analysis-service/src/consult/correct/execute.js'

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
    patch: { picture: 1, box: { x0: 276, y0: 172, x1: 418, y1: 330 }, module: 'BALCONY_DOOR', mullions: [0.36], transoms: [{ pane: 0, height: 2.1 }], sashes: ['TURN_TILT', 'FIXED'] },
    justification: 'the triangular glazing over the front balcony is framed: one mullion near its tall edge, a transom over a door-height leaf (a balcony door with its handle), a fixed light above it and a fixed trapezoid beside it',
  },
  {
    id: 'garden-gable-glazing-left',
    operation: 'SET_MODULE',
    targetId: 'opening-1-rear-6-0-unit',
    patch: { picture: 2, box: { x0: 225, y0: 175, x1: 352, y1: 330 }, module: 'BALCONY_DOOR', mullions: [0.37], transoms: [{ pane: 0, height: 2.1 }], sashes: ['TURN_TILT', 'FIXED'] },
    justification: 'each of the two triangular glazings to the garden balcony has a mullion near its tall edge and a balcony door under a transom there, a fixed light over it and a fixed triangle beside it',
  },
  {
    id: 'garden-gable-glazing-right',
    operation: 'SET_MODULE',
    targetId: 'opening-1-rear-6-1-unit',
    patch: { picture: 2, box: { x0: 432, y0: 175, x1: 560, y1: 330 }, module: 'BALCONY_DOOR', mullions: [0.63], transoms: [{ pane: 1, height: 2.1 }], sashes: ['FIXED', 'TURN_TILT'] },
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
    id: 'front-frame-lining',
    operation: 'SET_LINING',
    targetId: 'roof-main:gable-frame-min-z',
    patch: { picture: 1, box: { x0: 90, y0: 100, x1: 440, y1: 300 }, material: 'TIMBER' },
    justification: 'the inner faces of the white front frame — the underside of its band along both rakes and its legs\' inner sides — are timber like the gable they frame (the garden frame\'s inner faces are white: no lining there)',
  },
]

/** The observations applied to [model] through the correction executor; every record kept, refusals included. */
export function applyObservations(model: CanonicalBuildingModel): CorrectionOutcome {
  const baseRevision = modelRevision(model)
  const proposals: CorrectionProposal[] = OBSERVATIONS_V3553.map(({ id, ...o }) => ({ ...o, proposalId: `obs-v3553-${id}`, baseRevision, origin: 'REVIEW', uncertainty: 'LOW' }))
  return executeCorrections({ model, views: [], pictures: OBSERVATION_PICTURES, proposals })
}
