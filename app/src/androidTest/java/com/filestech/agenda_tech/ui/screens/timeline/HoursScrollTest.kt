package com.filestech.agenda_tech.ui.screens.timeline

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

/** Where the hours are when a day opens, and that they stay there from one day to the next. */
class HoursScrollTest {

    @get:Rule
    val compose = createComposeRule()

    private val monday = LocalDate.of(2027, 1, 11)
    private lateinit var scroll: ScrollState
    private val yoga = TimelineItem(
        eventId = 1,
        title = "Yoga",
        startUtcMillis = 0,
        endUtcMillis = 0,
        occurrenceStartUtcMillis = 0,
        allDay = false,
        colorArgb = 0,
    )

    /** [startMinute]: the day's one event; null for none, or none known yet. */
    private fun day(date: LocalDate, startMinute: Int? = null) = DayTimelineData(
        date = date,
        allDayItems = emptyList(),
        positioned = listOfNotNull(startMinute).map {
            PositionedItem(yoga, it, it + 60, lane = 0, laneCount = 1)
        },
        isToday = false,
        nowMinute = null,
    )

    private fun show(first: DayTimelineData): (DayTimelineData) -> Unit {
        var shown by mutableStateOf(first)
        compose.setContent {
            scroll = rememberHoursScroll(listOf(shown))
            Box(Modifier.height(300.dp).verticalScroll(scroll)) { Box(Modifier.height(HOUR_HEIGHT * 24)) }
        }
        compose.waitForIdle()
        return { shown = it; compose.waitForIdle() }
    }

    @Test
    fun theEventsThatArriveAfterTheFirstFramePlaceTheHours() {
        val change = show(day(monday))
        val morning = scroll.value

        change(day(monday, startMinute = 17 * 60))

        assertThat(scroll.value).isGreaterThan(morning)
    }

    @Test
    fun theNextDayKeepsTheHours_evenAfterAnEmptyOne() {
        val change = show(day(monday))
        val morning = scroll.value

        change(day(monday.plusDays(1)))
        change(day(monday.plusDays(1), startMinute = 17 * 60))

        assertThat(scroll.value).isEqualTo(morning)
    }
}
