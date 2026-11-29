package io.luftaquila.hometty.core

import java.net.URI

/** Entry kinds. */
object Kinds {
    const val ALIAS = "alias"
    const val NOTE = "note"
    const val RSS = "rss"
    const val NOTIFICATION_RULE = "notificationRule"
    /** Per-app preferences, named by app id. */
    const val APP = "app"
}

/** Entry field names. */
object Fields {
    const val COMMAND = "command"
    const val TEXT = "text"
    const val LOCKED = "locked"
    const val URL = "url"
    const val ENABLED = "enabled"
    const val INCLUDE = "include"
    const val EXCLUDE = "exclude"
    const val FORMAT = "format"
    const val ENTRY_TAG = "entryTag"
    const val DATE_TAG = "dateTag"
    const val PACKAGE = "package"
    const val COLOR = "color"
    const val HIDDEN = "hidden"
    const val FAVORITE = "favorite"
    const val LAUNCHES = "launches"
}

/** The hidden and favorite flags of [Kinds.APP] entries. */
object AppPrefs {
    fun hidden(fields: Map<String, String>?) = fields?.get(Fields.HIDDEN) == "true"

    fun favorite(fields: Map<String, String>?) = fields?.get(Fields.FAVORITE) == "true"

    /** Ids of the hidden apps among [Kinds.APP] [entries]. */
    fun hiddenIds(entries: List<Entry>): Set<String> =
        entries.filter { it.kind == Kinds.APP && hidden(it.fields) }.map { it.name }.toSet()
}

data class FieldSpec(
    val key: String,
    val label: String,
    val default: String = "",
    val kind: SettingKind = SettingKind.TEXT,
)

/** [description] says what the entries are for; shown on the manager screen and its link. */
data class CollectionSpec(
    val kind: String,
    val title: String,
    val fields: List<FieldSpec>,
    val description: String = "label_collection_${kind.replace(Regex("([A-Z])"), "_$1").lowercase()}_desc",
)

object Collections {
    val all =
        listOf(
            CollectionSpec(
                Kinds.ALIAS,
                "label_aliases",
                listOf(FieldSpec(Fields.COMMAND, "label_command_arguments_1")),
            ),
            CollectionSpec(
                Kinds.NOTE,
                "label_notes",
                listOf(
                    FieldSpec(Fields.TEXT, "label_text"),
                    FieldSpec(Fields.LOCKED, "label_lock", "false", SettingKind.BOOLEAN),
                ),
            ),
            CollectionSpec(
                Kinds.RSS,
                "label_feeds",
                listOf(
                    FieldSpec(Fields.URL, "label_https_url"),
                    FieldSpec(Fields.ENABLED, "label_enabled", "true", SettingKind.BOOLEAN),
                    FieldSpec(Fields.INCLUDE, "label_include_regex"),
                    FieldSpec(Fields.EXCLUDE, "label_exclude_regex"),
                    FieldSpec(Fields.FORMAT, "label_format_2", "{title}\n{url}"),
                    FieldSpec(Fields.ENTRY_TAG, "label_entry_selector", "item, entry"),
                    FieldSpec(Fields.DATE_TAG, "label_date_selector", "pubDate, published, updated"),
                ),
            ),
            CollectionSpec(
                Kinds.NOTIFICATION_RULE,
                "label_notification_rules",
                listOf(
                    FieldSpec(Fields.PACKAGE, "label_apps"),
                    FieldSpec(Fields.ENABLED, "label_include", "true", SettingKind.BOOLEAN),
                    // Blank: the terminal's text color and the format setting.
                    FieldSpec(Fields.COLOR, "label_text_color", "", SettingKind.COLOR),
                    FieldSpec(Fields.FORMAT, "label_format_2"),
                    FieldSpec(Fields.INCLUDE, "label_include_regex"),
                    FieldSpec(Fields.EXCLUDE, "label_exclude_regex"),
                ),
            ),
        )
    val byKind = all.associateBy { it.kind }

    /** Kinds a backup holds and restores: every collection plus per-app preferences. */
    val backupKinds = all.map { it.kind }.toSet() + Kinds.APP

    /** A locked entry (a note) stays until it is unlocked. */
    fun validateRemoval(entry: Entry) {
        requireMessage(entry.fields[Fields.LOCKED] != "true", "message_note_locked", entry.name)
    }

    fun validate(kind: String, name: String, fields: Map<String, String>) {
        require(kind in backupKinds) { "unknown kind $kind" }
        requireMessage(fields.values.all { it.length <= 262144 }, "error_too_long")
        requireMessage(name.isNotBlank() && name.length <= 1024, "error_entry_name")
        val spec = byKind[kind] ?: return
        for (field in spec.fields) {
            val value = fields[field.key] ?: field.default
            if (field.kind == SettingKind.BOOLEAN)
                requireMessage(value in setOf("true", "false"), "error_field_boolean")
            if (field.kind == SettingKind.COLOR && value.isNotBlank())
                requireMessage(value.matches(colorPattern), "error_color")
            if (field.key in setOf(Fields.INCLUDE, Fields.EXCLUDE) && value.isNotBlank())
                Patterns.validate(value)
        }
        if (kind == Kinds.RSS) {
            val uri = runCatching { URI(fields[Fields.URL].orEmpty()) }.getOrNull()
            requireMessage(uri?.scheme == "https" && !uri.host.isNullOrBlank(), "error_https_url")
        }
        if (kind == Kinds.ALIAS) {
            // Messages name the alias: `alias: NAME: problem` in the terminal.
            requireMessage(
                name.matches(Regex("[\\p{L}\\p{N}_-]+")) &&
                    // The name is a file name on PATH: 255 bytes at most.
                    name.toByteArray().size <= 255 &&
                    name !in Commands.byName &&
                    name !in Commands.shellBuiltins,
                "message_alias_name_invalid_or_reserved",
                name,
            )
            requireMessage(fields[Fields.COMMAND].orEmpty().isNotBlank(), "message_no_command", name)
            requireMessage(fields[Fields.COMMAND].orEmpty().length <= 16384, "message_alias_too_long", name)
        }
        if (kind == Kinds.NOTIFICATION_RULE)
            requireMessage(fields[Fields.PACKAGE].orEmpty().matches(Regex("[A-Za-z0-9_.]+")), "message_package_required")
        if (kind == Kinds.NOTE)
            requireMessage(!fields[Fields.TEXT].isNullOrBlank(), "message_note_text_required")
    }
}
