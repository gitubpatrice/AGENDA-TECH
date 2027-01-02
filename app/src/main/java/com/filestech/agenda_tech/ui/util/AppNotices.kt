package com.filestech.agenda_tech.ui.util

import android.content.Context
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.filestech.agenda_tech.R
import com.filestech.agenda_tech.core.prefs.OneShotFlag
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What the app has to tell the user once, whichever screen it comes from.
 *
 * **Android 12 cuts a toast after two lines.** The sentences that matter most here are longer: "your data
 * was reset", "the app lock has been switched off", what an import left out. Their end was never shown. A
 * message that does not fit waits in [waiting] instead, and [AppNoticeDialog] shows it whole until the
 * user has read it — over the screen they are on by then, which may not be the one that said it.
 *
 * One per process, so a message waiting to be read survives the activity being created again.
 */
@Singleton
class AppNotices @Inject constructor() {

    /**
     * [whileLocked]: shown over the lock screen too. Only for what is said OF the lock. [flag]: lowered when the
     * message is read, not before — waiting behind the PIN, it must survive the process.
     */
    data class Notice(val text: String, val whileLocked: Boolean = false, val flag: OneShotFlag? = null)

    private val _waiting = MutableStateFlow<List<Notice>>(emptyList())
    val waiting: StateFlow<List<Notice>> = _waiting.asStateFlow()

    fun show(context: Context, text: String, whileLocked: Boolean = false) {
        if (fitsToast(text, context.resources.configuration.fontScale)) {
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        } else {
            wait(Notice(text, whileLocked))
        }
    }

    fun show(context: Context, @StringRes text: Int, whileLocked: Boolean = false) =
        show(context, context.getString(text), whileLocked)

    /** [text], if [flag] is raised: always as a message to close, since a toast says nothing of who read it. */
    fun showOnce(context: Context, flag: OneShotFlag, @StringRes text: Int) {
        if (flag.isRaised(context)) wait(Notice(context.getString(text), flag = flag))
    }

    private fun wait(notice: Notice) = _waiting.update { if (notice in it) it else it + notice }

    fun onRead(context: Context, notice: Notice) {
        notice.flag?.consume(context)
        _waiting.update { it - notice }
    }
}

/** Given by `MainActivity`. No default: a screen that could lose its messages silently must not compose. */
val LocalAppNotices = staticCompositionLocalOf<AppNotices> { error("AppNotices is provided by MainActivity") }

/** The first message waiting, whole, until the user closes it; then the next one. */
@Composable
fun AppNoticeDialog(notices: AppNotices, locked: Boolean) {
    val context = LocalContext.current
    val waiting by notices.waiting.collectAsStateWithLifecycle()
    val notice = waiting.firstOrNull { it.whileLocked || !locked } ?: return
    AlertDialog(
        onDismissRequest = { notices.onRead(context, notice) },
        // A tap meant for the screen underneath, as the message appears, must not close it unread.
        properties = DialogProperties(dismissOnClickOutside = false),
        // Scrolls: with the text enlarged or the phone on its side, a dialog cuts its end too.
        text = { Text(notice.text, modifier = Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = {
            TextButton(onClick = { notices.onRead(context, notice) }) { Text(stringResource(R.string.editor_ok)) }
        },
    )
}

/**
 * A word said in passing, where there is no [AppNotices] at hand. [text] has to fit a toast in every
 * language: `AppNoticesIsTheOnlySeamTest` measures the texts passed here.
 */
fun showShortToast(context: Context, @StringRes text: Int) {
    Toast.makeText(context, text, Toast.LENGTH_LONG).show()
}

/**
 * Whether [text] is shown whole by a toast: two lines on a phone, some 70 characters at the normal text
 * size (measured on Android 14, 411 dp), less when the user enlarges it.
 */
internal fun fitsToast(text: String, fontScale: Float): Boolean =
    '\n' !in text && text.length * fontScale <= TOAST_CHARS

internal const val TOAST_CHARS = 60
