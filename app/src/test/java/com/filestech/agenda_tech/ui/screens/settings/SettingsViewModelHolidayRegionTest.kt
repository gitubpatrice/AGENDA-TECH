package com.filestech.agenda_tech.ui.screens.settings

import com.filestech.agenda_tech.domain.holiday.HolidayCountry
import com.filestech.agenda_tech.domain.holiday.HolidayRegion
import com.filestech.agenda_tech.domain.repository.LockRepository
import com.filestech.agenda_tech.domain.settings.AppSettings
import com.filestech.agenda_tech.domain.usecase.FakeSettingsRepository
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** A region chosen goes with its country: another country drops it, the same one chosen again keeps it. */
class SettingsViewModelHolidayRegionTest {

    private val dispatcher = StandardTestDispatcher()
    private val settings = FakeSettingsRepository(
        AppSettings(holidayCountry = HolidayCountry.CH, holidayRegion = HolidayRegion.CH_GE),
    )
    private val lock: LockRepository = mockk(relaxed = true)

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        every { lock.lockEnabled } returns flowOf(false)
        every { lock.biometricEnabled } returns flowOf(false)
    }

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = SettingsViewModel(
        settingsRepository = settings,
        lockRepository = lock,
        appLock = mockk(relaxed = true),
        reminderNotifier = mockk(relaxed = true),
        biometricGate = mockk(relaxed = true),
        agendaChanged = mockk(relaxed = true),
    )

    @Test
    fun `choosing the same country again keeps its region`() = runTest(dispatcher) {
        viewModel().setHolidayCountry(HolidayCountry.CH)
        testScheduler.advanceUntilIdle()

        assertThat(settings.current().holidayRegion).isEqualTo(HolidayRegion.CH_GE)
    }

    @Test
    fun `another country, or none, drops the region`() = runTest(dispatcher) {
        val vm = viewModel()

        vm.setHolidayCountry(HolidayCountry.FR)
        testScheduler.advanceUntilIdle()
        assertThat(settings.current().holidayCountry).isEqualTo(HolidayCountry.FR)
        assertThat(settings.current().holidayRegion).isNull()

        vm.setHolidayRegion(HolidayRegion.FR_ALSACE_MOSELLE)
        vm.setHolidayCountry(null)
        testScheduler.advanceUntilIdle()
        assertThat(settings.current().holidayRegion).isNull()
    }

    @Test
    fun `the whole country takes the region away`() = runTest(dispatcher) {
        viewModel().setHolidayRegion(null)
        testScheduler.advanceUntilIdle()

        assertThat(settings.current().holidayCountry).isEqualTo(HolidayCountry.CH)
        assertThat(settings.current().holidayRegion).isNull()
    }
}
