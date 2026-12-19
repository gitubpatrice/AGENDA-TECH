package com.filestech.agenda_tech.domain.usecase

import com.filestech.agenda_tech.core.crypto.wipe
import com.filestech.agenda_tech.core.result.Outcome
import com.filestech.agenda_tech.core.di.IoDispatcher
import com.filestech.agenda_tech.domain.backup.AutoBackupOutcome
import com.filestech.agenda_tech.domain.backup.AutoBackupSecret
import com.filestech.agenda_tech.domain.backup.AutoBackupTarget
import com.filestech.agenda_tech.domain.backup.StoredFile
import com.filestech.agenda_tech.domain.repository.SettingsRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * One unattended backup: export the whole agenda, seal it, write it into the user's folder, and drop
 * the automatic files that have had their time ([outdatedFiles]).
 *
 * Records its own result in the settings ([AutoBackupOutcome]) whatever happens, because nobody is
 * watching when it runs. A backup feature that fails quietly is worse than none: the user believes
 * they are covered right up to the day they need the file.
 *
 * **Never throws.** It is called from a `Worker`, and an exception there is a crash in the background
 * with no user in front of it. That includes the recording step itself — writing to DataStore can
 * fail on a full disk, and losing the trace of a run is not worth crashing over.
 *
 * The one exception is this run being cancelled (the Worker stopped by the system, the screen's
 * "Back up now" left): that is not a failure, so it is neither recorded nor turned into one — the
 * cancellation goes back up. Decided on the coroutine's state, not on the exception's type: a
 * `CancellationException` thrown while the run is still active (a timeout inside a dependency) is a
 * failure like any other, and is recorded as one.
 */
@Singleton
class RunAutoBackupUseCase @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val secret: AutoBackupSecret,
    private val target: AutoBackupTarget,
    private val exportBackup: ExportBackupUseCase,
    @IoDispatcher private val io: CoroutineDispatcher,
) {

    /**
     * Serialises the runs.
     *
     * The Worker and the screen's "Back up now" call this same singleton. Two at once would each rotate
     * a folder the other is writing into. A `Mutex` rather than a "busy" flag because the second caller
     * should wait for the first and then see a real result, not be silently turned away.
     */
    private val running = Mutex()

    suspend operator fun invoke(nowUtcMillis: Long, zone: ZoneId): AutoBackupOutcome =
        withContext(io) {
            running.withLock {
                val outcome = runCatching { runOnce(nowUtcMillis, zone) }
                    .getOrElse {
                        ensureActive() // a cancelled run is not a failed one (see the class doc)
                        Timber.e(it, "AutoBackup: unexpected failure")
                        AutoBackupOutcome.WRITE_FAILED
                    }
                if (outcome == null) {
                    // Abandoned mid-run because the user turned the feature off. Nothing was written,
                    // and nothing is recorded: a failure line about a run they themselves cancelled
                    // would be noise, and the section is hidden while the switch is off anyway.
                    Timber.i("AutoBackup: abandoned, the switch went off mid-run")
                    return@withLock AutoBackupOutcome.NEVER_RUN
                }
                // Guarded separately: the contract above says this never throws, and DataStore can.
                runCatching { record(outcome, nowUtcMillis) }
                    .onFailure { Timber.e(it, "AutoBackup: could not record the outcome") }
                outcome
            }
        }

    /** Null when the run was abandoned before writing anything (see [invoke]). */
    private suspend fun runOnce(nowUtcMillis: Long, zone: ZoneId): AutoBackupOutcome? {
        preflight()?.let { return it }
        return exportAndWrite(nowUtcMillis, zone)
    }

    /**
     * What stops the run before any work is done, or null to go ahead.
     *
     * Both checks happen **before** the export because sealing costs about a second of deliberate
     * PBKDF2 work, and there is no point spending it to then discover there is nowhere to put the
     * result — on a phone whose card is out, that would be a second of CPU burnt at every run for
     * nothing.
     */
    private suspend fun preflight(): AutoBackupOutcome? {
        if (settingsRepository.current().autoBackupFolderUri == null) return AutoBackupOutcome.NO_FOLDER
        if (!target.isWritable()) return AutoBackupOutcome.FOLDER_UNAVAILABLE
        return null
    }

    private suspend fun exportAndWrite(nowUtcMillis: Long, zone: ZoneId): AutoBackupOutcome? {
        val password = secret.read() ?: return AutoBackupOutcome.NO_PASSWORD
        // The exporter wipes `password` on every path it reaches. Wiped again here because a run
        // cancelled before the exporter's block starts reaches none of them, and the plaintext would
        // stay in the heap. Same guard as its twin, `BackupViewModel.export`; wiping twice is free.
        val result = try {
            exportBackup(password, nowUtcMillis)
        } finally {
            password.wipe()
        }
        val export = when (result) {
            is Outcome.Success -> result.value
            is Outcome.Failure -> {
                Timber.e("AutoBackup: export failed (%s)", result.error)
                return AutoBackupOutcome.EXPORT_FAILED
            }
        }

        return try {
            // Re-checked here and not only at the start: the export above takes about a second, and
            // WorkManager's cancellation is not instantaneous. Writing a backup the user switched off
            // while it was in flight would be a surprise, and the point of the switch is that it is
            // obeyed.
            if (!settingsRepository.current().autoBackupEnabled) return null
            val now = Instant.ofEpochMilli(nowUtcMillis).atZone(zone).toLocalDateTime()
            if (target.write(fileNameFor(now), export.bytes)) {
                rotate(export.events, now)
            } else {
                AutoBackupOutcome.WRITE_FAILED
            }
        } finally {
            // The sealed bytes are ciphertext, so this is not a secrecy measure — it just keeps a
            // multi-megabyte array from lingering in a background process's heap.
            export.bytes.wipe()
        }
    }

    /**
     * Deletes what has had its time, and looks at what became of the backup before this one.
     *
     * The file just written was read back, but an app like Nextcloud's answers from the copy it keeps on
     * the phone and sends it later: that answer says nothing of a server that is full. The backup before
     * had all the time it needed. Empty in the folder, it never arrived, and this one may well not either:
     * that is worth saying, and it is not a success.
     */
    private suspend fun rotate(events: Int, now: LocalDateTime): AutoBackupOutcome {
        val files = target.files()
        if (files == null) {
            // Nothing is deleted from a folder whose content is not known for sure; the next run will do it.
            Timber.w("AutoBackup: wrote %d events, but the folder did not say what it holds", events)
            return AutoBackupOutcome.OK
        }
        val removed = target.delete(outdatedFiles(files, now.toLocalDate()))
        Timber.i("AutoBackup: wrote %d events, pruned %d old files", events, removed)
        return if (previousNeverArrived(files, now)) {
            AutoBackupOutcome.PREVIOUS_NEVER_ARRIVED
        } else {
            AutoBackupOutcome.OK
        }
    }

    private suspend fun record(outcome: AutoBackupOutcome, nowUtcMillis: Long) {
        settingsRepository.update { current ->
            current.copy(
                autoBackupLastRunAtUtcMillis = nowUtcMillis,
                autoBackupLastOutcome = outcome,
                // `lastBackupAtUtcMillis` drives the "your agenda changed since your last backup"
                // nudge, so only a run that actually produced a file may move it — and whose folder is
                // not known to lose them. Moving it on a failure would silence the very prompt that is
                // now the user's only warning.
                lastBackupAtUtcMillis = if (outcome == AutoBackupOutcome.OK) {
                    nowUtcMillis
                } else {
                    current.lastBackupAtUtcMillis
                },
            )
        }
    }

    companion object {
        /** How far back the automatic files go, whether one is written every day or every week. */
        const val KEEP_WEEKS = 4L

        /**
         * How many days of automatic files are kept however old they are: a phone left off must not lose
         * them. Days and not files, so that "Back up now" pressed four times does not count for four.
         */
        const val KEEP_AT_LEAST = 4

        /**
         * Marks the files this feature owns, and therefore the only ones rotation may delete. The user is
         * expected to point the app at a folder they already use — very possibly the one holding backups
         * they exported by hand — and rotation must be unable to reach those.
         */
        const val AUTO_PREFIX = "agenda-tech-auto-"

        /**
         * Prefix of the file versions 1.1.0 to 1.5.1 wrote first and renamed once whole. Nothing creates
         * one any more (see [AutoBackupTarget.write]), but some are still lying in folders.
         */
        private const val TEMP_PREFIX = "tmp-"

        /**
         * The time goes into the name so that **every run writes a file of its own**. With the date alone,
         * a second run of the day had to take the place of the first one's file, by renaming: see
         * [AutoBackupTarget.write] for what that cost.
         */
        fun fileNameFor(at: LocalDateTime): String =
            "$AUTO_PREFIX${at.format(STAMP)}.${ExportBackupUseCase.FILE_EXTENSION}"

        /**
         * Whether a file in the user's folder is one this feature wrote, and therefore one rotation
         * may delete.
         *
         * Lives here, in the domain, rather than inside the SAF layer, because it is the single most
         * dangerous rule in the feature and the SAF layer cannot be unit-tested: the app is pointed at
         * a folder the user already uses, quite possibly the one holding the backups they exported by
         * hand, and this predicate is the only thing standing between rotation and those files.
         *
         * Matches the **exact** shape [fileNameFor] produces, or produced up to 1.5.1 (the date without
         * the time), anchored at both ends. A prefix-and-extension check was not enough, and the gap was not
         * theoretical: a file the user had named `agenda-tech-auto-notes.atbak` matched it, and rotation
         * would have deleted it. Signalled by the gpt-5.2 review of 2026-08-31.
         */
        fun isAutomaticBackupFile(fileName: String): Boolean = AUTO_FILE_NAME.matches(fileName)

        /**
         * The files rotation deletes on [today], among the [files] the folder holds: the automatic backups
         * of [KEEP_WEEKS] weeks ago or more, except those of the [KEEP_AT_LEAST] most recent days.
         *
         * By age and not by number, so that a daily backup reaches as far back as a weekly one: four
         * daily files would have covered four days, and a loss is often noticed later than that. A weekly
         * schedule on time still leaves exactly four files.
         *
         * **An empty file is not a backup**: it takes nobody's place. It is what a cloud app leaves when it
         * announced the file to its server and could not send the content. Counted, four of them would have
         * pushed every good backup out. They go, with the `tmp-` files of old versions, once they are as old
         * as the rest and enough whole ones are there — never before: an upload may still be waiting, and
         * with Nextcloud it is under `tmp-` that 1.5.1 left the content.
         *
         * One entry per name. A provider can list the same name twice — a stale entry left by a file
         * removed behind its back, for instance — and it would then count as two of the files to keep.
         * Seen on a Galaxy S9 on 2026-08-31: files removed with `adb rm`, behind the provider, left
         * exactly that.
         */
        fun outdatedFiles(files: List<StoredFile>, today: LocalDate): Set<String> {
            val (empty, whole) = automaticBackups(files).partition { it.isEmpty }
            val keptDays = whole.map { dayOf(it.name) }.distinct().take(KEEP_AT_LEAST)
            val replaceable = whole.filter { dayOf(it.name) !in keptDays }
            val worthless = if (keptDays.size < KEEP_AT_LEAST) {
                emptyList()
            } else {
                empty + files.filter { isLeftoverTempFile(it.name) }
            }
            val newestOutdated = today.minusWeeks(KEEP_WEEKS).toString()
            return (replaceable + worthless)
                .filter { dayOf(it.name) <= newestOutdated }
                .mapTo(mutableSetOf()) { it.name }
        }

        /**
         * Whether the backup before the one of [now] is still an empty file.
         *
         * Only one of more than [HOURS_TO_ARRIVE] ago is judged: the one before may be a minute old, and on
         * its way.
         */
        fun previousNeverArrived(files: List<StoredFile>, now: LocalDateTime): Boolean {
            val longAgo = now.minusHours(HOURS_TO_ARRIVE).format(STAMP)
            return automaticBackups(files).firstOrNull { stampOf(it.name) <= longAgo }?.isEmpty == true
        }

        /** The automatic backups among [files], one per name, the most recent first. */
        private fun automaticBackups(files: List<StoredFile>): List<StoredFile> = files
            .filter { isAutomaticBackupFile(it.name) }
            .distinctBy { it.name }
            .sortedByDescending { stampOf(it.name) }

        /** The date and time in a name of ours, or the date alone: the order of these texts is that of time. */
        private fun stampOf(fileName: String): String =
            fileName.removePrefix(TEMP_PREFIX).removePrefix(AUTO_PREFIX).substringBefore('.')

        private fun dayOf(fileName: String): String = stampOf(fileName).take(ISO_DATE_LENGTH)

        private fun isLeftoverTempFile(fileName: String): Boolean =
            fileName.startsWith(TEMP_PREFIX) &&
                isAutomaticBackupFile(fileName.removePrefix(TEMP_PREFIX))

        private const val HOURS_TO_ARRIVE = 1L

        private const val ISO_DATE_LENGTH = 10

        private val STAMP = DateTimeFormatter.ofPattern("uuuu-MM-dd-HHmmss", Locale.ROOT)

        private val AUTO_FILE_NAME = Regex(
            "^" + Regex.escape(AUTO_PREFIX) + "\\d{4}-\\d{2}-\\d{2}(-\\d{6})?" +
                Regex.escape(".${ExportBackupUseCase.FILE_EXTENSION}") + "$",
        )
    }
}
