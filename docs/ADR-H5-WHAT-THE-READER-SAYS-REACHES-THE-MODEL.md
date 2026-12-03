# ADR-H5 — What the reader says reaches the model

Status: accepted (stage H5). Evidence: `stage-reports/artifacts/v3600/STAGE_H5.md`.

## Context

The OWNER, on the first house delivered through the link: windows and sizes are wrong;
on one side a window takes about half a wall, a post merges into the thick facade
frame line, and the timber construction is missing. The question was whether the API
says these things and what the analyzer does with what it says. The information
trace (every request, every statement and its fate) answered it on the recorded run:
the readers named the half-wall glazing (the sketch, the description and the review
all did) and the pergola (the description and the review), and the analyzer refused
or had no operation for each. Nothing named the post as such.

## Decisions

1. **ADR-H5-1 — a smaller copy is not sent again.** The page gives each elevation
   twice (1280 px and a 550 px thumbnail of the same drawing). Both were sketched and
   both were shown to the description and the checks; the thumbnails' readings were
   registered to no side (21 statements NOT_REGISTERED, two paid sketches). A picture
   whose luminance grid correlates ≥ 0.90 with a larger picture of the same proportion
   (± 8 %, re-crops of up to 6 % per side tried) is a copy and is skipped, recorded as
   `ELEVATION_COPIES_NOT_READ`. Measured on both houses: copies 0.977 and 0.990,
   different elevations of one house at most 0.830; no false copy on the second house.
2. **ADR-H5-2 — an opening mostly within the new shape is absorbed.** The model's
   strip window (its height a misread print) under the gable glazing the elevation
   draws was refused as `ABSORB_OUTSIDE_SHAPE` for standing 0.27 m past the glazing's
   edge, and the glazing was lost with it. An absorbed opening is taken when at least
   60 % of its own area lies within the new shape (tolerance included); the part
   outside is named in the record. Less is another opening and is refused as before.
3. **ADR-H5-3 — ADD_PERGOLA.** The model package already held pergola assemblies of
   linear solids; the registry offered no operation, so the reviewer reported the
   pergola as UNSUPPORTED twice. `ADD_PERGOLA` (registry 1.13.0) builds posts, an
   outer beam, a ledger on the host wall and the beams between, as one open PERGOLA
   assembly. Its plan rectangle is the metres of two registered elevations at right
   angles (face-on run and top; the adjacent side's depth), never an estimate; the
   inner edge is snapped to the host wall's face it was found against; sections and
   spacing are display assumptions marked ASSUMED. It is offered to the description
   (the one adding operation of that step) and to the review.
4. **Depth is a per-role setting and is recorded.** The transport takes every
   provider effort level (low…max); the runner sets model, effort and token budget
   per role; every request records its effort. Whether more depth helps is measured,
   per run, against the feature checklist (STAGE_H5) — not assumed.

## Not decided here

The local recogniser read the glazing's printed height as 70 or 170 (a tie) where the
print says 478; the head is already UNRESOLVED and no rule was changed for it. The
metric read gave 280/470 for the same label; reading a height from the metric read
into the opening is left for evidence on more houses.
