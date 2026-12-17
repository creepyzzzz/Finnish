package com.basharat.neet.ui.syllabus

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * v0.23.0, creative moment #5 "The badges travel" (research: project workspace `research/badges-travel-research.md`).
 *
 * Opening a chapter, its six badges and its name are Mochi shared elements (`mochiNavSharedElement`) on BOTH sides:
 * the row's strip (SyllabusScreen.GridRow / StageCircle) and the chapter page (ChapterScreen). Mochi's host then
 * draws each one flying from its spot in the strip to its row on the page (own path per badge, Mochi's small arc,
 * the container's open spring; back = the close spring; predictive back and interruptions follow Mochi's `move`
 * channel, so a flight never jumps). Nothing is animated by the app per frame.
 *
 * Only the row being opened registers its shared elements ([armed], set on touch down), so the 79-row grid does not
 * carry ~500 shared handles while it scrolls.
 *
 * [covered]: the chapter whose page is on top. A tick made on the page changes the row's badge underneath; that
 * badge settles quietly (no award), so it flies home already ticked and the list shows no pop.
 */
object BadgeTravel {
    /** Chapter id whose row registers its shared elements (the last row touched). */
    var armed: String? by mutableStateOf(null)

    /** Chapter id whose page is open on top of the grid. Plain field: read in effects, never drives drawing. */
    @Volatile
    var covered: String? = null

    fun badgeKey(chapterId: String, columnId: Long): String = "badge/$chapterId/$columnId"

    fun nameKey(chapterId: String): String = "chapterName/$chapterId"

    /** Whether a badge in the grid row of [chapterId] should change without its award (its page is on top). */
    fun quietInRow(chapterId: String): Boolean = covered == chapterId

    /** The flight runs only with the setting on and Reduce Motion off (calm version = Mochi's own transition). */
    fun enabled(setting: Boolean, reduceMotion: Boolean): Boolean = setting && !reduceMotion
}
