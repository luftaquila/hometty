package io.luftaquila.hometty

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import io.luftaquila.hometty.core.get
import io.luftaquila.hometty.platform.PlatformDependencies
import io.luftaquila.hometty.resources.R as TextR
import io.luftaquila.hometty.resources.text
import io.luftaquila.hometty.terminal.TerminalSession
import io.luftaquila.hometty.ui.HomeViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*

/** The launcher window for device tests; settings and records are put back after each. */
abstract class LauncherTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    protected val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    protected val storage
        get() = (context.applicationContext as PlatformDependencies).storage

    protected val automation
        get() = InstrumentationRegistry.getInstrumentation().uiAutomation

    /** The launcher window's model; read it outside runOnUiThread blocks. */
    protected val model: HomeViewModel
        get() =
            compose.runOnUiThread {
                androidx.lifecycle.ViewModelProvider(compose.activity)[HomeViewModel::class.java]
            }

    // Settings and records as the test found them; @After puts them back.
    protected lateinit var settingsBefore: io.luftaquila.hometty.core.SettingsSnapshot

    private lateinit var entriesBefore: List<io.luftaquila.hometty.core.Entry>

    @Before
    fun prepare(): Unit = runBlocking {
        storage.set("input.autoKeyboard", "false")
        settingsBefore = storage.snapshot()
        entriesBefore = storage.all()
        // The rule launches the activity first, so close the first-run screen through its model.
        val model = model
        compose.runOnUiThread { if (model.route.value == Route.Start) model.finishStart() }
    }

    @After
    fun restore(): Unit = runBlocking {
        (storage.snapshot().values.keys - settingsBefore.values.keys).forEach { storage.reset(it) }
        if (settingsBefore.values.isNotEmpty()) storage.update(settingsBefore.values)
        val before = entriesBefore.associateBy { it.kind to it.name }
        for (entry in storage.all()) {
            val old = before[entry.kind to entry.name]
            if (old == null) storage.remove(entry.kind, entry.name)
            else if (old.fields != entry.fields) storage.put(entry.kind, entry.name, old.fields)
        }
        entriesBefore
            .filter { storage.find(it.kind, it.name) == null }
            .forEach { storage.put(it.kind, it.name, it.fields) }
    }

    /** Runs [command] as the shell user; its output. */
    protected fun shell(command: String): String =
        android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command))
            .bufferedReader()
            .use { it.readText() }

    /** Wait for the focused UI, not ActivityManager's state ahead of the window transition. */
    protected fun focused(packageName: String) =
        automation.rootInActiveWindow?.packageName?.toString() == packageName

    protected fun launcherFocused() = compose.runOnUiThread {
        compose.activity.lifecycle.currentState == androidx.lifecycle.Lifecycle.State.RESUMED &&
            compose.activity.hasWindowFocus()
    }

    protected suspend fun returnToLauncher(session: TerminalSession) {
        shell(
            "am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n ${context.packageName}/io.luftaquila.hometty.MainActivity"
        )
        waitFor("the focused launcher again", session, 20000) {
            launcherFocused() && session.atPrompt.value
        }
        compose.waitForIdle()
    }

    /** Waits up to [millis] for [done]; fails with [what] and, given [session], its screen. */
    protected suspend fun waitFor(
        what: String,
        session: TerminalSession? = null,
        millis: Long = 5000,
        done: suspend () -> Boolean,
    ) {
        withTimeoutOrNull(millis) { while (!done()) delay(50) }
            ?: fail(what + (session?.let { "\n" + visibleText(it) } ?: ""))
    }

    /** Waits for the keyboard that typing opens; it moves the layout under the next tap. */
    protected fun waitForKeyboard() = compose.waitUntil(10000) {
        compose.runOnUiThread {
            android.view.inspector.WindowInspector.getGlobalWindowViews().any {
                androidx.core.view.ViewCompat.getRootWindowInsets(it)
                    ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) == true
            }
        }
    }

    /** Types [command] at the home prompt and waits for the settings it opens. */
    protected fun openSettings(command: String = "config") {
        homeTerminal().session!!.write("$command\n")
        compose.waitUntil(5000) {
            compose.onAllNodesWithTag("settingsSearch").fetchSemanticsNodes().isNotEmpty()
        }
    }

    /** The first node under [node], itself included, that [predicate] accepts. */
    protected fun findNode(
        node: android.view.accessibility.AccessibilityNodeInfo?,
        predicate: (android.view.accessibility.AccessibilityNodeInfo) -> Boolean,
    ): android.view.accessibility.AccessibilityNodeInfo? =
        when {
            node == null -> null
            predicate(node) -> node
            else -> (0 until node.childCount).firstNotNullOfOrNull { findNode(node.getChild(it), predicate) }
        }

    /** The package holding the HOME role, or "". */
    protected fun homeRoleHolder() =
        shell("cmd role get-role-holders android.app.role.HOME").trim().lineSequence().firstOrNull().orEmpty()

    /** Gives the HOME role back to [previous], or takes it from this app when there was none. */
    protected fun restoreHomeRole(previous: String) {
        if (previous.isNotEmpty()) shell("cmd role add-role-holder --user 0 android.app.role.HOME $previous 0")
        else shell("cmd role remove-role-holder --user 0 android.app.role.HOME ${context.packageName} 0")
    }

    /** Fails unless only [packageName] has activities named [label] for [intent]. */
    protected fun assertOnlyPackageNamed(intent: android.content.Intent, label: String, packageName: String) {
        val manager = context.packageManager
        val others =
            manager
                .queryIntentActivities(intent, android.content.pm.PackageManager.MATCH_ALL)
                .filter {
                    it.loadLabel(manager).toString() == label && it.activityInfo.packageName != packageName
                }
                .map { it.activityInfo.packageName }
                .distinct()
        assertTrue("other packages are also named $label: $others", others.isEmpty())
    }

    /** Opens Android's default home picker from Permissions and setup. */
    protected fun openDefaultHomePicker() {
        openSettings()
        compose.onNodeWithText(context.getString(TextR.string.start_title)).performClick()
        compose.onNodeWithText(context.getString(TextR.string.home_default_choose)).performClick()
    }

    /** Start of cell [row], [column] in cells: code points, +6 fg, +7 bg, +8 attributes. */
    protected fun cellIndex(session: TerminalSession, row: Int, column: Int) = 2 + (row * session.cols + column) * 10

    /** Sends [times] taps or, with [moveTo], a drag to [terminal]; [end] can cancel it. */
    protected fun touch(
        terminal: io.luftaquila.hometty.terminal.TerminalView,
        x: Float,
        y: Float,
        moveTo: Pair<Float, Float>? = null,
        end: Int = android.view.MotionEvent.ACTION_UP,
        times: Int = 1,
    ) =
        compose.runOnUiThread {
            var down = android.os.SystemClock.uptimeMillis()
            repeat(times) {
                val steps =
                    listOf(Triple(android.view.MotionEvent.ACTION_DOWN, x, y)) +
                        (moveTo?.let { (toX, toY) ->
                            (1..5).map { i ->
                                Triple(
                                    android.view.MotionEvent.ACTION_MOVE,
                                    x + (toX - x) * i / 5,
                                    y + (toY - y) * i / 5,
                                )
                            }
                        } ?: emptyList()) +
                        Triple(end, moveTo?.first ?: x, moveTo?.second ?: y)
                steps.forEachIndexed { i, (action, atX, atY) ->
                    val event = android.view.MotionEvent.obtain(down, down + i * 20L, action, atX, atY, 0)
                    terminal.dispatchTouchEvent(event)
                    event.recycle()
                }
                down += 120
            }
        }

    /** The home terminal's view, once its shell waits at its first prompt. */
    protected fun homeTerminal(): io.luftaquila.hometty.terminal.TerminalView {
        fun find(view: android.view.View): io.luftaquila.hometty.terminal.TerminalView? {
            if (view is io.luftaquila.hometty.terminal.TerminalView) return view
            if (view is android.view.ViewGroup)
                for (i in 0 until view.childCount) find(view.getChildAt(i))?.let {
                    return it
                }
            return null
        }
        var terminal: io.luftaquila.hometty.terminal.TerminalView? = null
        compose.waitUntil(15000) {
            compose.runOnUiThread {
                terminal =
                    find(compose.activity.findViewById<android.view.View>(android.R.id.content))
            }
            terminal?.session?.atPrompt?.value == true
        }
        return requireNotNull(terminal)
    }

    /** The screen's rows joined, so a line the terminal wrapped reads as one. */
    protected fun unwrapped(session: TerminalSession) = visibleText(session).lines().joinToString("")

    /** The terminal's screen as text, one line per row. */
    protected fun visibleText(session: io.luftaquila.hometty.terminal.TerminalSession): String {
        val cells = session.cells()
        if (cells.isEmpty()) return ""
        return (0 until session.rows).joinToString("\n") { row ->
            buildString {
                for (col in 0 until session.cols) {
                    val cp = cells[2 + (row * session.cols + col) * 10]
                    append(if (cp > 0 && Character.isValidCodePoint(cp)) String(Character.toChars(cp)) else " ")
                }
            }.trimEnd()
        }
    }
}
