#!/usr/bin/env bash
# Copies the vendor classes and native library the app needs into app/src/vendor/
# (gitignored). Nothing produced by this script may be committed.
# Usage: scripts/fetch-vendor.sh [path/to/com_superdtv.apk]
# Needs decompiled/jadx (see README). DECOMPILED overrides its location.
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
apk="${1:-$root/../tv-dtv/original/com_superdtv.apk}"
src="${DECOMPILED:-$root/decompiled}/jadx/sources"
out="$root/app/src/vendor"
so=lib/armeabi-v7a/libcom_superdtv_mw.so
so_sha256=40711c7a7d8fa4caebc6ee36045281a143c2aef5c1089410cb4d260797ca5abd

git -C "$root" check-ignore -q app/src/vendor/probe || { echo "app/src/vendor is not gitignored, refusing" >&2; exit 1; }
[ -f "$apk" ] || { echo "APK not found: $apk" >&2; exit 1; }
[ -d "$src" ] || { echo "decompiled sources not found: $src" >&2; exit 1; }

rm -rf "$out"
for f in com/superdtv/MW.java com/superdtv/mw_data.java com/android/la_author/LA_Native.java \
         com/superdtv/smart/{Oscam,Biss,PowerVU,Tandberg}DataInfo.java; do
    install -D -m 644 "$src/$f" "$out/java/$f"
done

# The native library registers methods on these classes. The vendor versions are whole
# screens, so keep only their native declarations.
for name in Oscam Biss PowerVU Tandberg; do
    file="com/superdtv/smart/${name}Activity.java"
    natives="$(grep -E '^ +public static native .*;$' "$src/$file")"
    printf 'package com.superdtv.smart;\n\n/** Generated stub: natives only, not an Activity. */\npublic class %sActivity {\n%s\n}\n' \
        "$name" "$natives" > "$out/java/$file"
done

mkdir -p "$out/jniLibs/armeabi-v7a"
unzip -p "$apk" "$so" > "$out/jniLibs/armeabi-v7a/libcom_superdtv_mw.so"
echo "$so_sha256  $out/jniLibs/armeabi-v7a/libcom_superdtv_mw.so" | sha256sum -c --quiet \
    || { echo "native library differs from the one this app was built for" >&2; exit 1; }
echo "vendor files written to $out"
