#!/bin/bash
# Puts the built app on a simulator and takes its picture as it opens: look.sh <BuildPlan.app> <folder>
set -euo pipefail
app="$1"; to="$2"; mkdir -p "$to"
phone="$(xcrun simctl list devices available -j | python3 -c 'import json,sys
all=[d for r,l in json.load(sys.stdin)["devices"].items() if "iOS" in r for d in l if d["name"].startswith("iPhone")]
print(all[-1]["udid"])')"
xcrun simctl boot "$phone" || true
xcrun simctl bootstatus "$phone" -b
xcrun simctl install "$phone" "$app"
xcrun simctl launch --console-pty "$phone" pl.buildplan.app > "$to/app.log" 2>&1 &
for at in 5 15 30 60; do
  sleep $((at - ${last:-0})); last=$at
  xcrun simctl io "$phone" screenshot "$to/$at.png"
done
xcrun simctl spawn "$phone" launchctl list | grep -q buildplan && echo "still running" || { echo "the app is gone"; tail -60 "$to/app.log"; find ~/Library/Logs/DiagnosticReports -name "BuildPlan*" -exec cp {} "$to/" \;; exit 1; }
