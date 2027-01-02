#!/bin/bash
# Filament for the iPhone, the version the Android app has, into app/Filament. Done once.
set -euo pipefail
here="$(cd "$(dirname "$0")/.." && pwd)"
version=1.75.1
sum=afdfdccfb0870a667c73400d9e81e5ec69c8604d867fc4430b9fbfe72934ade3
to="$here/app/Filament"
[ "$(cat "$to/version" 2>/dev/null)" = "$version" ] && exit 0
mkdir -p "$to"
curl -fsSL --retry 3 -o "$to/ios.tgz" "https://github.com/google/filament/releases/download/v$version/filament-v$version-ios.tgz"
echo "$sum  $to/ios.tgz" | shasum -a 256 -c -
tar xzf "$to/ios.tgz" -C "$to" --strip-components 1
rm "$to/ios.tgz"
echo "$version" > "$to/version"
