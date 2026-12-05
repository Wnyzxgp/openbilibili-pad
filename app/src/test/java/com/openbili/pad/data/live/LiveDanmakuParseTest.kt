package com.openbili.pad.data.live

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DANMU_MSG 解析回归测试：没有粉丝牌、粉丝牌为空数组、粉丝牌数组过短时，
 * 弹幕本体（用户、内容）仍然要能解析出来，粉丝牌字段回退到默认值。
 */
class LiveDanmakuParseTest {

    private fun info(json: String) =
        JsonParser.parseString(json).asJsonObject.getAsJsonArray("info")

    @Test
    fun `danmaku without medal field still parses user and text`() {
        // info[3] 完全不存在（很多未佩带粉丝牌的观众弹幕就是这样）
        val danmaku = parseDanmuMessage(
            info("""{"info":[[],"你好 B 站",[123456,"普通观众",0,0,0,10000,1,""]]}"""),
        )
        assertNotNull(danmaku)
        assertEquals("你好 B 站", danmaku!!.text)
        assertEquals("普通观众", danmaku.user)
        assertEquals("", danmaku.medalName)
        assertEquals(0, danmaku.medalLevel)
        assertEquals(0, danmaku.medalColorBorder)
        assertTrue(danmaku.emotes.isEmpty())
    }

    @Test
    fun `danmaku with empty medal array keeps default medal fields`() {
        val danmaku = parseDanmuMessage(
            info("""{"info":[[],"空牌子",[1,"观众B",0,0,0,10000,1,""],[]]}"""),
        )
        assertNotNull(danmaku)
        assertEquals("空牌子", danmaku!!.text)
        assertEquals("观众B", danmaku.user)
        assertEquals("", danmaku.medalName)
        assertEquals(0, danmaku.medalLevel)
    }

    @Test
    fun `danmaku with short medal array keeps available level and defaults name`() {
        // 只有等级、没有名称：不能被当成异常丢掉整条弹幕
        val danmaku = parseDanmuMessage(
            info("""{"info":[[],"短牌子",[2,"观众C",0,0,0,10000,1,""],[7]]}"""),
        )
        assertNotNull(danmaku)
        assertEquals("短牌子", danmaku!!.text)
        assertEquals(7, danmaku.medalLevel)
        assertEquals("", danmaku.medalName)
    }

    @Test
    fun `full medal still parses name level and colors`() {
        val danmaku = parseDanmuMessage(
            info(
                """{"info":[[],"带牌子",[3,"观众D",0,0,0,10000,1,""],""" +
                    """[12,"奖牌",0,0,0,0,0,613087,9272486,9272486,3,0,0]]}""",
            ),
        )
        assertNotNull(danmaku)
        assertEquals("带牌子", danmaku!!.text)
        assertEquals("奖牌", danmaku.medalName)
        assertEquals(12, danmaku.medalLevel)
        assertEquals(613087, danmaku.medalColorBorder)
        assertEquals(9272486, danmaku.medalColorStart)
        assertEquals(9272486, danmaku.medalColorEnd)
        assertEquals(3, danmaku.guardLevel)
    }
}
