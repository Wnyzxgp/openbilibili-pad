package com.openbili.pad.data.repo

import com.google.gson.JsonParser
import com.openbili.pad.data.model.DynamicItem
import com.openbili.pad.data.model.DynamicOrig
import com.openbili.pad.ui.dynamics.bumpForward
import com.openbili.pad.ui.dynamics.nextLike
import com.openbili.pad.ui.dynamics.origTarget
import com.openbili.pad.ui.dynamics.OrigTarget
import com.openbili.pad.ui.profile.ProfileTab
import com.openbili.pad.ui.profile.shouldAutoLoadMore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DynamicParsersTest {

    private fun parseItem(json: String): DynamicItem? =
        DynamicParsers.items(JsonParser.parseString("[$json]").asJsonArray).firstOrNull()

    private fun itemJson(
        id: String = "7001",
        desc: String,
        orig: String?,
    ): String {
        val origPart = orig?.let { ",\"orig\":$it" } ?: ""
        return """
            {
              "id_str": "$id",
              "type": "DYNAMIC_TYPE_FORWARD"$origPart,
              "modules": {
                "module_author": {"mid":10086,"name":"转发者","face":"//i0.hdslb.com/face.jpg","pub_time":"1小时前"},
                "module_dynamic": {"desc":{"text":"$desc"}},
                "module_stat": {
                  "like":{"count":9,"status":1},
                  "comment":{"count":4},
                  "forward":{"count":7}
                }
              }
            }
        """.trimIndent()
    }

    private val avOrig = """
        {
          "id_str": "7100",
          "type": "DYNAMIC_TYPE_AV",
          "modules": {
            "module_author": {"mid": 42, "name": "原作者", "face": "//i0.hdslb.com/a.jpg"},
            "module_dynamic": {
              "desc": {"text": "原视频简介"},
              "major": {"type":"MAJOR_TYPE_ARCHIVE","archive":{"bvid":"BV1xx411c7mD","title":"原视频","cover":"//i0.hdslb.com/cover.jpg"}}
            }
          }
        }
    """.trimIndent()

    private val drawOrig = """
        {
          "id_str": "7200",
          "type": "DYNAMIC_TYPE_DRAW",
          "modules": {
            "module_author": {"mid": 43, "name": "画师"},
            "module_dynamic": {
              "desc": {"text": "原图动态"},
              "major": {"type":"MAJOR_TYPE_DRAW","draw":{"items":[{"src":"//i0.hdslb.com/1.jpg"},{"src":"//i0.hdslb.com/2.jpg"}]}}
            }
          }
        }
    """.trimIndent()

    @Test
    fun `forward av orig is parsed`() {
        val item = parseItem(itemJson(desc = "转发理由", orig = avOrig))!!
        val orig = item.orig!!
        assertEquals("7100", orig.id)
        assertEquals("DYNAMIC_TYPE_AV", orig.type)
        assertEquals(42L, orig.authorMid)
        assertEquals("原作者", orig.authorName)
        assertEquals("BV1xx411c7mD", orig.videoBvid)
        assertEquals("原视频", orig.videoTitle)
        assertEquals("https://i0.hdslb.com/cover.jpg", orig.videoCover)
        assertEquals("原视频简介", orig.text)
        assertFalse(orig.unavailable)
        assertTrue(item.isForward)
    }

    @Test
    fun `author mid is parsed for space jump`() {
        assertEquals(10086L, parseItem(itemJson(desc = "x", orig = null))!!.authorMid)
    }

    @Test
    fun `author mid falls back to zero when missing`() {
        val json = """
            {
              "id_str": "8001",
              "type": "DYNAMIC_TYPE_DRAW",
              "modules": {
                "module_author": {"name":"无mid","face":"","pub_time":""},
                "module_dynamic": {"desc":{"text":"hi"}},
                "module_stat": {}
              }
            }
        """.trimIndent()
        assertEquals(0L, parseItem(json)!!.authorMid)
    }
    @Test
    fun `forward draw orig carries image list`() {
        val orig = parseItem(itemJson(desc = "", orig = drawOrig))!!.orig!!
        assertEquals(listOf("https://i0.hdslb.com/1.jpg", "https://i0.hdslb.com/2.jpg"), orig.imageUrls)
        assertEquals("画师", orig.authorName)
    }

    @Test
    fun `deleted orig is unavailable with tips`() {
        val deleted = """
            {
              "id_str": "",
              "type": "DYNAMIC_TYPE_NONE",
              "modules": {
                "module_author": {"mid": 0, "name": ""},
                "module_dynamic": {"major":{"type":"MAJOR_TYPE_NONE","none":{"tips":"源动态已被删除"}}}
              }
            }
        """.trimIndent()
        val orig = parseItem(itemJson(desc = "转发", orig = deleted))!!.orig!!
        assertTrue(orig.unavailable)
        assertEquals("源动态已被删除", orig.unavailableTips)
    }

    @Test
    fun `body text falls back to opus summary then title`() {
        val opus = """
            {
              "id_str": "7300",
              "type": "DYNAMIC_TYPE_DRAW",
              "modules": {
                "module_author": {"mid": 44, "name": "作者"},
                "module_dynamic": {
                  "desc": {"text": ""},
                  "major": {"type":"MAJOR_TYPE_OPUS","opus":{"title":"图集标题","summary":{"text":"opus 摘要"},"pics":[{"url":"//i0.hdslb.com/p.jpg"}]}}
                }
              }
            }
        """.trimIndent()
        val item = parseItem(opus)!!
        assertEquals("opus 摘要", item.text)
        assertEquals(listOf("https://i0.hdslb.com/p.jpg"), item.imageUrls)
    }

    @Test
    fun `article link carries title and cover`() {
        val article = """
            {
              "id_str": "7400",
              "type": "DYNAMIC_TYPE_ARTICLE",
              "modules": {
                "module_author": {"mid": 45, "name": "作者"},
                "module_dynamic": {
                  "desc": {"text": "分享专栏"},
                  "major": {"type":"MAJOR_TYPE_ARTICLE","article":{"id":9001,"title":"专栏标题","covers":["//i0.hdslb.com/c.jpg"]}}
                }
              }
            }
        """.trimIndent()
        val item = parseItem(article)!!
        assertEquals("分享专栏", item.text)
        assertEquals("专栏标题", item.link.title)
        assertEquals("https://i0.hdslb.com/c.jpg", item.link.cover)
        assertFalse(item.link.isEmpty)
    }

    @Test
    fun `live link carries room id and title`() {
        val live = """
            {
              "id_str": "7500",
              "type": "DYNAMIC_TYPE_LIVE_RCMD",
              "modules": {
                "module_author": {"mid": 46, "name": "主播"},
                "module_dynamic": {
                  "desc": {"text": ""},
                  "major": {"type":"MAJOR_TYPE_LIVE_RCMD","live_rcmd":{"content":"{\"live_play_info\":{\"room_id\":8123,\"title\":\"正在直播\",\"cover\":\"//i0.hdslb.com/l.jpg\"}}"}}
                }
              }
            }
        """.trimIndent()
        val item = parseItem(live)!!
        assertEquals(8123L, item.link.roomId)
        assertEquals("正在直播", item.link.title)
        assertEquals("https://i0.hdslb.com/l.jpg", item.link.cover)
    }

    @Test
    fun `plain video dynamic has empty link`() {
        val video = """
            {
              "id_str": "7600",
              "type": "DYNAMIC_TYPE_AV",
              "modules": {
                "module_author": {"mid": 47, "name": "UP"},
                "module_dynamic": {"desc": {"text": "看视频"},"major":{"type":"MAJOR_TYPE_ARCHIVE","archive":{"bvid":"BV1xx","title":"标题","cover":"//i0.hdslb.com/v.jpg"}}}
              }
            }
        """.trimIndent()
        val item = parseItem(video)!!
        assertTrue(item.link.isEmpty)
        assertEquals("BV1xx", item.videoBvid)
    }

    @Test
    fun `merge dynamic page dedupes by id and keeps order`() {
        val a = DynamicItem(id = "1", type = "t", authorName = "a", authorFace = "", pubTime = "", text = "")
        val b = DynamicItem(id = "2", type = "t", authorName = "b", authorFace = "", pubTime = "", text = "")
        val page = com.openbili.pad.data.model.DynamicPage(items = listOf(b, a), offset = "x", hasMore = true)
        val merged = mergeDynamicPage(listOf(a), page)
        assertEquals(listOf("1", "2"), merged.map { it.id })
    }

    @Test
    fun `prepend keeps old pages and prefers fresh copy`() {
        val old = listOf(
            DynamicItem(id = "2", type = "t", authorName = "b", authorFace = "", pubTime = "", text = "旧"),
            DynamicItem(id = "1", type = "t", authorName = "a", authorFace = "", pubTime = "", text = "旧"),
        )
        val fresh = listOf(
            DynamicItem(id = "3", type = "t", authorName = "c", authorFace = "", pubTime = "", text = "新"),
            DynamicItem(id = "2", type = "t", authorName = "b", authorFace = "", pubTime = "", text = "新"),
        )
        val page = com.openbili.pad.data.model.DynamicPage(items = fresh, offset = "x", hasMore = true)
        val merged = prependDynamicPage(old, page)
        // 新动态在最前、旧页不被截断、同 id 以新页数据为准
        assertEquals(listOf("3", "2", "1"), merged.map { it.id })
        assertEquals("新", merged.first { it.id == "2" }.text)
    }

    @Test
    fun `auto load more respects end loading and error`() {
        assertTrue(shouldAutoLoadMore(nearEnd = true, end = false, loading = false, error = null))
        assertFalse(shouldAutoLoadMore(nearEnd = true, end = true, loading = false, error = null))
        assertFalse(shouldAutoLoadMore(nearEnd = true, end = false, loading = true, error = null))
        assertFalse(shouldAutoLoadMore(nearEnd = true, end = false, loading = false, error = "网络错误"))
        assertFalse(shouldAutoLoadMore(nearEnd = false, end = false, loading = false, error = null))
    }

    @Test
    fun `like toggles and never goes negative`() {
        assertEquals(false to 9, nextLike(true to 10))
        assertEquals(true to 1, nextLike(false to 0))
        assertEquals(false to 0, nextLike(true to 0))
    }

    @Test
    fun `bump forward only touches target`() {
        val a = DynamicItem(id = "1", type = "t", authorName = "", authorFace = "", pubTime = "", text = "", forwardCount = 3)
        val b = DynamicItem(id = "2", type = "t", authorName = "", authorFace = "", pubTime = "", text = "", forwardCount = 5)
        val after = bumpForward(listOf(a, b), "1")
        assertEquals(4, after[0].forwardCount)
        assertEquals(5, after[1].forwardCount)
    }

    @Test
    fun `orig target maps by type and availability`() {
        assertEquals(
            OrigTarget.Dynamic("7100"),
            origTarget(DynamicOrig(id = "7100", type = "DYNAMIC_TYPE_AV")),
        )
        assertEquals(
            OrigTarget.Bangumi(123L, "番剧"),
            origTarget(DynamicOrig(type = "DYNAMIC_TYPE_PGC", seasonId = 123L, title = "番剧")),
        )
        assertEquals(
            OrigTarget.LiveRoom(555L, "直播间"),
            origTarget(DynamicOrig(type = "DYNAMIC_TYPE_LIVE_RCMD", roomId = 555L, title = "直播间")),
        )
        assertEquals(OrigTarget.None, origTarget(DynamicOrig(unavailable = true)))
        assertEquals(OrigTarget.None, origTarget(DynamicOrig(type = "DYNAMIC_TYPE_COURSES_SEASON", id = "9")))
    }

    @Test
    fun `missing id is skipped`() {
        val noId = """
            {"id_str":"","type":"DYNAMIC_TYPE_AV","modules":{}}
        """.trimIndent()
        assertNull(parseItem(noId))
    }
}
