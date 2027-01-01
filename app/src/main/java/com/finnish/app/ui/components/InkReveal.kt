package com.finnish.app.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RuntimeShader
import android.graphics.Shader as AndroidShader
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.PixelCopy
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import androidx.core.view.WindowCompat
import com.finnish.app.data.settings.AppSettings
import com.finnish.app.data.settings.ThemeMode
import kotlin.coroutines.resume
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * v0.45.0 "Ink Theme Change": changing Light/Dark, Style or the accent colour spreads the new look out from the point
 * that was tapped, with a soft, uneven ink edge, over the whole screen.
 *
 * How (kept cheap on purpose, Tariq's lag complaint in v0.44.x):
 * - The old screen is copied ONCE with PixelCopy (what is really on screen, glass and blur included), turned into a
 *   hardware bitmap (uploaded once, no Java heap), and laid over the app as one overlay layer.
 * - Only then is the setting applied underneath; the heavy re-layout frame is hidden under the picture, and the
 *   animation clock starts two frames later so it never skips its start.
 * - The animation runs in the DRAW phase only: a frame loop writes one float that the overlay's draw reads, so there
 *   is no recomposition per frame and the app under it is not redrawn (the overlay is its own graphics layer).
 * - Android 13+: one AGSL pass. Pixels far inside the ink return transparent and far outside return the picture at
 *   once; only a thin band around the edge evaluates the fbm noise that makes the edge organic (big slow lobes by
 *   angle + a fine bleed in screen space) and the faint darker ink rim.
 *   Android 8-12: a soft feathered circle (radial gradient punched out of the picture), no shader.
 * - The Syllabus pond and in-page glass hold still while it runs (PageCalm), the bitmap is recycled a few frames after.
 * - Reduce Motion: a short 180 ms crossfade instead. Switch off (or system animations off): instant, as before.
 * - The status / navigation bar icons keep the old shade until the ink reaches them ([InkBarsGuard]), so no flash.
 * - A change from outside the app (the phone's own dark mode while Theme = System) does nothing special.
 */
object InkReveal {
    internal var view: View? = null
    internal var hostSize: IntSize = IntSize.Zero
    internal var hostOffset: Offset = Offset.Zero
    internal var lastPress: Offset? = null
    internal var systemDark: Boolean = false
    internal var scope: CoroutineScope? = null

    /** Settings > Motion & Effects > Ink Theme Change, and Reduce Motion. Set by the host every composition. */
    var enabled: Boolean = true
    var reduce: Boolean = false

    internal var shot by mutableStateOf<ImageBitmap?>(null)
    internal var fade by mutableStateOf(false)
    internal val progress = mutableFloatStateOf(0f)
    internal var origin: Offset = Offset.Zero
    internal var seed: Float = 0f

    /** Bar icons: the shade they keep while the ink has not reached them yet (null = no hold). */
    internal var holdStatusDark by mutableStateOf<Boolean?>(null)
    internal var holdNavDark by mutableStateOf<Boolean?>(null)

    private var generation = 0
    private val pending = mutableListOf<() -> Unit>()
    private var capturing: Job? = null
    private var running: Job? = null
    private var calmHeld = false

    /** True while a reveal is on screen. */
    val active: Boolean get() = shot != null

    private fun darkOf(s: AppSettings): Boolean = when (s.theme) {
        ThemeMode.System -> systemDark
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }

    /** SettingsController.lookChangeHook: takes changes that alter the look. */
    fun onSettingsChange(old: AppSettings, next: AppSettings, apply: () -> Unit): Boolean {
        val fromDark = darkOf(old)
        val toDark = darkOf(next)
        val visible = fromDark != toDark || old.style != next.style || old.accent != next.accent
        if (!visible) return false
        if (!enabled || !next.inkTheme && !old.inkTheme) return false
        val v = view ?: return false
        val s = scope ?: return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        if (Settings.Global.getFloat(v.context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) <= 0f) return false
        if (hostSize.width < 2 || hostSize.height < 2) return false
        start(v, s, fromDark, toDark, apply)
        return true
    }

    private fun start(v: View, scope: CoroutineScope, fromDark: Boolean, toDark: Boolean, change: () -> Unit) {
        val gen = ++generation
        pending += change
        capturing?.cancel()
        val w = hostSize.width.toFloat()
        val h = hostSize.height.toFloat()
        val from = lastPress ?: Offset(w / 2f, h * 0.12f)
        val useFade = reduce
        capturing = scope.launch {
            var mine = false
            try {
                val picture = capture(v, hostOffset, hostSize)
                if (gen != generation) { picture?.recycleLater(scope); return@launch }
                capturing = null
                running?.cancel()
                running = coroutineContext[Job]
                mine = true
                if (picture == null) return@launch
                val previous = shot
                val chained = previous != null
                // Bars: keep what they show now until the ink reaches them. A chained change keeps the earlier hold.
                if (fromDark != toDark) {
                    if (holdStatusDark == null) holdStatusDark = fromDark
                    if (holdNavDark == null) holdNavDark = fromDark
                }
                fade = useFade
                origin = from
                seed = (gen * 7.31f) % 17f
                progress.floatValue = 0f
                shot = picture
                withFrameNanos { } // the picture is on screen
                previous?.recycleLater(scope)
                flush() // the new look goes in under the picture (the heavy frame)
                withFrameNanos { }
                withFrameNanos { }
                if (!calmHeld) { PageCalm.acquire(); calmHeld = true }
                val total = if (useFade) FadeMs else if (chained) ChainMs else RevealMs
                val far = far(from, w, h)
                val statusAt = max(hypot(from.x, from.y), hypot(w - from.x, from.y)) / far
                val navAt = max(hypot(from.x, h - from.y), hypot(w - from.x, h - from.y)) / far
                var t0 = -1L
                while (true) {
                    val now = withFrameNanos { it }
                    if (t0 < 0) t0 = now
                    val t = ((now - t0) / 1_000_000f / total).coerceIn(0f, 1f)
                    val p = if (useFade) t else ease(t)
                    progress.floatValue = p
                    if (!useFade && fromDark != toDark) {
                        // radius reached the bar's far corner: the icons take the new shade with the ink
                        if (holdStatusDark != null && p >= statusAt * 0.92f) setBars(v, status = toDark, nav = null)
                        if (holdNavDark != null && p >= navAt * 0.92f) setBars(v, status = null, nav = toDark)
                    }
                    if (t >= 1f) break
                }
            } finally {
                if (mine && gen == generation) {
                    capturing = null
                    running = null
                    flush()
                    val last = shot
                    shot = null
                    last?.recycleLater(scope)
                    if (holdStatusDark != null || holdNavDark != null) setBars(v, status = toDark, nav = toDark)
                    if (calmHeld) { PageCalm.release(); calmHeld = false }
                } else if (!mine && gen == generation) {
                    // the capture failed or was cancelled with nothing newer: just apply the change
                    capturing = null
                    flush()
                }
            }
        }
    }

    private fun setBars(v: View, status: Boolean?, nav: Boolean?) {
        val window = v.context.findActivity()?.window ?: return
        val c = WindowCompat.getInsetsController(window, window.decorView)
        if (status != null) { c.isAppearanceLightStatusBars = !status; holdStatusDark = null }
        if (nav != null) { c.isAppearanceLightNavigationBars = !nav; holdNavDark = null }
    }

    /** Called by the guard (after Mochi has set the bars for the new theme) to put the held shade back. */
    internal fun reapplyHold(v: View) {
        val window = v.context.findActivity()?.window ?: return
        val c = WindowCompat.getInsetsController(window, window.decorView)
        holdStatusDark?.let { c.isAppearanceLightStatusBars = !it }
        holdNavDark?.let { c.isAppearanceLightNavigationBars = !it }
    }

    internal fun abort() {
        generation++
        capturing?.cancel(); capturing = null
        running?.cancel(); running = null
        flush()
        shot = null
        holdStatusDark = null; holdNavDark = null
        if (calmHeld) { PageCalm.release(); calmHeld = false }
    }

    private fun flush() {
        if (pending.isEmpty()) return
        val changes = pending.toList()
        pending.clear()
        changes.forEach { it() }
    }

    internal fun far(o: Offset, w: Float, h: Float): Float =
        max(max(hypot(o.x, o.y), hypot(w - o.x, o.y)), max(hypot(o.x, h - o.y), hypot(w - o.x, h - o.y)))

    /** Ease-out with a gentle start (no jump at t=0, velocity continuous, long soft settle). */
    private fun ease(t: Float): Float = Easing.transform(t)
    private val Easing = androidx.compose.animation.core.CubicBezierEasing(0.24f, 0.02f, 0.16f, 1f)

    private const val RevealMs = 640
    private const val ChainMs = 520
    private const val FadeMs = 180
}

private fun ImageBitmap.recycleLater(scope: CoroutineScope) {
    // RenderThread may still be drawing the last frame that used it: free it a few frames later.
    scope.launch {
        repeat(4) { withFrameNanos { } }
        runCatching { asAndroidBitmap().recycle() }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** PixelCopy of what the window really shows in the host's bounds, as a hardware bitmap. Null on failure. */
private suspend fun capture(view: View, offset: Offset, size: IntSize): ImageBitmap? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
    val window = view.context.findActivity()?.window ?: return null
    val l = offset.x.roundToInt()
    val t = offset.y.roundToInt()
    val src = android.graphics.Rect(l, t, l + size.width, t + size.height)
    return Api26Copy.capture(window, src)
}

@RequiresApi(26)
private object Api26Copy {
    suspend fun capture(window: android.view.Window, src: android.graphics.Rect): ImageBitmap? {
        val bitmap = runCatching { Bitmap.createBitmap(src.width(), src.height(), Bitmap.Config.ARGB_8888) }.getOrNull() ?: return null
        val ok = suspendCancellableCoroutine { cont ->
            try {
                PixelCopy.request(window, src, bitmap, { result ->
                    if (cont.isActive && result == PixelCopy.SUCCESS) cont.resume(true)
                    else { bitmap.recycle(); if (cont.isActive) cont.resume(false) }
                }, Handler(Looper.getMainLooper()))
            } catch (_: IllegalArgumentException) {
                bitmap.recycle()
                if (cont.isActive) cont.resume(false)
            }
        }
        if (!ok) return null
        val hw = runCatching { bitmap.copy(Bitmap.Config.HARDWARE, false) }.getOrNull()
        if (hw != null) bitmap.recycle()
        return (hw ?: bitmap).asImageBitmap()
    }
}

/**
 * Wraps the whole app (outside the theme: it only copies pixels). Remembers where the last press went down (never
 * consumes it) and draws the old picture over the app while a reveal runs.
 */
@Composable
fun InkRevealHost(enabled: Boolean, reduce: Boolean, systemDark: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    InkReveal.enabled = enabled
    InkReveal.reduce = reduce
    InkReveal.systemDark = systemDark
    InkReveal.view = view
    InkReveal.scope = scope
    DisposableEffect(view) {
        onDispose {
            InkReveal.abort()
            if (InkReveal.view === view) { InkReveal.view = null; InkReveal.scope = null }
        }
    }
    val painter = remember { InkPainter() }
    Box(
        modifier
            .onGloballyPositioned { c ->
                val sz = c.size
                if (InkReveal.active && sz != InkReveal.hostSize) InkReveal.abort() // rotated / resized: drop it
                InkReveal.hostSize = sz
                InkReveal.hostOffset = c.positionInWindow()
            }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent(PointerEventPass.Initial)
                        if (e.type == PointerEventType.Press) e.changes.firstOrNull()?.let { InkReveal.lastPress = it.position }
                    }
                }
            },
    ) {
        content()
        // One overlay layer; its draw reads the progress, so a frame of the reveal redraws only this layer.
        Spacer(
            Modifier
                .matchParentSize()
                .graphicsLayer()
                .drawBehind {
                    val pic = InkReveal.shot ?: return@drawBehind
                    if (pic.width != size.width.roundToInt() || pic.height != size.height.roundToInt()) return@drawBehind
                    val p = InkReveal.progress.floatValue
                    if (InkReveal.fade) {
                        drawImage(pic, alpha = (1f - p).coerceIn(0f, 1f))
                        return@drawBehind
                    }
                    painter.draw(this, pic, p)
                },
        )
    }
}

/**
 * Put inside the theme (after MochiTheme set the bar icons for the new shade): while the ink has not reached the
 * status / navigation bar, the icons keep the old shade.
 */
@Composable
fun InkBarsGuard(isDark: Boolean) {
    val view = LocalView.current
    val hold = InkReveal.holdStatusDark to InkReveal.holdNavDark
    DisposableEffect(isDark, hold) {
        if (hold.first != null || hold.second != null) InkReveal.reapplyHold(view)
        onDispose { }
    }
}

private class InkPainter {
    private val shader: Any? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) runCatching { Api33Ink() }.getOrNull() else null

    fun draw(scope: androidx.compose.ui.graphics.drawscope.DrawScope, pic: ImageBitmap, p: Float) = with(scope) {
        val o = InkReveal.origin
        val far = InkReveal.far(o, size.width, size.height)
        val d = density
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader is Api33Ink) {
            val amp = 26f * d
            val feather = 8f * d
            // the radius runs past the far corner by the edge's reach, so the last lobe leaves the screen too
            val r = (far + amp + feather * 2f + 2f) * p
            shader.update(pic, o, r, amp, feather, rim = 0.08f * (1f - p * 0.6f), seed = InkReveal.seed, density = d)
            drawRect(shader.brush)
        } else {
            val feather = 28f * d
            val r = (far + feather) * p
            drawIntoCanvas { canvas ->
                canvas.saveLayer(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height), androidx.compose.ui.graphics.Paint())
                drawImage(pic)
                if (r > 1f) {
                    val inner = ((r - feather) / r).coerceIn(0f, 0.999f)
                    drawCircle(
                        brush = Brush.radialGradient(0f to Color.Black, inner to Color.Black, 1f to Color.Transparent, center = o, radius = r),
                        radius = r,
                        center = o,
                        blendMode = BlendMode.DstOut,
                    )
                }
                canvas.restore()
            }
        }
    }
}

@RequiresApi(33)
private class Api33Ink {
    private val shader = RuntimeShader(INK_AGSL)
    val brush = ShaderBrush(shader)
    private var bound: ImageBitmap? = null

    fun update(pic: ImageBitmap, o: Offset, r: Float, amp: Float, feather: Float, rim: Float, seed: Float, density: Float) {
        if (bound !== pic) {
            bound = pic
            shader.setInputShader("uShot", BitmapShader(pic.asAndroidBitmap(), AndroidShader.TileMode.CLAMP, AndroidShader.TileMode.CLAMP))
        }
        shader.setFloatUniform("uOrigin", o.x, o.y)
        shader.setFloatUniform("uInk", r, amp, feather, rim)
        shader.setFloatUniform("uSeed", seed, 1f / density)
    }
}

// uInk = (radius, edge reach, feather, rim). Early-outs keep the noise to a thin band around the edge.
private const val INK_AGSL = """
uniform shader uShot;
uniform float2 uOrigin;
uniform float4 uInk;
uniform float2 uSeed;

float hash(float2 p) {
    p = fract(p * float2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}
float vnoise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    float2 u = f * f * (3.0 - 2.0 * f);
    float a = hash(i);
    float b = hash(i + float2(1.0, 0.0));
    float c = hash(i + float2(0.0, 1.0));
    float d = hash(i + float2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}
float fbm(float2 p) {
    float s = 0.0;
    float a = 0.5;
    for (int k = 0; k < 4; k++) {
        s += a * vnoise(p);
        p = p * 2.03 + float2(17.1, 9.2);
        a *= 0.5;
    }
    return s;
}

half4 main(float2 fragCoord) {
    float radius = uInk.x;
    float feather = uInk.z;
    float2 v = fragCoord - uOrigin;
    float dist = length(v);
    // the edge's reach grows with the blob, so a young drop is round and a big one is lobed
    float amp = min(uInk.y, radius * 0.3);
    float band = amp + feather * 2.5;
    if (dist < radius - band) return half4(0.0);
    half4 shot = uShot.eval(fragCoord);
    if (dist > radius + band) return shot;

    float2 dir = v / max(dist, 1.0);
    // big slow lobes that drift outward with the ink, plus a fine fibrous bleed in screen space (dp units)
    float lobes = fbm(dir * 2.6 + float2(uSeed.x, uSeed.x * 0.37) + radius * 0.0009);
    float bleed = fbm(fragCoord * uSeed.y * 0.045 + uSeed.x * 3.1);
    float edge = radius + amp * ((lobes - 0.5) * 1.7 + (bleed - 0.5) * 0.45);
    float d = dist - edge;
    float a = smoothstep(-feather, feather, d);
    float rim = uInk.w * exp(-(d * d) / (feather * feather * 0.9)) * (1.0 - a * 0.5);
    half4 outc = shot * half(a);
    outc.rgb *= half(1.0 - rim);
    outc.a = half(a + rim * (1.0 - a));
    return outc;
}
"""
