package com.music.bitchord.data.podcasts

/**
 * Lightweight podcast show model backed by the iTunes Search API.
 */
data class PodcastShow(
    val id: String,
    val title: String,
    val author: String,
    val feedUrl: String,
    val artworkUrl: String?,
    val genre: String?,
    val episodeCount: Int = 0,
)

/**
 * Lightweight podcast episode model with optional resume position.
 */
data class PodcastEpisode(
    val id: String,
    val showId: String,
    val title: String,
    val audioUrl: String,
    val publishedAtMs: Long = 0L,
    val durationMs: Long = 0L,
    val resumePositionMs: Long = 0L,
    val artworkUrl: String? = null,
)

/**
 * Public-domain audiobook entry backed by the Internet Archive API.
 */
data class AudiobookItem(
    val identifier: String,
    val title: String,
    val author: String,
    val description: String = "",
    val artworkUrl: String? = null,
)
