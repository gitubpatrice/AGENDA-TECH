package com.filestech.agenda_tech.ui.util

import android.app.Activity
import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import com.filestech.agenda_tech.R
import timber.log.Timber

/**
 * Told when the app is about to open another activity for a result, so that activity does not lock
 * the app behind the user's back. `MainActivity` provides the real one
 * ([com.filestech.agenda_tech.security.PickerRelockPolicy]).
 */
fun interface ExternalActivityGuard {
    fun onExternalActivityLaunched()
}

/**
 * The default does nothing, which means **the lock still happens**: a screen composed outside
 * `MainActivity` (a preview, a test) fails closed, never open.
 */
val LocalExternalActivityGuard = staticCompositionLocalOf { ExternalActivityGuard { } }

/**
 * Same `launch` as the platform launcher, with the guard told — unless [sparesLock] is false.
 *
 * Told after, not before: a stop can only follow once `launch` has returned, and a launch no app answers
 * must leave no pass behind, or pressing Home right after would spare the lock.
 */
class AppResultLauncher<I> internal constructor(
    private val launcher: ManagedActivityResultLauncher<I, *>,
    private val guard: ExternalActivityGuard,
    private val sparesLock: Boolean,
    private val onNoApp: () -> Unit,
) {
    fun launch(input: I) {
        try {
            launcher.launch(input)
        } catch (e: ActivityNotFoundException) {
            Timber.w(e, "AppResultLauncher: no app answers")
            onNoApp()
            return
        }
        if (sparesLock) guard.onExternalActivityLaunched()
    }
}

/**
 * Whether opening [this] contract should spare the app its re-lock.
 *
 * **Not a permission request.** The system permission dialog is translucent: it pauses the activity
 * without stopping it, so it never triggers the re-lock and needs no pass. Giving it one opened a
 * hole found in external review (Gemini Pro, 2026-09-15): request a permission, press Home within the
 * launch window, and the stop that follows was spared — the app reopened unlocked from Recents.
 *
 * Decided by type rather than by a flag at each call site, so a permission launcher added later cannot
 * forget it. On a device whose permission UI does stop the activity, the app simply locks: the safe side.
 */
internal fun ActivityResultContract<*, *>.sparesRelock(): Boolean =
    this !is ActivityResultContracts.RequestPermission &&
        this !is ActivityResultContracts.RequestMultiplePermissions

/**
 * **The only way this app opens an activity for a result.** A drop-in for
 * `rememberLauncherForActivityResult`, which nothing else may call — enforced by
 * `AppResultLauncherIsTheOnlySeamTest`.
 *
 * One seam rather than a line added at each call site: eight launchers across five screens, and the
 * defect this app keeps meeting is the twin path fixed on one side only. A ninth launcher written
 * later with the platform API would silently lock the user out of its own flow again.
 *
 * It is also the place where a phone with no app to pick a file, its "Files" app disabled for one, is
 * answered: up to 1.5.1 every picker closed the app there. The user is told, and the caller gets what it
 * gets from a picker closed without choosing.
 */
@Composable
fun <I, O> rememberAppResultLauncher(
    contract: ActivityResultContract<I, O>,
    onResult: (O) -> Unit,
): AppResultLauncher<I> {
    val launcher = rememberLauncherForActivityResult(contract, onResult)
    val guard = LocalExternalActivityGuard.current
    val context = LocalContext.current
    val currentOnResult by rememberUpdatedState(onResult)
    return remember(launcher, guard, context) {
        AppResultLauncher(launcher, guard, contract.sparesRelock()) {
            Toast.makeText(context, R.string.no_app_for_this, Toast.LENGTH_LONG).show()
            currentOnResult(contract.parseResult(Activity.RESULT_CANCELED, null))
        }
    }
}
