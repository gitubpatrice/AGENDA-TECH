package com.filestech.agenda_tech.ui.screens.backup

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import com.filestech.agenda_tech.core.result.Outcome
import com.filestech.agenda_tech.domain.usecase.ExportBackupUseCase
import com.filestech.agenda_tech.domain.usecase.FakeAutoBackupSecret
import com.filestech.agenda_tech.domain.usecase.FakeAutoBackupTarget
import com.filestech.agenda_tech.domain.usecase.FakeSettingsRepository
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException

/**
 * The backup exported by hand: "Backup created" must be true of the file, and a backup that was there
 * before must survive an export that fails.
 *
 * Measured on 2026-12-19 with a WebDAV server out of space: the file was 0 bytes long and the screen
 * said "Backup created: 1 event."
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BackupViewModelExportTest {

    private val dispatcher = StandardTestDispatcher()
    private val resolver: ContentResolver = mockk()
    private val context: Context = mockk { every { contentResolver } returns resolver }
    private val settings = FakeSettingsRepository()
    private val export: ExportBackupUseCase = mockk()
    private val uri: Uri = mockk()

    private val before = "the backup of last month".toByteArray()
    private val sealed = "the backup of today".toByteArray()

    /** What the file holds, and what each writing of it does. */
    private var held = before
    private var readable = true
    private var onClose: (ByteArray) -> Unit = { held = it }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        coEvery { export(any(), any()) } returns
            Outcome.Success(ExportBackupUseCase.Export(sealed, calendars = 1, events = 5))
        every { resolver.openInputStream(uri) } answers {
            if (readable) ByteArrayInputStream(held) else throw IOException("not now")
        }
        every { resolver.openOutputStream(uri, "wt") } answers {
            object : ByteArrayOutputStream() {
                override fun close() = onClose(toByteArray())
            }
        }
    }

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = BackupViewModel(
        context = context,
        exportBackup = export,
        restoreBackup = mockk(),
        reminderRepository = mockk(),
        reminderScheduler = mockk(),
        agendaChanged = mockk(),
        settingsRepository = settings,
        autoBackupSecret = FakeAutoBackupSecret(),
        autoBackupTarget = FakeAutoBackupTarget(),
        autoBackupScheduler = mockk(),
        runAutoBackup = mockk(),
        io = dispatcher,
        sharedFiles = mockk(),
        deletionUndo = mockk(),
    )

    @Test
    fun `a file that holds the backup is announced and moves the date`() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.export(uri, "motdepassefort".toCharArray())
        advanceUntilIdle()

        assertThat(viewModel.state.value.message).isEqualTo(BackupMessage.Exported(events = 5))
        assertThat(settings.current().lastBackupAtUtcMillis).isGreaterThan(0L)
        assertThat(held).isEqualTo(sealed)
    }

    @Test
    fun `an upload refused by the server is a failure, not a backup created`() = runTest(dispatcher) {
        // Opening to write empties the file, the new bytes never land — and nothing throws. The second
        // writing, the one that puts the previous backup back, goes through.
        onClose = {
            held = ByteArray(0)
            onClose = { held = it }
        }

        val viewModel = viewModel()
        viewModel.export(uri, "motdepassefort".toCharArray())
        advanceUntilIdle()

        assertThat(viewModel.state.value.message).isEqualTo(BackupMessage.Failed)
        assertThat(viewModel.state.value.busy).isNull()
        // A date moved here would silence the reminder about a backup that does not exist.
        assertThat(settings.current().lastBackupAtUtcMillis).isEqualTo(0L)
        assertThat(held).isEqualTo(before)
    }

    @Test
    fun `a close that throws after the bytes arrived does not undo a good backup`() = runTest(dispatcher) {
        onClose = {
            held = it
            throw IOException("the provider complained on the way out")
        }

        val viewModel = viewModel()
        viewModel.export(uri, "motdepassefort".toCharArray())
        advanceUntilIdle()

        assertThat(viewModel.state.value.message).isEqualTo(BackupMessage.Exported(events = 5))
        assertThat(held).isEqualTo(sealed)
    }

    @Test
    fun `a file that can no longer be read is not written over`() = runTest(dispatcher) {
        // It may hold the new backup: nobody can tell, so the old one is not put on top of it.
        onClose = {
            held = it
            readable = false
        }

        val viewModel = viewModel()
        viewModel.export(uri, "motdepassefort".toCharArray())
        advanceUntilIdle()

        assertThat(viewModel.state.value.message).isEqualTo(BackupMessage.Failed)
        assertThat(held).isEqualTo(sealed)
    }
}
