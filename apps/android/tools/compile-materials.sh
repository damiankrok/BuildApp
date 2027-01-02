#!/usr/bin/env bash
# Compile the Filament material sources in app/src/main/materials into the
# .filamat packages the app loads from its assets.
#
# The compiled packages are committed, so an ordinary `./gradlew assembleDebug`
# needs no Filament toolchain and no network. Rerun this only when a .mat
# source changes, with matc from the SAME Filament version as the
# `filament` entry in gradle/libs.versions.toml — a mismatch is rejected by the
# runtime with "the material was built for a different version".
#
# Usage:
#   FILAMENT_TOOLS_DIR=/path/to/filament ./tools/compile-materials.sh
#   ./tools/compile-materials.sh              # uses matc from PATH
set -euo pipefail

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
src="$here/../app/src/main/materials"
out="${MATERIALS_OUT:-$here/../app/src/main/assets/materials}"

if [[ -n "${FILAMENT_TOOLS_DIR:-}" ]]; then
  matc="$FILAMENT_TOOLS_DIR/bin/matc"
else
  matc="$(command -v matc || true)"
fi

if [[ -z "$matc" || ! -x "$matc" ]]; then
  echo "matc not found. Download the Filament release matching gradle/libs.versions.toml" >&2
  echo "from https://github.com/google/filament/releases and set FILAMENT_TOOLS_DIR." >&2
  exit 1
fi

mkdir -p "$out"
for mat in "$src"/*.mat; do
  name="$(basename "$mat" .mat)"
  [[ "$name" == snow || "$name" == soil || "$name" == blades ]] && continue
  "$matc" --api "${MATERIALS_API:-opengl}" --platform mobile --feature-level 1 --optimize-size -TNAME="$name" -TREQUIRES="tangents" -o "$out/$name.filamat" "$mat"
  printf '%-14s %8s bytes\n' "$name.filamat" "$(stat -c%s "$out/$name.filamat")"
done
# v3.58.0: the opaque surface once more, for meshes made of pieces (tiles, boards, slabs) — the same source with the
# per-piece vertex attributes required and the per-piece motion compiled in.
"$matc" --api "${MATERIALS_API:-opengl}" --platform mobile --feature-level 1 --optimize-size -TNAME=pieces -TREQUIRES="tangents, uv0, uv1, custom0" -DPIECES -o "$out/pieces.filamat" "$src/technical.mat"
printf '%-14s %8s bytes\n' "pieces.filamat" "$(stat -c%s "$out/pieces.filamat")"
# Plot fittings share one placement clock. Only these batches carry the anchor offset and delay.
"$matc" --api "${MATERIALS_API:-opengl}" --platform mobile --feature-level 1 --optimize-size -TNAME=garden -TREQUIRES="tangents, custom0" -DGARDEN -o "$out/garden.filamat" "$src/technical.mat"
printf '%-14s %8s bytes\n' "garden.filamat" "$(stat -c%s "$out/garden.filamat")"
# The ground (1418): bare earth, and once more as the lawn; the grass near the eye, drawn many times from one bunch, the uncut grass in its place, and the lawn that stands (1433).
for kind in "soil tangents,color soil" "lawn tangents soil -DLAWN" "blades tangents,uv0 blades" "fringe tangents,uv0,custom0 blades -DFRINGE" "meadow tangents,uv0,custom0 blades -DMEADOW"; do
  read -r name needs from define <<< "$kind"
  "$matc" --api "${MATERIALS_API:-opengl}" --platform mobile --feature-level 1 --optimize-size -TNAME="$name" -TREQUIRES="$needs" -TINSTANCED="instanced : $([[ "$name" == blades || "$name" == meadow ]] && echo true || echo false),"\
    -TEXTRA="$([[ "$name" == meadow ]] && echo "{ type : sampler2d, name : mown, stages : [ vertex ] }," || echo "{ type : float, name : spare },")" $define -o "$out/$name.filamat" "$src/$from.mat"
  printf '%-14s %8s bytes\n' "$name.filamat" "$(stat -c%s "$out/$name.filamat")"
done
# The house being built, once more as the single blocks its walls are laid of (1424): `masonry` with a block's own data per vertex.
"$matc" --api "${MATERIALS_API:-opengl}" --platform mobile --feature-level 1 --optimize-size -TNAME=bricks -TREQUIRES="tangents, custom0" -DBRICKS -o "$out/bricks.filamat" "$src/masonry.mat"
printf '%-14s %8s bytes\n' "bricks.filamat" "$(stat -c%s "$out/bricks.filamat")"
# Snow (1416): one source, opaque, and once more with places left out for the time it lies in patches.
for kind in "snow opaque" "snowpatches masked -DPATCHES"; do
  read -r name blending define <<< "$kind"
  "$matc" --api "${MATERIALS_API:-opengl}" --platform mobile --feature-level 1 --optimize-size -TNAME="$name" -TBLENDING="$blending" $define -o "$out/$name.filamat" "$src/snow.mat"
  printf '%-14s %8s bytes\n' "$name.filamat" "$(stat -c%s "$out/$name.filamat")"
done
