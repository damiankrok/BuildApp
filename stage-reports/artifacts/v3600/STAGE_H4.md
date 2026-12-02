# v3.60.0 stage H4: the reader describes, the analyzer places — measured on two houses with the live API

Follows `stage-reports/artifacts/v3590/STAGE_H3.md`. The OWNER's brief (2026-12-02): "trzeba zrobić modułowość: API opisuje dom w odpowiedni sposób i analizator wstawia odpowiednie elementy o odpowiednich wymiarach w miejsca wskazane przez API … zrób dom w Bakopach. Z API nie poprawiaj ręcznie, tylko poprawiaj komunikację między nimi i testuj dalej. Ma działać uniwersalnie."

Nothing in any house's result was corrected by hand. Every change is a general rule of the reader ↔ analyzer communication with a regression test (`docs/ADR-V3600-THE-READER-DESCRIBES-THE-ANALYZER-PLACES.md`). Same runner and transport as H3 (`research/source-to-model/v35419/run.ts`: metric read by Opus, sketches and looks by Sonnet, strict tools, 5-minute prompt cache, 2 geometry rounds), now with `--describe`. The key came from the OWNER, read into the process environment only. No publisher picture is committed; every run's outputs are in the scratchpad.

## Why the reader never proposed a module (read from the recorded exchanges before anything was changed)

1. **The question was never asked.** The only step that could propose SET_MODULE, SET_LINING, SET_TERRACE or a relation is the model CHECK. Its prompt opens "You never describe or rebuild the house; you report specific differences", allows a proposal "only for a defect you are sure of … at most one per defect" and ends "do not propose the description of a whole house". What a window IS is not a difference between the drawings and the model's views. In the last H3 look the reviewer returned `proposedCorrections: []` and two defects.
2. **No perspective reached the reviewer.** The page's two renderings were chosen by the structure read, but the list of pictures shown to a look was made once, by the body arbitration, BEFORE the structure read: 7 pictures, no rendering, in every look. SET_LINING — the one operation only a perspective can state — had no picture.

Not the cause: the proposal budget (the look used 2 395 output tokens of 16 000), and the index (it lists every rooflight, balcony, gable frame, terrace and roof with what it is taken to be).

## The rules of this stage

| # | rule | where | test |
|---|---|---|---|
| 1 | A DESCRIPTION step: one request before the checks; the geometry stands; for each element of the index the reader states what it IS (SET_MODULE, SET_ROOF_MODULE, SET_TERRACE, SET_LINING); same typed answer, same executor and gates; only the describing operations are taken. Every asked element is accounted for by its id — described, already so (`checked`), or not found (`notChecked`) — and an answer that leaves ids out is asked for once more. Off by default (`wiring.describe`); the runner's `--describe`. | `consult/loop.ts`, `consult/consult-analysis.ts`, `correct/registry.ts` | `describe-pass-v3600.test.ts` (6) |
| 2 | The reviewer is shown the perspectives: the source list is made again when the structure read has chosen them. | `consult/consult-analysis.ts` | seen in every live request of this stage (below) |
| 3 | One facade reading is one observation: the finishes of one transaction read on one picture are consumed together; a sketch's zones share a group; a wall face that already carries regions keeps them (per wall face, no longer per side). | `correct/execute.ts` 1.13.0, `correct/from-sketch.ts` 1.8.0, `appearance/consumer.ts` | `correct-v35416.test.ts` (2 new) |
| 4 | An elevation whose scale fails at the side's walled length is tried at the side's silhouette (walls of every side and wall panels) and stands only if the model's eaves or ridge land on the drawn rows. | `correct/execute.ts` | `correct-v35416.test.ts` (3 new) |
| 5 | The module decides the unit's family: a window's module stated on a door-filled opening (never a garage door) re-cuts the opening where it stands and fills it with a window unit carrying the module. | `correct/execute.ts` | `module-family-v3600.test.ts` (4) |
| 6 | A pixel's colour is measured for the smallest finish zone it lies in (the rule the consumer paints by). | `appearance/consumer.ts` 1.3.0 | `palette-v3553.test.ts` (1 new) |

Rules 1 – 4 were in both live runs of each house; rule 5 and the accounting of rule 1 in the second run of each; rule 6 was written after the last live run and measured by a 0 USD replay only (below).

Two things the first live runs took back out of rule 1:
- **Finishes.** The first description also stated each side's finish zones. On the first house it stated two zones of a front whose elevation reading had laid three; as a reviewer's finishes they replaced them, the front lost its timber and the next look disagreed with all three. A side's finish zones are the elevation reading's (rule 3). Consequence, named: `SET_FINISH.alignTo`, the stated relation of v3.58.0, is stated by no reader in practice — 0 relations in all four runs.
- **Group words.** The first descriptions named 3 elements of ~50 and wrote "side windows", "rooflights" in `notChecked`. Hence the accounting by id.

## The runs

Spend of this stage: **2.694318 USD** over 50 requests (four live runs; a third pair of starts was stopped before any request, 0 USD). The one ledger outside the repository stands at **5.683516 USD** over 101 requests, ceiling 20, no open reservation (the second house ran in parallel on a ledger file of its own; its 25 settled entries were appended).

### House A — the page of H1 – H3 (cached drawings)

| | H3 run 2 (before) | H4 run 1 | H4 run 2 |
|---|---|---|---|
| body | LOCAL_STANDS after an arbitration (LEFT elevation not registered; the other body built and contradicted) | LOCAL uncontradicted: all three captioned elevations register (LEFT at the silhouette, 14.60 m, where its walls' 12.60 m failed) — no arbitration, no outline request | the same |
| sketch proposals kept | 6 of 26 | 16 of 37 | 17 of 36 |
| finishes committed from the elevations | 3 (side walls only) | 15 | 14 |
| front gable field | bare (the reviewer's open difference in H1, H3 run 1, H3 run 2) | dark render — the description's two zones had replaced the reading's three | **timber** (32 m² of the 39 m² gable wall) |
| pictures shown to a look | 7, no rendering | 9, two renderings | 9, two renderings |
| description: asked / stated / kept | — | (no accounting) / 6 / 5 | 22 / 7 / 7; 15 ids `notChecked` |
| …of which | — | SET_MODULE 1 kept, 1 refused ("SLIDING_HS cannot fill a door"); SET_ROOF_MODULE 1; SET_LINING 1 (a balcony's soffit, from a rendering); SET_FINISH 2 | SET_MODULE 5 (a sectional garage door of 4 sections; an entrance door with a glazed strip; two fixed windows, one with a mullion; **the sliding unit, placed as a window unit by rule 5**); SET_ROOF_MODULE 1; SET_TERRACE 1 (boards) |
| relations (`alignTo`) | 0 | 0 | 0 |
| quality | RECOGNIZABLE_PARTIAL, 3 open | RECOGNIZABLE_PARTIAL, 4 open (3 of them the front's finishes) | RECOGNIZABLE_PARTIAL, **2 open** (0 KEY): one opening update the reviewer disputes; two chimneys where the source shows one (no operation) |
| requests / spend USD | 12 / 0.730503 | 13 / 0.709676 | 12 / 0.747489 |

Against the showcase (`marcowki-c-v35501` at commit ee97821d; an exterior opening is "the same" with the showcase's id, wall, kind and shape and every one of offset, width, height, sill within 5 cm):

| model | storeys / rooms / stairs / balconies / openings | exterior openings the same | fills of the same module type | finish regions (dark / timber) | painted walls | roof module |
|---|---|---|---|---|---|---|
| showcase | 2 / 13 / 1 / 2 / 22 | 12 of 12 | 12 of 12 | 9 (4 / 5) | 7 | RAFTER_TILED |
| LOCAL, untouched | 2 / 13 / 1 / 2 / 22 | 12 of 12 | 7 of 12 | 3 (1 / 2) | 2 | — |
| H3 run 2 | 2 / 13 / 1 / 2 / 22 | 9 of 12 | 6 of 12 | 6 (4 / 2) | 4 | — |
| H4 run 1 | 2 / 13 / 1 / 2 / 22 | 11 of 12 | 7 of 12 | 8 (6 / 2) | 6 | RAFTER_TILED |
| H4 run 2 | 2 / 13 / 1 / 2 / 22 | 9 of 12 | 7 of 12 | 8 (4 / 4) | 5 | RAFTER_TILED |

Read plainly:
- **Improved since H3:** the side elevation registers (no arbitration at all in either run); the gable's timber arrives; the roof is a tiled module in the model; a rendering reaches every look; the sliding unit the showcase has on the rear opening is stated by the reader and placed; the rear terrace is stated as boards; open differences fall from 3 to 2.
- **Not improved:** the module types agree with the showcase on 7 of 12 exterior fills — the same count as the analyzer alone. The description named 5 of 12 exterior openings; of the other seven, six are "not found in a source picture" (two on the left side, the two upper rear openings, a rear door and the door in the party wall) and one was listed as already so. It did not find the rooflights, the balconies or the gable frames in any picture (all `notChecked`), so no lining was stated in the second run.
- **Still a net loss on openings:** the elevation reading's kept updates move three openings 0.19 – 0.20 m off the showcase's places in run 2 (one in run 1). LOCAL alone has all twelve where the showcase has them. This is unchanged since H3 and is the sketch channel's, not the description's.
- **Two finish regions overlap** on the rear ground wall in H3 and in H4 (two timber regions summing to 31 m² on a 24 m² wall): the analyzer's own second finish pass, not this stage's rule.

**A defect found by the second run and fixed after it (rule 6), measured by replay only.** In run 2 the wall's own material (`mat-wall`, every unpainted wall of the house) came out `#6a6b66`, a dark grey; in run 1 and in H3 it was `#ececea`. The colour is the median of the pixels inside the LIGHT_RENDER outlines of the reading, and a light zone drawn round a whole facade was measured over the dark panel, the timber and the glazing drawn inside it. The check render of run 2 shows the house grey for that reason. Replaying run 2's exchanges at 0 USD with rule 6: `mat-wall` is `#ebebe9`, the dark render and the timber unchanged (`#525455`, `#9a896d`). That replay verifies the colour only: the model's revision changes with the colour, so the recorded description — which names the revision it was made on — is refused as stale there, as it should be.

### House B — "Dom w bakopach (G2E)", a house the analyzer had never been run on

The public project page `https://www.archon.pl/projekty-domow/projekt-dom-w-bakopach-g2e-mbb9288266b05e` (the site lists two houses of that name; this is the one without a number — the other is "Dom w bakopach 5 (E)"). 32 assets fetched through the runner's own source path into a byte cache outside the repository. Published: one storey, building height 6.6 m, footprint 227.89 m², a two-car garage.

| | analyzer alone (0 USD) | run 1 | run 2 |
|---|---|---|---|
| body | COMPLETED, 3 masses, plan scale 3.30 cm/px (STRONG, CONFIRMED); 14.92 × 21.25 m; ridge 6.28 m | LOCAL uncontradicted: 4 of 4 elevations register, both printed overall dimensions (1500, 2125) agree, the published height agrees, the form agrees — no arbitration | the same |
| storeys / rooms / openings / chimneys / terraces | 1 / 14 / 29 / 0 / 1 | 1 / 14 / 28 / 2 / 1 | 1 / 14 / 28 / 2 / 1 |
| sketch proposals kept | — | 24 of 43 | 26 of 47 |
| …committed | — | 8 UPDATE_OPENING, 1 REMOVE_OPENING, 2 ADD_CHIMNEY, 1 SET_ROOF_OVERHANG, 12 SET_FINISH | 8, 1, 2, 1, 14 SET_FINISH |
| finish regions (dark / timber), painted walls | 1 (1 / 0), 1 | 14 (7 / 7), 9 | 15 (8 / 7), 9 |
| description: asked / stated / kept | — | (no accounting) / 3 / 3 | 20 / 5 / 3; 13 ids `notChecked` |
| …of which | — | SET_MODULE 2 (the sectional garage door, 4 sections; a fixed glazing with a narrow side pane), SET_ROOF_MODULE 1 | SET_MODULE 2, SET_ROOF_MODULE 1 kept; 2 SET_ROOF_MODULE refused — they named the wing's roof PLANES, which are not roofs of the model |
| quality | — | RECOGNIZABLE_PARTIAL, 2 open (0 KEY) | RECOGNIZABLE_PARTIAL, **1 open** (0 KEY); 10 closed on a verified revision, 15 on the reviewer's word |
| requests / spend USD | 0 | 12 / 0.622860 | 13 / 0.614293 |

**What the delivered house is.** Held against the publisher's front rendering (looked at, not committed): the L-shaped single-storey body, the gable over the garage clad in timber with dark render on the long walls, the sectional garage door, the entrance, the tiled main roof and two chimney stacks are there and where the rendering has them. The check renders show a house one recognises as that one in massing and finish.

**What is wrong with it, and which general capability is missing** (nothing was patched):
1. **The wing's roof is bare.** It is stated in roof planes (`roof-attached-0-plane-low/-high`), not as a roof object; SET_ROOF_MODULE takes a roof. The reader asked for the module on both planes and was refused. Missing: a roof module on a roof stated in planes.
2. **The wing's gable end is not the large glazed triangle the source shows** — the one open difference. The reviewer named UPDATE_OPENING with blocker NEEDS_EVIDENCE and gave no box; the elevation reading did not register that gable's glazing on a wall ("NO_HOST_WALL", "ABSORB_OTHER_WALL" on three proposals of that side). Missing: an opening in a gable wall of a wing whose wall the model does not hold on that side.
3. **No gable frame.** The source's front gable has a dark frame standing proud round the timber field; this model has no wall panel there (the first house's frames come from the analyzer, not from an operation). Missing: an operation — or an analyzer reading — for a gable frame.
4. **The pergola over the terrace** (run 1's second difference): no operation.
5. **Joinery.** All 7 windows are still WINDOW_FIXED and all 10 doors that are neither interior nor garage doors ENTRANCE_DOOR: the description stated 2 openings of 18 and left 13 as not found. The page's elevations are 1280 × 410 px drawings; what the reader can tell on them is little.
6. **The terrace's surface is UNKNOWN** (the description did not find it in a picture).
7. 19 – 21 of the elevations' sketched elements are NOT_REGISTERED in the account of fates (two of the six elevation pictures are 550 px thumbnails of the same sides).

## The description, measured

| | asked | described and kept | refused | `notChecked` | re-asked |
|---|---|---|---|---|---|
| house A, run 2 | 22 | 7 | 0 | 15 | no |
| house B, run 2 | 20 | 3 | 2 | 13 | no |

- The mechanism works end to end: stated → executed → delivered through the run → reviewed by the next look, with no hand in between. Every kept statement is on the delivered model.
- **It describes about a third of a house.** The reader accounts for every id (the re-ask never had to fire: the prompt's accounting line was enough) and for most of them the account is "not found in a source picture". One request with 9 – 13 pictures for 20 elements, at an elevation's resolution, is the limit that shows. The next step that fits what was measured: one description per SIDE, with that side's elevation enlarged and the index rows of that side only — the step exists, only its scope changes.
- Nothing reviews a stated module against the source. SET_MODULE's measure is the model taking it.

## What still separates "paste the link" from a house the OWNER recognises

1. **The body and its interior come from the offline analyzer.** On both houses it built the right body unaided, and since rule 4 the sources no longer contradict it. Where the analyzer builds a wrong body, H2's failure mode is back (H3's rule only limits the damage).
2. **Joinery is mostly default.** A third of the openings are described; the rest are what the delivered rules assume.
3. **Frames, balconies, pergolas, a wing's glazed gable, a second chimney to remove: no operation** (list below).
4. **The elevation reading moves openings** by up to 0.2 m against the showcase on house A; its gate accepts them.
5. **Colour depends on the reading's outlines** (rule 6 is measured by replay only).
6. **No client reaches the API.** The phone analyses offline; no host is configured in this repository; `wiring.describe` is off by default and only the research runner turns it on. Unchanged.
7. **Two houses.** Both are one publisher's pages with the same kinds of drawings.

### Operations still missing (named by a reviewer or by the executor in these runs)

- a balcony (add, move, remove) — not made in this stage: it needs a host and a depth no elevation gives, and a measure against the source;
- a gable frame; a pergola or a roof over a terrace;
- removing a chimney (house A, every run: two stacks where the source shows one);
- a roof module on a roof stated in planes (house B);
- an opening on a wing's gable wall the model does not hold on that side (house B);
- a railing, a plinth, a band, a gutter (drawn by the sketches, NO_CONSUMER: 3 – 5 per run).

## Deliverables for house B (scratchpad, not committed)

`/tmp/claude-0/-home-user/5eccf0e3-4ef3-5405-aafb-08cd5094f39b/scratchpad/stageH4/bakopy/deliverable/`:
- `delivered-model.json` — the canonical model exactly as run 2 delivered it, after the delivery rules; sha256 `fa04d893678bec885b53c770246149729e9a1f5d0e9f41ce3240a7fbb386d8ad` (the run's own `modelSha256`);
- `delivered-scene.json` — the scene bundle the run wrote for it; sha256 `298021d4b25eb35fe74111d61626c0010dfc0f6d0c48bb11e58fdc8e74fdf471`;
- `SHA256SUMS`; `check-front-left.png`, `check-rear-right.png`;
- `run-record/` — result, corrections, quality, arbitration, events, fates, facades, the run log.

It was delivered before rule 6; its wall material was measured light (`#ece9e2`) and its dark render `#65767d`.

## Tests

`npx tsc -p tsconfig.json` clean. `npx vitest run packages/analysis-service`: 71 files, 912 tests, green (run on one worker; 20 tests are new in this stage).

## Not verified

- Android was not built or run; nothing here was seen on a phone. The scene bundles are the runner's; no scene was exported into the app.
- Rules 1 – 5 ran live. Rule 6 is unit-tested and replayed at 0 USD, not run live.
- The accounting re-ask (rule 1) is unit-tested; it did not have to fire live.
- Other houses' recordings are not on this machine: rules 3 – 6 were not replayed on them. The analysis-service suite, which holds their pinned cases, is green.
- House B's delivered model was held against one rendering by eye, not measured against a reference: there is no accepted model of that house.
