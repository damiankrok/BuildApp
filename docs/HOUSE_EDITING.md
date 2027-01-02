# House editing (1418)

OWNER, 2026-12-22: the analyzer builds the house more or less; the owner finishes it — the length of every wall, walls
added and taken away, windows, every edge, dormers added, moved and resized, terraces, timber frames, the colour and
material of a wall, columns, a longer roof: everything that can be edited, the way the fence already is.

## Shape

```
finger → HouseEditor (Kotlin, edit/) → embedded Node, one process per editing session
       → packages/editing: Edit → BuildingCommands → validated model → compileBuilding → scene bundle
       → the renderer swaps the house in place
```

- **One truth.** The accepted semantic model changes; the scene is derived from it. The app holds no rule about walls or
  roofs and never edits a mesh.
- **The source stays.** The delivered model is never overwritten. The owner's edits are a log beside it (`edits.json`:
  schema, the base model's id and hash, the edits in order). Model and scene are what replaying the log gives. An
  analysed house keeps its evidence; what the owner set is `USER_CONFIRMED` (`setEvidence`), and only an edit may say so.
- **The engine describes, the app draws.** `INSPECT` answers with parameters, limits, handles on the house, actions and
  what may be added there (`packages/editing/src/protocol.ts`). A new editable element needs no new screen.
- **A side of the house is one thing to the hand.** The model keeps a wall per storey; `face:<wallId>` names all of them
  in one plane (`faces.ts`). It is no object: its sheet lists its `parts` and its `outline`, and every edit of it is one
  of its walls'. Where one wall is the whole side, `face:` is refused and the wall itself is meant.
- **Handles may belong to a frame.** `LOCAL` runs along the thing's own slope, `WORLD` level and plumb; the app shows one
  set at a time and adds an arrow for each way of a MOVE.
- **One gizmo in the middle of the thing** (`ui/edit/EditGizmo.kt`). The engine lists handles; the app sorts them into the
  three things an owner does. *Przesuń*: `MOVE` handles and the axes that only carry (`push`, `sill`, `x`, `z`, `elevation`,
  `eaveHeight` …), cones. *Skaluj*: the rest, cubes on arms that point at the edge they move. *Obróć*: a `TURN` handle, a
  ring. Arms lie along the engine's axes and never step aside for one another; where two edges go the same way each keeps its
  arm at its own edge. `CORNER` handles are not shown: their two sides are.
- **`TURN`** turns the thing round `at` about its one axis, right-handed in the model's frame, in degrees. `rotation` turns a
  partition or a free wall, a stair and steps in the plan; `pitch` makes a roof steeper, and there up is steeper.
- **Ids survive.** A moved wall is the same wall: costs, photos, progress and room names hang on ids. A split keeps the
  id on the longer piece. New ids never reuse a removed one.
- **What stands on a thing goes with it.** Pushing an exterior wall stretches its neighbours, and moves the slabs, rooms,
  roof edges, partitions' ends, openings and finishes that belong to it, or the edit is refused with a reason. A house is
  never left open, crossed or without the wall under its roof.
- **The owner's word is last.** The general delivery rules (heads aligned, colours unified, lights made alike) are for
  what the analyzer read. After an edit only rules that finish geometry may run, never one that undoes the edit.
- **Refuse in words the owner understands**: a code of `vocabulary.json`, the object it concerns, and the limit when
  there is one.

## Files of one house

`files/edits/<scene key>/`: `edits.json` (truth), `model.json`, `scene.json` (derived; opened without the engine at start).

Beside each shipped scene the app carries `scenes/<scene key>.model.json`: the accepted model in its canonical bytes
(`serializeModel`), written by `npm run mobile:export-scenes` (`-- --models` for these alone). It is the whole input of
`OPEN`: the room table the app shows beside a house lives in `scenes/index.json`, not in the scene, so an edited house
keeps it by keeping its key. The scene compiled from an unedited `<key>.model.json` is the shipped scene, byte for byte.

`edits.json`:

```json
{ "schema": "buildapp.house-edits", "schemaVersion": 1,
  "base": { "modelId": "…", "sha256": "of the model file the edits were made on" },
  "engine": "sha256 of the program that derived model.json and scene.json",
  "nextSerial": 8, "revision": 11,
  "steps": [ { "serial": 1, "edit": { "type": "SET", "target": "…", "values": { "push": 0.5 } } },
             { "serial": 7, "edit": { "type": "RESET" } } ] }
```

- It is written first, whole (temporary file, then rename). `scene.json` and `model.json` follow; when nothing is edited
  they are removed and the shipped scene stands.
- `serial` numbers every edit ever made on the house and is never given twice; the ids of what an edit makes carry it
  (`wall-e7`), so an id is never reused, and the same log always gives the same bytes.
- RESET is a step like any other, so it can be taken back after the app was closed.
- Another base model or another program: the log is replayed on what is there. A step that no longer applies is passed
  over, kept in the log and reported (`EDITS_SKIPPED`, `count`).
- A log that cannot be read is set aside (`edits.unread-….json`), never deleted.

## Program

`apps/house-editor` (`node build.mjs --out <dir>`): `main.mjs`, `editor.mjs`, `manifest.json`. JSON lines, one request per
line on `--control-fd`, one reply per line on `--events-fd` in the same order; first line `{"ready":true,"protocol":1}`;
it ends when its input ends. `state.scene` is an absolute path inside `work`.

## Walls, openings, finishes, storeys (what the numbers mean)

- `push`, `offsetStart`, `offsetEnd` are ways to go, 0 where the thing stands now: `push` out of the house (a partition:
  along its normal), an offset makes the wall — or the opening — longer at that end. `length` gives at the end, or at
  the start when the end cannot.
- What moves with a wall is found by geometry (`wall-push.ts`): the walls of its line that touch it, over and under it,
  a second leaf; the walls standing on it stretch; floors, rooms and terraces have that edge moved; what is fixed outside
  goes along; `RoofFollow` brings the roof. Limits are found by trying the edit, so a limit is where refusing starts. A
  partition may be carried past a door it cannot stop at: inside its limits it can still be refused there (`NO_ROOM`).
- SPLIT cuts every storey of the line at one place, clear of openings. The parts are marked `corner:e<n>`: from then on
  they move apart and the engine makes the return wall between them; brought back into line the return wall goes.
- `height` of a wall that carries the house is its storey's: everything above goes with it. Under the roof a storey's
  height is the lowest top of its outside walls.
- A handle's axis carries `guides` (`snapping.ts`): the values at which the moved edge, face or middle comes into line with
  something of the house, nearest first, what that is, and the line to draw while it holds. `snaps` is the same values
  alone. The app stops at them; a typed value is taken to the millimetre, only the limits hold it.
- Every handle's number is also a parameter, so it can be typed. `distance…` are the clear distances a tape measures, face
  to face: `distanceStart` / `distanceEnd` from an opening to the ends of its wall (outside, to the corner; on a partition,
  to the walls it stands between), `distanceOpening` to the nearest opening beside it, `distanceMinX` … `distanceMaxZ` from
  a wall, a partition or a column to the next wall on that side of the plan. Setting one moves the thing in hand. A
  parameter's `line` is where its tape lies on the house.
- What is added at a touched point goes to a guide within 20 cm, else to 5 cm of the plan.
- `width` alone grows to both sides; a side handle (`offsetStart` / `offsetEnd`) moves one. A window, a door and their
  opening are one sheet. An opening through two leaves stays one opening in both.
- `colour` / `finish` give a wall a material of its own or an equal one already there. `scope`: `THIS` (default),
  `FACADE` (walls of the same side), `HOUSE`; sent alone it spreads the wall's look. `frameColour` is
  `frameMaterialId` of the unit (a material with finish `METAL`), read by the looks only on frame parts.
- FACADE_ZONE is a `SurfaceRegion` with `layer`: it stands a skin proud of what it covers and leaves it whole.
- ADD WALL / PARTITION: from `at` to `values.x2`, `values.z2`, squared to the house, ends drawn up to a wall within 0.4 m;
  without an end, off the wall touched across the room (a WALL: 2 m out).
- A partition taken away joins the rooms it parted under the larger one's id and name; one that runs right across a room
  makes two.

The sweep `packages/editing/test/every-object-*.test.ts` tries every object of every shipped house this way.

## Roofs and what stands over and round the walls (what the numbers mean)

- A gable roof stated whole (`roofs`) is stated as planes under the same id the first time its form is changed
  (`roof-planes.ts`): the same roof to the millimetre, except that a rooflight's sides are then plumb.
- `RoofFollow`: a wall under an eave takes its slope along, a wall under a gable the gable; pitch, eaves' height and overhang
  stay, the ridge moves. Over a part pushed out the slope runs on down; over a part pushed in the roof stays.
- `overhang…` runs the rafters on down their slope. `pitch` and `ridgeHeight` stretch the roof up from the walls: nothing
  moves in plan, so hips, valleys and dormers stay where they are. `eaveHeight` lifts all of it and the walls under it.
- A dormer is laid out again from its few numbers under its own ids; its window keeps its share of the front.
- A floor's straight edges (`edgeMinX` …) are each as far from the side across as the number says, its other edges go square to
  themselves (`edge-n`); a side against a wall is the wall's and has none. Railings, steps and columns at an edge go with it.
- A column reaches the balcony, beam, canopy or soffit over it and does so again after either changed. `TIMBER_FRAME` is a
  `PERGOLA` assembly in one hand, whichever stick is touched; stretching keeps the number of rafters. A canopy is a
  `CANOPY` assembly with a plate; its sheet's kind is `ROOF`.
- The stair keeps its flights' lengths when the number of steps changes; its hole and the walls stepped under it go along.
- Tapes: a column and a frame measure to walls; a dormer, a rooflight and a stack to the slope's edges and to what stands
  beside them, along the slope.
- What a delivered plan drew a few centimetres into something else (a rafter in a soffit, a stack at a stairwell) is
  allowed to stand so again: the rules leave that much.

The sweeps are `packages/editing/test/roofs-*.test.ts`; `BUILDAPP_EDIT_SWEEP=full` compiles every single result.

## In the app

- `edit/NodeEngine` runs the program in the process `:editor` (`HouseEditorService`, the same service as the analyzer's)
  and holds its own ends of the two pipes. `edit/EngineHouseEditor` is the session: one change at a time, the newest
  preview only, a fallen engine started again and asked by `revision` whether it had saved the change. The process is
  let go 45 s after the app leaves the screen and comes back by itself.
- Beside the engine's files the app keeps two of its own: `delivered-<hash>.json`, the model as delivered, for `OPEN`; and
  `standing.json`, which says of which `edits.json` and of which delivery `scene.json` is. While both still hold, a start
  opens `scene.json` and no engine runs. Otherwise the delivered house is shown, the engine replays once in the background
  and the result takes its place; if that fails the edits stay where they are.
- An edited scene takes the place of the one on the screen in one frame (`PreviewViewModel.stand`, `HouseChange`,
  `FilamentModelRenderer.prepareNext` and `exchange`): equal meshes are drawn again, new ones are uploaded a few
  milliseconds a frame while the old house is drawn. An edited bundle has to keep the model's id: costs and progress hang on it.
- `ModelScene.site` is the delivered house's box. The plot, the garden and the island are measured from its middle, so
  they stay where they are when the house grows.
- An analysed house can be edited when its `model.json` came with it (from 1418 on).

## Words

`packages/editing/src/vocabulary.json` lists every code. Android has a Polish string for each; a test compares the two.
The engine may add a code; it never uses one that is not in the file.

## The plan (1428)

- `PLAN` (`plan-view.ts`) gives every storey as shapes in the model's frame: walls cut at eye height, holes, leaves, rooms with
  their area, stairs, stacks, terraces. With `edit` it is the plan as that edit would leave it, nothing saved; with `delivered`
  the plan of the house as it came. A window with its sill over two metres above the floor is not on that floor's plan.
- `CHANGES` (`changes.ts`) compares the house with the delivered one: what was added, taken away and changed, by object and
  number, and `checks`: what a designer has to look at. A check is a question, never a verdict on safety or law.
- A room is edited like anything else (`room-sizes.ts`): `area`, `width`, `depth` and a `SIDE` handle on each side. They move
  walls, partitions before outside walls; no room beside is left under its own size or 1 m², whichever is less.
- `PlanMarks` is the one drawing for the sheets and the DXF. Since 1429 the plan is not a screen of its own.
- `PlanSheets` (A4, to scale, plain shapes without Android) becomes the PDF; `PlanDxf` writes R12, one unit a metre, storeys
  beside each other. Both go out through the app's FileProvider only when the owner sends them.

## From above (1429)

- The house itself is edited from above: the roof and the storeys over the open one are off, the camera stands over it
  (`OrbitCamera.overStorey`) and the plan's shapes serve only to find what is under the finger and to say areas.
- `PREVIEW` with `solid` (a storey's id) answers without lines: `moved`, objects that only went from their place; `solids`,
  meshes of those that come out in another shape; `hidden`, what the solids replace and what would be gone; and `plan`.
  Moved and solids laid over the standing storey are the storey after `APPLY` (`from-above.test.ts`).
- `LiveHouse` keeps the last answer. What goes with the thing in hand goes on with the finger until the next one; it is
  valid only over the scene it was asked of and is dropped when the changed house takes its place. It is never saved.
- `EditAbove` turns a finger into the same edits the handles make (`FlatHandles`, `Carry`): across a wall it is the wall,
  along it an opening. A refusal leaves the thing at the last place the engine agreed to, and that is what is applied.

## A part of a wall (1430)

- One wall of the model may run past several rooms. `INSPECT` answers with `run`: its pieces, cut where other walls meet it
  and at the storey's rooms. `REMOVE` with `span: { from, to }` (metres along the wall) takes only that stretch.
- The span is widened, never narrowed, for what cannot be cut or left: a door or window goes whole, a rest shorter than
  0.3 m goes too. The longer rest keeps the wall's id, a second rest is a new wall; rooms on both sides are joined as after
  a whole wall is removed.
- In the app: **Usuń** → a red piece (the one that was touched). A tap adds a neighbouring piece, the two ends can be
  pulled, **Całą ścianę** takes everything. One undo brings it back.

## Walls at an angle

`angled.ts`. A wall drawn between two points takes the angle of the points: a right angle within 6°, 45° within 4°, else whole
degrees. Its ends are cut to the faces they meet (`hairlines.ts`), rooms are cut along it and healed when it goes, and it can be
turned later. A partition turned across a narrower place is cut to fit; undo gives its length back.

## Corners of the house (1431)

`wall-skew.ts`. An outside wall with a corner at each end can be turned, and each corner can be moved by itself:

- `corner1Out` / `corner1Along` (its start) and `corner2Out` / `corner2Along` (its end) are ways to go, 0 where the corner stands,
  on the handles `cornerStart` and `cornerEnd`; `rotation` turns the wall round its middle, 0 square to the house.
- The wall is laid through two points on every storey; the walls that meet it slide along themselves or turn to it. Rooms, slabs,
  terraces, platforms, pergolas, railings, steps and chimneys on it follow; partitions stop at its faces.
- Where the roof would not cover the wall, the wall is first pushed out square, which takes the roof along, and then turned.
- Refused, with the object in the way: past stairs, chimneys, partitions, doors and windows that would not fit; a wall split
  in parts. A balcony on the wall turns with it, its railing along its new edges (1438). The limits on the axes are not measured: the picture stops at the last place the house takes.
- `houseWay` (what 0 degrees is) is the way most of the outside walls lie, so one turned wall does not turn the house.

## Windows with corners of their own (1431)

- `Opening.outline` is a convex ring in shares of the opening's box (`opening-shape.ts`); the hole, reveals, frame, glass and facade
  are cut to it. `windowShape` gives a triangle, house, trapezoid or octagon to begin with.
- Handles `corner-n` go two ways across the wall, `edge-n` square to the edge. Between 3 and 8 corners. Such a window is fixed.

## Columns and beams turned and leaning (1431)

- `rotation` turns a column or a beam about the plumb line; the columns under a beam go round with it.
- `leanX` / `leanZ` lean a column up to 40°: the foot stays, the head is cut level at what it carries. The handle `head` does both.

## The house changing under the finger (1431)

- `PREVIEW` with `solid: '*'` (`WHOLE_HOUSE`) answers for the whole house as `solid: <storey>` does from above: `moved`, `solids`,
  `hidden`. Roofs and covered terraces come as `lines` until the finger lifts.
- In the app the gizmo has a fourth mode, „Rogi” (`GizmoMode.SHAPE`), where a sheet has `CORNER` handles. From above a corner takes
  the place of the wall's end („Przesuń rogi”).

## Posts joined to the house (1432)

`joints.ts`. A post can stand free or be joined at its head; `joint` on its sheet offers what is in reach of it and not blocked:

- `ROOF`, `FRAME`, `BEAM`, `SLAB`: the post goes on to the under side of it and is cut to that. `WALL`: a leaning post is cut to the
  wall's face, an upright one is held by a level arm. The reach is 2.5 m sideways and 3.5 m up.
- The piece between is one linear solid `<post>-joint`, hosted by the post, with a `CONNECTED_TO` relationship to what it holds.
  Tapped, it opens the post's sheet; it goes with the post.
- After every edit `rejoined` makes the joint anew, so a post that is moved, leaned or resized stays joined, and so does one whose
  roof has moved. Where that is no longer possible the joint is left out. Setting the height by hand frees the post.
- The foot is cut level at the ground or slab it stands on, whatever its lean.

## Legs of a gable frame (1432, 1433)

`frame-legs.ts`. `legs` keeps both, one or none; `footLeft` / `footRight` stand a leg's foot out by up to 3 m, cut to the ground. A
frame stays one plate, so its corners have no seams. Seen from in front, the panel's start is on the right.

## Roofs over any outline (1432)

`skeleton.ts` is a straight skeleton with weights: a hip roof over any simple outline, with notches and slanting sides; a gable end is
a side of weight 0. `sketch-roof.ts` uses it whenever the outline is not a rectangle. Turning a wall turns the slopes over it
(`roofsTurned`).

## When the engine falls (1432)

- Node starts once in a process, so the editor, the sketch and the analyzer each have their own (`:editor`, `:sketch`, `:analyzer`).
  The bridge exports its own `JNI_OnLoad`; without it Android refuses to load the library. `EngineLibraryTest` reads both.
- An engine that fell is started once more by itself. Then the app says so, and „Kopiuj opis błędu” copies the reason
  (`EngineFault`): version, Android, phone model and the engine's words. Nothing is sent.

## Parts, walls that stand by themselves, one row of words (1433)

- **A leg is a thing** (`frame-parts.ts`): `leg:start:<frame>` / `leg:end:<frame>`, kind `FRAME_LEG`. `INSPECT` takes an optional `at`
  (model frame) and answers for the leg that is there; without `at`, or on the band, for the frame. `depth` carries the leg out in front of the
  frame and stops at the edges of balconies, terraces and platforms; what stands out is a `WallPanel` of role `SCREEN` hosted on the
  frame, id `<frame>:reach-start|end`, made again from the leg after every edit (`reachesFollowed`). `width`, `height` (of what
  stands out), the foot, the look and `REMOVE` are the leg's own. `depth` of the frame itself is the roof's overhang on that side.
- **`SCREEN`** (`screens.ts`) puts up a wall panel on the plot, a terrace, a platform, a balcony or square to a wall. One hosted on a floor goes up,
  down and along with it (`screensFollowed`) and goes when the floor goes.
- A balcony, terrace or platform free at both ends goes as a whole: `slide` (x) and `across` (z), handle `move`.
- A sheet may carry `outline` for a thing the scene does not draw by itself (a side of the house, a leg).
- **The glass** (`EditTabs.kt`, `EditRows.kt`): one row of words — Przesuń, Wymiary, Kształt, Obróć, Wygląd — says both what the arrows on
  the house do and which numbers stand under it (`EditTab`). Everything under a word is in sight: cells two abreast, more than six of them
  are pages (`pagesOf`), pictures and colours wrap in rows. No row scrolls sideways. A choice opens its own page (`EditPage.Option`).
  A new parameter needs no layout: its group puts it under a word, and an unknown group falls under Kształt.
- The foot has back, add and done; „Ponów” stands there only while there is something to do again. „Przyciąganie”, the arrows' direction,
  „Zmiany” and „Przywróć” are in the menu. „Dodaj” shows kinds (`AddKind`), at most eight pictures at a time.

## Every way (1438)

- **Floors of any shape** (`floor-shape.ts`, `floor-lines.ts`, model `floor-outline.ts`). A balcony, terrace or platform is an outline with
  an optional radius for each corner. `corner-n` goes two ways, `edge-n` square to itself, `rotation` turns it: held at one wall it stays
  there and its sides run on to the wall or are cut at it; in a nook it turns about the nook's mouth; held round a corner it does not
  turn. `rounding` bends every free corner; the railing bends along. A side that is partly behind a wall gets a corner where the wall
  ends (`asHeld`), so a balcony drawn out of its nook has free sides from there on.
- `joint` on a floor carries its edge on to the next surface within reach: `SLAB` another floor, `ROOF` a flat roof, `WALL` a wall it
  faces; `FREE` leaves it. The floor takes the height of what it reaches, and the railings of both open where they meet (`Seam`).
- What is on a floor goes with its corners, not with its box: railings, steps, columns under it, screens on it (`follow`, `askew`).
- **A partition leans** (`Wall.leanDeg`, `geometry/lean.ts`): `lean`, handle `head`. The wall is built plumb and leant afterwards with its
  openings, windows and doors, the way they open included; the foot stays, partitions that end on it follow its face, its top meets
  the roof where it arrives. An outside wall carries the roof and does not lean.
- **A chimney turns** (`Chimney.turned`; `footprint` stays the box round it) and each of its four sides goes by itself. The corners of the
  square hole beside a turned stack are roof again (`besideStack`).
- Rooflights and dormers: `offsetStart`, `offsetEnd`, for a rooflight also `offsetTop`, `offsetBottom` move one side; the width typed still
  grows evenly.
- A frame on a wall comes off it with `push` and gets posts at the back; free, it turns and has all four sides at any angle.
- Held on purpose: a gable frame goes where its roof's edge goes (`depth`); a railing stands on its floor's edge; stairs turn by quarters;
  storeys and slabs go with their walls.

## One thing, one thing in the model (1439)

- **The deep band before a flat roof is a beam** (`detachRoofBands`, delivery rule 14; from 0.3 m deep, on one side of the roof): a
  linear solid `<roof>:beam` with its own underside finish (`soffitMaterialId`) and its own sheet metal (`beamCoping`, hosted by the beam).
  The roof ends behind it. It has a side each way (`sidesOf`: `edgeMinX` … `edgeMaxZ`), so it is drawn out to the left once no balcony
  is there; it goes with the wall it lies against, and its metal is laid again after every edit that touches it (`metalFollowed`). A wall
  flush across its end goes up to the top, so the side of the house is one surface.
- **A finish is a part of the wall's face, not a plate before it.** A seated `SurfaceRegion` is cut out of the wall's own triangles
  (`facesFinished`); the mesh stays the wall's (`objectId`, part `WALL`) and says which finish it is in `surfaceRegionId`. Only the linings
  of an opening's jambs are still pieces of the region. `mergeFinishRegions` drops what a region says twice and the threads of an outline.
- **What has not changed is not worked out again** (`geometry/kept.ts`): each record keeps its last three answers under the
  circumstances they were made in. `house-of-parts.test.ts` holds a house compiled this way to the one compiled from nothing.
- On the phone: an edited house is drawn at most sixty times a second (`FramePace`), the garden rests six seconds after the last touch,
  a preview is asked for at most twenty-five times a second, and a solid under the finger keeps its buffers (`LiveSolids`).

## Surfaces that meet, pairs, chimneys (1440)

**Surface to surface** (`fitting.ts`). A level beam whose end comes to a slanting side of a balcony, platform, terrace, slab or
wall is cut along that side (`startCut`/`endCut`), so the whole face lies on it and not one corner. The end snaps to where it
meets that surface; a turn snaps parallel and square to slanting sides near by. Another length of that end drops its old cut
first. The undersides of slabs and balconies and the four sides, top and underside of level beams are guides like walls are.

**Pairs** (`symmetry.ts`). The model holds a constraint `SYMMETRY` with the two things and the plane between them. `PAIR` makes
one (`with: id`) or lets it go (`with: null`); both must be of one kind, or the answer is `NOT_ALIKE`. The plane is the middle
of the house or of the wall when that is within 0.75 m of halfway between the two, and halfway otherwise. After every other edit
the twin follows: an opening by its record (ring, panes, hinges mirrored), anything else by the numbers of its sheet. If the
twin cannot follow, nothing is changed. A sheet carries `twin` and the action `PAIR` where a pair is possible.

**Chimneys** (`roof-carry.ts`). A chimney keeps its height over the highest roof within three metres of it, and comes out at
least 30 cm, whatever is done to the roof: pitch, ridge up or aside, height.

**What is kept between two edits.** A compiled mesh whose triangles and neighbours are as they were is the same object again, so
it is not welded, flattened or written out a second time (`weld.ts`, `mobile-scene/serialize.ts`). The file is the same to the
byte as one made from nothing (`engine.test.ts`).

**In the app.** No number stands on the house at rest; one is shown by the finger during a pull and for a second after. The glass
is drawn down to its four words and up again (`EditSession.fold`, remembered); "Wygląd" brings it up by itself. "Przyciągaj"
stands beside the glass, "Symetria" among the actions of the thing in hand.

## Edited from outside first; the path from the door (1442)

- The editor used to open from above until the owner chose otherwise, and so did a wall or a balcony held on the whole house. It now
  opens on the whole house (`editFlat`, a new key, off at first). A thing that was held is edited in the view it was held in; the view
  from above is for whoever chose it, and remembered.
- `PathAxis.from` took the terrace for lying inside the house as soon as anything reached further out than its edge, and led the path
  out at the side, beside the drive. What counts now is the ground before the door (`Footprint`, the solids near the ground, not the
  boxes round them): while it is free the path goes straight ahead.

## Every dimension by hand, any flat side, the whole gizmo (1441)

What the owner met in 1440, and where each came from:

| Seen | Cause | Now |
|---|---|---|
| A number in the panel with no handle | `sidesOf` gave sides only to deep level beams; nothing gave a handle to the thickness of walls, roofs, balconies, canopies, screens, to a storey's height, to a column's sides, to the foot of a frame | each has one; `every-dimension.test.ts` walks the demo house and fails on a size without a handle |
| A beam stops when one corner of a balcony touches it | `fitting.ts/ahead` wanted both corners and the middle of the end before the side | 2 cm of the end before a side is enough; the end is cut along that side's line, so what stands out past it ends in the same plane |
| The underside of a frame beside a drawn-in balcony cannot be taken | the leg had no number for its foot, and its outline was its front only | `offsetBottom`, with the top and underside of floors near by as guides; a balcony's rest that lay in the leg's place makes way (`withFeet`) |
| Two arms of the gizmo, or a part of it off the picture | `Gizmo.outward` left out a line with a free end on either hand; the gizmo kept only 60 % of an arm from the edge of the picture | both ends are there, a way that cannot be gone is a faint stub, the whole tool stays in the picture |

**Engine.** Differences from where a thing stands are `offsetTop`, `offsetBottom`, `edgeMin/MaxX/Z`; they read 0 and keep their
meaning in the log of edits. Thickness grows the way the thing is fastened: an outside wall inwards, a partition both ways, a pitched
roof upwards square to its slope, a flat one downwards. The band over the legs of a frame has `thickness`, its upper line stays
under the roof.

**Flat sides** (`FlatFace.kt`). After a touch the app reads the flat side under the finger off the drawn triangles: what lies in
one plane and holds together along more than a point. It is read anew after each change (nearest side that looks the same way), so a side
that has only just come to be needs no name and no id. `Gizmo.facing` finds what pulls it: a handle that goes its way and stands in it,
else what carries the thing along that line. It adds no truth: the edit is the handle's own.

**Gizmo.** A `TILE` between two arms is a handle with the axes of both (`a&b`), so `HandlePull` solves it as it does a ball. Of the tiles
between the same two lines only the one turned to the eye is shown. Red is the level way nearer to the house's front on
everything, green the one across it, blue up. `face|key` is the handle `key` taken at the touched place.

**State.** Modes, words, the chosen word and the arms are worked out in one derived state. As five that followed from one another, a
read outside a frame could meet two of them from different moments and Compose threw.
