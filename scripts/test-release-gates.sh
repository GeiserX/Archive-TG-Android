#!/usr/bin/env bash
# Negative controls for the two release gates, run in CI on every pull request.
#
#   scripts/test-release-gates.sh
#
# check-release-version.sh and release-notes.sh otherwise run only on a real tag,
# where a gate that always passes would go unnoticed. Each case below runs a gate
# on a throwaway input and states whether it must pass or fail.
set -uo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
tmp=$(mktemp -d) && trap 'rm -rf "$tmp"' EXIT
bad=0

expect() { # expect pass|fail "description" command...
  local want=$1 what=$2 got
  shift 2
  if "$@" > /dev/null 2>&1; then got=pass; else got=fail; fi
  if [ "$got" = "$want" ]; then echo "ok   $what: $got"; else echo "FAIL $what: want $want, got $got"; bad=1; fi
}

props() { printf '%b' "$1" > "$tmp/gradle.properties"; echo "$tmp/gradle.properties"; }
version() { "$here/check-release-version.sh" "$1" "$(props "$2")"; }

expect pass "matching name and code" version v0.2.0 'VERSION_NAME=0.2.0\nVERSION_CODE=200\n'
expect pass "boundary v0.1.99" version v0.1.99 'VERSION_NAME=0.1.99\nVERSION_CODE=199\n'
expect fail "wrong VERSION_CODE" version v0.2.0 'VERSION_NAME=0.2.0\nVERSION_CODE=201\n'
expect fail "wrong VERSION_NAME" version v0.2.0 'VERSION_NAME=0.2.1\nVERSION_CODE=200\n'
expect fail "patch above 99" version v0.1.101 'VERSION_NAME=0.1.101\nVERSION_CODE=201\n'
expect fail "minor above 99" version v0.100.0 'VERSION_NAME=0.100.0\nVERSION_CODE=10000\n'
expect fail "second declaration with a blank" version v0.1.0 'VERSION_NAME=0.1.0\nVERSION_CODE=100\nVERSION_NAME 0.2.0\n'
expect fail "second declaration with a colon" version v0.1.0 'VERSION_NAME=0.1.0\nVERSION_CODE=100\nVERSION_NAME:0.2.0\n'
expect fail "line continuation" version v0.1.0 'VERSION_NAME=0.1.0\\\nVERSION_CODE=100\n'
expect fail "leading zero in the tag" version v0.01.0 'VERSION_NAME=0.1.0\nVERSION_CODE=100\n'

# check-apk-signer.sh reads apksigner's output; APKSIGNER_OUTPUT stands in for it.
# Build-tools 37 prints one "V2 Signer:" line per scheme, older ones "Signer #1".
k1=$(printf 'a%.0s' {1..64}) k2=$(printf 'b%.0s' {1..64})
apk() { printf '%b' "$2" > "$tmp/apksigner.txt"; APKSIGNER_OUTPUT="$tmp/apksigner.txt" "$here/check-apk-signer.sh" x.apk "$1"; }
expect pass "APK, build-tools 37 output" apk "$k1" "Verified using v2 scheme (APK Signature Scheme v2): true\nNumber of signers: 1\nV2 Signer: certificate DN: CN=x\nV2 Signer: certificate SHA-256 digest: $k1\n"
expect pass "APK, v2 and v3 lines for one key" apk "$k1" "V2 Signer: certificate SHA-256 digest: $k1\nV3 Signer: certificate SHA-256 digest: $k1\n"
expect pass "APK, older output, pin in upper case with colons" apk "$(sed 's/../&:/g; s/:$//' <<<"$k1" | tr a-f A-F)" "Signer #1 certificate SHA-256 digest: $k1\n"
expect pass "APK, source stamp ignored" apk "$k1" "V2 Signer: certificate SHA-256 digest: $k1\nSource Stamp Signer: certificate SHA-256 digest: $k2\n"
expect fail "APK signed by another key" apk "$k1" "V2 Signer: certificate SHA-256 digest: $k2\n"
expect fail "APK with two signers" apk "$k1" "V2 Signer #1: certificate SHA-256 digest: $k1\nV2 Signer #2: certificate SHA-256 digest: $k2\n"
expect fail "APK with no signer line" apk "$k1" "Verified using v2 scheme (APK Signature Scheme v2): true\n"

# release-notes.sh reads CHANGELOG.md and UPGRADING.md from the repo root above
# its own folder, so each case gets a copy of the script in a scratch tree.
notes() { # notes <tag> <changelog> [upgrading]
  rm -rf "$tmp/repo" && mkdir -p "$tmp/repo/scripts"
  cp "$here/release-notes.sh" "$tmp/repo/scripts/"
  printf '%b' "$2" > "$tmp/repo/CHANGELOG.md"
  [ -n "${3:-}" ] && printf '%b' "$3" > "$tmp/repo/UPGRADING.md"
  "$tmp/repo/scripts/release-notes.sh" "$1"
}
log='# Changelog\n\n## [0.2.0] - 2027-01-01\n\n- Read [API](docs/API.md "API reference").\n\n## [0.1.0] - 2026-12-12\n\n- First.\n'
expect pass "entry present" notes v0.2.0 "$log"
expect fail "no entry for the tag" notes v0.3.0 "$log"
expect fail "empty entry" notes v0.2.0 '# Changelog\n\n## [0.2.0] - 2027-01-01\n\n## [0.1.0] - 2026-12-12\n\n- First.\n'
expect fail "major without an upgrade section" notes v1.0.0 '## [1.0.0] - 2027-02-01\n\n- Big.\n'
expect fail "major with the wrong upgrade section" notes v1.0.0 '## [1.0.0] - 2027-02-01\n\n- Big.\n' '## Upgrading to 2.0\n'
expect pass "major with its upgrade section" notes v1.0.0 '## [1.0.0] - 2027-02-01\n\n- Big.\n' '## Upgrading to 1.0\n'

out=$(notes v0.2.0 "$log" 2>/dev/null)
if grep -Fq '(https://github.com/GeiserX/TG-Archive-Android/blob/v0.2.0/docs/API.md "API reference")' <<<"$out"; then
  echo "ok   a titled relative link points into the tagged tree"
else
  echo "FAIL a titled relative link was not rewritten: $out"; bad=1
fi

[ "$bad" -eq 0 ] && echo "release gate self-test passed" || echo "release gate self-test FAILED"
exit "$bad"
