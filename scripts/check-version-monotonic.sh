#!/usr/bin/env bash
# Fail unless a release tag's versionCode is above every earlier release's.
#
#   git ls-remote --tags --refs origin 'refs/tags/v*' | sed 's#.*refs/tags/##' \
#     | scripts/check-version-monotonic.sh v0.4.0
#
# Reads the existing tag names on stdin. Android installs an update only when
# its versionCode is higher than the installed one, and F-Droid and Play both
# refuse a lower code. versionCode is major*10000 + minor*100 + patch
# (check-release-version.sh), so a tag below the newest release would publish
# a build nobody can install over it. Tags that are not vX.Y.Z are ignored;
# the tag being released is ignored too, so a re-run of a failed release works.
set -euo pipefail

semver='^v(0|[1-9][0-9]{0,})\.(0|[1-9][0-9]?)\.(0|[1-9][0-9]?)$'
code() { [[ "$1" =~ $semver ]] && echo $(( BASH_REMATCH[1] * 10000 + BASH_REMATCH[2] * 100 + BASH_REMATCH[3] )); }

tag="${1:-}"
new=$(code "$tag") || { echo "usage: $0 vMAJOR.MINOR.PATCH < existing-tags" >&2; exit 2; }

top=-1 top_tag=""
while IFS= read -r t; do
  t=${t%$'\r'}
  [ "$t" = "$tag" ] && continue
  c=$(code "$t") || continue
  if [ "$c" -gt "$top" ]; then top=$c top_tag=$t; fi
done

if [ "$new" -le "$top" ]; then
  echo "::error::$tag has versionCode $new, not above $top_tag ($top); Android would refuse it as an update" >&2
  exit 1
fi
echo "$tag versionCode $new is above every earlier release${top_tag:+ (newest: $top_tag, $top)}"
