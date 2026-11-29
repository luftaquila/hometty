package io.luftaquila.hometty.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CollectionsTest {
    private fun entry(kind: String, name: String, vararg fields: Pair<String, String>) =
        Entry(name, kind, name, fields.toMap())

    @Test
    fun unknownKindsAreRefused() {
        assertThrows(IllegalArgumentException::class.java) {
            Collections.validate("aliass", "x", mapOf(Fields.COMMAND to "ls"))
        }
        Collections.validate(Kinds.APP, "com.example/.Main@0", mapOf(Fields.HIDDEN to "true"))
    }

    @Test
    fun appPreferencesReadTheirFlags() {
        assertTrue(AppPrefs.hidden(mapOf(Fields.HIDDEN to "true")))
        assertFalse(AppPrefs.hidden(mapOf(Fields.HIDDEN to "false")))
        assertFalse(AppPrefs.hidden(null))
        assertTrue(AppPrefs.favorite(mapOf(Fields.FAVORITE to "true")))
        assertEquals(
            setOf("a"),
            AppPrefs.hiddenIds(
                listOf(
                    entry(Kinds.APP, "a", Fields.HIDDEN to "true"),
                    entry(Kinds.APP, "b", Fields.FAVORITE to "true"),
                    entry(Kinds.NOTE, "c", Fields.HIDDEN to "true"),
                )
            ),
        )
    }

    @Test
    fun ruleForFindsTheRuleOfAPackage() {
        val rules = listOf(entry(Kinds.NOTIFICATION_RULE, "Chat", Fields.PACKAGE to "com.chat"))
        assertEquals("Chat", NotificationLines.ruleFor(rules, "com.chat")?.name)
        assertNull(NotificationLines.ruleFor(rules, "com.mail"))
    }

    @Test
    fun searchAndSectionsShareTheHangulInitials() {
        assertEquals("ㄱ", AppNames.index("까치"))
        assertTrue(SearchIndex.score("ㄱㅊ", "까치") > 0)
        assertTrue(SearchIndex.score("ㄲㅊ", "까치") > 0)
        // A decomposed (NFD) label matches as its composed form.
        assertTrue(SearchIndex.score("ㅋㅋㅇ", java.text.Normalizer.normalize("카카오", java.text.Normalizer.Form.NFD)) > 0)
    }
}
