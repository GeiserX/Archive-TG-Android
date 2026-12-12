# changelog.d

One file per pull request, never an edit to `CHANGELOG.md`. A shared file that
every pull request edits puts each landing in conflict with every other open
pull request.

- Name the file after your branch: `changelog.d/<branch-name>.md`. The branch
  exists before the pull request number does.
- Write one or more `- ` bullets, as a user will read them in the release notes.
  No `#` lines: a `## ` line would end the release entry.
- A change nobody runs or reads (CI, scripts, tests, agent files) needs no file.

At release, the release pull request moves every fragment under `## Unreleased`
in `CHANGELOG.md`, deletes the fragments, and renames `## Unreleased` to
`## [X.Y.Z] - YYYY-MM-DD`. `scripts/release-notes.sh` then reads that entry for
the GitHub Release.
