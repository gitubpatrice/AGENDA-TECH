package com.filestech.agenda_tech.widget

import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import org.junit.jupiter.api.Test

/**
 * The widget's lines under their day. A user's report (2026-12-22): the widget reads a week, but a line
 * said only the time, so tomorrow at 10:00 looked like today at 10:00.
 */
class WidgetDaysTest {

    private val today = LocalDate.of(2026, 12, 22)

    private fun row(date: LocalDate, time: String, title: String = time) = WidgetRow(date, time, title)

    @Test
    fun `each day gets its own heading, in order, with its lines in order`() {
        val rows = listOf(
            row(today, "09:00"),
            row(today, "14:30"),
            row(today.plusDays(1), "10:00"),
            row(today.plusDays(3), "20:00"),
        )

        val days = groupByDay(rows, today)

        assertThat(days.map { it.date }).containsExactly(today, today.plusDays(1), today.plusDays(3)).inOrder()
        assertThat(days[0].rows.map { it.time }).containsExactly("09:00", "14:30").inOrder()
        assertThat(days[1].rows.map { it.time }).containsExactly("10:00")
        assertThat(days[2].rows.map { it.time }).containsExactly("20:00")
    }

    @Test
    fun `the same time on two days stays on two days`() {
        val days = groupByDay(listOf(row(today, "10:00", "A"), row(today.plusDays(1), "10:00", "B")), today)

        assertThat(days.map { day -> day.rows.map { it.title } }).containsExactly(listOf("A"), listOf("B")).inOrder()
    }

    @Test
    fun `an occurrence still running from before today is filed under today, first`() {
        val rows = listOf(
            row(today.minusDays(2), "Journée", "Holiday since Sunday"),
            row(today.minusDays(1), "22:00", "Night shift"),
            row(today, "08:00", "Breakfast"),
            row(today.plusDays(1), "10:00", "Dentist"),
        )

        val days = groupByDay(rows, today)

        assertThat(days.map { it.date }).containsExactly(today, today.plusDays(1)).inOrder()
        assertThat(days[0].rows.map { it.title })
            .containsExactly("Holiday since Sunday", "Night shift", "Breakfast").inOrder()
    }

    @Test
    fun `no line, no day`() {
        assertThat(groupByDay(emptyList(), today)).isEmpty()
    }
}
