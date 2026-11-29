package io.luftaquila.hometty.ui.settings

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.luftaquila.hometty.core.*
import io.luftaquila.hometty.resources.R as TextR
import io.luftaquila.hometty.resources.choiceLabel
import io.luftaquila.hometty.resources.message
import io.luftaquila.hometty.resources.text
import io.luftaquila.hometty.ui.HomeViewModel
import io.luftaquila.hometty.ui.PlaceholderList
import io.luftaquila.hometty.ui.Placeholders
import io.luftaquila.hometty.ui.color
import io.luftaquila.hometty.ui.inserting
import io.luftaquila.hometty.ui.rememberCursorText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingDialog(
    definition: SettingDefinition,
    settings: SettingsSnapshot,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    val context = LocalContext.current
    var value by
        rememberSaveable(definition.key) { mutableStateOf(settings.string(definition.key)) }
    // The text field's own state, with the cursor where placeholders go.
    var input by rememberCursorText(definition.key, value)
    val validation =
        runCatching { definition.validate(value) }.exceptionOrNull()?.let(context::message)
    val slider = definition.step != null || definition.key in setOf(Settings.fontSize.key, Settings.opacity.key)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(context.text(definition.title)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (definition.description.isNotBlank())
                    Text(
                        context.text(definition.description),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                if (definition.kind == SettingKind.COLOR) ColorSwatches(value) { value = it }
                when {
                    definition.kind == SettingKind.CHOICE && definition.choices.size <= 3 ->
                        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                            definition.choices.forEachIndexed { index, choice ->
                                SegmentedButton(
                                    selected = value == choice,
                                    onClick = { value = choice },
                                    shape =
                                        SegmentedButtonDefaults.itemShape(
                                            index,
                                            definition.choices.size,
                                        ),
                                ) {
                                    Text(context.choiceLabel(choice))
                                }
                            }
                        }
                    definition.kind == SettingKind.CHOICE ->
                        Column(Modifier.fillMaxWidth().selectableGroup()) {
                            definition.choices.forEach { choice ->
                                RadioChoice(context.choiceLabel(choice), value == choice) {
                                    value = choice
                                }
                            }
                        }
                    slider -> {
                        Text(
                            settingValue(
                                context,
                                definition,
                                settings.copy(values = settings.values + (definition.key to value)),
                            ),
                            style = MaterialTheme.typography.headlineMedium,
                        )
                        PreferenceSlider(
                            value.toFloat(),
                            // Rounded: a stop such as 10000 can come back as 9999.999.
                            { value = kotlin.math.round(it).toInt().toString() },
                            range = definition.min!!.toFloat()..definition.max!!.toFloat(),
                            steps = (definition.max!! - definition.min!!) / (definition.step ?: 1) - 1,
                        )
                    }
                    else ->
                        OutlinedTextField(
                            input,
                            {
                                input = it
                                value = it.text
                            },
                            label = { Text(context.text(definition.title)) },
                            modifier = Modifier.fillMaxWidth(),
                            isError = validation != null,
                            singleLine =
                                definition.key !in
                                    setOf(
                                        Settings.notificationFormat.key,
                                        Settings.weatherFormat.key,
                                        Settings.statusLines.key,
                                    ),
                            keyboardOptions =
                                KeyboardOptions(
                                    keyboardType =
                                        if (definition.kind == SettingKind.INTEGER) KeyboardType.Number
                                        else KeyboardType.Text
                                ),
                        )
                }
                if (validation != null) Text(validation, color = MaterialTheme.colorScheme.error)
                PlaceholderList(Placeholders.forSetting(definition.key)) {
                    input = input.inserting(it)
                    value = input.text
                }
                if (definition.category == "appearance" && validation == null)
                    TerminalPreview(
                        settings.copy(values = settings.values + (definition.key to value))
                    )
                if (
                    (definition.category in setOf("home", "terminal", "privacy") ||
                        definition.key == Settings.inputColor.key) &&
                        definition.key != Settings.statusLines.key
                )
                    Text(
                        context.getString(TextR.string.settings_next_session),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                TextButton(onClick = { value = definition.default }) {
                    Text(context.getString(TextR.string.settings_restore_default))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(value) }, enabled = validation == null) {
                Text(context.getString(TextR.string.label_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(context.getString(TextR.string.label_cancel)) }
        },
    )
}

/** The weather service; choosing OpenWeather asks for its API key right here. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WeatherProviderDialog(model: HomeViewModel, settings: SettingsSnapshot, dismiss: () -> Unit) {
    val context = LocalContext.current
    val definition = Settings.weatherProvider.definition
    var provider by rememberSaveable { mutableStateOf(settings[Settings.weatherProvider]) }
    // Not saveable: the key stays out of the saved instance state.
    val key = remember { TextFieldState(model.weatherKey()) }
    val openWeather = provider == "openweather"
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(context.text(definition.title)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column(Modifier.fillMaxWidth().selectableGroup()) {
                    definition.choices.forEach { choice ->
                        RadioChoice(
                            context.choiceLabel(choice),
                            provider == choice,
                            Modifier.testTag("weatherProvider:$choice"),
                        ) {
                            provider = choice
                        }
                    }
                }
                if (openWeather) {
                    OutlinedSecureTextField(
                        key,
                        Modifier.fillMaxWidth().testTag("weatherKey"),
                        label = { Text(context.getString(TextR.string.label_openweather_api_key)) },
                    )
                    TextButton(
                        onClick = { model.device.open("https://home.openweathermap.org/api_keys") },
                        Modifier.testTag("openWeatherSite"),
                    ) {
                        Text(context.getString(TextR.string.label_get_weather_key))
                    }
                }
            }
        },
        confirmButton = {
            // OpenWeather without a key would only fail later.
            TextButton(
                onClick = { model.saveWeatherProvider(provider, key.text.toString(), dismiss) },
                enabled = !openWeather || key.text.isNotBlank(),
            ) {
                Text(context.getString(TextR.string.label_save))
            }
        },
        dismissButton = {
            TextButton(onClick = dismiss) { Text(context.getString(TextR.string.label_cancel)) }
        },
    )
}

/** One radio option of a dialog list; the whole row is tappable. */
@Composable
internal fun RadioChoice(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, Modifier.weight(1f))
    }
}
