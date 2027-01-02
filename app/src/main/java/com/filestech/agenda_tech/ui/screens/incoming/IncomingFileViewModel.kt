package com.filestech.agenda_tech.ui.screens.incoming

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.filestech.agenda_tech.core.di.IoDispatcher
import com.filestech.agenda_tech.domain.usecase.ImportEventsUseCase
import com.filestech.agenda_tech.system.AgendaChangeNotifier
import com.filestech.agenda_tech.system.IcsFileReader
import com.filestech.agenda_tech.system.incoming.IncomingRequest
import com.filestech.agenda_tech.system.incoming.IncomingRequests
import com.filestech.agenda_tech.ui.ics.IcsResult
import com.filestech.agenda_tech.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.time.ZoneId
import javax.inject.Inject

/**
 * A calendar file opened from another app — a mail, a file manager: reads it, shows what it holds, and
 * imports it only when the user says so.
 *
 * Any app can send one without being asked to, which is the whole difference with the import of the
 * month's menu, where the user has just picked the file.
 */
@HiltViewModel
class IncomingFileViewModel @Inject constructor(
    private val reader: IcsFileReader,
    private val importEvents: ImportEventsUseCase,
    private val agendaChanged: AgendaChangeNotifier,
    incomingRequests: IncomingRequests,
    savedStateHandle: SavedStateHandle,
    @IoDispatcher private val io: CoroutineDispatcher,
) : ViewModel() {

    sealed interface UiState {
        data object Loading : UiState

        /** Nothing to show any more: the screen came back without its request (see [IncomingRequests]). */
        data object Gone : UiState

        /** The file cannot be shown, and [reason] says why. */
        data class Refused(val reason: IcsResult) : UiState

        data class Ready(val preview: ImportEventsUseCase.Preview) : UiState
    }

    private val _state = MutableStateFlow<UiState>(UiState.Loading)
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val _importing = MutableStateFlow(false)
    val importing: StateFlow<Boolean> = _importing.asStateFlow()

    /** What the import did, once: said by the screen, which then closes — unless it failed. */
    private val _result = MutableStateFlow<IcsResult?>(null)
    val result: StateFlow<IcsResult?> = _result.asStateFlow()

    /**
     * The file's text, kept from the preview to the import. Read a second time, the other app could serve
     * another file than the one the user has just agreed to.
     */
    private var text: String? = null

    /** What was shown, in the file's order: what is written is this, or nothing. */
    private var shown: ImportEventsUseCase.Preview? = null

    init {
        val request = savedStateHandle.get<Long>(Routes.ARG_REQUEST)?.let(incomingRequests::claim)
        if (request is IncomingRequest.CalendarFile) {
            viewModelScope.launch {
                val outcome = runCatching {
                    withContext(io) {
                        val read = reader.read(request.uri).also { text = it }
                        importEvents.preview(read, ZoneId.systemDefault().id)
                    }
                }
                ensureActive()
                _state.value = outcome.fold(
                    onSuccess = ::readyWith,
                    onFailure = { UiState.Refused(it.asResult()) },
                )
            }
        } else {
            _state.value = UiState.Gone
        }
    }

    fun import() {
        val agreed = text ?: return
        if (_importing.value || _state.value !is UiState.Ready) return
        _importing.value = true
        viewModelScope.launch {
            // Once begun, finished: cut between the write and the alarms, a moved event would still ring at
            // its old time.
            val outcome = withContext(NonCancellable) {
                runCatching { withContext(io) { importEvents(agreed, ZoneId.systemDefault().id, shown) } }
                    .onSuccess {
                        agendaChanged.onAgendaChanged()
                        // The screen still takes taps while it fades out: a second one would add the events again.
                        text = null
                    }
            }
            _result.value = outcome.fold(
                onSuccess = { IcsResult.Imported(it.imported, it.firstDateOnly, it.cancelled) },
                onFailure = { error ->
                    if (error is ImportEventsUseCase.PlanChanged) {
                        _state.value = readyWith(error.current)
                        IcsResult.AgendaChanged
                    } else {
                        error.asResult()
                    }
                },
            )
            _importing.value = false
        }
    }

    private fun readyWith(preview: ImportEventsUseCase.Preview): UiState {
        shown = preview
        return UiState.Ready(preview.copy(items = preview.items.sortedBy { it.event.startUtcMillis }))
    }

    fun consumeResult() {
        _result.value = null
    }

    /** Only the failure TYPE is logged: the message of a provider or of SQLite quotes what it was given. */
    private fun Throwable.asResult(): IcsResult {
        Timber.w("Calendar file from another app refused (%s)", javaClass.simpleName)
        return if (this is ImportEventsUseCase.TooManyEvents) IcsResult.TooManyEvents else IcsResult.Failed
    }
}
