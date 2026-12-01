# ADR v3.54.22 — the covering over a gable frame, and the 1:1 audit's corrections as owner decisions

Status: accepted (OWNER, 2026-12-01: "Zrób audyt wyglądu domu w Marcówkach … napraw").

## Context

The 1:1 audit (`stage-reports/MARCOWKI_AUDIT_1TO1.md`) held the shipped Marcówki model (owner-v35414) against the
ARCHON page read on 2026-12-01. Geometry, recesses, openings' places, timber fields, balconies and chimneys agreed.
The defects were: the white gable frame standing above the roof line on both side elevations (A1), a glass entrance
door where the source has a solid leaf with a sidelight (C1), a timber garage-to-garden door where it is glazed (D1),
reconstruction default colours for the roof, timber and chimneys (E1–E3), a paved garden terrace that is a deck (E4),
and the Realistic look ignoring the model's finishes (V1).

## Decisions

1. **A verge may carry a covering cap (model schema, additive).** `RoofEdgeMembers.verge.cap = { thickness,
   materialId? }`: the board's top `thickness` is the roof covering, flush with the slope, its outer face in the gable
   plane; the board below keeps its material and underside. The schema version stays 1.9.0: the field is optional and
   a model without it compiles byte for byte as before (all 127 earlier bundled scenes re-exported unchanged).
2. **The compiler emits the cap as covering.** `compileRoofTrims` builds the board `k` lower and a cap solid
   (`VERGE_CAP`, `<roof>:verge-cap-<side>`); `compileBuilding` emits it as part `ROOF` of the roof object with its own
   solid id, in the roof's material unless the cap names one; the closure audit treats it as its own closed solid.
3. **The reconstruction caps every gable frame it reads** (`v2/emit.ts`, `VERGE_CAP_M = 0.05`, a display
   assumption): a frame's top under the covering is how such frames are built and drawn. 1688 reconstruction and
   1063 downstream tests unchanged.
4. **Marcówki's corrections are accepted owner decisions, not analyzer rules.** `research/source-to-model/
   marcowki-audit/derive-v35422.ts` derives owner-v35422 from the sealed v35414: the cap; colours measured as mean sRGB
   in named pixel boxes of named source pictures (`SOURCE_DERIVED`, in each material's `note`); the entrance assembly
   and both door materials, the deck (`VISUAL_INFERRED`, the split 0.7/0.3 read off pictures); every record names its
   picture, box and the page's read time; the model id is v35414's (the same house: the owner's saved progress carries
   over). Walls, openings, rooms, roof planes and every id are v35414's to the byte (`owner-v35422.test.ts`).
5. **The Realistic look wears the model's finishes.** The colour of the material the analysis assigned on every part
   that takes a model colour; panes, frames and handles keep the look's swatch (door frames as window frames); tiles
   from the roof's own colour a step lighter.
6. **The showcase moves to `marcowki-c-v35422`**, listed last so no earlier index position moves; v35414 stays shipped,
   frozen, for comparison.

## Not done (named)

- A general palette reader in the analyzer (roof/timber/chimney colours from elevation pixels instead of
  `pal.* ?? default`): the measured colours are, for now, Marcówki's owner decisions.
- Timber boards as presentation (like the roof tiles); the rear gable windows' outer vertical edge (F1, uncertain).
- Android UI on a device (NOT_VERIFIED).

## Addendum v3.54.23 (2026-12-01, OWNER: the app showed the old model; windows; doors and windows open on a tap; ship Marcówki only)

7. **Why the old model opened.** `StartChoice` restores the house the owner last chose while the list has it; the
   owner had chosen `marcowki-c-v35414`, still listed, so it came back over the new showcase.
8. **The app ships the showcase alone.** Every exported scene moved from `app/src/main/assets/scenes` to `app/scenes`
   (the exporter's `ASSET_DIR`, the tests and CI read them there); `ShipShowcaseScenesTask` copies the one scene the
   registry marks as showcase, under a one-entry index, into a generated assets folder. The APK carries
   `marcowki-c-v35423` and nothing else, so a remembered key of any other bundled scene falls back to it.
9. **Windows name how their panes open (model schema, additive).** `Window.operations`: one of FIXED, SLIDING, TILT,
   TURN_TILT per division; the exporter writes it as the fact "Operation" only where the model names it (every earlier
   scene re-exports byte for byte). Owner-v35423 (`derive-v35423.ts`): the 4.70 m garden glazing and the 3.00 m east
   glazing — one central mullion on their elevations (SOURCE_DERIVED) — are lift-and-slide doors, the near pane
   sliding (ASSUMED). Single-pane windows name nothing and stay fixed.
10. **Doors and windows open on a tap (Android, presentation).** `presentation/OpeningMotion` reads the motion off the
    parts and facts: a leaf swings 88° about the edge away from its handle towards the side with a room's floor
    (`Indoors`; the plan centre only between two rooms); a solid panel (sectional garage door) rolls up into its head;
    a sliding pane steps inward and glides over its fixed neighbour; a tilting pane tips 12° about its bottom edge.
    The renderer uploads each opening object's moving triangles as a contiguous range (`OpeningLayout`) drawn by a
    renderable of its own with a transform, over the same buffers and material instances, answering a tap with the
    same id; an open element draws no edges. A tap opens or closes (and selects); 900 ms eased, instant with
    animations off; reset closes everything; nothing is saved.
11. **Glazing reads as glass.** Window, door and rooflight panes in the model's own looks are dark, glossy and 72 %
    opaque (were 35 % light blue, through which partitions, stairs and frames showed as lines); balustrade glass stays
    see-through; the home looks' glass 70 %.
