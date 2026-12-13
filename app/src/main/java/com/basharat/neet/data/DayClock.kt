package com.basharat.neet.data

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** "Today" in the device time zone, re-emitted just after each local midnight. */
class DayClock {
    fun now(): LocalDate = LocalDate.now(ZoneId.systemDefault())

    fun startOfDayMillis(day: LocalDate): Long =
        day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    fun millisUntilNextMidnight(): Long {
        val zone = ZoneId.systemDefault()
        val now = ZonedDateTime.now(zone)
        val next = now.toLocalDate().plusDays(1).atStartOfDay(zone)
        return (next.toInstant().toEpochMilli() - now.toInstant().toEpochMilli()).coerceAtLeast(1_000L)
    }

    val today: Flow<LocalDate> = flow {
        while (true) {
            emit(now())
            delay(millisUntilNextMidnight() + 500)
        }
    }
}
