package com.filestech.agenda_tech.data.backup

import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.database.Cursor
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import com.filestech.agenda_tech.core.di.IoDispatcher
import com.filestech.agenda_tech.core.io.ReadBack
import com.filestech.agenda_tech.domain.backup.AutoBackupTarget
import com.filestech.agenda_tech.domain.backup.StoredFile
import com.filestech.agenda_tech.domain.repository.SettingsRepository
import com.filestech.agenda_tech.domain.usecase.ExportBackupUseCase
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Writes automatic backups into the folder the user picked, through the Storage Access Framework.
 *
 * The app declares no storage permission. Its entire access is the tree URI the system picker handed
 * back, persisted with [android.content.ContentResolver.takePersistableUriPermission] — a grant the
 * user can withdraw from Settings › Apps at any moment, and which also dies if the folder is on a
 * removed SD card. Every operation therefore re-checks instead of assuming, and reports failure
 * rather than throwing: this runs with nobody watching.
 */
@Singleton
class SafAutoBackupTarget @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    @IoDispatcher private val io: CoroutineDispatcher,
) : AutoBackupTarget {

    override suspend fun isWritable(): Boolean = withContext(io) { folder() != null }

    override suspend fun folderName(): String? = withContext(io) { folder()?.name }

    /**
     * Writes a file of its own and reads it back. Nothing that was there before is touched.
     *
     * Two older ways of doing it lost backups. Deleting the previous file first loses a good one any time
     * the second half fails: the card comes out, the grant is withdrawn, the provider errors (review of
     * 2026-08-31). Writing beside it and then taking its place by renaming, which replaced that, empties
     * the new one on a server whose app sends the content later (see [AutoBackupTarget.write]). A name no
     * other run uses needs neither.
     *
     * "Written" is asked of the file itself ([ReadBack]), never deduced from a stream that closed without
     * complaint: in a folder that lives on a server, the upload only starts about then.
     *
     * A file that did not read back is deleted. One left half-written by a run the system killed stays
     * under a real name; the Worker runs again and writes the next one, and rotation keeps one per day.
     */
    override suspend fun write(fileName: String, bytes: ByteArray): Boolean = withContext(io) {
        val folder = folder() ?: return@withContext false
        val file = runCatching { folder.createFile(ExportBackupUseCase.MIME_TYPE, fileName) }.getOrElse {
            Timber.e(it, "AutoBackup: could not create %s", fileName)
            null
        } ?: return@withContext false

        val streamed = runCatching {
            context.contentResolver.openOutputStream(file.uri, "wt")?.use { out ->
                out.write(bytes)
                out.flush()
                true
            } ?: false
        }.getOrElse {
            Timber.e(it, "AutoBackup: writing %s failed", fileName)
            false
        }

        val arrived = streamed &&
            ReadBack.ask(bytes, context.contentResolver, file.uri) == ReadBack.Answer.SAME
        if (!arrived) {
            if (streamed) Timber.e("AutoBackup: %s did not read back as written", fileName)
            runCatching { file.delete() }
        }
        arrived
    }

    override suspend fun files(): List<StoredFile>? = withContext(io) { listing()?.map { it.file } }

    override suspend fun delete(names: Set<String>): Int = withContext(io) {
        if (names.isEmpty()) return@withContext 0
        listing().orEmpty()
            .filter { it.file.name in names }
            .distinctBy { it.file.name }
            .count { listed ->
                runCatching { DocumentsContract.deleteDocument(context.contentResolver, listed.uri) }.getOrElse {
                    Timber.e(it, "AutoBackup: could not delete %s", listed.file.name)
                    false
                }
            }
    }

    private class Listed(val uri: Uri, val file: StoredFile)

    /**
     * What the folder holds, or null when that is not known for sure.
     *
     * A folder that lives on a server answers at once with what it remembers, says so with
     * [DocumentsContract.EXTRA_LOADING], and asks the server in the meantime. The question is then asked
     * again, until the answer is not a memory any more.
     *
     * [DocumentFile.listFiles] hides that flag, and [DocumentFile.length] turns an unknown size into 0:
     * hence the query itself.
     */
    private suspend fun listing(): List<Listed>? = try {
        folder()?.uri?.let { folder ->
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(
                folder,
                DocumentsContract.getDocumentId(folder),
            )
            var listed: List<Listed>? = null
            var attempts = 0
            while (listed == null && attempts < LISTING_ATTEMPTS) {
                attempts++
                listed = context.contentResolver.query(children, COLUMNS, null, null, null)?.use { cursor ->
                    if (cursor.extras.getBoolean(DocumentsContract.EXTRA_LOADING)) {
                        awaitNews(cursor)
                        null
                    } else {
                        rows(cursor, folder)
                    }
                }
            }
            listed
        }
    } catch (e: Exception) {
        // Whatever an arbitrary provider throws. Being cancelled is not an answer of the folder's.
        currentCoroutineContext().ensureActive()
        Timber.e(e, "AutoBackup: the folder could not be listed")
        null
    }

    /**
     * Waits until the provider says the list has changed, or [LISTING_PATIENCE_MILLIS] have passed.
     *
     * [cursor] must stay open meanwhile: closing it tells the provider that nobody is waiting any more,
     * and Nextcloud's then gives up asking its server.
     */
    private suspend fun awaitNews(cursor: Cursor) {
        val news = CompletableDeferred<Unit>()
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) {
                news.complete(Unit)
            }
        }
        cursor.registerContentObserver(observer)
        try {
            withTimeoutOrNull(LISTING_PATIENCE_MILLIS) { news.await() }
        } finally {
            cursor.unregisterContentObserver(observer)
        }
    }

    private fun rows(cursor: Cursor, folder: Uri): List<Listed> {
        // By name and not by rank: a provider may return its own columns instead of the ones asked for.
        val id = cursor.getColumnIndexOrThrow(Document.COLUMN_DOCUMENT_ID)
        val name = cursor.getColumnIndexOrThrow(Document.COLUMN_DISPLAY_NAME)
        val type = cursor.getColumnIndex(Document.COLUMN_MIME_TYPE)
        val size = cursor.getColumnIndex(Document.COLUMN_SIZE)
        return buildList {
            while (cursor.moveToNext()) {
                if (type >= 0 && cursor.getString(type) == Document.MIME_TYPE_DIR) continue
                add(
                    Listed(
                        uri = DocumentsContract.buildDocumentUriUsingTree(folder, cursor.getString(id)),
                        file = StoredFile(
                            name = cursor.getString(name).orEmpty(),
                            size = if (size < 0 || cursor.isNull(size)) null else cursor.getLong(size),
                        ),
                    ),
                )
            }
        }
    }

    /**
     * The chosen folder, or null when it cannot be written right now.
     *
     * Checks the persisted grant explicitly rather than relying on [DocumentFile.canWrite] alone:
     * once the user revokes it, the resolver still builds a `DocumentFile` and only the eventual
     * `openOutputStream` throws — too late, and inside the write path.
     */
    private suspend fun folder(): DocumentFile? {
        val uriString = settingsRepository.current().autoBackupFolderUri ?: return null
        val uri = runCatching { uriString.toUri() }.getOrNull() ?: return null
        val held = context.contentResolver.persistedUriPermissions.any {
            it.uri == uri && it.isWritePermission
        }
        if (!held) {
            Timber.w("AutoBackup: the folder grant is gone")
            return null
        }
        return runCatching { DocumentFile.fromTreeUri(context, uri) }
            .getOrNull()
            ?.takeIf { it.isDirectory && it.canWrite() }
    }

    companion object {
        /** Flags to pass to `takePersistableUriPermission` when the user picks the folder. */
        const val PERSIST_FLAGS = Intent.FLAG_GRANT_READ_URI_PERMISSION or
            Intent.FLAG_GRANT_WRITE_URI_PERMISSION

        private val COLUMNS = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE,
        )

        /** Asked three times, the two waits in between cover a slow server; somebody may be watching. */
        private const val LISTING_ATTEMPTS = 3
        private const val LISTING_PATIENCE_MILLIS = 8_000L
    }
}
