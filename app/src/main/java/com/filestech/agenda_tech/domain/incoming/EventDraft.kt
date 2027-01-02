package com.filestech.agenda_tech.domain.incoming

import com.filestech.agenda_tech.core.text.BidiSanitizer
import com.filestech.agenda_tech.domain.ics.IcsCodec
import com.filestech.agenda_tech.domain.ics.RRuleReading
import com.filestech.agenda_tech.domain.model.RecurrenceRule
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

/**
 * An event another app asks to add ("Add to calendar"), ready to fill the editor's form. Nothing is
 * written from it: the user reads the form, changes it, saves it or leaves.
 *
 * Dates are on the phone's clock, and for an [allDay] event [end] is the last day INCLUDED, as the form
 * holds them. [end] is null when the app gave none that makes sense: the user's default duration applies.
 */
data class EventDraft(
    val title: String,
    val description: String,
    val location: String,
    val start: LocalDateTime,
    val end: LocalDateTime?,
    val allDay: Boolean,
    val recurrence: RecurrenceRule?,
    /** The app gave a repetition this one cannot reproduce: the event stands for its first date, and the form says so. */
    val firstDateOnly: Boolean,
) {
    /** What the calling app sent, as it sent it: untrusted, and any of it may be missing. */
    data class Raw(
        val title: String? = null,
        val description: String? = null,
        val location: String? = null,
        val beginMillis: Long? = null,
        val endMillis: Long? = null,
        val allDay: Boolean = false,
        val rrule: String? = null,
    ) {
        /** As plain texts, the one shape a saved state gives back whatever became of this class since. */
        fun toSaved(): ArrayList<String?> = arrayListOf(
            title, description, location, beginMillis?.toString(), endMillis?.toString(), allDay.toString(), rrule,
        )

        companion object {
            fun ofSaved(saved: List<String?>): Raw = Raw(
                title = saved.getOrNull(0),
                description = saved.getOrNull(1),
                location = saved.getOrNull(2),
                beginMillis = saved.getOrNull(3)?.toLongOrNull(),
                endMillis = saved.getOrNull(4)?.toLongOrNull(),
                allDay = saved.getOrNull(5).toBoolean(),
                rrule = saved.getOrNull(6),
            )
        }
    }

    companion object {
        /** A new event with no time of its own starts at 9. */
        const val DEFAULT_HOUR = 9

        /** The years the date pickers offer: a date outside them could be shown and never corrected. */
        private val YEARS = 1900..2100
        private const val MAX_RULE_CHARS = 1_000

        fun of(raw: Raw, zone: ZoneId, today: LocalDate): EventDraft {
            val start = raw.beginMillis?.let { dateTime(it, raw.allDay, zone) } ?: today.atTime(DEFAULT_HOUR, 0)
            val reading = raw.rrule?.trim()?.removePrefix("RRULE:")
                ?.takeIf { it.isNotBlank() }
                ?.let { rule ->
                    // Over the ceiling, no honest rule: said like any other this app cannot reproduce.
                    if (rule.length > MAX_RULE_CHARS) {
                        RRuleReading.FirstDateOnly
                    } else {
                        IcsCodec.readRule(rule, start.toLocalDate(), zone)
                    }
                }
            return EventDraft(
                title = oneLine(raw.title),
                description = clean(raw.description),
                location = oneLine(raw.location),
                start = start,
                end = raw.endMillis?.let { dateTime(it, raw.allDay, zone) }?.let { end ->
                    if (raw.allDay) lastDay(start, end) else end.takeIf { it > start }
                },
                allDay = raw.allDay,
                recurrence = (reading as? RRuleReading.Reproduced)?.rule,
                firstDateOnly = reading == RRuleReading.FirstDateOnly,
            )
        }

        /**
         * [millis] on the phone's clock; null outside [YEARS].
         *
         * An all-day date comes in two spellings. Android's own calendar counts it from midnight UTC, and
         * many apps send midnight on the phone's clock. Read one as the other and the event lands on the
         * day before or after. A value that is exactly a midnight UTC is taken for the first; anything else
         * is read on the phone's clock.
         */
        private fun dateTime(millis: Long, allDay: Boolean, zone: ZoneId): LocalDateTime? {
            val instant = Instant.ofEpochMilli(millis)
            val utc = instant.atZone(ZoneOffset.UTC)
            val local = when {
                !allDay -> instant.atZone(zone).toLocalDateTime().truncatedTo(ChronoUnit.MINUTES)
                utc.toLocalTime() == LocalTime.MIDNIGHT -> utc.toLocalDate().atTime(DEFAULT_HOUR, 0)
                else -> instant.atZone(zone).toLocalDate().atTime(DEFAULT_HOUR, 0)
            }
            return local.takeIf { it.year in YEARS }
        }

        /** All-day ends are exclusive in Android's calendar: the 4th for an event of the 3rd. Some apps give the same day twice. */
        private fun lastDay(start: LocalDateTime, end: LocalDateTime): LocalDateTime? = when {
            end > start -> end.minusDays(1)
            end == start -> end
            else -> null
        }

        /** The guard every imported text goes through, without the control characters a form field cannot show. */
        private fun clean(text: String?): String = BidiSanitizer.stripAndCap(text.orEmpty())
            .filterNot { it.isISOControl() && it != '\n' && it != '\t' }
            .trim()

        private fun oneLine(text: String?): String = clean(text).replace(LINE_BREAKS, " ")

        private val LINE_BREAKS = Regex("""[\n\t]+""")
    }
}
