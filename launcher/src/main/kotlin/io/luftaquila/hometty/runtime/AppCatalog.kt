package io.luftaquila.hometty.runtime

import android.os.Process
import io.luftaquila.hometty.commands.Texts
import io.luftaquila.hometty.core.AppLaunches
import io.luftaquila.hometty.core.AppNames
import io.luftaquila.hometty.core.EntryStore
import io.luftaquila.hometty.core.Kinds
import io.luftaquila.hometty.platform.DeviceAccess
import io.luftaquila.hometty.resources.R as TextR
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** Launchable apps: the list commands, completion, the shell's app names and screens share. */
@Singleton
class AppCatalog
@Inject
constructor(
    private val device: Provider<DeviceAccess>,
    private val entries: EntryStore,
    private val texts: Texts,
) {
    private val _apps = MutableStateFlow<List<DeviceAccess.App>>(emptyList())
    val apps = _apps.asStateFlow()

    suspend fun refresh() {
        _apps.value = withContext(Dispatchers.IO) { device.get().apps() }
    }

    /** Whether [name], or with [query] the whole typed name, names an app. */
    fun names(name: String, query: String): Boolean =
        apps.value.any {
            it.packageName == name || it.id == name || AppNames.key(it.label) == AppNames.key(query)
        }

    /** The app [query] names, ignoring case and spaces; the user's own profile first. */
    fun find(query: String): DeviceAccess.App {
        val key = AppNames.key(query)
        return requireNotNull(
            apps.value
                .filter { it.id == query || it.packageName == query || AppNames.key(it.label) == key }
                .minByOrNull { if (it.user == Process.myUserHandle()) 0 else 1 }
        ) {
            texts.string(TextR.string.app_not_found, query)
        }
    }

    /** Opens [app], counts the launch and returns the line that reports it. */
    suspend fun launch(app: DeviceAccess.App): String {
        withContext(Dispatchers.Main) { device.get().launchApp(app) }
        entries.modify(Kinds.APP, app.id) {
            it + (AppLaunches.FIELD to (AppLaunches.count(it) + 1).toString())
        }
        return "→ ${app.label} (${app.packageName})"
    }

    /** Sets every app's launch count back to 0. */
    suspend fun resetLaunches() = entries.modifyAll(Kinds.APP) { it - AppLaunches.FIELD }
}

/** The label of the app [packageName] among these apps; null when none has it. */
fun List<DeviceAccess.App>.labelOf(packageName: String?): String? =
    firstOrNull { it.packageName == packageName }?.label
