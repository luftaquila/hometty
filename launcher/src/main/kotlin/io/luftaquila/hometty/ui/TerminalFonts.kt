package io.luftaquila.hometty.ui

import android.content.Context
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalContext
import io.luftaquila.hometty.R
import io.luftaquila.hometty.core.Fonts
import io.luftaquila.hometty.resources.R as TextR
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow

/** Terminal typefaces: the chosen font, then Jetendard, then the system fonts. */
object TerminalFonts {
    const val CUSTOM_FILE = "custom-font.ttf"

    /** Bumped when the imported font file changes, so typefaces built from it are rebuilt. */
    val revision = MutableStateFlow(0)

    private val cache = HashMap<String, Typeface>()

    /** A bundled font's resource, and its description as a string resource or its maker. */
    private class Bundled(val resource: Int, val description: Int = 0, val maker: String = "")

    /** Every font in [Fonts.bundled], by id. */
    private val bundled =
        mapOf(
            "jetendard" to Bundled(R.font.jetendard, TextR.string.font_desc_jetendard),
            "d2coding" to Bundled(R.font.d2coding, TextR.string.font_desc_d2coding),
            "jetbrains_mono" to Bundled(R.font.jetbrains_mono, maker = "JetBrains"),
            "fira_code" to Bundled(R.font.fira_code, TextR.string.font_desc_fira),
            "cascadia_code" to Bundled(R.font.cascadia_code, maker = "Microsoft"),
            "source_code_pro" to Bundled(R.font.source_code_pro, maker = "Adobe"),
            "ibm_plex_mono" to Bundled(R.font.ibm_plex_mono, maker = "IBM"),
            "hack" to Bundled(R.font.hack, maker = "Source Foundry"),
            "iosevka" to Bundled(R.font.iosevka_term, TextR.string.font_desc_iosevka),
            "0xproto" to Bundled(R.font.zero_x_proto, TextR.string.font_desc_0xproto),
        )

    fun resource(id: String): Int? = bundled[id]?.resource

    /** What the font list says about font [id]. */
    fun description(context: Context, id: String): String =
        bundled[id]?.let { if (it.description != 0) context.getString(it.description) else it.maker }
            ?: context.getString(
                if (id == Fonts.SYSTEM) TextR.string.font_desc_system else TextR.string.font_desc_custom
            )

    fun customFile(context: Context) = File(context.filesDir, CUSTOM_FILE)

    /** The typeface for font [id]; an unusable imported font falls back to the default font. */
    fun typeface(context: Context, id: String): Typeface {
        val custom = customFile(context)
        val key =
            if (id == Fonts.CUSTOM) "$id:${custom.lastModified()}:${custom.length()}" else id
        synchronized(cache) { cache[key] }?.let { return it }
        val typeface =
            if (id == Fonts.SYSTEM) Typeface.MONOSPACE
            else build(context, id, custom) ?: return typeface(context, Fonts.DEFAULT)
        synchronized(cache) { cache[key] = typeface }
        return typeface
    }

    private fun build(context: Context, id: String, custom: File): Typeface? {
        val resources = context.resources
        val primary =
            runCatching {
                    if (id == Fonts.CUSTOM) Font.Builder(custom).build()
                    else Font.Builder(resources, requireNotNull(resource(id))).build()
                }
                .getOrNull() ?: return null
        val builder = Typeface.CustomFallbackBuilder(FontFamily.Builder(primary).build())
        if (id != Fonts.DEFAULT)
            builder.addCustomFallback(
                FontFamily.Builder(Font.Builder(resources, R.font.jetendard).build()).build()
            )
        return builder.setSystemFallback("monospace").build()
    }
}

/** Font [id] as a font family, built again only when [id] or the imported font changes. */
@Composable
fun rememberTerminalFontFamily(id: String): androidx.compose.ui.text.font.FontFamily {
    val context = LocalContext.current
    val revision = TerminalFonts.revision.collectAsState().value
    return androidx.compose.runtime.remember(id, revision) {
        androidx.compose.ui.text.font.FontFamily(TerminalFonts.typeface(context, id))
    }
}
