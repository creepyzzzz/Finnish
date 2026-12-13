package com.basharat.neet.ui.common

/** String routes for the single MochiNavHost. */
object Routes {
    const val ROOT = "root"
    const val CHAPTER = "chapter/"
    fun chapter(id: String) = CHAPTER + id
    /** mochiNavSource key of a chapter row; the chapter page morphs out of it. */
    fun chapterSource(id: String) = "chapter-src-$id"
}
