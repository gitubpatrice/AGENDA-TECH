package com.filestech.agenda_tech.system.backup

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import com.filestech.agenda_tech.domain.backup.AutoBackupFrequency
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.slot
import io.mockk.unmockkAll
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.concurrent.TimeUnit

/**
 * What WorkManager is asked for. Swapping the two policies breaks the backup without a word: UPDATE at
 * every start of the app would touch the schedule of the very run that started it, and KEEP on a change
 * would leave the old frequency running under a screen that shows the new one.
 */
class AutoBackupSchedulerTest {

    private val workManager: WorkManager = mockk(relaxed = true)
    private val context: Context = mockk()
    private val scheduler = AutoBackupScheduler(context)

    @BeforeEach
    fun setUp() {
        mockkObject(WorkManager.Companion)
        every { WorkManager.getInstance(context) } returns workManager
    }

    @AfterEach
    fun tearDown() = unmockkAll()

    @Test
    fun `arming leaves a schedule that exists alone`() {
        scheduler.enable(AutoBackupFrequency.WEEKLY)

        assertThat(daysAskedWith(ExistingPeriodicWorkPolicy.KEEP)).isEqualTo(7)
    }

    @Test
    fun `picking another frequency moves the schedule that exists`() {
        scheduler.changeTo(AutoBackupFrequency.DAILY)

        assertThat(daysAskedWith(ExistingPeriodicWorkPolicy.UPDATE)).isEqualTo(1)
    }

    private fun daysAskedWith(policy: ExistingPeriodicWorkPolicy): Long {
        val request = slot<PeriodicWorkRequest>()
        verify(exactly = 1) {
            workManager.enqueueUniquePeriodicWork(AutoBackupWorker.UNIQUE_NAME, policy, capture(request))
        }
        return TimeUnit.MILLISECONDS.toDays(request.captured.workSpec.intervalDuration)
    }
}
