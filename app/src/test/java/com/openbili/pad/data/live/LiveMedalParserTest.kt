package com.openbili.pad.data.live

import com.google.gson.JsonArray
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Test

class LiveMedalParserTest {

    private fun array(json: String): JsonArray = JsonParser.parseString(json).asJsonArray

    @Test
    fun `empty medal array keeps defaults`() {
        val info = LiveMedalParser.parse(array("[]"))
        assertEquals("", info.name)
        assertEquals(0, info.level)
        assertEquals(0, info.colorStart)
        assertEquals(0, info.guardLevel)
    }

    @Test
    fun `short medal array does not throw`() {
        val info = LiveMedalParser.parse(array("[5]"))
        assertEquals(5, info.level)
        assertEquals("", info.name)
    }

    @Test
    fun `full medal array parses all fields`() {
        val info = LiveMedalParser.parse(
            array("""[10,"淞果","王淞ouo",613087,9272486,"",0,9272486,9272486,9272486,0,1,30998644]"""),
        )
        assertEquals(10, info.level)
        assertEquals("淞果", info.name)
        assertEquals(9272486, info.colorBorder)
        assertEquals(9272486, info.colorStart)
        assertEquals(9272486, info.colorEnd)
        assertEquals(0L, info.iconId)
        assertEquals(0, info.guardLevel)
    }

    @Test
    fun `null medal is tolerated`() {
        val info = LiveMedalParser.parse(null)
        assertEquals("", info.name)
        assertEquals(0, info.level)
    }
}
