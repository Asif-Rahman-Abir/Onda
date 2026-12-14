package com.music.bitchord

import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.LocalMusicSort
import com.music.bitchord.data.sortedForLibrary
import org.junit.Assert.assertEquals
import org.junit.Test

class LocalTrackNumberSortTest {

    private fun song(
        id: String,
        title: String,
        track: Int? = null,
        disc: Int? = null,
    ) = Song(
        videoId = id,
        title = title,
        artist = "Artist",
        thumbnailUrl = null,
        trackNumber = track,
        localDiscNumber = disc,
    )

    @Test
    fun `TRACK_NUMBER_ASC sorts by disc then track with untagged last`() {
        val input = listOf(
            song("u1", "Alpha Untagged", track = null),
            song("d2t1", "Disc 2 Track 1", track = 1, disc = 2),
            song("d1t3", "Track 3", track = 3, disc = 1),
            song("d1t1", "Track 1", track = 1, disc = 1),
            song("d1t2", "Track 2", track = 2, disc = null),
        )
        val sorted = input.sortedForLibrary(LocalMusicSort.TRACK_NUMBER_ASC)
        assertEquals(listOf("d1t1", "d1t2", "d1t3", "d2t1", "u1"), sorted.map { it.videoId })
    }

    @Test
    fun `TRACK_NUMBER_DESC sorts by disc then track descending with untagged still last`() {
        val input = listOf(
            song("u1", "Alpha Untagged", track = null),
            song("d1t1", "Track 1", track = 1, disc = 1),
            song("d2t1", "Disc 2 Track 1", track = 1, disc = 2),
            song("d1t3", "Track 3", track = 3, disc = 1),
        )
        val sorted = input.sortedForLibrary(LocalMusicSort.TRACK_NUMBER_DESC)
        assertEquals(listOf("d2t1", "d1t3", "d1t1", "u1"), sorted.map { it.videoId })
    }
}
