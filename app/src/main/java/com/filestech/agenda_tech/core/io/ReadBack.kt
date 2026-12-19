package com.filestech.agenda_tech.core.io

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

    /**
     * Reads the file through [open] until it holds [expected], giving up after [PAUSES_MILLIS].
     *
     * The answer is that of the last read. [open] may throw or return null: a provider whose file is
     * still being uploaded is allowed to refuse it, so that is a reason to ask again, not to stop.
     */
    suspend fun ask(expected: ByteArray, open: () -> InputStream?): Answer {
        var answer = Answer.UNREADABLE
        for (pause in PAUSES_MILLIS) {
            delay(pause)
            answer = readOnce(expected, open)
            if (answer == Answer.SAME) break
        }
        return answer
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
