package com.filestech.agenda_tech.ui.util

import android.content.ActivityNotFoundException
import androidx.activity.compose.ManagedActivityResultLauncher
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test

/**
 * A phone with no app to pick a file — its "Files" app disabled, which was enough on 2026-12-19 for
 * "Import .ics" to close the app — is an answer like another, and must leave the lock as it was.
 */
class AppResultLauncherWithNoAppTest {

    private val platform = mockk<ManagedActivityResultLauncher<Unit, Unit>>()
    private var passes = 0
    private var refusals = 0

    private fun launcher(sparesLock: Boolean = true) =
        AppResultLauncher(platform, { passes++ }, sparesLock, onNoApp = { refusals++ })

    @Test
    fun `no app to answer is reported, and gives no pass to the lock`() {
        every { platform.launch(Unit) } throws ActivityNotFoundException()

        launcher().launch(Unit)

        assertThat(refusals).isEqualTo(1)
        assertThat(passes).isEqualTo(0)
    }

    @Test
    fun `an app that answers gives its pass to the lock, once`() {
        every { platform.launch(Unit) } returns Unit

        launcher().launch(Unit)

        assertThat(refusals).isEqualTo(0)
        assertThat(passes).isEqualTo(1)
    }

    @Test
    fun `what must not spare the lock gives no pass`() {
        every { platform.launch(Unit) } returns Unit

        launcher(sparesLock = false).launch(Unit)

        assertThat(passes).isEqualTo(0)
    }
}
