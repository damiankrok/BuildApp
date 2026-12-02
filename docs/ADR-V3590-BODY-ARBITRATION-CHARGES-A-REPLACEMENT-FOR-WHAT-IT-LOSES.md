# ADR v3.59.0 (stage H3): the body arbitration charges a replacement for what it cannot lay again

Status: accepted. Body arbitration 1.6.0 (`packages/analysis-service/src/consult/body-arbitration.ts`). Measured in `stage-reports/artifacts/v3590/STAGE_H3.md`.

## What happened

Stage H ran one page twice through the live reader (`stage-reports/artifacts/v3580/STAGE_H2.md`). The offline analyzer's body (LOCAL) held 2 storeys, 13 rooms, a stair, 2 balconies, 22 openings. In the first run the left elevation registered on neither body, was set aside, and LOCAL stood. In the second the same elevation registered on the body built from the plan outline and the elevations and not on LOCAL: one contradiction against none, `REPLACED_BY_SOURCE_BODY`. The delivered house had one storey, no room, no balcony.

The arbitration (1.1.0 – 1.5.0) counted contradictions. It did not count what the other body is: a shell — the walls of one storey and a roof. No operation of the correction registry lays a storey, a room, a stair or a balcony on it afterwards (`UNSUPPORTED_FAMILIES`: INTERIOR, BALCONY). So one reading of one picture decided what the house is, and what it cost was not on the scale.

## The rule

**A replacement is charged for what it cannot lay again.**

1. What each body holds is counted (`holdingsOf`): storeys, rooms, stairs, balconies, openings, rooflights, chimneys, terraces. A kind a listed operation lays on a body afterwards is RELAYABLE (`RELAYING_OPERATION`: ADD_OPENING, ADD_ROOF_WINDOW, ADD_CHIMNEY, SET_TERRACE): losing it costs a correction. A kind no operation lays — a storey, a room, a stair, a balcony — is lost for good.
2. Where the replacement loses nothing for good, the decision is exactly the one before (rules 1.1.0 – 1.5.0 are unchanged, now in one pure function, `decideBodyArbitration`).
3. Where it does, the evidence against LOCAL's body must be corroborated:
   - a statement about the PLAN the lost content stands on — a printed overall dimension the body's outline contradicts, or the structure agreed across the elevations (the form) — is enough alone, as before. Rooms traced on an outline of another size, or in a house of another shape, are not facts to keep;
   - a statement about ONE SIDE or ONE HEIGHT — an elevation that does not register, the page's published height — says a width or a height is wrong, not that the plan's rooms are. It needs a second, independent statement against LOCAL (`CORROBORATION` = 2: a witness and one that corroborates it).
4. Otherwise LOCAL stands, and the statements against it are not dropped: each is returned as an OPEN contradiction (`BodyArbitration.open`) with what it says and what would settle it. The record also carries what each body holds and what the replacement would have lost (`BodyArbitration.loss`), and `refusedForLoss` when this rule is what kept LOCAL.

The number 2 is not fitted to a house. It is the smallest number that is not "one reading of one picture", which is exactly the thing the two runs showed to differ between two readings of the same page.

## A printed dimension is held against the bodies too

Found by the first live run of this stage: the reader read a second overall dimension the earlier runs had not ("1260"). LOCAL's wall rings measure exactly 12.60 m along it; LOCAL's walled box measures 13.59 m, because one return wall stands 0.99 m in front of the outline. The dimension counted against LOCAL — as a statement about the plan, the kind that replaces a body alone.

A printed overall dimension measures the building's outline. Whether its dimension line runs past a wall outside the outline is the drawing's choice. So a body is contradicted by a printed dimension only when NEITHER its whole walled box NOR the extent of its wall rings (`bodiesExtent`) is that long; the row then says which agreed (`bodiesM`). This can only remove a contradiction against a body whose rings are right.

## What this does not do

- It does not carry LOCAL's interior to the other body when that body does replace it. That is still lost, and the record now says how much.
- It does not make an elevation register. In all four live runs on this page the left elevation failed on LOCAL with the same numbers: at the scale the side's walled length gives the picture, the model's eaves and ridge both land about 14 % too high — a scale error, not a height error (both heights fit one scale, at which the drawn walls would span about 2 m more than the side's walls). What the reading's wall ends include that the side's walls do not is not established here. A registration that takes its scale from two heights the model already has, and is accepted only on the picture's own support for the side's openings, is the next step; it is not in this stage.
- It adds no operation. `STAGE_H3.md` lists what still has none.

## Rejected

- **A weighted score of the loss against the count of contradictions.** Any weights would be fitted to the houses at hand. The rule asks one question — is the evidence about the thing that is lost, or corroborated — and has no weight.
- **Never replacing a body that holds rooms.** LOCAL bodies have been wrong in ways a printed dimension and the form show (a 7.83 m front for a printed 9.25 m; flat boxes beside a gable where the sheets show one house under one roof). Those replacements stand: both are statements about the plan.
