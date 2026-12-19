package com.filestech.agenda_tech.data.backup

import android.content.ContentResolver
import android.content.Context
import android.content.UriPermission
import android.database.ContentObserver
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import com.filestech.agenda_tech.domain.backup.StoredFile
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

/**
 * The automatic backup written into a folder that lives on a server.
 *
 * The folder below behaves like the two measured on 2026-12-19: closing the stream returns at once, the
 * bytes reach the server later — under the name the file had when it was opened — or never, and nobody is
 * told. DAVx5 answers a read with what the server holds; Nextcloud's app, with its own copy.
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

    private val morning = "agenda-tech-auto-2026-12-19-081500.atbak"
    private val tonight = "agenda-tech-auto-2026-12-19-193000.atbak"
    private val old = "the good backup of this morning".toByteArray()
    private val new = "the good backup of tonight".toByteArray()

    @BeforeEach
    fun setUp() {
        val tree: Uri = mockk()
        mockkStatic(Uri::class, DocumentFile::class, DocumentsContract::class)
        every { Uri.parse("content://tree/cloud") } returns tree
        every { DocumentFile.fromTreeUri(context, tree) } returns folder.document
        every { resolver.persistedUriPermissions } returns listOf(
            mockk<UriPermission> {
                every { uri } returns tree
                every { isWritePermission } returns true
            },
        )
        folder.plugIntoDocumentsContract()
    }

    @AfterEach
    fun tearDown() = unmockkAll()

    @Test
    fun `a slow upload still ends with a whole backup, next to the one before`() = runTest(dispatcher) {
        folder.put(morning, old)
        folder.arrivesAfterAsking = 3

        assertThat(target.write(tonight, new)).isTrue()

        assertThat(folder.names()).containsExactly(morning, tonight)
        assertThat(folder.contentOf(tonight)).isEqualTo(new)
    }

    @Test
    fun `an app that sends the content later sends it to the backup's own name`() = runTest(dispatcher) {
        // Nextcloud, 2026-12-19: written as "tmp-…" and renamed, the backup stayed empty on the server.
        // Opened before the app had taken note of it, its content was replaced by that of the server.
        folder.readsItsOwnCopy = true
        folder.takesNoteAfterAsking = 2
        folder.arrivesAfterAsking = null

        assertThat(target.write(tonight, new)).isTrue()
        folder.sendWhatWaits()

        assertThat(folder.names()).containsExactly(tonight)
        assertThat(folder.contentOf(tonight)).isEqualTo(new)
    }

    @Test
    fun `an upload the server refuses is a failure, and the backup before is untouched`() = runTest(dispatcher) {
        folder.put(morning, old)
        folder.arrivesAfterAsking = null

        assertThat(target.write(tonight, new)).isFalse()

        assertThat(folder.names()).containsExactly(morning)
        assertThat(folder.contentOf(morning)).isEqualTo(old)
    }

    @Test
    fun `a folder on the phone is written at once`() = runTest(dispatcher) {
        assertThat(target.write(tonight, new)).isTrue()

        assertThat(folder.contentOf(tonight)).isEqualTo(new)
        assertThat(testScheduler.currentTime).isEqualTo(0)
    }

    @Test
    fun `the list tells an empty file from one whose size is not known, and leaves folders out`() =
        runTest(dispatcher) {
            folder.put(morning, old)
            folder.put(tonight, ByteArray(0))
            folder.put("photo.jpg", old, sizeKnown = false)
            folder.putFolder("agenda-tech-auto-2026-12-18.atbak")

            assertThat(target.files()).containsExactly(
                StoredFile(morning, old.size.toLong()),
                StoredFile(tonight, 0),
                StoredFile("photo.jpg", null),
            )
        }

    @Test
    fun `a list still being asked of the server is not taken for an answer`() = runTest(dispatcher) {
        folder.put(morning, ByteArray(0))
        folder.remembersOnly = true
        // The server knows better, and says so while somebody is waiting.
        folder.newsWhileWaiting = { folder.put(morning, old) }

        assertThat(target.files()).containsExactly(StoredFile(morning, old.size.toLong()))
        assertThat(folder.closedBeforeTheNews).isFalse()
    }

    @Test
    fun `a server that never answers leaves the list unknown`() = runTest(dispatcher) {
        folder.put(morning, old)
        folder.remembersOnly = true

        assertThat(target.files()).isNull()
        assertThat(target.delete(setOf(morning))).isEqualTo(0)
        assertThat(folder.names()).containsExactly(morning)
    }

    @Test
    fun `a folder that cannot be listed is unknown, not empty`() = runTest(dispatcher) {
        folder.listingThrows = true

        assertThat(target.files()).isNull()
    }

    @Test
    fun `only the files named are deleted, and one that refuses does not stop the others`() = runTest(dispatcher) {
        listOf("stuck.atbak", morning, tonight, "photo.jpg").forEach { folder.put(it, old) }
        folder.refusesToDelete = "stuck.atbak"

        assertThat(target.delete(setOf("stuck.atbak", morning, tonight))).isEqualTo(2)

        assertThat(folder.names()).containsExactly("stuck.atbak", "photo.jpg")
    }
}

/** A folder whose files fill up some time after the stream that wrote them was closed. */
private class CloudFolder(private val resolver: ContentResolver) {

    /** How many times the file is asked about before the upload lands; null when it never does. */
    var arrivesAfterAsking: Int? = 0

    /** The app keeps what it was given and reads that back, whatever the server holds. */
    var readsItsOwnCopy = false

    /**
     * How many times its size is asked before the app has taken note of what was written. Opened earlier,
     * the file is downloaded from the server, over the copy waiting to be sent.
     */
    var takesNoteAfterAsking = 0

    /** The list is what the app remembers, until [newsWhileWaiting] brings the server's. */
    var remembersOnly = false
    var newsWhileWaiting: (() -> Unit)? = null
    var closedBeforeTheNews = false
        private set
    var listingThrows = false
    var refusesToDelete: String? = null

    private class Entry(
        var name: String,
        var held: ByteArray,
        val sizeKnown: Boolean = true,
        val isFolder: Boolean = false,
    ) {
        val address: Uri = mockk()
        var copy: ByteArray? = null
        var asked = 0
    }

    private val entries = mutableListOf<Entry>()

    /** What was written, under the name it was opened with: a rename does not change where it goes. */
    private val waiting = mutableMapOf<String, ByteArray>()

    private val root: Uri = mockk()
    private val children: Uri = mockk()

    val document: DocumentFile = mockk {
        every { uri } returns root
        every { isDirectory } returns true
        every { canWrite() } returns true
        every { createFile(any(), any()) } answers {
            documentOf(Entry(secondArg(), ByteArray(0)).also { entries += it })
        }
    }

    fun plugIntoDocumentsContract() {
        every { DocumentsContract.getDocumentId(root) } returns "root"
        every { DocumentsContract.buildChildDocumentsUriUsingTree(root, "root") } returns children
        every { DocumentsContract.buildDocumentUriUsingTree(root, any()) } answers {
            entries.first { it.name == secondArg() }.address
        }
        every { DocumentsContract.deleteDocument(resolver, any()) } answers {
            val entry = entries.first { it.address == secondArg<Uri>() }
            check(entry.name != refusesToDelete) { "the server refuses" }
            entries.remove(entry)
        }
        every { resolver.query(children, any(), null, null, null) } answers {
            check(!listingThrows) { "the app of the folder was uninstalled" }
            cursorOver(entries.toList(), loading = remembersOnly)
        }
    }

    fun put(name: String, content: ByteArray, sizeKnown: Boolean = true) {
        entries.removeAll { it.name == name }
        entries += Entry(name, content, sizeKnown)
    }

    fun putFolder(name: String) {
        entries += Entry(name, ByteArray(0), isFolder = true)
    }

    fun names(): List<String> = entries.map { it.name }

    fun contentOf(name: String): ByteArray? = entries.firstOrNull { it.name == name }?.held

    fun sendWhatWaits() = waiting.forEach { (name, bytes) -> put(name, bytes) }

    private fun documentOf(entry: Entry): DocumentFile {
        every { resolver.openOutputStream(entry.address, "wt") } answers {
            val sentTo = entry.name
            object : ByteArrayOutputStream() {
                override fun close() {
                    waiting[sentTo] = toByteArray()
                    entry.copy = toByteArray()
                    entry.asked = 0
                    // A folder on the phone: the bytes are there as soon as the stream is closed.
                    if (arrivesAfterAsking == 0) entry.held = toByteArray()
                }
            }
        }
        every { resolver.query(entry.address, any(), null, null, null) } answers {
            timePasses(entry)
            val size = (entry.copy.takeIf { readsItsOwnCopy && hasTakenNote(entry) } ?: entry.held).size
            mockk {
                every { getColumnIndex(OpenableColumns.SIZE) } returns 0
                every { moveToFirst() } returns true
                every { isNull(0) } returns false
                every { getLong(0) } returns size.toLong()
                every { close() } answers { }
            }
        }
        every { resolver.openInputStream(entry.address) } answers {
            if (readsItsOwnCopy && !hasTakenNote(entry)) {
                entry.copy = entry.held
                waiting[entry.name] = entry.held
            }
            timePasses(entry)
            ByteArrayInputStream(entry.copy.takeIf { readsItsOwnCopy } ?: entry.held)
        }
        return mockk {
            every { uri } returns entry.address
            every { delete() } answers { entries.remove(entry) }
            every { renameTo(any()) } answers {
                entry.name = firstArg()
                true
            }
        }
    }

    private fun timePasses(entry: Entry) {
        entry.asked++
        val arrival = arrivesAfterAsking
        if (arrival != null && entry.asked > arrival) entry.copy?.let { entry.held = it }
    }

    private fun hasTakenNote(entry: Entry) = entry.asked > takesNoteAfterAsking

    private fun cursorOver(rows: List<Entry>, loading: Boolean): Cursor {
        var at = -1
        return mockk {
            every { extras } returns mockk<Bundle> {
                every { getBoolean(DocumentsContract.EXTRA_LOADING) } returns loading
            }
            every { getColumnIndexOrThrow(Document.COLUMN_DOCUMENT_ID) } returns ID
            every { getColumnIndexOrThrow(Document.COLUMN_DISPLAY_NAME) } returns NAME
            every { getColumnIndex(Document.COLUMN_MIME_TYPE) } returns TYPE
            every { getColumnIndex(Document.COLUMN_SIZE) } returns SIZE
            every { moveToNext() } answers { ++at < rows.size }
            every { getString(ID) } answers { rows[at].name }
            every { getString(NAME) } answers { rows[at].name }
            every { getString(TYPE) } answers {
                if (rows[at].isFolder) Document.MIME_TYPE_DIR else "application/octet-stream"
            }
            every { isNull(SIZE) } answers { !rows[at].sizeKnown }
            every { getLong(SIZE) } answers { rows[at].held.size.toLong() }
            every { registerContentObserver(any()) } answers {
                newsWhileWaiting?.let { news ->
                    news()
                    remembersOnly = false
                    newsWhileWaiting = null
                    firstArg<ContentObserver>().onChange(false)
                }
            }
            every { unregisterContentObserver(any()) } answers { }
            every { close() } answers { if (loading && newsWhileWaiting != null) closedBeforeTheNews = true }
        }
    }

    private companion object {
        const val ID = 0
        const val NAME = 1
        const val TYPE = 2
        const val SIZE = 3
    }
}
