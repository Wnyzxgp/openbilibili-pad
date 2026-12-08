package com.openbili.pad.data.repo

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RelationParserTest {

    private fun obj(json: String) = JsonParser.parseString(json).asJsonObject

    @Test
    fun `page parses list total and offset with tolerant fields`() {
        val page = RelationParsers.page(
            obj(
                """
                {"code":0,"data":{"list":[
                  {"mid":1,"uname":"甲","face":"http://i0.hdslb.com/a.jpg","sign":"签名","official_verify":{"type":1,"desc":"认证"}},
                  {"mid":2,"uname":"乙"}
                ],"total":42,"offset":"12"}}
                """.trimIndent(),
            ),
        )
        assertEquals(2, page.items.size)
        assertEquals(42L, page.total)
        assertEquals("12", page.nextOffset)
        assertEquals(1L, page.items[0].mid)
        assertEquals("https://i0.hdslb.com/a.jpg", page.items[0].face)
        assertEquals("认证", page.items[0].official)
        assertEquals("", page.items[1].sign)
    }

    @Test
    fun `page tolerates missing data and missing offset`() {
        val empty = RelationParsers.page(obj("""{"code":-101}"""))
        assertTrue(empty.items.isEmpty())
        assertEquals(0, empty.total)
        assertNull(empty.nextOffset)

        val noOffset = RelationParsers.page(
            obj("""{"data":{"list":[{"mid":3,"uname":"丙"}],"total":1}}"""),
        )
        assertNull(noOffset.nextOffset)
    }

    @Test
    fun `groups parse tagid name count`() {
        val groups = RelationParsers.groups(
            obj("""{"data":[{"tagid":-10,"name":"特别关注","count":3},{"tagid":157,"name":"故事","count":5}]}"""),
        )
        assertEquals(2, groups.size)
        assertEquals(-10L, groups[0].tagId)
        assertEquals("特别关注", groups[0].name)
        assertEquals(3, groups[0].count)
    }

    @Test
    fun `userTags accepts object and array shapes`() {
        val objectShape = RelationParsers.userTags(
            obj("""{"data":{"157":"故事","391":"原神"}}"""),
        )
        assertEquals(mapOf(157L to "故事", 391L to "原神"), objectShape)

        val arrayShape = RelationParsers.userTags(
            obj("""{"data":[{"tagid":157,"name":"故事"},{"tagid":-10,"name":"特别关注"}]}"""),
        )
        assertEquals(mapOf(157L to "故事", -10L to "特别关注"), arrayShape)
    }

    @Test
    fun `userArray handles non array data`() {
        assertTrue(RelationParsers.userArray(obj("""{"data":null}""")).isEmpty())
        assertTrue(RelationParsers.userArray(obj("""{"data":{"list":[]}}""")).isEmpty())
    }
}
