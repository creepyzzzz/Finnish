# COUI (ColorOS UI) research — NEET Tracker COUI build

Date: 13 Dec 2026. Goal: a NEET tracker that looks and moves like a real ColorOS 15/16 app on an OPPO K13
(CPH2729, Android 15, ColorOS 15, large font + large display size), clearly different from the Mochi (iOS) build.

## 1. What OPPO publishes officially

- **No public COUI SDK.** OPPO's real widget kit (`com.coui.appcompat.*`, the "COUI support" libraries used by
  Notes, Clock, Settings) ships only inside ColorOS. Maven Central has `com.oplus.*` groups, but they are
  service SDKs (ocs, instant, card, animation…), not the UI kit. Nothing usable for a third-party app.
  Sources: https://mvnrepository.com/artifact/com.oplus , https://github.com/OPPO-OpenPlatform
- **Design docs on open.oppomobile.com** are about themes (theme-store templates, ColorOS 15/16 theme adaptation)
  and a few system abilities (e.g. "View 无缝动画" seamless card-to-page transition SDK,
  https://open.oppomobile.com/documentation/page/info?id=13771). No public component spec (no token sheet).
- **Figma: "ColorOS 15 UI Kit"** by OPPO designers (https://www.figma.com/community/file/1430008996536373272) —
  visual reference only.
- **Design language:** ColorOS 13–15 "Aquamorphic Design" (water-inspired, warm blue theme colour, card-styled layout,
  rounder corners; https://www.oppo.com/en/newsroom/stories/introducing-aquamorphic-design-of-coloros13).
  ColorOS 15 "Parallel animation", 16 "Seamless animation", 17 "Living Flow" (Luminous effect = soft translucency
  and light, fluid motion, flexible feedback; https://www.oppo.com/en/newsroom/stories/oppo-color-os-17-smooth).
- **Font: OPPO Sans** (free incl. commercial, 4.0 released Nov 2024; https://www.coloros.com/article/A00000074).
  It is the system font on ColorOS, so an app that uses the default font family gets OPPO Sans on the phone for free.
  Decision: do not bundle the font (bigger APK, no gain on the K13; emulator shows Roboto).

## 2. Open-source Compose recreations (the candidates)

| Library | Licence | Basis | Distribution | Fit for us |
|---|---|---|---|---|
| **suqi8/coui** ("COUI", `io.github.suqi8.coui.kmp:*`) | Apache-2.0 | Fork of Miuix, re-themed and recalibrated against decompiled COUI 16/17 sources + on-device measurement | Maven Central, v2.1.0 (20 Nov 2026), v1.1.0 = ColorOS 16 calibration | **Picked.** Android minSdk 23, full kit (top bars, cards, lists, swipe rows, sheets, dialogs, nav bar, haptics with real OPLUS linear-motor constants, COUI page-transition nav runtime) |
| ItosEO/COUI-Kit (`io.github.itoseo:coui`) | MPL-2.0 | ColorOS 17 "凝光视效" visual effects | Maven Central 17.0.1 | Needs compileSdk 37.1 + AGP 9.1 and **min API 31**; heavier on glass effects; weak-copyleft licence. Not picked. |
| Markus-Q/ColorOS-17-Jetpack-Compose ("Iris") | (repo) | Hand-matched on OnePlus 15 | GitHub releases (alpha) | Alpha, not on Maven. Not picked. |
| Costben/coui17 | Apache-2.0 | Downstream fork of suqi8/coui | own coordinates | Same code as upstream; no reason to use a fork. |

**Why suqi8/coui 2.1.0:** free/Apache, on Maven Central (no JitPack), the most complete and most carefully calibrated
kit (colour, metrics, motion curves and press feedback "transcribed from the real system implementation"), ships its
own navigation runtime with the real COUI page switch and predictive back, and real ColorOS haptics. Version 2.1.0
(COUI 17) over 1.1.0 (COUI 16): 2.x re-checked every animation and touch handler against COUI code and fixed press
feedback timing; the base metrics (cards, rows, bars) are the same family as ColorOS 15/16. Where 17 differs visibly
(the floating pill tab bar, heavy material blur) the app deliberately uses the ColorOS 15/16 form: the classic bottom
`NavigationBar` and an opaque bar fallback where blur isn't needed.

Costs of the pick: needs Kotlin 2.4.10 and compileSdk 37 (AARs declare `minCompileSdk=37`). Installed
`platform-37.0_r02` by hand into the SDK as `platforms/android-37`; AGP 8.13.2 builds with
`android.suppressUnsupportedCompileSdk=37`. Compose comes in at 1.11 through the library.

## 3. COUI tokens (from the library's `theme/Colors.kt`, `TextStyles.kt`, component defaults)

- Theme/primary blue **#0080FF**; error #DB382C; success/green #00BD13; orange #FF7700; purple #A723FF;
  violet #5A47FF; cyan #1DBACC.
- **Page background: flat `backgroundWithCard` #F0F1F2 (light)**, cards white #FFFFFF; dark mode uses a near-black
  page with dark-grey cards. ColorOS system apps (Settings, Phone Manager, Clock, Notes) use exactly this:
  a flat grey page with white rounded cards, no gradients, no wallpaper. COUI 17 adds a faint "glow" under the top bar
  (TopAppBarGlow, from the page backdrop) — that is the only light effect.
  → Decision for the "premium background": flat COUI page colour + the COUI top-bar glow. Nothing animated.
- Labels: primary 90 % black, secondary 54 %, tertiary 26 %. Dividers 12 % black.
- Text scale (sp): display 36/32, headline 24 → 16, body 16/15/14/13/12, caption 10. Line-spacing multipliers per COUI.
- Card corner: `COUIRoundCorner.Normal.XL` (24 dp in COUI 17), cards inset 16 dp from the page edges and 16 dp apart.
  Smooth (squircle) corners on.
- Rows: COUI list rows inside `Card { CardListGroup { … } }` give head/middle/tail heights and dividers that start at
  the title.
- Top bar: collapsing large title (pinned small title when scrolled), settings-home variant 116 dp / 40 sp.
- Bottom navigation (ColorOS 15/16): flat bar with icon + label, divider on top; 17 uses a floating pill.

## 4. Motion and feedback (COUI)

- Page switch: entering page slides in full width from the right, covered page shifts 30 % left and dims;
  350 ms on CubicBezier(0.3, 0.1, 0.3, 1). Back gesture: page follows the finger 1:1, settles on critically damped
  springs (stiffness 400 commit / 450 cancel). (`coui-nav` `NavTransitions.COUIDefault`.)
- Press feedback: rows tint at touch-down; cards/buttons scale slightly and release with the press momentum.
- Lists: COUI over-scroll (rubber band) + `SpringOverScroller` fling, scroll-edge haptic.
- Haptics: OPLUS `performHapticFeedback` constants — 302 GRANULAR_SHORT (checkbox/switch/tab tap),
  308 (stepper/picker tick), 307 (list edge), 14 EDGE_SQUEEZE (sheet settles). The library maps these itself.
- Bottom sheet: COUI panel with drag handle, spring settle + EDGE_SQUEEZE haptic.

## 5. Real ColorOS 15 apps — patterns to copy

- **Notes / Clock / Phone Manager:** big collapsing title, content in white rounded cards on grey, a round blue FAB
  bottom-right for "new" (Notes, Clock alarms), swipe-left on a list row reveals actions (Delete in red), long-press
  enters a selection/edit mode.
- **Settings:** grouped cards, chevron rows for navigation, value text on the right, category titles above cards.
- **Phone Manager:** one big score/ring on top as the single focal point, then cards below.
- Dialogs: centred COUI dialog with capsule buttons; destructive action in red.

## 6. What this means for the app

- Today = Phone-Manager-style summary card on top (one ring, four subject bars), then tasks in COUI cards, blue FAB to
  add, swipe-left actions, snackbar with Undo.
- Syllabus = subject tabs (COUI segment/tab row), a grid card with pinned chapter names and synced horizontal scroll.
- Edit order / Edit columns = pushed COUI pages (real page switch) with drag handles.
- Light/dark follow the system through `ThemeController(ColorSchemeMode.System)`.
