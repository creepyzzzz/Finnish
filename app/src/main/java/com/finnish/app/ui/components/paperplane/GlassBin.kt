package com.finnish.app.ui.components.paperplane

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.unit.IntSize
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * v0.44.0 Paper Plane: the glass recycle bin, drawn in the draw phase from [BinSim]'s interpolated state.
 *
 * A tapered glass tumbler seen a little from above: an elliptical mouth, straight tapered walls, a rounded foot.
 * Liquid-glass look in Mochi's spirit (the app's glass is Mochi's; the bin is drawn here because it is a free-
 * flying, squashing object, not a control):
 *  - Android 13+: the page behind it (recorded by [paperBackdrop]) is blurred and REFRACTED through an AGSL lens
 *    (thick-glass edges bend the background outward, slight chromatic split, a little magnification);
 *  - Android 12: blurred only; Android 11 and below: a frosted tint over the unblurred page;
 *  - then a body tint, an inner shadow toward the foot, the dark inside of the mouth, the ball (drawn by the caller
 *    between [drawBack] and [drawFront], so it is seen through the front wall), the front wall's tint, a rim
 *    highlight on the mouth's front lip, edge highlights, a specular streak, the recycle mark, and a glint that
 *    sweeps across after an impact. Squash and sway come from springs in [BinSim].
 * Shapes, brushes, shader and effects are built once per bin size and theme (no per-frame allocation).
 */
internal class GlassBinPainter(private val bin: BinSim, private val dark: Boolean) {
    private val d = bin.d
    private val tw = bin.topW
    private val bw = bin.botW
    private val h = bin.height
    private val ry = bin.rimRy
    private val footRy = ry * 0.75f
    /** Local coordinates: origin at the rim ellipse's centre, y down; the foot's lowest point at y = h. */
    val body = Path()
    private val mouth = Path()
    private val frontWall = Path()
    private val backArc = Path()
    private val frontArc = Path()
    private val leftEdge = Path()
    private val rightEdge = Path()
    private val streak = Path()
    private val recycle = Path()
    private val recycleHeads = Path()
    private val pad = 26f * d

    private val tint = if (dark) Color(0xFFB8C6D6).copy(alpha = 0.08f) else Color(0xFFD5E0EC).copy(alpha = 0.30f)
    private val frost = if (dark) Color(0xFF2C2C2E).copy(alpha = 0.55f) else Color.White.copy(alpha = 0.62f)
    private val inside = Color.Black.copy(alpha = if (dark) 0.32f else 0.13f)
    private val outline = if (dark) Color.White.copy(alpha = 0.26f) else Color(0xFF1C2A3A).copy(alpha = 0.22f)
    private val edgeShade: Brush
    private val footGlass: Brush
    private val foot = Path()
    private val markColor = if (dark) Color.White.copy(alpha = 0.55f) else Color(0xFF34C759).copy(alpha = 0.70f)
    private val footShadow: Brush
    private val innerShadow: Brush
    private val streakBrush: Brush
    private val edgeBrush: Brush
    private val frontTint: Brush

    // Glass layer (refracted backdrop) and its effect, created lazily with the overlay's graphics context.
    var glassLayer: GraphicsLayer? = null
    private var effect: RenderEffect? = null
    private var effectFor = -1

    init {
        // Body silhouette: back half of the mouth, down the right wall, round the foot, up the left wall.
        body.moveTo(-tw / 2f, 0f)
        body.arcTo(androidx.compose.ui.geometry.Rect(-tw / 2f, -ry, tw / 2f, ry), 180f, 180f, false)
        body.lineTo(bw / 2f, h - footRy)
        body.arcTo(androidx.compose.ui.geometry.Rect(-bw / 2f, h - 2f * footRy, bw / 2f, h), 0f, 180f, false)
        body.close()
        mouth.addOval(androidx.compose.ui.geometry.Rect(-tw / 2f, -ry, tw / 2f, ry))
        frontWall.op(body, mouth, PathOperation.Difference)
        backArc.arcTo(androidx.compose.ui.geometry.Rect(-tw / 2f, -ry, tw / 2f, ry), 180f, 180f, true)
        frontArc.arcTo(androidx.compose.ui.geometry.Rect(-tw / 2f, -ry, tw / 2f, ry), 0f, 180f, true)
        leftEdge.moveTo(-tw / 2f, 0f); leftEdge.lineTo(-bw / 2f, h - footRy)
        rightEdge.moveTo(tw / 2f, 0f); rightEdge.lineTo(bw / 2f, h - footRy)
        // Specular streak: a slim tapered band down the left third of the front wall.
        val sx0 = -tw * 0.34f
        val sx1 = -tw * 0.25f
        streak.moveTo(sx0, ry * 0.9f)
        streak.lineTo(sx1, ry * 0.9f)
        streak.lineTo(sx1 * bw / tw + 1f * d, h - footRy * 2.2f)
        streak.lineTo(sx0 * bw / tw + 1f * d, h - footRy * 2.2f)
        streak.close()
        buildRecycle(0f, h * 0.56f, 11.5f * d)
        foot.addOval(androidx.compose.ui.geometry.Rect(-bw / 2f + 2f * d, h - 2f * footRy - 4f * d, bw / 2f - 2f * d, h - 1f * d))
        // Thick glass looks darker toward its walls (light refracted away) and at its heavy foot.
        val ec = Color(0xFF1C2A3A).copy(alpha = if (dark) 0.30f else 0.16f)
        edgeShade = Brush.horizontalGradient(
            0f to ec, 0.16f to Color.Transparent, 0.84f to Color.Transparent, 1f to ec.copy(alpha = ec.alpha * 0.8f),
            startX = -tw / 2f, endX = tw / 2f,
        )
        footGlass = Brush.verticalGradient(
            listOf(Color.White.copy(alpha = if (dark) 0.10f else 0.35f), Color(0xFF1C2A3A).copy(alpha = if (dark) 0.25f else 0.10f)),
            startY = h - 2f * footRy - 4f * d, endY = h,
        )
        footShadow = Brush.radialGradient(
            listOf(Color.Black.copy(alpha = if (dark) 0.45f else 0.16f), Color.Transparent),
            center = Offset(0f, h + 1.5f * d), radius = bw * 0.62f,
        )
        innerShadow = Brush.verticalGradient(
            0f to Color.Transparent, 0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = if (dark) 0.22f else 0.07f),
            startY = 0f, endY = h,
        )
        streakBrush = Brush.verticalGradient(
            listOf(Color.White.copy(alpha = if (dark) 0.22f else 0.55f), Color.White.copy(alpha = 0f)),
            startY = ry, endY = h - footRy * 2f,
        )
        edgeBrush = Brush.verticalGradient(
            listOf(Color.White.copy(alpha = if (dark) 0.42f else 0.85f), Color.White.copy(alpha = if (dark) 0.10f else 0.30f)),
            startY = 0f, endY = h,
        )
        frontTint = Brush.verticalGradient(
            listOf(Color.White.copy(alpha = if (dark) 0.05f else 0.10f), Color.White.copy(alpha = if (dark) 0.02f else 0.04f)),
            startY = 0f, endY = h,
        )
    }

    /** Three chasing arrows on a circle: the recycle mark (built once). */
    private fun buildRecycle(cx: Float, cy: Float, r: Float) {
        for (k in 0 until 3) {
            val a0 = (-90f + k * 120f + 14f)
            val sweep = 78f
            recycle.arcTo(androidx.compose.ui.geometry.Rect(cx - r, cy - r, cx + r, cy + r), a0, sweep, true)
            val ae = Math.toRadians((a0 + sweep).toDouble())
            val ex = cx + r * cos(ae).toFloat()
            val ey = cy + r * sin(ae).toFloat()
            // Tangent (direction of travel) and outward normal at the arrow's tip.
            val tx = -sin(ae).toFloat()
            val ty = cos(ae).toFloat()
            val nx = cos(ae).toFloat()
            val ny = sin(ae).toFloat()
            val hl = 4.6f * d
            val hw = 3.6f * d
            recycleHeads.moveTo(ex + tx * hl * 0.6f, ey + ty * hl * 0.6f)
            recycleHeads.lineTo(ex - tx * hl * 0.5f + nx * hw, ey - ty * hl * 0.5f + ny * hw)
            recycleHeads.lineTo(ex - tx * hl * 0.5f - nx * hw, ey - ty * hl * 0.5f - ny * hw)
            recycleHeads.close()
        }
    }

    /** The bin's local -> window transform for this frame (rim centre, scale, squash about the foot, sway). */
    private inline fun DrawScope.inBin(x: Float, y: Float, s: Float, sq: Float, sway: Float, block: DrawScope.() -> Unit) {
        withTransform({
            translate(x, y)
            scale(s, s, Offset.Zero)
            // Squash about the foot (area roughly kept), sway as a small lean about the foot.
            scale(1f + (1f - sq) * 0.6f, sq, Offset(0f, h))
            rotate(sway * 9f, Offset(0f, h))
        }, block)
    }

    /**
     * Behind the ball: foot shadow, refracted glass body, tint, inner shadow, the inside of the mouth, the back lip.
     * [backdrop] = the page recorded behind the overlay (null = frosted fallback).
     */
    fun drawBack(scope: DrawScope, backdrop: GraphicsLayer?, origin: Offset, x: Float, y: Float, s: Float, sq: Float, sway: Float, alpha: Float) = with(scope) {
        if (s < 0.02f || alpha < 0.01f) return@with
        val glass = glassLayer
        if (glass != null && backdrop != null) recordGlass(glass, backdrop, origin, x, y, s)
        inBin(x, y, s, sq, sway) {
            drawOval(footShadow, Offset(-bw * 0.62f, h - 3f * d), Size(bw * 1.24f, 9f * d), alpha = alpha)
            clipPath(body) {
                if (glass != null && backdrop != null) {
                    // The glass layer is the page behind the bin at bin scale 1 (padded), already refracted.
                    translate(-tw / 2f - pad, -ry - pad) { drawLayer(glass) }
                    drawRect(tint, Offset(-tw, -ry), Size(2f * tw, h + 2f * ry), alpha = alpha)
                } else {
                    drawRect(frost, Offset(-tw, -ry), Size(2f * tw, h + 2f * ry), alpha = alpha)
                }
                drawRect(innerShadow, Offset(-tw, -ry), Size(2f * tw, h + 2f * ry), alpha = alpha)
                drawRect(edgeShade, Offset(-tw / 2f, -ry), Size(tw, h + 2f * ry), alpha = alpha)
                drawPath(foot, footGlass, alpha = alpha)
            }
            drawPath(mouth, inside, alpha = alpha)
            drawPath(backArc, Color.White.copy(alpha = if (dark) 0.25f else 0.55f), alpha = alpha, style = Stroke(1f * d))
        }
    }

    /** In front of the ball: front wall tint, lip highlight, edges, streak, recycle mark, impact glint. */
    fun drawFront(scope: DrawScope, x: Float, y: Float, s: Float, sq: Float, sway: Float, alpha: Float, glint: Float) = with(scope) {
        if (s < 0.02f || alpha < 0.01f) return@with
        inBin(x, y, s, sq, sway) {
            drawPath(frontWall, frontTint, alpha = alpha)
            drawPath(streak, streakBrush, alpha = alpha)
            drawPath(recycle, markColor, alpha = alpha, style = Stroke(2.3f * d, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(recycleHeads, markColor, alpha = alpha)
            drawPath(leftEdge, edgeBrush, alpha = alpha, style = Stroke(1.3f * d, cap = StrokeCap.Round))
            drawPath(rightEdge, edgeBrush, alpha = alpha * 0.7f, style = Stroke(1.1f * d, cap = StrokeCap.Round))
            drawPath(body, outline, alpha = alpha, style = Stroke(0.9f * d))
            drawPath(frontArc, Color.White.copy(alpha = if (dark) 0.55f else 0.95f), alpha = alpha, style = Stroke(1.5f * d))
            // Glint: a soft diagonal band sweeping left -> right after an impact (G springs 1 -> 0).
            if (glint > 0.01f) {
                val prog = 1f - glint
                val gx = mix(-tw * 0.9f, tw * 0.9f, prog)
                val a = sin(PI.toFloat() * prog).coerceAtLeast(0f) * (if (dark) 0.35f else 0.6f) * alpha
                clipPath(frontWall) {
                    withTransform({ rotate(22f, Offset(gx, h / 2f)) }) {
                        drawRect(Color.White, Offset(gx - 4f * d, -h), Size(8f * d, 3f * h), alpha = a, blendMode = BlendMode.SrcOver)
                    }
                }
            }
        }
    }

    /**
     * Records the page behind the bin into [glass] at bin scale 1 with [pad] around it (refraction samples there),
     * and gives it the glass effect once per size. The page is drawn at 1 / s so the bin's own scale restores it.
     */
    private fun DrawScope.recordGlass(glass: GraphicsLayer, backdrop: GraphicsLayer, origin: Offset, x: Float, y: Float, s: Float) {
        val wpx = (tw + 2f * pad).roundToInt()
        val hpx = (h + ry + 2f * pad).roundToInt()
        val key = wpx * 10000 + hpx
        if (effectFor != key) {
            effect = makeEffect(wpx.toFloat(), hpx.toFloat())
            effectFor = key
            glass.renderEffect = effect
        }
        val left = x - (tw / 2f + pad) * s
        val top = y - (ry + pad) * s
        glass.record(this, layoutDirection, IntSize(wpx, hpx)) {
            withTransform({
                scale(1f / s, 1f / s, Offset.Zero)
                translate(-(left - origin.x), -(top - origin.y))
            }) { drawLayer(backdrop) }
        }
    }

    private fun makeEffect(w: Float, hh: Float): RenderEffect? {
        val blurR = 3.2f * d
        return when {
            Build.VERSION.SDK_INT >= 33 -> Api33.glass(w, hh, pad, tw, bw, h, ry, d, blurR)
            Build.VERSION.SDK_INT >= 31 -> android.graphics.RenderEffect.createBlurEffect(blurR, blurR, android.graphics.Shader.TileMode.CLAMP).asComposeRenderEffect()
            else -> null
        }
    }

    @RequiresApi(33)
    private object Api33 {
        fun glass(w: Float, hh: Float, pad: Float, tw: Float, bw: Float, h: Float, ry: Float, d: Float, blurR: Float): RenderEffect {
            val shader = RuntimeShader(GlassAgsl)
            shader.setFloatUniform("size", w, hh)
            shader.setFloatUniform("origin", pad + tw / 2f, pad + ry)
            shader.setFloatUniform("shape", tw, bw, h, ry)
            shader.setFloatUniform("bevel", 10f * d, 9f * d)
            val lens = android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "content")
            val blur = android.graphics.RenderEffect.createBlurEffect(blurR, blurR, android.graphics.Shader.TileMode.CLAMP)
            return android.graphics.RenderEffect.createChainEffect(lens, blur).asComposeRenderEffect()
        }
    }

    companion object {
        /**
         * Thick-glass lens: near the walls the background is sampled further out (light bent by the glass's curved
         * edge), more strongly for red than blue (a faint dispersion), the middle slightly magnified; the foot bends
         * the background upward. Coordinates: layer px; origin = the rim centre in the layer.
         */
        private const val GlassAgsl = """
uniform shader content;
uniform float2 size;
uniform float2 origin;
uniform float4 shape;   // top width, bottom width, height, rim radius y
uniform float2 bevel;   // edge lens width, strength
half4 main(float2 p) {
    float2 q = p - origin;
    float t = clamp(q.y / shape.z, 0.0, 1.0);
    float halfW = mix(shape.x, shape.y, t) * 0.5;
    float ax = abs(q.x);
    float e = halfW - ax;                                  // distance to the side wall
    float side = 1.0 - smoothstep(0.0, bevel.x, e);
    side *= side;
    float foot = smoothstep(shape.z - bevel.x * 1.6, shape.z, q.y);
    float2 dir = float2(sign(q.x), 0.0);
    float2 off = dir * side * bevel.y + float2(0.0, -foot * foot * bevel.y * 0.8);
    float2 mag = q * 0.94;                                 // a little magnification in the middle
    float2 base = origin + mag;
    half4 r = content.eval(base + off * 1.08);
    half4 g = content.eval(base + off);
    half4 b = content.eval(base + off * 0.92);
    return half4(r.r, g.g, b.b, g.a);
}
"""
    }
}
