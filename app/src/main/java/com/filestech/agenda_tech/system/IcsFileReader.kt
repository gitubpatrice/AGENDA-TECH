package com.filestech.agenda_tech.system

import android.content.Context
import android.net.Uri
import android.os.CancellationSignal
import com.filestech.agenda_tech.core.di.IoDispatcher
import com.filestech.agenda_tech.core.io.BoundedRead
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.InputStream
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads a calendar file, whether the user picked it or opened it from another app: one reader, so the
 * ceiling cannot be right for one and forgotten for the other.
 *
 * Audit F4 — the ceiling bounds the read itself ([BoundedRead]), instead of trusting the size the document
 * provider declares. Asking first failed three ways: `openFileDescriptor` returning null skipped the check
 * and read whatever came, a provider reporting a small size then serving gigabytes passed it, and a
 * provider that honestly does not know reports `-1`, which the check refused — turning a legitimate file
 * into "import failed". One correction covers all three, because none of them is about the size: they are
 * about who is asked.
 *
 * **The other app may never answer, or send a file that never ends.** A blocking read ignores the
 * cancellation of its coroutine, and some sixty of them would leave no thread to the database, which shares
 * the same pool. So the reads have a few threads of their own, a limit in time, and the file is closed under
 * the read when the user leaves or the time is up (security review, 2027-01-02).
 */
@Singleton
class IcsFileReader @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher io: CoroutineDispatcher,
) {
    private val readers = CoroutineScope(SupervisorJob() + io.limitedParallelism(PARALLEL_READS))

    /** The text of [uri]; throws when it cannot be read, is over the ceiling or takes too long. */
    suspend fun read(uri: Uri): String = withTimeoutOrNull(MAX_READ_MILLIS) {
        suspendCancellableCoroutine { waiting ->
            val stream = AtomicReference<InputStream>()
            val signal = CancellationSignal()
            waiting.invokeOnCancellation {
                // Both may reach into the other app, and neither has anything left to tell.
                runCatching { signal.cancel() }
                runCatching { stream.get()?.close() }
            }
            readers.launch { waiting.resumeWith(runCatching { readNow(uri, signal, stream) }) }
        }
    } ?: error("ics file took too long")

    private fun readNow(uri: Uri, signal: CancellationSignal, opened: AtomicReference<InputStream>): String {
        signal.throwIfCanceled()
        val stream = context.contentResolver.openAssetFileDescriptor(uri, "r", signal)?.createInputStream()
            ?: error("no input stream")
        opened.set(stream)
        // Two distinct refusals, kept distinct: an unreadable pick and a file over the ceiling are different
        // things to diagnose, and folding them into one elvis would have made "too large" report itself as
        // "no input stream".
        val bytes = stream.use {
            signal.throwIfCanceled()
            BoundedRead.readAtMost(it, MAX_ICS_BYTES)
        } ?: error("ics file exceeds $MAX_ICS_BYTES bytes")
        return bytes.toString(Charsets.UTF_8)
    }

    private companion object {
        // A personal agenda export is a few KB; 5 MB is a generous ceiling that blocks a DoS file.
        const val MAX_ICS_BYTES = 5L * 1024 * 1024

        /** Long enough for a file the other app has to download first. */
        const val MAX_READ_MILLIS = 120_000L
        const val PARALLEL_READS = 4
    }
}
