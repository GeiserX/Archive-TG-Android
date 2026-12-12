# changelog.d

One file per pull request, never an edit to `CHANGELOG.md`. A shared file that
every pull request edits puts each landing in conflict with every other open
pull request.

- Name the file after your branch: `changelog.d/<branch-name>.md`. The branch
  exists before the pull request number does.
- Write one or more `- ` bullets, as a user will read them in the release notes.
  No `#` lines: a `## ` line would end the release entry.
- A change nobody runs or reads (CI, scripts, tests, agent files) needs no file.

At release, the release pull request runs
`scripts/fold-changelog.sh X.Y.Z YYYY-MM-DD`. It moves every fragment into
`CHANGELOG.md` under a new `## [X.Y.Z] - YYYY-MM-DD` entry, below an empty
`## Unreleased`, and deletes the fragments. `scripts/release-notes.sh` then
reads that entry for the GitHub Release.
