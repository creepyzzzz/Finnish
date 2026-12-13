package com.basharat.neet.data

/** The four NEET sections. Stored in Room by [name]; never rename a constant (it is persisted). */
enum class Subject(val title: String, val short: String) {
    PHYSICS("Physics", "Phy"),
    CHEMISTRY("Chemistry", "Chem"),
    BOTANY("Botany", "Bot"),
    ZOOLOGY("Zoology", "Zoo"),
}

/**
 * The six study stages tracked per chapter, in column order.
 * Stored in Room by [name]; never rename a constant. [bit] is the position in a chapter's progress mask.
 */
enum class Stage(val bit: Int, val label: String, val short: String, val icon: String) {
    NCERT(0, "NCERT read", "Read", "book-open"),
    NOTES(1, "Notes", "Notes", "notebook-pen"),
    PYQ(2, "PYQs", "PYQs", "file-text"),
    REV1(3, "Revision 1", "Rev 1", "rotate-ccw"),
    REV2(4, "Revision 2", "Rev 2", "repeat"),
    MOCK(5, "Mock test", "Mock", "target"),
    ;

    val mask: Int get() = 1 shl bit

    companion object {
        const val COUNT = 6
        const val FULL_MASK = (1 shl COUNT) - 1
    }
}
