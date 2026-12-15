#!/bin/bash
# Stage A2: fill each listed house's byte cache through the analyzer's own acquisition (host allowlist, redirects,
# size limits as in production), once, online. Bytes stay in $SP/holdout/cache/<name>, never in the repository.
#
#   SP=<scratch> acquire.sh <houses.tsv> [house...]
SP=${SP:?set SP to the scratch folder}
HERE=$(cd "$(dirname "$0")" && pwd)
WT=$(cd "$HERE/../../.." && pwd)
LIST=$1; shift
cd "$WT"
while IFS=$'\t' read -r H URL _; do
  case "$H" in ''|'#'*) continue ;; esac
  if [ $# -gt 0 ] && ! printf '%s\n' "$@" | grep -qx "$H"; then continue; fi
  OUT=$SP/holdout/acquire/$H; mkdir -p "$OUT"
  /usr/bin/time -v -o "$OUT/time.log" node node_modules/vite-node/vite-node.mjs packages/source-package/scripts/acquire.ts -- \
    "$URL" --cache "$SP/holdout/cache/$H" --out "$OUT/package.json" > "$OUT/acquire.log" 2>&1
  echo "$H exit=$? $(grep -E '^assets' "$OUT/acquire.log") $(grep 'Elapsed' "$OUT/time.log" | tr -s ' ')"
done < "$LIST"
