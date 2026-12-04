# Brand mark (the OWNER's logo as vector layers)

The OWNER's logo is rebuilt here as named vector layers, so every element (roof, walls, chimney, gable glass,
trees, wood, bar, warm light) can be animated on its own without losing quality at any size.

- `design.py`: the one source. Geometry was measured on the OWNER's 1254 px picture; it writes
  `buildplan-mark.svg` (to open in any vector editor and compare side by side with the picture) and
  `layers.json`.
- `trace_trees.py`: traces the tree line in the two panes of the OWNER's picture into polygons
  (`trees.json`, numbers only). Needs the picture as `orig.png` beside it. The picture is not in the repository.
- `emit_kotlin.py`: writes `app/src/main/java/com/buildplan/preview/ui/brand/BrandMarkArt.kt` from
  `layers.json`. The app draws it with `BrandMark.kt`, and the loading mark moves it with `HouseLoaderMotion.kt`.
- `render.mjs`: renders an SVG to PNG with the pre-installed Chromium, for checking.

Regenerate after a change to the design:

```bash
python3 design.py buildplan-mark.svg
python3 emit_kotlin.py ../../app/src/main/java/com/buildplan/preview/ui/brand/BrandMarkArt.kt
rm layers.json
```

The launcher icon is still the OWNER's own bitmap (`mipmap-*/ic_launcher_art.png`). It is unaltered.
