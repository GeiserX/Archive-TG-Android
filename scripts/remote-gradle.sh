#!/usr/bin/env bash
# Run Gradle for this app on a build host over ssh, never on the laptop you edit on.
#
#   scripts/remote-gradle.sh testDebugUnitTest
#   scripts/remote-gradle.sh 'assembleDebug lintDebug testDebugUnitTest'
#
# It is a faster pre-check, not a replacement for CI. Never report a green run here as "CI passed".
#
# Where the build runs is never written in this public repository. Set these in the environment or in
# scripts/remote-gradle.env (git-ignored, read if present); the environment wins over the file.
#
#   TGA_BUILD_HOST=user@build-host     # ssh target with rsync, a JDK 17+ and the Android SDK
#   TGA_BUILD_ROOT=/path/on/host       # this checkout is mirrored to $TGA_BUILD_ROOT/src
#   TGA_BUILD_ENV=/path/on/host/env.sh # optional: sourced first (JAVA_HOME, ANDROID_HOME, GRADLE_USER_HOME)
#
# Give every checkout its own TGA_BUILD_ROOT: the sync deletes anything in $TGA_BUILD_ROOT/src that is not
# in this tree. Test results and reports are copied back to app/build/ here.
set -euo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ENV_HOST="${TGA_BUILD_HOST:-}"; ENV_ROOT="${TGA_BUILD_ROOT:-}"; ENV_FILE="${TGA_BUILD_ENV:-}"
if [ -f "$HERE/scripts/remote-gradle.env" ]; then
  # shellcheck source=/dev/null
  . "$HERE/scripts/remote-gradle.env"
fi
HOST="${ENV_HOST:-${TGA_BUILD_HOST:-}}"
ROOT="${ENV_ROOT:-${TGA_BUILD_ROOT:-}}"
BUILD_ENV="${ENV_FILE:-${TGA_BUILD_ENV:-}}"
if [ -z "$HOST" ] || [ -z "$ROOT" ]; then
  echo "remote-gradle.sh: set TGA_BUILD_HOST and TGA_BUILD_ROOT (see this script's header)." >&2
  exit 2
fi
TASKS="${*:-testDebugUnitTest}"

REPORT_DIRS="app/build/test-results app/build/reports app/build/outputs/roborazzi"
ssh "$HOST" "mkdir -p '$ROOT/src' && cd '$ROOT/src' && rm -rf $REPORT_DIRS"
(cd "$HERE" && rm -rf $REPORT_DIRS)
rsync -a --delete \
  --exclude '.git' --exclude '.beads' --exclude 'build/' --exclude '.gradle' --exclude '.kotlin' \
  --exclude 'scripts/remote-gradle.env' --exclude 'local.properties' \
  "$HERE/" "$HOST:$ROOT/src/"

status=0
# shellcheck disable=SC2029
ssh "$HOST" "set -e; ${BUILD_ENV:+source '$BUILD_ENV';} cd '$ROOT/src' && ./gradlew --console=plain $TASKS" || status=$?

mkdir -p "$HERE/app/build"
for dir in $REPORT_DIRS; do
  rsync -a "$HOST:$ROOT/src/$dir/" "$HERE/$dir/" 2>/dev/null || true
done
exit $status
