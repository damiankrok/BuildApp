#!/usr/bin/env bash
# Run from the repository root with ANDROID_HOME and a JDK on PATH.
set -euo pipefail
src=prototypes/house-glass
sdk="${ANDROID_HOME:?Set ANDROID_HOME}"
bin="$sdk/build-tools/34.0.0"
jar="$sdk/platforms/android-35/android.jar"
out="$(realpath -m "${1:?Output directory outside the repository}")"
mkdir -p "$out"
tmp="$(mktemp -d "$out/build.XXXXXX")"
mkdir -p "$tmp"/{classes,assets,dex,res/mipmap-xxxhdpi}
cp apps/android/app/src/main/res/mipmap-xxxhdpi/ic_launcher_art.png "$tmp/res/mipmap-xxxhdpi/ic_launcher.png"
node "$src/build.cjs" "$tmp/assets/index.html"
node --input-type=module >"$tmp/Stations.java" <<'JS'
import {stations} from './prototypes/house-glass/weather.mjs'
const files=Object.keys(stations).map(code=>JSON.stringify(code+'.TXT')).join(',')
console.log('package com.buildplan.marcowkipreview; final class Stations { static final java.util.List<String> FILES=java.util.Arrays.asList('+files+'); }')
JS
"$bin/aapt" package -f -M "$src/android/AndroidManifest.xml" -I "$jar" -A "$tmp/assets" -S "$tmp/res" -F "$tmp/base.apk"
javac --release 11 -parameters -cp "$jar" -d "$tmp/classes" "$src/android/HouseActivity.java" "$tmp/Stations.java"
"$bin/d8" --lib "$jar" --min-api 30 --output "$tmp/dex" "$tmp"/classes/com/buildplan/marcowkipreview/*.class
(cd "$tmp/dex"; "$bin/aapt" add "$tmp/base.apk" classes.dex)
"$bin/zipalign" -f 4 "$tmp/base.apk" "$tmp/aligned.apk"
# Disposable debug signature for this standalone prototype only.
if [[ ! -e "$out/test.jks" ]]; then
  keytool -genkeypair -keystore "$out/test.jks" -storepass android -keypass android \
    -alias preview -keyalg RSA -keysize 2048 -validity 365 -dname "CN=Marcówki Preview"
fi
apk="$out/Marcowki-prototyp.apk"
"$bin/apksigner" sign --ks "$out/test.jks" --ks-pass pass:android --out "$apk" "$tmp/aligned.apk"
"$bin/apksigner" verify --verbose "$apk"
"$bin/aapt" dump badging "$apk" | grep -E '^package:|^uses-permission:|^launchable-activity:'
sha256sum "$apk"
