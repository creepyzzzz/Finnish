package com.basharat.neet.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.basharat.neet.ui.icons.SFIcon
import ui.feice.mochi.anim.mochiReduceMotion

/** What each tab's icon does when it becomes selected. */
enum class TabIconKind { Today, Syllabus, Settings }

/**
 * One spring per tab, 0 -> 1, restarted when that tab becomes selected. The icons read it only in the draw phase
 * (graphicsLayer / drawWithContent), so whichever copy of the icon Mochi's tab bar is drawing (settled, cross-fading,
 * or the collapsed circle while shrunk on scroll) plays the same frame and nothing recomposes per frame.
 */
@Stable
class TabIconMotion(count: Int) {
    internal val progress = List(count) { Animatable(1f) }
}

/** Plays the selected tab's micro-animation; spring stiffness follows the animation-speed setting; snaps under reduce motion. */
@Composable
fun DriveTabIconMotion(motion: TabIconMotion, selected: Int, speed: Float) {
    val reduce = mochiReduceMotion()
    val last = remember { intArrayOf(selected) }
    LaunchedEffect(selected, reduce) {
        val p = motion.progress.getOrNull(selected) ?: return@LaunchedEffect
        if (last[0] == selected) return@LaunchedEffect // first composition or reduce toggled: stay at rest
        last[0] = selected
        if (reduce) {
            p.snapTo(1f)
        } else {
            p.snapTo(0f)
            p.animateTo(1f, spring(dampingRatio = 0.52f, stiffness = 240f * speed * speed, visibilityThreshold = 0.002f))
        }
    }
}

/**
 * The selected tab symbol with its micro-animation:
 * - Today: the checklist "writes" itself in reading order (a soft wipe) while it pops, so the ticks draw in.
 * - Syllabus: the book swings open around its spine (a page-flip turn in 3D, with a touch of overshoot).
 * - Settings: the gear turns a quarter and settles with a little spring wobble.
 */
@Composable
fun AnimatedTabIcon(kind: TabIconKind, icon: ImageVector, tint: Color, motion: TabIconMotion, index: Int) {
    val p = motion.progress[index]
    // v0.13.0: draw-phase transforms only (no graphicsLayer, so no extra render layer inside Mochi's tab bar, its glass
    // or its collapsed circle). At rest (p = 1) every branch draws the plain symbol untouched.
    val m = Modifier.size(24.dp).drawWithContent {
        val v = p.value
        if (abs(v - 1f) < 0.001f) {
            drawContent()
            return@drawWithContent
        }
        when (kind) {
            TabIconKind.Today -> {
                val s = 0.82f + 0.18f * v
                scale(s, s) {
                    val w = size.width * (0.12f + 0.88f * v.coerceIn(0f, 1.2f))
                    if (layoutDirection == LayoutDirection.Rtl) {
                        clipRect(left = size.width - w) { this@drawWithContent.drawContent() }
                    } else {
                        clipRect(right = w) { this@drawWithContent.drawContent() }
                    }
                }
            }
            TabIconKind.Syllabus -> {
                // The book swings open around its spine: a flat page-turn (horizontal squash = cos of the swing).
                val s = 0.9f + 0.1f * v
                val turn = cos(((1f - v) * 80f) * (PI.toFloat() / 180f)).coerceAtLeast(0.05f)
                scale(s * turn, s) { this@drawWithContent.drawContent() }
            }
            TabIconKind.Settings -> rotate((1f - v) * -90f) { this@drawWithContent.drawContent() }
        }
    }
    Box(m, contentAlignment = Alignment.Center) { SFIcon(icon, tint = tint, size = 24.dp) }
}
