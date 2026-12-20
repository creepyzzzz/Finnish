<p align="center">
  <img src="docs/images/icon.png" width="112" alt="Finnish app icon">
</p>

<h1 align="center">Finnish</h1>

<p align="center">
  <b>Your NEET prep, one tick at a time.</b><br>
  A calm Android planner for today's study tasks and the whole NCERT syllabus.
</p>

<p align="center">
  <a href="https://github.com/creepyzzzz/Finnish/releases/latest"><img src="docs/images/download.png" width="248" alt="Download latest APK"></a>
</p>

<p align="center">
  <a href="https://github.com/creepyzzzz/Finnish/releases/latest"><img src="https://img.shields.io/github/v/release/creepyzzzz/Finnish?style=flat-square&label=release&color=5856D6" alt="Latest release"></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B-555?style=flat-square" alt="Android 8.0 or later">
  <a href="LICENSE"><img src="https://img.shields.io/github/license/creepyzzzz/Finnish?style=flat-square&color=555" alt="Apache 2.0 licence"></a>
</p>

<br>

<p align="center">
  <img src="docs/images/screens.png" width="100%" alt="Three screens of Finnish: Today with the date wheel, the Syllabus grid and Settings">
</p>
<p align="center"><sub>Today · Syllabus · Settings</sub></p>

<br>

## Moments

Small things that make ticking off a day feel good. Each clip loops silently here; the link plays it with the app's
own sounds.

### The tick swims free

The day's last tick lifts off its badge, becomes Tickfish and swims home. Today's tile fills, and the day is done.

<img src="docs/media/tick-swims-free.gif" width="340" alt="The last tick of the day turns into a small fish that swims up to today's tile">

[▶ Watch with sound](docs/media/tick-swims-free.mp4)

### The drop

Press Return and the task you typed becomes a drop. It falls into that day's tile, and the tile fills a little.

<img src="docs/media/the-drop.gif" width="300" alt="A typed task turns into a drop that falls from the add sheet into today's tile on the date wheel">

[▶ Watch with sound](docs/media/the-drop.mp4)

### Badge tick

Every tick is a small award: a lift, a turn, a soft landing, and a click right as the tick draws.

<img src="docs/media/badge-tick.gif" width="340" alt="Two tasks ticked off, each badge popping with a little confetti">

[▶ Watch with sound](docs/media/badge-tick.mp4)

### Date wheel

Your days on a wheel that clicks like a camera lens. Each day fills with how much of it you got done.

<img src="docs/media/date-wheel.gif" width="400" alt="The date wheel turning back through past days, the liquid inside each tile sloshing">

[▶ Watch with sound](docs/media/date-wheel.mp4)

### The + sheet

The + button melts into the new-task sheet, and folds back when you close it.

<img src="docs/media/gooey-sheet.gif" width="300" alt="The plus button stretching into the new task sheet">

[▶ Watch with sound](docs/media/gooey-sheet.mp4)

### Koi pond

Syllabus progress is a little pond with real koi. Tap to feed them, drag sideways to stir the water.

<img src="docs/media/koi-pond.gif" width="480" alt="Koi swimming in the progress bar, coming to food and scattering when the water is stirred">

[▶ Watch the clip](docs/media/koi-pond.mp4) <sub>(the pond is silent in the app)</sub>

<br>

## Features

<p align="center">
  <img src="docs/images/screens-more.png" width="64%" alt="A past day opened as a sheet, and a chapter page with its six tick columns">
</p>
<p align="center"><sub>Open any past day · Every chapter, column by column</sub></p>

**Today**
- One list for the day. Lists of subtasks count fairly toward your progress.
- Swipe to complete, edit or delete. Long-press to reorder.
- Plan tasks for any day, with an optional time and reminder.
- Look back on the date wheel or a day grid. Open any day: its tasks work just like Today's.
- Copy some, all or the unfinished tasks of a day to another day.

**Syllabus**
- All 79 NCERT chapters for NEET: Physics 28, Physical 8, Inorganic 4, Organic 7, Zoology 15, Botany 17.
- Six tick columns per subject (NCERT, Notes, PYQs, Revision 1, Revision 2, Mock). Rename, add, remove or reorder
  them, and put chapters in your own batch order.
- Rename chapters, and add your own (a topic your batch teaches on its own) anywhere in the order.
- A quiet celebration when a subject, or the whole syllabus, reaches 100%.

**On your phone**
- A home-screen widget: tick tasks and add new ones without opening the app.
- 16 Tickfish app icons, with themed icons on Android 13 and later.
- Liquid Glass, Solid, Thick, Frosted and Tinted styles, light and dark themes, and accent colours.
- Gentle sounds, optional vibration and Reduce motion.
- A short guided tour from Tickfish on first launch.

**Private by design**
- No account, no ads, no analytics. Everything stays on your phone.

## Install

1. Download the APK from **[the latest release](https://github.com/creepyzzzz/Finnish/releases/latest)**.
2. Open it on your phone. Android may ask you to allow installs from your browser or file manager, once.
3. That's it. Finnish keeps itself up to date from GitHub Releases. You can turn automatic checks off in Settings.

Needs Android 8.0 or later. Liquid Glass looks its best on Android 13+; Android 12 gets a blurred version and older
phones a solid one.

> [!NOTE]
> Release APKs are built for 64-bit ARM (`arm64-v8a`), which covers almost every Android phone from the last
> several years.

## Build from source

You need **JDK 17 or 21** and the **Android SDK** (platform 36, build-tools 36.0.0). Android Studio provides both.

```bash
git clone https://github.com/creepyzzzz/Finnish.git
cd Finnish
./gradlew assembleDebug            # APK in app/build/outputs/apk/debug/
./gradlew :app:testDebugUnitTest   # unit tests
```

Add `-Ptest=true` to also build the x86_64 ABI for an emulator.

<details>
<summary><b>Release signing</b></summary>

<br>

Release builds are signed with a key that lives **outside the repository**. Create a properties file anywhere on
your machine:

```properties
storeFile=/path/to/your-release.jks
storePassword=...
keyAlias=...
keyPassword=...
```

Point the build at it with the Gradle property `finnish.signing` (for example in `~/.gradle/gradle.properties`) or the
environment variable `FINNISH_SIGNING`, then run `./gradlew assembleRelease`. Without it, release builds fall back to
the debug key.

Android only installs an update over an app signed with the same key. A build signed with your own key will not
update an official release (or the other way round), and the in-app updater refuses an APK whose certificate does not
match.

</details>

<details>
<summary><b>Screenshots and clips</b></summary>

<br>

Everything in `docs/` is rendered on the JVM with [Robolectric](https://robolectric.org) and
[Roborazzi](https://github.com/takahirom/roborazzi), from sample data, with no emulator. The clips step the app's
own clock 40 ms per frame and record every sound the app asks for, so they can be scored with the real sound files.

```bash
./gradlew :app:recordRoborazziDebug -Pscreenshots   # screenshots and clip frames
python3 scripts/readme-media.py                      # GIFs and MP4s in docs/media/ (needs ffmpeg and Pillow)
```

</details>

## Tech stack

- **Kotlin** and **Jetpack Compose**, with no Material components.
- **[Mochi](https://github.com/feice11/mochi-compose)** for the iOS-style UI, motion, glass, sheets, sounds and haptics.
- **Room** for tasks and the syllabus, **DataStore** for settings.
- **Glance** for the widget, **AlarmManager** for reminders.
- **AGSL shaders** for the koi and the pond light (Android 13+, with a fallback below).
- A small hand-written dependency graph (`AppGraph`), no DI framework.

<details>
<summary><b>Project structure</b></summary>

<br>

```
app/src/main/java/com/basharat/neet/
├── data/        Room database, repositories, NCERT syllabus seed, settings
├── notify/      task reminders
├── update/      in-app updater (GitHub Releases)
├── widget/      home-screen widget (Glance)
└── ui/
    ├── today/      Today, date wheel, day grid, day sheet, + sheet
    ├── syllabus/   Syllabus grid, chapter page, column and order editing
    ├── settings/   Settings and the app icon picker
    ├── guide/      Tickfish guided tour and tips
    ├── fish/       koi renderer
    ├── components/ shared components (badge tick, swipe rows, reorder, celebration...)
    └── theme/      theme, colours, type
```

[AGENTS.md](AGENTS.md) explains the architecture and the reasoning behind it in detail.

</details>

## Contributing

Bug reports, ideas and pull requests are welcome. Please read [CONTRIBUTING.md](CONTRIBUTING.md) and the
[Code of Conduct](CODE_OF_CONDUCT.md) first. To report a security issue, see [SECURITY.md](SECURITY.md).
Changes are listed in the [changelog](CHANGELOG.md).

## Credits

Finnish stands on the work of these projects:

| Project | Used for | Licence |
| --- | --- | --- |
| [Mochi Compose](https://github.com/feice11/mochi-compose)<br><sub>feice11</sub> | The UI library Finnish is built on, its interface sounds, and adapted components: swipe rows, the reorder code, the wheel | Apache&nbsp;2.0 |
| [KoiPondEffect](https://github.com/mejdi14/Android-AGSL-Shader-Playground)<br><sub>Mejdi Hafiene</sub> | The basis of the koi | MIT |
| [GuideLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)<br><sub>Kyant</sub> | The guide's liquid glass | Apache&nbsp;2.0 |
| [Framework7 Icons](https://github.com/framework7io/framework7-icons)<br><sub>Vladimir Kharlampidi</sub> | The icon glyphs | MIT |
| [Freesound #516482](https://freesound.org/s/516482/)<br><sub>khenshom</sub> | The date wheel's lens click | CC0 |

Full notices are in [NOTICE](NOTICE).

## License

Finnish is licensed under the [Apache License 2.0](LICENSE). Copyright 2026 Tariq Mir.

The SF Pro fonts in `app/src/main/res/font/` belong to Apple Inc. They are included under Apple's own licence and are
**not** covered by this project's licence. See [NOTICE](NOTICE).
