package com.filestech.agenda_tech.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.filestech.agenda_tech.data.local.db.AppDatabase
import com.filestech.agenda_tech.data.local.db.entity.ReminderEntity
import com.filestech.agenda_tech.domain.model.Calendar
import com.filestech.agenda_tech.domain.model.Event
import com.filestech.agenda_tech.domain.model.ImportBatch
import com.filestech.agenda_tech.domain.model.RecurrenceFreq
import com.filestech.agenda_tech.domain.model.RecurrenceRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** What the unit tests' double cannot show of `importAll`: the ids, the foreign key, the reminders, the transaction. */
@RunWith(AndroidJUnit4::class)
class ImportBatchTest {

    private lateinit var db: AppDatabase
    private lateinit var events: EventRepositoryImpl

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        events = EventRepositoryImpl(db, db.eventDao(), Dispatchers.IO)
        runBlocking { CalendarRepositoryImpl(db.calendarDao(), Dispatchers.IO).upsert(Calendar(id = 1, name = "Perso", isDefault = true)) }
    }

    @After
    fun tearDown() = db.close()

    private fun event(title: String, start: Long = START, rule: RecurrenceRule? = null) = Event(
        calendarId = 1,
        title = title,
        startUtcMillis = start,
        endUtcMillis = start + HOUR,
        timeZoneId = "Europe/Paris",
        recurrence = rule,
        sourceUid = "ics:s",
    )

    private val weekly = RecurrenceRule(freq = RecurrenceFreq.WEEKLY)

    private fun occurrence(series: Long?) = event("Moved", START + WEEK + HOUR)
        .copy(recurrenceParentId = series, originalStartUtcMillis = START + WEEK)

    @Test
    fun aNewOccurrenceIsTiedToItsNewSeriesEvenWrittenFirst() {
        runBlocking {
            events.importAll(ImportBatch(listOf(occurrence(null), event("Series", rule = weekly)), newSeriesOf = mapOf(0 to 1)))

            val rows = events.getAll().associateBy { it.title }
            assertThat(rows.getValue("Moved").recurrenceParentId).isEqualTo(rows.getValue("Series").id)
            assertThat(rows).hasSize(2)
        }
    }

    @Test
    fun anOccurrenceOfAKnownSeriesTakesItsDateAndItsReminders() {
        runBlocking {
            val id = events.upsert(event("Series", rule = weekly))
            db.reminderDao().upsert(ReminderEntity(eventId = id, minutesBefore = 10))
            db.reminderDao().upsert(ReminderEntity(eventId = id, minutesBefore = 60))

            events.importAll(ImportBatch(listOf(occurrence(id)), excludedDates = mapOf(id to listOf(START + WEEK))))

            val moved = events.getAll().single { it.title == "Moved" }
            assertThat(events.getById(id)?.recurrence?.exDatesUtcMillis).containsExactly(START + WEEK)
            assertThat(db.reminderDao().getForEvent(moved.id).map { it.minutesBefore }).containsExactly(10, 60)
            assertThat(db.reminderDao().getForEvent(id)).hasSize(2)

            // Again, now that it has a row: nothing more, its reminders included.
            events.importAll(ImportBatch(listOf(moved), excludedDates = mapOf(id to listOf(START + WEEK))))
            assertThat(events.getAll()).hasSize(2)
            assertThat(db.reminderDao().getForEvent(moved.id)).hasSize(2)
            assertThat(events.getById(id)?.recurrence?.exDatesUtcMillis).hasSize(1)
        }
    }

    @Test
    fun aFailureWritesNothing() {
        runBlocking {
            val failure = runCatching {
                events.importAll(ImportBatch(listOf(event("Good"), event("Nowhere").copy(calendarId = 999))))
            }.exceptionOrNull()

            assertThat(failure).isNotNull()
            assertThat(events.getAll()).isEmpty()
        }
    }

    private companion object {
        const val START = 1_799_139_600_000L
        const val HOUR = 3_600_000L
        const val WEEK = 7 * 24 * HOUR
    }
}
