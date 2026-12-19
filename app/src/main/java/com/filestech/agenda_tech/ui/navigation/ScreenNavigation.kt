package com.filestech.agenda_tech.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable

/**
 * The moves one screen may ask for, obeyed only while that screen is the one on top.
 *
 * A screen that is leaving is still drawn, and still takes taps, for the length of the transition. Up to
 * 1.5.1 a second tap on "Back" in that time also removed the month view underneath: nothing was left to
 * show, a white screen until the app was left and opened again (seen on 2026-12-19). A double tap on an
 * event opened the editor twice, one over the other.
 *
 * On top, and not "resumed": the editor closes by itself once its event is saved, whether or not the
 * app is in front at that moment, and nothing would ask it a second time.
 */
@Stable
class ScreenNavigation(private val controller: NavHostController, private val entry: NavBackStackEntry) {

    fun open(route: String) {
        if (isOnTop()) controller.navigate(route)
    }

    fun back() {
        if (isOnTop()) controller.popBackStack()
    }

    /** By id: choosing again the view already shown replaces its entry with a copy, under the same id. */
    private fun isOnTop(): Boolean = controller.currentBackStackEntry?.id == entry.id
}

/** A destination whose screen moves through its own [ScreenNavigation], never through [controller] itself. */
fun NavGraphBuilder.screen(
    controller: NavHostController,
    route: String,
    arguments: List<NamedNavArgument> = emptyList(),
    content: @Composable ScreenNavigation.() -> Unit,
) {
    composable(route, arguments) { entry ->
        remember(controller, entry) { ScreenNavigation(controller, entry) }.content()
    }
}
