/**
 * v3.59.0 (arbitration 1.6.0): the DECISION of the body arbitration as one pure function, and what a replacement costs.
 *
 * Until 1.6.0 the arbitration counted contradictions only. The body built from the plan outline and the elevations is a
 * shell: it has the walls of one storey and a roof, no room, no stair, no balcony and no second floor, and no operation
 * of the correction registry lays any of those on it afterwards. So "LOCAL's body is contradicted once, the other body
 * not at all" replaced a two-storey house with thirteen rooms, a stair and two balconies by a one-storey shell, on ONE
 * elevation whose rows did not land — and the same pictures, read again by the same remote reader, had the same
 * elevation fail on both bodies (set aside) and LOCAL stand. One reading of one picture decided what the house is.
 *
 * The rule: A REPLACEMENT IS CHARGED FOR WHAT IT CANNOT LAY AGAIN.
 *
 * 1. What each body HOLDS is counted (`holdingsOf`): storeys, rooms, stairs, balconies, openings, rooflights, chimneys,
 *    terraces. A kind a listed operation lays on a body afterwards (an opening, a rooflight, a chimney, a terrace) is
 *    RELAYABLE: losing it at the replacement costs a correction, not the fact. A kind no operation lays (a storey, a
 *    room, a stair, a balcony) is lost for good when the body is replaced.
 * 2. Where the replacement loses nothing of the second kind, the decision is exactly the one before 1.6.0.
 * 3. Where it does, the evidence against LOCAL's body must be CORROBORATED before the body is replaced:
 *    - a statement about the PLAN the lost content stands on refutes that content with the body — a printed overall
 *      dimension LOCAL's outline contradicts, or the structure agreed across the elevations (the form). One is enough,
 *      as before: rooms traced on an outline at another size, or in a house of another shape, are not facts to keep;
 *    - a statement about ONE SIDE or ONE HEIGHT — an elevation that does not register, the page's height — says that
 *      side's width or a height is wrong. It does not say the plan's rooms are. Alone it is one witness, and one
 *      picture's reading is the thing that differs between two readings of the same page: it needs a second,
 *      independent statement against LOCAL (`CORROBORATION` = 2 — a witness and one that corroborates it, not a
 *      number fitted to a house).
 *    Otherwise LOCAL stands. The statements against it are not dropped: they are returned as OPEN contradictions,
 *    each named with what it says and what would settle it, and travel in the arbitration's record.
 *
 * Nothing here reads a house's name or a benchmark answer; the counts come from the two models.
 */
import type { CanonicalBuildingModel } from '@buildapp/model'
import type { PatchOperation } from './correct/registry.js'
import { bodiesOf } from './massing/massing.js'

export const BODY_ARBITRATION_VERSION = '1.7.0' as const
/** A witness and one that corroborates it. */
export const CORROBORATION = 2 as const

export const HOLDING_KINDS = ['storeys', 'rooms', 'stairs', 'balconies', 'openings', 'rooflights', 'chimneys', 'terraces'] as const
export type HoldingKind = (typeof HOLDING_KINDS)[number]
export type BodyHoldings = Record<HoldingKind, number>

/**
 * The operation of the correction registry that lays a kind on a body after it was built; null: none does (the
 * registry's UNSUPPORTED families INTERIOR and BALCONY; a storey is made by the body's builder only).
 */
export const RELAYING_OPERATION: Record<HoldingKind, PatchOperation | null> = {
  storeys: null,
  rooms: null,
  stairs: null,
  balconies: null,
  openings: 'ADD_OPENING',
  rooflights: 'ADD_ROOF_WINDOW',
  chimneys: 'ADD_CHIMNEY',
  terraces: 'SET_TERRACE',
}

export function holdingsOf(model: CanonicalBuildingModel): BodyHoldings {
  return {
    storeys: model.levels.length,
    rooms: model.rooms.length,
    stairs: model.stairs.length,
    balconies: model.balconies.length,
    openings: model.openings.length,
    rooflights: model.rooflights.length,
    chimneys: model.chimneys.length,
    terraces: model.terraces.length,
  }
}

/**
 * The extent of the model's BODIES — its exterior wall rings — along x and z. A wall outside every ring (a return beside
 * an entrance, a screen wall of a terrace) is not in it.
 *
 * 1.6.0: a printed overall dimension measures the outline of the building. Whether its dimension line runs past a wall
 * that stands outside the outline is the drawing's choice, so a body is contradicted by a printed dimension only when
 * NEITHER its whole walled box NOR its bodies' extent is that long. (A live run read a second overall dimension the
 * earlier runs had not; the body's rings measured exactly that, its box 0.99 m more by one return wall — and the
 * dimension counted as a statement about the plan against the body.)
 */
export function bodiesExtent(model: CanonicalBuildingModel): { x: number; z: number } | undefined {
  const bs = bodiesOf(model)
  if (bs.length === 0) return undefined
  return { x: Math.max(...bs.map((b) => b.rect.maxX)) - Math.min(...bs.map((b) => b.rect.minX)), z: Math.max(...bs.map((b) => b.rect.maxZ)) - Math.min(...bs.map((b) => b.rect.minZ)) }
}

export type ReplacementLoss = {
  local: BodyHoldings
  alternative: BodyHoldings
  /** What LOCAL holds and the other body does not, of the kinds no operation lays again. Empty: nothing is lost for good. */
  notRelayable: Partial<BodyHoldings>
  /** The same of the kinds a listed operation lays again (a correction's work, not a lost fact). */
  relayable: Partial<BodyHoldings>
}

export function replacementLoss(local: BodyHoldings, alternative: BodyHoldings): ReplacementLoss {
  const notRelayable: Partial<BodyHoldings> = {}
  const relayable: Partial<BodyHoldings> = {}
  for (const k of HOLDING_KINDS) {
    const d = local[k] - alternative[k]
    if (d <= 0) continue
    if (RELAYING_OPERATION[k] === null) notRelayable[k] = d
    else relayable[k] = d
  }
  return { local, alternative, notRelayable, relayable }
}

/** The part of a body's evidence the decision reads (`BodyEvidence` of the consultation satisfies it). */
export type ArbitrationEvidence = {
  registrations: ReadonlyArray<{ frameId: string; side: string; ok: boolean; code: string; why?: string }>
  printed: ReadonlyArray<{ literal: string; valueM: number; modelM: number; agrees: boolean }>
  height?: { publishedM: number; modelRidgeM: number; agrees: boolean }
  form?: { verdict: 'CONTRADICTS' | 'AGREES' | 'SILENT'; flatVolumes: number; reportedFlatVolumes: number; reportedMainRoof: string; structure?: string[] }
  contradictions: number
  supports: number
}

/** A source statement LOCAL's body contradicts and the run did not act on: named, with what would settle it. */
export type OpenContradiction = {
  kind: 'ELEVATION_NOT_REGISTERED' | 'PRINTED_DIMENSION' | 'PUBLISHED_HEIGHT' | 'FORM'
  /** Whether it speaks of the plan the interior stands on (PLAN) or of one side or one height (SIDE_OR_HEIGHT). */
  about: 'PLAN' | 'SIDE_OR_HEIGHT'
  frameId?: string
  side?: string
  code?: string
  statement: string
  settledBy: string
}

export type ArbitrationDecision = {
  decision: 'LOCAL_STANDS' | 'REPLACED_BY_SOURCE_BODY'
  /** Which rule replaced the body (absent when LOCAL stands). */
  route?: 'UNCONTRADICTED' | 'FORM'
  /** Elevations that register on neither body, set aside on both sides. */
  failsBoth: string[]
  localC: number
  altC: number
  /** 1.6.0: the replacement was refused for what it would lose, on evidence that is not corroborated. */
  refusedForLoss: boolean
  /** 1.7.0 (stage H7): the replacement was refused because the plan confirms LOCAL's body (every printed overall dimension agrees, no statement about the plan against it) and the other body would only lose detail. */
  keptForPlan?: boolean
  /** Statements against LOCAL of each kind, after the set-aside. */
  against: { plan: number; sideOrHeight: number }
  /** The statements against LOCAL's body that stay open when it stands. */
  open: OpenContradiction[]
}

/** Every source statement the evidence holds against a body, named (elevations set aside on both bodies left out). */
export function contradictionsOf(ev: ArbitrationEvidence, setAside: ReadonlySet<string> = new Set()): OpenContradiction[] {
  const out: OpenContradiction[] = []
  for (const q of ev.registrations) {
    if (q.ok || setAside.has(q.frameId)) continue
    out.push({ kind: 'ELEVATION_NOT_REGISTERED', about: 'SIDE_OR_HEIGHT', frameId: q.frameId, side: q.side, code: q.code, statement: (q.why ?? `the elevation does not register on the ${q.side.toLowerCase()} side (${q.code})`).slice(0, 400), settledBy: 'a second reading of that elevation that registers, or a correction of the side or height it disputes (SET_ROOF, SET_PARAMETER, SET_OUTLINE) measured against the picture' })
  }
  for (const d of ev.printed) {
    if (d.agrees) continue
    out.push({ kind: 'PRINTED_DIMENSION', about: 'PLAN', statement: `the plan prints ${d.literal} (${d.valueM} m); the body measures ${d.modelM} m`, settledBy: 'SET_OUTLINE from the plan the dimension is printed on, or the dimension read again' })
  }
  if (ev.height && !ev.height.agrees) out.push({ kind: 'PUBLISHED_HEIGHT', about: 'SIDE_OR_HEIGHT', statement: `the page publishes a building height of ${ev.height.publishedM} m; the body's ridge stands at ${ev.height.modelRidgeM} m`, settledBy: 'SET_ROOF or SET_PARAMETER from an elevation or a section that prints the heights' })
  if (ev.form?.verdict === 'CONTRADICTS') out.push({ kind: 'FORM', about: 'PLAN', statement: (ev.form.structure && ev.form.structure.length > 0 ? ev.form.structure.join('; ') : `the agreed structure reports a ${ev.form.reportedMainRoof} main roof and ${ev.form.reportedFlatVolumes} flat-roofed volume(s); the body has ${ev.form.flatVolumes}`).slice(0, 400), settledBy: 'a body whose volumes, storeys and ridge are the agreed ones' })
  return out
}

/**
 * LOCAL's body or the one built from the plan outline and the elevations. `loss` absent: decided as before 1.6.0
 * (rules 1.1.0 – 1.5.0, unchanged): the other body replaces LOCAL's when it is itself uncontradicted, less contradicted
 * than LOCAL's and supported at least as much — or when the agreed form contradicts LOCAL's and agrees with it, it is
 * contradicted no more, its printed dimensions are no worse and the page's height does not refute it.
 */
export function decideBodyArbitration(local: ArbitrationEvidence, alternative: ArbitrationEvidence, loss?: ReplacementLoss): ArbitrationDecision {
  const failsBoth = alternative.registrations.filter((q) => !q.ok && local.registrations.some((l) => l.frameId === q.frameId && !l.ok)).map((q) => q.frameId)
  const [altC, localC] = [alternative.contradictions - failsBoth.length, local.contradictions - failsBoth.length]
  const printedOff = (e: ArbitrationEvidence): number => e.printed.filter((q) => !q.agrees).length
  const formDecides = local.form?.verdict === 'CONTRADICTS' && alternative.form?.verdict === 'AGREES' && altC <= localC && printedOff(alternative) <= printedOff(local) && alternative.height?.agrees !== false
  const uncontradicted = altC === 0 && altC < localC && alternative.supports >= local.supports
  const open = contradictionsOf(local, new Set(failsBoth))
  const against = { plan: open.filter((o) => o.about === 'PLAN').length, sideOrHeight: open.filter((o) => o.about === 'SIDE_OR_HEIGHT').length }
  const would = uncontradicted || formDecides
  // 1.6.0: a replacement that loses what no operation lays again needs a statement about the plan, or a corroborated one
  const losesForGood = !!loss && Object.keys(loss.notRelayable).length > 0
  const corroborated = against.plan >= 1 || against.plan + against.sideOrHeight >= CORROBORATION
  const refusedForLoss = would && losesForGood && !corroborated
  // 1.7.0 (stage H7): a body whose outline the printed plan confirms — every printed overall dimension agrees, nothing
  // about the plan stands against it — is not replaced for statements about one side or one height: those are corrected on
  // it (SET_ROOF, SET_PARAMETER, SET_OUTLINE). Replacing it would only lose detail (its openings, terraces, rooms); the
  // statements stay open. (A live run lost three openings, the wing's glazing and a terrace to a shell that agreed on the
  // outline just as well, and the next run of the same page kept them: one elevation's reading was the switch.)
  const planConfirmed = local.printed.length > 0 && local.printed.every((q) => q.agrees) && against.plan === 0 && local.form?.verdict !== 'CONTRADICTS'
  const losesAny = !!loss && (Object.keys(loss.notRelayable).length > 0 || Object.keys(loss.relayable).length > 0)
  const keptForPlan = would && !refusedForLoss && planConfirmed && losesAny
  if (keptForPlan) return { decision: 'LOCAL_STANDS', failsBoth, localC, altC, refusedForLoss: false, keptForPlan: true, against, open }
  if (would && !refusedForLoss) return { decision: 'REPLACED_BY_SOURCE_BODY', route: uncontradicted ? 'UNCONTRADICTED' : 'FORM', failsBoth, localC, altC, refusedForLoss: false, against, open: [] }
  return { decision: 'LOCAL_STANDS', failsBoth, localC, altC, refusedForLoss, against, open }
}

/** "2 storeys, 13 rooms, 1 stair" — the holdings of a loss, in words, for the record. */
export function lossInWords(part: Partial<BodyHoldings>): string {
  const one: Record<HoldingKind, string> = { storeys: 'storey', rooms: 'room', stairs: 'stair', balconies: 'balcony', openings: 'opening', rooflights: 'rooflight', chimneys: 'chimney', terraces: 'terrace' }
  const many: Record<HoldingKind, string> = { storeys: 'storeys', rooms: 'rooms', stairs: 'stairs', balconies: 'balconies', openings: 'openings', rooflights: 'rooflights', chimneys: 'chimneys', terraces: 'terraces' }
  const parts = HOLDING_KINDS.filter((k) => (part[k] ?? 0) > 0).map((k) => `${part[k]} ${part[k] === 1 ? one[k] : many[k]}`)
  return parts.length > 0 ? parts.join(', ') : 'nothing'
}
