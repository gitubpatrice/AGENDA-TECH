package com.filestech.agenda_tech.data.local.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.filestech.agenda_tech.domain.backup.AutoBackupFrequency
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** The frequency of the automatic backup through a real DataStore file. */
class SettingsRepositoryImplAutoBackupFrequencyTest {

    @TempDir
    lateinit var dir: File

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    @AfterEach
    fun tearDown() = scope.cancel()

    private fun repository() = SettingsRepositoryImpl(
        PreferenceDataStoreFactory.create(scope = scope) { File(dir, "settings.preferences_pb") },
    )

    @Test
    fun `a backup set up before the choice existed stays weekly`() = runBlocking {
        val repository = repository()
        repository.update { it.copy(autoBackupEnabled = true) }

        assertThat(repository.current().autoBackupFrequency).isEqualTo(AutoBackupFrequency.WEEKLY)
    }

    @Test
    fun `a chosen frequency reads back, whatever else changes`() = runBlocking {
        val repository = repository()
        repository.update { it.copy(autoBackupFrequency = AutoBackupFrequency.DAILY) }

        repository.update { it.copy(showWeekNumbers = true) }

        assertThat(repository.current().autoBackupFrequency).isEqualTo(AutoBackupFrequency.DAILY)
    }
}
