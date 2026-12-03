# Stage B — Marcówki rebuilt from scratch through the link and the live API, held against the showcase

Independent test (2026-12-03), commit under test `bbe0e573`. Question: *if the analyzer builds the Marcówki house again from scratch through the link and the live Claude API, does the result look as good as the hand-refined showcase model in the app?*

**Answer: no.** The from-scratch house passes **21 of 34** of the OWNER's look points; the showcase passes 34 of 34. The massing, roof, frames, eave, flashings, coping, chimneys, gable glazing geometry, balustrades and three of four facades' finish layout come out right without any hand. What is missing is mostly what the OWNER asked for after APK 1362: the joinery details (balcony doors in the triangular glazings, the entrance leaf with its strip, the glazed garage-to-garden door), the timber linings (front frame, both balcony soffits, garage canopy and return), the finished deck, the printed 78/118 rooflights and the measured roof and chimney colours. The API run also moved three ground-floor openings 0.20–0.26 m away from where the plan puts them (the analyzer alone has all twelve exactly where the showcase has them).

## Scorecard

Criteria are fixed in one script (`checklist.py`, scratchpad, below) and applied identically to every model. Each item comes from a quoted OWNER point in `docs/ADR-V3551…ADR-V3600*`, `ADR-V35422` and `packages/mobile-scene/scripts/observations-v3553.ts`. "Analyzer alone" is the same runner with no transport (0 USD), run from the same byte cache.

| # | OWNER point (where quoted) | showcase | from scratch | analyzer alone | from-scratch evidence | cause of the from-scratch failure |
|---|---|---|---|---|---|---|
| 01 | gable frame, front and rear (V3551) | PASS | PASS | PASS | 2 `GABLE_FRAME` panels | |
| 02 | front frame lined in timber inside (V3553) | PASS | **FAIL** | FAIL | `liningMaterialId` null on `roof-main:gable-frame-min-z` | (ii) |
| 03 | timber on the front gable field (V3553/H4) | PASS | PASS | FAIL | timber 32.3 m² on the upper front wall | |
| 04 | front ground floor: timber left, dark under the balcony | PASS | PASS | PASS | timber 0.65–3.19 m, dark 3.19–7.90 m | |
| 05 | dark render in line with the balcony end ("zgrana z balkonem", V3580) | PASS | **FAIL** | FAIL | dark edge 3.188 m, balcony end 3.310 m (12 cm) | (i) |
| 06 | timber on the garden ground floor | PASS | PASS | PASS | 34.6 m² in 2 overlapping regions (see defects) | |
| 07 | dark render on the garden gable | PASS | PASS | FAIL | 30.7 m² | |
| 08 | dark render panels on both side walls | PASS | PASS | FAIL | west 14.0 m², east 8.2 m² | |
| 09 | side panel in line with the window ("do okna", V3580) | PASS | PASS | FAIL | panel top 2.30 m = both west windows' heads | |
| 10 | dark render is graphite, not black ("czarny element nie jest czarny", v3.55.5) | PASS | PASS | FAIL | `#515254` measured (showcase `#535556`) | |
| 11 | both balconies, timber soffits (V3553) | PASS | **FAIL** | FAIL | `soffitMaterialId` null on both | (ii) |
| 12 | glass balustrade on both balconies (V3559) | PASS | PASS | PASS | 2 railings, infill GLASS | |
| 13 | three triangular glazings at the printed 270/320, 234/303 (V3600) | PASS | PASS | PASS | 2.70/3.20; 2.34/3.04; 2.34/3.03 | |
| 14 | the triangular glazings hold balcony doors (V3553) | PASS | **FAIL** | FAIL | all three `WINDOW_FIXED` | (ii) |
| 15 | the balcony door's corner on the raked line ("w kąciku dotyka linii", V3600) | PASS | **FAIL** | FAIL | no door, no transom | (ii), follows from 14 |
| 16 | garage band in line with the balcony (V3590) | PASS | PASS | PASS | fascia MIN_Z 0.795 m, dark render | |
| 17 | sheet-metal coping on the garage ("to jest blacha", V3590) | PASS | PASS | PASS | 7 `COPING` solids | |
| 18 | timber garage canopy soffit and recess return (v3.55.5, APK 1367) | PASS | **FAIL** | FAIL | fascia soffit null; no inner lining | (ii) |
| 19 | eave along the whole roof ("okap … po całej długości", V3590) | PASS | PASS | PASS | solid `roof-main:eave-board` | |
| 20 | verge flashing cut plumb ("wzdłuż ściany", V3600) | PASS | PASS | PASS | assembly verge FLASHING + `ROOF_FLASHING` mesh | |
| 21 | covering runs over the gable frames (V35422 A1) | PASS | PASS | PASS | verge cap 0.05 m | |
| 22 | tiled roof module (V3580/V3600) | PASS | PASS | PASS | `RAFTER_TILED` | |
| 23 | rooflights 78/118 at the attic plan's symbols (V3600) | PASS | **FAIL** | FAIL | 0.621 m along the ridge × 0.78 m in plan (should be 0.78 × 0.904); centres 5–11 cm off | (iv) |
| 24 | rooflights as modules, frame and sash (V3552) | PASS | PASS | PASS | 3 × `CENTRE_PIVOT` | |
| 25 | chimneys above the roof, with crowns (V3553) | PASS | PASS | PASS | 2 stacks with crowns | |
| 26 | garden deck of boards with a border ("obramówka tarasu", V3600) | PASS | **FAIL** | FAIL | `terrace-rear-66` PAVED, SLABS | (ii) |
| 27 | window and door positions ("sprawdź … rozmieszczenie", V3600): all 12 exterior openings within 5 cm | PASS | **FAIL** | PASS | rear 4.70 m glazing 0.199 m off; west window 0.258 m off; west 0.90 m window turned into a 0.73 m glazed door | (iii) + (ii) |
| 28 | sliding garden door (V35422/V3553) | PASS | PASS | FAIL | `SLIDING_HS` stated by the description | |
| 29 | east 3.00 m glazing sliding (derive-v35423) | PASS | **FAIL** | FAIL | `WINDOW_FIXED` with a mullion — the API stated this | (iv) |
| 30 | entrance door: dark leaf with a glazed strip (V3553) | PASS | **FAIL** | FAIL | leaf `mat-glass`, glazing FULL | (iii) |
| 31 | sectional garage door (V3553) | PASS | PASS | PASS | `GARAGE_SECTIONAL`, 4 sections stated | |
| 32 | garage-to-garden door glazed in a dark frame (V35422 D1) | PASS | **FAIL** | FAIL | timber leaf, no glazing | (ii) |
| 33 | measured roof, timber and chimney colours (V35422 E1–E3) | PASS | **FAIL** | FAIL | roof `#5a5550` and chimney `#6d6a66` are the catalogue defaults; timber `#9a896d` measured | (iv) |
| 34 | light walls (H4's grey-wall defect) | PASS | PASS | PASS | `mat-wall #ececea` | |
| | **items passed** | **34** | **21** | **16** | | |

Failed from scratch (13): 02, 05, 11, 14, 15, 18, 23, 26, 27, 29, 30, 32, 33.

**Attribution of the 13 failures** (primary cause; evidence below):

| cause | count | items |
|---|---|---|
| (i) the analyzer alone (offline reading) | 1 | 05 |
| (ii) what the API did or did not say (an operation exists; the reader did not state it) | 7 | 02, 11, 14, 15, 18, 26, 32 |
| (iii) the analyzer not using what the API said | 2 | 27 (with a part of (ii)), 30 |
| (iv) hand work in the showcase that no general rule reproduces | 3 | 23, 29, 33 |

**Bias, stated.** The showcase was refined against these same points, so its 34/34 follows from how it was built. It is not independent proof that the showcase matches the source. Item 27 is held against the showcase's positions, which v3.60.0 checked against the plan's pixels (ground floor within 3 cm). The scorecard measures distance from the showcase, item by item. One candidate item, the narrow garden timber strip of v3.55.5, was dropped: the showcase's whole-wall timber region already covers it, so no criterion separates the models on it.

## Numbers

| | showcase `marcowki-c-v35501` | from scratch (live-2) | analyzer alone |
|---|---|---|---|
| storeys / rooms / stairs | 2 / 13 / 1 | 2 / 13 / 1 | 2 / 13 / 1 |
| openings / exterior openings | 22 / 12 | 22 / 12 | 22 / 12 |
| exterior openings within 5 cm of the showcase (id, wall, kind, head; offset, width, height, sill) | 12 | **9** | 12 |
| … within 20 cm | 12 | 10 | 12 |
| fills of the same module type as the showcase | 12 | **7** | 7 |
| module types (windows+doors, exterior) | 3 `BALCONY_DOOR`, 2 `SLIDING_HS`, 3 `WINDOW_FIXED`, 3 `ENTRANCE_DOOR`, 1 `GARAGE_SECTIONAL` | 0 / 1 / 6 / 4 / 1 | 0 / 0 / 8 / 3 / 1 |
| finish regions (dark / timber), per facade F·R·W·E | 9 (4 / 5): 3·3·1·2 | 9 (5 / 4): 3·4·1·1 | 3 (1 / 2): 2·1·0·0 |
| walls carrying a finish region | 7 | 6 | 2 |
| balconies (timber soffit) | 2 (2) | 2 (0) | 2 (0) |
| glass balustrades | 2 | 2 | 2 |
| gable frames (timber lining) | 2 (1) | 2 (0) | 2 (0) |
| rooflights, size along ridge × in plan | 3, 0.78 × 0.904 | 3, 0.621 × 0.78 | 3, 0.621 × 0.78 |
| chimneys (crowned) | 2 (2) | 2 (2) | 2 (2) |
| terraces: front / garden | slabs / deck boards + 0.34 border | slabs / slabs | slabs / slabs |
| roof module; verge; cap; eave board; coping | RAFTER_TILED; FLASHING; 0.05; yes; 7 | the same | the same |
| colours roof / timber / dark / chimney / wall | `#5a6069` `#ad8d70` `#535556` `#666b70` `#e8e4dc` | `#5a5550` `#9a896d` `#515254` `#6d6a66` `#ececea` | `#5a5550` `#b07a4a` `#3a3a3c` `#6d6a66` `#e8e4dc` |

The opening comparator reproduces the published H4 run-2 figures (9 of 12 within 5 cm, 7 of 12 module types), which checks the comparator itself. On the same 34-point checklist, H4 run 2 scores 20. It differs from this run on 07 (fail there), 26 (pass there: it stated SET_TERRACE boards) and 34 (the grey-wall defect, since fixed). So a second run of the description is not the same answer: H4 run 2 stated 5 SET_MODULE and a SET_TERRACE; this run stated 3 SET_MODULE and no terrace.

## Renders

The same five cameras for every model (check renderer, model coordinates): front, garden, west side, east side, and a 3/4 view from front-left. Each image is SHOWCASE | FROM SCRATCH | ANALYZER ALONE. The files are in the scratchpad and are not committed:

- `/tmp/claude-0/-home-user/5eccf0e3-4ef3-5405-aafb-08cd5094f39b/scratchpad/stageB/compare/0-front.png`
- `/tmp/claude-0/-home-user/5eccf0e3-4ef3-5405-aafb-08cd5094f39b/scratchpad/stageB/compare/1-rear.png`
- `/tmp/claude-0/-home-user/5eccf0e3-4ef3-5405-aafb-08cd5094f39b/scratchpad/stageB/compare/2-west-side.png`
- `/tmp/claude-0/-home-user/5eccf0e3-4ef3-5405-aafb-08cd5094f39b/scratchpad/stageB/compare/3-east-side.png`
- `/tmp/claude-0/-home-user/5eccf0e3-4ef3-5405-aafb-08cd5094f39b/scratchpad/stageB/compare/4-three-quarter-front-left.png`

What the eye sees, panel by panel:
- **Front:** the same house in massing, frame, balcony, garage band and garage door. From scratch, the triangle is one plain pane with no door. The entrance is a light-framed glass door, not the anthracite leaf with a strip. The frame's inside is white, not timber. The timber reads olive. There is no timber return at the garage's right. Analyzer alone: the whole gable field is white render and the ground floor is near-black.
- **Garden:** from scratch, no deck: grey slabs instead of boards. The two triangles are plain panes. The garage door is timber, not glazed. A light sliver shows inside the frame's left leg, because the dark gable region starts at 0.98 m, not at the leg (0.64 m).
- **West:** from scratch, the dark panel is there. The full-height window is drawn as a narrower framed door and both openings sit about 0.2–0.26 m off the showcase's places. The roof is the catalogue brown, not the measured graphite-blue.
- **East:** the two models agree, except for the roof colour and the sliding versus fixed east glazing.

## Evidence for the attribution

Run record: `/tmp/claude-0/-home-user/5eccf0e3-4ef3-5405-aafb-08cd5094f39b/scratchpad/stageB/live-2/out/` (`corrections.json`, `observation-fates.json`, `quality.json`, `events.json`, `exchanges/`). The run built the body (LOCAL_STANDS, 6 agreements, 0 contradictions) and kept 17 of 35 sketch proposals. The commits were 14 SET_FINISH, 2 UPDATE_OPENING (sketch) and 1 UPDATE_OPENING (facade adoption). Fates: BUILT 17, AGREES_WITH_MODEL 11, REFUSED_BY_SOURCE 5, NO_CONSUMER 6, UNDECIDED 1, NOT_BUILT 1. The description (exchange `011-a3052f2e`) accounted for 23 ids: 4 described and kept (SET_MODULE garage door with 4 sections, SET_MODULE rear sliding door, SET_MODULE east glazing *fixed, two panes*, SET_ROOF_MODULE), 3 listed as already so (`checked`: the entrance door, the front window, the front triangular glazing) and 16 `notChecked`: both rear triangular glazings, the garage garden door, the party door, both west openings, all three rooflights, the garage roof, both balconies, both gable frames, both terraces. 0 relations (`alignTo`). Quality: RECOGNIZABLE_PARTIAL, 2 open (0 KEY).

- **(i) 05.** The analyzer alone already puts the front dark/timber edge at 3.188 m (`cmp-local`), 12 cm short of the balcony's end at 3.310 m. No reader states the relation (`alignTo` 0, as in all H4 runs), and the delivery's `tidyFinishRegions` does not snap a finish edge to a balcony end. The showcase's 3.31 m comes from its sealed v35423 lineage.
- **(ii) 02, 11, 18, 26, 32.** Each element was in the description's index and came back `notChecked`: `roof-main:gable-frame-min-z`, `balcony-front-1`, `balcony-rear-1`, `roof-attached-0`, `terrace-rear-66`, `opening-0-rear-10-0`. The operations exist and were taken live in earlier runs (SET_LINING on a balcony soffit in H4 run 1; SET_TERRACE in H4 run 2; SET_MODULE with leaf glazing). The return `return-front-0-1` (item 18) was not among the ids asked at all. In the showcase, each of these comes from a hand-written observation (`observations-v3553.ts`) or a hand audit (`derive-v35422.ts` D1, E4).
- **(ii) 14, 15.** The reader listed the front triangular glazing `opening-1-front-4-0` as `checked` (already as modelled, i.e. a fixed window) and both rear ones as `notChecked`. In the showcase, the balcony doors, their mullions and their transoms are the hand observations `front-gable-glazing` and `garden-gable-glazing-left/right`. ADR-V3554 records that the API could not tell these doors apart at 800 × 600, and this run repeats that.
- **(iii) 30.** The reader **wrote** "entrance door with narrow glazed strip" in its FRONT observation (exchange 011, `observations[0].seen`). Yet it accounted `opening-0-front-0-1` as `checked` and proposed nothing. The analyzer has no consumer for an observation's prose, so what the API saw never reached the model. The door stays a fully glazed leaf in `mat-glass`. The showcase's anthracite leaf colour is hand work as well (`derive-v35422` C1, `mat-door-dark`).
- **(iii)+(ii) 27.** The sketch channel committed UPDATE_OPENING on `opening-0-rear-2-0` (0.199 m) and `opening-0-west-3-1` (0.258 m); its gate kept them against the plan geometry, though v3.60.0 found the ground floor already within 3 cm of the plan. The facade adoption re-cut `opening-0-west-3-0` from a 0.90 m window into a 0.73 m glazed door. The next look disputed that (`L0:S:-glazed_door-22-21@adopt APPLIED_REVIEW_DISAGREES`), and the analyzer delivered it anyway. Whether that opening is a door is not settled here: the WEST elevation draws a narrow full-height glazing. But the analyzer kept a change its own reviewer disputed. The look's other open difference ("RIGHT large window is too far toward the front: model 58–76 % of the side, source 66–86 %", NO_PROPOSAL) applies equally to the showcase, which has that window in the same place.
- **(iv) 23.** The 78/118 rooflights are the hand trace `TRACED_ROOFLIGHTS_V3600`, made from the attic plan's callouts. No reader takes rooflight callouts (PROJECT_STATUS v3.60.0, "Not done"). The sketches proposed three ADD_ROOF_WINDOW, all `DUPLICATE`, and the description left all three rooflights `notChecked`.
- **(iv) 29.** The showcase's sliding east glazing is `derive-v35423`: "which pane slides is not drawn (ASSUMED)". The API looked and stated "fixed glazing, two panes … no sashes drawn" (P3, MEDIUM). That is a defensible reading, so this difference is the showcase's assumption, not an API error.
- **(iv) 33.** The roof and chimney colours were measured by hand (`derive-v35422` E1–E3). ADR-V35422 itself says a general palette reader for roof, timber and chimney does not exist. The run measured the timber (`#9a896d`) and the dark render (`#515254`) from the elevation outlines, but not the roof or the chimney.

**What the API added over the analyzer alone:** items 03, 07, 08, 09, 10 and 28 (+6). It also lost item 27 (−1). Net: 16 → 21 of 34.

**Where the from-scratch house is as good as the showcase:** the body and interior (storeys, 13 rooms, stair, 22 openings), the gable frames, the roof module with flashings, cap and one eave board, the garage band and coping, chimneys and crowns, the three triangular glazings' geometry (at the printed sizes, from the analyzer), the glass balustrades, the sliding garden door, the sectional garage door, and the finish layout on the front, the garden gable and both sides. Nowhere is it measurably better. The garage door's 4 stated sections and the west glazed door are differences, not established improvements.

**Visible defects outside the checklist (from scratch):** two overlapping timber regions on the garden ground wall (34.6 m² on a 20.2 m² band; H4 recorded the same); an extra dark band at 2.41–3.06 m on the garden ground wall; the garden gable's dark region starting 0.34 m inside the frame leg (a light sliver in the rear render).

## How it was run

- Runner `research/source-to-model/v35419/run.ts` at `bbe0e573`, with the transport configuration of `run-live.sh` plus `--describe` (H4's settings): `--live --sketch-live --check-live --check-model claude-sonnet-5-5 --outline-live --strict --prompt-cache 5m --geometry-rounds 2 --describe`. Metric read, outline and structure read by Opus 5.5; sketches, description and looks by Sonnet 5.5. URL: the public ARCHON page of the house. The byte cache is a copy of the earlier runs' drawing cache (78 files), read offline. No earlier run's corrections, patches or models were used. The key was read from its file into the process environment only.
- **live-1 was interrupted** by a container restart after the structure read: 10 requests, 0.638577 USD, partial record kept in `stageB/live-1/`. **live-2** ran from scratch into a new folder: 12 requests, 0.765319 USD, 990 s, exit 0. Delivered model sha256 `931bf1d0a44c04ef16443e17780486eb17f57117e7f627032bbb5856d4174355`, scene `92295ab1…d727`. Re-bundling the model with the mobile-scene exporter gives the run's scene byte for byte.
- Analyzer alone: the same command without transport flags, 0 USD, model `f247adf5…2d77`.
- Showcase: rebuilt with `SCENES['marcowki-c-v35501'].build()`. Its bundle is byte-identical to `apps/android/app/scenes/marcowki-c-v35501.scene.json`; the model sha256 is `e5b4be1b…8979`.
- **Spend: 1.403896 USD over 22 requests** on this tester's own ledger (`stageB/ledger.json`, ceiling 6, cap 5, no open reservation). The main ledger was not written.
- Helper scripts (scratchpad only, `stageB/tools/`): `checklist.py`, `compare.py`, `showcase.ts`, `bundle.ts`, `shoot5.sh`, `compose.sh`. Their JSON outputs are committed beside this report: `stage-reports/artifacts/v3600/stageB/checklist.json` and `compare-showcase-vs-from-scratch.json`. No code under `packages/` or `apps/` was changed. No publisher picture is committed.

## Not done / limits

- One complete live run. As the H4 comparison shows, the description's answers vary from run to run, so a second run could land one or two items differently, in either direction.
- The checklist is held against the showcase and the facts quoted in the ADRs. The source pictures were looked at only to read one disputed opening (the west elevation); nothing was measured against them anew.
- Android was not built or run. The renders are the check renderer's, not the phone's.
