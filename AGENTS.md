# NEET Tracker: notes for coding agents

Android app (Kotlin, Jetpack Compose, Mochi Compose UI) for one student preparing for NEET.
Two jobs: a daily to-do list with task lists/subtasks and a small progress dashboard (Today), and a 79-chapter NCERT
syllabus grid (Syllabus: rows = chapters in the student's batch order, columns = his own editable progress columns),
plus a home-screen widget for today's to-dos. Package `com.basharat.neet`, app name "NEET Tracker". Current: v0.2.0 (versionCode 2).

Read this file before changing anything. Keep changes small and only do what was asked.

## Build

- Gradle 8.14.3, AGP 8.13.2, Kotlin 2.3.0 (+ Compose compiler plugin), KSP 2.3.15, JDK 17 target (JDK 21 runs Gradle).
- compileSdk 36, targetSdk 35, minSdk 26. Single ABI `arm64-v8a`. Release has R8 on (`isMinifyEnabled = true`,
  `isShrinkResources = false`) and is signed with the local **debug** key for testing.
- `./gradlew :app:assembleRelease` (or `gradle` if there is no wrapper jar) -> `app/build/outputs/apk/release/app-release.apk`.
- **Same signing key every build** (updates must install over the old APK and keep data): the debug key's SHA-256 is
  `f26e157d93c8068b461dce5a45c40d925a23101fe671227dfcd9f9dfe6883a0d`. A copy lives outside the repo at
  `/workspace/tools/debug.keystore`; `gradle-env.sh` restores it to `~/.android/` if missing. Bump `versionCode` each release.
- **Never commit a keystore, `local.properties`, or proxy credentials.** Proxy settings live in `$GRADLE_USER_HOME/gradle.properties`, not in this repo.
- CI: `.github/workflows/build.yml` builds the release APK on GitHub Actions and uploads it as an artifact.

## Libraries (pinned on purpose)

| Library | Version | Note |
|---|---|---|
| Mochi Compose (`mochi-compose`, `mochi-icons`, `mochi-ios`) | JitPack `com.github.feice11.mochi-compose:*:b22d6a5` (main, 12 Dec 2026) | Move to `io.github.feice11:*:0.4.0` when it is on Maven Central. Pre-1.0: read CHANGELOG "Breaking" before bumping. |
| Compose BOM | 2025.04.01 | Mochi's BOM. Mochi's own dependency (Kyant Capsule 2.1.3) pulls Compose UI/foundation up to 1.10.x; that is expected. |
| Room | 2.8.5 (KSP) | Schema JSON exported to `app/schemas/`. |
| Glance | 1.2.0 | Do not move to 1.3 alphas (needs AGP 9.2+ and compileSdk 37). |
| WorkManager | 2.12.0 | Only because Glance depends on it. The app itself no longer schedules work (see Widget). |
| Reorderable (`sh.calvin.reorderable:reorderable`) | 3.1.0 | LazyColumn drag-reorder with auto-scroll, Edit order page only. Mochi's `mochiReorderable` (no auto-scroll) is used for the short Edit columns list. |
| Lifecycle | 2.8.7 requested | ViewModel + `collectAsStateWithLifecycle`. |

There is **no material3** in this app. Do not add it, Material icons, Navigation Compose, Navigation 3, Hilt, or
`glance-material3`.

## Structure

```
app/src/main/java/com/basharat/neet/
  MainActivity.kt          edge-to-edge (mochiEnableEdgeToEdge before super.onCreate), 120 Hz request before
                           setContent, Lucide preload, widget quick-add intent (extra "quickAdd"), arms the midnight
                           alarm, cancels v0.1.0's old WorkManager job, redraws the widget in onStart
  AppGraph.kt              manual DI singleton: Room db, repositories, DayClock, WidgetSync (shared with the widget)
  data/
    Model.kt               enum Subject; enum Stage = the six v0.1.0 stages, now only the default columns + migration map
    DayClock.kt            "today" in the device zone, re-emitted after each local midnight
    TaskRepository.kt      all task + subtask reads/writes (parent auto-complete rules); every write -> WidgetSync
    SyllabusRepository.kt  columns + chapters + ticks -> SyllabusSnapshot; order and column editing
    StudyDayRepository.kt  study days and the streak
    db/                    Room entities, DAOs, NeetDatabase (seeds chapters + default columns in onCreate),
                           Migrations.kt (1 -> 2)
    seed/NcertSyllabus.kt  the 79 NCERT chapters with stable ids
  ui/
    NeetApp.kt             root: MochiIosTheme(glass = false, blur = true), sound off, ProvideBackdrop,
                           ProvideMochiOverscroll, one MochiNavHost (root = NeetPage { MochiTabScaffold(Today, Syllabus) };
                           chapter/<id> and order/<SUBJECT> pushed), one MochiToastHost outside the nav host.
                           Holds the selected subject so the Today dashboard can open a subject in Syllabus.
    common/                Routes (string routes), activity-scoped ViewModel factories
    theme/SubjectColors.kt subject -> iOS system colour (blue, orange, green, pink) and Lucide icon
    theme/Backdrop.kt      animated background (AGSL), shared clock, page veil, NeetPage
    today/                 TodayScreen (dashboard, tasks + lists with subtasks, swipe rows, inline add, keyboard
                           toolbar), TodayViewModel
    syllabus/              SyllabusScreen (subject picker, summary, grid with pinned names + shared horizontal
                           scroll + pinned header), ColumnsSheet (edit columns), EditOrderScreen (batch order),
                           ChapterScreen (one row per column), SyllabusViewModel
  widget/
    TodayWidget.kt         Glance UI of the widget (renderer only) + ToggleTaskAction
    WidgetRenderer.kt      composes the widget in-process (Glance runComposition) and pushes RemoteViews
    TodayWidgetReceiver.kt plain AppWidgetProvider; onUpdate/onOptionsChanged render inside goAsync
    DayChangeReceiver.kt   midnight alarm (inexact AlarmManager), TIME_SET, TIMEZONE_CHANGED, BOOT_COMPLETED,
                           MY_PACKAGE_REPLACED -> redraw + re-arm
    WidgetSync.kt          debounced (300 ms) redraw after app writes
```

## Data model (Room, `neet.db`, version 2)

- `chapter(id PK, subject, classLevel 11|12, ncertNumber, title, sortOrder)`. Seeded once in
  `RoomDatabase.Callback.onCreate` from `NcertSyllabus`. **Ids are permanent** (`phy11_04`, `che12_10`, `bio11_09`).
  Biology ids keep the NCERT book number, so moving a chapter between Botany and Zoology is an `UPDATE` of `subject`,
  never a new id. **`sortOrder` = the chapter's place in its subject's study sequence** (batch order, one list per
  subject; Class 11 and 12 may mix). Default `(classLevel - 11) * 100 + ncertNumber`; Edit order rewrites it 1..n.
  The grid groups consecutive runs of the same class under "Class 11" / "Class 12" headers.
- `progress_column(id PK autoinc, name, position, icon?)`: one shared, editable set for all subjects.
  Defaults ids 1-6 = Read, Notes, PYQs, Rev 1, Rev 2, Mock (`Stage.columnId`). Max 12, at least 1, names <= 16 chars.
- `cell_tick(chapterId, columnId, doneAt)`, PK (chapterId, columnId), FKs -> chapter and progress_column ON DELETE
  CASCADE (deleting a column deletes its ticks). A row = ticked; untick = delete the row.
- `task(id, title, dueEpochDay, completedAt?, createdAt, orderKey, subject?, chapterId?, parentId?)`, FK parentId ->
  task ON DELETE CASCADE. `parentId != null` = subtask (one level only). Rules (TaskRepository): ticking the last open
  subtask completes the parent; unticking a subtask reopens it; ticking a parent ticks all its subtasks; adding a
  subtask to a done parent reopens it; deleting the last open subtask completes the parent.
- `study_day(epochDay PK)`: any task/subtask completion or cell tick marks the local day. Streak = consecutive days
  ending today (or yesterday if nothing yet today).
- Today's list query: top-level tasks due today, or overdue and still open ("From earlier"), or completed since local
  midnight, plus all subtasks of those. Counts (n of m done) count top-level tasks only (a list counts once).
- Progress: chapter = ticks / columns, subject = sum / (chapters x columns), syllabus = sum / (79 x columns).
- Migration 1 -> 2 (`Migrations.kt`): creates progress_column with the 6 defaults, copies stage_tick to cell_tick by
  stage name (keeps doneAt), drops stage_tick, rewrites chapter.sortOrder, rebuilds task with parentId, creates
  study_day and back-fills it. Verified against `schemas/.../2.json` with `work/migration-test/test_migration.py`
  (project workspace). Create statements in Migrations.kt are copied from the exported JSON; keep them in sync.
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
- Design: flat and type-led. No glow, gloss, liquid glass, confetti, entrance animations, or counters rolling up from
  zero on open. One focal point per screen. At most one card layer. The **only** gradient / idle animation is the
  page background (owner asked for it in v0.2.0): `NeetPage` draws it, scaffolds get `background = LocalPageVeil.current`
  and the tab scaffold `Color.Transparent`. Every pushed page must be wrapped in `NeetPage` (pages stay opaque during
  pushes; they share one clock). The background must stay slow, low contrast, paused off-screen (RESUMED only),
  static under reduce motion (`mochiReduceMotion()`) and below API 33. Research: `research/background-research.md`.
- Large font and display size (the owner uses both): every text has a `maxLines` that wraps rather than clips;
  touch targets stay >= 44 dp.
- Syllabus grid geometry: the name column is `NameColumnFraction` (42 %) of the row width, cells are `CellWidth`
  (52 dp). The in-list header, every row and the pinned header use the same geometry and one shared `ScrollState`,
  so their viewports are identical; change them together.
- Timings that are part of the feel: completed task (or auto-completed list) lingers 900 ms before moving to Done;
  widget refresh debounce 300 ms; toasts default 2200 ms. Undo is a tap on the toast (Mochi toasts have no action button).
- Today gestures: tap a task = tick; tap a list header = expand/collapse (ring + n/m shows progress); swipe right =
  Done (lists: Done all); swipe left = Delete and, on open tasks, "Subtask" (turns a task into a list).

## Widget

- **Never call `GlanceAppWidget.update()/updateAll()` and never extend `GlanceAppWidgetReceiver`.** Those run each
  widget in a Glance session that is a WorkManager job; on ColorOS the app is frozen right after the broadcast, so the
  job never ran and v0.1.0's widget stayed on its loading layout (the "widget not working at all" bug).
- Now: `TodayWidgetReceiver` is a plain AppWidgetProvider. Every redraw goes through `WidgetRenderer.renderAll`,
  which reads Room, composes the Glance UI in-process with `runComposition` (sizes from the widget options; Exact
  mode), and calls `AppWidgetManager.updateAppWidget` while the caller still holds the process (goAsync, the
  ActionCallback, or the app). Any failure pushes the static `widget_fallback` layout (also the initialLayout).
- A checkbox tap runs `ToggleTaskAction` (Room write, then renderAll in the same broadcast). Lists show as a header
  with n/m and their open subtasks indented (tickable). The + opens `MainActivity` with extra `quickAdd = true`.
- New day: `DayChangeReceiver` (inexact alarm just after local midnight, re-armed each time; also clock/zone change,
  boot, app update). The app redraws the widget on every `onStart`.
- R8: `proguard-rules.pro` keeps ToggleTaskAction's no-arg constructor (Glance creates it by name) and the receivers.
  Check after a build: `grep -E '^com.basharat.neet.widget' app/build/outputs/mapping/release/mapping.txt` must show
  `ToggleTaskAction -> com.basharat.neet.widget.ToggleTaskAction` and both receivers unrenamed.

## Verifying a change

Compilation is not verification. The owner tests on an OPPO K13 (Android 15, large font, large display size,
120 Hz). Report separately: build result, and what still needs checking on the phone (gestures, transitions, widget).
