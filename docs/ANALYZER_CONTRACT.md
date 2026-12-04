# BuildPlan — source-to-model contract

One place for analyzer semantics. Workflow is in `AGENT_PROTOCOL.md`, active
scope in the OWNER brief, product in `APP_SPEC.md`, measured results in reports.
These are responsibilities and observable behaviors, not a mandate for new
packages, services, a general DSL or an event-sourcing framework.

## 1. Source, interpretation, decision, application

Preserve four distinguishable states using existing types where possible:

1. Source observation: exact bytes/frame/crop, raw text or visual cue, units,
   uncertainty and competing readings. Later inference does not rewrite it.
2. Interpretation: role, measure kind, line/endpoints/faces, host, storey and
   relationships. A correct number on another host is not a correct measurement.
3. Accepted decision: chosen value/family/topology, premises and per-property
   provenance/authority. Rejected/unknown alternatives remain inspectable.
4. Applied result: what the final program/model built, changed, clipped or omitted,
   with reason and links to the decision. Final graph and model share a revision.

Do not mark the applied fitted size as the literal source size. Do not keep a
stale accepted snapshot after later alignment/repair/emission changed the result.
Raw evidence graphs can remain immutable; expose the actual accepted/applied
states alongside them rather than falsely renaming the old snapshot final.

## 2. Meaning and authority per property

elevation, height, wallTop, slabTop/underside, eaves, ridge, terrain, sill, head
and width have separate provenance. A measured flag for a level bundle cannot
promote a conventional2.80m wall height to PRINTED/SOURCE_EXACT/L2.

Differentiate clear height, floor-to-floor, slab thickness, floor finish, wall
top/knee wall, eaves and ridge. A vertical number or every level mark is not a
new storey. Clear height plus the same slab's thickness can yield its top from
the lower finished floor; it does not establish the next finished floor without
floor-build-up evidence. An eaves mark is not automatically an attic floor.

Use explicit typed roles/reason codes/references, not parsing human `why` or an
exact English `unresolved` sentence. Description changes must not change geometry.
UNKNOWN is allowed; rejecting all readable evidence is not successful coverage.

## 3. Proposals and corrections

Each affected property/relationship has one admission policy shared by callers.
Readers propose; alignment/repair/fit do not have conflicting rights to overwrite.
Admissibility checks meaning, source authority, host, storey and physical relation.
The latest mutation is not automatically the strongest evidence.

Door sills refer to their actual floor/landing/step, including split levels.
Do not raise a door off its access surface just to fit a visual extent. Do not
force a source-supported step to global0. Refusal of a view's height authority
must be respected by every consumer of that height; it need not erase a supported
profile, color or other independently admissible property of the same image.

Balcony access can be supported by observed platform/leaf/context before its
slab is successfully built. Missing emitted slab does not prove a French window.
A floor-height pane alone does not prove a door or garage gate. Distinct views
and repeated OCR candidates must not duplicate one physical opening.

### 3.0 The reader describes, the analyzer places (v3.60.0)

A CHECK reports differences between the sources and the model. A DESCRIPTION
(`MODEL_DESCRIBE_SYSTEM`, wiring `describe`, off by default) is another question
with the same typed answer: the geometry stands; for each element of the model's
index the reader states what it IS as a source picture shows it — module, roof
module, terrace surface, lining. The model holds where and how large; the
catalogue and the compiler make the element. Only the describing operations are
taken from that step, and a side's finish zones are not among them: they are the
elevation reading's. A field a picture does not show is left out. Every exterior
opening, rooflight, terrace, balcony, gable frame and pitched roof is accounted
for by its id — described, already so, or not found — and an answer that leaves
ids out is asked for once more. Nothing reviews a stated module against the
source afterwards: its measure is the model taking it.

The finishes of one side stated together are ONE observation: the zones of one
transaction read on one picture are consumed together and share the wall faces
they fall on. A sketch's zones keep a face that already carries regions; a
reviewer's or a description's replace what the faces they speak for carried.

An elevation's scale comes from the side's walls; where that fails by the eaves
row, it is tried at the side's silhouette (walls of every side and wall panels
standing in the outline) and stands only if the model's eaves or ridge land on
the drawn rows.

### 3.1 Stated relations (v3.58.0, registry 1.11.0)

A reader may state what BELONGS TOGETHER, separately from where it measured it. A
relation is not a number: the related element's own geometry decides the place,
so a relation survives a box that is some way off.

- `SET_FINISH.alignTo`: ids of the element index (an OPENING, a BALCONY) whose line
  an edge of the finish follows — a panel that ends where the balcony over it ends,
  a band whose top is the head of the window beside it. An id the model does not
  hold refuses the proposal (`UNKNOWN_TARGET`).
- Kept in the model as `ALIGN` constraints with property `finish-edge` between each
  region the finish made and the element. They are semantic facts with their
  proposal's name, not geometry.
- Held by the delivery rules (`tidyFinishRegions`): an edge goes onto the line of an
  element it is STATED to follow from up to 0.6 m away, and onto the line of an
  element it merely stands beside (a balcony's free end, the underside of its slab,
  the level head of an opening) from 0.16 m / 0.08 m. Every region of the face
  moves with it, so two finishes sharing an edge keep sharing it.
- A correction is made on the DELIVERED model (after the delivery rules); the run
  that delivers it names that model as its base, and the patched model takes the
  rules again (they are idempotent).

Not yet stated by any operation: symmetry or a mirror pair of two elements, a head
parallel to a roof, an opening's edge on a frame's leg, equal sizes, a material's
colour. Until an operation states one, a rule may infer it only within its own
tolerance, and a traced value stays a traced value.

### 3.2 The numeric plan read and modular walls (stage H8)

A storey's plan may be READ AS NUMBERS (`plan-read.ts`, `buildapp.plan-read` 1.0.0, wiring `planRead`, off by default,
on its own transport, before any request shows the analyzer's work): metres in the plan's own frame anchored to its
printed overall dimensions (x right, y down the sheet, origin at the top-left outer corner), the printed chains, the
outline, every wall run by its centre line and thickness (EXTERIOR / PARTITION, the rooms it separates), every opening
IN its wall (offset, width, height, sill, swing, the printed callout), stairs and rooms — no pixel. Each number carries
PRINTED / DERIVED (which chain) / MEASURED / ESTIMATED, or UNKNOWN with no number. Self-contradictions are refused by
name (frame unknown, outline not the frame, a partition meeting nothing, an opening past its wall or overlapping
another, a room polygon against its printed area); a DERIVED position no printed chain reproduces is read ESTIMATED.

The read is laid on the model by the ANALYZER's anchor (`plan-reconcile.ts` 1.0.0): the sheet's axes as the body's own
plan registration maps them, the read's box on the storey's walled box (AGREED within max(0.12 m, 1.2 %); stretched and
named up to 4 %; DISPUTED beyond — nothing placed). Each wall, opening and room is then AGREED (a witness that is not the
read: the plan skeleton, the model's own partition, opening or exterior wall, the sheet's wall ink along the line or its
gap at a door, the page's room table), DISPUTED (a witness says otherwise; not taken, both kept) or UNWITNESSED.

What it builds, through the wall operations of the executor (registry / executor 1.17.0, origin PLAN, never a
reviewer's): on a storey without interior walls every partition not disputed with its doors not disputed; elsewhere
only an ink-witnessed partition or door the model lacks. `ADD_WALL` places a wall from its centre line, snapping each end
to the wall it runs into (T inside it, CORNER at its end, else BUTT, else stopped at its face) with its storey's height;
`UPDATE_WALL` keeps the wall's openings where the plan has them; `REMOVE_WALL` takes its openings; `ADD_DOOR` cuts a door,
passage or window at a centre point on a wall that stands — the compiler cuts the hole, the wall is one solid less the
opening. Exterior walls and windows of the read are evaluation, not rebuilt: the outline and the elevations stand.

## 4. Roofs and global form

Keep observed2Dprofile, identity/side, metric anchor and emitted geometry separate.
UNREAD is not source evidence for FLAT. Compiler/join limits cannot silently
change a source-supported HIP/GABLE/mixed roof or discard its overhang to obtainPASS.
An explicitly approximate visual alternative remains approximate and cannot
authorize exact quantities. Contradictory credible sources remain alternatives.

Roof inference must eventually represent connected planes, ridges, hips, valleys,
steps, dormers and openings, not only one label per rectangle. Existing roof
graphs/commands/compiler are the starting point; topology detection and host
binding are separate capabilities. A roof covering an area does not make it an
enclosed body: garage, carport, canopy and open approach remain distinct.

A body built from the plan outline and the elevations is a shell: walls of one
storey and a roof. When it is weighed against the analyzer's own body (body
arbitration 1.6.0, `consult/body-arbitration.ts`) the replacement is charged for
what it cannot lay again. What each body holds is counted; a kind a listed
operation lays afterwards (opening, rooflight, chimney, terrace) costs a
correction, a kind none lays (storey, room, stair, balcony) is lost for good.
Where the replacement loses something for good, one statement about one side or
one height (an elevation that does not register, the published height) does not
replace the body: it takes a statement about the plan the interior stands on (a
printed overall dimension, the structure agreed across the elevations) or a
second independent statement. Otherwise the analyzer's body stands and every
statement against it stays in the record as an OPEN contradiction, named with
what would settle it. Where nothing is lost for good the decision is unchanged.
A printed overall dimension contradicts a body only when neither its walled
box nor the extent of its wall rings is that long: a wall outside every ring may
or may not lie inside the dimension line.

### 4.1 The roof's module (v3.60.0)

How a roof is BUILT is a fact of the model, separate from its form: `Roof.assembly`
names a module of the catalogue (`ROOF_ASSEMBLY_CATALOGUE`; `RAFTER_TILED` so far:
rafters, battens, the covering's course, a verge flashing, a ridge capping). The
compiler lays the members; a viewer draws them and lays nothing of its own but the
covering's pieces. A roof opening (a rooflight, a stack's penetration, later a
dormer) is the module's insert: members stop at it and it is trimmed.

- A delivered rule gives a pitched roof the default module; a reader that SEES what
  the roof is covered with and how its edges are finished states it
  (`SET_ROOF_MODULE`, registry 1.12.0: the roof's id, a picture and a box, the
  module, `verge` and `ridge` FLASHING/CAPPING or NONE). What it states is which
  module and which edges are finished — never a member's size from a perspective.
- Sizes of members are catalogue values (display assumptions) unless a source
  prints them. They are not quantities for an estimate.
- Not yet stated by any module: purlins and plates, a dormer's own cheeks and roof
  as one insert, coverings other than tile, hip cappings.

### 4.1.1 The composite roof (stage R)

- Where a wing's gable meets the main gable at right angles it RUNS ON into it: its
  planes are cut where the two top surfaces meet (two VALLEYS), the main slope is cut
  away under it, and its ridge runs to where it meets the main roof — the main ridge
  when the two stand level (within 5 cm), a point on the main slope when it is lower.
  A wing's roof stops at the party line only when its ridge stands above the main
  one, when its roof would show nothing over the main eaves, or when a reader states
  it stops (`SET_ROOF_JOIN … STOP`, kept on the model as a NOTE constraint).
- The joined roof is ONE roof: a ROOF assembly of planes under the main roof's id.
  The compiler gives every plane and every member the roof's id (hidden, picked and
  isolated as one); each plane stays a solid of its own for the closure audit.
- The delivered rule `joinRoofSystems` makes the join with the roof-system solver
  (the massing's: upper envelope, run-on, creases) wherever a legacy gable and a
  wing stated as two planes meet, and gives one ROOF to planes the model already
  joins by creases. The analyzer decides the same at layout (`attachedGableLayout`,
  `RIDGE_LEVEL_M`).
- A roof of planes carries the module as one roof (`Assembly.module`): rafters fitted
  to each plane's polygon (jacks cut at valleys), battens per course clipped to it,
  flashings on verges, cappings on ridges, a sheet in each valley, stacks as inserts.
- A reader STATES the form it sees with `SET_ROOF_JOIN` (registry 1.14.0): which roof
  runs into which, VALLEY or STOP, the ridge LEVEL or BELOW — never a height or a
  length. LEVEL takes the other ridge's height by eaves and span; BELOW against a
  level model, or STOP against a joined roof, is a contradiction left open.

### 4.1.2 Dormers and the roof form (stage H7)

- A dormer is ONE insert of the one roof: a hole in a slope, a front wall and two cheeks, its own small roof dying into
  the slope along valleys. The host roof (a ROOF assembly) holds it (`dormerIds`); its planes answer with the roof's id;
  the roof's module lays its rafters and battens and lines its valleys; "Bez dachu" takes it with the roof.
- A reader STATES a dormer with `ADD_DORMER` (registry 1.16.0): on the elevation of the side it faces, a box (cheeks,
  own apex, own eaves), its type, FLUSH or SET_BACK, glazed — never a size. It is built on any model; a legacy gable is
  restated as its two planes (the same surfaces) to carry it. Bounds are the drawings' path's (`ROOF_FEATURE_BOUNDS`).
- A roof element on an elevation with no height datum is placed between the rows of the main roof's eaves and ridge the
  reader names (`eavesY`, `ridgeLineY`), when their drawn rise agrees with the registration's scale (≤ 1.33×).
- A cross gable no wider than a dormer (≤ 60 % of its facade) with its eaves on the main roof is a wall dormer; the
  structure read's CROSS regions of that size are built as wall dormers on a LOCAL model by the read's own shares.
- The description states the roof form part by part (describe prompt 1.6.0, step b3) against the index's ROOF,
  ROOF_PLANE and DORMER elements (index 1.3.0: heights, falls, creases, dormers); what no operation can state goes into
  one ROOF FORM observation on the record.
- Not yet: a wider cross gable or a lower roof at another level on a LOCAL model, curved dormer roofs, swept eaves.

### 4.2 What a reader states, and what reaches the model (H5)

- Every live run writes, beside its exchange log, an information trace
  (`research/source-to-model/trace/information-trace.ts`): each request with its
  role, model, depth (`effort`, now recorded with every request), tokens, cost and
  pictures; each statement with its fate — applied (element, property,
  before → after), refused (code, why), dropped (why), kept only as a note — and the
  elements a reader was asked about and said nothing of.
- A picture that is a smaller copy of an elevation already chosen (the page's
  thumbnail of the same drawing) is neither sketched nor shown to the description
  and the checks; the test is the pixels' own arrangement (`smaller-copy.ts`),
  never a name or a position on the page.
- An update that absorbs another opening takes it when at least 60 % of that
  opening's own area lies within the new shape; what stood outside is named in the
  record. Less than that is another opening and is refused, as before.
- An open frame of posts and beams the source shows (a pergola; posts holding a
  roof corner over a recess) is stated with `ADD_PERGOLA` (registry 1.13.0) and
  built as a PERGOLA assembly of linear solids. Its plan rectangle comes from two
  registered elevations at right angles — the face-on run and the adjacent side's
  depth — never from a size the reader estimated; members' sections and the spacing
  of the beams between are display assumptions marked ASSUMED on each member.

Early exterior hypotheses can run alongside plan interpretation. They are not
a second product model. Slicing an arbitrary mesh is not a substitute for reading
storeys and rooms. Keep a bounded candidate search and test its incremental value.

## 5. Readers and runtime profiles

Measure DET, REC, parsing, correction, binding and final use separately. A cropped
REC comparison does not evaluate independent DET+REC. No unconditional own-OCR
veto or mandatory ensemble. Select per task on source quality and resource cost.

Each entrypoint exposes actual OCR/content/vision/solver versions and availability.
Same runAnalysis name is not capability parity. Quality comparisons require the
same bytes and intended profile; intentionally reduced profiles are named. Missing
assets/workers cannot masquerade as a full comparison.

## 6. Optional AI

Reuse problem→answer→proposal→decision types. Separate source observation from
review of final renders against sources. A concrete domain consumer is required;
adding an enum or observation JSON alone is not integration. No provider-issued
arbitrary code, commands, host IDs or mesh becomes accepted truth.

Source IDs/crops/transforms and current base bind the proposal. Every changed
property/relation has a verdict in the actual impact scope; one good check cannot
cover unrelated unchecked changes. Before commit recheck live revision and cancel.
NEED_MORE changes the source crop/view/resolution or endsUNKNOWN, not an identical
paid loop. Exact metrics require appropriate source checks, not confidence or
another identical model opinion. Do not demand only the failed OCR's agreement.

A useful visual hypothesis may be approximate with explicit limits. Remote
credentials, scoped data, durable reservation/settlement of costs, retry ownership,
timeouts, cancellation and caches belong to orchestration, not to maxUsd alone.
Pilot scope can be small; it need not build enterprise cloud/accounts first.

### 6.1 Whole-house description (v3.53)

A vision reader may be the PRIMARY reader of a page: one answer, in a closed
vocabulary (`HouseDescription`: bodies, storeys, roofs, openings per side, features,
palette), about every picture the page publishes. It never issues code, commands,
ids or a mesh. A deterministic check admits or refuses it; the deterministic builder
turns it into the same intermediate building the drawings' path builds, and the same
emitter, validator and compiler make the model. Every repair the builder makes is a
typed adjustment in the result.

Such a model says what it is: `MODEL_FROM_SOURCE_DESCRIPTION`, evidence statuses
`VISUAL_SEMANTIC` / `ASSUMED_FOR_RENDERING`, quality L0 only, source fidelity
UNCHECKED, scale and heights provisional (a dimension the reader says is printed is
still unverified). It is a candidate for recognition, not a measurement, and it never
overrides a drawings model that has a metric anchor.

The reader is given numbered pictures, the instructions and the page's published
figures — never a reference, a benchmark answer, a URL, a host or a project name
beyond the page title. Provider and model are replaceable behind `StructuredVision`.
Paid requests happen on a host, on the host's key, under a host-wide ceiling; no
client holds a key. A fixture replayer is a test device, never "the API working".

## 7. Measurement and acceptance

Freeze labels/uncertainty, project-family splits, source bytes, profile, scorer,
tolerances and denominators before evaluating a candidate. Known/tuned houses
areDEV; openedEVAL does not become blind again. No-model cases remain counted.

Retain existing development targets, with separate definitions:

- View roles: macroF1≥0.95 on declared classes; report coverage/abstention and
  confusions. This does not certify exact left/right, regions or element topology.
- Complete binding:≥95% of the frozen readable reference descriptions have the
  correct number/meaning and the line/endpoints/host/target and final use required
  for that reading kind. Report intermediate binding separately from full completion.
- Number exact-match:≥98% among covered readable references, with≥90% coverage.
  Raw, normalized and corrected results remain separate; do not hide alternatives,
  false additions or repeated claims. Preserve historical scorers/results.

Topology/exterior acceptance also checks omissions, additions, hosts/side,
OPEN/ENCLOSED, roof contacts, support/access relationships and visible source
features on four sides/top/perspectives. CompilePASS, hash identity and score70
alone are insufficient. Tolerances are justified by source resolution/product
need before the result, not enlarged after failure.

A local slice canPASS its declared behavior without every product gate passing.
It cannot claim EXTERIOR-COMPLETE with known material source discrepancies or
architectural compile omissions in the accepted scope. Keep slice, campaign
and verification statuses separate. Historical failures are never hidden.
