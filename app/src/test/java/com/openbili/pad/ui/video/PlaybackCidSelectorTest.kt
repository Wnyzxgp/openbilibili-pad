package com.openbili.pad.ui.video

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackCidSelectorTest {

    private val pages = listOf(100L, 200L, 300L)

    @Test
    fun `explicit initial cid wins`() {
        assertEquals(
            200L,
            PlaybackCidSelector.select(
                initialCid = 200L,
                cloudCid = 300L,
                localCid = 100L,
                currentCid = 0L,
                pageCids = pages,
            ),
        )
    }

    @Test
    fun `cloud history beats local record`() {
        assertEquals(
            300L,
            PlaybackCidSelector.select(
                initialCid = 0L,
                cloudCid = 300L,
                localCid = 100L,
                currentCid = 0L,
                pageCids = pages,
            ),
        )
    }

    @Test
    fun `local record used when cloud missing`() {
        assertEquals(
            100L,
            PlaybackCidSelector.select(
                initialCid = 0L,
                cloudCid = null,
                localCid = 100L,
                currentCid = 0L,
                pageCids = pages,
            ),
        )
    }

    @Test
    fun `unknown initial cid falls back to current then first page`() {
        assertEquals(
            300L,
            PlaybackCidSelector.select(
                initialCid = 999L,
                cloudCid = 200L,
                localCid = 100L,
                currentCid = 300L,
                pageCids = pages,
            ),
        )
        assertEquals(
            100L,
            PlaybackCidSelector.select(
                initialCid = 999L,
                cloudCid = null,
                localCid = 0L,
                currentCid = 0L,
                pageCids = pages,
            ),
        )
    }

    @Test
    fun `empty pages returns zero`() {
        assertEquals(
            0L,
            PlaybackCidSelector.select(0L, null, 0L, 0L, emptyList()),
        )
    }

    @Test
    fun `page index maps to cid`() {
        assertEquals(200L, PlaybackCidSelector.cidAtPage(2, pages))
        assertEquals(300L, PlaybackCidSelector.cidAtPage(3, pages))
    }

    @Test
    fun `page zero or out of range means auto select`() {
        assertEquals(0L, PlaybackCidSelector.cidAtPage(0, pages))
        assertEquals(0L, PlaybackCidSelector.cidAtPage(4, pages))
        assertEquals(0L, PlaybackCidSelector.cidAtPage(1, emptyList()))
    }
}
