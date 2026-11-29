package io.luftaquila.hometty.ui

import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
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
import io.luftaquila.hometty.platform.DeviceAccess
import io.luftaquila.hometty.resources.R as TextR
import io.luftaquila.hometty.resources.text
import io.luftaquila.hometty.runtime.labelOf
import io.luftaquila.hometty.ui.settings.PreferenceValue
import io.luftaquila.hometty.ui.settings.SettingsGlyph
import io.luftaquila.hometty.ui.settings.SettingsIcon
import io.luftaquila.hometty.ui.settings.SettingsSearch
import java.text.Collator

@Composable
fun CollectionScreen(model: HomeViewModel, kind: String) {
    val textContext = LocalContext.current
    val spec = Collections.byKind[kind] ?: return
    val entries by model.entries.collectAsStateWithLifecycle()
    val apps by model.apps.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<Entry?>(null) }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Entry?>(null) }
    var sort by rememberSaveable(kind) { mutableStateOf("name") }
    var sortMenu by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<String?>(null) }
    val collator = remember { Collator.getInstance() }
    Column(Modifier.fillMaxSize()) {
        Header(textContext.text(spec.title), model::back) {
            TextButton(onClick = { adding = true }) {
                Text(textContext.getString(TextR.string.label_add))
            }
        }
        Text(
            textContext.text(spec.description),
            Modifier.padding(horizontal = 20.dp).padding(bottom = 4.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { SettingsSearch(query, { query = it }) }
            Box {
                TextButton(
                    onClick = { sortMenu = true },
                    modifier = Modifier.padding(end = 8.dp).testTag("collectionSort"),
                ) {
                    Text(textContext.getString(sortLabel(sort)))
                }
                DropdownMenu(sortMenu, { sortMenu = false }) {
                    listOf("name", "newest", "oldest").forEach { option ->
                        DropdownMenuItem(
                            text = { Text(textContext.getString(sortLabel(option))) },
                            onClick = {
                                sort = option
                                sortMenu = false
                            },
                        )
                    }
                }
            }
        }
        val records =
            entries
                .filter {
                    it.kind == kind &&
                        (query.isBlank() ||
                            SearchIndex.score(
                                query,
                                it.name + " " + it.fields.values.joinToString(),
                            ) > 0)
                }
                .let { list ->
                    when (sort) {
                        "newest" -> list.sortedByDescending { it.created }
                        "oldest" -> list.sortedBy { it.created }
                        else -> list.sortedWith { a, b -> collator.compare(a.name, b.name) }
                    }
                }
        if (records.isEmpty())
            Text(
                textContext.getString(TextR.string.label_no_entries_tap_add_to_create_one),
                Modifier.padding(24.dp),
            )
        // Aliases keep their compact name/command row; notes and URLs use a wider preview.
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            items(records, key = { it.id }) { entry ->
                val compact = kind == Kinds.ALIAS
                Column(
                    Modifier.fillMaxWidth()
                        .combinedClickable(
                            onClick = { if (entry.fields[Fields.LOCKED] != "true") editing = entry },
                            onLongClick = { menuFor = entry.id },
                        )
                        .then(
                            if (compact) Modifier.padding(start = 20.dp, top = 2.dp, bottom = 2.dp)
                            else Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                        )
                        .testTag("entry:${entry.name}"),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 0.dp),
                    ) {
                        Text(
                            entry.name,
                            if (compact) Modifier.widthIn(min = 56.dp, max = 160.dp)
                            else Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyLarge,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (compact)
                            Text(
                                entrySummary(entry, apps, textContext),
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        Box {
                            IconButton(onClick = { menuFor = entry.id }, Modifier.size(40.dp)) {
                                SettingsIcon(SettingsGlyph.More)
                            }
                            DropdownMenu(menuFor == entry.id, { menuFor = null }) {
                                @Composable
                                fun action(label: Int, run: () -> Unit) =
                                    DropdownMenuItem(
                                        text = { Text(textContext.getString(label)) },
                                        onClick = {
                                            menuFor = null
                                            run()
                                        },
                                    )
                                when (kind) {
                                    Kinds.ALIAS ->
                                        action(TextR.string.label_use) {
                                            model.stageCommand(entry.name)
                                            model.navigate(Route.Home)
                                        }
                                    Kinds.RSS ->
                                        action(TextR.string.label_refresh) {
                                            model.runFromSettings(
                                                "rss update ${Shell.quote(entry.name)}"
                                            )
                                        }
                                    Kinds.NOTE ->
                                        action(TextR.string.label_copy) {
                                            model.device.copy(entry.fields[Fields.TEXT].orEmpty())
                                        }
                                }
                                // A locked note can be neither edited nor deleted.
                                if (entry.fields[Fields.LOCKED] != "true") {
                                    action(TextR.string.label_edit) { editing = entry }
                                    action(TextR.string.label_delete) { deleting = entry }
                                }
                            }
                        }
                    }
                    if (!compact)
                        PreferenceValue(
                            entrySummary(entry, apps, textContext),
                            maxLines = 3,
                            monospace = kind != Kinds.NOTE,
                        )
                }
            }
        }
    }
    if (adding || editing != null) {
        val existing = editing
        EntryDialog(
            spec,
            existing,
            model,
            onDismiss = {
                adding = false
                editing = null
            },
        )
    }
    deleting?.let { entry ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(textContext.getString(TextR.string.delete_entry_title, entry.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        model.deleteEntry(entry)
                        deleting = null
                    }
                ) {
                    Text(textContext.getString(TextR.string.label_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) {
                    Text(textContext.getString(TextR.string.label_cancel))
                }
            },
        )
    }
}

private fun sortLabel(sort: String) =
    when (sort) {
        "newest" -> TextR.string.sort_newest
        "oldest" -> TextR.string.sort_oldest
        else -> TextR.string.sort_name
    }

private fun entrySummary(
    entry: Entry,
    apps: List<DeviceAccess.App>,
    context: Context,
): String =
    when (entry.kind) {
        // The rule is named after its app: say whether it is off and which package it is.
        Kinds.NOTIFICATION_RULE -> {
            val packageName = entry.fields[Fields.PACKAGE].orEmpty()
            listOfNotNull(
                    context.getString(TextR.string.notification_rule_hidden)
                        .takeIf { entry.fields[Fields.ENABLED] == "false" },
                    context.getString(TextR.string.apps_unavailable)
                        .takeIf { apps.labelOf(packageName) == null },
                    packageName,
                )
                .joinToString(" · ")
        }
        Kinds.ALIAS -> entry.fields[Fields.COMMAND].orEmpty()
        Kinds.NOTE -> entry.fields[Fields.TEXT].orEmpty()
        Kinds.RSS -> entry.fields[Fields.URL].orEmpty()
        else -> ""
    }.ifBlank { context.getString(TextR.string.editor_no_details) }
