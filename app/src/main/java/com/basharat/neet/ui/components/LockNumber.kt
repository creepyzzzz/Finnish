package com.basharat.neet.ui.components

import android.graphics.BlurMaskFilter
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.basharat.neet.R
import kotlin.math.floor
import kotlin.math.max

/**
 * The celebration's big "100%" (v0.13.0), set like the iOS 16+ lock-screen clock: very tall, condensed numerals.
 * Font: SF Pro (variable) instanced at width 40 (between Compressed 47 and the axis minimum 30) and weight 440, subset to
 * the digits and % (`res/font/sf_lock_digits.ttf`, ~5 KB, personal use like the other SF cuts). The strokes get a hair
 * of round-joined outline (1.1 % of the size) so the corners read soft, like the lock screen's.
 *
 * Solid: one opaque fill in [color] (the caller passes the subject colour in light mode, white in dark), with a very
 * soft contact shadow for a touch of depth. No glass, no gradient. Odometer roll from [from] to 100; the hundreds
 * column opens from zero width as the "1" arrives, so "88" is centred and "100" ends centred.
 */
@Composable
fun LockPercent(
    progress: () -> Float, // 0..1 roll, eased here
    visible: () -> Float, // 0..1
    color: Color,
    dark: Boolean,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 156.sp,
    from: Int = 88,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val typeface = remember { runCatching { context.resources.getFont(R.font.sf_lock_digits) }.getOrDefault(Typeface.DEFAULT) }
    BoxWithConstraints(modifier) {
        val maxW = with(density) { maxWidth.toPx() }
        val g = remember(typeface) { LockGlyphs(typeface) }
        val margin = with(density) { 8.dp.toPx() }
        g.measure(with(density) { fontSize.toPx() }, margin)
        if (g.fullW > maxW && maxW > 0f) g.measure(g.size * maxW / g.fullW * 0.98f, margin)
        val fill = color.toArgb()
        val shadow = (if (dark) Color.Black.copy(alpha = 0.45f) else color.copy(alpha = 0.22f)).toArgb()
        Spacer(
            Modifier
                .size(with(density) { g.fullW.toDp() }, with(density) { g.fullH.toDp() })
                .drawBehind {
                    val a = visible().coerceIn(0f, 1f)
                    if (a <= 0.003f) return@drawBehind
                    val p = progress().coerceIn(0f, 1f)
                    val e = 1f - (1f - p) * (1f - p) * (1f - p)
                    val value = from + (100 - from) * e
                    drawIntoCanvas { c ->
                        val n = c.nativeCanvas
                        // Contact shadow: soft, slightly below, very faint.
                        g.shadow.color = shadow
                        g.shadow.alpha = (android.graphics.Color.alpha(shadow) * a).toInt()
                        n.save()
                        n.translate(0f, g.size * 0.018f)
                        g.draw(n, value, g.shadow)
                        n.restore()
                        g.fill.color = fill
                        g.fill.alpha = (255 * a).toInt()
                        g.draw(n, value, g.fill)
                    }
                },
        )
    }
}

private class LockGlyphs(typeface: Typeface) {
    val fill = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        this.typeface = typeface
        fontFeatureSettings = "'tnum'"
        style = Paint.Style.FILL_AND_STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        textAlign = Paint.Align.CENTER
    }
    val shadow = Paint(fill)
    var size = 0f
        private set
    var fullW = 0f
        private set
    var fullH = 0f
        private set
    private var margin = 0f
    private var colAdv = 0f
    private var pctSize = 0f
    private var pctAdv = 0f
    private var pctGap = 0f
    private var capH = 0f
    private var baseline = 0f

    fun measure(fontPx: Float, margin: Float) {
        if (fontPx == size && margin == this.margin) return
        size = fontPx
        this.margin = margin
        fill.textSize = fontPx
        fill.strokeWidth = fontPx * 0.011f
        colAdv = fill.measureText("0") - fontPx * 0.01f
        pctSize = fontPx * 0.5f
        val saved = fill.textSize
        fill.textSize = pctSize
        pctAdv = fill.measureText("%")
        fill.textSize = saved
        pctGap = fontPx * 0.035f
        capH = fontPx * 0.7046f // SF Pro cap height (1443 / 2048)
        shadow.textSize = fontPx
        shadow.strokeWidth = fill.strokeWidth
        shadow.maskFilter = BlurMaskFilter(max(1f, fontPx * 0.04f), BlurMaskFilter.Blur.NORMAL)
        val m = max(margin, fontPx * 0.08f)
        this.margin = m
        fullW = m * 2f + colAdv * 3f + pctGap + pctAdv
        fullH = m * 2f + capH
        baseline = m + capH
    }

    fun draw(c: android.graphics.Canvas, value: Float, p: Paint) {
        val v = value.coerceIn(0f, 100f)
        val tensFloor = floor(v / 10f)
        val carry1 = (v - tensFloor * 10f - 9f).coerceIn(0f, 1f)
        val tens = tensFloor + carry1
        val carry2 = if (tensFloor.toInt() % 10 == 9) carry1 else 0f
        val hundreds = floor(v / 100f) + carry2
        val open = smooth(hundreds.coerceIn(0f, 1f))
        val contentW = colAdv * (2f + open) + pctGap + pctAdv
        var x = (fullW - contentW) / 2f
        val lineH = capH * 1.25f
        val save = c.save()
        c.clipRect(0f, margin * 0.2f, fullW, fullH - margin * 0.2f)
        if (open > 0.001f) column(c, hundreds, x + colAdv * (open - 1f) * 0.5f, lineH, p, blankZero = true)
        x += colAdv * open
        column(c, tens, x, lineH, p, blankZero = false)
        x += colAdv
        column(c, v, x, lineH, p, blankZero = false)
        x += colAdv + pctGap
        val savedSize = p.textSize
        val savedStroke = p.strokeWidth
        p.textSize = pctSize
        p.strokeWidth = savedStroke * 0.5f
        p.textAlign = Paint.Align.LEFT
        c.drawText("%", x, baseline, p)
        p.textAlign = Paint.Align.CENTER
        p.textSize = savedSize
        p.strokeWidth = savedStroke
        c.restoreToCount(save)
    }

    private fun column(c: android.graphics.Canvas, value: Float, x: Float, lineH: Float, p: Paint, blankZero: Boolean) {
        val base = floor(value)
        val f = value - base
        val d0 = (base.toInt() % 10 + 10) % 10
        val d1 = (d0 + 1) % 10
        val a0 = p.alpha
        if (!(blankZero && d0 == 0)) {
            p.alpha = (a0 * (1f - f * 0.6f)).toInt()
            c.drawText(Digits[d0], x + colAdv / 2f, baseline - f * lineH, p)
        }
        if (f > 0.001f && !(blankZero && d1 == 0)) {
            p.alpha = (a0 * (0.4f + 0.6f * f)).toInt()
            c.drawText(Digits[d1], x + colAdv / 2f, baseline + (1f - f) * lineH, p)
        }
        p.alpha = a0
    }

    private fun smooth(x: Float): Float { val t = x.coerceIn(0f, 1f); return t * t * (3f - 2f * t) }

    companion object {
        val Digits = Array(10) { it.toString() }
    }
}
