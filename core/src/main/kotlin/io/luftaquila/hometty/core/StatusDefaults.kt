package io.luftaquila.hometty.core

/** Initial and reset values; user templates and per-line styles remain freely editable. */
object StatusDefaults {
    const val lines = "{date} {time:HH:mm:ss}\n" +
        "BATTERY  {battery}{charging:+} ({network})\n" +
        "MEMORY   {memory}\n" +
        "STORAGE  {storage}\n" +
        "{weather}"
    val appearance = colored("accent", "green", "cyan", "yellow", "magenta")

    /** The default up to 0.5.2, saved with any edit of the status lines. */
    private val draculaAppearance = colored("#BD93F9", "#50FA7B", "#8BE9FD", "#F1FA8C", "#FFB86C")

    private fun colored(vararg colors: String) = StatusAppearance(
        text = StatusTextStyle(fontSize = 13, overflow = "wrap"),
        lineSpacing = 2,
        padding = 6,
        divider = false,
        lines = colors.withIndex().associate { (line, color) -> line to StatusTextStyle(color = color) },
    )

    /** [snapshot] without a saved copy of the old default, so the current one applies. */
    fun update(snapshot: SettingsSnapshot): SettingsSnapshot {
        val key = Settings.statusAppearance.key
        val saved = snapshot.values[key] ?: return snapshot
        val old = runCatching { StatusAppearance.decode(saved) }.getOrNull() == draculaAppearance
        return if (old) snapshot.copy(values = snapshot.values - key) else snapshot
    }
}
