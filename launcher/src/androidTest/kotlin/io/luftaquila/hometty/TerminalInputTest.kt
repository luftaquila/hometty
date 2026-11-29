package io.luftaquila.hometty

import androidx.compose.ui.test.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.luftaquila.hometty.core.get
import io.luftaquila.hometty.resources.text
import io.luftaquila.hometty.terminal.TerminalSession
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TerminalInputTest : LauncherTest() {
    @Test
    fun wideGlyphsPaintTheirOwnBackgroundOverBothColumns(): Unit = runBlocking {
        val terminal = homeTerminal()
        val session = requireNotNull(terminal.session)
        // Row 0: 한글 written over a blue background. Row 1: 한 written with a red background.
        session.write(
            "clear; printf '\\033[44m      \\033[0m\\r\\355\\225\\234\\352\\270\\200\\n" +
                "\\033[41m\\355\\225\\234\\033[0m\\nWIDE_GLYPHS_READY\\n'\n"
        )
        // Capture after the final output: a resize can redraw the old prompt first.
        waitFor("both wide glyph rows and the next prompt", session) {
            session.atPrompt.value &&
                visibleText(session).lines().any { it.trimEnd() == "WIDE_GLYPHS_READY" }
        }
        val bitmap =
            android.graphics.Bitmap.createBitmap(
                terminal.width,
                terminal.height,
                android.graphics.Bitmap.Config.ARGB_8888,
            )
        compose.runOnUiThread { terminal.draw(android.graphics.Canvas(bitmap)) }
        // The top edge of a cell, clear of the glyph strokes.
        fun pixel(column: Double, row: Int) =
            bitmap.getPixel(
                (terminal.charWidth * column).toInt(),
                (terminal.lineHeight * row + 1).toInt(),
            )
        val background = terminal.terminalBackground
        // The second column of each glyph takes the glyph's colors, not the old blue.
        assertEquals(background, pixel(0.5, 0))
        assertEquals(background, pixel(1.5, 0))
        assertEquals(background, pixel(3.5, 0))
        assertNotEquals(background, pixel(4.5, 0))
        // The red background covers both columns of 한.
        assertNotEquals(background, pixel(0.5, 1))
        assertEquals(pixel(0.5, 1), pixel(1.5, 1))
        assertEquals(background, pixel(2.5, 1))
    }

    @Test
    fun koreanCommittedRegionsReplacePreviousSyllables(): Unit = runBlocking {
        val terminal = homeTerminal()
        val session = requireNotNull(terminal.session)
        val file = File(context.filesDir, "home/ime-recompose.txt").apply { delete() }
        session.write("printf '%s' '")
        compose.runOnUiThread {
            val connection = terminal.onCreateInputConnection(android.view.inputmethod.EditorInfo())
            val updates =
                listOf(
                    0 to "ㄱ",
                    0 to "가",
                    0 to "간",
                    0 to "가나",
                    1 to "낟",
                    1 to "나다",
                    2 to "달",
                    2 to "다라",
                    3 to "람",
                    3 to "라마",
                )
            for ((start, text) in updates) {
                connection.beginBatchEdit()
                connection.setComposingRegion(
                    start,
                    connection.getTextBeforeCursor(100, 0)!!.length,
                )
                connection.commitText(text, 1)
                connection.endBatchEdit()
            }
            connection.finishComposingText()
        }
        session.write("' > '$file'\n")
        withTimeout(5000) { while (!file.exists()) delay(50) }
        assertEquals("가나다라마", file.readText())
    }

    @Test
    fun imeRangeReplacementAndUtf8EraseReachCanonicalPrograms(): Unit = runBlocking {
        val terminal = homeTerminal()
        val session = requireNotNull(terminal.session)
        val file = File(context.filesDir, "home/ime-canonical.txt").apply { delete() }
        session.write("cat > '$file'\n")
        delay(200)
        compose.runOnUiThread {
            val connection = terminal.onCreateInputConnection(android.view.inputmethod.EditorInfo())
            connection.commitText("ㄱ", 1)
            connection.setComposingRegion(0, 1)
            connection.commitText("가나😀", 1)
            connection.beginBatchEdit()
            if (android.os.Build.VERSION.SDK_INT >= 34) {
                connection.replaceText(1, 2, "나다라", 1, null)
            } else {
                connection.setComposingRegion(1, 2)
                connection.commitText("나다라", 1)
            }
            connection.deleteSurroundingTextInCodePoints(0, 1)
            connection.commitText("마", 1)
            assertEquals("가나다라마", connection.getTextBeforeCursor(100, 0).toString())
            connection.performEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE)
            connection.endBatchEdit()
        }
        withTimeout(5000) { while (!file.exists() || file.readText() != "가나다라마\n") delay(50) }
        session.write("\u0004")
        withTimeout(5000) { session.atPrompt.first { it } }
    }

    @Test
    fun composingKoreanIsVisibleEditableAndEnterFlushesBeforeExecuting(): Unit = runBlocking {
        val terminal = homeTerminal()
        val session = requireNotNull(terminal.session)
        val file = File(context.filesDir, "home/ime-enter.txt").apply { delete() }
        session.write("cat > '$file'\n")
        delay(250)
        compose.runOnUiThread {
            val connection = terminal.onCreateInputConnection(android.view.inputmethod.EditorInfo())
            connection.beginBatchEdit()
            for (part in listOf("ㅎ", "하", "한")) connection.setComposingText(part, 1)
            assertEquals("한", terminal.composingText)
            assertRightHalfOfKoreanIsDrawn(terminal)
            connection.commitText("한", 1)
            connection.setComposingText("글😀", 1)
            connection.deleteSurroundingTextInCodePoints(1, 0)
            assertEquals("글", terminal.composingText)
            connection.setComposingText("글", 1)
            connection.endBatchEdit()
            connection.sendKeyEvent(
                android.view.KeyEvent(
                    android.view.KeyEvent.ACTION_DOWN,
                    android.view.KeyEvent.KEYCODE_ENTER,
                )
            )
        }
        withTimeout(5000) { while (!file.exists() || file.readText() != "한글\n") delay(50) }
        session.write("\u0004")
        withTimeout(5000) { session.atPrompt.first { it } }
        session.write("printf '\\033[2J\\033[H한글\\n'\n")
        waitFor("한글 on the first row", session) { visibleText(session).startsWith("한") }
        compose.runOnUiThread { assertRightHalfOfKoreanIsDrawn(terminal, 0, 0) }
    }

    private fun assertRightHalfOfKoreanIsDrawn(
        terminal: io.luftaquila.hometty.terminal.TerminalView,
        row: Int? = null,
        col: Int? = null,
    ) {
        val session = requireNotNull(terminal.session)
        val cells = session.cells()
        val paint =
            android.graphics.Paint().apply {
                typeface = terminal.terminalTypeface
                textSize =
                    android.util.TypedValue.applyDimension(
                        android.util.TypedValue.COMPLEX_UNIT_SP,
                        terminal.fontSize,
                        terminal.resources.displayMetrics,
                    )
            }
        val width = paint.measureText("M")
        val height = paint.fontSpacing
        val bitmap =
            android.graphics.Bitmap.createBitmap(
                terminal.width,
                terminal.height,
                android.graphics.Bitmap.Config.ARGB_8888,
            )
        terminal.draw(android.graphics.Canvas(bitmap))
        val x = ((col ?: cells[1]) * width + width).toInt()
        val y = ((row ?: cells[0]) * height).toInt()
        var foreground = 0
        for (dy in 2 until height.toInt() - 3) for (dx in 1 until width.toInt() - 2) {
            val pixel = bitmap.getPixel(x + dx, y + dy)
            if (
                maxOf(
                    android.graphics.Color.red(pixel),
                    android.graphics.Color.green(pixel),
                    android.graphics.Color.blue(pixel),
                ) > 100
            )
                foreground++
        }
        bitmap.recycle()
        assertTrue("The right half of the Korean glyph was erased", foreground > 3)
    }

    @Test
    fun tapRerunsACommand(): Unit = runBlocking {
        val terminal = homeTerminal()
        val session = requireNotNull(terminal.session)
        val taps = File(context.filesDir, "home/tp").apply { delete() }
        fun count() = if (taps.exists()) taps.readLines().size else 0
        // Short enough not to wrap, so the command is on one row.
        session.write("cd\n")
        withTimeout(5000) { session.atPrompt.first { it } }
        session.write("echo tp >>\$HOMETTY_DATA/tp\n")
        waitFor("the first run", session) { count() == 1 }
        val row = compose.runOnUiThread { terminal.visibleText().lines().indexOfLast { "echo tp >>" in it } }
        touch(terminal, 100f, (row + .5f) * terminal.lineHeight)
        waitFor("the rerun", session) { count() == 2 }
    }

    @Test
    fun rerunningAWrappedCommandKeepsEveryRow(): Unit = runBlocking {
        val result = File(context.filesDir, "home/wrapped-rerun").apply { delete() }
        val setup = io.luftaquila.hometty.core.ShellPrompt.setup(io.luftaquila.hometty.core.SettingsSnapshot())
        val session = TerminalSession(context, null, "", 100, setup, deferUntilMeasured = true)
        try {
            session.resize(24, 35)
            withTimeout(5000) { session.atPrompt.first { it } }
            val command = "printf '%s\\n' WRAPPED_COMMAND_TAIL >> wrapped-rerun"
            session.write("$command\n")
            waitFor("the wrapped command", session) { result.exists() && result.readLines().size == 1 }
            withTimeout(5000) { session.atPrompt.first { it } }
            val row = visibleText(session).lines().indexOfFirst { "printf" in it }
            assertTrue(visibleText(session), row >= 0)
            assertEquals(command, session.commandAt(row, 0))
            assertEquals(command, session.commandAt(row + 1, 0))
            session.write("${session.commandAt(row, 0)}\n")
            waitFor("the complete rerun", session) { result.readLines().size == 2 }
            assertEquals(listOf("WRAPPED_COMMAND_TAIL", "WRAPPED_COMMAND_TAIL"), result.readLines())
        } finally {
            session.close()
            result.delete()
        }
    }

    @Test
    fun aTapOnTheTypedLineMovesItsCursorThere(): Unit = runBlocking {
        val terminal = homeTerminal()
        val session = requireNotNull(terminal.session)
        val result = File(context.filesDir, "home/ct").apply { delete() }
        // A short line: it must not wrap.
        session.write("HOME=\"\$HOMETTY_DATA\"; cd\n")
        withTimeout(5000) { session.atPrompt.first { it } }
        session.write("echo bc > ct")
        waitFor("the typed line", session) { visibleText(session).lines().any { "echo bc > ct" in it } }
        val row = visibleText(session).lines().indexOfLast { "echo bc > ct" in it }
        val column = visibleText(session).lines()[row].indexOf("echo bc") + "echo ".length
        // On "b": typing puts "a" before it, and keys reach the shell in order.
        touch(terminal, (column + .5f) * terminal.charWidth, (row + .5f) * terminal.lineHeight)
        session.write("a\n")
        waitFor("abc in ${result.name}", session) { result.exists() && result.readText().trim() == "abc" }
        result.delete()
    }

    @Test
    fun aLongPressSelectionCopiesTheChosenRange(): Unit = runBlocking {
        val terminal = homeTerminal()
        val session = requireNotNull(terminal.session)
        session.write("echo 'SELECTME-one two three'\n")
        waitFor("the output line", session) {
            visibleText(session).lines().any { it.trimStart().startsWith("SELECTME") }
        }
        val row = visibleText(session).lines().indexOfLast { it.trimStart().startsWith("SELECTME") }
        val line = visibleText(session).lines()[row]
        val column = line.indexOf("SELECTME")
        val y = (row + .5f) * terminal.lineHeight
        // Where the menu's Select starts: the press before the long press opens the menu.
        touch(terminal, (column + .5f) * terminal.charWidth, y, end = android.view.MotionEvent.ACTION_CANCEL)
        compose.runOnUiThread { terminal.startSelection() }
        compose.waitForIdle()
        // The word is selected; its end handle hangs under the end of "SELECTME-one".
        val radius = 10 * context.resources.displayMetrics.density
        val handleY = (row + 1) * terminal.lineHeight + radius
        val wordEnd = (column + "SELECTME-one".length) * terminal.charWidth
        val twoEnd = (column + "SELECTME-one two".length) * terminal.charWidth
        touch(terminal, wordEnd, handleY, moveTo = twoEnd to handleY)
        compose.waitForIdle()
        val automation = automation
        automation.serviceInfo =
            automation.serviceInfo.apply {
                flags = flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            }
        val copy = context.getString(android.R.string.copy)
        // Searching by text does not reach into the floating toolbar's own surface; walking does.
        fun button() = automation.windows.firstNotNullOfOrNull { window -> findNode(window.root) { it.text?.toString() == copy } }
        waitFor("$copy in ${automation.windows.map { it.title }}") { button() != null }
        // The toolbar is drawn in a surface of its own: tap where it shows.
        val bounds = android.graphics.Rect().also(requireNotNull(button())::getBoundsInScreen)
        shell("input tap ${bounds.centerX()} ${bounds.centerY()}")
        val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
        fun clip() = compose.runOnUiThread { clipboard.primaryClip?.getItemAt(0)?.text?.toString() }
        waitFor("the copied range") { clip() == "SELECTME-one two" }
    }

    @Test
    fun theTerminalViewStaysWhileAnotherScreenCoversIt(): Unit = runBlocking {
        storage.set("input.autoKeyboard", "true")
        try {
            val terminal = homeTerminal()
            val model = model
            fun <T> onUi(read: () -> T): T = compose.runOnUiThread(read)
            openSettings()
            compose.waitUntil(5000) { onUi { terminal.visibility == android.view.View.INVISIBLE } }
            assertFalse(onUi { terminal.isFocused })
            assertTrue(onUi { terminal.isAttachedToWindow })
            compose.runOnUiThread { model.back() }
            // The same view comes back and takes focus for the keyboard at once.
            compose.waitUntil(5000) { onUi { terminal.visibility == android.view.View.VISIBLE } }
            assertTrue(onUi { terminal.isFocused })
            assertSame(terminal, homeTerminal())
        } finally {
            // Before the next test's activity starts with it.
            storage.set("input.autoKeyboard", "false")
        }
    }
}
