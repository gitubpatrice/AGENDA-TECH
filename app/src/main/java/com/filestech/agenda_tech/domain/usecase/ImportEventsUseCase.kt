package com.filestech.agenda_tech.domain.usecase

import com.filestech.agenda_tech.domain.ImportLimits
import com.filestech.agenda_tech.domain.ics.IcsCodec
import com.filestech.agenda_tech.domain.model.Calendar
import com.filestech.agenda_tech.domain.model.Event
import com.filestech.agenda_tech.domain.model.ImportBatch
import com.filestech.agenda_tech.domain.repository.CalendarRepository
import com.filestech.agenda_tech.domain.repository.EventRepository
import com.filestech.agenda_tech.domain.share.ShareSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Parses an `.ics` document and inserts its events into the default calendar — or, for an event the
 * agenda already holds under that UID, updates it where it is. Returns how many were imported (0 if the
 * file has no valid VEVENT or no calendar exists yet), how many of those were taken as their first
 * date only, and how many were left out because their author cancelled them. Reminders/VALARM are not
 * imported (out of scope for this codec).
 */
// @Singleton, et pas par commodité : un Mutex d'instance ne sérialise rien si Hilt fabrique un
// exemplaire par injection. Le jumeau ImportDeviceEventsUseCase porte la même annotation pour la
// même raison (audit AG-14).
@Singleton
class ImportEventsUseCase @Inject constructor(
    private val eventRepository: EventRepository,
    private val calendarRepository: CalendarRepository,
) {
    /**
     * The file holds more events than [ImportLimits.MAX_EVENTS].
     *
     * A distinct type, not a generic failure: the screen can then say *why* the file was refused, and
     * "too large" is the one import failure the user can actually do something about.
     */
    class TooManyEvents(val found: Int) :
        Exception("ics file holds $found events, over the ${ImportLimits.MAX_EVENTS} ceiling")

    /**
     * [imported] events written. [firstDateOnly]: the file's events that repeat by a rule this app cannot
     * reproduce (`IcsEvent.firstDateOnly`) — written as their first date, or, for one that would have
     * updated a series the agenda holds, not written at all ([keepsStoredSeries]). [cancelled]: the events
     * their author called off (`IcsEvent.cancelled`), left out. Said, never silent.
     */
    data class Result(val imported: Int, val firstDateOnly: Int = 0, val cancelled: Int = 0)

    /**
     * What importing a file would write: [items] — each with the event of the agenda it replaces, if any —
     * and the counts [Result] gives. [calendar] is where the new ones go; null when there is none yet.
     */
    data class Preview(
        val calendar: Calendar?,
        val items: List<Item>,
        val firstDateOnly: Int = 0,
        val cancelled: Int = 0,
        internal val batch: ImportBatch = ImportBatch(emptyList()),
    ) {
        val events: List<Event> get() = items.map { it.event }

        /** The events the agenda does not hold yet. */
        val added: Int get() = items.count { it.before == null }

        /** How many are already in the agenda, in another form: what agreeing would change there. */
        val updated: Int get() = items.count { it.before != null && !it.isUnchanged }
    }

    /**
     * An event as it would be stored. [before]: what the agenda shows in its place today — the same event, or
     * the date of a series it moves. The file chooses which event it names, so the user has to see it.
     */
    data class Item(val event: Event, val before: ShareSource?) {
        val isUnchanged: Boolean get() = before?.event == event

        /**
         * A series that stays one, on other dates: a new rule, a new end, dates left out. Its title and first date
         * may be the same, and nothing else would tell that the ones to come go away.
         */
        val repeatsDifferently: Boolean
            get() {
                val rule = before?.event?.takeIf { it.id == event.id }?.recurrence ?: return false
                val newRule = event.recurrence ?: return false
                return rule.copy(exDatesUtcMillis = rule.exDatesUtcMillis.sorted()) !=
                    newRule.copy(exDatesUtcMillis = newRule.exDatesUtcMillis.sorted())
            }
    }

    /** What the user agreed to is no longer what would be written: the agenda changed since. [current] is. */
    class PlanChanged(val current: Preview) : Exception("the agenda changed since the preview")

    /**
     * Sérialise les imports (audit AG-14).
     *
     * Le jumeau [ImportDeviceEventsUseCase] porte ce mutex depuis l'audit U3, avec sa raison :
     * `sourceUidMap` puis `upsertAll` est une lecture-puis-écriture, et deux passes concurrentes
     * lisent chacune une carte où l'autre n'a rien écrit — donc insèrent chacune leur jeu de lignes.
     * Le même motif vivait ici sans garde, et l'écran d'import ne bloque pas son bouton. Relancer le
     * même fichier deux fois de suite suffisait à dupliquer, alors que l'idempotence est la propriété
     * annoncée en tête de cette classe.
     */
    private val mutex = Mutex()

    /** [agreed]: the [preview] the user said yes to; written only if it still holds ([PlanChanged]). */
    suspend operator fun invoke(icsText: String, defaultZoneId: String, agreed: Preview? = null): Result = mutex.withLock {
        val plan = preview(icsText, defaultZoneId)
        if (agreed != null && agreed != plan) throw PlanChanged(plan)
        eventRepository.importAll(plan.batch) // PERF-1 — single atomic batch, not N transactions
        Result(imported = plan.items.size, firstDateOnly = plan.firstDateOnly, cancelled = plan.cancelled)
    }

    /**
     * What [invoke] would write, without writing it. [invoke] writes this very answer: what the user is
     * shown before agreeing and what is then stored cannot be two readings of the same file.
     */
    suspend fun preview(icsText: String, defaultZoneId: String): Preview {
        val calendars = calendarRepository.observeAll().first()
        val target = calendars.firstOrNull { it.isDefault } ?: calendars.firstOrNull() ?: return Preview(null, emptyList())

        val zone = runCatching { ZoneId.of(defaultZoneId) }.getOrDefault(ZoneId.systemDefault())
        val decoded = IcsCodec.decode(icsText, zone)
        // Audit S12 — refused WHOLE, before a single row is written. The byte ceiling upstream bounds
        // what is read into memory; it says nothing about how many rows reach the database, and 5 MiB
        // of minimal VEVENT blocks is some 87 000 of them. Importing part of the file would look
        // exactly like importing all of it.
        if (decoded.size > ImportLimits.MAX_EVENTS) throw TooManyEvents(decoded.size)
        // Left out, and one the agenda already holds stays as it is: an import adds and updates, it never
        // deletes. Importing them as any other event put a meeting that is off back in the agenda.
        val parsed = decoded.filterNot { it.cancelled }

        // FIAB-1 — idempotent re-import: an event whose VEVENT UID the agenda already holds updates that row
        // instead of adding a duplicate (events without a UID still insert). Which row: [IcsImportPlanner].
        //
        // 2026-10-22 — "already holds" was "already imported into the default calendar", and the agenda's
        // OWN export did not come back through it: an event created here left under a UID nothing
        // answered to, a re-import added a copy, and each round trip one more. The index now holds every
        // calendar and every spelling the export writes; the update keeps the row's
        // calendar and what the file does not carry ([updatedFrom]).
        val plan = IcsImportPlanner(parsed, eventRepository.getAll(), target.id, zone).plan()
        return Preview(
            calendar = target,
            items = plan.items,
            // Every VEVENT taken as its first date is counted, the ones that left a stored series as it was included.
            firstDateOnly = parsed.count { it.firstDateOnly },
            cancelled = decoded.size - parsed.size,
            batch = plan.batch,
        )
    }
}
