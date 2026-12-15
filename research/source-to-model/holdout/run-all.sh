#!/bin/bash
# Stage A2: houses through the phone's path (l1/local-run.ts), offline from a byte cache, with wall time and peak
# memory from GNU time. Evaluation only; nothing here changes the analyzer.
#
#   SP=<scratch> [JOBS=n] [DESCRIBE=ON] run-all.sh <houses.tsv> <label> [house...]
#
# <houses.tsv>: name <TAB> url <TAB> third column. When the third column is a directory relative to $SP holding a byte
# cache (the l1 list), it is used; otherwise the cache is $SP/holdout/cache/<name> (filled by acquire.sh).
# Output: $SP/holdout/runs/<label>/<name>/{model,scene,trace,facts,audit,result}.json, run.log, time.log.
SP=${SP:?set SP to the scratch folder}
HERE=$(cd "$(dirname "$0")" && pwd)
WT=$(cd "$HERE/../../.." && pwd)
LIST=$1; LABEL=$2; shift 2
JOBS=${JOBS:-1}
unset ANTHROPIC_API_KEY BUILDPLAN_ANTHROPIC_API_KEY
cd "$WT"
one() {
  H=$1; URL=$2; C=$3
  CACHE=$SP/holdout/cache/$H
  if [ -n "$C" ] && [ -d "$SP/$C" ]; then CACHE=$SP/$C; fi
  OUT=$SP/holdout/runs/$LABEL/$H
  mkdir -p "$OUT"
  /usr/bin/time -v -o "$OUT/time.log" node node_modules/vite-node/vite-node.mjs research/source-to-model/l1/local-run.ts -- \
    --url "$URL" --cache "$CACHE" --out "$OUT" --house "$H" --describe "${DESCRIBE:-OFF}" > "$OUT/run.log" 2>&1
  echo "$(tail -1 "$OUT/run.log" | head -c 300) | $(grep -E 'Elapsed|Maximum resident' "$OUT/time.log" | tr -s ' ' | tr '\n' ' ')"
}
while IFS=$'\t' read -r H URL C; do
  case "$H" in ''|'#'*|name) continue ;; esac
  if [ $# -gt 0 ] && ! printf '%s\n' "$@" | grep -qx "$H"; then continue; fi
  while [ "$(jobs -r | wc -l)" -ge "$JOBS" ]; do sleep 2; done
  one "$H" "$URL" "$C" &
done < "$LIST"
wait
