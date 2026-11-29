package io.luftaquila.hometty.platform

import org.junit.Assert.assertEquals
import org.junit.Test

class ContactMatchTest {
    private val phones =
        listOf(
            Phone(1, "홍길동", "010-1111-1111", 1),
            Phone(1, "홍길동", "02-111-1111", 2),
            Phone(2, "홍길순", "010-2222-2222", 1),
            Phone(3, "Kim Mina", "010-3333-3333", 0),
        )

    @Test
    fun spacesAndCaseDoNotMatter() {
        assertEquals(setOf(1L), ContactMatch.named(phones, "홍 길동").keys)
        assertEquals(setOf(3L), ContactMatch.named(phones, "kimmina").keys)
        assertEquals(listOf("홍길동", "홍길동"), ContactMatch.listed(phones, "홍 길동").map { it.name })
    }

    @Test
    fun anExactNameWinsOverNamesContainingIt() {
        assertEquals(setOf(1L), ContactMatch.named(phones, "홍길동").keys)
        assertEquals(setOf(1L, 2L), ContactMatch.named(phones, "홍길").keys)
    }

    @Test
    fun listingAlsoMatchesNumbers() {
        assertEquals(listOf(2L), ContactMatch.listed(phones, "2222").map { it.contactId })
        assertEquals(phones.size, ContactMatch.listed(phones, "").size)
    }
}
