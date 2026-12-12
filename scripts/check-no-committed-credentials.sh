#!/usr/bin/env bash
# Fail if a tracked file states a credential literally.
#
# WHY THIS EXISTS, when secret scanners are already common
# ---------------------------------------------------------
# In a sibling project a release keystore password sat in a tracked CLAUDE.md,
# in a PUBLIC repository, for ten weeks, while a secret scanner passed every PR.
# Scanners look for high-entropy tokens and known formats (an AWS key, a JWT, a
# PEM block). What was committed was a short memorable phrase after the word
# "password:". To an entropy-based detector that is a sentence.
#
# So this check does the opposite job, crudely and on purpose: it looks for the
# SHAPE A HUMAN WRITES when documenting a credential, and does not care whether
# the value looks random. Between them the two cover both halves.
#
# It reads TRACKED files only -- an untracked scratch file is not a disclosure.
set -uo pipefail
cd "$(dirname "$0")/.." || exit 1

# "password: value" where value is a LITERAL, not a variable.
#
# The distinction is what stops this drowning in false positives: `apiKey =
# localKey` is code passing a value around, while `password: hunter2-abc` is
# somebody writing one down (not-a-credential: a sample). So the value, 8 or
# more characters, must either be QUOTED/BACKTICKED -- how a literal is written
# in prose and in code -- or contain a character that a bare identifier cannot
# (a hyphen, an @, a dot), which is what most real passwords look like and what
# `localKey` is not.
LABEL='password|passwd|passphrase|secret|api[_-]?key|auth[_-]?token'

# Exceptions look at the VALUE only, never at the file name or the label, so a
# quoted key cannot hide behind a word elsewhere on its line.
# The cost of a false positive is one term here; the cost of a false negative
# is a public credential. A line that holds a deliberate sample says so with
# the marker "not-a-credential".
ALLOW_VALUE='example|placeholder|^your-|^<|\$\{|\$\(|getenv|System\.|findProperty|BuildConfig|^secrets\.|^env\.'

# Test sources are excluded. Fixtures are SUPPOSED to contain credential-shaped
# strings ("test-api-key", "step2-key"), and scanning them produces permanent
# noise that gets the whole check disabled.
#
# The tradeoff, stated rather than hidden: a real secret pasted into a test file
# would not be caught here. That is a narrower risk than documentation -- a test
# fixture is written to be fake, a doc line is written to be true -- but it is a
# real gap, and GitGuardian remains the backstop for the high-entropy case.
# This script is excluded too: its comments and self-test cases are samples.
scan() {
  git grep -nIiE "($LABEL)[[:space:]]*(is|:|=)" -- . \
      ':(exclude,glob)**/src/test/**' ':(exclude,glob)**/src/androidTest/**' \
      ':(exclude)scripts/check-no-committed-credentials.sh' |
    LABEL="$LABEL" ALLOW_VALUE="$ALLOW_VALUE" perl -ne '
      my ($where, $text) = /^([^:]*:[0-9]+):(.*)$/ or next;
      next if $text =~ /not-a-credential/;
      while ($text =~ /(?:$ENV{LABEL})\s*(?:is|:|=)\s*(?:([`"\x27])([A-Za-z0-9_\@.+-]{8,})\1|([A-Za-z0-9_\@.+-]{8,}))/gi) {
        my $value = defined $2 ? $2 : $3;
        next if !defined $2 && $value !~ /[-\@.]/;
        next if $value =~ /$ENV{ALLOW_VALUE}/i;
        print "$where:$text\n";
        last;
      }'
}

if [ "${1:-}" = --self-test ]; then
  # The first number is how many hits the line must give: 1 = caught, 0 = let through.
  # The labels are spelled at run time (PW, AK, SC below) so that this file holds
  # no credential-shaped line for other secret scanners to report.
  pw=$(printf 'pass%s' word) ak=$(printf 'api_%s' key) sc=$(printf 'sec%s' ret)
  tmp=$(mktemp -d) && trap 'rm -rf "$tmp"' EXIT
  git -C "$tmp" init -q
  bad=0
  while IFS='|' read -r want line; do
    line=${line//PW/$pw}; line=${line//AK/$ak}; line=${line//SC/$sc}
    printf '%s\n' "$line" > "$tmp/doc.md"
    git -C "$tmp" add doc.md
    got=$(cd "$tmp" && scan | wc -l | tr -d ' ')
    if [ "$got" != "$want" ]; then echo "FAIL want $want got $got: $line"; bad=1; else echo "ok   $want: $line"; fi
  done <<'CASES'
1|PW: hunter2-abc
1|AK: "hunter2longer"
1|The environment PW is "hunter2-abc"
1|SC = s3cr3t.value
0|PW: ${{ secrets.KEYSTORE_PASSWORD }}
0|storePassword = System.getenv("STORE_PASS")
0|PW: "your-PW-here"
0|apiKey = localKey
0|PW: hunter2-abc (not-a-credential)
CASES
  exit "$bad"
fi

hits=$(scan)

if [ -n "$hits" ]; then
  echo "A tracked file appears to state a credential literally:" >&2
  echo "$hits" >&2
  echo >&2
  echo "This repository is PUBLIC. If it is a real credential: remove it, rotate it," >&2
  echo "and remember that redacting HEAD does not clear the history." >&2
  echo "If it is a false positive, add a term to ALLOW_VALUE in $0, or mark a deliberate sample with not-a-credential." >&2
  exit 1
fi
echo "no literal credentials in tracked files"
