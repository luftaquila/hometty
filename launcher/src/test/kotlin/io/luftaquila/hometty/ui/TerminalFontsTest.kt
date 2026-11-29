package io.luftaquila.hometty.ui

import io.luftaquila.hometty.core.Fonts
import org.junit.Assert.assertNotNull
import org.junit.Test

class TerminalFontsTest {
    @Test
    fun everyBundledFontHasAResource() {
        Fonts.bundled.forEach { assertNotNull(it, TerminalFonts.resource(it)) }
    }
}
