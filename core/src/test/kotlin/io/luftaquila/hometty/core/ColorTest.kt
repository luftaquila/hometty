package io.luftaquila.hometty.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorTest {
    @Test
    fun alphaComesLastInSettingsAndFirstForAndroid() {
        assertEquals(0xFF282A36.toInt(), colorArgb("#282A36"))
        assertEquals(0x80282A36.toInt(), colorArgb("#282A3680"))
        assertEquals(0x00FFFFFF, colorArgb("#ffffff00"))
    }

    @Test
    fun rgbLeavesTheAlphaOut() {
        assertEquals(listOf(0x28, 0x2A, 0x36), colorRgb("#282A36"))
        assertEquals(listOf(0x28, 0x2A, 0x36), colorRgb("#282A3680"))
    }

    @Test
    fun thePromptLeavesItsColorToTheTerminal() {
        val setup = ShellPrompt.setup(SettingsSnapshot(values = mapOf("appearance.input" to "#FF0000")))
        assertEquals(ShellPrompt.setup(SettingsSnapshot()), setup)
        assertTrue(setup, INPUT_COLOR in setup)
    }

    @Test
    fun notificationColorsUseTheRgbOfAnAlphaColor() {
        assertEquals("\u001b[38;2;255;0;0mhi\u001b[39m", NotificationLines.colored("hi", "#FF000080"))
    }
}
