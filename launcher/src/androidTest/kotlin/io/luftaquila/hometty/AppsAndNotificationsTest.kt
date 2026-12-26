package io.luftaquila.hometty

import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.luftaquila.hometty.core.get
import io.luftaquila.hometty.platform.NetworkData
import io.luftaquila.hometty.platform.PlatformDependencies
import io.luftaquila.hometty.resources.R as TextR
import io.luftaquila.hometty.resources.message
import io.luftaquila.hometty.resources.text
import io.luftaquila.hometty.ui.color
import io.luftaquila.hometty.ui.settings.settingsSection
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppsAndNotificationsTest : LauncherTest() {
    @Test
    fun appListAndTypedNamesLaunchSeparateActivities(): Unit = runBlocking {
        // A typed name opens one app of that name, so only this test APK may have these.
        for (label in listOf("Mixed Case App", "한글 테스트 앱"))
            assertOnlyPackageNamed(
                android.content.Intent(android.content.Intent.ACTION_MAIN)
                    .addCategory(android.content.Intent.CATEGORY_LAUNCHER),
                label,
                InstrumentationRegistry.getInstrumentation().context.packageName,
            )
        val terminal = homeTerminal()
        val session = requireNotNull(terminal.session)
        val list = File(context.filesDir, "home/app-list.txt").apply { delete() }
        session.write("apps -l > '$list'\n")
        withTimeout(5000) {
            while (!list.exists() || !list.readText().contains("한글 테스트 앱")) delay(50)
        }
        assertTrue(list.readText(), list.readText().contains("Mixed Case App"))
        withTimeout(5000) { session.atPrompt.first { it } }
        // The probe apps are activities of this test APK.
        val probes = InstrumentationRegistry.getInstrumentation().context.packageName
        for (name in listOf("mixedcaseapp", "mixed case app", "한글 테스트 앱", "한글테스트앱")) {
            session.write("$name\n")
            waitFor("$name to open", session, 8000) { focused(probes) }
            returnToLauncher(session)
        }
        session.write("apps --gui\n")
        compose.waitUntil(5000) {
            compose
                .onAllNodesWithText(context.getString(TextR.string.label_search_apps))
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        compose.onNode(hasSetTextAction()).performTextInput("Mixed Case")
        compose.onNodeWithText("Mixed Case App").assertExists()
    }

    @Test
    fun ruleEditorPicksAnAppByNameAndStoresItsPackage(): Unit = runBlocking {
        val app = io.luftaquila.hometty.platform.DeviceAccess(context).apps().first()
        storage.find("notificationRule", app.label)?.let {
            storage.remove("notificationRule", app.label)
        }
        val model = model
        compose.runOnUiThread { model.navigate(Route.Manage("notificationRule")) }
        compose.onNodeWithText(context.getString(TextR.string.label_add)).performClick()
        compose.onNodeWithTag("entryApps").performClick()
        compose.onNodeWithTag("appPickerSearch").performTextInput(app.label)
        compose.onNodeWithTag("pick:${app.packageName}").performClick()
        compose.onNodeWithTag("appPickerSave").performClick()
        // The rule is named after the chosen app.
        compose.onNodeWithTag("entrySave").performClick()
        compose.waitUntil(5000) {
            runBlocking { storage.find("notificationRule", app.label) != null }
        }
        assertEquals(
            app.packageName,
            storage.find("notificationRule", app.label)!!.fields["package"],
        )
        // The list shows the package beside the rule's name rather than the app name again.
        compose.waitUntil(5000) {
            compose.onAllNodesWithTag("entry:${app.label}").fetchSemanticsNodes().isNotEmpty()
        }
        val texts =
            compose
                .onNodeWithTag("entry:${app.label}")
                .fetchSemanticsNode()
                .config[androidx.compose.ui.semantics.SemanticsProperties.Text]
                .map { it.text }
        assertEquals(listOf(app.label, app.packageName), texts.take(2))
    }

    @Test
    fun aNotificationLineOpensItsNotificationAndCanHideItsApp(): Unit = runBlocking {
        val hub = (context.applicationContext as PlatformDependencies).notifications
        // A real cross-package PendingIntent, without starting the system Settings app.
        val packageName = InstrumentationRegistry.getInstrumentation().context.packageName
        storage.set("notifications.enabled", "true")
        val terminal = homeTerminal()
        val session = requireNotNull(terminal.session)
        val model = model
        val intent =
            android.app.PendingIntent.getActivity(
                context,
                0,
                android.content.Intent().setClassName(packageName, LaunchProbeActivity::class.java.name)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                android.app.PendingIntent.FLAG_IMMUTABLE,
            )
        val content = io.luftaquila.hometty.core.NotificationContent(packageName, "Test App", "Ann", "OPENME")
        fun post(key: String, content: io.luftaquila.hometty.core.NotificationContent, update: Boolean) =
            hub.post(
                io.luftaquila.hometty.platform.NotificationHub.Posted(
                    key,
                    content,
                    android.os.Process.myUserHandle(),
                    intent,
                    update,
                )
            )
        fun lines() = compose.runOnUiThread { terminal.visibleText().lines() }
        // Notices print in order: once [text] shows, earlier posts are handled.
        suspend fun sentinel(text: String) {
            post("hometty-$text", io.luftaquila.hometty.core.NotificationContent("io.luftaquila.hometty.sentinel", "Sentinel", "S", text), false)
            waitFor("the sentinel $text", session) { text in unwrapped(session) }
        }
        // Wait for this command's output: a pending clear can erase the notice.
        session.write("clear; printf 'NOTICE_READY\\n'\n")
        waitFor("the cleared notification screen", session) {
            session.atPrompt.value && lines().any { it.trimEnd() == "NOTICE_READY" }
        }
        post("hometty-open", content, false)
        waitFor("the notification", session) { lines().any { "OPENME" in it } }
        val row = lines().indexOfLast { "OPENME" in it }
        val text = lines()[row]
        assertTrue(text, Regex("""^\[\d\d:\d\d:\d\d] Test App: Ann - OPENME""").containsMatchIn(text))

        // The time is faded and the app name takes the theme's accent; nothing is bold.
        val settings = storage.snapshot()
        val cells = session.cells()
        fun cell(column: Int) = cellIndex(session, row, column)
        assertEquals(
            android.graphics.Color.parseColor(io.luftaquila.hometty.core.NotificationLines.timeColor(settings)),
            cells[cell(0) + 6],
        )
        assertEquals(
            android.graphics.Color.parseColor(io.luftaquila.hometty.core.NotificationLines.appColor(settings)),
            cells[cell(text.indexOf("Test App")) + 6],
        )
        assertEquals(0, cells[cell(text.indexOf("Ann")) + 8] and 1)
        assertEquals(0, cells[cell(text.indexOf("OPENME")) + 8] and 1)

        // An update that changes only text the format leaves out prints nothing.
        post("hometty-open", content.copy(subText = "2 new"), true)
        sentinel("SENTINEL_UPDATE")
        assertEquals(1, lines().count { "OPENME" in it })

        val y = (row + .5f) * terminal.lineHeight
        // Tap to open off: the line taps like any other and opens nothing.
        touch(terminal, 100f, y)
        delay(1500)
        assertTrue(launcherFocused())
        storage.set("notifications.tapToOpen", "true")
        compose.waitUntil(5000) { compose.runOnUiThread { terminal.onNoticeTap != null } }
        // Tap to open on: a tap opens what the notification opens.
        touch(terminal, 100f, y)
        waitFor("its activity", session, 20000) { focused(packageName) }
        // A launcher activity's Back can return to the system home.
        returnToLauncher(session)

        // The long-press menu's hide leaves the app out from now on.
        val id = requireNotNull(session.noticeAt(row, 0))
        compose.runOnUiThread { model.hideNotifications(id) }
        waitFor("the rule") {
            storage.list("notificationRule").any {
                it.fields["package"] == packageName && it.fields["enabled"] == "false"
            }
        }
        val hidden = context.getString(TextR.string.message_notifications_hidden, "Test App")
        waitFor("the hidden message", session) { lines().any { hidden.take(20) in it } }
        post("hometty-hidden", content.copy(text = "HIDDENME"), false)
        sentinel("SENTINEL_HIDDEN")
        assertTrue(lines().none { "HIDDENME" in it })
    }

    @Test
    fun aliasesHaveATopLevelEntryAndAppSectionsOpenFromAGrid() {
        val model = model
        // App messages and notifications share one page, which `config notifications` opens.
        assertEquals("apps", settingsSection("notifications")!!.id)
        compose.runOnUiThread { model.navigate(Route.SettingsPage("apps")) }
        for (key in listOf("apps.showChanges", "notifications.enabled"))
            compose.onNodeWithTag("settingsList").performScrollToNode(hasTestTag("setting:$key"))
        compose.runOnUiThread { model.navigate(Route.SettingsPage()) }
        compose
            .onAllNodesWithText(context.getString(TextR.string.settings_changed))
            .assertCountEquals(0)
        compose.onNodeWithTag("settingsAliases").performScrollTo().performClick()
        compose.waitUntil(5000) { model.route.value == Route.Manage("alias") }

        // Sections open from a grid, so nothing sits on the edges where the back gesture starts.
        compose.runOnUiThread { model.navigate(Route.Apps) }
        compose.waitUntil(5000) {
            compose.onAllNodesWithTag("appsJump").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("appsJump").performClick()
        val cells =
            compose
                .onAllNodes(
                    SemanticsMatcher("a section cell") {
                        it.config
                            .getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag)
                            ?.startsWith("appsJump:") == true
                    }
                )
                .fetchSemanticsNodes()
                .map { it.config[androidx.compose.ui.semantics.SemanticsProperties.TestTag] }
        assertTrue(cells.toString(), cells.size > 1)
        // The second section: the last may sit too near the list's end to reach its top.
        val last = cells[1].removePrefix("appsJump:")
        compose.onNodeWithTag("appsJump:$last").performClick()
        compose.onNodeWithTag("appsJumpGrid").assertDoesNotExist()
        // The picked section's title sticks to the top of the list.
        val list = compose.onNodeWithTag("appsList").fetchSemanticsNode().boundsInRoot
        val title = compose.onNodeWithTag("appsHeader:$last").fetchSemanticsNode().boundsInRoot
        assertEquals(list.top, title.top, 1f)
        // A section title opens the grid too.
        compose.onNodeWithTag("appsHeader:$last").performClick()
        compose.onNodeWithTag("appsJumpGrid").assertExists()
        compose.onNodeWithTag("appsJump:$last").performClick()
    }

    @Test
    fun appsStatusAndTheAppListRankAppsByLaunches(): Unit = runBlocking {
        val model = model
        val session = requireNotNull(homeTerminal().session)
        val apps = model.apps.first { it.size >= 2 }.sortedWith(compareBy(java.text.Collator.getInstance()) { it.label })
        // First and last by name; by launches, the last comes first, ahead of every other app.
        val early = apps.first()
        val late = apps.last()
        val top =
            (storage.list("app").maxOfOrNull { io.luftaquila.hometty.core.AppLaunches.count(it.fields) } ?: 0) + 10
        storage.put("app", early.id, mapOf("launches" to "$top"))
        storage.put("app", late.id, mapOf("launches" to "${top + 1}"))

        // Compared without spaces: a wide character's second cell reads as one.
        fun compact(text: String) = text.replace(" ", "")
        session.write("apps status -n 2\n")
        waitFor("apps status", session) {
            val text = compact(unwrapped(session))
            text.lastIndexOf("appsstatus-n2").let { it >= 0 && compact(early.label) in text.substring(it) }
        }
        val text = compact(unwrapped(session)).let { it.substring(it.lastIndexOf("appsstatus-n2")) }
        assertTrue(text, text.indexOf(compact(late.label)) in 0 until text.indexOf(compact(early.label)))
        assertTrue(text, text.contains("${top + 1}"))

        compose.runOnUiThread { model.navigate(Route.Apps) }
        compose.waitUntil(5000) { compose.onAllNodesWithTag("appsSort:launches").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("appsSort:launches").performClick()
        val section = context.getString(TextR.string.apps_most_launched)
        fun row(app: io.luftaquila.hometty.platform.DeviceAccess.App) = "appDetails:$section:${app.id}"
        // The details line sits in a row that merges its text: look below the merge.
        compose.waitUntil(5000) {
            compose.onAllNodesWithTag(row(late), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithTag(row(early), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals("launches", storage.snapshot()[io.luftaquila.hometty.core.Settings.appSort])
        assertTrue(
            compose.onNodeWithTag(row(late), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top <
                compose.onNodeWithTag(row(early), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top
        )
        // Every row says how often its app was launched.
        compose
            .onNodeWithTag(row(late), useUnmergedTree = true)
            .assertTextContains(
                context.resources.getQuantityString(TextR.plurals.apps_launches, top + 1, top + 1),
                substring = true,
            )
        // Sections to jump between belong to the name order.
        compose.onNodeWithTag("appsJump").assertDoesNotExist()
        compose.onNodeWithTag("appsSort:name").performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithTag("appsJump").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun historyAndDataResetsEveryLaunchCountAndKeepsTheRest(): Unit = runBlocking {
        val model = model
        val apps = model.apps.first { it.size >= 2 }
        storage.put("app", apps[0].id, mapOf("launches" to "3", "favorite" to "true"))
        storage.put("app", apps[1].id, mapOf("launches" to "5"))
        compose.runOnUiThread { model.navigate(Route.SettingsPage("data")) }
        compose.onNodeWithTag("settingsList").performScrollToNode(hasTestTag("resetLaunchCounts"))
        compose.onNodeWithTag("resetLaunchCounts").performClick()
        compose.onNodeWithTag("confirmReset").performClick()
        waitFor("every launch count reset") {
            storage.list("app").all { io.luftaquila.hometty.core.AppLaunches.count(it.fields) == 0 }
        }
        assertEquals("true", storage.find("app", apps[0].id)?.fields?.get("favorite"))
    }

    @Test
    fun newFeedItemsPrintInTheTerminalAfterTheFirstFetch(): Unit = runBlocking {
        val session = requireNotNull(homeTerminal().session)
        val network = (context.applicationContext as PlatformDependencies).network
        val feed = storage.put("rss", "item-probe", mapOf("url" to "https://example.com/feed"))
        // The first fetch only records what the feed already has.
        network.record(feed, listOf(NetworkData.Item("old", "OLD_FEED_ITEM")))
        // An item whose text changed, by an edit or a new format, is not new.
        network.record(feed, listOf(NetworkData.Item("new", "NEW_FEED_ITEM"), NetworkData.Item("old", "EDITED_FEED_ITEM")))
        waitFor("the new item", session) { "item-probe: NEW_FEED_ITEM" in visibleText(session) }
        val text = visibleText(session)
        assertTrue(text, Regex("""\[\d\d:\d\d:\d\d] item-probe: NEW_FEED_ITEM""").containsMatchIn(text))
        assertFalse(text, text.contains("item-probe: OLD_FEED_ITEM"))
        assertFalse(text, text.contains("item-probe: EDITED_FEED_ITEM"))
    }

    @Test
    fun notificationsPrintAboveThePromptInTheirAppColor(): Unit = runBlocking {
        var session = requireNotNull(homeTerminal().session)
        fun lines() = visibleText(session).lines()
        fun row(text: String) = lines().indexOfFirst { it.contains(text) }
        /** The color where the message on [row] starts, after the time. */
        fun color(row: Int): Int {
            val start = lines()[row].indexOf("NOTICE").coerceAtLeast(0)
            return session.cells()[cellIndex(session, row, start) + 6]
        }
        // Tags differ per run: a snoozed key (see the cleanup below) keeps later posts hidden.
        val run = System.currentTimeMillis().toString(36)
        // Posts as the shell package, repeated until the listener shows it.
        suspend fun post(tag: String, text: String) {
            withTimeout(15000) {
                while (row("NOTICE HOMETTY_TEST: $text") < 0) {
                    shell("cmd notification post -t HOMETTY_TEST hometty-$run-$tag $text")
                    delay(1000)
                }
            }
        }
        val component = "${context.packageName}/io.luftaquila.hometty.platform.NotificationAccess"
        // Left as it was found: other tests and the emulator's owner may rely on it.
        val listening = component in shell("settings get secure enabled_notification_listeners")
        storage.set("notifications.enabled", "true")
        storage.set("notifications.includeByDefault", "false")
        storage.put(
            "notificationRule",
            "integration-rule",
            mapOf(
                "package" to "com.android.shell",
                "enabled" to "true",
                "color" to "#FF5555",
                "format" to "NOTICE {title}: {text}",
            ),
        )
        try {
            shell("cmd notification allow_listener $component")
            session.write("clear\n")
            withTimeout(5000) { session.atPrompt.first { it } }

            // Waiting at an empty prompt: the notice goes above it, in the rule's color.
            post("first", "FIRST")
            val first = row("NOTICE HOMETTY_TEST: FIRST")
            assertEquals(0xFFFF5555.toInt(), color(first))
            assertTrue(lines()[first], Regex("""^\[\d\d:\d\d:\d\d] NOTICE""").containsMatchIn(lines()[first]))
            waitFor("prompt below FIRST", session, 10000) { lines()[first + 1].endsWith("$") }

            // Typing does not hold a notice back; the typed input stays pending.
            session.write("echo KEPT")
            post("second", "SECOND")
            val second = row("NOTICE HOMETTY_TEST: SECOND")
            waitFor("typed input below SECOND", session, 10000) { lines()[second + 1].endsWith("$ echo KEPT") }
            assertTrue(session.inputPending.value)
            session.write("\n")
            waitFor("KEPT output", session, 10000) { lines().any { it == "KEPT" } }

            // While a command runs, the notice waits for the next prompt.
            session.write("sleep 2; echo DONE\n")
            shell("cmd notification post -t HOMETTY_TEST hometty-$run-third THIRD")
            waitFor("THIRD after the command", session, 10000) { row("NOTICE HOMETTY_TEST: THIRD") >= 0 }
            val done = lines().indexOfFirst { it == "DONE" }
            assertTrue(lines().joinToString("\n"), done >= 0 && done < row("NOTICE HOMETTY_TEST: THIRD"))

            // With no shell running, a notice waits and prints in the next one.
            val model = model
            val stopped = session
            compose.runOnUiThread { model.stopTerminal() }
            withTimeout(5000) { stopped.exit.first { it != null } }
            shell("cmd notification post -t HOMETTY_TEST hometty-$run-fourth FOURTH")
            // Time for the listener to deliver it while no shell runs.
            delay(1000)
            compose.runOnUiThread { model.ensureTerminal() }
            // The new shell starts once its view is measured; waitUntil lets the screen redraw.
            compose.waitUntil(15000) {
                model.session.value.let { it != null && it !== stopped && it.atPrompt.value }
            }
            session = requireNotNull(model.session.value)
            waitFor("FOURTH in the new shell", session, 10000) { row("NOTICE HOMETTY_TEST: FOURTH") >= 0 }
        } finally {
            if (!listening) shell("cmd notification disallow_listener $component")
            // Snoozing clears them from the shade for the tests that follow.
            shell("cmd notification list")
                .lines()
                .filter { it.startsWith("0|com.android.shell|") && "|hometty-" in it }
                .forEach { shell("cmd notification snooze --for 86400000 $it") }
        }
    }
}
