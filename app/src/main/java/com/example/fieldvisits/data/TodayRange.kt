package com.example.fieldvisits.data

import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId

/** Local-day epoch-millis bounds: start inclusive, next day's start exclusive. */
data class TodayRange(val startInclusive: Long, val endExclusive: Long)

fun todayRange(clock: Clock, zoneId: ZoneId): TodayRange {
    val today = LocalDate.now(clock.withZone(zoneId))
    return TodayRange(
        startInclusive = today.atStartOfDay(zoneId).toInstant().toEpochMilli(),
        endExclusive = today.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli(),
    )
}
