package io.luftaquila.hometty.ui

import android.content.Intent
import android.net.Uri
import android.os.Process
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.luftaquila.hometty.core.*
import io.luftaquila.hometty.platform.DeviceAccess
import io.luftaquila.hometty.resources.R as TextR
import io.luftaquila.hometty.resources.choiceLabel
import io.luftaquila.hometty.resources.text
import io.luftaquila.hometty.ui.settings.SettingsLink
import io.luftaquila.hometty.ui.settings.SettingsSearch
import io.luftaquila.hometty.ui.settings.TogglePreference
import java.text.Collator
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun AppsScreen(model: HomeViewModel) {
    val context = LocalContext.current
    val apps by model.apps.collectAsStateWithLifecycle()
    val entries by model.entries.collectAsStateWithLifecycle()
    val settings by model.settings.collectAsStateWithLifecycle()
    val byLaunches = settings[Settings.appSort] == "launches"
    var query by rememberSaveable { mutableStateOf("") }
    var selected by remember { mutableStateOf<DeviceAccess.App?>(null) }
    var jumping by remember { mutableStateOf(false) }
    val stored = remember(entries) { entries.filter { it.kind == Kinds.APP }.associateBy { it.name } }
    Column(Modifier.fillMaxSize()) {
        val collator = remember { Collator.getInstance() }
        fun fields(app: DeviceAccess.App) = stored[app.id]?.fields.orEmpty()
        val favoriteLabel = context.getString(TextR.string.apps_favorite)
        val mostLaunchedLabel = context.getString(TextR.string.apps_most_launched)
        // Favorites first, then sections by name or every app by launches.
        val sections =
            remember(apps, stored, query, byLaunches, favoriteLabel, mostLaunchedLabel) {
                val visible = apps.filter { SearchIndex.score(query, it.label + " " + it.packageName) > 0 }
                val launches = { app: DeviceAccess.App -> AppLaunches.count(stored[app.id]?.fields) }
                val byName = Comparator<DeviceAccess.App> { a, b -> collator.compare(a.label, b.label) }
                buildList {
                    val favorites = visible.filter { AppPrefs.favorite(stored[it.id]?.fields) }
                    if (byLaunches) {
                        if (favorites.isNotEmpty())
                            add(favoriteLabel to AppLaunches.mostLaunched(favorites, launches, byName))
                        if (visible.isNotEmpty())
                            add(mostLaunchedLabel to AppLaunches.mostLaunched(visible, launches, byName))
                    } else {
                        if (favorites.isNotEmpty()) add(favoriteLabel to favorites.sortedWith(byName))
                        addAll(
                            AppNames.sections(visible, { it.label }, collator).map { (key, list) ->
                                key to list.sortedWith(byName)
                            }
                        )
                    }
                }
            }
        val headers = sections.runningFold(0) { at, (_, list) -> at + 1 + list.size }
        val listState = rememberLazyListState()
        val scope = rememberCoroutineScope()
        // A grid of sections, away from the back-gesture edges; name order only.
        val labels = sections.map { (key, _) -> if (key.length == 1) key else "★" }
        val jumpable = !byLaunches && labels.size > 1
        Header(context.getString(TextR.string.label_apps), model::back) {
            if (jumpable)
                TextButton(onClick = { jumping = true }, Modifier.testTag("appsJump")) {
                    Text(context.getString(TextR.string.apps_jump))
                }
        }
        SettingsSearch(
            query,
            { query = it },
            label = context.getString(TextR.string.label_search_apps),
        )
        val orders = Settings.appSort.definition.choices
        SingleChoiceSegmentedButtonRow(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).testTag("appsSort")
        ) {
            orders.forEachIndexed { index, order ->
                SegmentedButton(
                    selected = settings[Settings.appSort] == order,
                    onClick = {
                        model.setSetting(Settings.appSort.key, order)
                        // A new order starts from the top, not where the old one left the list.
                        scope.launch { listState.scrollToItem(0) }
                    },
                    shape = SegmentedButtonDefaults.itemShape(index, orders.size),
                    modifier = Modifier.testTag("appsSort:$order"),
                ) {
                    Text(context.choiceLabel(order))
                }
            }
        }
        Box(Modifier.weight(1f)) {
            LazyColumn(
                Modifier.fillMaxSize().testTag("appsList"),
                state = listState,
                contentPadding = PaddingValues(end = 8.dp, bottom = 24.dp),
            ) {
                sections.forEach { (key, list) ->
                    stickyHeader(key = "header:$key") {
                        Text(
                            key,
                            Modifier.fillMaxWidth()
                                .background(MaterialTheme.colorScheme.background)
                                .clickable(enabled = jumpable) { jumping = true }
                                .padding(horizontal = 20.dp, vertical = 6.dp)
                                .testTag("appsHeader:$key"),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    items(list, key = { "$key:${it.id}" }) { app ->
                        val fields = fields(app)
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable { selected = app }
                                .padding(start = 20.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            AppIcon(app)
                            Column(Modifier.weight(1f)) {
                                Text(app.label, style = MaterialTheme.typography.bodyLarge)
                                val launches = AppLaunches.count(fields)
                                val details = buildList {
                                    add(
                                        context.resources.getQuantityString(
                                            TextR.plurals.apps_launches,
                                            launches,
                                            launches,
                                        )
                                    )
                                    if (AppPrefs.hidden(fields))
                                        add(context.getString(TextR.string.apps_hidden))
                                    if (app.user != Process.myUserHandle())
                                        add(context.getString(TextR.string.apps_profile))
                                }
                                Text(
                                    details.joinToString(", "),
                                    Modifier.testTag("appDetails:$key:${app.id}"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(
                                onClick = {
                                    model.runFromSettings("apps launch ${Shell.quote(app.id)}")
                                }
                            ) {
                                Text(context.getString(TextR.string.label_open))
                            }
                        }
                    }
                }
            }
        }
        if (jumping)
            SectionJump(
                labels,
                pick = { index ->
                    jumping = false
                    scope.launch { listState.scrollToItem(headers[index]) }
                },
                dismiss = { jumping = false },
            )
    }
    selected?.let { app ->
        val fields = stored[app.id]?.fields.orEmpty()
        AlertDialog(
            onDismissRequest = { selected = null },
            icon = { AppIcon(app) },
            title = { Text(app.label) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    val launches = AppLaunches.count(fields)
                    Text(
                        context.resources.getQuantityString(TextR.plurals.apps_launches, launches, launches),
                        Modifier.padding(horizontal = 20.dp, vertical = 8.dp).testTag("appLaunches"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TogglePreference(
                        context.getString(TextR.string.apps_favorite),
                        AppPrefs.favorite(fields),
                        { value ->
                            model.setAppFlag(app.id, Fields.FAVORITE, value)
                        },
                    )
                    TogglePreference(
                        context.getString(TextR.string.apps_hidden),
                        AppPrefs.hidden(fields),
                        { value ->
                            model.setAppFlag(app.id, Fields.HIDDEN, value)
                        },
                    )
                    SettingsLink(context.getString(TextR.string.label_info)) {
                        model.device.launch(
                            Intent(
                                android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:${app.packageName}"),
                            )
                        )
                        selected = null
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        selected = null
                        model.runFromSettings("apps launch ${Shell.quote(app.id)}")
                    }
                ) {
                    Text(context.getString(TextR.string.label_open))
                }
            },
            dismissButton = {
                TextButton(onClick = { selected = null }) {
                    Text(context.getString(TextR.string.label_cancel))
                }
            },
        )
    }
}

/** The app list's sections as a grid; picking one jumps to it. */
@Composable
private fun SectionJump(labels: List<String>, pick: (Int) -> Unit, dismiss: () -> Unit) {
    Dialog(onDismissRequest = dismiss) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            LazyVerticalGrid(
                GridCells.Adaptive(52.dp),
                Modifier.padding(16.dp).testTag("appsJumpGrid"),
            ) {
                itemsIndexed(labels) { index, label ->
                    Box(
                        Modifier.aspectRatio(1f)
                            .clip(CircleShape)
                            .clickable { pick(index) }
                            .testTag("appsJump:$label"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            label,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}
