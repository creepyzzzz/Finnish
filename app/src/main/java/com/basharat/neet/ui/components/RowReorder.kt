// Adapted from Mochi Compose's list/MochiReorder.kt (feice11/mochi-compose b22d6a5, Apache-2.0,
// (c) mochi-compose contributors): the same long-press lift, glide-aside and settle model, changed for rows that sit
// inside one card (Today's subtasks):
// - it is the row's OUTERMOST modifier, so the lifted row's translation is never clipped by the row's own
//   clip (v0.14.0 put Mochi's modifier inside the expand/collapse clip: the lifted row and the rows gliding aside were
//   cut off at their own edges, which looked like white patches and subtasks vanishing),
// - the lifted row is drawn solid in the card colour, clipped to the card-corner shape, with the same scale (1.03),
//   shadow (14 dp) and shape as a lifted task,
// - the drag is held inside the list (the row cannot be pulled out over other cards),
// - it publishes "this row is lifted" ([RowLift]) so the row's press highlight drops away at once.
// v0.16.0: the same model also runs Today's TASKS, where each task is its own lazy item drawing its own slice of the
// card ([RowCard] mode, see [SectionReorder]).
// SPDX-License-Identifier: Apache-2.0
@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package com.basharat.neet.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import ui.feice.mochi.anim.MochiMotionTokens
import ui.feice.mochi.haptic.MochiFeedback
import ui.feice.mochi.haptic.rememberMochiFeedback
import ui.feice.mochi.sound.MochiSoundCue

/**
 * "This row is lifted for a drag" (v0.15.0), read by [RowHighlight] in the draw phase: a lifted row never keeps its
 * grey press highlight (the long press had already lit it). [lifted] must read snapshot state.
 */
@Stable
class RowLift(val lifted: () -> Boolean)

val LocalRowLift = staticCompositionLocalOf<RowLift?> { null }

/** Shared state of one group of reorderable rows (one list's subtasks). */
@Stable
class RowReorderState internal constructor() {
    internal var onMove: (Int, Int) -> Unit = { _, _ -> }
    internal var onLift: () -> Unit = {}
    internal val geoms = HashMap<Any, RowGeom>()
    internal var feedback: MochiFeedback? = null

    var draggingKey: Any? by mutableStateOf(null)
        private set

    /** A row is lifted, or settling into its new place. */
    val isDragging: Boolean get() = draggingKey != null || settleKey != null

    /** True while the row with [key] is lifted or settling. */
    fun isActive(key: Any): Boolean = draggingKey == key || settleKey == key

    internal var dragDy by mutableFloatStateOf(0f)
    private var rawDy = 0f
    internal var from = -1
    private var cachedGap = 0f
    internal var hover by mutableIntStateOf(-1)
    internal var settleKey: Any? by mutableStateOf(null)
    internal var settle = Animatable(0f)
    internal var settleLift = Animatable(0f)
    private var settleJob: Job? = null
    internal var lift = Animatable(0f)
    internal var epoch by mutableIntStateOf(0)

    /** v0.16.0 (card mode): each row's live glide offset, so the lazy item can pick its draw order. */
    internal val liveShift = HashMap<Any, () -> Float>()

    /** The lifted (or settling) row's key. */
    internal val activeKey: Any? get() = draggingKey ?: settleKey

    /**
     * v0.16.0 (card mode): the draw order of a row's lazy item. Lifted / settling = on top. A row gliding DOWN draws
     * above the rows below it, nearest-the-top last (it slides over the next slice's resting card); everything else
     * keeps the list order, so a row gliding up already draws after the slice it slides over.
     */
    fun zOf(key: Any): Float {
        if (!isDragging) return 0f
        if (isActive(key)) return 1f
        val s = liveShift[key]?.invoke() ?: 0f
        val idx = geoms[key]?.index ?: return 0f
        return if (s > 0.5f) 0.5f + (10_000 - idx).coerceAtLeast(0) * 1e-5f else 0f
    }

    /**
     * v0.16.0 (card mode): the row that paints the card under the lifted row's own slot (the lifted row's card moves
     * with it): the row drawn FIRST among the others, so anything gliding into that slot draws over it.
     */
    internal fun originPainter(): Any? {
        val active = activeKey ?: return null
        var best: Any? = null
        var bestZ = Float.MAX_VALUE
        var bestIdx = Int.MAX_VALUE
        for ((k, g) in geoms) {
            if (k == active) continue
            val z = zOf(k)
            if (z < bestZ || (z == bestZ && g.index < bestIdx)) {
                best = k
                bestZ = z
                bestIdx = g.index
            }
        }
        return best
    }

    internal fun start(key: Any) {
        if (draggingKey != null) return
        val g = geoms[key] ?: return
        val resuming = settleKey == key
        val initialLift = if (resuming) settleLift.value else 0f
        val initialDy = if (resuming) settle.value else 0f
        settleJob?.cancel()
        settleJob = null
        settleKey = null
        lift = Animatable(initialLift)
        draggingKey = key
        from = g.index
        hover = g.index
        dragDy = initialDy
        rawDy = initialDy
        cachedGap = computeGap(g)
        // An open swipe row elsewhere would make the cards clip; close it as the row lifts (iOS does the same).
        val none: () -> Unit = {}
        ui.feice.mochi.list.SwipeRowGroup.opened(none)
        ui.feice.mochi.list.SwipeRowGroup.closed(none)
        onLift()
    }

    internal fun cancelDrag(key: Any) {
        if (draggingKey != key) return
        draggingKey = null
        settleJob?.cancel()
        settleJob = null
        settleKey = null
        from = -1
        hover = -1
        dragDy = 0f
        rawDy = 0f
        cachedGap = 0f
        lift = Animatable(0f)
        settleLift = Animatable(0f)
        epoch++
    }

    /** Moves the lifted row by [dy]; true when the drop slot changed (one soft tick). */
    internal fun drag(dy: Float, slack: Float): Boolean {
        val key = draggingKey ?: return false
        val me = geoms[key] ?: return false
        rawDy += dy
        // Hold the row inside its list: its top never above the first row's top, its bottom never below the last's.
        var minTop = me.top
        var maxBottom = me.top + me.height
        for (g in geoms.values) {
            if (g.top < minTop) minTop = g.top
            if (g.top + g.height > maxBottom) maxBottom = g.top + g.height
        }
        val lo = minTop - me.top
        val hi = maxBottom - (me.top + me.height)
        // A little rubber past the ends ([slack] px at most), so the edge is felt rather than hit.
        dragDy = when {
            rawDy < lo -> lo - rubber(lo - rawDy, slack)
            rawDy > hi -> hi + rubber(rawDy - hi, slack)
            else -> rawDy
        }
        val center = me.top + me.height / 2f + dragDy
        var j = from
        for (g in geoms.values) {
            if (g.index > from && center > g.top + g.height / 2f) j = maxOf(j, g.index)
            if (g.index < from && center < g.top + g.height / 2f) j = minOf(j, g.index)
        }
        if (j == hover) return false
        hover = j
        return true
    }

    private fun rubber(over: Float, limit: Float): Float = limit * (1f - 1f / (over / limit + 1f))

    internal fun shiftOf(index: Int): Float {
        val key = draggingKey ?: return 0f
        if (index == from) return 0f
        val me = geoms[key] ?: return 0f
        val step = me.height + cachedGap
        return when {
            hover > from && index in (from + 1)..hover -> -step
            hover < from && index in hover until from -> step
            else -> 0f
        }
    }

    private fun computeGap(me: RowGeom): Float {
        var next: RowGeom? = null
        var prev: RowGeom? = null
        for (g in geoms.values) {
            if (g.index == from + 1) {
                next = g
                break
            }
            if (g.index == from - 1) prev = g
        }
        if (next != null) return (next.top - (me.top + me.height)).coerceAtLeast(0f)
        if (prev != null) return (me.top - (prev.top + prev.height)).coerceAtLeast(0f)
        return 0f
    }

    internal suspend fun release() {
        val key = draggingKey ?: return
        val me = geoms[key]
        val to = hover
        if (me == null || to < 0) {
            lift = Animatable(0f)
            draggingKey = null
            hover = -1
            dragDy = 0f
            rawDy = 0f
            cachedGap = 0f
            return
        }
        val target = geoms.values.firstOrNull { it.index == to }
        val newTop = when {
            target == null || to == from -> me.top
            to > from -> target.top + target.height - me.height
            else -> target.top
        }
        feedback?.perform(MochiSoundCue.Settle, scale = 0.8f)
        if (to != from) {
            // v0.16.0: hand the new order over first and switch to the settle on the next frame, the same frame that
            // lays the rows out in their new order (switching at once left one frame with the rows back at their old
            // places and the dropped row offset from the wrong slot: a one-frame flash).
            onMove(from, to)
            androidx.compose.runtime.withFrameNanos { }
        }
        val releasedLift = lift.value
        lift = Animatable(0f)
        settle = Animatable(me.top + dragDy - newTop)
        settleLift = Animatable(releasedLift)
        settleKey = key
        draggingKey = null
        epoch++
        hover = -1
        dragDy = 0f
        rawDy = 0f
        cachedGap = 0f
        val s = settle
        val sl = settleLift
        try {
            kotlinx.coroutines.coroutineScope {
                settleJob = coroutineContext[Job]
                launch { sl.animateTo(0f, MochiMotionTokens.Settle) }
                s.animateTo(0f, MochiMotionTokens.Control)
            }
        } finally {
            if (settleKey == key) {
                settleKey = null
                settleJob = null
            }
        }
    }
}

internal class RowGeom(var top: Float, var height: Float, var index: Int)

/**
 * v0.16.0: nested reorderable rows (a subtask inside a reorderable task) both see one long press. Pointer input runs
 * outer to inner in the Initial pass, so the innermost enabled row writes last and owns the press.
 */
internal object RowPressClaim {
    var owner: Any? = null
}

/**
 * v0.16.0 card mode: a row that is a whole slice of a card made of lazy items (a Today task). [restShape] = the
 * slice's own resting shape (top / middle / bottom), [corner] = the card corner, [lastIndex] = the section's last row.
 */
@Stable
class RowCard(val restShape: Shape, val corner: androidx.compose.ui.unit.Dp, val lastIndex: Int) {
    override fun equals(other: Any?): Boolean =
        other is RowCard && other.restShape == restShape && other.corner == corner && other.lastIndex == lastIndex
    override fun hashCode(): Int = (restShape.hashCode() * 31 + corner.hashCode()) * 31 + lastIndex
}

/**
 * v0.16.0: drag-to-reorder for the rows of a lazy card section ([neetListSection] with `reorder`): each row is its own
 * lazy item, so the row's card slice moves with it, the lazy item's draw order follows [RowReorderState.zOf], and the
 * card stays whole underneath (see the card-mode drawing in RowReorderNode).
 */
@Stable
class SectionReorder(
    val state: RowReorderState,
    val enabled: Boolean,
    val color: Color,
    val liftShape: Shape,
    val corner: androidx.compose.ui.unit.Dp,
) {
    override fun equals(other: Any?): Boolean = other is SectionReorder && other.state === state && other.enabled == enabled &&
        other.color == color && other.liftShape == liftShape && other.corner == corner
    override fun hashCode(): Int = state.hashCode() * 31 + enabled.hashCode()
}

/** The lazy item root of a card-mode row: its draw order among the list's items (read in placement only). */
fun Modifier.rowReorderZ(state: RowReorderState, key: Any): Modifier = this.then(
    androidx.compose.ui.Modifier.layout { m, c ->
        val p = m.measure(c)
        layout(p.width, p.height) { p.place(0, 0, zIndex = state.zOf(key)) }
    },
)

/** A clip for a gliding card slice: the whole section's card outline, in the slice's own (moved) coordinates. */
private class SectionOutline(
    val top: Float,
    val bottom: Float,
    val roundTop: Boolean,
    val roundBottom: Boolean,
    val corner: androidx.compose.ui.unit.Dp,
) : Shape {
    override fun createOutline(
        size: androidx.compose.ui.geometry.Size,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        density: androidx.compose.ui.unit.Density,
    ): androidx.compose.ui.graphics.Outline {
        val h = (bottom - top).coerceAtLeast(1f)
        val t = if (roundTop) corner else 0.dp
        val b = if (roundBottom) corner else 0.dp
        val o = com.kyant.capsule.ContinuousRoundedRectangle(t, t, b, b, ui.feice.mochi.shape.MochiContinuity)
            .createOutline(androidx.compose.ui.geometry.Size(size.width, h), layoutDirection, density)
        val path = androidx.compose.ui.graphics.Path()
        path.addOutline(o)
        path.translate(Offset(0f, top))
        return androidx.compose.ui.graphics.Outline.Generic(path)
    }
}

/** [onMove] runs on drop with the old and new index; [onLift] when a row lifts. */
@Composable
fun rememberRowReorderState(onLift: () -> Unit = {}, onMove: (from: Int, to: Int) -> Unit): RowReorderState {
    val state = remember { RowReorderState() }
    state.feedback = rememberMochiFeedback()
    val move by rememberUpdatedState(onMove)
    val lift by rememberUpdatedState(onLift)
    state.onMove = { a, b -> move(a, b) }
    state.onLift = { lift() }
    return state
}

/**
 * Long press (the system long-press time) lifts this row; drag it up or down, the others glide aside; let go and it
 * settles into its slot. Put it FIRST in the row's modifier chain. [color] / [shape] = the lifted row's solid body.
 */
fun Modifier.rowReorder(
    state: RowReorderState,
    key: Any,
    index: Int,
    color: Color,
    shape: Shape,
    enabled: Boolean = true,
    card: RowCard? = null,
): Modifier =
    this then RowReorderElement(state, key, index, color, shape, enabled, card) then RowBodyElement(state, key, color)

/**
 * The lifted row's solid body. A separate node BELOW the reorder node, so it draws inside the reorder node's
 * translation layer and moves with the row (a draw in the reorder node itself would stay behind at the row's slot).
 */
private data class RowBodyElement(val state: RowReorderState, val key: Any, val color: Color) : ModifierNodeElement<RowBodyNode>() {
    override fun create(): RowBodyNode = RowBodyNode(state, key, color)
    override fun update(node: RowBodyNode) {
        node.state = state
        node.key = key
        node.color = color
    }
}

private class RowBodyNode(var state: RowReorderState, var key: Any, var color: Color) : Modifier.Node(), DrawModifierNode {
    override fun ContentDrawScope.draw() {
        if (state.isActive(key)) drawRect(color)
        drawContent()
    }
}

private class RowReorderElement(
    val state: RowReorderState,
    val key: Any,
    val index: Int,
    val color: Color,
    val shape: Shape,
    val enabled: Boolean,
    val card: RowCard?,
) : ModifierNodeElement<RowReorderNode>() {
    override fun create(): RowReorderNode = RowReorderNode(state, key, index, color, shape, enabled, card)

    override fun update(node: RowReorderNode) {
        val oldState = node.state
        val oldKey = node.key
        val oldIndex = node.index
        val identityChanged = oldState !== state || oldKey != key
        if (identityChanged) {
            if (oldState.draggingKey == oldKey) oldState.cancelDrag(oldKey)
            if (oldState.geoms[oldKey]?.index == oldIndex) oldState.geoms.remove(oldKey)
        }
        node.state = state
        node.key = key
        node.index = index
        node.color = color
        node.shape = shape
        node.enabled = enabled
        node.card = card
        val existing = state.geoms[key]
        if (existing != null) {
            existing.index = index
        } else if (identityChanged && node.hasPlaced) {
            state.geoms[key] = RowGeom(node.lastTop, node.lastHeight, index)
        }
    }

    override fun equals(other: Any?): Boolean = other is RowReorderElement && other.state === state && other.key == key &&
        other.index == index && other.color == color && other.shape == shape && other.enabled == enabled &&
        other.card == card

    override fun hashCode(): Int {
        var r = state.hashCode()
        r = 31 * r + key.hashCode()
        r = 31 * r + index
        r = 31 * r + color.hashCode()
        r = 31 * r + shape.hashCode()
        r = 31 * r + enabled.hashCode()
        r = 31 * r + (card?.hashCode() ?: 0)
        return r
    }
}

private class RowReorderNode(
    initialState: RowReorderState,
    var key: Any,
    initialIndex: Int,
    var color: Color,
    shapeIn: Shape,
    var enabled: Boolean,
    cardIn: RowCard?,
) : DelegatingNode(), LayoutModifierNode, LayoutAwareModifierNode, DrawModifierNode {
    var card by mutableStateOf(cardIn)
    var state by mutableStateOf(initialState)
    var index by mutableIntStateOf(initialIndex)
    var shape by mutableStateOf(shapeIn)
    var hasPlaced = false
    var lastTop = 0f
    var lastHeight = 0f

    private val shift = Animatable(0f)
    private var shiftEpoch = 0
    private var shiftJob: Job? = null
    private var shiftActive by mutableStateOf(false)

    private val liveShiftFn: () -> Float = { if (state.epoch != shiftEpoch) 0f else shift.value }

    override fun onAttach() {
        state.liveShift[key] = liveShiftFn
        coroutineScope.launch {
            snapshotFlow { state.epoch to state.shiftOf(index) }.collect { (ep, target) ->
                if (ep != shiftEpoch) {
                    shiftEpoch = ep
                    shiftJob?.cancel()
                    shiftJob = null
                    shift.snapTo(0f)
                    shiftActive = false
                } else {
                    shiftJob?.cancel()
                    if (target != 0f || shift.value != 0f) {
                        shiftActive = true
                        shiftJob = launch {
                            shift.animateTo(target, MochiMotionTokens.Control)
                            if (target == 0f) shiftActive = false
                        }
                    } else {
                        shiftJob = null
                        shiftActive = false
                    }
                }
            }
        }
    }

    override fun onDetach() {
        shiftJob?.cancel()
        shiftJob = null
        if (state.draggingKey == key) {
            state.cancelDrag(key)
        } else if (state.settleKey == key) {
            state.settleKey = null
        }
        if (state.geoms[key]?.index == index) state.geoms.remove(key)
        if (state.liveShift[key] === liveShiftFn) state.liveShift.remove(key)
    }

    override fun onPlaced(coordinates: LayoutCoordinates) {
        // Card mode: rows live in different lazy items, so they share the root's frame (the list does not scroll
        // while a row is lifted: the drag consumes every move).
        val top = if (card != null) {
            coordinates.positionInRoot().y
        } else {
            val parent = coordinates.parentLayoutCoordinates ?: return
            parent.localPositionOf(coordinates, Offset.Zero).y
        }
        state.liveShift[key] = liveShiftFn
        val height = coordinates.size.height.toFloat()
        // This node's own coordinator is the row's resting slot (the translation layer is on the content inside).
        hasPlaced = true
        lastTop = top
        lastHeight = height
        val g = state.geoms[key]
        if (g == null) {
            state.geoms[key] = RowGeom(top, height, index)
        } else {
            g.top = top
            g.height = height
            g.index = index
        }
    }

    init {
        delegate(
            SuspendingPointerInputModifierNode {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (!enabled || down.isConsumed || state.draggingKey != null) return@awaitEachGesture
                    // Innermost enabled row wins a nested press (Initial pass runs outer to inner).
                    RowPressClaim.owner = this@RowReorderNode
                    val slop = viewConfiguration.touchSlop
                    val cancelled = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        var gone = false
                        while (!gone) {
                            val ev = awaitPointerEvent(PointerEventPass.Final)
                            val ch = ev.changes.firstOrNull { it.id == down.id }
                            gone = ch == null || !ch.pressed || (ch.previousPressed && ch.isConsumed) ||
                                (ch.position - down.position).getDistance() > slop
                        }
                        false
                    }
                    if (cancelled != null || state.draggingKey != null) return@awaitEachGesture
                    if (RowPressClaim.owner !== this@RowReorderNode) return@awaitEachGesture
                    state.start(key)
                    if (state.draggingKey != key) return@awaitEachGesture
                    state.feedback?.perform(MochiSoundCue.Pickup)
                    val currentLift = state.lift
                    val liftJob = coroutineScope.launch { currentLift.animateTo(1f, MochiMotionTokens.Control) }
                    var completed = false
                    try {
                        while (true) {
                            val ev = awaitPointerEvent(PointerEventPass.Initial)
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) {
                                if (!ch.isConsumed) {
                                    ch.consume()
                                    completed = true
                                }
                                break
                            }
                            val dy = ch.position.y - ch.previousPosition.y
                            ch.consume()
                            if (abs(dy) > 0f && state.drag(dy, 18.dp.toPx())) state.feedback?.perform(MochiSoundCue.SoftTick, scale = 0.7f)
                        }
                    } finally {
                        if (state.draggingKey == key) {
                            if (completed && isAttached) {
                                coroutineScope.launch { state.release() }
                            } else {
                                liftJob.cancel()
                                state.cancelDrag(key)
                            }
                        }
                    }
                }
            },
        )
    }

    private val layerShadow = 14.dp

    private class Bounds(val top: Float, val bottom: Float, val roundTop: Boolean, val roundBottom: Boolean)

    /** The section's card span (root frame) over the rows that are composed; corners only at the real ends. */
    private fun sectionBounds(c: RowCard): Bounds? {
        var top = Float.MAX_VALUE
        var bottom = -Float.MAX_VALUE
        var topIdx = -1
        var bottomIdx = -1
        for (g in state.geoms.values) {
            if (g.top < top) {
                top = g.top
                topIdx = g.index
            }
            if (g.top + g.height > bottom) {
                bottom = g.top + g.height
                bottomIdx = g.index
            }
        }
        if (topIdx < 0) return null
        return Bounds(top, bottom, topIdx == 0, bottomIdx == c.lastIndex)
    }

    private val originPath = androidx.compose.ui.graphics.Path()

    /** A slice's visible height: down to the next row's top (a slice also covers the list's item spacing below it). */
    private fun slotHeight(g: RowGeom): Float {
        val next = state.geoms.values.firstOrNull { it.index == g.index + 1 } ?: return g.height
        return (next.top - g.top).coerceAtLeast(g.height)
    }

    /**
     * Card mode, while a row of this section is lifted: the card must stay whole under the moving slices. A gliding
     * row paints its own resting slice (its card moved away with it); the first-drawn row paints the lifted row's
     * resting slot, clipped to the card outline. Outside a drag this draws nothing extra.
     */
    override fun ContentDrawScope.draw() {
        val c = card
        if (c != null && state.isDragging && !state.isActive(key)) {
            val me = state.geoms[key]
            if (me != null) {
                if (liveShiftFn() != 0f) {
                    val outline = c.restShape.createOutline(androidx.compose.ui.geometry.Size(size.width, slotHeight(me)), layoutDirection, this)
                    drawOutline(outline, color)
                }
                val active = state.activeKey
                val o = active?.let { state.geoms[it] }
                val b = sectionBounds(c)
                if (o != null && b != null && state.originPainter() == key) {
                    val outline = SectionOutline(b.top - me.top, b.bottom - me.top, b.roundTop, b.roundBottom, c.corner)
                        .createOutline(size, layoutDirection, this)
                    originPath.reset()
                    originPath.addOutline(outline)
                    clipPath(originPath) {
                        drawRect(color, topLeft = Offset(0f, o.top - me.top), size = androidx.compose.ui.geometry.Size(size.width, slotHeight(o)))
                    }
                }
            }
        }
        drawContent()
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val p = measurable.measure(constraints)
        return layout(p.width, p.height) {
            val active = state.isActive(key)
            if (!active && !shiftActive) {
                // Resting rows: no layer at all.
                p.place(0, 0)
            } else {
                p.placeWithLayer(0, 0, zIndex = if (active) 1f else 0f) {
                    val lifting = state.draggingKey == key
                    val settling = state.settleKey == key
                    translationY = when {
                        lifting -> state.dragDy
                        settling -> state.settle.value
                        state.epoch != shiftEpoch -> 0f
                        else -> shift.value
                    }
                    val l = when {
                        lifting -> state.lift.value
                        settling -> state.settleLift.value
                        else -> 0f
                    }.coerceIn(0f, 1.2f)
                    val s = 1f + 0.03f * l
                    scaleX = s
                    scaleY = s
                    shadowElevation = layerShadow.toPx() * l
                    val c = card
                    if (!active && c != null) {
                        // A gliding card slice is clipped to the whole card's outline (in its moved frame), so a
                        // middle slice gliding into the first slot takes the card's top corners.
                        val o = sectionBounds(c)
                        val me = state.geoms[key]
                        if (o != null && me != null) {
                            shape = SectionOutline(o.top - me.top - translationY, o.bottom - me.top - translationY, o.roundTop, o.roundBottom, c.corner)
                            clip = true
                        } else {
                            clip = false
                        }
                    } else {
                        shape = this@RowReorderNode.shape
                        clip = active
                    }
                }
            }
        }
    }
}
