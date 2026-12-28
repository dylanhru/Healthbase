# Security and privacy

## What the phone and watch apps can and cannot do
* **No internet access.** Neither app requests Android's internet permission, so Android itself blocks every
  network connection from them. For the phone app, a check in every build (`tests/check_privacy.sh`) also fails if any
  networking, analytics, advertising or crash reporting code appears. The watch app's build stops if it asks for internet access.
* **Data stays in the app's private storage** and leaves it only in these ways:
  * a backup or export you save yourself
  * the sync folder, if you choose one. Logs, the daily summary and the database are written there unencrypted, for a
    program of your choice to carry to your computer. Anybody who can read that folder can read them
  * the watch you picked in Settings, over the encrypted Bluetooth link of two paired devices
* **The ring key** is stored encrypted with a key from the Android Keystore. A backup you save contains it, so keep backups private.
* **Camera:** the phone app has no permission for it. The camera app takes food photos, and the copy that leaves the app has no location.
* **Microphone:** asked for at the first tap on the round microphone, and only on while that button is red. No sound is stored. On Android 12
  and later the phone turns speech into words itself where it can. Otherwise, and on the watch, the speech service of the device does it,
  under its own privacy rules, and that may use the internet. Typing always works without it.
* **Permissions asked for only when you use the feature:** calendar (morning appointments, read only), usage access (screen time),
  notifications, and on the watch the heart rate sensor.
* **Location** is only requested on Android 11 and older, where Android requires it for Bluetooth scans; the app never reads it.

## What the Mac does online
Healthbase on the Mac is not in this repository, but it receives what the sync folder holds. It contacts Google Health
(to read the watch's data), Steam and the Hue Bridge if you connect them, and the AI you choose. That AI gets the food note, its photo and names from the
food library, or the Tell Healthbase note with the exercise, session and drink names. It gets no ring data. You can choose a
model that runs on the Mac, or none.

Dictation on the Mac uses Apple's speech recognition on the Mac itself. The recording is deleted as soon as it was read, and no sound leaves the Mac.

## Checking a download
Every release is built by GitHub Actions from the public source, after the tests and the privacy
check passed. The release notes list the APK's SHA-256, the signing certificate and a link to the
exact build. You can verify the build provenance with the GitHub CLI:

```
gh attestation verify OpenRing-X.Y.apk -R dylanhru/Healthbase
```

All releases are signed with the same key. Android refuses to install an update over the app if it
was signed by anyone else.

## Scanner findings

GitHub's CodeQL scan reports "Use of a broken or risky cryptographic algorithm" for AES in ECB mode
in `core/Auth.java` (and its test). This is reviewed and dismissed on purpose:

* The mode is not ours to choose. The ring's firmware authenticates an app by asking it to encrypt
  a nonce as one AES block; any other mode (GCM, CBC) would simply be rejected by the ring.
* ECB is weak when it encrypts several blocks (equal blocks give equal output) or repeated
  messages. Here it encrypts exactly one block, and that block is a fresh random nonce the ring
  sends for every connection, so there is no pattern to leak and an old answer cannot be replayed.
* The key itself never leaves the phone; it is stored encrypted with an Android Keystore key
  (AES/GCM).

If a future scan reports something else, it gets its own review.

## Reporting a problem
Please open a [private security advisory](https://github.com/dylanhru/Healthbase/security/advisories/new)
rather than a public issue for anything that could put users at risk.
