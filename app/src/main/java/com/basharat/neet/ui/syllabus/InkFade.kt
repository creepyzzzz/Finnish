package com.basharat.neet.ui.syllabus

import android.content.Context
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.exp
import kotlin.math.max

/**
 * "Ink that fades" (v0.29.0, creative moment #9). A chapter's name in the Syllabus loses ink the longer it goes
 * untouched, like writing left in the sun: crisp when studied in the last day or so, then paler and patchier along a
 * forgetting curve. Ticking any of its columns, or "Revised Today" on the chapter page, re-inks it: fresh ink soaks
 * in from the left with a ragged edge (~1.1 s). Chapters never studied stay plain (nothing to forget yet).
 *
 * Curve ([InkModel.ink]): days since the last touch (newest column tick or revision), after a half-day grace;
 * ink = exp(-days / S), S = (4 + 4 x ticked columns) x (1 + 0.6 x revisions) days, at most 120. So a chapter read once
 * fades in about a week, a fully worked and twice-revised one holds for months.
 *
 * Draw: an AGSL pass on the name's layer (Android 13+): fBm patches + fine specks decide which bits of the letters
 * lose ink first, alpha only (readable floor ~0.32 inside the faded patches), so it suits light and dark. Older Android:
 * a plain alpha fade. Effects > Syllabus > Ink Fades off: plain text. Reduce Motion: the re-ink is instant.
 */
@Immutable
data class Revision(val count: Int, val at: Long, val previousAt: Long)

/** "Revised Today" marks, per chapter id (SharedPreferences "ink": "count,at,previousAt"). Compose-observable. */
object InkStore {
    private const val Prefs = "ink"
    private val map = mutableStateMapOf<String, Revision>()
    private var loaded = false
    private var app: Context? = null

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val c = context.applicationContext
        app = c
        val p = c.getSharedPreferences(Prefs, Context.MODE_PRIVATE)
        for ((k, v) in p.all) {
            val parts = (v as? String)?.split(',') ?: continue
            if (parts.size < 3) continue
            val r = runCatching { Revision(parts[0].toInt(), parts[1].toLong(), parts[2].toLong()) }.getOrNull() ?: continue
            map[k] = r
        }
    }

    fun get(chapterId: String): Revision? = map[chapterId]

    fun revisedToday(chapterId: String, now: Long = System.currentTimeMillis()): Boolean {
        val r = map[chapterId] ?: return false
        return dayOf(r.at) == dayOf(now)
    }

    /** Marks a revision now, or (already revised today) takes today's mark back. */
    fun toggleToday(chapterId: String, now: Long = System.currentTimeMillis()) {
        val r = map[chapterId]
        val next = when {
            r != null && dayOf(r.at) == dayOf(now) ->
                if (r.count <= 1) null else Revision(r.count - 1, r.previousAt, r.previousAt)
            else -> Revision((r?.count ?: 0) + 1, now, r?.at ?: 0L)
        }
        if (next == null) map.remove(chapterId) else map[chapterId] = next
        val p = app?.getSharedPreferences(Prefs, Context.MODE_PRIVATE) ?: return
        p.edit().apply {
            if (next == null) remove(chapterId) else putString(chapterId, "${next.count},${next.at},${next.previousAt}")
        }.apply()
    }

    private fun dayOf(ms: Long): Long =
        java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay()
}

object InkModel {
    private const val DayMs = 86_400_000f

    /** 1 = fresh ink .. 0 = gone. Never-studied chapters are 1. */
    fun ink(row: ChapterRowUi, rev: Revision?, now: Long): Float {
        var last = 0L
        for (t in row.doneAt) if (t != null && t > last) last = t
        if (rev != null && rev.at > last) last = rev.at
        if (last == 0L) return 1f
        val days = (now - last) / DayMs - 0.5f
        if (days <= 0f) return 1f
        val s = ((4f + 4f * row.doneCount) * (1f + 0.6f * (rev?.count ?: 0))).coerceAtMost(120f)
        return exp(-days / max(s, 1f))
    }

    /** A word for the chapter page. */
    fun word(ink: Float): String = when {
        ink > 0.85f -> "Fresh"
        ink > 0.55f -> "Fading"
        ink > 0.3f -> "Faint"
        else -> "Almost gone"
    }
}

/**
 * Fades this text's ink to [ink] (1 = untouched). When [ink] rises (a tick or a revision) fresh ink soaks in from the
 * left. [seed] keeps each chapter's patches its own.
 */
@Composable
fun Modifier.inkFade(ink: Float, seed: Int, animate: Boolean): Modifier {
    val target = ink.coerceIn(0f, 1f)
    val shown = remember { floatArrayOf(target) } // the level drawn before the latest rise
    val flow = remember { Animatable(1f) }
    val from = remember { floatArrayOf(target) }
    LaunchedEffect(target) {
        val before = shown[0]
        shown[0] = target
        if (animate && target - before > 0.06f) {
            from[0] = before
            flow.snapTo(0f)
            flow.animateTo(1f, tween(1100, easing = LinearEasing))
        } else {
            from[0] = target
            flow.snapTo(1f)
        }
    }
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        return graphicsLayer { alpha = 0.42f + 0.58f * (if (flow.value < 1f) 1f else target) }
    }
    val shader = remember { InkShader.create() } ?: return graphicsLayer { alpha = 0.42f + 0.58f * target }
    val dp = LocalDensity.current.density
    return graphicsLayer {
        val f = flow.value
        renderEffect = if (target > 0.97f && f >= 1f) null else InkShader.effect(shader, size.width, size.height, dp, target, from[0], f, seed)
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private object InkShader {
    fun create(): RuntimeShader? = runCatching { RuntimeShader(Source) }.getOrNull()

    fun effect(shader: RuntimeShader, w: Float, h: Float, dp: Float, ink: Float, from: Float, flow: Float, seed: Int): androidx.compose.ui.graphics.RenderEffect? {
        if (w < 1f || h < 1f) return null
        shader.setFloatUniform("size", w, h)
        shader.setFloatUniform("dp", dp)
        shader.setFloatUniform("ink", ink)
        shader.setFloatUniform("from", from)
        shader.setFloatUniform("flow", flow)
        shader.setFloatUniform("seed", ((seed and 0xffff) % 997).toFloat() * 0.37f)
        return RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
    }

    private const val Source = """
uniform shader content;
uniform float2 size;
uniform float dp;
uniform float ink;
uniform float from;
uniform float flow;
uniform float seed;

float hash(float2 p) {
    p = fract(p * float2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float noise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    float2 u = f * f * (3.0 - 2.0 * f);
    float a = hash(i);
    float b = hash(i + float2(1.0, 0.0));
    float c = hash(i + float2(0.0, 1.0));
    float d = hash(i + float2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float fbm(float2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 4; i++) {
        v += a * noise(p);
        p = p * 2.03 + float2(17.1, 9.2);
        a *= 0.5;
    }
    return v;
}

half4 main(float2 p) {
    half4 c = content.eval(p);
    if (c.a <= 0.0) return c;
    float2 q = p / (dp * 9.0) + float2(seed, seed * 1.7);
    float n = fbm(q);
    float speck = noise(p / (dp * 1.3) + float2(seed * 3.1, seed));
    float level = ink;
    if (flow < 1.0) {
        // Fresh ink soaks in from the left with a ragged front.
        float x = p.x / size.x + (n - 0.5) * 0.35;
        float front = flow * 1.5 - 0.2;
        float wet = 1.0 - smoothstep(front - 0.08, front + 0.08, x);
        level = mix(from, 1.0, wet);
    }
    float fade = clamp(1.0 - level, 0.0, 1.0);
    // Patches with low noise lose ink first; specks break up the strokes a little.
    float grain = n * 0.82 + speck * 0.18;
    float keep = smoothstep(fade * 1.15 - 0.18, fade * 1.15 + 0.12, grain);
    float a = mix(0.32, 1.0, keep);
    a = mix(1.0, a, clamp(fade * 1.8, 0.0, 1.0));
    // And everything a touch lighter overall as it fades.
    a *= 1.0 - 0.25 * fade;
    return c * half(a);
}
"""
}
