#!/usr/bin/env bash
# Fails unless the JUnit XML under a results directory holds at least MIN tests, none failed or errored.
# A green Gradle run with an empty test list is not evidence; this gate is.
#
#   scripts/gate-test-count.sh <results-dir> <min-tests>
#   scripts/gate-test-count.sh --self-test
set -euo pipefail

gate() {
  local dir="$1" min="$2" tests=0 failures=0 errors=0 skipped=0
  shopt -s nullglob
  local files=("$dir"/*.xml)
  if [ ${#files[@]} -eq 0 ]; then echo "gate: no JUnit XML in $dir"; return 1; fi
  for f in "${files[@]}"; do
    local line
    line=$(grep -m1 -o '<testsuite [^>]*>' "$f") || continue
    t=$(sed -n 's/.* tests="\([0-9]*\)".*/\1/p' <<<"$line"); tests=$((tests + ${t:-0}))
    x=$(sed -n 's/.* failures="\([0-9]*\)".*/\1/p' <<<"$line"); failures=$((failures + ${x:-0}))
    x=$(sed -n 's/.* errors="\([0-9]*\)".*/\1/p' <<<"$line"); errors=$((errors + ${x:-0}))
    x=$(sed -n 's/.* skipped="\([0-9]*\)".*/\1/p' <<<"$line"); skipped=$((skipped + ${x:-0}))
  done
  echo "gate: $tests tests, $failures failed, $errors errors, $skipped skipped (floor $min)"
  [ "$failures" -eq 0 ] && [ "$errors" -eq 0 ] || { echo "gate: failing tests"; return 1; }
  [ "$tests" -ge "$min" ] || { echo "gate: fewer tests than the floor"; return 1; }
}

if [ "${1:-}" = "--self-test" ]; then
  tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
  printf '<testsuite name="a" tests="3" skipped="0" failures="0" errors="0">\n</testsuite>\n' > "$tmp/a.xml"
  gate "$tmp" 3 >/dev/null || { echo "self-test: a passing suite failed"; exit 1; }
  if gate "$tmp" 4 >/dev/null; then echo "self-test: a short suite passed"; exit 1; fi
  printf '<testsuite name="b" tests="1" skipped="0" failures="1" errors="0">\n</testsuite>\n' > "$tmp/b.xml"
  if gate "$tmp" 1 >/dev/null; then echo "self-test: a failure passed"; exit 1; fi
  rm "$tmp"/*.xml
  if gate "$tmp" 0 >/dev/null; then echo "self-test: an empty directory passed"; exit 1; fi
  echo "self-test: ok"
  exit 0
fi
gate "$1" "$2"
