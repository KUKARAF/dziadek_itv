#!/usr/bin/env bash
# Fetches the public AOSP platform test key and turns it into a keystore outside the repo.
set -euo pipefail

dir="${AOSP_TESTKEY_DIR:-$HOME/.local/share/aosp-testkey}"
base=https://android.googlesource.com/platform/build/+/refs/heads/main/target/product/security
mkdir -p "$dir"
for f in platform.pk8 platform.x509.pem; do
    [ -s "$dir/$f" ] || curl -fsSL "$base/$f?format=TEXT" | base64 -d > "$dir/$f"
done

fp="$(openssl x509 -in "$dir/platform.x509.pem" -noout -fingerprint -sha256 | cut -d= -f2 | tr -d : | tr A-F a-f)"
case "$fp" in
    c8a2e9bccf59*) ;;
    *) echo "unexpected certificate: $fp" >&2; exit 1 ;;
esac

umask 077
openssl pkcs8 -inform DER -nocrypt -in "$dir/platform.pk8" -out "$dir/platform.key.tmp"
openssl pkcs12 -export -inkey "$dir/platform.key.tmp" -in "$dir/platform.x509.pem" \
    -name platform -passout pass:android -out "$dir/platform.p12"
rm "$dir/platform.key.tmp"
echo "keystore: $dir/platform.p12"
