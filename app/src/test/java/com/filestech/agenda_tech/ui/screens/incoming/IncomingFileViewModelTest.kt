package com.filestech.agenda_tech.ui.screens.incoming

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import com.filestech.agenda_tech.domain.ImportLimits
import com.filestech.agenda_tech.domain.incoming.EventDraft
import com.filestech.agenda_tech.domain.model.Calendar
import com.filestech.agenda_tech.domain.usecase.FakeCalendarRepository
import com.filestech.agenda_tech.domain.usecase.FakeEventRepository
import com.filestech.agenda_tech.domain.usecase.ImportEventsUseCase
import com.filestech.agenda_tech.system.AgendaChangeNotifier
import com.filestech.agenda_tech.system.IcsFileReader
import com.filestech.agenda_tech.system.incoming.IncomingRequest
import com.filestech.agenda_tech.system.incoming.IncomingRequests
import com.filestech.agenda_tech.ui.ics.IcsResult
import com.filestech.agenda_tech.ui.navigation.Routes
import com.filestech.agenda_tech.ui.screens.incoming.IncomingFileViewModel.UiState
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.ZoneId

/** A file another app opens here: shown first, written only on the user's word. */
class IncomingFileViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val calendars = FakeCalendarRepository()
    private val events = FakeEventRepository()
    private val reader: IcsFileReader = mockk()
    private val agendaChanged: AgendaChangeNotifier = mockk(relaxed = true)
    private val requests = IncomingRequests()
    private val uri: Uri = mockk()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        calendars.stored += Calendar(id = 1, name = "Perso", isDefault = true)
    }

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private fun vevent(uid: String, title: String, day: String = "20270112", extra: String = ""): String =
        listOf("BEGIN:VEVENT", "UID:$uid", "SUMMARY:$title", "DTSTART:${day}T090000Z", "DTEND:${day}T100000Z", extra, "END:VEVENT")
            .filter { it.isNotEmpty() }
            .joinToString("\n")

    private fun file(vararg vevents: String): String =
        (listOf("BEGIN:VCALENDAR") + vevents + "END:VCALENDAR").joinToString("\n")

    private fun open(request: IncomingRequest = IncomingRequest.CalendarFile(uri)): IncomingFileViewModel {
        requests.offer(request)
        val pending = requests.pending.value!!.also(requests::onOpened)
        return viewModel(pending.id)
    }

    private fun viewModel(id: Long) = IncomingFileViewModel(
        reader = reader,
        importEvents = ImportEventsUseCase(events, calendars),
        agendaChanged = agendaChanged,
        incomingRequests = requests,
        savedStateHandle = SavedStateHandle(mapOf(Routes.ARG_REQUEST to id)),
        io = dispatcher,
    )

    private fun IncomingFileViewModel.preview() = (state.value as UiState.Ready).preview

    @Test
    fun `shows the events in date order and writes nothing`() = runTest(dispatcher) {
        coEvery { reader.read(uri) } returns file(vevent("b", "Later", "20270201"), vevent("a", "Sooner"))

        val vm = open()
        testScheduler.advanceUntilIdle()

        assertThat(vm.preview().events.map { it.title }).containsExactly("Sooner", "Later").inOrder()
        assertThat(vm.preview().calendar?.id).isEqualTo(1)
        assertThat(events.rows).isEmpty()
        verify(exactly = 0) { agendaChanged.onAgendaChanged(any()) }
    }

    @Test
    fun `adds what was shown, once, even on a double tap`() = runTest(dispatcher) {
        coEvery { reader.read(uri) } returns file(vevent("a", "Dentiste"))
        val vm = open()
        testScheduler.advanceUntilIdle()

        vm.import()
        vm.import()
        assertThat(vm.importing.value).isTrue()
        testScheduler.advanceUntilIdle()

        assertThat(events.rows.values.map { it.title }).containsExactly("Dentiste")
        assertThat(vm.result.value).isEqualTo(IcsResult.Imported(1))
        assertThat(vm.importing.value).isFalse()
        verify(exactly = 1) { agendaChanged.onAgendaChanged(any()) }
        // The file the user agreed to, not whatever the other app would serve the second time.
        coVerify(exactly = 1) { reader.read(any()) }
    }

    @Test
    fun `a tap while the screen closes adds nothing more`() = runTest(dispatcher) {
        // Without a UID, a second import could not tell it is the same event.
        coEvery { reader.read(uri) } returns file(vevent("a", "Dentiste").replace("UID:a\n", ""))
        val vm = open()
        testScheduler.advanceUntilIdle()
        vm.import()
        testScheduler.advanceUntilIdle()

        vm.import()
        testScheduler.advanceUntilIdle()

        assertThat(events.rows).hasSize(1)
    }

    @Test
    fun `an agenda changed since the preview is shown again before anything is written`() = runTest(dispatcher) {
        coEvery { reader.read(uri) } returns file(vevent("b", "Later", "20270201"), vevent("a", "Dentiste"))
        val vm = open()
        testScheduler.advanceUntilIdle()
        ImportEventsUseCase(events, calendars)(file(vevent("a", "Mine")), ZoneId.systemDefault().id)

        vm.import()
        testScheduler.advanceUntilIdle()

        assertThat(events.rows.values.map { it.title }).containsExactly("Mine")
        assertThat(vm.result.value).isEqualTo(IcsResult.AgendaChanged)
        assertThat(vm.preview().items.map { it.before?.event?.title }).containsExactly("Mine", null).inOrder()
        verify(exactly = 0) { agendaChanged.onAgendaChanged(any()) }

        vm.consumeResult()
        vm.import()
        testScheduler.advanceUntilIdle()
        assertThat(events.rows.values.map { it.title }).containsExactly("Dentiste", "Later")
    }

    @Test
    fun `an event already in the agenda is shown as the one it updates`() = runTest(dispatcher) {
        coEvery { reader.read(uri) } returns file(vevent("a", "Dentiste"))
        val before = open()
        testScheduler.advanceUntilIdle()
        before.import()
        testScheduler.advanceUntilIdle()
        val id = events.rows.keys.single()

        coEvery { reader.read(uri) } returns file(vevent("a", "Dentiste, moved", "20270113"))
        val vm = open()
        testScheduler.advanceUntilIdle()

        val shown = vm.preview().items.single()
        assertThat(shown.event.id).isEqualTo(id)
        assertThat(shown.before?.event).isEqualTo(events.rows.getValue(id))
        assertThat(vm.preview().updated).isEqualTo(1)
        assertThat(events.rows.getValue(id).title).isEqualTo("Dentiste")
        vm.import()
        testScheduler.advanceUntilIdle()
        assertThat(events.rows.values.single().title).isEqualTo("Dentiste, moved")
    }

    @Test
    fun `a cancelled meeting is counted and not offered`() = runTest(dispatcher) {
        coEvery { reader.read(uri) } returns file(vevent("a", "Off", extra = "STATUS:CANCELLED"))

        val vm = open()
        testScheduler.advanceUntilIdle()

        assertThat(vm.preview().events).isEmpty()
        assertThat(vm.preview().cancelled).isEqualTo(1)
    }

    @Test
    fun `a file that is no calendar has nothing to add`() = runTest(dispatcher) {
        listOf("", "%PDF-1.7", "<html>").forEach { text ->
            coEvery { reader.read(uri) } returns text
            val vm = open()
            testScheduler.advanceUntilIdle()
            assertThat(vm.preview().events).isEmpty()
        }
    }

    @Test
    fun `a file that cannot be read says so, and has nothing to import`() = runTest(dispatcher) {
        coEvery { reader.read(uri) } throws SecurityException("no grant")

        val vm = open()
        testScheduler.advanceUntilIdle()
        vm.import()
        testScheduler.advanceUntilIdle()

        assertThat(vm.state.value).isEqualTo(UiState.Refused(IcsResult.Failed))
        assertThat(vm.result.value).isNull()
        assertThat(events.rows).isEmpty()
    }

    @Test
    fun `a file over the ceiling says which limit it met`() = runTest(dispatcher) {
        coEvery { reader.read(uri) } returns file(*Array(ImportLimits.MAX_EVENTS + 1) { vevent("u$it", "E") })

        val vm = open()
        testScheduler.advanceUntilIdle()

        assertThat(vm.state.value).isEqualTo(UiState.Refused(IcsResult.TooManyEvents))
    }

    @Test
    fun `a screen whose request is gone closes instead of waiting`() = runTest(dispatcher) {
        assertThat(viewModel(id = 12).state.value).isEqualTo(UiState.Gone)

        val draft = EventDraft.of(EventDraft.Raw(), ZoneId.of("UTC"), LocalDate.of(2027, 1, 10))
        assertThat(open(IncomingRequest.NewEvent(draft)).state.value).isEqualTo(UiState.Gone)
    }
}
