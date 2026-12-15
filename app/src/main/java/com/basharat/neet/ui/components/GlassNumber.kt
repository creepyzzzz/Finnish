package com.basharat.neet.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.Typeface
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.basharat.neet.R
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin

/**
 * The celebration's big "100%" (v0.12.0), set like the iOS 26 lock-screen clock: SF Pro Rounded Heavy numerals
 * (bundled as a digits-and-% subset, personal use like the other SF cuts), tabular, tight tracking, with an odometer
 * roll from [from] to 100.
 *
 * Android 13+: the glyphs are a Liquid Glass lens over whatever the celebration Canvas draws behind them ([backdrop],
 * a GraphicsLayer that Canvas records itself into). One AGSL RuntimeShader (a RenderEffect on a layer that holds the
 * backdrop crop, chained after a small blur = the frosted body) reads two glyph bitmaps drawn natively: the sharp
 * coverage (the shape) and a blurred copy (a height field, so the edges are a rounded bevel). From the height's slope it
 * refracts the backdrop through the rim (magnifying inward, R/G/B split a little = chromatic edge), shades the bevel,
 * draws a bright specular rim on the edges that face [light] (a dimmer echo on the far side) and a soft contact
 * shadow. Same recipe as Mochi's glass (refraction band + frosted face + top-weighted hairline rim), with the glyph
 * outline as the shape instead of an SDF capsule.
 * Below 13 (or if the shader fails): a white translucent fill with a hairline rim and a soft shadow.
 *
 * The glyph bitmaps are redrawn only while the number rolls; the rest of the time a frame only re-records the layer.
 */
@Composable
fun GlassPercent(
    progress: () -> Float, // 0..1 roll, eased here
    visible: () -> Float, // 0..1
    light: () -> Float, // extra light angle, radians (reveal sweep + tilt), 0 = from the top left
    backdrop: GraphicsLayer?,
    backdropOrigin: () -> LayoutCoordinates?,
    tint: Color,
    dark: Boolean,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 92.sp,
    from: Int = 88,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val typeface = remember { runCatching { context.resources.getFont(R.font.sf_rounded_heavy_digits) }.getOrDefault(Typeface.DEFAULT_BOLD) }
    BoxWithConstraints(modifier) {
        val maxW = with(density) { maxWidth.toPx() }
        val glyphs = remember(typeface, density.density, density.fontScale) { GlassGlyphs(typeface) }
        // Fit: 3 tabular digits + % + margins must fit the column.
        val wanted = with(density) { fontSize.toPx() }
        val margin = with(density) { 16.dp.toPx() }
        glyphs.measure(wanted, margin)
        if (glyphs.fullW > maxW && maxW > 0f) glyphs.measure(wanted * maxW / glyphs.fullW * 0.98f, margin)
        val engine = remember { if (Build.VERSION.SDK_INT >= 33) GlassEngine.create() else null }
        val box = remember { arrayOfNulls<LayoutCoordinates>(1) }
        val layer = remember { arrayOfNulls<GraphicsLayer>(1) }
        val ctxLayer = androidx.compose.ui.platform.LocalGraphicsContext.current
        DisposableEffect(Unit) {
            onDispose {
                layer[0]?.let { ctxLayer.releaseGraphicsLayer(it) }
                layer[0] = null
                glyphs.release()
            }
        }
        Spacer(
            Modifier
                .size(with(density) { glyphs.fullW.toDp() }, with(density) { glyphs.fullH.toDp() })
                .onPlaced { box[0] = it }
                .drawBehind {
                    val a = visible().coerceIn(0f, 1f)
                    if (a <= 0.003f) return@drawBehind
                    val p = progress().coerceIn(0f, 1f)
                    val e = 1f - (1f - p) * (1f - p) * (1f - p)
                    val value = from + (100 - from) * e
                    val ang = BaseLight + light()
                    val lx = cos(ang)
                    val ly = sin(ang)
                    val origin = backdropOrigin()
                    val me = box[0]
                    val canGlass = engine != null && backdrop != null && origin != null && me != null &&
                        origin.isAttached && me.isAttached
                    if (canGlass) {
                        glyphs.ensureBitmaps(size.width, size.height)
                        glyphs.render(value)
                        val off = me!!.positionInRoot() - origin!!.positionInRoot()
                        val l = layer[0] ?: ctxLayer.createGraphicsLayer().also { layer[0] = it }
                        l.clip = true
                        l.alpha = a
                        l.renderEffect = engine!!.effect(glyphs, lx, ly, tint, dark, density.density).asComposeRenderEffect()
                        l.record(IntSize(ceil(size.width).toInt(), ceil(size.height).toInt())) {
                            translate(-off.x, -off.y) { drawLayer(backdrop!!) }
                        }
                        drawLayer(l)
                    } else {
                        drawFallback(glyphs, value, a, dark, lx, ly)
                    }
                },
        )
    }
}

/** Light comes from the top left (radians, screen coords: the direction TO the light). */
private const val BaseLight = -2.2f

private fun DrawScope.drawFallback(g: GlassGlyphs, value: Float, alpha: Float, dark: Boolean, lx: Float, ly: Float) {
    drawIntoCanvas { c ->
        val n = c.nativeCanvas
        val fill = g.fallbackFill
        fill.color = android.graphics.Color.WHITE
        fill.alpha = (255 * alpha * (if (dark) 0.42f else 0.82f)).toInt()
        fill.setShadowLayer(g.size * 0.06f, 0f, g.size * 0.03f, Color.Black.copy(alpha = if (dark) 0.5f else 0.16f).toArgb())
        g.drawNumber(n, value, fill, Offset.Zero)
        val rim = g.fallbackRim
        rim.color = if (dark) android.graphics.Color.WHITE else android.graphics.Color.BLACK
        rim.alpha = (255 * alpha * (if (dark) 0.55f else 0.14f)).toInt()
        g.drawNumber(n, value, rim, Offset.Zero)
        // A light catch on the side facing the light.
        rim.color = android.graphics.Color.WHITE
        rim.alpha = (255 * alpha * 0.7f).toInt()
        g.drawNumber(n, value, rim, Offset(-lx * 0.8f * g.size / 100f, -ly * 0.8f * g.size / 100f))
    }
}

/** Glyph layout, odometer drawing and the two glyph bitmaps (sharp + blurred height). */
private class GlassGlyphs(typeface: Typeface) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        this.typeface = typeface
        fontFeatureSettings = "'tnum'"
        color = android.graphics.Color.WHITE
    }
    val fallbackFill = Paint(paint)
    val fallbackRim = Paint(paint).apply { style = Paint.Style.STROKE }
    private val blurPaint = Paint(paint)
    var size = 0f
        private set
    var fullW = 0f
        private set
    var fullH = 0f
        private set
    private var margin = 0f
    private var colAdv = 0f
    private var pctSize = 0f
    private var pctAdv = 0f
    private var pctGap = 0f
    private var capH = 0f
    private var baseline = 0f
    var blurR = 0f
        private set

    var sharp: Bitmap? = null
        private set
    var height: Bitmap? = null
        private set
    private var sharpCanvas: android.graphics.Canvas? = null
    private var heightCanvas: android.graphics.Canvas? = null
    private var drawnValue = Float.NaN
    var generation = 0
        private set

    fun measure(fontPx: Float, margin: Float) {
        size = fontPx
        this.margin = margin
        paint.textSize = fontPx
        paint.letterSpacing = 0f
        val digitAdv = paint.measureText("0")
        colAdv = digitAdv - fontPx * 0.035f // tight tracking, like the lock-screen clock
        pctSize = fontPx * 0.42f
        val saved = paint.textSize
        paint.textSize = pctSize
        pctAdv = paint.measureText("%")
        paint.textSize = saved
        pctGap = fontPx * 0.05f
        capH = fontPx * 0.705f // SF Pro Rounded cap height (1443 / 2048)
        blurR = fontPx * 0.055f
        val m = max(margin, blurR * 2.6f)
        this.margin = m
        fullW = m * 2f + colAdv * 3f + pctGap + pctAdv
        fullH = m * 2f + capH
        baseline = m + capH
        fallbackFill.textSize = fontPx
        fallbackRim.textSize = fontPx
        fallbackRim.strokeWidth = max(1f, fontPx / 110f)
        blurPaint.textSize = fontPx
        blurPaint.maskFilter = BlurMaskFilter(blurR, BlurMaskFilter.Blur.NORMAL)
        drawnValue = Float.NaN
    }

    fun ensureBitmaps(w: Float, h: Float) {
        val iw = ceil(w).toInt().coerceAtLeast(1)
        val ih = ceil(h).toInt().coerceAtLeast(1)
        val s = sharp
        if (s == null || s.width != iw || s.height != ih) {
            release()
            sharp = Bitmap.createBitmap(iw, ih, Bitmap.Config.ARGB_8888).also { sharpCanvas = android.graphics.Canvas(it) }
            height = Bitmap.createBitmap(iw, ih, Bitmap.Config.ARGB_8888).also { heightCanvas = android.graphics.Canvas(it) }
            drawnValue = Float.NaN
        }
    }

    /** Redraws the glyph bitmaps when the shown value moved. */
    fun render(value: Float) {
        if (value == drawnValue) return
        drawnValue = value
        val sc = sharpCanvas ?: return
        val hc = heightCanvas ?: return
        sharp!!.eraseColor(0)
        height!!.eraseColor(0)
        drawNumber(sc, value, paint, Offset.Zero)
        drawNumber(hc, value, blurPaint, Offset.Zero)
        generation++
    }

    fun release() {
        // Not recycled: the render thread may still hold the last frame's shader; the GC frees them.
        sharp = null; height = null; sharpCanvas = null; heightCanvas = null
    }

    /**
     * Odometer: each column rolls its digit up (the next one comes in from below), carrying like a counter; the
     * hundreds column opens from zero width as the "1" arrives, so "88" is centred and "100" ends centred.
     */
    fun drawNumber(c: android.graphics.Canvas, value: Float, p: Paint, nudge: Offset) {
        val v = value.coerceIn(0f, 100f)
        val tensFloor = floor(v / 10f)
        val ones = v
        val carry1 = (v - tensFloor * 10f - 9f).coerceIn(0f, 1f)
        val tens = tensFloor + carry1
        val carry2 = if (tensFloor.toInt() % 10 == 9) carry1 else 0f
        val hundreds = floor(v / 100f) + carry2
        val open = smooth(hundreds.coerceIn(0f, 1f))
        val contentW = colAdv * (2f + open) + pctGap + pctAdv
        var x = (fullW - contentW) / 2f + nudge.x
        val lineH = capH * 1.3f
        val save = c.save()
        c.clipRect(0f, margin * 0.35f + nudge.y, fullW, fullH - margin * 0.35f + nudge.y)
        val savedSize = p.textSize
        // Hundreds (blank for 0).
        if (open > 0.001f) {
            column(c, hundreds, x + colAdv * (open - 1f) * 0.5f, lineH, p, blankZero = true, nudgeY = nudge.y)
        }
        x += colAdv * open
        column(c, tens, x, lineH, p, blankZero = false, nudgeY = nudge.y)
        x += colAdv
        column(c, ones, x, lineH, p, blankZero = false, nudgeY = nudge.y)
        x += colAdv + pctGap
        p.textSize = pctSize
        c.drawText("%", x, baseline + nudge.y, p)
        p.textSize = savedSize
        c.restoreToCount(save)
    }

    private fun column(c: android.graphics.Canvas, value: Float, x: Float, lineH: Float, p: Paint, blankZero: Boolean, nudgeY: Float) {
        val base = floor(value)
        val f = value - base
        val d0 = (base.toInt() % 10 + 10) % 10
        val d1 = (d0 + 1) % 10
        val a0 = p.alpha
        if (!(blankZero && d0 == 0)) {
            p.alpha = (a0 * (1f - f * 0.6f)).toInt()
            c.drawText(Digits[d0], x, baseline - f * lineH + nudgeY, p)
        }
        if (f > 0.001f && !(blankZero && d1 == 0)) {
            p.alpha = (a0 * (0.4f + 0.6f * f)).toInt()
            c.drawText(Digits[d1], x, baseline + (1f - f) * lineH + nudgeY, p)
        }
        p.alpha = a0
    }

    private fun smooth(x: Float): Float { val t = x.coerceIn(0f, 1f); return t * t * (3f - 2f * t) }

    companion object {
        val Digits = Array(10) { it.toString() }
    }
}

/** The AGSL lens (Android 13+). One shader per celebration; each frame gets its own RenderEffect (uniform snapshot). */
@RequiresApi(33)
private class GlassEngine(private val shader: RuntimeShader) {
    private var gen = -1
    private var sharpShader: BitmapShader? = null
    private var heightShader: BitmapShader? = null

    fun effect(g: GlassGlyphs, lx: Float, ly: Float, tint: Color, dark: Boolean, density: Float): RenderEffect {
        if (gen != g.generation || sharpShader == null) {
            // New shader objects whenever the bitmaps were redrawn, so the GPU copy is refreshed.
            sharpShader = BitmapShader(g.sharp!!, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            heightShader = BitmapShader(g.height!!, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            gen = g.generation
        }
        shader.setInputShader("mask", sharpShader!!)
        shader.setInputShader("height", heightShader!!)
        shader.setFloatUniform("uLight", lx, ly)
        shader.setFloatUniform("uSlope", g.blurR * 1.5f)
        shader.setFloatUniform("uRefract", g.size * 0.06f)
        shader.setFloatUniform("uDisp", 0.28f)
        shader.setFloatUniform("uDark", if (dark) 1f else 0f)
        shader.setFloatUniform("uTint", tint.red, tint.green, tint.blue, if (dark) 0.34f else 0.26f)
        shader.setFloatUniform("uShadow", if (dark) 0.0f else 0.16f)
        shader.setFloatUniform("uShadowOff", 0f, g.size * 0.035f)
        shader.setFloatUniform("uSpec", 0.9f)
        val lens = RenderEffect.createRuntimeShaderEffect(shader, "content")
        val frost = 5f * density
        return RenderEffect.createChainEffect(lens, RenderEffect.createBlurEffect(frost, frost, Shader.TileMode.CLAMP))
    }

    companion object {
        fun create(): GlassEngine? = runCatching { GlassEngine(RuntimeShader(GLASS_GLYPH_AGSL)) }.getOrNull()
    }
}

private const val GLASS_GLYPH_AGSL = """
uniform shader content;   // the backdrop behind the glyphs (already frosted by a small blur)
uniform shader mask;      // sharp glyph coverage in .a
uniform shader height;    // blurred glyph coverage in .a = a rounded height field
uniform float2 uLight;    // unit, screen direction towards the light
uniform float uSlope;
uniform float uRefract;
uniform float uDisp;
uniform float uDark;
uniform float4 uTint;     // frost tint (straight rgb) and its amount
uniform float uShadow;
uniform float2 uShadowOff;
uniform float uSpec;

float H(float2 p) { return height.eval(p).a; }

half4 main(float2 p) {
    float m = mask.eval(p).a;
    float sh = uShadow * H(p - uShadowOff) * (1.0 - m);
    if (m < 0.003) { return half4(0.0, 0.0, 0.0, half(sh)); }
    float e = 1.25;
    float2 g = float2(H(p + float2(e, 0.0)) - H(p - float2(e, 0.0)), H(p + float2(0.0, e)) - H(p - float2(0.0, e))) / (2.0 * e);
    float h = H(p);
    float2 gn = -g * uSlope;                    // points outwards on the bevel, ~0 on the flat top
    float3 n = normalize(float3(gn * 1.6, 1.0));
    float edge = clamp(length(gn) * 1.6, 0.0, 1.0);

    // Refraction through the rounded rim: look inwards (magnifies), a little R/G/B split at the edge.
    float2 off = -n.xy * uRefract;
    float3 bg = float3(
        content.eval(p + off * (1.0 + uDisp)).r,
        content.eval(p + off).g,
        content.eval(p + off * (1.0 - uDisp)).b
    );

    float fres = pow(clamp(1.0 - n.z, 0.0, 1.0), 0.8);
    float3 L = normalize(float3(uLight, 0.9));
    float lam = clamp(dot(n, L), 0.0, 1.0);
    float3 Hv = normalize(L + float3(0.0, 0.0, 1.0));
    float spec = pow(clamp(dot(n, Hv), 0.0, 1.0), 70.0) * uSpec;
    float facing = dot(normalize(n.xy + float2(1e-4, 0.0)), uLight) * edge;

    // Rim: a thin line along the outline (low height), bright where it faces the light, a dimmer echo opposite.
    float rimBand = (1.0 - smoothstep(0.5, 0.68, h)) * smoothstep(0.0, 0.5, m);
    float rim = rimBand * (0.22 + 0.78 * clamp(facing, 0.0, 1.0) + 0.4 * clamp(-facing, 0.0, 1.0));

    float3 frost = mix(float3(1.0), uTint.rgb, uTint.a);
    float3 lightBody = bg * (0.93 - 0.24 * fres) + frost * (0.09 * (1.0 - fres) + 0.02);
    float3 darkBody = bg * 0.8 + frost * (0.2 + 0.3 * fres);
    float3 body = mix(lightBody, darkBody, uDark);
    body *= 0.9 + 0.22 * lam;
    body += float3(rim * mix(0.95, 0.8, uDark) + spec);
    body = clamp(body, 0.0, 1.0);
    return half4(half3(body * m), half(m + sh));
}
"""

/**
 * Gentle tilt for the specular (accelerometer, low-passed). Registered only while [enabled]; [out] gets x, y in
 * -1..1 (device left/right, towards/away). Nothing is allocated per event.
 */
@Composable
fun rememberTilt(enabled: Boolean): FloatArray {
    val context = LocalContext.current
    val out = remember { FloatArray(2) }
    DisposableEffect(enabled) {
        if (!enabled) return@DisposableEffect onDispose { }
        val sm = context.getSystemService(android.content.Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val x = (-e.values[0] / SensorManager.GRAVITY_EARTH).coerceIn(-1f, 1f)
                val y = (e.values[1] / SensorManager.GRAVITY_EARTH).coerceIn(-1f, 1f)
                out[0] += (x - out[0]) * 0.08f
                out[1] += (y - out[1]) * 0.08f
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit
        }
        if (sensor != null) sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        onDispose { sm?.unregisterListener(listener) }
    }
    return out
}

/** For callers that keep the glass number's light moving: [t] seconds since the number appeared. */
fun glassLightSweep(t: Float): Float {
    val k = (t / 1.4f).coerceIn(0f, 1f)
    val e = 1f - (1f - k) * (1f - k)
    return (1f - e) * 1.3f
}
