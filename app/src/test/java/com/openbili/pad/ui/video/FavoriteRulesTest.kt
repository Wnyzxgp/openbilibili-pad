package com.openbili.pad.ui.video

import com.openbili.pad.data.model.FavFolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoriteRulesTest {

    @Test
    fun anyFolderMeansFavorited() {
        assertFalse(isFavorited(emptyList()))
        assertTrue(isFavorited(listOf(0L, 42L)))
    }

    @Test
    fun defaultFolderPreferred() {
        val first = FavFolder(id = 1, title = "稍后再看")
        val def = FavFolder(id = 2, title = "默认收藏夹")
        assertEquals(def, defaultFavFolder(listOf(first, def)))
    }

    @Test
    fun fallbackToFirstFolder() {
        val only = FavFolder(id = 9, title = "收藏夹")
        assertEquals(only, defaultFavFolder(listOf(only)))
        assertNull(defaultFavFolder(emptyList()))
    }

    @Test
    fun selectionNonEmptyMeansFavorited() {
        assertFalse(favoritedAfterSelection(emptySet()))
        assertTrue(favoritedAfterSelection(setOf(1L)))
    }
}
