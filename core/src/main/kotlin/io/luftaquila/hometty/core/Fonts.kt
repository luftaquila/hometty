package io.luftaquila.hometty.core

/** Terminal fonts. Bundled ids match the launcher's font resources. */
object Fonts {
    const val DEFAULT = "jetendard"
    const val SYSTEM = "monospace"
    const val CUSTOM = "custom"

    /** Bundled fonts in list order. */
    val bundled =
        listOf(
            "jetendard",
            "d2coding",
            "jetbrains_mono",
            "fira_code",
            "cascadia_code",
            "source_code_pro",
            "ibm_plex_mono",
            "hack",
            "iosevka",
            "0xproto",
        )
    val choices = bundled + SYSTEM + CUSTOM
}
