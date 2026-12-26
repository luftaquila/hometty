package io.luftaquila.hometty.commands

import io.luftaquila.hometty.Route
import io.luftaquila.hometty.core.Commands
import io.luftaquila.hometty.core.EntryStore
import io.luftaquila.hometty.core.Settings
import io.luftaquila.hometty.core.Shell
import io.luftaquila.hometty.core.StateNames
import io.luftaquila.hometty.core.StateStore
import io.luftaquila.hometty.data.Secrets
import io.luftaquila.hometty.platform.DeviceAccess
import io.luftaquila.hometty.platform.LocationAccess
import io.luftaquila.hometty.platform.MusicAccess
import io.luftaquila.hometty.platform.NetworkData
import io.luftaquila.hometty.resources.R as TextR
import javax.inject.Inject
import javax.inject.Provider
import io.luftaquila.hometty.core.get
import io.luftaquila.hometty.core.Kinds
import io.luftaquila.hometty.core.Fields

/** `help` section Tools: notes, calc, music, weather, rss. */
class ToolCommands
@Inject
constructor(
    private val entries: EntryStore,
    private val state: StateStore,
    private val device: Provider<DeviceAccess>,
    private val location: Provider<LocationAccess>,
    private val network: Provider<NetworkData>,
    private val music: Provider<MusicAccess>,
    private val secrets: Provider<Secrets>,
) : CommandGroup {
    override val commands =
        listOf(
            command(Commands.notes, gui = Route.Manage(Kinds.NOTE)) { notes() },
            // BusyBox awk in the home shell computes it; with no expression it reads lines.
            command(Commands.calc) {
                exec(
                    if (operands.isNotEmpty())
                        "exec awk -v OFMT=%.12g ${Shell.quote("BEGIN { print ($text) }")}\n"
                    else
                        "while printf 'calc> ' && IFS= read -r line && [ -n \"\$line\" ]; do\n" +
                            "  awk -v OFMT=%.12g \"BEGIN { print (\$line) }\"\n" +
                            "done\n"
                )
            },
            command(Commands.music) { out(music.get().control(action)) },
            command(Commands.weather, gui = Route.SettingsPage("weather")) {
                if (action == "key") {
                    secrets.get().set("weatherKey", operand())
                    out("weather: key saved")
                } else {
                    require(settings[Settings.weatherProvider] != "off") {
                        string(TextR.string.message_weather_off)
                    }
                    val here = location.get().coordinates()
                    // The providers name the nearest village, not the city.
                    out(network.get().weather(here.latitude, here.longitude, location.get().place(here)))
                }
            },
            command(Commands.rss, gui = Route.Manage(Kinds.RSS)) { rss() },
        )

    private suspend fun CommandCall.note() =
        requireNotNull(entries.find(Kinds.NOTE, operand())) {
            string(TextR.string.message_note_not_found, operand())
        }

    private suspend fun CommandCall.notes() {
        when (action.ifEmpty { "list" }) {
            "list" ->
                outRecords(
                    entries.list(Kinds.NOTE).map {
                        "${it.name}${if (it.fields[Fields.LOCKED] == "true") " 🔒" else ""}: ${it.fields[Fields.TEXT].orEmpty()}"
                    }
                )
            "add" -> {
                // Named by time; a note added in the same millisecond takes the next number.
                var number = System.currentTimeMillis()
                while (true) {
                    try {
                        entries.modify(Kinds.NOTE, number.toString()) { old ->
                            if (old.isNotEmpty()) throw NameTaken()
                            mapOf(Fields.TEXT to text)
                        }
                        break
                    } catch (_: NameTaken) {
                        number++
                    }
                }
                // Only the ID, so a script can keep it: id=$(notes add -- TEXT)
                out(number)
            }
            "set" -> {
                val note = note()
                require(note.fields[Fields.LOCKED] != "true") {
                    string(TextR.string.message_note_locked, note.name)
                }
                entries.put(Kinds.NOTE, note.name, note.fields + (Fields.TEXT to operands.drop(1).joinToString(" ")))
                out("${note.name}: saved")
            }
            "lock",
            "unlock" -> {
                val note = note()
                entries.put(Kinds.NOTE, note.name, note.fields + (Fields.LOCKED to (action == "lock").toString()))
                out("${note.name}: $action")
            }
            "copy" -> {
                val note = note()
                device.get().copy(note.fields[Fields.TEXT].orEmpty())
                out("${note.name}: copied")
            }
            "rm" -> {
                val note = note()
                entries.remove(Kinds.NOTE, note.name)
                out("${note.name}: removed")
            }
            else -> usage()
        }
    }

    private suspend fun CommandCall.feed() =
        requireNotNull(entries.find(Kinds.RSS, operand())) {
            string(TextR.string.message_feed_not_found, operand())
        }

    private suspend fun CommandCall.rss() {
        when (action.ifEmpty { "list" }) {
            "list" -> out(entries.list(Kinds.RSS).joinToString("\n") { "${it.name}: ${it.fields[Fields.URL]}" })
            // Adds the feed, or replaces the URL of one with that name.
            "add" -> {
                // Saving checks for an https URL (Collections.validate).
                val feed = entries.modify(Kinds.RSS, operand()) { it + (Fields.URL to operand(1)) }
                // As rss list prints it.
                out("${feed.name}: ${feed.fields[Fields.URL]}")
            }
            "rm" -> {
                val feed = feed()
                entries.remove(Kinds.RSS, feed.name)
                out("${feed.name}: removed")
            }
            "show" -> {
                val feed = feed()
                // The command prints the feed itself, so new items are not announced again.
                out(
                    state.getState(StateNames.feedText(feed.id))
                        ?: about(feed.name) { network.get().feed(feed, announce = false) }
                )
            }
            "update" ->
                for (feed in if (operands.isEmpty()) entries.list(Kinds.RSS) else listOf(feed()))
                    out("${feed.name}\n${about(feed.name) { network.get().feed(feed, announce = false) }}")
            else -> usage()
        }
    }
}

/** A note name already in use, so the next one is tried. */
private class NameTaken : RuntimeException()
