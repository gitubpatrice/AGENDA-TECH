package com.filestech.agenda_tech.ui.screens.timeline

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity

/**
 * The minute a day or a week is opened on, an hour being left above it. Both opened on midnight up to 1.6.0:
 * an evening appointment was a long scroll away, and nothing said it was there.
 *
 * Today on its own opens on now. Any other day, or a week, on its first event; one that began the day before
 * is there from midnight, and only counts when there is no other. Without any, on now or on the morning.
 */
internal fun openingMinute(days: List<DayTimelineData>): Int {
    val now = days.firstNotNullOfOrNull { it.nowMinute }
    if (days.size == 1 && now != null) return (now - LEAD_MINUTES).coerceAtLeast(0)
    val starts = days.flatMap { day -> day.positioned.map { it.startMinute } }
    val first = starts.filter { it > 0 }.minOrNull() ?: starts.minOrNull() ?: now ?: MORNING_MINUTE
    return (first - LEAD_MINUTES).coerceAtLeast(0)
}

/**
 * The scroll of the hours, placed once on [openingMinute]. The events come after the first frame, so it is
 * placed again when they arrive — unless the user has scrolled by then — and never after that: going to the
 * next day or the next week keeps the hours where they are.
 */
@Composable
internal fun rememberHoursScroll(days: List<DayTimelineData>): ScrollState {
    val scroll = rememberScrollState()
    var placed by rememberSaveable { mutableStateOf(false) }
    val dragged by scroll.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragged) { if (dragged) placed = true }

    val hourHeight = with(LocalDensity.current) { HOUR_HEIGHT.toPx() }
    val target = openingMinute(days)
    val known = days.any { it.positioned.isNotEmpty() } || days.singleOrNull()?.isToday == true
    // By its middle: the first day of the week can still shift by one once the settings are read.
    val shown = days[days.size / 2].date.toEpochDay()
    val opened = rememberSaveable { shown }
    LaunchedEffect(target, known, shown) {
        // Another day or week, with nothing on the first one to place the hours on: they stay all the same.
        if (days.none { it.date.toEpochDay() == opened }) placed = true
        if (!placed) {
            scroll.scrollTo((hourHeight * target / 60).toInt())
            placed = known
        }
    }
    return scroll
}

private const val LEAD_MINUTES = 60
private const val MORNING_MINUTE = 8 * 60
