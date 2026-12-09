package com.openbili.pad.ui.profile

import org.junit.Assert.assertEquals
import org.junit.Test

class ListFooterTest {

    @Test
    fun `error wins over everything else`() {
        assertEquals(ListFooter.Error, listFooter(error = "网络错误", end = false))
        assertEquals(ListFooter.Error, listFooter(error = "网络错误", end = true))
    }

    @Test
    fun `loading while not at the end`() {
        assertEquals(ListFooter.Loading, listFooter(error = null, end = false))
    }

    @Test
    fun `end only when nothing more to load`() {
        assertEquals(ListFooter.End, listFooter(error = null, end = true))
    }
}
