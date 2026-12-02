# v3.58.0 stage H, second run: Marcówki through the analyzer with the live API, after the patch-delivery fix

One run of the house runner (`research/source-to-model/v35419/run.ts`) on the v3.58.0 tree, in the same transport configuration as the first run (`stage-reports/artifacts/v3555/STAGE_H.md`): the metric read and the outline by Opus, the sketches and the review by Sonnet, strict tools, a 5-minute prompt cache, 2 geometry rounds.

The facts of the run:
- **Page:** the same public project page; its 20 drawings came from the byte cache of the first run (outside the repository).
- **Spend:** 0.813702 USD over 15 requests. The ledger outside the repository stands at 1.567694 USD of an 8 USD ceiling (both runs).
- **Duration:** 1187 s.
- **Key:** from the OWNER, read into the process environment only.

## What the fix changed

- **Kept corrections are delivered.** The first run ended "sketch channel NONE_KEPT: the kept patches could not be delivered through the run (the base did not rebuild byte for byte)". This run ends "sketch channel APPLIED: 23 of 42 sketch proposal(s) kept, each against the original elevation", over three revisions. Six correction stages report `delivered: true` (the interior from the plan, the sketches' openings, roof windows and chimney, ten finishes, one plan opening).
- 62 proposals, 43 committed (20 of them the same proposals laid again on the rebuilt base).

## What the run delivered — and why it is worse than the showcase

- **The body was replaced.** The arbitration between the offline analyzer's body (LOCAL) and the body built from the plan outline and the elevations decided `REPLACED_BY_SOURCE_BODY`: the sources contradicted LOCAL once (the left elevation does not register on it: eaves 38 px off) and the other body not at all. In the first run each body was contradicted twice and LOCAL stood. The difference is the remote reading of the same pictures, not the code.
- **What was lost with LOCAL.** LOCAL holds 2 storeys, 13 rooms, 22 openings, 2 balconies, a stair and 2 chimneys. The delivered model holds 1 storey, 14 openings, 3 rooflights, 1 chimney, 5 finish regions, no balcony, no room. The arbitration says so itself: "LOCAL's interior is not carried over (NOT_CHECKED)".
- **Quality:** UNSUPPORTED_OPERATION, review completed. Three differences have no operation that could correct them:
  - KEY — the front gable lacks the timber cladding, the large triangular glazing and the balcony; the recess is missing;
  - MAJOR — the rear gable lacks the glazed triangle and the balcony; the rear terrace and its slab roof are missing;
  - MINOR — the finishes: the reviewer sees the model uniformly grey against white render, dark walls and timber.
- A check render of the delivered scene is a plain gabled box with a glazed corner, three windows and two rooflights on the side seen. It is not the house the showcase shows.

## What this means

1. The delivery defect named in the first run is fixed and measured: corrections reach the delivered model.
2. **Pasting the link does not give the showcase, with or without the API.** The showcase is the offline analyzer's model through a hand audit (v35422/v35423), the general rules and traced observations. Two things stand between the link and it:
   - the body arbitration counts contradictions only; it does not weigh what a replacement loses (a storey, the balconies, eight openings, every room). One run in two replaced the richer body;
   - no operation states a gable's recess, a balcony or a triangular glazing on a body built from the outline (the KEY and MAJOR defects above are UNSUPPORTED).
3. The run is not reproducible from the code alone: the same pictures were read differently twice.

The run's model, scene and exchanges stay in the scratchpad. Pictures are never committed.
