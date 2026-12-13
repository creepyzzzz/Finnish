package com.basharat.neet.data

/** The four NEET sections. Stored in Room by [name]; never rename a constant (it is persisted). */
enum class Subject(val title: String, val short: String) {
    PHYSICS("Physics", "Phy"),
    CHEMISTRY("Chemistry", "Chem"),
    BOTANY("Botany", "Bot"),
    ZOOLOGY("Zoology", "Zoo"),
}

/**
 * The six fixed stages of v0.1.0 (schema version 1, table `stage_tick`, stored by [name]).
 * Since v0.2.0 the columns are user-editable rows in `progress_column`; this enum only maps the old data in
 * [com.basharat.neet.data.db.Migrations] and defines the default column set. [columnId] is the id the migration
 * and the fresh-install seed give each default column. Never rename a constant.
 */
enum class Stage(val columnId: Long, val label: String, val icon: String) {
    NCERT(1, "Read", "book-open"),
    NOTES(2, "Notes", "notebook-pen"),
    PYQ(3, "PYQs", "file-text"),
    REV1(4, "Rev 1", "rotate-ccw"),
    REV2(5, "Rev 2", "repeat"),
    MOCK(6, "Mock", "target"),
}
