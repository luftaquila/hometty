package io.luftaquila.hometty.ui.settings

import android.os.Build
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.luftaquila.hometty.Route
import io.luftaquila.hometty.core.*
import io.luftaquila.hometty.core.Collections
import io.luftaquila.hometty.resources.R as TextR
import io.luftaquila.hometty.resources.choiceLabel
import io.luftaquila.hometty.resources.text
import io.luftaquila.hometty.ui.Header
import io.luftaquila.hometty.ui.HomeViewModel
import io.luftaquila.hometty.ui.color

@Composable
fun SettingsScreen(model: HomeViewModel, category: String) {
    val context = LocalContext.current
    val settings by model.settings.collectAsStateWithLifecycle()
    val target by model.settingsTarget.collectAsStateWithLifecycle()
    var query by rememberSaveable(category) { mutableStateOf("") }
    var editingKey by rememberSaveable(category) { mutableStateOf<String?>(null) }
    var confirmation by remember { mutableStateOf<String?>(null) }
    val section = settingsSection(category)
    val changed = category == "changed"
    val title =
        if (category == "colors") context.getString(TextR.string.settings_color_customization)
        else if (changed) context.getString(TextR.string.settings_changed)
        else
            section?.let { context.getString(it.title) }
                ?: context.getString(TextR.string.label_settings)
    val focus = Settings.byKey[target]?.takeIf { section != null && it.key in section.keys }
    val searchResults =
        Settings.terminalUi.filter {
            SearchIndex.score(
                query,
                context.text(it.title) + " " + context.text(it.description) + " " + it.key,
            ) > 0
        }
    val links = buildList {
        add(context.getString(TextR.string.start_title) to Route.Start)
        add(context.getString(TextR.string.label_theme_presets) to Route.Theme)
        add(context.getString(TextR.string.label_font) to Route.Font)
        add(context.getString(TextR.string.label_manage_apps) to Route.Apps)
        add(context.getString(TextR.string.label_backup_restore) to Route.Backup)
        add(context.getString(TextR.string.settings_changed) to Route.SettingsPage("changed"))
        Collections.all.forEach {
            add(context.text(it.title) to Route.Manage(it.kind))
        }
    }
    Column(Modifier.fillMaxSize()) {
        Header(title, model::back)
        SettingsSearch(
            query,
            { query = it },
            Modifier.testTag("settingsSearch"),
            context.getString(TextR.string.label_search_settings),
        )
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f).testTag("settingsList"),
            contentPadding = PaddingValues(bottom = 32.dp),
        ) {
            when {
                query.isNotBlank() -> {
                    val matchedLinks =
                        links.filter {
                            val names =
                                when (it.second) {
                                    Route.Theme -> Themes.presets.keys
                                    Route.Font -> Fonts.choices
                                    Route.Start -> listOf(context.getString(TextR.string.start_search_terms))
                                    else -> emptyList()
                                }
                            val searchable =
                                it.first +
                                    " " +
                                    names.joinToString(" ") { name -> context.choiceLabel(name) }
                            SearchIndex.score(query, searchable) > 0
                        }
                    if (searchResults.isEmpty() && matchedLinks.isEmpty())
                        item { EmptySettings(context.getString(TextR.string.settings_no_results)) }
                    items(matchedLinks, key = { it.second.path }) { (label, route) ->
                        SettingsLink(label) { model.navigate(route) }
                    }
                    items(searchResults, key = { it.key }) { definition ->
                        PreferenceRow(
                            context.text(definition.title),
                            settingsRoute(definition.key).page.let { page ->
                                if (page == "colors")
                                    context.getString(TextR.string.settings_color_customization)
                                else context.getString(settingsSection(page)!!.title)
                            },
                            Modifier.testTag("search:${definition.key}"),
                            onClick = { model.openSetting(definition.key) },
                        )
                    }
                }
                category.isBlank() -> {
                    item {
                        SettingsLink(
                            context.getString(TextR.string.start_title),
                            context.getString(TextR.string.start_summary),
                            SettingsGlyph.Shield,
                        ) {
                            model.navigate(Route.Start)
                        }
                    }
                    items(settingsSections, key = { it.id }) { item ->
                        SettingsLink(
                            context.getString(item.title),
                            context.getString(item.summary),
                            item.glyph,
                        ) {
                            model.navigate(Route.SettingsPage(item.id))
                        }
                        // Aliases have their own entry beside the terminal settings.
                        if (item.id == "terminal") {
                            val aliases = Collections.byKind.getValue(Kinds.ALIAS)
                            PreferenceRow(
                                context.text(aliases.title),
                                context.getString(TextR.string.section_aliases_detail),
                                Modifier.testTag("settingsAliases"),
                                glyph = SettingsGlyph.Alias,
                                onClick = { model.navigate(Route.Manage(Kinds.ALIAS)) },
                            )
                        }
                    }
                    item {
                        HorizontalDivider(
                            Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                    item {
                        SettingsLink(
                            context.getString(TextR.string.donate_title),
                            context.getString(TextR.string.donate_summary),
                        ) {
                            model.navigate(Route.Donate)
                        }
                    }
                    item {
                        SettingsLink(context.getString(TextR.string.label_about)) {
                            model.navigate(Route.About)
                        }
                    }
                }
                category == "colors" -> {
                    item { TerminalPreview(settings, Modifier.padding(20.dp)) }
                    items(
                        Settings.terminalUi.filter { it.kind == SettingKind.COLOR },
                        key = { it.key },
                    ) { definition ->
                        SettingRow(definition, settings, model) { editingKey = definition.key }
                    }
                }
                changed -> {
                    val definitions =
                        Settings.terminalUi.filter {
                            settings.string(it.key) != it.default ||
                                (it.key == Settings.statusLines.key &&
                                    StatusAppearance.decode(settings[Settings.statusAppearance]) != StatusDefaults.appearance)
                        }
                    val font = settings[Settings.font]
                    val theme = Themes.base(settings)
                    val defaultTheme = Settings.byKey.getValue(Settings.theme.key).default
                    if (definitions.isEmpty() && font == Fonts.DEFAULT && theme == defaultTheme)
                        item { EmptySettings(context.getString(TextR.string.settings_unchanged)) }
                    if (theme != defaultTheme)
                        item {
                            PreferenceRow(
                                context.getString(TextR.string.label_theme_presets),
                                Themes.selected(settings)?.let(context::choiceLabel)
                                    ?: context.getString(TextR.string.theme_custom),
                                Modifier.testTag("changed:appearance.theme"),
                                trailing = {
                                    TextButton(
                                        onClick = {
                                            model.updateSettings(Themes.values(defaultTheme))
                                        }
                                    ) {
                                        Text(
                                            context.getString(TextR.string.settings_restore_default)
                                        )
                                    }
                                },
                            )
                        }
                    if (font != Fonts.DEFAULT)
                        item {
                            PreferenceRow(
                                context.getString(TextR.string.label_font),
                                context.choiceLabel(font),
                                Modifier.testTag("changed:appearance.font"),
                                trailing = {
                                    TextButton(
                                        onClick = {
                                            model.resetSetting(Settings.font.key)
                                        }
                                    ) {
                                        Text(
                                            context.getString(TextR.string.settings_restore_default)
                                        )
                                    }
                                },
                            )
                        }
                    items(definitions, key = { it.key }) { definition ->
                        PreferenceRow(
                            context.text(definition.title),
                            settingValue(context, definition, settings).takeUnless { definition.kind == SettingKind.TEXT },
                            Modifier.testTag("changed:${definition.key}"),
                            value = settingValue(context, definition, settings).takeIf { definition.kind == SettingKind.TEXT },
                            trailing = {
                                TextButton(
                                    onClick = {
                                        if (definition.key == Settings.statusLines.key)
                                            model.updateSettings(mapOf(
                                                Settings.statusLines.key to Settings.statusLines.definition.default,
                                                Settings.statusAppearance.key to Settings.statusAppearance.definition.default,
                                            ))
                                        else model.resetSetting(definition.key)
                                    }
                                ) {
                                    Text(context.getString(TextR.string.settings_restore_default))
                                }
                            },
                        )
                    }
                }
                section != null -> {
                    if (focus != null)
                        item(key = "focus") {
                            val gate = Settings.gate(focus)
                            Surface(
                                Modifier.padding(horizontal = 12.dp),
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                            ) {
                                Column {
                                    if (gate != null && !settings[gate]) {
                                        Text(
                                            context.getString(
                                                TextR.string.settings_enable_first,
                                                context.text(gate.definition.title),
                                            ),
                                            Modifier.padding(20.dp),
                                        )
                                        SettingRow(gate.definition, settings, model) {
                                            editingKey = gate.key
                                        }
                                    } else
                                        SettingRow(focus, settings, model) {
                                            editingKey = focus.key
                                        }
                                }
                            }
                        }
                    val visible = Settings.visibleSettings(settings).map { it.key }.toSet()
                    section.groups.forEach { group ->
                        item(key = "label:${group.id}") {
                            SectionLabel(context.getString(group.title))
                        }
                        item(key = "before:${group.id}") {
                            GroupLinksBefore(group.id, settings, model)
                        }
                        items(
                            group.keys.filter { it in visible && it != focus?.key },
                            key = { it },
                        ) { key ->
                            SettingRow(Settings.byKey.getValue(key), settings, model) {
                                editingKey = key
                            }
                        }
                        item(key = "after:${group.id}") {
                            GroupLinksAfter(
                                group.id,
                                settings,
                                model,
                                confirm = { confirmation = it },
                            )
                        }
                    }
                }
            }
        }
    }
    editingKey?.let { key ->
        val definition = Settings.byKey.getValue(key)
        if (key == Settings.shellHome.key)
            HomeFolderDialog(settings.string(key), { editingKey = null }) { value ->
                model.setSetting(key, value) { saved -> if (saved) editingKey = null }
            }
        else if (key == Settings.weatherProvider.key)
            WeatherProviderDialog(model, settings) { editingKey = null }
        else if (key == Settings.statusLines.key || key == Settings.statusAppearance.key)
            StatusLinesDialog(model, settings) { editingKey = null }
        else SettingDialog(
            definition,
            settings,
            { editingKey = null },
            { value ->
                model.setSetting(key, value) { saved -> if (saved) editingKey = null }
            },
        )
    }
    confirmation?.let { action ->
        AlertDialog(
            onDismissRequest = { confirmation = null },
            title = {
                Text(
                    context.getString(
                        when (action) {
                            "appearance" -> TextR.string.label_recover_appearance
                            "launches" -> TextR.string.label_reset_launch_counts
                            else -> TextR.string.label_reset_3
                        }
                    )
                )
            },
            text = {
                Text(
                    context.getString(
                        when (action) {
                            "appearance" -> TextR.string.settings_recover_confirm
                            "launches" -> TextR.string.settings_reset_launch_counts_confirm
                            else ->
                                TextR.string
                                    .label_deletes_settings_notes_aliases_rules_history_and_api_keys_shell_h
                        }
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmation = null
                        when (action) {
                            "appearance" -> model.recoverAppearance()
                            "launches" -> model.resetLaunchCounts()
                            else -> model.resetPreferences()
                        }
                    },
                    modifier = Modifier.testTag("confirmReset"),
                ) {
                    Text(context.getString(TextR.string.label_reset_2))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmation = null }) {
                    Text(context.getString(TextR.string.label_cancel))
                }
            },
        )
    }
    val result by model.commandResult.collectAsStateWithLifecycle()
    result?.let { (command, text) ->
        AlertDialog(
            onDismissRequest = { model.commandResult.value = null },
            title = { Text(command) },
            text = {
                Text(
                    text.ifBlank { context.getString(TextR.string.editor_no_details) },
                    Modifier.verticalScroll(rememberScrollState()).testTag("commandResult"),
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            confirmButton = {
                TextButton(onClick = { model.commandResult.value = null }) {
                    Text(context.getString(TextR.string.label_dismiss))
                }
            },
        )
    }
}

/** Links shown above a group's settings rows. */
@Composable
private fun GroupLinksBefore(group: String, settings: SettingsSnapshot, model: HomeViewModel) {
    val context = LocalContext.current
    when (group) {
        "theme" -> {
            SettingsLink(
                context.getString(TextR.string.label_theme_presets),
                Themes.selected(settings)?.let(context::choiceLabel)
                    ?: context.getString(TextR.string.theme_custom),
                SettingsGlyph.Display,
            ) {
                model.navigate(Route.Theme)
            }
            TerminalPreview(settings, Modifier.padding(horizontal = 20.dp))
            SettingsLink(
                context.getString(TextR.string.label_font),
                context.choiceLabel(settings[Settings.font]),
            ) {
                model.navigate(Route.Font)
            }
            SettingsLink(
                context.getString(TextR.string.settings_color_customization),
                context.getString(TextR.string.link_custom_colors_desc),
            ) {
                model.navigate(Route.SettingsPage("colors"))
            }
        }
        "language" ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
                AppLanguage()
        "viewing" ->
            if (!notificationAccessGranted(context))
                SettingsLink(
                    context.getString(TextR.string.link_notification_access_needed),
                    context.getString(TextR.string.link_notification_access_needed_desc),
                    SettingsGlyph.Shield,
                ) {
                    model.navigate(Route.Start)
                }
    }
}

/** Links and managers shown below a group's settings rows. */
@Composable
private fun GroupLinksAfter(
    group: String,
    settings: SettingsSnapshot,
    model: HomeViewModel,
    confirm: (String) -> Unit,
) {
    val context = LocalContext.current
    @Composable
    fun manager(kind: String) {
        val spec = Collections.byKind.getValue(kind)
        SettingsLink(context.text(spec.title), context.text(spec.description)) {
            model.navigate(Route.Manage(kind))
        }
    }
    when (group) {
        "reset" ->
            SettingsLink(
                context.getString(TextR.string.label_recover_appearance),
                context.getString(TextR.string.link_recover_appearance_desc),
            ) {
                confirm("appearance")
            }
        "appManage" -> {
            SettingsLink(
                context.getString(TextR.string.label_manage_apps),
                context.getString(TextR.string.link_manage_apps_desc),
            ) {
                model.navigate(Route.Apps)
            }
        }
        "viewing" -> manager(Kinds.NOTIFICATION_RULE)
        "notes" -> manager(Kinds.NOTE)
        "rss" -> manager(Kinds.RSS)
        "weather" ->
            if (settings[Settings.weatherProvider] != "off")
                SettingsLink(context.getString(TextR.string.label_test_weather)) {
                    model.runInDialog("weather")
                }
        "history" ->
            PreferenceRow(
                context.getString(TextR.string.label_reset_launch_counts),
                context.getString(TextR.string.link_reset_launch_counts_desc),
                Modifier.testTag("resetLaunchCounts"),
                onClick = { confirm("launches") },
            )
        "backup" ->
            SettingsLink(
                context.getString(TextR.string.label_backup_restore),
                context.getString(TextR.string.link_backup_desc),
            ) {
                model.navigate(Route.Backup)
            }
        "danger" -> {
            // Changes from the defaults, each restorable, sit beside resetting everything.
            SettingsLink(
                context.getString(TextR.string.settings_changed),
                context.getString(TextR.string.settings_changed_detail),
            ) {
                model.navigate(Route.SettingsPage("changed"))
            }
            SettingsLink(
                context.getString(TextR.string.label_reset_settings_and_data),
                context.getString(
                    TextR.string.label_deletes_settings_notes_aliases_rules_history_and_api_keys_shell_h
                ),
            ) {
                confirm("all")
            }
        }
    }
}

@Composable
private fun EmptySettings(text: String) {
    Text(text, Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun SettingRow(
    definition: SettingDefinition,
    settings: SettingsSnapshot,
    model: HomeViewModel,
    edit: () -> Unit,
) {
    val context = LocalContext.current
    val modifier = Modifier.testTag("setting:${definition.key}")
    // Text values need the full row width; bounded choices and numbers fit beside the title.
    val description = definition.description.takeIf { it.isNotBlank() }?.let(context::text)
    if (definition.kind == SettingKind.BOOLEAN)
        TogglePreference(
            context.text(definition.title),
            settings.bool(definition.key),
            { model.setSetting(definition.key, it.toString()) },
            modifier,
            description,
        )
    else
        PreferenceRow(
            context.text(definition.title),
            description,
            modifier,
            onClick = edit,
            value = settingValue(context, definition, settings).takeIf { definition.kind == SettingKind.TEXT },
            trailing = if (definition.kind == SettingKind.TEXT) null else {
                {
                    if (definition.kind == SettingKind.COLOR)
                        Surface(
                            Modifier.size(28.dp),
                            color = color(settings.string(definition.key)),
                            shape = RoundedCornerShape(9.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        ) {}
                    else
                        Text(
                            settingValue(context, definition, settings),
                            Modifier.widthIn(max = 132.dp),
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                }
            },
        )
}
