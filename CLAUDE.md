# Healthbase: notes for Claude sessions

Healthbase for the phone (`app/`) and the watch (`watch/`). Plain Java, UI built in code, no third party libraries
in the phone app. It works together with Healthbase on the Mac, which is a separate project and not published. Read this file, then the guide you need:

* [docs/FEATURES.md](docs/FEATURES.md): everything it does, page by page
* [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md): ring protocol, storage, analysis, sync folder, watch link, names that stay
* [docs/DESIGN.md](docs/DESIGN.md): how everything looks and behaves; read it before any change to a screen
* [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md): layout, build, tests, common tasks, releases

The project was a fork of Open Ring. That project's issues, scheduled runs and review process do not apply here.

## How a change goes
1. **Start from the latest `main`**, on a branch in its own worktree. Several sessions work on this repository at once: fetch again before
   pushing, never force push, and leave the branches and worktrees of others alone.
2. **Phone and Mac together.** A rule or page that exists on both changes on both in the same go, with the same version number.
3. **Tests** for the logic, then all four: `run_tests.sh`, `run_pipeline.sh`, `check_privacy.sh`, `check_version.sh`.
4. **Docs in the same change.** A new or changed feature is updated in `docs/FEATURES.md`; a new sync folder file in `docs/ARCHITECTURE.md`.
5. **Trial build.** Push the branch and wait until "Build APK" passes.
6. **Release** by adding one note in `changes/` and pushing to `main`; CI publishes it. No note, no release. Then check that the release and its APK exist.
7. **Look at the result** on the `screenshots` branch (from `main`) or `screenshots-preview` (from pull requests). A green check alone is not enough.
   New screens go into `.github/scripts/screens.sh`.

## Rules
* This repository is public. Never commit real health data, screenshots of real data, private reasons behind a feature, or what somebody said in Feedback.
* Never commit a keystore, ring key, token or password.
* Neither the phone nor the watch app may get the INTERNET permission, networking, analytics or tracking code (`tests/check_privacy.sh`).
* Exercise photos belong to their makers. They reach the phone through the sync folder and never go into this repository.
* `core/` stays free of Android imports so it runs in the JVM tests.
* Do not rename the names listed under "Names that stay" in ARCHITECTURE.md. Say Healthbase everywhere else.
* Do not touch `.github/workflows/` in passing: a push that changes it needs a token with the workflow permission and is refused otherwise.
* Never edit generated files (`TrainingPlan.java`, `WatchSettings.java`); change their source and run the script in `tools/`.
* User facing text: plain language, short, no dashes as punctuation (commas or brackets).
  Every number on screen gets a one line explanation (`ui/Explain.java` holds the longer texts).

## Design instincts
* **Always the most premium result.** Every screen meets Apple's standard for looks and ease of use, as set out in
  [docs/DESIGN.md](docs/DESIGN.md), without being asked. Go through its last checklist before calling a change finished.
* **Say what to do next.** A page starts with one goal and how to reach it, not with a wall of numbers.
* **Logging is quick and can be undone.** One tap or one sentence, a snackbar that says what was saved, and Undo.
* **Never guess in a log.** What could not be read is said, not made up. Estimates are shown as a range.
* **No medical advice**, and never a reason to eat less for somebody who is light already.
* **Partial version before "not possible".** Offer the best rough version with an honest error.
* **Show the evidence, then the estimate**, and make every chart readable by touch.
* **Display settings never change the numbers.** Totals, scores and stored data stay exact.
* **Say which device a number came from.** Never mix resting heart rate, and never count the same steps twice.
* **A working feature is standard, not hidden.** Ask for permissions where they are needed.

## Lessons learned (do not repeat these bugs)
* Ring 4 fw 2.6.7 sends no live stream; live values come from draining stored history (details in
  ARCHITECTURE.md). Do not "fix" live mode by waiting for stream frames.
* Events become dates only through time records; keep `Db.rebuildTime` running after every sync.
* Only one task may use the ring: release it in `onPause`; sync, live and games wait on the `op` lock
  (15 s, 10 s, up to 3 min) instead of failing, Settings actions on the ring fail fast with a message.
* A night must not be stretched into time the ring itself marks as awake. Never filter wake ups away to make charts look nicer.
* After replacing a ScrollView's content, restore the scroll position in `post()`, after layout.
* The main screen follows the newest day until the person picks a date.
* Charts with one value per day need dots and a time axis that fits the data.
* Demo mode lives in its own database file; never mix demo and real data.
* Inputs need `Ui.input()` (visible outline); same colored backgrounds made the key field invisible.
* Page numbers in `Pages` stay as they are, because the screen test opens pages by them; the order shown is `MainActivity.ORDER`.
* Emulator screenshots can be spoiled by system dialogs on a slow runner. `screens.sh` taps them away and fails if one stays.
