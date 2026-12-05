package com.openbili.pad.ui.home

import com.google.gson.Gson
import com.openbili.pad.data.model.FeedData
import com.openbili.pad.data.model.toVideoCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedMenuTest {

    private val gson = Gson()

    private fun card(json: String) = gson.fromJson(json, FeedData::class.java)
        .entries.first().toVideoCard()

    @Test
    fun `rcmd item maps id track and dislike switch`() {
        val card = card(
            """
            {"item":[{
              "goto":"av","id":117668564702799,"bvid":"BV1uhydzvEsS",
              "title":"t","pic":"//i0.hdslb.com/a.jpg","duration":100,
              "track_id":"web_pegasus_x","dislike_switch":1,
              "owner":{"mid":12528170,"name":"up","face":"//i0.hdslb.com/f.jpg"},
              "stat":{"view":10,"danmaku":2}
            }]}
            """.trimIndent(),
        )
        assertEquals(117668564702799L, card.aid)
        assertEquals(12528170L, card.upMid)
        assertEquals("web_pegasus_x", card.trackId)
        assertTrue(card.dislikeEnabled)
        assertEquals("https://i0.hdslb.com/a.jpg", card.cover)
    }

    @Test
    fun `dislike switch zero disables menu`() {
        val card = card(
            """{"item":[{"goto":"av","id":1,"bvid":"BV1","title":"t","pic":"https://x/a.jpg","dislike_switch":0}]}""",
        )
        assertFalse(card.dislikeEnabled)
    }

    @Test
    fun `menu shows loading row while tag pending`() {
        val entries = feedMenuEntries(tagName = null, tagLoading = true)
        assertEquals(4, entries.size)
        assertEquals("不感兴趣：加载中…", entries.last().label)
        assertFalse(entries.last().enabled)
    }

    @Test
    fun `menu uses first tag name and omits row without tag`() {
        val withTag = feedMenuEntries(tagName = "社会观察vlog", tagLoading = false)
        assertEquals("不感兴趣：社会观察vlog", withTag.last().label)
        assertTrue(withTag.last().enabled)

        val noTag = feedMenuEntries(tagName = null, tagLoading = false)
        assertEquals(3, noTag.size)
        assertNull(noTag.firstOrNull { it.action == FeedMenuAction.DISLIKE_TAG })
    }

    @Test
    fun `busy disables every action while keeping labels`() {
        val entries = feedMenuEntries(tagName = "搞笑", tagLoading = false, busy = true)
        assertEquals(4, entries.size)
        assertTrue(entries.none { it.enabled })
        assertEquals("不感兴趣：搞笑", entries.last().label)
    }
}
