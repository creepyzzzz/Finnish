# NEET Tracker: notes for coding agents

Android app (Kotlin, Jetpack Compose, Mochi Compose UI) for one student preparing for NEET.
Two jobs: a daily to-do list (Today) and a 79-chapter NCERT syllabus tracker with 6 stages per chapter (Syllabus),
plus a home-screen widget for today's to-dos. Package `com.basharat.neet`, app name "NEET Tracker".

Read this file before changing anything. Keep changes small and only do what was asked.

## Build

- Gradle 8.14.3, AGP 8.13.2, Kotlin 2.3.0 (+ Compose compiler plugin), KSP 2.3.15, JDK 17 target (JDK 21 runs Gradle).
- compileSdk 36, targetSdk 35, minSdk 26. Single ABI `arm64-v8a`. Release has R8 on (`isMinifyEnabled = true`,
  `isShrinkResources = false`) and is signed with the local **debug** key for testing.
- `./gradlew :app:assembleRelease` (or `gradle` if there is no wrapper jar) -> `app/build/outputs/apk/release/app-release.apk`.
- **Never commit a keystore, `local.properties`, or proxy credentials.** Proxy settings live in `$GRADLE_USER_HOME/gradle.properties`, not in this repo.
- CI: `.github/workflows/build.yml` builds the release APK on GitHub Actions and uploads it as an artifact.

## Libraries (pinned on purpose)

| Library | Version | Note |
|---|---|---|
| Mochi Compose (`mochi-compose`, `mochi-icons`, `mochi-ios`) | JitPack `com.github.feice11.mochi-compose:*:b22d6a5` (main, 12 Dec 2026) | Move to `io.github.feice11:*:0.4.0` when it is on Maven Central. Pre-1.0: read CHANGELOG "Breaking" before bumping. |
| Compose BOM | 2025.04.01 | Mochi's BOM. Mochi's own dependency (Kyant Capsule 2.1.3) pulls Compose UI/foundation up to 1.10.x; that is expected. |
| Room | 2.8.5 (KSP) | Schema JSON exported to `app/schemas/`. |
| Glance | 1.2.0 | Do not move to 1.3 alphas (needs AGP 9.2+ and compileSdk 37). |
| WorkManager | 2.12.0 | Midnight widget refresh. |
| Lifecycle | 2.8.7 requested | ViewModel + `collectAsStateWithLifecycle`. |

There is **no material3** in this app. Do not add it, Material icons, Navigation Compose, Navigation 3, Hilt, or
`glance-material3`.

## Structure

```
app/src/main/java/com/basharat/neet/
  MainActivity.kt          edge-to-edge (mochiEnableEdgeToEdge before super.onCreate), 120 Hz request before
                           setContent, Lucide preload, widget quick-add intent (extra "quickAdd")
  AppGraph.kt              manual DI singleton: Room db, repositories, DayClock, WidgetSync (shared with the widget)
  data/
    Model.kt               enums Subject (PHYSICS, CHEMISTRY, BOTANY, ZOOLOGY) and Stage (6 stages, bit = column)
    DayClock.kt            "today" in the device zone, re-emitted after each local midnight
    TaskRepository.kt      all task reads/writes; every write calls WidgetSync.request()
    SyllabusRepository.kt  chapters + ticks -> ChapterProgress
    db/                    Room entities, DAOs, NeetDatabase (seeds chapters in onCreate)
    seed/NcertSyllabus.kt  the 79 NCERT chapters with stable ids
  ui/
    NeetApp.kt             root: MochiIosTheme(glass = false, blur = true), sound off, ProvideMochiOverscroll,
                           one MochiNavHost (root = MochiTabScaffold with Today/Syllabus; chapter pages pushed),
                           one MochiToastHost outside the nav host
    common/                Routes (string routes), activity-scoped ViewModel factories
    theme/SubjectColors.kt subject -> iOS system colour (blue, orange, green, pink) and Lucide icon
    today/                 TodayScreen (list, swipe rows, inline quick add, keyboard toolbar), TodayViewModel
    syllabus/              SyllabusScreen (subject picker, legend, chapter rows with 6 circles),
                           ChapterScreen (6 large stage rows), SyllabusViewModel
  widget/
    TodayWidget.kt         Glance widget, ToggleTaskAction (writes Room, then updates), TodayWidgetReceiver
    WidgetSync.kt          debounced (300 ms) TodayWidget.updateAll after app writes
    MidnightWorker.kt      one-shot worker at next local midnight, re-enqueues itself; TimeChangeReceiver
```

## Data model (Room, `neet.db`, version 1)

- `chapter(id PK, subject, classLevel 11|12, ncertNumber, title, sortOrder)`. Seeded once in
  `RoomDatabase.Callback.onCreate` from `NcertSyllabus`. **Ids are permanent** (`phy11_04`, `che12_10`, `bio11_09`).
  Biology ids keep the NCERT book number, so moving a chapter between Botany and Zoology is an `UPDATE` of `subject`,
  never a new id.
- `stage_tick(chapterId, stage, doneAt)`, PK (chapterId, stage), FK -> chapter ON DELETE CASCADE. A row = ticked.
  Untick = delete the row. `doneAt` is shown as the date on the chapter page.
- `task(id, title, dueEpochDay, completedAt?, createdAt, orderKey, subject?, chapterId?)`. `completedAt == null` = open.
- Today's list query: due today, or overdue and still open ("From earlier"), or completed since local midnight.
- Progress: chapter = ticks / 6, subject = sum / (chapters x 6), syllabus = sum / 474. All steps weigh the same.
- Enums are stored by `name`: never rename `Subject` or `Stage` constants. Changing the schema means bumping the
  version and adding a `Migration` (never `fallbackToDestructiveMigration`; this is the student's real progress).

## Rules for UI code

- Room is the single source of truth. Screens read `StateFlow`s of immutable `@Immutable` UI models built in
  ViewModels; composables never touch DAOs. Collections in UI models are `ImmutableList`.
- Use Mochi for everything visible: `ui.feice.mochi.basic.Text`, `MochiTheme.textStyles` (+ `.emphasized()` /
  `.prominent()`), `MochiTheme.colorScheme`, `LocalIosPalette` for subject colours, `MochiRoundedRectangle` /
  `MochiCapsule` (never `RoundedCornerShape`), `MochiLucideIcon` (never Material icons or emoji).
- Long screens use `MochiLazyLargeTitleScaffold` / `MochiLazyCompactTitleScaffold` and `mochiListSection`. Never
  `Column + verticalScroll` for a long page, never nest vertical scrollers, never add system-bar insets yourself.
- Navigation is Mochi only: `nav.push(route)`, `nav.push(route, from = sourceKey)` for the card morph
  (`Modifier.mochiNavSource` on the chapter row), `MochiBackButton`. Do not add a `BackHandler`.
  Bar controls that should morph between pages need a stable `navId` and `contentKey`.
- Haptics: Mochi controls fire their own. Custom toggles call `MochiTheme.feedback.toggle(next)` once.
  `haptic.success()` is used only for milestones (chapter, subject, syllabus complete; all of today done).
  Sounds are off (`LocalMochiSoundSpec provides MochiSoundSpec.Off` in `NeetApp`).
- Design: flat and type-led. No gradients, glow, gloss, liquid glass, confetti, entrance animations, idle loops, or
  counters rolling up from zero on open. One focal point per screen. At most one card layer.
- Large font and display size (the owner uses both): every text has a `maxLines` that wraps rather than clips;
  touch targets stay >= 44 dp; the six-circle strip uses equal-weight cells so it shrinks with the screen.
  The legend and the circle strip share `StageStripInset` so the columns line up; change both together.
- Timings that are part of the feel: completed task lingers 900 ms before moving to Done; widget refresh debounce
  300 ms; toasts default 2200 ms. Undo is a tap on the toast (Mochi toasts have no action button).

## Widget

- Passive: it reads Room through `AppGraph.get(context).tasks`. A checkbox tap runs `ToggleTaskAction`
  (Room write, then `TodayWidget().update`). The + opens `MainActivity` with extra `quickAdd = true`, which opens the
  inline quick-add row on Today.
- New day: `MidnightWorker` (unique work, REPLACE) refreshes just after local midnight and re-schedules;
  `TimeChangeReceiver` handles clock and time-zone changes.

## Verifying a change

Compilation is not verification. The owner tests on an OPPO K13 (Android 15, large font, large display size,
120 Hz). Report separately: build result, and what still needs checking on the phone (gestures, transitions, widget).
