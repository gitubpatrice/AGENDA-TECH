package com.filestech.agenda_tech.ui.screens.timeline

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import java.time.LocalDate

/** Where the hours of a day or a week are opened: an hour above what there is to see. */
class OpeningHourTest {

    private fun day(vararg startHours: Int, nowHour: Int? = null) = DayTimelineData(
        date = LocalDate.of(2027, 1, 12),
        allDayItems = emptyList(),
        positioned = startHours.map { hour ->
            PositionedItem(
                item = TimelineItem(1, "E", 0, 0, 0, allDay = false, colorArgb = 0),
                startMinute = hour * 60,
                endMinute = hour * 60 + 30,
                lane = 0,
                laneCount = 1,
            )
        },
        isToday = nowHour != null,
        nowMinute = nowHour?.let { it * 60 },
    )

    private fun openingHour(vararg days: DayTimelineData) = openingMinute(days.toList()) / 60.0

    @Test
    fun `a day opens on its first event`() {
        assertThat(openingHour(day(19, 21))).isEqualTo(18.0)
    }

    @Test
    fun `today opens on now, whatever it holds`() {
        assertThat(openingHour(day(9, nowHour = 15))).isEqualTo(14.0)
        assertThat(openingHour(day(nowHour = 0))).isEqualTo(0.0)
    }

    @Test
    fun `a day that holds nothing opens on the morning`() {
        assertThat(openingHour(day())).isEqualTo(7.0)
    }

    @Test
    fun `a night that began the day before does not hide the day's own events`() {
        assertThat(openingHour(day(0, 14))).isEqualTo(13.0)
        assertThat(openingHour(day(0))).isEqualTo(0.0)
    }

    @Test
    fun `a week opens on its earliest event, and on now without any`() {
        assertThat(openingHour(day(14), day(nowHour = 20), day(9))).isEqualTo(8.0)
        assertThat(openingHour(day(), day(nowHour = 20), day())).isEqualTo(19.0)
    }
}
