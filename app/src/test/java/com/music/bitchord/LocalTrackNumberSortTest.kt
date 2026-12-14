package com.music.bitchord

import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.LocalMusicSort
import com.music.bitchord.data.settings.SongSort
import com.music.bitchord.data.sortedForLibrary
import com.music.bitchord.ui.screens.sortedForDetail
import org.junit.Assert.assertEquals
import org.junit.Test

class LocalTrackNumberSortTest {

    private fun song(
        id: String,
        title: String,
        track: Int? = null,
        disc: Int? = null,
        album: String? = null,
        year: Int? = null,
        genre: String? = null,
        artist: String = "Artist",
    ) = Song(
        videoId = id,
        title = title,
        artist = artist,
        albumName = album,
        thumbnailUrl = null,
        trackNumber = track,
        localDiscNumber = disc,
        localYear = year,
        localGenre = genre,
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

    @Test
    fun `YEAR, ARTIST, and GENRE sorts keep album tracks in disc and track number order`() {
        val input = listOf(
            song("t3", "Alpha Track 3", track = 3, disc = 1, album = "Hybrid Theory", year = 2000, genre = "Rock"),
            song("t1", "Zeta Track 1", track = 1, disc = 1, album = "Hybrid Theory", year = 2000, genre = "Rock"),
            song("t2", "Middle Track 2", track = 2, disc = 1, album = "Hybrid Theory", year = 2000, genre = "Rock"),
            song("newer", "Newer Album Track 1", track = 1, disc = 1, album = "Meteora", year = 2003, genre = "Rock"),
        )

        assertEquals(
            listOf("newer", "t1", "t2", "t3"),
            input.sortedForDetail(SongSort.YEAR_DESC).map { it.videoId },
        )
        assertEquals(
            listOf("t1", "t2", "t3", "newer"),
            input.sortedForDetail(SongSort.ARTIST_ASC).map { it.videoId },
        )
        assertEquals(
            listOf("t1", "t2", "t3", "newer"),
            input.sortedForDetail(SongSort.GENRE_ASC).map { it.videoId },
        )
        assertEquals(
            listOf("newer", "t1", "t2", "t3"),
            input.sortedForLibrary(LocalMusicSort.YEAR_DESC).map { it.videoId },
        )
        assertEquals(
            listOf("t1", "t2", "t3", "newer"),
            input.sortedForLibrary(LocalMusicSort.ARTIST_ASC).map { it.videoId },
        )
        assertEquals(
            listOf("t1", "t2", "t3", "newer"),
            input.sortedForLibrary(LocalMusicSort.GENRE_ASC).map { it.videoId },
        )
    }
}
