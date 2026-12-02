# ADR v3.55.9: glass draw order, coping lines, chunky boards fitted whole, the storybook look

Status: accepted. These answer the OWNER's message on APK 1370 (2026-12-02):
- "pod pewnym kątem dziwnie miga i prześwituje szkło w balkonach";
- "przy garażu biała linia na kancie przy dachu";
- "z daleka się zlewa, nie widać desek — to może być jak miniaturka domu, deski większe i przerwy większe";
- "dodatkowy styl wizualny baśniowy, stylizowany";
- an audit after the changes.

## The OWNER's points and what answers each

| Point | Answer (general for every house) |
|---|---|
| The balcony glass flickers and shows through at some angles | **Cause:** Filament sorts blended renderables back to front by the centre of their bounding boxes. A railing's glass and the glazing of the wall behind it have centres that swap as the camera turns, so they were blended in alternating orders. Inside one renderable, a pane (a thin closed box) blended its faces in index order, so from some views the far face was drawn over the near one. **Fix:** `GlassOrder` gives a renderable holding a railing's infill priority 5, drawn after every pane (4) and before the ink and grid (6, 7). This is read from the part, never from the object's kind: a railing stands on the outside of the wall whose glazing it guards. The `translucent` material draws back faces first, then front faces (`transparency: twoPassesTwoSides`). |
| A white line on the garage's edge under the roof | The east elevation's light coping line had been read as a light-render finish band, 8.6 cm tall, along the wall's top (3.03–3.116). `tidyFinishRegions` now drops an OUTER region no taller than 15 cm that runs along its wall's top edge (`FINISH_COPING_MAX_M`). It is the parapet's coping or flashing, not a finish of the wall, and the wall keeps its own finish up to the top. Over all 129 models only the Marcówki variants carry such a band. |
| The boards blur at a distance | The board size is a display assumption, now drawn at the scale the house is looked at, as a model on the table: 26 cm across, a 2.2 cm open joint, 4 cm thick, 3 m long (was 14 cm, 7 mm, 2.5 cm, 2.4 m). A size the source gives (SET_TERRACE) still wins. The rows now fit the terrace whole: as many rows as fit nearest, all the same width, the pitch eased by at most half a board. This removes the 4.3 cm sliver the plan-origin grid left at the deck's edge. The rear deck has 41 boards in 11 rows of 26.09 cm. The phone reads the rows' pitch and phase from the pieces' vertices (`TerraceCover.phaseOf`; kind 8's `w` = 2 when along z, plus the phase). A deck the shader draws rather than lays uses the same 26 cm, with a joint proportional to it. |
| A storybook look | See the next section. |

## FAIRYTALE ("Baśniowy")

A new home look, next to Realistic and Detailed. It is presentation only: the geometry, the bundle and the model are untouched, and switching to it is parameter writes over buffers already uploaded.

- **Colours.** The house's own finishes are repainted (`LookPalette.storybook`), so every house keeps its identity:
  - no black and no paper white: values are lifted into 0.26–0.96;
  - a light neutral becomes a warm cream;
  - a dark neutral becomes a deep colour of its own: slate blue on a roof, plum-indigo on a facade. Two dark finishes that met as two greys therefore read apart.
  - a colour keeps its hue and gains saturation, with timber a third of the way nearer honey;
  - panes, frames and handles keep the look's swatch: deep indigo joinery and a turquoise pane with a faint light of its own.
- **Light.** A golden sun from a lower angle, a lilac sky fill (warm light, cool shade), wide soft occlusion, a soft turquoise sky and a meadow ground.
- **Line.** A soft plum outline on the structural edges.
- **Painted layer.** `technical.mat` has a new `stylize` parameter, zero in every other look, so they draw exactly as before:
  - painted light: a fifth darker and cooler at the foot, lighter towards the ridge;
  - two octaves of soft mottling;
  - a warm rim of light where a surface turns away from the eye.
- **Finishes.** Boards, brick and seams are drawn 1.7× chunkier with joints 1.4× deeper. Render takes the painted layer instead of grain. Roof tiles are laid in the repainted roof colour, a step lighter. The chimney smoke shows, as in Realistic.

The look is the genre (a stylised storybook house), not a copy of any game's art.

## The audit after the changes

The audit covered 12 views of the check renderer (8 fixed and 4 random, seed 20261202) and the rules over all 129 models.

- **Fixed and seen:**
  - the garage edge is without the white line;
  - the deck shows 26 cm boards without an edge sliver;
  - the front paving has 2 rows of 49 × 60 cm slabs (was 60 + 39 cm).
- **Rules over 129 models:**
  - 0 invalid;
  - 0 new compile errors;
  - 0 new closure findings.
- **Left and named, for the next step:**
  1. **The ground layer shows two colours on its side.** The terrace platform's edge (paving) and the slab's edge (concrete) meet at the garage's front corner, beige against light grey. The base is one layer in geometry; the next step is one base colour for its exposed sides.
  2. **Rooflights stay when the check renderer hides the roof by kind.** The app's "no roof" rule decides this. It needs to be checked on the device.
  3. **The two chimneys still differ by 8 cm** (v3.55.8, possibly genuine).
  4. **The ready elements proposed in v3.55.8 are open:** gutters and downpipes, a guard round the stair well, door casings and skirting, kitchen and bathroom blocks, soffit lights, external steps.

## Held

- TS:
  - the packages' tests are green (4272);
  - the whole repository has 12 failures, all present before this change: `MARCOWKI-UI` comments in viewer files this change does not touch, and analyzer-contract snapshots.
- JVM: 545 green, including the new `FairytaleLookTest` and the updated `TerraceCoverTest`.
- Materials were compiled with matc of the app's Filament version.
- **Not verified on a device:** the storybook look, the glass order and the two-pass glass were never seen on a phone. The check renderer's storybook view is an approximation of the look, not the app's frame.
