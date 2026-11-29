package io.luftaquila.hometty.terminal

import io.luftaquila.hometty.core.ShellMarks
import io.luftaquila.hometty.terminal.ShellMarkScanner.Part
import org.junit.Assert.assertEquals
import org.junit.Test

class ShellMarkScannerTest {
    /** Parts as strings: text as itself, marks by name. */
    private fun List<Part>.text() =
        joinToString("|") {
            when (it) {
                is Part.Text -> it.bytes.decodeToString()
                is Part.Marked -> it.mark.name
            }
        }

    private val output = "out${ShellMarks.PROMPT}user\$ ${ShellMarks.INPUT}ls${ShellMarks.COMMAND}\nfile"

    @Test
    fun marksSplitTheOutputInOrder() {
        assertEquals("out|PROMPT|user\$ |INPUT|ls|COMMAND|\nfile", ShellMarkScanner().scan(output.toByteArray()).text())
    }

    @Test
    fun aMarkCutAtAnyByteBetweenReadsIsFoundWhole() {
        val bytes = output.toByteArray()
        for (cut in 1 until bytes.size) {
            val scanner = ShellMarkScanner()
            val parts = scanner.scan(bytes.copyOf(cut)) + scanner.scan(bytes.copyOfRange(cut, bytes.size))
            // Text may come in more pieces; the marks and the text between them do not change.
            val merged = mutableListOf<Part>()
            for (part in parts) {
                val last = merged.lastOrNull()
                if (part is Part.Text && last is Part.Text) merged[merged.size - 1] = Part.Text(last.bytes + part.bytes)
                else merged += part
            }
            assertEquals("cut at $cut", "out|PROMPT|user\$ |INPUT|ls|COMMAND|\nfile", merged.text())
        }
    }

    @Test
    fun anEscapeThatIsNoMarkPassesThrough() {
        val scanner = ShellMarkScanner()
        // A mark's start waits until the next read shows it is no mark.
        assertEquals("a", scanner.scan("a\u001b]133".toByteArray()).text())
        assertEquals("\u001b]133;Z\u0007b", scanner.scan(";Z\u0007b".toByteArray()).text())
    }
}
