package com.filestech.agenda_tech.data.local.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.filestech.agenda_tech.domain.holiday.HolidayCountry
import com.filestech.agenda_tech.domain.holiday.HolidayRegion
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** The holiday country and region through a real DataStore file — see SettingsRepositoryImplMonthDisplayTest for why. */
class SettingsRepositoryImplHolidayCountryTest {

    @TempDir
    lateinit var dir: File

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    @AfterEach
    fun tearDown() = scope.cancel()

    private val store by lazy {
        PreferenceDataStoreFactory.create(scope = scope) { File(dir, "settings.preferences_pb") }
    }

    private fun repository() = SettingsRepositoryImpl(store)

    @Test
    fun `a fresh install shows no holidays`() = runBlocking {
        assertThat(repository().current().holidayCountry).isNull()
    }

    @Test
    fun `a chosen country reads back, and choosing none clears it`() = runBlocking {
        val repository = repository()

        repository.update { it.copy(holidayCountry = HolidayCountry.BE) }
        assertThat(repository.current().holidayCountry).isEqualTo(HolidayCountry.BE)

        repository.update { it.copy(holidayCountry = null) }
        assertThat(repository.current().holidayCountry).isNull()
    }

    @Test
    fun `it is stored by its ISO code, so adding a country never moves another`() = runBlocking {
        repository().update { it.copy(holidayCountry = HolidayCountry.US) }

        assertThat(store.data.first()[stringPreferencesKey("holiday_country")]).isEqualTo("US")
    }

    @Test
    fun `a code no country answers to reads as none`() = runBlocking {
        store.edit { it[stringPreferencesKey("holiday_country")] = "XX" }

        assertThat(repository().current().holidayCountry).isNull()
    }

    @Test
    fun `a region reads back, stored by its name, and choosing the whole country clears it`() = runBlocking {
        val repository = repository()

        repository.update { it.copy(holidayCountry = HolidayCountry.CH, holidayRegion = HolidayRegion.CH_GE) }
        assertThat(repository.current().holidayRegion).isEqualTo(HolidayRegion.CH_GE)
        assertThat(store.data.first()[stringPreferencesKey("holiday_region")]).isEqualTo("CH_GE")

        repository.update { it.copy(holidayRegion = null) }
        assertThat(repository.current().holidayRegion).isNull()
        assertThat(store.data.first()[stringPreferencesKey("holiday_region")]).isNull()
    }

    @Test
    fun `a region of another country is neither written nor read`() = runBlocking {
        val repository = repository()

        repository.update { it.copy(holidayCountry = HolidayCountry.DE, holidayRegion = HolidayRegion.CH_GE) }
        assertThat(store.data.first()[stringPreferencesKey("holiday_region")]).isNull()

        // Written by hand, as a version of the app gone wrong could have: still read as none.
        store.edit { it[stringPreferencesKey("holiday_region")] = "CH_GE" }
        assertThat(repository.current().holidayRegion).isNull()
        assertThat(repository.current().holidayCountry).isEqualTo(HolidayCountry.DE)
    }

    @Test
    fun `a region no longer known reads as none`() = runBlocking {
        store.edit {
            it[stringPreferencesKey("holiday_country")] = "DE"
            it[stringPreferencesKey("holiday_region")] = "DE_XX"
        }

        assertThat(repository().current().holidayRegion).isNull()
    }
}
