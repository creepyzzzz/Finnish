package com.basharat.neet.screenshots

import android.content.Context
import android.media.SoundPool
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.basharat.neet.AppGraph
import com.basharat.neet.R
import com.basharat.neet.data.Subject
import com.basharat.neet.data.db.CellTickEntity
import com.basharat.neet.data.db.StudyDayEntity
import com.basharat.neet.data.db.TaskEntity
import com.basharat.neet.data.settings.SurfaceStyle
import com.basharat.neet.data.settings.ThemeMode
import com.basharat.neet.ui.NeetApp
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/**
 * README animation clips: frame sequences of the app's key moments, rendered on the JVM (Robolectric native graphics,
 * paused Compose clock stepped 40 ms per frame = 25 fps), plus a timeline of every interface sound the app asked for
 * (Mochi's test sound observer and the date wheel's SoundPool), so the clips can be scored with the real sound files.
 * Light theme, Solid style.
 *
 *   ./gradlew :app:recordRoborazziDebug -Pscreenshots --tests '*ReadmeMoments*'
 *
 * Output: build/moments/<clip>/f_0000.png ... and build/moments/<clip>/sounds.csv (ms,cue,volume,rate).
 * scripts/readme-media.py turns them into the GIFs and MP4s in docs/media/.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi")
class ReadmeMoments {

    @get:Rule val compose = createEmptyComposeRule()
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val root = File("build/moments")

    private var clock = 0L
    private var clip: String? = null
    private var clipStart = 0L
    private var frameNo = 0
    private val sounds = mutableListOf<String>()
    private val lensIds = mutableListOf<Int>()

    @Test
    fun moments() {
        val graph = AppGraph.get(context)
        val today = LocalDate.now()
        runBlocking {
            graph.settings.update {
                it.copy(
                    theme = ThemeMode.Light, style = SurfaceStyle.Solid, guideDone = true,
                    guideDay = today.toEpochDay().toInt(), tipsDone = -1, tipDay = today.toEpochDay().toInt(),
                    reminders = false, autoUpdate = false, sounds = true,
                )
            }
            seed(graph, today)
        }
        observeSounds()
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        activity.setContent { NeetApp(quickAddRequests = 0, openTodayRequests = 0) }
        compose.mainClock.autoAdvance = false
        settle(3000)
        tab("Today"); settle(1500)
        lensReady()

        // 1. Date wheel: a slow drag back through the past week, a flick, then it settles.
        runCatching {
            val wheel = compose.onAllNodes(hasContentDescription("Day wheel", substring = true), useUnmergedTree = true)[0]
            val b = wheel.fetchSemanticsNode().boundsInRoot
            begin("date-wheel")
            hold(400)
            val y = b.center.y
            var x = b.left + b.width * 0.25f
            touch(wheel) { down(Offset(x - b.left, y - b.top)) }
            repeat(24) { x += 14f; touch(wheel) { moveTo(Offset(x - b.left, y - b.top), delayMillis = 40) }; frame(40) }
            repeat(5) { x += 64f; touch(wheel) { moveTo(Offset(x - b.left, y - b.top), delayMillis = 40) }; frame(40) }
            touch(wheel) { up() }
            hold(2000)
            end()
            // Back to today for the next clips.
            repeat(12) {
                val desc = wheel.fetchSemanticsNode().config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription) { null }?.joinToString() ?: ""
                if (desc.contains("Today")) return@repeat
                wheel.performCustomAccessibilityActionWithLabel("Next day"); settle(700)
            }
            println("wheel after: " + wheel.fetchSemanticsNode().config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription) { null })
        }.onFailure { fail("wheel", it) }
        settle(800)

        // 2. Gooey +: the tab bar's + melts into the new-task sheet, then closes.
        runCatching {
            begin("gooey-sheet")
            hold(400)
            val add = compose.onAllNodes(hasContentDescription("New task"), useUnmergedTree = true)
            if (add.fetchSemanticsNodes().isNotEmpty()) add[0].performClick() else tapAt(Offset(640f, 1480f))
            hold(1600)
            compose.onAllNodes(hasContentDescription("Close new task"), useUnmergedTree = true)[0].performClick()
            hold(1300)
            end()
        }.onFailure { fail("gooey", it) }
        settle(800)

        // 3. Badge tick: two tasks ticked, one after the other.
        runCatching {
            begin("badge-tick")
            hold(400)
            task("Solve 30 PYQs: Chemical Bonding").performClick()
            hold(1500)
            task("Read NCERT: Laws of Motion").performClick()
            hold(1900)
            end()
        }.onFailure { fail("badge", it) }
        settle(1500)

        // 4. The day's last tick: the tick swims free.
        runCatching {
            begin("tick-swims-free")
            hold(400)
            task("Full mock test, 3 hours").performClick()
            hold(4200)
            end()
        }.onFailure { fail("fish", it) }
        settle(1500)

        // 5. Koi pond: Botany (more water), feed twice, then stir.
        runCatching {
            tab("Syllabus"); settle(3000)
            val seg = compose.onAllNodes(hasText("Botany"), useUnmergedTree = true)[0].fetchSemanticsNode().boundsInRoot
            tapAt(seg.center); settle(3000)
            val bar = compose.onAllNodes(hasContentDescription("Botany progress", substring = true), useUnmergedTree = true)[0]
            val b = bar.fetchSemanticsNode().boundsInRoot
            println("pond bounds $b")
            begin("koi-pond")
            hold(600)
            tapAt(Offset(b.left + b.width * 0.30f, b.center.y)); hold(1500)
            tapAt(Offset(b.left + b.width * 0.12f, b.center.y)); hold(1300)
            var x = b.left + b.width * 0.08f
            val y = b.center.y
            touch(bar) { down(Offset(x - b.left, y - b.top)) }
            repeat(18) { i ->
                x += if (i < 9) 26f else -26f
                touch(bar) { moveTo(Offset(x - b.left, y - b.top), delayMillis = 40) }; frame(40)
            }
            touch(bar) { up() }
            hold(1800)
            end()
        }.onFailure { fail("pond", it) }

        // 6. The drop (v0.20.0): a task for today drops into today's tile, then one for tomorrow into tomorrow's.
        runCatching {
            tab("Today"); settle(2500)
            begin("the-drop")
            hold(400)
            compose.onAllNodes(hasContentDescription("New task"), useUnmergedTree = true)[0].performClick()
            hold(1000)
            val field = { compose.onAllNodes(androidx.compose.ui.test.hasSetTextAction(), useUnmergedTree = true)[0] }
            field().performTextInput("Revise Human Physiology")
            hold(600)
            field().performImeAction()
            hold(1200)
            compose.onAllNodes(hasText("Tomorrow"), useUnmergedTree = true)[0].performClick()
            hold(400)
            field().performTextInput("Chemistry PYQs")
            hold(600)
            field().performImeAction()
            hold(1300)
            compose.onAllNodes(hasContentDescription("Close new task"), useUnmergedTree = true)[0].performClick()
            hold(1000)
            end()
        }.onFailure { fail("drop", it) }

        controller.pause().stop().destroy()
    }

    // ---- recording -------------------------------------------------------------------------------------------------

    private fun begin(name: String) {
        clip = name; clipStart = clock; frameNo = 0; sounds.clear()
        File(root, name).apply { deleteRecursively(); mkdirs() }
        shoot()
    }

    private fun end() {
        File(root, "${clip}/sounds.csv").writeText("ms,cue,volume,rate\n" + sounds.joinToString("\n") + "\n")
        println("clip $clip: $frameNo frames, sounds=$sounds")
        clip = null
    }

    private fun hold(ms: Long) { var t = 0L; while (t < ms) { frame(40); t += 40 } }

    /** Advance one 40 ms frame (in 20 ms ticks) and capture it. */
    private fun frame(ms: Long) { settle(ms, step = 20); shoot() }

    private fun shoot() {
        val c = clip ?: return
        captureScreenRoboImage(File(root, "$c/f_${frameNo.toString().padStart(4, '0')}.png").path)
        frameNo++
    }

    /** Compose clock and Robolectric's system clock advance together, so postDelayed sounds land on time. */
    private fun settle(ms: Long, step: Long = 40) {
        var left = ms
        while (left > 0) {
            compose.mainClock.advanceTimeBy(step)
            ShadowLooper.idleMainLooper(step, TimeUnit.MILLISECONDS)
            Thread.sleep(6)
            clock += step
            left -= step
            pollLens()
        }
    }

    private fun note(cue: String, volume: Float, rate: Float) {
        if (clip == null) return
        sounds += "${clock - clipStart},$cue,$volume,$rate"
    }

    /** Mochi's sound runtime has a test observer (internal); hook it by reflection. */
    private fun observeSounds() {
        runCatching {
            val rt = Class.forName("ui.feice.mochi.sound.MochiSoundRuntime")
            val companion = rt.getField("Companion").get(null)
            val set = companion.javaClass.methods.first { it.name.startsWith("setTestSoundObserver") }
            val fn: (Any) -> Unit = { r ->
                val k = r.javaClass
                val cue = k.getMethod("getCue").invoke(r) as ui.feice.mochi.sound.MochiSoundCue
                note(cue.assetPrefix + "_" + k.getMethod("getVariant").invoke(r), k.getMethod("getVolume").invoke(r) as Float, k.getMethod("getRate").invoke(r) as Float)
            }
            set.invoke(companion, fn)
        }.onFailure { println("sound observer: $it") }
    }

    private fun lensPools(): List<SoundPool> {
        val k = Class.forName("com.basharat.neet.ui.today.LensClick")
        val inst = k.getField("INSTANCE").get(null)
        return listOf("pool", "mediaPool").mapNotNull { n -> k.getDeclaredField(n).apply { isAccessible = true }.get(inst) as? SoundPool }
    }

    private fun lensReady() {
        runCatching {
            lensIds.clear(); lensIds += listOf(R.raw.lens_tick_0, R.raw.lens_tick_1, R.raw.lens_tick_2)
            lensPools().forEach { p -> lensIds.forEach { Shadows.shadowOf(p).notifyResourceLoaded(it, true) } }
        }.onFailure { println("lens: $it") }
    }

    private fun pollLens() {
        if (lensIds.isEmpty()) return
        runCatching {
            lensPools().forEach { p ->
                val s = Shadows.shadowOf(p)
                lensIds.forEachIndexed { i, id ->
                    s.getResourcePlaybacks(id).forEach { pb -> note("lens_tick_$i", pb.leftVolume, pb.rate) }
                }
                s.clearPlayed()
            }
        }
    }

    // ---- input -----------------------------------------------------------------------------------------------------

    private fun touch(node: SemanticsNodeInteraction, block: androidx.compose.ui.test.TouchInjectionScope.() -> Unit) =
        node.performTouchInput(block)

    private fun tapAt(at: Offset) {
        compose.onAllNodes(androidx.compose.ui.test.isRoot())[0].performTouchInput { down(at); advanceEventTime(90); up() }
    }

    private fun task(title: String) = compose.onAllNodes(hasText(title), useUnmergedTree = true)[0]

    private fun tab(label: String) {
        compose.onAllNodes(hasText(label), useUnmergedTree = true).fetchSemanticsNodes().let { nodes ->
            val i = nodes.indices.maxByOrNull { nodes[it].boundsInRoot.top } ?: return
            compose.onAllNodes(hasText(label), useUnmergedTree = true)[i].performClick()
        }
    }

    private fun fail(what: String, e: Throwable) {
        println("$what: $e"); e.stackTrace.take(10).forEach { println("  at $it") }
        if (clip != null) end()
    }


    /** Sample data: a believable history (so the wheel days have colour) and three open tasks for today. */
    private suspend fun seed(graph: AppGraph, today: LocalDate) {
        val db = graph.db
        val dao = db.tasks()
        val zone = ZoneId.systemDefault()
        fun at(day: LocalDate, h: Int, m: Int = 0) = day.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
        var key = 1.0
        val past = listOf(
            "Units and Measurements: NCERT read", "20 PYQs: Kinematics", "Structure of Atom notes",
            "Cell: The Unit of Life diagrams", "Revise Periodic Table trends", "Mock test 3 review",
        )
        for (back in 40 downTo 1) {
            val day = today.minusDays(back.toLong())
            val n = ((back * 7 + 3) % 5).let { if (back % 9 == 0) 0 else it + 1 }
            repeat(n) { i ->
                val done = if ((back + i) % 4 == 0) null else at(day, 9 + i * 2)
                dao.upsert(TaskEntity(title = past[(back + i) % past.size], dueEpochDay = day.toEpochDay(),
                    completedAt = done, createdAt = at(day, 8), orderKey = key++))
            }
            if (n > 0) db.studyDays().mark(StudyDayEntity(day.toEpochDay()))
        }
        val d = today.toEpochDay()
        val now = at(today, 8)
        dao.upsert(TaskEntity(title = "Revise Laws of Motion notes", dueEpochDay = d, completedAt = now + 3_600_000, createdAt = now, orderKey = key++))
        dao.upsert(TaskEntity(title = "Solve 30 PYQs: Chemical Bonding", dueEpochDay = d, completedAt = null, createdAt = now, orderKey = key++))
        dao.upsert(TaskEntity(title = "Read NCERT: Laws of Motion", dueEpochDay = d, completedAt = null, createdAt = now, orderKey = key++))
        dao.upsert(TaskEntity(title = "Full mock test, 3 hours", dueEpochDay = d, completedAt = null, createdAt = now, orderKey = key++))
        val syl = db.syllabus()
        mapOf(Subject.PHYSICS to 9, Subject.PHYSICAL to 4, Subject.INORGANIC to 2, Subject.ORGANIC to 5, Subject.ZOOLOGY to 4, Subject.BOTANY to 12).forEach { (subject, chapters) ->
            val cols = syl.columnsOf(subject)
            syl.chaptersOf(subject).take(chapters).forEachIndexed { ci, ch ->
                cols.take((cols.size - ci / 2).coerceAtLeast(1)).forEach { c -> syl.tick(CellTickEntity(ch.id, c.id, now - ci * 86_400_000L)) }
            }
        }
    }
}
