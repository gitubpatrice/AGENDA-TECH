package com.filestech.agenda_tech.ui.navigation

import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A second tap that reaches a screen already leaving must do nothing: see [ScreenNavigation].
 *
 * A real `NavHost`, and the production [screen]. The clock is stopped between the two taps: the first one
 * has changed the screen, and nothing is drawn yet, so the second falls on the screen being left, as a
 * quick finger's does during the transition.
 */
@RunWith(AndroidJUnit4::class)
class ScreenNavigationTest {

    @get:Rule
    val compose = createComposeRule()

    private lateinit var controller: NavHostController

    @Before
    fun setUp() {
        compose.setContent {
            controller = rememberNavController()
            NavHost(controller, startDestination = HOME) {
                screen(controller, HOME) {
                    Button(onClick = { open(DETAIL) }, Modifier.testTag(HOME)) { Text("open") }
                }
                screen(controller, DETAIL) {
                    Button(onClick = ::back, Modifier.testTag(DETAIL)) { Text("back") }
                }
                screen(controller, CLOSES_ITSELF) {
                    LaunchedEffect(Unit) { back() }
                }
            }
        }
    }

    private fun tapTwice(tag: String) {
        compose.onNodeWithTag(tag).assertIsDisplayed()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag(tag).performClick()
        compose.onNodeWithTag(tag).performClick()
        compose.mainClock.autoAdvance = true
    }

    @Test
    fun twoQuickTapsOnBackStopAtTheScreenUnderneath() {
        compose.onNodeWithTag(HOME).performClick()

        tapTwice(DETAIL)

        compose.onNodeWithTag(HOME).assertIsDisplayed()
    }

    @Test
    fun twoQuickTapsOpenAScreenOnce() {
        tapTwice(HOME)

        compose.onNodeWithTag(DETAIL).performClick()

        compose.onNodeWithTag(HOME).assertIsDisplayed()
    }

    /** The "Week" tab tapped while on the week view: its events must still open. */
    @Test
    fun aScreenChosenAgainWhileShownStillOpensTheOthers() {
        compose.runOnIdle { controller.navigate(HOME) { launchSingleTop = true } }

        compose.onNodeWithTag(HOME).performClick()

        compose.onNodeWithTag(DETAIL).assertIsDisplayed()
    }

    /** What the editor does once its event is saved, here before its screen has even finished arriving. */
    @Test
    fun aScreenOnTopMayLeaveByItselfAtAnyTime() {
        compose.runOnIdle { controller.navigate(CLOSES_ITSELF) }

        compose.onNodeWithTag(HOME).assertIsDisplayed()
        compose.runOnIdle { assertThat(controller.currentDestination?.route).isEqualTo(HOME) }
    }

    private companion object {
        const val HOME = "home"
        const val DETAIL = "detail"
        const val CLOSES_ITSELF = "closes_itself"
    }
}
