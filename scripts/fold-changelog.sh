#!/usr/bin/env bash
# Move every changelog.d fragment into CHANGELOG.md as one release entry.
#
#   scripts/fold-changelog.sh 0.1.0 2026-12-20
#
# The release pull request runs this once, after the last feature has landed.
# It renames "## Unreleased" to "## [X.Y.Z] - YYYY-MM-DD", puts every fragment's
# bullets under it (sorted by file name, so the result does not depend on the
# order the files were created in), and deletes the fragments. A fresh empty
# "## Unreleased" goes back on top for the next release.
#
# It refuses to run when the version is already in CHANGELOG.md, when there is
# no "## Unreleased" heading, or when a fragment holds a "#" line, which would
# end the entry early in scripts/release-notes.sh.
set -euo pipefail
version=${1:?usage: $0 X.Y.Z YYYY-MM-DD}
date=${2:?usage: $0 X.Y.Z YYYY-MM-DD}
root=${FOLD_ROOT:-$(cd "$(dirname "$0")/.." && pwd)}
log="$root/CHANGELOG.md"
dir="$root/changelog.d"

[[ "$version" =~ ^(0|[1-9][0-9]*)\.(0|[1-9][0-9]?)\.(0|[1-9][0-9]?)$ ]] || { echo "fold-changelog: $version is not X.Y.Z" >&2; exit 2; }
[[ "$date" =~ ^[0-9]{4}-[0-9]{2}-[0-9]{2}$ ]] || { echo "fold-changelog: $date is not YYYY-MM-DD" >&2; exit 2; }
grep -Fq "## [$version]" "$log" && { echo "fold-changelog: CHANGELOG.md already has $version" >&2; exit 1; }
[ "$(grep -cx '## Unreleased' "$log")" = 1 ] || { echo "fold-changelog: CHANGELOG.md needs exactly one '## Unreleased' line" >&2; exit 1; }

shopt -s nullglob
frags=()
for f in "$dir"/*.md; do
  [ "$(basename "$f")" = README.md ] || frags+=("$f")
done
[ "${#frags[@]}" -gt 0 ] || { echo "fold-changelog: changelog.d has no fragments" >&2; exit 1; }

body=""
for f in "${frags[@]}"; do
  if grep -q '^#' "$f"; then
    echo "fold-changelog: $(basename "$f") has a '#' line; fragments hold bullets only" >&2
    exit 1
  fi
  # Drop blank lines so each fragment's bullets sit together.
  body+=$(sed '/^[[:space:]]*$/d' "$f")$'\n'
done
[ -n "$(tr -d '[:space:]' <<<"$body")" ] || { echo "fold-changelog: the fragments are empty" >&2; exit 1; }

tmp=$(mktemp)
# Passed through the environment: awk -v would expand backslashes in a bullet.
HEAD="## [$version] - $date" BODY="$body" awk '
  $0 == "## Unreleased" { print; print ""; print ENVIRON["HEAD"]; print ""; printf "%s", ENVIRON["BODY"]; next }
  # Keep anything already written under Unreleased after the new bullets.
  { print }
' "$log" > "$tmp"
mv "$tmp" "$log"
rm -f "${frags[@]}"
echo "fold-changelog: ${#frags[@]} fragment(s) moved into CHANGELOG.md under $version"
