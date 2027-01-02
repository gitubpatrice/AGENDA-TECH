package com.filestech.agenda_tech.ui.screens.editor

import com.filestech.agenda_tech.domain.incoming.EventDraft
import com.filestech.agenda_tech.domain.model.RecurrenceRule
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/**
 * The form with [rule] in its recurrence controls — the one way a rule gets there, from a stored event or
 * from another app's request. [EventEditorUiState.startDateTime] must be the series' own already: an
 * endless rule proposes an end date a month after it. [zone] is the one the occurrences are counted in.
 */
internal fun EventEditorUiState.withRule(rule: RecurrenceRule?, zone: ZoneId): EventEditorUiState = copy(
    recurrenceFreq = rule?.freq,
    recurrenceInterval = rule?.interval ?: 1,
    recurrenceByWeekdays = rule?.byWeekdays ?: emptySet(),
    // The kind of choice only: its weekday and rank are worked out again from the start, which the rule
    // passes through — an imported fifth Tuesday shows as "the fifth Tuesday".
    recurrenceMonthlyMode = rule?.monthly?.let(MonthlyMode::of) ?: MonthlyMode.DAY_OF_MONTH,
    recurrenceEnd = when {
        rule?.count != null -> RecurrenceEnd.AFTER_COUNT
        rule?.untilUtcMillis != null -> RecurrenceEnd.ON_DATE
        else -> RecurrenceEnd.NEVER
    },
    recurrenceCount = rule?.count ?: recurrenceCount,
    recurrenceUntilDate = rule?.untilUtcMillis
        ?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
        ?: startDateTime.toLocalDate().plusMonths(1),
)

/**
 * A new event's form, already given the user's defaults, filled with what another app asks to add. What
 * the app did not say keeps its default: the reminder, the colour, the calendar, and [defaultDuration]
 * when it gave no usable end.
 */
internal fun EventEditorUiState.withDraft(
    draft: EventDraft,
    defaultDuration: Duration,
    zone: ZoneId,
): EventEditorUiState {
    val lastDay = draft.end ?: draft.start
    val end = when {
        !draft.allDay -> draft.end ?: draft.start.plus(defaultDuration)
        // Hours hidden while the event is all-day: they only show if the user unticks it, and then an event
        // of no length would. Never at the price of the day, which is what an all-day event is.
        else -> lastDay.plus(defaultDuration).takeIf { it.toLocalDate() == lastDay.toLocalDate() } ?: lastDay
    }
    return copy(
        title = draft.title,
        description = draft.description,
        location = draft.location,
        allDay = draft.allDay,
        startDateTime = draft.start,
        endDateTime = end,
        repetitionLeftOut = draft.firstDateOnly,
    ).withRule(draft.recurrence, zone)
}
