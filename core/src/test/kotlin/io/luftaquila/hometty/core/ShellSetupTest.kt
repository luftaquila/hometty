package io.luftaquila.hometty.core

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShellSetupTest {
    /** Sources [script] in the host's POSIX shell, then runs [then]; its output. */
    private fun run(script: String, then: String, data: File): String {
        val setup = File.createTempFile("setup", ".sh").apply { writeText(script) }
        val process =
            ProcessBuilder("/bin/sh", "-c", ". '${setup.path}'; $then")
                .redirectErrorStream(true)
                .apply { environment()["HOMETTY_DATA"] = data.path }
                .start()
        val output = process.inputStream.bufferedReader().readText()
        process.waitFor()
        setup.delete()
        return output
    }

    @Test
    fun settingsTextStaysText() {
        val data = kotlin.io.path.createTempDirectory().toFile()
        val marker = File(data, "ran")
        val prefs =
            SettingsSnapshot(
                values = mapOf("home.username" to "\$(touch '${marker.path}')", "home.prompt" to "{user} '\"`x` \$"),
            )
        val notice = "it's \$(touch '${marker.path}')"
        val output = run(ShellSetup.script(prefs, "1.0", notice), "printf '%s' \"\$HOMETTY_PROMPT_PREFIX\"", data)
        assertFalse(output, marker.exists())
        assertEquals("\$(touch '${marker.path}') '\"`x` \$", output)
        data.deleteRecursively()
    }

    @Test
    fun historyFollowsItsSettings() {
        val on = ShellSetup.script(SettingsSnapshot(values = mapOf("privacy.historyLimit" to "2000")), "1.0")
        assertTrue(on, "HISTSIZE=2000" in on)
        val off = ShellSetup.script(SettingsSnapshot(values = mapOf("privacy.history" to "false")), "1.0")
        assertTrue(off, "unset HISTFILE" in off)
    }

    @Test
    fun aShrcPromptKeepsTheMarks() {
        val data = kotlin.io.path.createTempDirectory().toFile()
        File(data, ".shrc").writeText("PS1='plain> '\n")
        val output = run(ShellSetup.script(SettingsSnapshot(), "1.0"), "printf '%s' \"\$PS1\"", data)
        assertTrue(output, ShellMarks.PROMPT in output && ShellMarks.INPUT in output && "plain> " in output)
        data.deleteRecursively()
    }
}
