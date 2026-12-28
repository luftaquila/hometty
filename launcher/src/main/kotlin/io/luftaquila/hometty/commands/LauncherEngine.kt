package io.luftaquila.hometty.commands

import io.luftaquila.hometty.BuildConfig
import io.luftaquila.hometty.core.Cli
import io.luftaquila.hometty.core.Commands
import io.luftaquila.hometty.core.CliUsageException
import io.luftaquila.hometty.core.CommandNotFoundException
import io.luftaquila.hometty.core.EntryStore
import io.luftaquila.hometty.core.Settings
import io.luftaquila.hometty.core.SettingsStore
import io.luftaquila.hometty.core.Shell
import io.luftaquila.hometty.core.get
import io.luftaquila.hometty.core.Kinds
import io.luftaquila.hometty.core.Fields
import io.luftaquila.hometty.core.AppPrefs
import io.luftaquila.hometty.runtime.AppCatalog
import io.luftaquila.hometty.runtime.Tour
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/** Runs launcher commands from argv and reports output and the exit status. */
@Singleton
class LauncherEngine
@Inject
constructor(
    private val registry: CommandRegistry,
    private val texts: Texts,
    private val settings: SettingsStore,
    private val entries: EntryStore,
    private val catalog: Provider<AppCatalog>,
    private val tour: Tour,
) {
    /** Output events, then [CommandEvent.Finished] with 0, 1 (failure), 2 (usage) or 127. */
    fun execute(arguments: List<String>): Flow<CommandEvent> {
        val argv =
            arguments
                .let { if (it.firstOrNull() == "hometty") it.drop(1) else it }
                .ifEmpty { listOf("help") }
        val normalized =
            when (argv.first()) {
                "--help",
                "-h" -> listOf("help") + argv.drop(1)
                "--version",
                "-V" -> listOf("help", "--version") + argv.drop(1)
                else -> argv
            }
        val name = normalized.first()
        return flow {
                try {
                    require(Shell.render(normalized).length <= 32768) { "hometty: command too long" }
                    dispatch(normalized)
                    emit(CommandEvent.Finished(0))
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    // Usage errors name their command (and subcommand) themselves.
                    val message = texts.message(e)
                    emit(CommandEvent.Output(if (e is CliUsageException) message else named(name, message), true))
                    emit(
                        CommandEvent.Finished(
                            when (e) {
                                is CliUsageException -> 2
                                is CommandNotFoundException -> 127
                                else -> 1
                            }
                        )
                    )
                }
            }
            .flowOn(Dispatchers.IO)
    }

    private suspend fun FlowCollector<CommandEvent>.dispatch(argv: List<String>) {
        val name = argv.first()
        val command = registry[name] ?: return pathTail(argv)
        val invocation = Cli.parse(command.spec, argv)
        val call = CommandCall(command.spec, invocation, settings.snapshot(), texts) { emit(it) }
        when {
            invocation.has("help") -> call.out(Cli.help(name, invocation.action, texts::key))
            invocation.has("version") -> call.out("hometty ${BuildConfig.VERSION_NAME}")
            invocation.has("gui") -> {
                require(invocation.operands.isEmpty()) { "--gui does not take operands" }
                call.navigate(command.gui ?: error("--gui not available"))
            }
            else -> {
                command.run(call)
                if (command.spec == Commands.config && invocation.action.isEmpty()) tour.passed(Tour.Step.SETTINGS)
                if (command.spec == Commands.apps && invocation.action == "launch") tour.passed(Tour.Step.OPEN)
            }
        }
    }

    /** Names on the launcher's PATH that are not commands: aliases, then apps. */
    private suspend fun FlowCollector<CommandEvent>.pathTail(argv: List<String>) {
        val name = argv.first()
        val alias = entries.find(Kinds.ALIAS, name)
        if (alias != null) {
            // First: the CLI hangs up once it has the script.
            tour.passed(Tour.Step.ALIAS)
            emit(CommandEvent.Exec(Shell.alias(alias.name, alias.fields[Fields.COMMAND].orEmpty())))
            return
        }
        val catalog = catalog.get()
        val query = argv.joinToString(" ")
        if (!catalog.names(name, query)) throw CommandNotFoundException(name)
        // A package name opens that app; an unquoted name arrives as words, joined here.
        val app = catalog.find(if (catalog.apps.value.any { it.packageName == name }) name else query)
        // A hidden app opens only through apps launch.
        if (AppPrefs.hidden(entries.find(Kinds.APP, app.id)?.fields)) throw CommandNotFoundException(name)
        val line = catalog.launch(app)
        if (settings.snapshot()[Settings.showLaunches]) emit(CommandEvent.Output(line))
        tour.passed(Tour.Step.OPEN)
    }

    /** [message] as `command: problem` unless it names its command or hometty. */
    private fun named(command: String, message: String): String =
        if (message.startsWith("$command:") || message.startsWith("hometty:")) message else "$command: $message"
}
