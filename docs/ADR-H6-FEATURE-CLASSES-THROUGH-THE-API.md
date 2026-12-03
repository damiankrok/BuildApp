# ADR-H6 — The feature classes the showcase needed, asked of the API and built by general rules

Status: accepted (stage H6). Evidence: `stage-reports/artifacts/v3610/STAGE_H6.md`.

## Context

The OWNER, on the second house delivered through the link (APK 1381): compare the house on the
publisher's page with the model made through the API, find out what is missing and why — the
questions may not be precise enough, or the analyzer may misread the answers — and do for this
house what was done for the showcase house, through the API and general rules only.

The exterior comparison (the publisher's renderings and elevations against the delivered model
from the same viewpoints) and the information trace of stage H5 named the causes. The visible
differences came mostly from four things: the colours (timber, roof, chimneys), the thick frames
round both gables, the timber screen and the post beside the entrance recess, and joinery details
the reader stated and the analyzer could not take (a dark door leaf, a door called a turning sash).

## Decisions

1. **ADR-H6-1 — ADD_GABLE_FRAME.** A frame round a gable end (legs to the ground, a band along
   the rakes, standing proud of the gable) is stated on the elevation that shows the gable face-on:
   its outer outline and what it frames. The analyzer builds one GABLE_FRAME wall panel in front of
   the outermost wall face of that side, across the roof's width; its top follows the roof's pitch
   from the drawn apex. The apex must be within 0.6 m of the roof's ridge and the legs must reach
   the ground. Its depth proud of the wall is read end-on when an adjacent elevation shows it.
   Otherwise it is a display assumption (0.25 m) named on the panel. A leg standing free beside a
   recess is the frame's leg (the "post that merges into the frame line"). The roof is not touched.
2. **ADR-H6-2 — ADD_SLAT_SCREEN.** A screen of upright slats standing free beside the house is
   built from two registered elevations, like a pergola: face-on (run, top, foot) and end-on (where
   across it stands). When the end-on place takes in the face line of a parallel wall, the screen
   stands in that line. The slats' count is the reader's; unstated, a slat every 0.15 m (assumed).
   Sections are display assumptions. It stands outside the house, within 3 m of a wall. Members are
   linear solids (DECORATIVE slats, POST ends) in one FACADE assembly. In stage H5 the reader named
   this screen and, with no operation for it, stated it as a pergola.
3. **ADR-H6-3 — an update past a wall's end.** The end clip of v3.54.19 (an opening at least 85 %
   in one wall is cut back to that wall's end) applies to updates too: the rear terrace glazing's
   update ran 3 cm past its wall at an inner corner and was refused as NO_HOST_WALL. An opening
   that straddles the joint of two collinear walls is shifted back whole into the wall holding most
   of it, under three conditions: it runs past the joint by at most 0.25 m, it is moved by at most
   the plan-keep distance (0.4 m), and it stays out of the wall's junction zones. A corner is never
   such a joint.
4. **ADR-H6-4 — a door's leaf.** SET_MODULE takes `leafMaterial` (DARK_RENDER, LIGHT_RENDER or
   TIMBER): the leaf is put in that finish class's material, as measured on the source. A single
   TURN sash named on a single-leaf door is the leaf's own operation and is dropped, so the module is
   kept. Stage H5 refused the whole statement for it. Two sashes on a door are still refused.
5. **ADR-H6-5 — the palette from every elevation read.** A class's colour is the median of the
   pixels inside that class's zones on every elevation the run read. This covers timber, the dark
   and light renders, brick, the roof covering (the readings' roof zones) and the chimneys (their
   CHIMNEY elements). Each zone is sampled on its own picture, and a pixel counts only for the
   smallest zone it lies in. Before H6, colours were measured only on readings that passed the
   proportion check. On the second house that left one elevation, whose timber is in a porch's
   shadow (#7d5846 against honey boards), and the roof and chimneys kept the catalogue's brown.
   This changes colour only, never geometry.
6. **ADR-H6-6 — a smaller finish inside a later zone stays.** A finish zone laid over a wall face
   replaces the regions it covers, except a smaller region of another finish lying wholly inside
   it. This is the consumer's own paint rule (larger first, a smaller one inside wins). In stage H5
   the third look stated a whole gable as dark render and wiped the timber strip the second look
   had stated between two windows.
7. **ADR-H6-7 — an opening in a face another body covers is on no side.** No elevation draws
   it, so no reading is bound to it. A doorway between the main body and a wing, cut in the face
   they share, had taken the wing gable's glazing reading. Stage H5 moved the doorway out onto the
   gable; run 2 of H6 left the glazing undecided and run 3 refused it.
8. **A pergola against its host.** An inner edge read up to the host's thickness and 0.4 m past
   the host wall's face is the host's line, never a wall "inside" the frame.
9. **The description asks for the feature classes** (describe prompt 1.4.0). It asks for each
   opening's division (mullions, and transoms with their height, a raked glazing's too) and each
   door's leaf. It asks about every gable end that a source draws inside a frame, about slat
   screens, and about pergolas. Before answering, the reader walks each side once more with its
   elevation enlarged and the renderings of that side.

## Not decided here

A delivery rule of v3.55.3 moves a finish edge that stops a strip short of an opening to that
opening's far jamb, on the reading that the elevation draws the opening inside the panel. A
reader's zone, by its contract, includes the openings drawn inside it. On the second house's long
side this rule carried each timber panel across the next window. Changing it would change sealed
scenes, so it is left for the orchestrator: the rule should apply only to traced pixel outlines.
The partition between the garage and the house is read 0.6 m off the plan, so the garage's side
door stands in a junction zone of the model. That is a plan-reading matter and is not changed
here.
