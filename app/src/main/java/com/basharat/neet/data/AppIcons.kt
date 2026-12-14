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
)

object AppIcons {
    val all: List<AppIcon> = listOf(
    AppIcon("classic", "Classic", "Classic", IconGroup.Theme, "The original: frosted white-glass Tickfish on indigo.", R.drawable.ic_tf_classic_bg, R.drawable.ic_tf_classic_fg),
    AppIcon("white", "White", "White", IconGroup.Theme, "Indigo glass Tickfish on clean white.", R.drawable.ic_tf_white_bg, R.drawable.ic_tf_white_fg),
    AppIcon("midnight", "Midnight", "Midnight", IconGroup.Theme, "Soft lavender glass on deep midnight navy.", R.drawable.ic_tf_midnight_bg, R.drawable.ic_tf_midnight_fg),
    AppIcon("graphite", "Graphite", "Graphite", IconGroup.Theme, "Silver-grey glass on near-black graphite, for dark home screens.", R.drawable.ic_tf_graphite_bg, R.drawable.ic_tf_graphite_fg),
    AppIcon("mint", "Mint", "Mint", IconGroup.Theme, "Pale mint glass on fresh mint green.", R.drawable.ic_tf_mint_bg, R.drawable.ic_tf_mint_fg),
    AppIcon("leaping", "Leaping", "Leaping", IconGroup.Pose, "The Tickfish arcing up out of the water with a small splash.", R.drawable.ic_tf_leaping_bg, R.drawable.ic_tf_leaping_fg),
    AppIcon("sleeping", "Sleeping", "Sleeping", IconGroup.Pose, "Eyes closed with a tiny z bubble, for night time and rest days.", R.drawable.ic_tf_sleeping_bg, R.drawable.ic_tf_sleeping_fg),
    AppIcon("half_full", "HalfFull", "Half Full", IconGroup.Style, "Glass fish filling up with liquid, like progress toward the goal.", R.drawable.ic_tf_half_full_bg, R.drawable.ic_tf_half_full_fg),
    AppIcon("subjects", "Subjects", "Subjects", IconGroup.Style, "Body striped in the four subject colours on white.", R.drawable.ic_tf_subjects_bg, R.drawable.ic_tf_subjects_fg),
    AppIcon("outline", "Outline", "Outline", IconGroup.Style, "Crisp indigo line-art Tickfish on white, the minimal one.", R.drawable.ic_tf_outline_bg, R.drawable.ic_tf_outline_fg),
    AppIcon("winter", "Winter", "Winter", IconGroup.Season, "Icy glass with a cap of snow and falling snowflakes.", R.drawable.ic_tf_winter_bg, R.drawable.ic_tf_winter_fg),
    AppIcon("spring", "Spring", "Spring", IconGroup.Season, "Blush glass with a cherry blossom and a drifting petal.", R.drawable.ic_tf_spring_bg, R.drawable.ic_tf_spring_fg),
    AppIcon("summer", "Summer", "Summer", IconGroup.Season, "Sunlit aqua glass with bubbles in warm summer water.", R.drawable.ic_tf_summer_bg, R.drawable.ic_tf_summer_fg),
    AppIcon("autumn", "Autumn", "Autumn", IconGroup.Season, "Warm cream glass on amber with a fallen maple leaf.", R.drawable.ic_tf_autumn_bg, R.drawable.ic_tf_autumn_fg),
    AppIcon("exam", "Exam", "Exam Mode", IconGroup.Mode, "Focused red-orange glass on charcoal, for exam season.", R.drawable.ic_tf_exam_bg, R.drawable.ic_tf_exam_fg),
    AppIcon("gold", "Gold", "Gold Streak", IconGroup.Mode, "Polished gold glass on deep navy, earned with a study streak.", R.drawable.ic_tf_gold_bg, R.drawable.ic_tf_gold_fg),
    )
    val default: AppIcon = all.first()

    fun byKey(key: String?): AppIcon = all.firstOrNull { it.key == key } ?: default
}

/**
 * Switches the launcher icon by enabling one activity-alias and disabling the rest (DONT_KILL_APP, so the app keeps
 * running). The new alias is enabled first so the app is never left without a launcher entry. The launcher may take a
 * few seconds to redraw; some launchers drop a home-screen shortcut whose alias was disabled (the app drawer entry stays).
 */
object AppIconSwitcher {
    private fun component(context: Context, icon: AppIcon) = ComponentName(context.packageName, "com.basharat.neet.icon." + icon.alias)

    private fun isEnabled(context: Context, icon: AppIcon): Boolean =
        when (context.packageManager.getComponentEnabledSetting(component(context, icon))) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> icon == AppIcons.default
            else -> false
        }

    /** The icon the launcher shows now (the enabled alias), or null if none is (should not happen). */
    fun current(context: Context): AppIcon? = runCatching { AppIcons.all.firstOrNull { isEnabled(context, it) } }.getOrNull()

    fun apply(context: Context, target: AppIcon) {
        val pm = context.packageManager
        runCatching {
            if (!isEnabled(context, target)) {
                pm.setComponentEnabledSetting(component(context, target), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
            }
            AppIcons.all.filter { it != target && isEnabled(context, it) }.forEach {
                pm.setComponentEnabledSetting(component(context, it), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
            }
        }
    }
}
