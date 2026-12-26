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
    fun atomEntriesLinkToThePageAndNotToTheirFeedCopy() {
        // Blogger lists the API addresses first.
        val blogger =
            """
            <feed xmlns="http://www.w3.org/2005/Atom"><entry>
              <id>tag:blogger.com,1999:blog-1.post-2</id><title type="text">Post</title>
              <link rel="edit" type="application/atom+xml" href="https://www.blogger.com/feeds/1/posts/default/2"/>
              <link rel="self" type="application/atom+xml" href="https://www.blogger.com/feeds/1/posts/default/2"/>
              <link rel="alternate" type="text/html" href="https://blog.example.com/post.html" title="Post"/>
            </entry></feed>
            """
        assertEquals("Post\nhttps://blog.example.com/post.html", items(blogger).single().text)
        // A link without rel is the page; a relative one starts from the feed's address.
        val relative =
            """<feed><entry><title>Post</title><link rel="self" href="/api/1"/><link href="/posts/1"/></entry></feed>"""
        assertEquals("Post\nhttps://example.com/posts/1", items(relative).single().text)
        val none = """<feed><entry><title>Post</title><link rel="self" href="/api/1"/></entry></feed>"""
        assertEquals("Post\n", items(none).single().text)
    }

    @Test
    fun rssItemsLinkToTheirPage() {
        val rss =
            """
            <rss xmlns:atom="http://www.w3.org/2005/Atom"><channel><item>
              <title>Post</title><atom:link rel="self" href="https://example.com/api/1"/>
              <link>https://example.com/posts/1</link>
            </item></channel></rss>
            """
        assertEquals("Post\nhttps://example.com/posts/1", items(rss).single().text)
    }

    @Test
    fun aRepublishedEntryKeepsItsOwnTitleAndLink() {
        val planet =
            """
            <feed xmlns="http://www.w3.org/2005/Atom"><entry>
              <source><id>origin</id><title>Origin</title><link href="https://origin.example.com/"/></source>
              <id>post</id><title>Post</title><link href="https://example.com/posts/1"/>
            </entry></feed>
            """
        assertEquals(NetworkData.Item("post", "Post\nhttps://example.com/posts/1"), items(planet).single())
    }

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
