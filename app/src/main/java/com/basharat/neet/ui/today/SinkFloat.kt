package com.basharat.neet.ui.today

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/**
 * "Sink and float" (v0.30.0, creative moment #12).
 *
 * Sink: Today's ··· > Carry Over copies the unfinished tasks to tomorrow; each of those rows dips under the surface
 * (down ~12 dp, a little faded) with a few bubbles rising off it, then comes back up (the task itself stays on today;
 * its copy went under to tomorrow). Rows go in turn, 70 ms apart. 1.2 s each.
 *
 * Float: the first time Today shows on a day, tasks that were planned on an earlier day (a carried-over copy, or one
 * added ahead for today) rise into the list from just below with a soft overshoot, dripping three drops as they
 * surface. Once per day (SharedPreferences "sinkfloat" lastFloatDay), 80 ms apart, starting 600 ms after Today shows.
 *
 * Effects > New Day > Sink & Float; Reduce Motion: neither.
 */
@Stable
class SinkFloatState {
    var enabled = false
    /** Bumped by [sink]; rows read their own start time. */
    internal var sinkGen by mutableIntStateOf(0)
    internal val sinkStart = HashMap<Long, Long>()
    /** The day the float is armed for (epoch day), and when it starts (nanoTime). Plain fields, set in composition. */
    internal var floatDay = -1L
    internal var floatStart = 0L
    internal val floated = HashSet<Long>()

    fun sink(ids: List<Long>) {
        if (!enabled || ids.isEmpty()) return
        val now = System.nanoTime()
        ids.forEachIndexed { i, id -> sinkStart[id] = now + i * 70_000_000L }
        sinkGen++
    }

    /** Arms today's float once per day (call while composing Today). */
    fun arm(context: Context, today: Long) {
        if (!enabled || today <= 0L || floatDay == today) return
        val p = context.applicationContext.getSharedPreferences("sinkfloat", Context.MODE_PRIVATE)
        if (p.getLong("lastFloatDay", 0L) == today) { floatDay = -2L; return }
        p.edit().putLong("lastFloatDay", today).apply()
        floatDay = today
        floatStart = System.nanoTime() + 600_000_000L
        floated.clear()
    }

    internal companion object {
        const val SinkS = 1.2f
        const val FloatS = 1.0f
    }
}

@Composable
fun rememberSinkFloat(): SinkFloatState = remember { SinkFloatState() }

/**
 * Sink / float motion for one task row. [planned] = planned on an earlier day; [order] = its place among today's
 * planned rows (for the stagger); [today] = Today's epoch day.
 */
@Composable
fun Modifier.sinkFloat(state: SinkFloatState, id: Long, planned: Boolean, order: Int, today: Long): Modifier {
    if (!state.enabled) return this
    val tint = ui.feice.mochi.theme.MochiTheme.colorScheme.primary
    @Suppress("UNUSED_VARIABLE") val gen = state.sinkGen
    val sinkAt = state.sinkStart[id]
    val floatAt = if (planned && state.floatDay == today && id !in state.floated) state.floatStart + order * 80_000_000L else null
    if (sinkAt == null && floatAt == null) return this
    var t by remember(id) { mutableFloatStateOf(if (floatAt != null) -1f else 0f) }
    val mode = if (sinkAt != null) 1 else 2
    LaunchedEffect(id, sinkAt, floatAt) {
        val start = sinkAt ?: floatAt ?: return@LaunchedEffect
        val dur = if (mode == 1) SinkFloatState.SinkS else SinkFloatState.FloatS
        while (true) {
            val now = withFrameNanos { System.nanoTime() }
            val e = (now - start) / 1e9f
            t = if (e < 0f) -1f else (e / dur).coerceAtMost(1f)
            if (e >= dur) break
        }
        if (mode == 1) state.sinkStart.remove(id) else state.floated += id
        t = 1f
    }
    val seed = (id % 997).toInt()
    return this
        .graphicsLayer {
            val v = t
            if (mode == 1) {
                // Down quickly, back up slowly.
                val dip = when {
                    v <= 0f || v >= 1f -> 0f
                    v < 0.35f -> easeOut(v / 0.35f)
                    else -> 1f - easeInOut((v - 0.35f) / 0.65f)
                }
                translationY = dip * 12.dp.toPx()
                alpha = 1f - 0.45f * dip
            } else {
                // Rises from below with a small overshoot; hidden until it starts.
                val p = if (v < 0f) 0f else v
                translationY = (1f - easeOutBack(p)) * 18.dp.toPx()
                alpha = (p / 0.4f).coerceIn(0f, 1f)
            }
        }
        .drawWithContent {
            drawContent()
            val v = t
            if (v <= 0f || v >= 1f) return@drawWithContent
            if (mode == 1) {
                // Bubbles leave the row as it goes under, rising and fading.
                for (k in 0 until 5) {
                    val start = 0.08f + k * 0.07f
                    val life = ((v - start) / 0.55f)
                    if (life <= 0f || life >= 1f) continue
                    val x = size.width * (0.12f + ((seed * 37 + k * 211) % 76) / 100f) + sin(life * 6f + k) * 3.dp.toPx()
                    val y = size.height * 0.8f - life * (size.height * 0.6f + 22.dp.toPx())
                    val r = (1.6f + (k % 3) * 0.7f).dp.toPx()
                    drawCircle(tint, r, Offset(x, y), alpha = 0.55f * (1f - life), style = Stroke(1.dp.toPx()))
                }
            } else {
                // Three drops fall off it as it surfaces.
                for (k in 0 until 3) {
                    val start = 0.3f + k * 0.12f
                    val life = ((v - start) / 0.45f)
                    if (life <= 0f || life >= 1f) continue
                    val x = size.width * (0.18f + ((seed * 53 + k * 271) % 64) / 100f)
                    val y = size.height - 2.dp.toPx() + life * life * 14.dp.toPx()
                    drawCircle(tint, (1.8f - k * 0.3f).dp.toPx(), Offset(x, y), alpha = 0.6f * (1f - life))
                }
            }
        }
}

private fun easeOut(x: Float): Float = 1f - (1f - x) * (1f - x)
private fun easeInOut(x: Float): Float = (0.5f - 0.5f * kotlin.math.cos(PI.toFloat() * x.coerceIn(0f, 1f)))
private fun easeOutBack(x: Float): Float {
    val c1 = 1.4f
    val c3 = c1 + 1f
    val y = x - 1f
    return 1f + c3 * y * y * y + c1 * y * y
}
