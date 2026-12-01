# ADR v3.55.1 — joinery modules with motion, the gable frame as one plate, one ground base

Status: accepted (OWNER, 2026-12-01: "Tak to wszystko tak jak piszesz … śmiało można testować" — on
`docs/PLAN_V355_MODULES_API_FINISHES.md`). Stages A, D and E of that plan; B, C, F, G, H follow.

## Context

The OWNER held APK 1362 against the ARCHON page and named four faults:
- paint ending in jagged steps (stage C);
- stubs a metre long beside the balconies, with odd joints at roof and walls (D);
- a floor that "splits underneath" (E);
- windows and doors that open only through per-house work, not through what the analyzer and the API produce (A, B).

The OWNER asked for one universal pipeline, not hardcoding.

## Decisions

1. **One module catalogue** (`packages/model/src/modules.ts`, catalogue 1.0.0).
   - The eight modules are WINDOW_FIXED, WINDOW_SASH, BALCONY_DOOR, SLIDING_HS, ENTRANCE_DOOR, INTERIOR_DOOR,
     GARAGE_SECTIONAL and ROOFLIGHT.
   - Each module states its hosts, its parameters (sizes come from the opening; the module adds only sashes,
     sections or a rooflight's opening), what the analyzer builds from it, and how it moves.
   - `moduleCatalogText()` is the text the stage-B API contract will hash and send.
   - The catalogue sits in the model package, not `packages/architecture`, because the schema must name its types
     and the model depends on nothing.
2. **Schema stays 1.9.0, additive.**
   - New optional fields: `module` on Window, Door and Rooflight, and `frameId` on a verge end.
   - New validation code: `MODULE_INVALID`.
   - A model without them compiles and exports byte for byte as before: all 129 earlier scenes re-exported
     unchanged, v35423 still `16eb822d…`.
   - The planned 1.10.0 bump with a migration turned out not to be needed. Nothing old changes meaning, so no
     sealed model had to be migrated.
3. **Modules come from what the model states** (`assignJoineryModules`, a general rule):
   - a window opens only where its panes' operations are stated (by the analyzer or its consultant);
   - an undivided pane with nothing stated is WINDOW_FIXED;
   - a door's module follows from its stated usage, its assembly and its host wall;
   - a rooflight is a ROOFLIGHT, CENTRE_PIVOT by the catalogue default.
   Every assignment carries its reason.
4. **The compiler states motion** (`CompiledMesh.motion`, carried into the bundle per mesh):
   - Each opening sash, each leaf with its pane and handle, the sections of a sectional door, and a rooflight's
     glazing is its own mesh.
   - Each such mesh carries exactly one of `rotate` (origin, unit axis, degrees), `translate` (step, travel) or
     `fold` (head, kept share).
   - Opening sashes get a sash ring. Frames never move.
   - The Android viewer plays the motion and infers nothing. The handle-side, "indoors" and pane-from-fact heuristics
     of v3.54.23 are removed: one renderable per motion group, mirrored into the render frame once.
5. **A gable frame is one plate** (`unifyGableFrames`, a general rule):
   - Returns (exterior walls standing in a verge strip at an eave side, uncut) plus the verge board become one
     GABLE_FRAME wall panel.
   - The plate has the same volume: legs as wide as the widest return, from the lowest return's base, and the band
     of the board's width under the cap.
   - The roof compiles no board at that end (`frameId`), only the covering cap.
   - In "Bez dachu" the frame stays whole. No stubs, no seam between leg and board.
   - The closure audit now takes a frame leg as a railing's anchor, measured to the leg's own span. On Marcówki the
     audit gains no finding.
6. **One ground base** (`unifyGroundBase`, a general rule):
   - Ground slabs and PLINTH-edged terraces are deepened to one underside. Tops never move.
   - One PLINTH platform (0.25 m, `mat-plinth`, both display assumptions) lies under the exact union of the pieces',
     ground walls' and ground-standing frames' outlines.
   - The plinth is built only when that union is one simple axis-aligned ring.
7. **The rules run for every analysis** (`applyDeliveryRules`, in `analysis-service/run.ts` before the scene is
   compiled) and for the showcase. `marcowki-c-v35501` is the sealed v35423 through the same function: no rule
   names this house. v35423 stays exported, frozen.

## Not done (named)

- **Stage B**, the API contract from the catalogue: no live run yet. Anthropic hosts cannot take a network secret;
  the OWNER adds `BUILDPLAN_ANTHROPIC_API_KEY` as an environment variable for a new session.
- **Stages C, F, G, H.**
- **Android UI on a device**: NOT_VERIFIED (no device here).
- **Regression on a second and third house** (Bakopy, Ballina): the rules are exercised by the full test matrix
  over every exported scene, but no new delivery of those houses is made in this step.
