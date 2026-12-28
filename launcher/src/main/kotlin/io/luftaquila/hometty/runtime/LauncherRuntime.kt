package io.luftaquila.hometty.runtime

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import io.luftaquila.hometty.core.AppPrefs
import io.luftaquila.hometty.core.Fields
import io.luftaquila.hometty.core.Kinds
import io.luftaquila.hometty.core.Settings
import io.luftaquila.hometty.core.StateNames
import io.luftaquila.hometty.core.get
import io.luftaquila.hometty.data.Storage
import io.luftaquila.hometty.platform.NetworkData
import io.luftaquila.hometty.platform.NotificationAccess
import io.luftaquila.hometty.resources.R as TextR
import io.luftaquila.hometty.resources.message
import io.luftaquila.hometty.shell.CLEAR_LINE
import io.luftaquila.hometty.shell.CommandLinks
import io.luftaquila.hometty.shell.TerminalHost
import io.luftaquila.hometty.shell.TerminalNotices
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Launcher work for as long as the process runs, whichever screen is open. */
@Singleton
class LauncherRuntime
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val storage: Storage,
    private val catalog: AppCatalog,
    private val links: CommandLinks,
    private val terminals: TerminalHost,
    private val notices: TerminalNotices,
    private val banner: ErrorBanner,
    private val feeds: Feeds,
    private val tour: Tour,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var started = false
    private var foregroundWork: Job? = null

    /** Launcher windows alive; the shell stops with the last. */
    private val windows = AtomicInteger()

    private val _ready = MutableStateFlow(false)

    /** The home shell has started at least once. */
    val ready = _ready.asStateFlow()

    /** The home terminal alone is on screen; RSS command rules run only then. */
    val atHome = MutableStateFlow(false)

    /** Starts the runtime once; each launcher window calls this when it first appears. */
    fun start() {
        windows.incrementAndGet()
        if (started) return
        started = true
        scope.launch {
            failures("Startup") {
                // Rebinds the listener Android may leave unbound after the process dies.
                if (
                    NotificationManagerCompat.getEnabledListenerPackages(context)
                        .contains(context.packageName)
                )
                    NotificationListenerService.requestRebind(
                        ComponentName(context, NotificationAccess::class.java)
                    )
                withContext(Dispatchers.IO) { storage.recover() }
                catalog.refresh()
                openTerminal()
                tour.resume()
                if (storage.recoveredSettings.get())
                    notices.print(
                        context.getString(
                            TextR.string
                                .message_settings_recovered
                        )
                    )
            }
        }
        scope.launch {
            storage.settings.collect { prefs ->
                failures {
                    NetworkData.schedule(context, storage)
                    // Turning root off ends a shell that has asked for it.
                    if (terminals.bridge.rootRequested.value && !prefs[Settings.rootEnabled])
                        terminals.stop()
                }
            }
        }
        // Saved aliases and installed apps, less hidden ones, are names the shell can type.
        scope.launch {
            val hidden =
                storage
                    .entries(Kinds.APP)
                    .map(AppPrefs::hiddenIds)
                    .distinctUntilChanged()
            combine(storage.entries(Kinds.ALIAS), hidden, catalog.apps) { _, _, _ -> }
                .collect { if (_ready.value) failures { withContext(Dispatchers.IO) { links.refresh() } } }
        }
        // SCREEN_OFF is a protected broadcast: apps cannot send it.
        ContextCompat.registerReceiver(
            context,
            screen,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
            },
            ContextCompat.RECEIVER_EXPORTED,
        )
        ContextCompat.registerReceiver(
            context,
            packages,
            IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addDataScheme("package")
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    /** Opens the home shell unless it is running. */
    suspend fun openTerminal() {
        withContext(Dispatchers.IO) { terminals.openHome(storage.snapshot()) }
        _ready.value = true
    }

    fun stopTerminal() = terminals.stop()

    /** The launcher's window came to the front or left it. */
    fun foreground(active: Boolean) {
        foregroundWork?.cancel()
        if (!active) return
        foregroundWork =
            scope.launch {
                launch { failures { catalog.refresh() } }
                while (isActive) {
                    failures("RSS") { feeds.poll() }
                    delay(15000)
                }
            }
    }

    /** A window's screens closed for good (not a configuration change); the last stops the shell. */
    fun uiClosed() {
        if (windows.decrementAndGet() == 0) terminals.stop()
    }

    private fun terminalIdle(): Boolean {
        val session = terminals.session.value ?: return false
        return session.atPrompt.value && !session.inputPending.value
    }

    private val screen =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF ->
                        scope.launch {
                            failures {
                                // Only at an empty prompt: typed input must not be thrown away.
                                if (storage.snapshot()[Settings.clearOnLock] && terminalIdle())
                                    terminals.session.value?.write(CLEAR_LINE + "clear\n")
                            }
                        }
                }
            }
        }

    private val packages =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                scope.launch {
                    failures {
                        val before = catalog.apps.value
                        catalog.refresh()
                        if (intent == null || !storage.snapshot()[Settings.showChanges])
                            return@failures
                        // An update arrives as removed and added again: the added half reports it.
                        val replacing = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
                        val added = intent.action == Intent.ACTION_PACKAGE_ADDED
                        if (replacing && !added) return@failures
                        val packageName = intent.data?.schemeSpecificPart.orEmpty()
                        val label = (if (added) catalog.apps.value else before).labelOf(packageName)
                        val name = label?.let { "$it ($packageName)" } ?: packageName
                        notices.print(
                            this@LauncherRuntime.context.getString(
                                when {
                                    replacing -> TextR.string.message_app_updated
                                    added -> TextR.string.message_app_installed
                                    else -> TextR.string.message_app_removed
                                },
                                name,
                            )
                        )
                    }
                }
            }
        }

    private suspend fun failures(label: String? = null, block: suspend () -> Unit) =
        banner.catching(context, label, block)
}

/** RSS while the launcher is in the foreground: refreshes the feeds that are due. */
class Feeds
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val storage: Storage,
    private val network: NetworkData,
    private val banner: ErrorBanner,
) {
    /** One pass over the enabled feeds: fetches those due. */
    suspend fun poll() {
        val prefs = storage.settings.first()
        if (!prefs[Settings.rssEnabled]) return
        // The same test as the background refresh: an unmetered network.
        if (
            prefs[Settings.rssWifiOnly] &&
                context.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered
        )
            return
        for (feed in storage.list(Kinds.RSS).filter { it.fields[Fields.ENABLED] != "false" }) {
            try {
                val updated = storage.getState(StateNames.feedUpdated(feed.id))?.toLongOrNull() ?: 0
                if (System.currentTimeMillis() - updated > prefs[Settings.rssInterval] * 60_000L)
                    network.feed(feed)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                // A failed fetch waits a full interval too, instead of retrying every pass.
                storage.putState(mapOf(StateNames.feedUpdated(feed.id) to System.currentTimeMillis().toString()))
                banner.show("RSS ${feed.name}: ${e.message}")
            }
        }
    }

}
