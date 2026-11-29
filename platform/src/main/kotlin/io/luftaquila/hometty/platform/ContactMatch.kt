package io.luftaquila.hometty.platform

/** A contact's phone number; [rank] orders a contact's numbers, lowest first. */
data class Phone(val contactId: Long, val name: String, val number: String, val rank: Int)

/** Name matching that `contacts` and `call` share: case and spaces ignored. */
object ContactMatch {
    fun key(text: String) = text.filterNot(Char::isWhitespace).lowercase()

    /** The phones whose contact name contains [query], or whose number does. */
    fun listed(phones: List<Phone>, query: String): List<Phone> {
        val wanted = key(query)
        return phones.filter { key(it.name).contains(wanted) || it.number.contains(query.trim()) }
    }

    /** The contacts named [name], by id: exact names first, else names containing it. */
    fun named(phones: List<Phone>, name: String): Map<Long, List<Phone>> {
        val wanted = key(name)
        return phones
            .filter { key(it.name) == wanted }
            .ifEmpty { phones.filter { key(it.name).contains(wanted) } }
            .groupBy { it.contactId }
    }
}
