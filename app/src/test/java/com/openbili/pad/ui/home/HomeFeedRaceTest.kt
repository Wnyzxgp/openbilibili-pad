package com.openbili.pad.ui.home

import com.openbili.pad.data.model.HistoryEntry
import com.openbili.pad.data.model.VideoCard
import com.openbili.pad.data.model.VideoTag
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 用可挂起的假仓库驱动 HomeViewModel，覆盖 R11-01/R11-02 的乱序完成场景。
 */
class HomeFeedRaceTest {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val source = FakeSource()

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun `page response cannot resurrect disliked card`() {
        source.initial = listOf(card("A", 1), card("B", 2), card("C", 3))
        source.nextPage = CompletableDeferred()
        val viewModel = HomeViewModel(source, scope)
        assertEquals(listOf("A", "B", "C"), viewModel.state.value.items.map { it.bvid })

        viewModel.loadMore()
        assertTrue(viewModel.state.value.loadingMore)

        viewModel.openFeedMenu(source.initial.first())
        viewModel.feedDislike(FeedMenuAction.DISLIKE_VIDEO)
        assertEquals(listOf("B", "C"), viewModel.state.value.items.map { it.bvid })

        // 分页请求在负反馈之后才返回，并且服务端又把 A 带了回来
        source.nextPage!!.complete(listOf(card("A", 1), card("D", 4)))
        assertEquals(listOf("B", "C", "D"), viewModel.state.value.items.map { it.bvid })
        assertFalse(viewModel.state.value.loadingMore)
        assertEquals(2, viewModel.state.value.page)
    }

    @Test
    fun `old menu success does not close newer menu`() {
        source.initial = listOf(card("A", 1), card("B", 2))
        val oldGate = CompletableDeferred<Boolean>()
        source.addGates += oldGate
        val viewModel = HomeViewModel(source, scope)

        viewModel.openFeedMenu(source.initial[0])
        viewModel.addToWatchLater()
        assertEquals(FeedMenuAction.ADD_LATER, viewModel.menu.value.pendingAction)
        assertTrue(viewModel.menu.value.busy)

        // A 请求还挂着时关闭菜单，重开 B
        viewModel.dismissFeedMenu()
        viewModel.openFeedMenu(source.initial[1])
        assertEquals("B", viewModel.menu.value.card?.bvid)

        // 旧请求成功只更新数据，不关闭新菜单
        oldGate.complete(true)
        assertEquals("B", viewModel.menu.value.card?.bvid)
        assertFalse(viewModel.menu.value.busy)
        assertNull(viewModel.menu.value.pendingAction)
    }

    @Test
    fun `old menu failure does not clear newer busy state`() {
        source.initial = listOf(card("A", 1), card("B", 2))
        val oldGate = CompletableDeferred<Boolean>()
        val newGate = CompletableDeferred<Boolean>()
        source.addGates += oldGate
        source.addGates += newGate
        val viewModel = HomeViewModel(source, scope)

        viewModel.openFeedMenu(source.initial[0])
        viewModel.addToWatchLater()
        viewModel.dismissFeedMenu()
        viewModel.openFeedMenu(source.initial[1])
        viewModel.addToWatchLater()
        assertTrue(viewModel.menu.value.busy)

        // B 仍在请求中，A 失败不得把 B 的 busy 清掉
        oldGate.completeExceptionally(RuntimeException("old failed"))
        assertEquals("B", viewModel.menu.value.card?.bvid)
        assertTrue(viewModel.menu.value.busy)
        assertEquals(FeedMenuAction.ADD_LATER, viewModel.menu.value.pendingAction)

        newGate.complete(true)
        assertNull(viewModel.menu.value.card)
        assertFalse(viewModel.menu.value.busy)
    }

    @Test
    fun `merge filters hidden cards and deduplicates`() {
        val live = listOf(card("A", 1), card("B", 2))
        val merged = mergeFeedPage(
            live = live,
            hiddenBvids = setOf("A"),
            more = listOf(card("A", 1), card("B", 2), card("C", 3)),
        )
        assertEquals(listOf("A", "B", "C"), merged.items.map { it.bvid })
        assertEquals(1, merged.added)
        assertFalse(merged.endReached)

        val empty = mergeFeedPage(live, emptySet(), emptyList())
        assertTrue(empty.endReached)
    }

    @Test
    fun `menu session helper only matches live session`() {
        val menu = FeedMenuState(card = card("A", 1), session = 7)
        assertTrue(menuSessionMatches(menu, 7))
        assertFalse(menuSessionMatches(menu, 6))
        assertFalse(menuSessionMatches(FeedMenuState(), 7))
    }

    private class FakeSource : HomeFeedSource {
        var initial: List<VideoCard> = emptyList()
        var nextPage: CompletableDeferred<List<VideoCard>>? = null
        val addGates = mutableListOf<CompletableDeferred<Boolean>>()

        override suspend fun ranking(limit: Int): List<VideoCard> = emptyList()

        override suspend fun history(pageSize: Int): List<HistoryEntry> = emptyList()

        override suspend fun rcmdFeed(freshIdx: Int, pageSize: Int): List<VideoCard> =
            if (freshIdx <= 1) initial else nextPage!!.await()

        override suspend fun videoTags(bvid: String): List<VideoTag> = emptyList()

        override suspend fun addToWatchLater(aid: Long): Boolean =
            addGates.removeFirst().await()

        override suspend fun feedDislike(goto: String, aid: Long, mid: Long, tagId: Long): Boolean = true
    }

    private fun card(bvid: String, aid: Long) = VideoCard(
        bvid = bvid,
        title = bvid,
        cover = "",
        durationSec = 1,
        upName = "up",
        upFace = "",
        viewCount = 0,
        danmakuCount = 0,
        aid = aid,
        upMid = 42,
        goto = "av",
        dislikeEnabled = true,
    )
}
