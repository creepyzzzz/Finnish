package com.basharat.neet

import android.content.Context
import kotlinx.coroutines.flow.first
import com.basharat.neet.data.DayClock
import com.basharat.neet.data.StudyDayRepository
import com.basharat.neet.data.SyllabusRepository
import com.basharat.neet.data.TaskRepository
import com.basharat.neet.data.db.NeetDatabase
import com.basharat.neet.data.settings.SettingsRepository
import com.basharat.neet.widget.WidgetSync

/** Manual dependency graph (no Hilt). One instance per process, shared by the app and the widget. */
class AppGraph private constructor(context: Context) {
    private val appContext = context.applicationContext
    val clock = DayClock()
    val db: NeetDatabase = NeetDatabase.build(appContext)
    val widgetSync = WidgetSync(appContext)
    val studyDays = StudyDayRepository(db.studyDays(), clock)
    val tasks = TaskRepository(db, clock, studyDays, onChanged = widgetSync::request)
    val syllabus = SyllabusRepository(db, studyDays)
    /** App settings (DataStore "settings"); separate from Room, so the database version is unchanged. */
    val settings = SettingsRepository(appContext)
    /** Read once (blocking, a few ms) the first time the UI needs it, so the first frame already has the user's look. */
    val settingsController by lazy {
        val stored = kotlinx.coroutines.runBlocking { settings.settings.first() }
        // The enabled launcher alias is the truth for the app icon (it survives anything DataStore might miss).
        // ensureSingle also repairs "no icon" / "two icons" (should never happen) using the stored choice.
        val launcher = com.basharat.neet.data.AppIconSwitcher.ensureSingle(
            appContext,
            com.basharat.neet.data.AppIcons.byKey(stored.appIcon),
        )
        val initial = if (launcher.key != stored.appIcon) stored.copy(appIcon = launcher.key) else stored
        com.basharat.neet.data.settings.SettingsController(settings, initial).also { if (initial != stored) it.saveNow() }
    }

    /** v0.18.0: in-app updater (GitHub Releases). */
    val updater by lazy { com.basharat.neet.update.Updater(appContext) }

    companion object {
        @Volatile private var instance: AppGraph? = null

        fun get(context: Context): AppGraph =
            instance ?: synchronized(this) { instance ?: AppGraph(context).also { instance = it } }
    }
}
