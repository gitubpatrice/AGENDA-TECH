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
