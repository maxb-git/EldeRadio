package com.elderadio.app.sync

import org.junit.Assert.assertEquals
import org.junit.Test

class RssPodcastParserTest {

    @Test
    fun parseShippingForecastStyleRss_extractsTitleArtworkAndEpisodes() {
        val rssXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd">
              <channel>
                <title>The Shipping Forecast</title>
                <itunes:author>BBC Radio 4</itunes:author>
                <itunes:image href="https://example.com/shipping.jpg" />
                <item>
                  <title>Shipping Forecast - Thu 19 Dec</title>
                  <guid>bbc-sf-2026-12-19</guid>
                  <pubDate>Thu, 19 Dec 2026 00:48:00 GMT</pubDate>
                  <itunes:duration>07:15</itunes:duration>
                  <enclosure url="https://example.com/sf-19.mp3" length="5432100" type="audio/mpeg" />
                </item>
                <item>
                  <title>Shipping Forecast - Wed 18 Dec</title>
                  <guid>bbc-sf-2026-12-18</guid>
                  <itunes:duration>420</itunes:duration>
                  <enclosure url="https://example.com/sf-18.mp3" length="5100000" type="audio/mpeg" />
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val feed = RssPodcastParser.parse(rssXml)
        assertEquals("The Shipping Forecast", feed.title)
        assertEquals("BBC Radio 4", feed.author)
        assertEquals("https://example.com/shipping.jpg", feed.imageUrl)
        assertEquals(2, feed.episodes.size)

        assertEquals("Shipping Forecast - Thu 19 Dec", feed.episodes[0].title)
        assertEquals("https://example.com/sf-19.mp3", feed.episodes[0].audioUrl)
        assertEquals((7 * 60 + 15) * 1000L, feed.episodes[0].durationMs)

        assertEquals("Shipping Forecast - Wed 18 Dec", feed.episodes[1].title)
        assertEquals(420_000L, feed.episodes[1].durationMs)
    }

    @Test
    fun parseDurationMs_handlesAllItunesFormats() {
        assertEquals(360_000L, RssPodcastParser.parseDurationMs("360"))
        assertEquals((12 * 60 + 30) * 1000L, RssPodcastParser.parseDurationMs("12:30"))
        assertEquals((3600 + 5 * 60 + 22) * 1000L, RssPodcastParser.parseDurationMs("1:05:22"))
        assertEquals(0L, RssPodcastParser.parseDurationMs(""))
    }

    @Test
    fun driveCleanup_neverDeletesRssPodcastBooks() {
        val toRemove = SyncDiffPlanner.findBooksToRemove(
            localBookIds = setOf("driveBook1", "driveBookDeleted", "rss_1234567890abcdef"),
            remoteBookIds = setOf("driveBook1"),
            activePlayingBookId = null
        )
        assertEquals(setOf("driveBookDeleted"), toRemove)
    }
}
