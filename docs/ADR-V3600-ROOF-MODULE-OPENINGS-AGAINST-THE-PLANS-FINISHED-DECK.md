# ADR v3.60.0: the roof module in the model, the openings held against the plans, a finished deck

Status: accepted. These answer the OWNER's points on APK 1377 (2026-12-02; four screenshots and one picture of the source's garden view):
- "wykończenia dachu … to obicie kończy się pod ukosem, a powinno wzdłuż ściany jak na referencji. Dopracuj ten etap modułowych dachów … i zrób te dachy modułowe, zacznij robić i rozpocznij implementację";
- "okna się nie zgadzają, bo w modelu idą od ściany, a na referencji są odsunięte; sprawdź jeszcze raz rozmieszczenie wszystkich otworów i okien i drzwi … rama okna balkonowego w kąciku dotyka linii trójkątnego okna, a na modelu nie";
- "taras wygląda jak gruby blok paru warstw desek … jeszcze większe deski i przerwy … przy budowaniu musi być tak jak dachówki: pojedyncze deski podlatujące … modułowe tarasy powinny wiedzieć, że taras powinien być zakończony, a nie takie przerwy w zakończeniu desek … obramówka tarasu z deski całej wzdłuż";
- "mam tam jeszcze 34 dolary … możesz więcej testować API, sprawdzać wyniki i dopracować komunikację między API a analizatorem" (stage H3, committed on its own).

## The roof is a module of the model

Until now a roof was a plate; its rafters, battens and flashings were laid by the Android viewer from the plate's triangles (v3.58.0, v3.59.0) — a second truth beside the model, which no other viewer, estimator or reader could see or state.

**Schema (additive).** `Roof.assembly` (`RoofAssemblySchema`): the roof's MODULE. One catalogue entry so far, `RAFTER_TILED` (`ROOF_ASSEMBLY_CATALOGUE`): rafters (width, depth, spacing), battens (width, height), the covering's piece (width, length, exposure — the course gauge), a verge flashing (lap, drop), a ridge capping (lap). Sizes are display assumptions at the scale the house is looked at, as the deck's boards are.

**Rule (delivered).** `assignRoofAssemblies`: a pitched roof (12° and up, at least as deep as its rafters) that states no module is a `RAFTER_TILED` one. A flat roof keeps its plate (its edge is the parapet's coping, v3.59.0).

**Compiler.** `compileRoofAssembly` (`packages/geometry/src/roof-assembly.ts`) lays, from the roof's own geometry:
- **rafters** evenly fitted about `spacing` apart, stopped at every roof opening — sooner under a hole cut plumb (a stack) than under one cut square to the roof (a rooflight) — and a **trimmer** above and below each opening between the whole rafters either side of it. A roof opening is the module's INSERT: the roof knows what stands in it;
- **battens** under the head of every course, short of the plane's sides and of every opening;
- a **verge flashing** along each gable end of each slope: over the covering's ends, turned down the gable's face, and **cut plumb** — at the eave in a vertical plane 12 mm outside the eave's own, at the ridge in the ridge's plane, where the two slopes' flashings meet. This is the OWNER's point: the viewer's flashing (v3.59.0) ended square to the slope, a slanted cut on the gable; it now ends along the wall;
- a **ridge capping** down each slope from the ridge's plane, over the verge flashings' tops.

Each is a closed solid. They are the ROOF's parts (`ROOF_RAFTER`, `ROOF_BATTEN`, `ROOF_FLASHING`): hidden, isolated and picked with it, never structural solids of the closure audit. A model that states no module compiles none: of the 130 shipped scenes only the showcase changed its bytes.

**Viewer.** The Android viewer no longer lays any of this (`StructureBuilder` and `FlashingBuilder` are gone). It reads the members from the scene (`SceneObject.moduleParts`, `presentation.RoofModule`), keeps them out of the roof's own surfaces, edges and box, and draws them as before: the timber while the roof is built (each member a piece of the `pieces` material), the sheet metal once the tiles lie. The tiles themselves are still laid by the viewer from the roof's plane (about 14 000 triangles a roof; a covering in the scene is a budget decision for a later stage) — on the courses the module states.

**Not done, named.**
- Gable roofs on a rectangle only (the `roofs` of the schema). A roof stated as planes (`roofPlanes`: hips, valleys, dormers) gets no module yet.
- One catalogue entry. Standing seam, a membrane with its upstands, a dormer as an insert with its own cheeks and roof are next entries, not variations of this one.
- No purlins, wall plates or collar ties: the module is what is seen while the roof is built, not a carpenter's set.
- The tiles are not in the scene; the viewer's tile gauge and the module's are the same numbers by convention, not by one read.
- The remote reader's operation for a roof's module is in the registry (`SET_ROOF_MODULE`, registry and executor 1.12.0: the roof's id, a picture and a box, the module, `verge` FLASHING/NONE, `ridge` CAPPING/NONE; a flat roof refuses; an edge stated unfinished stays unfinished through the delivered rule). It is tested through the executor offline; no live run has proposed it yet.

## Openings against the plans

Every exterior opening was held against the plans' own pixels (attic and ground plans, 853 px, 37.85 px/m between the outer faces).

- **Ground floor: eight openings, all within 3 cm.** Nothing moved.
- **The three gable glazings were wrong, and the error was mine, not the analyzer's.** v3.55.5–v3.55.8 traced them on the 550 px elevations "to the frame's legs" and wrote that over the analyzer's openings, noting the conflict with the printed 270/320 and 234/303. The plan draws each glazing between a piece of wall at the leg (0.31 m garden, 0.60 m front) and the pillar or the ridge, and the analyzer had read exactly that. The trace is withdrawn (`TRACED_GLAZINGS_V3555 = []`); the model keeps the analyzer's openings. A plan outranks an elevation on where an opening is along its wall; the outer ends on the elevations are hidden behind the balustrades' glass.
- **A balcony door under a raked head.** The source's view shows the door's outer top corner ON the head line; the model had a transom 0.3 m under it and a trapezoid over the door. The window compiler refused a transom the head comes down to; it now lays one (`fills.ts`): the bar's underside no higher than the head's inner line at the pane's low side, the bar cut off under the head, the light over it what is left — a triangle. A transom stated at or above that height is put there, so "the door reaches the head" needs no exact number. Models that state a transom under the head compile to the same bytes.
- **Rooflights.** They were read from light patches on the side renders (0.62 m wide). The attic plan prints 78/118 at three dashed symbols: the printed size is laid about each symbol's centre, as one mirrored pair across the ridge.

**For the analyzer (not done):** it does not read the rooflights' callouts or symbols from the attic plan; the showcase's are a traced correction in the observation script, with their evidence.

## A finished deck

`Terrace.cover.border` (additive): the covering is FINISHED. A border board runs along every edge of the terrace, mitred at the corners and cut at butt joints only; the rows are laid inside it and fill it whole (a row's last stub is given to its neighbour; where a row meets the house's own lines it is ripped along them, never left out). The delivered default for boards is 34 cm with a 3.5 cm joint, 4.5 cm thick, inside a 34 cm border (was 26 cm / 2.2 cm, rows to the edge). The platform under a finished deck is the house's base (the ground slab's material): the deck is its boards, not a block of board-coloured layers.

In the viewer a covering's piece is toned and ribbed as itself (the `pieces` material reads the piece's number and which way it runs), since a border board runs across the rows it frames; and a terrace's pieces arrive as the tiles do — each appears at the front, flies up over a 0.38 m crest and lies down, row after row.

## The building, once more

OWNER (2026-12-02, during the stage): "dołóż przycisk animacja budowania w ustawieniach, abym mógł po otworzeniu aplikacji ponownie obejrzeć animację". The house's menu has "Animacja budowania" (`PreviewViewModel.replayEntrance`): the whole house from home, nothing isolated, selected or open, then the entrance as on the first arrival — the camera's flight and the house built stage by stage, the roof and the deck piece by piece. It switches "Żywy dom" on if it was off and says so beside the item; with the system's animations off it is disabled, with the reason. Nothing of the model changes. There is no JVM test of the view model in this repository: the replay is checked by the OWNER on the phone.

**v3.60.1 (OWNER on APK 1378: "animacja budowania nie usuwa domu i nie puszcza go od nowa").** Chosen from the menu, the replay was cancelled a moment later by the menu's own closing: a closing overlay is an interaction, and an interaction lets a waiting entrance stand. The replay now begins once the menu has closed (`menuOpen`'s setter).

**The front gable's glazing, measured again (OWNER on APK 1378: "za bardzo oddalone od dachu").** Thirteen columns of the front elevation (550 px, 25.47 px/m, base line y 247.5): the frame's inner edge runs y = 72 + 0.84·(x − 270), the glass begins y = 96 + 0.836·(x − 270) — a band 24 px (0.94 m) between them along the whole head, the tall edge 3.12–3.20 m over the attic floor, the transom at 2.24 m. The model: 0.97 m to the glass, 3.20 m, 2.30 m. They agree within 3 cm; nothing is changed. What reads as "nearer the roof" in the source's picture is the shadow the frame casts on the recessed wall: a dark band under the frame whose lower edge the glazing's head runs along. That is light, not geometry.

## The link through the live API

Stage H3 ran beside this stage and is merged after it: `stage-reports/artifacts/v3590/STAGE_H3.md`, `docs/ADR-V3590-BODY-ARBITRATION-CHARGES-A-REPLACEMENT-FOR-WHAT-IT-LOSES.md`. In short: the arbitration no longer replaces the analyzer's two-storey body by an outline shell on one unregistered elevation (shown on a replay of the H2 exchanges; the two new live runs kept the analyzer's body by the older rule, so the new refusal was not exercised live); the remote reader's kept corrections did not bring the delivered house nearer the showcase. Pasting the link still does not give the showcase.

## What is not verified

Android UI is seen by the OWNER on a phone only. Here: the scene's module parts and the phone renderer's own roof data on the check renderer (the plumb verge end, the timber with trimmers at the rooflights, the tiles arriving, the deck with its border), unit tests of what the renderer is handed, and the closure audit over the 129 models (invalid 0, compile worse 0, closure worse 0).
