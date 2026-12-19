package com.filestech.agenda_tech.security

import android.view.ContextThemeWrapper
import androidx.appcompat.app.AlertDialog
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.filestech.agenda_tech.R
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The theme of the activity must be able to show the fingerprint dialog of androidx.biometric.
 *
 * Where the system has no such dialog (Android 8, and some phones above it), the library shows its own:
 * an AppCompat one, which refuses any theme that is not AppCompat. Ours is not, so an app locked by a
 * fingerprint died at every start (seen on Android 8, 2026-12-19). The dialog is built here the way the
 * library builds it, which fails on every version of Android and not only where the library needs it.
 */
@RunWith(AndroidJUnit4::class)
class FingerprintDialogThemeTest {

    @Test
    fun theActivityThemeCanShowTheLibrarysOwnDialog() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        var refusal: Throwable? = null

        instrumentation.runOnMainSync {
            val activity = ContextThemeWrapper(instrumentation.targetContext, R.style.Theme_AgendaTech)
            // Dialog.create() builds the content, which is where the theme is checked, and opens no window.
            refusal = runCatching {
                AlertDialog.Builder(activity).setMessage("fingerprint").create().create()
            }.exceptionOrNull()
        }

        assertThat(refusal).isNull()
    }
}
