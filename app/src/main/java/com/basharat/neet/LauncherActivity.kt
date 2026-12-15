package com.basharat.neet

import android.app.Activity
import android.app.ActivityOptions
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.window.SplashScreen
import com.basharat.neet.data.AppIcons

/**
 * Launcher trampoline (v0.8.0). Every home-screen icon is an `<activity-alias>` that targets THIS activity, never
 * MainActivity. It has no window (Theme.NoDisplay), its own task affinity, no history and no Recents entry: it only
 * starts MainActivity in the app's normal task and finishes.
 *
 * Why: when an alias targets MainActivity directly, the app's task is rooted in that alias, and switching the icon
 * (disabling the alias) makes the system finish the task about a second later even with DONT_KILL_APP, so tapping an
 * icon in Settings > App Icon would close the app. With the trampoline, the task root is always MainActivity, which is
 * never disabled, so switching icons leaves the open app alone.
 */
class LauncherActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            val main = Intent(this, MainActivity::class.java)
                .setAction(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            main.sourceBounds = intent?.sourceBounds
            startActivity(main, splashOptions())
        } finally {
            finish() // Theme.NoDisplay: must finish before onResume.
        }
    }

    /**
     * MainActivity's cold-start splash would show the application icon (Classic). For any other icon, ask for the
     * plain-colour splash instead (Android 13+), so the user never sees an icon they did not choose.
     */
    private fun splashOptions(): Bundle? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        val launchedAlias = intent?.component?.className ?: return null
        val defaultAlias = "$packageName.icon.${AppIcons.default.alias}"
        if (launchedAlias == defaultAlias) return null
        return runCatching {
            ActivityOptions.makeBasic().setSplashScreenStyle(SplashScreen.SPLASH_SCREEN_STYLE_SOLID_COLOR).toBundle()
        }.getOrNull()
    }
}
