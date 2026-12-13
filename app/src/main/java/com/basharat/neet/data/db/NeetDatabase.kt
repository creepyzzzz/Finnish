package com.basharat.neet.data.db

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.basharat.neet.data.seed.NcertSyllabus

@Database(
    entities = [
        ChapterEntity::class,
        ColumnEntity::class,
        CellTickEntity::class,
        TaskEntity::class,
        StudyDayEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class NeetDatabase : RoomDatabase() {
    abstract fun tasks(): TaskDao
    abstract fun syllabus(): SyllabusDao
    abstract fun studyDays(): StudyDayDao

    companion object {
        fun build(context: Context): NeetDatabase =
            Room.databaseBuilder(context, NeetDatabase::class.java, "neet.db")
                .addCallback(SeedCallback)
                .addMigrations(Migrations.V1_TO_V2)
                .build()
    }
}

/**
 * Fresh installs only (an update from v0.1.0 runs [Migrations.V1_TO_V2] instead): inserts the 79 NCERT chapters
 * and the six default columns inside the create transaction, so the very first query already sees them.
 */
private object SeedCallback : RoomDatabase.Callback() {
    override fun onCreate(db: SupportSQLiteDatabase) {
        NcertSyllabus.chapters.forEach { c ->
            val values = ContentValues().apply {
                put("id", c.id)
                put("subject", c.subject.name)
                put("classLevel", c.classLevel)
                put("ncertNumber", c.ncertNumber)
                put("title", c.title)
                put("sortOrder", c.sortOrder)
            }
            db.insert("chapter", SQLiteDatabase.CONFLICT_IGNORE, values)
        }
        Migrations.insertDefaultColumns(db)
    }
}
