package io.luftaquila.hometty.core

import kotlin.math.roundToInt

/** App launches from the launcher, kept as the [FIELD] field of each [Kinds.APP] entry. */
object AppLaunches {
    const val FIELD = Fields.LAUNCHES

    /** The count in an app entry's [fields]; 0 without one. */
    fun count(fields: Map<String, String>?): Int =
        fields?.get(FIELD)?.toIntOrNull()?.coerceAtLeast(0) ?: 0

    /** [items] most launched first; apps launched equally often keep [byName]'s order. */
    fun <T> mostLaunched(items: List<T>, launches: (T) -> Int, byName: Comparator<in T>): List<T> =
        items.sortedWith(compareByDescending(launches).then(byName))

    /** The first lines of `apps status`: apps launched and launches counted in all. */
    fun summary(total: Int, apps: Int): String = "apps: $apps\nlaunches: $total"

    /** Count, share of [total] and name of each app, counts right-aligned. */
    fun table(rows: List<Pair<String, Int>>, total: Int): String {
        val width = rows.maxOfOrNull { it.second.toString().length } ?: 0
        return rows.joinToString("\n") { (name, launches) ->
            "${launches.toString().padStart(width)}  ${share(launches, total).padStart(4)}  $name"
        }
    }

    /** [launches] as a whole percentage of [total]; a share that rounds to 0 shows as "<1%". */
    fun share(launches: Int, total: Int): String {
        if (total <= 0 || launches <= 0) return "0%"
        val percent = (launches * 100.0 / total).roundToInt()
        return if (percent == 0) "<1%" else "$percent%"
    }
}
