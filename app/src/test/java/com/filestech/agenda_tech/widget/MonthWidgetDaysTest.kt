package com.filestech.agenda_tech.widget

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale

class MonthWidgetDaysTest {

    private val paris = ZoneId.of("Europe/Paris")

    private fun at(local: String, zone: ZoneId = paris): Long = LocalDateTime.parse(local).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `a month is drawn with its own weeks only`() {
        // The shortest and the longest there are: February 2027 starts on a Monday, August 2026 on a Saturday.
        assertThat(monthWidgetWeeks(YearMonth.of(2027, 2), DayOfWeek.MONDAY)).hasSize(4)
        assertThat(monthWidgetWeeks(YearMonth.of(2026, 8), DayOfWeek.MONDAY)).hasSize(6)
    }

    @Test
    fun `every day of the month is there once, in its column, and no other`() {
        DayOfWeek.entries.forEach { first ->
            (1..24).map { YearMonth.of(2026, 1).plusMonths(it.toLong()) }.forEach { month ->
                val weeks = monthWidgetWeeks(month, first)

                assertThat(weeks.flatten().filterNotNull()).isEqualTo((1..month.lengthOfMonth()).map(month::atDay))
                weeks.forEach { week ->
                    assertThat(week).hasSize(7)
                    week.forEachIndexed { column, date ->
                        if (date != null) assertThat(date.dayOfWeek).isEqualTo(first.plus(column.toLong()))
                    }
                }
            }
        }
    }

    @Test
    fun `an event counts on each day it covers, inside the month`() {
        val january = YearMonth.of(2027, 1)
        val counts = monthWidgetCounts(
            january,
            paris,
            listOf(
                at("2027-01-04T09:00") to at("2027-01-04T10:00"),
                at("2027-01-04T22:00") to at("2027-01-05T08:00"),
                // All day on the 9th and the 10th: it ends where the 11th starts, which is not a third day.
                at("2027-01-09T00:00") to at("2027-01-11T00:00"),
                at("2026-12-30T00:00") to at("2027-01-02T00:00"),
                at("2027-01-31T20:00") to at("2027-02-03T08:00"),
            ),
        )

        assertThat(counts.mapKeys { it.key.dayOfMonth }).containsExactly(1, 1, 4, 2, 5, 1, 9, 1, 10, 1, 31, 1)
    }

    @Test
    fun `the weekdays are named in full or by their letter, never cut and never mixed`() {
        val days = DayOfWeek.entries.toList()
        val widthOf = { text: String -> text.length * 6f }

        // "niedz." is the longest Polish one: 36 wide, and the gap after it.
        assertThat(weekdayLabels(days, Locale.forLanguageTag("pl"), columnWidth = 38f, widthOf)).contains("niedz.")
        val letters = weekdayLabels(days, Locale.forLanguageTag("pl"), columnWidth = 37f, widthOf)
        assertThat(letters).hasSize(7)
        letters.forEach { assertThat(it).hasLength(1) }
    }

    /** Santiago skips midnight when its clocks change: the day starts at one in the morning. */
    @Test
    fun `a day whose midnight does not exist has its events`() {
        val santiago = ZoneId.of("America/Santiago")
        val day = LocalDate.of(2026, 9, 6)

        val counts = monthWidgetCounts(
            YearMonth.from(day),
            santiago,
            listOf(at("2026-09-06T01:00", santiago) to at("2026-09-06T02:00", santiago)),
        )

        assertThat(counts).containsExactly(day, 1)
    }
}
