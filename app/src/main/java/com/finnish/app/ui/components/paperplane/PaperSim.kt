package com.finnish.app.ui.components.paperplane

import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * v0.44.0 Paper Plane: the dynamics (pure Kotlin, no Android, unit-testable).
 *
 * Everything moves by integrated physics at a FIXED 120 Hz step on the motion clock (real time x Motion Speed),
 * independent of the display's frame rate; the renderer interpolates between the last two steps.
 *
 * World: window px, x right, y down, z away from the viewer (z < 0 = lifted toward the viewer, above the list).
 * Scale: the finished dart is drawn [PlaneDp] long and stands for a real 28 cm dart (Stengel, Princeton: 28 cm long,
 * 12 cm span, L/D 5.2 at 3.7 m/s), so gravity is 9.81 m/s^2 in that scale (about 4200 dp/s^2 on a 120 dp dart).
 * The crumpled ball is a 6 g, 7.2 cm ball of A4 (drag coefficient ~0.75, restitution ~0.35 on a hard rim:
 * notebookfun.com "Paper toss" teaching notes). Quadratic drag a = -k |v| v with k = rho Cd A / (2 m).
 *
 * Springs are exact closed-form damped oscillators (springStep), attitudes are rotation matrices integrated from
 * angular velocity (orientation springs give torque = K * axis-angle error - C * w); the ball's spin keeps its
 * angular momentum while it shrinks (I w constant, I ~ r^2).
 */

internal const val SimHz = 120f
internal const val SimH = 1f / SimHz
private const val Sub = 4

/** Phases of one plane. */
internal enum class PlanePhase { Folding, Flight, InBin, Toast, Tucked, BinBack, Return, Landing, Fading, Done }

/** The shared glass bin. Positions in window px; [restX] / [restY] = the centre of its rim ellipse. */
internal class BinSim(val d: Float) {
    val topW = 66f * d
    val botW = 50f * d
    val height = 70f * d
    val rimRy = 7f * d
    val wall = 2.5f * d
    var restX = 0f
    var restY = 0f
    // state: x, y, vx, vy, scale, scaleV, squash, squashV, jiggle, jiggleV, alpha, alphaV, glint, glintV
    val s = FloatArray(N)
    val p = FloatArray(N)
    var visible = false
    /** What the bin is doing: 0 hidden / leaving, 1 resting, 2 into the toast ring, 3 back out of it. */
    var mode = 0
    var ringX = 0f
    var ringY = 0f
    var ringScale = 0.4f
    var ringAlpha = 1f
    var appearT = 0f

    fun show(now: Boolean) {
        if (!visible) {
            visible = true
            s[X] = restX; s[Y] = restY; s[VX] = 0f; s[VY] = 0f
            s[S] = 0f; s[SV] = 0f; s[SQ] = 1f; s[SQV] = 0f; s[J] = 0f; s[JV] = 0f
            s[A] = 0f; s[AV] = 0f; s[G] = 0f; s[GV] = 0f
            s.copyInto(p)
        }
        mode = 1
        if (now) appearT = 0f
    }

    fun step(h: Float) {
        if (!visible) return
        appearT += h
        val tx: Float
        val ty: Float
        val ts: Float
        val ta: Float
        when (mode) {
            1, 3 -> { tx = restX; ty = restY; ts = 1f; ta = 1f }
            2 -> { tx = ringX; ty = ringY; ts = ringScale; ta = ringAlpha }
            else -> { tx = s[X]; ty = s[Y]; ts = 0f; ta = 0f }
        }
        val posW = omegaOf(if (mode == 2) 0.34f else 0.36f)
        springStep(s, X, VX, tx, posW, 0.86f, h)
        springStep(s, Y, VY, ty, posW, 0.86f, h)
        // Scale in on a lively spring (a little overshoot), out on a firm one.
        springStep(s, S, SV, ts, omegaOf(if (mode == 0) 0.26f else 0.42f), if (mode == 1) 0.58f else 0.9f, h)
        springStep(s, A, AV, ta, omegaOf(0.2f), 1f, h)
        // Squash and jiggle: stiff, lightly damped (a glass vessel on a soft table), excited by impacts.
        springStep(s, SQ, SQV, 1f, omegaOf(0.16f), 0.32f, h)
        springStep(s, J, JV, 0f, omegaOf(0.2f), 0.28f, h)
        springStep(s, G, GV, 0f, omegaOf(0.9f), 1f, h)
        if (mode == 0 && s[S] < 0.01f && abs(s[SV]) < 0.05f) visible = false
    }

    fun impact(speed: Float, dx: Float) {
        // A paper ball is light: a small squash and sideways sway, proportional to the hit.
        s[SQV] -= (speed / (900f * d)).coerceAtMost(1.4f) * 2.2f
        s[JV] += (dx / topW) * (speed / (900f * d)).coerceAtMost(1.2f) * 0.25f
        s[G] = 1f; s[GV] = 0f
    }

    companion object {
        const val X = 0; const val Y = 1; const val VX = 2; const val VY = 3
        const val S = 4; const val SV = 5; const val SQ = 6; const val SQV = 7
        const val J = 8; const val JV = 9; const val A = 10; const val AV = 11; const val G = 12; const val GV = 13
        const val N = 14
    }
}

/**
 * One deleted row's journey. Create it with the block's window rect; call [step] at [SimH] on the motion clock;
 * read the interpolated pose through [lerp] in the draw.
 */
internal class PlaneSim(
    val model: FoldModel,
    val bin: BinSim,
    /** Density (px per dp). */
    val d: Float,
    seed: Int,
    /** The block's window rect at the moment of Delete. */
    val rowLeft: Float,
    val rowTop: Float,
    val rowW: Float,
    val rowH: Float,
    val screenW: Float,
    val screenH: Float,
) {
    val rnd = PaperRandom(seed)
    // ---- state (s = current step, p = previous step; the renderer lerps) ----
    val s = FloatArray(N)
    val p = FloatArray(N)
    var phase = PlanePhase.Folding
        private set
    var t = 0f
        private set
    private var phaseT = 0f

    /** Sheet centre <-> block top-left: the band sits [model.margin] below the sheet's top. */
    private val homeDx = rowW / 2f
    private val homeDy = rowH / 2f
    val zLift = -34f * d

    /** Folding scale: the sheet's long side to ~min(62 % of the window, 230 dp). Launch scale: a [PlaneDp] dart. */
    val foldScale = min(1f, min(0.62f * screenW, 230f * d) / model.length)
    val launchScale = PlaneDp * d / model.length

    // Physics constants at launch scale.
    private val planeLenPx = launchScale * model.length
    private val mPerPx = 0.28f / planeLenPx
    val g = 9.81f / mPerPx
    private val kBall = 0.314f * mPerPx
    private val kPlane = 0.1378f * mPerPx
    private val kLift = 0f
    val ballR get() = model.ballR * s[S]

    // Seeded character of this throw.
    private val wobblePhase = rnd.next() * 6.283f
    private val wobbleHz = 4.6f + rnd.next() * 1.8f
    private val twist = floatArrayOf(rnd.signed() * 11f, rnd.signed() * 11f, rnd.signed() * 7f)
    val hoverX: Float
    val hoverY: Float
    /** Where the sheet folds: under the row, pulled in so the whole sheet (at folding scale) stays on screen. */
    private val foldX: Float

    // Timeline (base s).
    private var launchAt = -1f
    private var crumpleAt = -1f
    private var predicted = 0f
    private var captureAt = -1f
    private var popAt = -1f
    private var settleT = 0f
    private var floorHits = 0
    var collapsedFired = false
        private set
    /** Folding started this fold (index) and it has not ticked yet (sound / haptic hook). */
    private val ticked = BooleanArray(model.stepCount)

    // Events, polled by the moment after each step batch (no lambdas held by the sim).
    var evCollapsed = false
    var evFoldTick = false
    var evLand = false
    var evLandSpeed = 0f
    var evWantToast = false
    var evTucked = false
    var evHandoff = false
    var evDone = false

    /** Undo: where the restored row is now (window rect), kept current by the moment; NaN = not known yet. */
    var targetLeft = Float.NaN
    var targetTop = Float.NaN
    var targetW = 0f
    var targetH = 0f
    var targetLive = false

    /** Ball attached to the bin (local offset from the bin's rim centre at bin scale 1). */
    private var ballLx = 0f
    private var ballLy = 0f
    var ballInside = false
        private set
    var fade = 1f
        private set

    // Scratch.
    private val rt = FloatArray(9)
    private val err = FloatArray(3)
    private val scratch = FloatArray(9)
    private val inc = FloatArray(9)
    private val tmp = FloatArray(9)

    init {
        s[X] = rowLeft + homeDx
        s[Y] = rowTop + homeDy
        s[S] = 1f
        setIdentity3(s, R0)
        for (k in 0 until model.stepCount) s[ANG + k] = model.rest[k]
        s[SLOT] = 1f
        val binBottom = bin.restY + bin.height
        // Fold beside the bin's column (left or right, seeded), so the throw arcs in from the side, never up through it.
        val side = if (rnd.next() < 0.5f) -1f else 1f
        val reach = max(0.27f * screenW, 108f * d)
        val margin = 0.5f * PlaneDp * d + 12f * d
        hoverX = (bin.restX + side * reach).coerceIn(margin, screenW - margin)
        val half = foldScale * model.w / 2f + 10f * d
        foldX = if (half * 2f >= screenW) screenW / 2f else mix(rowLeft + homeDx, screenW / 2f, 0.5f).coerceIn(half, screenW - half)
        hoverY = (rowTop + homeDy - 24f * d).coerceIn(binBottom + 150f * d, max(binBottom + 150f * d, screenH - 220f * d))
        s.copyInto(p)
    }

    val lit: Float get() = clamp01(-s[Z] / -zLift)

    // ------------------------------------------------------------------------------------------------------------

    fun step() {
        s.copyInto(p)
        val h = SimH
        t += h
        phaseT += h
        when (phase) {
            PlanePhase.Folding -> stepFolding(h)
            PlanePhase.Flight -> stepFlight(h)
            PlanePhase.InBin, PlanePhase.Toast, PlanePhase.Tucked -> stepBall(h)
            PlanePhase.BinBack -> stepBall(h)
            PlanePhase.Return -> stepReturn(h)
            PlanePhase.Landing -> stepLanding(h)
            PlanePhase.Fading -> { fade = (fade - h / 0.16f).coerceAtLeast(0f); if (fade <= 0f) { phase = PlanePhase.Done; evDone = true } }
            PlanePhase.Done -> Unit
        }
    }

    private fun enter(ph: PlanePhase) { phase = ph; phaseT = 0f }

    // ---- folding -----------------------------------------------------------------------------------------------

    private fun stepFolding(h: Float) {
        // The list closes the gap (critically damped, from 50 ms).
        if (t > 0.05f) springStep(s, SLOT, SLOTV, 0f, omegaOf(0.30f), 1f, h)
        if (!collapsedFired && t > 0.05f && s[SLOT] < 0.002f) { s[SLOT] = 0f; s[SLOTV] = 0f; collapsedFired = true; evCollapsed = true }
        // Lift toward the viewer and drift to the folding spot.
        springStep(s, Z, VZ, zLift, omegaOf(0.30f), 0.86f, h)
        if (t > 0.05f) {
            // Fold where the whole sheet is on screen, then carry the finished dart out to the launch side.
            val tx = if (t < 0.60f) foldX else hoverX
            springStep(s, X, VX, tx, omegaOf(if (t < 0.60f) 0.48f else 0.40f), 0.92f, h)
            springStep(s, Y, VY, hoverY, omegaOf(0.48f), 0.92f, h)
        }
        springStep(s, S, SV, if (t < 0.58f) foldScale else launchScale, omegaOf(if (t < 0.58f) 0.40f else 0.32f), 0.92f, h)
        if (t > 0.10f && !bin.visible) bin.show(true)
        foldSprings(h, forward = true, t0 = 0f)
        // Aim: turn the nose toward the launch direction during the last folds.
        if (t > 0.62f) {
            val (vx, vy) = launchVelocity()
            aimAt(vx, vy, 0f)
            attitudeSpring(h, omegaOf(0.34f), 0.9f, 1f)
        }
        val wingsDone = s[ANG + FoldModel.W1] > 0.96f * model.folded[FoldModel.W1]
        if (t >= 0.92f && wingsDone || t >= 1.15f) launch()
    }

    /** Fold-angle springs on the forward (delete) or reverse (undo) schedule. */
    private fun foldSprings(h: Float, forward: Boolean, t0: Float) {
        val tt = t - t0
        for (k in 0 until model.stepCount) {
            if (!model.used[k]) continue
            val start = if (forward) FoldStart[k] else UnfoldStart[k]
            if (tt < start) continue
            val target = if (forward) model.folded[k] else model.rest[k]
            val margin = FoldModel.isMargin(k)
            val resp = if (margin) 0.24f else if (forward) 0.15f else 0.14f
            val zeta = if (margin) 0.78f else 0.70f
            springStep(s, ANG + k, ANGV + k, target, omegaOf(resp), zeta, h)
            // Paper cannot pass through itself: a flat fold stops at pi (or at 0 unfolding), with a soft bounce.
            if (model.flat[k]) {
                val a = s[ANG + k]
                if (a > PI_F) { s[ANG + k] = PI_F; if (s[ANGV + k] > 0f) s[ANGV + k] *= -0.22f }
                if (a < 0f) { s[ANG + k] = 0f; if (s[ANGV + k] < 0f) s[ANGV + k] *= -0.22f }
            }
            if (!ticked[k] && abs(s[ANG + k] - target) < 0.05f) { ticked[k] = true; if (!margin) evFoldTick = true }
        }
    }

    // ---- launch and flight --------------------------------------------------------------------------------------

    private var lvx = 0f
    private var lvy = 0f
    private var solvedAtT = -1f

    /** The launch velocity, solved (and cached per step) from where the plane is now. */
    private fun launchVelocity(): Pair<Float, Float> {
        if (solvedAtT != t) {
            solveDelete(s[X], s[Y])
            solvedAtT = t
        }
        return Pair(lvx, lvy)
    }

    private fun launch() {
        val (vx, vy) = launchVelocity()
        s[VX] = vx; s[VY] = vy
        launchAt = t
        crumpleAt = t + 0.06f
        enter(PlanePhase.Flight)
    }

    /** Drag coefficient while crumpling ([c] 0 = plane, 1 = ball). */
    private fun kDrag(c: Float) = mix(kPlane, kBall, c)

    /**
     * Integrates translational flight one sub-step: gravity and quadratic drag (plane -> ball as it crumples). A dart
     * thrown nose-first flies at ~zero angle of attack over this short a hop, so lift is left out (it would loop it).
     */
    private fun flightSub(st: FloatArray, dt: Float, c: Float) {
        val vx = st[0]; val vy = st[1]
        val sp = sqrt(vx * vx + vy * vy)
        val k = kDrag(c)
        var ax = -k * sp * vx
        var ay = g - k * sp * vy
        if (sp > 1f) {
            // Upper side of the path: the perpendicular with negative y (lift opposes gravity).
            var nx = vy / sp; var ny = -vx / sp
            if (ny > 0f) { nx = -nx; ny = -ny }
            val l = kLift * (1f - c) * sp * sp
            ax += l * nx; ay += l * ny
        }
        st[0] = vx + ax * dt
        st[1] = vy + ay * dt
        st[2] += st[0] * dt
        st[3] += st[1] * dt
    }

    private val sh = FloatArray(6)

    /**
     * Simulates a throw from (x0, y0) with (vx, vy) and the crumple schedule; returns (apex y, x where the ball's
     * centre comes down through [yLine]) in [out]. Same integrator and step as the real flight.
     */
    private fun shoot(x0: Float, y0: Float, vx: Float, vy: Float, yLine: Float, crumpleDelay: Float, out: FloatArray, yUp: Float = Float.NaN) {
        sh[0] = vx; sh[1] = vy; sh[2] = x0; sh[3] = y0
        sh[4] = 0f; sh[5] = 0f // crumple, its velocity
        var tt = 0f
        var apex = y0
        val dt = SimH / Sub
        var x = Float.NaN
        var xUp = Float.NaN
        var steps = 0
        while (steps < 2400) {
            if (tt > crumpleDelay) springStep(sh, 4, 5, 1f, omegaOf(CrumpleResp), CrumpleZeta, dt)
            val yPrev = sh[3]
            flightSub(sh, dt, clamp01(sh[4]))
            tt += dt
            if (sh[3] < apex) apex = sh[3]
            if (xUp.isNaN() && yPrev > yUp && sh[3] <= yUp) xUp = sh[2]
            if (sh[1] > 0f && sh[3] >= yLine) { x = sh[2]; break }
            steps++
        }
        out[0] = apex; out[1] = x; out[2] = tt
        if (out.size > 3) out[3] = xUp
    }

    private val so = FloatArray(4)
    private val so2 = FloatArray(4)
    /** Apex above the rim for this throw (dp), raised once if [ApexDp] would graze the bin on the way up. */
    private var apexDp = -1f

    /**
     * The throw's apex: [ApexDp] above the rim, unless the ball would then rise past the bin's outer wall too close
     * to clear its lip (a long throw from low on the screen climbs almost straight up). Then the apex is raised (a
     * higher, longer arc) until the rising ball passes the lip with room to spare. Chosen once per throw.
     */
    private fun chooseApex(x0: Float, y0: Float) {
        val r = model.ballR * launchScale
        val clear = bin.topW / 2f + r + 6f * d
        val top = r + 8f * d
        var a = ApexDp
        while (true) {
            apexDp = a
            solveFor(x0, y0)
            shoot(x0, y0, lvx, lvy, bin.restY - r, CrumpleDelay, so, yUp = bin.restY)
            val xUp = so[3]
            val ok = xUp.isNaN() || abs(xUp - bin.restX) >= clear
            if (ok || bin.restY - r - (a + 14f) * d < top || a >= 220f) break
            a += 14f
        }
    }

    /** Newton on (vx, vy) so the ball tops out [apexDp] above the rim and drops through the opening's centre. */
    private fun solveDelete(x0: Float, y0: Float) {
        if (apexDp < 0f) chooseApex(x0, y0) else solveFor(x0, y0)
    }

    private fun solveFor(x0: Float, y0: Float) {
        val r = model.ballR * launchScale
        val yLine = bin.restY - r
        val apexY = min(bin.restY - r - apexDp * d, y0 - 40f * d)
        val targetX = bin.restX
        // Drag-free guess.
        var vy = -sqrt(2f * g * max(y0 - apexY, 10f * d))
        val tUp = -vy / g
        val tDown = sqrt(2f * max(yLine - apexY, 1f) / g)
        var vx = (targetX - x0) / (tUp + tDown)
        repeat(8) {
            shoot(x0, y0, vx, vy, yLine, CrumpleDelay, so)
            val e0 = so[0] - apexY
            val e1 = (if (so[1].isNaN()) x0 else so[1]) - targetX
            if (abs(e0) < 0.3f && abs(e1) < 0.3f) { predicted = so[2]; lvx = vx; lvy = vy; return }
            val hx = 2f * d
            val hy = 2f * d
            shoot(x0, y0, vx + hx, vy, yLine, CrumpleDelay, so2)
            val a00 = (so2[0] - so[0]) / hx
            val a10 = ((if (so2[1].isNaN()) x0 else so2[1]) - (if (so[1].isNaN()) x0 else so[1])) / hx
            shoot(x0, y0, vx, vy + hy, yLine, CrumpleDelay, so2)
            val a01 = (so2[0] - so[0]) / hy
            val a11 = ((if (so2[1].isNaN()) x0 else so2[1]) - (if (so[1].isNaN()) x0 else so[1])) / hy
            val det = a00 * a11 - a01 * a10
            if (abs(det) < 1e-9f) return@repeat
            val dvx = (a11 * e0 - a01 * e1) / det
            val dvy = (-a10 * e0 + a00 * e1) / det
            vx -= dvx.coerceIn(-800f * d, 800f * d)
            vy -= dvy.coerceIn(-800f * d, 800f * d)
        }
        predicted = so[2]
        lvx = vx; lvy = vy
    }

    private fun stepFlight(h: Float) {
        // Crumple: starts a beat after launch, like a hand closing on it mid-air.
        if (t > crumpleAt) {
            if (s[C] == 0f && s[CV] == 0f) {
                // The crush gives it a twist.
                s[WX] += twist[0]; s[WY] += twist[1]; s[WZ] += twist[2]
            }
        }
        val dt = h / Sub
        repeat(Sub) {
            val tt = t - h + dt * (it + 1)
            if (tt > crumpleAt) springStep(s, C, CV, 1f, omegaOf(CrumpleResp), CrumpleZeta, dt)
            sh[0] = s[VX]; sh[1] = s[VY]; sh[2] = s[X]; sh[3] = s[Y]
            flightSub(sh, dt, clamp01(s[C]))
            s[VX] = sh[0]; s[VY] = sh[1]; s[X] = sh[2]; s[Y] = sh[3]
        }
        // Into the plane of the page (the bin's depth) and down to the ball's scale.
        springStep(s, Z, VZ, 0f, omegaOf(0.36f), 1f, h)
        springStep(s, S, SV, launchScale, omegaOf(0.3f), 1f, h)
        // Attitude: nose follows the path (weathervane) and banks into the turn until the crumple takes over.
        val c = clamp01(s[C])
        flightAttitude(h, 1f - smoothstep(0.1f, 0.6f, c))
        conserveSpin(c)
        // Ball in the bin's mouth: walls and floor.
        if (c > 0.5f) collideBin(h)
        // A ball that never came down through the opening (knocked off the lip, or off the screen) fades where it is;
        // the delete still finishes into the toast as if it had gone in, and Undo brings it back out of the bin.
        if (!entered && (s[Y] - ballR > screenH || t - launchAt > predicted + 0.8f)) missed = true
        if (missed) {
            fade = (fade - h / 0.18f).coerceAtLeast(0f)
            if (fade <= 0f) settle()
        }
    }

    private var missed = false

    /** Orientation target from the velocity (nose along the path, banked into the turn, a small seeded wobble). */
    private fun flightAttitude(h: Float, amount: Float) {
        if (amount <= 0.001f) { airDamp(h); return }
        val vx = s[VX]; val vy = s[VY]
        val sp = sqrt(vx * vx + vy * vy)
        if (sp < 1f) { airDamp(h); return }
        // Coordinated-turn bank from the path's turn rate (gravity bends it): tan(phi) = v * psidot / g.
        val ax = -kDrag(clamp01(s[C])) * sp * vx
        val ay = g - kDrag(clamp01(s[C])) * sp * vy
        val turn = (vx * ay - vy * ax) / (sp * sp)
        var bank = atan(sp * turn / g).coerceIn(-0.6f, 0.6f)
        val ft = t - launchAt
        val env = exp(-ft / 0.45f)
        bank += 0.12f * sin(6.283f * wobbleHz * ft + wobblePhase) * env
        val pitch = 0.07f * sin(6.283f * wobbleHz * 0.7f * ft + wobblePhase * 1.3f) * env
        frameFromNose(vx / sp, vy / sp, bank, pitch)
        attitudeSpring(h, omegaOf(0.16f), 0.75f, amount)
    }

    /** Rt = the attitude whose nose points along (nx0, ny0, 0), pitched up by [pitch] and rolled by [bank]. */
    private fun frameFromNose(nx0: Float, ny0: Float, bank: Float, pitch: Float) {
        // Pitch turns nose and top together about the span: n = n0 cos p + (0,0,-1) sin p, u0 = (0,0,-1) cos p - n0 sin p.
        val cp = cos(pitch); val sp = sin(pitch)
        val nx = nx0 * cp; val ny = ny0 * cp; val nz = -sp
        val u0x = -nx0 * sp; val u0y = -ny0 * sp; val u0z = -cp
        // Bank rolls the top about the nose: u = u0 cos b + (n x u0) sin b.
        val cb = cos(bank); val sb = sin(bank)
        val cx = ny * u0z - nz * u0y
        val cy = nz * u0x - nx * u0z
        val cz = nx * u0y - ny * u0x
        val ux = u0x * cb + cx * sb
        val uy = u0y * cb + cy * sb
        val uz = u0z * cb + cz * sb
        // Span w = u x n.
        val wx = uy * nz - uz * ny
        val wy = uz * nx - ux * nz
        val wz = ux * ny - uy * nx
        // Model body axes: nose m_n, top m_t = (0,0,-1), span m_s = m_t x m_n = (mny, -mnx, 0).
        val mnx = model.noseX; val mny = model.noseY
        val msx = mny
        val msy = -mnx
        // Rt = n m_n^T + w m_s^T + u m_t^T
        rt[0] = nx * mnx + wx * msx; rt[1] = nx * mny + wx * msy; rt[2] = -ux
        rt[3] = ny * mnx + wy * msx; rt[4] = ny * mny + wy * msy; rt[5] = -uy
        rt[6] = nz * mnx + wz * msx; rt[7] = nz * mny + wz * msy; rt[8] = -uz
    }

    /** Rt = rotation about the view axis taking the model nose to (vx, vy). */
    private fun aimAt(vx: Float, vy: Float, bank: Float) {
        val l = sqrt(vx * vx + vy * vy)
        if (l < 1e-3f) { setIdentity3(rt, 0); return }
        frameFromNose(vx / l, vy / l, bank, 0f)
    }

    /** Torque toward [rt] (scaled by [amount]) with damping; integrates the attitude one step. */
    private fun attitudeSpring(h: Float, w: Float, zeta: Float, amount: Float) {
        rotationError(rt, 0, s, R0, scratch, err)
        val k = w * w * amount
        val cd = 2f * zeta * w * amount
        // Semi-implicit: sub-steps keep the stiff spring stable.
        val n = 4
        val dt = h / n
        repeat(n) {
            s[WX] += (k * err[0] - cd * s[WX]) * dt
            s[WY] += (k * err[1] - cd * s[WY]) * dt
            s[WZ] += (k * err[2] - cd * s[WZ]) * dt
            integrateAttitude(dt)
            rotationError(rt, 0, s, R0, scratch, err)
        }
    }

    private fun airDamp(h: Float) {
        val f = exp(-0.5f * h)
        s[WX] *= f; s[WY] *= f; s[WZ] *= f
        integrateAttitude(h)
    }

    private fun integrateAttitude(dt: Float) {
        val wx = s[WX]; val wy = s[WY]; val wz = s[WZ]
        val wl = sqrt(wx * wx + wy * wy + wz * wz)
        if (wl * dt < 1e-7f) return
        rotation(inc, 0, wx / wl, wy / wl, wz / wl, wl * dt)
        mul3(inc, 0, s, R0, tmp, 0)
        tmp.copyInto(s, R0, 0, 9)
        orthonormalize(s, R0)
    }

    private var lastInertia = -1f

    /** Angular momentum kept while the paper compacts: I w = const with I from the plane's to the ball's. */
    private fun conserveSpin(c: Float) {
        val iPlane = (model.length * model.length + model.span * model.span) / 24f
        val iBall = 0.4f * model.ballR * model.ballR
        val e = c * c * (3f - 2f * c)
        val inertia = mix(iPlane, iBall, e)
        if (lastInertia > 0f && inertia != lastInertia) {
            val f = (lastInertia / inertia).coerceIn(0.5f, 2f)
            s[WX] *= f; s[WY] *= f; s[WZ] *= f
        }
        lastInertia = inertia
    }

    // ---- the ball and the bin -----------------------------------------------------------------------------------

    /** Inner walls (a trapezoid), the rim's two lips and the floor; restitution 0.35, a little friction. */
    private fun collideBin(h: Float) {
        val r = model.ballR * s[S] * 0.9f
        val bs = bin.s[BinSim.S].coerceAtLeast(0.01f)
        val cx = bin.s[BinSim.X]
        val rimY = bin.s[BinSim.Y]
        val topHalf = (bin.topW / 2f - bin.wall) * bs
        val botHalf = (bin.botW / 2f - bin.wall) * bs
        val floorY = rimY + (bin.height - bin.rimRy - 3f * d) * bs
        val x = s[X]; val y = s[Y]
        // Lips (the rim's tops as small circles).
        for (side in 0..1) {
            val lx = cx + (if (side == 0) -1f else 1f) * (bin.topW / 2f) * bs
            val ddx = x - lx; val ddy = y - rimY
            val dist = sqrt(ddx * ddx + ddy * ddy)
            val minD = r + 1.5f * d
            if (dist < minD && dist > 1e-3f) {
                val nx = ddx / dist; val ny = ddy / dist
                s[X] = lx + nx * minD; s[Y] = rimY + ny * minD
                bounce(nx, ny, 0.35f, 0.2f)
            }
        }
        // Only a ball that came down through the opening is inside (walls and floor); one beside the bin is not.
        if (!entered && s[VY] > 0f && y >= rimY && abs(x - cx) < topHalf) entered = true
        if (entered) {
            // Inside: walls. Left wall from (cx - topHalf, rimY) to (cx - botHalf, floorY); inward normal.
            for (side in 0..1) {
                val sg = if (side == 0) -1f else 1f
                val ax = cx + sg * topHalf; val ay = rimY
                val bx = cx + sg * botHalf; val by = floorY
                var nx = by - ay; var ny = -(bx - ax)
                val nl = sqrt(nx * nx + ny * ny)
                nx /= nl; ny /= nl
                if (nx * sg > 0f) { nx = -nx; ny = -ny } // point inward
                val dist = (s[X] - ax) * nx + (s[Y] - ay) * ny
                if (dist < r) {
                    s[X] += (r - dist) * nx; s[Y] += (r - dist) * ny
                    val vn = s[VX] * nx + s[VY] * ny
                    if (vn < 0f) { bounce(nx, ny, 0.35f, 0.25f); impactFx(abs(vn) * 0.5f) }
                }
            }
            if (s[Y] + r > floorY) {
                s[Y] = floorY - r
                val vn = s[VY]
                if (vn > 0f) {
                    if (vn > 40f * d) { floorHits++; impactFx(vn) }
                    bounce(0f, -1f, 0.35f, 0.3f)
                }
                // Rolling: spin follows the floor speed, rolling resistance slows it.
                s[WZ] = mix(s[WZ], s[VX] / r, 0.3f)
                s[VX] *= exp(-3.5f * h)
                val sp = abs(s[VX]) + abs(s[VY])
                settleT = if (sp < 22f * d) settleT + h else 0f
                if (!ballInside) ballInside = true
            }
        }
        if (entered && s[Y] > rimY - r) ballInside = true
        if (settleT > 0.07f || (ballInside && t - launchAt > predicted + 0.9f)) settle()
    }

    private var entered = false

    private fun bounce(nx: Float, ny: Float, e: Float, mu: Float) {
        val vn = s[VX] * nx + s[VY] * ny
        if (vn >= 0f) return
        val tx = -ny; val ty = nx
        val vt = s[VX] * tx + s[VY] * ty
        val nvn = -e * vn
        val nvt = vt * (1f - mu)
        s[VX] = nvn * nx + nvt * tx
        s[VY] = nvn * ny + nvt * ty
        // A knock on the spin too.
        s[WX] *= 0.7f; s[WY] *= 0.7f
    }

    private fun impactFx(speed: Float) {
        bin.impact(speed, s[X] - bin.s[BinSim.X])
        if (!evLand) { evLand = true; evLandSpeed = speed }
    }

    private fun settle() {
        if (phase != PlanePhase.Flight) return
        s[VX] = 0f; s[VY] = 0f
        val bs = bin.s[BinSim.S].coerceAtLeast(0.01f)
        if (missed) {
            // Invisible now: it rests on the bin's floor, so Undo pops it out of the bin like any other.
            ballLx = 0f
            ballLy = bin.height - bin.rimRy - 3f * d - model.ballR * launchScale * 0.9f
        } else {
            ballLx = (s[X] - bin.s[BinSim.X]) / bs
            ballLy = (s[Y] - bin.s[BinSim.Y]) / bs
        }
        ballInside = true
        enter(PlanePhase.InBin)
        evWantToast = true
    }

    /** The ball rides in the bin (into the toast and back), spin dying out. */
    private fun stepBall(h: Float) {
        val bs = bin.s[BinSim.S]
        s[X] = bin.s[BinSim.X] + ballLx * bs
        s[Y] = bin.s[BinSim.Y] + ballLy * bs
        s[S] = launchScale * bs
        val f = exp(-6f * h)
        s[WX] *= f; s[WY] *= f; s[WZ] *= f
        integrateAttitude(h)
        springStep(s, C, CV, 1f, omegaOf(CrumpleResp), 1f, h)
        when (phase) {
            PlanePhase.Toast -> if (bin.s[BinSim.A] < 0.02f && bin.ringAlpha <= 0.001f && phaseT > 0.2f) { enter(PlanePhase.Tucked); evTucked = true }
            PlanePhase.BinBack -> {
                val dx = bin.s[BinSim.X] - bin.restX
                val dy = bin.s[BinSim.Y] - bin.restY
                if (phaseT > 0.16f && dx * dx + dy * dy < 9f * d * d && bin.s[BinSim.S] > 0.9f || phaseT > 0.6f) pop()
            }
            else -> Unit
        }
    }

    /** The undo toast is up: the bin (with the ball) goes into its ring end. */
    fun toastShown() {
        if (phase == PlanePhase.InBin) { enter(PlanePhase.Toast); bin.mode = 2 }
    }

    /** The toast left without Undo (time out, swiped, replaced): done, the bin went with it. */
    fun toastGone() {
        when (phase) {
            PlanePhase.Tucked -> { phase = PlanePhase.Done; evDone = true }
            PlanePhase.Toast, PlanePhase.InBin -> { bin.mode = 0; enter(PlanePhase.Fading) }
            else -> Unit
        }
    }

    // ---- undo -------------------------------------------------------------------------------------------------

    /** Undo: the bin comes back out of the toast, then the ball pops out and flies home. */
    fun undo() {
        if (phase != PlanePhase.Toast && phase != PlanePhase.Tucked && phase != PlanePhase.InBin) return
        if (phase == PlanePhase.Tucked) {
            // Out from behind the ring, from the ring's place.
            bin.visible = true
            bin.s[BinSim.X] = bin.ringX; bin.s[BinSim.Y] = bin.ringY; bin.s[BinSim.S] = bin.ringScale
            bin.s[BinSim.A] = 0f
            bin.s.copyInto(bin.p)
        }
        bin.mode = 3
        bin.ringAlpha = 1f
        enter(PlanePhase.BinBack)
    }

    private var retX = 0f
    private var retY = 0f

    private fun pop() {
        // Launch from the ball's place to where the sheet's centre goes (the restored row's slot).
        val tl = if (targetLeft.isNaN()) rowLeft else targetLeft
        val tt = if (targetTop.isNaN()) rowTop else targetTop
        retX = tl + homeDx
        retY = tt + homeDy
        val x0 = s[X]; val y0 = s[Y]
        val r = model.ballR * s[S]
        // Clear the rim by a ball and a half, then fall to the slot (drag included, no crumple change in the fit).
        val apexY = bin.restY - r * 1.6f
        val vy = -sqrt(2f * g * max(y0 - apexY, 8f * d)) * 1.02f
        val tUp = -vy / g
        val tDown = sqrt(2f * max(retY - apexY, 1f) / g)
        var vx = (retX - x0) / (tUp + tDown)
        // Secant on vx for the x where it comes down to retY.
        repeat(6) {
            shootReturn(x0, y0, vx, vy, retY, so)
            val e = (if (so[1].isNaN()) x0 else so[1]) - retX
            if (abs(e) < 0.5f) return@repeat
            shootReturn(x0, y0, vx + 3f * d, vy, retY, so2)
            val dd = ((if (so2[1].isNaN()) x0 else so2[1]) - (if (so[1].isNaN()) x0 else so[1])) / (3f * d)
            if (abs(dd) > 1e-6f) vx -= (e / dd).coerceIn(-900f * d, 900f * d)
        }
        shootReturn(x0, y0, vx, vy, retY, so)
        predicted = so[2]
        s[VX] = vx; s[VY] = vy
        s[WX] += twist[1] * 0.6f; s[WY] -= twist[0] * 0.6f
        popAt = t
        fade = 1f
        missed = false
        ballInside = false
        bin.mode = 0
        lastInertia = -1f
        enter(PlanePhase.Return)
    }

    private fun shootReturn(x0: Float, y0: Float, vx: Float, vy: Float, yLine: Float, out: FloatArray) {
        sh[0] = vx; sh[1] = vy; sh[2] = x0; sh[3] = y0; sh[4] = 1f; sh[5] = 0f
        var tt = 0f
        var apex = y0
        val dt = SimH / Sub
        var x = Float.NaN
        var steps = 0
        while (steps < 2400) {
            if (tt > 0.05f) springStep(sh, 4, 5, 0f, omegaOf(UncrumpleResp), CrumpleZeta, dt)
            flightSub(sh, dt, clamp01(sh[4]))
            tt += dt
            if (sh[3] < apex) apex = sh[3]
            if (sh[1] > 0f && sh[3] >= yLine) { x = sh[2]; break }
            steps++
        }
        out[0] = apex; out[1] = x; out[2] = tt
    }

    private fun stepReturn(h: Float) {
        val ft = t - popAt
        val dt = h / Sub
        repeat(Sub) {
            val tt = ft - h + dt * (it + 1)
            if (tt > 0.05f) springStep(s, C, CV, 0f, omegaOf(UncrumpleResp), CrumpleZeta, dt)
            sh[0] = s[VX]; sh[1] = s[VY]; sh[2] = s[X]; sh[3] = s[Y]
            flightSub(sh, dt, clamp01(s[C]))
            s[VX] = sh[0]; s[VY] = sh[1]; s[X] = sh[2]; s[Y] = sh[3]
        }
        val c = clamp01(s[C])
        conserveSpin(c)
        // Back up off the page as it becomes paper again.
        springStep(s, Z, VZ, zLift, omegaOf(0.4f), 1f, h)
        // As it re-forms, the nose finds the path again.
        flightAttitude(h, 1f - smoothstep(0.2f, 0.7f, c))
        if (ft >= predicted - 0.14f || ft > 1.4f) {
            captureAt = t
            enter(PlanePhase.Landing)
        }
    }

    /** Caught at the slot: the flight's momentum is absorbed by a critically damped spring while it unfolds. */
    private fun stepLanding(h: Float) {
        val lt = t - captureAt
        if (!targetLeft.isNaN()) { retX = targetLeft + homeDx; retY = targetTop + homeDy }
        springStep(s, X, VX, retX, omegaOf(0.22f), 1f, h)
        springStep(s, Y, VY, retY, omegaOf(0.22f), 1f, h)
        springStep(s, C, CV, 0f, omegaOf(0.18f), 1f, h)
        // Flat again, nose back to the row's direction.
        setIdentity3(rt, 0)
        attitudeSpring(h, omegaOf(0.26f), 1f, 1f)
        foldSprings(h, forward = false, t0 = captureAt)
        if (lt > 0.24f) springStep(s, S, SV, 1f, omegaOf(0.34f), 1f, h) else springStep(s, S, SV, foldScale, omegaOf(0.3f), 1f, h)
        springStep(s, Z, VZ, if (lt > 0.50f) 0f else zLift, omegaOf(0.28f), 1f, h)
        if (targetLive) springStep(s, SLOT, SLOTV, 1f, omegaOf(0.32f), 1f, h)
        // Hand-off: everything at rest on the row (or a safety timeout), snapped exactly in the same step.
        var rest = abs(s[X] - retX) < 0.5f && abs(s[Y] - retY) < 0.5f && abs(s[S] - 1f) < 0.002f && abs(s[Z]) < 0.4f && s[C] < 0.002f
        for (k in 0 until model.stepCount) if (model.used[k] && abs(s[ANG + k] - model.rest[k]) > 0.006f) rest = false
        rotationError(rt, 0, s, R0, scratch, err)
        if (abs(err[0]) + abs(err[1]) + abs(err[2]) > 0.004f) rest = false
        if (targetLive && s[SLOT] < 0.998f) rest = false
        if (rest || lt > 1.6f) {
            if (!targetLive) { enter(PlanePhase.Fading); return }
            s[X] = retX; s[Y] = retY; s[S] = 1f; s[Z] = 0f; s[C] = 0f; s[SLOT] = 1f
            setIdentity3(s, R0)
            for (k in 0 until model.stepCount) s[ANG + k] = model.rest[k]
            s.copyInto(p)
            phase = PlanePhase.Done
            evHandoff = true
            evDone = true
        }
    }

    /** No undo target ever appeared, or the overlay is going away: fade out where it is. */
    fun abandon() {
        if (phase != PlanePhase.Done) enter(PlanePhase.Fading)
    }

    /** Lerp of state index [i] between the last two steps. */
    fun lerp(i: Int, a: Float) = p[i] + (s[i] - p[i]) * a

    companion object {
        const val X = 0; const val Y = 1; const val Z = 2; const val VX = 3; const val VY = 4; const val VZ = 5
        const val S = 6; const val SV = 7
        const val R0 = 8 // 9 floats
        const val WX = 17; const val WY = 18; const val WZ = 19
        const val ANG = 20 // 12 fold angles
        const val ANGV = 32 // 12
        const val C = 44; const val CV = 45
        const val SLOT = 46; const val SLOTV = 47
        const val N = 48

        /** Finished dart length on screen (dp). */
        const val PlaneDp = 128f
        /** Apex of the throw above the bin's rim (dp, from the ball's centre). */
        const val ApexDp = 36f
        const val CrumpleDelay = 0.06f
        const val CrumpleResp = 0.27f
        const val CrumpleZeta = 0.92f
        const val UncrumpleResp = 0.26f

        /** Fold start times (s from Delete), by step: M1 M2 A B C D E1 E2 W1 W2 M3 M4. */
        val FoldStart = floatArrayOf(0.04f, 0.04f, 0.32f, 0.40f, 0.50f, 0.58f, 0.68f, 0.68f, 0.78f, 0.78f, 0.13f, 0.13f)
        /** Undo: unfold start times from the catch, reverse order (W first, the outer margin panels before the inner). */
        val UnfoldStart = floatArrayOf(0.55f, 0.55f, 0.40f, 0.34f, 0.27f, 0.21f, 0.12f, 0.12f, 0.05f, 0.05f, 0.47f, 0.47f)
    }
}
