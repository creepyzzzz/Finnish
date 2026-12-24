package com.finnish.app.ui.common

import com.finnish.app.data.Subject

/** String routes for the single MochiNavHost. */
object Routes {
    const val ROOT = "root"
    const val CHAPTER = "chapter/"
    const val ORDER = "order/"
    const val SETTINGS = "settings/"
    fun settings(page: com.finnish.app.ui.settings.SettingsPage) = SETTINGS + page.name
    fun chapter(id: String) = CHAPTER + id
    /** Edit-order page for one subject's chapters. */
    fun order(subject: Subject) = ORDER + subject.name
    /** mochiNavSource key of a chapter row; the chapter page morphs out of it. */
    fun chapterSource(id: String) = "chapter-src-$id"
}
