package com.music.bitchord.data.flow

import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.LibraryPage
import com.music.bitchord.data.model.ShelfItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FlowLibraryCountTest {

    @Test
    fun favoriteArtistCountComesFromArtistsFeedAndKeepsArtistUnlock() {
        val artists = List(FlowRules.UNLOCK_ARTIST_COUNT) { index ->
            ShelfItem("Artist $index", "", null, null, "artist-$index")
        }
        val page = LibraryPage(
            likedSongs = emptyList(),
            librarySongs = emptyList(),
            shelves = listOf(
                HomeShelf("Artists", artists),
                HomeShelf("Subscriptions", listOf(ShelfItem("Subscribed", "", null, null, "subscription"))),
            ),
        )

        assertEquals(FlowRules.UNLOCK_ARTIST_COUNT, page.favoriteArtistCount)
        assertTrue(FlowRules.isUnlocked(favTrackCount = 0, favArtistCount = page.favoriteArtistCount))
    }
}
