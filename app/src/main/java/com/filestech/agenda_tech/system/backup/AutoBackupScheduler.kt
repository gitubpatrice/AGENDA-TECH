package com.filestech.agenda_tech.system.backup

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.filestech.agenda_tech.domain.backup.AutoBackupFrequency
import dagger.hilt.android.qualifiers.ApplicationContext
import timber.log.Timber
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Arms and disarms the automatic backup.
 *
 * Deliberately declares **no constraints**. WorkManager offers "only on unmetered network", "only
 * while charging", "only when the battery is not low" — and the first is meaningless here (the app
 * has no network at all), while the others would let the very users who most need a backup, those who
 * never plug in, go months without one. An `.atbak` costs about a second of CPU and a few hundred
 * kilobytes; the OS already batches it into a maintenance window.
 */
@Singleton
class AutoBackupScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    /**
     * Arms the schedule if it is not already.
     *
     * KEEP: called at every start of the app, including the start WorkManager itself causes to run the
     * backup, so it must leave a schedule that exists exactly as it is.
     */
    fun enable(frequency: AutoBackupFrequency) = enqueue(frequency, ExistingPeriodicWorkPolicy.KEEP)

    /**
     * Moves the schedule to another [frequency], when the user picks one.
     *
     * UPDATE: the next run is counted from the last one, not from the tap — going from weekly to daily
     * three days after a backup runs one now — and a backup under way is left to finish.
     */
    fun changeTo(frequency: AutoBackupFrequency) = enqueue(frequency, ExistingPeriodicWorkPolicy.UPDATE)

    private fun enqueue(frequency: AutoBackupFrequency, policy: ExistingPeriodicWorkPolicy) {
        val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(frequency.days, TimeUnit.DAYS)
            .setInitialDelay(INITIAL_DELAY_HOURS, TimeUnit.HOURS)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(AutoBackupWorker.UNIQUE_NAME, policy, request)
        Timber.i("AutoBackup: schedule %s, %s", frequency, policy)
    }

    fun disable() {
        WorkManager.getInstance(context).cancelUniqueWork(AutoBackupWorker.UNIQUE_NAME)
        Timber.i("AutoBackup: schedule cancelled")
    }

    private companion object {
        /** Never on the same minute the switch is flipped: the user has just made a manual backup possible. */
        const val INITIAL_DELAY_HOURS = 1L
    }
}
