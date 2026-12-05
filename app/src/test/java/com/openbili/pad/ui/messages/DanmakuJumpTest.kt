package com.openbili.pad.ui.messages

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DanmakuJumpTest {

    @Test
    fun likesDanmakuUriCarriesStartAndPage() {
        val jump = parseDanmakuJump(
            "https://www.bilibili.com/video/BV1atse6EEfx/?dm_progress=1018131&p=3",
        )
        assertEquals("BV1atse6EEfx", jump?.bvid)
        assertEquals(1_015_131L, jump?.startMs)
        assertEquals(3, jump?.page)
    }

    @Test
    fun seekNeverGoesNegative() {
        val jump = parseDanmakuJump(
            "https://www.bilibili.com/video/BV1atse6EEfx/?dm_progress=1200&p=1",
        )
        assertEquals(0L, jump?.startMs)
    }

    @Test
    fun pageDefaultsToOne() {
        val jump = parseDanmakuJump(
            "https://www.bilibili.com/video/BV1atse6EEfx/?dm_progress=62000",
        )
        assertEquals(1, jump?.page)
        assertEquals(59_000L, jump?.startMs)
    }

    @Test
    fun uriWithoutDanmakuProgressIsNotAJump() {
        assertNull(
            parseDanmakuJump("https://www.bilibili.com/video/BV1atse6EEfx/?p=2"),
        )
    }

    @Test
    fun uriWithoutBvidIsNotAJump() {
        assertNull(parseDanmakuJump("https://www.bilibili.com/video/?dm_progress=9000"))
    }
}
