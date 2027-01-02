package com.filestech.agenda_tech.widget

import com.filestech.agenda_tech.domain.recurrence.DayWindow
import com.filestech.agenda_tech.ui.screens.month.MonthGrid
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/**
 * The weeks the month widget draws: those of [month] only, four to six of them, and null for the days of its
 * neighbours. The app's own grid always has six, so that it does not move from one month to the next; the
 * widget shows one month, and a row of another one would only make its own smaller.
 */
internal fun monthWidgetWeeks(month: YearMonth, firstDayOfWeek: DayOfWeek): List<List<LocalDate?>> =
    MonthGrid.weeks(month, firstDayOfWeek)
        .map { week -> week.map { date -> date.takeIf { YearMonth.from(it) == month } } }
        .filter { week -> week.any { it != null } }

/**
 * How many events each day of [month] holds, on the calendar of [zone]; the days that hold none are absent.
 * [spans] are the events' starts and ends. One that lasts several days counts on each, as in the month view.
 */
internal fun monthWidgetCounts(month: YearMonth, zone: ZoneId, spans: List<Pair<Long, Long>>): Map<LocalDate, Int> =
    (1..month.lengthOfMonth())
        .map(month::atDay)
        .associateWith { date ->
            val day = DayWindow.of(date, zone)
            spans.count { (start, end) -> day.overlaps(start, end) }
        }
        .filterValues { it > 0 }

/**
 * The names above the columns: short ("Wed", "mer.") when every one of them fits in [columnWidth], and their
 * letter otherwise. All or none: a row that mixes "M" and "Tue" reads as a mistake.
 *
 * A name that does not fit is not shortened by the launcher, it is cut: "di" for "dim." (seen on Android 14).
 */
internal fun weekdayLabels(
    days: List<DayOfWeek>,
    locale: Locale,
    columnWidth: Float,
    widthOf: (String) -> Float,
): List<String> {
    val short = days.map { it.getDisplayName(TextStyle.SHORT, locale) }
    return if (short.all { widthOf(it) + WEEKDAY_GAP_DP <= columnWidth }) {
        short
    } else {
        days.map { it.getDisplayName(TextStyle.NARROW, locale) }
    }
}

/** Without it, two names that fit to the dp read as one word. */
private const val WEEKDAY_GAP_DP = 2f
