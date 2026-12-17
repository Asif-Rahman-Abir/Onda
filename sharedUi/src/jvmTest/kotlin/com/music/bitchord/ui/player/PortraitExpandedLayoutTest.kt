package com.music.bitchord.ui.player

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PortraitExpandedLayoutTest {

    @Test
    fun anchorsCreditsAtBottomAndExtendsFramedCoverToCameraCutoutWithStatsOn() {
        val layout = computePortraitExpandedLayout(
            maxHeight = 484.dp,
            roomy = 532.dp,
            maxArtWidth = 387.dp,
            artTitleGap = 48.dp,
            expandedHeaderHeight = 80.dp,
            topLift = 36.dp,
        )

        assertEquals(387.dp, layout.wantArt)
        assertEquals(387.dp, layout.fullArt)
        assertEquals(404.dp, layout.titleTop)
        assertTrue("Cover should extend upward into topLift", layout.artTop < -30.dp)
        assertTrue(
            "Cover bottom must stay clear of NerdAndAutomixStats above title",
            layout.artTop + layout.fullArt <= layout.titleTop - 48.dp,
        )
    }

    @Test
    fun keepsCreditsPinnedAndCoverFullSizeWhenStatsOff() {
        val layout = computePortraitExpandedLayout(
            maxHeight = 484.dp,
            roomy = 532.dp,
            maxArtWidth = 387.dp,
            artTitleGap = 20.dp,
            expandedHeaderHeight = 80.dp,
            topLift = 36.dp,
        )

        assertEquals(387.dp, layout.fullArt)
        assertEquals(404.dp, layout.titleTop)
        assertTrue(layout.artTop + layout.fullArt <= layout.titleTop - 20.dp)
    }

    @Test
    fun fullScreenModeMatchesFramedTitleTopSoTogglingDoesNotJumpCredits() {
        val framed = computePortraitExpandedLayout(
            maxHeight = 484.dp,
            roomy = 532.dp,
            maxArtWidth = 387.dp,
            artTitleGap = 48.dp,
            expandedHeaderHeight = 80.dp,
            topLift = 36.dp,
        )
        val fullScreen = computePortraitExpandedLayout(
            maxHeight = 484.dp,
            roomy = 532.dp,
            maxArtWidth = 351.dp,
            artTitleGap = 48.dp,
            expandedHeaderHeight = 80.dp,
            topLift = 0.dp,
        )

        assertEquals(framed.titleTop, fullScreen.titleTop)
        assertTrue(fullScreen.artTop >= 0.dp)
    }

    @Test
    fun compactPortraitNeverClipsAboveBoxTop() {
        val compact = computePortraitExpandedLayout(
            maxHeight = 320.dp,
            roomy = 320.dp,
            maxArtWidth = 300.dp,
            artTitleGap = 8.dp,
            expandedHeaderHeight = 78.dp,
            topLift = 0.dp,
        )

        assertEquals(234.dp, compact.fullArt)
        assertEquals(0.dp, compact.artTop)
        assertEquals(242.dp, compact.titleTop)
    }

    @Test
    fun portraitTabletCapsCoverWidthCleanlyWithoutOverlappingCredits() {
        val tablet = computePortraitExpandedLayout(
            maxHeight = 620.dp,
            roomy = 668.dp,
            maxArtWidth = 480.dp,
            artTitleGap = 48.dp,
            expandedHeaderHeight = 80.dp,
            topLift = 36.dp,
        )

        assertEquals(480.dp, tablet.fullArt)
        assertEquals(540.dp, tablet.titleTop)
        assertTrue(tablet.artTop + tablet.fullArt <= tablet.titleTop - 48.dp)
    }
}
