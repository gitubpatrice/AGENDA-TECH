package com.filestech.agenda_tech.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.navArgument
import com.filestech.agenda_tech.system.incoming.IncomingRequest
import com.filestech.agenda_tech.system.incoming.IncomingRequests
import com.filestech.agenda_tech.ui.navigation.CalendarView
import com.filestech.agenda_tech.ui.navigation.Routes
import com.filestech.agenda_tech.ui.navigation.ScreenNavigation
import com.filestech.agenda_tech.ui.navigation.openDay
import com.filestech.agenda_tech.ui.navigation.screen
import com.filestech.agenda_tech.ui.navigation.switchCalendarView
import com.filestech.agenda_tech.ui.screens.about.AboutScreen
import com.filestech.agenda_tech.ui.screens.agenda.AgendaScreen
import com.filestech.agenda_tech.ui.screens.backup.BackupScreen
import com.filestech.agenda_tech.ui.screens.bridges.BridgesScreen
import com.filestech.agenda_tech.ui.deviceimport.DeviceImportScreen
import com.filestech.agenda_tech.ui.screens.calendars.CalendarsScreen
import com.filestech.agenda_tech.ui.screens.editor.EventEditorScreen
import com.filestech.agenda_tech.ui.screens.incoming.IncomingFileScreen
import com.filestech.agenda_tech.ui.screens.month.MonthScreen
import com.filestech.agenda_tech.ui.screens.search.SearchScreen
import com.filestech.agenda_tech.ui.screens.settings.SettingsScreen
import com.filestech.agenda_tech.ui.screens.timeline.DayScreen
import com.filestech.agenda_tech.ui.screens.timeline.DayViewModel
import com.filestech.agenda_tech.ui.screens.timeline.WeekScreen
import java.time.LocalDate

/**
 * Root of the app's screens: owns the [NavHost]. The three calendar views (Month/Week/Day) are
 * siblings switched via the bottom navigation; the editor is pushed on top of whichever view is
 * active.
 *
 * The [navController] is handed in by [LockedAppHost], not created here: it has to outlive the app lock,
 * which removes this composable while the lock screen is shown. For the same reason the requests of other
 * apps are read here: one that arrives while the app is locked waits in [incomingRequests] until it is not.
 */
@Composable
fun AppRoot(navController: NavHostController, incomingRequests: IncomingRequests) {
    // Not a move of one screen: the views replace one another, and choosing one twice changes nothing.
    val onSelectView: (CalendarView) -> Unit = { view -> navController.switchCalendarView(view) }

    NavHost(navController = navController, startDestination = Routes.MONTH) {
        screen(navController, Routes.MONTH) {
            MonthScreen(
                onSelectView = onSelectView,
                onAddEvent = ::addEvent,
                onOccurrenceClick = ::editEvent,
                onOpenSettings = { open(Routes.SETTINGS) },
                onOpenAbout = { open(Routes.ABOUT) },
                onOpenSearch = { open(Routes.SEARCH) },
                onOpenBackup = { open(Routes.BACKUP) },
            )
        }
        screen(navController, Routes.WEEK) {
            WeekScreen(onSelectView = onSelectView, onAddEvent = ::addEvent, onOccurrenceClick = ::editEvent)
        }
        screen(
            controller = navController,
            route = Routes.DAY_PATTERN,
            arguments = listOf(
                navArgument(Routes.ARG_DATE) {
                    type = NavType.LongType
                    defaultValue = DayViewModel.NO_DATE
                },
            ),
        ) {
            DayScreen(onSelectView = onSelectView, onAddEvent = ::addEvent, onOccurrenceClick = ::editEvent)
        }
        screen(navController, Routes.AGENDA) {
            AgendaScreen(onSelectView = onSelectView, onAddEvent = ::addEvent, onOccurrenceClick = ::editEvent)
        }
        screen(
            controller = navController,
            route = Routes.EDITOR_PATTERN,
            arguments = listOf(
                navArgument(Routes.ARG_EVENT_ID) {
                    type = NavType.LongType
                    defaultValue = -1L
                },
                navArgument(Routes.ARG_DATE) {
                    type = NavType.LongType
                    defaultValue = -1L
                },
                navArgument(Routes.ARG_OCCURRENCE_START) {
                    type = NavType.LongType
                    defaultValue = -1L
                },
                navArgument(Routes.ARG_REQUEST) {
                    type = NavType.LongType
                    defaultValue = -1L
                },
            ),
        ) {
            EventEditorScreen(onDone = ::back)
        }
        screen(navController, Routes.SETTINGS) {
            SettingsScreen(
                onBack = ::back,
                onOpenAbout = { open(Routes.ABOUT) },
                onOpenCalendars = { open(Routes.CALENDARS) },
                onOpenDeviceImport = { open(Routes.DEVICE_IMPORT) },
                onOpenBackup = { open(Routes.BACKUP) },
                onOpenBridges = { open(Routes.BRIDGES) },
            )
        }
        screen(navController, Routes.BRIDGES) {
            BridgesScreen(onBack = ::back)
        }
        screen(navController, Routes.ABOUT) {
            AboutScreen(onBack = ::back)
        }
        screen(navController, Routes.CALENDARS) {
            CalendarsScreen(onBack = ::back)
        }
        screen(navController, Routes.DEVICE_IMPORT) {
            DeviceImportScreen(onBack = ::back)
        }
        screen(navController, Routes.BACKUP) {
            BackupScreen(onBack = ::back)
        }
        screen(navController, Routes.SEARCH) {
            SearchScreen(
                onBack = ::back,
                onOccurrenceClick = ::editEvent,
            )
        }
        screen(
            controller = navController,
            route = Routes.INCOMING_FILE_PATTERN,
            arguments = listOf(navArgument(Routes.ARG_REQUEST) { type = NavType.LongType }),
        ) {
            IncomingFileScreen(onBack = ::back)
        }
    }

    OpenIncomingRequests(navController, incomingRequests)
}

/**
 * Opens the screen of each request, over whatever the user was doing: an event being typed waits
 * underneath and is found again on the way back. After the [NavHost], which gives the controller its graph.
 */
@Composable
private fun OpenIncomingRequests(navController: NavHostController, incomingRequests: IncomingRequests) {
    val pending by incomingRequests.pending.collectAsStateWithLifecycle()
    LaunchedEffect(pending) {
        val waiting = pending ?: return@LaunchedEffect
        incomingRequests.onOpened(waiting)
        when (val request = waiting.request) {
            is IncomingRequest.CalendarFile -> navController.navigate(Routes.incomingFile(waiting.id))
            is IncomingRequest.NewEvent -> navController.navigate(Routes.editorForRequest(waiting.id))
            is IncomingRequest.OpenDay -> navController.openDay(request.date)
        }
    }
}

private fun ScreenNavigation.addEvent(day: LocalDate) = open(Routes.editorForNew(day.toEpochDay()))

private fun ScreenNavigation.editEvent(eventId: Long, occurrenceStartUtcMillis: Long) =
    open(Routes.editorForEdit(eventId, occurrenceStartUtcMillis))
