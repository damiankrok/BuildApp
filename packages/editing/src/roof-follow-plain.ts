/**
 * The roofs after the walls, plainly: a roof stated over a rectangle takes the wall's movement on the side that stood on
 * it. Anything a plain movement cannot answer for (a roof of planes, half a side) is refused. The roof family's
 * `roof-follow.ts` replaces this as soon as it is there.
 */
import type { CanonicalBuildingModel, PlanRect } from '@buildapp/model'
import type { EditResult, WallShift } from './editor.js'

const NEAR = 1.2

export function PLAIN_ROOF_FOLLOW(before: CanonicalBuildingModel, draft: CanonicalBuildingModel, shifts: readonly WallShift[]): EditResult {
  if (shifts.every((s) => Math.abs(s.distance) < 1e-9)) return { ok: true, model: draft }
  if (draft.roofPlanes.length > 0) return { ok: false, refusal: { code: 'ROOF_WOULD_BREAK', target: draft.roofPlanes[0].id } }
  const roofs = draft.roofs.map((roof) => {
    const f: PlanRect = { ...roof.footprint }
    for (const s of shifts) {
      const wall = before.walls.find((w) => w.id === s.wallId)
      if (!wall || !(wall.topProfile?.kind === 'FOLLOW_ROOF' && wall.topProfile.roofId === roof.id)) continue
      const x = s.normal.x * s.distance
      const z = s.normal.z * s.distance
      if (Math.abs(x) > 1e-9) {
        const side = s.normal.x > 0 ? 'maxX' : 'minX'
        if (Math.abs(roof.footprint[side] - wall.start.x) < NEAR) f[side] = roof.footprint[side] + x
      } else if (Math.abs(z) > 1e-9) {
        const side = s.normal.z > 0 ? 'maxZ' : 'minZ'
        if (Math.abs(roof.footprint[side] - wall.start.z) < NEAR) f[side] = roof.footprint[side] + z
      }
    }
    return { ...roof, footprint: f }
  })
  return { ok: true, model: { ...draft, roofs }, notices: [{ code: 'ROOF_FOLLOWED' }] }
}
