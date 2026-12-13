#!/usr/bin/env bash
# Smoke test of the minified release APK on a running emulator.
#   scripts/release-smoke.sh <apk> <https-url>
#
# Unit and UI tests run the debug build. R8 only shrinks the release build, so
# a crash that only minified code has (issue #55 shipped that way) passes them.
# This installs the release APK, types an https address into Connect, taps
# Continue and expects the app to say the server is not an archive: proof the
# TLS connection ran and closed without the app dying.
set -euo pipefail
apk=${1:?usage: $0 <apk> <https-url>}
url=${2:?usage: $0 <apk> <https-url>}
package=io.github.geiserx.tgarchive
out=build/release-smoke
mkdir -p "$out"

dump() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 && adb shell cat /sdcard/ui.xml; }
# The centre of the first node whose attribute matches, as "x y".
centre() {
  grep -o "<node [^>]*$1[^>]*>" | sed -n 1p | grep -o 'bounds="[^"]*"' |
    sed -E 's/bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]"/\1 \2 \3 \4/' |
    awk '{ printf "%d %d", ($1 + $3) / 2, ($2 + $4) / 2 }'
}
alive() { adb shell pidof "$package" >/dev/null 2>&1; }
fail() {
  echo "release-smoke: $1" >&2
  dump > "$out/ui.xml" 2>/dev/null || true
  adb logcat -d > "$out/logcat.txt" 2>/dev/null || true
  exit 1
}
wait_for() { # <attribute pattern> <seconds>
  local end=$((SECONDS + $2)) ui
  while ((SECONDS < end)); do
    alive || fail "the app is gone while waiting for $1"
    ui=$(dump || true)
    if grep -q "$1" <<<"$ui"; then printf '%s' "$ui"; return 0; fi
    sleep 1
  done
  fail "timed out waiting for $1"
}

adb install -r "$apk" >/dev/null
adb logcat -c
adb shell am start -W -n "$package/.MainActivity" >/dev/null
ui=$(wait_for 'class="android.widget.EditText"' 60)
read -r x y <<<"$(centre 'class="android.widget.EditText"' <<<"$ui")"
adb shell input tap "$x" "$y"
adb shell input text "$url"
# A soft keyboard can cover Continue; Back hides it (only when it is shown).
if grep -q "mInputShown=true" <<<"$(adb shell dumpsys input_method)"; then adb shell input keyevent 4; fi
ui=$(wait_for 'text="Continue"' 10)
read -r x y <<<"$(centre 'text="Continue"' <<<"$ui")"
adb shell input tap "$x" "$y"
wait_for 'does not look like a Telegram-Archive server' 60 >/dev/null
sleep 2
alive || fail "the app died after the connection closed"
if grep -q "FATAL EXCEPTION" <<<"$(adb logcat -d)"; then fail "the log has a fatal exception"; fi
echo "release-smoke: the minified release connected over https and stayed up"
