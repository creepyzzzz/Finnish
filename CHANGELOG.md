# Changelog

All notable changes to Finnish are documented here.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to
[Semantic Versioning](https://semver.org/spec/v2.0.0.html) (pre-1.0: minor versions may change behaviour).

## [Unreleased]

## [0.50.0] - 2027-01-01

### Added
- Sleeping Tickfish: when Today has no tasks ("A clean slate"), Tickfish naps above the words: eyes closed, slow breathing, a few bubbles now and then (sometimes with a little "z"). Tap it: it wakes with a blink and a startled wiggle, looks around, swims down to the + and gives it a nudge (the + springs), swims back and dozes off again after a few seconds. Adding a task sends it darting off; when the day is empty again it comes back. The "All done for today" screen is unchanged.
- Settings > Motion & Effects > Effects > Today > Sleeping Tickfish (on by default), with a Living Icon. Off: the empty Today exactly as before. Reduce Motion: a still sleeping fish; a tap just opens its eyes for a moment.

### Performance
- Drawn in the draw phase only (one small spring simulation, no recomposition per frame, no offscreen layers); it stops whenever Today is not on screen, a menu or sheet is open, or the app is in the background.

## [0.49.0] - 2027-01-01

### Added
- Living Icons: in Settings > Motion & Effects > Effects, each effect's icon is a tiny live preview of itself (a badge that forms and draws its tick, an ink line striking text, notes that hop, badges flying into a page, a fish leaping its ticks, a widget circle turning into a badge, a sheet folding into a plane that lands in the bin, ink spreading over a disc, a sunrise, a moon waxing to full, a confetti burst, a fish in the bar, a koi and its hatchling, one fish swapping for the next, fading lines re-inked, a bar filling to 100 % with sparkles). Each plays once (~1 s) when its row comes into view, again when you tap the icon, and when you turn the effect on. Turning an effect off fades its icon to grey and holds it still. Reduce Motion shows still icons.
- Settings > Motion & Effects > Effects > Look > Living Icons (on by default). Off: the plain icons, as before.

### Performance
- Drawn in the draw phase only: one clock per icon, no recomposition per frame, no extra layers or clip masks; only icons on screen play, and nothing runs once an icon has played.

## [0.48.2] - 2027-01-01

### Removed
- Peek Tomorrow (and its day-sheet motion); day sheets open and close as in 0.47.0. The Settings > Motion & Effects > Effects > Today section and its Peek Tomorrow row are gone.

## [0.48.1] - 2027-01-01

### Changed
- Peek Tomorrow, redesigned: tomorrow sits on a card with smooth continuous corners, a hairline edge, a soft shadow and a tracing-paper finish. Its tasks start blurred and come into focus as you pull (the top edge stays softly blurred where it tucks under the title). A small ring fills toward the open point, then fills with the accent and its arrow flips; "Pull to open" slides into "Release to open" with the usual tick (a lighter one if you back out). Past the point the card drifts on an iOS-style rubber band.
- Opening: let go past the ring, or flick down from a shorter pull; an upward flick cancels. Tomorrow's sheet grows out of the card in one motion, starting at your finger's speed, with a light motion blur while it moves fast; Today recedes a little behind it.
- Closing (drag down, back, tap outside, or x): the sheet shrinks back into the card and tucks under the title. Android 14+ back gesture scrubs it; touching a closing sheet catches it and opens it again, without jumps.
- Day sheet (all ways of opening it): continuous corners, motion blur while moving fast, predictive back, catch while closing, and Reduce Motion now uses a short crossfade.

### Fixed
- Peek Tomorrow no longer keeps a full-screen drawing layer over Today while it is hidden: at rest and while scrolling it adds nothing (the extra render time seen mid-list in 0.48.0).
- A pull that starts mid-list, with two fingers, while the menu or keyboard is open, or that is cancelled by leaving the app never opens tomorrow.

## [0.48.0] - 2027-01-01

### Added
- Peek Tomorrow: pull down at the top of Today to see tomorrow through a sheet of tracing paper (milky white in Light, frosted grey in Dark, faint fibre texture): tomorrow's absolute date and up to three of its tasks, faint under the paper, with "+ N more", or "Nothing planned for tomorrow yet" on an empty day.
- The paper moves a little slower than the page; the tag reads "Pull to open" and turns to "Release to open" past the threshold (112 dp, 88 dp minimum for a short paper) with the usual threshold tick. Letting go there grows tomorrow's day sheet out of the paper; letting go earlier springs back like the normal bounce. A fling never opens it.
- Settings > Motion & Effects > Effects > Today > Peek Tomorrow (on by default). Off: the plain bounce, as before. With Reduce Motion the paper stays still and the sheet snaps open.

### Performance
- The paper is drawn once into a picture and only clipped per frame; the Today list does not recompose while pulling and there is no per-frame blur. Emulator: 1-2 janky frames of 127-145 per run, UI thread p50 1.3-1.6 ms. One mid-list scroll run showed the render thread ~2.5 ms slower with it on; not yet confirmed.

## [0.47.0] - 2027-01-01

### Added
- Ink Strike: ticking a task or subtask now strikes its title through with a hand-drawn ink line, like a real pen. The line starts light, presses in, and lifts off with a thin tail; it has a slight slant and a gentle wobble that is the same for each task every time you see it, a soft ink edge, and a hint of your accent colour in the ink (dark ink in Light, pale ink in Dark).
- The pen follows your tap: a quick tap strikes fast (about 0.18 s for one line), a slower press strikes slower (up to about 0.35 s); it starts from the side you tapped and goes through a long title line by line. The task still moves to Done at the same moment as before; a row that moves mid-stroke finishes its line in its new place.
- Unticking lifts the ink back toward where the pen started (about 0.17 s).
- Finished tasks show the still line; nothing replays when you scroll, come back or open the app.
- Settings > Motion & Effects > Effects > Ticks > Ink Strike (on by default). Off: finished titles just turn grey, as before. With Reduce Motion the line fades in or out quickly. Sounds and vibration are unchanged.

### Performance
- The line is drawn in the title's own drawing step (no extra layers, no per-frame recomposition); each task's line is worked out once and kept. Scrolling a 40-row Today list with 25 struck rows on the test emulator: UI thread p50 1.5 ms / p90 3.4 ms with Ink Strike on, 1.8 / 3.8 ms with it off; 0-1 janky frames of about 320 either way.

## [0.46.0] - 2027-01-01

### Added
- Fish Switch: changing subject in Syllabus now swaps the fish in the progress bar. The school on screen turns and swims out the way of the change (a later subject: out to the left; an earlier one: out to the right), the fish nearest the way out going first with quick tail beats, and the next subject's school swims in from the other side one after another and settles into its usual swimming. The water runs to the new subject's level on a soft spring (a little overshoot), leans against the rush and a small swell runs down its edge and dies away.
- Each subject now has its own kind of koi (its own leading variety and build: Physics classic Kohaku, Physical round golden Ogon, Inorganic Showa, Organic Sanke, Zoology slim Tancho, Botany lean Kohaku with Ogon), so the switch reads as one school leaving and another arriving.
- Swipe sideways on the numbers above the bar to go to the next or previous subject (only while Fish Switch is on); the fish leave the way you swiped, as fast as the flick.
- Switching back mid-way turns the leaving fish round in one smooth arc; quick switching never jumps or stacks up.
- Settings > Motion & Effects > Effects > Syllabus > Fish Switch (on by default). Off: the bar just changes, as before. With Reduce Motion the level simply changes (the pond is still then anyway).

### Performance
- Everything moves in the drawing step of the bar's one canvas (no per-frame recomposition, no new layers), and the pond still holds still while a menu or sheet is open. On the test emulator with Liquid Glass: 2 janky frames in 402 over six tap switches, 0 in 423 over six swipes, 0 over six rapid switches; drawing cost per frame the same as the idle pond.

## [0.45.0] - 2027-01-01

### Added
- Ink Theme Change: switching Light/Dark, Style or the accent colour now spreads the new look out from the exact point you tapped, with a soft, uneven ink edge (a faint darker rim, a little feathered bleed), over the whole screen in about 0.65 s, then settles. On Android 8-12 it is a soft feathered circle. The status and navigation bar icons change shade when the ink reaches them, so they never flash. Reset to Defaults uses it too when it changes the look.
- Settings > Motion & Effects > Effects > Look > Ink Theme Change (on by default). Off: the look changes at once, as before. With Reduce Motion it is a short crossfade. A change from outside the app (the phone's own dark mode while Theme is System) changes at once, as before.

### Performance
- The old screen is copied once (PixelCopy, kept as a hardware bitmap and freed right after), the new look is applied under that picture, and the ink runs in the drawing step only: no recomposition per frame, and only the overlay redraws. The pond and in-page glass hold still while it runs.

## [0.44.4] - 2026-12-31

### Fixed
- Syllabus: the ··· menu and the Edit Columns sheet open and close smoothly in the Liquid Glass style. They used to stutter badly because the menu's and sheet's glass re-ran every glass effect on the page behind them (the subject pills and the progress-bar trough) on every animation frame, while the pond under the bar kept animating. Now, while a menu or sheet is up, the pond holds still and the glass pills and trough are drawn from a still picture (identical to the live look); everything goes live again once it has closed.
- The Days widget no longer redraws (and resends its picture to the launcher) every time a task changes; it redraws only when its day, size or look changes, or when the launcher asks.
- Settings > Appearance > Style: the moving preview no longer rebuilds the whole preview every frame; only its drawing updates.

## [0.44.3] - 2026-12-27

### Fixed
- Paper Plane: the crumpled ball now always drops into the recycle bin. It used to hit the rim and fall off on the phone: the drawn ball sat up to ~10 dp away from where the physics flew it (the paper crumpled around the dart's centre, not the point that was aimed), and a second delete could pull the bin into the first delete's undo message while the next ball was in the air. The ball now forms exactly where it is aimed, the bin stays put while any paper is folding or flying at it, the throw is aimed at the centre of the bin's mouth with a drop steep enough to clear both rims, a tiny in-flight correction keeps it on the centre, and the rim can only ever tip a ball inward.
- Paper Plane: plain paper with no lines. The crease lines are gone, the hairline seams between the folded pieces (the grid of thin vertical and horizontal lines) are gone, the faint grain is gone, and the crumpled ball is lit smoothly instead of facet by facet. The sheet reads as one clean white page; the folds show only through its shape and a very soft light.

## [0.44.2] - 2026-12-27

### Fixed
- Paper Plane: the dark smear on the plane is gone. The shadow used to be drawn panel by panel, so where many layers of folded paper overlap (the nose and the keel) it stacked up to nearly black and hugged the plane's edges. Now it is one soft, faint shadow shaped like the plane, cast on the page below and to the right, softer the higher the paper is lifted, and it fades out as the paper crumples.
- Paper Plane: clean paper. Faces stay paper white with only a very slight light difference between wings and body (no more grey blotches or a dark band along the keel); the back of the paper is barely darker; thin, crisp crease lines appear as the dart takes shape.

### Changed
- Paper Plane motion is smoother: every hand-off (lift, each fold, moving aside, the throw, the crumple, the catch on Undo, the bin's moves) now keeps the speed and acceleration continuous. The throw is a short hand stroke instead of an instant jump to full speed, the ball keeps its last little slide in the bin, and on Undo the dart is caught gently instead of being yanked to its row. The only sudden changes left are the ball's real bounces in the bin.
- Paper Plane is a little slower at Normal (the delete takes about 1.35× as long); 2×, 4× and 10× slower stay relative to the new Normal.

## [0.44.1] - 2026-12-27

### Added
- Settings > Motion & Effects > Effects > Deleting > Paper Plane speed (shown while Paper Plane is on): Normal, 2×, 4× or 10× slower, to watch the paper plane in slow motion and check every step. Everything in the effect slows by exactly the same factor (lift, gap closing, folds, flight, crumple, bounces, bin, its dive into the undo message, Undo), on top of Motion Speed; the physics is identical, only played slower. The undo countdown lasts that much longer too. Normal is unchanged.

## [0.44.0] - 2026-12-27

### Added
- Paper Plane (Tariq's idea): swipe-deleting a task, a list or a subtask on Today or in the day sheet turns the row into a sheet of paper. The row's own pixels lift off the list with a soft shadow while its margins unfold from behind it and the list closes the gap; the sheet folds into a classic dart crease by crease (rigid panels in perspective, lit from one light, the back of the paper a little darker); a glass recycle bin springs in at the top; the dart is thrown at it, crumples into a ball mid-flight, drops in, bounces and settles; the bin then shrinks into the ring end of the undo message ("Task deleted" / "List deleted" / "Subtask deleted", Undo, 5 s countdown ring). Undo runs it backwards: the bin comes out of the message, the ball pops out, uncrumples into the dart, flies home, unfolds and becomes the row again. All of it is physics at a fixed 120 Hz (springs, gravity, drag, restitution, spin), scaled by Motion Speed; every delete is a little different.
- Settings > Motion & Effects > Effects > Deleting > Paper Plane (on by default, counted in the Effects summary). Off, or Reduce Motion: deleting works exactly as before (the row slides away, the "Tap to undo" message).

### Removed
- Fold Away (0.43.0) and its switch; its stored setting is ignored.

### Fixed
- A throw from low on the screen (the day sheet) no longer clips the bin's lip and leaves the bin stuck with no undo message: the arc rises higher when it needs to, and a ball that misses still ends in the bin and the message.
- The delete effect no longer switches itself off silently when the phone's system animation scale is off (only the app's own Paper Plane and Reduce Motion switches apply); a row that could not be captured still becomes paper (its title printed on it); skips are logged (tag PaperPlane).

## [0.43.0] - 2026-12-27

### Added
- Fold Away: deleting a task or a list on Today or in the day sheet folds it like paper (its top half turns down on the midline in perspective, then it presses into a thin strip) while the list closes the gap; the strip flies up and slips behind the undo message, which now shows Mochi's countdown ring and "Undo". Undo brings the strip back out, flies it to the row's place as the list opens, and unfolds it into the real row.
- Settings > Motion & Effects > Effects > Deleting > Fold Away (on by default, counted in the Effects summary). Off, or Reduce Motion: deleting works exactly as before (the row slides away, the "Tap to undo" message).

## [0.42.1] - 2026-12-27

### Removed
- Words Land (the flying letters from New subtask) and its Settings switch. The inline "New subtask" field is back to its 0.41.0 version.

## [0.42.0] - 2026-12-27

### Added
- Words Land: press Return on a new subtask and the words you typed lift out of the field and fly, letter by letter, into the new row, landing exactly on its title. Works on Today and in the day sheet; rapid Returns fly side by side; a soft tick when the last letter lands (Sounds / Vibration settings apply).
- Settings > Motion & Effects > Effects > Adding > Words Land (on by default). Off, or Reduce Motion, keeps the old behaviour.

### Changed
- The inline "New subtask" field is now a state-based text field (same look, keys and Return behaviour) so its letters can be read where they are drawn.

## [0.41.0] - 2026-12-26

### Changed
- Mochi updated to 0.7.1 (c3a44e2): smoother lists, tab bar and glass; tab bar glass flicker fixed; cleaner top bar blur; release-build crash fixes; softer shadows.
- Mochi 0.7.1 dropped its sound and vibration system, so Finnish now carries the old one (from b22d6a5, Apache-2.0) inside the app. Every Settings option for Sounds and Vibration works as before; switches, rows, tabs, sliders, menus, dialogs, toasts and sheets play the same cues.

### Known gaps
- Dialog buttons no longer tick when sliding between them; the Exam Day popup calendar lost its month/wheel ticks.

## [0.40.0] - 2026-12-25

### Changed
- Settings home is iOS-style: the Google account card, then nine rows that each open a page: Appearance, Today, Syllabus, Motion & Effects, Sound & Haptics, Widgets, Backup, Updates, Help & About. Every setting kept.
- Sound & Haptics holds Sounds, Play on Silent and Vibration (strength, Always On) on one page.
- Widgets can add both the Today and the Days widget. Reset to Defaults moved to Help & About.

## [0.39.0] - 2026-12-25

### Changed
- Syllabus subject pills are Mochi liquid glass (same lens as the tab bar); the selected pill is glass tinted its subject colour. Press glows and squeezes.
- The Syllabus progress bar's trough is a liquid-glass capsule; the water and koi swim on top. Liquid Glass style only; Solid keeps the flat look.

## [0.38.1] - 2026-12-25

### Fixed
- Exam day default is now Sunday 2 May 2027 (NTA: NEET (UG) 2027 on the first Sunday of May); was Tuesday 4 May. A saved exam day still on 4 May 2027 moves to 2 May once; other picked dates stay.

## [0.38.0] - 2026-12-24

### Changed
- Settings opens on your Google account card (real Google "G", your name, when it last backed up). Signed out, the card is Sign in with Google.
- New Google Account page: Last Backup, Back Up Now, Auto Backup, Restore from Cloud (with the cloud copy's date), Sign Out. First backup runs right after sign-in.

### Removed
- Back Up to File and Restore from File.

## [0.37.0] - 2026-12-24

### Added
- Cloud backup: Settings > Backup > Sign In with Google, Back Up Now, Restore from Cloud, Sign Out. Backs up on its own at most every 12 hours when Finnish opens. Stored in your own Firestore space (project finnish-todo).

## [0.36.0] - 2026-12-24

### Changed
- New app ID com.finnish.app (was com.basharat.neet); code package renamed to match. Installs as a new app: restore your backup from Settings > Backup.

## [0.35.0] - 2026-12-24

### Added
- Settings > Backup: Back Up to File (one zip with tasks, syllabus and settings) and Restore from File (replaces everything, then restarts). Backups carry over to the renamed app.

## [0.34.1] - 2026-12-24

### Fixed
- Days widget now has a picker preview (sample grid, light and dark) instead of the app icon.

## [0.34.0] - 2026-12-24

### Added
- Days widget: one square per day from 22 Jun 2026 (day after Re-NEET 2026) to Exam Day, GitHub-graph style, no text. Done days filled, To go days empty, today glows, Exam Day ringed. Follows Theme and Accent; redraws at midnight and when Exam Day changes.

## [0.33.1] - 2026-12-24

### Removed
- The page water wave on a tick (Ripple) and the coin Splash, with their switches. A tick is back to the v0.32 behaviour.

## [0.33.0] - 2026-12-24

### Changed
- Ripple is now real water: a tick drops into the whole Today page and real waves run across every row, bounce off the screen edges, cross each other and die away, with light glinting off the moving surface (Android 13+).

### Added
- Splash: when a tick lands after its spin, it lands like a coin dropped into a shallow dish of water. Water sheets out to the left and right from under it, droplets fly up and fall back on real arcs, rings spread over the dish, and the impact starts the page wave. Effects > Ticks > Splash (needs Badge animation).

## [0.32.0] - 2026-12-24

### Removed
- Sink & Float, Pond Keeps Time and Pinch to the Sky (and their Effects switches).

### Fixed
- A Koi per Chapter: a newly hatched koi no longer fades away when the subject's bar is short. The koi now shrink to fit the water instead of hiding.

## [0.31.0] - 2026-12-24

### Added
- Pinch to the sky: pinch in on the Syllabus (or ··· > Night Sky) and the grid sinks back as the page turns to night. Every chapter lifts into the sky as a star, each subject a constellation joined in study order; finished chapters shine brightest with a halo of the subject colour. Tap a subject to open it; pinch out or go back to come down. Effects > Syllabus > Pinch to the Sky.

## [0.30.0] - 2026-12-24

### Added
- The pond keeps time: the Syllabus pond's light follows the day, pink around sunrise, gold before sunset, deep blue with the moon on the water at night. After midnight the koi rest. Effects > Syllabus > Pond Keeps Time.
- The exam moon: a small moon in Today's bar moves through its phases and is full on your exam day (4 May 2027 by default; change it in Effects > Exam). Tap it for the days and full moons left.
- Sink & Float: Carry Over sends unfinished tasks under the water to tomorrow with a few bubbles, and tasks planned on an earlier day float up into Today on their day, dripping. Effects > New Day > Sink & Float.

## [0.29.0] - 2026-12-24

### Added
- Ink Fades: in the Syllabus, a chapter's name slowly fades the longer you leave it, in patches like old ink. Ticking any of its columns, or the new Revised Today row on the chapter page, soaks fresh ink back in. Effects > Syllabus > Ink Fades.
- A Koi per Chapter: the Syllabus pond starts with one koi and every chapter you finish hatches another (up to ten), appearing in a ring of water and growing in with a wiggle. Effects > Syllabus > A Koi per Chapter.

## [0.28.0] - 2026-12-24

### Added
- Day Melody: every tick on Today plays the next note of the day's tune (soft water-drop notes, a different tune each weekday). The tick that finishes the day resolves it. Effects > Ticks > Day Melody.
- Ripple: a tick on Today sends a ring of water through the list; the rows bend as it passes. Android 13 and later. Effects > Ticks > Ripple.

## [0.27.2] - 2026-12-24

### Changed
- Smoother scrolling under the top bars: the bar blur is worked out on a smaller copy and drawn back up (a third of the size for wide blurs, half for medium), so the phone blurs up to 9x fewer pixels. Looks the same.

## [0.27.1] - 2026-12-21

### Changed
- The coloured dot beside each subject name in the Syllabus subject picker is removed. Subject colours stay
  on the selected pill, progress bar, ticks and celebrations.

## [0.27.0] - 2026-12-20

### Changed
- Chemistry is no longer a subject. Just as Biology is Zoology and Botany, Chemistry is now split permanently
  into **Physical** (8 chapters), **Inorganic** (4) and **Organic** (7). Subjects are Physics, Physical,
  Inorganic, Organic, Zoology and Botany, picked from a scrollable pill row with full labels.
- Updating keeps everything: chapter progress ticks move with their chapters into Physical, Inorganic or
  Organic, each new subject starts with a copy of your Chemistry progress columns, and overall progress counts
  every chapter once. A chapter you added under Chemistry is placed by its title, otherwise in Physical.
- Each of Physical, Inorganic and Organic has its own columns, order, colour shade and 100 % celebration.
  Chapter page ··· > Move to Subject lets you regroup any chapter later; its ticks follow.

## [0.26.2] - 2026-12-17

### Fixed
- Widget list blank on ColorOS 15 (header, ring and + drawn, no rows). The list's `setRemoteAdapter` /
  `setPendingIntentTemplate` were actions on the nested RemoteViews that Glance's `AndroidRemoteViews` adds with
  `addView`. A launcher that inflates widgets asynchronously (AppWidgetHostView executor) applies a nested
  RemoteViews with its direct parent, not the AppWidgetHostView, as root parent, and the framework then drops the
  adapter ("setRemoteAdapter can only be used for AppWidgets"; platform bug 214288099). `WidgetRenderer` now composes
  each size on its own, puts both actions on that size's root RemoteViews (`WidgetList.attach`), then builds the size
  map itself (Android 12+) or landscape/portrait (11-). Layout, rows, ticks and list a/b swap unchanged.
  `V262WidgetRootAdapterTest`.

### Changed
- Widget picker: a real preview (ring, "Today", date and count, +, three sample tasks with circles, a subtask, one
  ticked) as `previewLayout`, and the same rendered to `widget_preview_image.png` (light and night, xxhdpi) as
  `previewImage` for launchers that ignore `previewLayout`. New widget description.

## [0.26.0] - 2026-12-17

### Fixed
- Widget ticks no longer flash a blank app window (ColorOS showed its app-open animation before the tick). Root cause:
  Glance routes every action inside a collection (LazyColumn) item through its `ActionTrampolineActivity` (the
  list's PendingIntent template is `PendingIntent.getActivity`), so the launcher saw an activity launch. The widget's
  rows are now a plain Glance `Column`: a tick or untick (task, subtask, badge CheckBox or image circle) is a direct
  broadcast PendingIntent to Glance's `ActionCallbackBroadcastReceiver`, with no activity. Row body, header and +
  still open the app directly.
- The drop animation plays again when adding a task: v0.25's `landVisible` gate (landing point under the top bar or
  behind the + sheet = no drop) blocked every drop on large font / display size, where the open sheet sits above the
  landing tile. The gate is removed; the drop always flies, as in v0.24. The other v0.25 drop refinements stay.

### Changed
- Long widget lists: the rows that fit are shown (estimated per size, font scale, title length; at most 10, Glance's
  child limit) and a "+ N more" row opens the app on Today. The widget no longer scrolls.
- A new row order (a row moving to Done, a new day, an edit in the app) draws the widget's rows in a fresh structure
  (`WidgetRowsGen`, per widget id, saved in SharedPreferences), so a row slot never replays another task's tick.
  A tap made on the widget keeps the order while its badge plays, so it is untouched. `V26WidgetTickTest`.

## [0.25.0] - 2026-12-17

### Added
- Creative moment #4 "The badge on your home screen" (Android 12+): the widget's round checks are real launcher
  CheckBoxes (Glance `CheckBox` + an app override of `layout-v31/glance_check_box_view`) whose animated-selector
  morphs the ring into the 7-sided badge, grows the fill, draws the tick and pops, the moment the finger lifts,
  played by the launcher with no wait for the app. Untick = calm 200 ms reverse. The ring and count update on the
  tick's beat (330 ms); the finished row stays in place and moves to the end after 1.15 s (`WidgetTicks`); taps in
  quick succession share one batch. The header gets an "all done" medal that springs out of the ring when the day's
  last task is ticked (anywhere). Effects > Ticks > "Widget Ticks" (default on); off, Reduce Motion or Android 11
  and below = the v0.24 image circles. `V25WidgetBadgeTest`.

### Changed
- The drop (v0.20): adding a task to today no longer makes the vial (or grid square) wait for the drop and then
  fall; the level eases to its new value at once and the drop lands on a still surface with its own slosh. The
  pill is drawn in the frame Return empties the field (no blank frame). No flight into a tile under the top bar or
  behind the + sheet. Returns < 90 ms apart for the same day share one drop. Reduce Motion: no press either.
  "Planned for ..." waits for the drop to land when its day is on screen.

## [0.24.0] - 2026-12-17

### Added
- "The fish leaps the row" (creative moment #6): the tick that finishes a chapter (its last column, however many
  columns the subject has) plays its badge award, then a small koi in the subject colour slips out of the first
  badge and skips along the row badge to badge like a stone. Each badge dips as it lands, with a little splash, and
  the tick's own click plays a little higher each time. The last leap dives into the count, which rolls "5/6" to
  "6/6" in the subject colour, and one light band sweeps the badges. About a second.
  Fast ticking plays it once at 1.3x. Unticking during it fades the fish away. Touches, scrolls and navigation are
  never blocked. A chapter finished on its own page plays once its row is back in the list. The 100% moment wins
  when both happen. Reduce Motion: nothing extra. Settings > Motion & Effects > Effects > Ticks: "Fish Leap" switch
  (on) and "Play it now".

### Changed
- The "All 6 columns done" toast waits for the fish to reach the count while it leaps, without the heavy buzz.
- The badge shine no longer creates a new gradient every frame (same look, less work).

## [0.23.0] - 2026-12-17

### Added
- "The badges travel" (creative moment #5): opening a chapter, its tick badges fly out of the row's strip into the
  page's column of ticks (each on its own curved path, on Mochi's open spring) and the chapter name flies into the
  big name on the page. Back sends them home on the close spring; the back swipe drags them along and can be
  reversed mid-flight. A tick made on the page flies home ticked, and the row in the list changes without a second
  award. Settings > Motion & Effects > Effects > Ticks: "Badges Travel" switch (on). Reduce Motion = no flights.

### Changed
- The study streak flame is Apple's fire emoji (Today card, the new-day streak line, Settings preview and the Study
  Streak row, where the emoji takes the tile's place). No streak = the same flame greyed and faint. When the streak
  goes up the flame takes one small breath; in the new-day line it pops once as the number rolls.

## [0.22.0] - 2026-12-17

### Added
- "The day turns over" (creative moment #3): the first time Today shows on a new day, the date wheel starts on the
  last day you saw, seals it (its liquid goes still, a cap line draws across; a full day bobs once), and turns to
  today on its settle spring with one lens click; today's dot pops in; a small streak line ("12 days") blurs in under
  today, rolls up by one and blurs away; the list rises into place. Day grid: the last day's cell takes its final
  shade, today's cell draws its outline, the streak number rolls in place, one soft settle sound.
- Several days away: one fast turn across the gap (at most 7 tiles), one click. Broken streak: no line, no "0".
- Settings > Motion & Effects > Effects > New Day: "Day Turns Over" switch (on) and "Play it now".
- Test hook: `am start ... --es dayTurnTest <1|3|10|first|today>`.

### Notes
- Once per calendar day (`lastSeenDay` in the settings DataStore; kept by Reset to Defaults). Nothing plays on first
  install or on the first day of v0.22. Any touch skips to the end; Reduce Motion = only the streak line fades.

## [0.21.0] - 2026-12-17

### Added
- Planned days (the day sheet from the date wheel or day grid) use Today's rows: tick with Undo, swipe right
  Complete / Edit, swipe left Delete / Subtask, hold to reorder, open / close lists, add subtasks, and "New Task"
  for today and upcoming days. Edit opens the + sheet above the day sheet.
- Syllabus chapters: rename any chapter (an empty name restores the NCERT name), add your own chapter at a chosen
  place, delete chapters you added. Syllabus ··· > Add Chapter / Edit Chapters; chapter page ··· menu.
- Copy Tasks sheet (Today ··· and the day sheet's copy button): pick some, all or the unfinished tasks of a day and
  copy them to Today, Tomorrow, Next Week or any date. Today ··· > Carry Over copies the unfinished ones to tomorrow in one tap.

### Changed
- Syllabus tick size defaults to Large (new installs, Reset to Defaults, and users who never changed it).
- Copying a finished list brings all its subtasks (unticked); otherwise only unfinished subtasks, as before.
- Database v5 (`chapter.custom`, added in place; every chapter, order and tick kept).

### Not changed
- Mochi stays at b22d6a5: Mochi 0.5.0 removed the sound and haptic modules its components play through, so the
  upgrade would silence built-in sounds (time wheels, menus, sheets). See research notes.

## [0.20.0] - 2026-12-17

### Added
- Creative moment "The drop": pressing Return in the + sheet turns the typed task into a drop that pulls out of the
  sheet and falls into its day's tile on the date wheel (or day grid square), with Mochi's pinch-off and coalesce
  sounds. Up to three drops at a time; typing fast is never blocked. Off with Tick Badges off or Reduce Motion on.

## [0.18.0] - 2026-12-16

### Added
- In-app updater: checks GitHub Releases (at most every 12 hours when automatic checks are on, or on demand),
  downloads the new APK, verifies the package name, a newer version code and the same signing certificate, then
  hands it to the system installer.

### Changed
- Settings reorganised, with a new place for updates.

## [0.17.0] - 2026-12-16

### Added
- Badge tick: every round check (syllabus ticks, tasks, subtasks) morphs into a seven-sided badge, lifts, turns
  while the tick draws, presses back in like cloth, settles and shines once. Untick plays a calm reverse.
- Effects > Ticks > Badge animation switch (also off with Reduce motion).

### Changed
- The tick sound now lands with the tick draw instead of the tap.

## [0.16.0] - 2026-12-16

### Changed
- Date and time pickers in the + sheet open inline where the keyboard was; keyboard and picker share one space.
- Task reorder on Today rebuilt: a solid lifted card, the list card stays whole, dividers fade while dragging.
- Finished tasks can be reordered within Done.

### Fixed
- Pickers no longer open underneath the keyboard.
- A long press on a subtask lifts the subtask, not its parent task.
- No flash when a dragged row is dropped.

## [0.15.0] - 2026-12-16

### Changed
- Subtask reorder rebuilt with the same lift as tasks.
- Long press is now reorder only (the long-press menu is gone; actions stay on the swipes).
- The day sheet grows out of the tapped date tile.
- Past days copy unfinished tasks to Today or Tomorrow instead of moving them.
- The Time chip opens the time wheels directly.

### Fixed
- Cut-off rows and white patches while reordering subtasks.

## [0.14.0] - 2026-12-16

### Added
- Schedule tasks for future days (Today, Tomorrow, This weekend, Next week, or any date) with an optional time.
- Reminders at the task's time, with a Done action in the notification.
- Day sheet: open any past or upcoming day from the date wheel or the day grid.
- Swipe right on a task for Complete and Edit; drag to reorder.
- Home-screen widget is now touchable (tick tasks, quick add from the +).
- In-app sounds.

### Changed
- Today shows only today's tasks.
- Vibration is off by default; sounds are used instead.
- New first-install defaults (Liquid Glass, date wheel, blue accent).
- Database version 4 (adds an optional task time; existing data is kept).

### Fixed
- The keyboard closing by itself when a field scrolled into view.

## [0.13.0] - 2026-12-15

### Added
- Date wheel tile shapes: Rounded square, Pill or Circle, with weekday and date on each tile.
- "Ignore phone settings" switches for in-app sounds and haptics.

### Changed
- The guide's Tickfish swims laps near each highlighted box.
- The 100% celebration uses tall, condensed lock-screen numerals.
- Section headers fade under the top bar.

## [0.12.0] - 2026-12-15

### Added
- Koi pond in the Syllabus progress bar: tap to feed the fish, drag to stir the water, lily pads and caustic light.
- Tickfish swims in the guide.

### Changed
- Koi steer naturally, turning in wide arcs.
- Minimal date wheel and a tidier Settings main page.

## [0.11.0] - 2026-12-15

### Added
- Date wheel: a 3D wheel of days that fills with each day's progress (an alternative to the day grid).
- Swipe right to undo a finished task, list or subtask.

### Changed
- Progress counts subtasks fairly: a list with half its subtasks done counts as half a task.
- The press highlight follows the card's rounded corners.

## [0.10.0] - 2026-12-15

### Changed
- Realistic koi for every fish in the app (ported from KoiPondEffect).
- Tickfish is a straight, living fish that bends into a tick only at key moments.
- Calmer text in the 100% celebration.

### Fixed
- A visible seam where the fins meet the body.

## [0.9.0] - 2026-12-15

### Added
- Tickfish guided tour on first launch, plus one-a-day contextual tips.
- Full-screen celebration when a subject or the whole syllabus reaches 100%.
- Draggable scroll bar on the Syllabus.

### Changed
- Settings redesigned into Look, Size and text, Screens, Feel, Help and Advanced.

## [0.8.0] - 2026-12-14

### Added
- New name, Finnish, and the Tickfish icon.
- App icon picker with 16 Tickfish icons, including themed (monochrome) icons on Android 13+.

### Changed
- New release signing key. Updating from an older build needs one uninstall (local data is lost once).

[Unreleased]: https://github.com/creepyzzzz/Finnish/compare/v0.18.0...HEAD
[0.18.0]: https://github.com/creepyzzzz/Finnish/releases/tag/v0.18.0
[0.17.0]: https://github.com/creepyzzzz/Finnish/releases/tag/v0.17.0
[0.16.0]: https://github.com/creepyzzzz/Finnish/releases/tag/v0.16.0
[0.15.0]: https://github.com/creepyzzzz/Finnish/releases/tag/v0.15.0
[0.14.0]: https://github.com/creepyzzzz/Finnish/releases/tag/v0.14.0
[0.13.0]: https://github.com/creepyzzzz/Finnish/releases/tag/v0.13.0
[0.12.0]: https://github.com/creepyzzzz/Finnish/releases/tag/v0.12.0
[0.11.0]: https://github.com/creepyzzzz/Finnish/releases/tag/v0.11.0
[0.10.0]: https://github.com/creepyzzzz/Finnish/releases/tag/v0.10.0
[0.9.0]: https://github.com/creepyzzzz/Finnish/releases/tag/v0.9.0
[0.8.0]: https://github.com/creepyzzzz/Finnish/releases/tag/v0.8.0
