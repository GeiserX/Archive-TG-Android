#!/usr/bin/env bash
# Fail unless an APK verifies and is signed by exactly the expected certificate.
#   scripts/check-apk-signer.sh <apk> <expected-cert-sha256-hex>
#
# The fingerprint is the release certificate's SHA-256, hex, any case, colons
# allowed. An APK signed by a different key installs fine as a new app but can
# never update ours, so CI and the release refuse it before it ships.
#
# apksigner's wording changes between build-tools versions: older ones print
# "Signer #1 certificate SHA-256 digest: <hex>", build-tools 37 prints one line
# per scheme, "V2 Signer: certificate SHA-256 digest: <hex>". Both forms are
# read, and the signer count is the number of distinct certificates across
# them, so one key signing with v2 and v3 counts once and two keys count twice.
#
# Test hook: with APKSIGNER_OUTPUT set to a file, that file stands in for
# apksigner's output (scripts/test-release-gates.sh uses it).
set -euo pipefail
apk=${1:?usage: $0 <apk> <expected-sha256>}
want=$(tr 'A-F' 'a-f' <<<"${2:?usage: $0 <apk> <expected-sha256>}" | tr -d ':')

if [ -n "${APKSIGNER_OUTPUT:-}" ]; then
  out=$(cat "$APKSIGNER_OUTPUT")
else
  sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:?ANDROID_HOME is not set}}
  apksigner=$(printf '%s\n' "$sdk"/build-tools/*/apksigner | sort -V | tail -1)
  [ -x "$apksigner" ] || { echo "::error::no apksigner under $sdk/build-tools" >&2; exit 1; }
  # apksigner exits non-zero when the APK does not verify; set -e stops here.
  out=$("$apksigner" verify --print-certs --verbose "$apk")
fi

# Signer lines only: a source stamp or a rotation lineage also prints
# certificate digests, and they are not the key that signs the app.
mapfile -t got < <(grep -E '^(Signer #[0-9]+|V[0-9.]+ Signer( #[0-9]+)?)( \([^)]*\))?:? certificate SHA-256 digest: ' <<<"$out" \
  | sed -E 's/.*certificate SHA-256 digest: //' | tr 'A-F' 'a-f' | sort -u)
if [ "${#got[@]}" -ne 1 ]; then
  echo "::error::$apk has ${#got[@]} signer certificates, expected exactly 1" >&2
  exit 1
fi
if [ "${got[0]}" != "$want" ]; then
  echo "::error::$apk is signed by ${got[0]}, expected $want" >&2
  exit 1
fi
echo "$apk is signed by the release certificate ($want)"
