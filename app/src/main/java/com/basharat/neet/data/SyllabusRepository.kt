package com.basharat.neet.data

import com.basharat.neet.data.db.ChapterEntity
import com.basharat.neet.data.db.StageTickEntity
import com.basharat.neet.data.db.SyllabusDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** A chapter joined with its ticks. [doneAt] is indexed by [Stage.bit]; null = not ticked. */
data class ChapterProgress(val chapter: ChapterEntity, val doneAt: List<Long?>) {
    val mask: Int = doneAt.foldIndexed(0) { i, m, t -> if (t != null) m or (1 shl i) else m }
    val doneCount: Int = Integer.bitCount(mask)
}

class SyllabusRepository(private val dao: SyllabusDao) {

    fun progress(): Flow<List<ChapterProgress>> = combine(dao.chapters(), dao.ticks()) { chapters, ticks ->
        val byChapter = ticks.groupBy { it.chapterId }
        chapters.map { c ->
            val slots = arrayOfNulls<Long>(Stage.COUNT)
            byChapter[c.id]?.forEach { slots[it.stage.bit] = it.doneAt }
            ChapterProgress(c, slots.toList())
        }
    }

    suspend fun setTick(chapterId: String, stage: Stage, done: Boolean) {
        if (done) {
            dao.tick(StageTickEntity(chapterId, stage, System.currentTimeMillis()))
        } else {
            dao.untick(chapterId, stage)
        }
    }
}
