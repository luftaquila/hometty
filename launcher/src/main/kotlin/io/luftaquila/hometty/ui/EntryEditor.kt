package io.luftaquila.hometty.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.luftaquila.hometty.core.*
import io.luftaquila.hometty.core.Collections
import io.luftaquila.hometty.resources.R as TextR
import io.luftaquila.hometty.resources.message
import io.luftaquila.hometty.resources.text
import io.luftaquila.hometty.runtime.labelOf
import io.luftaquila.hometty.shell.TerminalNotices
import io.luftaquila.hometty.ui.settings.ColorSwatches
import io.luftaquila.hometty.ui.settings.PreferenceRow
import io.luftaquila.hometty.ui.settings.SectionLabel
import io.luftaquila.hometty.ui.settings.SettingsGlyph
import io.luftaquila.hometty.ui.settings.TogglePreference
import io.luftaquila.hometty.ui.settings.promptPreview
import java.time.LocalTime

/** A notification as the terminal will print it, with the prompt below. */
@Composable
private fun NotificationPreview(settings: SettingsSnapshot, app: String, fields: Map<String, String>) {
    val context = LocalContext.current
    val family = rememberTerminalFontFamily(settings[Settings.font])
    val size = settings[Settings.fontSize].sp
    val runs =
        NotificationLines.runs(
            fields[Fields.FORMAT].orEmpty().ifBlank { settings[Settings.notificationFormat] },
            NotificationContent(
                fields[Fields.PACKAGE].orEmpty(),
                app,
                context.getString(TextR.string.notification_sample_title),
                context.getString(TextR.string.notification_sample_text),
            ),
        )
    val time = remember { LocalTime.now().format(TerminalNotices.TIME) }
    // A rule's color colors the whole text; without one the app name takes the accent.
    val ruleColor = fields[Fields.COLOR].orEmpty().isNotBlank()
    val text = buildAnnotatedString {
        withStyle(SpanStyle(color = color(NotificationLines.timeColor(settings)))) { append(time) }
        append(" ")
        runs.forEach { run ->
            when {
                ruleColor -> append(run.text)
                run.part == NotificationLines.Part.APP ->
                    withStyle(SpanStyle(color = color(NotificationLines.appColor(settings)))) {
                        append(run.text)
                    }
                else -> append(run.text)
            }
        }
    }
    SectionLabel(context.getString(TextR.string.notification_preview))
    Column(
        Modifier.padding(horizontal = 20.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            .background(color(settings[Settings.background]))
            .padding(16.dp)
            .testTag("notificationPreview")
    ) {
        Text(
            text,
            // A half-typed color code shows the terminal's text color until it is complete.
            color =
                runCatching { color(fields[Fields.COLOR].orEmpty()) }
                    .getOrElse { color(settings[Settings.foreground]) },
            fontFamily = family,
            fontSize = size,
            modifier = Modifier.testTag("notificationPreviewText"),
        )
        Text(
            promptPreview(settings),
            color = color(settings[Settings.inputColor]),
            fontFamily = family,
            fontSize = size,
        )
    }
}

/** An optional color: blank keeps the terminal's text color. */
@Composable
private fun ColorField(label: String, value: String, change: (String) -> Unit) {
    val context = LocalContext.current
    SectionLabel(label)
    TogglePreference(
        context.getString(TextR.string.notification_color_default),
        value.isBlank(),
        { change(if (it) "" else "#8BE9FD") },
        Modifier.testTag("colorDefault"),
    )
    if (value.isNotBlank())
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ColorSwatches(value, change)
            OutlinedTextField(
                value,
                change,
                label = { Text(context.getString(TextR.string.label_color_code)) },
                singleLine = true,
                isError = !value.matches(colorPattern),
                modifier = Modifier.fillMaxWidth().testTag("colorCode"),
                shape = RoundedCornerShape(14.dp),
            )
        }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EntryDialog(
    spec: CollectionSpec,
    entry: Entry?,
    model: HomeViewModel,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val apps by model.apps.collectAsStateWithLifecycle()
    val settings by model.settings.collectAsStateWithLifecycle()
    var name by rememberSaveable(entry?.id) { mutableStateOf(entry?.name.orEmpty()) }
    val initialFields =
        remember(entry?.id) {
            spec.fields.associate { it.key to (entry?.fields?.get(it.key) ?: it.default) }
        }
    var values by rememberSaveable(entry?.id) { mutableStateOf(initialFields) }
    fun update(key: String, value: String) {
        values = values + (key to value)
    }
    var localError by remember { mutableStateOf<String?>(null) }
    var testText by rememberSaveable { mutableStateOf("") }
    var showTest by rememberSaveable { mutableStateOf(false) }
    var picker by remember { mutableStateOf<String?>(null) }
    var discard by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    fun dismiss() {
        if (name != entry?.name.orEmpty() || values != initialFields) discard = true
        else onDismiss()
    }
    Dialog(
        onDismissRequest = { if (!saving) dismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            Modifier.fillMaxSize().safeDrawingPadding().imePadding(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column {
                Header(context.text(spec.title), { if (!saving) dismiss() }) {
                    TextButton(
                        onClick = {
                            val validation =
                                runCatching {
                                        Collections.validate(spec.kind, name, values)
                                    }
                                    .exceptionOrNull()
                            if (validation != null) localError = context.message(validation)
                            else {
                                saving = true
                                model.saveEntry(
                                    spec.kind,
                                    name,
                                    values,
                                    {
                                        saving = false
                                        onDismiss()
                                    },
                                    {
                                        saving = false
                                        localError = it
                                    },
                                )
                            }
                        },
                        enabled = !saving,
                        modifier = Modifier.testTag("entrySave"),
                    ) {
                        Text(context.getString(TextR.string.label_save))
                    }
                }
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 32.dp)) {
                    item {
                        OutlinedTextField(
                            name,
                            { name = it },
                            label = { Text(context.getString(TextR.string.label_name)) },
                            singleLine = true,
                            enabled = entry == null,
                            modifier =
                                Modifier.fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 12.dp)
                                    .testTag("entryName"),
                            shape = RoundedCornerShape(14.dp),
                        )
                    }
                    if (spec.kind == Kinds.NOTIFICATION_RULE && values[Fields.ENABLED] != "false")
                        item {
                            NotificationPreview(
                                settings,
                                apps.labelOf(values[Fields.PACKAGE])
                                    ?: context.getString(TextR.string.notification_sample_app),
                                values,
                            )
                        }
                    items(spec.fields, key = { it.key }) { field ->
                        when {
                            field.kind == SettingKind.COLOR ->
                                ColorField(context.text(field.label), values[field.key].orEmpty()) {
                                    update(field.key, it)
                                }
                            field.kind == SettingKind.BOOLEAN ->
                                TogglePreference(
                                    context.text(field.label),
                                    values[field.key].toBoolean(),
                                    { update(field.key, it.toString()) },
                                )
                            field.key == Fields.PACKAGE -> {
                                val chosen = values[field.key].orEmpty()
                                PreferenceRow(
                                    context.getString(TextR.string.apps_choose_one),
                                    when {
                                        chosen.isBlank() ->
                                            context.getString(TextR.string.apps_none_selected)
                                        else ->
                                            apps.labelOf(chosen)
                                                ?: context.getString(TextR.string.apps_unavailable)
                                    },
                                    Modifier.testTag("entryApps"),
                                    glyph = SettingsGlyph.Apps,
                                    onClick = { picker = field.key },
                                )
                            }
                            else -> {
                                var input by rememberCursorText(field.key, values[field.key].orEmpty())
                                OutlinedTextField(
                                    input,
                                    {
                                        input = it
                                        update(field.key, it.text)
                                    },
                                    label = { Text(context.text(field.label)) },
                                    // A blank rule format uses the format setting.
                                    placeholder =
                                        if (spec.kind == Kinds.NOTIFICATION_RULE && field.key == Fields.FORMAT)
                                            { { Text(settings[Settings.notificationFormat]) } }
                                        else null,
                                    minLines =
                                        if (field.key in setOf(Fields.COMMAND, Fields.TEXT, Fields.FORMAT)) 3
                                        else 1,
                                    modifier =
                                        Modifier.fillMaxWidth()
                                            .padding(horizontal = 20.dp, vertical = 8.dp),
                                    shape = RoundedCornerShape(14.dp),
                                )
                                PlaceholderList(
                                    Placeholders.forField(spec.kind, field.key),
                                    Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                                ) {
                                    input = input.inserting(it)
                                    update(field.key, input.text)
                                }
                            }
                        }
                    }
                    if (spec.kind in setOf(Kinds.NOTIFICATION_RULE, Kinds.RSS))
                        item {
                            TogglePreference(
                                context.getString(TextR.string.editor_test_pattern),
                                showTest,
                                { showTest = it },
                            )
                            if (showTest) {
                                OutlinedTextField(
                                    testText,
                                    { testText = it },
                                    label = {
                                        Text(context.getString(TextR.string.label_test_text))
                                    },
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                                )
                                if (testText.isNotBlank())
                                    Text(
                                        runCatching {
                                                val pattern =
                                                    values[Fields.INCLUDE].orEmpty()
                                                if (pattern.isBlank())
                                                    context.getString(TextR.string.label_no_pattern)
                                                else
                                                    Patterns.find(pattern, testText)
                                                        .joinToString("\n")
                                                        .ifEmpty {
                                                            context.getString(
                                                                TextR.string.label_no_matches
                                                            )
                                                        }
                                            }
                                            .getOrElse { context.message(it) },
                                        Modifier.padding(20.dp),
                                    )
                            }
                        }
                    if (localError != null)
                        item {
                            Text(
                                localError.orEmpty(),
                                Modifier.padding(20.dp),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                }
            }
        }
    }
    picker?.let { key ->
        AppPicker(apps, values[key]?.takeIf { it.isNotBlank() }, onDismiss = { picker = null }) {
            selected ->
            update(key, selected)
            if (name.isBlank()) name = apps.labelOf(selected).orEmpty()
            picker = null
        }
    }
    if (discard)
        AlertDialog(
            onDismissRequest = { discard = false },
            title = { Text(context.getString(TextR.string.label_discard_changes)) },
            confirmButton = {
                TextButton(onClick = onDismiss) {
                    Text(context.getString(TextR.string.label_discard))
                }
            },
            dismissButton = {
                TextButton(onClick = { discard = false }) {
                    Text(context.getString(TextR.string.label_keep_editing))
                }
            },
        )
}
