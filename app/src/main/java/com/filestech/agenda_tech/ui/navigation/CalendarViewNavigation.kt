package com.filestech.agenda_tech.ui.navigation

import androidx.navigation.NavHostController
import java.time.LocalDate

/** Switch between the sibling calendar views, keeping Month as the single back-stack base. */
internal fun NavHostController.switchCalendarView(view: CalendarView) = showInPlaceOfView(view.route, singleTop = true)

/** The day view on [date]. Always a new one, even over another day's: a view keeps the day it was opened on. */
internal fun NavHostController.openDay(date: LocalDate) =
    showInPlaceOfView(Routes.day(date.toEpochDay()), singleTop = false)

/**
 * Replaces the calendar view on top, if it is not the month, and nothing below it. Popping down to the month,
 * as this did up to 1.6.0, took along an event being typed when the day tapped in the month widget had opened
 * over it: one tab chosen there, and the text was gone.
 */
private fun NavHostController.showInPlaceOfView(route: String, singleTop: Boolean) {
    val shown = currentDestination
    navigate(route) {
        if (shown != null && shown.route in REPLACED_VIEWS) popUpTo(shown.id) { inclusive = true }
        launchSingleTop = singleTop
    }
}

private val REPLACED_VIEWS = setOf(Routes.WEEK, Routes.DAY_PATTERN, Routes.AGENDA)
