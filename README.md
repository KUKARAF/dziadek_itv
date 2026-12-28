# dziadek_itv

A homegrown replacement for the stock DTV app on an Android TV box, with IPTV channels added alongside the DVB channels. Targets Android 9 (armeabi-v7a).

## Layout

- `app/` - two build flavours: `full`, the replacement app (`com.superdtv`), and `iptv`, a side-by-side app (below).
- `scripts/` - fetch the vendor files and the signing key.
- `app/src/main/assets/channels.example.json` - committed example channel list with placeholder URLs.
- `app/src/main/assets/channels.json` - your real channel list. Git-ignored, never committed.
- `app/src/vendor/` - vendor classes and native library copied by `scripts/fetch-vendor.sh`. Git-ignored.
- `decompiled/` - local-only analysis output of the original vendor APK (jadx and apktool). Git-ignored.

## Decompiled code is local-only

`decompiled/` contains third-party proprietary code. It must never be committed or pushed to this public repository. It is excluded by `.gitignore`; do not force-add it. Check with `git ls-files decompiled` (should print nothing) before pushing.

To regenerate it locally (requires jadx and apktool on your PATH, and the original APK at a path you choose):

```sh
jadx -d decompiled/jadx /path/to/com_superdtv.apk
apktool d -f -o decompiled/apktool /path/to/com_superdtv.apk
```

Do not modify the original APK; both tools only read it.

## Channel list setup

DVB and IPTV channels share one numbering, chosen in the file. Create your private list from the example:

```sh
cp app/src/main/assets/channels.example.json app/src/main/assets/channels.json
```

Then edit `channels.json`. Schema:

```json
{"channels":[{"number":1,"name":"TVP1","type":"dvb","match":"TVP1"},{"number":2,"name":"Example IPTV","type":"iptv","url":"https://example.com/stream.m3u8"}]}
```

- `number` - channel number, unique across DVB and IPTV entries.
- `name` - display name.
- `type` - `dvb` (uses `match`) or `iptv` (uses `url`).

## Building

Needs JDK 17, an Android SDK (platform 35, `sdk.dir` in `local.properties` or `ANDROID_HOME`), `decompiled/jadx` (above) and the original APK.

```sh
scripts/fetch-vendor.sh /path/to/com_superdtv.apk   # default: ../tv-dtv/original/com_superdtv.apk
scripts/fetch-testkey.sh                            # keystore in ~/.local/share/aosp-testkey
./gradlew testFullDebugUnitTest assembleFullRelease
```

The APK is `app/build/outputs/apk/full/release/app-full-release.apk`. It is signed with the public AOSP platform test key, which the box's firmware uses, so anyone can sign an update for it: do not expose the box's ADB to untrusted networks. The APK contains vendor code and your channel list, so do not publish it.

The warning about `minSdkVersion` exceeding `targetSdkVersion` is intentional (see `app/build.gradle`).

## IPTV-only app

The `iptv` flavour (`pl.dziadek.itv`, "Dziadek TV") is an ordinary Android TV app that sits beside whatever else is installed. It shows only the `iptv` entries of `channels.json`, with their numbers. It has no vendor code or native library, asks only for network permissions, changes no system settings, and is signed with the Android debug key, so it needs none of the vendor files.

```sh
./gradlew testIptvDebugUnitTest assembleIptvRelease
adb install app/build/outputs/apk/iptv/release/app-iptv-release.apk
adb uninstall pl.dziadek.itv   # to remove it
```

Keys are as below, except that Back leaves the app. It plays only while on screen. The APK contains your channel list, so do not publish it.

## Using it (full app)

| Remote key | Action |
| --- | --- |
| Digits | Go to a channel. Acts after 2.5 s, on OK, or once no further digit fits |
| Channel up/down, up/down | Next or previous channel |
| OK, Info | Show the channel name |
| Left/right | Volume |
| Recall | Previous channel |
| Back | Dismiss the label; does not leave television |

The last channel is remembered. DVB entries match the scanned service name, ignoring case and spacing; among duplicates, free-to-air and HD win. Each `channels.json` entry keeps its number. Scanned TV services that no entry matches are listed after them, in scan order, each on the lowest number not written in `channels.json` (including skipped and unmatched entries). Radio services are never listed this way. If `channels.json` is missing or empty, every scanned service (TV and radio) is listed from 1. `adb logcat -s SuperDtv` prints the scanned service names to copy into `channels.json`, and any problems.

There is no channel scan, EPG, teletext, subtitles menu, recording or settings screen. The scan database and settings left by the vendor app are used and never reset. Rescanning needs the vendor app.

If the native library crashes three times in a row, the app stops loading it until the next reboot and only IPTV works.

## First install on the box

Not yet run on hardware. Before installing:

1. Save the original APK and back up `/data/data/com.superdtv` (`dtv_mw*` and `shared_prefs/`). Keep ADB access working.
2. Check where the app is installed (`adb shell pm path com.superdtv`, `adb shell dumpsys package com.superdtv`). The vendor app is `persistent`, and Android refuses `pm install` updates of persistent apps. If so, replace the APK in the system partition, with `lib/arm/libcom_superdtv_mw.so` beside it, since system-partition apps do not get libraries extracted.
3. Do not uninstall the vendor app or clear its data: that deletes the scan.
4. Pull `/system/etc/remote_key_config.xml` if present and try the remote's keys.

Then check: the DVB picture appears (and fills the screen) with sound; switching DVB to IPTV and back; volume and mute; no-signal message; standby and wake; start after reboot.
