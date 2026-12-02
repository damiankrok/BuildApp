# ADR v3.59.0: a roof built piece by piece, flashings, a parapet's coping, one eave board

Status: accepted. These answer the OWNER's points on APK 1376 (2026-12-02; two pictures of the source's renders and four screenshots):
- "ten gruby pasek nad garażem to tak naprawdę jest blacha … wygląda, jakby elewacja była nie w linii z kontynuacją na domu, a jest w linii, tylko tam jest blacha górą";
- "z przodu i tyłu domu jest takie jakby obicie przy dachu zachodzące na elewację, bo w modelu zrobiłeś kończące się dachówki bez wykończenia";
- "wiele linii … widać w widoku Makieta … widać, że ściana jest dzielona na elementy w momencie, jak jest płaska … okap dachu nie był po całej długości. Analizator powinien to wykrywać i scalać";
- "dach fajnie faluje pojedynczo, ale dzieje się to dopiero po animacji pojawienia się dachówki, a powinno być właśnie to animacją pojawiania się dachu";
- "listewki dachu powinny być przejrzyste pomiędzy … fizycznie model 3D prostokątów … ma być pusto, tak że listewki przylatują jak budowanie lego i na to animacja dachówek. Tak że jak się listewki pojawią, to będzie widać, co jest pod nimi".

## A roof is built, not set down

A roof that carries a covering in the look shown is no longer dropped onto the walls whole (the `DROP` lift) with its tiles laid and a wave after them. It is BUILT (`presentation.RoofBuild`, 4.5 s):

1. **Rafters** come in one by one along the roof (1.2 s).
2. **Battens** across them (from 0.8 s, 1.3 s).
3. **Tiles arrive as the wave** (from 1.9 s, 2.6 s): a tile appears at the front, rises 0.22 m with the crest along the plane's normal, tipped about its head, and lies down behind the crest. The wave IS the laying; there is no second wave.
4. When the last tile lies, the roof's own body and its flashings are drawn.

While it is built the roof is BARE: its own surfaces are not in the scene (`FilamentModelRenderer.setRoofBuilds`, `syncSurfaces`), so what stands under the timber — the attic's walls, the rooms — is seen between the members. Nothing is uploaded or rebuilt: the timber and the tiles are the `pieces` material's `assemble`, one parameter per kind of piece; a roof left out of the builds is whole.

The `pieces` material has one motion, `assemble`, with two ways to arrive: `w > 0` straight down `w` metres (a rafter, a batten, a board), `w < 0` as the wave (a tile, the crest `−w` high). The separate `wave` parameter of v3.58.0, `TileWave` and `setWaves` are gone.

In a look that draws no covering (the line and technical looks) a roof is set down as before.

## Rafters and battens are members

`RoofStructureMesh` (was thin strips lying on the roof's plane): RAFTERS 0.07 × 0.16 m hang under the plane about 0.8 m apart, BATTENS 0.05 × 0.03 m lie on them under the head of every course. Each is a box of its own with all six faces and its own piece data; nothing is drawn between them. The rafters lie inside the roof body's own thickness, so a whole roof hides them; the tiles' `lift` is 0.034 m, over the battens. Sizes are display assumptions.

**Still not a roof module of the model**: there is no rafter, purlin or dormer in the schema, the compiler or the registry. The members are presentation derived from the compiled roof planes, as the tiles are.

## Flashings close the covering

`RoofFlashingMesh`, laid by `RoofCover` per plane (general; no house is named):
- a **verge flashing** along each side of a plane that runs straight up the slope at the plane's own edge: 0.11 m over the tiles' ends, turned down 0.13 m onto the gable's face, 12 mm proud of it;
- a **ridge capping** over each level top edge, 0.14 m down each slope, carried on to where the two slopes' cappings meet.

Sheet metal in the covering's colour a step darker. Drawn with the covering, once the roof is whole. Batten ends stop 4 cm short of every edge and no longer show past the tiles.

## A parapet ends in a coping

`assignParapetCopings` (a delivered rule) and the member role `COPING` (additive). The parapet of a flat roof is its edge band and the walls standing on its edge. Round its outside — never where it abuts something taller, never on the roof's own side — runs a SKIRT of sheet metal 15 mm proud of the face, and over its top lies a CAP 6 mm thick, both in the roof's material. They lie against the parapet, not in it: the first version was one solid per wall, which the closure audit rightly reported as intersecting the walls and doubling faces at the corners in nine models; the cap and the skirt add no finding in any of the 129. Where a balcony adjoins the roof with its top no more than 0.1 m under the parapet's, the skirt comes down to the balcony's top: the render of the two meets in ONE line and what stands above it is metal. On the showcase the garage's band stood 5.6 cm over the balcony's as a taller band of render; it is now the same band under a 5.6 cm skirt. Nothing of the parapet moved. Parapets square to the model's axes only. The closure audit knows a coping beside a balcony is the roof's member, not the slab's fascia.

## One eave board

Over a gable frame the eave's face was continued by a piece over each frame only (v3.55.5), which met the roof plate's own eave face in a seam and was a different part: two tones in the clay look, an outline of its own, an eave that read as stopping at the frame. It is now ONE board at each eave along the whole roof (`<roof>:eave-board`), over the plate's own face and both frames' sides.

In the clay look a facade frame takes the wall's value (0.86): a frame in the plane of its wall is one surface with it.

**Not done, named.** The OWNER asked that the analyzer DETECT flat surfaces cut into elements and merge them. There is no such detector: two of its symptoms on this house are removed at their causes (the eave pieces, the frame's tone). A general pass — coplanar, adjoining faces of one finish across elements, reported and compiled as one surface — is the next step here.

## The path leaves the way the door faces

The scenery's path chose the edge of the house's box its terrace lay nearest to. A terrace across a corner lies at two; the coping's 15 mm overhang moved the box and the path went out by the side. A door is thin along its own normal: among the edges the terrace lies at, the one on the axis the door faces along is taken first (`PathAxis.from`).

## What is not verified

Android UI is seen by the OWNER on a phone only. The build was checked on the check renderer from the renderer's own data (the timber with the house visible between the members, the tiles arriving as the wave, the flashings on the whole roof) and by unit tests of what the renderer is handed.
