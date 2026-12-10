package com.rikodev.business.book.android.core.common

import java.time.LocalDate
import java.time.ZoneId
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton

interface Clock {
    fun now(): Long
    fun zone(): ZoneId = ZoneId.systemDefault()
}

@Singleton
class SystemClock @Inject constructor() : Clock {
    override fun now(): Long = System.currentTimeMillis()
}

/** Local-day helpers; all ranges are [from, to) epoch-ms. */
object Days {
    fun startOfDay(date: LocalDate, zone: ZoneId): Long = date.atStartOfDay(zone).toInstant().toEpochMilli()

    fun today(clock: Clock): LocalDate = java.time.Instant.ofEpochMilli(clock.now()).atZone(clock.zone()).toLocalDate()

    fun rangeOf(date: LocalDate, zone: ZoneId): LongRange {
        val from = startOfDay(date, zone)
        val to = startOfDay(date.plusDays(1), zone)
        return from until to
    }

    /** Offset that turns epoch-ms into a local epoch-day when divided by 86_400_000. */
    fun tzOffsetMs(zone: ZoneId, at: Long): Long = TimeZone.getTimeZone(zone).getOffset(at).toLong()

    fun epochDay(date: LocalDate): Long = date.toEpochDay()
}
