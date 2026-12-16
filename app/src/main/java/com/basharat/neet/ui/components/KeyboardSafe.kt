// rememberFieldBringer is adapted from Mochi Compose's TextFieldParts.kt (Apache-2.0, (c) mochi-compose contributors):
// the same "lift the whole field above the keyboard, on the keyboard's own clock" logic, with an extra bottom margin
// (our keyboard toolbar floats above the keyboard).
// SPDX-License-Identifier: Apache-2.0

package com.basharat.neet.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * v0.14.0 keyboard fix (Today: swipe a task left > Subtask > tap the field: the keyboard opened and closed again).
 *
 * Root cause: MochiLazyLargeTitleScaffold hides the keyboard whenever its list "is scrolling" while the IME is
 * visible (iOS keyboardDismissMode = onDrag). It reads `LazyListState.isScrollInProgress`, which is ALSO true for a
 * programmatic scroll. When the field sat lower than the keyboard's top, opening the keyboard made the field (and
 * our bringIntoView, and BasicTextField's own focus reveal) scroll the list to lift it, that scroll counted as
 * "scrolling", and Mochi hid the keyboard at once. The field kept focus, so the next tap showed the keyboard and
 * the same lift hid it again. A field already above the keyboard needed no scroll, so it worked.
 *
 * Fix: [KeepKeyboardOnAutoScroll] gives the scaffold a keyboard controller whose hide() only acts while a finger is
 * on the page (a real drag still dismisses the keyboard, as on iOS); programmatic scrolls no longer do. show() and
 * every other path (focus loss, Done) are untouched. [rememberFieldBringer] then lifts the whole field (plus the
 * keyboard toolbar's height) above the keyboard on the keyboard's own animation clock.
 */
@Composable
fun KeepKeyboardOnAutoScroll(content: @Composable () -> Unit) {
    val real = LocalSoftwareKeyboardController.current
    val touching = remember { IntArray(1) }
    val guarded = remember(real) {
        object : SoftwareKeyboardController {
            override fun show() {
                real?.show()
            }

            override fun hide() {
                if (touching[0] > 0) real?.hide()
            }
        }
    }
    Box(
        Modifier.pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                touching[0] = 1
                try {
                    do {
                        val e = awaitPointerEvent(PointerEventPass.Initial)
                    } while (e.changes.any { it.pressed })
                } finally {
                    touching[0] = 0
                }
            }
        },
    ) {
        CompositionLocalProvider(LocalSoftwareKeyboardController provides guarded, content = content)
    }
}

class FieldBringer {
    val requester = BringIntoViewRequester()
    var size = IntSize.Zero
}

@OptIn(ExperimentalFoundationApi::class)
fun Modifier.fieldBringer(b: FieldBringer): Modifier = bringIntoViewRequester(b.requester).onSizeChanged { b.size = it }

/**
 * While [focused]: every frame of the keyboard animation, asks the scroll container to show the field + [margin] +
 * the part of the keyboard still to rise, so the scroll and the keyboard start and end together (Mochi's approach).
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun rememberFieldBringer(focused: Boolean, margin: Dp = 16.dp): FieldBringer {
    val bringer = remember { FieldBringer() }
    val density = LocalDensity.current
    val ime = WindowInsets.ime
    val imeTarget = WindowInsets.imeAnimationTarget
    val navigationBars = WindowInsets.navigationBars
    LaunchedEffect(focused, margin) {
        if (!focused) return@LaunchedEffect
        val marginPx = with(density) { margin.toPx() }
        var request: Job? = null
        snapshotFlow {
            val target = imeTarget.getBottom(density)
            val nav = navigationBars.getBottom(density)
            if (target <= nav) -1 else target - maxOf(ime.getBottom(density), nav)
        }.collect { rest ->
            if (rest < 0) {
                request?.cancel()
                request = null
                return@collect
            }
            val sz = bringer.size
            val previous = request
            request = launch(start = CoroutineStart.UNDISPATCHED) {
                bringer.requester.bringIntoView(Rect(0f, 0f, sz.width.toFloat(), sz.height + marginPx + rest.coerceAtLeast(0)))
            }
            previous?.cancel()
            if (rest == 0) {
                val last = request
                launch {
                    delay(600)
                    last?.cancel()
                    if (request === last) request = null
                }
            }
        }
    }
    return bringer
}
