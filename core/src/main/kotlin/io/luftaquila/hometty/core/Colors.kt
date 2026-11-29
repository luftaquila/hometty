package io.luftaquila.hometty.core

/** A color as settings and records store it: #RRGGBB or #RRGGBBAA, alpha last. */
val colorPattern = Regex("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")

/** [value] ([colorPattern]) as Android's 0xAARRGGBB, whose alpha comes first. */
fun colorArgb(value: String): Int {
    require(value.matches(colorPattern)) { "expected #RRGGBB or #RRGGBBAA" }
    val rgb = value.substring(1, 7).toLong(16)
    val alpha = if (value.length == 9) value.substring(7, 9).toLong(16) else 0xFFL
    return ((alpha shl 24) or rgb).toInt()
}

/** The red, green and blue of [value] ([colorPattern]), 0-255 each; its alpha is left out. */
fun colorRgb(value: String): List<Int> = value.substring(1, 7).chunked(2).map { it.toInt(16) }

/** The SGR sequence that sets the 24-bit foreground to [value]'s RGB. */
fun ansiForeground(value: String): String = "\u001b[38;2;" + colorRgb(value).joinToString(";") + "m"
