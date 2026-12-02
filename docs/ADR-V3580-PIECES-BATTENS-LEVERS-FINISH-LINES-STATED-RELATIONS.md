# ADR v3.58.0: pieces that move as themselves, battens under the tiles, handle levers, finishes on their lines, stated relations

Status: accepted. These answer the OWNER's points on APK 1375 (2026-12-02; seven screenshots and a reference recording of small elements travelling as a wave):
- "aby każda dachówka pojedynczo działała jako element, który się podniesie i będzie widać przerwę między nimi … pasuje, aby był drewniany strop pod dachem";
- "niektóre krawędzie mają takie linie białe zamiast ładnie zamykać kolorem, może się nie schodzą płaszczyzny?"; "przy drzwiach też są szare przy ościeżnicach";
- "okno dachowe … przy ruchu miga, myślę, że to problem z renderingiem";
- "przy oknach dachowych jest źle dachówka zrobiona, powinna ładnie dolegać do okien, nawet jak ma być przycięta";
- "taras też może się pojawiać deska po desce, ten dom może się zbudować na naszych oczach";
- "czarna elewacja w ogóle nie jest w linii, jak powinna być zgrana z balkonem w jednym miejscu, a w drugim do okna. Takie zależności są potrzebne, bo API powinno to też zaznaczać dla analizatora";
- "przy okapie dachowym są dwa ciemne różne kolory";
- "dodaj animację naciskania klamek, oraz na oknach też ruch tej rączki okiennej";
- "chcę, aby po wklejeniu linku … Marcówki wyglądały świetnie … z wykorzystaniem API".

## Pieces: one material source, compiled twice

`technical.mat` is compiled twice (`tools/compile-materials.sh`, matc templates): `technical` as it was, and `pieces` (`-DPIECES`, with `uv0`, `uv1` and `custom0` required) for a mesh made of small pieces. Every vertex of such a mesh says which piece it belongs to (`Pieces.STRIDE` = 8 floats): the piece's centre in plan, how far down the piece the vertex is, the piece's own number in [0, 1), the direction the piece lifts in, and the height of its centre. Two motions, both zero at rest:

- **`wave`** — each piece rises by ONE amount along its own direction when the front reaches its centre (up to 0.45 m early or late by its number) and tips about its head. Neighbours stand at different heights, so the gaps between them open. This replaces the continuous vertex lift of v3.57.1, which bent the tiles like a cloth; that code is gone from `technical`.
- **`assemble`** — a piece the front has not reached is drawn at no size; behind the front it grows about its own centre while it comes down 0.45 m into its place (`PieceAssembly`, 1.7 s per element).

Who is a piece:
- a roof covering's tile (`RoofCoverBatch.tileData`; a tile cut in several keeps the whole tile's centre and number, so its pieces move together);
- a deck's board and a terrace's slab: a connected solid of the `TERRACE_COVER` part's own triangles (`Pieces.dataOf`; the compiler lays them a joint apart, so two boards share no vertex).

There is still no tile or board entity, id or pick. An element on its way has none of its pieces (`PieceAssembly.PENDING`); once it has taken its place it lays them, and a roof's wave follows. With animations off nothing of this runs and every piece lies whole.

## Battens under the tiles

`RoofStructureMesh`, laid by `RoofCover` from the same course layout as the tiles: a batten under the head of every course and counter-battens up the slope about 0.8 m apart (fitted evenly to each plane), both on the surface the tiles are proved on and stopped at the same rooflights and stacks. The tiles' `lift` is 0.026 m (was 0.012), over the battens (0.008 + 0.014 m). Timber in the home looks, the covering's clay in a study look. Presentation like the tiles: no element, no id; the roof answers.

**Not done, named.** The OWNER also asked for the roof as a MODULE of the model, as windows are (the remote reader says where a dormer is; the roof knows its battens and rafters). The battens here are presentation derived from the compiled roof, not a model fact: there are no rafters under the slab and no roof module in the schema, the compiler or the registry. That is the next step for the roof, not this one.

## Tiles cut square to a rooflight

A rooflight unit's fixed pieces (its frame and its flashing collar) are projected onto the plane they lie in (`RoofCover.insertsOf`); a stack's plan box is lifted onto it. A tile that meets such a rectangle is cut to it: what is left below, above and beside is laid, each piece in the whole tile's shape (`without`, `Piece`), no narrower or shorter than 4 cm, 6 mm clear of the collar. Before, a tile was trimmed to the opening's edge at its tail and at its head separately, which gave slanted cuts, and shortened only along the slope. A stack's margin is now a distance in plan, plus the lean of a tile standing off the plane above it.

## Handle levers

The compiler states the lever as a piece of its own (`MeshMotion.lever`: the line it turns about, the angle, `returns` for a sprung one): a door's lever with its spindle (32° down), a window's handle with its stem (90°; twice as far for the tilt of a turn-tilt sash). The viewer infers nothing: `OpeningMotion.Lever` plays what is stated, over the first 16 % of the opening; the leaf or sash waits for it (`Group.travelAt`); a door's lever is let go over the next 22 %. In the renderer a moving group is its transform and up to three kinds of renderable riding it: its opaque parts, its glass, each lever with a transform of its own.

## Glass of a moving sash

A moving group drew its frame and its pane in one renderable, with shadows cast and received and no draw order of its own. Every still pane takes the look's glass shadow setting (off in the home looks) and the panes' draw order; a sash's pane did not, so it shadowed itself as it turned — the rooflight's flicker. The pane of a moving group is now a renderable of its own, treated as every other pane.

**On the suggestion to look at Godot.** Not done in this stage: no source or documentation of Godot was read. The cause found here was in this renderer's own bookkeeping (one pane escaped the rule every other pane follows), and the fix is that rule. Comparing the glass and shadow set-up with an open-source engine's remains open, and is worth doing if the flicker is still seen on the phone.

## Finish skins are seated

A finish skin stood 3 mm clear of its wall and a reveal's lining 3 mm clear of the reveal and 2 mm short of the frame: at the skin's ends, round a corner and beside every opening the wall's own colour showed as a hairline. A SEATED skin (`SurfaceRegion.seated`, additive, set by the delivered rule `seatFinishRegions`) has its back 2 mm inside the wall, runs 0.5 mm past the end of its face (so its end cap never lies in the plane of the face round the corner), and its lining runs into the reveal and into the frame. The outer surfaces are where they were. A region without the flag compiles to the same bytes as before: only the showcase changes among the 130 shipped scenes.

## Finishes on the lines of what stands on their face

`tidyFinishRegions` gains the lines of two things (general rules; no house is named):

- **A balcony standing against the face.** Its free end is a line a finish boundary within 0.16 m follows, and the wall between its underside and its top, over its own length, is hidden: a boundary that reaches it runs on up behind it. On the showcase the dark panel's edge stood 0.12 m short of the balcony's end and turned a 45° corner under it; it is now one plumb edge at the balcony's end.
- **The level head of an opening** the finish runs beside or over: a boundary within 0.08 m is the head. Two bands that stopped 3 and 5 cm off their windows' heads now stop at them.

## Stated relations (registry 1.11.0)

A reader may state what belongs together, separately from where it measured it: `SET_FINISH.alignTo` names the index elements (an opening, a balcony) whose line an edge of the finish follows. The executor keeps it as `ALIGN` constraints (`finish-edge`) between each region the finish made and the element; the rule above then holds the edge on the element's line from up to 0.6 m away, for every region of the face. A relation is not a number — the element's own geometry decides the place — so it survives a box that is off. `docs/ANALYZER_CONTRACT.md` §3.1 lists what is not stated by any operation yet (symmetry, a head parallel to a roof, an edge on a frame's leg, a colour).

## Kept corrections are delivered

The stage H defect ("the kept patches could not be delivered because the base did not rebuild byte for byte"): a correction is made on the model a run DELIVERS, after the delivery rules; the re-run that delivers it compared the base it names with its own model BEFORE the rules (the comparison is older than the rules), so they never agreed once a rule changed anything. The run now also holds the base against its model after the rules, and the delivered model is held against the patched model through the rules (`run.ts`, `consult-analysis.ts`; regression test `patch-delivery-v3580.test.ts`).

The prompt no longer contradicts the operations it offers: a perspective may give the picture and box of SET_MODULE / SET_LINING (what an element is, never how large the building is), and the index-target sentence names every operation whose target is an index id.

## The link through the live API, measured (stage H, second run)

`stage-reports/artifacts/v3580/STAGE_H2.md`. After the fix the run delivers its kept corrections (23 of 42 sketch proposals, where the first run delivered none). The house it delivers is still far from the showcase, and in this run worse than the offline analyzer's own: the body arbitration replaced the analyzer's two-storey body (13 rooms, 22 openings, 2 balconies) with a one-storey body built from the outline, on one contradiction against none, and three differences — the gables' recesses, glazing and balconies among them — have no operation that could correct them. The first run kept the analyzer's body on the same pictures: the remote reading differs from run to run.

So this build does NOT give "paste the link and Marcówki look as they do now". The phone analyses offline with no remote reader (by contract no client holds a key), and no host is configured in this repository. Next, in this order: an arbitration that weighs what a replacement loses; operations for a gable's recess, a balcony and a raked glazing on an outline-built body; then a host.

## The storybook's roof trim

The storybook look painted a roof's own body (its edge under the tiles, a flat roof's edge band) slate, and the trim, the gable frame and the dark facade beside it plum: two darks under the tiles. Only the tiles are painted as roof now; the roof's body and trim take the facade's finish of the same colour.

## What is not verified

Android UI is seen by the OWNER on a phone only. Here the piece motions were checked on the check renderer from the same per-vertex data (a tile wave with open gaps over the battens; a roof laid tile by tile), and everything else by unit tests of what the renderer is handed.
