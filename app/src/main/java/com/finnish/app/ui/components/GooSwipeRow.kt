@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

// Copyright 2026, mochi-compose contributors (original MochiSwipeRow.kt), modified for NEET Tracker v0.6.0.
// SPDX-License-Identifier: Apache-2.0
//
// Mochi's MochiSwipeRow (iOS 26 separate capsules, rubber band, full swipe, one open row at a time, a11y actions)
// with one change: the action capsules are drawn as a gooey chain (capsules joined by metaball necks, v0.7.0 plain paths) instead of
// separate flat capsules. See GooActions below. Gesture handling is Mochi's, untouched.

package com.finnish.app.ui.components

import ui.feice.mochi.list.LocalListCardClip
import ui.feice.mochi.list.ListItemInfo
import ui.feice.mochi.list.LocalListRowGeometry
import ui.feice.mochi.list.MochiListDefaults
import ui.feice.mochi.list.MochiSwipeAction
import ui.feice.mochi.list.SwipeRowGroup
import ui.feice.mochi.list.swipeActionRect
import androidx.compose.ui.draw.drawBehind

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import ui.feice.mochi.basic.Text
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import ui.feice.mochi.anim.MochiMotionTokens
import ui.feice.mochi.anim.MochiMotions
import ui.feice.mochi.effect.content.MochiBlurText
import ui.feice.mochi.effect.content.forPixels
import ui.feice.mochi.effect.elastic.mochiBoundedPressDeform
import ui.feice.mochi.effect.elastic.rubberBand
import ui.feice.mochi.effect.glow.mochiPressGlow
import ui.feice.mochi.effect.glow.rememberMochiGlowState
import ui.feice.mochi.haptic.rememberMochiFeedback
import ui.feice.mochi.shape.ConcentricBottom
import ui.feice.mochi.shape.ConcentricTop
import ui.feice.mochi.shape.MochiCapsule
import ui.feice.mochi.sound.MochiSoundCue
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.utils.MochiHapticProfile

/**
 * 能左右滑出操作按钮的一行（iOS 列表的 swipe actions，iOS 26 的样子：一颗颗分开的胶囊按钮）：
 * - 左滑跟手，露出右侧的操作 [actions]；右滑露出左侧的操作 [leadingActions]（「标为已读」「置顶」那种）
 * - 按钮随露出的宽度从小圆点长成整圆、再横向拉成胶囊，文字跟着淡入；高度上下留白，不贴着行的边
 * - 松手按位置和速度吸附到「打开」或「收回」
 * - 继续滑过 [fullSwipeFraction]：最靠边的那个操作拉满整行（标题贴着手指那一侧），鼓一下并轻震；这时松手就直接执行它
 *   （它是删除的话，整行接着手速滑出去、高度收起，下面的行顶上来）
 * - 点某个操作：它先鼓一下、震一下，再执行
 * - 没有操作的那一侧被橡皮筋拉住；打开时点一下这一行就收回；一次只开一行
 *
 * @param actions 右侧的操作，从右往左排，第一个是左滑到底时执行的那个
 * @param leadingActions 左侧的操作，从左往右排，第一个是右滑到底时执行的那个
 * @param actionWidth 每个操作占的宽度（含按钮之间的间距）
 * @param dividerInset 放在 MochiListSection 里时，这一行下面分隔线的起点
 */
@Composable
fun GooSwipeRow(
    actions: List<MochiSwipeAction>,
    modifier: Modifier = Modifier,
    leadingActions: List<MochiSwipeAction> = emptyList(),
    fullSwipe: Boolean = true,
    fullSwipeFraction: Float = 0.6f,
    dividerInset: Dp = MochiListDefaults.RowPadding,
    actionWidth: Dp = 76.dp,
    background: Color = MochiListDefaults.colors().container,
    hapticProfile: MochiHapticProfile? = null, // v0.41.0: null = inherit (0.7.1 has no Inherit)
    /**
     * v0.44.0 Paper Plane: the task id of a task / list / subtask row whose block carries `Modifier.paperSource(id)`.
     * Its first trailing action (Delete) then turns the block into a paper plane (paperplane/PaperPlane.kt) instead of
     * sliding the row out; the action runs once the list's gap is closed. [NoPaperKey] (everything else) = unchanged.
     */
    paperKey: Long = NoPaperKey,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val cardClip = LocalListCardClip.current
    // 内容往左（负）/ 往右（正）挪了多少 px
    val offset = remember { Animatable(0f) }
    // armT / collapse / pulse 按需懒初始化：未发生全滑、删除或点击按钮前零额外 Animatable 分配
    val anims = remember { SwipeRowAnims() }
    val itemInfo = remember(dividerInset, anims) { ListItemInfo(dividerInset, heightScale = { anims.collapseValue }) }
    // 触发反馈：那颗按钮轻轻鼓一下（0 → 1 → 0）；pulsed 记是哪一颗（右侧第 i 个 = −(i + 1)，左侧 = i + 1）
    var pulsed by remember { mutableIntStateOf(0) }
    val widthHolder = remember { IntArray(1) }
    var armed by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    val performing = remember { booleanArrayOf(false) }
    // 这一行「要停在打开」：开始收回的那一刻就是 false（动画还在走）。接点按的那层只看它，收回途中的点按直接给行本身
    var opened by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val paperMoment = com.finnish.app.ui.components.paperplane.LocalPaperPlane.current
    val paperSurface = com.finnish.app.ui.components.paperplane.LocalPaperSurface.current
    val feedback = rememberMochiFeedback(hapticProfile)
    // Goo haptics: a light pinch-off as the nearest capsule leaves the row edge, a coalesce when it rejoins.
    val reduceGoo = ui.feice.mochi.anim.mochiReduceMotion()
    LaunchedEffect(actions.size, leadingActions.size, reduceGoo, actionWidth) {
        if (reduceGoo) return@LaunchedEffect
        val slot = with(density) { actionWidth.toPx() }
        var last = false
        snapshotFlow {
            val v = offset.value
            val count = if (v < 0f) actions.size else leadingActions.size
            count > 0 && abs(v) >= slot * count * 0.9f
        }.collect { pinched ->
            if (pinched != last) {
                last = pinched
                feedback.perform(if (pinched) MochiSoundCue.LiquidPinchOff else MochiSoundCue.LiquidCoalesce, scale = 0.5f)
            }
        }
    }
    val currentActions by rememberUpdatedState(actions)
    val currentLeading by rememberUpdatedState(leadingActions)
    val slotPx = with(density) { actionWidth.toPx() }
    val openPx = slotPx * actions.size
    val leadPx = slotPx * leadingActions.size
    val settle = MochiMotionTokens.Control
    val openOffsetSpec = remember { MochiMotionTokens.Control.forPixels() }
    val closeOffsetSpec = remember { MochiMotionTokens.Settle.forPixels() }

    // 一次只开一行：开始拖这一行时，让之前打开的那行收回
    val closeRef = remember { arrayOfNulls<(Float) -> Unit>(1) }
    val closeSelf: () -> Unit = remember { { closeRef[0]?.invoke(0f) } }

    fun close(velocity: Float = 0f, startOffset: Float? = null) {
        opened = false
        scope.launch {
            if (startOffset != null && offset.value != startOffset) offset.snapTo(startOffset)
            offset.animateTo(0f, closeOffsetSpec, initialVelocity = velocity)
        }
        if (anims.hasArmT) {
            scope.launch { anims.obtainArmT().animateTo(0f, settle) }
        }
        armed = false
        SwipeRowGroup.closed(closeSelf)
    }
    closeRef[0] = { v -> close(v) }
    DisposableEffect(Unit) { onDispose { SwipeRowGroup.closed(closeSelf) } }

    fun pop(key: Int) {
        pulsed = key
        val pulse = anims.obtainPulse()
        scope.launch {
            pulse.snapTo(0f)
            pulse.animateTo(1f, MochiMotions.responseSpring(0.12f, 0.9f))
            pulse.animateTo(0f, MochiMotions.responseSpring(0.3f, 0.7f))
        }
    }

    /**
     * @param side 操作在哪一侧：-1 = 右侧（左滑露出），1 = 左侧（右滑露出）
     * @param velocity 松手时的速度（滑到底执行时），整行接着这个速度滑出去，不会顿一下
     */
    fun perform(action: MochiSwipeAction, side: Int, velocity: Float = 0f, startOffset: Float? = null, playHaptic: Boolean = true) {
        if (removing || performing[0]) return
        if (playHaptic) {
            if (!AppHaptics.play(if (action.removesRow) AppHaptics.Kind.Heavy else AppHaptics.Kind.Click)) {
                feedback.perform(if (action.removesRow) MochiSoundCue.Destructive else MochiSoundCue.Settle)
            }
        }
        val list = if (side < 0) currentActions else currentLeading
        pop(side * (list.indexOf(action) + 1))
        // v0.44.0: Delete on a task / list / subtask becomes a paper plane; the gap closes, then the delete runs.
        val plane = if (paperKey != NoPaperKey && side < 0 && list.indexOf(action) == 0) paperMoment?.begin(paperKey, paperSurface) else null
        if (plane != null) {
            removing = true
            opened = false
            armed = false
            SwipeRowGroup.closed(closeSelf)
            // The row's content slides home on the lifted paper (capsules shrink away), then its pixels are captured.
            scope.launch {
                if (anims.hasArmT) launch { anims.obtainArmT().animateTo(0f, settle) }
                if (startOffset != null && offset.value != startOffset) offset.snapTo(startOffset)
                offset.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 1f, stiffness = 2700f), initialVelocity = velocity)
                plane.rowAtRest()
            }
            scope.launch {
                // v0.44.1: the safety stretches with Paper Plane slow motion (the gap closes [slow] x later).
                val slow = paperMoment?.slow ?: 1f
                withTimeoutOrNull(if (slow == 1f) 1500L else (1500f * slow).toLong()) { plane.collapsed.await() }
                action.onClick()
            }
            return
        }
        if (!action.removesRow) {
            performing[0] = true
            armed = false
            // 先鼓一下，看得见「点到了」，再收回；防重入锁持续到 close() 开始
            scope.launch {
                try {
                    delay(120)
                } finally {
                    performing[0] = false
                }
                close()
                action.onClick()
            }
            return
        }
        removing = true
        opened = false
        SwipeRowGroup.closed(closeSelf)
        val armT = anims.obtainArmT()
        val collapse = anims.obtainCollapse()
        scope.launch {
            cardClip?.let { it.heightAnimations++ }
            try {
                // 整行接着手速滑出去（第一个按钮跟着拉满），滑到大半时高度开始收起，收完才通知删除
                launch { armT.animateTo(1f, settle) }
                val slide = launch {
                    if (startOffset != null && offset.value != startOffset) offset.snapTo(startOffset)
                    offset.animateTo(side * widthHolder[0].toFloat(), closeOffsetSpec, initialVelocity = velocity)
                }
                delay(140)
                collapse.animateTo(0f, MochiMotionTokens.Settle)
                slide.join()
                action.onClick()
            } finally {
                cardClip?.let { it.heightAnimations-- }
            }
        }
    }

    val performRef = remember { arrayOfNulls<(MochiSwipeAction, Int) -> Unit>(1) }
    performRef[0] = { action, side -> perform(action, side) }
    val a11yActions = remember(leadingActions, actions) {
        buildList(leadingActions.size + actions.size) {
            leadingActions.forEach { a ->
                add(
                    CustomAccessibilityAction(a.label) {
                        performRef[0]?.invoke(a, 1)
                        true
                    },
                )
            }
            actions.forEach { a ->
                add(
                    CustomAccessibilityAction(a.label) {
                        performRef[0]?.invoke(a, -1)
                        true
                    },
                )
            }
        }
    }

    // 静止态（99% 的列表行从不被左滑）不组合隐藏的操作胶囊按钮子树，仅在对应侧滑开时按需挂载
    val showTrailing by remember { derivedStateOf { offset.value < 0f } }
    val showLeading by remember { derivedStateOf { offset.value > 0f } }
    val open = showTrailing || showLeading

    Layout(
        modifier = modifier
            .layoutId(itemInfo)
            .onSizeChanged { widthHolder[0] = it.width }
            // 首末补白是这一行的可见区域；静止未滑开且未收起时跳过 clipRect，删除/滑开时裁到完整可见区域
            .drawWithContent {
                if (offset.value == 0f && anims.collapseValue >= 1f) {
                    drawContent()
                } else {
                    clipRect(top = -itemInfo.extraTop, bottom = size.height + itemInfo.extraBottom) {
                        this@drawWithContent.drawContent()
                    }
                }
            }
            .pointerInput(openPx, leadPx, fullSwipe, fullSwipeFraction) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (removing || performing[0]) return@awaitEachGesture
                    val tracker = VelocityTracker()
                    tracker.addPosition(down.uptimeMillis, down.position)
                    val start = offset.value
                    val wasOpened = opened
                    val startSide = when {
                        start < -0.5f -> -1
                        start > 0.5f -> 1
                        else -> 0
                    }
                    val slop = viewConfiguration.touchSlop
                    val edgePassThrough = !wasOpened && startSide == 0 && leadPx == 0f && down.position.x < EdgeBackZone.toPx()
                    var dx = 0f
                    var dy = 0f
                    var claimed = false
                    val activePointerId = down.id
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == activePointerId }
                        if (ch == null || !ch.pressed) {
                            // 打开时轻点非按钮区域 = 收回（点在操作按钮上时子级已消费 up，此处不抢）
                            if (wasOpened && ch != null && !ch.isConsumed) close()
                            return@awaitEachGesture
                        }
                        if (ch.isConsumed) return@awaitEachGesture
                        tracker.addPosition(ch.uptimeMillis, ch.position)
                        dx += ch.position.x - ch.previousPosition.x
                        dy += ch.position.y - ch.previousPosition.y
                        // 纵向滚动优先：明显竖划时立即放手给外层列表
                        if (!wasOpened && abs(dy) > slop && abs(dy) >= abs(dx)) return@awaitEachGesture
                        // 关闭态且无右滑操作时，屏幕左边缘起始的右滑让给导航返回手势
                        if (edgePassThrough && dx > slop) return@awaitEachGesture
                        if (abs(dx) > slop && (wasOpened || abs(dx) > abs(dy) * HorizontalAngleRatio)) {
                            ch.consume()
                            claimed = true
                            break
                        }
                    }
                    if (!claimed) return@awaitEachGesture
                    val over = dx - sign(dx) * slop
                    var raw = start + over
                    // 锁住本次手势所属的一侧：从打开的一侧往回甩过 0 时只归零收回，不能直接甩开对侧
                    val gestureSide = if (startSide != 0) {
                        startSide
                    } else if (raw < 0f) {
                        -1
                    } else {
                        1
                    }
                    SwipeRowGroup.opened(closeSelf)
                    opened = true
                    // v0.9.0: a real swipe (the guide's swipe beat completes, the swipe tip retires).
                    com.finnish.app.ui.guide.GuideBus.fire(com.finnish.app.ui.guide.Signal.Swiped)
                    // 单协程串行消费最新拖动目标，避免每帧 launch snapTo 与松手 animateTo 竞争 MutatorMutex 导致卡半开
                    var lastClamped = start
                    val dragChannel = Channel<Float>(Channel.CONFLATED)
                    val dragJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                        for (target in dragChannel) {
                            offset.snapTo(target)
                        }
                    }
                    fun apply(r: Float) {
                        val prevClamped = lastClamped
                        val w = (if (widthHolder[0] > 0) widthHolder[0] else size.width).toFloat().coerceAtLeast(1f)
                        val maxOpenPx = (w - 48.dp.toPx()).coerceAtLeast(0f)
                        val effOpenPx = min(openPx, maxOpenPx)
                        val effLeadPx = min(leadPx, maxOpenPx)
                        val trailingArm = max(w * fullSwipeFraction, effOpenPx + 32.dp.toPx())
                        val leadingArm = max(w * fullSwipeFraction, effLeadPx + 32.dp.toPx())
                        val canFullTrailing = fullSwipe && effOpenPx > 0f && trailingArm < w * 0.95f
                        val canFullLeading = fullSwipe && effLeadPx > 0f && leadingArm < w * 0.95f
                        val clamped = when {
                            startSide < 0 && r > 0f -> if (leadPx > 0f) 0f else rubberBand(r, w, 16.dp.toPx())
                            startSide > 0 && r < 0f -> if (openPx > 0f) 0f else -rubberBand(-r, w, 16.dp.toPx())
                            gestureSide < 0 && r > 0f && leadPx > 0f -> 0f
                            gestureSide > 0 && r < 0f && openPx > 0f -> 0f
                            r > 0f && effLeadPx == 0f -> rubberBand(r, w, 24.dp.toPx())
                            r < 0f && effOpenPx == 0f -> -rubberBand(-r, w, 24.dp.toPx())
                            !canFullTrailing && r < -effOpenPx -> -effOpenPx + rubberBand(r + effOpenPx, w, 32.dp.toPx())
                            !canFullLeading && r > effLeadPx -> effLeadPx + rubberBand(r - effLeadPx, w, 32.dp.toPx())
                            else -> r.coerceIn(-w, w)
                        }
                        lastClamped = clamped
                        dragChannel.trySend(clamped)
                        val sideOpenPx = if (clamped < 0f) {
                            effOpenPx
                        } else if (clamped > 0f) {
                            effLeadPx
                        } else {
                            0f
                        }
                        val armThreshold = max(w * fullSwipeFraction, sideOpenPx + 32.dp.toPx())
                        val disarmMarginPx = FullSwipeDisarmMargin.toPx()
                        val outward = abs(clamped) > abs(prevClamped)
                        val canArm = fullSwipe && sideOpenPx > 0f && armThreshold < w * 0.95f
                        val nowArmed = canArm && if (!armed) {
                            abs(clamped) > armThreshold && outward
                        } else {
                            abs(clamped) > (armThreshold - disarmMarginPx).coerceAtLeast(0f)
                        }
                        if (nowArmed != armed) {
                            armed = nowArmed
                            if (!AppHaptics.play(AppHaptics.Kind.Click, if (nowArmed) 1f else 0.6f)) feedback.threshold(nowArmed)
                            if (nowArmed) {
                                pop(if (clamped < 0f) -1 else 1)
                            }
                            val armT = anims.obtainArmT()
                            scope.launch { armT.animateTo(if (nowArmed) 1f else 0f, MochiMotions.responseSpring(0.25f, 0.8f)) }
                        }
                    }
                    var settledNormally = false
                    try {
                        apply(raw)
                        var completedDrag = false
                        while (true) {
                            val ev = awaitPointerEvent(PointerEventPass.Initial)
                            val c = ev.changes.firstOrNull { it.id == activePointerId } ?: break
                            if (!c.pressed) {
                                if (!c.isConsumed) {
                                    c.consume()
                                    completedDrag = true
                                }
                                break
                            }
                            if (c.isConsumed) break
                            tracker.addPosition(c.uptimeMillis, c.position)
                            val stepDx = c.position.x - c.previousPosition.x
                            if (stepDx != 0f) {
                                raw += stepDx
                                apply(raw)
                            }
                            c.consume()
                        }
                        dragChannel.close()
                        dragJob.cancel()
                        if (!completedDrag) return@awaitEachGesture
                        settledNormally = true
                        val v = tracker.calculateVelocity().x
                        val cur = lastClamped
                        val fling = SwipeFlingVelocity.toPx()
                        // 已从一侧跨回 0（或反向橡皮筋）、或松手时正朝反方向猛甩取消：直接带速度收回，绝不误触发全滑删除或打开对侧
                        val cancellingFling = (cur < 0f && v >= fling) || (cur > 0f && v <= -fling)
                        if ((gestureSide < 0 && cur >= 0f) || (gestureSide > 0 && cur <= 0f) || cancellingFling) {
                            close(v, startOffset = cur)
                            return@awaitEachGesture
                        }
                        val side = if (cur < 0f) {
                            -1
                        } else if (cur > 0f) {
                            1
                        } else {
                            gestureSide
                        }
                        val first = (if (side < 0) currentActions else currentLeading).firstOrNull()
                        if (armed && first != null && cur != 0f) {
                            perform(first, side, v, startOffset = cur, playHaptic = false)
                            return@awaitEachGesture
                        }
                        val w = (if (widthHolder[0] > 0) widthHolder[0] else size.width).toFloat().coerceAtLeast(1f)
                        val maxOpenPx = (w - 48.dp.toPx()).coerceAtLeast(0f)
                        val effOpenPx = min(openPx, maxOpenPx)
                        val effLeadPx = min(leadPx, maxOpenPx)
                        // 甩得够快就按方向开合（往外甩打开、往回甩收起，滑了多远不管）；慢慢松手才按位置 + 速度投影判断。
                        val projected = cur + v * 0.15f
                        val toward = when {
                            abs(v) >= fling -> if (cur < 0f) v < 0f else v > 0f
                            cur < 0f -> projected < -effOpenPx / 2f
                            else -> projected > effLeadPx / 2f
                        }
                        when {
                            effOpenPx > 0f && cur < 0f && toward -> {
                                opened = true
                                SwipeRowGroup.opened(closeSelf)
                                scope.launch {
                                    if (offset.value != cur) offset.snapTo(cur)
                                    offset.animateTo(-effOpenPx, openOffsetSpec, initialVelocity = v)
                                }
                            }

                            effLeadPx > 0f && cur > 0f && toward -> {
                                opened = true
                                SwipeRowGroup.opened(closeSelf)
                                scope.launch {
                                    if (offset.value != cur) offset.snapTo(cur)
                                    offset.animateTo(effLeadPx, openOffsetSpec, initialVelocity = v)
                                }
                            }

                            else -> close(v, startOffset = cur)
                        }
                    } finally {
                        dragChannel.close()
                        dragJob.cancel()
                        if (!settledNormally && !removing) {
                            close(startOffset = lastClamped)
                        }
                    }
                }
            }
            .semantics {
                if (!removing && a11yActions.isNotEmpty()) {
                    customActions = a11yActions
                }
            },
        content = {
            val pulseOf = { key: Int -> if (pulsed == key) anims.pulseValue else 0f }
            if (showTrailing && actions.isNotEmpty()) {
                SwipeActions(
                    actions,
                    slotPx,
                    revealed = { (-offset.value).coerceAtLeast(0f) },
                    armT = { if (offset.value < 0f) anims.armTValue else 0f },
                    pulse = { pulseOf(-(it + 1)) },
                    heightScale = { anims.collapseValue },
                    itemInfo = itemInfo,
                    fromEnd = true,
                ) { perform(it, -1) }
            }
            if (showLeading && leadingActions.isNotEmpty()) {
                SwipeActions(
                    leadingActions,
                    slotPx,
                    revealed = { offset.value.coerceAtLeast(0f) },
                    armT = { if (offset.value > 0f) anims.armTValue else 0f },
                    pulse = { pulseOf(it + 1) },
                    heightScale = { anims.collapseValue },
                    itemInfo = itemInfo,
                    fromEnd = false,
                ) { perform(it, 1) }
            }

            // 平时（没滑开）不画底色：分组卡片自己有底色和圆角，行再盖一块不透明的直角底色，会把首末行的圆角盖成直角。
            // 滑开时才画，这时分组卡片按圆角裁切（openCount 和这里是同一次重组里变的），底色也跟着是圆角
            if (open) {
                DisposableEffect(Unit) {
                    SwipeRowGroup.openCount++
                    onDispose { SwipeRowGroup.openCount-- }
                }
            }
            Box(
                Modifier
                    .then(SwipeOffsetElement(offset))
                    .drawBehind {
                        if (open) {
                            drawRect(
                                background,
                                Offset(0f, -itemInfo.extraTop),
                                Size(
                                    size.width,
                                    size.height * anims.collapseValue.coerceIn(0f, 1f) + itemInfo.extraTop + itemInfo.extraBottom,
                                ),
                            )
                        }
                    },
            ) {
                CompositionLocalProvider(LocalListRowGeometry provides itemInfo, content = content)
                // 打开时盖一层接住轻点（收回），不让下面的行收到点击；开始收回的那一刻就撤掉
                if (opened) {
                    Box(
                        Modifier
                            .matchParentSize()
                            .pointerInput(Unit) {
                                detectTapGestures {
                                    if (!removing && !performing[0]) close()
                                }
                            },
                    )
                }
            }
        },
    ) { measurables, constraints ->
        // Actions never determine row height or publish text anchors. Explicit body guides keep
        // the card's measurement from laying out actions before it has resolved edge padding.
        val body = measurables.last().measure(constraints.copy(minHeight = 0))
        val rowWidth = constraints.constrainWidth(body.width)
        itemInfo.fullHeight = body.height
        val rowHeight = (body.height * anims.collapseValue.coerceIn(0f, 1f)).roundToInt()
        val guides: Map<AlignmentLine, Int> = if (itemInfo.ownsVerticalInsets) {
            emptyMap()
        } else {
            val topGuide = body[ConcentricTop]
            val botGuide = body[ConcentricBottom]
            if (topGuide == AlignmentLine.Unspecified && botGuide == AlignmentLine.Unspecified) {
                emptyMap()
            } else {
                buildMap<AlignmentLine, Int>(2) {
                    if (topGuide != AlignmentLine.Unspecified) put(ConcentricTop, topGuide)
                    if (botGuide != AlignmentLine.Unspecified) put(ConcentricBottom, botGuide)
                }
            }
        }
        val actionLayerCount = measurables.size - 1
        val actionConstraints = if (actionLayerCount > 0) Constraints.fixed(rowWidth, body.height) else Constraints()
        val layer0 = if (actionLayerCount >= 1) measurables[0].measure(actionConstraints) else null
        val layer1 = if (actionLayerCount >= 2) measurables[1].measure(actionConstraints) else null
        layout(rowWidth, rowHeight, guides) {
            layer0?.place(0, 0)
            layer1?.place(0, 0)
            body.place(0, 0)
        }
    }
}

private val GooFuse = 14.dp

private fun smoothstepGoo(e0: Float, e1: Float, x: Float): Float {
    val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** Centre of the end circle of capsule [r] (radius [radius]) that faces [toward]. */
private fun facingCentre(r: Rect, radius: Float, toward: Rect): Offset {
    val y = r.center.y
    return if (toward.center.x >= r.center.x) Offset(r.right - radius, y) else Offset(r.left + radius, y)
}

/**
 * Metaball neck (the classic two-circle bridge) from the circle at [ca] (radius [ra]) to the facing end of capsule [b],
 * filled with a gradient from [colorA] to [colorB]. [reach] = how far apart (gap between the circles) the neck still
 * holds; it thins smoothly to nothing as the gap grows to [reach], so it pinches off instead of snapping. Plain path
 * drawing: same result on every GPU.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.gooNeck(
    path: androidx.compose.ui.graphics.Path,
    ca: Offset,
    ra: Float,
    b: Rect,
    colorA: Color,
    colorB: Color,
    reach: Float,
) {
    val rb = min(b.width, b.height) / 2f
    if (ra < 0.5f || rb < 0.5f || reach <= 0.5f) return
    val cb = if (b.center.x >= ca.x) Offset(b.left + rb, b.center.y) else Offset(b.right - rb, b.center.y)
    val dx = cb.x - ca.x
    val dy = cb.y - ca.y
    val d = kotlin.math.sqrt(dx * dx + dy * dy)
    if (d <= abs(ra - rb) + 0.5f) return // one circle inside the other: no neck needed
    val gap = d - ra - rb
    if (gap >= reach) return
    val v = 0.5f * (1f - smoothstepGoo(0f, reach, gap.coerceAtLeast(0f)))
    if (v <= 0.01f) return
    val pi = Math.PI.toFloat()
    val overlap = d < ra + rb
    val u1 = if (overlap) kotlin.math.acos(((ra * ra + d * d - rb * rb) / (2f * ra * d)).coerceIn(-1f, 1f)) else 0f
    val u2 = if (overlap) kotlin.math.acos(((rb * rb + d * d - ra * ra) / (2f * rb * d)).coerceIn(-1f, 1f)) else 0f
    val between = kotlin.math.atan2(dy, dx)
    val maxSpread = kotlin.math.acos(((ra - rb) / d).coerceIn(-1f, 1f))
    val a1 = between + u1 + (maxSpread - u1) * v
    val a2 = between - u1 - (maxSpread - u1) * v
    val a3 = between + pi - u2 - (pi - u2 - maxSpread) * v
    val a4 = between - pi + u2 + (pi - u2 - maxSpread) * v
    fun at(c: Offset, r: Float, ang: Float) = Offset(c.x + r * kotlin.math.cos(ang), c.y + r * kotlin.math.sin(ang))
    val p1 = at(ca, ra, a1)
    val p2 = at(ca, ra, a2)
    val p3 = at(cb, rb, a3)
    val p4 = at(cb, rb, a4)
    val p13 = (p1 - p3).getDistance()
    val d2 = min(v * 2.4f, p13 / (ra + rb)) * min(1f, d * 2f / (ra + rb))
    val h1 = at(p1, ra * d2, a1 - pi / 2f)
    val h2 = at(p2, ra * d2, a2 + pi / 2f)
    val h3 = at(p3, rb * d2, a3 + pi / 2f)
    val h4 = at(p4, rb * d2, a4 - pi / 2f)
    path.rewind()
    path.moveTo(p1.x, p1.y)
    path.cubicTo(h1.x, h1.y, h3.x, h3.y, p3.x, p3.y)
    path.lineTo(p4.x, p4.y)
    path.cubicTo(h4.x, h4.y, h2.x, h2.y, p2.x, p2.y)
    path.close()
    val brush = if (colorA == colorB) {
        androidx.compose.ui.graphics.SolidColor(colorA)
    } else {
        androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(colorA, colorB), startX = ca.x, endX = cb.x)
    }
    drawPath(path, brush)
}

/** 松手时甩得比这快就按方向开合：短短一甩也能打开（只走了一小段，按位置投影会弹回去） */
private val SwipeFlingVelocity = 250.dp

/** 全滑武装后往回退的解除迟滞余量，防止停在阈值边微抖连震 */
private val FullSwipeDisarmMargin = 12.dp

/** 左边缘留给全屏/系统侧滑返回手势的热区（关闭态且无右滑操作时放行） */
private val EdgeBackZone = 24.dp

/** 横向滑动接手的横纵位移比阈值，避免斜划滚列表误触左滑行 */
private const val HorizontalAngleRatio = 1.35f

/** 按钮之间、按钮和行边的间距 */
private val ActionGap = 8.dp

/** 胶囊上、下与外侧边界使用相同内缩。 */
private val ActionInset = 8.dp

/** Least space between a swipe action's icon and its capsule's edge (v0.7.0). */
private val IconPad = 5.dp

/** 按需懒创建全滑、删除收起与触发脉动动画，静止列表行零额外 Animatable 分配 */
@Stable
private class SwipeRowAnims {
    private var armTAnim: Animatable<Float, AnimationVector1D>? by mutableStateOf(null)
    private var collapseAnim: Animatable<Float, AnimationVector1D>? by mutableStateOf(null)
    private var pulseAnim: Animatable<Float, AnimationVector1D>? by mutableStateOf(null)

    val hasArmT: Boolean get() = armTAnim != null
    val armTValue: Float get() = armTAnim?.value ?: 0f
    val collapseValue: Float get() = collapseAnim?.value ?: 1f
    val pulseValue: Float get() = pulseAnim?.value ?: 0f

    fun obtainArmT(): Animatable<Float, AnimationVector1D> = armTAnim ?: Animatable(0f).also { armTAnim = it }

    fun obtainCollapse(): Animatable<Float, AnimationVector1D> = collapseAnim ?: Animatable(1f).also { collapseAnim = it }

    fun obtainPulse(): Animatable<Float, AnimationVector1D> = pulseAnim ?: Animatable(0f).also { pulseAnim = it }
}

private data class SwipeOffsetElement(val offset: Animatable<Float, AnimationVector1D>) : ModifierNodeElement<SwipeOffsetNode>() {
    override fun create(): SwipeOffsetNode = SwipeOffsetNode(offset)

    override fun update(node: SwipeOffsetNode) {
        node.offset = offset
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "mochiSwipeOffset"
    }
}

private class SwipeOffsetNode(var offset: Animatable<Float, AnimationVector1D>) :
    Modifier.Node(),
    LayoutModifierNode {
    private val layerBlock: GraphicsLayerScope.() -> Unit = { translationX = offset.value }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val p = measurable.measure(constraints)
        return layout(p.width, p.height) {
            if (offset.value != 0f) {
                p.placeWithLayer(0, 0, layerBlock = layerBlock)
            } else {
                p.place(0, 0)
            }
        }
    }
}

/**
 * 一侧的操作按钮；[fromEnd] = 从右边排起（右侧操作），否则从左边排起。
 *
 * 几何（每帧按露出的宽度 R 算，距离从这一侧的边量起）：
 * - n 个按钮平分 R，每个占一格；按钮宽 = 格宽 − 间距，高 = min(按钮高, 宽)：
 *   露出很少时是一颗小圆点，长到按钮高之前一直是正圆，之后横向拉成胶囊
 * - 滑过阈值（armT → 1）：第一个按钮的格子拉满整个 R，其余的格子收成 0（缩小、淡出到第一个下面）
 */
@Composable
private fun SwipeActions(
    actions: List<MochiSwipeAction>,
    slotPx: Float,
    revealed: () -> Float,
    armT: () -> Float,
    pulse: (Int) -> Float,
    heightScale: () -> Float,
    itemInfo: ListItemInfo,
    fromEnd: Boolean,
    onPerform: (MochiSwipeAction) -> Unit,
) {
    if (actions.isEmpty()) return
    val density = LocalDensity.current
    val gap = with(density) { ActionGap.toPx() }
    val inset = with(density) { ActionInset.toPx() }
    val natural = slotPx - gap
    val n = actions.size
    val dimensions = remember { FloatArray(2) }
    val cachedFrames = remember(n) { Array(n) { Rect.Zero } }
    val cachedPlaceables = remember(n) { arrayOfNulls<Placeable>(n) }
    val shape = MochiCapsule

    fun visualHeight(): Float = dimensions[1] * heightScale().coerceIn(0f, 1f) + itemInfo.extraTop + itemInfo.extraBottom

    fun frame(i: Int): Rect = swipeActionRect(
        dimensions[0], visualHeight(), revealed(), n, i, armT(), inset, gap, fromEnd, slotPx,
    ).translate(Offset(0f, -itemInfo.extraTop))

    val reduce = ui.feice.mochi.anim.mochiReduceMotion()
    val fuseMax = with(density) { GooFuse.toPx() }
    val neck = remember { androidx.compose.ui.graphics.Path() }
    // v0.7.0: the goo is drawn with plain paths (capsules + a metaball neck, see gooNeck) instead of Mochi's metaball
    // renderer. On the owner's phone (Android 15 GPU) the renderer's two-colour pass made the trailing (swipe-left)
    // capsules vanish; plain paths draw the same on every GPU and on both sides.
    val goo = Modifier.drawBehind {
        if (revealed() <= 0.5f) return@drawBehind
        val frames = Array(n) { frame(it) }
        // How far the row is open on this side: 0..1 (more while over-dragging).
        val open = (revealed() / (n * slotPx).coerceAtLeast(1f)).coerceIn(0f, 1.5f)
        val t = armT().coerceIn(0f, 1f)
        val nearestIndex = (n - 1 downTo 0).firstOrNull { frames[it].width > 0.5f && frames[it].height > 0.5f }
        if (!reduce && nearestIndex != null) {
            // 1. The capsule nearest the row is pulled out of the row's edge: a bump on the edge joined to it by a
            //    neck that thins as the row opens and pinches off just before it is fully open.
            val nearest = frames[nearestIndex]
            val tether = 1f - smoothstepGoo(0.55f, 0.95f, open)
            val edgeX = if (fromEnd) dimensions[0] - revealed() else revealed()
            val rootR = nearest.height * 0.36f * tether
            val c0 = actions[nearestIndex].color
            if (rootR > 0.5f) {
                val rootColor = c0.copy(alpha = c0.alpha * tether.coerceIn(0f, 1f))
                drawCircle(rootColor, rootR, Offset(edgeX, nearest.center.y))
                gooNeck(neck, Offset(edgeX, nearest.center.y), rootR, nearest, rootColor, c0, fuseMax * tether + rootR)
            }
            // 2. Neighbouring capsules: separate at rest (iOS 26); when a full swipe arms, the first one swallows the
            //    others through necks and splits back off them on the way back.
            if (t > 0.001f) {
                for (i in n - 2 downTo 0) {
                    val a = frames[i + 1]
                    val b = frames[i]
                    if (a.width <= 0.5f || a.height <= 0.5f || b.width <= 0.5f || b.height <= 0.5f) continue
                    val ra = min(a.width, a.height) / 2f
                    gooNeck(neck, facingCentre(a, ra, toward = b), ra, b, actions[i + 1].color, actions[i].color, fuseMax * t)
                }
            }
        }
        // 3. The capsules themselves, the first one (the full-swipe one) on top.
        for (i in n - 1 downTo 0) {
            val f = frames[i]
            if (f.width <= 0f || f.height <= 0f) continue
            val r = min(f.width, f.height) / 2f
            drawRoundRect(actions[i].color, f.topLeft, f.size, androidx.compose.ui.geometry.CornerRadius(r))
        }
    }

    Layout(
        modifier = goo,
        content = {
            actions.forEachIndexed { i, action ->
                SwipeActionButton(
                    action,
                    // 文字：随按钮长大淡入、放大；第一个拉满整行时贴着手指那一侧
                    labelAlpha = {
                        val w = frame(i).width
                        ((w - natural * 0.55f) / (natural * 0.4f)).coerceIn(0f, 1f)
                    },
                    labelBias = { if (i == 0) armT().coerceIn(0f, 1f) * (if (fromEnd) -1f else 1f) else 0f },
                    natural = natural,
                    pulse = { pulse(i) },
                    shape = shape,
                    bounds = {
                        val f = frame(i)
                        val h = visualHeight()
                        val guard = min(inset / 2f, h / 2f)
                        Rect(
                            max(guard, f.left - gap / 2f) - f.left,
                            -itemInfo.extraTop + guard - f.top,
                            min(dimensions[0] - guard, f.right + gap / 2f) - f.left,
                            h - itemInfo.extraTop - guard - f.top,
                        )
                    },
                ) { onPerform(action) }
            }
        },
    ) { measurables, c ->
        val rowW = c.maxWidth
        dimensions[0] = rowW.toFloat()
        dimensions[1] = c.maxHeight.toFloat()
        layout(rowW, c.maxHeight) {
            // The card resolves first/last padding after measuring the body. Measure buttons
            // here, with those final insets, so their size and position update in the same pass.
            val count = min(n, measurables.size)
            for (i in 0 until count) {
                val f = frame(i)
                cachedFrames[i] = f
                cachedPlaceables[i] = measurables[i].measure(
                    Constraints.fixed(f.width.roundToInt().coerceAtLeast(0), f.height.roundToInt().coerceAtLeast(0)),
                )
            }
            // 后面的先放：第一个（滑到底时拉满的那个）画在最上面
            for (i in count - 1 downTo 0) {
                val p = cachedPlaceables[i] ?: continue
                val f = cachedFrames[i]
                p.place(f.left.roundToInt(), f.top.roundToInt())
            }
        }
    }
}

@Composable
private fun SwipeActionButton(
    action: MochiSwipeAction,
    labelAlpha: () -> Float,
    labelBias: () -> Float,
    natural: Float,
    pulse: () -> Float,
    shape: androidx.compose.ui.graphics.Shape,
    bounds: () -> Rect,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .mochiBoundedPressDeform(
                scale = 1.02f,
                follow = 2.dp,
                extraScale = { 1f + 0.03f * pulse().coerceIn(0f, 1f) },
                bounds = bounds,
            )
            .mochiPressGlow(rememberMochiGlowState(), shape)
            .clip(CircleShape)
            .semantics {
                contentDescription = action.label
                role = androidx.compose.ui.semantics.Role.Button
            }
            .pointerInput(action) { detectTapGestures { onClick() } },
    ) {
        // 文字区固定是静止时按钮的宽度：按钮窄的时候被裁掉一部分（同时淡出），拉宽时按 bias 从居中滑到贴边
        Layout(
            modifier =             Modifier
                .layout { m, c ->
                    val w = natural.roundToInt()
                    val p = m.measure(Constraints(maxWidth = w, maxHeight = max(c.maxHeight, 1)))
                    layout(c.maxWidth, c.maxHeight) {
                        val free = c.maxWidth - w
                        val x = free / 2f * (1f + labelBias())
                        p.place(x.roundToInt() + (w - p.width) / 2, (c.maxHeight - p.height) / 2)
                    }
                }
                .wrapContentSize()
                .graphicsLayer {
                    val f = labelAlpha()
                    alpha = f
                    scaleX = 0.8f + 0.2f * f
                    scaleY = 0.8f + 0.2f * f
                },
            content = {
                // v0.7.0: icon only (the label is the button's content description and the row's a11y action).
                // v0.6.0 stacked icon over label, which overlapped the capsule's top and bottom on the owner's phone.
                action.icon?.invoke(action.contentColor)
                    ?: Text(action.label.take(1), color = action.contentColor, style = MochiTheme.textStyles.labelLarge, maxLines = 1)
            },
        ) { ms, c ->
            // The icon is scaled down (never up) so it always fits inside the capsule with IconPad around it, whatever
            // the row height, text size or interface size.
            val p = ms.first().measure(Constraints())
            val pad = IconPad.roundToPx()
            val availH = if (c.hasBoundedHeight) c.maxHeight - 2 * pad else Int.MAX_VALUE
            val availW = if (c.hasBoundedWidth) c.maxWidth - 2 * pad else Int.MAX_VALUE
            val fit = min(1f, min(availH.toFloat() / p.height.coerceAtLeast(1), availW.toFloat() / p.width.coerceAtLeast(1)))
                .coerceAtLeast(0.2f)
            val w = if (c.hasBoundedWidth) min(p.width, c.maxWidth) else p.width
            val h = if (c.hasBoundedHeight) min(p.height, c.maxHeight) else p.height
            layout(w, h) {
                p.placeWithLayer((w - p.width) / 2, (h - p.height) / 2) {
                    scaleX = fit
                    scaleY = fit
                }
            }
        }
    }
}

/** [GooSwipeRow] without a paper plane. */
const val NoPaperKey = Long.MIN_VALUE
