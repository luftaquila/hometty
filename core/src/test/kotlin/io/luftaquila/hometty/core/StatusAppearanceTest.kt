package io.luftaquila.hometty.core

import java.time.ZonedDateTime
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class StatusAppearanceTest {
    private val now = ZonedDateTime.parse("2026-11-27T17:42:08+09:00")

    @Test
    fun existingTemplatesKeepTextOrderBlankLinesAndUnknownPlaceholders() {
        val format = "custom {battery}\n\n  {time:HH:mm:ss} {unknown}  \n"
        val values = mapOf("battery" to "78%")
        assertEquals(StatusLines.render(format, values, now, Locale.ROOT),
            StatusLines.rows(format, values, now, Locale.ROOT).map { it.plainText })
        assertTrue(StatusLines.rows(" \n", values, now, Locale.ROOT).isEmpty())
    }

    @Test
    fun splitIsOptInAndCannotBeInjectedByAPlaceholderValue() {
        val values = mapOf("weather" to "value {right}\nsecond", "battery" to "78%")
        assertEquals(listOf(StatusRow(0, "value {right}"), StatusRow(0, "second")),
            StatusLines.rows("{weather}", values, now, Locale.ROOT))
        assertEquals(listOf(StatusRow(0, "value {right}", "78%"), StatusRow(0, "second", ""), StatusRow(1, "tail")),
            StatusLines.rows("{weather}{right}{battery}\ntail", values, now, Locale.ROOT))
        assertEquals(listOf(StatusRow(0, "", "78%")),
            StatusLines.rows("{right}{battery}", values, now, Locale.ROOT))
    }

    @Test
    fun lineOverridesInheritIndividuallyAndSurviveSerialization() {
        val appearance = StatusAppearance(
            text = StatusTextStyle(fontSize = 16, color = "#AABBCC", alignment = "center", overflow = "wrap"),
            background = "#11223380", padding = 12, lineSpacing = 6, divider = false,
            lines = mapOf(1 to StatusTextStyle(color = "#FF0000", alignment = "right")),
        )
        assertEquals(appearance, StatusAppearance.decode(appearance.encode()))
        assertEquals(appearance.text, appearance.style(0))
        assertEquals(StatusTextStyle(16, "#FF0000", "right", "wrap"), appearance.style(1))
        assertEquals(StatusAppearance(), StatusAppearance.decode("{}"))
    }

    private fun contrast(a: String, b: String): Double {
        fun luminance(color: String) =
            colorRgb(color).map { it / 255.0 }
                .map { if (it <= 0.03928) it / 12.92 else Math.pow((it + 0.055) / 1.055, 2.4) }
                .let { (r, g, b) -> 0.2126 * r + 0.7152 * g + 0.0722 * b }
        val (dark, light) = listOf(luminance(a), luminance(b)).sorted()
        return (light + 0.05) / (dark + 0.05)
    }

    @Test
    fun defaultLinesAreReadableOnEveryTheme() {
        Themes.presets.keys.forEach { name ->
            val settings = SettingsSnapshot(values = Themes.values(name))
            StatusDefaults.lines.lines().indices.forEach { line ->
                val color = Themes.resolve(requireNotNull(StatusDefaults.appearance.style(line).color), settings)
                // Solarized's own green and cyan stay just under 3:1 on its light background.
                val ratio = contrast(color, settings[Settings.background])
                assertTrue("$name line $line: $ratio", ratio > 2.9)
            }
        }
    }

    @Test
    fun themeColorNamesFollowTheThemeAndOtherColorsStay() {
        val light = SettingsSnapshot(values = Themes.values("tern_light"))
        assertEquals("#50FA7B", Themes.resolve("green", SettingsSnapshot()))
        assertEquals("#BD93F9", Themes.resolve("accent", SettingsSnapshot()))
        assertEquals("#116329", Themes.resolve("green", light))
        assertEquals("#116329", Themes.resolve("accent", light))
        assertEquals("#1B7C83", Themes.resolve("cyan", light))
        assertEquals("#12345680", Themes.resolve("#12345680", light))
    }

    @Test
    fun onlyTheUnchangedOldDefaultGivesWayToTheCurrentOne() {
        val old = """{"text":{"fontSize":13,"overflow":"wrap"},"lineSpacing":2,"padding":6,"divider":false,"lines":{""" +
            """"0":{"color":"#BD93F9"},"1":{"color":"#50FA7B"},"2":{"color":"#8BE9FD"},"3":{"color":"#F1FA8C"},"4":{"color":"#FFB86C"}}}"""
        fun updated(style: String) =
            StatusDefaults.update(SettingsSnapshot(values = mapOf(Settings.statusAppearance.key to style, "home.device" to "phone")))
        assertEquals(StatusDefaults.appearance, StatusAppearance.decode(updated(old)[Settings.statusAppearance]))
        assertEquals("phone", updated(old).string("home.device"))
        val edited = old.replace("\"padding\":6", "\"padding\":8")
        assertEquals(edited, updated(edited)[Settings.statusAppearance])
        val orange = StatusDefaults.appearance.copy(
            lines = StatusDefaults.appearance.lines + (4 to StatusTextStyle(color = "#FFB86C"))).encode()
        assertEquals(orange, updated(orange)[Settings.statusAppearance])
    }

    @Test
    fun invalidAppearanceCannotReachPersistedSettings() {
        val invalid = listOf(
            "not json", "{\"padding\":-1}", "{\"lineSpacing\":100}",
            "{\"text\":{\"color\":\"orange\"}}", "{\"text\":{\"fontSize\":0}}",
            "{\"text\":{\"fontSize\":37}}", "{\"text\":{\"alignment\":\"random\"}}",
            "{\"text\":{\"overflow\":\"hidden\"}}", "{\"background\":\"#XYZXYZ\"}",
            "{\"lines\":{\"-1\":{}}}", "{\"unknown\":true}",
        )
        invalid.forEach { value ->
            assertTrue(value, runCatching { Settings.statusAppearance.definition.validate(value) }.isFailure)
        }
        listOf("{}", "{\"text\":{\"overflow\":\"ellipsis\"}}", "{\"text\":{\"color\":\"red\"}}", "{\"background\":\"#11223300\"}")
            .forEach { Settings.statusAppearance.definition.validate(it) }
    }
}
