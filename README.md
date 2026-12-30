<img src="docs/images/icon.png" width="96" align="right" alt="Healthbase icon: a ring in blue and green with a pulse line">

# Healthbase

One place for sleep, food, training, screen time and recovery, on your own devices. Healthbase is a phone
app that reads an Oura Ring over Bluetooth and is on your car's screen too, an app for a Wear OS watch, and
an app on a Mac that puts everything together. There is no Healthbase account, server or subscription.

It is a personal project, not affiliated with Oura or Google, and not a medical device.

[![Download](https://img.shields.io/github/v/release/dylanhru/Healthbase?label=download&color=7c8cff)](https://github.com/dylanhru/Healthbase/releases/latest)
[![Tests](https://img.shields.io/endpoint?cacheSeconds=300&url=https%3A%2F%2Fraw.githubusercontent.com%2Fdylanhru%2FHealthbase%2Fbadges%2Ftests.json)](https://github.com/dylanhru/Healthbase/blob/badges/summary.md)
[![Coverage](https://img.shields.io/endpoint?cacheSeconds=300&url=https%3A%2F%2Fraw.githubusercontent.com%2Fdylanhru%2FHealthbase%2Fbadges%2Fcoverage.json)](https://github.com/dylanhru/Healthbase/blob/badges/summary.md)
![Internet access on phone and watch: none](https://img.shields.io/badge/phone%20and%20watch-no%20internet%20access-3fb950)

<p>
<img src="https://raw.githubusercontent.com/dylanhru/Healthbase/screenshots/today.png" width="32%" alt="Overview with the overall score">
<img src="https://raw.githubusercontent.com/dylanhru/Healthbase/screenshots/train.png" width="32%" alt="Train with the weekly review">
<img src="https://raw.githubusercontent.com/dylanhru/Healthbase/screenshots/food.png" width="32%" alt="Food with the North Star">
<img src="https://raw.githubusercontent.com/dylanhru/Healthbase/screenshots/sleep.png" width="32%" alt="Sleep">
<img src="https://raw.githubusercontent.com/dylanhru/Healthbase/screenshots/screen.png" width="32%" alt="Screen Time hour by hour">
<img src="https://raw.githubusercontent.com/dylanhru/Healthbase/screenshots/more.png" width="32%" alt="The More menu">
</p>
<sub>Demo data of a made up person, updated automatically from the main branch.</sub>

## What it does

* **One overall score and North Stars.** Nine parts of your health in one number, and the next thing to do about it
* **Tell Healthbase.** Say or write your day in one note; it is sorted into the right logs
* **Sleep.** Stages, naps, sleep debt, a bedtime goal that knows your first appointment, and a reminder for bed
* **Train.** Skill goals, planned workouts, over 180 exercises with easier and harder versions, set by set logging and a weekly review
* **Food.** Your own words or a photo become calories and fibre, with a review of each day
* **Caffeine, weight, blood pressure and stress.** Logged in a few taps
* **Screen Time.** Phone, Mac and console hour by hour, and what it does to your sleep
* **In the car.** With Android Auto: log by voice or with one tap, ask about your day, and hear your North Stars
* **Ring and watch together.** Every number says which device it came from
* **Find my ring.** Warmer or colder, a direction, and a map of your walk

**[Every feature, page by page](docs/FEATURES.md)**

## The three parts

| Part | What it does | Where it is |
| --- | --- | --- |
| **Phone** (Android 8 or newer) | Reads the ring, works out sleep and scores, logs everything. Also the app on the car's screen, with Android Auto (Android 9 or newer) | This repository, `app/` |
| **Watch** (Wear OS 3 or newer) | Dictation, one tap logging, workouts, reminders, buttons for the watch face | This repository, `watch/`. Built by hand, not part of the releases yet |
| **Mac** | Adds the watch's health data, calories, sorting of notes, lights and Steam, and shows it all on a large screen | Not published. What it does and how the phone talks to it is [documented here](docs/FEATURES.md#on-the-mac) |

The phone works on its own. Calories, sorting of notes, watch data and Mac screen time need the Mac;
[the guide](docs/FEATURES.md) says so at each of them.

## How the devices sync

![Diagram: the ring and the watch connect to the phone over Bluetooth, the phone shows an app on the car's screen with Android Auto, the phone and the Mac exchange files through a sync folder, the Mac goes online and shares its pages with an iPad over home Wi-Fi](docs/images/sync.svg)

| Between | How | When |
| --- | --- | --- |
| Ring and phone | Bluetooth, with the ring's own key | About every 3 hours, and when you sync by hand |
| Watch and phone | Encrypted Bluetooth between the paired devices | When you log something. Out of reach, it waits on the watch |
| Phone and car | Android Auto, by cable or wireless | While you drive. Logs go straight into the phone |
| Phone and Mac | A sync folder that both sides read and write, carried by Syncthing or a similar program | The phone writes right after a log or ring sync; the Mac reads within a minute of its arrival |
| Watch health data and Mac | The Fitbit app sends it to Google Health; the Mac fetches it and passes it to the phone through the sync folder | Twice a day, when Healthbase is opened, and with **Sync now** |
| Mac and iPad | Safari over your home Wi-Fi, with an access code | Live, while the Mac is awake |

What travels in the sync folder is listed in [Architecture](docs/ARCHITECTURE.md#the-sync-folder).

## Install

1. Download the APK from the [latest release](https://github.com/dylanhru/Healthbase/releases/latest) on your phone and open it.
2. Allow your browser to install apps when Android asks, then tap **Install**.
3. If Play Protect warns you (it does for anything not from the Play Store): **More details**, then **Install anyway**.
   On a Samsung phone, Auto Blocker has to be off while you install.

Updates install over the old version and keep your data: **Settings, App, Check for updates**.
The original Open Ring app is signed with another key, so it cannot be updated to Healthbase in place. Save a
full backup in it, uninstall it, install Healthbase and restore the backup.

The file is still called `OpenRing-1.xx.apk`; [here is why](docs/ARCHITECTURE.md#names-that-stay).

For the car, switch on *Unknown sources* once in Android Auto's developer settings. The steps are in
**Settings, App, In the car**.

## Getting started

Tap **Just looking? Explore with demo data** on the first screen to look around without a ring. With a ring
(Gen 3, Ring 4 or Ring 5, tested mostly on Ring 4):

1. Allow Bluetooth access.
2. Enter age, sex, weight and height (used for calories, goals and the sleep you need at your age).
3. Connect the ring. It only talks to apps that know its pairing key (32 characters). Three ways:
   * **Use my existing key**: the key the official Oura app uses; that app keeps working too. Tick *Install
     this key on a factory reset ring* only if the ring was reset since.
   * **Restore from a backup**: brings back the key and settings, a full backup also all history.
   * **Pair and create a new key**: for a factory reset ring. The official app then stops working until the
     ring is reset again. To reset a Gen 3 or Ring 4 on its dock: take the ring off, put it back and wait
     2 seconds, then flip the dock upside down until it glows blue, upright until red, upside down until
     purple, upright until yellow. Yellow means the reset started; blinking blue means done.
4. Back up the key the app shows you. It cannot be read back from the ring.

Keep the ring on its charger near the phone for the first sync, which copies its whole history. Close the
official Oura app during syncs; the ring accepts only one Bluetooth link.

<details>
<summary>Where do I find the key of the official app?</summary>

* iPhone: make an unencrypted local backup and read `assa.sqlite` (table `ringconfiguration`, column `auth_key`).
* Rooted Android: `tools/android_oura_key_extract.py` from the [open_oura](https://github.com/Th0rgal/open_oura) project.
</details>

<details>
<summary>If something does not show up</summary>

Open Settings, App, **Data check and log**. It follows your data from the ring to the screen and shows the
step where it stops, with a hint what to do. *Repair* dates and analyses everything already stored again.
The data check contains no health values, so it is safe to share.
</details>

## Your data

The phone and watch apps have no internet permission, so Android itself stops them from sending anything
online. Data leaves the phone only through a backup or export you save, a sync folder you choose, or the
encrypted Bluetooth link to the watch you picked. In the car, what you open or ask for, and the reminders you
leave on, go to Android Auto to be shown and read out. On the Mac, food notes, food photos and Tell Healthbase
notes go to the AI you choose, which can be one that runs on the Mac, or none.
The details are in [SECURITY.md](SECURITY.md).

## Documentation

* [Features](docs/FEATURES.md): everything the phone, watch, car and Mac do
* [Architecture](docs/ARCHITECTURE.md): ring protocol, analysis, the sync folder, the watch link and the car
* [Development](docs/DEVELOPMENT.md): build, test, release
* [Watch app](watch/README.md), [Contributing](CONTRIBUTING.md), [Security and privacy](SECURITY.md)
* [Releases](https://github.com/dylanhru/Healthbase/releases): what changed in each version

## Credits and license

The ring connection, sleep analysis and ring finder come from [Open
Ring](https://github.com/busssard/OpenRing) by busssard. The ring protocol and algorithms build on
[open_oura](https://github.com/Th0rgal/open_oura) and [open_health](https://github.com/Th0rgal/open_health) by
Thomas Marchand, cross checked with [ringverse](https://github.com/ringverse/protocol/blob/main/oura/BLE.md),
[OpenStrap](https://github.com/OpenStrap/protocol), [BrightOura](https://github.com/gi-os/BrightOura) and
Gadgetbridge. The clock on the Screen Time page follows the idea of
[ScreenTime](https://github.com/markusfisch/ScreenTime) by Markus Fisch (no code copied).

MIT license, see [LICENSE](LICENSE) and [NOTICE](NOTICE).
