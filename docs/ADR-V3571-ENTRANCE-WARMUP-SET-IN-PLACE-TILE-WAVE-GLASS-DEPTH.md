# ADR v3.57.1: the entrance waits for the app, elements are set in place, the tiles' wave, glass that does not flicker

Status: accepted. These answer the OWNER's three points on APK 1374 (2026-12-02), the first seen on a phone:
- "stutter na początku, brakuje płynności — apka się dobrze nie odpali i już się animuje";
- "w budowie domu jest za mało ruchu i magii: pojawianie się, ruch, dostawianie elementów, a dachówka po położeniu powinna zrobić falę jak na stadionie, tylko organiczną";
- "przy ruszaniu modelu migają szyby, przy oknach dachowych też miga szyba w niektórych momentach".

## The entrance waits for the app

- **Cause.** The entrance began the moment the model was uploaded, timed by the wall clock, while the app was still composing its first screens and the GPU was compiling shaders on first use. Late frames were jumps in the animation.
- **Warm-up.** The camera waits at the start of its flight and every object is drawn as a speck (scale 0.0005: drawn, so every buffer is uploaded and every shader compiled; not seen). The entrance begins once 10 frames have been drawn and the last came within 34 ms, or after 2.5 s at the latest (`Entrance.warmedUp`).
- **Frame clock.** The entrance, its camera flight, every lift and the tiles' wave are timed by the sum of frame times, each at most 50 ms, never by the wall clock. A late frame is a pause, not a jump.
- A touch while it waits: the house simply stands, from home.

## Elements are set in place

- **Schedule.** Each stage takes a lead (120 ms), the spread of its elements (60 ms apart, at most 1.1 s) and a tail (420 ms). A build longer than 7 s shrinks every spread alike (`Entrance.schedule`).
- **Order.** Within a stage: storey by storey from the ground up, and round the house by the bearing of each element from the house's middle.
- **Motion** (`ObjectLift`), by what the object is made of:
  - what lies (slab, terrace, balcony) rises out of the ground and settles past its height and back;
  - what stands (wall, stair, chimney) is brought in from 1.6 m outside and 1.1 m above, set down, rebounds 9 % once and squashes 5 % as it lands;
  - a roof comes down from 2.6 m the same way;
  - joinery pops into its opening past its size and back.
- **Appearing.** Each element grows to its size in the first fifth of its way and is lit from within (a warm emissive over its own) that fades as it settles. An element waiting its turn is a speck.
- The same lifts answer a stage of the time machine and a layer switched back on, closer together (22 ms apart, within 320 ms).

## The tiles' wave

Once a roof has landed (its DROP lift ends), a wave runs through its covering along the roof's longer side in plan, 1.9 s: a band 2.6 m long in which the tiles lift up to 16 cm off the roof and lie down again, arriving up to 0.7 m early or late from place to place (`TileWave`).

It is a vertex displacement along the normal in `technical.mat` (`wave`: direction, the front's position, height). No geometry is uploaded, no tile is an object, and a zero `wave` is the material exactly as before. Only looks that lay tiles show it.

## Glass that does not flicker

Two causes, both removed:

1. **A changing blend order.** Two panes one behind the other were blended in the order of their boxes' centres, and that order changed as the model turned. Glass now writes depth (`MaterialInstance.setDepthWrite`, per instance): the pane nearest the eye hides the panes behind it in either order. Never in the see-through look (X-ray), never for a marker; markers (room zones, placeholders) are drawn before every pane (priority 3), a railing's glass after (5).
2. **The sun's spot on mirror glass.** The as-built look's panes were as smooth as a mirror (roughness 0.04, reflectance 0.9) with no sky to reflect: only the sun's own spot, which flashed white when the eye crossed it — more often since v3.56.0, which made that look the start look, moves the sun and opens rooflights by themselves. A pane's surface is now soft enough that the sun is a broad sheen (roughness at least 0.42, reflectance at most 0.35), and the reflection a pane does show — the sky, stronger at a glancing angle — is painted from the look's own backdrop colour (`sheen` in `translucent.mat`).

Consequence, named: a pane no longer shows another pane through itself; what is behind a window is the opaque interior.

## Held

- JVM tests green, with the entrance's waiting and schedule, the landing and squash, the tiles' wave and the glass order as unit tests.
- Materials compiled with matc of the app's Filament version.
- **Not seen on a device.** These are changes to how the phone draws; the OWNER's test of APK 1375 is the check.
