package com.basharat.neet.data

import com.basharat.neet.data.db.StudyDayDao
import com.basharat.neet.data.db.StudyDayEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.Instant
import java.time.ZoneId

/** Days with any study activity, and the current streak. */
class StudyDayRepository(private val dao: StudyDayDao, private val clock: DayClock) {

    suspend fun mark(atMillis: Long) {
        val day = Instant.ofEpochMilli(atMillis).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
        dao.mark(StudyDayEntity(day))
    }

    /**
     * Consecutive study days ending today. If today has nothing yet, the streak still counts up to yesterday
     * (it is not broken until a whole day passes with nothing).
     */
    fun streak(): Flow<Int> = combine(dao.recent(), clock.today) { days, today ->
        val set = days.toHashSet()
        var d = today.toEpochDay()
        if (d !in set) d -= 1
        var n = 0
        while (d in set) {
            n++
            d--
        }
        n
    }
}
