# ADR v3.55.2: one ground layer, taps that open, a rooflight sash, finishes to the edge, SET_MODULE, the detailed look

Status: accepted. OWNER, 2026-12-01, after APK 1363:

> "nie chodziło o dodanie spodu … ma być jedna ale poprawnie zrobiona", "niepotrzebnie okna i drzwi się podświetlają", "muszę trafić palcem w ramę", "nie może się uchylić sama szyba … rama stała", "mała klamka … w oknach i drzwiach", "analizator powinien mieć w zanadrzu dużo modułowych rzeczy", "zrób także etapy, które miałeś kontynuować".

## Decisions

1. **One ground layer, no gaps, no second layer** (`geometry/ground-base.ts`).
   - The v3.55.1 plinth is withdrawn.
   - Ground pieces keep one underside plane.
   - Something standing on the ground with no piece under it (a gable frame's leg, an exterior ground wall) is a hole in the layer. The piece beside it is carried on under it: same thickness, top hidden under what stands there. This applies only where that piece stays one simple axis-aligned ring.
   - Marcówki: the front terrace now runs under the left frame leg and the garage pier (x 0 … 12.05).
   - Steps to the house or terrace and a mezzanine: Marcówki has none on its exterior. The ground floor, the terraces and the entrance are all at ±0.00, and the model has no terrain. No step is invented.
2. **A tap opens, and lights nothing up** (Android).
   - `Selection.LIGHTS_UP = false`: no tint, no mint edges, no box.
   - A tap on an operable element toggles it and does not select it.
   - `TapRay` casts the camera's own ray (eye, axes, field of view, content frame) through the finger against the operable elements' own triangles. Their panes are included; Filament's pick cannot see panes because glazing writes no depth.
   - The tapped element opens when the ray meets it no farther than the surface the pick found.
3. **A module rooflight is a frame and a sash** (`roof-compiler.ts`).
   - The frame in the roof stays put.
   - The sash moves as one group: its own ring, the pane inside it, and the handle bar under its top member.
4. **Handles** (`WINDOW_HANDLE`, a new geometry part, mapped like `DOOR_HANDLE` everywhere).
   - Every opening sash carries a handle on the room side:
     - a tilt-only sash: at the top;
     - a TURN or TURN_TILT sash: on the free edge;
     - a sliding sash: a long bar on its edge away from the fixed pane.
   - A module door has its handle on both faces.
5. **A finish runs to its wall's edges** (stage C, `geometry/finish-regions.ts`).
   - A region's vertex within 0.10 m of its wall's end, base or real top is put on that edge.
   - The same applies within 0.30 m under a gable frame's band standing in front of the wall. That strip is hidden on the elevation, so the finish that reaches it runs on behind the band.
   - The compiler clips regions to the real top, so the rakes come out exact.
   - Boundaries between two finishes inside a wall are not touched.
   - Marcówki: the front timber and rear dark gable regions go from 544 and 564 corners to 6 and 4.
6. **SET_MODULE, the API's contract from the catalogue** (correction registry 1.7.0, element index 1.1.0).
   - The prompt line, the patch schema's `module`, `sashes`, `hinge`, `rooflight` and `sections` enums, and the executor are generated from or checked against `model/modules.ts`.
   - The API names a window, door or rooflight, or the opening it fills, and says what the source shows. The analyzer sets the module through the same transaction as every other correction, checked against host and panes.
   - A claim without a source location is NEEDS_EVIDENCE.
   - The element index now lists each opening's fill and module, and each rooflight.
7. **The finish catalogue and `Material.finishClass`** (schema 1.9.0, additive).
   - Thirteen finishes: render, timber vertical and horizontal, brick, stone, concrete, deck boards, paving, flat and profiled tiles, standing seam, membrane, metal. Each has the repeat a look draws.
   - `classifyFinishes` (a delivery rule) reads a finish from what the model states:
     - a terrace's surface: DECK becomes deck boards, PAVED becomes paving;
     - the analyzer's own material vocabulary;
     - timber cladding is read as vertical boards, a display assumption the API corrects with SET_FINISH.
   - Nothing else is guessed: the roof covering stays unstated.
8. **The "Szczegółowy" look** (stage G, Android).
   - It is REALISTIC with each stated finish drawn by the `technical` material's new `pattern` parameter, procedurally from world coordinates:
     - board joints and per-board tone;
     - render grain;
     - brick courses;
     - deck boards with staggered butt joints;
     - paving joints;
     - standing seams.
   - It uses no textures, no UVs and no geometry. Roof tiles stay the covering geometry.
   - Every other look sets the pattern to zero, so the material is exactly as it was. The material was rebuilt with matc 1.75.1, which reproduces the earlier package byte for byte from the earlier source.

## Held

- All 129 registered models through the rules:
  - 0 invalid;
  - 0 new compile errors;
  - 0 new closure findings;
  - 237 finish regions tidied.
- Every earlier scene re-exports byte for byte.

## Not done (named)

- **A live API run of SET_MODULE.** No key in this container. `BUILDPLAN_ANTHROPIC_API_KEY` must be set as an environment variable in the environment settings, and a new session started.
- **The palette reader (stage F).** Colours still come from the model.
- **Marcówki through the whole pipeline (stage H).**
- **Android UI on a device.** NOT_VERIFIED: the taps, the motions and the DETAILED shader were never seen on a screen.
