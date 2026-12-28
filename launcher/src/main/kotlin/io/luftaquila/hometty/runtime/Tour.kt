package io.luftaquila.hometty.runtime

import io.luftaquila.hometty.commands.Texts
import io.luftaquila.hometty.core.Commands
import io.luftaquila.hometty.core.EntryStore
import io.luftaquila.hometty.core.Fields
import io.luftaquila.hometty.core.INPUT_COLOR
import io.luftaquila.hometty.core.Kinds
import io.luftaquila.hometty.core.StateNames
import io.luftaquila.hometty.core.StateStore
import io.luftaquila.hometty.resources.R as TextR
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What the tour asks of the launcher. */
interface TourHost {
    /** Whether the Home button comes back to hometty. */
    val isHome: Boolean

    val readsNotifications: Boolean

    /** Names of the apps the shell can open, in lower case, the best example first. */
    suspend fun apps(): List<String>

    /** Whether the shell has a bundled program called [name]. */
    fun hasProgram(name: String): Boolean

    /** Prints [text] in the home terminal, above its prompt. */
    fun tell(text: String)
}

/** The tour of the basics: three things to type, each passed by doing it. */
@Singleton
class Tour
@Inject
constructor(
    private val state: StateStore,
    private val entries: EntryStore,
    private val texts: Texts,
    private val host: TourHost,
) {
    enum class Step { OPEN, ALIAS, SETTINGS }

    private val lock = Mutex()

    private suspend fun step(): Step? =
        state.getState(StateNames.TOUR)?.let { name -> Step.entries.find { it.name == name } }

    private suspend fun save(step: Step?) = state.putState(mapOf(StateNames.TOUR to step?.name.orEmpty()))

    suspend fun start() = lock.withLock {
        save(Step.OPEN)
        greet(Step.OPEN)
    }

    /** Repeats the step a closed launcher left off at. */
    suspend fun resume() = lock.withLock { step()?.let { greet(it) } }

    /** The step under way; the first one when there is none. */
    suspend fun show(): String = lock.withLock { text(step() ?: Step.OPEN.also { save(it) }) }

    suspend fun stop(): String = lock.withLock {
        save(null)
        texts.string(TextR.string.tour_stopped, typed("tour"))
    }

    /** Called when the user did what [step] asks for; other steps are left alone. */
    suspend fun passed(step: Step) = lock.withLock {
        if (step() != step) return
        val next = Step.entries.getOrNull(step.ordinal + 1)
        save(next)
        host.tell(if (next == null) end() else text(next))
    }

    /** Prints [step] under the shell's greeting, which ends with a blank line. */
    private suspend fun greet(step: Step) = host.tell(text(step).removePrefix("\n"))

    private suspend fun text(step: Step): String {
        val (app, alias) = example()
        return when (step) {
            Step.OPEN ->
                lines(
                    TextR.string.tour_open_title,
                    texts.string(TextR.string.tour_open, typed(app)),
                    texts.string(if (host.isHome) TextR.string.tour_open_home else TextR.string.tour_open_away),
                    texts.string(TextR.string.tour_skip, typed("tour stop")),
                )
            Step.ALIAS ->
                lines(
                    TextR.string.tour_alias_title,
                    texts.string(TextR.string.tour_alias, typed("alias $alias=$app"), typed(alias)),
                )
            Step.SETTINGS ->
                lines(
                    TextR.string.tour_settings_title,
                    texts.string(TextR.string.tour_settings, typed("config")),
                )
        }
    }

    private fun end(): String =
        lines(
            TextR.string.tour_end_title,
            if (host.readsNotifications) texts.string(TextR.string.tour_end_notifications)
            else
                texts.string(
                    TextR.string.tour_end_access,
                    typed("config"),
                    texts.string(TextR.string.start_title),
                ),
            texts.string(TextR.string.tour_end, typed("help"), typed("tour")),
        )

    private fun lines(title: Int, vararg lines: String) =
        "\n\u001b[1m${texts.string(title)}\u001b[0m\n" + lines.joinToString("\n") + "\n"

    /** [command] in the color of typed text. */
    private fun typed(command: String) = "$INPUT_COLOR$command\u001b[0m"

    /** An app to open and a free short name for it. */
    private suspend fun example(): Pair<String, String> {
        val apps = host.apps()
        fun free(name: String) =
            name !in Commands.byName && name !in Commands.shellBuiltins && !host.hasProgram(name)
        val app = apps.firstOrNull { it.matches(Regex("[\\p{L}\\p{N}]{3,12}")) && free(it) } ?: "chrome"
        // Consonants make the better short names: chrome is cr, youtube is yt.
        val (soft, hard) = app.drop(1).toList().partition { it in "aeiouh" }
        val alias =
            (hard + soft).map { "${app.first()}$it" }.firstOrNull { name ->
                // An alias of the user's own must survive the tour.
                val saved = entries.find(Kinds.ALIAS, name)?.fields?.get(Fields.COMMAND)
                name !in apps && free(name) && (saved == null || saved == app)
            }
        return app to (alias ?: "${app}1")
    }
}
