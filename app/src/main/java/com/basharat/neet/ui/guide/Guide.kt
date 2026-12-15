package com.basharat.neet.ui.guide

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onPlaced
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/**
 * Things the user did that the guide and the tips care about (v0.9.0). Fired from the real components (swipe rows,
 * the ··· menu, column labels, the + sheet, the fish tank, syllabus ticks), so a guide step completes when the user
 * really does the gesture, and a tip retires once its gesture has been used, even if the tip was never shown.
 */
enum class Signal { Swiped, MenuOpened, LabelHeld, AddOpened, TankTapped, CellTicked }

/** Process-wide event bus: low-level components (GooSwipeRow) fire without needing a composition local. */
object GuideBus {
    private val flow = MutableSharedFlow<Signal>(extraBufferCapacity = 32)
    val signals: SharedFlow<Signal> = flow
    fun fire(signal: Signal) { flow.tryEmit(signal) }
}

/** Stable names of the places the guide and tips point at. */
object Targets {
    const val Add = "add"
    const val TabBar = "tabbar"
    const val FirstTask = "firstTask"
    const val Ticks = "ticks"
    const val Tank = "tank"
    const val Labels = "labels"
    const val Menu = "menu"
    const val AppIconRow = "appIconRow"
}

/**
 * Root state of the guide and the tips. Targets are kept as LayoutCoordinates (or a rect provider), never as state,
 * so registering costs nothing while scrolling; the overlay reads their bounds in its own frame loop only while it
 * is showing. Blockers (a sheet, a menu, a dialog, a pushed page, the keyboard, a celebration) hide the guide and
 * hold back tips, so neither ever sits on top of something else.
 */
@Stable
class GuideController {
    private val targets = HashMap<String, () -> Rect?>()
    internal val blockers = mutableStateMapOf<String, Boolean>()

    /** Bumped to (re)start the story from Settings > Replay guide. */
    var replayRequests by mutableStateOf(0)
        private set

    /** True while the story is on screen (tips wait). */
    var storyRunning by mutableStateOf(false)
        internal set

    val blocked: Boolean get() = blockers.values.any { it }

    fun replay() { replayRequests++ }

    fun register(id: String, coords: LayoutCoordinates) {
        targets[id] = { if (coords.isAttached) coords.boundsInRoot().takeIf { it.width > 0f && it.height > 0f } else null }
    }

    fun register(id: String, provider: () -> Rect?) { targets[id] = provider }

    /** The target's bounds in root coordinates now, or null when it is not on screen. */
    fun bounds(id: String): Rect? = targets[id]?.invoke()

    fun setBlocker(key: String, on: Boolean) {
        if ((blockers[key] ?: false) != on) blockers[key] = on
    }
}

val LocalGuide = staticCompositionLocalOf<GuideController?> { null }

/** Marks this layout as a guide / tip target (no state writes: the coordinates are read only when needed). */
fun Modifier.guideTarget(guide: GuideController?, id: String): Modifier =
    if (guide == null) this else this.onPlaced { guide.register(id, it) }

/** While [active], the guide hides and tips wait (sheets, menus, dialogs). */
@Composable
fun GuideBlocker(key: String, active: Boolean) {
    val guide = LocalGuide.current ?: return
    SideEffect { guide.setBlocker(key, active) }
    DisposableEffect(guide, key) { onDispose { guide.setBlocker(key, false) } }
}
