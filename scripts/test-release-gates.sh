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

# check-apk-signer.sh against the output of both apksigner formats, through a fake tool.
signer() { # signer <apksigner output> <expected sha256>
  printf '#!/bin/sh\nprintf %%b %q\n' "$1" > "$tmp/apksigner" && chmod +x "$tmp/apksigner"
  APKSIGNER="$tmp/apksigner" "$here/check-apk-signer.sh" app.apk "$2"
}
a=$(printf 'a%.0s' {1..64}); b=$(printf 'b%.0s' {1..64})
expect pass "signer, build-tools 36 format" signer "Signer #1 certificate SHA-256 digest: $a\nSigner #1 certificate SHA-1 digest: 00\n" "$a"
expect pass "signer, build-tools 37 format" signer "Number of signers: 1\nV2 Signer: certificate SHA-256 digest: $a\nV2 Signer: public key SHA-256 digest: $b\n" "$a"
expect pass "signer, same certificate under V2 and V3" signer "V2 Signer: certificate SHA-256 digest: $a\nV3 Signer: certificate SHA-256 digest: $a\n" "$a"
expect fail "signer, wrong certificate" signer "V2 Signer: certificate SHA-256 digest: $b\n" "$a"
expect fail "signer, two certificates" signer "Signer #1 certificate SHA-256 digest: $a\nSigner #2 certificate SHA-256 digest: $b\n" "$a"
expect fail "signer, no certificate line" signer "Verifies\n" "$a"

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
