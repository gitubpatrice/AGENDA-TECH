package com.filestech.agenda_tech.domain.usecase

import com.filestech.agenda_tech.domain.model.Calendar
import com.filestech.agenda_tech.domain.model.DeviceCalendar
import com.filestech.agenda_tech.domain.model.DeviceEvent
import com.filestech.agenda_tech.domain.model.RecurrenceRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.ZoneId

private const val ZONE = "Europe/Paris"

/**
 * An event its author called off, and the occurrences changed inside a series — through both imports, since
 * each used to put a cancelled meeting back in the agenda as if it still took place.
 */
class CancelledAndMovedImportTest {

    private val calendars = FakeCalendarRepository().apply {
        stored += Calendar(id = 1, name = "Perso", isDefault = true)
    }
    private val events = FakeEventRepository()

    private fun at(instant: String): Long = Instant.parse(instant).toEpochMilli()

    private val titles get() = events.rows.values.map { it.title }
    private val onlyRule: RecurrenceRule get() = events.rows.values.mapNotNull { it.recurrence }.single()

    // --- .ics ------------------------------------------------------------------------------------------

    private val importFile = ImportEventsUseCase(events, calendars)

    private fun vevent(vararg lines: String) = (listOf("BEGIN:VEVENT") + lines + "END:VEVENT").joinToString("\n")

    private fun file(vararg parts: String) = (listOf("BEGIN:VCALENDAR") + parts + "END:VCALENDAR").joinToString("\n")

    private val weekly = vevent(
        "UID:serie", "SUMMARY:Cours", "DTSTART:20270104T090000Z", "DTEND:20270104T100000Z", "RRULE:FREQ=WEEKLY;COUNT=5",
    )
    private val moved = vevent(
        "UID:serie", "RECURRENCE-ID:20270111T090000Z", "SUMMARY:Cours, moved",
        "DTSTART:20270112T140000Z", "DTEND:20270112T150000Z",
    )
    private val dropped = vevent(
        "UID:serie", "RECURRENCE-ID:20270118T090000Z", "STATUS:CANCELLED", "DTSTART:20270118T090000Z",
    )

    @Test
    fun `a cancelled event is left out and counted`() = runTest {
        val result = importFile(
            file(
                vevent("UID:a", "SUMMARY:Off", "STATUS:CANCELLED", "DTSTART:20270104T090000Z"),
                vevent("UID:b", "SUMMARY:On", "STATUS:CONFIRMED", "DTSTART:20270104T090000Z"),
                vevent("UID:c", "SUMMARY:Maybe", "STATUS:TENTATIVE", "DTSTART:20270104T090000Z"),
            ),
            ZONE,
        )

        assertThat(titles).containsExactly("On", "Maybe")
        assertThat(result).isEqualTo(ImportEventsUseCase.Result(imported = 2, cancelled = 1))
    }

    @Test
    fun `a file that calls off holds for its own calendar only`() = runTest {
        val off = file("METHOD:CANCEL", vevent("UID:a", "SUMMARY:Off", "DTSTART:20270104T090000Z"))
        val invitation = file("METHOD:REQUEST", vevent("UID:b", "SUMMARY:On", "DTSTART:20270104T090000Z"))
        val plain = file(vevent("UID:c", "SUMMARY:Plain", "DTSTART:20270104T090000Z"))

        val result = importFile(listOf(off, invitation, off, plain).joinToString("\n"), ZONE)

        assertThat(titles).containsExactly("On", "Plain")
        assertThat(result.cancelled).isEqualTo(2)
    }

    @Test
    fun `the words are read in any case, and a title that says cancelled is only a title`() = runTest {
        importFile(
            file(
                "method:cancel",
                vevent("UID:a", "SUMMARY:Off", "DTSTART:20270104T090000Z"),
            ) + "\n" + file(
                vevent("UID:b", "SUMMARY:Off too", "status:cancelled", "DTSTART:20270104T090000Z"),
                vevent("UID:c", "SUMMARY:METHOD:CANCEL", "DESCRIPTION:STATUS:CANCELLED", "DTSTART:20270104T090000Z"),
            ),
            ZONE,
        )

        assertThat(titles).containsExactly("METHOD:CANCEL")
    }

    @Test
    fun `an event already in the agenda is not deleted by its cancellation`() = runTest {
        importFile(file(vevent("UID:a", "SUMMARY:Meeting", "DTSTART:20270104T090000Z")), ZONE)
        val before = events.rows.toMap()

        importFile(file("METHOD:CANCEL", vevent("UID:a", "SUMMARY:Meeting", "DTSTART:20270104T090000Z")), ZONE)

        assertThat(events.rows).isEqualTo(before)
    }

    @Test
    fun `a moved occurrence leaves its first date, a cancelled one leaves the series`() = runTest {
        val result = importFile(file(weekly, moved, dropped), ZONE)

        assertThat(titles).containsExactly("Cours", "Cours, moved")
        assertThat(onlyRule.exDatesUtcMillis).containsExactly(at("2027-01-11T09:00:00Z"), at("2027-01-18T09:00:00Z"))
        // The cancelled occurrence is a hole in the series, not an event left out.
        assertThat(result).isEqualTo(ImportEventsUseCase.Result(imported = 2))
    }

    @Test
    fun `the order of the events in the file changes nothing`() = runTest {
        importFile(file(dropped, moved, weekly), ZONE)

        assertThat(titles).containsExactly("Cours", "Cours, moved")
        assertThat(onlyRule.exDatesUtcMillis).containsExactly(at("2027-01-11T09:00:00Z"), at("2027-01-18T09:00:00Z"))
    }

    @Test
    fun `importing it again changes nothing`() = runTest {
        importFile(file(weekly, moved, dropped), ZONE)
        val before = events.rows.toMap()

        importFile(file(weekly, moved, dropped), ZONE)

        assertThat(events.rows).isEqualTo(before)
    }

    @Test
    fun `an all-day series leaves out the days its occurrences replace`() = runTest {
        importFile(
            file(
                vevent("UID:s", "SUMMARY:Garde", "DTSTART;VALUE=DATE:20270104", "RRULE:FREQ=DAILY;COUNT=4"),
                vevent("UID:s", "RECURRENCE-ID;VALUE=DATE:20270105", "STATUS:CANCELLED", "DTSTART;VALUE=DATE:20270105"),
            ),
            ZONE,
        )

        // The midnight of that day in Paris, which is how the series counts its own days.
        assertThat(onlyRule.exDatesUtcMillis).containsExactly(at("2027-01-04T23:00:00Z"))
    }

    @Test
    fun `an occurrence without its series is an event, or a cancelled one`() = runTest {
        val result = importFile(file(moved, dropped), ZONE)

        assertThat(titles).containsExactly("Cours, moved")
        assertThat(result.cancelled).isEqualTo(1)
    }

    @Test
    fun `two events of one identifier that are no series are still two events`() = runTest {
        importFile(
            file(
                vevent("UID:x", "SUMMARY:One", "DTSTART:20270104T090000Z"),
                vevent("UID:x", "SUMMARY:Two", "RECURRENCE-ID:20270104T090000Z", "DTSTART:20270105T090000Z"),
            ),
            ZONE,
        )

        assertThat(titles).containsExactly("One", "Two")
    }

    @Test
    fun `a series with more changed dates than a rule may hold is its first date only`() = runTest {
        val start = at("2027-01-04T09:00:00Z")
        val stamps = (1..RecurrenceRule.MAX_EXDATES + 1).map {
            Instant.ofEpochMilli(start + it * 86_400_000L).toString().filter { c -> c.isLetterOrDigit() }
        }
        val changes = stamps.map { vevent("UID:s", "RECURRENCE-ID:$it", "STATUS:CANCELLED", "DTSTART:$it") }

        val result = importFile(
            file(vevent("UID:s", "SUMMARY:S", "DTSTART:20270104T090000Z", "RRULE:FREQ=DAILY"), *changes.toTypedArray()),
            ZONE,
        )

        assertThat(events.rows.values.single().recurrence).isNull()
        assertThat(result.firstDateOnly).isEqualTo(1)
    }

    @Test
    fun `what is shown before importing is what is written`() = runTest {
        val text = file(weekly, moved, dropped, vevent("UID:z", "SUMMARY:Off", "STATUS:CANCELLED", "DTSTART:20270104T090000Z"))

        val preview = importFile.preview(text, ZONE)
        assertThat(events.rows).isEmpty()
        val result = importFile(text, ZONE)

        // Bar what only the writing gives: an id, and the series' own for its occurrence.
        assertThat(events.rows.values.map { it.copy(id = 0, recurrenceParentId = null) })
            .containsExactlyElementsIn(preview.events)
        assertThat(result.imported).isEqualTo(preview.events.size)
        assertThat(result.cancelled).isEqualTo(preview.cancelled)
    }

    // --- The phone's calendars -------------------------------------------------------------------------

    private val devices = FakeDeviceCalendars(listOf(DeviceCalendar(6, "Google", "a@b.c", colorArgb = null)))
    private val importDevice = ImportDeviceEventsUseCase(devices, calendars, events)

    private fun row(id: Long, title: String, start: String, rrule: String? = null, cancelled: Boolean = false) = DeviceEvent(
        uid = "u$id", title = title, description = null, location = null,
        dtStartUtcMillis = at(start), dtEndUtcMillis = at(start) + 3_600_000L, durationRfc = null,
        eventTimeZone = "UTC", allDay = false, rrule = rrule, exDate = null, deviceId = id,
        originalId = null, originalInstanceTime = null, cancelled = cancelled,
    )

    @Test
    fun `a meeting cancelled in the phone's calendar is left out and counted`() = runTest {
        devices.events = listOf(
            row(1, "On", "2027-01-04T09:00:00Z"),
            row(2, "Off", "2027-01-05T09:00:00Z", cancelled = true),
        )

        val result = importDevice(listOf(6), "Imported")

        assertThat(titles).containsExactly("On")
        assertThat(result.events).isEqualTo(1)
        assertThat(result.cancelled).isEqualTo(1)
    }

    @Test
    fun `a day deleted from an all-day series in the phone's calendar leaves it too`() = runTest {
        // The provider names both the series and the day by a midnight UTC; the agenda keeps that of its zone.
        val series = row(1, "Garde", "2027-01-04T00:00:00Z", rrule = "FREQ=DAILY;COUNT=5").copy(allDay = true)
        devices.events = listOf(
            series.copy(exDate = "20270106T000000Z"),
            row(2, "Garde", "2027-01-05T00:00:00Z", cancelled = true)
                .copy(allDay = true, originalId = 1, originalInstanceTime = at("2027-01-05T00:00:00Z")),
        )

        importDevice(listOf(6), "Imported")

        val stored = events.rows.values.single()
        val zone = ZoneId.of(stored.timeZoneId)
        assertThat(onlyRule.exDatesUtcMillis.map { Instant.ofEpochMilli(it).atZone(zone).toLocalDateTime().toString() })
            .containsExactly("2027-01-05T00:00", "2027-01-06T00:00")
    }

    @Test
    fun `an occurrence deleted in the phone's calendar leaves the series and does not come back beside it`() = runTest {
        // Android keeps it as a cancelled copy of the series, title included, pointing at the date it removes.
        devices.events = listOf(
            row(1, "Cours", "2027-01-04T09:00:00Z", rrule = "FREQ=WEEKLY;COUNT=5"),
            row(2, "Cours", "2027-01-11T09:00:00Z", cancelled = true)
                .copy(originalId = 1, originalInstanceTime = at("2027-01-11T09:00:00Z")),
        )

        val result = importDevice(listOf(6), "Imported")

        assertThat(titles).containsExactly("Cours")
        assertThat(onlyRule.exDatesUtcMillis).containsExactly(at("2027-01-11T09:00:00Z"))
        assertThat(result.cancelled).isEqualTo(0)
    }

    @Test
    fun `a meeting cancelled after it was imported stays as the agenda holds it`() = runTest {
        devices.events = listOf(row(1, "Meeting", "2027-01-04T09:00:00Z"))
        importDevice(listOf(6), "Imported")
        val before = events.rows.toMap()

        devices.events = listOf(row(1, "Meeting", "2027-01-04T09:00:00Z", cancelled = true))
        importDevice(listOf(6), "Imported")

        assertThat(events.rows).isEqualTo(before)
    }
}
