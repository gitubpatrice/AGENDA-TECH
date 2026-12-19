package com.filestech.agenda_tech.core.io

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.delay
import timber.log.Timber
import java.io.InputStream

/**
 * Asks a file just written what it holds, instead of trusting the stream it was written through.
 *
 * ## Why closing the stream proves nothing
 *
 * Behind a folder the user picked there may be a cloud. Its provider hands over a pipe: `write()` and
 * `close()` return once the bytes are in the pipe, and the upload happens afterwards, in the provider's
 * own process. An upload still under way, or refused by a full server, looks exactly like a finished
 * one — no exception, no return value. Measured on 2026-12-19 with DAVx5 and a WebDAV server: from
 * 0.3 s of latency on, the automatic backup was renamed into place before its bytes had arrived, was
 * left 0 bytes long, and was reported as done — while the previous good one had just been deleted.
 *
 * Only the file can answer, so it is read back and compared. A local folder answers on the first read,
 * with no wait at all.
 *
 * ## Why its size is asked first
 *
 * Opening is not harmless. Nextcloud's app takes note of what was written a moment after the stream is
 * closed; a file opened in that moment is one it thinks it does not have, so it downloads it — still empty
 * on the server — over the bytes waiting to be sent, and then sends that. Seen on 2026-12-19, 3 ms after
 * the close: the check itself destroyed the backup it was checking. Asking for the size has no such effect,
 * and the right size means the provider has taken note.
 */
object ReadBack {

    enum class Answer {
        /** The file holds exactly the bytes that were written. */
        SAME,

        /** The file could be read, and holds something else: nothing, a part, or an older content. */
        DIFFERENT,

        /** The file could not be read at all, so nothing is known about it. */
        UNREADABLE,
    }

    /**
     * The pauses before each read, about half a minute in all: what a slow mobile link needs to take the
     * tail of a backup, and what somebody watching "Back up now" can still be asked to wait.
     */
    private val PAUSES_MILLIS = longArrayOf(0, 250, 500, 1_000, 2_000, 4_000, 8_000, 15_000)

    /** Asks the document at [uri], just written through this resolver, whether it holds [expected]. */
    suspend fun ask(expected: ByteArray, resolver: ContentResolver, uri: Uri): Answer =
        ask(expected, size = { resolver.sizeOf(uri) }, open = { resolver.openInputStream(uri) })

    /**
     * Reads the file through [open] until it holds [expected], giving up after [PAUSES_MILLIS].
     *
     * It is not opened while [size] is another one — null is a provider that does not know, which is no
     * reason to wait. The last time, it is opened all the same: a size can be out of date, and by then
     * nothing is in the middle of being written.
     *
     * The answer is that of the last read. [open] may throw or return null: a provider whose file is
     * still being uploaded is allowed to refuse it, so that is a reason to ask again, not to stop.
     */
    suspend fun ask(expected: ByteArray, size: () -> Long?, open: () -> InputStream?): Answer {
        var answer = Answer.UNREADABLE
        PAUSES_MILLIS.forEachIndexed { attempt, pause ->
            delay(pause)
            val held = runCatching(size).getOrNull()
            if (held == null || held == expected.size.toLong() || attempt == PAUSES_MILLIS.lastIndex) {
                answer = readOnce(expected, open)
            }
            if (answer == Answer.SAME) return answer
        }
        return answer
    }

    private fun ContentResolver.sizeOf(uri: Uri): Long? =
        query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            val column = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (column >= 0 && cursor.moveToFirst() && !cursor.isNull(column)) cursor.getLong(column) else null
        }

    private fun readOnce(expected: ByteArray, open: () -> InputStream?): Answer = try {
        // The ceiling is the size expected: a longer file comes back as null, which is not the same.
        open()?.use { input ->
            val held = BoundedRead.readAtMost(input, expected.size.toLong())
            if (held != null && held.contentEquals(expected)) Answer.SAME else Answer.DIFFERENT
        } ?: Answer.UNREADABLE
    } catch (e: Exception) {
        // Whatever an arbitrary provider throws, undocumented runtime exceptions included.
        Timber.d(e, "ReadBack: not readable yet")
        Answer.UNREADABLE
    }
}
