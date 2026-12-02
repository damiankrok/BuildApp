# v3.59.0 stage H3: the body arbitration weighs what a replacement loses — measured on the live API

Follows `stage-reports/artifacts/v3555/STAGE_H.md` (run H1) and `stage-reports/artifacts/v3580/STAGE_H2.md` (run H2). Same page, same twenty drawings from the byte cache of H1, same runner (`research/source-to-model/v35419/run.ts`) and transport configuration: the metric read and the outline by Opus, the sketches and the review by Sonnet, strict tools, a 5-minute prompt cache, 2 geometry rounds. The key came from the OWNER, read into the process environment only. Pictures are never committed; every run's outputs stay in the scratchpad.

## What changed in the code

Body arbitration 1.6.0 (`packages/analysis-service/src/consult/body-arbitration.ts`; reasons in `docs/ADR-V3590-BODY-ARBITRATION-CHARGES-A-REPLACEMENT-FOR-WHAT-IT-LOSES.md`):

1. **A replacement is charged for what it cannot lay again.** What each body holds is counted. A kind a listed operation lays afterwards (opening, rooflight, chimney, terrace) costs a correction; a kind none lays (storey, room, stair, balcony) is lost for good. Where the replacement loses something for good, it takes a statement about the plan (a printed overall dimension, the agreed form) or two independent statements against the analyzer's body (LOCAL). One elevation that does not register no longer replaces such a body. LOCAL then stands and the statement stays in the record as an OPEN contradiction, with what would settle it. Where nothing is lost for good the decision is unchanged.
2. **A printed overall dimension is held against the body's wall rings too**, not only against its walled box (found by live run 1, below).
3. The decision is one pure function (`decideBodyArbitration`) with 11 unit tests; the record carries `loss`, `refusedForLoss` and `open`.

No operation was added and the correction registry was not touched.

## The runs

| run | how | arbitration | what decided | delivered: storeys / rooms / stairs / balconies / openings | quality | spend USD |
|---|---|---|---|---|---|---|
| H1 (v3.55.5) | live | LOCAL_STANDS | both bodies contradicted | 2 / 13 / 1 / 2 / 22 (no correction delivered: the defect fixed in v3.58.0) | RECOGNIZABLE_PARTIAL, 2 open (0 KEY) | 0.753992 |
| H2 (v3.58.0) | live | REPLACED_BY_SOURCE_BODY | LOCAL 1 contradiction, the other body 0 | 1 / 0 / 0 / 0 / 14 | UNSUPPORTED_OPERATION, 9 open (1 KEY) | 0.813702 |
| H2 replayed, old rule | 0 USD replay of H2's exchanges on the unchanged tree | REPLACED_BY_SOURCE_BODY | the same; the same three revisions as the live run | as H2 | as H2 | 0 |
| H2 replayed, 1.6.0 | 0 USD replay of the same exchanges | **LOCAL_STANDS, refusedForLoss** | the replacement would lose 1 storey, 13 rooms, 1 stair, 2 balconies on one statement about one side | 2 / 13 / 1 / 2 / 21 | not reviewable in a replay (the recorded review looked at the other body) | 0 |
| H3 run 1 | live, 1.6.0 (rule 1 only) | LOCAL_STANDS | both bodies contradicted (LOCAL 2, the other 1 after one elevation set aside) | 2 / 13 / 1 / 2 / 21 | RECOGNIZABLE_PARTIAL, 1 open (0 KEY) | 0.691001 |
| H3 run 2 | live, 1.6.0 (rules 1 and 2) | LOCAL_STANDS | both bodies contradicted (LOCAL 0, the other 1 after one elevation set aside) | 2 / 13 / 1 / 2 / 22 | RECOGNIZABLE_PARTIAL, 3 open (0 KEY) | 0.730503 |

- **Spend of this stage: 1.421504 USD** over 24 requests (two live runs). The ledger outside the repository stands at **2.989198 USD** over 51 requests, no open reservation; its ceiling was raised from 8 to 16 USD on the OWNER's word. The stage's cap was 14 USD.
- Durations: run 1 1519 s, run 2 1122 s; a replay about 12 minutes alone.
- Two further starts ended before any request (0 USD): one stopped by hand, one failed at once on a set-up fault of the working copy (the recogniser's untracked model files were not in it).

### What is and is not measured about the rule

- **Measured:** on the exchanges of the one run in which the old rule replaced the body (H2), the new rule keeps LOCAL, at 0 USD, and the old rule on the same exchanges reproduces the replacement revision for revision. That is a like-for-like comparison of the code.
- **Not measured live:** in neither of the two new live runs did the new refusal fire. In both the other body was itself contradicted, so LOCAL stood by the rule that existed before (1.1.0). The reading that made H2 — the other body uncontradicted — did not recur in two runs.
- So the frequency is: LOCAL stood in 3 of 4 live runs under the rule each ran with; with 1.6.0 it stands on all four sets of exchanges (the fourth by replay). Four runs of one page are not a rate.

### Run to run, the same pictures

The left elevation fails on LOCAL in all four live runs with the same numbers: at 0.01463 m/px (the left side's 12.60 m across the drawn walls) the model's eaves at 4.64 m land on row 258 against the drawing's row 296, and its ridge at 7.95 m on row 32 against row 101. Both heights are about 14 % too high at that scale and both fit one other scale (0.0170 m/px, at which the drawn wall ends would stand 14.7 m apart, 2.1 m more than the side's walls). That is one scale error, not two height errors: the sketch's wall ends span more than the walls the model counts on that side. What they include is not established here.

What differs between runs is the other body and the rest of the reading:
- the other body's ridge: 7.65 m (H1), 8.02 m (H2), 7.84 m (run 1); its eaves 4.56 m (H1), 4.92 m (run 2);
- the rear elevation: read and MIRROR_CONTRADICTED on LOCAL in H1 and run 1, absent from the registrations in H2 and run 2;
- a second printed overall dimension, "1260", read in run 1 only.

## Live run 1 found a second defect: a printed dimension held against the wrong extent

Run 1 read "1260" (12.60 m) as an overall dimension. LOCAL's wall rings measure exactly 12.60 m along it. LOCAL's walled box measures 13.59 m, because one return wall stands 0.99 m in front of the outline. The dimension was counted against LOCAL — as a statement about the plan, the one kind that under rule 1 replaces a body alone. Had the other body been uncontradicted in that run, the house would have been replaced on a dimension LOCAL in fact agrees with.

Fixed as rule 2. Replaying run 1's exchanges on the fixed tree at 0 USD: the row reads `agrees: true, bodiesM: 12.6`, LOCAL's contradictions fall from 3 to 2, and the delivered model is byte for byte the live run's (`82e7cb72e029…`).

## What was delivered, against the showcase

The showcase is the model the app ships (`marcowki-c-v35501` at commit bf0f05a1): the analyzer's model through a hand audit, the delivered rules and traced observations. Counted by `holdingsOf` and by the ids of the exterior openings (an opening counts as "the same" when it has the showcase's id, wall, kind and shape and its offset, width, height and sill are each within 5 cm).

| model | storeys | rooms | stairs | balconies | openings | rooflights | chimneys | terraces | finish regions | exterior openings the same as the showcase's |
|---|---|---|---|---|---|---|---|---|---|---|
| showcase | 2 | 13 | 1 | 2 | 22 | 3 | 2 | 2 | 9 | 12 of 12 |
| H1 (LOCAL, nothing delivered on it) | 2 | 13 | 1 | 2 | 22 | 3 | 2 | 2 | 3 | 9 of 12 |
| H2 (replaced body) | 1 | 0 | 0 | 0 | 14 | 3 | 1 | 0 | 5 | 0 of 12 (no id in common) |
| H2 replayed with 1.6.0 | 2 | 13 | 1 | 2 | 21 | 3 | 2 | 2 | 7 | 8 of 12 (1 removed) |
| H3 run 1 | 2 | 13 | 1 | 2 | 21 | 3 | 2 | 2 | 5 | 8 of 12 (1 removed) |
| H3 run 2 | 2 | 13 | 1 | 2 | 22 | 3 | 2 | 2 | 6 | 6 of 12 |

Read plainly:

1. **Keeping LOCAL is the whole gain.** With LOCAL the delivered house is the two-storey house with its rooms, stair, balconies, gable frames and garage; with the replaced body it was a one-storey box. A check render of run 2's delivered scene shows the gable frame, the balcony with its balustrade, the dark band, the garage and the terrace; the same view of H2's scene shows a gabled box with a few openings and a garage door.
2. **The reader's corrections do not bring the house closer to the showcase; on openings they take it further.** LOCAL untouched has 9 of 12 exterior openings where the showcase has them. After the kept corrections it is 8 (and one opening removed) in run 1 and 6 in run 2: the updates the gate accepted moved three openings by 16 – 26 cm away from the hand-audited places, and the three upper-storey gable openings LOCAL has differently from the showcase (one front, two rear; 0.08 – 0.58 m) were brought to the showcase's place in no run — on two sets of exchanges one of the rear pair was removed or widened into the other. The showcase is the reference the OWNER accepted, not a measured ground truth; against it, the corrections are a small net loss.
3. **Finishes:** 5 – 7 regions against the showcase's 9. Two or three SET_FINISH proposals were kept per run, all on the side walls.

## Kept corrections on LOCAL: are they applied and delivered?

Yes, since the v3.58.0 fix. Per run, the stages that report `delivered: true` and what they committed:

| run | sketch proposals kept | committed | not committed, and why |
|---|---|---|---|
| H2 replayed with 1.6.0 | 4 of 27 | 2 UPDATE_OPENING, 2 SET_FINISH | 7 duplicates (4 chimneys, 3 rooflights already there), 4 undecided by the picture (asked in two passes), 2 MODEL_BETTER_SUPPORTED, 4 SET_FINISH with no effect, 1 overhang refused, 1 printed outline off scale |
| H3 run 1 | 4 of 29 | 1 UPDATE_OPENING, 1 REMOVE_OPENING, 2 SET_FINISH | 5 duplicates, 4 undecided (3 by the picture, 1 by the fill; asked in two passes), 3 MODEL_BETTER_SUPPORTED, 1 ADD_OPENING the source does not show, 4 SET_FINISH with no effect, 2 overhangs refused, 1 printed outline off scale |
| H3 run 2 | 6 of 26 | 3 UPDATE_OPENING (one by facade adoption), 3 SET_FINISH | 5 duplicates, 3 undecided (2 by the picture, 1 by the fill; asked in two passes), 2 MODEL_BETTER_SUPPORTED, 1 rolled back on its measure (in both passes), 3 SET_FINISH with no effect, 1 overhang refused, 1 printed outline off scale |

No run proposed SET_MODULE, SET_LINING, SET_TERRACE or a finish with `alignTo`: the sketch channel does not make them and the reviewer did not. The joinery modules in the delivered models (24 – 25) are the delivered rules' own, not the reader's. The delivered models hold no `ALIGN` constraint.

## Differences the reviewer names, and whether an operation exists

Open after the two new live runs:

| difference (reviewer's words, shortened) | run | operation | why it stays open |
|---|---|---|---|
| the front gable's timber cladding is missing; the model shows render there | H1, run 1, run 2 | SET_FINISH exists | reported with blocker NEEDS_EVIDENCE and no proposal. The sketch of the front elevation DOES draw that timber zone, and it is not proposed: see "finish zones" below |
| the left wall's dark render panel is missing | H1 | SET_FINISH exists | the same; in runs 1 and 2 the sketch's dark zone on the left side was proposed and kept |
| a glazed door on the left side | run 2 | UPDATE_OPENING, applied | the reviewer disagrees with the applied update |
| two chimneys where the drawings show one | run 2 | **none** | no operation removes a chimney (NO_PRIMITIVE) |

**No operation at all** (named by a reviewer in H2 or by the sketch channel's own account in these runs):

1. **A balcony** — add, move or remove (`UNSUPPORTED_FAMILIES`: BALCONY).
2. **A storey, a room, a stair** on a body built from the outline (INTERIOR; a storey is made by the body's builder only). On such a body the interior stage lays partition walls from the plan (H2: 8 → 23 walls) and no room.
3. **A gable's recess and its frame** on a body built from the outline. On LOCAL the frame comes from the delivered rule, not from an operation.
4. **Removing a chimney** (ADD_CHIMNEY and UPDATE_CHIMNEY exist).
5. **A roof over a terrace, a canopy, a pergola** (CANOPY, PERGOLA; SET_TERRACE lays the terrace itself).
6. **A railing, a plinth, a band, a gutter or downpipe**: the sketches draw them in every run (5 – 7 elements per run) and no consumer takes them (NO_CONSUMER).

A triangular glazing is not on this list: ADD_OPENING and UPDATE_OPENING carry a raked head. In H2 the reviewer named it together with the recess and the balcony as one unsupported difference; in the runs where LOCAL stood the gables' upper openings exist and differ from the showcase (0.08 – 0.58 m), and no run brought them to it.

### Finish zones on a side that already carries regions (an operation exists, the channel does not use it)

In every run where LOCAL stood, the sketches' finish zones on the front and rear elevations — 7 or 8 zones per run, the front gable's timber among them — end as NOT_PROPOSED: "the side's walls already carry finish regions: the sketch's zones are not laid twice" (`correct/from-sketch.ts`, `finishProposalsFromSketch`). LOCAL carries two regions on the ground-storey wall of the front and one on the rear; the rule is per SIDE, so the gable wall above, which carries none, gets nothing either. This is the reviewer's one difference that stayed open in all three LOCAL runs.

It is not a one-line fix, and it was not made in this stage. Read in the code, not measured by a test here:
- the finish consumer replaces ALL regions of a wall face an observation speaks for (`appearance/consumer.ts`, the `removed` list), and
- the sketch channel sends one zone per SET_FINISH, each its own observation.

So zones of one facade that fall on one wall replace one another instead of sharing it, and a zone laid on a wall LOCAL already painted would delete LOCAL's regions there. The consumer already takes several zones in ONE observation and partitions the wall among them. The step that fits the code as it is: one facade reading is one observation.

## What still separates "paste the link" from the showcase

1. **The showcase is not what the analyzer makes.** It is LOCAL through a hand audit and traced observations. With the API the delivered house is LOCAL plus four to six small corrections, and on the openings those are a net loss against the showcase (table above).
2. **The reader does not correct what LOCAL has differently from the showcase.** The three upper-storey gable openings differ from it by 0.08 – 0.58 m in LOCAL, and no run brought them to it.
3. **Finishes of the gables are not delivered** (the section above).
4. **The side elevations do not register reliably** (one scale error, the same in four runs), and whether the other body is "uncontradicted" turned on that in H2. Rule 1 removes the damage, not the cause. A registration that takes its scale from two heights the model already has, accepted only on the picture's own support for the side's openings, is the next step.
5. **Six kinds of difference have no operation** (list above).
6. **No client reaches the API.** The phone analyses offline; by contract no client holds a key, and no host is configured in this repository. Unchanged since H2.
7. **One page.** Every number here is one house. The recordings of the other houses' runs are not on this machine, so the new rule was not replayed on them; the decision function's unit tests state the cases those houses raised (a printed dimension, the form, two elevations) and they still replace.

## Not verified

- Android was not built or run in this stage; nothing here was seen on a phone.
- Run 1 executed while the workspace packages `model` and `geometry` resolved to a checkout that was being edited. Its exchanges were replayed on the committed tree at 0 USD and gave the same delivered model byte for byte; run 2 and both replays in the table ran on the committed tree.
- The showcase used for the comparison is the one at commit bf0f05a1; later changes to its openings are not in these numbers.
