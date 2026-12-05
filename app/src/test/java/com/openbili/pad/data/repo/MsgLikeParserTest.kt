package com.openbili.pad.data.repo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MsgLikeParserTest {

    @Test
    fun parsesTotalItemsWhenLatestEmpty() {
        val json = """
            {"code":0,"data":{
              "latest":{"items":[],"last_view_at":1795536224},
              "total":{"items":[
                {"id":11,"users":[{"nickname":"用户A","avatar":"http://i0.hdslb.com/a.jpg"}],
                 "item":{"title":"视频一","business":"弹幕","uri":"https://www.bilibili.com/video/BV1"},
                 "counts":1,"like_time":1795442180}
              ]}
            }}
        """.trimIndent()
        val list = parseMsgLikeFeed(json)
        assertEquals(1, list.size)
        assertEquals("用户A", list[0].userName)
        assertEquals("赞了你的弹幕", list[0].content)
        assertEquals("视频一", list[0].sourceTitle)
        assertEquals("https://i0.hdslb.com/a.jpg", list[0].userFace)
        assertEquals(1795442180000L, list[0].time)
    }

    @Test
    fun mergesLatestAndTotalWithoutDuplicates() {
        val json = """
            {"code":0,"data":{
              "latest":{"items":[
                {"id":2,"users":[{"nickname":"新用户"}],"item":{"title":"新视频","business":"评论"},"counts":1,"like_time":1795000000}
              ]},
              "total":{"items":[
                {"id":2,"users":[{"nickname":"新用户"}],"item":{"title":"新视频","business":"评论"},"counts":1,"like_time":1795000000},
                {"id":1,"users":[{"nickname":"旧用户"}],"item":{"title":"旧视频","business":"弹幕"},"counts":1,"like_time":1794000000}
              ]}
            }}
        """.trimIndent()
        val list = parseMsgLikeFeed(json)
        assertEquals(2, list.size)
        assertEquals(listOf(2L, 1L), list.map { it.id })
    }

    @Test
    fun aggregatesMultipleUsersWithCount() {
        val json = """
            {"code":0,"data":{"total":{"items":[
              {"id":3,"users":[{"nickname":"甲","avatar":"https://a"},{"nickname":"乙"}],
               "item":{"title":"视频","business":"弹幕"},"counts":2,"like_time":1795000000}
            ]}}}
        """.trimIndent()
        val list = parseMsgLikeFeed(json)
        assertEquals("甲 等 2 人", list[0].userName)
    }

    @Test
    fun toleratesMissingBusinessAndUri() {
        val json = """
            {"code":0,"data":{"total":{"items":[
              {"id":4,"users":[{"nickname":"丙"}],"item":{"title":"只有标题"},"counts":1,"like_time":1795000000}
            ]}}}
        """.trimIndent()
        val list = parseMsgLikeFeed(json)
        assertEquals("赞了你的内容", list[0].content)
        assertTrue(list[0].uri.isEmpty())
    }

    @Test
    fun returnsEmptyOnErrorOrMalformed() {
        assertEquals(0, parseMsgLikeFeed("""{"code":-101,"message":"未登录"}""").size)
        assertEquals(0, parseMsgLikeFeed("not json").size)
        assertEquals(0, parseMsgLikeFeed("""{"code":0,"data":{}}""").size)
    }
}
