package com.filestech.agenda_tech.ui.navigation

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/** Going from one calendar view to another, and to a day of the month widget, on a real back stack. */
@RunWith(AndroidJUnit4::class)
class CalendarViewNavigationTest {

    @get:Rule
    val compose = createComposeRule()

    private lateinit var controller: NavHostController
    private val day = LocalDate.of(2027, 1, 31)

    @Before
    fun setUp() {
        compose.setContent {
            controller = rememberNavController()
            NavHost(controller, startDestination = Routes.MONTH) {
                listOf(Routes.MONTH, Routes.WEEK, Routes.AGENDA, Routes.EDITOR).forEach { composable(it) {} }
                val date = navArgument(Routes.ARG_DATE) { type = NavType.LongType; defaultValue = Long.MIN_VALUE }
                composable(Routes.DAY_PATTERN, arguments = listOf(date)) {}
            }
        }
    }

    private fun go(move: NavHostController.() -> Unit) {
        compose.runOnIdle { controller.move() }
        compose.waitForIdle()
    }

    /** The screens from the top down to the first, found by going back. */
    private fun stack(): List<String?> = buildList {
        do {
            compose.runOnIdle { add(controller.currentDestination?.route) }
            val more = compose.runOnIdle { controller.previousBackStackEntry != null }
            if (more) go { popBackStack() }
        } while (more)
    }

    private fun shownDay(): Long? = compose.runOnIdle { controller.currentBackStackEntry?.arguments?.getLong(Routes.ARG_DATE) }

    @Test
    fun theMonthStaysUnderTheOtherViews() {
        listOf(CalendarView.WEEK, CalendarView.DAY, CalendarView.AGENDA, CalendarView.DAY).forEach { go { switchCalendarView(it) } }
        assertThat(stack()).containsExactly(Routes.DAY_PATTERN, Routes.MONTH).inOrder()

        listOf(CalendarView.WEEK, CalendarView.MONTH, CalendarView.MONTH).forEach { go { switchCalendarView(it) } }
        assertThat(stack()).containsExactly(Routes.MONTH)
    }

    @Test
    fun aDayOpensOnItsDateEvenOverAnotherDay() {
        go { switchCalendarView(CalendarView.DAY) }
        assertThat(shownDay()).isEqualTo(Long.MIN_VALUE)

        go { openDay(day) }
        assertThat(shownDay()).isEqualTo(day.toEpochDay())
        go { openDay(day.plusDays(1)) }
        assertThat(shownDay()).isEqualTo(day.plusDays(1).toEpochDay())

        assertThat(stack()).containsExactly(Routes.DAY_PATTERN, Routes.MONTH).inOrder()
    }

    /** An event being typed is found again under the day, whatever view is chosen there. */
    @Test
    fun aDayOpenedOverTheEditorNeverTakesItAway() {
        go { navigate(Routes.EDITOR) }
        go { openDay(day) }
        go { switchCalendarView(CalendarView.WEEK) }
        go { switchCalendarView(CalendarView.AGENDA) }

        assertThat(stack()).containsExactly(Routes.AGENDA, Routes.EDITOR, Routes.MONTH).inOrder()
    }
}
