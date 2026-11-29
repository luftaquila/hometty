package io.luftaquila.hometty.commands

import io.luftaquila.hometty.core.Commands
import io.luftaquila.hometty.platform.Contacts
import javax.inject.Inject
import javax.inject.Provider

/** `help` section People: call, contacts. */
class PeopleCommands @Inject constructor(private val contacts: Provider<Contacts>) : CommandGroup {
    override val commands =
        listOf(
            command(Commands.call) { out(contacts.get().call(text)) },
            command(Commands.contacts) {
                when (action.ifEmpty { "list" }) {
                    "list" -> out(contacts.get().contacts(text))
                    "add" -> contacts.get().contactEditor(null)
                    "edit" -> contacts.get().contactEditor(operand())
                    else -> usage()
                }
            },
        )
}
