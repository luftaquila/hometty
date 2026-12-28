package io.luftaquila.hometty

import androidx.compose.ui.test.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.luftaquila.hometty.core.get
import io.luftaquila.hometty.resources.R as TextR
import io.luftaquila.hometty.resources.message
import io.luftaquila.hometty.resources.text
import io.luftaquila.hometty.shell.sharedStorage
import io.luftaquila.hometty.terminal.TerminalSession
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ShellTest : LauncherTest() {
    @Test
    fun unixOptionsExitCodesAndArgumentCompletionWorkInRealShell(): Unit = runBlocking {
        val terminal = homeTerminal()
        val session = requireNotNull(terminal.session)
        val folder = File(context.filesDir, "cli-contract").apply { mkdirs() }
        folder.listFiles()?.forEach { it.delete() }
        val path = io.luftaquila.hometty.core.Shell.quote(folder.path)
        session.write(
            "cd $path; apps -al > apps.txt; config --help > help.txt; apps --bad > out.txt 2> error.txt; printf '%s' \$? > usage.txt; hometty missing_cli_command > missing.txt 2> missing.err; printf '%s' \$? > missing.code; config set home.username --help; config get home.username > literal.txt; config reset home.username; notes add -- '--help'; printf done > done.txt\n"
        )
        waitFor("done.txt", session, 10000) { File(folder, "done.txt").exists() }
        fun read(name: String) = File(folder, name).readText()
        // -al: every app as a record, each field on its own line.
        assertTrue(read("apps.txt"), read("apps.txt").lines().any { it.startsWith("  id: ") })
        assertTrue(read("help.txt"), read("help.txt").contains("--help"))
        assertEquals("2", read("usage.txt"))
        assertEquals("127", read("missing.code"))
        assertEquals("", read("out.txt"))
        assertTrue(read("error.txt"), read("error.txt").contains("unknown option"))
        assertEquals("--help", read("literal.txt").trim())
        assertTrue(storage.list("note").any { it.fields["text"] == "--help" })
        withTimeout(5000) { session.atPrompt.first { it } }
        session.write("config get appearance.fontS")
        session.key(2)
        waitFor("the completed key", session) { "appearance.fontSize" in unwrapped(session) }
        session.write(" > completed.txt\n")
        withTimeout(5000) {
            while (
                !File(folder, "completed.txt").exists() ||
                    File(folder, "completed.txt").length() == 0L
            ) delay(50)
        }
        assertEquals(
            storage.snapshot().string("appearance.fontSize"),
            File(folder, "completed.txt").readText().trim(),
        )
    }

    @Test
    fun coloredPromptDoesNotColorProgramOutput(): Unit = runBlocking {
        val terminal = homeTerminal()
        val session = requireNotNull(terminal.session)
        session.write("printf 'PLAIN_COLOR_CHECK\\n\\033[31mRED_COLOR_CHECK\\033[0m\\n'\n")
        waitFor("both lines and the next prompt", session) {
            session.atPrompt.value && visibleText(session).lines().any { it.trim() == "RED_COLOR_CHECK" }
        }
        val cells = session.cells()
        val lines = visibleText(session).lines()
        val plain = lines.indexOfFirst { it.trim() == "PLAIN_COLOR_CHECK" }
        val red = lines.indexOfFirst { it.trim() == "RED_COLOR_CHECK" }
        assertTrue(lines.joinToString("\n"), plain >= 0 && red >= 0)
        assertTrue(
            "Ordinary output must use the default foreground",
            cells[cellIndex(session, plain, 0) + 8] and 8 != 0,
        )
        val redColor = cells[cellIndex(session, red, 0) + 6]
        assertTrue(
            "Program ANSI colors must survive",
            android.graphics.Color.red(redColor) > android.graphics.Color.green(redColor),
        )
        fun inputColored(row: Int) = cells[cellIndex(session, row, 0) + 8] and 40 == 40
        assertTrue("The prompt must use the input color", inputColored(cells[0]))
        assertFalse("Ordinary output must not", inputColored(plain))
    }

    @Test
    fun aThemeRecolorsThePromptOfTheRunningShell(): Unit = runBlocking {
        val terminal = homeTerminal()
        val session = requireNotNull(terminal.session)
        withTimeout(5000) { session.atPrompt.first { it } }
        val old = terminal.inputColor
        session.write("theme set tern_light\n")
        waitFor("the new theme", session) {
            compose.waitForIdle()
            terminal.inputColor != old && session.atPrompt.value
        }
        session.write("typed")
        waitFor("the typed text", session) { visibleText(session).lines().any { it.endsWith("typed") } }
        fun pixels(): Set<Int> {
            val pixels = IntArray(terminal.width * terminal.height)
            compose.runOnUiThread {
                val bitmap = android.graphics.Bitmap.createBitmap(
                    terminal.width, terminal.height, android.graphics.Bitmap.Config.ARGB_8888)
                terminal.draw(android.graphics.Canvas(bitmap))
                bitmap.getPixels(pixels, 0, terminal.width, 0, 0, terminal.width, terminal.height)
            }
            return pixels.toSet()
        }
        val themed = pixels()
        assertTrue("The prompt must take the new input color", terminal.inputColor in themed)
        assertFalse("Nothing may keep the old input color", old in themed)
        storage.set("appearance.input", "#CF222E80")
        waitFor("the translucent color", session) {
            compose.waitForIdle()
            terminal.inputColor == 0x80CF222E.toInt()
        }
        assertTrue("The prompt must ignore the alpha", 0xFFCF222E.toInt() in pixels())
    }

    @Test
    fun weatherOffOnlySaysSo(): Unit = runBlocking {
        storage.set("weather.provider", "off")
        val terminal = homeTerminal()
        val session = requireNotNull(terminal.session)
        val result = File(context.filesDir, "home/weather.txt").apply { delete() }
        val message = context.getString(TextR.string.message_weather_off)
        withTimeout(5000) { session.atPrompt.first { it } }
        session.write("weather > \$HOMETTY_DATA/weather.txt 2>&1\n")
        waitFor("the weather-off message", session) { result.exists() && "weather: $message" in result.readText() }
    }

    @Test
    fun calcTakesAStarWithoutQuotesAndParenthesesOnItsOwnLines(): Unit = runBlocking {
        val terminal = homeTerminal()
        val session = requireNotNull(terminal.session)
        val result = File(context.filesDir, "home/calc.txt").apply { delete() }
        withTimeout(5000) { session.atPrompt.first { it } }
        // Unquoted: * is arithmetic here, not the files of the home folder.
        session.write("cd; calc 7 / 2 * 3 > \$HOMETTY_DATA/calc.txt\n")
        waitFor("calc with a star", session) { result.exists() && result.readText().trim() == "10.5" }
        withTimeout(5000) { session.atPrompt.first { it } }
        session.write("calc -- -2 + 3 > \$HOMETTY_DATA/calc.txt; calc -2 - 3 >> \$HOMETTY_DATA/calc.txt\n")
        waitFor("calc with a leading minus", session) { result.readText().trim() == "1\n-5" }
        withTimeout(5000) { session.atPrompt.first { it } }
        session.write("calc >> \$HOMETTY_DATA/calc.txt\n")
        delay(500)
        session.write("(2 + 3) * 4\n\n")
        waitFor("calc on its own lines", session) { "20" in result.readText() }
    }

    @Test
    fun theShellStartsWithNoSignalsBlocked(): Unit = runBlocking {
        val session = requireNotNull(homeTerminal().session)
        val result = File(context.filesDir, "home/sigblk").apply { delete() }
        // The shell must not inherit the app's blocked signals, or `big | head` never ends.
        session.write("grep SigBlk /proc/\$\$/status > \"\$HOMETTY_DATA/sigblk\"\n")
        waitFor("sigblk", session) { result.exists() && result.length() > 0 }
        // SIGQUIT (3), SIGUSR1 (10) and SIGPIPE (13); bionic keeps its own real-time signal 32.
        val blocked = result.readText().trim().substringAfter('\t').toLong(16)
        assertEquals(result.readText(), 0L, blocked and 0x1204L)
        result.delete()
    }

    @Test
    fun aLineTheLauncherTypesReplacesAllOfWhatWasTyped(): Unit = runBlocking {
        val session = requireNotNull(homeTerminal().session)
        val model = model
        val result = File(context.filesDir, "home/clear-line").apply { delete() }
        File(context.filesDir, "home/clear-lineXYZ").delete()
        session.write("cd \"\$HOMETTY_DATA\"\n")
        withTimeout(5000) { session.atPrompt.first { it } }
        // The cursor sits before XYZ, as after tapping the typed line.
        session.write("echo XYZ")
        repeat(3) { session.key(7) }
        compose.runOnUiThread { model.submit("echo ok > clear-line") }
        waitFor("clear-line", session) { result.exists() }
        assertEquals("ok", result.readText().trim())
        assertFalse(File(context.filesDir, "home/clear-lineXYZ").exists())
        result.delete()
    }

    @Test
    fun screensOpenOnlyWhileTheLauncherIsShown(): Unit = runBlocking {
        val session = requireNotNull(homeTerminal().session)
        val model = model
        val code = File(context.filesDir, "home/hidden-code").apply { delete() }
        val error = File(context.filesDir, "home/hidden-error").apply { delete() }
        // As if the command ran from a job while another app was in front.
        compose.runOnUiThread { model.device.shown = false }
        try {
            session.write("search hidden 2> \"\$HOMETTY_DATA/hidden-error\"; echo \$? > \"\$HOMETTY_DATA/hidden-code\"\n")
            waitFor("hidden-code", session) { code.exists() && code.length() > 0 }
            assertEquals("1", code.readText().trim())
            assertTrue(error.readText(), error.readText().contains(context.getString(TextR.string.message_launcher_not_open)))
        } finally {
            compose.runOnUiThread { model.device.shown = true }
            code.delete()
            error.delete()
        }
    }

    @Test
    fun aPromptFromShrcKeepsTheMarksTheTerminalNeeds(): Unit = runBlocking {
        homeTerminal()
        val model = model
        val shrc = File(context.filesDir, "home/.shrc")
        val saved = shrc.takeIf { it.exists() }?.readText()
        suspend fun restart() {
            val old = model.session.value
            compose.runOnUiThread {
                model.stopTerminal()
                model.ensureTerminal()
            }
            compose.waitUntil(15000) {
                model.session.value.let { it != null && it !== old && it.atPrompt.value }
            }
        }
        try {
            shrc.writeText("PS1='custom\$ '\n")
            // Without the marks the shell would never count as waiting at its prompt.
            restart()
            val session = requireNotNull(model.session.value)
            waitFor("the custom prompt", session) { visibleText(session).contains("custom$") }
        } finally {
            if (saved != null) shrc.writeText(saved) else shrc.delete()
            restart()
        }
    }

    @Test
    fun inputBeforeTheFirstPromptWaitsForIt(): Unit = runBlocking {
        val result = File(context.filesDir, "home/early-input").apply { delete() }
        val setup =
            io.luftaquila.hometty.core.ShellPrompt.setup(io.luftaquila.hometty.core.SettingsSnapshot()) +
                "printf 'BANNER\\n'\n"
        val session = TerminalSession(context, null, "", 100, setup)
        try {
            // Sent before the first prompt: not echoed above the startup output, still run.
            session.write("echo early > early-input\n")
            withTimeout(5000) {
                while (!result.exists() || result.readText().trim() != "early") delay(50)
            }
            assertEquals("BANNER", visibleText(session).lines().first().trim())
        } finally {
            session.close()
            result.delete()
        }
    }

    @Test
    fun aPromptRedrawnBeforeTheCommandRunsIsNotANewPrompt(): Unit = runBlocking {
        val go = File(context.filesDir, "home/redraw-go").apply { delete() }
        val prompt = "printf '\\033]133;A\\007\$ %s\\033]133;B\\007'"
        // Redraws its prompt after Enter and before 133;C, as ash does on a resize.
        val shell =
            "$prompt ''; read line; $prompt REDRAWN; until [ -e redraw-go ]; do sleep 1; done; " +
                "printf '\\033]133;C\\007\\n'; $prompt ''; read line"
        val setup = io.luftaquila.hometty.core.ShellPrompt.setup(io.luftaquila.hometty.core.SettingsSnapshot())
        val session = TerminalSession(context, shell, "", 100, setup)
        try {
            withTimeout(5000) { session.atPrompt.first { it } }
            session.write("x\n")
            waitFor("the redrawn prompt", session) { "REDRAWN" in visibleText(session) }
            assertFalse(visibleText(session), session.atPrompt.value)
            go.createNewFile()
            withTimeout(5000) { session.atPrompt.first { it } }
        } finally {
            session.close()
            go.delete()
        }
    }

    @Test
    fun homeShellPreservesCwdEnvironmentPipelinesAndConfigRoundTrip(): Unit = runBlocking {
        val terminal = homeTerminal()
        val session = requireNotNull(terminal.session)
        val folder = File(context.filesDir, "home/integration-cwd").apply { mkdirs() }
        val before = File(folder, "before.txt").apply { delete() }
        val after = File(folder, "after.txt").apply { delete() }
        session.write(
            "cd \"\$HOMETTY_DATA/integration-cwd\"; export HOMETTY_PROBE=kept; printf '%s' \"\$HOMETTY_PROBE\" | tr a-z A-Z > before.txt\n"
        )
        waitFor("before.txt", session) { before.exists() && before.readText() == "KEPT" }
        openSettings()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        assertSame(session, homeTerminal().session)
        session.write("printf '%s:%s' \"\$PWD\" \"\$HOMETTY_PROBE\" > after.txt\n")
        withTimeout(5000) {
            while (!after.exists() || !after.readText().endsWith(":kept")) delay(50)
        }
        assertEquals(folder.path + ":kept", after.readText())
        withTimeout(5000) { session.atPrompt.first { it } }
        File(folder, "completion-proof.txt").writeText("COMPLETED_INPUT")
        val completion = File(folder, "completion-result.txt").apply { delete() }
        session.write("cat completion-pr")
        session.key(2)
        waitFor("the completed file name", session) { "completion-proof.txt" in unwrapped(session) }
        session.write(" > completion-result.txt\n")
        withTimeout(5000) {
            while (!completion.exists() || completion.readText() != "COMPLETED_INPUT") delay(50)
        }
        withTimeout(5000) { session.atPrompt.first { it } }
        val resized = File(folder, "resize-result.txt").apply { delete() }
        session.write("printf '%s' RESIZE")
        waitFor("the typed half", session) { "RESIZE" in unwrapped(session) }
        session.resize(20, 40)
        // The shell redraws the line after the resize; typing goes on at its end.
        delay(150)
        session.write("_PRESERVED > resize-result.txt\n")
        withTimeout(5000) { while (!resized.exists()) delay(50) }
        assertEquals("RESIZE_PRESERVED", resized.readText())
        withTimeout(5000) { session.atPrompt.first { it } }
        session.write("sleep 60\n")
        // Ctrl+C must reach sleep, not the shell still reading the line.
        delay(200)
        compose.runOnUiThread {
            terminal.dispatchKeyEvent(
                android.view.KeyEvent(
                    0,
                    0,
                    android.view.KeyEvent.ACTION_DOWN,
                    android.view.KeyEvent.KEYCODE_C,
                    0,
                    android.view.KeyEvent.META_CTRL_ON,
                )
            )
        }
        withTimeout(5000) { session.atPrompt.first { it } }
    }

    @Test
    fun oneLookupOrderForAliasesLauncherBusyBoxAndroidAndApps(): Unit = runBlocking {
        val session = requireNotNull(homeTerminal().session)
        val result = File(context.filesDir, "home/lookup.txt").apply { delete() }
        try {
            session.write(
                "alias lookup_probe='apps list'; { command -v lookup_probe; command -v notes; " +
                    "command -v ls; command -v settings; type alias; type help; printf '%s\\n' \"\$HOME\" \"\$HISTFILE\"; } > \"\$HOMETTY_DATA/lookup.txt\"\n"
            )
            withTimeout(8000) {
                while (!result.exists() || result.readLines().size < 8) delay(50)
            }
            val lines = result.readLines()
            assertTrue(lines[0], lines[0].endsWith("/files/commands/lookup_probe"))
            assertTrue(lines[1], lines[1].endsWith("/files/commands/notes"))
            assertTrue(lines[2], lines[2].endsWith("/files/bin/ls"))
            assertEquals("/system/bin/settings", lines[3])
            assertTrue(lines[4], lines[4].contains("function"))
            assertTrue(lines[5], lines[5].contains("function"))
            // Home defaults to internal storage; history stays in the app's own folder.
            assertEquals(sharedStorage().canonicalPath, lines[6])
            assertEquals(File(context.filesDir, "home/.sh_history").path, lines[7])
            assertNotNull(storage.find("alias", "lookup_probe"))
        } finally {
            result.delete()
        }
    }

    @Test
    fun shellHistorySurvivesSessionRestart(): Unit = runBlocking {
        val history = File(context.filesDir, "integration-shell-history").apply { delete() }
        val setup =
            "export HISTFILE='${history.path}' HISTFILESIZE=20 HISTSIZE=20\n" +
                io.luftaquila.hometty.core.ShellPrompt.setup(io.luftaquila.hometty.core.SettingsSnapshot())
        val first = TerminalSession(context, null, "", 100, setup)
        try {
            withTimeout(5000) { first.atPrompt.first { it } }
            first.write("echo HISTORY_TOKEN\n")
            withTimeout(5000) { first.atPrompt.first { it } }
            first.write("exit\n")
            withTimeout(5000) { first.exit.first { it != null } }
            assertTrue(history.readText().contains("HISTORY_TOKEN"))
        } finally {
            first.close()
        }
        val second = TerminalSession(context, null, "", 100, setup)
        try {
            withTimeout(5000) { second.atPrompt.first { it } }
            second.write("history\n")
            waitFor("the restored history", second) { "HISTORY_TOKEN" in visibleText(second) }
        } finally {
            second.close()
            history.delete()
        }
    }

    @Test
    fun promptSettingsCannotExecuteShellCode(): Unit = runBlocking {
        val injected = File(context.filesDir, "prompt-injected").apply { delete() }
        val complete = File(context.filesDir, "prompt-complete").apply { delete() }
        val settings =
            io.luftaquila.hometty.core.SettingsSnapshot(
                values =
                    mapOf(
                        "home.username" to "\$(touch ${injected.path})",
                        "home.prompt" to "{user}:{cwd} $",
                    )
            )
        val session =
            TerminalSession(context, null, "", 100, io.luftaquila.hometty.core.ShellPrompt.setup(settings))
        try {
            withTimeout(5000) { session.atPrompt.first { it } }
            session.write("touch '${complete.path}'\n")
            withTimeout(5000) { while (!complete.exists()) delay(50) }
            assertFalse(injected.exists())
        } finally {
            session.close()
            complete.delete()
        }
    }

    @Test
    fun aliasesRunInTheHomeShellWithLiteralArgumentsAndStopCycles(): Unit = runBlocking {
        val session = requireNotNull(homeTerminal().session)
        val folder =
            File(context.filesDir, "home/alias-contract").apply {
                deleteRecursively()
                mkdirs()
            }
        val payload = "literal; config set home.username INJECTED"
        storage.set("home.username", "safe")
        try {
            session.write(
                "cd \"\$HOMETTY_DATA/alias-contract\"; touch zz1; " +
                    "alias save_arg='notes add \${1}' pipe_arg='printf \"<%s>\" \${1} | tr a-z A-Z' " +
                    "cycle_a='cycle_b' cycle_b='cycle_a'; " +
                    "save_arg ${io.luftaquila.hometty.core.Shell.quote(payload)}; pipe_arg 'zz* x' > pipe.txt; " +
                    "cycle_a 2> cycle.err; printf '%s' \$? > cycle.code; " +
                    // ls runs once first, so the shell has remembered where it is.
                    "ls > /dev/null; alias ls='ls -d /'; ls > self.txt; unalias ls; printf done > done.txt\n"
            )
            waitFor("done.txt", session, 10000) { File(folder, "done.txt").exists() }
            assertEquals("safe", storage.snapshot().string("home.username"))
            assertTrue(storage.list("note").any { it.fields["text"] == payload })
            // The body ran in the home shell; the argument stayed one literal value.
            assertEquals("<ZZ* X>", File(folder, "pipe.txt").readText())
            assertEquals("1", File(folder, "cycle.code").readText())
            assertTrue(File(folder, "cycle.err").readText().contains("alias cycle"))
            // An alias that calls its own name runs the command it hides, as shell aliases do.
            assertEquals("/", File(folder, "self.txt").readText().trim())
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun busyboxExecutesAndInteractiveViSavesThroughPty() = runBlocking {
        val file = File(context.filesDir, "pty-integration.txt")
        file.delete()
        val bb = io.luftaquila.hometty.terminal.BusyBox.executable(context)
        val check = ProcessBuilder(bb.absolutePath, "--list").redirectErrorStream(true).start()
        val applets = check.inputStream.bufferedReader().readText()
        assertEquals(0, check.waitFor())
        assertTrue(applets.lines().contains("vi"))
        val session =
            TerminalSession(
                context,
                "'${bb.absolutePath}' vi '${file.absolutePath}'",
                "",
                100,
            )
        try {
            withTimeout(10000) { while (session.revision.value < 1) delay(50) }
            session.resize(30, 100)
            delay(100)
            assertNull("Terminal exited before input: ${visibleText(session)}", session.exit.value)
            session.write("iPTY_EDIT\n")
            delay(200)
            session.key(4)
            // vi reads a lone ESC only after its escape-sequence timeout.
            delay(250)
            session.write(":wq\n")
            val code = withTimeoutOrNull(10000) { session.exit.first { it != null } }
            assertNotNull("vi did not exit: ${visibleText(session)}", code)
            assertEquals(0, code)
            assertTrue(file.readText().contains("PTY_EDIT"))
        } finally {
            session.close()
            file.delete()
        }
    }

    @Test
    fun nativeShellHandlesUnicodeResizeAndCancellation(): Unit = runBlocking {
        val session = TerminalSession(context, null, "", 100)
        try {
            session.resize(30, 100)
            session.write("printf '한글_PTY_OK\\n'; stty size\n")
            // Wide characters take two columns; visibleText leaves the second one blank.
            waitFor("the output", session, 10000) {
                visibleText(session).let { "한 글 _PTY_OK" in it && "30 100" in it }
            }
            session.write("sleep 60\n")
            delay(100)
            session.write("\u0003")
            session.write("exit\n")
            withTimeout(10000) { session.exit.first { it != null } }
        } finally {
            session.close()
        }
    }
}
