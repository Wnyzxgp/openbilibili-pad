package com.openbili.pad.ui.profile

import org.junit.Assert.assertEquals
import org.junit.Test

class ProfileTabOrderTest {

    @Test
    fun `tab order follows bilibili space order`() {
        assertEquals(
            listOf("Posts", "Dynamic", "Favorite", "Bangumi", "History", "WatchLater"),
            ProfileTab.entries.map { it.name },
        )
    }

    @Test
    fun `default tab is posts`() {
        assertEquals(ProfileTab.Posts, ProfileUiState().tab)
    }

    @Test
    fun `fromIndex maps index and falls back safely`() {
        assertEquals(ProfileTab.Dynamic, ProfileTab.fromIndex(1))
        assertEquals(ProfileTab.Favorite, ProfileTab.fromIndex(2))
        assertEquals(ProfileTab.Posts, ProfileTab.fromIndex(99))
    }

    @Test
    fun `post order uses bilibili api values`() {
        assertEquals("pubdate", ProfilePostOrder.Latest.api)
        assertEquals("click", ProfilePostOrder.MostPlayed.api)
        assertEquals("stow", ProfilePostOrder.MostFavorited.api)
    }
}
