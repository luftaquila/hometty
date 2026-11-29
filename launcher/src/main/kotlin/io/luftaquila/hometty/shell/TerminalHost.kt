package io.luftaquila.hometty.shell

import android.content.Context
import android.os.Environment
import android.os.Process
import android.os.SystemClock
import dagger.hilt.android.qualifiers.ApplicationContext
import io.luftaquila.hometty.BuildConfig
import io.luftaquila.hometty.core.Settings
import io.luftaquila.hometty.core.SettingsSnapshot
import io.luftaquila.hometty.core.ShellSetup
import io.luftaquila.hometty.core.get
import io.luftaquila.hometty.resources.R as TextR
import io.luftaquila.hometty.terminal.TerminalSession
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Internal storage root: the shell's default home. */
@Suppress("DEPRECATION")
fun sharedStorage(): File = Environment.getExternalStorageDirectory()

/** The app's own folder ($HOMETTY_DATA): history and .shrc, and the fallback home. */
fun appFolder(context: Context): File = File(context.filesDir, "home").apply { mkdirs() }

@Singleton
class TerminalHost
@Inject
constructor(
    @ApplicationContext private val context: Context,
    val bridge: ShellBridge,
    private val links: CommandLinks,
    private val notices: TerminalNotices,
) {
    val session = MutableStateFlow<TerminalSession?>(null)

    private val opening = Mutex()

    /** Prompt, launcher functions and .shrc: sourced by the terminal and by one-off runs. */
    private val setupFile = File(context.filesDir, "shell-setup.sh")

    /** The folder the current terminal started in. */
    @Volatile private var home = appFolder(context).path

    /** Variables every home shell gets: the launcher connection, PATH and the app's folder. */
    private fun shellEnvironment() = bridge.environment + ("HOMETTY_DATA" to appFolder(context).path)

    /** Whether setup files left by terminals of earlier processes were deleted. */
    private var cleaned = false

    suspend fun openHome(prefs: SettingsSnapshot): Unit =
        opening.withLock {
            if (session.value != null && session.value?.exit?.value == null) return
            if (!cleaned) {
                cleaned = true
                // A killed process leaves its setup file: delete those from earlier processes.
                val started =
                    System.currentTimeMillis() - SystemClock.elapsedRealtime() +
                        Process.getStartElapsedRealtime()
                context.filesDir
                    .listFiles { file -> file.name.startsWith("shellrc-") && file.lastModified() < started }
                    ?.forEach { it.delete() }
            }
            links.refresh()
            io.luftaquila.hometty.terminal.BusyBox.installApplets(context)
            session.value?.close()
            // A failed start leaves no session, so the home screen offers retry.
            session.value = null
            // A home folder that cannot be entered falls back to the app's folder.
            val data = appFolder(context)
            val requestedHome = prefs[Settings.shellHome].ifBlank { sharedStorage().path }
            home = if (io.luftaquila.hometty.core.usableHomeFolder(requestedHome)) requestedHome else data.path
            val notice =
                context.getString(TextR.string.message_home_folder_fallback, requestedHome)
                    .takeIf { home != requestedHome }
            val setup = ShellSetup.script(prefs, BuildConfig.VERSION_NAME, notice)
            setupFile.writeText(setup)
            session.value =
                TerminalSession(
                    context,
                    null,
                    home,
                    prefs[Settings.maxLines],
                    setup,
                    shellEnvironment(),
                    deferUntilMeasured = true,
                )
            notices.attach(session.value)
        }

    /** The shell's history file. */
    fun historyFile(): File = File(appFolder(context), ".sh_history")

    fun stop() {
        bridge.rootRequested.value = false
        notices.attach(null)
        session.value?.close()
        session.value = null
    }
}

/** Ctrl-E then Ctrl-U: clears the whole typed line before the launcher's text. */
const val CLEAR_LINE = "\u0005\u0015"
