@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package com.finnish.app.ui.today

import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.finnish.app.ui.AddButtonAnchor
import com.finnish.app.ui.components.AppHaptics
import com.finnish.app.ui.components.PageCalm
import com.finnish.app.ui.guide.TickfishHeading
import com.finnish.app.ui.guide.TickfishRenderer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import ui.feice.mochi.navigation.LocalMochiNavEntry
import ui.feice.mochi.navigation.LocalMochiNavigator
import ui.feice.mochi.theme.MochiTheme
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * v0.50.0 "Sleeping Tickfish" (round-3 idea #8). When Today has no tasks at all ("A clean slate"), Tickfish (the same
 * [TickfishRenderer] koi as the All-done mark) naps above the words: eyes closed as soft arcs, slow breathing (~4 s),
 * a few bubbles now and then (every third one carries a little "z"). Tap: it wakes (eyes open, a blink, a startled
 * wiggle and hop), looks around, swims to the tab bar's + and nudges it (the + glyph springs), swims home and, after a
 * few seconds with no touch, dozes off again. Adding a task sends it darting off; the empty day brings it back (drawn
 * in tail first). Switch: Effects > Today > Sleeping Tickfish (`AppSettings.sleepingFish`); off = the old empty state.
 *
 * Performance: one small spring sim in plain fields stepped by a withFrameNanos loop that writes ONE long state
 * ([NapFish.frame]); only the overlay's drawBehind reads it, inside its own graphicsLayer (a RenderNode, no offscreen
 * compositing). No recomposition per frame. The loop runs only while the slot is on screen, the app is resumed, no
 * pushed page covers Today and no menu / sheet is up (PageCalm); otherwise it stops. Reduce Motion: a still sleeping
 * fish; a tap fades its eyes open for a moment (frames only during that fade).
 */
@Stable
class NapFish {
    internal var frame by mutableLongStateOf(0L)
    internal var placeGen by mutableIntStateOf(0)
    internal var visible by mutableStateOf(false)

    /** The empty slot is in the list (Today has no tasks). */
    internal var present by mutableStateOf(false)
    internal var overlay: LayoutCoordinates? = null
    internal var slot: LayoutCoordinates? = null

    // Home (slot centre) in overlay px, last known.
    internal var homeX = Float.NaN
    internal var homeY = Float.NaN

    // ---- sim (px, s, deg), home-relative ----
    internal var mode = Mode.Gone
    internal var modeT = 0f
    internal var t = 0f
    internal var px = 0f
    internal var py = 0f
    internal var vx = 0f
    internal var vy = 0f
    internal var tx = 0f
    internal var ty = 0f
    internal var heading = RestHeading
    internal var headingV = 0f
    internal var wag = 0f
    internal var wagV = 0f
    internal var squash = 0f
    internal var squashV = 0f
    internal var swimAmt = 0.06f
    internal var phase = 0f
    internal var lids = 1f
    internal var reveal = 1f
    internal var alpha = 1f
    internal var plusX = 0f
    internal var plusY = 0f
    internal var plusR = 0f
    internal var nudged = false
    internal var nextBubble = 1.6f
    internal var bubbleCount = 0
    internal var idleSince = 0f
    internal var nextBlink = 2f
    internal var rmPeek = -1f // reduce motion: seconds into the eye peek, -1 = none
    internal var pendingTap = false
    internal var woke = false

    // Snout, home-relative px (written by draw, read by the sim for bubbles).
    internal var snoutX = 0f
    internal var snoutY = -4f

    // bubbles, home-relative px
    internal val bx = FloatArray(MaxBubbles)
    internal val by = FloatArray(MaxBubbles)
    internal val bAge = FloatArray(MaxBubbles) { -1f }
    internal val bLife = FloatArray(MaxBubbles)
    internal val bR = FloatArray(MaxBubbles)
    internal val bSeed = FloatArray(MaxBubbles)
    internal val bZ = BooleanArray(MaxBubbles)
    internal var queued = -1f // a second bubble waiting (seconds until it leaves)

    enum class Mode { Gone, Arrive, Sleep, Wake, Look, Swim, Nudge, Return, Awake, Doze, Leave }

    internal fun go(m: Mode) { mode = m; modeT = 0f }

    /** True while the sim has something to animate. */
    internal fun busy(reduce: Boolean): Boolean = when {
        reduce -> rmPeek >= 0f
        else -> mode != Mode.Gone
    }

    internal fun tap() { pendingTap = true; placeGen++ }

    companion object {
        const val MaxBubbles = 6
        /** Asleep: nose a touch up, facing the way of the + (right). */
        const val RestHeading = -8f
    }
}

@Composable
fun rememberNapFish(): NapFish = remember { NapFish() }

/** The fish's place in the empty state (reserves its height; the fish itself is drawn by [SleepingTickfishLayer]). */
@Composable
fun NapSlot(nap: NapFish, modifier: Modifier = Modifier) {
    Box(
        modifier
            .width(150.dp)
            .height(SlotHeight)
            .onGloballyPositioned { nap.slot = it; nap.placeGen++ }
            .onVisibilityChanged(minDurationMs = 0, minFractionVisible = 0.05f) { nap.visible = it }
            .pointerInput(nap) { detectTapGestures { nap.tap() } },
    )
}

/**
 * The full-page layer that draws the fish (so it can swim down to the + over the list). Touch-transparent.
 * [present] = Today has no tasks and the switch is on.
 */
@Composable
fun SleepingTickfishLayer(nap: NapFish, present: Boolean, anchor: AddButtonAnchor?, reduce: Boolean, speed: Float) {
    val cs = MochiTheme.colorScheme
    val accent = cs.primary
    val eye = if (cs.isDark) Color(0xFF0B0B1E) else Color(0xFF1C1B4B)
    val bubble = lerp(accent, cs.onSurfaceVariant, if (cs.isDark) 0.35f else 0.45f)
    val density = LocalDensity.current
    val dp = density.density
    val barBottom = WindowInsets.statusBars.getTop(density) + 50f * dp
    val renderer = remember { TickfishRenderer() }
    val pose = remember { TickfishRenderer.Pose() }
    val zPath = remember { Path() }
    val scope = rememberCoroutineScope()
    val first = remember { booleanArrayOf(true) }
    val feedback = ui.feice.mochi.haptic.rememberMochiFeedback()

    SideEffect {
        if (nap.present != present) {
            nap.present = present
            if (present) {
                // First composition: already asleep. Later (the day emptied): drawn in, tail first.
                nap.px = 0f; nap.py = 0f; nap.vx = 0f; nap.vy = 0f; nap.tx = 0f; nap.ty = 0f
                nap.heading = NapFish.RestHeading; nap.headingV = 0f; nap.lids = 1f; nap.alpha = 1f
                nap.wag = 0f; nap.wagV = 0f; nap.squash = 0f; nap.squashV = 0f; nap.swimAmt = 0.06f
                if (first[0] || reduce) { nap.reveal = 1f; nap.go(NapFish.Mode.Sleep) } else { nap.reveal = 0f; nap.go(NapFish.Mode.Arrive) }
            } else if (nap.mode != NapFish.Mode.Gone) {
                if (reduce || nap.homeX.isNaN()) nap.go(NapFish.Mode.Gone) else nap.go(NapFish.Mode.Leave)
            }
            nap.frame++
        }
        first[0] = false
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifeState by lifecycle.currentStateFlow.collectAsState()
    val navigator = LocalMochiNavigator.current
    val entry = LocalMochiNavEntry.current

    LaunchedEffect(nap, reduce, speed) {
        fun shouldTick(): Boolean = lifeState.isAtLeast(Lifecycle.State.RESUMED) &&
            (nap.visible || nap.mode == NapFish.Mode.Leave) &&
            !PageCalm.calm &&
            !(entry != null && navigator?.isMovingOrCovered(entry) == true) &&
            (nap.busy(reduce) || nap.pendingTap)
        while (true) {
            snapshotFlow { nap.frame; nap.placeGen; shouldTick() }.first { shouldTick() }
            var prev = 0L
            while (shouldTick()) {
                withFrameNanos { now ->
                    if (nap.pendingTap) readPlus(nap, anchor)
                    val dt = if (prev == 0L) 0f else ((now - prev) / 1e9f).coerceIn(0f, 0.05f)
                    prev = now
                    val poke = step(nap, dt * speed, reduce, dp)
                    if (poke && anchor != null) {
                        anchor.dx = nap.plusDirX() * 7f * dp
                        anchor.dy = nap.plusDirY() * 7f * dp
                        scope.launch {
                            anchor.bounce.snapTo(0f)
                            anchor.bounce.animateTo(0f, spring(dampingRatio = 0.3f, stiffness = 520f * speed * speed), initialVelocity = 7.5f * speed)
                        }
                        AppHaptics.play(AppHaptics.Kind.Tick, 0.25f, withSound = false)
                    }
                    if (nap.woke) {
                        nap.woke = false
                        // The app's usual soft tap: its Tick (haptic + tick sound when routed), else Mochi's tick.
                        if (!AppHaptics.play(AppHaptics.Kind.Tick, 0.35f)) feedback.tick()
                    }
                    nap.frame = now
                }
            }
        }
    }

    Spacer(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { nap.overlay = it; nap.placeGen++ }
            .graphicsLayer()
            .drawBehind {
                nap.frame
                nap.placeGen
                val ov = nap.overlay
                val sl = nap.slot
                if (nap.mode == NapFish.Mode.Gone || (reduce && !nap.present)) return@drawBehind
                if (ov != null && sl != null && ov.isAttached && sl.isAttached && nap.present) {
                    val c = ov.localPositionOf(sl, Offset(sl.size.width / 2f, sl.size.height / 2f))
                    nap.homeX = c.x; nap.homeY = c.y
                }
                if (nap.homeX.isNaN()) return@drawBehind
                drawNap(nap, renderer, pose, accent, eye, bubble, zPath, barBottom, dp, reduce)
            },
    )
}

private fun readPlus(nap: NapFish, anchor: AddButtonAnchor?) {
    // Plus centre relative to home, in overlay px (the page is still while it is read).
    val ov = nap.overlay
    val r = anchor?.rect
    if (ov != null && ov.isAttached && r != null && r.width > 0f && !nap.homeX.isNaN()) {
        val c = ov.windowToLocal(r.center)
        nap.plusX = c.x - nap.homeX
        nap.plusY = c.y - nap.homeY
        nap.plusR = r.width / 2f
    } else {
        nap.plusR = 0f
    }
}


private fun NapFish.plusDirX(): Float { val l = sqrt(plusX * plusX + plusY * plusY).coerceAtLeast(1f); return plusX / l }
private fun NapFish.plusDirY(): Float { val l = sqrt(plusX * plusX + plusY * plusY).coerceAtLeast(1f); return plusY / l }

private fun c01(x: Float) = x.coerceIn(0f, 1f)
private fun smooth(a: Float, b: Float, x: Float): Float { val t = c01((x - a) / (b - a)); return t * t * (3f - 2f * t) }
private fun wrapDeg(a: Float): Float { var x = a; while (x > 180f) x -= 360f; while (x < -180f) x += 360f; return x }
private fun hash(i: Int): Float { val s = sin(i * 12.9898f + 78.233f) * 43758.547f; return s - kotlin.math.floor(s) }

/** Fish length in px for a [FishBox] box. */
private fun fishLen(dp: Float) = FishBox * dp * 0.92f

/**
 * Advances the sim by [dt] seconds. Returns true on the frame the snout touches the +.
 * Springs: position a = k (target - p) - 2 zeta sqrt(k) v (semi-implicit Euler, sub-steps <= 1/120 s).
 */
private fun step(n: NapFish, dt: Float, reduce: Boolean, dp: Float): Boolean {
    if (reduce) {
        if (n.pendingTap) { n.pendingTap = false; if (n.rmPeek < 0f) n.rmPeek = 0f }
        if (n.rmPeek >= 0f) {
            n.rmPeek += dt
            // Eyes fade open (0.2 s), stay, fade closed (0.35 s).
            n.lids = when {
                n.rmPeek < 0.2f -> 1f - n.rmPeek / 0.2f
                n.rmPeek < 1.6f -> 0f
                n.rmPeek < 1.95f -> (n.rmPeek - 1.6f) / 0.35f
                else -> { n.rmPeek = -1f; 1f }
            }
        }
        return false
    }
    var poke = false
    var left = dt
    if (n.pendingTap) {
        n.pendingTap = false
        when (n.mode) {
            NapFish.Mode.Sleep, NapFish.Mode.Doze, NapFish.Mode.Arrive -> {
                n.reveal = 1f
                n.go(NapFish.Mode.Wake)
                n.woke = true
                // Startle: a hop up, a wiggle, a squash.
                n.vy -= 150f * dp
                n.wagV += 7f
                n.squashV -= 6f
            }
            NapFish.Mode.Awake -> {
                n.go(NapFish.Mode.Look)
                n.modeT = 0.35f
                n.wagV += 4f
                n.vy -= 60f * dp
            }
            else -> Unit
        }
    }
    while (left > 0f) {
        val h = min(left, 1f / 120f)
        left -= h
        if (sub(n, h, dp)) poke = true
    }
    return poke
}

private fun sub(n: NapFish, h: Float, dp: Float): Boolean {
    n.t += h
    n.modeT += h
    val mt = n.modeT
    var poke = false
    var k = 30f
    var zeta = 0.8f
    var faceVel = false
    var faceTarget = Float.NaN
    var maxSpeed = 900f * dp
    val len = fishLen(dp)
    val hasPlus = n.plusR > 0f
    // Where the snout touches the + (fish centre), and the push-in point.
    val dl = sqrt(n.plusX * n.plusX + n.plusY * n.plusY).coerceAtLeast(1f)
    val ux = n.plusX / dl
    val uy = n.plusY / dl
    val reach = len * 0.47f + n.plusR * 0.92f
    val ax = n.plusX - ux * reach
    val ay = n.plusY - uy * reach

    when (n.mode) {
        NapFish.Mode.Gone -> return false
        NapFish.Mode.Arrive -> {
            n.reveal = c01(mt / 0.75f)
            n.tx = 0f; n.ty = 0f
            if (mt > 0.8f) n.go(NapFish.Mode.Sleep)
        }
        NapFish.Mode.Sleep -> {
            n.tx = 0f; n.ty = 0f
            n.lids = min(1f, n.lids + h * 2f)
            bubbleClock(n, h, dp)
        }
        NapFish.Mode.Wake -> {
            // Eyes open (0.06-0.22 s), one blink (0.42-0.58 s).
            n.lids = when {
                mt < 0.06f -> 1f
                mt < 0.22f -> 1f - smooth(0.06f, 0.22f, mt)
                mt < 0.42f -> 0f
                mt < 0.58f -> sin(PI.toFloat() * (mt - 0.42f) / 0.16f)
                else -> 0f
            }
            n.tx = 0f; n.ty = 0f
            k = 46f; zeta = 0.42f
            if (mt > 0.62f) n.go(NapFish.Mode.Look)
        }
        NapFish.Mode.Look -> {
            n.lids = 0f
            n.tx = 0f; n.ty = 0f
            k = 40f; zeta = 0.6f
            val toPlus = if (hasPlus) atan2(n.plusY, n.plusX) * 180f / PI.toFloat() else NapFish.RestHeading
            faceTarget = when {
                mt < 0.45f -> NapFish.RestHeading - 18f
                mt < 0.9f -> NapFish.RestHeading + 16f
                else -> toPlus
            }
            if (mt > 1.25f) n.go(if (hasPlus) NapFish.Mode.Swim else NapFish.Mode.Awake)
        }
        NapFish.Mode.Swim -> {
            // The target glides along a gentle curve to the touch point; the body springs after it.
            val u = smooth(0f, 1.0f, mt)
            val bend = sin(PI.toFloat() * u) * 0.18f
            n.tx = ax * u - uy * dl * bend
            n.ty = ay * u + ux * dl * bend
            k = 34f; zeta = 0.92f
            maxSpeed = 620f * dp
            faceVel = true
            val dx = ax - n.px; val dy = ay - n.py
            if ((mt > 0.7f && dx * dx + dy * dy < (5f * dp) * (5f * dp)) || mt > 2.6f) { n.go(NapFish.Mode.Nudge); n.nudged = false }
        }
        NapFish.Mode.Nudge -> {
            // Push in 8 dp and back, quick.
            val push = when {
                mt < 0.12f -> smooth(0f, 0.12f, mt)
                mt < 0.36f -> 1f - smooth(0.12f, 0.36f, mt)
                else -> 0f
            } * 8f * dp
            n.tx = ax + ux * push; n.ty = ay + uy * push
            k = 160f; zeta = 0.7f
            faceTarget = atan2(n.plusY, n.plusX) * 180f / PI.toFloat()
            if (!n.nudged && mt >= 0.1f) {
                n.nudged = true
                poke = true
                n.squashV -= 7f
                n.wagV -= 3f
            }
            if (mt > 0.55f) n.go(NapFish.Mode.Return)
        }
        NapFish.Mode.Return -> {
            n.tx = 0f; n.ty = 0f
            k = 14f; zeta = 0.95f
            maxSpeed = 420f * dp
            faceVel = true
            val d2 = n.px * n.px + n.py * n.py
            if (d2 < (2f * dp) * (2f * dp) && n.vx * n.vx + n.vy * n.vy < (20f * dp) * (20f * dp)) { n.go(NapFish.Mode.Awake); n.nextBlink = 1.2f }
        }
        NapFish.Mode.Awake -> {
            n.tx = 0f; n.ty = 0f
            // Blinks now and then while it waits.
            n.nextBlink -= h
            n.lids = if (n.nextBlink < 0f && n.nextBlink > -0.16f) sin(PI.toFloat() * (-n.nextBlink) / 0.16f) else 0f
            if (n.nextBlink <= -0.16f) n.nextBlink = 1.6f + 1.4f * hash(n.bubbleCount + (n.t * 3f).toInt())
            if (mt > 3.6f) n.go(NapFish.Mode.Doze)
        }
        NapFish.Mode.Doze -> {
            n.tx = 0f; n.ty = 0f
            // Droops half shut, flutters open a little, then closes for good.
            n.lids = when {
                mt < 0.55f -> 0.6f * smooth(0f, 0.55f, mt)
                mt < 0.8f -> 0.6f - 0.25f * smooth(0.55f, 0.8f, mt)
                mt < 1.6f -> 0.35f + 0.65f * smooth(0.8f, 1.6f, mt)
                else -> 1f
            }
            if (mt > 1.7f) { n.go(NapFish.Mode.Sleep); n.nextBubble = 1.4f }
        }
        NapFish.Mode.Leave -> {
            // Darts off to the right and fades.
            n.lids = 0f
            n.tx = n.px + 400f * dp; n.ty = n.py - 60f * dp
            k = 60f; zeta = 1f
            maxSpeed = 1100f * dp
            faceVel = true
            n.alpha = 1f - smooth(0.05f, 0.45f, mt)
            if (mt > 0.5f) { n.go(NapFish.Mode.Gone); n.alpha = 1f; n.homeX = Float.NaN }
        }
    }
    if (n.mode == NapFish.Mode.Gone) return poke

    // Position spring.
    val damp = 2f * zeta * sqrt(k)
    n.vx += (k * (n.tx - n.px) - damp * n.vx) * h
    n.vy += (k * (n.ty - n.py) - damp * n.vy) * h
    val sp = sqrt(n.vx * n.vx + n.vy * n.vy)
    if (sp > maxSpeed) { n.vx *= maxSpeed / sp; n.vy *= maxSpeed / sp }
    n.px += n.vx * h
    n.py += n.vy * h

    // Heading: an angular spring toward the way it swims (or a look target, or rest).
    val speedNow = sqrt(n.vx * n.vx + n.vy * n.vy)
    val want = when {
        !faceTarget.isNaN() -> faceTarget
        faceVel && speedNow > 40f * dp -> atan2(n.vy, n.vx) * 180f / PI.toFloat()
        faceVel && n.mode == NapFish.Mode.Swim && hasPlus -> atan2(n.plusY - n.py, n.plusX - n.px) * 180f / PI.toFloat()
        else -> NapFish.RestHeading
    }
    val dh = wrapDeg(want - n.heading)
    val hk = if (n.mode == NapFish.Mode.Sleep || n.mode == NapFish.Mode.Doze) 18f else 70f
    n.headingV += (hk * dh - 2f * 0.78f * sqrt(hk) * n.headingV) * h
    n.heading = wrapDeg(n.heading + n.headingV * h)

    // Tail wag and squash: underdamped springs fed by impulses.
    n.wagV += (-260f * n.wag - 2f * 0.22f * sqrt(260f) * n.wagV) * h
    n.wag += n.wagV * h
    n.squashV += (-220f * n.squash - 2f * 0.3f * sqrt(220f) * n.squashV) * h
    n.squash += n.squashV * h

    // Swimming: undulation grows with speed; asleep it barely sways (fins breathing).
    val asleep = n.mode == NapFish.Mode.Sleep || n.mode == NapFish.Mode.Arrive
    val wantSwim = if (asleep) 0.07f else (0.16f + speedNow / (260f * dp)).coerceAtMost(1f)
    n.swimAmt += (wantSwim - n.swimAmt) * (1f - exp(-h * 6f))
    n.phase += h * (if (asleep) 1.6f else 3.2f + 13f * n.swimAmt)
    if (n.phase > 1000f) n.phase -= 2f * PI.toFloat() * 150f

    // Bubbles rise in every mode (the ones already out finish).
    for (i in 0 until NapFish.MaxBubbles) {
        if (n.bAge[i] < 0f) continue
        n.bAge[i] += h
        n.by[i] -= h * (16f + 6f * n.bSeed[i]) * dp
        if (n.bAge[i] > n.bLife[i]) n.bAge[i] = -1f
    }
    return poke
}

/** Sleeping: a bubble every 2.4-4.2 s, sometimes two; every third carries a "z". */
private fun bubbleClock(n: NapFish, h: Float, dp: Float) {
    if (n.queued >= 0f) {
        n.queued -= h
        if (n.queued < 0f) { emit(n, dp, false); n.queued = -1f }
    }
    n.nextBubble -= h
    if (n.nextBubble > 0f) return
    n.bubbleCount++
    val z = n.bubbleCount % 3 == 0
    emit(n, dp, z)
    if (!z && hash(n.bubbleCount) > 0.55f) n.queued = 0.38f
    n.nextBubble = 2.4f + 1.8f * hash(n.bubbleCount * 7 + 3)
}

private fun emit(n: NapFish, dp: Float, z: Boolean) {
    var slot = -1
    for (i in 0 until NapFish.MaxBubbles) if (n.bAge[i] < 0f) { slot = i; break }
    if (slot < 0) return
    // Start at the snout (set by the last draw, home-relative).
    n.bx[slot] = n.snoutX + 1.5f * dp
    n.by[slot] = n.snoutY - 2f * dp
    n.bAge[slot] = 0f
    n.bLife[slot] = if (z) 2.5f else 1.7f + 0.5f * hash(n.bubbleCount * 5)
    n.bR[slot] = (if (z) 5.2f else 1.8f + 1.1f * hash(n.bubbleCount * 11)) * dp
    n.bSeed[slot] = hash(n.bubbleCount * 13 + slot)
    n.bZ[slot] = z
}


private fun DrawScope.drawNap(
    n: NapFish,
    renderer: TickfishRenderer,
    pose: TickfishRenderer.Pose,
    accent: Color,
    eye: Color,
    bubble: Color,
    zPath: Path,
    barBottom: Float,
    dp: Float,
    reduce: Boolean,
) {
    val hx = n.homeX
    val hy = n.homeY
    // Fade under the top bar (the layer sits above the list, so the bar's blur cannot hide it).
    val topFade = smooth(barBottom - 4f * dp, barBottom + 34f * dp, hy - SlotHalf * dp + n.py)
    val a = n.alpha * (if (n.mode == NapFish.Mode.Leave) 1f else topFade)
    if (a <= 0.004f) return
    val asleep = !reduce && (n.mode == NapFish.Mode.Sleep || n.mode == NapFish.Mode.Arrive || n.mode == NapFish.Mode.Doze)
    // Breathing: ~4 s; body lengthens a touch and the fish rises a little on the in-breath.
    val br = if (asleep) sin(2f * PI.toFloat() * n.t / 4f) else 0f
    val bob = if (asleep) 1.3f * dp * sin(2f * PI.toFloat() * n.t / 4f - 0.7f) else 0f
    pose.draw = n.reveal
    pose.swim = if (reduce) 0f else n.swimAmt
    pose.phase = if (reduce) 0f else n.phase
    pose.wag = if (reduce) 0f else n.wag
    pose.squash = if (reduce) 0f else (0.3f * br + n.squash).coerceIn(-1f, 1f)
    pose.turn = if (reduce) 0f else (-n.headingV * 0.0016f).coerceIn(-0.16f, 0.16f)
    pose.blink = 0f
    pose.eyePop = 1f
    pose.tick = 0f
    val size = FishBox * dp * (1f + 0.012f * br)
    val cx = hx + n.px
    val cy = hy + n.py + bob
    val rot = n.heading - TickfishHeading
    renderer.draw(this, Offset(cx, cy), size, accent, eye, pose, rotation = rot, alpha = a, water = accent, lids = n.lids)
    val s = renderer.snout
    n.snoutX = s.x - hx
    n.snoutY = s.y - hy

    // Bubbles: thin rings with a glint; the "z" one carries a small z.
    if (reduce) return
    for (i in 0 until NapFish.MaxBubbles) {
        val age = n.bAge[i]
        if (age < 0f) continue
        val life = n.bLife[i]
        val f = age / life
        val fadeIn = smooth(0f, 0.18f, age)
        val fadeOut = 1f - smooth(0.55f, 1f, f)
        val ba = a * fadeIn * fadeOut * 0.85f
        if (ba <= 0.004f) continue
        val r = n.bR[i] * (0.55f + 0.45f * smooth(0f, 0.35f, age)) * (1f + 0.25f * f)
        val x = hx + n.bx[i] + 3.2f * dp * sin(age * 2.3f + n.bSeed[i] * 6.28f) * smooth(0f, 0.6f, age)
        val y = hy + n.by[i]
        drawCircle(bubble, r, Offset(x, y), alpha = ba, style = Stroke(width = (0.9f + 0.1f * r / dp) * dp))
        if (!n.bZ[i]) drawCircle(bubble, r * 0.2f, Offset(x - r * 0.38f, y - r * 0.38f), alpha = ba * 0.8f)
        if (n.bZ[i]) {
            val zs = r * 0.44f
            zPath.reset()
            zPath.moveTo(x - zs, y - zs * 0.9f)
            zPath.lineTo(x + zs, y - zs * 0.9f)
            zPath.lineTo(x - zs, y + zs * 0.9f)
            zPath.lineTo(x + zs, y + zs * 0.9f)
            drawPath(zPath, bubble, alpha = ba, style = Stroke(width = 1.2f * dp, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        }
    }
}

/** The 100-unit box the fish is drawn in, dp. */
private const val FishBox = 94f
private val SlotHeight = 80.dp
private const val SlotHalf = 40f

