# Finnish (formerly NEET Tracker): notes for coding agents

Android app (Kotlin, Jetpack Compose, Mochi Compose UI) for one student preparing for NEET.
Three tabs: Today, Syllabus, Settings. Two jobs: a daily to-do list of GENERAL tasks with lists/subtasks under a small "3 of 5 done" + recent-days graph
card (Today), and a 79-chapter NCERT syllabus grid (Syllabus: rows = chapters in the student's batch order, columns =
each subject's own editable progress columns), plus a home-screen widget for today's to-dos.
Package `com.finnish.app`, app name "Finnish" (since v0.8.0; "NEET Tracker" before). Current: v0.50.0 (versionCode 64, DB v6).
The owner chose Mochi over the COUI build (`../neet-tracker-coui`) because it looks and feels best on his phone:
keep and build on Mochi's motion (springs, nav morphs, pill tab bar, swipe rows); never regress it.

**Personal app, never publish it:** it bundles Apple's SF Pro fonts, which Apple licenses only for mock-ups of
Apple-platform UI. Do not share the APK, do not add other Apple fonts without asking.

Read this file before changing anything. Keep changes small and only do what was asked.

## Build

- Gradle 8.14.3, AGP 8.13.2, Kotlin 2.3.0 (+ Compose compiler plugin), KSP 2.3.15, JDK 17 target (JDK 21 runs Gradle).
- compileSdk 36, targetSdk 35, minSdk 26. Phone build ABI `arm64-v8a`; `-Ptest=true` adds `x86_64` for the cloud
  emulator and turns on `BuildConfig.DEMO_SEED` (FAKE screenshot data via `am start ... --ez seedDemo true`,
  `data/DemoSeed.kt`; never reachable on the phone build). Release has R8 on (`isMinifyEnabled = true`,
  `isShrinkResources = false`). Signing: see below.
- `./gradlew :app:assembleRelease` (or `gradle` if there is no wrapper jar) -> `app/build/outputs/apk/release/app-release.apk`.
- **Release key (since v0.8.0)**: the old debug key was lost, so v0.8.0 needed one uninstall. The new key lives OUTSIDE
  the repo: `<project workspace>/keys/finnish-release.jks` + `keys/keystore.properties` (storeFile, storePassword,
  keyAlias=finnish, keyPassword). `app/build.gradle.kts` signs release with it when the Gradle property
  `finnish.signing=<path to keystore.properties>` (set in `$GRADLE_USER_HOME/gradle.properties`) or env `FINNISH_SIGNING`
  points at it; otherwise (CI) it falls back to the debug key, so CI APKs do NOT install over the phone build.
  Certificate SHA-256: `f26e157d93c8068b461dce5a45c40d925a23101fe671227dfcd9f9dfe6883a0d` (check with
  `apksigner verify --print-certs`). Every future release must use this key. Bump `versionCode` each release.
- Local toolchain (sandbox is aarch64, 2 cores): `<project workspace>/toolchain/` (JDK 21, SDK platform 36 +
  build-tools 36.0.0 with aarch64 aapt2 via `android.aapt2FromMavenOverride`, truststore for the TLS proxy, `env.sh`,
  `gbuild-bg.sh` = detached Gradle build, poll `gbg.log` / `gbg.done`). A clean release build takes ~9 min.
- **Never commit a keystore, `keystore.properties`, passwords, APKs, `local.properties`, or proxy credentials.** Proxy settings live in `$GRADLE_USER_HOME/gradle.properties`, not in this repo.
- CI: `.github/workflows/build.yml` builds the release APK on GitHub Actions and uploads it as an artifact.

## Libraries (pinned on purpose)

| Library | Version | Note |
|---|---|---|
| Mochi Compose (`mochi-compose`, `mochi-ios`; `mochi-icons`/Lucide dropped in v0.3.0) | JitPack `com.github.feice11.mochi-compose:*:b22d6a5` (main, 12 Dec 2026). Re-checked 14 Dec 2026 for v0.6.0: newest main is `034002c` (docs/README sponsor change only; every source file identical to b22d6a5; `main` is the only branch), so the pin stays b22d6a5 (already built on JitPack). | Move to `io.github.feice11:*:0.4.0` when it is on Maven Central. Pre-1.0: read CHANGELOG "Breaking" before bumping. **v0.21.0: 0.5.0 (Maven Central `io.github.feice11:mochi-compose:0.5.0`) was evaluated and NOT adopted**: 0.4.0 removed the `haptic` + `sound` packages that Mochi's own components (wheels, menus, sheets, large titles, switches...) play their cues through, so sounds could not stay identical. Findings and the upgrade plan: project workspace `research/mochi-050-upgrade.md`. |
| Compose BOM | 2025.04.01 | Mochi's BOM. Mochi's own dependency (Kyant Capsule 2.1.3) pulls Compose UI/foundation up to 1.10.x; that is expected. |
| Room | 2.8.5 (KSP) | Schema JSON exported to `app/schemas/`. |
| Glance | 1.2.0 | Do not move to 1.3 alphas (needs AGP 9.2+ and compileSdk 37). |
| WorkManager | 2.12.0 | Only because Glance depends on it. The app itself no longer schedules work (see Widget). |
| Reorderable (`sh.calvin.reorderable:reorderable`) | 3.1.0 | LazyColumn drag-reorder with auto-scroll, Edit order page only. Mochi's `mochiReorderable` (no auto-scroll) is used for the short Edit columns list. |
| Lifecycle | 2.8.7 requested | ViewModel + `collectAsStateWithLifecycle`. |
| DataStore Preferences | 1.1.7 | Settings only (`data/settings`). Room stays the source of truth for tasks and the syllabus. |

There is **no material3** in this app. Do not add it, Material icons, Navigation Compose, Navigation 3, Hilt, or
`glance-material3`. `src/main/baseline-prof.txt` is a hand-written wildcard profile for the app's own classes
(Mochi, Compose and Room ship their own); replace it with a generated one if a macrobenchmark device is ever set up.

## Look (v0.3.0): iOS native on Mochi

- **Theme** `ui/theme/AppTheme.kt`: `AppTheme` = MochiIosTheme rebuilt with the app accent (same providers:
  LocalIosPalette, LocalMochiControlPalette, LocalMochiLiquidThumbs) + `SfTextStyles` + materials. iOS system surfaces
  only: light white cards on grouped `#F2F2F7`, dark `#1C1C1E` cards on true black `#000000`. Accent = iOS indigo
  `#5856D6` / `#5E5CE6` (blue belongs to Physics). Subjects (light / dark): Physics `#3D8BF2`/`#5AA2FF`,
  Physical `#E8833A`/`#FF9F5A`, Inorganic `#C98A2D`/`#E3B341`, Organic `#D95D39`/`#FF7A59`,
  Zoology `#E8618C`/`#FF7BA3`, Botany `#34B36B`/`#4CCB82`. `LocalAppColors` also
  holds `cellEmpty` (graph) and `quietAction` (grey swipe capsules). Hex values live ONLY in AppTheme.kt, the widget's
  `WidgetColors` and `res/values*/colors.xml`. No gradients and no animated background (the v0.2.0 AGSL drift is gone;
  the owner wants backgrounds later). `NeetPage` = opaque grouped background (pushed pages must stay opaque).
- **Top bar** (v0.4.0): Mochi's large title (shrinks into a small centred title on scroll) over a TRUE progressive
  blur drawn by the app: `ui/components/BarBlur.kt`. Every lazy item that can scroll under a bar has
  `Modifier.barBlur()` on its root and the page is wrapped in `ProvideBarBlur` (band = status bar + 50 dp bar + 4 dp,
  44 dp ramp, radius from the Blur strength setting). Inside the band the item is recorded once, blurred into 3
  RenderEffect levels (r/3, 2r/3, r) and cross-faded with hat-shaped gradient masks summed with BlendMode.Plus, so the
  radius grows toward the top and nothing sharp shows through. Mochi only lays a light TranslucentFade veil (50 % /
  45 %) for title legibility. Why not Mochi's GradientBlur: its API 33+ AGSL pyramid did not blur at all on the Limrun
  emulator (text under the bar stayed sharp) and its 90 % veil read as a plain fade on the phone. Settings: blur off ->
  SolidFade; progressive off -> Mochi Frosted; Android 11 and below -> SolidFade (no blur). New lazy items that pass
  under a bar need `barBlur()` too (Mochi-drawn section headers stay sharp; section card backgrounds are flat, so
  blurring them changes nothing).
- **Settings** (v0.4.0): `data/settings/AppSettings.kt` = one immutable `AppSettings` (defaults = shipped look),
  stored in Preferences DataStore "settings" (enums by name, never rename them), owned at runtime by
  `SettingsController` (AppGraph.settingsController; read once at launch, changes apply next frame, saved 250 ms after
  the last change). `LocalSettings` / `LocalSettingsController` are provided at the top of `NeetApp`. Applied:
  interface size = `LocalDensity` x 0.88 / 0.94 / 1.0 (Regular 0.94 default), font scale = system softened
  (1 + (s-1)/2) unless "Follow system text size", x Text size %; theme/accent/font weight/blur/motion speed (Mochi
  motion tokens' stiffness x speed^2)/reduce motion (`LocalMochiReduceMotion`)/haptics (`MochiHapticSpec`) in
  `AppTheme`; the rest where it is used (TaskLine rows, ProgressCard, ActivityGrid, Syllabus grid, tab bar, menus,
  confetti). UI: `ui/settings/SettingsScreen.kt` (third tab + pushed sub-pages `settings/<SettingsPage>`).
- **Compact defaults** (v0.4.0): iOS proportions at the owner's large display size and font 1.3: Regular interface
  size 0.94, softened font scale, task rows 44 dp min with 8 dp padding, hero numerals 34 / 30 sp, graph cells ~13 dp,
  grid columns 50 dp.
- **Fonts** `ui/theme/Type.kt`: SF Pro subset (`res/font`, 17 cuts, ~0.85 MB, copied from the COUI build). Text cut
  < 20sp, Display >= 20sp, Apple tracking table as em, `Hyphens.Auto` by default (syllabus names and column labels
  override it with `Hyphens.None`). `AppType.numeral()` (Display
  Thin/Light/Ultralight, tabular) for big numbers, `AppType.rounded()` (SF Rounded) for counters ("3/6", "12/168").
- **Icons** `ui/icons/SFIcons.kt` (generated by `work/gen_icons.py` from Framework7 Icons 5.0.5, MIT) + `SFIcon()`.
  `SFIconProvider` (ProvideMochiIcons) gives Mochi's own back/close/check/plus/ellipsis glyphs the same look.
  Tabs show the `*Fill` symbol when selected. Column icons follow the column name (`columnIcon`).
- **Checks** `ui/components/RoundCheck.kt`: Reminders round check (ring -> filled disc + self-drawing tick + pop),
  draw-phase only, snaps under reduce motion. Used for tasks, subtasks, sheet rows, grid cells, chapter page.
- **Confetti** `ui/components/Confetti.kt` (from COUI): `LocalConfetti` provided in NeetApp, `ConfettiOverlay` drawn
  last (above tab bar and toasts, no touch). Today: subtask -> Small, task -> Normal, the tick that finishes the day
  (task or last subtask) -> Strong. Haptics via Mochi (tick / confirm / success). Skipped when system animations are off.

## Structure

```
app/src/main/java/com/basharat/neet/
  MainActivity.kt          edge-to-edge (mochiEnableEdgeToEdge before super.onCreate), 120 Hz request before
                           setContent, widget quick-add intent (extra "quickAdd"), arms the midnight
                           alarm, cancels v0.1.0's old WorkManager job, redraws the widget in onStart
  LauncherActivity.kt      launcher trampoline (v0.8.0): every launcher alias targets it; starts MainActivity, finishes
  AppGraph.kt              manual DI singleton: Room db, repositories, DayClock, WidgetSync (shared with the widget)
  data/
    Model.kt               enum Subject; enum Stage (v1 -> v2 migration map only); DefaultColumns (per-subject seed)
    AppIcons.kt            16 Tickfish launcher icons + AppIconSwitcher (activity-alias switching, v0.8.0)
    DemoSeed.kt            FAKE screenshot data, test build only (BuildConfig.DEMO_SEED)
    DayClock.kt            "today" in the device zone, re-emitted after each local midnight
    TaskRepository.kt      all task + subtask reads/writes (parent auto-complete rules); every write -> WidgetSync
    SyllabusRepository.kt  columns + chapters + ticks -> SyllabusSnapshot; order and column editing
    StudyDayRepository.kt  study days and the streak
    db/                    Room entities, DAOs, NeetDatabase (seeds chapters + default columns in onCreate),
                           Migrations.kt (1 -> 2, 2 -> 3)
    seed/NcertSyllabus.kt  the 79 NCERT chapters with stable ids
  ui/
    NeetApp.kt             root: settings (density, LocalSettings), AppTheme, sound off, ProvideMochiIcons(SFIconProvider),
                           ProvideBackdrop, LocalConfetti, LocalAddSheet, ProvideMochiOverscroll, one MochiNavHost
                           (root = NeetPage { NeetTabScaffold(Today, Syllabus, Settings) }; chapter/<id>, order/<SUBJECT>
                           and settings/<PAGE> pushed), GooeyAddSheet, one MochiToastHost, ConfettiOverlay last.
    NeetTabScaffold.kt     Mochi's MochiTabScaffold rebuilt to pass MochiTabBar's `search` slot: the round + right of the
                           pill (Mochi's own button: same press deform, collapse, hide-on-push). Uses three Mochi internals
                           (MochiTabPageTransition, TabBarLink, LocalTabBarLink) via INVISIBLE_REFERENCE suppression:
                           re-check them when bumping Mochi. Reselect (scroll to top) = `TabReselect { }` per screen.
    settings/              SettingsScreen (tab) + SettingsSubPage (Text & Size, Shapes, Effects, Motion & Haptics,
                           Today, Syllabus, Tab Bar); live PreviewCard.
    common/                Routes (string routes), activity-scoped ViewModel factories
    theme/AppTheme.kt      AppTheme, palette, subjectColor, columnIcon, NeetPage / LocalPageVeil (flat)
    theme/Type.kt          SF fonts, SfTextStyles, AppType
    icons/                 SFIcons (generated), SFIcon, SFIconProvider
    components/            RoundCheck, Confetti, LiquidProgressBar (Syllabus progress), BarBlur, TaskLine, GooSwipeRow, NeetListSection, NeetBarIconDropdown
    today/                 TodayScreen (progress card, tasks + lists with subtasks, quiet swipe rows, inline subtask
                           add, keyboard toolbar), ActivityGraph (ProgressCard: summary + contribution grid),
                           AddTaskSheet (AddTaskContent, the form), GooeyAddSheet (the + -> sheet metaball morph),
                           TodayViewModel (tasks, streak, per-day completions)
    syllabus/              SyllabusScreen (subject picker, "12 / 168" summary, grid with pinned names + shared horizontal
                           scroll + pinned header), ColumnsSheet (edit ONE subject's columns), EditOrderScreen,
                           ChapterScreen (grows out of its row; one row per column), SyllabusViewModel
  widget/
    TodayWidget.kt         Glance UI of the widget (renderer only) + ToggleTaskAction
    WidgetRenderer.kt      composes the widget in-process (Glance runComposition) and pushes RemoteViews
    TodayWidgetReceiver.kt plain AppWidgetProvider; onUpdate/onOptionsChanged render inside goAsync
    DayChangeReceiver.kt   midnight alarm (inexact AlarmManager), TIME_SET, TIMEZONE_CHANGED, BOOT_COMPLETED,
                           MY_PACKAGE_REPLACED -> redraw + re-arm
    WidgetSync.kt          debounced (300 ms) redraw after app writes
    WidgetTicks.kt         v0.25.0: widget-tap batches (rows held in place, redraw beats)
```

## Data model (Room, `neet.db`, version 5 since v0.21.0; see the version sections for 4 and 5)

- `chapter(id PK, subject, classLevel 11|12, ncertNumber, title, sortOrder)`. Seeded once in
  `RoomDatabase.Callback.onCreate` from `NcertSyllabus`. **Ids are permanent** (`phy11_04`, `che12_10`, `bio11_09`).
  Biology ids keep the NCERT book number, so moving a chapter between Botany and Zoology is an `UPDATE` of `subject`,
  never a new id. **`sortOrder` = the chapter's place in its subject's study sequence** (batch order, one list per
  subject; Class 11 and 12 may mix). Default `(classLevel - 11) * 100 + ncertNumber`; Edit order rewrites it 1..n.
  The grid groups consecutive runs of the same class under "Class 11" / "Class 12" headers.
- `progress_column(id PK autoinc, subject, name, position)`: **per subject** since v0.3.0. Fresh-install defaults
  per subject (`DefaultColumns`): NCERT read, Notes, PYQs, Revision 1, Revision 2, Mock test. 1..12 per subject,
  names <= 16 chars.
- `cell_tick(chapterId, columnId, doneAt)`, PK (chapterId, columnId), FKs -> chapter and progress_column ON DELETE
  CASCADE (deleting a column deletes its ticks). A row = ticked; untick = delete the row.
- `task(id, title, dueEpochDay, completedAt?, createdAt, orderKey, parentId?)`: GENERAL daily tasks, never tied to a
  subject or chapter (v0.3.0 dropped `subject` and `chapterId`, and the chapter page's "Add to Today"). FK parentId ->
  task ON DELETE CASCADE. `parentId != null` = subtask (one level only). Rules (TaskRepository): ticking the last open
  subtask completes the parent; unticking a subtask reopens it; ticking a parent ticks all its subtasks; adding a
  subtask to a done parent reopens it; deleting the last open subtask completes the parent.
- `study_day(epochDay PK)`: any task/subtask completion or cell tick marks the local day. Streak = consecutive days
  ending today (or yesterday if nothing yet today).
- Today's list query: top-level tasks due today, or overdue and still open ("From earlier"), or completed since local
  midnight, plus all subtasks of those. Counts (n of m done) count top-level tasks only (a list counts once).
- Progress: chapter = ticks / its subject's columns, subject = sum / (chapters x its columns).
- Contribution graph: `TaskDao.completionsSince` (top-level completedAt) grouped by local day, 26 weeks.
- Migration 1 -> 2 (`Migrations.kt`): creates progress_column with the 6 defaults, copies stage_tick to cell_tick by
  stage name (keeps doneAt), drops stage_tick, rewrites chapter.sortOrder, rebuilds task with parentId, creates
  study_day and back-fills it. Verified against `schemas/.../2.json` with `work/migration-test/test_migration.py`
  (project workspace). Create statements in Migrations.kt are copied from the exported JSON; keep them in sync.
- Migration 2 -> 3 (`V2_TO_V3`): every subject gets its own copy of the shared columns (Physics keeps the old ids,
  other subjects' ticks are re-pointed to their copy, unrenamed short defaults get the new names: Read -> NCERT read,
  Rev 1/2 -> Revision 1/2, Mock -> Mock test; `icon` dropped); task table rebuilt without subject/chapterId.
  Verified with `work/migration-test/test_migration_v3.py` (schema vs 3.json, FK check, tick and cascade checks).
- Enums are stored by `name`: never rename `Subject` or `Stage` constants. Changing the schema means bumping the
  version and adding a `Migration` (never `fallbackToDestructiveMigration`; this is the student's real progress).

## Rules for UI code

- Room is the single source of truth. Screens read `StateFlow`s of immutable `@Immutable` UI models built in
  ViewModels; composables never touch DAOs. Collections in UI models are `ImmutableList`.
- Use Mochi for everything visible: `ui.feice.mochi.basic.Text`, `MochiTheme.textStyles` (+ `.emphasized()` /
  `.prominent()`), `MochiTheme.colorScheme`, `subjectColor()` / `LocalAppColors`, `MochiRoundedRectangle` /
  `MochiCapsule` (never `RoundedCornerShape`), `SFIcon(SFIcons.X)` (never Material icons, Lucide or emoji).
- Long screens use `MochiLazyLargeTitleScaffold` / `MochiLazyCompactTitleScaffold` and `mochiListSection`. Never
  `Column + verticalScroll` for a long page, never nest vertical scrollers, never add system-bar insets yourself.
- Navigation is Mochi only: `nav.push(route)`, `nav.push(route, from = sourceKey)` for the card morph
  (`Modifier.mochiNavSource` on the chapter row), `MochiBackButton`. Do not add a `BackHandler`.
  Bar controls that should morph between pages need a stable `navId` and `contentKey`.
- Haptics: Mochi controls fire their own. Custom toggles call `MochiTheme.feedback.toggle(next)` once; a task tick
  plays the confetti burst's haptic instead (unticks play `toggle(false)`). `haptic.success()` = milestones only
  (chapter / subject / syllabus complete, the Strong burst).
  Sounds are off (`LocalMochiSoundSpec provides MochiSoundSpec.Off` in `NeetApp`).
- Design: flat and type-led, iOS native. No glow, gloss, gradients, or idle animation (owner-requested exceptions: the Syllabus liquid progress bar with its fish since v0.5.0, and the optional Liquid Glass Style since v0.6.0, see below). Default Style is Solid. Motion the owner
  asked for: confetti on ticks, the graph's one-time entrance wave (once per process), today's cell filling and
  pulsing on a tick, springs on progress lines. Everything honours `mochiReduceMotion()`. One focal point per screen,
  at most one card layer. Scaffolds get `background = LocalPageVeil.current` (opaque grouped colour; the progressive
  top-bar blur needs it). Every pushed page is wrapped in `NeetPage`.
- Today has NO ring and NO syllabus numbers. The progress card is the first lazy item: "3 of 5 done" (Display Light
  numeral) + streak, then the graph (weeks as columns, Monday on top, as many weeks as fit at ~15dp a cell; one Canvas;
  tap a day -> caption "Tue, 9 Dec · 4 tasks done"). The + in the tab bar, the "New task" row and the widget's +
  open the gooey sheet (`LocalAddSheet.show()`). Since v0.5.0 there is NO "New task" row: the tab bar + and the
  widget + are the only ways to add. With nothing open, Today shows a calm centred line ("Nothing planned yet / Tap +
  below to add a task", or "All done for today") and no button.
- **Gooey add sheet** (`GooeyAddSheet.kt`): grows out of the tab bar + (`AddButtonAnchor`, window rect taken from the
  icon's parent): top edge spring (0.74, 430) stretches a pill up, bottom edge (0.84, 290) lifts it off through Mochi's
  metaball neck (`drawMochiMetaball`, fuse = 22 dp x proximityFuse), sides (0.8, 230) spread it into the sheet; the form
  fades in, the + turns into an x. Close = x, scrim, back, or drag down; reverse springs. Stiffness x speed^2; snaps
  under reduce motion. Draw phase only. The sheet rests above the tab bar and rides above the keyboard (IME inset read
  in layout). This is the one place with a `BackHandler` (an overlay, not navigation).
- **Overflow menu** (Syllabus ···): Mochi's own iOS 26 menu `MochiIconDropdown` (its "Select list" demo): Cover = the
  ··· morphs into the menu, press-and-slide-to-select, iOS item layout. Settings "Menus open" / "Open with" switch
  Cover/Detach and Press/LongPress. Settings pickers use `MochiListPickerRow` (same menu).
- Swipe actions are quiet: grey `quietAction` capsules with a red trash / indigo glyph; only "Done" is filled.
- Enter saves: sheet title Return = save and stay open for the next task; subtask Return = next subtask (empty =
  save); inline subtask Return = save and keep focus (empty = close). A typed '\n' is treated as Return.
- The + lives in the tab bar since v0.4.0 (MochiTabBar's own trailing circle, see NeetTabScaffold). The floating pill
  and its animations are Mochi's, untouched.
- **Shrink while scrolling** (fixed in v0.5.0): NeetTabScaffold ALWAYS passes the same `MochiTabBarScrollBehavior` to
  MochiTabBar, setting on or off; the setting only decides whether the pages feed it scroll (`nestedScroll`), and
  turning it off calls `expand()`. Never pass `null` first and a behaviour later: MochiTabBar captures it once in a
  `remember { derivedStateOf }` (showCollapsed), so in v0.4.0 (setting default off) the pill shrank while its tab
  labels stayed drawn at full width and the + slid over them.
- Large font and display size (the owner uses both): every text has a `maxLines` that wraps rather than clips;
  touch targets stay >= 44 dp.
- **Syllabus rows (v0.5.0, stacked)**: each chapter row is two lines in its card: number (fixed width = 13sp x 2.2),
  name (body, max 2 lines, `Hyphens.None` + `LineBreak.Heading` = balanced breaks, never hyphenated) and "3/6"
  (tabular) on top; the subject's ticks in ONE row underneath, starting under the name (`tickInset()` = row padding +
  number width), each tick a 26 dp RoundCheck (24/26/28 = "Tick size" setting, `GridCell.tick`; enum names kept for
  storage) in a 44 dp touch target, cells sharing the width equally (`weight(1f)`). Why: at the owner's large display
  size the phone is ~350 dp wide; a name column plus six 44 dp cells side by side cannot fit (v0.4.0 squeezed names
  to 3 hyphenated lines, wrapped headers and cut the 4th circle). Stacked, all 6 fit with no sideways scroll. Only when
  a subject has so many custom columns that a cell would be < 40 dp (`MinCell`, decided from the in-list header's
  measured strip width) do the header, every row and the pinned header switch to ONE shared horizontal scroll
  (`remember(subject) { ScrollState }`) of 44 dp cells with edge fades; change those three together.
  Column headers are short single-line labels (`shortColumnLabel`: NCERT, Notes, PYQ, Rev 1, Rev 2, Mock; custom names
  -> first word <= 6 chars or 5 chars + ellipsis), auto-shrinking to 72 %; tap or long-press one shows the full name
  in a toast; the full name is also the label's content description. The "Chapter names" width setting is gone
  (the `nameColumn` key is still stored but unused).
  The pinned header's visibility is a `derivedStateOf` over the list's layout info (never onGloballyPositioned ->
  state, which recomposed the screen every scroll frame in v0.2.0); it fades/drops in on a spring.
  Pressing a chapter name lights the whole row (`RowHighlight` IndicationNodeFactory, draw phase).
- Timings that are part of the feel: completed task (or auto-completed list) lingers 900 ms before moving to Done;
  widget refresh debounce 300 ms; toasts default 2200 ms. Undo is a tap on the toast (Mochi toasts have no action button).
- Today gestures: tap a task = tick (confetti); tap a list header = expand/collapse (ring + n/m shows progress;
  a finished list shows a ticked RoundCheck); swipe right = Done (lists: Done all); swipe left = Delete and, on open
  tasks, "Subtask" (turns a task into a list).

## Liquid progress bar (v0.5.0)

- `ui/components/LiquidProgressBar.kt`, under the Syllabus "12 / 168" readout. Based on Mochi's 调整条
  `MochiIntensitySlider` track (capsule, 10 % trough + hairline, drifting particles) but read-only (no thumb) and
  tinted with the subject colour (a gentle 2-stop shade of it; colour animates 420 ms on a subject switch).
- Liquid: the leading edge is two sine waves plus a lean from a damped slosh oscillator (1.3 Hz, zeta 0.22) kicked on
  every value change; the level moves on a spring (stiffness 70 x speed^2). Near 100 % the surface is pushed past the
  end so a full tank is really full. Bubbles rise inside the fill; a light meniscus line marks the surface.
- Fish: 4 flat silhouettes (oval + wagging triangle tail + white eye, the subject colour darkened) drawn in the same
  draw block, each with its own depth, speed and bob; they turn smoothly at the ends (scaleX passes through 0) and now
  and then mid-tank. Their swim range stays clear of the start cap and of the leaning, waving surface; in a narrow
  fill they shrink to 60 % and then fade out one by one (none below ~2 fish lengths, so 0-5 % has no fish). 0 % = empty
  trough, nothing animates. Reaching 100 % on the same subject = 1.8 s celebration (fish hop and speed up, bubbles
  rush); a subject switch never celebrates. The first value after load snaps (no slosh on every screen open).
- Battery: one frame loop (`withFrameNanos`, x Speed setting) that runs only while Reduce motion is off, the app is
  RESUMED, the bar is in the window, its nav entry is not covered or moving (Mochi internals `LocalMochiNavigator` /
  `LocalMochiNavEntry` / `isMovingOrCovered`, INVISIBLE_REFERENCE like NeetTabScaffold), and there is liquid or a
  slosh / celebration still settling. Inactive tabs and scrolled-away lazy items are disposed anyway. Only a frame
  counter read in the draw phase changes per frame (no recomposition). Reduce motion = still fill, no fish, no
  bubbles moving. Settings > Effects > "Fish in progress bar" (`progressFish`, default on). RTL: drawing mirrored.
  Semantics: "Physics progress, 12 percent" + progressBarRangeInfo.

## Widget

- **Never call `GlanceAppWidget.update()/updateAll()` and never extend `GlanceAppWidgetReceiver`.** Those run each
  widget in a Glance session that is a WorkManager job; on ColorOS the app is frozen right after the broadcast, so the
  job never ran and v0.1.0's widget stayed on its loading layout (the "widget not working at all" bug).
- Now: `TodayWidgetReceiver` is a plain AppWidgetProvider. Every redraw goes through `WidgetRenderer.renderAll`,
  which reads Room, composes the Glance UI in-process with `runComposition` (sizes from the widget options; Exact
  mode), and calls `AppWidgetManager.updateAppWidget` while the caller still holds the process (goAsync, the
  ActionCallback, or the app). Any failure pushes the static `widget_fallback` layout (also the initialLayout).
- Widget look (v0.3.0, from the COUI build): iOS round rings (`ic_widget_circle`), a filled indigo + circle
  (`ic_widget_plus`), colours in `WidgetColors` matching AppTheme. Tapping a row ticks it.
- **v0.26.0: never put tickable rows in a Glance LazyColumn / collection.** Glance sends collection-item actions
  through its ActionTrampolineActivity (an activity launch: ColorOS played its app-open animation on every tick).
  Rows are a plain Column (`WidgetFit` decides how many fit, then "+ N more" opens the app); ticks are direct
  broadcasts. `WidgetRowsGen` flips the rows' structure when their order changes (see v0.26.0 changes).
- **v0.26.2: never call `setRemoteAdapter` / `setPendingIntentTemplate` on a nested RemoteViews** (one placed with
  Glance `AndroidRemoteViews` / `addView`). Async-inflating launchers (ColorOS 15) drop them: blank list. They go on
  the per-size ROOT RemoteViews in `WidgetRenderer.composeViews` (`WidgetList.attach`); the content reports the list
  it placed through `WidgetListSlot`. Picker preview: `layout/widget_preview.xml` + `widget_preview_image.png`
  (regenerate with `-Pscreenshots --tests '*WidgetPreviewImage*'`, copy from `app/build/widget-preview/`).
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

## v0.6.0 additions

- **Style** (Settings > Appearance, `AppSettings.style: SurfaceStyle` Solid | Glass | Thick | Frosted | Tinted, plus
  `glassAdaptive`): `glassFor()` in AppTheme maps it to Mochi's `MochiGlass` (Regular / Thick / Frosted style, Tinted =
  Regular with the accent at 22 %, `adaptive` = Mochi's light/dark flip) and `mochiGlassMaterials(glass, scrollEdge)`
  (bars, bar buttons, sheets = the glass; menus and alerts = Thick, Frosted keeps Frosted: Mochi's rule). Applied by Mochi
  itself to every floating surface: tab bar pill and its + (NeetTabScaffold passes `material` + a bottom-strip
  `rememberMochiBackdrop` / `mochiBottomBackdropSource`, same as MochiTabScaffold), top-bar buttons (···, back), the
  ··· menu and list pickers, MochiSheet (Edit columns), dialogs. Fallbacks are Mochi's: AGSL glass on Android 13+,
  system blur + colour matrix on 12, opaque `fallbackColor` on 11 and below. Our gooey add sheet has no live
  refraction: with glass it uses Mochi's glass fallback face at >= 97 % opacity (it does not blur what is behind).
  Content cards stay solid (Mochi: glass cannot sample content that contains itself). Live switch, persisted.
- **Card corners everywhere**: `ui/components/NeetListSection.kt` = Mochi's `mochiListSection` / `MochiListCard` /
  `MochiListSection` re-implemented on Mochi's internal `ListCardImpl` (INVISIBLE_REFERENCE; re-check `ListCardImpl`,
  `SectionSegmentLink`, `SectionRowType` when bumping Mochi) with the corner from Settings > Shapes > Cards
  (`cardCorner()` / `cardShape()`). Never use Mochi's list section/card directly again (their 26 dp corner is a
  constant). Also: Edit order rows, the chapter row's nav-morph source corner, ProgressCard, Settings preview.
  Known gap: Mochi's pressed-row highlight inside the first/last row is drawn with its own 26 dp corner.
- **Gooey swipe actions**: `ui/components/GooSwipeRow.kt` = Mochi's MochiSwipeRow (Apache-2.0, header kept) with the
  capsules drawn as a metaball chain (`drawMochiMetaball`): the capsule nearest the row is pulled out of the row's edge
  through a neck that pinches off just before fully open (haptic LiquidPinchOff; LiquidCoalesce when it rejoins), and
  on a full swipe the first capsule swallows its neighbours through necks and splits back. Reduce motion = plain
  capsules. Gestures, full swipe, rubber band, one-open-row and a11y actions are Mochi's, untouched. Used by Today
  tasks/lists/subtasks and Edit columns. Delete capsule = quiet grey tinted 14 % red, Subtask 12 % accent, Done = accent.
- **Tab icon motion** (`ui/components/TabIconMotion.kt`): one spring (damping 0.52, stiffness 240 x speed^2) per tab,
  restarted on select, read only in the draw phase so every copy Mochi's bar draws (settled, cross-fade, collapsed
  circle) plays the same frame: Today = checklist wipes in (reading order, RTL aware) with a pop, Syllabus = book swings
  open in 3D (rotationY 80 -> 0), Settings = gear turns a quarter. On top of Mochi's own select bounce. Reduce motion snaps.
- **Fish** (LiquidProgressBar): bar 30 dp. Six fish, species per subject from 8 home-aquarium species drawn in code
  (no external art, so no licence): neon tetra, guppy, betta, clownfish, angelfish, goldfish, zebra danio, black molly.
  Each fish is built every frame in fish-length units: body contour with a travelling wave (bigger toward the tail),
  forked / round / fan / veil tail beating behind the wave, dorsal/anal fins trailing it, fluttering pectoral fin,
  species pattern clipped to the body, eye, soft contact shadow; speed surges and darts, tail beat follows speed,
  depth drifts slowly (lower = slightly smaller and softer), the odd bubble from a mouth. All prior rules kept.
- **Syllabus header** (v0.6.0): the first "Class 11" heading comes before the column labels (labels sit right on the
  card); later class headings stay section headers. The pinned labels have no card and no dot: they sit on the blur
  (v0.7.0: see below; v0.6.0 used a fixed `extraBand = 40.dp` and a 0.86 veil that read as solid). Tick strips and labels in
  scrolling mode use Mochi's `mochiScrollFadeMask(scroll, 14.dp, vertical = false)` (20 dp before v0.7.0) (a real alpha mask; it only shows
  on a side that has more to scroll, so 6 equal columns that fit are never faded).
- **Haptics** (Mochi `MochiTheme.feedback`, all governed by the Haptics switch and Strength via `MochiHapticSpec`):
  Mochi controls already fire their own (tab bar select tick, segmented, slider micro ticks and ends, stepper,
  switches, menu open / slide-over items, sheet detents, Mochi reorder, swipe threshold, overscroll edges, toasts).
  Added: gooey sheet open (Rise 0.8) / close (Settle 0.6), swipe goo pinch-off / coalesce (0.5). Ticks: on = ToggleOn
  via the confetti tier, off = ToggleOff (lighter); milestones = success.
- **Mochi blur re-check (v0.6.0)**: Mochi's blur code is unchanged since b22d6a5 (newest main 034002c is docs only).
  Test build: `am start ... --es edgeStyle GradientBlur` now also switches OUR BarBlur off (DebugEdgeStyle), so Mochi's
  GradientBlur is seen alone. On the Limrun emulator (API 35, x86_64) chapter titles and tick rings under the bar stayed
  sharp with only Mochi's veil, so BarBlur stays (`--es edgeStyle none` restores ours). Re-test on a real API 33+ GPU
  before switching.
- **Swipe capsule content** (v0.7.0): icon only, centred, scaled down to fit the capsule with 5 dp around it at any
  row height / text size; the label is the capsule's content description and the row's a11y action (v0.6.0 stacked
  icon over label, which overlapped the capsule on the phone).
- Mochi analysis, adopted vs suggested, and the settings coverage table: `research/mochi-v6-analysis.md` (project
  workspace).

## v0.7.0 changes (14 Dec 2026)

- **Pinned column labels are part of the top-bar blur** (SyllabusScreen `PinnedHeader`, BarBlur `BarBlurExtra`): the
  Syllabus passes `ProvideBarBlur(extra = BarBlurExtra(progress = pinned show spring, heightPx = measured strip height,
  tail = 6 dp, ramp = 30 dp))`. While the strip shows, the blur band reaches strip bottom + 6 dp and its ramp shortens
  from 44 to 30 dp, so the bar's blur continues at full strength behind the labels and fades out in the strip's 14 dp
  bottom padding; both lambdas are read in the draw phase (no recomposition). The strip's veil only continues Mochi's
  TranslucentFade veil (its alpha at the bar edge, fill x 10 dp / (bar + 10 dp), thinning to 0); with the own blur off
  (or Android 11-) it keeps a solid page-colour veil that continues the SolidFade bar. PinnedHeader is drawn OUTSIDE
  ProvideBarBlur, so it decides blur on/off from `ownProgressiveBlur()` + DebugEdgeStyle, never from LocalBarBlur
  (reading LocalBarBlur there was the round-1 bug: null -> solid veil).
  Labels when pinned = vibrancy: `onSurface` at 84 % (light) / 92 % (dark), weight = footnote weight + 200 (so the Font
  weight setting still applies). In-list header labels unchanged (secondary colour, Medium).
  Known gap: Mochi's hairline row dividers are drawn by the card (ListCardImpl), outside each row's barBlur, so they stay
  sharp under the bar and the labels. Blurring the whole segment instead was tried in v0.7.0 and REVERTED: the card
  draws outside the item bounds (coverSpacing), so the recorded layer clipped it into hard-edged rectangles.
- **Swipe goo is plain paths** (GooSwipeRow): capsules = drawRoundRect, necks = the classic two-circle metaball bridge
  (`gooNeck`, cubic path, horizontal gradient between the two colours, thins to nothing as the gap reaches `reach`).
  Mochi's `drawMochiMetaball` renderer is no longer used: on the owner's phone (Android 15 GPU) its two-colour pass made
  the trailing (swipe-left) capsules vanish while right swipe worked; the emulator never showed it. Same tether (row edge
  bump + neck pinching off at 55-95 % open), same full-swipe swallow (necks only while armT > 0). Gestures untouched.
- **Top-bar ··· is glass**: `ui/components/NeetBarIconDropdown.kt` = Mochi's MochiBarIconDropdown (barGlass +
  LocalBarControlGlass + BarFlex + barShape, INVISIBLE_REFERENCE) plus a `behavior` parameter. A bare
  MochiIconDropdown is never glass. Other top-bar buttons checked: MochiBackButton (Chapter page, Settings sub-pages,
  Edit order) and MochiBarIconButton (Edit columns sheet, add sheet) already use Mochi's bar glass.

## v0.8.0 changes (14 Dec 2026)

- **Name "Finnish"** (`app_name`; Settings footer). Icon = Tickfish (a checkmark that is also a fish).
- **App icon picker** (Settings > Appearance > App Icon, `ui/settings/AppIconPage.kt`): 16 icons in 5 groups (Theme,
  Pose, Style, Season, Mode), `data/AppIcons.kt`. Each icon = adaptive `@mipmap/ic_tf_<key>` (+ `_round`), layers
  `@drawable/ic_tf_<key>_bg/_fg/_mono` (monochrome = Android 13 themed icons), legacy webp mipmaps for completeness.
  The picker draws tiles from the same bg/fg layers. Setting key `appIcon` (`AppIcon.key`, never rename keys).
- **How switching works (do not change without re-reading this)**:
  - Manifest: `.LauncherActivity` (Theme.NoDisplay, own taskAffinity `com.basharat.neet.launcher`, noHistory,
    excludeFromRecents) + 16 `<activity-alias android:name=".icon.<Alias>" android:targetActivity=".LauncherActivity">`
    with MAIN/LAUNCHER filters. Only `.icon.Classic` is `enabled="true"`; MainActivity has NO launcher filter (no
    duplicate icon) and stays exported (widget + shell intents start it by class).
  - Why the trampoline: with aliases pointing at MainActivity the task is rooted in the alias, and disabling it (icon
    switch) makes Android finish the task ~1 s later even with DONT_KILL_APP (measured: expo/exact issue #1586).
    With the trampoline the task root is always MainActivity. Verified on the Limrun emulator (API 35): switching
    keeps the same task, process and screen.
  - `AppIconSwitcher.request()` runs every switch on one background thread, last tap wins, enables the target first
    and disables the others only once it is enabled (never zero icons; rapid taps tested). `ensureSingle()` runs at
    launch (AppGraph.settingsController) and repairs "none / two enabled"; the enabled alias wins over DataStore.
  - LauncherActivity asks for the plain-colour splash (Android 13+) when the launching alias is not Classic, because
    MainActivity's splash would show the application icon (Classic). MainActivity sets the Recents task icon to the
    chosen icon (`applyTaskDescription`), and AppIconPage updates it on a switch.
  - **NEVER rename or remove an alias** in a later version: Android keeps each alias's enabled state, so an update
    that drops the chosen alias (Classic being explicitly disabled) leaves the app with no launcher icon.
  - Reset all settings keeps the app icon (it is launcher state).
- Launcher redraw can take a few seconds; some launchers drop a home-screen shortcut whose alias was disabled and add
  the new one (Lawnchair on the emulator removed/re-added it). The widget is unaffected (it names its receiver).
- Not yet checked on the OPPO K13 / ColorOS launcher: icon switch behaviour there, themed (monochrome) icons.

## v0.9.0 changes (15 Dec 2026)

- **Guide** (`ui/guide/`): `Guide.kt` = `GuideController` (targets by id, kept as LayoutCoordinates/providers, never
  state), `GuideBus` (process-wide `Signal`s fired by the real components: Swiped, MenuOpened, LabelHeld, AddOpened,
  TankTapped, CellTicked), `Targets`, `GuideBlocker(key, active)` (sheets, menus, dialogs, celebration hide the guide
  and hold tips). `GuideHost.kt` = first-run story led by Tickfish (`Tickfish.kt` renderer): Welcome, 9 counted beats
  (Tick and Swipe are practice cards with the real `TaskLine`/`GooSwipeRow`; the rest are spring-morphing spotlights
  on the real UI, which stays usable), Finale (Add the widget = `requestPinAppWidget`). Each beat completes on the
  real gesture. Replay: Settings > Help > Replay the guide. Tab-bar targets come from `NeetTabScaffold.tabTargets`
  ("tab0".."tab2" = equal shares of the pill, height taken from the round +; "add" = the +).
- **Guide look (test pass)**: Tickfish is drawn in its own Canvas ABOVE the step card; welcome/finale veil is fully
  opaque; spotlight dim 0.36 light / 0.72 dark; dark step cards get a 0.5 dp white 16 % hairline; the card is opaque
  within the first third of its enter spring; buttons are "Next" (every beat) and "Skip tour". While the story runs,
  Syllabus scrolls itself to the top (its targets are the first chapter's ticks, the tank and the in-list labels).
- **Tips** (`Tips.kt`, TipKit rules): 5 tips (Swipe, Add, Tank, Labels, Menu), each shown once, at most one a day,
  never on the guide's day, only when the target is on screen and nothing else is up; retire on use even unseen
  (`tipsDone` bits, `tipDay`, `guideDay` in AppSettings). Tab-bar targets (+) skip the bottom-margin check (before
  this the Add tip could never show). Settings > Reset tips. Test build only: `--es tipsTest reset` (guide done
  yesterday, no tips seen) and `--es tipsTest nextDay` (pretend the last tip was yesterday); use
  `am start --activity-single-top` so the running activity gets the intent.
- **100 % celebration** (`ui/components/Celebration.kt`, `LocalCelebration`, `CelebrationWatcher`): subject and
  whole-syllabus moments (liquid rise, fish school, Tickfish, typographic reveal, crafted haptic score); opaque
  backdrop; the counter rolls 88 -> 100 (never shows 0). Setting `celebrate`; `celebrated` bits stop repeats; a tap
  on a full tank replays it; Effects > Play it now previews it. Test build only: `--es seedAlmost PHYSICS|...|ALL`
  ticks everything but one cell.
- **Settings**: previews on Effects (real tank + confetti), Motion (spring knob + haptic), Style (one large live
  preview: content drifting under a tab bar and + drawn in the chosen style, cross-fading) + the five style tiles;
  "Adaptive glass" switch (was "Glass adapts to what's behind", clipped). Reset all settings keeps app icon, guide,
  tips and celebration state (`AppSettings.keepState()`).
- Syllabus: Mochi `mochiScrollIndicator` (press-and-hold the bar to drag).
- **Signing (as built for v0.9.0)**: `FINNISH_SIGNING=<outside the repo>/finnish-signing.properties` points at
  `<outside the repo>/debug.keystore` (alias androiddebugkey, SHA-256 f26e157d...883a0d). That is NOT the
  2680a031... key the v0.8.0 section names (its `keys/` folder is not in the workspace). Check which certificate is
  on the phone before installing; a mismatch means one more uninstall.
- Known: a label long-press did not scroll the list at rest on the emulator (top or scrolled, in-list or pinned
  labels); 3-6 px shifts were seen only while guide beats changed. Not fully explained; watch for it on the phone.

## v0.10.0 changes (15 Dec 2026)

- **Realistic koi everywhere fish move** (`ui/fish/Koi.kt`, `KoiFish`): ported from KoiPondEffect.kt in
  mejdi14/Android-AGSL-Shader-Playground (MIT; the full notice is kept at the top of Koi.kt, credit line at the bottom of
  Settings > Advanced). Spine of 12 circle nodes -> Catmull-Rom outline -> one triangle mesh (body, forked tail, 2
  pectoral, 2 ventral, dorsal) drawn with `Canvas.drawVertices` and an AGSL fBm skin shader; varieties Kohaku,
  Taisho Sanke, Showa, Yamabuki Ogon, Tancho. Differences from the original: the spine is posed analytically
  (`pose(head, heading, length, phase, swim, turn, tick, wag)`) instead of a pond simulation; `uHi` tints the markings
  (subject colour), `uReveal` draws the fish in tail first, `uEye` scales the eyes. One shared RuntimeShader per process
  (`KoiShaders`; each draw records its own uniforms). Below Android 13 (or test build `--ez koiFallback true`) a Path
  fallback draws a flat koi with blob markings.
- **Fin seam fix**: paired fins have a wide root buried at 30 % of the body radius and are drawn BEFORE the body (index
  order: fins, body, dorsal), and the shader no longer fades the fin root, so no joint shows while they flap.
- **Tickfish is a straight living fish** (`ui/guide/Tickfish.kt`, same `TickfishRenderer` API; head still points
  `TickfishHeading`): a Kohaku koi with markings in the colour passed in. `Pose.tick` 0..1 bends the spine at the waist by
  `KoiFish.TICK_BEND` (1.826 rad, from the icon's two strokes) into the checkmark; `tickPulse(age)` = bend, hold, relax.
  Used at: the celebration climax (TickAt 1.88 s, hold 0.85 s), every finished guide step and the finale (StorySim hop /
  flip), a used tip. Default and reduce motion = straight. Never leave it bent.
- **Progress bar / Settings tank fish**: 6 koi (natural colours, varieties per subject), seen from above, turning by
  swinging round in a curve (heading from `fishFace`, `turnSide`), FishLength 0.68 x bar height, soft shadow.
- **Celebration**: the school is koi tinted with the subject colour(s), lining up along the straight Tickfish; text is
  now three calm lines: subject name (body semibold, subject colour, no caps), 100% (72 sp Thin, rolls from 88), one
  fact line ("28 chapters complete" / "All 79 chapters complete" / "Preview"), quiet footnote hint. Animations kept.
- Not tested on a device or emulator (Tariq tests on his phone). Watch: fish size/contrast in the bar, the tick bend
  shape, fallback path on Android 12 and below (never seen).

## v0.11.0 changes (15 Dec 2026)

- **Swipe right to undo** (TodayScreen `undoAction`): a finished task, a finished list, or a ticked subtask shows a
  quiet grey capsule with an accent `ArrowCounterclockwise` ("Not done") on swipe right (GooSwipeRow goo + Mochi's
  untick haptic `toggle(false)`). Task = untick. List = reopen every subtask (`TodayViewModel.reopen`) with a toast
  "List reopened. Tap to undo" (undo ticks the list again). Subtask = untick (the row stays; reopens its list).
- **Subtask-weighted progress** (`data/DayProgress.kt`): a plain task counts 0 or 1, a list of N counts done/N
  (10 subtasks, 5 done = 0.5). Used by the Today header ("1.5 of 3 done", MochiCounterText rolls tenths), today's grid
  cell fill, the date wheel, the grid captions ("2.5 tasks done") and the widget ("1.5 of 3", `widget_count` is now
  `%1$s of %2$d`). History: `TaskDao.progressRowsSince` + `DayProgress.history` (counts = plain tasks 1 + each subtask
  1/N on the day it was ticked; fractions = how much of each day's list got done). `ActivityUi.counts` is Float now.
  Streak is unchanged (study days). "N of M" `doneCount` (fully done) still drives allDone / confetti tiers.
- **Press highlight takes the card's shape** (NeetListSection `CardClip` / `LocalCardClip`, TaskLine `RowHighlight`):
  every neetListSection segment and NeetListCard publishes its shape + coordinates; RowHighlight clips its overlay to
  the card outline translated to the row, so a first/last row's highlight has the card's corners (Today task rows,
  Syllabus chapter rows, anything using RowHighlight). Mochi's own rows (Settings) were already clipped by the card
  on press; their highlight still uses Mochi's fixed 26 dp corner inside our card corner (tiny mismatch unless the
  Cards corner setting is 26).
- **Date wheel** (Settings > Today > Progress view: Day grid (default) | Date wheel; `AppSettings.progressUi`, key
  `progressUi`, enum `ProgressUi`, never rename). Files: `ui/today/DayWheel.kt` (gestures/settle adapted from Mochi's
  WheelColumn, Apache-2.0 header), `DayWheelGeometry.kt` (from Mochi WheelGeometry), `GravitySource.kt`,
  `LensClick.kt`, `res/raw/lens_tick_0..2.wav`. One Canvas, offset read in the draw phase only. 7 visible days on a
  vertical cylinder (θmax 80°), each card drawn through a true perspective matrix (`Matrix.setPolyToPoly` of the card's
  4 projected corners, pinhole camera 3 R), centre bulge +14 % (relaxes at speed) with neighbours pushed aside, far
  cards drawn first. Range = the 26-week history ending today (land on today at most; 3 upcoming days drawn dimmed).
  Physics: 1:1 drag, CONFLATED snapTo channel, VelocityTracker, iOS rubber band (0.55), exponentialDecay(0.9)
  projection, flick > 400 dp/s moves at least one day, one critically damped spring (ζ 1, k 220) from the release
  velocity, Mochi's edge velocity cap + boundary haptic, tap a side card to go there. Drag is claimed only after
  horizontal slop and consumed (vertical scrolls the page). Per day crossed: Mochi `wheelTick` haptic + lens click.
  Liquid: fill = that day's fraction (today springs to the live value); one shared surface slope from the gravity
  sensor (low-pass, display-rotation aware, fades to level when the phone lies flat) plus the wheel's acceleration
  (liquid lags a fling), spring-damper K 30 / C 5.4 at 1/120 s substeps; waves only while there is energy (no idle
  animation); white text inside the liquid. Frame loop only while RESUMED, Reduce motion off, and something moves;
  the sensor is registered only then (battery saver: no sensor). Reduce motion = flat liquid, no sensor, 220 ms tween.
  Caption under the wheel = the centre day ("Today · 1.5 of 3 done", "Mon, 14 Dec · 2 tasks done"). TalkBack:
  description + "Previous day" / "Next day" actions. Settings Today preview shows a live, spinnable wheel.
- **Lens click**: 3 single detents trimmed from Freesound #516482 "Old SLR film camera – changing aperture ring" by
  khenshom, **CC0 1.0** (HQ preview mp3, high-passed 150 Hz, 22 ms, 48 kHz mono). SoundPool (sonification), >= 28 ms
  between clicks, every other click above 25 days/s, quieter and lower at speed; silent unless ringer Normal, DND off
  and system Touch sounds on.
- Not tested on any device (owner asked for no emulator run): wheel feel/tuning, tilt sign on a real sensor, sound
  level, highlight shapes, swipe undo.

## v0.12.0 changes (15 Dec 2026)

Built on v0.11.0 (branch v11-cylinder merged into v12-fishmotion). Emulator-checked on Limrun (API 35, x86_64 test
build); tilt, haptics, sound and real-phone feel are not checkable there.

- **Tickfish swims in the guide** (`ui/guide/GuideHost.kt` StorySim, `Tickfish.kt`): state = position, heading with
  angular velocity (angular inertia + turn-rate cap), speed. A move to a new box is a *trip*: a cubic curve that
  leaves the way the fish faces, bulges to a random side and ends in a small hook past the perch (slight overshoot); a
  carrot runs along it (eased) with smooth sideways noise, the fish steers after it. For the last stretch (80 % of the
  trip and < 40 dp away) a critically damped hover spring docks it (steering all the way in made it circle the perch on
  the emulator). Hover = a 2-3 dp figure-of-eight, nose eases back to the icon heading, fins keep moving (swim 0.2).
  Body wave + tail beat follow speed; `Pose.turn` bends the spine into turns (curvature = turn rate / speed x one spine
  segment, capped 0.16 rad; zero while ticked). Perch size 82 dp (was 46), sitting on the card's top edge clear of its
  first line. Tick bend at key moments unchanged.
- **Progress-bar koi steer** (`LiquidProgressBar.kt` LiquidSim): each fish = steering agent (wander noise relative to
  its heading + soft walls felt 0.9 fish-length ahead + separation), turn rate capped 1.7 rad/s with angular inertia,
  so they climb, dive, cross and turn in wide arcs (no flips; the head may poke past the edge in a turn, clipped by the
  liquid). Speed surges/darts, slower in tight turns; depth drift = size/alpha/shadow distance. Body bend from turn
  rate / speed. `swimRange` writes fields (no Pair) and nothing is allocated per frame.
- **Pond** (same file; after KoiPondEffect, MIT, notice in ui/fish/Koi.kt): tap the bar (not full) = a food pellet drops
  in a ripple where you tap and the two nearest koi swim to it and gulp it; full bar tap = the celebration (unchanged).
  Drag sideways = stir: ripples follow the finger, the surface sloshes, nearby koi dart away, lilypads get pushed and
  spring back (vertical drags still scroll the page). Two small lilypads (one with a lotus) drift slowly inside the
  fill, hidden when the fill is too narrow or near the surface edge. Caustic light = AGSL fBm ridge (API 33+), drawn
  with Plus at 8-11 % so the level stays readable. All of it off with Reduce motion or Effects > Fish. TalkBack: the
  bar's click action = "Feed the fish" / "Replay the celebration".
- **Glass 100%** (`ui/components/GlassNumber.kt`, used by Celebration.kt): SF Pro Rounded Heavy, digits + % subset
  only (`res/font/sf_rounded_heavy_digits.otf`, 4 KB, personal use like the other SF cuts), tabular, -0.035 em
  tracking, 92 sp (fits the column). Own odometer roll 88 -> 100 (columns carry; the hundreds column opens from zero
  width). The celebration Canvas records itself into a GraphicsLayer; the number's layer draws that backdrop crop with
  RenderEffect = AGSL lens chained after a 5 dp blur (frost). The shader reads two glyph bitmaps drawn natively (sharp
  coverage + BlurMaskFilter copy as a height field): refraction through the bevel with R/G/B split, bevel shading,
  specular rim on edges facing the light (dimmer echo opposite), soft contact shadow (light mode). Light direction
  sweeps in as the number appears and leans with the accelerometer (`rememberTilt`, only while playing, not with
  Reduce motion). Bitmaps are redrawn only while the number rolls. Below API 33 / shader failure: white translucent fill
  + hairline rim + soft shadow. Mochi's ··· glass could not be reused: its engine is SDF capsules/rounded rects only.
- **Date wheel restyle** (`DayWheel.kt`, `ActivityGraph.kt`): with Progress view = Date wheel the Today header is ONLY
  the wheel, edge to edge, straight on the page (no card, no "3 of 5" line, no streak, no caption; TalkBack still reads
  the centre day). Tiles are tall capsules ("vials": faint body + hairline, 1.6 x as tall as wide, min 96 dp), packed
  closer (tile = 88 % of a slot, was 74 %), one weekday letter + the date number; the liquid carries the progress.
  Physics, click, haptics and liquid unchanged. Day grid mode unchanged.
- **Press highlight**: a first / last row's highlight now reaches the card edge (no white sliver above the first row).
- **Settings main page tidy-up**: Look (Theme picker, Accent, App Icon, Style), Text and size (Text size, Interface
  size picker, More text options), Screens (Today shows the progress view as its value, Syllabus, Tab Bar), Feel
  (Motion & Haptics, Effects), Help, Advanced, Reset; no subtitles, footers only on Help, one-height rows (Theme and
  Interface size became pickers instead of segmented rows). Version + licences = one quiet 11 sp line at the bottom
  (moved from Advanced). Sub-pages and every setting kept; no alias renamed.

## v0.13.0 changes (15 Dec 2026)

Built on v0.12.0. Emulator-checked on Limrun (API 35, x86_64 test build, font scale 1.3, `wm density 336` = large
display); about 13 Limrun minutes over two sessions, both instances deleted.

- **Tab bar "empty circle" report**: the shot from the phone is the bar SHRUNK while scrolling (Shrink while scrolling
  on) in the Glass style, with the one selected-tab icon missing from the small circle. Not reproduced on the emulator:
  v0.12.0 and v0.13.0, Solid and Glass, light and dark, Today (date wheel) and Settings, after opening a Settings
  picker menu, at font 1.3 + large display: the circle always showed its icon. The bar's code (NeetTabScaffold,
  appTabs in NeetApp, TabIconMotion, the Mochi pin) is byte-identical to v0.10.0 (33d3174); v0.11/v0.12 did not touch
  it. Hardening in v0.13.0: `AnimatedTabIcon` (the selected icon Mochi draws, also inside the collapsed circle) now
  animates in the draw phase only (DrawScope scale / rotate / clip, no `graphicsLayer`), so no extra render layer sits
  inside Mochi's glass on a real GPU; at rest it draws the plain symbol. Syllabus' book swing is now a flat page-turn
  (horizontal squash = cos of the swing) instead of a 3D rotationY. If the phone still shows an empty circle, the
  cause is inside Mochi's MochiGlassTabBar on that GPU: check Style = Solid there first.
- **Section headers / footers fade under the top bar** (`BarBlur.kt` `Modifier.barFade()`, `LocalBarBand`; used in
  NeetListSection's Segment): they are also `barBlur()`ed and fade to 0 over the 40 dp above the band's bottom edge, so a
  grey "Feel" never sits beside the small "Settings" title (v0.12 removed most footers, which made the sharp headers the
  only thing showing under the bar). `ProvideBarBlur` provides `LocalBarBand` even when the blur setting is off; outside
  a title-bar page (sheets) it is null and nothing fades.
- **Date wheel tiles** (`DayWheel.kt`): Settings > Today > Progress view > **Tiles** (`AppSettings.wheelTile`, key
  `wheelTile`, enum `WheelTile` Rounded | Pill | Circle, never rename; default Rounded = iOS continuous corners via
  Mochi's `MochiRoundedRectangle` outline, 1.34 tall, corner 30 % of width; Pill 1.62 tall capsule; Circle). Live
  preview: a spinnable `DayWheelPreview` row right under it (and the page's top preview card in Date wheel mode).
  Tile content: weekday as a short word ("Tue", `EEE`), the date big in the middle, one quiet marker underneath (accent
  dot = today; on the 1st the month "JAN" in accent; Circle tiles mark today with a thin accent ring outside the tile
  and show no month). Type is sized from the tile width (weekday 25 %, date 46 %; circle 22 / 40 %) so it always fits at
  any text or display size. Centre emphasis from `exp(-u^2 * 2.2)`: body and hairline a touch stronger, weekday darker,
  the centre date one weight heavier (Bold vs Medium). Liquid, physics, click, haptics, tilt: unchanged. Text inside the
  liquid stays white.
- **Guide Tickfish patrols the box** (`GuideHost.kt` StorySim `wanderStep`, replaces v0.12's `hoverStep`): after a
  trip docks, a carrot runs slowly (~70-95 dp/s, drifting) round a flat loop whose lowest edge is the perch line on the
  card's top edge and which spans the card's width (rises 16 dp above it, kept on screen); the fish steers after it with
  heading inertia (turn rate <= 2.8 rad/s), so it swims real laps with wide turns, body wave and tail beat from its
  speed. Every 6-10 s the carrot rests 0.7-1.4 s (the fish idles round it slowly). A floor at the perch line keeps it
  off the card's text and buttons. Only the PERCH moving (> 44 dp) or a new beat starts a trip; the fish's own distance
  from the perch no longer does. Intro: a small 34 x 10 dp loop above the welcome text. Reduce motion: still at the perch.
- **100% number is solid** (`ui/components/LockNumber.kt` `LockPercent`, replaces GlassNumber.kt, which is deleted with
  `res/font/sf_rounded_heavy_digits.otf`): iOS lock-screen style tall condensed numerals = SF Pro variable instanced at
  wdth 40 / wght 440 / opsz 28 and subset to 0-9 + % (`res/font/sf_lock_digits.ttf`, ~5 KB, made with fontTools from
  the SF-Pro.ttf in the project workspace `work/fonts/pl2`; script `work/lockfont/make.py`; personal use like the other
  SF cuts). Drawn FILL_AND_STROKE with a 1.1 % round-join stroke so corners read soft. One opaque fill: the subject
  colour on the light veil, white on the dark one, plus a faint soft contact shadow. 156 sp, fitted to the column.
  Same odometer roll 88 -> 100 (digits centred in tabular columns). No shader, no backdrop recording, no tilt sensor.
- **Phone settings** (Settings > Motion & Haptics, section under Haptics; both default ON, keys `soundsIgnorePhone`,
  `hapticsIgnorePhone`). (a) **In-app sounds: ignore phone settings** (`LensClick.ignorePhone`, set in AppTheme): the
  wheel click no longer reads Touch sounds (SOUND_EFFECTS_ENABLED), ringer mode or DND; it plays on the
  USAGE_ASSISTANCE_SONIFICATION SoundPool unless STREAM_SYSTEM is muted / 0 (silent mode), then on a second, preloaded
  USAGE_MEDIA SoundPool at 35 % level (media volume scales it). It is the app's only sound (Mochi sounds are off).
  (b) **Haptics: ignore phone settings**: (1) Mochi's spec (AppTheme) = backend AndroidComposition (Vibrator only: no
  RichTap / Xiaomi / view.performHapticFeedback routes), respectSystemSettings = false, intensity x 1.3 (cap 1.5): covers
  Mochi's own switches, menus, sliders, tab bar, sheets. (2) `ui/components/AppHaptics.kt` sends the app's key moments
  straight to the Vibrator, clearly felt: Tick / Click / Heavy = composition primitive TICK / CLICK / double CLICK when
  supported, else predefined EFFECT_TICK / EFFECT_CLICK / EFFECT_HEAVY_CLICK, else an amplitude one-shot; Android 13+
  USAGE_HARDWARE_FEEDBACK. Wired at: date wheel detents (Tick) and edges (Click), task ticks via Confetti (Tick / Click /
  Heavy for the day's last), Syllabus cell ticks (Click) and chapter complete (Heavy), swipe arm and commit
  (Click / Heavy for delete), the + sheet open / close (Click), the 100 % celebration fuse and climax (Heavy). Each site
  falls back to Mochi's feedback when (b) is off. Haptics switch + Strength still apply. Footer lists where haptics play.
  Not checked on any device (owner stopped emulator tests; the emulator has no vibrator anyway): verify on the phone.

## v0.14.0 changes (16 Dec 2026)

Built on v0.13.0 (versionCode 14). Same signing key as v0.13.0 (`FINNISH_SIGNING=<outside the repo>/finnish-signing.properties`,
`<outside the repo>/debug.keystore`, SHA-256 f26e157d...), so it installs over v0.13.0. Not run on any device or emulator
(owner asked for no Limrun); verified by a clean release build, JVM unit tests (`app/src/test/.../V14LogicTest.kt`,
`./gradlew :app:testReleaseUnitTest`) and the migration replay `work/migration-test/test_migration_v4.py` (project workspace).

- **Database v4** (`Migrations.V3_TO_V4`): one nullable column `task.dueMinute` (minutes after local midnight) added with
  `ALTER TABLE` (every row, id, tick and order kept; old tasks = no time). Schema `app/schemas/.../4.json`. Subtasks never
  carry a time; `TaskDao.reschedule` moves a task and its subtasks together.
- **Today = today only**: `TODAY_PARENTS` is `dueEpochDay = :today` (no "From earlier", no "Move all to today" section).
  Earlier and upcoming days open in the **day sheet**. The widget reads the same query.
- **Scheduling** (`AddTaskSheet.kt`): under the form, Mochi `MochiChip`s Today / Tomorrow / This weekend (coming Saturday,
  hidden on weekends) / Next week (next Monday), then Mochi's compact `MochiDateField` (month calendar popover, "Date" until a
  custom day is picked) and a "Time" chip that turns into Mochi's `MochiTimeField` (wheels, 5-minute steps) with a bell and
  an x. The day and time stay for the next task while the sheet is open. A task on another day toasts "Planned for ...".
  The same sheet edits (`AddSheetState.edit(EditTarget)`): title, and for tasks the day and time; subtasks title only.
- **Reminders** (`notify/Reminders.kt`, `ReminderReceiver`): `Reminders.sync` re-arms every open timed task from Room after
  each write (inside WidgetSync's 120 ms debounce), on boot / app update / clock or zone change (DayChangeReceiver), and when
  Settings > Today > "Remind at task time" changes. Exact (`setExactAndAllowWhileIdle`) only when `canScheduleExactAlarms()`,
  else `setAndAllowWhileIdle` (may be late in deep sleep). Armed ids kept in SharedPreferences "reminders" for cancelling.
  POST_NOTIFICATIONS is asked the first time a time is set in the sheet (Android 13+), never at launch. Notification: title,
  "Due at 6:30 PM", tap = app on Today, "Done" action ticks it and redraws the widget. Channel "task_reminders".
- **Day sheet** (`DaySheet.kt`, `LocalDaySheet`, drawn in NeetApp above the tab bar): tap the CENTRED tile of the date wheel
  (tap a side tile first spins to it, as before) or any day cell of the grid (today excluded: Today is the page). The tile's
  rect springs (three springs: rect, corner, drag) into a floating bottom sheet (8 dp margins, sheet corner setting); the
  page behind blurs with `RenderEffect` on the MochiNavHost (Android 12+, Effects > Blur on, radius 22 dp x progress, read
  in the graphics layer only) plus a dim. Shows Not done / Planned and Done (with subtasks), tick in place, a Mochi menu per
  unfinished row (Move to Today / Tomorrow), and "Move all to Today" / "Tomorrow" buttons on past days. Close: x, scrim,
  back, drag down. Date wheel: today + 30 upcoming days are reachable now (`FutureDays`), upcoming tiles at 72 % and a grey
  dot when tasks are planned; the grid draws the rest of this week as hairline cells (accent tint when planned).
- **Keyboard bug root cause**: `MochiLazyLargeTitleScaffold` hides the keyboard whenever `LazyListState.isScrollInProgress`
  and the IME is visible (iOS dismiss-on-drag), and that flag is also true for programmatic scrolls. A subtask field below
  the keyboard's top made the list scroll to reveal it (our bringIntoView, BasicTextField's own reveal), so Mochi hid the
  keyboard at once; focus stayed, so every tap repeated it. Fix (`ui/components/KeyboardSafe.kt`):
  `KeepKeyboardOnAutoScroll` hands the scaffold a keyboard controller whose `hide()` only acts while a finger is on the page
  (real drags still dismiss), and `rememberFieldBringer` (Mochi's FieldBringer, Apache-2.0) lifts the field + 72 dp (keyboard
  toolbar) on the keyboard's own animation clock. The + sheet and quick-add sit above the IME in their own layout (no
  scaffold), so they were not affected.
- **Sound, no vibration**: new keys `sounds` (default on), `vibration` (default OFF, also for updating users: a new key),
  `reminders`. Vibration off = Mochi haptic profile Off, `AppHaptics` off, Confetti haptic off, `LocalHapticFeedback` no-op
  and `rootView.isHapticFeedbackEnabled = false`. In-app sounds = Mochi's sound cues (`LocalMochiSoundSpec`, volume 0.85,
  `respectSystemSettings = !soundsIgnorePhone`) + the wheel lens click (`LensClick.enabled`); tick sounds via Confetti
  (`ToggleOn` / `Success` / `SoftTick`). The wheel's Mochi tick only plays with vibration on (no double sound). Settings page
  "Motion & Sound": Sound (In-app sounds, Play on silent), Vibration (switch; Strength and Ignore phone settings only when
  on). The old `haptics` key is kept stored but unread.
- **First-install defaults** (only keys never written; `SettingsRepository.update` writes every key, so anyone who changed a
  setting keeps all of theirs): Liquid Glass, Date wheel, Blue (`AccentBlue` = 8), Shrink while scrolling on, Theme
  System, Size Regular, Rows Regular, Font weight Medium, Cards 32 pt, New task sheet 32 pt, sounds on + play on silent,
  vibration off. All already existed in Settings.
- **Swipe right** (TodayScreen `leadingActions`): tasks, lists and subtasks show two quiet gooey icon capsules, mirroring
  swipe left: Complete (filled accent; Not done on finished rows) nearest the edge, then Edit (pencil). A full swipe runs the
  first one (complete / not done). Subtasks keep their row (removesRow false).
- **Reorder + long-press menu**: today's open tasks reorder with sh.calvin.reorderable on the lazy list
  (`neetListSection(wrap = ...)` puts `ReorderableItem` at the item root; keys = `sectionKey("today", id)`), long press on
  the row lifts it (scale 1.03, 14 dp shadow, card corner), Mochi sounds Pickup / SoftTick per swap / Settle; the order is
  saved with `TaskRepository.reorder` (the ids keep their own set of orderKeys). Subtasks reorder within their list with
  Mochi's `mochiReorderable`. Holding still a beat longer (system long-press + 320 ms, `LongerPress` ViewConfiguration around
  `MochiContextMenu` only) opens Mochi's context menu: blurred backdrop, the row morphs into a preview card (title, day,
  time, subtasks), actions Complete / Edit / Add subtask / Move to Tomorrow / Delete, slide to select. Moving first = reorder
  (the menu cancels past touch slop).
- **Widget** (`TodayWidget.kt`): header = progress ring (bitmap, accent) + "Today" + "Wed, 16 Dec · 1.5 of 3" (opens the
  app), + (48 dp target) opens **QuickAddActivity**. Rows: the round check sits in a 48 dp round target with the launcher's
  ripple; tap = complete (ToggleTaskAction with `CheckKey`), finished tasks stay at the end with a filled accent check (tap
  = not done); the rest of the row opens the app on Today (`MainActivity.EXTRA_OPEN_TASK`). Open lists show all their
  subtasks. Three size classes from `LocalSize` (Small < 200 x 150 dp, Large >= 300 x 260). Follows the app Theme
  (System / Light / Dark) and Accent (`WidgetLook`). Still a scrolling Glance LazyColumn. Redraw debounce 120 ms.
- **QuickAddActivity**: translucent, own task affinity, not in Recents, `stateAlwaysVisible`; Android 12+ asks the window
  manager for a 28 dp blur behind (`FLAG_BLUR_BEHIND`, when cross-window blur is enabled) and draws a dim; the sheet springs
  up with the field focused; Return / check saves (process scope, then widget redraw) and closes; Today / Tomorrow chips.
- Icons added (`work/gen_icons.py`, Framework7 MIT): Clock, Bell, BellFill, Pencil, Speaker, ArrowTurnDownRight,
  CalendarBadgePlus, ArrowUturnLeft, Sunrise. Drawables: `ic_notify_tick`, `ic_widget_check`, `ic_widget_tick`.
- Untested on a device: everything gesture-related (context menu vs reorder timing, swipe right), the day-sheet morph and
  blur, widget taps and ripple on ColorOS, quick-add over the launcher, reminders on ColorOS (battery restrictions may delay
  inexact alarms), notification permission prompt, Mochi sounds level.

## v0.15.0 changes (16 Dec 2026)

Built on v0.14.0 (versionCode 15, versionName 0.15.0, DB still v4: no schema change). Same signing key
(`FINNISH_SIGNING=<outside the repo>/finnish-signing.properties`, cert SHA-256 f26e157d...), installs over v0.14 and keeps
all data. Not run on a device or emulator (no Limrun); verified by a clean release build and `:app:testReleaseUnitTest`.
Build tip: if `extractReleaseVersionControlInfo` fails with `DescriptorProtos$FieldOptions`, run `gradle --stop` and
build again (stale daemon classloader).

- **Subtask reorder, root cause** (owner's screen recording, 16 Dec): the long press greyed the row (press highlight
  left on), then the lifted subtask and the rows gliding aside were cut off at their own edges (half rows, blank white
  card where rows should be, rows "vanishing"). In v0.14.0 the row modifier was `reveal { } .mochiReorderable(...)`:
  `reveal` (expand / collapse) does `clipToBounds()` and a layer, so Mochi's translation layer sat INSIDE each row's
  own clip; its zIndex was inside that layer too, and Mochi draws its lifted colour in the reorder node itself (outside
  its translation layer, so it stays at the old slot). The card's dividers were also drawn across the lifted row.
- **Fix** (`ui/components/RowReorder.kt`, adapted from Mochi `list/MochiReorder.kt`, Apache-2.0): `Modifier.rowReorder`
  is the FIRST modifier of a subtask row (`rowReorder(...).then(reveal)`), the solid body is a separate draw node inside
  the translation layer (moves with the row), the lifted row looks like a lifted task: card colour, card-corner
  `MochiRoundedRectangle`, scale 1.03, 14 dp shadow, clipped; the drag is held inside the list (soft rubber at the
  ends); sounds Pickup / SoftTick per slot / Settle like tasks. `RowLift` / `LocalRowLift` tell `RowHighlight` the row is
  lifted, so the grey press highlight drops at once (tasks and subtasks). `SegmentDividers` / `LocalSegmentDividers`
  (NeetListSection's lazy segment) fade that card's dividers while a subtask is lifted (Mochi's
  `showDividers = !isDragging`). Order saved with `TaskRepository.reorder` on drop, as before.
- **No context menu**: `TaskMenu`, `TaskPreview`, `LongerPress` and the menu items are gone. Long press on tasks and
  subtasks = lift and drag only, at the system long-press time. Actions stay on the swipes. Finished tasks do not reorder
  (as before), so a long press on them does nothing.
- **Day sheet container transform** (`DaySheet.kt`): Mochi's lightbox model (`mochiLightboxSource`: source bounds +
  corner registered, the source hidden while the overlay owns it, one shape grows from it). The wheel / grid pass a
  `DaySourceLook` (tile body colour, rim, liquid / accent fill and level, and the tile's marks drawn by the wheel's own
  `drawCard`, `CentreTile` holder written in the draw phase). The sheet starts AS the tile: rect and corner grow on
  Mochi's Present token (response 0.42, damping 0.86; corner response 0.5 critically damped; both scaled by Motion
  speed), the tile look gives way to the sheet colour over 0-40 %, the marks scale up and fade by 28 %, the sheet
  content (final layout in its own cached `graphicsLayer`, scaled with the width) fades in 40-90 %. Close = same
  functions backwards on a critically damped spring (response 0.36), then the tile reappears
  (`DaySheetState.hiddenDay`, read by the wheel and grid in the draw phase). Draw phase only per frame. Blur + dim
  behind as before. Mochi's `MochiShapeMorph` was not used: it morphs `MochiPolygon` outlines (expressive shapes), and
  a rounded rect to a rounded rect is an exact rect + corner interpolation.
- **Copy, not move, from past days**: `TaskRepository.copyTo` (+ `TaskDao.onDayOnce`), `TodayViewModel.copyTo`,
  `TodayEvent.Copied` toast ("Copied to Today", "3 tasks copied to Today", "Already on Today", "1 already there"). The
  past day keeps its original untouched (done state, subtasks, ticks), so its count never changes. The copy: same title,
  open, at the end of the day; subtasks = the ones still unfinished, all not done (finished ones are not handed out
  again); the time is kept only when still ahead on the target day (no reminder for a past moment). Guard: a top-level
  task with the same title (case-insensitive) already on the target day is skipped. Labels: "Copy to Today" / "Copy to
  Tomorrow" (row menu, DocOnDoc icon) and "Copy all to Today" / "Tomorrow" (buttons). Upcoming days still MOVE their
  plan forward ("Move to Today"), since a copy would leave a duplicate planned.
- **Time chip** (`AddTaskSheet.kt` `TimeChip`): a Mochi `MochiPopoverButton` (same pill + grow-into-panel as the Date
  field) with `MochiTimePicker` (5-minute steps) on a draft: the next whole hour at least 30 minutes away
  (`defaultMinute`) when unset, else the set time. Set keeps it; Cancel / tap outside changes nothing. With a time set
  the chip is accent (bell + time), tapping it reopens the wheels, Remove (in the panel) and the x beside it clear it.
- Icon added: DocOnDoc (Framework7 `doc_on_doc`, MIT, `work/gen_icons.py`).
- Untested on a device: everything above (gesture timing, the morph at 120 Hz, the time popover in the + sheet).

## v0.16.0 changes (16 Dec 2026)

Built on v0.15.0 (versionCode 16, versionName 0.16.0, DB still v4: no schema change). Same signing key
(`FINNISH_SIGNING=<outside the repo>/finnish-signing.properties`, cert SHA-256 f26e157d...), installs over v0.15 and keeps
all data. Not run on a device or emulator (no Limrun); verified by a clean release build and `:app:testReleaseUnitTest`.

- **Pickers under the keyboard, root cause**: the + sheet's Date field (`MochiDateField`) and Time chip
  (`MochiPopoverButton`) open Mochi popovers, which are window popups anchored to the chip and placed below it. The
  sheet sits right on top of the keyboard, so "below the chip" is the keyboard's area and the IME window covers the
  popup. Fix: no popovers in the sheet any more.
- **New picker flow** (`AddTaskSheet.kt`, iOS Reminders quick-add style, keyboard and picker share one space):
  - The Date chip (calendar icon, "Date" or "Tue, 22 Dec") and the Time chip (clock / bell + time) are `MochiChip`s.
    Tapping one clears focus (keyboard goes down) and opens `PickerDock` at the bottom of the sheet, outside the
    form's scroll: Mochi's `MochiCalendar` (month view) or `TimeWheels` (Mochi `MochiTimePicker`, 5-minute steps, on a
    draft; Cancel / Remove + Set).
  - Height: `SheetSpace.gap` = how far the keyboard pushes the sheet up from its resting place (written by
    GooeyAddSheet's layout from the IME inset every frame). `PickerDock` height = (P - K) x open + (K - gap), clamped
    0..P (P = picker height, K = gap when the picker opened, open = critically damped spring 420 / close 520, x speed^2).
    The keyboard's own animation drives the trade, so the sheet's top edge stays put while keyboard and picker swap;
    only the extra height the picker needs springs. Closing is also capped at P x open, so it shrinks even if the
    keyboard does not come back. Date <-> Time switch = AnimatedContent with a spring size transform. Layout phase only.
    The sheet stays above the tab bar / nav bar (its resting place) and above the IME as before; nothing is a popup.
  - Tapping a day sets it and (after 220 ms, so the selection lands) closes the dock and refocuses the title with the
    keyboard. Set does the same. Cancel / Remove too. Tapping the same chip again toggles back to the keyboard.
    Tapping the title or a subtask field while a picker is open closes the picker (focus brings the keyboard).
    Back closes an open picker first. Quick chips (Today, Tomorrow, This weekend, Next week) only set the day.
  - The edit flow is the same sheet. The widget quick-add (`QuickAddActivity`) has only Today / Tomorrow chips (no
    pickers), which never touch the keyboard: unchanged.
- **Task reorder looked bad, root cause** (owner's recording, 16 Dec): each task is its own lazy item drawing its own
  slice of the card (top-rounded / square / bottom-rounded, linked across the list's item spacing). sh.calvin.reorderable
  moved the live lazy order during the drag, so slices swapped shapes mid-drag, the lifted item kept its slice shape
  and spacing cut (it was squashed to a thin sliver with a shadow), the card split into pieces with white gaps, the
  dividers stayed, and finished tasks were not reorderable at all.
- **Fix: tasks use RowReorder (the subtask model)** in a new card mode: `neetListSection(reorder = SectionReorder(...))`
  puts `Modifier.rowReorder(..., card = RowCard(restShape, corner, lastIndex))` on each slice (inside its spacing cut,
  outside the card) and `rowReorderZ` on the lazy item root. The lazy order is NOT changed during the drag (rows glide
  by translation; the order is saved on drop, as for subtasks). Card mode: row positions in the root frame; the lifted
  slice = solid card colour, card-corner shape, 1.03, 14 dp shadow, on top (z 1); a gliding slice paints its own resting
  slice under it and is clipped to the whole card's outline in its moved frame (a middle slice gliding into the first
  slot takes the top corners); the first-drawn row paints the lifted row's resting slot (card stays whole; the hole is
  card-coloured, like subtasks); rows gliding down draw above the rows below them (z 0.5+, nearest the top last). The
  section's dividers fade while a row is lifted. An open swipe row is closed when a row lifts (it makes cards clip).
  Same sounds, same long-press time. A list with its subtasks open drags as one block (one lazy item). Open tasks and
  finished tasks (Done section) reorder within their own group (`openReorder` / `doneReorder`; `TaskRepository.reorder`).
  Disabled while the inline "new subtask" field is open. sh.calvin.reorderable stays for the Edit order page only.
- **Nested press**: a subtask row sits inside a reorderable task slice; `RowPressClaim` lets the innermost enabled row
  own a long press (Initial pass runs outer to inner), so holding a subtask lifts the subtask, not the task.
- **Drop flash fixed** (tasks and subtasks): `RowReorderState.release` hands the new order over, waits one frame
  (`withFrameNanos`), then switches to the settle, so the new layout and the settle start in the same frame.
- Copies from a past day: unchanged (only unfinished subtasks come along).
- Known limits: no auto-scroll while dragging a task (the row is held within the tasks on screen); untested on a
  device: the dock's keyboard trade on ColorOS's keyboard animation, MochiCalendar tap-to-close timing, card-mode
  drawing at 120 Hz, long-press vs swipe timing.

## v0.17.0 changes (16 Dec 2026)

Built on v0.16.0 (versionCode 17, versionName 0.17.0, DB still v4: no schema change). Same signing key
(`FINNISH_SIGNING=<outside the repo>/finnish-signing.properties`, cert SHA-256 f26e157d...), installs over v0.16 and keeps
all data. Not run on a device or emulator (no Limrun); verified by a clean release build and `:app:testReleaseUnitTest`.
Spec: project workspace `research/badge-tick-spec.md`.

- **Badge tick** (`ui/components/RoundCheck.kt`, same `RoundCheck` API, so every call site got it): syllabus chapter
  ticks (Syllabus strip `StageCircle`, ChapterScreen), Today tasks and subtasks, the list "done" check, the day sheet,
  the guide and the Settings previews. Not the widget (Glance) and not the App Icon picker selection badge
  (`badge = false` keeps the v0.16 plain check there).
  - Empty: the hairline circle as before (tasks grey; syllabus = the subject colour at 50 % via `ringColor`).
    Done: Mochi's `Cookie7Sided` (+6 % so it weighs like the circle), flat subject colour (syllabus) or accent
    (tasks), white tick, a faint specular edge along the top inside the outline (vertical white 34 % -> 0 by 60 %).
  - Shape: one shared `MochiShapeMorph(Circle, Cookie7Sided)`, `writePath` into remembered Paths every frame
    (no allocation; Mochi turns the outBack overshoot into a small scale).
  - Award timeline, base ms at Motion speed Normal (clock scaled by `Speed.factor`): morph 20-320 (outBack);
    lift 0-170 to 1.6x (outCubic) with a soft radial shadow growing under it; colour pours in 60-260 (the filled
    cookie grows 50 -> 100 % from the centre); 3D turn 40-430 (rotationY 0 -> 360, inOutCubic, cameraDistance 5, back
    face mirrored in the draw so the tick never reads backwards); tick draws 200-430 (short stroke then long); drop
    400-490 (inQuad, 1.6 -> 1); cloth press at 490: damped wobble exp(-t/70) sin(2 pi t/190), scaleX +28 %·d,
    scaleY -32 %·d (peak about 1.14 x 0.84 at ~45 ms, then a small tall overshoot), sinks 6 %, a darker contact
    under it and a soft ripple ring in the badge colour (r 0.5 -> 0.84 w, 320 ms); settle done by ~760; one light band
    sweeps across 480-780 (white 42 % peak, filled through the outline, no clipPath). Total 790 ms.
  - Rapid taps: an award within 520 ms of the previous one plays the short version (lift 1.35x, clock x1.35, ~585 ms).
  - Untick: 220 ms calm reverse (tick un-draws in 120, colour drains, cookie back to circle, any lift/turn eases
    home to the nearest whole turn). Interruptible both ways: each new state captures the pose on screen and starts
    from it. Effects > Ticks > **Badge animation** off (new key `tickBadge`, default on) or Reduce motion: 200 ms quick
    fill + morph + tick, no lift/turn/press/shine.
  - Performance: one `Animatable` clock + mode state per badge; all values derived inside `graphicsLayer {}` (scale,
    squash, rotationY) and two Canvas draw lambdas (the ground canvas: shadow, dent, ripple, own layer, not turned;
    the badge canvas). No recomposition per frame; only the badge whose `checked` changed animates (a badge composed
    already ticked, e.g. scrolled in or moved to Done, is static). Brushes built once per size except the sweep band.
  - Press squish: `mochiPressDeform(0.84, 1.5 dp)` on the badge for Today task and subtask rows (`press = true`); the
    syllabus 44 dp target's deform went 0.96 -> 0.9.
- **Tick sound at the tick draw** (`TickSound` in RoundCheck.kt): tick taps hand their sound to `TickSound.defer`
  (Confetti `burst(..., tickSound = true)` for Today / guide / Settings preview; Syllabus, ChapterScreen and the day
  sheet wrap `feedback.toggle(true)`); the badge that starts its award claims it and plays it at the tick-draw start
  (200 ms / speed, shorter in the rapid version); unclaimed (row gone, off screen) it plays after the same delay.
  `deferMs` = 0 with the badge off or Reduce motion (sound at the tap, as before). Untick sounds unchanged. Sounds and
  cues are the same as v0.16; no vibration added (vibration still only with the Vibration switch).
- Swipe complete: the row's badge plays if it is still on screen (it is driven by the task's done state).
- Not built (from the spec, not in the decisions): the card dimming behind the lifted badge, a real card-surface
  cloth shader (the dent is drawn around the badge), the row-wide shimmer when a chapter's 6th tick completes, the
  tilt-reactive resting sheen. The list header (progress ring) turning into a done badge does not play the award.
- Untested on a device: all of it (feel, the turn's perspective at cameraDistance 5, the shadow in dark mode, clip of
  the 1.6x lift inside the syllabus strip's fade mask when it scrolls, sound timing vs Room latency).

## v0.18.0 changes (16 Dec 2026)

Built on v0.17.0 (versionCode 18, versionName 0.18.0, DB still v4: no schema change). Same signing key
(`FINNISH_SIGNING=<path to your signing properties>`, cert SHA-256 f26e157d...), installs over v0.17 and keeps
all data and settings. Not run on a device or emulator (no Limrun); verified by a clean release build,
`:app:testReleaseUnitTest` (new `V18UpdaterTest`: version compare) and `apksigner verify`.

### A. In-app updater (GitHub Releases, `update/`)
- Source: `https://api.github.com/repos/creepyzzzz/Finnish/releases/latest`, no auth (the repo must be public; a 404
  = no releases / private = quietly nothing). `Updater.Repo` holds the repo name. Manifest gained `INTERNET` and
  `REQUEST_INSTALL_PACKAGES` and the `.update.InstallReceiver` (not exported). Activity aliases untouched.
- `Updater` (one per process, `AppGraph.updater`): `phase` (Compose state: Idle, Checking, UpToDate, CheckFailed,
  Offer, Downloading, NeedsPermission, Installing, Failed) and `sheetWanted`.
  - Automatic check: `UpdateHost` (in NeetApp, after the DaySheet) calls `checkOnStart` once the first-run guide is
    done, only with **Check automatically** on (new key `autoUpdate`, default true), at most every 12 h (last check
    time in SharedPreferences `updater` / `lastCheck`, NOT in the settings DataStore; written only when GitHub
    answered, so an offline launch retries next time). Silent unless there is an update.
  - Manual: Settings > Updates > Check for updates (always runs; the row value says Up to date / x.y.z available /
    Downloading n% / Couldn't check, plus a toast with the reason: offline, GitHub rate limit 403/429, other error).
  - Compare: `Updater.compareVersions` is semver-aware (numeric parts, missing = 0, pre-release < release, build
    metadata ignored). `tag_name` vX.Y.Z vs `BuildConfig.VERSION_NAME`. Drafts and pre-releases are ignored; the asset
    is the first `.apk` (a `finnish-*.apk` wins).
  - Sheet (`UpdateSheet.kt`, a `MochiSheet` Medium/Large with `MochiSheetScaffold` + header "Update" and a close
    button): the current app icon, "Finnish x.y.z", "You have 0.18.0 · 12.3 MB", "What's new" card with the release
    body rendered simply (# headings, - * + and 1. lists, **bold**, `code`, links as text, images dropped; empty body
    = "Small fixes and improvements."), then the step area (cross-fades): Later / Update -> progress bar + "Downloading
    4.1 of 12.3 MB" + Cancel -> "Checking it's really Finnish..." -> "Android will ask you to confirm the update." Drag
    away / scrim / back / close = Later (a running download keeps going and the installer opens when it is ready).
  - Download: HttpURLConnection, redirects followed by hand (keeps the Range header), into `cacheDir/updates/
    finnish-<tag>.apk.part`, resumed with `Range` (206) when a part exists, size checked against the asset size, then
    renamed. Older files in `updates/` are deleted; the folder is cleared when a check finds nothing newer.
  - Verify before installing (refuse otherwise, file deleted, plain message): `getPackageArchiveInfo` package name =
    ours, versionCode > installed, and the SHA-256 set of `signingInfo.apkContentsSigners` (API 28+; `signatures`
    below) equals the running app's.
  - Install: if `canRequestPackageInstalls()` is false the sheet explains in one paragraph and **Allow** opens
    `ACTION_MANAGE_UNKNOWN_APP_SOURCES` for the package; on return (`ON_RESUME`) it continues by itself. Then a
    `PackageInstaller` session (MODE_FULL_INSTALL, `USER_ACTION_NOT_REQUIRED` on API 31+, which only skips the prompt
    once Finnish is the installer of record) commits to `InstallReceiver` (explicit, FLAG_MUTABLE): PENDING_USER_ACTION
    starts the system confirm, ABORTED returns to Update/Later, other failures show a plain reason with Try again.
- `scripts/release.sh <version> <apk> [notes.md]` (not run by agents; the owner runs it): creates release `vX.Y.Z`
  on `creepyzzzz/Finnish` (`FINNISH_REPO` overrides) targeting the current HEAD with the notes file (or the last commit
  subject), reusing the release if the tag already has one, replaces/uploads the asset `finnish-vX.Y.Z.apk` to
  uploads.github.com. Needs curl + jq. Auth: optional `GITHUB_TOKEN` (Bearer); without it the request goes out bare,
  which works in the Hark sandbox because the proxy injects GitHub auth. Warns if apksigner says the APK is not signed
  with f26e157d. No secrets in the script.
  Release flow: build + verify the APK -> `scripts/release.sh 0.19.0 out/finnish-v0.19.0.apk notes.md` -> phones on
  0.18.0+ see it within 12 h or at once via Check for updates. Always bump versionCode (the updater refuses an equal
  or lower one) and always sign with the Finnish key.

### B. Settings information architecture (iOS Settings style)
Top level now has only toggle, value (picker) and disclosure rows of one height, a short plain footer under every
group, and the live preview card on top. Every row keeps a coloured icon: a filled tile with Icon style = Filled,
a coloured symbol with Outline (the stored default; Icon style is a real setting, so it was not overridden).
No stored key or default changed (new key: `autoUpdate`, default true). `SettingsPage` (route names only) changed:
Style, TextSize, Shapes, Bars, AppIcon, Today, Motion, Effects, Vibration.

| v0.18.0 group (top level) | Rows | Sub-page contents |
|---|---|---|
| Appearance | Theme (picker), Accent (swatches), Style >, Text & Size > (value = text %), Shapes & Icons >, Bars & Menus >, App Icon > | Style: big preview, 5 style tiles, Adaptive glass. Text & Size: preview; Text size (stepper), Font weight, Follow system text size; Interface size, Row height. Shapes & Icons: preview; Cards / New task sheet corners; Day cells; Icon style. Bars & Menus: tab bar Labels, Shrink while scrolling; top bar Blur, Progressive blur, Blur strength; Menus open, Open with. App Icon: unchanged picker. |
| Today | Progress view (Date wheel / Day grid picker), Remind at task time (switch), More for Today > | Today Screen: preview; Show: Study streak, Progress view, Completed tasks; Date wheel: Tiles + live wheel; Day grid: Weeks shown, Week starts on. |
| Syllabus | Tick size (picker), Show percentage, Class 11 and 12 headers | (none) |
| Motion & Effects | Motion > (value Normal / Reduced), Effects > (value All on / n of 4 on / Off) | Motion: tap-to-try preview; Speed; Reduce motion. Effects: fish + confetti preview; Badge animation; Confetti + Amount; Fish in progress bar; Celebrate 100% + Play it now. |
| Sound & Vibration | In-app sounds, Play on silent, Vibration > (value On/Off) | Vibration: Vibration, Strength, Ignore phone settings (the last two only when on). |
| Widget | Add widget to Home Screen (pin request; toast with the manual steps where pinning isn't supported) | |
| Updates | Version (value), Check for updates, Check automatically | (update sheet) |
| Help | Replay the guide, Reset tips | |
| (reset) | Reset to defaults (confirm dialog; same keep-state rules as before: tasks, syllabus, app icon, guide/tips/celebration progress stay) | |
| (credits) | Version line + Koi (MIT) and Framework7 Icons (MIT) attributions, unchanged | |

Before (v0.17.0) -> now:
- Look: Theme, Accent, App Icon, Style -> Appearance (same rows, App Icon moved to the end of the group).
- Text and size: Text size, Interface size (both duplicated on "More text options") -> one Text & Size page.
- Screens > Today (incl. Reminders, Progress view segment) -> Today group (Progress view + Reminders at top level, the
  rest under More for Today; "Activity graph" switch renamed "Progress view" because it hides the wheel too; the
  "Activity graph" section renamed "Day grid").
- Screens > Syllabus page -> its three rows at top level.
- Screens > Tab Bar page + Advanced > Menus + Effects > Top bar blur -> Bars & Menus.
- Feel > Motion & Sound (speed, reduce, sounds, vibration) -> Motion page + Sound & Vibration group + Vibration page.
- Feel > Effects (minus the top-bar blur) -> Motion & Effects > Effects.
- Advanced (icon style, corners, day cells, menus) -> Shapes & Icons + Bars & Menus. The unlinked duplicate
  Shapes page and the "Advanced" page are gone.
- New: Widget, Updates. "Reset all settings" -> "Reset to defaults" with a footer.
- Untested on a device: all of B (layout at the owner's large font/display size, the icon/colour choices, toast on
  phones without pin support), and all of A (no release exists yet to test against; signature check and
  PackageInstaller flow on ColorOS 15, the unknown-sources round trip, resuming a broken download).

## v0.19.0 changes (16 Dec 2026)

Built on v0.18.0 (versionCode 19, versionName 0.19.0, DB still v4: no schema change). Same signing key
(`FINNISH_SIGNING=/workspace/tools/finnish-signing.properties`, cert SHA-256 f26e157d...), installs over v0.18 and keeps
all data and settings (no stored key or default changed). Not run on a device or emulator (no Limrun). Verified by a
clean release build, `:app:testReleaseUnitTest` (new `V19DayDoneTest`: the tick -> fish fit, beat order),
`apksigner verify`, and JVM screenshots (Robolectric native graphics + Roborazzi, in a scratch copy outside the repo:
project workspace `work/shots/`; not committed, so main gains no test dependencies) of Settings at font scale 1.3
(softened and full) on a 330 dp wide screen, every sub-page, the (i) popover, and 15 frames of the fish moment.

### A. Settings: the iOS text diet (`ui/settings/SettingsScreen.kt`)
- Group footers removed except two that prevent a mistake (one line each): Sound & Vibration "Play on Silent ignores
  the silent switch." and Reset "Tasks, syllabus and app icon stay." (Older Android also gets one line on Style and
  Top Bar about what it cannot draw.)
- Rows: short Title Case nouns, value on the right (MochiListRow `value`, iOS Value1), no subtitles. Long values got
  short Settings-only words (enums and their stored names unchanged): Style "Liquid Glass" -> "Glass"; Progress
  "Date wheel" -> "Wheel"; Labels "Icons and labels" -> "All"; Menus "Grow from button" -> "From Button"; Weeks
  "Fit width" -> "Fit"; Effects "3 of 4 on" -> "3 On".
- Explanations: a small (i) after the title (`InfoButton`, Mochi `MochiPopoverButton`, transparent button, 280 dp
  panel, no hyphenation) on Auto-Check, Adaptive, Phone Text, Auto-Shrink, Progressive, Done List, Tick Badges, Fish
  in Bar, Celebrate, Always On. Rule: a row with (i) + switch keeps its title <= 11 characters (font 1.3 full fits).
- Icons: every row leads with an iOS Settings tile regardless of Icon style (`leadingFor` -> `SettingsTile`: 28 dp
  `MochiListIconTile`, 22.37 % continuous corner, white 19 dp glyph). Icon style now only changes the tab bar (row
  renamed "Tab Icons", group "Tab Bar"). Custom rows (segment / slider / stepper) align their text with list rows
  (tile 28 + gap 15).
- Updates row: the title says the step, the value stays short (Check Now + Up to Date / Failed; Get Update + 0.19.1;
  Downloading + 40%; Install Update; Installing + spinner).
- Label map (before -> after): Remind at task time -> Reminders; Progress view -> Progress; More for Today -> Layout
  (page "Today Layout"); Show percentage -> Percentages; Class 11 and 12 headers -> Class Headers; In-app sounds ->
  Sounds; Play on silent -> Play on Silent; Add widget to Home Screen -> Add Widget; Check for updates -> Check Now;
  Check automatically -> Auto-Check; Replay the guide -> Replay Guide; Reset tips -> Reset Tips; Reset to defaults ->
  Reset to Defaults; Follow system text size -> Phone Text; Interface size -> Interface; Shrink while scrolling ->
  Auto-Shrink; Blur under the top bar -> Blur; Progressive blur -> Progressive; Blur strength -> Strength; Menus open
  -> Opens; Completed tasks -> Done List; Weeks shown -> Weeks; Week starts on -> Week Starts; Badge animation -> Tick
  Badges; Confetti on ticks -> Confetti; Fish in progress bar -> Fish in Bar; Celebrate 100% -> Celebrate (group
  "100%"); Ignore phone settings -> Always On; Icon style -> Tab Icons. Accent row lost its empty spacer line.

### B. Creative moment #2, "The tick swims free" (`ui/components/DayDone.kt`)
Spec: project workspace `research/creative-moments.md` section 2. No new setting: it follows Effects > Tick Badges
(`tickBadge`) and Reduce motion.
- Trigger: the tick that finishes today (same rule as the old Strong burst, `TodayScreen.burstFor`): a task tap or
  swipe, the last subtask of the last list, and the day sheet for today (`DaySheet` `finishes`). Full motion replaces
  the Strong burst (the tap keeps its normal tick sound + Click haptic, no particles); calm keeps the Strong burst and
  the end block fades in (420 ms).
- One clock: `DayDoneMoment` (LocalDayDone, NeetApp) bumps one Long state per frame; `time()` = base ms (scaled by
  Motion speed). Read in the draw phase only by: the bound badge (`RoundCheck(handoffId = task/subtask id)` takes its
  pose from `badgePose`), the overlay (`DayDoneOverlay`, above sheets and toasts, below confetti), the end block's
  mark and words, and the date wheel's bubble. No recomposition per frame.
- Beats (`DayDoneBeats`, base ms): 0-760 the badge award without its shine; 760-950 the white tick lifts 4 dp and
  morphs from exactly the badge's stroke (centre line, 9 % width, round caps) into exactly Tickfish's checkmark body
  (`TickFit`: Procrustes fit of the koi's tick-pose spine (`KoiFish.spine`, `TickfishRenderer.tickSpine`) onto the
  tick polyline; drawn as round-capped segments); 950-1010 cross-fade to the real koi; 950-1250 it unbends (tick
  1 -> 0), turns accent, grows to 1.15x the mark, a ring ripples on the badge; 950-2250 one cubic curve up and over
  into the mark nose-first in the icon heading (GuideHost-style steering: angular inertia on the heading, body
  wave / tail beat / turn bend from speed, 240 Hz fixed sub-steps; the target is the live mark rect, followed by a
  critically damped spring so layout changes and scrolls never make it jump); 2250-2620 one small hover loop;
  2600-2900 bends back into the tick and docks exactly on the mark (centre, size, rotation 0, same fin phase); the
  words "All done for today" / "Enjoy the break." blur in by word (`MochiBlurRevealText` driven by `progress`);
  2700 Settle sound (+ Click haptic with Vibration on); 2900 the still mark (`AllDoneBlock`) takes over; 2900-3060
  the source badge redraws its tick; 3080 still.
- Today's vial: the wheel holds today's fill until Leave (1250) then fills to the brim (spring 0.8 / 150) and one
  bubble rises (`drawCard(bubble)`, 1150 ms).
- The finishing row lingers 1450 ms / speed instead of 900 ms (`setDone` / `setSubtaskDone` `lingerMs`) so the fish
  leaves it before it moves to Done.
- Skip: any touch (`SkipOnTouchNode`, Initial pass, `sharePointerInputWithSiblings`, never consumed) jumps the clock
  to End.
- Undo (the toast; also any reopen of the source while it runs): from the fish (or the still mark) back onto the
  live badge in 300 ms, cross-fade, morph back to the stroke (400), then the badge unticks (220). Before 950 it is a
  calm reverse on the badge.
- Swipe / day sheet: the row moves at once, so the badge that plays is the one that shows the task ticked (Done row,
  bound by id). If no bound badge starts within 260 ms (Done list hidden, off screen) the overlay draws the badge
  itself where the tap was (no 3D turn there).
- Today's all-done empty state is now `AllDoneBlock` (76 dp still Tickfish mark + the words), also above the day
  sheet's Done list for today. "A clean slate" (nothing planned) is unchanged.
- Untested on a device: all of B (AGSL koi colours at the badge size, 120 Hz under load, sound timing, the skip
  touch sharing on ColorOS, the day sheet's scaled layer, dark mode), and A at the owner's real font / display size.

## v0.20.0 changes (16 Dec 2026)

Built on v0.19.0 (versionCode 20, versionName 0.20.0, DB still v4: no schema change, no new setting). Same signing key
(`FINNISH_SIGNING=/workspace/tools/finnish-signing.properties`, cert SHA-256 f26e157d...), installs over v0.19 and keeps
all data and settings. Not run on a device or emulator (no Limrun). Verified by a release build, `:app:testReleaseUnitTest`
(new `V20DropTest`: beat order, velocity-matched path, landing on target, press spring), `apksigner verify`, and JVM
frame renders (Robolectric native graphics + Roborazzi) of every case at 20 ms steps (wheel today / tomorrow / next
week / fast typing, day grid, calm, dark). Spec: project workspace `research/creative-moments.md` section 1; research
notes: `research/drop-research.md`.

### Creative moment #1, "The drop" (`ui/components/Drop.kt`)
- Trigger: Return (or the sheet's check button) on a NEW task in the + sheet (`AddTaskContent.save`), never edits. The
  field clears and keeps focus and the keyboard in the same frame; the drop is decoration on top (overlay takes no
  touches). Follows Effects > Tick Badges (`tickBadge`) and Reduce motion like the badge tick: off = calm version (no
  flight, the day's tile does one soft press, the save sound as before).
- No flight (save sound `Settle` as before) when: Today is not the page on screen (other tab or a pushed page), the
  progress view is not composed or scrolled out of sight, or 3 drops are already in the air (`DropBeats.MaxInAir`).
- One clock: `DropMoment` (LocalDrop, NeetApp) bumps one Long state per frame while a drop lives; read in the draw phase
  only by `DropOverlay` (drawn just above GooeyAddSheet, so above its scrim, below toasts), the sheet's neck, and the
  wheel / grid (press, held planned mark). Base ms at Motion speed Normal, clock x `Speed.factor`, x1.35 for a Return
  within 600 ms of the last (rapid version).
- Beats (`DropBeats`): 0 the words become a pill (card colour, hairline) exactly where the text was (`TextMeasurer`
  at Return, title field's `onGloballyPositioned`); 0-140 it rises, ease-in (held by the neck, then quick); the sheet's
  edge is pulled up after it (`forEachNeck`: a bump blob + the pill as one Mochi `drawMochiMetaball` frame in
  GooeyAddSheet's blob Canvas, under the form, in the + button's colour because the sheet frame has blend 0; fuse =
  `proximityFuse` with restGap = the gap at 140 ms, so it breaks exactly then); 140 `LiquidPinchOff` + the edge recoils
  with one small damped wobble (`recoil`, added to the sheet's top); 140-460 flight, velocity-matched at the pinch: two
  cubic Hermite pieces through an apex just above the tile's rim and beside it (on the side the pill came from), so it
  is tossed over the rim and falls in (end speed = 2 x mean fall, like gravity); the pill rounds into a drop by 300
  (words shrink whole and fade by 260, colour card -> accent 150-300), squash and stretch along the velocity (area
  kept, up to 1.3), one quick prolate / oblate wobble after the pinch; 460 contact: `LiquidCoalesce`, the drop flattens
  1.45 x 0.55 and merges (48 ms), one ring on the liquid surface (white ellipse) or around the tile's dot (accent
  circle) when the tile has no liquid, clipped to the tile; the tile presses in by 4 % on Mochi's PressDown token as an
  impulse response (`pressImpulse`, peak ~40 ms, gone by ~200). End 700.
- Landing point (`DropTarget.locate`): the wheel publishes any day's projected tile rect (same projection as its draw);
  liquid surface when the level is >= 0.1, else the tile's dot. Today's level waits for the drop (`landDelayMs`) and
  then springs to the new value with a slosh kick (open question in the spec: kept, the drop lands in the liquid).
  An upcoming day's planned dot waits for its drop (`pending`). Day grid: lands low in the day's square; an upcoming
  square fills from the bottom and settles into its planned tint (`dropFill`), today's square fill waits for the drop.
- Off-screen day (wheel |u| > 2.5, or a day not on the grid): the drop leaves over the wheel / grid past the edge;
  at 400 the wheel peeks a third of a tile that way (`peek` Animatable added to the offset in the draw only: Present
  token released with a velocity, travels out and back by itself; no haptic ticks) with a soft `LiquidCoalesce`; the
  "Planned for" toast as before.
- Android 12 and below: Mochi's metaball has no shader, so the neck is two plain shapes (the bump and the pill); the
  rest is identical. The JVM renders also take that path, so the neck's gooey join is not visible in them.
- README: new Moments clip "The drop" (`ReadmeMoments` clip 6, `scripts/readme-media.py` "the-drop").
- Date wheel "two days overlapping at the outermost tile" report: not reproduced in any single frame rendered this
  session; a two-column contact sheet of wheel frames shows exactly that picture at its seam (one frame's Fri next to
  the next frame's Mon), so it is likely a contact-sheet artefact. Left unchanged (root cause not established).
- Untested on a device: all of it (AGSL neck at 120 Hz, sound timing against Room latency, the pill's position with the
  owner's font scale, dark mode / Liquid Glass colours of the neck, ColorOS IME timing).

## v0.21.0 changes (17 Dec 2026)

Built on v0.20.0 (versionCode 21, versionName 0.21.0, **DB v5**). Same signing key
(`FINNISH_SIGNING=/workspace/tools/finnish-signing.properties`, cert SHA-256 f26e157d...), installs over v0.20 and keeps
all data and settings. Not run on a device or emulator (no Limrun). Verified by a release build,
`:app:testReleaseUnitTest` (new `V21LogicTest`: tick-size default and its one-time switch, copy subtask rule; new
`MigrationV5Test`, Robolectric: a real v4 file built from `schemas/.../4.json` with chapters, a custom order, columns,
ticks and tasks, opened by Room with every migration, then rename / add / delete / reset order / copy on that data;
run it with `-Probolectric.deps=<project workspace>/work/robolectric-deps` offline), `apksigner verify`, and JVM
renders (Robolectric native graphics + Roborazzi, scratch test, not committed) of Today + its menu, the Copy Tasks
sheet, tomorrow's day sheet (rows, tick, linger, + sheet above it, copy), Syllabus + menu, Add Chapter, Edit
Chapters, Rename, a custom chapter page and its menu. Research: project workspace `research/v21-ux.md`.
**Mochi stays b22d6a5** (see Libraries).

- **Day sheet = Today's list** (`DaySheet.kt` `DayContent`): the rows are TodayScreen's `TaskRow` / `TaskGroup` /
  `SubtaskRow` (now `internal`, each with an optional `accessory` slot for the day sheet's Move / Copy menu `MoveMenu`),
  in `NeetListCard`s (non-lazy), with `rowReorder` (non-card mode, like subtasks) for open and done groups, the inline
  `QuickAddRow` subtask field, `AddSubtaskRow` reused as "New Task" (today and upcoming days: `AddSheetState.show(day)`
  presets the + sheet's day, `AddTaskContent(presetDay)`). Ticks go through `vm.setDone` / `setSubtaskDone` / `reopen`
  (linger, Completed / Reopened / Deleted toasts with Undo, confetti; the day-done moment only when the sheet shows
  today). `TodayViewModel.dayTasks(day)` builds open / done like Today (linger set, the same expansion sets: open lists
  start expanded, done lists collapsed); `vm.day()` is gone. `finishesDay` now requires the id to be in today's list
  (a tick on another day could otherwise toast "All done for today"). The sheet rides above the IME
  (`WindowInsets.ime` in its layout). **Z-order in NeetApp changed**: DaySheet is drawn BEFORE GooeyAddSheet, so Edit
  and New Task open the + sheet above the day sheet (its BackHandler, registered later, closes first). The drop never
  flies while a day sheet is open (`drop.todayShown`).
- **Copy Tasks** (`CopySheet.kt`, `CopySheetState` / `LocalCopySheet`, `CopySheetHost` in NeetApp after DropOverlay;
  a MochiSheet, so it sits in the window overlay above the day sheet): the day's tasks with `RoundCheck(badge = false)`
  selection (unfinished pre-selected), chips Unfinished / All / None, To = Today / Tomorrow / Next Week (next Monday)
  / Date (inline `MochiCalendar`), filled check in the header + "Copy N Tasks to X" button. Default target: past day
  -> Today, today or upcoming -> the next day. Opened from Today's new ··· (`NeetBarMenu`, the Syllabus menu's
  behaviour: "Copy Tasks…", "Carry Over" = one-tap copy of today's open tasks to tomorrow (short label: the icon menu is narrow)) and the day sheet header's
  DocOnDoc button. `TaskRepository.copyTo` rules unchanged except `subtasksToCopy`: unfinished subtasks, or ALL of
  them (unticked) when every one was finished.
- **Chapters** (`ui/syllabus/ChapterEdit.kt`: `ChapterRenameDialog`, `ChapterDeleteDialog`, `AddChapterSheet`):
  - DB v5 `Migrations.V4_TO_V5`: `ALTER TABLE chapter ADD COLUMN custom INTEGER NOT NULL DEFAULT 0`
    (`@ColumnInfo(defaultValue = "0")`), schema `5.json`. NCERT ids, titles, order, ticks untouched.
  - `SyllabusRepository.renameChapter` (blank = NCERT name from `NcertSyllabus.titleById`; added chapters keep theirs),
    `addChapter(subject, name, afterId)` (null = end, `AT_START`; id `cus_<12 hex>`, ncertNumber 0, classLevel = the
    chapter before it, the subject's order rewritten 1..n; max 40 added per subject, names <= 60 chars),
    `deleteChapter` (custom only; ticks cascade), `resetOrder` now `(classLevel - 11) * 1000 + n` for NCERT and
    `+ 500 + i` for added chapters (end of their class).
  - UI: Syllabus ··· = Add Chapter / Edit Chapters (the old "Reorder chapters", same route) / Edit Columns. Edit
    Chapters page (`EditOrderScreen`, title "<Subject> Chapters"): tap a row = rename (RowHighlight), added chapters get
    a red trash button, "Add Chapter" button above Reset; subtitle "Added by you" or "NCERT ch. n · <NCERT name>" when
    renamed. Chapter page ··· (`NeetBarMenu`): Rename, Add Chapter After, Delete Chapter (custom only; pops back);
    title "Your Chapter" and "Physics · Added by you" for added chapters. Grid: an added chapter shows "•" in the
    number slot. `ChapterRowUi.custom` / `ncertTitle`; `SubjectUi.customOrder` sorts added chapters last.
- **Tick size default Large** (`AppSettings.gridCell = GridCell.Wide`): new key `tickV21` (written with every save).
  `tickSizeOnRead`: no stored value -> Large; stored Regular without the marker (pre-v0.21; the app wrote every key the
  first time any setting changed, so it cannot be told from a real choice) -> Large once; anything else, or anything
  saved since v0.21 -> kept. Reset to Defaults -> Large. `toSettings` / `writeTo` are `internal` (tests).
- Untested on a device: everything above (day-sheet swipes / reorder / inline subtask with the real keyboard, the +
  sheet over the day sheet on ColorOS, Copy sheet detents at the owner's font size, chapter dialogs).

## v0.22.0 changes (17 Dec 2026)

Built on v0.21.0 (versionCode 22, versionName 0.22.0, DB still v5). Same signing key, installs over v0.21 and keeps all
data and settings. Not run on a device or emulator (no Limrun). Verified by a release build, `:app:testReleaseUnitTest`
(new `V22DayTurnTest`: once-per-day rule, first install, same day, clock back, skipped days, long gap cap, streak roll,
settings round trip + Reset keeps the day, moment begin / skip / flush), `apksigner verify`, and one JVM frame run
(Robolectric + Roborazzi scratch test, not committed) of the wheel version at 0-3300 ms: starts on yesterday, cap
draws, one-tile turn, dot pops, list rises, the streak line sits in the gap above the first card without touching it. Spec: project
workspace `research/creative-moments.md` section 3; research notes: `research/day-turns-over-research.md`.
**Mochi stays b22d6a5.**

### Creative moment #3, "The day turns over" (`ui/components/DayTurn.kt`)
- `DayTurnRules.decide(lastSeen, today)`: 0 (never stored) = first install / first v0.22 run -> nothing, store today;
  same day -> nothing; clock went back -> nothing, store today; else play from `max(lastSeen, today - MaxSpin(7))`,
  sealed only when the start tile is the last day seen. `streakFrom`: N-1 -> N only after yesterday and N >= 2.
- Settings: `dayTurn` (Effects > New Day > Day Turns Over, default on, counted in the Effects summary) and
  `lastSeenDay` (epoch day; state, kept by `keepState`). Written by `DayTurnMoment.markSeen` when the moment ends or is
  skipped, or by `flushWrite` when nothing plays.
- `DayTurnMoment` (LocalDayTurn, NeetApp; plain fields set in composition: enabled, reduce = mochiReduceMotion(),
  speed, lastSeen, markSeen, todayShown (same rule as the drop), playSettle, replay). `ProgressCard` calls
  `begin(today)` in a `remember` once Today's data is loaded and Today is on screen (idempotent per day,
  `DayTurnSession.handledDay`), then `run(plan)` in a LaunchedEffect: one linear clock 0..2900 base ms at the Motion
  speed (calm 0..2500). Everything reads `plan.t()` in the draw / layer phase only.
- Skip: a root `pointerInput` on the MochiNavHost (Initial pass, never consumes) calls `skip()` on any press:
  `t()` jumps to the end, the wheel's visual turn snaps home (`onSkip`), the day is stored.
- Wheel (`DayWheel(turn = ...)`): the real `offset` stays on today; the turn is `turnShift` (visual offset added in the
  draw and the liquid physics, like `peek`), so a finger catches the wheel on today with no jump. Beats: 0-300 seal
  (sealed tile's slope / waves -> 0, cap line (2.4 dp, near-white) drawn left to right on the surface, a white line near
  the top on a full vial + one 4.5 % bob 140-460; nothing on an empty day); 300 `turnShift.animateTo(0, SettleSpring)`
  from rest (critically damped: same time for any gap, so a long gap spins faster), detent ticks muted, one haptic
  tick + `LensClick` when it enters today's detent; 620-1000 today's dot pops in (`dotPop`); cap fades 1100-1500
  (the tile returns to the live slope smoothly).
- Streak line (`DayTurnStreakLine`, wheel mode, only with Show streak on and streak > 0): flame + `MochiCounterText`
  in a zero-height layout 2 dp under the wheel (sits in the gap above the first card, no layout change); blur-in
  900-1250, rolls at 1000, blur-out 2500-2850 (`mochiBlurReveal`). Grid mode: the card's own `Streak` rolls at 1000.
- Grid (`ActivityGrid(turn = ...)`): the sealed day's cell crossfades from its old today look (accent outline + fill
  height) to its final shade over 0-420; today's cell traces its outline 380-900 (`PathMeasure`), then one
  `MochiSoundCue.Settle` + soft tick.
- List arrival: `Modifier.dayTurnArrive(today, index)` (rise 14 dp + alpha; blur only on the empty block) on
  "A clean slate" and, through `neetListSection(arrive = ...)` (new optional param, applied to every slice of the
  card so it moves whole), Today's open section (index 0) and Done (index 1). 450 ms + 45 ms per index, 420 ms ease-out.
- Calm version (Reduce motion): no turn, seal, sound or arrival; the streak line fades in and out (alpha only).
- Test hook (every build, harmless): `adb shell am start -n com.basharat.neet/.MainActivity --es dayTurnTest 1`
  (yesterday), `3`, `10` (long gap), `first` (first install, nothing plays), `today` (nothing). Opens on Today.
  Settings > Effects > New Day > Play it now = `replay()` (last seen = yesterday, pop to Today).
- Untested on a device: all of it (sound timing at app start, 120 Hz feel, the streak line's fit at the owner's font
  scale, ColorOS cold-start timing of Today's data).

## v0.23.0 changes (17 Dec 2026)

- **Streak flame = Apple fire emoji** (`res/drawable-nodpi/emoji_fire.webp`, 160 px lossless, from iamcal/emoji-data
  img-apple-160; NOTICE entry, personal use like SF Pro). One composable: `ui/components/StreakFlame.kt`
  (`StreakFlame(size, lit, days, pop)`): unlit = desaturated at 0.38 alpha; drawn 6 % of its size higher than the row
  centre (the emoji's weight sits low); one breath (scale 1.16 from the base) when `days` goes up, never on first
  show or under Reduce Motion; `pop` = outside clock (DayTurn roll uses `StreakFlameDefaults.bump`). Used in
  ActivityGraph `Streak` (18 dp), `DayTurnStreakLine` (15 dp), Settings PreviewCard (17 dp) and the Study Streak row
  (`FlameTile`: emoji alone in the 28 dp tile box, no coloured tile; new `SwitchRow(title, lead, ...)` overload).
  `SFIcons.FlameFill` / `Flame` are no longer used for the streak.
- **"The badges travel"** (creative moment #5; research: project workspace `research/badges-travel-research.md`):
  `ui/syllabus/BadgeTravel.kt`. Mochi `mochiNavSharedElement` on the grid row's name + six `RoundCheck`s
  (`StageCircle(sharedKey, quiet)`) and on the chapter page's headline name + trailing checks; keys
  `badge/<chapterId>/<columnId>`, `chapterName/<chapterId>`; `ContentScale.Fit`. Only the ARMED row registers
  (pointerInput Initial pass on touch down + onClick), so the grid never carries hundreds of shared handles (Mochi's
  `isSharedActive` is O(n^2) per draw). Flights are Mochi's (move lerp + parabolic arc, container clip, caller
  presentation, predictive back): nothing animates per frame on our side. No per-badge stagger (needs a Mochi fork
  or an own overlay; deliberately not done). `BadgeTravel.covered` = chapter whose page is on top (set by
  ChapterScreen's DisposableEffect); grid badges of that chapter settle without award (`RoundCheck(quiet = ...)`).
  Setting `badgesTravel` (default on, Effects > Ticks > "Badges Travel"); off or Reduce Motion = nothing registered =
  the v0.22.0 transition. Tests: `V23BadgesTravelTest`.


## v0.24.0 changes (17 Dec 2026)

Built on v0.23.0 (versionCode 24, versionName 0.24.0, DB still v5). Same signing key. Not run on a device. Verified
by a release build, `:app:testReleaseUnitTest` (new `V24FishLeapTest`, Robolectric) and a scratch JVM frame-strip
run (Robolectric + Roborazzi, deleted before commit): light, dark, untick mid-leap, ticked on the chapter page then
back, scroll mid-leap, Play it now. Spec: project workspace `research/creative-moments.md` section 6; research:
`research/fish-leap-research.md`. **Mochi stays b22d6a5.**

### Creative moment #6, "The fish leaps the row" (`ui/syllabus/FishLeap.kt`)
- `FishLeapMoment.shared` (one leap at a time). Trigger = the grid tap that completes the row
  (`FishLeapRules.completesRow`: last remaining column, any column count). `onGridTap` arms it (holds the old count);
  `GridRow`'s `LaunchedEffect(row.id, row.complete)` starts it ONCE when the row shows complete (the arm is consumed;
  recomposition, scrolling back, process restore never replay; an arm older than 2.5 s expires).
- One linear clock (base ms x Motion speed, x1.3 when the completing tap is within 650 ms of the previous grid tap).
  Beats: 0 the last badge's award; 600 the koi slips out of badge 1; hops of ~550 ms total (85..130 ms each,
  x0.93 shorter each, height ~ duration^2, touch-and-go); dive 210 ms (quadratic arc) into the counter; counter roll
  300 ms; shine band across the badges (60 ms before impact, 140 ms spread, 280 ms each). Ends ~1.7 s.
- Drawn by `FishLeapOverlay` in SyllabusScreen's root Box (over the list, under pinned labels / tab bar), composed
  only while active, clipped to the list viewport, no pointer input. Positions are live `localToWindow` reads of
  `RowGeo` (badges by column, counter, sideways strip), so scrolls and strip drags are followed; badges are leapt in
  column order (RTL leaps right to left); a scrolled strip only uses badges inside it. Fish = `KoiFish` Kohaku,
  markings = subject colour darkened, length 0.8 x tick size, shadow on the card, heading on a critically damped
  angular spring (1/240 s sub-steps). 4 droplets per landing (3 at the counter). Nothing allocated per frame.
- Badges: `RoundCheck(ping = ...)` new optional draw-phase hook; only the leap row passes it
  (`FishLeapMoment.badgePose`: dip 1.08 x 0.92 damped sine, dent, ripple ring, shine). `Pose` is now public.
  The award shine band brush is cached in `BrushCache.band` and moved with a translate (was a new Brush per frame).
- Counter: the leap row shows `LeapCounter` (digits roll old grey -> new subject colour, "/N" crossfades; home and
  preview versions pop); every other row keeps its plain Text.
- Sound: per landing the tick's own cue (`ToggleOn`, or `Snap` when AppHaptics routes ticks), dynamic scale 0.5..0.62,
  rate 0.90 -> 1.12 even in log-pitch, dive 1.14; straight on MochiSound (NeetApp `leap.playNote`). Haptics only
  with Vibration on: AppHaptics Tick 0.3..0.5 / Click 0.55 with the new `withSound = false`, else Mochi microTick /
  lightClick (Strength applies).
- `SyllabusCelebrations`: while the leap is busy, no heavy haptic and the toast waits for the dive (<= 1.6 s).
- Cancel / skip: untick (or the row showing incomplete) = fish fades 180 ms, started dips finish, counter true at
  once; row disposed (scrolled away, subject switch) or Syllabus not shown (`shown` = tab 1 and no page pushed) =
  ends at once; row scrolled out of the viewport = fade. A second row finishing during a leap gets none.
- Chapter page: a completing tick there calls `armHome`; `awaitHome` (SyllabusScreen) waits for
  `BadgeTravel.covered == null` and Syllabus shown, +350 ms, then the row plays it with the counter popping (it read
  6/6 already). Expires after 30 s or 1 s unclaimed; untick on the page disarms.
- 100 %: NeetApp `LaunchedEffect(celebration.playing)` -> `onCelebration()` (ends any leap, drops a pending home).
- Setting `fishLeap` (default on, Effects > Ticks > "Fish Leap", counted in the Effects summary) + "Play it now".
  Reduce Motion or off = nothing (v0.23 behaviour).
- Test hook (every build, harmless, no data change): `adb shell am start -n com.basharat.neet/.MainActivity --es
  fishLeapTest play` = Play it now (goes to Syllabus, plays on the topmost chapter row fully on screen).
- Untested on a device: feel at 120 Hz, the note run's loudness on the phone speaker, haptics on the OPPO motor, RTL
  and very large custom column counts on screen (logic covered by tests).


## v0.25.0 changes (17 Dec 2026)

Built on v0.24.0 (versionCode 25, versionName 0.25.0, DB still v5, new setting `widgetBadge`). Same signing key. Not
run on a device or emulator. Verified by a release build, `:app:testReleaseUnitTest` (new `V25WidgetBadgeTest`,
Robolectric NATIVE graphics: inflates the layouts and every AVD) and `apksigner verify`. Research: project workspace
`research/v25-research.md`. **Mochi stays b22d6a5.**

### Creative moment #4, "The badge on your home screen" (widget, Android 12+)
- Badge mode = Android 12+, Effects > Ticks > "Widget Ticks" (`widgetBadge`, default on, counted in the Effects
  summary) and Reduce Motion off (`WidgetLook.badgeMode`). Otherwise the v0.14 image circles, untouched (CheckKey).
- Rows: `BadgeTaskRow` uses Glance's `CheckBox` (onCheckedChange = ToggleTaskAction, new state in
  `ToggleableStateKey`). **`res/layout-v31/glance_check_box_view.xml` overrides Glance's own layout**: a 48 x 48 dp
  CheckBox, button = `widget_badge_button` (ring / cookie / fill; Glance tints it accent when ticked, `box` grey when
  open), foreground = `widget_badge_mark` (white tick, never tinted). Keep `android:tag="glanceCompoundButton"`; re-check
  this override when bumping Glance. The drawables + spring interpolators are GENERATED by
  `scripts/gen_widget_badge.py app/src/main/res` (circle and Mochi Cookie7Sided with the same 56-cubic
  command list, so `pathData` can morph). Never hand-edit one keyframe without the matching transition.
- A row's structure must not depend on its checked state (the time label stays, emptied, on a finished row): list
  items are reapplied in place, and a structure change would re-inflate the row and cut the animation.
- `WidgetTicks`: a widget tap (`ToggleTaskAction`, badge path) holds the row's top-level task in its old section
  (`WidgetModel.from(tasks, held)`), writes under a FIFO Mutex, redraws at 330 ms (ring + count) and releases +
  redraws at 1150 ms; a newer tap supersedes the older batch; holds expire after 4 s; `WidgetSync` waits for the
  330 ms beat. In memory only (a killed process = plain order next redraw).
- Header: `DoneMedal` (our `layout/widget_done_badge.xml` through Glance `AndroidRemoteViews`, not clickable, tinted
  with `setColorStateList(..., "setButtonTintList", day, night)`) is always present in badge mode; its checked state
  = all done, so the launcher plays it springing out of the ring.
- Known: a row whose position is taken by a different task in a different state (new day, a delete in the app) may
  show that state's short transition once; the launcher's own sound plays nothing (no tick sound on the widget).

### The drop, refined (`ui/components/Drop.kt`, DayWheel, ActivityGraph, TodayScreen)
- Today's level / grid fill eases to its new value at once (critically damped) instead of waiting for the landing
  and then falling; the slosh kick moved to `DropTarget.contact` (today's tile only).
- `onLiquid` decided on min(live level, settled level), so the landing never switches from surface to dot mid-flight.
- The new drop's `spot` is filled in `launch` (no blank frame at Return).
- `landVisible`: no flight when the landing point is above `topLimit` (status bar + 54 dp) or below the open sheet's
  top; `reduce` = no drop at all (Settle sound); Returns < `JoinMs` (90 base ms) apart for the same day join one
  drop (`Drop.count`, `pending` sums it).
- `TodayEvent.Scheduled.day`: the "Planned for" toast waits `landDelayMs(day)` (<= 700 ms).

## v0.26.0 changes (17 Dec 2026)

Built on v0.25.0 (versionCode 26, versionName 0.26.0, DB still v5). Same signing key. Not run on a device. Verified
by a release build, `:app:testReleaseUnitTest` (new `V26WidgetTickTest`) and `apksigner verify`. **Mochi stays b22d6a5.**

### Widget ticks with no activity (TodayWidget.kt, WidgetRenderer.kt)
- Root cause (read from glance-appwidget-1.2.0 bytecode): `LazyListTranslatorKt` sets the list's
  `setPendingIntentTemplate` to `PendingIntent.getActivity(...)` and `ApplyActionKt` gives collection items fill-in
  intents for the trampoline; outside a collection `RunCallbackAction` and the CheckBox's
  `setOnCheckedChangeResponse` use `PendingIntent.getBroadcast` (mutable for the checked state) to
  `ActionCallbackBroadcastReceiver`.
- Rows: plain `Column` with `defaultWeight` (overflow clipped), `WidgetFit.visible` estimates row heights (48 dp
  rows, two-line titles by length, font scale, time label) and leaves room for the "+ N more" row (34 dp, 26 dp
  small); never ends on a list title with all its subtasks cut; `hiddenCount` counts tasks behind it.
- `WidgetRowsGen`: per widget id, the last row-order signature + a generation in SharedPreferences `widget_rows`;
  even = `Column`, odd = `Box > Column`, so a reorder re-inflates the rows (badges jump to their state) instead of
  re-binding a slot to another task (Column children are keyed by position via `addStableView`). Same order = same
  structure (a widget tap, the 330 ms beat, a second widget instance all reapply in place, so the badge plays).
  `onDeleted` forgets the id. This also fixes v0.25's "a slot may show another task's transition once".
- R8: `-keep` for Glance's `ActionCallbackBroadcastReceiver` added (it is in Glance's manifest too).

### The drop always flies (Drop.kt, NeetApp.kt)
- `landVisible` and `topLimit` removed: on large font / display size the open + sheet's top sits above the landing
  tile, so every drop was cancelled. Other v0.25 drop refinements unchanged.

### Today reorder: attempted, NOT shipped
- Two render rounds (Robolectric + Roborazzi scratch, deleted) fixed the card shape, bulge and highlight but the
  lifted first / last row still drew blank (Mochi's `ListCardClipNode` toggles a layer on press). Loop rule hit:
  reverted. Findings, patch and tests: project workspace `work/reorder-rec/` (findings-v26.md).

## v0.26.2 changes (17 Dec 2026)

Built on v0.26.1 (versionCode 28, versionName 0.26.2, DB still v5). Same signing key. Widget only. Not run on a
device. Verified by a release build, all unit tests (new `V262WidgetRootAdapterTest`) and `apksigner verify`.
**Mochi stays b22d6a5.**

- Blank widget list on ColorOS 15: `RemoteViews$ViewGroupActionAdd.initActionAsync` (API 35 bytecode) applies the
  nested RemoteViews with its target ViewGroup as root parent; `SetRemoteCollectionItemListAdapterAction.apply`
  returns early unless the root parent is an `AppWidgetHostView`. Robolectric's `ShadowAppWidgetHostView` skips the
  real apply, so the test calls `RemoteViews.apply` / hidden `applyAsync` with an AppWidgetHostView parent: nested
  adapter = none on async (control test), root adapter = every row on sync and async, every size.
- `WidgetRenderer.composeViews`: one `runComposition` per size (single size = plain RemoteViews), `WidgetList.attach`
  on each, then `RemoteViews(Map<SizeF, RemoteViews>)` (12+) or `RemoteViews(landscape = wider, portrait)` (11-).
- Picker preview: `previewLayout` (static sample) + `previewImage` PNG rendered from it (light + night).

## v0.27.0 changes (20 Dec 2026)

Built on v0.26.2 (versionCode 29, versionName 0.27.0, **DB v6**). Same signing key, installs over v0.26.2 and
keeps all data. **Mochi stays b22d6a5.**

- **No Chemistry subject.** Just as there is no Biology subject (only Zoology and Botany), Chemistry is split
  permanently into **Physical (8 chapters), Inorganic (4) and Organic (7)**. Subjects are now Physics, Physical,
  Inorganic, Organic, Zoology, Botany. No single/split option, no aggregate Chemistry, no sync system.
- **DB v5 -> v6** (`Migrations.V5_TO_V6`, schema `6.json`; table shape unchanged, the bump runs the data move
  once): NCERT Chemistry chapters move by permanent id (`che11_01` etc. keep their ids, titles, class and ticks).
  Physical keeps the old Chemistry column ids; Inorganic and Organic get copies of the Chemistry columns (same
  names and order) and their ticks are re-pointed to the copies, `doneAt` intact. A chapter added under old
  Chemistry is placed by obvious title words (Organic/Inorganic), otherwise Physical, so nothing is hidden.
  Each new subject's order is renumbered 1..n preserving the old relative order. Overall progress counts every
  chapter once. Old migrations (v2 -> v3) use the frozen old subject-name list, never the new enum.
- **Celebrated mask baselined** on read (`celebratedOnRead`, marker `celebratedV27`): a pre-v0.27 mask reads as
  never-set (-1), so the watcher silently baselines the current six-subject mask (syllabus = bit 6). A branch
  already at 100 % inside old Chemistry cannot replay. Reset to Defaults keeps the mask, no Chemistry returns.
- **Subject picker**: six full labels cannot fit a segmented control at the owner's large font, so Syllabus uses
  one scrollable Mochi chip row (44 dp targets, selected pill auto-centres, edge fades, TalkBack selected state,
  Reduce Motion snaps). Physical/Inorganic/Organic use Chemistry-family orange shades (hex only in AppTheme.kt).
- **Grouping stays editable**: chapter page ··· > Move to Subject moves any chapter between subjects (placed at
  the end of the target; ticks follow by column name, then position; an unmatched tick stays stored against its
  old column, hidden, and returns if the chapter moves back). Add / rename / delete / reorder / columns work per
  new subject exactly as they did for Zoology and Botany.
- Separate 100 % celebrations for Physical, Inorganic and Organic; whole-syllabus moment now layers six liquids.

## v0.27.1 changes (21 Dec 2026)

Built on v0.27.0 (versionCode 30, versionName 0.27.1, DB still v6). Same signing key. **Mochi stays b22d6a5.**

- Owner asked to remove the dots with subject names: the 8 dp subject-colour dot (MochiChip leadingIcon) is
  gone from the Syllabus subject picker pills. That was the only dot-beside-a-subject-name in the app (Move to
  Subject rows never had one). Subject colours stay everywhere else: selected pill fill, liquid progress bar,
  ticks and celebrations are unchanged. Nothing else changed.

## v0.27.2 changes (24 Dec 2026)

Built on v0.27.1 (versionCode 31, DB v6, no schema change). Same signing key (cert f26e157d...), installs over and keeps data.
Built in a fresh Hark workspace: toolchain at /workspace/tc (JDK 21 aarch64, SDK 36, aarch64 aapt2 from
lzhiyong/android-sdk-tools 36.0.0, truststore for the TLS proxy; run Gradle and sdkmanager with the HTTP(S)_PROXY env
unset, the proxy answers 407 to Java). Not run on a device.

- **BarBlur downsampling** (`ui/components/BarBlur.kt`): each blurred level is recorded at `blurScale(radius)` (1/3 for
  radius >= 12 px, 1/2 for >= 6 px, else full) with its BlurEffect radius scaled by the same factor, and drawn back with
  `scale(1/sc)` into its masked layer. The sharp level stays full size. Idea from BitChord's `optimizedHazeEffect`
  (Haze `inputScale = 0.33`); no new dependency.
- Research (24 Dec): BitChord (GPL-3.0, ideas only) vs Finnish. Mochi's glass tab bar already has the iOS 26 lens pill
  (press = lift + spring travel + velocity stretch, drag with edge rubber band, settle to flat) when Style is not Solid;
  Mochi shapes are already G2 (Kyant capsule). Haze was not added: BarBlur is already a true progressive blur.

## v0.28.0 changes (24 Dec 2026) - creative batch 1 of 4 (plan: project workspace work/creative-batches.md)

versionCode 32, DB v6 (no schema change), settings `dayMelody`, `tickRipple` (both default on, in the Effects summary).
Not run on a device.

- **Day Melody** (`ui/components/DayMelody.kt`): notes `res/raw/melody_0..7.ogg` (G4 A4 C5 D5 E5 G5 A5 C6, pitched
  water-drop tones from `scripts/gen_melody_notes.py`, numpy + ffmpeg libvorbis). `noteFor(k, finishesDay)`: k = ticks
  already done today (`TodayScreen.ticksDone`: a list counts its done subtasks, a task 1); weekday phrase of 8 notes
  from 0..6, repeating; the day's last tick = note 7 (C6). `ConfettiState.burst(note = n)` plays the note through the
  TickSound defer instead of the cue (falls back to the cue if the note can't play). Own SoundPools (sonification +
  media fallback) with LensClick's gate rules; fields set in AppTheme from `sounds`, `soundsIgnorePhone`, `dayMelody`.
  Only Today's ticks (task, subtask, finishing tick); the day sheet, widget and guide keep the old cues.
- **Ripple** (`ui/components/TickRipple.kt`): `Modifier.tickRipple(state)` on Today's page Box; `launch(rootPos)` from
  `tickTask` / `tickSub` / `finishDay`. One AGSL RenderEffect (API 33+), up to 3 rings (uniforms r0..r2 =
  x, y, t, amp px), speed 820 dp/s, band 20 dp, amp 6.5 dp x (1 - t/0.95)^2, shrinking with radius; crest highlight.
  No RenderEffect and no frame clock at rest. Shader compile failure -> silently no effect. Off with Reduce Motion.

## v0.29.0 changes (24 Dec 2026) - creative batch 2 of 4

versionCode 33, DB v6 (no schema change), settings `inkFade`, `koiHatch` (default on, in the Effects summary). Not run
on a device.

- **Ink that fades** (`ui/syllabus/InkFade.kt`): `InkModel.ink(row, rev, now)` = exp(-(days since newest column tick or
  revision - 0.5) / S), S = (4 + 4 x ticked columns) x (1 + 0.6 x revisions) days, max 120; never-studied = 1.
  `InkStore` = SharedPreferences "ink" (`chapterId -> "count,at,previousAt"`, a mutableStateMap), loaded by Syllabus and
  the chapter page; `toggleToday` marks / takes back today's revision. `Modifier.inkFade(ink, seed, animate)` on the
  grid row's name: AGSL alpha mask (fBm patches + specks, floor ~0.32 inside patches, x(1 - 0.25 fade)); a rise > 0.06
  plays a 1.1 s ragged left-to-right soak from the old level. No RenderEffect when ink > 0.97. API < 33: alpha
  0.42 + 0.58 ink. Chapter page: "Memory" section (Revised Today + Fresh / Fading / Faint / Almost gone) when the
  chapter has ticks or revisions.
- **A koi per chapter** (`LiquidProgressBar(koi = subject.chaptersDone)`): FishCount 6 -> 10 (per-fish arrays
  extended); `koiLimit` = count clamped 1..10 (null = LegacyKoi 6, the Settings preview / setting off). Width-fit rule
  unchanged for the first six, 0.8 lengths apart after. A rise on the same subject marks new slots Pending; the next
  step hatches them (random spot in the water, ripple + 3 bubbles, easeOutBack growth over 1.5 s with faster tail
  beat). `KoiSeen` (process map key -> last count) makes a hatch missed while the pond was disposed play when it comes
  back. Subject switch never hatches. Needs Fish in Bar and no Reduce Motion to animate.

## v0.30.0 changes (24 Dec 2026) - creative batch 3 of 4

versionCode 34, DB v6. Settings `pondTime`, `examMoon`, `sinkFloat` (default on, in the Effects summary) and `examDay`
(Int epoch day, default 20942 = Tue 4 May 2027, kept by Reset like lastSeenDay). `TaskUi.planned` (created on an
earlier day than its due day). Not run on a device.

- **Pond keeps time** (`ui/components/PondClock.kt`): sunrise equation at lat 30 N with solar noon from the UTC offset
  (lon = offset x 15). `PondLight(dawn, golden, night, sleepy)`; LiquidProgressBar re-reads it every minute
  (`sim.light`) and `drawLight` tints the liquid inside its clip (pink 0.22, gold 0.24, night navy 0.30-0.38 + moon glow
  and 7 shimmering strokes at ~72 % of the fill). `sleepy` (00:00-04:30, 20 min ramps) slows koi speed x0.4 and tail
  beat. Needs Fish in Bar.
- **Exam moon** (`ui/components/ExamMoon.kt`): in Today's bar actions before ···. lit = 1 - (daysLeft mod 29.530588) /
  29.530588 (full on the exam day and each lunation before it); waxing light right, terminator ellipse via Path ops;
  glow ~ lit^2; maria clipped to the lit part. Tap = toast (days left; date + full moons left = ceil(days / 29.53)).
  Hidden after the exam. Effects > Exam: switch + Exam Day (MochiDateField popover, today .. +3 years).
- **Sink & Float** (`ui/today/SinkFloat.kt`): `Modifier.sinkFloat(state, id, planned, order, today)` on Today rows.
  Sink: Carry Over calls `sink(ids)` before copying; rows dip 12 dp / alpha -45 % (fast down, slow up, 1.2 s, 70 ms
  stagger) with 5 accent bubble rings rising. Float: `arm(context, today)` once per day (prefs "sinkfloat"
  lastFloatDay), start = +600 ms, 80 ms stagger over today's open planned rows: rise 18 dp with easeOutBack, 3 drops
  falling. Off with Reduce Motion.

## v0.31.0 changes (24 Dec 2026) - creative batch 4 of 4

versionCode 35, DB v6. Setting `pinchSky` (default on, in the Effects summary). Not run on a device.

- **Pinch to the sky** (`ui/syllabus/SkyView.kt`): `SkyState.anim` p 0..1. `Modifier.skyPinch` on Syllabus's outer
  Box reads two-pointer gestures at the Initial pass (one finger passes through): active past 7 % scale change,
  p = startP + (1 - scale) / 0.5, consumed while active; release opens past 0.35 (from closed) / stays open past 0.65,
  spring 0.86 / 140 (Reduce Motion snaps); haptic tick on open. ··· > Night Sky opens it. The grid layer scales to
  0.9 and fades 85 %, the pinned labels fade. `SkyOverlay`: night gradient + 110 dust stars; 2 x 3 cells, each a
  seeded wandering chain (per subject + chapter count) normalised into the cell; stars lift in study order
  (p 0.08..0.93), lines draw in from p 0.55, labels from 0.6; star brightness / size by chapter percent, done = subject
  halo; twinkle on a frame clock that runs only while p > 0. Tap (p > 0.9) a cell = onSelect(subject) + close.
  BackHandler closes. TalkBack: one description with each subject's chapters done.

All four creative batches (v0.28.0 to v0.31.0) shipped 24 Dec 2026. Plan / status: project workspace
work/creative-batches.md.

## v0.32.0 changes (24 Dec 2026)

versionCode 36. Removed (Tariq's call): Sink & Float, Pond Keeps Time, Pinch to the Sky (SinkFloat.kt, PondClock.kt,
SkyView.kt, settings pondTime / sinkFloat / pinchSky, TaskUi.planned). Exam Moon stays.
Fix: koi vanishing after a hatch. `fits` needed room(i) fish lengths of liquid, so on a short bar koi past the first
faded right after hatching. In koi mode (`koiMode`, a koi count is passed) a koi only needs 0.9 lengths and
`fitScale` shrinks every koi (down to 0.4x) so room(koiLimit - 1) fits the liquid.

## v0.33.0 changes (24 Dec 2026)

versionCode 37. Setting `tickSplash` (default on, Effects > Ticks, enabled only with tickBadge). Not run on a device.

- **Real water** (`ui/components/TickRipple.kt`, same API): `WaterSim` = 2D wave equation (Hugo Elias:
  next = (4 neighbours / 2 - prev) x 0.9935) on 5 dp cells at a fixed 240 steps/s (max 6 per frame), zero edges
  (reflect). `launch(pos, strength = 1, radiusDp = 11)` = smooth cosine dent. Each frame CPU packs slope x / y
  (sqrt-encoded, signed) + height into an ARGB bitmap (1 px per cell); AGSL samples it with a linear BitmapShader
  (`field.eval(p / cell + 0.5)`): refraction offset slope x 16 dp, specular (light top-left, pow 36), shade, height
  tint. Runs only while peak |h| >= 0.006, then clears; RenderEffect null at rest. API 33+.
- **Splash** (`ui/components/Splash.kt`): `SplashState` provided as `LocalSplash` by Today only; `SplashOverlay` drawn
  over the page (outside the water layer). RoundCheck's Award (not Quick, not the day-done handoff) schedules
  `splash.impact(center, radius, color)` at ImpactAt / speed (490 ms). Impact: pool lens under the badge (surface dips
  and rebounds), two sheet films (0.3 s), 30 droplets (every 5th a high crown drop) with quadratic drag + gravity
  1900 dp/s^2 at 240 Hz substeps, stretched by speed; drops falling back into the pool make small rings; 3 pool rings;
  1.1 s. The impact also drops strength 1.25 into the page water; Today then skips its immediate ripple.launch on
  tickTask / tickSub (finishDay keeps it).

## v0.33.1 changes (24 Dec 2026)

versionCode 38. Tariq disliked both: removed TickRipple.kt (the v0.28 ring shader and its v0.33 wave-equation rewrite;
setting tickRipple) and Splash.kt (setting tickSplash, RoundCheck hook). Do not bring back page-wide tick distortion.

## v0.34.0 changes (24 Dec 2026)

versionCode 39. Second home widget `widget/DaysWidget.kt` (DaysWidgetReceiver, plain AppWidgetProvider, xml/days_widget_info).
Bitmap grid: start DaysWidget.Start = 2026-06-22, end = settings.examDay; rows chosen to maximise square size, filled
column by column. Light + dark bitmaps in layout/ and layout-night/ widget_days.xml (System theme picks via resources).
Redrawn from WidgetRenderer.renderAll (midnight, app writes, app open) and on Exam Day change. Tariq's terms: Done / To go.

v0.34.1 (versionCode 40): Days widget picker preview = layout/widget_days_preview.xml + drawable(-night)-nodpi/days_widget_preview.png (PIL-rendered sample: 317 days, 185 done).

## v0.35.0 changes (24 Dec 2026)

versionCode 41. data/backup/BackupFile.kt: zip = finnish-backup.txt marker + neet.db (WAL checkpointed) + settings.preferences_pb.
Restore validates marker + SQLite header, closes Room, replaces files, restarts process. Package-independent: this is the
bridge for the applicationId rename com.basharat.neet -> com.finnish.app (next).

## v0.36.0 changes (24 Dec 2026)

versionCode 42. applicationId, namespace and Kotlin package are now com.finnish.app (sources under app/src/*/java/com/finnish/app).
Old com.basharat.neet installs cannot update into it (Updater refuses a different package); users install once and
restore their v0.35 backup. Firebase (planned) is registered for com.finnish.app only.

## v0.37.0 changes (24 Dec 2026)

versionCode 43. data/backup/CloudBackup.kt: Credential Manager Google ID -> Firebase Auth; Firestore users/{uid}/backup/meta +
part{i} (700 KB Blob parts of the BackupFile zip). Auto backup from MainActivity.onStart, 12 h throttle (SharedPreferences
cloud_backup/last). Firebase config hand-written in res/values/google_services.xml (no google-services plugin); source json
kept outside the repo at /workspace/keys/google-services.json. Firestore rules: owner-only on users/{uid}/**.
New deps (firebase-bom 33.7.0, credentials 1.3.0, googleid 1.1.1) needed one online gradle run; offline works after.

## v0.38.0 changes (24 Dec 2026)

versionCode 44. File backup UI removed (BackupFile now only builds/restores the zip for CloudBackup). Settings top = AccountRow
(58dp avatar: initial on accent + Google G badge; signed out = white circle G, tap = sign in). SettingsPage.Account ->
AccountPage (hero, Backup section, Restore, Sign Out with confirm). CloudBackup.ui is Compose state (Ui/Busy); Auto Backup
flag in SharedPreferences cloud_backup/auto (default on). Google G = res/drawable/ic_google_g.xml. Tariq: no generic icons
for brand things; use the real logo.

## v0.38.1 changes (25 Dec 2026)

versionCode 45. examDay default 20940 (Sun 2 May 2027). Read-time fix: stored 20942 with no `examDayFix2027` marker reads
as 20940; every save writes the marker, so a deliberate 4 May afterwards stays. Moon, Days widget and Settings > Exam Day
all read AppSettings.examDay.

## v0.39.0 changes (25 Dec 2026)

versionCode 46. SyllabusScreen.SubjectPicker: when MochiTheme.materials.controlGlass != null, pills are GlassSubjectPill
(MochiGlassSurface, selected = material.copy(tint = subject colour)); one rememberMochiBackdrop with an empty
mochiBackdropSource Box behind the row (glass must not sit inside its own source). LiquidProgressBar(glass = true):
glass capsule trough under the canvas, sim.trough=false skips the drawn trough. Untested on device.

## v0.40.0 changes (25 Dec 2026)

versionCode 47. Settings home = AccountRow + 9 category PageRows (SettingsPage.Appearance, TodayHome, Syllabus,
MotionEffects, SoundHaptics, Widgets, Backup, Updates, HelpAbout). Old home sections moved verbatim into those pages;
Vibration page merged into SoundHaptics (enum removed). Backup opens AccountPage(title). SettingsSubPage now takes nav.
Preview card moved to Appearance. Reset dialog lives in SettingsSubPage (Help & About). New SFIcons.CloudFill.

## v0.41.0 changes (26 Dec 2026)

versionCode 48. Mochi pin c3a44e2 (0.7.1). Upstream 8ee784bf removed haptic/sound; vendored b22d6a5 versions into
app/src/main/java/ui/feice/mochi/{haptic,sound} + assets/mochi-sound (see ui/feice/mochi/VENDORED.md; local edits
marked `Finnish:`). MochiThemeFeedback.kt gives MochiTheme.feedback/.haptic/.sound; AppTheme provides LocalMochiHapticSpec.
SystemHapticMute silences 0.7.1's plain view haptics (they ignore Settings); old cues re-added in
ui/components/MochiOldFeedback.kt + ToastFeedback.kt, some via a hidden stand-in view that catches 0.7.1's haptic call.
Mochi internals to re-check on any Mochi bump: toast state.current, sheet dragging/targetDetent/requested, reorder
hover/settleKey, tab bar fraction. Gaps: dialog slide ticks, Exam Day popup calendar ticks. Untested on device.

## v0.42.0 changes (27 Dec 2026)

versionCode 49, DB v6 (no schema change), new setting `wordsLand` (default on, Effects > Adding > "Words Land", counted
in the Effects summary). **Mochi stays c3a44e2 (0.7.1).** Not run on a device or emulator; verified by a release build.

### Creative moment "Words land" (`ui/components/WordsLand.kt`)
- Trigger: Return (IME action, hardware Enter, a typed / pasted '\n', or the keyboard toolbar's Done) on a non-empty
  inline "New subtask" field (`QuickAddRow`) on Today or in the day sheet. The save cue (`Settle`) stays at Return; the
  field clears and keeps focus and the keyboard in the same frame as before.
- Design: each grapheme cluster of the saved (trimmed) text (`android.icu.text.BreakIterator`, emoji-safe) is one glyph.
  At Return its box comes from the field's own `TextLayoutResult` (union of per-char `getBoundingBox`, line top /
  bottom / baseline) and the field's window position + its horizontal scroll (`ScrollState` passed to the
  `TextFieldState` BasicTextField; the decorator wraps `innerTextField` in a full-width `propagateMinConstraints` Box so
  that box IS the scrolling core). A glyph is drawn by drawing the captured layout clipped to its box and translated
  (exact shaping, kerning, font, colour). Glyphs cut by the field's edges (long, scrolled text) start cut exactly as the
  field showed them and un-clip over 120 ms.
- Destination: `vm.addSubtask(parent, text, onAdded)` hands the new id to `WordsFlight.bind` on the main thread (before
  Room's list emits it). The new row's title is `WordsTitle` (Mochi's own `MochiMeasuredText`, INVISIBLE_REFERENCE, same
  renderer as `Text`) inside `TaskLine(titleSlot = ...)`; it publishes its `TextLayoutResult`, coordinates and colour in a
  `WordsSlot` registered by (subtask id, parent id, `LocalWordsScope`). Today's scope is null; the day sheet provides
  its own, so a field only pairs with rows of its own surface. The target is re-read every frame (rows shift as the
  list grows, the field bringer scrolls, rapid Returns add rows) and each glyph springs to it.
- Hidden title: the title's draw is skipped while a live flight is bound to its id, or while an unbound flight on its
  parent exists and the id was not among the parent's subtasks at Return (`known`) nor claimed by another flight
  (covers Room emitting before the bind). It reads `WordsLandMoment.handoffs`, bumped on bind / hand-off / failure only.
  The hand-off happens in `onFrame` in the same frame the overlay stops drawing the flight: no double draw, no gap.
- Beats (base ms, clock x `Speed.factor`): 0 Return, glyphs drawn from the field's layout exactly where they were; ready
  = id bound and the row composed, laid out and on screen (typically 1-4 frames); release i = ready + i x stagger
  (14 ms, capped so the whole word leaves within 180 ms; whitespace keeps its slot, never drawn); each glyph = its own
  spring (response 380 ms, damping 0.82, semi-implicit Euler at 480 Hz sub-steps) from rest toward its live target,
  plus a hop envelope over 360 ms (sin^2(pi u^0.7): lift 5 dp up, scale 1 -> 1.05 -> 1, colour field -> row colour; zero
  extra speed at both ends); at u >= 0.12 it switches from the field's raster to the row title's (Mochi text uses
  TextMotion.Animated, the field does not), so it lands on the row's own pixels; landed = hop over and within 0.2 px
  and 0.02 px/ms (forced at 1400 ms); all landed -> hand-off + `SoftTick` at 0.35 (Mochi feedback: Sounds / Vibration
  settings apply; at most one per 90 ms). Placeholder "New subtask" alpha 0 until 60 ms after the last release, then
  fades in over 140 ms (draw phase).
- Long titles: glyphs past the row's visible text (maxLines 3, Clip) fly to the end of its last line and fade into it;
  glyphs cut at the source AND hidden in the row are skipped. At most 160 graphemes fly (the rest appear at hand-off).
- Failure: no ready row within 450 ms, Room returned no id, the row's text differs, the row is deleted / disposed /
  off screen (empty `boundsInWindow`) mid-flight: the glyphs fade out where they are over 180 ms and the row title shows
  at once. Focus loss mid-flight does not matter (the flight owns its captured layout). Configuration change: the moment
  is recreated, flights are dropped, titles visible. At most 6 flights at once (more Returns just add the row).
- Rendering: one overlay `WordsLandOverlay` drawn right after `DropOverlay` in NeetApp (above both sheets, below toasts,
  no pointer input), window coordinates; one frame loop (`withFrameNanos`) only while a flight lives; all per-frame
  state is read in the draw phase; per-glyph state in primitive arrays filled at Return / ready; `Layout.draw` only
  draws the lines intersecting each glyph's clip.
- Off (`wordsLand`) or Reduce Motion: `launch` returns null, nothing hides, nothing draws (the v0.41 pop-in).
- Files: `ui/components/WordsLand.kt` (new), `ui/components/TaskLine.kt` (`titleSlot`), `ui/today/TodayScreen.kt`
  (`QuickAddRow` on `TextFieldState`, `SubtaskRow(parentId)`, save), `ui/today/DaySheet.kt` (draft state, save,
  `LocalWordsScope`), `ui/today/TodayViewModel.kt` (`addSubtask(onAdded)`), `ui/NeetApp.kt`, `data/settings/AppSettings.kt`,
  `ui/settings/SettingsScreen.kt`.
- Known gaps / to check on the phone: feel at 120 Hz with the real keyboard; a hyphen the row adds at a line break (or
  any glyph the title draws that the typed text does not have) appears at the hand-off; RTL text that overflows the
  field assumes Compose's mirrored scroll placement (not verified); a glyph ink overhanging its advance box on a line
  that is not the row's first / last can be clipped by a pixel in flight; if the field's text style ever differs from
  the row's body style the glyphs change raster at the switch (they never resize).

## v0.42.1 changes (27 Dec 2026)

versionCode 50. **Words Land removed** (owner disliked it): `ui/components/WordsLand.kt` deleted; app code reverted to
v0.41.0 (`git checkout 1f212a6` of AppSettings, NeetApp, TaskLine, SettingsScreen, DaySheet, TodayScreen,
TodayViewModel): `QuickAddRow` / `SubtaskRow` are the old `BasicTextField(value, onValueChange)` versions again, the
Effects "Adding" group and summary count are gone, `addSubtask` has no callback. The stored `wordsLand` DataStore key
is simply never read (harmless). The v0.42.0 section above is history only.

## v0.43.0 changes (27 Dec 2026) — REMOVED in v0.44.0 (history only; FoldAway.kt deleted)

versionCode 51, DB v6 (no schema change), new setting `foldAway` (default on, Effects > "Deleting" > "Fold Away",
counted in the Effects summary). **Mochi stays c3a44e2 (0.7.1).** Not run on a device or emulator; verified by a
release build only.

### Creative moment "Fold away" (`ui/components/FoldAway.kt`)
- Trigger: the FIRST trailing swipe action (Delete) of a task row or list header (`GooSwipeRow(foldKey = task.id)`,
  set by `TaskRow` / `TaskGroup`, so Today and the day sheet): capsule tap, full swipe or the a11y action. Subtasks
  pass no key: unchanged. `FoldAwayMoment.begin` returns null (= the old slide-out + "Tap to undo" toast, untouched)
  when the switch is off, Reduce Motion, or the block is not composed / laid out / recorded yet.
- Block: `Modifier.foldAway(task.id)` outermost on each Item column (Today: before barBlur; day sheet: inside
  rowReorder, `LocalFoldSurface provides 1`). `FoldSourceNode` (Layout + Draw + LayoutAware node) records its content
  into its own GraphicsLayer on every draw (display list, live child layers) and draws that layer, so the overlay
  draws exactly the row's pixels (swipe offset and capsules included at the moment of Delete). While a fold owns it:
  still records, does not draw (no double draw), height = full x `fraction` (per-node snapshot states, so only that
  item re-measures), and holds Mochi's `ListCardClip.heightAnimations` so the card follows frame by frame.
- Beats (`FoldBeats`, base ms x Speed.factor): 0-260 the top half turns 0 -> 180 deg on the midline (perspective map
  via `Matrix.setPolyToPoly`, eye at 3.2 x block height; front lit white up to 12 % as it tilts up, back face card
  colour + 3.5 % ink, shaded up to 16 % black; lower half shaded up to 10 % under it); 140-320 the folded paper
  squeezes to a 4.5 dp strip; slot (gap) closes 0-360 on its own ease-in-out curve, paper centred in it; at 360 the
  gap is 0 and GooSwipeRow runs the delete (awaits `Fold.collapsed`, 1.5 s safety timeout).
- Toast: `TodayEvent.Deleted` -> `FoldAwayMoment.showUndo(id, toast, title, restore)`: only the LATEST fold, still
  waiting, gets Mochi's `showUndo(title, "Undo")` (countdown ring, 5 s; wrapper in ToastFeedback.kt records feedback
  None like before); anything else = the old toast, and an older fold just fades on its seam. Titles "List deleted" /
  "Task deleted" as before.
- Flight: two springs (y 0.30 s / 0.86, x 0.38 s / 0.9, 2 ms Euler sub-steps) toward the toast's MODELLED centre
  (Mochi TopBannerEnterSpring 0.57 / 0.64 step response, start shift / scale 0.42 x 1.82, ~30 ms settle; real time,
  not Speed), width eases to 72 % of the measured toast width (labelLarge SemiBold title + "Undo", ring box, paddings);
  alpha fades by the strip's distance to the toast centre (hidden behind it anyway: the toast is a window overlay
  ABOVE FoldAwayOverlay, which sits right after DropOverlay in NeetApp); tucked = nothing drawn, no frame loop.
- Undo (toast tap): `unfold` then `vm.restore`; the strip leaves the toast with its velocity (or from rest) for the
  original slot; the restored row's node is claimed in `onAttach` (same key AND surface) at fraction 0, hidden, and the
  target becomes its live slot; on arrival (<= 1.5 dp after 160 ms, or 560 ms) the fold runs backwards, the gap opens
  with it, and the hand-off (node visible, fraction 1) happens in `onFrame` of the frame the overlay stops.
- Gone: toast timed out / swiped / replaced while tucked = dropped; while flying = 140 ms fade. No restored row of the
  same surface within 700 ms (other tab, sheet closed, scrolled away) = fade. Overlay disposed (config change) =
  `releaseAll` (rows visible, deletes proceed).
- Known gaps / check on the phone: perspective sign and shading feel at 120 Hz; whether the glass toast refracts the
  strip behind it (it fades as it reaches the centre); first / last card corners while a gap opens or closes; the
  hidden restored row's content overflows its 0-height slot during the unfold and could take a tap there; the toast
  model assumes Mochi's banner window is full-screen with `statusBars` top inset.


## v0.44.0 changes (27 Dec 2026)

versionCode 52, DB v6 (no schema change). **Fold Away is gone** (`FoldAway.kt` deleted, its `foldAway` DataStore key is
never read). New setting `paperPlane` (default on, Effects > "Deleting" > "Paper Plane", PaperplaneFill icon (F7 MIT,
added by hand to SFIcons), counted in the Effects summary). **Mochi stays c3a44e2 (0.7.1).** Verified on a Limrun
Android 15 emulator (see below). Decisions/research: project workspace `work/paper-plane-notes.md`.

### Creative moment "Paper Plane" (Tariq's idea; `ui/components/paperplane/`)
- Trigger: the FIRST trailing swipe action (Delete) of a task row, list header OR subtask row (`GooSwipeRow(paperKey)`,
  set by TaskRow / TaskGroup / SubtaskRow; Today and the day sheet): capsule tap, full swipe or the a11y action.
  `PaperPlaneMoment.begin` returns null (= the old slide-out + "Tap to undo" toast, untouched) only when the setting is
  off, the APP's Reduce Motion is on, the block has no attached/measured source, the overlay is not laid out, or 3
  planes are already flying. **Every null is logged (logcat tag `PaperPlane`)**. The system animator scale / Mochi's
  `mochiReduceMotion()` is deliberately NOT consulted (that silently disabled Fold Away on some phones). A missing
  snapshot is not a reason to skip: the paper then carries the title drawn as text.
- Sources: `Modifier.paperSource(id, title)` outermost on each Today / day-sheet block (task / list Item column) and
  on each SubtaskRow (inside rowReorder + reveal). `PaperSourceNode` = Fold Away's node (records its content into its
  own GraphicsLayer every draw, draws it unless owned; height x fraction; holds Mochi's ListCardClip.heightAnimations).
  `LocalPaperSurface` (Today 0, day sheet 1) pairs Undo with a row of the same surface.
- Files: `PaperMath.kt` (exact damped-spring step, rotations, axis-angle, seeded RNG/noise; pure Kotlin),
  `PaperFold.kt` (`FoldModel`: sheet = block + margins up to 2x the row above/below, folded behind it as a z-folded
  letter; classic dart steps M1..M4, A..D, E1/E2 keel, W1/W2 wings; convex pieces found by cutting with each crease in
  its folded flat frame; per-piece 3x4 transforms), `PaperSim.kt` (`PlaneSim` timeline + physics, `BinSim`),
  `PaperCrumple.kt` (`CrumpleMesh`: grid over the sheet, seeded crumple to a faceted ball, painter's sort),
  `GlassBin.kt` (`GlassBinPainter`), `PaperPlane.kt` (moment, source node, `paperBackdrop`, `PaperPlaneOverlay`,
  `PlaneArt` drawing). The pure files compile and run on the JVM: harness in project workspace tools (see notes).
- Rendering (draw phase only, no recomposition per frame, no per-frame allocation): panels = static Paths in sheet
  coords drawn under a projective `Matrix` (exact perspective, camera 900 dp), texture = one sheet bitmap (paper colour
  + seeded grain + the row's `GraphicsLayer.toImageBitmap()` in the band), Lambert + specular from one light as
  black/white overlays (lighting fades in with the lift so frame 0 is exactly the row), back faces = darker paper +
  faint mirrored text; panels FILL_AND_STROKE 1.1 px to hide AA seams; until the bitmap is ready the band draws the
  row's live layer. Crumple = `Canvas.drawVertices` (API 29+, ~550 flat-shaded triangles, per-vertex colour = light),
  below 29 flat-shaded facet paths. Shadow = panels projected on the page along the light into a blurred layer (31+).
- Glass bin: NeetApp wraps NavHost + DaySheet + GooeyAddSheet in a Box with `paperBackdrop(moment)`, which records the
  page into a layer only while a bin is up; `GlassBinPainter` re-records the region behind the bin (at bin scale 1)
  into its glass layer: API 33+ AGSL lens (edge refraction, dispersion, magnification) chained with a 3.2 dp blur;
  31-32 blur; below, frosted tint. Then tint, edge shade, foot, mouth, (balls inside), front wall, outline, lip, streak,
  green recycle mark, impact glint. Bin rest: window centre, rim at status bar + 74 dp.
- Physics (fixed 120 Hz on the motion clock = real dt x `Speed.factor`, renderer lerps prev/current state):
  exact springs; fold angles hit flat with restitution 0.22; dart = 128 dp = a real 28 cm dart, so g = 9.81 m/s^2 in
  that scale; quadratic drag (plane L/D 5.2 @ 3.7 m/s, ball Cd 0.75, 6 g, 7.2 cm); launch velocity from a Newton
  shooting solver using the same integrator (apex 36 dp above the rim, down through the mouth); no lift (it loops);
  attitude = rotation matrix + angular velocity with orientation-spring torques (nose follows path, coordinated-turn
  bank, seeded wobble), crumple twist, I w conserved while it shrinks; ball vs inner walls / lips / floor with
  restitution 0.35 and friction; bin squash / sway springs kicked by impacts.
- Timeline (Normal speed): 0 lift + gap closes (delete runs at ~0.46 s once the snapshot exists, `PaperPlane.collapsed`,
  1.5 s safety), margins unfold 0.04-0.35, bin in 0.10, folds 0.32-0.9 (SoftTick 0.28 per crease via Mochi feedback,
  60 ms throttle), launch ~0.92, crumple from +0.06, in the bin ~1.5, settled ~1.8 -> `toast.showUndo` (ToastFeedback
  wrapper, feedback None) -> bin waits until the toast is 30 % in, then dives to the ring's rest place and fades under
  it -> tucked ~2.1 s. Timeout / swipe / replace = done (the bin is under the ring).
- Undo (toast tap): bin comes back out from the ring, ball pops (solved throw to the row's saved slot), uncrumples,
  nose follows the path; caught (critically damped) near arrival, THEN `vm.restore` runs (`restoreOnCatch`, so the list
  never shows an empty slot during the flight; 2.5 s safety), the restored node is claimed in `attach` (same key and
  surface) at fraction 0 and opens while the dart unfolds in reverse, margins fold back, z -> 0; hand-off (node
  visible, fraction 1) in `onFrame` of the frame the overlay stops drawing it. No restored row within 1.6 s = fade.
- Missed throw: the delete's apex starts 36 dp above the rim but is raised (14 dp steps, once per throw, `chooseApex`)
  until the RISING ball passes the bin's outer lip with a ball + 6 dp to spare (a long throw from low on the screen,
  e.g. the day sheet, climbs almost straight up and clipped the lip). Any ball that still never comes down through
  the opening (off screen, or `predicted + 0.8 s` after launch) fades out and settles invisibly on the bin floor, so
  the toast, ring and Undo always follow (before this the plane stayed in Flight forever: bin stuck on screen, no
  toast, and it counted toward the 3-plane limit).
- Draw order: a margin panel folded behind the band is coplanar with it, so the static `bias` could sort a margin piece
  the nose creases cut over the row (a faint chevron + grey back-face sliver at the nose end, ~3 frames at the end
  of Undo). `marginBehind()` sends a piece two layers back per margin crease that is currently closed (> 90 deg).
- Emulator check (27 Dec, Limrun Android 15, 720x1616 @ 280 dpi, test build): Today task delete (sheet ~A4 with
  wings, folds where it fits then moves aside, dart, crumple, glass bin, bin waits for the toast and dives into its
  ring), toast timeout (row stays deleted, bin gone), subtask delete + Undo (row restored only at the catch, unfold,
  hand-off), list (task with subtasks) delete, day sheet delete + Undo (after the apex fix), dark mode (dark paper,
  dark-glass bin). Frames: project workspace `work/paperplane-frames/`.
- Known gaps: in dark mode the crumpled ball is dark grey on a near-black page (hard to see in flight); on a rounded
  single-row card the band's square paper corners show for ~150 ms under the rounded row at the end of Undo; not
  checked on a real 120 Hz phone, API < 33 (no AGSL lens), font scale / large display, or with 3 rapid deletes.

## v0.44.1 changes (27 Dec 2026)

versionCode 53, DB v6 (no schema change). New setting `paperPlaneSlowMo` (enum `PaperPlaneSlowMo` Normal/X2/X4/X10 with
`slow` 1/2/4/10, stored by name, default Normal), Settings > Effects > Deleting > "Paper Plane speed" (SegmentRow with
new optional `subtitle`, Stopwatch icon, row shown only while Paper Plane is on; segments Normal / 2× / 4× / 10×).
- NeetApp: `paperPlane.speed = Speed.factor / slow` (exactly `Speed.factor` at Normal), `paperPlane.slow = slow`. The sim
  still steps at a fixed 120 Hz on that motion clock, so a slowed delete computes exactly the same states (same seed),
  just over more real frames; everything sim-driven (lift, gap / `SLOT`, folds, flight, crumple, bin springs, ring dive,
  Undo, sim-time safeties) slows uniformly.
- Real-clock waits stretched by `slow` (unchanged at Normal): undo toast duration (`showUndo(durationMillis)` wrapper
  param, 5000 ms x slow), the 1.2 s "no delete event" toast wait, the 2.5 s Undo restore safety, and GooSwipeRow's 1.5 s
  `collapsed` safety. Not slowed (not part of the effect): the swipe row's slide-home before the snapshot, Mochi's toast
  entrance spring (the bin waits for it as before), the 60 ms tick throttle.

## v0.44.2 changes (27 Dec 2026)

versionCode 54, DB v6 (no schema change). Paper Plane polish after Tariq's phone feedback (screenshot: dark blurred smear
along the plane's lower-right edges and nose, grey blotches on faces, dark keel band; "the shadows are ON the plane").
Graphs and harness: project workspace `work/plane-graphs/` (before/after PNGs) and `work/plane-harness/` (Timeline.kt,
plot.py, compare.py, run.sh).
- Shadow (cause): `drawShadow` drew every panel into the blurred layer with a 20 % paint alpha; the finished dart has
  6-10 overlapping layers at the keel and nose, so the alphas stacked to ~70-90 % black and the 7 dp blur spread that
  blob past the plane's edges. Now: all panels drawn OPAQUE into the layer (one union silhouette), `layer.alpha` = one
  strength (light 0.12, dark 0.30, x lift x (1 - crumple fade) x fade), blur grows with height (3 -> 12 dp, 12 cached
  BlurEffects, swapped only when the step changes), and it fades with the crumple instead of cutting off at c = 0.3.
  The plane is opaque and drawn after it, so the shadow never covers plane pixels. API < 31: saveLayerAlpha + one
  hard silhouette at half strength. The record block is one lambda for the plane's life (no per-frame allocation).
- Faces: the per-panel black/white overlay paths (Lambert 0.62..1.12 + specular: 38 % black on faces turned from the
  light = the blotches and the keel band) are gone. One draw per face: the paper texture through a cached
  `LightingColorFilter` (33 levels, built on first use), light range 0.92..1.0 (`LightMin`); back of the paper = paper
  lerped 2 % (dark 5 %) toward ink (was 6 % + 2.5 % black); mirrored text bleed 12/255 (dark 18). Crease hairline
  per panel (`creasePaint`, screen width max(1 px, 0.4 dp) via 1/S, ink alpha 0.13 light / 0.16 dark), scaled per piece by
  the progress of the dart folds it moves with (`member` bits, margins excluded; the moving flap draws the shared
  crease), so the flat, not-yet-folded sheet is never pre-scored (the emulator showed a fan of lines across the flat
  sheet with a global fade) and frame 0 shows no lines. Crumple mesh: flat-ish while
  c is small, full facet contrast only as a ball.
- Motion (PaperSim / PaperMath): `trackStep` = critically damped target pre-filter + damped spring (two cascaded
  2nd-order stages, absolute damping => no overshoot, continuous acceleration on any target step); `seedTrack` places
  the filter so the spring force equals the current acceleration (hand-off with no force step). Used for SLOT, lift Z,
  fold-spot X/Y, scale, every fold angle, crumple (also inside the shooting solvers, so prediction = flight), bin
  x/y/scale/alpha. Launch and Undo's pop: a 0.12 s throw stroke (`startStroke`/`strokeSub`): velocity blends with
  smootherstep from the hold path (v0 + a0 t) into a ghost ballistic throw whose start is found by running the same
  stroke ahead (4 fixed-point passes, end error ~0.2 dp, then snapped); nose follows the ghost, aim stiffness hands over.
  Crumple twist and pop spin spin up over 0.12 s. Ball keeps its slide in the bin (damped). Undo catch (`landXY`): the
  flight's gravity + drag blends over 0.14 s into a tracker seeded at the ball's state (before: a stiff spring grabbed
  it 0.14 s early and whipped it from 1150 to 2100 dp/s). Return attitude critically damped and softer (was ~8 turns/s).
  Solvers warm-start from the last solution (launch step 4.6 ms -> < 2 ms on the JVM; the worst step left is the first
  apex choice at 0.62 s).
- Graph findings (before): velocity jumps at launch (0 -> 2000 dp/s in one step), at Undo's pop (0 -> 780), at the catch
  (acceleration step + the whip); acceleration steps at the lift start, at 0.05 s (gap + drift start), at 0.60 s (fold
  spot -> launch side), at every fold start (3200 rad/s^2), at the crumple start, at the bin's ring dive and back, at the
  settle (velocity -> 0), at the Landing scale/Z target switches; angular-velocity kicks at the crumple and the pop.
  After: none left except the ball's real impacts with the bin (walls / floor).
- Speed: `PaperPlaneMoment.NormalStretch = 1.3` (sim clock x 1/1.3 at Normal; time scaled, physics unchanged),
  `stretch = slow x NormalStretch`; NeetApp `speed = Speed.factor / stretch`. With the gentler hand-offs the delete
  (Delete -> toast) is 1.35x v0.44.1 (1.81 -> 2.45 s), Undo ~1.5x (1.51 -> 2.24 s). Real-clock safeties use `stretch`
  (toast wait 1.2 s, restore 2.5 s, GooSwipeRow collapsed 1.5 s); the toast countdown stays 5 s x slow.
- Emulator check (Limrun Android 15, 720x1616 @ 280 dpi, release build, Paper Plane speed 4x): Today task delete
  (screencaps: clean white sheet, thin creases, one faint soft shadow offset down-right, no dark smear or grey faces;
  dart, throw, bin, toast) and Undo (bin out of the ring, ball pops, dart flies home, unfolds, row restored). Frames:
  project workspace `work/paperplane-frames/8-*`, `9-*`, video `work/pp-0442-4x*.mp4`. The per-piece crease rule was
  changed after that run (not re-checked on the emulator). Instance deleted before the release build. Note: `lim android
  screenshot` returned stale frames here; `adb screencap | base64` (tools `shot.sh`) is reliable; `launch-app` without
  `--detach` closes the app when its watcher is killed.


## v0.44.3 changes (27 Dec 2026)

versionCode 55, DB v6 (no schema change). Tariq on the phone: "the paper hits the recycle bin and falls down" and
"lines like columns and rows on the paper, make it plain".
- Miss (causes): (1) `CrumpleMesh` built the ball around the finished dart's centroid (`model.planeC*`), but the
  physics flies/collides the plane's ORIGIN: the drawn ball was S*R*planeC away from the simulated one (up to 10 dp
  at the rim in the sweep, swinging with the spin) -> visibly hit the rim / landed off-centre. Now `eval` shifts the
  whole mesh by planeC * smoothstep(c) (0 at c = 0, so the first crumpled frame is still the dart; the ball is centred
  on the origin at c = 1). (2) `BinSim` is shared: an older delete's `toastShown()` put it in mode 2 (into the ring)
  while the next plane folded/flew, and `show()` only ran when invisible -> the next ball aimed at an empty spot.
  Now `bin.claimed` (set every step by a plane in Folding after 0.10 s or in Flight before entering; consumed by
  `BinSim.step`) holds the bin at rest, full size, and revives mode 0 -> 1. (3) Aim: the solve targeted the centre a
  radius ABOVE the rim, apex fixed 36 dp; low rows on tall screens climbed almost vertically beside the wall.
- Aim (PaperSim): `solveFor` targets the ball centre through the rim plane at the mouth centre; `chooseApex` raises the
  apex (8 dp steps, from the last choice, capped by the window top) until `clearance()` (same integrator and crumple
  schedule) clears both lip circles (ball collision radius + 1.5 dp) and the outer wall on the climb by
  `AimMarginDp` = 6 dp (best effort; >= 4.3 dp in the sweep); re-chosen at launch from the real launch point.
  `hoverY` capped at binBottom + 260 dp (the dart drifts up to launch). `guide()`: each flight step predicts the
  rim-plane crossing with the current state and steers vx by at most `GuideAccelDp` = 180 dp/s^2 (max total 21 dp/s
  in the sweep). Lip contact now only deflects inward (vx toward the centre >= 70 dp/s; outside the lip: hop 110 dp/s).
  Z reaches the page sooner (0.26 s) so perspective adds no offset at the rim. The miss/fade path stays as a safety
  but never runs in the sweep (`lipHits`, `missed`, `entered`, `aimClearance`, `guided` exposed for the harness).
- Sweep (`work/plane-harness/Sweep.kt`, `sweep.sh` -> `work/plane-graphs/aim-sweep.txt`): widths 360/393/412/480 dp
  x heights 640/780/873/915 dp x densities 2.0-3.5 x 60/90/120 Hz x Normal/4x x Today/Day-sheet widths x rows at
  10..95 % of the height x row heights 44/56/88 dp (font scale) x 2 seeds = 20 736 deletes, plus 84 second deletes
  while the first toast tucks the bin: 100 % in through the mouth, 0 lip contacts, 0 miss fallbacks.
- Lines (causes): crease hairlines (`creasePaint`, whole piece outlines once any of the piece's folds started, so the
  sheet got lines along uncut-yet creases); AA seams where coplanar panels meet edge to edge (each panel's AA edge lets
  the page through: hairlines along every crease cut, vertical/horizontal/diagonal; the 1.1 model-px stroke shrank to
  ~0.4 px at launch scale); per-facet flat shading of the 26 x 12 crumple grid (rows, columns and diagonals of slightly
  different greys); translucent strokes/bleed doubling where pieces overlap during fades; the grain tile.
  Fixes: no crease lines, no bleed, no grain (plain paper colour + the row's pixels); fills grown by a stroke of the
  same paint `SeamPx` = 1.6 px / S on screen; fading draws opaque into one `saveLayerAlpha`; mesh lit per VERTEX
  (area-weighted normals, `CrumpleMesh.flip` orients the alternating grid winding; contrast 0.95..1 as a dart -> 0.82..1.04
  as a ball, no per-facet dark creases or glints); API < 29 facets non-AA with their corners' average light;
  `LightMin` 0.92 -> 0.95.
- Emulator check (Limrun Android 15, wm size 1080x2400 @ 420 dpi = 411x914 dp, release build of this code, Paper
  Plane speed 4x): Today deletes from a high, a middle and a low row (the low one while the previous undo toast was
  still up: bin held at rest, came back out, ball in) and Day-sheet deletes from high, middle and low rows: all six
  balls dropped through the mouth into the bin; full-res frames show a plain white sheet with no lines while flat,
  folding, as a dart and crumpling. Frames: project workspace `work/paperplane-frames/10-*` .. `17-*`. Instance
  deleted before the final release build. Note: an `adb-shell` call times out at 30 s; for longer recordings write a
  script to /sdcard and start it with nohup; pull files in 2 MB base64 chunks (dd skip) with a size check per chunk.
- Not checked: a real 120 Hz phone, API < 29 (facet fallback), dark mode with the new mesh light.

## v0.44.4 changes (31 Dec 2026)

versionCode 56, DB v6 (no schema change). Tariq: the Syllabus ··· menu and the Edit Columns sheet lag, only in the
Liquid Glass style.
- Real cause: a Liquid Glass menu / sheet samples the page behind it, so every frame of its open/close re-ran every
  IN-PAGE glass effect (the subject pills in `SubjectPicker` with their own backdrop, and the `LiquidProgressBar` glass
  trough) inside its own backdrop: 70-90 ms per frame in the render/sync step. Found by A/B on a Limrun emulator: hiding
  only the in-page glass fixed it; hiding bar blur, chapter rows, flat ticks, nav sources or the pinned header did not.
  Second, smaller cause: the pond in the progress bar animated every frame, making the glass re-record the page.
- `ui/components/PageCalm.kt`: `PageCalm.calm` (snapshot state, held by `CalmWhile(active)` and for `Tail` = 650 ms after
  the overlay is gone). Syllabus holds it while the ··· menu, Edit Columns or Add Chapter sheet is on screen; the pond
  (`LiquidProgressBar`) holds still while calm. `Modifier.stillWhileCalm(enabled)`: records its content into a
  GraphicsLayer (12 dp margin for glass shadows) and, while calm, draws a one-time `toImageBitmap()` picture instead of
  the live glass. Used on the subject pill row and the progress bar, Liquid Glass style only (Solid untouched). Any new
  in-page glass under a menu/sheet should use it too.
- `ui/components/SheetPresence.kt`: `MochiSheetState.onScreen()` = Mochi's internal `requested || composed` (true until
  the close animation ends, unlike `isVisible`). Re-check those internals when bumping Mochi.
- Days widget: `DaysWidget.renderAll(context, force)`; app-driven redraws (`WidgetRenderer`, after every task change)
  pass `force = false` and skip a widget whose size/day/exam/look signature is unchanged. Launcher requests still force.
- Settings Style preview: the drift animation is read only in the Canvas draw (no per-frame recomposition).
- Numbers (Limrun Android emulator 720x1616, gfxinfo over 4 menu and 3 Edit Columns open/close cycles, Liquid Glass):
  ··· menu median 36 ms -> 24 ms, janky 46 % -> 2 %, p90 ~150 ms -> 28 ms; Edit Columns median 93 ms -> 26 ms, janky
  53 % -> 11 %. ~24 ms is the emulator's floor (same as with in-page glass removed entirely); a real phone should be
  well under 16 ms. Not checked on the phone or in dark mode.

## v0.45.0 changes (1 Jan 2027)

**Ink Theme Change** (creative idea #6, `ui/components/InkReveal.kt`). Changing Light/Dark (incl. picking System when it
flips the shade), Style, or the accent spreads the new look from the tapped point with an organic ink edge (~640 ms,
chained change 520 ms, CubicBezier(0.24, 0.02, 0.16, 1)). Switch: Settings > Motion & Effects > Effects > Look >
"Ink Theme Change" (`AppSettings.inkTheme`, default on, PaintbrushFill, indigo tile).

- Mochi 0.7.1 (c3a44e2) does ship `MochiThemeRevealHost` (PixelCopy + rounded-rect hole, no noise edge); it is NOT
  used, because the brief wants an ink edge and control over the bars. The app's own version borrows its
  capture/generation pattern.
- Entry point: `SettingsController.lookChangeHook` (set in NeetApp). `set()` / `reset()` pass old + next settings; when
  the shade, style or accent changes and the switch is on, `InkReveal` takes it: PixelCopy of the window (once) ->
  hardware bitmap -> overlay shows it -> the change is applied under it (heavy frame hidden) -> 2 frames later the
  frame loop starts. Every Appearance / Style / Reset path goes through this hook, so any future quick toggle that
  calls `c.set { ... }` gets the ink for free. Origin = last press seen by `InkRevealHost` (Initial pass, never
  consumed; a choice in a popup menu uses the press that opened it); none = centre, 12% from the top.
- Draw phase only: the loop writes a float state read only in the overlay Spacer's `drawBehind` (own graphicsLayer).
  API 33+: one AGSL pass (`INK_AGSL`) with early-outs (inside = transparent, outside = picture) so fbm (4 octaves,
  angle lobes + dp-space bleed, edge reach 26 dp, feather 8 dp, rim 0.08) runs only in a band around the edge.
  API 26-32: saveLayer + radial-gradient DstOut (28 dp feather), no shader.
- PageCalm is held while it runs; pictures are recycled 4 frames after they leave the screen. Resize/rotation aborts.
- Bars: `InkBarsGuard(isDark)` inside MochiTheme's content re-applies the old icon shade after Mochi's bar effect;
  the loop flips status / nav icons when the ink radius reaches that bar.
- Reduce Motion: 180 ms crossfade of the picture. Switch off or system animator scale 0: instant. A system dark-mode
  change from outside the app is not animated (the hook only sees in-app `set`).
- Emulator check (Limrun Android 15, 720x1616, test build; feather 7 dp / rim 0.10 / bleed 0.055 then, softened
  slightly for the release without a re-run): accent Blue->Purple, Light->Dark and Dark->Light from the Theme menu,
  Style Glass->Tinted->Glass (Liquid Glass on), switch off (instant), Reduce Motion (crossfade), three accent taps in a
  row (ended on the last one, no stuck picture, no crash). Bars: dark icons stay on the light old picture, white once
  the ink covers the top. The Theme menu is a popup above the overlay, so it switches shade at once and closes.
  gfxinfo (no screencap running): accent 25 frames, 1 janky, p50 7 / p90 9 ms; Dark->Light 35 frames, 1 janky,
  p50 8 / p90 14 ms; Tinted->Glass 61 frames, 0 janky, p50 7 / p90 8 ms. The one janky frame is the theme-swap frame
  hidden under the picture. Frames: project workspace `work/ink-frames/`.
- Not checked: Android 8-12 fallback, a real 120 Hz phone, the phone's own dark-mode switch while open, rotation.

## v0.46.0 changes (1 Jan 2027)

**Fish Switch** (creative idea #3 of 27 Dec, "The school changes shift"; `ui/components/LiquidProgressBar.kt`). Changing
subject on Syllabus swaps the pond's school: the school on screen turns (fast, C-start like) and dashes out the way of
the change, fish nearest the way out first (stagger 0.01-0.1 s); the next subject's school swims in from the other side
one after another (0.16 s + 0.055 s per fish), arrives at a spread-out home spot, eases to cruise and hands over to the
usual wander. The water springs to the new level (dampingRatio 0.6, stiffness 95 x speed^2, overshoot = the slosh),
starting from the level's current velocity; the surface leans the way of the schools and against the level's
acceleration (volume-preserving lean), and a swell runs down the water's edge and dies away (~1.2 s). Switch: Settings >
Motion & Effects > Effects > Syllabus > "Fish Switch" (`AppSettings.fishSwitch`, default on, ArrowRight, cyan tile,
disabled when Fish in Bar is off). Off = the old change (colour tween + 0.86 spring + kick).

- Direction: a pill tap goes like a page turn (later subject = fish swim left, next school enters from the water's edge
  on the right; earlier subject = the reverse). A swipe goes with the finger (`FishSwitchCue.swipe(vx)` is set just
  before `onSelect`; read once in `LiquidSim.school()` within 600 ms) and its speed scales the dash (power 0.8-1.6).
  RTL mirrors it.
- Swipe: new sideways swipe on the Syllabus readout ("21 / 168 ... chapters") goes to the next / previous subject, only
  while Fish Switch (and Fish in Bar) is on. The bar's own stir drag consumes its events first (the summary detector gives
  up on a consumed change), vertical drags stay with the list; a flick is judged on the lift too (a quick flick can
  arrive as down + up with no moves). Plays the same Selection cue as a pill tap (no new sound).
- Reversal / rapid switching: leaving fish live in a 20-slot ghost pool (own KoiFish objects, allocated on the first
  switch). A switch back to a subject whose fish are still on their way out recalls them (same position, heading, speed:
  one continuous U-turn); the school that was arriving becomes the leaving one. Waiting fish that never showed are just
  dropped. A fish crossing the water's edge fades over ~1 body length (no hard cut).
- Species: each subject (enum ordinal) has a leading + second koi variety and a build via the new `KoiFish.girth`
  (Physics Kohaku/Tancho 1.0, Physical Ogon/Kohaku 1.12, Inorganic Showa/Sanke 0.95, Organic Sanke/Ogon 1.04, Zoology
  Tancho/Showa 0.86, Botany Kohaku/Ogon 0.92). Before, the mix came from the enum's identity hash (changed every run).
  Non-enum keys (Settings preview) keep the hashed mix.
- Performance: all in the bar's one drawBehind (the sim is plain arrays; no state writes but the existing frame
  counter; no new layers or composables). The frame loop also runs while `switching()`; PageCalm still stops it, and
  `stillWhileCalm` is unchanged on the pills and the bar. Reduce Motion: no pond (as before), level snaps.
- Emulator check (Limrun Android 15, 720x1616 @ 280 dpi, test build, demo seed: Physics 12 %, Physical 55 %, Inorganic
  35 %, Organic 70 %, Zoology 30 %, Botany 100 %): pill taps (Physics->Physical, ->Organic over three), swipe left and
  right, a 60 ms flick, swipe-and-back (reversal mid-switch: level turns back continuously, fish come back), rapid
  switches (6 swipes 0.3 s apart), dark mode, Liquid Glass and Solid, switch off, Reduce Motion. gfxinfo (dark, Liquid
  Glass; 6 switches each): taps 402 frames, 2 janky; swipes 423 frames, 0 janky; rapid 145 frames, 0 janky; switch off
  402 frames, 0 janky; Solid 402 frames, 0 janky. UI thread per frame p50 0.6 / p90 1.0-3.3 ms (idle 0.5 / 0.6); the
  one heavy UI frame per switch (27-42 ms) is the grid's subject swap and is there with the switch off too. Render
  thread sync->swap during switches equals idle within ~1 ms at p90 (this emulator paces at 30 fps, either 16 or 34 ms
  per frame depending on its phase, in both idle and switching). Frames: project workspace `work/fish-frames/`.
  First test build showed arriving fish piling into the rounded start cap (arrived too fast, homes at the very edge);
  fixed (homes in the middle 72 %, arrive brakes harder, hand-over only at cruise speed) and re-checked.
- Not checked: a real 120 Hz phone, RTL, the Settings preview bar, Android 8-12 fallback fish.


## v0.50.0 changes (1 Jan 2027)

**Sleeping Tickfish** (round-3 idea #8, "Tickfish naps in empty Today"; `ui/today/SleepingTickfish.kt`). When Today has
NO tasks at all ("A clean slate"), Tickfish naps above the words. Switch: Settings > Motion & Effects > Effects > Today >
"Sleeping Tickfish" (`AppSettings.sleepingFish`, default on, Moon, teal tile, (i) note, Living Icon `LivingKind.Nap`:
dozing line-art fish, a bubble and a "z"; rest frame = sleeping fish + z). The Today section was re-created for it
(Peek Tomorrow stays deleted; do not bring it or any pull-at-top behaviour back). Off = the old TodayEmpty exactly.
- Which empty state: only the no-tasks state. "All done for today" (AllDoneBlock, the DayDone moment's Tickfish mark in
  its tick pose) is unchanged, so it never clashes with DayDone / Celebration.
- Same character: drawn with `TickfishRenderer` (the AllDoneBlock / guide koi, accent markings). New renderer params:
  `lids` (0 open .. 1 closed: the koi's eyes scale away and a soft dark arc is drawn over each eye at body u 0.115,
  side +-0.66) and `snout` (snout after the last draw, for bubbles).
- Look and motion: asleep facing the + (heading -8 deg), ~4 s breathing (body length +-2.4 %, size +-1.2 %, 1.3 dp
  bob), faint fin sway; a bubble every 2.4-4.2 s from the snout (sometimes two), every third a bigger one with a "z";
  rings fade out as they rise. Tap (the slot in the list): wake = eyes open + one blink, hop and wiggle (spring
  impulses), soft Tick (AppHaptics, else Mochi tick); look left / right / at the +; swims to the + along a gentle curve
  (position spring k 34, zeta 0.92; heading = angular spring toward its velocity; body curve from angular velocity;
  undulation from speed); nudge: push 8 dp in, `AddButtonAnchor.bounce` (spring 0.3 / 520, velocity 7.5) scales and
  pushes the + glyph; back home (k 14), awake with blinks ~3.6 s, then dozes (droop, flutter, close). Tap while awake
  repeats the look + nudge; taps while swimming are ignored. Speed setting scales time.
- Adding a task: the fish darts off right and fades (0.5 s; with the + sheet it happens while PageCalm holds / under the
  sheet, so usually it is simply gone when the sheet closes). Emptying the day again: drawn in tail first (0.75 s), then
  asleep. First composition (app start on an empty day) starts asleep, no reveal. `present` waits for `state.loaded`.
- Structure: `NapSlot` (reserves 150 x 80 dp in TodayEmpty, tap + onVisibilityChanged + position) and
  `SleepingTickfishLayer` (full-page Spacer with its own graphicsLayer above the list, below the tab bar, so the fish
  can swim to the +; touch-transparent; fades under the top bar). `LocalAddAnchor` (NeetTabScaffold.kt, provided in
  NeetApp) gives the + rect and its bounce.
- Performance: one spring sim in plain fields, stepped in a withFrameNanos loop that writes ONE long state read only
  in the layer's drawBehind (no recomposition per frame). The loop runs only while the slot is visible, lifecycle
  RESUMED, no pushed page covers Today, no PageCalm; otherwise zero frames. Reduce Motion: still sleeping fish, no
  bubbles; a tap fades the eyes open ~1.4 s (frames only then), no swim.
- Emulator check (Limrun Android 15, 720x1616 @ 280 dpi, test build, 23 min): sleeping loop (closed-eye arcs, z bubble),
  tap -> wake -> look -> swim -> nudge + -> home -> doze, light and dark, Liquid Glass and Solid, blue and purple accents,
  switch off (old empty state, 0 frames), (i) note, Living Icon (plays, grey when off), add task (fish gone, no
  leftover), delete last task (fish drawn back in and sleeps), Reduce Motion, app in background (0 frames, 0 % CPU).
  gfxinfo (this emulator paces at 30 fps): sleeping idle on 180 frames / 6 s, 0 janky, UI thread p50 0.30 / p90 0.37 ms,
  render p50 6.0 / p90 6.9 ms (Glass, dark); wake -> nudge on Glass 181 frames 0 janky (UI 0.30 / 0.40, render 6.1 /
  6.9); on Solid 182 frames 0 janky (render 3.4 / 4.3); off or Reduce Motion idle = 0 frames; Reduce Motion tap = 60
  frames, 0 janky. Frames: project workspace `work/tickfish-frames/`.
- After the run (not re-checked on the emulator): fish box 86 -> 94 dp (slot 74 -> 80 dp), the look-around angles
  softened (-26/+22 -> -18/+16 deg; the first look overshot to ~-70 deg with the wake hop), no glint on the "z" bubble.
- Not checked: a real 120 Hz phone, RTL (the fish still faces right / swims to the + wherever it is), large font,
  Android 8-12 (koi Path fallback: the lids still draw), the tab bar collapsed, the leave animation without a sheet
  (e.g. a widget add while Today is open), rotation.

## v0.49.0 changes (1 Jan 2027)

**Living Icons** (round-3 idea #7; `ui/settings/LivingIcons.kt`, wired in `SettingsScreen.kt` `SwitchRow(..., living = LivingKind.X)`).
- Every effect switch row on Settings > Motion & Effects > Effects (16 rows: Tick Badges, Ink Strike, Day Melody,
  Badges Travel, Fish Leap, Widget Ticks, Paper Plane, Ink Theme Change, Day Turns Over, Exam Moon, Confetti, Fish in
  Bar, A Koi per Chapter, Fish Switch, Ink Fades, Celebrate) + the new Living Icons row draw their tile themselves: the
  row colour in a Mochi continuous-corner square (22.37 %), white line-art in a 24-unit glyph box (19/28 of the tile).
  Each kind is one `DrawScope` function of progress p (0..1); **p = 1 is the rest frame** (designs end on a readable icon).
- Plays one ~1.1 s linear run: when the row first becomes >= 90 % visible (`Modifier.onVisibilityChanged`, Compose UI
  1.10), on tap of the tile (no ripple), and when its switch turns on. Leaving the screen snaps to rest. Off = tile
  colour fades to `ios.gray` (360 ms) and freezes on rest; on = back to colour (260 ms) and plays. Reduce Motion = rest
  frames, instant colour. Try/speed/amount/Exam Day rows keep their static icons.
- Settings key `livingIcons` (default true): Effects > Look > Living Icons, with (i). Off = the old static SF tiles exactly.
- Performance rules (Tariq reported hangs): one `Animatable` per tile read only inside `drawWithCache/onDrawBehind`
  (no recomposition per frame), no graphicsLayer, no infinite clock, reusable Paths. **Never use `clipPath` here**: the
  first build clipped each tile to its squircle and the Effects page scroll went to ~36 ms/frame p50 on the Limrun
  emulator (render thread ~34 ms) vs ~9 ms off; shapes are now cut with `Path.op` and content clipped with `clipRect`
  only -> on 9-10 ms p50, 0 janky (UI 2.4-2.7 ms, render 7.4 ms) vs off 8-9 ms (UI 1.9-2.1, render 6.3).
- Emulator check (Limrun Android 15, 720x1616 @ 280 dpi, test build, 30 min): play on open / scroll-in, tap replay,
  switch off -> grey / on -> colour + play, Living Icons off = static icons, dark mode, Reduce Motion (frames identical
  over 2 s, tap does nothing). Frames: project workspace `work/living-icons-frames/`. Not checked: Liquid Glass vs
  Solid style (tiles do not depend on it), a real 120 Hz phone, RTL, large font, the final Ink Theme rest frame
  (blob radius reduced to 9.5 after the last emulator run so the disc reads as part-inked).

## v0.48.2 changes (1 Jan 2027)

**Peek Tomorrow removed: Tariq rejected it ("Delete this, I don't need it").** Do not bring it back or rebuild a
pull-down-on-Today preview. Everything v0.48.0 (f7919d1) and v0.48.1 (65e11ab) changed in `app/src` was restored to
the v0.47.0 (6620724) versions: `PeekTomorrow.kt` deleted, the Today overscroll hook, the DaySheet morph / motion blur /
catch / predictive back (DaySheet.kt, NeetApp.kt), the Settings "Today" section + row, `AppSettings.peekTomorrow` (key
removed; an old stored value is simply ignored), DemoSeed / MainActivity `seedTomorrow` hooks. Day sheets open and
close exactly as in v0.47.0. (The remaining "peek" words in `Drop.kt` / `DayWheel.kt` are the v0.20 date-wheel peek of
the drop, unrelated.) The v0.48.0 / v0.48.1 sections below are history only.

## v0.48.1 changes (1 Jan 2027)

**Peek Tomorrow, redesigned** (`ui/today/PeekTomorrow.kt`, `ui/today/DaySheet.kt`, `ui/NeetApp.kt`; research notes in
project workspace `work/peek-v2-notes.md`, frames in `work/peek-v2-frames/`).
- Card: G2 continuous corners (Mochi `MochiRoundedRectangle`, helper `squirclePath`), 0.5 dp hairline rim, lit top
  edge, baked soft shadow (alpha-only box blur), tracing-paper veil + fibres, crisp date. Baked once per (tomorrow's
  tasks, width, theme, font, RTL) off the main thread: software box blur x3 (~gaussian); `sharp` = progressive mix of
  sharp / 1.4 dp / 3.6 dp blur by height (top softest), `soft` = heavy blur; all masked to the squircle. Per frame:
  shadow + soft/sharp crossfade ("focus pull": focus = smooth(0.2t, 0.95t, gap)) + veil (alpha 1 - 0.42 focus) + date +
  rim + cue. No RenderEffect for the card, so Android 8-11 look the same.
- Cue: 16 dp ring at the header's end (start in RTL) fills with gap / threshold; armed = accent disc, chevron flips
  180 deg, pop via spring(0.52, 900); "Pull to open" slides out / "Release to open" in (4 dp). Haptics: AppHaptics Click
  1.0 over, 0.6 backing out (unchanged). Release keeps the cue (no flash); it resets when the gap closes or on cancel.
- Motion: parallax as before + iOS rubber band past the threshold (c*d*x/(d+c*x), c 0.35, d 160 dp). Release decision:
  open if armed, or downward flick > 900 px/s from >= 45 % of the threshold whose projection (g + v x 0.05 s) passes it;
  upward flick (< -350 px/s) cancels. Finger velocity from a VelocityTracker in the Initial-pass observer.
- Open: `DaySheetState.show(...)` then `sourceFn` (live card rect: follows the bounce home, lerps to the tucked rect
  under the bar), `sourceClip` (the gap; the morph is clipped to it near progress 0, k = smoothStep(0.04, 0.55, p)),
  `pushBack` (NeetApp scales the page to 0.965 with progress), `launchVelocity` (finger speed / travel, max 6 /s).
- DaySheet (all sources): continuous corners; `grow` starts from `launchVelocity` or its current velocity (reversals
  are velocity-continuous); drag-down close passes its fling speed; catch: finger down on a closing sheet (progress
  0.15-0.97) reopens it; `PredictiveBackHandler` scrubs grow 1 -> 0.68 with the back progress, commit closes from there,
  cancel springs back; motion blur: vertical `BlurEffect` on a full-screen wrapper while `grow.isRunning`, radius =
  |grow.velocity| x travel / 450, max 10 dp, API 31+, not in Reduce Motion, null at rest; Reduce Motion = 180 ms / 150 ms
  crossfade (alpha layer only then) instead of a snap.
- Perf fix: v0.48.0 kept a full-screen Spacer with a draw block over Today at all times; now the card's node (own
  graphicsLayer) is composed only while the gap is open (derivedStateOf, flips not frames) and not after the hand-off.
- Guards: eligible only if the list is at its very top at finger-down, one finger, no menu / keyboard / day sheet;
  ON_PAUSE bumps a generation (a cancelled gesture never opens); no open while the window is unfocused (e.g. the
  notification shade is down); a stale hand-off is cleared on the next release.
- Emulator (Limrun Android 15, 720x1616 @ 280 dpi, test build, 36 min): open by pull-and-release (frames
  `open-pull-release.png`), close by x / back (`close-x.png`, `close-back.png`), catch mid-close (`interrupt-catch-mid-close.png`),
  (i) note, switch off = plain bounce, drag from mid-list through the top and fling into the top = no open, open again
  after close. gfxinfo mid-list scroll (12 flings x 2-3 runs): render p50 on 12.0 / 11.0 ms, off 11.1 / 11.6 / 11.7 ms
  (same within noise); UI p50 on 2.5 / 2.1, off 1.9 / 1.4 / 1.7. Pull (3 pulls, below threshold): render p50 10.6 /
  p90 12.7 ms, UI p50 3.2 ms. Drag-down close on the emulator only moved the sheet ~100 px then sprang back (pre-existing
  drag; `input swipe` over scrolling content).
- Not checked on a device: predictive back scrub (needs a real back gesture), two-finger pull, rotation mid-gesture,
  RTL, large font, dark mode, Solid style / accents, Reduce Motion, empty tomorrow, Android 8-12, 120 Hz. The last two
  tweaks (tighter close clip, no cue flash on release, stale hand-off guard) were built but not re-run on the emulator.

## v0.48.0 changes (1 Jan 2027)

**Peek Tomorrow** (round-3 idea #5, `ui/today/PeekTomorrow.kt`). Overscroll at the top of Today reveals a tracing-paper
strip above the "Today" title with tomorrow's date and up to 3 faint tasks; release past threshold (112 dp, min 88 dp)
opens tomorrow's existing DaySheet grown from the paper; below threshold springs back with Mochi's own bounce.
Switch `AppSettings.peekTomorrow` (default on), Settings > Motion & Effects > Effects > Today (new section).
- Mochi's overscroll is not public; it is found once via a public Compose API. If a future Mochi breaks it, Peek Tomorrow
  is a no-op. Today has no pull-to-refresh. Fling into the top never opens.
- Paper drawn once into a Picture, clipped per frame; no list recomposition while pulling; no per-frame blur.
- Test-build-only hook: `--es seedTomorrow add|clear` (DemoSeed/MainActivity).
- Open: one emulator run showed render thread ~2.5 ms slower mid-list with it on (unconfirmed). Untested: 120 Hz phone,
  RTL, large font, Android 8-12, rotation.

## v0.47.0 changes (1 Jan 2027)

**Ink Strike** (round-3 idea #4, "Hand-drawn strike"; `ui/components/InkStrike.kt`). Ticking a task or subtask strikes
its title with a hand-drawn ink line; unticking lifts it. Switch: Settings > Motion & Effects > Effects > Ticks >
"Ink Strike" (`AppSettings.inkStrike`, default on, Pencil, orange tile, (i) note). Off = no line (titles only turn grey,
exactly as before; no pointer probe, no measuring).

- Wiring: `TaskLine(strikeKey = id)` (Today / day sheet task rows, list headers, subtasks; the guide passes none) adds
  `Modifier.inkStrikePress(key)` on the row (Initial-pass pointer probe: down time + which half was touched, never
  consumed) and `Modifier.inkStrike(id, title, done, style, maxLines)` on the title Text. Callers cue the stroke:
  `InkStrike.cue(id, strike)` in the row's onClick and in the swipe Complete / Complete all / Not done actions
  (TodayScreen TaskRow, TaskGroup, SubtaskRow). A change seen while composed with no cue (a list completing with its last
  subtask, the widget) gets a default cue. Tap length 70-330 ms -> 180-350 ms per line (x (0.62 + 0.38 x lines), max
  680 ms; / the Speed setting); a swipe's own touch counts as a long press (~350 ms, side = where the finger went down); no touch at all (Complete all
  from a cue-less path) = 230 ms from the text's start side. Untick 170 ms.
- Cues are shared per task id with live progress (`Cue.progress`, written each animation frame), so a row that moves
  to Done (or back) mid-stroke continues from the same point in its new composition (Animatable starts at the cue's
  progress: no flash of the whole line). A cue not picked up in 1.6 s, or stalled 0.7 s, counts as finished (still line).
  Existing done rows: still line, never replayed (scroll / recomposition / app start).
- Geometry: a TextMeasurer layout of the same text / style / width / maxLines as the title (Mochi's Text has no public
  onTextLayout), per line from the first to the last visible glyph, y = baseline - ~0.29 em; seeded per task id + line:
  over-run 1.5-4 / 2.5-6 dp, slant 0.35-1.45 dp (mostly rising), bow, two-sine wobble, pressure (attack 6-11 %, tail
  16-26 %, thinning 12 % along), ragged edges (value noise, 13 %). Pen width 0.12 em (1.6-3.6 dp). Samples every 2 dp,
  cached in an LRU (160) keyed by id|width|side|font|maxLines|style|text; the full line is one cached core Path + one
  halo Path (+0.55 dp, alpha 0.2 light / 0.12 dark). Only animating rows rebuild a partial path per frame (round nib
  head). Ink colour = lerp(onSurface, accent, 0.34 light / 0.28 dark) at 0.82 / 0.86 alpha.
- Draw phase only: `drawWithCache` on the title, progress = `Animatable` read in draw; no layer per row, no state writes.
  The line is drawn inside the title's own draw, so any layer effect put on a title later (e.g. the Syllabus ink-fade
  RenderEffect) would fade it with the letters. Today titles do not use Ink Fades today (that is Syllabus chapter names).
- Reduce Motion: 140 ms alpha fade in / out of the full line.
- Test build only: `am start ... --ez seedMany true` (DemoSeed.many: 36 tasks, two thirds done, long wrapping titles,
  a list with long subtasks).
- Emulator check (Limrun Android 15, 720x1616 @ 280 dpi, test build, ~13 min): tap right half (pen from the right) and
  left half (from the left), 3-line title with a slow press (line by line; row moved to Done mid-stroke at 10x animator
  scale and finished there), subtask untick (ink lifts to the start), three rapid taps, swipe Complete, dark mode,
  Liquid Glass and Solid, purple accent, Reduce Motion (fade), switch off (grey only), the (i) note. gfxinfo scroll of
  the long list (12 flings, ~320 frames): on UI p50 1.5 / p90 3.4 ms (first pass while lines are first built 2.3 / 5.3),
  off 1.8 / 3.8; janky 0-1 either way; three rapid ticks 78 frames 0 janky. Frames: project workspace
  `work/strike-frames/`. After the check the pen was made ~11 % thicker and the dark-mode halo lighter (not re-run).
- Not checked: a real 120 Hz phone, RTL, large font on the phone, the day sheet, Android 8-12.
