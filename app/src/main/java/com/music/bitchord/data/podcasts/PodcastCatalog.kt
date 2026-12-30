package com.music.bitchord.data.podcasts

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Fetches podcasts from the iTunes Search API and public-domain audiobooks
 * from the Internet Archive. No API key required.
 */
object PodcastCatalog {

    private val AUDIO_EXTENSIONS = listOf(".mp3", ".m4a", ".aac", ".ogg", ".opus", ".wav", ".flac")
    private val PUB_DATE_PATTERNS = listOf(
        "EEE, dd MMM yyyy HH:mm:ss Z",
        "EEE, dd MMM yyyy HH:mm:ss z",
        "dd MMM yyyy HH:mm:ss Z",
        "EEE, d MMM yyyy HH:mm:ss Z",
    )

    suspend fun searchPodcasts(query: String, limit: Int = 25): List<PodcastShow> =
        withContext(Dispatchers.IO) {
            val term = query.trim()
            if (term.isEmpty() || limit <= 0) return@withContext emptyList()
            runCatching {
                val encoded = URLEncoder.encode(term, "UTF-8")
                val url = "https://itunes.apple.com/search?media=podcast&term=$encoded&limit=$limit"
                val body = httpGet(url) ?: return@runCatching emptyList()
                val results = JSONObject(body).optJSONArray("results") ?: return@runCatching emptyList()
                buildList {
                    for (i in 0 until results.length()) {
                        val obj = results.optJSONObject(i) ?: continue
                        val feedUrl = obj.optString("feedUrl")
                        if (feedUrl.isBlank()) continue
                        add(
                            PodcastShow(
                                id = obj.optLong("collectionId").toString(),
                                title = obj.optString("collectionName"),
                                author = obj.optString("artistName"),
                                feedUrl = feedUrl,
                                artworkUrl = obj.optString("artworkUrl600").ifBlank {
                                    obj.optString("artworkUrl100").ifBlank { null }
                                },
                                genre = obj.optString("primaryGenreName").ifBlank { null },
                                episodeCount = obj.optInt("trackCount", 0),
                            ),
                        )
                    }
                }
            }.getOrDefault(emptyList())
        }

    suspend fun searchAudiobooks(query: String, limit: Int = 25): List<AudiobookItem> =
        withContext(Dispatchers.IO) {
            val term = query.trim()
            if (term.isEmpty() || limit <= 0) return@withContext emptyList()
            runCatching {
                val encoded = URLEncoder.encode("collection:(librivoxaudio) AND ($term)", "UTF-8")
                val url = "https://archive.org/advancedsearch.php?q=$encoded" +
                    "&fl[]=identifier,title,creator,description&rows=$limit&output=json"
                val body = httpGet(url) ?: return@runCatching emptyList()
                val docs = JSONObject(body)
                    .optJSONObject("response")
                    ?.optJSONArray("docs") ?: return@runCatching emptyList()
                buildList {
                    for (i in 0 until docs.length()) {
                        val obj = docs.optJSONObject(i) ?: continue
                        val id = obj.optString("identifier")
                        if (id.isBlank()) continue
                        add(
                            AudiobookItem(
                                identifier = id,
                                title = obj.optString("title"),
                                author = obj.optString("creator").ifBlank { "Unknown" },
                                description = obj.optString("description"),
                                artworkUrl = "https://archive.org/services/img/$id",
                            ),
                        )
                    }
                }
            }.getOrDefault(emptyList())
        }

    /**
     * Fetches and parses playable audio episodes from a podcast RSS feed.
     * Returns an empty list on network, HTTP, or XML parse errors.
     */
    suspend fun fetchPodcastEpisodes(feedUrl: String, limit: Int = 30): List<PodcastEpisode> =
        withContext(Dispatchers.IO) {
            val url = feedUrl.trim()
            if (url.isEmpty() || limit <= 0) return@withContext emptyList()
            runCatching {
                val xml = httpGet(url) ?: return@runCatching emptyList()
                parseRssEpisodes(feedUrl = url, xml = xml, limit = limit)
            }.getOrDefault(emptyList())
        }

    /**
     * Fetches playable MP3 chapters for an Internet Archive audiobook identifier.
     * Returns an empty list on network, HTTP, or JSON parse errors.
     */
    suspend fun fetchAudiobookChapters(identifier: String): List<PodcastEpisode> =
        withContext(Dispatchers.IO) {
            val id = identifier.trim()
            if (id.isEmpty()) return@withContext emptyList()
            runCatching {
                val encodedId = encodePathSegment(id)
                val body = httpGet("https://archive.org/metadata/$encodedId")
                    ?: return@runCatching emptyList()
                val files = JSONObject(body).optJSONArray("files")
                    ?: return@runCatching emptyList()
                val artworkUrl = "https://archive.org/services/img/$encodedId"

                data class RawChapter(val order: Int, val name: String, val episode: PodcastEpisode)

                val chapters = buildList {
                    for (i in 0 until files.length()) {
                        val obj = files.optJSONObject(i) ?: continue
                        val name = obj.optString("name").trim()
                        if (name.isEmpty() || !name.endsWith(".mp3", ignoreCase = true)) continue
                        val title = obj.optString("title").trim().ifBlank {
                            name.substringAfterLast('/')
                                .removeSuffix(".mp3")
                                .removeSuffix(".MP3")
                                .replace('_', ' ')
                                .trim()
                        }
                        val audioUrl = "https://archive.org/download/$encodedId/${encodePath(name)}"
                        val durationMs = parseDurationMs(obj.optString("length"))
                        val order = parseTrackOrder(obj.optString("track"))
                        add(
                            RawChapter(
                                order = order,
                                name = name,
                                episode = PodcastEpisode(
                                    id = "$id:$name",
                                    showId = id,
                                    title = title.ifBlank { name },
                                    audioUrl = audioUrl,
                                    durationMs = durationMs,
                                    artworkUrl = artworkUrl,
                                ),
                            ),
                        )
                    }
                }
                chapters.sortedWith(compareBy<RawChapter>({ it.order }, { it.name }))
                    .map { it.episode }
                    .distinctBy { it.id }
            }.getOrDefault(emptyList())
        }

    private fun parseRssEpisodes(feedUrl: String, xml: String, limit: Int): List<PodcastEpisode> {
        val factory = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = false
        }
        val parser = factory.newPullParser()
        parser.setInput(StringReader(xml))

        val episodes = mutableListOf<PodcastEpisode>()
        val seenIds = mutableSetOf<String>()
        var inItem = false
        var inChannelImage = false
        var currentTag = ""

        var channelArtwork: String? = null
        val titleBuf = StringBuilder()
        val guidBuf = StringBuilder()
        val pubDateBuf = StringBuilder()
        val durationBuf = StringBuilder()
        val channelImgUrlBuf = StringBuilder()
        var audioUrl = ""
        var itemArtwork: String? = null

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT && episodes.size < limit) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name?.lowercase(Locale.US).orEmpty()
                    currentTag = tag
                    when {
                        tag == "item" -> {
                            inItem = true
                            titleBuf.setLength(0)
                            guidBuf.setLength(0)
                            pubDateBuf.setLength(0)
                            durationBuf.setLength(0)
                            audioUrl = ""
                            itemArtwork = null
                        }
                        tag == "image" && !inItem -> {
                            inChannelImage = true
                            channelImgUrlBuf.setLength(0)
                        }
                        tag == "enclosure" && inItem -> {
                            val encUrl = parser.getAttributeValue(null, "url")?.trim().orEmpty()
                            val encType = parser.getAttributeValue(null, "type")?.trim().orEmpty()
                            if (encUrl.isNotEmpty() && isAudioEnclosure(encUrl, encType)) {
                                audioUrl = encUrl
                            }
                        }
                        tag == "itunes:image" -> {
                            val href = parser.getAttributeValue(null, "href")?.trim().orEmpty()
                            if (href.isNotEmpty()) {
                                if (inItem) {
                                    itemArtwork = href
                                } else if (channelArtwork == null) {
                                    channelArtwork = href
                                }
                            }
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    val text = parser.text.orEmpty()
                    if (text.isNotEmpty()) {
                        if (inItem) {
                            when (currentTag) {
                                "title" -> titleBuf.append(text)
                                "guid" -> guidBuf.append(text)
                                "pubdate" -> pubDateBuf.append(text)
                                "itunes:duration" -> durationBuf.append(text)
                            }
                        } else if (inChannelImage && currentTag == "url" && channelArtwork == null) {
                            channelImgUrlBuf.append(text)
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.name?.lowercase(Locale.US).orEmpty()
                    when {
                        tag == "item" && inItem -> {
                            if (audioUrl.isNotEmpty()) {
                                val id = guidBuf.toString().trim().ifBlank { audioUrl }
                                if (seenIds.add(id)) {
                                    episodes.add(
                                        PodcastEpisode(
                                            id = id,
                                            showId = feedUrl,
                                            title = titleBuf.toString().trim()
                                                .ifBlank { "Episode ${episodes.size + 1}" },
                                            audioUrl = audioUrl,
                                            publishedAtMs = parsePubDateMs(pubDateBuf.toString()),
                                            durationMs = parseDurationMs(durationBuf.toString()),
                                            artworkUrl = itemArtwork ?: channelArtwork,
                                        ),
                                    )
                                }
                            }
                            inItem = false
                        }
                        tag == "image" && inChannelImage -> {
                            val imgUrl = channelImgUrlBuf.toString().trim()
                            if (imgUrl.isNotEmpty() && channelArtwork == null) {
                                channelArtwork = imgUrl
                            }
                            inChannelImage = false
                        }
                    }
                    currentTag = ""
                }
            }
            eventType = parser.next()
        }
        return episodes
    }

    private fun isAudioEnclosure(url: String, mimeType: String): Boolean {
        if (mimeType.startsWith("audio/", ignoreCase = true)) return true
        if (mimeType.isNotBlank()) return false
        val path = url.substringBefore('?').substringBefore('#').lowercase(Locale.US)
        return AUDIO_EXTENSIONS.any { path.endsWith(it) }
    }

    private fun parseDurationMs(raw: String): Long {
        val text = raw.trim()
        if (text.isEmpty()) return 0L
        return if (text.contains(':')) {
            val parts = text.split(':').mapNotNull { it.trim().toDoubleOrNull() }
            when (parts.size) {
                3 -> ((parts[0] * 3600) + (parts[1] * 60) + parts[2]).toLong() * 1000L
                2 -> ((parts[0] * 60) + parts[1]).toLong() * 1000L
                1 -> (parts[0] * 1000.0).toLong()
                else -> 0L
            }.coerceAtLeast(0L)
        } else {
            text.toDoubleOrNull()?.let { (it * 1000.0).toLong().coerceAtLeast(0L) } ?: 0L
        }
    }

    private fun parsePubDateMs(raw: String): Long {
        val text = raw.trim()
        if (text.isEmpty()) return 0L
        for (pattern in PUB_DATE_PATTERNS) {
            val parsed = runCatching {
                SimpleDateFormat(pattern, Locale.US).apply { isLenient = true }.parse(text)?.time
            }.getOrNull()
            if (parsed != null && parsed > 0L) return parsed
        }
        return 0L
    }

    private fun parseTrackOrder(raw: String): Int {
        val leading = raw.trim().substringBefore('/').trim()
        return leading.toIntOrNull() ?: Int.MAX_VALUE
    }

    private fun encodePathSegment(segment: String): String =
        URLEncoder.encode(segment, "UTF-8").replace("+", "%20")

    private fun encodePath(path: String): String =
        path.split('/').joinToString("/") { encodePathSegment(it) }

    private fun httpGet(urlString: String): String? {
        val conn = runCatching {
            (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("User-Agent", "ReChord/1.0")
            }
        }.getOrNull() ?: return null
        return try {
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            conn.disconnect()
        }
    }
}
