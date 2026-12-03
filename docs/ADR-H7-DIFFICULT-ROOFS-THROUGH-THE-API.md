# ADR-H7 — Difficult roofs through the API: dormers on any model, the roof form asked part by part, one roof with its inserts

Status: accepted (stage H7). Evidence: `stage-reports/artifacts/v3620/STAGE_H7.md`.

## Context

The OWNER: "zrób jeszcze dwie iteracje generowania domów z różnymi trudnymi dachami, aby API dobrze opisywało, a
analizator odpowiednio dopasowywał — pewnie jakieś jaskółki lub różne poziomy". Four public ARCHON houses with roofs
the earlier houses did not have (a wall dormer over an entrance, hip roofs with valleys, dormers on hips, lower roofs at
another level) went first through the analyzer alone, then through the link with the description step. The differences
between the publisher's pictures and the delivered roofs were traced to their causes (the information trace's roof
section). Every decision below is a general rule with a regression test; no house is named in runtime code.

## Decisions

1. **ADR-H7-1 — ADD_DORMER (registry and executor 1.16.0).** A dormer is stated on the elevation of the side it faces:
   picture, box (the cheeks' outer faces; its own apex; its OWN eaves), `dormerType` GABLE | SHED | FLAT, `front`
   FLUSH | SET_BACK, `glazed`. It is executed on ANY model — until now a dormer had one consumer, the drawings' solver's
   rebuild (ROOF_FEATURE), so a body built from a read (massing) refused every dormer
   (ROOF_FEATURE_NEEDS_LOCAL_REBUILD) and the description had no operation for one at all. The host is the slope falling
   towards that side over the box's run; a legacy gable is first restated as its two planes, one roof
   (`model/roof-join.ts restateLegacyGable`: the same surfaces). The model's own rule lays it out (`createDormer` →
   `layoutDormer`): the hole, the front wall, the cheeks, its roof dying into the slope along valleys; the host roof's
   assembly holds the dormer and its cut (`dormerIds`). Bounds shared with the drawings' path (`ROOF_FEATURE_BOUNDS`):
   ≥ 0.8 m, ≤ 60 % of the eaves, own pitch 12–70°, ridge ≥ 0.15 m under the host's, hole inside the slope, no other roof
   opening there, the source gate on the roof band. Offered to the description (`DESCRIBE_OPERATIONS`) and the checks.
   A reviewer's ROOF_FEATURE on a model built without LOCAL is stated to the executor as ADD_DORMER (the same picture,
   box and the roof rows it gave).
2. **ADR-H7-2 — the roof is its own height datum (`eavesY`, `ridgeLineY`).** An elevation registered without heights
   (its ground row missed the terrain datum — the commonest refusal of roof windows in the live runs) places a roof
   element (ADD_DORMER, ADD_ROOF_WINDOW) between the model's eaves and top of that slope, by the share of the rise its
   rows give. The rows must draw a rise the registration's own horizontal scale agrees with (within 1.33×): rows of
   another roof, or of another scale, are refused (ROOF_ROWS_DISAGREE), never stretched.
3. **ADR-H7-3 — a narrow cross gable is a wall dormer.** A "cross gable" no wider than 60 % of its facade whose own eaves
   stand on the main roof is a wall dormer (the Polish "jaskółka" over an entrance, even over a bay that projects a little
   in the plan): the reviewer's ROOF_FEATURE CROSS_GABLE is bound as a GABLE_DORMER with a FLUSH front, and the check
   prompt says so (consultant prompt 0.10.0). The structure read's CROSS roof regions of that size (form-read/3) are
   built the same way on a LOCAL model, before the description, through the same rebuild (`wallDormersOfStructure`) —
   by the read's own shares (span; eaves and ridge as shares of the main rise), with no invented window. A wider one
   still has no consumer and is named.
4. **ADR-H7-4 — the description asks for the roof part by part (describe prompt 1.6.0).** Step b3: every roof part the
   pictures show — form (gable, hip, half-hip, shed, flat), the body it covers, ridge and eaves LEVEL with the main
   roof's or LOWER — and every dormer, counted per slope on the elevation it faces, each one the index lacks an
   ADD_DORMER. What the model holds otherwise and no describing operation can state goes into one `ROOF FORM`
   observation, kept on the record (the information trace's roof section lists it).
5. **ADR-H7-5 — the element index states the roof form (index 1.3.0).** A roof with its eaves and ridge heights; each
   plane with the side it falls to and its creases; each roof of planes (ROOF assembly) with its planes, eaves and
   ridge heights, hips, valleys and dormers; each dormer (type, slope, run, heights). The dormer's own planes are the
   dormer's, not planes to describe apart.
6. **ADR-H7-6 — one roof with its inserts.** A dormer's own roof answers with the host roof's id in the compiled scene
   (one roof: hidden, picked and isolated as one); the host's module lays its rafters and battens and lines its valleys
   (a valley sheet by catalogue when the host stated none); its local roof assembly never gets a module of its own
   (`assignRoofAssemblies`). The viewer takes a dormer's front, cheeks, opening and window with the roof
   ("Bez dachu": the bundle's "part of dormer" relation, `Visibility.isDormerPart`). Hip cappings: the ridge's capping
   runs down every hip of a roof of planes (`compilePlaneRoofAssembly`).
7. **ADR-H7-7 — closure.** A hip's side plane comes down to an end wall's corner and no further: a wall meets only the
   planes that stand over a stretch of it (the false GAP that rolled back a whole hipped massing body); a dormer's walls
   stand on the roof and are not an attached body's party face.
8. **ADR-H7-8 — body arbitration 1.7.0.** A LOCAL body whose outline every printed overall dimension confirms, with
   nothing about the plan against it, is not replaced for statements about one side or one height when the other body
   would lose any detail (openings, terraces, rooms): those statements stay open, to be corrected on LOCAL's body. (The
   coordinator's Bakopy run on the merged code lost three openings, the raked glazing and a terrace on this switch.)

## Not decided here

A cross gable or a wing wider than a dormer on the main walls (no consumer on a LOCAL model), a lower roof at another
level that the plan outline does not split off (massing takes at most two rectangles), curved (eyebrow) dormer roofs,
swept eaves, decorative gable trusses.
