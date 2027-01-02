package com.filestech.agenda_tech.domain.usecase

import com.filestech.agenda_tech.core.crypto.wipe
import com.filestech.agenda_tech.domain.backup.AutoBackupSecret
import com.filestech.agenda_tech.domain.backup.AutoBackupTarget
import com.filestech.agenda_tech.domain.backup.StoredFile
import com.filestech.agenda_tech.domain.ics.ICS_SOURCE_PREFIX
import com.filestech.agenda_tech.domain.ics.newIcsSourceUid
import com.filestech.agenda_tech.domain.model.AgendaStats
import com.filestech.agenda_tech.domain.model.Calendar
import com.filestech.agenda_tech.domain.model.DeviceCalendar
import com.filestech.agenda_tech.domain.model.DeviceEvent
import com.filestech.agenda_tech.domain.model.Event
import com.filestech.agenda_tech.domain.model.ImportBatch
import com.filestech.agenda_tech.domain.repository.BackupRepository
import com.filestech.agenda_tech.domain.repository.CalendarRepository
import com.filestech.agenda_tech.domain.repository.DeviceCalendarRepository
import com.filestech.agenda_tech.domain.repository.DeviceRead
import com.filestech.agenda_tech.domain.repository.EventRepository
import com.filestech.agenda_tech.domain.model.Reminder
import com.filestech.agenda_tech.domain.repository.ReminderRepository
import com.filestech.agenda_tech.domain.repository.SettingsRepository
import com.filestech.agenda_tech.domain.settings.AppSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * In-memory doubles shared by the import use-case tests. They mimic the real persistence semantics
 * (id generation, insert-or-update, the DAO's exact delete predicate) so a test can't pass against a
 * fake that is kinder than the database.
 */

/** In-memory device calendar source — the point of the domain interface: no Android needed. */
internal class FakeDeviceCalendars(
    private val calendars: List<DeviceCalendar> = emptyList(),
    var events: List<DeviceEvent> = emptyList(),
) : DeviceCalendarRepository {

    /**
     * Fait lever la PROCHAINE liste, puis se desarme.
     *
     * Le vrai fournisseur leve `SecurityException` si la permission est revoquee entre l'octroi et la
     * requete — un scenario que seul un double peut reproduire en test JVM.
     */
    var failNextListCalendars = false

    override suspend fun listCalendars(): List<DeviceCalendar> {
        if (failNextListCalendars) {
            failNextListCalendars = false
            error("device calendar provider refused (test)")
        }
        return calendars
    }

    /**
     * Honours [limit] like the real implementation, and reports the truncation the same way — a fake
     * that ignored the limit would let a test pass on a ceiling that does not hold in production.
     */
    override suspend fun readEvents(deviceCalendarId: Long, limit: Int): DeviceRead =
        DeviceRead(events.take(limit), truncated = events.size > limit)
}

internal class FakeCalendarRepository : CalendarRepository {
    val stored = mutableListOf<Calendar>()
    private var nextId = 1L

    /**
     * Fait lever la PROCHAINE ecriture, puis se desarme.
     *
     * Le chemin d'exception d'un ViewModel ne se teste pas autrement, et c'est celui qui compte le
     * plus : c'est lui qui, sans `catch`, laisse le drapeau anti-double-tap a `true` pour toujours.
     * Se desarme apres un tir pour que le test puisse prouver, dans la foulee, que l'ecran accepte de
     * nouveau une ecriture.
     */
    var failNextUpsert = false
    var failNextDelete = false
    var failNextDeleteImported = false

    override fun observeAll(): Flow<List<Calendar>> = flowOf(stored.toList())
    override fun observeVisible(): Flow<List<Calendar>> = flowOf(stored.filter { it.isVisible })
    override suspend fun getById(id: Long): Calendar? = stored.firstOrNull { it.id == id }
    override suspend fun findBySourceId(sourceId: String): Calendar? = stored.firstOrNull { it.sourceId == sourceId }
    override suspend fun count(): Int = stored.size

    override suspend fun upsert(calendar: Calendar): Long {
        if (failNextUpsert) {
            failNextUpsert = false
            error("upsert refused (test)")
        }
        // Le compteur saute les identifiants DEJA presents, comme le fait AUTOINCREMENT.
        //
        // Sans cette ligne, un calendrier neuf pose sur un depot ou l'on avait seme `id = 1` recevait
        // ce meme 1 et **ecrasait** la ligne semee. Le double etait alors plus destructeur que la
        // base, et un test qui compte les lignes mesurait cet artefact au lieu du produit — c'est
        // ainsi que le test du double-tap a d'abord echoue pour la mauvaise raison.
        val id = if (calendar.id == 0L) {
            nextId = maxOf(nextId, (stored.maxOfOrNull { it.id } ?: 0L) + 1)
            nextId++
        } else {
            calendar.id
        }
        stored.removeAll { it.id == id }
        stored += calendar.copy(id = id)
        return id
    }

    override suspend fun setVisibility(id: Long, visible: Boolean) = Unit
    override suspend fun delete(id: Long) { stored.removeAll { it.id == id } }

    override suspend fun promoteDefaultAndDelete(promoteId: Long?, deleteId: Long) {
        if (failNextDelete) {
            failNextDelete = false
            error("delete refused (test)")
        }
        promoteId?.let { id ->
            val i = stored.indexOfFirst { it.id == id }
            if (i >= 0) stored[i] = stored[i].copy(isDefault = true)
        }
        stored.removeAll { it.id == deleteId }
    }

    // Mirrors the DAO predicate exactly: only rows that carry a source_id, never a hand-made calendar.
    override suspend fun deleteImported() {
        if (failNextDeleteImported) {
            failNextDeleteImported = false
            // `deleteImported()` est un DELETE SQLCipher brut, garde par rien dans toute la chaine :
            // c'est le chemin d'exception que le ViewModel doit tenir.
            error("deleteImported refused (test)")
        }
        stored.removeAll { !it.isDefault && it.sourceId != null }
    }
}

internal class FakeEventRepository : EventRepository {
    /** Rows keyed by id, mimicking the DB's insert-or-update semantics. */
    val rows = mutableMapOf<Long, Event>()
    private var nextId = 100L

    override fun observeForExpansion(windowStartUtcMillis: Long, windowEndUtcMillis: Long): Flow<List<Event>> =
        flowOf(rows.values.toList())

    override fun observeByCalendar(calendarId: Long): Flow<List<Event>> =
        flowOf(rows.values.filter { it.calendarId == calendarId })

    override fun observeOverrides(): Flow<List<Event>> =
        flowOf(rows.values.filter { it.recurrenceParentId != null })
    override suspend fun getById(id: Long): Event? = rows[id]
    /** Mirrors the real query's `ORDER BY start_utc_millis`: the export must not depend on id order. */
    override suspend fun getAll(): List<Event> = rows.values.sortedBy { it.startUtcMillis }
    override fun observeAll(): Flow<List<Event>> = flowOf(rows.values.sortedBy { it.startUtcMillis })
    /** Mirrors the real query: count, and the most recent change (0 when empty). */
    override fun observeStats(): Flow<AgendaStats> = flowOf(
        AgendaStats(
            eventCount = rows.size,
            lastChangeAtUtcMillis = lastChangeAtUtcMillis,
        ),
    )

    /** Stands in for `MAX(updated_at)`, which a fake holding domain models cannot compute. */
    var lastChangeAtUtcMillis: Long = 0L

    /**
     * Called with the id of every row removed — the `ON DELETE CASCADE` the real database applies to the
     * reminders. Without it, a test reading an event's reminders AFTER deleting it still found them, and
     * would pass a code path that, on the device, reads nothing.
     */
    var onRowRemoved: (Long) -> Unit = {}

    private fun remove(id: Long) {
        rememberRemovedImport(id)
        if (rows.remove(id) != null) onRowRemoved(id)
    }

    /** Calendar id → source uids, like the `removed_imports` table. */
    val removedImports = mutableMapOf<Long, MutableSet<String>>()

    /** Mirrors the DAO's query, bar the join on the calendar, which this double does not hold. */
    private fun rememberRemovedImport(id: Long) {
        val row = rows[id] ?: return
        val uid = row.sourceUid?.takeUnless { it.startsWith(ICS_SOURCE_PREFIX) } ?: return
        removedImports.getOrPut(row.calendarId) { mutableSetOf() } += uid
    }

    override suspend fun removedImportUids(calendarId: Long): Set<String> = removedImports[calendarId].orEmpty()

    override suspend fun deleteOverridesForParent(parentId: Long) {
        rows.values.filter { it.recurrenceParentId == parentId }.forEach { remove(it.id) }
    }

    /** Mirrors the real DAO: the master AND every override of it go together. */
    override suspend fun deleteSeriesAtomic(parentId: Long) {
        deleteOverridesForParent(parentId)
        remove(parentId)
    }

    /** Mirrors the real implementation: the override dropped and the date excluded from the series as it is. */
    override suspend fun excludeOccurrence(masterId: Long, occurrenceStartUtcMillis: Long, deleteId: Long?): Boolean {
        deleteId?.let { remove(it) }
        val master = rows[masterId] ?: return false
        val rule = master.recurrence ?: return false
        if (occurrenceStartUtcMillis in rule.exDatesUtcMillis) return false
        rows[masterId] = master.copy(recurrence = rule.excluding(occurrenceStartUtcMillis))
        return true
    }

    /** Mirrors the real implementation: writes the override AND the master's new EXDATE together. */
    override suspend fun upsertOverrideAtomic(
        override: Event,
        masterId: Long,
        originalStartUtcMillis: Long,
    ): Long {
        val id = upsert(override)
        val master = rows[masterId]
        val rule = master?.recurrence
        if (rule != null && originalStartUtcMillis !in rule.exDatesUtcMillis) {
            rows[masterId] = master.copy(
                recurrence = rule.copy(exDatesUtcMillis = rule.exDatesUtcMillis + originalStartUtcMillis),
            )
        }
        return id
    }

    /** Mirrors EventRepositoryImpl: an update given no source uid keeps the one the row holds. */
    override suspend fun upsert(event: Event): Long {
        val id = if (event.id == 0L) nextId++ else event.id
        val existing = rows[id]
        val moved = existing != null && existing.calendarId != event.calendarId
        if (moved) rememberRemovedImport(id)
        val written = event.copy(id = id, sourceUid = event.sourceUid ?: existing?.sourceUid)
        rows[id] = written
        if (moved) removedImports[written.calendarId]?.remove(written.sourceUid)
        return id
    }

    /** Mirrors EventRepositoryImpl: a uid given once, to the rows that have none, and read back. */
    override suspend fun withIcsIdentities(events: List<Event>): List<Event> =
        events.map { event ->
            if (event.sourceUid != null) return@map event
            val row = rows[event.id]
            val uid = row?.sourceUid ?: newIcsSourceUid()
            if (row != null && row.sourceUid == null) rows[event.id] = row.copy(sourceUid = uid)
            event.copy(sourceUid = uid)
        }

    /**
     * Mirrors EventRepositoryImpl: an import never carries address/GPS (no calendar source has them),
     * so the locally-typed place details of a row being updated are merged back instead of wiped.
     */
    override suspend fun upsertAll(events: List<Event>) {
        events.forEach { event ->
            val kept = rows[event.id]
            val merged = if (kept == null) {
                event
            } else {
                event.copy(
                    address = kept.address,
                    postalCode = kept.postalCode,
                    city = kept.city,
                    gpsCoordinates = kept.gpsCoordinates,
                )
            }
            upsert(merged)
        }
    }

    /** Mirrors EventRepositoryImpl, bar the reminders, which this double does not hold. */
    override suspend fun importAll(batch: ImportBatch) {
        val idOf = batch.newSeriesOf.values.toSet().associateWith { upsert(batch.events[it]) }
        batch.events.forEachIndexed { place, event ->
            if (place in idOf) return@forEachIndexed
            val series = batch.newSeriesOf[place]?.let(idOf::getValue) ?: event.recurrenceParentId
            upsertAll(listOf(event.copy(recurrenceParentId = series)))
        }
        batch.excludedDates.forEach { (id, dates) ->
            rows[id]?.let { row -> rows[id] = row.copy(recurrence = dates.fold(row.recurrence!!) { rule, date -> rule.excluding(date) }) }
        }
    }

    /** Groupe par uid et trie par id, exactement comme la vraie implementation. */
    override suspend fun sourceUidGroups(calendarId: Long): Map<String, List<Long>> =
        rows.values
            .filter { it.calendarId == calendarId && it.sourceUid != null }
            .groupBy({ it.sourceUid!! }, { it.id })
            .mapValues { (_, ids) -> ids.sorted() }

    /** Pour exercer le chemin d'echec de suppression (relecture du 2026-09-11). */
    var deleteThrows = false

    override suspend fun delete(id: Long) {
        if (deleteThrows) error("base indisponible")
        remove(id)
    }
}

/**
 * In-memory backup store. [replaceAll] mirrors the real implementation's contract — it wipes before
 * inserting, and drops reminders naming an event the file does not contain (the FK the DB enforces).
 */
internal class FakeBackupRepository : BackupRepository {
    val calendars = mutableListOf<Calendar>()
    val events = mutableListOf<Event>()
    val reminders = mutableMapOf<Long, List<Int>>()
    val removedImports = mutableMapOf<Long, Set<String>>()
    var failOnWrite = false

    override suspend fun reminderMinutesByEventId(): Map<Long, List<Int>> = reminders.toMap()
    override suspend fun removedImportsByCalendarId(): Map<Long, Set<String>> = removedImports.toMap()

    override suspend fun replaceAll(
        calendars: List<Calendar>,
        events: List<Event>,
        remindersByEventId: Map<Long, List<Int>>,
        removedImportsByCalendarId: Map<Long, Set<String>>,
    ) {
        if (failOnWrite) error("simulated storage failure")
        val knownEventIds = events.mapTo(HashSet()) { it.id }
        this.calendars.clear(); this.calendars.addAll(calendars)
        this.events.clear(); this.events.addAll(events)
        this.reminders.clear()
        this.reminders.putAll(remindersByEventId.filterKeys { it in knownEventIds })
        this.removedImports.clear()
        this.removedImports.putAll(removedImportsByCalendarId.filterValues { it.isNotEmpty() })
    }
}

/** In-memory reminders, keyed by id like the DB. */
internal class FakeReminderRepository : ReminderRepository {
    val rows = mutableMapOf<Long, Reminder>()
    private var nextId = 1000L

    /**
     * Ordered trace of the writes. Lets a test assert the *sequence* across this fake and the mocked
     * scheduler — "cancel the alarms before replacing the rows they point at" is an ordering rule, and
     * verifying each side alone would miss the very inversion it guards against.
     */
    val callLog = mutableListOf<String>()

    override fun observeForEvent(eventId: Long): Flow<List<Reminder>> =
        flowOf(rows.values.filter { it.eventId == eventId }.sortedBy { it.minutesBefore })

    override suspend fun getForEvent(eventId: Long): List<Reminder> =
        rows.values.filter { it.eventId == eventId }.sortedBy { it.minutesBefore }

    override suspend fun getById(id: Long): Reminder? = rows[id]
    override suspend fun getAll(): List<Reminder> = rows.values.toList()

    override suspend fun upsert(reminder: Reminder): Long {
        val id = if (reminder.id == 0L) nextId++ else reminder.id
        rows[id] = reminder.copy(id = id)
        return id
    }

    override suspend fun deleteForEvent(eventId: Long) {
        callLog += "deleteRows($eventId)"
        rows.values.filter { it.eventId == eventId }.forEach { rows.remove(it.id) }
    }

    override suspend fun delete(id: Long) { rows.remove(id) }
}

/** Settings held in memory; the editor only reads them to seed a new event's defaults. */
internal class FakeSettingsRepository(private var current: AppSettings = AppSettings()) : SettingsRepository {
    /** DataStore can refuse to write — a full disk is enough. Lets a test reproduce that. */
    var updateThrows: Boolean = false

    /** Runs before each [update], so a test can change the settings mid-run. */
    var beforeUpdate: (() -> Unit)? = null

    override val settings: Flow<AppSettings> get() = flowOf(current)
    override suspend fun current(): AppSettings = current
    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        beforeUpdate?.invoke()
        if (updateThrows) error("DataStore could not write")
        current = transform(current)
    }
}

/** In-memory stand-in for the Keystore-wrapped password. */
internal class FakeAutoBackupSecret(private var password: CharArray? = null) : AutoBackupSecret {
    override suspend fun isSet(): Boolean = password != null
    override suspend fun store(password: CharArray): Boolean {
        this.password = password.copyOf()
        password.wipe()
        return true
    }

    /** A fresh copy every call, like the real one: the exporter wipes what it is given. */
    override suspend fun read(): CharArray? = password?.copyOf()
    override suspend fun clear() {
        password = null
    }
}

/** Records what would have been written, so a test can assert on names and rotation. */
internal class FakeAutoBackupTarget(
    var writable: Boolean = true,
    var writeSucceeds: Boolean = true,
    var throwOnWrite: Boolean = false,
) : AutoBackupTarget {
    val written = mutableListOf<String>()

    /** What the folder holds besides [written]; null for a folder that does not say what it holds. */
    var alreadyThere: List<StoredFile>? = emptyList()
    val deleted = mutableListOf<String>()

    /**
     * Le contenu réellement écrit (audit AG-16).
     *
     * **Copié**, et pas référencé : `RunAutoBackupUseCase` fait `export.bytes.wipe()` dans son
     * `finally` dès l'écriture terminée. Garder la référence donnerait un tableau de zéros à la
     * relecture, et un test qui échouerait pour une raison n'ayant rien à voir avec ce qu'il mesure.
     */
    private val contents = mutableMapOf<String, ByteArray>()

    fun contentOf(fileName: String): ByteArray? = contents[fileName]

    override suspend fun isWritable(): Boolean = writable
    override suspend fun folderName(): String? = "Documents".takeIf { writable }
    override suspend fun write(fileName: String, bytes: ByteArray): Boolean {
        if (throwOnWrite) error("the card was removed mid-write")
        if (writeSucceeds) {
            written += fileName
            contents[fileName] = bytes.copyOf()
        }
        return writeSucceeds
    }

    override suspend fun files(): List<StoredFile>? =
        alreadyThere?.plus(contents.map { (name, bytes) -> StoredFile(name, bytes.size.toLong()) })

    override suspend fun delete(names: Set<String>): Int {
        deleted += names
        return names.size
    }
}
