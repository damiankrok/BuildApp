# Stage L1 — the local analyzer describes the house itself (no API)

The OWNER: no API access any more — develop the LOCAL analyzer from photos and plans; where do we stand; it should look
at the pictures itself and describe them the way the API did; check it and make it work. ADR:
`docs/ADR-L1-LOCAL-DESCRIBER.md`.

- Branch `l1-local-describe` from `0199eb76`; not pushed, not merged. 0 USD: no key, no request, no remote AI, no VLM.
  No house name, coordinate or benchmark answer in `packages/*/src`. No publisher picture or HTML committed (byte caches
  of stages H4–H7 reused from the scratchpad; crops and dumps stay in `scratchpad/stageL1/`). Recorded API answers are
  used only as evaluation targets (`research/source-to-model/l1/compare_*.py`). Shipped scenes and sealed models: 0 bytes
  changed.
- The container restarted once during the stage; work was committed as WIP checkpoints and continued.

## 1. Baseline — where the local analyzer stands (phone path, `runAnalysis` offline, no consultant)

Runner `research/source-to-model/l1/local-run.ts` (exactly `apps/local-analyzer`'s call, the workspace recogniser and
image-role encoder), evaluator `research/source-to-model/l1/evaluate.ts` (LOCAL against the shipped model built as
`scenes.ts` builds it, and against the page's facts). Full table: `l1-eval/baseline.json`, `l1-eval/final-table.md`.
Footprint = area inside the ground storey's exterior walls (same method both sides).

| house | LOCAL | storeys L/S | footprint L/S (page) | ridge L/S (page height) | eaves L/S | roof L / S | dormers L/S | chimneys L/S | rooflights L/S | ext. openings L/S (matched, mean centre err) | int. walls L/S | rooms L/S (page) |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Marcówki | built | 2/2 | 87.7/87.7 (131.2) | 8.06/8.06 (8.27) | 2.32/2.32 | flat + gable 40° / same | 0/0 | 2/2 | 3/3 | 12/12 (12, 0 m) | 20/20 | 13/13 (18) |
| Bakopy | built | 1/1 | 226.3/226.3 (227.9) | 6.39/6.39 (6.60) | 2.89/2.89 | intersecting / same | 0/0 | **0/2** | 0/0 | 19/18 (17, 0.05 m) | 15/15 | 14/14 (16) |
| Lucerna | **FAILED** (outline not established: plan read as 9.6 m² vs 97.9 printed) | – | – | – | – | – / gable + wall dormer | –/1 | –/2 | –/2 | –/18 | – | – |
| Rukola | **FAILED** (lowest storey 58 m² vs 114.5 printed) | – | – | – | – | – / hip + garage + 2 dormers | –/2 | –/4 | –/5 | –/19 | – | – |
| Werbena | built | **2/1** | 89.6/55.0 (115.1) | 7.67/8.18 (8.46) | 3.50/3.01 | flat + hip / massing hip | **0/3** | **1/3** | 3/5 | 16/11 (11, 0.09 m) | 20/12 | 11/0 (17) |
| Jabłonki | built | 1/1 | 94.0/104.7 (104.8) | 8.51/8.65 (8.72) | **4.64/4.03** | gable / massing gable | **0/1** | **0/3** | 1/2 | **8/13** (7, 0.30 m) | 10/8 | 4/0 (15) |
| Klematisy 2 v3 | built | 2/– | 84.4 (90.5) | **no roof** (8.17) | – | **none** | 0 | 0 | 0 | 13 | 14 | 10 (14) |
| Narcyzy 14 B | built | 2/– | 85.3 (91.7) | 8.84 (8.93) | 4.62 | gable 35° | 0 | 2 | 0 | 8 | 16 | 13 (16) |
| Zefiranty 3 | built | 2/– | 126.4 (138.3) | 9.05 (9.43) | 3.87 | hip | 0 | 2 | 4 | 18 | 24 | 11 (17) |

Marcówki's shipped model IS the LOCAL model (sealed v35423, then hand audit and observations): LOCAL equals it except
finishes (3 vs 9). Bakopy's shipped model is LOCAL's body with the API's additions.

### Biggest gaps and the API statements that filled them in the shipped model

(From the shipped models' element ids and the recorded runs of stages H5–H8.)

| # | gap (LOCAL) | houses | what filled it in the shipped model |
|---|---|---|---|
| 1 | no model at all (plan segmentation fails) | Lucerna, Rukola | Lucerna: the API metric read's printed plan dimensions handed to LOCAL, which then built; Rukola: a massing body from the API plan outline + structure read (`ring-mass`, `roof-mass` ids) |
| 2 | wrong body/storeys/eaves (two storeys where one + attic; eaves 0.5–0.6 m high) | Werbena, Jabłonki | body arbitration REPLACED LOCAL by the API-outline massing body (structure read: ONE_WITH_ATTIC, eaves 3.98 / 3.4 printed) |
| 3 | dormers missing (0 of 1–3) | Werbena, Jabłonki, Rukola, Lucerna | structure read CROSS regions → wall dormers (ADD_DORMER origin STRUCTURE; describe ADD_DORMER) |
| 4 | chimneys missing (0–1 of 2–4) | Bakopy, Werbena, Jabłonki, Rukola | the sketch channel's chimneys (`chimney-fix-*`, ADD_CHIMNEY from the API's elevation sketches) |
| 5 | exterior openings missing / off | Jabłonki (8 vs 13, 0.30 m), Werbena, Rukola | the sketch channel's openings (`op-fix-*`, ADD/UPDATE_OPENING from the API's elevation sketches) |
| 6 | pergolas, finishes, roof join | Bakopy (0/2 pergolas, 1/14 finishes), Marcówki (3/9 finishes) | describe ADD_PERGOLA, sketch SET_FINISH zones + palette (`appearance-*` regions), SET_ROOF_JOIN |
| 7 | window panes, garage sections | all | describe SET_MODULE (mullions, sections) — joinery otherwise a display assumption |
| 8 | no roof at all | Klematisy | (not shipped; no API run) |
| 9 | rooflights 3/5, 1/2 | Werbena, Jabłonki | sketch / roof-rows ADD_ROOF_WINDOW |

## 2. The local describer (what was built)

| piece | where | version |
|---|---|---|
| orchestrator: structure record in the structure read's shape + describing proposals (origin `LOCAL`) executed by the correction executor; statements with status, method, frame, byte hash, box; `notStated` by code | `packages/analysis-service/src/describe/local-describer.ts` | 1.0.0 |
| pane division (glass/frame colours, glass extent, frame-cover and ridge channels, ≤ 2 bars, panes ≥ 21 %), garage sections (door height / groove spacing) | `describe/window-panes.ts` | 1.0.0 |
| dormer band reader (roof band of a slope-facing elevation; named only, `TRACE_UNCERTAIN`) | `describe/dormers.ts` | 1.0.0 |
| executor 1.18.0: BALCONY_DOOR with > 1 pane on a door → window unit | `consult/correct/execute.ts` | 1.18.0 |
| phone path: `runAnalysis({ localDescribe: 'ON' })` before the delivery rules, `run.localDescribe` record; `apps/local-analyzer` sets it | `run.ts`, `apps/local-analyzer/src/local.ts` | |
| research: phone-path runner with input dump, fast harness, evaluator, comparisons with recorded API answers | `research/source-to-model/l1/` | |

What the structure record states per roof: id, MAIN/PART/DORMER, kind, what it covers, ridge direction, pitch, eaves,
ridge (each with status: SOURCE_EXACT where a printed level mark agrees within 3 cm), and JOINED / ABUTS / SEPARATE to
each other roof; parts (garage where a garage door stands under the roof, else wing), balconies/terraces/dormers by
side, counts. It is the model's reading restated — on the phone a record; the model already holds it.

Not done (named): the H8 plan-read contract from local readers (walls/partitions/doors from plan ink + OCR chains) —
the plan skeleton and the solver already build LOCAL's interior, and no new local plan reader was added; SET_TERRACE,
SET_LINING, ADD_PERGOLA, ADD_SLAT_SCREEN, ADD_GABLE_FRAME, SET_ROOF_JOIN, SET_ROOF_MODULE (the only roof module is the
delivery default) — no local reader states them.

## 3. Iterations (log)

Evaluation against the recorded API describe answers (by opening place: side, centre ≤ 1.0 m, bottom ≤ 0.8 m) on the
four houses where LOCAL builds and an API run described them; dormers by side; harness on dumped inputs, then full runs.

| it. | change | panes/sections stated vs API (agree / disagree) | other |
|---|---|---|---|
| 0 | first reader (frame = ring colour) | Marcówki: 5 stated; rear glazing read as 1 pane (API 2), garage 3 sections (API 4); Bakopy 0 (views without heights) | — |
| 1 | boxes from the solver's drawn rectangles; glass/frame colours; glass extent; ridge channel | Marcówki 2/1, Bakopy 1/1, Werbena 1/2 | — |
| 2 | sections = height / groove spacing; glazed door leaves read | sections 4 = API; but the Marcówki glazed entrance door read as 3 panes (API: entrance door with strip) and the Bakopy terrace door as 1 pane → **door reading rejected** | dormer reader: wall colour from the facade middle, then "neither roof nor sky": Bakopy **false dormer** (a wing's gable), Jabłonki's wide dormer **missed** → **dormers demoted to TRACE_UNCERTAIN, not built** |
| 3 | precision: ≤ 2 bars, every pane ≥ 21 % of the width (validated on 3 houses; it withdrew 4 statements, 3 of them disagreeing with the API) | **5 / 0** (Marcówki 3/0 incl. sections, Bakopy 1/0, Werbena 1/0); Jabłonki 2 stated, not comparable (API stated no panes) | structure: loose roof planes grouped (pre-rules model), hip only with triangular ends |

A rule tuned on these houses is a risk (the 21 % threshold rests on 4 disagreements from 3 houses); it only withdraws
statements, never adds one.

## 4. After (final code, full phone-path runs `final`, models reproduced byte for byte by a second run `d3`)

### Describing statements per house

| house | stated (executed, committed) | agree with API | model changed | main reasons not stated |
|---|---|---|---|---|
| Marcówki | 4 (4) — 2 × two panes, 1 one-pane balcony door, garage 4 sections | 3/3 comparable | yes (a4f46fa6 vs 5d12da77) | 3 door leaves, 3 shaped heads, 1 grille |
| Bakopy | 1 (1) — two panes at 0.738 (API 0.74) + 1 dormer named only | 1/1 | yes (bf7a6b3b vs 6cec7faf) | 12 openings on views without heights and no drawn rectangle, 3 narrow panes |
| Werbena | 2 (2) | 1/1 (+1 not comparable) | yes (700cc882 vs 6de37f3b) | 8 on the front (no view registered), 5 without heights |
| Jabłonki | 2 (2) | not comparable | no (the delivery rule already assigned the same modules) | 3 without heights, 2 no view |
| Narcyzy | 1 (1) | – | no | 5 without heights |
| Klematisy, Zefiranty | 0 | – | no | no view / without heights / low contrast |

Before → after against the shipped models ("modules agree": matched openings whose module type and sash count are the
shipped one's): Marcówki 7 → 9, Bakopy 12 → 11 (the window the API called WINDOW_FIXED with a bar at 0.74 is now a
two-pane SLIDING_HS display assumption — the bar agrees, the family is an assumption), Werbena 9 → 9, Jabłonki 3 → 3.
Geometry, storeys, roofs, openings' places, chimneys, dormers: unchanged on every house (the describer changes modules
only).

### Structure record against the recorded API structure read (11 properties)

| house | agree | disagree |
|---|---|---|
| Marcówki | 9/11 | chimneys 2 (API 1); the front recess floor as a terrace |
| Bakopy | 7/11 | main roof OTHER (intersecting; API GABLE + wing), the wing part, chimneys 0 (API 2), terraces' sides |
| Werbena | 8/11 | chimneys 1 (3), roof windows 3 (4), balconies |
| Jabłonki | 6/11 | storeys ONE (API ONE_WITH_ATTIC: LOCAL built one 8.4 m level), eaves 5.0 (3.4 printed), chimneys, roof windows, terrace |

Every disagreement is LOCAL's model, which the record restates; no reading of the record changes the model.

## 5. Gaps that remain and why

1. **LOCAL fails on 2 of the 6 shipped houses** (Lucerna, Rukola): plan segmentation/outline — the solver's work, not a
   describer's; the API rescued them with a plan read / outline read. A local outline from the plan skeleton feeding the
   massing path is the next lever (not attempted in this budget).
2. **Bodies, storeys, eaves** wrong on Werbena and Jabłonki: same cause; the describer cannot fix geometry.
3. **Most openings are not described**: 64 of 94 exterior openings on the seven built houses sit on views without
   heights and with no drawn rectangle, or on sides with no registered view; door leaves and shaped heads are not read.
4. **Dormers**: the band reader is not reliable (1 false, 1 missed) → named only. Needs the true eaves row (from the
   picture, not the model) and a test of the front reaching the ground (wing) versus stopping on the slope (dormer).
5. **Chimneys, pergolas, finishes, terraces' surfaces, gable frames**: no local reader in this stage.
6. The analyzer API's own deterministic path does not run the describer (phone ≠ API on the same link by design now).

**Ship?** No house improved enough to ship: the describer changed modules on three houses (panes, sections) and no
geometry; the shipped houses are API-assisted and better. No new sealed model was made.

## 6. Checks

- `npx tsc --noEmit -p tsconfig.json`: clean (`npx tsc -b` has no build references at the root; the root config is the
  typecheck).
- `vitest run packages/analysis-service`: 78 files, 1007 tests (989 passed, 17 skipped); 1 failed before the test change below
  (`h6-features`: "two sashes on a door stay refused" — replaced by the invariant "a door leaf never carries two sashes;
  the door becomes a window unit", ADR-L1-6), then that file and the L1 file: 30/30 passed.
- `vitest run apps/local-analyzer tests/architecture/local-analyzer.test.ts`: 86 passed, 7 skipped (Node 18 / device),
  1 failed: `program.test` Larchfield's scene against the analyzer API's served capture
  (`apps/android/app/src/test/resources/analyzer-contract-current/scene.json`). The test now compares the run WITHOUT the
  describer to the capture, and that still differs: the describer-off path is unchanged code, so this mismatch predates
  L1 (most likely the v3.64.2 joinery rule changing every scene after the capture). Recorded by identity; the capture is
  an Android test resource and was not regenerated here.
- New tests: `packages/analysis-service/test/l1-local-describer.test.ts` (12: readers on controlled pictures incl.
  refusals, executor 1.18.0, describer without views); `apps/local-analyzer/test/local.test.ts` (the phone run carries
  the record; without the option the run is the old one).
- Deterministic replay: the seven built houses' delivered models from `d3` and `final` are byte-identical
  (`SP=<scratch> DESCRIBE=ON research/source-to-model/l1/run-all.sh final`, then `evaluate.ts`, `compare_describe.py`,
  `compare_structure.py`; outputs in `stage-reports/artifacts/v3650/l1-eval/`).
- Android: not built, not run (coordinator). The phone path is covered by host tests only; on-device NOT_VERIFIED.
