package com.filestech.agenda_tech.system.incoming

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Parcel
import android.provider.CalendarContract
import android.text.SpannableString
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.filestech.agenda_tech.MainActivity
import com.filestech.agenda_tech.domain.incoming.EventDraft
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import java.io.Serializable
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** The two intents any app can send, read by the real Android classes — and what the manifest lets through. */
@RunWith(AndroidJUnit4::class)
class IncomingIntentsTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.of(2027, 1, 10)

    private fun read(intent: Intent) = IncomingIntents.read(intent, context.packageName)

    private fun view(uri: String) = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(uri), "text/calendar")

    private fun insert() = Intent(Intent.ACTION_INSERT).setType("vnd.android.cursor.item/event")

    private fun draftOf(intent: Intent) = EventDraft.of((read(intent) as IncomingRequest.NewEvent).sent, zone, today)

    @Test
    fun aFileOfAnotherAppIsARequest() {
        val uri = "content://com.mail.provider/attachment/1"
        assertThat(read(view(uri))).isEqualTo(IncomingRequest.CalendarFile(Uri.parse(uri)))
    }

    @Test
    fun onlyAnotherAppsContentIsOpened() {
        listOf(
            "file:///data/data/${context.packageName}/databases/agenda.db",
            "content://${context.packageName}.share/shared/1.ics",
            "content://${context.packageName}/x",
            "content://0@${context.packageName}.share/shared/1.ics",
            "https://example.com/a.ics",
            "android.resource://${context.packageName}/raw/x",
            "content:opaque",
            "content:///no-authority",
        ).forEach { assertThat(read(view(it))).isNull() }
        assertThat(read(Intent(Intent.ACTION_VIEW))).isNull()
    }

    @Test
    fun anAppWhoseNameOnlyStartsLikeOursIsAnotherApp() {
        assertThat(read(view("content://${context.packageName}x.files/1"))).isNotNull()
    }

    @Test
    fun theExtrasOfANewEventAreRead() {
        val draft = draftOf(
            insert()
                .putExtra(CalendarContract.Events.TITLE, "Concert")
                .putExtra(CalendarContract.Events.EVENT_LOCATION, SpannableString("Arles"))
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, 1_800_000_000_000L)
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, 1_800_003_600_000L)
                .putExtra(CalendarContract.Events.RRULE, "FREQ=DAILY;COUNT=2"),
        )

        assertThat(draft.title).isEqualTo("Concert")
        assertThat(draft.location).isEqualTo("Arles")
        assertThat(draft.start).isEqualTo(LocalDateTime.of(2027, 1, 15, 8, 0))
        assertThat(draft.end).isEqualTo(LocalDateTime.of(2027, 1, 15, 9, 0))
        assertThat(draft.recurrence?.count).isEqualTo(2)
    }

    @Test
    fun extrasOfTheWrongTypeAreAsIfAbsent() {
        val draft = draftOf(
            insert()
                .putExtra(CalendarContract.Events.TITLE, 42)
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, "tomorrow")
                .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, "yes"),
        )

        assertThat(draft.title).isEmpty()
        assertThat(draft.allDay).isFalse()
        assertThat(draft.start).isEqualTo(today.atTime(9, 0))
    }

    private class Unknown : Serializable {
        private companion object {
            const val serialVersionUID = 1L
        }
    }

    /** What this app receives when another one sends a class it does not have: reading any extra may throw. */
    @Test
    fun extrasThatCannotBeUnpackedNeverCrash() {
        val sent = insert().putExtra("x", Unknown()).putExtra(CalendarContract.Events.TITLE, "Concert")
        val parcel = Parcel.obtain()
        val received = try {
            sent.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            Intent.CREATOR.createFromParcel(parcel)
        } finally {
            parcel.recycle()
        }
        // A loader that knows the platform's classes only, as another app's classes are unknown to this one.
        received.setExtrasClassLoader(Any::class.java.classLoader)

        // Dropped or read without the culprit, depending on the Android version: both are fine, a throw is not.
        val request = read(received)
        assertThat(request == null || (request as IncomingRequest.NewEvent).sent.title == "Concert").isTrue()
    }

    @Test
    fun reopenedFromRecentsIsAlreadyAnswered() {
        val intent = view("content://com.mail.provider/1").addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        assertThat(read(intent)).isNull()
    }

    @Test
    fun aDayTappedInTheMonthWidgetIsOpened() {
        val day = LocalDate.of(2027, 1, 31)
        assertThat(read(IncomingIntents.openDay(context, day))).isEqualTo(IncomingRequest.OpenDay(day))

        // The same action sent by anyone else, with a number no calendar has.
        listOf(Long.MAX_VALUE, Long.MIN_VALUE, -1_000_000L).forEach {
            assertThat(read(IncomingIntents.openDay(context, day).putExtra("day", it))).isNull()
        }
        assertThat(read(IncomingIntents.openDay(context, day).putExtra("day", "tomorrow"))).isNull()
    }

    @Test
    fun anOrdinaryLaunchIsNoRequest() {
        assertThat(read(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER))).isNull()
        assertThat(read(Intent(context, MainActivity::class.java))).isNull()
    }

    // --- The manifest

    private fun opens(intent: Intent): Boolean =
        context.packageManager.queryIntentActivities(intent.addCategory(Intent.CATEGORY_DEFAULT), 0)
            .any { it.activityInfo.packageName == context.packageName }

    @Test
    fun theManifestOffersTheAppForCalendarFilesAndNewEventsOnly() {
        assertThat(opens(view("content://com.mail.provider/1"))).isTrue()
        assertThat(opens(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://a.b/1"), "application/ics"))).isTrue()
        assertThat(opens(insert())).isTrue()
        // What the calendar contract documents: the events' own address, typed by its provider.
        assertThat(opens(Intent(Intent.ACTION_INSERT).setType("vnd.android.cursor.dir/event"))).isTrue()

        assertThat(opens(view("file:///sdcard/a.ics"))).isFalse()
        assertThat(opens(view("https://example.com/a.ics"))).isFalse()
        assertThat(opens(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://a.b/1"), "application/pdf"))).isFalse()
        assertThat(opens(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/")))).isFalse()
        assertThat(opens(Intent(Intent.ACTION_SEND).setType("text/calendar"))).isFalse()
    }
}
