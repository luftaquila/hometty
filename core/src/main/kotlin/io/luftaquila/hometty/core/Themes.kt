package io.luftaquila.hometty.core

/** A theme preset: 16 ANSI colors, prompt color and settings accent. */
data class Theme(
    val background: String,
    val foreground: String,
    val input: String,
    val palette: List<String>,
    val cursor: String = foreground,
    val accent: String? = null,
) {
    init {
        require(palette.size == 16) { "palette must have 16 colors" }
    }
}

object Themes {
    private val KEY
        get() = Settings.theme.key

    /** libvterm's built-in palette. */
    val vterm =
        listOf(
            "#000000",
            "#E00000",
            "#00E000",
            "#E0E000",
            "#0000E0",
            "#E000E0",
            "#00E0E0",
            "#E0E0E0",
            "#808080",
            "#FF4040",
            "#40FF40",
            "#FFFF40",
            "#4040FF",
            "#FF40FF",
            "#40FFFF",
            "#FFFFFF",
        )

    private fun palette(vararg rgb: String) = rgb.map { "#$it" }

    private val solarized =
        palette(
            "073642",
            "DC322F",
            "859900",
            "B58900",
            "268BD2",
            "D33682",
            "2AA198",
            "EEE8D5",
            "002B36",
            "CB4B16",
            "586E75",
            "657B83",
            "839496",
            "6C71C4",
            "93A1A1",
            "FDF6E3",
        )

    val presets: Map<String, Theme> =
        linkedMapOf(
            "default" to Theme("#000000", "#FFFFFF", "#00FF00", vterm),
            "dracula" to
                Theme(
                    "#282A36",
                    "#F8F8F2",
                    "#50FA7B",
                    palette(
                        "21222C",
                        "FF5555",
                        "50FA7B",
                        "F1FA8C",
                        "BD93F9",
                        "FF79C6",
                        "8BE9FD",
                        "F8F8F2",
                        "6272A4",
                        "FF6E6E",
                        "69FF94",
                        "FFFFA5",
                        "D6ACFF",
                        "FF92DF",
                        "A4FFFF",
                        "FFFFFF",
                    ),
                    accent = "#BD93F9",
                ),
            "nord" to
                Theme(
                    "#2E3440",
                    "#D8DEE9",
                    "#A3BE8C",
                    palette(
                        "3B4252",
                        "BF616A",
                        "A3BE8C",
                        "EBCB8B",
                        "81A1C1",
                        "B48EAD",
                        "88C0D0",
                        "E5E9F0",
                        "4C566A",
                        "BF616A",
                        "A3BE8C",
                        "EBCB8B",
                        "81A1C1",
                        "B48EAD",
                        "8FBCBB",
                        "ECEFF4",
                    ),
                ),
            "gruvbox" to
                Theme(
                    "#282828",
                    "#EBDBB2",
                    "#98971A",
                    palette(
                        "282828",
                        "CC241D",
                        "98971A",
                        "D79921",
                        "458588",
                        "B16286",
                        "689D6A",
                        "A89984",
                        "928374",
                        "FB4934",
                        "B8BB26",
                        "FABD2F",
                        "83A598",
                        "D3869B",
                        "8EC07C",
                        "EBDBB2",
                    ),
                ),
            "solarized_dark" to
                Theme("#002B36", "#839496", "#859900", solarized, cursor = "#93A1A1"),
            "solarized_light" to
                Theme("#FDF6E3", "#657B83", "#859900", solarized, cursor = "#586E75"),
            "tern_dark" to
                Theme(
                    "#0F1218",
                    "#D8DEE9",
                    "#9ECE6A",
                    palette(
                        "1C2129",
                        "F7768E",
                        "9ECE6A",
                        "E0AF68",
                        "7AA2F7",
                        "BB9AF7",
                        "7DCFFF",
                        "C0CAF5",
                        "4B5263",
                        "FF8FA3",
                        "B9F27C",
                        "FFC777",
                        "9AB8FF",
                        "D0B3FF",
                        "A6E3FF",
                        "FFFFFF",
                    ),
                    cursor = "#8CA6FF",
                ),
            "tern_light" to
                Theme(
                    "#FAFBFC",
                    "#24292F",
                    "#116329",
                    palette(
                        "24292F",
                        "CF222E",
                        "116329",
                        "9A6700",
                        "0969DA",
                        "8250DF",
                        "1B7C83",
                        "6E7781",
                        "57606A",
                        "A40E26",
                        "1A7F37",
                        "7D4E00",
                        "218BFF",
                        "A475F9",
                        "3192AA",
                        "8C959F",
                    ),
                    cursor = "#4C6FFF",
                ),
            "blue" to Theme("#081525", "#C8E5FF", "#64B5F6", vterm),
            "red" to Theme("#210E13", "#FFD8DF", "#FF6B81", vterm),
            "green" to Theme("#09180D", "#CAF7D4", "#69F0AE", vterm),
            "pink" to Theme("#211320", "#FFE0F0", "#FF80AB", vterm),
            "bw" to Theme("#090909", "#EEEEEE", "#FFFFFF", vterm),
            "cyberpunk" to Theme("#150C28", "#E9D5FF", "#00F5D4", vterm),
        )

    private fun matches(snapshot: SettingsSnapshot, name: String): Boolean =
        values(name).all { (key, value) -> key == KEY || snapshot.string(key).equals(value, true) }

    /** The preset in use: the saved one, or the one whose colors are saved. */
    fun base(snapshot: SettingsSnapshot): String =
        snapshot.values[KEY] ?: presets.keys.firstOrNull { matches(snapshot, it) } ?: "default"

    /** The preset in use, or null when its colors were customized. */
    fun selected(snapshot: SettingsSnapshot): String? =
        base(snapshot).takeIf { matches(snapshot, it) }

    fun accent(snapshot: SettingsSnapshot): String =
        selected(snapshot)?.let { presets.getValue(it).accent }
            ?: snapshot[Settings.inputColor]

    fun palette(snapshot: SettingsSnapshot): List<String> = presets.getValue(base(snapshot)).palette

    /** Palette entries 1 to 6 by name. */
    private val hues = listOf("red", "green", "yellow", "blue", "magenta", "cyan")

    /** Names a status line color can have instead of [colorPattern]. */
    val colorNames = listOf("accent") + hues

    fun isColor(value: String): Boolean = value in colorNames || value.matches(colorPattern)

    /** [value] itself, or the color the theme in use gives that name. */
    fun resolve(value: String, snapshot: SettingsSnapshot): String =
        when (value) {
            "accent" -> accent(snapshot)
            in hues -> palette(snapshot)[hues.indexOf(value) + 1]
            else -> value
        }

    fun cursor(snapshot: SettingsSnapshot): String =
        selected(snapshot)?.let { presets.getValue(it).cursor }
            ?: snapshot[Settings.foreground]

    fun values(name: String): Map<String, String> {
        val theme = requireNotNull(presets[name]) { "unknown theme $name" }
        return mapOf(
            KEY to name,
            Settings.background.value(theme.background),
            Settings.foreground.value(theme.foreground),
            Settings.inputColor.value(theme.input),
        )
    }
}
