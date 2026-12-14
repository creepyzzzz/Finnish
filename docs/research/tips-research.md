# Onboarding tips / coach marks — research (2026-12-14)

Research only. No app code was changed. App: `app/neet-tracker`. Library: `work/mochi-compose-latest`.

---

## 1. Mochi's tip components (what we already have)

File: `mochi-compose/src/main/java/ui/feice/mochi/basic/MochiTip.kt` (142 lines, Apache-2.0). Demo: `example/.../demo/pages/PopoverPage.kt` (lines 93–117).

| Component | iOS equivalent | What it does |
|---|---|---|
| `MochiTipCard(title, visible, onDismiss, modifier, message?, icon?)` | TipKit `TipView` (inline) | A grouped-colour card (22dp corners, 16dp padding) with 32dp icon box (primary tint), semibold title, subhead message, 28dp ✕ button. Shows/hides with `MochiBlurVisibility` — blur-fades and smoothly collapses its height so content below slides up. |
| `MochiTipPopover(title, visible, onVisibleChange, …, onClick?, colors, align, size, buttonContent)` | TipKit `.popoverTip` | **The button and the bubble are one component.** It runs on the dropdown/menu engine (`DropdownCore`, `MochiTheme.motionScheme.menu` = `MochiMotions.Ios26`): bubble grows out of the button, the metaball "neck" is the arrow, it shrinks back into the button on close. Tap outside / back / ✕ → `onVisibleChange(false)`. If `onClick` is set, tap = button's own action, **long-press opens the tip**. |

**Limits that matter for our 4 tips**
- No show-once / persistence / rules / queue — caller owns `visible` (TipKit's datastore + rules are not ported).
- Popover can only anchor to a button **it draws itself**. It cannot point at an existing composable (a task row, a column label, our custom ··· dropdown, the + FAB).
- It hijacks long-press when `onClick` is set → clashes with our press-and-slide ··· menu and long-press column labels.
- No scrim/spotlight, no custom arrow, no animated illustration, no gesture demo, no step sequence. Fixed width `MochiPopoverDefaults.Width`.
- Text is fixed body/subhead styles (fine for font 1.3 — card wraps; popover width is fixed so it gets taller).

**Useful Mochi building blocks for a custom tip** (all in mochi-compose):
- `anim/MochiReduceMotion.kt` → `mochiReduceMotion()` / `LocalMochiReduceMotion` (follows system animator scale = 0, or app override).
- `effect/elastic/MochiElastic.kt` → `Modifier.mochiJelly(velocity, gel=0.6f, vertical)`, `jellyStretch()` (clamped −0.10…+0.16), `jellyCrossScale()` (volume preserve), `mochiRubberBand`.
- `effect/content/MochiBounce.kt` → `Modifier.mochiBounce(trigger, depth=0.2f)`.
- `effect/elastic/MochiPressDeform.kt` → `mochiPressDeform()`.
- `effect/content/MochiBlurTransition.kt` → `MochiBlurVisibility` (exit), `MochiBlurRevealText` / `MochiFlyInText` (text entrance).
- `haptic/MochiHapticEffect.kt` → `MicroTick, LightClick, Selection, DetentSnap, LongPressPop, ThresholdActivate, Success…` via `rememberMochiHaptic()`.
- Motion tokens (`theme/MochiMotionScheme.kt`): fastSpatial spring(0.6, 800), spatial (0.8, 380), slowSpatial (0.8, 200), effects (1.0, 1600), fastEffects (1.0, 3800).

**Verdict:** use `MochiTipCard` as-is only for an inline fallback (e.g. reduce-motion or a "Tips" list in Settings). Build one small custom `NeetCoachMark` overlay for the 4 tips, reusing Mochi's jelly, blur, haptics and reduce-motion.

---

## 2. Open-source references (with licences)

| Ref | Use it for | Licence |
|---|---|---|
| **Compose `PathMeasure.getSegment()`** (androidx.compose.ui.graphics) | Self-drawing arrow — the core technique, zero deps | Apache-2.0 (AOSP) |
| svenjacobs/reveal (Compose MP coach marks) | Best-designed Compose API for reveal + overlay + shapes; copy ideas for anchor registry (`Modifier.revealable(key)`) | MIT |
| skydoves/Balloon 2.x (Compose MP) | Tooltip arrow placement rules, `BalloonHost` full-window scrim (note: Popup can't cover nav bar — draw scrim in a root host, not a Popup) | Apache-2.0 |
| canopas/compose-intro-showcase | Simple spotlight circle cut-out + target ripple | Apache-2.0 |
| jocoand/compose-showcase | Sequenced showcases in Compose | MIT |
| KeepSafe/TapTargetView (Views) | Classic "target pulse" timing reference | Apache-2.0 (from knowledge, not re-checked) |
| takusemba/Spotlight (Views) | Cut-out overlay shapes & effects | Apache-2.0 (from knowledge) |
| valentinilk/compose-shimmer | A one-pass shimmer across tip text — **skip**: Tariq dislikes glow/gloss | Apache-2.0 (from knowledge) |
| airbnb/lottie-android, dotlottie-android | Ready-made hand/swipe animations | Runtimes Apache-2.0 / MIT (from knowledge). Free LottieFiles animations = **Lottie Simple License**: commercial OK, edits OK, attribution not required, derivatives stay under same licence — https://lottiefiles.com/page/license |
| Rive (rive-android runtime) | Interactive state-machine hand | Runtime MIT (from knowledge). **All Rive Marketplace files are CC BY 4.0 → attribution required** — https://rive.app/docs/community/marketplace-overview |
| Apple TipKit / HIG | Behaviour model: one tip at a time, display frequency, rules, invalidate when the user does the action, tips are short (title ≤ ~1 line, message ≤ 2 lines), never block | Design reference only |

**Recommendation:** no new dependency. Lottie/Rive add ~0.5–2 MB+, look off-brand next to Mochi, and Rive needs credits. Draw arrow + finger in Compose `Canvas` (vector, theme colours, dark mode free, RTL mirrorable). If Tariq ever wants a stock hand animation, pick a LottieFiles free file (no credit needed) — not Rive.

---

## 3. Motion spec — `NeetCoachMark`

### 3.1 Shared anatomy
- **Scrim:** none by default (TipKit style, non-blocking). Optional soft dim `onSurface @ 8% light / black @ 30% dark`, with a rounded cut-out around the target (corner = target corner + 6dp, padding 6dp). Drawn in a root host `Box` over the scaffold (not a `Popup`), `BlendMode.Clear` on an offscreen layer (`graphicsLayer { compositingStrategy = Offscreen }`).
- **Bubble:** `MochiDefaults.groupedContainer()` fill, 22dp corners (matches MochiTipCard), 14×16dp padding, max width `min(screen − 32dp, 320dp)`, title semibold body + 1–2 line subhead, small "Got it" text button. Flat — no shadow glow; a hairline 0.5dp `outlineVariant` in dark mode only.
- **Arrow:** hand-drawn curve from bubble edge to target, 2.5dp stroke, round caps/joins, `primary` colour, arrowhead = two 9dp strokes at ±28°.
- **Finger:** flat 30dp disc, `onSurface @ 18%` fill + 1dp `onSurface @ 35%` ring, no glow. Press = scale 0.86 + ring alpha up. A thin trail (same path-draw trick, 10% alpha) follows drags.

### 3.2 Entrance / exit (all tips)
| Step | t (ms) | Spec |
|---|---|---|
| Wait for screen to settle | 0 → 600 | start after first frame + list idle; cancel if user touches |
| Bubble in | 600 | scale 0.6 → 1 from the corner nearest the target: `spring(dampingRatio = 0.58f, stiffness = 520f)` (jelly overshoot ~6%); alpha 0→1 `tween(140)`; text `MochiFlyInText`/blur-reveal 40ms stagger per line |
| Jelly squash on land | when scale passes 1 | `Modifier.mochiJelly(velocity = { scaleVelocity }, gel = 0.6f)` → ~+8% stretch along grow axis, −5% cross; settles with the same spring |
| Arrow draw | 760 → 1280 | progress 0→1 `tween(520, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))`; `PathMeasure.setPath(path, false); getSegment(0f, len * p, dst, true)` each frame (reuse `dst`, call `dst.reset()`) |
| Arrowhead pop | at p = 0.88 | scale 0 → 1 `spring(0.45f, 700f)` + **haptic `MicroTick`** |
| Target nudge | 1300 | target gets `mochiBounce(trigger, depth = 0.08f)` once |
| Gesture demo | 1450 → loop | see per-tip; max 2 loops then rest (bubble stays) |
| **Exit** | on Got it / action / outside tap | arrow un-draws reverse `tween(220, FastOutLinearIn)`; bubble scale 1 → 0.92 `spring(1f, 1600f)` + `MochiBlurVisibility(false)` (~180ms); scrim alpha out `tween(200)`. Exit with the gesture actually done → `Success`-lite: haptic `LightClick` + bubble flies 12dp toward target while fading |

**Swirl arrow path** (dp, before scaling): start at bubble edge midpoint, cubic out 40dp, **one tight loop** (radius ~14dp, built as two cubics for a 360° curl), then a cubic that lands 8dp short of the target edge. Draw in one continuous `Path` so `getSegment` traces the loop like a pen. Total length ~140–200dp → keep duration 480–560ms (≈ 0.33 dp/ms; longer paths feel slow).

### 3.3 The four tips

**A. Swipe on task rows** (`ui/components/GooSwipeRow.kt`, Today)
- Trigger: Today has ≥1 task, user hasn't swiped any row yet, after 2nd app open (or 10s on first open).
- Placement: bubble above the first visible row (below if row is in top 30% of screen); arrow curls and lands on the row's trailing third.
- Demo: finger appears at row's 80% x, presses (scale 0.86, `LightClick`), drags left 96dp over 700ms `FastOutSlowIn`; **the real row actually peeks** (offset the GooSwipeRow by the finger x, max 72dp, its goo actions reveal) with `Selection` tick at the action threshold; release → row springs back `spring(0.5f, 420f)` (jelly wobble) + finger lifts/fades 150ms. Pause 900ms, repeat once.
- Learned when: any real swipe → dismiss, set seen.

**B. Press-and-slide on ··· menu** (`ui/components/NeetBarIconDropdown.kt`)
- Trigger: user has opened ··· by tap ≥2 times but never slid-selected (or 3rd session).
- Placement: bubble below-start of the ··· button (top bar), arrow short (~90dp) with a half-curl into the button.
- Demo: finger presses ··· (hold 350ms, `LongPressPop`); a **ghost** (not the real) menu outline expands 60% opacity; finger slides down 2 items, each crossing gives `Selection`; release on item 2 → item flashes, ghost collapses into the button with menu spring. Don't open the real menu (avoid accidental actions).
- Learned when: a real press-and-slide selection happens.

**C. The + gooey sheet** (`ui/today/GooeyAddSheet.kt`)
- Trigger: Today empty (0 tasks) on first launch — this is the first tip ever shown.
- Placement: bubble centred above the +, arrow swirls down into it.
- Demo: + breathes (scale 1 → 1.06 → 1, `spring(0.4f, 300f)`, 2 times, 1.2s apart) with jelly squash; no finger (tapping is obvious). Optional: small gooey droplet buds out of + and re-absorbs (reuse the sheet's metaball).
- Learned when: + tapped → sheet opens (tip exits first, 120ms, so it doesn't fight the goo).

**D. Long-press column labels** (`ui/syllabus/SyllabusScreen.kt` / `ColumnsSheet.kt`)
- Trigger: first visit to Syllabus with ≥2 columns, after A and C seen (never same session as another tip).
- Placement: bubble below the label row, arrow curls up onto the 2nd label.
- Demo: finger presses label, **progress ring** draws around the finger over 450ms (same path-draw, circle path) = long-press affordance; at 100% `LongPressPop` + the real label lifts (scale 1.08, `spring(0.55f, 600f)`), then sets down.
- Learned when: any real long-press on a label.

### 3.4 Haptics
Use `rememberMochiHaptic()`; only these: `MicroTick` (arrowhead lands), `LightClick` (finger press), `Selection` (threshold/item ticks), `LongPressPop` (hold complete). Max 4 per demo loop, none on loop 2. Respect the app's haptics setting if any, and none when reduce-motion is on.

### 3.5 Reduce motion (`mochiReduceMotion()` true, or animator scale 0)
- Bubble: alpha fade 150ms only, no scale/jelly.
- Arrow: drawn complete instantly (static), no swirl animation.
- No finger demo, no target bounce, no haptics. Message text describes the gesture instead ("Swipe a task left to see actions").
- Alternative: show `MochiTipCard` inline at top of the screen.

### 3.6 Show-once logic (DataStore, already in app: `data/settings/AppSettings.kt`)
- Keys: `tip_swipe`, `tip_menu_slide`, `tip_add`, `tip_col_longpress` → states `0 new / 1 shown / 2 done`. Also `tips_last_shown_epoch_day`.
- Rules (TipKit-like): max **1 tip per app session**, max 1 per day; priority C → A → B → D; a tip is **done** (never again) when the user performs the gesture themselves *or* taps Got it; if dismissed by tap-outside it may come back once more (then done). Auto-hide after 12s of no interaction → counts as shown.
- Mark gestures as learned even before a tip shows (so experienced users never see it) — hook into the row swipe, menu slide-select, + open, label long-press callbacks.
- Settings → "Reset tips" row (sets all to 0). Fresh install / Clear data resets naturally. Demo seed (`DemoSeed.kt`) shouldn't count as user actions.

### 3.7 Edge cases
- **Font 1.3 / Large UiSize:** bubble wraps, never truncates; measure bubble first, then pick above/below; arrow path recomputed from measured bounds. Min 44dp tap target for Got it.
- **RTL:** mirror placement (start/end), swipe direction (row swipes right in RTL), arrow path `scale(-1,1)` about bubble centre, loop direction flips.
- **Dark mode:** colours from `MochiTheme.colorScheme` only; finger alpha 22%; scrim black 30%.
- **Overlapping UI:** never show while a sheet, menu, dialog, keyboard, toast/snackbar or confetti is up, or during list scroll/drag/reorder; hide if the target scrolls off-screen or is covered (re-check bounds via `onGloballyPositioned` each frame of demo); tab switch → hide without marking done.
- **Rotation / resize / split-screen / fold:** recompute anchor bounds; if config changes mid-animation, jump to the end state (no restart); state in `rememberSaveable` so it doesn't replay.
- **Insets:** keep bubble inside system bars + cutout (`WindowInsets.safeDrawing`) and above the tab bar; the + bubble must clear the gesture bar.
- **TalkBack:** announce the tip as a `liveRegion = Polite`; no demo; Got it is focusable; gesture tips mention the TalkBack alternative (custom actions on the row).
- **Process death / low-end device:** no tip in the first 2s after cold start; skip the gooey/blur parts if frame time > 16ms (or on API < 31 where Mochi blur falls back).
- **Real input during demo:** any touch on screen cancels the demo instantly (finger fades 100ms) — the user's touch goes through to the app (overlay doesn't consume, except the bubble).

### 3.8 Build notes for next round
- One file `ui/components/CoachMark.kt`: `CoachMarkHost` (root overlay), `Modifier.coachTarget(key)` (records bounds), `CoachMarkState` (queue + DataStore), Canvas for arrow/finger.
- Arrow: `remember { Path() }` × 2 + `PathMeasure()`; build path in `onSizeChanged`, not per frame.
- Use `Animatable` + `animateTo` in a single `LaunchedEffect` timeline (cancellable), `withFrameNanos` not needed.
- Test on Limrun emulator at font 1.3, dark, RTL (pseudo-locale `ar-XB`), animator scale 0.
