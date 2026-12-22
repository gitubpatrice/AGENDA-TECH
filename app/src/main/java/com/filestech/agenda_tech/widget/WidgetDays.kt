package com.filestech.agenda_tech.widget

import java.time.LocalDate

/**
 * One event line of the agenda widget. [date] is the day it is filed under, already on the phone's
 * calendar: the first date of an all-day occurrence, the start date of a timed one.
 */
internal data class WidgetRow(val date: LocalDate, val time: String, val title: String)

/** A day of the agenda widget: its date and its event lines, in order. */
internal data class WidgetDay(val date: LocalDate, val rows: List<WidgetRow>)

/**
 * The widget's lines under their day: the widget reads a week, and a line alone says only the time, so
 * an appointment tomorrow at 10:00 looked like one today at 10:00 (reported by a user, 2026-12-22).
 *
 * [rows] come in the order of their place on the calendar, so their days come in order too. An
 * occurrence that began before [today] and is still running — a holiday that started on Saturday, a
 * night that crosses midnight — is filed under [today]: the widget starts there, and a day already gone
 * would be a heading for nothing to come. Days without an event get no heading.
 */
internal fun groupByDay(rows: List<WidgetRow>, today: LocalDate): List<WidgetDay> =
    rows.groupBy { maxOf(it.date, today) }.map { (date, dayRows) -> WidgetDay(date, dayRows) }

/** What the time column of a line says, for the day the line is filed under. */
internal sealed interface LineTime {
    /** An all-day event, or a timed one that covers the whole of today. */
    data object AllDay : LineTime

    /** It starts on its day, at [utcMillis]. */
    data class StartsAt(val utcMillis: Long) : LineTime

    /** It began before today and ends today, at [utcMillis]: written "→ 08:00". */
    data class EndsAt(val utcMillis: Long) : LineTime
}

/**
 * The time column of a line. An occurrence still running from before today is filed under today
 * ([groupByDay]), and under today its start time was a false one: a night shift from 22:00 yesterday
 * to 08:00 read "Today · 22:00" (pre-release audit of the 1.6.0). It says when it ends instead, or
 * that it fills the day when it ends later. [shownStart] and [shownEnd] are its place on the phone's
 * calendar; [todayStart] and [tomorrowStart] the phone's midnights.
 */
internal fun lineTime(
    allDay: Boolean,
    shownStart: Long,
    shownEnd: Long,
    todayStart: Long,
    tomorrowStart: Long,
): LineTime = when {
    allDay -> LineTime.AllDay
    shownStart >= todayStart -> LineTime.StartsAt(shownStart)
    // Up to midnight included: one ending at 24:00 fills the day, it does not end "→ 00:00".
    shownEnd >= tomorrowStart -> LineTime.AllDay
    else -> LineTime.EndsAt(shownEnd)
}
