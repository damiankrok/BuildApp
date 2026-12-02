# ADR v3.60.0 (stage H4): the reader describes, the analyzer places

Status: accepted. Answers the OWNER's brief of 2026-12-02 after stage H3: "trzeba zrobić modułowość: API opisuje dom w odpowiedni sposób i analizator wstawia odpowiednie elementy o odpowiednich wymiarach w miejsca wskazane przez API … z API nie poprawiaj ręcznie, tylko poprawiaj komunikację między nimi … ma działać uniwersalnie." Measured in `stage-reports/artifacts/v3600/STAGE_H4.md`.

Four rules of the reader ↔ analyzer communication. None names a house; each has a regression test.

## 1. A description step (`MODEL_DESCRIBE_SYSTEM`, `wiring.describe`)

**Why the reader never proposed a module.** Read from the recorded exchanges of the five live runs before this stage:
- The only step that could propose SET_MODULE, SET_LINING, SET_TERRACE or a relation is the model CHECK. Its prompt opens "You never describe or rebuild the house; you report specific differences", allows a proposal "only for a defect you are sure of … at most one per defect", and ends "do not propose the description of a whole house". What a window IS is not a difference between the drawings and the model's views, so it was never said. The operations were offered; the question that needs them was never asked.
- No perspective rendering reached the reviewer (rule 2), so SET_LINING — the one operation only a perspective can state — had no picture to stand on.

**The rule.** One more request, before the checks, with its own question: the geometry stands; walk the MODEL ELEMENT INDEX and say what each element IS as a source picture shows it —
- every exterior opening and rooflight: SET_MODULE;
- every pitched roof: SET_ROOF_MODULE;
- every terrace: SET_TERRACE;
- a balcony's underside, a gable frame's inner faces, a flat roof's edge band, a recess's wall face, where a perspective shows them: SET_LINING.

One proposal per element found in a picture; a field the picture does not show is left out; an element not found is named in `notChecked`, never guessed.

**Every element is accounted for, by id.** The first live descriptions named three elements of fifty and wrote "side windows", "rooflights" in `notChecked`. A description that leaves an element out says nothing about it, and nobody can tell "not found" from "not looked at". Each exterior opening, rooflight, terrace, balcony, gable frame and pitched roof of the index must be described by a proposal, or listed in `checked` (it already is what the picture shows), or in `notChecked` — by its id. An answer that leaves ids out is asked for once more with those ids (`unaccountedOf`, the same once-only re-ask as a review that omits its verdicts); the second answer stands.

**Finishes are not restated here.** The first version of this step also stated each side's finish zones. On the first live run it stated two zones of a side whose elevation reading had laid three; as a reviewer's finishes they replaced them, the side lost its timber, and the next look disagreed with all three. A side's finish zones are one reading of one elevation (rule 3); `DESCRIBE_OPERATIONS` is SET_MODULE, SET_ROOF_MODULE, SET_TERRACE, SET_LINING. A consequence, named: `SET_FINISH.alignTo` — the stated relation of v3.58.0 — has no reader that states it in practice; the finish-line rules of the delivery (`tidyFinishRegions`) hold the edges geometrically. The answer is the same typed review, so it goes through the same parser, validator, executor and gates. Only the describing operations (`DESCRIBE_OPERATIONS`) are taken from this step: a difference of place or size it volunteers is not applied there.

The reader says WHAT; the model already holds WHERE and HOW LARGE; the catalogue (`model/modules.ts`, `ROOF_ASSEMBLY_CATALOGUE`) and the compiler make the element. That is the division the OWNER asked for.

Off by default (`wiring.describe`): it is one more paid request, and a recorded consultation without it must replay as it was. The research runner turns it on with `--describe`.

## 2. The reviewer is shown the perspectives

The list of source pictures was made once, by whoever asked first. The body arbitration asks before the structure read has chosen the page's perspective renderings, so every later look got the list without them. The list is now made again when the chosen perspectives change; they are appended, so earlier picture numbers do not move.

## 3. One facade reading is one observation (executor 1.13.0, sketch proposals 1.8.0)

Two defects kept a gable's finishes from arriving (stage H3):
- a side with ANY finish region got none of the sketch's zones ("not laid twice"), so a gable wall that carried nothing stayed bare because the ground-storey wall under it was painted;
- each zone travelled as an observation of its own, and the finish consumer replaces what a wall face carries per observation: on one wall the last zone replaced the ones before it.

Now the SET_FINISH proposals of one transaction that are read on the same picture are consumed together — each is applied as the zones of the earlier ones plus its own, on the model without what those earlier ones laid — so the consumer partitions the face among them. A sketch's zones share one group. What is "not laid twice" is decided per WALL FACE: for a sketch's zones, a face that already carries regions keeps them exactly; only when every wall of the side is painted is nothing proposed. A reviewer's or the description step's finishes still replace what the faces they speak for carried: that reader looked at the model and states the side's zones.

## 4. An elevation is registered at the side's silhouette (executor 1.13.0)

On four live runs one elevation failed on the analyzer's body with the same numbers — eaves and ridge both about 14 % too high at the scale the side's walled length gives — one scale error. The scale was taken from the walls that FACE the side. An elevation draws the house's silhouette: everything standing in its outline, the legs of a gable frame and a return wall among them, and a reading that gives "the drawn wall ends" gives those.

Where the walls' own length fails with AXIS_MISMATCH and the silhouette (`silhouetteRange`: exterior walls of every side and wall panels) is longer by at least 0.2 m, the registration is tried at the silhouette's length. It stands only if the model's eaves (or its ridge) then land on the drawn rows: the same test as ever, at the other length. A side whose walls register is registered as before.

## 5. The module decides the unit's family (executor 1.13.0)

On the first live description the reader stated a two-pane sliding unit on a floor-height glazed opening: `SLIDING_HS`, sashes SLIDING and FIXED — what the pictures show, and the module the hand-audited showcase holds on that opening. It was refused: "module SLIDING_HS cannot fill a door". The catalogue makes a lift-and-slide door a WINDOW unit; the analyzer had filled the opening with a door. The reader described; the analyzer could not place.

Where the stated module is a window's in the catalogue and the element is a door (never a garage door), the opening is cut again as it stands — same wall, offset, sill, width, height and head — and filled with a window unit that carries the module. Bars are placed as stated; where only the sashes are named the panes are equal, and the record says that is assumed. A door's own module still goes on the door.

## 6. A pixel is measured for the smallest zone it lies in (appearance consumer 1.3.0)

A finish class's colour is the median of the source's pixels inside its outlines. A light-render zone drawn round a whole facade was measured over the dark panel, the timber field and the glazing drawn inside it; on one live reading the wall's own material — every unpainted wall of the house — came out dark grey (`#6a6b66`), on the others near white. The consumer already paints by "larger first, a smaller one inside wins"; the measurement now follows the same rule: the smaller zones of other classes in the same observation are left out of a region's sample. Replaying that reading: `#ebebe9`.

## Not done, named

- **A balcony operation** (add, move, remove) was not made. It needs a host wall or a gable recess, a level, a depth the elevation does not give, and a measure against the source; done in a hurry it would be a guess with an id.
- **Removing a chimney**, a roof over a terrace, a railing, a plinth: no operation (see STAGE_H4.md).
- The description step states what it sees on one look; nothing reviews a module against the source afterwards (SET_MODULE's measure is the model taking it). A wrong module is a wrong statement kept.
