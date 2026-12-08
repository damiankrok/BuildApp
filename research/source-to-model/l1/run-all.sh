#!/bin/bash
# Stage L1: every house through the phone's path, offline. Usage: [DESCRIBE=ON] [JOBS=n] run-all.sh <label> [house...]
SP=${SP:?set SP to the scratch folder holding the byte caches named in houses.tsv}
HERE=$(cd "$(dirname "$0")" && pwd)
WT=$(cd "$HERE/../../.." && pwd)
LABEL=$1; shift
JOBS=${JOBS:-1}
unset ANTHROPIC_API_KEY BUILDPLAN_ANTHROPIC_API_KEY
cd "$WT"
one() {
  H=$1; URL=$2; CACHE=$3
  OUT=$SP/stageL1/$LABEL/$H
  mkdir -p "$OUT"
  ( time npx vite-node research/source-to-model/l1/local-run.ts -- --url "$URL" --cache "$SP/$CACHE" --out "$OUT" --house "$H" --describe "${DESCRIBE:-OFF}" ) > "$OUT/run.log" 2>&1
  head -c 300 "$OUT/run.log" | head -1
}
while IFS=$'\t' read -r H URL CACHE; do
  if [ $# -gt 0 ] && ! printf '%s\n' "$@" | grep -qx "$H"; then continue; fi
  while [ "$(jobs -r | wc -l)" -ge "$JOBS" ]; do sleep 2; done
  one "$H" "$URL" "$CACHE" &
done < "$HERE/houses.tsv"
wait
