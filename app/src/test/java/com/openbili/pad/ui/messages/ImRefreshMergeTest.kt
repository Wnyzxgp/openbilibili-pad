package com.openbili.pad.ui.messages

import com.openbili.pad.data.model.ImMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImRefreshMergeTest {

    private fun msg(
        key: Long,
        timestamp: Long,
        text: String,
        mine: Boolean,
        type: Int = 1,
    ) = ImMessage(
        key = key,
        senderUid = if (mine) 100L else 200L,
        timestamp = timestamp,
        type = type,
        text = text,
        mine = mine,
    )

    @Test
    fun `server echo replaces local optimistic message`() {
        val remote = listOf(msg(key = 11, timestamp = 1_700_000_000_000, text = "hi", mine = true))
        val local = listOf(msg(key = 99, timestamp = 1_700_000_005_000, text = "hi", mine = true))

        val merged = imMergeRefresh(local, remote)

        assertEquals(1, merged.size)
        assertEquals(11L, merged.single().key)
        assertFalse(merged.any { it.key == 99L })
    }

    @Test
    fun `local pending is kept until server echoes it`() {
        val remote = listOf(msg(key = 11, timestamp = 1_700_000_000_000, text = "old", mine = false))
        val local = remote + msg(key = 99, timestamp = 1_700_000_020_000, text = "new", mine = true)

        val merged = imMergeRefresh(local, remote)

        assertEquals(2, merged.size)
        assertTrue(merged.any { it.key == 99L })
    }

    @Test
    fun `same text but different outgoing messages are not over-deduped`() {
        val remote = listOf(msg(key = 11, timestamp = 1_700_000_000_000, text = "ok", mine = true))
        val local = remote + msg(key = 99, timestamp = 1_700_000_030_000, text = "ok", mine = true)

        val merged = imMergeRefresh(local, remote)

        // 服务端只回显了第一条，第二条本地消息仍应保留
        assertEquals(2, merged.size)
        assertTrue(merged.any { it.key == 99L })
    }

    @Test
    fun `merge against latest keeps message sent while refresh was in flight`() {
        // 刷新请求发出时只有一条旧消息，等待补卡片期间用户又发了一条本地消息
        val remoteSnapshot = listOf(msg(key = 11, timestamp = 1_700_000_000_000, text = "old", mine = false))
        val latest = remoteSnapshot + msg(key = 99, timestamp = 1_700_000_020_000, text = "just sent", mine = true)

        // 提交时必须基于最新列表合并（而不是请求前的快照），否则新气泡会被刷掉
        val merged = imMergeRefresh(latest, remoteSnapshot)

        assertEquals(2, merged.size)
        assertTrue(merged.any { it.key == 99L })
        assertTrue(merged.any { it.key == 11L })
    }

    @Test
    fun `new text is merged before slow card metadata finishes`() {
        // 本轮先提交消息、再异步补卡片：合并结果里新文字必须已经出现，
        // 不能因为卡片查询还没返回而把整批消息扣住
        val current = listOf(msg(key = 11, timestamp = 1_700_000_000_000, text = "old", mine = false))
        val remote = current + listOf(
            msg(key = 12, timestamp = 1_700_000_030_000, text = "new text", mine = false),
            msg(key = 13, timestamp = 1_700_000_040_000, text = "", mine = false, type = 7),
        )

        val merged = imMergeRefresh(current, remote)

        assertTrue(merged.any { it.key == 12L })
        assertTrue(merged.any { it.key == 13L })
    }

    @Test
    fun `timestamps far apart are not treated as the same message`() {
        val remote = listOf(msg(key = 11, timestamp = 1_700_000_000_000, text = "hi", mine = true))
        val local = listOf(msg(key = 99, timestamp = 1_700_000_500_000, text = "hi", mine = true))

        val merged = imMergeRefresh(local, remote)

        assertEquals(2, merged.size)
    }
}
