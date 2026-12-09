package com.openbili.pad.ui.dynamics

import com.openbili.pad.data.model.DynamicLink
import com.openbili.pad.data.model.DynamicOrig
import org.junit.Assert.assertEquals
import org.junit.Test

class DynamicNavTest {

    private class Recorder {
        val calls = mutableListOf<String>()
    }

    private fun nav(rec: Recorder) = DynamicNav(
        openDynamic = { rec.calls += "dynamic:$it" },
        openSpace = { mid, name -> rec.calls += "space:$mid:$name" },
        openVideo = { rec.calls += "video:$it" },
        openBangumi = { id, title -> rec.calls += "bangumi:$id:$title" },
        openLiveRoom = { id, title -> rec.calls += "live:$id:$title" },
    )

    @Test
    fun `original with id opens dynamic`() {
        val rec = Recorder()
        nav(rec).openOrig(DynamicOrig(id = "9001", type = "DYNAMIC_TYPE_AV", authorName = "UP"))
        assertEquals(listOf("dynamic:9001"), rec.calls)
    }

    @Test
    fun `pgc original without id opens bangumi`() {
        val rec = Recorder()
        nav(rec).openOrig(
            DynamicOrig(id = "", type = "DYNAMIC_TYPE_PGC", seasonId = 512, title = "番剧"),
        )
        assertEquals(listOf("bangumi:512:番剧"), rec.calls)
    }

    @Test
    fun `live original without id opens live room`() {
        val rec = Recorder()
        nav(rec).openOrig(
            DynamicOrig(id = "", type = "DYNAMIC_TYPE_LIVE_RCMD", roomId = 8123, title = "直播"),
        )
        assertEquals(listOf("live:8123:直播"), rec.calls)
    }

    @Test
    fun `deleted or unknown original does nothing`() {
        val rec = Recorder()
        val n = nav(rec)
        n.openOrig(DynamicOrig(id = "9", unavailable = true))
        n.openOrig(DynamicOrig(id = "", type = "DYNAMIC_TYPE_UNKNOWN"))
        n.openOrig(DynamicOrig(id = "", type = "DYNAMIC_TYPE_LIVE_RCMD", roomId = 0))
        n.open(OrigTarget.None)
        assertEquals(emptyList<String>(), rec.calls)
    }

    @Test
    fun `non empty link is reported as not empty`() {
        assertEquals(false, DynamicLink(title = "标题").isEmpty)
        assertEquals(true, DynamicLink().isEmpty)
    }
}
