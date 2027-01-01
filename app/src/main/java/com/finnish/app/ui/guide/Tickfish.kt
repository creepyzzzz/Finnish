package com.finnish.app.ui.guide

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import com.finnish.app.ui.fish.KoiFish
import com.finnish.app.ui.fish.KoiVariety
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Tickfish, the app's mascot (v0.10.0): a realistic koi ([KoiFish], Kohaku pattern with markings in the colour it is
 * given) that is a normal, straight, living fish. Its spine bends into the app icon's checkmark only when
 * [Pose.tick] says so (the climax of the 100 % moment, a finished guide step) and relaxes back; nothing keeps it bent.
 *
 * Drawn in a 100 x 100 unit box, head pointing [TickfishHeading] degrees (up and to the right, like the icon's long
 * stroke), so callers that rotate it relative to that heading keep working. The straight fish and the tick are each
 * centred in the box; the head glides between the two while it bends.
 */
class TickfishRenderer {
    /** Everything that can move. Defaults = a straight fish at rest. */
    class Pose {
        var draw = 1f // 0..1 reveal, tail first
        var swim = 0f // 0..1 undulation
        var phase = 0f // radians, advances with swimming
        var wag = 0f // extra tail angle, radians
        var blink = 0f // 0 open .. 1 closed (narrows the eyes)
        var eyePop = 1f // eye scale (springs in after the reveal)
        var squash = 0f // -1..1 stretch along the body (jelly)
        var tick = 0f // 0 straight .. 1 the checkmark (spine bend); callers animate it and let it relax to 0
        var turn = 0f // v0.12.0: body curvature while turning (radians per spine segment, sign = turn side); 0 = straight
    }

    private val koi = KoiFish(KoiVariety.Kohaku, seed = 3)
    private val heading = TickfishHeading * (PI.toFloat() / 180f)
    private val straightHead: Offset
    private val tickHead: Offset

    init {
        straightHead = centredHead(0f)
        tickHead = centredHead(1f)
    }

    /** Where the head must be so the still pose (straight or ticked) is centred in the box. */
    private fun centredHead(tick: Float): Offset {
        koi.pose(0f, 0f, heading, LENGTH, 0f, swim = 0f, tick = tick)
        var x0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
        for (i in 0 until KoiFish.NODE_COUNT) {
            x0 = min(x0, koi.nodeX[i]); x1 = max(x1, koi.nodeX[i]); y0 = min(y0, koi.nodeY[i]); y1 = max(y1, koi.nodeY[i])
        }
        return Offset(50f - (x0 + x1) / 2f, 52f - (y0 + y1) / 2f)
    }

    /**
     * Draws the fish centred on [center], [size] px across (the 100-unit box), rotated [rotation] degrees.
     * [color] tints the markings. [eye] is kept for callers (the koi draws its own eyes). [shadow] adds a soft shadow.
     */
    @Suppress("UNUSED_PARAMETER")
    fun draw(
        scope: DrawScope,
        center: Offset,
        size: Float,
        color: Color,
        eye: Color,
        pose: Pose,
        rotation: Float = 0f,
        alpha: Float = 1f,
        flipX: Boolean = false,
        water: Color = color,
        shadow: Boolean = false,
        lids: Float = 0f,
        lidColor: Color = Color(0xFF1C2128),
    ) {
        if (alpha <= 0.001f || size <= 0.5f || pose.draw <= 0.001f) return
        val s = size / 100f
        val stretch = 1f + pose.squash * 0.08f
        val t = pose.tick.coerceIn(-0.2f, 1.2f)
        val hx = straightHead.x + (tickHead.x - straightHead.x) * t.coerceIn(0f, 1f)
        val hy = straightHead.y + (tickHead.y - straightHead.y) * t.coerceIn(0f, 1f)
        koi.hi = color
        koi.pose(hx, hy, heading, LENGTH, pose.phase, swim = pose.swim, turn = pose.turn.coerceIn(-0.16f, 0.16f) * (1f - t.coerceIn(0f, 1f)), tick = t, wag = pose.wag)
        scope.withTransform({
            translate(center.x, center.y)
            rotate(rotation, Offset.Zero)
            scale(if (flipX) -s * stretch else s * stretch, s / stretch, Offset.Zero)
            translate(-50f, -50f)
        }) {
            val l = lids.coerceIn(0f, 1f)
            val eyeScale = pose.eyePop * (1f - 0.7f * pose.blink.coerceIn(0f, 1f)) * (1f - l)
            koi.draw(this, water, alpha, reveal = pose.draw, eye = eyeScale, shadow = if (shadow) Offset(2.2f, 3.2f) else null)
            // v0.50.0 Sleeping Tickfish: closed eyes = a soft arc over each eye (fades in as [lids] closes).
            if (l > 0.01f && pose.draw > 0.9f) {
                for (side in 0..1) {
                    val sd = if (side == 0) -0.66f else 0.66f
                    val e = koi.bodyPoint(0.115f, sd)
                    val a = koi.bodyPoint(0.075f, sd)
                    val b = koi.bodyPoint(0.155f, sd)
                    val mid = koi.bodyPoint(0.115f, 0f)
                    var nx = e.x - mid.x; var ny = e.y - mid.y
                    val nl = kotlin.math.sqrt(nx * nx + ny * ny).coerceAtLeast(0.001f); nx /= nl; ny /= nl
                    val tx = (b.x - a.x) * 0.5f; val ty = (b.y - a.y) * 0.5f
                    lidPath.reset()
                    lidPath.moveTo(e.x - tx, e.y - ty)
                    lidPath.quadraticTo(e.x + nx * 1.5f, e.y + ny * 1.5f, e.x + tx, e.y + ty)
                    drawPath(lidPath, lidColor, alpha = alpha * l, style = lidStroke)
                }
            }
            val sn = koi.bodyPoint(0f, 0f)
            // Snout in the caller's space (same transform as above), for bubbles.
            val lx = (sn.x - 50f) * (if (flipX) -s * stretch else s * stretch)
            val ly = (sn.y - 50f) * (s / stretch)
            val rr = rotation * (PI.toFloat() / 180f)
            snout = Offset(center.x + lx * cos(rr) - ly * sin(rr), center.y + lx * sin(rr) + ly * cos(rr))
        }
    }

    /** v0.50.0: the snout after the last [draw], in the caller's draw space. */
    var snout: Offset = Offset.Zero
        private set
    private val lidPath = androidx.compose.ui.graphics.Path()
    private val lidStroke = androidx.compose.ui.graphics.drawscope.Stroke(
        width = 1.5f,
        cap = androidx.compose.ui.graphics.StrokeCap.Round,
    )

    /**
     * v0.19.0: the still checkmark pose's centre line and half-widths in box units (snout first; x, y, r per slice,
     * [KoiFish.SPINE_POINTS] slices), exactly as [draw] poses it with tick = 1, swim = 0 and [phase].
     */
    fun tickSpine(out: FloatArray, phase: Float = 0f) {
        koi.pose(tickHead.x, tickHead.y, heading, LENGTH, phase, swim = 0f, turn = 0f, tick = 1f, wag = 0f)
        koi.spine(out)
    }

    /** A point on the straight rest pose's centre line in box units: [u] 0 = tail .. 1 = head (for the school's slots). */
    fun pointAt(u: Float): Offset {
        val back = (1f - u.coerceIn(0f, 1f)) * LENGTH * 0.96f
        return Offset(straightHead.x - cos(heading) * back, straightHead.y - sin(heading) * back)
    }

    private companion object {
        const val LENGTH = 92f
    }
}

/** The heading of the Tickfish's head in its own box (the icon's long stroke), in degrees. */
const val TickfishHeading = -53.6f

/**
 * The bend a finished step plays: straight -> tick with a little overshoot (0.3 s), a short hold, back to straight.
 * [age] = seconds since the moment; 0 outside it.
 */
fun tickPulse(age: Float, hold: Float = 0.5f): Float {
    if (age < 0f) return 0f
    val rise = 0.3f
    val relax = 0.45f
    return when {
        age < rise -> { val x = age / rise; val e = 1f - (1f - x) * (1f - x) * (1f - x); e * (1f + 0.12f * sin(x * PI.toFloat())) }
        age < rise + hold -> 1f
        age < rise + hold + relax -> { val x = (age - rise - hold) / relax; 1f - x * x * (3f - 2f * x) }
        else -> 0f
    }
}
