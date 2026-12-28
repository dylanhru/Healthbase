# Changes waiting for or included in a release

Every change people will notice adds **one new file** here, instead of editing
`CHANGELOG.md` or a version number:

* name: `YYYY-MM-DD-short-name.md` (the date, then a few words), for example
  `2026-10-19-screen-clock-touch.md`
* content: one to five bullets written for the people using the app, plain language, no dashes as
  punctuation (they become the release notes as they are)

The version is counted, never typed: each file here (except this README) adds one. `tools/version.sh`
gives `VERSION_CODE = 29 + files` and `VERSION_NAME = 1.(28 + files)`, so a new file here that reaches `main`
makes the next version and CI publishes its release. Files are never deleted or renamed; that
would change the count. A change without a file here (docs, CI, a refactor nobody notices) publishes nothing.

Versions up to 1.28 are described in `CHANGELOG.md`. What the app does now is in `docs/FEATURES.md`.
