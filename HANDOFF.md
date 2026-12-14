# Finnish — handoff (2026-12-14)

App: **Finnish** (fin + finish pun; icon = Tickfish, a checkmark that is also a fish). NEET prep Android app for Tariq: general daily to-do list + home widget, and a subject-wise syllabus grid (Physics 28, Chemistry 19, Botany 17, Zoology 15 NCERT chapters; per-subject tick columns: NCERT read, Notes, PYQs, Revision 1, Revision 2, Mock test). Package `com.basharat.neet`. Built on Mochi (feice11/mochi-compose, JitPack b22d6a5), iOS 26 look, SF Pro (personal use only, never publish), accent #5856D6.

## State
- Last finished release: **v0.7.0** (commit 36824ca). See AGENTS.md for architecture, files and version history v0.2.0 to v0.7.0.
- **WIP (last commit, NOT built or tested):** v0.8.0 App icon picker — `data/AppIcons.kt`, `ui/settings/AppIconPage.kt`, mipmaps/drawables, manifest activity-aliases, settings changes. 16 Tickfish icons (Classic, White, Midnight, Graphite, Mint, Leaping, Sleeping, Half Full, Subjects, Outline, Winter, Spring, Summer, Autumn, Exam Mode, Gold Streak). Finish: verify every alias + adaptive/monochrome icon, switch via setComponentEnabledSetting(DONT_KILL_APP), keep widget receivers / ToggleTaskAction / DayChangeReceiver in R8, set app_name "Finnish", bump to versionCode 8.
- Research docs: `docs/research/` (mochi-research, mochi-v6-analysis, tips-research, etc).

## Build
JDK 17, Android SDK, Gradle 8.14.3, or GitHub Actions `.github/workflows/build.yml`. Signing key is NOT in the repo; a new key means uninstalling the old app once (local data lost) unless Tariq kept the old key.

## Rules from Tariq
- One step at a time, only what he asks. Free tools only; ask before anything paid.
- No app screenshots to him; send APK + short change list. Test yourself on an emulator (Limrun was used; account-specific).
- Never commit keys, keystores or APKs. Push notify via ntfy after builds (topic is account-specific; ask him).
- Plain words, short answers. Wants best-in-class, simple-looking UX with real animation.

## Next steps (in order)
1. Finish + test v0.8.0 icon picker, name "Finnish".
2. Tariq to verify on his OPPO K13 (ColorOS 15): swipe left/right on Today, pinned label blur, glass ··· button, haptics, 120 Hz, real-GPU blur.
3. Tips overlay: 4 tips (swipe, ··· press-and-slide, + breathing, column-label long-press); show once, max one/day, retire on use, "Reset tips" in Settings; motion spec in docs/research/tips-research.md.
4. Draggable scroll bar on Syllabus (mochiScrollIndicator).
5. Prettier empty/loading states; text selection toolbar (MochiTextToolbar) in + sheet, task edit, Edit columns.
6. Premium motion (swirling arrow SVG draw, jelly squish).
7. Open decisions: home concept (A Editorial recommended), asset images. Later: baseline profile, second widget.

## Known issues
Card dividers stay sharp under the blur. Untested: RTL, 100% celebration, glass on ColorOS.
