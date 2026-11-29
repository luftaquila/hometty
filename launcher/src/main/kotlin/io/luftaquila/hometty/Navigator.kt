package io.luftaquila.hometty

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Which screen is open, and the screens back returns to. */
class Navigator(start: Route = Route.Home) {
    private val _route = MutableStateFlow(start)
    val route: StateFlow<Route> = _route.asStateFlow()
    private val history = mutableListOf<Route>()

    /** Screens that back can return to, oldest first. */
    val backStack: List<Route>
        get() = history.toList()

    /** Opens [destination]; false when it is open already. Home clears the history. */
    fun navigate(destination: Route): Boolean {
        if (destination == _route.value) return false
        if (destination == Route.Home) history.clear() else history.add(_route.value)
        _route.value = destination
        return true
    }

    /** Returns to the previous screen, or home without one. */
    fun back() {
        _route.value = history.removeLastOrNull() ?: Route.Home
    }

    /** Opens [destination] with no history behind it. */
    fun reset(destination: Route) {
        history.clear()
        _route.value = destination
    }
}
