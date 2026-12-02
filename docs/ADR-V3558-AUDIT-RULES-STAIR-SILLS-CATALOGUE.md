# ADR v3.55.8: audit of differences, symmetry and lines; interior; ready elements

Status: accepted. These answer the OWNER's request of 2026-12-02: "znajdź elementy, które się różnią, powinny być symetryczne, niepotrzebne linie; wnętrze; elementy modułowe; co jeszcze można zautomatyzować".

## How the audit was made

A script over the compiled showcase looks for two things:
- parallel faces of two objects that touch, between 0.5 mm and 3 cm apart: each is a step a viewer draws as a line;
- two faces in one plane with different materials of the same finish class: a seam in colour.

Paired elements were compared dimension by dimension.

## Found and fixed (general delivery rules unless said)

| Found | Rule / fix |
|---|---|
| Partitions stop 15 mm short of the exterior walls (12 ends): a crack in every cut-away | `closePartitionGaps` (10): an interior wall's end within 3 cm of an exterior wall's face, square to it, runs on to it; its openings keep their place in plan. Only exterior faces count, and an end already at a junction stays. It runs to a fixed point. |
| The frame (#ece9e2) and the wall (#e8e4dc) share a plane in two whites | `unifyNearColours` (11): materials of one finish class within ΔE 3.5 take the colour the most elements use |
| One ground-floor window's head 3.5 cm above the other tall windows' | `alignOpeningHeads` (12): on a storey, a level head within 5 cm of a head two other openings share goes onto it exactly (a hair off would leave slivers) |
| Three rooflights 76.9, 78.9 and 78.0 cm wide, two of them 1 cm out of line | `unifyRooflights` (13): one product takes one size; a row takes one line |
| The eave band over the frames stood 2.2 cm proud | it is a 1 mm plate 0.5 mm off the frame: flush to the eye |
| The traced glazings stopped 2–6 cm short of the frame legs | an edge within 8 cm of a leg is on the leg (`frameLegsAlong`) |
| The garden glazings were 2.6 cm apart in width, the pillar 1.5 cm off the ridge | a mirrored pair about the ridge |
| No stair balustrade | `assignStairBalustrades` (9) and `compileStairBalustrade`: a stair whose turns go one way is railed on that side (the well): a handrail 0.9 m over the nosings, a newel at each flight's end, two bars per step (display assumptions) |
| No window sills | an outer sill on every module window over 0.3 m: 4 cm proud, 3 cm thick, 2 cm wider each side (display assumptions) |

## Found and left (named)

- **The two chimneys differ by 8 cm** (0.63 × 0.74 m and 0.55 × 0.66 m). The source may draw two different flues, so they are not unified.
- **The front and rear frames differ by up to 2 cm** (leg 0.645 m and 0.641 m, depth 0.99 m and 1.01 m). This is below what a viewer sees.
- **Chimney faces stand 13 mm off the partition faces inside.** This is an interior detail with no rule yet.

## Ready elements that could be fitted automatically next (proposal)

Already modular:
- windows, doors, balcony doors, lift-and-slide doors, the sectional garage door, rooflights (sash, collar), chimney crowns;
- terrace coverings (boards, slabs), gable frames, linings and soffits, the stair balustrade, window sills.

Candidates, each a module fitted from what the model already states (its size from the element, its look from the catalogue):
1. **Gutters and downpipes** along every eave, a downpipe at each corner (hidden behind a parapet on flat roofs).
2. **A guard round the stair well** on the upper floor: the slab hole's open edges railed like the stair.
3. **Interior door frames and skirting**: a casing on both faces, a skirting along every room's walls.
4. **Kitchen and bathroom blocks**: a counter run and the sanitary set by room name (KUCHNIA, ŁAZIENKA, WC), from the plan's room outline.
5. **Lighting and canopy downlights**: points in a soffit already lined in timber, in the evening look.
6. **External steps** at a door whose sill is above the terrace.
7. **Plot edge, paths and lawn**: presentation only, from the terrace and the entrance.

Each would be a delivery rule, a compiler module and a SET_* operation the API can name.

## Held

- All 129 models through the rules, with the closure audit on every model:
  - 0 invalid;
  - 0 new compile errors;
  - 0 new closure findings.
- TS: 385 green.
- JVM: 539 green.
