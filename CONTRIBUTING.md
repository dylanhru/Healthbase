# Contributing

Healthbase is a personal project. Pull requests are welcome, but there is no promise that they fit in.

## Reporting a problem or an idea

GitHub issues are switched off on this repository at the moment, so describe the problem or idea in a pull request. If
issues are open when you read this, use the templates (bug or idea).

* For problems with the ring, attach the **Data check** (Settings, App, *Data check and log*, copy).
  It holds counts and dates only. **Never post raw events, databases or screenshots of your own data**:
  that is health data. Demo mode is fine.
* Mention your ring model and firmware (Settings, Ring) and your Android version.
* Security issues: please use a [private advisory](https://github.com/dylanhru/Healthbase/security/advisories/new),
  see [SECURITY.md](SECURITY.md).

## Changing code

Read [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) (build, test, release, common tasks) and
[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) (how it works). In short:

1. Branch from `main`, keep the change focused.
2. Run `./tests/run_tests.sh`, `./tests/run_pipeline.sh`, `./tests/check_privacy.sh` and
   `./tests/check_version.sh`.
3. For a change users will notice, add one note in `changes/` and update [docs/FEATURES.md](docs/FEATURES.md).
4. Open a pull request explaining what, why and how you tested; the template has a checklist. When the
   emulator test has run, look at the screenshots of your change.

Ground rules: no internet permission on phone or watch, no third party libraries or trackers in the phone app, no real
health data in the repository, plain language in the app, and `core/` stays free of Android code.
