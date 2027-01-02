package com.filestech.agenda_tech.ui.screens.editor

import androidx.lifecycle.SavedStateHandle
import com.filestech.agenda_tech.domain.incoming.EventDraft
import com.filestech.agenda_tech.domain.model.RecurrenceFreq
import com.filestech.agenda_tech.domain.model.Weekday
import com.filestech.agenda_tech.system.incoming.IncomingRequest
import com.filestech.agenda_tech.system.incoming.IncomingRequests
import com.filestech.agenda_tech.ui.navigation.Routes
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.ZoneOffset

/** The editor opened by another app's "add to calendar". */
internal class EventEditorDraftTest : EventEditorTestBase() {

    private val day = LocalDate.of(2027, 2, 2)

    private fun localMillis(date: LocalDate, hour: Int) = date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `fills the form, writes nothing, and asks before leaving`() = runTest(dispatcher) {
        val vm = viewModel(
            draft = EventDraft.Raw(
                title = "Concert", location = "Arles", description = "Porte B",
                beginMillis = localMillis(day, 20), endMillis = localMillis(day, 23),
            ),
        )
        testScheduler.advanceUntilIdle()

        val form = vm.state.value
        assertThat(form.isEditing).isFalse()
        assertThat(form.title).isEqualTo("Concert")
        assertThat(form.location).isEqualTo("Arles")
        assertThat(form.description).isEqualTo("Porte B")
        assertThat(form.startDateTime).isEqualTo(day.atTime(20, 0))
        assertThat(form.endDateTime).isEqualTo(day.atTime(23, 0))
        assertThat(form.selectedCalendarId).isEqualTo(1)
        // It exists nowhere but in this form.
        assertThat(form.hasUnsavedChanges).isTrue()
        assertThat(eventRepo.rows).isEmpty()
    }

    /** Android closes the app behind a look at the mail: the screen comes back in a process that has no request. */
    @Test
    fun `fills the form again after the process died`() = runTest(dispatcher) {
        val sent = EventDraft.Raw(
            title = "Concert", location = "Arles",
            beginMillis = localMillis(day, 20), endMillis = localMillis(day, 23), rrule = "FREQ=WEEKLY",
        )
        val requests = IncomingRequests().apply { offer(IncomingRequest.NewEvent(sent)) }
        val id = requests.pending.value!!.also(requests::onOpened).id
        val saved = SavedStateHandle(mapOf(Routes.ARG_REQUEST to id))
        val before = viewModel(saved = saved, requests = requests)
        testScheduler.advanceUntilIdle()

        val after = viewModel(saved = saved)
        testScheduler.advanceUntilIdle()

        assertThat(before.state.value.title).isEqualTo("Concert")
        assertThat(after.state.value).isEqualTo(before.state.value)
        assertThat(after.state.value.hasUnsavedChanges).isTrue()
    }

    @Test
    fun `what was sent is kept whole`() {
        listOf(
            EventDraft.Raw(),
            EventDraft.Raw("t", "d", "l", beginMillis = 1, endMillis = 2, allDay = true, rrule = "FREQ=DAILY"),
        ).forEach { assertThat(EventDraft.Raw.ofSaved(it.toSaved())).isEqualTo(it) }
    }

    @Test
    fun `saving writes one new event`() = runTest(dispatcher) {
        val vm = viewModel(
            draft = EventDraft.Raw(title = "Concert", beginMillis = localMillis(day, 20), endMillis = localMillis(day, 23)),
        )
        testScheduler.advanceUntilIdle()
        vm.onSave()
        testScheduler.advanceUntilIdle()

        val event = eventRepo.rows.values.single()
        assertThat(event.title).isEqualTo("Concert")
        assertThat(event.startUtcMillis).isEqualTo(localMillis(day, 20))
        assertThat(event.endUtcMillis).isEqualTo(localMillis(day, 23))
        assertThat(event.sourceUid).isNull()
    }

    /** The form says it: a toast did, and Android cut it before the end. */
    @Test
    fun `a repetition that cannot be reproduced is said in the form, not written`() = runTest(dispatcher) {
        fun concert(rule: String?) = EventDraft.Raw(title = "Concert", beginMillis = localMillis(day, 20), rrule = rule)
        val unreadable = viewModel(draft = concert("FREQ=YEARLY;BYWEEKNO=20"))
        val plain = viewModel(draft = concert("FREQ=WEEKLY"))
        testScheduler.advanceUntilIdle()

        assertThat(unreadable.state.value.recurrenceFreq).isNull()
        assertThat(unreadable.state.value.repetitionLeftOut).isTrue()
        assertThat(plain.state.value.recurrenceFreq).isEqualTo(RecurrenceFreq.WEEKLY)
        assertThat(plain.state.value.repetitionLeftOut).isFalse()
    }

    @Test
    fun `with no end, the user's own duration applies`() = runTest(dispatcher) {
        val vm = viewModel(draft = EventDraft.Raw(title = "Concert", beginMillis = localMillis(day, 20)))
        testScheduler.advanceUntilIdle()

        assertThat(vm.state.value.endDateTime).isEqualTo(day.atTime(21, 0))
    }

    @Test
    fun `an all-day event of two days is saved as those two days`() = runTest(dispatcher) {
        val vm = viewModel(
            draft = EventDraft.Raw(
                title = "Salon", allDay = true,
                beginMillis = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
                endMillis = day.plusDays(2).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            ),
        )
        testScheduler.advanceUntilIdle()
        vm.onSave()
        testScheduler.advanceUntilIdle()

        val event = eventRepo.rows.values.single()
        assertThat(event.allDay).isTrue()
        assertThat(event.startUtcMillis).isEqualTo(localMillis(day, 0))
        assertThat(event.endUtcMillis).isEqualTo(localMillis(day.plusDays(2), 0))
    }

    @Test
    fun `a repetition is filled in and saved`() = runTest(dispatcher) {
        val vm = viewModel(
            draft = EventDraft.Raw(
                title = "Yoga", beginMillis = localMillis(day, 18), rrule = "FREQ=WEEKLY;INTERVAL=2;BYDAY=TU,TH;COUNT=6",
            ),
        )
        testScheduler.advanceUntilIdle()

        assertThat(vm.state.value.recurrenceFreq).isEqualTo(RecurrenceFreq.WEEKLY)
        assertThat(vm.state.value.recurrenceEnd).isEqualTo(RecurrenceEnd.AFTER_COUNT)
        vm.onSave()
        testScheduler.advanceUntilIdle()

        val rule = eventRepo.rows.values.single().recurrence!!
        assertThat(rule.interval).isEqualTo(2)
        assertThat(rule.byWeekdays).containsExactly(Weekday.TUESDAY, Weekday.THURSDAY)
        assertThat(rule.count).isEqualTo(6)
    }

    @Test
    fun `an empty request is an ordinary new event, left without a question`() = runTest(dispatcher) {
        val vm = viewModel(draft = EventDraft.Raw())
        testScheduler.advanceUntilIdle()

        assertThat(vm.state.value.title).isEmpty()
        assertThat(vm.state.value.hasUnsavedChanges).isFalse()
        vm.onSave()
        testScheduler.advanceUntilIdle()
        assertThat(vm.state.value.error).isEqualTo(EditorError.BLANK_TITLE)
        assertThat(eventRepo.rows).isEmpty()
    }
}
