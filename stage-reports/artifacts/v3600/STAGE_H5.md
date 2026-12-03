# Stage H5 — what the reader says, what the analyzer uses (Dom w Bakopach)

The OWNER, on the delivered Bakopy house (APK 1380): *"Nie zgadzają się okna ani wymiary — na jednej ze stron jest okno na pół ściany i jest słup, który się wtapia w linię grubą elewacji; ani drewnianej konstrukcji nie ma. Czy API o tym nie wspomina…? Może trzeba wybrać wyższy effort…"*

Nothing in any house was corrected by hand. Every change is a general rule with a regression test (`docs/ADR-H5-WHAT-THE-READER-SAYS-REACHES-THE-MODEL.md`). No house name, coordinate or benchmark answer is in runtime code. No publisher picture is committed. The key was read from the scratchpad into the run's environment only. Stage spend **7.326915 USD** (ledger `scratchpad/stageH/ledger.json`, total now 13.010431 USD, ceiling 26); no reservation left open. A container restart during the stage cut no live run (none was running); every run below finished (`EXIT 0`).

## 1. The information trace

`research/source-to-model/trace/information-trace.ts` (no house names) reads a run folder (exchange log, corrections, observation fates, fact trace, events, the delivered and the local model) and writes `information-trace.md` and `.html` into it: per request its role, model, effort, max_tokens, stop reason, tokens, cost and the pixel size of every picture; per statement its fate — **applied** (element, property before → after, finish regions included), **agrees**, **refused** (code, why), **dropped** (why), **note only**; and the elements a reader was asked about and said nothing of. Effort is now recorded with every request (`transport.effort`).

| run | requests | USD | statements | applied | agrees | refused | dropped | note only | asked, no statement |
|---|---|---|---|---|---|---|---|---|---|
| H4 Bakopy run 2 (medium) | 13 | 0.6143 | 176 | 42 | 4 | 21 | 88 | 21 | 30 |
| H4 Marcówki run 2 (medium) | 12 | 0.7475 | 139 | 35 | 11 | 9 | 59 | 25 | 31 |
| H5 Bakopy run-high | 9 + 2 unlogged¹ | 1.1690 | 174 | 41 | 7 | 16 | 85 | 25 | 13 |
| H5 Bakopy run-fixed | 12 | 1.8730 | 230 | 47 | 8 | 23 | 105 | 47 | 25 |
| H5 Bakopy **run-final** (delivered) | 14 | 2.4098 | 224 | 46 | 8 | 22 | 102 | 46 | 21 |
| H5 Marcówki run-fixed | 18 | 1.8751 | 199 | 28 | 19 | 8 | 93 | 51 | 25 |

¹ run-high's description had its own transport, which the exchange log did not wrap; its two turns are in `check-turns.json` and the ledger (0.506 USD). Fixed after that run (the description's transport is wrapped).

What the trace showed on H4 run 2 before anything was changed: the two 550 px elevation thumbnails were sketched and shown to every look, and all 21 of their statements were registered to no side; the half-wall glazing was stated by three readers and refused twice; the pergola was stated twice and had no operation; no answer named a post.

## 2. Feature checklist (Bakopy, from the source pictures)

Sides by the model's registration: LEFT = the long bedroom elevation, RIGHT = the garden elevation with the wing gable, FRONT = the garage gable and entrance, REAR = the porch end and main gable. Full per-window list: `scratchpad/stageH5/checklist-h4run2.md`.

| feature (where) | H4 run 2: mentioned? (quote) | operation then | applied then | H5 run-final |
|---|---|---|---|---|
| glazing of the wing gable, about half that gable wall, 2.80 × 4.78 m (plan "280/478"), RIGHT x 740–870 | yes — metric read `"280/470" … "living room side glazing"`; sketch `GLAZED_WALL`; description "gable with a glazed wall"; review "the large glazed gable end of the wing is missing" | UPDATE_OPENING | **no**: ABSORB_OUTSIDE_SHAPE (the model's 2.80 × 0.70 strip stood 0.27 m past it; the 0.70 is the local recogniser's 70-or-170 tie for the print) | **built**: 2.59 × 4.38 m from 0.08 m, raked head 4.38 → 2.83 m, glazed (rules 2 and 5). The run-high description read the print right: "the large glazing (plan 280/478)" |
| post at the porch corner merging into the eaves/frame line, REAR x 259–268 | **no** answer names a post | none | no | sketch now draws it (`POST`, from run-high on); the pergola built from the description stands its posts there |
| post at the entrance recess under the garage gable (the frame's leg running down) | no | none | no | the description named "a slatted timber screen between posts closing the side of the entrance recess"; built as a 2.69 × 1.66 m post-and-beam frame (2 posts) — posts right, **type wrong** (slats, not beams overhead) |
| timber pergola over the garden terrace, RIGHT x 925–1060, end-on on REAR | yes — description "a pergola"; review "The rear terrace pergola … not modelled" (family PERGOLA) | **none** (UNSUPPORTED) | no | **built**: ADD_PERGOLA from the description, 6.31 × 2.95 m, top of beams 2.74 m, 2 posts, 11 beams between, against the wing's wall (rule 3) |
| vertical timber slats / louvres, RIGHT x 185–280 | as a timber finish zone only | SET_FINISH | flat timber | sketch draws a `FRAME` (no consumer); finish timber as before |
| timber panels between openings, LEFT | yes (sketch) | SET_FINISH | yes | yes |
| openings on registered sides (13 drawn) | yes (sketches) | UPDATE/ADD_OPENING | 8 built or agreeing | 7 (the gable glazing included); the LEFT end door and the REAR porch glazing stay NO_HOST_WALL |
| overall L, 15.00 (+0.50) × 21.25 m, pitched roofs, 2 stacks | yes (metric read) | outline | yes | unchanged: outline 14.92 × 21.25 m |

**Core finding.** The API did mention the half-wall window and the timber pergola, in three and two answers; the analyzer refused the one (an over-strict absorb rule, then a door fill under a raked head) and had no operation for the other. The post was not said until the sketch prompt named posts and the depth was raised. Higher depth made the readers *say* more and read better (the print 280/478 read right; 10–12 module statements instead of 2; posts and frames drawn); what reached the model changed only where a rule changed.

## 3. Depth and resolution

Effort is per role in the runner (`--effort-<role>`, `--model-<role>`, `--max-tokens-<role>` for metric, sketch, check, describe, outline) and the transport takes every level (low…max).

| run | metric | sketch | describe | checks | describe stated → kept | sketch draws POST/FRAME/PERGOLA | openings built/agree of 13 | glazing / pergola / post | quality | USD |
|---|---|---|---|---|---|---|---|---|---|---|
| H4 run 2 | Opus medium | Sonnet medium | Sonnet medium (check transport) | Sonnet medium | 5 → 3 (2 SET_MODULE, 1 roof) | 0 | 8 | no / no / no | RECOGNIZABLE_PARTIAL | 0.61 |
| run-high | Opus high | Sonnet high | **Opus high** | Sonnet high | 14 → 12 | 1 POST | 8 | refused at the fill / no op / drawn | NEEDS_EVIDENCE (1 KEY open) | 1.17 |
| run-fixed | Opus high | Sonnet high | **Opus xhigh** | Sonnet high | 15 → 12 (ADD_PERGOLA rolled back: 0.29 m into a wall) | 5 POST, 1 FRAME | 6 | gate undecided / rolled back / drawn | NO_IMPROVEMENT (1 KEY open) | 1.87 |
| **run-final** | Opus high | Sonnet high | **Opus xhigh** | Sonnet high | 18 → 14 (2 ADD_PERGOLA kept) | 2 POST, 2 FRAME, 1 PERGOLA | 7 | **built / built / posts built** | BUDGET_OR_ROUND_LIMIT (0 KEY, 2 minor open) | 2.41 |

Honest reading: depth raised what the description states (5 → 14–18) and how well it reads prints; it did not by itself change what was built — run-high and run-fixed were not better models than H4 run 2 (one KEY difference open each, openings no better). The gains in run-final come from the rules. xhigh against high on the description: 15–18 statements against 14, at about twice the cost (0.96–1.49 against 0.51 USD); I kept xhigh for the delivered run because it proposed the pergola, but a run at high with ADD_PERGOLA offered was not made, so whether high would propose it is not measured.

Resolution: the page's largest variants are already used for elevations (1280 px) and the section (1138 px); the plans are 853 px; the renderings are 800 × 600 and their resolution-convention originals (`__11289`, `__11290`) answer 404 — there is no larger copy. The gallery's 1600 px pictures are interiors and a colour variant (white render), not the delivered exterior; one 1600 × 900 front rendering of the main variant exists. Not done: preferring that larger front rendering. What was done: the two 550 px elevation copies are no longer sent (rule 1), and every rendering the structure read has (three, not two) reaches the description and the checks.

## 4. The rules

1. **ADR-H5-1 — a smaller copy is not sent again** (`consult/smaller-copy.ts`). Luminance grids, normalised correlation ≥ 0.90 over small re-crops, proportions within 8 %. Measured: copies 0.977 and 0.990; different elevations of one house ≤ 0.830; no false copy on Marcówki. Used for the sketches (recorded `ELEVATION_COPIES_NOT_READ`) and the pictures of the description and the checks. Test: `smaller-copy-h5.test.ts`.
2. **ADR-H5-2 — an opening mostly within the new shape is absorbed** (`ABSORB_MIN_INSIDE_SHARE` 0.6); the part outside is named. Test in `correct-v35416.test.ts` (92 % absorbed, 56 % refused).
3. **ADR-H5-3 — ADD_PERGOLA** (registry 1.13.0): posts, outer beam, ledger on the host wall, beams between, one open PERGOLA assembly of linear solids; plan rectangle from two registered elevations at right angles; inner edge snapped to the host wall's face; an end read up to 0.6 m past a wall across its run put on that wall's face (the first live pergola stood 0.29 m in the main body's wall); sections and spacing ASSUMED. Offered to the description (item e) and the review; a pergola the sketch draws on two adjacent sides is paired into one (`pergola-pairs.ts`); on one side only it stays named. The sketch prompt (elevation-sketch/3) names posts, pergolas and slat frames. Tests: four in `correct-v35416.test.ts`.
4. **ADR-H5-4 — along its wall the plan outranks an elevation sketch** (independent Marcówki test: openings moved 0.20–0.26 m off the plan). A sketch's update of an opening whose offset and width the plan gave keeps the plan's interval when both ends are within 0.4 m; sill, head and kind are applied; `planKept` is recorded. Test in `correct-v35416.test.ts`.
5. **ADR-H5-5 — a glazed opening under a raked head is glazed, not refused.** The model's door fills take level heads only; a GLAZED_DOOR/DOOR reading with a raked head is cut as drawn and filled with a window unit (`rakedFill` recorded). Test in `correct-v35416.test.ts`.
6. **Prompts**: no change is asked in prose (the check and the description are told an observation reaches nothing; describe prompt 1.3.0); every rendering the structure read had is shown (`CHECK_PERSPECTIVES` 3).

## 5. Second measure: the independent Marcówki checklist (34 OWNER points)

Marcówki run-fixed (same settings as run-final, H5 rules except the pergola end snap), scored with the tester's `checklist.py`: **24 of 34** — against 21 (the tester's from-scratch run) and 20 (H4 run 2). Gained: 02 front frame lined in timber (SET_LINING stated), 05 dark render in line with the balcony end, 26 garden terrace as a deck, 27 all exterior openings within 5 cm of the plan (rule 4). Lost against the tester's run: 13 — only two of the three triangular glazings remain: a sketch removal of the second rear one (`opening-1-rear-6-1`) was applied although the last look disputed it (`APPLIED_REVIEW_DISAGREES`) — the tester's point (iii)(b), not fixed in this stage. Still failing: 11 (front balcony soffit), 14/15 (balcony doors in the triangles: the description stated BALCONY_DOOR modules but no transom), 18, 23, 29, 30, 32, 33.

## 6. Deliverable (scratchpad, not committed)

`/tmp/claude-0/-home-user/5eccf0e3-4ef3-5405-aafb-08cd5094f39b/scratchpad/stageH5/bakopy/deliverable/`: `delivered-model.json` (sha256 `b5de2fd46676af945314c9d3e9edc1758bd08a41d661526844d6071338801a20`, the run's own `modelSha256`), `delivered-scene.json` (`4aa9bc262d1ead7f53bb08f4980135c9b3d1305d46bb182b4312e3d5b80996eb`), `SHA256SUMS`, `check-front-left.png` and `check-rear-right.png` (H4's cameras), `run-record/` with the information trace. The check renders show the tall raked glazing in the wing gable and the pergola over the garden terrace; the front shows the post at the entrance recess.

## 7. Not done, or not verified

- The LEFT end glazed door and the REAR porch glazing stay unbuilt (NO_HOST_WALL): the elevation's registration and the plan's walls disagree there; not investigated.
- The slat screen at the entrance is built as a pergola-type frame (no operation for a slat screen); the sketch's `FRAME` and lone `POST` elements still have no consumer.
- A sketch change the last look disputes is still delivered (Marcówki item 13).
- The local recogniser's 70/170 tie for "478" is left UNRESOLVED; the metric read's 470 is not used for the opening's height.
- Run-to-run variance is large (openings built 6–8 of 13 at the same settings); one run per setting was made.
- The larger front rendering (1600 × 900) is not preferred over the 800 × 600 one.

## Tests

`npx tsc -p tsconfig.json --noEmit` clean; `npx vitest run packages/analysis-service` 72 files, 922 tests passed.
