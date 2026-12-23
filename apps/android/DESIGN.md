---
name: BuildPlan
description: The owner's own house, large in 3D on a calm graphite ground, with a minimal dock of matte glass tiles that grow into their panels (variant C, "Minimalny dok").
colors:
  Ground: "#101419"
  Raised: "#181D24"
  Sheet: "#1B2128"
  Well: "#10141A66"
  Hairline: "#2E3640"
  Ink: "#EEF1F4"
  InkMuted: "#AEB7C2"
  InkFaint: "#8E98A4"
  RuleEmpty: "#6B7581"
  Accent: "#7FE3C4"
  AccentWash: "#7FE3C429"
  OnAccent: "#0B1F19"
  Rule: "#7FE3C4"
  OnRule: "#0B1F19"
  Error: "#EF8A7E"
  InkMutedOnGlass: "#C3CBD4"
  Glass: "#2A3038E0"
  GlassDense: "#1D2329F0"
  GlassSheen: "#FFFFFF17"
  GlassContact: "#00000059"
  GlassOpaque: "#161B21F2"
  GlassRimHigh: "#FFFFFF4D"
  GlassRimLow: "#FFFFFF0A"
  GlassShadow: "#000000CC"
  Scrim: "#05060A"
  ModelBackground: "#222B36 (skybox input #303740 under ACES legacy, named in the view's ColorGrading)"
  SelectionMint3D: "#7FE3C4 edges, emissive at about a sixth"
  ContactShadow: "8 rings of #000000 at 7.2 %, 0 to 1.4 m beyond the footprint"
typography:
  measureMonumental:
    fontFamily: "Barlow Condensed SemiBold"
    fontSize: "64sp"
    fontWeight: 600
    lineHeight: "64sp"
    letterSpacing: "-0.01em"
    fontFeature: "tnum"
  measureInline:
    fontFamily: "Barlow Condensed SemiBold"
    fontSize: "20sp"
    fontWeight: 600
    lineHeight: "22sp"
    fontFeature: "tnum"
  measureNumeral:
    fontFamily: "Barlow Condensed SemiBold"
    fontSize: "13sp"
    fontWeight: 600
    lineHeight: "14sp"
    fontFeature: "tnum"
  headlineSmall:
    fontFamily: "Barlow"
    fontSize: "24sp"
    fontWeight: 600
    lineHeight: "32sp"
    letterSpacing: "-0.005em"
  titleLarge:
    fontFamily: "Barlow"
    fontSize: "22sp"
    fontWeight: 600
    lineHeight: "28sp"
    letterSpacing: "0sp"
  titleMedium:
    fontFamily: "Barlow"
    fontSize: "16sp"
    fontWeight: 600
    lineHeight: "24sp"
    letterSpacing: "0sp"
  titleSmall:
    fontFamily: "Barlow"
    fontSize: "14sp"
    fontWeight: 600
    lineHeight: "20sp"
    letterSpacing: "0sp"
  bodyLarge:
    fontFamily: "Barlow"
    fontSize: "16sp"
    fontWeight: 400
    lineHeight: "24sp"
    letterSpacing: "0.5sp"
  bodyMedium:
    fontFamily: "Barlow"
    fontSize: "14sp"
    fontWeight: 400
    lineHeight: "20sp"
    letterSpacing: "0.25sp"
  bodySmall:
    fontFamily: "Barlow"
    fontSize: "12sp"
    fontWeight: 400
    lineHeight: "16sp"
    letterSpacing: "0.4sp"
  labelLarge:
    fontFamily: "Barlow"
    fontSize: "14sp"
    fontWeight: 500
    lineHeight: "20sp"
    letterSpacing: "0.01em"
  labelMedium:
    fontFamily: "Barlow"
    fontSize: "12sp"
    fontWeight: 500
    lineHeight: "16sp"
    letterSpacing: "0.02em"
  labelSmall:
    fontFamily: "Barlow"
    fontSize: "11sp"
    fontWeight: 500
    lineHeight: "16sp"
    letterSpacing: "0.02em"
rounded:
  tick: "2dp"
  control: "12dp"
  tile: "18dp"
  panel: "22dp"
  sheet: "26dp"
  pill: "999dp"
spacing:
  xxs: "2dp"
  xs: "4dp"
  s: "8dp"
  m: "12dp"
  l: "16dp"
  xl: "24dp"
  xxl: "32dp"
  xxxl: "48dp"
sizes:
  touch: "48dp"
  tile: "56dp"
  icon: "22dp"
  iconSmall: "18dp"
depth:
  tile: "6dp"
  panel: "16dp"
motion:
  morphOpen: "spring, critically damped, stiffness 650 (≈ 450 ms), keeps its velocity on a reversal"
  morphClose: "spring, critically damped, stiffness 900 (≈ 350 ms)"
  morphPath: "LIFT 0–0.45 in its own column, then GROW 0.38–1 with the foot fixed above the dock"
  handover: "the incoming glass starts when the outgoing one is within 6 % of home"
  quickExit: "90ms"
  turntable: "opt-in, 6°/s, after 5 s idle, 1.6 s ease in/out, 30 Hz, 5 min at most"
  glide: "after a flick: exponential decay τ 220 ms, 30–360°/s, pitch at 35 %"
  showroom: "chrome to 20 % over 1.4 s after 6 s of turning; the first touch only wakes it"
  enter: "220ms"
  exit: "150ms"
  settle: "180ms"
  recede: "160ms"
components:
  house-pill:
    background: "Glass"
    shape: "pill"
    height: "48dp"
    content: "app logo (28 dp night-blue tile with the OWNER's mark), short name (titleSmall), Demo/Galeria badge, chevron down"
  house-list:
    background: "GlassLight (the pill) → GlassDense (follows the morph)"
    shape: "pill → panel"
    frame: "hangs from the pill's top-left; width min(space, 420dp); down to the dock's row, at most 640dp, above the keyboard"
    content: "head (logo, 'Domy na tym telefonie', chevron up) | houses (60 dp rows, title + one muted status line, open one: check + 'otwarty'), gallery row — scrolling | 'Dodaj dom z linku': field with 'Wklej', 'Więcej ›', 'Analizuj' | 'Ten dom': Etapy, Źródło, Koszty tiles"
  header-button:
    background: "Glass"
    shape: "pill"
    size: "48dp"
  badge:
    textColor: "Accent"
    background: "AccentWash"
    shape: "pill"
    typography: "labelMedium"
  dock-tile:
    background: "Glass"
    shape: "tile"
    height: "56dp"
    content: "icon, caption (labelMedium, InkMutedOnGlass) with a 14 dp chevron, state (titleSmall): 'Widok / Cały dom', 'Etapy / 40% · Ściany'; preview mark + return"
  dock-panel:
    background: "Glass → GlassDense (follows the morph)"
    shape: "panel"
    maxShare: "the dock's column: 62% of the height upright; the column's full height on a phone on its side"
  layer-card:
    background: "#FFFFFF0F"
    border: "1dp GlassRimHigh"
    shape: "control"
    height: "56dp"
  layer-card-selected:
    background: "AccentWash"
    border: "1.5dp Accent"
    content: "Accent icon, semibold label, Accent check"
  view-chip:
    background: "#FFFFFF0F"
    border: "1dp GlassRimHigh"
    shape: "pill"
    height: "48dp"
  view-chip-selected:
    background: "AccentWash"
    border: "1.5dp Accent"
    content: "Accent check, semibold label"
  folding-rule:
    done: "Rule (mint) fill"
    inProgress: "Rule outline, filled to completion"
    notStarted: "RuleEmpty outline"
    height: "52dp interactive, 40dp static"
  ink-button:
    background: "Ink"
    textColor: "Ground"
    shape: "control"
    height: "48dp"
  line-button:
    border: "1dp RuleEmpty (Ink when it is the action that matters)"
    textColor: "Ink"
    shape: "control"
    height: "48dp"
---

# Design System: BuildPlan

## Overview

**Creative North Star: "Minimalny dok" (OWNER's choice, variant C, APK 1356; round D, APK 1357)**

The house is the screen. The model stands large and centred on a calm graphite ground, edge to edge, grounded by a soft contact shadow, and the only chrome over it is a handful of small floating pieces of smoky matte glass: the house pill at the top start, one capsule with "Dopasuj" and the menu at the top end, and a dock of two equal tiles at the foot — "Widok / Cały dom" and "Etapy / 40% · Ściany", each a caption over a state. Each tile lifts out of its slot and grows, as the very same piece of glass, into its own panel (Widok, Etapy) and shrinks back into its slot; nothing else on the screen moves. Nothing else is permanent. Words are achromatic ink; one accent, mint, marks what is chosen or measured — in the chrome and in the 3D alike — always beside a mark or a word. Left alone, the house may turn slowly by itself, if the owner chose that.

This direction replaces the former "Folding Rule" system and its bans (no pills, no shadows, a side rail, a bottom timeline panel). The folding rule survives as the construction axis inside the Etapy panel, now in mint; it is no longer the frame of the screen.

Confirmed rejections, from the owner's briefs: a permanent side rail, a permanent large progress panel, a full navigation bar (variant A), a vertical axis (variant B), a permanent CAD grid, card-heavy dashboards, stacked translucent panels, and dead features shown as main actions.

**Key Characteristics:**
- The house fills most of the width upright and stays centred; the camera frames it in what the chrome leaves free AT REST.
- Two dock tiles; each morphs into its panel. One panel at a time; the other tile, the header and the house never move.
- Liquid glass over the house (K1.8): every pane — house pill, counter, header capsule, dock and its panels, "+" and its menu, the cost card — shows a live frosted copy of the house through its own lens (clear middle, the rim bent and magnified, a faint colour fringe), under an adaptive graphite tint, with the light on the rim only. Matte glass (tint, sheen, grain) remains where there is no copy, and the opaque glass for a pane over a pane (see Elevation & Depth).
- One accent, mint, for chosen and measured things, never alone: a check, a filled mark, a heavier label go with it.
- Rounded, soft shapes from one scale (12 / 18 / 22 / 26 dp and pills).
- Every colour, space, corner, size, depth and motion comes from `Theme.kt` and `Motion.kt`.

## Colors

Graphite neutrals in tight tonal steps, achromatic ink in three levels, and one mint accent.

### Primary
- **Mint** (`Accent`, also named `Rule` where the construction axis draws it): what is chosen (the layer card, the view chip on screen, the menu's check) and what is measured (the done segments of the axis, the in-progress fill, the "now" tag, the saved percentage on the Etapy tile, the "Demo" badge). A preview is the mint as an OUTLINE (the hollow preview tag), never a fill.
- **Mint wash** (`AccentWash`): the quiet fill under a chosen card or chip, always with the 1.5 dp mint rim and a check.
- **Ink on mint** (`OnAccent` / `OnRule`): ticks and text on the mint (12:1).

### Neutral
- **Model background** (`PresentationLook.MODEL_BACKGROUND`): the 3D ground, a calm mid graphite a step lighter than the app's own ground, with a soft Compose vignette at the corners. The skybox input is #303740; Filament's tone curve (ACES legacy, now named explicitly in the view's `ColorGrading` so an upgrade cannot change it) draws it as ≈ #222B36 on screen (measured, round D). Until APK 1356 the input was #1E2329 and it rendered #0F141A — the house floated in a near-black void.
- **Selection in 3D** (`render/Selection`): the chosen element's own feature edges in mint (its faces pushed back one depth step so the edges draw over them), and a mint glow at about a sixth of its strength that keeps the element's light and shade. The box outline only for an element with no edges of its own (a pane). Until APK 1356 an emissive blue flattened it.
- **Contact shadow** (`presentation/ContactShadow`): eight stacked outlines of the ground-standing objects' convex hull, black at 7.2 % each, growing 0 → 1.4 m beyond it (denser near the wall): ≈ 45 % at the foot, nothing 1.4 m out. Presentation only, MODEL only, only while something that stands on the ground is shown.
- **Room floors** in MODEL: a neutral warm grey (#A7A196 at 22 %); teal read as the chosen-element mint.
- **Graphite Ground** (`Ground`): the places without the model (the analyzer task, the no-house state).
- **Raised / Sheet** (`Raised`, `Sheet`): opaque sheets that carry dense text — the house menu, the full tools sheet, the source sheet, the element details, dialogs.
- **Well** (`Well`): a translucent dark step under an open stage row inside a panel.
- **Hairline** (`Hairline`): 1 dp dividers.
- **Ink / Muted Ink / Faint Ink** (`Ink` 15:1, `InkMuted` 8:1, `InkFaint` 6:1 on the ground): text in three levels; Faint is metadata only. On the light resting glass of a tile or a pill, muted words take `InkMutedOnGlass` (#C3CBD4), a step brighter.
- **Rule Grey** (`RuleEmpty`): the outline of a stage not started, graduation ticks, an idle LineButton border.
- **Error** (`Error`): with the caution mark, never alone.

### Named Rules
**The Mint Means Chosen or Measured Rule.** The mint never marks an action, a focus or a link. A chosen thing is also a check, a filled mark or a heavier label.

**The Never Invented Rule.** With nothing saved, the Etapy tile says "Etapy / Nieustawione": no percentage, no stage, no date.

## Typography

Barlow for everything read and Barlow Condensed SemiBold with tabular figures (`Measure`) for measured figures only: one family in two widths (taste pass, APK 1358). Barlow is a low-contrast grotesk drawn from road and site signage — the lettering of a building site, the place this app is about — where Roboto was the face of every Android app. Material's scale is kept; titles take Barlow SemiBold, labels Medium, body Regular with a touch of tracking on the small roles. Labels on glass are titleSmall (tiles, pill), titleMedium (panel titles), bodyMedium (cards), labelLarge (chips). A measured figure stands after its name with no separator — the narrower face says it is a number ("Ściany 40%", the figure in mint).

### Named Rules
**The Plain Join Rule.** Facts are joined the way a sentence joins them — a comma, a full stop, a colon — never with a middle dot ("Z tyłu, bez dachu"; "Postęp wg etapów 2%. Zapisano …"). Dense diagnostic lists in the analyzer keep their dots.

**The Every maxLines Has An Ellipsis Rule.** Checked at font scale 1.3: the pill's name, the tile labels and the chips end in an ellipsis rather than wrap into the house.

## Layout

The workspace (`HouseWorkspace.kt`) is the root whenever a house exists.

- **Header (top, inside the safe area):** the house pill at the start (H1: the app's logo, the short name — "Marcówki" for the showcase, from the scene registry's `showcase.short`, else the title — a discreet mint-wash badge "Demo" or "Galeria", a chevron; it grows into the glass list of houses), and at the end ONE glass capsule: "Dopasuj" (its glyph a frame, or a house once fitted — the second tap goes home) | ⋮. Under the pill, only when there is something to say, one status pill.
- **Dock (foot), by arithmetic (`DockLayout.of`):** a row of two equal shares, as wide as the window allows (440 dp at most), a function of the window alone — no label, open panel, selection or keyboard is an input, so nothing a tile shows can move a slot. "Widok" over the layer (or the named view: "Z tyłu · Bez dachu") and "Etapy" over "40% · Ściany" (the figure first, so an ellipsis cuts the name, never the number), "Ostatni: Dach" or "Nieustawione"; while a stage is previewed, the hollow preview mark, "Podgląd" over the stage's name, and a 48 dp × that returns.
- **Panels:** both open in the dock's own column, their foot just above the dock: upright at most 62 % of the height, so the house stays in view; the tile leaves its slot, the other tile stays. On a phone on its side (under 480 dp tall AND at least 600 dp wide) the dock and its panels are a column at the start, a panel as tall as the column under the header, and the house is framed BESIDE the column, at rest and with a panel open alike. A short, narrow window keeps the upright dock. The keyboard lifts only the open panel; the dock, the frame and the house ignore it.
- **Context pieces:** the chosen element's pill above the dock (name, storey, the way to its details, ×); the gesture hint once at the first start; the details in a sheet from the foot (a side panel on a phone on its side). While the details sheet stands upright, the dock steps aside under it.
- **Framing:** the camera frames the house in what the resting chrome leaves free (under the header, above the dock — or beside the column on its side), computed by arithmetic so it is right in the first frame; opening or closing a panel never moves it; an element's details ease the frame once to their final size (measured by size, not by where the sliding sheet stands). The whole house is fitted by the corners of each object's own box, CENTRED by moving the focus until the projected extent is symmetric — an L-shaped house's empty box corner (a rear terrace, a garage wing) no longer pushes it small and aside. The parallel views keep their box fit (identical for axis-aligned views).
- **Grid:** the one-metre reference grid is a view setting in the menu ("Siatka pod domem"), off at the start, remembered on the phone.

## Elevation & Depth

**Liquid glass, one recipe (K1.8, OWNER on APK 1393: "like Apple's").** Every piece of chrome over the 3D is `GlassSurface` / `MorphSurface` / the cost card, all drawn by `Modifier.matteGlass` with a `LiquidGlass` (`ui/LiquidGlass.kt`) — implemented once, shared by all. Layers, bottom to top:
1. *Depth and contact*, unchanged: a soft depth OUTSIDE the shape only (eight rings, `Depth.tile` 6 dp → `Depth.panel` 16 dp with the morph) and a 1 dp dark contact hairline round it (`GlassContact`).
2. *The house through the lens.* The window cannot sample the `SurfaceView` Filament draws into, so the glass draws a copy of it. One frosted copy of the Filament surface serves every pane (`HouseBackdrop`: PixelCopy at 1/4 size, `Frost` — three box passes of radius 3, σ ≈ 3.5 copy px ≈ 14 screen px; colour ×1.4; glare folded under 104/255). Each pane draws it through a rounded-slab lens (`LensMath`): inside a 14 dp rim band (held within the corner radius) a point at depth x shows the backdrop at x + A·(1 − x/B)², A = 0.42 B — clear in the middle, magnified and bent along the rim, never folding (A/B < ½). API 33+: an AGSL `RuntimeShader` per pane evaluates it per pixel, red refracted 12 % more and blue 12 % less than green (the rim's colour fringe). API 26–32: the crop under the pane is a `drawBitmapMesh` whose vertices (≈ 4 dp apart) are placed by the exact inverse lens; the fringe is a faint cool-to-warm line inside the rim. A refused shader falls back to the mesh.
3. *Milk and adaptive tint.* 6 % milk (`GlassMilk`), then the graphite tint (`GlassFrost`'s colour) at the least alpha — between 20 % and 58 % — at which ink keeps 7:1 and both muted inks (`InkMutedOnGlass`, `InkMuted`) 4.5:1 over the brightest frosted channel under that pane (`GlassRecipe`, `BrightnessGrid` of 4 × 4 copy-pixel maxima; `GlassRecipeTest` sweeps all 256). A pane over a dark part of the house is clearer.
4. *Content.*
5. *Light on the rim only*: a 1.25 dp rim lit from the top left (78 % white), fading along the sides and glinting back at the bottom right (40 %), and a soft 3 dp bevel glow inside it. No sheen, no grain, no inner light over the middle — K1.7 had them, and with them the card's muted words over the palest house measured 3.7:1.

The copy follows the house while the workspace shows it (K1.9, OWNER on APK 1394: "it needs optimising"): a new one when the camera moved (at most every 160 ms); for the house's own animation with the camera standing (smoke, "Żywy dom") at most once a second; while a modal pane is up (the "+" menu, the card: the shade takes every gesture, so the camera stands) the copy is frozen and only a camera move retakes it. Never two at once, frosted on one background-priority thread into reused buffers and two output bitmaps written in turn, and never more often than six times the last copy-and-frost time. A still house costs one copy. The panes read the copy only in the draw phase: a new copy redraws the glass and recomposes nothing. Without a copy the panes are the matte glass (88 % `Glass`, sheen, grain, bevel); the frost fades in over 220 ms (a cut with reduced motion). A pane over another pane — the card over the cost list, the undo notice — is the opaque glass (`GlassOpaque`): glass is a one-layer material.


### Named Rules
**The One Layer Rule.** Glass is a one-layer material: two tints stacked never reach cover. A popup over glass (the ⋮ menu) takes `GlassOpaque`; dense lists live in opaque sheets.

**The Solid to the Finger Rule.** Every surface over the model takes `Modifier.solidToFinger()` first: it takes part in hit testing over its whole area without consuming anything, so a touch on glass never orbits the camera or picks a wall behind a label. The morphing glass is solid over exactly its current rectangle, and nothing outside it is; the 3D left uncovered stays live.

## Shapes

Soft and rounded, from one scale: `tick` 2 dp (axis segments and marks), `control` 12 dp (buttons, layer cards), `tile` 18 dp (dock tiles, status and selection pills), `panel` 22 dp (open panels), `sheet` 26 dp (modal sheets, rounded on the edge they rise from), `pill` (the house pill, header buttons, view chips, badges). The morph interpolates the corner from `tile` to `panel`, never past half the shorter side. Icons (`ShellIcons`) are 24 dp outlines at one 1.75 stroke with round caps, including the layer marks (house, roof off, ground floor, attic), the grid and ⋮.

## Motion

One policy (`MotionPolicy`, read through `LocalMotionPolicy`).

- **The morph (round D).** A dock tile and its panel are one `MorphSurface` on a staged path: LIFT — the tile rises straight up in its own column, its size unchanged, until its foot stands above the dock; GROW — with the foot fixed there, it widens to the column and grows upward into the panel. The two overlap a little, so it is one gesture, and the glass never crosses the other tile (a unit test sweeps every window). Position, size, corner, tint and depth follow; integer edges, so the rim never shimmers. The tile's words are gone by 20 % of the way; the panel's arrive only once the glass has grown 93 % — pinned where they will stand, so they are never seen cut by a moving edge — and take touches and TalkBack only from 95 %. Critically damped springs (stiffness 650 open, 900 close, no overshoot) carry their speed through a reversal. Switching panels sends the open one home and starts the other once it is within 6 % of home. The progress is read only in layout and draw: a frame of the morph recomposes nothing. The selection pill and the hint step aside in 90 ms before a glass grows.
- **The idle turntable (opt-in, "Obracaj dom, gdy go nie dotykam").** Off unless chosen; remembered. After 5 s untouched the camera settles (700 ms) where the whole house stays in view at every angle — about the centre of the smallest circle round the house in plan, never nearer than the owner stood — and turns at 6°/s with a 1.6 s ease in; after 5 minutes it eases out and holds. It starts only from a whole-house view (not a close-up, a pan, an isolated or a selected element; the menu then says "Ruszy z widoku całego domu"). It never runs with a panel, a sheet, details or the menu open, under a finger, during a glide, with animations off, under TalkBack, in battery saver, on a warm phone or with nothing standing; the menu row says which. It draws at most 30 frames a second and asks the display for 30 Hz. The touch that stops it only stops it (no selection, not half of a double tap). After 6 s of turning the chrome fades to 20 % (showroom); the first touch anywhere only wakes it.
- **The glide.** A one-finger turn released while still moving glides on and comes to rest (τ 220 ms; starts above 30°/s, capped at 360°/s, vertical at 35 %); exact per frame, so the frame rate does not change where it stops. Never with animations off; any touch, preset or framing stops it.
- **The camera.** A pinch zooms toward the fingers (the point under them stays under them); a double tap beside the house is "Dopasuj"; the pitch stops 10° below level. The arrival shot plays once per house per process.
- **Elsewhere:** enter 220 ms, exit 150 ms, quick exit 90 ms, settle 180 ms, recede 160 ms (the header and resting tiles fade to 18 % while a finger turns the model); `enterDelayed` when one dense line replaces another. Cards and chips dip to 96 % while pressed (a layer scale: nothing beside them moves).
- **Animations off.** With `ANIMATOR_DURATION_SCALE = 0` every morph snaps and every transition is a cut (Compose ignores the setting by itself, so `rememberSystemMotionPolicy` reads it live).
- **The 3D at rest draws nothing new.** Since APK 1356 the Filament canvas submits a frame only when the camera, the viewer state, the surface or a pick changed (plus two settle frames for pacing); a step of the idle turn asks for one frame only. An idle house keeps its last frame on the surface, now at full resolution (dynamic resolution off since round D: the last frame of a burst no longer keeps a soft, reduced scale). The sun's shadow map is not warped by the view (LiSPSM off, 2048), so shadows do not crawl as the house turns.

## Components

### House pill
48 dp light glass pill (H1, OWNER: "in the top-left corner, by the house name, the app's logo"): the app's logo — the OWNER's mark drawn from its vector layers (`ui/brand`) on its own 28 dp night-blue tile, as on the launcher, because the white-and-warm mark is drawn for a dark ground and does not read on light glass by itself; rasterised once per size — then the short name in titleSmall with an ellipsis; the badge is labelMedium mint on a mint wash ("Demo" for the showcase, "Galeria" for a developer-gallery scene, none for a house from a link); the chevron down. The kind ("Model demonstracyjny", …) is its `stateDescription`; the full name stands in the house list. A long press is the hidden guest-mode switch; in guest mode the pill is the name and the logo only and a tap does nothing.

### House list (H1)
The pill's own glass grows into the list of houses — the house menu over an open house — as one `MorphSurface` on its hanging path (`PanelFrame.hangs`): it hangs from the pill's top-left corner and widens and drops in one movement (no lift: the pill already stands where the list hangs), the dock's springs, words arriving at 93 % growth; a cut with animations off. Frame by arithmetic (`SwitcherLayout`): as wide as the space allows up to 420 dp, down to the dock's row and at most 640 dp, and never past the keyboard (the foot with the field stays above it). Modal: a light shade (32 %) takes every gesture and closes on a tap; Back closes it first; the chrome under it leaves TalkBack's tree; the header capsule and the pills under the pill fade out with the morph, so the list never stands on other glass (one layer). Head outside the scroll: the logo where the pill's logo stood, "Domy na tym telefonie" (pane title, heading), a chevron up that folds it back (48 dp). Then, scrolling and faded at the cut: the houses, 60 dp rows, title (two lines) and one muted status line, the open one with a mint check, a heavier title and "otwarty" for TalkBack (never colour alone), brought into view when the list opens; the developer gallery row. Outside the scroll at the foot: "Dodaj dom z linku" — the link field with "Wklej" (the analysis task's own link, paste and check: one validation, the link taken out of copied text), "Więcej ›" (the task: settings, details) and "Analizuj" (ink; an outline while there is nothing to analyse), and a running or failed analysis under it with the way to the task; then "Ten dom" as three equal tiles, a mark over a name: Etapy, Źródło, Koszty with the total. Choosing a house, a tile or the gallery closes the list (one sheet at a time). With no house open (a house that failed to load) the opaque house menu sheet stands in for it.

### Header buttons
One glass capsule with two 48 dp targets and a faint divider. "Dopasuj" is two-stage like a map's location button: the first tap fits what is shown at the current angle (only the shown part when a layer or a stage hides some), the next goes home — every layer, the whole-house perspective; its glyph says which. ⋮ is a `DropdownMenu` on `GlassOpaque`: "Wygląd modelu" (the looks, chosen in place, the menu stays open), "Obracaj dom, gdy go nie dotykam" and "Siatka pod domem" (switches: a mint check when on, the word "wyłączone" when off; a second line says why a chosen turntable is held), "Wszystkie narzędzia" (the full tools sheet), "Źródło modelu i analiza".

### Dock tiles
56 dp glass tiles with `tile` corners, two equal shares of the dock; the whole tile is the button (role Button, `onClickLabel`, the state in `stateDescription`). A caption over a state; a 14 dp chevron beside the caption says it opens upward; the Etapy tile's percentage is mint Barlow, first, only when saved. The state cross-fades in place; the size never changes. In preview the tile's × is its own 48 dp target.

### Widok panel
Head outside the scroll (mark, titleMedium "Widok", ×). "Co widać": the four layers as cards in one row (a selectable group): mark and name; chosen = mint wash, 1.5 dp mint rim, mint mark, semibold label and a mint check. Under them one fixed 48 dp line: what the chosen layer leaves out, in words from the filter itself, with "Pokaż wszystko". "Skąd patrzysz" with the view on screen at the end, then one always-visible, sideways-scrolling row of view chips (Perspektywa, Z przodu, Z tyłu, Z lewej, Z prawej, Dach z góry, Rzut parteru, Rzut poddasza, Aksonometria) with a fade at the cut end. A layer choice keeps the panel open (compare layers in place); a view choice closes it, because the answer is the house. A level parallel view (an elevation) gets a faint ground line, fading in over the last 5° to level. The rest stays in the full tools sheet.

### Etapy panel
Opens LOW, axis first, so the house it rewinds stays in view: head ("Etapy budowy", "Postęp wg etapów 2% · Zapisano …" or "Postęp nieustawiony"), the construction axis (52 dp, mint; a drag at the screen's edge is the axis's, not Back), one fixed 52 dp line that says what the 3D shows, and one row: "Odtwórz budowę" (plays the stages that change the house, 750 ms each, then back; any scrub, the list or closing the panel ends it where it was) and "Ustaw etap budowy" / "Lista etapów (17)". In a short window that body scrolls. The list (`StagesScreen(compact = true)`) opens on request and folds when a stage is previewed. A stage in progress offers "Zakończ i zacznij: <next>" (one deliberate action) and "Oznacz jako zakończony"; completion by quick chips 0/25/50/75/100 and −5 / +5 against a draft (kept across scroll and rotation), saved only by "Zapisz NN%" and put back by "Anuluj"; a kept save ticks once under the finger.

### The construction axis (folding rule)
Done: solid mint. In progress: mint outline filled to its completion. Not started: RuleEmpty outline. The solid tag marks NOW; a hollow tag with a hairline marks the PREVIEW. Scrubbing snaps stop by stop, moves only the preview and never changes saved progress; TalkBack reads it as an adjustable control.

### Buttons
`InkButton` (filled Ink, Ground text, 12 dp corners, 48 dp), `LineButton` (1 dp outline, Ink text), `QuietAction` (text only). Actions are ink, never mint.

### The cost card (K1.7, compacted in K1.8 and K1.9)
Liquid glass grown out of the "+" menu, bottom-anchored, as tall as its content up to all but a 48 dp band of the house. K1.9 (OWNER on APK 1394: "not everything is chosen every time; pictures instead of words"): what every cost has stays in view, what only some have folds away or is one picture. No visible title (the card's pane title says "Nowy koszt" / "Edytuj koszt" to TalkBack: it grew out of "Dodaj koszt"). Line 1: the amount — Barlow Condensed SemiBold 40 sp tabular (`Measure.amount`, stepping to 34 and 28 sp), grouped while typed, "zł brutto" quieter after it, on a dimension line (ink and 2 dp while typed; the error colour, a caution mark and a live region when not above zero) — and at its end the day as a chip (a calendar leaf and "dziś", "wczoraj", "8 gru"; a tap opens the calendar). Line 2: the name, one line whose placeholder says what it is ("Nazwa, np. pustaki 25 cm"); earlier names as chips only while it is typed. Line 3: the category field — its picture and name, a chevron — then up to three of the latest categories as one-tap pictures (as many as leave the field 150 dp), then "Drobne / akcesoria" as a 48 dp picture toggle (🔩; chosen: mint wash and rim and a check in its corner). A tap on the field opens the list in place: every category with its picture in catalogue order, then "Własna kategoria"; 48 dp radio rows in a 264 dp scrolling well; a choice closes it. Then the plans (below) and under them one row: two picture segments, "Cały dom" (the house's section) | "Na zewnątrz" (a tree), 52 × 48 dp each with a check in the chosen one, and — once two rooms or more are chosen — the split bar (14 dp on the plans' colours, ink grips) with a picture button "Po równo"; the bar writes no per cents (they are on the plans; TalkBack hears every share and amount in its state and moves each by 1 %); with no rooms, a few quiet words say the plans are the third answer. Actions outside the scroll, a hairline above: "Więcej ˄" (quantity, kind, stage, note open inside the scroll), the bin (editing), "Anuluj", "Zapisz" (ink, ≥ 112 dp, an outline while it cannot save). Every picture-only control has Polish words for TalkBack in strings.xml, a 48 dp target and its state as a mark, not a colour. Emoji are drawn only where the phone's font has the glyph (`Paint.hasGlyph`), else the receipt line icon.

### The room plans (K1.5, restyled in K1.8, on the glass in K1.9)
An architect's plan drawn on the card's own glass (K1.9, OWNER on APK 1394: no white paper, no storey names — "the plans belong to the card"): walls cut 0.3 m above the floor and filled solid at their real thickness, the exterior walls (0.33–0.47 m in the showcase) in ink (`PlanInk.Exterior` = `Ink`), the partitions (0.07–0.13 m) a step quieter (#C7CED6); no floor fill, so an unchosen room is only its drawing; at every door a quarter arc and the leaf, a window as thin lines on both faces of its wall with the glazing between and the wall cut out of the plan's layer under it — both muted (#9BA5B0) and thin. Contrast over every pane the adaptive tint allows (`CostCardCompactTest`): walls 7:1, partitions and names 4.5:1, symbols and a chosen storey's walls 3:1. Names in Barlow Condensed SemiBold capitals only where they fit whole on a half-width plan; bare areas of unnamed rooms only on a full-size plan. Chosen rooms take their split colour, a dark outline, dark name and a % badge — the one place the share is written (a room no plan shows carries it on its chip). A chosen storey: mint exterior walls with a halo, a mint wash over its floors and a check in the plan's corner. The storey's name is TalkBack's only. Two plans side by side across the card's whole width (10 dp into its side padding, 6 dp apart), height by the house's proportions (≤ 230 dp); pinch-zoom per plan; the K1.6 stacked layout and its button are gone. Swing and hinge remain a DISPLAY ASSUMPTION (`PlanSymbols`). Paths are made once per storey off the main thread (`PlanGeometry`).

### Editing the house (1418)
The house is edited where it stands, the way the fence is: touch a thing, its handles stand on it, pull. `ui/edit/`; the engine (docs/HOUSE_EDITING.md) says what can be changed, by how much and where the handles are, and the screen draws whatever sheet it is given — it knows no kind of element by name.

- **In and out.** "Edytuj dom" at the top of ⋮, or "Edytuj" on a held element's panel. The shelf's glass grows into the editing glass; the house pill leaves, the header capsule stays (⋮ then holds only what of the house is seen — an inner wall needs the roof off — and "Przywróć dom z analizy", the one question asked in a window). The camera stays the owner's. The house is framed once, by a constant (`EditFrame`), and nothing the glass shows moves it. Back goes one step out: a page, the thing in hand, the editor.
- **In hand.** The element's outline (`ElementOutline`) and its handles. The same spot touched again goes on to what holds the thing or stands behind it; the panel names it and, in the accent under the name, what it stands in — a touch goes there. A small thing takes a touch within 22 dp of it.
- **Handles.** The fence's own language: white with a dark rim, mint in the hand. SIDE and TOP a bar across the way they go with an arrowhead each way, CORNER a disc, MOVE a larger disc with four arrows. 48 dp apart wherever the window has the room, stepped aside on a stem where they would pile up; what the house hides is at a third and gives way to what is seen. A limit gives a little and holds; an alignment catches within 8 dp and lets go at 13, ticks and shows a thin mint line; figures are as round as the finger is far.
- **While a handle is pulled** the glass is one line, the other handles step back, the change is drawn in mint lines and the number with its unit rides 46 dp beside the finger. A refusal springs the handle back and says why beside it, in one sentence.
- **Exact placing.** At rest every handle carries its number and the distances to the walls about the thing lie on the house as tapes; a number tapped opens the app's keypad, pulled it carries its handle. The last number waits three seconds where the finger left it. Near a guide a slow finger goes at a third of its pace; caught, its line is drawn, what it lines up with is outlined at half strength and two words beside the number say what it is ("na środku"). "Przyciąganie", the magnet in the foot, switches this off; struck through and grey when off, remembered.
- Numbers never lie on a handle or on one another: one with no room is left to the panel. They leave while the camera moves and come back when it rests.
- **The glass** (reading tint, `GlassSurface`): the name and what can be done with the whole (icon over a word; the icon alone at large type), the groups as tabs with an underline, two and a half rows of numbers or two of pictures, and a foot that is never scrolled away: back, forth, the magnet, "Dodaj", "Gotowe". A number is − value +; the value opens the app's keypad (`KeyPad`). Sizes under a metre are said in centimetres. Choices are pictures in one line weight (`EditDrawings`, the thing in ink over a faint wall or roof); materials are scraps drawn in the colour the thing has.
- **Colours**: the house's own first, then a shelf that suits the thing (façade, roof and frames, wood), "Inny kolor" at the start of the row as three strips. The house wears a colour when the finger lifts.
- **Removing** asks nothing and offers "Cofnij"; only where others go too does the glass say which.

### Sheets over the house
Opaque `Sheet` with 26 dp top corners on a scrim, no drag pill: the house menu where there is no house pill (a house that failed to load; over an open house the menu is the house list above), the full tools sheet, the source sheet, the developer gallery.

### Photos under the plaster (1418)
The held element's glass carries one row, "Zdjęcia": two 48 dp actions (camera, picture) and, once there are any, 68 dp thumbnails; a small corners mark on a thumbnail means it can be measured on. An open photo is a page of its own on the opaque `Ground`, never glass: the picture, and under it (beside it on a phone on its side) the words of the last touch — two large figures, "42 cm / od lewego rogu", "110 cm / od podłogi", then the nearest opening, the nearest drawn line, and always the likely error with "Nie zastępuje wykrywacza przewodów". The room for those words is kept before the first touch, so the photo never moves under the finger. Mint is the measure and the marks; each kind of cable has its own colour and its word beside it. Aiming goes through a lens above the finger (58 dp, 2.8×). Badges on the house stand only while asked for. "Prześwietl" settles the house under a 62 % scrim and brings the straightened photo up on its wall over 900 ms; it is drawn by Compose over the 3D from the wall's projected corners and redrawn only when the camera moves.

### Sound and birds (1418)
- **Two sides, two volumes.** The world and the house (wind, rain, waterfalls, birds, windows, tiles, building, the garden) follow one slider, the interface the other; one switch for both, in ⋮ → "Dźwięki". On at the start, and low.
- **The interface says only what has happened**: the shelf at rest, a look chosen, a snap, a key, a cost saved, a step undone, a refusal, a lamp. One soft wooden bar in different notes; always beside the haptic of the same moment. Ask for it with `LocalTouchSound`; never play a file from a screen.
- **The house is watched, not wired.** `sound/WorkSounds` reads the values the renderer is given each frame, so a sound falls when the thing is seen. A new animation needs a rule there, not a call in it. Many pieces are thinned to at most eighteen sounds a second.
- **Manners stand above the switch** (`SoundManners`): nothing on silent or vibrate, in a call, in the background; the touches alone while somebody's music plays; never audio focus.
- **Every sound is ours**: `tools/sounds/make.py` computes them, `check.py` measures and draws them. Hardly anything under 200 Hz or over 9 kHz: it is a phone's speaker.
- **Birds** (`presentation/Birds`) fly by the house's own clock and rest with it. They may be nowhere but over `BirdAir.floor`. Small, few, never in the way of a finger; one that is touched flies off.

## Do's and Don'ts

### Do:
- **Do** take every colour, space, corner, size, depth and motion value from `Theme.kt` / `Motion.kt`.
- **Do** keep the house the screen: frame it by the chrome at rest, centred, and never move the camera when a panel opens.
- **Do** grow a panel out of the tile that opened it, as one surface, and close it back into the same slot.
- **Do** say every state as a mark and a word (`stateDescription` on merged nodes), with mint only for chosen or measured things.
- **Do** keep panel heads and the one way out outside the scroll, and fade a cut list or row.
- **Do** check at font scale 1.3, with animations off, upright and on the side, and with the 3D uncovered still turning under a finger.
- **Do** derive the dock, the panel frames and the chrome's footprint from the window alone (`DockLayout.of`, arithmetic insets), never from a label, a measured child or the keyboard.
- **Do** end every way out of the idle turn the same way (the turn stops, the chrome comes back).
- **Do** keep every touch target at least 48 dp, and every `maxLines` with an ellipsis.

### Don't:
- **Don't** bring back the side rail, the permanent timeline panel, a navigation bar or a vertical axis.
- **Don't** stack translucent glass, or let a panel cover almost the whole screen on its side.
- **Don't** read the 3D surface back except through the one shared `HouseBackdrop` (1/4 size; frozen under a modal pane, retaken for a camera move at most every 160 ms, for the house's own animation at most once a second, throttled by its own cost); never a second copy per pane, never a per-pane recipe.
- **Don't** run an animation loop at rest, or redraw the 3D when nothing changed — and don't fake it with a static picture. The opt-in turntable is the one exception, and it holds for every reason listed under Motion.
- **Don't** let a tile's state, a pill or the keyboard change the size or place of anything else.
- **Don't** show an invented percentage, stage or date when nothing is saved; a preview never saves.
- **Don't** expose a dead or unfinished feature as a main action; keep the full tools one tap away in the menu.
- **Don't** let the UI own semantic truth: layers come from the filter, views from the presets, stages from the session.
