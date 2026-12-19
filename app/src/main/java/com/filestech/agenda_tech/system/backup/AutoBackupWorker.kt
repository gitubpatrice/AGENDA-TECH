package com.filestech.agenda_tech.system.backup

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.filestech.agenda_tech.domain.backup.AutoBackupOutcome
import com.filestech.agenda_tech.domain.repository.SettingsRepository
import com.filestech.agenda_tech.domain.usecase.RunAutoBackupUseCase
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import timber.log.Timber
import java.time.ZoneId

/**
 * Runs one automatic backup, on WorkManager's schedule.
 *
 * Dependencies come through a Hilt [AutoBackupEntryPoint] rather than `hilt-work`, for the same
 * reason the widget does it: a Worker starts outside the Activity graph, and this way the feature
 * adds no new annotation processor, no `HiltWorkerFactory`, and no change to the Application class or
 * the manifest's WorkManager initializer. `androidx.work` is declared explicitly at the version Glance
 * already resolves, so the dependency graph is unchanged.
 *
 * **Returns success even when the backup failed**, except for the one failure that may pass by itself.
 * [RunAutoBackupUseCase] records every failure for the Backup screen to show, and a Worker that
 * returned `retry` on a folder the user revoked would wake the device again and again for something
 * only the user can fix: there, the next scheduled run is the retry. A file that could not be written is
 * different — the folder may be on a server, and the phone simply offline at that minute — so that one
 * is tried again over about a day ([resultOf]). A Worker the system stops is the one case that does not
 * return: its cancellation goes back up to WorkManager.
 */
class AutoBackupWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface AutoBackupEntryPoint {
        fun runAutoBackup(): RunAutoBackupUseCase
        fun settingsRepository(): SettingsRepository
    }

    override suspend fun doWork(): Result {
        val entryPoint = EntryPointAccessors.fromApplication(
            applicationContext,
            AutoBackupEntryPoint::class.java,
        )
        return try {
            // The switch may have been turned off while this run was queued. WorkManager cancellation
            // is not instantaneous, and writing a backup the user just declined would be a surprise.
            if (!entryPoint.settingsRepository().current().autoBackupEnabled) {
                Timber.i("AutoBackup: skipped, the setting is off")
                return Result.success()
            }
            val outcome = entryPoint.runAutoBackup()(
                nowUtcMillis = System.currentTimeMillis(),
                zone = ZoneId.systemDefault(),
            )
            if (outcome.isFailure) Timber.w("AutoBackup: finished as %s", outcome)
            resultOf(outcome, runAttemptCount)
        } catch (t: Throwable) {
            // Stopped by the system: not a failure. The cancellation goes back up, and WorkManager runs
            // a stopped Worker again later unless the work itself was cancelled. Asked of the coroutine,
            // not of the exception, like the use case.
            currentCoroutineContext().ensureActive()
            // The use case does not throw, so reaching here means the Hilt graph itself could not be
            // built — nothing a retry fixes, and nothing worth crashing a background process over.
            Timber.e(t, "AutoBackup: worker could not run")
            Result.success()
        }
    }

    companion object {
        const val UNIQUE_NAME = "agenda-tech-auto-backup"

        /**
         * How many times a failed write is tried again before waiting for the next scheduled run.
         *
         * WorkManager's default spacing doubles from 30 seconds up to 5 hours, so thirteen attempts
         * cover about 23 hours: a night in flight mode, a server down for the evening.
         */
        const val MAX_RETRIES = 13

        /** What WorkManager is told after a run that ended as [outcome]. */
        internal fun resultOf(outcome: AutoBackupOutcome, runAttemptCount: Int): Result =
            if (outcome == AutoBackupOutcome.WRITE_FAILED && runAttemptCount < MAX_RETRIES) {
                Result.retry()
            } else {
                Result.success()
            }
    }
}
