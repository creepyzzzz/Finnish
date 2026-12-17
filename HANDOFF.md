# Finnish — handoff (2026-12-17, v0.26.0)

App: **Finnish** (fin + finish pun; icon = Tickfish, a checkmark that is also a fish). NEET prep Android app for Tariq: general daily to-do list + home widget, and a subject-wise syllabus grid (Physics 28, Chemistry 19, Botany 17, Zoology 15 NCERT chapters; per-subject tick columns: NCERT read, Notes, PYQs, Revision 1, Revision 2, Mock test). Package `com.basharat.neet`. Built on Mochi (feice11/mochi-compose, JitPack b22d6a5), iOS 26 look, SF Pro (personal use only, never publish), accent #5856D6.

## State
- Latest: **v0.26.0** (versionCode 26, DB v5): widget ticks run with no activity (rows are a plain Glance Column, no LazyColumn trampoline; "+ N more" opens the app for long lists), the drop flies again (v0.25 `landVisible` gate removed). Today reorder clean-up was attempted and NOT shipped (findings in project workspace `work/reorder-rec/findings-v26.md`). See AGENTS.md "v0.26.0 changes".
- Previous: **v0.25.0** (versionCode 25, DB v5): creative moment #4 "The badge on your home screen" (widget circles morph into the badge in the launcher on Android 12+, rows held while it plays, "all done" medal; Effects > Ticks > Widget Ticks) + the drop refined (level no longer falls after the landing, no blank frame, no landing out of sight, pasted lists share a drop, calmer Reduce Motion, toast waits for the landing). See AGENTS.md "v0.25.0 changes".
- Previous: **v0.24.0** (versionCode 24, DB v5): creative moment #6 "The fish leaps the row" (a chapter's last tick: a koi skips along the row's badges, each dips with a rising note, it dives into the counter which rolls to 6/6, one shine sweeps the badges; Effects > Ticks > Fish Leap + Play it now; test hook `--es fishLeapTest play`). See AGENTS.md "v0.24.0 changes".
- Previous: **v0.23.0** (versionCode 23, DB v5): Apple fire emoji for the streak (greyed at 0, one breath when it goes up); creative moment #5 "The badges travel" (chapter open: the row's badges and name fly into the page via Mochi shared elements, home again on back; Effects > Ticks > Badges Travel). See AGENTS.md "v0.23.0 changes".
- Previous: **v0.22.0** (versionCode 22, DB v5): creative moment #3 "The day turns over" (first open of a new day: the date wheel seals the last day and turns to today with one lens click, streak line rolls, list rises; grid version; once per day via `lastSeenDay`; Effects > New Day switch + Play it now; test hook `--es dayTurnTest`). See AGENTS.md "v0.22.0 changes".
- Previous: **v0.21.0** (versionCode 21, **DB v5**): planned days in the day sheet get every Today action (same rows, swipes, reorder, subtasks, edit over the sheet, New Task), Copy Tasks sheet + "Carry Over" (copies unfinished to tomorrow), syllabus chapters can be renamed / added (custom, placed anywhere) / deleted (custom only), tick size default Large. Mochi 0.5.0 evaluated and NOT adopted (it dropped the sound + haptic modules; see project workspace `research/mochi-050-upgrade.md`). See AGENTS.md "v0.21.0 changes".
- Previous: **v0.19.0** (versionCode 19, DB v4): Settings text diet (short Title Case rows, values right, (i) popovers instead of footers, iOS colour tiles on every row regardless of Icon style, checked at font 1.3 on a 330 dp screen) + creative moment #2 "the tick swims free" on the day's last tick (badge award -> the tick lifts, becomes Tickfish, swims to the "All done for today" mark; vial fills with one bubble; tap skips, Undo returns it). See AGENTS.md "v0.19.0 changes".
- Previous: **v0.18.0** (versionCode 18, DB v4): in-app updater from GitHub Releases (creepyzzzz/Finnish, public; sheet with notes, resumable download, same-key check, PackageInstaller) + `scripts/release.sh` to publish; Settings rebuilt the iOS way (Appearance, Today, Syllabus, Motion & Effects, Sound & Vibration, Widget, Updates, Help, Reset to defaults). See AGENTS.md "v0.18.0 changes".
- Previous: **v0.17.0** (versionCode 17, DB v4): the badge tick. Every round check (syllabus ticks, Today tasks and subtasks) morphs into Mochi's 7-sided cookie, lifts, turns while the tick draws, presses back in like cloth, settles and shines once (~790 ms); untick = quick calm reverse; Effects > Ticks > Badge animation off or Reduce motion = quick fill. Tick sound lands with the tick draw. See AGENTS.md "v0.17.0 changes".
- Previous: **v0.16.0** (versionCode 16, DB v4): date and time pickers in the + sheet open inline where the keyboard was (no popovers under the keyboard), task reorder on Today rebuilt on the subtask RowReorder model (solid lifted card, card stays whole, dividers fade), finished tasks reorder within Done. See AGENTS.md "v0.16.0 changes".
- Previous: **v0.15.0** (versionCode 15, DB v4): subtask reorder rebuilt (same lift as tasks, no white patches), no long-press menu (long press = reorder only), day sheet grows out of the tapped tile (container transform), past days COPY to Today / Tomorrow, Time chip opens the wheels directly. See AGENTS.md "v0.15.0 changes".
- Previous: **v0.14.0** (versionCode 14, DB v4): schedule tasks (day chips, Mochi date / time fields, reminders), Today = today only, day sheet from the date wheel / grid (move unfinished to Today / Tomorrow), swipe right Complete + Edit, drag-to-reorder + Mochi long-press menu, keyboard fix, sounds instead of vibration (Vibration switch off by default), new first-install defaults, touch widget + quick-add sheet. See AGENTS.md "v0.14.0 changes".
- Previous: **v0.13.0** (versionCode 13): date wheel tile shape setting (Rounded square default, Pill, Circle) and richer tiles ("Tue" + date), guide Tickfish swims laps near each box, solid 100% in tall condensed lock-screen numerals (SF Pro wdth 40 subset), headers fade under the top bar, tab icons drawn without layers (tab bar empty-circle report not reproduced), "ignore phone settings" toggles for sounds and haptics (default on; haptics straight to the Vibrator, stronger). See AGENTS.md "v0.13.0 changes".
- Previous: **v0.12.0** (versionCode 12): v0.11.0 (date wheel, swipe undo, card-shaped highlight, subtask progress) + swimming Tickfish in the guide, steering koi + pond (feed, stir, lilypads, caustics) in the Syllabus bar, Liquid Glass 100% (SF Pro Rounded Heavy digits), minimal date wheel, tidier Settings. Emulator-checked on Limrun. See AGENTS.md "v0.12.0 changes".
- Previous: **v0.10.0** (versionCode 10): realistic koi (ported from KoiPondEffect, MIT) for all fish, straight Tickfish that bends into the tick only at moments, fin seam fixed, calmer celebration text. Built and signed like v0.9.0; not emulator-tested (Tariq tests on his phone). See AGENTS.md "v0.10.0 changes".
- Previous: **v0.9.0** (versionCode 9): Tickfish guided tour + one-a-day tips, full-screen 100% celebration, Settings redesign (Look, Size and text, Screens, Feel, Help, Advanced), Syllabus scroll bar. Signed with <outside the repo>/debug.keystore (outside repo) via FINNISH_SIGNING. See AGENTS.md "v0.9.0 changes". Unsettled: label long-press nudge, guide "Add the widget" on ColorOS.
- Previous: **v0.8.0** (versionCode 8): name "Finnish" + App Icon picker (16 Tickfish icons, activity-alias
  switching through the LauncherActivity trampoline). Built locally, signed with the NEW release key, emulator-tested on
  Limrun (API 35): install, launch, icon switching (incl. rapid taps), warm/cold launch from the new alias, Recents icon,
  widget placed + tick + "+" quick add + open app, Today / Syllabus / Settings. See AGENTS.md "v0.8.0 changes".
- Not yet checked on Tariq's OPPO K13 (ColorOS launcher): icon switch, themed icons. First install needs the old app
  uninstalled once (new signing key; local data is lost once).
- Research docs: `docs/research/` (mochi-research, mochi-v6-analysis, tips-research, etc).

## Build
JDK 17/21, Android SDK, Gradle 8.14.3 (local toolchain in the project workspace `toolchain/`, see AGENTS.md), or GitHub Actions `.github/workflows/build.yml` (CI signs with the debug key, so its APK does not install over the phone build). Release key (since v0.8.0) is OUTSIDE the repo in the project workspace `keys/`; keep it and back it up: losing it again means another uninstall.

## Rules from Tariq
- One step at a time, only what he asks. Free tools only; ask before anything paid.
- No app screenshots to him; send APK + short change list. Test yourself on an emulator (Limrun was used; account-specific).
- Never commit keys, keystores or APKs. Push notify via ntfy after builds (topic is account-specific; ask him).
- Plain words, short answers. Wants best-in-class, simple-looking UX with real animation.

## Next steps (in order)
1. (done) v0.8.0 icon picker, name "Finnish".
2. Tariq to verify v0.8.0 on his phone (icon switch on ColorOS), plus the older checks: Tariq to verify on his OPPO K13 (ColorOS 15): swipe left/right on Today, pinned label blur, glass ··· button, haptics, 120 Hz, real-GPU blur.
3. Tips overlay: 4 tips (swipe, ··· press-and-slide, + breathing, column-label long-press); show once, max one/day, retire on use, "Reset tips" in Settings; motion spec in docs/research/tips-research.md.
4. Draggable scroll bar on Syllabus (mochiScrollIndicator).
5. Prettier empty/loading states; text selection toolbar (MochiTextToolbar) in + sheet, task edit, Edit columns.
6. Premium motion (swirling arrow SVG draw, jelly squish).
7. Open decisions: home concept (A Editorial recommended), asset images. Later: baseline profile, second widget.

## Known issues
Today reorder (v0.26 findings): lifted first/last task row can draw blank; group card splits / bulges while dragging; no auto-scroll. Next fix plan in `work/reorder-rec/findings-v26.md`.
v0.19.0 not run on a device: the fish moment (feel, AGSL colours at badge size, 120 Hz, sound timing) and Settings at the real ColorOS font size need Tariq's phone. JVM screenshots: project workspace `work/shots/` (scratch, Roborazzi).
Card dividers stay sharp under the blur. Untested: RTL, 100% celebration, glass on ColorOS.
