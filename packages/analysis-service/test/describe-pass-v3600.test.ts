/**
 * v3.60.0 (stage H4) — the modular description: a step that asks what each element of the model IS, with the same typed
 * answer as a check. Scripted transport (no provider).
 */
import { describe, expect, it } from 'vitest'
import { MODEL_CHECK_SYSTEM, MODEL_DESCRIBE_SYSTEM, checkModel, describedElementsOf, unaccountedOf } from '../src/consult/loop.js'
import type { ElementIndex } from '../src/consult/element-index.js'
import type { ConsultEvent, ConsultantModel, ModelTurn } from '../src/consult/loop.js'
import { CAPABILITIES, DESCRIBE_OPERATIONS, PATCH_OPERATIONS, operationsPrompt } from '../src/consult/correct/registry.js'

const png = new Uint8Array([137, 80, 78, 71])
const answer = (proposedCorrections: unknown[]): ModelTurn => ({
  content: [{ type: 'tool_use', id: 't', name: 'submit_review', input: { status: 'VERIFIED_IN_SCOPE', observations: [{ about: 'FRONT', seen: 'picture 1', certainty: 'CERTAIN' }], requestedEvidence: [], proposedCorrections, checked: ['w1'], notChecked: ['w2'] } }],
  stopReason: 'tool_use',
  usage: { inputTokens: 10, outputTokens: 10 },
}) as unknown as ModelTurn
const scripted = (steps: ModelTurn[]): ConsultantModel & { systems: string[]; sent: unknown[][] } => {
  let i = 0
  const systems: string[] = []
  const sent: unknown[][] = []
  return { id: 'script', model: 'm', maxOutputTokens: 1000, systems, sent, send: async (req: { system: string; messages: unknown[] }) => { systems.push(req.system); sent.push([...req.messages]); const s = steps[i++]; if (!s) throw new Error('exhausted'); return s } } as never
}

describe('v3.60.0 the description step', () => {
  it('offers the describing operations only, generated from the registry, and says the geometry stands', () => {
    for (const op of DESCRIBE_OPERATIONS) {
      expect(PATCH_OPERATIONS).toContain(op)
      expect(MODEL_DESCRIBE_SYSTEM).toContain(CAPABILITIES[op].prompt)
    }
    expect(operationsPrompt(DESCRIBE_OPERATIONS).split('\n')).toHaveLength(DESCRIBE_OPERATIONS.length)
    // nothing that moves, adds or removes geometry is offered here
    for (const op of PATCH_OPERATIONS.filter((o) => !(DESCRIBE_OPERATIONS as readonly string[]).includes(o))) expect(MODEL_DESCRIBE_SYSTEM).not.toContain(CAPABILITIES[op].prompt)
    expect(MODEL_DESCRIBE_SYSTEM).toMatch(/the model's geometry stands/)
    expect(MODEL_DESCRIBE_SYSTEM).toMatch(/ONE per element you found in a source picture/)
    // finishes are the elevation reading's (the sketch channel's): a description that restated two zones of three replaced them
    expect(DESCRIBE_OPERATIONS as readonly string[]).not.toContain('SET_FINISH')
    expect(MODEL_DESCRIBE_SYSTEM).toMatch(/accounted for exactly once, BY ITS ID/)
    expect(MODEL_DESCRIBE_SYSTEM).toMatch(/never guessed/)
    // the check step still forbids describing: the two steps ask different questions
    expect(MODEL_CHECK_SYSTEM).toMatch(/You never describe or rebuild the house/)
  })

  it('DESCRIBE sends the describing prompt and question, records its own event and returns the typed proposals; CHECK is unchanged', async () => {
    const events: ConsultEvent[] = []
    const model = scripted([answer([{ proposalId: 'p1', baseRevision: 'rev1', operation: 'SET_MODULE', targetId: 'w1', proposed: { literal: 'a turn-tilt window', unit: 'unknown' }, patch: { picture: 1, box: { x0: 1, y0: 1, x1: 5, y1: 5 }, module: 'WINDOW_FIXED' }, uncertainty: 'LOW', justification: 'sash lines', evidence: [] }])])
    const out = await checkModel({ mode: 'DESCRIBE', baseRevision: 'rev1', sources: [], views: [{ png, width: 2, height: 2, labels: 'FRONT', name: 'SIDES' }], model, price: { inputPerMTok: 1, outputPerMTok: 1 } as never, record: (e) => events.push(e) })
    expect(model.systems[0]).toBe(MODEL_DESCRIBE_SYSTEM)
    expect(JSON.stringify(model.sent[0])).toMatch(/Describe every element of the index/)
    expect(JSON.stringify(model.sent[0])).not.toMatch(/Check the model against the drawings/)
    expect(events.some((e) => e.kind === 'SENT_MODEL_DESCRIPTION')).toBe(true)
    expect(events.some((e) => e.kind === 'SENT_MODEL_CHECK')).toBe(false)
    expect(out.review?.proposedCorrections.map((q) => [q.operation, q.targetId])).toEqual([['SET_MODULE', 'w1']])
    expect(out.review?.notChecked).toEqual(['w2'])

    const e2: ConsultEvent[] = []
    const check = scripted([answer([])])
    await checkModel({ baseRevision: 'rev1', sources: [], views: [{ png, width: 2, height: 2, labels: 'FRONT', name: 'SIDES' }], model: check, price: { inputPerMTok: 1, outputPerMTok: 1 } as never, record: (e) => e2.push(e) })
    expect(check.systems[0]).toBe(MODEL_CHECK_SYSTEM)
    expect(e2.some((e) => e.kind === 'SENT_MODEL_CHECK')).toBe(true)
  })
})

describe('v3.60.0 a description accounts for every element by id', () => {
  const index = { version: '1.2.0', revision: 'rev1', sha256: 'x', elements: [
    { id: 'w1', type: 'OPENING', kind: 'WINDOW', side: 'FRONT' }, { id: 'w2', type: 'OPENING', kind: 'WINDOW', side: 'LEFT' }, { id: 'idoor', type: 'OPENING', kind: 'DOOR' },
    { id: 'rl', type: 'ROOFLIGHT' }, { id: 't', type: 'TERRACE' }, { id: 'b', type: 'BALCONY' }, { id: 'gf', type: 'GABLE_FRAME' }, { id: 'roof', type: 'ROOF', kind: 'GABLE' }, { id: 'flat', type: 'ROOF', kind: 'FLAT' }, { id: 'wall', type: 'WALL', side: 'FRONT' }, { id: 'ch', type: 'CHIMNEY' },
  ] } as unknown as ElementIndex
  const prop = (targetId: string) => ({ proposalId: `p-${targetId}`, baseRevision: 'rev1', operation: 'SET_MODULE', targetId, proposed: { literal: 'x', unit: 'unknown' }, patch: { picture: 1, box: { x0: 1, y0: 1, x1: 5, y1: 5 }, module: 'WINDOW_FIXED' }, uncertainty: 'LOW', justification: 'seen', evidence: [] })
  const turn = (id: string, proposals: unknown[], checked: string[], notChecked: string[]): ModelTurn => ({ content: [{ type: 'tool_use', id, name: 'submit_review', input: { status: 'VERIFIED_IN_SCOPE', observations: [], requestedEvidence: [], proposedCorrections: proposals, checked, notChecked } }], stopReason: 'tool_use', usage: { inputTokens: 10, outputTokens: 10 } }) as unknown as ModelTurn
  const describe1 = (model: ConsultantModel, events: ConsultEvent[]) => checkModel({ mode: 'DESCRIBE', baseRevision: 'rev1', sources: [], views: [{ png, width: 2, height: 2, labels: 'FRONT', name: 'SIDES' }], elements: index, model, price: { inputPerMTok: 1, outputPerMTok: 1 } as never, record: (e) => events.push(e) })

  it('what is asked about: exterior openings, rooflights, terraces, balconies, gable frames and pitched roofs — not interior doors, walls, stacks or flat roofs', () => {
    expect(describedElementsOf(index)).toEqual(['w1', 'w2', 'rl', 't', 'b', 'gf', 'roof'])
  })
  it('an id is accounted for by a proposal, by checked or by notChecked; words for a group account for nothing', () => {
    const review = { proposedCorrections: [prop('w1')], checked: ['rl'], notChecked: ['t', 'side windows'] } as never
    expect(unaccountedOf(review, describedElementsOf(index))).toEqual(['w2', 'b', 'gf', 'roof'])
  })
  it('a description that leaves elements out is asked once more, with their ids; the second answer stands', async () => {
    const events: ConsultEvent[] = []
    const model = scripted([turn('a', [prop('w1')], [], ['side windows']), turn('b', [prop('w1'), prop('w2')], ['rl', 'roof'], ['t', 'b', 'gf'])])
    const out = await describe1(model, events)
    expect(out.turns).toBe(2)
    expect(events.filter((e) => e.kind === 'REVIEW_REASKED')).toHaveLength(1)
    expect(JSON.stringify(model.sent[1])).toMatch(/NOT RECORDED: 6 element\(s\) of the index are in none of your lists: w2, rl, t, b, gf, roof/)
    expect(out.review?.proposedCorrections.map((q) => q.targetId)).toEqual(['w1', 'w2'])
  })
  it('counter-trials: a complete description is not asked again; an incomplete second answer stands (asked once only); a CHECK is never asked for an accounting', async () => {
    const e1: ConsultEvent[] = []
    const complete = await describe1(scripted([turn('a', [prop('w1'), prop('w2')], ['rl', 'roof'], ['t', 'b', 'gf'])]), e1)
    expect(complete.turns).toBe(1)
    expect(e1.some((e) => e.kind === 'REVIEW_REASKED')).toBe(false)
    const e2: ConsultEvent[] = []
    const twice = await describe1(scripted([turn('a', [], [], []), turn('b', [prop('w1')], [], []), turn('never', [], [], [])]), e2)
    expect(twice.turns).toBe(2)
    expect(twice.review?.proposedCorrections).toHaveLength(1)
    const e3: ConsultEvent[] = []
    const check = await checkModel({ baseRevision: 'rev1', sources: [], views: [{ png, width: 2, height: 2, labels: 'FRONT', name: 'SIDES' }], elements: index, model: scripted([turn('a', [], [], [])]), price: { inputPerMTok: 1, outputPerMTok: 1 } as never, record: (e) => e3.push(e) })
    expect(check.turns).toBe(1)
  })
})
