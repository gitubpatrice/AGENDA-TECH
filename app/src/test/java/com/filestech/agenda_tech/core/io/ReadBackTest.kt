package com.filestech.agenda_tech.core.io

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.IOException

/**
 * The proof a backup is asked for. What matters is which way it errs: saying "same" about a file that
 * does not hold the backup costs the user their previous one, so every doubt must come out otherwise.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ReadBackTest {

    private val backup = ByteArray(200_000) { (it % 251).toByte() }

    private fun stream(bytes: ByteArray) = ByteArrayInputStream(bytes)

    @Test
    fun `a file that already holds the bytes answers at once`() = runTest {
        // The local folder, which is nearly everybody: the check must cost it no wait.
        val answer = ReadBack.ask(backup) { stream(backup) }

        assertThat(answer).isEqualTo(ReadBack.Answer.SAME)
        assertThat(currentTime).isEqualTo(0)
    }

    @Test
    fun `a file whose bytes arrive late is waited for`() = runTest {
        var reads = 0

        val answer = ReadBack.ask(backup) { stream(if (++reads < 4) ByteArray(0) else backup) }

        assertThat(answer).isEqualTo(ReadBack.Answer.SAME)
        assertThat(reads).isEqualTo(4)
    }

    @Test
    fun `a file that stays empty is never taken for the backup, and the wait ends`() = runTest {
        val answer = ReadBack.ask(backup) { stream(ByteArray(0)) }

        assertThat(answer).isEqualTo(ReadBack.Answer.DIFFERENT)
        assertThat(currentTime).isLessThan(60_000)
    }

    @Test
    fun `a part, a longer file and a single changed byte are all different`() = runTest {
        val changed = backup.copyOf().also { it[it.lastIndex] = (it.last() + 1).toByte() }

        listOf(backup.copyOf(backup.size - 1), backup + 0, changed).forEach { held ->
            assertThat(ReadBack.ask(backup) { stream(held) }).isEqualTo(ReadBack.Answer.DIFFERENT)
        }
    }

    @Test
    fun `a provider that refuses to read is asked again, then reported as unreadable`() = runTest {
        var reads = 0
        val late = ReadBack.ask(backup) { if (++reads < 3) throw IOException("busy") else stream(backup) }
        val never = ReadBack.ask(backup) { error("an undocumented runtime exception") }
        val nothing = ReadBack.ask(backup) { null }

        assertThat(late).isEqualTo(ReadBack.Answer.SAME)
        assertThat(never).isEqualTo(ReadBack.Answer.UNREADABLE)
        assertThat(nothing).isEqualTo(ReadBack.Answer.UNREADABLE)
    }
}
