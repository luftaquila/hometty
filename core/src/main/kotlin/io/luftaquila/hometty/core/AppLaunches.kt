package io.luftaquila.hometty.core

import kotlin.math.roundToInt

/**
 * How often each app was opened from the launcher, kept as the [FIELD] field of its "app" entry.
 * Launches from elsewhere (recent apps, notifications, other apps) are not counted.
 */
object AppLaunches {
    const val FIELD = "launches"

    /** The count in an app entry's [fields]; 0 without one. */
    fun count(fields: Map<String, String>?): Int =
        fields?.get(FIELD)?.toIntOrNull()?.coerceAtLeast(0) ?: 0

    /** [items] most launched first; apps launched equally often keep [byName]'s order. */
    fun <T> mostLaunched(items: List<T>, launches: (T) -> Int, byName: Comparator<in T>): List<T> =
        items.sortedWith(compareByDescending(launches).then(byName))

    /** The first lines of `apps status`: launches counted in all and apps launched. */
    fun summary(total: Int, apps: Int): String = "launches: $total\napps: $apps"

    /**
     * Lines of `apps status` after [summary]: each app's count, its share of [total] and its
     * name. Counts and shares come first, right-aligned, so names of any width line up.
     */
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
