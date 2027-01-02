package com.filestech.agenda_tech.system.incoming

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import android.provider.CalendarContract.Events
import com.filestech.agenda_tech.MainActivity
import com.filestech.agenda_tech.core.text.BidiSanitizer
import com.filestech.agenda_tech.domain.incoming.EventDraft
import timber.log.Timber
import java.time.LocalDate

/**
 * Reads what another app sends this one: the two intents `AndroidManifest.xml` declares, the month widget's
 * own ([openDay]), and nothing else.
 *
 * Any app on the phone can send them, with anything inside. So an intent is only ever turned into a
 * request the user will see ([IncomingRequest]); a broken one is dropped, and never crashes the app.
 */
object IncomingIntents {

    fun read(intent: Intent, packageName: String): IncomingRequest? {
        // Reopened from Recents, the activity is handed its first intent again: already answered.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
        return runCatching {
            when (intent.action) {
                Intent.ACTION_VIEW -> intent.data?.takeIf { isForeignContent(it, packageName) }
                    ?.let(IncomingRequest::CalendarFile)
                Intent.ACTION_INSERT -> IncomingRequest.NewEvent(rawEvent(intent))
                // Not declared, so nobody is offered this app for it. An app that sends it all the same shows a day.
                ACTION_OPEN_DAY -> intent.long(EXTRA_DAY)?.takeIf { it in DAYS }?.let(LocalDate::ofEpochDay)
                    ?.let(IncomingRequest::OpenDay)
                else -> null
            }
        }.onFailure {
            // Reading the extras unpacks what the other app put there: a class this one does not have throws.
            Timber.w("Incoming intent unreadable (%s)", it.javaClass.simpleName)
        }.getOrNull()
    }

    /** What a tap on [date] in the month widget sends. */
    fun openDay(context: Context, date: LocalDate): Intent = Intent(context, MainActivity::class.java)
        .setAction(ACTION_OPEN_DAY)
        .putExtra(EXTRA_DAY, date.toEpochDay())

    /**
     * `content://` only. A `file://` path would be opened with THIS app's rights, its own private files
     * included; so would its own providers.
     */
    private fun isForeignContent(uri: Uri, packageName: String): Boolean {
        // `user@authority` is how a uri names another profile's provider: the name after it is what counts.
        val authority = uri.authority?.substringAfterLast('@').orEmpty()
        val own = authority == packageName || authority.startsWith("$packageName.")
        return uri.scheme == ContentResolver.SCHEME_CONTENT && authority.isNotEmpty() && !own
    }

    private fun rawEvent(intent: Intent): EventDraft.Raw = EventDraft.Raw(
        title = intent.text(Events.TITLE),
        description = intent.text(Events.DESCRIPTION),
        location = intent.text(Events.EVENT_LOCATION),
        beginMillis = intent.long(CalendarContract.EXTRA_EVENT_BEGIN_TIME),
        endMillis = intent.long(CalendarContract.EXTRA_EVENT_END_TIME),
        allDay = intent.getBooleanExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, false),
        rrule = intent.text(Events.RRULE),
    )

    /**
     * A `CharSequence`: a title copied from a web page arrives with its styling. Cut here already: the editor
     * keeps what it was sent in the screen's saved state, and Android kills an app whose state is too large.
     */
    private fun Intent.text(name: String): String? =
        getCharSequenceExtra(name)?.toString()?.take(BidiSanitizer.MAX_FIELD_CHARS)

    private fun Intent.long(name: String): Long? = getLongExtra(name, ABSENT).takeIf { it != ABSENT }

    private const val ABSENT = Long.MIN_VALUE

    private const val ACTION_OPEN_DAY = "com.filestech.agenda_tech.OPEN_DAY"
    private const val EXTRA_DAY = "day"

    /** Days the screens can draw; a number taken from an intent may name one the calendar does not have. */
    private val DAYS = LocalDate.of(1900, 1, 1).toEpochDay()..LocalDate.of(2100, 12, 31).toEpochDay()
}
