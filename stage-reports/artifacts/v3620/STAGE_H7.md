# Stage H7 — difficult roofs through the API: two iterations, four houses

The OWNER: *"zrób jeszcze dwie iteracje generowania domów z różnymi trudnymi dachami, aby API dobrze opisywało, a
analizator odpowiednio dopasowywał — pewnie jakieś jaskółki lub różne poziomy"*. ADR:
`docs/ADR-H7-DIFFICULT-ROOFS-THROUGH-THE-API.md`; contract `docs/ANALYZER_CONTRACT.md` §4.1.2.

- Branch `h7-roofs` (from `claude/new-session-3kzcgh` at `1bf964ab`), not pushed. No hand edits of any house; every
  change is a general rule with a regression test. No house name, coordinate or benchmark answer in runtime code. No
  publisher picture committed (they stay in `scratchpad/stageH7/pick/src-*`). The key was read into each run's
  environment only.
- Sealed models and `scenes.ts` untouched.

## 1. Houses (public ARCHON pages)

Chosen from ~220 traditional / hip / attic listings by the page text ("jaskółka", "lukarna", "czterospadowy") and the
renders and elevations; none is in the v35421 set, Marcówki or Bakopy.

| iteration | house | URL | roof | why |
|---|---|---|---|---|
| 1 | Dom w lucernie (ver. 3) | archon.pl/projekty-domow/projekt-dom-w-lucernie-ver-3-m176211e82a669 | 42° gable; a gable **wall dormer ("jaskółka")** over the entrance bay, front flush with the facade; 2 rooflights | the classic jaskółka on a simple roof: isolates the dormer |
| 1 | Dom w rukoli 4 | archon.pl/projekty-domow/projekt-dom-w-rukoli-4-m52d7f2491c6af | 40° **hip** with hips and valleys; a **lower hipped garage roof** (another level, valley); **two wall dormers** (front, left); rooflights | hip + different levels + dormers on hips |
| 2 | Dom w werbenach 4 | archon.pl/projekty-domow/projekt-dom-w-werbenach-4-m47fe17e58215b | 42° **hip**; **three wall dormers** with balconies (front, rear, right); a **lower hipped garage** on the left; small rooflights | tests whether iteration 1's hip/dormer fixes generalise (other sides, three dormers) |
| 2 | Dom w jabłonkach 24 (G) | archon.pl/projekty-domow/projekt-dom-w-jablonkach-24-g-m53e28ec04b3e0 | 40° gable; a **wide modern cross gable / wall dormer** (≈ 41 % of the front) with a raked glazing; 2 rooflights | tests the wall-dormer bound and the gable-roof fixes on a modern house |

## 2. The analyzer alone (LOCAL, 0 USD)

The runner reads the byte cache offline; `research/source-to-model/v35419/acquire.ts` (new, research only) fills it.

| house | LOCAL |
|---|---|
| lucernie | FAILED `BOUNDARY_RESOLUTION_INCONCLUSIVE` (weak scale) — the metric read later rescues it (LOCAL built in the live run) |
| rukoli | FAILED `PLAN_LAYOUT_REJECTED` — only a body built from a read is possible |
| werbenach | COMPLETED, 2 masses; replaced by the source body in the live run (arbitration, see §6) |
| jabłonkach | COMPLETED, 1 mass; replaced by the source body in the live run |

## 3. Iteration 1 — roof differences and their causes (base code `1bf964ab`)

Composites: `scratchpad/stageH7/<house>/compare/run1.jpg` (source elevations and renders against the model from the
same viewpoints, check renderer).

| # | house | roof difference | what the API said (information trace) | cause | fix |
|---|---|---|---|---|---|
| 1 | lucernie | the wall dormer over the entrance is missing | structure read: R2 CROSS on FRONT, 0.37–0.63, eaves 4.6, VALLEY with R1; review: ROOF_FEATURE **CROSS_GABLE**, flush, glazed; description: nothing (no question, no operation) | QUESTION (describe never asked; check prompt sent a narrow front gable to CROSS_GABLE) + ANALYZER (CROSS_GABLE "no consumer"; the read's CROSS region consumed by nobody on a LOCAL model) + NO_OPERATION (no dormer operation in the description, none on a massing body) | H7-1, H7-3, H7-4 |
| 2 | lucernie | second rear rooflight missing | review: ADD_ROOF_WINDOW → `VIEW_WITHOUT_HEIGHTS` (the elevation's ground missed the terrain datum) | ANALYZER (a roof element needed the ground datum) | H7-2 (roof rows) |
| 3 | lucernie | ridge 7.80 / eaves vs printed 8.18 / 3.08, pitch 42° vs 45° | SET_ROOF IMPOSSIBLE_EAVES; review defects with no proposal | ANALYZER (SET_ROOF gate vs upper level) | not done |
| 4 | lucernie | no eaves/verge overhang | SET_ROOF_OVERHANG `WALLS_NOT_THE_SIDE` | ANALYZER (registration of the drawn walls) | not done |
| 5 | lucernie | third chimney (front slope) missing; decorative gable trusses | observation only | QUESTION / NO_OPERATION | not done |
| 6 | rukoli | **no model at all**: the hipped massing body was rolled back | — | NO_GEOMETRY/ANALYZER: closure audit's false GAP between end walls and the hip's side planes (a side plane touches an end wall only at its corner) | H7-7 |
| 7 | rukoli (0 USD replay after #6) | both wall dormers missing (front, left) | structure read: R3 CROSS FRONT 0.32–0.62 and R4 CROSS LEFT, eaves 5.0 > main 2.98 | ANALYZER: massing builds a CROSS region as a cross gable with the MAIN eaves; nothing builds a wall dormer on a massing body | H7-1, H7-3 (massing: ADD_DORMER by the read's shares) |
| 8 | rukoli | the lower hipped garage roof is merged into one hip over the whole outline | structure read: PART GARAGE RIGHT, HIP, eaves 2.9 / ridge 6.0, VALLEY; describe ROOF FORM observation says it; review BUILD_MASSING → `NO_OUTLINE` | ANALYZER (massing took one rectangle; BUILD_MASSING lacks the outline at check time) | not done |
| 9 | all | the roof form the model holds was invisible to the reader (index: roof id + pitch only) | — | QUESTION | H7-5 |

## 4. The fixes (registry/executor 1.16.0, describe prompt 1.6.0, consultant prompt 0.10.0, index 1.3.0, arbitration 1.7.0)

1. **ADD_DORMER** on any model, one insert of the one roof (legacy gable restated as its planes; createDormer; host
   ROOF holds it); in the description and the checks; ROOF_FEATURE on a massing body goes to it.
2. **Roof rows** (`eavesY`, `ridgeLineY`) place ADD_DORMER / ADD_ROOF_WINDOW where an elevation has no height datum
   (rise-ratio gate 1.33).
3. **Narrow cross gable = wall dormer**: reviewer's CROSS_GABLE ≤ 60 % with eaves on the roof is a GABLE_DORMER FLUSH;
   the structure read's CROSS regions of that size are built as wall dormers — on LOCAL by the drawings' rebuild, on a
   massing body through ADD_DORMER by the read's shares (and massing no longer builds them as main-eaves cross gables).
4. **Describe prompt 1.6.0** step b3: the roof part by part, every dormer, one `ROOF FORM` observation.
5. **Element index 1.3.0**: roof heights, planes' falls and creases, ROOF assemblies with hips/valleys/dormers, dormers.
6. **One roof**: dormer planes answer with the roof's id; the module lays them and lines their valleys; the dormer's
   local roof gets no module of its own; hip cappings; viewer: a dormer's walls/window go with the roof.
7. **Closure**: a wall meets only planes over a stretch of it; dormer walls are not a party face.
8. **Arbitration 1.7.0** (coordinator's Bakopy finding): LOCAL confirmed by every printed dimension is not replaced for
   side/height statements when the replacement loses detail.
9. Found and fixed during iteration 2 (generalising iteration-1 rules): a stack may rise through a dormer's own roof
   (never its front/cheeks); a dormer's eaves read up to 0.6 m too low to clear the slope at its front are lifted
   (named); a reviewer's dormer placed from a picture replaces one the structure read placed by estimate; the
   information trace counts every describing operation (its list had stayed at four).

Tests: `packages/analysis-service/test/h7-roofs.test.ts` (21), `body-arbitration-v3590.test.ts` (1.7.0 block; three
1.6.0 cases now state `printed: []`, the condition under which 1.6.0 still decides), `consult-v3543.test.ts` (narrow
CROSS_GABLE now bound; a wide one still has no consumer); Android `DormerRoofTest` (one roof object, cover over 4
planes, "Bez dachu" takes the dormer) on a synthetic fixture `architecture/h7-dormer-one-roof.scene.json`.

## 5. Iteration 2 — did iteration 1's fixes hold?

| house | fix | held? |
|---|---|---|
| werbenach (live, `6d5fb1f9`) | describe asks for dormers | **yes**: 3 ADD_DORMER stated (front, rear, right) + ROOF FORM observation |
| werbenach | structure-read wall dormers on a massing body | **no** live: all three `LAYOUT_REFUSED` (read eaves 4.5 too low for the built slope at the front) → fix #9 (eave lift); 0 USD replay: **3 dormers built** |
| werbenach | describe's ADD_DORMER | refused: source gate on the front (z 0.61), a fused chimney in the rear cut (→ fix #9 stack rule), the right one 66 % of a hip end's eaves (bound holds) |
| werbenach | lower garage roof | **yes** (2 bodies, lower hipped garage) — massing, not an H7 change |
| jabłonkach (live, `f72b5b09`) | structure-read wall dormer on a massing body | **yes**: R2 (41 %, eaves 4.2 > 3.4) built live |
| jabłonkach | its glazing | missing (the read says nothing of the front; the description listed the dormer as present and has no operation to restate a dormer) |
| lucernie run2 (hybrid, `99abb6a5`) | structure-read wall dormer (LOCAL) | **yes** live, but small/high/unglazed (read eaves 4.6 estimated); roof-rows rooflight **applied** live (z 6.48); the review's ROOF_FEATURE was ALREADY_PRESENT → fix #9 (replace); 0 USD replay: the reviewer's glazed dormer replaces it |
| rukoli run2 (hybrid) | describe ADD_DORMER, ROOF FORM | stated; refused by a sketch-fused chimney in the cut → fix #9; 0 USD replay: **both wall dormers built** |

Iteration-2 roof differences still open: wall dormers without their glazing on massing bodies (#10, NO_OPERATION: no
operation restates a present dormer's front), the front dormer's gate on a FLUSH wall dormer (#11, ANALYZER: the roof
band gate measures a box that is mostly facade), werbenach's right porch wing and columns (#12), jabłonkach's raked
glazing in the dormer (#10), the garage at another level on rukoli (#8), swept eaves / decorative trusses.

## 6. Runs and cost (ledger `scratchpad/stageH7/ledger-h7.json`, opening 0, ceiling 8.0)

| run | code | what | USD | body arbitration | result |
|---|---|---|---|---|---|
| lucernie run1 | 1bf964ab | full live | 1.0272 | LOCAL stands | gable, no dormer, 1 of 2 rooflights |
| rukoli run1 | 1bf964ab | full live | 0.4297 | — (LOCAL failed) | **wasted for the roof question**: massing rolled back (false GAP), nothing described; its recorded metric/sketch/outline turns were reused by run2 |
| rukoli run2 | 99abb6a5 | metric/sketch/outline replayed, describe + looks live | 0.5907 | — | one hip, 3 rooflights, dormers refused by a chimney |
| lucernie run2 | 99abb6a5 | as above | 0.9291 | LOCAL stands | wall dormer from the read, second rooflight |
| werbenach run1 | 6d5fb1f9 | full live | 1.6007 | REPLACED (1 plan + 3 side statements) | 2 bodies, dormers refused |
| jabłonkach run1 | f72b5b09 | full live | 1.6926 | REPLACED (2 plan statements) | wall dormer built |
| **total** | | | **6.2700** | | no open reservation |

0 USD replays (recorded answers, current code): rukoli replay1–3, lucernie replay1/3, werbenach replay2.

## 7. Deliverables (`scratchpad/stageH7/<house>/deliverable/`)

Each: `delivered-model.json`, `delivered-scene.json`, `SHA256SUMS`, `renders/` (9 views), `composites/`,
`run-record/delivered` and `run-record/live` (command, log, corrections, events, fates, quality, result, body
arbitration, massing, information trace).

| house | delivered | model sha256 | scene sha256 |
|---|---|---|---|
| lucernie | replay3: run2's recorded answers through the final rules (0 USD) | f64f26fd… | 4eb2b7db… |
| rukoli | replay3: run1 metric/sketch/outline + run2 checks through the final rules | ad84d53d… | c03f305e… |
| werbenach | replay2: run1's recorded answers through the final rules (describe answers STALE after the structure dormers) | 4cb8f436… | 51de0365… |
| jabłonkach | run1 live, unedited | 59c93737… | e5278ffe… |

A replay-delivered model is the recorded API answers through the final code, not a live run on it (as stage R did).

## 8. Marcówki and Bakopy not worse — bytes

Stage R's audit over the 131 sealed models with the final code (`.cache/h7/audit.ts`, scratch): **assets changed 0**,
invalid 0, compile worse 0, closure worse 0; joins as stage R (bakopy-v35414 joined, osika grouped). Closure of the raw
sealed models against base code: identical except three Marcówki H scenes (marcowki-h-v35410, -v35411, -v35412) which lose one false
GAP (a nib wall meeting a plane only at its end) — no finding added anywhere. No sealed model has a dormer, so the dormer
compile changes reach none.

## 9. Checks

`npx tsc --noEmit -p tsconfig.json` clean. `vitest run packages/analysis-service packages/geometry packages/model
packages/mobile-scene packages/commands`: 137 files, 1411 tests passed. Android `:app:testDebugUnitTest`: passes (full suite,
after the last change).

## 10. Not done

- A lower roof at another level that the outline does not split (rukoli's garage); BUILD_MASSING at check time has no
  outline.
- Restating a present dormer (its glazing, its eaves) — wall dormers from the read stay unglazed; the source gate on a
  FLUSH wall dormer's box.
- Cross gables wider than a dormer on a LOCAL model; curved/eyebrow dormer roofs; swept eaves; decorative gable trusses.
- Roof overhang / ridge height corrections refused on lucernie (SET_ROOF, SET_ROOF_OVERHANG gates).
- No live run on the very final commit; iteration-2 fixes (stack rule, eave lift, replace) are shown by 0 USD replays.
- Android on-device NOT_VERIFIED. The worktree needed `node_modules/@buildapp` links to its own packages (the root
  links point at the main checkout — earlier worktree runs may have mixed code) and the ONNX models linked in.
