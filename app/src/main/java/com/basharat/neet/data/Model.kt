package com.basharat.neet.data

/**
 * The six NEET sections (v0.27.0). Stored in Room by [name]; never rename a constant (it is persisted).
 * Chemistry is permanently split into Physical, Inorganic and Organic, just as Biology is Zoology and Botany.
 */
enum class Subject(val title: String, val short: String) {
    PHYSICS("Physics", "Phy"),
    PHYSICAL("Physical", "Phys"),
    INORGANIC("Inorganic", "Inorg"),
    ORGANIC("Organic", "Org"),
    ZOOLOGY("Zoology", "Zoo"),
    BOTANY("Botany", "Bot"),
}

/**
 * The six fixed stages of v0.1.0 (schema version 1, table `stage_tick`, stored by [name]).
 * Since v0.2.0 the columns are user-editable rows in `progress_column`; this enum only maps the old data in
 * [com.basharat.neet.data.db.Migrations] (v1 -> v2). [columnId] is the id the v1 -> v2 migration gives each column.
 * Never rename a constant.
 */
enum class Stage(val columnId: Long, val label: String, val icon: String) {
    NCERT(1, "Read", "book-open"),
    NOTES(2, "Notes", "notebook-pen"),
    PYQ(3, "PYQs", "file-text"),
    REV1(4, "Rev 1", "rotate-ccw"),
    REV2(5, "Rev 2", "repeat"),
    MOCK(6, "Mock", "target"),
}

/**
 * The columns every subject starts with (v0.3.0+: each subject owns its own copy and edits it freely).
 * Migrating from v0.2.0 renames the old short defaults to these where the student had not renamed them.
 */
val DefaultColumns: List<String> = listOf("NCERT read", "Notes", "PYQs", "Revision 1", "Revision 2", "Mock test")
