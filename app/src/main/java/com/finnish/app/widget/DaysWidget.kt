package com.finnish.app.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import com.finnish.app.AppGraph
import com.finnish.app.MainActivity
import com.finnish.app.R
import com.finnish.app.data.settings.ThemeMode
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * v0.34.0 "Days" widget: one square per day from the day after Re-NEET 2026 (22 Jun 2026) to Exam Day, like a
 * GitHub contribution graph. Visual only, no text: days gone are filled (Done), days ahead are empty (To go),
 * today glows, Exam Day is a ring. Drawn into a bitmap (light + dark copies; layout / layout-night pick one when
 * the theme is System). Redrawn with the Today widget (WidgetRenderer.renderAll: midnight, app writes, app open).
 */
class DaysWidgetReceiver : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) = renderAsync(context)
    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) = renderAsync(context)
    override fun onEnabled(context: Context) = DayChangeReceiver.scheduleMidnight(context)

    private fun renderAsync(context: Context) {
        val pending = goAsync()
        TodayWidgetReceiver.scope.launch {
            try { DaysWidget.renderAll(context) } finally { pending.finish() }
        }
    }
}

object DaysWidget {
    /** The day after the NEET (UG) 2026 re-examination (21 Jun 2026). */
    val Start: LocalDate = LocalDate.of(2026, 6, 22)

    /**
     * v0.44.4: what each widget last showed (size, day, exam day, look). The Today widget redraw after every task change
     * called this too, so every tick re-drew two full-size grid bitmaps and sent them to the launcher although the grid
     * only changes once a day. App-driven redraws now skip an unchanged widget; the launcher's own requests
     * ([force], onUpdate / resize) always redraw.
     */
    private val shown = java.util.concurrent.ConcurrentHashMap<Int, String>()

    fun renderAll(context: Context, force: Boolean = true) {
        val app = context.applicationContext
        val manager = AppWidgetManager.getInstance(app) ?: return
        val ids = manager.getAppWidgetIds(ComponentName(app, DaysWidgetReceiver::class.java))
        if (ids.isEmpty()) return
        val s = runCatching { AppGraph.get(app).settingsController.current }.getOrNull() ?: com.finnish.app.data.settings.AppSettings()
        val look = runCatching { WidgetLook.from(s) }.getOrDefault(WidgetLook.Default)
        val exam = LocalDate.ofEpochDay(s.examDay.toLong())
        val today = LocalDate.now()
        val density = app.resources.displayMetrics.density
        for (id in ids) {
            runCatching {
                val o = manager.getAppWidgetOptions(id)
                val wDp = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 0 } ?: 250
                val hDp = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).takeIf { it > 0 } ?: 110
                var scale = density
                val longest = max(wDp, hDp) * scale
                if (longest > 1100f) scale *= 1100f / longest
                val w = (wDp * scale).toInt().coerceAtLeast(40)
                val h = (hDp * scale).toInt().coerceAtLeast(40)
                val sig = "$w x $h $today $exam $look"
                if (!force && shown[id] == sig) return@runCatching
                val radius = 24f * scale
                val day = draw(w, h, radius, today, exam, Palette.light(look.accentDay.toArgb()))
                val night = draw(w, h, radius, today, exam, Palette.dark(look.accentNight.toArgb()))
                val (d, n) = when (look.theme) {
                    ThemeMode.System -> day to night
                    ThemeMode.Light -> day to day
                    ThemeMode.Dark -> night to night
                }
                val views = RemoteViews(app.packageName, R.layout.widget_days)
                views.setImageViewBitmap(R.id.days_day, d)
                views.setImageViewBitmap(R.id.days_night, n)
                val open = android.app.PendingIntent.getActivity(
                    app, 7, Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
                )
                views.setOnClickPendingIntent(R.id.days_root, open)
                manager.updateAppWidget(id, views)
                shown[id] = sig
            }
        }
    }

    internal class Palette(val surface: Int, val done: Int, val togo: Int, val accent: Int) {
        companion object {
            fun light(accent: Int) = Palette(0xFFFFFFFF.toInt(), withAlpha(accent, 0.85f), 0x1F3C3C43, accent)
            fun dark(accent: Int) = Palette(0xFF1C1C1E.toInt(), withAlpha(accent, 0.85f), 0x2EEBEBF5, accent)
            private fun withAlpha(c: Int, a: Float) = ((255 * a).toInt() shl 24) or (c and 0xFFFFFF)
        }
    }

    /** Best grid for the box: rows r, columns ceil(n / r), filled column by column (top to bottom) like GitHub. */
    internal fun grid(n: Int, w: Float, h: Float): Triple<Int, Int, Float> {
        var best = Triple(1, n, 0f)
        for (r in 1..n) {
            val c = ceil(n / r.toFloat()).toInt()
            val cell = min(w / c, h / r)
            if (cell > best.third) best = Triple(r, c, cell)
        }
        return best
    }

    internal fun draw(w: Int, h: Int, radius: Float, today: LocalDate, exam: LocalDate, p: Palette): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = p.surface
        cv.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), radius, radius, paint)
        val total = (exam.toEpochDay() - Start.toEpochDay() + 1).toInt()
        if (total <= 0) return bmp
        val pad = min(w, h) * 0.12f
        val (rows, cols, cell) = grid(total, w - 2 * pad, h - 2 * pad)
        val gap = cell * 0.22f
        val sq = cell - gap
        val r = sq * 0.28f
        val gridW = cols * cell - gap
        val gridH = rows * cell - gap
        val x0 = (w - gridW) / 2f
        val y0 = (h - gridH) / 2f
        val todayIdx = (today.toEpochDay() - Start.toEpochDay()).toInt()
        for (i in 0 until total) {
            val col = i / rows
            val row = i % rows
            val x = x0 + col * cell
            val y = y0 + row * cell
            val rect = RectF(x, y, x + sq, y + sq)
            paint.style = Paint.Style.FILL
            when {
                i < todayIdx -> { paint.color = p.done; cv.drawRoundRect(rect, r, r, paint) }
                i == todayIdx -> {
                    paint.color = p.accent
                    val g = sq * 0.18f
                    paint.alpha = 70
                    cv.drawRoundRect(RectF(x - g, y - g, x + sq + g, y + sq + g), r + g, r + g, paint)
                    paint.alpha = 255
                    cv.drawRoundRect(rect, r, r, paint)
                }
                i == total - 1 -> {
                    paint.color = p.togo
                    cv.drawRoundRect(rect, r, r, paint)
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = max(1.5f, sq * 0.16f)
                    paint.color = p.accent
                    val k = paint.strokeWidth / 2f
                    cv.drawRoundRect(RectF(x + k, y + k, x + sq - k, y + sq - k), r, r, paint)
                }
                else -> { paint.color = p.togo; cv.drawRoundRect(rect, r, r, paint) }
            }
        }
        return bmp
    }
}
