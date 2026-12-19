package com.filestech.agenda_tech.system.backup

import androidx.work.ListenableWorker.Result
import com.filestech.agenda_tech.domain.backup.AutoBackupOutcome
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/** Which failures are worth waking the phone for again before next week. */
class AutoBackupWorkerTest {

    @Test
    fun `a file that could not be written is tried again, for about a day`() {
        assertThat(AutoBackupWorker.resultOf(AutoBackupOutcome.WRITE_FAILED, 0)).isEqualTo(Result.retry())
        assertThat(AutoBackupWorker.resultOf(AutoBackupOutcome.WRITE_FAILED, AutoBackupWorker.MAX_RETRIES - 1))
            .isEqualTo(Result.retry())
        assertThat(AutoBackupWorker.resultOf(AutoBackupOutcome.WRITE_FAILED, AutoBackupWorker.MAX_RETRIES))
            .isEqualTo(Result.success())
    }

    @Test
    fun `nothing else is tried again, least of all what only the user can fix`() {
        AutoBackupOutcome.entries.filter { it != AutoBackupOutcome.WRITE_FAILED }.forEach { outcome ->
            assertThat(AutoBackupWorker.resultOf(outcome, 0)).isEqualTo(Result.success())
        }
    }
}
