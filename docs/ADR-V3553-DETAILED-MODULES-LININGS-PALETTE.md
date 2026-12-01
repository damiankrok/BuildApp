# ADR v3.55.3: detailed modules, linings, the perspectives read, stage F colours

Status: accepted. These are the OWNER's points on APK 1364 (2026-12-01), plus the next stage.

## The OWNER's points and what answers each

| Point | Answer (general unless said) |
|---|---|
| Hairline seams flicker at the joins | A module window's mullions stand 2 mm and its transoms 4 mm inside the frame's faces, so no two solids share a face plane (`BAR_INSET_M`). Older, sealed models keep their bytes. |
| Triangular glazing is framed and holds balcony doors | Module `transoms` (a bar across a pane at a height above the sill) apply under a raked head too. The cell below is the sash: a balcony door with its handle. The cell above is fixed glass up to the rake. SET_MODULE takes `mullions` and `transoms`. |
| Modules in these versions, the analyzer placing the working kind from the API's dimensions | SET_MODULE (registry 1.8.0) carries mullion fractions, transoms in metres and the leaf's glazing. The executor checks them against the panes. |
| The front frame is timber inside | `WallPanel.liningMaterialId`: the plate's faces under its profile (the band's underside, the legs' inner faces) are drawn in the lining. |
| Decking reads as a block | REALISTIC now draws the deck boards, timber boards, paving and brick (`technical.mat` pattern), not only DETAILED. A deck's edges show fascia boards. |
| Under the front balcony there are boards | `Balcony.soffitMaterialId`: the slab's underside is drawn in its own finish. |
| The entrance door has its light inside the leaf | Door leaf glazing `STRIP`: a narrow light inside the leaf on its hinge side. SET_MODULE `leafGlazing` makes it one leaf across the opening. |
| A chimney finished, smoke, an open flue | Rule `assignChimneyCrowns` gives every stated chimney a cap overhanging the shaft round an open flue, plus a liner pot. It is one closed, stepped solid; the sizes are display assumptions. Faint smoke drifts over each flue in REALISTIC and DETAILED at about 20 frames a second. It is presentation only, not an element. |
| The garage door rolls up section by section under the ceiling | A GARAGE_SECTIONAL module compiles each section as its own moving group with `track` motion: up the opening, then on under the ceiling. Each section's ends follow the path and it turns between them, at any size. |
| The black band on the side wall stops short of the door | Stage C rule: a band edge within 0.25 m of an opening's jamb, where the band spans that opening, goes to the opening's far jamb. The compiler cuts the opening out. Idempotent. |
| Too-wide gaps in the tiles round rooflights | A module rooflight gets a flashing collar over the covering (part ROOF_TRIM, not a tile blocker) that closes the cut. It spreads at most halfway to the nearest other roof opening or stack. |
| More detailed hardware; sashes lapping the frame like real windows | Hardware is built from 12–16-facet cylinders: <ul><li>a window handle on a base plate;</li><li>a long grip on a sliding sash;</li><li>a door lever on a rosette with a lock escutcheon on both faces;</li><li>an entrance door's long pull bar on standoffs plus a fingerprint button outside.</li></ul>Every opening sash has a lip lapping the frame on the room side. A rooflight's sash cladding laps its frame from above. |

The tap that lit the element up stays off (v3.55.2).

## The perspectives, read through the executor

`research/source-to-model/marcowki-audit/observations-v3553.ts` holds what the two ARCHON perspectives show and the elevations cannot:
- three framed triangular glazings with balcony doors;
- the glazed entrance leaf;
- both balconies' timber soffits;
- the front frame's timber lining.

Each is a SET_MODULE or SET_LINING proposal naming its picture (by name and bytes' sha256) and its box. All seven go through `executeCorrections` and are committed there, as an API answer would be. No geometry is written by hand. With a key, the consultant states the same from the same pictures.

## Stage F

The appearance consumer is now 1.2.0. With the source pictures at hand (`rasterOf`, wired in the analyzer's run), each class's material takes the median sRGB measured inside its outlines on the source, noted SOURCE_DERIVED. Without them, the catalogue colour stays.

## Held

- All 129 registered models through the rules:
  - 0 invalid;
  - 0 new compile errors;
  - 0 new closure findings (messages compared without their measured numbers);
  - 313 finish regions tidied.
- Only the showcase scene's bytes change.
- Lint is unchanged.

## Not done (named)

- **A live API run.** There is no key in this container.
- **Stage H.** Marcówki is not yet run end to end by the analyzer with the API.
- **Android UI on a device.** NOT_VERIFIED: the motions, the smoke, the patterns and the taps were never seen on a screen.
