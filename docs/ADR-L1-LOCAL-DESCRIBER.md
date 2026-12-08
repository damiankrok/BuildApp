# ADR-L1 — The local describer: the analyzer's own readers state what the remote reader stated

Status: accepted (stage L1). Evidence: `stage-reports/artifacts/v3650/STAGE_L1.md`.

## Context

The OWNER (no API access any more): develop the LOCAL analyzer from photos and plans; it should look at the pictures
itself and describe them the way the API did, reusing the modular elements. Constraints: no remote AI, no API call, no
small local VLM (stage 005J/005M rejected them), phone-runnable (nodejs-mobile, no native deps), no house identity in
runtime code, recorded API answers only as evaluation targets.

What existed on the phone: `runAnalysis` alone — the plan solver, the facade alignment (each elevation's drawn
rectangles paired with the plan's openings), the delivery rules (joinery modules as display assumptions). Every
describing statement of the shipped API-assisted houses (SET_MODULE with panes, sections, ADD_DORMER, ADD_PERGOLA,
gable frames, finishes, chimneys from sketches, the structure read) came from the remote reader.

## Decisions

1. **ADR-L1-1 — one deterministic describer, the SAME contracts, the SAME executor
   (`packages/analysis-service/src/describe/local-describer.ts`, 1.0.0).** It produces (a) a STRUCTURE record in the
   remote structure read's shape — storeys, every roof as its own item (what it covers, kind, ridge direction, eaves,
   ridge and pitch each with a status, JOINED / ABUTS / SEPARATE to every other roof), parts (garage, wing),
   balconies / terraces / dormers by side, counts of dormers, chimneys and roof windows; (b) describing operations as
   `CorrectionProposal`s of the registry (origin `LOCAL`) executed by `executeCorrections` on the run's model — the
   path the remote describe answers took — so the joinery catalogue, the window/door family rule and the delivery rules
   build the elements. Every statement carries method, frame, source byte hash, box and a status (`SOURCE_EXACT`,
   `SOURCE_TRACED`, `SOURCE_DERIVED`, `DISPLAY_ASSUMPTION`, `TRACE_UNCERTAIN`); what is not stated is listed by
   subject with a code and why.
2. **ADR-L1-2 — the boxes are the solver's own.** A window is read inside the rectangle the facade alignment's reading
   DREW for it (inverse of that view's projection), also where the view's heights are not trusted (its rows are the
   drawing's; only their metres are doubtful); otherwise the model's opening projected through the registration, and
   only where the registration's along-error is under 12 % of the opening's width.
3. **ADR-L1-3 — panes and sections (`describe/window-panes.ts`, 1.0.0).** Glass colour = the box's middle; frame
   colour = the ring pixels that are not glass; the bars are read across the glass's own extent (a drawn box that took
   in wall or cladding is trimmed) on two channels — full-height frame-colour cover with glass either side, and a thin
   frame-colour ridge against dark (reflecting) glass. Stated only with ≤ 2 bars and every pane ≥ 21 % of the width;
   more bars are a grille, a narrower pane a reading too many — both named, nothing stated. Garage sections = the door
   height over the spacing of evenly spaced grooves (a groove lost in a dark band does not change the spacing),
   only where that is within 0.18 of a whole number. The module family and sash operations follow from the read panes by
   the catalogue's own rule (`windowModule`) and are `DISPLAY_ASSUMPTION` (no opening symbol is read); one read pane
   wider than a sash is not split into two assumed sashes (the picture shows one pane).
4. **ADR-L1-4 — door leaves are not read.** On the evaluation houses a glazed entrance door's sidelight and strip read
   as bars (the door would have been cut into a window) and a two-leaf terrace door read as one pane. Named
   `NOT_A_WINDOW`.
5. **ADR-L1-5 — dormers are named, not built.** `describe/dormers.ts` reads the roof band of a slope-facing elevation
   (between the model's eaves and ridge rows) for runs that are neither roof nor sky under a gable of their own. On the
   evaluation houses it named a wing's gable as a dormer on a house without dormers and missed the one wide wall dormer
   (the model's eaves stood 0.6 m too high, and the dormer's front narrows under its own eaves). Its candidates are
   recorded `TRACE_UNCERTAIN` and NOT handed to ADD_DORMER: an invented dormer costs more than a missed one.
6. **ADR-L1-6 — executor 1.18.0.** A module both families take (BALCONY_DOOR) stated with more than one pane (two
   sashes or a bar) on a DOOR element is cut again as a window unit carrying the module — the 1.13.0 rule extended; one
   door leaf cannot carry two sashes (it was refused as such). Registry unchanged (1.17.0); a new proposal origin
   `LOCAL`.
7. **ADR-L1-7 — the phone runs it, nothing else changes.** `runAnalysis` option `localDescribe: 'ON'` runs the
   describer on the reconstruction's model before the delivery rules and records `run.localDescribe`;
   `apps/local-analyzer` (the APK's analysis) sets it. Absent / OFF — every consulted path, the analyzer API's
   deterministic path and every recorded replay — the run is byte for byte what it was (tested). The parity tests now
   hold the phone and the desktop call to the same hashes with the describer on both.

## Consequences and limits

- Measured (stage report): the describer is right where it speaks on two houses' panes and sections that the API also
  described, says nothing on most openings (views without heights and no drawn rectangle, door leaves, shaped heads,
  thin or low-contrast frames), and builds no dormer.
- The largest gaps are not the describer's: LOCAL fails on two of the six shipped houses (plan segmentation) and builds
  storeys or eaves wrong on others; chimneys, pergolas, finishes, terraces and gable frames have no local reader yet.
- The analyzer API's own deterministic path does not run the describer (not authorized in this stage; one option).
