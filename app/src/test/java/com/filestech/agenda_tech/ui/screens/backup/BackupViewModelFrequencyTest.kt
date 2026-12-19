package com.filestech.agenda_tech.ui.screens.backup

import com.filestech.agenda_tech.domain.backup.AutoBackupFrequency
import com.filestech.agenda_tech.domain.repository.SettingsRepository
import com.filestech.agenda_tech.domain.settings.AppSettings
import com.filestech.agenda_tech.domain.usecase.FakeAutoBackupSecret
import com.filestech.agenda_tech.domain.usecase.FakeAutoBackupTarget
import com.filestech.agenda_tech.domain.usecase.FakeSettingsRepository
import com.filestech.agenda_tech.system.backup.AutoBackupScheduler
import com.google.common.truth.Truth.assertThat
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** Every day or every week: the setting, the screen and the schedule must say the same thing. */
@OptIn(ExperimentalCoroutinesApi::class)
class BackupViewModelFrequencyTest {

    private val dispatcher = StandardTestDispatcher()
    private val scheduler: AutoBackupScheduler = mockk(relaxed = true)

    @BeforeEach
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(settings: SettingsRepository) = BackupViewModel(
        context = mockk(),
        exportBackup = mockk(),
        restoreBackup = mockk(),
        reminderRepository = mockk(),
        reminderScheduler = mockk(),
        agendaChanged = mockk(),
        settingsRepository = settings,
        autoBackupSecret = FakeAutoBackupSecret("motdepassefort".toCharArray()),
        autoBackupTarget = FakeAutoBackupTarget(),
        autoBackupScheduler = scheduler,
        runAutoBackup = mockk(),
        io = dispatcher,
        sharedFiles = mockk(),
        deletionUndo = mockk(),
    )

    @Test
    fun `picking a frequency stores it and moves the schedule`() = runTest(dispatcher) {
        val settings = FakeSettingsRepository(AppSettings(autoBackupEnabled = true))

        viewModel(settings).onAutoBackupFrequencyPicked(AutoBackupFrequency.DAILY)
        advanceUntilIdle()

        assertThat(settings.current().autoBackupFrequency).isEqualTo(AutoBackupFrequency.DAILY)
        verify(exactly = 1) { scheduler.changeTo(AutoBackupFrequency.DAILY) }
    }

    @Test
    fun `a screen closed as the setting is written still moves the schedule`() = runTest(dispatcher) {
        lateinit var picking: Job
        val stored = FakeSettingsRepository(AppSettings(autoBackupEnabled = true))
        val settings = object : SettingsRepository by stored {
            override suspend fun update(transform: (AppSettings) -> AppSettings) {
                stored.update(transform)
                picking.cancel()
                currentCoroutineContext().ensureActive() // what the next suspension point would do
            }
        }

        picking = viewModel(settings).onAutoBackupFrequencyPicked(AutoBackupFrequency.DAILY)
        advanceUntilIdle()

        assertThat(stored.current().autoBackupFrequency).isEqualTo(AutoBackupFrequency.DAILY)
        verify(exactly = 1) { scheduler.changeTo(AutoBackupFrequency.DAILY) }
    }

    @Test
    fun `tapping the frequency already picked leaves the schedule alone`() = runTest(dispatcher) {
        val settings = FakeSettingsRepository(AppSettings(autoBackupEnabled = true))

        viewModel(settings).onAutoBackupFrequencyPicked(AutoBackupFrequency.WEEKLY)
        advanceUntilIdle()

        verify(exactly = 0) { scheduler.changeTo(any()) }
    }

    @Test
    fun `a frequency picked as the switch goes off does not arm anything`() = runTest(dispatcher) {
        val settings = FakeSettingsRepository(AppSettings(autoBackupEnabled = false))

        viewModel(settings).onAutoBackupFrequencyPicked(AutoBackupFrequency.DAILY)
        advanceUntilIdle()

        verify(exactly = 0) { scheduler.changeTo(any()) }
    }

    @Test
    fun `turning the backup on again takes up the frequency picked before`() = runTest(dispatcher) {
        val settings = FakeSettingsRepository(AppSettings(autoBackupFrequency = AutoBackupFrequency.DAILY))

        viewModel(settings).onAutoBackupToggle(enabled = true)
        advanceUntilIdle()

        assertThat(settings.current().autoBackupEnabled).isTrue()
        verify(exactly = 1) { scheduler.enable(AutoBackupFrequency.DAILY) }
    }
}
