# ADR: the "Kinowy" look — an HDR light rig and a post-process volume

Status: accepted, unverified on a phone. Answers the OWNER (2026-12-03): "daj jakiś styl graficzny wykorzystujący
HDR, bo chcę, aby była ładna ta aplikacja. Jakiś post-process volume, jakby w takim trybie."

## Decision

A new presentation, `PresentationMode.CINEMATIC` ("Kinowy", rail "Kino", family HOME, after "Baśniowy"). It is
REALISTIC's house — the model's own finishes, the REALISTIC swatches, tiles, battens, flashings, deck boards and
glass, all through the same dispatch (`appearanceOf`, `patternOf`, `coverAppearance`, …) — under a different light and
a post-process "volume" over the whole view. Geometry, uploaded buffers, the set of entities, picking and the
selection rules are untouched: switching to it is parameter writes and a swap of the view's environment.

`PresentationLook.volume: PostProcessVolume?` carries the volume. Every older look has `null` and is drawn exactly
as before: the renderer only touches the new view state when a look has a volume, and gives the plain state back
(skybox, harmonics, ACES legacy grading, bloom and vignette options read at start, PCF, the sunny-16 camera, the sun's
halo values read at start) when the look changes. A test holds every older look's values identical whatever the
effects quality, and the plain camera at f/16, 1/125 s, ISO 100.

## What the volume does (`presentation/CinematicLook.kt`)

| Effect | FULL | LIGHT (fallback) |
| --- | --- | --- |
| Tone curve | AgX, PUNCHY look (replaces ACES legacy for this look only) | same |
| Camera | f/16, 1/125 s, ISO 100 (EV100 ≈ 15, "sunny 16") | same |
| Grade (LUT, MEDIUM) | exposure +1.0 EV, contrast 1.05, vibrance 1.0, saturation 1.0, white balance +0.04 (warm), shadows ×(0.97, 1.0, 1.05), highlights ×(1.04, 1.0, 0.95), ranges 0/0.333/0.55/1, gamut mapping on | same |
| Bloom | strength 0.12, threshold on (only pre-exposed light > 1 blooms: the sun disc, the sky round it, sun glints), highlight cap 60, 360 px base, 6 levels, MEDIUM, no lens flare | 180 px, 5 levels, LOW |
| Vignette | mid point 0.75, roundness 0.55, feather 0.65, near-black warm | same |
| Ambient occlusion | intensity 0.85, radius 0.55 m, power 1.1, MEDIUM, HIGH upsampling, half resolution | LOW, MEDIUM upsampling |
| Sun shadows | DPCF, penumbra scale 0.25 | PCF |
| Anti-aliasing | MSAA 4× (the view's, unchanged) + FXAA | same |
| Sun | 110 000 lx, (1.0, 0.89, 0.74), from REALISTIC's quarter about 31° up; disc in the sky (engine's `showSun`, the view's 1.2° radius), halo size 7, falloff 60 | same |
| Sky light | IBL: 9 RGB SH bands + a 128² RGBA16F reflection cubemap with 5 prefiltered levels, intensity 18 000 | 64², 4 levels |
| Background | the sky as a skybox cubemap (128², ×1.9 display gain), blue gradient overhead, bright haze at the horizon, a cool haze below it | 64² |
| Ground sheet | lawn #6f8a5a | same |

The look runs the wandering sun of "Żywy dom": the sun casts shadows, so `SunDrift` turns it (±24°), the disc follows
the light; the sky's broad glow stays where the look put it.

## The sky is computed, not downloaded (`presentation/ProceduralSky.kt`)

No HDRI file: a function of direction (zenith → horizon power gradient, a ground haze below, two von Mises–Fisher
lobes round the sun). From it, on the first use of the look (≈ 20 ms on a warm desktop JVM, 60 ms cold; once per
session and quality):

- the harmonics, projected on a fixed latitude–longitude grid and turned into the polynomial form Filament's shader
  evaluates (`1, y, z, x, yx, yz, 3z²−1, zx, x²−y²`, Lambert-convolved, ÷π). A test checks them against brute-force
  irradiance integration of the same sky (within 6 %), positive everywhere, cool from above (blue/red 1.3–2.2),
  warmer and brighter from the sun's side; a uniform sky gives only the constant term equal to its radiance;
- the reflection cubemap in `cmgen`'s face order and texel orientation, each mip level prefiltered analytically for
  the roughness Filament samples it at (`lod = (levels − 1)·r(2 − r)`): the sun's lobes widen as convolved vMF lobes,
  the rest blends into the irradiance, reaching it at full roughness;
- the skybox from a second sky, the backdrop (same zenith-to-horizon structure, a deeper blue overhead and a slower,
  cool haze below the horizon), brighter by a display gain: the background reads as a bright sky without the fill
  light growing with it (the skybox uses the IBL's intensity, so it needs a texture of its own).

The light's sky is deliberately less saturated than a physical one (zenith (0.34, 0.44, 0.62)): with a deep blue fill
the anthracite roofs and dark renders turned navy, against "keep the model's colours".

## How it was checked off the phone

Filament 1.75.1's desktop build (static libraries from the release, OpenGL under Xvfb + Mesa llvmpipe) rendered
two shipped scenes (Marcówki `marcowki-c-v35501`, Bakopy `bakopy-g2e-v3610`) from three cameras in REALISTIC, CINEMATIC
FULL and CINEMATIC LIGHT, with the repo's own `technical.mat` / `translucent.mat` compiled for desktop, the bytes the
app computes (appearances, patterns, sky SH and cubemap levels) dumped from a JVM test, and the same view options.
That harness lives outside the repository (scratch); it is evidence, not a product path. What it settled:

- the cubemap orientation: looking at the sun, the baked glow is centred on the disc the engine draws;
- AgX PUNCHY over AgX, Filmic and ACES at this exposure (AgX alone was grey and flat, Filmic and ACES washed out);
- white balance sign: positive warms (so +0.04, not negative);
- **screen-space cone tracing rejected**: it mottled the roof tiles' relief at the mobile sample count;
- DPCF penumbra 0.25: at 1.4 a pergola's slat shadows disappeared into one blur; the engine's sun radius (1.2°) is
  about four times the real one, so a quarter is close to physical;
- vignette 0.62 was a dark frame; 0.75 stays in the corners.

Desktop is not mobile: the mobile material variants, a phone GPU's precision and its frame time were not measured.

## Not done, and why

- **TAA**: the canvas draws on demand, three frames after a change; TAA needs many more to converge, so the still
  image would be the unconverged one. MSAA 4× + FXAA stays.
- **Dynamic resolution**: stays off, as round D decided (the last frame of a burst kept a random scale).
- **Screen-space reflections**: Filament's SSR reflects on opaque surfaces only; the panes are translucent, so it
  would cost a pass and change nothing that reads.
- **Bent normals**: not enabled — not measured in the harness, and nothing showed a need for them.
- **Lens flare**: off (ghosts over a house look cheap; the sun is rarely in the frame).
- **Sharper glass**: the panes keep the glancing sheen and minimum roughness of v3.57.1 (the OWNER's flicker fix),
  so sun glints on glass are soft and rarely bloom.
- **Off-thread sky computation**: the sky is computed on the main thread the first time the look is shown (tens of
  milliseconds once); a hitch there is a look switch, not a frame of motion.

## Quality fallback

"Efekty HDR: Pełne / Lżejsze" in the Wygląd pane and "Lżejsze efekty HDR" under the looks in the menu, shown only
while "Kinowy" is chosen; remembered (`effectsQuality`); a phone the platform reports as low-RAM starts with LIGHT.
LIGHT halves the bloom's resolution and drops a level, lowers occlusion quality, uses PCF shadows and half-size sky
textures; the light, grade, sky and camera are the same, so it is the same picture, cheaper.
