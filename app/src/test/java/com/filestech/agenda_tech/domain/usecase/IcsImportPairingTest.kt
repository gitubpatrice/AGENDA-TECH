package com.filestech.agenda_tech.domain.usecase

import com.filestech.agenda_tech.domain.ics.IcsCodec
import com.filestech.agenda_tech.domain.ics.toIcsEvents
import com.filestech.agenda_tech.domain.model.Calendar
import com.filestech.agenda_tech.domain.model.CalendarColor
import com.filestech.agenda_tech.domain.model.Event
import com.filestech.agenda_tech.domain.recurrence.RecurrenceExpander
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.time.Instant

private const val ZONE = "Europe/Paris"

/**
 * Which row of the agenda an event of a file takes the place of ([IcsImportPlanner]). A series and its changed
 * occurrences share one identifier: an occurrence alone in a file used to overwrite the whole series.
 */
class IcsImportPairingTest {

    private val calendars = FakeCalendarRepository().apply {
        stored += Calendar(id = 1, name = "Perso", isDefault = true)
        stored += Calendar(id = 2, name = "Travail")
    }
    private val events = FakeEventRepository()
    private val importFile = ImportEventsUseCase(events, calendars)

    private fun at(instant: String): Long = Instant.parse(instant).toEpochMilli()

    private fun file(vararg parts: String) = (listOf("BEGIN:VCALENDAR") + parts + "END:VCALENDAR").joinToString("\n")

    private fun vevent(vararg lines: String) = (listOf("BEGIN:VEVENT") + lines + "END:VEVENT").joinToString("\n")

    private fun series(title: String = "Cours", rule: String = "FREQ=WEEKLY;COUNT=5", start: String = "20270104T09") = vevent(
        "UID:s", "SUMMARY:$title", "DTSTART:${start}0000Z", "DTEND:${start}3000Z", "RRULE:$rule",
    )

    /** The occurrence of [day], at 9:00, moved to [to]. */
    private fun moved(day: String, to: String, title: String = "Cours, moved", vararg extra: String) = vevent(
        "UID:s", "RECURRENCE-ID:${day}T090000Z", "SUMMARY:$title", "DTSTART:${to}0000Z", "DTEND:${to}3000Z", *extra,
    )

    private suspend fun import(vararg parts: String) = importFile(file(*parts), ZONE)

    private val master: Event get() = events.rows.values.single { it.isRecurring }
    private val occurrences: List<Event> get() = events.rows.values.filter { it.isOverride }

    /** What the agenda draws in January and February: the series expanded, its changed occurrences in place. */
    private fun shown(): List<String> {
        val from = at("2027-01-01T00:00:00Z")
        val to = at("2027-03-01T00:00:00Z")
        val rows = events.rows.values.toList()
        val replaced = rows.filter { it.isOverride }.groupBy({ it.recurrenceParentId }, { it.originalStartUtcMillis!! })
        return rows.flatMap { row ->
            RecurrenceExpander().expand(row, from, to)
                .filterNot { row.isRecurring && it.startUtcMillis in replaced[row.id].orEmpty() }
                .map { "${Instant.ofEpochMilli(it.startUtcMillis).toString().substring(5, 13)} ${row.title}" }
        }.sorted()
    }

    @Test
    fun `an occurrence that comes alone joins its series`() = runTest {
        import(series())
        val before = master

        val result = import(moved("20270111", "20270112T14"))

        assertThat(result.imported).isEqualTo(1)
        assertThat(shown()).containsExactly(
            "01-04T09 Cours", "01-12T14 Cours, moved", "01-18T09 Cours", "01-25T09 Cours", "02-01T09 Cours",
        ).inOrder()
        assertThat(master.copy(recurrence = before.recurrence)).isEqualTo(before)
        assertThat(occurrences.single().recurrenceParentId).isEqualTo(before.id)
        assertThat(occurrences.single().originalStartUtcMillis).isEqualTo(at("2027-01-11T09:00:00Z"))
    }

    @Test
    fun `the date it replaces is what the user is shown`() = runTest {
        import(series())

        val item = importFile.preview(file(moved("20270111", "20270112T14")), ZONE).items.single()

        assertThat(item.before?.event).isEqualTo(master)
        assertThat(item.before?.startUtcMillis).isEqualTo(at("2027-01-11T09:00:00Z"))
        assertThat(item.before?.endUtcMillis).isEqualTo(at("2027-01-11T09:30:00Z"))
        assertThat(item.isUnchanged).isFalse()
    }

    @Test
    fun `an occurrence moved twice, then another one, each keep their own row`() = runTest {
        import(series())
        import(moved("20270111", "20270112T14"))
        import(moved("20270111", "20270113T10", title = "Again"))
        import(moved("20270118", "20270119T10", title = "Other"))

        assertThat(shown()).containsExactly(
            "01-04T09 Cours", "01-13T10 Again", "01-19T10 Other", "01-25T09 Cours", "02-01T09 Cours",
        ).inOrder()
    }

    @Test
    fun `an occurrence moved in the app is the one the file changes`() = runTest {
        import(series())
        events.upsertOverrideAtomic(
            override = master.copy(
                id = 0, title = "By hand", startUtcMillis = at("2027-01-12T08:00:00Z"), endUtcMillis = at("2027-01-12T09:00:00Z"),
                recurrence = null, sourceUid = null, recurrenceParentId = master.id,
                originalStartUtcMillis = at("2027-01-11T09:00:00Z"),
            ),
            masterId = master.id,
            originalStartUtcMillis = at("2027-01-11T09:00:00Z"),
        )

        val item = importFile.preview(file(moved("20270111", "20270112T14")), ZONE).items.single()
        import(moved("20270111", "20270112T14"))

        assertThat(item.before?.event?.title).isEqualTo("By hand")
        assertThat(occurrences.single().title).isEqualTo("Cours, moved")
        assertThat(shown()).hasSize(5)
    }

    @Test
    fun `an occurrence goes where its series is, in its colour`() = runTest {
        import(series())
        events.rows[master.id] = master.copy(calendarId = 2, colorOverride = CalendarColor.entries.last())

        import(moved("20270111", "20270112T14"))

        assertThat(occurrences.single().calendarId).isEqualTo(2)
        assertThat(occurrences.single().colorOverride).isEqualTo(CalendarColor.entries.last())
    }

    @Test
    fun `a series and its occurrence of one file are tied together, in any order`() = runTest {
        listOf(
            arrayOf(series(), moved("20270111", "20270112T14")),
            arrayOf(moved("20270111", "20270112T14"), series()),
        ).forEach { parts ->
            events.rows.clear()
            import(*parts)

            assertThat(occurrences.single().recurrenceParentId).isEqualTo(master.id)
            assertThat(shown()).hasSize(5)
        }
    }

    @Test
    fun `the same file again is shown unchanged and changes nothing`() = runTest {
        listOf(
            file(series(), moved("20270111", "20270112T14"), moved("20270118", "20270119T10")),
            file(moved("20270111", "20270112T14"), series()),
        ).forEach { text ->
            events.rows.clear()
            importFile(text, ZONE)
            val before = events.rows.toMap()

            val preview = importFile.preview(text, ZONE)
            importFile(text, ZONE)

            assertThat(preview.added).isEqualTo(0)
            assertThat(preview.updated).isEqualTo(0)
            assertThat(events.rows).isEqualTo(before)
        }
    }

    @Test
    fun `an occurrence that came alone is unchanged the second time`() = runTest {
        import(series())
        import(moved("20270111", "20270112T14"))
        val before = events.rows.toMap()

        val preview = importFile.preview(file(moved("20270111", "20270112T14")), ZONE)
        import(moved("20270111", "20270112T14"))

        assertThat(preview.items.single().isUnchanged).isTrue()
        assertThat(events.rows).isEqualTo(before)
    }

    @Test
    fun `an occurrence changed, then no longer in the file, does not shift the others`() = runTest {
        import(series(), moved("20270111", "20270112T14", title = "A"), moved("20270118", "20270119T14", title = "B"))

        import(series(), moved("20270118", "20270120T14", title = "B, later"))

        assertThat(occurrences.associate { it.originalStartUtcMillis to it.title }).containsExactly(
            at("2027-01-11T09:00:00Z"), "A",
            at("2027-01-18T09:00:00Z"), "B, later",
        )
    }

    /** Up to 1.6.0 an occurrence was stored with its series' UID and no link: the file finds it again. */
    @Test
    fun `occurrences imported by an older version are taken up, not doubled`() = runTest {
        import(series())
        events.upsert(
            Event(
                calendarId = 1, title = "Cours, moved", startUtcMillis = at("2027-01-12T14:00:00Z"),
                endUtcMillis = at("2027-01-12T14:30:00Z"), timeZoneId = master.timeZoneId, sourceUid = master.sourceUid,
            ),
        )

        import(series(), moved("20270111", "20270112T15"))

        assertThat(events.rows).hasSize(2)
        assertThat(occurrences.single().startUtcMillis).isEqualTo(at("2027-01-12T15:00:00Z"))
        assertThat(shown()).hasSize(5)
    }

    @Test
    fun `alone, an occurrence does not guess which older row it is`() = runTest {
        import(series())
        events.upsert(
            Event(
                calendarId = 1, title = "Another date", startUtcMillis = at("2027-01-19T14:00:00Z"),
                endUtcMillis = at("2027-01-19T14:30:00Z"), timeZoneId = master.timeZoneId, sourceUid = master.sourceUid,
            ),
        )

        import(moved("20270111", "20270112T14"))

        assertThat(events.rows.values.map { it.title }).containsExactly("Cours", "Another date", "Cours, moved")
    }

    @Test
    fun `a cancelled occurrence alone is counted and leaves the series as it is`() = runTest {
        import(series())
        val before = events.rows.toMap()

        val result = import(moved("20270111", "20270111T09", extra = arrayOf("STATUS:CANCELLED")))

        assertThat(result).isEqualTo(ImportEventsUseCase.Result(imported = 0, cancelled = 1))
        assertThat(events.rows).isEqualTo(before)
    }

    @Test
    fun `a series its organiser made one event is replaced, and shown first`() = runTest {
        import(series())
        val before = master
        val single = vevent("UID:s", "SUMMARY:Once", "DTSTART:20270104T090000Z", "DTEND:20270104T093000Z")

        val item = importFile.preview(file(single), ZONE).items.single()
        import(single)

        assertThat(item.before?.event).isEqualTo(before)
        assertThat(events.rows.values.single().title).isEqualTo("Once")
        assertThat(events.rows.keys).containsExactly(before.id)
    }

    @Test
    fun `a series made one event is replaced itself, not the date of it that had moved`() = runTest {
        import(series(), moved("20270111", "20270112T14"))
        val before = master
        val single = vevent("UID:s", "SUMMARY:Once", "DTSTART:20270104T090000Z", "DTEND:20270104T093000Z")

        import(single)

        assertThat(events.rows.getValue(before.id).title).isEqualTo("Once")
        assertThat(shown()).containsExactly("01-04T09 Once", "01-12T14 Cours, moved").inOrder()
    }

    @Test
    fun `an all-day occurrence finds the day of its series`() = runTest {
        import(vevent("UID:s", "SUMMARY:Garde", "DTSTART;VALUE=DATE:20270104", "RRULE:FREQ=DAILY;COUNT=3"))

        import(vevent("UID:s", "RECURRENCE-ID;VALUE=DATE:20270105", "SUMMARY:Garde, moved", "DTSTART;VALUE=DATE:20270110"))

        // Midnights in Paris.
        assertThat(shown()).containsExactly("01-03T23 Garde", "01-05T23 Garde", "01-09T23 Garde, moved").inOrder()
    }

    /** The mail comes once the phone has left the zone the series was made in: a date is a date. */
    @Test
    fun `an all-day occurrence finds its series from another zone`() = runTest {
        val montreal = "America/Montreal"
        import(vevent("UID:s", "SUMMARY:Garde", "DTSTART;VALUE=DATE:20270104", "RRULE:FREQ=DAILY;COUNT=3"))
        val mail = file(vevent("UID:s", "RECURRENCE-ID;VALUE=DATE:20270105", "SUMMARY:Garde, moved", "DTSTART;VALUE=DATE:20270110"))

        val item = importFile.preview(mail, montreal).items.single()
        importFile(mail, montreal)

        // Midnight in Paris, where the series is counted: the 5th.
        assertThat(item.before?.startUtcMillis).isEqualTo(at("2027-01-04T23:00:00Z"))
        assertThat(shown()).containsExactly("01-03T23 Garde", "01-05T23 Garde", "01-10T05 Garde, moved").inOrder()
        // The second time it is that occurrence, not one more.
        assertThat(importFile.preview(mail, montreal).items.single().isUnchanged).isTrue()
    }

    @Test
    fun `a whole all-day series read again from another zone keeps one of each`() = runTest {
        val whole = arrayOf(
            vevent("UID:s", "SUMMARY:Garde", "DTSTART;VALUE=DATE:20270104", "RRULE:FREQ=DAILY;COUNT=3"),
            vevent("UID:s", "RECURRENCE-ID;VALUE=DATE:20270105", "SUMMARY:Garde, moved", "DTSTART;VALUE=DATE:20270110"),
        )
        import(*whole)

        importFile(file(*whole), "America/Montreal")

        assertThat(events.rows).hasSize(2)
        assertThat(shown()).containsExactly("01-04T05 Garde", "01-06T05 Garde", "01-10T05 Garde, moved").inOrder()
    }

    @Test
    fun `a series that changes dates says so, and only then`() = runTest {
        import(series(rule = "FREQ=WEEKLY"))
        suspend fun differs(vararg parts: String) = importFile.preview(file(*parts), ZONE).items.first().repeatsDifferently

        assertThat(differs(series(rule = "FREQ=WEEKLY"))).isFalse()
        assertThat(differs(series(title = "Cours de yoga", rule = "FREQ=WEEKLY"))).isFalse()
        assertThat(differs(series(rule = "FREQ=WEEKLY;COUNT=1"))).isTrue()
        assertThat(differs(series(rule = "FREQ=WEEKLY;UNTIL=20270118T090000Z"))).isTrue()
        assertThat(differs(series(rule = "FREQ=MONTHLY"))).isTrue()
        // One date called off, in the file that holds the series: the count of cancelled events leaves it out.
        assertThat(differs(series(rule = "FREQ=WEEKLY"), moved("20270111", "20270111T09", extra = arrayOf("STATUS:CANCELLED")))).isTrue()
        // An occurrence alone is not its series.
        assertThat(differs(moved("20270111", "20270112T14"))).isFalse()
    }

    @Test
    fun `an occurrence exported beside its series comes back as one`() = runTest {
        import(series(), moved("20270111", "20270112T14"))
        val before = events.rows.toMap()
        val exported = IcsCodec.encode(events.getAll().toIcsEvents(), nowUtcMillis = 0)

        assertThat(exported).contains("RECURRENCE-ID")
        val preview = importFile.preview(exported, ZONE)
        importFile(exported, ZONE)
        assertThat(preview.updated).isEqualTo(0)
        assertThat(events.rows).isEqualTo(before)

        // On another phone, where the agenda holds nothing.
        events.rows.clear()
        importFile(exported, ZONE)
        assertThat(occurrences.single().recurrenceParentId).isEqualTo(master.id)
        assertThat(shown()).hasSize(5)
    }

    @Test
    fun `dates given to one series only, however many share its identifier`() = runTest {
        val copies = Array(50) { series(title = "S$it") }

        import(*copies, moved("20270111", "20270112T14"))

        assertThat(events.rows.values.sumOf { it.recurrence?.exDatesUtcMillis.orEmpty().size }).isEqualTo(1)
        assertThat(occurrences).hasSize(1)
    }

    @Test
    fun `a plan that no longer holds is not written`() = runTest {
        val text = file(series(title = "Theirs"))
        val agreed = importFile.preview(text, ZONE)
        import(series(title = "Mine"))
        val before = events.rows.toMap()

        val failure = runCatching { importFile(text, ZONE, agreed) }.exceptionOrNull()

        assertThat(failure).isInstanceOf(ImportEventsUseCase.PlanChanged::class.java)
        assertThat((failure as ImportEventsUseCase.PlanChanged).current.items.single().before?.event?.title).isEqualTo("Mine")
        assertThat(events.rows).isEqualTo(before)

        importFile(text, ZONE, failure.current)
        assertThat(master.title).isEqualTo("Theirs")
    }
}
