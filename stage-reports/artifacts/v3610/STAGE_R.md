# STAGE R — the composite roof (Bakopy G2E, OWNER on APK 1381)

ADR: `docs/ADR-V3620-THE-COMPOSITE-ROOF-ONE-ROOF-OF-PLANES.md`. Contract: `docs/ANALYZER_CONTRACT.md` §4.1.1.
Branch `roof-composite` (not pushed). 0 USD spent.

## What was wrong
- The analyzer (`attachedGableLayout`) joined a wing into the main slope only for a ridge > 5 cm under the main one;
  Bakopy's ridges agree to 0.9 mm → `ABUTMENT`, "the planes stop at the party line": the wing's gable stood on the main
  eave, the main slope ran whole under the wing.
- Three objects (`roof-main` + two `roofPlane`); "Bez dachu" hid `roof|roofOpening|rooflight` only, so the wing stayed.
- The roof module and `assignRoofAssemblies` knew legacy rectangle gables only: the wing was bare.
- Tiles: on the JVM the APK 1381 bundle's wing planes got 266 tiles each (cover dump); not reproduced as "flat";
  on-device NOT_VERIFIED.

## What changed
- Solver moved (unchanged) to `@buildapp/model/roof-system.ts`; new delivered rule `joinRoofSystems` (first of the
  delivery rules) joins a legacy gable and a plane-gable wing into ONE ROOF assembly under the gable's id, and groups
  planes already joined by creases. Additive schema: `Assembly(ROOF).module`, `RoofAssembly.valley`.
- Analyzer: level ridge (≤ 5 cm) runs on to the main ridge; with eaves ≤ 25 cm off, laid at the main eaves and ridge
  (named), so the valley cut meets the wing exactly.
- Compiler: a ROOF assembly's planes and module members answer with its id; `compilePlaneRoofAssembly` lays rafters
  (jacks cut at valleys), battens per course clipped to each plane, verge flashings, ridge cappings, valley sheets,
  stacks as inserts. Legacy `compileRoofAssembly` untouched. Closure audit takes ROOF_PLANE solids per plane.
- Bundle: one `roof` object, facts (type, planes, pitches, area, valleys, module).
- Android: `ROOF_KINDS` + roofPlane, roofEdge; `Visibility.isRoof` (kind or a roof surface part); roof-window words
  only for roof openings/rooflights; a roof of planes drops as a roof; headline "Dach złożony"; cover dump takes
  `BUILDPLAN_COVER_SCENE` (key or file) and `BUILDPLAN_COVER_SUMMARY`.
- API: `SET_ROOF_JOIN` (registry/executor 1.14.0, `consult/correct/roof-join-op.ts`); `SET_ROOF_MODULE` accepts a
  roof of planes; `elementExists` knows ROOF assemblies. Not added to `DESCRIBE_OPERATIONS` (merge note).

## Re-delivery of Bakopy — which path
- The H5 final run IS replayable offline: metric turns rebuilt from its exchanges, sketch/check/outline turns as
  recorded. On the base commit (a8e199fb) the replay reproduces the sealed model byte for byte (b5de2fd4…).
- Through the new analyzer the replay gives ONE roof with two valleys on the LOCAL path, but the reader's recorded
  answers, replayed in order against a changed model, no longer land: the two pergolas are lost (24 linear solids → 0),
  two openings change family, 3 differences are refused. Not a faithful re-delivery.
- **Delivered instead: the sealed model through the new delivery rules** (no hand edits).
  `$SP/stageR/model.json` (sha256 in SHA256SUMS), `scene.json` = `buildMobileSceneBundle(model)` as scenes.ts builds it.
  Joined: `roof-main` + `roof-attached-0`, 5 planes, 2 valleys meeting on the main ridge; adjustments named: wing ridge
  6.281 → 6.280, eaves 3.270 → 3.238 (pitch 35.28°). Chimneys are the roof's inserts. Compile errors 0, closure 17 → 17.
  Pre-existing, not stage R: the sealed model is not a fixed point of the delivery rules (a finish vertex drifts 0.2 mm
  per pass on ring-main-0-w3), base code too; the roof part is idempotent.
- Cover (phone code, JVM): one batch for `roof-main`, 4 cover planes, 2458 tiles, rafters/battens/flashings from the
  module (`cover-after.txt`); before: three batches, the wing planes without timber (`cover-before.txt`).

## Bytes
- Scene assets changed: anna, anna-host, debora, debora-host, mindelo, amarylis, amber (v35421) — roof now one object;
  triangles, compile errors and closure findings identical to the base code. All other 124 unchanged (showcase too).
- Delivery rules over 131 models: joined bakopy-g2e-v3610, bakopy-v35414; grouped osika-v35421; invalid 0, compile
  worse 0, closure worse 0.

## Tests
- tsc clean. vitest model + geometry + mobile-scene 58 files / 407 tests pass; new: model `roof-join-stage-r`,
  mobile-scene `composite-roof-stage-r`, reconstruction `composite-roof-stage-r`, analysis-service
  `set-roof-join-stage-r`. Android `:app:testDebugUnitTest` passes (new Visibility and RoofCover tests).
- analysis-service + reconstruction suites: see the final report.

## Renders (`$SP/stageR/renders/`)
`before-*` (APK 1381 scene) / `after-*`: 0 SE, 1 SW, 2 NE, 3 NW, 4 top, 5 SE roof off, 6 NW roof off, 7 top roof off,
8 module only; `after-tiles-*`: the phone's tile layout (cover dump) on the scene.

## Not done
On-device check; hip wings / wings already cut at valleys / overhanging eaves are not joined; hip cappings; a visible gap
in the valley where trimmed tiles drop (timber shows at a few courses); SET_ROOF_JOIN not live-tested, not in the
description pass; SET_ROOF_OVERHANG on a roof of planes is not supported.
