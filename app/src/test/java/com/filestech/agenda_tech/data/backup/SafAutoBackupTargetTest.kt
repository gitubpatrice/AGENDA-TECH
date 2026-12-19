package com.filestech.agenda_tech.data.backup

import android.content.ContentResolver
import android.content.Context
import android.content.UriPermission
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.filestech.agenda_tech.domain.settings.AppSettings
import com.filestech.agenda_tech.domain.usecase.FakeSettingsRepository
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.time.LocalDate

/**
 * The automatic backup written into a folder that lives on a server.
 *
 * The folder below behaves like the one measured on 2026-12-19 (DAVx5 over WebDAV): closing the stream
 * returns at once, the bytes reach the server later — under the name the file had when the upload
 * started — or never, and nobody is told. Before the read-back, the first two tests ended with a 0-byte
 * backup reported as a success.
 */
class SafAutoBackupTargetTest {

    private val dispatcher = StandardTestDispatcher()
    private val resolver: ContentResolver = mockk()
    private val context: Context = mockk { every { contentResolver } returns resolver }
    private val folder = CloudFolder(resolver)
    private val target = SafAutoBackupTarget(
        context = context,
        settingsRepository = FakeSettingsRepository(AppSettings(autoBackupFolderUri = "content://tree/cloud")),
        io = dispatcher,
    )

    private val today = "agenda-tech-auto-2026-12-19.atbak"
    private val old = "the good backup of this morning".toByteArray()
    private val new = "the good backup of tonight".toByteArray()

    @BeforeEach
    fun setUp() {
        val tree: Uri = mockk()
        mockkStatic(Uri::class, DocumentFile::class)
        every { Uri.parse("content://tree/cloud") } returns tree
        every { DocumentFile.fromTreeUri(context, tree) } returns folder.document
        every { resolver.persistedUriPermissions } returns listOf(
            mockk<UriPermission> {
                every { uri } returns tree
                every { isWritePermission } returns true
            },
        )
    }

    @AfterEach
    fun tearDown() = unmockkAll()

    @Test
    fun `an upload slower than the swap still ends with a whole backup`() = runTest(dispatcher) {
        folder.put(today, old)
        folder.arrivesAfterReads = 3

        assertThat(target.write(today, new)).isTrue()

        assertThat(folder.names()).containsExactly(today)
        assertThat(folder.contentOf(today)).isEqualTo(new)
    }

    @Test
    fun `an upload the server refuses is a failure, and the previous backup is untouched`() = runTest(dispatcher) {
        folder.put(today, old)
        folder.arrivesAfterReads = null

        assertThat(target.write(today, new)).isFalse()

        assertThat(folder.names()).containsExactly(today)
        assertThat(folder.contentOf(today)).isEqualTo(old)
    }

    @Test
    fun `a local folder is written as before`() = runTest(dispatcher) {
        folder.arrivesAfterReads = 0

        assertThat(target.write(today, new)).isTrue()

        assertThat(folder.names()).containsExactly(today)
        assertThat(folder.contentOf(today)).isEqualTo(new)
    }

    @Test
    fun `a swap that fails does not delete the backup just proven`() = runTest(dispatcher) {
        // The old file is gone by then: deleting the temp as well would leave nothing of today.
        folder.put(today, old)
        folder.arrivesAfterReads = 0
        folder.renameThrows = true

        assertThat(target.write(today, new)).isFalse()

        assertThat(folder.contentOf("tmp-$today")).isEqualTo(new)
    }

    @Test
    fun `rotation deletes the outdated backups and what a killed run left, nothing else`() = runTest(dispatcher) {
        val kept = listOf(
            today,
            "agenda-tech-auto-2026-12-12.atbak",
            "agenda-tech-auto-2026-12-05.atbak",
            "agenda-tech-auto-2026-11-28.atbak",
            "agenda-tech-auto-2026-11-22.atbak",
            "agenda-tech-2020-01-01.atbak",
            "holidays.jpg",
        )
        val outdated = listOf("agenda-tech-auto-2026-11-21.atbak", "tmp-agenda-tech-auto-2026-12-12.atbak")
        (kept + outdated).forEach { folder.put(it, old) }

        assertThat(target.prune(LocalDate.of(2026, 12, 19))).isEqualTo(2)

        assertThat(folder.names()).containsExactlyElementsIn(kept)
    }
}

/** A folder whose files fill up some time after the stream that wrote them was closed. */
private class CloudFolder(private val resolver: ContentResolver) {

    /** How many reads find the file still empty before the upload lands; null when it never does. */
    var arrivesAfterReads: Int? = 0
    var renameThrows = false

    private class Entry(var name: String, var held: ByteArray) {
        var underway: ByteArray? = null
        var reads = 0
    }

    private val entries = mutableListOf<Entry>()

    val document: DocumentFile = mockk {
        every { isDirectory } returns true
        every { canWrite() } returns true
        every { listFiles() } answers { entries.map(::documentOf).toTypedArray() }
        every { findFile(any()) } answers { entries.firstOrNull { it.name == firstArg<String>() }?.let(::documentOf) }
        every { createFile(any(), any()) } answers {
            documentOf(Entry(secondArg(), ByteArray(0)).also { entries += it })
        }
    }

    fun put(name: String, content: ByteArray) {
        entries += Entry(name, content)
    }

    fun names(): List<String> = entries.map { it.name }

    fun contentOf(name: String): ByteArray? = entries.firstOrNull { it.name == name }?.held

    private fun documentOf(entry: Entry): DocumentFile {
        val address: Uri = mockk()
        every { resolver.openOutputStream(address, "wt") } answers {
            object : ByteArrayOutputStream() {
                override fun close() {
                    entry.underway = toByteArray()
                    entry.reads = 0
                    // A folder on the phone: the bytes are there as soon as the stream is closed.
                    if (arrivesAfterReads == 0) entry.held = toByteArray()
                }
            }
        }
        every { resolver.openInputStream(address) } answers {
            val arrival = arrivesAfterReads
            if (arrival != null && entry.reads++ >= arrival) entry.underway?.let { entry.held = it }
            ByteArrayInputStream(entry.held)
        }
        return mockk {
            every { uri } returns address
            every { isFile } returns true
            every { name } answers { entry.name }
            every { delete() } answers { entries.remove(entry) }
            every { renameTo(any()) } answers {
                if (renameThrows) throw IOException("the server went away")
                entry.name = firstArg()
                true
            }
        }
    }
}
