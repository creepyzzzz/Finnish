package com.basharat.neet.data

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Immutable
import com.basharat.neet.R

/** Picker sections, in this order. */
enum class IconGroup { Theme, Pose, Style, Season, Mode }

/**
 * One launcher icon of the Tickfish pack (v0.8.0). [key] is stored in settings ("appIcon"): never rename a key.
 * Each icon is an `<activity-alias android:name=".icon.<alias>">` in the manifest (adaptive icon
 * `@mipmap/ic_tf_<key>` + round + monochrome). Exactly one alias is enabled; Classic is the manifest default.
 * [bg] / [fg] are the 108 dp adaptive layers, reused to draw the picker tiles.
 */
@Immutable
data class AppIcon(
    val key: String,
    val alias: String,
    val name: String,
    val group: IconGroup,
    val description: String,
    @DrawableRes val bg: Int,
    @DrawableRes val fg: Int,
    /** The adaptive launcher icon (`R.mipmap.ic_tf_<key>`); used for the Recents task icon. */
    val mipmap: Int,
)

object AppIcons {
    val all: List<AppIcon> = listOf(
    AppIcon("classic", "Classic", "Classic", IconGroup.Theme, "The original: frosted white-glass Tickfish on indigo.", R.drawable.ic_tf_classic_bg, R.drawable.ic_tf_classic_fg, R.mipmap.ic_tf_classic),
    AppIcon("white", "White", "White", IconGroup.Theme, "Indigo glass Tickfish on clean white.", R.drawable.ic_tf_white_bg, R.drawable.ic_tf_white_fg, R.mipmap.ic_tf_white),
    AppIcon("midnight", "Midnight", "Midnight", IconGroup.Theme, "Soft lavender glass on deep midnight navy.", R.drawable.ic_tf_midnight_bg, R.drawable.ic_tf_midnight_fg, R.mipmap.ic_tf_midnight),
    AppIcon("graphite", "Graphite", "Graphite", IconGroup.Theme, "Silver-grey glass on near-black graphite, for dark home screens.", R.drawable.ic_tf_graphite_bg, R.drawable.ic_tf_graphite_fg, R.mipmap.ic_tf_graphite),
    AppIcon("mint", "Mint", "Mint", IconGroup.Theme, "Pale mint glass on fresh mint green.", R.drawable.ic_tf_mint_bg, R.drawable.ic_tf_mint_fg, R.mipmap.ic_tf_mint),
    AppIcon("leaping", "Leaping", "Leaping", IconGroup.Pose, "The Tickfish arcing up out of the water with a small splash.", R.drawable.ic_tf_leaping_bg, R.drawable.ic_tf_leaping_fg, R.mipmap.ic_tf_leaping),
    AppIcon("sleeping", "Sleeping", "Sleeping", IconGroup.Pose, "Eyes closed with a tiny z bubble, for night time and rest days.", R.drawable.ic_tf_sleeping_bg, R.drawable.ic_tf_sleeping_fg, R.mipmap.ic_tf_sleeping),
    AppIcon("half_full", "HalfFull", "Half Full", IconGroup.Style, "Glass fish filling up with liquid, like progress toward the goal.", R.drawable.ic_tf_half_full_bg, R.drawable.ic_tf_half_full_fg, R.mipmap.ic_tf_half_full),
    AppIcon("subjects", "Subjects", "Subjects", IconGroup.Style, "Body striped in the four subject colours on white.", R.drawable.ic_tf_subjects_bg, R.drawable.ic_tf_subjects_fg, R.mipmap.ic_tf_subjects),
    AppIcon("outline", "Outline", "Outline", IconGroup.Style, "Crisp indigo line-art Tickfish on white, the minimal one.", R.drawable.ic_tf_outline_bg, R.drawable.ic_tf_outline_fg, R.mipmap.ic_tf_outline),
    AppIcon("winter", "Winter", "Winter", IconGroup.Season, "Icy glass with a cap of snow and falling snowflakes.", R.drawable.ic_tf_winter_bg, R.drawable.ic_tf_winter_fg, R.mipmap.ic_tf_winter),
    AppIcon("spring", "Spring", "Spring", IconGroup.Season, "Blush glass with a cherry blossom and a drifting petal.", R.drawable.ic_tf_spring_bg, R.drawable.ic_tf_spring_fg, R.mipmap.ic_tf_spring),
    AppIcon("summer", "Summer", "Summer", IconGroup.Season, "Sunlit aqua glass with bubbles in warm summer water.", R.drawable.ic_tf_summer_bg, R.drawable.ic_tf_summer_fg, R.mipmap.ic_tf_summer),
    AppIcon("autumn", "Autumn", "Autumn", IconGroup.Season, "Warm cream glass on amber with a fallen maple leaf.", R.drawable.ic_tf_autumn_bg, R.drawable.ic_tf_autumn_fg, R.mipmap.ic_tf_autumn),
    AppIcon("exam", "Exam", "Exam Mode", IconGroup.Mode, "Focused red-orange glass on charcoal, for exam season.", R.drawable.ic_tf_exam_bg, R.drawable.ic_tf_exam_fg, R.mipmap.ic_tf_exam),
    AppIcon("gold", "Gold", "Gold Streak", IconGroup.Mode, "Polished gold glass on deep navy, earned with a study streak.", R.drawable.ic_tf_gold_bg, R.drawable.ic_tf_gold_fg, R.mipmap.ic_tf_gold),
    )
    val default: AppIcon = all.first()

    fun byKey(key: String?): AppIcon = all.firstOrNull { it.key == key } ?: default
}

/**
 * Switches the launcher icon by enabling one activity-alias and disabling the rest (DONT_KILL_APP, so the app keeps
 * running). The aliases target [com.basharat.neet.LauncherActivity] (a trampoline), never MainActivity: the app's task
 * is rooted in MainActivity, so disabling the alias that launched it does not close the app.
 *
 * Rules that keep the app launchable:
 * - The new alias is enabled before any other is disabled, so there is never a moment with no launcher entry.
 * - Every switch runs on ONE background thread, in tap order, and applies the LATEST choice: two quick taps can never
 *   interleave into "nothing enabled" or "two icons".
 * - [ensureSingle] (run at launch) repairs any state that is not exactly one enabled alias.
 * - Never rename or remove an alias in a later version: Android keeps each alias's enabled state, and an update that
 *   drops the chosen alias while Classic is explicitly disabled leaves the app with no launcher icon.
 * The launcher may take a few seconds to redraw; some launchers drop a home-screen shortcut whose alias was disabled
 * (the app drawer entry stays).
 */
object AppIconSwitcher {
    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "app-icon") }
    @Volatile private var latest: AppIcon? = null

    /** Fully qualified alias name, e.g. `com.basharat.neet.icon.Classic` (manifest `.icon.Classic`, namespace com.basharat.neet). */
    fun aliasClass(icon: AppIcon): String = "com.basharat.neet.icon." + icon.alias

    private fun component(context: Context, icon: AppIcon) = ComponentName(context.packageName, aliasClass(icon))

    private fun isEnabled(context: Context, icon: AppIcon): Boolean =
        when (context.packageManager.getComponentEnabledSetting(component(context, icon))) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> icon == AppIcons.default // manifest: only Classic enabled="true"
            else -> false
        }

    /** The icon the launcher shows now (the enabled alias), or null if none is (should not happen). */
    fun current(context: Context): AppIcon? = runCatching { AppIcons.all.firstOrNull { isEnabled(context, it) } }.getOrNull()

    /** Switch to [target] in the background (serialised; the last request wins). */
    fun request(context: Context, target: AppIcon) {
        val app = context.applicationContext
        latest = target
        worker.execute { latest?.let { applyNow(app, it) } }
    }

    /**
     * Makes exactly one alias enabled. If the launcher already shows exactly one icon, that one stays (it is the truth)
     * and is returned; otherwise [preferred] is applied. Blocking (a few PackageManager calls); safe on any thread.
     */
    fun ensureSingle(context: Context, preferred: AppIcon): AppIcon {
        val enabled = runCatching { AppIcons.all.filter { isEnabled(context, it) } }.getOrNull() ?: return preferred
        if (enabled.size == 1) return enabled.first()
        val target = if (preferred in enabled || enabled.isEmpty()) preferred else enabled.first()
        applyNow(context.applicationContext, target)
        return target
    }

    @Synchronized
    private fun applyNow(context: Context, target: AppIcon) {
        val pm = context.packageManager
        runCatching {
            if (!isEnabled(context, target)) {
                pm.setComponentEnabledSetting(component(context, target), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
            }
        }
        // Disable the others only once the target really is enabled (never leave the app without a launcher entry).
        if (runCatching { isEnabled(context, target) }.getOrDefault(false)) {
            AppIcons.all.filter { it != target }.forEach { other ->
                runCatching {
                    if (isEnabled(context, other)) {
                        pm.setComponentEnabledSetting(component(context, other), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
                    }
                }
            }
        }
    }

    /** Recents shows the task root's icon (MainActivity = Classic); point it at the chosen icon instead. */
    @Suppress("DEPRECATION")
    fun applyTaskDescription(activity: android.app.Activity, icon: AppIcon) {
        runCatching {
            val label = activity.getString(R.string.app_name)
            val description = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                android.app.ActivityManager.TaskDescription.Builder().setLabel(label).setIcon(icon.mipmap).build()
            } else if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                android.app.ActivityManager.TaskDescription(label, icon.mipmap)
            } else {
                return
            }
            activity.setTaskDescription(description)
        }
    }
}
