<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/banner-dark.png">
    <img src="docs/images/banner-light.png" alt="Finnish. Your NEET prep, one tick at a time." width="720">
  </picture>
</p>

<p align="center">
  A calm Android planner for NEET: today's study tasks and the whole NCERT syllabus, ticked off in one place.
</p>

<p align="center">
  <a href="https://github.com/creepyzzzz/Finnish/releases/latest"><img src="https://img.shields.io/github/v/release/creepyzzzz/Finnish?style=flat-square&label=release&color=5856D6" alt="Latest release"></a>
  <a href="LICENSE"><img src="https://img.shields.io/github/license/creepyzzzz/Finnish?style=flat-square&color=555" alt="License"></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-555?style=flat-square&logo=android&logoColor=white" alt="Android 8.0+">
  <img src="https://img.shields.io/badge/Kotlin-2.3-555?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin 2.3">
  <img src="https://img.shields.io/badge/Jetpack%20Compose-555?style=flat-square&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose">
</p>

<br>

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/screens/today-dark.png">
    <img src="docs/images/screens/today-light.png" alt="Today" width="160">
  </picture>&nbsp;
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/screens/daysheet-dark.png">
    <img src="docs/images/screens/daysheet-light.png" alt="Day sheet" width="160">
  </picture>&nbsp;
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/screens/syllabus-dark.png">
    <img src="docs/images/screens/syllabus-light.png" alt="Syllabus" width="160">
  </picture>&nbsp;
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/screens/chapter-dark.png">
    <img src="docs/images/screens/chapter-light.png" alt="Chapter" width="160">
  </picture>&nbsp;
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/screens/settings-dark.png">
    <img src="docs/images/screens/settings-light.png" alt="Settings" width="160">
  </picture>
</p>

<p align="center"><sub>Today · Day sheet · Syllabus · Chapter · Settings. Sample data, Solid style.</sub></p>

<br>

## Download

Get the latest APK from **[GitHub Releases](https://github.com/creepyzzzz/Finnish/releases/latest)** and open it on your phone.
You may need to allow installs from your browser or file manager once.

After that, Finnish keeps itself up to date: it checks GitHub Releases, downloads the new version and hands it to
Android's installer. You can turn automatic checks off in Settings.

> Release APKs are built for 64-bit ARM phones (`arm64-v8a`), which covers almost every Android phone from the last
> several years.

## Features

**Today**
- A to-do list for the day, with lists of subtasks that count fairly toward your progress.
- Swipe to complete, edit or delete. Long-press to reorder.
- Add tasks from a + button that melts into a sheet. Plan them for any future day, with an optional time and a reminder.
- See your days on a 3D date wheel or a contribution-style day grid. Open any day to review it, or copy what is
  unfinished to Today or Tomorrow.

**Syllabus**
- All 79 NCERT chapters for NEET: Physics 28, Chemistry 19, Botany 17, Zoology 15.
- Six tick columns per subject (NCERT read, Notes, PYQs, Revision 1, Revision 2, Mock test). Rename, add, remove or
  reorder them, and put chapters in your own batch order.
- A progress bar that is a small koi pond. Tap to feed the fish, drag to stir the water.
- A quiet celebration when a subject, or the whole syllabus, reaches 100%.

**On your phone**
- A home-screen widget: tick tasks off and add new ones without opening the app.
- 16 Tickfish app icons, including themed icons on Android 13 and later.
- Liquid Glass, Solid, Thick, Frosted and Tinted surface styles, light and dark themes, and accent colours.
- Careful motion and sound: the badge tick, in-app sounds, optional vibration, and Reduce motion.
- Tickfish, a small fish shaped like a tick, gives a short guided tour on first launch.

**Private by design**
- No account, no ads, no analytics. Everything stays on your device.

## Highlights

<table>
  <tr>
    <td width="33%" valign="top">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/images/highlights/date-wheel-dark.png">
        <img src="docs/images/highlights/date-wheel-light.png" alt="Date wheel">
      </picture>
      <p><b>Date wheel</b><br>Each day fills with how much of it you got done.</p>
    </td>
    <td width="33%" valign="top">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/images/highlights/koi-pond-dark.png">
        <img src="docs/images/highlights/koi-pond-light.png" alt="Koi pond progress bar">
      </picture>
      <p><b>Koi pond</b><br>Your syllabus progress, with real koi swimming in it.</p>
    </td>
    <td width="33%" valign="top">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/images/highlights/badge-tick-dark.png">
        <img src="docs/images/highlights/badge-tick-light.png" alt="Badge ticks">
      </picture>
      <p><b>Badge tick</b><br>Every tick turns into a small badge, with a lift, a turn and a soft landing.</p>
    </td>
  </tr>
</table>

## Requirements

- Android 8.0 (API 26) or later.
- The Liquid Glass style looks its best on Android 13 and later. Android 12 gets a blurred version, older versions a
  solid one.

## Build from source

You need **JDK 17 or 21** and the **Android SDK** with platform 36 and build-tools 36.0.0. Android Studio provides both.

```bash
git clone https://github.com/creepyzzzz/Finnish.git
cd Finnish
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/`. To run it on an x86_64 emulator, add `-Ptest=true`, which also
builds the x86_64 ABI.

Run the unit tests with:

```bash
./gradlew :app:testDebugUnitTest
```

### Release signing

Release builds are signed with a key that lives **outside the repository**. Create a properties file anywhere on
your machine:

```properties
storeFile=/path/to/your-release.jks
storePassword=...
keyAlias=...
keyPassword=...
```

Point the build at it with the Gradle property `finnish.signing` (for example in `~/.gradle/gradle.properties`) or the
environment variable `FINNISH_SIGNING`, then run `./gradlew assembleRelease`. Without it, release builds fall back
to the debug key.

Android only installs an update over an app signed with the same key. A build signed with your own key will not
update an official release (or the other way round), and the in-app updater refuses an APK whose certificate does not
match.

### Screenshots

The README screenshots are rendered on the JVM with [Robolectric](https://robolectric.org) and
[Roborazzi](https://github.com/takahirom/roborazzi), with sample data and no emulator:

```bash
./gradlew :app:recordRoborazziDebug -Pscreenshots --tests '*ReadmeScreenshots*'
```

## Tech stack

- **Kotlin** and **Jetpack Compose**, with no Material components.
- **[Mochi](https://github.com/feice11/mochi-compose)** for the iOS-style UI, motion, glass, sheets and haptics.
- **Room** for tasks and the syllabus, **DataStore** for settings.
- **Glance** for the home-screen widget, **AlarmManager** for reminders.
- **AGSL shaders** for the koi skin and the pond light (Android 13 and later, with a fallback below).
- A small manual dependency graph (`AppGraph`), no DI framework.

## Project structure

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

[AGENTS.md](AGENTS.md) documents the architecture and the reasoning behind it in detail.

## Contributing

Bug reports, ideas and pull requests are welcome. Please read [CONTRIBUTING.md](CONTRIBUTING.md) and the
[Code of Conduct](CODE_OF_CONDUCT.md) first. To report a security issue, see [SECURITY.md](SECURITY.md).

Changes are listed in the [changelog](CHANGELOG.md).

## Acknowledgements

- [Mochi Compose](https://github.com/feice11/mochi-compose) by feice11 (Apache-2.0), the UI library Finnish is built
  on. Some of its components are adapted in this repository.
- [KoiPondEffect](https://github.com/mejdi14/Android-AGSL-Shader-Playground) by Mejdi Hafiene (MIT), the basis of the koi.
- [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass) by Kyant (Apache-2.0), used for the guide's glass.
- [Framework7 Icons](https://github.com/framework7io/framework7-icons) (MIT), the source of the icon glyphs.
- The lens click sound is from [Freesound #516482](https://freesound.org/s/516482/) by khenshom (CC0).

Full notices are in [NOTICE](NOTICE).

## License

Finnish is licensed under the [Apache License 2.0](LICENSE). Copyright 2026 Tariq Mir.

The SF Pro fonts in `app/src/main/res/font/` belong to Apple Inc. They are included under Apple's own licence and
are **not** covered by this project's licence. See [NOTICE](NOTICE).
