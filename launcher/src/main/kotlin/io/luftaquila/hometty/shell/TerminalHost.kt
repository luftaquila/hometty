package io.luftaquila.hometty.shell

import android.content.Context
import android.os.Environment
import android.os.Process
import android.os.SystemClock
import dagger.hilt.android.qualifiers.ApplicationContext
import io.luftaquila.hometty.BuildConfig
import io.luftaquila.hometty.core.Settings
import io.luftaquila.hometty.core.SettingsSnapshot
import io.luftaquila.hometty.core.ShellMarks
import io.luftaquila.hometty.core.ShellPrompt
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
            val setup = buildString {
                append(ShellPrompt.setup(prefs))
                if (home != requestedHome)
                    append(
                        "case \"\$-\" in *i*) printf '%s\\n\\n' " +
                            io.luftaquila.hometty.core.Shell.quote(
                                context.getString(
                                    TextR.string.message_home_folder_fallback,
                                    requestedHome,
                                )
                            ) +
                            ";; esac\n"
                    )
                // The setting's maximum is BusyBox's build limit.
                val shellHistory = prefs[Settings.historyLimit]
                if (prefs[Settings.historyEnabled])
                    append(
                        "export HISTFILE=\"\$HOMETTY_DATA/.sh_history\" HISTSIZE=$shellHistory HISTFILESIZE=$shellHistory\n"
                    )
                else append("unset HISTFILE; HISTSIZE=0\n")
                // BusyBox ash: UTF-8 line editing, job control, history and completion.

                append(
                    "su() { hometty __root && command /system/bin/sh -c 'command su \"\$@\"' sh \"\$@\"; }\n"
                )
                // help, alias and unalias are the launcher's; .shrc aliases stay plain.
                append("help() { hometty help \"\$@\"; }\n")
                // calc turns file name expansion off for its line, so * is arithmetic.
                append("command alias calc='set -f; __hometty_calc'\n")
                append("__hometty_calc() { set +f; command calc \"\$@\"; }\n")
                append(
                    "alias() {\n" +
                        "  if [ -n \"\$HOMETTY_LOADING\" ]; then command alias \"\$@\"; return; fi\n" +
                        "  if [ \"\$#\" -eq 0 ]; then hometty alias; command alias; return; fi\n" +
                        "  case \"\$*\" in\n" +
                        // Forget remembered command paths, so a new alias takes over at once.
                        "    *=*) hometty alias \"\$@\" && hash -r ;;\n" +
                        "    *) hometty alias \"\$@\" 2>/dev/null || command alias \"\$@\" ;;\n" +
                        "  esac\n" +
                        "}\n"
                )
                // Shell aliases (from .shrc) go quietly; saved ones are the launcher's to remove.
                append(
                    "unalias() {\n" +
                        "  if [ -n \"\$HOMETTY_LOADING\" ]; then command unalias \"\$@\"; return; fi\n" +
                        "  hash -r\n" +
                        "  if command unalias \"\$@\" 2>/dev/null; then hometty unalias \"\$@\" 2>/dev/null; return 0; fi\n" +
                        "  hometty unalias \"\$@\"\n" +
                        "}\n"
                )
                if (prefs[Settings.showHints])
                    append(
                        "case \"\$-\" in *i*) printf 'hometty ${BuildConfig.VERSION_NAME}\\napps: list   config: settings   help\\n\\n';; esac\n"
                    )
                append(
                    "HOMETTY_LOADING=1; [ ! -f \"\$HOMETTY_DATA/.shrc\" ] || . \"\$HOMETTY_DATA/.shrc\"; unset HOMETTY_LOADING\n"
                )
                // A PS1 from .shrc keeps the prompt marks the terminal finds the prompt by.
                val start = ShellMarks.PROMPT
                val end = ShellMarks.INPUT
                append(
                    "case \"\$PS1\" in *${io.luftaquila.hometty.core.Shell.quote(start)}*) ;; " +
                        "*) PS1=${io.luftaquila.hometty.core.Shell.quote("\\[$start\\]")}\"\$PS1\"${io.luftaquila.hometty.core.Shell.quote("\\[$end\\]")} ;; esac\n"
                )
            }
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
