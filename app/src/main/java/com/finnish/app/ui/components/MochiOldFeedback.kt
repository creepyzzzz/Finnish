@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

package com.finnish.app.ui.components

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.compositionContext
import androidx.compose.ui.platform.findViewTreeCompositionContext
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.MochiItem
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiSheetState
import ui.feice.mochi.basic.MochiSlider
import ui.feice.mochi.basic.MochiStepper
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.haptic.MochiFeedback
import ui.feice.mochi.haptic.rememberMochiFeedback
import ui.feice.mochi.list.MochiReorderState
import ui.feice.mochi.picker.MochiCalendar
import ui.feice.mochi.picker.MochiDate
import ui.feice.mochi.picker.MochiDateSelection
import ui.feice.mochi.picker.MochiTime
import ui.feice.mochi.picker.MochiTimePicker
import ui.feice.mochi.sound.MochiSoundCue

/*
 * v0.41.0: Mochi 0.7.1 components no longer play Mochi's sound + haptic feedback (they fire plain system haptics,
 * which SystemHapticMute silences). This file plays the OLD feedback (vendored ui.feice.mochi.haptic / .sound) with
 * the same cue at the same moment as each component did at Mochi b22d6a5, for every Mochi component Finnish uses.
 * Everything goes through MochiFeedback, so Settings (Sounds, Play on Silent, Vibration, Strength, Always On) apply.
 *
 * Two techniques:
 *  - Callbacks / state: the moment is visible from outside (onClick, onSelect, onValueChange, a public or internal
 *    state flip). The cue is played there.
 *  - [MochiHapticTap]: where the old moment is inside a gesture or animation (a switch thumb crossing the middle while
 *    dragged, the segmented / tab bar pill passing a segment, slider steps, wheel detents, menu hover), Mochi 0.7.1
 *    still calls its own haptics at exactly that moment. MochiHapticTap gives that subtree a stand-in host View (an
 *    invisible, attached, full-size view in the same window, see [HapticProxyView]) whose performHapticFeedback is
 *    reported back here instead of vibrating; the caller maps it to the old cue. A tick that Mochi follows at once
 *    with a callback (tap select) is "claimed" by that callback ([HapticClaim]) so it can play a different cue.
 *
 * Gaps (kept as close as possible, see AGENTS.md v0.41.0): the slider / wheel velocity is estimated from timing;
 * dialog button slide ticks, the calendar popover inside MochiDateField and sheet internals run in Mochi's overlay
 * window view and are covered only through callbacks / state.
 */

// ---------------------------------------------------------------------------------------------------------------
// Haptic tap: a stand-in host view that reports Mochi 0.7.1's built-in haptics

/**
 * Invisible full-size view added to the activity's content root, used as LocalView for one Mochi component. It has
 * the same window, root view, context, display and composition context as the real Compose view, so Mochi's overlays,
 * glass sampling and insets behave the same; only its plain performHapticFeedback(constant) is reported to
 * [onHaptic] instead of vibrating. Calls with FLAG_IGNORE_VIEW_SETTING (the vendored old haptic system) go to the
 * real view.
 */
internal class HapticProxyView(context: Context, private val real: View) : View(context) {
    var onHaptic: ((Int) -> Unit)? = null

    init {
        visibility = INVISIBLE
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun performHapticFeedback(feedbackConstant: Int): Boolean {
        onHaptic?.invoke(feedbackConstant)
        return true
    }

    override fun performHapticFeedback(feedbackConstant: Int, flags: Int): Boolean {
        if (flags and HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING != 0) return real.performHapticFeedback(feedbackConstant, flags)
        onHaptic?.invoke(feedbackConstant)
        return true
    }

    fun attach() {
        if (parent != null) return
        val root = real.rootView as? ViewGroup ?: return
        val host = root.findViewById<ViewGroup>(android.R.id.content) ?: root
        compositionContext = real.findViewTreeCompositionContext()
        host.addView(this, 0, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    fun detach() {
        (parent as? ViewGroup)?.removeView(this)
    }
}

private class ProxyHolder(val view: HapticProxyView) : RememberObserver {
    override fun onRemembered() = view.attach()
    override fun onForgotten() = view.detach()
    override fun onAbandoned() = view.detach()
}

/** Mochi 0.7.1's built-in haptics inside [content] are reported to [onHaptic] (HapticFeedbackConstants) instead. */
@Composable
fun MochiHapticTap(onHaptic: (Int) -> Unit, content: @Composable () -> Unit) {
    val real = LocalView.current
    val current by rememberUpdatedState(onHaptic)
    val holder = remember(real) { ProxyHolder(HapticProxyView(real.context, real)) }
    SideEffect { holder.view.onHaptic = { c -> current(c) } }
    CompositionLocalProvider(LocalView provides holder.view, content = content)
}

internal fun isTick(c: Int) = c == HapticFeedbackConstants.CLOCK_TICK
internal fun isConfirm(c: Int) = c == HapticFeedbackConstants.CONFIRM || c == HapticFeedbackConstants.CONTEXT_CLICK
internal fun isLongPress(c: Int) = c == HapticFeedbackConstants.LONG_PRESS

/**
 * A Mochi haptic that a callback may claim in the same main-thread turn (Mochi calls haptics.tick() and then
 * onSelect(...) synchronously). Unclaimed, [arm]'s fallback runs at the front of the next message.
 */
class HapticClaim {
    private val handler = Handler(Looper.getMainLooper())
    private var pending = false
    private var token = 0

    fun arm(fallback: () -> Unit) {
        pending = true
        val t = ++token
        handler.postAtFrontOfQueue {
            if (token == t && pending) {
                pending = false
                fallback()
            }
        }
    }

    /** True when a Mochi haptic is waiting (and takes it). */
    fun claim(): Boolean {
        val p = pending
        pending = false
        return p
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Switch: b22d6a5 MochiSwitch played toggle(next) on a tap and toggle(side) each time a dragged thumb crossed the
// middle (plus toggle(target) on release when the last crossing was not the final side).

@Composable
fun SwitchWithFeedback(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val feedback = rememberMochiFeedback()
    val side = remember { arrayOfNulls<Boolean>(1) } // last side a drag crossed to in this gesture
    val currentChecked by rememberUpdatedState(checked)
    val change = onCheckedChange?.let { cb ->
        { target: Boolean ->
            val last = side[0] ?: currentChecked
            if (target != last) feedback.toggle(target)
            side[0] = target
            cb(target)
        }
    }
    MochiHapticTap(onHaptic = { c ->
        if (isTick(c)) {
            val next = !(side[0] ?: currentChecked)
            side[0] = next
            feedback.toggle(next)
        }
    }) {
        MochiSwitch(
            checked = checked,
            onCheckedChange = change,
            modifier = modifier.pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    side[0] = null
                }
            },
            enabled = enabled,
        )
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Segmented control: b22d6a5 played Selection on a tap that changes the segment and tick() each time the dragged
// thumb passed a segment (no cue when a thumb drag selects on release). 0.7.1 ticks at the same moments.

@Composable
fun SegmentedWithFeedback(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    items: ImmutableList<String>,
    modifier: Modifier = Modifier,
) {
    val feedback = rememberMochiFeedback()
    val claim = remember { HapticClaim() }
    MochiHapticTap(onHaptic = { c -> if (isTick(c)) claim.arm { feedback.tick() } }) {
        MochiSegmentedControl(
            selectedIndex = selectedIndex,
            onSelect = { i ->
                if (claim.claim()) feedback.perform(MochiSoundCue.Selection)
                onSelect(i)
            },
            items = items,
            modifier = modifier,
        )
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Slider: b22d6a5, while dragging: with steps, boundary(impact) on reaching either end and wheelTick(steps/s) on
// every other step; without steps, a haptic-only boundaryHit(impact) when the value hits an end. 0.7.1 ticks at the
// same moments; the drag speed (impact, steps/s) is estimated from the value changes.

@Composable
fun SliderWithFeedback(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val feedback = rememberMochiFeedback()
    val claim = remember { HapticClaim() }
    val density = LocalDensity.current
    val track = remember { SliderTrack() }
    val currentRange by rememberUpdatedState(valueRange)
    val currentSteps by rememberUpdatedState(steps)
    fun play(f: Float) {
        val n = currentSteps
        val impact = (0.28f + 0.72f * smoothstep(60f, 1400f, track.dpPerSec)).coerceIn(0.28f, 1f)
        if (n > 0) {
            if (f <= 0.0001f || f >= 0.9999f) feedback.boundary(impact) else feedback.wheelTick(track.fracPerSec * (n + 1))
        } else {
            feedback.haptic.boundaryHit(impact)
        }
    }
    MochiHapticTap(onHaptic = { c -> if (isTick(c)) claim.arm { play(track.lastFrac) } }) {
        MochiSlider(
            value = value,
            onValueChange = { v ->
                val r = currentRange
                val span = (r.endInclusive - r.start).takeIf { it > 0f } ?: 1f
                val f = ((v - r.start) / span).coerceIn(0f, 1f)
                track.update(f, with(density) { track.widthPx.toDp().value })
                if (claim.claim()) play(f)
                onValueChange(v)
            },
            modifier = modifier
                .onSizeChanged { track.widthPx = it.width.toFloat() }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        track.reset()
                    }
                },
            enabled = enabled,
            valueRange = valueRange,
            steps = steps,
        )
    }
}

private class SliderTrack {
    var widthPx = 0f
    var lastFrac = 0f
    var fracPerSec = 0f
    var dpPerSec = 0f
    private var lastMs = 0L

    fun reset() {
        lastMs = 0L
        fracPerSec = 0f
        dpPerSec = 0f
    }

    fun update(f: Float, travelDp: Float) {
        val now = SystemClock.uptimeMillis()
        if (lastMs != 0L) {
            val dt = (now - lastMs).coerceIn(1L, 120L)
            val inst = abs(f - lastFrac) * (1000f / dt)
            fracPerSec = inst
            val instDp = inst * travelDp
            dpPerSec = if (dpPerSec == 0f) instDp else dpPerSec + (instDp - dpPerSec) * 0.55f
        }
        lastMs = now
        lastFrac = f
    }
}

private fun smoothstep(e0: Float, e1: Float, x: Float): Float {
    val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

// ---------------------------------------------------------------------------------------------------------------
// Stepper: b22d6a5 played Light per tap, stepperTick(accel) per press-and-hold repeat (repeats speed up 180 ms ->
// 40 ms, x0.86 each), and boundary(0.42 / 0.38 + 0.28 accel) on the step that reaches an end of the range.

@Composable
fun StepperWithFeedback(
    value: Int,
    onValueChange: (Int) -> Unit,
    range: IntRange,
    step: Int,
    showValue: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val feedback = rememberMochiFeedback()
    val press = remember { IntArray(2) } // [0] = fingers down, [1] = repeats so far in this press
    val currentValue by rememberUpdatedState(value)
    MochiStepper(
        value = value,
        onValueChange = { next ->
            val prev = currentValue
            val hitLimit = (next < prev && next == range.first) || (next > prev && next == range.last)
            val accel = if (press[0] > 0) {
                val k = press[1]++
                val interval = max(RepeatMin, RepeatStart * 0.86f.pow(k))
                ((RepeatStart - interval) / (RepeatStart - RepeatMin)).coerceIn(0f, 1f)
            } else {
                null
            }
            when {
                hitLimit -> feedback.boundary(if (accel == null) 0.42f else (0.38f + 0.28f * accel))
                accel != null -> feedback.stepperTick(accel)
                else -> feedback.perform(MochiSoundCue.Light)
            }
            onValueChange(next)
        },
        modifier = modifier.pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                press[0] = 1
                press[1] = 0
                try {
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        if (ev.changes.none { it.pressed }) break
                    }
                } finally {
                    press[0] = 0
                }
            }
        },
        range = range,
        step = step,
        showValue = showValue,
    )
}

private const val RepeatStart = 180f
private const val RepeatMin = 40f

// ---------------------------------------------------------------------------------------------------------------
// Chips / list buttons / dialogs

/** b22d6a5 MochiChip played Selection on every tap, before onClick. */
@Composable
fun chipClick(onClick: () -> Unit): () -> Unit {
    val feedback = rememberMochiFeedback()
    val current by rememberUpdatedState(onClick)
    return remember(feedback) {
        {
            feedback.perform(MochiSoundCue.Selection)
            current()
        }
    }
}

/** b22d6a5 MochiListButton / MochiListRow with destructive = true played Destructive on tap, before onClick. */
@Composable
fun destructiveClick(onClick: () -> Unit): () -> Unit {
    val feedback = rememberMochiFeedback()
    val current by rememberUpdatedState(onClick)
    return remember(feedback) {
        {
            feedback.perform(MochiSoundCue.Destructive)
            current()
        }
    }
}

/**
 * b22d6a5 MochiDialog / MochiConfirmationDialog played Destructive (destructive button) or Settle (primary button)
 * when a button was chosen, before its action (other buttons: the Rich-only tap, i.e. nothing). Wrap the actions.
 */
@Composable
fun feedbackActions(actions: ImmutableList<MochiDialogAction>): ImmutableList<MochiDialogAction> {
    val feedback = rememberMochiFeedback()
    return remember(actions, feedback) {
        actions.map { a ->
            val cue = when (a.role) {
                MochiDialogActionRole.Destructive -> MochiSoundCue.Destructive
                MochiDialogActionRole.Primary -> MochiSoundCue.Settle
                else -> null
            }
            if (cue == null) {
                a
            } else {
                MochiDialogAction(a.label, a.role, a.enabled, a.holdToConfirm) {
                    feedback.perform(cue)
                    a.onClick()
                }
            }
        }.toImmutableList()
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Menus (MochiIconDropdown, MochiListPickerRow, ...): b22d6a5 played tick() on each item the finger slid over,
// Rise when the menu opened from a long press, and Settle (Destructive for a destructive item) when an item was
// chosen. 0.7.1's menu engine ticks / long-presses / confirms at the same moments.

class MenuFeedback internal constructor(internal val feedback: MochiFeedback, internal val claim: HapticClaim) {
    /** Call when item [item] was chosen (onItemClick): plays Destructive or Settle. */
    fun chosen(item: MochiItem?) {
        claim.claim()
        feedback.perform(if (item?.destructive == true) MochiSoundCue.Destructive else MochiSoundCue.Settle)
    }
}

/** Wrap a Mochi menu (anchor included); call [MenuFeedback.chosen] from its item callback. */
@Composable
fun MenuFeedbackScope(content: @Composable (MenuFeedback) -> Unit) {
    val feedback = rememberMochiFeedback()
    val claim = remember { HapticClaim() }
    val menu = remember(feedback) { MenuFeedback(feedback, claim) }
    MochiHapticTap(onHaptic = { c ->
        when {
            isTick(c) -> feedback.tick()
            isLongPress(c) -> feedback.perform(MochiSoundCue.Rise)
            isConfirm(c) -> claim.arm { feedback.perform(MochiSoundCue.Settle) }
        }
    }) { content(menu) }
}

// ---------------------------------------------------------------------------------------------------------------
// Calendar / time wheels

/**
 * MochiCalendar with b22d6a5's feedback: Selection when the picked day changes, tick() when the month page changes,
 * wheel ticks on the month / year wheels, Light on a tap of the month title (it switches to the wheels).
 */
@Composable
fun CalendarWithFeedback(
    selection: MochiDateSelection,
    onSelectionChange: (MochiDateSelection) -> Unit,
    min: MochiDate,
    max: MochiDate,
    modifier: Modifier = Modifier,
) {
    val feedback = rememberMochiFeedback()
    val claim = remember { HapticClaim() }
    val wheel = remember { WheelPace() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    MochiHapticTap(onHaptic = { c ->
        if (isTick(c)) {
            claim.arm {
                // Month pages change one at a time; a fast run of ticks is the month / year wheels.
                val ips = wheel.tick()
                if (ips > 4f) feedback.wheelTick(ips) else feedback.tick()
            }
        }
    }) {
        MochiCalendar(
            selection = selection,
            onSelectionChange = { s ->
                if (claim.claim()) feedback.perform(MochiSoundCue.Selection)
                onSelectionChange(s)
            },
            modifier = modifier.pointerInput(rtl) {
                val header = 44.dp.toPx()
                val arrows = 96.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val x = if (rtl) size.width - down.position.x else down.position.x
                    if (down.position.y > header || x > size.width - arrows) return@awaitEachGesture
                    val slop = viewConfiguration.touchSlop
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if ((ch.position - down.position).getDistance() > slop) break
                        if (!ch.pressed) {
                            feedback.perform(MochiSoundCue.Light)
                            break
                        }
                    }
                }
            },
            min = min,
            max = max,
        )
    }
}

/** MochiTimePicker with b22d6a5's wheelTick(items per second) on every detent. */
@Composable
fun TimePickerWithFeedback(
    time: MochiTime,
    onTimeChange: (MochiTime) -> Unit,
    modifier: Modifier = Modifier,
    minuteInterval: Int = 1,
) {
    val feedback = rememberMochiFeedback()
    val wheel = remember { WheelPace() }
    MochiHapticTap(onHaptic = { c -> if (isTick(c)) feedback.wheelTick(wheel.tick()) }) {
        MochiTimePicker(time = time, onTimeChange = onTimeChange, modifier = modifier, minuteInterval = minuteInterval)
    }
}

/** Items per second from the time between wheel detents (b22d6a5 read the wheel's own velocity). */
private class WheelPace {
    private var lastMs = 0L

    fun tick(): Float {
        val now = SystemClock.uptimeMillis()
        val dt = now - lastMs
        lastMs = now
        return if (dt in 1L..600L) 1000f / dt.coerceAtLeast(16L) else 0f
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Sheets, reorder, scroll indicator, text field clear button

/**
 * b22d6a5 MochiSheet played Snap when a drag (of the sheet or of its content) settled on a different detent than the
 * one it started from. Watches the sheet's drag state (Mochi internals: dragging, targetDetent, requested;
 * INVISIBLE_REFERENCE, re-check when bumping Mochi). Put it next to the MochiSheet using [state].
 */
@Composable
fun SheetSnapFeedback(state: MochiSheetState) {
    val feedback = rememberMochiFeedback()
    val current by rememberUpdatedState(feedback)
    LaunchedEffect(state) {
        var from: Any? = null
        snapshotFlow { state.dragging }.collect { dragging ->
            if (dragging) {
                if (from == null) from = state.targetDetent
            } else {
                val f = from ?: return@collect
                from = null
                androidx.compose.runtime.withFrameNanos { }
                if (state.requested && state.targetDetent != f) current.perform(MochiSoundCue.Snap)
            }
        }
    }
}

/**
 * b22d6a5 mochiReorderable played Pickup when a row lifted, tick() each time the drop slot changed and Settle when
 * it was dropped. Watches the reorder state (draggingKey; internals hover, settleKey). Put it next to the list.
 */
@Composable
fun ReorderFeedback(state: MochiReorderState) {
    val feedback = rememberMochiFeedback()
    val current by rememberUpdatedState(feedback)
    LaunchedEffect(state) {
        var key: Any? = null
        var hover = -1
        snapshotFlow { Triple(state.draggingKey, state.hover, state.settleKey) }.collect { (k, h, s) ->
            when {
                k != null && key == null -> {
                    key = k
                    hover = h
                    current.perform(MochiSoundCue.Pickup)
                }
                k != null -> {
                    if (h != hover && h >= 0) current.tick()
                    hover = h
                }
                key != null -> {
                    if (s != null && s == key) current.perform(MochiSoundCue.Settle)
                    key = null
                    hover = -1
                }
            }
        }
    }
}

/**
 * Mochi's grabbable scroll indicator (mochiScrollIndicator) played Rise when a press on it started a drag at
 * b22d6a5; 0.7.1 plays LocalHapticFeedback LongPress at that moment. Provide this as LocalHapticFeedback where the
 * modifier is applied (and give the content inside back the normal one).
 */
@Composable
fun rememberRiseOnLongPress(base: HapticFeedback): HapticFeedback {
    val feedback = rememberMochiFeedback()
    val current by rememberUpdatedState(feedback)
    return remember(base) {
        object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                if (hapticFeedbackType == HapticFeedbackType.LongPress) current.perform(MochiSoundCue.Rise) else base.performHapticFeedback(hapticFeedbackType)
            }
        }
    }
}

/**
 * MochiTextField's clear button played Light at b22d6a5. Use [modifier] on the field and wrap its onValueChange with
 * [wrap]: a change to "" right after a tap on the clear button's end of the field plays Light.
 */
class ClearButtonFeedback internal constructor(private val feedback: () -> MochiFeedback) {
    internal var lastEndTapMs = 0L

    fun wrap(value: String, onValueChange: (String) -> Unit): (String) -> Unit = { v ->
        if (v.isEmpty() && value.isNotEmpty() && SystemClock.uptimeMillis() - lastEndTapMs < 300L) {
            feedback().perform(MochiSoundCue.Light)
        }
        onValueChange(v)
    }

    var modifier: Modifier = Modifier
        internal set
}

@Composable
fun rememberClearButtonFeedback(): ClearButtonFeedback {
    val feedback = rememberMochiFeedback()
    val current by rememberUpdatedState(feedback)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val c = remember { ClearButtonFeedback { current } }
    c.modifier = remember(rtl) {
        Modifier.pointerInput(rtl) {
            val zone = 44.dp.toPx()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val x = if (rtl) size.width - down.position.x else down.position.x
                if (x < size.width - zone) return@awaitEachGesture
                while (true) {
                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                    if (!ch.pressed) {
                        c.lastEndTapMs = SystemClock.uptimeMillis()
                        break
                    }
                }
            }
        }
    }
    return c
}

/** MochiDateField's calendar played Selection when the date changed (inside its popover). */
@Composable
fun dateChange(current: MochiDate, onDateChange: (MochiDate) -> Unit): (MochiDate) -> Unit {
    val feedback = rememberMochiFeedback()
    val date by rememberUpdatedState(current)
    val cb by rememberUpdatedState(onDateChange)
    return remember(feedback) {
        { d ->
            if (d != date) feedback.perform(MochiSoundCue.Selection)
            cb(d)
        }
    }
}
