package com.filestech.agenda_tech.domain.repository

import com.filestech.agenda_tech.domain.model.AgendaStats
import com.filestech.agenda_tech.domain.model.Event
import com.filestech.agenda_tech.domain.model.ImportBatch
import kotlinx.coroutines.flow.Flow

/**
 * Persistence contract for [Event]s.
 *
 * Occurrence expansion (time zone / DST, `EXDATE`, per-occurrence overrides) is not done here — it
 * is the job of the `RecurrenceExpander` layered on top of [observeForExpansion].
 */
interface EventRepository {

    /**
     * Streams the events that are candidates for occurrence expansion over the window — non-recurring
     * events that overlap it, plus recurring events whose series could intersect it (base before the
     * window end, rule not yet ended). Feed the result to
     * [com.filestech.agenda_tech.domain.recurrence.RecurrenceExpander] to get concrete occurrences;
     * [com.filestech.agenda_tech.domain.usecase.ObserveOccurrencesInRangeUseCase] does exactly that.
     */
    fun observeForExpansion(windowStartUtcMillis: Long, windowEndUtcMillis: Long): Flow<List<Event>>

    /** Streams the events belonging to a given calendar. */
    fun observeByCalendar(calendarId: Long): Flow<List<Event>>

    suspend fun getById(id: Long): Event?

    /** All events — used to export the whole agenda to `.ics`. */
    suspend fun getAll(): List<Event>

    /**
     * Streams every event, regardless of calendar visibility. Backs search, which deliberately spans
     * hidden calendars: answering "no results" for an event the user typed the exact title of would
     * read as "it does not exist" — in an agenda, that is how a double-booking happens.
     */
    fun observeAll(): Flow<List<Event>>

    /** Streams what the agenda holds and when it last changed — drives the backup/restore prompts. */
    fun observeStats(): Flow<AgendaStats>

    /** Streams every per-occurrence override (used to expand recurring series correctly). */
    fun observeOverrides(): Flow<List<Event>>

    /** Deletes the overrides of a recurring master (when the whole series is deleted). */
    suspend fun deleteOverridesForParent(parentId: Long)

    /** Atomically deletes a recurring master and all its overrides. */
    suspend fun deleteSeriesAtomic(parentId: Long)

    /**
     * Removes one occurrence of the series [masterId], in one transaction: deletes the override [deleteId]
     * if there is one, and adds [occurrenceStartUtcMillis] to the exclusions of the master AS IT IS NOW —
     * read inside the transaction, never from a copy taken before it (external review, 2026-10-13: an undo
     * landing between a read and a write was written over with the old exclusions).
     *
     * Returns whether this call added the exclusion: false when it was already there, or the series is
     * gone or no longer recurring — then there is nothing of this deletion's to lift on undo.
     */
    suspend fun excludeOccurrence(masterId: Long, occurrenceStartUtcMillis: Long, deleteId: Long?): Boolean

    /**
     * Atomically saves a per-occurrence [override] and excludes [originalStartUtcMillis] — the instant
     * it replaces — from the rule of its master ([masterId]). Returns the override's id.
     *
     * One operation, because it is one fact: this occurrence moved. Split in two writes, an
     * interruption between them leaves the master still producing an occurrence that has already been
     * replaced — and the master's EXDATEs are exported verbatim to `.ics` and read by the reminder
     * scheduler, so a stale list is not a detail.
     */
    suspend fun upsertOverrideAtomic(override: Event, masterId: Long, originalStartUtcMillis: Long): Long

    /**
     * Inserts or updates; returns the event's id (freshly generated on insert).
     *
     * An update given no [Event.sourceUid] keeps the one the row holds: the editor writes back the uid it
     * loaded, and a share made since may have given the event one ([withIcsIdentities]).
     */
    suspend fun upsert(event: Event): Long

    /** Atomically inserts/updates a batch of events (import). All or nothing — no half-populated import. */
    suspend fun upsertAll(events: List<Event>)

    /**
     * [upsertAll] for an `.ics` file, whose events may belong together: a changed occurrence is written naming
     * its series, and the series leaves that date out. An occurrence new to a series the agenda already held
     * takes its reminders — they are the user's, and a meeting moved by a mail has to ring like the others.
     */
    suspend fun importAll(batch: ImportBatch)

    /**
     * Gives each of [events] that has no [Event.sourceUid] one of its own
     * ([com.filestech.agenda_tech.domain.ics.newIcsSourceUid]), stores it, and returns [events] as the
     * agenda now holds them, in the same order.
     *
     * Called by whatever writes events into a file — the `.ics` export and "Share as .ics" — just before
     * it does: the UID a file carries must be one the agenda remembers, or the file comes back as a copy.
     * An identity is given once and never replaced. It counts as a change (`updated_at`): a backup taken
     * before it does not know the UIDs the files outside now carry.
     */
    suspend fun withIcsIdentities(events: List<Event>): List<Event>

    /**
     * (source_uid → ids existants, par id croissant) des événements importés d'un calendrier.
     *
     * Une LISTE, et non un id unique (relecture externe du 2026-09-11). `source_uid` n'est pas
     * unique et ne peut pas l'être : en RFC 5545, un maître récurrent et chacune de ses
     * occurrences modifiées partagent leur `UID`. L'ancienne signature `Map<String, Long>`
     * venait d'un `associate {}` où la DERNIÈRE ligne gagnait — les autres devenaient
     * invisibles au ré-import, et rien ne pouvait donc les mettre à jour.
     *
     * L'ordre est ce qui rend le ré-import idempotent : le n-ième VEVENT d'un UID retrouve
     * toujours la n-ième ligne.
     */
    suspend fun sourceUidGroups(calendarId: Long): Map<String, List<Long>>

    /**
     * The source uids the device import must not bring back into [calendarId]: events it had imported there
     * and the user has since deleted, or moved to another calendar. Recorded by [delete],
     * [deleteSeriesAtomic] and [upsert]; lifted by undoing the deletion or moving the event back.
     */
    suspend fun removedImportUids(calendarId: Long): Set<String>

    suspend fun delete(id: Long)
}
