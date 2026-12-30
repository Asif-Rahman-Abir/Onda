package com.music.bitchord.data.podcasts

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.Charset
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Fetches podcasts from the iTunes Search API and public-domain audiobooks
 * from the Internet Archive. No API key required.
 */
object PodcastCatalog {

    private const val ARCHIVE_BASE_URL = "https://archive.org"
    private const val RSS_NAMESPACE = "http://purl.org/rss/1.0/"
    private const val ITUNES_NAMESPACE = "http://www.itunes.com/dtds/podcast-1.0.dtd"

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
            val encoded = URLEncoder.encode(term, "UTF-8")
            val url = "https://itunes.apple.com/search?media=podcast&term=$encoded&limit=$limit"
            val body = responseBody(httpGet(url))
            val results = JSONObject(body).getJSONArray("results")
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
        }

    suspend fun searchAudiobooks(query: String, limit: Int = 25): List<AudiobookItem> =
        withContext(Dispatchers.IO) {
            val term = query.trim()
            if (term.isEmpty() || limit <= 0) return@withContext emptyList()
            val encoded = URLEncoder.encode("collection:(librivoxaudio) AND ($term)", "UTF-8")
            val url = "$ARCHIVE_BASE_URL/advancedsearch.php?q=$encoded" +
                "&fl[]=identifier,title,creator,description&rows=$limit&output=json"
            val body = responseBody(httpGet(url))
            val docs = JSONObject(body).getJSONObject("response").getJSONArray("docs")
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
                            artworkUrl = "$ARCHIVE_BASE_URL/services/img/$id",
                        ),
                    )
                }
            }
        }

    /**
     * Fetches and parses playable audio episodes from a podcast RSS feed.
     * Returns an empty list for a valid feed with no playable episodes.
     * Network, HTTP, and XML parse errors propagate to the caller.
     */
    suspend fun fetchPodcastEpisodes(feedUrl: String, limit: Int = 30): List<PodcastEpisode> =
        withContext(Dispatchers.IO) {
            val url = feedUrl.trim()
            if (url.isEmpty() || limit <= 0) return@withContext emptyList()
            val response = httpGet(url) ?: throw IOException("Request failed")
            parseRssEpisodes(
                feedUrl = url,
                xml = response.body,
                charset = httpCharset(response.contentType),
                limit = limit,
            )
        }

    /**
     * Fetches playable audio chapters for an Internet Archive audiobook identifier.
     * Returns an empty list for a valid response with no playable audio files.
     * Network, HTTP, and JSON parse errors propagate to the caller.
     */
    suspend fun fetchAudiobookChapters(identifier: String): List<PodcastEpisode> =
        withContext(Dispatchers.IO) {
            val id = identifier.trim()
            if (id.isEmpty()) return@withContext emptyList()
            val encodedId = encodePathSegment(id)
            val body = responseBody(httpGet("$ARCHIVE_BASE_URL/metadata/$encodedId"))
            val files = JSONObject(body).getJSONArray("files")
            parseAudiobookFiles(id, encodedId, files)
        }

    private fun parseRssEpisodes(
        feedUrl: String,
        xml: ByteArray,
        charset: String?,
        limit: Int,
    ): List<PodcastEpisode> {
        val factory = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = true
        }
        val parser = factory.newPullParser()
        parser.setInput(ByteArrayInputStream(xml), charset)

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
                    val namespace = parser.namespace.orEmpty()
                    currentTag = when {
                        parser.isRssNamespace() -> "rss:$tag"
                        namespace == ITUNES_NAMESPACE -> "itunes:$tag"
                        else -> ""
                    }
                    when {
                        parser.isRssTag("item") -> {
                            inItem = true
                            titleBuf.setLength(0)
                            guidBuf.setLength(0)
                            pubDateBuf.setLength(0)
                            durationBuf.setLength(0)
                            audioUrl = ""
                            itemArtwork = null
                        }
                        parser.isRssTag("image") && !inItem -> {
                            inChannelImage = true
                            channelImgUrlBuf.setLength(0)
                        }
                        parser.isRssTag("enclosure") && inItem -> {
                            val encUrl = parser.getAttributeValue(null, "url")?.trim().orEmpty()
                            val encType = parser.getAttributeValue(null, "type")?.trim().orEmpty()
                            if (encUrl.isNotEmpty() && isAudioEnclosure(encUrl, encType)) {
                                audioUrl = encUrl
                            }
                        }
                        namespace == ITUNES_NAMESPACE && tag == "image" -> {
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
                                "rss:title" -> titleBuf.append(text)
                                "rss:guid" -> guidBuf.append(text)
                                "rss:pubdate" -> pubDateBuf.append(text)
                                "itunes:duration" -> durationBuf.append(text)
                            }
                        } else if (inChannelImage && currentTag == "rss:url" && channelArtwork == null) {
                            channelImgUrlBuf.append(text)
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    when {
                        parser.isRssTag("item") && inItem -> {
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
                        parser.isRssTag("image") && inChannelImage -> {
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

    private fun XmlPullParser.isRssNamespace(): Boolean =
        namespace.isNullOrEmpty() || namespace == RSS_NAMESPACE

    private fun XmlPullParser.isRssTag(localName: String): Boolean =
        isRssNamespace() && name.equals(localName, ignoreCase = true)

    internal fun parseDurationMs(raw: String): Long {
        val text = raw.trim()
        if (text.isEmpty()) return 0L
        return if (text.contains(':')) {
            val components = text.split(':')
            if (components.size !in 2..3) return 0L
            val parts = components.map { component ->
                component.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 }
                    ?: return 0L
            }
            val seconds = if (parts.size == 3) {
                parts[0] * 3600 + parts[1] * 60 + parts[2]
            } else {
                parts[0] * 60 + parts[1]
            }
            seconds.toLong().coerceAtLeast(0L) * 1000L
        } else {
            text.toDoubleOrNull()
                ?.takeIf { it.isFinite() && it >= 0.0 }
                ?.let { (it * 1000.0).toLong().coerceAtLeast(0L) }
                ?: 0L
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

    private data class HttpResponse(val body: ByteArray, val contentType: String?)

    private fun responseBody(response: HttpResponse?): String {
        val body = response?.body ?: throw IOException("Request failed")
        return String(body, Charsets.UTF_8)
    }

    private fun httpCharset(contentType: String?): String? {
        val charsetName = contentType
            ?.split(';')
            ?.drop(1)
            ?.firstOrNull { it.substringBefore('=').trim().equals("charset", ignoreCase = true) }
            ?.substringAfter('=', "")
            ?.trim()
            ?.trim('"', '\'')
            ?.takeIf(String::isNotEmpty)
            ?: return null
        return runCatching { Charset.forName(charsetName).name() }.getOrNull()
    }

    private data class RawChapter(
        val order: Int,
        val sourceName: String,
        val extension: String,
        val episode: PodcastEpisode,
    )

    internal fun parseAudiobookFiles(
        identifier: String,
        encodedId: String,
        files: JSONArray,
    ): List<PodcastEpisode> {
        val artworkUrl = "$ARCHIVE_BASE_URL/services/img/$encodedId"
        val chapters = buildList {
            for (i in 0 until files.length()) {
                val obj = files.optJSONObject(i) ?: continue
                val name = obj.optString("name").trim()
                val extension = AUDIO_EXTENSIONS.firstOrNull { name.endsWith(it, ignoreCase = true) }
                    ?: continue
                val sourceName = name.substringBeforeLast('.')
                val original = obj.optString("original").trim()
                    .takeIf { it.isNotEmpty() && !obj.isNull("original") }
                val sourceKey = (original?.substringBeforeLast('.')
                    ?: sourceName).lowercase(Locale.US)
                val title = obj.optString("title").trim().ifBlank {
                    sourceName.substringAfterLast('/').replace('_', ' ').trim()
                }
                val audioUrl = "$ARCHIVE_BASE_URL/download/$encodedId/${encodePath(name)}"
                add(
                    RawChapter(
                        order = parseTrackOrder(obj.optString("track")),
                        sourceName = sourceName,
                        extension = extension,
                        episode = PodcastEpisode(
                            id = "$identifier:$sourceKey",
                            showId = identifier,
                            title = title.ifBlank { sourceName },
                            audioUrl = audioUrl,
                            durationMs = parseDurationMs(obj.optString("length")),
                            artworkUrl = artworkUrl,
                        ),
                    ),
                )
            }
        }
        return chapters
            .groupBy { it.episode.id }
            .values
            .map { variants ->
                variants.minWith(
                    compareBy<RawChapter>(
                        { if (it.extension == ".mp3") 0 else AUDIO_EXTENSIONS.indexOf(it.extension) + 1 },
                        { it.sourceName },
                    ),
                )
            }
            .sortedWith(compareBy<RawChapter>({ it.order }, { it.sourceName }))
            .map { it.episode }
    }

    private fun httpGet(urlString: String): HttpResponse? {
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
                val body = conn.inputStream.use { it.readBytes() }
                HttpResponse(body, conn.getHeaderField("Content-Type"))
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
