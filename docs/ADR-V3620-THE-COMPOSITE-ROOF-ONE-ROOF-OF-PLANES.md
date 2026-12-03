# ADR v3.62.0 (stage R): the composite roof — a wing runs into the main roof along valleys, and the two are ONE roof

Status: accepted (slice). Answers the OWNER on APK 1381, the house "Dom w bakopach" (G2E):
"dlaczego modułowy dach nie działa tutaj, oba dachy powinny być połączone w jedno — to nie są dwa osobne dachy
dwuspadowe, tylko złożony dach. Ma działać normalnie, proceduralnie generowane listewki, tylko API musi to dobrze
opisać. I gdy daję «zdejmij dach», nie znika cały dach."

## What was wrong, and why

The delivered model (`owner-v3610/bakopy-g2e-v3610`) held the main gable as a legacy `roofs` rectangle (`roof-main`,
x 0..8.69, ridge along Z at 6.280 m, 35°) and the wing `attached-0` (x 8.69..14.92, z 6.25..14.85) as two `roofPlanes`
whose boundaries stopped at x = 8.69 — the main roof's EAVE line. The wing's gable end stood in the air over the main
eave, the main slope ran on whole under the wing, and the viewer saw three objects.

1. **The analyzer's decision** (`reconstruction/src/v2/attached-roof-form.ts`, `attachedGableLayout`). A wing was run
   into the main slope only when its ridge stood MORE than 5 cm under the main ridge (`ridgeY < main.ridgeY − 0.05`), or,
   at a level ridge, when its eaves stood more than 25 cm under the main eaves (N8-01). Bakopy's ridges agree to 0.9 mm
   and its eaves to 3.2 cm: neither case held, and the fall-through was `ABUTMENT` — "the ridge reaches the main roof
   above its eave or beyond its own height: the planes stop at the party line". A level ridge is the commonest T/L
   junction there is; the rule had no case for it.
2. **Two roofs, not one.** Nothing in the model said the planes and the gable were one roof, so the compiler emitted
   them as separate objects (`roof` + two `roofPlane`) and the viewer picked, hid and isolated them apart.
3. **"Bez dachu"** (`VisibilityMode.ROOF_OFF`) hid the kinds `roof`, `roofOpening`, `rooflight` only. The wing's planes
   are `roofPlane`: they stayed. The same held for every model with a roof stated in planes (the massing houses
   anna/debora/mindelo/amarylis/amber, osika's hip roof, the Marcówki H series).
4. **No module on the wing.** `compileRoofAssembly` lays rafters, battens and flashings for a legacy gable on a rectangle
   only, and `assignRoofAssemblies` gave the module to `roofs` only: the wing's plates were bare.
5. **Tiles.** On the JVM, the phone's own cover code (`RoofCover.of`) on the APK 1381 bundle laid 266 tiles on each wing
   plane (`BUILDPLAN_COVER_DUMP` with the new `BUILDPLAN_COVER_SCENE=bakopy-g2e-v3610`): the planes were coverable. What
   they lacked was the module under the tiles and being part of the roof they belong to (the tiles of each plane were a
   batch of their own, the wing planes kept their own build and lift). The "flat surface" itself was not reproduced on
   the JVM; the check renderer pictures of the delivery drew the module and no tiles. On-device: NOT_VERIFIED.

## Decision

**One junction rule, one solver.** The general junction is the roof-system solver the massing already uses
(`solveRoofSystem`: the house's roof is the upper envelope of its regions' surfaces; a region whose ridge ends on another
region's side and does not stand above its ridge runs on over it to that region's ridge line; the creases are where two
planes meet). It moved, unchanged, from `@buildapp/reconstruction` to `@buildapp/model` (`roof-system.ts`;
reconstruction re-exports it), so a delivered rule can use it.

- **The analyzer** (`attachedGableLayout`): a ridge LEVEL with the main ridge (within `RIDGE_LEVEL_M` = 5 cm) runs on to
  the main ridge — the two valleys meet on it — exactly as a lower ridge runs on to where it meets the main slope. With
  its eaves within `EAVE_LEVEL_M` (25 cm) of the main eaves it is laid AT the main eaves and ridge (the pitch that joins
  them; `layout.adjusted`, named in the evidence), so the valleys start exactly in the eave corners and the existing
  valley cut (`valleyCutMainRoof`) meets them vertex for vertex; the delivered rule then groups the planes as one roof.
- **The delivered rule** (`model/roof-join.ts`, `joinRoofSystems`, the FIRST of `applyDeliveryRules`, so the finish rules see the walls under the
  roof as delivered):
  recovers each roof's region from the model — a legacy gable's footprint and heights, a pair of planes that make one
  gable over a rectangle — lets the solver decide which wings join, and where one does replaces the legacy gable and the
  wing's planes by the solver's planes and edges (RIDGE / VALLEY / EAVE / VERGE). The legacy gable's planes are named
  under its id (`roof-main-plane-low`, `-high-0`, `-high-1`); the wing's keep theirs. Walls that followed either roof
  follow the joined planes; the legacy roof's module goes to the joined roof, with a valley lining it never stated.
  Within tolerance it snaps (named in the record and the evidence): a wing's eaves within 25 cm of the main eaves are
  level with them (the solver's rule), a ridge within 5 cm under the main ridge meets it (this rule: otherwise a notch
  whose apex stands millimetres off the ridge). Refused, named, model unchanged: projecting eaves, edge members, an inset
  plate, a roof opening the planes would split, any other reference to the legacy roof, a solver violation, a result
  that does not validate. A reader's STOP (below) keeps the two apart. It also gives ONE roof to planes the model
  already joins by creases (`groupRoofPlanes`: a hip of four planes, a gable of two).
- **One roof** is a ROOF assembly (`Assembly` kind `ROOF`, classification INTERSECTING) under the legacy gable's id
  (`roof-main`): the schema's own seam ("a RoofAssembly groups them"), the one the massing houses already use. Additive
  schema: `module` on the ROOF assembly (the same `RoofAssemblySchema` a legacy roof states as `Roof.assembly`) and
  `valley` (a sheet lining each valley) on that schema. No version bump: both optional.
- **The compiler** gives every plane of a ROOF assembly, and every member of its module, the assembly's id
  (`objectKind: 'roof'`); each plane stays a solid of its own (`solidId` = plane id), and the closure audit takes a
  `ROOF_PLANE` solid as the plane it is. The mobile bundle tells the viewer a roof (`kind: 'roof'`, "Roof", facts: type,
  planes, pitches, area, valleys, module); a roof opening's "hosting roof" names the roof, not the plane.
- **The module of a roof of planes** (`geometry/roof-assembly.ts`, `compilePlaneRoofAssembly`), plane by plane from each
  plane's own polygon: rafters evenly fitted across it, each as far up as the polygon goes — a jack rafter is cut along
  the valley it meets (convex pieces from a band decomposition of the polygon, run on while convex) — stopped at every
  insert (roof opening; a stack whose middle stands on the plane, plumb), with trimmers; battens under every course, the
  gauge dividing the plane's own eave-to-top run exactly, clipped to the polygon and short of its verges; a verge
  flashing on each verge, plumb at both ends; a ridge capping down each slope of each ridge, over the verge flashings
  where the ridge meets a verge; a chevron sheet along each valley, on the battens. Every member a closed solid. A legacy
  rectangle gable keeps `compileRoofAssembly`, byte for byte.
- **The viewer**: `Visibility.ROOF_KINDS` takes `roofPlane` and `roofEdge` too, and `isRoof` reads an object that owns a
  roof surface (`ROOF`, `ROOF_PLANE`) as the roof's whatever its kind; "roof windows hidden" now means a roof opening or a
  rooflight went, not a plane. A roof of planes drops as a roof does when it arrives; its headline is "Dach złożony". The
  tiles of a composite roof are ONE batch for the roof: every plane is covered, each on its own courses, trimmed along the
  valley lines (unit test on a fixture), and they go with the roof in "Bez dachu".
- **The reader states the form** (`SET_ROOF_JOIN`, registry and executor 1.14.0, `consult/correct/roof-join-op.ts`):
  targetId (the wing's roof or one of its planes), `joinTo` (the roof it meets), `meets` VALLEY | STOP, `ridgeAt`
  LEVEL | BELOW, picture and box. VALLEY joins (LEVEL restates the wing's ridge at the main ridge's height by its eaves and
  span; its pitch follows — no height is read from a perspective); STOP is kept on the model as a NOTE constraint
  (`ROOF_JOIN_PROPERTY`) that the delivered rule honours on every later delivery; BELOW against a level model, or STOP
  against a joined roof, is refused `CONTRADICTS_MODEL` with what would settle it. `SET_ROOF_MODULE` names a roof of
  planes by its id or any of its planes. Offered in the review prompt (`capabilityPrompt`); NOT yet in
  `DESCRIBE_OPERATIONS` (another stage is changing the describe step: a one-word merge).

## What changed in the shipped bytes

- Scene assets: the seven massing houses that already held a ROOF assembly (`anna`, `anna-host`, `debora`,
  `debora-host`, `mindelo`, `amarylis`, `amber` v35421) — their roof is now one object instead of one per plane, and a
  rooflight's "hosting roof" names it. Same defect (planes picked and hidden apart). Triangles, compile diagnostics and
  closure findings identical before/after (checked against the base commit's code).
- Every other scene keeps its bytes, the showcase (`marcowki-c-v35501`) included; a rectangle gable compiles as before.
- Through the delivery rules (not applied to sealed scenes): `bakopy-g2e-v3610` and `bakopy-v35414` join (the same
  defect), `osika-v35421`'s hip of four planes is grouped as one roof; invalid 0, compile worse 0, closure worse 0 over
  the 131 models.

## Bakopy re-delivered

The H5 final run replays offline (metric turns rebuilt from its exchanges): on the base commit it reproduces the sealed
model byte for byte. Through the new analyzer the LOCAL roof comes out as one roof with two valleys, but the reader's
recorded answers, replayed in order against a changed model, no longer land (the two pergolas are lost, two openings
change family). So the delivered model is the SEALED model through the new delivery rules, unedited: `roof-main` joined
with `roof-attached-0` (5 planes, 2 valleys on the main ridge; wing eaves 3.270 → 3.238 m and ridge 6.281 → 6.280 m
named), its module carried over with a valley lining, the chimneys its inserts; compile errors 0, closure findings 17 →
17. Stage report: `stage-reports/artifacts/v3610/STAGE_R.md`.

## Not done, named

- On-device check of the tiles, "Bez dachu" and the build animation on a composite roof: NOT_VERIFIED (host tests only).
- Roofs stated as planes that are not a gable over a rectangle (a hip wing, a wing already cut at valleys over a whole
  legacy gable) are not joined by the delivered rule; overhanging eaves, edge members and plate insets refuse.
- Hip cappings, a valley's tiles cut with a gap over the sheet, purlins and plates.
- `SET_ROOF_JOIN` is not offered to the description pass; no live run has proposed it (0 USD this stage).
- Taking a joined roof apart again (STOP on a joined roof) is refused, not done.
