package com.finnish.app

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableIntStateOf
import androidx.lifecycle.lifecycleScope
import com.finnish.app.ui.NeetApp
import androidx.work.WorkManager
import com.finnish.app.widget.DayChangeReceiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import ui.feice.mochi.utils.mochiEnableEdgeToEdge

class MainActivity : ComponentActivity() {

    /** Bumped each time the widget's + (or any quick-add intent) arrives; Today reacts to each new value. */
    private val quickAddRequests = mutableIntStateOf(0)
    /** v0.14.0: bumped when a widget row or a reminder asks for the app (it opens on Today). */
    private val openTodayRequests = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        mochiEnableEdgeToEdge() // must run before super.onCreate
        super.onCreate(savedInstanceState)
        requestHighestRefreshRate() // before setContent, so MochiTheme records it as the window's original mode
        // v0.1.0 used a WorkManager job for the midnight refresh; the alarm in DayChangeReceiver replaces it.
        runCatching { WorkManager.getInstance(applicationContext).cancelUniqueWork("neet-midnight-refresh") }
        DayChangeReceiver.scheduleMidnight(applicationContext)
        if (savedInstanceState == null) handleIntent(intent)
        setContent { NeetApp(quickAddRequests = quickAddRequests.intValue, openTodayRequests = openTodayRequests.intValue) }
        // v0.41.0: mute Mochi 0.7.1's built-in system haptics (the app plays Mochi's old feedback itself).
        com.finnish.app.ui.components.SystemHapticMute.install(window)
        // Recents shows the task root's icon (this activity = Classic); show the chosen launcher icon instead.
        val icon = com.finnish.app.data.AppIcons.byKey(AppGraph.get(applicationContext).settingsController.current.appIcon)
        if (icon != com.finnish.app.data.AppIcons.default) com.finnish.app.data.AppIconSwitcher.applyTaskDescription(this, icon)
    }

    override fun onStart() {
        super.onStart()
        // Opening the app always brings the home-screen widget up to date (cheap; no-op without widgets).
        AppGraph.get(applicationContext).widgetSync.request()
        // v0.37.0: quiet cloud backup, at most every 12 hours, only when signed in.
        lifecycleScope.launch(Dispatchers.IO) { runCatching { com.finnish.app.data.backup.CloudBackup.autoBackUp(applicationContext) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (BuildConfig.DEMO_SEED && intent?.getBooleanExtra("seedDemo", false) == true) {
            intent.removeExtra("seedDemo")
            lifecycleScope.launch(Dispatchers.IO) { com.finnish.app.data.DemoSeed.run(AppGraph.get(applicationContext)) }
        }
        // v0.48.0 (test build): --es seedTomorrow add | clear = tomorrow's tasks for the Peek Tomorrow checks.
        if (BuildConfig.DEMO_SEED) intent?.getStringExtra("seedTomorrow")?.let { mode ->
            intent.removeExtra("seedTomorrow")
            lifecycleScope.launch(Dispatchers.IO) { com.finnish.app.data.DemoSeed.tomorrow(AppGraph.get(applicationContext), clear = mode == "clear") }
        }
        if (BuildConfig.DEMO_SEED && intent?.getBooleanExtra("seedMany", false) == true) {
            intent.removeExtra("seedMany")
            lifecycleScope.launch(Dispatchers.IO) { com.finnish.app.data.DemoSeed.many(AppGraph.get(applicationContext)) }
        }
        // v0.22.0 test hook (every build; it only replays an animation): "The day turns over" on demand.
        // --es dayTurnTest 1 = last seen yesterday, 3 = three days away, 10 = a long gap (spins 7), first = never seen
        // (first install: no animation), today = already seen today. Opens on Today.
        intent?.getStringExtra("dayTurnTest")?.let { mode ->
            intent.removeExtra("dayTurnTest")
            val day = java.time.LocalDate.now().toEpochDay().toInt()
            val seen = when (mode) {
                "first" -> 0
                "today" -> day
                else -> mode.toIntOrNull()?.coerceIn(1, 400)?.let { day - it }
            }
            if (seen != null) {
                AppGraph.get(applicationContext).settingsController.set { it.copy(lastSeenDay = seen) }
                com.finnish.app.ui.components.DayTurnSession.forget()
                openTodayRequests.intValue++
            }
        }
        // v0.24.0 test hook (every build; it only plays an animation, no data changes): "The fish leaps the row" on
        // the first chapter row on screen. --es fishLeapTest play (opens Syllabus).
        intent?.getStringExtra("fishLeapTest")?.let {
            intent.removeExtra("fishLeapTest")
            com.finnish.app.ui.syllabus.FishLeapMoment.shared.replay()
        }
        if (BuildConfig.DEMO_SEED) {
            intent?.getStringExtra("seedAlmost")?.let { which ->
                intent.removeExtra("seedAlmost")
                lifecycleScope.launch(Dispatchers.IO) { com.finnish.app.data.DemoSeed.almost(AppGraph.get(applicationContext), which) }
            }
            // Test build only (v0.9.0): contextual tips without waiting days. "reset" = guide done yesterday, no tips
            // seen; "nextDay" = pretend the last tip was yesterday (one more tip may show).
            intent?.getStringExtra("tipsTest")?.let { mode ->
                intent.removeExtra("tipsTest")
                val day = java.time.LocalDate.now().toEpochDay().toInt()
                AppGraph.get(applicationContext).settingsController.set { s ->
                    when (mode) {
                        "reset" -> s.copy(guideDone = true, guideDay = day - 1, tipsDone = 0, tipDay = 0)
                        "nextDay" -> s.copy(guideDay = day - 2, tipDay = day - 1)
                        else -> s
                    }
                }
            }
            // Test build only (v0.10.0): draw the koi with the Path fallback (as on Android 12 and below).
            if (intent?.hasExtra("koiFallback") == true) {
                com.finnish.app.ui.fish.KoiRender.forceFallback = intent.getBooleanExtra("koiFallback", false)
            }
            intent?.getStringExtra("edgeStyle")?.let { name ->
                com.finnish.app.ui.theme.DebugEdgeStyle.value =
                    ui.feice.mochi.theme.MochiTopBarStyle.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
            }
        }
        if (intent?.hasExtra(EXTRA_OPEN_TASK) == true) {
            intent.removeExtra(EXTRA_OPEN_TASK)
            openTodayRequests.intValue++
        }
        if (intent?.getBooleanExtra(EXTRA_QUICK_ADD, false) == true) {
            intent.removeExtra(EXTRA_QUICK_ADD)
            quickAddRequests.intValue++
        }
    }

    /** OPPO / ColorOS can default apps to 60 Hz. Ask for the fastest mode at the current resolution. */
    @Suppress("DEPRECATION")
    private fun requestHighestRefreshRate() {
        val display = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display else null)
            ?: windowManager.defaultDisplay ?: return
        val current = display.mode
        display.supportedModes
            .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
            .maxByOrNull { it.refreshRate }
            ?.let { best -> window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId } }
    }

    companion object {
        const val EXTRA_QUICK_ADD = "quickAdd"
        /** v0.14.0: a task id from a widget row or a reminder; the app opens on Today. */
        const val EXTRA_OPEN_TASK = "openTask"
    }
}
