#!/usr/bin/env bash
# Run a Gradle command, and run it again only when a dependency download
# failed on the repository's side.
#
#   scripts/gradle-retry.sh ./gradlew --continue lintDebug testDebugUnitTest
#   scripts/gradle-retry.sh --self-test
#
# When many pull requests build at once, Maven Central and Google's Maven
# answer 429 (too many requests) or a 5xx, and a job fails before a single
# test ran. That says nothing about the code, so the command gets up to three
# attempts, 30 s then 90 s apart.
#
# A retry happens only when both are true:
#   - the log shows a download refused with 429, 500, 502, 503 or 504;
#   - the log shows no test failure, no lint error and no compile error.
# Anything else fails at once: a real failure is never retried, even when a
# 429 appears beside it. Each retry is reported as a warning and in the job
# summary, with the line that caused it.
set -uo pipefail

# Gradle's own transport also retries a refused download a few times before
# giving up; more and slower tries ride out a short 429 burst inside one run.
GRADLE_NET_FLAGS=(-Dorg.gradle.internal.repository.max.retries=6 -Dorg.gradle.internal.repository.initial.backoff=2000)

STALL='(Received status code|Server returned HTTP response code:|status code) (429|50[0234])'
REAL='There were failing tests|tests completed, [0-9]+ failed| > .* FAILED$|Lint found [0-9]+ error|^e: |Compilation error|Compilation failed|error: '

classify() { # classify <log> -> prints infra|fail
  if grep -Eq "$REAL" "$1"; then echo fail; return; fi
  if grep -Eq "$STALL" "$1"; then echo infra; return; fi
  echo fail
}

note() {
  echo "$1"
  [ -n "${GITHUB_STEP_SUMMARY:-}" ] && echo "$1" >> "$GITHUB_STEP_SUMMARY"
  return 0
}

run() {
  local attempts=${GRADLE_RETRY_ATTEMPTS:-3} pause=(${GRADLE_RETRY_SLEEP:-30 90}) n=1 status log cmd=("$@")
  if [[ "$(basename "$1")" == gradlew ]]; then cmd+=("${GRADLE_NET_FLAGS[@]}"); fi
  log=$(mktemp)
  while :; do
    "${cmd[@]}" 2>&1 | tee "$log"
    status=${PIPESTATUS[0]}
    [ "$status" -eq 0 ] && { [ "$n" -gt 1 ] && note "gradle-retry: attempt $n passed"; rm -f "$log"; return 0; }
    if [ "$(classify "$log")" != infra ]; then
      rm -f "$log"
      return "$status"
    fi
    why=$(grep -Em1 "$STALL" "$log" | cut -c1-300)
    if [ "$n" -ge "$attempts" ]; then
      note "gradle-retry: attempt $n of $attempts failed on a repository error again: $why"
      echo "::error title=Dependency download refused::$attempts attempts failed on a repository error: $why"
      rm -f "$log"
      return "$status"
    fi
    wait=${pause[$((n - 1))]:-${pause[-1]}}
    note "gradle-retry: attempt $n failed on a repository error, no test or build failure; retrying in ${wait}s: $why"
    echo "::warning title=Dependency download refused::attempt $n failed on a repository error and is retried: $why"
    sleep "$wait"
    n=$((n + 1))
  done
}

self_test() {
  local tmp bad=0 count
  tmp=$(mktemp -d)
  # A fake Gradle: prints the n-th line of its script file (one log per call) and exits with its code.
  fake() { # fake <name> "<code>|<log>" ...
    local f="$tmp/$1"; shift
    printf '%s\n' "$@" > "$f.plan"; : > "$f.calls"
    cat > "$f" <<EOF
#!/usr/bin/env bash
echo x >> "$f.calls"
line=\$(sed -n "\$(wc -l < "$f.calls" | tr -d ' ')p" "$f.plan")
printf '%b\n' "\${line#*|}"
exit "\${line%%|*}"
EOF
    chmod +x "$f"
    echo "$f"
  }
  check() { # check <description> <want-exit 0|1> <want-calls> <fake>
    local what=$1 want=$2 calls=$3 f=$4 got
    if GRADLE_RETRY_SLEEP=0 GITHUB_STEP_SUMMARY='' run "$f" > /dev/null 2>&1; then got=0; else got=1; fi
    count=$(wc -l < "$f.calls" | tr -d ' ')
    if [ "$got" = "$want" ] && [ "$count" = "$calls" ]; then
      echo "ok   $what: exit $got after $count attempt(s)"
    else
      echo "FAIL $what: want exit $want after $calls attempt(s), got exit $got after $count"; bad=1
    fi
  }
  local r429="Could not GET 'https://repo.maven.apache.org/maven2/x.pom'. Received status code 429 from server: Too Many Requests"
  local r503="Could not HEAD 'https://dl.google.com/x.pom'. Received status code 503 from server: Service Unavailable"
  local wrapper="Exception in thread \"main\" java.io.IOException: Server returned HTTP response code: 429 for URL: https://services.gradle.org/x.zip"
  check "passes first time" 0 1 "$(fake ok '0|BUILD SUCCESSFUL')"
  check "429 then pass" 0 2 "$(fake r1 "1|$r429" '0|BUILD SUCCESSFUL')"
  check "503, wrapper 429, then pass" 0 3 "$(fake r2 "1|$r503" "1|$wrapper" '0|BUILD SUCCESSFUL')"
  check "429 three times" 1 3 "$(fake r3 "1|$r429" "1|$r429" "1|$r429")"
  check "failed unit test" 1 1 "$(fake t1 '1|FooTest > bar FAILED\nThere were failing tests.')"
  check "failed unit test beside a 429" 1 1 "$(fake t2 "1|$r429\n5 tests completed, 1 failed")"
  check "lint error beside a 503" 1 1 "$(fake t3 "1|$r503\nLint found 2 errors, 0 warnings.")"
  check "Kotlin compile error" 1 1 "$(fake t4 "1|e: file:///x/A.kt:3:1 Unresolved reference 'foo'.")"
  check "failure with no known cause" 1 1 "$(fake t5 '1|FAILURE: Build failed with an exception.')"
  check "404 is not retried" 1 1 "$(fake t6 "1|Could not GET 'https://x/y.pom'. Received status code 404 from server")"
  rm -rf "$tmp"
  [ "$bad" -eq 0 ] && echo "gradle-retry self-test passed" || echo "gradle-retry self-test FAILED"
  return "$bad"
}

if [ "${1:-}" = --self-test ]; then self_test; exit; fi
[ $# -gt 0 ] || { echo "usage: $0 <command...> | --self-test" >&2; exit 2; }
run "$@"
