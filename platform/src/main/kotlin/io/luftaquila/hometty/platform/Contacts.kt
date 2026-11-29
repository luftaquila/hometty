package io.luftaquila.hometty.platform

import io.luftaquila.hometty.resources.R as TextR
import android.Manifest
import android.content.*
import android.net.Uri
import android.os.*
import android.provider.ContactsContract
import io.luftaquila.hometty.core.Cli
import io.luftaquila.hometty.core.CliUsageException

/** The contacts: listing and editing them, and calling one. */
class Contacts(private val context: Context, private val device: DeviceAccess) {
    fun contacts(query: String): String {
        if (!device.permission(Manifest.permission.READ_CONTACTS))
            error(context.getString(TextR.string.message_no_contacts_permission))
        return ContactMatch.listed(phones(), query).take(200).joinToString("\n") {
            Cli.record(it.name, "phone" to it.number, "id" to it.contactId.toString())
        }
    }

    /** Every phone number in the contacts, ranked: default 0, mobile 1, other 2. */
    private fun phones(): List<Phone> =
        context.contentResolver
            .query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                    ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY,
                    ContactsContract.CommonDataKinds.Phone.TYPE,
                ),
                null,
                null,
                null,
            )
            ?.use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        val number = cursor.getString(2).orEmpty()
                        if (number.isBlank()) continue
                        val rank =
                            when {
                                cursor.getInt(3) != 0 -> 0
                                cursor.getInt(4) == ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE -> 1
                                else -> 2
                            }
                        add(Phone(cursor.getLong(0), cursor.getString(1).orEmpty(), number, rank))
                    }
                }
            }
            .orEmpty()

    fun contactEditor(id: String?) {
        device.launch(
            if (id == null) Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI)
            else
                Intent(
                    Intent.ACTION_EDIT,
                    ContentUris.withAppendedId(
                        ContactsContract.Contacts.CONTENT_URI,
                        id.toLongOrNull() ?: throw CliUsageException("contacts edit: expected a contact ID"),
                    ),
                )
        )
    }

    /** Calls a phone number, or the contact whose name matches [target]. */
    fun call(target: String): String {
        val query = target.trim()
        require(query.isNotEmpty()) {
            context.getString(TextR.string.message_call_target_expected)
        }
        val number =
            if (query.matches(Regex("[+0-9*#() -]{1,64}"))) query
            else {
                if (!device.permission(Manifest.permission.READ_CONTACTS))
                    error(context.getString(TextR.string.message_no_contacts_permission))
                contactNumber(query)
            }
        if (!device.permission(Manifest.permission.CALL_PHONE))
            error(context.getString(TextR.string.message_no_phone_permission))
        device.launch(Intent(Intent.ACTION_CALL, Uri.fromParts("tel", number, null)))
        return "calling $number"
    }

    /** The number of the one contact named [name]; the default number, then a mobile one. */
    private fun contactNumber(name: String): String {
        val contacts = ContactMatch.named(phones(), name)
        require(contacts.isNotEmpty()) {
            context.getString(TextR.string.message_contact_not_found, name)
        }
        require(contacts.size == 1) {
            context.getString(
                TextR.string.message_contact_ambiguous,
                name,
                contacts.values.joinToString(", ") { it.first().name },
            )
        }
        return contacts.values.single().minBy { it.rank }.number
    }
}
