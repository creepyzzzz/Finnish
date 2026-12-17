package com.basharat.neet.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import com.basharat.neet.R
import ui.feice.mochi.anim.mochiReduceMotion

/**
 * v0.23.0: the streak's flame is Apple's fire emoji (U+1F525, Apple Color Emoji 160 px, `res/drawable-nodpi/emoji_fire.webp`,
 * see NOTICE) instead of the orange SF symbol.
 *
 * - [lit] false (no streak) = the same flame, greyed and quiet (no colour, low opacity).
 * - Optical alignment: the emoji fills its box top to bottom and its weight sits low (centroid at 59 % of the height),
 *   so it is drawn [StreakFlameDefaults.Lift] of its size higher than the row centre, which puts the bulb of the flame
 *   on the digits' visual middle. Size it about 1.1x the cap-to-baseline of the text beside it.
 * - [days]: when the streak goes UP while the flame is on screen it does one small breath (scale 1 -> 1.16 -> 1 from
 *   the base, a soft spring). Never constant, never on first show, never under Reduce Motion.
 * - [pop]: an outside clock (0..1, read in the draw phase only) for a scripted pop, e.g. the day-turn roll.
 */
@Composable
fun StreakFlame(
    size: Dp,
    lit: Boolean,
    modifier: Modifier = Modifier,
    days: Int = -1,
    pop: (() -> Float)? = null,
) {
    val reduce = mochiReduceMotion()
    val breath = remember { Animatable(0f) }
    val last = remember { intArrayOf(days) }
    LaunchedEffect(days) {
        val before = last[0]
        last[0] = days
        if (!reduce && before >= 0 && days > before) {
            breath.snapTo(0f)
            breath.animateTo(1f, tween(140))
            breath.animateTo(0f, spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessMediumLow))
        }
    }
    val filter = remember(lit) { if (lit) null else ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }) }
    Image(
        painter = painterResource(R.drawable.emoji_fire),
        contentDescription = null,
        colorFilter = filter,
        modifier = modifier
            .size(size)
            .graphicsLayer {
                translationY = -size.toPx() * StreakFlameDefaults.Lift
                val k = breath.value + (pop?.invoke() ?: 0f)
                val sc = 1f + 0.16f * k
                scaleX = sc
                scaleY = sc
                transformOrigin = TransformOrigin(0.5f, 0.92f)
                alpha = if (lit) 1f else StreakFlameDefaults.UnlitAlpha
            },
    )
}

object StreakFlameDefaults {
    /** Upward nudge as a fraction of the flame's size (its visual centre sits 9 % below the box centre). */
    const val Lift = 0.06f

    /** Opacity of the greyed flame when there is no streak. */
    const val UnlitAlpha = 0.38f

    /** One bump 0 -> 1 -> 0 over [forMs] starting at [from] (ms clock); used by the day-turn roll. */
    fun bump(t: Float, from: Float, forMs: Float = 360f): Float {
        val x = ((t - from) / forMs)
        if (x <= 0f || x >= 1f) return 0f
        // fast rise (first 30 %), soft fall
        return if (x < 0.3f) {
            val u = x / 0.3f
            u * u * (3f - 2f * u)
        } else {
            val u = (x - 0.3f) / 0.7f
            1f - u * u * (3f - 2f * u)
        }
    }
}
