package com.filestech.agenda_tech.system.incoming

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import android.provider.CalendarContract.Events
import com.filestech.agenda_tech.domain.incoming.EventDraft
import timber.log.Timber
import java.time.LocalDate
import java.time.ZoneId

/**
 * Reads what another app sends this one: the two intents `AndroidManifest.xml` declares, and nothing else.
 *
 * Any app on the phone can send them, with anything inside. So an intent is only ever turned into a
 * request the user will see ([IncomingRequest]); a broken one is dropped, and never crashes the app.
 */
object IncomingIntents {

    fun read(intent: Intent, packageName: String, zone: ZoneId, today: LocalDate): IncomingRequest? {
        // Reopened from Recents, the activity is handed its first intent again: already answered.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
        return runCatching {
            when (intent.action) {
                Intent.ACTION_VIEW -> intent.data?.takeIf { isForeignContent(it, packageName) }
                    ?.let(IncomingRequest::CalendarFile)
                Intent.ACTION_INSERT -> IncomingRequest.NewEvent(EventDraft.of(rawEvent(intent), zone, today))
                else -> null
            }
        }.onFailure {
            // Reading the extras unpacks what the other app put there: a class this one does not have throws.
            Timber.w("Incoming intent unreadable (%s)", it.javaClass.simpleName)
        }.getOrNull()
    }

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
        beginMillis = intent.millis(CalendarContract.EXTRA_EVENT_BEGIN_TIME),
        endMillis = intent.millis(CalendarContract.EXTRA_EVENT_END_TIME),
        allDay = intent.getBooleanExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, false),
        rrule = intent.text(Events.RRULE),
    )

    /** A `CharSequence`: a title copied from a web page arrives with its styling. */
    private fun Intent.text(name: String): String? = getCharSequenceExtra(name)?.toString()

    private fun Intent.millis(name: String): Long? = getLongExtra(name, ABSENT).takeIf { it != ABSENT }

    private const val ABSENT = Long.MIN_VALUE
}
