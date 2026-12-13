package com.basharat.neet

import android.content.Context
import com.basharat.neet.data.DayClock
import com.basharat.neet.data.StudyDayRepository
import com.basharat.neet.data.SyllabusRepository
import com.basharat.neet.data.TaskRepository
import com.basharat.neet.data.db.NeetDatabase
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

    companion object {
        @Volatile private var instance: AppGraph? = null

        fun get(context: Context): AppGraph =
            instance ?: synchronized(this) { instance ?: AppGraph(context).also { instance = it } }
    }
}
