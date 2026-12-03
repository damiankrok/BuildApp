# Stage H6 — what the showcase needed, asked of the API and built by rules (Dom w bakopach)

The OWNER, on APK 1381: *"Zobacz, skąd wynikają różnice, i sprawdź, jakie elementy poprawialiśmy w Marcówkach, aby wyglądały dobrze, i zrób to samo w Bakopach … Zobacz z zewnątrz, jak wygląda dom na referencji, a jak zrobiony z API model … To API ma nam dać te dane, których chcemy."* Earlier: *"z API nie poprawiaj ręcznie, tylko poprawiaj komunikację między nimi … ma działać uniwersalnie."*

- **Branch and scope.** Branch `h6-api`, not pushed. It contains the roof branch (stage R, `46c79c69`), merged before the last runs.
- **No hand edits.** Nothing in any house was edited by hand. Every change is a general rule with a regression test (`packages/analysis-service/test/h6-features.test.ts`, 18 tests), see `docs/ADR-H6-FEATURE-CLASSES-THROUGH-THE-API.md`.
- **What is not in runtime code or Git.** No house name, coordinate or benchmark answer is in runtime code. No publisher picture is committed: the pictures are in `scratchpad/stageH6/source/` with their sha256 in its `index.json`.
- **Key.** The key was read from the scratchpad into each run's environment only.

## 1. Exterior comparison: source against model, from the source's viewpoints

The seven source pictures of the exterior are the two 800 × 600 renderings, the 1600 × 900 front rendering and the four 1280 px elevations. Each one has a matching render of the model from the same viewpoint, made with the check renderer (`scratchpad/stageH6/tools/shoot-src.sh`; `compose.sh` makes the side-by-side pictures). The composites for each model are in these folders:

| model | composites |
|---|---|
| H5 delivered | `scratchpad/stageH6/compare-h5/` |
| shipped `bakopy-g2e-v3620` (H5 model + R rules) | `compare-v3620/` |
| H6 runs 2, 3 and 4 | `compare-run2/`, `compare-run3/`, `compare-run4/` |
| H6 delivered (run 3) | `bakopy/deliverable/composites/` |

### Difference list, with causes

The status column uses the stage H5 information trace (`information-trace.md` of `stageH5/bakopy/run-final`) and those of the H6 runs.

Cause classes:
- **QUESTION**: the reader was not asked, or was asked too vaguely.
- **READER**: the reader was asked and answered wrongly.
- **ANALYZER**: the reader answered and the analyzer misused or refused the answer.
- **NO_OPERATION**: no operation could express the feature.

| # | feature (where) | source | H5 delivered | did the API state it? | cause | H6 |
|---|---|---|---|---|---|---|
| 1 | timber colour (all sides) | honey boards, #a38d69–#b99c6f in the elevations | #7d5846 red-brown | yes: TIMBER zones on all four sketches | ANALYZER: measured only on the one reading that passed the proportion check, the REAR, where the timber is in a porch's shadow | **fixed** (ADR-H6-5): #c29f6c in run 3 |
| 2 | roof colour | graphite-blue tiles, #627587 | catalogue brown #5a5550 | yes: every sketch draws the roof zones | ANALYZER: no reader of the roof colour | **fixed** (H6-5): #687d91 |
| 3 | chimney colour | graphite | catalogue #6d6a66 | yes: CHIMNEY elements | ANALYZER | **fixed** (H6-5): #627382 |
| 4 | thick dark frame round the garage gable, legs to the ground, timber field inside | yes | absent (the dark render round the timber region only) | no: the description is asked per index element, and the index had no frame | QUESTION + NO_OPERATION | **fixed** (ADD_GABLE_FRAME, describe 1.4.0): built in run 3 |
| 5 | the same frame round the wing's gable | yes | absent; the RIGHT sketch drew a `FRAME`, but it was the slat screen | no | QUESTION + NO_OPERATION | **fixed**: built in run 3 (frame of a gable stated in two roof planes) |
| 6 | post at the recess corner, merging into the frame line | yes (plan: square pier) | a pergola-type frame of two thin posts | in words only ("a slatted screen between posts") | NO_OPERATION (the post is the frame's leg) | **fixed**: the frame's right leg stands free beside the recess |
| 7 | vertical slat screen closing the side of the recess | yes (plan: a row of ticks) | a pergola: beams overhead | yes: the description named it and, having no operation, stated ADD_PERGOLA | NO_OPERATION; the sketch also labelled it FRAME (READER) | **fixed** (ADD_SLAT_SCREEN): runs 2 and 3, in the facade's line |
| 8 | entrance door: dark anthracite leaf | yes | brown timber leaf | yes: "single dark leaf" in the literal, but SET_MODULE had no field for it | NO_OPERATION | **fixed** (`leafMaterial`): dark in runs 2 and 3 |
| 9 | room-13 glazed door: the module stated as BALCONY_DOOR + TURN | – | the statement was refused ("sashes on a door") | yes | ANALYZER | **fixed** (H6-4): a single TURN sash on a door is the leaf's own |
| 10 | wing gable glazing, 2.8 × 4.78 m, raked, with mullion and transom | yes | built 2.59 × 4.38 m, but by moving the *party doorway* between the wing and the main body onto the gable | yes: sketch GLAZED_WALL, described with a transom | ANALYZER: the elevation reading was bound to an opening in a face that another body covers; run 2 left it undecided and run 3 refused it | **fixed** (ADR-H6-7): run 4 builds it raked on the strip window's place, and the party doorway stays. Run 3, the delivered run, predates the fix |
| 11 | garden pergola over the inner corner (posts at the wing's end and one merging into the main body's frame line) | yes | built (H5) | yes: run 3's box put its inner edge 0.32 m inside the host wall | ANALYZER: the host wall itself counted as "inside the frame" | **fixed after run 3** (the host's line is excluded). Run 3 delivers no pergola |
| 12 | LEFT garage side door, 1.00 × 2.30 m (metric read "100/230 side door, garage 16") | yes | 0.44 m window (local misread) | yes: sketch, two looks, metric read | ANALYZER: the door straddles the analyzer's joint between two collinear walls; the garage/house partition is read 0.6 m off the plan, so the door falls in a junction zone | rule added (H6-3, junction shift ≤ 0.25 m past the joint, ≤ 0.4 m moved, out of junction zones). Bakopy still refused: it would have to move 0.69 m. **Not fixed**: plan reading |
| 13 | REAR terrace glazing update (3 cm past the wall at the inner corner) | – | NO_HOST_WALL (the model already had the 4.0 m glazing from the plan) | yes | ANALYZER (end clip only for additions) | **fixed** (H6-3): now reaches the source gate (UNDECIDED; the plan's glazing stands) |
| 14 | REAR timber strip between the two narrow gable windows | yes | absent: look 2 stated it (kept) and look 3's "gable in dark render" wiped it | yes | ANALYZER | **fixed** (H6-6) in the executor. In run 3 no look stated the strip, so it is still absent |
| 15 | LEFT three separate timber panels between the openings | yes | panels run across the next window | yes: sketch zones end at the jambs | ANALYZER: delivery rule v3.55.3 moves an edge a strip short of an opening to its far jamb | **not fixed**: changing it changes sealed scenes (left for the orchestrator, ADR-H6 "not decided") |
| 16 | gable glazing width: print 280, sketch 2.59 | – | 2.59 | metric read 280/470 | ANALYZER (the sketch outranks the print for a width) | not changed |
| 17 | wing front window: print 300/230, sketch 2.82 × 2.14 | – | 2.82 × 2.14 | yes | ANALYZER (as 16) | not changed |
| 18 | transom height in the raked glazing ≈ 2.25 m | – | 2.1 m stated | yes | READER | – |
| 19 | wing roof module, the composite roof | tiles, valleys | bare planes | yes: SET_ROOF_MODULE on the planes was refused | NO_OPERATION (roof) | stage R. Run 3 states SET_ROOF_JOIN VALLEY / LEVEL, confirming R's join, and a module on all 5 planes |
| 20 | dark eave band under the wing's eave | yes | roof edge only | no | NO_OPERATION (roof edge, the roof stage's) | not done |
| 21 | facade frame line on the main east wall at the pergola post | yes | invisible: the wall is dark anyway | no | NO_OPERATION | not done (no visible difference) |
| 22 | garden deck in front of the wing gable | yes | no terrace there | sketch TERRACE has no consumer | NO_OPERATION (SET_TERRACE edits only existing terraces) | not done |
| 23 | plinth | thin, grey | lighter band | sketch PLINTH has no consumer | NO_OPERATION | not done |
| 24 | massing, roof form, chimneys, wall colour | – | agree | – | – | agree |

**Counts by cause** (primary cause; #24 is not a difference):

| cause | differences | count | fixed in H6 |
|---|---|---|---|
| QUESTION | 4, 5 | 2 | both |
| READER | 7 (sketch label), 18 | 2 | – |
| ANALYZER | 1, 2, 3, 9, 10, 11, 12, 13, 14, 15, 16, 17, plus two found in the H6 runs (a frame intersecting the roof's overhang; a FULL leaf named on a window unit) | 14 | 10 |
| NO_OPERATION | 6, 7, 8, 19, 20, 21, 22, 23 | 8 | 3, plus 19 by stage R |

The analyzer misusing what the API said was the largest cause again. The QUESTION cases were the most visible: the two gable frames.

## 2. Marcówki's corrections as feature classes, checked on Bakopy

The classes come from the stage B 34-point checklist, `observations-v3553.ts` and the v3.55–v3.60 ADRs. Each class is a general rule that the analyzer applies only where the source shows the feature.

| feature class (Marcówki items) | Bakopy source has it? | API describes it (H6 run 3) | analyzer builds it (H6 run 3) |
|---|---|---|---|
| gable frame, legs + band (01) | yes, 2 gables | yes, ADD_GABLE_FRAME ×2 | **yes** (new) |
| frame's inner lining (02) | no (dark inside) | – | – |
| finish zones per side, extents on the right line (03–09, 05 alignTo) | yes | yes (sketch zones) | partly: LEFT panels overrun (#15), REAR strip absent (#14) |
| measured colours: dark render, timber, roof, chimney, light walls (10, 33, 34) | yes | yes (zones) | **yes** (new palette) |
| balcony and soffit lining; glass balustrade (11, 12) | no balcony | – | – |
| raked glazing at the printed size, mullion and transom; door corner on the raked line (13–15) | yes (one, no door) | yes (module with mullion and transom) | built in run 4 (H6-7). The run 3 deliverable still has the strip window, with the stated mullion |
| eave/garage band aligned; coping (16, 17) | eave band yes; no parapet | no | no (roof edge: the roof stage's) |
| canopy soffit/return lining (18) | the recess's return in timber | sketch timber zone | yes (finish region on the recess wall) |
| roof eave, verge flashing, covering over frames, tiled module (19–22) | yes | yes (SET_ROOF_MODULE on 5 planes, SET_ROOF_JOIN) | yes (stage R + module) |
| rooflights from plan callouts (23, 24) | none | – | – |
| chimneys with crowns (25) | 2 | sketch | yes |
| deck with border (26) | yes (garden deck) | sketch TERRACE only | no (no ADD_TERRACE) |
| openings where the plan puts them; sizes from callouts (27) | 13 on registered sides | yes | 7 of 13 built or agreeing (8 in run 4); garage door #12 |
| joinery modules: sliding/fixed with mullions, entrance leaf, sectional garage, glazed doors (28–32) | yes | yes: 10 SET_MODULE kept | yes; entrance leaf dark (new) |
| post merging into a frame line (new, Bakopy) | yes | as the frame's leg | yes (frame leg) |
| slat screen (new, Bakopy) | yes | yes, ADD_SLAT_SCREEN | **yes** (new; 9 slats, count not stated, spacing assumed) |
| pergola (new, H5) | yes | yes | built in H5 and run 2. Run 3 refused it; fixed after |
| plinth | yes | sketch PLINTH | no consumer |

## 3. What changed (registry and executor 1.15.0 after the roof merge; describe prompt 1.5.0)

1. **ADR-H6-1 ADD_GABLE_FRAME.**
   - A GABLE_FRAME wall panel in front of the gable's outermost wall face, from the elevation's outer and inner outlines.
   - The apex must be within 0.6 m of the ridge and the legs must reach the ground.
   - Its depth proud of the wall is read end-on, or else assumed (0.25 m) and named.
   - Under an overhanging roof the frame keeps below the roof's underside. Run 2's frame intersected the roof and was rolled back.
   - A gable stated as two roof planes is framed too. Run 2 refused the wing's frame; run 3 built it.
   - The roof is read only, never changed.
2. **ADR-H6-2 ADD_SLAT_SCREEN.**
   - Upright slats (DECORATIVE members, POST ends) in one FACADE assembly, from a face-on and an end-on elevation.
   - The screen stands in the face line of a parallel wall when its end-on place takes that line in.
   - The slat count is the reader's; when not stated, a slat every 0.15 m is assumed and named.
3. **ADR-H6-3 updates past a wall's end.**
   - The end clip now covers updates.
   - An opening straddling the joint of two collinear walls is shifted back whole (≤ 0.25 m past the joint, ≤ 0.4 m moved, out of junction zones).
4. **ADR-H6-4 door leaf.**
   - New field `leafMaterial`.
   - A single TURN sash named on a door is not restated, so the statement is kept.
   - A FULL glass leaf named on a window unit is not a refusal.
5. **ADR-H6-5 palette from every elevation read.**
   - Covers timber, dark/light render, brick, roof and chimney.
   - A pixel counts for the smallest zone it lies in.
   - Colour only. Event `PALETTE`; module `appearance/palette.ts`.
6. **ADR-H6-6.** A smaller finish region lying wholly inside a later zone of another finish stays.
7. **ADR-H6-7.** An opening in a face another body stands against is on no side. An elevation reading is no longer bound to a party doorway.
8. **Pergola.** An inner edge read up to the host's thickness + 0.4 m past the host wall is the host's line, not "inside the house". Run 3 lost the garden pergola to this.
9. **Describe prompt 1.4.0 → 1.5.0.** It asks:
   - each opening's division (mullions, and transoms with their height) and each door's leaf;
   - every gable end drawn inside a frame (ADD_GABLE_FRAME);
   - slat screens and pergolas, walking each side once more with its elevation enlarged and its renderings;
   - after the roof merge, the roof form where two roofs meet (SET_ROOF_JOIN: VALLEY or STOP, ridge LEVEL or BELOW). SET_ROOF_MODULE is now offered on the composite roof.
   - `DESCRIBE_OPERATIONS` gained ADD_SLAT_SCREEN, ADD_GABLE_FRAME and SET_ROOF_JOIN.
10. **Information trace.** New section "What the API said about the roof" lists every roof statement and its fate. In run 3 the description stated "the living wing's roof runs into the main roof along valleys, ridges level". That confirms the join that stage R's `joinRoofSystems` had already made: "the revision already holds them as one roof".

## 4. Live runs (Bakopy) and cost

All runs used the H5 final setting: metric/sketch/check high, description by Opus with the effort shown.

| run | code | description | requests | USD | openings built/agree of 13 | frames | screen | pergola | gable glazing | colours measured | quality |
|---|---|---|---|---|---|---|---|---|---|---|---|
| H5 run-final (shipped as v3610, then v3620 with R) | H5 | Opus xhigh | 14 | 2.41 | 7 | 0 | as a pergola | yes | yes (via the party doorway) | no | BUDGET_OR_ROUND_LIMIT |
| run1 | H6 first commit | Opus **xhigh** | 9 + 2 unreceived | 1.153 settled + **1.60 estimated** | – | – | – | – | – | – | not finished |
| run2 | + palette, ops | Opus high | 11 | 1.333 | 7 | 0 (1 rolled back: intersection; 1 NOT_A_GABLE_END) | **yes** | yes (garden) | no (undecided: party-doorway binding) | yes | NEEDS_EVIDENCE |
| **run3 (delivered)** | + frame under overhang, planes; roof merge; prompt 1.5.0 | Opus high | 14 | 1.649 | 7 | **2** | **yes** | refused (inside, host line) | no (party-doorway binding) | yes | RECOGNIZABLE_PARTIAL |
| run4 | + party-doorway rule, pergola host line | **refused by the ledger** (stored ceiling 20) | 12 | 0.996 | **8** | – | – | – | **yes, raked** | yes | BUDGET_OR_ROUND_LIMIT |
| run5 | as run4 | refused by the ledger (21.01) | 13 | 0.914 | 8 | – | – | – | yes | yes | BUDGET_OR_ROUND_LIMIT |

Notes on the runs:
- **run1** stopped at its description. The second xhigh turn timed out at the outbound proxy (about 300 s), and the run process was then stopped by the session's 30-minute background limit. Neither of the two turn-2 answers was received. They are booked at 0.80 USD each (H5's cost for the same turn), marked ESTIMATED and not reconciled with an invoice.
- **run4** is a data point for the analyzer without a description. The ledger file's stored ceiling of 20 USD, which the runner's `--ceiling` does not override, refused the description.
- **run5** was meant to replay run 4's metric, sketch and structure turns at 0 USD and run only the description live. With a key in the environment the runner ran every step live, so the replay flags gave no saving. The description was then refused at the stage ceiling. That run bought nothing new beyond run 4.

**Spend.** This stage spent **7.645157 USD** (ledger `scratchpad/stageH/ledger.json`: 13.010431 → 20.655588; its `ceilingUsd` was set to the authorized 21.010431). No reservation is open.

**Run-to-run variance**, measured at the same code where possible:
- The description stated the frames and the screen in both runs that reached it (2 and 3), and the pergola in both.
- The sketch channel's binding of the gable glazing varied between undecided and refused. That was the party-doorway defect, not noise.
- Openings: 7, 7, 8 of 13.
- The final setting was not run twice with a description, because the budget ran out (above).

**Delivered: run 3, unedited.** It is the only run with the whole H6 setting and a description.
- It has the two gable frames (the recess post as the front frame's leg), the slat screen, the dark entrance leaf, the measured palette, the composite roof with a module on all five planes, and the stated roof join.
- It lacks the wing gable's raked glazing (strip window) and the garden pergola. Both were refused for causes fixed after the run; run 4 shows the glazing built by the fixed rule.

## 5. Marcówki: not made worse

No live Marcówki run: the budget was spent. Instead I measured the code with a 0 USD replay of H5's Marcówki run-fixed exchanges, scored with stage B's `checklist.py`:
- **22 of 34**, against 24 for H5 run-fixed (artifact `stageH6/marcowki-checklist-h5fixed-vs-h6replay.json`).
- **Gained 33**, the measured roof and chimney colours: roof #616871 against the showcase's #5a6069, chimney #63686f against #666b70.
- **Lost 02, 26, 28.** All three are statements of the recorded description: the frame lining, the deck, the sliding door. In a replay the new palette changes the model's revision before the description, so the recorded answers are refused as STALE_REVISION. That is a replay artefact, not a rule's loss. A live run would ask again at the new revision.
- The other 30 items are unchanged.

## 6. Deliverable (scratchpad, not committed)

`/tmp/claude-0/-home-user/5eccf0e3-4ef3-5405-aafb-08cd5094f39b/scratchpad/stageH6/bakopy/deliverable/` contains:
- `delivered-model.json`, sha256 `eda734e7e0cb7144e8dde58ab2dd512e02ba162f866080e96805015be0c4c2d4` (the run's own `modelSha256`);
- `delivered-scene.json`, sha256 `225470aa736a449147b7b94b597b0c5775caaa02c25edfceb1b38175eef9be27`;
- `SHA256SUMS`;
- `renders/`: seven source viewpoints;
- `composites/`: source | model;
- `also-run4-no-description/`: run 4's composites, showing the raked glazing;
- `run-record/`: command, log, corrections, events, fates, quality, result, information trace.

The sealed models and `scenes.ts` are not touched.

## 7. Still missing

- The wing gable glazing and the garden pergola in a delivered run. The rules are fixed and tested, and run 4 builds the glazing, but no paid run with a description used the final code.
- The LEFT garage side door: the garage/house partition is read 0.6 m off the plan.
- The LEFT timber panels run across the next window: delivery rule v3.55.3 needs the producer contract, and the change would alter sealed scenes.
- No operation exists yet for a terrace the model lacks (the garden deck), the wing's eave band (roof edge), a plinth, or a facade frame line.
- Printed callouts (280/478, 300/230) do not yet outrank a sketch's width.
- No second run of the final setting and no live Marcówki run (budget).
- The ledger's stored ceiling overrides the runner's `--ceiling`, and replay flags are ignored when a key is present. Both are traps for the next stage.

## Tests

`npx tsc --noEmit -p tsconfig.json` is clean. `npx vitest run packages/analysis-service`: 74 files, 947 tests passed (h6-features: 18).
