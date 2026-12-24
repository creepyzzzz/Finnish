package com.basharat.neet.ui.components

import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.basharat.neet.ui.theme.blurRadius
import com.basharat.neet.ui.theme.ownProgressiveBlur
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.asPaddingValues
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.min

/**
 * Where the progressive blur under a top bar sits, in window coordinates: full strength above
 * [bandBottom] - [ramp], fading linearly to none at [bandBottom] (the bar's lower edge). [radius] = blur radius at
 * full strength. Provided per page by [ProvideBarBlur]; null = no blur (setting off, or Android 11 and below).
 */
@Immutable
data class BarBlurSpec(val bandBottom: Dp, val ramp: Dp, val radius: Dp, val extra: BarBlurExtra? = null)

/**
 * A floating strip under the bar that sits on the same blur (Syllabus pinned column labels, v0.7.0). While [progress]
 * (0..1, the strip's show animation) is up, the band reaches [heightPx] + [tail] further down and its ramp shortens to
 * [ramp], so the blur stays at full strength behind the strip's text and fades out in the strip's lower padding.
 * Both lambdas are read in the draw phase only (no recomposition while the strip animates).
 */
@Stable
class BarBlurExtra(val progress: () -> Float, val heightPx: () -> Float, val tail: Dp, val ramp: Dp)

val LocalBarBlur = staticCompositionLocalOf<BarBlurSpec?> { null }

/** Blur levels besides the sharp one. Three graduated radii + linear cross-fades read as a continuous ramp. */
private const val Levels = 3

/**
 * TRUE progressive (variable-radius) blur for content that scrolls under a top bar, like COUI's top app bar and iOS's
 * scroll edge. Put it on the root of every lazy-list item that can scroll under a bar (cards, rows).
 *
 * How: when the item reaches the bar band, its content is recorded once into a GraphicsLayer, blurred into
 * [Levels] copies with increasing RenderEffect radii (r/3, 2r/3, r), and the sharp copy plus the blurred copies are
 * cross-faded with vertical "hat" gradient masks whose weights always sum to 1 (accumulated with BlendMode.Plus), so
 * the blur radius grows smoothly toward the top of the screen and nothing sharp shows through. Below the band the
 * content is drawn untouched. The page background is one flat colour, so blurring each item on its own (transparent
 * around it, TileMode.Decal) looks the same as blurring the whole page.
 *
 * Cost: nothing at all while the item is below the band (one position check per layout); inside the band 2·Levels+3
 * layer records per frame, all draw phase (no recomposition, no relayout). Android 12+ only; below that the bar's
 * solid fade covers content and this modifier draws nothing extra.
 */
fun Modifier.barBlur(): Modifier = this then BarBlurElement

private data object BarBlurElement : ModifierNodeElement<BarBlurNode>() {
    override fun create() = BarBlurNode()
    override fun update(node: BarBlurNode) = Unit
    override fun InspectorInfo.inspectableProperties() { name = "barBlur" }
}

private class BarBlurNode :
    Modifier.Node(),
    DrawModifierNode,
    GlobalPositionAwareModifierNode,
    CompositionLocalConsumerModifierNode {

    override val shouldAutoInvalidate: Boolean get() = false

    private var top = Float.NaN
    private var wasInBand = false
    private var content: GraphicsLayer? = null
    private val blurred = arrayOfNulls<GraphicsLayer>(Levels)
    private val masked = arrayOfNulls<GraphicsLayer>(Levels + 1)
    private var acc: GraphicsLayer? = null
    private val radii = FloatArray(Levels)
    private val levelScale = FloatArray(Levels) { 1f }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        val y = coordinates.positionInWindow().y
        if (y == top) return
        top = y
        val spec = currentValueOf(LocalBarBlur) ?: return
        val band = with(requireDensity()) { spec.bandBottom.toPx() + (spec.extra?.let { it.heightPx() + it.tail.toPx() } ?: 0f) }
        val inBand = y < band
        if (inBand || wasInBand) invalidateDraw()
        wasInBand = inBand
    }

    override fun ContentDrawScope.draw() {
        val spec = currentValueOf(LocalBarBlur)
        val t = top
        if (spec == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S || t.isNaN() || size.width < 1f || size.height < 1f) {
            drawContent()
            return
        }
        // Read the strip's state before any early return, so the draw keeps observing it.
        val ex = spec.extra
        val k = ex?.progress?.invoke()?.coerceIn(0f, 1f) ?: 0f
        val exH = if (ex != null && k > 0f) ex.heightPx() + ex.tail.toPx() else 0f
        val bandBottom = spec.bandBottom.toPx() + k * exH - t // local y where the blur ends
        if (bandBottom <= 0f) {
            drawContent()
            return
        }
        val baseRamp = spec.ramp.toPx()
        val ramp = (if (ex != null) baseRamp + (ex.ramp.toPx() - baseRamp) * k else baseRamp).coerceAtLeast(1f)
        val rampTop = bandBottom - ramp
        val r = spec.radius.toPx()
        val h = size.height
        val w = size.width
        if (r < 0.5f) {
            drawContent()
            return
        }
        // Sharp part below the band.
        if (bandBottom < h) clipRect(top = bandBottom) { this@draw.drawContent() }

        val ctx = requireGraphicsContext()
        val reach = ceil(r * 1.5f)
        val recH = min(h, bandBottom + reach)
        val iw = ceil(w).toInt()
        val ih = ceil(recH).toInt().coerceAtLeast(1)
        val src = content ?: ctx.createGraphicsLayer().also { content = it }
        src.record(IntSize(iw, ih)) { this@draw.drawContent() }

        for (k in 0 until Levels) {
            val radius = r * (k + 1) / Levels
            // v0.28.0: blur a smaller copy and draw it back scaled up (the trick BitChord / Haze use). A wide blur
            // hides the upscale completely, and the GPU blurs 1/9 (or 1/4) of the pixels, so scrolling under the bar
            // costs far less. Narrow radii stay at full size, where an upscale could show.
            val sc = blurScale(radius)
            levelScale[k] = sc
            val layer = blurred[k] ?: ctx.createGraphicsLayer().also { blurred[k] = it }
            val scaledRadius = radius * sc
            if (abs(radii[k] - scaledRadius) > 0.01f || layer.renderEffect == null) {
                layer.renderEffect = BlurEffect(scaledRadius, scaledRadius, TileMode.Decal)
                radii[k] = scaledRadius
            }
            val sw = ceil(iw * sc).toInt().coerceAtLeast(1)
            val sh = ceil(ih * sc).toInt().coerceAtLeast(1)
            layer.record(IntSize(sw, sh)) {
                if (sc == 1f) drawLayer(src) else scale(sc, sc, pivot = Offset.Zero) { drawLayer(src) }
            }
        }
        // Weight of level k (0 = sharp) at blur fraction f: hat centred on k/Levels; f = 0 at bandBottom, 1 at rampTop.
        val sum = acc ?: ctx.createGraphicsLayer().also {
            it.compositingStrategy = CompositingStrategy.Offscreen
            acc = it
        }
        for (k in 0..Levels) {
            val m = masked[k] ?: ctx.createGraphicsLayer().also {
                it.compositingStrategy = CompositingStrategy.Offscreen
                it.blendMode = BlendMode.Plus
                masked[k] = it
            }
            val brush = hatBrush(k, rampTop, bandBottom)
            m.record(IntSize(iw, ih)) {
                if (k == 0) {
                    drawLayer(src)
                } else {
                    val sc = levelScale[k - 1]
                    if (sc == 1f) drawLayer(blurred[k - 1]!!) else scale(1f / sc, 1f / sc, pivot = Offset.Zero) { drawLayer(blurred[k - 1]!!) }
                }
                drawRect(brush, blendMode = BlendMode.DstIn)
            }
        }
        sum.record(IntSize(iw, ih)) {
            for (k in 0..Levels) drawLayer(masked[k]!!)
        }
        clipRect(bottom = min(h, bandBottom)) { drawLayer(sum) }
    }

        /**
     * Size the blur of [radius] (px) is computed at: a third for wide blurs, a half for medium, full for narrow ones.
     * The blurred copy's own radius is scaled with it, so the result looks the same once drawn back up.
     */
    private fun blurScale(radius: Float): Float = when {
        radius >= 12f -> 1f / 3f
        radius >= 6f -> 0.5f
        else -> 1f
    }

    /** Vertical mask for level [k]: 1 where the blur fraction equals k/Levels, 0 one step away, clamped beyond. */
    private fun hatBrush(k: Int, rampTop: Float, bandBottom: Float): Brush {
        fun yAt(f: Float) = bandBottom - (bandBottom - rampTop) * f
        val step = 1f / Levels
        val c = k * step
        return when (k) {
            0 -> Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, startY = yAt(step), endY = yAt(0f), tileMode = TileMode.Clamp)
            Levels -> Brush.verticalGradient(0f to Color.Black, 1f to Color.Transparent, startY = yAt(1f), endY = yAt(1f - step), tileMode = TileMode.Clamp)
            else -> Brush.verticalGradient(
                0f to Color.Transparent,
                0.5f to Color.Black,
                1f to Color.Transparent,
                startY = yAt(c + step),
                endY = yAt(c - step),
                tileMode = TileMode.Clamp,
            )
        }
    }

    override fun onDetach() {
        val ctx = runCatching { requireGraphicsContext() }.getOrNull()
        content?.let { ctx?.releaseGraphicsLayer(it) }
        blurred.forEach { l -> l?.let { ctx?.releaseGraphicsLayer(it) } }
        masked.forEach { l -> l?.let { ctx?.releaseGraphicsLayer(it) } }
        acc?.let { ctx?.releaseGraphicsLayer(it) }
        content = null
        acc = null
        blurred.fill(null)
        masked.fill(null)
        radii.fill(0f)
        levelScale.fill(1f)
        top = Float.NaN
        wasInBand = false
    }
}

/**
 * Provides the bar-blur band for a page with a Mochi title bar (status bar + 50 dp bar), or null when the setting is off.
 * [extraBand] extends it below the bar by a fixed amount; [extra] extends it by a floating strip's animated height
 * (Syllabus pinned column labels, v0.7.0; v0.6.0 used a fixed 40 dp extraBand).
 */
@androidx.compose.runtime.Composable
fun ProvideBarBlur(
    extraBand: androidx.compose.ui.unit.Dp = 0.dp,
    extra: BarBlurExtra? = null,
    content: @androidx.compose.runtime.Composable () -> Unit,
) {
    val s = com.basharat.neet.ui.theme.LocalSettings.current
    val status = androidx.compose.foundation.layout.WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // Test build: a forced Mochi top-bar style (DebugEdgeStyle) turns ours off so Mochi's own blur can be judged alone.
    val spec = if (s.ownProgressiveBlur() && com.basharat.neet.ui.theme.DebugEdgeStyle.value == null) {
        BarBlurSpec(
            bandBottom = status + ui.feice.mochi.navigation.MochiTitleBarDefaults.Height + 4.dp + extraBand,
            ramp = 44.dp + extraBand * 0.5f,
            radius = s.blurRadius(),
            extra = extra,
        )
    } else {
        null
    }
    val band = status + ui.feice.mochi.navigation.MochiTitleBarDefaults.Height + 4.dp + extraBand
    androidx.compose.runtime.CompositionLocalProvider(LocalBarBlur provides spec, LocalBarBand provides band, content = content)
}

/**
 * Bottom of the top bar's band on a page with a Mochi title bar (status bar + 50 dp bar + 4 dp), whether the blur is on
 * or not; null outside such pages (sheets, overlays). Read by [barFade].
 */
val LocalBarBand = staticCompositionLocalOf<Dp?> { null }

/**
 * v0.13.0: section headers and footers fade out as they slide under the top bar (and are blurred by [barBlur] on the
 * way), so a grey "Feel" never sits next to the small "Settings" title. Fully shown until its top reaches the band's
 * bottom edge, gone [FadeSpan] above it. Draw phase only; outside a title-bar page it does nothing.
 */
fun Modifier.barFade(): Modifier = this then BarFadeElement

private val FadeSpan = 40.dp

private data object BarFadeElement : ModifierNodeElement<BarFadeNode>() {
    override fun create() = BarFadeNode()
    override fun update(node: BarFadeNode) = Unit
    override fun InspectorInfo.inspectableProperties() { name = "barFade" }
}

private class BarFadeNode :
    Modifier.Node(),
    DrawModifierNode,
    GlobalPositionAwareModifierNode,
    CompositionLocalConsumerModifierNode {
    override val shouldAutoInvalidate: Boolean get() = false
    private var top = Float.NaN
    private var lastAlpha = 1f
    private val paint = androidx.compose.ui.graphics.Paint()

    private fun alphaAt(y: Float): Float {
        val band = currentValueOf(LocalBarBand) ?: return 1f
        val d = requireDensity()
        val bottom = with(d) { band.toPx() }
        val span = with(d) { FadeSpan.toPx() }
        val t = ((y - (bottom - span)) / span).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        val y = coordinates.positionInWindow().y
        if (y == top) return
        top = y
        val a = alphaAt(y)
        if (a != lastAlpha) {
            lastAlpha = a
            invalidateDraw()
        }
    }

    override fun ContentDrawScope.draw() {
        val a = if (top.isNaN()) 1f else alphaAt(top)
        lastAlpha = a
        when {
            a >= 0.999f -> drawContent()
            a <= 0.001f -> Unit
            else -> {
                paint.alpha = a
                val c = drawContext.canvas
                c.saveLayer(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height), paint)
                drawContent()
                c.restore()
            }
        }
    }
}
val BarBlurModifier: Modifier = Modifier.barBlur()
