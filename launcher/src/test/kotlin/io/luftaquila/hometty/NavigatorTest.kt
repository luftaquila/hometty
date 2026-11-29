package io.luftaquila.hometty

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigatorTest {
    @Test
    fun backReturnsThroughTheScreensOpenedThenHome() {
        val navigator = Navigator()
        navigator.navigate(Route.SettingsPage())
        navigator.navigate(Route.Theme)
        assertEquals(listOf(Route.Home, Route.SettingsPage()), navigator.backStack)
        navigator.back()
        assertEquals(Route.SettingsPage(), navigator.route.value)
        navigator.back()
        navigator.back()
        assertEquals(Route.Home, navigator.route.value)
    }

    @Test
    fun theOpenScreenIsNotOpenedTwiceAndHomeClearsTheHistory() {
        val navigator = Navigator()
        assertTrue(navigator.navigate(Route.Apps))
        assertFalse(navigator.navigate(Route.Apps))
        navigator.navigate(Route.Home)
        assertEquals(emptyList<Route>(), navigator.backStack)
    }

    @Test
    fun resetLeavesNoHistory() {
        val navigator = Navigator(Route.Start)
        navigator.navigate(Route.SettingsPage())
        navigator.reset(Route.Home)
        assertEquals(Route.Home, navigator.route.value)
        assertEquals(emptyList<Route>(), navigator.backStack)
    }
}
