package io.luftaquila.hometty.core

import java.text.Normalizer
import java.util.Locale

object AppNames {
    fun key(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFC)
            .filterNot(Char::isWhitespace)
            .lowercase(Locale.ROOT)

    /** Section order of app lists: Latin letters, Hangul initial consonants, then the rest. */
    val indexOrder = ('A'..'Z').map(Char::toString) + "ㄱㄴㄷㄹㅁㅂㅅㅇㅈㅊㅋㅌㅍㅎ".map(Char::toString) + "#"

    private const val INITIALS = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ"
    private val plain = mapOf('ㄲ' to 'ㄱ', 'ㄸ' to 'ㄷ', 'ㅃ' to 'ㅂ', 'ㅆ' to 'ㅅ', 'ㅉ' to 'ㅈ')

    /** The initial consonant of a Hangul syllable or consonant [c], ㄲ folded to ㄱ; else null. */
    fun initial(c: Char): Char? =
        when (c) {
            in '가'..'힣' -> INITIALS[(c.code - 0xAC00) / 588].let { plain[it] ?: it }
            in INITIALS -> plain[c] ?: c
            else -> null
        }

    /** [text] with each Hangul syllable as its initial consonant, ㄲ folded to ㄱ. */
    fun initials(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFC).map { initial(it) ?: it }.joinToString("")

    /** The section of a label: its first letter, or the plain initial consonant of Hangul. */
    fun index(label: String): String {
        val c = label.trim().firstOrNull() ?: return "#"
        return when (c) {
            in 'a'..'z',
            in 'A'..'Z' -> c.uppercase()
            else -> initial(c)?.toString() ?: "#"
        }
    }

    /** [items] in sections by [index] of [label], each sorted by [comparator]. */
    fun <T> sections(
        items: List<T>,
        label: (T) -> String,
        comparator: Comparator<in String>,
    ): List<Pair<String, List<T>>> =
        items
            .groupBy { index(label(it)) }
            .toSortedMap(compareBy { indexOrder.indexOf(it) })
            .map { (key, list) -> key to list.sortedWith { a, b -> comparator.compare(label(a), label(b)) } }

    fun commands(label: String): Set<String> {
        val words = label.trim().split(Regex("\\s+"))
        return setOf(label, words.firstOrNull().orEmpty(), words.joinToString(""))
            .flatMap { listOf(it, it.lowercase(Locale.ROOT), it.uppercase(Locale.ROOT)) }
            .filter { it.isNotBlank() }
            .toSet()
    }
}

/** How well a typed query matches a name: whole, start, part, or Hangul initials. */
object SearchIndex {
    fun score(query: String, text: String): Int {
        val q = Normalizer.normalize(query.trim(), Normalizer.Form.NFC).lowercase()
        val t = Normalizer.normalize(text, Normalizer.Form.NFC).lowercase()
        return when {
            q.isEmpty() -> 1
            t == q -> 100
            t.startsWith(q) -> 80
            t.contains(q) -> 60
            AppNames.initials(t).contains(AppNames.initials(q)) -> 40
            else -> 0
        }
    }
}
