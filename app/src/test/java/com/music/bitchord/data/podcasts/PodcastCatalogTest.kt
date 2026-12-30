package com.music.bitchord.data.podcasts

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.xmlpull.v1.XmlPullParserException
import java.io.IOException
import java.nio.charset.Charset

class PodcastCatalogTest {

    @Test
    fun durationRequiresEveryComponentAndPreservesValidComponentPositions() {
        assertEquals(754_000L, PodcastCatalog.parseDurationMs("12:34"))
        assertEquals(3_723_000L, PodcastCatalog.parseDurationMs("1:02:03"))
        assertEquals(0L, PodcastCatalog.parseDurationMs("1::3"))
        assertEquals(0L, PodcastCatalog.parseDurationMs("1:bad:3"))
        assertEquals(0L, PodcastCatalog.parseDurationMs("1:2:3:4"))
    }

    @Test
    fun audiobookChaptersPreferMp3AndFallBackToAnotherEncoding() {
        val files = JSONArray()
            .put(
                JSONObject()
                    .put("name", "Disc/chapter-01.ogg")
                    .put("title", "Chapter One")
                    .put("track", "1/2"),
            )
            .put(
                JSONObject()
                    .put("name", "Disc/chapter-01.mp3")
                    .put("title", "Chapter One")
                    .put("track", "1/2")
                    .put("length", "1:02"),
            )
            .put(
                JSONObject()
                    .put("name", "Disc/chapter-02.m4a")
                    .put("title", "Chapter Two")
                    .put("track", "2/2"),
            )

        val episodes = PodcastCatalog.parseAudiobookFiles("book", "book", files)

        assertEquals(2, episodes.size)
        assertEquals("https://archive.org/download/book/Disc/chapter-01.mp3", episodes[0].audioUrl)
        assertEquals("book:disc/chapter-01", episodes[0].id)
        assertEquals(62_000L, episodes[0].durationMs)
        assertEquals("https://archive.org/download/book/Disc/chapter-02.m4a", episodes[1].audioUrl)
    }

    @Test
    fun audiobookDerivativeGroupsWithItsOriginalRecording() {
        val files = JSONArray()
            .put(
                JSONObject()
                    .put("name", "Disc/chapter-01.flac")
                    .put("track", "1/1"),
            )
            .put(
                JSONObject()
                    .put("name", "Disc/chapter-01-128k.mp3")
                    .put("original", "Disc/chapter-01.flac")
                    .put("track", "1/1"),
            )

        val episodes = PodcastCatalog.parseAudiobookFiles("book", "book", files)

        assertEquals(1, episodes.size)
        assertEquals("book:disc/chapter-01", episodes.single().id)
        assertEquals(
            "https://archive.org/download/book/Disc/chapter-01-128k.mp3",
            episodes.single().audioUrl,
        )
    }

    @Test
    fun rssUsesHttpCharsetAndItunesNamespaceUriRegardlessOfPrefix() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val xml = """<?xml version="1.0" encoding="ISO-8859-1"?>
                <rss xmlns:pod="http://www.itunes.com/dtds/podcast-1.0.dtd"><channel>
                  <image><url>https://example.test/channel.jpg</url></image>
                  <item>
                    <title>Café episode</title><guid>episode-1</guid>
                    <pod:duration>1:02</pod:duration>
                    <enclosure url="https://example.test/episode.mp3" type="audio/mpeg"/>
                    <pod:image href="https://example.test/episode.jpg"/>
                  </item>
                </channel></rss>""".trimIndent()
            server.enqueue(
                MockResponse()
                    .setHeader("Content-Type", "application/rss+xml; charset=ISO-8859-1")
                    .setBody(Buffer().write(xml.toByteArray(Charset.forName("ISO-8859-1")))),
            )

            val episodes = PodcastCatalog.fetchPodcastEpisodes(server.url("/feed.xml").toString())

            assertEquals(1, episodes.size)
            assertEquals("Café episode", episodes.single().title)
            assertEquals(62_000L, episodes.single().durationMs)
            assertEquals("https://example.test/episode.jpg", episodes.single().artworkUrl)
        }
    }

    @Test
    fun rssHttpAndXmlFailuresPropagateInsteadOfBecomingEmptyResults() {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse().setResponseCode(503))
            assertThrows(IOException::class.java) {
                runBlocking { PodcastCatalog.fetchPodcastEpisodes(server.url("/unavailable").toString()) }
            }

            server.enqueue(MockResponse().setBody("<rss><channel></rss>"))
            assertThrows(XmlPullParserException::class.java) {
                runBlocking { PodcastCatalog.fetchPodcastEpisodes(server.url("/malformed").toString()) }
            }
        }
    }

    @Test
    fun validRssWithNoPlayableItemsReturnsAnEmptyList() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse().setBody("<rss><channel/></rss>"))

            assertTrue(PodcastCatalog.fetchPodcastEpisodes(server.url("/empty").toString()).isEmpty())
        }
    }
}
