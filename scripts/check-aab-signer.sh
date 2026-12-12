#!/usr/bin/env bash
# Fail unless an AAB verifies and is signed by exactly the expected certificate.
#   scripts/check-aab-signer.sh <aab> <expected-cert-sha256-hex>
#
# The AAB goes to Google Play, which accepts it only from the upload key
# registered for the app. apksigner cannot read a bundle, so this uses the
# JDK's jarsigner and keytool: an AAB is signed like a JAR.
#
# Every entry must be signed and unchanged, and there must be exactly one
# signer certificate, with the expected SHA-256 (hex, any case, colons allowed).
set -euo pipefail
aab=${1:?usage: $0 <aab> <expected-sha256>}
want=$(tr 'a-f' 'A-F' <<<"${2:?usage: $0 <aab> <expected-sha256>}" | tr -d ':')
[ -f "$aab" ] || { echo "::error::$aab does not exist" >&2; exit 1; }

bin=${JAVA_HOME:+$JAVA_HOME/bin/}
command -v "${bin}jarsigner" > /dev/null || { echo "::error::no jarsigner (set JAVA_HOME)" >&2; exit 1; }

# -strict turns integrity warnings into a non-zero exit code. The value is a
# bit mask; bit 4 alone means the certificate chain does not lead to a public
# CA, which is true of every Android signing key (they are self-signed). Any
# other bit (unsigned entries, a bad signature, an expired key) fails.
set +e
out=$("${bin}jarsigner" -verify -strict "$aab" 2>&1)
rc=$?
set -e
if [ "$rc" -ne 0 ] && [ "$rc" -ne 4 ]; then
  echo "::error::$aab does not verify (jarsigner exit $rc)" >&2
  echo "$out" >&2
  exit 1
fi
if ! grep -q '^jar verified' <<<"$out" || grep -q 'unsigned' <<<"$out"; then
  echo "::error::$aab is not fully signed" >&2
  echo "$out" >&2
  exit 1
fi

mapfile -t got < <("${bin}keytool" -printcert -jarfile "$aab" | sed -n 's/^[[:space:]]*SHA256: //p' | tr -d ':' | sort -u)
if [ "${#got[@]}" -ne 1 ]; then
  echo "::error::$aab has ${#got[@]} signer certificates, expected exactly 1" >&2
  exit 1
fi
if [ "${got[0]}" != "$want" ]; then
  echo "::error::$aab is signed by ${got[0]}, expected $want" >&2
  exit 1
fi
echo "$aab is signed by the expected certificate ($want)"
