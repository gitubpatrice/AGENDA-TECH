package com.filestech.agenda_tech.core.io

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream

/**
 * The proof a backup is asked for. What matters is which way it errs: saying "same" about a file that
 * does not hold the backup costs the user their previous one, so every doubt must come out otherwise.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ReadBackTest {

    private val backup = ByteArray(200_000) { (it % 251).toByte() }

    private fun stream(bytes: ByteArray) = ByteArrayInputStream(bytes)

    /** A provider that does not know the sizes: only the content counts. */
    private suspend fun ask(open: () -> InputStream?) = ReadBack.ask(backup, size = { null }, open = open)

    @Test
    fun `a file that already holds the bytes answers at once`() = runTest {
        // The local folder, which is nearly everybody: the check must cost it no wait.
        val answer = ask { stream(backup) }

        assertThat(answer).isEqualTo(ReadBack.Answer.SAME)
        assertThat(currentTime).isEqualTo(0)
    }

    @Test
    fun `a file whose bytes arrive late is waited for`() = runTest {
        var reads = 0

        val answer = ask { stream(if (++reads < 4) ByteArray(0) else backup) }

        assertThat(answer).isEqualTo(ReadBack.Answer.SAME)
        assertThat(reads).isEqualTo(4)
    }

    @Test
    fun `a file that stays empty is never taken for the backup, and the wait ends`() = runTest {
        val answer = ask { stream(ByteArray(0)) }

        assertThat(answer).isEqualTo(ReadBack.Answer.DIFFERENT)
        assertThat(currentTime).isLessThan(60_000)
    }

    @Test
    fun `a part, a longer file and a single changed byte are all different`() = runTest {
        val changed = backup.copyOf().also { it[it.lastIndex] = (it.last() + 1).toByte() }

        listOf(backup.copyOf(backup.size - 1), backup + 0, changed).forEach { held ->
            assertThat(ask { stream(held) }).isEqualTo(ReadBack.Answer.DIFFERENT)
        }
    }

    @Test
    fun `a provider that refuses to read is asked again, then reported as unreadable`() = runTest {
        var reads = 0
        val late = ask { if (++reads < 3) throw IOException("busy") else stream(backup) }
        val never = ask { error("an undocumented runtime exception") }
        val nothing = ask { null }

        assertThat(late).isEqualTo(ReadBack.Answer.SAME)
        assertThat(never).isEqualTo(ReadBack.Answer.UNREADABLE)
        assertThat(nothing).isEqualTo(ReadBack.Answer.UNREADABLE)
    }

    @Test
    fun `a file is not opened before its size is the one written`() = runTest {
        // Nextcloud: opened too early, the file is downloaded — empty — over the bytes waiting to be sent.
        var sizeAsked = 0
        var openedTooEarly = false

        val answer = ReadBack.ask(
            expected = backup,
            size = { if (++sizeAsked < 3) 0L else backup.size.toLong() },
            open = {
                if (sizeAsked < 3) openedTooEarly = true
                stream(backup)
            },
        )

        assertThat(answer).isEqualTo(ReadBack.Answer.SAME)
        assertThat(openedTooEarly).isFalse()
    }

    @Test
    fun `a size that never follows does not condemn a good file, nor save a bad one`() = runTest {
        var opened = 0
        val good = ReadBack.ask(backup, size = { 0L }, open = { opened++; stream(backup) })
        val bad = ReadBack.ask(backup, size = { 0L }, open = { stream(ByteArray(0)) })
        val unknown = ReadBack.ask(backup, size = { error("no such column") }, open = { stream(backup) })

        assertThat(good).isEqualTo(ReadBack.Answer.SAME)
        assertThat(opened).isEqualTo(1)
        assertThat(bad).isEqualTo(ReadBack.Answer.DIFFERENT)
        assertThat(unknown).isEqualTo(ReadBack.Answer.SAME)
    }

    @Test
    fun `the right size is not enough`() = runTest {
        val answer = ReadBack.ask(backup, size = { backup.size.toLong() }, open = { stream(ByteArray(backup.size)) })

        assertThat(answer).isEqualTo(ReadBack.Answer.DIFFERENT)
    }
}
