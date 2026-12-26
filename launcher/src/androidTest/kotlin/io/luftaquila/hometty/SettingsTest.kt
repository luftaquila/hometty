package io.luftaquila.hometty

import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.luftaquila.hometty.core.get
import io.luftaquila.hometty.resources.R as TextR
import io.luftaquila.hometty.resources.message
import io.luftaquila.hometty.resources.text
import io.luftaquila.hometty.ui.settings.LICENSES
import io.luftaquila.hometty.ui.settings.settingsColors
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsTest : LauncherTest() {
    @Test
    fun translationsFollowAndroidLocaleAndKeepFormattingArguments() {
        fun localized(tag: String): android.content.Context {
            val config = android.content.res.Configuration(context.resources.configuration)
            config.setLocales(android.os.LocaleList.forLanguageTags(tag))
            return context.createConfigurationContext(config)
        }
        val en = localized("en")
        val ko = localized("ko")
        val fallback = localized("fr")
        assertEquals("Set default home app", en.getString(TextR.string.home_default_choose))
        assertEquals("기본 홈 앱 설정", ko.getString(TextR.string.home_default_choose))
        assertEquals(
            en.getString(TextR.string.home_default_choose),
            fallback.getString(TextR.string.home_default_choose),
        )
        assertEquals("저장", ko.getString(TextR.string.label_save))
        assertEquals("Save", en.getString(TextR.string.label_save))
        assertEquals("1 entry", en.resources.getQuantityString(TextR.plurals.entries_count, 1, 1))
        assertEquals("항목 2개", ko.resources.getQuantityString(TextR.plurals.entries_count, 2, 2))
        assertTrue(ko.message(io.luftaquila.hometty.core.UserMessage("error_minimum", 10)).contains("10"))
        // Every name the app looks up at run time (Context.text) must resolve.
        val keys =
            io.luftaquila.hometty.core.Settings.all.flatMap { listOf(it.title, it.description) } +
                io.luftaquila.hometty.core.Commands.all.flatMap { spec ->
                    listOf(spec.summary, spec.group) +
                        spec.forms.flatMap { form -> form.options.map { it.description } }
                } +
                listOf(io.luftaquila.hometty.core.Cli.help, io.luftaquila.hometty.core.Cli.version).map { it.description } +
                listOf("cli_usage", "cli_options", "cli_option_order", "label_help_footer") +
                io.luftaquila.hometty.core.Collections.all.flatMap {
                    listOf(it.title, it.description) + it.fields.map { field -> field.label }
                }
        for (key in keys.filter { Regex("[a-z]+_[a-z0-9_]+").matches(it) }) {
            assertNotEquals(key, en.text(key))
            assertNotEquals(key, ko.text(key))
        }
        assertTrue(io.luftaquila.hometty.core.Cli.help("apps", text = ko::text).contains("사용법:"))
    }

    @Test
    fun configCommandOpensSearchableGuiAndPersistsChanges() {
        val terminal = homeTerminal()
        compose.runOnUiThread {
            val connection = terminal.onCreateInputConnection(android.view.inputmethod.EditorInfo())
            connection.commitText("config", 1)
            terminal.dispatchKeyEvent(
                android.view.KeyEvent(
                    android.view.KeyEvent.ACTION_DOWN,
                    android.view.KeyEvent.KEYCODE_ENTER,
                )
            )
        }
        compose.waitUntil(5000) {
            compose.onAllNodesWithTag("settingsSearch").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("settingsSearch").performTextInput("home.username")
        compose.onNodeWithTag("search:home.username").performClick()
        compose.onNodeWithTag("setting:home.username").performClick()
        compose.onAllNodes(hasSetTextAction()).onLast().performTextReplacement("검증사용자")
        compose.onNodeWithText(context.getString(TextR.string.label_save)).performClick()
        compose.waitUntil(5000) {
            runBlocking { storage.snapshot().string("home.username") == "검증사용자" }
        }
        compose.onNodeWithText("검증사용자").assertExists()
    }

    @Test
    fun draculaPreviewCancelsWithoutSavingAndAppliesAtomically(): Unit = runBlocking {
        storage.update(io.luftaquila.hometty.core.Themes.values("default"))
        openSettings("config appearance")
        compose.onNodeWithText(context.getString(TextR.string.label_theme_presets)).performClick()
        compose.onNodeWithTag("theme:dracula").performScrollTo().performClick()
        assertEquals("#000000", storage.snapshot().string("appearance.background"))
        compose.onNodeWithText(context.getString(TextR.string.label_cancel)).performClick()
        assertEquals("#000000", storage.snapshot().string("appearance.background"))
        compose.onNodeWithText(context.getString(TextR.string.label_theme_presets)).performClick()
        compose.onNodeWithTag("theme:dracula").performScrollTo().performClick()
        compose.onNodeWithTag("themeSave").performClick()
        compose.waitUntil(5000) {
            runBlocking { io.luftaquila.hometty.core.Themes.selected(storage.snapshot()) == "dracula" }
        }
        assertEquals("#BD93F9", io.luftaquila.hometty.core.Themes.accent(storage.snapshot()))
    }

    @Test
    fun settingsSearchFocusesOneAccessibleSwitchWithoutOpeningAnEditor(): Unit = runBlocking {
        storage.set("input.toolbar", "false")
        openSettings()
        compose.onNodeWithTag("settingsSearch").performTextInput("input.toolbar")
        compose.onNodeWithTag("search:input.toolbar").performClick()
        compose.onNodeWithTag("setting:input.toolbar").assertIsOff().performClick()
        compose.waitUntil(5000) { runBlocking { storage.snapshot().bool("input.toolbar") } }
        // DataStore can finish before its Flow reaches the rendered switch.
        compose.waitUntil(5000) {
            compose.onAllNodes(hasTestTag("setting:input.toolbar") and isOn()).fetchSemanticsNodes().size == 1
        }
        compose.onNodeWithTag("setting:input.toolbar").assertIsOn()
        compose.onNodeWithText("input.toolbar").assertDoesNotExist()
        compose.onNodeWithText(context.getString(TextR.string.label_save)).assertDoesNotExist()
        compose.onNodeWithTag("setting:input.toolbar").performClick()
        compose.waitUntil(5000) { runBlocking { !storage.snapshot().bool("input.toolbar") } }
    }

    @Test
    fun homeFolderThatCannotBeOpenedIsNotSaved(): Unit = runBlocking {
        val missing = File(context.filesDir, "missing-home").apply { deleteRecursively() }
        val failure = runCatching { storage.update(mapOf("terminal.home" to missing.path)) }
        assertEquals("error_home_folder", (failure.exceptionOrNull() as? io.luftaquila.hometty.core.UserMessage)?.key)
        assertEquals("", storage.snapshot().string("terminal.home"))
        val folder = File(context.filesDir, "home").apply { mkdirs() }
        storage.update(mapOf("terminal.home" to folder.path))
        assertEquals(folder.path, storage.snapshot().string("terminal.home"))
    }

    @Test
    fun homeFolderIsPickedFromFoldersTheShellCanEnter(): Unit = runBlocking {
        val home = File(context.filesDir, "home").apply { mkdirs() }
        val picked = File(home, "picked-home").apply { mkdirs() }
        val model = model
        compose.runOnUiThread { model.openSetting("terminal.home") }
        compose.waitUntil(5000) {
            compose.onAllNodesWithTag("setting:terminal.home").fetchSemanticsNodes().isNotEmpty()
        }
        // The opened setting is also shown highlighted at the top, so it can appear twice.
        compose.onAllNodesWithTag("setting:terminal.home").onFirst().performClick()
        compose.onNodeWithText(context.getString(TextR.string.label_folder_app)).performClick()
        compose.waitUntil(5000) {
            compose.onAllNodesWithTag("folder:picked-home").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("folder:picked-home").performClick()
        compose.onNodeWithTag("folderPath").assertTextEquals(picked.path)
        compose.onNodeWithTag("useFolder").performClick()
        compose.waitUntil(5000) {
            runBlocking { storage.snapshot().string("terminal.home") == picked.path }
        }
        picked.delete()
    }

    @Test
    fun backReturnsToTheSettingsScrollPosition() {
        val model = model
        fun offset() =
            compose
                .onNode(hasScrollToIndexAction())
                .fetchSemanticsNode()
                .config[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange]
                .value()
        compose.runOnUiThread { model.navigate(Route.SettingsPage("terminal")) }
        compose.waitForIdle()
        compose.onNode(hasScrollToIndexAction()).performTouchInput { swipeUp() }
        compose.waitForIdle()
        val scrolled = offset()
        assertTrue(scrolled > 0f)
        // Open a page from the list, then come back.
        compose.runOnUiThread { model.navigate(Route.Manage("alias")) }
        compose.waitForIdle()
        compose.runOnUiThread { model.back() }
        compose.waitForIdle()
        assertEquals(scrolled, offset(), 1f)
        // A fresh visit starts at the top again.
        compose.runOnUiThread { model.back() }
        compose.waitForIdle()
        compose.runOnUiThread { model.navigate(Route.SettingsPage("terminal")) }
        compose.waitForIdle()
        assertEquals(0f, offset(), 1f)
    }

    @Test
    fun aboutOpensLicensesAndDonations() {
        val model = model
        // Every listed license has its text in the APK.
        LICENSES.forEach { context.assets.open(it.asset).close() }
        compose.runOnUiThread { model.navigate(Route.About) }
        compose.onNodeWithText(BuildConfig.VERSION_NAME).assertExists()
        compose.onNodeWithText(context.getString(TextR.string.label_open_source_notices)).performClick()
        compose.onNodeWithText("BusyBox").performClick()
        compose.onNodeWithText("GNU GENERAL PUBLIC LICENSE", substring = true).assertExists()
        compose.onNodeWithText(context.getString(TextR.string.label_close)).performClick()
        compose.onNodeWithText("GNU GENERAL PUBLIC LICENSE", substring = true).assertDoesNotExist()
        compose.runOnUiThread { model.back() }
        compose.onNodeWithText(context.getString(TextR.string.donate_title)).performClick()
        compose.onNodeWithText(context.getString(TextR.string.donate_headline)).assertExists()
        val play = compose.onNodeWithText("Google Play")
        if (BuildConfig.FLAVOR == "play") play.assertExists() else play.assertDoesNotExist()
        compose.onNodeWithText("GitHub Sponsors").assertExists()
    }

    @Test
    fun displaySettingsOfferTheAppLanguages() {
        // Per-app languages, and the row for them, start at Android 13.
        Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU)
        val model = model
        val label = context.getString(TextR.string.label_app_language)
        compose.runOnUiThread { model.navigate(Route.SettingsPage("appearance")) }
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(label))
        compose.onNodeWithText(label).performClick()
        compose.onNodeWithText("English").assertExists()
        compose.onNodeWithText("한국어").assertExists()
        compose.onNodeWithText(context.getString(TextR.string.label_cancel)).performClick()
        compose.onNodeWithText("한국어").assertDoesNotExist()
    }

    @Test
    fun unknownAndInvalidLocalSettingsDoNotDiscardValidPreferences(): Unit = runBlocking {
        val settings =
            io.luftaquila.hometty.data.SettingsSerializer.readFrom(
                ByteArrayInputStream(
                    // Unknown keys and values out of range fall back to their defaults.
                    """{"version":1,"values":{"terminal.busyboxEnabled":"false","notifications.title":"old","appearance.fontSize":"18","terminal.maxLines":"0"}}"""
                        .toByteArray()
                )
            )
        assertEquals(18, settings[io.luftaquila.hometty.core.Settings.fontSize])
        assertEquals(setOf("appearance.fontSize"), settings.values.keys)
    }

    @Test
    fun searchRevealsDisabledFeatureAndChangedSettingsCanBeReset(): Unit = runBlocking {
        storage.set("rss.enabled", "false")
        openSettings()
        compose.onNodeWithTag("settingsSearch").performTextInput("rss.intervalMinutes")
        compose.onNodeWithTag("search:rss.intervalMinutes").performClick()
        compose.onNodeWithTag("setting:rss.intervalMinutes").assertDoesNotExist()
        compose.onAllNodesWithTag("setting:rss.enabled").onFirst().performClick()
        compose.waitUntil(5000) {
            compose.onAllNodesWithTag("setting:rss.intervalMinutes").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("setting:rss.intervalMinutes").performClick()
        compose.onAllNodes(hasSetTextAction()).onLast().performTextReplacement("45")
        compose.onNodeWithText(context.getString(TextR.string.label_save)).performClick()
        compose.waitUntil(5000) {
            runBlocking { storage.snapshot().string("rss.intervalMinutes") == "45" }
        }
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithTag("settingsSearch").performTextClearance()
        // Changed settings sit in History and data, beside resetting everything.
        compose
            .onNodeWithTag("settingsList")
            .performScrollToNode(hasText(context.getString(TextR.string.section_data)))
        compose.onNodeWithText(context.getString(TextR.string.section_data)).performClick()
        compose
            .onNodeWithTag("settingsList")
            .performScrollToNode(hasText(context.getString(TextR.string.settings_changed)))
        compose.onNodeWithText(context.getString(TextR.string.settings_changed)).performClick()
        compose
            .onNodeWithTag("settingsList")
            .performScrollToNode(hasTestTag("changed:rss.intervalMinutes"))
        compose
            .onNodeWithTag("changed:rss.intervalMinutes")
            .onChildren()
            .filter(hasClickAction())
            .onFirst()
            .performClick()
        compose.waitUntil(5000) {
            runBlocking { storage.snapshot().string("rss.intervalMinutes") == "60" }
        }
    }

    @Test
    fun lowContrastTerminalColorsKeepSettingsReadable() {
        val snapshot =
            io.luftaquila.hometty.core.SettingsSnapshot(
                values =
                    mapOf(
                        "appearance.background" to "#FFFFFF",
                        "appearance.foreground" to "#FFFFFF",
                        "appearance.input" to "#FFFFFF",
                    )
            )
        val scheme = settingsColors(snapshot)
        fun contrast(
            a: androidx.compose.ui.graphics.Color,
            b: androidx.compose.ui.graphics.Color,
        ): Float {
            val x = a.luminance()
            val y = b.luminance()
            return (maxOf(x, y) + .05f) / (minOf(x, y) + .05f)
        }
        assertTrue(contrast(scheme.onSurface, scheme.surface) >= 4.5f)
        assertTrue(contrast(scheme.onSurfaceVariant, scheme.surfaceContainerHigh) >= 4.5f)
        assertTrue(contrast(scheme.primary, scheme.surfaceContainerHigh) >= 4.5f)
        assertTrue(contrast(scheme.onPrimary, scheme.primary) >= 4.5f)
    }

    @Test
    fun appearanceRecoveryPreservesPromptIdentity(): Unit = runBlocking {
        storage.set("home.username", "keep-my-prompt")
        storage.set("appearance.fontSize", "18")
        openSettings("config appearance")
        compose
            .onNodeWithTag("settingsList")
            .performScrollToNode(hasText(context.getString(TextR.string.label_recover_appearance)))
        compose.onNodeWithText(context.getString(TextR.string.label_recover_appearance)).performClick()
        compose
            .onNode(hasText(context.getString(TextR.string.label_reset_2)) and hasClickAction())
            .performClick()
        compose.waitUntil(5000) {
            runBlocking { storage.snapshot()[io.luftaquila.hometty.core.Settings.fontSize] == 14 }
        }
        assertEquals("keep-my-prompt", storage.snapshot().string("home.username"))
    }

    @Test
    fun fullScreenHidesOnlyTheStatusBarSoGesturesWorkAtOnce(): Unit = runBlocking {
        fun bars() =
            compose.runOnUiThread {
                androidx.core.view.ViewCompat.getRootWindowInsets(compose.activity.window.decorView)
                    ?.let {
                        it.isVisible(androidx.core.view.WindowInsetsCompat.Type.statusBars()) to
                            it.isVisible(androidx.core.view.WindowInsetsCompat.Type.navigationBars())
                    }
            }
        storage.set("appearance.fullscreen", "true")
        try {
            // With the navigation bar hidden too, the first gesture would only show the bars.
            withTimeoutOrNull(5000) { while (bars() != (false to true)) delay(100) }
                ?: fail("status and navigation bars visible: ${bars()}")
        } finally {
            storage.reset("appearance.fullscreen")
        }
        withTimeoutOrNull(5000) { while (bars() != (true to true)) delay(100) }
            ?: fail("bars after full screen: ${bars()}")
    }

    @Test
    fun formatEditorsListTheirPlaceholdersAndInsertThem() {
        val model = model
        // The format shows only while notifications are on.
        runBlocking { storage.reset("notifications.enabled") }
        compose.runOnUiThread { model.navigate(Route.SettingsPage("apps")) }
        compose.onNodeWithTag("settingsList").performScrollToNode(hasTestTag("setting:notifications.format"))
        compose.onNodeWithTag("setting:notifications.format").performClick()
        // The placeholders are in the dialog's field, the last one: search sits behind it.
        val field = compose.onAllNodes(hasSetTextAction()).onLast()
        field.performTextReplacement("AB")
        field.performTextInputSelection(androidx.compose.ui.text.TextRange(1))
        waitForKeyboard()
        // A placeholder goes in at the cursor, not at the end.
        compose.onNodeWithTag("placeholder:{package}").performScrollTo().performClick()
        field.assert(hasText("A{package}B"))
        compose.onNodeWithText(context.getString(TextR.string.label_cancel)).performClick()
        assertFalse(
            runBlocking { storage.snapshot() }.string("notifications.format").contains("{package}")
        )
    }

    @Test
    fun recordEditorsInsertPlaceholdersAtTheCursor() {
        val model = model
        compose.runOnUiThread { model.navigate(Route.Manage("alias")) }
        compose.onNodeWithText(context.getString(TextR.string.label_add)).performClick()
        // The command field: the name field comes first.
        val command = compose.onAllNodes(hasSetTextAction()).onLast()
        command.performTextReplacement("echo  end")
        command.performTextInputSelection(androidx.compose.ui.text.TextRange(5))
        waitForKeyboard()
        compose.onNodeWithTag("placeholder:\${1}").performScrollTo().performClick()
        command.assert(hasText("echo \${1} end"))
    }

    @Test
    fun choosingOpenWeatherAsksForItsKeyInTheSameDialog() {
        val secrets = io.luftaquila.hometty.data.Secrets(context)
        val saved = runCatching { secrets.get("weatherKey") }.getOrNull()
        secrets.set("weatherKey", "")
        val model = model
        compose.runOnUiThread { model.navigate(Route.SettingsPage("tools")) }
        try {
            compose.onNodeWithTag("settingsList").performScrollToNode(hasTestTag("setting:weather.provider"))
            compose.onNodeWithTag("setting:weather.provider").performClick()
            // wttr.in needs no key, so there is nothing to type until OpenWeather is picked.
            compose.onNodeWithTag("weatherKey").assertDoesNotExist()
            compose.onNodeWithTag("weatherProvider:openweather").performClick()
            val save = compose.onNodeWithText(context.getString(TextR.string.label_save))
            save.assertIsNotEnabled()
            compose.onNodeWithTag("openWeatherSite").assertExists()
            compose.onNodeWithTag("weatherKey").performTextInput("TESTKEY")
            save.assertIsEnabled().performClick()
            compose.waitUntil(5000) {
                runBlocking { storage.snapshot() }.string("weather.provider") == "openweather"
            }
            assertEquals("TESTKEY", secrets.get("weatherKey"))
        } finally {
            secrets.set("weatherKey", saved.orEmpty())
        }
    }

    @Test
    fun lineLimitsMoveInStepsOfAThousand() {
        val model = model
        runBlocking { storage.reset("terminal.maxLines") }
        compose.runOnUiThread { model.navigate(Route.SettingsPage("terminal")) }
        compose.onNodeWithTag("settingsList").performScrollToNode(hasTestTag("setting:terminal.maxLines"))
        compose.onNodeWithTag("setting:terminal.maxLines").performClick()
        // In the dialog and in the row behind it.
        compose.onAllNodesWithText(context.getString(TextR.string.settings_lines, 10000)).onFirst().assertExists()
        compose.onNodeWithTag("sliderIncrease").performClick()
        compose.onNodeWithText(context.getString(TextR.string.settings_lines, 11000)).assertExists()
        compose.onNodeWithText(context.getString(TextR.string.label_save)).performClick()
        compose.waitUntil(5000) { runBlocking { storage.snapshot() }.string("terminal.maxLines") == "11000" }
    }

    @Test
    fun backupRoundTripAndMalformedImportDoNotLoseData() = runBlocking {
        storage.put("note", "integration-note", mapOf("text" to "보존할 메모"))
        storage.set("home.username", "backup-user")
        storage.set("terminal.rootEnabled", "true")
        val bytes = ByteArrayOutputStream().also { storage.export(it) }.toByteArray()
        storage.set("home.username", "changed")
        storage.restore(storage.inspect(ByteArrayInputStream(bytes)))
        assertEquals("backup-user", storage.snapshot().string("home.username"))
        assertEquals("보존할 메모", storage.find("note", "integration-note")?.fields?.get("text"))
        // A restored backup never turns root on.
        assertFalse(storage.snapshot().bool("terminal.rootEnabled"))
        assertThrows(IllegalArgumentException::class.java) {
            storage.inspect(ByteArrayInputStream(byteArrayOf(1, 2, 3)))
        }
        assertNotNull(storage.find("note", "integration-note"))
    }
}
