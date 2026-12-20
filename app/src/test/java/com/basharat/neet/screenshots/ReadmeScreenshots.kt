package com.basharat.neet.screenshots

import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performTouchInput
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import org.robolectric.Robolectric
import com.basharat.neet.ui.NeetApp
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.basharat.neet.AppGraph
import com.basharat.neet.data.Subject
import com.basharat.neet.data.db.CellTickEntity
import com.basharat.neet.data.db.StudyDayEntity
import com.basharat.neet.data.db.TaskEntity
import com.basharat.neet.data.settings.SurfaceStyle
import com.basharat.neet.data.settings.ThemeMode
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * README screenshots, rendered on the JVM with Robolectric native graphics + Roborazzi (no emulator, no device).
 * Sample data only (real NCERT chapter names, a few study tasks). Style = Solid, because the Liquid Glass, blur and
 * AGSL shaders need a GPU that Robolectric does not have.
 *
 *   ./gradlew :app:recordRoborazziDebug -Pscreenshots --tests '*ReadmeScreenshots*'
 *
 * PNGs land in app/build/roborazzi/; docs/images/ holds the framed copies used by the README.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi")
class ReadmeScreenshots {

    @get:Rule val compose = createEmptyComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val out = "build/roborazzi"

    @Test
    fun readme() {
        val graph = AppGraph.get(context)
        val today = LocalDate.now()
        runBlocking {
            graph.settings.update {
                it.copy(
                    theme = ThemeMode.Light, style = SurfaceStyle.Solid, guideDone = true,
                    guideDay = today.toEpochDay().toInt(), tipsDone = -1, tipDay = today.toEpochDay().toInt(),
                    reminders = false,
                )
            }
            seed(graph, today)
        }
        // NeetApp in a plain ComponentActivity: MainActivity's display / refresh-rate / alarm setup is device-only.
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        activity.setContent { NeetApp(quickAddRequests = 0, openTodayRequests = 0) }
        compose.mainClock.autoAdvance = false
        settle(3000)

        for (theme in listOf(ThemeMode.Light)) { // README uses light images only (v0.19)
            graph.settingsController.set { it.copy(theme = theme) }
            val t = theme.name.lowercase()
            tab("Today"); settle(1500)
            shot("today-$t")

            // Day sheet: tap yesterday's tile (spins the wheel to it), then tap the centred tile to open it.
            runCatching {
                // The wheel's own accessibility actions: spin to yesterday, then open that day's sheet.
                // [0] = Today's wheel (the Settings preview has a second one).
                val wheel = compose.onAllNodes(hasContentDescription("Day wheel", substring = true), useUnmergedTree = true)[0]
                wheel.performCustomAccessibilityActionWithLabel("Previous day")
                settle(1500)
                wheel.performCustomAccessibilityActionWithLabel("Open this day")
                settle(2000)
                shot("daysheet-$t")
                compose.onNode(hasContentDescription("Close"), useUnmergedTree = true).performClick()
                settle(1500)
                wheel.performCustomAccessibilityActionWithLabel("Next day")
                settle(1500)
            }.onFailure {
                println("day sheet: $it")
                println(compose.onRoot(useUnmergedTree = true).printToString().lines().filter { l -> "wheel" in l.lowercase() || "Close" in l }.joinToString("\n"))
                it.stackTrace.take(12).forEach { e -> println("  at $e") }
            }

            tab("Syllabus"); settle(4000)
            shot("syllabus-$t")
            // Koi pond: a subject further along, so the fish have room to swim.
            runCatching {
                val seg = compose.onAllNodes(hasText("Botany"), useUnmergedTree = true)[0].fetchSemanticsNode().boundsInRoot
                tap(seg.center); settle(3500)
                shot("pond-$t")
                val phy = compose.onAllNodes(hasText("Physics"), useUnmergedTree = true)[0].fetchSemanticsNode().boundsInRoot
                tap(phy.center); settle(2000)
            }.onFailure { println("pond: $it") }
            runCatching {
                val row = compose.onAllNodes(hasText("Laws of Motion"), useUnmergedTree = true)[0].fetchSemanticsNode().boundsInRoot
                tap(row.center)
                settle(1500)
                shot("chapter-$t")
                activity.onBackPressedDispatcher.onBackPressed()
                settle(1200)
            }.onFailure { println("chapter: $it") }

            tab("Settings"); settle(1500)
            shot("settings-$t")
        }
        controller.pause().stop().destroy()
    }

    private fun tab(label: String) {
        compose.onAllNodes(hasText(label), useUnmergedTree = true).fetchSemanticsNodes().let { nodes ->
            // The tab bar's label is the last match on screen (page titles come first).
            val i = nodes.indices.maxByOrNull { nodes[it].boundsInRoot.top } ?: return
            compose.onAllNodes(hasText(label), useUnmergedTree = true)[i].performClick()
        }
    }

    /** Advance frames in small steps and give Room / DataStore threads real time to deliver. */
    private fun settle(ms: Long) {
        var left = ms
        while (left > 0) {
            compose.mainClock.advanceTimeBy(50)
            // Robolectric's clock moves with Compose's, so postDelayed work (v0.19 sheet and tick timing) runs on time.
            org.robolectric.shadows.ShadowLooper.idleMainLooper(50, java.util.concurrent.TimeUnit.MILLISECONDS)
            Thread.sleep(10)
            left -= 50
        }
    }

    private fun tap(at: Offset) {
        compose.onAllNodes(androidx.compose.ui.test.isRoot())[0].performTouchInput { down(at); advanceEventTime(90); up() }
    }

    private fun shot(name: String) {
        // The whole screen (sheets draw in their own window).
        com.github.takahirom.roborazzi.captureScreenRoboImage("$out/$name.png")
    }

    /** Sample data: a believable week of NEET study, real NCERT chapter names. */
    private suspend fun seed(graph: AppGraph, today: LocalDate) {
        val db = graph.db
        val dao = db.tasks()
        val zone = ZoneId.systemDefault()
        fun at(day: LocalDate, h: Int, m: Int = 0) = day.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
        var key = 1.0
        val pastTitles = listOf(
            "Units and Measurements: NCERT read", "20 PYQs: Kinematics", "Structure of Atom notes",
            "Cell: The Unit of Life diagrams", "Revise Periodic Table trends", "Mock test 3 review",
            "Human Reproduction flashcards", "Thermodynamics numericals", "Plant Kingdom: classification chart",
        )
        for (back in 60 downTo 1) {
            val day = today.minusDays(back.toLong())
            val n = ((back * 7 + 3) % 5).let { if (back % 9 == 0) 0 else it + 1 }
            repeat(n) { i ->
                val done = at(day, 9 + i * 2)
                dao.upsert(TaskEntity(title = pastTitles[(back + i) % pastTitles.size], dueEpochDay = day.toEpochDay(),
                    completedAt = done, createdAt = done, orderKey = key++))
            }
            if (n > 0) db.studyDays().mark(StudyDayEntity(day.toEpochDay()))
        }
        // Yesterday (for the day sheet): two done, one left open.
        val y = today.minusDays(1)
        dao.upsert(TaskEntity(title = "Read NCERT: Laws of Motion", dueEpochDay = y.toEpochDay(), completedAt = at(y, 18), createdAt = at(y, 8), orderKey = key++))
        dao.upsert(TaskEntity(title = "Chemical Bonding: 30 PYQs", dueEpochDay = y.toEpochDay(), completedAt = null, createdAt = at(y, 8), orderKey = key++))

        val d = today.toEpochDay()
        val now = at(today, 8)
        dao.upsert(TaskEntity(title = "Revise Laws of Motion notes", dueEpochDay = d, completedAt = now + 3_600_000, createdAt = now, orderKey = key++))
        dao.upsert(TaskEntity(title = "Solve 30 PYQs: Chemical Bonding", dueEpochDay = d, completedAt = null, createdAt = now, orderKey = key++, dueMinute = 18 * 60 + 30))
        val list = dao.upsert(TaskEntity(title = "Biology: Cell Cycle and Cell Division", dueEpochDay = d, completedAt = null, createdAt = now, orderKey = key++))
        listOf("Read NCERT pages", "Draw mitosis stages", "Make flashcards").forEachIndexed { i, t ->
            dao.upsert(TaskEntity(title = t, dueEpochDay = d, completedAt = if (i == 0) now + 7_200_000 else null, createdAt = now, orderKey = key++, parentId = list))
        }
        dao.upsert(TaskEntity(title = "Full mock test, 3 hours", dueEpochDay = d, completedAt = null, createdAt = now, orderKey = key++))
        // Tomorrow: something planned.
        dao.upsert(TaskEntity(title = "Organic chemistry: Hydrocarbons", dueEpochDay = d + 1, completedAt = null, createdAt = now, orderKey = key++))

        val syl = db.syllabus()
        mapOf(Subject.PHYSICS to 9, Subject.PHYSICAL to 4, Subject.INORGANIC to 2, Subject.ORGANIC to 5, Subject.ZOOLOGY to 4, Subject.BOTANY to 12).forEach { (subject, chapters) ->
            val cols = syl.columnsOf(subject)
            syl.chaptersOf(subject).take(chapters).forEachIndexed { ci, ch ->
                cols.take((cols.size - ci / 2).coerceAtLeast(1)).forEach { c -> syl.tick(CellTickEntity(ch.id, c.id, now - ci * 86_400_000L)) }
            }
        }
    }
}
