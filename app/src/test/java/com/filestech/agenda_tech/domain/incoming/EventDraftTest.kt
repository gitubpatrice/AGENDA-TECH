package com.filestech.agenda_tech.domain.incoming

import com.filestech.agenda_tech.core.text.BidiSanitizer
import com.filestech.agenda_tech.domain.model.RecurrenceFreq
import com.filestech.agenda_tech.domain.model.Weekday
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/** What another app sends with "add to calendar", read into the editor's form: any of it may be missing, or hostile. */
class EventDraftTest {

    private val paris = ZoneId.of("Europe/Paris")
    private val today = LocalDate.of(2027, 1, 10)

    private fun read(raw: EventDraft.Raw, zone: ZoneId = paris) = EventDraft.of(raw, zone, today)

    private fun millis(date: LocalDate, hour: Int, zone: ZoneId): Long =
        date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `an empty request opens an empty event, today at nine`() {
        val draft = read(EventDraft.Raw())

        assertThat(draft).isEqualTo(
            EventDraft(
                title = "", description = "", location = "",
                start = today.atTime(9, 0), end = null, allDay = false, recurrence = null, firstDateOnly = false,
            ),
        )
    }

    @Test
    fun `a timed event is read on the phone's clock`() {
        val day = LocalDate.of(2027, 7, 14)
        val draft = read(
            EventDraft.Raw(
                title = "Dentiste", location = "Avignon", description = "Carte vitale",
                beginMillis = millis(day, 14, paris), endMillis = millis(day, 15, paris),
            ),
        )

        assertThat(draft.title).isEqualTo("Dentiste")
        assertThat(draft.location).isEqualTo("Avignon")
        assertThat(draft.description).isEqualTo("Carte vitale")
        assertThat(draft.start).isEqualTo(day.atTime(14, 0))
        assertThat(draft.end).isEqualTo(day.atTime(15, 0))
    }

    @Test
    fun `an end that is not after the start is no end`() {
        val start = millis(today, 14, paris)

        assertThat(read(EventDraft.Raw(beginMillis = start, endMillis = start)).end).isNull()
        assertThat(read(EventDraft.Raw(beginMillis = start, endMillis = start - 1)).end).isNull()
        // Given alone, it is compared with the default start, today at nine.
        assertThat(read(EventDraft.Raw(endMillis = start)).end).isEqualTo(today.atTime(14, 0))
    }

    @Test
    fun `an all-day date is the same day in both spellings, wherever the phone is`() {
        val first = LocalDate.of(2027, 3, 27)
        val last = LocalDate.of(2027, 3, 29) // across the change to summer time in Europe
        listOf(
            "Europe/Paris", "America/New_York", "Pacific/Auckland", "Pacific/Kiritimati", "Pacific/Pago_Pago", "UTC",
        ).map(ZoneId::of).forEach { zone ->
            listOf(ZoneOffset.UTC, zone).forEach { spelling ->
                val draft = read(
                    EventDraft.Raw(
                        allDay = true,
                        beginMillis = first.atStartOfDay(spelling).toInstant().toEpochMilli(),
                        endMillis = last.plusDays(1).atStartOfDay(spelling).toInstant().toEpochMilli(),
                    ),
                    zone,
                )

                assertThat(draft.start.toLocalDate()).isEqualTo(first)
                assertThat(draft.end?.toLocalDate()).isEqualTo(last)
            }
        }
    }

    @Test
    fun `an all-day event given the same day twice lasts that day, and one that ends before has no end`() {
        val day = millis(today, 0, ZoneOffset.UTC)
        val dayMillis = 86_400_000L

        fun endOf(end: Long) = read(EventDraft.Raw(allDay = true, beginMillis = day, endMillis = end)).end?.toLocalDate()
        assertThat(endOf(day)).isEqualTo(today)
        assertThat(endOf(day + dayMillis)).isEqualTo(today)
        assertThat(endOf(day + 2 * dayMillis)).isEqualTo(today.plusDays(1))
        assertThat(endOf(day - dayMillis)).isNull()
    }

    @Test
    fun `a date outside the years the pickers offer is not taken`() {
        listOf(Long.MAX_VALUE, Long.MIN_VALUE + 1, 253_402_300_800_000L, -62_135_596_800_000L).forEach { value ->
            listOf(true, false).forEach { allDay ->
                val draft = read(EventDraft.Raw(beginMillis = value, endMillis = value, allDay = allDay))
                assertThat(draft.start).isEqualTo(today.atTime(9, 0))
                assertThat(draft.end).isNull()
            }
        }
    }

    @Test
    fun `zero is a date, the first of January 1970, and not a missing one`() {
        assertThat(read(EventDraft.Raw(beginMillis = 0), ZoneId.of("UTC")).start)
            .isEqualTo(LocalDateTime.of(1970, 1, 1, 0, 0))
    }

    @Test
    fun `seconds are dropped, the form shows none`() {
        val at = Instant.parse("2027-01-12T10:15:42.500Z").toEpochMilli()
        assertThat(read(EventDraft.Raw(beginMillis = at), ZoneId.of("UTC")).start)
            .isEqualTo(LocalDateTime.of(2027, 1, 12, 10, 15))
    }

    // --- Repetition

    @Test
    fun `a rule this app follows is filled in, with or without its name`() {
        listOf("FREQ=WEEKLY;BYDAY=MO,WE;COUNT=6", "RRULE:FREQ=WEEKLY;BYDAY=MO,WE;COUNT=6").forEach { text ->
            val draft = read(EventDraft.Raw(rrule = text))
            assertThat(draft.recurrence?.freq).isEqualTo(RecurrenceFreq.WEEKLY)
            assertThat(draft.recurrence?.byWeekdays).containsExactly(Weekday.MONDAY, Weekday.WEDNESDAY)
            assertThat(draft.recurrence?.count).isEqualTo(6)
            assertThat(draft.firstDateOnly).isFalse()
        }
    }

    @Test
    fun `a rule this app cannot follow is said, never guessed`() {
        listOf("FREQ=HOURLY", "nonsense", "FREQ=DAILY;INTERVAL=0", "FREQ=YEARLY;BYWEEKNO=20", ";;;=").forEach { text ->
            val draft = read(EventDraft.Raw(rrule = text))
            assertThat(draft.recurrence).isNull()
            assertThat(draft.firstDateOnly).isTrue()
        }
    }

    @Test
    fun `a rule of absurd length is refused without being read`() {
        val draft = read(EventDraft.Raw(rrule = "FREQ=DAILY;COUNT=" + "9".repeat(2_000_000)))
        assertThat(draft.recurrence).isNull()
        assertThat(draft.firstDateOnly).isTrue()
    }

    @Test
    fun `no rule, or a blank one, is an event that does not repeat`() {
        listOf(null, "", "   ").forEach {
            val draft = read(EventDraft.Raw(rrule = it))
            assertThat(draft.recurrence).isNull()
            assertThat(draft.firstDateOnly).isFalse()
        }
    }

    // --- Texts

    @Test
    fun `a text cannot rewrite the line it is shown on`() {
        val override = Char(0x202E)
        val draft = read(
            EventDraft.Raw(title = "fac${override}ture", location = "Pa${override}ris", description = "a${override}b"),
        )
        assertThat(draft.title).isEqualTo("facture")
        assertThat(draft.location).isEqualTo("Paris")
        assertThat(draft.description).isEqualTo("ab")
    }

    @Test
    fun `a title and a place stay on one line, a description keeps its own`() {
        val text = "one\n\ntwo" + Char(0) + Char(7)
        val draft = read(EventDraft.Raw(title = text, location = text, description = text))
        assertThat(draft.title).isEqualTo("one two")
        assertThat(draft.location).isEqualTo("one two")
        assertThat(draft.description).isEqualTo("one\n\ntwo")
    }

    @Test
    fun `a text is cut where an imported one is`() {
        val draft = read(EventDraft.Raw(title = "x".repeat(1_000_000)))
        assertThat(draft.title).hasLength(BidiSanitizer.MAX_FIELD_CHARS)
    }
}
