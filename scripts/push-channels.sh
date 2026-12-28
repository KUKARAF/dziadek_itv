#!/usr/bin/env bash
# Copy a channels.json to the box, where it overrides the one built into the app, and restart
# the app. Needs rooted ADB. The file holds private addresses: nothing from it is printed.
set -euo pipefail

SERIAL=${SERIAL:-192.168.1.89:5555}
FILE=${1:-$(dirname "$0")/../app/src/main/assets/channels.json}
PKG=com.superdtv
DATA=/data/data/$PKG
DEST=$DATA/files/channels.json

die() { echo "ERROR: $*" >&2; exit 1; }
sh_() { adb -s "$SERIAL" shell "$@" </dev/null; }

[ -f "$FILE" ] || die "no such file: $FILE"
python3 -I - "$FILE" <<'PY' || die "$FILE is not a valid channel list; nothing was changed"
import json, sys

def bad(text):
    print(text, file=sys.stderr)
    sys.exit(1)

try:
    with open(sys.argv[1], "rb") as f:
        data = f.read()
    if len(data) > 1 << 20:
        bad("larger than 1 MiB")
    entries = json.loads(data.decode("utf-8"))["channels"]
    assert isinstance(entries, list)
except (OSError, ValueError, KeyError, TypeError, AssertionError, RecursionError) as e:
    bad("cannot read it as {\"channels\": [...]}: " + type(e).__name__)
if not entries:
    bad("no channels")
seen = set()
for i, e in enumerate(entries):
    if not isinstance(e, dict):
        bad(f"entry {i}: not an object")
    number, kind = e.get("number"), e.get("type")
    if type(number) is not int or not 1 <= number <= 9999:
        bad(f"entry {i}: number must be 1-9999")
    if number in seen:
        bad(f"entry {i}: duplicate number {number}")
    seen.add(number)
    if kind not in ("dvb", "iptv"):
        bad(f"entry {i}: type must be dvb or iptv")
    key = "match" if kind == "dvb" else "url"
    if not isinstance(e.get(key), str) or not e[key].strip():
        bad(f"entry {i}: missing {key}")
print(f"{len(entries)} channels")
PY

adb connect "$SERIAL" >/dev/null
[ "$(sh_ id -u | tr -d '\r')" = 0 ] || die "adb shell is not root"
sh_ "[ -d $DATA ]" || die "$PKG is not installed"
# Label like the app's data directory (toybox stat has no %C).
CONTEXT=$(sh_ "ls -dZ $DATA" | cut -d' ' -f1)
case $CONTEXT in u:object_r:*) ;; *) die "cannot read the SELinux context of $DATA" ;; esac
sh_ "set -e
    mkdir -p $DATA/files
    chown \$(stat -c %u:%g $DATA) $DATA/files
    chmod 771 $DATA/files
    chcon $CONTEXT $DATA/files"
adb -s "$SERIAL" push "$FILE" "$DEST.new" >/dev/null
sh_ "set -e
    chown \$(stat -c %u:%g $DATA) $DEST.new
    chmod 600 $DEST.new
    chcon $CONTEXT $DEST.new
    mv -f $DEST.new $DEST"

# Leave the app first: stopping it while visible would count against its crash guard.
sh_ "input keyevent KEYCODE_HOME; sleep 2; am force-stop $PKG; am start -n $PKG/.DtvMainActivity" >/dev/null
echo "pushed to $DEST and restarted $PKG"
