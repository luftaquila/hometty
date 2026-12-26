package io.luftaquila.hometty.platform

import io.luftaquila.hometty.core.Entry
import io.luftaquila.hometty.core.Fields
import io.luftaquila.hometty.core.Kinds
import org.junit.Assert.assertEquals
import org.junit.Test

class FeedItemsTest {
    private fun items(body: String, vararg fields: Pair<String, String>) =
        NetworkData.render(
            Entry("feed", Kinds.RSS, "feed", mapOf(*fields)),
            body.trimIndent().toByteArray(),
            null,
            "https://example.com/feed",
        )

    @Test
    fun aFormatChangesTheTextButNotTheId() {
        val atom = "<feed><entry><id>tag:1</id><title>Post</title><link href=\"https://example.com/1\"/></entry></feed>"
        assertEquals(NetworkData.Item("tag:1", "Post\nhttps://example.com/1"), items(atom).single())
        assertEquals(NetworkData.Item("tag:1", "* Post"), items(atom, Fields.FORMAT to "* {title}").single())
    }

    @Test
    fun itemsWithoutAnIdAreToldApartByTheirContent() {
        // A changelog can link every item to the same page.
        val rss =
            """
            <rss><channel>
              <item><title>1.1</title><link>https://example.com/log</link></item>
              <item><title>1.0</title><link>https://example.com/log</link></item>
              <item><description>first</description></item>
              <item><description>second</description></item>
              <item><title>guid</title><guid isPermaLink="false">7</guid></item>
            </channel></rss>
            """
        val ids = items(rss).map { it.id }
        assertEquals(5, ids.toSet().size)
        assertEquals("7", ids.last())
        assertEquals(ids, items(rss, Fields.FORMAT to "{title}").map { it.id })
    }

    @Test
    fun filtersMatchTheTitleOrTheText() {
        val rss =
            "<rss><channel><item><title>Kotlin</title></item><item><title>Java</title>" +
                "<description>kotlin too</description></item><item><title>Go</title></item></channel></rss>"
        assertEquals(
            listOf("Kotlin", "Java"),
            items(rss, Fields.INCLUDE to "(?i)kotlin", Fields.FORMAT to "{title}").map { it.text },
        )
        assertEquals(
            listOf("Go"),
            items(rss, Fields.EXCLUDE to "(?i)kotlin", Fields.FORMAT to "{title}").map { it.text },
        )
    }
}
