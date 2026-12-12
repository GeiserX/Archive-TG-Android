#!/usr/bin/env bash
# One attempt of the instrumented (UI) tests on the running emulator.
#   scripts/run-ui-tests.sh <attempt-number>
#
# ci.yml calls it from android-emulator-runner's `script`, after the emulator
# booted. Everything the gate needs lands in build/ui-attempt-<n>/:
#   started    written first, so a missing file means the emulator never booted
#   gradle.log the Gradle output, searched for infrastructure stalls
#   exit-code  Gradle's exit status
#   results/   the JUnit XML from connectedDebugAndroidTest
# scripts/ui-test-gate.sh reads that folder to tell a stall from a real failure.
set -uo pipefail
attempt=${1:?usage: $0 <attempt-number>}
cd "$(dirname "$0")/.." || exit 1
out="build/ui-attempt-$attempt"
rm -rf "$out" app/build/outputs/androidTest-results/connected
mkdir -p "$out"
: > "$out/started"

./gradlew connectedDebugAndroidTest 2>&1 | tee "$out/gradle.log"
status=${PIPESTATUS[0]}
if [ -d app/build/outputs/androidTest-results/connected ]; then
  # A partial copy could leave the gate fewer reports than ran, so a failed
  # copy fails the attempt instead of hiding behind Gradle's 0.
  if ! cp -R app/build/outputs/androidTest-results/connected "$out/results"; then
    echo "run-ui-tests: copying the test results failed" | tee -a "$out/gradle.log" >&2
    [ "$status" -eq 0 ] && status=1
  fi
fi
echo "$status" > "$out/exit-code"
exit "$status"
