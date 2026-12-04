# ADR-H8 — The numeric plan read, its reconciliation with the analyzer's plan, and modular walls

Status: accepted (stage H8). Evidence: `stage-reports/artifacts/v3640/STAGE_H8.md`; contract `docs/ANALYZER_CONTRACT.md` §3.2.

## Context

The OWNER: the API describes in words only; it should give dimensions, proportions and numbers — read the floor plans
(where the walls run, how long and thick they are, where the doors are, which walls are partitions) at a higher effort
— and the analyzer must take ALL of it: accept more kinds of input than the API gives today and connect them to its own
functions that insert modular elements; even walls are modules, placed from stated dimensions, and a window or door put
on a wall breaks the wall there "as if it melts in".

What existed: the metric consultant reads printed dimensions (pixels of their labels and lines) and changes nothing
without a witness; the structure read gives storeys and roofs; the plan skeleton reads partitions and interior doors from
the plan's ink (no API); the describe step states modules by element id. There was no API read of the plan's topology,
no operation that places a wall or an interior door, and the only wall-building path (BUILD_INTERIOR) takes the skeleton
whole. Openings already cut their host wall in the compiler (`wall-compiler.ts`: a closed solid with every opening
really cut) — so the "melting in" exists; what was missing is walls placed from stated geometry.

## Decisions

1. **ADR-H8-1 — the numeric plan read (`plan-read.ts`, `buildapp.plan-read` 1.0.0, prompt `plan-read/1`).** One
   request per storey plan (the analyzer's selected plan for its storey, else that storey's largest floor-plan frame),
   on its OWN transport, at effort `high` (the runner's `--effort-planread`), before any request shows the API what the
   analyzer built. The answer is in metres in the PLAN'S OWN FRAME — x right, y down the sheet, origin at the top-left
   corner of the box of the outer wall faces, its sides the printed overall dimensions (the `anchor`, named in the
   answer) — never in pixels. It states the printed dimension chains, the outer-face outline, every straight wall run by
   its centre line and thickness (EXTERIOR / PARTITION, the rooms it separates), every opening IN its wall (offset from
   the wall's start, width, height and sill where printed, the door's swing, the printed callout), stairs, and rooms
   (name or number, printed area, polygon). Every number is `{v, s, from}` with `s` PRINTED, DERIVED (say which chain and
   pieces), MEASURED, ESTIMATED or UNKNOWN (no number).
2. **ADR-H8-2 — designed around what such a reader does well.** A vision reader reads labels and topology well and
   places pixels badly (the metric read's own ends were its weak part). So the contract asks for printed chains first
   and positions as their running sums, and asks for no pixel at all; the place of the read in the model comes from the
   analyzer's registration, not from the reader. The tool has NO union types (the provider's strict grammar takes at
   most 16): an UNKNOWN number is said by its status, an absent text by an empty string. The strict grammar is still too
   large for the provider, and the transport's existing fallback sends it non-strict; the local parser validates all.
3. **ADR-H8-3 — the read held against itself, by name (`parsePlanRead`).** Refused: no frame (FRAME_UNKNOWN — nothing
   can be placed), an outline whose box is not the frame (OUTLINE_NOT_THE_FRAME), a point outside the frame, a wall too
   short or of no wall's thickness, a partition that meets no wall at either end (WALL_NOT_MEETING), an opening on a wall
   the read does not list, wider than its range, running past its wall's ends (OPENING_BEYOND_WALL — "a door wider than
   its wall") or overlapping another on the same wall, a room polygon that crosses itself or whose area disagrees with
   the area printed in the room (ROOM_AREA_MISMATCH: the polygon is dropped, the printed area kept). Downgraded: a
   DERIVED coordinate across a wall that no printed chain of the read reproduces (± half the wall) is read as ESTIMATED.
4. **ADR-H8-4 — reconciliation, deterministic (`plan-reconcile.ts` 1.0.0).** The read is laid on the storey by the
   ANALYZER's anchor: the plan sheet's axes as the body's own registration maps them (the massing's three mapped points,
   or LOCAL's plan frame of that storey, else its ground plan's — a plan is never re-oriented by the read), and the read's
   box on the box of the storey's exterior walls. That pair of boxes is the frame's witness: within max(0.12 m, 1.2 %)
   AGREED; up to 4 % per axis taken stretched onto the model's (named UNWITNESSED); beyond, DISPUTED and nothing of the
   read is placed. Then each element stands as in `structure.ts`: AGREED with a witness that is not the read (the plan
   skeleton's ink reading, a partition or opening the model holds, the model's exterior wall on that line, the plan
   sheet's own wall ink along the line or its gap at a door, the page's room table for a polygon), DISPUTED where a
   witness says otherwise (the sheet draws no wall ink where the read puts a partition, a solid wall over a door, no
   exterior wall of the model on an exterior line, a room polygon far from the page's area) — not taken, both on the
   record — UNWITNESSED otherwise. The sheet is a witness only where the read was made on the very sheet the body is
   registered with, for that storey.
5. **ADR-H8-5 — what the read may build.** First written with the witnesses as a gate (a partition built only where
   the ink does not contradict it, and on a storey with partitions only where the ink witnesses it); superseded during
   the stage by the OWNER's trust policy (ADR-H8-9): every partition the read keeps after its closure and proportion
   check that no model wall holds (longest first; a true crossing splits the thinner) with its doors, and a door of the
   read in a partition the model holds where the model has no opening within 0.6 m. A "partition" on a line
   the model holds as an exterior wall (a party wall) is that wall. Exterior walls and windows are reported with their
   errors, not rebuilt: the body's outline and the elevation readings stand.
6. **ADR-H8-6 — modular walls (registry and executor 1.17.0, `correct/walls.ts` 1.0.0).** The analyzer's own
   operations, origin PLAN, declared in the registry (`PLAN_WALL_CAPABILITIES`) and never offered to a reviewer (who
   places by pixels): `ADD_WALL` (a centre line in the model's frame, thickness, kind, storey), `UPDATE_WALL`,
   `REMOVE_WALL`, `ADD_DOOR` (a door, passage or window given by its CENTRE in the plan and its width, on a wall that
   stands). Each end of a new wall SNAPS to the wall it runs into within 0.25 m beyond that wall's half thickness: onto
   its centre line with a T junction where the contact is inside it, a CORNER at its end; where the model refuses a
   junction, BUTT, else the end stops at the other wall's face — every choice tried against the model before the patch
   is bound. The height comes from the storey (under the slab of the storey above, the roof's underside on a top storey
   — FOLLOW_ROOF / FOLLOW_ROOF_PLANES — or the interior convention under the eaves on a lone storey; ASSUMED where so).
   A door's offset is the wall's own business (its centre projected on the wall that stands), so a snapped wall still
   holds the door where the plan has it; its leaf's frame is sized to the wall's thickness. The door is a hole
   (`cutOpening`) the wall compiler cuts — the wall breaks there, no second solid: tested by the compiled wall's volume
   being exactly the wall less the opening, closed, and the pieces either side plus the opening summing to the wall.
7. **ADR-H8-7 — the channel is research-wired and versioned.** `wiring.planRead` (OFF by default) with its own
   `planReadModel`; the runner's `--plan-read-live` / `--plan-read-replay` (replayed by the picture's sha256, never by
   position). Versions enter the accepted-revision key (`planRead1.0.0:plan-read/1:1.0.0:walls1.0.0`).

## The OWNER's decisions during the stage (they take precedence over the brief where they conflict)

8. **ADR-H8-8 — ROOFS PART BY PART (the OWNER's decision A; prompt `plan-read/2`, contract 1.1.0).** Roof kind and
   ridge direction are not enough: a house can have roofs over different parts, in different directions, at different
   levels, not touching. The ground plan's request now carries the elevations (the four largest) and a section after
   the plan, and the read lists EVERY roof as its own item: what it covers (outer wall faces, plan frame), kind (GABLE,
   HIP, HALF_HIP, SHED, FLAT, OTHER), ridge direction, eaves, ridge and pitch with the same statuses, and how it meets
   each other roof (JOINED_VALLEY / JOINED_RIDGE / ABUTS_WALL / SEPARATE). A ridge not above its eaves drops the heights
   by name. The reconciliation reports each roof against the roofs the model holds over its footprint (kind, eaves).
   The analyzer builds from it (massing 1.14.0): where the outline is one rectangle and no pair of elevations shows a
   step, a roof the read states over a strip at one END of it that ABUTS a wall of the higher body or stands SEPARATE
   (its eaves lower than the main roof's where both are stated) splits the rectangle there — on the wall the plan draws
   across it within 0.6 m — into two bodies whose roofs are never joined (`separateRoofs`, the composite roof only for
   JOINED); a body no elevation reads on its own takes the read's form and heights (named API_STATED). This is the H7
   gap (a lower roof at another level the outline does not split). Joined roofs keep the composite roof.
9. **ADR-H8-9 — TRUST POLICY for API dimensions (the OWNER's decision B).** API dimensions no longer need a witness
   outside the API before they enter. (1) The reader checks its own numbers by eye in the same request (`selfChecks`:
   pairs of elements, metric ratio against pixel ratio, flagged where they disagree) and gives each wall's rough place
   and each opening's width in the picture's pixels; the deterministic counterpart (`proportionCheck`) holds every
   wall's metres and every opening's width against the read's own median pixels per metre: off by more than 12 %
   (less a 4 px slack) the element is DOWNGRADED (taken, named), by more than 25 % it is refused (DISPUTED) with its
   openings. (2) What remains is taken as API_STATED and VERIFIED by closing it as a house (`closeWalls`): runs within
   3° made orthogonal, wall lines within 3 cm made one line, the exterior walls' outer faces laid on the printed frame
   with up to 5 % misclosure per axis distributed proportionally over the whole read (openings carried with their walls,
   rooms, stairs and roofs with the same map), partition ends snapped onto the wall line they run to within 0.25 m
   beyond its half thickness (a T onto the host's axis). (3) The executor then snaps to the model's walls (ADR-H8-6).
   Every adjustment is recorded (subject, from → to, why). (4) A read that cannot close within 5 % is DISPUTED as a whole
   (CLOSURE_DISPUTED) and LOCAL's geometry stays; a read that does not lie within 5 % of the storey's walled box is not
   placed. The plan skeleton, the sheet's ink, the model's own partitions and the page's room table are kept as SIGNALS
   in the record (AGREED / DISPUTED with the analyzer), no longer a gate: a partition the ink does not show is still
   taken. A wall the model already holds on that line (within 0.18 m across, overlapping half) stays the model's — the
   read's difference is recorded. Not applied in this stage to the metric consultant's resolver (`metric-read.ts`),
   which still hands a changed printed label to LOCAL only with a witness: changing it moves LOCAL's own rebuild on every
   house and was not evaluated within the budget.

## Consequences and limits

- Measured (stage report): Marcówki ground — 9 of 11 showcase partitions within 0–12 cm, exterior openings' widths
  exact, both roofs agree, delivered model byte-identical; Bakopy — 16 of 16 rooms within the page's areas, a missed
  pantry wall and door built; rukoli 4 — the read is right about a garage the massing body leaves out, and is
  therefore not placed. One plan-read/2 answer (Bakopy) was cut off at 32 000 output tokens.
- A storey plan without printed overall dimensions (an attic plan that prints only room sizes) gives a MEASURED frame;
  on the evaluation house it was 18 % off the storey and the read was DISPUTED as a whole — correctly not placed. An
  anchor from the ground plan's printed dimensions for such a storey is not done.
- No house name, coordinate or benchmark answer is in `packages/*/src`.
- Rooms are reconciled, not built (`createRoom` from an AGREED polygon is a next step); stairs are reported.
- Windows and exterior walls from the read are evaluation only; ADD_DOOR can place a window on any wall when asked.
