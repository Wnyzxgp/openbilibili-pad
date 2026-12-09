package com.openbili.pad.ui.dynamics

import com.openbili.pad.data.model.DynamicItem
import com.openbili.pad.data.model.DynamicPage
import com.openbili.pad.data.repo.mergeDynamicPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DynamicFeedPagingTest {

    private fun item(id: String) =
        DynamicItem(id = id, type = "t", authorName = "", authorFace = "", pubTime = "", text = "")

    private val ready = DynamicState(loading = false, offset = "abc")

    @Test
    fun `load more allowed only when idle with cursor`() {
        assertTrue(canLoadMoreFeed(ready))
        assertFalse(canLoadMoreFeed(ready.copy(loading = true)))
        assertFalse(canLoadMoreFeed(ready.copy(loadingMore = true)))
        assertFalse(canLoadMoreFeed(ready.copy(end = true)))
        assertFalse(canLoadMoreFeed(ready.copy(loadMoreError = "网络错误")))
        assertFalse(canLoadMoreFeed(ready.copy(offset = "")))
    }

    /** R14-01 的现象：同一页拼两次，id 数量不能变多 */
    @Test
    fun `merging the same page twice keeps ids unique`() {
        val page = DynamicPage(items = listOf(item("1"), item("2"), item("3")), offset = "o", hasMore = true)
        val once = mergeDynamicPage(emptyList(), page)
        val twice = mergeDynamicPage(once, page)
        assertEquals(listOf("1", "2", "3"), twice.map { it.id })
        assertEquals(twice.size, twice.map { it.id }.toSet().size)
    }
}
