package com.finnish.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * v0.44.4 "Page calm": while a Mochi overlay (a ··· menu, a sheet) is on screen, the page's idle animations under it
 * (the Syllabus pond and its koi) hold still.
 *
 * Why: in the Liquid Glass style a menu or sheet samples the whole page behind it. A page that redraws every frame
 * (the pond) makes the glass re-record and re-render the page every frame too, for as long as the overlay is up:
 * measured on a Limrun emulator, Syllabus frames went from ~28 ms to ~150 ms with the ··· menu or Edit Columns open
 * and the device stayed busy until it closed. With the pond held, an open menu or sheet costs no frames at all.
 * The pond picks up where it stopped [Tail] ms after the overlay has gone (its close animation is over by then).
 */
object PageCalm {
    private var holds by mutableIntStateOf(0)

    /** True while any overlay asks the page to hold still. Snapshot state: read it inside snapshotFlow / draw. */
    val calm: Boolean get() = holds > 0

    internal fun acquire() { holds++ }
    internal fun release() { if (holds > 0) holds-- }

    /** Base close-animation allowance; the pond waits this long after the overlay is gone. */
    const val Tail = 650L
}

/** Holds [PageCalm] while [active] is true, and for [PageCalm.Tail] ms after it turns false. */
@Composable
fun CalmWhile(active: Boolean) {
    var held by remember { mutableStateOf(false) }
    LaunchedEffect(active) {
        if (active) {
            if (!held) { PageCalm.acquire(); held = true }
        } else if (held) {
            delay(PageCalm.Tail)
            PageCalm.release()
            held = false
        }
    }
    DisposableEffect(Unit) { onDispose { if (held) { PageCalm.release(); held = false } } }
}

/**
 * v0.44.4 "Glass still": while [PageCalm] holds (a ··· menu or a sheet is up), this part of the page is drawn from a
 * picture taken once instead of live.
 *
 * Why: the in-page Liquid Glass (the Syllabus subject pills and the progress-bar trough) are lens/blur effects. A menu
 * or sheet in the Liquid Glass style samples the page behind it, so every frame of its open/close animation re-ran
 * every in-page glass effect inside its own backdrop: 70-90 ms per frame in the graphics step on the emulator (menu
 * p90 ~150 ms, Edit Columns sheet median 93 ms, half its frames janky). Nothing under a menu moves (the pond is held
 * by PageCalm too), so a still picture looks identical and costs one bitmap draw. Live drawing resumes when the
 * overlay's close is over. [enabled] = false (Solid style) leaves the draw untouched.
 */
@Composable
fun Modifier.stillWhileCalm(enabled: Boolean = true): Modifier {
    if (!enabled) return this
    val layer = rememberGraphicsLayer()
    var still by remember { mutableStateOf<ImageBitmap?>(null) }
    val calm = PageCalm.calm
    LaunchedEffect(calm) {
        if (calm) {
            withFrameNanos { } // the layer holds the latest live frame
            still = runCatching { layer.toImageBitmap() }.getOrNull()
        } else {
            still = null
        }
    }
    return drawWithContent {
        // Glass shadows reach a little outside the bounds, so the picture is taken with a margin around them.
        val o = 12.dp.roundToPx()
        val pic = still
        if (pic != null && pic.width == size.width.toInt() + 2 * o) {
            drawImage(pic, topLeft = androidx.compose.ui.geometry.Offset(-o.toFloat(), -o.toFloat()))
        } else {
            layer.record(IntSize(size.width.toInt() + 2 * o, size.height.toInt() + 2 * o)) {
                translate(o.toFloat(), o.toFloat()) { this@drawWithContent.drawContent() }
            }
            translate(-o.toFloat(), -o.toFloat()) { drawLayer(layer) }
        }
    }
}
