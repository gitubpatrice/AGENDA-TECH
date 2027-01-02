package com.filestech.agenda_tech.system

import android.content.ContentProvider
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CopyOnWriteArrayList

/** The source of a calendar file is another app, which may never answer. */
@RunWith(AndroidJUnit4::class)
class IcsFileReaderTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    /** `/text` gives a file that ends; any other path, a pipe nobody writes to nor closes. */
    private class Source : ContentProvider() {
        val writers = CopyOnWriteArrayList<ParcelFileDescriptor>()

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            val (reader, writer) = ParcelFileDescriptor.createPipe()
            if (uri.path == "/text") {
                ParcelFileDescriptor.AutoCloseOutputStream(writer).use { it.write("BEGIN:VCALENDAR".toByteArray()) }
            } else {
                writers += writer
            }
            return reader
        }

        override fun onCreate() = true
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?) = 0
        override fun query(uri: Uri, columns: Array<String>?, s: String?, args: Array<String>?, order: String?): Cursor? = null
    }

    private val source = Source().apply {
        attachInfo(context, ProviderInfo().apply { authority = AUTHORITY; exported = true })
    }

    private val reader = IcsFileReader(
        object : ContextWrapper(context) {
            override fun getContentResolver(): ContentResolver = ContentResolver.wrap(source)
        },
        Dispatchers.IO,
    )

    @Test
    fun aFileIsReadWhole() {
        runBlocking { assertThat(reader.read(Uri.parse("content://$AUTHORITY/text"))).isEqualTo("BEGIN:VCALENDAR") }
    }

    /** More of them than the reader has threads: leaving each screen has to give its thread back. */
    @Test
    fun filesThatNeverEndAreLetGoWhenTheUserLeaves() {
        runBlocking {
            withTimeout(TIMEOUT) {
                repeat(READS) { index ->
                    val waiting = launch { reader.read(Uri.parse("content://$AUTHORITY/endless")) }
                    while (source.writers.size <= index) delay(10)
                    // Long enough to be blocked in the read itself.
                    delay(50)
                    waiting.cancel()
                    waiting.join()
                }
                assertThat(reader.read(Uri.parse("content://$AUTHORITY/text"))).isEqualTo("BEGIN:VCALENDAR")
            }
        }
    }

    private companion object {
        const val AUTHORITY = "com.filestech.agenda_tech.test.source"
        const val READS = 6
        const val TIMEOUT = 20_000L
    }
}
