package io.luftaquila.hometty

import androidx.compose.ui.test.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.luftaquila.hometty.resources.R as TextR
import io.luftaquila.hometty.resources.text
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TourTest : LauncherTest() {
    @After fun stop(): Unit = runBlocking { storage.putState(mapOf("tour" to "")) }

    @Test
    fun theTourRunsFromOpeningAnAppToTheSettings(): Unit = runBlocking {
        val session = requireNotNull(homeTerminal().session)
        fun shows(id: Int) = context.getString(id) in visibleText(session)
        withTimeout(5000) { session.atPrompt.first { it } }
        session.write("clear; tour\n")
        waitFor("the first step", session) { shows(TextR.string.tour_open_title) && session.atPrompt.value }
        assertFalse(shows(TextR.string.tour_alias_title))
        session.write("mixedcaseapp\n")
        waitFor("the second step", session, 10000) { shows(TextR.string.tour_alias_title) }
        returnToLauncher(session)
        session.write("alias zz='calc 40 + 2'\n")
        waitFor("the saved alias", session) { storage.find("alias", "zz") != null && session.atPrompt.value }
        assertFalse("Saving alone is not enough", shows(TextR.string.tour_settings_title))
        session.write("zz\n")
        waitFor("the third step", session) { shows(TextR.string.tour_settings_title) && session.atPrompt.value }
        openSettings()
        waitFor("the end", session) { shows(TextR.string.tour_end_title) }
        assertEquals("", storage.getState("tour"))
        val model = model
        compose.runOnUiThread { model.back() }
        waitFor("the prompt", session) { session.atPrompt.value }
    }

    @Test
    fun theFirstScreenStaysUntilDoneAndThenStartsTheTour(): Unit = runBlocking {
        val session = requireNotNull(homeTerminal().session)
        withTimeout(5000) { session.atPrompt.first { it } }
        val preferences = context.getSharedPreferences("launcher", android.content.Context.MODE_PRIVATE)
        val model = model
        try {
            preferences.edit().putBoolean("startDone", false).commit()
            compose.runOnUiThread { model.navigate(Route.Start) }
            compose.onNodeWithTag("startDone").assertIsDisplayed()
            // The same MAIN intent as when hometty becomes the home app.
            returnToLauncher(session)
            assertEquals(Route.Start, model.route.value)
            compose.onNodeWithTag("startDone").performClick()
            waitFor("the tour", session) { context.getString(TextR.string.tour_open_title) in visibleText(session) }
            assertEquals(Route.Home, model.route.value)
        } finally {
            preferences.edit().putBoolean("startDone", true).commit()
        }
    }

    @Test
    fun aStoppedTourStaysQuiet(): Unit = runBlocking {
        val session = requireNotNull(homeTerminal().session)
        withTimeout(5000) { session.atPrompt.first { it } }
        session.write("clear; tour > /dev/null; tour stop\n")
        val title = context.getString(TextR.string.tour_settings_title)
        waitFor("the stopped tour", session) { storage.getState("tour") == "" && session.atPrompt.value }
        session.write("alias zz='calc 1'; zz\n")
        waitFor("the alias", session) { storage.find("alias", "zz") != null && session.atPrompt.value }
        assertFalse(visibleText(session), title in visibleText(session))
    }
}
