# ADR v3.57.0: the scenery — the model on its base, trees, and the little people

Status: accepted. This answers the OWNER's "zrób 2" (2026-12-02): the second package of "life" from `stage-reports/artifacts/v3559/AUDYT_I_POMYSLY.md` (C7 the model on its base, C8 the little people).

## What it is

Round the house, in the home looks: a round base of lawn like a model's base on a table, a path of stepping slabs to the entrance, seven trees and five bushes that sway, a resident walking the terrace, a dog running round the house and a cat sitting by the door. The resident is 1.4 m tall and half of it head — the "big head, small body" manner the OWNER asked for.

## Presentation support, not model

- It is derived in the viewer from what the scene already states. It has no object id, answers no pick (a touch on a tree is a touch on nothing), is not in the bundle and is not saved.
- It says nothing about the plot: there is no terrain, no boundary and no real tree.
- It is the same on every load (no randomness: positions come from the golden angle and an integer hash) and for every house (no rule names one). All 130 scenes of the build get a base.
- `presentation/Scenery.kt` is pure arithmetic and plain arrays; `render/SceneryEntities.kt` only uploads and places.

## Where things stand (rules over the scene's own facts)

| Thing | Rule |
|---|---|
| Base | A disc centred on the house's box, at the height of the ground sheet the looks always laid. Its radius is the dog's run plus 4.2 m of lawn; its rim is rounded over into a side of soil 0.55 m deep. The lawn's colour is the look's own ground colour. Where the base is shown, the look's flat ground sheet gives way to it. |
| Path | From the door with a leaf and a handle that stands at a paved terrace, opposite the door's middle, from the paving's outer edge straight out to 0.4 m inside the rim. No such door: no path. |
| Cat | On that paving, 0.9 m beside the door, looking out. |
| Resident | To and fro along the middle of the terrace laid with boards (else the largest other terrace), 0.55 m/s with a toy's hop, turning round in a 2.2 s pause at each end. |
| Dog | Round the ellipse through the corners of the house's box (√2 times its half-sizes) plus 1.2 m, at about 1.7 m/s, facing the way it runs. |
| Trees, bushes | Beyond the dog's run, towards the rim, clear of the path by 1.3 m and of one another by 3 m (bushes 1.6 m); about a third are conifers. Each sways up to 2.2° about its foot with its own period and phase. |

## When it shows

- In a home look that lays a ground (Realistic, Detailed, Storybook, Cozy, Dusk). MODEL, the working look, the studies and the technical looks show the house alone.
- While the whole design is shown: not during a stage of the build (so at the entrance it grows in when the house is finished) and not while one element is isolated.
- With the OWNER's "Żywy dom" switch on. With the system's animations off it stands still.
- It moves by the house's own clock in steps of 1/30 s. While the house moves by itself and no hand is on it, the display is asked for 30 Hz; a finger's turn is always drawn at the full rate.

## Held

- JVM: 574 green, including `SceneryTest` (12): the base under the whole house; plants clear of the house, the run, the path and one another; the resident never leaves the deck; the dog never crosses the house and faces the way it runs; every shape closed and facing outward; every scene of the build gets a base.
- TS packages unchanged (4272 green). No scene's bytes change.

## Not done (named)

- **Not seen on a device.** The check renderer's view of the scenery (the same meshes and placements, dumped by a test) is an approximation of the look, not the app's frame.
- **The inhabitants are rigid toys.** They hop and turn; they have no moving limbs.
- **Open from the audit:** the crew by stage (C9), the car (C10), clouds, seasons and weather (C11–C12), the image effects (C13–C15), and the cost workspace.
