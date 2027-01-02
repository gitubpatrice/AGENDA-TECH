package com.filestech.agenda_tech.domain.recurrence

import java.time.LocalDate
import java.time.ZoneId

/**
 * A day as the instants it runs between, its end excluded. Twenty-three or twenty-five hours long where the
 * clocks change.
 *
 * FIAB-2 — an event belongs to every day it [overlaps], not only to the one it starts on, so a holiday of two
 * days shows on both. One definition, for the month view and for the month widget.
 */
class DayWindow private constructor(private val startUtcMillis: Long, private val endUtcMillis: Long) {

    fun overlaps(eventStartUtcMillis: Long, eventEndUtcMillis: Long): Boolean =
        eventStartUtcMillis < endUtcMillis && eventEndUtcMillis > startUtcMillis

    companion object {
        fun of(date: LocalDate, zone: ZoneId) = DayWindow(
            startUtcMillis = date.atStartOfDay(zone).toInstant().toEpochMilli(),
            endUtcMillis = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
        )
    }
}
