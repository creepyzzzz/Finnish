# NEET Prep Tracker: Mochi Compose research and build blueprint

Researched 13 Dec 2026 (IST). Sources: the mochi-compose repo at `main` commit `b22d6a5` (12 Dec 2026) and tag `v0.3.0`, both downloaded and read locally; Maven Central; JitPack; Google Maven; official NCERT textbook PDFs; Android Developers docs; Things/Todoist help pages. Code marked **(from source)** is copied from those files. Code marked **(proposed)** is my design for this app, written against the APIs I found.

Local copies of the library (for grep while building):
- `/workspace/projects/a841c397-d4b2-4545-9bcc-adae97185478/work/mochi-compose-main/` (main, b22d6a5)
- `/workspace/projects/a841c397-d4b2-4545-9bcc-adae97185478/work/mochi-compose-0.3.0/` (release tag)

---

## 0. The five things that matter most

1. **The released version and the docs don't match.** Maven Central's latest is **0.3.0** (published 18 Nov 2026). The repo `main` is **0.4.0-SNAPSHOT**, and all current docs, `llms.txt`, `AGENTS.md` and the starter describe main. Main-only APIs include `MochiLucideIcon` (Lucide icons), `MochiFloatingActionButton`, `MochiHeroIconButton`, `MochiFeedback`/`MochiTheme.feedback` haptics+sound, `MochiListIconTile`, and a big round of performance fixes. 0.3.0 ships only Ionicons (`MochiIonicon`).
   **Recommendation:** pin the JitPack build of the latest main commit, `com.github.feice11.mochi-compose:<module>:b22d6a5`. I checked it: it builds, and the POMs are live for mochi-compose, mochi-icons and mochi-ios. Move to `io.github.feice11:*:0.4.0` once it's on Maven Central. If you'd rather stay on a stable release, use `0.3.0` and read the docs from the `v0.3.0` tag only.
2. **Mochi has its own navigation.** A string-route back stack (`rememberMochiNavigator` + `MochiNavHost`) with push, card-morph (`mochiNavSource`), predictive back, full-screen swipe-back and shared-toolbar morphing. **Don't use Navigation 3, AndroidX NavHost, AnimatedContent or SharedTransitionLayout for screens.** Shared-toolbar morphs only work inside one `MochiNavHost`.
3. **There's no material3.** Use `ui.feice.mochi.basic.Text`, `MochiTheme.textStyles`, `MochiTheme.colorScheme`, `MochiRoundedRectangle` and `MochiCapsule` (never `RoundedCornerShape`). Don't add `glance-material3`, because Glance's own `GlanceTheme` is enough.
4. **The 6-column grid fits a phone as a second line of 6 check circles under each chapter title.** That's 6 × 44 dp touch targets = 264 dp, which fits even with Tariq's large display size. Column meaning comes from a fixed legend pinned per subject page. Tapping the title opens the chapter page.
5. **Syllabus data:** 79 NCERT rationalised chapters. Physics 28 (14 + 14), Chemistry 19 (9 + 10), Botany 17 (10 + 7), Zoology 15 (9 + 6). With 6 stages each, that's 474 ticks in total. The full lists are in §B.3.

---

# A. Mochi Compose library

## A.1 What it is

- Repo: https://github.com/feice11/mochi-compose (Apache-2.0, 191★, last push 12 Dec 2026). Description: "Jetpack Compose components with iOS-style motion, G2 continuous corners and an AGSL liquid glass."
- It pairs Monet dynamic colour and Material 3 Expressive shapes and type scale with iOS 26 layout conventions: grouped lists, large titles, sheets, menus, springs, liquid glass, and adaptive haptics with synthesised sound.
- Modules: `mochi-compose` (core), `mochi-icons` (Lucide 1.86.0 on main, 2,170 icons; Ionicons on 0.3.0), `mochi-ios` (iOS appearance: `MochiIosTheme`, `IosPalette`, `iosMaterials`), `mochi-nothing` (Nothing appearance).
- Packages: `ui.feice.mochi.basic` (controls and overlays), `.list`, `.navigation`, `.theme`, `.effect.*` (content, glass, overscroll, mask, scroll, symbol), `.haptic`, `.sound`, `.shape`, `.chart`, `.anim`, `.icons`, `.ios`.
- **Discrepancy with the brief:** `mochi-showcase/` isn't an Android app. It's a WebGL/JS promo film (`index.html`, `bundle.js`, `renderer.js`, `physics.js`). The Android sample is `example/`: a component catalog (`demo/`) plus a copyable skeleton (`starter/MochiAppStarter.kt`). The docs say explicitly: *"The demo pages under example/.../demo are a component catalog, not screen templates; never copy their layouts."*

## A.2 Versions and requirements (verified)

| Item | Value | Source |
|---|---|---|
| Maven Central latest | `0.3.0` (versions: 0.2.0, 0.3.0), lastUpdated 2026-11-18 | repo1.maven.org …/mochi-compose/maven-metadata.xml. mochi-icons, mochi-ios and mochi-nothing are also 0.3.0 |
| main branch version | `0.4.0-SNAPSHOT` | `gradle.properties` |
| JitPack | `com.github.feice11.mochi-compose:mochi-compose:b22d6a5` (also `:mochi-icons`, `:mochi-ios`, `:mochi-nothing`), POM HTTP 200 | jitpack.io |
| compileSdk | 36 (required) | README, `mochi-compose/build.gradle.kts` |
| minSdk | 23 | same |
| targetSdk used by the example | 35 | `example/build.gradle.kts` |
| Kotlin | 2.3.0 + Compose Compiler plugin `org.jetbrains.kotlin.plugin.compose` | `gradle/libs.versions.toml` |
| AGP used by the library | 8.13.2 | same |
| Java | 17 | integration guide |
| Compose BOM the library is built against | 2025.04.01 (Compose UI/foundation 1.8.0) | POM / libs.versions.toml |
| Transitive deps | compose ui, ui-graphics, foundation; `io.github.kyant0:capsule:2.1.3` (G2 corners); `io.github.kyant0:backdrop:1.0.6` (glass capture); `com.materialkolor:material-color-utilities:4.1.1`; `org.jetbrains.kotlinx:kotlinx-collections-immutable:0.5.2`; `androidx.graphics:graphics-shapes:1.1.0`; `activity-compose:1.10.1` | 0.3.0 POM and b22d6a5 POM |

## A.3 Gradle setup

README **(from source)**:
```kotlin
dependencies {
    implementation("io.github.feice11:mochi-compose:0.3.0")

    // Optional modules
    implementation("io.github.feice11:mochi-icons:0.3.0")   // Lucide vector icon set
    implementation("io.github.feice11:mochi-ios:0.3.0")     // iOS appearance
    implementation("io.github.feice11:mochi-nothing:0.3.0") // Nothing appearance
}
```

Recommended for this app, pinned to main via JitPack **(proposed)**:
```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io") { content { includeGroup("com.github.feice11.mochi-compose") } }
    }
}
// app/build.gradle.kts
val mochi = "b22d6a5" // main @ 12 Dec 2026; swap to io.github.feice11:*:0.4.0 when released
implementation("com.github.feice11.mochi-compose:mochi-compose:$mochi")
implementation("com.github.feice11.mochi-compose:mochi-icons:$mochi")
implementation("com.github.feice11.mochi-compose:mochi-ios:$mochi")
```

Things the example app does that we should copy **(from source, `example/build.gradle.kts`)**:
```kotlin
// mochi-compose maps its low-latency sound effects directly from bytes in the APK
androidResources { noCompress += listOf("wav") }

composeCompiler {
    stabilityConfigurationFiles.add(rootProject.layout.projectDirectory.file("gradle/compose-stability.conf"))
}
```
The release build uses `isMinifyEnabled = true`, `isShrinkResources = false` and `proguard-android-optimize.txt`. The library ships its own consumer R8 rules (`mochi-compose/consumer-rules.pro`), which keep `ScrollableContainerNode.TraverseKey` and the `TraversableNode` classes, because press feedback reads them by name.

`gradle/compose-stability.conf` **(from source)**, worth copying into our project:
```
kotlin.ranges.IntProgression
kotlin.ranges.IntRange
kotlin.ranges.LongProgression
kotlin.ranges.LongRange
kotlin.ranges.UIntProgression
kotlin.ranges.UIntRange
kotlin.ranges.ULongProgression
kotlin.ranges.ULongRange
kotlin.ranges.ClosedFloatingPointRange
androidx.compose.animation.core.AnimationSpec
androidx.compose.animation.core.FiniteAnimationSpec
com.kyant.backdrop.**
com.kyant.capsule.**
java.util.Locale
```

Manifest essentials (integration guide): `android:enableOnBackInvokedCallback="true"` on `<application>` for predictive back; `android:windowSoftInputMode="adjustResize"`; `<uses-permission android:name="android.permission.VIBRATE"/>` to unlock the stronger haptic backends; optionally `android:colorMode="wideColorGamut"`.

## A.4 App skeleton: theme + navigation

### The official starter, `MochiAppStarter.kt` (from source, main, comments translated)
```kotlin
class MochiAppStarterActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        mochiEnableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { MochiAppStarter() }
    }
}

private const val Home = "home"
private const val Detail = "detail"
// Both pages share one navId for the primary action, so the top-bar button can pair and morph during the push
private const val PrimaryAction = "starter.primary"

@Composable
fun MochiAppStarter(modifier: Modifier = Modifier) {
    val controller = remember { ThemeController(ColorSchemeMode.MonetSystem) }
    MochiTheme(controller = controller) {
        val nav = rememberMochiNavigator(Home)
        val toast = rememberMochiToastState()

        ProvideMochiOverscroll {
            MochiNavHost(nav, modifier.fillMaxSize()) { route ->
                val back: @Composable () -> Unit = { MochiBackButton(history = ::starterTitle) }
                // Use MochiLazyCompactTitleScaffold when the body has section headings outside cards
                when (route) {
                    Home -> MochiLazyLargeTitleScaffold(
                        title = starterTitle(Home),
                        actions = {
                            MochiBarIconButton(
                                onClick = { nav.push(Detail) },
                                modifier = Modifier.semantics { contentDescription = "New" },
                                navId = PrimaryAction,
                                contentKey = "plus",
                            ) { MochiLucideIcon("plus") }
                        },
                    ) {
                        // page content
                    }

                    Detail -> MochiLazyLargeTitleScaffold(
                        title = starterTitle(Detail),
                        navigationIcon = back,
                        actions = {
                            MochiBarButton(
                                "Done",
                                onClick = {
                                    toast.show("Saved")
                                    nav.pop()
                                },
                                navId = PrimaryAction,
                            )
                        },
                    ) {
                        // page content
                    }
                }
            }
            // Outside the NavHost, so the toast isn't interrupted by page changes
            MochiToastHost(toast)
        }
    }
}
```

### How the demo app sets up theme + navigation (from source, `example/.../MainActivity.kt`, `DemoApp.kt`, `DemoAppearance.kt`, trimmed)
```kotlin
override fun onCreate(savedInstanceState: Bundle?) {
    mochiEnableEdgeToEdge()
    super.onCreate(savedInstanceState)
    val appContext = applicationContext
    PreloadScope.launch { MochiLucide.preload(appContext) }   // warm icon tables off the main thread
    setContent {
        val appearance = rememberDemoAppearance()
        val reveal = rememberMochiThemeRevealState()
        MochiThemeRevealHost(reveal, Modifier.fillMaxSize()) {   // animated theme switches
            DemoTheme(appearance) {
                Box(Modifier.fillMaxSize().background(MochiDefaults.groupedBackground())) {
                    DemoApp(controller = appearance.controller, /* … */)
                }
            }
        }
    }
}
private val PreloadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

// DemoTheme: everything wired once at the root
CompositionLocalProvider(
    LocalMochiFloatingTopBarControls provides appearance.floatingControlsOnly,
    LocalMochiLiquidThumbs provides (appearance.style == DemoStyle.Ios),
    LocalMochiControlPalette provides controlPalette,
) {
    MochiTheme(colors = colors, textStyles = textStyles, materials = materials,
               hapticSpec = hapticSpec, soundSpec = soundSpec, content = content)
}
internal fun demoMaterials(appearance: DemoAppearance): MochiMaterials {
    val edge = if (appearance.blurEffects) MochiScrollEdge.of(appearance.topBarStyle) else null
    if (!appearance.glass) return MochiMaterials(scrollEdge = edge)
    return mochiGlassMaterials(appearance.glassMaterial, scrollEdge = edge)
}

// DemoApp: one MochiNavHost at the root; the "home" route hosts the tab scaffold
val homeTabs = rememberMochiTabScaffoldState()
val nav = rememberMochiNavigator(initialRoute)
ProvideMochiOverscroll {
    MochiNavHost(nav, modifier.mochiSheetBackdrop(updates), predictiveBack = true) { route ->
        when {
            route == "home" -> HomeScreen(controller, homeTabs, listMode, changeView)
            route == "about" -> AboutPage(/* … */)
            else -> /* catalog page by id */
        }
    }
}
// HomeScreen
MochiTabScaffold(
    items = tabs, state = homeTabs, collapseOnScroll = false,
    behavior = MochiTabBarDefaults.iconOnlyBehavior(selectedLabelOnly = true),
) { page -> when (page) { 0 -> CatalogGrid(/*…*/); /* … */ else -> ThemeTab(controller) } }
```
Pattern to copy: **one `MochiNavHost` at the root. Its root route is a `MochiTabScaffold`. Detail routes are pushed on top**, and the tab bar hides itself when covered.

## A.5 Theme

`MochiTheme` (in `ui.feice.mochi.theme`) has two overloads: `MochiTheme(controller: ThemeController, …)` and `MochiTheme(colors: MochiColorScheme, …)`. Both take `textStyles = defaultTextStyles()`, `shapes = defaultShapes()`, `motionScheme = defaultMotionScheme()`, `systemBarAppearance = true`, `materials`, `shadows`, `hapticSpec`, `soundSpec` and `content`.

- **Dynamic colour / Monet:** `ThemeController(ColorSchemeMode.MonetSystem)`. Modes are `System | Light | Dark` (seeded from `keyColor`, default `0xFF2B6A5A`) and `MonetSystem | MonetLight | MonetDark`, which use the wallpaper accent on API 31+ and fall back to `keyColor` below that. You also get `paletteStyle` (`TonalSpot`, `Expressive`, `Vibrant`, `Content`, `Fidelity`, `Neutral`) and `contrastLevel` −1..1. Runtime changes interpolate in Oklab over 420 ms.
- **Dark mode:** `System` modes follow `isSystemInDarkTheme()`. The outermost `MochiTheme` sets status and navigation bar icon contrast itself, so never call `isAppearanceLightStatusBars` per screen.
- **Static scheme:** `MochiTheme(colors = if (dark) darkColorScheme() else lightColorScheme())`. Wrap it in `animateMochiColorScheme(scheme)` for animated switches.
- **iOS appearance (mochi-ios)** **(from source)**:
```kotlin
@Composable
public fun MochiIosTheme(
    isDark: Boolean = isSystemInDarkTheme(),
    highContrast: Boolean = false,
    textStyles: MochiTextStyles = defaultTextStyles(),
    shapes: MochiShapes = defaultShapes(),
    motionScheme: MochiMotionScheme = defaultMotionScheme(),
    glass: Boolean = true,
    blur: Boolean = true,
    glassMaterial: MochiGlass = MochiGlassDefaults.Regular,
    materials: MochiMaterials = iosMaterials(glass = glass, blur = blur, glassMaterial = glassMaterial),
    hapticSpec: MochiHapticSpec = LocalMochiHapticSpec.current,
    content: @Composable () -> Unit,
)
```
  It supplies iOS 26.5 system colours (`IosPalette`), green switches and iOS control palettes. Metrics and springs stay Mochi's.
- **Tokens:** `MochiTheme.colorScheme` (full MD3 role set), `MochiTheme.textStyles` (MD3 15-step scale plus iOS `largeTitle` 34/41 Bold, `navTitle` 17/22 SemiBold, `body` 17/22, `subhead` 15/20, `footnote` 13/18, with `.emphasized()` and `.prominent()`), `MochiTheme.shapes` (G2: `extraSmall` 4, `small` 8, `medium` 12, `large` 16, `largeIncreased` 20, `extraLarge` 28, `extraLargeIncreased` 32, `extraExtraLarge` 48, `full` = capsule), `MochiTheme.motionScheme`, `MochiTheme.shadows`.
- **`MochiDefaults`:** `PageHorizontalPadding` 16 dp, `SectionSpacing` 28 dp, `StageSpacing` 36 dp, `groupedBackground()`, `groupedContainer()`, `sheetBackground()`, `fill()`, `DisabledAlpha` 0.4.
- **`MochiGraphics.level`:** `Mid` (no AGSL shaders), `High` (default), `Extra` (1.5× blur and requests the highest refresh rate).

**Recommendation for Tariq (flat, Apple-style, no glow or gloss):** `MochiIosTheme(glass = false, blur = true)`. That gives solid bars plus the iOS 27-style frosted scroll edge under the top bar, with no liquid glass. Liquid glass is Beta, costs GPU and battery, and is exactly the "gloss" he dislikes. A seeded `ThemeController(ColorSchemeMode.System, keyColor = …)` is the alternative if we want one brand accent. Either way, it's set once at the root.

## A.6 Component reference (only what this app needs)

Signatures come from the docs' parameter tables on main. All exist in both 0.3.0 and main unless marked **[main only]**.

### Scaffolds, title bars, tab bar
- `MochiLargeTitleScaffold(title, modifier, subtitle: String? = null, scrollState, navigationIcon: (@Composable () -> Unit)? = null, actions: (@Composable RowScope.() -> Unit)? = null, searchBar = null, background = MochiDefaults.groupedBackground(), barHeight = 50.dp, contentSpacing = 28.dp, onRefresh: (suspend () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit)`. Large title starts expanded and collapses on scroll, with blur hand-off to the centred `navTitle` and snapping.
- `MochiLazyLargeTitleScaffold` / `MochiLazyCompactTitleScaffold`: the same parameters, but with `listState: LazyListState` and `content: LazyListScope.() -> Unit`. They apply `withMochiItemAnimation()` (auto `animateItem`) and provide `LocalMochiListItemSpacing`. **Use these for every long screen.**
- Rule: if a screen has section headings outside cards, use the Compact scaffold. Otherwise use the Large scaffold.
- `MochiTitleBar(…)` sits over a custom scroller. Bar controls: `MochiBackButton(modifier, colors, history: ((String) -> String)? = null, onClick = null)`, `MochiBarButton(text, onClick, navId)`, `MochiBarIconButton(onClick, modifier, navId, contentKey) { icon }`, `MochiBarIconDropdown`, `MochiBarGroup(navId) { MochiBarGroupItem(onClick, navId, contentKey) {…} }`.
- `MochiTabScaffold(items: ImmutableList<MochiTabItem>, modifier, state = rememberMochiTabScaffoldState(), onSelect = {}, colors, behavior = MochiTabBarDefaults.behavior(), background, swipeBetweenTabs = true, collapseOnScroll = true, content: @Composable (index: Int) -> Unit)`. It keeps per-tab state and scroll position, scrolls to top on reselect, hides when covered by a push, and gives bottom clearance through `LocalMochiBottomBarInset` / `MochiTabScaffoldDefaults.contentBottomPadding()`.
- `MochiTabItem(label: String, selectedIcon: (@Composable (tint: Color) -> Unit)? = null, badge: String? = null, icon: @Composable (tint: Color) -> Unit)`.

Tab bar example **(from source, docs/components/tabbar.md)**:
```kotlin
val tabs = remember {
    persistentListOf(
        MochiTabItem(
            label = "Catalog",
            selectedIcon = { tint -> MochiLucideIcon("layout-grid", tint = tint, style = MochiIconStyle.Filled) },
        ) { tint -> MochiLucideIcon("layout-grid", tint = tint) },
        // …
    )
}
val tabState = rememberMochiTabScaffoldState()
MochiNavHost(navigator) { route ->
    when (route) {
        "home" -> MochiTabScaffold(items = tabs, state = tabState, onSelect = { viewModel.onTabSelected(it) }) { index ->
            when (index) { 0 -> CatalogPage(); 1 -> DetectorPage(); else -> SettingsPage() }
        }
        "detail" -> DetailPage(onOpenDetector = { tabState.select(1); navigator.popTo(0) })
    }
}
```

### Lists (`ui.feice.mochi.list`)
- `MochiListSection(modifier, header: String? = null, footer: String? = null, colors, content)` is a 26 dp G2 card with 0.5 dp hairlines. `MochiListCard(modifier, colors, showDividers = true, animateHeight = true, content)`.
- `MochiListRow(title: String, modifier, onClick: (() -> Unit)? = null, subtitle = null, value: String? = null, leading = null, trailing = null, chevron = false, checked = false, loading = false, enabled = true, destructive = false, colors, titleTrailing = null, status = null, leadingStyle = MochiListLeadingStyle.Symbol, leadingSize = 28.dp)`. Minimum row height is 52 dp. The press highlight waits 70 ms to tell taps from scrolls.
- Lazy sections: `LazyListScope.mochiListSection(key, header, footer) { rows(items, key = { it.id }) { … }; row(key = "add") { … } }`. Each row is its own lazy item but draws as one continuous card.
- `MochiSwipeRow(actions: List<MochiSwipeAction>, modifier, leadingActions = emptyList(), fullSwipe = true, fullSwipeFraction = 0.6f, dividerInset, actionWidth = 76.dp, background, hapticProfile, content)`. `MochiSwipeAction(label, color, onClick, contentColor = White, removesRow = false, icon = null)`. Only one row is open at a time. A full swipe past 60% runs the outer action, with a threshold haptic. `removesRow` slides the row out and collapses its height before calling `onClick`.
- `MochiListDisclosure`, `MochiSelectableRow` + `rememberMochiListEditState()` (multi-select), `rememberMochiReorderState { from, to -> }` + `Modifier.mochiReorderable(state, key, index, liftedColor)` (long-press drag to reorder, with haptics), `MochiListButton`, `MochiListStatusChip`, `MochiListSliderRow`, `MochiListTextFieldRow`, `MochiListFormRow`.

Swipe row example **(from source, docs/components/list.md)**:
```kotlin
MochiListSection {
    MochiSwipeRow(
        actions = listOf(
            MochiSwipeAction("Delete", cs.error, onClick = { remove(item) }, removesRow = true),
            MochiSwipeAction("Flag", cs.tertiary, onClick = { flag(item) }),
        ),
    ) {
        MochiListRow(title = item.title, onClick = { open(item) })
    }
}
```

### Cards
There's no generic "Card". Cards are `MochiListCard` / `MochiListSection`. For a custom card, use `Modifier.background(MochiDefaults.groupedContainer(), MochiRoundedRectangle(26.dp))` plus `mochiPressDeform()` + `mochiPressGlow(rememberMochiGlowState(), shape)` + `clickable(indication = null)`. The rule is **one card layer at most**: never nest cards.

### Checkbox / switch (`ui.feice.mochi.basic`)
- `MochiCheckbox(checked, onCheckedChange: ((Boolean) -> Unit)?, modifier, enabled = true, colors = MochiCheckboxDefaults.colors())`. It's a 24 dp circle with a 1.5 dp ring. Checking fills the disc, strokes the check mark along its path, and fires a confirmation haptic. Pass `onCheckedChange = null` when the whole row owns the tap.
- `MochiSwitch(checked, onCheckedChange, modifier, enabled, colors, gel = 0.6f, hapticProfile)`.

### Buttons
- `MochiButton(onClick, style = MochiButtonStyle.Filled|Tonal|Outlined|Text|Glass|ProminentGlass, …) { Text(…) }` is text-only, at natural width.
- `MochiIconButton(onClick, style, size, enabled) { icon }`: 48 dp by default, 36 dp `IconSizeSmall`.
- **[main only]** `MochiFloatingActionButton(onClick, modifier) { MochiLucideIcon("plus", size = MochiButtonDefaults.IconGlyphFloating, contentDescription = "Create") }`: 56 dp, used inside `MochiToolbarScaffold`.
- **[main only]** `MochiHeroIconButton`: 64/72 dp.
- `MochiButtonGroup` is only for paired actions. `MochiHoldButton` is hold-to-confirm.

### Sheets and dialogs
- `rememberMochiSheetState(detents = listOf(MochiSheetDetent.Medium, MochiSheetDetent.Large), initial = detents.first())` with `.show()`, `.hide()`, `.isVisible`. **There are only two detents:** Medium (top edge at 50% of the window, floating 8 dp in) and Large (full height, 12 dp below the status bar). There's no "fit content" detent.
- `MochiSheet(state, onDismiss, navigator = null) { MochiSheetHeader(title, navigationIcon, actions); MochiSheetContent { … } }`. Put `Modifier.mochiSheetBackdrop(state)` on the page behind it so the page scales back. `MochiSheetScaffold(header = {…}) { … }`. Multi-page sheets get their own `MochiNavigator` passed to both the `MochiSheet` and its inner `MochiNavHost`.
- `MochiDialog(visible, onDismissRequest, title, message, icon = null, actions = persistentListOf(MochiDialogAction("Cancel", MochiDialogActionRole.Cancel), MochiDialogAction("Delete", MochiDialogActionRole.Destructive) { delete() })) { optional MochiDialogScrollContent {…} }`. `MochiConfirmationDialog`. `MochiDialogTextField`.

Sheet example **(from source, docs/components/sheet.md)**:
```kotlin
val sheet = rememberMochiSheetState() // Medium + Large by default
Box(Modifier.mochiSheetBackdrop(sheet)) {
    MochiButton(onClick = { sheet.show() }) { Text("Open Sheet") }
}
MochiSheet(state = sheet, onDismiss = { /* after the dismiss animation */ }) {
    MochiSheetHeader(
        title = "Join Network",
        navigationIcon = { MochiBarIconButton(onClick = { sheet.hide() }) { MochiLucideIcon("x", contentDescription = "Close") } },
        actions = {
            MochiBarIconButton(onClick = { save(); sheet.hide() },
                colors = MochiButtonDefaults.colors(MochiButtonStyle.Filled)) {
                MochiLucideIcon("check", contentDescription = "Confirm")
            }
        },
    )
    MochiSheetContent {
        MochiListSection { MochiListRow("Auto-Join", trailing = { MochiSwitch(autoJoin, { autoJoin = it }) }) }
    }
}
```

### Text fields
- `MochiTextField(value, onValueChange, modifier, placeholder = "", enabled, singleLine = true, maxLines, secure = false, error: String? = null, supportingText, maxLength, clearButton = true, keyboardOptions, keyboardActions, shakeTrigger, shape, textStyle = MochiTheme.textStyles.body, colors, leading, trailing, selectAllOnFocus, leadingInset, onRevealChange, onFocusChange)`. An error tints the field and shakes it.
- `MochiInlineTextField(value, onValueChange, editing, onEditingChange, modifier, style, color, maxLines = 1, editOnTap = true, allowEmpty = false, highlight)`: tap the text to edit it in place, which suits task-title editing.
- `MochiKeyboardToolbar(onDone, modifier, onPrevious = null, onNext = null, doneLabel, outline, content: (@Composable RowScope.() -> Unit)? = null)`. It's an iOS `inputAccessoryView`: it appears only while the IME is open, is backgroundless, and already applies `imePadding`. **This is the base for our quick-add bar.**

### Segmented control
`MochiSegmentedControl(selectedIndex, onSelect, items: ImmutableList<String>, modifier, enabled, colors, behavior = MochiSegmentedDefaults.behavior(height = 36.dp, …))`. It's the iOS 26 equal-width capsule with a jelly thumb and drag-scrubbing with haptic ticks.
```kotlin
MochiSegmentedControl(selectedIndex = selected, onSelect = { selected = it },
    items = persistentListOf("Day", "Week", "Month", "Year"), modifier = Modifier.fillMaxWidth())
```

### Progress
- `MochiProgressBar(progress: Float, modifier, color = primary, trackColor = 30% of color, height = 6.dp)` animates via `MochiMotionTokens.Page`.
- `MochiProgressRing(progress: Float?, modifier, size = 28.dp, strokeWidth = 3.dp, color, trackColor, sweep = 360f, content = null)`. `null` means indeterminate.
- `MochiActivityIndicator`, `MochiSkeleton`. **[main only]** `MochiWavyProgressBar` / `MochiWavyProgressRing`. `MochiGauge`.
```kotlin
MochiProgressRing(progress = downloadProgress, size = 56.dp, strokeWidth = 6.dp) {
    Text("${(downloadProgress * 100).roundToInt()}%", style = MochiTheme.textStyles.footnote)
}
```

### Empty state, toast
- `MochiEmptyState(title, modifier, message = null, icon = null, action = null)` sits directly on the page and blurs in on first composition.
- `rememberMochiToastState()` + `MochiToastHost(state)` (hoisted above routes) + `toast.show(title, subtitle = null, icon = { tint -> … }, durationMillis = 2200, feedback = MochiFeedbackKind.Subtle, onClick = null)`. **There's no action button.** For undo, use `onClick` ("Completed. Tap to undo"). The toast is a capsule from the top edge, and swiping up dismisses it.

### Context menu
`MochiContextMenu(items = persistentListOf(MochiItem(label, icon = { tint -> … }, destructive, divider, onClick)), onItemClick = { index -> }, shape, cornerRadius) { anchor content }`. Long-press lifts a preview with a metaball menu. `MochiDropdown` / `MochiIconDropdown` / `MochiBarIconDropdown` are the lighter menus.

### Liquid glass (Beta)
`MochiGlass(style = Regular|Thick|Frosted, tint, adaptive, spacing, fallback)`, applied through `MochiTheme(materials = mochiGlassMaterials())` or `iosMaterials(glass, blur)`. It covers only bars, menus, sheets, dialogs and bar controls. Full AGSL needs API 33. On API 31–32 it falls back to blur plus a face matrix, and below that to a solid colour. **Don't use it in this app** (see A.5). Never `clip()` a `MochiGlassSurface`, and never put a WebView inside `mochiBackdropSource`.

### G2 continuous corners
`MochiRoundedRectangle(radius)`, `MochiCapsule`, `ContinuousRoundedRectangle(radius, MochiContinuity)` (Kyant Capsule). For concentric insets: `MochiConcentric.inner(outer, inset)`, `MochiConcentricContainer(corner, padding) { … MochiConcentric.shape() }`. App-icon clip: `MochiRoundedRectangle(size * 0.2237f)`.

## A.7 Motion, navigation and transitions

- **It ships a full navigation and transition system**, so there's no need for Navigation 3 or SharedTransitionLayout.
  - `rememberMochiNavigator(root)` (saveable String stack: `backStack`, `current`, `canPop`, `isTransitioning`), `push(route)`, `push(route, from = sourceKey)`, `pop()`, `popTo(index)`.
  - `MochiNavHost(navigator, modifier, spec = MochiNavDefaults.spec(), corners = null, predictiveBack = LocalMochiPredictiveBack.current, windowGlass = true, content: @Composable (route) -> Unit)`.
  - **Push:** the incoming page slides from the right while the page underneath shifts 30% left and dims. Both directions use the critically damped `MochiMotionTokens.Page` spring and can be reversed mid-flight.
  - **Card morph:** `Modifier.mochiNavSource(key, cornerRadius, color)` + `nav.push(route, from = key)`. The whole page grows out of the card: open is `MochiSprings.smooth(350)` for size and `smooth(375)` for position; close is 350 ms with 0.1 bounce, and it tracks the scrolling source card. `mochiNavSharedElement(key, shape, contentScale)` flies elements inside the morph. `LocalMochiNavTitleSharedKey` flies a card title into the bar.
  - **Back:** predictive back from the left edge, plus **full-screen right-swipe back from anywhere** (horizontal drags left unconsumed by children). Don't install your own `BackHandler`.
  - **Shared toolbar:** bar controls with the same `navId` morph between pages. `MochiBackButton` auto-registers as `"mochi.back"`. Icons need a stable `contentKey`.
  - `rememberMochiNavSettled()` lets you defer heavy work until a page has finished opening.
- **Springs:** `MochiSprings.smooth` (bounce 0, 500 ms), `crisp` (0.1, 300), `snappy` (0.15, 500; content transitions use `snappy(300)`), `bouncy` (0.3, 500), and `mochiSpring(durationMillis, bounce)` (stiffness k = (2π/duration)²). `MochiTheme.motionScheme`: `fastSpatial` (ζ 0.6, k 800), `defaultSpatial` (0.8/380), `slowSpatial` (0.8/200), effects springs at ζ 1. `MochiMotions` presets: `Ios26`, `Ios27Menu`, `IosSmooth`/`IosSnappy`/`IosBouncy`, and others.
- **Press feedback:** `Modifier.mochiPressDeform()` (scales to 0.96, leans up to 3 dp toward the finger, graphics layer only) + `Modifier.mochiPressGlow(rememberMochiGlowState(), shape)` (soft radial brightening). Both wait 90 ms inside scroll containers. Built-in controls already have them.
- **Content transitions (`ui.feice.mochi.effect.content`):**
  - `MochiBlurText` blur-replaces text.
  - `MochiBlurCrossfade(target) { }` swaps icons or content.
  - `MochiBlurVisibility(visible) { }` shows and hides.
  - `MochiCounterText(value: Long, format = …)` rolls digit wheels; it's ideal for percentages.
  - `MochiMorphIcon(vector)` morphs one icon into another.
  - `MochiDrawIcon(icon, drawn, size, initiallyDrawn)` draws strokes on; use it for the "all done" check.
  - `Modifier.mochiBounce(trigger, depth = 0.2f)` gives a one-shot squash, e.g. on chapter completion.
  - Rule: **one animation owner per height change.** `MochiListCard` already animates height, so pass `animateHeight = false` when an inner `MochiBlurVisibility` animates it.
- **Overscroll:** wrap the root in `ProvideMochiOverscroll { }` (iOS rubber band). Custom scrollers use `MochiScrollDefaults.flingBehavior()`.
- **Reduced motion:** turning off system animations disables overshoot and stretch. You can also override with `LocalMochiReduceMotion`.

Shared toolbar example **(from source, docs/guide/navigation.md)**:
```kotlin
@Composable
fun ListActions(onEdit: () -> Unit, onMore: () -> Unit, editIcon: @Composable () -> Unit, moreIcon: @Composable () -> Unit) {
    MochiBarGroup(navId = "app.primary") {
        MochiBarGroupItem(onClick = onEdit, navId = "app.primary", contentKey = "edit", content = editIcon)
        MochiBarGroupItem(onClick = onMore, navId = "app.secondary", contentKey = "more", content = moreIcon)
    }
}
@Composable
fun DetailActions(onDone: () -> Unit) {
    MochiBarButton("Done", onClick = onDone, navId = "app.primary")
}
```

Card morph example **(from source, docs/guide/navigation.md)**:
```kotlin
MochiListCard(
    modifier = Modifier.mochiNavSource(key = "entry", cornerRadius = MochiListDefaults.SectionCorner, color = MochiDefaults.groupedContainer()),
) {
    MochiListRow("Open detail", chevron = true, onClick = { nav.push("detail", from = "entry") })
}
```

## A.8 Haptics and sound [main only, `ui.feice.mochi.haptic` / `.sound`]

- Configure once at the root: `MochiTheme(hapticSpec = MochiHapticSpec.Default, soundSpec = MochiSoundSpec.Default)`. Haptic presets are `Default`, `Rich`, `Mechanical`, `Gentle`, `Off`. Sound presets are `Default`, `Gentle`, `Preview`, `Off`. Declare `VIBRATE`.
- In callbacks: `val feedback = MochiTheme.feedback` (or `MochiTheme.haptic` for vibration only).
  - `feedback.perform(MochiSoundCue.X)`, `feedback.toggle(checked)`, `feedback.tick()`, `feedback.threshold(activated)`, `feedback.boundary()`.
  - `haptic.success()`, `haptic.confirm()`, `haptic.dragPickup()`, `haptic.dragDrop()`.
- Cues and what they're for: `Selection` (segmented control, tabs), `ToggleOn`/`ToggleOff` (checkbox), `ThresholdActivate` (swipe armed), `Pickup`/`Settle` (reorder pick-up and drop; also "send" / primary confirm), `Success` (completion), `Destructive`, `Error`.
- Built-in controls already fire the right cues (checkbox, switch, segmented control, swipe threshold, reorder), so **don't add duplicate haptics on top of them.**
- Hardware routing covers Xiaomi HyperOS, RichTap / IEEE 2861.3 `HapticPlayer` (the compatibility guide names **OPPO/OnePlus O-Haptics**, which is relevant to Tariq's OPPO K13), Android 16 envelopes, API 30+ `Composition` primitives, and a View fallback.
- In 0.3.0 the legacy `MochiHaptics` object exists, but the `MochiFeedback` / sound system does not.

## A.9 Icons (mochi-icons)

- Main: `MochiLucideIcon(name: String, modifier, style = MochiIconStyle.Outline|Filled|Sharp, tint = LocalContentColor, size = 22.dp, optical = true, contentDescription = null)` and `rememberMochiLucideIcon(name)` (returns `ImageVector?`, for `MochiMorphIcon`). Preload with `MochiLucide.preload(context)` on a background coroutine at startup. The ~446 KB path table is parsed lazily into a 1024-entry LRU.
- 0.3.0: `MochiIonicon(name, …)` / `rememberMochiIonicon`.
- Lucide names I checked in `lucide-index.txt`: `check`, `circle-check`, `circle`, `list-todo`, `list-checks`, `book-open`, `atom`, `flask-conical`, `leaf`, `dna`, `bug`, `microscope`, `notebook-pen`, `file-text`, `repeat`, `rotate-ccw`, `clipboard-check`, `target`, `plus`, `calendar-days`, `house`, `layout-grid`, `settings`, `undo-2`, `grip-vertical`, `chart-pie`, `sun`, `moon`, `flame`, `trophy`, `brain`, `heart-pulse`.
- Anti-patterns from the docs: no Material Icons, no hand-drawn paths, no emoji or `✓ ✕ ›` characters, and no mixing Outline, Filled and Sharp on one screen.

## A.10 Known issues and gotchas

1. **Pre-1.0.** Minor releases break APIs; see `CHANGELOG.md` under "Breaking". Pin an exact version or commit. Liquid glass is Beta.
2. **The docs on main describe unreleased APIs** (see §0). JitPack coordinates use the group `com.github.feice11.mochi-compose`, not `io.github.feice11`.
3. **Unreleased breaking change on main:** `MochiListRow.leadingStyle` now defaults to `Symbol` (it was `Tile`). Pass `leadingStyle = MochiListLeadingStyle.Tile` for coloured tiles. The HDR package has been removed.
4. Call `mochiEnableEdgeToEdge()` **before** `super.onCreate`, in place of `enableEdgeToEdge()`. Scaffolds already consume the status, navigation and IME insets, so never add them twice.
5. Never `Column + verticalScroll` for long pages, and never nest vertical scrollers inside title scaffolds. Use `mochiContainedScroll()` on nested scrollables.
6. Don't wrap each lazy row in its own `MochiListCard`. Don't emit `MochiListSectionHeader` as a standalone lazy item (it causes a 38 dp gap).
7. `MochiTabScaffold(swipeBetweenTabs = true)` is the default. With swipe-to-complete rows, I'd set it to **false** to avoid gesture competition (my judgment, not tested). Leading swipe actions also win over edge back within 24 dp only when no leading actions exist. That doesn't matter on root tabs.
8. `MochiTheme` owns `window.attributes.preferredDisplayModeId` per window. It captures the initial value when the theme first mounts, and `MochiGraphics.Extra` picks the highest refresh rate but also scales blur by 1.5×. To get 120 Hz without that, set the display mode yourself **before `setContent`** (see E.3), and Mochi keeps it as the "original".
9. Keep `androidResources.noCompress += "wav"` (the sound assets). The example uses `isShrinkResources = false`.
10. The library is built against Compose BOM 2025.04.01 and reads foundation's `ScrollableContainerNode.TraverseKey` by name. A much newer Compose BOM could change that internal, so press-delay-in-lists would degrade. Start on Mochi's BOM and only bump after testing press feedback inside lists.
11. Toast has no action slot, so undo goes through `onClick`. Sheet detents are only Medium and Large. `mochiSharedElement` is deprecated and does nothing; use `mochiNavSource`.
12. Open GitHub issues: #8 "Keep the glass switch thumb visible during rapid presses" (glass only, so it doesn't affect us), #3 (English demo request), #7 (no detail).
13. The docs ask for an explicit "main job / focal point / what it leaves out" note per screen before coding, and the copy rules are strict: no "·"-glued facts, no slogans, no emoji, no gradients. These match Tariq's taste well.

---

# B. Open-source references and the NCERT syllabus

## B.1 NEET/JEE syllabus trackers on GitHub (searched 13 Dec 2026)

The ecosystem is tiny and low quality: almost everything has 0–4 stars. Nothing is worth copying wholesale.
- `coder-heaven/Study-Sprint` (Kotlin/Compose, 1★): an MHT-CET/JEE/NEET companion with a syllabus tracker. It's big and AI-heavy.
- `SvalTech/syllabustracker` (JEE, HTML, 4★), `SvalTech/neet` (HTML), `WorriorStudent/neet-prep-tracker` (HTML), `rishabh1502verma-techmedicus/medicusminds-neet` (HTML): web trackers built on the same idea (chapter × stage ticks).
- `Xcluice/SyllabusTracker` (Kotlin/Compose, JKBOSE Class 9), `rubulakhter/upsc-syllabus-tracker` (Kotlin, spaced repetition), `carsonlin612/EduTrack` (Compose + Room, local-first).

Takeaway: our design (fixed chapter table + per-stage tick rows + derived %) is the standard shape. The opportunity is in UX polish, not features.

## B.2 To-do and widget references

- **Official Glance sample (the best reference):** `android/user-interface-samples` → `AppWidget/app/src/main/java/com/example/android/appwidget/glance/list/ListGlanceWidget.kt`, an interactive checkbox list. Key code **(from source; it uses the older `Content()` style, so pair it with today's `provideGlance` API from §D)**:
```kotlin
@Composable
private fun CheckBoxItem(id: Int) {
    val prefs = currentState<Preferences>()
    val checked = prefs[booleanPreferencesKey(id.toString())] ?: false
    CheckBox(
        text = LocalContext.current.getString(id),
        checked = checked,
        onCheckedChange = actionRunCallback<CheckboxClickAction>(
            actionParametersOf(toggledStringIdKey to id.toString())
        ),
        modifier = GlanceModifier.padding(12.dp),
        style = TextStyle(color = GlanceTheme.colors.textColorPrimary),
    )
}
class CheckboxClickAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val toggledStringId = requireNotNull(parameters[toggledStringIdKey])
        // The checked state is added implicitly to the parameters under ToggleableStateKey
        val checked = requireNotNull(parameters[ToggleableStateKey])
        updateAppWidgetState(context, glanceId) { state -> state[booleanPreferencesKey(toggledStringId)] = checked }
        ListGlanceWidget().update(context, glanceId)
    }
}
```
- Small Compose + Room + Glance to-do apps exist for pattern-checking, but none are high quality: `rjwarrier/yata` (17★, M3 Expressive task manager), `Shinarin/looptodolist` (Compose + Room + Hilt + Glance), `kkedia803/pocket-todo` (offline to-do with widget and auto-rollover), `DarcShelly/Chitch` (Room + Glance). Treat them as idea sources, not code to lift.
- Swipe-to-complete, undo and reorder are covered **natively by Mochi** (`MochiSwipeRow` leading/trailing + `removesRow`, toast `onClick` undo, `mochiReorderable`), so we don't need third-party patterns for these.

Patterns to keep, from all of these:
- The widget is passive: **Room is the single source of truth**, and every write calls `Widget.updateAll(context)`.
- Completed tasks keep their row for a beat before moving away.
- Tasks have an `orderKey: Double` for drag reordering (insert between neighbours without renumbering).
- Day rollover: unfinished tasks from past days surface in a "From earlier" group on Today, instead of being silently moved.

## B.3 NCERT chapters (rationalised editions, "Reprint 2026-27")

Verified from the official contents pages (`ncert.nic.in/textbook/pdf/<book>ps.pdf`): keph1/2, leph1/2, kech1/2, lech1/2, kebo1, lebo1.

### Physics, Class XI (14)
1 Units and Measurements · 2 Motion in a Straight Line · 3 Motion in a Plane · 4 Laws of Motion · 5 Work, Energy and Power · 6 System of Particles and Rotational Motion · 7 Gravitation · 8 Mechanical Properties of Solids · 9 Mechanical Properties of Fluids · 10 Thermal Properties of Matter · 11 Thermodynamics · 12 Kinetic Theory · 13 Oscillations · 14 Waves

### Physics, Class XII (14)
1 Electric Charges and Fields · 2 Electrostatic Potential and Capacitance · 3 Current Electricity · 4 Moving Charges and Magnetism · 5 Magnetism and Matter · 6 Electromagnetic Induction · 7 Alternating Current · 8 Electromagnetic Waves · 9 Ray Optics and Optical Instruments · 10 Wave Optics · 11 Dual Nature of Radiation and Matter · 12 Atoms · 13 Nuclei · 14 Semiconductor Electronics: Materials, Devices and Simple Circuits

### Chemistry, Class XI (9)
1 Some Basic Concepts of Chemistry · 2 Structure of Atom · 3 Classification of Elements and Periodicity in Properties · 4 Chemical Bonding and Molecular Structure · 5 Thermodynamics · 6 Equilibrium · 7 Redox Reactions · 8 Organic Chemistry: Some Basic Principles and Techniques · 9 Hydrocarbons

### Chemistry, Class XII (10)
1 Solutions · 2 Electrochemistry · 3 Chemical Kinetics · 4 The d- and f-Block Elements · 5 Coordination Compounds · 6 Haloalkanes and Haloarenes · 7 Alcohols, Phenols and Ethers · 8 Aldehydes, Ketones and Carboxylic Acids · 9 Amines · 10 Biomolecules

### Biology, Class XI (19), with the Botany/Zoology split
| # | Chapter | Section |
|---|---|---|
| 1 | The Living World | Botany |
| 2 | Biological Classification | Botany |
| 3 | Plant Kingdom | Botany |
| 4 | Animal Kingdom | Zoology |
| 5 | Morphology of Flowering Plants | Botany |
| 6 | Anatomy of Flowering Plants | Botany |
| 7 | Structural Organisation in Animals | Zoology |
| 8 | Cell: The Unit of Life | Botany |
| 9 | Biomolecules | Zoology |
| 10 | Cell Cycle and Cell Division | Botany |
| 11 | Photosynthesis in Higher Plants | Botany |
| 12 | Respiration in Plants | Botany |
| 13 | Plant Growth and Development | Botany |
| 14 | Breathing and Exchange of Gases | Zoology |
| 15 | Body Fluids and Circulation | Zoology |
| 16 | Excretory Products and their Elimination | Zoology |
| 17 | Locomotion and Movement | Zoology |
| 18 | Neural Control and Coordination | Zoology |
| 19 | Chemical Coordination and Integration | Zoology |

### Biology, Class XII (13)
| # | Chapter | Section |
|---|---|---|
| 1 | Sexual Reproduction in Flowering Plants | Botany |
| 2 | Human Reproduction | Zoology |
| 3 | Reproductive Health | Zoology |
| 4 | Principles of Inheritance and Variation | Botany |
| 5 | Molecular Basis of Inheritance | Botany |
| 6 | Evolution | Zoology |
| 7 | Human Health and Disease | Zoology |
| 8 | Microbes in Human Welfare | Botany |
| 9 | Biotechnology: Principles and Processes | Zoology |
| 10 | Biotechnology and its Applications | Zoology |
| 11 | Organisms and Populations | Botany |
| 12 | Ecosystem | Botany |
| 13 | Biodiversity and Conservation | Botany |

**Totals:** Botany 17 (10 + 7), Zoology 15 (9 + 6). This matches the common coaching convention: neetlogic.in lists Botany 17 = 10 + 7 and Zoology 15 = 9 + 6, and PW's list puts Cell, Cell Cycle, Microbes, Organisms and Ecosystem under Botany.
**Caveat:** the split is a **coaching convention, not official**. NTA's syllabus is unit-based. Biomolecules, Biological Classification and the Biotech chapters move between sections depending on the coaching material. Make the section a column in the seed data so one chapter can be reassigned in settings later without a schema change.
Dropped by rationalisation, so don't include them: Transport in Plants, Mineral Nutrition, Digestion and Absorption (XI); Reproduction in Organisms, Strategies for Enhancement in Food Production, Environmental Issues (XII); The Solid State, p-Block, Surface Chemistry, Polymers and others in Chemistry. This is per NCERT's rationalised-content booklets.

---

# C. UX research and screen-by-screen design

## C.1 What makes the best to-do apps feel great

- **Things 3** (culturedcode.com support):
  - The *Magic Plus* button: tap to add, or drag to insert exactly where you drop it.
  - Swipe right to set **When**; swipe left to select. Long-press to drag and reorder.
  - Pull down in any list for Quick Find. Natural-language dates live in the date picker.
  - Completed to-dos go to the Logbook, either straight away or the next day, depending on settings.
  - The lesson: one obvious entry point, direct manipulation, and calm, deliberate motion. No dashboards.
- **Todoist** (help centre): Quick Add parses natural language inline (`tomorrow at 4 PM`, `p1`, `#Project`, `%label`, `!reminder`). The Dynamic Add button can be dragged into place. On Android it pushes the home-screen widget as the fastest capture. The lesson: capture in one line, with metadata optional and inferred.
- **Apple Reminders** (general product knowledge, not sourced):
  - Tap the empty space under the last item to start a new row inline. Return creates the next row, so you can capture many items in a row.
  - The check circle fills and the item lingers briefly before leaving, so a mis-tap is easy to undo.
  - Smart-list tiles with counts sit on the root.
- **TickTick** (general product knowledge, not sourced): configurable swipe actions (complete, date, delete), an undo bar after completion, and a satisfying check sound and haptic.

Common threads to adopt:
1. Adding a task takes **one tap plus typing**: the keyboard opens immediately, and Return saves and starts the next row.
2. Completion is **direct and forgiving**: tap the circle, get a haptic, the check stroke draws, the row waits ~1 s and then collapses into "Done", and undo is always available.
3. **Gestures mirror the visible controls**, never replace them.
4. **Progress shows quietly**: a ring or number that rolls up, with no confetti.
5. **Empty states** are calm, factual and offer one action.
6. **Celebrate only real milestones** (a chapter or subject finished, all of today's tasks done) with one haptic, one stroke draw and one toast.

## C.2 Navigation structure (proposed)

```
MochiNavHost(root = "root")
├── "root" → MochiTabScaffold (2 tabs, icon + selected label)
│     ├── Today      (list-checks)   → TodayScreen
│     └── Syllabus   (book-open)     → SyllabusScreen
├── "subject/{PHY|CHE|BOT|ZOO}"     → SubjectScreen     (opened by card morph from the subject card)
├── "chapter/{chapterId}"            → ChapterScreen     (push from a SubjectScreen row)
└── "settings"                       → SettingsScreen    (push from a gear icon in the Syllabus bar)
```
- Two tabs only. A separate "Progress" tab would duplicate the Syllabus header.
- Routes are plain strings parsed in `when`, the way Mochi's demo does it.
- `swipeBetweenTabs = false` (see A.10 #7). `collapseOnScroll = false` keeps the bar steady and calm.

## C.3 Today screen

- **Main job:** see and finish today's tasks. **Focal point:** the task list. **Left out:** stats, streaks, quotes, priorities.
- Layout: `MochiToolbarScaffold` holding a `MochiLazyLargeTitleScaffold(title = "Today", subtitle = "Sunday, 13 December")`.
  1. A "From earlier" section, shown only if there are overdue unfinished tasks. It's one tap to move them to today ("Move to today").
  2. The Today list, as `mochiListSection("today") { rows(tasks, key = { it.id }) { … } }`. Each row is a `MochiSwipeRow` around a custom row: a leading `MochiCheckbox`, the title in `body` style, and an optional subject tag in `footnote` (subject colour + short name), placed in the trailing `value`.
  3. A collapsed "Done" disclosure (`MochiListDisclosure("Done", value = "4")`) holding today's completed tasks, so they can be un-ticked.
- Header readout: the subtitle shows "3 of 7 done", via a `MochiBlurText` change. No ring here, because the list is the focus.
- Empty state: `MochiEmptyState(title = "Nothing planned for today", icon = { MochiLucideIcon("list-todo", size = 48.dp) }, action = { MochiButton(style = Tonal) { Text("Add task") } })`.
- All done, which happens once per day: the list becomes a small stage with `MochiDrawIcon(check, drawn = true, size = 56.dp)` + "All 7 done" + `haptic.success()`. Nothing else celebrates.
- Gestures:
  - Tap the circle to complete.
  - **Swipe right to complete**: a leading `MochiSwipeAction("Done", primary)`, full swipe.
  - **Swipe left to delete**: a trailing action with `removesRow = true`, followed by the toast "Task deleted. Tap to undo".
  - Long-press and drag to reorder (`mochiReorderable`).
  - Tap the title to edit it in place (`MochiInlineTextField`).
  - Tap the tag to change its date or subject in a Medium sheet.

### Quick-add flow (the most important interaction)
1. Tap the `MochiFloatingActionButton` (bottom-right, `plus`). On 0.3.0, use a bar `MochiBarIconButton("plus")` instead.
2. A blank row is inserted at the bottom of Today with the keyboard up and the cursor in it, like Reminders. The FAB fades out.
3. `MochiKeyboardToolbar` floats above the keyboard. Its `content` holds 4 subject chips (Physics / Chemistry / Botany / Zoology, single-select, optional) and a date chip ("Today", tap to cycle Today → Tomorrow → pick). `onDone` closes it.
4. **Return saves** and opens the next blank row straight away, for rapid entry. An empty row plus Return, or tapping outside, closes quick-add. Saving fires `feedback.perform(MochiSoundCue.Settle)` and the row settles with `animateItem`.
5. Optional, later: light natural-language parsing ("tomorrow", "phy", "#che") in the style of Todoist. Not in v1.

The Medium sheet is deliberately **not** used for quick-add: it covers half the screen and has no fit-content detent. The inline row keeps context.

## C.4 Syllabus screen (root)

- **Main job:** see where you stand. **Focal point:** the overall percentage. **Left out:** charts and per-stage breakdowns at this level.
- `MochiLazyLargeTitleScaffold(title = "Syllabus", actions = { gear → push("settings") })`:
  1. An unboxed stage on the page canvas: `MochiCounterText(overallPct, style = displaySmall, format = { "$it%" })`, then `MochiProgressBar(overall)`, then a `footnote` line "312 of 474 steps".
  2. One `MochiListSection` with 4 rows, one per subject (Physics, Chemistry, Botany, Zoology). Each row has a leading `MochiProgressRing(subjectPct, size = 28.dp, color = subjectColour)`, `value = "42%"` and a chevron. The card has `mochiNavSource("subject-$id", 26.dp, groupedContainer())`, so each tap **morphs the card into the subject page**.
     - Detail: put the nav source on a per-row wrapper rather than the whole card, so the morph comes from the tapped row. The docs show the source on the whole card. If per-row is fiddly, use a plain push instead.

## C.5 Subject screen: the 6-column grid on a phone

- **Main job:** tick stages quickly. **Focal point:** the chapter rows. **Left out:** per-chapter notes and dates (they live on the chapter page).
- `MochiLazyCompactTitleScaffold(title = "Physics")` (compact, because the body has section headings):
  1. `MochiSegmentedControl(items = ["Class 11", "Class 12"])`, full width. Selection is saved per subject.
  2. A **legend strip**: one small unboxed row aligned to the same 6 columns as the circles below, `footnote` size, with icon plus short label: `book-open` Read · `notebook-pen` Notes · `file-text` PYQs · `rotate-ccw` Rev 1 · `repeat` Rev 2 · `target` Mock. At large font scales, show icons only and give each a `contentDescription`. It sits as a sticky item above the list.
  3. `mochiListSection("phy-11")` with one item per chapter, laid out as two lines:
     - Line 1: `"4  Laws of Motion"` (number in `footnote` onSurfaceVariant, title in `body`) and a trailing `MochiCounterText` showing "67%" in `footnote`. Tapping line 1 pushes `chapter/{id}`.
     - Line 2: **6 `MochiCheckbox` circles in a `Row(horizontalArrangement = SpaceBetween)`**, each with a 44 dp hit box. 6 × 44 = 264 dp fits the ~328 dp content width at 360 dp. The column x-positions match the legend exactly.
  4. Ticking a circle: the checkbox animates and fires its haptic, and the % rolls. When the 6th tick lands, the chapter title gets `mochiBounce`, then `haptic.success()` and the toast "Laws of Motion complete".
- Why this layout: it's direct manipulation (as fast as a spreadsheet, with no navigation) and it scans like a grid, because the columns line up down the page. It also stays legible at large text, because the title gets its own full-width line.
- Alternative I considered: a 6-segment strip per row with ticking only on the chapter page. It's cleaner but slower for an obsessive ticker. If Tariq finds the circles busy, keep this as a fallback toggle.
- Optional power move: swipe right on a chapter row to tick the next unticked stage (leading full-swipe action labelled with that stage's name). It mirrors swipe-to-complete on Today.

## C.6 Chapter screen (push)

- **Main job:** see one chapter's stages with their dates. **Focal point:** a big progress ring.
- `MochiLazyLargeTitleScaffold(title = "Laws of Motion", subtitle = "Physics · Class 11 · Chapter 4", navigationIcon = { MochiBackButton() })`. The "·" here is allowed, because these are parallel metadata of one item.
  1. An unboxed stage: `MochiProgressRing(pct, size = 96.dp, strokeWidth = 8.dp) { MochiCounterText(pct) }`.
  2. One `MochiListSection` with 6 rows: `MochiListRow(title = "NCERT read", value = "12 Dec" or null, trailing = { MochiCheckbox(done, null) }, onClick = toggle)`. The whole row is the tap target. The date stamps itself on tick.
  3. A `MochiListSection(header = "Tasks")` showing tasks linked to this chapter, plus a "Add task for this chapter" `MochiListButton`. This is the only link between the two features.

## C.7 Settings (push, compact title)

Sections: Appearance (System / Light / Dark segmented control), Feedback (Haptics switch, Sounds switch), Syllabus (Reset progress, a destructive `MochiListButton` behind a `MochiDialog`), Data (Export / Import JSON backup to a file, offline). Keep it to that.

## C.8 Transitions and haptics map

| Moment | Transition | Haptic / sound |
|---|---|---|
| Tab switch | MochiTabScaffold depth switch | built in (`Selection`) |
| Subject card → Subject page | `mochiNavSource` card morph (open 350/375 ms smooth, close 350 ms with 0.1 bounce) | none |
| Chapter row → Chapter page | horizontal push (`MochiMotionTokens.Page`); back via edge or full-screen swipe | none |
| Class 11/12 switch | segmented thumb; list content `MochiBlurCrossfade` | built in |
| Tick a task or stage | MochiCheckbox fill + stroke draw; % `MochiCounterText` roll | built in (`ToggleOn`/`ToggleOff`) |
| Task completed → leaves the list | wait 900 ms, then `animateItem` collapse into "Done" | none (the checkbox already fired) |
| Swipe complete/delete | MochiSwipeRow capsule growth; `removesRow` slide + height collapse | built in (`ThresholdActivate`) |
| Quick-add save | new row settles (`animateItem`) | `feedback.perform(Settle)` |
| Reorder | lift 1.03×, shadow | built in (`Pickup`/`Settle`, ticks) |
| Chapter 6/6, subject 100%, all of today done | `mochiBounce` / `MochiDrawIcon` + toast | `haptic.success()`, once |
| Delete undo | toast `onClick` | toast arrival `Subtle` |

Motion rules: Mochi defaults everywhere, with no custom springs in v1. No entrance animations on open, no counters rolling up from zero on first show, no idle loops. Respect reduced motion (automatic).

---

# D. Jetpack Glance widget (current best practice)

- **Versions (Google Maven, 13 Dec 2026):** `androidx.glance:glance-appwidget:1.2.0` (stable since 26 Aug 2026; minSdk 23; depends on compose runtime 1.7.8, so it's compatible with Mochi's Compose 1.8). 1.3.0-alpha02 exists, but it requires AGP 9.2+ and compileSdk 37, so avoid it. Since 1.1: generated previews (`GlanceAppWidget.providePreview` + `GlanceAppWidgetManager.setWidgetPreview`) and lambda actions are stable.
- **State model** (developer.android.com/develop/ui/compose/glance/glance-app-widget): the widget should be "stateless and passive". The app owns the data (Room). Push updates with `MyAppWidget().update(context, glanceId)` or `.updateAll(context)`, which are suspend functions, so call them off the main thread. Periodic updates go through `updatePeriodMillis` (≥ 30 min) or WorkManager. Avoid updating every minute.
- **Interaction** (…/glance/user-interaction): `actionRunCallback<T : ActionCallback>(actionParametersOf(key to value))`. The checked state of a toggleable arrives as `parameters[ToggleableStateKey]`. Lambdas run in a WorkManager-backed service, and you can't start activities from them (trampoline rule), so use `actionStartActivity` for that. Move long work into a Worker.
- **Interactive checkbox:** `androidx.glance.appwidget.CheckBox(checked, onCheckedChange: Action?, modifier, text, style, colors = CheckboxDefaults.colors(), maxLines)`. Glance (not RemoteViews compat) renders real compound buttons on API 31+, with a fallback below that.
- **Theming:** `GlanceTheme { }` uses Monet `DynamicThemeColorProviders` on API 31+, which matches the app's Monet. Use `GlanceTheme.colors.widgetBackground`, `onSurface` and `primary`, plus `appWidgetBackground()` and `cornerRadius(android.R.dimen.system_app_widget_background_radius)`. No gradients.

Proposed Today widget **(proposed, against the Glance 1.2 API)**:
```kotlin
class TodayWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(DpSize(120.dp, 120.dp), DpSize(250.dp, 120.dp), DpSize(250.dp, 260.dp)))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = AppGraph.tasks(context)                  // Room-backed repository (singleton)
        val initial = repo.todayOnce()                      // read before composition: no loading flash
        provideContent {
            val tasks by repo.todayFlow().collectAsState(initial)  // live while the session is active
            GlanceTheme { TodayWidgetContent(tasks) }
        }
    }
}

@Composable
private fun TodayWidgetContent(tasks: List<TaskUi>) {
    val open = tasks.filter { !it.done }
    Column(GlanceModifier.fillMaxSize().appWidgetBackground()
        .background(GlanceTheme.colors.widgetBackground)
        .cornerRadius(android.R.dimen.system_app_widget_background_radius)
        .padding(12.dp)) {
        Row(GlanceModifier.fillMaxWidth().clickable(actionStartActivity<MainActivity>()), verticalAlignment = Alignment.CenterVertically) {
            Text("Today", style = TextStyle(fontWeight = FontWeight.Bold, fontSize = 17.sp, color = GlanceTheme.colors.onSurface))
            Spacer(GlanceModifier.defaultWeight())
            Text("${tasks.count { it.done }}/${tasks.size}", style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant))
            Image(ImageProvider(R.drawable.ic_plus), contentDescription = "Add task",
                modifier = GlanceModifier.size(32.dp).clickable(actionStartActivity<MainActivity>(actionParametersOf(QuickAddKey to true))))
        }
        LazyColumn {
            items(open, itemId = { it.id }) { t ->
                CheckBox(checked = false, text = t.title, maxLines = 1,
                    onCheckedChange = actionRunCallback<ToggleTaskAction>(actionParametersOf(TaskIdKey to t.id)),
                    style = TextStyle(color = GlanceTheme.colors.onSurface))
            }
        }
    }
}

val TaskIdKey = ActionParameters.Key<Long>("taskId")
val QuickAddKey = ActionParameters.Key<Boolean>("quickAdd")

class ToggleTaskAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[TaskIdKey] ?: return
        val checked = parameters[ToggleableStateKey] ?: true
        AppGraph.tasks(context).setDone(id, checked)   // Room write; the repository also calls updateAll()
        TodayWidget().update(context, glanceId)
    }
}

class TodayWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = TodayWidget() }
```
- **App → widget sync:** inside the repository, after every task write, run `scope.launch { TodayWidget().updateAll(appContext) }`, debounced by ~300 ms with a `MutableSharedFlow` + `debounce`.
- **Midnight rollover:** a OneTimeWorkRequest scheduled for the next local midnight in the device timezone. It calls `updateAll` and re-enqueues itself, using `ExistingWorkPolicy.REPLACE` with a unique name. Also refresh on `ACTION_DATE_CHANGED`, `ACTION_TIME_CHANGED` and `ACTION_TIMEZONE_CHANGED` broadcasts.
- **Deep link:** `MainActivity` reads the `quickAdd` extra and opens the Today tab with the quick-add row focused.
- **Manifest:** a `<receiver android:name=".widget.TodayWidgetReceiver" android:exported="true">` with the `APPWIDGET_UPDATE` action, and `@xml/today_widget_info` (`updatePeriodMillis="0"`, `minWidth`/`minHeight`, `targetCellWidth="3"`, `targetCellHeight="2"`, `resizeMode="horizontal|vertical"`, `widgetCategory="home_screen"`, `previewLayout`, `description`).
- **Optional second widget:** "Syllabus %", a 2×2 with the overall % and 4 subject bars. It's read-only, refreshed on tick writes.

---

# E. Compose performance for smooth 120 Hz

## E.1 Code practices (developer.android.com/develop/ui/compose/performance/bestpractices)
- Do expensive work outside composition: in ViewModels or repositories, or in `remember(keys) { … }`.
- **Lazy lists:** give every item a stable `key` (IDs, never indexes) and set `contentType` for mixed lists: header, legend, chapter row, task row, empty state. Use `itemsIndexed`, never `indexOf`. Read `CompositionLocal`s and collect flows once above the list. Use `Column` for small bounded lists, like the 6 stage rows.
- Use `derivedStateOf` (or `computedStateOf` on Compose runtime 1.13+) for values derived from scroll.
- **Defer reads:** pass lambdas (`{ scroll.value }`) and use lambda modifiers (`Modifier.offset { }`, `drawBehind { }`, `graphicsLayer { }`) for fast-changing state.
- **Never write state after reading it in composition** (backwards writes).
- **Stability:** strong skipping is on by default with Kotlin 2.x. Make UI models `@Immutable` data classes with `ImmutableList` (Mochi already requires `persistentListOf` for collection parameters). Copy Mochi's `compose-stability.conf`.
- Collect with `collectAsStateWithLifecycle()`. Keep the subject-page UI state flat, e.g. `List<ChapterRowUi(id, number, title, mask: Int, pct: Int)>`, so each tick recomposes one row only.
- Mochi-specific:
  - Use lazy title scaffolds.
  - Use `rememberMochiNavSettled()` to defer any heavy first load. Not needed here, because the data is small.
  - Don't write `positionInRoot()` into state during transitions; the docs explain it invalidates the offscreen caches.
  - Keep glass off, which removes the per-frame AGSL backdrop work.

## E.2 Build-level
- **R8:** `isMinifyEnabled = true` with `proguard-android-optimize.txt`. Full mode is the default in AGP 8. Mochi's consumer rules come along automatically.
- **Test performance on release builds only.** Debug Compose is much slower.
- **Baseline profiles:** add a `:baselineprofile` module (`com.android.test` + `androidx.baselineprofile` plugin 1.5.0) and apply `androidx.baselineprofile` to `:app` with `baselineProfile(project(":baselineprofile"))`. Add `androidx.profileinstaller:profileinstaller:1.4.1`. The generator journey: cold start, then scroll Today, switch to Syllabus, open Physics (morph), tick a few circles, open a chapter, go back. Mochi's own example ships a 1,230-line `baseline-prof.txt`, which shows the library benefits from this.
- Optional `macrobenchmark` with `FrameTimingMetric` on the subject-page scroll and the morph, to check frames stay under 8.3 ms at 120 Hz.

## E.3 Ask for 120 Hz explicitly (OPPO/ColorOS can default apps to 60 Hz) **(proposed)**
```kotlin
// MainActivity.onCreate, after super.onCreate and BEFORE setContent, so MochiTheme records this as the window's original mode
if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
    val display = display ?: windowManager.defaultDisplay
    val current = display.mode
    display.supportedModes
        .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
        .maxByOrNull { it.refreshRate }
        ?.let { best -> window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId } }
}
```
This is the same logic as `MochiGraphics.Extra` (see `MochiGraphics.kt`), but without Extra's 1.5× blur. Still verify on the K13 with Developer options → "Show refresh rate".

---

# Build blueprint

## Versions (pinned)
| Piece | Version | Why |
|---|---|---|
| AGP | 8.13.2 | Same as Mochi. AGP 9.5.3 is the latest stable, but Glance 1.3 alphas need 9.2+; stay on 8.13 to match the library |
| Kotlin / Compose compiler plugin | 2.3.0 | Required by Mochi |
| KSP | 2.3.15 (latest; KSP 2.3+ is decoupled from Kotlin versions) | Room codegen |
| compileSdk / targetSdk / minSdk | 36 / 35 / 26 | minSdk 26 lets us use `java.time` freely; Mochi allows 23 |
| Compose BOM | 2025.04.01 (Mochi's) | Avoids drift in Mochi's foundation internals. Bump only after testing |
| Mochi | JitPack `b22d6a5` (→ `io.github.feice11:*:0.4.0` when published) | Lucide icons, FAB, feedback API, perf fixes |
| Glance | 1.2.0 | Stable |
| Room | 2.8.5 (Room 3.0.3, package `androidx.room3`, also exists; stick with 2.8 for maturity) | |
| Lifecycle | 2.8.7 (Mochi's) · Activity Compose 1.10.1 · Core KTX 1.15.0 | Matched to Mochi |
| WorkManager | 2.12.0 | Midnight rollover |
| DataStore Preferences | 1.3.0 | Settings |
| kotlinx-collections-immutable | 0.5.2 | Mochi collections |
| profileinstaller / baselineprofile plugin | 1.4.1 / 1.5.0 | Startup and jank |

## Dependencies block (proposed `app/build.gradle.kts`)
```kotlin
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
    id("androidx.baselineprofile")
}
android {
    namespace = "com.epplicon.neet"
    compileSdk = 36
    defaultConfig { applicationId = "com.epplicon.neet"; minSdk = 26; targetSdk = 35; versionCode = 1; versionName = "1.0" }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    buildFeatures { compose = true }
    androidResources { noCompress += listOf("wav") }
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
composeCompiler { stabilityConfigurationFiles.add(rootProject.layout.projectDirectory.file("gradle/compose-stability.conf")) }
ksp { arg("room.schemaLocation", "$projectDir/schemas"); arg("room.generateKotlin", "true") }

val mochi = "b22d6a5"
dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.04.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("com.github.feice11.mochi-compose:mochi-compose:$mochi")
    implementation("com.github.feice11.mochi-compose:mochi-icons:$mochi")
    implementation("com.github.feice11.mochi-compose:mochi-ios:$mochi")
    implementation("org.jetbrains.kotlinx:kotlinx-collections-immutable:0.5.2")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")

    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")

    implementation("androidx.glance:glance-appwidget:1.2.0")
    implementation("androidx.work:work-runtime-ktx:2.12.0")
    implementation("androidx.datastore:datastore-preferences:1.3.0")

    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    baselineProfile(project(":baselineprofile"))
}
```
Run `./gradlew :app:dependencies` once to confirm nothing pulls in material3 or a newer Compose. If something forces a newer Compose, test press feedback inside lists.

## Package structure
```
com.epplicon.neet
├── MainActivity.kt              // edge-to-edge, 120 Hz request, icon preload, quick-add deep link
├── NeetApp.kt                   // theme root, MochiNavHost, tabs, toast host
├── AppGraph.kt                  // manual DI: db, repositories, widget updater (no Hilt)
├── data/
│   ├── db/NeetDatabase.kt  Entities.kt  TaskDao.kt  SyllabusDao.kt  Converters.kt
│   ├── seed/NcertSyllabus.kt    // the 79 chapters (B.3), stable ids
│   ├── TaskRepository.kt  SyllabusRepository.kt  SettingsRepository.kt (DataStore)
│   └── backup/BackupJson.kt     // export/import
├── ui/
│   ├── theme/AppTheme.kt  SubjectColors.kt
│   ├── today/TodayScreen.kt  TodayViewModel.kt  TaskRow.kt  QuickAddBar.kt
│   ├── syllabus/SyllabusScreen.kt  SubjectScreen.kt  ChapterRow.kt  StageLegend.kt  ChapterScreen.kt  SyllabusViewModel.kt
│   ├── settings/SettingsScreen.kt
│   └── common/Routes.kt  Feedback.kt
└── widget/TodayWidget.kt  TodayWidgetReceiver.kt  ToggleTaskAction.kt  MidnightWorker.kt
```

## Data model (Room, proposed)
```kotlin
enum class Subject { PHYSICS, CHEMISTRY, BOTANY, ZOOLOGY }
enum class Stage(val bit: Int, val label: String) { NCERT(0,"NCERT read"), NOTES(1,"Notes"), PYQ(2,"PYQs"), REV1(3,"Revision 1"), REV2(4,"Revision 2"), MOCK(5,"Mock test") }

@Entity(tableName = "chapter", indices = [Index("subject", "classLevel", "sortOrder")])
data class ChapterEntity(
    @PrimaryKey val id: String,      // stable: "phy11_04", "che12_10", "bio11_09"
    val subject: Subject,            // section; editable (BOT/ZOO reassignment)
    val classLevel: Int,             // 11 | 12
    val ncertNumber: Int,            // chapter number in the NCERT book
    val title: String,
    val sortOrder: Int,
)

@Entity(tableName = "stage_tick", primaryKeys = ["chapterId", "stage"],
    foreignKeys = [ForeignKey(ChapterEntity::class, ["id"], ["chapterId"], onDelete = ForeignKey.CASCADE)])
data class StageTickEntity(val chapterId: String, val stage: Stage, val doneAt: Long)   // a row exists = ticked

@Entity(tableName = "task", indices = [Index("dueEpochDay"), Index("completedAt")])
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val dueEpochDay: Long?,          // LocalDate.toEpochDay(); null = no date (show under Today? no: "Later" in v2)
    val completedAt: Long?,          // null = open
    val createdAt: Long,
    val orderKey: Double,            // fractional ordering for drag reorder
    val subject: Subject?,           // optional tag
    val chapterId: String?,          // optional link to a chapter
)
```
- **Progress queries:** `SELECT c.id, COUNT(t.stage) AS done FROM chapter c LEFT JOIN stage_tick t ON t.chapterId = c.id GROUP BY c.id`, exposed as a `Flow`. Derive subject and overall % in the repository: chapter = done/6, subject = Σdone/(n×6), overall = Σdone/474. Every step is weighted equally (a stated choice; weighting by NEET question share is a possible v2).
- **Today:** `WHERE (dueEpochDay = :today) OR (dueEpochDay < :today AND completedAt IS NULL) OR (completedAt >= :startOfToday)`, ordered by `orderKey`.
- **Seeding:** in `RoomDatabase.Callback.onCreate`, insert from `NcertSyllabus.kt`. Keep the ids stable forever, so future syllabus changes become migrations, not wipes. Export the schema JSON.

## Screens (summary)
1. Today (tab): large title, task list, From earlier, Done disclosure, FAB + inline quick-add with the keyboard bar.
2. Syllabus (tab): overall % stage and 4 subject rows that morph into the subject page.
3. Subject: segmented Class 11/12, stage legend, chapter rows with 6 inline circles.
4. Chapter: big ring, 6 stage rows with dates, linked tasks.
5. Settings: appearance, feedback, reset, backup.
6. Widget: Today list with interactive checkboxes, count and +.

## Root wiring (proposed)
```kotlin
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        mochiEnableEdgeToEdge()
        super.onCreate(savedInstanceState)
        requestHighestRefreshRate()                       // E.3, before setContent
        lifecycleScope.launch(Dispatchers.IO) { MochiLucide.preload(applicationContext) }
        val quickAdd = intent?.getBooleanExtra("quickAdd", false) == true
        setContent { NeetApp(startQuickAdd = quickAdd) }
    }
}

@Composable
fun NeetApp(startQuickAdd: Boolean) {
    val settings by AppGraph.settings.flow.collectAsStateWithLifecycle(Settings.Default)
    MochiIosTheme(
        isDark = settings.darkMode.resolve(isSystemInDarkTheme()),
        glass = false, blur = true,
        hapticSpec = if (settings.haptics) MochiHapticSpec.Default else MochiHapticSpec.Off,
    ) {
        MochiSoundScope(spec = if (settings.sounds) MochiSoundSpec.Default else MochiSoundSpec.Off) {
            val nav = rememberMochiNavigator("root")
            val tabs = rememberMochiTabScaffoldState()
            val toast = rememberMochiToastState()
            ProvideMochiOverscroll {
                MochiNavHost(nav, Modifier.fillMaxSize()) { route ->
                    when {
                        route == "root" -> MochiTabScaffold(
                            items = AppTabs, state = tabs, swipeBetweenTabs = false, collapseOnScroll = false,
                            behavior = MochiTabBarDefaults.iconOnlyBehavior(selectedLabelOnly = true),
                        ) { i -> if (i == 0) TodayScreen(toast, startQuickAdd) else SyllabusScreen(nav) }
                        route.startsWith("subject/") -> SubjectScreen(route.substringAfter('/'), nav, toast)
                        route.startsWith("chapter/") -> ChapterScreen(route.substringAfter('/'), toast)
                        route == "settings" -> SettingsScreen()
                    }
                }
                MochiToastHost(toast)
            }
        }
    }
}
```
`MochiIosTheme` has no `soundSpec` parameter, so sound is scoped with `MochiSoundScope`. Alternatively, use plain `MochiTheme(colors = iosColorScheme(dark), materials = iosMaterials(glass = false, blur = true), hapticSpec, soundSpec)`, as the integration guide's AppTheme example does. Check the exact `iosColorScheme` signature in `mochi-ios` before relying on it.

## Motion spec
- Use library defaults only:
  - push = `MochiMotionTokens.Page` (critically damped)
  - card morph = smooth 350/375 ms open, 350 ms with 0.1 bounce close
  - content swaps = `MochiSprings.snappy(300)` blur replace
  - counters = `MochiCounterText` digit wheels
  - progress = `MochiProgressBar`/`Ring` spring
  - list changes = `animateItem` through the lazy scaffolds
- App-specific timings:
  - completed task lingers **900 ms** before collapsing
  - quick-add focuses on the same frame as the row insert
  - widget update debounced **300 ms**
  - milestone toast **2200 ms** (default)
- Haptics: use the built-ins from the C.8 table. Add only `Settle` on quick-add save and `success()` on milestones. Sounds are off by default and switched on in Settings.
- Reduced motion: automatic. Never add entrance animations or idle loops.

## Open decisions for Tariq
1. JitPack main build (recommended) or stable 0.3.0?
2. iOS colours (`MochiIosTheme`, flat, recommended) or wallpaper Monet colours?
3. Inline 6-circle grid (recommended) or a calmer segment strip with ticking on the chapter page?
4. Biology split as listed (Botany 17 / Zoology 15), or his coaching's split?
