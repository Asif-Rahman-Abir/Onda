package com.music.bitchord.data.podcasts

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Fetches podcasts from the iTunes Search API and public-domain audiobooks
 * from the Internet Archive. No API key required.
 */
object PodcastCatalog {

    suspend fun searchPodcasts(query: String, limit: Int = 25): List<PodcastShow> =
        withContext(Dispatchers.IO) {
            val encoded = URLEncoder.encode(query.trim(), "UTF-8")
            val url = "https://itunes.apple.com/search?media=podcast&term=$encoded&limit=$limit"
            val body = httpGet(url) ?: return@withContext emptyList()
            val results = JSONObject(body).optJSONArray("results") ?: return@withContext emptyList()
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
            val encoded = URLEncoder.encode("collection:(librivoxaudio) AND ($query)", "UTF-8")
            val url = "https://archive.org/advancedsearch.php?q=$encoded" +
                "&fl[]=identifier,title,creator,description&rows=$limit&output=json"
            val body = httpGet(url) ?: return@withContext emptyList()
            val docs = JSONObject(body)
                .optJSONObject("response")
                ?.optJSONArray("docs") ?: return@withContext emptyList()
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
        }

    private fun httpGet(urlString: String): String? {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 10_000
        }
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
