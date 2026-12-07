#!/usr/bin/env bash
# Aligns and signs a release APK.
# Usage: KEYSTORE=<file> KEYSTORE_PASSWORD=<password> [KEY_ALIAS=mateprint] scripts/sign-apk.sh <unsigned.apk> <signed.apk>
# The key password must equal the store password (it does for our PKCS12 keystore). Needs the Android SDK build-tools.
set -euo pipefail

in=${1:?usage: scripts/sign-apk.sh <unsigned.apk> <signed.apk>}
out=${2:?usage: scripts/sign-apk.sh <unsigned.apk> <signed.apk>}
: "${KEYSTORE:?set KEYSTORE to the keystore file}" "${KEYSTORE_PASSWORD:?set KEYSTORE_PASSWORD}"
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:?set ANDROID_HOME}}
tools=$(printf '%s\n' "$sdk"/build-tools/*/ | sort -V | tail -1)

tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
"${tools}zipalign" -p -f 4 "$in" "$tmp/aligned.apk"
KS_PASS=$KEYSTORE_PASSWORD "${tools}apksigner" sign --ks "$KEYSTORE" --ks-key-alias "${KEY_ALIAS:-mateprint}" \
  --ks-pass env:KS_PASS --v4-signing-enabled false --out "$out" "$tmp/aligned.apk"
# verify fails the script if the signature is bad; the grep only shows which key signed.
"${tools}apksigner" verify --print-certs "$out" 2> /dev/null | grep -E 'certificate (DN|SHA-256)'
