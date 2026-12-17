package com.basharat.neet.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.color.ColorProvider as DayNight
import androidx.compose.ui.graphics.toArgb
import androidx.glance.unit.ColorProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.compose.ui.graphics.Color
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.ToggleableStateKey
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import kotlinx.coroutines.sync.withLock
import com.basharat.neet.AppGraph
import com.basharat.neet.MainActivity
import com.basharat.neet.R
import com.basharat.neet.data.db.TaskEntity

val TaskIdKey = ActionParameters.Key<Long>("taskId")
/** v0.14.0: the state a circle tap sets (true = complete, false = not done). */
val CheckKey = ActionParameters.Key<Boolean>("check")
val QuickAddKey = ActionParameters.Key<Boolean>(MainActivity.EXTRA_QUICK_ADD)
/** v0.14.0: a row tap opens the app on Today (the id rides along as MainActivity.EXTRA_OPEN_TASK). */
val OpenTaskKey = ActionParameters.Key<Long>(MainActivity.EXTRA_OPEN_TASK)

/** v0.14.0: the widget follows the app's Theme (System / Light / Dark) and Accent. */
internal data class WidgetLook(
    val theme: com.basharat.neet.data.settings.ThemeMode,
    val accentDay: Color,
    val accentNight: Color,
    /**
     * v0.25.0: rows use real launcher CheckBoxes that morph into the badge (Android 12+, Effects > Widget Ticks on,
     * Reduce Motion off). Off = the v0.14 image circles, unchanged.
     */
    val badge: Boolean = false,
) {
    companion object {
        fun from(s: com.basharat.neet.data.settings.AppSettings, sdk: Int = android.os.Build.VERSION.SDK_INT): WidgetLook {
            val c = com.basharat.neet.data.settings.AccentChoices[s.accent.coerceIn(0, com.basharat.neet.data.settings.AccentChoices.lastIndex)]
            return WidgetLook(s.theme, Color(c.second), Color(c.third), badge = badgeMode(s, sdk))
        }

        fun badgeMode(s: com.basharat.neet.data.settings.AppSettings, sdk: Int): Boolean =
            sdk >= android.os.Build.VERSION_CODES.S && s.widgetBadge && !s.reduceMotion
        val Default = from(com.basharat.neet.data.settings.AppSettings())
    }
}

/**
 * Home-screen widget content (v0.14.0): today's date and a progress ring with "1.5 of 3", open tasks with real
 * round checks (tap the circle = done, right on the home screen), lists as a header with their subtasks (tickable),
 * finished tasks at the end (tap the filled check = not done), and a + that opens the quick-add sheet over the home
 * screen. Tapping a row anywhere else opens the app on Today. Three size classes.
 *
 * v0.26.1: the rows are a real launcher ListView ([WidgetList], embedded with AndroidRemoteViews), so the list scrolls
 * and every task is reachable. Not Glance's LazyColumn: Glance routes every action inside its collection through
 * ActionTrampolineActivity (an activity template), so on ColorOS a tick flashed the app. Our list's template is a
 * broadcast to [TodayWidgetReceiver], so a tick starts no activity.
 *
 * This GlanceAppWidget is used only as a renderer: [WidgetRenderer] composes it in-process with
 * `runComposition` and pushes the RemoteViews itself. No Glance session, no WorkManager job, so ColorOS
 * freezing the app after a broadcast can't leave the widget stuck on its loading layout.
 */
class TodayWidget internal constructor(
    private val tasks: List<TaskEntity>,
    private val look: WidgetLook = WidgetLook.Default,
    /** v0.25.0: rows kept in place while a widget tick plays (WidgetTicks). */
    private val held: Map<Long, Boolean> = emptyMap(),
    /** v0.26.0: bumped by [WidgetRenderer] whenever the row order changes (see [WidgetRowsGen]). */
    private val rowsGen: Int = 0,
    /** v0.26.1: the launcher's widget id (the list's click template is per widget). */
    private val appWidgetId: Int = 0,
    /**
     * v0.26.2: where the content tells [WidgetRenderer] which list it placed, so the renderer can give that list its
     * adapter and click template on the ROOT RemoteViews (see [WidgetList.attach]).
     */
    private val listSlot: WidgetListSlot? = null,
) : GlanceAppWidget(errorUiLayout = R.layout.widget_fallback) {

    constructor(tasks: List<TaskEntity>) : this(tasks, WidgetLook.Default)

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent { GlanceTheme { TodayWidgetContent(WidgetModel.from(tasks, held), WidgetColors.of(look), WidgetInk.of(look), rowsGen, appWidgetId, listSlot) } }
    }
}

/** What the widget shows, flattened into rows. [done] is subtask-weighted since v0.11.0 ("1.5 of 3"), see DayProgress. */
internal data class WidgetModel(val rows: List<WidgetRow>, val done: Float, val total: Int, val openCount: Int) {
    companion object {
        /**
         * [held] (v0.25.0): top-level ids ticked or unticked on the widget a moment ago -> the section they stay in
         * (true = finished) until the tick has played, so the launcher's animation is never moved under it.
         */
        fun from(tasks: List<TaskEntity>, held: Map<Long, Boolean> = emptyMap()): WidgetModel {
            val top = tasks.filter { it.parentId == null }
            val subs = tasks.filter { it.parentId != null }.groupBy { it.parentId }
            val rows = ArrayList<WidgetRow>()
            val finished = ArrayList<WidgetRow>()
            for (t in top) {
                val children = subs[t.id].orEmpty()
                val inFinished = held[t.id] ?: (t.completedAt != null)
                val target = if (inFinished) finished else rows
                if (children.isEmpty()) {
                    target += WidgetRow.Plain(t)
                } else {
                    target += WidgetRow.Header(t, children.count { it.completedAt != null }, children.size)
                    // An open list shows all its subtasks (ticked ones can be unticked); a finished list folds.
                    if (!inFinished) children.forEach { target += WidgetRow.Sub(it) }
                }
            }
            return WidgetModel(rows + finished, done = com.basharat.neet.data.DayProgress.units(tasks), total = top.size, openCount = top.count { it.completedAt == null })
        }
    }
}

internal sealed interface WidgetRow {
    val id: Long

    data class Plain(val task: TaskEntity) : WidgetRow {
        override val id: Long get() = task.id
    }

    data class Header(val task: TaskEntity, val done: Int, val total: Int) : WidgetRow {
        override val id: Long get() = task.id
    }

    data class Sub(val task: TaskEntity) : WidgetRow {
        override val id: Long get() = task.id
    }
}

/** The app palette (ui/theme/AppTheme.kt), light / dark, with the chosen accent; fixed when the app's Theme is Light or Dark. */
internal class WidgetColors(
    val surface: ColorProvider,
    val label: ColorProvider,
    val secondary: ColorProvider,
    val primary: ColorProvider,
    val box: ColorProvider,
    val onPrimary: ColorProvider,
    val track: ColorProvider,
    val ringAccent: Pair<Color, Color>,
    val ringTrack: Pair<Color, Color>,
    /** v0.25.0: badge mode (see [WidgetLook.badge]). */
    val badge: Boolean,
    /** null = follow the phone (Theme System); true / false = the app's fixed Dark / Light. */
    val forceNight: Boolean?,
) {
    companion object {
        private fun pick(look: WidgetLook, day: Color, night: Color): ColorProvider = when (look.theme) {
            com.basharat.neet.data.settings.ThemeMode.System -> DayNight(day = day, night = night)
            com.basharat.neet.data.settings.ThemeMode.Light -> DayNight(day = day, night = day)
            com.basharat.neet.data.settings.ThemeMode.Dark -> DayNight(day = night, night = night)
        }

        fun of(look: WidgetLook): WidgetColors {
            val trackDay = Color(0x1F3C3C43)
            val trackNight = Color(0x2EEBEBF5)
            return WidgetColors(
                surface = pick(look, Color(0xFFFFFFFF), Color(0xFF1C1C1E)),
                label = pick(look, Color(0xFF000000), Color(0xFFFFFFFF)),
                secondary = pick(look, Color(0x993C3C43), Color(0x99EBEBF5)),
                primary = pick(look, look.accentDay, look.accentNight),
                box = pick(look, Color(0x593C3C43), Color(0x59EBEBF5)),
                onPrimary = DayNight(day = Color.White, night = Color.White),
                track = pick(look, trackDay, trackNight),
                ringAccent = look.accentDay to look.accentNight,
                ringTrack = trackDay to trackNight,
                badge = look.badge,
                forceNight = when (look.theme) {
                    com.basharat.neet.data.settings.ThemeMode.System -> null
                    com.basharat.neet.data.settings.ThemeMode.Light -> false
                    com.basharat.neet.data.settings.ThemeMode.Dark -> true
                },
            )
        }
    }
}

private enum class WidgetSize { Small, Medium, Large }

/** The progress ring, drawn into a bitmap (Glance has no determinate ring). Light and dark copies, the theme picks one. */
private fun ringBitmap(fraction: Float, sizePx: Int, strokePx: Float, accent: Color, track: Color): android.graphics.Bitmap {
    val bmp = android.graphics.Bitmap.createBitmap(sizePx, sizePx, android.graphics.Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE
        strokeWidth = strokePx
        strokeCap = android.graphics.Paint.Cap.ROUND
    }
    val inset = strokePx / 2f + 0.5f
    val r = android.graphics.RectF(inset, inset, sizePx - inset, sizePx - inset)
    p.color = track.toArgb()
    c.drawArc(r, 0f, 360f, false, p)
    val f = fraction.coerceIn(0f, 1f)
    if (f > 0.001f) {
        p.color = accent.toArgb()
        c.drawArc(r, -90f, 360f * f, false, p)
    }
    return bmp
}

@Composable
private fun TodayWidgetContent(model: WidgetModel, colors: WidgetColors, ink: WidgetInk, rowsGen: Int, appWidgetId: Int, listSlot: WidgetListSlot?) {
    val context = LocalContext.current
    val size = LocalSize.current
    val kind = when {
        size.width < 200.dp || size.height < 150.dp -> WidgetSize.Small
        size.width >= 300.dp && size.height >= 260.dp -> WidgetSize.Large
        else -> WidgetSize.Medium
    }
    val small = kind == WidgetSize.Small
    val fraction = if (model.total == 0) 0f else model.done / model.total
    val ringDp = if (small) 26 else 32
    val dpx = context.resources.displayMetrics.density
    val ringPx = (ringDp * dpx).toInt().coerceAtLeast(8)
    val stroke = (if (small) 3f else 3.5f) * dpx
    val night = (context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
    val useNight = colors.forceNight ?: night
    val ring = ringBitmap(
        fraction, ringPx, stroke,
        if (useNight) colors.ringAccent.second else colors.ringAccent.first,
        if (useNight) colors.ringTrack.second else colors.ringTrack.first,
    )
    val dateText = java.time.LocalDate.now().format(
        java.time.format.DateTimeFormatter.ofPattern(if (small) "EEE d MMM" else "EEE, d MMM", java.util.Locale.getDefault()),
    )
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(colors.surface)
            .cornerRadius(R.dimen.widget_radius)
            .padding(start = if (small) 12.dp else 16.dp, end = 8.dp, top = if (small) 10.dp else 12.dp, bottom = 6.dp),
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = GlanceModifier.defaultWeight().clickable(actionStartActivity<MainActivity>(actionParametersOf(OpenTaskKey to 0L))),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(contentAlignment = Alignment.Center, modifier = GlanceModifier.size(ringDp.dp)) {
                    Image(
                        provider = ImageProvider(ring),
                        contentDescription = context.getString(R.string.widget_count, com.basharat.neet.data.DayProgress.format(model.done), model.total),
                        modifier = GlanceModifier.size(ringDp.dp),
                    )
                    if (colors.badge) {
                        // v0.25.0: the "all done" medal is always there (unticked = invisible), so finishing the day
                        // changes only its checked state and the launcher plays it springing out of the ring.
                        DoneMedal(model.total > 0 && model.openCount == 0, colors)
                    } else if (model.total > 0 && model.openCount == 0) {
                        Image(
                            provider = ImageProvider(R.drawable.ic_widget_tick),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(colors.primary),
                            modifier = GlanceModifier.size((ringDp - 10).dp),
                        )
                    }
                }
                Spacer(GlanceModifier.size(if (small) 8.dp else 10.dp))
                Column {
                    Text(
                        text = context.getString(R.string.widget_title),
                        style = TextStyle(fontWeight = FontWeight.Bold, fontSize = if (small) 15.sp else 17.sp, color = colors.label),
                        maxLines = 1,
                    )
                    val count = context.getString(R.string.widget_count, com.basharat.neet.data.DayProgress.format(model.done), model.total)
                    Text(
                        text = when {
                            model.total == 0 -> dateText
                            small -> count
                            else -> "$dateText · $count"
                        },
                        style = TextStyle(fontSize = if (small) 12.sp else 13.sp, color = colors.secondary),
                        maxLines = 1,
                    )
                }
            }
            // + : the quick-add sheet over the home screen (QuickAddActivity), never the full app.
            Box(
                modifier = GlanceModifier
                    .size(48.dp)
                    .cornerRadius(24.dp)
                    .clickable(actionStartActivity<com.basharat.neet.QuickAddActivity>()),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = GlanceModifier.size(if (small) 32.dp else 36.dp).cornerRadius(18.dp).background(colors.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_widget_plus),
                        contentDescription = context.getString(R.string.add_task),
                        colorFilter = ColorFilter.tint(colors.onPrimary),
                        modifier = GlanceModifier.size(if (small) 18.dp else 20.dp),
                    )
                }
            }
        }
        Spacer(GlanceModifier.height(if (small) 2.dp else 6.dp))
        if (model.rows.isEmpty()) {
            Box(
                modifier = GlanceModifier.fillMaxSize().clickable(actionStartActivity<MainActivity>(actionParametersOf(OpenTaskKey to 0L))),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = context.getString(if (model.total == 0) R.string.widget_empty else R.string.widget_all_done),
                    style = TextStyle(fontSize = 15.sp, color = colors.secondary),
                    maxLines = 2,
                )
            }
        } else {
            // v0.26.1: a real launcher ListView: scrolls, every task and subtask reachable, ticks are broadcasts.
            // Even / odd generations use list a / b (WidgetRowsGen), so a new row order gets fresh rows and no re-used
            // row plays another task's tick or untick.
            // v0.26.2: the nested list carries no adapter; WidgetRenderer sets it on the root RemoteViews (nested
            // setRemoteAdapter fails on some launchers, e.g. ColorOS 15: the list stayed blank).
            listSlot?.spec = WidgetListSlot.Spec(model, ink, small, rowsGen)
            androidx.glance.appwidget.AndroidRemoteViews(
                WidgetList.views(context, appWidgetId, model, ink, small, rowsGen),
                GlanceModifier.fillMaxWidth().defaultWeight(),
            )
        }
    }
}

/**
 * v0.26.0: the order of rows a widget showed last, per widget id (SharedPreferences, so it survives a killed process).
 * When the order changes the generation goes up by one and the rows are drawn in the other structure (see
 * TodayWidgetContent), so no row slot is re-bound to a different task (which would play that task's tick there).
 * A tap on the widget never changes the order while its badge plays (WidgetTicks holds the row), so it is untouched.
 */
internal object WidgetRowsGen {
    private const val PREFS = "widget_rows"

    fun signature(rows: List<WidgetRow>): String = rows.joinToString(",") {
        when (it) {
            is WidgetRow.Plain -> "p${it.id}"
            is WidgetRow.Sub -> "s${it.id}"
            is WidgetRow.Header -> "h${it.id}"
        }
    }

    fun next(context: Context, appWidgetId: Int, signature: String): Int {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val gen = p.getInt("gen_$appWidgetId", 0)
        if (p.getString("sig_$appWidgetId", null) == signature) return gen
        val n = gen + 1
        p.edit().putInt("gen_$appWidgetId", n).putString("sig_$appWidgetId", signature).apply()
        return n
    }

    fun forget(context: Context, appWidgetIds: IntArray) {
        val e = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        appWidgetIds.forEach { e.remove("gen_$it").remove("sig_$it") }
        e.apply()
    }
}

/** v0.25.0: the header's "all done" medal inside the progress ring (our own RemoteViews; not touchable). */
@Composable
private fun DoneMedal(allDone: Boolean, colors: WidgetColors) {
    val context = LocalContext.current
    val rv = android.widget.RemoteViews(context.packageName, R.layout.widget_done_badge)
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
        rv.setCompoundButtonChecked(R.id.widget_done_check, allDone)
        val day = android.content.res.ColorStateList.valueOf(colors.ringAccent.first.toArgb())
        val dark = android.content.res.ColorStateList.valueOf(colors.ringAccent.second.toArgb())
        val (notNight, nightCsl) = when (colors.forceNight) {
            true -> dark to dark
            false -> day to day
            null -> day to dark
        }
        rv.setColorStateList(R.id.widget_done_check, "setButtonTintList", notNight, nightCsl)
    }
    androidx.glance.appwidget.AndroidRemoteViews(rv, GlanceModifier.size(20.dp))
}

/**
 * Circle tap on the widget: write to Room, then redraw every widget right here, inside the broadcast
 * (the app may be frozen again as soon as this returns). v0.14.0: the tap carries the state to set, so a ticked
 * row unticks.
 */
class ToggleTaskAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[TaskIdKey] ?: return
        widgetToggle(context, id, parameters[CheckKey], parameters[ToggleableStateKey] ?: true)
    }
}

/**
 * v0.26.1: a widget tick, from a list row (TodayWidgetReceiver) or an older Glance action. [explicit] = the image
 * circle's state to set; null = badge CheckBox, already flipped by the launcher to [checked].
 */
internal suspend fun widgetToggle(context: Context, id: Long, explicit: Boolean?, checked: Boolean) {
    if (explicit != null) {
        // The v0.14 image circle: store it, then redraw (the circle changes with the redraw).
        AppGraph.get(context).tasks.setDone(id, explicit)
        WidgetRenderer.renderAll(context)
        return
    }
    // v0.25.0 badge mode: the launcher has already flipped the CheckBox and is playing the badge. Keep the row where
    // it is, store it, then redraw on the tick's beat (WidgetTicks).
    val graph = AppGraph.get(context)
    val started = WidgetTicks.clock()
    val batch = WidgetTicks.writes.withLock {
        val before = runCatching { graph.tasks.todayOnce() }.getOrNull().orEmpty()
        val task = before.firstOrNull { it.id == id }
        val top = task?.parentId?.let { p -> before.firstOrNull { it.id == p } } ?: task
        val b = WidgetTicks.begin(top?.id, top?.completedAt != null)
        graph.tasks.setDone(id, checked)
        b
    }
    WidgetTicks.settle(context, batch, started)
}
