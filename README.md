# dziadek_itv

A homegrown replacement for the stock DTV app on an Android TV box, with IPTV channels added alongside the DVB channels. Targets Android 9 (armeabi-v7a).

## Layout

- `app/` - two build flavours: `full`, the replacement app (`com.superdtv`), and `iptv`, a side-by-side app (below).
- `scripts/` - fetch the vendor files and the signing key.
- `app/src/main/assets/channels.example.json` - committed example channel list with placeholder URLs.
- `app/src/main/assets/channels.json` - your real channel list. Git-ignored, never committed.
- `app/src/vendor/` - vendor classes and native library copied by `scripts/fetch-vendor.sh`. Git-ignored.
- `decompiled/` - local-only analysis output of the original vendor APK (jadx and apktool). Git-ignored.

## Audio decoding and licence

IPTV audio that the box cannot decode itself (such as MPEG-1 Layer II) is decoded by FFmpeg, through [Jellyfin's build of the Media3 FFmpeg decoder](https://github.com/jellyfin/jellyfin-androidx-media) (`org.jellyfin.media3:media3-ffmpeg-decoder`). It is licensed under the GNU GPL version 3, see [`LICENSES/GPL-3.0.txt`](LICENSES/GPL-3.0.txt), so any APK built here contains GPL code and may only be distributed under its terms. The `full` APK also contains proprietary vendor code and must not be distributed at all. Polish audio is preferred where a stream has several languages.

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
- `epgStreamId` - optional, `iptv` only. The provider stream id whose programme guide to show instead of this stream's own, for a stream without one. It affects only the guide.
- `hidden` - optional, `dvb` only. With `true` the scanned service of that name is not listed, cannot be reached by number or channel up/down, and is not added as an unlisted service. Its number stays taken. If the remembered last channel is hidden or removed, the first channel is shown.

### Changing the list on the box without rebuilding

A `channels.json` in the app's own files directory (`/data/data/com.superdtv/files/`) takes precedence over the one built into the APK. If it is missing, unreadable, invalid or has no usable entry, the built-in one is used and `adb logcat -s SuperDtv` says why.

```sh
scripts/push-channels.sh [file]   # default: app/src/main/assets/channels.json; SERIAL=host:port
```

The script checks the file, copies it to the box (rooted ADB) with the app's owner and SELinux context, and restarts only this app.

## Building

Needs JDK 17, an Android SDK (platform 35, `sdk.dir` in `local.properties` or `ANDROID_HOME`), `decompiled/jadx` (above) and the original APK.

```sh
scripts/fetch-vendor.sh /path/to/com_superdtv.apk   # default: ../tv-dtv/original/com_superdtv.apk
scripts/fetch-testkey.sh                            # keystore in ~/.local/share/aosp-testkey
./gradlew testFullDebugUnitTest assembleFullRelease
```

The APK is `app/build/outputs/apk/full/release/app-full-release.apk`. It is signed with the public AOSP platform test key, which the box's firmware uses, so anyone can sign an update for it: do not expose the box's ADB to untrusted networks. The APK contains vendor code and your channel list, so do not publish it.

The warning about `minSdkVersion` exceeding `targetSdkVersion` is intentional (see `app/build.gradle`).

Once a non-persistent build is installed under `/system`, later builds can go on top with `adb install -r`, and `adb uninstall com.superdtv` returns to the `/system` copy. Keep `versionCode` equal to the `/system` copy's: Android 9 deletes the app's data, and so the channel scan, when it removes an update with a higher one.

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
| OK, Enter | Open the channel list |
| Info | Show the info bar |
| Guide (the EPG button, key code 172) | Open the programme guide |
| Left/right | Volume |
| Recall | Previous channel |
| Back | Dismiss the info bar or label; does not leave television |

In the channel list, up/down move (wrapping round, repeating while held), channel up/down move a page, left/right switch the sound track of the channel that is playing (remembered for each channel; Polish unless chosen otherwise), OK tunes and Back closes. It closes by itself after 15 s without a key. While a number is being typed, OK confirms the number instead.

### Programme information

The info bar appears at the bottom on a channel change and on Info: programme on air, its times, time left, a progress bar and what follows. It hides after 8 s. The guide lists the channels with what is on and next, and the selected channel's schedule; up/down and channel up/down move, OK tunes, Back or Guide closes, and it closes by itself after a minute. It updates while open. Without data both say "Brak informacji o programie".

- IPTV: asked from the provider's Xtream API, worked out from a stream address of the form `http://host/live/user/pass/id.ts`; other addresses have no guide. Times are read from the listing's clock text in the server's zone, because its epoch timestamps have been seen an hour out. Addresses are never logged.
- Antenna: the box receives the guide only for the multiplex it is tuned to and forgets it when the app restarts. In the full app, while an IPTV channel plays, the idle tuner is tuned to each multiplex in turn for 15 s (nothing is shown or played), and again every 20 minutes. While an antenna channel plays only its own multiplex is updated. What was received is kept in `files/dvb_guide.json`. The scan database is not written.

Unrecognised remote keys are logged under `SuperDtv` as `unhandled key N`.

The last channel is remembered. DVB entries match the scanned service name, ignoring case and spacing; among duplicates, free-to-air and HD win. Each `channels.json` entry keeps its number. Scanned TV services that no entry matches are listed after them, in scan order, each on the lowest number not written in `channels.json` (including skipped and unmatched entries). Radio services are never listed this way. If `channels.json` is missing or empty, every scanned service (TV and radio) is listed from 1. `adb logcat -s SuperDtv` prints the scanned service names to copy into `channels.json`, and any problems.

There is no channel scan, teletext, subtitles menu, recording or settings screen. The scan database and settings left by the vendor app are used and never reset. Rescanning needs the vendor app.

If the native library crashes three times in a row, the app stops loading it until the next reboot and only IPTV works.

## Trying it on the box

The vendor app is `persistent`, and Android refuses `pm install` updates of persistent apps, so the APK has to take the vendor APK's place under `/system/app`. It can be tried first without writing to `/system`, on a rooted box:

1. Back up `/data/data/com.superdtv` (the channel scan and settings, both in `dtv_user_data/`). Keep ADB access working.
2. Copy the APK to `/data/local/tmp`, with mode 644 and SELinux context `u:object_r:system_file:s0`.
3. Mount a tmpfs over `/data/system/package_cache/<n>`. Otherwise the parsed manifest of the trial APK stays on disk and, being newer than the vendor APK, is applied to it after the reboot.
4. `mount --bind` the APK over the vendor APK, then `setprop ctl.restart zygote`.

A reboot or power cycle brings the vendor app back. The APK's own copy of the native libraries is loaded (stored uncompressed, byte-identical to the vendor's).

Do not uninstall the vendor app or clear its data: that deletes the scan.

This trial works on the box it was written for: DVB and IPTV tune and switch both ways. A permanent install in place of the vendor APK also works and survives a reboot. The app opens by itself after boot only if the vendor app's auto-start setting is on. Not yet checked: the remote's own keys, standby and wake, and the no-signal message.
