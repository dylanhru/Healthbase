# Development guide

Everything you need to build, test, change and release Healthbase for the phone and the watch. Read
[FEATURES.md](FEATURES.md) for what it does and [ARCHITECTURE.md](ARCHITECTURE.md) for how it works inside.

## Repository layout

| Path | What it is |
| --- | --- |
| `app/src/main/java/app/openring/` | The phone app (plain Java, no third party libraries). Packages explained in ARCHITECTURE.md |
| `app/src/main/res/` | Icons (vector drawables), app name, theme. All screens are built in code, there are no layouts |
| `app/src/main/AndroidManifest.xml` | Permissions, activities, services. Must never request `INTERNET` |
| `watch/` | The watch app, its build script and tests (`watch/tests/`, not part of CI), see [watch/README.md](../watch/README.md) |
| `tests/java/` | `CoreTest` and `FinderTest`: unit tests for `core/` (protocol, analysis, goals, logs, training, ring finder), run by `tests/run_tests.sh` |
| `tests/pipeline/` | End to end test of `data/` on the JVM, with small stand ins for Android classes (`shim/`), run by `tests/run_pipeline.sh` |
| `tests/check_privacy.sh`, `tests/check_version.sh` | Fail if the app gains network access or tracking code, or if the version is typed instead of counted or a change note is malformed |
| `tests/coverage.sh` | Runs the JVM suites with JaCoCo and writes the coverage report and badge files |
| `build_apk.sh` | Builds and signs the APK without Gradle (used by CI) |
| `build.gradle`, `settings.gradle`, `app/build.gradle`, `gradle.properties`, `gradle/` | Gradle files for Android Studio (no wrapper script committed; CI does not use Gradle) |
| `.github/workflows/` | CI: `build.yml` (tests, APK, releases), `emulator.yml` (Android 14 screen test and screenshots), `codeql.yml` (security scan) |
| `.github/scripts/screens.sh`, `.github/scripts/badge.sh` | The emulator script that opens every screen with demo data; the README badge publisher |
| `.github/ISSUE_TEMPLATE/`, `.github/PULL_REQUEST_TEMPLATE.md` | Templates for issues (bug, idea) and pull requests |
| `docs/` | Features, architecture and this guide |
| `tools/make_training_plan.py`, `tools/watch_settings.py` | Write `TrainingPlan.java` and `WatchSettings.java`; change their sources, not the results |
| `changes/` | One note per user visible change; they count the version and become the release notes (see `changes/README.md`) |
| `CHANGELOG.md` | Changes up to 1.28, from before Healthbase. `build.yml` reads it, so it stays |
| `tools/version.sh` | Prints the version, counted from `changes/` |
| `README.md`, `CONTRIBUTING.md`, `SECURITY.md` | For users, contributors, and security and privacy |
| `LICENSE`, `NOTICE` | MIT license; credits for Open Ring, open_oura and open_health |
| `CLAUDE.md` | Rules and context for Claude sessions working on the repository |

## Building

* **Android Studio:** open the folder, let Gradle sync, then *Build > Build APK(s)*. Release builds are
  signed with the debug key so they install; that APK cannot update a release from GitHub. This path is
  not tested in CI; if it breaks, `build_apk.sh` is the reference build.
* **Command line, no Gradle:** `./build_apk.sh` produces `build/OpenRing.apk`. It needs a JDK (javac,
  jar, keytool), `zip`, the Android build tools (aapt2, d8 or dx, zipalign, apksigner) and an `android.jar`
  (API 34). It finds them in `$ANDROID_HOME` or `$ANDROID_SDK_ROOT`; otherwise install the tools (Ubuntu:
  `sudo apt install aapt apksigner zipalign dalvik-exchange`) and point `ANDROID_JAR=/path/to/android.jar`
  at the platforms/android-34 folder of any Android SDK (the apt packages do not include it). Without `KEYSTORE=...` it creates a local
  `release.keystore` (ignored by git); only the owner's key can produce updates for installed releases.
* **GitHub:** every push builds an APK and attaches it to the workflow run.

## Testing

Run all of them before every commit; CI runs them too.

```
./tests/run_tests.sh       # protocol framing, auth, history drain, decoders, staging, scores, sleep pattern
./tests/run_pipeline.sh    # storage, dating, interrupted sync, analysis, backup, sleep history, demo data
./tests/check_privacy.sh   # no INTERNET permission, no networking, analytics, ads or crash reporting code
./tests/check_version.sh   # the version is counted, change notes are well formed
./tests/coverage.sh        # the two JVM suites again, with a coverage report (optional locally)
```

**Coverage:** `./tests/coverage.sh` runs both JVM suites with JaCoCo and writes
`build/coverage/summary.md` (table per package), `build/coverage/html/` (line by line) and the badge
files. It measures the code the JVM tests can run (`core/`, `data/`); `ui/`, `ble/` and `sync/` need
Android and are covered by the emulator test and real rings, the summary says how much that is. CI runs
the tests through this script, shows the table in the run summary and keeps the HTML report as the
`coverage-report` artifact. When you add logic, add tests until its package stays at or above its
current coverage.

**Badges:** on `main`, CI writes small status files to the branch `badges` (`tests.json`,
`coverage.json`, `screenshots.json`, `summary.md`) that the README badges read through shields.io
(`.github/scripts/badge.sh`). The screenshots badge shows *generating* while the emulator runs.

`run_pipeline.sh` downloads sqlite-jdbc and org.json into `tests/.deps/` on its first run (JaCoCo too,
for the coverage script). It compiles a
fixed list of `data/` files; when you add a file there that the pipeline needs, add it to the list.

**On Android:** `emulator.yml` runs for pull requests and pushes to `main`. It installs the APK on an
Android 14 emulator, opens every screen with demo data and fails on any crash. Its screenshots are pushed
to the branch `screenshots` (from `main`, used by the README) or `screenshots-preview` (from pull
requests in this repository; shared by all of them, the commit message names the PR head commit). Pull
requests from forks get them as the `screenshots` artifact of the run. The emulator uses the plain
Android image (no Google apps) with 4 GB of memory; if a system "isn't responding" dialog appears,
the script taps *Wait*, and it fails if the dialog stays, so the README pictures are never replaced
by spoiled ones. Look at them before asking for a
review. When you add a screen or a state worth seeing, add it to
`.github/scripts/screens.sh`. The main screen accepts these extras for automation:
`demo` (boolean), `tab` (0 Overview, 1 Sleep, 2 Ready, 3 Activity, 4 Body, 5 Screen Time, 6 All, 7 Caffeine, 8 Live data, 9 Train, 10 Food, 11 Feedback), `train_view` (with tab 9: 1 workout, 2 exercise library, 3 goal), `train_page` (the page of an open workout), `food` and `tell` (boolean, open their form), `speak` (boolean, opens Tell Healthbase listening), `analysis`
(boolean, unfolds Further analysis), `period` (0 week, 1 month, 2 year, 3 all), `day` (yyyy-mm-dd),
`settings` (opens Settings at a card: `top`, `stages`, `calendar`, `bed`, `car`, `watch`, `screen` or `games`), `finder` (boolean, opens Find my ring; in demo it shows a finished search walk), `finder_turn` (boolean, with `finder`: the demo's turn on the spot instead).

**In the car:** `screens.sh` opens the car card in Settings and tries the message on the phone; the rules (`CarNote`, `CarAsk`, `CarQuick`) are in the
unit tests. The app on the car's screen itself needs a car or Android Auto's own test screen.

**With a ring:** Settings, App, *Data check and log* shows each step from ring to screen and the
Bluetooth log. The data check holds counts and dates only, so it is safe to share; raw events are not.

## Making a change

1. Read the code involved and find the real cause. Be honest about what a change can and cannot do.
2. Work on a branch from the latest `main`, in a worktree of its own when other work is going on.
3. Follow the existing style: Java 8 language level, 4 spaces, no libraries, UI in code with `Ui`
   helpers and `Charts` views, colors from `Ui`, explanations in `ui/Explain.java`.
4. User facing text: plain and short, explain every number, no dashes as punctuation (commas or
   brackets instead).
5. Add tests for logic. Keep `core/` free of Android imports.
6. **Does the Mac have the same rule or page?** Then change both in the same go, see
   [Rules that exist twice](ARCHITECTURE.md#rules-that-exist-twice).
7. New feature, or one that works differently now: update [FEATURES.md](FEATURES.md) in the same change.
8. Run the tests, push the branch, and wait for its build. Then look at the screenshots.

### Common tasks

* **New setting:** add a getter and setter in `data/Prefs.java`, the control in `ui/SettingsActivity.java`
  (inside the matching section card), and re-run the analysis (`Analyzer.runAll`) if it changes results.
* **New decoder for a ring event:** add the tag constant and decoder to `core/EventCodec.java`, a unit
  test with real bytes in `CoreTest`, then use it in `data/Analyzer.java`.
* **New page or log:** the page number in `Pages`, its icon, label, color and place in `MainActivity`, a screenshot in `screens.sh`, and `Undo` for what it logs.
* **New sync folder file:** write and read it in `data/AutoExport.java`, add it to the table in ARCHITECTURE.md, and do the Mac's side.
* **New North Star rule:** `core/analysis/NorthStar.java`, the numbers it needs in `data/Facts.java`, its picture and steps in `Goals.java`, and the Mac's `northstar.py`.
* **New sentence for the car:** `core/CarQuick.java` if the phone can log it without guessing, `core/CarAsk.java` for a question, with a test for each in `CoreTest`.
* **New exercise or watch setting:** change the source file and run its script in `tools/`.
* **New chart:** add a view to `ui/Charts.java`; extend `Charts.Scrub` for touch readout.
* **New game:** subclass `ui/games/Game.java`, add it to `GamesActivity.create` before the motion check (which stays last) and raise `COUNT`. Games live in Settings, area *Games*.
* **Demo data:** `data/Demo.java` generates five weeks in the ring's own format; keep it realistic,
  it is what screenshots and visitors see.

## Versions and releases

Nobody types a version number.

1. A change people will notice adds **one** new file `changes/YYYY-MM-DD-short-name.md` with one to five bullets
   written for users (details in `changes/README.md`).
2. The version is counted: `tools/version.sh` gives `VERSION_CODE = 29 + notes` and
   `VERSION_NAME = 1.(28 + notes)`. `build_apk.sh` and `app/build.gradle` use the same rule
   (`tests/check_version.sh` fails otherwise). Notes are never deleted or renamed, so the code only grows
   (Android refuses lower codes).
3. When a note reaches `main`, `build.yml` builds the APK signed with the release key (repository
   secrets `KEYSTORE_B64`, `KEYSTORE_PASS`), attests its provenance and publishes the GitHub Release
   `vX.Y`. Its notes are the change notes added since the last release, plus checksum and certificate.

Changes without a note (docs, CI, a refactor nobody notices) publish nothing. To see real screenshots before a
release, push to `main` without the note, look at the `screenshots` branch, then add the note.

The Mac app shows the same version number as the phone release with the same features. The watch app is built with
the phone's version (`watch/build.sh 1.xx`) and is not attached to releases yet.

The release title and APK file still say Open Ring. They are set in `.github/workflows/build.yml`, and `build_apk.sh`,
`tests/check_privacy.sh` and `.github/scripts/screens.sh` use the same file name, so change all of them together. Pushing a
change to a workflow needs a token with the workflow permission.
