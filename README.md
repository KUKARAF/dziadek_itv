# dziadek_itv

A homegrown replacement for the stock DTV app on an Android TV box, with IPTV channels added alongside the DVB channels. Targets Android 9 (armeabi-v7a).

## Layout

- `app/` - the replacement app (Android project, source to be added).
- `app/src/main/assets/channels.example.json` - committed example channel list with placeholder URLs.
- `app/src/main/assets/channels.json` - your real channel list. Git-ignored, never committed.
- `decompiled/` - local-only analysis output of the original vendor APK (jadx and apktool). Git-ignored.
- `.gitignore` - keeps decompiled code, APKs, native libraries, keystores, build output and the private channel list out of the repository.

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

## Status

Project scaffolding only. The Android build is not set up yet.
