package com.filestech.agenda_tech.ui.screens.timeline

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.filestech.agenda_tech.core.time.DeviceZone
import com.filestech.agenda_tech.domain.repository.CalendarRepository
import com.filestech.agenda_tech.domain.usecase.ObserveHolidaysUseCase
import com.filestech.agenda_tech.domain.usecase.ObserveOccurrencesInRangeUseCase
import com.filestech.agenda_tech.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

data class DayUiState(val day: DayTimelineData)

@HiltViewModel
class DayViewModel @Inject constructor(
    private val observeOccurrences: ObserveOccurrencesInRangeUseCase,
    private val observeHolidays: ObserveHolidaysUseCase,
    calendarRepository: CalendarRepository,
    private val deviceZone: DeviceZone,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    /**
     * The phone's zone now; the query below follows [DeviceZone.zone]. Taken once at construction, an
     * open screen kept the zone it was opened in after a journey.
     */
    private val zone: ZoneId get() = deviceZone.zone.value

    /** The day the view was opened on — from the month widget — or today. */
    private val displayedDate = MutableStateFlow(
        savedStateHandle.get<Long>(Routes.ARG_DATE)?.takeIf { it != NO_DATE }?.let(LocalDate::ofEpochDay) ?: LocalDate.now(zone),
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    private val window = combine(displayedDate, deviceZone.zone) { date, now -> date to now }
        .flatMapLatest { (date, dayZone) ->
            val start = date.atStartOfDay(dayZone).toInstant().toEpochMilli()
            val end = date.plusDays(1).atStartOfDay(dayZone).toInstant().toEpochMilli()
            combine(
                observeOccurrences(start, end, dayZone),
                observeHolidays(date, date.plusDays(1)),
            ) { occurrences, holidays -> TimelineWindow(date, dayZone, occurrences, holidays) }
        }

    val uiState: StateFlow<DayUiState> = combine(
        window,
        calendarRepository.observeAll(),
    ) { window, calendars ->
        // The day the window was read for, in the zone it was read in — see TimelineWindow.start.
        val date = window.start
        val items = window.occurrences.toTimelineItems(calendars.associate { it.id to it.color.argb }, window.zone)
        DayUiState(
            TimelineBuilder.build(
                items = items,
                date = date,
                zone = window.zone,
                todayDate = LocalDate.now(window.zone),
                nowUtcMillis = System.currentTimeMillis(),
                holidays = window.holidays[date].orEmpty(),
            ),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = DayUiState(
            TimelineBuilder.build(emptyList(), displayedDate.value, zone, LocalDate.now(zone), System.currentTimeMillis()),
        ),
    )

    fun onPreviousDay() { displayedDate.value = displayedDate.value.minusDays(1) }
    fun onNextDay() { displayedDate.value = displayedDate.value.plusDays(1) }
    fun onToday() { displayedDate.value = LocalDate.now(zone) }

    companion object {
        /** In the route, for "no date given". */
        const val NO_DATE = Long.MIN_VALUE

        private const val STOP_TIMEOUT_MS = 5_000L
    }
}
