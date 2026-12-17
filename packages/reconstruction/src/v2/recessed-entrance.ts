import type { MassV2 } from './building.js'
import { endJambs, planGaps, readWallOpenings } from './openings-v2.js'
import type { OpeningReadingInput, OpeningV2 } from './openings-v2.js'

/**
 * A projecting wing can hide the last jamb from the normal corner inset. A
 * slightly inaccurate depth can also make a vestibule look like one broad
 * opening. On the sheltered front only, scan parallel cuts through the wall.
 * Keep a doorway only with a stable narrow plan gap AND a floor-height opening
 * on the elevation. The extra cuts never move the storey's envelope.
 */
export function recessedEntrance(input: OpeningReadingInput, masses: readonly MassV2[], ordinary: OpeningV2[]): OpeningV2[] {
  const { host, plan, planRaster, wallThicknessM: thickness } = input
  if (host.facade !== 'FRONT' || host.storeyIndex !== 0 || !input.views.length || ordinary.some(o => o.family === 'DOOR')) return ordinary
  const edges = masses.filter(m => m.id !== host.massId && m.storeys.includes(0) && m.z0 < host.planeAt - thickness && m.z1 >= host.planeAt - thickness)
    .flatMap(m => [m.x0, m.x1]).filter(x => x >= host.from - thickness && x <= host.to + thickness)
  if (!edges.length) return ordinary

  // A face runs only as far as the projecting wing. Registration noise
  // can leave a few centimetres of an entrance across that shared line.
  for (const o of ordinary) {
    if (o.widthM < 0.8 || o.widthM > 1.5 || o.profile !== 'RECTANGULAR' || o.leaves || o.leaf) continue
    for (const m of masses) {
      if (m.id === host.massId || !m.storeys.includes(0) || Math.abs(m.z1 - host.planeAt) > 0.05) continue
      const [a, b] = o.interval
      const span: [number, number] | undefined = a < m.x0 && b > m.x0 && b - m.x0 <= thickness / 2 ? [host.from, m.x0]
        : b > m.x1 && a < m.x1 && m.x1 - a <= thickness / 2 ? [m.x1, host.to] : undefined
      if (!span) continue
      const fit = endJambs(o.interval, span, true)
      if (!fit || ordinary.some(t => t !== o && fit.interval[0] < t.interval[1] + 0.05 && fit.interval[1] > t.interval[0] - 0.05)) continue
      // A neighbouring dimension can be bound to the unclipped gap. Require
      // independent evidence of floor contact at the corrected position.
      const [probe] = readWallOpenings({ ...input, callouts: [], garageRooms: [], vehicleMouth: undefined,
        trace: undefined, onRefused: undefined,
        gaps: [{ interval: fit.interval, stubs: [], pixelRect: o.planGap.pixelRect }] })
      if (!probe?.elevation || probe.elevation.sillY > host.floorY + 0.15 ||
          probe.headY - host.floorY < 1.85 || probe.headY - host.floorY > 2.65) continue
      return ordinary.map(t => t !== o ? t : ({ ...probe, id: o.id, family: 'DOOR', sillY: host.floorY,
        provenance: { ...probe.provenance, width: 'ASSUMED_FOR_RENDERING', interval: 'ASSUMED_FOR_RENDERING', family: 'ASSUMED_FOR_RENDERING', sill: 'ASSUMED_FOR_RENDERING' },
        why: probe.why + '; DISPLAY_ASSUMPTION: entrance beside the projecting wing, kept on the exposed wall with its own jamb' }))
    }
  }
  type Cut = { gap: ReturnType<typeof planGaps>[number]; old?: OpeningV2 }
  const cuts: Cut[] = []
  const step = Math.max(plan.mppY, thickness / 5)
  for (let n = -2; n <= 10; n++) {
    const at = host.centreAt - n * step
    const probe = { ...host, endsAtFaces: true, centreAt: at }
    for (const gap of planGaps(planRaster, plan, probe, thickness)) {
      const [a, b] = gap.interval
      if (b - a < 0.8 || b - a > 1.5 || !edges.some(x => Math.min(Math.abs(x - a), Math.abs(x - b)) < 1.6)) continue
      const overlaps = ordinary.filter(o => a < o.interval[1] + 0.04 && b > o.interval[0] - 0.04)
      const old = overlaps[0]
      if (old) {
        if (overlaps.length > 1 || old.callout || old.leaf || old.leaves || old.family !== 'MULTI_PANEL_GLAZING' ||
          old.sillY > host.floorY + 0.1 || a < old.interval[0] + 0.1 || b > old.interval[1] - 0.1) continue
      } else if (!edges.some(x => Math.min(Math.abs(x - a), Math.abs(x - b)) < thickness) || Math.abs(n) > 2) continue
      cuts.push({ gap, old })
    }
  }
  const viable = cuts.filter(c => cuts.filter(t => t.gap.interval.every((v, i) => Math.abs(v - c.gap.interval[i]) <= 0.08)).length >= 3)
  if (!viable.length || viable.some(c => Math.abs(c.gap.interval[0] - viable[0].gap.interval[0]) > 0.12)) return ordinary
  const { gap, old } = viable[Math.floor(viable.length / 2)]
  const [door] = readWallOpenings({
    ...input, host: { ...host, endsAtFaces: true }, gaps: [gap], trace: undefined, onRefused: undefined,
    // Any callout already owned by a different gap remains with that gap.
    callouts: [], garageRooms: [], vehicleMouth: undefined,
  })
  // A wide frame surrounding a narrower leaf may be the only border visible
  // on the elevation. Use it to confirm floor contact, not as the leaf height.
  const extent = door?.elevation ?? (door?.family === 'DOOR' ? old?.elevation : undefined)
  if (!door || !extent || door.widthM < 0.75 || door.widthM > 1.5 || extent.sillY > host.floorY + 0.15 ||
    door.headY - host.floorY < 1.85 || door.headY - host.floorY > 2.7 || door.profile !== 'RECTANGULAR') return ordinary
  door.id = old?.id ?? door.id + '-entry'
  door.family = 'DOOR'
  door.provenance.family = 'ASSUMED_FOR_RENDERING'
  door.sillY = host.floorY
  door.provenance.sill = 'ASSUMED_FOR_RENDERING'
  door.why += '; DISPLAY_ASSUMPTION: narrow gap repeated through the sheltered front wall, reaching the floor on the elevation'
  return old ? ordinary.map(o => o === old ? door : o) : [...ordinary, door]
}
