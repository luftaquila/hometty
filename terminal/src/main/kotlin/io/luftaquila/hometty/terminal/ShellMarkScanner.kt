package io.luftaquila.hometty.terminal

import io.luftaquila.hometty.core.ShellMarks

/** Splits PTY output into text and OSC 133 marks; a mark cut between reads waits for the rest. */
class ShellMarkScanner {
    enum class Mark(val bytes: ByteArray) {
        PROMPT(ShellMarks.PROMPT.toByteArray()),
        INPUT(ShellMarks.INPUT.toByteArray()),
        COMMAND(ShellMarks.COMMAND.toByteArray()),
    }

    sealed interface Part {
        class Text(val bytes: ByteArray) : Part

        data class Marked(val mark: Mark) : Part
    }

    private var remainder = ByteArray(0)

    /** The parts of [output] in order, after what the last call kept back. */
    fun scan(output: ByteArray): List<Part> {
        val combined = remainder + output
        val keep =
            (1 until Mark.entries.maxOf { it.bytes.size }).lastOrNull { size ->
                size <= combined.size &&
                    Mark.entries.any { mark ->
                        size < mark.bytes.size &&
                            (0 until size).all { combined[combined.size - size + it] == mark.bytes[it] }
                    }
            } ?: 0
        val bytes = combined.copyOf(combined.size - keep)
        remainder = combined.copyOfRange(bytes.size, combined.size)
        val parts = mutableListOf<Part>()
        var from = 0
        while (from < bytes.size) {
            val next =
                Mark.entries
                    .map { it to indexOf(bytes, it.bytes, from) }
                    .filter { it.second >= 0 }
                    .minByOrNull { it.second }
            val end = next?.second ?: bytes.size
            if (end > from) parts += Part.Text(bytes.copyOfRange(from, end))
            if (next == null) break
            parts += Part.Marked(next.first)
            from = end + next.first.bytes.size
        }
        return parts
    }
}

private fun indexOf(bytes: ByteArray, needle: ByteArray, from: Int): Int {
    if (needle.isEmpty() || bytes.size - needle.size < from) return -1
    outer@ for (i in from..bytes.size - needle.size) {
        for (j in needle.indices) if (bytes[i + j] != needle[j]) continue@outer
        return i
    }
    return -1
}
