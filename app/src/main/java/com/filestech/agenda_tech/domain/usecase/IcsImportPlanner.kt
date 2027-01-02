package com.filestech.agenda_tech.domain.usecase

import com.filestech.agenda_tech.domain.ics.ICS_SOURCE_PREFIX
import com.filestech.agenda_tech.domain.ics.IcsCodec
import com.filestech.agenda_tech.domain.ics.IcsEvent
import com.filestech.agenda_tech.domain.ics.toEvent
import com.filestech.agenda_tech.domain.ics.updatedFrom
import com.filestech.agenda_tech.domain.model.Event
import com.filestech.agenda_tech.domain.model.ImportBatch
import com.filestech.agenda_tech.domain.recurrence.occurrenceStartNamed
import com.filestech.agenda_tech.domain.share.EventShare
import com.filestech.agenda_tech.domain.share.ShareSource
import java.time.ZoneId

/**
 * Decides, for each event of an `.ics` file, which row of the agenda it updates — none for a new one — and
 * ties the changed occurrences of a series to that series. Pure: it reads nothing and writes nothing.
 *
 * ## Why an identifier is not enough
 *
 * In RFC 5545 a series and each of its changed occurrences share ONE `UID`; `RECURRENCE-ID` tells them
 * apart. So several rows, and several events of a file, answer to the same name. Up to 1.6.0 they were paired
 * in order: the first event of a UID took the first row. A mail saying "the meeting of the 11th moves" holds
 * that occurrence alone, and it took the row of the series: the whole series became one event (2027-01-02).
 *
 * Now an occurrence is never paired with a series. It is stored as the app stores one moved by hand — a row
 * that names its series and the date it replaces ([Event.recurrenceParentId]) — which is also what lets the
 * next file find it again.
 *
 * ## One row, one event
 *
 * A row is claimed once per import (audit AG-14): two events of a UID written over the same row would lose
 * the first, and a second import has to find each one's own, or the agenda grows at every pass.
 */
internal class IcsImportPlanner(
    private val files: List<IcsEvent>,
    rows: List<Event>,
    private val targetCalendarId: Long,
    /** The phone's zone, in which the decoder counted the dates of the file's all-day events. */
    private val fileZone: ZoneId,
) {
    /** [items] are what the user is shown; [batch] is the same events, with what ties them together. */
    data class Plan(val items: List<ImportEventsUseCase.Item>, val batch: ImportBatch)

    private val rowsByUid: Map<String, List<Event>> = HashMap<String, MutableList<Event>>().apply {
        rows.sortedBy { it.id }.forEach { row -> uidsRecognised(row).forEach { getOrPut(it) { mutableListOf() } += row } }
    }

    private val rowsById: Map<Long, Event> = rows.associateBy { it.id }

    /** The occurrences changed in this app included: those have no identifier a file could name. */
    private val changedOccurrences: Map<Pair<Long?, Long?>, Event> =
        rows.filter { it.isOverride }.associateBy { it.recurrenceParentId to it.originalStartUtcMillis }

    private val claimed = HashSet<Long>()
    private val rowOf = arrayOfNulls<Event>(files.size)

    /** Each UID's series in the file: the first, as the decoder takes it. */
    private val seriesInFile: Map<String?, Int> =
        files.indices.filter { files[it].repeats && !files[it].isOccurrence }.reversed().associateBy { files[it].uid }

    fun plan(): Plan {
        pair()
        val items = ArrayList<ImportEventsUseCase.Item>()
        val placeOf = HashMap<Int, Int>()
        val seriesPlace = LinkedHashMap<Int, Int>()
        val excluded = LinkedHashMap<Long, MutableList<Long>>()

        files.forEachIndexed { index, file ->
            val row = rowOf[index]
            // Still claimed, so no other event of that UID takes it — but left as it is.
            if (row != null && keepsStoredSeries(row, file.firstDateOnly)) return@forEachIndexed
            val series = if (file.isOccurrence) seriesOf(file) else null
            val written = row?.updatedFrom(file, placesWritten = listOf(row.location, EventShare.place(row)))
                ?: file.toEvent(series?.row?.calendarId ?: targetCalendarId).copy(colorOverride = series?.row?.colorOverride)
            placeOf[index] = items.size
            items += ImportEventsUseCase.Item(
                event = if (series == null) {
                    written
                } else {
                    // A series the file holds is written in the file's zone; one it does not keeps its own.
                    written.copy(
                        recurrenceParentId = series.row?.id,
                        originalStartUtcMillis = file.replacedIn(series.row.takeIf { series.indexInFile == null }),
                    )
                },
                before = row?.let { ShareSource(it, it.startUtcMillis, it.endUtcMillis) }
                    ?: series?.row?.let { it.occurrenceAt(file.replacedIn(it)!!) },
            )
            when {
                series == null -> Unit
                // The file's own rule leaves the date out already; a series it does not hold has to be told.
                series.indexInFile == null ->
                    excluded.getOrPut(series.row!!.id) { mutableListOf() } += file.replacedIn(series.row)!!
                series.row == null -> seriesPlace[items.lastIndex] = series.indexInFile
            }
        }
        return Plan(
            items = items,
            batch = ImportBatch(
                events = items.map { it.event },
                newSeriesOf = seriesPlace.mapValues { (_, inFile) -> placeOf.getValue(inFile) },
                excludedDates = excluded,
            ),
        )
    }

    /** From the surest link to the weakest; each pass only looks at what the ones before left alone. */
    private fun pair() {
        claim({ it.repeats && !it.isOccurrence }) { _, row -> row.isRecurring }
        claim({ it.isOccurrence }) { file, row ->
            row.originalStartUtcMillis == file.replacedIn(row.recurrenceParentId?.let(rowsById::get))
        }
        files.forEachIndexed { index, file ->
            if (rowOf[index] == null && file.isOccurrence) {
                rowsOf(file).filter { it.isRecurring }
                    .firstNotNullOfOrNull { changedOccurrences[it.id to file.replacedIn(it)] }
                    ?.takeIf { claimed.add(it.id) }
                    ?.let { rowOf[index] = it }
            }
        }
        claim({ true }) { file, row ->
            !row.isRecurring && row.startUtcMillis == file.startUtcMillis && (!file.isOccurrence || !row.isOverride)
        }
        claim({ !it.isOccurrence }) { _, row -> !row.isRecurring && !row.isOverride }
        // The organiser turned the series into one event: it is the series' place it takes, not that of one of
        // its changed dates, or both would be shown. The user sees it before agreeing.
        claim({ !it.isOccurrence && !it.repeats }) { _, row -> row.isRecurring }
        claim({ !it.isOccurrence && !it.repeats }) { _, _ -> true }
        // Occurrences imported up to 1.6.0 do not name their date: taken in order, but only from a file that
        // holds the whole series. Alone, an occurrence cannot tell which of them it is.
        claim({ it.isOccurrence && it.uid in seriesInFile }) { _, row -> !row.isRecurring && !row.isOverride }
    }

    private fun claim(whose: (IcsEvent) -> Boolean, fits: (IcsEvent, Event) -> Boolean) {
        files.forEachIndexed { index, file ->
            if (rowOf[index] == null && whose(file)) {
                rowOf[index] = rowsOf(file).firstOrNull { it.id !in claimed && fits(file, it) }?.also { claimed += it.id }
            }
        }
    }

    private fun rowsOf(file: IcsEvent): List<Event> = file.uid?.let(rowsByUid::get).orEmpty()

    /** A series an occurrence belongs to: its [row] if the agenda holds it, its [indexInFile] if the file writes it. */
    private class Series(val row: Event?, val indexInFile: Int?)

    private fun seriesOf(file: IcsEvent): Series? {
        val index = seriesInFile[file.uid]
        if (index != null && files[index].recurrence != null) return Series(rowOf[index], index)
        // Not in the file, or there by a rule that cannot be reproduced: the one the agenda keeps, unless
        // another event of the file has just replaced it.
        return rowsOf(file)
            .firstOrNull { it.isRecurring && (it.id !in claimed || (index != null && rowOf[index]?.id == it.id)) }
            ?.let { Series(it, indexInFile = null) }
    }

    /** The date of this series at [startUtcMillis] as the agenda shows it now; null if it is already left out. */
    private fun Event.occurrenceAt(startUtcMillis: Long): ShareSource? =
        if (!isRecurring || startUtcMillis in recurrence!!.exDatesUtcMillis) {
            null
        } else {
            ShareSource(this, startUtcMillis, startUtcMillis + (endUtcMillis - this.startUtcMillis))
        }

    /** The date this occurrence stands for, as [series] of the agenda names its own; as the file does without one. */
    private fun IcsEvent.replacedIn(series: Event?): Long? =
        replacesUtcMillis?.let { series?.occurrenceStartNamed(it, fileZone) ?: it }

    private val IcsEvent.repeats: Boolean get() = recurrence != null || firstDateOnly
    private val IcsEvent.isOccurrence: Boolean get() = replacesUtcMillis != null

    /**
     * The UIDs a file can name [row] by: its iCalendar UID, and that UID as the export writes it
     * ([IcsCodec.uidAsWritten] gives a domain to one that has none).
     *
     * None for an event with no identity yet — no file has carried it — and none for a copy of a device
     * event: its uid is the provider's `_SYNC_ID` (or `rowid:<n>`), which no standard makes unique across
     * phones — an Exchange id reads `2:5` — so another phone's file could name an unrelated event by it.
     * Such a copy still comes back as a copy, as it did up to 1.3.0.
     */
    private fun uidsRecognised(row: Event): Set<String> {
        val uid = row.sourceUid?.takeIf { it.startsWith(ICS_SOURCE_PREFIX) } ?: return emptySet()
        val own = uid.removePrefix(ICS_SOURCE_PREFIX)
        return setOf(own, IcsCodec.uidAsWritten(own))
    }
}
