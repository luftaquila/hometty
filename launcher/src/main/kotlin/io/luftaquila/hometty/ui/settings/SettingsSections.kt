package io.luftaquila.hometty.ui.settings

import android.content.Context
import android.os.Build
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import io.luftaquila.hometty.Route
import io.luftaquila.hometty.core.*
import io.luftaquila.hometty.resources.R as TextR
import io.luftaquila.hometty.resources.choiceLabel
import io.luftaquila.hometty.ui.color

/** A titled block of settings; [id] also selects the links shown around its rows. */
data class SettingsGroup(val id: String, val title: Int, val keys: List<String> = emptyList())

/** A settings page; pages group settings independently of their key prefixes. */
data class SettingsSection(
    val id: String,
    val title: Int,
    val summary: Int,
    val glyph: SettingsGlyph,
    val groups: List<SettingsGroup>,
) {
    val keys
        get() = groups.flatMap { it.keys }
}

val settingsSections =
    listOf(
        SettingsSection(
            "appearance",
            TextR.string.section_display,
            TextR.string.section_display_detail,
            SettingsGlyph.Display,
            listOfNotNull(
                SettingsGroup("theme", TextR.string.group_theme_font, listOf(Settings.fontSize.key)),
                SettingsGroup(
                    "window",
                    TextR.string.group_window,
                    listOf(
                        Settings.fullscreen.key,
                        Settings.orientation.key,
                        Settings.wallpaper.key,
                        Settings.opacity.key,
                    ),
                ),
                // Per-app languages are Android's own setting, from Android 13.
                SettingsGroup("language", TextR.string.group_language).takeIf {
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                },
                SettingsGroup("reset", TextR.string.group_reset),
            ),
        ),
        SettingsSection(
            "terminal",
            TextR.string.section_terminal,
            TextR.string.section_terminal_detail,
            SettingsGlyph.Tools,
            listOf(
                SettingsGroup(
                    "prompt",
                    TextR.string.group_prompt,
                    listOf(Settings.prompt.key, Settings.username.key, Settings.deviceName.key),
                ),
                SettingsGroup(
                    "input",
                    TextR.string.group_input,
                    listOf(
                        Settings.autoKeyboard.key,
                        Settings.toolbar.key,
                        Settings.backHistory.key,
                        Settings.showHints.key,
                    ),
                ),
                SettingsGroup(
                    "output",
                    TextR.string.group_output,
                    listOf(Settings.statusLines.key, Settings.maxLines.key, Settings.clearOnLock.key),
                ),
                SettingsGroup(
                    "shell",
                    TextR.string.group_shell,
                    listOf(
                        Settings.shellHome.key,
                        Settings.rootEnabled.key,
                    ),
                ),
            ),
        ),
        // App messages, notifications and app management on one page.
        SettingsSection(
            "apps",
            TextR.string.section_apps,
            TextR.string.section_apps_detail,
            SettingsGlyph.Apps,
            listOf(
                SettingsGroup(
                    "appMessages",
                    TextR.string.group_app_messages,
                    listOf(Settings.showLaunches.key, Settings.showChanges.key),
                ),
                SettingsGroup(
                    "viewing",
                    TextR.string.label_notifications,
                    listOf(
                        Settings.notificationsEnabled.key,
                        Settings.includeByDefault.key,
                        Settings.notificationFormat.key,
                        Settings.notificationTapOpen.key,
                    ),
                ),
                SettingsGroup("appManage", TextR.string.group_manage, listOf(Settings.appSort.key)),
            ),
        ),
        SettingsSection(
            "tools",
            TextR.string.section_tools,
            TextR.string.section_tools_detail,
            SettingsGlyph.Data,
            listOf(
                SettingsGroup("search", TextR.string.group_search, listOf(Settings.searchEngine.key)),
                SettingsGroup("notes", TextR.string.label_notes),
                SettingsGroup(
                    "rss",
                    TextR.string.group_rss,
                    listOf(
                        Settings.rssEnabled.key,
                        Settings.rssInterval.key,
                        Settings.rssWifiOnly.key,
                        Settings.rssShowUpdates.key,
                    ),
                ),
                SettingsGroup(
                    "weather",
                    TextR.string.label_weather,
                    listOf(
                        Settings.weatherProvider.key,
                        Settings.units.key,
                        Settings.weatherFormat.key,
                        Settings.weatherInterval.key,
                    ),
                ),
            ),
        ),
        SettingsSection(
            "data",
            TextR.string.section_data,
            TextR.string.section_data_detail,
            SettingsGlyph.History,
            listOf(
                SettingsGroup(
                    "history",
                    TextR.string.group_history,
                    listOf(Settings.historyEnabled.key, Settings.historyLimit.key),
                ),
                SettingsGroup("backup", TextR.string.group_backup),
                SettingsGroup("danger", TextR.string.settings_danger),
            ),
        ),
    )

/** The page for a `config CATEGORY` argument or a page id. */
fun settingsSection(category: String): SettingsSection? =
    settingsSections.firstOrNull { it.id == category }
        ?: if (category == "notes") settingsSections.first { it.id == "tools" }
        else settingsSections.firstOrNull { section ->
            section.keys.any { it.substringBefore('.') == category }
        }

/** Backing settings with a shared editor have only one entry in the settings UI. */
fun settingsEditorKey(key: String): String =
    if (key == Settings.statusAppearance.key) Settings.statusLines.key else key

/** Where a setting is edited: its page, or the color page for colors. */
fun settingsRoute(settingKey: String): Route.SettingsPage {
    val key = settingsEditorKey(settingKey)
    return Route.SettingsPage(
        if (Settings.byKey[key]?.kind == SettingKind.COLOR) "colors"
        else settingsSections.first { key in it.keys }.id
    )
}

internal fun settingValue(
    context: Context,
    definition: SettingDefinition,
    settings: SettingsSnapshot,
): String {
    val value = settings.string(definition.key)
    return when {
        definition.kind == SettingKind.CHOICE || definition.kind == SettingKind.BOOLEAN ->
            context.choiceLabel(value)
        definition.key == Settings.fontSize.key ->
            context.getString(TextR.string.settings_font_size, value.toInt())
        definition.key == Settings.opacity.key ->
            context.getString(TextR.string.settings_percent, value.toInt())
        definition.key.endsWith("Minutes") ->
            context.getString(TextR.string.settings_minutes, value.toInt())
        definition.key == Settings.maxLines.key ->
            context.getString(TextR.string.settings_lines, value.toInt())
        definition.key == Settings.historyLimit.key ->
            context.getString(TextR.string.settings_items, value.toInt())
        definition.key == Settings.shellHome.key && value.isBlank() ->
            context.getString(TextR.string.settings_default_home)
        else -> value.ifBlank { context.getString(TextR.string.label_empty) }
    }
}
