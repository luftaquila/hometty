package io.luftaquila.hometty.core

import kotlinx.serialization.Serializable

enum class SettingKind {
    BOOLEAN,
    INTEGER,
    TEXT,
    COLOR,
    CHOICE,
}

data class SettingDefinition(
    val key: String,
    val title: String,
    val description: String,
    val default: String,
    val kind: SettingKind = SettingKind.TEXT,
    val min: Int? = null,
    val max: Int? = null,
    val choices: List<String> = emptyList(),
    /** Values go from [min] in steps of this size; null: any value in range. */
    val step: Int? = null,
) {
    val category
        get() = key.substringBefore('.')

    fun validate(value: String): String {
        when (kind) {
            SettingKind.BOOLEAN ->
                requireMessage(value == "true" || value == "false", "error_boolean")
            SettingKind.INTEGER -> requireMessage(value.toIntOrNull() != null, "error_integer")
            SettingKind.COLOR ->
                requireMessage(value.matches(colorPattern), "error_color")
            SettingKind.CHOICE ->
                requireMessage(value in choices, "error_choice", choices.joinToString())
            SettingKind.TEXT -> requireMessage(value.length <= 8192, "error_too_long")
        }
        // Ranges belong to integer settings, whose value is a number by now.
        if (min != null) requireMessage(value.toInt() >= min, "error_minimum", min)
        if (max != null) requireMessage(value.toInt() <= max, "error_maximum", max)
        if (step != null) requireMessage((value.toInt() - (min ?: 0)) % step == 0, "error_step", step)
        if (key == "terminal.statusAppearance")
            requireMessage(runCatching { StatusAppearance.decode(value) }.isSuccess, "error_status_appearance")
        if (key == "terminal.statusLines") StatusLines.validate(value)
        return value
    }
}

@Serializable
data class SettingsSnapshot(val version: Int = 1, val values: Map<String, String> = emptyMap()) {
    fun string(key: String): String = values[key] ?: Settings.byKey.getValue(key).default

    fun bool(key: String) = string(key).toBooleanStrict()
}

object Settings {
    /** What `config CATEGORY` accepts: the first part of setting keys. */
    val categories =
        listOf(
            "appearance",
            "home",
            "input",
            "apps",
            "terminal",
            "notifications",
            "notes",
            "rss",
            "weather",
            "privacy",
        )

    // Definitions in list order; strings are label_set_X and label_set_X_desc.
    private val definitions = mutableListOf<SettingDefinition>()

    private fun <T : Setting<*>> define(setting: T): T = setting.also { definitions += it.definition }

    private fun text(k: String, title: String, default: String) =
        define(TextSetting(SettingDefinition(k, title, title + "_desc", default)))

    private fun bool(k: String, title: String, default: Boolean) =
        define(
            BooleanSetting(
                SettingDefinition(k, title, title + "_desc", default.toString(), SettingKind.BOOLEAN)
            )
        )

    private fun number(
        k: String,
        title: String,
        default: Int,
        min: Int,
        max: Int,
        step: Int? = null,
    ) =
        define(
            IntSetting(
                SettingDefinition(
                    k,
                    title,
                    title + "_desc",
                    default.toString(),
                    SettingKind.INTEGER,
                    min,
                    max,
                    step = step,
                )
            )
        )

    private fun choice(k: String, title: String, default: String, options: List<String>) =
        define(
            TextSetting(
                SettingDefinition(
                    k,
                    title,
                    title + "_desc",
                    default,
                    SettingKind.CHOICE,
                    choices = options,
                )
            )
        )

    private fun color(k: String, title: String, default: String) =
        define(TextSetting(SettingDefinition(k, title, title + "_desc", default, SettingKind.COLOR)))

    val background =
        color("appearance.background", "label_set_background", "#282A36")
    val foreground =
        color("appearance.foreground", "label_set_foreground", "#F8F8F2")
    val inputColor =
        color("appearance.input", "label_set_input_color", "#50FA7B")
    val theme =
        choice("appearance.theme", "label_set_theme", "dracula", Themes.presets.keys.toList())
    val fontSize =
        number("appearance.fontSize", "label_set_font_size", 14, 10, 36)
    val opacity =
        number("appearance.opacity", "label_set_opacity", 100, 0, 100)
    val wallpaper =
        bool("appearance.wallpaper", "label_set_wallpaper", false)
    val fullscreen =
        bool("appearance.fullscreen", "label_set_fullscreen", false)
    val font =
        choice("appearance.font", "label_set_font", Fonts.DEFAULT, Fonts.choices)
    val customFont =
        text("appearance.customFont", "label_set_custom_font", "")
    val orientation =
        choice(
            "appearance.orientation",
            "label_set_orientation",
            "auto",
            listOf("auto", "portrait", "landscape"),
        )
    val showHints =
        bool("input.showHints", "label_set_show_hints", true)
    val weatherFormat =
        text("weather.format", "label_set_weather_format", "{city} · {temp}{unit} · {description}")
    val username =
        text("home.username", "label_set_username", "user")
    val deviceName =
        text("home.device", "label_set_device", "android")
    val prompt =
        text("home.prompt", "label_set_prompt", "{user}@{device}:{cwd} $")
    val autoKeyboard =
        bool("input.autoKeyboard", "label_set_auto_keyboard", true)
    val toolbar =
        bool("input.toolbar", "label_set_toolbar", true)
    val backHistory =
        bool("input.backHistory", "label_set_back_history", true)
    val showLaunches =
        bool("apps.showLaunches", "label_set_show_launches", true)
    val showChanges =
        bool("apps.showChanges", "label_set_show_changes", true)
    /** The order of the app list on screen: by name, or most launched first ([AppLaunches]). */
    val appSort =
        choice("apps.sort", "label_set_app_sort", "name", listOf("name", "launches"))
    val searchEngine =
        choice("apps.searchEngine", "label_set_search_engine", "google", SearchEngines.names)
    /** Lines fixed above the terminal, with placeholders (see [StatusLines]); empty: none. */
    val statusLines = text("terminal.statusLines", "label_set_status_lines", StatusDefaults.lines)
    val statusAppearance = text("terminal.statusAppearance", "label_set_status_appearance", StatusDefaults.appearance.encode())
    val maxLines =
        number("terminal.maxLines", "label_set_max_lines", 10000, 1000, 50000, step = 1000)
    val clearOnLock =
        bool("terminal.clearOnLock", "label_set_clear_on_lock", false)
    val rootEnabled =
        bool("terminal.rootEnabled", "label_set_root_enabled", false)
    val shellHome =
        text("terminal.home", "label_set_terminal_home", "")
    val notificationsEnabled =
        bool("notifications.enabled", "label_set_notifications_enabled", true)
    val includeByDefault =
        bool("notifications.includeByDefault", "label_set_include_by_default", true)
    val notificationTapOpen =
        bool("notifications.tapToOpen", "label_set_notification_tap_open", false)
    val notificationFormat =
        text("notifications.format", "label_set_notification_format", "{app}: {title} - {text}")
    val rssInterval =
        number("rss.intervalMinutes", "label_set_rss_interval", 60, 15, 1440)
    val rssWifiOnly =
        bool("rss.wifiOnly", "label_set_rss_wifi_only", false)
    val rssEnabled =
        bool("rss.enabled", "label_set_rss_enabled", false)
    val rssShowUpdates =
        bool("rss.showUpdates", "label_set_rss_show_updates", true)
    /** wttr.in needs no account; OpenWeather needs an API key; off fetches no weather at all. */
    val weatherProvider =
        choice("weather.provider", "label_set_weather_provider", "wttr", listOf("off", "wttr", "openweather"))
    /** How often the status lines fetch the weather again. */
    val weatherInterval =
        number("weather.intervalMinutes", "label_set_weather_interval", 30, 15, 360, step = 15)
    val units =
        choice("weather.units", "label_set_units", "metric", listOf("metric", "imperial", "standard"))
    val historyEnabled =
        bool("privacy.history", "label_set_history", true)
    val historyLimit =
        number("privacy.historyLimit", "label_set_history_limit", 10000, 1000, 50000, step = 1000)

    val all: List<SettingDefinition> = definitions.toList()

    /** Font/theme have their own screens; status appearance shares the status-lines editor. */
    val terminalUi = all.filter { it.key !in setOf(customFont.key, font.key, theme.key, statusAppearance.key) }

    /** The switch a setting only matters behind: opacity needs the wallpaper, and so on. */
    fun gate(definition: SettingDefinition): BooleanSetting? =
        when {
            definition.key == opacity.key -> wallpaper
            definition.key == historyLimit.key -> historyEnabled
            definition.category == "notifications" && definition.key != notificationsEnabled.key ->
                notificationsEnabled
            definition.category == "rss" && definition.key != rssEnabled.key -> rssEnabled
            else -> null
        }

    /** The rows to show: settings behind an off switch are hidden. */
    fun visibleSettings(snapshot: SettingsSnapshot): List<SettingDefinition> =
        terminalUi.filter { definition ->
            val weatherOn = snapshot[weatherProvider] != "off"
            (gate(definition)?.let { snapshot[it] } ?: true) &&
                when (definition.key) {
                    units.key, weatherFormat.key -> weatherOn
                    weatherInterval.key -> weatherOn && StatusLines.usesWeather(snapshot[statusLines])
                    else -> true
                }
        }

    val byKey = all.associateBy { it.key }
}

/** A setting with its value type, read as `snapshot[Settings.fontSize]`. */
sealed class Setting<T>(val definition: SettingDefinition) {
    val key
        get() = definition.key

    abstract fun parse(value: String): T

    /** The saved form of [value], for SettingsStore.update. */
    fun value(value: T): Pair<String, String> = key to value.toString()
}

class BooleanSetting(definition: SettingDefinition) : Setting<Boolean>(definition) {
    override fun parse(value: String) = value.toBooleanStrict()
}

class IntSetting(definition: SettingDefinition) : Setting<Int>(definition) {
    override fun parse(value: String) = value.toInt()
}

/** Text, color and choice settings. */
class TextSetting(definition: SettingDefinition) : Setting<String>(definition) {
    override fun parse(value: String) = value
}

operator fun <T> SettingsSnapshot.get(setting: Setting<T>): T = setting.parse(string(setting.key))
