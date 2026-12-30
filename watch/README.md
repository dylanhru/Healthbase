# Healthbase for the watch

A Wear OS app without the internet permission. It talks to the phone app over encrypted Bluetooth (`sync/WatchService`), and what is said goes the same way as Tell Healthbase on the phone.

What it does is in [docs/FEATURES.md](../docs/FEATURES.md#on-the-watch), how it talks to the phone in [docs/ARCHITECTURE.md](../docs/ARCHITECTURE.md#the-watch-link).

* `./build.sh 1.91` builds and signs `build/Healthbase-watch.apk` on a Mac without the Android SDK, with the version of the phone app (`../tools/version.sh` prints it)
* `tests/screens.sh` tests it and saves pictures of every page (after a build)
* `adb install -r build/Healthbase-watch.apk` installs it, over wireless debugging
* Settings on the watch starts with Check for updates: it compares this version with the phone app's, so build with the phone's number
* The settings both apps and the Mac share are in `../tools/watch_settings.py`
* The signing key stays on the Mac in `~/Library/Application Support/Healthbase Signing` and is never committed
