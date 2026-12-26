package com.finnish.app.ui.today

import ui.feice.mochi.theme.feedback
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.finnish.app.ui.AddButtonAnchor
import com.finnish.app.ui.theme.LocalSettings
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import ui.feice.mochi.anim.mochiReduceMotion
import ui.feice.mochi.basic.MochiTabBarDefaults
import ui.feice.mochi.effect.metaball.MochiBlob
import ui.feice.mochi.effect.metaball.MochiMetaballColors
import ui.feice.mochi.effect.metaball.MochiMetaballFrame
import ui.feice.mochi.effect.metaball.drawMochiMetaball
import ui.feice.mochi.effect.metaball.proximityFuse
import ui.feice.mochi.effect.metaball.rememberMochiMetaballRenderer
import ui.feice.mochi.theme.MochiDefaults
import ui.feice.mochi.theme.MochiTheme
import kotlin.math.max
import kotlin.math.min

/** Open / close requests for the add-task sheet (the tab bar +, the "New task" row and the widget's + use it). */
@Stable
class AddSheetState {
    var open by mutableStateOf(false)
        private set
    /** v0.14.0: what is being edited (swipe right > Edit, or the long-press menu); null = a new task. */
    var target by mutableStateOf<EditTarget?>(null)
        private set

    /** v0.21.0: the day a new task starts on (the day sheet's "New Task"); null = today. */
    var presetDay by mutableStateOf<Long?>(null)
        private set

    fun show(day: Long? = null) {
        target = null
        presetDay = day
        open = true
    }

    /** v0.14.0: the same sheet, filled with [t] (title, and for a task its day and time). */
    fun edit(t: EditTarget) {
        target = t
        presetDay = null
        open = true
    }

    fun hide() { open = false }
}

val LocalAddSheet = staticCompositionLocalOf<AddSheetState?> { null }

/*
 * The new-task sheet, grown out of the tab bar's round + with a gooey (metaball) morph, iOS 26 style:
 * the + stretches up out of the button as a soft pill (top edge on the fastest spring), pinches off through a
 * metaball neck as its bottom edge lifts, then spreads sideways into the sheet (side edges on the slowest spring,
 * so it squashes as it lands) while the form fades in. The + itself turns 45 degrees into a close x.
 * Dismiss (x, scrim tap, back, or a drag down) runs it backwards and the blob melts back into the button.
 *
 * Every frame is draw phase only (one Canvas reading four Animatables; Mochi's AGSL metaball on Android 13+,
 * path union below), so the morph runs at the display's full rate. The sheet sits above the tab bar, and above the
 * keyboard while typing (the target follows the IME inset every frame).
 */
@Composable
fun GooeyAddSheet(
    state: AddSheetState,
    anchor: AddButtonAnchor,
    onAdd: (title: String, subtasks: List<String>, day: java.time.LocalDate, minute: Int?) -> Unit,
    onEdit: (target: EditTarget, title: String, day: java.time.LocalDate, minute: Int?) -> Unit,
) {
    val reduce = mochiReduceMotion()
    val settings = LocalSettings.current
    val speed = settings.speed.factor
    val density = LocalDensity.current
    val top = remember { Animatable(0f) }
    val bottom = remember { Animatable(0f) }
    val sides = remember { Animatable(0f) }
    val drag = remember { Animatable(0f) }
    var composed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    if (state.open) composed = true

    val feedback = MochiTheme.feedback
    val wasOpen = remember { booleanArrayOf(false) }
    LaunchedEffect(state.open) {
        // Haptics: a soft rise as the blob leaves the +, a lighter settle as it melts back (none on first composition).
        if (state.open != wasOpen[0]) {
            if (!com.finnish.app.ui.components.AppHaptics.play(com.finnish.app.ui.components.AppHaptics.Kind.Click, if (state.open) 1f else 0.7f)) {
                feedback.perform(if (state.open) ui.feice.mochi.sound.MochiSoundCue.Rise else ui.feice.mochi.sound.MochiSoundCue.Settle, scale = if (state.open) 0.8f else 0.6f)
            }
            wasOpen[0] = state.open
        }
        if (state.open) drag.snapTo(0f)
        val target = if (state.open) 1f else 0f
        fun s(damping: Float, stiffness: Float): AnimationSpec<Float> =
            if (reduce) snap() else spring(dampingRatio = damping, stiffness = stiffness * speed * speed, visibilityThreshold = 0.001f)
        coroutineScope {
            if (state.open) {
                launch { top.animateTo(target, s(0.74f, 430f)) }
                launch { bottom.animateTo(target, s(0.84f, 290f)) }
                launch { sides.animateTo(target, s(0.8f, 230f)) }
            } else {
                launch { drag.animateTo(0f, s(1f, 500f)) }
                launch { sides.animateTo(target, s(1f, 560f)) }
                launch { top.animateTo(target, s(0.92f, 420f)) }
                launch { bottom.animateTo(target, s(1f, 360f)) }
            }
        }
        if (!state.open) composed = false
    }
    BackHandler(enabled = state.open) { state.hide() }
    if (!composed) return

    val dark = MochiTheme.colorScheme.isDark
    // Style = Liquid Glass: the blob starts as the glass +'s own resting colour and lands as Mochi's translucent glass
    // fallback face (the morph is ours and draws no live refraction); Solid: the solid pill colour -> sheet colour.
    val glass = MochiTheme.materials.sheetGlass
    val buttonColor = glass?.fallbackColor(dark) ?: MochiTabBarDefaults.colors().container
    // Nearly opaque: the sheet does not blur what is behind it, so a see-through face would let text show through.
    val sheetColor = glass?.fallbackColor(dark)?.let { it.copy(alpha = max(it.alpha, 0.97f)) } ?: MochiDefaults.sheetBackground()
    val glyphColor = MochiTheme.colorScheme.onSurface
    val renderer = rememberMochiMetaballRenderer()
    // v0.20.0: the drop's neck (the sheet's edge pulled up after the rising pill), its own metaball under the form.
    val neckRenderer = rememberMochiMetaballRenderer()
    val drop = com.finnish.app.ui.components.LocalDrop.current
    val pillColor = ui.feice.mochi.list.MochiListDefaults.colors().container
    val ime = WindowInsets.ime
    val status = WindowInsets.statusBars
    val margin = with(density) { 10.dp.toPx() }
    val radius = with(density) { settings.sheetRadius.dp.toPx() }
    val fuseMax = with(density) { 22.dp.toPx() }
    val restGap = with(density) { 56.dp.toPx() }
    val minTop = with(density) { 12.dp.toPx() }
    // Content size is measured in layout; the draw lambdas read it.
    val geo = remember { SheetGeo() }
    // v0.16.0: the keyboard's share below the sheet, for the inline date / time picker (PickerDock).
    val space = remember { SheetSpace() }
    val clip = remember { Path() }

    fun progress(): Float = sides.value

    /** The blob's rect this frame (window px), from the source button to the target sheet, plus the drag. */
    fun blobRect(): Rect {
        val a = anchor.rect
        val t = geo.target
        if (a == Rect.Zero || t == Rect.Zero) return t
        val d = drag.value
        val l = androidx.compose.ui.util.lerp(a.left, t.left, sides.value)
        val r = androidx.compose.ui.util.lerp(a.right, t.right, sides.value)
        var tp = androidx.compose.ui.util.lerp(a.top, t.top, top.value) + d
        val bt = androidx.compose.ui.util.lerp(a.bottom, t.bottom, bottom.value) + d
        // v0.20.0: after a drop pinches off, the edge recoils with one small wobble.
        if (drop != null && sides.value > 0.98f) tp += drop.recoil()
        tp = min(tp, bt - a.height * 0.6f)
        return Rect(min(l, r - 1f), tp, max(r, l + 1f), bt)
    }

    fun blobRadius(r: Rect): Float {
        val a = anchor.rect
        val target = androidx.compose.ui.util.lerp(a.height / 2f, radius, sides.value.coerceIn(0f, 1f))
        return min(target, min(r.width, r.height) / 2f)
    }

    Box(Modifier.fillMaxSize()) {
        // Scrim: dims with the morph; a tap closes.
        Canvas(
            Modifier
                .fillMaxSize()
                .clickable(remember { MutableInteractionSource() }, indication = null, enabled = state.open) { state.hide() },
        ) {
            val p = progress().coerceIn(0f, 1f)
            if (p > 0f) drawRect(Color.Black, alpha = (if (dark) 0.42f else 0.2f) * p)
        }
        // The gooey blobs: the button (a) and the growing sheet (b), joined by a neck while they are close.
        Canvas(Modifier.fillMaxSize()) {
            val a = anchor.rect
            if (a == Rect.Zero || geo.target == Rect.Zero) return@Canvas
            val b = blobRect()
            val br = blobRadius(b)
            val fuse = fuseMax * proximityFuse(a, b, restGap) * (1f - smooth(0.85f, 1f, sides.value))
            drawMochiMetaball(
                renderer,
                MochiMetaballFrame(a = MochiBlob(a, a.height / 2f), b = MochiBlob(b, br), fuse = fuse, blend = 0f),
                MochiMetaballColors(buttonColor, lerp(buttonColor, sheetColor, smooth(0.15f, 0.7f, sides.value)), Color.Transparent),
            )
            if (drop != null && sides.value > 0.98f) {
                // The sheet is drawn in the + button's colour (its frame has blend 0), so the neck uses it too.
                val face = buttonColor
                drop.forEachNeck { bump, pill, corner, fuse ->
                    drawMochiMetaball(
                        neckRenderer,
                        MochiMetaballFrame(a = MochiBlob(bump, bump.width / 2f), b = MochiBlob(pill, corner), fuse = fuse, blend = 1f),
                        MochiMetaballColors(face, pillColor, Color.Transparent),
                    )
                }
            }
            // The + on the button turns into a close x.
            val c = a.center
            val arm = a.height * 0.17f
            val stroke = with(density) { 2.dp.toPx() }
            rotate(45f * top.value.coerceIn(0f, 1.2f), pivot = c) {
                drawLine(glyphColor, Offset(c.x - arm, c.y), Offset(c.x + arm, c.y), stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(glyphColor, Offset(c.x, c.y - arm), Offset(c.x, c.y + arm), stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            }
        }
        // The x on the button closes (same place as the +).
        Layout(
            content = {
                Box(
                    Modifier
                        .semantics { contentDescription = "Close new task" }
                        .clickable(remember { MutableInteractionSource() }, indication = null, enabled = state.open) { state.hide() },
                )
            },
        ) { m, c ->
            val a = anchor.rect
            val p = m.first().measure(Constraints.fixed(a.width.toInt().coerceAtLeast(0), a.height.toInt().coerceAtLeast(0)))
            layout(c.maxWidth, c.maxHeight) { p.place(a.left.toInt(), a.top.toInt()) }
        }
        // The form, laid out at the sheet's final place and revealed through the blob's outline.
        val dragState = rememberDraggableState { delta ->
            scope.launch { drag.snapTo(max(0f, drag.value + delta) ) }
        }
        Layout(
            content = {
                Box(
                    Modifier
                        .drawWithContent {
                            val b = blobRect()
                            val t = geo.target
                            val local = b.translate(-t.left, -t.top - drag.value)
                            val br = blobRadius(b)
                            clip.reset()
                            clip.addRoundRect(RoundRect(local, CornerRadius(br)))
                            val alpha = smooth(0.45f, 0.95f, sides.value)
                            if (alpha > 0.001f) {
                                translate(0f, drag.value) {
                                    clipPath(clip) {
                                        // fade in: draw content into the clip with alpha via a layer
                                        this@drawWithContent.drawContent()
                                    }
                                }
                                if (alpha < 0.999f) {
                                    // Veil the form in the sheet colour while it is still coming in.
                                    translate(0f, drag.value) {
                                        clipPath(clip) { drawRect(sheetColor, alpha = 1f - alpha) }
                                    }
                                }
                            }
                        }
                        .draggable(
                            dragState,
                            Orientation.Vertical,
                            enabled = state.open,
                            onDragStopped = { v ->
                                val far = drag.value > with(density) { 110.dp.toPx() }
                                if (far || v > 1400f) state.hide() else drag.animateTo(0f, spring(0.8f, 500f))
                            },
                        ),
                ) {
                    AddTaskContent(open = state.open, target = state.target, onClose = { state.hide() }, onAdd = onAdd, onEdit = onEdit, space = space, presetDay = state.presetDay)
                }
            },
        ) { m, c ->
            val w = c.maxWidth
            val h = c.maxHeight
            val a = anchor.rect
            val imeBottom = ime.getBottom(this).toFloat()
            val restBottom = if (a == Rect.Zero) h - margin * 8f else a.top - margin
            val bottomLimit = min(restBottom, h - imeBottom - margin)
            // How far the keyboard pushes the sheet up from its resting place right now (0 with it down).
            space.gap = (restBottom - bottomLimit).coerceAtLeast(0f)
            val topLimit = status.getTop(this) + minTop
            val sheetW = (w - margin * 2f).toInt().coerceAtLeast(0)
            val maxH = (bottomLimit - topLimit).toInt().coerceAtLeast(0)
            val p = m.first().measure(Constraints(minWidth = sheetW, maxWidth = sheetW, minHeight = 0, maxHeight = maxH))
            val left = margin
            val topY = bottomLimit - p.height
            geo.target = Rect(left, topY, left + p.width, bottomLimit)
            drop?.sheet = if (state.open) geo.target else Rect.Zero
            layout(w, h) { p.place(left.toInt(), topY.toInt()) }
        }
    }
}

private class SheetGeo {
    /** The sheet's resting rect (window px). State so the blob redraws when the keyboard moves it; read in draw only. */
    var target by mutableStateOf(Rect.Zero)
}

private fun smooth(e0: Float, e1: Float, x: Float): Float {
    val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}
