#!/usr/bin/env bash
# Fail unless an APK verifies and is signed by exactly the expected certificate.
#   scripts/check-apk-signer.sh <apk> <expected-cert-sha256-hex>
#
# The fingerprint is the release certificate's SHA-256, lower-case hex without
# colons. An APK signed by a different key installs fine as a new app but can
# never update ours, so CI and the release refuse it before it ships.
set -euo pipefail
apk=${1:?usage: $0 <apk> <expected-sha256>}
want=$(tr 'A-F' 'a-f' <<<"${2:?usage: $0 <apk> <expected-sha256>}" | tr -d ':')

sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:?ANDROID_HOME is not set}}
apksigner=$(printf '%s\n' "$sdk"/build-tools/*/apksigner | sort -V | tail -1)
[ -x "$apksigner" ] || { echo "::error::no apksigner under $sdk/build-tools" >&2; exit 1; }

out=$("$apksigner" verify --print-certs --verbose "$apk")
mapfile -t got < <(sed -n 's/^Signer #[0-9]* certificate SHA-256 digest: //p' <<<"$out")
if [ "${#got[@]}" -ne 1 ]; then
  echo "::error::$apk has ${#got[@]} signer certificates, expected exactly 1" >&2
  exit 1
fi
if [ "${got[0]}" != "$want" ]; then
  echo "::error::$apk is signed by ${got[0]}, expected $want" >&2
  exit 1
fi
echo "$apk is signed by the release certificate ($want)"
