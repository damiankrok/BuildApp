/**
 * H5 (ADR-H5-3): a PERGOLA the elevation reader draws on two ADJACENT sides is one frame seen face-on and end-on — the
 * same pairing as a stack seen from the eaves and from a gable (chimney-fusion.ts). Until now a sketched PERGOLA (or
 * POST) had no consumer and was named and dropped. Each pair becomes ADD_PERGOLA from both boxes; the plan rectangle is
 * the same whichever picture is taken as face-on, only which edge meets the house differs, so both orientations are
 * proposed, the wider first, and the second is a duplicate once the first stands (PERGOLA_ALREADY_THERE). A pergola drawn
 * on one side only stays unbuilt and named: one elevation does not give its depth.
 */
import type { CorrectionProposal } from './execute.js'

export type SketchedFrame = { proposalId: string; frameId: string; side: 'FRONT' | 'RIGHT' | 'REAR' | 'LEFT'; box: { x0: number; y0: number; x1: number; y1: number }; material?: 'TIMBER' | 'DARK_RENDER' | 'LIGHT_RENDER'; posts?: number }

const AXIS = { FRONT: 'x', REAR: 'x', LEFT: 'z', RIGHT: 'z' } as const

export function pergolaProposals(frames: readonly SketchedFrame[], baseRevision: string): { proposals: CorrectionProposal[]; unpaired: string[] } {
  const proposals: CorrectionProposal[] = []
  const paired = new Set<string>()
  for (let i = 0; i < frames.length; i += 1) {
    for (let j = i + 1; j < frames.length; j += 1) {
      const [a, b] = [frames[i], frames[j]]
      if (AXIS[a.side] === AXIS[b.side]) continue
      const wide = a.box.x1 - a.box.x0 >= b.box.x1 - b.box.x0 ? [a, b] : [b, a]
      for (const [face, end] of [wide, [wide[1], wide[0]]]) {
        proposals.push({
          proposalId: `sk:pergola:${face.proposalId}+${end.proposalId}`,
          baseRevision,
          operation: 'ADD_PERGOLA',
          targetId: face.side,
          frameId: face.frameId,
          patch: { box: face.box, depthFrameId: end.frameId, depthBox: end.box, ...(face.material ? { material: face.material } : {}), ...(face.posts !== undefined ? { posts: face.posts } : {}) },
          origin: 'SKETCH',
          uncertainty: 'MEDIUM',
          justification: `the elevation reader draws a pergola on the ${face.side.toLowerCase()} side and on the ${end.side.toLowerCase()} side: one frame, its run on one, its depth on the other`,
        } as CorrectionProposal)
      }
      paired.add(a.proposalId)
      paired.add(b.proposalId)
    }
  }
  return { proposals, unpaired: frames.filter((f) => !paired.has(f.proposalId)).map((f) => f.proposalId) }
}
