#!/bin/bash
# The app's materials for Metal, from the Android app's sources. FILAMENT_TOOLS_DIR: the unpacked Filament 1.75.1 (bin/matc).
set -euo pipefail
here="$(cd "$(dirname "$0")/.." && pwd)"
MATERIALS_API=metal MATERIALS_OUT="$here/app/materials" bash "$here/../android/tools/compile-materials.sh"
