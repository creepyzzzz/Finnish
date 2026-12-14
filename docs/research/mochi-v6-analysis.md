# NEET Mochi v0.6.0: Mochi analysis, settings coverage (14 Dec 2026)

Mochi source checked: github.com/feice11/mochi-compose, default branch `main` (the only branch), newest commit
`034002c` (13 Dec 2026, "docs: 更新赞助者"). Diff vs our pin `b22d6a5`: only README.md and README.zh-CN.md differ; every
source file is identical. App stays on JitPack `b22d6a5` (034002c is not built on JitPack and would bring no code).
Copy at work/mochi-compose-latest.

## Mochi vs ours

| Area | Ours before v0.6.0 | Mochi has | Decision |
|---|---|---|---|
| Top-bar progressive blur | BarBlur.kt (3-level RenderEffect stack) | MochiTopBarStyle.GradientBlur / mochiProgressiveBlur (AGSL pyramid, API 33+) | Keep ours (code unchanged since b22d6a5, see blur test) |
| Floating surfaces glass | none (solid) | MochiGlass Regular / Thick / Frosted, tint, adaptive; mochiGlassMaterials | ADOPTED as Settings > Style |
| List sections / cards | Mochi mochiListSection (fixed 26 dp corner) | ListCardImpl internals | ADOPTED via NeetListSection (settings corner) |
| Swipe actions | Mochi MochiSwipeRow | same + drawMochiMetaball | ADOPTED: fork with metaball goo (GooSwipeRow) |
| Strip edge fades | own colour-overlay edgeFades | mochiScrollFadeMask (true alpha mask) | ADOPTED, ours deleted |
| Haptics | Mochi feedback in places | MochiFeedback cues: Rise, Settle, LiquidPinchOff/Coalesce, etc. | ADOPTED more cues (sheet, goo) |
| Tab icon motion | Mochi select bounce only | mochiBounce; mochiSymbolEffect (Bounce/Wiggle/Rotate) | Ours on top (shared spring, draw phase) because Mochi's bar draws several copies of the icon; symbol effects would replay per copy. Suggest revisiting if MochiTabItem gains a symbol-effect hook |
| Add-task sheet | GooeyAddSheet (ours, by design) | MochiSheet, MochiBlurSheet | Keep ours |
| Progress bar | LiquidProgressBar + fish (ours, by design) | MochiWavyProgressBar | Keep ours |
| Menus, pickers | Mochi MochiIconDropdown, MochiListPickerRow | - | Already Mochi |
| Segmented, slider, stepper, switch | Mochi | - | Already Mochi |
| Toasts / undo | MochiToastHost (tap = undo) | MochiNotificationHost, MochiCapsuleHudHost | Suggest: capsule HUD for "Task deleted · Undo" |
| Dialogs | MochiConfirmationDialog | - | Already Mochi |
| Navigation / transitions | MochiNavHost, nav morph | - | Already Mochi |
| Overscroll | ProvideMochiOverscroll | - | Already Mochi |
| Text fields, keyboard bar | MochiTextField, MochiKeyboardToolbar | MochiTextToolbar / MochiEditMenu | Suggest: ProvideMochiTextToolbar for selection menu |
| Checks | RoundCheck (Reminders look) | MochiCheckbox | Keep ours (look) |
| Counters | MochiCounterText | MochiMotionTicker | Suggest MotionTicker for "12 / 168" |
| Long list scrolling | - | Modifier.mochiScrollIndicator (grabbable), mochiScrollTransition | Suggest scroll indicator on Syllabus (79 rows) |
| Empty / loading | own TodayEmpty | MochiEmptyState, MochiSkeleton | Suggest |
| Tips | - | MochiTip | Suggest one-time tips (swipe, press-and-slide menu) |
| Pull to refresh | - | MochiPullRefresh | Not useful (local data) |

## Settings coverage (verified = seen on the Limrun emulator in v0.6.0 rounds, code = traced in code only)

| Setting | Where it applies | Verified |
|---|---|---|
| Style (new) | tab pill + its +, top-bar buttons, ··· menu, list pickers, Edit columns sheet, dialogs, gooey sheet face | tab bar + picker menu: yes (light + dark); others: code |
| Glass adapts (new) | MochiGlass.adaptive on all of the above | code |
| Theme | everything (AppTheme) | yes (dark) |
| Accent | buttons, ticks (non-subject), tab selection, graph, Tinted glass, Subtask swipe tint | yes |
| Icons (Outline/Filled) | tab icons, Settings row icons/tiles | code (unchanged) |
| Interface size | LocalDensity for the whole app | code (unchanged) |
| Text size % / Follow system | font scale for the whole app | code (unchanged) |
| Font weight | SF text styles everywhere | code (unchanged) |
| Row height | Today rows + subtasks (TaskLine), Settings preview, chapter page rows (new), syllabus rows top/bottom padding (new) | Today: yes; others: code |
| Cards corner | every grouped section (Today, Syllabus, Chapter, Settings, Edit columns, Add sheet card, Edit order rows), progress card, Settings preview, chapter row morph source | default 22 visible on all screens: yes; changed value: code |
| New task sheet corner | gooey sheet | code (unchanged) |
| Day cell shape | activity graph, Settings preview | code (unchanged) |
| Blur / Progressive / Strength | all top bars (BarBlur), Syllabus pinned labels band (new) | yes |
| Menus open / Open with | Syllabus ···, Mochi list pickers use their own | code |
| Fish in progress bar | Syllabus bar | yes (on) |
| Confetti / amount | Today ticks | code (unchanged) |
| Speed | Mochi motion tokens, gooey sheet, fish/liquid, tab icon springs (new) | code |
| Reduce motion | Mochi, sheet, fish, tab icons (new), swipe goo (new, plain capsules) | code |
| Haptics / strength | Mochi spec (all Mochi controls + our cues), confetti | code (emulator has no vibrator) |
| Tab labels / Shrink while scrolling | tab bar | code (unchanged) |
| Today: streak / graph / completed / weeks / week start | Today card + Done section | code (unchanged) |
| Syllabus: tick size / class headers / percentage | grid, summary | headers: yes |

Not honoured / limits (not removable without losing a Mochi component):
- Mochi menus and MochiSheet (Edit columns) have fixed, device-concentric corners: the Cards corner does not reach them.
- Mochi's pressed-row highlight in the first/last row of a section uses its own 26 dp corner.
- Content cards never become glass (Mochi: glass cannot sample content that contains itself).
