# Stage H8 — the numeric plan read, modular walls, roofs part by part, the API trust policy

The OWNER: the API should give dimensions, proportions and numbers — read the plans (walls, partitions, doors) at a
higher effort — and the analyzer must take all of it and place modular elements; a door put on a wall breaks the wall.
Added during the stage (the OWNER's decisions, they take precedence): **A** every roof as its own item, separate roofs
at separate levels buildable; **B** API dimensions trusted by default, verified by closing the house (≤ 5 %), snapped,
checked against the picture's proportions; old witnesses kept as signals. ADR `docs/ADR-H8-NUMERIC-PLAN-READ-AND-MODULAR-WALLS.md`,
contract `docs/ANALYZER_CONTRACT.md` §3.2.

- Branch `h8-plan-read` from `16670b75`; not pushed, not merged. No house name, coordinate or benchmark answer in
  `packages/*/src`. No publisher picture or HTML committed (evidence in `scratchpad/stageH8/`). Sealed models and shipped
  scenes: 0 bytes changed.

## 1. What was built

| piece | where | version |
|---|---|---|
| numeric plan read: frame anchored to printed overall dimensions, chains, outline, walls by centre line + thickness, openings in their wall (offset, width, callout, swing), stairs, rooms, every roof (footprint, kind, ridge, eaves/ridge/pitch, JOINED/ABUTS/SEPARATE), rough pixel places + the reader's own proportion checks; every number `{v, PRINTED/DERIVED/MEASURED/ESTIMATED/UNKNOWN, from}`; no union types | `consult/plan-read.ts` | `buildapp.plan-read` 1.1.0, `plan-read/2` |
| self-contradiction refusals by name (FRAME_UNKNOWN, OUTLINE_NOT_THE_FRAME, WALL_NOT_MEETING, OPENING_BEYOND_WALL, OPENING_OVERLAP, ROOM_AREA_MISMATCH, ROOF_HEIGHTS, …); DERIVED not on a chain → ESTIMATED | `parsePlanRead` | |
| trust policy B: closure (orthogonal ≤ 3°, one line ≤ 3 cm, outer faces on the frame with ≤ 5 % misclosure distributed proportionally, partition ends snapped ≤ 0.25 m), every adjustment recorded; proportion check (12 % → downgraded, 25 % → refused); CLOSURE_DISPUTED beyond 5 % | `closeWalls`, `proportionCheck` | |
| reconciliation on the analyzer's anchor (sheet axes from the body's registration, read box on the storey's walled box: AGREED ≤ max(0.12 m, 1.2 %), stretched ≤ 5 %, else DISPUTED); signals per wall/door/room/roof: plan skeleton, model partition/opening/exterior wall, sheet ink, ink gap, page room table, model roofs | `consult/plan-reconcile.ts` | 1.1.0 |
| modular walls: ADD_WALL (snap T / CORNER / BUTT / stop at face, height from the storey), UPDATE_WALL, REMOVE_WALL, ADD_DOOR (by centre point; door/passage/window; leaf frame sized to the wall) | `correct/walls.ts`, executor dispatch, `PLAN_WALL_CAPABILITIES` | walls 1.0.0, registry/executor 1.17.0 |
| a lower roof the outline does not split: a read roof over an end strip that ABUTS/SEPARATE (lower eaves) splits the rectangle, roofs never joined; a body no elevation reads takes the read's numbers | `massing.ts` (`roofParts`), `roofPartsOf` | massing 1.14.0 |
| wiring (off by default, own transport), runner `--plan-read-live/--plan-read-replay` (by picture sha256), probe, fast harness, evaluator | `consult-analysis.ts`, `v35419/run.ts`, `research/source-to-model/h8/` | |

Tests: `test/h8-plan-read.test.ts` (21), `test/h8-roof-parts.test.ts` (4). The door test: the compiled wall is closed and
its volume is exactly (L·H − w·h)·t; left piece + door + right piece = L; no compile error.

## 2. Live requests (ledger `scratchpad/stageH8/ledger.json`, opening 0, ceiling 4.50)

| request | house | out tokens | USD | use |
|---|---|---|---|---|
| schema probe (strict refused: 39 union params, then grammar too large → non-strict) | — | 4 | 0.0132 | contract fixed (no unions) |
| plan-read/1 ground | Marcówki | 18 740 | 0.4088 | probe |
| plan-read/1 attic | Marcówki | 15 509 | 0.3441 | evaluation (replayed in final) |
| plan-read/1 ground | Bakopy | 27 870 | 0.5914 | evaluation (replayed in final) |
| plan-read/2 ground (+4 elevations, section) | rukoli 4 | 25 179 | 0.5647 | evaluation |
| plan-read/2 ground (+4 elevations, section) | Marcówki | 20 343 | 0.4725 | evaluation |
| plan-read/2 ground | Bakopy | 32 000 (max) | 0.7005 | **TRUNCATED at max_tokens — not read** |
| **total** | | | **3.0952** | 7 billed requests; no open reservation |

Effort `high`, max output 32 000. All model changes below are 0 USD replays of these answers on the final code.

## 3. Per house (final replays, recorded answers, code `h8-plan-read`)

Before = the same recorded runs replayed without the plan read (`stageH8/<house>/base`); after = with it (`/final`).
Evaluator output: `stage-reports/artifacts/v3640/h8-eval/<house>.json`.

**Marcówki** (reference: the shipped showcase `marcowki-c-v35501`, whose interior the base model holds id for id)
- ground: frame AGREED (read 12.05 × 12.60 m = model); exterior runs 6/6 on the model's walls, 1–4 cm across.
- partitions: 10 read, 9 of the showcase's 11 matched, across error 0–12 cm (mean 3.2); not read: two short stair
  walls (x-1, z-10); the party wall read as a partition is matched to the model's exterior wall (not built).
- interior doors: 5 read, 4 within 60 cm of the showcase's (errors 1, 5, 25, 25 cm). Exterior openings: 8 of 9 matched,
  centre 4–24 cm, widths 0 cm off (callouts read exactly).
- rooms vs the page's table: 7 of 9 AGREED (polygon within 8 %); kitchen 12.85 vs 9.63 and pantry 3.25 vs 1.44 DISPUTED.
- roofs: main GABLE eaves 4.67 PRINTED / ridge 7.95 PRINTED (model 4.64 / 7.95), garage FLAT ABUTS_WALL 3.2 MEASURED —
  both AGREED with the model's roofs.
- attic: no overall dimension printed; frame MEASURED 8.2 × 14.9 m against the storey's 7.9 × 12.6 → CLOSURE/FRAME
  DISPUTED, nothing placed.
- delivered model: **byte-identical** (model 915250239c4a…, scene c7c5cffecc94…): every partition and door is already
  held → no regression.

**Bakopy** (`bakopy-g2e-v3620` house; reference: the base model's skeleton interior, and the plan picture by overlay)
- the plan-read/2 request was truncated; the plan-read/1 answer is used (no roofs, no pixel places → no proportion check).
- frame AGREED (read 15.00 × 21.25, model 14.93 × 21.40 within 0.26 m); exterior 7 of 8 runs on the model's (0–25 cm).
- partitions: 18 read, 16 of the model's 21 pieces matched, mean 2.6 cm across (the 5 not matched are pieces the
  skeleton split at crossings); 2 read partitions the model lacks.
- rooms: 16 of 16 AGREED with the page's table (polygons 1–5 % larger, pantry 9 % smaller).
- closure: CLOSED, 0 adjustments; 10 DERIVED positions downgraded (no chain reproduces them); 1 opening refused (beyond
  its wall).
- delivered: **+1 partition, +1 door** (`pr-ground-P17`, 3.48 m, with `prd-ground-O24`): the pantry's wall and door
  (room 3), which the skeleton missed — on the plan's ink in the overlay (`stageH8/bakopy/overlay/final-plan-overlay.png`);
  2 more doors refused (OPENING_BEYOND_WALL on a 0.88 m model wall). Model c4f2bd2de18e…, scene b669c3dde0d9….
  Quality state unchanged (BUDGET_OR_ROUND_LIMIT, the two new elements listed as applied, not reviewed).

**Dom w rukoli 4** (H7 delivery inputs; the house with the lower garage roof)
- plan-read/2: frame 10.62 × 14.00 PRINTED, 19 walls (7 partitions), 17 openings, 3 roofs: main HIP (eaves 3.2, ridge
  9.0 MEASURED), garage HIP JOINED_VALLEY with it (eaves 3.1, ridge 5.9), a flat part ABUTS_WALL; closure CLOSED,
  2 small adjustments (openings carried); proportions 40 px/m, 0 off; the reader flagged 1 of its 7 own checks.
- the read's frame matches the traced outline (10.65 × 13.88) but not the built body (9.70 × 10.53: the massing body
  leaves out the garage) → DISPUTED, nothing placed; delivered model unchanged (ad84d53d…).
- the roof split (A) did not apply: the read states the garage roof JOINED by a valley at the same eaves, and the garage
  is not an end strip of the one rectangle — the house's gap is the massing body itself.

## 4. Trust policy B — what it changed against the old witness gate (same answers)

| house | dimensions taken (API_STATED) | adjusted within 5 % | disputed | built under the old gate | built under B |
|---|---|---|---|---|---|
| Marcówki ground | all (frame exact) | 0 | 0 | nothing (model holds all) | nothing |
| Marcówki attic | — | — | whole read (frame 18 % off) | nothing | nothing |
| Bakopy | all walls; 10 DERIVED read as ESTIMATED | 0 | 1 opening | P17 (ink-witnessed) | P17 + its door |
| rukoli 4 | all | 2 opening offsets | placement (body 3.5 m short of the read) | nothing | nothing |

On these three houses B changed no delivered geometry beyond Bakopy's door; its effect is that a partition the sheet's
ink does not show is now taken (none occurred), and that a read which does not close is refused as a whole. The metric
consultant's resolver keeps its witness gate (not changed in this stage: it moves LOCAL's rebuild on every house).

## 5. Checks

- `npx tsc --noEmit -p tsconfig.json`: clean.
- `vitest run packages/analysis-service` on the final code: 77 files, 995 tests passed, 0 failed.
- Replays at 0 USD on the final code reproduce the numbers above (commands in `stageH8/<house>/final/command.txt`;
  evaluator `research/source-to-model/h8/evaluate.ts`).
- Android: not touched; on-device NOT_VERIFIED.

## 6. Not done / failed

- Bakopy's plan-read/2 answer was cut at 32 000 output tokens (0.70 USD spent, nothing read); a larger budget per
  request did not fit the remaining ceiling.
- A storey plan without printed overall dimensions cannot be anchored (Marcówki attic): anchoring it on the ground
  plan's printed dimensions is the next step.
- Bodies built from the read's roof footprints (rukoli: the massing body leaves out the garage the read states) — the
  split implemented covers only an end strip of a one-rectangle outline; tested on a controlled house only.
- The metric resolver under policy B; rooms built from AGREED polygons (`createRoom`); stairs from the read; windows on
  exterior walls from the read (evaluated, not built); a live run of the whole pipeline on the final commit.

## 7. Recommendation

Do not ship a new house from this stage alone: Marcówki is byte-identical; Bakopy gains a correct pantry wall and door
(model `c4f2bd2de18e22772c2826098ac7f78ab7702ba130d148282e064670a614fb45`, scene
`b669c3dde0d9c10f2742f5dd090931de79622c897917fc6d6e1806204d51541d`, `stageH8/bakopy/final/out`) on the H7 final1
recording, whose body the coordinator already judged worse than the shipped `bakopy-g2e-v3620`.
