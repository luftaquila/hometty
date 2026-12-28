package io.luftaquila.hometty.core

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

/** Saved settings. Every write is checked against the setting definitions. */
interface SettingsStore {
    val settings: Flow<SettingsSnapshot>

    suspend fun snapshot(): SettingsSnapshot

    suspend fun set(key: String, value: String)

    suspend fun update(values: Map<String, String>)

    suspend fun reset(key: String)
}

/** Records people keep (aliases, notes, feeds...). Every write is checked by its collection. */
interface EntryStore {
    suspend fun list(kind: String): List<Entry>

    /** The entry of [kind] whose name or id is [name]. */
    suspend fun find(kind: String, name: String): Entry?

    suspend fun put(kind: String, name: String, fields: Map<String, String>): Entry

    /** Stores [change] applied to the current fields of [name], in one step. */
    suspend fun modify(
        kind: String,
        name: String,
        change: (Map<String, String>) -> Map<String, String>,
    ): Entry

    /** Stores [change] applied to the fields of every entry of [kind], all in one step. */
    suspend fun modifyAll(kind: String, change: (Map<String, String>) -> Map<String, String>)

    suspend fun remove(kind: String, name: String)
}

/** State the app makes for itself (caches, counters): not records people keep, not backed up. */
interface StateStore {
    suspend fun getState(name: String): String?

    suspend fun putState(values: Map<String, String>)
}

/** Names in [StateStore], kept in one place for every module that reads or writes them. */
object StateNames {
    /** The step the tour is at; empty when it is not under way. */
    const val TOUR = "tour"

    fun feedText(feedId: String) = "rss.$feedId.text"

    /** Epoch milliseconds of the last successful fetch. */
    fun feedUpdated(feedId: String) = "rss.$feedId.updated"

    /** Comma-separated hashes of the ids of items earlier fetches had. */
    fun feedSeen(feedId: String) = "rss.$feedId.seen"
}

@Serializable
data class Entry(
    val id: String,
    val kind: String,
    val name: String,
    val fields: Map<String, String> = emptyMap(),
    val created: Long = System.currentTimeMillis(),
)

@Serializable
data class Backup(val version: Int = 1, val settings: SettingsSnapshot, val entries: List<Entry>)
